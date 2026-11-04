package org.tv.douyin.qa;

import android.app.Activity;
import android.app.Dialog;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import androidx.viewpager2.widget.ViewPager2;
import com.ss.android.ugc.aweme.profile.api.UserManager;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.AutoAdvance;
import org.tv.douyin.patch.QualityPolicy;
import org.tv.douyin.patch.TvControls;
import static org.junit.Assert.*;

/**
 * v5 key routing of the real TvControls host on a CarPlayMainActivity-shaped fixture (spec key
 * table, screens 01/02/06/10). The player is a probe: togglePlayback/isPaused/seekBy are recorded,
 * so these tests prove which command a key produces, never that a decoder paused or seeked.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi",shadows=TvControlsRegressionTest.PlaybackProbe.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class TvControlsRegressionTest {
 private ActivityController<MainActivityFixture> controller;
 private MainActivityFixture app;
 @Before public void start(){
  PlaybackProbe.reset();UserManager.reset();UserManager.inst().logged=true;UserManager.inst().user=new UserManager.User();
  controller=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);app=controller.get();
  TvControls.install(app);layout();idle(800);
 }
 @After public void stop(){TvControls.release(app);controller.pause().stop().destroy();UserManager.reset();PlaybackProbe.reset();}
 private void layout(){View root=app.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));root.layout(0,0,1920,1080);ShadowLooper.shadowMainLooper().idle();}
 private static void idle(long ms){ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(ms));}
 private static long now(){return SystemClock.uptimeMillis();}
 private boolean down(long downTime,int code,int repeat){return app.dispatchKeyEvent(new KeyEvent(downTime,now(),KeyEvent.ACTION_DOWN,code,repeat));}
 private boolean up(long downTime,int code){return app.dispatchKeyEvent(new KeyEvent(downTime,now(),KeyEvent.ACTION_UP,code,0));}
 private void press(int code){long t=now();down(t,code,0);up(t,code);ShadowLooper.shadowMainLooper().idle();}
 private TextView shown(String text){return find(app.getWindow().getDecorView(),text);}
 private static TextView find(View v,String value){if(v instanceof TextView&&value.contentEquals(((TextView)v).getText())&&v.isShown())return(TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView r=find(g.getChildAt(i),value);if(r!=null)return r;}}return null;}
 /** 设置 is a tail row of the channel list that no fixture or other layer shows. */
 private boolean channelListOpen(){return shown("设置")!=null;}

 // ---- ↑ ↓: one video per press, hints at the ends

 @Test public void oneDownPressMovesExactlyOneVideoAndItsUpIsSwallowed(){
  long t=now();assertTrue(down(t,KeyEvent.KEYCODE_DPAD_DOWN,0));assertTrue("Paired UP never reaches the native page",up(t,KeyEvent.KEYCODE_DPAD_DOWN));
  assertEquals(1,app.pager.getCurrentItem());assertEquals(1,app.pager.transitions);
 }
 @Test public void heldDownNeverSkipsVideos(){
  long t=now();down(t,KeyEvent.KEYCODE_DPAD_DOWN,0);for(int n=1;n<8;n++){idle(60);assertTrue(down(t,KeyEvent.KEYCODE_DPAD_DOWN,n));}up(t,KeyEvent.KEYCODE_DPAD_DOWN);
  assertEquals(1,app.pager.transitions);
 }
 @Test public void endsOfTheFeedHintInsteadOfMoving(){
  press(KeyEvent.KEYCODE_DPAD_UP);assertEquals(0,app.pager.transitions);assertNotNull(shown("已经是第一条"));
  app.feed.count=1;press(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals(0,app.pager.transitions);assertNotNull(shown("正在加载更多"));
  press(KeyEvent.KEYCODE_CHANNEL_DOWN);assertEquals(0,app.pager.transitions);
 }
 @Test public void channelKeysSwitchLikeArrows(){press(KeyEvent.KEYCODE_CHANNEL_DOWN);assertEquals(1,app.pager.getCurrentItem());press(KeyEvent.KEYCODE_CHANNEL_UP);assertEquals(0,app.pager.getCurrentItem());}
 @Test public void doubleHookDispatchOfTheSameEventActsOnce(){
  // CarPlayMainActivity extends AmeSSActivity: both added dispatchKeyEvent hooks see one KeyEvent.
  long t=now();KeyEvent d=new KeyEvent(t,t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN,0);
  assertTrue(TvControls.key(app,d));assertTrue(TvControls.key(app,d));assertEquals(1,app.pager.transitions);
  KeyEvent u=new KeyEvent(t,t+40,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN,0);
  assertTrue(TvControls.key(app,u));assertTrue("Second pass returns the remembered result",TvControls.key(app,u));
  KeyEvent volume=new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_VOLUME_UP);assertFalse(TvControls.key(app,volume));assertFalse(TvControls.key(app,volume));
 }
 @Test public void volumeKeyRemainsAvailableToSystem(){assertFalse(TvControls.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_VOLUME_UP)));}

 // ---- OK: short = pause/resume, long (>= 500 ms) = like, never both

 @Test public void shortOkTogglesPlaybackOnce(){
  long t=now();assertTrue(down(t,KeyEvent.KEYCODE_DPAD_CENTER,0));assertEquals("Pause waits for the release",0,PlaybackProbe.toggles);
  idle(120);assertTrue(up(t,KeyEvent.KEYCODE_DPAD_CENTER));assertEquals(1,PlaybackProbe.toggles);assertTrue(PlaybackProbe.paused);
  idle(600);assertNull("A short press is never a like",shown("这条视频暂不支持点赞"));
  press(KeyEvent.KEYCODE_ENTER);assertEquals(2,PlaybackProbe.toggles);assertFalse(PlaybackProbe.paused);
 }
 @Test public void heldOkLikesAfterHalfASecondAndItsReleaseNeverPauses(){
  long t=now();down(t,KeyEvent.KEYCODE_DPAD_CENTER,0);idle(600);
  assertNotNull("The fixture has no native item, so the like path reports it honestly",shown("这条视频暂不支持点赞"));
  assertTrue(up(t,KeyEvent.KEYCODE_DPAD_CENTER));assertEquals(0,PlaybackProbe.toggles);
 }
 @Test public void releaseAfterHalfASecondCountsAsLongPressEvenWithoutTheTimer(){
  long t=now();down(t,KeyEvent.KEYCODE_DPAD_CENTER,0);
  assertTrue(app.dispatchKeyEvent(new KeyEvent(t,t+700,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0)));
  assertEquals(0,PlaybackProbe.toggles);assertNotNull(shown("这条视频暂不支持点赞"));
 }
 @Test public void repeatedOkWhileHeldLikesOnceAndNeverToggles(){
  long t=now();down(t,KeyEvent.KEYCODE_DPAD_CENTER,0);
  for(int n=1;n<6;n++)assertTrue(app.dispatchKeyEvent(new KeyEvent(t,t+500+n*50,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,n)));
  up(t,KeyEvent.KEYCODE_DPAD_CENTER);idle(600);assertEquals(0,PlaybackProbe.toggles);assertNotNull(shown("这条视频暂不支持点赞"));
 }
 @Test public void loggedOutLongPressAsksForLoginInsteadOfLiking(){
  UserManager.inst().logged=false;long t=now();down(t,KeyEvent.KEYCODE_DPAD_CENTER,0);idle(600);up(t,KeyEvent.KEYCODE_DPAD_CENTER);
  assertEquals(0,PlaybackProbe.toggles);assertNull(shown("这条视频暂不支持点赞"));
 }
 @Test public void mediaKeysPauseAndResumeWithoutLiking(){
  press(KeyEvent.KEYCODE_MEDIA_PLAY);assertEquals("PLAY while playing does nothing",0,PlaybackProbe.toggles);
  press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);assertEquals(1,PlaybackProbe.toggles);
  press(KeyEvent.KEYCODE_MEDIA_PAUSE);assertEquals("PAUSE while paused does nothing",1,PlaybackProbe.toggles);
  long t=now();down(t,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,0);idle(700);up(t,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
  assertEquals(2,PlaybackProbe.toggles);assertNull("Holding play/pause is not a like",shown("这条视频暂不支持点赞"));
 }

 // ---- ← →: ±10 s, held keys repeat every 180 ms and accelerate

 @Test public void leftRightSeekTenSecondsAndHeldKeysAccelerate(){
  press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_LEFT);
  assertEquals(java.util.Arrays.asList(10000,-10000),PlaybackProbe.seeks);PlaybackProbe.seeks.clear();
  long t=now();down(t,KeyEvent.KEYCODE_DPAD_RIGHT,0);
  for(int n=1;n<=31;n++){idle(n==1||n==12||n==30?200:20);down(t,KeyEvent.KEYCODE_DPAD_RIGHT,n);}
  up(t,KeyEvent.KEYCODE_DPAD_RIGHT);
  assertEquals("Repeats inside 180 ms are dropped",Integer.valueOf(10000),PlaybackProbe.seeks.get(0));
  assertTrue(PlaybackProbe.seeks.contains(10000));assertTrue(PlaybackProbe.seeks.contains(20000));assertTrue(PlaybackProbe.seeks.contains(30000));
  assertTrue(PlaybackProbe.seeks.size()<=6);assertEquals(0,app.pager.transitions);
 }

 // ---- BACK / MENU: layers

 @Test public void backOnTheMainFeedOpensTheChannelListNotExit(){
  assertFalse(AutoAdvance.isInteractionBlocked());press(KeyEvent.KEYCODE_BACK);idle(250);
  assertTrue(channelListOpen());assertFalse(app.isFinishing());assertTrue("Open layers block auto-advance",AutoAdvance.isInteractionBlocked());
  press(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals("↑↓ belong to the list",0,app.pager.transitions);
  press(KeyEvent.KEYCODE_BACK);idle(250);assertNotNull(shown("退出抖音？"));assertTrue(channelListOpen());
  press(KeyEvent.KEYCODE_BACK);idle(250);assertNull(shown("退出抖音？"));assertTrue(channelListOpen());assertFalse(app.isFinishing());
 }
 @Test public void exitNeedsListThenConfirmThenExit(){
  press(KeyEvent.KEYCODE_BACK);idle(250);press(KeyEvent.KEYCODE_BACK);idle(250);
  press(KeyEvent.KEYCODE_DPAD_CENTER);idle(250);assertFalse("取消 is the default",app.isFinishing());assertTrue(channelListOpen());
  press(KeyEvent.KEYCODE_BACK);idle(250);press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_CENTER);assertTrue(app.isFinishing());
 }
 @Test public void heldBackThatOpenedTheListNeverRepeatsIntoIt(){
  long t=now();assertTrue(down(t,KeyEvent.KEYCODE_BACK,0));idle(250);assertTrue(channelListOpen());
  for(int n=1;n<6;n++){idle(50);assertTrue(down(t,KeyEvent.KEYCODE_BACK,n));}
  assertTrue(up(t,KeyEvent.KEYCODE_BACK));idle(250);
  assertNull("The held BACK must not also open the exit dialog",shown("退出抖音？"));assertTrue(channelListOpen());assertFalse(app.isFinishing());
 }
 @Test public void menuOpensThePanelWhoseArrowsNeverSwitchVideoAndMenuClosesIt(){
  press(KeyEvent.KEYCODE_MENU);idle(250);assertTrue(AutoAdvance.isInteractionBlocked());
  press(KeyEvent.KEYCODE_DPAD_DOWN);press(KeyEvent.KEYCODE_DPAD_UP);assertEquals(0,app.pager.transitions);
  press(KeyEvent.KEYCODE_MENU);idle(250);assertFalse(AutoAdvance.isInteractionBlocked());
  press(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals(1,app.pager.transitions);
 }
 @Test public void menuInsideTheListSwapsToThePanel(){
  press(KeyEvent.KEYCODE_BACK);idle(250);press(KeyEvent.KEYCODE_MENU);idle(250);
  assertFalse(channelListOpen());assertTrue(AutoAdvance.isInteractionBlocked());
 }

 // ---- pages that are not a short-video feed

 @Test public void pagerWithoutTheNativeFeedAdapterNeverGetsShortVideoKeys(){
  app.pager.setAdapter(new ViewPager2.Adapter());layout();idle(200);
  press(KeyEvent.KEYCODE_DPAD_DOWN);idle(250);assertEquals("A live/grid pager is not the feed",0,app.pager.transitions);
  assertTrue("Any navigation key on a native grid brings the channel list",channelListOpen());
 }
 @Test public void nonFeedMainPageOpensTheChannelListByItself(){
  app.j.V=8;app.j.Q=new Object();app.pager.setVisibility(View.GONE);layout();
  idle(2000);assertTrue(channelListOpen());assertNull("No feed, no 当前视频 row",shown("当前视频"));assertFalse(app.isFinishing());
 }
 @Test public void consentOverlayIsNeverCoveredByTheBackdropOrAnAutomaticList(){
  showPrivacy();app.j.V=8;app.j.Q=new Object();app.pager.setVisibility(View.GONE);layout();idle(7000);
  assertFalse("The channel list must not open over the native consent",channelListOpen());
  View overlay=app.findViewById(android.R.id.content).findViewWithTag("carplay-tv-overlay");assertNotNull(overlay);
  assertEquals("Opaque backdrop stays hidden while consent shows",View.GONE,((ViewGroup)overlay).getChildAt(0).getVisibility());
  assertTrue(shown("同意").isShown());
 }

 // ---- input ownership

 @Test public void unfocusedActivityNeverSwitchesTheBackgroundFeed(){controller.windowFocusChanged(false);press(KeyEvent.KEYCODE_DPAD_DOWN);press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(0,app.pager.transitions);assertEquals(0,PlaybackProbe.toggles);}
 @Test public void returningFromAChildActivityKeepsTheOpenLayer(){
  press(KeyEvent.KEYCODE_BACK);idle(250);assertTrue(channelListOpen());
  ActivityController<MainActivityFixture> child=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);
  try{TvControls.install(child.get());idle(300);controller.windowFocusChanged(true);TvControls.install(app);idle(300);assertTrue("A paused host keeps its layers",channelListOpen());}
  finally{TvControls.release(child.get());child.pause().stop().destroy();}
 }
 @Test public void privacyConsentCannotControlBackgroundVideo(){
  showPrivacy();layout();press(KeyEvent.KEYCODE_DPAD_DOWN);press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_CENTER);
  assertEquals("Consent navigation must never move background recommendations",0,app.pager.transitions);
  assertEquals("OK must choose one consent button exactly once",1,agreeClicks+refuseClicks);assertFalse(app.isFinishing());
 }
 @Test public void consentIsNeverAutomaticallyAccepted(){showPrivacy();layout();idle(8000);assertEquals(0,agreeClicks+refuseClicks);}
 @Test public void privacyOverlayKeepsAsyncMediaUpgradesDisabledAcrossTicks()throws Exception{
  showPrivacy();layout();app.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();
  java.lang.reflect.Field visible=QualityPolicy.class.getDeclaredField("sourceUpgradeVisible");visible.setAccessible(true);
  assertFalse("Layout blocks media replacement behind privacy",visible.getBoolean(null));
  idle(3000);assertFalse("Periodic maintenance must retain top privacy layer ownership",visible.getBoolean(null));
  assertTrue("Consent blocks auto-advance",AutoAdvance.isInteractionBlocked());assertEquals(0,agreeClicks+refuseClicks+app.pager.transitions);
 }
 @Test public void dialogWindowConsentNeedsExplicitRemoteChoice()throws Exception{
  PrivacyDialogFixture dialog=new PrivacyDialogFixture(app);dialog.show();bindPrivacy(dialog);ShadowLooper.shadowMainLooper().idle();
  assertEquals(0,dialog.accepted+dialog.declined);
  dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT));
  dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));
  assertEquals("Right chooses original decline, never implicit consent",1,dialog.declined);assertEquals(0,dialog.accepted);assertEquals(0,app.pager.transitions);dialog.dismiss();
 }
 @Test public void leftThenConfirmCanAcceptOriginalDialog()throws Exception{
  PrivacyDialogFixture dialog=new PrivacyDialogFixture(app);dialog.show();bindPrivacy(dialog);
  dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT));dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_LEFT));assertEquals(0,dialog.accepted);
  dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));
  assertEquals(1,dialog.accepted);assertEquals(0,dialog.declined);dialog.dismiss();
 }
 @Test public void hintIsOneTopPillAndNeverAToast(){
  TvControls.hint(app,"测试提示");TextView pill=shown("测试提示");assertNotNull(pill);
  int[] xy=new int[2];layout();pill.getLocationInWindow(xy);assertEquals(72,xy[1]);assertEquals(1920,2*xy[0]+pill.getWidth(),2);
  assertNull(org.robolectric.shadows.ShadowToast.getLatestToast());idle(3000);assertNull(shown("测试提示"));
 }

 private int agreeClicks,refuseClicks;
 private void showPrivacy(){
  FrameLayout content=app.findViewById(android.R.id.content);FrameLayout overlay=new FrameLayout(app);overlay.setId(0x7f0a00bf);overlay.setBackgroundColor(0xfff8f8f8);
  LinearLayout modal=new LinearLayout(app);modal.setOrientation(LinearLayout.VERTICAL);TextView title=new TextView(app);title.setText("个人隐私弹窗");modal.addView(title);
  TextView copy=new TextView(app);copy.setText("请阅读用户协议和隐私政策，选择同意或不同意");modal.addView(copy);
  LinearLayout buttons=new LinearLayout(app);Button agree=new Button(app);agree.setText("同意");agree.setOnClickListener(v->{agreeClicks++;content.removeView(overlay);});
  Button refuse=new Button(app);refuse.setText("不同意");refuse.setOnClickListener(v->{refuseClicks++;content.removeView(overlay);});
  buttons.addView(agree);buttons.addView(refuse);modal.addView(buttons);overlay.addView(modal,new FrameLayout.LayoutParams(720,540,Gravity.CENTER));content.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
 }
 private static void bindPrivacy(Dialog d)throws Exception{Class.forName("org.tv.douyin.patch.PrivacyControls").getMethod("bind",Dialog.class).invoke(null,d);}
 public static class PrivacyDialogFixture extends Dialog {
  public int accepted,declined;
  public PrivacyDialogFixture(Activity a){super(a);LinearLayout modal=new LinearLayout(a);modal.setOrientation(1);TextView title=new TextView(a);title.setText("个人隐私弹窗");modal.addView(title);ScrollView scroll=new ScrollView(a);scroll.setId(0x7f0a150e);TextView terms=new TextView(a);terms.setText("用户协议和隐私政策\n"+new String(new char[500]).replace("\0","阅读内容\n"));scroll.addView(terms);modal.addView(scroll,new LinearLayout.LayoutParams(720,300));LinearLayout row=new LinearLayout(a);TextView accept=new TextView(a);accept.setId(0x7f0a009a);accept.setText("同意");accept.setClickable(true);accept.setOnClickListener(v->accepted++);TextView decline=new TextView(a);decline.setId(0x7f0a120c);decline.setText("不同意");decline.setClickable(true);decline.setOnClickListener(v->declined++);row.addView(accept,new LinearLayout.LayoutParams(250,70));row.addView(decline,new LinearLayout.LayoutParams(250,70));modal.addView(row);setContentView(modal);}
  @Override public boolean dispatchKeyEvent(KeyEvent e){try{Method key=Class.forName("org.tv.douyin.patch.PrivacyControls").getMethod("key",Dialog.class,KeyEvent.class);if((Boolean)key.invoke(null,this,e))return true;}catch(ClassNotFoundException ex){throw new AssertionError("PrivacyControls not integrated",ex);}catch(Exception ex){throw new AssertionError(ex);}return super.dispatchKeyEvent(e);}
 }

 /** Records the playback commands keys produce; no decoder, no native player. */
 @Implements(QualityPolicy.class)
 public static class PlaybackProbe {
  static int toggles;static boolean paused;static final ArrayList<Integer> seeks=new ArrayList<>();static QualityPolicy.LiveStats stats;
  static void reset(){toggles=0;paused=false;seeks.clear();stats=null;}
  @Implementation protected static QualityPolicy.LiveStats liveStats(){return stats;}
  @Implementation protected static boolean togglePlayback(){toggles++;paused=!paused;return true;}
  @Implementation protected static boolean isPaused(){return paused;}
  @Implementation protected static boolean seekBy(int deltaMs){seeks.add(deltaMs);return true;}
 }
}
