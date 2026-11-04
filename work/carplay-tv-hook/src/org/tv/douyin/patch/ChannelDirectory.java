package org.tv.douyin.patch;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * v5 channel inventory (docs/tv-redesign-v5.html screen 06) built only from the original app's
 * models, plus the native selection strategy for each channel. Main activity only
 * ({@link NativeActions#isMainActivity}); every method must run on the main thread.
 *
 * <h3>Native sources (verified in work/carplay-tv-patch smali)</h3>
 * <ul>
 * <li>Sections: {@code CarPlayMainActivity.j} (public {@code CarplayMenuFragment}); its public
 * {@code V:I} (current type), {@code Q:Fragment} (current page), {@code R:SparseArray<Fragment>}
 * (page cache by type, pages are hidden/shown, not destroyed) and {@code S:SparseArray<View>}
 * (section buttons). Types: 1 首页, 8 直播, 7 发现. Sections are entered with the original button
 * click ({@link NativeActions#selectSection}) so native login/teen/live gating stays intact.</li>
 * <li>Home tabs: {@code R[1]} = {@code f.b.a.a.a.a.r.w.b}, public field {@code m} =
 * {@code f.b.a.a.a.a.r.e} with public {@code J:ArrayList<CarplayTabInfo>} ({@code getTabDef()},
 * {@code getTabTitle()}), {@code w:List<Fragment>} (same order), {@code p:FlippableViewPager}
 * ({@code getCurrentItem()} in {@code f.b.a.a.a.t.t.h.d}) and {@code t:CarplayTabLayout}
 * ({@code public final z(String)}).</li>
 * <li>Discover: {@code R[7]} = {@code f.b.a.a.a.w.d.e} (grid) or {@code w.d.j} (feed mode), public
 * {@code n} = {@code w.d.u.b} with {@code a:List<DiscoveryChannel>} ({@code getChannelId()},
 * {@code getChannelName()}, {@code getCustomChannel()}), {@code b:List<Fragment>},
 * {@code getPageTitle(int)}; tab strip {@code com.bytedance.dux.tabs.DuxTabLayout} 0x7f0a0521
 * ({@code i(int)} &rarr; {@code $g.g} TabView), pager 0x7f0a0522. Grid page {@code w.d.d} public
 * {@code I:RecyclerView}; holder {@code w.d.v.c} public {@code a:Aweme}, its itemView carries the
 * native {@code w.d.v.b} click (&rarr; {@code Q4} &rarr; DetailActivity).</li>
 * <li>Live: {@code R[8]} = {@code f.a.a.a.s.f}, public {@code K} = {@code f.a.a.a.f.f1} with
 * {@code n:SSViewPager}, {@code p:iotdux DuxTabLayout}, {@code t:f.a.a.a.f.j1} ({@code a:List<z1.f>},
 * {@code b:HashMap<Long,Fragment>}, {@code getPageTitle(int)}); {@code z1.f.a} is the category id.
 * Category page {@code f.a.a.a.f.y0} inherits public {@code t:RecyclerView} from {@code y1.u0};
 * room holders extend {@code f.a.a.a.f.d2.e0} (public {@code O:Room}); {@code d2.f0.x} sets the
 * itemView click that runs {@code e0.N} &rarr; LivePlayerActivity.</li>
 * <li>Theater: home page fragment {@code f.b.a.a.a.g.a.q.f}; its recommend list adapter
 * {@code g.a.q.m.b} sets the itemView click {@code g.a.q.m.a} &rarr; item lambda
 * {@code g.a.q.m.c$e} (ImmersiveVideoActivity per the channels investigation).</li>
 * <li>Followed live rooms: {@link FollowActions} (only readable while the home follow tab is
 * current).</li>
 * </ul>
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>Which native tab carries the server title 免费看剧 is not in the smali. It is matched by title
 * first (home, then discover, then live), then by home tabDef {@code theater}; both are shown as
 * 短剧. The startup inventory log settles the mapping on the first online run.</li>
 * <li>Hierarchy rule (as the original app): a channel never enters an item by itself. 直播 / 发现 /
 * 短剧 / 我关注的直播 open our card page over the native list of that level (category room grid,
 * DiscoveryFragment list, theater album grid, follow-tab skylight); the user picks, and OK goes
 * through that card's own native click. BACK walks back level by level.</li>
 * <li>The theater album grid is the largest visible RecyclerView whose adapter lists
 * AlbumInfoStruct (AlbumListAdapter BaseAdapter.L) under the theater fragment's root.</li>
 * <li>Card pages over native lists have only been checked against smali and fixtures; they need a
 * full-application online run.</li>
 * <li>我关注的直播: rooms are only readable while the follow tab is current, so the entry is listed
 * only when rooms were seen in the last {@link #FOLLOW_LIVE_TTL_MS} ms.</li>
 * <li>A single 直播 / 发现 entry is listed when the section button is natively clickable but its
 * categories were never loaded (the native page models only exist after the first visit).</li>
 * </ul>
 */
public final class ChannelDirectory {
    public static final int KIND_VIDEO = 0, KIND_FEED = 1, KIND_THEATER = 2, KIND_FOLLOW_LIVE = 3,
            KIND_LIVE = 4, KIND_DISCOVER = 5, KIND_PAGE = 6, KIND_EXIT = 7;
    public static final String GROUP_TOP = "", GROUP_FEED = "首页", GROUP_FOLLOW = "关注 · 短剧",
            GROUP_LIVE = "直播 · 发现", GROUP_DISCOVER = GROUP_LIVE, GROUP_TAIL = "tail";
    public static final String KEY_VIDEO = "video", KEY_FOLLOW_LIVE = "follow-live", KEY_LIVE = "live",
            KEY_DISCOVER = "discover", KEY_SEARCH = "search", KEY_PROFILE = "profile",
            KEY_SETTINGS = "settings", KEY_EXIT = "exit";
    public static final String EMPTY_HINT = "这个频道暂时没有内容";
    public static final long FOLLOW_LIVE_TTL_MS = 5 * 60 * 1000L;
    static final long POLL_MS = 100, STEP_TIMEOUT_MS = 3000, CONTENT_TIMEOUT_MS = 4000;

    private static final String TAG = "CarplayTV";
    private static final String MENU = "com.ss.android.ugc.aweme.carplay.main.CarplayMenuFragment";
    private static final String HOME_HOST = "f.b.a.a.a.a.r.w.b", HOME_CHANGE = "f.b.a.a.a.a.r.e";
    private static final String HOME_FOLLOW_PAGE = "f.b.a.a.a.d.q.m", THEATER_PAGE = "f.b.a.a.a.g.a.q.f";
    private static final String DISCOVER_GRID = "f.b.a.a.a.w.d.e", DISCOVER_FEED = "f.b.a.a.a.w.d.j";
    private static final String DISCOVER_ADAPTER = "f.b.a.a.a.w.d.u.b", DISCOVER_CHANNEL_PAGE = "f.b.a.a.a.w.d.d";
    private static final String DISCOVER_STRIP = "com.bytedance.dux.tabs.DuxTabLayout";
    private static final String LIVE_DRAWER = "f.a.a.a.s.f", LIVE_PAGE = "f.a.a.a.f.f1", LIVE_ADAPTER = "f.a.a.a.f.j1";
    private static final String LIVE_STRIP = "com.bytedance.android.live.iotdux.tabs.DuxTabLayout";
    private static final String RECYCLER = "androidx.recyclerview.widget.RecyclerView";
    private static final int TYPE_HOME = 1, TYPE_LIVE = 8, TYPE_DISCOVER = 7, SIDEBAR_ID = 0x7f0a0777;
    private static final int DISCOVER_TABS_ID = 0x7f0a0521, DISCOVER_PAGER_ID = 0x7f0a0522;
    private static final String FREE_DRAMA = "免费看剧", SHORT_DRAMA = "短剧";

    /** One row of the flat list. Keys are stable across refreshes; indices are re-resolved on select. */
    public static final class Entry {
        public final String key, title, group, icon;
        public final int kind;
        /** Home tabDef (home kinds), else null. */
        final String tabDef;
        /** Live category id, or -1 for the section-level 直播 entry. */
        final long liveId;
        /** The native follow tab: needs an account (v5 login instead of the car login gate). */
        final boolean account;
        Entry(String key, String title, String group, String icon, int kind, String tabDef, long liveId, boolean account) {
            this.key = key; this.title = title; this.group = group; this.icon = icon; this.kind = kind; this.tabDef = tabDef; this.liveId = liveId; this.account = account;
        }
        /**
         * GRID kinds act once the tab is current: 直播 / 发现 / 短剧 / 我关注的直播 open our card page
         * over the native list (the user picks a card), discover in feed mode stops after the tab.
         */
        public boolean opensFirstItem() { return kind == KIND_THEATER || kind == KIND_LIVE || kind == KIND_FOLLOW_LIVE || kind == KIND_DISCOVER; }
        @Override public String toString() { return key + "=" + title; }
    }

    /** Optional integrator override (e.g. our own grid page for a channel). True = handled. */
    public interface Router { boolean route(Entry entry); }

    private static final class HomeTab { String def, title, page; }
    private static final class Channel { String key, title; }

    private final TvUi.Host host;
    private Router router;
    private Runnable exitAction;
    private List<HomeTab> homeCache = Collections.emptyList();
    private List<Channel> discoverCache = Collections.emptyList(), liveCache = Collections.emptyList();
    private boolean discoverFeedMode;
    /** Live/discover channel shown as 短剧 instead (never also a tab). */
    private String dramaKey;
    private long followLiveSeenAt;
    private List<Entry> entries = Collections.emptyList();
    private String lastLog = "";
    private int token, running = -1;

    public ChannelDirectory(TvUi.Host host) { this.host = host; }

    public void setRouter(Router router) { this.router = router; }
    /** What 退出 does (ChannelList opens its ExitDialog). */
    public void setExitAction(Runnable action) { exitAction = action; }
    public List<Entry> entries() { return entries; }
    public Entry find(String key) { for (Entry e : entries) if (e.key.equals(key)) return e; return null; }

    // ------------------------------------------------------------------ inventory

    /** Re-reads every native section model, keeps the last known list of sections not loaded now. */
    public List<Entry> refresh() {
        Activity activity = host.activity();
        Object menu = menu(activity);
        if (menu == null) { entries = Collections.emptyList(); return entries; }
        try { readHome(menu); } catch (Throwable ignored) {}
        try { readDiscover(menu); } catch (Throwable ignored) {}
        try { readLive(menu); } catch (Throwable ignored) {}
        try {
            // Rooms are readable only while the follow tab is current: seen → refresh the stamp,
            // readable but empty → nobody followed is live now, unreadable → keep the last stamp.
            if (FollowActions.current(activity) != null) followLiveSeenAt = FollowActions.items(activity).isEmpty() ? 0 : SystemClock.uptimeMillis();
        } catch (Throwable ignored) {}
        entries = Collections.unmodifiableList(build(menu));
        logInventory();
        return entries;
    }

    private void readHome(Object menu) throws ReflectiveOperationException {
        if (!sectionClickable(menu, TYPE_HOME)) { homeCache = Collections.emptyList(); return; }
        Object change = homeChange(page(menu, TYPE_HOME));
        if (change == null) return;
        Object tabs = field(change, "J"), pages = field(change, "w");
        if (!(tabs instanceof List)) return;
        List<?> infos = (List<?>) tabs;
        List<?> fragments = pages instanceof List && ((List<?>) pages).size() == infos.size() ? (List<?>) pages : null;
        ArrayList<HomeTab> result = new ArrayList<>();
        for (int i = 0; i < infos.size(); i++) {
            Object info = infos.get(i); if (info == null) continue;
            Object def = call(info, "getTabDef"), title = call(info, "getTabTitle");
            if (!(def instanceof String) || ((String) def).isEmpty()) continue;
            HomeTab tab = new HomeTab(); tab.def = (String) def;
            tab.title = title instanceof String ? ((String) title).trim() : "";
            Object fragment = fragments == null ? null : fragments.get(i);
            tab.page = fragment == null ? "" : fragment.getClass().getName();
            if (tab.title.isEmpty() && !"follow".equals(tab.def)) continue;
            result.add(tab);
        }
        homeCache = Collections.unmodifiableList(result);
    }

    private void readDiscover(Object menu) throws ReflectiveOperationException {
        if (!sectionClickable(menu, TYPE_DISCOVER)) { discoverCache = Collections.emptyList(); return; }
        Object page = discoverPage(page(menu, TYPE_DISCOVER));
        if (page == null) return;
        Object adapter = field(page, "n");
        if (!isClass(adapter, DISCOVER_ADAPTER)) return;
        Object raw = field(adapter, "a");
        if (!(raw instanceof List)) return;
        List<?> list = (List<?>) raw;
        ArrayList<Channel> result = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Object channel = list.get(i); if (channel == null) continue;
            String title = text(adapter.getClass().getMethod("getPageTitle", int.class).invoke(adapter, i));
            if (title.isEmpty()) title = text(call(channel, "getChannelName"));
            if (title.isEmpty()) continue;
            Channel c = new Channel(); c.key = discoverKey(channel, i); c.title = title; result.add(c);
        }
        if (result.isEmpty()) return;
        discoverCache = Collections.unmodifiableList(result);
        discoverFeedMode = isClass(page, DISCOVER_FEED);
    }

    private void readLive(Object menu) throws ReflectiveOperationException {
        if (!sectionClickable(menu, TYPE_LIVE)) { liveCache = Collections.emptyList(); return; }
        Object page = livePage(page(menu, TYPE_LIVE));
        if (page == null) return;
        Object adapter = field(page, "t");
        if (!isClass(adapter, LIVE_ADAPTER)) return;
        Object raw = field(adapter, "a");
        if (!(raw instanceof List)) return;
        List<?> list = (List<?>) raw;
        ArrayList<Channel> result = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Object item = list.get(i); if (item == null) continue;
            Object id = field(item, "a");
            String title = text(adapter.getClass().getMethod("getPageTitle", int.class).invoke(adapter, i));
            if (!(id instanceof Number) || title.isEmpty()) continue;
            Channel c = new Channel(); c.key = "live:" + ((Number) id).longValue(); c.title = title; result.add(c);
        }
        if (result.isEmpty()) return;
        liveCache = Collections.unmodifiableList(result);
    }

    private List<Entry> build(Object menu) {
        ArrayList<Entry> out = new ArrayList<>();
        if (host.feedPager() != null) out.add(new Entry(KEY_VIDEO, "当前视频", GROUP_TOP, "play_circle", KIND_VIDEO, null, -1, false));
        HomeTab drama = null, follow = null;
        for (HomeTab t : homeCache) if (FREE_DRAMA.equals(t.title)) { drama = t; break; }
        if (drama == null) for (HomeTab t : homeCache) if ("theater".equals(t.def)) { drama = t; break; }
        for (HomeTab t : homeCache) if (t != drama && ("follow".equals(t.def) || HOME_FOLLOW_PAGE.equals(t.page))) { follow = t; break; }
        for (HomeTab t : homeCache) {
            if (t == drama || t == follow) continue;
            out.add(homeEntry(t, t.title, GROUP_FEED, false));
        }
        if (follow != null) out.add(homeEntry(follow, "关注", GROUP_FOLLOW, true));
        Channel dramaChannel = null; int dramaKind = -1;
        if (drama != null) out.add(homeEntry(drama, SHORT_DRAMA, GROUP_FOLLOW, false));
        else {
            for (Channel c : discoverCache) if (FREE_DRAMA.equals(c.title)) { dramaChannel = c; dramaKind = KIND_DISCOVER; break; }
            if (dramaChannel == null) for (Channel c : liveCache) if (FREE_DRAMA.equals(c.title)) { dramaChannel = c; dramaKind = KIND_LIVE; break; }
            if (dramaChannel != null) out.add(channelEntry(dramaChannel, SHORT_DRAMA, GROUP_FOLLOW, dramaKind));
        }
        // 我关注的直播 lives in the home follow tab's skylight, independent of the live section.
        if (follow != null && followLiveSeenAt > 0 && SystemClock.uptimeMillis() - followLiveSeenAt <= FOLLOW_LIVE_TTL_MS)
            out.add(new Entry(KEY_FOLLOW_LIVE, "我关注的直播", GROUP_LIVE, null, KIND_FOLLOW_LIVE, follow.def, -1, true));
        // One entry per section; its categories are the tabs of the card page (as the native page's
        // own tab strip), not rows of this list.
        dramaKey = dramaChannel == null ? null : dramaChannel.key;
        if (sectionClickable(menu, TYPE_LIVE)) out.add(new Entry(KEY_LIVE, "直播", GROUP_LIVE, null, KIND_LIVE, null, -1, false));
        if (sectionClickable(menu, TYPE_DISCOVER)) out.add(new Entry(KEY_DISCOVER, "发现", GROUP_DISCOVER, null, KIND_DISCOVER, null, -1, false));
        if (sectionClickable(menu, 5)) out.add(new Entry(KEY_SEARCH, "搜索", GROUP_TAIL, "search", KIND_PAGE, null, -1, false));
        out.add(new Entry(KEY_PROFILE, "我的", GROUP_TAIL, "person", KIND_PAGE, null, -1, false));
        out.add(new Entry(KEY_SETTINGS, "设置", GROUP_TAIL, "settings", KIND_PAGE, null, -1, false));
        out.add(new Entry(KEY_EXIT, "退出", GROUP_TAIL, "logout", KIND_EXIT, null, -1, false));
        return out;
    }

    private static Entry homeEntry(HomeTab t, String title, String group, boolean account) {
        return new Entry("home:" + t.def, title, group, null, THEATER_PAGE.equals(t.page) ? KIND_THEATER : KIND_FEED, t.def, -1, account);
    }
    private static Entry channelEntry(Channel c, String title, String group, int kind) {
        long id = -1;
        if (kind == KIND_LIVE) try { id = Long.parseLong(c.key.substring(5)); } catch (RuntimeException ignored) {}
        return new Entry(c.key, title, group, null, kind, null, id, false);
    }

    private void logInventory() {
        StringBuilder b = new StringBuilder("channels home=[");
        for (HomeTab t : homeCache) b.append(t.def).append('/').append(t.title).append('/').append(t.page).append(' ');
        b.append("] discover").append(discoverFeedMode ? "(feed)" : "").append("=[");
        for (Channel c : discoverCache) b.append(c.key).append('/').append(c.title).append(' ');
        b.append("] live=[");
        for (Channel c : liveCache) b.append(c.key).append('/').append(c.title).append(' ');
        b.append("] list=").append(entries);
        String line = b.toString();
        if (line.equals(lastLog)) return;
        lastLog = line;
        try { Log.i(TAG, line); } catch (RuntimeException ignored) {}
    }

    // ------------------------------------------------------------------ current channel

    /** Key of the channel the native models say is current, or "" (never derived from our focus). */
    public String currentKey() {
        Activity activity = host.activity();
        Object menu = menu(activity);
        if (menu == null) return "";
        try {
            int type = sectionType(menu);
            Object page = field(menu, "Q");
            if (type == TYPE_HOME) {
                if (!NativeActions.isHomeForeground(activity)) return "";
                Object change = homeChange(page);
                String def = change == null ? null : homeCurrentDef(change);
                return def == null ? "" : "home:" + def;
            }
            if (type == TYPE_DISCOVER) {
                Object discover = discoverPage(page);
                if (discover == null) return KEY_DISCOVER;
                int index = discoverIndex(discover);
                Object adapter = field(discover, "n"), raw = adapter == null ? null : field(adapter, "a");
                if (index < 0 || !(raw instanceof List) || index >= ((List<?>) raw).size()) return KEY_DISCOVER;
                return discoverKey(((List<?>) raw).get(index), index);
            }
            if (type == TYPE_LIVE) {
                Object live = livePage(page);
                long id = live == null ? -1 : liveCurrentId(live);
                return id < 0 ? KEY_LIVE : "live:" + id;
            }
        } catch (Throwable ignored) {}
        return "";
    }

    /** Index of the current channel in {@code list} (section entry as fallback), or -1. */
    public int indexOfCurrent(List<Entry> list) {
        String key = currentKey();
        if (key.isEmpty() || list == null) return -1;
        for (int i = 0; i < list.size(); i++) if (list.get(i).key.equals(key)) return i;
        String section = key.startsWith("live") ? KEY_LIVE : key.startsWith("discover") ? KEY_DISCOVER : null;
        if (section != null) for (int i = 0; i < list.size(); i++) if (list.get(i).key.equals(section)) return i;
        return -1;
    }

    // ------------------------------------------------------------------ selection

    /**
     * Switches to {@code entry} through native controls. Asynchronous steps run on the host
     * Handler with bounded polls; a newer select cancels an older one. Returns false when the entry
     * cannot be started (the host hint is already shown in that case).
     */
    public boolean select(Entry entry) {
        if (entry == null) return false;
        cancelPending();
        if (router != null) try { if (router.route(entry)) return true; } catch (Throwable error) { log("channel router failed " + error); }
        switch (entry.kind) {
            case KIND_VIDEO: host.openVideoPanel(); return true;
            case KIND_PAGE: host.openPage(entry.key); return true;
            case KIND_EXIT: if (exitAction != null) { exitAction.run(); return true; } return false;
            default: break;
        }
        Activity activity = host.activity();
        if (activity == null || activity.isFinishing() || menu(activity) == null) { host.hint(EMPTY_HINT); return false; }
        if (entry.account && needsLogin(activity)) return true;
        Task task = new Task(entry, ++token);
        running = task.id;
        log("channel select " + entry.key);
        task.run();
        return true;
    }

    public void cancelPending() { token++; running = -1; }

    /** True while a {@link #select} is still polling (section/tab/first item). Main thread. */
    public boolean pending() { return running >= 0 && running == token; }

    /**
     * True while the native current page is, or is about to become, a fullscreen short-video feed:
     * a home tab whose page is not the theater grid, or discover in feed mode ({@code w.d.j}). Used
     * by the host to tell a feed that is still loading apart from a native grid page.
     */
    public boolean feedContext() {
        Activity activity = host.activity();
        Object menu = menu(activity);
        if (menu == null) return false;
        try {
            int type = sectionType(menu);
            Object page = field(menu, "Q");
            if (type == TYPE_HOME) {
                if (!NativeActions.isHomeForeground(activity)) return false;
                Object change = homeChange(page);
                if (change == null) return true;
                Object fragment = homeCurrentPage(change);
                return fragment == null || !isClass(fragment, THEATER_PAGE);
            }
            if (type == TYPE_DISCOVER) return isClass(discoverPage(page), DISCOVER_FEED);
        } catch (Throwable ignored) {}
        return false;
    }

    /** True while the native current channel is the home 关注 feed (tabDef follow or page d.q.m). */
    public boolean followCurrent() {
        Activity activity = host.activity();
        Object menu = menu(activity);
        if (menu == null || sectionType(menu) != TYPE_HOME || !NativeActions.isHomeForeground(activity)) return false;
        try {
            Object change = homeChange(field(menu, "Q"));
            if (change == null) return false;
            if ("follow".equals(homeCurrentDef(change))) return true;
            return isClass(homeCurrentPage(change), HOME_FOLLOW_PAGE);
        } catch (Throwable unavailable) { return false; }
    }

    private static Object homeCurrentPage(Object change) throws ReflectiveOperationException {
        int index = homeCurrentIndex(change);
        Object pages = field(change, "w");
        return index >= 0 && pages instanceof List && index < ((List<?>) pages).size() ? ((List<?>) pages).get(index) : null;
    }

    private boolean needsLogin(Activity activity) {
        NativeAccount.State state = NativeAccount.read(activity);
        if (!state.available || state.loggedIn) return false;
        // v5 login page; if the host has none, the native follow gate (z("follow")) shows login.
        return host.requireLogin();
    }

    private static final int PHASE_SECTION = 0, PHASE_TAB = 1, PHASE_CONTENT = 2;

    private final class Task implements Runnable {
        final Entry entry; final int id;
        int phase = PHASE_SECTION; long deadline; boolean sent;
        Task(Entry entry, int id) { this.entry = entry; this.id = id; deadline = SystemClock.uptimeMillis() + STEP_TIMEOUT_MS; }

        @Override public void run() {
            if (id != token) return;
            Activity activity = host.activity();
            if (activity == null || activity.isFinishing()) return;
            int result;
            try { result = step(activity); } catch (Throwable error) { log("channel step failed " + entry.key + " " + error); result = FAIL; }
            if (result == DONE) { if (running == id) running = -1; return; }
            if (result == FAIL || SystemClock.uptimeMillis() > deadline) {
                log("channel select gave up " + entry.key + " phase=" + phase);
                if (running == id) running = -1;
                token++;
                host.hint(EMPTY_HINT);
                return;
            }
            Handler ui = host.ui();
            if (ui != null) ui.postDelayed(this, POLL_MS);
        }

        private void next(int to) { phase = to; sent = false; deadline = SystemClock.uptimeMillis() + (to == PHASE_CONTENT ? CONTENT_TIMEOUT_MS : STEP_TIMEOUT_MS); }

        private int step(Activity activity) throws ReflectiveOperationException {
            Object menu = menu(activity);
            if (menu == null) return FAIL;
            int section = entry.kind == KIND_LIVE ? TYPE_LIVE : entry.kind == KIND_DISCOVER ? TYPE_DISCOVER : TYPE_HOME;
            if (phase == PHASE_SECTION) {
                if (sectionReady(activity, menu, section)) { next(PHASE_TAB); return step(activity); }
                if (!sent) {
                    if (sectionType(menu) == section) { sent = true; return WAIT; }
                    sent = true;
                    if (!NativeActions.selectSection(activity, section == TYPE_HOME ? "首页" : section == TYPE_LIVE ? "直播" : "发现")) return FAIL;
                }
                return WAIT;
            }
            if (phase == PHASE_TAB) {
                int state = section == TYPE_HOME ? homeTab(menu) : section == TYPE_LIVE ? liveTab(menu) : discoverTab(menu);
                if (state != DONE) return state;
                if (!entry.opensFirstItem()) return DONE;
                next(PHASE_CONTENT);
                return step(activity);
            }
            boolean opened = section == TYPE_HOME ? (entry.kind == KIND_FOLLOW_LIVE ? openFollowLive(activity) : openTheater(menu))
                    : section == TYPE_LIVE ? openLiveRoom(menu) : openDiscoverItem(menu);
            if (opened) { token++; log("channel opened card page " + entry.key); return DONE; }
            return WAIT;
        }

        private int homeTab(Object menu) throws ReflectiveOperationException {
            Object change = homeChange(field(menu, "Q"));
            if (change == null) return WAIT;
            int index = homeIndexOf(change, entry.tabDef);
            if (index < 0) return FAIL;
            if (homeCurrentIndex(change) == index) return DONE;
            if (!sent) {
                sent = true;
                Object strip = field(change, "t");
                if (strip == null) return FAIL;
                strip.getClass().getMethod("z", String.class).invoke(strip, entry.tabDef);
                log("channel tab command " + entry.tabDef);
                // Feeds need no confirmation; the native controller may revert (login/location).
                if (!entry.opensFirstItem()) return DONE;
            }
            return WAIT;
        }

        private int liveTab(Object menu) throws ReflectiveOperationException {
            Object page = livePage(field(menu, "Q"));
            if (page == null) return WAIT;
            if (entry.liveId < 0) return DONE;
            int index = liveIndexOf(page, entry.liveId);
            if (index < 0) return FAIL;
            if (pagerIndex(field(page, "n")) == index) return DONE;
            if (!sent) { sent = true; if (!clickDuxTab(field(page, "p"), index)) return FAIL; }
            return WAIT;
        }

        private int discoverTab(Object menu) throws ReflectiveOperationException {
            Object page = discoverPage(field(menu, "Q"));
            if (page == null) return WAIT;
            if (KEY_DISCOVER.equals(entry.key)) return DONE;
            int index = discoverIndexOf(page, entry.key);
            if (index < 0) return FAIL;
            if (discoverIndex(page) == index) return DONE;
            if (!sent) { sent = true; if (!clickDuxTab(viewIn(page, DISCOVER_TABS_ID), index)) return FAIL; }
            return WAIT;
        }

        private boolean openTheater(Object menu) throws ReflectiveOperationException {
            Object change = homeChange(field(menu, "Q"));
            if (change == null) return false;
            int index = homeCurrentIndex(change);
            Object pages = field(change, "w");
            if (index < 0 || !(pages instanceof List) || index >= ((List<?>) pages).size()) return false;
            Object fragment = ((List<?>) pages).get(index);
            if (!isClass(fragment, THEATER_PAGE)) return false;
            View root = fragmentView(fragment);
            // The current theater sub-page's album grid becomes our 短剧 card page; the user picks
            // the drama (OK clicks its native card), we never jump into the first one.
            View grid = largestAlbumGrid(root);
            if (grid == null) return false;
            host.open(GridPage.dramaChannel(host, entry.title, grid));
            return true;
        }

        /** The follow tab is current: show the followed people live now and let the user pick one
         * (the native skylight is a picker too); never enter the first room by itself. */
        private boolean openFollowLive(Activity activity) {
            if (FollowActions.items(activity).isEmpty()) return false;
            followLiveSeenAt = SystemClock.uptimeMillis();
            host.open(GridPage.followLive(host));
            return true;
        }

        private boolean openLiveRoom(Object menu) throws ReflectiveOperationException {
            Object page = livePage(field(menu, "Q"));
            if (page == null) return false;
            long id = liveCurrentId(page);
            if (id < 0 || (entry.liveId >= 0 && id != entry.liveId)) return false;
            View recycler = liveGrid(page, id);
            if (recycler == null) return false;
            if (KEY_LIVE.equals(entry.key)) {
                // 直播: every native category is a tab of one card page, starting at the native current one.
                try { readLive(menu); } catch (Throwable ignored) {}
                ArrayList<String> labels = new ArrayList<>(); ArrayList<GridPage.NativeTab> tabs = new ArrayList<>(); int initial = 0;
                for (Channel c : liveCache) {
                    if (c.key.equals(dramaKey)) continue;
                    long cid; try { cid = Long.parseLong(c.key.substring(5)); } catch (RuntimeException bad) { continue; }
                    if (cid == id) initial = labels.size();
                    labels.add(c.title); tabs.add(liveCategoryTab(cid, c.title));
                }
                if (!labels.isEmpty()) { host.open(GridPage.liveChannel(host, labels, tabs, initial)); return true; }
            }
            // The native category grid is where users pick a room: show it as our card page
            // (rooms read from that grid, OK enters through its card), never jump into room #1.
            String title = entry.title.startsWith("直播 · ") || SHORT_DRAMA.equals(entry.title) ? entry.title : "直播 · " + entry.title;
            if (KEY_LIVE.equals(entry.key)) title = "直播";
            host.open(GridPage.liveChannel(host, title, recycler));
            return true;
        }

        private boolean openDiscoverItem(Object menu) throws ReflectiveOperationException {
            Object page = discoverPage(field(menu, "Q"));
            if (page == null) return false;
            if (isClass(page, DISCOVER_FEED)) return true;          // feed mode: already playing
            int index = discoverIndex(page);
            Object adapter = field(page, "n"), pages = adapter == null ? null : field(adapter, "b");
            if (index < 0 || !(pages instanceof List) || index >= ((List<?>) pages).size()) return false;
            Object fragment = ((List<?>) pages).get(index);
            if (!isClass(fragment, DISCOVER_CHANNEL_PAGE)) return false;
            Object recycler = field(fragment, "I");
            if (!(recycler instanceof View) || !((View) recycler).isAttachedToWindow()) return false;
            if (KEY_DISCOVER.equals(entry.key)) {
                // 发现: every native discovery channel is a tab, starting at the native current one.
                try { readDiscover(menu); } catch (Throwable ignored) {}
                String current = discoverKey(((List<?>) field(adapter, "a")).get(index), index);
                ArrayList<String> labels = new ArrayList<>(); ArrayList<GridPage.NativeTab> tabs = new ArrayList<>(); int initial = 0;
                for (Channel c : discoverCache) {
                    if (c.key.equals(dramaKey)) continue;
                    if (c.key.equals(current)) initial = labels.size();
                    labels.add(c.title); tabs.add(discoverChannelTab(c.key));
                }
                if (!labels.isEmpty()) { host.open(GridPage.discoverChannel(host, labels, tabs, initial)); return true; }
            }
            // Same for 发现: the channel's card grid (its own list model), OK opens the card natively.
            String title = KEY_DISCOVER.equals(entry.key) ? "发现" : entry.title.startsWith("发现 · ") || SHORT_DRAMA.equals(entry.title) ? entry.title : "发现 · " + entry.title;
            host.open(GridPage.discoverChannel(host, title, fragment));
            return true;
        }
    }

    private static final int WAIT = 0, DONE = 1, FAIL = 2;

    /** The attached room grid of live category {@code id} when it is the native current one, else null. */
    private static View liveGrid(Object page, long id) throws ReflectiveOperationException {
        if (page == null || liveCurrentId(page) != id) return null;
        Object adapter = field(page, "t"), cache = adapter == null ? null : field(adapter, "b");
        if (!(cache instanceof Map)) return null;
        Object fragment = ((Map<?, ?>) cache).get(id);
        Object recycler = fragment == null ? null : field(fragment, "t");
        return recycler instanceof View && ((View) recycler).isAttachedToWindow() ? (View) recycler : null;
    }

    /** Card-page tab for one live category: native Dux tab click, then that category's room grid. */
    private GridPage.NativeTab liveCategoryTab(final long id, final String title) {
        return new GridPage.NativeTab() {
            @Override public boolean select() {
                try {
                    Object menu = menu(host.activity()); if (menu == null || sectionType(menu) != TYPE_LIVE) return false;
                    Object page = livePage(field(menu, "Q")); if (page == null) return false;
                    int index = liveIndexOf(page, id); if (index < 0) return false;
                    return pagerIndex(field(page, "n")) == index || clickDuxTab(field(page, "p"), index);
                } catch (Throwable unavailable) { return false; }
            }
            @Override public NativeLists.Source open(NativeLists.Callback callback) {
                try {
                    Object menu = menu(host.activity()); if (menu == null || sectionType(menu) != TYPE_LIVE) return null;
                    View grid = liveGrid(livePage(field(menu, "Q")), id);
                    return grid == null ? null : NativeLists.liveRooms(grid, title, callback);
                } catch (Throwable unavailable) { return null; }
            }
        };
    }

    /** Card-page tab for one discovery channel: native Dux tab click, then that channel's card list. */
    private GridPage.NativeTab discoverChannelTab(final String key) {
        return new GridPage.NativeTab() {
            @Override public boolean select() {
                try {
                    Object menu = menu(host.activity()); if (menu == null || sectionType(menu) != TYPE_DISCOVER) return false;
                    Object page = discoverPage(field(menu, "Q")); if (page == null || isClass(page, DISCOVER_FEED)) return false;
                    int index = discoverIndexOf(page, key); if (index < 0) return false;
                    return discoverIndex(page) == index || clickDuxTab(viewIn(page, DISCOVER_TABS_ID), index);
                } catch (Throwable unavailable) { return false; }
            }
            @Override public NativeLists.Source open(NativeLists.Callback callback) {
                try {
                    Object menu = menu(host.activity()); if (menu == null || sectionType(menu) != TYPE_DISCOVER) return null;
                    Object page = discoverPage(field(menu, "Q")); if (page == null) return null;
                    int index = discoverIndexOf(page, key);
                    if (index < 0 || discoverIndex(page) != index) return null;
                    Object adapter = field(page, "n"), pages = adapter == null ? null : field(adapter, "b");
                    if (!(pages instanceof List) || index >= ((List<?>) pages).size()) return null;
                    Object fragment = ((List<?>) pages).get(index);
                    if (!isClass(fragment, DISCOVER_CHANNEL_PAGE)) return null;
                    Object recycler = field(fragment, "I");
                    if (!(recycler instanceof View) || !((View) recycler).isAttachedToWindow()) return null;
                    return NativeLists.discover(fragment, callback);
                } catch (Throwable unavailable) { return null; }
            }
        };
    }

    private boolean sectionReady(Activity activity, Object menu, int section) throws ReflectiveOperationException {
        if (sectionType(menu) != section) return false;
        Object page = field(menu, "Q");
        if (section == TYPE_HOME) return NativeActions.isHomeForeground(activity) && homeChange(page) != null;
        if (section == TYPE_LIVE) { Object live = livePage(page); return live != null && liveCurrentId(live) >= 0; }
        Object discover = discoverPage(page);
        return discover != null && discoverIndex(discover) >= 0;
    }

    // ------------------------------------------------------------------ native model helpers

    private static Object menu(Activity activity) {
        if (!NativeActions.isMainActivity(activity)) return null;
        try { Object menu = field(activity, "j"); return isClass(menu, MENU) ? menu : null; }
        catch (Throwable unavailable) { return null; }
    }
    private static int sectionType(Object menu) {
        try { Object v = field(menu, "V"); return v instanceof Number ? ((Number) v).intValue() : Integer.MIN_VALUE; }
        catch (Throwable unavailable) { return Integer.MIN_VALUE; }
    }
    /** Current page when that section is selected, else the retained page in R. */
    private static Object page(Object menu, int type) {
        try {
            if (sectionType(menu) == type) { Object q = field(menu, "Q"); if (q != null) return q; }
            Object cache = field(menu, "R");
            return cache instanceof SparseArray ? ((SparseArray<?>) cache).get(type) : null;
        } catch (Throwable unavailable) { return null; }
    }
    /** Mirrors NativeActions.selectSection: the button or an ancestor up to the sidebar has a listener. */
    private static boolean sectionClickable(Object menu, int type) {
        try {
            Object raw = field(menu, "S");
            Object view = raw instanceof SparseArray ? ((SparseArray<?>) raw).get(type) : null;
            for (View v = view instanceof View ? (View) view : null; v != null; ) {
                if (v.isEnabled() && v.hasOnClickListeners()) return true;
                if (v.getId() == SIDEBAR_ID) return false;
                ViewParent parent = v.getParent(); v = parent instanceof View ? (View) parent : null;
            }
        } catch (Throwable unavailable) {}
        return false;
    }
    private static Object homeChange(Object page) throws ReflectiveOperationException {
        if (!isClass(page, HOME_HOST)) return null;
        Object change = field(page, "m");
        return isClass(change, HOME_CHANGE) ? change : null;
    }
    private static int homeCurrentIndex(Object change) throws ReflectiveOperationException { return pagerIndex(field(change, "p")); }
    private static String homeCurrentDef(Object change) throws ReflectiveOperationException {
        int index = homeCurrentIndex(change);
        Object tabs = field(change, "J");
        if (index < 0 || !(tabs instanceof List) || index >= ((List<?>) tabs).size()) return null;
        Object info = ((List<?>) tabs).get(index);
        Object def = info == null ? null : call(info, "getTabDef");
        return def instanceof String && !((String) def).isEmpty() ? (String) def : null;
    }
    private static int homeIndexOf(Object change, String def) throws ReflectiveOperationException {
        Object tabs = field(change, "J");
        if (def == null || !(tabs instanceof List)) return -1;
        List<?> list = (List<?>) tabs;
        for (int i = 0; i < list.size(); i++) { Object info = list.get(i); if (info != null && def.equals(call(info, "getTabDef"))) return i; }
        return -1;
    }
    private static Object discoverPage(Object page) {
        if (!isClass(page, DISCOVER_GRID) && !isClass(page, DISCOVER_FEED)) return null;
        try { return isClass(field(page, "n"), DISCOVER_ADAPTER) ? page : null; } catch (Throwable unavailable) { return null; }
    }
    private static int discoverIndex(Object page) throws ReflectiveOperationException {
        View pager = viewIn(page, DISCOVER_PAGER_ID);
        if (pager == null || pager.getClass().getMethod("getAdapter").invoke(pager) != field(page, "n")) return -1;
        return pagerIndex(pager);
    }
    private static int discoverIndexOf(Object page, String key) throws ReflectiveOperationException {
        Object adapter = field(page, "n"), raw = adapter == null ? null : field(adapter, "a");
        if (!(raw instanceof List)) return -1;
        List<?> list = (List<?>) raw;
        for (int i = 0; i < list.size(); i++) if (list.get(i) != null && discoverKey(list.get(i), i).equals(key)) return i;
        return -1;
    }
    private static String discoverKey(Object channel, int index) {
        try {
            Object id = call(channel, "getChannelId");
            if (id instanceof String && !((String) id).isEmpty()) return "discover:" + id;
            return "discover:custom:" + call(channel, "getCustomChannel") + ":" + index;
        } catch (Throwable unavailable) { return "discover:index:" + index; }
    }
    private static Object livePage(Object drawer) {
        if (!isClass(drawer, LIVE_DRAWER)) return null;
        try {
            Object page = field(drawer, "K");
            if (!isClass(page, LIVE_PAGE) || !isClass(field(page, "t"), LIVE_ADAPTER)) return null;
            Object pager = field(page, "n");
            return pager != null && pager.getClass().getMethod("getAdapter").invoke(pager) == field(page, "t") ? page : null;
        } catch (Throwable unavailable) { return null; }
    }
    private static long liveCurrentId(Object page) throws ReflectiveOperationException {
        int index = pagerIndex(field(page, "n"));
        Object adapter = field(page, "t"), raw = adapter == null ? null : field(adapter, "a");
        if (index < 0 || !(raw instanceof List) || index >= ((List<?>) raw).size()) return -1;
        Object item = ((List<?>) raw).get(index), id = item == null ? null : field(item, "a");
        return id instanceof Number ? ((Number) id).longValue() : -1;
    }
    private static int liveIndexOf(Object page, long id) throws ReflectiveOperationException {
        Object adapter = field(page, "t"), raw = adapter == null ? null : field(adapter, "a");
        if (!(raw instanceof List)) return -1;
        List<?> list = (List<?>) raw;
        for (int i = 0; i < list.size(); i++) {
            Object item = list.get(i), value = item == null ? null : field(item, "a");
            if (value instanceof Number && ((Number) value).longValue() == id) return i;
        }
        return -1;
    }
    private static int pagerIndex(Object pager) {
        if (pager == null) return -1;
        try { Object v = pager.getClass().getMethod("getCurrentItem").invoke(pager); return v instanceof Number ? ((Number) v).intValue() : -1; }
        catch (Throwable unavailable) { return -1; }
    }
    /** Dux TabView.performClick keeps the original repeat/refresh/login callback chain. */
    private static boolean clickDuxTab(Object strip, int index) {
        if (!(strip instanceof View) || (!isClass(strip, DISCOVER_STRIP) && !isClass(strip, LIVE_STRIP))) return false;
        try {
            Object tab = strip.getClass().getMethod("i", int.class).invoke(strip, index);
            Object raw = tab == null ? null : field(tab, "g");
            if (!(raw instanceof View)) return false;
            View target = (View) raw;
            return target.isEnabled() && descendant(target, (View) strip) && target.performClick();
        } catch (Throwable unavailable) { return false; }
    }
    private static View viewIn(Object fragment, int id) {
        View root = fragmentView(fragment);
        return root == null ? null : root.findViewById(id);
    }
    private static View fragmentView(Object fragment) {
        if (fragment == null) return null;
        try { Object root = fragment.getClass().getMethod("getView").invoke(fragment); return root instanceof View ? (View) root : null; }
        catch (Throwable unavailable) { return null; }
    }
    /** Largest visible RecyclerView under {@code root} whose adapter lists 短剧 albums. */
    private static View largestAlbumGrid(View root) {
        if (root == null || !root.isAttachedToWindow()) return null;
        ArrayList<View> found = new ArrayList<>();
        collectRecyclers(root, found);
        View best = null; long area = 0; Rect rect = new Rect();
        for (View v : found) {
            if (!NativeLists.isAlbumGrid(v) || !v.getGlobalVisibleRect(rect)) continue;
            long a = (long) rect.width() * rect.height();
            if (a > area) { area = a; best = v; }
        }
        return best;
    }
    private static void collectRecyclers(View view, List<View> out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (isClass(view, RECYCLER) && view.isShown()) out.add(view);
        if (view instanceof ViewGroup) { ViewGroup g = (ViewGroup) view; for (int i = 0; i < g.getChildCount(); i++) collectRecyclers(g.getChildAt(i), out); }
    }


    private static Object field(Object object, String name) throws ReflectiveOperationException { return object == null ? null : object.getClass().getField(name).get(object); }
    private static Object call(Object object, String name) throws ReflectiveOperationException { return object.getClass().getMethod(name).invoke(object); }
    private static String text(Object value) { return value instanceof CharSequence ? value.toString().trim() : ""; }
    private static boolean isClass(Object object, String name) {
        if (object == null) return false;
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) if (name.equals(type.getName())) return true;
        return false;
    }
    private static boolean descendant(View view, View root) { for (ViewParent p = view.getParent(); p instanceof View; p = p.getParent()) if (p == root) return true; return false; }
    private static void log(String message) { try { Log.i(TAG, message); } catch (RuntimeException ignored) {} }
}
