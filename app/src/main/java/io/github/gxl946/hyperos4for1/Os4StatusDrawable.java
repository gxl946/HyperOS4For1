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
 * HyperOS 4 status-bar signal and Wi-Fi icons, built from the vector paths shipped in
 * HyperOS 4 SystemUI (20 x 20 viewport): 4 thick rounded signal pills, 3 solid Wi-Fi arcs.
 */
final class Os4StatusDrawable extends Drawable {
    static final int TYPE_SIGNAL = 0;
    static final int TYPE_WIFI = 1;

    private static final String WIFI_DOT = "M9.778,15.752C9.63,15.704 9.503,15.572 9.249,15.31L7.905,13.923C7.729,13.742 7.641,13.652 7.61,13.528C7.586,13.432 7.601,13.293 7.644,13.204C7.7,13.089 7.786,13.031 7.958,12.915C8.548,12.516 9.259,12.283 10.025,12.283C10.762,12.283 11.448,12.499 12.025,12.87C12.202,12.984 12.29,13.041 12.349,13.156C12.394,13.246 12.41,13.387 12.386,13.484C12.355,13.61 12.266,13.701 12.088,13.885L10.707,15.31C10.453,15.572 10.325,15.704 10.178,15.752C10.048,15.796 9.908,15.796 9.778,15.752Z";
    private static final String WIFI_MID = "M5.678,11.626C5.865,11.82 5.959,11.917 6.057,11.954C6.152,11.991 6.228,11.997 6.327,11.976C6.43,11.954 6.554,11.861 6.801,11.675C7.7,11.001 8.816,10.602 10.025,10.602C11.214,10.602 12.312,10.988 13.202,11.64C13.449,11.821 13.572,11.912 13.674,11.933C13.773,11.953 13.849,11.947 13.943,11.91C14.04,11.872 14.132,11.777 14.318,11.586L14.894,10.991C15.078,10.802 15.169,10.707 15.202,10.59C15.228,10.493 15.221,10.372 15.182,10.279C15.135,10.167 15.042,10.092 14.854,9.942C13.531,8.883 11.852,8.249 10.025,8.249C8.171,8.249 6.47,8.901 5.138,9.989C4.954,10.14 4.861,10.215 4.816,10.327C4.778,10.419 4.771,10.54 4.798,10.636C4.83,10.752 4.921,10.846 5.103,11.033L5.678,11.626Z";
    private static final String WIFI_TOP = "M16.025,8.728C16.248,8.912 16.359,9.004 16.464,9.031C16.562,9.055 16.649,9.05 16.744,9.015C16.846,8.978 16.939,8.882 17.125,8.69L17.702,8.094C17.886,7.904 17.978,7.809 18.011,7.695C18.039,7.598 18.034,7.483 17.997,7.39C17.954,7.279 17.859,7.198 17.67,7.036C15.613,5.277 12.943,4.215 10.025,4.215C7.081,4.215 4.389,5.296 2.326,7.083C2.139,7.245 2.045,7.327 2.002,7.437C1.966,7.53 1.961,7.645 1.989,7.741C2.022,7.855 2.114,7.95 2.297,8.139L2.873,8.734C3.061,8.927 3.154,9.023 3.257,9.061C3.352,9.096 3.439,9.1 3.537,9.075C3.643,9.048 3.754,8.955 3.977,8.768C5.613,7.395 7.722,6.568 10.025,6.568C12.306,6.568 14.396,7.379 16.025,8.728Z";

