package io.github.gxl946.hyperos4for1;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.WeakHashMap;

/** Adds a soft glass sheen + glow rim to MIUI notification cards. */
public final class NotificationGlass {
    private static final WeakHashMap<View, Holder> HOLDERS = new WeakHashMap<>();

    private static final class Holder {
        final GlassDrawable drawable;
        final ValueAnimator animator;
        final View.OnLayoutChangeListener listener;
        Holder(GlassDrawable d, ValueAnimator a, View.OnLayoutChangeListener l) { drawable = d; animator = a; listener = l; }
    }

    private NotificationGlass() {}

    public static void attach(final View row) {
        try {
            if (row == null) return;
            synchronized (HOLDERS) {
                if (HOLDERS.containsKey(row)) return;
            }
            final GlassDrawable drawable = new GlassDrawable(row.getContext());
            drawable.setBounds(0, 0, row.getWidth(), row.getHeight());
            row.getOverlay().add(drawable);

            View.OnLayoutChangeListener listener = new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    int w = r - l, h = b - t;
                    if (drawable.getBounds().right != w || drawable.getBounds().bottom != h) {
                        drawable.setBounds(0, 0, w, h);
                        drawable.invalidateSelf();
                    }
                }
            };
            row.addOnLayoutChangeListener(listener);

            final ValueAnimator anim = ValueAnimator.ofFloat(1f, 0f);
            anim.setDuration(1500L);
            anim.setInterpolator(new DecelerateInterpolator(1.7f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    float t = (Float) a.getAnimatedValue();
                    drawable.setIntensity(0.35f + 0.65f * t);
                    drawable.invalidateSelf();
                }
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator a) {
                    drawable.setIntensity(0.35f);
                    drawable.invalidateSelf();
                }
            });
            Holder holder = new Holder(drawable, anim, listener);
            synchronized (HOLDERS) { HOLDERS.put(row, holder); }
            anim.start();
        } catch (Throwable t) {
            Log.e(Xp.TAG, "NotificationGlass.attach failed", t);
        }
    }

    public static void detach(View row) {
        try {
            Holder h;
            synchronized (HOLDERS) { h = HOLDERS.remove(row); }
            if (h == null) return;
            h.animator.cancel();
            row.removeOnLayoutChangeListener(h.listener);
            row.getOverlay().remove(h.drawable);
        } catch (Throwable ignored) {}
    }

    private static final class GlassDrawable extends Drawable {
        private final Context context;
        private final float density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float intensity = 1f;

        GlassDrawable(Context ctx) {
            context = ctx;
            density = ctx == null ? 3f : ctx.getResources().getDisplayMetrics().density;
        }

        private float dp(float v) { return v * density; }

        void setIntensity(float v) { intensity = Math.max(0f, Math.min(1f, v)); }

        @Override
        public void draw(Canvas canvas) {
            if (!Config.glass(context, Config.KEY_NOTIF_GLASS)) return;
            RectF b = new RectF(getBounds());
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            float radius = Math.min(dp(24f), Math.min(w, h) * 0.35f);
            Path path = new Path();
            path.addRoundRect(b, radius, radius, Path.Direction.CW);

            canvas.save();
            canvas.clipPath(path);
            paint.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                    new int[]{0x1CFFFFFF, 0x0BFFFFFF, 0x04FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.35f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);
            canvas.restore();

            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(((int) (78 * intensity) << 24) | 0xCFE6FF);
            float inset = dp(0.8f);
            RectF rim = new RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            canvas.drawRoundRect(rim, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
