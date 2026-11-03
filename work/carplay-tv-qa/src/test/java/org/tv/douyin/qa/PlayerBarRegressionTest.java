package org.tv.douyin.qa;

import android.app.Activity;
import android.content.Context;
import android.os.SystemClock;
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
import org.tv.douyin.patch.QualityPolicy;
import java.time.Duration;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi",shadows=PlayerBarRegressionTest.DecodedPlayback.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerBarRegressionTest {
 private ActivityController<Activity> controller;private Activity activity;private PlayerBar bar;private Actions actions;
 @Before public void start(){controller=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);activity=controller.get();actions=new Actions();DecodedPlayback.available=true;DecodedPlayback.session=1;bar=new PlayerBar(activity,actions);FrameLayout host=new FrameLayout(activity);host.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));activity.setContentView(host);layout(host);}
 private void layout(View view){view.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));view.layout(0,0,1920,1080);}
 @After public void stop(){controller.pause().stop().destroy();}
 @Test public void everyOpeningStartsAtLikeIncludingWhenLikeIsUnavailable(){bar.focusControls();assertEquals("点赞",bar.focusedLabel());bar.key(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,actions.likes);assertTrue(bar.isRemoteFocused());bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("评论",bar.focusedLabel());bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("收藏",bar.focusedLabel());bar.exitFocus();actions.canLike=false;bar.focusControls();assertEquals("点赞",bar.focusedLabel());bar.key(KeyEvent.KEYCODE_ENTER);assertEquals("Unavailable like does not silently jump to a different action",1,actions.likes);assertTrue(bar.isRemoteFocused());}
 @Test public void allDirectionBoundariesAreConsumedWithoutSeekingOrDismissing(){bar.focusControls();for(int i=0;i<20;i++){assertTrue(bar.key(KeyEvent.KEYCODE_DPAD_UP));assertTrue(bar.key(KeyEvent.KEYCODE_DPAD_DOWN));assertTrue(bar.key(KeyEvent.KEYCODE_DPAD_LEFT));}assertEquals("播放 / 暂停",bar.focusedLabel());for(int i=0;i<20;i++)assertTrue(bar.key(KeyEvent.KEYCODE_DPAD_RIGHT));assertEquals("设置",bar.focusedLabel());assertTrue(bar.isRemoteFocused());assertEquals(0,actions.seeks+actions.plays+actions.dismissals);}
 @Test public void focusedPanelDoesNotExpireAndDoesNotChangePlaybackState(){bar.focusControls();ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(10));assertTrue(bar.isRemoteFocused());assertEquals(View.VISIBLE,bar.getVisibility());assertEquals(0,actions.plays);}
 @Test public void settingsExpandInPlaceAndArrowsDoNotCommit(){bar.focusControls();for(int i=0;i<6;i++)bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_ENTER);assertTrue(bar.isExpanded());assertEquals("循环当前",bar.focusedLabel());bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("自动连播",bar.focusedLabel());assertEquals(0,actions.autoChanges);assertTrue(bar.isRemoteFocused());bar.key(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,actions.autoChanges);assertTrue(actions.autoNext);assertFalse(bar.isRemoteFocused());assertEquals(1,actions.dismissals);assertEquals(0,actions.plays);}
 @Test public void backCancelsUnconfirmedSettingsAndConsumesOnlyThisPanel(){bar.focusControls();for(int i=0;i<6;i++)bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_ENTER);bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);assertTrue(bar.key(KeyEvent.KEYCODE_BACK));assertFalse(bar.isRemoteFocused());assertEquals(0,actions.autoChanges+actions.plays+actions.seeks);assertEquals(1,actions.dismissals);assertFalse(bar.key(KeyEvent.KEYCODE_BACK));}
 @Test public void qualityIsExplicitAndAppliedOnlyAtConfirmation(){bar.focusControls();for(int i=0;i<5;i++)bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_ENTER);assertTrue(bar.isExpanded());assertEquals("1080P",bar.focusedLabel());bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals("720P",bar.focusedLabel());assertEquals(1080,actions.quality);bar.key(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(720,actions.quality);assertEquals(1,actions.qualityChanges);assertEquals(1,actions.dismissals);assertFalse(bar.isRemoteFocused());}
 @Test public void qhdSelectionIsExplicitAndReopeningAnchorsToIt(){bar.focusControls();for(int i=0;i<5;i++)bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_ENTER);bar.key(KeyEvent.KEYCODE_DPAD_LEFT);assertEquals("2K",bar.focusedLabel());assertEquals(1080,actions.quality);bar.key(KeyEvent.KEYCODE_ENTER);assertEquals(1440,actions.quality);assertFalse(bar.isRemoteFocused());bar.focusControls();for(int i=0;i<5;i++)bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_ENTER);assertEquals("2K",bar.focusedLabel());bar.key(KeyEvent.KEYCODE_DPAD_LEFT);assertEquals("最高可用",bar.focusedLabel());assertEquals(1440,actions.quality);bar.key(KeyEvent.KEYCODE_BACK);assertEquals(1440,actions.quality);}
 @Test public void detailDirectionBoundariesCannotEscapeToVideo(){bar.focusControls();for(int i=0;i<6;i++)bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_ENTER);for(int i=0;i<20;i++)bar.key(KeyEvent.KEYCODE_DPAD_DOWN);assertTrue(bar.isRemoteFocused());assertEquals(0,actions.dismissals+actions.seeks+actions.plays);for(int i=0;i<20;i++)bar.key(KeyEvent.KEYCODE_DPAD_UP);assertTrue(bar.isRemoteFocused());assertEquals(0,actions.dismissals+actions.seeks+actions.plays);}
 @Test public void fastReopenCancelsPreviousCloseCompletion(){bar.focusControls();bar.exitFocus();bar.focusControls();ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(1));assertEquals(View.VISIBLE,bar.getVisibility());assertEquals(1f,bar.getAlpha(),.001f);assertEquals(0f,bar.getTranslationY(),.001f);assertEquals("点赞",bar.focusedLabel());assertTrue(bar.isRemoteFocused());}
 @Test public void progressOnlyNeverReceivesMenuFocus(){bar.focusControls();bar.exitFocus();bar.showProgress();ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(1));assertFalse(bar.isRemoteFocused());assertEquals(View.VISIBLE,bar.getVisibility());assertEquals("",bar.focusedLabel());assertFalse(bar.key(KeyEvent.KEYCODE_DPAD_LEFT));assertEquals(0,actions.seeks);}
 @Test public void playButtonOnlyTogglesWhenExplicitlyActivated(){bar.focusControls();bar.key(KeyEvent.KEYCODE_DPAD_LEFT);bar.key(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,actions.plays);assertTrue(bar.isRemoteFocused());assertFalse("Owner routes physical media key",bar.key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));}
 @Test public void cleanIsAppliedOnceAndClosesWithNoPauseSideEffect(){bar.focusControls();bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_DPAD_RIGHT);bar.key(KeyEvent.KEYCODE_DPAD_CENTER);assertTrue(actions.clean);assertEquals(1,actions.cleanChanges);assertEquals(1,actions.dismissals);assertEquals(0,actions.plays);assertFalse(bar.isRemoteFocused());}
 @Test public void touchSeekOccursOnlyOnReleaseAndClampsToDuration(){bar.showProgress();layout(activity.findViewById(android.R.id.content));View timeline=findDescription(bar,"视频进度");assertNotNull(timeline);long now=SystemClock.uptimeMillis();send(timeline,now,MotionEvent.ACTION_DOWN,timeline.getWidth()/2f);send(timeline,now,MotionEvent.ACTION_MOVE,timeline.getWidth()*.8f);assertEquals(0,actions.absoluteSeeks);send(timeline,now,MotionEvent.ACTION_UP,timeline.getWidth()*1.2f);assertEquals(1,actions.absoluteSeeks);assertEquals(100000,actions.absoluteTarget);}
 @Test public void canceledOrUnpairedTouchNeverSeeks(){bar.showProgress();layout(activity.findViewById(android.R.id.content));View timeline=findDescription(bar,"视频进度");long now=SystemClock.uptimeMillis();send(timeline,now,MotionEvent.ACTION_UP,50);assertEquals(0,actions.absoluteSeeks);send(timeline,now,MotionEvent.ACTION_DOWN,50);send(timeline,now,MotionEvent.ACTION_CANCEL,60);send(timeline,now,MotionEvent.ACTION_UP,70);assertEquals(0,actions.absoluteSeeks);}
 @Test public void dragCannotSeekANewPlaybackSession(){bar.showProgress();layout(activity.findViewById(android.R.id.content));View timeline=findDescription(bar,"视频进度");long now=SystemClock.uptimeMillis();send(timeline,now,MotionEvent.ACTION_DOWN,50);DecodedPlayback.session++;send(timeline,now,MotionEvent.ACTION_UP,70);assertEquals(0,actions.absoluteSeeks);}
 @Test public void unknownClockDoesNotInventTimeOrBeginSeeking(){DecodedPlayback.available=false;bar.showProgress();layout(activity.findViewById(android.R.id.content));assertNotNull(findDescription(bar,"播放时间 — / —"));View timeline=findDescription(bar,"视频进度");long now=SystemClock.uptimeMillis();send(timeline,now,MotionEvent.ACTION_DOWN,50);DecodedPlayback.available=true;send(timeline,now,MotionEvent.ACTION_UP,70);assertEquals(0,actions.absoluteSeeks);}
 @Test public void hidingTheBarCancelsItsInFlightTouch(){bar.showProgress();layout(activity.findViewById(android.R.id.content));View timeline=findDescription(bar,"视频进度");long now=SystemClock.uptimeMillis();send(timeline,now,MotionEvent.ACTION_DOWN,50);bar.dismissImmediately();bar.showProgress();send(timeline,now,MotionEvent.ACTION_UP,70);assertEquals(0,actions.absoluteSeeks);}
 @Test public void closingMenuCancelsTouchBeforeFadeCompletes(){bar.focusControls();layout(activity.findViewById(android.R.id.content));View timeline=findDescription(bar,"视频进度");long now=SystemClock.uptimeMillis();send(timeline,now,MotionEvent.ACTION_DOWN,50);bar.exitFocus();send(timeline,now,MotionEvent.ACTION_UP,70);assertEquals("No seek may escape through fading menu pixels",0,actions.absoluteSeeks);}
 @Test public void hudUsesUnknownMarkersRatherThanSampleData(){PlaybackHud hud=new PlaybackHud(activity);hud.update(0,0,Float.NaN,0);assertEquals("—  ·  — fps  ·  — Mbps",hud.getText().toString());hud.update(1920,1080,29.97f,4200000);assertEquals("1920×1080  ·  30.0 fps  ·  4.2 Mbps",hud.getText().toString());assertEquals("HUD visibility is explicitly owned by menu lifecycle",View.GONE,hud.getVisibility());}
 private void send(View target,long now,int action,float x){MotionEvent event=MotionEvent.obtain(now,now+20,action,x,5,0);target.dispatchTouchEvent(event);event.recycle();}
 private View findDescription(View view,String text){if(text.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){View result=findDescription(((ViewGroup)view).getChildAt(i),text);if(result!=null)return result;}return null;}
 @Implements(value=QualityPolicy.class,isInAndroidSdk=false)
 public static class DecodedPlayback {
  @Implementation public static int position(){throw new AssertionError("Rendering must never use a blocking native position getter");}
  @Implementation public static int duration(){throw new AssertionError("Rendering must never use a blocking native duration getter");}
  static boolean available=true;static long session=1;
  @Implementation public static QualityPolicy.PlaybackSnapshot playbackSnapshot(){return new QualityPolicy.PlaybackSnapshot(25000,100000,available,session);}
  @Implementation public static boolean isPaused(){return false;}
  @Implementation public static int getQuality(Context context){return 1080;}
  @Implementation public static int width(){return 1920;}
  @Implementation public static int height(){return 1080;}
 }
 static final class Actions implements PlayerBar.Actions {
  int plays,seeks,seekTotal,absoluteSeeks,absoluteTarget,fullscreenChanges,autoChanges,cleanChanges,likes,favorites,dismissals,qualityChanges,quality=1080,mode;boolean fullscreen,autoNext,clean,canLike=true,crop,pointer;
  public void play(){plays++;}public void seek(int delta){seeks++;seekTotal+=delta;}public void seekTo(int value){absoluteSeeks++;absoluteTarget=value;}
  public boolean autoNext(){return autoNext;}public void autoNext(boolean value){autoNext=value;autoChanges++;}public boolean clean(){return clean;}public void clean(boolean value){clean=value;cleanChanges++;}
  public boolean fullscreen(){return fullscreen;}public void fullscreen(boolean value){fullscreen=value;fullscreenChanges++;}public void settings(){}public void interacted(){}
  public boolean canLike(){return canLike;}public boolean canFavorite(){return true;}public void like(){likes++;}public void favorite(){favorites++;}public void dismiss(){dismissals++;}
  public int quality(){return quality;}public void quality(int value){quality=value;qualityChanges++;}public int mode(){return mode;}public void mode(int value){mode=value;}public boolean crop(){return crop;}public void crop(boolean value){crop=value;}public boolean pointer(){return pointer;}public void pointer(boolean value){pointer=value;}
 }
}
