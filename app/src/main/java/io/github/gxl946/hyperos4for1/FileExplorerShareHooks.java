package io.github.gxl946.hyperos4for1;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.libxposed.api.XposedModule;

/**
 * 文件管理（com.android.fileexplorer）分享文件时，会自己构造 ACTION_SEND Intent 后交给
 * 系统 MiuiChooserActivity（android:ui，旧版 MiShareTransmissionView）。旧版互传进程拿不到
 * 那组文件 URI，因此这里在文件管理进程的 IntentBuilder.buildSendFile 返回前把 URI 列表
 * 写入 Config、并主动 grant 给 com.miui.mishare.connectivity 读权限；互传进程碰一碰发送时
 * 再把这份 URI 组装成系统分享外层 Intent 注入 m2。只 hook 文件管理，不注入系统框架。
 */
final class FileExplorerShareHooks {
    private static final String MISHARE_PKG = "com.miui.mishare.connectivity";
    private static final String FILE_MANAGER_PKG = "com.android.fileexplorer";
    private static final String INTENT_BUILDER =
            "com.android.fileexplorer.controller.IntentBuilder";

    private FileExplorerShareHooks() {}

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> builder = Class.forName(INTENT_BUILDER, false, cl);
            Xp.after(mod, builder, "buildSendFile", 1,
                    "hos4-fileexplorer-share-capture", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (!TapShareGate.enabled(appContext())) return;
                    if (!(result instanceof Intent)) return;
                    Intent share = (Intent) result;
                    List<Uri> uris = collectUris(share);
                    if (uris.isEmpty()) {
                        Log.i(Xp.TAG, "fileexplorer share captured no uris");
                        return;
                    }
                    Context ctx = appContext();
                    if (ctx == null) {
                        Log.w(Xp.TAG, "fileexplorer share no context, n=" + uris.size());
                        return;
                    }
                    int ok = 0;
                    int fail = 0;
                    for (Uri uri : uris) {
                        try {
                            ctx.grantUriPermission(MISHARE_PKG, uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            ok++;
                        } catch (Throwable t) {
                            fail++;
                            Log.w(Xp.TAG, "fileexplorer grant failed uri=" + uri, t);
                        }
                    }
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < uris.size(); i++) {
                        if (i > 0) sb.append('\n');
                        sb.append(uris.get(i).toString());
                    }
                    Config.setString(ctx, Config.KEY_LEGACY_SHARE_URIS, sb.toString());
                    Config.setString(ctx, Config.KEY_LEGACY_SHARE_TIME,
                            String.valueOf(System.currentTimeMillis()));
                    Config.setString(ctx, Config.KEY_LEGACY_SHARE_SRC, FILE_MANAGER_PKG);
                    Log.i(Xp.TAG, "fileexplorer share captured n=" + uris.size()
                            + " grantOk=" + ok + " grantFail=" + fail
                            + " first=" + uris.get(0));
                }
            });
            Log.i(Xp.TAG, "FileExplorerShareHooks installed");
        } catch (Throwable t) {
            Log.w(Xp.TAG, "FileExplorerShareHooks unavailable", t);
        }
    }

    private static Context appContext() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method current = at.getMethod("currentApplication");
            Object app = current.invoke(null);
            if (app instanceof Context) return (Context) app;
        } catch (Throwable ignored) {}
        return null;
    }

    private static List<Uri> collectUris(Intent intent) {
        List<Uri> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        try {
            ClipData clip = intent.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    addUri(out, seen, clip.getItemAt(i) == null ? null : clip.getItemAt(i).getUri());
                }
            }
            addUri(out, seen, intent.getData());
            android.os.Bundle extras = intent.getExtras();
            if (extras != null) {
                Object stream = extras.get(Intent.EXTRA_STREAM);
                if (stream instanceof Uri) {
                    addUri(out, seen, (Uri) stream);
                } else if (stream instanceof Iterable) {
                    for (Object o : (Iterable<?>) stream) {
                        if (o instanceof Uri) addUri(out, seen, (Uri) o);
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(Xp.TAG, "fileexplorer collectUris failed", t);
        }
        return out;
    }

    private static void addUri(List<Uri> out, Set<String> seen, Uri uri) {
        if (uri == null) return;
        String s = uri.toString();
        if (s.isEmpty() || !seen.add(s)) return;
        String scheme = uri.getScheme();
        if (!"content".equals(scheme) && !"file".equals(scheme)) return;
        out.add(uri);
    }
}