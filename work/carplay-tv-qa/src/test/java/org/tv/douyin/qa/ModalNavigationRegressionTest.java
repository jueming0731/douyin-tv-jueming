package org.tv.douyin.qa;
import android.app.*;
import android.view.*;
import android.widget.*;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.ModalNavigation;
import static org.junit.Assert.*;

/** All login actions are isolated listener counters; no credentials, QR scan or service access. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class ModalNavigationRegressionTest {
 private ActivityController<Activity> activity;private AccountLoginDialogFixture dialog;
 @Before public void start(){activity=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);dialog=new AccountLoginDialogFixture(activity.get());dialog.show();ModalNavigation.bind(dialog);View decor=dialog.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(980,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));decor.layout(0,0,980,720);ShadowLooper.shadowMainLooper().idle();}
 @After public void stop(){dialog.dismiss();activity.pause().stop().destroy();}
 private void press(int key){dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));ShadowLooper.shadowMainLooper().idle();}
 @Test public void openingLoginNeverChoosesAnActionAutomatically(){ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(8));assertEquals(0,dialog.loginClicks+dialog.scanClicks+dialog.closeClicks);assertTrue(dialog.isShowing());}
 @Test public void loginDialogChoicesAreNativeRemoteFocusable(){assertTrue(dialog.login.isFocusable());assertTrue(dialog.scan.isFocusable());assertTrue(dialog.close.isFocusable());assertTrue(dialog.login.requestFocus());}
 @Test public void rightAndConfirmChooseOriginalScanButton(){assertTrue(dialog.login.requestFocus());press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,dialog.scanClicks);assertEquals(0,dialog.loginClicks);assertEquals(0,dialog.closeClicks);}
 @Test public void leftAndConfirmChooseOriginalLoginButton(){assertTrue(dialog.scan.requestFocus());press(KeyEvent.KEYCODE_DPAD_LEFT);press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,dialog.loginClicks);assertEquals(0,dialog.scanClicks);}
 @Test public void repeatedConfirmCannotSubmitLoginSeveralTimes(){dialog.login.requestFocus();for(int i=0;i<5;i++)dialog.dispatchKeyEvent(new KeyEvent(1,i+1,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,i));dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));ShadowLooper.shadowMainLooper().idle();assertEquals(1,dialog.loginClicks);}
 @Test public void closeCanBeChosenWithRemoteWithoutClickingBackground(){assertTrue(dialog.scan.requestFocus());press(KeyEvent.KEYCODE_DPAD_RIGHT);press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,dialog.closeClicks);assertFalse(dialog.isShowing());assertEquals(0,dialog.loginClicks);}
 public static class AccountLoginDialogFixture extends Dialog {
  public final TextView login,scan,close;public int loginClicks,scanClicks,closeClicks;
  public AccountLoginDialogFixture(Activity a){super(a);LinearLayout body=new LinearLayout(a);body.setOrientation(1);body.setPadding(50,40,50,40);TextView title=new TextView(a);title.setText("扫码登录抖音");body.addView(title,new LinearLayout.LayoutParams(-1,90));TextView qr=new TextView(a);qr.setText("登录二维码区域（测试占位，无网络请求）");body.addView(qr,new LinearLayout.LayoutParams(-1,350));LinearLayout row=new LinearLayout(a);login=choice(a,"登录",()->loginClicks++);scan=choice(a,"扫码登录",()->scanClicks++);close=choice(a,"关闭",()->{closeClicks++;dismiss();});row.addView(login,new LinearLayout.LayoutParams(270,100));row.addView(scan,new LinearLayout.LayoutParams(270,100));row.addView(close,new LinearLayout.LayoutParams(270,100));body.addView(row);setContentView(body);}
  private TextView choice(Activity a,String text,Runnable action){TextView view=new TextView(a);view.setText(text);view.setGravity(Gravity.CENTER);view.setClickable(true);view.setOnClickListener(v->action.run());return view;}
  @Override public boolean dispatchKeyEvent(KeyEvent event){return ModalNavigation.key(this,event)||super.dispatchKeyEvent(event);}
 }
}
