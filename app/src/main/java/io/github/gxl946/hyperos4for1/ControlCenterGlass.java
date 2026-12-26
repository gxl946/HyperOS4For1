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
import android.graphics.drawable.LayerDrawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import java.util.WeakHashMap;

/** Soft-glass layers for HyperOS 1 control center (both legacy QS and the plugin control center). */
public final class ControlCenterGlass {
    private static final WeakHashMap<View, Drawable> ORIGINALS = new WeakHashMap<>();
    private static final WeakHashMap<View, Drawable> APPLIED = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> WINDOW_ATTACHED = new WeakHashMap<>();
    private static final WeakHashMap<View, TileSheenDrawable> TILE_ATTACHED = new WeakHashMap<>();

    private ControlCenterGlass() {}

    /** Legacy HyperOS 1 quick settings container background hook (kept for non-plugin QS). */
    public static void install(Object containerObj) {
        try {
            if (!(containerObj instanceof View)) return;
            View container = (View) containerObj;
            Object bgObj = Xp.getField(container, "qsBackground");
            if (!(bgObj instanceof View)) {
                int id = container.getResources().getIdentifier("quick_settings_background", "id", "com.android.systemui");
                if (id != 0) bgObj = container.findViewById(id);
            }
            if (!(bgObj instanceof View)) return;
            View view = (View) bgObj;

            boolean enabled = Config.glass(view.getContext(), Config.KEY_CC_GLASS);
            Drawable applied = APPLIED.get(view);
            if (!enabled) {
                if (applied != null) {
                    Drawable original = ORIGINALS.get(view);
                    view.setBackground(original);
                    APPLIED.remove(view);
                }
                return;
            }
            if (applied != null) return;

            Drawable original = ORIGINALS.get(view);
            if (original == null) {
                original = view.getBackground();
                ORIGINALS.put(view, original);
            }
            QsGlassDrawable glass = new QsGlassDrawable(view.getContext());
            Drawable[] layers = original == null ? new Drawable[]{glass} : new Drawable[]{original, glass};
            view.setBackground(new LayerDrawable(layers));
            APPLIED.put(view, glass);
            Log.i(Xp.TAG, "control center soft glass installed");
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterGlass.install failed", t);
        }
    }

