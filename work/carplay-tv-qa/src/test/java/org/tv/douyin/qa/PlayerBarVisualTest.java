package org.tv.douyin.qa;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.PlayerBar;
import org.tv.douyin.patch.PlaybackHud;
import java.io.*;
import java.time.Duration;
import static org.junit.Assert.*;

/** Actual Android rendering on the computer; sample HUD values, not measurements from the TV. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1920dp-h1080dp-land-mdpi",shadows=PlayerBarRegressionTest.DecodedPlayback.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerBarVisualTest {
 @Test public void renderCompactAndExpandedBarWithSameVideoFrame()throws Exception{
  ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);
  try{
   Activity activity=controller.get();FrameLayout scene=new FrameLayout(activity);scene.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff1a1c25,0xff0e1017}));activity.setContentView(scene);
   File frame=new File("../carplay-tv-hook/pause-b.png");if(frame.isFile()){Bitmap bitmap=BitmapFactory.decodeFile(frame.getAbsolutePath());if(bitmap!=null){ImageView video=new ImageView(activity);video.setImageBitmap(bitmap);video.setScaleType(ImageView.ScaleType.FIT_CENTER);scene.addView(video,new FrameLayout.LayoutParams(-1,-1));}}
   PlayerBar bar=new PlayerBar(activity,new PlayerBarRegressionTest.Actions());scene.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
   PlaybackHud hud=new PlaybackHud(activity);hud.update("1920×1080 · 源 30 fps · 4.2 Mbps");hud.setVisibility(View.VISIBLE);FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);hp.topMargin=36;hp.rightMargin=50;scene.addView(hud,hp);
   bar.focusControls();render(scene,"native-playerbar.png");assertEquals("点赞",bar.focusedLabel());assertEquals(118,bar.getMeasuredHeight());
   for(int i=0;i<5;i++)bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_DPAD_CENTER);render(scene,"native-playerbar-expanded.png");assertTrue(bar.isExpanded());assertTrue("Expanded settings stay below one quarter of the viewport",bar.getMeasuredHeight()<=270);assertEquals(260,bar.getMeasuredHeight());
   bar.key(KeyEvent.KEYCODE_BACK);ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(1));hud.setVisibility(View.GONE);assertEquals(View.GONE,bar.getVisibility());
  }finally{controller.pause().stop().destroy();}
 }
 private void render(FrameLayout scene,String file)throws Exception{
  ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(1));scene.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));scene.layout(0,0,1920,1080);Bitmap output=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);scene.draw(new Canvas(output));File target=new File("build/previews/"+file);target.getParentFile().mkdirs();try(FileOutputStream stream=new FileOutputStream(target)){assertTrue(output.compress(Bitmap.CompressFormat.PNG,100,stream));}output.recycle();
 }
}
