package org.tv.douyin.patch;

import android.view.View;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.PixelCopy;
import android.graphics.Bitmap;
import android.os.Build;
import android.util.Log;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewParent;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/** Uses native pager motion and native first-frame events; adds no second decoder or frame copies. */
public final class TransitionPolicy {
    private static final Map<View,Long> textureFrames=new WeakHashMap<>();
    private static final Map<View, CoverState> covers = new WeakHashMap<>();
    private static final class CoverState {
        int epoch;
        boolean rendered;
        boolean departing;
        boolean switching;
        WeakReference<Object> holder = new WeakReference<>(null);
        WeakReference<Object> model = new WeakReference<>(null);
        WeakReference<View> surface = new WeakReference<>(null);
        WeakReference<Surface> output = new WeakReference<>(null);
        boolean tracksOutput;
        WeakReference<View> texture=new WeakReference<>(null);
        long textureBaseline;
        String nextShowReason = "bind_or_show";
        Reveal pending;
    }
    private TransitionPolicy() {}

    /** Source observed: n1$r = StartToPlay, which precedes n1$i = FirstFrameRendered. */
    public static boolean keepCoverForEffectName(String name) {
        return "f.b.a.a.a.q0.e.n1$r".equals(name) || "StartToPlay".equals(name);
    }

    public static boolean keepCoverUntilFirstFrame(Object transition) {
        if (transition == null) return false;
        try {
            Object effect = transition.getClass().getField("d").get(transition);
            return effect != null && keepCoverForEffectName(effect.getClass().getName());
        } catch (ReflectiveOperationException ignored) { return false; }
    }

    /** Also protects a pause/resume issued before a new video has ever rendered its first frame. */
    public static boolean keepCoverUntilFirstFrame(Object holder, Object transition) {
        if (transition == null) return false;
        try {
            Object effect = transition.getClass().getField("d").get(transition);
            if (effect == null) return false;
            String name = effect.getClass().getName();
            Object raw = field(holder, "mCoverView");
            if (!(raw instanceof View)) return false;
            View cover = (View) raw;
            CoverState state = state(cover);
            boolean starting = keepCoverForEffectName(name);
            // Retained holders can return via ResumePlaying without a bind/prepare/showCover.
            // Only the pager's selected holder can end departure, after the native move returns.
            if (state.departing && !state.switching && selectedHolder(holder)) {
                state.departing = false;
                if (starting) showCover(cover);
                trace(cover, state, "returning_cover", "effect=" + name);
            }
            if (starting) {
                View video = surface(holder);
                if (video instanceof TextureView) {
                    state.texture = new WeakReference<>(video);
                    state.textureBaseline = textureFrame(video);
                }
                return true;
            }
            // The selected page is stopped before its outgoing pager animation finishes.
            // Late playback callbacks must not uncover that already-cleared old surface.
            if (state.departing && ("f.b.a.a.a.q0.e.n1$i".equals(name)
                    || "f.b.a.a.a.q0.e.n1$p".equals(name))) return true;
            if ("f.b.a.a.a.q0.e.n1$q".equals(name)) state.nextShowReason = "start_preparing";
            else if ("f.b.a.a.a.q0.e.n1$k".equals(name)) state.nextShowReason = "next_preparing";
            else if ("f.b.a.a.a.q0.e.n1$o".equals(name)) state.nextShowReason = "restart";
            Object model = boundModel(holder);
            View currentSurface = surface(holder);
            boolean tracksOutput = hasOutput(holder);
            Surface output = output(holder);
            if (state.rendered && (state.holder.get() != holder || state.model.get() != model
                    || state.surface.get() != currentSurface || state.tracksOutput != tracksOutput
                    || tracksOutput && (state.output.get() != output || output == null || !output.isValid()))) {
                state.epoch++;
                state.rendered = false;
                if (state.pending != null) state.pending.cancel();
            }
            if ("f.b.a.a.a.q0.e.n1$i".equals(name)) {
                if (tracksOutput && (output == null || !output.isValid())) return true;
                if (!state.rendered) trace((View) raw, state, "first_frame", "holder=" + System.identityHashCode(holder)
                        + " surfaceView=" + System.identityHashCode(currentSurface) + " output=" + System.identityHashCode(output));
                state.rendered = true;
                state.holder = new WeakReference<>(holder);
                state.model = new WeakReference<>(model);
                state.surface = new WeakReference<>(currentSurface);
                state.output = new WeakReference<>(output);
                state.tracksOutput = tracksOutput;
            }
            return "f.b.a.a.a.q0.e.n1$p".equals(name) && !state.rendered;
        } catch (ReflectiveOperationException ignored) { return false; }
    }

