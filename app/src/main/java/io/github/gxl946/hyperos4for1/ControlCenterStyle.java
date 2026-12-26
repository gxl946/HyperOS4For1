package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedModule;

/** HyperOS 4 control center style for HyperOS 1: round tiles, per-tile icon colors, white cards. */
final class ControlCenterStyle {
    private static final int ENABLED_BG = 0xEBFFFFFF;
    private static final int DISABLED_BG = 0x66000000;
    private static final int UNAVAILABLE_BG = 0x52000000;
    private static final int ICON_BLUE = 0xFF3482FF;
    private static final int ICON_WHITE = 0xFFFFFFFF;
    private static final int ICON_UNAVAILABLE = 0x4DFFFFFF;
    private static final int ICON_AMBER = 0xFFFF9F05;
    private static final int ICON_GREEN = 0xFF1DCD3A;
    private static final int ICON_RED = 0xFFFF4F3F;
    private static final int ICON_PURPLE = 0xFF7767F9;
    private static final int TEXT_DARK = 0xFF0A0A0A;
    private static final int TEXT_DARK_SECONDARY = 0x80000000;
    private static final int TEXT_WHITE = 0xFFFFFFFF;
    private static final int TEXT_WHITE_SECONDARY = 0x80FFFFFF;

    private static final WeakHashMap<ClassLoader, Boolean> PLUGIN_HOOKED = new WeakHashMap<>();

    private ControlCenterStyle() {}

    static void init(XposedModule mod, ClassLoader cl) {
        QsIconPack.get().init(mod);
        try {
            Class<?> manager = Class.forName("com.android.systemui.ControlCenterPluginManager", false, cl);
            Xp.after(mod, manager, "onPluginConnected", 2, "hos4-cc-style-plugin", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (args == null || args.isEmpty()) return;
                    Object plugin = args.get(0);
                    if (plugin == null) return;
                    hookPlugin(mod, plugin.getClass().getClassLoader());
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterStyle plugin manager hook failed", t);
        }
    }

    private static synchronized void hookPlugin(final XposedModule mod, ClassLoader pcl) {
        if (pcl == null || PLUGIN_HOOKED.containsKey(pcl)) return;
        PLUGIN_HOOKED.put(pcl, Boolean.TRUE);
        Log.i(Xp.TAG, "hooking control center style in plugin classloader");

        try {
            Class<?> tileIcon = Class.forName(
                    "miui.systemui.controlcenter.qs.tileview.QSTileItemIconView", false, pcl);
            Xp.after(mod, tileIcon, "updateResources", 0, "hos4-cc-tile-res", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    Xp.setIntField(thisObj, "iconColor", ICON_BLUE);
                    Xp.setIntField(thisObj, "iconColorOff", ICON_WHITE);
                    Xp.setIntField(thisObj, "iconColorUnavailable", ICON_UNAVAILABLE);
                    Xp.setIntField(thisObj, "iconColorRestrict", ICON_WHITE);
                }
            });
            Xp.before(mod, tileIcon, "updateIcon", 3, "hos4-cc-tile-icon-color", new Xp.BeforeAction() {
                @Override public void run(Object thisObj, List<Object> args) {
                    Object state = args != null && !args.isEmpty() ? args.get(0) : null;
                    Xp.setIntField(thisObj, "iconColor", tileIconTint(state));
                }
            });
            Xp.after(mod, tileIcon, "updateIcon", 3, "hos4-cc-tile-icon", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    Object state = args != null && !args.isEmpty() ? args.get(0) : Xp.getField(thisObj, "state");
                    restyleTileIcon(thisObj, state);
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterStyle tile icon hook failed", t);
        }

        try {
            Class<?> cardIcon = Class.forName(
                    "miui.systemui.controlcenter.qs.tileview.QSCardItemIconView", false, pcl);
            Xp.after(mod, cardIcon, "updateResources", 0, "hos4-cc-cardicon-res", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    Xp.setIntField(thisObj, "iconColor", ICON_BLUE);
                    Xp.setIntField(thisObj, "iconColorOff", ICON_WHITE);
                    Xp.setIntField(thisObj, "iconColorUnavailable", ICON_UNAVAILABLE);
                    Xp.setIntField(thisObj, "iconColorRestricted", ICON_WHITE);
                }
            });
            Xp.after(mod, cardIcon, "setIcon", 2, "hos4-cc-cardicon-set", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    Object state = args != null && !args.isEmpty() ? args.get(0) : null;
                    Object iconView = Xp.getField(thisObj, "icon");
                    if (iconView instanceof ImageView) {
                        ImageView iv = (ImageView) iconView;
                        int st = stateInt(state);
                        Object specObj = Xp.getField(state, "spec");
                        String spec = specObj instanceof String ? (String) specObj : "";
                        int tint = ICON_BLUE;
                        if (st != 2) {
                            tint = ICON_WHITE;
                        } else if ("cell".equals(spec)) {
                            tint = ICON_GREEN;
                        }
                        String os4Name = QsIconPack.iconNameForSpec(spec, st);
                        Drawable os4 = os4Name == null ? null : QsIconPack.get().drawable(os4Name, tint);
                        if (os4 != null && iv.getResources() != null) {
                            int sz = os4IconSizePx(thisObj, iv);
                            LayerDrawable layer = new LayerDrawable(new Drawable[]{os4});
                            layer.setLayerGravity(0, Gravity.CENTER);
                            layer.setLayerSize(0, sz, sz);
                            iv.setColorFilter(null);
                            iv.setImageDrawable(layer);
                        } else {
                            iv.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
                        }
                    }
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterStyle card icon hook failed", t);
        }

