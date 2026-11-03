package org.tv.douyin.patch;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/** Compact and center the shipped action content inside its own video metadata viewport. */
public final class CompactSocialColumn {
    public static final int COLUMN_ID = 0x7f0a127c, METADATA_ID = 0x7f0a1b47;
    private static final int MORE_ID = 0x7f0a09c4;
    private static final float SCALE = .60f;
    private static final Map<View, Original> originals = new WeakHashMap<>();
    private CompactSocialColumn() {}

    /** Safe on every layout/rebind. Native listeners, selection state and child geometry are retained. */
    public static void apply(View root) { apply(root, null); }
    /** bottomBar is the actual overlay; hidden bars reserve no space and parent scaling remains authoritative. */
    public static void apply(View root, View bottomBar) {
        if (root != null) applyTree(root, root, bottomBar);
    }
    private static void applyTree(View view, View root, View bottomBar) {
        if (view.getVisibility() != View.VISIBLE || "carplay-tv-overlay".equals(view.getTag())) return;
        if (view.getId() == COLUMN_ID && view.getParent() instanceof View
                && ((View) view.getParent()).getId() == METADATA_ID) {
            View parent = (View) view.getParent();
            if (view.getWidth() > 0 && view.getHeight() > 0 && parent.getHeight() > 0) {
                Original before = originals.get(view);
                if (before == null) { before = new Original(view); originals.put(view, before); }
                float[] content = {Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
                visibleBounds(view, 0, content);
                if (content[1] <= content[0]) return;
                float unit = parent.getHeight() / 1080f, inset = Math.max(1, 24 * unit);
                float bottom = usableBottom(parent, root, bottomBar, inset, Math.max(1, 32 * unit));
                float available = Math.max(1, bottom - inset), nativeHeight = content[1] - content[0];
                float scale = Math.min(SCALE, available / (nativeHeight * Math.max(.001f, Math.abs(before.sy))));
                float sy = before.sy * scale, height = nativeHeight * Math.abs(sy);
                // Center the actually drawn actions, not the old column box or a hidden More placeholder.
                // A visible bottom menu only shifts this group when it would otherwise overlap.
                float center = Math.max(inset + height / 2, Math.min(parent.getHeight() / 2f, bottom - height / 2));
                float contentTop = Math.min(content[0] * sy, content[1] * sy);
                set(view, view.getWidth(), 0, before.sx * scale, sy,
                        before.tx, center - height / 2 - view.getTop() - contentTop);
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int n = 0; n < group.getChildCount(); n++) applyTree(group.getChildAt(n), root, bottomBar);
        }
    }
    /** Layout bounds intentionally ignore transient icon pulse transforms, so liking does not move the group. */
    private static boolean visibleBounds(View view, float top, float[] bounds) {
        if (view.getVisibility() != View.VISIBLE || view.getId() == MORE_ID || view.getHeight() <= 0) return false;
        boolean content = false;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                content |= visibleBounds(child, top + child.getTop() - view.getScrollY(), bounds);
            }
            // Native empty FrameLayout placeholders (including More's parent) do not draw anything.
            boolean emptyContainer = view.getBackground() == null
                    && (group.getChildCount() > 0 || view.willNotDraw() || view.getClass() == android.widget.FrameLayout.class);
            if (view.getId() == COLUMN_ID || content || emptyContainer) return content;
        }
        bounds[0] = Math.min(bounds[0], top); bounds[1] = Math.max(bounds[1], top + view.getHeight());
        return true;
    }
    private static float usableBottom(View parent, View root, View bar, float inset, float gap) {
        float bottom = parent.getHeight() - inset;
        if (bar == null || bar.getVisibility() != View.VISIBLE || bar.getHeight() <= 0) return bottom;
        float[] origin = {0, 0, 0, 1}, edge = {0, 0, bar.getWidth(), 0};
        if (!mapToRoot(parent, root, origin) || !mapToRoot(bar, root, edge)) return bottom;
        float scaleY = origin[3] - origin[1];
        if (scaleY <= 0) return bottom;
        float barTop = Math.min(edge[1], edge[3]);
        return Math.max(inset + 1, Math.min(bottom, (barTop - origin[1]) / scaleY - gap));
    }
    /** Map through the existing ancestor transforms; navigation/comment viewports keep their own geometry. */
    private static boolean mapToRoot(View view, View root, float[] points) {
        for (View current = view; current != root;) {
            if (current.getVisibility() != View.VISIBLE || !(current.getParent() instanceof View)) return false;
            View parent = (View) current.getParent(); current.getMatrix().mapPoints(points);
            for (int i = 0; i < points.length; i += 2) { points[i] += current.getLeft() - parent.getScrollX(); points[i + 1] += current.getTop() - parent.getScrollY(); }
            current = parent;
        }
        return true;
    }
    public static void releaseRoot(View root) {
        if (root == null) return;
        Iterator<Map.Entry<View, Original>> iterator = originals.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<View, Original> item = iterator.next(); View view = item.getKey();
            if (view == null || belongsTo(view, root)) {
                if (view != null) { Original b = item.getValue(); set(view, b.px, b.py, b.sx, b.sy, b.tx, b.ty); }
                iterator.remove();
            }
        }
    }
    private static boolean belongsTo(View view, View root) {
        if (view == root) return true;
        for (ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent()) if (parent == root) return true;
        return false;
    }
    private static void set(View view, float px, float py, float sx, float sy, float tx, float ty) {
        if (view.getPivotX() != px) view.setPivotX(px); if (view.getPivotY() != py) view.setPivotY(py);
        if (view.getScaleX() != sx) view.setScaleX(sx); if (view.getScaleY() != sy) view.setScaleY(sy);
        if (view.getTranslationX() != tx) view.setTranslationX(tx); if (view.getTranslationY() != ty) view.setTranslationY(ty);
    }
    private static final class Original {
        final float px, py, sx, sy, tx, ty;
        Original(View view) { px = view.getPivotX(); py = view.getPivotY(); sx = view.getScaleX(); sy = view.getScaleY(); tx = view.getTranslationX(); ty = view.getTranslationY(); }
    }
}
