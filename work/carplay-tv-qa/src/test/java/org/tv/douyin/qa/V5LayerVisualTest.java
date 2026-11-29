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
import org.tv.douyin.patch.TvControls;
import org.tv.douyin.patch.TvStyle;
import static org.junit.Assert.*;

/**
 * Native-canvas renders of v5 layers through the real TvControls host at the actual 1920×1080
 * viewport (screens 06 and 10), with the production icon font. The video is a neutral fixture
 * colour, so these previews show layout, focus and type only, never real video tint or playback.
 * Writes build/previews/v5-channel-list.png and v5-exit-dialog.png.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class V5LayerVisualTest {
 private ActivityController<MainActivityFixture> controller;private MainActivityFixture app;
 @Before public void start(){
  com.ss.android.ugc.aweme.profile.api.UserManager.reset();
  controller=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);app=controller.get();
  app.scene.setBackgroundColor(0xff0c0d12);app.pager.setBackgroundColor(0xff2a3346);app.pager.getChildAt(0).setVisibility(View.GONE);
  TextView fixture=new TextView(app);fixture.setText("原生视频区域（中性色块，非真实画面）");fixture.setGravity(Gravity.CENTER);fixture.setTextColor(0xff8a92a5);fixture.setTextSize(28);app.pager.addView(fixture,new FrameLayout.LayoutParams(-1,-1));
  app.installLive(new f.a.a.a.f.z1.f(11,"推荐"),new f.a.a.a.f.z1.f(12,"体育"));
  app.installDiscover(new com.ss.android.ugc.aweme.discovery.dataclass.DiscoveryChannel("food","美食",0));
  TvControls.install(app);layout();settle();
 }
 @After public void stop(){TvControls.release(app);controller.pause().stop().destroy();}
 private void layout(){View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);ShadowLooper.shadowMainLooper().idle();}
 private void settle(){ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(400));layout();}
 private void press(int key){app.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));app.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));settle();}

 @Test public void channelListAndExitDialogRenderAsFloatingSheetsWithWhiteFocus()throws Exception{
  press(KeyEvent.KEYCODE_BACK);
  View sheet=sized(app.getWindow().getDecorView(),500,1000);assertNotNull("500×1000 floating list sheet",sheet);
  Rect s=rect(sheet);assertEquals(40,s.left);assertEquals(40,s.top);
  TextView current=focusedRow("推荐");assertNotNull("Focus starts on the native current channel",current);
  Bitmap list=save("v5-channel-list.png");
  Rect row=rect((View)current.getParent());int focusPixel=list.getPixel(row.right-12,row.centerY()); // inside the fill, right of the current-channel dot
  assertTrue("Focused row is a white fill, was "+Integer.toHexString(focusPixel),Color.red(focusPixel)>235&&Color.green(focusPixel)>235&&Color.blue(focusPixel)>235);
  int video=list.getPixel(1500,540);assertTrue("Right of the sheet the video stays visible under a light dim",Color.blue(video)>0x20);
  list.recycle();
  press(KeyEvent.KEYCODE_BACK);
  TextView cancel=find(app.getWindow().getDecorView(),"取消");assertNotNull(cancel);assertEquals(TvStyle.FOCUS_INK,cancel.getCurrentTextColor());
  View card=(View)find(app.getWindow().getDecorView(),"退出抖音？").getParent();Rect c=rect(card);
  assertEquals(640,c.width());assertEquals(1920,c.left+c.right);assertEquals(1080,c.top+c.bottom,2);
  Bitmap exit=save("v5-exit-dialog.png");Rect pill=rect(cancel);int p=exit.getPixel(pill.left+12,pill.centerY());
  assertTrue("Default 取消 pill is white, was "+Integer.toHexString(p),Color.red(p)>235&&Color.green(p)>235&&Color.blue(p)>235);exit.recycle();
 }

 private Bitmap save(String filename)throws Exception{Bitmap bitmap=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);app.getWindow().getDecorView().draw(new Canvas(bitmap));File file=new File("build/previews/"+filename);file.getParentFile().mkdirs();try(FileOutputStream output=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}return bitmap;}
 private TextView focusedRow(String title){return focused(app.getWindow().getDecorView(),title);}
 private static TextView focused(View v,String value){if(v instanceof TextView&&value.contentEquals(((TextView)v).getText())&&v.isShown()&&((TextView)v).getCurrentTextColor()==TvStyle.FOCUS_INK)return(TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView r=focused(g.getChildAt(i),value);if(r!=null)return r;}}return null;}
 private static TextView find(View v,String value){if(v instanceof TextView&&value.contentEquals(((TextView)v).getText())&&v.isShown())return(TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView r=find(g.getChildAt(i),value);if(r!=null)return r;}}return null;}
 private static View sized(View v,int w,int h){if(v.isShown()&&v.getWidth()==w&&v.getHeight()==h)return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View r=sized(g.getChildAt(i),w,h);if(r!=null)return r;}}return null;}
 private static Rect rect(View v){int[] xy=new int[2];v.getLocationInWindow(xy);return new Rect(xy[0],xy[1],xy[0]+v.getWidth(),xy[1]+v.getHeight());}
}
