package org.tv.douyin.patch;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.util.List;

/**
 * v5 live entries (docs/tv-redesign-v5.html screen 09) and the entry record {@link LiveRoom} and the
 * host read afterwards. Static, main thread only. Every entry goes through a native click so the
 * original code builds the real launch Bundle; nothing here starts LivePlayerActivity itself.
 *
 * <h3>Entries and the Bundle each one produces (read from smali)</h3>
 * <ul>
 * <li><b>频道列表“直播 · 分类”</b> → {@link #enterFirstRoom}: performClick on the first bound room
 *   card of the current category grid (f.a.a.a.f.y0, RecyclerView 0x7f0a0c85 =
 *   f.a.a.a.f.y1.u0.t). Cards are holders extending f.a.a.a.f.d2.e0; the standard cards m0
 *   ("big_picture") and s0 ("small_picture") go itemView click → f.a.a.a.f.d2.i → f0.R → S →
 *   e0.N(item, <b>true</b>, …). That branch puts enter_from_merge=live_merge, enter_method=live_cover,
 *   live.intent.extra.ROOM_ID, USER_ID, PULL_STREAM_DATA, PULL_DEFAULT_RESOLUTION, STREAM_TYPE,
 *   EXTRA_STREAM_SR_*, IS_PSEUDO_LIVING (when pseudo) and, importantly, builds a room-list provider
 *   f.a.a.a.f.c2.c over the category's rooms and registers it with e0.t (f.a.a.l.r.h, impl
 *   f.a.a.l.r.n singleton). IHostAction.startLive → LivePlayerActivity$b.b then adds room_id,
 *   argument and EXTRA_USER_ACTION_ENTER_ROOM_TYPE=type_no_feed. LiveRoomFragment.onActivityCreated
 *   has a branch that adopts that registered provider as T, so UP/DOWN across the category is
 *   expected to work. LIVE_FROM_DRAWER / FEED_URL / DRAWER_JUMP_FROM / ENTER_ROOM_IDS are only put on
 *   the N(…, false, …) branch when e0.K or e0.J is set (holders f.a.a.a.f.y1.a1.a and y1.f1.h).</li>
 * <li><b>短视频作者正在直播</b> → {@link #enterAuthorLive}: performClick on the feed avatar
 *   AvatarWithBorderView deh 0x7f0a19ae, whose native listener calls LiveUtils
 *   f.a.a.b.x0.b.b.b(Context, User, false, x0.a) when x0.b.e(User.liveStatus) is true. Its Bundle:
 *   anchor_id, enter_from_merge, enter_method, live.intent.extra.ENTER_TYPE=click,
 *   live.intent.extra.ROOM_ID=User.roomId, start_from_outside, live.intent.extra.ENTER_LIVE_EXTRA,
 *   type_no_feed. No list keys, so the single-room provider f.a.a.a.p2.g (size 1) is expected and
 *   UP/DOWN shows LiveRoom's "这个直播间不能切换，按返回选择其他直播".</li>
 * <li><b>我关注的直播</b>: the host enters through {@link FollowActions} (native skylight click,
 *   f.b.a.a.a.d.p.d.a: ENTER_LIVE_EXTRA {enter_from_merge=homepage_follow, enter_method=video_head},
 *   type_no_feed, no list keys → expected single room) and records it with
 *   {@link #noteEntry}(ORIGIN_FOLLOW, null).</li>
 * </ul>
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>No entry has been observed in a harness, an online run or on a TV. The provider that
 *   LiveRoomFragment.T ends up with for each entry (the onActivityCreated branch condition that
 *   adopts the registered c2.c provider was not traced instruction by instruction) must be checked
 *   online by logging T's class and U.getCount(); LiveRoom reads the real count either way.</li>
 * <li>{@link #enterFirstRoom} treats the entry as successful when the main window loses focus within
 *   4 s of the click (LivePlayerActivity, or a native login screen the original gate opened, came to
 *   the front). If the window keeps focus, onFailure runs with {@link #lastFailure()}
 *   "直播间没有打开". A window that had no focus at click time cannot be verified and counts as sent.</li>
 * <li>The author-live check uses the ring view ach 0x7f0a06a4 (or badge cg 0x7f0a0079) that the
 *   native binder f.b.a.a.a.d.a.a.d shows exactly when x0.b.e(liveStatus) is true;
 *   {@link #isAuthorLive(Object)} evaluates the same predicate on an Aweme model.</li>
 * </ul>
 */
