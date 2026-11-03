package org.tv.douyin.patch;

import android.content.Context;
import android.graphics.Matrix;
import android.view.TextureView;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.Iterator;
import java.util.WeakHashMap;

/** Refits original native surfaces against their current parent, never the holder's cached 90% width. */
public final class PlaybackLayout {
    private static final String PREFS = "tv_playback";
    private static final Map<View, Source> sources = new WeakHashMap<>();
    private static boolean loaded, crop, fullscreen;

    private PlaybackLayout() {}

    public static void initialize(Context context) {
        if (!loaded && context != null) {
            crop = context.getApplicationContext().getSharedPreferences(PREFS, 0).getBoolean("crop", false);
            loaded = true;
        }
    }

    public static boolean isCrop(Context context) {
        initialize(context);
        return crop;
    }

    public static boolean getCrop(Context context) { return isCrop(context); }

    public static void setFullscreen(boolean enabled) { fullscreen = enabled; refitAll(); }

    /** Call on the UI thread. Both current and recycled video surfaces are refitted. */
    public static void setCrop(Context context, boolean enabled) {
        initialize(context);
        crop = enabled;
        context.getApplicationContext().getSharedPreferences(PREFS, 0).edit().putBoolean("crop", enabled).apply();
        refitAll();
    }

    /** Replaces VideoControlViewHolder.X(View, sourceWidth, sourceHeight). */
    public static void resize(View view, int sourceWidth, int sourceHeight) {
        if (view == null || sourceWidth <= 0 || sourceHeight <= 0) return;
        initialize(view.getContext());
        Source source = sources.get(view);
        if (source == null) {
            source = new Source(view);
            sources.put(view, source);
        }
        resetVideoTransform(view);
        source.width = sourceWidth;
        source.height = sourceHeight;source.rotation=0;
        source.attachParent();
        source.fit();
    }

    /** Actual decoded display geometry may differ from the feed's upload metadata. */
    public static void resizeDecoded(View view,int width,int height,int rotation,float ratio){
        if(view==null||width<=0||height<=0)return;
        float pixel=ratio>0&&!Float.isNaN(ratio)&&!Float.isInfinite(ratio)?ratio:1f;
        long adjusted=Math.round((double)width*pixel);if(adjusted<=0||adjusted>1000000)return;
        resize(view,(int)adjusted,height);Source source=sources.get(view);if(source==null)return;
        int degrees=((rotation%360)+360)%360;source.rotation=degrees==90||degrees==180||degrees==270?degrees:0;source.fit();
    }

    private static void resetVideoTransform(View view){
        if(view.getScaleX()!=1f)view.setScaleX(1f);if(view.getScaleY()!=1f)view.setScaleY(1f);
        if(view.getTranslationX()!=0f)view.setTranslationX(0f);if(view.getTranslationY()!=0f)view.setTranslationY(0f);
        if(view.getRotation()!=0f)view.setRotation(0f);
        if(view instanceof TextureView){TextureView texture=(TextureView)view;Matrix old=texture.getTransform(new Matrix());if(!old.isIdentity())texture.setTransform(new Matrix());}
    }

    /** Call after fullscreen/window layout changes; the parent listener also handles delayed measurement. */
    public static void refitAll() {
        for (Source source : new ArrayList<>(sources.values())) {
            source.attachParent();
            source.fit();
        }
    }

    /** Dispose only surfaces belonging to an actually destroyed Activity, including inactive ones. */
    public static void releaseRoot(View root) {
        if (root == null) return;
        View decor = root.getRootView();
        Iterator<Map.Entry<View, Source>> entries = sources.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<View, Source> entry = entries.next();
            View target = entry.getKey();
            boolean belongs = target == null;
            View current = target;
            while (!belongs && current != null) {
                if (current == root) { belongs = true; break; }
                ViewParent parent = current.getParent();
                current = parent instanceof View ? (View) parent : null;
            }
            if (!belongs && target != null && decor != null && target.getRootView() == decor) belongs = true;
            if (belongs) { entry.getValue().dispose(); entries.remove(); }
        }
    }

    public static void clear() {
        for (Source source : new ArrayList<>(sources.values())) source.dispose();
        fullscreen = false;
        sources.clear();
    }

    private static final class Source implements View.OnLayoutChangeListener, View.OnAttachStateChangeListener {
        final WeakReference<View> view;
        WeakReference<View> parent = new WeakReference<>(null);
        int width, height, rotation;
        boolean fitting;

        Source(View target) {
            view = new WeakReference<>(target);
            target.addOnAttachStateChangeListener(this);
        }

        @Override public void onViewAttachedToWindow(View v) { attachParent(); fit(); }
        @Override public void onViewDetachedFromWindow(View v) { detach(); }

        void dispose() {
            View target = view.get();
            if (target != null) target.removeOnAttachStateChangeListener(this);
            detach();
        }

        void attachParent() {
            View target = view.get();
            View current = target != null && target.getParent() instanceof View ? (View) target.getParent() : null;
            if (parent.get() == current) return;
            detach();
            parent = new WeakReference<>(current);
            if (current != null) current.addOnLayoutChangeListener(this);
        }

        void detach() {
            View old = parent.get();
            if (old != null) old.removeOnLayoutChangeListener(this);
            parent.clear();
        }

        @Override public void onLayoutChange(View v, int l, int t, int r, int b, int oldL, int oldT, int oldR, int oldB) {
            if (r - l != oldR - oldL || b - t != oldB - oldT) fit();
        }

        void fit() {
            View target = view.get();
            View container = parent.get();
            if (fitting || target == null || container == null) return;
            int availableWidth = container.getWidth() - container.getPaddingLeft() - container.getPaddingRight();
            int availableHeight = container.getHeight() - container.getPaddingTop() - container.getPaddingBottom();
            boolean quarter=rotation==90||rotation==270;
            int[] size = AspectSizing.size(quarter?height:width, quarter?width:height, availableWidth, availableHeight, crop && fullscreen);
            if(quarter){int value=size[0];size[0]=size[1];size[1]=value;}
            if (size[0] == 0 || size[1] == 0) return;
            ViewGroup.LayoutParams params = target.getLayoutParams();
            if (params == null) return;
            fitting = true;
            try {
                boolean changed = params.width != size[0] || params.height != size[1];
                params.width = size[0]; params.height = size[1];
                if (params instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                    changed |= margins.leftMargin != 0 || margins.topMargin != 0 || margins.rightMargin != 0 || margins.bottomMargin != 0;
                    margins.setMargins(0, 0, 0, 0);
                }
                if (params instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams frame = (FrameLayout.LayoutParams) params;
                    changed |= frame.gravity != Gravity.CENTER;
                    frame.gravity = Gravity.CENTER;
                }
                if (container instanceof ViewGroup) ((ViewGroup) container).setClipChildren(true);
                if(target.getRotation()!=rotation)target.setRotation(rotation);
                if (changed) target.setLayoutParams(params);
            } finally { fitting = false; }
        }
    }
}
