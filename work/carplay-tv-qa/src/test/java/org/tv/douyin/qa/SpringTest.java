package org.tv.douyin.qa;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.Spring;
import static org.junit.Assert.*;

/**
 * Physics springs: settle on target, overshoot only a hint (focus), keep their velocity when
 * retargeted, yield to other writers. (Robolectric's choreographer runs a whole animation inside
 * one idle, so the curve itself is checked through Spring.simulate, the same integration.)
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class SpringTest {
 private ActivityController<Activity> controller;private View v;
 @Before public void start(){controller=Robolectric.buildActivity(Activity.class).setup();v=new View(controller.get());((FrameLayout)controller.get().findViewById(android.R.id.content)).addView(v,new FrameLayout.LayoutParams(100,100));ShadowLooper.shadowMainLooper().idle();assertTrue(v.isAttachedToWindow());}
 @After public void stop(){controller.pause().stop().destroy();}
 private static void idle(long ms){ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(ms));}

 @Test public void settlesOnTheTargetAndRunsItsCallbackOnce(){
  final int[] rested={0};
  Spring.to(v,Spring.TX,200f,Spring.SMOOTH,()->rested[0]++);assertTrue(Spring.moving(v));
  idle(1500);assertEquals(200f,v.getTranslationX(),0.001f);assertFalse(Spring.moving(v));assertEquals(1,rested[0]);
 }
 @Test public void focusSpringOvershootsOnlyAHint(){
  float peak=1f;for(int ms=16;ms<=800;ms+=16)peak=Math.max(peak,Spring.simulate(Spring.FOCUS,1f,0f,1.1f,ms/1000f,Spring.SCALE)[0]);
  assertTrue("tvOS-like: a hint of overshoot ("+peak+")",peak>1.1f&&peak<1.105f);
  float[] smooth=null;float max=0;for(int ms=16;ms<=1000;ms+=16){smooth=Spring.simulate(Spring.SMOOTH,0f,0f,40f,ms/1000f,Spring.TX);max=Math.max(max,smooth[0]);}
  assertTrue("panels never overshoot",max<=40.001f);assertEquals(40f,smooth[0],0.001f);
 }
 @Test public void retargetingKeepsTheVelocity(){
  float[] mid=Spring.simulate(Spring.SMOOTH,0f,0f,300f,0.064f,Spring.TY);
  assertTrue(mid[1]>0f);
  float[] after=Spring.simulate(Spring.SMOOTH,mid[0],mid[1],0f,0.016f,Spring.TY);
  assertTrue("carried on by its speed right after the new target",after[0]>mid[0]);
  assertEquals(0f,Spring.simulate(Spring.SMOOTH,mid[0],mid[1],0f,1.5f,Spring.TY)[0],0.001f);
 }
 @Test public void anotherWriterWinsAndTheCallbackIsDropped(){
  final int[] rested={0};
  Spring.to(v,Spring.ALPHA,0f,Spring.FADE,()->rested[0]++);
  v.setAlpha(0.5f);idle(800);
  assertEquals("the other write sticks",0.5f,v.getAlpha(),0f);assertEquals(0,rested[0]);assertFalse(Spring.moving(v));
 }
}
