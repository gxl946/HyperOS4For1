package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedModule;

/** HyperOS 4 style status bar clock: HH:mm:ss, ticking every second. */
final class ClockSeconds {
    private static final Map<View, Runnable> TICKERS = new WeakHashMap<>();
    private static XposedModule sMod;
    private static Class<?> sDateUtils;

    private ClockSeconds() {}

    static void init(XposedModule mod, ClassLoader cl) {
        sMod = mod;
        try { sDateUtils = Class.forName("miuix.pickerwidget.date.DateUtils", false, cl); } catch (Throwable ignored) {}
        try {
            Class<?> clock = Class.forName("com.android.systemui.statusbar.views.MiuiStatusBarClock", false, cl);
            Xp.after(mod, clock, "updateTime", 0, "hos4-clock-seconds-update", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    onUpdateTime(thisObj);
                }
            });
            Xp.after(mod, clock, "onDetachedFromWindow", 0, "hos4-clock-seconds-detach", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (thisObj instanceof View) {
                        Runnable r = TICKERS.remove(thisObj);
                        if (r != null) ((View) thisObj).removeCallbacks(r);
                    }
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ClockSeconds init failed", t);
        }
        try {
            Class<?> header = Class.forName("com.android.systemui.qs.MiuiNotificationHeaderView", false, cl);
            Xp.AfterAction refresh = new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    onShadeHeader(thisObj);
                }
            };
            Xp.after(mod, header, "onFinishInflate", 0, "hos4-shade-clock-inflate", refresh);
            Xp.after(mod, header, "updateHeaderResources", 0, "hos4-shade-clock-res", refresh);
        } catch (Throwable t) {
            Log.w(Xp.TAG, "shade header clock hooks unavailable: " + t);
        }
    }

    /** Pull-down notification header: add seconds to the large clock and match HyperOS 4 type sizes. */
    private static void onShadeHeader(Object headerObj) {
        if (!(headerObj instanceof View)) return;
        View header = (View) headerObj;
        Context ctx = header.getContext();
        if (!Config.getBool(ctx, Config.KEY_STATUS_STYLE, Config.defaultFor(Config.KEY_STATUS_STYLE))) return;
        float density = ctx.getResources().getDisplayMetrics().density;
        Object bigObj = Xp.getField(headerObj, "mBigTime");
        if (bigObj instanceof TextView) {
            TextView big = (TextView) bigObj;
            big.setTextSize(0, 48f * density);
            attachShadeClock(big);
        }
        Object dateObj = Xp.getField(headerObj, "mDateView");
        if (dateObj instanceof TextView) {
            ((TextView) dateObj).setTextSize(0, 14f * density);
        }
        Object landObj = Xp.getField(headerObj, "mLandClock");
        if (landObj instanceof TextView) {
            attachShadeClock((TextView) landObj);
        }
    }

    private static void attachShadeClock(final TextView clock) {
        if (clock == null) return;
        if (!Config.getBool(clock.getContext(), Config.KEY_CLOCK_SECONDS, Config.defaultFor(Config.KEY_CLOCK_SECONDS))) return;
        Runnable old = TICKERS.get(clock);
        if (old != null) clock.removeCallbacks(old);
        final Runnable[] holder = new Runnable[1];
        Runnable tick = new Runnable() {
            @Override public void run() {
                if (!clock.isAttachedToWindow()) {
                    clock.postDelayed(this, 500L);
                    return;
                }
                if (!Config.getBool(clock.getContext(), Config.KEY_CLOCK_SECONDS, Config.defaultFor(Config.KEY_CLOCK_SECONDS))) {
                    TICKERS.remove(clock);
                    return;
                }
                updateShadeText(clock);
                clock.postDelayed(this, 1000L - (System.currentTimeMillis() % 1000L) + 12L);
            }
        };
        holder[0] = tick;
        TICKERS.put(clock, tick);
        updateShadeText(clock);
        clock.postDelayed(tick, 1000L - (System.currentTimeMillis() % 1000L) + 12L);
    }

    private static void updateShadeText(TextView clock) {
        try {
            Object controller = Xp.getField(clock, "mMiuiStatusBarClockController");
            long millis = System.currentTimeMillis();
            Object is24Obj = controller == null ? null : Xp.call(controller, "getIs24", null);
            boolean is24 = !(is24Obj instanceof Boolean) || (Boolean) is24Obj;
            int flags = is24 ? (32 | 12 | 2) : (64 | 16 | 12 | 2);
            String text = format(clock.getContext(), millis, flags, is24);
            if (text != null && !text.equals(clock.getText().toString())) clock.setText(text);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "shade clock format failed", t);
        }
    }

    private static void onUpdateTime(Object clockObj) {
        if (clockObj instanceof View) Heartbeat.note(((View) clockObj).getContext());
        if (!(clockObj instanceof TextView)) return;
        TextView clock = (TextView) clockObj;
        Context ctx = clock.getContext();
        boolean enabled = Config.getBool(ctx, Config.KEY_CLOCK_SECONDS, Config.defaultFor(Config.KEY_CLOCK_SECONDS));
        Object modeObj = Xp.getField(clockObj, "mClockMode");
        int mode = modeObj instanceof Integer ? (Integer) modeObj : 0;
        if (!enabled || mode != 0) {
            Runnable old = TICKERS.remove(clock);
            if (old != null) clock.removeCallbacks(old);
            return;
        }
        try {
            Object controller = Xp.getField(clockObj, "mMiuiStatusBarClockController");
            // The controller's cached calendar only refreshes once a minute, so read the wall clock directly.
            long millis = System.currentTimeMillis();
            Object is24Obj = controller == null ? null : Xp.call(controller, "getIs24", null);
            boolean is24 = !(is24Obj instanceof Boolean) || (Boolean) is24Obj;
            // miuix DateUtils: 16=12h, 32=24h, 8=hour, 4=minute, 2=second, 64=without AM/PM marker (same as 92 used by MiuiStatusBarClock).
            int flags = is24 ? (32 | 12 | 2) : (64 | 16 | 12 | 2);
            String text = format(ctx, millis, flags, is24);
            if (text != null) clock.setText(text);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "clock seconds format failed", t);
        }
        schedule(clock);
    }

    private static String format(Context ctx, long millis, int flags, boolean is24) {
        if (sDateUtils != null) {
            try {
                Method m = sDateUtils.getMethod("formatDateTime", Context.class, long.class, int.class);
                Object r = m.invoke(null, ctx, millis, flags);
                if (r instanceof CharSequence) return padSeconds(r.toString());
            } catch (Throwable ignored) {}
        }
        try {
            return new SimpleDateFormat(is24 ? "HH:mm:ss" : "hh:mm:ss", Locale.getDefault()).format(new Date(millis));
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** miuix DateUtils returns an unpadded second ("12:12:1") for single-digit seconds; pad it to "12:12:01". */
    private static String padSeconds(String text) {
        if (text == null) return null;
        int colon = text.lastIndexOf(':');
        if (colon < 0 || colon + 1 >= text.length()) return text;
        int i = colon + 1;
        if (!Character.isDigit(text.charAt(i))) return text;
        int j = i;
        while (j < text.length() && Character.isDigit(text.charAt(j))) j++;
        if (j - i == 1) {
            return text.substring(0, i) + "0" + text.charAt(i) + text.substring(i + 1);
        }
        return text;
    }

    private static void schedule(final View clock) {
        Runnable old = TICKERS.get(clock);
        if (old != null) clock.removeCallbacks(old);
        Runnable r = new Runnable() {
            @Override public void run() {
                if (!clock.isAttachedToWindow()) {
                    TICKERS.remove(clock);
                    return;
                }
                if (!Config.getBool(clock.getContext(), Config.KEY_CLOCK_SECONDS, Config.defaultFor(Config.KEY_CLOCK_SECONDS))) {
                    TICKERS.remove(clock);
                    return;
                }
                try {
                    Method m = clock.getClass().getMethod("updateTime");
                    m.setAccessible(true);
                    m.invoke(clock);
                } catch (Throwable t) {
                    Log.e(Xp.TAG, "clock seconds tick failed", t);
                }
            }
        };
        TICKERS.put(clock, r);
        long delay = 1000L - (System.currentTimeMillis() % 1000L) + 12L;
        clock.postDelayed(r, delay);
    }
}
