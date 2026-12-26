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

/** Soft-light glass background for the HyperOS 1 control center. */
public final class QsGlassDrawable extends Drawable {
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int alpha = 255;

    public QsGlassDrawable(Context ctx) {
        density = ctx == null ? 3f : ctx.getResources().getDisplayMetrics().density;
    }

    private float dp(float v) { return v * density; }

    private int withAlpha(int color, int a) {
        return (color & 0x00FFFFFF) | ((a * alpha / 255) << 24);
    }

    @Override
    public void draw(Canvas canvas) {
        RectF b = new RectF(getBounds());
        float w = b.width();
        float h = b.height();
        if (w <= 0 || h <= 0) return;

        float r = dp(30);
        Path path = new Path();
        path.addRoundRect(b, new float[]{r, r, r, r, 0, 0, 0, 0}, Path.Direction.CW);

        // Base translucent glass gradient: a cool sheen at the top, fading into the panel.
        paint.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                new int[]{withAlpha(0x3ED9E9FF, 0x3E), withAlpha(0x1EFFFFFF, 0x1E),
                        withAlpha(0x12D4E4FF, 0x12), withAlpha(0x081C2A46, 0x08)},
                new float[]{0f, 0.28f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);

        canvas.save();
        canvas.clipPath(path);

        // Soft bloom in the upper-right corner.
        paint.setShader(new RadialGradient(b.left + w * 0.82f, b.top + dp(24f),
                Math.max(w * 0.72f, dp(260f)),
                new int[]{withAlpha(0x40FFFFFF, 0x40), withAlpha(0x20CFE6FF, 0x20), withAlpha(0x00FFFFFF, 0)},
                new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(b, paint);

        // Diagonal glass reflection.
        paint.setShader(new LinearGradient(b.left, b.top, b.right, b.top + h * 0.42f,
                new int[]{withAlpha(0x00FFFFFF, 0), withAlpha(0x12FFFFFF, 0x12), withAlpha(0x00FFFFFF, 0)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(b, paint);

        // Bottom cool tint for depth.
        paint.setShader(new LinearGradient(0, b.top + h * 0.62f, 0, b.bottom,
                withAlpha(0x00000000, 0), withAlpha(0x26040A18, 0x26), Shader.TileMode.CLAMP));
        canvas.drawRect(b, paint);
        canvas.restore();

        // Thin rim highlight.
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.25f));
        paint.setColor(withAlpha(0x5CFFFFFF, 0x5C));
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
