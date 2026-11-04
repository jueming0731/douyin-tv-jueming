package org.tv.douyin.qa;

import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.Arrays;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.*;
import static org.junit.Assert.*;

/**
 * The 关注 avatar strip is a picker, not decoration: ← → move between 全部 and the people, 确定
 * returns the focused person's host data (followed live room or user), and the strip closes. The
 * host routes ← → 确定 ↑ ↓ 返回 to it while it is up. Fixture HUD; no native follow page.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class FollowStripPickerTest {
 private ActivityController<MainActivityFixture> controller;private FullscreenHud hud;
 @Before public void start(){
  controller=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);
  FakeHost host=new FakeHost(controller.get());hud=new FullscreenHud(host);
  host.overlay().addView(hud.view(),new FrameLayout.LayoutParams(-1,-1));
  View decor=controller.get().getWindow().getDecorView();
  decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);
 }
 @After public void stop(){hud.release();controller.pause().stop().destroy();}
 private static void idle(long ms){ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(ms));}

 @Test public void arrowsMoveAndOkReturnsTheFocusedPersonData(){
  Object room="room-of-A",userB="user-B";
  hud.showFollowStrip(Arrays.asList(new FullscreenHud.StripPerson("B",null,false,userB),new FullscreenHud.StripPerson("A",null,true,room)));idle(50);
  assertTrue("the strip takes ← → 确定 while it is up",hud.stripActive());
  hud.stripMove(-1);hud.stripMove(1);
  FullscreenHud.StripPerson first=hud.stripPick();
  assertEquals("live people come first","A",first.name);assertSame(room,first.tag);
  assertFalse("picking closes the strip",hud.stripActive());idle(1000);
  hud.showFollowStrip(Arrays.asList(new FullscreenHud.StripPerson("B",null,false,userB)));idle(50);
  assertNull("focus starts on 全部",hud.stripPick());idle(1000);
  hud.showFollowStrip(Arrays.asList(new FullscreenHud.StripPerson("B",null,false,userB)));idle(50);
  hud.stripMove(5);assertSame("no wrap past the last person",userB,hud.stripPick().tag);
 }
 @Test public void stripTimesOutButStaysWhileTheUserIsChoosing(){
  hud.showFollowStrip(Arrays.asList(new FullscreenHud.StripPerson("B",null,false,"b"),new FullscreenHud.StripPerson("C",null,false,"c")));idle(50);
  idle(5000);hud.stripMove(1);idle(5000);assertTrue("input keeps it up",hud.stripActive());
  idle(1500);assertFalse(hud.stripActive());
 }
 @Test public void hostRoutesKeysToTheStripAndUpOnTheFirstFollowVideoReopensIt()throws Exception{
  String host=new String(Files.readAllBytes(Paths.get("../carplay-tv-hook/src/org/tv/douyin/patch/TvControls.java")),StandardCharsets.UTF_8);
  int feed=host.indexOf("private boolean feedKey(");int sw=host.indexOf("switch (code)",feed);
  assertTrue("strip keys are checked before the feed's own meaning",host.indexOf("hud.stripActive() && stripKey(",feed)>feed&&host.indexOf("hud.stripActive() && stripKey(",feed)<sw);
  assertTrue(host.contains("if (next < 0) { if (!(inFollow && openFollowStrip())) hint(\"已经是第一条\"); return; }"));
  assertTrue("a failed following list is fetched again",host.contains("failed && now - followingAskedAt > 10000"));
 }
}
