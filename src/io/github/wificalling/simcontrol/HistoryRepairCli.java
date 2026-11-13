package io.github.wificalling.simcontrol;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.system.Os;
import android.system.StructStat;
import android.telephony.PhoneNumberUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Root-invoked CLI helper (via app_process) that safely scans and repairs
 * call log attribution records and Google Dialer's derived lookup caches.
 */
public final class HistoryRepairCli {
    private static final String[] TELEPHONY_DBS = {
            "/data/user_de/0/com.android.providers.telephony/databases/telephony.db",
            "/data_mirror/data_de/null/0/com.android.providers.telephony/databases/telephony.db"
    };
    private static final String[] CALLLOG_DBS = {
            "/data/data/com.android.providers.contacts/databases/calllog.db",
            "/data/user/0/com.android.providers.contacts/databases/calllog.db",
            "/data_mirror/data_ce/null/0/com.android.providers.contacts/databases/calllog.db"
    };
    private static final String[] DIALER_ANNOTATED_DBS = {
            "/data/data/com.google.android.dialer/databases/annotated_call_log.db",
            "/data/user/0/com.google.android.dialer/databases/annotated_call_log.db",
            "/data_mirror/data_ce/null/0/com.google.android.dialer/databases/annotated_call_log.db"
    };
    private static final String[] DIALER_LOOKUP_DBS = {
            "/data/data/com.google.android.dialer/databases/phone_lookup_history.db",
            "/data/user/0/com.google.android.dialer/databases/phone_lookup_history.db",
            "/data_mirror/data_ce/null/0/com.google.android.dialer/databases/phone_lookup_history.db"
    };
    private static final String[] BUGLE_DBS = {
            "/data/data/com.google.android.apps.messaging/databases/bugle_db",
            "/data/user/0/com.google.android.apps.messaging/databases/bugle_db",
            "/data_mirror/data_ce/null/0/com.google.android.apps.messaging/databases/bugle_db"
    };

    private static String resolveExisting(String... candidates) {
        for (String path : candidates) {
            if (new File(path).exists()) return path;
        }
        return "";
    }

    private HistoryRepairCli() {}

    static final class CallRow {
        final long id;
        final String number, formatted, countryIso, geo, normalized, matched, subIccid;
        final int simId;
        final long date;

        CallRow(long id, String number, String formatted, String countryIso, String geo,
                String normalized, String matched, String subIccid, int simId, long date) {
            this.id = id;
            this.number = nz(number);
            this.formatted = nz(formatted);
            this.countryIso = nz(countryIso);
            this.geo = nz(geo);
            this.normalized = nz(normalized);
            this.matched = nz(matched);
            this.subIccid = nz(subIccid);
            this.simId = simId;
            this.date = date;
        }
    }

    static final class PlannedRow {
        final CallRow row;
        final CallRepairPolicy.Plan plan;

        PlannedRow(CallRow row, CallRepairPolicy.Plan plan) {
            this.row = row;
            this.plan = plan;
        }
    }

