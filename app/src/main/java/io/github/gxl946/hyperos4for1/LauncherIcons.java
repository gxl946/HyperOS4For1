package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import io.github.libxposed.api.XposedModule;

/** Applies HyperOS 4 desktop icons: real OS 4 artwork + superellipse outline + soft 2.5D shadow. */
final class LauncherIcons {
    private static IconPack icons;

    private LauncherIcons() {}

    static void init(XposedModule mod) {
        icons = new IconPack(mod);
    }

    private static boolean enabled(Context ctx) {
        return ctx != null && Config.getBool(ctx, Config.KEY_LAUNCHER_STYLE, true);
    }

    private static boolean isWrapCandidate(Drawable d) {
        if (d == null || d instanceof Os4IconDrawable) return false;
        if (d instanceof ColorDrawable) return false;
        String cls = d.getClass().getName();
        if (cls.contains("ColorDrawable") || cls.contains("Transparent")) return false;
        return d.getIntrinsicWidth() > 0 || d.getIntrinsicHeight() > 0;
    }

    /** Called after ShortcutIcon.applyCompoundDrawables(): wraps or replaces the top compound drawable. */
    static void wrapShortcutCompound(Object shortcutObj) {
        if (!(shortcutObj instanceof TextView)) return;
        TextView tv = (TextView) shortcutObj;
        if (!enabled(tv.getContext())) return;
        Drawable[] cds = tv.getCompoundDrawables();
        if (cds == null || cds.length < 2) return;
        Drawable top = cds[1];
        if (!isWrapCandidate(top)) return;

        Drawable wrapped = null;
        Object tag = tv.getTag();
        if (icons != null && tag != null) {
            try {
                wrapped = icons.drawable(tag, tv.getContext(), tv.getResources().getDisplayMetrics().density);
            } catch (Throwable ignored) {}
        }
        if (wrapped == null) {
            wrapped = new Os4IconDrawable(top, tv.getResources().getDisplayMetrics().density);
        }
        if (!top.getBounds().isEmpty()) {
            wrapped.setBounds(top.getBounds());
        } else if (top.getIntrinsicWidth() > 0 && top.getIntrinsicHeight() > 0) {
            wrapped.setBounds(0, 0, top.getIntrinsicWidth(), top.getIntrinsicHeight());
        } else {
            int w = getInt(tv, "mLauncherIconWidth", 0);
            int h = getInt(tv, "mLauncherIconHeight", 0);
            if (w > 0 && h > 0) wrapped.setBounds(0, 0, w, h);
        }
        tv.setCompoundDrawables(null, wrapped, null, null);
    }

    /** Called after ShortcutIcon.setIconDrawableScale(): keep wrapper bounds in sync with the scaled icon. */
    static void syncShortcutScale(Object shortcutObj) {
        if (!(shortcutObj instanceof TextView)) return;
        TextView tv = (TextView) shortcutObj;
        Drawable[] cds = tv.getCompoundDrawables();
        if (cds == null || cds.length < 2) return;
        Drawable top = cds[1];
        if (!(top instanceof Os4IconDrawable)) return;
        Drawable original = (Drawable) Xp.getField(shortcutObj, "mIconDrawable");
        if (original == null) return;
        if (original.getBounds().isEmpty()) return;
        top.setBounds(original.getBounds());
        top.invalidateSelf();
        tv.invalidate();
    }

    /** Called after ItemIcon.setIconImageView(): wraps folder icons drawn in LauncherIconImageView. */
    static void wrapFolderIcon(Object itemIconObj) {
        if (itemIconObj == null) return;
        Object ivObj = Xp.getField(itemIconObj, "mIconImageView");
        if (!(ivObj instanceof ImageView)) return;
        ImageView iv = (ImageView) ivObj;
        if (!enabled(iv.getContext())) return;
        Drawable cur = iv.getDrawable();
        if (!isWrapCandidate(cur)) return;
        Os4IconDrawable wrapped = new Os4IconDrawable(cur, iv.getResources().getDisplayMetrics().density);
        iv.setImageDrawable(wrapped);
    }

    /** Called after folder preview icon's setMBuddyInfo(): swap the mini icon for OS 4 artwork. */
    static void replacePreviewIcon(Object viewObj) {
        if (!(viewObj instanceof ImageView)) return;
        ImageView iv = (ImageView) viewObj;
        Object info = Xp.getField(viewObj, "mBuddyInfo");
        if (info == null) return;
        if (!enabled(iv.getContext())) return;
        IconPack pack = icons;
        if (pack == null) return;
        Drawable art = null;
        try {
            art = pack.previewDrawable(info, iv.getContext(), iv.getResources().getDisplayMetrics().density);
        } catch (Throwable ignored) {}
        if (art != null) {
            iv.setImageDrawable(art);
        }
    }

    private static int getInt(Object obj, String name, int def) {
        Object v = Xp.getField(obj, name);
        if (v instanceof Number) return ((Number) v).intValue();
        return def;
    }
}