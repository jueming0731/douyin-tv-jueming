package org.tv.douyin.qa;

import android.view.*;
import android.widget.TextView;
import com.ss.android.ugc.aweme.discovery.dataclass.DiscoveryChannel;
import com.ss.android.ugc.aweme.profile.api.UserManager;
import java.time.Duration;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.ChannelList;
import org.tv.douyin.patch.ExitDialog;
import org.tv.douyin.patch.TvStyle;
import static org.junit.Assert.*;

/**
 * v5 screen 06 keys on the left list (through a recording host, not TvControls): focus starts on the
 * native current channel, ↑↓ move, OK/→ switch and close, BACK opens the exit confirmation above the
 * list, MENU swaps to the right panel, the logged-out header asks for login.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class ChannelListRegressionTest {
 private ActivityController<MainActivityFixture> controller;private MainActivityFixture app;private FakeHost host;private ChannelList list;
 @Before public void start(){
  UserManager.reset();
  controller=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);app=controller.get();
  app.installLive(new f.a.a.a.f.z1.f(11,"推荐"));app.installDiscover(new DiscoveryChannel("food","美食",0));
  host=new FakeHost(app);host.pager=app.pager;list=new ChannelList(host);host.open(list);layout();
 }
 @After public void stop(){list.directory().cancelPending();UserManager.reset();controller.pause().stop().destroy();}
 private void layout(){View root=app.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));root.layout(0,0,1920,1080);ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(500));} // springs: let the sheet come to rest
 /** The one focused label: white-row ink, excluding icon glyphs. */
 private String focused(){ArrayList<String> out=new ArrayList<>();collect(list.view(),out);assertEquals("Exactly one focused row "+out,1,out.size());return out.get(0);}
 private static void collect(View v,List<String> out){
  if(v instanceof TextView){TextView t=(TextView)v;String s=""+t.getText();if(t.isShown()&&t.getCurrentTextColor()==TvStyle.FOCUS_INK&&!s.isEmpty()&&s.charAt(0)<0xe000)out.add(s);return;}
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)collect(g.getChildAt(i),out);}
 }

 @Test public void floatingSheetGeometryFollowsTheSpec(){
  View sheet=((ViewGroup)list.view()).getChildAt(1);int[] xy=new int[2];sheet.getLocationInWindow(xy);
  assertEquals("tx="+sheet.getTranslationX()+" moving="+org.tv.douyin.patch.Spring.moving(sheet)+" attached="+sheet.isAttachedToWindow()+" alpha="+sheet.getAlpha()+" left="+sheet.getLeft(),40,xy[0]);assertEquals(40,xy[1]);assertEquals(500,sheet.getWidth());assertEquals(1000,sheet.getHeight());
 }
 @Test public void focusStartsOnTheNativeCurrentChannel(){
  assertEquals("推荐",focused());
  host.close(list);app.tabBar.z("nearby");host.open(list);layout();assertEquals("同城",focused());
 }
 @Test public void verticalKeysMoveThroughVideoRowAndLoginHeader(){
  host.press(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals("同城",focused());
  host.press(KeyEvent.KEYCODE_DPAD_UP);host.press(KeyEvent.KEYCODE_DPAD_UP);assertEquals("当前视频",focused());
  host.press(KeyEvent.KEYCODE_DPAD_UP);assertEquals("Logged out: the header reads 登录","登录",focused());
  host.press(KeyEvent.KEYCODE_DPAD_UP);assertEquals("登录",focused());
  assertTrue(host.press(KeyEvent.KEYCODE_DPAD_LEFT));assertEquals("登录",focused());assertTrue(host.isOpen(list));
 }
 @Test public void okSwitchesThroughTheOriginalTabCommandAndCloses(){
  int before=app.tabBar.nativeZCalls;host.press(KeyEvent.KEYCODE_DPAD_DOWN);
  assertTrue(host.press(KeyEvent.KEYCODE_DPAD_CENTER));assertFalse(host.isOpen(list));
  ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(300));assertEquals(before+1,app.tabBar.nativeZCalls);assertEquals(2,app.tabBar.getSelectedTabPosition());
 }
 @Test public void rightAlsoSelectsAndSearchOpensOurPage(){
  for(int i=0;i<20&&!"搜索".equals(focused());i++)host.press(KeyEvent.KEYCODE_DPAD_DOWN);
  assertEquals("搜索",focused());assertTrue(host.press(KeyEvent.KEYCODE_DPAD_RIGHT));
  assertEquals(Collections.singletonList("search"),host.pages);assertFalse(host.isOpen(list));
 }
 @Test public void backOpensExitConfirmationAboveTheListAndBackAgainReturnsToIt(){
  assertTrue(host.press(KeyEvent.KEYCODE_BACK));assertTrue(host.top() instanceof ExitDialog);assertTrue(host.isOpen(list));
  assertTrue(host.press(KeyEvent.KEYCODE_BACK));assertSame(list,host.top());assertFalse(app.isFinishing());
 }
 @Test public void exitRowOpensTheSameConfirmation(){
  for(int i=0;i<30;i++)host.press(KeyEvent.KEYCODE_DPAD_DOWN);assertEquals("退出",focused());
  host.press(KeyEvent.KEYCODE_DPAD_CENTER);assertSame(list.exitDialog(),host.top());assertFalse(app.isFinishing());
 }
 @Test public void menuClosesTheListAndOpensTheRightPanel(){
  assertTrue(host.press(KeyEvent.KEYCODE_MENU));assertFalse(host.isOpen(list));assertEquals(1,host.videoPanels);
 }
 @Test public void loggedOutHeaderAsksTheHostForLogin(){
  host.press(KeyEvent.KEYCODE_DPAD_UP);host.press(KeyEvent.KEYCODE_DPAD_UP);host.press(KeyEvent.KEYCODE_DPAD_CENTER);
  assertEquals(1,host.loginRequests);assertFalse(host.isOpen(list));
 }
 @Test public void loggedInHeaderShowsTheNativeNicknameAndIsNotFocusable(){
  UserManager.inst().logged=true;UserManager.inst().user=new UserManager.User();host.close(list);host.open(list);layout();
  for(int i=0;i<4;i++)host.press(KeyEvent.KEYCODE_DPAD_UP);assertEquals("当前视频",focused());
  assertNotNull(find(list.view(),"昵称"));
 }
 private static TextView find(View v,String value){if(v instanceof TextView&&value.contentEquals(((TextView)v).getText())&&v.isShown())return(TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView r=find(g.getChildAt(i),value);if(r!=null)return r;}}return null;}
}
