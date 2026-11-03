package org.tv.douyin.harness;

import android.app.Activity;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashSet;
import java.util.Set;
import org.tv.douyin.patch.*;

/**
 * Real Android drawing/media/keys, explicitly not the original car APK or its online services.
 * v5: only the production playback-presentation classes (TransitionPolicy cover barrier,
 * PlaybackLayout fit, AspectSizing) are exercised; the pre-v5 TV chrome this harness used to host
 * was deleted with the v5 redesign and v5 layers need the real TvControls host, which this
 * standalone APK does not have. Keys follow the v5 fullscreen table: ↑↓ switch, ←→ ±10 s, OK pause.
 */
public final class HarnessActivity extends Activity {
  public static HarnessActivity active;
  public boolean paused;
  private final Handler ui=new Handler(Looper.getMainLooper());
  private final Set<Integer> consumed=new HashSet<>();
  private FrameLayout root,scene,card;
  private HarnessPager pager;
  private View video;
  private Cover cover;
  private FrameHolder holder;
  private Surface output;
  private MediaPlayer player;
  private TextView status,hud;
  private int index,generation,mode,resumePosition,seekCalls;
  private boolean useTexture=true,autoNext,started,finished,resumed,swapOnFirstFrame;
  private long requestAt,firstFrameAt;
  private int preDraws,firstFrameDraws,acceptedDraws,acceptedAtFirstFrame;
  private boolean blockNextFirstFrame,drawBlocked,replaceOutputOnFirstFrame,destroySurfaceOnFirstFrame;
  private ViewTreeObserver.OnPreDrawListener drawBlocker;
  public static final class Event {public Object d;Event(Object value){d=value;}}
  public static final class FrameHolder {
    public View mCoverView,p,t;
    public Surface m;
    public boolean n;
    public Object c0;
  }
  public final class HarnessPager extends FrameLayout {
    HarnessPager(){super(HarnessActivity.this);}
    /** Fixture pager delegates into real platform animation, not the shipped ViewPager2. */
    public void f(int next,boolean animated){playIndex(next,animated);}
  }
  public static void trace(String text){Log.i("TVHarness",SystemClock.uptimeMillis()+" "+text);}
  public String videoKey(){return "local-"+index+"-"+generation;}
  public long playbackSession(){return generation;}
  public int position(){try{return player!=null&&started?player.getCurrentPosition():0;}catch(IllegalStateException e){return 0;}}
  public int duration(){try{return player!=null&&started?player.getDuration():0;}catch(IllegalStateException e){return 0;}}
  private int px(int value){return TvTheme.px(this,value);}
  private boolean portrait(){return mode==2||mode==0&&(index%2!=0);}