    public static void main(String[] args) {
        try {
            if (Os.getuid() != 0) {
                System.out.println("ERR|未获取 Root 权限（uid=" + Os.getuid() + "），请在 Magisk 中允许本应用超级用户权限");
                System.exit(2);
                return;
            }
            if (args.length < 7) {
                System.out.println("ERR|参数不足");
                System.exit(2);
                return;
            }
            String mode = args[0];
            int targetSlot = Integer.parseInt(args[1]);
            String targetIso = CountryPolicy.normalize(args[2]);
            int slot0Sub = Integer.parseInt(args[3]);
            int slot1Sub = Integer.parseInt(args[4]);
            boolean includeCross = "1".equals(args[5]);
            String backupRoot = args[6];

            if (targetIso.isEmpty()) {
                System.out.println("ERR|目标国家码无效");
                System.exit(2);
                return;
            }

            Set<Integer> targetSubIds = new HashSet<>();
            Set<String> targetIccids = new HashSet<>();
            loadSimIdentifiers(targetSlot, targetSlot == 0 ? slot0Sub : slot1Sub, targetSubIds, targetIccids);

            List<CallRow> rows = readCallRows();
            Set<String> knownTargetNumbers = new HashSet<>();
            for (CallRow r : rows) {
                if (belongsToSim(r, targetSubIds, targetIccids) && !r.number.isEmpty()) {
                    knownTargetNumbers.add(r.number);
                }
            }

            GeoHelper geo = new GeoHelper(resolveDeviceLocale());
            String dialPrefix = geo.dialPrefix(targetIso);
            List<PlannedRow> planned = new ArrayList<>();
            int crossMatches = 0;
            Set<String> staleLookupKeys = new LinkedHashSet<>();

            for (CallRow r : rows) {
                boolean onSim = belongsToSim(r, targetSubIds, targetIccids);
                boolean knownNum = knownTargetNumbers.contains(r.number);
                String computedFmt = nz(PhoneNumberUtils.formatNumber(r.number, targetIso));
                String computedE164 = nz(PhoneNumberUtils.formatNumberToE164(r.number, targetIso));
                String computedGeo = computedE164.isEmpty() ? "" : nz(geo.describe(r.number, targetIso));
                CallRepairPolicy.Plan plan = CallRepairPolicy.evaluate(
                        r.number, r.countryIso, r.formatted, r.normalized, r.matched,
                        onSim, knownNum, includeCross, targetIso,
                        computedFmt, computedE164, computedGeo, dialPrefix);
                if (plan.shouldUpdate) {
                    planned.add(new PlannedRow(r, plan));
                    if (plan.crossSimMatch) crossMatches++;
                    staleLookupKeys.addAll(CallRepairPolicy.staleLookupKeys(r.number, r.normalized, plan.newNormalized));
                }
            }

            int staleDialerRows = countStaleDialer(planned, staleLookupKeys);
            int smsIssues = countSmsIssues(knownTargetNumbers, targetIso);

            if ("scan".equals(mode)) {
                System.out.println("SUMMARY|" + rows.size() + "|" + planned.size() + "|"
                        + crossMatches + "|" + staleDialerRows + "|" + smsIssues);
                for (PlannedRow p : planned) {
                    System.out.println("ROW|" + p.row.id + "|" + p.row.date + "|" + esc(p.row.number)
                            + "|" + esc(p.row.countryIso) + "|" + esc(p.row.geo) + "|" + esc(p.row.normalized)
                            + "|" + esc(p.plan.newIso) + "|" + esc(p.plan.newGeo) + "|" + esc(p.plan.newNormalized)
                            + "|" + esc(p.plan.newFormatted) + "|" + esc(p.plan.reason));
                }
                System.out.println("END|0");
                return;
            }

            if ("repair".equals(mode)) {
                if (planned.isEmpty() && staleDialerRows == 0) {
                    System.out.println("REPAIRED|0|0|0|无需修复");
                    System.out.println("END|0");
                    return;
                }
                String backupDir = executeRepair(planned, staleLookupKeys, backupRoot);
                System.out.println("REPAIRED|" + planned.size() + "|" + staleDialerRows + "|"
                        + staleLookupKeys.size() + "|" + esc(backupDir));
                System.out.println("END|0");
                return;
            }

            System.out.println("ERR|未知操作: " + esc(mode));
            System.exit(2);
        } catch (Throwable e) {
            System.out.println("ERR|" + esc(e.getMessage() == null ? e.toString() : e.getMessage()));
            System.exit(1);
        }
    }

