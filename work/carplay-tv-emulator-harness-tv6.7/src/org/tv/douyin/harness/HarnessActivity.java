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

/** Real Android drawing/media/keys, explicitly not the original car APK or its online services. */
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
  private PlayerBar bar;
  private CommentDrawer comments;
  private ExitConfirmation exit;
  private FrameLayout social;
  private NavViewport navViewport;
  private LinearLayout nav;
  private TextView status,hud;
  private int index,generation,navFocus,commentReturn,mode,quality=1080,resumePosition,seekCalls;
  private boolean useTexture=true,navShown,autoNext,clean,liked,favorited,started,finished,resumed,swapOnFirstFrame;
  private long requestAt,firstFrameAt;
  private int preDraws,firstFrameDraws,acceptedDraws,acceptedAtFirstFrame;
  private boolean blockNextFirstFrame,drawBlocked,replaceOutputOnFirstFrame,destroySurfaceOnFirstFrame;
  private ViewTreeObserver.OnPreDrawListener drawBlocker;
  private String commentVideo="";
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
    scene=new FrameLayout(this);scene.setId(NavViewport.CONTENT_ID);root.addView(scene,new FrameLayout.LayoutParams(-1,-1));
    pager=new HarnessPager();scene.addView(pager,new FrameLayout.LayoutParams(-1,-1));
    card=new FrameLayout(this);card.setClipChildren(true);pager.addView(card,new FrameLayout.LayoutParams(-1,-1));
    cover=new Cover();card.addView(cover,new FrameLayout.LayoutParams(-1,-1));
    holder=new FrameHolder();holder.mCoverView=cover;
    root.getViewTreeObserver().addOnPreDrawListener(()->{preDraws++;return true;});
    root.getViewTreeObserver().addOnDrawListener(()->acceptedDraws++);
    navViewport=new NavViewport(this,root);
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
    else if("menu".equals(command))remote(KeyEvent.KEYCODE_MENU);
    else if("back".equals(command))remote(KeyEvent.KEYCODE_BACK);
    else if("comments".equals(command))openComments();
    else if("exit".equals(command))exit.show();
    else if("touch-gesture-audit".equals(command))touchGestureAudit();
    else if("release-comments".equals(command)){comments.release();trace("comments_released bar="+bar.isRemoteFocused()+" scale="+scene.getScaleX());}
    else if("block-first-frame".equals(command)){blockNextFirstFrame=true;playIndex(index+1,false);}
    else if("unblock-draw".equals(command)){drawBlocked=false;if(drawBlocker!=null){root.getViewTreeObserver().removeOnPreDrawListener(drawBlocker);drawBlocker=null;}root.postInvalidateOnAnimation();trace("barrier_unblocked accepted_since_first="+(acceptedDraws-acceptedAtFirstFrame));}
    else if("replace-output-first-frame".equals(command)){if(!(video instanceof TextureView))throw new IllegalStateException("Texture required");replaceOutputOnFirstFrame=true;playIndex(index+1,false);}
    else if("destroy-surface-first-frame".equals(command)){if(!(video instanceof SurfaceView))throw new IllegalStateException("SurfaceView required");destroySurfaceOnFirstFrame=true;playIndex(index+1,false);}
    else if("recover-output".equals(command)){if(video instanceof SurfaceView)video.setVisibility(View.VISIBLE);else prepare();}
    else if("swap-first-frame".equals(command)){swapOnFirstFrame=true;playIndex(index+1,false);}
    else if("viewport-stress".equals(command)){for(int i=0;i<20;i++){final int step=i;ui.postDelayed(()->{if(!finished){if(step%2==0)showNav();else hideNav();trace("viewport_stress step="+step+" scale="+scene.getScaleX());}},i*80L);}ui.postDelayed(()->auditState("viewport_stress_settled"),1950);}
    else if("drawer-stress".equals(command)){for(int i=0;i<12;i++){final int step=i;ui.postDelayed(()->{if(!finished){if(step%2==0){comments.finishViewport();openComments();}else comments.close();trace("drawer_stress step="+step+" open="+comments.isOpen());}},i*250L);}ui.postDelayed(()->auditState("drawer_stress_settled"),3400);}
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
    if(comments!=null&&comments.isOpen()){commentReturn=0;comments.close();comments.finishViewport();}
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
      media.setOnCompletionListener(m->{if(player!=media||token!=generation)return;trace("completion generation="+token);if(autoNext&&!navShown&&!bar.isRemoteFocused()&&!comments.isOpen())TransitionPolicy.movePager(pager,index+1);else if(!paused){m.seekTo(0);m.start();}});
      media.setOnErrorListener((m,what,extra)->{trace("MEDIA_ERROR generation="+token+" what="+what+" extra="+extra);return true;});
      media.prepareAsync();
    }catch(Exception error){trace("PREPARE_ERROR "+error);}
  }
  private void releasePlayer(){started=false;MediaPlayer previous=player;player=null;if(previous!=null){try{previous.reset();previous.release();}catch(RuntimeException ignored){}}}
  private void toggle(){paused=!paused;if(player!=null&&started){if(paused)player.pause();else{player.start();if(!TransitionPolicy.keepCoverUntilFirstFrame(holder,new Event(new f.b.a.a.a.q0.e.n1.p())))TransitionPolicy.hideCover(cover);}}trace("pause="+paused+" generation="+generation);report();}
  private void seek(int milliseconds){if(player!=null&&started){seekCalls++;player.seekTo(Math.max(0,Math.min(duration()-1,position()+milliseconds)));trace("seek delta_ms="+milliseconds);}report();}
  private View progressView(View view){if("视频进度".contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View result=progressView(group.getChildAt(i));if(result!=null)return result;}}return null;}
  private void touch(View target,long downTime,int action){MotionEvent event=MotionEvent.obtain(downTime,SystemClock.uptimeMillis(),action,target.getWidth()*.4f,target.getHeight()*.5f,0);target.dispatchTouchEvent(event);event.recycle();}
  private void touchGestureAudit(){
    openMenu();ui.postDelayed(()->{
      View target=progressView(bar);if(target==null){trace("TOUCH_AUDIT_ERROR no_progress");return;}
      int before=seekCalls;long stamp=SystemClock.uptimeMillis();touch(target,stamp,MotionEvent.ACTION_DOWN);touch(target,stamp,MotionEvent.ACTION_UP);
      trace("touch_audit normal_seek_delta="+(seekCalls-before));
      before=seekCalls;stamp=SystemClock.uptimeMillis();touch(target,stamp,MotionEvent.ACTION_DOWN);touch(target,stamp,MotionEvent.ACTION_CANCEL);touch(target,stamp,MotionEvent.ACTION_UP);
      trace("touch_audit canceled_seek_delta="+(seekCalls-before));
      final int dismissBefore=seekCalls;final long dismissStamp=SystemClock.uptimeMillis();touch(target,dismissStamp,MotionEvent.ACTION_DOWN);bar.key(KeyEvent.KEYCODE_BACK);
      ui.postDelayed(()->{touch(target,dismissStamp,MotionEvent.ACTION_UP);trace("touch_audit dismissed_seek_delta="+(seekCalls-dismissBefore)+" target_shown="+target.isShown()+" bar_focused="+bar.isRemoteFocused());},20);
    },300);
  }

  private void createOverlays(){
    status=TvTheme.text(this,"",22,TvTheme.TEXT);status.setPadding(px(24),px(18),px(24),px(18));status.setBackgroundColor(0x99070b12);root.addView(status,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT));
    hud=TvTheme.text(this,"",24,TvTheme.TEXT);hud.setPadding(20,18,20,18);hud.setBackgroundColor(0xbb10151f);FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);hp.setMargins(0,px(90),px(24),0);root.addView(hud,hp);hud.setVisibility(View.GONE);
    bar=new PlayerBar(this,new PlayerBar.Actions(){
      public void play(){toggle();}public void seek(int delta){HarnessActivity.this.seek(delta);}public void seekTo(int ms){HarnessActivity.this.seek(ms-position());}
      public boolean autoNext(){return autoNext;}public void autoNext(boolean value){autoNext=value;}
      public boolean clean(){return clean;}public void clean(boolean value){clean=value;}
      public boolean fullscreen(){return !navShown;}public void fullscreen(boolean value){hideNav();}
      public void settings(){}public void interacted(){layoutBar();report();}
      public int mode(){return mode;}public void mode(int value){mode=value;playIndex(index,false);}
      public int quality(){return quality;}public void quality(int value){quality=value;trace("quality_fixture_target="+value+" actual_assets_always_1080");}
      public boolean crop(){return PlaybackLayout.getCrop(HarnessActivity.this);}public void crop(boolean value){PlaybackLayout.setCrop(HarnessActivity.this,value);}
      public boolean canAuthor(){return true;}public void author(){bar.dismissImmediately();hud.setVisibility(View.GONE);startActivity(new android.content.Intent(HarnessActivity.this,com.ss.android.ugc.aweme.carplay.profile.CarPlayUserProfileActivity.class));}
      public boolean canLike(){return true;}public boolean canComment(){return true;}public boolean canFavorite(){return true;}
      public boolean liked(){return liked;}public boolean favorited(){return favorited;}
      public void like(){liked=!liked;trace("local_fixture_like="+liked);}public void favorite(){favorited=!favorited;trace("local_fixture_favorite="+favorited);}public void comments(){openComments();}
      public void dismiss(){hud.setVisibility(View.GONE);trace("menu_closed");}
    });
    root.addView(bar,new FrameLayout.LayoutParams(-1,px(118),Gravity.BOTTOM));
    comments=new CommentDrawer(this,()->{trace("comment_closed viewport_restore");if(commentReturn!=0&&commentVideo.equals(videoKey())){bar.restoreFocus(commentReturn);hud.setVisibility(View.VISIBLE);}commentReturn=0;layoutBar();});
    exit=new ExitConfirmation(this,new ExitConfirmation.Actions(){public void onConfirm(){trace("exit_result=confirm");finish();}public void onCancel(){trace("exit_result=cancel");}});
    FrameLayout metadata=new FrameLayout(this);metadata.setId(CompactSocialColumn.METADATA_ID);scene.addView(metadata,new FrameLayout.LayoutParams(-1,-1));
    social=new FrameLayout(this);social.setId(CompactSocialColumn.COLUMN_ID);FrameLayout.LayoutParams socialParams=new FrameLayout.LayoutParams(px(106),px(865),Gravity.RIGHT|Gravity.TOP);socialParams.rightMargin=px(47);socialParams.topMargin=px(148);metadata.addView(social,socialParams);
    String[] actionNames={"头像","点赞","评论","收藏"};for(int i=0;i<actionNames.length;i++){TextView action=TvTheme.text(this,actionNames[i],26,TvTheme.TEXT);action.setGravity(Gravity.CENTER);action.setBackgroundColor(0x66758aab);FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(px(93),px(120));p.topMargin=px(i*160);social.addView(action,p);}
    nav=new LinearLayout(this);nav.setOrientation(LinearLayout.VERTICAL);nav.setPadding(px(14),px(130),px(14),px(20));nav.setBackgroundColor(0xe4111620);
    root.addView(nav,new FrameLayout.LayoutParams(px(344),-1,Gravity.LEFT));nav.setVisibility(View.GONE);
    PlaybackLayout.setFullscreen(true);
  }
  private void layoutBar(){FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)bar.getLayoutParams();int h=bar.preferredHeight();if(p.height!=h){p.height=h;bar.setLayoutParams(p);}}
  private void openMenu(){hideNav();bar.focusControls();layoutBar();hud.setVisibility(View.VISIBLE);trace("menu_open focus="+bar.focusedLabel());report();}
  private void openComments(){hideNav();commentReturn=bar.rememberFocus();commentVideo=videoKey();bar.dismissImmediately();hud.setVisibility(View.GONE);boolean okay=comments.open(scene,CommentActions.read(scene));trace("comment_drawer_open accepted="+okay);}
  private void showNav(){bar.dismissImmediately();hud.setVisibility(View.GONE);navShown=true;nav.setVisibility(View.VISIBLE);navViewport.show(px(344),true);renderNav();armNavTimeout();trace("nav_fixture_open");}
  private void hideNav(){ui.removeCallbacks(hideNavTask);if(!navShown)return;navShown=false;nav.setVisibility(View.GONE);navViewport.hide(true);trace("nav_fixture_close");}
  private final Runnable hideNavTask=()->hideNav();
  private void armNavTimeout(){ui.removeCallbacks(hideNavTask);ui.postDelayed(hideNavTask,4500);}
  private void renderNav(){nav.removeAllViews();TextView label=TvTheme.text(this,"导航 · 本地测试",25,TvTheme.MUTED);nav.addView(label,new LinearLayout.LayoutParams(-1,px(75)));String[] names={"混合横竖素材","只播横屏素材","只播竖屏素材","切换渲染组件"};for(int i=0;i<names.length;i++){TextView item=TvTheme.text(this,names[i],26,TvTheme.TEXT);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(px(16),0,0,0);TvTheme.focus(item,i==navFocus,i==mode);nav.addView(item,new LinearLayout.LayoutParams(-1,px(82)));}}
  private void remote(int key){dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));}
  @Override public boolean dispatchKeyEvent(KeyEvent event){
    int key=event.getKeyCode();if(event.getAction()==KeyEvent.ACTION_UP&&consumed.remove(key))return true;
    if(exit!=null&&exit.key(event))return true;
    if(comments!=null&&comments.key(event))return true;
    if(event.getAction()!=KeyEvent.ACTION_DOWN)return super.dispatchKeyEvent(event);
    if(key!=19&&key!=20&&key!=21&&key!=22&&key!=23&&key!=4&&key!=82&&key!=66)return super.dispatchKeyEvent(event);
    consumed.add(key);if(event.getRepeatCount()!=0)return true;trace("remote key="+key+" layer="+(navShown?"nav":bar.isRemoteFocused()?"bar":"video"));
    if(bar.isRemoteFocused()){bar.key(key);layoutBar();return true;}
    if(navShown){if(key==4||key==82){hideNav();if(key==82)openMenu();}else if(key==19||key==20){navFocus=Math.max(0,Math.min(3,navFocus+(key==20?1:-1)));renderNav();armNavTimeout();}else if(key==23||key==22||key==66){if(navFocus==3){useTexture=!useTexture;createSurface();}else mode=navFocus;playIndex(index,false);armNavTimeout();}return true;}
    if(key==4)showNav();else if(key==82)openMenu();else if(key==19||key==20)TransitionPolicy.movePager(pager,index+(key==20?1:-1));else if(key==21||key==22)seek(key==22?1000:-1000);else toggle();return true;
  }
  private final Runnable tick=new Runnable(){public void run(){if(finished)return;if(comments!=null)comments.refresh();if(bar!=null)bar.update();CompactSocialColumn.apply(root,bar);report();ui.postDelayed(this,250);}};
  private void auditState(String label){auditQualityGeometry();trace("audit_state "+label+" quality="+quality+" focus="+bar.focusedLabel()+" expanded="+bar.isExpanded()+" draw_blocked="+drawBlocked+" accepted_since_first="+(acceptedDraws-acceptedAtFirstFrame)+" output_valid="+(holder.m!=null&&holder.m.isValid())+" backend="+(useTexture?"texture":"surface")+" scene_scale="+scene.getScaleX()+","+scene.getScaleY()+" scene_translation="+scene.getTranslationX()+","+scene.getTranslationY()+" video_scale="+video.getScaleX()+","+video.getScaleY()+" video_size="+video.getWidth()+"x"+video.getHeight()+" video_rotation="+video.getRotation()+" social_scale="+social.getScaleX()+","+social.getScaleY()+" cover="+cover.getVisibility()+" bar="+bar.isRemoteFocused()+" comments="+comments.isOpen()+" nav="+navShown+" paused="+paused+" position="+position()+" duration="+duration());}
  private void auditQualityGeometry(){try{org.json.JSONArray values=new org.json.JSONArray();qualityGeometry(bar,values);try(java.io.FileOutputStream out=openFileOutput("quality-layout.json",0)){out.write(values.toString().getBytes("UTF-8"));}}catch(Exception e){throw new RuntimeException(e);}}
  private void qualityGeometry(View view,org.json.JSONArray values)throws Exception{if(!(view instanceof ViewGroup))return;ViewGroup group=(ViewGroup)view;
    if(group.getChildCount()>0&&group.getChildAt(0) instanceof TextView&&"清晰度".contentEquals(((TextView)group.getChildAt(0)).getText())){for(int i=1;i<group.getChildCount();i++){View v=group.getChildAt(i);android.graphics.Rect r=new android.graphics.Rect();boolean visible=v.getGlobalVisibleRect(r);org.json.JSONObject value=new org.json.JSONObject();value.put("label",String.valueOf(v.getContentDescription()));value.put("bounds",new org.json.JSONArray(new int[]{r.left,r.top,r.right,r.bottom}));value.put("visible",visible);values.put(value);}return;}
    for(int i=0;i<group.getChildCount();i++)qualityGeometry(group.getChildAt(i),values);
  }
  private void report(){if(status==null)return;status.setText("独立测试 APK · 不是完整抖音\n真实 Android MediaPlayer / "+(useTexture?"TextureView":"SurfaceView")+"  ·  素材 "+index+" / "+(portrait()?"1080×1920":"1920×1080")+"\n上下换片 · 左右进度 · 确定暂停 · 菜单底栏 · 返回导航");status.setVisibility(clean?View.GONE:View.VISIBLE);hud.setText((portrait()?"1080 × 1920":"1920 × 1080")+" · 30 fps\n本地 H.264 测试素材 · 非在线清晰度\n"+(paused?"已暂停":"播放中")+"  "+position()+" / "+duration()+" ms");}
  @Override protected void onPause(){super.onPause();resumed=false;if(player!=null&&started){try{player.pause();}catch(RuntimeException ignored){}}trace("activity_pause user_paused="+paused);}
  @Override protected void onResume(){super.onResume();resumed=true;if(player!=null&&started&&(!paused||firstFrameAt==0)){try{player.start();}catch(RuntimeException ignored){}}trace("activity_resume user_paused="+paused);}
  @Override protected void onDestroy(){finished=true;ui.removeCallbacksAndMessages(null);if(comments!=null)comments.release();if(exit!=null)exit.release();if(navViewport!=null)navViewport.release();TransitionPolicy.releaseRoot(root);PlaybackLayout.releaseRoot(root);CompactSocialColumn.releaseRoot(root);TvTheme.releaseRoot(root);releasePlayer();if(useTexture&&output!=null)output.release();output=null;if(active==this)active=null;trace("activity_destroy cleanup_complete");super.onDestroy();}

  private final class Cover extends View {
    private final Paint paint=new Paint();
    Cover(){super(HarnessActivity.this);setWillNotDraw(false);}
    @Override public void setVisibility(int value){int old=getVisibility();super.setVisibility(value);if(value==View.GONE&&old!=View.GONE)trace("cover_reveal generation="+generation+" after_first_frame_ms="+(firstFrameAt==0?-1:SystemClock.uptimeMillis()-firstFrameAt)+" predraws="+(preDraws-firstFrameDraws)+" accepted_draws="+(acceptedDraws-acceptedAtFirstFrame)+" alpha="+getAlpha());}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.drawColor(Color.BLACK);int sw=portrait()?1080:1920,sh=portrait()?1920:1080;int[] size=AspectSizing.size(sw,sh,getWidth(),getHeight(),false);float left=(getWidth()-size[0])/2f,top=(getHeight()-size[1])/2f;int[] colors={0xff26374f,0xff397a9d,0xff76b3ac,0xffd5c58b,0xffce7968,0xff746286};for(int i=0;i<6;i++){paint.setColor(colors[i]);canvas.drawRect(left+size[0]*i/6f,top,left+size[0]*(i+1)/6f,top+size[1],paint);}paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(8);canvas.drawRect(left+4,top+4,left+size[0]-4,top+size[1]-4,paint);paint.setStyle(Paint.Style.FILL);paint.setTextSize(px(30));canvas.drawText("预览封面 · 等待真实视频首帧",left+px(24),top+px(60),paint);}
  }
}
