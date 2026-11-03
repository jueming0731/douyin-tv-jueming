package org.tv.douyin.qa;

import android.view.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.tv.douyin.patch.TvControls;
import org.tv.douyin.patch.PlayerBar;
import org.tv.douyin.patch.PlaybackHud;
import java.time.Duration;
import static org.junit.Assert.*;

/** Local protocol fixture only; social listeners are counters, never actual requests. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class SocialMenuIntegrationTest {
 private ActivityController<SocialActionsRegressionTest.FixtureActivity> controller;
 private SocialActionsRegressionTest.FixtureActivity app;
 @Before public void start(){f.b.a.a.a.b.e0.a.teen=false;controller=Robolectric.buildActivity(SocialActionsRegressionTest.FixtureActivity.class).setup().windowFocusChanged(true);app=controller.get();TvControls.install(app);ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(800));layout(app.getWindow().getDecorView());}
 @After public void stop(){TvControls.release(app);controller.pause().stop().destroy();}
 private void press(int code){TvControls.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,code));TvControls.key(app,new KeyEvent(KeyEvent.ACTION_UP,code));ShadowLooper.shadowMainLooper().idle();}
 private PlayerBar open(int code){press(code);PlayerBar bar=find(app.getWindow().getDecorView(),PlayerBar.class);assertNotNull(bar);assertTrue("Menu opens the unified bottom surface",bar.isRemoteFocused());assertEquals("点赞",bar.focusedLabel());layout(app.getWindow().getDecorView());return bar;}
 private static void layout(View v){v.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));v.layout(0,0,1920,1080);}
 private static <T> T find(View v,Class<T> type){if(type.isInstance(v))return type.cast(v);if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){T found=find(((ViewGroup)v).getChildAt(i),type);if(found!=null)return found;}return null;}
 @Test public void menuOpensLikeFocusAndHudWithoutSubmitting(){PlayerBar bar=open(KeyEvent.KEYCODE_MENU);PlaybackHud hud=find(app.getWindow().getDecorView(),PlaybackHud.class);assertEquals(View.VISIBLE,hud.getVisibility());ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(5));assertTrue(bar.isRemoteFocused());assertEquals(0,app.first.likeCalls+app.first.favoriteCalls+app.second.likeCalls+app.second.favoriteCalls+app.pager.transitions);}
 @Test public void rightWhilePlayingOnlySeeksAndNeverOpensSocialMenu(){press(KeyEvent.KEYCODE_DPAD_RIGHT);PlayerBar bar=find(app.getWindow().getDecorView(),PlayerBar.class);assertFalse(bar.isRemoteFocused());assertEquals(0,app.first.likeCalls+app.first.favoriteCalls+app.pager.transitions);}
 @Test public void explicitLikeUsesOneNativeListenerAndLeavesMenuOpen(){PlayerBar bar=open(KeyEvent.KEYCODE_MENU);press(KeyEvent.KEYCODE_DPAD_CENTER);assertTrue(bar.isRemoteFocused());assertEquals(1,app.first.likeCalls);assertEquals(0,app.second.likeCalls+app.pager.transitions);assertEquals("已点赞",bar.focusedLabel());}
 @Test public void favoriteUsesCurrentNativeListenerWithoutClosing(){PlayerBar bar=open(KeyEvent.KEYCODE_MENU);press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_CENTER);assertTrue(bar.isRemoteFocused());assertEquals(1,app.first.favoriteCalls);assertEquals(0,app.second.favoriteCalls);assertEquals("已收藏",bar.focusedLabel());}
 @Test public void menuSnapshotCannotSubmitForAVideoThatAdvanced(){PlayerBar bar=open(KeyEvent.KEYCODE_MENU);app.pager.f(1,true);press(KeyEvent.KEYCODE_DPAD_CENTER);assertTrue(bar.isRemoteFocused());assertEquals(0,app.first.likeCalls+app.second.likeCalls);}
 @Test public void oneBackOnlyClosesMenuAndHudWithoutExiting(){PlayerBar bar=open(KeyEvent.KEYCODE_MENU);press(KeyEvent.KEYCODE_BACK);assertFalse(bar.isRemoteFocused());assertFalse(app.isFinishing());assertEquals(View.GONE,find(app.getWindow().getDecorView(),PlaybackHud.class).getVisibility());assertEquals(0,app.first.likeCalls+app.first.favoriteCalls+app.pager.transitions);press(KeyEvent.KEYCODE_BACK);assertTrue("Fixture has no navigation sidebar, so next Back reaches native exit",app.isFinishing());}
 @Test public void unfocusedActivityCannotOperateBehindNativeDialog(){PlayerBar bar=open(KeyEvent.KEYCODE_MENU);controller.windowFocusChanged(false);for(int code:new int[]{KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_CENTER}){assertFalse(TvControls.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,code)));TvControls.key(app,new KeyEvent(KeyEvent.ACTION_UP,code));}ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(1));assertFalse(bar.isRemoteFocused());assertEquals(0,app.pager.transitions+app.first.likeCalls+app.first.favoriteCalls);}
 @Test public void heldConfirmCannotRepeatLikeRequests(){open(KeyEvent.KEYCODE_MENU);TvControls.key(app,new KeyEvent(1,1,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0));for(int i=1;i<6;i++)TvControls.key(app,new KeyEvent(1,i+1,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,i));TvControls.key(app,new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));ShadowLooper.shadowMainLooper().idle();assertEquals(1,app.first.likeCalls);assertEquals(0,app.first.favoriteCalls+app.second.likeCalls);}
 @Test public void physicalMediaPlayPauseNeverActsAsLikeConfirmation(){PlayerBar bar=open(KeyEvent.KEYCODE_MENU);press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);assertEquals(0,app.first.likeCalls+app.second.likeCalls+app.first.favoriteCalls+app.second.favoriteCalls);assertTrue(bar.isRemoteFocused());assertEquals("点赞",bar.focusedLabel());}
 @Test public void tvSpecificMenuKeysOpenAndCloseTheSameSurface(){for(int code:new int[]{KeyEvent.KEYCODE_TV_CONTENTS_MENU,KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU}){PlayerBar bar=open(code);press(code);assertFalse(bar.isRemoteFocused());}assertEquals(0,app.first.likeCalls+app.first.favoriteCalls);}
 @Test public void arrowsNeverLeaveMenuOrSwitchVideo(){PlayerBar bar=open(KeyEvent.KEYCODE_MENU);for(int i=0;i<8;i++){press(KeyEvent.KEYCODE_DPAD_UP);press(KeyEvent.KEYCODE_DPAD_DOWN);}assertTrue(bar.isRemoteFocused());assertEquals(0,app.pager.transitions);press(KeyEvent.KEYCODE_MENU);press(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals(1,app.pager.transitions);assertEquals(0,app.first.likeCalls+app.first.favoriteCalls);}
 @Test public void nonhomeMainCannotOpenShortVideoMenuOrLikeRetainedHomeVideo(){
  app.j.V=8;app.j.Q=new Object();assertEquals(View.VISIBLE,app.pager.getVisibility());
  for(int code:new int[]{KeyEvent.KEYCODE_MENU,KeyEvent.KEYCODE_TV_CONTENTS_MENU,KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU}){
   assertFalse("Native live page owns its menu key",TvControls.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,code)));
   assertFalse(TvControls.key(app,new KeyEvent(KeyEvent.ACTION_UP,code)));
  }
  assertFalse(find(app.getWindow().getDecorView(),PlayerBar.class).isRemoteFocused());
  assertEquals(View.GONE,find(app.getWindow().getDecorView(),PlaybackHud.class).getVisibility());
  assertEquals(0,app.first.likeCalls+app.first.favoriteCalls+app.second.likeCalls+app.second.favoriteCalls+app.pager.transitions);
 }
 @Test public void authorEntryIsExplicitAndClosesBarAfterNativeDispatch(){PlayerBar bar=open(KeyEvent.KEYCODE_MENU);for(int i=0;i<3;i++)press(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("作者作品",bar.focusedLabel());assertEquals(0,app.first.authorCalls);press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,app.first.authorCalls);assertEquals(0,app.second.authorCalls);assertFalse(bar.isRemoteFocused());assertEquals(View.GONE,find(app.getWindow().getDecorView(),PlaybackHud.class).getVisibility());}

}
