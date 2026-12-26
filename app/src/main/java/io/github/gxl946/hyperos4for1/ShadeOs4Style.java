package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import io.github.libxposed.api.XposedModule;

/** HyperOS 4 pull-down notification center: dark glass cards + white text. */
final class ShadeOs4Style {
    private static final int CARD_BG = 0xF21A1A1E;
    private static final int TEXT_PRIMARY = 0xF2FFFFFF;
    private static final int TEXT_SECONDARY = 0xB3FFFFFF;
    private static final int LINK_BLUE = 0xFF5CA8FF;

    private ShadeOs4Style() {}

    static void init(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> base = Class.forName(
                    "com.android.systemui.statusbar.notification.row.ActivatableNotificationView", false, cl);
            Xp.after(mod, base, "onFinishInflate", 0, "hos4-shade-card-inflate", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, java.util.List<Object> args) {
                    applyCardBg(thisObj);
                }
            });
            Xp.after(mod, base, "updateBackgroundColors", 0, "hos4-shade-card-colors", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, java.util.List<Object> args) {
                    applyCardBg(thisObj);
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ShadeOs4Style card hooks failed", t);
        }

        // MIUI 行会在分组/悬浮/展开状态变化时把背景重置回 notification_item_bg（浅色白底），
        // 这里在它每次更新背景后重新套上 OS4 深色卡片。
        try {
            Class<?> miuiRow = Class.forName(
                    "com.android.systemui.statusbar.notification.row.MiuiExpandableNotificationRow", false, cl);
            Xp.after(mod, miuiRow, "updateBackgroundBg", 0, "hos4-shade-miui-bg", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, java.util.List<Object> args) {
                    applyCardBg(thisObj);
                }
            });
        } catch (Throwable t) {
            Log.w(Xp.TAG, "ShadeOs4Style miui bg hook unavailable: " + t);
        }

        try {
            Class<?> row = Class.forName(
                    "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow", false, cl);
            Xp.after(mod, row, "onLayout", 5, "hos4-shade-row-layout", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, java.util.List<Object> args) {
                    if (thisObj instanceof View) recolor((View) thisObj);
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ShadeOs4Style text hooks failed", t);
        }
    }

    private static boolean enabled(Context ctx) {
        return Config.getBool(ctx, Config.KEY_STATUS_STYLE, Config.defaultFor(Config.KEY_STATUS_STYLE));
    }

    private static void applyCardBg(Object rowObj) {
        if (!(rowObj instanceof View)) return;
        View row = (View) rowObj;
        if (!enabled(row.getContext())) return;
        try {
            Xp.setIntField(rowObj, "mNormalColor", CARD_BG);
            Object bgObj = Xp.getField(rowObj, "mBackgroundNormal");
            if (bgObj instanceof View) {
                float dp = row.getResources().getDisplayMetrics().density;
                GradientDrawable shape = new GradientDrawable();
                shape.setShape(GradientDrawable.RECTANGLE);
                shape.setColor(CARD_BG);
                shape.setCornerRadius(28f * dp);
                LayerDrawable layer = new LayerDrawable(new Drawable[]{shape});
                Xp.call(bgObj, "setCustomBackground", new Class[]{Drawable.class}, layer);
                Xp.call(bgObj, "setTint", new Class[]{int.class}, 0);
                Xp.call(bgObj, "setRadius", new Class[]{float.class, float.class}, 28f * dp, 28f * dp);
            }
            Xp.call(rowObj, "updateBackgroundTint", (Class<?>[]) null);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "shade card bg failed", t);
        }
    }

    private static void recolor(View row) {
        if (!enabled(row.getContext())) return;
        try {
            walk(row);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "shade recolor failed", t);
        }
    }

    private static void walk(View v) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            int c = tv.getCurrentTextColor();
            int a = Color.alpha(c);
            int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
            int lum = (r * 299 + g * 587 + b * 114) / 1000;
            if (b > r + 35 && b > g + 20 && lum < 190) {
                tv.setTextColor(LINK_BLUE);
            } else if (lum < 150) {
                tv.setTextColor(a < 200 ? TEXT_SECONDARY : TEXT_PRIMARY);
            }
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View child = g.getChildAt(i);
                if (child != null) walk(child);
            }
        }
    }
}