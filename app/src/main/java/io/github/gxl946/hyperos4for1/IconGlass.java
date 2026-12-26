package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Draws a HyperOS 4 style glass tile reflection over an app icon. */
public final class IconGlass {
    private static final Paint PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();

    private IconGlass() {}

    public static void draw(Canvas canvas, Rect rect, float density) {
        if (canvas == null || rect == null) return;
        int iw = rect.width();
        int ih = rect.height();
        if (iw <= 4 || ih <= 4) return;

        float d = density <= 0f ? 3f : density;
        float inset = 1f * d;
        RectF r = new RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
        float min = Math.min(r.width(), r.height());
        float radius = min * 0.255f;
        PATH.reset();
        PATH.addRoundRect(r, radius, radius, Path.Direction.CW);

        canvas.save();
        canvas.clipPath(PATH);

        // Main glass body gradient: bright cool sheen at the top, deep transparent bottom.
        PAINT.setStyle(Paint.Style.FILL);
        PAINT.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                new int[]{0x84FFFFFF, 0x4AEAF4FF, 0x14FFFFFF, 0x2C091222},
                new float[]{0f, 0.26f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(r, PAINT);

        // Soft bloom in the upper-right corner.
        PAINT.setShader(new RadialGradient(r.left + r.width() * 0.80f, r.top + r.height() * 0.10f,
                Math.max(min * 0.85f, 1f),
                new int[]{0x7AFFFFFF, 0x2AD7EBFF, 0x00FFFFFF},
                new float[]{0f, 0.40f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(r, PAINT);

        // Diagonal glass reflection bands.
        float w = r.width(), h = r.height();
        Path band = new Path();
        band.moveTo(r.left + w * 0.02f, r.top);
        band.lineTo(r.left + w * 0.44f, r.top);
        band.lineTo(r.left + w * 0.12f, r.bottom);
        band.lineTo(r.left - w * 0.28f, r.bottom);
        band.close();
        PAINT.setShader(null);
        PAINT.setColor(0x2AFFFFFF);
        canvas.drawPath(band, PAINT);
        band.reset();
        band.moveTo(r.left + w * 0.53f, r.top);
        band.lineTo(r.left + w * 0.61f, r.top);
        band.lineTo(r.left + w * 0.29f, r.bottom);
        band.lineTo(r.left + w * 0.21f, r.bottom);
        band.close();
        PAINT.setColor(0x1CFFFFFF);
        canvas.drawPath(band, PAINT);

        // Bottom inner shadow for glass thickness.
        PAINT.setShader(new LinearGradient(0, r.top + h * 0.72f, 0, r.bottom,
                0x00000000, 0x38050B18, Shader.TileMode.CLAMP));
        canvas.drawRect(r, PAINT);
        canvas.restore();

        // Rim highlight (stronger on top-left, softer at bottom-right).
        PAINT.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                new int[]{0xD6FFFFFF, 0x80D8ECFF, 0x55FFFFFF, 0x6EFFFFFF},
                new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        PAINT.setStyle(Paint.Style.STROKE);
        PAINT.setStrokeWidth(1.65f * d);
        canvas.drawPath(PATH, PAINT);

        // Thin inner top highlight line.
        PAINT.setShader(null);
        PAINT.setColor(0x66FFFFFF);
        PAINT.setStrokeWidth(1.0f * d);
        RectF inner = new RectF(r.left + 2.2f * d, r.top + 2.2f * d, r.right - 2.2f * d, r.bottom - 2.2f * d);
        PATH.reset();
        PATH.addRoundRect(inner, Math.max(0f, radius - 2.2f * d), Math.max(0f, radius - 2.2f * d), Path.Direction.CW);
        canvas.drawPath(PATH, PAINT);
        PAINT.setStyle(Paint.Style.FILL);
        PAINT.setShader(null);
    }

    /** Foreground/overlay drawable for folder icons. */
    public static final class DrawableOverlay extends Drawable {
        private final Context ctx;
        private final float density;

        public DrawableOverlay(Context ctx) {
            this.ctx = ctx;
            density = ctx.getResources().getDisplayMetrics().density;
        }

        @Override
        public void draw(Canvas canvas) {
            if (!Config.glass(ctx, Config.KEY_LAUNCHER_ICONS)) return;
            IconGlass.draw(canvas, getBounds(), density);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
