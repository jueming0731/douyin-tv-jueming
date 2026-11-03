package org.tv.douyin.qa;
import android.app.Activity;import android.view.*;import android.widget.*;
import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.android.controller.ActivityController;import org.robolectric.annotation.*;
import org.tv.douyin.patch.*;import com.ss.android.ugc.aweme.carplay.profile.CarPlayUserProfileActivity;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi") @LooperMode(LooperMode.Mode.PAUSED)
public class AuthorContentRegressionTest {
 ActivityController<CarPlayUserProfileActivity> controller;Activity app;FrameLayout grid;Button first,second;AuthorContent content;int opens;
 @Before public void start(){controller=Robolectric.buildActivity(CarPlayUserProfileActivity.class).setup().windowFocusChanged(true);app=controller.get();grid=new FrameLayout(app);grid.setId(ProfileActions.PAGER_ID);first=button("作品1",0);second=button("作品2",340);app.setContentView(grid);layout();content=new AuthorContent(app);content.refresh();}
 Button button(String label,int left){Button b=new Button(app);b.setText(label);b.setOnClickListener(v->opens++);FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(300,250);p.leftMargin=left;p.topMargin=150;grid.addView(b,p);return b;}
 void layout(){View root=app.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));root.layout(0,0,1920,1080);}
 void press(int key){assertTrue(content.key(new KeyEvent(KeyEvent.ACTION_DOWN,key)));assertTrue(content.key(new KeyEvent(KeyEvent.ACTION_UP,key)));}
 @After public void stop(){content.release();ModalNavigation.release(app);controller.pause().stop().destroy();}
 @Test public void startsInWorksAndUsesNativeClickOnlyOnConfirmation(){assertSame(first,grid.findFocus());assertEquals(0,opens);press(KeyEvent.KEYCODE_DPAD_RIGHT);assertSame(second,grid.findFocus());assertEquals(0,opens);press(KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(1,opens);}
 @Test public void returnBelongsToNativeBackStack(){assertFalse(content.key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK)));assertFalse(app.isFinishing());assertEquals(0,opens);}
 @Test public void returnFromDetailRestoresExistingWorkFocus(){press(KeyEvent.KEYCODE_DPAD_RIGHT);content.release();content=new AuthorContent(app);content.refresh();assertSame(second,grid.findFocus());assertEquals(0,opens);}
 @Test public void windowBehindDialogDoesNotDispatch(){controller.windowFocusChanged(false);assertFalse(content.key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER)));assertEquals(0,opens);}
 @Test public void sameIdInOtherActivityCannotBeClaimed(){ActivityController<Activity> other=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);try{FrameLayout fake=new FrameLayout(other.get());fake.setId(ProfileActions.PAGER_ID);other.get().setContentView(fake);AuthorContent wrong=new AuthorContent(other.get());wrong.refresh();assertFalse(ModalNavigation.hasContent(other.get()));assertFalse(wrong.key(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER)));wrong.release();}finally{other.pause().stop().destroy();}}
}
