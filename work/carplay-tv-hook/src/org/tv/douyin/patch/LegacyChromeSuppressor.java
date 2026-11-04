package org.tv.douyin.patch;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.util.SparseIntArray;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewStub;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The one place that hides the legacy native car UI so no old interface shows under the v5 layers.
 * One instance per Activity. All calls on the main thread (other threads are ignored).
 *
 * <p>Use: construct in the host's install, call {@link #apply(View)} from the host's
 * OnGlobalLayoutListener and from its ~1 Hz tick with the Activity's decor view (or
 * android.R.id.content), call {@link #release()} from the host's release. {@link #apply} walks the
 * attached tree once, skips the overlay ({@value #OVERLAY_TAG}) and every non-VISIBLE subtree, is
 * idempotent (only touches a view whose state differs from the target) and re-applies whatever
 * native code re-showed. A native visibility change triggers a layout pass, so the global-layout
 * call re-hides it before that frame draws; only a native setAlpha() animation can flash until the
 * next tick.
 *
 * <p>Mechanisms. Nothing is ever set GONE and nothing is detached, so every native listener that
 * our code reaches through performClick (sections in the sidebar, like 0x7f0a0506, favourite
 * 0x7f0a03cf, comment 0x7f0a03f6, follow 0x7f0a073f, avatar 0x7f0a19ae, author name 0x7f0a1623,
 * music text 0x7f0a0f1f inside slot 0x7f0a023a, Dux/Carplay tab views) keeps working:
 * <ul>
 * <li>HIDE: alpha 0 (original alpha remembered, restored on release if still 0).</li>
 * <li>COLLAPSE: HIDE plus LayoutParams.height 0 (1 px inside a ConstraintLayout, where 0 would mean
 * match-constraint), original height restored on release.</li>
 * <li>Sidebar: HIDE on 0x7f0a0777 aht plus the sibling Guideline 0x7f0a089b ao6 (looked up in the
 * sidebar's parent, never globally: the profile layout reuses the id) set through public
 * androidx.constraintlayout.widget.Guideline.setGuidelinePercent(F): 0 in landscape (vertical
 * guideline, sidebar left), 1 in portrait (horizontal 0.93 guideline, sidebar below). The original
 * percent is read from public field ConstraintLayout$a.c:F (what setGuidelinePercent writes).</li>
 * </ul>
 *
 * <p>What is hidden (ids verified in work/carplay-tv-patch res/values/public.xml and the layouts):
 * <ul>
 * <li>Everywhere: home CarplayTabLayout sj 0x7f0a02f2 (0x7f0d00b2), discover DuxTabLayout 0x7f0a0521
 * (0x7f0d00c6/00cb), live tab row cw3 0x7f0a1655 and its DuxTabLayout bxq 0x7f0a1032 (f.a.a.a.f.f1
 * field p, layout 0x7f0d03d1), TabLayout cqt 0x7f0a155c (profile 0x7f0d00c0, theater 0x7f0d00dc,
 * SearchContainerFragment f.b.a.a.a.f.a.s 0x7f0d00d8, live SDK layouts 0x7f0d03ef/05cf) and the profile tabs
 * box cqu 0x7f0a155d — all
 * COLLAPSE; profile chrome cc_ 0x7f0a133f, ath 0x7f0a094a, ct5 0x7f0a15e0; car seekbar
 * VideoSeekBarWidget dhf 0x7f0a1a24 and its frame dhl 0x7f0a1a2a (0x7f0d012a); social 更多 awk
 * 0x7f0a09c4 (0x7f0d0071); live start-live buttons oo 0x7f0a0259 / op 0x7f0a025a (f1 fields K/L)
 * and live search icon cdw 0x7f0a1358 (f1 field I); the feed pause overlay byv 0x7f0a105f
 * (VideoViewHolder.pauseContainer: 50% black scrim, mIvPlay a22 and the car voice-guide list by4);
 * the report warning acc 0x7f0a069f (inflated from ViewStub acd 0x7f0a06a0, feedReportWarnllStub).</li>
 * <li>Inside a feed item's info root dor 0x7f0a1b47 (VideoViewHolder_ViewBinding field names):
 * mAdDetailView cc 0x7f0a0075 (ad "查看详情" CTA, holding mAdTitle ch 0x7f0a007a),
 * poiDistanceLayout b1q 0x7f0a10d2, mTxtExtra c7o 0x7f0a17fe, VideoFeedTagView dg5 0x7f0a1a16
 * (inflated from mVideoFeedTagViewStub dg6 0x7f0a1a17), mIvRelieveTag dhj 0x7f0a1a28, and the
 * FeedRootModule (f.b.a.a.a.d.a.c.m) slots nv 0x7f0a023a FeedBottomMusicDetailModule, nu 0x7f0a0239
 * FeedBottomMixModule, aci 0x7f0a06a5 FeedBottomVoiceGuideModule, nz 0x7f0a023e
 * FeedBottomReportModule. TagLayout dho 0x7f0a1a2d and FeedTagLayout acg 0x7f0a06a3 are hidden only
 * on non-ads: on a raw ad (Aweme.isRawAd()) they may carry the ad disclosure, which stays.</li>
 * <li>Main only: sidebar aht 0x7f0a0777 + guideline (above).</li>
 * <li>Live room only ({@link TvActivities.Kind#LIVE}): LiveToolbarWidget root cw0 0x7f0a1652
 * (gift / commerce / interaction buttons, layouts 0x7f0d07a4/07b7). Link-mic containers are NOT
 * hidden: they can hold a co-host's video.</li>
 * <li>Kinds where {@link TvActivities#drawsOwnUi} is true: every instance of
 * com.ss.android.ugc.aweme.carplay.utils.CarStatusView, com.bytedance.ies.dmt.ui.widget.DmtStatusView,
 * com.ss.android.ugc.aweme.common.widget.LoadingStatusView and
 * com.bytedance.android.live.uikit.recyclerview.LoadingStatusView (usually id cmy 0x7f0a14c2, also
 * 0x7f0a0221 in DetailFragment and others; all are self-closing leaf views in the layouts), and
 * every com.ss.android.ugc.aweme.carplay.common.widget.BackView. CONTAINER / REPORT keep them and
 * only get a dark backdrop (android.R.id.content background {@link TvStyle#PAGE_BG}).</li>
 * </ul>
 *
 * <p>Special feed pages (adapter f.b.a.a.a.d.g.n.n(ViewGroup,int): view type 0x3039 →
 * layout 0x7f0d00e5 / holder f.b.a.a.a.w.d.v.a, type -1 → 0x7f0d0064 / VideoErrorViewHolder,
 * type 2 = Aweme.getAwemeType() 2 → 0x7f0d0063 / FeedImageViewHolder) are recognised by a
 * distinctive child id and their touch-only views hidden: end of channel (root ax7 0x7f0a0a03,
 * button btr 0x7f0a0f93 "去推荐看更多", text btu 0x7f0a0f96 "频道内容看完了", image btt 0x7f0a0f95);
 * permission changed (text 0x7f0a05ff "抱歉，当前内容权限已变更，暂时无法查看", count_down_time
 * 0x7f0a0445, cva 0x7f0a1610 "秒后自动切换至下一个内容", swipe hint box no 0x7f0a0233 with dd8
 * "上滑继续看视频", image _h 0x7f0a05dc); image post (Space bnu 0x7f0a0ea7; mBottomView 0x7f0a0221
 * with its touch onClick is hidden). Use {@link #specialKind(View)} / {@link #specialText(View)}
 * to draw our own TV text.
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>Nothing here was run in a harness, the full application or on a television. That like,
 * favourite, comment, follow and section switches still work with these ancestors at alpha 0 /
 * collapsed is inferred from performClick semantics, not observed.</li>
 * <li>CarStatusView state codes: public field g:I, -1 = none (b()), 2 = error (a() tests 2; e(Z)
 * shows the network toast then d() → 2). 0 (f()) = loading and 1 (c()) = empty are inferred from
 * method order and the builder list, not from strings. DmtStatusView / LoadingStatusView states are
 * not read at all.</li>
 * <li>A raw ad's disclosure label is assumed to live in dho/acg; if it lives elsewhere in dor it
 * is untouched anyway (dor itself belongs to FullscreenHud).</li>
 * <li>The image-post page (FeedImageViewHolder) is a still cover; whether native auto-advances it
 * was not checked.</li>
 * <li>Native toasts, PopupWindows (更多 popup) and dialogs (login guide) are separate windows and are
 * out of reach of a view-tree walk.</li>
 * </ul>
 */
public final class LegacyChromeSuppressor {
    public static final String OVERLAY_TAG = "carplay-tv-overlay";

    /** {@link #specialKind} results. */
    public static final int PAGE_VIDEO = 0, PAGE_END = 1, PAGE_UNAVAILABLE = 2, PAGE_IMAGE = 3;
    /** {@link #nativeStatus} results (CarStatusView field g; see class doc for what is inferred). */
    public static final int STATUS_NONE = -1, STATUS_LOADING = 0, STATUS_EMPTY = 1, STATUS_ERROR = 2;

    // ---- verified ids
    static final int SIDEBAR = 0x7f0a0777, GUIDELINE = 0x7f0a089b, ITEM_INFO = 0x7f0a1b47;
    private static final int END_ROOT = 0x7f0a0a03, END_BUTTON = 0x7f0a0f93, END_TEXT = 0x7f0a0f96, END_IMAGE = 0x7f0a0f95;
    private static final int UNAVAILABLE_TEXT = 0x7f0a05ff, UNAVAILABLE_COUNT = 0x7f0a0445, UNAVAILABLE_SWITCH = 0x7f0a1610,
            UNAVAILABLE_SWIPE = 0x7f0a0233, UNAVAILABLE_IMAGE = 0x7f0a05dc;
    private static final int IMAGE_SPACE = 0x7f0a0ea7, IMAGE_BOTTOM = 0x7f0a0221;
    private static final int TAG_LAYOUT = 0x7f0a1a2d, FEED_TAG_LAYOUT = 0x7f0a06a3;
    private static final int LIVE_TOOLBAR = 0x7f0a1652;

    private static final int RULE_NONE = 0, RULE_HIDE = 1, RULE_COLLAPSE = 2, RULE_SIDEBAR = 3;
    private static final SparseIntArray GLOBAL = new SparseIntArray(), IN_INFO = new SparseIntArray(), IN_THEATER = new SparseIntArray();
    static {
        // collapse: tab strips the v5 channel list replaces
        for (int id : new int[]{0x7f0a02f2, 0x7f0a0521, 0x7f0a1655, 0x7f0a1032, 0x7f0a155c, 0x7f0a155d}) GLOBAL.put(id, RULE_COLLAPSE);
        // hide: car chrome / touch-only controls
        for (int id : new int[]{0x7f0a133f, 0x7f0a094a, 0x7f0a15e0, 0x7f0a1a24, 0x7f0a1a2a, 0x7f0a09c4,
                0x7f0a0259, 0x7f0a025a, 0x7f0a1358, 0x7f0a105f, 0x7f0a069f,
                0x7f0a006e /* b9 AdAwemeLayout ad end card */, 0x7f0a0af5 /* a39 first-run 滑动查看更多 guide */}) GLOBAL.put(id, RULE_HIDE);
        GLOBAL.put(SIDEBAR, RULE_SIDEBAR);
        for (int id : new int[]{0x7f0a0075, 0x7f0a10d2, 0x7f0a17fe, 0x7f0a1a16, 0x7f0a1a28,
                0x7f0a023a, 0x7f0a0239, 0x7f0a06a5, 0x7f0a023e, TAG_LAYOUT, FEED_TAG_LAYOUT,
                0x7f0a127c /* b-c car social column */, 0x7f0a0f0f /* bqe avatar + follow */,
                0x7f0a1623 /* cvt author name */, 0x7f0a0187 /* jc caption + 展开 */}) IN_INFO.put(id, RULE_HIDE);
        // 短剧 ImmersivePlayerPanel (layout 0x7f0d0106, root cag): car top bar, transport bar, seekbar, texts, play icon
        for (int id : new int[]{0x7f0a1664, 0x7f0a022b, 0x7f0a137e, 0x7f0a08c8, 0x7f0a0dc7, 0x7f0a0332}) IN_THEATER.put(id, RULE_HIDE);
    }
    private static final int THEATER_PANEL = 0x7f0a12d0, DETAIL_LAYOUT = 0x7f0a12d2, DETAIL_BACK = 0x7f0a018c, DETAIL_TITLE = 0x7f0a1631;

    // walk context bits
    private static final int C_INFO = 1, C_AD = 2, C_END = 4, C_UNAVAILABLE = 8, C_IMAGE = 16, C_THEATER = 32;

    // class categories
    private static final int K_PLAIN = 0, K_STATUS = 1, K_CAR_STATUS = 2, K_BACK = 4, K_RECYCLER = 8, K_PAGER = 16, K_CONSTRAINT = 32;
    private static final Map<Class<?>, Integer> categories = new HashMap<>();
    private static final Map<View, Integer> specialCache = new WeakHashMap<>();
    private static volatile Method childHolder;
    private static final Map<Class<?>, Method> awemeGetters = new HashMap<>();
    private static final Map<Class<?>, Method> adGetters = new HashMap<>();
    private static volatile Field carStatusField;
    private static volatile boolean carStatusFieldMissing;

    private final WeakReference<Activity> activity;
    private final TvActivities.Kind kind;
    private final boolean ownUi;
    private final boolean theater;
    private final Map<View, Float> alphas = new WeakHashMap<>();
    private final Map<View, Integer> heights = new WeakHashMap<>();
    private final Map<View, ItemInfo> items = new WeakHashMap<>();
    private WeakReference<View> guide = new WeakReference<>(null);
    private float guideOriginal = Float.NaN;
    private boolean guideApplied;
    private WeakReference<View> backdrop = new WeakReference<>(null);
    private Drawable backdropOriginal;
    private boolean backdropApplied, applying, released;
    private int status = STATUS_NONE;
    private long statusArea;
    private final Rect rect = new Rect();

    private static final class ItemInfo {
        WeakReference<Object> aweme = new WeakReference<>(null);
        boolean ad;
    }

    public LegacyChromeSuppressor(Activity activity) {
        this.activity = new WeakReference<>(activity);
        this.kind = TvActivities.of(activity);
        this.ownUi = TvActivities.drawsOwnUi(kind);
        this.theater = TvActivities.isTheater(activity);
    }

    public TvActivities.Kind kind() { return kind; }

    public boolean isReleased() { return released; }

    /**
     * Walk {@code root} once and (re)hide every legacy view. Idempotent and cheap; call from the
     * host's global-layout listener and ~1 Hz tick. No-op after {@link #release()}, off the main
     * thread, re-entrantly, or while the Activity is finishing.
     */
    public void apply(View root) {
        if (released || applying || root == null || Looper.myLooper() != Looper.getMainLooper()) return;
        Activity a = activity.get();
        if (a == null || a.isFinishing()) return;
        applying = true;
        try {
            status = STATUS_NONE; statusArea = 0;
            if (kind == TvActivities.Kind.CONTAINER || kind == TvActivities.Kind.REPORT) styleBackdrop(a);
            walk(root, 0);
        } catch (Throwable unexpected) {
            // A native tree we did not anticipate must never crash the page; next pass retries.
        } finally { applying = false; }
    }

    /** Restore every view this instance changed (only where the value is still ours). Terminal. */
    public void release() {
        if (released) return;
        released = true;
        try {
            for (Map.Entry<View, Float> e : alphas.entrySet()) { View v = e.getKey(); if (v != null && v.getAlpha() == 0f) v.setAlpha(e.getValue()); }
            for (Map.Entry<View, Integer> e : heights.entrySet()) {
                View v = e.getKey(); if (v == null) continue;
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                if (lp != null && lp.height == collapsedHeight(v)) { lp.height = e.getValue(); v.setLayoutParams(lp); }
            }
            View g = guide.get();
            if (g != null && guideApplied && !Float.isNaN(guideOriginal)) setPercent(g, guideOriginal);
            View b = backdrop.get();
            if (b != null && backdropApplied) b.setBackground(backdropOriginal);
        } catch (Throwable ignored) {
        } finally {
            alphas.clear(); heights.clear(); items.clear();
            guide = new WeakReference<>(null); backdrop = new WeakReference<>(null); backdropOriginal = null;
        }
    }

    /**
     * Native car status of the largest on-screen CarStatusView seen by the last {@link #apply}
     * (STATUS_NONE when none is showing). Lets the host draw its own loading/empty/error state.
     */
    public int nativeStatus() { return status; }

    // ------------------------------------------------------------------ special pages (static API)

    /** True when {@code holderItem} (a feed ViewHolder.itemView) is an end/unavailable/image page. */
    public static boolean isSpecialPage(View holderItem) { return specialKind(holderItem) != PAGE_VIDEO; }

    /** PAGE_VIDEO / PAGE_END / PAGE_UNAVAILABLE / PAGE_IMAGE for a feed ViewHolder.itemView. Main thread. */
    public static int specialKind(View holderItem) {
        if (holderItem == null) return PAGE_VIDEO;
        Integer cached = specialCache.get(holderItem);
        if (cached != null) return cached;
        int kind = detect(holderItem);
        specialCache.put(holderItem, kind);
        return kind;
    }

    /** TV text for the page the host should show itself; null for a normal video. */
    public static String specialText(View holderItem) { return specialText(specialKind(holderItem)); }

    public static String specialText(int kind) {
        switch (kind) {
            case PAGE_END: return "这个频道看完了，按返回换个频道";
            case PAGE_UNAVAILABLE: return "内容暂时无法查看，按 ↓ 看下一条";
            case PAGE_IMAGE: return "图文作品，按 ↓ 看下一条";
            default: return null;
        }
    }

    /**
     * True when the page has no real Aweme content to decorate (END, UNAVAILABLE): the HUD should
     * draw no rail, caption or progress there, only {@link #specialText}. IMAGE has an Aweme.
     */
    public static boolean isContentless(int kind) { return kind == PAGE_END || kind == PAGE_UNAVAILABLE; }

    /**
     * The current item (ViewHolder.itemView) of a native feed ViewPager2, or null. Uses public
     * ViewPager2.getCurrentItem()I, child 0 RecyclerView.findViewHolderForAdapterPosition(I) and
     * public final RecyclerView$ViewHolder.itemView.
     */
    public static View currentItem(View feedPager) {
        if (!(feedPager instanceof ViewGroup) || ((ViewGroup) feedPager).getChildCount() == 0) return null;
        try {
            int position = ((Number) feedPager.getClass().getMethod("getCurrentItem").invoke(feedPager)).intValue();
            View recycler = ((ViewGroup) feedPager).getChildAt(0);
            Object holder = recycler.getClass().getMethod("findViewHolderForAdapterPosition", int.class).invoke(recycler, position);
            if (holder == null) return null;
            Object item = holder.getClass().getField("itemView").get(holder);
            return item instanceof View ? (View) item : null;
        } catch (Throwable unavailable) { return null; }
    }

    /** {@link #specialKind} of the current item of {@code feedPager}; PAGE_VIDEO when unknown. */
    public static int currentSpecialKind(View feedPager) { return specialKind(currentItem(feedPager)); }

    private static int detect(View item) {
        try {
            if (item.getId() == END_ROOT || item.findViewById(END_BUTTON) != null) return PAGE_END;
            if (item.findViewById(UNAVAILABLE_TEXT) != null || item.findViewById(UNAVAILABLE_SWITCH) != null) return PAGE_UNAVAILABLE;
            if (item.findViewById(IMAGE_SPACE) != null) return PAGE_IMAGE;
        } catch (Throwable ignored) {}
        return PAGE_VIDEO;
    }

    // ------------------------------------------------------------------ walk

    private void walk(View view, int ctx) {
        if (view == null || view.getVisibility() != View.VISIBLE || view instanceof ViewStub) return;
        if (OVERLAY_TAG.equals(view.getTag())) return;
        int id = view.getId();
        int category = category(view.getClass());
        if (rule(view, id, category, ctx)) return; // hidden here: nothing below can draw
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        int childCtx = ctx;
        if (id == ITEM_INFO) childCtx |= C_INFO;
        if (id == THEATER_PANEL && theater) childCtx |= C_THEATER;
        boolean feedList = (category & K_RECYCLER) != 0 && parentIsPager(group);
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            walk(child, feedList ? itemContext(group, child, childCtx) : childCtx);
        }
    }

    /** Applies the rule for one view; true when the view is now hidden (do not descend). */
    private boolean rule(View view, int id, int category, int ctx) {
        int r = GLOBAL.get(id, RULE_NONE);
        if (r == RULE_SIDEBAR) {
            if (kind != TvActivities.Kind.MAIN) return false;
            hide(view); sidebarGuide(view); return true;
        }
        if (r == RULE_COLLAPSE) { collapse(view); return true; }
        if (r == RULE_HIDE) { hide(view); return true; }
        if ((ctx & C_INFO) != 0) {
            int info = IN_INFO.get(id, RULE_NONE);
            if (info != RULE_NONE) {
                if ((ctx & C_AD) != 0 && (id == TAG_LAYOUT || id == FEED_TAG_LAYOUT)) {
                    unhide(view); // ad disclosure stays, also when a recycled item was a non-ad before
                    return false;
                }
                hide(view); return true;
            }
        }
        if ((ctx & C_END) != 0 && (id == END_BUTTON || id == END_TEXT || id == END_IMAGE)) { hide(view); return true; }
        if ((ctx & C_UNAVAILABLE) != 0 && (id == UNAVAILABLE_TEXT || id == UNAVAILABLE_COUNT || id == UNAVAILABLE_SWITCH
                || id == UNAVAILABLE_SWIPE || id == UNAVAILABLE_IMAGE)) { hide(view); return true; }
        if ((ctx & C_IMAGE) != 0 && id == IMAGE_BOTTOM) { hide(view); return true; }
        if (kind == TvActivities.Kind.LIVE && id == LIVE_TOOLBAR) { hide(view); return true; }
        if ((ctx & C_THEATER) != 0 && IN_THEATER.get(id, RULE_NONE) != RULE_NONE) { hide(view); return true; }
        // DetailActivity: car back arrow jh and hot-spot title cv7 (cai > ConstraintLayout > {jh, cv7});
        // jh is not a BackView class and its alpha is animated natively, so it is re-hidden every pass.
        if (kind == TvActivities.Kind.FEED_DETAIL && (id == DETAIL_BACK || id == DETAIL_TITLE) && grandParentId(view) == DETAIL_LAYOUT) { hide(view); return true; }
        if (ownUi && (category & (K_STATUS | K_BACK)) != 0) {
            if ((category & K_CAR_STATUS) != 0) noteStatus(view);
            hide(view); return true;
        }
        return false;
    }

    private static int grandParentId(View v) {
        android.view.ViewParent p = v.getParent(); p = p == null ? null : p.getParent();
        return p instanceof View ? ((View) p).getId() : View.NO_ID;
    }

    private int itemContext(View recycler, View item, int ctx) {
        int special = specialKind(item);
        if (special == PAGE_END) ctx |= C_END;
        else if (special == PAGE_UNAVAILABLE) ctx |= C_UNAVAILABLE;
        else if (special == PAGE_IMAGE) ctx |= C_IMAGE;
        if (special != PAGE_END && isAd(recycler, item)) ctx |= C_AD;
        return ctx;
    }

    /** Raw-ad check of the item's Aweme (holder.v().isRawAd()), cached per bound Aweme. */
    private boolean isAd(View recycler, View item) {
        ItemInfo info = items.get(item);
        if (info == null) { info = new ItemInfo(); items.put(item, info); }
        try {
            Method holderOf = childHolder;
            if (holderOf == null) {
                Class<?> type = Class.forName("androidx.recyclerview.widget.RecyclerView");
                holderOf = type.getMethod("getChildViewHolder", View.class);
                childHolder = holderOf;
            }
            if (!holderOf.getDeclaringClass().isInstance(recycler)) return false;
            Object holder = holderOf.invoke(recycler, item);
            if (holder == null) return false;
            Method v = cached(awemeGetters, holder.getClass(), "v");
            Object aweme = v == null ? null : v.invoke(holder);
            if (aweme == null) { info.aweme = new WeakReference<>(null); info.ad = false; return false; }
            if (info.aweme.get() != aweme) {
                Method ad = cached(adGetters, aweme.getClass(), "isRawAd");
                info.ad = ad != null && Boolean.TRUE.equals(ad.invoke(aweme));
                info.aweme = new WeakReference<>(aweme);
            }
            return info.ad;
        } catch (Throwable unknown) { return false; }
    }

    private static Method cached(Map<Class<?>, Method> cache, Class<?> type, String name) {
        if (cache.containsKey(type)) return cache.get(type);
        Method method = null;
        try { method = type.getMethod(name); } catch (Throwable missing) { method = null; }
        cache.put(type, method);
        return method;
    }

    private void noteStatus(View view) {
        try {
            if (carStatusFieldMissing) return;
            Field field = carStatusField;
            if (field == null) {
                Class<?> type = view.getClass();
                while (type != null && !"com.ss.android.ugc.aweme.carplay.utils.CarStatusView".equals(type.getName())) type = type.getSuperclass();
                if (type == null) return;
                field = type.getField("g");
                if (field.getType() != int.class) { carStatusFieldMissing = true; return; }
                carStatusField = field;
            }
            int code = field.getInt(view);
            if (code < 0 || !view.getGlobalVisibleRect(rect)) return;
            long area = (long) rect.width() * rect.height();
            if (area > statusArea) { statusArea = area; status = code > STATUS_ERROR ? STATUS_ERROR : code; }
        } catch (NoSuchFieldException missing) { carStatusFieldMissing = true;
        } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ mechanisms

    private void hide(View view) {
        float alpha = view.getAlpha();
        if (alpha != 0f) { alphas.put(view, alpha); view.setAlpha(0f); }
    }

    /** Undo {@link #hide} for a view whose rule no longer applies (recycled feed item). */
    private void unhide(View view) {
        Float original = alphas.remove(view);
        if (original != null && view.getAlpha() == 0f) view.setAlpha(original);
    }

    private void collapse(View view) {
        hide(view);
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp == null) return;
        int target = collapsedHeight(view);
        if (lp.height != target) { heights.put(view, lp.height); lp.height = target; view.setLayoutParams(lp); }
    }

    private static int collapsedHeight(View view) {
        ViewParent parent = view.getParent();
        return parent != null && (category(parent.getClass()) & K_CONSTRAINT) != 0 ? 1 : 0;
    }

    private void sidebarGuide(View sidebar) {
        ViewParent parent = sidebar.getParent();
        if (!(parent instanceof View)) return;
        View g = ((View) parent).findViewById(GUIDELINE);
        if (g == null) return;
        Activity a = activity.get();
        boolean portrait = a != null && a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        float target = portrait ? 1f : 0f;
        float current = percent(g);
        if (guide.get() != g) {
            guide = new WeakReference<>(g); guideApplied = false;
            guideOriginal = !Float.isNaN(current) ? current : geometryPercent(sidebar, (View) parent, portrait);
        }
        if (!Float.isNaN(current)) {
            if (current == target) { guideApplied = true; return; }
            guideOriginal = current; // native moved it again; that is the value to restore
        } else if (guideApplied) return; // unreadable: set once, never loop on requestLayout
        if (setPercent(g, target)) guideApplied = true;
    }

    private static float percent(View guideline) {
        try {
            Object lp = guideline.getLayoutParams();
            if (lp == null) return Float.NaN;
            Field field = lp.getClass().getField("c");
            return field.getType() == float.class ? field.getFloat(lp) : Float.NaN;
        } catch (Throwable unreadable) { return Float.NaN; }
    }

    private static float geometryPercent(View sidebar, View parent, boolean portrait) {
        int total = portrait ? parent.getHeight() : parent.getWidth();
        if (total <= 0) return Float.NaN;
        return portrait ? sidebar.getTop() / (float) total : sidebar.getWidth() / (float) total;
    }

    private static boolean setPercent(View guideline, float value) {
        try { guideline.getClass().getMethod("setGuidelinePercent", float.class).invoke(guideline, value); return true; }
        catch (Throwable unavailable) { return false; }
    }

    private void styleBackdrop(Activity a) {
        if (backdropApplied) return;
        View content = a.findViewById(android.R.id.content);
        if (content == null) return;
        backdrop = new WeakReference<>(content);
        backdropOriginal = content.getBackground();
        content.setBackground(new ColorDrawable(TvStyle.PAGE_BG));
        backdropApplied = true;
    }

    private static boolean parentIsPager(View recycler) {
        ViewParent parent = recycler.getParent();
        return parent != null && (category(parent.getClass()) & K_PAGER) != 0;
    }

    private static int category(Class<?> type) {
        Integer known = categories.get(type);
        if (known != null) return known;
        int value = K_PLAIN;
        for (Class<?> t = type; t != null && t != View.class && t != Object.class; t = t.getSuperclass()) {
            switch (t.getName()) {
                case "com.ss.android.ugc.aweme.carplay.utils.CarStatusView": value |= K_STATUS | K_CAR_STATUS; break;
                case "com.bytedance.ies.dmt.ui.widget.DmtStatusView":
                case "com.ss.android.ugc.aweme.common.widget.LoadingStatusView":
                case "com.bytedance.android.live.uikit.recyclerview.LoadingStatusView": value |= K_STATUS; break;
                case "com.ss.android.ugc.aweme.carplay.common.widget.BackView": value |= K_BACK; break;
                case "androidx.recyclerview.widget.RecyclerView": value |= K_RECYCLER; break;
                case "androidx.viewpager2.widget.ViewPager2": value |= K_PAGER; break;
                case "androidx.constraintlayout.widget.ConstraintLayout": value |= K_CONSTRAINT; break;
                default: break;
            }
        }
        categories.put(type, value);
        return value;
    }

    /** Drops cache entries of detached feed items (WeakHashMap does the rest). Optional. */
    public void trim() {
        Iterator<Map.Entry<View, ItemInfo>> it = items.entrySet().iterator();
        while (it.hasNext()) { View v = it.next().getKey(); if (v == null || !v.isAttachedToWindow()) it.remove(); }
    }
}
