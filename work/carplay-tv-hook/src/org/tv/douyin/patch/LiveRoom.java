package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * v5 live room controller (docs/tv-redesign-v5.html screen 08). Not a stack layer: the host installs
 * one instance while the current Activity is {@code com.bytedance.android.live.base.LivePlayerActivity}
 * ({@link #applies(Activity)}), adds {@link #view()} to its overlay, forwards every remote key to
 * {@link #key(KeyEvent)} BEFORE native dispatch whenever no layer is open, calls {@link #refresh()} at
 * about 4 Hz and {@link #release()} when the Activity goes away. All calls on the main thread.
 *
 * <p>Keys: UP / CHANNEL_UP = previous room, DOWN / CHANNEL_DOWN = next room (native
 * {@code LiveVerticalViewPager.setCurrentItemWithDefaultVelocity}); LEFT / RIGHT toggle danmaku; OK
 * shows the info overlay for 3 s. All of these are consumed in every action (DOWN, repeats and UP) so
 * {@code LiveVerticalViewPager.dispatchKeyEvent}, which arrow-scrolls on DPAD_LEFT/RIGHT, never sees
 * them. MENU and BACK are not consumed: the host opens {@link Panel} on MENU and lets native
 * {@code LivePlayerActivity.onBackPressed} run on BACK (origin restore is the host's job, see
 * {@link LiveEntry#origin()}).
 *
 * <p>Overlay: top-left pill (avatar 64, anchor name 28 bold, red 直播 tag + "N人在看" 20, red 关注 pill
 * or soft 已关注), top-right pill "直播 · 分类　i / n", both inside the 96×54 safe area. Shown on OK, on
 * every room change and after a room switch; hidden 3 s later (180/150 ms transform+alpha).
 *
 * <p>Native chrome on the room's view tree (LiveRoomFragment.getView, i.e. the current page and its
 * pre-loaded neighbours) is hidden with alpha 0 and restored on {@link #release()}: every
 * LiveToolbarWidget button (cw0 0x7f0a1652, hidden through its row bk 0x7f0a0055 when that is the
 * parent), the comment input CommentWidget root zi 0x7f0a03fd, link-mic containers bxy 0x7f0a103a,
 * ccr 0x7f0a132b, zw 0x7f0a040b, bp2 0x7f0a0eff, dhx 0x7f0a1a36, avw 0x7f0a09a8, b0m 0x7f0a10a6,
 * bt5 0x7f0a0fa1, and the OvalFollowWidget / NewAnimOvalFollowWidget capsule (the parent of agq
 * 0x7f0a074c that also holds avatar apk 0x7f0a08ad). The capsule stays clickable for 关注主播.
 * Danmaku (PublicScreenTetromino's MonitorRelativeLayout bnh 0x7f0a0e9a, which holds
 * LiveMessageRecyclerView bnl 0x7f0a0e9e) stays native at bottom-left, at 90% alpha and its height
 * capped to about five message lines; it is only hidden when the viewer turns danmaku off.
 *
 * <p>Native members (all verified in smali, public): LivePlayerActivity.j:Fragment (LiveRoomFragment);
 * LiveRoomFragment.N:LiveVerticalViewPager, .U:f.a.a.a.b.u4.b (getCount()I), .uc()Lf/a/a/l/p/e/m;
 * (current LivePlayFragment); LiveVerticalViewPager.getCurrentItem()I,
 * setCurrentItemWithDefaultVelocity(I)V, q0:Z / r0:Z (native canScroll / canScrollByRecord, both
 * checked by its touch handling, default true); LivePlayFragment.e()Room (falls back to field Q0),
 * .T:DataCenter; DataCenter.put(String,Object) / get(String); Room.getId()J, getOwner(), getTitle(),
 * getUserCount()I; live User.getId()J, getSecUid(), getNickName(), isFollowing()Z (followStatus 1 or
 * 2), getAvatarThumb()ImageModel.getUrls(). OvalFollowWidget binds its follow click
 * (OvalFollowWidget$a case 1) on ImageView ago 0x7f0a074a inside agq. PublicScreenTetromino observes
 * "cmd_live_text_visible" and sets bnh GONE/VISIBLE (smali_classes5/r5 case 1).
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>Nothing here has run in a harness, a full online run or on a TV; every path is from smali.</li>
 * <li>Whether UP/DOWN has more than one room depends on the provider LiveRoomFragment.T picked from
 *   the entry Bundle (see {@link LiveEntry}); this class only reads U.getCount() and shows
 *   "这个直播间不能切换，按返回选择其他直播" when it is 1. Remote-driven
 *   setCurrentItemWithDefaultVelocity is the same call the native AutoPageChangeManager path uses,
 *   but has not been observed switching rooms on a TV.</li>
 * <li>"cmd_live_text_visible" is only honoured natively when Room.mRoomAuthStatus.enableChat is true;
 *   the bnh visibility fallback is therefore always applied as well. That LivePlayFragment.T is the
 *   same DataCenter the interaction widgets observe was read from the report, not traced.</li>
 * <li>"N人在看" prefers DataCenter "data_member_count" (Integer, written by LiveRoomWatchUserWidget
 *   when that widget is loaded) and falls back to Room.getUserCount(), which is the count at entry.</li>
 * <li>The five-line danmaku cap estimates a line from the shortest bound message row; native height
 *   commands ("cmd_data_interact_public_screen_height_change") may resize bnh and are re-capped on
 *   the next 1 Hz pass. Width and position stay native.</li>
 * <li>Alpha-0 hiding is re-applied once per second; a native alpha animation can briefly show a
 *   widget. Views stay focusable natively (this class consumes the D-pad, so that is harmless unless
 *   another component walks native focus). SurfaceViews inside hidden link-mic containers, if any,
 *   would not be hidden by alpha.</li>
 * <li>关注主播 performs the hidden capsule's own click; success is reported only when the owner's
 *   User.isFollowing() turns true within 2.5 s. Unfollow is not offered (the capsule has no unfollow).
 *   点赞 and 清晰度 from the spec's panel list are omitted: no native live-like or live-quality entry
 *   was verified, and the spec says unsupported actions are not shown.</li>
 * <li>主播主页 hands the live User id / sec_uid to the host's author grid; that the live User id equals
 *   the short-video User uid is assumed (same account system), not verified.</li>
 * <li>Portrait streams keep the native layout; the spec's blurred side fill is not implemented here.</li>
 * </ul>
 */
public final class LiveRoom {

    public static final String ACTIVITY_CLASS = "com.bytedance.android.live.base.LivePlayerActivity";
    private static final String ROOM_FRAGMENT_CLASS = "com.bytedance.android.livesdk.chatroom.LiveRoomFragment";
    private static final String PAGER_CLASS = "com.bytedance.android.livesdk.widget.LiveVerticalViewPager";
    private static final String ROOM_CLASS = "com.bytedance.android.livesdkapi.depend.model.live.Room";

    static final int ID_PUBLIC_SCREEN = 0x7f0a0e9a, ID_MESSAGE_LIST = 0x7f0a0e9e;
    static final int ID_TOOLBAR_BUTTON = 0x7f0a1652, ID_TOOLBAR_ROW = 0x7f0a0055, ID_COMMENT_INPUT = 0x7f0a03fd;
    static final int ID_FOLLOW_AREA = 0x7f0a074c, ID_FOLLOW_BUTTON = 0x7f0a074a, ID_CAPSULE_AVATAR = 0x7f0a08ad;
    static final int[] LINK_MIC = {0x7f0a103a, 0x7f0a132b, 0x7f0a040b, 0x7f0a0eff, 0x7f0a1a36, 0x7f0a09a8, 0x7f0a10a6, 0x7f0a0fa1};

    private static final String KEY_TEXT_VISIBLE = "cmd_live_text_visible", KEY_MEMBER_COUNT = "data_member_count";
    private static final String PREFS = "tv_live", PREF_DANMAKU = "danmaku";
    private static final long INFO_MS = 3000, FOLLOW_VERIFY_MS = 2500;
    private static final float DANMAKU_ALPHA = .9f;

    /** True when {@code activity} is (a subclass of) the native live player Activity. */
    public static boolean applies(Activity activity) { return activity != null && isClass(activity.getClass(), ACTIVITY_CLASS); }

    /** One read of the current room. Fields are empty / -1 / false when unknown. */
    public static final class Snapshot {
        public static final Snapshot EMPTY = new Snapshot(false, 0, "", "", "", "", "", -1, -1, 0, false, false, false, true);
        /** A LivePlayFragment with a Room is current. */
        public final boolean available;
        public final long roomId;
        /** Anchor nickname, live User id as decimal string, sec_uid, room title, first avatar URL. */
        public final String anchor, uid, secUid, title, avatarUrl;
        /** Viewer count (-1 unknown). */
        public final long viewers;
        /** Zero-based pager index and adapter count (-1 unknown). */
        public final int index, count;
        public final boolean following, followKnown, canScroll, danmaku;
        Snapshot(boolean available, long roomId, String anchor, String uid, String secUid, String title, String avatarUrl,
                 long viewers, int index, int count, boolean following, boolean followKnown, boolean canScroll, boolean danmaku) {
            this.available = available; this.roomId = roomId; this.anchor = anchor; this.uid = uid; this.secUid = secUid;
            this.title = title; this.avatarUrl = avatarUrl; this.viewers = viewers; this.index = index; this.count = count;
            this.following = following; this.followKnown = followKnown; this.canScroll = canScroll; this.danmaku = danmaku;
        }
    }

    /** One MENU panel row. {@link #key} is "follow", "danmaku" or "profile". */
    public static final class Row {
        public final String key, icon, label, value;
        /** Activated state (following / danmaku on): the icon is drawn filled/accented. */
        public final boolean on;
        Row(String key, String icon, String label, String value, boolean on) { this.key = key; this.icon = icon; this.label = label; this.value = value; this.on = on; }
        String signature() { return key + "|" + icon + "|" + label + "|" + value + "|" + on; }
    }

    private final TvUi.Host host;
    private final Activity activity;
    private final FrameLayout root;
    private final LinearLayout info;
    private final View avatar;
    private final TextView name, viewers, follow, channel;
    private final Map<View, Float> hidden = new WeakHashMap<>();
    private final Map<View, Integer> cappedHeights = new WeakHashMap<>();
    private final Map<View, Float> danmakuAlpha = new WeakHashMap<>();
    private final Map<View, Boolean> danmakuHiddenByUs = new WeakHashMap<>();
    private final Runnable hideInfo = this::hideInfoNow;
    private boolean danmaku, released, infoShown;
    private Object lastFragment, lastDataCenter, lastPage;
    private long lastRoomId = Long.MIN_VALUE;
    private int lastIndex = Integer.MIN_VALUE, tick;
    private long followDeadline, followRoomId;
    private String boundAvatar = "";

    public LiveRoom(TvUi.Host host) {
        this.host = host;
        this.activity = host.activity();
        Context c = activity;
        danmaku = readDanmakuPref(c);
        root = new FrameLayout(c);
        root.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setClipChildren(false);
        root.setFocusable(false);
        root.setClickable(false);
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        info = TvStyle.line(c);
        info.setPadding(px(10), px(10), px(12), px(10));
        info.setBackground(glass(c));
        avatar = HistoryImages.create(c);
        round(avatar);
        info.addView(avatar, new LinearLayout.LayoutParams(px(64), px(64)));
        LinearLayout col = TvStyle.column(c);
        name = single(TvStyle.text(c, "", 28, TvStyle.INK, true));
        name.setMaxWidth(px(520));
        col.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout sub = TvStyle.line(c);
        sub.addView(liveTag(c), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        viewers = TvStyle.digits(single(TvStyle.text(c, "", 20, 0xffc3c9d6, false)));
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vp.leftMargin = px(12);
        sub.addView(viewers, vp);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = px(6);
        col.addView(sub, sp);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = px(16);
        info.addView(col, cp);
        follow = TvStyle.text(c, "关注", 24, TvStyle.INK, true);
        follow.setGravity(Gravity.CENTER);
        follow.setSingleLine(true);
        follow.setPadding(px(24), 0, px(24), 0);
        follow.setBackground(TvStyle.pill(c, TvStyle.BRAND));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(52));
        fp.leftMargin = px(26);
        info.addView(follow, fp);
        FrameLayout.LayoutParams ip = TvStyle.frame(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT);
        ip.leftMargin = px(TvStyle.SAFE_X);
        ip.topMargin = px(TvStyle.SAFE_Y);
        root.addView(info, ip);

        channel = single(TvStyle.text(c, "", 24, TvStyle.INK, false));
        channel.setPadding(px(24), px(12), px(24), px(12));
        channel.setBackground(glass(c));
        FrameLayout.LayoutParams chp = TvStyle.frame(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT);
        chp.rightMargin = px(TvStyle.SAFE_X);
        chp.topMargin = px(TvStyle.SAFE_Y);
        root.addView(channel, chp);

        info.setVisibility(View.GONE);
        channel.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------------ host API

    /** Our overlay (info pill + channel pill). The host adds it to {@link TvUi.Host#overlay()} once. */
    public View view() { return root; }

    /**
     * Remote key, called before native dispatch while no layer is open. Returns true (consumed) for
     * UP/DOWN/LEFT/RIGHT/OK/CHANNEL_UP/CHANNEL_DOWN in every action; false for everything else
     * (MENU, BACK, volume, media keys).
     */
    public boolean key(KeyEvent event) {
        if (released || event == null) return false;
        int code = event.getKeyCode();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_CHANNEL_DOWN:
                break;
            default:
                return false;
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() > 0) return true;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_CHANNEL_UP: switchRoom(-1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_CHANNEL_DOWN: switchRoom(1); break;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT: toggleDanmaku(); break;
            default: showInfo(); break;
        }
        return true;
    }

    /**
     * ~4 Hz while the live Activity is foreground: detects room/fragment changes (shows the overlay),
     * re-applies chrome hiding (1 Hz, or at once after a change), keeps the danmaku state on the
     * current page and reports the result of a pending 关注.
     */
    public void refresh() {
        if (released) return;
        tick++;
        Object fragment = roomFragment();
        boolean changed = false;
        if (fragment != lastFragment) {
            // singleTask onNewIntent replaced the room fragment: a new entry.
            lastFragment = fragment; lastRoomId = Long.MIN_VALUE; lastIndex = Integer.MIN_VALUE; lastDataCenter = null; lastPage = null;
            changed = true;
        }
        Object page = page(fragment);
        Object room = room(page);
        long id = room == null ? 0 : longCall(room, "getId", 0);
        int index = index(pager(fragment));
        if (page != lastPage) { lastPage = page; changed = true; }
        if (room != null && (id != lastRoomId || index != lastIndex)) {
            // Entering a room and every room change shows the info pills for 3 s.
            lastRoomId = id; lastIndex = index;
            changed = true;
            showInfo();
        }
        Object dc = dataCenter(page);
        if (dc != null && dc != lastDataCenter) {
            lastDataCenter = dc;
            if (!danmaku) put(dc, KEY_TEXT_VISIBLE, Boolean.FALSE);
        }
        applyChrome(fragment, page); // every refresh: native re-shows its widgets on room switch
        if (infoShown) bind(snapshot());
        if (followDeadline != 0) {
            Snapshot s = snapshot();
            if (!s.available || s.roomId != followRoomId) { followDeadline = 0; } // room changed: never judge another room
            else if (s.followKnown && s.following) { followDeadline = 0; host.hint("已关注"); }
            else if (SystemClock.uptimeMillis() > followDeadline) { followDeadline = 0; host.hint("关注没有成功，请稍后再试"); }
        }
    }

    /** Undo everything: restore hidden native widgets, danmaku and our overlay; stop timers. Idempotent. */
    public void release() {
        if (released) return;
        released = true;
        host.ui().removeCallbacks(hideInfo);
        restoreChrome();
        if (!danmaku) { Object dc = dataCenter(page(roomFragment())); if (dc != null) put(dc, KEY_TEXT_VISIBLE, Boolean.TRUE); }
        root.animate().cancel();
        ViewParent parent = root.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(root);
        followDeadline = 0;
    }

    /** Show (or keep showing) the info + channel pills for 3 s with the current room data. */
    public void showInfo() {
        if (released) return;
        Snapshot s = snapshot();
        if (!s.available) return;
        bind(s);
        if (!infoShown) {
            infoShown = true;
            TvStyle.enter(info, -px(24));
            TvStyle.enter(channel, px(24));
        }
        host.ui().removeCallbacks(hideInfo);
        host.ui().postDelayed(hideInfo, INFO_MS);
    }

    /** Current room data (main thread). */
    public Snapshot snapshot() {
        Object fragment = roomFragment();
        View pager = pager(fragment);
        Object page = page(fragment);
        Object room = room(page);
        int index = index(pager), count = count(fragment, pager);
        boolean canScroll = canScroll(pager);
        if (room == null) return new Snapshot(false, 0, "", "", "", "", "", -1, index, count, false, false, canScroll, danmaku);
        long id = longCall(room, "getId", 0);
        String title = str(call(room, "getTitle"));
        Object owner = call(room, "getOwner");
        String anchor = owner == null ? "" : str(call(owner, "getNickName"));
        long uidValue = owner == null ? 0 : longCall(owner, "getId", 0);
        String uid = uidValue > 0 ? String.valueOf(uidValue) : "";
        String secUid = owner == null ? "" : str(call(owner, "getSecUid"));
        boolean followKnown = false, following = false;
        if (owner != null) {
            Object f = call(owner, "isFollowing");
            if (f instanceof Boolean) { followKnown = true; following = (Boolean) f; }
        }
        String avatarUrl = owner == null ? "" : firstUrl(call(owner, "getAvatarThumb"));
        long count2 = -1;
        Object dc = dataCenter(page);
        Object live = dc == null ? null : call(dc, "get", new Class<?>[]{String.class}, KEY_MEMBER_COUNT);
        if (live instanceof Number && ((Number) live).longValue() > 0) count2 = ((Number) live).longValue();
        else { long n = longCall(room, "getUserCount", -1); if (n >= 0) count2 = n; }
        return new Snapshot(true, id, anchor, uid, secUid, title, avatarUrl, count2, index, count, following, followKnown, canScroll, danmaku);
    }

    public boolean isDanmakuOn() { return danmaku; }

    /** LEFT/RIGHT and the panel row: flip danmaku for this and later rooms, with a hint. */
    public boolean toggleDanmaku() { return setDanmaku(!danmaku, true); }

    /**
     * Turn danmaku on/off: DataCenter "cmd_live_text_visible" on the current LivePlayFragment plus the
     * bnh visibility fallback; the choice persists (SharedPreferences tv_live/danmaku) for later rooms.
     * Returns false (state unchanged, hint '这个直播间没有弹幕') when neither native target exists.
     */
    public boolean setDanmaku(boolean on, boolean hint) {
        Object fragment = roomFragment();
        Object page = page(fragment);
        Object dc = dataCenter(page);
        View pageView = fragmentView(page);
        View screen = pageView == null ? null : pageView.findViewById(ID_PUBLIC_SCREEN);
        if (dc == null && screen == null) { if (hint) host.hint("这个直播间没有弹幕"); return false; }
        danmaku = on;
        writeDanmakuPref(activity, on);
        if (dc != null) put(dc, KEY_TEXT_VISIBLE, Boolean.valueOf(on));
        lastDataCenter = dc;
        applyChrome(fragment, page);
        if (hint) host.hint(on ? "弹幕已开启" : "弹幕已关闭");
        return true;
    }

    /**
     * Previous (-1) / next (+1) room through the native pager. Hints for loading, single-room,
     * locked and edge cases; returns true only when the native call was made.
     */
    public boolean switchRoom(int delta) {
        Object fragment = roomFragment();
        View pager = pager(fragment);
        int count = count(fragment, pager), index = index(pager);
        if (pager == null || count <= 1) {
            // Native pager holds one room (follow/author entries, most channel entries): switch through
            // the room list we remembered at entry instead.
            int r = LiveEntry.switchRoom(activity, delta);
            if (r == LiveEntry.SWITCH_SENT) { showListPosition(LiveEntry.roomIndex(), LiveEntry.roomCount()); return true; }
            if (r == LiveEntry.SWITCH_EDGE) { host.hint(delta < 0 ? "已经是第一个直播间" : "已经是最后一个直播间"); return false; }
            host.hint(pager == null || count <= 0 ? "直播间还在加载" : "这个直播间暂时不能上下切换");
            return false;
        }
        if (index < 0) { host.hint("直播间还在加载"); return false; }
        if (!canScroll(pager)) { host.hint("这个直播间现在不能切换"); return false; }
        int target = index + delta;
        if (target < 0) { host.hint("已经是第一个直播间"); return false; }
        if (target >= count) { host.hint("已经是最后一个直播间"); return false; }
        try {
            pager.getClass().getMethod("setCurrentItemWithDefaultVelocity", int.class).invoke(pager, target);
        } catch (Throwable unavailable) { host.hint("暂时无法切换直播间"); return false; }
        // The room data follows on refresh(); show the new position now.
        channel.setText(channelText(target, count));
        if (!infoShown) { infoShown = true; TvStyle.enter(info, -px(24)); TvStyle.enter(channel, px(24)); }
        host.ui().removeCallbacks(hideInfo);
        host.ui().postDelayed(hideInfo, INFO_MS);
        return true;
    }

    /**
     * 关注主播: performClick on the (alpha-hidden) native capsule follow button. Asks for login first
     * when the account is known to be logged out. The result is hinted from refresh() once
     * User.isFollowing() turns true (or after 2.5 s without change). Returns true when the click was sent.
     */
    public boolean follow() {
        Snapshot s = snapshot();
        if (!s.available) { host.hint("直播间还在加载"); return false; }
        if (s.followKnown && s.following) { host.hint("已经关注了"); return false; }
        try {
            NativeAccount.State account = NativeAccount.read(activity);
            if (account.available && !account.loggedIn) { if (!host.requireLogin()) host.hint("请先登录"); return false; }
        } catch (Throwable ignored) {}
        View pageView = fragmentView(page(roomFragment()));
        View target = followTarget(pageView);
        if (target == null) { host.hint("暂时无法关注"); return false; }
        boolean sent;
        try { sent = target.performClick(); } catch (Throwable failed) { sent = false; }
        if (!sent) { host.hint("暂时无法关注"); return false; }
        followRoomId = snapshot().roomId;
        followDeadline = SystemClock.uptimeMillis() + FOLLOW_VERIFY_MS;
        return true;
    }

    /** True while a 关注 click is waiting for the native follow state. */
    public boolean followPending() { return followDeadline != 0 && snapshot().roomId == followRoomId; }

    /** Rows for the MENU panel, in order; only actions with a native mechanism are listed. */
    public List<Row> panelRows() {
        Snapshot s = snapshot();
        ArrayList<Row> rows = new ArrayList<>();
        if (!s.available) return rows;
        if (s.followKnown) rows.add(s.following ? new Row("follow", "check", "已关注主播", "", true)
                : new Row("follow", "person_add", "关注主播", followPending() ? "正在关注…" : "", false));
        rows.add(new Row("danmaku", "chat_bubble_outline", "弹幕开关", danmaku ? "开" : "关", danmaku));
        if (!s.uid.isEmpty()) rows.add(new Row("profile", "person", "主播主页", "", false));
        return Collections.unmodifiableList(rows);
    }

    /** A new MENU panel for this room; the host opens it with {@link TvUi.Host#open}. */
    public Panel panel(Panel.Listener listener) { return new Panel(host, this, listener); }

    // ------------------------------------------------------------------ overlay

    private void bind(Snapshot s) {
        if (!s.available) return;
        name.setText(s.anchor.isEmpty() ? "主播" : s.anchor);
        viewers.setText(s.viewers >= 0 ? TvStyle.count(s.viewers) + "人在看" : "");
        if (!s.followKnown) follow.setVisibility(View.GONE);
        else {
            follow.setVisibility(View.VISIBLE);
            follow.setText(s.following ? "已关注" : "关注");
            follow.setBackground(TvStyle.pill(activity, s.following ? TvStyle.ROW_SELECTED : TvStyle.BRAND));
            follow.setTextColor(s.following ? TvStyle.MUTED : TvStyle.INK);
        }
        if (!s.avatarUrl.equals(boundAvatar)) { boundAvatar = s.avatarUrl; HistoryImages.bind(avatar, s.avatarUrl, px(64), px(64)); }
        channel.setText(channelText(s.index, s.count));
    }

    private void showListPosition(int index, int count) {
        channel.setText(channelText(index, count));
        if (!infoShown) { infoShown = true; TvStyle.enter(info, -px(24)); TvStyle.enter(channel, px(24)); }
        host.ui().removeCallbacks(hideInfo);
        host.ui().postDelayed(hideInfo, INFO_MS);
    }

    private static String channelText(int index, int count) {
        String category = LiveEntry.category();
        StringBuilder b = new StringBuilder("直播");
        if (category != null && !category.isEmpty()) b.append(" · ").append(category);
        if (count > 1 && index >= 0) b.append('　').append(index + 1).append(" / ").append(count);
        return b.toString();
    }

    private void hideInfoNow() {
        if (!infoShown) return;
        infoShown = false;
        TvStyle.exit(info, -px(24), null);
        TvStyle.exit(channel, px(24), null);
    }

    // ------------------------------------------------------------------ native chrome

    private void applyChrome(Object fragment, Object page) {
        View tree = fragmentView(fragment);
        if (tree != null) walk(tree, 0);
        View pageView = fragmentView(page);
        View screen = pageView == null ? null : pageView.findViewById(ID_PUBLIC_SCREEN);
        if (screen != null) styleDanmaku(screen);
    }

    private void walk(View v, int depth) {
        if (v == null || depth > 60 || v == root) return;
        int id = v.getId();
        if (id != View.NO_ID) {
            if (id == ID_COMMENT_INPUT || contains(LINK_MIC, id)) { hide(v); return; }
            if (id == ID_TOOLBAR_BUTTON) { hide(toolbarRow(v)); return; }
            if (id == ID_FOLLOW_AREA) {
                ViewParent p = v.getParent();
                if (p instanceof ViewGroup && ((ViewGroup) p).findViewById(ID_CAPSULE_AVATAR) != null) { hide((View) p); return; }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), depth + 1);
        }
    }

    private static View toolbarRow(View button) {
        View current = button;
        for (int i = 0; i < 3; i++) {
            ViewParent p = current.getParent();
            if (!(p instanceof View)) break;
            current = (View) p;
            if (current.getId() == ID_TOOLBAR_ROW) return current;
        }
        return button;
    }

    private void hide(View v) {
        if (!hidden.containsKey(v)) hidden.put(v, v.getAlpha());
        if (v.getAlpha() != 0f) { v.animate().cancel(); v.setAlpha(0f); }
    }

    private void styleDanmaku(View screen) {
        if (!danmaku) {
            if (screen.getVisibility() != View.GONE) { screen.setVisibility(View.GONE); danmakuHiddenByUs.put(screen, Boolean.TRUE); }
            return;
        }
        if (Boolean.TRUE.equals(danmakuHiddenByUs.remove(screen)) && screen.getVisibility() == View.GONE) screen.setVisibility(View.VISIBLE);
        if (!danmakuAlpha.containsKey(screen)) danmakuAlpha.put(screen, screen.getAlpha());
        if (Math.abs(screen.getAlpha() - DANMAKU_ALPHA) > .01f && screen.getAlpha() > 0f) screen.setAlpha(DANMAKU_ALPHA);
        capHeight(screen);
    }

    /** Cap the public screen to about five message lines (bottom anchored by its native layout). */
    private void capHeight(View screen) {
        ViewGroup.LayoutParams lp = screen.getLayoutParams();
        if (lp == null) return;
        View list = screen.findViewById(ID_MESSAGE_LIST);
        int line = 0;
        if (list instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) list;
            for (int i = 0; i < g.getChildCount(); i++) {
                int h = g.getChildAt(i).getHeight();
                if (h > 0 && (line == 0 || h < line)) line = h;
            }
        }
        if (line <= 0) return;
        line = Math.max(px(30), Math.min(px(96), line));
        int target = line * 5 + px(16);
        int current = lp.height > 0 ? lp.height : screen.getHeight();
        if (current <= 0 || current <= target) return;
        if (Math.abs(current - target) < target / 5 && cappedHeights.containsKey(screen)) return;
        if (!cappedHeights.containsKey(screen)) cappedHeights.put(screen, lp.height);
        lp.height = target;
        screen.setLayoutParams(lp);
    }

    private void restoreChrome() {
        for (Map.Entry<View, Float> e : hidden.entrySet()) { View v = e.getKey(); if (v != null) v.setAlpha(e.getValue()); }
        hidden.clear();
        for (Map.Entry<View, Float> e : danmakuAlpha.entrySet()) { View v = e.getKey(); if (v != null) v.setAlpha(e.getValue()); }
        danmakuAlpha.clear();
        for (Iterator<Map.Entry<View, Integer>> it = cappedHeights.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<View, Integer> e = it.next(); View v = e.getKey();
            if (v != null && v.getLayoutParams() != null) { ViewGroup.LayoutParams lp = v.getLayoutParams(); lp.height = e.getValue(); v.setLayoutParams(lp); }
            it.remove();
        }
        for (Map.Entry<View, Boolean> e : danmakuHiddenByUs.entrySet()) { View v = e.getKey(); if (v != null && v.getVisibility() == View.GONE) v.setVisibility(View.VISIBLE); }
        danmakuHiddenByUs.clear();
    }

    /** OvalFollowWidget's follow ImageView ago (listener OvalFollowWidget$a case 1), else its agq frame. */
    private static View followTarget(View pageView) {
        if (pageView == null) return null;
        ArrayList<View> areas = new ArrayList<>();
        collect(pageView, ID_FOLLOW_AREA, areas, 0);
        for (View area : areas) {
            ViewParent p = area.getParent();
            if (!(p instanceof ViewGroup) || ((ViewGroup) p).findViewById(ID_CAPSULE_AVATAR) == null) continue;
            View button = area.findViewById(ID_FOLLOW_BUTTON);
            if (button != null && button.hasOnClickListeners() && button.getVisibility() == View.VISIBLE) return button;
            if (area.hasOnClickListeners() && area.getVisibility() == View.VISIBLE) return area;
        }
        return null;
    }

    private static void collect(View v, int id, List<View> out, int depth) {
        if (v == null || depth > 60) return;
        if (v.getId() == id) out.add(v);
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), id, out, depth + 1); }
    }

    // ------------------------------------------------------------------ native reads

    private Object roomFragment() {
        if (activity == null || activity.isFinishing()) return null;
        Object fragment = field(activity, "j");
        return fragment != null && isClass(fragment.getClass(), ROOM_FRAGMENT_CLASS) ? fragment : null;
    }

    private static View pager(Object fragment) {
        Object pager = field(fragment, "N");
        return pager instanceof View && isClass(pager.getClass(), PAGER_CLASS) ? (View) pager : null;
    }

    private static Object page(Object fragment) { return fragment == null ? null : call(fragment, "uc"); }

    private static Object room(Object page) {
        if (page == null) return null;
        Object room = call(page, "e");
        if (room == null || !isClass(room.getClass(), ROOM_CLASS)) room = field(page, "Q0");
        return room != null && isClass(room.getClass(), ROOM_CLASS) ? room : null;
    }

    private static Object dataCenter(Object page) {
        Object dc = field(page, "T");
        return dc != null && isClass(dc.getClass(), "com.bytedance.ies.sdk.widgets.DataCenter") ? dc : null;
    }

    private static int index(View pager) {
        Object v = pager == null ? null : call(pager, "getCurrentItem");
        return v instanceof Number ? ((Number) v).intValue() : -1;
    }

    private static int count(Object fragment, View pager) {
        Object adapter = field(fragment, "U");
        if (adapter == null && pager != null) adapter = call(pager, "getAdapter");
        Object v = adapter == null ? null : call(adapter, "getCount");
        return v instanceof Number ? ((Number) v).intValue() : -1;
    }

    /** Native touch-scroll policy (q0 canScroll, r0 canScrollByRecord); unknown counts as allowed. */
    private static boolean canScroll(View pager) {
        if (pager == null) return false;
        Object a = field(pager, "q0"), b = field(pager, "r0");
        return !Boolean.FALSE.equals(a) && !Boolean.FALSE.equals(b);
    }

    private static View fragmentView(Object fragment) {
        Object v = fragment == null ? null : call(fragment, "getView");
        return v instanceof View ? (View) v : null;
    }

    private static void put(Object dc, String key, Object value) {
        try { dc.getClass().getMethod("put", String.class, Object.class).invoke(dc, key, value); }
        catch (Throwable ignored) {}
    }

    private static String firstUrl(Object imageModel) {
        Object urls = imageModel == null ? null : call(imageModel, "getUrls");
        if (urls instanceof List) for (Object u : (List<?>) urls) {
            String s = str(u);
            if (s.startsWith("https://") || s.startsWith("http://")) return s;
        }
        return "";
    }

    // ------------------------------------------------------------------ reflection (fail-safe, cached)

    private static final Map<String, Field> FIELDS = new HashMap<>();
    private static final Map<String, Method> METHODS = new HashMap<>();
    private static final Object MISSING_MARK = new Object();
    private static final Map<String, Object> MISSING = new HashMap<>();

    static Object field(Object target, String name) {
        if (target == null) return null;
        String key = target.getClass().getName() + "#" + name;
        try {
            Field f = FIELDS.get(key);
            if (f == null) {
                if (MISSING.get(key) == MISSING_MARK) return null;
                try { f = target.getClass().getField(name); } catch (Throwable missing) { MISSING.put(key, MISSING_MARK); return null; }
                FIELDS.put(key, f);
            }
            return f.get(target);
        } catch (Throwable unavailable) { return null; }
    }

    static Object call(Object target, String name) { return call(target, name, new Class<?>[0]); }

    static Object call(Object target, String name, Class<?>[] types, Object... args) {
        if (target == null) return null;
        StringBuilder k = new StringBuilder(target.getClass().getName()).append('.').append(name).append('(');
        for (Class<?> t : types) k.append(t.getName()).append(',');
        String key = k.append(')').toString();
        try {
            Method m = METHODS.get(key);
            if (m == null) {
                if (MISSING.get(key) == MISSING_MARK) return null;
                try { m = target.getClass().getMethod(name, types); } catch (Throwable missing) { MISSING.put(key, MISSING_MARK); return null; }
                METHODS.put(key, m);
            }
            return m.invoke(target, args);
        } catch (Throwable unavailable) { return null; }
    }

    private static long longCall(Object target, String name, long fallback) {
        Object v = call(target, name);
        return v instanceof Number ? ((Number) v).longValue() : fallback;
    }

    static String str(Object v) { return v instanceof CharSequence ? v.toString() : ""; }

    static boolean isClass(Class<?> type, String name) {
        for (Class<?> t = type; t != null; t = t.getSuperclass()) if (name.equals(t.getName())) return true;
        return false;
    }

    private static boolean contains(int[] values, int id) { for (int v : values) if (v == id) return true; return false; }

    private static boolean readDanmakuPref(Context c) {
        try { return c.getApplicationContext().getSharedPreferences(PREFS, 0).getBoolean(PREF_DANMAKU, true); }
        catch (Throwable unavailable) { return true; }
    }

    private static void writeDanmakuPref(Context c, boolean on) {
        try { c.getApplicationContext().getSharedPreferences(PREFS, 0).edit().putBoolean(PREF_DANMAKU, on).apply(); }
        catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ view helpers

    private int px(float v) { return TvStyle.px(activity, v); }

    private static SmoothRect glass(Context c) {
        SmoothRect d = TvStyle.pill(c, 0x8c0e1018);
        d.setStroke(Math.max(1, TvStyle.px(c, 1.5f)), 0x1fffffff);
        return d;
    }

    private static void round(View v) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) { outline.setOval(0, 0, view.getWidth(), view.getHeight()); }
        });
        v.setClipToOutline(true);
    }

    private static View liveTag(Context c) {
        LinearLayout tag = TvStyle.line(c);
        tag.setPadding(TvStyle.px(c, 10), TvStyle.px(c, 2), TvStyle.px(c, 10), TvStyle.px(c, 2));
        tag.setBackground(TvStyle.round(c, TvStyle.BRAND, 8));
        View dot = new View(c);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(TvStyle.INK);
        dot.setBackground(d);
        tag.addView(dot, new LinearLayout.LayoutParams(TvStyle.px(c, 8), TvStyle.px(c, 8)));
        TextView t = TvStyle.keep(TvStyle.text(c, "直播", 20, TvStyle.INK, true));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = TvStyle.px(c, 6);
        tag.addView(t, tp);
        return tag;
    }

    static TextView single(TextView v) { v.setSingleLine(true); v.setEllipsize(TextUtils.TruncateAt.END); return v; }

    // ================================================================== MENU panel

    /**
     * Right floating sheet for the live room (MENU): an anchor card and one 68 px row per
     * {@link LiveRoom#panelRows()} entry (关注主播 / 弹幕开关 / 主播主页). 600 px wide, 40 px from the
     * top/right/bottom edges, tinted by {@link TvUi.Host#tint()}. Keys: UP/DOWN move (repeats allowed,
     * no wrap), OK executes (关注 and 弹幕 keep the panel open and re-read native state at 4 Hz;
     * 主播主页 closes the panel, then calls {@link Listener#onOpenAuthor}), LEFT/BACK/MENU close.
     * All other keys are not consumed. Does not shrink the video.
     */
    public static final class Panel implements TvUi.Layer {

        /** Navigation the host performs; called on the main thread after the panel was closed. */
        public interface Listener {
            /** Open our author-works grid for the anchor (live User id / sec_uid / nickname). */
            void onOpenAuthor(String uid, String secUid, String nickname);
        }

        private final TvUi.Host host;
        private final LiveRoom room;
        private final Listener listener;
        private final Activity activity;
        private final FrameLayout rootView, sheet;
        private final LinearLayout content;
        private final ArrayList<Row> rows = new ArrayList<>();
        private final ArrayList<View> rowViews = new ArrayList<>();
        private String signature = "", headerKey = "";
        private int focus, tint;
        private boolean open;
        private View headerAvatar;
        private TextView headerName, headerSub;
        private String headerAvatarUrl = "";

        public Panel(TvUi.Host host, LiveRoom room, Listener listener) {
            this.host = host; this.room = room; this.listener = listener; this.activity = host.activity();
            Context c = activity;
            rootView = new FrameLayout(c);
            rootView.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            rootView.setClipChildren(false);
            rootView.setFocusable(false);
            sheet = new FrameLayout(c);
            sheet.setClipChildren(false);
            FrameLayout.LayoutParams sp = TvStyle.frame(px(TvStyle.RIGHT_PANEL_W), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT | Gravity.TOP);
            sp.topMargin = sp.bottomMargin = sp.rightMargin = px(TvStyle.FLOAT_GAP);
            rootView.addView(sheet, sp);
            content = TvStyle.column(c);
            content.setPadding(px(40), px(44), px(40), px(44));
            sheet.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            tint = host.tint();
            sheet.setBackground(TvStyle.sheet(c, tint, TvStyle.SHEET_RADIUS));
            sheet.setVisibility(View.GONE);
        }

        @Override public View view() { return rootView; }

        @Override public void onOpen() {
            open = true;
            updateTint();
            focus = 0; signature = ""; headerKey = "";
            rebuild();
            TvStyle.enter(sheet, px(48));
        }

        @Override public void onClose() {
            open = false;
            TvStyle.exit(sheet, px(48), null);
        }

        @Override public void tick() {
            if (!open) return;
            updateTint();
            rebuild();
        }

        @Override public boolean key(KeyEvent event) {
            int code = event.getKeyCode();
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_TV_CONTENTS_MENU: case KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU:
                    break;
                default: return false;
            }
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            boolean first = event.getRepeatCount() == 0;
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_UP: move(-1); break;
                case KeyEvent.KEYCODE_DPAD_DOWN: move(1); break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    if (first) activate(); break;
                default:
                    if (first) host.close(this); break;
            }
            return true;
        }

        private void move(int d) {
            if (rows.isEmpty()) return;
            int next = Math.max(0, Math.min(rows.size() - 1, focus + d));
            if (next != focus) { focus = next; applyFocus(); }
        }

        private void activate() {
            if (focus < 0 || focus >= rows.size()) return;
            String key = rows.get(focus).key;
            if ("follow".equals(key)) { room.follow(); rebuild(); }
            else if ("danmaku".equals(key)) { room.toggleDanmaku(); rebuild(); }
            else if ("profile".equals(key)) {
                Snapshot s = room.snapshot();
                if (s.uid.isEmpty() || listener == null) { host.hint("暂时无法打开主播主页"); return; }
                host.close(this);
                listener.onOpenAuthor(s.uid, s.secUid, s.anchor);
            }
        }

        private void rebuild() {
            Snapshot s = room.snapshot();
            List<Row> now = room.panelRows();
            StringBuilder sig = new StringBuilder();
            for (Row r : now) sig.append(r.signature()).append(';');
            String hk = s.available + "|" + s.anchor + "|" + s.viewers + "|" + s.title;
            if (!hk.equals(headerKey) || content.getChildCount() == 0) { headerKey = hk; bindHeader(s); }
            if (sig.toString().equals(signature)) return;
            String focusedKey = focus >= 0 && focus < rows.size() ? rows.get(focus).key : "";
            signature = sig.toString();
            rows.clear(); rows.addAll(now);
            while (content.getChildCount() > 1) content.removeViewAt(1);
            rowViews.clear();
            Context c = activity;
            if (rows.isEmpty()) {
                TextView empty = TvStyle.muted(TvStyle.text(c, "直播间还在加载", 24, TvStyle.MUTED, false));
                LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ep.topMargin = px(20); ep.leftMargin = px(22);
                content.addView(empty, ep);
                focus = -1;
                return;
            }
            focus = 0;
            for (int i = 0; i < rows.size(); i++) {
                Row r = rows.get(i);
                if (r.key.equals(focusedKey)) focus = i;
                View v = rowView(r);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(TvStyle.ROW_H));
                lp.topMargin = px(14);
                content.addView(v, lp);
                rowViews.add(v);
            }
            applyFocus();
        }

        private void bindHeader(Snapshot s) {
            Context c = activity;
            if (content.getChildCount() == 0) {
                LinearLayout header = TvStyle.column(c);
                LinearLayout card = TvStyle.line(c);
                card.setPadding(0, 0, 0, px(18));
                headerAvatar = HistoryImages.create(c);
                round(headerAvatar);
                card.addView(headerAvatar, new LinearLayout.LayoutParams(px(64), px(64)));
                LinearLayout col = TvStyle.column(c);
                headerName = single(TvStyle.text(c, "", 28, TvStyle.INK, true));
                headerSub = single(TvStyle.muted(TvStyle.text(c, "", 22, TvStyle.MUTED, false)));
                col.addView(headerName);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sp.topMargin = px(6);
                col.addView(headerSub, sp);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cp.leftMargin = px(18);
                card.addView(col, cp);
                header.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                View rule = new View(c);
                rule.setBackgroundColor(0x14ffffff);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(2)));
                rp.bottomMargin = px(6);
                header.addView(rule, rp);
                content.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            headerName.setText(s.available ? (s.anchor.isEmpty() ? "主播" : s.anchor) : "直播间");
            StringBuilder sub = new StringBuilder("直播中");
            if (s.viewers >= 0) sub.append(" · ").append(TvStyle.count(s.viewers)).append("人在看");
            if (!s.title.isEmpty()) sub.append(" · ").append(s.title);
            headerSub.setText(s.available ? sub.toString() : "");
            if (!s.avatarUrl.equals(headerAvatarUrl)) { headerAvatarUrl = s.avatarUrl; HistoryImages.bind(headerAvatar, s.avatarUrl, px(64), px(64)); }
        }

        private View rowView(Row r) {
            Context c = activity;
            LinearLayout line = TvStyle.line(c);
            line.setPadding(px(22), 0, px(22), 0);
            TextView icon = TvStyle.icon(c, r.icon, 34, TvStyle.INK);
            // Active danmaku keeps the accent (visible on the white focus fill too); others follow the row ink.
            if (r.on && "danmaku".equals(r.key)) { icon.setTextColor(TvStyle.BRAND); TvStyle.keep(icon); }
            line.addView(icon, new LinearLayout.LayoutParams(px(40), ViewGroup.LayoutParams.MATCH_PARENT));
            TextView label = single(TvStyle.text(c, r.label, TvStyle.TEXT_ROW, TvStyle.INK, false));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = px(18);
            line.addView(label, lp);
            if (!r.value.isEmpty()) {
                TextView value = single(TvStyle.muted(TvStyle.text(c, r.value, 24, TvStyle.MUTED, false)));
                LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                vp.leftMargin = px(12);
                line.addView(value, vp);
            }
            line.setFocusable(false);
            line.setTag(label);
            return line;
        }

        private void applyFocus() {
            for (int i = 0; i < rowViews.size(); i++) {
                View v = rowViews.get(i);
                boolean f = i == focus;
                TvStyle.row(v, f, false);
                Object tag = v.getTag();
                if (tag instanceof TextView) { ((TextView) tag).getPaint().setFakeBoldText(f); ((TextView) tag).invalidate(); }
            }
        }

        private void updateTint() {
            int now = host.tint();
            if (now != tint || sheet.getBackground() == null) { tint = now; sheet.setBackground(TvStyle.sheet(activity, tint, TvStyle.SHEET_RADIUS)); }
        }

        private int px(float v) { return TvStyle.px(activity, v); }
    }
}
