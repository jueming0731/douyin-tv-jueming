package org.tv.douyin.qa;

import android.app.Dialog;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import androidx.viewpager2.widget.ViewPager2;
import java.time.Duration;
import java.util.ArrayList;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.*;
import static org.junit.Assert.*;

/**
 * Integration boundary of the v5 host: only the foreground short-video feed with no layer, no
 * blocking native window and window focus may rebuild the source window; closing the last layer
 * rebuilds it at once. The resolver is a probe (no network, no player).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,
        qualifiers="w1920dp-h1080dp-land-mdpi",shadows=TvMediaWindowIntegrationTest.WindowProbe.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class TvMediaWindowIntegrationTest {
    private ActivityController<MainActivityFixture> controller;
    private MainActivityFixture app;
    @Before public void start(){
        WindowProbe.observed.clear();
        controller=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);
        app=controller.get();TvControls.install(app);
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(800));layout();WindowProbe.observed.clear();
    }
    @After public void stop(){TvControls.release(app);controller.pause().stop().destroy();WindowProbe.observed.clear();}
    private void layout(){View root=app.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));root.layout(0,0,1920,1080);root.getViewTreeObserver().dispatchOnGlobalLayout();ShadowLooper.shadowMainLooper().idle();}
    private void press(int code){TvControls.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,code));TvControls.key(app,new KeyEvent(KeyEvent.ACTION_UP,code));ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(250));}
    private void maintenance(){layout();ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(1200));}
    @Test public void alreadyLoadedForegroundFeedRebuildsItsWindowWithoutAnotherNetworkPage(){
        MediaSourceResolver.invalidateWindow();maintenance();
        assertFalse("Visible retained feed must be re-observed after invalidation",WindowProbe.observed.isEmpty());
        for(Object[] sample:WindowProbe.observed)assertSame(app.pager,sample[0]);
    }
    @Test public void channelListAndPanelNeverScheduleBackgroundVideoPreparation(){
        press(KeyEvent.KEYCODE_BACK);WindowProbe.observed.clear();maintenance();assertTrue("Channel list owns the screen",WindowProbe.observed.isEmpty());
        press(KeyEvent.KEYCODE_MENU);WindowProbe.observed.clear();maintenance();assertTrue("Right panel retains preparation ownership",WindowProbe.observed.isEmpty());
        press(KeyEvent.KEYCODE_MENU);assertFalse("Closing the last layer re-prepares the visible window at once",WindowProbe.observed.isEmpty());
    }
    @Test public void nativeModalBlocksPreparationEvenBeforeWindowFocusChanges(){
        Dialog modal=new Dialog(app);modal.setContentView(new Button(app));modal.show();ModalNavigation.bind(modal);
        WindowProbe.observed.clear();maintenance();assertTrue("A modal must not silently resume background source work",WindowProbe.observed.isEmpty());
        modal.dismiss();ModalNavigation.release(modal);maintenance();assertFalse(WindowProbe.observed.isEmpty());
    }
    @Test public void losingFocusAndChangingToLiveExcludeRetainedHomePager(){
        controller.windowFocusChanged(false);WindowProbe.observed.clear();maintenance();assertTrue(WindowProbe.observed.isEmpty());
        controller.windowFocusChanged(true);app.pager.setAdapter(new ViewPager2.Adapter());WindowProbe.observed.clear();maintenance();
        assertTrue("A pager without the native feed adapter cannot supply a window",WindowProbe.observed.isEmpty());
    }
    @Test public void manualSwitchObservesNewIndexWithoutWaitingForTheMaintenanceTick(){
        TvControls.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));assertEquals(1,app.pager.getCurrentItem());
        boolean found=false;for(Object[] sample:WindowProbe.observed)if(sample[0]==app.pager&&Integer.valueOf(1).equals(sample[1]))found=true;
        assertTrue("Rebuild the selected next window immediately after native pager dispatch",found);
    }
    @Implements(MediaSourceResolver.class)
    public static class WindowProbe {
        static final ArrayList<Object[]> observed=new ArrayList<>();
        @Implementation protected static void prepareVisibleWindow(Object pager){
            observed.add(new Object[]{pager,((ViewPager2)pager).getCurrentItem()});
        }
    }
}
