package org.tv.douyin.patch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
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
        /** Decoder, output and scene are gone (final release); a new slot may be opened now. */
        void released(NativeExoSlot slot);
    }
    final PlaybackHandoff.Ticket ticket;
    final NativePlaybackSource source;
    final FrameLayout scene;
    final TextureView texture;
    private final AmbientLayer ambient;
    private boolean parked;
    private boolean ambientFromCover; // diagnostics: ambience came from the cover, not a frame
    /** The texture transform reflects the real decoded geometry (never a default stretch). */
    private boolean fitted;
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
        // The scene sits ABOVE the native page: an opaque side ambience with a hole where the video
        // is (the native cover shows through it until our first frame lands on top), then the video.
        scene=new FrameLayout(context);
        ambient=new AmbientLayer(context);
        scene.addView(ambient,new FrameLayout.LayoutParams(-1,-1));
        texture=new TextureView(context);texture.setOpaque(false);texture.setSurfaceTextureListener(this);
        // Until the decoded size is known the buffer is drawn at zero size: a frame can latch (the
        // view is still drawn) but can never be seen stretched to the full page.
        Matrix none=new Matrix();none.setScale(0f,0f);texture.setTransform(none);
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
                public void frame(){if(!closed){trace("rendering_start");gate.decoded();freezeIfReady();}}
                public void prepared(){if(!closed){trace("prepared_not_frame");prepared=true;player.setVolume(0,0);if(ticket==null||bootMode)player.start();freezeIfReady();}}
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
        if(ticket==null||bootMode) {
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
        ambient.setBitmap(tiny);background=tiny;
    }
    /**
     * Precomputes the side ambience from the native cover the page already displays (no network,
     * no decode), from the host's pre-draw pass, so it exists before the scene is ever seen and
     * never pops in later. An ambience already shown (e.g. from a held first frame) is never
     * swapped. Failed attempts (cover not loaded yet) retry at most every 100ms.
     */
    void decorate(View cover) {
        if(closed||coverCaptureUnsupported||background!=null||!(cover instanceof ImageView))return;
        long now=android.os.SystemClock.uptimeMillis();
        if(now-decorateAt<100)return;
        decorateAt=now;
        try {
            Bitmap tiny=CoverBackdrop.capture((ImageView)cover,32,18,Bitmap.Config.ARGB_8888);
            if(tiny!=null){setAmbient(tiny);ambientFromCover=true;trace("ambient_from_cover");}
        } catch(Throwable softwareOnly) { coverCaptureUnsupported=true;trace("cover_capture_unsupported"); }
    }
    /**
     * A prewarming slot whose page is not laid out sits under the foreground at y=0: still drawn
     * (its TextureView must latch the first frame) but invisible, so nothing of it can show through
     * the foreground's hole. Never used for the foreground itself.
     */
    void park(boolean value) {
        if(closed||parked==value)return;
        parked=value;
        ambient.setVisibility(value?View.INVISIBLE:View.VISIBLE);
        if(value){Matrix none=new Matrix();none.setScale(0f,0f);texture.setTransform(none);}
        else if(fitted)fit();
    }
    /** Where the native cover is on the page (page coordinates); the hole until the real video
     * geometry is known. Null: unknown (the scene then stays transparent before its first frame). */
    void coverHole(android.graphics.Rect cover) { ambient.setCover(cover); }
    /** The video can really be seen: real geometry applied and a decoded frame latched. */
    boolean hasFrame() { return !closed&&fitted&&gate.ready(); }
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
    private boolean bootMode;
    /**
     * The coordinator handed this still-preparing prewarm slot over for an explicit switch: from now
     * on it behaves like a boot slot — no pause at its first frame, playback (silent until the host
     * grants audio) starts as soon as it is prepared, and its first frame is announced as ready.
     */
    void becomeBoot() {
        if(closed||bootMode)return;
        bootMode=true;trace("prewarm_to_boot");
        if(pausedAtFrame){final long frame=gate.frame();ui.post(()->{if(!closed&&!promoted)listener.ready(this,frame);});return;}
        if(prepared&&player!=null)player.start();
        freezeIfReady();
    }
    private void finalRelease() {
        try{if(player!=null){player.release();player=null;}}catch(RuntimeException failure){player=null;}
        if(output!=null){output.release();output=null;}
        ambient.setBitmap(null);
        if(scene.getParent() instanceof FrameLayout)((FrameLayout)scene.getParent()).removeView(scene);
        // Let GC reclaim the tiny bitmap: RenderThread may still hold the previous display list.
        background=null;
        trace("released");
        listener.released(this);
    }
    boolean released() { return closed&&player==null&&output==null; }
    private void failure() { if(closed||failed)return;failed=true;ui.post(()->{if(!closed)listener.failed(this);}); }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) { trace("surface_destroyed");if(!closed)failure();return true; }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface,int w,int h) { fit();freezeIfReady(); }
    private boolean fittedCrop;
    /** Re-applies the user's "完整画面 / 铺满裁切" preference without touching the decoder. */
    void refit() { if(!closed&&PlaybackLayout.isCrop(context)!=fittedCrop)fit(); }
    int videoWidth() { return videoWidth; }
    int videoHeight() { return videoHeight; }
    private int fpsCount=-1;private long fpsAt;private float fpsMeasured=-1;
    /** Player stats plus the frames actually rendered per second, measured over >= 1 s (main thread). */
    NativeExoEngine.Stats stats(){
        NativeExoEngine engine=player;if(closed||engine==null)return null;
        NativeExoEngine.Stats s;try{s=engine.stats();}catch(RuntimeException unavailable){return null;}
        if(s==null||s.rendered<0)return s;
        long now=android.os.SystemClock.uptimeMillis();
        if(fpsCount<0||s.rendered<fpsCount){fpsCount=s.rendered;fpsAt=now;}
        else if(now-fpsAt>=1000){fpsMeasured=(s.rendered-fpsCount)*1000f/(now-fpsAt);fpsCount=s.rendered;fpsAt=now;}
        return s;
    }
    /** Last measured render rate; -1 until a full second has been observed. */
    float measuredFps(){return fpsMeasured;}
    long duration() { try{return player==null||closed?0:player.getDuration();}catch(RuntimeException error){return 0;} }
    boolean prepared() { return prepared&&!closed&&!failed; }
    /** A prewarmed slot holding its decoded first frame (paused, silent), ready to slide in. */
    boolean holdingFrame() { return !closed&&!failed&&pausedAtFrame&&!promoted; }
    void seekTo(long position) { try{if(prepared&&!closed){long d=player.getDuration();player.seekTo(Math.max(0,d>0?Math.min(d,position):position));}}catch(RuntimeException error){failure();} }
    private void fit() {
        int w=texture.getWidth(),h=texture.getHeight();if(w<=0||h<=0||videoWidth<=0||videoHeight<=0)return;
        fittedCrop=PlaybackLayout.isCrop(context);
        float scale=fittedCrop?Math.max(w/(float)videoWidth,h/(float)videoHeight):Math.min(w/(float)videoWidth,h/(float)videoHeight);
        Matrix matrix=new Matrix();matrix.setScale(videoWidth*scale/w,videoHeight*scale/h,w/2f,h/2f);
        if(parked){Matrix none=new Matrix();none.setScale(0f,0f);texture.setTransform(none);}else texture.setTransform(matrix);
        float vw=videoWidth*scale,vh=videoHeight*scale;
        ambient.setVideo((w-vw)/2f,(h-vh)/2f,(w+vw)/2f,(h+vh)/2f);
        fitted=true;
    }

    /**
     * Opaque side ambience (blurred cover, darkened; dark fill until it exists) with a hole: the
     * video rectangle once the decoded geometry is known, otherwise the native cover's rectangle.
     * Before either is known it draws nothing, so the native page (cover) stays visible. The hole is
     * inset by a pixel so the video always overlaps the ambience edge (no seam).
     */
    private static final class AmbientLayer extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG|android.graphics.Paint.DITHER_FLAG);
        private final android.graphics.Rect src=new android.graphics.Rect();
        private final android.graphics.RectF video=new android.graphics.RectF(),cover=new android.graphics.RectF(),hole=new android.graphics.RectF();
        private Bitmap bitmap;private boolean hasVideo,hasCover;
        AmbientLayer(Context c){super(c);paint.setColorFilter(new android.graphics.PorterDuffColorFilter(0xff666666,PorterDuff.Mode.MULTIPLY));setWillNotDraw(false);}
        void setBitmap(Bitmap b){bitmap=b;invalidate();}
        void setVideo(float l,float t,float r,float b){if(!hasVideo||video.left!=l||video.top!=t||video.right!=r||video.bottom!=b){video.set(l,t,r,b);hasVideo=true;invalidate();}}
        void setCover(android.graphics.Rect r){
            if(r==null){if(hasCover){hasCover=false;invalidate();}return;}
            if(!hasCover||cover.left!=r.left||cover.top!=r.top||cover.right!=r.right||cover.bottom!=r.bottom){cover.set(r);hasCover=true;invalidate();}
        }
        @Override protected void onDraw(Canvas canvas){
            if(!hasVideo&&!hasCover)return;
            hole.set(hasVideo?video:cover);hole.inset(1,1);
            int w=getWidth(),h=getHeight(),save=canvas.save();
            if(android.os.Build.VERSION.SDK_INT>=26)canvas.clipOutRect(hole);else canvas.clipRect(hole,android.graphics.Region.Op.DIFFERENCE);
            if(bitmap!=null&&!bitmap.isRecycled()){
                int bw=bitmap.getWidth(),bh=bitmap.getHeight();float scale=Math.max(w/(float)bw,h/(float)bh);
                int cw=Math.round(w/scale),ch=Math.round(h/scale);src.set((bw-cw)/2,(bh-ch)/2,(bw+cw)/2,(bh+ch)/2);
                canvas.drawBitmap(bitmap,src,new android.graphics.Rect(0,0,w,h),paint);
            } else canvas.drawColor(0xff101218);
            canvas.restoreToCount(save);
        }
    }
}