    /** Full-screen soft glass backdrop inside the HyperOS 1 plugin control center window. */
    public static void installWindow(Object rootObj) {
        try {
            if (!(rootObj instanceof ViewGroup)) return;
            ViewGroup root = (ViewGroup) rootObj;
            if (WINDOW_ATTACHED.containsKey(root)) return;
            Context ctx = root.getContext();
            GlassBackdropView backdrop = new GlassBackdropView(ctx);
            backdrop.setClickable(false);
            backdrop.setFocusable(false);
            backdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

            int index = 0;
            int bgId = 0;
            try { bgId = root.getResources().getIdentifier("theme_background", "id", "miui.systemui.plugin"); } catch (Throwable ignored) {}
            if (bgId == 0) {
                try { bgId = root.getResources().getIdentifier("theme_background", "id", "miui.systemui.plugin.overlay"); } catch (Throwable ignored) {}
            }
            if (bgId != 0) {
                for (int i = 0; i < root.getChildCount(); i++) {
                    if (root.getChildAt(i).getId() == bgId) { index = i + 1; break; }
                }
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            root.addView(backdrop, index, lp);
            WINDOW_ATTACHED.put(root, Boolean.TRUE);
            Log.i(Xp.TAG, "control center plugin soft glass installed at index " + index);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterGlass.installWindow failed", t);
        }
    }

    /** Attach a glossy glass reflection + rim to a control center tile / card. */
    public static void decorateTile(Object tileObj) {
        try {
            if (!(tileObj instanceof View)) return;
            final View tile = (View) tileObj;
            if (TILE_ATTACHED.containsKey(tile)) return;
            TileSheenDrawable d = new TileSheenDrawable(tile.getContext());
            if (tile.getWidth() > 0 && tile.getHeight() > 0) {
                d.setBounds(0, 0, tile.getWidth(), tile.getHeight());
            }
            tile.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                     int ol, int ot, int or, int ob) {
                    TileSheenDrawable cur = TILE_ATTACHED.get(tile);
                    if (cur != null) {
                        cur.setBounds(0, 0, r - l, b - t);
                        cur.invalidateSelf();
                    }
                }
            });
            tile.getOverlay().add(d);
            TILE_ATTACHED.put(tile, d);
        } catch (Throwable t) {
            Log.e(Xp.TAG, "ControlCenterGlass.decorateTile failed", t);
        }
    }

    public static void pulseTile(Object tileObj) {
        if (tileObj instanceof View) TileGlow.pulse((View) tileObj);
    }

    private static int dp(float v, float density) { return Math.round(v * density); }

    private static final class GlassBackdropView extends View {
        private final float density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        GlassBackdropView(Context context) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            setWillNotDraw(false);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!Config.glass(getContext(), Config.KEY_CC_GLASS)) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            // Full-screen cool glass wash.
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x7AD0E6FF, 0x4FFFFFFF, 0x24D4E7FF, 0x14FFFFFF, 0x38070E1D},
                    new float[]{0f, 0.24f, 0.52f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            // Upper-right bloom.
            paint.setShader(new RadialGradient(w * 0.82f, h * 0.07f, Math.max(w * 0.78f, 280f * density),
                    new int[]{0x78FFFFFF, 0x30D8EEFF, 0x00FFFFFF},
                    new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h * 0.72f, paint);

            // Left-middle cyan bloom.
            paint.setShader(new RadialGradient(w * 0.06f, h * 0.40f, Math.max(w * 0.62f, 260f * density),
                    new int[]{0x33B8E2FF, 0x14B8E2FF, 0x00B8E2FF},
                    new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, h * 0.08f, w, h * 0.80f, paint);

            // Diagonal glass reflection.
            paint.setShader(new LinearGradient(0, 0, w, h,
                    new int[]{0x00FFFFFF, 0x00FFFFFF, 0x20FFFFFF, 0x00FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.30f, 0.42f, 0.54f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            // Bottom depth shade.
            paint.setShader(new LinearGradient(0, h * 0.62f, 0, h,
                    0x00060C18, 0x3A060C18, Shader.TileMode.CLAMP));
            canvas.drawRect(0, h * 0.62f, w, h, paint);

            // Top glass edge highlight.
            paint.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{0x00FFFFFF, 0x99FFFFFF, 0x00FFFFFF},
                    new float[]{0.08f, 0.5f, 0.92f}, Shader.TileMode.CLAMP));
            float edge = Math.max(1.5f, 1.5f * density);
            canvas.drawRoundRect(new RectF(w * 0.06f, 0, w * 0.94f, edge), edge, edge, paint);
            paint.setShader(null);
        }
    }

    private static final class TileSheenDrawable extends Drawable {
        private final Context ctx;
        private final float density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        TileSheenDrawable(Context ctx) {
            this.ctx = ctx;
            density = ctx.getResources().getDisplayMetrics().density;
        }

        @Override
        public void draw(Canvas canvas) {
            if (!Config.glass(ctx, Config.KEY_CC_GLASS)) return;
            RectF b = new RectF(getBounds());
            if (b.width() <= 2 || b.height() <= 2) return;
            float inset = 1f * density;
            RectF r = new RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            float min = Math.min(r.width(), r.height());
            float radius = Math.min(26f * density, min * 0.26f);
            path.reset();
            path.addRoundRect(r, radius, radius, Path.Direction.CW);

            canvas.save();
            canvas.clipPath(path);

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    new int[]{0x40FFFFFF, 0x22EAF4FF, 0x05FFFFFF, 0x24060C1A},
                    new float[]{0f, 0.26f, 0.56f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(r, paint);

            paint.setShader(new RadialGradient(r.left + r.width() * 0.82f, r.top + r.height() * 0.12f,
                    Math.max(min * 0.85f, 1f),
                    new int[]{0x45FFFFFF, 0x1AD7EBFF, 0x00FFFFFF},
                    new float[]{0f, 0.40f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(r, paint);

            Path band = new Path();
            float w = r.width(), h = r.height();
            band.moveTo(r.left - w * 0.10f, r.top);
            band.lineTo(r.left + w * 0.22f, r.top);
            band.lineTo(r.left - w * 0.04f, r.bottom);
            band.lineTo(r.left - w * 0.36f, r.bottom);
            band.close();
            paint.setShader(null);
            paint.setColor(0x18FFFFFF);
            canvas.drawPath(band, paint);

            paint.setShader(new LinearGradient(0, r.top + h * 0.74f, 0, r.bottom,
                    0x00000000, 0x2A050B18, Shader.TileMode.CLAMP));
            canvas.drawRect(r, paint);
            canvas.restore();

            paint.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{0x99FFFFFF, 0x66D8ECFF, 0x40FFFFFF, 0x6AFFFFFF},
                    new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.25f * density);
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
