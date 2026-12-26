package io.github.gxl946.hyperos4for1;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import io.github.libxposed.api.XposedModule;

/**
 * "重启作用域": every scoped process registers a tiny receiver; the module app sends a
 * package-scoped broadcast and each hooked process exits itself. SystemUI / Launcher are
 * restarted by the system, IME processes restart when the keyboard is shown again.
 * No root or shell command is required.
 */
final class ScopeRestart {
    static final String ACTION_RESTART = "io.github.gxl946.hyperos4for1.action.RESTART_SCOPE";
    static final String ACTION_PROBE = "io.github.gxl946.hyperos4for1.action.PROBE_SCOPE";
    static final String ACTION_REFRESH = "io.github.gxl946.hyperos4for1.action.REFRESH_STYLE";
    private static final String KEY_ACTION_RESTART = "io.github.gxl946.hyperos4for1.RESTART_SCOPE_EXTRA";
    private static final String EXTRA_TOKEN = "token";
    private static final String EXTRA_VERSION_CODE = "version_code";

    private static volatile boolean sReceiverRegistered;
    private static String sPkg = "";

    private ScopeRestart() {}

    static void register(final XposedModule mod, final String pkg) {
        sPkg = pkg == null ? "" : pkg;
        if (sPkg.isEmpty() || sPkg.startsWith("io.github.gxl946.hyperos4for1")) return;

        Context app = currentApplication();
        if (app != null) {
            registerReceiver(app);
            return;
        }
        // PackageReady may fire before Application.onCreate; hook the app creation callbacks
        // and register as soon as a Context exists.
        try {
            Xp.after(mod, android.app.Application.class, "onCreate", 0,
                    "hos4-restart-app-" + safeTag(sPkg), new Xp.AfterAction() {
                        @Override public void run(Object thisObj, Object result, List<Object> args) {
                            if (thisObj instanceof Context) registerReceiver((Context) thisObj);
                        }
                    });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ScopeRestart Application hook failed for " + sPkg, t);
        }
        try {
            Class<?> instr = Class.forName("android.app.Instrumentation");
            Xp.after(mod, instr, "callApplicationOnCreate", 1,
                    "hos4-restart-instr-" + safeTag(sPkg), new Xp.AfterAction() {
                        @Override public void run(Object thisObj, Object result, List<Object> args) {
                            if (args != null && !args.isEmpty() && args.get(0) instanceof Context) {
                                registerReceiver((Context) args.get(0));
                            }
                        }
                    });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ScopeRestart Instrumentation hook failed for " + sPkg, t);
        }
    }