    private static void loadSimIdentifiers(int targetSlot, int knownActiveSub,
                                           Set<Integer> targetSubIds, Set<String> targetIccids) {
        if (knownActiveSub >= 0) targetSubIds.add(knownActiveSub);
        String telephonyDb = resolveExisting(TELEPHONY_DBS);
        if (telephonyDb.isEmpty() || !new File(telephonyDb).canRead()) return;
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(telephonyDb, null,
                SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
             Cursor c = db.rawQuery("SELECT _id, icc_id, sim_id FROM siminfo", null)) {
            List<int[]> rows = new ArrayList<>();
            List<String> iccs = new ArrayList<>();
            while (c.moveToNext()) {
                int id = c.getInt(0);
                String icc = nz(c.getString(1));
                int slot = c.getInt(2);
                rows.add(new int[]{id, slot});
                iccs.add(icc);
                if (slot == targetSlot || id == knownActiveSub) {
                    targetSubIds.add(id);
                    if (!icc.isEmpty()) targetIccids.add(CallRepairPolicy.canonicalIccid(icc));
                }
            }
            for (int i = 0; i < rows.size(); i++) {
                String can = CallRepairPolicy.canonicalIccid(iccs.get(i));
                if (!can.isEmpty() && targetIccids.contains(can)) {
                    targetSubIds.add(rows.get(i)[0]);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static List<CallRow> readCallRows() {
        List<CallRow> list = new ArrayList<>();
        String calllogDb = resolveExisting(CALLLOG_DBS);
        if (calllogDb.isEmpty()) {
            throw new IllegalStateException("找不到通话记录数据库（已检查 /data/data 与 /data_mirror）");
        }
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(calllogDb, null,
                SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
             Cursor c = db.rawQuery("SELECT * FROM calls ORDER BY date DESC", null)) {
            int iId = c.getColumnIndex("_id");
            int iNum = c.getColumnIndex("number");
            int iFmt = c.getColumnIndex("formatted_number");
            int iIso = c.getColumnIndex("countryiso");
            int iGeo = c.getColumnIndex("geocoded_location");
            int iNorm = c.getColumnIndex("normalized_number");
            int iMatch = c.getColumnIndex("matched_number");
            int iSub = c.getColumnIndex("subscription_id");
            int iSim = c.getColumnIndex("simid");
            int iSubId = c.getColumnIndex("sub_id");
            int iDate = c.getColumnIndex("date");
            while (c.moveToNext()) {
                int simId = -1;
                if (iSim >= 0 && !c.isNull(iSim)) simId = c.getInt(iSim);
                if (simId < 0 && iSubId >= 0 && !c.isNull(iSubId)) simId = c.getInt(iSubId);
                list.add(new CallRow(
                        iId >= 0 ? c.getLong(iId) : -1,
                        iNum >= 0 ? c.getString(iNum) : "",
                        iFmt >= 0 ? c.getString(iFmt) : "",
                        iIso >= 0 ? c.getString(iIso) : "",
                        iGeo >= 0 ? c.getString(iGeo) : "",
                        iNorm >= 0 ? c.getString(iNorm) : "",
                        iMatch >= 0 ? c.getString(iMatch) : "",
                        iSub >= 0 ? c.getString(iSub) : "",
                        simId,
                        iDate >= 0 ? c.getLong(iDate) : 0));
            }
        }
        return list;
    }

    private static boolean belongsToSim(CallRow r, Set<Integer> subIds, Set<String> targetIccids) {
        if (r.simId >= 0 && subIds.contains(r.simId)) return true;
        for (String icc : targetIccids) {
            if (CallRepairPolicy.iccidMatches(r.subIccid, icc)) return true;
        }
        return false;
    }

    private static int countStaleDialer(List<PlannedRow> planned, Set<String> staleLookupKeys) {
        int count = 0;
        String annDb = resolveExisting(DIALER_ANNOTATED_DBS);
        if (!annDb.isEmpty() && !planned.isEmpty()) {
            Set<Long> ids = new HashSet<>();
            for (PlannedRow p : planned) ids.add(p.row.id);
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(annDb, null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                 Cursor c = db.rawQuery("SELECT _id FROM AnnotatedCallLog", null)) {
                while (c.moveToNext()) {
                    if (ids.contains(c.getLong(0))) count++;
                }
            } catch (Throwable ignored) {}
        }
        String lkpDb = resolveExisting(DIALER_LOOKUP_DBS);
        if (!lkpDb.isEmpty() && !staleLookupKeys.isEmpty()) {
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(lkpDb, null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                 Cursor c = db.rawQuery("SELECT normalized_number FROM PhoneLookupHistory", null)) {
                while (c.moveToNext()) {
                    if (staleLookupKeys.contains(nz(c.getString(0)))) count++;
                }
            } catch (Throwable ignored) {}
        }
        return count;
    }

    private static int countSmsIssues(Set<String> knownTargetNumbers, String targetIso) {
        if ("CN".equals(targetIso)) return 0;
        String bugleDb = resolveExisting(BUGLE_DBS);
        if (bugleDb.isEmpty() || knownTargetNumbers.isEmpty()) return 0;
        int bad = 0;
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(bugleDb, null,
                SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
             Cursor c = db.rawQuery("SELECT normalized_destination, send_destination FROM participants", null)) {
            while (c.moveToNext()) {
                String norm = nz(c.getString(0));
                String send = nz(c.getString(1));
                if (norm.startsWith("+86") && knownTargetNumbers.contains(send)) bad++;
            }
        } catch (Throwable ignored) {}
        return bad;
    }

    private static String executeRepair(List<PlannedRow> planned, Set<String> staleLookupKeys,
                                        String backupRoot) throws Exception {
        String calllogDb = resolveExisting(CALLLOG_DBS);
        if (calllogDb.isEmpty()) {
            throw new IllegalStateException("找不到通话记录数据库（已检查 /data/data 与 /data_mirror）");
        }
        String annDb = resolveExisting(DIALER_ANNOTATED_DBS);
        String lkpDb = resolveExisting(DIALER_LOOKUP_DBS);

        Map<String, StructStat> stats = new HashMap<>();
        for (String p : new String[]{calllogDb, annDb, lkpDb}) {
            if (!p.isEmpty()) stats.put(p, Os.stat(p));
        }

        execQuiet("am", "force-stop", "com.google.android.dialer");
        execQuiet("am", "force-stop", "com.android.providers.contacts");

        String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File backupDir = new File(backupRoot, "history-backup-" + ts);
        if (!backupDir.exists() && !backupDir.mkdirs()) {
            throw new IllegalStateException("无法创建备份目录: " + backupDir);
        }
        backupDbBundle(calllogDb, backupDir);
        if (!annDb.isEmpty()) backupDbBundle(annDb, backupDir);
        if (!lkpDb.isEmpty()) backupDbBundle(lkpDb, backupDir);
        fixDirOwnership(backupDir, backupRoot);

        long now = System.currentTimeMillis();
        if (!planned.isEmpty()) {
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(calllogDb, null,
                    SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS)) {
                db.beginTransaction();
                try {
                    for (PlannedRow item : planned) {
                        ContentValues cv = new ContentValues();
                        cv.put("countryiso", item.plan.newIso);
                        cv.put("formatted_number", item.plan.newFormatted);
                        cv.put("normalized_number", item.plan.newNormalized);
                        cv.put("matched_number", item.plan.newMatched);
                        cv.put("geocoded_location", item.plan.newGeo);
                        cv.put("last_modified", now);
                        db.update("calls", cv, "_id=?", new String[]{Long.toString(item.row.id)});
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }
        }

        if (!annDb.isEmpty()) {
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(annDb, null,
                    SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS)) {
                db.beginTransaction();
                try {
                    db.delete("AnnotatedCallLog", null, null);
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }
        }

        if (!lkpDb.isEmpty() && !staleLookupKeys.isEmpty()) {
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(lkpDb, null,
                    SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS)) {
                db.beginTransaction();
                try {
                    for (String key : staleLookupKeys) {
                        db.delete("PhoneLookupHistory", "normalized_number=?", new String[]{key});
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }
        }

        for (Map.Entry<String, StructStat> e : stats.entrySet()) {
            restoreDbBundleOwnership(e.getKey(), e.getValue());
        }
        execQuiet("sh", "-c", "content query --uri content://call_log/calls --projection _id --where '_id=-1' >/dev/null 2>&1");
        return backupDir.getAbsolutePath();
    }

    private static void backupDbBundle(String dbPath, File backupDir) throws Exception {
        for (String suffix : new String[]{"", "-journal", "-wal", "-shm"}) {
            File src = new File(dbPath + suffix);
            if (!src.exists()) continue;
            File dst = new File(backupDir, src.getName());
            try (FileInputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
        }
    }

    private static void fixDirOwnership(File dir, String referencePath) {
        try {
            StructStat ref = Os.stat(referencePath);
            Os.chown(dir.getAbsolutePath(), ref.st_uid, ref.st_gid);
            Os.chmod(dir.getAbsolutePath(), 0700);
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    Os.chown(f.getAbsolutePath(), ref.st_uid, ref.st_gid);
                    Os.chmod(f.getAbsolutePath(), 0600);
                }
            }
            execQuiet("restorecon", "-R", dir.getAbsolutePath());
        } catch (Throwable ignored) {}
    }

    private static void restoreDbBundleOwnership(String dbPath, StructStat st) {
        for (String suffix : new String[]{"", "-journal", "-wal", "-shm"}) {
            File f = new File(dbPath + suffix);
            if (!f.exists()) continue;
            try {
                Os.chown(f.getAbsolutePath(), st.st_uid, st.st_gid);
                Os.chmod(f.getAbsolutePath(), st.st_mode & 0777);
                if (!f.getAbsolutePath().startsWith("/data_mirror/")) {
                    execQuiet("restorecon", f.getAbsolutePath());
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void execQuiet(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.waitFor();
        } catch (Throwable ignored) {}
    }

    private static Locale resolveDeviceLocale() {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            String tag = nz((String) get.invoke(null, "persist.sys.locale", ""));
            if (tag.isEmpty()) tag = nz((String) get.invoke(null, "ro.product.locale", ""));
            if (!tag.isEmpty()) return Locale.forLanguageTag(tag.replace('_', '-'));
        } catch (Throwable ignored) {}
        return Locale.SIMPLIFIED_CHINESE;
    }

    private static final class GeoHelper {
        private final Locale locale;
        private Object pnu, geo;
        private Method parse, getCountryCodeForRegion, getDesc;

        GeoHelper(Locale locale) {
            this.locale = locale;
            try {
                Class<?> pnuCls = Class.forName("com.android.i18n.phonenumbers.PhoneNumberUtil");
                Class<?> pnCls = Class.forName("com.android.i18n.phonenumbers.Phonenumber$PhoneNumber");
                pnu = pnuCls.getMethod("getInstance").invoke(null);
                parse = pnuCls.getMethod("parse", CharSequence.class, String.class);
                getCountryCodeForRegion = pnuCls.getMethod("getCountryCodeForRegion", String.class);
                Class<?> geoCls = Class.forName("com.android.i18n.phonenumbers.geocoding.PhoneNumberOfflineGeocoder");
                geo = geoCls.getMethod("getInstance").invoke(null);
                getDesc = geoCls.getMethod("getDescriptionForNumber", pnCls, Locale.class);
            } catch (Throwable ignored) {}
        }

        String dialPrefix(String region) {
            try {
                if (pnu == null || getCountryCodeForRegion == null) return "";
                int cc = (Integer) getCountryCodeForRegion.invoke(pnu, region);
                return cc > 0 ? "+" + cc : "";
            } catch (Throwable e) {
                return "";
            }
        }

        String describe(String number, String region) {
            try {
                if (pnu == null || geo == null) return "";
                Object pn = parse.invoke(pnu, number, region);
                return pn == null ? "" : nz((String) getDesc.invoke(geo, pn, locale));
            } catch (Throwable e) {
                return "";
            }
        }
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }

    private static String esc(String s) {
        return nz(s).replace("|", "/").replace('\r', ' ').replace('\n', ' ');
    }
}
