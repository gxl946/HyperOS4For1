package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Rounded-rectangle soft glow that fades outward; used for QS tile click feedback. */
public final class GlowRingDrawable extends Drawable {
    private final float density;
    private final float radiusDp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float intensity = 1f;
    private float progress = 0f;
    private float cornerRadiusDp = 22f;

    public GlowRingDrawable(Context ctx, float cornerRadiusDp) {
        density = ctx == null ? 3f : ctx.getResources().getDisplayMetrics().density;
        this.cornerRadiusDp = cornerRadiusDp;
        radiusDp = cornerRadiusDp;
    }

    private float dp(float v) { return v * density; }

    public void setIntensity(float v) { intensity = Math.max(0f, Math.min(1f, v)); }
    public void setProgress(float v) { progress = Math.max(0f, Math.min(1f, v)); }

    @Override
    public void draw(Canvas canvas) {
        RectF b = new RectF(getBounds());
        if (b.width() <= 0 || b.height() <= 0) return;
        float rr = dp(radiusDp);
        float inset = dp(2f);
        RectF r = new RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
        float cr = Math.min(rr, Math.min(r.width(), r.height()) / 2f);

        // Faint white fill flash.
        paint.setStyle(Paint.Style.FILL);
        paint.setMaskFilter(null);
        paint.setShader(null);
        paint.setColor(Color.argb((int) (30 * intensity), 255, 255, 255));
        canvas.drawRoundRect(r, cr, cr, paint);

        // Soft outer glow.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3.2f));
        paint.setMaskFilter(new BlurMaskFilter(dp(8f), BlurMaskFilter.Blur.NORMAL));
        paint.setColor(Color.argb((int) (215 * intensity), 188, 224, 255));
        canvas.drawRoundRect(r, cr, cr, paint);

        // Expanding crisp ring.
        paint.setMaskFilter(null);
        float grow = dp(6f) * progress;
        RectF ring = new RectF(r.left - grow, r.top - grow, r.right + grow, r.bottom + grow);
        paint.setStrokeWidth(dp(1.8f));
        paint.setColor(Color.argb((int) (185 * intensity * (1f - progress * 0.75f)), 226, 243, 255));
        canvas.drawRoundRect(ring, cr + grow, cr + grow, paint);
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
