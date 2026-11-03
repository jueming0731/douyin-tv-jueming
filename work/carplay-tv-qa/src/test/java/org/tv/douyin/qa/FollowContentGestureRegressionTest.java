package org.tv.douyin.qa;

import android.app.Activity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import java.lang.reflect.Field;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.FollowContent;
import static org.junit.Assert.*;

/** Isolates closing-gesture ownership; native rail discovery/geometry is not mocked as implemented here. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class FollowContentGestureRegressionTest {
    private ActivityController<Activity> controller;private FollowContent content;
    @Before public void start()throws Exception{controller=Robolectric.buildActivity(Activity.class).setup();content=new FollowContent(controller.get(),new FrameLayout(controller.get()));Field active=FollowContent.class.getDeclaredField("active");active.setAccessible(true);active.setBoolean(content,true);}
    @After public void stop(){content.release();controller.pause().stop().destroy();}
    private KeyEvent event(long time,int action,int repeat){return new KeyEvent(time,time+repeat,action,KeyEvent.KEYCODE_DPAD_DOWN,repeat);}
    @Test public void heldDownExitsRailOnceAndItsTailDoesNotSwitchVideo(){assertTrue(content.key(event(100,KeyEvent.ACTION_DOWN,0)));assertFalse(content.isActive());assertTrue(content.key(event(100,KeyEvent.ACTION_DOWN,1)));assertTrue(content.key(event(100,KeyEvent.ACTION_UP,0)));assertFalse(content.key(event(200,KeyEvent.ACTION_DOWN,0)));}
    @Test public void lostClosingUpDoesNotTrapFreshDownForever(){assertTrue(content.key(event(100,KeyEvent.ACTION_DOWN,0)));assertFalse(content.key(event(200,KeyEvent.ACTION_DOWN,0)));assertFalse(content.key(event(200,KeyEvent.ACTION_UP,0)));assertFalse(content.key(event(300,KeyEvent.ACTION_DOWN,0)));}
    @Test public void wrongUpCannotRemoveOriginalGestureGuard(){assertTrue(content.key(event(100,KeyEvent.ACTION_DOWN,0)));assertFalse(content.key(event(200,KeyEvent.ACTION_UP,0)));assertTrue(content.key(event(100,KeyEvent.ACTION_DOWN,1)));assertTrue(content.key(event(100,KeyEvent.ACTION_UP,0)));}
}
