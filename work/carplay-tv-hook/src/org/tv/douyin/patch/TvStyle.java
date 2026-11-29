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
    public static final int SAFE_X = 96, SAFE_Y = 54, FLOAT_GAP = 40, SHEET_RADIUS = 36;
    /** Concentric corners (Apple): a surface nested {@code inset} px inside one of radius R gets R − inset.
     * Rows and cards inside the floating sheets sit SHEET_INSET from the sheet edge. */
    public static final int SHEET_INSET = 16;
    public static final int RIGHT_PANEL_W = 600, LEFT_LIST_W = 500, ROW_H = 68, CARD_RADIUS = 20;
    public static final int ROW_RADIUS = concentric(SHEET_RADIUS, SHEET_INSET);
    /** Shadow levels (elevation, 1080p px): focused rows, small floating chips, sheets / focused cards. */
    public static final int SHADOW_LOW = 8, SHADOW_MID = 20, SHADOW_HIGH = 36;
    public static final int TEXT_BODY = 24, TEXT_ROW = 28, TEXT_TITLE = 32, TEXT_HEAD = 40;
    public static final long IN_MS = 180, OUT_MS = 150;

    public static final Interpolator EASE = new DecelerateInterpolator();

    /** False when the system animator scale is 0 (developer option / accessibility); motion then snaps. */
    public static boolean animationsEnabled() {
        return android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled();
    }

    /** Inner radius of a surface {@code inset} px inside an outer one of {@code outer} (never below 8). */
    public static int concentric(int outer, int inset) { return Math.max(8, outer - inset); }

    /** Soft, downward shadow of one of the SHADOW_* levels (0 removes it). */
    public static void shadow(View v, int level) {
        v.setElevation(level <= 0 ? 0 : px(v.getContext(), level));
        if (level > 0 && android.os.Build.VERSION.SDK_INT >= 28) { v.setOutlineSpotShadowColor(0xff000000); v.setOutlineAmbientShadowColor(0xff000000); }
    }

    /** Tabular figures: counts and times that change keep their width, so text never jitters. */
    public static TextView digits(TextView v) { v.setFontFeatureSettings("tnum"); return v; }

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
        SmoothRect base = new SmoothRect(Color.argb(222, 16, 18, 23), rad);
        SmoothRect wash = new SmoothRect(0, rad);
        wash.setGradient(new int[]{Color.argb(70, r, g, b), Color.argb(18, r, g, b), Color.argb(0, r, g, b)});
        SmoothRect edge = new SmoothRect(0x00000000, rad);
        edge.setStroke(Math.max(1, px(c, 1.5f)), 0x17ffffff);
        return new LayerDrawable(new Drawable[]{base, wash, edge});
    }

    private static int mix(int value, int toward, float amount) { return Math.round(value + (toward - value) * amount); }

    /** Continuous-corner (iOS "squircle") fill; every rounded surface of the TV layers uses it. */
    public static SmoothRect round(Context c, int color, int radius) { return new SmoothRect(color, px(c, radius)); }

    /** Capsule: the corner budget is the whole half-height, so the ends stay round (as iOS capsules). */
    public static SmoothRect pill(Context c, int color) { return round(c, color, 999); }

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
        Spring.to(row, Spring.SCALE, focused ? 1.02f : 1f, Spring.FOCUS);
        shadow(row, focused ? SHADOW_LOW : 0);
    }

    /**
     * Card focus, tvOS style: the focused card floats up — 10% larger, lifted, a large soft shadow
     * under it and a light sheen across its image — instead of drawing an outline. Springs, so
     * fast moves across a grid retarget without restarting.
     */
    public static void card(View card, View image, boolean focused) {
        Context c = card.getContext();
        Spring.to(card, Spring.SCALE, focused ? 1.1f : 1f, Spring.FOCUS);
        Spring.to(card, Spring.TY, focused ? -px(c, 8) : 0f, Spring.FOCUS);
        Spring.to(card, Spring.TZ, focused ? px(c, SHADOW_HIGH) : 0f, Spring.SMOOTH);
        if (android.os.Build.VERSION.SDK_INT >= 28) { card.setOutlineSpotShadowColor(0xff000000); card.setOutlineAmbientShadowColor(0xff000000); }
        if (image != null) sheen(image, focused);
    }

    /** Light from the top-left across a focused image, plus a hairline highlight on its edge. */
    private static void sheen(View image, boolean focused) {
        Drawable current = image.getForeground();
        if (!focused) {
            if (current instanceof SmoothRect) fade((SmoothRect) current, 0, () -> { if (image.getForeground() == current && current.getAlpha() == 0) image.setForeground(null); });
            return;
        }
        SmoothRect light = current instanceof SmoothRect ? (SmoothRect) current : null;
        if (light == null) {
            Context c = image.getContext();
            light = new SmoothRect(0, px(c, CARD_RADIUS));
            light.setGradient(new int[]{0x42ffffff, 0x10ffffff, 0x00ffffff, 0x00ffffff});
            light.setStroke(Math.max(1, px(c, 2f)), 0x73ffffff);
            light.setAlpha(0);
            image.setForeground(light);
        }
        fade(light, 255, null);
    }

    private static void fade(final Drawable d, int to, Runnable after) {
        if (!animationsEnabled()) { d.setAlpha(to); if (after != null) after.run(); return; }
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(d.getAlpha(), to);
        a.setDuration(to > 0 ? 260 : OUT_MS);
        a.setInterpolator(EASE);
        a.addUpdateListener(an -> d.setAlpha((Integer) an.getAnimatedValue()));
        if (after != null) a.addListener(new android.animation.AnimatorListenerAdapter() { @Override public void onAnimationEnd(android.animation.Animator an) { after.run(); } });
        a.start();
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
        boolean shown = v.getVisibility() == View.VISIBLE;
        v.setVisibility(View.VISIBLE);
        if (!TvStyle.animationsEnabled()) { Spring.stop(v); v.setAlpha(1f); v.setTranslationX(0f); return; }
        // Re-entering while still leaving continues from where it is, with its velocity.
        if (!shown || !Spring.moving(v)) { Spring.set(v, Spring.ALPHA, 0f); Spring.set(v, Spring.TX, dx); }
        Spring.to(v, Spring.TX, 0f, Spring.SMOOTH);
        Spring.to(v, Spring.ALPHA, 1f, Spring.FADE);
    }

    public static void exit(View v, float dx, Runnable after) {
        v.animate().cancel();
        if (!TvStyle.animationsEnabled() || v.getVisibility() != View.VISIBLE) {
            Spring.stop(v); v.setVisibility(View.GONE); v.setAlpha(1f); v.setTranslationX(0f); if (after != null) after.run(); return;
        }
        Spring.to(v, Spring.TX, dx, Spring.SMOOTH);
        Spring.to(v, Spring.ALPHA, 0f, Spring.FADE, () -> {
            Spring.set(v, Spring.TX, 0f); v.setVisibility(View.GONE); v.setAlpha(1f); if (after != null) after.run();
        });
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
