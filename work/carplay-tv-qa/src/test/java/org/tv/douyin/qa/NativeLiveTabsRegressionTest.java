package org.tv.douyin.qa;
import android.view.*;
import android.widget.FrameLayout;
import com.ss.android.ugc.aweme.carplay.main.CarPlayMainActivity;
import com.ss.android.ugc.aweme.common.widget.CarplayTabLayout;
import f.a.a.a.f.f1;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.NativeActions;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeLiveTabsRegressionTest {
 private ActivityController<CarPlayMainActivity> controller;private CarPlayMainActivity app;private FrameLayout root;private CarplayTabLayout home;private f1 page;private f.a.a.a.s.f drawer;
 @Before public void start(){controller=Robolectric.buildActivity(CarPlayMainActivity.class).setup().windowFocusChanged(true);app=controller.get();root=new FrameLayout(app);app.setContentView(root);home=new CarplayTabLayout(app);home.setId(NativeActions.TABS_ID);home.setData(new CarplayTabLayout.TabInfo("recommend","推荐"),new CarplayTabLayout.TabInfo("follow","关注"),new CarplayTabLayout.TabInfo("nearby","同城"));home.setAlpha(0f);root.addView(home,new FrameLayout.LayoutParams(1500,90));page=new f1(app);page.bind(item(300,"热门"),item(23,"关注"),item(50,"新星"),item(71,"游戏"));root.addView(page.p,new FrameLayout.LayoutParams(1500,100));root.addView(page.n,new FrameLayout.LayoutParams(1920,900,Gravity.BOTTOM));drawer=new f.a.a.a.s.f();drawer.I=page;drawer.K=page;app.j.V=8;app.j.Q=drawer;layout();}
 @After public void stop(){controller.pause().stop().destroy();}
 private static f.a.a.a.f.z1.f item(long id,String title){return new f.a.a.a.f.z1.f(id,title);}
 private void layout(){View v=app.getWindow().getDecorView();v.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));v.layout(0,0,1920,1080);}
 @Test public void liveCategoriesComeFromOriginalItemModelInItsNativeOrder(){List<NativeActions.Tab> tabs=NativeActions.availableTabs(app);assertEquals(4,tabs.size());assertEquals("热门",tabs.get(0).title);assertEquals("live:300",tabs.get(0).key);assertEquals("关注",tabs.get(1).title);assertEquals("live:23",tabs.get(1).key);assertTrue(tabs.get(0).selected);assertSame(page.p,NativeActions.currentSubTabStrip(app));assertEquals(0,home.nativeZCalls);}
 @Test public void replacingLivePagerAdapterCannotExposeOrClickStaleCategories(){page.n.adapter=new Object();assertTrue(NativeActions.availableTabs(app).isEmpty());assertFalse(NativeActions.selectTab(app,"live:23"));assertEquals(0,page.p.nativeClickCalls);page.n.adapter=page.t;assertEquals(4,NativeActions.availableTabs(app).size());assertTrue(NativeActions.selectTab(app,"live:23"));assertEquals(1,page.p.nativeClickCalls);}
 @Test public void titlesUseOriginalAdapterDisplayPolicyRatherThanInventedNames(){page.t.displayNames.put(23L,"我的关注");assertEquals("我的关注",NativeActions.availableTabs(app).get(1).title);}
 @Test public void selectionUsesListenerlessRealTabViewAndOriginalCallback(){assertFalse(page.p.i(1).g.hasOnClickListeners());assertTrue(NativeActions.selectTab(app,"live:23"));assertEquals(1,page.p.nativeClickCalls);assertEquals(1,page.p.originalInterceptorCalls);assertEquals(1,page.p.rawSelections);assertEquals("live:23",NativeActions.selectedTabKey(app));assertEquals(0,home.nativeZCalls);}
 @Test public void originalInterceptionKeepsFocusedRequestSeparateFromNativeSelection(){page.p.interceptIndex=1;assertTrue(NativeActions.selectTab(app,"关注"));assertEquals(1,page.p.authRequests);assertEquals(0,page.p.rawSelections);assertEquals("live:300",NativeActions.selectedTabKey(app));assertFalse(NativeActions.isTabSelected(app,"关注"));}
 @Test public void currentLiveFollowCannotSelectTheRetainedHomeFollowTab(){assertTrue(NativeActions.selectTab(app,"关注"));assertEquals(1,page.n.current);assertEquals(0,home.nativeZCalls);assertFalse(NativeActions.selectTab(app,"nearby"));assertFalse(NativeActions.selectTab(app,"live:999999"));assertEquals(1,page.p.nativeClickCalls);}
 @Test public void retainedLivePageIsNotUsedWhenItsDrawerCurrentChildIsSomethingElse(){drawer.K=new Object();assertEquals(View.VISIBLE,page.p.getVisibility());assertTrue(NativeActions.availableTabs(app).isEmpty());assertFalse(NativeActions.selectTab(app,"热门"));assertEquals(0,page.p.nativeClickCalls);}
 @Test public void changingTheNativePrimaryBackHomeChangesTheModelWithoutOurClickCache(){app.j.V=1;app.j.Q=new f.b.a.a.a.a.r.w.b();List<NativeActions.Tab> tabs=NativeActions.availableTabs(app);assertEquals(3,tabs.size());assertEquals("recommend",tabs.get(0).key);assertEquals("nearby",tabs.get(2).key);assertSame(home,NativeActions.currentSubTabStrip(app));assertEquals(0,page.p.nativeClickCalls+home.nativeZCalls);}
 @Test public void alphaOnlyReplacementWorksButHiddenOrOffscreenLiveStripCannotBeActivated(){page.p.setAlpha(0f);assertEquals(4,NativeActions.availableTabs(app).size());assertTrue(NativeActions.selectTab(app,"新星"));page.p.setVisibility(View.GONE);assertTrue(NativeActions.availableTabs(app).isEmpty());assertFalse(NativeActions.selectTab(app,"热门"));page.p.setVisibility(View.VISIBLE);page.p.setTranslationX(3000);assertTrue(NativeActions.availableTabs(app).isEmpty());assertEquals(1,page.p.nativeClickCalls);}
 @Test public void detachedTabViewCannotDispatchAnAction(){View nativeTab=page.p.i(1).g;page.p.removeView(nativeTab);assertFalse(NativeActions.selectTab(app,"关注"));assertEquals(0,page.p.nativeClickCalls);}
 @Test public void zeroHeightLiveStripStillDispatchesThroughItsOriginalTabViewOverride(){page.p.getLayoutParams().height=0;page.p.setLayoutParams(page.p.getLayoutParams());page.p.setAlpha(0f);layout();assertEquals(0,page.p.getHeight());assertEquals(4,NativeActions.availableTabs(app).size());assertTrue(NativeActions.selectTab(app,"新星"));assertEquals(1,page.p.nativeClickCalls);assertEquals(1,page.p.originalInterceptorCalls);assertEquals("live:50",NativeActions.selectedTabKey(app));}
}
