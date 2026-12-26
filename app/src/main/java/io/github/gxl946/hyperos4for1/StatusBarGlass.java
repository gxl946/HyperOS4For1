package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.util.WeakHashMap;

/** HyperOS 4 style glass treatment for the HyperOS 1 status bar. */
public final class StatusBarGlass {
    private static final WeakHashMap<View, Boolean> BAR_ATTACHED = new WeakHashMap<>();
    private static final WeakHashMap<View, View> WASH = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> CLOCK_ATTACHED = new WeakHashMap<>();
    private static final WeakHashMap<View, Drawable> CAPSULE_ORIG_BG = new WeakHashMap<>();
    private static final WeakHashMap<View, int[]> CAPSULE_ORIG_PAD = new WeakHashMap<>();
    private static final WeakHashMap<View, Drawable> CLOCK_ORIG_BG = new WeakHashMap<>();
    private static final WeakHashMap<View, int[]> CLOCK_ORIG_PAD = new WeakHashMap<>();

    private StatusBarGlass() {}

    public static void attachBar(Object rootObj) {
        try {
            if (!(rootObj instanceof View)) return;
            View root = (View) rootObj;
            Context ctx = root.getContext();

            // Full-width soft glass wash behind status bar icons.
            if (!BAR_ATTACHED.containsKey(root) && root instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) root;
                View wash = new WashView(ctx);
                ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                vg.addView(wash, 0, lp);
                BAR_ATTACHED.put(root, Boolean.TRUE);
                WASH.put(root, wash);
            }

            // Glass capsule behind the right-side signal / wifi / battery icons.
            Object capsuleObj = Xp.getField(root, "mStatusBatteryContainer");
            if (!(capsuleObj instanceof View)) {
                int id = root.getResources().getIdentifier("system_icons", "id", "com.android.systemui");
                if (id != 0) capsuleObj = root.findViewById(id);
            }
            if (capsuleObj instanceof View) {
                View capsule = (View) capsuleObj;
                if (!CAPSULE_ORIG_BG.containsKey(capsule)) {
                    CAPSULE_ORIG_BG.put(capsule, capsule.getBackground());
                    CAPSULE_ORIG_PAD.put(capsule, new int[]{capsule.getPaddingLeft(), capsule.getPaddingTop(),
                            capsule.getPaddingRight(), capsule.getPaddingBottom()});
                    int padH = dp(ctx, 9);
                    capsule.setPadding(capsule.getPaddingLeft() + padH, capsule.getPaddingTop(),
                            capsule.getPaddingRight() + padH, capsule.getPaddingBottom());
                    if (capsule instanceof ViewGroup) ((ViewGroup) capsule).setClipToPadding(false);
                    capsule.setBackground(new CapsuleDrawable(ctx));
                }
            }
            Log.i(Xp.TAG, "status bar soft glass attached");
        } catch (Throwable t) {
            Log.e(Xp.TAG, "StatusBarGlass.attachBar failed", t);
        }
    }

    public static void attachClock(Object clockObj) {
        try {
            if (!(clockObj instanceof View)) return;
            View clock = (View) clockObj;
            String cn = clock.getClass().getName();
            if (!cn.equals("com.android.systemui.statusbar.views.MiuiStatusBarClock")) return;
            if (CLOCK_ATTACHED.containsKey(clock)) return;
            CLOCK_ATTACHED.put(clock, Boolean.TRUE);
            Context ctx = clock.getContext();
            CLOCK_ORIG_BG.put(clock, clock.getBackground());
            CLOCK_ORIG_PAD.put(clock, new int[]{clock.getPaddingLeft(), clock.getPaddingTop(),
                    clock.getPaddingRight(), clock.getPaddingBottom()});
            int padH = dp(ctx, 9);
            int padV = dp(ctx, 2);
            clock.setPadding(clock.getPaddingLeft() + padH, clock.getPaddingTop() + padV,
                    clock.getPaddingRight() + padH, clock.getPaddingBottom() + padV);
            clock.setBackground(new ClockPillDrawable(ctx));
            Log.i(Xp.TAG, "status bar clock glass attached");
        } catch (Throwable t) {
            Log.e(Xp.TAG, "StatusBarGlass.attachClock failed", t);
        }
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    /** Soft gradient wash + glass hairline at the bottom edge of the status bar. */
    private static final class WashView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        WashView(Context context) {
            super(context);
            setWillNotDraw(false);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!Config.glass(getContext(), Config.KEY_STATUS_BAR_GLASS)) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float d = getResources().getDisplayMetrics().density;

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x5AD8E9FF, 0x2EFFFFFF, 0x10FFFFFF, 0x140A152B},
                    new float[]{0f, 0.42f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            paint.setShader(new RadialGradient(w * 0.86f, 0, Math.max(w * 0.72f, 220f * d),
                    new int[]{0x40FFFFFF, 0x1ACFE6FF, 0x00FFFFFF},
                    new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h * 0.95f, paint);

            paint.setShader(new LinearGradient(w * 0.12f, 0, w * 0.88f, 0,
                    new int[]{0x00FFFFFF, 0x85FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            float lineH = Math.max(1.2f, 1.2f * d);
            canvas.drawRoundRect(new RectF(w * 0.08f, h - lineH * 2f, w * 0.92f, h), lineH, lineH, paint);
            paint.setShader(null);
        }
    }

    private static final class CapsuleDrawable extends Drawable {
        private final Context ctx;
        private final float density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        CapsuleDrawable(Context ctx) {
            this.ctx = ctx;
            density = ctx.getResources().getDisplayMetrics().density;
        }

        @Override
        public void draw(Canvas canvas) {
            if (!Config.glass(ctx, Config.KEY_STATUS_BAR_GLASS)) return;
            RectF b = new RectF(getBounds());
            if (b.width() <= 0 || b.height() <= 0) return;
            float insetV = 5f * density;
            RectF r = new RectF(b.left + 1f * density, b.top + insetV, b.right - 1f * density, b.bottom - insetV);
            if (r.height() <= 2f * density) r.set(b);
            float cr = r.height() / 2f;
            path.reset();
            path.addRoundRect(r, cr, cr, Path.Direction.CW);

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{0x52FFFFFF, 0x26D7E8FF, 0x145B7FB8, 0x2A08101F},
                    new float[]{0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);

            paint.setShader(new LinearGradient(r.left, r.top, r.left + r.width() * 0.7f, r.top,
                    new int[]{0x38FFFFFF, 0x00FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);

            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.05f * density);
            paint.setColor(0x80FFFFFF);
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class ClockPillDrawable extends Drawable {
        private final Context ctx;
        private final float density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        ClockPillDrawable(Context ctx) {
            this.ctx = ctx;
            density = ctx.getResources().getDisplayMetrics().density;
        }

        @Override
        public void draw(Canvas canvas) {
            if (!Config.glass(ctx, Config.KEY_STATUS_BAR_GLASS)) return;
            RectF b = new RectF(getBounds());
            if (b.width() <= 0 || b.height() <= 0) return;
            float insetV = 6f * density;
            RectF r = new RectF(b.left, b.top + insetV, b.right, b.bottom - insetV);
            if (r.height() <= 2f * density) r.set(b);
            float cr = r.height() / 2f;
            path.reset();
            path.addRoundRect(r, cr, cr, Path.Direction.CW);

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{0x55FFFFFF, 0x2AD7E8FF, 0x1B6C8FC8, 0x33070E1D},
                    new float[]{0f, 0.34f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);

            paint.setShader(new RadialGradient(r.left + r.width() * 0.78f, r.top,
                    Math.max(r.width(), r.height()),
                    new int[]{0x40FFFFFF, 0x00FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);

            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.1f * density);
            paint.setColor(0x88FFFFFF);
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
