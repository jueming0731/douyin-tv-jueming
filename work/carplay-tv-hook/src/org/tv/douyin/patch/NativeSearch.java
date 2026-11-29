package org.tv.douyin.patch;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bindings to the original app's search stack (v5 screen 13, option b: our own UI over the native
 * APIs). Every network call runs on a private daemon pool and every result is posted to the main
 * thread. Every reflective access is fail-safe: a missing class/member degrades to an error result,
 * never an exception into the caller.
 *
 * <h3>Native facts (verified in smali_classes4)</h3>
 * <ul>
 * <li>Suggestions: {@code public static f.b.a.a.a.f.n.w SearchSugApi.a(String keyword, String source)}
 *   (synchronous {@code Future.get()}, GET /aweme/v1/search/sug/). Response field
 *   {@code public List a} is {@code @SerializedName("sug_list")} with element type {@code Object}.</li>
 * <li>Hot list: {@code public static final xa.d f.b.a.a.a.f.j.j.a}; {@code xa.d.getValue()} returns
 *   {@code HotSpotRetrofitApi}; native call is {@code getAllHotSpot(1, 12, 0).get()} (f/j/d.smali).
 *   Response {@code f.j.b.a} ("data", f.j.m) → {@code f.j.m.a} ("word_list", List&lt;f.j.w&gt;);
 *   {@code f.j.w}: a word, d label (int), e hot_value (long), j position (int).</li>
 * <li>History: {@code public static f.n.k f.n.k.d()}, {@code public List c()} (prefs "recent_history"),
 *   {@code public final void e(List)}, entry {@code f.n.j(String a, int b)} with ctor (String,int).
 *   Insertion mirrors h.Fc: drop same (type, word), keep at most 20 type-0 entries, add at index 0.</li>
 * <li>Videos: {@code f.b.a.a.a.f.o.c} (SearchAwemeModel). {@code public final boolean g(Object[])}
 *   (t.s.b) → t.s.a.g dispatches on {@code params[0]} (forced to 1 while the list is empty):
 *   1 → p() → b$c → {@code x(params)} = refresh, 4 → o() → b$b → {@code r(params)} = load more.
 *   For a 5-slot array both read {@code [1]} keyword, {@code [3]} Integer correctType and
 *   {@code [4]} f.h.a filter (null → SORT_GENERAL/LIMIT_NO in G); x also reads {@code [2]} Integer
 *   is_pull_refresh; r uses cursor {@code m.N} and count 10. Native SearchFeedFragment (f.o.g.ad)
 *   sends {1, keyword, pullRefresh, q.J (default 1), filter}. Results arrive on the main looper via
 *   the model's WeakHandler, notifying {@code public List m} (field of f.b.a.a.a.t.d) of
 *   {@code f.b.a.a.a.t.f} listeners: {@code a()} success / {@code b(Exception)} failure.
 *   {@code i()} returns the awemes (copy of LinkedHashSet w), {@code k()} has_more.</li>
 * <li>Users: {@code public static f.n.y SearchApi.e(String keyword, long cursor, int count,
 *   int is_pull_refresh, int hot_search, String search_source, String search_id, int query_correct_type)};
 *   {@code f.n.y}: I user_list (List&lt;f.n.x&gt;), J cursor (int), K has_more; {@code f.n.x.a} User.</li>
 * <li>Opening a video: native f.o.g.Q4 sets {@code AwemeManager f.b.a.a.a.d.c.g().c} (type t.s.a) to
 *   the model, then {@code public static DetailActivity.q(Activity, Bundle, View)} with
 *   {id, refer, video_from=from_search, profile_enterprise_type, page_type=9, search_keyword,
 *   page=search_video_guide, SURFACE_VIEW_TYPE=true}; DetailFragment reuses the model when it is an
 *   instance of f.o.c and keeps paging through it.</li>
 * <li>User profile fallback route (f.o.j$a.a): {@code f.b.a.a.a.v0.e.b().c(activity,
 *   "aweme://user/profile/carplay/"+uid+"?sec_uid="+secUid)}.</li>
 * </ul>
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>The JSON shape of a {@code sug_list} element: no consumer in this build reads {@code w.a}.
 *   Gson maps an {@code Object} element to a String or a Map; we read a String directly, or the
 *   first non-empty of the keys content/word/query/sug_word/text from a Map. Anything else is
 *   skipped, so an unknown shape yields "no suggestions", never invented text.</li>
 * <li>The meaning of the hot word {@code label} int is not mapped anywhere readable; it is exposed
 *   raw and not rendered.</li>
 * <li>None of these requests, nor from_search paging inside DetailActivity under our playback hooks,
 *   has been observed in a full-app online run or on a television.</li>
 * </ul>
 */
