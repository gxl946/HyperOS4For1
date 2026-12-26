package io.github.gxl946.hyperos4for1;

import android.content.res.Resources;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * HyperOS 4 desktop icon look for HyperOS 1 launcher icons:
 * - real HyperOS 4 superellipse outline (sampled from MiuiHome's icon_mask.png)
 * - raised 2.5D bevel: top light, bottom shade, soft contact shadow underneath
 * No glass fills, no glossy reflection bands.
 */
final class Os4IconDrawable extends Drawable {
    private static final short[] ICON_POINTS = {
            997, 498, 997, 524, 997, 551, 998, 577, 997, 604, 997, 632, 998, 660, 998, 690, 994, 719, 994, 751,
            990, 782, 983, 813, 971, 842, 958, 871, 941, 897, 920, 920, 897, 941, 871, 958, 842, 971, 813, 983,
            782, 990, 751, 994, 719, 994, 690, 998, 660, 998, 632, 997, 604, 997, 577, 998, 551, 997, 524, 997,
            498, 997, 472, 997, 446, 997, 419, 998, 392, 997, 364, 997, 336, 998, 306, 998, 277, 994, 245, 994,
            214, 990, 183, 983, 154, 971, 125, 958, 99, 941, 77, 920, 55, 897, 38, 871, 25, 842, 13, 813,
            6, 782, 2, 751, 2, 719, 0, 690, 0, 660, 0, 632, 0, 604, 0, 577, 0, 551, 0, 524,
            0, 498, 0, 472, 0, 446, 0, 419, 0, 392, 0, 364, 0, 336, 0, 306, 2, 277, 2, 245,
            6, 214, 13, 183, 25, 154, 38, 125, 55, 99, 77, 77, 99, 55, 125, 38, 154, 25, 183, 13,
            214, 6, 245, 2, 277, 2, 306, 0, 336, 0, 364, 0, 392, 0, 419, 0, 446, 0, 472, 0,
            498, 0, 524, 0, 551, 0, 577, 0, 604, 0, 632, 0, 660, 0, 690, 0, 719, 2, 751, 2,
            782, 6, 813, 13, 842, 25, 871, 38, 897, 55, 920, 77, 941, 99, 958, 125, 971, 154, 983, 183,
            990, 214, 994, 245, 994, 277, 998, 306, 998, 336, 997, 364, 997, 392, 998, 419, 997, 446, 997, 472
    };

    private final Drawable original;
    private final float density;
    private final boolean os4Art;
    private final boolean small;
    private int alpha = 255;
    private ColorFilter colorFilter;

    Os4IconDrawable(Drawable original, float density) {
        this(original, density, false, false);
    }

    Os4IconDrawable(Drawable original, float density, boolean os4Art, boolean small) {
        this.original = original;
        this.density = density > 0f ? density : 3f;
        this.os4Art = os4Art;
        this.small = small;
    }

    Drawable getOriginal() { return original; }

    @Override public int getIntrinsicWidth() { return original.getIntrinsicWidth(); }
    @Override public int getIntrinsicHeight() { return original.getIntrinsicHeight(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    /**
     * Launcher folder previews only keep a drawable when its ConstantState is non-null
     * (FolderIconPreviewContainer1X1.PreviewIconView#refreshIconDrawable calls
     * constantState.newDrawable()). Returning null made OS 4 icons vanish from folder
     * previews, so expose a state that can recreate the wrapper.
     */
    @Override public ConstantState getConstantState() {
        final ConstantState base = original.getConstantState();
        if (base == null) return null;
        return new ConstantState() {
            @Override public Drawable newDrawable() {
                return new Os4IconDrawable(base.newDrawable(), density, os4Art, small);
            }
            @Override public Drawable newDrawable(Resources res) {
                return new Os4IconDrawable(base.newDrawable(res), density, os4Art, small);
            }
            @Override public int getChangingConfigurations() {
                return base.getChangingConfigurations();
            }
        };
    }

    @Override public void setAlpha(int alpha) {
        this.alpha = alpha;
        original.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public int getAlpha() { return alpha; }

    @Override public void setColorFilter(ColorFilter cf) {
        this.colorFilter = cf;
        original.setColorFilter(cf);
        invalidateSelf();
    }

    @Override public ColorFilter getColorFilter() { return colorFilter; }

    @Override public Drawable mutate() {
        original.mutate();
        return this;
    }

    private static int mulAlpha(int color, int mul) {
        return (color & 0x00FFFFFF) | (((Color.alpha(color) * mul / 255) & 0xFF) << 24);
    }

    private static Path buildPath(RectF r) {
        Path p = new Path();
        int n = ICON_POINTS.length / 2;
        for (int i = 0; i < n; i++) {
            float x = r.left + ICON_POINTS[i * 2] * r.width() / 1000f;
            float y = r.top + ICON_POINTS[i * 2 + 1] * r.height() / 1000f;
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.close();
        return p;
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        int w = b.width();
        int h = b.height();
        if (w <= 2 || h <= 2) return;
        float d = density;
        float sc = small ? 0.35f : 1f;
        float inset = (small ? 0.1f : 0.4f) * d;
        RectF shape = new RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
        if (shape.width() <= 2f || shape.height() <= 2f) {
            original.setBounds(b);
            original.draw(canvas);
            return;
        }
        Path path = buildPath(shape);
        original.setBounds(b);

        // Soft drop shadow under the icon (HyperOS 4 raised 2.5D look).
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setStyle(Paint.Style.FILL);
        sp.setColor(mulAlpha(0x30000000, alpha));
        sp.setMaskFilter(new BlurMaskFilter(1.8f * d * sc, BlurMaskFilter.Blur.NORMAL));
        canvas.save();
        canvas.translate(0f, 0.7f * d * sc);
        canvas.drawPath(path, sp);
        canvas.restore();
        sp.setMaskFilter(new BlurMaskFilter(0.7f * d * sc, BlurMaskFilter.Blur.NORMAL));
        sp.setColor(mulAlpha(0x26000000, alpha));
        canvas.save();
        canvas.translate(0f, 0.35f * d * sc);
        canvas.drawPath(path, sp);
        canvas.restore();

        canvas.save();
        canvas.clipPath(path);
        original.draw(canvas);

        // HyperOS 4 icon pack artwork already contains its own light/shade; third-party
        // icons only get a very subtle top light and bottom shade — no outline stroke.
        if (!os4Art) {
            Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
            gp.setShader(new LinearGradient(0f, shape.top, 0f, shape.bottom,
                    new int[]{
                            mulAlpha(0x12FFFFFF, alpha),
                            mulAlpha(0x00000000, alpha),
                            mulAlpha(0x00000000, alpha),
                            mulAlpha(0x14000000, alpha)
                    },
                    new float[]{0f, 0.48f, 0.62f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(shape, gp);
        }
        canvas.restore();
    }
}