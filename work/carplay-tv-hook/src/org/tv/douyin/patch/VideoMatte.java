package org.tv.douyin.patch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Region;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

/**
 * Frame around the shrunk video while a right panel is open: the page background with a rounded
 * hole that follows the native content view's current scale/translation every frame, plus a
 * hairline edge. Covers the native window background around the video and gives the video the
 * same rounded, floating look as the sheets. Display only; never focusable, never touches the
 * native view or its surface.
 */
final class VideoMatte extends View {
    private static final int RADIUS = 24;
    private final Path hole = new Path();
    private final RectF rect = new RectF();
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] at = new int[2], self = new int[2];
    private Drawable fill;
    private View target;
    private boolean shown;

    VideoMatte(Context c) {
        super(c);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setTag("carplay-tv-overlay");
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1, TvStyle.px(c, 1.5f)));
        edge.setColor(0x1fffffff);
        setVisibility(GONE);
    }

    /** Follow {@code content} (the view the viewport scales) on top of a page wash in {@code tint}. */
    void show(View content, int tint) {
        target = content;
        if (shown) { invalidate(); return; }
        shown = true;
        fill = TvStyle.page(getContext(), tint);
        animate().cancel();
        setVisibility(VISIBLE);
        if (TvStyle.animationsEnabled()) { setAlpha(0f); animate().alpha(1f).setDuration(TvStyle.IN_MS).setInterpolator(TvStyle.EASE).withEndAction(null).start(); }
        else setAlpha(1f);
        invalidate();
    }

    void hide() {
        if (!shown) return;
        shown = false;
        animate().cancel();
        if (!TvStyle.animationsEnabled() || getVisibility() != VISIBLE) { setVisibility(GONE); setAlpha(1f); target = null; return; }
        animate().alpha(0f).setDuration(TvStyle.OUT_MS).setInterpolator(TvStyle.EASE).withEndAction(() -> {
            if (!shown) { setVisibility(GONE); setAlpha(1f); target = null; }
        }).start();
    }

    /** Called on every viewport animation frame. */
    void frame() { if (getVisibility() == VISIBLE) invalidate(); }

    @Override protected void onDraw(Canvas canvas) {
        View t = target;
        if (t == null || fill == null || !(t.getParent() instanceof View) || !t.isAttachedToWindow()) return;
        ((View) t.getParent()).getLocationInWindow(at);
        getLocationInWindow(self);
        float sx = t.getScaleX(), sy = t.getScaleY();
        float left = at[0] - self[0] + t.getLeft() + t.getTranslationX() + t.getPivotX() * (1 - sx);
        float top = at[1] - self[1] + t.getTop() + t.getTranslationY() + t.getPivotY() * (1 - sy);
        rect.set(left, top, left + t.getWidth() * sx, top + t.getHeight() * sy);
        float r = TvStyle.px(getContext(), RADIUS);
        hole.reset();
        SmoothRect.addPath(hole, rect.left, rect.top, rect.right, rect.bottom, r);
        int save = canvas.save();
        if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(hole);
        else canvas.clipPath(hole, Region.Op.DIFFERENCE);
        fill.setBounds(0, 0, getWidth(), getHeight());
        fill.draw(canvas);
        canvas.restoreToCount(save);
        canvas.drawPath(hole, edge);
    }
}