public final class LiveEntry {
    private LiveEntry() {}

    /** Origins for {@link #noteEntry}; the host restores the matching page on BACK. */
    public static final String ORIGIN_CHANNEL = "channel", ORIGIN_FOLLOW = "follow", ORIGIN_VIDEO = "video";

    static final int ID_GRID = 0x7f0a0c85, ID_FEED_AVATAR = 0x7f0a19ae, ID_LIVE_RING = 0x7f0a06a4, ID_LIVE_BADGE = 0x7f0a0079;
    private static final String CARD_HOLDER_CLASS = "f.a.a.a.f.d2.e0", RECYCLER_CLASS = "androidx.recyclerview.widget.RecyclerView";
    private static final String LIVE_UTILS_CLASS = "f.a.a.b.x0.b";
    private static final long BIND_WAIT_MS = 3000, POLL_MS = 100, ENTER_VERIFY_MS = 4000;

    private static Attempt current;
    private static String origin = "", category = "", failure = "";
    private static long enteredAt;

    // ------------------------------------------------------------------ entry record

    /** Record how the next live room is entered (origin one of ORIGIN_*; category = live tab title or null). */
    // ---- our own room list for UP/DOWN when the native room pager holds a single room
    private static long[] rooms = new long[0];
    private static int roomIndex = -1;
    /** Remember the rooms of the list we entered from (channel grid / followed live) and the current one. */
    public static void noteRooms(long[] ids, long current) {
        rooms = ids == null ? new long[0] : ids;
        roomIndex = -1;
        for (int i = 0; i < rooms.length; i++) if (rooms[i] == current) { roomIndex = i; break; }
        if (roomIndex < 0 && rooms.length > 0) roomIndex = 0;
    }
    /** Followed-live entries: the skylight rooms in their native order. */
    public static void noteFollowRooms(Activity activity, long current) {
        try {
            java.util.List<FollowActions.Item> items = FollowActions.items(activity);
            long[] ids = new long[items.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = items.get(i).roomId;
            noteRooms(ids, current);
        } catch (Throwable unavailable) { noteRooms(null, 0); }
    }
    public static int roomCount() { return rooms.length; }
    public static int roomIndex() { return roomIndex; }
    public static final int SWITCH_NO_LIST = -1, SWITCH_EDGE = 0, SWITCH_SENT = 1;
    /**
     * Previous/next room from the remembered list through the native launcher
     * LivePlayerActivity.t.b(Context,long,Bundle) (singleTask: onNewIntent swaps the room fragment).
     * Unverified on a TV: the native card click adds a richer Bundle; we pass an empty one.
     */
    public static int switchRoom(Activity live, int delta) {
        if (rooms.length < 2 || roomIndex < 0) return SWITCH_NO_LIST;
        int target = roomIndex + delta;
        if (target < 0 || target >= rooms.length) return SWITCH_EDGE;
        try {
            Class<?> type = Class.forName("com.bytedance.android.live.base.LivePlayerActivity");
            Object launcher = type.getField("t").get(null);
            launcher.getClass().getMethod("b", android.content.Context.class, long.class, android.os.Bundle.class)
                    .invoke(launcher, live, rooms[target], new android.os.Bundle());
            roomIndex = target;
            return SWITCH_SENT;
        } catch (Throwable unavailable) { return SWITCH_NO_LIST; }
    }
    /** Room ids of the live category grid's paged list (adapter qa.s.j → differ a → PagedList f/g). */
    static long[] gridRooms(View grid) {
        try {
            Object adapter = LiveRoom.call(grid, "getAdapter", new Class<?>[0]);
            Object differ = adapter == null ? null : LiveRoom.field(adapter, "a");
            Object list = differ == null ? null : LiveRoom.field(differ, "f");
            if (!(list instanceof java.util.List)) list = differ == null ? null : LiveRoom.field(differ, "g");
            if (!(list instanceof java.util.List)) return new long[0];
            java.util.List<?> items = (java.util.List<?>) list;
            java.util.ArrayList<Long> ids = new java.util.ArrayList<>();
            int n = Math.min(items.size(), 200);
            for (int i = 0; i < n; i++) {
                Object item = items.get(i);
                Object room = item == null ? null : LiveRoom.call(item, "getRoom", new Class<?>[0]);
                Object id = room == null ? null : LiveRoom.call(room, "getId", new Class<?>[0]);
                if (id instanceof Number && ((Number) id).longValue() > 0 && !ids.contains(((Number) id).longValue())) ids.add(((Number) id).longValue());
            }
            long[] out = new long[ids.size()];
            for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
            return out;
        } catch (Throwable unavailable) { return new long[0]; }
    }
    static long cardRoom(View grid, View card) {
        try {
            Object holder = LiveRoom.call(grid, "getChildViewHolder", new Class<?>[]{View.class}, card);
            Object room = holder == null ? null : LiveRoom.field(holder, "O");
            Object id = room == null ? null : LiveRoom.call(room, "getId", new Class<?>[0]);
            return id instanceof Number ? ((Number) id).longValue() : 0;
        } catch (Throwable unavailable) { return 0; }
    }

    public static void noteEntry(String entryOrigin, String categoryTitle) {
        origin = entryOrigin == null ? "" : entryOrigin;
        category = categoryTitle == null ? "" : categoryTitle;
        enteredAt = SystemClock.uptimeMillis();
    }

    /** ORIGIN_* of the last recorded entry, "" when the room was entered some other (native) way. */
    public static String origin() { return origin; }
    /** Live tab title of the last channel entry ("" otherwise); LiveRoom shows "直播 · <category>". */
    public static String category() { return category; }
    /** SystemClock.uptimeMillis() of the last {@link #noteEntry}, 0 if none. */
    public static long enteredAt() { return enteredAt; }
    /** Forget the entry record (call after the host restored the origin page). */
    public static void clearEntry() { origin = ""; category = ""; enteredAt = 0; }
    /** Chinese reason of the last onFailure (suitable for host.hint), "" if none. */
    public static String lastFailure() { return failure; }
    /** True while {@link #enterFirstRoom} is waiting for the grid or verifying the launch. */
    public static boolean pending() { return current != null; }
    /** Stop a pending {@link #enterFirstRoom} without calling its onFailure. */
    public static void cancel() { if (current != null) current.cancelled = true; current = null; }

    // ------------------------------------------------------------------ channel entry

    /**
     * Enter the first room of the live category that is (or is becoming) foreground in the main
     * Activity. The caller has already selected section 直播 and the tab (NativeActions.selectTab).
     * Polls every 100 ms for up to 3 s until NativeActions reports section 直播, the selected tab key
     * equals {@code categoryKey} ("live:<id>", null/empty = any) and the current y0 grid has a bound
     * e0 card, then performClick()s that card's itemView. onFailure (main thread, at most once) runs
     * when the grid stays empty/unbound, the click is refused, or the main window still has focus 4 s
     * later; {@link #lastFailure()} then holds the reason. A newer call cancels the older one.
     */
    public static void enterFirstRoom(Activity mainActivity, String categoryKey, Runnable onFailure) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> enterFirstRoom(mainActivity, categoryKey, onFailure));
            return;
        }
        cancel();
        failure = "";
        if (mainActivity == null) { fail(null, onFailure, "直播间没有打开"); return; }
        Attempt a = new Attempt(mainActivity, categoryKey == null ? "" : categoryKey, onFailure);
        current = a;
        a.handler.post(a::poll);
    }

    private static final class Attempt {
        final Activity activity;
        final String key;
        final Runnable onFailure;
        final Handler handler = new Handler(Looper.getMainLooper());
        final long deadline = SystemClock.uptimeMillis() + BIND_WAIT_MS;
        long verifyUntil;
        boolean cancelled;
        String reason = "这个分类暂时没有直播";

        Attempt(Activity activity, String key, Runnable onFailure) { this.activity = activity; this.key = key; this.onFailure = onFailure; }

        void poll() {
            if (cancelled || current != this) return;
            try {
                if (activity.isFinishing()) { cancelled = true; current = null; return; }
                if (verifyUntil != 0) { verify(); return; }
                if (!NativeActions.isMainActivity(activity)) { finishFail("直播间没有打开"); return; }
                if (SystemClock.uptimeMillis() > deadline) { finishFail(reason); return; }
                if (!"直播".equals(NativeActions.selectedSection(activity))) { reason = "直播还没有打开"; again(); return; }
                if (!key.isEmpty() && !key.equals(NativeActions.selectedTabKey(activity))) { reason = "这个分类还没有打开"; again(); return; }
                View root = NativeActions.currentContentRoot(activity);
                View grid = root == null ? null : findGrid(root);
                if (grid == null || pendingUpdates(grid)) { reason = "这个分类暂时没有直播"; again(); return; }
                View card = firstCard(grid);
                if (card == null) { reason = "这个分类暂时没有直播"; again(); return; }
                String title = selectedTabTitle(activity);
                boolean focused = activity.hasWindowFocus();
                noteEntry(ORIGIN_CHANNEL, title);
                noteRooms(gridRooms(grid), cardRoom(grid, card));
                boolean sent;
                try { sent = card.performClick(); } catch (Throwable failed) { sent = false; }
                if (!sent) { clearEntry(); finishFail("直播间没有打开"); return; }
                if (!focused) { current = null; return; }
                verifyUntil = SystemClock.uptimeMillis() + ENTER_VERIFY_MS;
                again();
            } catch (Throwable unexpected) {
                finishFail("直播间没有打开");
            }
        }

        void verify() {
            if (!activity.hasWindowFocus()) { current = null; return; }
            if (SystemClock.uptimeMillis() > verifyUntil) { clearEntry(); finishFail("直播间没有打开"); return; }
            again();
        }

        void again() { handler.postDelayed(this::poll, POLL_MS); }

        void finishFail(String why) {
            if (current == this) current = null;
            cancelled = true;
            fail(activity, onFailure, why);
        }
    }

    private static void fail(Activity activity, Runnable onFailure, String why) {
        failure = why == null ? "" : why;
        if (onFailure != null) try { onFailure.run(); } catch (Throwable ignored) {}
    }

    private static String selectedTabTitle(Activity activity) {
        try {
            List<NativeActions.Tab> tabs = NativeActions.availableTabs(activity);
            for (NativeActions.Tab t : tabs) if (t.selected) return t.title;
        } catch (Throwable ignored) {}
        return "";
    }

    /** The y0 grid: RecyclerView 0x7f0a0c85 inside the current tab root, else the first RecyclerView. */
    private static View findGrid(View root) {
        View byId = root.findViewById(ID_GRID);
        if (byId != null && LiveRoom.isClass(byId.getClass(), RECYCLER_CLASS) && byId.getVisibility() == View.VISIBLE) return byId;
        return firstRecycler(root, 0);
    }

    private static View firstRecycler(View v, int depth) {
        if (v == null || depth > 30 || v.getVisibility() != View.VISIBLE) return null;
        if (LiveRoom.isClass(v.getClass(), RECYCLER_CLASS)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View found = firstRecycler(g.getChildAt(i), depth + 1); if (found != null) return found; }
        }
        return null;
    }

    private static boolean pendingUpdates(View grid) {
        Object v = LiveRoom.call(grid, "hasPendingAdapterUpdates");
        return Boolean.TRUE.equals(v) || grid.getWidth() <= 0;
    }

    /** Lowest adapter position direct child whose holder extends e0, has a Room and a click listener. */
    private static View firstCard(View grid) {
        if (!(grid instanceof ViewGroup)) return null;
        ViewGroup g = (ViewGroup) grid;
        View best = null;
        int bestPos = Integer.MAX_VALUE;
        for (int i = 0; i < g.getChildCount(); i++) {
            View child = g.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE || !child.isEnabled() || !child.hasOnClickListeners()) continue;
            Object holder = LiveRoom.call(grid, "getChildViewHolder", new Class<?>[]{View.class}, child);
            if (holder == null || !LiveRoom.isClass(holder.getClass(), CARD_HOLDER_CLASS)) continue;
            if (LiveRoom.field(holder, "O") == null) continue; // e0.O: the bound Room
            Object pos = LiveRoom.call(grid, "getChildAdapterPosition", new Class<?>[]{View.class}, child);
            int p = pos instanceof Number ? ((Number) pos).intValue() : -1;
            if (p < 0) continue;
            if (p < bestPos) { bestPos = p; best = child; }
        }
        return best;
    }

    // ------------------------------------------------------------------ author entry

    /**
     * True when the current feed item's author is live, read from the native ring/badge that the
     * original binder shows only when LiveUtils.e(liveStatus) is true. {@code feedRoot} must be the
     * CURRENT item's view (not the whole pager), so the first avatar found is the right one.
     */
    public static boolean isAuthorLive(View feedRoot) {
        View avatar = feedRoot == null ? null : feedRoot.findViewById(ID_FEED_AVATAR);
        return avatar != null && ringVisible(avatar);
    }

    /** Same predicate on the model: Aweme.getAuthor().liveStatus through LiveUtils x0.b.b.e(Integer). */
    public static boolean isAuthorLive(Object aweme) {
        try {
            Object author = LiveRoom.call(aweme, "getAuthor");
            Object status = LiveRoom.field(author, "liveStatus");
            if (!(status instanceof Integer)) return false;
            Class<?> utils = Class.forName(LIVE_UTILS_CLASS);
            Object instance = utils.getField("b").get(null);
            Object live = utils.getMethod("e", Integer.class).invoke(instance, status);
            return Boolean.TRUE.equals(live);
        } catch (Throwable unavailable) { return false; }
    }

    /**
     * 进入直播间 for a live short-video author: performClick on avatar deh 0x7f0a19ae inside
     * {@code feedRoot} (the current item's view), which the native listener routes to LiveUtils.b(...)
     * when the author is live. Records ORIGIN_VIDEO. Returns false (nothing clicked) when the author is
     * not shown as live or the avatar has no listener.
     */
    public static boolean enterAuthorLive(View feedRoot) {
        View avatar = feedRoot == null ? null : feedRoot.findViewById(ID_FEED_AVATAR);
        if (avatar == null || !ringVisible(avatar) || !avatar.hasOnClickListeners()) return false;
        cancel();
        noteEntry(ORIGIN_VIDEO, null);
        boolean sent;
        try { sent = avatar.performClick(); } catch (Throwable failed) { sent = false; }
        if (!sent) clearEntry();
        return sent;
    }

    /** ach 0x7f0a06a4 / cg 0x7f0a0079 next to the avatar (searched up to two ancestors), own visibility. */
    private static boolean ringVisible(View avatar) {
        View scope = avatar;
        for (int i = 0; i < 3; i++) {
            ViewParent p = scope.getParent();
            if (!(p instanceof View)) break;
            scope = (View) p;
            View ring = scope.findViewById(ID_LIVE_RING);
            if (ring != null && ring.getVisibility() == View.VISIBLE) return true;
            View badge = scope.findViewById(ID_LIVE_BADGE);
            if (badge != null && badge.getVisibility() == View.VISIBLE) return true;
        }
        return false;
    }
}
