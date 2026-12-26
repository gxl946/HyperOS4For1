package io.github.gxl946.hyperos4for1;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

/** Soft breathing glow on nearby desktop icons while dragging an icon. */
public final class LauncherGlow {
    private static View sLayer;
    private static GlowDrawable sDrawable;
    private static ValueAnimator sPulse;

    private LauncherGlow() {}

    public static void start(Object launcher) {
        try {
            stop();
            if (launcher == null) return;
            Context ctx = launcher instanceof Context ? (Context) launcher : null;
            if (ctx == null) return;
            if (!Config.getBool(ctx, Config.KEY_LAUNCHER_GLOW, true)) return;

            Object layerObj = Xp.call(launcher, "getDragLayer", null);
            if (!(layerObj instanceof View)) return;
            View layer = (View) layerObj;
            if (layer.getWidth() <= 0 || layer.getHeight() <= 0) return;

            ClassLoader cl = launcher.getClass().getClassLoader();
            Class<?> shortcutCls = null, folderCls = null;
            try { shortcutCls = Class.forName("com.miui.home.launcher.ShortcutIcon", false, cl); } catch (Throwable ignored) {}
            try { folderCls = Class.forName("com.miui.home.launcher.FolderIcon", false, cl); } catch (Throwable ignored) {}

            List<View> icons = new ArrayList<>();
            collectIcons(layer, icons, shortcutCls, folderCls);
            if (icons.isEmpty()) return;

            GlowDrawable d = new GlowDrawable(ctx, layer, icons);
            d.setBounds(0, 0, layer.getWidth(), layer.getHeight());
            layer.getOverlay().add(d);
            sLayer = layer;
            sDrawable = d;

            ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(1000L);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setRepeatMode(ValueAnimator.REVERSE);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    GlowDrawable drawable = sDrawable;
                    if (drawable == null) return;
                    drawable.setPhase((Float) a.getAnimatedValue());
                    drawable.invalidateSelf();
                }
            });
            sPulse = anim;
            anim.start();
            Log.i(Xp.TAG, "launcher drag glow started, icons=" + icons.size());
        } catch (Throwable t) {
            Log.e(Xp.TAG, "LauncherGlow.start failed", t);
        }
    }

    private static void collectIcons(View v, List<View> out, Class<?> shortcutCls, Class<?> folderCls) {
        if (v == null) return;
        String cn = v.getClass().getName();
        if (cn.contains("DragView") || cn.contains("DragContainerLayout")) return;
        if ((shortcutCls != null && shortcutCls.isInstance(v)) || (folderCls != null && folderCls.isInstance(v))) {
            out.add(v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                collectIcons(g.getChildAt(i), out, shortcutCls, folderCls);
            }
        }
    }

    public static void move(int x, int y) {
        GlowDrawable d = sDrawable;
        if (d == null) return;
        d.setFinger(x, y);
        d.invalidateSelf();
    }

    public static void stop() {
        try {
            if (sPulse != null) {
                sPulse.cancel();
                sPulse = null;
            }
            if (sLayer != null && sDrawable != null) {
                sLayer.getOverlay().remove(sDrawable);
            }
        } catch (Throwable ignored) {}
        sDrawable = null;
        sLayer = null;
    }

    private static final class GlowDrawable extends Drawable {
        private final float density;
        private final View layer;
        private final List<View> icons;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float fingerX, fingerY;
        private float phase = 0.5f;

        GlowDrawable(Context ctx, View layer, List<View> icons) {
            density = ctx.getResources().getDisplayMetrics().density;
            this.layer = layer;
            this.icons = icons;
            fill.setStyle(Paint.Style.FILL);
            stroke.setStyle(Paint.Style.STROKE);
        }

        void setFinger(float x, float y) { fingerX = x; fingerY = y; }
        void setPhase(float p) { phase = p; }

        private float dp(float v) { return v * density; }

        @Override
        public void draw(Canvas canvas) {
            int w = getBounds().width();
            int h = getBounds().height();
            if (w <= 0 || h <= 0) return;

            float fx = fingerX;
            float fy = fingerY;
            float radius = Math.min(w, h) * 0.36f;
            float pulse = 0.72f + 0.28f * phase;
            int[] il = new int[2];
            int[] ll = new int[2];
            layer.getLocationInWindow(ll);

            BlurMaskFilter blur = new BlurMaskFilter(dp(9f), BlurMaskFilter.Blur.NORMAL);
            for (View icon : icons) {
                if (icon == null || !icon.isAttachedToWindow() || !icon.isShown() || icon.getAlpha() < 0.22f) continue;
                int iw = icon.getWidth(), ih = icon.getHeight();
                if (iw <= 0 || ih <= 0) continue;
                icon.getLocationInWindow(il);
                float l = il[0] - ll[0];
                float t = il[1] - ll[1];
                float r = l + iw;
                float b = t + ih;
                if (r <= 0 || l >= w || b <= 0 || t >= h) continue;

                float cx = (l + r) * 0.5f;
                float cy = (t + b) * 0.5f;
                float dx = cx - fx;
                float dy = cy - fy;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float intensity = 1f - dist / radius;
                if (dist < Math.max(iw, ih) * 0.42f) intensity = 1f;
                if (intensity <= 0.02f) continue;
                intensity = Math.min(1f, intensity);
                intensity = intensity * intensity * (3f - 2f * intensity);

                float pad = dp(8f);
                RectF rr = new RectF(l - pad, t - pad, r + pad, b + pad);
                float cr = Math.min(rr.width(), rr.height()) * 0.27f;

                fill.setColor(Color.argb((int) (40 * intensity * pulse), 255, 255, 255));
                canvas.drawRoundRect(rr, cr, cr, fill);

                stroke.setMaskFilter(blur);
                stroke.setStrokeWidth(dp(9f));
                stroke.setColor(Color.argb((int) (145 * intensity * pulse), 178, 219, 255));
                canvas.drawRoundRect(rr, cr, cr, stroke);

                stroke.setMaskFilter(null);
                stroke.setStrokeWidth(dp(2.6f));
                stroke.setColor(Color.argb((int) (240 * intensity * pulse), 218, 239, 255));
                canvas.drawRoundRect(rr, cr, cr, stroke);
            }
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
