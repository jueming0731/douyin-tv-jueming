package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * v5 grid page (docs/tv-redesign-v5.html §11 我的, §12 话题/音乐, author works). One class for every
 * kind: a header (avatar or round icon, 40px title, 24px subtitle with bold numbers), an optional
 * row of 58px tab pills, and a 6-column grid of vertical 3:4 cards over a translucent page wash
 * tinted by {@link TvUi.Host#tint()}. Full-page layer: {@link #coversPlayback()} is true.
 *
 * <p>Geometry (1920×1080, converted with {@link TvStyle#px}): 96×54 safe area; header top 54,
 * avatar 96; tabs top 188; cards top 284 (188 without tabs), 28 gap, image radius 20, title 24px two
 * lines; focus = {@link TvStyle#card} (white ring, 8% scale, lift).
 *
 * <p>Keys: arrows move between cards (repeat allowed), ↑ on the first row goes to the tabs, ← → on
 * the tabs switch tab, ↓ / OK on the tabs enters the grid, OK on a card opens it fullscreen with
 * native list paging ({@link NativeLists.Source#open}); OK on the error state retries; BACK closes
 * the page ({@link TvUi.Host#close}). When focus reaches the last row the next page is requested.
 * After DetailActivity returns, the focused card and scroll position are restored.
 *
 * <p>Data never comes from fixtures: lists are {@link NativeLists} sources over the original
 * models, 观看历史 is {@link WatchHistory#entries()} and plays through {@link WatchHistory#replay}.
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>Fullscreen paging/return through DetailActivity with the handed-over model (see NativeLists).</li>
 * <li>观看历史 has no native list context: each entry opens as a single video (DetailPresenter path),
 * so 上下 inside DetailActivity does not walk the history list.</li>
 * <li>The 我的 header reads the cached UserManager user; it is not refreshed from the network here.</li>
 * <li>The topic header shows 次播放 and 人参与 (Challenge.getUserCount); the native Challenge
 * model exposes no video count, so the spec's “个视频” is not shown rather than invented.</li>
 * </ul>
 */
public final class GridPage implements TvUi.Layer {
    private static final int COLUMNS = 6;
    private static final int R_TABS = 0, R_GRID = 1;
    private static final int TITLE_IDLE = 0xffdfe3ea, TAB_IDLE = 0xffc9cfda, PLACEHOLDER = 0xff1c1e24;

    /** Header model; filled from native objects only. */
    static final class Header {
        String title = "";
        List<NativeLists.Stat> stats = Collections.emptyList();
        String imageUrl = "";
        /** Circle avatar (people) or rounded square (topic/music). */
        boolean circle = true;
        /** Fallback outlined icon when there is no image. */
        String icon = "person";
        /** Use NativeAccount's original avatar view/binding and refresh stats from UserManager on tick. */
        boolean currentUser;
    }

    interface SourceFactory { NativeLists.Source create(NativeLists.Callback callback); }

    /**
     * A tab backed by one category page of a native section (直播 / 发现): the native section must
     * show that category (its own tab strip) before the category's list can be read or opened. Only
     * one native category is current at a time, so switching tabs releases the other tab's source.
     * Main thread.
     */
    public interface NativeTab {
        /** Ask the native section to show this category; false when that is impossible. */
        boolean select();
        /** The category is current natively and its list view is ready: its source, else null (no side effects). */
        NativeLists.Source open(NativeLists.Callback callback);
    }
    private static final long NATIVE_TAB_TIMEOUT_MS = 4000, NATIVE_TAB_POLL_MS = 100;

    private static final class Tab {
        final String label, empty;
        final SourceFactory factory;
        final NativeTab nativeTab;
        long nativeDeadline;
        final boolean history;
        NativeLists.Source source;
        List<Object> items = new ArrayList<>();
        boolean hasMore, loading, failed, loaded, moreRequested;
        int focus;
        long historyVersion = -1;
        Tab(String label, String empty, SourceFactory factory, boolean history) { this.label = label; this.empty = empty; this.factory = factory; this.history = history; this.nativeTab = null; }
        Tab(String label, String empty, NativeTab nativeTab) { this.label = label; this.empty = empty; this.factory = null; this.history = false; this.nativeTab = nativeTab; }
    }

    private final TvUi.Host host;
    private final Context c;
    private final Header header;
    private final List<Tab> tabs;
    private TvUi.Layer owner = this;
    /** Channel pages: BACK goes back to the channel list. */
    private Runnable onBack;
    private int tab, region = R_GRID;
    private boolean released, entered, awaitingReturn;
    private long lastHeaderRead;

    // views
    private final FrameLayout root;
    private final CoverBackdrop backdrop;
    private final View avatar, avatarIcon;
    private final TextView title, subtitle, footer;
    private final TvState state;
    private final LinearLayout tabRow;
    private final ArrayList<TextView> tabViews = new ArrayList<>();
    private final ListView list;
    private final Adapter adapter = new Adapter();
    private ViewTreeObserver.OnWindowFocusChangeListener windowFocus;
    private ViewTreeObserver observed;

    // geometry
    private final int cardW, imageH, titleH, gap, rowGap, rowH, listPadTop, avatarSize;

    // =====================================================================================
    // Factories
    // =====================================================================================

    /**
     * 我的: header from UserManager's current user; tabs 作品 / 点赞 / 收藏 (only when native collection is
     * enabled) / 观看历史. Teen mode keeps 收藏 and 观看历史 only. Requires a logged-in account; use
     * {@link ProfilePage} for the login gate.
     */
    public static GridPage profile(TvUi.Host host) {
        final String uid = NativeLists.currentUid();
        Header h = new Header();
        h.currentUser = true;
        readCurrentUser(h);
        ArrayList<Tab> list = new ArrayList<>();
        boolean teen = NativeLists.teenMode();
        if (!teen) {
            list.add(new Tab("作品", "还没有作品", cb -> NativeLists.works(uid, true, cb), false));
            list.add(new Tab("点赞", "还没有点赞的视频", cb -> NativeLists.likes(uid, true, cb), false));
        }
        if (NativeLists.collectEnabled()) list.add(new Tab("收藏", "还没有收藏的视频", NativeLists::favorites, false));
        list.add(new Tab("观看历史", "还没有观看历史", null, true));
        return new GridPage(host, h, list);
    }

    /** Author works by uid (header shows the nickname; counts appear only with {@link #author(TvUi.Host, Object)}). */
    public static GridPage author(TvUi.Host host, final String uid, String secUid, String nickname) {
        Header h = new Header();
        h.title = nickname == null ? "" : nickname.trim();
        ArrayList<Tab> list = new ArrayList<>();
        list.add(new Tab("作品", "还没有作品", cb -> NativeLists.authorWorks(uid, cb), false));
        return new GridPage(host, h, list);
    }

    /** Author works from a native User (Aweme.getAuthor() or a following Person.user). */
    public static GridPage author(TvUi.Host host, Object nativeUser) {
        NativeLists.Header data = NativeLists.userHeader(nativeUser, false);
        final String uid = NativeLists.text(NativeLists.optional(nativeUser, "getUid"));
        Header h = new Header();
        h.title = data.title; h.stats = data.stats; h.imageUrl = data.imageUrl;
        ArrayList<Tab> list = new ArrayList<>();
        list.add(new Tab("作品", "还没有作品", cb -> NativeLists.authorWorks(uid, cb), false));
        return new GridPage(host, h, list);
    }

    /** 话题: "#name", tabs 最热 (type 2) / 最新 (type 3); header numbers from the native challenge detail. */
    public static GridPage topic(TvUi.Host host, final String cid, final String name) {
        final Header h = new Header();
        String clean = name == null ? "" : name.trim();
        if (clean.startsWith("#")) clean = clean.substring(1);
        final String tag = clean;
        h.title = tag.isEmpty() ? "话题" : "#" + tag;
        h.circle = false; h.icon = "tag";
        ArrayList<Tab> list = new ArrayList<>();
        list.add(new Tab("最热", "暂时没有视频", cb -> NativeLists.topic(cid, tag, false, cb), false));
        list.add(new Tab("最新", "暂时没有视频", cb -> NativeLists.topic(cid, tag, true, cb), false));
        final GridPage page = new GridPage(host, h, list);
        NativeLists.topicHeader(cid, tag, new NativeLists.HeaderCallback() {
            @Override public void onHeader(NativeLists.Header header) {
                if (!header.title.isEmpty()) h.title = header.title;
                h.stats = header.stats; h.imageUrl = header.imageUrl;
                page.bindHeader();
            }
            @Override public void onError(String message) { /* keep the name; no invented numbers */ }
        });
        return page;
    }

    /**
     * 发现 channel card page (the native card grid users pick from): the native DiscoveryFragment's
     * own list; OK opens the card through the fragment's click path, so 上下 in the detail page
     * walks this list. BACK returns to the channel list.
     */
    public static GridPage discoverChannel(TvUi.Host host, String title, final Object fragment) {
        Header h = new Header();
        h.title = title == null || title.isEmpty() ? "发现" : title;
        h.circle = false; h.icon = "explore";
        ArrayList<Tab> list = new ArrayList<>();
        list.add(new Tab(h.title, "暂时没有视频", cb -> NativeLists.discover(fragment, cb), false));
        GridPage page = new GridPage(host, h, list);
        page.onBack = host::openChannels;
        return page;
    }

    /**
     * 直播 channel card page with one tab per native live category (the native page's own order);
     * ← → on the tabs switch the native category first, then read its room grid. OK enters through
     * the native card. BACK returns to the channel list.
     */
    public static GridPage liveChannel(TvUi.Host host, List<String> labels, List<NativeTab> categories, int initial) {
        Header h = new Header();
        h.title = "直播"; h.circle = false; h.icon = "live_tv";
        GridPage page = new GridPage(host, h, nativeTabs(labels, categories, "暂时没有直播"));
        page.tab = Math.max(0, Math.min(initial, page.tabs.size() - 1));
        page.onBack = host::openChannels;
        return page;
    }

    /** 发现 channel card page with one tab per native discovery channel; same rules as {@link #liveChannel(TvUi.Host, List, List, int)}. */
    public static GridPage discoverChannel(TvUi.Host host, List<String> labels, List<NativeTab> channels, int initial) {
        Header h = new Header();
        h.title = "发现"; h.circle = false; h.icon = "explore";
        GridPage page = new GridPage(host, h, nativeTabs(labels, channels, "暂时没有视频"));
        page.tab = Math.max(0, Math.min(initial, page.tabs.size() - 1));
        page.onBack = host::openChannels;
        return page;
    }

    private static List<Tab> nativeTabs(List<String> labels, List<NativeTab> natives, String empty) {
        ArrayList<Tab> list = new ArrayList<>();
        for (int i = 0; i < labels.size() && i < natives.size(); i++) list.add(new Tab(labels.get(i), empty, natives.get(i)));
        return list;
    }

    /** 直播 channel card page: rooms of the native category grid; OK enters through the native card. */
    public static GridPage liveChannel(TvUi.Host host, String title, final View grid) {
        Header h = new Header();
        h.title = title == null || title.isEmpty() ? "直播" : title;
        h.circle = false; h.icon = "live_tv";
        final String category = h.title.startsWith("直播 · ") ? h.title.substring(5) : h.title;
        ArrayList<Tab> list = new ArrayList<>();
        list.add(new Tab(h.title, "暂时没有直播", cb -> NativeLists.liveRooms(grid, category, cb), false));
        GridPage page = new GridPage(host, h, list);
        page.onBack = host::openChannels;
        return page;
    }

    /** 我关注的直播: the followed people live now (native follow-tab skylight); OK enters that person's room. */
    public static GridPage followLive(TvUi.Host host) {
        Header h = new Header();
        h.title = "我关注的直播";
        h.circle = false; h.icon = "sensors";
        final Activity activity = host.activity();
        ArrayList<Tab> list = new ArrayList<>();
        list.add(new Tab(h.title, "关注的人现在都没有在直播", cb -> NativeLists.followLive(activity, cb), false));
        GridPage page = new GridPage(host, h, list);
        page.onBack = host::openChannels;
        return page;
    }

    /** 短剧 channel card page: albums of the native theater grid; OK opens the album through its native card. */
    public static GridPage dramaChannel(TvUi.Host host, String title, final View grid) {
        Header h = new Header();
        h.title = title == null || title.isEmpty() ? "短剧" : title;
        h.circle = false; h.icon = "movie";
        ArrayList<Tab> list = new ArrayList<>();
        list.add(new Tab(h.title, "暂时没有短剧", cb -> NativeLists.dramas(grid, cb), false));
        GridPage page = new GridPage(host, h, list);
        page.onBack = host::openChannels;
        return page;
    }

    /** 音乐: music name, tabs 最热 (type 0) / 最新 (type 1); header from the native music detail. */
    public static GridPage music(TvUi.Host host, final String musicId, String name) {
        final Header h = new Header();
        h.title = name == null || name.trim().isEmpty() ? "音乐" : name.trim();
        h.circle = false; h.icon = "music_note";
        ArrayList<Tab> list = new ArrayList<>();
        list.add(new Tab("最热", "暂时没有视频", cb -> NativeLists.music(musicId, false, cb), false));
        list.add(new Tab("最新", "暂时没有视频", cb -> NativeLists.music(musicId, true, cb), false));
        final GridPage page = new GridPage(host, h, list);
        NativeLists.musicHeader(musicId, new NativeLists.HeaderCallback() {
            @Override public void onHeader(NativeLists.Header header) {
                if (!header.title.isEmpty()) h.title = header.title;
                h.stats = header.stats; h.imageUrl = header.imageUrl;
                page.bindHeader();
            }
            @Override public void onError(String message) { }
        });
        return page;
    }

    // =====================================================================================

    private GridPage(TvUi.Host host, Header header, List<Tab> tabs) {
        this.host = host;
        this.c = host.activity();
        this.header = header;
        this.tabs = tabs;
        gap = px(28);
        int content = px(1920 - 2 * TvStyle.SAFE_X);
        cardW = Math.max(1, (content - (COLUMNS - 1) * gap) / COLUMNS);
        imageH = Math.round(cardW * 4f / 3f);
        // The card text area is measured with the device's own fonts (Chinese glyphs come from a
        // fallback font whose lines are taller than the Latin metrics), so neither two title lines nor
        // name + room title are ever clipped by the next row.
        titleH = Math.max(textHeight(c, "国Ag\n国Ag", TvStyle.TEXT_BODY, 2, px(7)),
                textHeight(c, "国Ag", TvStyle.TEXT_BODY, 1, 0) + px(6) + textHeight(c, "国Ag", TvStyle.TEXT_BODY - 2, 1, 0)) + px(8);
        // Rows get more air than columns: the focused card grows 10% and must not touch the row below.
        rowGap = px(48);
        rowH = imageH + px(10) + titleH;
        listPadTop = px(26);
        avatarSize = px(96);

        root = new FrameLayout(c);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setTag("carplay-tv-overlay");
        root.setClickable(true);
        // Focused cover, blurred and dimmed, over the page wash (the backdrop owns both).
        backdrop = new CoverBackdrop(c);
        backdrop.setTint(host.tint());
        root.addView(backdrop, TvStyle.frame(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP));

        // ---- header
        LinearLayout head = TvStyle.line(c);
        View original = header.currentUser ? NativeAccount.createAvatarView(c) : null;
        avatar = original != null ? original : HistoryImages.create(c);
        avatarIcon = iconTile(header.icon);
        FrameLayout avatarBox = new FrameLayout(c);
        avatarBox.addView(avatar, new FrameLayout.LayoutParams(avatarSize, avatarSize));
        avatarBox.addView(avatarIcon, new FrameLayout.LayoutParams(avatarSize, avatarSize));
        clip(avatarBox, header.circle ? avatarSize / 2f : px(20));
        head.addView(avatarBox, new LinearLayout.LayoutParams(avatarSize, avatarSize));
        LinearLayout names = TvStyle.column(c);
        title = TvStyle.text(c, "", TvStyle.TEXT_HEAD, TvStyle.INK, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        subtitle = TvStyle.digits(TvStyle.text(c, "", TvStyle.TEXT_BODY, TvStyle.MUTED, false));
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = px(8);
        names.addView(subtitle, subLp);
        LinearLayout.LayoutParams namesLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        namesLp.leftMargin = px(24);
        head.addView(names, namesLp);
        FrameLayout.LayoutParams headLp = TvStyle.frame(ViewGroup.LayoutParams.MATCH_PARENT, avatarSize, Gravity.TOP | Gravity.LEFT);
        headLp.leftMargin = px(TvStyle.SAFE_X); headLp.rightMargin = px(TvStyle.SAFE_X); headLp.topMargin = px(TvStyle.SAFE_Y);
        root.addView(head, headLp);

        // ---- tabs
        tabRow = TvStyle.line(c);
        boolean showTabs = tabs.size() > 1;
        if (showTabs) {
            for (int i = 0; i < tabs.size(); i++) {
                TextView pill = TvStyle.keep(TvStyle.text(c, tabs.get(i).label, 26, TAB_IDLE, false));
                pill.setGravity(Gravity.CENTER);
                pill.setSingleLine(true);
                pill.setPadding(px(30), 0, px(30), 0);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(58));
                if (i > 0) lp.leftMargin = px(12);
                tabRow.addView(pill, lp);
                tabViews.add(pill);
            }
            FrameLayout.LayoutParams tabsLp = TvStyle.frame(ViewGroup.LayoutParams.WRAP_CONTENT, px(58), Gravity.TOP | Gravity.LEFT);
            tabsLp.leftMargin = px(TvStyle.SAFE_X); tabsLp.topMargin = px(188);
            root.addView(tabRow, tabsLp);
        }

        // ---- grid
        int gridTop = px(showTabs ? 284 : 188);
        list = new ListView(c);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(new ColorDrawable(0));
        list.setCacheColorHint(0);
        list.setFocusable(false);
        list.setFocusableInTouchMode(false);
        list.setItemsCanFocus(false);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        list.setScrollingCacheEnabled(false);
        list.setPadding(px(TvStyle.SAFE_X), listPadTop, px(TvStyle.SAFE_X), px(TvStyle.SAFE_Y));
        footer = TvStyle.muted(TvStyle.text(c, "", TvStyle.TEXT_BODY, TvStyle.MUTED, false));
        footer.setGravity(Gravity.CENTER);
        footer.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(64)));
        list.addFooterView(footer, null, false);
        list.setAdapter(adapter);
        FrameLayout.LayoutParams listLp = TvStyle.frame(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP);
        listLp.topMargin = gridTop - listPadTop;
        root.addView(list, listLp);

        // ---- loading / empty / error
        state = new TvState(c);
        FrameLayout.LayoutParams statusLp = TvStyle.frame(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        statusLp.topMargin = gridTop + px(150);
        root.addView(state, statusLp);

        bindHeader();
    }

    /** Package-private: the layer actually on the host stack (ProfilePage wraps this page). */
    void owner(TvUi.Layer layer) { owner = layer == null ? this : layer; }

    // =====================================================================================
    // TvUi.Layer
    // =====================================================================================

    @Override public View view() { return root; }
    @Override public boolean coversPlayback() { return true; }

    @Override public void onOpen() {
        released = false;
        backdrop.setTint(host.tint());
        if (!entered) { entered = true; TvStyle.enter(root, 0f); }
        watchWindowFocus();
        activate(tab);
        render();
        if (header.currentUser) { readCurrentUser(header); bindHeader(); }
    }

    @Override public void onClose() {
        root.removeCallbacks(nativePump);
        unwatchWindowFocus();
        backdrop.pause();
        released = true;
        awaitingReturn = false;
        for (Tab t : tabs) {
            if (t.source != null) { t.source.release(); t.source = null; }
            // Next onOpen fetches again; the old cards stay visible until fresh results arrive.
            t.loading = false; t.moreRequested = false;
        }
    }

    @Override public void tick() {
        if (released) return;
        Tab t = current();
        if (t.history && t.historyVersion != WatchHistory.version()) { loadHistory(t); render(); }
        long now = android.os.SystemClock.uptimeMillis();
        if (header.currentUser && now - lastHeaderRead > 2000) {
            lastHeaderRead = now;
            String before = header.title + "\n" + statsText(header.stats);
            readCurrentUser(header);
            if (!before.equals(header.title + "\n" + statsText(header.stats))) bindHeader();
        }
    }

    @Override public boolean key(KeyEvent event) {
        int code = event.getKeyCode();
        switch (code) {
            case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN: case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_MUTE: case KeyEvent.KEYCODE_POWER: case KeyEvent.KEYCODE_HOME:
                return false;
            default: break;
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        boolean first = event.getRepeatCount() == 0;
        switch (code) {
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                if (first) { host.close(owner); if (onBack != null) onBack.run(); }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP: up(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: down(); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: horizontal(-1, first); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: horizontal(1, first); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
                if (first) ok();
                return true;
            default:
                return true; // full page: nothing leaks to the feed underneath
        }
    }

    // =====================================================================================
    // Navigation
    // =====================================================================================

    private void up() {
        if (region == R_TABS) return;
        Tab t = current();
        if (t.items.isEmpty() || t.focus < COLUMNS) { if (hasTabs()) setRegion(R_TABS); return; }
        moveTo(t.focus - COLUMNS);
    }

    private void down() {
        Tab t = current();
        if (region == R_TABS) { setRegion(R_GRID); return; }
        int n = t.items.size();
        if (n == 0) return;
        int row = t.focus / COLUMNS, rows = rows(n);
        if (row >= rows - 1) { requestMore(t); return; }
        moveTo(Math.min(t.focus + COLUMNS, n - 1));
    }

    private void horizontal(int dx, boolean first) {
        if (region == R_TABS) {
            if (!first) return;
            int next = tab + dx;
            if (next < 0 || next >= tabs.size()) return;
            activate(next);
            render();
            return;
        }
        Tab t = current();
        int n = t.items.size();
        if (n == 0) return;
        int col = t.focus % COLUMNS, next = t.focus + dx;
        if (dx < 0 && col == 0) return;
        if (dx > 0 && (col == COLUMNS - 1 || next >= n)) { requestMore(t); return; }
        moveTo(next);
    }

    private void ok() {
        if (region == R_TABS) { setRegion(R_GRID); return; }
        Tab t = current();
        if (t.items.isEmpty()) {
            if (t.failed) retry(t);
            return;
        }
        Object item = t.items.get(Math.max(0, Math.min(t.focus, t.items.size() - 1)));
        if (item instanceof NativeLists.Card && (t.source == null || !t.source.loaded())) {
            // Cards kept from the previous visit belong to a released model: wait for this source's own list.
            if (t.source == null || (!t.source.isLoading() && !t.source.released())) retry(t);
            host.hint("正在刷新，请稍候");
            return;
        }
        Activity activity = host.activity();
        if (t.source != null && t.source.openBlocked()) { host.hint("正在加载，请稍候"); return; }
        boolean ok;
        if (item instanceof WatchHistory.Entry) ok = WatchHistory.replay(activity, (WatchHistory.Entry) item);
        else ok = t.source != null && item instanceof NativeLists.Card && t.source.open(activity, (NativeLists.Card) item);
        if (ok) awaitingReturn = true;
        else host.hint("暂时无法播放这个视频");
    }

    private void retry(Tab t) {
        t.failed = false;
        t.loading = true;
        if (t.source != null && !t.source.released() && t.source.refresh()) { render(); return; }
        if (t.source != null) t.source.release();
        if (t.nativeTab != null) { t.source = null; startNative(t); render(); return; }
        t.source = t.factory == null ? null : t.factory.create(callbackFor(t));
        render();
    }

    private void moveTo(int index) {
        Tab t = current();
        int old = t.focus;
        t.focus = index;
        applyCardFocus(old, false, true);
        applyCardFocus(index, true, true);
        ensureVisible(index / COLUMNS, true);
        if (index / COLUMNS >= rows(t.items.size()) - 1) requestMore(t);
    }

    private void setRegion(int next) {
        if (next == R_GRID && current().items.isEmpty() && !current().failed && hasTabs()) {
            // Nothing to focus yet; keep the tabs focused so the remote never lands on blank space.
            region = R_TABS; render(); return;
        }
        region = next;
        render();
        if (region == R_GRID) ensureVisible(current().focus / COLUMNS, true);
    }

    private void requestMore(Tab t) {
        if (t.history || t.source == null || !t.hasMore || t.source.isLoading()) return;
        if (t.source.more()) { t.moreRequested = true; t.loading = true; updateStatus(); }
    }

    // =====================================================================================
    // Data
    // =====================================================================================

    private Tab current() { return tabs.get(Math.max(0, Math.min(tab, tabs.size() - 1))); }
    private boolean hasTabs() { return tabs.size() > 1; }

    private void activate(int index) {
        tab = Math.max(0, Math.min(index, tabs.size() - 1));
        Tab t = current();
        if (t.history) { loadHistory(t); }
        else if (t.nativeTab != null) { if (t.source == null) startNative(t); }
        else if (t.source == null && t.factory != null) {
            t.loading = true;
            t.failed = false;
            t.source = t.factory.create(callbackFor(t));
        }
        adapter.notifyDataSetChanged();
        int row = t.focus / COLUMNS;
        if (row > 0) list.setSelectionFromTop(row, 0); else list.setSelection(0);
    }

    private final Runnable nativePump = this::pumpNative;

    /** Make {@code t}'s native category current, then wait (bounded) for its list to be readable. */
    private void startNative(Tab t) {
        for (Tab other : tabs) {
            if (other == t || other.nativeTab == null || other.source == null) continue;
            other.source.release(); other.source = null; other.loading = false; other.moreRequested = false;
        }
        t.loading = true; t.failed = false;
        t.nativeDeadline = android.os.SystemClock.uptimeMillis() + NATIVE_TAB_TIMEOUT_MS;
        boolean asked;
        try { asked = t.nativeTab.select(); } catch (Throwable unavailable) { asked = false; }
        if (!asked) { t.nativeDeadline = 0; } // the next pump reports the failure unless it is already current
        pumpNative();
    }

    private void pumpNative() {
        root.removeCallbacks(nativePump);
        Tab t = current();
        if (released || t.nativeTab == null || t.source != null) return;
        NativeLists.Source source;
        try { source = t.nativeTab.open(callbackFor(t)); } catch (Throwable unavailable) { source = null; }
        if (source != null) { t.source = source; return; }
        if (android.os.SystemClock.uptimeMillis() >= t.nativeDeadline) {
            t.loading = false; t.failed = true;
            if (t == current()) render();
            return;
        }
        root.postDelayed(nativePump, NATIVE_TAB_POLL_MS);
    }

    private void loadHistory(Tab t) {
        t.historyVersion = WatchHistory.version();
        t.items = new ArrayList<Object>(WatchHistory.entries());
        t.loaded = true; t.loading = false; t.failed = false; t.hasMore = false;
        if (t.focus >= t.items.size()) t.focus = Math.max(0, t.items.size() - 1);
        if (t == current()) adapter.notifyDataSetChanged();
    }

    private NativeLists.Callback callbackFor(final Tab t) {
        return new NativeLists.Callback() {
            @Override public void onLoaded(List<?> items, boolean hasMore) {
                if (released) return;
                t.items = new ArrayList<Object>(items);
                t.hasMore = hasMore;
                t.loading = false; t.failed = false; t.loaded = true; t.moreRequested = false;
                if (t.focus >= t.items.size()) t.focus = Math.max(0, t.items.size() - 1);
                if (t == current()) {
                    // An empty result leaves nothing to focus in the grid: the tab row keeps the focus.
                    if (region == R_GRID && t.items.isEmpty() && hasTabs()) region = R_TABS;
                    adapter.notifyDataSetChanged();
                    render();
                }
            }
            @Override public void onError(String message) {
                if (released) return;
                boolean asked = t.moreRequested;
                t.loading = false; t.moreRequested = false;
                if (t.items.isEmpty()) t.failed = true;
                else if (asked && t == current()) host.hint("没能加载更多，稍后再试");
                if (t == current()) render();
            }
        };
    }

    // =====================================================================================
    // Rendering
    // =====================================================================================

    private void render() {
        if (region == R_TABS && !hasTabs()) region = R_GRID;
        for (int i = 0; i < tabViews.size(); i++) {
            TextView pill = tabViews.get(i);
            boolean focused = region == R_TABS && i == tab, selected = i == tab;
            pill.setBackground(TvStyle.pill(c, focused ? TvStyle.FOCUS_FILL : selected ? 0x29ffffff : 0x00000000));
            pill.setTextColor(focused ? TvStyle.FOCUS_INK : selected ? TvStyle.INK : TAB_IDLE);
            pill.getPaint().setFakeBoldText(selected);
            pill.invalidate();
        }
        updateStatus();
        refreshVisibleFocus();
    }

    private void updateStatus() {
        Tab t = current();
        if (t.items.isEmpty()) backdrop.clear();
        if (!t.items.isEmpty()) state.hide();
        else if (t.failed) state.set("cloud_off", "加载失败", "检查网络后重试", "重试", region == R_GRID);
        else if (t.loading || !t.loaded) state.set("hourglass_empty", "正在加载…", null, null, false);
        else state.set(emptyIcon(t), t.empty, null, null, false);
        footer.setText(!t.items.isEmpty() && t.loading && t.moreRequested ? "正在加载更多…" : "");
    }

    private static String emptyIcon(Tab t) {
        if (t.history) return "history";
        String label = String.valueOf(t.label);
        if (label.contains("点赞")) return "favorite_border";
        if (label.contains("收藏")) return "star_border";
        return "video_library";
    }

    void bindHeader() {
        title.setText(header.title);
        CharSequence sub = stats(header.stats);
        subtitle.setText(sub);
        subtitle.setVisibility(sub.length() == 0 ? View.GONE : View.VISIBLE);
        boolean image = false;
        if (header.currentUser) {
            image = NativeAccount.bindAvatar(host.activity(), avatar, avatarSize);
            if (!image && !header.imageUrl.isEmpty()) { HistoryImages.bind(avatar, header.imageUrl, avatarSize, avatarSize); image = true; }
        } else if (!header.imageUrl.isEmpty()) {
            HistoryImages.bind(avatar, header.imageUrl, avatarSize, avatarSize);
            image = true;
        }
        avatarIcon.setVisibility(image ? View.GONE : View.VISIBLE);
        avatar.setVisibility(image ? View.VISIBLE : View.INVISIBLE);
    }

    private static void readCurrentUser(Header h) {
        NativeLists.Header data = NativeLists.userHeader(NativeLists.currentUser(), true);
        h.title = data.title.isEmpty() ? "我的" : data.title;
        h.stats = data.stats;
        h.imageUrl = data.imageUrl;
    }

    private CharSequence stats(List<NativeLists.Stat> stats) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        for (NativeLists.Stat s : stats) {
            if (b.length() > 0) b.append("　");
            if (!s.value.isEmpty()) {
                int start = b.length();
                b.append(s.value);
                b.setSpan(new StyleSpan(Typeface.BOLD), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                b.setSpan(new ForegroundColorSpan(TvStyle.INK), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                b.append(" ");
            }
            b.append(s.label);
        }
        return b;
    }

    private static String statsText(List<NativeLists.Stat> stats) {
        StringBuilder b = new StringBuilder();
        for (NativeLists.Stat s : stats) b.append(s.value).append(s.label).append('|');
        return b.toString();
    }

    private void refreshVisibleFocus() {
        int first = list.getFirstVisiblePosition();
        for (int i = 0; i < list.getChildCount(); i++) {
            Object tag = list.getChildAt(i).getTag();
            if (tag instanceof RowHolder) bindRowFocus((RowHolder) tag, first + i, false);
        }
    }

    private void applyCardFocus(int index, boolean focused, boolean animate) {
        int row = index / COLUMNS;
        View rowView = list.getChildAt(row - list.getFirstVisiblePosition());
        if (rowView == null || !(rowView.getTag() instanceof RowHolder)) return;
        RowHolder holder = (RowHolder) rowView.getTag();
        if (holder.row != row) return;
        styleCard(holder.cards[index % COLUMNS], focused, animate);
        rowView.setTranslationZ(focused ? px(24) : 0);
    }

    private void bindRowFocus(RowHolder holder, int row, boolean animate) {
        Tab t = current();
        boolean rowFocused = false;
        for (int col = 0; col < COLUMNS; col++) {
            int index = row * COLUMNS + col;
            boolean focused = region == R_GRID && index == t.focus && index < t.items.size();
            rowFocused |= focused;
            styleCard(holder.cards[col], focused, animate);
        }
        holder.view.setTranslationZ(rowFocused ? px(24) : 0);
    }

    private void styleCard(CardHolder h, boolean focused, boolean animate) {
        if (focused) backdrop.follow(h.cover, h.coverUrl); // also after a tab switch rebinds a focused card
        if (h.focused == focused) return;
        h.focused = focused;
        h.title.setTextColor(focused ? TvStyle.INK : TITLE_IDLE);
        h.title.getPaint().setFakeBoldText(focused);
        h.title.invalidate();
        // Focus always floats the card (lift, shadow, sheen); recycled rows drop it without animating.
        if (focused || animate) { TvStyle.card(h.card, h.image, focused); return; }
        h.card.animate().cancel();
        Spring.set(h.card, Spring.SCALE, 1f); Spring.set(h.card, Spring.TY, 0f); Spring.set(h.card, Spring.TZ, 0f);
        h.card.setElevation(0f);
        h.image.setForeground(null);
    }

    private void ensureVisible(final int row, final boolean smooth) {
        if (list.getHeight() == 0) { list.post(() -> ensureVisible(row, false)); return; }
        int first = list.getFirstVisiblePosition();
        View child = list.getChildAt(row - first);
        int top = list.getPaddingTop(), bottom = list.getHeight() - list.getPaddingBottom();
        boolean visible = child != null && child.getTop() >= top - 2 && child.getTop() + rowH <= bottom + 2;
        if (visible) return;
        // Offsets are relative to the list padding: the focused row is aligned under the tabs.
        if (smooth && TvStyle.animationsEnabled()) list.smoothScrollToPositionFromTop(row, 0, (int) TvStyle.IN_MS);
        else list.setSelectionFromTop(row, 0);
    }

    private void watchWindowFocus() {
        unwatchWindowFocus();
        windowFocus = hasFocus -> {
            if (!hasFocus || released || !awaitingReturn) return;
            awaitingReturn = false;
            // Back from DetailActivity: the native list may have grown there; keep the original card.
            backdrop.setTint(host.tint());
            Tab t = current();
            if (t.history) loadHistory(t);
            adapter.notifyDataSetChanged();
            region = t.items.isEmpty() && hasTabs() ? R_TABS : R_GRID;
            render();
            ensureVisible(t.focus / COLUMNS, false);
        };
        try { observed = root.getViewTreeObserver(); observed.addOnWindowFocusChangeListener(windowFocus); }
        catch (RuntimeException unavailable) { observed = null; }
    }

    private void unwatchWindowFocus() {
        if (windowFocus == null) return;
        try {
            if (observed != null && observed.isAlive()) observed.removeOnWindowFocusChangeListener(windowFocus);
            ViewTreeObserver now = root.getViewTreeObserver();
            if (now != observed && now.isAlive()) now.removeOnWindowFocusChangeListener(windowFocus);
        } catch (RuntimeException ignored) { }
        windowFocus = null; observed = null;
    }

    // =====================================================================================
    // Grid adapter (rows of 6 recycled cards)
    // =====================================================================================

    private static final class CardHolder {
        LinearLayout card;
        FrameLayout image;
        View cover;
        String coverUrl = "";
        TextView badge, title, sub;
        boolean focused;
    }

    private static final class RowHolder {
        LinearLayout view;
        final CardHolder[] cards = new CardHolder[COLUMNS];
        int row = -1;
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return rows(current().items.size()); }
        @Override public Object getItem(int position) { return position; }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return false; }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            RowHolder holder = convert != null && convert.getTag() instanceof RowHolder ? (RowHolder) convert.getTag() : makeRow();
            holder.row = position;
            Tab t = current();
            for (int col = 0; col < COLUMNS; col++) {
                int index = position * COLUMNS + col;
                bindCard(holder.cards[col], index < t.items.size() ? t.items.get(index) : null);
            }
            bindRowFocus(holder, position, false);
            return holder.view;
        }
    }

    private RowHolder makeRow() {
        RowHolder holder = new RowHolder();
        LinearLayout row = TvStyle.line(c);
        row.setGravity(Gravity.TOP);
        row.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH + rowGap));
        for (int col = 0; col < COLUMNS; col++) {
            CardHolder h = new CardHolder();
            h.card = TvStyle.column(c);
            h.card.setPivotX(cardW / 2f);
            h.card.setPivotY(imageH * .45f);
            h.image = new FrameLayout(c);
            h.image.setBackground(TvStyle.round(c, PLACEHOLDER, TvStyle.CARD_RADIUS));
            clip(h.image, px(TvStyle.CARD_RADIUS));
            h.cover = HistoryImages.create(c);
            h.image.addView(h.cover, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            View shade = new View(c);
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0x99000000, 0x00000000}));
            h.image.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(84), Gravity.BOTTOM));
            h.badge = TvStyle.digits(TvStyle.keep(TvStyle.text(c, "", 20, TvStyle.INK, true)));
            h.badge.setSingleLine(true);
            h.badge.setShadowLayer(px(4), 0, px(1), 0x99000000);
            FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT);
            badgeLp.leftMargin = px(12); badgeLp.bottomMargin = px(10);
            h.image.addView(h.badge, badgeLp);
            h.card.addView(h.image, new LinearLayout.LayoutParams(cardW, imageH));
            LinearLayout words = TvStyle.column(c);
            h.title = TvStyle.keep(TvStyle.text(c, "", TvStyle.TEXT_BODY, TITLE_IDLE, false));
            h.title.setMaxLines(2);
            h.title.setEllipsize(TextUtils.TruncateAt.END);
            h.title.setLineSpacing(px(7), 1f);
            words.addView(h.title, new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT));
            // Live rooms: the anchor's name on the first line, the room's own title on its own line below.
            h.sub = TvStyle.keep(TvStyle.text(c, "", TvStyle.TEXT_BODY - 2, TvStyle.MUTED, false));
            h.sub.setSingleLine(true);
            h.sub.setEllipsize(TextUtils.TruncateAt.END);
            h.sub.setVisibility(View.GONE);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = px(6);
            words.addView(h.sub, subLp);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(cardW, titleH);
            titleLp.topMargin = px(10);
            h.card.addView(words, titleLp);
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(cardW, rowH);
            if (col > 0) cardLp.leftMargin = gap;
            row.addView(h.card, cardLp);
            holder.cards[col] = h;
        }
        holder.view = row;
        row.setTag(holder);
        return holder;
    }

    private void bindCard(CardHolder h, Object item) {
        if (item == null) { h.card.setVisibility(View.INVISIBLE); return; }
        h.card.setVisibility(View.VISIBLE);
        String cover, text, badge, sub = "";
        if (item instanceof NativeLists.Card) {
            NativeLists.Card card = (NativeLists.Card) item;
            cover = card.cover;
            text = !card.title.isEmpty() ? card.title : card.author.isEmpty() ? "" : "@" + card.author;
            if (card.roomId > 0 && !card.author.isEmpty()) {
                text = card.author;
                sub = card.title.equals(card.author) ? "" : card.title;
            }
            badge = !card.badge.isEmpty() ? card.badge : card.likes >= 0 ? "♥ " + TvStyle.count(card.likes) : "";
        } else if (item instanceof WatchHistory.Entry) {
            WatchHistory.Entry e = (WatchHistory.Entry) item;
            cover = e.cover;
            text = !e.title.isEmpty() ? e.title : e.author.isEmpty() ? "" : "@" + e.author;
            badge = new SimpleDateFormat("MM-dd HH:mm", Locale.ROOT).format(new Date(e.watchedAt));
        } else { h.card.setVisibility(View.INVISIBLE); return; }
        h.title.setText(text);
        boolean twoParts = !sub.isEmpty();
        h.title.setMaxLines(twoParts ? 1 : 2);
        h.sub.setText(sub);
        h.sub.setVisibility(twoParts ? View.VISIBLE : View.GONE);
        h.badge.setText(badge);
        h.badge.setVisibility(badge.isEmpty() ? View.GONE : View.VISIBLE);
        h.coverUrl = cover == null ? "" : cover;
        HistoryImages.bind(h.cover, cover, cardW, imageH);
    }

    // =====================================================================================

    private TextView iconTile(String name) {
        TextView v = TvStyle.icon(c, name, 48, TvStyle.INK);
        v.setBackground(TvStyle.round(c, 0x1fffffff, 20));
        return v;
    }

    private static void clip(View v, final float radius) {
        SmoothRect.clip(v, radius);
    }

    private static int rows(int n) { return (n + COLUMNS - 1) / COLUMNS; }

    /** Height of {@code lines} lines of {@code sample} as a TextView of this size really lays them out. */
    private static int textHeight(Context c, String sample, int size, int lines, int spacing) {
        TextView probe = TvStyle.text(c, sample, size, TvStyle.INK, false);
        probe.setMaxLines(lines);
        if (spacing > 0) probe.setLineSpacing(spacing, 1f);
        probe.measure(View.MeasureSpec.makeMeasureSpec(TvStyle.px(c, 1000), View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return probe.getMeasuredHeight();
    }
    private int px(float v) { return TvStyle.px(c, v); }
}
