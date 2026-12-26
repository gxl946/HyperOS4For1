package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.libxposed.api.XposedModule;

/**
 * HyperOS 4 status-bar styling on HyperOS 1 SystemUI:
 * - 4-bar rounded signal icon + 3-arc solid Wi-Fi icon from HyperOS 4 vectors
 * - hollow capsule battery with fill level and knocked-out percentage digits
 */
final class Os4StatusStyle {
    private static final Pattern SIGNAL_LEVEL = Pattern.compile("stat_sys_signal_(\\d)");
    private static final Pattern WIFI_LEVEL = Pattern.compile("(?:stat_sys_wifi_signal_unavailable_|stat_sys_slave_wifi_signal_|stat_sys_hotspot_signal_|stat_sys_wifi_signal_)(\\d)");
    private static final String MOBILE_VIEW_CLASS = "com.android.systemui.statusbar.StatusBarMobileView";
    private static final Map<View, Boolean> STACK_HIDDEN = Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Boolean> TRACKED_MOBILE = Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Boolean> TRACKED_WIFI = Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final Map<View, Boolean> TRACKED_BATTERY = Collections.synchronizedMap(new WeakHashMap<View, Boolean>());
    private static final ThreadLocal<Boolean> RESTORING_NATIVE = new ThreadLocal<>();
    private static String lastMobileName, lastWifiName, lastStackSig;

    private static final class MobileSignal {
        View view;
        int level;
        boolean noService;
        int color;
        boolean hasLabel;
    }

    private static final String BATTERY_PATH_DATA = "M18.327 3.88C20.402 3.88 21.439 3.88 22.232 4.284 22.929 4.639 23.496 5.206 23.851 5.903 24.048 6.29 24.148 6.735 24.2 7.331 24.219 7.56 24.229 7.674 24.28 7.748 24.3 7.776 24.313 7.79 24.339 7.812 24.408 7.87 24.542 7.895 24.811 7.944 24.9 7.96 24.975 7.983 25.043 8.018 25.233 8.115 25.388 8.27 25.485 8.459 25.595 8.675 25.594 8.958 25.594 9.522V10.478C25.594 11.042 25.594 11.325 25.485 11.54 25.388 11.73 25.233 11.885 25.043 11.982 24.975 12.017 24.9 12.04 24.811 12.056 24.542 12.105 24.408 12.13 24.339 12.188 24.313 12.21 24.3 12.224 24.28 12.252 24.229 12.326 24.219 12.44 24.2 12.669 24.148 13.265 24.048 13.71 23.851 14.097 23.496 14.794 22.929 15.361 22.232 15.716 21.439 16.12 20.402 16.12 18.327 16.12H6.453C6.453 16.12 5.415 16.12 4.622 15.716 3.925 15.361 3.359 14.794 3.003 14.097 2.6 13.305 2.6 12.267 2.6 10.192V9.808C2.6 7.733 2.6 6.695 3.003 5.903 3.359 5.206 3.925 4.639 4.622 4.284 5.415 3.88 6.453 3.88 8.528 3.88H18.327Z";
    private static final Path BATTERY_PATH = SvgPath.parse(BATTERY_PATH_DATA);