    /** Native TextureView update means a buffer was latched, separately from decoder notification. */
    public static void onTextureUpdated(View view){if(view!=null)textureFrames.put(view,textureFrame(view)+1);}
    private static long textureFrame(View view){Long count=textureFrames.get(view);return count==null?0:count;}

    /** Call from TV remote switching, instead of f(index,false). Original prefetch/bind callbacks remain in use. */
    public static boolean movePager(View pager, int index) { return movePager(pager, index, true); }
    /** Instant selection for in-process dual playback: the next frame is already decoded behind the pager. */
    public static boolean movePager(View pager, int index, boolean smooth) {
        if (pager == null || index < 0) return false;
        if (!smooth) {
            try { pager.getClass().getMethod("f", int.class, boolean.class).invoke(pager, index, false); return true; }
            catch (ReflectiveOperationException | RuntimeException ignored) { return false; }
        }
        OutgoingCover outgoing = null;
        try {
            outgoing = protectOutgoing(pager, index);
            pager.getClass().getMethod("f", int.class, boolean.class).invoke(pager, index, true);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            if (outgoing != null) outgoing.restore();
            return false;
        } finally {
            if (outgoing != null) outgoing.state.switching = false;
        }
    }

    private static OutgoingCover protectOutgoing(View pager, int destination) {
        if (!(pager instanceof ViewGroup)) return null;
        try {
            int position = ((Number) pager.getClass().getMethod("getCurrentItem").invoke(pager)).intValue();
            if (position == destination) return null;
            View recycler = ((ViewGroup) pager).getChildAt(0);
            if (recycler == null) return null;
            Object holder = recycler.getClass().getMethod("findViewHolderForAdapterPosition", int.class)
                    .invoke(recycler, position);
            Object raw = field(holder, "mCoverView");
            if (!(raw instanceof View) || !((View) raw).isAttachedToWindow()) return null;
            View cover = (View) raw;
            CoverState state = state(cover);
            OutgoingCover guard = new OutgoingCover(cover, state);
            if (state.pending != null) state.pending.cancel();
            state.departing = true;
            state.switching = true;
            cover.animate().cancel();
            cover.setAlpha(1f);
            cover.setVisibility(View.VISIBLE);
            trace(cover, state, "outgoing_cover", "position=" + position);
            return guard;
        } catch (ReflectiveOperationException | RuntimeException unsupported) { return null; }
    }

    private static final class OutgoingCover {
        final View cover;
        final CoverState state;
        final int visibility;
        final float alpha;
        final boolean departing;
        OutgoingCover(View cover, CoverState state) {
            this.cover = cover; this.state = state;
            visibility = cover.getVisibility(); alpha = cover.getAlpha(); departing = state.departing;
        }
        void restore() {
            state.departing = departing;
            cover.setAlpha(alpha); cover.setVisibility(visibility);
            if (visibility == View.VISIBLE && state.rendered && !departing) hideCover(cover);
        }
    }

    private static CoverState state(View cover) {
        CoverState value = covers.get(cover);
        if (value == null) { value = new CoverState(); covers.put(cover, value); }
        return value;
    }

    private static boolean selectedHolder(Object holder) {
        Object pager = field(holder, "f");
        if (!(pager instanceof ViewGroup)) return false;
        try {
            int position = ((Number) pager.getClass().getMethod("getCurrentItem").invoke(pager)).intValue();
            View recycler = ((ViewGroup) pager).getChildAt(0);
            return recycler != null && recycler.getClass()
                    .getMethod("findViewHolderForAdapterPosition", int.class).invoke(recycler, position) == holder;
        } catch (ReflectiveOperationException | RuntimeException unsupported) { return false; }
    }

