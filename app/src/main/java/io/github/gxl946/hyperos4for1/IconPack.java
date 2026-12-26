package io.github.gxl946.hyperos4for1;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import io.github.libxposed.api.XposedModule;

/**
 * HyperOS 4 system app icon pack extracted from K80 Pro /system/media/theme/miui_mod_icons.
 * Icons are stored as APK root entries icons/<package-or-component>.png and selected by the
 * shortcut's package name / component name.
 */
final class IconPack {
    private static final String DIR = "icons/";
    private final String apkPath;
    private ZipFile zip;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();
    private final Map<String, String> alias = new HashMap<>();
    private final Set<String> logged = new HashSet<>();
    private final Set<String> misses = new HashSet<>();

    IconPack(XposedModule mod) {
        String p = null;
        try {
            if (mod.getModuleApplicationInfo() != null) {
                p = mod.getModuleApplicationInfo().sourceDir;
            }
        } catch (Throwable t) {
            Log.e(Xp.TAG, "IconPack module info failed", t);
        }
        apkPath = p;
        alias.put("com.xiaomi.market", "com.miui.supermarket");
        alias.put("com.miui.weather", "com.miui.weather2");
        alias.put("com.miui.radio", "com.miui.fmradio");
        alias.put("com.miui.video", "com.miui.video");
        alias.put("com.miui.videoplayer", "com.miui.videoplayer");
        alias.put("com.android.contacts.phone", "com.android.phone");
    }

    private synchronized ZipFile zip() {
        if (zip == null && apkPath != null) {
            try {
                zip = new ZipFile(apkPath);
            } catch (Throwable t) {
                Log.e(Xp.TAG, "IconPack open apk failed: " + apkPath, t);
            }
        }
        return zip;
    }

    private static String classKey(String pkg, String cls) {
        if (cls == null || cls.length() == 0) return null;
        if (cls.startsWith(".")) return pkg + cls;
        if (cls.startsWith(pkg + ".")) return cls;
        return pkg + "." + cls;
    }

    private String normalizeKey(String key) {
        if (key == null) return null;
        String a = alias.get(key);
        return a != null ? a : key;
    }

    private synchronized Bitmap bitmap(String key) {
        if (key == null) return null;
        Bitmap cached = bitmaps.get(key);
        if (cached != null) return cached;
        ZipFile z = zip();
        if (z == null) return null;
        ZipEntry entry = z.getEntry(DIR + key + ".png");
        if (entry == null) return null;
        InputStream in = null;
        try {
            in = z.getInputStream(entry);
            ByteArrayOutputStream out = new ByteArrayOutputStream(entry.getSize() > 0 ? (int) entry.getSize() : 32768);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            byte[] data = out.toByteArray();
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inScaled = false;
            opt.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, opt);
            if (bmp != null) bitmaps.put(key, bmp);
            return bmp;
        } catch (Throwable t) {
            Log.e(Xp.TAG, "IconPack read failed: " + key, t);
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
        }
    }

    private String lookupKey(String pkg, String cls, String title) {
        String p = normalizeKey(pkg);
        if (p == null) return null;
        String ck = classKey(p, cls);
        if (ck != null) {
            String c = normalizeKey(ck);
            if (c != null && bitmap(c) != null) return c;
        }
        if (bitmap(p) != null) return p;
        if ("com.android.contacts".equals(p) && title != null) {
            if (title.contains("电话") || title.contains("拨号") || title.toLowerCase().contains("phone")
                    || title.toLowerCase().contains("dial")) {
                String d = "com.android.contacts.activities.TwelveKeyDialer";
                if (bitmap(d) != null) return d;
            }
        }
        return null;
    }

    /** Returns a wrapped HyperOS 4 icon drawable for a launcher item, or null when no OS 4 artwork exists. */
    synchronized Drawable drawable(Object tag, Context ctx, float density) {
        if (tag == null || ctx == null) return null;
        String pkg = null;
        String cls = null;
        String title = null;
        try {
            Object p = Xp.call(tag, "getPackageName", null);
            if (p instanceof String) pkg = (String) p;
            Object comp = Xp.call(tag, "getComponentName", null);
            if (comp instanceof ComponentName) cls = ((ComponentName) comp).getClassName();
            if (cls == null) {
                Object c = Xp.call(tag, "getClassName", null);
                if (c instanceof String) cls = (String) c;
            }
            Object t = Xp.call(tag, "getTitle", new Class<?>[]{Context.class}, ctx);
            if (t instanceof CharSequence) title = t.toString();
        } catch (Throwable t) {
            Log.w(Xp.TAG, "IconPack tag introspect failed", t);
        }
        if (pkg == null) return null;
        String key = lookupKey(pkg, cls, title);
        if (key == null) {
            String miss = pkg + (cls != null ? "/" + cls : "");
            if (misses.add(miss)) Log.i(Xp.TAG, "os4 icon miss: " + miss);
            return null;
        }
        Bitmap bmp = bitmap(key);
        if (bmp == null) return null;
        if (logged.add(pkg + "/" + cls + "->" + key)) {
            Log.i(Xp.TAG, "os4 icon applied: " + pkg + "/" + cls + " -> " + key);
        }
        BitmapDrawable bd = new BitmapDrawable(ctx.getResources(), bmp);
        return new Os4IconDrawable(bd, density, true, false);
    }

    /** Same lookup for tiny folder-preview icons (no nested launcher item tag). */
    synchronized Drawable previewDrawable(Object shortcutInfo, Context ctx, float density) {
        if (shortcutInfo == null || ctx == null) return null;
        String pkg = null;
        String cls = null;
        String title = null;
        try {
            Object p = Xp.call(shortcutInfo, "getPackageName", null);
            if (p instanceof String) pkg = (String) p;
            Object comp = Xp.call(shortcutInfo, "getComponentName", null);
            if (comp instanceof ComponentName) cls = ((ComponentName) comp).getClassName();
            if (cls == null) {
                Object c = Xp.call(shortcutInfo, "getClassName", null);
                if (c instanceof String) cls = (String) c;
            }
            Object t = Xp.call(shortcutInfo, "getTitle", new Class<?>[]{Context.class}, ctx);
            if (t instanceof CharSequence) title = t.toString();
        } catch (Throwable t) {
            Log.w(Xp.TAG, "IconPack preview introspect failed", t);
        }
        if (pkg == null) return null;
        String key = lookupKey(pkg, cls, title);
        if (key == null) return null;
        Bitmap bmp = bitmap(key);
        if (bmp == null) return null;
        BitmapDrawable bd = new BitmapDrawable(ctx.getResources(), bmp);
        return new Os4IconDrawable(bd, density, true, true);
    }

    synchronized void close() {
        if (zip != null) {
            try { zip.close(); } catch (Throwable ignored) {}
            zip = null;
        }
    }
}