    private static final float[][] SIGNAL_BARS = {
            {2.16f, 12.032f, 4.64f, 16.026f},
            {6.412f, 9.764f, 8.893f, 16.026f},
            {10.665f, 6.665f, 13.145f, 16.026f},
            {14.917f, 3.974f, 17.398f, 16.026f}
    };
    private static final String SIGNAL_X = "M5.163,6.474L6.645,7.956C6.777,8.087 6.843,8.153 6.911,8.193C7.097,8.3 7.325,8.3 7.511,8.193C7.579,8.153 7.645,8.087 7.777,7.956C7.908,7.824 7.974,7.759 8.014,7.69C8.121,7.505 8.121,7.276 8.014,7.09C7.974,7.022 7.908,6.956 7.777,6.825L6.295,5.342L7.777,3.86C7.908,3.728 7.974,3.662 8.014,3.594C8.121,3.408 8.121,3.18 8.014,2.994C7.974,2.926 7.908,2.86 7.777,2.728C7.645,2.597 7.579,2.531 7.511,2.491C7.325,2.384 7.097,2.384 6.911,2.492C6.843,2.531 6.777,2.597 6.645,2.728L5.163,4.211L3.681,2.728C3.55,2.597 3.484,2.531 3.416,2.492C3.23,2.384 3.001,2.384 2.816,2.491C2.747,2.531 2.681,2.597 2.55,2.728C2.418,2.86 2.353,2.926 2.313,2.994C2.206,3.18 2.206,3.408 2.313,3.594C2.353,3.662 2.418,3.728 2.55,3.86L4.032,5.342L2.55,6.825C2.418,6.956 2.353,7.022 2.313,7.09C2.206,7.276 2.206,7.505 2.313,7.69C2.353,7.759 2.418,7.824 2.55,7.956C2.681,8.087 2.747,8.153 2.816,8.193C3.001,8.3 3.23,8.3 3.416,8.193C3.484,8.153 3.55,8.087 3.681,7.956L5.163,6.474Z";
    private static final Path WIFI_DOT_PATH = SvgPath.parse(WIFI_DOT);
    private static final Path WIFI_MID_PATH = SvgPath.parse(WIFI_MID);
    private static final Path WIFI_TOP_PATH = SvgPath.parse(WIFI_TOP);
    private static final Path SIGNAL_X_PATH = SvgPath.parse(SIGNAL_X);

    private final int type;
    private final int level;
    private final int intrinsicSize;
    private final int defaultColor;
    private final boolean noService;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ColorStateList tintList;
    private ColorFilter colorFilter;
    private int alpha = 255;

    Os4StatusDrawable(Context context, int type, int level, int defaultColor) {
        this(context, type, level, defaultColor, false);
    }

    Os4StatusDrawable(Context context, int type, int level, int defaultColor, boolean noService) {
        this.type = type;
        this.level = level;
        this.defaultColor = defaultColor;
        this.noService = noService;
        float d = context.getResources().getDisplayMetrics().density;
        this.intrinsicSize = Math.round(20f * d);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override public int getIntrinsicWidth() { return intrinsicSize; }
    @Override public int getIntrinsicHeight() { return intrinsicSize; }

    boolean matches(int type, int level, int defaultColor) {
        return matches(type, level, defaultColor, false);
    }

    boolean matches(int type, int level, int defaultColor, boolean noService) {
        return this.type == type && this.level == level && this.defaultColor == defaultColor && this.noService == noService;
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
        if (type == TYPE_SIGNAL) {
            if (noService) {
                int ns = withAlpha(color, noServiceAlphaFor(color));
                paint.setColor(ns);
                for (int i = 0; i < SIGNAL_BARS.length; i++) {
                    float[] r = SIGNAL_BARS[i];
                    float rad = (r[2] - r[0]) / 2f;
                    canvas.drawRoundRect(r[0], r[1], r[2], r[3], rad, rad, paint);
                }
                canvas.drawPath(SIGNAL_X_PATH, paint);
            } else {
                for (int i = 0; i < SIGNAL_BARS.length; i++) {
                    float[] r = SIGNAL_BARS[i];
                    paint.setColor(withAlpha(color, i < level ? 0xFF : 0x66));
                    float rad = (r[2] - r[0]) / 2f;
                    canvas.drawRoundRect(r[0], r[1], r[2], r[3], rad, rad, paint);
                }
            }
        } else {
            Path[] paths = {WIFI_DOT_PATH, WIFI_MID_PATH, WIFI_TOP_PATH};
            for (int i = 0; i < paths.length; i++) {
                paint.setColor(withAlpha(color, i < level ? 0xFF : 0x66));
                canvas.drawPath(paths[i], paint);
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