package io.github.gxl946.hyperos4for1;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedModule;

/** Add "Share" to the desktop icon long-press menu, working for system apps too. */
final class LauncherShare {
    private static final String AUTHORITY = "com.miui.home.fileprovider";
    private static Class<?> sShortcutInfo;
    private static Method sGetApp;

    private LauncherShare() {}

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> share = Class.forName("com.miui.home.launcher.shortcuts.SystemShortcutMenuItem$ShareAppShortcutMenuItem", false, cl);
            sShortcutInfo = Class.forName("com.miui.home.launcher.ShortcutInfo", false, cl);
            try {
                Class<?> appCls = Class.forName("com.miui.home.launcher.Application", false, cl);
                sGetApp = appCls.getMethod("getInstance", new Class<?>[0]);
            } catch (Throwable ignored) {}

            Xp.around(mod, share, "isValid", 1, "hos4-share-valid", new Xp.AroundAction() {
                @Override public Object run(io.github.libxposed.api.XposedInterface.Chain chain, Object thisObj, List<Object> args) throws Throwable {
                    Object original = chain.proceed();
                    if (Boolean.TRUE.equals(original)) return Boolean.TRUE;
                    Object item = args != null && args.size() > 0 ? args.get(0) : null;
                    if (item == null || sShortcutInfo == null || !sShortcutInfo.isInstance(item)) return Boolean.FALSE;
                    Object ctx = null;
                    try { if (sGetApp != null) ctx = sGetApp.invoke(null); } catch (Throwable ignored) {}
                    if (!(ctx instanceof Context)) return Boolean.FALSE;
                    if (!Config.getBool((Context) ctx, Config.KEY_SHARE_APP, Config.defaultFor(Config.KEY_SHARE_APP))) return Boolean.FALSE;
                    Object pkg = Xp.call(item, "getPackageName", null);
                    if (!(pkg instanceof String) || ((String) pkg).length() == 0) return Boolean.FALSE;
                    // chain.proceed() already ran SystemShortcutMenuItem.isValid(itemInfo), which filled user/component.
                    Object user = Xp.call(thisObj, "getUserHandle", null);
                    Object comp = Xp.call(thisObj, "getComponentName", null);
                    return Boolean.valueOf(user != null && comp != null);
                }
            });

            Xp.replace(mod, share, "getOnClickListener", 0, "hos4-share-click", new Xp.ReplaceAction() {
                @Override public Object run(final Object thisObj, List<Object> args) {
                    return new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            String pkg = null;
                            try {
                                Object p = Xp.call(thisObj, "getPackage", null);
                                if (p instanceof String) pkg = (String) p;
                            } catch (Throwable ignored) {}
                            if (pkg == null) return;
                            shareApp(v.getContext(), pkg);
                        }
                    };
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "LauncherShare init failed", t);
        }
    }

    private static void shareApp(final Context ctx, final String pkg) {
        final Context app = ctx.getApplicationContext();
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                String label = pkg;
                try {
                    PackageManager pm = app.getPackageManager();
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    CharSequence l = pm.getApplicationLabel(ai);
                    if (l != null && l.length() > 0) label = l.toString();
                    File src = new File(ai.sourceDir);
                    if (!src.isFile()) throw new IllegalStateException("source apk missing: " + src);
                    File dir = new File(app.getFilesDir(), "os4_share");
                    if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("mkdirs failed");
                    String safe = pkg.replaceAll("[^A-Za-z0-9._-]", "_");
                    File dst = new File(dir, safe + ".apk");
                    if (!dst.exists() || dst.length() != src.length()) copy(src, dst);
                    Uri uri = fileProviderUri(app, dst);
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("application/vnd.android.package-archive");
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.putExtra("android.intent.extra.PACKAGE_NAME", pkg);
                    send.putExtra("com.miui.mishare.extra.MISHARE_APK_PACKAGE_NAME", pkg);
                    send.setClipData(ClipData.newUri(app.getContentResolver(), label, uri));
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    // 小米互传通过系统分享面板/碰一碰读取该 URI 时不在系统授权链里，桌面 FileProvider
                    // 需要主动把读权限授给 MiShare，否则发送时拿不到 APK 会报 -2002。
                    app.grantUriPermission("com.miui.mishare.connectivity", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Log.i(Xp.TAG, "LauncherShare grant read uri to mishare: " + uri);
                    final Intent chooser = Intent.createChooser(send, "分享应用");
                    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    new Handler(Looper.getMainLooper()).post(new Runnable() {
                        @Override public void run() {
                            try { app.startActivity(chooser); }
                            catch (Throwable e) { Log.e(Xp.TAG, "share chooser failed", e); }
                        }
                    });
                } catch (Throwable e) {
                    Log.e(Xp.TAG, "shareApp failed pkg=" + pkg, e);
                    final String msg = "分享失败：" + e.getMessage();
                    new Handler(Looper.getMainLooper()).post(new Runnable() {
                        @Override public void run() { Toast.makeText(app, msg, Toast.LENGTH_SHORT).show(); }
                    });
                }
            }
        }, "os4-share-" + pkg);
        t.start();
    }

    private static Uri fileProviderUri(Context app, File file) throws Exception {
        Class<?> fp = Class.forName("androidx.core.content.FileProvider", false, app.getClassLoader());
        Method m = fp.getMethod("getUriForFile", Context.class, String.class, File.class);
        Object uri = m.invoke(null, app, AUTHORITY, file);
        if (uri instanceof Uri) return (Uri) uri;
        throw new IllegalStateException("FileProvider returned " + uri);
    }

    private static void copy(File src, File dst) throws Exception {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".tmp");
        InputStream in = null;
        OutputStream out = null;
        try {
            in = new FileInputStream(src);
            out = new FileOutputStream(tmp);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
            try { if (out != null) out.close(); } catch (Throwable ignored) {}
        }
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) throw new IllegalStateException("rename failed");
    }
}
