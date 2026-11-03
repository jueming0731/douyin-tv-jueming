package org.tv.douyin.qa;

import android.view.*;
import com.bytedance.android.live.base.LivePlayerActivity;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,
    qualifiers="w1280dp-h720dp-land-television-hdpi-notouch-dpad")
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeLiveControlsRegressionTest {
    public static class LiveSubclass extends LivePlayerActivity {}
    @Test public void nativeLivePagerAndSubclassNeverAcquireShortVideoKeys() {
        ActivityController<LiveSubclass> controller=Robolectric.buildActivity(LiveSubclass.class).setup().windowFocusChanged(true);
        LiveSubclass activity=controller.get();
        try {
            TvControls.install(activity);
            ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(800));
            View root=activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));
            root.layout(0,0,1920,1080);
            root.getViewTreeObserver().dispatchOnGlobalLayout();
            for(int code:new int[]{KeyEvent.KEYCODE_MENU,KeyEvent.KEYCODE_TV_CONTENTS_MENU,
                    KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU,KeyEvent.KEYCODE_DPAD_DOWN,
                    KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_DPAD_LEFT}) {
                assertFalse("Native live owns DOWN "+code,TvControls.key(activity,new KeyEvent(KeyEvent.ACTION_DOWN,code)));
                assertFalse("Native live owns UP "+code,TvControls.key(activity,new KeyEvent(KeyEvent.ACTION_UP,code)));
            }
            assertEquals(0,activity.pager.transitions);
            assertFalse(find(root,PlayerBar.class).isRemoteFocused());
            assertEquals(View.GONE,find(root,PlaybackHud.class).getVisibility());
        } finally {TvControls.release(activity);controller.pause().stop().destroy();}
    }
    private static <T> T find(View view,Class<T> type) {
        if(type.isInstance(view))return type.cast(view);
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++) {
            T result=find(((ViewGroup)view).getChildAt(i),type);if(result!=null)return result;
        }
        return null;
    }
}