public final class NativeSearch {
    private NativeSearch() {}

    /** Result callback, always invoked on the main thread. Exactly one of value/error is meaningful. */
    public interface Callback<T> { void done(T value, Throwable error); }

    public static final class HotWord {
        public final String word; public final long hotValue; public final int label, position;
        HotWord(String word, long hotValue, int label, int position) { this.word = word; this.hotValue = hotValue; this.label = label; this.position = position; }
    }

    public static final class VideoItem {
        /** The native {@code com.ss.android.ugc.aweme.feed.model.Aweme}. */
        public final Object aweme;
        public final String aid, title, cover, author;
        /** Like count, or -1 when the native statistics are missing. */
        public final long likes;
        VideoItem(Object aweme, String aid, String title, String cover, String author, long likes) { this.aweme = aweme; this.aid = aid; this.title = title; this.cover = cover; this.author = author; this.likes = likes; }
    }

    public static final class UserItem {
        /** The native {@code com.ss.android.ugc.aweme.profile.model.User}. */
        public final Object user;
        public final String uid, secUid, nickname, avatar, uniqueId;
        /** Follower count, or -1 when unknown. */
        public final long followers;
        UserItem(Object user, String uid, String secUid, String nickname, String avatar, String uniqueId, long followers) { this.user = user; this.uid = uid; this.secUid = secUid; this.nickname = nickname; this.avatar = avatar; this.uniqueId = uniqueId; this.followers = followers; }
    }

