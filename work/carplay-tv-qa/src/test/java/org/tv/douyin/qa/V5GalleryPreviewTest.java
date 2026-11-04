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

 @Test public void renderFullPages()throws Exception{
  show(new SettingsPage(host),"v5-settings.png");
  show(new SearchPage(host),"v5-search.png");
  show(new ProfilePage(host),"v5-profile.png");
  show(GridPage.topic(host,"1","稻城亚丁"),"v5-topic.png");
 }

 private void save(String filename)throws Exception{Bitmap bitmap=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);app.getWindow().getDecorView().draw(new Canvas(bitmap));File file=new File("build/previews/"+filename);file.getParentFile().mkdirs();try(FileOutputStream output=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}bitmap.recycle();}
}
