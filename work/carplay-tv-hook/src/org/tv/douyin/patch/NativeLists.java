package org.tv.douyin.patch;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * v5 grid data: paged lists read from the ORIGINAL list models, never from a re-implemented
 * client. Every request goes through the native model (its own endpoints, signing, cookies and
 * account scope); this class only adds a listener and reads the model's results.
 *
 * <h3>Native facts relied on (verified in smali of work/carplay-tv-patch)</h3>
 * <ul>
 * <li>BaseModel {@code f.b.a.a.a.t.d}: public field {@code m:List} of {@code f.b.a.a.a.t.f}
 * (public interface INotifyListener {@code a()V} success, {@code b(Exception)V} failure), public
 * {@code f:Z} request-in-flight flag, WeakHandler on the main looper; {@code handleMsg} calls every
 * listener on the main thread. BasePresenter.c(model) appends to {@code m} (creates a LinkedList
 * when null) and removes itself by identity, so a Proxy listener coexists with native presenters.</li>
 * <li>BaseListModel {@code f.b.a.a.a.t.s.a}: public varargs {@code g(Object[])Z}, params[0] Integer
 * request type (1 refresh, 4 load more; an empty list forces 1), public {@code i()List}, {@code k()Z}.</li>
 * <li>ProfileAwemeModel {@code f.b.a.a.a.t0.h.h()} (AwemeModel t0.h.b): {@code c()} requires length
 * &gt;= 5; refresh {@code x}: [1]=Boolean, [2]=String uid, [3]=Integer type (0 → aweme/post/, else
 * aweme/favorite/), [4]=Integer source tag (native: 1000 self, 2000 other); count 20. Load more
 * {@code r} uses [2],[3],[4] and the cursor of the loaded FeedItemList, count 10.</li>
 * <li>CollectionAwemeListModel {@code f.b.a.a.a.q.h.b()}: any params; listcollection/ (teen: minor
 * collect_list/). Shown only when {@code f.b.a.a.a.q.d.a()} (AwemeSettings.isCollectOpen) is true.</li>
 * <li>FollowingFetchModel {@code f.b.a.a.a.a0.a.d(String uid)}: x/r ignore params (count 20,
 * max_time cursor); {@code i()} is List&lt;User&gt;.</li>
 * <li>IListModel {@code f.b.a.a.a.a.m.e.c}: ChallengeAwemeListModel {@code a.j.d.a()} (types 2 最热 /
 * 3 最新) and MusicAwemeListModel {@code a.t.b.b()} (types 0 最热 / 1 最新); refresh {@code a(param)} and
 * load more {@code c(param)} return a bolts Task {@code ra.f} whose model update runs on
 * {@code ra.f.k} (UI executor); {@code d()} List, {@code b()} cursor, {@code g()} hasMore. Param is
 * {@code f.b.a.a.a.a.m.d.b(String id,int type,boolean hashtag)} (hashtag=false → ch_id). Completion
 * is observed with {@code ra.f.f(ra.d,Executor,ra.c)} and a Proxy of public interface {@code ra.d};
 * {@code ra.f.n()} = faulted, {@code l()} = cancelled.</li>
 * <li>Fullscreen handoff, copied from AwemeListFragment.Q4/Ac and DetailAwemeListFragment.Q4:
 * {@code f.b.a.a.a.d.c.g().c = model} (profile kinds) or MemoryStorage
 * {@code (f.b.a.a.a.a.l.a$b.a).a = CommonAwemeList f.b.a.a.a.a.m.d.a{a,b,c}} (topic/music), then the
 * route is built with the NATIVE builder {@code f.b.a.a.a.v0.f} (its {@code a(String,int)} registers
 * the key as an int extra; a hand-written query string would deliver video_type as a String and
 * DetailFragment would read 0) and opened with {@code f.b.a.a.a.v0.e.b().c(Activity,String)}.
 * DetailFragment reuses the model only for: from_profile_self/other with a t0.h.b model;
 * from_profile_self + video_type 4 with a q.h.b model; from_challenge / from_music with the
 * MemoryStorage list. It clears both handoff slots after its first layout.</li>
 * <li>Headers: ChallengeDetailPresenter callable {@code f.b.a.a.a.a.j.d.b(String id,String name,int
 * clickReason)} (Future.get of RetrofitChallengeApi.getChallengeDetail; by hashtag when id equals
 * name) → {@code a.j.c.a.a:Challenge}; MusicDetailPresenter callable {@code f.b.a.a.a.a.t.b.c(String
 * musicId,int clickReason)} → {@code m0.a.c.a:Music}. Both are blocking and run on our own thread.</li>
 * </ul>
 *
 * <h3>Threading</h3> Every public method must be called on the main thread (they return false /
 * deliver an error otherwise). Callbacks always arrive on the main thread, posted (never inside the
 * native listener iteration), and never after {@link Source#release()}.
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>java.lang.reflect.Proxy for the obfuscated interfaces on the television runtime has not been
 * observed running; the interfaces are public and the helper DEX shares the app class loader.</li>
 * <li>Whether DetailActivity pages through the handed-over list and loads more under the TV hooks
 * needs a full-application online run (from_profile_self 0/1/4, from_profile_other, from_challenge,
 * from_music). Load more inside DetailActivity for from_challenge / from_music uses native models
 * p.d.a / m0.b.a built from the CommonAwemeList cursor; not traced further.</li>
 * <li>Teen mode: the own likes list uses TeenLikeAwemeListPresenter (c1.d.d.a) natively; it is not
 * supported here, callers hide 作品/点赞 when {@link #teenMode()} is true.</li>
 * <li>Other users' works use user_id only (as the native car page does); accounts whose works
 * require sec_user_id would return an empty or failed list, shown as such.</li>
 * </ul>
 */
public final class NativeLists {
    private NativeLists() {}

    // ---- native names (all verified, see class doc)
    private static final String NOTIFY = "f.b.a.a.a.t.f";
    private static final String PROFILE_MODEL = "f.b.a.a.a.t0.h.h", COLLECT_MODEL = "f.b.a.a.a.q.h.b", COLLECT_GATE = "f.b.a.a.a.q.d";
    private static final String FOLLOWING_MODEL = "f.b.a.a.a.a0.a.d";
    private static final String CHALLENGE_MODEL = "f.b.a.a.a.a.j.d.a", MUSIC_MODEL = "f.b.a.a.a.a.t.b.b", LIST_PARAM = "f.b.a.a.a.a.m.d.b";
    private static final String TASK = "ra.f", CONTINUATION = "ra.d";
    private static final String MEMORY = "f.b.a.a.a.a.l.a$b", COMMON_LIST = "f.b.a.a.a.a.m.d.a";
    private static final String AWEME_MANAGER = "f.b.a.a.a.d.c", ROUTER = "f.b.a.a.a.v0.e", ROUTE_BUILDER = "f.b.a.a.a.v0.f";
    private static final String USER_MANAGER = "com.ss.android.ugc.aweme.profile.api.UserManager", TEEN = "f.b.a.a.a.c1.b.c";
    private static final String CHALLENGE_DETAIL = "f.b.a.a.a.a.j.d.b", MUSIC_DETAIL = "f.b.a.a.a.a.t.b.c";

    public static final int TYPE_WORKS = 0, TYPE_LIKES = 1, TYPE_FAVORITES = 4;
    public static final int TOPIC_HOT = 2, TOPIC_NEW = 3, MUSIC_HOT = 0, MUSIC_NEW = 1;
    private static final int REFRESH = 1, LOAD_MORE = 4;
    /** Chinese, user-facing. */
    public static final String LOAD_FAILED = "加载失败", NOT_LOGGED_IN = "请先登录", UNAVAILABLE = "暂不可用";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String ALBUM = "f.b.a.a.a.g.d.h.c", ALBUM_ADAPTER = "f.b.a.a.a.g.a.q.k.b";
    private static long lastOpen;

    /** Result delivery; main thread. {@code items} is a fresh list the receiver may keep. */
    public interface Callback {
        /** Aweme sources deliver {@link Card}s; {@link #following} delivers {@link Person}s. Whole list so far. */
        void onLoaded(List<?> items, boolean hasMore);
        /** Chinese message; the list keeps whatever it already had (see {@link Source#items()}). */
        void onError(String message);
    }

    public interface HeaderCallback {
        void onHeader(Header header);
        void onError(String message);
    }

    /** One number+label of a header subtitle ("128" + "关注"); value may be empty for text-only parts. */
    public static final class Stat {
        public final String value, label;
        public Stat(String value, String label) { this.value = value == null ? "" : value; this.label = label == null ? "" : label; }
    }

    /** Header data read from native objects only. imageUrl may be empty. */
    public static final class Header {
        public final String title, imageUrl;
        public final List<Stat> stats;
        public Header(String title, String imageUrl, List<Stat> stats) {
            this.title = title == null ? "" : title; this.imageUrl = imageUrl == null ? "" : imageUrl;
            this.stats = stats == null ? Collections.<Stat>emptyList() : Collections.unmodifiableList(new ArrayList<>(stats));
        }
    }

    /** One video card. {@code aweme} is the native Aweme (pass the Card back to {@link Source#open}). */
    public static final class Card {
        public final Object aweme;
        public final String aid, title, author, cover;
        /** Native digg count, or -1 when unknown. */
        public final long likes;
        final int enterprise;
        /** Live room card (直播 channel grid): native room id and "N 人在看"; 0 / "" for videos. */
        public final long roomId;
        public final String badge;
        Card(Object aweme, String aid, String title, String author, String cover, long likes, int enterprise) {
            this(aweme, aid, title, author, cover, likes, enterprise, 0, "");
        }
        Card(Object aweme, String aid, String title, String author, String cover, long likes, int enterprise, long roomId, String badge) {
            this.aweme = aweme; this.aid = aid; this.title = title; this.author = author; this.cover = cover; this.likes = likes; this.enterprise = enterprise;
            this.roomId = roomId; this.badge = badge == null ? "" : badge;
        }
    }

    /** One followed user (FollowingFetchModel). {@code user} is the native User. */
    public static final class Person {
        public final Object user;
        public final String uid, secUid, nickname, avatar;
        public final int awemeCount;
        /** Native User.isLive() (roomId != 0). Live entry itself belongs to FollowActions/LiveRoom. */
        public final boolean live;
        public final long roomId;
        Person(Object user, String uid, String secUid, String nickname, String avatar, int awemeCount, boolean live, long roomId) {
            this.user = user; this.uid = uid; this.secUid = secUid; this.nickname = nickname; this.avatar = avatar; this.awemeCount = awemeCount; this.live = live; this.roomId = roomId;
        }
    }

    // =====================================================================================
    // Factories. Main thread. Each returns a Source that has already issued its first refresh
    // (or will post onError when the native model is unavailable). Never null.
    // =====================================================================================

    /** Works (作品, type 0) of {@code uid}; self selects video_from=from_profile_self. */
    public static Source works(String uid, boolean self, Callback callback) { return profile(uid, TYPE_WORKS, self, callback); }

    /** Liked list (点赞, type 1) of {@code uid}. */
    public static Source likes(String uid, boolean self, Callback callback) { return profile(uid, TYPE_LIKES, self, callback); }

    /** Own favorites (收藏, type 4, CollectionAwemeListModel). Errors when collection is off. */
    public static Source favorites(Callback callback) {
        if (!collectEnabled()) return Source.failed(callback, UNAVAILABLE);
        Object model = newInstance(COLLECT_MODEL);
        String uid = currentUid();
        if (model == null || uid.isEmpty()) return Source.failed(callback, uid.isEmpty() ? NOT_LOGGED_IN : UNAVAILABLE);
        Source s = new Source(Source.BASE, model, null, uid, TYPE_FAVORITES, true, false, "", "", callback);
        s.refresh();
        return s;
    }

    /** Another author's works; falls back to the self route when uid is the current account. */
    public static Source authorWorks(String uid, Callback callback) {
        String me = currentUid();
        return works(uid, !me.isEmpty() && me.equals(uid), callback);
    }

    /**
     * Topic (话题) list. {@code cid} = Challenge.getCid(); when it is empty and {@code hashtag} is not,
     * the native hashtag_name query is used instead. {@code latest}: 最新 (type 3) else 最热 (type 2).
     */
    public static Source topic(String cid, String hashtag, boolean latest, Callback callback) {
        boolean byName = (cid == null || cid.isEmpty()) && hashtag != null && !hashtag.isEmpty();
        String id = byName ? hashtag : cid;
        return ilist(CHALLENGE_MODEL, id, latest ? TOPIC_NEW : TOPIC_HOT, byName, "from_challenge", "challenge_id", "challenge", callback);
    }

    /** Music (音乐) list. {@code musicId} = Music.getMid(). {@code latest}: 最新 (type 1) else 最热 (type 0). */
    public static Source music(String musicId, boolean latest, Callback callback) {
        return ilist(MUSIC_MODEL, musicId, latest ? MUSIC_NEW : MUSIC_HOT, false, "from_music", "music_id", "single_song", callback);
    }

    /** People the current account follows (FollowingFetchModel(curUid)); items are {@link Person}. */
    public static Source following(Callback callback) {
        if (!main()) return Source.failed(callback, UNAVAILABLE);
        String uid = currentUid();
        if (!loggedIn() || uid.isEmpty()) return Source.failed(callback, NOT_LOGGED_IN);
        Object model = null;
        try { model = Class.forName(FOLLOWING_MODEL).getConstructor(String.class).newInstance(uid); } catch (Throwable missing) { /* below */ }
        if (model == null) return Source.failed(callback, UNAVAILABLE);
        Source s = new Source(Source.BASE, model, null, uid, -1, true, true, "", "", callback);
        s.refresh();
        return s;
    }

    /**
     * 发现 channel: the native DiscoveryFragment's own list model (BasePresenter.f, a BaseListModel),
     * shown as our grid. Cards open through the fragment's click handler (Q4) so the detail page
     * pages through this same list; more pages come from scrolling the native grid.
     */
    public static Source discover(Object fragment, Callback callback) {
        Object presenter = fieldOrNull(fragment, "M"), model = presenter == null ? null : fieldOrNull(presenter, "f");
        if (model == null || pageGrid(fragment) == null) return Source.failed(callback, UNAVAILABLE);
        final Source s = new Source(Source.BASE, model, null, "", -1, false, false, "", "", callback);
        s.nativePage = fragment;
        s.startedAt = SystemClock.uptimeMillis();
        MAIN.post(new Runnable() { @Override public void run() {
            if (s.released) return;
            if (!s.items().isEmpty()) s.success();
            else MAIN.postDelayed(new Runnable() { @Override public void run() { if (!s.released && !s.loaded) { if (s.items().isEmpty()) s.error(LOAD_FAILED); else s.success(); } } }, 10000);
        } });
        return s;
    }

    /** 直播 channel: the native room grid (RecyclerView over a paged list) of the current category. */
    public static Source liveRooms(View grid, String category, Callback callback) {
        if (grid == null) return Source.failed(callback, UNAVAILABLE);
        Source s = new Source(Source.GRID, null, null, "", -1, false, false, "", "", callback);
        s.grid = grid;
        s.category = category == null ? "" : category;
        s.startedAt = SystemClock.uptimeMillis();
        s.loading = true;
        MAIN.post(s.pollTask);
        return s;
    }

    /** 短剧 channel: the native album grid (AlbumListAdapter, items in BaseAdapter.L) of the theater tab. */
    public static Source dramas(View grid, Callback callback) {
        if (grid == null) return Source.failed(callback, UNAVAILABLE);
        Source s = new Source(Source.GRID, null, null, "", -1, false, false, "", "", callback);
        s.grid = grid;
        s.albums = true;
        s.startedAt = SystemClock.uptimeMillis();
        s.loading = true;
        MAIN.post(s.pollTask);
        return s;
    }

    /** 我关注的直播: the followed people live now, as the native follow tab's skylight lists them. */
    public static Source followLive(Activity activity, Callback callback) {
        if (activity == null) return Source.failed(callback, UNAVAILABLE);
        Source s = new Source(Source.GRID, null, null, "", -1, false, false, "", "", callback);
        s.followHost = activity;
        s.startedAt = SystemClock.uptimeMillis();
        s.loading = true;
        MAIN.post(s.pollTask);
        return s;
    }

    /** Card for one followed live: room cover (else the owner's avatar), owner nickname, viewers. */
    static Card followCard(FollowActions.Item item) {
        if (item == null || item.room == null) return null;
        Object room = item.room;
        String cover = text(optional(room, "getCoverUrl"));
        if (cover.isEmpty()) { Object owner = optional(room, "getOwner"); Object avatar = owner == null ? null : optional(owner, "getAvatarThumb"); cover = imageUrl(avatar); }
        String title = text(optional(room, "getTitle")).replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        long viewers = number(optional(room, "getUserCount"));
        String badge = viewers > 0 ? TvStyle.count(viewers) + " 人在看" : "直播中";
        return new Card(room, "", title.isEmpty() ? item.title : item.title + " · " + title, item.title, cover, -1, 0, item.roomId, badge);
    }

    /** First url of a live ImageModel (getUrls / mUrls), "" when none. */
    private static String imageUrl(Object image) {
        if (image == null) return "";
        Object urls = optional(image, "getUrls");
        if (!(urls instanceof List)) urls = fieldOrNull(image, "mUrls");
        if (urls instanceof List) for (Object u : (List<?>) urls) if (u instanceof String && !((String) u).isEmpty()) return (String) u;
        return "";
    }

    /** True when {@code grid}'s adapter lists 短剧 albums (AlbumInfoStruct with a title). */
    static boolean isAlbumGrid(View grid) {
        try {
            Object adapter = grid == null ? null : grid.getClass().getMethod("getAdapter").invoke(grid);
            Object list = adapter == null ? null : fieldOrNull(adapter, "L");
            if (!(list instanceof List)) return false;
            for (Object it : (List<?>) list) if (it != null) return ALBUM.equals(it.getClass().getName());
            return ALBUM_ADAPTER.equals(adapter.getClass().getName());
        } catch (Throwable unavailable) { return false; }
    }

    /** Native album grid items (BaseAdapter.L), copy, ≤ 200. */
    static List<Object> albumItems(View grid) {
        ArrayList<Object> out = new ArrayList<>();
        try {
            Object adapter = grid == null ? null : grid.getClass().getMethod("getAdapter").invoke(grid);
            Object list = adapter == null ? null : fieldOrNull(adapter, "L");
            if (!(list instanceof List)) return out;
            List<?> items = (List<?>) list;
            for (int i = 0, n = Math.min(items.size(), 200); i < n; i++) { Object it = items.get(i); if (it != null && ALBUM.equals(it.getClass().getName())) out.add(it); }
        } catch (Throwable unavailable) { out.clear(); }
        return out;
    }

    /** Card for one 短剧 album: portrait cover, title, "8.6分" or "共 N 集". */
    static Card albumCard(Object album) {
        if (album == null) return null;
        String title = text(optional(album, "getTitle")).replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        if (title.isEmpty()) return null;
        String cover = firstUrl(optional(album, "getCover"));
        if (cover.isEmpty()) cover = firstUrl(optional(album, "getLandScopeCoverOrDefault"));
        String badge = "";
        String score = text(optional(album, "getScore"));
        try { if (!score.isEmpty() && Float.parseFloat(score) > 0) badge = score + " 分"; } catch (NumberFormatException ignored) { }
        long episodes = number(optional(album, "getSeqsCount"));
        if (badge.isEmpty() && episodes > 0) badge = "共 " + episodes + " 集";
        return new Card(album, "", title, "", cover, -1, 0, 0, badge);
    }

    /** The grid RecyclerView of a native DiscoveryFragment (field I). */
    static View pageGrid(Object fragment) { Object v = fieldOrNull(fragment, "I"); return v instanceof View ? (View) v : null; }

    /** Native live grid items (adapter.a = AsyncPagedListDiffer, f/g = current list); copy, ≤ 200. */
    static List<Object> liveItems(View grid) {
        ArrayList<Object> out = new ArrayList<>();
        try {
            Object adapter = grid == null ? null : grid.getClass().getMethod("getAdapter").invoke(grid);
            Object differ = adapter == null ? null : fieldOrNull(adapter, "a");
            Object list = differ == null ? null : fieldOrNull(differ, "f");
            if (!(list instanceof List)) list = differ == null ? null : fieldOrNull(differ, "g");
            if (!(list instanceof List)) return out;
            List<?> items = (List<?>) list;
            // Positions must match the adapter's: placeholders stay in place (roomCard skips them).
            for (int i = 0, n = Math.min(items.size(), 200); i < n; i++) out.add(items.get(i));
        } catch (Throwable unavailable) { out.clear(); }
        return out;
    }

    static long roomId(Object item) {
        Object room = item == null ? null : optional(item, "getRoom");
        return room == null ? 0 : number(optional(room, "getId"));
    }

    /** Card for one native live grid item: cover, title (or owner), "N 人在看". Null without a room. */
    static Card roomCard(Object item) {
        Object room = item == null ? null : optional(item, "getRoom");
        if (room == null) return null;
        long id = number(optional(room, "getId"));
        if (id <= 0) return null;
        Object owner = optional(room, "getOwner");
        String name = owner == null ? "" : text(optional(owner, "getNickName"));
        String title = text(optional(room, "getTitle")).replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        String cover = text(optional(room, "getCoverUrl"));
        long viewers = number(optional(room, "getUserCount"));
        String badge = viewers > 0 ? TvStyle.count(viewers) + " 人在看" : "直播中";
        return new Card(item, "", title.isEmpty() ? name : title, name, cover, -1, 0, id, badge);
    }

    private static Object fieldOrNull(Object target, String name) {
        if (target == null) return null;
        for (Class<?> t = target.getClass(); t != null; t = t.getSuperclass()) {
            try { return t.getField(name).get(target); } catch (NoSuchFieldException absent) { /* parent */ } catch (Throwable other) { return null; }
        }
        return null;
    }

    private static Source profile(String uid, int type, boolean self, Callback callback) {
        if (!main()) return Source.failed(callback, UNAVAILABLE);
        if (uid == null || uid.isEmpty()) return Source.failed(callback, self ? NOT_LOGGED_IN : UNAVAILABLE);
        Object model = newInstance(PROFILE_MODEL);
        if (model == null) return Source.failed(callback, UNAVAILABLE);
        Source s = new Source(Source.BASE, model, null, uid, type, self, false, "", "", callback);
        s.refresh();
        return s;
    }

    private static Source ilist(String modelName, String id, int type, boolean byName, String from, String key, String page, Callback callback) {
        if (!main()) return Source.failed(callback, UNAVAILABLE);
        if (id == null || id.isEmpty()) return Source.failed(callback, UNAVAILABLE);
        Object model = newInstance(modelName), param = null;
        try { param = Class.forName(LIST_PARAM).getConstructor(String.class, int.class, boolean.class).newInstance(id, type, byName); } catch (Throwable missing) { /* below */ }
        if (model == null || param == null) return Source.failed(callback, UNAVAILABLE);
        Source s = new Source(Source.ILIST, model, param, "", type, false, false, key, id, callback);
        s.from = from; s.page = page;
        s.refresh();
        return s;
    }

    // =====================================================================================

    /** One paged native list. Main thread only. */
    public static final class Source {
        static final int BASE = 0, ILIST = 1, FAILED = 2, GRID = 3;
        /** Native channel page backing this source (发现 DiscoveryFragment / 直播 room grid), or null. */
        private Object nativePage;
        private View grid;
        private int seenCount = -1;
        private long moreAt, startedAt;
        private String category = "";
        /** GRID over the 短剧 album grid instead of a live room grid. */
        private boolean albums;
        /** The last native load-more brought nothing: stop offering more until the list grows. */
        private boolean exhausted;
        /** GRID over the followed live rooms of the follow tab's skylight (我关注的直播). */
        private Activity followHost;
        private final int mode;
        private final Object model, param;
        private final String uid, contextKey, contextId;
        private final int type;
        private final boolean self, people;
        String from = "", page = "";
        private Callback callback;
        private Object listener;
        private boolean loading, released, loaded;
        private int ticket;

        private Source(int mode, Object model, Object param, String uid, int type, boolean self, boolean people, String contextKey, String contextId, Callback callback) {
            this.mode = mode; this.model = model; this.param = param; this.uid = uid == null ? "" : uid; this.type = type; this.self = self; this.people = people;
            this.contextKey = contextKey; this.contextId = contextId; this.callback = callback;
            if (mode == BASE) attach();
        }

        static Source failed(final Callback callback, final String message) {
            final Source s = new Source(FAILED, null, null, "", -1, false, false, "", "", callback);
            MAIN.post(new Runnable() { @Override public void run() { if (!s.released) s.error(message); } });
            return s;
        }

        /** The native list model (t.s.a subclass for profile/following; IListModel for topic/music). */
        public Object model() { return model; }
        /** Native list type id (0/1/4, topic 2/3, music 0/1, -1 for following). */
        public int type() { return type; }
        public boolean isLoading() { return loading || busy(); }
        public boolean loaded() { return loaded; }
        public boolean released() { return released; }
        /** True when the native model reports more pages. */
        public boolean hasMore() {
            if (mode == GRID && followHost != null) return false;
            if (exhausted) return false;
            if (mode == GRID) return grid != null && grid.isAttachedToWindow() && gridItems().size() < 200;
            if (model == null) return false;
            try { Object v = model.getClass().getMethod(mode == ILIST ? "g" : "k").invoke(model); return Boolean.TRUE.equals(v); }
            catch (Throwable unavailable) { return false; }
        }

        /** Current native list converted to Cards (or Persons for following). */
        public List<Object> items() {
            ArrayList<Object> out = new ArrayList<>();
            if (mode == GRID && followHost != null) { for (FollowActions.Item it : FollowActions.items(followHost)) { Card c = followCard(it); if (c != null) out.add(c); } return out; }
            if (mode == GRID) { for (Object it : gridItems()) { Card c = albums ? albumCard(it) : roomCard(it); if (c != null) out.add(c); } return out; }
            if (model == null) return out;
            Object raw;
            try { raw = model.getClass().getMethod(mode == ILIST ? "d" : "i").invoke(model); }
            catch (Throwable unavailable) { return out; }
            if (!(raw instanceof List)) return out;
            List<?> list;
            try { list = new ArrayList<>((List<?>) raw); } catch (RuntimeException concurrent) { return out; }
            for (Object item : list) {
                Object v = people ? person(item) : card(item);
                if (v != null) out.add(v);
            }
            return out;
        }

        /** Refresh (request type 1). False when busy, released or the model refused the params. */
        public boolean refresh() { return request(REFRESH); }

        /** Load the next page (request type 4) when {@link #hasMore()} and nothing is in flight. */
        public boolean more() { return hasMore() && request(LOAD_MORE); }

        private boolean request(int kind) {
            if (nativePage != null || mode == GRID) return kind == LOAD_MORE && nativeMore();
            if (!main() || released || model == null || loading || busy()) return false;
            final int my = ++ticket;
            try {
                if (mode == BASE) {
                    Object[] params = people ? new Object[]{kind}
                            : new Object[]{kind, Boolean.TRUE, uid, type, self ? 1000 : 2000};
                    Object ok = model.getClass().getMethod("g", Object[].class).invoke(model, (Object) params);
                    if (!Boolean.TRUE.equals(ok)) return false;
                    loading = true;
                    return true;
                }
                Class<?> paramType = Class.forName(LIST_PARAM);
                Object task = model.getClass().getMethod(kind == REFRESH ? "a" : "c", Object.class).invoke(model, paramType.cast(param));
                Class<?> taskType = Class.forName(TASK), contType = Class.forName(CONTINUATION);
                if (task == null || !taskType.isInstance(task)) return false;
                Object ui = taskType.getField("k").get(null);
                Object continuation = Proxy.newProxyInstance(contType.getClassLoader(), new Class<?>[]{contType}, new InvocationHandler() {
                    @Override public Object invoke(Object proxy, Method method, Object[] args) {
                        Object identity = objectMethod(proxy, method, args);
                        if (identity != null) return identity;
                        final Object done = args != null && args.length == 1 ? args[0] : null;
                        MAIN.post(new Runnable() { @Override public void run() { finishTask(my, done); } });
                        return null;
                    }
                });
                Method then = null;
                for (Method m : taskType.getMethods()) {
                    Class<?>[] t = m.getParameterTypes();
                    if (m.getName().equals("f") && t.length == 3 && t[0] == contType && t[1] == java.util.concurrent.Executor.class) { then = m; break; }
                }
                if (then == null) return false;
                loading = true;
                then.invoke(task, continuation, ui, null);
                return true;
            } catch (Throwable unavailable) {
                loading = false;
                return false;
            }
        }

        private void finishTask(int my, Object task) {
            if (released || my != ticket) return;
            loading = false;
            boolean failed = task == null;
            try {
                if (!failed) failed = Boolean.TRUE.equals(task.getClass().getMethod("n").invoke(task)) || Boolean.TRUE.equals(task.getClass().getMethod("l").invoke(task));
            } catch (Throwable unknown) { failed = true; }
            if (failed) error(LOAD_FAILED); else success();
        }

        private boolean busy() {
            if (mode != BASE || model == null) return false;
            try { Field f = model.getClass().getField("f"); return f.getType() == boolean.class && f.getBoolean(model); }
            catch (Throwable unknown) { return false; }
        }

        private void attach() {
            try {
                final Class<?> type = Class.forName(NOTIFY);
                listener = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, new InvocationHandler() {
                    @Override public Object invoke(Object proxy, Method method, Object[] args) {
                        Object identity = objectMethod(proxy, method, args);
                        if (identity != null) return identity;
                        final boolean ok = "a".equals(method.getName()) && (args == null || args.length == 0);
                        // Never run UI work inside the native listener iteration.
                        MAIN.post(new Runnable() { @Override public void run() {
                            if (released) return;
                            loading = false;
                            if (ok) success(); else error(LOAD_FAILED);
                        } });
                        return null;
                    }
                });
                Field field = model.getClass().getField("m");
                Object current = field.get(model);
                if (current == null) { current = new LinkedList<>(); field.set(model, current); }
                @SuppressWarnings("unchecked") List<Object> listeners = (List<Object>) current;
                listeners.add(listener);
            } catch (Throwable unavailable) {
                listener = null;
            }
        }

        private void success() {
            loaded = true;
            Callback cb = callback;
            if (cb == null || released) return;
            List<Object> list = items();
            boolean more = hasMore();
            try { cb.onLoaded(list, more); } catch (Throwable ignored) { /* never break native dispatch */ }
        }

        private void error(String message) {
            Callback cb = callback;
            if (cb == null || released) return;
            try { cb.onError(message); } catch (Throwable ignored) { }
        }

        /**
         * Opens {@code card} fullscreen in the native DetailActivity with this list as its pager
         * context (上下 moves through this list). Main thread; debounced (800 ms). Returns whether
         * the native router accepted the route. Following sources cannot be opened.
         */
        public boolean open(Activity activity, Card card) {
            if ((nativePage != null || mode == GRID) && card != null) return openNative(activity, card);
            if (!main() || released || model == null || people || activity == null || activity.isFinishing() || card == null || !validId(card.aid)) return false;
            long now = SystemClock.uptimeMillis();
            if (now - lastOpen < 800) return true; // a repeated OK while the first open runs: silent, not a failure
            lastOpen = now;
            try {
                if (mode == BASE) {
                    Object manager = Class.forName(AWEME_MANAGER).getMethod("g").invoke(null);
                    Field slot = manager.getClass().getField("c");
                    slot.set(manager, model);
                    String route = new Route("aweme://aweme/detail/" + card.aid)
                            .text("video_from", self ? "from_profile_self" : "from_profile_other")
                            .number("video_type", type)
                            .text("userid", uid)
                            .number("profile_enterprise_type", card.enterprise)
                            .text("refer", "tv_grid")
                            .build();
                    boolean ok = route != null && navigate(activity, route);
                    if (!ok && slot.get(manager) == model) slot.set(manager, null);
                    return ok;
                }
                Object storage = Class.forName(MEMORY).getField("a").get(null);
                Field slot = storage.getClass().getField("a");
                Class<?> listType = Class.forName(COMMON_LIST);
                Object handoff = listType.getConstructor().newInstance();
                Object raw = model.getClass().getMethod("d").invoke(model);
                if (raw instanceof List && !((List<?>) raw).isEmpty()) listType.getField("a").set(handoff, new ArrayList<>((List<?>) raw));
                Object cursor = model.getClass().getMethod("b").invoke(model);
                listType.getField("b").setLong(handoff, cursor instanceof Long ? (Long) cursor : 0L);
                listType.getField("c").setInt(handoff, hasMore() ? 1 : 0);
                slot.set(storage, handoff);
                String route = new Route("aweme://aweme/detail/" + card.aid)
                        .text("refer", "tv_grid")
                        .text("video_from", from)
                        .text("video_challenge_profile_from", "")
                        .number("video_type", type)
                        .number("profile_enterprise_type", card.enterprise)
                        .text(contextKey, contextId)
                        .text("page", page)
                        .build();
                boolean ok = route != null && navigate(activity, route);
                if (!ok && slot.get(storage) == handoff) slot.set(storage, null);
                return ok;
            } catch (Throwable unavailable) {
                return false;
            }
        }

        /** Stops callbacks and detaches the listener from the native model. Idempotent. */
        // ------------------------------------------------------------ native channel pages

        /** Asks the native page for its next page the way a user does: its grid scrolls to the end. */
        private boolean nativeMore() {
            if (!main() || released) return false;
            View recycler = nativePage != null ? pageGrid(nativePage) : grid;
            if (recycler == null || !recycler.isAttachedToWindow()) return false;
            long now = SystemClock.uptimeMillis();
            if (now - moreAt < 1500) return false;
            moreAt = now;
            try {
                Object adapter = recycler.getClass().getMethod("getAdapter").invoke(recycler);
                int count = adapter == null ? 0 : ((Number) adapter.getClass().getMethod("getItemCount").invoke(adapter)).intValue();
                if (count <= 0) return false;
                recycler.getClass().getMethod("scrollToPosition", int.class).invoke(recycler, count - 1);
            } catch (Throwable unavailable) { return false; }
            loading = true;
            if (mode == GRID) poll(); // the paged list reports nothing: compare counts
            else {
                // The native footer stops requesting after one failed load-more and then no callback
                // comes: never leave the page "loading" forever.
                final long asked = now;
                MAIN.postDelayed(new Runnable() { @Override public void run() {
                    if (!released && loading && moreAt == asked && !busy()) { loading = false; exhausted = true; success(); }
                } }, 4000);
            }
            return true;
        }

        /** The native 发现 page ignores card clicks while its list request is in flight (Q4 returns). */
        public boolean openBlocked() { return nativePage != null && busy(); }

        /** Opens a card through the native page's own click path (login/network checks, list handoff). */
        private boolean openNative(Activity activity, final Card card) {
            if (!main() || released || activity == null || activity.isFinishing()) return false;
            long now = SystemClock.uptimeMillis();
            if (now - lastOpen < 800) return true; // a repeated OK while the first open runs: silent, not a failure
            lastOpen = now;
            try {
                if (nativePage != null) {
                    // DiscoveryFragment.Q4(View, Aweme, String): AwemeManager.c = this list, then
                    // aweme://aweme/detail/{aid}, so 上下 in the detail page moves through this list.
                    Method q4 = null;
                    for (Method m : nativePage.getClass().getMethods()) if (m.getName().equals("Q4") && m.getParameterTypes().length == 3) { q4 = m; break; }
                    View recycler = pageGrid(nativePage);
                    if (q4 == null || card.aweme == null || recycler == null) return false;
                    q4.invoke(nativePage, recycler, card.aweme, "");
                    return true;
                }
                if (followHost != null) {
                    // The native follow-tab skylight entry of the picked person (never the first one).
                    for (FollowActions.Item it : FollowActions.items(followHost)) {
                        if (it.room != card.aweme && it.roomId != card.roomId) continue;
                        LiveEntry.noteEntry(LiveEntry.ORIGIN_FOLLOW, "我关注的直播");
                        LiveEntry.noteFollowRooms(followHost, it.roomId); // 上下 in the room walks the followed lives
                        return FollowActions.click(followHost, it.key);
                    }
                    return false;
                }
                return albums ? clickAlbum(activity, card.aweme, 0) : clickRoom(activity, card.roomId, 0);
            } catch (Throwable unavailable) { return false; }
        }

        /** Scrolls the native room grid to the room and clicks its bound card (native enter path). */
        private boolean clickRoom(final Activity activity, final long roomId, final int attempt) {
            if (grid == null || !grid.isAttachedToWindow() || roomId <= 0) return false;
            try {
                List<Object> rooms = liveItems(grid);
                int position = -1;
                java.util.LinkedHashSet<Long> unique = new java.util.LinkedHashSet<>();
                for (int i = 0; i < rooms.size(); i++) { long id = roomId(rooms.get(i)); if (id > 0) unique.add(id); if (id == roomId && position < 0) position = i; }
                if (position < 0) return false;
                long[] ids = new long[unique.size()];
                int k = 0; for (Long id : unique) ids[k++] = id;
                if (attempt == 0) grid.getClass().getMethod("scrollToPosition", int.class).invoke(grid, position);
                Object holder = grid.getClass().getMethod("findViewHolderForAdapterPosition", int.class).invoke(grid, position);
                Object item = holder == null ? null : holder.getClass().getField("itemView").get(holder);
                Object bound = holder == null ? null : fieldOrNull(holder, "O");   // e0.O: the Room it shows
                boolean same = bound == null || number(optional(bound, "getId")) == roomId;
                if (same && item instanceof View && ((View) item).isAttachedToWindow() && ((View) item).hasOnClickListeners()) {
                    LiveEntry.noteEntry(LiveEntry.ORIGIN_CHANNEL, category);
                    LiveEntry.noteRooms(ids, roomId); // 上下 inside the room walks this grid
                    return ((View) item).performClick();
                }
                if (attempt < 8) {
                    MAIN.postDelayed(new Runnable() { @Override public void run() { if (!released) clickRoom(activity, roomId, attempt + 1); } }, 60);
                    return true;
                }
            } catch (Throwable unavailable) { /* fall through */ }
            return false;
        }

        /** GRID mode over the 短剧 album grid: scroll to the album and click its bound native card
         * (network check, double-tap guard, then the native player page). */
        private boolean clickAlbum(final Activity activity, final Object album, final int attempt) {
            if (grid == null || !grid.isAttachedToWindow() || album == null) return false;
            try {
                List<Object> all = albumItems(grid);
                int position = -1;
                for (int i = 0; i < all.size(); i++) if (all.get(i) == album) { position = i; break; }
                if (position < 0) {
                    String id = text(optional(album, "getAlbumId"));
                    for (int i = 0; i < all.size() && !id.isEmpty(); i++) if (id.equals(text(optional(all.get(i), "getAlbumId")))) { position = i; break; }
                }
                if (position < 0) return false;
                if (attempt == 0) grid.getClass().getMethod("scrollToPosition", int.class).invoke(grid, position);
                Object holder = grid.getClass().getMethod("findViewHolderForAdapterPosition", int.class).invoke(grid, position);
                Object item = holder == null ? null : holder.getClass().getField("itemView").get(holder);
                if (item instanceof View && ((View) item).isAttachedToWindow() && ((View) item).hasOnClickListeners()) return ((View) item).performClick();
                if (attempt < 8) {
                    MAIN.postDelayed(new Runnable() { @Override public void run() { if (!released) clickAlbum(activity, album, attempt + 1); } }, 60);
                    return true;
                }
            } catch (Throwable unavailable) { /* fall through */ }
            return false;
        }

        private List<Object> gridItems() { return albums ? albumItems(grid) : liveItems(grid); }

        /** GRID mode: the native paged list has no listener we can join; report changes ~2×/s. */
        private void poll() {
            MAIN.removeCallbacks(pollTask);
            MAIN.postDelayed(pollTask, 500);
        }
        private final Runnable pollTask = new Runnable() { @Override public void run() {
            if (released || mode != GRID) return;
            int count = followHost != null ? FollowActions.items(followHost).size() : gridItems().size();
            long now = SystemClock.uptimeMillis();
            if (count != seenCount) { if (count > seenCount) exhausted = false; seenCount = count; loading = false; if (count > 0) success(); }
            else if (count == 0 && !loaded && now - startedAt > 10000) { loading = false; error(LOAD_FAILED); return; }
            else if (loading && now - moreAt > 4000) { loading = false; exhausted = true; success(); } // asked, nothing came
            MAIN.postDelayed(this, 500);
        } };

        public void release() {
            if (released) return;
            MAIN.removeCallbacks(pollTask);
            released = true;
            callback = null;
            ticket++;
            final Object l = listener, m = model;
            listener = null;
            if (l == null || m == null) return;
            // Posted: release may be requested from inside a native listener iteration.
            MAIN.post(new Runnable() { @Override public void run() {
                try { Object list = m.getClass().getField("m").get(m); if (list instanceof List) ((List<?>) list).remove(l); } catch (Throwable ignored) { }
            } });
        }
    }

    /** Native route builder f.b.a.a.a.v0.f: registers int keys so the router puts typed extras. */
    private static final class Route {
        private Object builder;
        private Method text, number;
        Route(String base) {
            try {
                Class<?> type = Class.forName(ROUTE_BUILDER);
                builder = type.getConstructor(String.class).newInstance(base);
                text = type.getMethod("b", String.class, String.class);
                number = type.getMethod("a", String.class, int.class);
            } catch (Throwable unavailable) { builder = null; }
        }
        Route text(String key, String value) {
            if (builder != null) try { text.invoke(builder, key, value == null ? "" : value); } catch (Throwable failed) { builder = null; }
            return this;
        }
        Route number(String key, int value) {
            if (builder != null) try { number.invoke(builder, key, value); } catch (Throwable failed) { builder = null; }
            return this;
        }
        String build() {
            if (builder == null) return null;
            try { Object v = builder.getClass().getMethod("c").invoke(builder); return v instanceof String ? (String) v : null; } catch (Throwable failed) { return null; }
        }
    }

    private static boolean navigate(Activity activity, String route) throws ReflectiveOperationException {
        Class<?> type = Class.forName(ROUTER);
        Object router = type.getMethod("b").invoke(null);
        return Boolean.TRUE.equals(type.getMethod("c", Activity.class, String.class).invoke(router, activity, route));
    }

    // =====================================================================================
    // Headers (blocking native callables on a background thread; result posted to main).
    // =====================================================================================

    /** Topic header: "#name", 次播放 (view/display count) and 人参与 (user count) when known. */
    public static void topicHeader(final String cid, final String name, final HeaderCallback callback) {
        final boolean byName = cid == null || cid.isEmpty();
        final String id = byName ? name : cid;
        final String hashtag = name == null ? "" : name;
        if (id == null || id.isEmpty()) { postHeaderError(callback); return; }
        background(new Runnable() { @Override public void run() {
            try {
                Callable<?> call = (Callable<?>) Class.forName(CHALLENGE_DETAIL).getConstructor(String.class, String.class, int.class).newInstance(id, byName ? id : hashtag, 0);
                Object response = call.call();
                Object challenge = response == null ? null : response.getClass().getField("a").get(response);
                if (challenge == null) { postHeaderError(callback); return; }
                String title = text(optional(challenge, "getChallengeName"));
                if (title.isEmpty()) title = hashtag;
                long views = number(optional(challenge, "getViewCount"));
                if (views <= 0) views = number(optional(challenge, "getDisplayCount"));
                long users = number(optional(challenge, "getUserCount"));
                ArrayList<Stat> stats = new ArrayList<>();
                if (views > 0) stats.add(new Stat(TvStyle.count(views), "次播放"));
                if (users > 0) stats.add(new Stat(TvStyle.count(users), "人参与"));
                postHeader(callback, new Header(title.isEmpty() ? "" : "#" + title, httpUrl(text(optional(challenge, "getChallengeProfileUrl"))), stats));
            } catch (Throwable failed) { postHeaderError(callback); }
        } });
    }

    /** Music header: music name, author, 人使用 (user count) when known, cover thumb. */
    public static void musicHeader(final String musicId, final HeaderCallback callback) {
        if (musicId == null || musicId.isEmpty()) { postHeaderError(callback); return; }
        background(new Runnable() { @Override public void run() {
            try {
                Callable<?> call = (Callable<?>) Class.forName(MUSIC_DETAIL).getConstructor(String.class, int.class).newInstance(musicId, 0);
                Object response = call.call();
                Object music = response == null ? null : response.getClass().getField("a").get(response);
                if (music == null) { postHeaderError(callback); return; }
                String author = text(optional(music, "getAuthorName"));
                if (author.isEmpty()) author = text(optional(music, "getOwnerNickName"));
                long users = number(optional(music, "getUserCount"));
                ArrayList<Stat> stats = new ArrayList<>();
                if (!author.isEmpty()) stats.add(new Stat("", author));
                if (users > 0) stats.add(new Stat(TvStyle.count(users), "人使用"));
                Object cover = optional(music, "getCoverThumb");
                if (firstUrl(cover).isEmpty()) cover = optional(music, "getCoverMedium");
                postHeader(callback, new Header(text(optional(music, "getMusicName")), firstUrl(cover), stats));
            } catch (Throwable failed) { postHeaderError(callback); }
        } });
    }

    /**
     * Header from a native User (UserManager cur user or Aweme.getAuthor()). Self shows
     * 关注/粉丝/获赞 as read from the cached native user; for other users only counts &gt; 0 are shown
     * (feed author objects often omit them; nothing is invented).
     */
    public static Header userHeader(Object user, boolean self) {
        if (user == null) return new Header("", "", null);
        String name = text(optional(user, "getNickname"));
        long following = number(optional(user, "getFollowingCount")), followers = number(optional(user, "getFollowerCount"));
        long liked = number(optional(user, "getTotalFavorited")), works = number(optional(user, "getAwemeCount"));
        ArrayList<Stat> stats = new ArrayList<>();
        if (self) {
            stats.add(new Stat(TvStyle.count(Math.max(0, following)), "关注"));
            stats.add(new Stat(TvStyle.count(Math.max(0, followers)), "粉丝"));
            stats.add(new Stat(TvStyle.count(Math.max(0, liked)), "获赞"));
        } else {
            if (works > 0) stats.add(new Stat(TvStyle.count(works), "作品"));
            if (followers > 0) stats.add(new Stat(TvStyle.count(followers), "粉丝"));
            if (liked > 0) stats.add(new Stat(TvStyle.count(liked), "获赞"));
        }
        return new Header(name, firstUrl(optional(user, "getAvatarThumb")), stats);
    }

    // =====================================================================================
    // Account and conversions
    // =====================================================================================

    public static boolean loggedIn() {
        try { Object m = Class.forName(USER_MANAGER).getMethod("inst").invoke(null); return Boolean.TRUE.equals(m.getClass().getMethod("isLogin").invoke(m)); }
        catch (Throwable unavailable) { return false; }
    }

    /** Current account uid, "" when logged out or unavailable. */
    public static String currentUid() {
        try {
            Object m = Class.forName(USER_MANAGER).getMethod("inst").invoke(null);
            if (!Boolean.TRUE.equals(m.getClass().getMethod("isLogin").invoke(m))) return "";
            return text(m.getClass().getMethod("getCurUserId").invoke(m));
        } catch (Throwable unavailable) { return ""; }
    }

    /** Cached native current User (UserManager.getCurUser), null when logged out. */
    public static Object currentUser() {
        try {
            Object m = Class.forName(USER_MANAGER).getMethod("inst").invoke(null);
            if (!Boolean.TRUE.equals(m.getClass().getMethod("isLogin").invoke(m))) return null;
            return m.getClass().getMethod("getCurUser").invoke(m);
        } catch (Throwable unavailable) { return null; }
    }

    /** AwemeSettings.isCollectOpen() through f.b.a.a.a.q.d.a(). */
    public static boolean collectEnabled() {
        try { return Boolean.TRUE.equals(Class.forName(COLLECT_GATE).getMethod("a").invoke(null)); } catch (Throwable unavailable) { return false; }
    }

    /** Native teen mode f.b.a.a.a.c1.b.c.a(). */
    public static boolean teenMode() {
        try { return Boolean.TRUE.equals(Class.forName(TEEN).getMethod("a").invoke(null)); } catch (Throwable unavailable) { return false; }
    }

    /** Card for a native Aweme; null when it has no valid aid. */
    public static Card card(Object aweme) {
        if (aweme == null) return null;
        String aid = text(optional(aweme, "getAid"));
        if (!validId(aid)) return null;
        String desc = text(optional(aweme, "getDesc")).replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        Object owner = optional(aweme, "getAuthor");
        String author = owner == null ? "" : text(optional(owner, "getNickname"));
        Object video = optional(aweme, "getVideo");
        String cover = firstUrl(optional(video, "getCover"));
        if (cover.isEmpty()) cover = firstUrl(optional(video, "getOriginCover"));
        Object stats = optional(aweme, "getStatistics");
        long likes = stats == null ? -1 : number(optional(stats, "getDiggCount"));
        int enterprise = (int) number(optional(aweme, "getEnterpriseType"));
        return new Card(aweme, aid, desc, author, cover, likes, Math.max(0, enterprise));
    }

    /** Person for a native User; null without a uid. */
    public static Person person(Object user) {
        if (user == null) return null;
        String uid = text(optional(user, "getUid"));
        if (uid.isEmpty()) return null;
        long room = 0;
        try { Field f = user.getClass().getField("roomId"); room = f.getLong(user); } catch (Throwable unavailable) { room = 0; }
        boolean live = Boolean.TRUE.equals(optional(user, "isLive"));
        return new Person(user, uid, text(optional(user, "getSecUid")), text(optional(user, "getNickname")),
                firstUrl(optional(user, "getAvatarThumb")), (int) Math.max(0, number(optional(user, "getAwemeCount"))), live, room);
    }

    /** First http(s) entry of a native UrlModel's getUrlList(), "" otherwise. */
    public static String firstUrl(Object urlModel) {
        Object list = optional(urlModel, "getUrlList");
        if (list instanceof List) {
            try { for (Object v : new ArrayList<>((List<?>) list)) { String s = httpUrl(text(v)); if (!s.isEmpty()) return s; } }
            catch (RuntimeException concurrent) { return ""; }
        }
        return "";
    }

    // ---- helpers
    static Object optional(Object target, String method) {
        if (target == null) return null;
        try { return target.getClass().getMethod(method).invoke(target); } catch (Throwable unavailable) { return null; }
    }
    static String text(Object value) { return value instanceof CharSequence ? value.toString().trim() : ""; }
    static long number(Object value) { return value instanceof Number ? ((Number) value).longValue() : 0; }
    private static String httpUrl(String s) { return s.startsWith("https://") || s.startsWith("http://") ? s : ""; }
    private static boolean validId(String id) { return id != null && id.matches("[0-9]{1,32}"); }
    private static boolean main() { return Looper.myLooper() == Looper.getMainLooper(); }
    private static Object newInstance(String name) {
        try { return Class.forName(name).getConstructor().newInstance(); } catch (Throwable unavailable) { return null; }
    }
    /** equals/hashCode/toString for Proxy handlers (identity), so List.remove works; null for others. */
    private static Object objectMethod(Object proxy, Method method, Object[] args) {
        String n = method.getName();
        if (method.getDeclaringClass() != Object.class && !(n.equals("equals") || n.equals("hashCode") || n.equals("toString"))) return null;
        if (n.equals("equals") && args != null && args.length == 1) return proxy == args[0];
        if (n.equals("hashCode") && (args == null || args.length == 0)) return System.identityHashCode(proxy);
        if (n.equals("toString") && (args == null || args.length == 0)) return "TvNativeListListener@" + Integer.toHexString(System.identityHashCode(proxy));
        return null;
    }
    private static void background(Runnable work) {
        Thread t = new Thread(work, "tv-grid-header");
        t.setDaemon(true);
        t.start();
    }
    private static void postHeader(final HeaderCallback callback, final Header header) {
        if (callback == null) return;
        MAIN.post(new Runnable() { @Override public void run() { try { callback.onHeader(header); } catch (Throwable ignored) { } } });
    }
    private static void postHeaderError(final HeaderCallback callback) {
        if (callback == null) return;
        MAIN.post(new Runnable() { @Override public void run() { try { callback.onError(LOAD_FAILED); } catch (Throwable ignored) { } } });
    }
}
