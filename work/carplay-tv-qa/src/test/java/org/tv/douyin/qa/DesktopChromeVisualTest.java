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
import org.tv.douyin.patch.DesktopChrome;
import org.tv.douyin.patch.NavigationController;
import static org.junit.Assert.*;

/** Native dock render at the actual 1080p app viewport, with an explicitly neutral video fixture. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class DesktopChromeVisualTest {
 private ActivityController<NavigationControllerRegressionTest.OriginalNavigationActivity> controller;
 private NavigationControllerRegressionTest.OriginalNavigationActivity app;
 private FrameLayout content,host;private DesktopChrome chrome;private NavigationController navigation;
 @Before public void start(){controller=Robolectric.buildActivity(NavigationControllerRegressionTest.OriginalNavigationActivity.class).setup().windowFocusChanged(true);app=controller.get();content=DesktopChromeLayoutRegressionTest.reparent(app);app.scene.setBackgroundColor(0xff0c0d12);app.pager.setBackgroundColor(0xff20232d);app.pager.getChildAt(0).setVisibility(View.GONE);TextView fixture=new TextView(app);fixture.setText("原生视频区域\n等比缩放 · 不裁切");fixture.setGravity(Gravity.CENTER);fixture.setTextColor(0xff858997);fixture.setTextSize(29);app.pager.addView(fixture,new FrameLayout.LayoutParams(-1,-1));host=new FrameLayout(app);host.setTag("carplay-tv-overlay");app.scene.addView(host,new FrameLayout.LayoutParams(-1,-1));navigation=new NavigationController(app);chrome=new DesktopChrome(app,host,navigation);navigation.onChanged(()->{chrome.refresh();if(navigation.isActive())chrome.show();else chrome.hide();});layout();}
 @After public void stop(){chrome.release();navigation.onChanged(null);controller.pause().stop().destroy();}
 private void layout(){View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);ShadowLooper.shadowMainLooper().idle();}
 private void settle(){ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(240));layout();}
 private void press(int key){navigation.key(new KeyEvent(KeyEvent.ACTION_DOWN,key));navigation.key(new KeyEvent(KeyEvent.ACTION_UP,key));settle();}
 @Test public void adjacentColumnsLeaveEightyTwoPercentForTheProportionalVideo()throws Exception{navigation.enterNavigation();settle();save("native-desktop-chrome.png");save("native-desktop-primary-focus.png");View home=description(host,"一级栏目 首页"),recommend=description(host,"二级栏目 推荐");assertNotNull(home);assertNotNull(recommend);assertTrue(rect(home).left>=0);assertTrue(rect(home).right<=180);assertTrue(rect(recommend).left>=180);assertTrue(rect(recommend).right<=344);assertTrue(Math.abs(rect(recommend).top-rect(home).top)<20);float scale=(1920-344)/1920f;assertEquals(scale,content.getScaleX(),.0001f);assertEquals(scale,content.getScaleY(),.0001f);assertEquals(344f,content.getTranslationX(),.1f);assertTrue(home.isActivated());assertFalse(recommend.isActivated());press(KeyEvent.KEYCODE_DPAD_RIGHT);save("native-desktop-secondary-focus.png");assertFalse(home.isActivated());assertTrue(recommend.isActivated());press(KeyEvent.KEYCODE_DPAD_DOWN);View follow=description(host,"二级栏目 关注");assertTrue(follow.isActivated());assertTrue(recommend.isSelected());assertFalse(follow.isSelected());}
 @Test public void nativeModalHidesTheDockAndRestoresGeometryWithoutAnotherLayoutEvent(){navigation.enterNavigation();settle();View panel=host.getChildAt(0);assertEquals(View.VISIBLE,panel.getVisibility());chrome.state(true,true);assertEquals(View.GONE,panel.getVisibility());assertEquals(1f,content.getScaleX(),0f);chrome.state(true,false);assertEquals(View.VISIBLE,panel.getVisibility());assertEquals((1920-344)/1920f,content.getScaleX(),.0001f);}
 private void save(String filename)throws Exception{Bitmap bitmap=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);app.getWindow().getDecorView().draw(new Canvas(bitmap));File file=new File("build/previews/"+filename);file.getParentFile().mkdirs();try(FileOutputStream output=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}finally{bitmap.recycle();}}
 private static View description(View v,String value){if(v.getContentDescription()!=null&&v.getContentDescription().toString().equals(value)&&v.getVisibility()==View.VISIBLE)return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int n=0;n<g.getChildCount();n++){View r=description(g.getChildAt(n),value);if(r!=null)return r;}}return null;}
 private static Rect rect(View v){int[] xy=new int[2];v.getLocationInWindow(xy);return new Rect(xy[0],xy[1],xy[0]+v.getWidth(),xy[1]+v.getHeight());}
}
