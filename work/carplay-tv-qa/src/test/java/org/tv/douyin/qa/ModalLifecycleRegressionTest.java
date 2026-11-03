package org.tv.douyin.qa;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.ModalNavigation;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class ModalLifecycleRegressionTest {
    private ActivityController<Activity> controller;private Activity app;private FrameLayout root;private TextView button;private Drawable original;private int clicks;
    @Before public void start(){controller=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);app=controller.get();root=new FrameLayout(app);app.setContentView(root);button=new TextView(app);button.setText("原生内容按钮");button.setOnClickListener(view->clicks++);button.setFocusable(false);button.setFocusableInTouchMode(false);original=new ColorDrawable(0xff112233);button.setForeground(original);root.addView(button,new FrameLayout.LayoutParams(200,80));}
    @After public void stop(){ModalNavigation.release(app);controller.pause().stop().destroy();}
    @Test public void leavingContentRestoresOriginalFocusFlagsAndForeground(){assertTrue(ModalNavigation.enterContent(app,root));assertTrue(button.isFocusable());assertTrue(button.isFocusableInTouchMode());assertNotSame(original,button.getForeground());ModalNavigation.leaveContent(app);assertFalse(button.isFocusable());assertFalse(button.isFocusableInTouchMode());assertSame(original,button.getForeground());assertEquals(0,clicks);}
    @Test public void detachedNativeControlsAreAlsoRestoredWhenModeEnds(){assertTrue(ModalNavigation.enterContent(app,root));root.removeView(button);ModalNavigation.leaveContent(app);assertFalse(button.isFocusable());assertFalse(button.isFocusableInTouchMode());assertSame(original,button.getForeground());}
    @Test public void laterNativePropertyUpdatesRemainOwnedByNativeView(){assertTrue(ModalNavigation.enterContent(app,root));Drawable nativeUpdate=new ColorDrawable(0xffabcdef);button.setForeground(nativeUpdate);button.setFocusable(false);ModalNavigation.leaveContent(app);assertSame(nativeUpdate,button.getForeground());assertFalse(button.isFocusable());}
    @Test public void repeatedEnterLeaveDoesNotTurnTemporaryFocusabilityIntoPermanentNativeState(){for(int i=0;i<4;i++){assertTrue(ModalNavigation.enterContent(app,root));ModalNavigation.leaveContent(app);assertFalse(button.isFocusable());assertFalse(button.isFocusableInTouchMode());assertSame(original,button.getForeground());}}
    @Test public void mismatchedUpCannotClearNewerConsumedGesture(){assertTrue(ModalNavigation.enterContent(app,root));assertTrue(ModalNavigation.contentKey(app,new KeyEvent(100,100,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0)));assertTrue(ModalNavigation.contentKey(app,new KeyEvent(200,200,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0)));assertFalse(ModalNavigation.contentKey(app,new KeyEvent(100,101,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0)));assertTrue(ModalNavigation.contentKey(app,new KeyEvent(200,201,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0)));assertEquals(2,clicks);}
}