    private Os4StatusStyle() {}

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> mobile = Class.forName("com.android.systemui.statusbar.StatusBarMobileView", false, cl);
            Xp.AfterAction afterMobile = new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    applyMobile(thisObj);
                }
            };
            Xp.after(mod, mobile, "initViewState", 1, "hos4-mobile-init", afterMobile);
            Xp.after(mod, mobile, "updateState", 1, "hos4-mobile-update", afterMobile);
            Xp.after(mod, mobile, "applyMobileState", 1, "hos4-mobile-state", afterMobile);
            Xp.after(mod, mobile, "updateImageDrawable", 0, "hos4-mobile-img", afterMobile);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "Os4StatusStyle mobile init failed", t);
        }

        try {
            Class<?> wifi = Class.forName("com.android.systemui.statusbar.StatusBarWifiView", false, cl);
            Xp.AfterAction afterWifi = new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    Object state = (args != null && args.size() > 0) ? args.get(0) : Xp.getField(thisObj, "mState");
                    applyWifi(thisObj, state);
                }
            };
            Xp.after(mod, wifi, "initViewState", 1, "hos4-wifi-init", afterWifi);
            Xp.after(mod, wifi, "updateState", 1, "hos4-wifi-update", afterWifi);
            Xp.after(mod, wifi, "applyWifiState", 1, "hos4-wifi-apply", afterWifi);
            Xp.after(mod, wifi, "updateImageDrawable", 0, "hos4-wifi-img", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    applyWifi(thisObj, Xp.getField(thisObj, "mState"));
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "Os4StatusStyle wifi init failed", t);
        }

        try {
            Class<?> icon = Class.forName("com.android.systemui.statusbar.views.MiuiBatteryMeterIconView", false, cl);
            Xp.replace(mod, icon, "onDraw", 1, "hos4-battery-draw", new Xp.ReplaceAction() {
                @Override public Object run(Object thisObj, List<Object> args) {
                    if (thisObj instanceof View && args != null && args.size() > 0 && args.get(0) instanceof Canvas) {
                        TRACKED_BATTERY.put((View) thisObj, Boolean.TRUE);
                        drawBattery((View) thisObj, (Canvas) args.get(0));
                    }
                    return null;
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "Os4StatusStyle battery icon init failed", t);
        }

        try {
            Class<?> battery = Class.forName("com.android.systemui.statusbar.views.MiuiBatteryMeterView", false, cl);
            Xp.AfterAction hide = new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    hideBatteryExtras(thisObj);
                }
            };
            Xp.after(mod, battery, "onFinishInflate", 0, "hos4-battery-inflate", hide);
            Xp.after(mod, battery, "onAttachedToWindow", 0, "hos4-battery-attach", hide);
            Xp.after(mod, battery, "updateAll", 0, "hos4-battery-all", hide);
            Xp.after(mod, battery, "updateChargeAndText", 0, "hos4-battery-text", hide);
            Xp.after(mod, battery, "onBatteryStyleChanged", 1, "hos4-battery-style", hide);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "Os4StatusStyle battery meter init failed", t);
        }
    }

    /** Re-applies status-bar icon settings after the app toggles a switch (no process restart). */
    static void refreshAll() {
        Config.clearCache();
        lastMobileName = null;
        lastWifiName = null;
        lastStackSig = null;
        List<View> mobiles;
        synchronized (TRACKED_MOBILE) { mobiles = new ArrayList<>(TRACKED_MOBILE.keySet()); }
        for (View v : mobiles) {
            if (v != null) applyMobile(v);
        }
        List<View> wifis;
        synchronized (TRACKED_WIFI) { wifis = new ArrayList<>(TRACKED_WIFI.keySet()); }
        for (View v : wifis) {
            if (v != null) applyWifi(v, Xp.getField(v, "mState"));
        }
        List<View> batteries;
        synchronized (TRACKED_BATTERY) { batteries = new ArrayList<>(TRACKED_BATTERY.keySet()); }
        for (View v : batteries) {
            if (v != null) v.invalidate();
        }
    }

    private static boolean hasOurMobileDrawable(View v) {
        Object mobileObj = Xp.getField(v, "mMobile");
        if (!(mobileObj instanceof ImageView)) return false;
        Drawable d = ((ImageView) mobileObj).getDrawable();
        return d instanceof Os4StackedSignalDrawable || d instanceof Os4StatusDrawable;
    }

    private static void restoreNativeMobile(View view) {
        RESTORING_NATIVE.set(Boolean.TRUE);
        try {
            Xp.call(view, "updateImageDrawable", null);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "restore native mobile failed", t);
        } finally {
            RESTORING_NATIVE.remove();
        }
    }

    private static void restoreNativeWifi(View view) {
        RESTORING_NATIVE.set(Boolean.TRUE);
        try {
            Xp.call(view, "updateImageDrawable", null);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "restore native wifi failed", t);
        } finally {
            RESTORING_NATIVE.remove();
        }
    }

    private static void applyMobile(Object viewObj) {
        if (!(viewObj instanceof View)) return;
        View view = (View) viewObj;
        TRACKED_MOBILE.put(view, Boolean.TRUE);
        if (Boolean.TRUE.equals(RESTORING_NATIVE.get())) return;
        Context ctx = view.getContext();
        boolean style = Config.getBool(ctx, Config.KEY_STATUS_STYLE, true);
        boolean stack = Config.getBool(ctx, Config.KEY_SIGNAL_STACK, true);
        if (stack && applyStackedIfDual(view)) return;
        restoreStackHidden(view);
        for (View sibling : collectMobileViews(view)) {
            if (sibling == view) continue;
            if (style) {
                if (hasOurMobileDrawable(sibling)) applyNormalMobile(sibling);
            } else if (hasOurMobileDrawable(sibling)) {
                restoreNativeMobile(sibling);
            }
        }
        if (style) {
            applyNormalMobile(view);
        } else if (hasOurMobileDrawable(view)) {
            restoreNativeMobile(view);
        }
    }

    private static List<View> collectMobileViews(View anyView) {
        List<View> out = new ArrayList<>();
        if (!(anyView instanceof View)) return out;
        Object p = ((View) anyView).getParent();
        if (!(p instanceof ViewGroup)) return out;
        ViewGroup group = (ViewGroup) p;
        for (int i = 0; i < group.getChildCount(); i++) {
            View c = group.getChildAt(i);
            if (MOBILE_VIEW_CLASS.equals(c.getClass().getName())) out.add(c);
        }
        return out;
    }

    private static MobileSignal readMobileSignal(View v) {
        if (v == null) return null;
        Object state = Xp.getField(v, "mState");
        if (state == null) return null;
        if (!getBool(state, "visible", false) || getBool(state, "airplane", false)
                || getBool(state, "demoMode", false)) return null;
        int resId = getInt(v, "mMobileResId", 0);
        if (resId == 0) return null;
        String name = resName(v.getContext(), resId);
        boolean noService = name.startsWith("stat_sys_signal_null");
        int level;
        if (noService) {
            level = 4;
        } else {
            Matcher m = SIGNAL_LEVEL.matcher(name);
            if (!m.find()) return null;
            try { level = Integer.parseInt(m.group(1)); } catch (Throwable t) { return null; }
        }
        MobileSignal out = new MobileSignal();
        out.view = v;
        out.level = Math.max(0, Math.min(4, level));
        out.noService = noService;
        out.color = name.contains("darkmode") ? Color.WHITE : Color.BLACK;
        boolean dataConnected = getBool(state, "dataConnected", false);
        boolean wifiAvailable = getBool(state, "wifiAvailable", false);
        Object showName = Xp.getField(state, "showName");
        boolean hasName = showName instanceof String && !((String) showName).trim().isEmpty();
        out.hasLabel = !wifiAvailable && dataConnected
                && (hasName || getInt(state, "fiveGDrawableId", 0) > 0);
        return out;
    }

    private static void restoreStackHidden(View anyView) {
        for (View c : collectMobileViews(anyView)) {
            if (STACK_HIDDEN.remove(c) != null) {
                Object state = Xp.getField(c, "mState");
                c.setVisibility(state != null ? View.VISIBLE : View.GONE);
            }
        }
    }

    private static boolean hasStackedDrawable(View v) {
        Object mobileObj = Xp.getField(v, "mMobile");
        return mobileObj instanceof ImageView && ((ImageView) mobileObj).getDrawable() instanceof Os4StackedSignalDrawable;
    }

    /** Returns true when dual-SIM stacked mode is active (host redrawn, other SIM view collapsed). */
    private static boolean applyStackedIfDual(View view) {
        List<View> mobiles = collectMobileViews(view);
        if (mobiles.size() < 2) return false;
        List<MobileSignal> signals = new ArrayList<>();
        for (View m : mobiles) {
            MobileSignal s = readMobileSignal(m);
            if (s != null) signals.add(s);
        }
        for (View m : mobiles) {
            boolean candidate = false;
            for (MobileSignal s : signals) {
                if (s.view == m) { candidate = true; break; }
            }
            if (!candidate && STACK_HIDDEN.remove(m) != null) {
                Object state = Xp.getField(m, "mState");
                m.setVisibility(state != null ? View.VISIBLE : View.GONE);
            }
        }
        if (signals.size() < 2) return false;
        MobileSignal top = signals.get(0);
        MobileSignal bottom = signals.get(1);
        MobileSignal host = (!top.hasLabel && bottom.hasLabel) ? bottom : top;

        for (MobileSignal s : signals) {
            View m = s.view;
            if (m == host.view) {
                if (STACK_HIDDEN.remove(m) != null) m.setVisibility(View.VISIBLE);
                Object mobileObj = Xp.getField(m, "mMobile");
                if (mobileObj instanceof ImageView) {
                    ImageView iv = (ImageView) mobileObj;
                    Drawable cur = iv.getDrawable();
                    if (!(cur instanceof Os4StackedSignalDrawable)
                            || !((Os4StackedSignalDrawable) cur).matches(top.level, top.noService,
                            bottom.level, bottom.noService, host.color)) {
                        Os4StackedSignalDrawable d = new Os4StackedSignalDrawable(m.getContext(),
                                top.level, top.noService, bottom.level, bottom.noService, host.color);
                        ColorStateList tint = iv.getImageTintList();
                        if (tint != null) {
                            d.setTintList(tint);
                        } else {
                            int c = getInt(m, "mColor", 0);
                            d.setTint(c != 0 ? c : Color.WHITE);
                        }
                        iv.setImageDrawable(d);
                        Xp.call(m, "applyDarknessInternal", null);
                    }
                }
                hideMobileExtras(m);
            } else {
                STACK_HIDDEN.put(m, Boolean.TRUE);
                // SystemUI's applyMobileState() resets the root view to VISIBLE, so re-hide every time.
                if (m.getVisibility() != View.GONE) m.setVisibility(View.GONE);
            }
        }
        String sig = top.level + (top.noService ? "x" : "") + "/"
                + bottom.level + (bottom.noService ? "x" : "") + "/host=" + (host == top ? "1" : "2");
        if (!sig.equals(lastStackSig)) {
            lastStackSig = sig;
            Log.i(Xp.TAG, "stackedSignal: " + sig);
        }
        return true;
    }

    private static void applyNormalMobile(Object viewObj) {
        if (!(viewObj instanceof View)) return;
        View view = (View) viewObj;
        Context ctx = view.getContext();
        Object mobileObj = Xp.getField(viewObj, "mMobile");
        if (!(mobileObj instanceof ImageView)) return;
        ImageView iv = (ImageView) mobileObj;
        int resId = getInt(viewObj, "mMobileResId", 0);
        if (resId == 0) {
            hideMobileExtras(viewObj);
            return;
        }
        String name = resName(ctx, resId);
        if (!name.equals(lastMobileName)) {
            lastMobileName = name;
            Log.i(Xp.TAG, "applyMobile: res=" + name + " cur=" + (iv.getDrawable() == null ? "null" : iv.getDrawable().getClass().getSimpleName()));
        }
        boolean noService = name.startsWith("stat_sys_signal_null");
        int level;
        if (noService) {
            level = 4;
        } else {
            Matcher m = SIGNAL_LEVEL.matcher(name);
            if (!m.find()) {
                hideMobileExtras(viewObj);
                return;
            }
            try { level = Integer.parseInt(m.group(1)); } catch (Throwable t) { return; }
        }
        int osLevel = Math.max(0, Math.min(4, level));
        int defColor = name.contains("darkmode") ? Color.WHITE : Color.BLACK;
        Drawable cur = iv.getDrawable();
        if (cur instanceof Os4StatusDrawable && ((Os4StatusDrawable) cur).matches(Os4StatusDrawable.TYPE_SIGNAL, osLevel, defColor, noService)) {
            hideMobileExtras(viewObj);
            return;
        }
        Os4StatusDrawable d = new Os4StatusDrawable(ctx, Os4StatusDrawable.TYPE_SIGNAL, osLevel, defColor, noService);
        ColorStateList tint = iv.getImageTintList();
        if (tint != null) {
            d.setTintList(tint);
        } else {
            int c = getInt(viewObj, "mColor", 0);
            d.setTint(c != 0 ? c : Color.WHITE);
        }
        iv.setImageDrawable(d);
        hideMobileExtras(viewObj);
        Xp.call(viewObj, "applyDarknessInternal", null);
    }

    private static void hideMobileExtras(Object viewObj) {
        String[] names = {"mVolteNoService", "mVowifi", "mVolte", "mSpeechHd", "mSmallHd",
                "mSmallRoaming", "mMobileRoaming", "mLeftInOut", "mRightInOut"};
        for (String name : names) {
            Object o = Xp.getField(viewObj, name);
            if (o instanceof View) {
                View v = (View) o;
                if (v.getVisibility() != View.GONE) v.setVisibility(View.GONE);
            }
        }
    }

    private static void applyWifi(Object viewObj, Object state) {
        if (!(viewObj instanceof View) || state == null) return;
        View view = (View) viewObj;
        TRACKED_WIFI.put(view, Boolean.TRUE);
        if (Boolean.TRUE.equals(RESTORING_NATIVE.get())) return;
        Context ctx = view.getContext();
        if (!Config.getBool(ctx, Config.KEY_STATUS_STYLE, true)) {
            Object wifiObj = Xp.getField(viewObj, "mWifiIcon");
            if (wifiObj instanceof ImageView && ((ImageView) wifiObj).getDrawable() instanceof Os4StatusDrawable) {
                restoreNativeWifi(view);
            }
            return;
        }
        applyWifiActivity(viewObj, state, ctx);
        Object wifiObj = Xp.getField(viewObj, "mWifiIcon");
        if (!(wifiObj instanceof ImageView)) return;
        ImageView iv = (ImageView) wifiObj;
        int resId = getInt(state, "resId", 0);
        if (resId == 0) return;
        String name = resName(ctx, resId);
        if (!name.equals(lastWifiName)) {
            lastWifiName = name;
            Log.i(Xp.TAG, "applyWifi: res=" + name + " cur=" + (iv.getDrawable() == null ? "null" : iv.getDrawable().getClass().getSimpleName()));
        }
        Matcher m = WIFI_LEVEL.matcher(name);
        if (!m.find()) return;
        int level;
        try { level = Integer.parseInt(m.group(1)); } catch (Throwable t) { return; }
        int osLevel = Math.max(0, Math.min(3, level));
        int defColor = name.contains("darkmode") ? Color.WHITE : Color.BLACK;
        Drawable cur = iv.getDrawable();
        if (cur instanceof Os4StatusDrawable && ((Os4StatusDrawable) cur).matches(Os4StatusDrawable.TYPE_WIFI, osLevel, defColor)) {
            return;
        }
        Os4StatusDrawable d = new Os4StatusDrawable(ctx, Os4StatusDrawable.TYPE_WIFI, osLevel, defColor);
        ColorStateList tint = iv.getImageTintList();
        if (tint != null) {
            d.setTintList(tint);
        } else {
            int c = getInt(viewObj, "mColor", 0);
            d.setTint(c != 0 ? c : Color.WHITE);
        }
        iv.setImageDrawable(d);
        Xp.call(viewObj, "applyDarknessInternal", null);
    }

    private static void applyWifiActivity(Object viewObj, Object state, Context ctx) {
        Object actObj = Xp.getField(viewObj, "mWifiActivityView");
        if (!(actObj instanceof ImageView)) return;
        ImageView av = (ImageView) actObj;
        int actId = getInt(viewObj, "mActivityResId", 0);
        if (actId == 0 && state != null) actId = getInt(state, "activityResId", 0);
        if (actId == 0) return;
        String name = resName(ctx, actId);
        int mode;
        if (name.contains("inout")) {
            mode = Os4WifiActivityDrawable.MODE_INOUT;
        } else if (name.contains("wifi_out")) {
            mode = Os4WifiActivityDrawable.MODE_OUT;
        } else if (name.contains("wifi_in")) {
            mode = Os4WifiActivityDrawable.MODE_IN;
        } else {
            return;
        }
        int defColor = name.contains("darkmode") ? Color.WHITE : Color.BLACK;
        Drawable cur = av.getDrawable();
        if (cur instanceof Os4WifiActivityDrawable && ((Os4WifiActivityDrawable) cur).matches(mode, defColor)) {
            return;
        }
        Os4WifiActivityDrawable d = new Os4WifiActivityDrawable(ctx, mode, defColor);
        ColorStateList tint = av.getImageTintList();
        if (tint != null) {
            d.setTintList(tint);
        } else {
            int c = getInt(viewObj, "mColor", 0);
            d.setTint(c != 0 ? c : Color.WHITE);
        }
        av.setImageDrawable(d);
    }

    private static void hideBatteryExtras(Object batteryObj) {
        if (batteryObj == null) return;
        String[] names = {"mBatteryTextDigitView", "mBatteryChargingInView",
                "mBatteryPercentView", "mBatteryPercentMarkView"};
        for (String name : names) {
            Object o = Xp.getField(batteryObj, name);
            if (o instanceof View) {
                View v = (View) o;
                if (v.getVisibility() != View.GONE) v.setVisibility(View.GONE);
            }
        }
        boolean charging = getBool(batteryObj, "mCharging", false) || getBool(batteryObj, "mQuickCharging", false);
        Object outObj = Xp.getField(batteryObj, "mBatteryChargingView");
        if (outObj instanceof View) {
            View v = (View) outObj;
            int want = charging ? View.VISIBLE : View.GONE;
            if (v.getVisibility() != want) v.setVisibility(want);
        }
    }

    private static void drawBattery(View view, Canvas canvas) {
        ImageView iv = (ImageView) view;
        Context ctx = view.getContext();
        int w = view.getWidth();
        int h = view.getHeight();
        if (w <= 0 || h <= 0) return;
        if (!Config.getBool(ctx, Config.KEY_STATUS_STYLE, true)) {
            Drawable d = iv.getDrawable();
            if (d != null) {
                d.setBounds(0, 0, w, h);
                d.draw(canvas);
            }
            return;
        }
        int level = Math.max(0, Math.min(100, getInt(view, "mLevel", 0)));
        boolean charging = getBool(view, "mCharging", false) || getBool(view, "mQuickCharging", false);
        boolean low = getBool(view, "mLow", false);
        boolean powerSave = getBool(view, "mPowerSave", false);
        boolean performance = getBool(view, "mPerformanceMode", false);
        int tint = resolveBatteryTint(view);

        int color = tint;
        boolean special = low || charging || powerSave || performance;
        boolean whiteText = special;
        if (charging) {
            int c = getInt(view, "mBatteryChargingColor", 0);
            if (c != 0) color = c;
        } else if (low) {
            int c = getInt(view, "mBatteryLowColor", 0);
            if (c != 0) color = c;
        } else if (performance) {
            int c = getInt(view, "mBatteryPerformanceModeColor", 0);
            if (c != 0) color = c;
        } else if (powerSave) {
            int c = getInt(view, "mBatteryPowerSaveColor", 0);
            if (c != 0) color = c;
        }

        float scale = Math.min(w / 28f, h / 20f);
        float ox = (w - 28f * scale) / 2f;
        float oy = (h - 20f * scale) / 2f;
        canvas.save();
        canvas.translate(ox, oy);
        canvas.scale(scale, scale);

        Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setStyle(Paint.Style.FILL);
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(9.6f);
        String text = String.valueOf(level);
        float tw = textPaint.measureText(text);
        if (tw > 18.2f) {
            textPaint.setTextSize(9.6f * 18.2f / tw);
        }
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float tx = 14f;
        float ty = 10f - (fm.ascent + fm.descent) / 2f;

        int layer = canvas.saveLayer(0f, 0f, 28f, 20f, null);
        fillPaint.setColor(withAlpha(color, 0x66));
        canvas.drawPath(BATTERY_PATH, fillPaint);

        float fillRight = 2.6f + (25.594f - 2.6f) * level / 100f;
        canvas.save();
        canvas.clipPath(BATTERY_PATH);
        fillPaint.setColor(color);
        canvas.drawRect(0f, 0f, fillRight, 20f, fillPaint);
        canvas.restore();

        if (whiteText) {
            textPaint.setColor(Color.WHITE);
            canvas.drawText(text, tx, ty, textPaint);
        } else {
            textPaint.setColor(Color.BLACK);
            textPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            canvas.drawText(text, tx, ty, textPaint);
            textPaint.setXfermode(null);
            int lum = (Color.red(tint) * 299 + Color.green(tint) * 587 + Color.blue(tint) * 114) / 1000;
            textPaint.setColor(lum > 140 ? 0x1AFFFFFF : 0x1A000000);
            canvas.drawText(text, tx, ty, textPaint);
        }
        canvas.restoreToCount(layer);
        canvas.restore();
    }

    private static int resolveBatteryTint(View view) {
        boolean useTint = getBool(view, "mUseTint", true);
        int tintColor = getInt(view, "mTintColor", -1);
        int light = getInt(view, "mLightColor", Color.BLACK);
        int dark = getInt(view, "mDarkColor", Color.WHITE);
        float di = getFloat(view, "mDarkIntensity", 0f);
        if (di < 0f) di = 0f;
        if (di > 1f) di = 1f;
        int interpolated = Color.argb(
                Math.round(Color.alpha(light) + (Color.alpha(dark) - Color.alpha(light)) * di),
                Math.round(Color.red(light) + (Color.red(dark) - Color.red(light)) * di),
                Math.round(Color.green(light) + (Color.green(dark) - Color.green(light)) * di),
                Math.round(Color.blue(light) + (Color.blue(dark) - Color.blue(light)) * di));
        if (useTint && tintColor != 0 && tintColor != -1 && Color.alpha(tintColor) != 0) {
            return tintColor;
        }
        if (Color.alpha(interpolated) == 0) return Color.BLACK;
        return interpolated;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Color.alpha(color) * alpha / 255) << 24);
    }

    private static String resName(Context ctx, int resId) {
        try {
            return ctx.getResources().getResourceEntryName(resId);
        } catch (Throwable t) {
            return "";
        }
    }

    private static Object get(Object obj, String name) {
        if (obj == null) return null;
        return Xp.getField(obj, name);
    }

    private static int getInt(Object obj, String name, int def) {
        Object v = get(obj, name);
        if (v instanceof Number) return ((Number) v).intValue();
        return def;
    }

    private static boolean getBool(Object obj, String name, boolean def) {
        Object v = get(obj, name);
        if (v instanceof Boolean) return ((Boolean) v).booleanValue();
        return def;
    }

    private static float getFloat(Object obj, String name, float def) {
        Object v = get(obj, name);
        if (v instanceof Number) return ((Number) v).floatValue();
        return def;
    }
}