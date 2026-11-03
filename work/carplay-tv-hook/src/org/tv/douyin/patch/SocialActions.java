package org.tv.douyin.patch;

import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.lang.reflect.Method;

/** Explicit remote actions delegated to the current native item's original click listeners.
 * Reading state never submits anything. DISPATCHED means the native listener ran, not server success. */
public final class SocialActions {
    public static final int LIKE_CONTAINER = 0x7f0a0506, FAVORITE_CONTAINER = 0x7f0a03cf, AUTHOR_NAME = 0x7f0a1623;
    private static final String PAGER = "androidx.viewpager2.widget.ViewPager2";
    private static final String AWEME_KTX = "f.b.a.a.a.b.e0.a";
    private SocialActions() {}

    public enum Result { DISPATCHED, NO_CURRENT_ITEM, UNAVAILABLE, ITEM_CHANGED, WRONG_THREAD, ERROR }

    public static final class State {
        public final boolean available, likeKnown, liked, favoriteKnown, favorited, canLike, canFavorite, canAuthor;
        private final Object item;
        private final String key;
        private State(Object item, String key, Boolean like, Boolean favorite, boolean canLike, boolean canFavorite, boolean canAuthor) {
            this.item = item; this.key = key; available = item != null;
            likeKnown = like != null; liked = Boolean.TRUE.equals(like);
            favoriteKnown = favorite != null; favorited = Boolean.TRUE.equals(favorite);
            this.canLike = canLike; this.canFavorite = canFavorite; this.canAuthor = canAuthor;
        }
        public String likeLabel() { return !likeKnown ? "点赞 / 取消点赞" : liked ? "取消点赞" : "点赞"; }
        public String favoriteLabel() { return !favoriteKnown ? "收藏 / 取消收藏" : favorited ? "取消收藏" : "收藏"; }
    }

    /** Snapshot only; opening or repainting a menu must call only this method. */
    public static State read(View root) {
        Target target = current(root);
        if (target == null) return new State(null, null, null, null, false, false, false);
        return new State(target.aweme, itemKey(target.aweme), liked(target.aweme), favorited(target.aweme),
                actionable(target.itemView.findViewById(LIKE_CONTAINER)), actionable(target.itemView.findViewById(FAVORITE_CONTAINER)), actionable(target.itemView.findViewById(AUTHOR_NAME)));
    }
    public static Result toggleLike(View root) { return toggleLike(root, null); }
    public static Result toggleFavorite(View root) { return toggleFavorite(root, null); }
    /** Pass the menu's snapshot to avoid submitting an action for a video that advanced meanwhile. */
    public static Result toggleLike(View root, State expected) { return dispatch(root, expected, LIKE_CONTAINER); }
    public static Result toggleFavorite(View root, State expected) { return dispatch(root, expected, FAVORITE_CONTAINER); }

    /** Same original author-name listener as touch; keeps native restrictions, uid/sec_uid and back stack. */
    public static Result openAuthor(View root, State expected) { return dispatch(root, expected, AUTHOR_NAME); }

    private static Result dispatch(View root, State expected, int id) {
        if (Looper.myLooper() != Looper.getMainLooper()) return Result.WRONG_THREAD;
        Target target = current(root);
        if (target == null) return Result.NO_CURRENT_ITEM;
        if (expected != null && !sameItem(expected, target.aweme)) return Result.ITEM_CHANGED;
        View control = target.itemView.findViewById(id);
        if (!actionable(control)) return Result.UNAVAILABLE;
        // Retain the native login/network/restricted-item checks, submission and response handling.
        // No state setters, alternate HTTP calls, auto-retries or optimistic paint are introduced here.
        try { return control.performClick() ? Result.DISPATCHED : Result.UNAVAILABLE; }
        catch (RuntimeException nativeFailure) { return Result.ERROR; }
    }
    private static boolean sameItem(State before, Object now) {
        if (!before.available) return false;
        String key = itemKey(now);
        return before.key != null && key != null ? before.key.equals(key) : before.item == now;
    }
    private static boolean actionable(View control) {
        // Clean mode hides the containing metadata root; it must not make menu actions unavailable.
        return control != null && control.getVisibility() == View.VISIBLE && control.isEnabled() && control.hasOnClickListeners();
    }
    private static Boolean liked(Object aweme) {
        try { return ((Number) call(aweme, "getUserDigg")).intValue() == 1; }
        catch (ReflectiveOperationException | ClassCastException error) { return null; }
    }
    private static Boolean favorited(Object aweme) {
        try {
            // Shipped AwemeKtx.hasCollected chooses minor/normal status using the actual native mode.
            for (Method method : Class.forName(AWEME_KTX).getMethods())
                if (method.getName().equals("b") && method.getParameterTypes().length == 1
                        && method.getParameterTypes()[0].isInstance(aweme) && method.getReturnType() == boolean.class)
                    return (Boolean) method.invoke(null, aweme);
        } catch (ReflectiveOperationException | RuntimeException error) { return null; }
        return null;
    }
    private static String itemKey(Object aweme) {
        try { Object key = call(aweme, "getAid"); return key instanceof String && !((String) key).isEmpty() ? (String) key : null; }
        catch (ReflectiveOperationException error) { return null; }
    }
    private static Object call(Object value, String method) throws ReflectiveOperationException {
        return value.getClass().getMethod(method).invoke(value);
    }
    private static final class Target {
        final Object aweme; final View itemView;
        Target(Object aweme, View itemView) { this.aweme = aweme; this.itemView = itemView; }
    }
    private static Target current(View root) {
        View[] best = new View[1]; long[] area = {0}; findPager(root, best, area);
        View pager = best[0];
        if (!(pager instanceof ViewGroup)) return null;
        try {
            // Do not act on an item halfway through a swipe; getCurrentItem can already refer ahead.
            try { if (((Number) call(pager, "getScrollState")).intValue() != 0) return null; }
            catch (NoSuchMethodException olderBoundary) { /* Some test/older pager boundaries omit this query. */ }
            int position = ((Number) call(pager, "getCurrentItem")).intValue();
            View recycler = ((ViewGroup) pager).getChildAt(0);
            if (recycler == null) return null;
            Object holder = recycler.getClass().getMethod("findViewHolderForAdapterPosition", int.class).invoke(recycler, position);
            if (holder == null) return null;
            Object aweme = call(holder, "v");
            Object item = holder.getClass().getField("itemView").get(holder);
            if (aweme == null || !(item instanceof View) || !descendant((View) item, recycler)) return null;
            return new Target(aweme, (View) item);
        } catch (ReflectiveOperationException | RuntimeException unsupportedItem) { return null; }
    }
    private static boolean descendant(View view, View root) {
        for (ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent()) if (parent == root) return true;
        return false;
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
            for (int n = 0; n < group.getChildCount(); n++) findPager(group.getChildAt(n), best, area);
        }
    }
}
