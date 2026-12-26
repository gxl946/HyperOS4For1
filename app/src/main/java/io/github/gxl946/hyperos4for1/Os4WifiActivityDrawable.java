package io.github.gxl946.hyperos4for1;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * HyperOS 4 Wi-Fi data-activity indicator (stat_sys_wifi_in/out/inout, 6 x 20 viewport):
 * two small solid triangles, the active direction full-opacity and the idle one dimmed.
 */
final class Os4WifiActivityDrawable extends Drawable {
    static final int MODE_IN = 0;
    static final int MODE_OUT = 1;
    static final int MODE_INOUT = 2;

    private static final String TRIANGLE_UP =
            "M2.261,11.664C2.511,11.326 2.637,11.157 2.79,11.096C2.925,11.043 3.075,11.043 3.21,11.096C3.363,11.157 3.488,11.326 3.739,11.664L4.208,12.298C4.44,12.613 4.557,12.77 4.553,12.902C4.55,13.016 4.496,13.123 4.406,13.194C4.302,13.275 4.107,13.275 3.715,13.275H2.285C1.893,13.275 1.698,13.275 1.594,13.194C1.504,13.123 1.449,13.016 1.447,12.902C1.443,12.77 1.56,12.613 1.792,12.298L2.261,11.664Z";
    private static final String TRIANGLE_DOWN =
            "M2.261,15.62C2.511,15.959 2.637,16.128 2.79,16.188C2.925,16.241 3.075,16.241 3.21,16.188C3.363,16.128 3.488,15.959 3.739,15.62L4.208,14.986C4.44,14.672 4.557,14.514 4.553,14.383C4.55,14.268 4.496,14.161 4.406,14.09C4.302,14.01 4.107,14.01 3.715,14.01H2.285C1.893,14.01 1.698,14.01 1.594,14.09C1.504,14.161 1.449,14.268 1.447,14.383C1.443,14.514 1.56,14.672 1.792,14.986L2.261,15.62Z";

    private static final Path UP_PATH = SvgPath.parse(TRIANGLE_UP);
    private static final Path DOWN_PATH = SvgPath.parse(TRIANGLE_DOWN);

    private final int mode;
    private final int intrinsicWidth;
    private final int intrinsicHeight;
    private final int defaultColor;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ColorStateList tintList;
    private ColorFilter colorFilter;
    private int alpha = 255;

    Os4WifiActivityDrawable(Context context, int mode, int defaultColor) {
        this.mode = mode;
        this.defaultColor = defaultColor;
        float d = context.getResources().getDisplayMetrics().density;
        this.intrinsicWidth = Math.round(6f * d);
        this.intrinsicHeight = Math.round(20f * d);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override public int getIntrinsicWidth() { return intrinsicWidth; }
    @Override public int getIntrinsicHeight() { return intrinsicHeight; }

    boolean matches(int mode, int defaultColor) {
        return this.mode == mode && this.defaultColor == defaultColor;
    }

    @Override public void setTintList(ColorStateList tint) {
        this.tintList = tint;
        invalidateSelf();
    }

    @Override public void setAlpha(int alpha) {
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override public int getAlpha() { return alpha; }

    @Override public void setColorFilter(ColorFilter cf) {
        this.colorFilter = cf;
        invalidateSelf();
    }

    @Override public ColorFilter getColorFilter() { return colorFilter; }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    @Override public boolean isStateful() {
        return tintList != null && tintList.isStateful();
    }

    @Override protected boolean onStateChange(int[] state) {
        if (tintList != null && tintList.isStateful()) {
            invalidateSelf();
            return true;
        }
        return false;
    }

    private int currentColor() {
        int c = defaultColor;
        if (tintList != null) {
            int[] st = getState();
            c = tintList.getColorForState(st, tintList.getDefaultColor());
        }
        return c;
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        int w = b.width();
        int h = b.height();
        if (w <= 0 || h <= 0) return;
        int color = withAlpha(currentColor(), alpha);
        paint.setColorFilter(colorFilter);
        float scale = Math.min(w / 6f, h / 20f);
        float ox = (w - 6f * scale) / 2f;
        float oy = (h - 20f * scale) / 2f;
        canvas.save();
        canvas.translate(b.left + ox, b.top + oy);
        canvas.scale(scale, scale);
        boolean upActive = mode == MODE_OUT || mode == MODE_INOUT;
        boolean downActive = mode == MODE_IN || mode == MODE_INOUT;
        paint.setColor(withAlpha(color, upActive ? 0xFF : 0x66));
        canvas.drawPath(UP_PATH, paint);
        paint.setColor(withAlpha(color, downActive ? 0xFF : 0x66));
        canvas.drawPath(DOWN_PATH, paint);
        canvas.restore();
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Color.alpha(color) * alpha / 255) << 24);
    }
}