    /** All original prepare/rebind events invalidate an older video's pending reveal. */
    public static void showCover(View cover) {
        if (cover == null) return;
        CoverState state = state(cover);
        state.epoch++;
        state.rendered = false;
        state.departing = false;
        state.switching = false;
        if (state.pending != null) state.pending.cancel();
        View previous=state.surface.get();
        if(previous instanceof TextureView){state.texture=new WeakReference<>(previous);state.textureBaseline=textureFrame(previous);}
        state.holder.clear(); state.model.clear(); state.surface.clear(); state.output.clear();
        state.tracksOutput = false;
        cover.animate().cancel();
        cover.setAlpha(1f);
        cover.setVisibility(View.VISIBLE);
        trace(cover, state, "show", "reason=" + state.nextShowReason);
        state.nextShowReason = "bind_or_show";
    }

    /**
     * A decoder first-frame callback is not a UI draw/submit fence. Keep the cover opaque across
     * stable UI traversals, then remove it atomically; fading it exposes a changing/black surface.
     * This is a UI ordering barrier, not proof that SurfaceFlinger has presented a hardware frame.
     */
    public static void hideCover(View cover) {
        if (cover == null) return;
        CoverState state = state(cover);
        if (state.departing) return;
        cover.animate().cancel();
        cover.setAlpha(1f);
        if (cover.getVisibility() != View.VISIBLE || state.pending != null) return;
        state.pending = new Reveal(cover, state);
        state.pending.start();
    }

