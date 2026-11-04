package org.tv.douyin.qa;

import android.app.Activity;
import android.view.*;
import android.widget.TextView;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.ExitDialog;
import org.tv.douyin.patch.TvStyle;
import static org.junit.Assert.*;

/**
 * v5 screen 10: centred 640px sheet, 取消 is the default, ← → choose, OK applies, BACK cancels back
 * to the layer below. Only an explicit OK on 退出 finishes the Activity; nothing leaks below.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class ExitDialogRegressionTest {
 private ActivityController<Activity> controller;private Activity app;private FakeHost host;private ExitDialog dialog;
 @Before public void start(){controller=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);app=controller.get();host=new FakeHost(app);dialog=new ExitDialog(host);host.open(dialog);layout();}
 @After public void stop(){controller.pause().stop().destroy();}
 private void layout(){View root=app.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));root.layout(0,0,1920,1080);ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(300));}
 private TextView text(String value){return find(dialog.view(),value);}
 private static TextView find(View v,String value){if(v instanceof TextView&&value.contentEquals(((TextView)v).getText()))return(TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView r=find(g.getChildAt(i),value);if(r!=null)return r;}}return null;}
 private boolean focused(String label){return text(label).getCurrentTextColor()==TvStyle.FOCUS_INK;}

 @Test public void specTextsAndCentredSheetGeometry(){
  assertNotNull(text("退出抖音？"));assertNotNull(text("正在播放的视频会停止"));assertNotNull(text("取消"));assertNotNull(text("退出"));
  View card=(View)text("退出抖音？").getParent(),root=dialog.view();
  assertEquals(640,card.getWidth());assertEquals(root.getWidth(),2*card.getLeft()+card.getWidth());assertEquals("Vertically centred",root.getHeight(),2*card.getTop()+card.getHeight(),2);
 }
 @Test public void cancelIsTheDefaultAndOkOnItOnlyCloses(){
  assertTrue(focused("取消"));assertFalse(focused("退出"));
  assertTrue(host.press(KeyEvent.KEYCODE_DPAD_CENTER));assertFalse(host.isOpen(dialog));assertFalse(app.isFinishing());
 }
 @Test public void backCancelsEvenWhenExitIsFocused(){
  host.press(KeyEvent.KEYCODE_DPAD_RIGHT);assertTrue(focused("退出"));
  assertTrue(host.press(KeyEvent.KEYCODE_BACK));assertFalse(host.isOpen(dialog));assertFalse("BACK is cancel, never a second exit",app.isFinishing());
 }
 @Test public void onlyRightThenOkFinishesTheActivity(){
  host.press(KeyEvent.KEYCODE_DPAD_RIGHT);host.press(KeyEvent.KEYCODE_DPAD_LEFT);assertTrue(focused("取消"));
  host.press(KeyEvent.KEYCODE_DPAD_RIGHT);assertFalse(app.isFinishing());
  int before=f.b.a.a.a.b.d.exits;
  assertTrue(host.press(KeyEvent.KEYCODE_DPAD_CENTER));assertTrue(app.isFinishing());assertFalse(host.isOpen(dialog));
  assertEquals("exit goes through the original app's exit routine (it ends the process: next launch is a cold start)",before+1,f.b.a.a.a.b.d.exits);
  assertSame(app,f.b.a.a.a.b.d.last);
  assertEquals("the next start's video cache is saved first: the native exit kills the process before onDestroy would save it",before,f.b.a.a.a.d.o.c.savedBeforeExit);
 }
 @Test public void disabledNativeColdBootCacheIsNotWritten(){
  f.b.a.a.a.d.o.c.enabled=false;int saves=f.b.a.a.a.d.o.c.saves;
  try{host.press(KeyEvent.KEYCODE_DPAD_RIGHT);host.press(KeyEvent.KEYCODE_DPAD_CENTER);assertTrue(app.isFinishing());assertEquals(saves,f.b.a.a.a.d.o.c.saves);}
  finally{f.b.a.a.a.d.o.c.enabled=true;}
 }
 @Test public void reopeningAlwaysStartsOnCancel(){
  host.press(KeyEvent.KEYCODE_DPAD_RIGHT);host.press(KeyEvent.KEYCODE_BACK);host.open(dialog);layout();assertTrue(focused("取消"));
 }
 @Test public void heldAndVerticalKeysStayInsideTheDialog(){
  host.press(KeyEvent.KEYCODE_DPAD_RIGHT);
  assertTrue(dialog.key(new KeyEvent(0,0,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,3)));assertFalse("A repeated OK is never an exit confirmation",app.isFinishing());
  for(int code:new int[]{KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_MENU})assertTrue(host.press(code));
  assertTrue(host.isOpen(dialog));assertTrue(focused("退出"));
  assertFalse("Volume stays with the system",dialog.key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_VOLUME_UP)));
 }
}