  @Override public void onCreate(Bundle saved){
    super.onCreate(saved);active=this;getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    getWindow().getDecorView().setSystemUiVisibility(5894);
    useTexture=!"surface".equals(getIntent().getStringExtra("surface"));
    root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);setContentView(root);
    scene=new FrameLayout(this);scene.setId(0x7f0a0776); // native content container ahs, as in the car approot.addView(scene,new FrameLayout.LayoutParams(-1,-1));
    pager=new HarnessPager();scene.addView(pager,new FrameLayout.LayoutParams(-1,-1));
    card=new FrameLayout(this);card.setClipChildren(true);pager.addView(card,new FrameLayout.LayoutParams(-1,-1));
    cover=new Cover();card.addView(cover,new FrameLayout.LayoutParams(-1,-1));
    holder=new FrameHolder();holder.mCoverView=cover;
    root.getViewTreeObserver().addOnPreDrawListener(()->{preDraws++;return true;});
    root.getViewTreeObserver().addOnDrawListener(()->acceptedDraws++);
    createOverlays();createSurface();
    root.post(()->{trace("launch viewport="+root.getWidth()+"x"+root.getHeight()+" backend="+(useTexture?"TextureView":"SurfaceView")+" scope=independent_harness");playIndex(0,false);consumeCommand(getIntent());});
    ui.post(tick);
  }
  @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);consumeCommand(intent);}
  private void consumeCommand(Intent intent){String value=intent.getStringExtra("command");intent.removeExtra("command");command(value);}
  private void command(String command){
    if(command==null)return;trace("command="+command);
    if("next".equals(command))remote(KeyEvent.KEYCODE_DPAD_DOWN);
    else if("stale-zoom-next".equals(command)){video.setScaleX(2f);video.setScaleY(2f);video.setTranslationX(180);video.setTranslationY(90);if(video instanceof TextureView){android.graphics.Matrix transform=new android.graphics.Matrix();transform.setScale(2f,2f);((TextureView)video).setTransform(transform);}playIndex(index+1,false);}
    else if("previous".equals(command))remote(KeyEvent.KEYCODE_DPAD_UP);
    else if("block-first-frame".equals(command)){blockNextFirstFrame=true;playIndex(index+1,false);}
    else if("unblock-draw".equals(command)){drawBlocked=false;if(drawBlocker!=null){root.getViewTreeObserver().removeOnPreDrawListener(drawBlocker);drawBlocker=null;}root.postInvalidateOnAnimation();trace("barrier_unblocked accepted_since_first="+(acceptedDraws-acceptedAtFirstFrame));}
    else if("replace-output-first-frame".equals(command)){if(!(video instanceof TextureView))throw new IllegalStateException("Texture required");replaceOutputOnFirstFrame=true;playIndex(index+1,false);}
    else if("destroy-surface-first-frame".equals(command)){if(!(video instanceof SurfaceView))throw new IllegalStateException("SurfaceView required");destroySurfaceOnFirstFrame=true;playIndex(index+1,false);}
    else if("recover-output".equals(command)){if(video instanceof SurfaceView)video.setVisibility(View.VISIBLE);else prepare();}
    else if("swap-first-frame".equals(command)){swapOnFirstFrame=true;playIndex(index+1,false);}
    else if("surface".equals(command)||"texture".equals(command)){useTexture="texture".equals(command);createSurface();playIndex(index,false);}
    else if("auto".equals(command)){autoNext=!autoNext;trace("auto_next="+autoNext);}
    else if("recreate".equals(command))recreate();
    else if("stress".equals(command)){for(int i=1;i<=5;i++){final int step=i;ui.postDelayed(()->{if(!finished){playIndex(step,true);}},i*120L);}}
    else if("snapshot".equals(command)){report();auditState("snapshot");}
  }
  private void createSurface(){
    releasePlayer();holder.m=null;if(video!=null)card.removeView(video);if(output!=null){output.release();output=null;}
    if(useTexture){
      TextureView texture=new TextureView(this);video=texture;holder.n=false;holder.t=texture;holder.p=null;
      texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
        public void onSurfaceTextureAvailable(SurfaceTexture st,int w,int h){output=new Surface(st);holder.m=output;trace("surface_available texture "+w+"x"+h);prepare();}
        public void onSurfaceTextureSizeChanged(SurfaceTexture st,int w,int h){trace("surface_size texture "+w+"x"+h);}
        public boolean onSurfaceTextureDestroyed(SurfaceTexture st){resumePosition=position();trace("surface_destroyed texture resume_position="+resumePosition);releasePlayer();if(output!=null){output.release();output=null;}holder.m=null;return true;}
        public void onSurfaceTextureUpdated(SurfaceTexture st){TransitionPolicy.onTextureUpdated(video);}
      });
    }else{
      SurfaceView surface=new SurfaceView(this);video=surface;holder.n=true;holder.p=surface;holder.t=null;
      surface.getHolder().addCallback(new SurfaceHolder.Callback(){
        public void surfaceCreated(SurfaceHolder sh){output=sh.getSurface();holder.m=output;trace("surface_available SurfaceView");prepare();}
        public void surfaceChanged(SurfaceHolder sh,int format,int w,int h){trace("surface_size SurfaceView "+w+"x"+h);}
        public void surfaceDestroyed(SurfaceHolder sh){resumePosition=position();trace("surface_destroyed SurfaceView resume_position="+resumePosition);releasePlayer();output=null;holder.m=null;}
      });
    }
    card.addView(video,0,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
  }
  private void playIndex(int next,boolean animated){
    if(finished)return;
    int direction=next>=index?1:-1;index=Math.max(0,next);generation++;requestAt=SystemClock.uptimeMillis();firstFrameAt=0;paused=false;resumePosition=0;
    holder.c0=new Object();TransitionPolicy.showCover(cover);cover.invalidate();
    PlaybackLayout.resize(video,portrait()?1080:1920,portrait()?1920:1080);
    card.animate().cancel();card.setTranslationY(animated?direction*root.getHeight():0);
    if(animated)card.animate().translationY(0).setDuration(220).start();
    trace("bind generation="+generation+" index="+index+" asset="+(portrait()?"portrait":"landscape")+" animated="+animated);
    prepare();report();
  }
  private void prepare(){
    if(finished||output==null||!output.isValid()||holder.c0==null)return;
    releasePlayer();final int token=generation;final MediaPlayer media=new MediaPlayer();player=media;
    if(resumePosition>0){TransitionPolicy.showCover(cover);firstFrameAt=0;trace("surface_resume_prepare position="+resumePosition);}
    try{
      AssetFileDescriptor file=getAssets().openFd("samples/"+(portrait()?"portrait":"landscape")+"-1080.mp4");
      media.setDataSource(file.getFileDescriptor(),file.getStartOffset(),file.getLength());file.close();media.setSurface(output);
      media.setOnVideoSizeChangedListener((m,w,h)->{if(player==media&&token==generation){PlaybackLayout.resize(video,w,h);trace("decoded_size generation="+token+" size="+w+"x"+h);}});
      media.setOnPreparedListener(m->{if(player!=media||token!=generation)return;started=true;boolean held=TransitionPolicy.keepCoverUntilFirstFrame(holder,new Event(new f.b.a.a.a.q0.e.n1.r()));trace("prepared generation="+token+" cover_held="+held);if(resumePosition>0){int position=resumePosition;resumePosition=0;m.setOnSeekCompleteListener(done->{if(player==media&&token==generation){done.setOnSeekCompleteListener(null);trace("surface_resume_seek_complete position="+position());if(resumed)done.start();}});m.seekTo(position,MediaPlayer.SEEK_CLOSEST);}else if(resumed)m.start();});
      media.setOnInfoListener((m,what,extra)->{
        if(what==MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START&&player==media&&token==generation){firstFrameAt=SystemClock.uptimeMillis();firstFrameDraws=preDraws;acceptedAtFirstFrame=acceptedDraws;if(blockNextFirstFrame){blockNextFirstFrame=false;drawBlocked=true;drawBlocker=()->!drawBlocked;root.getViewTreeObserver().addOnPreDrawListener(drawBlocker);trace("barrier_blocked generation="+generation);}trace("native_first_frame generation="+token+" startup_ms="+(firstFrameAt-requestAt));TransitionPolicy.keepCoverUntilFirstFrame(holder,new Event(new f.b.a.a.a.q0.e.n1.i()));TransitionPolicy.hideCover(cover);if(paused)m.pause();report();if(replaceOutputOnFirstFrame){replaceOutputOnFirstFrame=false;releasePlayer();Surface old=output;output=new Surface(((TextureView)video).getSurfaceTexture());holder.m=output;old.release();trace("output_replaced same_view=true view="+System.identityHashCode(video)+" old_valid="+old.isValid()+" new_valid="+output.isValid());}if(destroySurfaceOnFirstFrame){destroySurfaceOnFirstFrame=false;video.setVisibility(View.INVISIBLE);trace("output_destroy_requested same_view=true view="+System.identityHashCode(video));}if(swapOnFirstFrame){swapOnFirstFrame=false;trace("swap_same_binding_during_pending_reveal generation="+generation);useTexture=!useTexture;createSurface();}}return false;
      });
      media.setOnCompletionListener(m->{if(player!=media||token!=generation)return;trace("completion generation="+token);if(autoNext)TransitionPolicy.movePager(pager,index+1);else if(!paused){m.seekTo(0);m.start();}});
      media.setOnErrorListener((m,what,extra)->{trace("MEDIA_ERROR generation="+token+" what="+what+" extra="+extra);return true;});
      media.prepareAsync();
    }catch(Exception error){trace("PREPARE_ERROR "+error);}
  }
  private void releasePlayer(){started=false;MediaPlayer previous=player;player=null;if(previous!=null){try{previous.reset();previous.release();}catch(RuntimeException ignored){}}}
  private void toggle(){paused=!paused;if(player!=null&&started){if(paused)player.pause();else{player.start();if(!TransitionPolicy.keepCoverUntilFirstFrame(holder,new Event(new f.b.a.a.a.q0.e.n1.p())))TransitionPolicy.hideCover(cover);}}trace("pause="+paused+" generation="+generation);report();}
  private void seek(int milliseconds){if(player!=null&&started){seekCalls++;player.seekTo(Math.max(0,Math.min(duration()-1,position()+milliseconds)));trace("seek delta_ms="+milliseconds);}report();}

  private void createOverlays(){
    status=TvTheme.text(this,"",22,TvTheme.TEXT);status.setPadding(px(24),px(18),px(24),px(18));status.setBackgroundColor(0x99070b12);root.addView(status,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT));
    hud=TvTheme.text(this,"",24,TvTheme.TEXT);hud.setPadding(20,18,20,18);hud.setBackgroundColor(0xbb10151f);FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);hp.setMargins(0,px(90),px(24),0);root.addView(hud,hp);hud.setVisibility(View.GONE);
    PlaybackLayout.setFullscreen(true);
  }
  private void remote(int key){dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));}
  @Override public boolean dispatchKeyEvent(KeyEvent event){
    int key=event.getKeyCode();if(event.getAction()==KeyEvent.ACTION_UP&&consumed.remove(key))return true;
    if(event.getAction()!=KeyEvent.ACTION_DOWN)return super.dispatchKeyEvent(event);
    if(key!=19&&key!=20&&key!=21&&key!=22&&key!=23&&key!=66)return super.dispatchKeyEvent(event);
    consumed.add(key);if(event.getRepeatCount()!=0)return true;trace("remote key="+key+" layer=video");
    if(key==19||key==20)TransitionPolicy.movePager(pager,index+(key==20?1:-1));else if(key==21||key==22)seek(key==22?10000:-10000);else toggle();return true;
  }
  private final Runnable tick=new Runnable(){public void run(){if(finished)return;report();ui.postDelayed(this,250);}};
  private void auditState(String label){trace("audit_state "+label+" draw_blocked="+drawBlocked+" accepted_since_first="+(acceptedDraws-acceptedAtFirstFrame)+" output_valid="+(holder.m!=null&&holder.m.isValid())+" backend="+(useTexture?"texture":"surface")+" scene_scale="+scene.getScaleX()+","+scene.getScaleY()+" scene_translation="+scene.getTranslationX()+","+scene.getTranslationY()+" video_scale="+video.getScaleX()+","+video.getScaleY()+" video_size="+video.getWidth()+"x"+video.getHeight()+" video_rotation="+video.getRotation()+" cover="+cover.getVisibility()+" paused="+paused+" position="+position()+" duration="+duration());}
  private void report(){if(status==null)return;status.setText("独立测试 APK · 不是完整抖音\n真实 Android MediaPlayer / "+(useTexture?"TextureView":"SurfaceView")+"  ·  素材 "+index+" / "+(portrait()?"1080×1920":"1920×1080")+"\n上下换片 · 左右快进快退 10 秒 · 确定暂停 · 返回退出");hud.setVisibility(paused?View.VISIBLE:View.GONE);hud.setText((portrait()?"1080 × 1920":"1920 × 1080")+" · 30 fps\n本地 H.264 测试素材 · 非在线清晰度\n"+(paused?"已暂停":"播放中")+"  "+position()+" / "+duration()+" ms");}
  @Override protected void onPause(){super.onPause();resumed=false;if(player!=null&&started){try{player.pause();}catch(RuntimeException ignored){}}trace("activity_pause user_paused="+paused);}
  @Override protected void onResume(){super.onResume();resumed=true;if(player!=null&&started&&(!paused||firstFrameAt==0)){try{player.start();}catch(RuntimeException ignored){}}trace("activity_resume user_paused="+paused);}
  @Override protected void onDestroy(){finished=true;ui.removeCallbacksAndMessages(null);TransitionPolicy.releaseRoot(root);PlaybackLayout.releaseRoot(root);TvTheme.releaseRoot(root);releasePlayer();if(useTexture&&output!=null)output.release();output=null;if(active==this)active=null;trace("activity_destroy cleanup_complete");super.onDestroy();}

  private final class Cover extends View {
    private final Paint paint=new Paint();
    Cover(){super(HarnessActivity.this);setWillNotDraw(false);}
    @Override public void setVisibility(int value){int old=getVisibility();super.setVisibility(value);if(value==View.GONE&&old!=View.GONE)trace("cover_reveal generation="+generation+" after_first_frame_ms="+(firstFrameAt==0?-1:SystemClock.uptimeMillis()-firstFrameAt)+" predraws="+(preDraws-firstFrameDraws)+" accepted_draws="+(acceptedDraws-acceptedAtFirstFrame)+" alpha="+getAlpha());}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.drawColor(Color.BLACK);int sw=portrait()?1080:1920,sh=portrait()?1920:1080;int[] size=AspectSizing.size(sw,sh,getWidth(),getHeight(),false);float left=(getWidth()-size[0])/2f,top=(getHeight()-size[1])/2f;int[] colors={0xff26374f,0xff397a9d,0xff76b3ac,0xffd5c58b,0xffce7968,0xff746286};for(int i=0;i<6;i++){paint.setColor(colors[i]);canvas.drawRect(left+size[0]*i/6f,top,left+size[0]*(i+1)/6f,top+size[1],paint);}paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(8);canvas.drawRect(left+4,top+4,left+size[0]-4,top+size[1]-4,paint);paint.setStyle(Paint.Style.FILL);paint.setTextSize(px(30));canvas.drawText("预览封面 · 等待真实视频首帧",left+px(24),top+px(60),paint);}
  }
}
