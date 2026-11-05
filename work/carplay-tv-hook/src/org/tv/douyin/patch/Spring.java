package org.tv.douyin.patch;

import android.view.Choreographer;
import android.view.View;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.WeakHashMap;

/**
 * Physics springs for view motion, the way iOS/tvOS animate: no fixed duration, and a new target
 * while moving keeps the current velocity, so fast remote presses retarget smoothly instead of
 * restarting a curve. Damped harmonic oscillator (mass 1): a = −k·(x − target) − 2ζ√k·v, stepped
 * semi-implicitly in ≤ 4 ms sub-steps on the Choreographer frame. Main thread only. With system
 * animations off, values snap.
 *
 * <p>Animates scale (X and Y together), translationX/Y/Z and alpha. Starting a spring on a view
 * cancels its ViewPropertyAnimator. {@code onRest} runs once the property settles on that target;
 * retargeting drops the previous one.
 */
public final class Spring {
    public static final int SCALE = 0, TX = 1, TY = 2, TZ = 3, ALPHA = 4;
    private static final int PROPS = 5;

    /** Stiffness / damping ratio presets. */
    public static final class Feel {
        final float stiffness, damping;
        Feel(float stiffness, float dampingRatio) { this.stiffness = stiffness; this.damping = 2f * dampingRatio * (float) Math.sqrt(stiffness); }
    }
    /** Focus lift: quick with a hint of overshoot (≈1%), like tvOS focus. */
    public static final Feel FOCUS = new Feel(380f, 0.78f);
    /** Panels and lists: no overshoot. */
    public static final Feel SMOOTH = new Feel(260f, 1f);
    /** Fades that follow a slide. */
    public static final Feel FADE = new Feel(320f, 1f);

    private Spring() {}

    private static final class Track {
        boolean active;
        float value, velocity, target, applied = Float.NaN;
        Feel feel = SMOOTH;
        Runnable onRest;
    }

    private static final class Motion {
        final Track[] tracks = new Track[PROPS];
        Motion() { for (int i = 0; i < PROPS; i++) tracks[i] = new Track(); }
    }

    private static final WeakHashMap<View, Motion> motions = new WeakHashMap<>();
    /** Uptime (ms) of the previous spring frame, 0 when idle. */
    private static long lastFrameNanos, scheduledAt;
    private static boolean scheduled;

    private static final Choreographer.FrameCallback FRAME = new Choreographer.FrameCallback() {
        @Override public void doFrame(long now) {
            scheduled = false;
            // Step by the uptime clock (the vsync stamp can run on another time base): at most 50 ms
            // per frame, so a stalled frame never makes a spring jump.
            long clock = android.os.SystemClock.uptimeMillis();
            float dt = lastFrameNanos == 0 ? 1f / 60f : Math.min(0.05f, Math.max(0f, (clock - lastFrameNanos) / 1000f));
            lastFrameNanos = clock;
            boolean any = false;
            ArrayList<Runnable> rested = null;
            for (Iterator<java.util.Map.Entry<View, Motion>> it = motions.entrySet().iterator(); it.hasNext();) {
                java.util.Map.Entry<View, Motion> e = it.next();
                View v = e.getKey();
                if (v == null) { it.remove(); continue; }
                boolean viewActive = false;
                for (int p = 0; p < PROPS; p++) {
                    Track t = e.getValue().tracks[p];
                    if (!t.active) continue;
                    // Someone else set this property meanwhile (a reset, another animator): the last
                    // writer wins and this spring yields without its callback.
                    if (!Float.isNaN(t.applied) && Math.abs(read(v, p) - t.applied) > 1e-3f) { t.active = false; t.onRest = null; t.velocity = 0f; continue; }
                    step(t, dt, p);
                    apply(v, p, t.value);
                    t.applied = read(v, p);
                    if (t.active) { viewActive = true; continue; }
                    if (t.onRest != null) { if (rested == null) rested = new ArrayList<>(); rested.add(t.onRest); t.onRest = null; }
                }
                any |= viewActive;
            }
            if (any) schedule(); else lastFrameNanos = 0;
            if (rested != null) for (Runnable r : rested) { try { r.run(); } catch (RuntimeException ignored) { /* never break the frame loop */ } }
        }
    };

