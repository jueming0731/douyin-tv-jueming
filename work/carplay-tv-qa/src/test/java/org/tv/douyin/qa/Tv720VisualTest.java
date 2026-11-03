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
import org.robolectric.shadows.*;
import org.tv.douyin.patch.TvControls;
import org.tv.douyin.patch.PlayerBar;
import org.tv.douyin.patch.PlaybackHud;
import static org.junit.Assert.*;
/** Exact 1280x720 native rendering with production icons and actual key routing. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1280dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class Tv720VisualTest {
 @Test public void dockAndUnifiedBottomPanelRemainReadableAndContainedAt720p()throws Exception{
  ActivityController<NavigationControllerRegressionTest.OriginalNavigationActivity> controller=Robolectric.buildActivity(NavigationControllerRegressionTest.OriginalNavigationActivity.class).setup().windowFocusChanged(true);
  NavigationControllerRegressionTest.OriginalNavigationActivity app=controller.get();
  try{
   DesktopChromeLayoutRegressionTest.reparent(app);app.scene.setBackgroundColor(0xff101217);app.pager.setBackgroundColor(0xff20232d);app.pager.getChildAt(0).setVisibility(View.GONE);TvControls.install(app);ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(800));View decor=app.getWindow().getDecorView();layout(decor);
   assertEquals(1280,app.getResources().getDisplayMetrics().widthPixels);PlayerBar bar=find(decor,PlayerBar.class);assertNotNull(bar);assertFalse(bar.isRemoteFocused());
   press(app,KeyEvent.KEYCODE_BACK);layout(decor);View dock=description(decor,"左侧展开导航");assertNotNull(dock);assertEquals(229,dock.getWidth());assertEquals(720,dock.getHeight());assertEquals(0,rect(dock).left);View exit=description(decor,"退出应用");assertNotNull(exit);assertTrue(rect(exit).bottom<=720);assertTrue(rect(exit).right<=229);assertNotNull(description(decor,"一级栏目 首页"));assertNotNull(description(decor,"二级栏目 推荐"));save(decor,"native-tv-720.png");
   press(app,KeyEvent.KEYCODE_MENU);layout(decor);assertTrue(bar.isRemoteFocused());assertEquals("点赞",bar.focusedLabel());assertEquals(View.VISIBLE,find(decor,PlaybackHud.class).getVisibility());assertTrue(bar.getMeasuredHeight()<=80);assertTrue(rect(bar).bottom<=720);save(decor,"native-playerbar-720.png");
   for(int i=0;i<6;i++)press(app,KeyEvent.KEYCODE_DPAD_RIGHT);press(app,KeyEvent.KEYCODE_DPAD_CENTER);layout(decor);assertTrue(bar.isExpanded());assertTrue(bar.getMeasuredHeight()<=180);View option=description(decor,"遥控导航");assertNotNull(option);assertTrue(rect(option).bottom<=720);assertTrue(rect(option).right<=1280);save(decor,"native-settings-720.png");
   press(app,KeyEvent.KEYCODE_BACK);assertFalse(bar.isRemoteFocused());assertFalse(app.isFinishing());assertEquals(View.GONE,find(decor,PlaybackHud.class).getVisibility());
  }finally{TvControls.release(app);controller.pause().stop().destroy();}
 }
 private static void press(NavigationControllerRegressionTest.OriginalNavigationActivity app,int key){TvControls.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,key));TvControls.key(app,new KeyEvent(KeyEvent.ACTION_UP,key));ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(250));}
 private static void layout(View view){view.measure(View.MeasureSpec.makeMeasureSpec(1280,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));view.layout(0,0,1280,720);ShadowLooper.shadowMainLooper().idle();}
 private static void save(View v,String name)throws Exception{Bitmap b=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);v.draw(new Canvas(b));File f=new File("build/previews/"+name);f.getParentFile().mkdirs();try(FileOutputStream s=new FileOutputStream(f)){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,s));}b.recycle();}
 private static View description(View v,String s){if(s.contentEquals(v.getContentDescription()==null?"":v.getContentDescription())&&v.isShown())return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View r=description(((ViewGroup)v).getChildAt(i),s);if(r!=null)return r;}return null;}
 private static <T>T find(View v,Class<T> type){if(type.isInstance(v))return type.cast(v);if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){T result=find(((ViewGroup)v).getChildAt(i),type);if(result!=null)return result;}return null;}
 private static Rect rect(View v){int[] xy=new int[2];v.getLocationInWindow(xy);return new Rect(xy[0],xy[1],xy[0]+v.getWidth(),xy[1]+v.getHeight());}
}
