package org.tv.douyin.qa;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.*;
import static org.junit.Assert.*;

/**
 * Design review renders (1920×1080, production icon font, neutral video colour) of the v5 full
 * pages that need no native feed data: settings, search, 我的 (logged out) and a topic grid in its
 * error state. Writes build/previews/v5-*.png. Layout/type review only, never real data or playback.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class V5GalleryPreviewTest {
 private ActivityController<MainActivityFixture> controller;private MainActivityFixture app;private FakeHost host;
 @Before public void start(){
  com.ss.android.ugc.aweme.profile.api.UserManager.reset();
  controller=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);app=controller.get();
  app.scene.setBackgroundColor(0xff1d2433);app.pager.setVisibility(View.GONE);
  host=new FakeHost(app);layout();
 }
 @After public void stop(){controller.pause().stop().destroy();}
 private void layout(){View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);ShadowLooper.shadowMainLooper().idle();}
 private void settle(){ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(600));layout();ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(300));layout();}
 private void show(TvUi.Layer layer,String file)throws Exception{host.open(layer);settle();save(file);host.close(layer);settle();}

 /** Search results below the fold are measured at their real height, so focus moving into them can scroll there. */
 @Test public void searchResultRowsBelowTheFoldKeepTheirHeight()throws Exception{
  SearchPage page=new SearchPage(host);host.open(page);settle();
  java.lang.reflect.Field g=SearchPage.class.getDeclaredField("grid");g.setAccessible(true);LinearLayout grid=(LinearLayout)g.get(page);
  java.lang.reflect.Field vf=SearchPage.class.getDeclaredField("viewport");vf.setAccessible(true);View viewport=(View)vf.get(page);
  View last=null;for(int i=0;i<8;i++){last=new View(app);grid.addView(last,new LinearLayout.LayoutParams(-1,300));}
  layout();
  assertTrue("the grid is taller than its viewport ("+grid.getHeight()+" vs "+viewport.getHeight()+")",grid.getHeight()>viewport.getHeight());
  assertEquals("a row eight screens down still has its height",300,last.getHeight());
  host.close(page);settle();
 }

 @Test public void renderFullPages()throws Exception{
  show(new SettingsPage(host),"v5-settings.png");
  show(new SearchPage(host),"v5-search.png");
  show(new ProfilePage(host),"v5-profile.png");
  show(GridPage.topic(host,"1","稻城亚丁"),"v5-topic.png");
 }

 /** 观看历史 with painted covers: the focused card's cover, blurred, becomes the page background. */
 @Test public void renderHistoryGridWithCoverBackdrop()throws Exception{
  WatchHistoryRegressionTest.reset(app);WatchHistory.init(app);
  for(int i=1;i<=14;i++){WatchHistoryRegressionTest.FakeAweme a=WatchHistoryRegressionTest.aweme(String.valueOf(1000+i));a.description=TITLES[(i-1)%TITLES.length];a.video.cover.urls=new java.util.ArrayList<>(java.util.Collections.singletonList("https://cdn.example.test/cover"+i+".jpg"));WatchHistory.record(a);ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(6));}
  GridPage page=GridPage.profile(host);host.open(page);settle();
  for(int code:new int[]{KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT}){
   page.key(new KeyEvent(KeyEvent.ACTION_DOWN,code));page.key(new KeyEvent(KeyEvent.ACTION_UP,code));layout();paintCovers(app.getWindow().getDecorView());ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(60));
  }
  paintCovers(app.getWindow().getDecorView());settle();paintCovers(app.getWindow().getDecorView());settle();
  save("v5-history-backdrop.png");
  host.close(page);settle();
 }
 private static final String[] TITLES={"清晨五点的牛奶海","海边落日骑行","雨夜的老街小吃","山顶云海延时","猫咪第一次见雪","城市夜景航拍","沙漠星空露营"};
 private static final int[][] PALETTES={{0xff1e3c72,0xfff6a35b},{0xffe96443,0xff904e95},{0xff0f2027,0xff2c7744},{0xff355c7d,0xffc06c84},{0xffeecda3,0xffef629f},{0xff141e30,0xff4ca1af},{0xff42275a,0xffd4a056}};
 /** The fixture loader never downloads: paint each bound cover so focus, ring and backdrop read. */
 static void paintCovers(View v){
  if(v instanceof com.ss.android.ugc.aweme.base.ui.RemoteImageView){com.ss.android.ugc.aweme.base.ui.RemoteImageView r=(com.ss.android.ugc.aweme.base.ui.RemoteImageView)v;
   if(r.nativeImage instanceof com.ss.android.ugc.aweme.base.model.UrlModel&&r.getDrawable()==null){
    String url=((com.ss.android.ugc.aweme.base.model.UrlModel)r.nativeImage).getUrlList().toString();int[] p=PALETTES[Math.abs(url.hashCode())%PALETTES.length];
    Bitmap b=Bitmap.createBitmap(300,400,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setShader(new LinearGradient(0,0,0,400,p[0],p[1],Shader.TileMode.CLAMP));c.drawRect(0,0,300,400,paint);
    paint.setShader(null);paint.setColor(0x66ffffff);c.drawCircle(210,130,46,paint);paint.setColor(0x55000000);Path hill=new Path();hill.moveTo(0,400);hill.lineTo(0,290);hill.lineTo(120,220);hill.lineTo(300,310);hill.lineTo(300,400);hill.close();c.drawPath(hill,paint);
    r.setScaleType(ImageView.ScaleType.CENTER_CROP);r.setImageBitmap(b);}}
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)paintCovers(g.getChildAt(i));}
 }

 private void save(String filename)throws Exception{Bitmap bitmap=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);app.getWindow().getDecorView().draw(new Canvas(bitmap));File file=new File("build/previews/"+filename);file.getParentFile().mkdirs();try(FileOutputStream output=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}bitmap.recycle();}
}