    public static void releaseRoot(View root) {
        if (root == null) return;
        java.util.Iterator<Map.Entry<View, CoverState>> iterator = covers.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<View, CoverState> entry = iterator.next();
            View target = entry.getKey();
            if (target == null || belongsTo(target, root)) {
                if (entry.getValue().pending != null) entry.getValue().pending.cancel();
                if (target != null) { target.animate().cancel(); target.setAlpha(1f); }
                iterator.remove();
            }
        }
    }

    private static Object field(Object holder, String name) {
        try { return holder == null ? null : holder.getClass().getField(name).get(holder); }
        catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
    }

    private static Object boundModel(Object holder) {
        Object value = field(holder, "c0");
        return value != null ? value : field(holder, "I");
    }

    private static View surface(Object holder) {
        Object value = field(holder, Boolean.FALSE.equals(field(holder, "n")) ? "t" : "p");
        return value instanceof View ? (View) value : null;
    }

    // Native SurfaceView and TextureView callbacks both assign/clear VideoControlViewHolder.m.
    // A renderer View can survive while its actual output Surface is destroyed or replaced.
    private static boolean hasOutput(Object holder) {
        try { return holder != null && holder.getClass().getField("m").getType() == Surface.class; }
        catch (ReflectiveOperationException | RuntimeException ignored) { return false; }
    }

    private static Surface output(Object holder) {
        Object value = field(holder, "m");
        return value instanceof Surface ? (Surface) value : null;
    }

    private static void trace(View cover, CoverState state, String action, String detail) {
        // Local identities correlate a handoff without recording content IDs, titles or URLs.
        Log.i("CarplayTV", "transition action=" + action + " cover=" + System.identityHashCode(cover)
                + " epoch=" + state.epoch + " " + detail);
    }

    /** Listeners exist only during a pending reveal; no timer, second decoder or bitmap copy. */
    private static final class Reveal implements ViewTreeObserver.OnPreDrawListener, ViewTreeObserver.OnDrawListener, View.OnAttachStateChangeListener, Runnable {
        final WeakReference<View> cover;
        final WeakReference<Object> holder, model;
        final WeakReference<View> surface;
        final WeakReference<Surface> output;
        final CoverState state;
        final int epoch;
        final long startedNanos = System.nanoTime();
        final boolean hasModel, tracksOutput;
        final int[] previous = new int[8], current = new int[8], position = new int[2];
        ViewTreeObserver observer;
        boolean sampled, queued, canceled;
        int observerRetries, stableDraws, bufferAttempts, geometryEpoch;
        boolean bufferReady, bufferRequested;

        Reveal(View cover, CoverState state) {
            this.cover = new WeakReference<>(cover); this.state = state; this.epoch = state.epoch;
            this.holder = state.holder; this.model = state.model; this.surface = state.surface;
            this.output = state.output; this.tracksOutput = state.tracksOutput;
            this.hasModel = model.get() != null;
        }

        void start() {
            View target = cover.get(); if (target == null) { cancel(); return; }
            target.addOnAttachStateChangeListener(this);
            observe(target);
        }

        void observe(View target) {
            if (!target.isAttachedToWindow()) return; // Reacquire the live observer on attach.
            observer = target.getViewTreeObserver();
            if (observer != null && observer.isAlive()) {
                observer.addOnPreDrawListener(this);
                observer.addOnDrawListener(this);
            }
            else { observer = null; queue(target); }
            target.postInvalidateOnAnimation();
        }

        void queue(View target) { if (!queued) { queued = true; target.postOnAnimation(this); } }

        boolean valid(View target) {
            if (canceled || target == null || covers.get(target) != state || state.epoch != epoch
                    || state.pending != this || !target.isAttachedToWindow()) return false;
            Object owner = holder.get(), binding = model.get();
            if (owner != null && surface(owner) != surface.get()) return false;
            Surface liveOutput = output.get();
            if (tracksOutput && (liveOutput == null || !liveOutput.isValid() || output(owner) != liveOutput)) return false;
            return !hasModel || binding != null && owner != null && boundModel(owner) == binding;
        }

        boolean measured(View view) {
            if (view == null || !view.isAttachedToWindow() || view.getWidth() <= 0 || view.getHeight() <= 0) return false;
            for (View item = view; item != null; ) {
                if (item.isLayoutRequested()) return false;
                ViewParent parent = item.getParent(); item = parent instanceof View ? (View) parent : null;
            }
            return true;
        }

        boolean snapshot(View target) {
            View video = surface.get();
            if (!measured(target) || video != null && !measured(video)) return false;
            target.getLocationInWindow(position);
            current[0] = position[0]; current[1] = position[1]; current[2] = target.getWidth(); current[3] = target.getHeight();
            if (video == null) video = target;
            video.getLocationInWindow(position);
            current[4] = position[0]; current[5] = position[1]; current[6] = video.getWidth(); current[7] = video.getHeight();
            return true;
        }

        boolean unchanged() {
            for (int i = 0; i < current.length; i++) if (current[i] != previous[i]) return false;
            return true;
        }

        @Override public boolean onPreDraw() {
            View target = cover.get();
            if (!valid(target)) { cancel(); return true; }
            if (!snapshot(target)) { sampled = false; stableDraws = 0; return true; }
            if (!sampled || !unchanged()) {
                stableDraws = 0; bufferReady=false; geometryEpoch++;
                sampled = true;
                System.arraycopy(current, 0, previous, 0, current.length);
            }
            return true;
        }

        @Override public void onDraw() {
            // Any native pre-draw listener may cancel a traversal after our pre-draw callback.
            // Count only accepted draws. Never remove listeners during OnDraw dispatch.
            View target = cover.get();
            if (!valid(target)) {
                if (!canceled && target != null && target.isAttachedToWindow()) queue(target);
                return;
            }
            if (!sampled || !snapshot(target) || !unchanged()) {
                sampled = false; stableDraws = 0; target.postInvalidateOnAnimation(); return;
            }
            if (++stableDraws >= 2) queue(target);
            else target.postInvalidateOnAnimation();
        }

        @Override public void run() {
            queued = false;
            View target = cover.get();
            if (target != null && !target.isAttachedToWindow() && covers.get(target) == state
                    && state.epoch == epoch && state.pending == this && !canceled) return;
            if (!valid(target)) { cancel(); return; }
            if (observer == null) {
                if (observerRetries++ < 2) { observe(target); return; }
                // Android normally always supplies an alive observer for an attached view. For an
                // unavailable observer retain native first-frame behavior after bounded UI retries.
                removeCover(target, "observer_unavailable"); return;
            }
            if (!sampled || stableDraws < 2 || !snapshot(target) || !unchanged()) {
                sampled = false; stableDraws = 0; target.postInvalidateOnAnimation(); return;
            }
            if(!bufferReady(target))return;
            removeCover(target, "stable_draws_and_buffer");
        }

        boolean bufferReady(View target){
            View video=surface.get();
            if(video instanceof TextureView){
                long baseline=state.texture.get()==video?state.textureBaseline:0;
                if(textureFrame(video)>baseline)return true;
                target.postInvalidateOnAnimation();return false;
            }
            if(!(video instanceof SurfaceView)||Build.VERSION.SDK_INT<26)return true;
            if(bufferReady)return true;if(bufferRequested)return false;
            bufferRequested=true;bufferAttempts++;final int geometry=geometryEpoch;
            final Bitmap sample=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888);
            try{PixelCopy.request((SurfaceView)video,sample,result->{
                sample.recycle();bufferRequested=false;View live=cover.get();if(!valid(live))return;
                if(geometry!=geometryEpoch){live.postInvalidateOnAnimation();return;}
                if(result==PixelCopy.SUCCESS){bufferReady=true;trace(live,state,"buffer_ready","attempts="+bufferAttempts);}
                else if(result!=PixelCopy.ERROR_SOURCE_NO_DATA||bufferAttempts>=3){
                    // Unsupported/failed copy is not a permanent black/cover trap. Retain old
                    // first-frame + stable-draw fallback and report that buffer proof was unavailable.
                    bufferReady=true;trace(live,state,"buffer_fallback","result="+result+" attempts="+bufferAttempts);
                }
                if(bufferReady)queue(live);else live.postInvalidateOnAnimation();
            },new Handler(Looper.getMainLooper()));}
            catch(RuntimeException unavailable){sample.recycle();bufferRequested=false;bufferReady=true;trace(target,state,"buffer_fallback","request_unavailable");queue(target);}
            return false;
        }

        void removeCover(View target, String reason) {
            cancel(); target.setVisibility(View.GONE);
            trace(target, state, "removed", "reason=" + reason + " draws=" + stableDraws
                    + " waitMs=" + (System.nanoTime() - startedNanos) / 1000000L);
        }

        void cancel() {
            if (canceled) return; canceled = true;
            removeObserver();
            View target = cover.get();
            if (target != null) { target.removeCallbacks(this); target.removeOnAttachStateChangeListener(this); }
            if (state.pending == this) state.pending = null;
        }

        void removeObserver() {
            final ViewTreeObserver old = observer;
            observer = null;
            if (old == null || !old.isAlive()) return;
            old.removeOnPreDrawListener(this);
            try { old.removeOnDrawListener(this); }
            catch (IllegalStateException duringDraw) {
                // An external native draw listener can synchronously rebind/detach the holder.
                // A View.post can wait indefinitely after detach. Main-loop cleanup is independent
                // of whether that View ever reattaches; this creates no timer or extra thread.
                new Handler(Looper.getMainLooper()).post(() -> { if (old.isAlive()) old.removeOnDrawListener(this); });
            }
        }

        @Override public void onViewAttachedToWindow(View view) { sampled = false; stableDraws = 0; observerRetries = 0; observe(view); }
        @Override public void onViewDetachedFromWindow(View view) {
            removeObserver();
            view.removeCallbacks(this); queued = false; sampled = false; stableDraws = 0;
            // A recycled holder's showCover cancels this generation. Same binding reattachment
            // resumes the barrier, so a detached first-frame event cannot leave a permanent cover.
        }
    }

    private static boolean belongsTo(View target, View root) {
        for (View current = target; current != null; ) {
            if (current == root) return true;
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return target.getRootView() == root.getRootView();
    }
}
