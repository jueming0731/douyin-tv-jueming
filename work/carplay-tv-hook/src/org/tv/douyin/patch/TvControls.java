package org.tv.douyin.patch;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * v5 host and router (docs/tv-redesign-v5.html). One instance per hosted Activity implements
 * {@link TvUi.Host}: it owns the full-window overlay, the layer stack, the top hint pill and the
 * per-Activity components, routes every remote key, and keeps the original playback, account and
 * feed code authoritative underneath.
 *
 * <p>Smali entry points (unchanged descriptors): {@link #install(Activity)} from
 * AmeSSActivity/CarPlayMainActivity onResume, {@link #release(Activity)} from onDestroy and
 * {@link #key(Activity, KeyEvent)} from the added dispatchKeyEvent (true = consumed, false = the
 * original super.dispatchKeyEvent runs). CarPlayMainActivity extends AmeSSActivity and both hooks call
 * {@code key} with the same KeyEvent object when the first call returned false; the second call
 * returns the remembered result for that exact event. {@link #feedPager(Activity)} and
 * {@link #hint(Activity, String)} are package helpers for InlineDualPlayer and other classes.
 *
 * <p>Key model (spec key table). Native consent overlays (PrivacyControls) and blocking native
 * windows come first. Then the TOP layer gets the key; the paired UP of any DOWN that a layer or this
 * host consumed is swallowed (by keyCode + downTime), and a held key that already acted on one layer
 * never repeats into the next one. With no layer open on a short-video feed:
 * <ul>
 * <li>↑ ↓ (and CHANNEL_UP/DOWN): {@link TransitionPolicy#movePager} ±1, hints 已经是第一条 / 正在加载更多.</li>
 * <li>← →: {@link QualityPolicy#seekBy} ±10 s, held keys repeat every 180 ms and accelerate to 20 s
 * and 30 s steps; the HUD progress bar shows.</li>
 * <li>OK short press (released before 500 ms): {@link QualityPolicy#togglePlayback}; a pause shows the
 * HUD pause badge (first pause ever: the long-press hint). OK long press (500 ms timer from the DOWN,
 * or a release at ≥ 500 ms): like / unlike through {@link VideoActions#toggleLike} with the HUD heart;
 * the same press never toggles pause and its UP is swallowed.</li>
 * <li>MENU: {@link VideoPanel}. BACK: CarPlayMainActivity opens {@link ChannelList}; detail and
 * theater pages return false so the native back finishes them. MEDIA_PLAY_PAUSE toggles.</li>
 * </ul>
 * While any layer, a blocking native window or the native consent overlay is showing:
 * {@link AutoAdvance#setInteractionBlocked} true and
 * {@link QualityPolicy#setSourceUpgradeVisible} false; with none, the visible source window is
 * re-prepared ({@link MediaSourceResolver#prepareVisibleWindow}). Layers with
 * {@link TvUi.Layer#shrinksVideo()} shrink the native content view 0x7f0a0776 (or the content child
 * holding the feed) to the left with a compositor-only transform; {@link TvUi.Layer#coversPlayback()}
 * layers pause playback on open and resume it on close if it was playing.
 *
 * <p>Per Activity ({@link TvActivities#of}):
 * <ul>
 * <li>MAIN: {@link LegacyChromeSuppressor}, {@link FullscreenHud}, VideoPanel, ChannelList (with
 * ExitDialog), SearchPage, ProfilePage, SettingsPage and grid pages. When the native content is not
 * a short-video feed (discover/theater/live grids, a feed that never appeared) an opaque TV backdrop
 * hides the car page and the channel list opens by itself (unless a channel selection is pending).</li>
 * <li>FEED_DETAIL (DetailActivity, ImmersiveVideoActivity): suppressor, HUD, VideoPanel, grids; BACK
 * is native. A detail opened for 只看某人 shows the HUD pill and its 全部动态 finishes it.</li>
 * <li>LIVE: {@link LiveRoom} gets keys before native dispatch; MENU opens its panel; BACK native.</li>
 * <li>LOGIN: {@link LoginPage} only (keys it does not take go to ModalNavigation, BACK native).</li>
 * <li>AUTHOR / MUSIC / TOPIC: covered by the matching {@link GridPage}; SETTINGS: covered by
 * {@link SettingsPage}; closing the cover finishes the Activity.</li>
 * <li>CONTAINER: suppressor + ModalNavigation over the native content; REPORT / OTHER: suppressor
 * only. BACK native.</li>
 * </ul>
 *
 * <p>Native facts used here (verified in work/carplay-tv-patch smali): feed adapter
 * {@code f.b.a.a.a.d.g.n} (public field {@code b:ViewPager2}) identifies a short-video feed pager;
 * content container {@code ahs 0x7f0a0776}; feed item ids LongPressLayout 0x7f0a0dc6 and
 * KeepSurfaceTextureView dh4 0x7f0a1a3d; login gate {@code public static
 * f.b.a.a.a.h0.g.j(Class, g$d, String, g$f, String[])} (g$d is a public interface with {@code a()V},
 * g$f an enum with HOST_PROFILE), the same call CarplayMenuFragment makes for 我的 when logged out;
 * it shows the login on the current AmeSSActivity through {@code showLoginDialog}.
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>Nothing here has run in a component harness, a full online application run or on a
 * television; every behaviour is from source and smali reading.</li>
 * <li>The h0.g.j login gate is called with a no-op success callback from any Activity; that it
 * opens the native QR login there (and not only from CarplayMenuFragment) is inferred from smali.
 * If it throws, {@link NativeAccount#open} (main Activity only) is used.</li>
 * <li>Long press relies on the DOWN timestamp; remotes that send DOWN and UP together on release can
 * only produce short presses (the spec's known shortcoming).</li>
 * <li>Pausing for a full page uses {@link QualityPolicy#togglePlayback}; when the native player
 * restarts by itself on resume behind a page, it is paused again once its position is seen moving.</li>
 * <li>Frame tint comes from the dual player's 32×32 ambient capture, else a 16×9 TextureView
 * readback of the current item; SurfaceView playback has no tint (default blue-grey).</li>
 * <li>ModalNavigation is also used for login steps other than the styled QR step (SMS / check-self),
 * because their native buttons are not remote-focusable otherwise.</li>
 * </ul>
 */
public final class TvControls implements TvUi.Host {
    private static final String TAG = "CarplayTV";
    private static final String PREFS = "tv_playback";
    private static final int NAVIGATION_VERSION = 6;
    static final int CONTENT_ID = 0x7f0a0776, LONG_PRESS_LAYOUT = 0x7f0a0dc6, TEXTURE_ID = 0x7f0a1a3d;
    private static final String FEED_ADAPTER = "f.b.a.a.a.d.g.n";
    private static final String VIEW_PAGER2 = "androidx.viewpager2.widget.ViewPager2";
    private static final String OVERLAY_TAG = "carplay-tv-overlay";
    private static final long TICK_MS = 250, LONG_PRESS_MS = 500, HINT_MS = 2500, SEEK_REPEAT_MS = 180;
    private static final long PAGER_CACHE_MS = 300, TINT_CACHE_MS = 800, LAYOUT_THROTTLE_MS = 250, SUPPRESS_MIN_MS = 500;
    private static final long NON_FEED_GRACE_MS = 600, FEED_MISSING_MS = 5000, ONLY_PERSON_TTL_MS = 15000;
    private static final Object HOST_OWNER = new Object();

    private static TvControls active;
    private static final Map<Activity, WeakReference<TvControls>> controllers = new WeakHashMap<>();
    /** The bottom-right key hint shows on the first feed video after process start only. */
    private static boolean keyHintShown;
    /** 只看某人: the person whose works the next DetailActivity plays. */
    private static String pendingOnlyName;
    private static long pendingOnlyAt;
    private static NativeLists.Source onlySource;
    /** Last native following list (for 只看某人 inside a detail page as well). */
    private static List<VideoPanel.Person> followPeople = Collections.emptyList();
    private static List<FullscreenHud.StripPerson> followStrip = Collections.emptyList();
    /** Strong reference to the login success callback handed to the native SoftReference. */
    private static Object loginCallback;

    private final Activity activity;
    private final TvActivities.Kind kind;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ArrayList<TvUi.Layer> stack = new ArrayList<>();
    private final Set<TvUi.Layer> transientLayers = new HashSet<>();
    private final Map<Integer, Consumed> consumed = new HashMap<>();
    private final Viewport viewport = new Viewport();

    private FrameLayout overlay;
    private View backdrop;
    private VideoMatte matte;
    private TextView hintView, specialView;
    private LegacyChromeSuppressor suppressor;
    private FullscreenHud hud;
    private VideoPanel videoPanel;
    private ChannelList channelList;
    private SearchPage searchPage;
    private ProfilePage profilePage;
    private SettingsPage settingsPage;
    private LiveRoom liveRoom;
    private LiveRoom.Panel livePanel;
    private LoginPage loginPage;
    /** Activity-level page (author/music/topic/settings Activities): closing it finishes the Activity. */
    private TvUi.Layer cover;
    private ViewTreeObserver.OnGlobalLayoutListener layoutListener;
    private ViewTreeObserver observed;

    private boolean closed, suspended, attached, interactionBlocked;
    private int tickCount;
    // dedupe of the double dispatch on CarPlayMainActivity
    private KeyEvent lastEvent;
    private long lastEventTime, lastEventDown;
    private int lastEventAction, lastEventCode, lastEventRepeat;
    private boolean lastResult;
    // OK long press
    private long okDown;
    private boolean okLong;
    // seek / tap
    private long lastSeekAt, lastTapAt, switchSequence;
    // caches
    private View pagerCache;
    private long pagerAt;
    private int tintValue = TvStyle.DEFAULT_TINT;
    private long tintAt;
    private long lastLayoutPass;
    private boolean layoutPassPosted;
    private long lastSuppressAt;
    // state
    private boolean lastPaused, coverPaused, resumeOnUncover, nonFeed, inFollow, onlyMode;
    /** The native consent overlay (PrivacyControls, inside android.R.id.content) is showing. */
    private boolean consent;
    private int coverPos = -1;
    private long lastCoverToggle, nonFeedSince, feedMissingSince, followEnteredAt, followingLoadedAt, followingAskedAt, stackChangedAt;
    private View tintItem;
    private NativeLists.Source followingSource;

    private static final class Consumed {
        final long downTime; final Object owner;
        Consumed(long downTime, Object owner) { this.downTime = downTime; this.owner = owner; }
    }

    private TvControls(Activity activity) {
        this.activity = activity;
        this.kind = TvActivities.of(activity);
        try { migrate(); } catch (Throwable error) { Log.w(TAG, "v5 preference migration failed", error); }
        try { FeedModes.initialize(activity); } catch (Throwable ignored) {}
        try { PlaybackLayout.initialize(activity); } catch (Throwable ignored) {}
        try { QualityPolicy.init(activity); } catch (Throwable ignored) {}
        try { WatchHistory.init(activity); } catch (Throwable ignored) {}
    }

    /** navigation_version 6 drops the pointer mode; the first v5 run resets the hidden feed filter. */
    private void migrate() {
        SharedPreferences prefs = activity.getApplicationContext().getSharedPreferences(PREFS, 0);
        SharedPreferences.Editor edit = prefs.edit();
        boolean changed = false;
        if (prefs.getInt("navigation_version", 0) < NAVIGATION_VERSION) { edit.putInt("navigation_version", NAVIGATION_VERSION).remove("pointer"); changed = true; }
        boolean resetFeed = !prefs.getBoolean("v5_migrated", false);
        if (resetFeed) { edit.putBoolean("v5_migrated", true); changed = true; }
        if (changed) edit.apply();
        // Native first-run touch guide "滑动查看更多" (SwipeUpGuide2, with a fake pager drag) never fits a remote.
        try {
            SharedPreferences tab = activity.getApplicationContext().getSharedPreferences("MainTabPreferences", 0);
            if (tab.getBoolean("shouldShowSwipeUpGuide2", true)) tab.edit().putBoolean("shouldShowSwipeUpGuide2", false).apply();
        } catch (Throwable ignored) {}
        if (resetFeed && FeedModes.getMode(activity) != FeedModes.MIXED) {
            try { FeedModes.setMode(activity, FeedModes.MIXED); } catch (Throwable refreshFailed) { Log.w(TAG, "feed mode reset saved; native refresh unavailable"); }
            Log.i(TAG, "v5 migration: feed mode reset to mixed");
        }
    }

    // =====================================================================================
    // Smali entry points
    // =====================================================================================

    /** Activities between onStop and onStart: their 4 Hz tick idles (HOME, input switch, covered). */
    private static final java.util.Map<Activity, Boolean> STOPPED = new java.util.WeakHashMap<>();
    private static boolean lifecycleInstalled;
    private static void installLifecycle(Activity activity) {
        if (lifecycleInstalled) return;
        lifecycleInstalled = true;
        try {
            activity.getApplication().registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityStopped(Activity a) { STOPPED.put(a, Boolean.TRUE); }
                @Override public void onActivityStarted(Activity a) { STOPPED.remove(a); }
                @Override public void onActivityDestroyed(Activity a) { STOPPED.remove(a); }
                @Override public void onActivityCreated(Activity a, android.os.Bundle b) {}
                @Override public void onActivityResumed(Activity a) { STOPPED.remove(a); }
                @Override public void onActivityPaused(Activity a) {}
                @Override public void onActivitySaveInstanceState(Activity a, android.os.Bundle b) {}
            });
        } catch (Throwable unavailable) { lifecycleInstalled = false; }
    }
    private static boolean toastHookInstalled;
    /** Native toasts (UIUtils.displayToast*, e.g. 收藏成功) go through the shipped, otherwise unused
     * UIUtils.setToastHook; while a TV host is active they become the v5 top hint instead. */
    private static void installToastHook() {
        if (toastHookInstalled) return;
        toastHookInstalled = true;
        try {
            Class<?> hook = Class.forName("com.bytedance.common.utility.UIUtils$ToastHook");
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(hook.getClassLoader(), new Class<?>[]{hook}, (p, m, a) -> {
                String name = m.getName();
                if ("showToast".equals(name) && a != null && a.length >= 3) {
                    CharSequence text = a[2] instanceof CharSequence ? (CharSequence) a[2] : null;
                    TvControls host = active;
                    if (host == null || host.closed || text == null || text.length() == 0) return false;
                    // Nobody would see our hint (app in the background, another window on top):
                    // let the original toast show.
                    if (STOPPED.containsKey(host.activity) || !host.activity.hasWindowFocus()) return false;
                    String value = text.toString();
                    host.ui.post(() -> { if (!host.closed) host.hint(value); });
                    return true;
                }
                if ("equals".equals(name)) return a != null && a.length == 1 && p == a[0];
                if ("hashCode".equals(name)) return System.identityHashCode(p);
                if ("toString".equals(name)) return "TvToastHook";
                return m.getReturnType() == boolean.class ? Boolean.FALSE : null;
            });
            Class.forName("com.bytedance.common.utility.UIUtils").getMethod("setToastHook", hook).invoke(null, proxy);
        } catch (Throwable unavailable) { Log.w(TAG, "native toast hook unavailable"); }
    }

    public static void install(Activity activity) {
        if (activity == null) return;
        installToastHook();
        installLifecycle(activity);
        try { InlineDualPlayer.install(activity); } catch (Throwable error) { Log.w(TAG, "dual player install failed", error); }
        TvControls controller = controller(activity);
        if (controller != null && controller.closed) controller = null;
        if (active != null && active != controller) active.suspend();
        if (controller == null) {
            controller = new TvControls(activity);
            controllers.put(activity, new WeakReference<>(controller));
        }
        active = controller;
        try { controller.resume(); } catch (Throwable error) { Log.w(TAG, "v5 host resume failed", error); }
    }

    public static void release(Activity activity) {
        if (activity == null) return;
        View root = activity.findViewById(android.R.id.content);
        try { PlaybackLayout.releaseRoot(root); } catch (Throwable ignored) {}
        try { PrivacyControls.releaseRoot(root); } catch (Throwable ignored) {}
        try { TransitionPolicy.releaseRoot(root); } catch (Throwable ignored) {}
        try { ModalNavigation.release(activity); } catch (Throwable ignored) {}
        WeakReference<TvControls> reference = controllers.remove(activity);
        TvControls controller = reference == null ? null : reference.get();
        if (controller == null && active != null && active.activity == activity) controller = active;
        if (controller != null) { try { controller.close(); } catch (Throwable error) { Log.w(TAG, "v5 host close failed", error); } }
        if (active != null && active.activity == activity) active = null;
    }

    public static boolean key(Activity activity, KeyEvent event) {
        TvControls controller = controller(activity);
        return controller != null && event != null && controller.dispatch(event);
    }

    /** The visible short-video feed pager of this Activity, or null on grids/live/other pages. */
    static View feedPager(Activity activity) {
        TvControls controller = controller(activity);
        if (controller == null || controller.closed || controller.suspended) return null;
        return controller.feedPager();
    }

    /** Process-wide hint sink (replaces every Toast of our code): top pill of that Activity's host. */
    public static void hint(final Activity activity, final String text) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> hint(activity, text));
            return;
        }
        TvControls controller = controller(activity);
        if (controller == null) controller = active;
        if (controller != null && !controller.closed) controller.hint(text);
        else Log.i(TAG, "hint (no host): " + text);
    }

    private static TvControls controller(Activity activity) {
        if (activity == null) return null;
        WeakReference<TvControls> reference = controllers.get(activity);
        TvControls controller = reference == null ? null : reference.get();
        if (controller == null && active != null && active.activity == activity) controller = active;
        return controller;
    }

    // =====================================================================================
    // Lifecycle
    // =====================================================================================

    private void resume() {
        if (closed) return;
        boolean wasSuspended = suspended;
        suspended = false;
        if (!attached) attach();
        if (!attached) return;
        if (feedKind()) { PlaybackLayout.setFullscreen(true); ui.post(PlaybackLayout::refitAll); }
        try { activity.getWindow().getDecorView().setSystemUiVisibility(5894); } catch (Throwable ignored) {}
        if (kind == TvActivities.Kind.MAIN && LiveEntry.enteredAt() != 0) LiveEntry.clearEntry();
        if (wasSuspended) { pagerCache = null; pagerAt = 0; tintAt = 0; }
        layoutPass();
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    /** Another Activity is in front: keep layers and state, stop timers and global side effects. */
    private void suspend() {
        if (suspended || closed) return;
        suspended = true;
        ui.removeCallbacks(tick);
        cancelLongPress();
        consumed.clear();
        hideHintNow();
        QualityPolicy.setSourceUpgradeVisible(false);
        MediaSourceResolver.invalidateWindow();
        MediaSourceResolver.cancelPendingPlay();
        AutoAdvance.setInteractionBlocked(false);
        interactionBlocked = false;
    }

    private void close() {
        if (closed) return;
        boolean current = active == this;
        closed = true;
        try { InlineDualPlayer.release(activity); } catch (Throwable ignored) {}
        if (current) {
            QualityPolicy.setSourceUpgradeVisible(false);
            MediaSourceResolver.invalidateWindow();
            MediaSourceResolver.cancelPendingPlay();
            AutoAdvance.setInteractionBlocked(false);
        }
        cancelLongPress();
        for (TvUi.Layer layer : new ArrayList<>(stack)) { try { layer.onClose(); } catch (Throwable ignored) {} }
        stack.clear();
        if (channelList != null) { try { channelList.directory().cancelPending(); } catch (Throwable ignored) {} }
        if (followingSource != null) { try { followingSource.release(); } catch (Throwable ignored) {} followingSource = null; }
        if (hud != null) { try { hud.release(); } catch (Throwable ignored) {} }
        if (liveRoom != null) { try { liveRoom.release(); } catch (Throwable ignored) {} }
        if (loginPage != null) { try { loginPage.release(); } catch (Throwable ignored) {} }
        if (suppressor != null) { try { suppressor.release(); } catch (Throwable ignored) {} }
        try { LoginPage.restoreGuide(activity); } catch (Throwable ignored) {}
        viewport.release();
        if (observed != null && layoutListener != null) { try { if (observed.isAlive()) observed.removeOnGlobalLayoutListener(layoutListener); } catch (Throwable ignored) {} }
        try { View decor = activity.getWindow().getDecorView(); decor.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener); } catch (Throwable ignored) {}
        if (overlay != null && overlay.getParent() instanceof ViewGroup) ((ViewGroup) overlay.getParent()).removeView(overlay);
        ui.removeCallbacksAndMessages(null);
    }

    private void attach() {
        if (closed || activity.isFinishing() || activity.getWindow() == null) return;
        FrameLayout root = root();
        if (root == null) return;
        overlay = new FrameLayout(activity);
        overlay.setTag(OVERLAY_TAG);
        overlay.setClipChildren(false);
        overlay.setClipToPadding(false);
        overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        backdrop = new View(activity);
        backdrop.setBackground(new LayerDrawable(new Drawable[]{new ColorDrawable(TvStyle.PAGE_BG), TvStyle.page(activity, TvStyle.DEFAULT_TINT)}));
        backdrop.setVisibility(View.GONE);
        backdrop.setClickable(true);
        overlay.addView(backdrop, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        matte = new VideoMatte(activity);
        overlay.addView(matte, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        viewport.frame = matte::frame;

        if (kind != TvActivities.Kind.LOGIN) suppressor = new LegacyChromeSuppressor(activity);
        if (feedKind()) {
            try { hud = new FullscreenHud(this); overlay.addView(hud.view(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); }
            catch (Throwable error) { hud = null; Log.w(TAG, "HUD unavailable", error); }
            specialView = pill(28);
            specialView.setVisibility(View.GONE);
            overlay.addView(specialView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            videoPanel = new VideoPanel(this, panelListener);
        }
        if (kind == TvActivities.Kind.MAIN) channelList = new ChannelList(this);
        if (kind == TvActivities.Kind.LIVE && LiveRoom.applies(activity)) {
            try { liveRoom = new LiveRoom(this); overlay.addView(liveRoom.view(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); }
            catch (Throwable error) { liveRoom = null; Log.w(TAG, "live room controller unavailable", error); }
        }

        hintView = pill(26);
        hintView.setSingleLine(true);
        hintView.setEllipsize(TextUtils.TruncateAt.END);
        hintView.setMaxWidth(px(1400));
        hintView.setVisibility(View.GONE);
        // Z beats child order in the overlay: the hint must stay above every sheet (lists use 30px).
        hintView.setElevation(px(80));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hp.topMargin = px(72);
        overlay.addView(hintView, hp);

        layoutListener = () -> { if (!closed && !suspended) layoutPass(); };
        observed = activity.getWindow().getDecorView().getViewTreeObserver();
        observed.addOnGlobalLayoutListener(layoutListener);
        attached = true;

        switch (kind) {
            case LOGIN:
                ModalNavigation.bind(activity);
                try { loginPage = new LoginPage(this); open(loginPage); } catch (Throwable error) { loginPage = null; Log.w(TAG, "login page unavailable", error); }
                break;
            case CONTAINER:
                ModalNavigation.bind(activity);
                break;
            case AUTHOR: {
                String[] a = TvActivities.authorArgs(activity);
                if (a != null) openCover(GridPage.author(this, a[0], a[1], a[2].isEmpty() ? "作者作品" : a[2]));
                break;
            }
            case MUSIC: {
                String[] a = TvActivities.musicArgs(activity);
                if (a != null) openCover(GridPage.music(this, a[0], ""));
                break;
            }
            case TOPIC: {
                String[] a = TvActivities.topicArgs(activity);
                if (a != null) openCover(GridPage.topic(this, a[0], a[1]));
                break;
            }
            case SETTINGS:
                openCover(settings());
                break;
            case FEED_DETAIL:
                if (pendingOnlyName != null && SystemClock.uptimeMillis() - pendingOnlyAt < ONLY_PERSON_TTL_MS) {
                    onlyMode = true;
                    if (hud != null) hud.setOnlyPerson(pendingOnlyName);
                    if (videoPanel != null) { videoPanel.setFollowChannel(true); videoPanel.setFollowPeople(followPeople); }
                }
                pendingOnlyName = null;
                break;
            default:
                break;
        }
        Log.i(TAG, "v5 host attached kind=" + kind + " activity=" + activity.getClass().getName());
    }

    private boolean feedKind() { return kind == TvActivities.Kind.MAIN || kind == TvActivities.Kind.FEED_DETAIL; }

    private void openCover(TvUi.Layer layer) {
        if (layer == null) return;
        cover = layer;
        open(layer);
    }

    // =====================================================================================
    // Periodic work
    // =====================================================================================

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (closed || suspended) return;
            if (STOPPED.containsKey(activity)) { ui.postDelayed(this, 1000); return; } // backgrounded (onStop): idle
            tickCount++;
            try { periodic(); } catch (Throwable error) { Log.w(TAG, "v5 tick failed", error); }
            ui.postDelayed(this, TICK_MS);
        }
    };

    private void periodic() {
        View pager = feedPager();
        for (TvUi.Layer layer : new ArrayList<>(stack)) { try { layer.tick(); } catch (Throwable error) { Log.w(TAG, "layer tick failed " + layer.getClass().getSimpleName(), error); } }
        if (liveRoom != null) { try { liveRoom.refresh(); } catch (Throwable ignored) {} }
        boolean slow = tickCount % 4 == 0;
        if (slow) {
            applySuppressor();
            try { LoginPage.suppressGuide(activity); } catch (Throwable ignored) {}
            if (kind == TvActivities.Kind.MAIN) followCheck(pager);
        }
        syncState(pager, slow, true);
    }

    /** Coalesced global-layout work: suppressor, HUD and the source window, at most every 60 ms. */
    private void layoutPass() {
        if (closed || suspended || !attached) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastLayoutPass < LAYOUT_THROTTLE_MS) {
            // Cheap and synchronous: only the pager's current item views (new pages must not draw
            // native info on their first frame). The whole-tree walk and state sync are coalesced:
            // global layouts fire many times per second during playback and must never starve the
            // UI thread that draws the video TextureView.
            if (hud != null) { try { hud.suppress(feedPager()); } catch (Throwable ignored) {} }
            if (!layoutPassPosted) { layoutPassPosted = true; ui.postDelayed(layoutPassRunnable, LAYOUT_THROTTLE_MS); }
            return;
        }
        lastLayoutPass = now;
        try {
            if (now - lastSuppressAt >= SUPPRESS_MIN_MS) { lastSuppressAt = now; applySuppressor(); }
            syncState(feedPager(), true, false);
        } catch (Throwable error) { Log.w(TAG, "v5 layout pass failed", error); }
    }
    private final Runnable layoutPassRunnable = () -> { layoutPassPosted = false; layoutPass(); };

    private void applySuppressor() {
        if (suppressor == null) return;
        try { suppressor.apply(activity.getWindow().getDecorView()); } catch (Throwable ignored) {}
    }

    /** Layer-dependent state: auto-advance block, source window, viewport, cover pause, HUD, backdrop. */
    private void syncState(View pager, boolean prepareWindow) { syncState(pager, prepareWindow, false); }

    private void syncState(View pager, boolean prepareWindow, boolean periodic) {
        if (closed || suspended || overlay == null) return;
        long now = SystemClock.uptimeMillis();
        boolean focus = windowFocus();
        // The native consent overlay owns input (handle()); it also owns the media window and the
        // screen: no auto-advance or source work, no backdrop/HUD/auto-opened list drawn above it.
        consent = consentOverlay();
        boolean blocking = !focus || consent || ModalNavigation.hasBlockingWindow(activity);
        boolean any = !stack.isEmpty(), covered = false, shrink = false;
        for (TvUi.Layer layer : stack) {
            try { if (layer.coversPlayback()) covered = true; else if (layer.shrinksVideo()) shrink = true; } catch (Throwable ignored) {}
        }
        if (active == this) {
            boolean block = any || blocking;
            interactionBlocked = block;
            AutoAdvance.setInteractionBlocked(block);
            boolean visible = !block && pager != null;
            QualityPolicy.setSourceUpgradeVisible(visible);
            if (visible && prepareWindow) { try { MediaSourceResolver.prepareVisibleWindow(pager); } catch (Throwable ignored) {} }
        }
        // Right panel: the video floats left (40px margin), 40px clear of the 600px sheet, inside a
        // rounded matte that covers the native window background around it.
        boolean framed = false;
        if (shrink && !covered && pager != null) {
            View root = root();
            View target = shrinkTarget(pager);
            if (root != null && target != null) {
                viewport.show(target, root.getWidth(), root.getHeight(), px(TvStyle.RIGHT_PANEL_W + 2 * TvStyle.FLOAT_GAP), px(TvStyle.FLOAT_GAP), true);
                if (matte != null) matte.show(target, tint());
                framed = true;
            }
        } else viewport.hide(true);
        if (!framed && matte != null) matte.hide();
        syncCoverPause(covered, pager, focus, now);
        if (kind == TvActivities.Kind.MAIN) syncMain(pager, focus, now, periodic);
        else if (backdrop != null) backdrop.setVisibility(cover != null ? View.VISIBLE : View.GONE);
        if (hud != null) syncHud(pager, covered || consent, shrink, focus);
    }

    private void syncCoverPause(boolean covered, View pager, boolean focus, long now) {
        if (covered && pager != null) {
            if (!coverPaused) {
                coverPaused = true; resumeOnUncover = false; coverPos = -1;
                if (!paused() && pauseOnly()) { resumeOnUncover = true; lastCoverToggle = now; }
                return;
            }
            // The native player may restart by itself when this Activity resumes behind the page.
            if (!focus) { coverPos = -1; return; }
            QualityPolicy.PlaybackSnapshot s;
            try { s = QualityPolicy.playbackSnapshot(); } catch (Throwable unavailable) { s = null; }
            if (s == null || !s.available) { coverPos = -1; return; }
            if (coverPos >= 0 && s.positionMs > coverPos + 400 && now - lastCoverToggle > 2000 && !paused()) {
                if (pauseOnly()) { resumeOnUncover = true; lastCoverToggle = now; Log.i(TAG, "paused playback behind a full page"); }
            }
            coverPos = s.positionMs;
        } else if (coverPaused && !covered) {
            coverPaused = false; coverPos = -1;
            if (resumeOnUncover && pager != null && paused()) toggle();
            resumeOnUncover = false;
        }
    }

    /** CarPlayMainActivity: opaque backdrop over native grid pages and the automatic channel list. */
    /** The feed adapter (f.b.a.a.a.d.g.n) belongs to the native 关注 page: owner fragment g is
     * f.b.a.a.a.d.q.m, or its event type d is "homepage_follow". Independent of section/tab models. */
    private static boolean followAdapter(View pager) {
        try {
            Object adapter = pager.getClass().getMethod("getAdapter").invoke(pager);
            if (adapter == null) return false;
            Object owner = adapter.getClass().getField("g").get(adapter);
            for (Class<?> c = owner == null ? null : owner.getClass(); c != null; c = c.getSuperclass())
                if ("f.b.a.a.a.d.q.m".equals(c.getName())) return true;
            Object event = adapter.getClass().getField("d").get(adapter);
            return event instanceof String && ((String) event).contains("follow");
        } catch (Throwable unavailable) { return false; }
    }

    private static int itemCountOf(View pager) {
        try {
            Object a = pager.getClass().getMethod("getAdapter").invoke(pager);
            return a == null ? -1 : ((Number) a.getClass().getMethod("getItemCount").invoke(a)).intValue();
        } catch (Throwable t) { return -1; }
    }
    /** Empty native feed whose (hidden) native status view reached a final empty/error state. */
    private boolean deadFeed(View pager) {
        if (pager == null || suppressor == null || itemCountOf(pager) != 0) return false;
        int s = suppressor.nativeStatus();
        return s == LegacyChromeSuppressor.STATUS_EMPTY || s == LegacyChromeSuppressor.STATUS_ERROR;
    }

    private void syncMain(View pager, boolean focus, long now, boolean periodic) {
        // An empty feed showing the native empty/error state is treated as no feed: our backdrop and
        // the channel list replace the hidden native status view instead of a black screen.
        boolean dead = deadFeed(pager);
        if (dead) pager = null;
        ChannelDirectory directory = channelList == null ? null : channelList.directory();
        boolean context = false;
        try { context = directory != null && directory.feedContext(); } catch (Throwable ignored) {}
        if (pager != null || !context) feedMissingSince = 0;
        else if (feedMissingSince == 0) feedMissingSince = now;
        boolean missing = dead || pager == null && context && feedMissingSince != 0 && now - feedMissingSince > FEED_MISSING_MS;
        boolean nowNonFeed = pager == null && (!context || missing);
        if (nowNonFeed && !nonFeed) nonFeedSince = now;
        nonFeed = nowNonFeed;
        if (backdrop != null) backdrop.setVisibility(nonFeed && !consent ? View.VISIBLE : View.GONE);
        // Only from the tick, and not right after a layer closed: a channel selection starts in the
        // same call that closes the list and must be seen as pending first.
        if (!periodic || !nonFeed || consent || !stack.isEmpty() || !focus || channelList == null) return;
        if (now - stackChangedAt < NON_FEED_GRACE_MS) return;
        boolean pending = false;
        try { pending = directory != null && directory.pending(); } catch (Throwable ignored) {}
        if (pending || now - nonFeedSince < NON_FEED_GRACE_MS) return;
        if (missing) hint(dead && suppressor.nativeStatus() == LegacyChromeSuppressor.STATUS_ERROR ? "网络异常，换个频道试试" : ChannelDirectory.EMPTY_HINT);
        open(channelList);
    }

    private void syncHud(View pager, boolean covered, boolean shrink, boolean focus) {
        boolean feed = pager != null && !(kind == TvActivities.Kind.MAIN && nonFeed);
        int special = LegacyChromeSuppressor.PAGE_VIDEO;
        if (feed) { try { special = LegacyChromeSuppressor.currentSpecialKind(pager); } catch (Throwable ignored) {} }
        boolean contentless = LegacyChromeSuppressor.isContentless(special);
        try {
            hud.setVisible(!covered);
            hud.setClean(VideoPanel.isClean(activity) || shrink || contentless);
            hud.setPanelOpen(shrink);
            hud.setExpanded(shrink);
            hud.refresh(covered || !feed ? null : pager);
        } catch (Throwable error) { Log.w(TAG, "HUD refresh failed", error); }
        if (specialView != null) {
            String text = feed && !covered && !shrink ? LegacyChromeSuppressor.specialText(special) : null;
            if (text == null) specialView.setVisibility(View.GONE);
            else {
                if (!text.contentEquals(specialView.getText())) specialView.setText(text);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) specialView.getLayoutParams();
                int gravity = contentless ? Gravity.CENTER : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                int bottom = contentless ? 0 : px(190);
                if (lp.gravity != gravity || lp.bottomMargin != bottom) { lp.gravity = gravity; lp.bottomMargin = bottom; specialView.setLayoutParams(lp); }
                specialView.setVisibility(View.VISIBLE);
            }
        }
        boolean paused = feed && paused();
        if (feed && !covered && paused && !lastPaused) { try { hud.showProgress(true); hud.showLongPressHint(); } catch (Throwable ignored) {} }
        // Only a pause the HUD has shown counts: back from a full page the badge + bar return.
        lastPaused = paused && feed && !covered;
        if (!keyHintShown && feed && !covered && stack.isEmpty() && focus && active == this && special == LegacyChromeSuppressor.PAGE_VIDEO) {
            try {
                if (hud.currentAweme(pager) != null) {
                    keyHintShown = true;
                    android.content.SharedPreferences p = activity.getApplicationContext().getSharedPreferences(PREFS, 0);
                    int shown = p.getInt("key_hint_launches", 0);
                    if (shown < 3) { p.edit().putInt("key_hint_launches", shown + 1).apply(); hud.showKeyHint(); }
                }
            } catch (Throwable ignored) {}
        }
    }

    // =====================================================================================
    // 关注: avatar strip and 只看某人 data
    // =====================================================================================

    private void followCheck(View pager) {
        boolean follow = false;
        try { follow = pager != null && (followAdapter(pager) || channelList != null && channelList.directory().followCurrent()); } catch (Throwable ignored) {}
        if (follow == inFollow) return;
        inFollow = follow;
        if (videoPanel != null) videoPanel.setFollowChannel(follow);
        if (!follow) { if (hud != null) hud.showFollowStrip(null); return; }
        followEnteredAt = SystemClock.uptimeMillis();
        showFollowStrip();
        ensureFollowing();
    }

    /**
     * Load (or reload) the native following list behind the strip and 只看某人: again after a failure
     * (at most every 10 s) or when it is older than 2 minutes. Logged in only.
     */
    private void ensureFollowing() {
        if (!NativeLists.loggedIn()) return;
        long now = SystemClock.uptimeMillis();
        boolean failed = followingSource != null && !followingSource.isLoading() && !followingSource.loaded();
        if (followingSource == null || followingSource.released() || failed && now - followingAskedAt > 10000) {
            if (followingSource != null) followingSource.release();
            followingAskedAt = now;
            followingSource = NativeLists.following(new NativeLists.Callback() {
                @Override public void onLoaded(List<?> items, boolean hasMore) { followingLoaded(items); }
                @Override public void onError(String message) { Log.i(TAG, "following list unavailable: " + message); }
            });
        } else if (now - followingLoadedAt > 120000 && !followingSource.isLoading()) followingSource.refresh();
    }

    private void followingLoaded(List<?> items) {
        if (closed) return;
        ArrayList<VideoPanel.Person> panel = new ArrayList<>();
        ArrayList<FullscreenHud.StripPerson> strip = new ArrayList<>();
        for (Object o : items) {
            if (!(o instanceof NativeLists.Person)) continue;
            NativeLists.Person p = (NativeLists.Person) o;
            boolean live = false;
            try { live = FullscreenHud.authorLive(p.user); } catch (Throwable ignored) {}
            Object avatar = null;
            try { avatar = VideoActions.avatarOf(p.user); } catch (Throwable ignored) {}
            VideoPanel.Person person = new VideoPanel.Person(p.nickname, avatar, p.uid, p.secUid, live, p.awemeCount);
            panel.add(person);
            try {
                FullscreenHud.StripPerson shown = FullscreenHud.StripPerson.fromUser(p.user);
                if (shown != null) strip.add(new FullscreenHud.StripPerson(shown.name, shown.avatar, shown.live, person));
            } catch (Throwable ignored) {}
        }
        followPeople = Collections.unmodifiableList(panel);
        followStrip = Collections.unmodifiableList(strip);
        followingLoadedAt = SystemClock.uptimeMillis();
        if (videoPanel != null) videoPanel.setFollowPeople(followPeople);
        if (inFollow && SystemClock.uptimeMillis() - followEnteredAt < 3000) showFollowStrip();
    }

    /** Native live skylight rooms first (red ring), then the native following list. Display only. */
    private void showFollowStrip() {
        if (hud == null || !stack.isEmpty()) return;
        ArrayList<FullscreenHud.StripPerson> people = new ArrayList<>();
        HashSet<String> names = new HashSet<>();
        try {
            for (FollowActions.Item room : FollowActions.items(activity)) { if (names.add(room.title)) people.add(new FullscreenHud.StripPerson(room.title, null, true, room)); }
        } catch (Throwable ignored) {}
        for (FullscreenHud.StripPerson p : followStrip) if (p != null && names.add(p.name)) people.add(p);
        if (!people.isEmpty()) hud.showFollowStrip(people);
    }

    // =====================================================================================
    // TvUi.Host
    // =====================================================================================

    @Override public Activity activity() { return activity; }
    @Override public FrameLayout overlay() { return overlay; }
    @Override public FrameLayout root() { try { return activity.findViewById(android.R.id.content); } catch (Throwable unavailable) { return null; } }
    @Override public Handler ui() { return ui; }

    @Override public View feedPager() {
        if (!feedKind() || closed) return null;
        long now = SystemClock.uptimeMillis();
        // Only a found pager is reused, and only while it is still the feed (its adapter can be
        // swapped for a live/grid one at any time); "no pager" is never cached.
        View cached = pagerCache;
        if (cached != null && now - pagerAt < PAGER_CACHE_MS && cached.isAttachedToWindow()
                && cached.getVisibility() == View.VISIBLE && isFeedPager(cached)) return cached;
        View[] best = new View[1]; long[] area = {0};
        try { findPager(root(), best, area, new Rect()); } catch (Throwable ignored) {}
        pagerCache = best[0]; pagerAt = now;
        return best[0];
    }

    /** Largest visible ViewPager2 driven by the native short-video adapter (field b == pager). */
    private void findPager(View view, View[] best, long[] area, Rect rect) {
        if (view == null || view == overlay || view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return;
        if (VIEW_PAGER2.equals(view.getClass().getName())) {
            if (isFeedPager(view) && view.getGlobalVisibleRect(rect)) {
                long a = (long) rect.width() * rect.height();
                if (a > area[0]) { area[0] = a; best[0] = view; }
            }
            return;
        }
        if (view instanceof ViewGroup) { ViewGroup g = (ViewGroup) view; for (int i = 0; i < g.getChildCount(); i++) findPager(g.getChildAt(i), best, area, rect); }
    }

    private static boolean isFeedPager(View pager) {
        try {
            Object adapter = pager.getClass().getMethod("getAdapter").invoke(pager);
            if (adapter == null) return false;
            Class<?> type = Class.forName(FEED_ADAPTER);
            return type.isInstance(adapter) && type.getField("b").get(adapter) == pager;
        } catch (Throwable unavailable) { return false; }
    }

    @Override public int tint() {
        long now = SystemClock.uptimeMillis();
        if (now - tintAt < TINT_CACHE_MS) return tintValue;
        tintAt = now;
        int value = TvStyle.DEFAULT_TINT;
        try { value = InlineDualPlayer.frameTint(activity); } catch (Throwable ignored) {}
        if (value != TvStyle.DEFAULT_TINT) { tintItem = null; tintValue = value; return value; }
        // No TextureView.getBitmap readback here: it stalls the GPU pipeline that draws the video.
        tintItem = null; tintValue = TvStyle.DEFAULT_TINT;
        return tintValue;
    }

    /** 16×9 readback of the item's native TextureView (dh4); default tint when unavailable. */
    private static int textureTint(View item) {
        if (item == null) return TvStyle.DEFAULT_TINT;
        Bitmap bitmap = null;
        try {
            View texture = item.findViewById(TEXTURE_ID);
            if (!(texture instanceof TextureView) || !((TextureView) texture).isAvailable()) return TvStyle.DEFAULT_TINT;
            bitmap = ((TextureView) texture).getBitmap(16, 9);
            return bitmap == null ? TvStyle.DEFAULT_TINT : TvStyle.tintFrom(bitmap);
        } catch (Throwable unavailable) {
            return TvStyle.DEFAULT_TINT;
        } finally {
            if (bitmap != null) { try { bitmap.recycle(); } catch (Throwable ignored) {} }
        }
    }

    private static View itemView(View pager) {
        Object holder = FullscreenHud.currentHolder(pager);
        if (holder == null) return null;
        try { Object item = holder.getClass().getField("itemView").get(holder); return item instanceof View ? (View) item : null; }
        catch (Throwable unavailable) { return null; }
    }

    @Override public void hint(String text) {
        if (Looper.myLooper() != Looper.getMainLooper()) { ui.post(() -> hint(text)); return; }
        if (text == null || text.trim().isEmpty()) return;
        Log.i(TAG, "hint: " + text.trim());
        if (hintView == null || closed) return;
        hintView.setText(text.trim());
        hintView.bringToFront();
        ui.removeCallbacks(hideHint);
        hintView.animate().cancel();
        if (hintView.getVisibility() != View.VISIBLE || hintView.getAlpha() < 1f) {
            hintView.setVisibility(View.VISIBLE);
            if (TvStyle.animationsEnabled()) {
                hintView.setAlpha(0f); hintView.setTranslationY(-px(12));
                hintView.animate().alpha(1f).translationY(0f).setDuration(TvStyle.IN_MS).setInterpolator(TvStyle.EASE).start();
            } else { hintView.setAlpha(1f); hintView.setTranslationY(0f); }
        }
        ui.postDelayed(hideHint, HINT_MS);
    }

    private final Runnable hideHint = () -> {
        if (hintView == null) return;
        hintView.animate().cancel();
        if (!TvStyle.animationsEnabled()) { hideHintNow(); return; }
        hintView.animate().alpha(0f).translationY(-px(8)).setDuration(TvStyle.OUT_MS).setInterpolator(TvStyle.EASE).withEndAction(this::hideHintNow).start();
    };

    private void hideHintNow() {
        ui.removeCallbacks(hideHint);
        if (hintView == null) return;
        hintView.animate().cancel();
        hintView.setVisibility(View.GONE); hintView.setAlpha(1f); hintView.setTranslationY(0f);
    }

    @Override public void open(TvUi.Layer layer) {
        if (layer == null || closed || overlay == null) return;
        // The user moved on (list, panel, dialog…): a channel switch still waiting for its native
        // page must not pop its card page over this layer later.
        if (!(layer instanceof GridPage) && channelList != null) { try { channelList.directory().cancelPending(); } catch (Throwable ignored) {} }
        // Grid pages are built per visit (channel cards, author, topic…): drop the view after close
        // so they never pile up in the overlay holding native lists/fragments.
        if (layer instanceof GridPage) transientLayers.add(layer);
        if (stack.contains(layer)) {
            while (!stack.isEmpty() && top() != layer) close(top());
            return;
        }
        cancelLongPress();
        View view;
        try { view = layer.view(); } catch (Throwable error) { Log.w(TAG, "layer view failed", error); hint("暂时无法打开"); return; }
        if (view == null) return;
        if (view.getParent() != overlay) {
            if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
            overlay.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        view.animate().cancel();
        view.setAlpha(1f);
        view.setVisibility(View.VISIBLE);
        view.bringToFront();
        if (hintView != null) hintView.bringToFront();
        stack.add(layer);
        stackChangedAt = SystemClock.uptimeMillis();
        if (layer.shrinksVideo() || layer.coversPlayback()) { if (hud != null) hud.showFollowStrip(null); }
        try { layer.onOpen(); } catch (Throwable error) { Log.w(TAG, "layer open failed " + layer.getClass().getSimpleName(), error); }
        syncState(feedPager(), false);
    }

    @Override public void close(TvUi.Layer layer) {
        if (layer == null || !stack.remove(layer)) return;
        stackChangedAt = SystemClock.uptimeMillis();
        try { layer.onClose(); } catch (Throwable error) { Log.w(TAG, "layer close failed " + layer.getClass().getSimpleName(), error); }
        final View view = safeView(layer);
        if (view != null) {
            final boolean drop = transientLayers.contains(layer);
            Runnable hide = () -> {
                if (stack.contains(layer)) return;
                view.animate().cancel();
                view.setVisibility(View.GONE);
                view.setAlpha(1f);
                if (drop) { transientLayers.remove(layer); if (view.getParent() == overlay) overlay.removeView(view); }
            };
            if (TvStyle.animationsEnabled() && view.getVisibility() == View.VISIBLE && view.getParent() != null) {
                view.animate().alpha(0f).setDuration(TvStyle.OUT_MS).setInterpolator(TvStyle.EASE).withEndAction(hide).start();
            } else hide.run();
        }
        if (layer == cover) {
            cover = null;
            if (!activity.isFinishing()) activity.finish();
            return;
        }
        // Back to fullscreen: the visible source window is prepared again at once.
        syncState(feedPager(), stack.isEmpty());
    }

    @Override public boolean isOpen(TvUi.Layer layer) { return layer != null && stack.contains(layer); }

    @Override public void openVideoPanel() {
        if (videoPanel == null) { hint("这里没有可以操作的视频"); return; }
        if (feedPager() == null || (kind == TvActivities.Kind.MAIN && nonFeed)) { hint("这里没有可以操作的视频"); return; }
        open(videoPanel);
    }

    @Override public void openChannels() {
        if (channelList != null) open(channelList);
    }

    @Override public void openPage(String key) {
        if (key == null) return;
        try {
            switch (key) {
                case "search": open(search()); return;
                case "profile": open(profile()); return;
                case "settings": open(settings()); return;
                case "login": if (!requireLogin()) hint("暂时无法打开登录"); return;
                default: hint("暂时无法打开"); return;
            }
        } catch (Throwable error) { Log.w(TAG, "page " + key + " failed", error); hint("暂时无法打开"); }
    }

    @Override public boolean requireLogin() {
        try {
            NativeAccount.State state = NativeAccount.read(activity);
            if (state.available && state.loggedIn) return false;
        } catch (Throwable ignored) {}
        if (nativeLoginGate()) return true;
        return NativeAccount.open(activity);
    }

    /** f.b.a.a.a.h0.g.j(activityClass, callback, title, HOST_PROFILE, {method, from}) — the native gate. */
    private boolean nativeLoginGate() {
        try {
            Class<?> helper = Class.forName("f.b.a.a.a.h0.g");
            Class<?> callback = Class.forName("f.b.a.a.a.h0.g$d");
            Class<?> scene = Class.forName("f.b.a.a.a.h0.g$f");
            Method gate = helper.getMethod("j", Class.class, callback, String.class, scene, String[].class);
            if (!Modifier.isStatic(gate.getModifiers())) return false;
            Object sceneValue = scene.getField("HOST_PROFILE").get(null);
            if (loginCallback == null || !callback.isInstance(loginCallback)) {
                InvocationHandler handler = (proxy, method, args) -> {
                    String name = method.getName();
                    if ("equals".equals(name)) return args != null && args.length == 1 && proxy == args[0];
                    if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                    if ("toString".equals(name)) return "TvLoginCallback";
                    return null; // a(): the original caller's pending action is not replayed by us
                };
                loginCallback = Proxy.newProxyInstance(callback.getClassLoader(), new Class<?>[]{callback}, handler);
            }
            gate.invoke(null, activity.getClass(), loginCallback, "扫码登录抖音", sceneValue, new String[]{"click_login", "tv"});
            Log.i(TAG, "native login gate requested");
            return true;
        } catch (Throwable unavailable) {
            Log.w(TAG, "native login gate unavailable: " + unavailable);
            return false;
        }
    }

    // =====================================================================================
    // Pages and listeners
    // =====================================================================================

    private SearchPage search() {
        if (searchPage == null) {
            searchPage = new SearchPage(this);
            searchPage.setListener(this::openAuthor);
        }
        return searchPage;
    }

    private ProfilePage profile() {
        if (profilePage == null) profilePage = new ProfilePage(this);
        return profilePage;
    }

    private SettingsPage settings() {
        if (settingsPage == null) {
            settingsPage = new SettingsPage(this);
            settingsPage.setListener(new SettingsPage.Listener() {
                @Override public void onCleanChanged(boolean clean) { syncState(feedPager(), false); }
            });
        }
        return settingsPage;
    }

    private void openGrid(GridPage page) {
        if (page == null) return;
        transientLayers.add(page);
        open(page);
    }

    private void openAuthor(String uid, String secUid, String nickname) {
        String id = uid == null ? "" : uid;
        if (id.isEmpty() && (secUid == null || secUid.isEmpty())) { hint("暂时无法打开这个用户"); return; }
        Object user = null;
        try {
            View pager = feedPager();
            Object aweme = pager == null || hud == null ? null : hud.currentAweme(pager);
            Object author = aweme == null ? null : aweme.getClass().getMethod("getAuthor").invoke(aweme);
            Object authorUid = author == null ? null : author.getClass().getMethod("getUid").invoke(author);
            if (!id.isEmpty() && id.equals(authorUid)) user = author;
        } catch (Throwable ignored) {}
        String name = nickname == null || nickname.trim().isEmpty() ? "作者作品" : nickname.trim();
        openGrid(user != null ? GridPage.author(this, user) : GridPage.author(this, id, secUid, name));
    }

    private final VideoPanel.Listener panelListener = new VideoPanel.Listener() {
        @Override public void onOpenAuthor(String uid, String secUid, String nickname) { openAuthor(uid, secUid, nickname); }
        @Override public void onOpenMusic(String musicId, String name) { openGrid(GridPage.music(TvControls.this, musicId, name)); }
        @Override public void onOpenTopic(String cid, String name) { openGrid(GridPage.topic(TvControls.this, cid, name)); }
        @Override public void onOnlyPerson(VideoPanel.Person p) { onlyPerson(p); }
        @Override public void onAllFeed() { allFeed(); }
        @Override public void onCleanChanged(boolean clean) { syncState(feedPager(), false); }
    };

    private final LiveRoom.Panel.Listener livePanelListener = this::openAuthor;

    /** 只看某人: a live person enters the room; otherwise the person's works play in DetailActivity. */
    private void onlyPerson(final VideoPanel.Person p) {
        if (p == null) return;
        if (p.live) {
            try {
                for (FollowActions.Item room : FollowActions.items(activity)) {
                    if (!room.title.equals(p.name)) continue;
                    LiveEntry.noteEntry(LiveEntry.ORIGIN_FOLLOW, "我关注的直播");
                    LiveEntry.noteFollowRooms(activity, room.roomId);
                    if (FollowActions.click(activity, room.key)) return;
                }
            } catch (Throwable ignored) {}
        }
        if (p.uid.isEmpty()) { hint("暂时无法打开这个人的作品"); return; }
        final boolean replace = kind == TvActivities.Kind.FEED_DETAIL && onlyMode;
        final String name = p.name.isEmpty() ? "抖音用户" : p.name;
        if (onlySource != null) { try { onlySource.release(); } catch (Throwable ignored) {} }
        final NativeLists.Source[] holder = new NativeLists.Source[1];
        final boolean[] done = {false};
        holder[0] = NativeLists.authorWorks(p.uid, new NativeLists.Callback() {
            @Override public void onLoaded(List<?> items, boolean hasMore) {
                if (done[0] || closed || holder[0] == null) return;
                NativeLists.Card first = null;
                for (Object o : items) if (o instanceof NativeLists.Card) { first = (NativeLists.Card) o; break; }
                if (first == null) {
                    if (!hasMore || !holder[0].more()) { done[0] = true; hint("@" + name + " 还没有作品"); }
                    return;
                }
                done[0] = true;
                pendingOnlyName = name; pendingOnlyAt = SystemClock.uptimeMillis();
                boolean opened = false;
                try { opened = holder[0].open(activity, first); } catch (Throwable ignored) {}
                if (!opened) { pendingOnlyName = null; hint("暂时无法播放这个视频"); return; }
                if (replace) ui.postDelayed(() -> { if (!activity.isFinishing()) activity.finish(); }, 400);
            }
            @Override public void onError(String message) {
                if (done[0]) return;
                done[0] = true;
                hint(message == null || message.isEmpty() ? "加载失败" : message);
            }
        });
        onlySource = holder[0];
    }

    private void allFeed() {
        if (kind == TvActivities.Kind.FEED_DETAIL && onlyMode) { activity.finish(); return; }
        if (hud != null) hud.setOnlyPerson(null);
    }

    // =====================================================================================
    // Keys
    // =====================================================================================

    private boolean dispatch(KeyEvent e) {
        if (e == lastEvent && e.getAction() == lastEventAction && e.getKeyCode() == lastEventCode && e.getRepeatCount() == lastEventRepeat
                && e.getDownTime() == lastEventDown && e.getEventTime() == lastEventTime) return lastResult;
        boolean result;
        try { result = handle(e); }
        catch (Throwable error) { Log.w(TAG, "key handling failed", error); result = false; }
        lastEvent = e; lastEventAction = e.getAction(); lastEventCode = e.getKeyCode(); lastEventRepeat = e.getRepeatCount();
        lastEventDown = e.getDownTime(); lastEventTime = e.getEventTime(); lastResult = result;
        return result;
    }

    private boolean handle(KeyEvent e) {
        if (closed || suspended || !attached) return false;
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN, up = e.getAction() == KeyEvent.ACTION_UP;
        if (up) {
            if (okDown != 0 && isOk(code) && e.getDownTime() == okDown) return releaseOk(e);
            Consumed c = consumed.get(code);
            if (c != null && c.downTime == e.getDownTime()) { consumed.remove(code); return true; }
        }
        if (down && e.getRepeatCount() > 0) {
            Consumed c = consumed.get(code);
            // A held key that already acted on another layer (or the fullscreen host) never repeats into this one.
            if (c != null && c.downTime == e.getDownTime() && c.owner != owner()) return true;
            if (okDown != 0 && isOk(code) && e.getDownTime() == okDown) return repeatOk(e);
        }
        View root = root();
        // The consent overlay is detected by the 4 Hz state sync, not by a full tree walk per key.
        if (root != null && consent && PrivacyControls.hasOverlay(root)) return PrivacyControls.keyOverlay(root, e);
        if (!windowFocus() || ModalNavigation.hasBlockingWindow(activity)) return false;
        TvUi.Layer top = top();
        if (top != null) return layerKey(top, e, down);
        switch (kind) {
            case MAIN: case FEED_DETAIL: return feedKey(e, down);
            case LIVE: return liveKey(e, down);
            case CONTAINER: return ModalNavigation.key(activity, e);
            default: return false;
        }
    }

    private Object owner() { TvUi.Layer top = top(); return top == null ? HOST_OWNER : top; }

    private void consume(KeyEvent e, Object owner) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) consumed.put(e.getKeyCode(), new Consumed(e.getDownTime(), owner));
    }

    private boolean layerKey(TvUi.Layer top, KeyEvent e, boolean down) {
        int code = e.getKeyCode();
        boolean used;
        try { used = top.key(e); } catch (Throwable error) { Log.w(TAG, "layer key failed " + top.getClass().getSimpleName(), error); used = true; }
        if (used) { if (down) consume(e, top); return true; }
        if (top == loginPage) return ModalNavigation.key(activity, e);   // native SMS / check-self steps
        if (isPlayPause(code) && feedPager() != null) { if (down) { consume(e, top); if (e.getRepeatCount() == 0) mediaKey(code); } return true; }
        if (isNavigation(code)) {
            // Never let a navigation key fall through to the native page behind a layer.
            if (down) { consume(e, top); if (isBack(code) && e.getRepeatCount() == 0) close(top); }
            return true;
        }
        return false;
    }

    private boolean liveKey(KeyEvent e, boolean down) {
        int code = e.getKeyCode();
        if (liveRoom != null) {
            boolean used;
            try { used = liveRoom.key(e); } catch (Throwable error) { used = false; }
            if (used) { if (down) consume(e, HOST_OWNER); return true; }
            if (isMenu(code)) {
                if (down) { consume(e, HOST_OWNER); if (e.getRepeatCount() == 0) openLivePanel(); }
                return true;
            }
        }
        return false;   // BACK: native onBackPressed
    }

    private void openLivePanel() {
        if (liveRoom == null) return;
        try { if (livePanel == null) livePanel = liveRoom.panel(livePanelListener); open(livePanel); }
        catch (Throwable error) { hint("暂时无法打开直播菜单"); }
    }

    private boolean feedKey(KeyEvent e, boolean down) {
        int code = e.getKeyCode();
        boolean first = e.getRepeatCount() == 0;
        View pager = feedPager();
        if (pager == null || (kind == TvActivities.Kind.MAIN && nonFeed)) {
            if (kind != TvActivities.Kind.MAIN) {
                if (isBack(code)) { if (down) { consume(e, HOST_OWNER); if (first && !activity.isFinishing()) activity.finish(); } return true; }
                return false;
            }
            // Native grid page under our backdrop: any remote navigation brings the channel list.
            if (isNavigation(code) || isPlayPause(code)) {
                if (down) { consume(e, HOST_OWNER); if (first) openChannels(); }
                return true;
            }
            return false;
        }
        if (hud != null && hud.stripActive() && stripKey(e, code, down, first)) return true;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (TvActivities.isTheater(activity)) {
                    // 短剧: the pager holds the current episode; ↑↓ are the previous / next episode.
                    if (down) { consume(e, HOST_OWNER); if (first) episode(pager, code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_CHANNEL_DOWN ? 1 : -1, e.getEventTime()); }
                    return true;
                }
                if (down) { consume(e, HOST_OWNER); if (first) move(pager, code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_CHANNEL_DOWN ? 1 : -1, e.getEventTime()); }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) { consume(e, HOST_OWNER); seek(code == KeyEvent.KEYCODE_DPAD_RIGHT, e); }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (down && first) beginOk(e);
                return true;
            case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_TV_CONTENTS_MENU: case KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU:
                if (down) { consume(e, HOST_OWNER); if (first) openVideoPanel(); }
                return true;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                if (kind != TvActivities.Kind.MAIN) {
                    // Detail / theater (opened from our grids, search, history, 只看某人): BACK always
                    // returns to where we came from. Native back proved unreliable for single-item routes.
                    if (down) { consume(e, HOST_OWNER); if (first && !activity.isFinishing()) activity.finish(); }
                    return true;
                }
                if (down) { consume(e, HOST_OWNER); if (first) openChannels(); }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (down) { consume(e, HOST_OWNER); if (first) mediaKey(code); }
                return true;
            default:
                return false;
        }
    }

    /**
     * The 关注 avatar strip is up: ← → move between people, 确定 picks (全部 / 进入直播间 / 只看TA),
     * ↑ ↓ 返回 close it. Other keys keep their feed meaning.
     */
    private boolean stripKey(KeyEvent e, int code, boolean down, boolean first) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) { consume(e, HOST_OWNER); hud.stripMove(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1); }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (down) { consume(e, HOST_OWNER); if (first) pickFromStrip(); }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                if (down) { consume(e, HOST_OWNER); if (first) hud.dismissStrip(); }
                return true;
            default:
                return false;
        }
    }

    private void pickFromStrip() {
        FullscreenHud.StripPerson picked = hud.stripPick();
        Object tag = picked == null ? null : picked.tag;
        if (picked == null) { allFeed(); return; }
        if (tag instanceof FollowActions.Item) {
            FollowActions.Item room = (FollowActions.Item) tag;
            boolean accepted;
            try { LiveEntry.noteEntry(LiveEntry.ORIGIN_FOLLOW, "我关注的直播"); LiveEntry.noteFollowRooms(activity, room.roomId); accepted = FollowActions.click(activity, room.key); }
            catch (Throwable unavailable) { accepted = false; }
            if (!accepted) hint("暂时无法进入直播间");
            return;
        }
        if (tag instanceof VideoPanel.Person) { onlyPerson((VideoPanel.Person) tag); return; }
        hint("暂时无法只看这个人");
    }

    /** ↑ on the first video of 关注: bring the avatar strip back for picking. False when nobody to show. */
    private boolean openFollowStrip() {
        ensureFollowing();
        if (hud == null || !stack.isEmpty()) return false;
        showFollowStrip();
        return hud.stripActive();
    }

    // ---- OK: short press = pause/resume, long press = like

    private void beginOk(KeyEvent e) {
        cancelLongPress();
        okDown = e.getDownTime();
        okLong = false;
        long elapsed = Math.max(0, SystemClock.uptimeMillis() - e.getDownTime());
        ui.postDelayed(longPress, Math.max(0, LONG_PRESS_MS - elapsed));
    }

    private boolean repeatOk(KeyEvent e) {
        if (!okLong && e.getEventTime() - e.getDownTime() >= LONG_PRESS_MS) { ui.removeCallbacks(longPress); longPress.run(); }
        return true;
    }

    private boolean releaseOk(KeyEvent e) {
        ui.removeCallbacks(longPress);
        boolean wasLong = okLong;
        okDown = 0; okLong = false;
        if (wasLong || (e.getFlags() & KeyEvent.FLAG_CANCELED) != 0) return true;
        if (!stack.isEmpty()) return true;
        View pager = feedPager();
        if (pager == null) return true;
        if (e.getEventTime() - e.getDownTime() >= LONG_PRESS_MS) likeByLongPress(pager);
        else togglePause(pager);
        return true;
    }

    private final Runnable longPress = () -> {
        if (okDown == 0 || okLong || closed || suspended) return;
        okLong = true;
        View pager = feedPager();
        if (pager != null && stack.isEmpty()) likeByLongPress(pager);
    };

    private void cancelLongPress() { ui.removeCallbacks(longPress); okDown = 0; okLong = false; }

    private void likeByLongPress(View pager) {
        try {
            NativeAccount.State account = NativeAccount.read(activity);
            if (account.available && !account.loggedIn) { if (!requireLogin()) hint("登录后才能点赞"); return; }
        } catch (Throwable ignored) {}
        final VideoActions.Snapshot before = VideoActions.snapshot(pager);
        if (!before.available || !before.canLike) { hint("这条视频暂不支持点赞"); return; }
        SocialActions.Result result = VideoActions.toggleLike(pager, before);
        if (result == SocialActions.Result.ITEM_CHANGED) { hint("视频已切换，请再试一次"); return; }
        if (result != SocialActions.Result.DISPATCHED) { hint("点赞没有成功"); return; }
        if (!before.likeKnown) return;
        final boolean want = !before.liked;
        if (hud != null) hud.likeBurst(want);
        final long deadline = SystemClock.uptimeMillis() + 2500;
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (closed) return;
                View now = feedPager();
                VideoActions.Snapshot after = now == null ? VideoActions.Snapshot.EMPTY : VideoActions.snapshot(now);
                if (after.available && !after.sameItem(before)) return;   // switched away: nothing to report
                if (after.available && after.likeKnown && after.liked == want) return;
                if (SystemClock.uptimeMillis() < deadline) { ui.postDelayed(this, 250); return; }
                hint(want ? "点赞没有成功" : "取消点赞没有成功");
            }
        }, 250);
    }

    private void togglePause(View pager) {
        if (!toggle()) {
            int special = LegacyChromeSuppressor.PAGE_VIDEO;
            try { special = LegacyChromeSuppressor.currentSpecialKind(pager); } catch (Throwable ignored) {}
            long now = SystemClock.uptimeMillis();
            // Original touch fallback, never twice within the native double-tap window (that likes).
            if (special != LegacyChromeSuppressor.PAGE_VIDEO || now - lastTapAt < 700) return;
            lastTapAt = now;
            tapVideo(pager);
        }
        ui.removeCallbacks(pauseCheck);
        ui.postDelayed(pauseCheck, 200);
    }

    private final Runnable pauseCheck = () -> {
        if (closed || suspended || hud == null) return;
        boolean paused = paused();
        if (paused && !lastPaused) { try { hud.showProgress(true); hud.showLongPressHint(); } catch (Throwable ignored) {} }
        lastPaused = paused;
    };

    private void mediaKey(int code) {
        View pager = feedPager();
        if (pager == null) return;
        boolean paused = paused();
        if (code == KeyEvent.KEYCODE_MEDIA_PLAY && !paused) return;
        if (code == KeyEvent.KEYCODE_MEDIA_PAUSE && paused) return;
        togglePause(pager);
    }

    private static boolean pauseOnly() { try { return QualityPolicy.pausePlayback(); } catch (Throwable unavailable) { return false; } }
    private static boolean toggle() { try { return QualityPolicy.togglePlayback(); } catch (Throwable unavailable) { return false; } }
    private static boolean paused() { try { return QualityPolicy.isPaused(); } catch (Throwable unavailable) { return false; } }

    private void tapVideo(View pager) {
        View item = itemView(pager);
        View target = item == null ? null : item.findViewById(LONG_PRESS_LAYOUT);
        if (target == null || !target.isShown()) target = pager;
        long time = SystemClock.uptimeMillis();
        float x = target.getWidth() * .48f, y = target.getHeight() * .43f;
        MotionEvent downEvent = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent upEvent = MotionEvent.obtain(time, time + 40, MotionEvent.ACTION_UP, x, y, 0);
        try { target.dispatchTouchEvent(downEvent); target.dispatchTouchEvent(upEvent); }
        catch (Throwable ignored) {}
        finally { downEvent.recycle(); upEvent.recycle(); }
    }

    // ---- ↑↓ switch, ←→ seek

    /** 短剧 episode switch through the native view model; the pager move only when episodes are unreadable. */
    private void episode(View pager, int delta, long eventTime) {
        switch (TheaterEpisodes.step(activity, delta)) {
            case TheaterEpisodes.SWITCHED: return;
            case TheaterEpisodes.FIRST: hint("已经是第一集"); return;
            case TheaterEpisodes.LAST: hint("已经是最后一集"); return;
            default: move(pager, delta, eventTime);
        }
    }

    private void move(View pager, int delta, long eventTime) {
        try {
            int now = ((Number) pager.getClass().getMethod("getCurrentItem").invoke(pager)).intValue();
            Object adapter = pager.getClass().getMethod("getAdapter").invoke(pager);
            if (adapter == null) { hint("这个页面暂时不能切换视频"); return; }
            int count = ((Number) adapter.getClass().getMethod("getItemCount").invoke(adapter)).intValue();
            int next = now + delta;
            if (next < 0) { if (!(inFollow && openFollowStrip())) hint("已经是第一条"); return; }
            if (next >= count) { hint(count == 0 ? ChannelDirectory.EMPTY_HINT : "正在加载更多"); return; }
            long sequence = ++switchSequence, started = SystemClock.uptimeMillis();
            Log.i(TAG, "remoteSwitch=begin seq=" + sequence + " from=" + now + " to=" + next + " eventAgeMs=" + Math.max(0, started - eventTime));
            // Dual playback keeps the native slide: both videos follow their pages, handoff on settle.
            if (!TransitionPolicy.movePager(pager, next)) { hint("这个页面暂时不能切换视频"); return; }
            Log.i(TAG, "page=" + next + " total=" + count + " animated=true");
            Log.i(TAG, "remoteSwitch=dispatched seq=" + sequence + " pagerCallMs=" + Math.max(0, SystemClock.uptimeMillis() - started));
            if (active == this && stack.isEmpty() && windowFocus()) {
                QualityPolicy.setSourceUpgradeVisible(true);
                try { MediaSourceResolver.prepareVisibleWindow(pager); } catch (Throwable ignored) {}
            }
        } catch (Throwable unavailable) {
            hint("这个页面暂时不能切换视频");
            Log.w(TAG, "pager unavailable");
        }
    }

    private void seek(boolean forward, KeyEvent e) {
        long now = SystemClock.uptimeMillis();
        int repeat = e.getRepeatCount();
        if (repeat > 0 && now - lastSeekAt < SEEK_REPEAT_MS) return;
        lastSeekAt = now;
        int step = repeat >= 30 ? 30000 : repeat >= 12 ? 20000 : 10000;
        boolean ok;
        try { ok = QualityPolicy.seekBy(forward ? step : -step); } catch (Throwable unavailable) { ok = false; }
        if (!ok) { if (repeat == 0) hint("这条视频暂不支持快进"); return; }
        if (hud != null) { try { hud.showProgress(paused()); } catch (Throwable ignored) {} }
    }

    private static boolean isOk(int code) { return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER; }
    private static boolean isMenu(int code) { return code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_TV_CONTENTS_MENU || code == KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU; }
    private static boolean isBack(int code) { return code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE; }
    private static boolean isPlayPause(int code) { return code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PAUSE; }
    private static boolean isNavigation(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_CHANNEL_DOWN:
                return true;
            default:
                return isOk(code) || isMenu(code) || isBack(code);
        }
    }

    // =====================================================================================
    // Helpers
    // =====================================================================================

    private TvUi.Layer top() { return stack.isEmpty() ? null : stack.get(stack.size() - 1); }

    private static View safeView(TvUi.Layer layer) { try { return layer.view(); } catch (Throwable unavailable) { return null; } }

    private boolean consentOverlay() {
        try { View content = root(); return content != null && PrivacyControls.hasOverlay(content); }
        catch (Throwable unavailable) { return false; }
    }

    private boolean windowFocus() {
        try { return activity.getWindow() != null && activity.getWindow().getDecorView().hasWindowFocus(); }
        catch (Throwable unavailable) { return false; }
    }

    private int px(float value) { return TvStyle.px(activity, value); }

    /** Translucent v5 pill (hint / special-page text): 62% dark glass, hairline, white text. */
    private TextView pill(int size) {
        TextView v = TvStyle.text(activity, "", size, TvStyle.INK, false);
        v.setGravity(Gravity.CENTER);
        SmoothRect bg = TvStyle.pill(activity, 0x9e141720);
        bg.setStroke(Math.max(1, px(1.5f)), 0x1fffffff);
        v.setBackground(bg);
        v.setPadding(px(30), px(14), px(30), px(14));
        v.setFocusable(false);
        v.setClickable(false);
        return v;
    }

    /** 0x7f0a0776 when it holds the feed; otherwise the android.R.id.content child holding it. */
    private View shrinkTarget(View pager) {
        View content = activity.findViewById(CONTENT_ID);
        if (content != null && content != overlay && contains(content, pager) && !contains(content, overlay)) return content;
        FrameLayout root = root();
        if (root == null || pager == null) return null;
        View v = pager;
        while (v.getParent() instanceof View && v.getParent() != root) v = (View) v.getParent();
        return v.getParent() == root && v != overlay ? v : null;
    }

    private static boolean contains(View parent, View child) {
        if (parent == null || child == null) return false;
        for (ViewParent p = child.getParent(); p instanceof View; p = p.getParent()) if (p == parent) return true;
        return false;
    }

    /**
     * Compositor-only left viewport (scale + translation with zero pivot) for a right panel; never
     * resizes or recreates the decoder surface. Same math as the former RightViewport: factor
     * clamp(.5..1, (width-drawer-left)/width), left margin, vertically centred, exact restore.
     */
    private static final class Viewport {
        private View target;
        private float sx, sy, pivotX, pivotY, tx, ty;
        private int width, height, drawer, left, generation;
        private boolean shown;
        /** Per-frame callback while the viewport moves (the matte follows the video). */
        Runnable frame;

        private void frame() { if (frame != null) try { frame.run(); } catch (Throwable ignored) {} }

        void show(View content, int width, int height, int drawer, int left, boolean animate) {
            if (content == null || width <= 0 || height <= 0) return;
            boolean targetChanged = content != target;
            if (targetChanged) {
                restore(false);
                target = content;
                sx = content.getScaleX(); sy = content.getScaleY(); pivotX = content.getPivotX(); pivotY = content.getPivotY();
                tx = content.getTranslationX(); ty = content.getTranslationY();
            }
            boolean changed = targetChanged || !shown || this.width != width || this.height != height || this.drawer != drawer || this.left != left;
            shown = true; this.width = width; this.height = height; this.drawer = drawer; this.left = left;
            if (!changed) return;
            float factor = factor(width, drawer + left);
            float x = left + (target.getLeft() + tx + pivotX * (1 - sx)) * factor - target.getLeft();
            float y = height * (1 - factor) / 2 + (target.getTop() + ty + pivotY * (1 - sy)) * factor - target.getTop();
            ++generation;
            target.animate().cancel();
            target.setTranslationX(target.getTranslationX() + target.getPivotX() * (1 - target.getScaleX()));
            target.setTranslationY(target.getTranslationY() + target.getPivotY() * (1 - target.getScaleY()));
            target.setPivotX(0); target.setPivotY(0);
            if (animate && TvStyle.animationsEnabled() && target.isAttachedToWindow())
                target.animate().scaleX(sx * factor).scaleY(sy * factor).translationX(x).translationY(y).setDuration(TvStyle.IN_MS).setInterpolator(TvStyle.EASE)
                        .setUpdateListener(a -> frame()).withEndAction(null).start();
            else { target.setScaleX(sx * factor); target.setScaleY(sy * factor); target.setTranslationX(x); target.setTranslationY(y); frame(); }
        }

        /** Starts the restore once; repeated calls while it animates do not restart it. */
        void hide(boolean animate) { if (!shown) return; shown = false; restore(animate); }

        void release() { shown = false; restore(false); target = null; }

        private void restore(boolean animate) {
            if (target == null) return;
            final View old = target;
            final int token = ++generation;
            old.animate().cancel();
            if (animate && TvStyle.animationsEnabled() && old.isAttachedToWindow()) {
                old.animate().scaleX(sx).scaleY(sy).translationX(tx + pivotX * (1 - sx)).translationY(ty + pivotY * (1 - sy))
                        .setDuration(TvStyle.OUT_MS).setInterpolator(TvStyle.EASE).setUpdateListener(a -> frame())
                        .withEndAction(() -> { if (token == generation && !shown) { exact(old); if (target == old) target = null; } }).start();
            } else { exact(old); target = null; }
        }

        private void exact(View view) {
            view.setScaleX(sx); view.setScaleY(sy); view.setPivotX(pivotX); view.setPivotY(pivotY);
            view.setTranslationX(tx); view.setTranslationY(ty);
        }

        static float factor(int width, int drawer) { return Math.max(.5f, Math.min(1f, (width - drawer) / (float) Math.max(1, width))); }
    }
}
