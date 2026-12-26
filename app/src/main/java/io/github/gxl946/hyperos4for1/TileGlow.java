package io.github.gxl946.hyperos4for1;

import android.util.Log;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.WeakHashMap;

/** Soft glow pulse whenever a control center tile changes state. */
public final class TileGlow {
    private static final WeakHashMap<View, Running> RUNNING = new WeakHashMap<>();

    private static final class Running {
        final GlowRingDrawable drawable;
        final ValueAnimator animator;
        Running(GlowRingDrawable d, ValueAnimator a) { drawable = d; animator = a; }
    }

    private TileGlow() {}

    public static void pulse(final View view) {
        try {
            if (view == null) return;
            if (!Config.glass(view.getContext(), Config.KEY_QS_TILE_GLOW)) return;
            if (view.getWidth() <= 0 || view.getHeight() <= 0) {
                view.post(new Runnable() {
                    @Override public void run() { pulse(view); }
                });
                return;
            }

            Running old = RUNNING.remove(view);
            if (old != null) {
                old.animator.cancel();
                view.getOverlay().remove(old.drawable);
            }

            final GlowRingDrawable drawable = new GlowRingDrawable(view.getContext(), 24f);
            drawable.setBounds(0, 0, view.getWidth(), view.getHeight());
            view.getOverlay().add(drawable);

            final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(520L);
            anim.setInterpolator(new DecelerateInterpolator(1.8f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    float f = (Float) a.getAnimatedValue();
                    drawable.setProgress(f);
                    drawable.setIntensity(1f - f * 0.9f);
                    drawable.invalidateSelf();
                }
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator a) {
                    view.getOverlay().remove(drawable);
                    Running cur = RUNNING.get(view);
                    if (cur != null && cur.drawable == drawable) RUNNING.remove(view);
                }
            });
            RUNNING.put(view, new Running(drawable, anim));
            anim.start();
        } catch (Throwable t) {
            Log.e(Xp.TAG, "TileGlow.pulse failed", t);
        }
    }
}
