package org.tv.douyin.patch;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Read-only snapshot of the current native short-video item plus the explicit native dispatches
 * the v5 right panel needs. Every action is delegated to an original click listener or to the
 * original internal-event path, so login, network, privacy and ad checks stay native. A returned
 * {@link SocialActions.Result#DISPATCHED} means the native code ran, never that the server accepted
 * it: callers must re-read {@link #snapshot(View)} to show the real outcome.
 *
 * <p>All methods: main thread only (others return an empty snapshot / WRONG_THREAD). Reflection is
 * fail-safe: a missing member hides that capability instead of throwing.
 *
 * <h3>Verified against smali (source inspection only)</h3>
 * <ul>
 * <li>Item lookup: largest visible {@code ViewPager2}, scrollState 0, {@code getCurrentItem},
 *   recycler child 0, {@code findViewHolderForAdapterPosition}, {@code holder.v()} (public
 *   {@code VideoViewHolder.v()Lcom/ss/android/ugc/aweme/feed/model/Aweme;}) and {@code itemView}
 *   (same path as SocialActions/CommentActions).</li>
 * <li>Aweme: public getAid, getAuthor, getStatistics (f.b.a.a.a.d.m.e getDiggCount()I,
 *   getComemntCount()I, getCollectCount()J), getStatus (f.b.a.a.a.d.m.f isAllowComment()Z),
 *   getMusic (f.b.a.a.a.m0.a.a getMid/getMusicName/getOfflineDesc/getOwnerNickName), getTextExtra
 *   (shortvideo.model.TextExtraStruct getHashTagId/getHashTagName), getChallengeList
 *   (search.model.Challenge getCid/getChallengeName), isRawAd()Z.</li>
 * <li>User: public getUid, getSecUid, getNickname, getAvatarThumb()UrlModel, getFollowStatus()I,
 *   getFollowerCount()I, getAwemeCount()I; public fields liveStatus:I and roomId:J. "Live" uses the
 *   native LiveUtils {@code f.a.a.b.x0.b.b.e(Integer)} (liveStatus==1 and orientation gate), the same
 *   predicate the avatar presenter uses before opening a live room.</li>
 * <li>Follow: performClick on agd 0x7f0a073f (FeedRightAvatarPresenter FollowViewDelegate '+'),
 *   only while it is VISIBLE/enabled/has a listener and getFollowStatus()==0. Native path: d.q() →
 *   m9(x(0xc)) → BaseListFragmentPanel.Y → FollowPresenter.g([uid,1]).</li>
 * <li>Unfollow: {@code VideoViewHolder.d0} (public field, type f.b.a.a.a.d.h.m whose public
 *   {@code m9(Object)} is implemented by BaseListFragmentPanel as {@code Y((x) o)}) receives
 *   {@code new f.b.a.a.a.d.h.x(0x1d, aweme)} (public ctor (ILjava/lang/Object;)V). BaseListFragmentPanel.Y
 *   case 0x1d: network check, login gate, then FollowPresenter.g([authorUid,0]) only when
 *   getFollowStatus()==1. FollowFeedFragmentPanel f.b.a.a.a.d.n.y overrides 0x1d and unfollows the
 *   author of its pager's current item unconditionally. We therefore offer unfollow only for
 *   status 1 on a BaseListFragmentPanel, or status != 0 on the follow-feed panel.</li>
 * <li>Live entry: performClick on deh 0x7f0a19ae (avatar; native listener opens LiveUtils.b(...)
 *   when live, profile otherwise), only offered when LiveUtils.e(liveStatus) is true.</li>
 * </ul>
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>No path above has been exercised in a component harness, a full online run or on a TV.</li>
 * <li>Unfollow by internal event (0x1d) has no visible native trigger on the recommend feed; its
 *   server result (FollowPresenter → Q9/t0 updating User.followStatus) is inferred from smali.</li>
 * <li>followStatus 2 is assumed to mean mutual follow; the base panel does not unfollow it, so the
 *   panel shows it as a non-actionable state outside the follow feed.</li>
 * <li>Whether clean-mode/suppressor ancestors (alpha 0 / INVISIBLE) still let these original
 *   listeners run is assumed (performClick ignores ancestor visibility), not observed.</li>
 * </ul>
 */
public final class VideoActions {
    public static final int FOLLOW_PLUS = 0x7f0a073f, AUTHOR_AVATAR = 0x7f0a19ae;
    private static final String PAGER = "androidx.viewpager2.widget.ViewPager2";
    private static final String VIDEO_HOLDER = "com.ss.android.ugc.aweme.feed.adapter.VideoViewHolder";
    private static final String LIST_PANEL = "com.ss.android.ugc.aweme.feed.panel.BaseListFragmentPanel";
    private static final String FOLLOW_PANEL = "f.b.a.a.a.d.n.y";
    private static final String EVENT = "f.b.a.a.a.d.h.x", LISTENER = "f.b.a.a.a.d.h.m";
    private static final String LIVE_UTILS = "f.a.a.b.x0.b", IMAGE_UTILS = "f.b.a.a.a.m.i";
    private static final int EVENT_UNFOLLOW = 0x1d;
    private static final Map<View, Object> imageBindings = new WeakHashMap<>();
    private VideoActions() {}

    /** One hashtag/challenge of the current video. {@code struct} is the native TextExtraStruct or Challenge. */
    public static final class Topic {
        public final String id, name;
        public final Object struct;
        Topic(String id, String name, Object struct) { this.id = id; this.name = name; this.struct = struct; }
    }

    /** Immutable view of the current item. Counts are -1 when unknown; strings are never null. */
    public static final class Snapshot {
        static final Snapshot EMPTY = new Snapshot(new Draft());
        public final boolean available;
        public final String aid;
        public final String authorUid, authorSecUid, nickname;
        /** Native UrlModel of the author avatar (thumb), or null. Bind with {@link #bindImage}. */
        public final Object avatar;
        public final long followerCount, awemeCount;
        /** Native User.followStatus: 0 none, 1 following, 2 (inferred) mutual; -1 unknown. */
        public final int followStatus;
        public final boolean canFollow, canUnfollow, live, canEnterLive;
        public final long roomId;
        public final long diggCount, commentCount, collectCount;
        public final boolean likeKnown, liked, favoriteKnown, favorited, canLike, canFavorite, canComment;
        public final boolean hasMusic;
        public final String musicId, musicName, musicOffline;
        public final List<Topic> topics;
        public final boolean rawAd;
        /** Pass these to SocialActions/CommentActions as the expected item. */
        public final SocialActions.State social;
        public final CommentActions.State comments;
        final Object aweme;

        private Snapshot(Draft d) {
            available = d.aweme != null; aweme = d.aweme; aid = d.aid;
            authorUid = d.uid; authorSecUid = d.secUid; nickname = d.nickname; avatar = d.avatar;
            followerCount = d.followers; awemeCount = d.works; followStatus = d.followStatus;
            canFollow = d.canFollow; canUnfollow = d.canUnfollow; live = d.live; canEnterLive = d.canEnterLive; roomId = d.roomId;
            diggCount = d.digg; commentCount = d.comment; collectCount = d.collect;
            SocialActions.State s = d.social;
            social = s; comments = d.comments;
            likeKnown = s != null && s.likeKnown; liked = s != null && s.liked;
            favoriteKnown = s != null && s.favoriteKnown; favorited = s != null && s.favorited;
            canLike = s != null && s.available && s.canLike; canFavorite = s != null && s.available && s.canFavorite;
            canComment = d.canComment;
            hasMusic = d.hasMusic; musicId = d.musicId; musicName = d.musicName; musicOffline = d.musicOffline;
            topics = Collections.unmodifiableList(d.topics); rawAd = d.rawAd;
        }
        /** Following in any form (1 or 2). */
        public boolean following() { return followStatus == 1 || followStatus == 2; }
        /** Same native item (aid, or identity when the aid is missing). */
        public boolean sameItem(Snapshot other) {
            if (other == null || !available || !other.available) return false;
            return !aid.isEmpty() && !other.aid.isEmpty() ? aid.equals(other.aid) : aweme == other.aweme;
        }
        boolean matches(Object item) {
            if (!available || item == null) return false;
            String key = string(safeCall(item, "getAid"));
            return !aid.isEmpty() && !key.isEmpty() ? aid.equals(key) : aweme == item;
        }
    }

    private static final class Draft {
        Object aweme, avatar; String aid = "", uid = "", secUid = "", nickname = "";
        long followers = -1, works = -1, roomId = 0, digg = -1, comment = -1, collect = -1; int followStatus = -1;
        boolean canFollow, canUnfollow, live, canEnterLive, canComment, hasMusic, rawAd;
        String musicId = "", musicName = "", musicOffline = "";
        final ArrayList<Topic> topics = new ArrayList<>();
        SocialActions.State social; CommentActions.State comments;
    }

    /**
     * Reads the current item of {@code pager} (the native ViewPager2, or any root containing it).
     * Never dispatches anything. Cheap enough for the 4 Hz layer tick.
     */
    public static Snapshot snapshot(View pager) {
        if (!main() || pager == null) return Snapshot.EMPTY;
        Target t = current(pager);
        if (t == null) return Snapshot.EMPTY;
        Draft d = new Draft();
        d.aweme = t.aweme;
        d.aid = string(safeCall(t.aweme, "getAid"));
        d.rawAd = Boolean.TRUE.equals(safeCall(t.aweme, "isRawAd"));
        View target = t.pager;
        try { d.social = SocialActions.read(target); } catch (Throwable e) { d.social = null; }
        if (d.social != null && !d.social.available) d.social = null;
        try { d.comments = CommentActions.read(target); } catch (Throwable e) { d.comments = null; }
        // Statistics.
        Object stats = safeCall(t.aweme, "getStatistics");
        d.digg = number(safeCall(stats, "getDiggCount"), -1);
        d.comment = number(safeCall(stats, "getComemntCount"), -1);
        d.collect = number(safeCall(stats, "getCollectCount"), -1);
        // Comment availability: the native control must exist and the status must allow comments.
        Object status = safeCall(t.aweme, "getStatus");
        Object allow = safeCall(status, "isAllowComment");
        d.canComment = d.comments != null && d.comments.available && d.comments.canOpen
                && d.aid.equals(d.comments.key) && !Boolean.FALSE.equals(allow);
        // Author.
        Object user = safeCall(t.aweme, "getAuthor");
        if (user != null) {
            d.uid = string(safeCall(user, "getUid"));
            d.secUid = string(safeCall(user, "getSecUid"));
            d.nickname = string(safeCall(user, "getNickname")).trim();
            d.avatar = safeCall(user, "getAvatarThumb");
            d.followers = number(safeCall(user, "getFollowerCount"), -1);
            d.works = number(safeCall(user, "getAwemeCount"), -1);
            d.followStatus = (int) number(safeCall(user, "getFollowStatus"), -1);
            d.roomId = number(safeField(user, "roomId"), 0);
            d.live = isLive(user);
            d.canFollow = d.followStatus == 0 && actionable(t.itemView.findViewById(FOLLOW_PLUS));
            d.canUnfollow = unfollowListener(t, d.followStatus) != null;
            d.canEnterLive = d.live && actionable(t.itemView.findViewById(AUTHOR_AVATAR));
        }
        // Music (native blocks raw ads: '广告视频暂不支持该功能'; a missing mid opens nothing).
        Object music = d.rawAd ? null : safeCall(t.aweme, "getMusic");
        if (music != null) {
            d.musicId = string(safeCall(music, "getMid")).trim();
            String name = string(safeCall(music, "getMusicName")).trim();
            if (name.isEmpty()) {
                String owner = string(safeCall(music, "getOwnerNickName")).trim();
                if (owner.isEmpty()) owner = d.nickname;
                name = owner.isEmpty() ? "视频原声" : "视频原声－@" + owner;
            }
            d.musicName = name;
            d.musicOffline = string(safeCall(music, "getOfflineDesc")).trim();
            d.hasMusic = !d.musicId.isEmpty();
        }
        // Topics: hashtags in the caption first (the native clickable path), then the challenge list.
        HashSet<String> seen = new HashSet<>();
        Object extras = safeCall(t.aweme, "getTextExtra");
        if (extras instanceof List) for (Object s : (List<?>) extras) {
            if (s == null) continue;
            String id = string(safeCall(s, "getHashTagId")).trim(), name = string(safeCall(s, "getHashTagName")).trim();
            if (!id.isEmpty() && !name.isEmpty() && seen.add(id)) d.topics.add(new Topic(id, name, s));
        }
        Object challenges = safeCall(t.aweme, "getChallengeList");
        if (challenges instanceof List) for (Object c : (List<?>) challenges) {
            if (c == null) continue;
            String id = string(safeCall(c, "getCid")).trim(), name = string(safeCall(c, "getChallengeName")).trim();
            if (!id.isEmpty() && !name.isEmpty() && seen.add(id)) d.topics.add(new Topic(id, name, c));
        }
        return new Snapshot(d);
    }

    /** Original like listener (0x7f0a0506) through SocialActions. */
    public static SocialActions.Result toggleLike(View pager, Snapshot expected) {
        if (expected == null || expected.social == null) return SocialActions.Result.UNAVAILABLE;
        try { return SocialActions.toggleLike(pagerOf(pager), expected.social); } catch (Throwable e) { return SocialActions.Result.ERROR; }
    }

    /** Original collect listener (0x7f0a03cf) through SocialActions. */
    public static SocialActions.Result toggleFavorite(View pager, Snapshot expected) {
        if (expected == null || expected.social == null) return SocialActions.Result.UNAVAILABLE;
        try { return SocialActions.toggleFavorite(pagerOf(pager), expected.social); } catch (Throwable e) { return SocialActions.Result.ERROR; }
    }

    /** Clicks the native '+' (agd 0x7f0a073f) when the author is not followed. */
    public static SocialActions.Result follow(View pager, Snapshot expected) {
        if (!main()) return SocialActions.Result.WRONG_THREAD;
        Target t = current(pager);
        if (t == null) return SocialActions.Result.NO_CURRENT_ITEM;
        if (expected != null && !expected.matches(t.aweme)) return SocialActions.Result.ITEM_CHANGED;
        Object user = safeCall(t.aweme, "getAuthor");
        if (number(safeCall(user, "getFollowStatus"), -1) != 0) return SocialActions.Result.UNAVAILABLE;
        View plus = t.itemView.findViewById(FOLLOW_PLUS);
        if (!actionable(plus)) return SocialActions.Result.UNAVAILABLE;
        try { return plus.performClick() ? SocialActions.Result.DISPATCHED : SocialActions.Result.UNAVAILABLE; }
        catch (Throwable nativeFailure) { return SocialActions.Result.ERROR; }
    }

    /** Sends the native unfollow event x(0x1d, aweme) to the holder's panel (see class notes). */
    public static SocialActions.Result unfollow(View pager, Snapshot expected) {
        if (!main()) return SocialActions.Result.WRONG_THREAD;
        Target t = current(pager);
        if (t == null) return SocialActions.Result.NO_CURRENT_ITEM;
        if (expected != null && !expected.matches(t.aweme)) return SocialActions.Result.ITEM_CHANGED;
        Object user = safeCall(t.aweme, "getAuthor");
        Object listener = unfollowListener(t, (int) number(safeCall(user, "getFollowStatus"), -1));
        if (listener == null) return SocialActions.Result.UNAVAILABLE;
        try {
            Object event = Class.forName(EVENT).getConstructor(int.class, Object.class).newInstance(EVENT_UNFOLLOW, t.aweme);
            Class.forName(LISTENER).getMethod("m9", Object.class).invoke(listener, event);
            return SocialActions.Result.DISPATCHED;
        } catch (Throwable failure) { return SocialActions.Result.ERROR; }
    }

    /** Clicks the native author avatar (deh 0x7f0a19ae) when the author is live (native LiveUtils entry). */
    public static SocialActions.Result enterLive(View pager, Snapshot expected) {
        if (!main()) return SocialActions.Result.WRONG_THREAD;
        Target t = current(pager);
        if (t == null) return SocialActions.Result.NO_CURRENT_ITEM;
        if (expected != null && !expected.matches(t.aweme)) return SocialActions.Result.ITEM_CHANGED;
        if (!isLive(safeCall(t.aweme, "getAuthor"))) return SocialActions.Result.UNAVAILABLE;
        View avatar = t.itemView.findViewById(AUTHOR_AVATAR);
        if (!actionable(avatar)) return SocialActions.Result.UNAVAILABLE;
        try { return avatar.performClick() ? SocialActions.Result.DISPATCHED : SocialActions.Result.UNAVAILABLE; }
        catch (Throwable nativeFailure) { return SocialActions.Result.ERROR; }
    }

    /** Circular native avatar view (AvatarImageView); a plain grey circle when the class is missing. */
    public static View avatarView(Context context) {
        View view = null;
        try { view = NativeAccount.createAvatarView(context); } catch (Throwable ignored) {}
        if (view == null) view = new View(context);
        GradientDrawable placeholder = new GradientDrawable();
        placeholder.setShape(GradientDrawable.OVAL);
        placeholder.setColor(0xff2a2f3d);
        view.setBackground(placeholder);
        // Always a circle, whatever rounding the native image hierarchy applies.
        view.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline outline) { outline.setOval(0, 0, v.getWidth(), v.getHeight()); }
        });
        view.setClipToOutline(true);
        view.setFocusable(false);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    /**
     * Binds a native UrlModel through the original async loader f.b.a.a.a.m.i.d(RemoteImageView,
     * UrlModel, int, int, null). Deduplicated per view; no network I/O on this thread.
     */
    public static void bindImage(View view, Object urlModel, int sizePx) {
        if (view == null || urlModel == null || !main()) return;
        if (imageBindings.get(view) == urlModel) return;
        try {
            int size = Math.max(1, Math.min(384, sizePx));
            for (Method m : Class.forName(IMAGE_UTILS).getMethods()) {
                Class<?>[] t = m.getParameterTypes();
                if (m.getName().equals("d") && Modifier.isStatic(m.getModifiers()) && t.length == 5 && t[0].isInstance(view)
                        && t[1].isInstance(urlModel) && t[2] == int.class && t[3] == int.class && !t[4].isPrimitive()) {
                    m.invoke(null, view, urlModel, size, size, null);
                    imageBindings.put(view, urlModel);
                    return;
                }
            }
        } catch (Throwable unavailable) { /* keep placeholder */ }
    }

    /** Native User → its avatar UrlModel (thumb), or null. */
    public static Object avatarOf(Object user) { return safeCall(user, "getAvatarThumb"); }

    // ---------------------------------------------------------------- internals

    private static Object unfollowListener(Target t, int followStatus) {
        if (followStatus != 1 && followStatus != 2) return null;
        if (!isClass(t.holder, VIDEO_HOLDER)) return null;
        Object panel = safeField(t.holder, "d0");
        if (panel == null) return null;
        try { if (!Class.forName(LISTENER).isInstance(panel)) return null; } catch (Throwable e) { return null; }
        if (isClass(panel, FOLLOW_PANEL)) return panel;                       // unfollows unconditionally
        if (isClass(panel, LIST_PANEL) && followStatus == 1) return panel;    // Y(0x1d) requires exactly 1
        return null;
    }

    private static boolean isLive(Object user) {
        if (user == null) return false;
        try {
            Object status = safeField(user, "liveStatus");
            if (!(status instanceof Number)) return false;
            Class<?> type = Class.forName(LIVE_UTILS);
            Object utils = type.getField("b").get(null);
            Object live = type.getMethod("e", Integer.class).invoke(utils, Integer.valueOf(((Number) status).intValue()));
            return Boolean.TRUE.equals(live);
        } catch (Throwable unavailable) { return false; }
    }

    private static final class Target {
        final View pager; final Object holder, aweme; final View itemView;
        Target(View pager, Object holder, Object aweme, View itemView) { this.pager = pager; this.holder = holder; this.aweme = aweme; this.itemView = itemView; }
    }

    private static View pagerOf(View root) {
        if (root == null) return null;
        if (PAGER.equals(root.getClass().getName())) return root;
        View[] best = new View[1]; long[] area = {0};
        findPager(root, best, area);
        return best[0] != null ? best[0] : root;
    }

    private static Target current(View root) {
        View pager = pagerOf(root);
        if (!(pager instanceof ViewGroup) || !PAGER.equals(pager.getClass().getName())) return null;
        try {
            try { if (((Number) call(pager, "getScrollState")).intValue() != 0) return null; }
            catch (NoSuchMethodException older) { /* keep going */ }
            int position = ((Number) call(pager, "getCurrentItem")).intValue();
            View recycler = ((ViewGroup) pager).getChildAt(0);
            if (recycler == null) return null;
            Object holder = recycler.getClass().getMethod("findViewHolderForAdapterPosition", int.class).invoke(recycler, position);
            if (holder == null) return null;
            Object aweme = call(holder, "v");
            Object item = holder.getClass().getField("itemView").get(holder);
            if (aweme == null || !(item instanceof View) || !descendant((View) item, recycler)) return null;
            return new Target(pager, holder, aweme, (View) item);
        } catch (Throwable unsupported) { return null; }
    }

    private static void findPager(View view, View[] best, long[] area) {
        if (view == null || view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f || "carplay-tv-overlay".equals(view.getTag())) return;
        if (PAGER.equals(view.getClass().getName())) {
            Rect visible = new Rect();
            if (view.getGlobalVisibleRect(visible)) {
                long size = (long) visible.width() * visible.height();
                if (size > area[0]) { best[0] = view; area[0] = size; }
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) findPager(group.getChildAt(i), best, area);
        }
    }

    static boolean actionable(View v) { return v != null && v.getVisibility() == View.VISIBLE && v.isEnabled() && v.hasOnClickListeners(); }
    private static boolean descendant(View view, View root) { for (ViewParent p = view.getParent(); p instanceof View; p = p.getParent()) if (p == root) return true; return false; }
    private static boolean main() { return Looper.myLooper() == Looper.getMainLooper(); }
    private static Object call(Object value, String name) throws ReflectiveOperationException { return value.getClass().getMethod(name).invoke(value); }
    static Object safeCall(Object value, String name) {
        if (value == null) return null;
        try { return value.getClass().getMethod(name).invoke(value); } catch (Throwable missing) { return null; }
    }
    static Object safeField(Object value, String name) {
        if (value == null) return null;
        try { return value.getClass().getField(name).get(value); } catch (Throwable missing) { return null; }
    }
    static String string(Object value) { return value instanceof CharSequence ? value.toString() : ""; }
    static long number(Object value, long fallback) { return value instanceof Number ? ((Number) value).longValue() : fallback; }
    static boolean isClass(Object value, String name) {
        if (value == null) return false;
        for (Class<?> t = value.getClass(); t != null; t = t.getSuperclass()) if (name.equals(t.getName())) return true;
        return false;
    }
}