    public static final class UserPage {
        public final List<UserItem> users; public final long cursor; public final boolean hasMore;
        UserPage(List<UserItem> users, long cursor, boolean hasMore) { this.users = users; this.cursor = cursor; this.hasMore = hasMore; }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "TVSearch"); t.setDaemon(true); t.setPriority(Thread.NORM_PRIORITY - 1); return t;
    });
    private static final AtomicInteger sugGeneration = new AtomicInteger();
    private static final long HOT_TTL_MS = 5 * 60 * 1000L;
    private static List<HotWord> hotCache;
    private static long hotCachedAt;

    // ------------------------------------------------------------------ suggestions

    /**
     * Fetch suggestions for {@code keyword}. Only the most recent call is ever delivered: a
     * response for an older keyword is dropped silently. Debouncing is the caller's job.
     */
    public static void suggest(String keyword, Callback<List<String>> callback) {
        final int generation = sugGeneration.incrementAndGet();
        final String query = keyword == null ? "" : keyword.trim();
        if (query.isEmpty()) { post(callback, Collections.<String>emptyList(), null, () -> generation == sugGeneration.get()); return; }
        POOL.execute(() -> {
            List<String> out = null; Throwable error = null;
            try {
                Method method = Class.forName("com.ss.android.ugc.aweme.search.api.SearchSugApi").getMethod("a", String.class, String.class);
                Object response = method.invoke(null, query, null);
                out = parseSuggestions(response, query);
            } catch (Throwable failure) { error = unwrap(failure); }
            post(callback, out, error, () -> generation == sugGeneration.get());
        });
    }

    /** Invalidate any suggestion request in flight (e.g. the input was cleared). */
    public static void cancelSuggestions() { sugGeneration.incrementAndGet(); }

    static List<String> parseSuggestions(Object response, String query) throws ReflectiveOperationException {
        ArrayList<String> out = new ArrayList<>();
        if (response == null) return out;
        Object raw = response.getClass().getField("a").get(response);
        if (!(raw instanceof List)) return out;
        for (Object item : (List<?>) raw) {
            String text = null;
            if (item instanceof CharSequence) text = item.toString();
            else if (item instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) item;
                for (String key : new String[]{"content", "word", "query", "sug_word", "text"}) {
                    Object value = map.get(key);
                    if (value instanceof CharSequence && value.toString().trim().length() > 0) { text = value.toString(); break; }
                }
            }
            text = clean(text, 60);
            if (!text.isEmpty() && !out.contains(text)) out.add(text);
            if (out.size() >= 12) break;
        }
        return out;
    }

    // ------------------------------------------------------------------ hot list

    /** Native hot search board. Served from a 5 minute cache when {@code force} is false. */
    public static void hotList(boolean force, Callback<List<HotWord>> callback) {
        synchronized (NativeSearch.class) {
            if (!force && hotCache != null && System.currentTimeMillis() - hotCachedAt < HOT_TTL_MS) { post(callback, hotCache, null, null); return; }
        }
        POOL.execute(() -> {
            List<HotWord> out = null; Throwable error = null;
            try {
                Object lazy = Class.forName("f.b.a.a.a.f.j.j").getField("a").get(null);
                Object api = Class.forName("xa.d").getMethod("getValue").invoke(lazy);
                Class<?> apiType = Class.forName("com.ss.android.ugc.aweme.search.hotspot.HotSpotRetrofitApi");
                Object future = apiType.getMethod("getAllHotSpot", int.class, int.class, int.class).invoke(api, 1, 12, 0);
                if (!(future instanceof Future)) throw new IllegalStateException("hot list unavailable");
                Object response = ((Future<?>) future).get();
                out = parseHot(response);
                synchronized (NativeSearch.class) { hotCache = out; hotCachedAt = System.currentTimeMillis(); }
            } catch (Throwable failure) { error = unwrap(failure); }
            post(callback, out, error, null);
        });
    }

    private static List<HotWord> parseHot(Object response) throws ReflectiveOperationException {
        ArrayList<HotWord> out = new ArrayList<>();
        if (response == null) return Collections.unmodifiableList(out);
        Object data = response.getClass().getField("a").get(response);
        Object list = data == null ? null : data.getClass().getField("a").get(data);
        if (!(list instanceof List)) return Collections.unmodifiableList(out);
        for (Object word : (List<?>) list) {
            if (word == null) continue;
            Class<?> t = word.getClass();
            String text = clean((String) asString(t.getField("a").get(word)), 40);
            if (text.isEmpty()) continue;
            long hot = t.getField("e").getLong(word);
            int label = t.getField("d").getInt(word), position = t.getField("j").getInt(word);
            out.add(new HotWord(text, hot, label, position));
        }
        return Collections.unmodifiableList(out);
    }

    // ------------------------------------------------------------------ history

    /** Native search history (type 0 words only), newest first. Main thread; empty on failure. */
    public static List<String> history(int limit) {
        ArrayList<String> out = new ArrayList<>();
        try {
            Class<?> manager = Class.forName("f.b.a.a.a.f.n.k");
            Object inst = manager.getMethod("d").invoke(null);
            Object raw = manager.getMethod("c").invoke(inst);
            if (raw instanceof List) for (Object entry : (List<?>) raw) {
                if (entry == null) continue;
                Class<?> t = entry.getClass();
                if (t.getField("b").getInt(entry) != 0) continue;
                String word = clean(asString(t.getField("a").get(entry)), 60);
                if (!word.isEmpty() && !out.contains(word)) out.add(word);
                if (out.size() >= limit) break;
            }
        } catch (Throwable unavailable) { /* No history is a valid state. */ }
        return out;
    }

    /** Insert a searched word into native history exactly like h.Fc does. Main thread. */
    public static boolean addHistory(String keyword) {
        String word = keyword == null ? "" : keyword.trim();
        if (word.isEmpty()) return false;
        try {
            Class<?> manager = Class.forName("f.b.a.a.a.f.n.k"), entryType = Class.forName("f.b.a.a.a.f.n.j");
            Object inst = manager.getMethod("d").invoke(null);
            Object raw = manager.getMethod("c").invoke(inst);
            Object entry = entryType.getConstructor(String.class, int.class).newInstance(word, 0);
            Field a = entryType.getField("a"), b = entryType.getField("b");
            ArrayList<Object> list = new ArrayList<>();
            int sameType = 0;
            if (raw instanceof List) for (Object old : (List<?>) raw) {
                if (old == null || !entryType.isInstance(old)) continue;
                int type = b.getInt(old);
                if (type == 0 && word.equals(a.get(old))) continue;
                if (type == 0) { if (sameType >= 19) continue; sameType++; }
                list.add(old);
            }
            list.add(0, entry);
            manager.getMethod("e", List.class).invoke(inst, list);
            return true;
        } catch (Throwable unavailable) { return false; }
    }

    // ------------------------------------------------------------------ videos

    /** Listener of a {@link VideoSearch}; main thread. */
    public interface VideoListener {
        /** New items (first page or a further page, possibly loaded by DetailActivity). */
        void onVideos(VideoSearch search);
        void onVideoError(VideoSearch search, Throwable error);
    }

    /**
     * One native SearchAwemeModel session for one keyword. Create on the main thread, call
     * {@link #start()}, then {@link #loadMore()}; {@link #release()} when superseded. The same model
     * is handed to DetailActivity so fullscreen paging continues through these results.
     */
    public static final class VideoSearch {
        public final String keyword;
        private final VideoListener listener;
        private Object model, proxy;
        private boolean loading, released, failed;
        private final Map<Object, VideoItem> converted = new IdentityHashMap<>();
        private List<VideoItem> items = Collections.emptyList();

        public VideoSearch(String keyword, VideoListener listener) { this.keyword = keyword == null ? "" : keyword.trim(); this.listener = listener; }

        /** Issue the first page. Returns false (and nothing will be delivered) when unavailable. */
        public boolean start() { return request(1); }

        /** Next page when {@link #hasMore()} and not already loading. */
        public boolean loadMore() { return !loading && !failed && hasMore() && request(4); }

        /** Retry after an error: a fresh first-page request on the same model. */
        public boolean retry() { failed = false; return request(1); }

        public boolean loading() { return loading; }
        public boolean failed() { return failed; }
        public List<VideoItem> items() { return items; }
        public Object nativeModel() { return model; }

        public boolean hasMore() {
            if (model == null) return false;
            try { return Boolean.TRUE.equals(model.getClass().getMethod("k").invoke(model)); } catch (Throwable unknown) { return false; }
        }

        public void release() {
            released = true; loading = false;
            final Object m = model, p = proxy;
            if (m == null || p == null) return;
            // Never mutate the listener list from inside its own notification loop.
            MAIN.post(() -> { try { Object list = listField().get(m); if (list instanceof List) ((List<?>) list).remove(p); } catch (Throwable ignored) {} });
        }

        private boolean request(int type) {
            if (released || keyword.isEmpty() || Looper.myLooper() != Looper.getMainLooper()) return false;
            try {
                if (model == null) {
                    Class<?> modelType = Class.forName("f.b.a.a.a.f.o.c");
                    Object created = modelType.getConstructor().newInstance();
                    Class<?> listenerType = Class.forName("f.b.a.a.a.t.f");
                    Object callback = Proxy.newProxyInstance(listenerType.getClassLoader(), new Class<?>[]{listenerType}, new ModelListener(this));
                    Field list = listField();
                    Object current = list.get(created);
                    if (!(current instanceof List)) { current = new LinkedList<>(); list.set(created, current); }
                    @SuppressWarnings("unchecked") List<Object> listeners = (List<Object>) current;
                    listeners.add(callback);
                    model = created; proxy = callback;
                }
                Object[] params = new Object[]{type, keyword, 0, 1, null};
                Method g = model.getClass().getMethod("g", Object[].class);
                boolean sent = Boolean.TRUE.equals(g.invoke(model, (Object) params));
                if (sent) { loading = true; failed = false; }
                return sent;
            } catch (Throwable unavailable) { return false; }
        }

        void delivered(boolean success, Throwable error) {
            if (released) return;
            loading = false;
            if (success) {
                failed = false;
                refreshItems();
                if (listener != null) listener.onVideos(this);
            } else {
                failed = items.isEmpty();
                if (listener != null) listener.onVideoError(this, error);
            }
        }

        /** Re-read the model (DetailActivity may have paged further). Main thread. */
        public boolean refreshItems() {
            if (model == null) return false;
            try {
                Object raw = model.getClass().getMethod("i").invoke(model);
                if (!(raw instanceof List)) return false;
                ArrayList<VideoItem> next = new ArrayList<>();
                for (Object aweme : (List<?>) raw) {
                    if (aweme == null) continue;
                    VideoItem item = converted.get(aweme);
                    if (item == null) { item = video(aweme); if (item == null) continue; converted.put(aweme, item); }
                    next.add(item);
                }
                boolean changed = next.size() != items.size();
                for (int i = 0; !changed && i < next.size(); i++) changed = next.get(i) != items.get(i);
                if (changed) items = Collections.unmodifiableList(next);
                return changed;
            } catch (Throwable unavailable) { return false; }
        }
    }

    private static final class ModelListener implements InvocationHandler {
        private final VideoSearch owner;
        ModelListener(VideoSearch owner) { this.owner = owner; }
        @Override public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if (method.getDeclaringClass() == Object.class) {
                if ("equals".equals(name)) return args != null && args.length == 1 && proxy == args[0];
                if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                return "TVSearchListener";
            }
            try {
                if ("a".equals(name) && (args == null || args.length == 0)) owner.delivered(true, null);
                else if ("b".equals(name)) owner.delivered(false, args != null && args.length > 0 && args[0] instanceof Throwable ? (Throwable) args[0] : null);
            } catch (Throwable ignored) { /* A UI failure must never break the native model loop. */ }
            return null;
        }
    }

    private static Field listField() throws ReflectiveOperationException { return Class.forName("f.b.a.a.a.t.d").getField("m"); }

    static VideoItem video(Object aweme) {
        try {
            String aid = asString(call(aweme, "getAid"));
            if (aid == null || aid.isEmpty()) return null;
            String title = clean(asString(call(aweme, "getDesc")), 200);
            Object video = optional(aweme, "getVideo");
            String cover = firstUrl(optional(video, "getCover"));
            if (cover.isEmpty()) cover = firstUrl(optional(video, "getOriginCover"));
            Object author = optional(aweme, "getAuthor");
            String name = clean(asString(optional(author, "getNickname")), 60);
            Object stats = optional(aweme, "getStatistics");
            Object digg = optional(stats, "getDiggCount");
            long likes = digg instanceof Number ? ((Number) digg).longValue() : -1;
            return new VideoItem(aweme, aid, title, cover, name, likes);
        } catch (Throwable invalid) { return null; }
    }

    /**
     * Fullscreen continuous play of {@code item} inside {@code search}'s native model. Main thread.
     * Returns false when the native entry is unavailable (the caller shows a hint).
     */
    public static boolean openVideo(Activity activity, VideoSearch search, VideoItem item, View from) {
        if (activity == null || activity.isFinishing() || search == null || item == null || search.model == null || Looper.myLooper() != Looper.getMainLooper()) return false;
        try {
            Class<?> managerType = Class.forName("f.b.a.a.a.d.c");
            Object manager = managerType.getMethod("g").invoke(null);
            // SearchAwemeModel.F() already cached every aweme of the response in AwemeManager.
            managerType.getField("c").set(manager, search.model);
            Bundle bundle = new Bundle();
            bundle.putString("id", item.aid);
            bundle.putString("refer", "search_result");
            bundle.putString("video_from", "from_search");
            int enterprise = 0;
            try { Object value = call(item.aweme, "getEnterpriseType"); if (value instanceof Integer) enterprise = (Integer) value; } catch (Throwable ignored) {}
            bundle.putInt("profile_enterprise_type", enterprise);
            bundle.putInt("page_type", 9);
            bundle.putString("search_keyword", search.keyword);
            bundle.putString("page", "search_video_guide");
            bundle.putBoolean("com.ss.android.ugc.aweme.intent.extra.SURFACE_VIEW_TYPE", true);
            Class.forName("com.ss.android.ugc.aweme.detail.ui.DetailActivity").getMethod("q", Activity.class, Bundle.class, View.class)
                    .invoke(null, activity, bundle, from != null ? from : activity.getWindow().getDecorView());
            return true;
        } catch (Throwable unavailable) { return false; }
    }

    // ------------------------------------------------------------------ users

    /** One page of user results (10 per page). {@code cursor} 0 for the first page. */
    public static void users(String keyword, long cursor, Callback<UserPage> callback) {
        final String query = keyword == null ? "" : keyword.trim();
        if (query.isEmpty()) { post(callback, new UserPage(Collections.<UserItem>emptyList(), 0, false), null, null); return; }
        POOL.execute(() -> {
            UserPage out = null; Throwable error = null;
            try {
                Method e = Class.forName("com.ss.android.ugc.aweme.search.api.SearchApi").getMethod("e",
                        String.class, long.class, int.class, int.class, int.class, String.class, String.class, int.class);
                Object response = e.invoke(null, query, cursor, 10, 0, 0, "", "", 1);
                out = parseUsers(response);
            } catch (Throwable failure) { error = unwrap(failure); }
            post(callback, out, error, null);
        });
    }

    private static UserPage parseUsers(Object response) throws ReflectiveOperationException {
        if (response == null) throw new IllegalStateException("empty response");
        Class<?> t = response.getClass();
        Object list = t.getField("I").get(response);
        long cursor = t.getField("J").getInt(response);
        boolean more = t.getField("K").getBoolean(response);
        ArrayList<UserItem> out = new ArrayList<>();
        if (list instanceof List) for (Object entry : (List<?>) list) {
            if (entry == null) continue;
            Object user = entry.getClass().getField("a").get(entry);
            UserItem item = user(user);
            if (item != null) out.add(item);
        }
        return new UserPage(Collections.unmodifiableList(out), cursor, more);
    }

    static UserItem user(Object user) {
        if (user == null) return null;
        try {
            String uid = asString(call(user, "getUid"));
            if (uid == null || uid.isEmpty()) return null;
            String sec = asString(optional(user, "getSecUid"));
            String name = clean(asString(optional(user, "getNickname")), 60);
            String avatar = firstUrl(optional(user, "getAvatarThumb"));
            if (avatar.isEmpty()) avatar = firstUrl(optional(user, "getAvatarMedium"));
            String unique = clean(asString(optional(user, "getUniqueId")), 60);
            Object followers = optional(user, "getFollowerCount");
            return new UserItem(user, uid, sec == null ? "" : sec, name, avatar, unique, followers instanceof Number ? ((Number) followers).longValue() : -1);
        } catch (Throwable invalid) { return null; }
    }

    /** Native carplay profile route, used only when the host wires no author grid. Main thread. */
    public static boolean openUserProfile(Activity activity, UserItem item) {
        if (activity == null || activity.isFinishing() || item == null || item.uid == null || !item.uid.matches("[0-9]{1,32}")) return false;
        try {
            String route = "aweme://user/profile/carplay/" + item.uid + (item.secUid.isEmpty() ? "" : "?sec_uid=" + android.net.Uri.encode(item.secUid));
            Class<?> router = Class.forName("f.b.a.a.a.v0.e");
            Object inst = router.getMethod("b").invoke(null);
            return Boolean.TRUE.equals(router.getMethod("c", Activity.class, String.class).invoke(inst, activity, route));
        } catch (Throwable unavailable) { return false; }
    }

    // ------------------------------------------------------------------ helpers

    private interface Fresh { boolean current(); }

    private static <T> void post(Callback<T> callback, T value, Throwable error, Fresh fresh) {
        if (callback == null) return;
        MAIN.post(() -> {
            if (fresh != null && !fresh.current()) return;
            try { callback.done(value, error != null || value != null ? error : new IllegalStateException("no result")); } catch (Throwable ignored) {}
        });
    }

    private static Throwable unwrap(Throwable t) {
        Throwable cur = t;
        for (int i = 0; i < 6 && cur != null && cur.getCause() != null
                && (cur instanceof java.lang.reflect.InvocationTargetException || cur instanceof java.util.concurrent.ExecutionException || cur.getClass() == RuntimeException.class); i++) cur = cur.getCause();
        return cur == null ? t : cur;
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        return target == null ? null : target.getClass().getMethod(name).invoke(target);
    }

    private static Object optional(Object target, String name) {
        try { return call(target, name); } catch (Throwable missing) { return null; }
    }

    private static String asString(Object value) { return value instanceof CharSequence ? value.toString() : null; }

    private static String firstUrl(Object urlModel) {
        Object urls = optional(urlModel, "getUrlList");
        if (urls instanceof List) for (Object url : (List<?>) urls) if (url instanceof String && ((String) url).startsWith("http")) return (String) url;
        return "";
    }

    static String clean(String value, int max) {
        if (value == null) return "";
        String result = value.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return result.length() > max ? result.substring(0, max) : result;
    }
}
