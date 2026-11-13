package io.github.wificalling.simcontrol;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Bridges UI actions to Root app_process execution of HistoryRepairCli. */
final class HistoryRepair {
    private HistoryRepair() {}

    static final class PreviewRow {
        final long id, date;
        final String number, oldIso, oldGeo, oldNorm, newIso, newGeo, newNorm, newFmt, reason;

        PreviewRow(long id, long date, String number, String oldIso, String oldGeo, String oldNorm,
                   String newIso, String newGeo, String newNorm, String newFmt, String reason) {
            this.id = id;
            this.date = date;
            this.number = number;
            this.oldIso = oldIso;
            this.oldGeo = oldGeo;
            this.oldNorm = oldNorm;
            this.newIso = newIso;
            this.newGeo = newGeo;
            this.newNorm = newNorm;
            this.newFmt = newFmt;
            this.reason = reason;
        }
    }

    static final class ScanResult {
        final int totalCalls, repairableCalls, crossSimMatches, dialerCacheCount, smsIssues;
        final List<PreviewRow> rows;

        ScanResult(int totalCalls, int repairableCalls, int crossSimMatches, int dialerCacheCount,
                   int smsIssues, List<PreviewRow> rows) {
            this.totalCalls = totalCalls;
            this.repairableCalls = repairableCalls;
            this.crossSimMatches = crossSimMatches;
            this.dialerCacheCount = dialerCacheCount;
            this.smsIssues = smsIssues;
            this.rows = rows;
        }

        String formatSummary() {
            StringBuilder sb = new StringBuilder();
            sb.append("通话记录总计 ").append(totalCalls).append(" 条 · 需修复 ").append(repairableCalls).append(" 条");
            if (crossSimMatches > 0) sb.append("（含跨卡同号 ").append(crossSimMatches).append(" 条）");
            sb.append("\nDialer 缓存待清理/重建：").append(dialerCacheCount).append(" 条");
            sb.append("\n短信异常号码：").append(smsIssues).append(" 条");
            DateFormat df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
            for (PreviewRow r : rows) {
                sb.append("\n\n#").append(r.id).append(" · ").append(df.format(new Date(r.date)))
                        .append("\n号码：").append(r.number)
                        .append("\n原状态：").append(r.oldIso.isEmpty() ? "空" : r.oldIso)
                        .append(r.oldGeo.isEmpty() ? "" : " · " + r.oldGeo)
                        .append(r.oldNorm.isEmpty() ? "" : " (" + r.oldNorm + ")")
                        .append("\n修复为：").append(r.newIso)
                        .append(r.newGeo.isEmpty() ? "" : " · " + r.newGeo)
                        .append(" · ").append(r.newFmt)
                        .append(r.newNorm.isEmpty() ? "" : " (" + r.newNorm + ")")
                        .append("\n原因：").append(r.reason);
            }
            return sb.toString();
        }
    }

    static final class RepairResult {
        final int updatedCalls, clearedDialer, purgedKeys;
        final String backupDir;

        RepairResult(int updatedCalls, int clearedDialer, int purgedKeys, String backupDir) {
            this.updatedCalls = updatedCalls;
            this.clearedDialer = clearedDialer;
            this.purgedKeys = purgedKeys;
            this.backupDir = backupDir;
        }
    }

    private static NativeTools.Output execSuMaster(String script) throws Exception {
        Process p = new ProcessBuilder("su", "-mm", "-c", script).redirectErrorStream(true).start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = p.getInputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                int keep = Math.min(n, Math.max(0, 1024 * 1024 - out.size()));
                out.write(buf, 0, keep);
            }
        }
        return new NativeTools.Output(p.waitFor(), out.toString("UTF-8"));
    }

    private static String runCli(Context c, String mode, int targetSlot, String targetIso,
                                 int s0Sub, int s1Sub, boolean includeCross) throws Exception {
        File filesDir = c.createDeviceProtectedStorageContext().getFilesDir();
        if (!filesDir.exists()) filesDir.mkdirs();
        String cmd = "CLASSPATH=" + NativeTools.quote(c.getPackageCodePath())
                + " /system/bin/app_process /system/bin "
                + HistoryRepairCli.class.getName() + " "
                + NativeTools.quote(mode) + " "
                + targetSlot + " "
                + NativeTools.quote(targetIso) + " "
                + s0Sub + " "
                + s1Sub + " "
                + (includeCross ? "1" : "0") + " "
                + NativeTools.quote(filesDir.getAbsolutePath());
        NativeTools.Output out = execSuMaster(cmd);
        if (out.code != 0 && !out.text.contains("ERR|")
                && !out.text.contains("SUMMARY|") && !out.text.contains("REPAIRED|")) {
            out = NativeTools.shell(cmd);
        }
        for (String line : out.text.replace("\r", "").split("\n")) {
            if (line.startsWith("ERR|")) {
                throw new IllegalStateException(line.substring(4));
            }
        }
        if (out.code != 0) {
            throw new IllegalStateException("Root 修复器执行失败（" + out.code + "）：" + out.text);
        }
        return out.text.replace("\r", "");
    }

    static ScanResult scan(Context c, int targetSlot, String targetIso,
                           int s0Sub, int s1Sub, boolean includeCross) throws Exception {
        String text = runCli(c, "scan", targetSlot, targetIso, s0Sub, s1Sub, includeCross);
        int total = 0, repairable = 0, cross = 0, dialer = 0, sms = 0;
        List<PreviewRow> rows = new ArrayList<>();
        boolean sawEnd = false;
        for (String line : text.split("\n")) {
            if (line.startsWith("SUMMARY|")) {
                String[] p = line.split("\\|", -1);
                total = Integer.parseInt(p[1]);
                repairable = Integer.parseInt(p[2]);
                cross = Integer.parseInt(p[3]);
                dialer = Integer.parseInt(p[4]);
                sms = Integer.parseInt(p[5]);
            } else if (line.startsWith("ROW|")) {
                String[] p = line.split("\\|", -1);
                rows.add(new PreviewRow(
                        Long.parseLong(p[1]), Long.parseLong(p[2]),
                        p[3], p[4], p[5], p[6], p[7], p[8], p[9], p[10], p[11]));
            } else if (line.equals("END|0")) {
                sawEnd = true;
            }
        }
        if (!sawEnd) throw new IllegalStateException("扫描输出不完整：" + text);
        return new ScanResult(total, repairable, cross, dialer, sms, rows);
    }

    static RepairResult repair(Context c, int targetSlot, String targetIso,
                               int s0Sub, int s1Sub, boolean includeCross) throws Exception {
        String text = runCli(c, "repair", targetSlot, targetIso, s0Sub, s1Sub, includeCross);
        for (String line : text.split("\n")) {
            if (line.startsWith("REPAIRED|")) {
                String[] p = line.split("\\|", -1);
                return new RepairResult(
                        Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                        Integer.parseInt(p[3]), p[4]);
            }
        }
        throw new IllegalStateException("修复输出异常：" + text);
    }
}
