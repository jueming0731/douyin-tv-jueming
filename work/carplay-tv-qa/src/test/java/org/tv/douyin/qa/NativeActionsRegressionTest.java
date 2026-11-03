package org.tv.douyin.qa;
import android.app.Activity;
import android.view.*;
import android.widget.FrameLayout;
import com.ss.android.ugc.aweme.common.widget.CarplayTabLayout;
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
public class NativeActionsRegressionTest {
 private ActivityController<Activity> controller;private Activity app;private FrameLayout root;private CarplayTabLayout strip;
 @Before public void start(){controller=Robolectric.buildActivity(Activity.class).setup().windowFocusChanged(true);app=controller.get();root=new FrameLayout(app);app.setContentView(root);strip=new CarplayTabLayout(app);strip.setId(NativeActions.TABS_ID);strip.setData(tab("recommend","推荐"),tab("follow","关注"),tab("nearby","同城"));root.addView(strip,new FrameLayout.LayoutParams(1000,90));layout();}
 @After public void stop(){controller.pause().stop().destroy();}
 private static CarplayTabLayout.TabInfo tab(String key,String title){return new CarplayTabLayout.TabInfo(key,title);}
 private void layout(){View v=app.getWindow().getDecorView();v.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));v.layout(0,0,1920,1080);}
 @Test public void availableTabsComeFromNativeModelsIncludingCustomFollowView(){List<NativeActions.Tab> result=NativeActions.availableTabs(app);assertEquals(3,result.size());assertEquals("follow",result.get(1).key);assertEquals("关注",result.get(1).title);assertEquals(1,result.get(1).index);}
 @Test public void tabViewWithoutOnClickListenerStillSelectsViaOriginalApi(){assertFalse("Shipped TabView uses its performClick override",strip.getChildAt(1).hasOnClickListeners());assertTrue(NativeActions.selectTab(app,"关注"));assertEquals(1,strip.nativeZCalls);assertEquals("follow",NativeActions.selectedTabKey(app));assertTrue(NativeActions.isTabSelected(app,"关注"));}
 @Test public void originalLoginInterceptionCannotBeBypassedByForcingPager(){strip.interceptFollow=true;assertTrue("Command is delegated; authentication result remains original",NativeActions.selectTab(app,"follow"));assertEquals(1,strip.authRequests);assertEquals("recommend",NativeActions.selectedTabKey(app));}
 @Test public void unknownTabCannotSelectAnArbitraryIndex(){assertFalse(NativeActions.selectTab(app,"不存在"));assertEquals(0,strip.nativeZCalls);assertEquals("recommend",NativeActions.selectedTabKey(app));}
 @Test public void modelOrderIsNotGuessedFromHardcodedLabels(){strip.setData(tab("theater","放映厅"),tab("nearby","同城"),tab("follow","关注"),tab("recommend","推荐"));layout();assertTrue(NativeActions.selectTab(app,"follow"));assertEquals(2,strip.getSelectedTabPosition());}
 @Test public void freeDramaIsFilteredWithoutRenumberingOriginalTabModels(){strip.setData(tab("serverDrama","免费看剧"),tab("theater","放映厅"),tab("free","免费看剧"),tab("follow","关注"),tab("recommend","推荐"));layout();List<NativeActions.Tab> tabs=NativeActions.availableTabs(app);assertEquals(3,tabs.size());assertEquals("theater",tabs.get(0).key);assertEquals(1,tabs.get(0).index);assertEquals("follow",tabs.get(1).key);assertEquals(3,tabs.get(1).index);assertTrue(NativeActions.selectTab(app,"follow"));assertEquals(3,strip.getSelectedTabPosition());assertEquals("follow",NativeActions.selectedTabKey(app));assertEquals(5,strip.u0.size());}
 @Test public void hiddenDramaCannotBeSelectedThroughTitleOrKeyAndDoesNotInventSelection(){strip.setData(tab("free","免费看剧"),tab("recommend","推荐"));layout();assertEquals("",NativeActions.selectedTabKey(app));assertFalse(NativeActions.selectTab(app,"free"));assertFalse(NativeActions.selectTab(app,"免费看剧"));assertEquals(0,strip.nativeZCalls);assertEquals(0,strip.getSelectedTabPosition());}
 @Test public void filteringIsExactAndKeepsOtherTheaterAndUnknownNativeCategories(){strip.setData(tab("theater","放映厅"),tab("freeform","自由创作"),tab("unknown","短剧解说"));layout();assertEquals(3,NativeActions.availableTabs(app).size());assertTrue(NativeActions.selectTab(app,"freeform"));assertEquals(1,strip.getSelectedTabPosition());}
 @Test public void deliberatelyAlphaHiddenOriginalStripStillWorks(){strip.setAlpha(0f);assertEquals(3,NativeActions.availableTabs(app).size());assertTrue(NativeActions.selectTab(app,"同城"));assertEquals("nearby",NativeActions.selectedTabKey(app));}
 @Test public void zeroHeightReplacementRetainsTheHomeNativeSelectionProtocol(){strip.getLayoutParams().height=0;strip.setLayoutParams(strip.getLayoutParams());strip.setAlpha(0f);layout();assertEquals(0,strip.getHeight());assertEquals(3,NativeActions.availableTabs(app).size());assertTrue(NativeActions.selectTab(app,"同城"));assertEquals("nearby",NativeActions.selectedTabKey(app));}
 @Test public void hiddenOrOffscreenRetainedStripCannotReceiveCommands(){strip.setVisibility(View.GONE);assertTrue(NativeActions.availableTabs(app).isEmpty());assertFalse(NativeActions.selectTab(app,"follow"));strip.setVisibility(View.VISIBLE);strip.setTranslationX(3000);assertTrue(NativeActions.availableTabs(app).isEmpty());assertEquals(0,strip.nativeZCalls);}
}
