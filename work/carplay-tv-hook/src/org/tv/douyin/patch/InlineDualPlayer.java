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
import java.lang.reflect.Method;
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
    /** Item layout 0x7f0d0062 "m0": FeedGroundBlurCoverPresenter's blurred origin cover for videos
     * narrower than the page. It sits BELOW the native TextureView but ABOVE our container, so on a
     * page we present it would cover our whole frame (audio only, stale blurred cover). */
    private static final int NATIVE_BLUR_COVER = 0x7f0a0217;
    private final Map<View, WeakReference<View>> blurCovers = new WeakHashMap<>();
    private static final Map<Activity, InlineDualPlayer> players = new WeakHashMap<>();
    private static final Map<String, Boolean> capability = new HashMap<>();
    private static WeakReference<Activity> resumed = new WeakReference<>(null);
    private static boolean installed, runtimeChecked, runtimeAvailable, nativeMayBeActive = true;
    private static Boolean enabled;

    private final Activity activity;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ArrayList<NativeExoSlot> slots = new ArrayList<>();
    private final LinkedHashMap<String, NativePlaybackSource> known = new LinkedHashMap<>();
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
    /** Shown instead of handing a feed row back to the original player. */
    private WeakReference<Object> failedAweme = new WeakReference<>(null);
    private String failure;
    private static volatile String lastReason = "尚未起播";
    /** Last automatic retry per row (uptime): a second failure within {@link #RETRY_WINDOW_MS} shows
     * the failure pill instead of rebuilding again (no endless jump-back-to-first-frame loop). */
    private final HashMap<String, Long> retries = new HashMap<>();
    private static final long RETRY_WINDOW_MS = 20000;
    private android.widget.TextView status;
    /** Native views made transparent because one of our slots shows that page's video. */
    private final Map<View, Float> veiled = new HashMap<>();
    private ViewTreeObserver.OnPreDrawListener frameGuard;
    private WeakReference<View> guardOwner = new WeakReference<>(null);
    /** Navigation target that waits until its page finished sliding in before the handoff. */
    private NativePlaybackSource pendingSource;
    private boolean pendingPlaying;
    private Ticket nativeUiTicket;
    /** Last navigation direction: the single spare decoder prewarms that neighbour. */
    private int direction = 1;

    private static final class Resume {
        final WeakReference<Object> aweme; final long position; final boolean playing;
        Resume(Object aweme, long position, boolean playing) { this.aweme = new WeakReference<>(aweme); this.position = position; this.playing = playing; }
    }

    /** GAIN: audible again. Transient loss: silent until GAIN returns. Permanent loss (another app,
     * or the original player of this app, e.g. 短剧/直播): silent now, and the focus is no longer held,
     * so the next explicit play (new row, OK) asks for it again instead of staying mute for good. */
    private final AudioManager.OnAudioFocusChangeListener focus = change -> ui.post(() -> {
        if (closed) return;
        if (change == AudioManager.AUDIOFOCUS_GAIN) { focusAllowed = true; focusHeld = true; }
        else if (change == AudioManager.AUDIOFOCUS_LOSS) { focusAllowed = false; focusHeld = false; }
        else focusAllowed = false;
        if (coordinator != null) coordinator.setAudioAllowed(focusAllowed);
    });
    /** An explicit play: a lost focus is asked for again (grantAudio requests it). */
    private void rearmFocus() {
        if (focusHeld || focusAllowed) return;
        focusAllowed = true;
        if (coordinator != null) coordinator.setAudioAllowed(true);
    }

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
        QualityPolicy.applyCurrentQuality();
    }

    static boolean owns(Activity activity) { InlineDualPlayer p = players.get(activity); return p != null && p.owning(); }

    /** Release decoders before the hosting page is destroyed; never resumes on its own. */
    static void release(Activity activity) {
        InlineDualPlayer player = players.remove(activity);
        if (player != null) { player.closed = true; player.teardown(); }
    }

    private boolean owning() {
        if (closed) return false;
        if (foreground != null || boot != null) return true;
        Object failed = failedAweme.get(); View feed = pager.get();
        return failed != null && feed != null && feed.isShown() && current(feed, failed);
    }
    /** Short reason the selected row is not (yet) shown by the dual player; HUD diagnostics only. */
    static String reason() { return lastReason; }

    private Object tintSource;
    private int tintValue = TvStyle.DEFAULT_TINT;

    /**
     * v5 sheet tint from the foreground slot's 32×32 ambient frame (NativeExoSlot.background()),
     * {@link TvStyle#DEFAULT_TINT} when this Activity's dual player shows nothing. Main thread.
     */
    static int frameTint(Activity activity) {
        InlineDualPlayer p = activity == null ? null : players.get(activity);
        NativeExoSlot slot = p == null || p.closed ? null : p.foreground;
        Object frame = slot == null ? null : slot.background();
        if (!(frame instanceof android.graphics.Bitmap)) return TvStyle.DEFAULT_TINT;
        if (frame != p.tintSource) { p.tintSource = frame; p.tintValue = TvStyle.tintFrom((android.graphics.Bitmap) frame); }
        return p.tintValue;
    }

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
                // 短剧 (ImmersiveVideoActivity) keeps the original player from the start: its pages carry
                // no cover, a SurfaceView twin and the native episode panel, none of which the dual
                // player models. Not a fallback: that Activity is simply never taken over.
                if (activity != null && !activity.isFinishing() && isEnabled(activity) && !TvActivities.isTheater(activity)) {
                    InlineDualPlayer player = players.get(activity);
                    if (player == null || player.closed) { player = new InlineDualPlayer(activity); players.put(activity, player); }
                    accepted = player.interceptPlay(aweme, position, attach, speed);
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

    /** Main thread, inside native w(). Every short-video page row is owned here; nothing is handed
     * back to the original player. Only plays that do not belong to a pager page (live, ads) pass. */
    private boolean interceptPlay(Object aweme, int position, String attach, float speed) throws RuntimeException {
        String id;
        try { id = (String) NativePlaybackSource.call(aweme, "getAid"); } catch (Exception e) { return false; }
        if (id == null || id.isEmpty()) return false;
        View feed = findFeed(activity, aweme);
        if (feed == null) { lastReason = "不是短视频页面"; return false; }
        String problem = null;
        NativePlaybackSource source = null;
        long readiness = MediaSourceResolver.currentReadinessScope();
        if (!runtimeAvailable()) problem = "内置 Exo 内核不可用";
        else if (!(feed.getParent() instanceof FrameLayout)) problem = "页面结构不支持";
        else {
            source = known.get(id);
            if (source == null || source.aweme != aweme || source.scope != readiness) source = resolve(aweme, readiness);
            if (source == null) problem = sourceProblem(aweme);
        }
        // Mirror native w() bookkeeping (o.b/c/d/e) without starting the native decoder.
        try {
            Class<?> type = Class.forName(MANAGER);
            type.getField("b").set(null, aweme); type.getField("c").set(null, id);
            type.getField("d").set(null, attach); type.getField("e").setFloat(null, speed);
        } catch (ReflectiveOperationException unavailable) { problem = problem == null ? "原播放管理器不兼容" : problem; }
        boolean play = !QualityPolicy.consumePendingPause(aweme);
        if (play) rearmFocus();
        long start = Math.max(0, position);
        Resume token = resume;
        if (token != null && token.aweme.get() == aweme) { start = Math.max(start, token.position); play = play && token.playing; }
        resume = null;
        final NativePlaybackSource chosen = source; final View host = feed; final long sequence = ++playSequence;
        final long at = start; final boolean resumePlaying = play; final String reason = problem;
        scope = readiness;
        ui.post(() -> {
            if (closed || sequence != playSequence) return;
            if (reason != null) { if (attach(host)) showFailure(aweme, reason); else toast(reason); return; }
            play(host, chosen, at, resumePlaying);
        });
        return true;
    }

    private static NativePlaybackSource resolve(Object aweme, long readiness) {
        try { return MediaSourceResolver.nativePlayerSource(aweme, readiness); } catch (Exception unavailable) { return null; }
    }
    private static String sourceProblem(Object aweme) {
        if (MediaSourceResolver.restrictedForPlayer(aweme)) return "该作品当前不可播放";
        try {
            Object video = NativePlaybackSource.call(aweme, "getVideo"); if (video == null) return "没有视频信息";
            Object address = NativePlaybackSource.call(video, "getProperPlayAddr"); if (address == null) return "没有播放地址";
            Object type = NativePlaybackSource.call(address, "getSourceType");
            if (!"URL_MP4".equals(String.valueOf(type))) return "格式 " + type + " 暂不支持";
        } catch (Exception unavailable) { return "播放源读取失败"; }
        return "播放源暂不可用";
    }

    private void onNativeStop(String id) {
        if (closed || !owning()) return;
        final long sequence = playSequence;
        // Page switches stop the old row then play the new one; only a stop NOT followed by a play
        // (tab/grid/detail/background) releases our decoders.
        ui.postDelayed(() -> {
            if (closed || sequence != playSequence || !owning()) return;
            View feed = pager.get();
            NativeExoSlot owner = foreground != null ? foreground : boot;
            if (feed != null && owner != null && feed.isShown() && current(feed, owner.source.aweme)) return;
            Log.i(TAG, "native_stop_release");
            teardown();
        }, 400);
    }

    // ---------------------------------------------------------------- playback flow

    private void play(View host, NativePlaybackSource source, long position, boolean play) {
        if (!attach(host)) { toast("页面结构不支持双播放器"); return; }
        clearFailure();
        known.put(source.id, source); trimKnown(source);
        NativeExoSlot owner = foreground != null ? foreground : boot;
        if (owner != null && owner.source.id.equals(source.id)) {
            // The original code re-issues play for the row on screen (resume, focus, retries with a
            // backup CDN URL…): keep the running stream. Only a changed quality setting rebuilds it.
            if (owner.source.quality != source.quality && !owner.source.url.equals(source.url)) { bootAfterNative(source, position, play); return; }
            if (owner.source.aweme != source.aweme) owner.source.aweme = source.aweme; // same row, new native object
            playing = play; if (coordinator != null) coordinator.setPlaying(playing);
            return;
        }
        if (coordinator != null && foreground != null && position <= 250) {
            playing = play;
            int from = indexOf(host, foreground.source.aweme), to = indexOf(host, source.aweme);
            if (from >= 0 && to >= 0 && from != to) direction = to > from ? 1 : -1;
            if (!settled(source.aweme)) { pendingSource = source; pendingPlaying = play; return; } // hand over when the slide lands
            pendingSource = null;
            handOver(source, play);
            return;
        }
        bootAfterNative(source, position, play);
    }

    private void bootAfterNative(NativePlaybackSource source, long position, boolean play) {
        if (!releaseSlots()) Log.w(TAG, "previous release reported failure; continuing");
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
        if (closed || container == null || activity.isFinishing()) return;
        try {
            source.requireCurrent();
            source.startPositionMs = position;
            boot = new NativeExoSlot(activity, container, source, null, this); slots.add(boot);
            bootDeadline = SystemClock.uptimeMillis() + 8000;
            boot.prepare();
            startTicking();
            Log.i(TAG, "boot positionMs=" + position);
        } catch (Exception unavailable) { retryOrFail(source.aweme, "解码器创建失败"); }
    }

    @Override public void ready(NativeExoSlot slot, long frame) {
        if (closed || !slots.contains(slot) || slot.released()) return;
        try { slot.source.requireCurrent(); }
        catch (Exception stale) {
            if (slot == boot || coordinator == null || slot.ticket == null) { failed(slot); return; }
            coordinator.unavailable(slot.ticket, Failure.UNSUPPORTED); // stale prewarm: drop it, keep prewarming
            return;
        }
        if (slot == boot) {
            boot = null; foreground = slot; slot.source.startPositionMs = 0; serial = false;
            clearFailure(); lastReason = "";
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
        if (slot == boot || slot == foreground) { Log.w(TAG, "foreground_failed"); retryOrFail(slot.source.aweme, "解码失败"); return; }
        serial = true;
        if (coordinator != null) coordinator.unavailable(slot.ticket, Failure.RESOURCE_LIMIT);
    }

    @Override public void completed(NativeExoSlot slot) {
        if (closed || slot != foreground || coordinator == null || !coordinator.ownsForeground(foregroundTicket)) return;
        try {
            View feed = pager.get();
            if (feed != null && AutoAdvance.isEnabled(activity) && !AutoAdvance.isInteractionBlocked()) {
                int index = currentItem(feed), count = itemCount(feed);
                if (index >= 0 && index + 1 < count && TransitionPolicy.movePager(feed, index + 1)) return;
            }
            slot.seekTo(0); coordinator.setPlaying(playing);
        } catch (RuntimeException unavailable) { slot.seekTo(0); }
    }

    private final Runnable tick = new Runnable() { public void run() {
        if (closed || !owning()) { ticking = false; return; }
        if (boot != null && SystemClock.uptimeMillis() > bootDeadline) { Log.w(TAG, "boot_timeout"); ticking = false; retryOrFail(boot.source.aweme, "8 秒内没有出画面"); return; }
        NativeExoSlot owner = foreground != null ? foreground : boot;
        if (owner == null) { ticking = false; return; } // failure pill shown: nothing to tick until a retry boots
        // Never restart a stream that plays just because the readiness scope moved on; only a
        // restriction (e.g. teen mode) stops it. Real failures arrive as player errors.
        try { owner.source.requireStreamable(); } catch (Exception restricted) { ticking = false; retryOrFail(owner.source.aweme, "该作品当前不可播放"); return; }
        if (foreground != null) foreground.refit();
        handOverIfSettled();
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
        scope = MediaSourceResolver.currentReadinessScope(); // a moved scope must not stop prewarming
        prune(); if (slots.size() >= 2) return; // an old decoder is still stopping; never run three
        try {
            List<?> rows = rows(feed); int index = currentItem(feed);
            int target = index + direction;
            if (rows == null || index < 0 || index >= rows.size() || rows.get(index) != foreground.source.aweme || target < 0 || target >= rows.size()) return;
            Object next = rows.get(target);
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
        // The playing foreground only has to stay playable (it survives scope moves); the target
        // must belong to the current scope.
        try { a.requireStreamable(); b.requireCurrent(); } catch (Exception stale) { return false; }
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
        layoutFrame();
        nativeUi(foreground.source.aweme, playing);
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
        ui.post(() -> {
            if (closed) return;
            NativeExoSlot owner = foreground != null ? foreground : boot;
            if (owner != null) retryOrFail(owner.source.aweme, "播放器状态异常"); else teardown();
        });
    }

    private void recordForeground() {
        if (coordinator != null && foregroundTicket != recordedTicket && coordinator.ownsForeground(foregroundTicket)) {
            recordedTicket = foregroundTicket; WatchHistory.record(foreground.source.aweme);
            try { MediaSourceResolver.noteForeground(foreground.source.aweme); } catch (Throwable ignored) {}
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
        @Override public boolean pause() {
            InlineDualPlayer p = p(); if (p == null || (p.foreground == null && p.boot == null) || !p.playing) return false;
            p.playing = false; if (p.coordinator != null) p.coordinator.setPlaying(false);
            if (p.foreground != null) { p.nativeUiTicket = null; p.nativeUi(p.foreground.source.aweme, false); }
            return true;
        }
        @Override public boolean toggle() {
            InlineDualPlayer p = p(); if (p == null) return false;
            if (p.foreground == null && p.boot == null) { p.retryFailed(); return true; } // 确定键重试
            // Silenced by a focus loss while "playing": OK resumes (asks for focus again), never pauses.
            if (p.playing && !p.focusAllowed) { p.rearmFocus(); return true; }
            p.playing = !p.playing; if (p.coordinator != null) p.coordinator.setPlaying(p.playing);
            if (p.playing) p.rearmFocus();
            if (p.foreground != null) { p.nativeUiTicket = null; p.nativeUi(p.foreground.source.aweme, p.playing); }
            return true;
        }
        @Override public boolean seekBy(int delta) { InlineDualPlayer p = p(); if (p == null || p.foreground == null) return false; p.foreground.seek(delta); return true; }
        @Override public boolean seekTo(int millis) { InlineDualPlayer p = p(); if (p == null || p.foreground == null) return false; p.foreground.seekTo(millis); return true; }
        @Override public boolean reloadQuality() {
            InlineDualPlayer p = p(); if (p == null) return false;
            NativeExoSlot owner = p.foreground != null ? p.foreground : p.boot;
            if (owner == null) { p.retryFailed(); return true; } // failure pill shown: retry at the new quality
            Object aweme = owner.source.aweme;
            if (QualityPolicy.getQuality(null) == QualityPolicy.AUTO) {
                // Back to 自动: forget forced Bitrate selections, or native keeps returning them.
                try { QualityPolicy.clearAutomaticSelection(aweme); } catch (Exception ignored) {}
                for (NativePlaybackSource s : p.known.values()) { try { QualityPolicy.clearAutomaticSelection(s.aweme); } catch (Exception ignored) {} }
            } long position = p.foreground != null ? p.foreground.position() : owner.source.startPositionMs;
            try {
                MediaSourceResolver.invalidateWindow();
                NativePlaybackSource source = MediaSourceResolver.nativePlayerSource(aweme, MediaSourceResolver.currentReadinessScope());
                if (source == null) { p.showFailure(aweme, sourceProblem(aweme)); return true; }
                p.scope = source.scope; p.known.clear(); p.known.put(source.id, source);
                p.bootAfterNative(source, position, p.playing);
                return true;
            } catch (Exception unavailable) { p.showFailure(aweme, "画质切换失败"); return true; }
        }
        @Override public String technicalInfo() {
            InlineDualPlayer p = p(); NativeExoSlot slot = p == null ? null : p.foreground;
            String size = slot != null && slot.videoWidth() > 0 ? slot.videoWidth() + "×" + slot.videoHeight() : "—";
            QualityPolicy.SelectionDiagnostics d = slot == null ? null : QualityPolicy.diagnosticsFor(slot.source.video);
            QualityPolicy.SourceInfo info = d == null ? null : d.selected;
            String fps = info != null && info.fps > 0 ? info.fps + " fps" : "— fps";
            String bits = info != null && info.bitsPerSecond > 0 ? String.format(Locale.ROOT, "%.1f Mbps", info.bitsPerSecond / 1000000d) : "— Mbps";
            if (slot == null) return "双播放器 · " + (p == null || p.failure == null ? "准备中" : p.failure);
            return size + " · 源 " + fps + " · " + bits + " · 双播放器";
        }
        @Override public QualityPolicy.LiveStats liveStats() {
            InlineDualPlayer p = p(); NativeExoSlot slot = p == null ? null : p.foreground;
            if (slot == null) return null;
            NativeExoEngine.Stats s = slot.stats();
            QualityPolicy.SelectionDiagnostics d = QualityPolicy.diagnosticsFor(slot.source.video);
            QualityPolicy.SourceInfo info = d == null ? null : d.selected;
            Object address = slot.source.address;
            int width = slot.videoWidth() > 0 ? slot.videoWidth() : s != null ? s.width : 0;
            int height = slot.videoHeight() > 0 ? slot.videoHeight() : s != null ? s.height : 0;
            // Bitrate: the stream's own header when it has one, else the declared bitrate of the very
            // address this slot plays (set on it at selection), else the selection record.
            int bits = s != null && s.bitrate > 0 ? s.bitrate : 0;
            if (bits <= 0) { Object declared = quietly(address, "getBitrate"); if (declared instanceof Number) bits = ((Number) declared).intValue(); }
            if (bits <= 0 && info != null) bits = info.bitsPerSecond;
            // Frame rate: frames really rendered per second while playing; otherwise the stream's rate.
            float measured = slot.measuredFps();
            float fps = p.playing && measured >= 1f ? Math.round(measured) : s != null && s.frameRate > 0 ? s.frameRate : info != null ? info.fps : 0;
            Object hevc = quietly(address, "isH265");
            String codec = QualityPolicy.codecName(s == null ? null : s.mime, Boolean.TRUE.equals(hevc) || info != null && info.hevc);
            String origin = (QualityPolicy.isSupplementAddress(address) ? "补源" : "原生源") + " · 双播放器";
            return new QualityPolicy.LiveStats(width, height, bits, fps, codec, origin, s == null ? 0 : s.dropped);
        }
    };

    private static Object quietly(Object target, String getter) {
        try { return target == null ? null : NativePlaybackSource.call(target, getter); } catch (Exception unavailable) { return null; }
    }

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
        if (closed) return;
        // Even while nothing is owned yet (retry gap, boot posted after native stop), pending work
        // must never start a decoder behind the next Activity.
        if (!owning()) { ++epoch; ++playSequence; if (container != null) teardown(); return; }
        NativeExoSlot owner = foreground != null ? foreground : boot;
        if (owner == null) { // failure pill: keep the row so resume re-resolves it, free the container/audio focus
            Object failed = failedAweme.get();
            resume = failed == null ? null : new Resume(failed, 0, playing);
            playSequence++; teardown(); return;
        }
        long position = foreground != null ? foreground.position() : owner.source.startPositionMs;
        resume = new Resume(owner.source.aweme, position, playing);
        playSequence++; teardown();
    }

    private void onHostResumed() {
        final Resume token = resume;
        if (closed || token == null) return;
        final long sequence = playSequence;
        // Native fragment onResume may itself re-issue w() for the same row (after this callback):
        // that path consumes the token (position + paused state); otherwise we boot it ourselves.
        ui.postDelayed(() -> {
            if (resume != token) return;
            resume = null;
            if (closed || owning() || sequence != playSequence || !isEnabled(activity)) return;
            Object aweme = token.aweme.get(); View feed = aweme == null ? null : findFeed(activity, aweme);
            if (aweme == null || feed == null) return;
            if (!attach(feed)) return;
            NativePlaybackSource source = resolve(aweme, MediaSourceResolver.currentReadinessScope());
            if (source == null) { showFailure(aweme, sourceProblem(aweme)); return; }
            scope = source.scope; known.put(source.id, source);
            bootAfterNative(source, token.position, token.playing);
        }, 300);
    }

    // ---------------------------------------------------------------- hand back / teardown

    /** One automatic retry with a freshly resolved source, then a visible failure. Never native. */
    private void retryOrFail(Object aweme, String reason) {
        long position = foreground != null && foreground.source.aweme == aweme ? foreground.position() : 0;
        String id; try { id = (String) NativePlaybackSource.call(aweme, "getAid"); } catch (Exception e) { id = ""; }
        long now = SystemClock.uptimeMillis();
        Long last = retries.get(id);
        // CDN failover: the URL that failed is remembered for this Video/quality, so re-resolving
        // promotes the next server-issued host instead of retrying the same one.
        NativeExoSlot failing = foreground != null && foreground.source.aweme == aweme ? foreground : boot != null && boot.source.aweme == aweme ? boot : null;
        if (failing != null) { try { QualityPolicy.rememberFailedUrls(failing.source.video, failing.source.quality, java.util.Collections.singleton(failing.source.url)); } catch (Throwable ignored) {} }
        releaseSlots();
        if (last != null && now - last < RETRY_WINDOW_MS) { showFailure(aweme, reason); return; }
        retries.put(id, now);
        lastReason = reason + "，重试中";
        final long generation = ++epoch; final long at = position;
        // A row that was sliding in when the old one failed is what is on screen now: play that.
        final NativePlaybackSource landing = pendingSource; pendingSource = null;
        ui.postDelayed(() -> {
            if (closed || epoch != generation) return;
            Object row = aweme; long start = at;
            View feed = findFeed(activity, aweme);
            if (feed == null && landing != null) { row = landing.aweme; start = 0; feed = findFeed(activity, row); }
            if (feed == null || !attach(feed)) return;
            NativePlaybackSource source = resolve(row, MediaSourceResolver.currentReadinessScope());
            if (source == null) { showFailure(row, sourceProblem(row)); return; }
            scope = source.scope; known.clear(); known.put(source.id, source);
            bootAfterNative(source, start, playing);
        }, 300);
    }

    private void showFailure(Object aweme, String reason) {
        releaseSlots(); unveil();
        failedAweme = new WeakReference<>(aweme); failure = reason; lastReason = reason;
        Log.w(TAG, "failure " + reason);
        if (container != null) {
            if (status == null) {
                // v5 pill: 62% dark glass, hairline, 28px white text (TvStyle tokens), centred.
                status = TvStyle.text(activity, "", 28, TvStyle.INK, false);
                status.setGravity(android.view.Gravity.CENTER);
                android.graphics.drawable.GradientDrawable bg = TvStyle.round(activity, 0x9e141720, 28);
                bg.setStroke(Math.max(1, TvStyle.px(activity, 1.5f)), 0x1fffffff);
                status.setBackground(bg);
                status.setPadding(TvStyle.px(activity, 36), TvStyle.px(activity, 20), TvStyle.px(activity, 36), TvStyle.px(activity, 20));
            }
            if (status.getParent() != container) { if (status.getParent() instanceof ViewGroup) ((ViewGroup) status.getParent()).removeView(status); container.addView(status, new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER)); }
            status.setText("双播放器无法播放：" + reason + "\n按确定重试，上下键切换"); status.setVisibility(View.VISIBLE); status.bringToFront();
        }
        toast("双播放器无法播放：" + reason);
    }
    private void clearFailure() { failedAweme = new WeakReference<>(null); failure = null; if (status != null) status.setVisibility(View.GONE); }
    private void retryFailed() {
        Object aweme = failedAweme.get(); if (aweme == null) return;
        try { retries.remove((String) NativePlaybackSource.call(aweme, "getAid")); } catch (Exception ignored) {}
        clearFailure(); retryOrFail(aweme, "重试");
    }
    /** v5 top hint pill of the hosting TvControls (never an Android Toast). */
    private void toast(String text) { try { TvControls.hint(activity, text); } catch (RuntimeException ignored) {} }

    /** Settings off / fatal: original single player resumes the selected row. */
    private void handBackToNative(boolean restart) {
        NativeExoSlot owner = foreground != null ? foreground : boot;
        Object aweme = owner == null ? null : owner.source.aweme;
        long position = foreground != null ? foreground.position() : 0;
        teardown(); clearFailure();
        if (restart && aweme != null) startNative(aweme, position);
    }

    private void startNative(Object aweme, long position) {
        if (closed || activity.isFinishing() || aweme == null) return;
        boolean wasPlaying = playing;
        ui.post(() -> {
            try {
                View feed = findFeed(activity, aweme);
                if (feed == null) return;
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
        removeGuard(); pendingSource = null;
        unveil();
        if (audio != null) audio.abandonAudioFocus(focus);
        focusHeld = false; focusAllowed = true; predicted = null; known.clear();
        ++epoch; ++playSequence; // pending boot / retry / fallback / resume work is void from here
        if (container != null && container.getParent() instanceof ViewGroup) ((ViewGroup) container.getParent()).removeView(container);
        container = null; status = null; pager = new WeakReference<>(null);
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

    /** Our container sits directly ABOVE the pager in its FrameLayout parent: each slot scene covers
     * its native page completely (only the native cover shows through the video hole until our first
     * frame), so no native view of a page we play can ever be seen in front of our video. */
    private boolean attach(View feed) {
        if (feed == null || !(feed.getParent() instanceof FrameLayout)) return false;
        if (container != null && pager.get() == feed && container.getParent() == feed.getParent()) return true;
        if (container != null) teardown();
        FrameLayout parent = (FrameLayout) feed.getParent();
        container = new FrameLayout(activity);
        container.setTag("carplay-tv-overlay"); // ours: every native-tree walk skips it
        container.setClickable(false); container.setFocusable(false);
        container.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        parent.addView(container, parent.indexOfChild(feed) + 1, new FrameLayout.LayoutParams(-1, -1));
        pager = new WeakReference<>(feed);
        installGuard(feed);
        return true;
    }

    /** Runs before every frame while attached: each slot's video follows its page's actual position
     * (so the outgoing video slides out playing and the prewarmed first frame slides in), and only
     * pages whose video we really show have their native surface/cover made transparent. */
    private void installGuard(View feed) {
        removeGuard();
        frameGuard = () -> { layoutFrame(); return true; };
        guardObserver = feed.getViewTreeObserver();
        guardObserver.addOnPreDrawListener(frameGuard); guardOwner = new WeakReference<>(feed);
    }
    /** Removed from the observer it was added to: a detached feed returns a new floating observer. */
    private void removeGuard() {
        View owner = guardOwner.get();
        if (frameGuard != null) {
            if (guardObserver != null && guardObserver.isAlive()) guardObserver.removeOnPreDrawListener(frameGuard);
            if (owner != null && owner.getViewTreeObserver().isAlive()) owner.getViewTreeObserver().removeOnPreDrawListener(frameGuard);
        }
        frameGuard = null; guardObserver = null; guardOwner = new WeakReference<>(null);
    }
    private ViewTreeObserver guardObserver;
    /**
     * Before every frame while attached. Each slot scene (above the pager) follows its page's actual
     * position, so the outgoing video slides out playing and a held first frame slides in. The scene
     * is an opaque ambience with a hole: the native cover shows through it at exactly the video's
     * geometry (PlaybackLayout sizes cover and video alike) until our first frame is drawn on top of
     * it in the same place — no gap, stretch or flash, and nothing else of the native page shows.
     * Native media views that would only ever show stale or decorative pixels through that hole (the
     * page TextureView and the ambient blur cover m0) are transparent on every video page.
     */
    private void layoutFrame() {
        View feed = pager.get(); if (closed || feed == null || container == null) return;
        HashSet<View> wanted = new HashSet<>();
        for (NativeExoSlot slot : slots) {
            if (slot.released()) continue;
            View page = null; Object holder = null;
            try { holder = holder(feed, slot.source.aweme); Object item = holder == null ? null : field(holder, "R"); page = item instanceof View ? (View) item : null; } catch (Exception ignored) {}
            boolean laidOut = page != null && page.getParent() != null;
            float y = laidOut ? page.getTop() + page.getTranslationY() : 0;
            if (slot != foreground && !laidOut && foreground != null && foreground.scene.getParent() == container
                    && container.indexOfChild(slot.scene) > container.indexOfChild(foreground.scene)) foreground.scene.bringToFront();
            if (slot.scene.getTranslationY() != y) slot.scene.setTranslationY(y);
            // Not laid out: drawn (latches its first frame) but invisible under the foreground.
            slot.park(!laidOut && (slot != foreground || !current(feed, slot.source.aweme)));
            if (holder == null) { slot.coverHole(null); continue; }
            try {
                Object cover = field(holder, "mCoverView");
                slot.decorate(cover instanceof View ? (View) cover : null);
                slot.coverHole(laidOut && cover instanceof View ? rectIn((View) cover, page) : null);
            } catch (Exception ignored) {}
        }
        if (feed instanceof ViewGroup && ((ViewGroup) feed).getChildAt(0) instanceof ViewGroup) {
            ViewGroup pages = (ViewGroup) ((ViewGroup) feed).getChildAt(0);
            for (int i = 0; i < pages.getChildCount(); i++) {
                View page = pages.getChildAt(i);
                try {
                    Object holder = childHolder(pages, page);
                    if (holder == null || field(holder, "mCoverView") == null) continue; // not a video page
                    Object texture = field(holder, "t");
                    if (texture instanceof View) wanted.add((View) texture);
                    View blur = blurCover(page);
                    if (blur != null) wanted.add(blur);
                } catch (Exception ignored) {}
            }
        }
        for (Iterator<Map.Entry<View, Float>> i = veiled.entrySet().iterator(); i.hasNext();) {
            Map.Entry<View, Float> e = i.next();
            if (!wanted.contains(e.getKey())) { e.getKey().setAlpha(e.getValue()); i.remove(); }
        }
        for (View v : wanted) { if (!veiled.containsKey(v)) veiled.put(v, v.getAlpha() == 0f ? 1f : v.getAlpha()); if (v.getAlpha() != 0f) v.setAlpha(0f); }
        handOverIfSettled();
    }
    /** {@code view}'s bounds in {@code page} coordinates (layout positions, no transforms); null if
     * not a laid-out descendant. */
    private static android.graphics.Rect rectIn(View view, View page) {
        if (view.getWidth() <= 0 || view.getHeight() <= 0 || view.getVisibility() == View.GONE) return null;
        int x = 0, y = 0;
        View v = view;
        while (v != page) {
            x += v.getLeft(); y += v.getTop();
            ViewParent p = v.getParent();
            if (!(p instanceof View)) return null;
            v = (View) p;
            if (v != page) { x -= v.getScrollX(); y -= v.getScrollY(); }
        }
        return new android.graphics.Rect(x, y, x + view.getWidth(), y + view.getHeight());
    }
    private static Method childHolderMethod;
    private static Object childHolder(ViewGroup recycler, View child) throws Exception {
        Method m = childHolderMethod;
        if (m == null || m.getDeclaringClass() != recycler.getClass() && !m.getDeclaringClass().isInstance(recycler)) { m = recycler.getClass().getMethod("getChildViewHolder", View.class); childHolderMethod = m; }
        return m.invoke(recycler, child);
    }
    /** The page's native ambient blur view (cached per recycled page view), or null. */
    private View blurCover(View page) {
        if (page == null) return null;
        WeakReference<View> cached = blurCovers.get(page);
        if (cached == null) {
            View found = page.findViewById(NATIVE_BLUR_COVER);
            // Weak value: the child references its page (the key) through mParent.
            cached = new WeakReference<>(found != null && found != page && found.getClass().getName().endsWith("RemoteImageView") ? found : null);
            blurCovers.put(page, cached);
        }
        return cached.get();
    }
    private void clearBackground(View view) { if (view != null && view.getBackground() != null) { veiledBackground.put(view, view.getBackground()); view.setBackground(null); } }
    private void unveil() {
        for (Map.Entry<View, Float> e : veiled.entrySet()) e.getKey().setAlpha(e.getValue());
        for (Map.Entry<View, Drawable> e : veiledBackground.entrySet()) if (e.getKey().getBackground() == null) e.getKey().setBackground(e.getValue());
        veiled.clear(); veiledBackground.clear();
    }
    /** Page fully landed (no slide offset): the moment Douyin hands playback to the new video. */
    private boolean settled(Object aweme) {
        View feed = pager.get(); if (feed == null) return true;
        try {
            Object holder = holder(feed, aweme); Object item = holder == null ? null : field(holder, "R");
            if (!(item instanceof View)) return false;
            View page = (View) item; return Math.abs(page.getTop() + page.getTranslationY()) < 1f;
        } catch (Exception e) { return true; }
    }
    private void handOverIfSettled() {
        NativePlaybackSource target = pendingSource;
        if (target == null || closed || coordinator == null || foreground == null || !settled(target.aweme)) return;
        pendingSource = null;
        View feed = pager.get();
        if (feed == null || !current(feed, target.aweme)) return; // user moved on again; newer play wins
        boolean play = pendingPlaying;
        ui.post(() -> handOver(target, play));
    }
    /**
     * The user has landed on {@code target}. Prepared (first frame held): the seamless handoff, at
     * once. Not prepared yet: never keep the old video running behind the new page and never throw a
     * half-prepared decoder away — the in-flight prewarm becomes the boot player and starts the
     * moment it has a frame; with nothing in flight the row boots right now (no wait-then-restart).
     */
    private void handOver(NativePlaybackSource target, boolean play) {
        if (closed || coordinator == null) return;
        playing = play;
        for (NativeExoSlot slot : slots) if (slot.source.aweme == target.aweme && slot.holdingFrame()) {
            Result result = coordinator.request(item(target));
            Log.i(TAG, "handover request result=" + result);
            return;
        }
        PlaybackHandoff.Player kept = coordinator.takeWarm(item(target));
        if (kept instanceof NativeExoSlot && slots.contains(kept)) { adoptAsBoot((NativeExoSlot) kept, play); return; }
        Log.i(TAG, "handover without prewarm: boot now");
        bootAfterNative(target, 0, play);
    }
    /** A prewarm slot handed over by {@link PlaybackHandoff#takeWarm}: continue it as the boot player. */
    private void adoptAsBoot(NativeExoSlot slot, boolean play) {
        coordinator = null; foreground = null; foregroundTicket = null; predicted = null;
        playing = play; ++epoch;
        prune();
        boot = slot; slot.source.startPositionMs = 0;
        bootDeadline = SystemClock.uptimeMillis() + 8000;
        Log.i(TAG, "settled before first frame: prewarm continues as boot");
        slot.becomeBoot();
        startTicking();
    }
    /** The old decoder is fully gone: prepare the next neighbour now instead of on the next tick. */
    @Override public void released(NativeExoSlot slot) {
        ui.post(() -> {
            if (closed) return;
            prune();
            if (coordinator != null && coordinator.state() == State.ACTIVE && playing && focusAllowed && !serial) prewarmNext();
        });
    }
    /** Mirror the original holder's reaction to native Playing/Paused events, which no longer fire:
     * Playing hides the pause overlay and starts the 3s info auto-hide; Paused shows the overlay. */
    private void nativeUi(Object aweme, boolean play) {
        if (foregroundTicket != null && foregroundTicket == nativeUiTicket) return;
        nativeUiTicket = foregroundTicket;
        View feed = pager.get(); if (feed == null) return;
        try {
            Object holder = holder(feed, aweme); if (holder == null) { nativeUiTicket = null; return; }
            // v5: FullscreenHud owns the pause UI; the native pause container (car scrim, mIvPlay,
            // voice guide) is never made visible again from here.
            Object pause = field(holder, "pauseContainer");
            if (pause instanceof View) ((View) pause).setVisibility(View.GONE);
            try { holder.getClass().getMethod(play ? "l0" : "m0", boolean.class).invoke(holder, true); } catch (NoSuchMethodException absent) { /* other holder */ }
        } catch (Exception unavailable) { nativeUiTicket = null; }
    }

    // ---------------------------------------------------------------- native reflection helpers

    /** VideoControlViewHolder bind hook: keep native TextureView mode while dual playback is on,
     * since a SurfaceView would punch through the container drawn behind the page. */
    public static boolean useSurfaceView(boolean nativeChoice) { return nativeChoice && !isEnabled(null); }

    /** The ViewPager2 whose CURRENT page is bound to this Aweme, anywhere in the Activity. */
    private static View findFeed(Activity activity, Object aweme) {
        View root = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
        return findFeed(root, aweme);
    }
    private static View findFeed(View view, Object aweme) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if ("androidx.viewpager2.widget.ViewPager2".equals(view.getClass().getName())) return current(view, aweme) ? view : null;
        if (view instanceof ViewGroup) { ViewGroup g = (ViewGroup) view; for (int i = 0; i < g.getChildCount(); i++) { View found = findFeed(g.getChildAt(i), aweme); if (found != null) return found; } }
        return null;
    }
    private static boolean current(View feed, Object aweme) {
        try {
            Object holder = holder(feed, aweme); if (holder == null) return false;
            int position = ((Number) holder.getClass().getMethod("getAdapterPosition").invoke(holder)).intValue();
            return position == currentItem(feed);
        } catch (Exception e) { return false; }
    }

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
    private static int indexOf(View feed, Object aweme) { try { List<?> rows = rows(feed); return rows == null ? -1 : rows.indexOf(aweme); } catch (Exception e) { return -1; } }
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
        for (int i = 0; i < pages.getChildCount(); i++) {
            Object holder = childHolder(pages, pages.getChildAt(i));
            if (holder == null) continue;
            Method v = noArg(holder.getClass(), "v");
            if (v != null && v.invoke(holder) == aweme) return holder; // no v(): not a video page
        }
        return null;
    }
    /** Per-class reflection cache with negative entries: layoutFrame runs on every frame, so no
     * lookups, allocations or exceptions there after the first time (main thread only). */
    private static final Map<String, Object> REFLECTED = new HashMap<>();
    private static final Object MISSING = new Object();
    private static Object field(Object object, String name) throws Exception {
        Class<?> type = object.getClass();
        String key = type.getName() + '#' + name;
        Object f = REFLECTED.get(key);
        if (f == null) {
            f = MISSING;
            try { f = type.getField(name); } catch (NoSuchFieldException absent) { /* cached as missing */ }
            REFLECTED.put(key, f);
        }
        return f == MISSING ? null : ((java.lang.reflect.Field) f).get(object);
    }
    private static Method noArg(Class<?> type, String name) {
        String key = type.getName() + '(' + name;
        Object m = REFLECTED.get(key);
        if (m == null) {
            m = MISSING;
            try { m = type.getMethod(name); } catch (NoSuchMethodException absent) { /* cached as missing */ }
            REFLECTED.put(key, m);
        }
        return m == MISSING ? null : (Method) m;
    }

    /** Device-declared hardware decoding for BOTH adjacent sources at once (AVC and/or HEVC),
     * cached per format pair. Same codec type needs two instances; mixed types one each. */
    private static boolean dual(NativePlaybackSource a, NativePlaybackSource b) {
        if (Build.VERSION.SDK_INT < 23 || !(a.avc || a.hevc) || !(b.avc || b.hevc) || a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0 || a.fps <= 0 || b.fps <= 0) return false;
        String ma = a.avc ? "video/avc" : "video/hevc", mb = b.avc ? "video/avc" : "video/hevc";
        String key = ma + a.width + "x" + a.height + "@" + a.fps + "/" + mb + b.width + "x" + b.height + "@" + b.fps;
        Boolean cached = capability.get(key); if (cached != null) return cached;
        boolean result;
        try {
            if (ma.equals(mb)) result = instances(ma, a, b) >= 2;
            else result = instances(ma, a, null) >= 1 && instances(mb, b, null) >= 1;
        } catch (RuntimeException unavailable) { result = false; }
        capability.put(key, result);
        Log.i(TAG, "dual_capability " + key + " = " + result);
        return result;
    }
    /** Max concurrent instances of the best hardware decoder for this MIME supporting the sizes. */
    private static int instances(String mime, NativePlaybackSource a, NativePlaybackSource b) {
        int best = 0;
        for (MediaCodecInfo codec : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            String name = codec.getName().toLowerCase(Locale.ROOT);
            if (codec.isEncoder() || name.startsWith("omx.google.") || name.startsWith("c2.android.") || Build.VERSION.SDK_INT >= 29 && (!codec.isHardwareAccelerated() || codec.isSoftwareOnly())) continue;
            for (String type : codec.getSupportedTypes()) if (mime.equalsIgnoreCase(type)) {
                MediaCodecInfo.CodecCapabilities c = codec.getCapabilitiesForType(type);
                MediaCodecInfo.VideoCapabilities v = c.getVideoCapabilities(); if (v == null) continue;
                if (!v.areSizeAndRateSupported(a.width, a.height, a.fps)) continue;
                if (b != null && !v.areSizeAndRateSupported(b.width, b.height, b.fps)) continue;
                best = Math.max(best, c.getMaxSupportedInstances());
            }
        }
        return best;
    }
}
