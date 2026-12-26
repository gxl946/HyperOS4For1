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
 * HyperOS 4.0.100 stacked dual-SIM signal icon (20 x 20 viewport):
 * the top row is the 4-bar signal tower for SIM 1, the bottom row is a row of four
 * rounded dots for SIM 2 (lit dots = SIM 2 signal level).
 */
final class Os4StackedSignalDrawable extends Drawable {
    private static final float[][] COLUMNS = {
            {2.16f, 4.64f},
            {6.412f, 8.893f},
            {10.665f, 13.145f},
            {14.917f, 17.398f}
    };
    // Top row: 4 bars sharing the same baseline, heights rise left to right.
    private static final float TOP_BOTTOM = 12.05f;
    private static final float[] TOP_TOPS = {9.65f, 8.25f, 6.09f, 3.89f};
    private static final float BAR_RADIUS = 0.85f;
    // Bottom row: 4 rounded dots aligned under the bars.
    private static final float DOT_TOP = 13.80f;
    private static final float DOT_BOTTOM = 16.16f;
    private static final float DOT_RADIUS = 0.62f;
    private static final String SIGNAL_X = "M5.163,6.474L6.645,7.956C6.777,8.087 6.843,8.153 6.911,8.193C7.097,8.3 7.325,8.3 7.511,8.193C7.579,8.153 7.645,8.087 7.777,7.956C7.908,7.824 7.974,7.759 8.014,7.69C8.121,7.505 8.121,7.276 8.014,7.09C7.974,7.022 7.908,6.956 7.777,6.825L6.295,5.342L7.777,3.86C7.908,3.728 7.974,3.662 8.014,3.594C8.121,3.408 8.121,3.18 8.014,2.994C7.974,2.926 7.908,2.86 7.777,2.728C7.645,2.597 7.579,2.531 7.511,2.491C7.325,2.384 7.097,2.384 6.911,2.492C6.843,2.531 6.777,2.597 6.645,2.728L5.163,4.211L3.681,2.728C3.55,2.597 3.484,2.531 3.416,2.492C3.23,2.384 3.001,2.384 2.816,2.491C2.747,2.531 2.681,2.597 2.55,2.728C2.418,2.86 2.353,2.926 2.313,2.994C2.206,3.18 2.206,3.408 2.313,3.594C2.353,3.662 2.418,3.728 2.55,3.86L4.032,5.342L2.55,6.825C2.418,6.956 2.353,7.022 2.313,7.09C2.206,7.276 2.206,7.505 2.313,7.69C2.353,7.759 2.418,7.824 2.55,7.956C2.681,8.087 2.747,8.153 2.816,8.193C3.001,8.3 3.23,8.3 3.416,8.193C3.484,8.153 3.55,8.087 3.681,7.956L5.163,6.474Z";
    private static final Path SIGNAL_X_PATH = SvgPath.parse(SIGNAL_X);

    private final int topLevel;
    private final boolean topNoService;
    private final int bottomLevel;
    private final boolean bottomNoService;
    private final int intrinsicSize;
    private final int defaultColor;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ColorStateList tintList;
    private ColorFilter colorFilter;
    private int alpha = 255;

    Os4StackedSignalDrawable(Context context, int topLevel, boolean topNoService,
                             int bottomLevel, boolean bottomNoService, int defaultColor) {
        this.topLevel = Math.max(0, Math.min(4, topLevel));
        this.topNoService = topNoService;
        this.bottomLevel = Math.max(0, Math.min(4, bottomLevel));
        this.bottomNoService = bottomNoService;
        this.defaultColor = defaultColor;
        this.intrinsicSize = Math.round(20f * context.getResources().getDisplayMetrics().density);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override public int getIntrinsicWidth() { return intrinsicSize; }
    @Override public int getIntrinsicHeight() { return intrinsicSize; }

    boolean matches(int topLevel, boolean topNoService, int bottomLevel, boolean bottomNoService, int defaultColor) {
        return this.topLevel == topLevel && this.topNoService == topNoService
                && this.bottomLevel == bottomLevel && this.bottomNoService == bottomNoService
                && this.defaultColor == defaultColor;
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
        float scale = Math.min(w, h) / 20f;
        float ox = (w - 20f * scale) / 2f;
        float oy = (h - 20f * scale) / 2f;
        canvas.save();
        canvas.translate(b.left + ox, b.top + oy);
        canvas.scale(scale, scale);

        // Native no-service icons use the platform's transparent single-tone color:
        // #4C000000 for dark icons on light backgrounds, #5CFFFFFF for light icons on dark.
        int noServiceAlpha = noServiceAlphaFor(color);
        if (topNoService) {
            paint.setColor(withAlpha(color, noServiceAlpha));
            for (int i = 0; i < COLUMNS.length; i++) {
                float[] col = COLUMNS[i];
                canvas.drawRoundRect(col[0], TOP_TOPS[i], col[1], TOP_BOTTOM, BAR_RADIUS, BAR_RADIUS, paint);
            }
            canvas.drawPath(SIGNAL_X_PATH, paint);
        } else {
            for (int i = 0; i < COLUMNS.length; i++) {
                float[] col = COLUMNS[i];
                paint.setColor(withAlpha(color, i < topLevel ? 0xFF : 0x66));
                canvas.drawRoundRect(col[0], TOP_TOPS[i], col[1], TOP_BOTTOM, BAR_RADIUS, BAR_RADIUS, paint);
            }
        }

        if (bottomNoService) {
            // Keep the four dots and put a compact X right under the dot row.
            paint.setColor(withAlpha(color, noServiceAlpha));
            for (int i = 0; i < COLUMNS.length; i++) {
                float[] col = COLUMNS[i];
                canvas.drawRoundRect(col[0], DOT_TOP, col[1], DOT_BOTTOM, DOT_RADIUS, DOT_RADIUS, paint);
            }
            canvas.save();
            canvas.translate(9.78f, 18.05f);
            canvas.scale(0.42f, 0.42f);
            canvas.translate(-5.16f, -5.342f);
            canvas.drawPath(SIGNAL_X_PATH, paint);
            canvas.restore();
        } else {
            for (int i = 0; i < COLUMNS.length; i++) {
                float[] col = COLUMNS[i];
                paint.setColor(withAlpha(color, i < bottomLevel ? 0xFF : 0x66));
                canvas.drawRoundRect(col[0], DOT_TOP, col[1], DOT_BOTTOM, DOT_RADIUS, DOT_RADIUS, paint);
            }
        }

        canvas.restore();
    }

    private static int noServiceAlphaFor(int color) {
        int lum = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000;
        return lum > 140 ? 0x5C : 0x4C;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Color.alpha(color) * alpha / 255) << 24);
    }
}