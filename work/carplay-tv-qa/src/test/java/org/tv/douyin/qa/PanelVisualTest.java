package org.tv.douyin.qa;

import android.app.Activity;
import android.graphics.*;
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

/** Full-frame preview of the same in-place bottom settings shipped by TvControls. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1920dp-h1080dp-land-mdpi",shadows=PlayerBarRegressionTest.DecodedPlayback.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PanelVisualTest {
 @Test public void inPlaceSettingsRenderAndCommitOnlyExplicitConfirmedChoice()throws Exception{
  ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);
  try{
   Activity app=controller.get();FrameLayout scene=new FrameLayout(app);scene.setBackgroundColor(0xff151a23);app.setContentView(scene);
   File frame=new File("../carplay-tv-hook/pause-b.png");if(frame.isFile()){Bitmap bitmap=BitmapFactory.decodeFile(frame.getAbsolutePath());if(bitmap!=null){ImageView video=new ImageView(app);video.setImageBitmap(bitmap);video.setScaleType(ImageView.ScaleType.FIT_CENTER);scene.addView(video,new FrameLayout.LayoutParams(-1,-1));}}
   PlayerBarRegressionTest.Actions actions=new PlayerBarRegressionTest.Actions();PlayerBar bar=new PlayerBar(app,actions);scene.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
   PlaybackHud hud=new PlaybackHud(app);hud.update("1920×1080 · 源 30 fps · 4.2 Mbps");hud.setVisibility(View.VISIBLE);FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);hp.topMargin=36;hp.rightMargin=50;scene.addView(hud,hp);
   bar.focusControls();for(int i=0;i<6;i++)bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_DPAD_CENTER);bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("混合",bar.focusedLabel());assertEquals(0,actions.mode);
   ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(500));scene.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));scene.layout(0,0,1920,1080);
   Bitmap image=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);scene.draw(new Canvas(image));File out=new File("build/previews/native-settings.png");out.getParentFile().mkdirs();try(FileOutputStream stream=new FileOutputStream(out)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,stream));}image.recycle();
   assertEquals(260,bar.getHeight());assertEquals(820,bar.getTop());bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("横屏",bar.focusedLabel());assertEquals("Moving focus cannot commit a mode",0,actions.mode);bar.key(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,actions.mode);assertEquals(1,actions.dismissals);assertFalse(bar.isRemoteFocused());assertEquals(0,actions.plays+actions.seeks);
  }finally{controller.pause().stop().destroy();}
 }
}
