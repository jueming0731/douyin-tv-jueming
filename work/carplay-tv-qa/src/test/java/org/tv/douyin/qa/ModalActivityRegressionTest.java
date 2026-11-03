package org.tv.douyin.qa;
import android.app.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.ModalNavigation;
import static org.junit.Assert.*;

/** Login/search native Activity behavior; all listeners are local counters only. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class ModalActivityRegressionTest {
 private ActivityController<FormActivity> controller;private FormActivity app;
 @Before public void start(){controller=Robolectric.buildActivity(FormActivity.class).setup().windowFocusChanged(true);app=controller.get();View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);ShadowLooper.shadowMainLooper().idle();controller.windowFocusChanged(true);ModalNavigation.bind(app);}
 @After public void stop(){ModalNavigation.release(app);controller.pause().stop().destroy();}
 private void press(int key){app.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));app.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));ShadowLooper.shadowMainLooper().idle();}
 @Test public void bindingNeverStealsTheCurrentNativeInputFocus(){assertTrue(app.input.requestFocus());ModalNavigation.bind(app);assertSame(app.input,app.getWindow().getDecorView().findFocus());assertEquals(0,app.aClicks+app.bClicks);}
 @Test public void nativeFormButtonCanBeReachedAndConfirmedWithoutMouse(){assertTrue(app.a.requestFocus());press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,app.bClicks);assertEquals(0,app.aClicks);}
 @Test public void ownChromeHiddenAndDisabledTargetsCannotStealNativeFocus(){app.a.requestFocus();press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,app.bClicks);assertEquals(0,app.overlayClicks+app.hiddenClicks+app.disabledClicks);}
 @Test public void focusedEditorKeepsTypingImeAndCursorKeys(){app.input.requestFocus();assertFalse(ModalNavigation.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_A)));assertFalse(ModalNavigation.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT)));assertFalse(ModalNavigation.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER)));assertFalse(ModalNavigation.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_ENTER)));assertEquals(0,app.aClicks+app.bClicks);}
 @Test public void clippedScrollChildCannotReceiveRemoteClick(){final int[] clipped={0};app.input.setVisibility(View.GONE);ScrollView viewport=new ScrollView(app);FrameLayout content=new FrameLayout(app);TextView trap=new TextView(app);trap.setText("被裁掉的登录按钮");trap.setClickable(true);trap.setOnClickListener(v->clipped[0]++);FrameLayout.LayoutParams trapPos=new FrameLayout.LayoutParams(300,80);trapPos.topMargin=220;content.addView(trap,trapPos);viewport.addView(content,new ScrollView.LayoutParams(500,400));FrameLayout.LayoutParams slot=new FrameLayout.LayoutParams(500,100);slot.leftMargin=220;slot.topMargin=700;app.root.addView(viewport,slot);View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);app.b.requestFocus();press(KeyEvent.KEYCODE_DPAD_DOWN);press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals("A child outside its scroll viewport must not be clicked",0,clipped[0]);}
 @Test public void editorKeysPrepareOtherNativeButtonsWithoutStealingInputFocus(){TextView late=new TextView(app);late.setText("下一步");late.setClickable(true);late.setOnClickListener(v->{});late.setFocusable(false);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(300,80);lp.leftMargin=220;lp.topMargin=700;app.root.addView(late,lp);View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);app.input.requestFocus();assertFalse(late.isFocusable());assertFalse(ModalNavigation.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)));assertTrue("Original nonfocusable button becomes reachable from native editor",late.isFocusable());assertSame(app.input,decor.findFocus());}
 @Test public void activityBackIsDelegatedToOriginalBehavior(){assertFalse(ModalNavigation.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK)));assertFalse(app.isFinishing());}
 @Test public void realModalWindowBlocksActivityNavigationBehindIt(){ModalNavigationRegressionTest.AccountLoginDialogFixture dialog=new ModalNavigationRegressionTest.AccountLoginDialogFixture(app);dialog.show();ModalNavigation.bind(dialog);assertTrue(ModalNavigation.hasBlockingWindow(app));app.a.requestFocus();assertFalse(ModalNavigation.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT)));assertEquals(0,app.aClicks+app.bClicks);dialog.dismiss();ModalNavigation.release(dialog);assertFalse(ModalNavigation.hasBlockingWindow(app));}
 public static class FormActivity extends Activity{
  public FrameLayout root;public TextView a,b;public EditText input;public int aClicks,bClicks,overlayClicks,hiddenClicks,disabledClicks;
  @Override public void onCreate(Bundle s){super.onCreate(s);root=new FrameLayout(this);setContentView(root);LinearLayout row=new LinearLayout(this);FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(900,100,Gravity.TOP|Gravity.LEFT);rp.leftMargin=220;rp.topMargin=200;root.addView(row,rp);a=button("登录",()->aClicks++);row.addView(a,new LinearLayout.LayoutParams(250,100));TextView disabled=button("不可用",()->disabledClicks++);disabled.setEnabled(false);row.addView(disabled,new LinearLayout.LayoutParams(100,100));b=button("扫码登录",()->bClicks++);row.addView(b,new LinearLayout.LayoutParams(250,100));TextView hidden=button("隐藏登录",()->hiddenClicks++);hidden.setVisibility(View.GONE);row.addView(hidden,new LinearLayout.LayoutParams(200,100));input=new EditText(this);FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(500,100,Gravity.TOP|Gravity.LEFT);ip.leftMargin=220;ip.topMargin=500;root.addView(input,ip);FrameLayout overlay=new FrameLayout(this);overlay.setTag("carplay-tv-overlay");FrameLayout.LayoutParams op=new FrameLayout.LayoutParams(180,100,Gravity.TOP|Gravity.LEFT);op.leftMargin=480;op.topMargin=200;TextView trap=button("自制栏按钮",()->overlayClicks++);overlay.addView(trap,new FrameLayout.LayoutParams(-1,-1));root.addView(overlay,op);}
  private TextView button(String text,Runnable action){TextView v=new TextView(this);v.setText(text);v.setGravity(Gravity.CENTER);v.setFocusable(true);v.setFocusableInTouchMode(true);v.setClickable(true);v.setOnClickListener(t->action.run());return v;}
  @Override public boolean dispatchKeyEvent(KeyEvent event){return ModalNavigation.key(this,event)||super.dispatchKeyEvent(event);}
 }
}
