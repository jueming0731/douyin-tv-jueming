package org.tv.douyin.patch;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

/**
 * Rounded rectangle with Apple-style continuous corners ("squircle", iOS {@code cornerCurve =
 * .continuous}): the curvature grows gradually from the straight edge instead of jumping to 1/r
 * where a circular arc starts, so the corner has no visible kink. Geometry is the Figma "corner
 * smoothing" construction at 60%, which matches iOS: each corner starts (1 + 0.6)·r from the
 * vertex, enters through a cubic Bézier, keeps a shorter circular arc (90°·(1 − 0.6)) in the
 * middle and leaves through a mirrored Bézier. When the side is too short for that (pills), the
 * smoothing shrinks to fit, so a capsule stays a capsule, as on iOS.
 *
 * <p>Drop-in for the GradientDrawable roles used here: fill colour, optional diagonal gradient
 * (top-left → bottom-right), optional inside stroke (like GradientDrawable, the stroke lies within
 * the bounds). Its outline is the same shape on Android 13+ (where outlines can clip any path) and
 * the plain rounded rectangle before that, so elevation shadows and {@code clipToOutline} keep working.
 */
public final class SmoothRect extends Drawable {
    /** iOS-like corner smoothing (0 = circular corners, 1 = maximum). */
    public static final float SMOOTHING = 0.6f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), strokePath = new Path();
    private final RectF box = new RectF();
    private float radius;
    private int color, strokeWidth, strokeColor, alpha = 255;
    private int[] gradient;

    public SmoothRect(int color, float radius) {
        this.color = color; this.radius = Math.max(0f, radius);
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        applyPaints();
    }

    public void setColor(int value) { color = value; applyPaints(); invalidateSelf(); }
    public int getColor() { return color; }
    /** Inside stroke (width in px, 0 removes it). */
    public void setStroke(int width, int value) { strokeWidth = Math.max(0, width); strokeColor = value; rebuild(); applyPaints(); invalidateSelf(); }
    public void setCornerRadius(float value) { radius = Math.max(0f, value); rebuild(); invalidateSelf(); }
    public float getCornerRadius() { return radius; }
    /** Diagonal gradient (top-left → bottom-right) drawn instead of the flat fill colour. */
    public void setGradient(int[] colors) { gradient = colors == null ? null : colors.clone(); rebuild(); invalidateSelf(); }

    @Override protected void onBoundsChange(Rect bounds) { rebuild(); }

    private void rebuild() {
        Rect b = getBounds();
        path.reset(); strokePath.reset();
        if (b.width() <= 0 || b.height() <= 0) return;
        addPath(path, b.left, b.top, b.right, b.bottom, radius);
        if (strokeWidth > 0) {
            float half = strokeWidth / 2f;
            addPath(strokePath, b.left + half, b.top + half, b.right - half, b.bottom - half, Math.max(0f, radius - half));
        }
        if (gradient != null && gradient.length >= 2)
            fill.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, gradient, null, Shader.TileMode.CLAMP));
        else fill.setShader(null);
        applyPaints();
    }

    private void applyPaints() {
        fill.setColor(gradient != null ? 0xff000000 : color);
        fill.setAlpha(gradient != null ? alpha : modulate(color));
        stroke.setColor(strokeColor);
        stroke.setAlpha(modulate(strokeColor));
        stroke.setStrokeWidth(strokeWidth);
    }

    private int modulate(int argb) { return ((argb >>> 24) * alpha) / 255; }

    @Override public void draw(Canvas canvas) {
        if (path.isEmpty()) return;
        if (gradient != null || (color >>> 24) != 0) canvas.drawPath(path, fill);
        if (strokeWidth > 0 && (strokeColor >>> 24) != 0) canvas.drawPath(strokePath, stroke);
    }

    @Override public void getOutline(Outline outline) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) { outline.setEmpty(); return; }
        outline(outline, b.width(), b.height(), radius, path, b.left, b.top);
        outline.setAlpha(gradient != null ? alpha / 255f : modulate(color) / 255f);
    }

    @Override public void setAlpha(int value) { alpha = Math.max(0, Math.min(255, value)); applyPaints(); invalidateSelf(); }
    @Override public int getAlpha() { return alpha; }
    @Override public void setColorFilter(ColorFilter filter) { fill.setColorFilter(filter); stroke.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    // ------------------------------------------------------------------ geometry

    /** Appends a continuous-corner rounded rectangle (clockwise) to {@code out}. */
    public static void addPath(Path out, float left, float top, float right, float bottom, float radius) {
        float w = right - left, h = bottom - top;
        if (w <= 0 || h <= 0) return;
        float budget = Math.min(w, h) / 2f, r = Math.min(Math.max(0f, radius), budget);
        if (r <= 0f) { out.addRect(left, top, right, bottom, Path.Direction.CW); return; }
        Corner k = corner(r, budget);
        RectF oval = new RectF();
        // top edge → top-right corner
        out.moveTo(right - k.p, top);
        out.rCubicTo(k.a, 0, k.a + k.b, 0, k.a + k.b + k.c, k.d);
        oval.set(right - 2 * r, top, right, top + 2 * r);
        out.arcTo(oval, -45f - k.arc / 2f, k.arc, false);
        out.rCubicTo(k.d, k.c, k.d, k.b + k.c, k.d, k.a + k.b + k.c);
        // right edge → bottom-right
        out.lineTo(right, bottom - k.p);
        out.rCubicTo(0, k.a, 0, k.a + k.b, -k.d, k.a + k.b + k.c);
        oval.set(right - 2 * r, bottom - 2 * r, right, bottom);
        out.arcTo(oval, 45f - k.arc / 2f, k.arc, false);
        out.rCubicTo(-k.c, k.d, -(k.b + k.c), k.d, -(k.a + k.b + k.c), k.d);
        // bottom edge → bottom-left
        out.lineTo(left + k.p, bottom);
        out.rCubicTo(-k.a, 0, -(k.a + k.b), 0, -(k.a + k.b + k.c), -k.d);
        oval.set(left, bottom - 2 * r, left + 2 * r, bottom);
        out.arcTo(oval, 135f - k.arc / 2f, k.arc, false);
        out.rCubicTo(-k.d, -k.c, -k.d, -(k.b + k.c), -k.d, -(k.a + k.b + k.c));
        // left edge → top-left
        out.lineTo(left, top + k.p);
        out.rCubicTo(0, -k.a, 0, -(k.a + k.b), k.d, -(k.a + k.b + k.c));
        oval.set(left, top, left + 2 * r, top + 2 * r);
        out.arcTo(oval, 225f - k.arc / 2f, k.arc, false);
        out.rCubicTo(k.c, -k.d, k.b + k.c, -k.d, k.a + k.b + k.c, -k.d);
        out.close();
    }

    /** Bézier/arc parameters of one corner (Figma corner smoothing, budget = half the short side). */
    private static final class Corner { float a, b, c, d, p, arc; }

    private static Corner corner(float r, float budget) {
        float smoothing = Math.min(SMOOTHING, Math.max(0f, budget / r - 1f));
        float p = Math.min((1f + smoothing) * r, budget);
        float arc = 90f * (1f - smoothing);
        float arcSection = (float) (Math.sin(Math.toRadians(arc / 2f)) * r * Math.sqrt(2));
        float alpha = (90f - arc) / 2f;
        float p3ToP4 = (float) (r * Math.tan(Math.toRadians(alpha / 2f)));
        float beta = 45f * smoothing;
        Corner k = new Corner();
        k.c = (float) (p3ToP4 * Math.cos(Math.toRadians(beta)));
        k.d = (float) (k.c * Math.tan(Math.toRadians(beta)));
        k.b = (p - arcSection - k.c - k.d) / 3f;
        k.a = 2f * k.b;
        k.p = p; k.arc = arc;
        return k;
    }

    /** Outline of a w×h continuous-corner shape at (dx, dy): exact on Android 13+, rounded rect before. */
    private static void outline(Outline outline, int w, int h, float radius, Path cached, int dx, int dy) {
        float r = Math.min(radius, Math.min(w, h) / 2f);
        if (Build.VERSION.SDK_INT >= 33 && r > 0f) {
            Path p = cached != null && !cached.isEmpty() ? cached : new Path();
            if (p.isEmpty()) addPath(p, dx, dy, dx + w, dy + h, r);
            outline.setPath(p);
        } else outline.setRoundRect(dx, dy, dx + w, dy + h, r);
    }

    /** Clips {@code view} (and its shadow) to a continuous-corner shape of {@code radius} px. */
    public static void clip(View view, final float radius) {
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) {
                if (v.getWidth() <= 0 || v.getHeight() <= 0) { outline.setEmpty(); return; }
                outline(outline, v.getWidth(), v.getHeight(), radius, null, 0, 0);
            }
        });
        view.setClipToOutline(true);
    }
}
