package org.tv.douyin.qa;

import android.app.Activity;
import android.view.KeyEvent;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.ExitConfirmation;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class ExitConfirmationRegressionTest {
    private ActivityController<Activity> controller;
    private ExitConfirmation confirmation;
    private int confirms,cancels;

    @Before public void start(){
        controller=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);
        confirmation=new ExitConfirmation(controller.get(),new ExitConfirmation.Actions(){public void onConfirm(){confirms++;}public void onCancel(){cancels++;}});
        confirmation.show();assertTrue(confirmation.isShowing());
    }
    @After public void stop(){confirmation.release();controller.pause().stop().destroy();}
    private KeyEvent down(int code,long time,int repeat){return new KeyEvent(time,time+repeat,KeyEvent.ACTION_DOWN,code,repeat);}
    private KeyEvent up(int code,long time){return new KeyEvent(time,time+10,KeyEvent.ACTION_UP,code,0);}

    @Test public void closingBackConsumesItsOwnRepeatAndUpWithoutReachingUnderlyingPage(){
        int key=KeyEvent.KEYCODE_BACK;
        assertTrue(confirmation.key(down(key,100,0)));assertFalse(confirmation.isShowing());assertEquals(1,cancels);
        assertTrue(confirmation.key(down(key,100,1)));assertTrue(confirmation.key(down(key,100,2)));
        assertTrue(confirmation.key(up(key,100)));assertEquals(1,cancels);assertEquals(0,confirms);
        assertFalse(confirmation.key(down(key,200,0)));assertFalse(confirmation.key(up(key,200)));
    }
    @Test public void missingClosingUpNeverSwallowsTheNextBackOrConfirmPress(){
        for(int key:new int[]{KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER}){
            confirmation.show();assertTrue(confirmation.key(down(key,100,0)));assertFalse(confirmation.isShowing());
            assertFalse("Fresh press must reach the underlying page",confirmation.key(down(key,200,0)));
            assertFalse(confirmation.key(up(key,200)));
        }
        assertEquals(3,cancels);assertEquals(0,confirms);
    }
    @Test public void unrelatedUpCannotReleaseTheStillHeldClosingGesture(){
        int key=KeyEvent.KEYCODE_BACK;
        assertTrue(confirmation.key(down(key,100,0)));assertFalse(confirmation.key(up(key,200)));
        assertTrue(confirmation.key(down(key,100,1)));assertTrue(confirmation.key(up(key,100)));
        assertFalse(confirmation.key(up(key,100)));assertEquals(1,cancels);
    }
    @Test public void affirmativeExitConsumesClosingConfirmAndItsTailExactlyOnce(){
        assertTrue(confirmation.key(down(KeyEvent.KEYCODE_DPAD_RIGHT,50,0)));assertTrue(confirmation.key(up(KeyEvent.KEYCODE_DPAD_RIGHT,50)));
        int key=KeyEvent.KEYCODE_DPAD_CENTER;
        assertTrue(confirmation.key(down(key,100,0)));assertFalse(confirmation.isShowing());assertEquals(1,confirms);
        assertTrue(confirmation.key(down(key,100,1)));assertTrue(confirmation.key(up(key,100)));
        assertEquals(1,confirms);assertEquals(0,cancels);assertFalse(confirmation.key(down(key,200,0)));
    }
    @Test public void repeatedClosingDownStaysConsumedEvenWhenRemoteChangesItsTimestamp(){
        int key=KeyEvent.KEYCODE_BACK;
        assertTrue(confirmation.key(down(key,100,0)));assertTrue(confirmation.key(down(key,101,1)));
        assertFalse(confirmation.key(down(key,200,0)));assertFalse(confirmation.key(up(key,200)));assertEquals(1,cancels);
    }
}