    private static Context currentApplication() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method current = at.getMethod("currentApplication");
            Object app = current.invoke(null);
            if (app instanceof Context) return (Context) app;
        } catch (Throwable ignored) {}
        return null;
    }

    private static void registerReceiver(Context ctx) {
        if (sReceiverRegistered || ctx == null) return;
        synchronized (ScopeRestart.class) {
            if (sReceiverRegistered) return;
            try {
                Context app = ctx.getApplicationContext();
                if (app == null) app = ctx;
                Heartbeat.note(app);
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override public void onReceive(Context context, Intent intent) {
                        if (intent == null) return;
                        if (ACTION_REFRESH.equals(intent.getAction())) {
                            Log.i(Xp.TAG, "style refresh requested: " + sPkg);
                            Os4StatusStyle.refreshAll();
                            return;
                        }
                        if (ACTION_PROBE.equals(intent.getAction())) {
                            String token = intent.getStringExtra(EXTRA_TOKEN);
                            Heartbeat.forceNote(context);
                            if (token != null) Config.setString(context, Config.KEY_PROBE_ACK, token + "|" + BuildConfig.VERSION_CODE);
                            Log.i(Xp.TAG, "scope probe answered: " + sPkg);
                            return;
                        }
                        if (!ACTION_RESTART.equals(intent.getAction())) return;
                        Log.i(Xp.TAG, "scope restart requested, killing " + sPkg + " pid=" + Process.myPid());
                        Process.killProcess(Process.myPid());
                    }
                };
                IntentFilter filter = new IntentFilter();
                filter.addAction(ACTION_RESTART);
                filter.addAction(ACTION_PROBE);
                filter.addAction(ACTION_REFRESH);
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
                sReceiverRegistered = true;
                Log.i(Xp.TAG, "scope restart receiver ready: " + sPkg);
            } catch (Throwable t) {
                Log.e(Xp.TAG, "ScopeRestart registerReceiver failed for " + sPkg, t);
            }
        }
    }

    /** Called from the module UI: broadcast a self-restart request to every scoped package. */
    static void restartScopes(Context ctx) {
        if (ctx == null) return;
        try { Config.setString(ctx, Config.KEY_HOOK_ALIVE, ""); } catch (Throwable ignored) {}
        Set<String> packages = new LinkedHashSet<>();
        packages.add("com.android.systemui");
        packages.add("com.miui.home");
        packages.add("com.android.settings");
        try {
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                List<InputMethodInfo> list = imm.getInputMethodList();
                if (list != null) {
                    for (InputMethodInfo info : list) {
                        String p = info.getPackageName();
                        if (p != null && !p.isEmpty()) packages.add(p);
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(Xp.TAG, "ScopeRestart read IME list failed", t);
        }
        int sent = 0;
        for (String pkg : packages) {
            try {
                Intent i = new Intent(ACTION_RESTART);
                i.setPackage(pkg);
                i.putExtra(KEY_ACTION_RESTART, true);
                ctx.sendBroadcast(i);
                sent++;
            } catch (Throwable t) {
                Log.w(Xp.TAG, "ScopeRestart broadcast failed: " + pkg, t);
            }
        }
        Toast.makeText(ctx, "已重启作用域应用（系统界面、桌面、输入法等）", Toast.LENGTH_SHORT).show();
        Log.i(Xp.TAG, "scope restart broadcasts sent: " + sent);
    }

    /** Restart scoped app processes with root; the caller should already have explained Root is required. */
    static void restartScopesWithRoot(Context ctx, RootRestartCallback callback) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String id = runSu("id", 20_000L);
                    if (id == null || !id.contains("uid=0")) {
                        callback.onResult(false, "需要 Root 权限，请在 Root 管理器中允许 HyperOS4For1", 0);
                        return;
                    }
                    Set<String> packages = collectScopePackages(ctx);
                    StringBuilder pattern = new StringBuilder();
                    for (String pkg : packages) {
                        if (pattern.length() > 0) pattern.append('|');
                        pattern.append(pkg.replace(".", "\\."));
                    }
                    String ps = runSu("ps -A -o PID,NAME | grep -E '" + pattern + "'", 10_000L);
                    List<String> pids = new ArrayList<>();
                    if (ps != null) {
                        for (String line : ps.split("\\r?\\n")) {
                            String[] parts = line.trim().split("\\s+", 2);
                            if (parts.length < 2 || !parts[0].matches("\\d+")) continue;
                            String name = parts[1].trim();
                            for (String pkg : packages) {
                                if (name.equals(pkg) || name.startsWith(pkg + ":")) {
                                    if (!pids.contains(parts[0])) pids.add(parts[0]);
                                    break;
                                }
                            }
                        }
                    }
                    if (pids.isEmpty()) {
                        callback.onResult(false, "未找到正在运行的作用域进程", 0);
                        return;
                    }
                    if (ctx != null) Config.setString(ctx, Config.KEY_HOOK_ALIVE, "");
                    StringBuilder kill = new StringBuilder("kill -9");
                    for (String pid : pids) kill.append(' ').append(pid);
                    String killOut = runSu(kill.toString(), 10_000L);
                    Log.i(Xp.TAG, "root scope restart killed " + pids.size() + " processes: " + killOut);
                    callback.onResult(true, "已重启作用域应用", pids.size());
                } catch (Throwable t) {
                    Log.e(Xp.TAG, "root scope restart failed", t);
                    callback.onResult(false, "需要 Root 权限或执行失败", 0);
                }
            }
        }, "hos4-root-restart").start();
    }

    interface RootRestartCallback {
        void onResult(boolean ok, String message, int count);
    }

    private static Set<String> collectScopePackages(Context ctx) {
        Set<String> packages = new LinkedHashSet<>();
        packages.add("com.android.systemui");
        packages.add("com.miui.home");
        packages.add("com.android.settings");
        packages.add("com.android.fileexplorer");
        packages.add("com.miui.gallery");
        packages.add("com.miui.mishare.connectivity");
        packages.add("com.xiaomi.mi_connect_service");
        packages.add("com.android.nfc");
        try {
            if (ctx != null) {
                InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    List<InputMethodInfo> list = imm.getInputMethodList();
                    if (list != null) {
                        for (InputMethodInfo info : list) {
                            String p = info.getPackageName();
                            if (p != null && !p.isEmpty()) packages.add(p);
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(Xp.TAG, "Root restart read IME list failed", t);
        }
        return packages;
    }

    private static String runSu(String command, long timeoutMs) {
        java.lang.Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("su", "-c", command);
            pb.redirectErrorStream(true);
            process = pb.start();
            if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return null;
            }
            InputStream in = process.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8").trim();
        } catch (Throwable t) {
            Log.w(Xp.TAG, "su command failed: " + command, t);
            return null;
        } finally {
            if (process != null) {
                try { process.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    /** Actively asks running scoped processes for a response; clears heartbeat when none answer. */
    static void probeActive(Context ctx, ActiveCallback callback) {
        if (ctx == null) {
            callback.onResult(false);
            return;
        }
        Config.setString(ctx, Config.KEY_PROBE_ACK, "");
        String token = System.currentTimeMillis() + ":" + System.nanoTime();
        int versionCode = BuildConfig.VERSION_CODE;
        String expected = token + "|" + versionCode;
        try {
            Intent probe = new Intent(ACTION_PROBE).putExtra(EXTRA_TOKEN, token).putExtra(EXTRA_VERSION_CODE, versionCode);
            probe.setPackage("com.android.systemui");
            ctx.sendBroadcast(probe);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "ScopeRestart probe systemui failed", t);
        }
        try {
            Intent all = new Intent(ACTION_PROBE).putExtra(EXTRA_TOKEN, token).putExtra(EXTRA_VERSION_CODE, versionCode);
            ctx.sendBroadcast(all);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "ScopeRestart probe broadcast failed", t);
        }
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                boolean ack = expected.equals(Config.getString(ctx, Config.KEY_PROBE_ACK, ""));
                if (!ack) Config.setString(ctx, Config.KEY_HOOK_ALIVE, "");
                Log.i(Xp.TAG, "scope probe result: " + ack + " expectedVersion=" + versionCode + " ack=" + Config.getString(ctx, Config.KEY_PROBE_ACK, ""));
                callback.onResult(ack);
            }
        }, 1000L);
    }

    interface ActiveCallback {
        void onResult(boolean active);
    }

    private static String safeTag(String pkg) {
        return pkg.replace('.', '_').replace(':', '_');
    }
}
