package org.tv.douyin.patch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.PorterDuff;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import org.tv.douyin.patch.PlaybackHandoff;

/** Same-process Android backend. One native Exo player, source and Surface lifetime. */
final class NativeExoSlot implements PlaybackHandoff.Player, TextureView.SurfaceTextureListener {
    private static int nextTraceId;
    private final int traceId=++nextTraceId; // Activity creates slots only on the main thread.
    private final long born=android.os.SystemClock.uptimeMillis();
    private void trace(String event) {
        android.util.Log.i("TVNativeDual","slot="+traceId+" ageMs="
                +(android.os.SystemClock.uptimeMillis()-born)+" event="+event);
    }
    interface Listener {
        void ready(NativeExoSlot slot, long frame);
        void failed(NativeExoSlot slot);
        void completed(NativeExoSlot slot);
    }
    final PlaybackHandoff.Ticket ticket;
    final NativePlaybackSource source;
    final FrameLayout scene;
    final TextureView texture;
    private final ImageView ambient, poster;
    private Bitmap posterBitmap;
    private boolean ambientFromCover; // diagnostics: ambience came from the cover, not a frame
    private long decorateAt;
    private static boolean coverCaptureUnsupported;
    private final Context context;
    private final Listener listener;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Object outputIdentity=new Object();
    private final PlaybackFrameGate gate=new PlaybackFrameGate();
    private NativeExoEngine player;
    private Surface output;
    private Bitmap background;
    private boolean requested, prepared, promoted, closed, failed, pausedAtFrame;
    private int videoWidth, videoHeight;
    private long heldPosition;
    NativeExoSlot(Context context, FrameLayout container, NativePlaybackSource source, PlaybackHandoff.Ticket ticket, Listener listener) {
        this.context=context;this.source=source;this.ticket=ticket;this.listener=listener;
        scene=new FrameLayout(context);scene.setBackgroundColor(0xff101218);
        ambient=new ImageView(context);ambient.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ambient.setColorFilter(0xff666666,PorterDuff.Mode.MULTIPLY);
        scene.addView(ambient,new FrameLayout.LayoutParams(-1,-1));
        // The native cover, same geometry as the video (PlaybackLayout sizes both), under the
        // texture: covers the gap until the first decoded frame lands exactly on top of it.
        poster=new ImageView(context);poster.setScaleType(PlaybackLayout.isCrop(context)?ImageView.ScaleType.CENTER_CROP:ImageView.ScaleType.FIT_CENTER);
        scene.addView(poster,new FrameLayout.LayoutParams(-1,-1));
        texture=new TextureView(context);texture.setOpaque(false);texture.setSurfaceTextureListener(this);
        scene.addView(texture,new FrameLayout.LayoutParams(-1,-1));
        // VISIBLE and attached behind current scene, not GONE/alpha-zero. Some devices may still
        // suppress occluded updates: no fake READY; bounded timeout selects serial playback.
        container.addView(scene,0,new FrameLayout.LayoutParams(-1,-1));
        scene.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{fit();freezeIfReady();});
    }
    @Override public Object output() { return outputIdentity; }
    @Override public void prepare() { requested=true;if(texture.isAvailable())open(texture.getSurfaceTexture()); }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture surface,int w,int h) { trace("surface_available");if(requested)open(surface); }
    private void open(SurfaceTexture surface) {
        if(closed||player!=null||surface==null)return;
        try {
            output=new Surface(surface);player=new NativeExoEngine();trace("engine_"+"embedded-Exo"+"_surface_"+System.identityHashCode(output));
            source.requireCurrent();
            player.prepare(context,source,output,new NativeExoEngine.Events(){
                public void size(int w,int h){if(!closed){videoWidth=w;videoHeight=h;fit();freezeIfReady();}}
                public void frame(){if(!closed){trace("rendering_start");gate.decoded();freezeIfReady();dropPosterLater();}}
                public void prepared(){if(!closed){trace("prepared_not_frame");prepared=true;player.setVolume(0,0);if(ticket==null)player.start();freezeIfReady();}}
                public void error(int code){trace("error_"+code);failure();}
                public void ended(){if(!closed&&promoted)ui.post(()->{if(!closed)listener.completed(NativeExoSlot.this);});}
            });
        } catch(Exception error) { failure(); }
    }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) {
        if(closed||promoted)return;
        if(gate.texture(surface.getTimestamp()))freezeIfReady();
    }
    private boolean announced;
    private void freezeIfReady() {
        if(closed||promoted||!prepared||!gate.ready()||videoWidth<=0||videoHeight<=0||texture.getWidth()<=0||texture.getHeight()<=0)return;
        fit();
        if(ticket==null) {
            // Boot (non-prewarmed) playback never pauses at its first frame: a pause/resume
            // restarts the audio track and is visible as a stall right after the first frame.
            if(announced)return;announced=true;heldPosition=player.getCurrentPosition();captureDecoration();
            long frame=gate.frame();trace("boot_first_frame_"+frame);
            ui.post(()->{if(!closed&&!promoted)listener.ready(this,frame);});
            return;
        }
        try {
            player.setVolume(0,0);player.pause();pausedAtFrame=true;
            // A rendering-start callback PLUS a fresh TextureView buffer, never onPrepared.
            // Late queued buffers may still arrive after pause; publish the latest frame serial.
            heldPosition=player.getCurrentPosition();
            if(ticket!=null&&heldPosition>250){failure();return;}
            captureDecoration();
            long frame=gate.frame();
            ui.post(()->{if(!closed&&!promoted&&gate.frame()==frame){trace("held_frame_"+frame+"_positionMs_"+heldPosition);listener.ready(this,frame);}});
        } catch(RuntimeException error) { failure(); }
    }
    /** Fallback only (no native cover could be drawn): ambience from the first decoded frame.
     * Artwork is optional; retain the decoded video even if GPU readback/allocation fails. */
    private void captureDecoration() {
        if(background!=null)return;
        try {
            Bitmap captured=texture.getBitmap(32,32);
            if(captured!=null){if(!captured.isMutable())captured=captured.copy(Bitmap.Config.ARGB_8888,true);setAmbient(captured);}
        } catch(RuntimeException | OutOfMemoryError unavailable) {
            trace("decoration_unavailable");
        }
    }
    /** Blurred, stretched, darkened (colour filter) side ambience; set at once, never faded in. */
    private void setAmbient(Bitmap tiny) {
        CoverBackdrop.blur(tiny,2,2);
        android.graphics.drawable.BitmapDrawable soft=new android.graphics.drawable.BitmapDrawable(context.getResources(),tiny);
        soft.setFilterBitmap(true);
        ambient.setImageDrawable(soft);background=tiny;
    }
    /**
     * Precomputes the side ambience and, when this slot may be seen before its first decoded frame,
     * the poster, both from the native cover the page already displays (no network, no decode).
     * Called from the host's pre-draw pass, so they exist before the scene is ever shown and nothing
     * pops in later. Returns whether a poster is ready. Failed attempts retry at most every 100ms.
     */
    boolean decorate(View cover,boolean posterNeeded) {
        if(closed||coverCaptureUnsupported||!(cover instanceof ImageView))return posterBitmap!=null;
        // An ambience already on screen (e.g. from a held first frame) is never swapped mid-slide.
        boolean needAmbient=background==null,needPoster=posterNeeded&&posterBitmap==null&&!gate.ready();
        if(!needAmbient&&!needPoster)return posterBitmap!=null;
        long now=android.os.SystemClock.uptimeMillis();
        if(now-decorateAt<100)return posterBitmap!=null;
        decorateAt=now;
        ImageView image=(ImageView)cover;
        try {
            // The tiny capture doubles as the "cover loaded" probe before any full-size allocation.
            Bitmap tiny=CoverBackdrop.capture(image,32,18,Bitmap.Config.ARGB_8888);
            if(tiny==null)return posterBitmap!=null;
            if(needAmbient){setAmbient(tiny);ambientFromCover=true;trace("ambient_from_cover");}
            if(needPoster){
                int w=image.getWidth(),h=image.getHeight();
                if(w>0&&h>0){
                    float s=Math.min(1f,1920f/Math.max(w,h));
                    Bitmap p=CoverBackdrop.capture(image,Math.max(1,Math.round(w*s)),Math.max(1,Math.round(h*s)),Bitmap.Config.RGB_565);
                    if(p!=null){posterBitmap=p;poster.setImageBitmap(p);poster.setVisibility(View.VISIBLE);trace("poster_from_cover");}
                }
            }
        } catch(Throwable softwareOnly) { coverCaptureUnsupported=true;trace("cover_capture_unsupported"); }
        return posterBitmap!=null;
    }
    /** A decoded frame exists on the texture. */
    boolean hasFrame() { return !closed&&gate.ready(); }
    /** The texture shows real frames now; drop the poster once they are surely on screen. */
    private boolean posterDropScheduled;
    private void dropPosterLater() {
        if(posterDropScheduled)return;posterDropScheduled=true;
        ui.postDelayed(()->{if(!closed){poster.setImageDrawable(null);poster.setVisibility(View.GONE);posterBitmap=null;}},400);
    }
    @Override public boolean retainsFrame(long frame) {
        try {source.requireCurrent();return !closed&&!failed&&prepared&&pausedAtFrame&&gate.ready()&&gate.frame()==frame&&output!=null&&output.isValid()
                &&texture.isAvailable()&&texture.getSurfaceTexture().getTimestamp()==gate.timestamp()
                &&!player.isPlaying()&&player.getCurrentPosition()<=250;}
        catch(Exception error){return false;}
    }
    Object background() { return background; }
    long heldPosition() { return heldPosition; }
    @Override public void quiesce() { if(player!=null&&!closed){player.setVolume(0,0);if(prepared)player.pause();} }
    @Override public void setPlaying(boolean play) {
        if(closed||!prepared)throw new IllegalStateException("player not prepared");
        promoted=true;player.setVolume(0,0);if(play)player.start();else player.pause();trace(play?"start_requested":"pause_requested");
    }
    void audible(boolean value) { if(player!=null&&!closed){player.setVolume(value?1:0,value?1:0);trace(value?"volume_one_requested":"volume_zero_requested");} }
    long position(){return player==null?0:player.getCurrentPosition();}
    void seek(int delta) { try{if(prepared&&!closed)player.seekTo(Math.max(0,Math.min(player.getDuration(),player.getCurrentPosition()+delta)));}catch(RuntimeException error){failure();} }
    private boolean stopping;
    /** Terminal and silent at once; decoder teardown runs on Exo's playback thread (stop), and the
     * cheap final release follows shortly, so a switch never freezes the new first frame on the
     * UI thread waiting for the old codec. released() stays false until the final release. */
    @Override public void release() {
        if(stopping)return;
        closed=true;stopping=true;gate.close();ui.removeCallbacksAndMessages(null);
        texture.setSurfaceTextureListener(null);
        if(player!=null){
            try{player.setVolume(0,0);}catch(RuntimeException ignored){}
            try{player.stop();}catch(RuntimeException ignored){}
        }
        scene.setVisibility(View.INVISIBLE);
        trace("stopping");
        ui.postDelayed(this::finalRelease,250);
    }
    private void finalRelease() {
        try{if(player!=null){player.release();player=null;}}catch(RuntimeException failure){player=null;}
        if(output!=null){output.release();output=null;}
        ambient.setImageDrawable(null);poster.setImageDrawable(null);posterBitmap=null;
        if(scene.getParent() instanceof FrameLayout)((FrameLayout)scene.getParent()).removeView(scene);
        // Let GC reclaim the tiny bitmap: RenderThread may still hold the previous display list.
        background=null;
        trace("released");
    }
    boolean released() { return closed&&player==null&&output==null; }
    private void failure() { if(closed||failed)return;failed=true;ui.post(()->{if(!closed)listener.failed(this);}); }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) { trace("surface_destroyed");if(!closed)failure();return true; }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface,int w,int h) { fit();freezeIfReady(); }
    private boolean fittedCrop;
    /** Re-applies the user's "完整画面 / 铺满裁切" preference without touching the decoder. */
    void refit() { if(!closed&&PlaybackLayout.isCrop(context)!=fittedCrop)fit(); }
    private void fitPoster() { poster.setScaleType(fittedCrop?ImageView.ScaleType.CENTER_CROP:ImageView.ScaleType.FIT_CENTER); }
    int videoWidth() { return videoWidth; }
    int videoHeight() { return videoHeight; }
    long duration() { try{return player==null||closed?0:player.getDuration();}catch(RuntimeException error){return 0;} }
    boolean prepared() { return prepared&&!closed&&!failed; }
    /** A prewarmed slot holding its decoded first frame (paused, silent), ready to slide in. */
    boolean holdingFrame() { return !closed&&!failed&&pausedAtFrame&&!promoted; }
    void seekTo(long position) { try{if(prepared&&!closed){long d=player.getDuration();player.seekTo(Math.max(0,d>0?Math.min(d,position):position));}}catch(RuntimeException error){failure();} }
    private void fit() {
        int w=texture.getWidth(),h=texture.getHeight();if(w<=0||h<=0||videoWidth<=0||videoHeight<=0)return;
        fittedCrop=PlaybackLayout.isCrop(context);
        float scale=fittedCrop?Math.max(w/(float)videoWidth,h/(float)videoHeight):Math.min(w/(float)videoWidth,h/(float)videoHeight);
        Matrix matrix=new Matrix();matrix.setScale(videoWidth*scale/w,videoHeight*scale/h,w/2f,h/2f);texture.setTransform(matrix);
        fitPoster();
    }
}
