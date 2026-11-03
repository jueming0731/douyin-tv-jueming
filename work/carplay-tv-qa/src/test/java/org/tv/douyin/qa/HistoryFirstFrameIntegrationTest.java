package org.tv.douyin.qa;

import android.database.DataSetObserver;
import android.view.*;
import android.widget.*;
import java.time.Duration;
import org.json.JSONArray;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.*;
import static org.junit.Assert.*;

/** Runs the production decoder callback, store, persistence, visible history and existing host tick together. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,
        qualifiers="w1920dp-h1080dp-land-mdpi",shadows=HistoryFirstFrameIntegrationTest.NoNetworkResolver.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class HistoryFirstFrameIntegrationTest {
    private ActivityController<NavigationControllerRegressionTest.OriginalNavigationActivity> controller;
    private NavigationControllerRegressionTest.OriginalNavigationActivity app;
    private HistoryContent history;

    /** Only unrelated HTTP/prefix preparation is disabled; no frame/history decision is shadowed. */
    @Implements(value=MediaSourceResolver.class,isInAndroidSdk=false)
    public static class NoNetworkResolver {
        @Implementation public static void onPlaybackStarted(Object video){}
        @Implementation public static void onFirstFrameReady(Object video,long session){}
    }
    public static class Listener {public final Object g;Listener(Object owner){g=owner;}}

    @Before public void start()throws Exception{
        controller=Robolectric.buildActivity(NavigationControllerRegressionTest.OriginalNavigationActivity.class).setup().windowFocusChanged(true);app=controller.get();
        WatchHistoryRegressionTest.reset(app);DesktopChromeLayoutRegressionTest.reparent(app);
        f.b.a.a.a.a.c.a.d page=new f.b.a.a.a.a.c.a.d(app);app.scene.addView(page.view,new FrameLayout.LayoutParams(-1,-1));app.j.V=0;app.j.Q=page;
        TvControls.install(app);ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(800));layout();
        history=HistoryContent.forActivity(app);assertNotNull(history);assertTrue(NativeActions.selectTab(app,"profile:history"));layout();
    }
    @After public void stop(){TvControls.release(app);f.b.a.a.a.q0.e.o.b=null;f.b.a.a.a.q0.e.o.player=null;controller.pause().stop().destroy();}
    private void layout(){View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);}
    private ListView list(View view){if(view instanceof ListView)return (ListView)view;if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){ListView found=list(((ViewGroup)view).getChildAt(i));if(found!=null)return found;}return null;}

    @Test public void failedReplayRetainsFocusAfterActualHostBeforePlayCallback(){
        WatchHistory.record(WatchHistoryRegressionTest.aweme("8102"));history.refreshIfChanged();history.focus();
        f.b.a.a.a.v0.e.accepted=false;
        assertTrue(TvControls.key(app,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER)));
        assertTrue("Router refusal must restore focus blurred by the host",history.hasRemoteFocus());
        assertTrue(HistoryContent.isShowing(app));
    }
    @Test public void actualFirstFramePersistsAndNextHostTickRefreshesOpenEmptyPageWithoutDuplicateRedraw()throws Exception{
        ListView rows=list(history);assertNotNull(rows);assertEquals(0,rows.getCount());
        WatchHistoryRegressionTest.FakeAweme aweme=WatchHistoryRegressionTest.aweme("8101");Object decoder=new Object();Listener listener=new Listener(decoder);
        f.b.a.a.a.q0.e.o.b=aweme;f.b.a.a.a.q0.e.o.player=new f.b.a.a.a.q0.h.d(decoder);
        QualityPolicy.onPlaybackStartedFrom(decoder);QualityPolicy.onDecodedFrom(listener,1920,1080);ShadowLooper.shadowMainLooper().idle();
        assertTrue("Size notification does not create history",WatchHistory.entries().isEmpty());
        QualityPolicy.onFirstFrameFrom(listener);ShadowLooper.shadowMainLooper().idle();
        assertEquals(1,WatchHistory.entries().size());assertEquals("8101",WatchHistory.entries().get(0).aid);
        JSONArray persisted=new JSONArray(app.getSharedPreferences("tv_local_watch_history",0).getString("entries_v1","[]"));assertEquals(1,persisted.length());assertEquals("8101",persisted.getJSONObject(0).getString("aid"));
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(1));assertEquals(1,rows.getCount());assertEquals("8101",((WatchHistory.Entry)rows.getAdapter().getItem(0)).aid);
        long version=WatchHistory.version();final int[] redraws={0};rows.getAdapter().registerDataSetObserver(new DataSetObserver(){@Override public void onChanged(){redraws[0]++;}});
        QualityPolicy.onFirstFrameFrom(listener);QualityPolicy.onDecodedFrom(listener,1920,1080);ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(2));
        assertEquals(version,WatchHistory.version());assertEquals(1,WatchHistory.entries().size());assertEquals("Unchanged ticks and duplicate native frames do not redraw history",0,redraws[0]);
    }
}
