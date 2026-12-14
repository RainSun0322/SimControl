package io.github.wificalling.simcontrol.venus;

import android.app.*;
import android.os.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import java.io.*;
import java.util.concurrent.*;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final String[] modes = {"仅 Wi-Fi", "蜂窝优先", "Wi-Fi 优先"};
    private LinearLayout content;
    private TextView info;
    private boolean busy;
    private final Runnable poll = () -> request("");

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private TextView label(LinearLayout parent, String value, int size) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(0xff18304a);
        v.setPadding(0, dp(6), 0, dp(6));
        parent.addView(v);
        return v;
    }

    private void button(LinearLayout parent, String title, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(title);
        b.setOnClickListener(v -> action.run());
        parent.addView(b);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20),dp(24),dp(20),dp(24));
        scroll.setBackgroundColor(0xfff0f5fa);
        scroll.addView(page);
        label(page, "双卡网络与 VoWiFi", 25);
        info = label(page, "小米 11 · 正在读取电话服务", 14);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        page.addView(content);
        button(page, "刷新状态", poll);
        setContentView(scroll);
    }

    @Override protected void onResume() { super.onResume(); request(""); }
    @Override protected void onPause() { ui.removeCallbacks(poll); super.onPause(); }
    @Override protected void onDestroy() { worker.shutdownNow(); super.onDestroy(); }

    private void request(String args) {
        if (busy) return;
        busy = true;
        ui.removeCallbacks(poll);
        info.setText(args.isEmpty() ? "正在读取电话服务…" : "正在切换并核对状态…");
        String apk = getApplicationInfo().sourceDir;
        worker.execute(() -> {
            java.lang.Process proc = null;
            try {
                String cmd = "CLASSPATH='" + apk.replace("'", "'\\''") +
                        "' app_process /system/bin " + VenusBridge.class.getName() + " " + args;
                proc = new ProcessBuilder("su","-c",cmd).redirectErrorStream(true).start();
                java.lang.Process child = proc;
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
                FutureTask<String> captured = new FutureTask<>(() -> readOutput(child.getInputStream()));
                Thread reader = new Thread(captured, "venus-output-reader");
                reader.setDaemon(true);
                reader.start();
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0 || !proc.waitFor(remaining, TimeUnit.NANOSECONDS))
                    throw new IOException("Root 请求超时");
                remaining = deadline - System.nanoTime();
                if (remaining <= 0) throw new IOException("Root 请求超时");
                String output;
                try {
                    output = captured.get(remaining, TimeUnit.NANOSECONDS);
                } catch (TimeoutException e) {
                    throw new IOException("Root 请求超时", e);
                } catch (ExecutionException e) {
                    throw new IOException("读取 Root 响应失败", e.getCause());
                }
                JSONObject data = null;
                try (BufferedReader lines = new BufferedReader(new StringReader(output))) {
                    String line;
                    while ((line = lines.readLine()) != null)
                        if (line.startsWith("{")) data = new JSONObject(line);
                }
                if (data == null) throw new IOException("请在 Root 管理器中授权「双卡网络 · 小米 11」后刷新");
                JSONObject result = data;
                ui.post(() -> render(result, result.optString("error",""), !args.isEmpty()));
            } catch (Exception e) {
                ui.post(() -> render(null, e.getMessage(), false));
            } finally {
                if (proc != null) {
                    if (proc.isAlive()) proc.destroyForcibly();
                    try { proc.getInputStream().close(); } catch (IOException ignored) { }
                }
            }
        });
    }

    private String readOutput(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (InputStream stream = input) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) != -1) output.write(buffer, 0, count);
        }
        return output.toString("UTF-8");
    }

    private void render(JSONObject data, String error, boolean changed) {
        busy = false;
        if (isDestroyed()) return;
        content.removeAllViews();
        if (data == null || !error.isEmpty()) { info.setText(error); return; }
        info.setText(data.optString("warning", "小米 11 · " +
                android.text.format.DateFormat.format("HH:mm:ss", System.currentTimeMillis()) + " 已更新"));
        for (int s = 0; s < 2; s++) card(s, data.optJSONObject("sim"+s));
        if (changed && hasWindowFocus()) ui.postDelayed(poll, 8000);
    }

    private String state(JSONObject sim, String key) {
        return !sim.has(key) ? "未知" : sim.optBoolean(key) ? "开" : "关";
    }

    private void card(int slot, JSONObject sim) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16),dp(10),dp(16),dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xffffffff);
        bg.setCornerRadius(dp(18));
        box.setBackground(bg);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1,-2);
        layout.setMargins(0,dp(12),0,dp(12));
        content.addView(box,layout);
        int id = sim.optInt("sub",-1);
        String title = "SIM " + (slot+1);
        label(box, title + (id < 0 ? "  ·  无活动订阅" : ""), 20);
        if (id < 0) return;
        label(box, "IMS " + (!sim.has("ims") ? "未知" : sim.optBoolean("ims") ? "已注册" : "待注册")
                + "   ·   Wi-Fi 语音 " + state(sim,"wifiVoice") + "   ·   LTE 语音 " + state(sim,"lteVoice"), 14);
        String prefix = slot + " " + id + " ";
        label(box, "Wi-Fi 短信 " + state(sim,"wifiSms") + "   ·   LTE 短信 " + state(sim,"lteSms"), 14);
        String[] keys = {"radio","wfc","roaming","data"}, names = {"蜂窝搜索","Wi-Fi 通话","漫游时使用 Wi-Fi 通话","移动数据"};
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i], name = names[i];
            if (!sim.has(key)) { label(box,name+" · "+sim.optString(key+"Error"),14); continue; }
            boolean on = sim.optBoolean(key);
            if ("radio".equals(key)||"wfc".equals(key)) {
                label(box,name+" · "+state(sim,key),15);
                continue;
            }
            button(box,name + "   ·   " + state(sim,key), () -> {
                if (busy) return;
                ui.removeCallbacks(poll);
                new AlertDialog.Builder(this).setTitle(title + " · " + (on ? "关闭" : "开启") + name)
                    .setMessage("应用到当前卡槽？")
                    .setNegativeButton("取消",null)
                    .setPositiveButton("确定",(d,w) -> request(prefix + key + (on ? " 0" : " 1"))).show();
            });
        }
        button(box,"管理蜂窝与 Wi-Fi 通话",()->{
            startActivity(new android.content.Intent().setClassName(this,"io.github.wificalling.simcontrol.MainActivity")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
        });
        for (String field : new String[]{"mode","roamMode"}) {
        int mode = sim.optInt(field,-1);
        String caption = field.equals("mode") ? "本地通话偏好" : "漫游通话偏好";
        if (mode >= 0 && mode < modes.length)
            button(box,caption + "   ·   " + modes[mode], () -> {
                if (busy) return;
                ui.removeCallbacks(poll);
                new AlertDialog.Builder(this).setTitle(title + " · " + caption)
                    .setSingleChoiceItems(modes,mode,(d,w) -> { d.dismiss(); if (w != mode) request(prefix+field+" "+w); })
                    .show();
            });
        }
    }
}
