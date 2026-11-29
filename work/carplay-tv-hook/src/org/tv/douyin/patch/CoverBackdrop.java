package org.tv.douyin.patch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Full-page background for grid/search pages: the focused card's cover, blurred and dimmed, behind
 * the content (docs/tv-redesign-v5.html "全屏页面"). The cover is never fetched again: once focus
 * has rested {@link #SETTLE_MS} on a card, the cover the card already shows is drawn into a 64×36
 * bitmap (centre crop to the screen shape), box-blurred, and stretched with bilinear filtering;
 * the new image cross-fades over the old one. No image yet (still loading) → retries a few times,
 * then keeps the previous background. Covers that cannot be drawn in software (e.g. hardware
 * bitmaps) disable the effect for the process and the plain page wash stays. Main thread only.
 */
final class CoverBackdrop extends FrameLayout {
    private static final int SW = 64, SH = 36, RADIUS = 3, PASSES = 3;
    private static final long SETTLE_MS = 260, RETRY_MS = 420, FADE_MS = 420;
    private static final int RETRIES = 6;
    private static boolean unsupported;

    private final ImageView[] slots = new ImageView[2];
    private final View scrim;
    private int front = -1;
    private View pending;
    private String pendingKey = "", shownKey = "";
    private int tries;
    private final Runnable capture = this::capture;

    CoverBackdrop(Context c) {
        super(c);
        setTag("carplay-tv-overlay");
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(false);
        setBackground(TvStyle.page(c, TvStyle.DEFAULT_TINT));
        for (int i = 0; i < 2; i++) {
            ImageView v = new ImageView(c);
            v.setScaleType(ImageView.ScaleType.FIT_XY);
            v.setVisibility(GONE);
            v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(v, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            slots[i] = v;
        }
        // Dim so 24px titles and the header stay readable on any cover; heavier at the top (header)
        // and the bottom (card titles), lighter in the middle where the colour reads.
        scrim = new View(c);
        scrim.setBackground(new LayerDrawable(new Drawable[]{
                new ColorDrawable(0x99000000),
                new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x66000000, 0x00000000, 0x00000000, 0x80000000}),
                new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0x4d000000, 0x00000000})}));
        addView(scrim, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Base wash under the cover (and the whole background while there is none). */
    void setTint(int tint) { setBackground(TvStyle.page(getContext(), tint)); }

    /** Focus rests on {@code card} (an ImageView, or a view containing the cover ImageView). */
    void follow(View card, String key) {
        if (unsupported || card == null) return;
        String k = key == null ? "" : key;
        if (k.isEmpty()) return;                                   // no cover: keep what is shown
        if (k.equals(shownKey)) { removeCallbacks(capture); pending = null; return; }
        if (k.equals(pendingKey) && pending == card) return;      // already waiting for this one
        pending = card; pendingKey = k; tries = 0;
        removeCallbacks(capture);
        postDelayed(capture, SETTLE_MS);
    }

    /** No cover to show (empty / error state): fade back to the plain wash. */
    void clear() {
        removeCallbacks(capture);
        pending = null; pendingKey = ""; shownKey = "";
        if (front < 0) return;
        final ImageView old = slots[front];
        front = -1;
        fadeOut(old);
    }

    /** Stop pending work (layer closed); the current image stays for the next open. */
    void pause() { removeCallbacks(capture); pending = null; }

    @Override protected void onDetachedFromWindow() { removeCallbacks(capture); super.onDetachedFromWindow(); }

    private void capture() {
        View card = pending;
        if (card == null || unsupported) return;
        Bitmap small = null;
        try {
            ImageView image = imageOf(card);
            small = image == null ? null : draw(image);
        } catch (Throwable softwareOnly) {
            unsupported = true; pending = null; return;
        }
        if (small == null) {
            if (++tries <= RETRIES && card.isAttachedToWindow()) postDelayed(capture, RETRY_MS);
            else pending = null;
            return;
        }
        pending = null;
        blur(small);
        show(small, pendingKey);
    }

    private void show(Bitmap bitmap, String key) {
        shownKey = key;
        int next = front < 0 ? 0 : 1 - front;
        final ImageView in = slots[next];
        BitmapDrawable d = new BitmapDrawable(getResources(), bitmap);
        d.setFilterBitmap(true);
        d.setDither(true);
        in.animate().cancel();
        in.setImageDrawable(d);
        in.setVisibility(VISIBLE);
        in.bringToFront();   // incoming above outgoing,
        scrim.bringToFront(); // dim above both
        final ImageView out = front < 0 ? null : slots[front];
        front = next;
        if (!TvStyle.animationsEnabled()) { in.setAlpha(1f); if (out != null) hideNow(out); return; }
        in.setAlpha(0f);
        in.animate().alpha(1f).setDuration(FADE_MS).setInterpolator(TvStyle.EASE).withEndAction(() -> { if (out != null && out != slots[front]) hideNow(out); }).start();
    }

    private void fadeOut(final ImageView v) {
        v.animate().cancel();
        if (!TvStyle.animationsEnabled()) { hideNow(v); return; }
        v.animate().alpha(0f).setDuration(TvStyle.OUT_MS * 2).setInterpolator(TvStyle.EASE).withEndAction(() -> { if (front < 0 || slots[front] != v) hideNow(v); }).start();
    }

    private static void hideNow(ImageView v) { v.animate().cancel(); v.setVisibility(GONE); v.setImageDrawable(null); v.setAlpha(1f); }

    private static ImageView imageOf(View v) {
        if (v instanceof ImageView) return ((ImageView) v).getDrawable() != null ? (ImageView) v : null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { ImageView found = imageOf(g.getChildAt(i)); if (found != null) return found; }
        }
        return null;
    }

    /** The cover as the ImageView currently draws it, centre-cropped to 16:9; null if blank. */
    private static Bitmap draw(ImageView image) { return capture(image, SW, SH, Bitmap.Config.ARGB_8888); }

    /**
     * What {@code image} currently shows, drawn into a new outW×outH bitmap (centre crop when the
     * aspect differs). Null when the view has no size/drawable or shows only a blank or flat
     * placeholder (image not loaded yet). Throws if the drawable cannot be drawn in software
     * (e.g. a hardware bitmap); callers treat that as "unsupported".
     */
    static Bitmap capture(ImageView image, int outW, int outH, Bitmap.Config config) {
        int w = image.getWidth() - image.getPaddingLeft() - image.getPaddingRight();
        int h = image.getHeight() - image.getPaddingTop() - image.getPaddingBottom();
        Drawable d = image.getDrawable();
        if (w <= 0 || h <= 0 || d == null || outW <= 0 || outH <= 0) return null;
        Bitmap out = Bitmap.createBitmap(outW, outH, config);
        Canvas canvas = new Canvas(out);
        float s = Math.max(outW / (float) w, outH / (float) h);
        canvas.translate((outW - w * s) / 2f, (outH - h * s) / 2f);
        canvas.scale(s, s);
        Matrix m = image.getImageMatrix();
        if (m != null && !m.isIdentity()) canvas.concat(m);
        d.draw(canvas);
        return loaded(out) ? out : null;
    }

    /** Mostly opaque and not a flat placeholder (sampled on a 16×9 grid). */
    private static boolean loaded(Bitmap b) {
        int bw = b.getWidth(), bh = b.getHeight(), sx = Math.max(1, bw / 16), sy = Math.max(1, bh / 9);
        int minR = 255, minG = 255, minB = 255, maxR = 0, maxG = 0, maxB = 0, opaque = 0, samples = 0;
        for (int y = sy / 2; y < bh; y += sy) for (int x = sx / 2; x < bw; x += sx) {
            samples++;
            int p = b.getPixel(x, y);
            if (Color.alpha(p) < 200) continue;
            opaque++;
            int r = Color.red(p), g = Color.green(p), bl = Color.blue(p);
            minR = Math.min(minR, r); maxR = Math.max(maxR, r);
            minG = Math.min(minG, g); maxG = Math.max(maxG, g);
            minB = Math.min(minB, bl); maxB = Math.max(maxB, bl);
        }
        return opaque * 4 >= samples * 3 && (maxR - minR) + (maxG - minG) + (maxB - minB) > 24;
    }

    private static void blur(Bitmap b) { blur(b, RADIUS, PASSES); }

    /** Separable box blur, edges clamped, a few passes (≈ gaussian); for tiny mutable bitmaps only. */
    static void blur(Bitmap b, int radius, int passes) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h], tmp = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < passes; pass++) { box(px, tmp, w, h, true, radius); box(tmp, px, w, h, false, radius); }
        for (int i = 0; i < px.length; i++) px[i] |= 0xff000000;
        b.setPixels(px, 0, w, 0, 0, w, h);
    }

    private static void box(int[] src, int[] dst, int w, int h, boolean horizontal, int radius) {
        int n = horizontal ? w : h, lines = horizontal ? h : w, span = 2 * radius + 1;
        for (int line = 0; line < lines; line++) {
            int r = 0, g = 0, bl = 0;
            for (int k = -radius; k <= radius; k++) {
                int p = src[index(clamp(k, n), line, w, horizontal)];
                r += (p >> 16) & 0xff; g += (p >> 8) & 0xff; bl += p & 0xff;
            }
            for (int i = 0; i < n; i++) {
                dst[index(i, line, w, horizontal)] = 0xff000000 | ((r / span) << 16) | ((g / span) << 8) | (bl / span);
                int add = src[index(clamp(i + radius + 1, n), line, w, horizontal)];
                int sub = src[index(clamp(i - radius, n), line, w, horizontal)];
                r += ((add >> 16) & 0xff) - ((sub >> 16) & 0xff);
                g += ((add >> 8) & 0xff) - ((sub >> 8) & 0xff);
                bl += (add & 0xff) - (sub & 0xff);
            }
        }
    }

    private static int clamp(int i, int n) { return i < 0 ? 0 : i >= n ? n - 1 : i; }
    private static int index(int i, int line, int w, boolean horizontal) { return horizontal ? line * w + i : i * w + line; }
}
