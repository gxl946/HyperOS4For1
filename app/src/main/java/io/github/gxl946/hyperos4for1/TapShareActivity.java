package io.github.gxl946.hyperos4for1;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.DecimalFormat;
import java.util.List;
import java.util.Locale;

/** 仿澎湃 4「贴贴分享」接收弹窗，由 NfcDispatchHooks 读到 K80 Union T4T 标签后拉起。 */
public class TapShareActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TapShareSession session;
    private String peerIp;
    private int peerPort = 443;
    private String peerName = "附近的小米设备";
    private String taskId = "";
    private String requestTitle = "";
    private String requestSummary = "";
    private boolean requestReady;
    private boolean handled;
    private boolean alive;

    private TextView statusView;
    private TextView detailView;
    private Button acceptBtn;
    private Button rejectBtn;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        alive = true;
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        getWindow().setStatusBarColor(Color.TRANSPARENT);

        peerIp = safe(getIntent().getStringExtra("peer_ip"));
        peerPort = getIntent().getIntExtra("peer_port", 443);
        peerName = safe(getIntent().getStringExtra("peer_name"));
        if (peerName.isEmpty()) peerName = "附近的小米设备";

        buildUi();
        if (getIntent().getBooleanExtra("peer_p2p", false)) {
            requestReady = false;
            detailView.setText("对方当前走的是点对点直连");
            statusView.setText("请两台手机连接同一 Wi-Fi 或热点后再贴一贴");
            rejectBtn.setText("关闭");
            return;
        }
        session = new TapShareSession(peerIp, peerPort, new TapShareSession.Listener() {
            @Override public void onRequest(final String tid, final JSONObject json) {
                ui.post(new Runnable() { @Override public void run() { showRequest(tid, json); } });
            }
            @Override public void onRemoteCancel(final String tid, final String reason) {
                ui.post(new Runnable() { @Override public void run() {
                    if (handled) return;
                    handled = true;
                    statusView.setText("对方已取消");
                    finishSoon(900);
                }});
            }
            @Override public void onClosed(final String reason) {
                ui.post(new Runnable() { @Override public void run() {
                    if (handled) return;
                    if (!requestReady) {
                        statusView.setText("连接失败");
                        detailView.setText("请确认两台手机连接同一 Wi-Fi 后重新贴一贴");
                    } else if (!handled) {
                        handled = true;
                        statusView.setText("连接已断开");
                        finishSoon(1000);
                    }
                }});
            }
        });
        session.connect();
    }

    private static String safe(String s) { return s == null ? "" : s; }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        int pad = dp(18);
        root.setPadding(pad, dp(60), pad, dp(60));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(28));
        card.setBackground(bg);
        card.setPadding(dp(24), dp(24), dp(24), dp(20));
        card.setElevation(dp(12));

        View badge = new View(this);
        GradientDrawable bd = new GradientDrawable();
        bd.setShape(GradientDrawable.OVAL);
        bd.setColor(Color.parseColor("#3482FF"));
        badge.setBackground(bd);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(48), dp(48));
        blp.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(badge, blp);

        TextView title = new TextView(this);
        title.setText("贴 贴 分 享");
        title.setTextColor(0xFF0A0A0A);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = dp(14);
        card.addView(title, tlp);

        TextView from = new TextView(this);
        from.setText("来自 " + peerName);
        from.setTextColor(0xFF5A5A5A);
        from.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        from.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, -2);
        flp.topMargin = dp(4);
        card.addView(from, flp);

        detailView = new TextView(this);
        detailView.setText("正在连接对方设备…");
        detailView.setTextColor(0xFF0A0A0A);
        detailView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        detailView.setGravity(Gravity.CENTER);
        detailView.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = dp(22);
        card.addView(detailView, dlp);

        statusView = new TextView(this);
        statusView.setText("请将两台手机贴在一起保持 1 秒");
        statusView.setTextColor(0xFF8A8A8A);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(8);
        card.addView(statusView, slp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = dp(22);
        card.addView(row, rlp);

        rejectBtn = new Button(this);
        rejectBtn.setText("拒绝");
        rejectBtn.setAllCaps(false);
        rejectBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        rejectBtn.setTextColor(0xFF333333);
        GradientDrawable rbg = new GradientDrawable();
        rbg.setColor(0xFFF0F0F0);
        rbg.setCornerRadius(dp(22));
        rejectBtn.setBackground(rbg);
        LinearLayout.LayoutParams b1p = new LinearLayout.LayoutParams(0, dp(46), 1f);
        b1p.rightMargin = dp(8);
        row.addView(rejectBtn, b1p);
        rejectBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { reject(); } });

        acceptBtn = new Button(this);
        acceptBtn.setText("接收");
        acceptBtn.setAllCaps(false);
        acceptBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        acceptBtn.setTextColor(Color.WHITE);
        GradientDrawable abg = new GradientDrawable();
        abg.setColor(Color.parseColor("#3482FF"));
        abg.setCornerRadius(dp(22));
        acceptBtn.setBackground(abg);
        LinearLayout.LayoutParams b2p = new LinearLayout.LayoutParams(0, dp(46), 1f);
        b2p.leftMargin = dp(8);
        row.addView(acceptBtn, b2p);
        acceptBtn.setEnabled(false);
        acceptBtn.setAlpha(0.45f);
        acceptBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { accept(); } });

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-1, -2);
        clp.gravity = Gravity.CENTER_VERTICAL;
        root.addView(card, clp);
        setContentView(root);
    }

    private void showRequest(String tid, JSONObject json) {
        if (handled || !alive) return;
        taskId = tid == null ? "" : tid;
        requestReady = true;
        String sender = json.optString("senderName", "");
        if (!sender.isEmpty()) peerName = sender;
        int count = 0;
        long total = 0;
        String firstName = "";
        try {
            JSONObject files = json.optJSONObject("files");
            if (files != null) {
                count = files.optInt("count", 0);
                JSONArray list = files.optJSONArray("list");
                if (list != null) {
                    if (count <= 0) count = list.length();
                    for (int i = 0; i < list.length(); i++) {
                        JSONObject f = list.optJSONObject(i);
                        if (f == null) continue;
                        if (i == 0) firstName = f.optString("name", "");
                        total += f.optLong("size", 0);
                    }
                }
            }
        } catch (Throwable ignored) {}
        String text = json.optString("text", "");
        String title = json.optString("title", "");
        if (count > 0) {
            requestTitle = count == 1 ? firstName : (firstName.isEmpty() ? ("共 " + count + " 个文件") : (firstName + " 等 " + count + " 个文件"));
            requestSummary = formatSize(total);
        } else if (!text.isEmpty()) {
            requestTitle = text.length() > 80 ? text.substring(0, 80) + "…" : text;
            requestSummary = title.isEmpty() ? "文本" : title;
        } else if (!title.isEmpty()) {
            requestTitle = title;
            requestSummary = json.optString("subTitle", "");
        } else {
            requestTitle = "对方想分享内容给你";
            requestSummary = "";
        }
        detailView.setText(requestTitle + (requestSummary.isEmpty() ? "" : "\n" + requestSummary));
        statusView.setText("点击「接收」保存到 下载/MiShare");
        acceptBtn.setEnabled(true);
        acceptBtn.setAlpha(1f);
    }

    private void accept() {
        if (handled || !requestReady) return;
        handled = true;
        acceptBtn.setEnabled(false);
        rejectBtn.setEnabled(false);
        statusView.setText("正在接收…");
        detailView.setText(requestTitle + "\n请勿移开手机");
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                File zip = null;
                try {
                    zip = TapShareSession.downloadZip(peerIp, peerPort, taskId, app.getCacheDir());
                    List<String> names = TapShareSession.extractToDownloads(app, zip, peerName);
                    final int n = names.size();
                    try { zip.delete(); } catch (Throwable ignored) {}
                    if (session != null) session.sendStatus(taskId, 1, null);
                    ui.post(new Runnable() { @Override public void run() {
                        if (!alive) return;
                        statusView.setText("已保存到 下载/MiShare");
                        detailView.setText("接收完成\n共 " + n + " 个文件");
                        finishSoon(1800);
                    }});
                } catch (final Throwable t) {
                    android.util.Log.e(Xp.TAG, "TapShare download failed", t);
                    if (session != null) session.sendStatus(taskId, 2, "download failed");
                    ui.post(new Runnable() { @Override public void run() {
                        if (!alive) return;
                        statusView.setText("接收失败");
                        detailView.setText(String.valueOf(t.getMessage()));
                        finishSoon(2200);
                    }});
                }
            }
        }, "hos4-tap-download").start();
    }

    private void reject() {
        if (handled) return;
        handled = true;
        if (session != null && !taskId.isEmpty()) session.sendStatus(taskId, 3, "user refuse");
        finishSoon(150);
    }

    private void finishSoon(long ms) {
        ui.postDelayed(new Runnable() { @Override public void run() {
            if (alive) finish();
        }}, ms);
    }

    private static String formatSize(long bytes) {
        if (bytes <= 0) return "";
        DecimalFormat df = new DecimalFormat("0.#");
        if (bytes >= 1024L * 1024 * 1024) return df.format(bytes / 1073741824.0) + " GB";
        if (bytes >= 1024L * 1024) return df.format(bytes / 1048576.0) + " MB";
        if (bytes >= 1024) return df.format(bytes / 1024.0) + " KB";
        return bytes + " B";
    }

    private int dp(int v) {
        return (int) (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()) + 0.5f);
    }

    @Override public void onBackPressed() {
        reject();
    }

    @Override protected void onDestroy() {
        alive = false;
        if (!handled) handled = true;
        if (session != null) session.close();
        super.onDestroy();
    }
}
