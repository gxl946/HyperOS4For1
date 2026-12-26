package io.github.gxl946.hyperos4for1;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PorterDuff;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import io.github.libxposed.api.XposedModule;

/**
 * Real HyperOS 4 quick-settings / control-center glyphs, rasterized from K80 Pro
 * MiuiSystemUI res/drawable/ic_cc_qs_*.xml (final animated-vector state). Stored as white
 * transparent PNGs in the module APK at assets/qs_icons/<name>.png.
 */
final class QsIconPack {
    private static final String DIR = "assets/qs_icons/";
    private static final QsIconPack INSTANCE = new QsIconPack();
    private String apkPath;
    private ZipFile zip;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();

    private QsIconPack() {}

    static QsIconPack get() { return INSTANCE; }

    synchronized void init(XposedModule mod) {
        if (apkPath != null) return;
        try {
            if (mod != null && mod.getModuleApplicationInfo() != null) {
                apkPath = mod.getModuleApplicationInfo().sourceDir;
            }
        } catch (Throwable t) {
            Log.e(Xp.TAG, "QsIconPack module info failed", t);
        }
    }

    private synchronized ZipFile zip() {
        if (zip == null && apkPath != null) {
            try {
                zip = new ZipFile(apkPath);
            } catch (Throwable t) {
                Log.e(Xp.TAG, "QsIconPack open apk failed: " + apkPath, t);
            }
        }
        return zip;
    }

    private synchronized Bitmap bitmap(String name) {
        if (name == null) return null;
        Bitmap cached = bitmaps.get(name);
        if (cached != null) return cached;
        ZipFile z = zip();
        if (z == null) return null;
        ZipEntry entry = z.getEntry(DIR + name + ".png");
        if (entry == null) {
            Log.w(Xp.TAG, "QsIconPack missing icon " + name);
            return null;
        }
        InputStream in = null;
        try {
            in = z.getInputStream(entry);
            ByteArrayOutputStream out = new ByteArrayOutputStream(entry.getSize() > 0 ? (int) entry.getSize() : 16384);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            byte[] data = out.toByteArray();
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inScaled = false;
            opt.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, opt);
            if (bmp != null) bitmaps.put(name, bmp);
            return bmp;
        } catch (Throwable t) {
            Log.e(Xp.TAG, "QsIconPack read failed: " + name, t);
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
        }
    }

    /** Returns a tinted HyperOS 4 QS glyph drawable or null when no OS4 asset exists for the spec. */
    Drawable drawable(String iconName, int tint) {
        Bitmap bmp = bitmap(iconName);
        if (bmp == null) return null;
        BitmapDrawable d = new BitmapDrawable(bmp);
        d.setFilterBitmap(true);
        d.setAntiAlias(true);
        try {
            d.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        } catch (Throwable ignored) {}
        return d;
    }

    /** Map a HyperOS 1 QS tile spec + state to the matching HyperOS 4 icon asset name, or null to keep stock. */
    static String iconNameForSpec(String spec, int state) {
        if (spec == null) return null;
        String suffix = state == 2 ? "_on" : "_off";
        switch (spec) {
            case "wifi":
            case "vowifi1":
            case "vowifi2":
                return "wifi" + suffix;
            case "cell":
                return "cellular" + suffix;
            default:
                return null;
        }
    }
}
