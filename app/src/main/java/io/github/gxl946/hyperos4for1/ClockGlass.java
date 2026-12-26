package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.util.Log;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.RelativeLayout;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

/** Lock-screen clock soft glass backdrop + text glow. */
public final class ClockGlass {
    private static final WeakHashMap<View, Backdrop> ATTACHED = new WeakHashMap<>();
    private static final WeakHashMap<Object, Boolean> GLOW_APPLIED = new WeakHashMap<>();

    private ClockGlass() {}

    public static void attach(View clockSwitch) {
        try {
            if (clockSwitch == null || !(clockSwitch instanceof ViewGroup)) return;
            synchronized (ATTACHED) {
                if (ATTACHED.containsKey(clockSwitch)) return;
            }
            Backdrop backdrop = new Backdrop(clockSwitch.getContext(), clockSwitch);
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(0, 0);
            ((ViewGroup) clockSwitch).addView(backdrop, 0, lp);
            synchronized (ATTACHED) { ATTACHED.put(clockSwitch, backdrop); }
            Log.i(Xp.TAG, "lock clock glass attached");
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ClockGlass.attach failed", t);
        }
    }

    /** Called before AnimatableClockView#onDraw; adds a soft halo to the clock glyphs. */
    public static void applyTextGlow(Object clockView) {
        try {
            if (!(clockView instanceof View)) return;
            View view = (View) clockView;
            boolean enabled = Config.glass(view.getContext(), Config.KEY_LOCK_CLOCK_GLASS);
            Object animator = Xp.getField(view, "textAnimator");
            if (animator == null) return;
            Object interpolator = Xp.getField(animator, "textInterpolator");
            if (interpolator == null) return;
            Object baseObj = Xp.getField(interpolator, "basePaint");
            Object targetObj = Xp.getField(interpolator, "targetPaint");
            if (!(baseObj instanceof Paint) || !(targetObj instanceof Paint)) return;
            Paint basePaint = (Paint) baseObj;
            Paint targetPaint = (Paint) targetObj;
            float density = view.getResources().getDisplayMetrics().density;
            if (enabled) {
                float radius = 11f * density;
                float dy = 1.4f * density;
                int color = 0x66D8ECFF;
                basePaint.setShadowLayer(radius, 0f, dy, color);
                targetPaint.setShadowLayer(radius, 0f, dy, color);
                GLOW_APPLIED.put(interpolator, Boolean.TRUE);
            } else if (GLOW_APPLIED.remove(interpolator) != null) {
                basePaint.clearShadowLayer();
                targetPaint.clearShadowLayer();
            }
        } catch (Throwable ignored) {}
    }

    private static final class Backdrop extends View {
        private final View parentSwitch;
        private final Field largeField;
        private final Field smallField;
        private boolean laidOutOnce;

        Backdrop(Context context, View parentSwitch) {
            super(context);
            setWillNotDraw(false);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            this.parentSwitch = parentSwitch;
            this.largeField = Xp.findField(parentSwitch.getClass(), "mLargeClockFrame");
            this.smallField = Xp.findField(parentSwitch.getClass(), "mClockFrame");
            parentSwitch.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    updateGeometry();
                    return true;
                }
            });
        }

        private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

        private View pickActive() {
            View large = null, small = null;
            try { large = largeField == null ? null : (View) largeField.get(parentSwitch); } catch (Throwable ignored) {}
            try { small = smallField == null ? null : (View) smallField.get(parentSwitch); } catch (Throwable ignored) {}
            if (isActive(large)) return large;
            if (isActive(small)) return small;
            return null;
        }

        private boolean isActive(View v) {
            return v != null && v.getParent() == parentSwitch && v.getVisibility() == VISIBLE
                    && v.getWidth() > 0 && v.getHeight() > 0 && v.getAlpha() > 0.03f;
        }

        private void updateGeometry() {
            if (getParent() == null) return;
            boolean enabled = Config.glass(getContext(), Config.KEY_LOCK_CLOCK_GLASS);
            View active = enabled ? pickActive() : null;
            if (active == null) {
                if (getVisibility() != INVISIBLE) setVisibility(INVISIBLE);
                return;
            }
            int padX = (int) dp(14f);
            int padY = (int) dp(9f);
            int l = active.getLeft() - padX;
            int t = active.getTop() - padY;
            int w = active.getWidth() + padX * 2;
            int h = active.getHeight() + padY * 2;
            if (getLayoutParams() instanceof RelativeLayout.LayoutParams) {
                RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams) getLayoutParams();
                if (lp.width != w || lp.height != h || lp.leftMargin != l || lp.topMargin != t) {
                    lp.width = w;
                    lp.height = h;
                    lp.leftMargin = l;
                    lp.topMargin = t;
                    setLayoutParams(lp);
                }
            }
            float a = active.getAlpha();
            if (Math.abs(getAlpha() - a) > 0.01f) setAlpha(a);
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
            if (!laidOutOnce) {
                laidOutOnce = true;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            RectF b = new RectF(dp(3f), dp(3f), w - dp(3f), h - dp(3f));
            float radius = Math.min(dp(30f), b.height() * 0.42f);
            Path path = new Path();
            path.addRoundRect(b, radius, radius, Path.Direction.CW);

            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                    new int[]{0x3AFFFFFF, 0x20D7E9FF, 0x12FFFFFF, 0x0ACFE4FF},
                    new float[]{0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);

            canvas.save();
            canvas.clipPath(path);
            paint.setShader(new RadialGradient(b.left + b.width() * 0.78f, b.top + b.height() * 0.12f,
                    Math.max(b.width() * 0.72f, dp(160f)),
                    new int[]{0x42FFFFFF, 0x1CD9ECFF, 0x00FFFFFF}, new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);
            paint.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x00060D1C, 0x28060D1C, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);
            canvas.restore();

            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.2f));
            paint.setColor(0x5EFFFFFF);
            canvas.drawPath(path, paint);
        }
    }
}