    private static void schedule() {
        long now = android.os.SystemClock.uptimeMillis();
        // A frame callback lost with its Choreographer (activity/thread teardown) must not freeze
        // every spring: re-post when the scheduled frame is overdue.
        if (scheduled && now >= scheduledAt && now - scheduledAt < 100) return;
        Choreographer choreographer = Choreographer.getInstance();
        choreographer.removeFrameCallback(FRAME);
        scheduled = true; scheduledAt = now;
        choreographer.postFrameCallback(FRAME);
    }

    private static void step(Track t, float dt, int prop) {
        int n = Math.max(1, (int) Math.ceil(dt / 0.004f));
        float h = dt / n;
        for (int i = 0; i < n; i++) {
            float a = -t.feel.stiffness * (t.value - t.target) - t.feel.damping * t.velocity;
            t.velocity += a * h;
            t.value += t.velocity * h;
        }
        float rest = prop == SCALE ? 0.0006f : prop == ALPHA ? 0.003f : 0.3f;
        if (Math.abs(t.value - t.target) < rest && Math.abs(t.velocity) < rest * 20f) {
            t.value = t.target; t.velocity = 0f; t.active = false;
        }
    }

    private static float read(View v, int prop) {
        switch (prop) {
            case SCALE: return v.getScaleX();
            case TX: return v.getTranslationX();
            case TY: return v.getTranslationY();
            case TZ: return v.getTranslationZ();
            default: return v.getAlpha();
        }
    }

    private static void apply(View v, int prop, float value) {
        switch (prop) {
            case SCALE: v.setScaleX(value); v.setScaleY(value); break;
            case TX: v.setTranslationX(value); break;
            case TY: v.setTranslationY(value); break;
            case TZ: v.setTranslationZ(value); break;
            default: v.setAlpha(Math.max(0f, Math.min(1f, value))); break;
        }
    }

    /** Springs {@code prop} of {@code v} to {@code target}. */
    public static void to(View v, int prop, float target, Feel feel) { to(v, prop, target, feel, null); }

    public static void to(View v, int prop, float target, Feel feel, Runnable onRest) {
        if (v == null) return;
        Motion m = motions.get(v);
        if (m == null) { m = new Motion(); motions.put(v, m); }
        Track t = m.tracks[prop];
        if (!t.active) { v.animate().cancel(); t.value = read(v, prop); t.velocity = 0f; }
        t.applied = read(v, prop);
        t.target = target; t.feel = feel == null ? SMOOTH : feel; t.onRest = onRest;
        if (!TvStyle.animationsEnabled() || !v.isAttachedToWindow()) {
            t.active = false; t.value = target; t.velocity = 0f; apply(v, prop, target);
            if (onRest != null) { t.onRest = null; onRest.run(); }
            return;
        }
        if (Math.abs(t.value - target) < 1e-4f && Math.abs(t.velocity) < 1e-3f) {
            apply(v, prop, target);
            t.active = false;
            if (onRest != null) { t.onRest = null; onRest.run(); }
            return;
        }
        t.active = true;
        schedule();
    }

    /**
     * The same integration as the frame loop, off-screen: {value, velocity} of a spring that starts
     * at {@code from} with {@code velocity} and pulls toward {@code target} for {@code seconds}.
     */
    public static float[] simulate(Feel feel, float from, float velocity, float target, float seconds, int prop) {
        Track t = new Track();
        t.value = from; t.velocity = velocity; t.target = target; t.feel = feel; t.active = true;
        float left = seconds;
        while (left > 0f && t.active) { float dt = Math.min(1f / 60f, left); step(t, dt, prop); left -= dt; }
        return new float[]{t.value, t.velocity};
    }

    /** Stops every spring of {@code v} where it is (no callbacks). */
    public static void stop(View v) {
        Motion m = v == null ? null : motions.get(v);
        if (m == null) return;
        for (Track t : m.tracks) { t.active = false; t.velocity = 0f; t.onRest = null; }
    }

    /** Jumps {@code prop} to {@code value} with no motion (and cancels its spring). */
    public static void set(View v, int prop, float value) {
        Motion m = v == null ? null : motions.get(v);
        if (v != null) apply(v, prop, value);
        if (m != null) { Track t = m.tracks[prop]; t.active = false; t.velocity = 0f; t.onRest = null; t.value = value; t.target = value; t.applied = read(v, prop); }
    }

    /** True while any spring of {@code v} is moving. */
    public static boolean moving(View v) {
        Motion m = v == null ? null : motions.get(v);
        if (m == null) return false;
        for (Track t : m.tracks) if (t.active) return true;
        return false;
    }
}
