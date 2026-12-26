package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.libxposed.api.XposedModule;

/**
 * HyperOS 4 "full-screen keyboard optimization" for third-party IMEs.
 *
 * On HyperOS 1 the framework has the whole MIUI bottom bar implementation already
 * (InputMethodServiceInjector + the preinstalled com.miui.phrase plugin), it just gates it
 * behind an IME package/version whitelist. Inside the IME process we open the framework
 * gate and the plugin's own whitelist check so the existing bottom bar loads.
 *
 * WeType does not implement MIUI's "customizeBottomViewColor" API, so its bottom bar would
 * stay at the old default grey (#E7E8EB) and look detached from WeType's own keyboard.
 * For WeType we recolor the bar to its keyboard palette (light / dark).
 */
final class ImeHooks {
    private static final String PHRASE_PKG = "com.miui.phrase";
    private static final String WETYPE_PKG = "com.tencent.wetype";
    private static boolean sPluginTried;
    private static Context sAppCtx;
    private static String sAppPkg;
    private static Class<?> sPluginMgr;
    private static int sSampleToken;

    private ImeHooks() {}

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> injector = Class.forName("android.inputmethodservice.InputMethodServiceInjector", false, cl);
            Xp.around(mod, injector, "isImeSupport", 1, "hos4-ime-fw-whitelist", (chain, thisObj, args) -> {
                Context ctx = firstContext(args);
                if (ctx != null && Config.getBool(ctx, Config.KEY_IME_FULLSCREEN, true)) {
                    hookPlugin(mod, ctx);
                    return Boolean.TRUE;
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ImeHooks framework init", t);
        }
    }

    private static Context firstContext(List<Object> args) {
        if (args == null) return null;
        for (Object a : args) {
            if (a instanceof Context) return (Context) a;
        }
        return null;
    }

    private static synchronized void hookPlugin(final XposedModule mod, Context appCtx) {
        if (sPluginTried) return;
        sPluginTried = true;
        try {
            Context app = appCtx.getApplicationContext();
            sAppCtx = app != null ? app : appCtx;
            sAppPkg = sAppCtx.getPackageName();
            Context moduleCtx = appCtx.createPackageContext(PHRASE_PKG, 0);
            ClassLoader pcl = moduleCtx.getClassLoader();
            Class<?> mgr;
            try {
                mgr = Class.forName("com.miui.inputmethod.InputMethodBottomManager", true, pcl);
            } catch (ClassNotFoundException first) {
                // On K40 the phrase plugin's dex is not exposed by the package class loader
                // until it is appended; this mirrors what the framework's own loadDex does.
                String apkPath = appCtx.getPackageManager().getApplicationInfo(PHRASE_PKG, 0).publicSourceDir;
                java.lang.reflect.Method addDexPath = Class.forName(pcl.getClass().getName())
                        .getMethod("addDexPath", String.class);
                addDexPath.setAccessible(true);
                addDexPath.invoke(pcl, apkPath);
                mgr = Class.forName("com.miui.inputmethod.InputMethodBottomManager", true, pcl);
            }
            sPluginMgr = mgr;
            Xp.around(mod, mgr, "isImeSupport", 1, "hos4-ime-plugin-whitelist", (chain, thisObj, args) -> {
                Context ctx = firstContext(args);
                if (ctx == null) ctx = appCtx;
                if (Config.getBool(ctx, Config.KEY_IME_FULLSCREEN, true)) {
                    return Boolean.TRUE;
                }
                return chain.proceed();
            });
            // The bottom bar's "switch input method" popup filters by this map; add every
            // installed IME so the user can switch back and forth from the bar itself.
            try {
                Field f = Xp.findField(mgr, "sImeMinVersionSupport");
                Object mapObj = f == null ? null : f.get(null);
                if (mapObj instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Integer> map = (Map<String, Integer>) mapObj;
                    InputMethodManager imm = (InputMethodManager) appCtx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        List<InputMethodInfo> list = imm.getInputMethodList();
                        if (list != null) {
                            for (InputMethodInfo info : list) {
                                String pkg = info.getPackageName();
                                if (pkg != null && !map.containsKey(pkg)) map.put(pkg, 0);
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                Log.e(Xp.TAG, "ImeHooks plugin whitelist map", t);
            }
            if (WETYPE_PKG.equals(sAppPkg)) {
                // Re-apply after the bar is created or re-laid out (refreshBottomSkin /
                // changeViewForMiuiBottom reset the background to the old grey default).
                Xp.after(mod, mgr, "addMiuiBottomViewInner", 1, "hos4-ime-color-add", new Xp.AfterAction() {
                    @Override public void run(Object thisObj, Object result, List<Object> args) {
                        applyWeTypeColors("add");
                    }
                });
                Xp.after(mod, mgr, "changeViewForMiuiBottom", 2, "hos4-ime-color-change", new Xp.AfterAction() {
                    @Override public void run(Object thisObj, Object result, List<Object> args) {
                        applyWeTypeColors("layout");
                    }
                });
                Xp.after(mod, mgr, "cancelBottomMecSkin", 1, "hos4-ime-color-cancel", new Xp.AfterAction() {
                    @Override public void run(Object thisObj, Object result, List<Object> args) {
                        applyWeTypeColors("skin");
                    }
                });
            }
            Log.i(Xp.TAG, "ImeHooks plugin hooked pkg=" + sAppPkg);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ImeHooks plugin init", t);
        }
    }

    /**
     * Adaptive WeType bottom bar coloring: instead of hardcoding one palette, render the
     * strip of WeType's own keyboard just above the bar and sample its background pixels
     * at the edges. This follows light/dark mode and every keyboard skin automatically.
     */
    private static void applyWeTypeColors(String reason) {
        if (sPluginMgr == null || sAppCtx == null) return;
        Object helper = null;
        try {
            Field hf = Xp.findField(sPluginMgr, "sBottomViewHelper");
            if (hf != null) helper = hf.get(null);
        } catch (Throwable ignored) {}
        Object rootObj = Xp.getField(helper, "mRootView");
        final View root = rootObj instanceof View ? (View) rootObj : null;
        if (root == null) {
            applyWeTypeColorValue(fallbackWeTypeBg(), reason, false);
            return;
        }
        final Object helperF = helper;
        final int token = ++sSampleToken;
        final String reasonF = reason;
        Runnable task = new Runnable() {
            private int tries = 0;
            @Override public void run() {
                if (token != sSampleToken) return;
                if (root.getWidth() <= 0 || root.getHeight() <= 0) {
                    if (tries++ < 20) root.postDelayed(this, 32);
                    return;
                }
                Integer sampled = sampleWeTypeKeyboardBg(root, helperF);
                applyWeTypeColorValue(sampled != null ? sampled : fallbackWeTypeBg(),
                        reasonF, sampled != null);
            }
        };
        root.post(task);
    }

    private static int fallbackWeTypeBg() {
        boolean night = false;
        try {
            int mode = sAppCtx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            night = mode == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable ignored) {}
        return night ? 0xFF1B1C1E : 0xFFE3E4E9;
    }

    /**
     * WeType paints a vertical background gradient on its keyboard root. The MIUI bottom
     * bar sits directly below that keyboard, so the right color is the keyboard pixel
     * right above the bar. Draw a thin strip of the root into a small bitmap and take the
     * dominant color along the left/right edge gutters (which are always keyboard bg).
     */
    private static Integer sampleWeTypeKeyboardBg(View root, Object helper) {
        int w = root.getWidth();
        int h = root.getHeight();
        if (w <= 0 || h <= 0) return null;
        int barTop = h;
        try {
            Object areaObj = Xp.getField(helper, "mMiuiBottomArea");
            if (areaObj instanceof View) {
                View area = (View) areaObj;
                int[] rl = new int[2];
                int[] al = new int[2];
                root.getLocationInWindow(rl);
                area.getLocationInWindow(al);
                int rel = al[1] - rl[1];
                if (rel > 8 && rel <= h) barTop = rel;
            }
        } catch (Throwable ignored) {}
        if (barTop <= 8) return null;
        int stripTop = Math.max(0, barTop - 64);
        int stripH = barTop - stripTop;
        Bitmap bmp = null;
        try {
            bmp = Bitmap.createBitmap(w, stripH, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.translate(0f, -stripTop);
            root.draw(c);
            int y0 = Math.max(0, barTop - 26) - stripTop;
            int y1 = Math.min(stripH - 1, barTop - 2 - stripTop);
            int[] xs = {2, 4, 6, w - 7, w - 5, w - 3};
            HashMap<Integer, int[]> stats = new HashMap<>();
            int valid = 0;
            for (int y = y0; y <= y1; y += 2) {
                for (int x : xs) {
                    if (x < 0 || x >= w) continue;
                    int p = bmp.getPixel(x, y);
                    if (Color.alpha(p) < 200) continue;
                    int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
                    int key = ((r >> 2) << 16) | ((g >> 2) << 8) | (b >> 2);
                    int[] st = stats.get(key);
                    if (st == null) { st = new int[4]; stats.put(key, st); }
                    st[0]++; st[1] += r; st[2] += g; st[3] += b;
                    valid++;
                }
            }
            if (valid == 0) {
                Log.i(Xp.TAG, "ImeHooks sampleKeyboardBg: no opaque edge pixels (barTop=" + barTop + ")");
                return null;
            }
            int[] best = null;
            for (int[] st : stats.values()) {
                if (best == null || st[0] > best[0]) best = st;
            }
            int n = best[0];
            int color = 0xFF000000 | ((best[1] / n) << 16) | ((best[2] / n) << 8) | (best[3] / n);
            Log.i(Xp.TAG, "ImeHooks sampleKeyboardBg w=" + w + " h=" + h + " barTop=" + barTop
                    + " samples=" + valid + " color=#" + Integer.toHexString(color));
            return color;
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ImeHooks sampleKeyboardBg failed", t);
            return null;
        } finally {
            if (bmp != null) bmp.recycle();
        }
    }

    private static void applyWeTypeColorValue(int bg, String reason, boolean adaptive) {
        if (sPluginMgr == null) return;
        int lum = (int) (0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg));
        int icon = lum >= 150 ? 0xFF565A63 : 0xFFE8E9EC;
        int iconPressed = (icon & 0x00FFFFFF) | 0x66000000;
        try {
            Method m = sPluginMgr.getMethod("setBottomColor", boolean.class, int.class, int.class, int.class);
            m.invoke(null, true, bg, icon, iconPressed);
            Log.i(Xp.TAG, "ImeHooks WeType bottom colors applied (" + reason + ", "
                    + (adaptive ? "adaptive" : "fallback") + ") bg=#" + Integer.toHexString(bg)
                    + " icon=#" + Integer.toHexString(icon));
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ImeHooks WeType bottom colors failed", t);
        }
    }
}
