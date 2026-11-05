package org.tv.douyin.qa;

import android.app.Activity;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import com.ss.android.ugc.aweme.base.model.UrlModel;
import com.ss.android.ugc.aweme.base.ui.RemoteImageView;
import java.io.*;
import java.time.Duration;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.*;
import static org.junit.Assert.*;

/**
 * Design review renders of the playback screen (fullscreen HUD) and the MENU right panel through the
 * real TvControls host at 1920×1080, with a duck-typed native item (author, counts, caption, music,
 * topics) and a painted stand-in frame. No player, no network: layout, type and translucency only,
 * never playback behaviour. Writes build/previews/v5-playback.png, v5-paused.png (the right column
 * lifted above the progress bar) and v5-video-panel.png (with the playing numbers in its footer). With the locally prepared native tree the
 * right column uses the native drawables, as on the device.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1920dp-h1080dp-land-mdpi",shadows=TvControlsRegressionTest.PlaybackProbe.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class V5PlaybackPreviewTest {
 private ActivityController<MainActivityFixture> controller;private MainActivityFixture app;private boolean nativeIcons;
 @Before public void start(){
  com.ss.android.ugc.aweme.profile.api.UserManager.reset();TvControlsRegressionTest.PlaybackProbe.reset();
  controller=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);app=controller.get();
  app.pager.removeAllViews();
  Recycler recycler=new Recycler(app);Holder holder=new Holder(app,new Aweme());recycler.holder=holder;
  recycler.addView(holder.itemView,new FrameLayout.LayoutParams(-1,-1));app.pager.addView(recycler,new FrameLayout.LayoutParams(-1,-1));
  nativeIcons=NativeIconProbe.useLocalTree("../carplay-tv-patch/res");
  TvControls.install(app);layout();settle();
 }
 @After public void stop(){TvControls.release(app);controller.pause().stop().destroy();NativeIconProbe.reset();}
 private void layout(){View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);ShadowLooper.shadowMainLooper().idle();}
 private void settle(){for(int i=0;i<3;i++){ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(300));layout();}paintAvatars(app.getWindow().getDecorView());}
 private void press(int key){app.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));app.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));settle();}

 /** Our column and caption sit where the native item lays out its own (still laid out, alpha 0). */
 @Test public void railAndCaptionFollowTheNativeItemLayout()throws Exception{
  FrameLayout item=(FrameLayout)((Recycler)app.pager.getChildAt(0)).holder.itemView;
  View disc=new View(app);disc.setId(0x7f0a0f0f);FrameLayout.LayoutParams dp=new FrameLayout.LayoutParams(80,80,Gravity.RIGHT|Gravity.BOTTOM);dp.bottomMargin=110;dp.rightMargin=38;item.addView(disc,dp);
  View text=new View(app);text.setId(0x7f0a0189);FrameLayout.LayoutParams tp=new FrameLayout.LayoutParams(900,160,Gravity.LEFT|Gravity.BOTTOM);tp.leftMargin=30;tp.bottomMargin=120;item.addView(text,tp);
  layout();settle();settle();
  View decor=app.getWindow().getDecorView();
  View rail=find(decor,"12.8万").getRootView()==null?null:(View)((View)find(decor,"12.8万").getParent()).getParent();
  int[] r=new int[2];rail.getLocationInWindow(r);
  assertEquals("the column's foot is on the native disc's",1080-110,r[1]+rail.getHeight(),3);
  View caption=(View)find(decor,"@稻城旅行日记").getParent();int[] c=new int[2];caption.getLocationInWindow(c);
  assertEquals("caption starts where the native caption starts",30,c[0],3);assertEquals("and ends where it ends",1080-120,c[1]+caption.getHeight(),3);
 }
 private static TextView find(View v,String text){if(v instanceof TextView&&v.isShown()&&text.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView t=find(((ViewGroup)v).getChildAt(i),text);if(t!=null)return t;}return null;}

 @Test public void renderPlaybackAndVideoPanel()throws Exception{
  View decor=app.getWindow().getDecorView();
  assertEquals("like, comment and favourite use the native drawables when the app has them",nativeIcons?3:0,count(decor,"rail-native"));
  assertFalse("the native 更多 (share) is not part of the column",shows(decor,"更多"));
  save("v5-playback.png");
  pause(true);save("v5-paused.png");pause(false);
  TvControlsRegressionTest.PlaybackProbe.stats=new QualityPolicy.LiveStats(1920,1080,4230000,29.97f,"H.265","补源 · 双播放器",3);
  press(KeyEvent.KEYCODE_MENU);
  View footer=decor.findViewWithTag("panel-stats");assertNotNull("panel footer",footer);
  assertEquals("the panel footer shows what is actually playing","1920×1080 · 4.2 Mbps · 29.97 fps",""+((TextView)footer).getText());assertTrue(footer.isShown());
  assertTrue("codec and dropped frames only: no source or player names",shows(decor,"H.265 · 掉帧 3"));
  ScrollView list=firstShown(decor,ScrollView.class);assertNotNull(list);
  assertTrue("long lists (comments) never paint outside their band",list.getClipChildren()&&list.getClipToPadding());
  assertTrue("and nothing paints past the sheet's edge",((View)list.getParent()).getClipToOutline());
  assertEquals("unknown numbers read as dashes","— · — Mbps · — fps",new QualityPolicy.LiveStats(0,0,0,0,null,null,0).primary());
  assertEquals("720×1280 · 980 kbps · 30 fps",new QualityPolicy.LiveStats(720,1280,980000,30f,"H.264",null,0).primary());
  save("v5-video-panel.png");
  press(KeyEvent.KEYCODE_BACK);
 }

 private static <T extends View> T firstShown(View v,Class<T> type){if(type.isInstance(v)&&v.isShown())return type.cast(v);if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){T t=firstShown(((ViewGroup)v).getChildAt(i),type);if(t!=null)return t;}return null;}
 private static int count(View v,Object tag){int n=tag.equals(v.getTag())&&v.isShown()?1:0;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)n+=count(((ViewGroup)v).getChildAt(i),tag);return n;}
 private static boolean shows(View v,String text){if(v instanceof TextView&&v.isShown()&&text.contentEquals(((TextView)v).getText()))return true;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)if(shows(((ViewGroup)v).getChildAt(i),text))return true;return false;}

 /** The fixture pager is not the native feed adapter, so OK does not reach playback: drive the HUD's
  *  paused state directly (what the host does on OK) with the probe reporting "paused". */
 private void pause(boolean paused)throws Exception{
  TvControlsRegressionTest.PlaybackProbe.paused=paused;
  java.lang.reflect.Field active=TvControls.class.getDeclaredField("active");active.setAccessible(true);
  java.lang.reflect.Field hud=TvControls.class.getDeclaredField("hud");hud.setAccessible(true);
  ((FullscreenHud)hud.get(active.get(null))).showProgress(paused);settle();
 }

 // ------------------------------------------------------------------ duck-typed native item

 public static final class Stats {public int getDiggCount(){return 128000;}public int getComemntCount(){return 3421;}public long getCollectCount(){return 8800;}}
 public static final class Status {public boolean isAllowComment(){return true;}}
 public static final class Music {public String getMid(){return "m1";}public String getMusicName(){return "山野来信";}public String getOwnerNickName(){return "林间小屋";}public String getOfflineDesc(){return "";}}
 public static final class Extra {final String id,name;Extra(String id,String name){this.id=id;this.name=name;}public String getHashTagId(){return id;}public String getHashTagName(){return name;}}
 public static final class User {
  public int liveStatus=0;public long roomId=0;
  public String getUid(){return "1001";}public String getSecUid(){return "sec1001";}public String getNickname(){return "稻城旅行日记";}
  public UrlModel getAvatarThumb(){return new UrlModel("https://example.invalid/avatar.jpg");}
  public int getFollowStatus(){return 0;}public int getFollowerCount(){return 562000;}public int getAwemeCount(){return 218;}
 }
 public static final class Aweme {
  final User author=new User();
  public String getAid(){return "7300000000000000001";}public User getAuthor(){return author;}
  public String getDesc(){return "清晨五点的牛奶海，雪山倒映在湖面上，徒步三个小时值了 #稻城亚丁 #徒步";}
  public Music getMusic(){return new Music();}public Stats getStatistics(){return new Stats();}public Status getStatus(){return new Status();}
  public int getUserDigg(){return 0;}public int getNormalCollectStatus(){return 0;}public int getMinorCollectStatus(){return 0;}
  public List<Extra> getTextExtra(){return Arrays.asList(new Extra("1","稻城亚丁"),new Extra("2","徒步"));}
  public List<Object> getChallengeList(){return Collections.emptyList();}
  public boolean isRawAd(){return false;}
 }
 public static final class Holder {
  public final FrameLayout itemView;final Aweme aweme;
  Holder(Activity app,Aweme aweme){
   this.aweme=aweme;itemView=new FrameLayout(app);
   ImageView frame=new ImageView(app);frame.setScaleType(ImageView.ScaleType.FIT_XY);frame.setImageBitmap(frame());itemView.addView(frame,new FrameLayout.LayoutParams(-1,-1));
   FrameLayout metadata=new FrameLayout(app);itemView.addView(metadata,new FrameLayout.LayoutParams(-1,-1));
   for(int id:new int[]{SocialActions.LIKE_CONTAINER,SocialActions.FAVORITE_CONTAINER,CommentActions.COMMENT_CONTAINER}){View v=new View(app);v.setId(id);v.setOnClickListener(x->{});metadata.addView(v,new FrameLayout.LayoutParams(80,80,Gravity.RIGHT|Gravity.CENTER_VERTICAL));}
  }
  public Aweme v(){return aweme;}
  public int getAdapterPosition(){return 0;}
 }
 public static final class Recycler extends FrameLayout {
  Holder holder;Recycler(Activity a){super(a);}
  public Holder findViewHolderForAdapterPosition(int index){return index==0?holder:null;}
  public Holder getChildViewHolder(View child){return holder!=null&&child==holder.itemView?holder:null;}
 }

 /** Painted stand-in for a landscape video frame: dawn sky, snow ridge, lake. Not a real frame. */
 static Bitmap frame(){
  Bitmap b=Bitmap.createBitmap(960,540,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  p.setShader(new LinearGradient(0,0,0,300,new int[]{0xff2b3d63,0xff8f86a8,0xfff0b48a},null,Shader.TileMode.CLAMP));c.drawRect(0,0,960,300,p);
  Path ridge=new Path();ridge.moveTo(0,300);ridge.lineTo(180,170);ridge.lineTo(300,230);ridge.lineTo(470,110);ridge.lineTo(640,240);ridge.lineTo(780,180);ridge.lineTo(960,260);ridge.lineTo(960,320);ridge.lineTo(0,320);ridge.close();
  p.setShader(new LinearGradient(0,110,0,320,new int[]{0xfff4f1ee,0xff7d8aa3,0xff3d4a61},null,Shader.TileMode.CLAMP));c.drawPath(ridge,p);
  p.setShader(new LinearGradient(0,300,0,540,new int[]{0xff4f86a6,0xff1f4a63,0xff10202c},null,Shader.TileMode.CLAMP));c.drawRect(0,300,960,540,p);
  p.setShader(null);p.setColor(0x33ffffff);for(int i=0;i<6;i++)c.drawRect(120+i*110,340+i*28,260+i*110,343+i*28,p);
  return b;
 }

 /** The fixture image loader never downloads: give bound avatars a painted disc so the ring reads. */
 private void paintAvatars(View v){
  if(v instanceof RemoteImageView&&((RemoteImageView)v).nativeImage instanceof UrlModel&&((RemoteImageView)v).getDrawable()==null){
   Bitmap b=Bitmap.createBitmap(160,160,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
   // Painted round: the production outline clip is not rasterised by this canvas.
   Path disc=new Path();disc.addCircle(80,80,80,Path.Direction.CW);c.clipPath(disc);
   p.setShader(new LinearGradient(0,0,160,160,0xffe8a87c,0xff6d5a8c,Shader.TileMode.CLAMP));c.drawRect(0,0,160,160,p);
   p.setShader(null);p.setColor(0xccffffff);c.drawCircle(80,64,28,p);c.drawCircle(80,150,52,p);
   ((RemoteImageView)v).setScaleType(ImageView.ScaleType.CENTER_CROP);((RemoteImageView)v).setImageBitmap(b);
  }
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)paintAvatars(g.getChildAt(i));}
 }

 private void save(String filename)throws Exception{Bitmap bitmap=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);app.getWindow().getDecorView().draw(new Canvas(bitmap));File file=new File("build/previews/"+filename);file.getParentFile().mkdirs();try(FileOutputStream output=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}bitmap.recycle();}
}
