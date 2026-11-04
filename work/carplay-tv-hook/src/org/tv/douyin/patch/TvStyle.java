package org.tv.douyin.patch;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * v5 visual tokens (docs/tv-redesign-v5.html). Every size is specified in 1920×1080 pixels and
 * converted with {@link #px}. One accent (Douyin red), translucent floating sheets tinted by the
 * current video colour, white focus, 180ms in / 150ms out, transform-only motion.
 */
public final class TvStyle {
    private TvStyle() {}

    // ---- colours
    public static final int INK = 0xfff5f6f8, MUTED = 0xffa4abb8, FAINT = 0xff6e7685, ICON_IDLE = 0xffb4bac6;
    public static final int BRAND = 0xfffe2c55, FOCUS_FILL = 0xffffffff, FOCUS_INK = 0xff0b0d12;
    public static final int SHEET_BASE = 0x9e161924;      // ~62% dark
    public static final int SHEET_BORDER = 0x1affffff;
    public static final int ROW_IDLE = 0x00000000, ROW_SOFT = 0x12ffffff, ROW_SELECTED = 0x1fffffff;
    public static final int SCRIM = 0x38000000, SCRIM_STRONG = 0x99000000;
    public static final int PAGE_BG = 0xff0b0d13;
    /** Default tint when no frame colour is known (blue-grey). */
    public static final int DEFAULT_TINT = 0xff3a4150;

    // ---- geometry (1080p pixels)
    public static final int SAFE_X = 96, SAFE_Y = 54, FLOAT_GAP = 40, SHEET_RADIUS = 32;
    public static final int RIGHT_PANEL_W = 600, LEFT_LIST_W = 500, ROW_H = 68, ROW_RADIUS = 14, CARD_RADIUS = 20;
    public static final int TEXT_BODY = 24, TEXT_ROW = 28, TEXT_TITLE = 32, TEXT_HEAD = 40;
    public static final long IN_MS = 180, OUT_MS = 150;

    public static final Interpolator EASE = new DecelerateInterpolator();

    /** False when the system animator scale is 0 (developer option / accessibility); motion then snaps. */
    public static boolean animationsEnabled() {
        return android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled();
    }

    public static int px(Context c, float value) {
        return Math.max(1, Math.round(value * c.getResources().getDisplayMetrics().widthPixels / 1920f));
    }

    public static TextView text(Context c, CharSequence value, int size, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(value);
        v.setTextColor(color);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(c, size));
        v.setIncludeFontPadding(false);
        if (bold) {
            // Fake bold smears small CJK glyphs on a TV: only headings (>= 30px) get it; smaller
            // emphasis uses the system medium face (Latin/digits) and relies on colour for hierarchy.
            if (size >= 30) v.getPaint().setFakeBoldText(true);
            else v.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        }
        v.setSingleLine(false);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        return v;
    }

    /** Material icon (bundled outlined font). Unknown names render empty, never a tofu box. */
    public static TextView icon(Context c, String name, int size, int color) {
        TextView v = TvTheme.icon(c, name, size);
        v.setTextColor(color);
        v.setTag("icon");
        return v;
    }

    /** Floating sheet: neutral dark glass, a faint wash of the video colour from the top-left,
     * and a hairline edge. Calm and neutral so content, not chrome, carries the colour. */
    public static Drawable sheet(Context c, int tint, int radius) {
        int r = Color.red(tint), g = Color.green(tint), b = Color.blue(tint);
        float rad = px(c, radius);
        GradientDrawable base = new GradientDrawable();
        base.setColor(Color.argb(222, 16, 18, 23));
        base.setCornerRadius(rad);
        GradientDrawable wash = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.argb(70, r, g, b), Color.argb(18, r, g, b), Color.argb(0, r, g, b)});
        wash.setCornerRadius(rad);
        GradientDrawable edge = new GradientDrawable();
        edge.setColor(0x00000000);
        edge.setCornerRadius(rad);
        edge.setStroke(Math.max(1, px(c, 1.5f)), 0x17ffffff);
        return new LayerDrawable(new Drawable[]{base, wash, edge});
    }

    private static int mix(int value, int toward, float amount) { return Math.round(value + (toward - value) * amount); }

    public static GradientDrawable round(Context c, int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(px(c, radius));
        return d;
    }

    public static GradientDrawable pill(Context c, int color) { return round(c, color, 999); }

    /** Full-page background: opaque neutral near-black with a faint video-colour corner. */
    public static Drawable page(Context c, int tint) {
        int r = Color.red(tint), g = Color.green(tint), b = Color.blue(tint);
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(mix(r, 14, .78f), mix(g, 15, .78f), mix(b, 19, .78f)), 0xff0d0e12, 0xff09090c});
    }

    /** Row focus: white fill + dark ink + lift; selected rows a soft fill; idle transparent. */
    public static void row(View row, boolean focused, boolean selected) {
        Context c = row.getContext();
        row.setBackground(round(c, focused ? FOCUS_FILL : selected ? ROW_SELECTED : ROW_IDLE, ROW_RADIUS));
        tintTexts(row, focused ? FOCUS_INK : INK);
        float s = focused ? 1.02f : 1f;
        if (row.getScaleX() != s) { row.animate().cancel(); row.animate().scaleX(s).scaleY(s).setDuration(IN_MS).setInterpolator(EASE).start(); }
        row.setElevation(focused ? px(c, 10) : 0);
    }

    /** Card focus (grid): white ring around the image, 8% scale, lift. */
    public static void card(View card, View image, boolean focused) {
        Context c = card.getContext();
        float s = focused ? 1.08f : 1f;
        card.animate().cancel();
        card.animate().scaleX(s).scaleY(s).translationY(focused ? -px(c, 6) : 0).setDuration(IN_MS).setInterpolator(EASE).start();
        if (image != null) {
            GradientDrawable ring = new GradientDrawable();
            ring.setCornerRadius(px(c, CARD_RADIUS));
            ring.setColor(0x00000000);
            if (focused) ring.setStroke(px(c, 5), FOCUS_FILL);
            image.setForeground(ring);
        }
        card.setElevation(focused ? px(c, 24) : 0);
    }

    /** Keep secondary labels muted while the row's main label follows the row ink. */
    private static void tintTexts(View view, int color) {
        if (view instanceof TextView) {
            TextView t = (TextView) view;
            Object tag = t.getTag();
            if ("muted".equals(tag)) t.setTextColor(color == FOCUS_INK ? 0xff4a5160 : MUTED);
            else if ("icon".equals(tag)) t.setTextColor(color == FOCUS_INK ? FOCUS_INK : ICON_IDLE);
            else if (!"keep".equals(tag)) t.setTextColor(color);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) tintTexts(g.getChildAt(i), color);
        }
    }

    public static TextView muted(TextView v) { v.setTag("muted"); v.setTextColor(MUTED); return v; }
    public static TextView keep(TextView v) { v.setTag("keep"); return v; }

    public static LinearLayout column(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); l.setClipChildren(false); l.setClipToPadding(false); return l; }
    public static LinearLayout line(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); l.setClipChildren(false); l.setClipToPadding(false); return l; }

    public static FrameLayout.LayoutParams frame(int w, int h, int gravity) { return new FrameLayout.LayoutParams(w, h, gravity); }

    /** Slide+fade in from a side (dx in px, negative = from left). Transform/alpha only. */
    public static void enter(View v, float dx) {
        v.animate().cancel();
        v.setVisibility(View.VISIBLE);
        if (!TvStyle.animationsEnabled()) { v.setAlpha(1f); v.setTranslationX(0f); return; }
        v.setAlpha(0f); v.setTranslationX(dx);
        v.animate().alpha(1f).translationX(0f).setDuration(IN_MS).setInterpolator(EASE).withEndAction(null).start();
    }

    public static void exit(View v, float dx, Runnable after) {
        v.animate().cancel();
        if (!TvStyle.animationsEnabled() || v.getVisibility() != View.VISIBLE) { v.setVisibility(View.GONE); v.setAlpha(1f); v.setTranslationX(0f); if (after != null) after.run(); return; }
        v.animate().alpha(0f).translationX(dx).setDuration(OUT_MS).setInterpolator(EASE).withEndAction(() -> {
            v.setVisibility(View.GONE); v.setAlpha(1f); v.setTranslationX(0f); if (after != null) after.run();
        }).start();
    }

    /** Compact count like the native app: 9999, 1.2万, 3.4亿. */
    public static String count(long n) {
        if (n < 0) return "—";
        if (n < 10000) return String.valueOf(n);
        if (n < 100000000L) { double w = n / 10000d; return (w >= 100 ? String.valueOf(Math.round(w)) : trim(w)) + "万"; }
        return trim(n / 100000000d) + "亿";
    }

    private static String trim(double v) {
        String s = String.format(java.util.Locale.ROOT, "%.1f", v);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    public static String time(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    /** Average colour of a tiny bitmap → saturated, mid-dark tint usable under white text. */
    public static int tintFrom(android.graphics.Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return DEFAULT_TINT;
        try {
            int w = bitmap.getWidth(), h = bitmap.getHeight();
            long r = 0, g = 0, b = 0, n = 0;
            for (int y = 0; y < h; y += Math.max(1, h / 8)) for (int x = 0; x < w; x += Math.max(1, w / 8)) {
                int p = bitmap.getPixel(x, y); r += Color.red(p); g += Color.green(p); b += Color.blue(p); n++;
            }
            if (n == 0) return DEFAULT_TINT;
            float[] hsv = new float[3];
            Color.RGBToHSV((int) (r / n), (int) (g / n), (int) (b / n), hsv);
            hsv[1] = Math.min(.75f, Math.max(.35f, hsv[1] * 1.3f));
            hsv[2] = Math.min(.55f, Math.max(.32f, hsv[2]));
            return Color.HSVToColor(hsv);
        } catch (RuntimeException e) { return DEFAULT_TINT; }
    }
}
