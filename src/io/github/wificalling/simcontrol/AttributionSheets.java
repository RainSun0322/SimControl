package io.github.wificalling.simcontrol;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

/** Bottom sheets and home-card controls for Scheme-A region rules and call history repair. */
final class AttributionSheets {
    private static final String[] customRepairIso = {"", ""};
    private static boolean includeCrossSim = true;
    private static int lastScanSlot = -1;
    private static HistoryRepair.ScanResult lastScan;
    private static String lastNotice = "";

    private AttributionSheets() {}

    static void homeRow(MainActivity a, LinearLayout card, int s) {
        LinearLayout row = a.row();
        row.setPadding(0, a.dp(4), 0, a.dp(2));

        LinearLayout left = a.column();
        left.setPadding(0, a.dp(8), a.dp(8), a.dp(8));
        a.text(left, "地区设置  ›", 16, a.ink);
        TextView detail = a.text(left, slotSummary(a.state, s), 12, a.muted);
        detail.setMaxLines(2);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        left.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(a.soft), null, null));
        left.setOnClickListener(v -> {
            if (!a.working) openRegionSheet(a, s);
        });
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 3f));

        Button reset = new Button(a);
        reset.setText("重设历史");
        reset.setSingleLine(true);
        reset.setAllCaps(false);
        reset.setTextSize(13);
        reset.setTextColor(a.accent);
        reset.setMinWidth(0);
        reset.setMinimumWidth(0);
        reset.setMinHeight(a.dp(48));
        reset.setMinimumHeight(a.dp(48));
        reset.setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(6));
        reset.setBackground(a.shape(a.soft, 12));
        reset.setEnabled(!a.working);
        reset.setOnClickListener(v -> {
            if (!a.working) openResetHistorySheet(a, s);
        });
        a.controls.add(reset);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, -2, 1f);
        rlp.setMargins(a.dp(6), 0, 0, 0);
        row.addView(reset, rlp);

        card.addView(row);
    }

    static String slotSummary(Bundle b, int s) {
        if (!b.getBoolean("netCountryFix", true)) return "方案 A 已关闭";
        String k = Contract.k(s, "");
        int mode = b.getInt(k + "netCountryMode", CountryPolicy.NET_MODE_AUTO);
        if (mode == CountryPolicy.NET_MODE_OFF) return "本卡已关闭地区修正";
        String target = resolvedSlotTarget(b, s);
        String prefix = mode == CountryPolicy.NET_MODE_ALWAYS ? "始终设为 " : "关蜂窝时设为 ";
        String targetText = target.isEmpty() ? "跟随 SIM" : StatusViewModel.country(target);
        if (!b.getBoolean("netCountryReady")) return prefix + targetText + "（待重启激活）";
        String actual = b.getString(k + "netCountryActual", "").trim().toUpperCase(Locale.ROOT);
        return actual.isEmpty() ? prefix + targetText : prefix + targetText + " · 实测 " + actual;
    }

    static void openRegionSheet(MainActivity a, int s) {
        Bundle b = a.state;
        String k = Contract.k(s, "");
        boolean netReady = b.getBoolean("netCountryReady");
        boolean fixEnabled = b.getBoolean("netCountryFix", true);
        int curMode = b.getInt(k + "netCountryMode", CountryPolicy.NET_MODE_AUTO);
        String curIso = b.getString(k + "netCountry", "");
        String vfcIso = b.getBoolean(k + "fixCountry", true) ? b.getString(k + "country", "") : "";
        String simIso = b.getString(k + "simCountry", "");

        LinearLayout sheet = a.sheet("卡 " + (s + 1) + " · 地区设置");
        a.kv(sheet, "方案 A 状态", netReady
                ? "已激活 · " + b.getString("phoneBuild", "")
                : "待重启激活（设置保存后重启手机自动生效）");
        if (netReady) {
            a.kv(sheet, "基带 Locale", formatIso(b.getString(k + "localeCountry", ""), "空（未注册蜂窝）"));
            a.kv(sheet, "系统实测", formatIso(b.getString(k + "netCountryActual", ""), "空"));
            a.kv(sheet, "系统检测器", b.getString("detectorCountry", "未读取"));
        }

        Switch globalFix = new Switch(a);
        globalFix.setText("启用方案 A 网络国家码修正（全局）");
        globalFix.setTextSize(15);
        globalFix.setTextColor(a.ink);
        globalFix.setPadding(0, a.dp(10), 0, a.dp(6));
        globalFix.setMinHeight(a.dp(48));
        globalFix.setChecked(fixEnabled);
        sheet.addView(globalFix, new LinearLayout.LayoutParams(-1, -2));
        a.text(sheet, "防止无蜂窝卡槽回落至它卡或紧急国家码，配置写入加密存储与 Settings.Global，重启后自动保持正常。", 12, a.muted);

        LinearLayout field = a.column();
        final int[] modeHolder = {curMode};
        SettingsSheets.select(a, sheet, "本卡修正策略",
                new String[]{"关蜂窝时自动修正（推荐）", "始终强制指定国家码", "关闭此卡修正"},
                curMode, pos -> {
                    modeHolder[0] = pos;
                    field.setVisibility(pos == CountryPolicy.NET_MODE_OFF ? View.GONE : View.VISIBLE);
                });

        AutoCompleteTextView code = countryInput(a, "自定义两字母国家码（留空自动解析，如 GB）", curIso);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.setMargins(0, a.dp(6), 0, a.dp(6));
        field.addView(code, clp);
        a.text(field, "自动解析顺序：自定义 > VoWiFi 国家码（" + (vfcIso.isEmpty() ? "未设" : vfcIso)
                + "） > SIM 归属（" + (simIso.isEmpty() ? "未知" : simIso) + "）", 12, a.muted);
        if (b.getInt(k + "radio", -1) != 0) {
            a.text(field, "提示：本卡当前蜂窝已开启，仅“始终强制指定国家码”会在有蜂窝时覆盖系统返回。", 12, a.muted);
        }
        sheet.addView(field);
        field.setVisibility(curMode == CountryPolicy.NET_MODE_OFF ? View.GONE : View.VISIBLE);

        if (netReady) {
            a.button(sheet, "立即同步并刷新系统检测", false, () -> syncAndReopen(a, s));
        }

        a.button(sheet, "保存地区设置", true, () -> {
            try {
                String norm = parseIsoInput(code.getText().toString());
                if (modeHolder[0] == CountryPolicy.NET_MODE_ALWAYS && norm.isEmpty()
                        && vfcIso.isEmpty() && simIso.isEmpty()) {
                    throw new IllegalArgumentException("当前无法自动推断国家码，请明确填写两位代码（如 GB）");
                }
                Bundle patch = new Bundle();
                patch.putBoolean("netCountryFix", globalFix.isChecked());
                patch.putInt(k + "netCountryMode", modeHolder[0]);
                patch.putString(k + "netCountry", norm);
                saveAndSync(a, patch);
            } catch (Exception e) {
                a.toast(e.getMessage());
            }
        });
    }

    static void openResetHistorySheet(MainActivity a, int s) {
        if (lastScanSlot != s) {
            lastScanSlot = s;
            lastScan = null;
            lastNotice = "";
        }
        Bundle b = a.state;
        String slotTarget = resolvedSlotTarget(b, s);
        String effectiveIso = CountryPolicy.targetNetworkIso(customRepairIso[s], slotTarget,
                b.getString(Contract.k(s, "simCountry"), ""), "");

        LinearLayout sheet = a.sheet("卡 " + (s + 1) + " · 重设历史归属地");
        a.text(sheet, "扫描通话记录 calllog.db 与 Google 拨号盘缓存，修正错标的归属地、区号与 +86 标准化号码；写入前自动完整备份。", 12, a.muted);
        a.kv(sheet, "当前卡槽", "卡 " + (s + 1) + " · " + b.getString(Contract.k(s, "simName"), "SIM " + (s + 1)));
        a.kv(sheet, "自动目标国家", slotTarget.isEmpty() ? "未解析（请在下方输入）" : StatusViewModel.country(slotTarget));

        AutoCompleteTextView code = countryInput(a,
                "可选覆盖国家码（留空跟随本卡" + (slotTarget.isEmpty() ? "" : " " + slotTarget) + "）",
                customRepairIso[s]);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.setMargins(0, a.dp(6), 0, a.dp(6));
        sheet.addView(code, clp);

        CheckBox crossBox = SettingsSheets.check(a, sheet, "同时修正其他卡下相同号码的误标记录", includeCrossSim);
        crossBox.setOnCheckedChangeListener((v, checked) -> {
            includeCrossSim = checked;
            lastScan = null;
        });

        a.button(sheet, "扫描预览（只读）", false, () -> {
            try {
                String targetIso = resolveRepairIso(code, slotTarget, s);
                scanHistory(a, s, targetIso);
            } catch (Exception e) {
                a.toast(e.getMessage());
            }
        });

        a.button(sheet, "重设并修复旧纪录", true, () -> {
            try {
                String targetIso = resolveRepairIso(code, slotTarget, s);
                confirmRepair(a, s, targetIso);
            } catch (Exception e) {
                a.toast(e.getMessage());
            }
        });

        if (!lastNotice.isEmpty()) {
            a.text(sheet, lastNotice, 13, a.accent);
        }
        if (lastScan != null) {
            a.kv(sheet, "扫描统计", "通话 " + lastScan.totalCalls + " 条 · 需修复 "
                    + lastScan.repairableCalls + " 条（跨卡同号 " + lastScan.crossSimMatches + " 条）\nDialer 缓存待刷 "
                    + lastScan.dialerCacheCount + " 条 · 短信异常 " + lastScan.smsIssues + " 条");
            if (lastScan.repairableCalls > 0) {
                a.expandable(sheet, "查看待修复明细（" + lastScan.repairableCalls + " 条）",
                        lastScan.formatSummary(), "repair.preview." + s + "." + effectiveIso);
            }
        }
    }

    private static AutoCompleteTextView countryInput(MainActivity a, String hint, String value) {
        AutoCompleteTextView code = new AutoCompleteTextView(a);
        code.setSingleLine(true);
        code.setTextColor(a.ink);
        code.setHintTextColor(a.muted);
        code.setTextSize(15);
        code.setHint(hint);
        code.setText(value);
        code.setThreshold(1);
        code.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
        code.setBackground(a.shape(a.soft, 10));
        ArrayList<String> names = new ArrayList<>();
        for (String iso : Locale.getISOCountries()) {
            names.add(iso + " · " + new Locale("", iso).getDisplayCountry(Locale.SIMPLIFIED_CHINESE));
        }
        Collections.sort(names);
        code.setAdapter(new ArrayAdapter<String>(a, android.R.layout.simple_dropdown_item_1line, names));
        return code;
    }

    private static String parseIsoInput(String text) {
        String raw = text == null ? "" : text.trim();
        if (raw.isEmpty()) return "";
        String norm = raw.contains(" · ")
                ? CountryPolicy.normalize(raw.substring(0, raw.indexOf(" · ")))
                : CountryPolicy.normalize(raw);
        if (norm.isEmpty()) throw new IllegalArgumentException("请填写有效的两位国家码（例如 GB）");
        return norm;
    }

    private static String resolveRepairIso(EditText codeField, String slotTarget, int s) {
        String manual = parseIsoInput(codeField.getText().toString());
        customRepairIso[s] = manual;
        String effective = manual.isEmpty() ? slotTarget : manual;
        if (effective.isEmpty()) throw new IllegalArgumentException("无法解析目标国家码，请输入两位代码（如 GB）");
        return effective;
    }

    private static void saveAndSync(MainActivity a, Bundle patch) {
        a.dismiss();
        a.job(() -> {
            Bundle saved = Contract.call(a, "saveNetCountry", patch);
            if (saved.getBoolean("netCountryReady")) {
                Rpc.request(a, "phone", "syncCountry", -1, null, saved.getLong("epoch"));
                saved = Contract.call(a, "snapshot", null);
            }
            a.state = saved;
        }, () -> a.toast(a.state.getBoolean("netCountryReady")
                ? "地区设置已保存并生效"
                : "地区设置已持久保存；重启手机后自动激活"));
    }

    private static void syncAndReopen(MainActivity a, int s) {
        a.dismiss();
        a.job(() -> {
            Bundle cur = Contract.call(a, "snapshot", null);
            Rpc.request(a, "phone", "syncCountry", -1, null, cur.getLong("epoch"));
            a.state = Contract.call(a, "snapshot", null);
        }, () -> {
            a.toast("已同步并刷新系统检测");
            openRegionSheet(a, s);
        });
    }

    private static void scanHistory(MainActivity a, int s, String targetIso) {
        final int s0Sub = a.state.getInt("s0.subId", -1);
        final int s1Sub = a.state.getInt("s1.subId", -1);
        a.dismiss();
        a.job(() -> {
            lastScanSlot = s;
            lastScan = HistoryRepair.scan(a, s, targetIso, s0Sub, s1Sub, includeCrossSim);
            lastNotice = "扫描完成（目标 " + StatusViewModel.country(targetIso) + "）：共 "
                    + lastScan.totalCalls + " 条通话，需修复 " + lastScan.repairableCalls
                    + " 条；Dialer 待清理缓存 " + lastScan.dialerCacheCount + " 条。";
        }, () -> openResetHistorySheet(a, s));
    }

    private static void confirmRepair(MainActivity a, int s, String targetIso) {
        new AlertDialog.Builder(a)
                .setTitle("确认重设旧通话记录")
                .setMessage("将以目标国家码 " + StatusViewModel.country(targetIso)
                        + " 修正匹配到的错标通话记录，并清理 Google 拨号盘缓存以便重建正确归属地。\n\n写入前会自动将原数据库完整备份到模块数据目录，需授权 Root 权限。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开始重设", (d, w) -> {
                    final int s0Sub = a.state.getInt("s0.subId", -1);
                    final int s1Sub = a.state.getInt("s1.subId", -1);
                    a.dismiss();
                    a.job(() -> {
                        HistoryRepair.RepairResult res = HistoryRepair.repair(
                                a, s, targetIso, s0Sub, s1Sub, includeCrossSim);
                        lastScanSlot = s;
                        lastScan = HistoryRepair.scan(
                                a, s, targetIso, s0Sub, s1Sub, includeCrossSim);
                        lastNotice = "重设完成：已更新 " + res.updatedCalls + " 条通话记录，清理 Dialer 缓存 "
                                + res.clearedDialer + " 条 / " + res.purgedKeys + " 个号码缓存。\n备份路径：" + res.backupDir;
                    }, () -> {
                        a.toast("历史归属地已重设完成");
                        openResetHistorySheet(a, s);
                    });
                })
                .show();
    }

    private static String resolvedSlotTarget(Bundle b, int s) {
        String k = Contract.k(s, "");
        String vfc = b.getBoolean(k + "fixCountry", true) ? b.getString(k + "country", "") : "";
        return CountryPolicy.targetNetworkIso(
                b.getString(k + "netCountry", ""), vfc,
                b.getString(k + "simCountry", ""), b.getString(k + "netCountryTarget", ""));
    }

    private static String formatIso(String iso, String emptyText) {
        String s = iso == null ? "" : iso.trim();
        return s.isEmpty() ? emptyText : StatusViewModel.country(s);
    }
}
