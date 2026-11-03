package org.tv.douyin.patch;

import android.content.Context;
import android.util.Log;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** UI preference and bounded filtering around the unchanged original recommendation transport. */
public final class FeedModes {
    public static final int MIXED = 0, LANDSCAPE = 1, PORTRAIT = 2;
    private static volatile int mode = MIXED;
    private static volatile boolean loaded;
    private static volatile Method original;
    private static volatile Context appContext;
    private static volatile int lastHorizontal, lastVertical, lastCount;
    private static volatile String lastSummary = "推荐尚未加载";
    private static final ThreadLocal<Integer> requestMode = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> ownModeChange = new ThreadLocal<>();

    private FeedModes() {}

    public static synchronized void initialize(Context context) {
        if (context != null) appContext = context.getApplicationContext();
        if (!loaded && context != null) {
            mode = valid(context.getApplicationContext().getSharedPreferences("tv_playback", 0).getInt("feed_mode", MIXED));
            loaded = true;
        }
    }

    private static int valid(int value) { return value >= MIXED && value <= PORTRAIT ? value : MIXED; }
    private static void lazyInitialize() {
        if (loaded) return;
        try {
            Object application = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            if (application instanceof Context) initialize((Context) application);
        } catch (ReflectiveOperationException ignored) { /* Default all-content mode remains safe. */ }
    }

    public static int getMode() { lazyInitialize(); return mode; }
    public static int getMode(Context context) { initialize(context); return mode; }
    public static int lastHorizontal() { return lastHorizontal; }
    public static int lastVertical() { return lastVertical; }
    public static int lastCount() { return lastCount; }
    public static String summary() { return lastSummary; }

    /** Save then notify the original listener, which clears and refreshes the existing feed/prefetch pipeline. */
    public static void setMode(Context context, int selected) {
        initialize(context);
        mode = valid(selected);
        context.getApplicationContext().getSharedPreferences("tv_playback", 0).edit().putInt("feed_mode", mode).apply();
        requestRefresh();
    }

    public static void requestRefresh() {
        MediaSourceResolver.invalidateWindow();
        Boolean previous = ownModeChange.get();
        ownModeChange.set(true);
        try {
            Class<?> manager = Class.forName("f.b.a.a.a.d.k.b");
            Object instance = manager.getField("e").get(null);
            manager.getMethod("e", boolean.class).invoke(instance, mode == LANDSCAPE);
            Class<?> bus = Class.forName("db.b.a.c");
            Object event = Class.forName("f.b.a.a.a.d.k.a").getConstructor().newInstance();
            bus.getMethod("g", Object.class).invoke(bus.getMethod("b").invoke(null), event);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("无法刷新原版推荐", e);
        } finally {
            if (previous == null) ownModeChange.remove(); else ownModeChange.set(previous);
        }
    }

    /** Original settings stay functional without overwriting our explicit portrait selection during refresh. */
    public static void onOriginalModeChanged(boolean landscape) {
        if (Boolean.TRUE.equals(ownModeChange.get())) return;
        lazyInitialize();
        mode = landscape ? LANDSCAPE : MIXED;
        loaded = true;
        Context context = appContext;
        if (context != null) context.getSharedPreferences("tv_playback", 0).edit().putInt("feed_mode", mode).apply();
    }

    /** Replaces only normal recommendation's is_landscape argument; other feed types stay untouched. */
    public static int requestLandscape() {
        Integer selected = requestMode.get();
        return (selected == null ? getMode() : selected) == LANDSCAPE ? 1 : 0;
    }

    /** Wrapper for FeedApi.c, whose original body is preserved as tvOriginalC. */
    public static Object fetch(int type, long max, long min, int count, Integer style, String id, int pullType) {
        int selected = getMode();
        if (type != 0) { Object page = invokeOriginal(type, max, min, count, style, id, pullType); registerPage(page); return page; }
        requestMode.set(selected);
        try {
            Object page = null;
            for (int attempt = 0; attempt < 3; attempt++) {
                page = invokeOriginal(type, max, min, count, style, id, pullType);
                if (page == null) return null;
                try {
                    Object raw = page.getClass().getField("n").get(page);
                    if (!(raw instanceof List)) return page;
                    List<?> incoming = (List<?>) raw;
                    List<Object> filtered = new ArrayList<>();
                    int horizontal = 0, vertical = 0;
                    for (Object item : incoming) {
                        int orientation = orientation(item);
                        if (orientation == LANDSCAPE) horizontal++;
                        if (orientation == PORTRAIT) vertical++;
                        if (selected == MIXED || orientation == selected) filtered.add(item);
                    }
                    lastHorizontal = horizontal; lastVertical = vertical; lastCount = incoming.size();
                    lastSummary = "本批 " + incoming.size() + " 条 · 横 " + horizontal + " / 竖 " + vertical;
                    Log.i("CarplayTV", "feedMode=" + selected + " input=" + incoming.size() + " kept=" + filtered.size() + " horizontal=" + horizontal + " vertical=" + vertical + " attempt=" + attempt);
                    if (selected == MIXED) { MediaSourceResolver.prepareFeed(incoming); return page; } // Never drop/reorder either orientation in mixed mode.
                    page.getClass().getField("n").set(page, filtered);
                    if (!filtered.isEmpty() || page.getClass().getField("m").getInt(page) == 0 || attempt == 2) { MediaSourceResolver.prepareFeed(filtered); return page; }
                    max = page.getClass().getField("j").getLong(page);
                    min = -1;
                    id = null;
                    pullType = 2; // Same ordinary load-more shape as original FeedFetchModel.u()/o().
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("无法读取原版推荐数据", e);
                }
            }
            return page;
        } finally { requestMode.remove(); }
    }

    private static void registerPage(Object page) {
        if (page == null) return;
        try { Object values = page.getClass().getField("n").get(page); if (values instanceof List) MediaSourceResolver.prepareRelatedFeed((List<?>) values); }
        catch (ReflectiveOperationException ignored) { /* Media supplements cannot change original transport behavior. */ }
    }

    private static int orientation(Object item) {
        if (item == null) return -1;
        try {
            Object video = item.getClass().getMethod("getVideo").invoke(item);
            if (video == null) return -1;
            int width = ((Number) video.getClass().getMethod("getWidth").invoke(video)).intValue();
            int height = ((Number) video.getClass().getMethod("getHeight").invoke(video)).intValue();
            return width > height ? LANDSCAPE : width < height ? PORTRAIT : -1;
        } catch (ReflectiveOperationException e) { return -1; }
    }

    private static Object invokeOriginal(int type, long max, long min, int count, Integer style, String id, int pullType) {
        try {
            Method call = original;
            if (call == null) {
                call = Class.forName("com.ss.android.ugc.aweme.feed.api.FeedApi").getMethod("tvOriginalC", int.class, long.class, long.class, int.class, Integer.class, String.class, int.class);
                original = call;
            }
            return call.invoke(null, type, max, min, count, style, id, pullType);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IllegalStateException("原版推荐加载失败", cause);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("原版推荐入口不可用", e);
        }
    }
}