        try {
            Class<?> card = Class.forName(
                    "miui.systemui.controlcenter.qs.tileview.QSCardItemView", false, pcl);
            Xp.after(mod, card, "updateState", 3, "hos4-cc-card-bg", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (!(thisObj instanceof View)) return;
                    View cardView = (View) thisObj;
                    float dp = cardView.getResources().getDisplayMetrics().density;
                    Xp.setIntField(thisObj, "_cornerRadius", (int) (24f * dp));
                    restyleCard(cardView, thisObj);
                }
            });
            try {
                Xp.after(mod, card, "updateBackground", 0, "hos4-cc-card-bg2", new Xp.AfterAction() {
                    @Override public void run(Object thisObj, Object result, List<Object> args) {
                        if (!(thisObj instanceof View)) return;
                        restyleCard((View) thisObj, thisObj);
                    }
                });
            } catch (Throwable t) {
                Log.e(Xp.TAG, "ControlCenterStyle updateBackground hook failed", t);
            }
            Xp.after(mod, card, "setCornerRadius", 1, "hos4-cc-card-radius", new Xp.AfterAction() {
                @Override public void run(Object thisObj, Object result, List<Object> args) {
                    if (!(thisObj instanceof View)) return;
                    View cardView = (View) thisObj;
                    float dp = cardView.getResources().getDisplayMetrics().density;
                    Xp.setIntField(thisObj, "_cornerRadius", (int) (24f * dp));
                    Drawable bg = cardView.getBackground();
                    if (bg instanceof GradientDrawable) ((GradientDrawable) bg).setCornerRadius(24f * dp);
                }
            });
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterStyle card hook failed", t);
        }
    }

    private static boolean enabled(Context ctx) {
        return Config.getBool(ctx, Config.KEY_STATUS_STYLE, Config.defaultFor(Config.KEY_STATUS_STYLE));
    }

    private static int stateInt(Object state) {
        if (state == null) return 1;
        Object v = Xp.getField(state, "state");
        return v instanceof Integer ? (Integer) v : 1;
    }

    private static int bgForState(int state) {
        if (state == 2) return ENABLED_BG;
        if (state == 0) return UNAVAILABLE_BG;
        return DISABLED_BG;
    }

    /** Matches HyperOS 4 QSTileItemIconView.drawableTint color selection. */
    private static int tileIconTint(Object state) {
        int st = stateInt(state);
        if (st == 0) return ICON_UNAVAILABLE;
        if (st != 2) return ICON_WHITE;
        Object specObj = Xp.getField(state, "spec");
        String spec = specObj instanceof String ? (String) specObj : "";
        if ("batterysaver".equals(spec) || "flashlight".equals(spec)
                || "autobrightness".equals(spec) || "papermode".equals(spec)) return ICON_AMBER;
        if ("cell".equals(spec)) return ICON_GREEN;
        if ("mute".equals(spec)) return ICON_RED;
        if ("quietmode".equals(spec)) return ICON_PURPLE;
        return ICON_BLUE;
    }

    /** K40 draws stock AnimatedVectorDrawable QS glyphs at tileSize (71.5dp, 57.2dp on small widths). */
    private static int os4IconSizePx(Object iconViewObj, View view) {
        Object sizeObj = iconViewObj == null ? null : Xp.getField(iconViewObj, "tileSize");
        if (sizeObj instanceof Number && ((Number) sizeObj).floatValue() > 0f) {
            return Math.round(((Number) sizeObj).floatValue());
        }
        return Math.round(71.5f * view.getResources().getDisplayMetrics().density);
    }

    private static void restyleTileIcon(Object iconViewObj, Object state) {
        if (!(iconViewObj instanceof View)) return;
        View view = (View) iconViewObj;
        if (!enabled(view.getContext())) return;
        int st = stateInt(state);
        int bg = bgForState(st);
        int tint = tileIconTint(state);
        Object iconObj = Xp.getField(iconViewObj, "icon");
        if (!(iconObj instanceof ImageView)) return;
        ImageView iv = (ImageView) iconObj;
        Drawable d = iv.getDrawable();
        if (d instanceof LayerDrawable) {
            LayerDrawable layer = (LayerDrawable) d;
            int count = layer.getNumberOfLayers();
            for (int i = 0; i < count; i++) {
                Drawable child = layer.getDrawable(i);
                if (child instanceof GradientDrawable) {
                    try {
                        GradientDrawable gd = (GradientDrawable) child;
                        gd.setColor(bg);
                        // HyperOS 4 tiles are full circles (radius == 71.5dp tile size).
                        gd.setCornerRadius(1000f);
                    } catch (Throwable ignored) {}
                }
            }
            if (count > 0) {
                int idx = count - 1;
                Drawable iconLayer = layer.getDrawable(idx);
                Object specObj = Xp.getField(state, "spec");
                String spec = specObj instanceof String ? (String) specObj : "";
                String os4Name = QsIconPack.iconNameForSpec(spec, st);
                Drawable os4 = os4Name == null ? null : QsIconPack.get().drawable(os4Name, tint);
                if (os4 != null) {
                    int sz = os4IconSizePx(iconViewObj, view);
                    layer.setLayerGravity(idx, Gravity.CENTER);
                    layer.setLayerSize(idx, sz, sz);
                    layer.setDrawable(idx, os4);
                } else if (iconLayer != null && !(iconLayer instanceof GradientDrawable)) {
                    try {
                        iconLayer.mutate();
                        iconLayer.setTint(tint);
                    } catch (Throwable ignored) {}
                }
            }
            iv.invalidate();
        }
    }

    private static void restyleCard(View card, Object cardObj) {
        if (!enabled(card.getContext())) return;
        Object stateObj = Xp.getField(cardObj, "state");
        int st = stateInt(stateObj);
        float dp = card.getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(24f * dp);
        bg.setColor(bgForState(st));
        card.setBackground(bg);

        List<TextView> texts = new ArrayList<>();
        collectTexts(card, texts);
        TextView title = null;
        for (TextView t : texts) {
            if (title == null || t.getTextSize() > title.getTextSize()) title = t;
        }
        for (TextView t : texts) {
            if (t == title) {
                t.setTextColor(st == 2 ? TEXT_DARK : TEXT_WHITE);
            } else {
                t.setTextColor(st == 2 ? TEXT_DARK_SECONDARY : TEXT_WHITE_SECONDARY);
            }
        }
    }

    private static void collectTexts(View v, List<TextView> out) {
        if (v instanceof TextView) {
            out.add((TextView) v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c != null) collectTexts(c, out);
            }
        }
    }
}