package org.tv.douyin.qa;
import android.app.Activity;
import android.view.*;
import android.widget.TextView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.*;
import static org.junit.Assert.*;
/** Retained, alpha-zero home widgets remain attached while the original native host selects Live. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeSectionModelRegressionTest {
 private ActivityController<NavigationControllerRegressionTest.OriginalNavigationActivity> controller;
 private NavigationControllerRegressionTest.OriginalNavigationActivity app;
 @Before public void start(){controller=Robolectric.buildActivity(NavigationControllerRegressionTest.OriginalNavigationActivity.class).setup().windowFocusChanged(true);app=controller.get();layout();}
 @After public void stop(){controller.pause().stop().destroy();}
 private void layout(){View root=app.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));root.layout(0,0,1920,1080);}
 @Test public void selectedPrimaryReadsNativeModelEvenWhenAllOriginalViewFlagsAreFalse(){for(int i=0;i<app.j.S.size();i++)app.j.S.valueAt(i).setSelected(false);app.j.V=8;app.j.Q=new Object();assertEquals("直播",NativeActions.selectedSection(app));assertTrue(NativeActions.isSectionSelected(app,"直播"));assertFalse(NativeActions.isSectionSelected(app,"首页"));assertFalse(app.k());assertFalse(NativeActions.isHomeForeground(app));}
 @Test public void visibleAlphaZeroRetainedHomeTabsDoNotLeakIntoLive(){app.tabBar.setAlpha(0f);assertEquals(View.VISIBLE,app.tabBar.getVisibility());assertTrue(app.tabBar.getGlobalVisibleRect(new android.graphics.Rect()));app.j.V=8;app.j.Q=new Object();assertTrue(NativeActions.availableTabs(app).isEmpty());assertFalse(NativeActions.selectTab(app,"关注"));assertEquals(0,app.tabBar.nativeZCalls);assertEquals("直播",NativeActions.selectedSection(app));}
 @Test public void nativeModelAndCurrentContentMustBothAgreeBeforeHomeTabsAreAvailable(){app.j.V=1;app.j.Q=new Object();assertFalse(app.k());assertFalse(NativeActions.isHomeForeground(app));assertTrue(NativeActions.availableTabs(app).isEmpty());app.j.Q=new f.b.a.a.a.a.r.w.b();app.j.V=8;assertTrue(app.k());assertFalse(NativeActions.isHomeForeground(app));assertTrue(NativeActions.availableTabs(app).isEmpty());app.j.V=1;assertTrue(NativeActions.isHomeForeground(app));assertEquals(4,NativeActions.availableTabs(app).size());}
 @Test public void nativeAlternativeHomeContentIsRecognizedByTheOriginalPredicate(){app.j.Q=new f.b.a.a.a.a.u.b.a();assertTrue(app.k());assertTrue(NativeActions.isHomeForeground(app));assertEquals("首页",NativeActions.selectedSection(app));assertEquals(4,NativeActions.availableTabs(app).size());}
 @Test public void nativeLoginInterceptionDoesNotPretendMyWasSelected(){app.interceptMy=true;assertTrue(NativeActions.selectSection(app,"我的"));assertEquals(1,app.authRequests);assertEquals(1,app.j.V);assertTrue(app.k());assertTrue(NativeActions.isSectionSelected(app,"首页"));assertFalse(NativeActions.isSectionSelected(app,"我的"));assertEquals("首页",NativeActions.selectedSection(app));assertEquals(4,NativeActions.availableTabs(app).size());}
 @Test public void authoritativeNativeSectionMapWinsOverADuplicateRetainedViewId(){final int[] wrong={0};TextView stale=new TextView(app);stale.setId(0x7f0a198b);stale.setOnClickListener(v->wrong[0]++);app.scene.addView(stale,0);assertSame(stale,app.findViewById(0x7f0a198b));assertTrue(NativeActions.selectSection(app,"直播"));assertEquals(1,app.count("直播"));assertEquals(0,wrong[0]);assertEquals("直播",NativeActions.selectedSection(app));}
 @Test public void sectionChangesOriginatingOutsideOurClickPathAreObservedImmediately(){app.j.V=7;app.j.Q=new Object();assertEquals("发现",NativeActions.selectedSection(app));assertTrue(NativeActions.availableTabs(app).isEmpty());app.j.V=1;app.j.Q=new f.b.a.a.a.a.r.w.b();assertEquals("首页",NativeActions.selectedSection(app));assertEquals(4,NativeActions.availableTabs(app).size());assertEquals(0,app.totalClicks()+app.tabBar.nativeZCalls);}
 @Test public void initializingMainHostCannotExposeUnknownRetainedTabs(){app.j.Q=null;assertFalse(NativeActions.isHomeForeground(app));assertTrue(NativeActions.availableTabs(app).isEmpty());app.j=null;assertFalse(NativeActions.isHomeForeground(app));assertEquals("",NativeActions.selectedSection(app));assertTrue(NativeActions.availableTabs(app).isEmpty());}
 @Test public void searchIsAbsentFromNavigationButOriginalExplicitActionRemainsAvailable(){assertEquals(java.util.Arrays.asList("首页","直播","发现","我的"),NativeActions.availableSections(app));assertTrue(NativeActions.selectSection(app,"搜索"));assertEquals(1,app.count("搜索"));assertEquals("搜索",NativeActions.selectedSection(app));assertEquals(0,app.captionClicks);}
 @Test public void independentPlayerAndLoginActivitiesAreNotMisclassifiedAsMain(){ActivityController<Activity> other=Robolectric.buildActivity(Activity.class).setup();try{assertFalse(NativeActions.isMainActivity(other.get()));assertFalse(NativeActions.isHomeForeground(other.get()));}finally{other.pause().stop().destroy();}}
}
