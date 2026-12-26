package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.util.WeakHashMap;

/** Soft light aura behind the HyperOS 1 AOD clock. */
public final class AodGlow {
    private static final WeakHashMap<View, GlowView> INSTALLED = new WeakHashMap<>();

    private AodGlow() {}

    public static void install(Object aodObj) {
        try {
            if (!(aodObj instanceof View)) return;
            if (!(aodObj instanceof ViewGroup)) return;
            View aodView = (View) aodObj;
            View container = null;
            int id = aodView.getResources().getIdentifier("clock_container", "id", "com.miui.aod");
            if (id != 0) container = aodView.findViewById(id);
            if (container == null) container = (View) Xp.getField(aodView, "mTableModeContainer");
            if (container == null) return;

            GlowView glow = INSTALLED.get(aodView);
            if (glow == null || glow.getParent() != aodView) {
                glow = new GlowView(aodView.getContext());
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                ((ViewGroup) aodView).addView(glow, 0, lp);
                INSTALLED.put(aodView, glow);
                Log.i(Xp.TAG, "AOD soft glow installed");
            }
            glow.bindContainer(container);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "AodGlow.install failed", t);
        }
    }

    private static final class GlowView extends View {
        private View container;
        private final View.OnLayoutChangeListener layoutListener;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GlowView(Context context) {
            super(context);
            setWillNotDraw(false);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            layoutListener = new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    invalidate();
                }
            };
        }

        void bindContainer(View c) {
            if (container != c) {
                if (container != null) container.removeOnLayoutChangeListener(layoutListener);
                container = c;
                if (container != null) container.addOnLayoutChangeListener(layoutListener);
            }
            invalidate();
        }

        private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

        @Override
        protected void onDraw(Canvas canvas) {
            View c = container;
            if (c == null) return;
            if (!Config.glass(getContext(), Config.KEY_AOD_GLOW)) return;
            if (getWidth() <= 0 || getHeight() <= 0) return;

            int[] cl = new int[2];
            int[] sl = new int[2];
            c.getLocationInWindow(cl);
            getLocationInWindow(sl);
            float l = cl[0] - sl[0];
            float t = cl[1] - sl[1];
            float r = l + c.getWidth();
            float b = t + c.getHeight();
            if (r - l <= 1f || b - t <= 1f) {
                // Fallback: a gentle aura around the upper-middle of the screen.
                l = getWidth() * 0.16f;
                r = getWidth() * 0.84f;
                t = getHeight() * 0.22f;
                b = getHeight() * 0.48f;
            }
            // If the container covers nearly whole screen, center the aura where AOD clocks usually sit.
            if ((r - l) > getWidth() * 0.92f && (b - t) > getHeight() * 0.55f) {
                l = getWidth() * 0.16f;
                r = getWidth() * 0.84f;
                t = getHeight() * 0.20f;
                b = getHeight() * 0.50f;
            }

            float cx = (l + r) * 0.5f;
            float cy = (t + b) * 0.5f;
            float radius = Math.max(r - l, b - t) * 0.72f + dp(28f);
            if (radius <= 1f) return;

            paint.setShader(new RadialGradient(cx, cy, radius,
                    new int[]{0x5AD8EBFF, 0x38C0DEFF, 0x18D9ECFF, 0x00FFFFFF},
                    new float[]{0f, 0.40f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawOval(cx - radius, cy - radius * 0.82f, cx + radius, cy + radius * 0.82f, paint);

            float inner = radius * 0.46f;
            paint.setShader(new RadialGradient(cx, cy, inner,
                    new int[]{0x33FFFFFF, 0x14D8EBFF, 0x00FFFFFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawOval(cx - inner, cy - inner * 0.78f, cx + inner, cy + inner * 0.78f, paint);
            paint.setShader(null);
        }
    }
}
