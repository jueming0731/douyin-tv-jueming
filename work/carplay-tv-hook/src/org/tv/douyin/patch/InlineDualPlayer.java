package org.tv.douyin.patch;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.*;
import org.tv.douyin.patch.PlaybackHandoff.*;

/**
 * Dual-player playback inside the ORIGINAL feed page.
 *
 * The native ViewPager2 keeps owning selection, author/caption/social views, comments, likes,
 * favourites, account and paging. Only the pixels and audio of the selected short video come from
 * at most two in-process Exo players that live in a container directly BEHIND the pager. The
 * selected page's own TextureView and cover are made transparent while our frame is presented.
 *
 * Native w() is intercepted after the original source gate; o.b/c/d/e are updated exactly like
 * w() so native stop tags, AutoPlay scene checks and social bindings stay coherent. Any unsupported
 * row (non-MP4, SurfaceView page, restricted, decoder failure) hands that row back to native w().
 */
public final class InlineDualPlayer implements Factory, AsyncHost, NativeExoSlot.Listener {
    private static final String TAG = "TVInlineDual";
    private static final String MANAGER = "f.b.a.a.a.q0.e.o";
    private static final String PREFS = "tv_playback", KEY = "inline_dual";
    private static final Map<Activity, InlineDualPlayer> players = new WeakHashMap<>();
    private static final LinkedHashMap<String, Boolean> nativeOnly = new LinkedHashMap<String, Boolean>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) { return size() > 64; }
    };
    private static final Map<String, Boolean> capability = new HashMap<>();
    private static WeakReference<Activity> resumed = new WeakReference<>(null);
    private static boolean installed, runtimeChecked, runtimeAvailable, nativeMayBeActive = true;
    private static Boolean enabled;

    private final Activity activity;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ArrayList<NativeExoSlot> slots = new ArrayList<>();
    private final LinkedHashMap<String, NativePlaybackSource> known = new LinkedHashMap<>();
    private final Map<View, Float> veiledAlpha = new HashMap<>();
    private final Map<View, Drawable> veiledBackground = new HashMap<>();
    private final AudioManager audio;
    private WeakReference<View> pager = new WeakReference<>(null);
    private FrameLayout container;
    private PlaybackHandoff coordinator;
    private NativeExoSlot boot, foreground;
    private Ticket foregroundTicket, recordedTicket;
    private Object predicted;
    private long epoch, bootDeadline, playSequence, scope;
    private boolean playing = true, serial, focusHeld, focusAllowed = true, ticking, closed;
    private Resume resume;
    private ViewTreeObserver.OnPreDrawListener veilGuard;
    private WeakReference<View> veilOwner = new WeakReference<>(null);

    private static final class Resume {
        final WeakReference<Object> aweme; final long position; final boolean playing;
        Resume(Object aweme, long position, boolean playing) { this.aweme = new WeakReference<>(aweme); this.position = position; this.playing = playing; }
    }

    private final AudioManager.OnAudioFocusChangeListener focus = change -> ui.post(() -> {
        if (closed) return;
        focusAllowed = change == AudioManager.AUDIOFOCUS_GAIN; focusHeld = focusAllowed;
        if (coordinator != null) coordinator.setAudioAllowed(focusAllowed);
    });

    private InlineDualPlayer(Activity activity) {
        this.activity = activity;
        audio = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
    }

    // ---------------------------------------------------------------- installation and setting

    /** Called from TvControls on the main thread. Registers the play gate and control delegate once. */
    static void install(Activity activity) {
        if (activity == null) return;
        resumed = new WeakReference<>(activity);
        if (installed) return;
        installed = true;
        MediaSourceResolver.playInterceptor = INTERCEPTOR;
        QualityPolicy.delegate = DELEGATE;
        activity.getApplication().registerActivityLifecycleCallbacks(LIFECYCLE);
    }

    public static boolean isEnabled(Context context) {
        if (enabled == null && context != null) enabled = context.getApplicationContext().getSharedPreferences(PREFS, 0).getBoolean(KEY, true);
        return enabled == null || enabled;
    }

    /** Settings switch. Turning on re-issues the native current play (which is then intercepted). */
    public static void setEnabled(Activity activity, boolean value) {
        enabled = value;
        activity.getApplicationContext().getSharedPreferences(PREFS, 0).edit().putBoolean(KEY, value).apply();
        InlineDualPlayer player = players.get(activity);
        if (!value) { if (player != null) player.handBackToNative(true); return; }
        synchronized (nativeOnly) { nativeOnly.clear(); }
        QualityPolicy.applyCurrentQuality();
    }

    static boolean owns(Activity activity) { InlineDualPlayer p = players.get(activity); return p != null && p.owning(); }

    /** Release decoders before the hosting page is destroyed; never resumes on its own. */
    static void release(Activity activity) {
        InlineDualPlayer player = players.remove(activity);
        if (player != null) { player.closed = true; player.teardown(); }
    }

    private boolean owning() { return !closed && (foreground != null || boot != null); }

    // ---------------------------------------------------------------- native play gate

    private static final MediaSourceResolver.PlayInterceptor INTERCEPTOR = new MediaSourceResolver.PlayInterceptor() {
        @Override public boolean prepared(Object aweme) {
            InlineDualPlayer player = current();
            return player != null && player.warmFor(aweme);
        }
        @Override public boolean intercept(Object manager, Object aweme, int position, String attach, float speed) {
            if (Looper.myLooper() != Looper.getMainLooper() || aweme == null) return false;
            Activity activity = resumed.get();
            boolean accepted = false;
            try {
                if (activity != null && !activity.isFinishing() && isEnabled(activity)) {
                    InlineDualPlayer player = players.get(activity);
                    if (player == null || player.closed) { player = new InlineDualPlayer(activity); players.put(activity, player); }
                    accepted = player.interceptPlay(aweme, position, attach, speed);
                    if (!accepted) player.yieldTo(aweme);
                }
            } catch (RuntimeException unavailable) { Log.w(TAG, "intercept unavailable " + unavailable.getClass().getSimpleName()); accepted = false; }
            if (!accepted) nativeMayBeActive = true;
            return accepted;
        }
        @Override public void nativeStop(String attach, String id) {
            InlineDualPlayer player = current();
            if (player != null) player.onNativeStop(id);
        }
    };

    private static InlineDualPlayer current() {
        Activity activity = resumed.get();
        InlineDualPlayer player = activity == null ? null : players.get(activity);
        return player == null || player.closed ? null : player;
    }

    private boolean warmFor(Object aweme) {
        if (closed || coordinator == null || foreground == null || aweme == null) return false;
        try {
            String id = (String) NativePlaybackSource.call(aweme, "getAid");
            NativePlaybackSource source = known.get(id);
            return source != null && source.aweme == aweme && coordinator.state() == State.READY && predicted == aweme;
        } catch (Exception unavailable) { return false; }
    }

    /** Main thread, inside native w(). Returns true only when this player will own the row. */
    private boolean interceptPlay(Object aweme, int position, String attach, float speed) throws RuntimeException {
        if (!runtimeAvailable()) return false;
        String id;
        try { id = (String) NativePlaybackSource.call(aweme, "getAid"); } catch (Exception e) { return false; }
        if (id == null || id.isEmpty()) return false;
        synchronized (nativeOnly) { if (nativeOnly.containsKey(id)) return false; }
        View feed = TvControls.feedPager(activity);
        if (feed == null || !(feed.getParent() instanceof FrameLayout) || !isSelected(feed, aweme) || !textureHolder(feed, aweme)) return false;
        long readiness = MediaSourceResolver.currentReadinessScope();
        NativePlaybackSource source = known.get(id);
        if (source == null || source.aweme != aweme || source.scope != readiness) {
            try { source = MediaSourceResolver.nativePlayerSource(aweme, readiness); } catch (Exception unavailable) { source = null; }
        }
        if (source == null) return false;
        try { source.requireCurrent(); } catch (Exception stale) { return false; }
        // Mirror native w() bookkeeping (o.b/c/d/e) without starting the native decoder.
        try {
            Class<?> type = Class.forName(MANAGER);
            type.getField("b").set(null, aweme); type.getField("c").set(null, id);
            type.getField("d").set(null, attach); type.getField("e").setFloat(null, speed);
        } catch (ReflectiveOperationException unavailable) { return false; }
        boolean play = !QualityPolicy.consumePendingPause(aweme);
        long start = Math.max(0, position);
        Resume token = resume;
        if (token != null && token.aweme.get() == aweme) { start = Math.max(start, token.position); play = play && token.playing; }
        resume = null;
        final NativePlaybackSource chosen = source; final View host = feed; final long sequence = ++playSequence;
        final long at = start; final boolean resumePlaying = play;
        scope = readiness;
        ui.post(() -> { if (!closed && sequence == playSequence) play(host, chosen, at, resumePlaying); });
        return true;
    }

    /** A row native will play: release our decoders first so at most one path decodes. */
    private void yieldTo(Object aweme) {
        if (owning()) { Log.i(TAG, "yield_to_native"); teardown(); }
    }

    private void onNativeStop(String id) {
        if (closed || !owning()) return;
        final long sequence = playSequence;
        // Page switches stop the old row then play the new one; only a stop NOT followed by a play
        // (tab/grid/detail/background) releases our decoders.
        ui.postDelayed(() -> {
            if (closed || sequence != playSequence || !owning()) return;
            View feed = TvControls.feedPager(activity);
            NativeExoSlot owner = foreground != null ? foreground : boot;
            if (feed != null && owner != null && feed == pager.get() && isSelected(feed, owner.source.aweme)) return;
            Log.i(TAG, "native_stop_release");
            teardown();
        }, 400);
    }

    // ---------------------------------------------------------------- playback flow

    private void play(View host, NativePlaybackSource source, long position, boolean play) {
        if (!attach(host)) { handBack(source.aweme); return; }
        known.put(source.id, source); trimKnown(source);
        NativeExoSlot owner = foreground != null ? foreground : boot;
        if (owner != null && owner.source.id.equals(source.id)) {
            if (!owner.source.url.equals(source.url)) { bootAfterNative(source, position, play); return; }
            playing = play; if (coordinator != null) coordinator.setPlaying(playing);
            return;
        }
        if (coordinator != null && foreground != null && position <= 250) {
            playing = play;
            Result result = coordinator.request(item(source));
            Log.i(TAG, "request result=" + result + " state=" + (coordinator == null ? "closed" : coordinator.state()));
            return;
        }
        bootAfterNative(source, position, play);
    }

    private void bootAfterNative(NativePlaybackSource source, long position, boolean play) {
        if (!releaseSlots()) { handBack(source.aweme); return; }
        playing = play;
        final long generation = ++epoch;
        Runnable start = () -> { if (!closed && generation == epoch) boot(source, position); };
        if (!nativeMayBeActive) { start.run(); return; }
        // Order after the native AsyncPlayer's queued Stop so two decoders never overlap at takeover.
        try {
            Object wrapper = Class.forName(MANAGER).getMethod("f").invoke(null);
            Object thread = wrapper == null ? null : wrapper.getClass().getField("c").get(wrapper);
            if (thread instanceof Handler && ((Handler) thread).post(() -> ui.post(start))) { nativeMayBeActive = false; return; }
        } catch (Exception unavailable) { /* fall through */ }
        nativeMayBeActive = false; ui.post(start);
    }

    private void boot(NativePlaybackSource source, long position) {
        try {
            source.requireCurrent();
            source.startPositionMs = position;
            boot = new NativeExoSlot(activity, container, source, null, this); slots.add(boot);
            bootDeadline = SystemClock.uptimeMillis() + 8000;
            boot.prepare();
            startTicking();
            Log.i(TAG, "boot positionMs=" + position);
        } catch (Exception unavailable) { handBack(source.aweme); }
    }

    @Override public void ready(NativeExoSlot slot, long frame) {
        if (closed || !slots.contains(slot) || slot.released()) return;
        try { slot.source.requireCurrent(); } catch (Exception stale) { failed(slot); return; }
        if (slot == boot) {
            boot = null; foreground = slot; slot.source.startPositionMs = 0; serial = false;
            coordinator = new PlaybackHandoff(this, this, SystemClock::uptimeMillis, 500, 250);
            foregroundTicket = coordinator.adopt(item(slot.source), slot, playing);
            present(foregroundTicket, slot, slot.background());
            coordinator.setAudioAllowed(focusAllowed);
            recordForeground();
        } else if (coordinator != null && slot.ticket != null) {
            coordinator.background(slot.ticket, slot.background());
            coordinator.rendered(slot.ticket, slot.output(), frame, slot.heldPosition());
            coordinator.presented(slot.ticket, slot.output(), frame);
        }
    }

    @Override public void failed(NativeExoSlot slot) {
        if (closed || !slots.contains(slot)) return;
        if (slot == boot || slot == foreground) { Log.w(TAG, "foreground_failed"); handBack(slot.source.aweme); return; }
        serial = true;
        if (coordinator != null) coordinator.unavailable(slot.ticket, Failure.RESOURCE_LIMIT);
    }

    @Override public void completed(NativeExoSlot slot) {
        if (closed || slot != foreground || coordinator == null || !coordinator.ownsForeground(foregroundTicket)) return;
        try {
            View feed = pager.get();
            if (feed != null && AutoAdvance.isEnabled(activity) && !AutoAdvance.isInteractionBlocked()) {
                int index = currentItem(feed), count = itemCount(feed);
                if (index >= 0 && index + 1 < count && TransitionPolicy.movePager(feed, index + 1, false)) return;
            }
            slot.seekTo(0); coordinator.setPlaying(playing);
        } catch (RuntimeException unavailable) { slot.seekTo(0); }
    }

    private final Runnable tick = new Runnable() { public void run() {
        if (closed || !owning()) { ticking = false; return; }
        if (boot != null && SystemClock.uptimeMillis() > bootDeadline) { Log.w(TAG, "boot_timeout"); handBack(boot.source.aweme); ticking = false; return; }
        NativeExoSlot owner = foreground != null ? foreground : boot;
        try { owner.source.requireCurrent(); } catch (Exception stale) { handBack(owner.source.aweme); ticking = false; return; }
        if (foreground != null) { foreground.refit(); if (veilOwner.get() == null && coordinator != null && coordinator.ownsForeground(foregroundTicket)) veil(foreground.source.aweme); }
        if (coordinator != null) {
            coordinator.tick();
            if (coordinator != null && coordinator.state() == State.ACTIVE && playing && focusAllowed && !serial) prewarmNext();
        }
        ui.postDelayed(this, 250);
    }};
    private void startTicking() { if (!ticking) { ticking = true; ui.postDelayed(tick, 250); } }

    /** Predict the next already-loaded native row only; no paging or list-wide preparation. */
    private void prewarmNext() {
        View feed = pager.get(); if (feed == null || foreground == null) return;
        prune(); if (slots.size() >= 2) return; // an old decoder is still stopping; never run three
        try {
            List<?> rows = rows(feed); int index = currentItem(feed);
            if (rows == null || index < 0 || index >= rows.size() || rows.get(index) != foreground.source.aweme || index + 1 >= rows.size()) return;
            Object next = rows.get(index + 1);
            if (next == predicted && coordinator.state() != State.ACTIVE) return;
            String id = (String) NativePlaybackSource.call(next, "getAid");
            NativePlaybackSource source = known.get(id);
            if (source == null || source.aweme != next || source.scope != scope) {
                source = MediaSourceResolver.nativePlayerSource(next, scope);
                if (source == null) { predicted = next; return; }
                known.put(source.id, source); trimKnown(foreground.source);
            }
            predicted = next; source.startPositionMs = 0;
            coordinator.prewarm(item(source));
        } catch (Exception unavailable) { predicted = null; }
    }

    // ---------------------------------------------------------------- coordinator ports

    private Item item(NativePlaybackSource source) { return new Item(source.id, "native-inline", epoch); }

    @Override public boolean supports(Item current, Item next) {
        if (closed || serial || current.revision != epoch || next.revision != epoch) return false;
        NativePlaybackSource a = known.get(current.id), b = known.get(next.id);
        if (a == null || b == null) return false;
        try { a.requireCurrent(); b.requireCurrent(); } catch (Exception stale) { return false; }
        return dual(a, b);
    }

    @Override public PlaybackHandoff.Player open(Item item, Ticket ticket) {
        NativePlaybackSource source = known.get(item.id);
        if (closed || source == null || container == null) throw new IllegalArgumentException("source unavailable");
        prune(); if (slots.size() >= 2) throw new IllegalStateException("two-player limit");
        source.startPositionMs = 0;
        NativeExoSlot slot = new NativeExoSlot(activity, container, source, ticket, this); slots.add(slot); return slot;
    }

    @Override public void revokeAudio() { for (NativeExoSlot slot : slots) slot.audible(false); }

    @Override public void grantAudio(Ticket ticket, PlaybackHandoff.Player player) {
        if (closed || !focusAllowed || audio == null) return;
        if (!focusHeld) focusHeld = audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (focusHeld) ((NativeExoSlot) player).audible(true);
        else ui.post(() -> { if (!closed && coordinator != null) coordinator.setAudioAllowed(false); });
    }

    @Override public void present(Ticket ticket, PlaybackHandoff.Player player, Object background) {
        foreground = (NativeExoSlot) player; foregroundTicket = ticket;
        foreground.scene.bringToFront();
        veil(foreground.source.aweme);
    }

    @Override public void presentAsync(Receipt receipt, Ticket ticket, PlaybackHandoff.Player player, Object background) {
        NativeExoSlot next = (NativeExoSlot) player; long generation = epoch;
        present(ticket, player, background);
        ViewTreeObserver.OnDrawListener draw = new ViewTreeObserver.OnDrawListener() {
            boolean posted;
            public void onDraw() {
                if (posted) return; posted = true;
                next.scene.post(() -> {
                    if (next.scene.getViewTreeObserver().isAlive()) next.scene.getViewTreeObserver().removeOnDrawListener(this);
                    if (!closed && epoch == generation && receipt.isLive() && coordinator != null) { coordinator.scenePresented(receipt, true); recordForeground(); }
                });
            }
        };
        next.scene.getViewTreeObserver().addOnDrawListener(draw); next.scene.invalidate();
    }

    @Override public boolean cancelPresentation(Receipt receipt, Ticket previous, PlaybackHandoff.Player player) {
        if (!closed) present(previous, player, null);
        return true;
    }

    @Override public void fallback(Item target, boolean play, Failure reason) {
        if (reason == Failure.RESOURCE_LIMIT) serial = true;
        NativePlaybackSource source = known.get(target.id);
        final long generation = epoch;
        ui.post(() -> {
            if (closed || epoch != generation) return;
            coordinator = null; foreground = null; foregroundTicket = null; prune();
            if (source == null) { teardown(); return; }
            bootAfterNative(source, 0, play);
        });
    }

    @Override public void fatal(Failure reason) {
        Log.w(TAG, "fatal " + reason);
        ui.post(() -> { if (!closed) handBackToNative(true); });
    }

    private void recordForeground() {
        if (coordinator != null && foregroundTicket != recordedTicket && coordinator.ownsForeground(foregroundTicket)) {
            recordedTicket = foregroundTicket; WatchHistory.record(foreground.source.aweme);
        }
    }

    // ---------------------------------------------------------------- controls (QualityPolicy delegate)

    private static final QualityPolicy.PlaybackDelegate DELEGATE = new QualityPolicy.PlaybackDelegate() {
        private InlineDualPlayer p() { InlineDualPlayer p = current(); return p != null && p.owning() ? p : null; }
        @Override public boolean owns() { return p() != null; }
        @Override public QualityPolicy.PlaybackSnapshot snapshot() {
            InlineDualPlayer p = p(); NativeExoSlot slot = p == null ? null : p.foreground;
            if (slot == null || !slot.prepared()) return new QualityPolicy.PlaybackSnapshot(0, 0, false, p == null ? 0 : p.epoch);
            return new QualityPolicy.PlaybackSnapshot((int) Math.min(Integer.MAX_VALUE, slot.position()), (int) Math.min(Integer.MAX_VALUE, slot.duration()), true, p.epoch);
        }
        @Override public boolean paused() { InlineDualPlayer p = p(); return p != null && !p.playing; }
        @Override public boolean toggle() {
            InlineDualPlayer p = p(); if (p == null) return false;
            p.playing = !p.playing; if (p.coordinator != null) p.coordinator.setPlaying(p.playing);
            return true;
        }
        @Override public boolean seekBy(int delta) { InlineDualPlayer p = p(); if (p == null || p.foreground == null) return false; p.foreground.seek(delta); return true; }
        @Override public boolean seekTo(int millis) { InlineDualPlayer p = p(); if (p == null || p.foreground == null) return false; p.foreground.seekTo(millis); return true; }
        @Override public boolean reloadQuality() {
            InlineDualPlayer p = p(); if (p == null) return false;
            NativeExoSlot owner = p.foreground != null ? p.foreground : p.boot;
            Object aweme = owner.source.aweme; long position = p.foreground != null ? p.foreground.position() : owner.source.startPositionMs;
            try {
                MediaSourceResolver.invalidateWindow();
                NativePlaybackSource source = MediaSourceResolver.nativePlayerSource(aweme, MediaSourceResolver.currentReadinessScope());
                if (source == null) { p.handBack(aweme); return true; }
                p.scope = source.scope; p.known.clear(); p.known.put(source.id, source);
                p.bootAfterNative(source, position, p.playing);
                return true;
            } catch (Exception unavailable) { p.handBack(aweme); return true; }
        }
        @Override public String technicalInfo() {
            InlineDualPlayer p = p(); NativeExoSlot slot = p == null ? null : p.foreground;
            String size = slot != null && slot.videoWidth() > 0 ? slot.videoWidth() + "×" + slot.videoHeight() : "—";
            QualityPolicy.SelectionDiagnostics d = slot == null ? null : QualityPolicy.diagnosticsFor(slot.source.video);
            QualityPolicy.SourceInfo info = d == null ? null : d.selected;
            String fps = info != null && info.fps > 0 ? info.fps + " fps" : "— fps";
            String bits = info != null && info.bitsPerSecond > 0 ? String.format(Locale.ROOT, "%.1f Mbps", info.bitsPerSecond / 1000000d) : "— Mbps";
            return size + " · 源 " + fps + " · " + bits + " · 双播放器";
        }
    };

    // ---------------------------------------------------------------- activity lifecycle

    private static final Application.ActivityLifecycleCallbacks LIFECYCLE = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityResumed(Activity activity) {
            resumed = new WeakReference<>(activity);
            InlineDualPlayer player = players.get(activity);
            if (player != null) player.onHostResumed();
        }
        @Override public void onActivityPaused(Activity activity) {
            InlineDualPlayer player = players.get(activity);
            if (player != null) player.onHostPaused();
        }
        @Override public void onActivityDestroyed(Activity activity) { release(activity); }
        @Override public void onActivityCreated(Activity activity, Bundle state) {}
        @Override public void onActivityStarted(Activity activity) {}
        @Override public void onActivityStopped(Activity activity) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    };

    /** A child Activity (author, detail, login) or the launcher covers us: free both decoders. */
    private void onHostPaused() {
        if (closed || !owning()) return;
        NativeExoSlot owner = foreground != null ? foreground : boot;
        long position = foreground != null ? foreground.position() : owner.source.startPositionMs;
        resume = new Resume(owner.source.aweme, position, playing);
        playSequence++; teardown();
    }

    private void onHostResumed() {
        final Resume token = resume; resume = null;
        if (closed || token == null) return;
        final long sequence = playSequence;
        // Native onResume may itself re-issue w() for the same row; that path wins if it arrives.
        ui.postDelayed(() -> {
            if (closed || owning() || sequence != playSequence || !isEnabled(activity)) return;
            Object aweme = token.aweme.get(); View feed = TvControls.feedPager(activity);
            if (aweme == null || feed == null || !isSelected(feed, aweme)) return;
            try {
                NativePlaybackSource source = MediaSourceResolver.nativePlayerSource(aweme, MediaSourceResolver.currentReadinessScope());
                if (source == null) { handBack(aweme); return; }
                scope = source.scope; known.put(source.id, source);
                if (!attach(feed)) { handBack(aweme); return; }
                bootAfterNative(source, token.position, token.playing);
            } catch (Exception unavailable) { handBack(aweme); }
        }, 300);
    }

    // ---------------------------------------------------------------- hand back / teardown

    /** This row cannot be played here: release ours and let the original player play it. */
    private void handBack(Object aweme) {
        long position = foreground != null && foreground.source.aweme == aweme ? foreground.position() : 0;
        try { String id = (String) NativePlaybackSource.call(aweme, "getAid"); synchronized (nativeOnly) { nativeOnly.put(id, Boolean.TRUE); } } catch (Exception ignored) {}
        teardown();
        startNative(aweme, position);
    }

    /** Settings off / fatal: original single player resumes the selected row. */
    private void handBackToNative(boolean restart) {
        NativeExoSlot owner = foreground != null ? foreground : boot;
        Object aweme = owner == null ? null : owner.source.aweme;
        long position = foreground != null ? foreground.position() : 0;
        teardown();
        if (restart && aweme != null) startNative(aweme, position);
    }

    private void startNative(Object aweme, long position) {
        if (closed || activity.isFinishing() || aweme == null) return;
        boolean wasPlaying = playing;
        ui.post(() -> {
            try {
                View feed = TvControls.feedPager(activity);
                if (feed == null || !isSelected(feed, aweme)) return;
                Class<?> type = Class.forName(MANAGER);
                Object manager = type.getField("p").get(null);
                String attach = String.valueOf(type.getField("d").get(null)); float speed = type.getField("e").getFloat(null);
                if (!wasPlaying) QualityPolicy.pauseAfterStart(aweme);
                nativeMayBeActive = true;
                type.getMethod("w", aweme.getClass(), int.class, String.class, float.class).invoke(manager, aweme, (int) Math.min(Integer.MAX_VALUE, position), attach, speed);
            } catch (Exception unavailable) { Log.w(TAG, "native restart unavailable"); }
        });
    }

    private void teardown() {
        releaseSlots();
        unveil();
        if (audio != null) audio.abandonAudioFocus(focus);
        focusHeld = false; predicted = null; known.clear();
        if (container != null && container.getParent() instanceof ViewGroup) ((ViewGroup) container.getParent()).removeView(container);
        container = null; pager = new WeakReference<>(null);
    }

    private boolean releaseSlots() {
        if (coordinator != null) { PlaybackHandoff old = coordinator; coordinator = null; old.close(); }
        boolean released = true;
        for (NativeExoSlot slot : new ArrayList<>(slots)) try { slot.release(); } catch (RuntimeException failure) { released = false; }
        prune(); boot = null; foreground = null; foregroundTicket = null; predicted = null;
        return released;
    }

    private void prune() { for (Iterator<NativeExoSlot> i = slots.iterator(); i.hasNext();) if (i.next().released()) i.remove(); }

    private void trimKnown(NativePlaybackSource keep) {
        while (known.size() > 4) {
            String eldest = known.keySet().iterator().next();
            if (eldest.equals(keep.id)) { known.remove(eldest); known.put(keep.id, keep); continue; }
            known.remove(eldest);
        }
    }

    // ---------------------------------------------------------------- views

    /** Our container sits at index 0 of the pager's FrameLayout parent, i.e. behind the pages. */
    private boolean attach(View feed) {
        if (feed == null || !(feed.getParent() instanceof FrameLayout)) return false;
        if (container != null && pager.get() == feed && container.getParent() == feed.getParent()) return true;
        if (container != null) teardown();
        FrameLayout parent = (FrameLayout) feed.getParent();
        container = new FrameLayout(activity);
        container.setTag("tv-inline-dual");
        container.setBackgroundColor(0xff000000);
        container.setClickable(false); container.setFocusable(false);
        container.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        parent.addView(container, 0, new FrameLayout.LayoutParams(-1, -1));
        pager = new WeakReference<>(feed);
        return true;
    }

    /** Make only the presented row's native video surface, cover and page backgrounds transparent. */
    private void veil(Object aweme) {
        unveil();
        View feed = pager.get(); if (feed == null) return;
        try {
            Object holder = holder(feed, aweme); if (holder == null) return;
            hide(field(holder, "t")); hide(field(holder, "mCoverView"));
            clearBackground(feed);
            if (feed instanceof ViewGroup) clearBackground(((ViewGroup) feed).getChildAt(0));
            Object item = field(holder, "R"); clearBackground(item instanceof View ? (View) item : null);
            veilGuard = () -> { for (Map.Entry<View, Float> e : veiledAlpha.entrySet()) if (e.getKey().getAlpha() != 0f) e.getKey().setAlpha(0f); return true; };
            feed.getViewTreeObserver().addOnPreDrawListener(veilGuard); veilOwner = new WeakReference<>(feed);
        } catch (Exception unavailable) { /* native views stay visible: video simply remains behind them */ }
    }
    private void hide(Object view) { if (view instanceof View) { View v = (View) view; veiledAlpha.put(v, v.getAlpha()); v.setAlpha(0f); } }
    private void clearBackground(View view) { if (view != null && view.getBackground() != null) { veiledBackground.put(view, view.getBackground()); view.setBackground(null); } }
    private void unveil() {
        View owner = veilOwner.get();
        if (owner != null && veilGuard != null && owner.getViewTreeObserver().isAlive()) owner.getViewTreeObserver().removeOnPreDrawListener(veilGuard);
        veilGuard = null; veilOwner = new WeakReference<>(null);
        for (Map.Entry<View, Float> e : veiledAlpha.entrySet()) e.getKey().setAlpha(e.getValue());
        for (Map.Entry<View, Drawable> e : veiledBackground.entrySet()) if (e.getKey().getBackground() == null) e.getKey().setBackground(e.getValue());
        veiledAlpha.clear(); veiledBackground.clear();
    }

    // ---------------------------------------------------------------- native reflection helpers

    private static boolean runtimeAvailable() {
        if (!runtimeChecked) {
            runtimeChecked = true;
            try { NativeExoEngine.verifyRuntime(); Class.forName("f.b.a.a.a.q0.e.y1.d").getField("b"); Class.forName("f.b.a.a.a.g0.a.k.c$a"); runtimeAvailable = true; }
            catch (Throwable unavailable) { runtimeAvailable = false; Log.w(TAG, "embedded Exo runtime unavailable; original player kept"); }
        }
        return runtimeAvailable;
    }

    private static List<?> rows(View feed) throws Exception {
        Object adapter = NativePlaybackSource.call(feed, "getAdapter"); if (adapter == null) return null;
        Class<?> type = Class.forName("f.b.a.a.a.d.g.n");
        if (!type.isInstance(adapter) || type.getField("b").get(adapter) != feed) return null;
        Object raw = type.getField("a").get(adapter);
        return raw instanceof List ? (List<?>) raw : null;
    }
    private static int currentItem(View feed) { try { return ((Number) NativePlaybackSource.call(feed, "getCurrentItem")).intValue(); } catch (Exception e) { return -1; } }
    private static int itemCount(View feed) { try { List<?> rows = rows(feed); return rows == null ? 0 : rows.size(); } catch (Exception e) { return 0; } }
    private static boolean isSelected(View feed, Object aweme) {
        try { List<?> rows = rows(feed); int index = currentItem(feed); return rows != null && index >= 0 && index < rows.size() && rows.get(index) == aweme; }
        catch (Exception e) { return false; }
    }
    private static Object holder(View feed, Object aweme) throws Exception {
        if (!(feed instanceof ViewGroup)) return null;
        View recycler = ((ViewGroup) feed).getChildAt(0); if (!(recycler instanceof ViewGroup)) return null;
        ViewGroup pages = (ViewGroup) recycler;
        java.lang.reflect.Method lookup = recycler.getClass().getMethod("getChildViewHolder", View.class);
        for (int i = 0; i < pages.getChildCount(); i++) {
            Object holder = lookup.invoke(recycler, pages.getChildAt(i));
            if (holder == null) continue;
            try { if (holder.getClass().getMethod("v").invoke(holder) == aweme) return holder; }
            catch (NoSuchMethodException other) { /* not a video page */ }
        }
        return null;
    }
    /** TextureView pages only: a SurfaceView would punch through the container behind it. */
    private static boolean textureHolder(View feed, Object aweme) {
        try {
            Object holder = holder(feed, aweme); if (holder == null) return false;
            Object texture = field(holder, "t"), surface = field(holder, "p");
            if (!(texture instanceof TextureView)) return false;
            return !(surface instanceof View) || ((View) surface).getVisibility() != View.VISIBLE;
        } catch (Exception e) { return false; }
    }
    private static Object field(Object object, String name) throws Exception {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try { return type.getField(name).get(object); } catch (NoSuchFieldException absent) { /* parent */ }
        }
        return null;
    }

    /** Device-declared hardware AVC concurrency for both adjacent sources; cached per format pair. */
    private static boolean dual(NativePlaybackSource a, NativePlaybackSource b) {
        if (Build.VERSION.SDK_INT < 23 || !a.avc || !b.avc || a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0 || a.fps <= 0 || b.fps <= 0) return false;
        String key = a.width + "x" + a.height + "@" + a.fps + "/" + b.width + "x" + b.height + "@" + b.fps;
        Boolean cached = capability.get(key); if (cached != null) return cached;
        boolean result = false;
        try {
            for (MediaCodecInfo codec : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                String name = codec.getName().toLowerCase(Locale.ROOT);
                if (codec.isEncoder() || name.startsWith("omx.google.") || name.startsWith("c2.android.") || Build.VERSION.SDK_INT >= 29 && (!codec.isHardwareAccelerated() || codec.isSoftwareOnly())) continue;
                for (String mime : codec.getSupportedTypes()) if ("video/avc".equals(mime)) {
                    MediaCodecInfo.CodecCapabilities c = codec.getCapabilitiesForType(mime);
                    if (c.getMaxSupportedInstances() >= 2 && c.getVideoCapabilities().areSizeAndRateSupported(a.width, a.height, a.fps) && c.getVideoCapabilities().areSizeAndRateSupported(b.width, b.height, b.fps)) result = true;
                }
                if (result) break;
            }
        } catch (RuntimeException unavailable) { result = false; }
        capability.put(key, result);
        return result;
    }
}
