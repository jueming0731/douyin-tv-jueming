package org.tv.douyin.qa;

import android.view.View;
import com.ss.android.ugc.aweme.discovery.dataclass.DiscoveryChannel;
import java.time.Duration;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.ChannelDirectory;
import static org.junit.Assert.*;
import static org.tv.douyin.qa.MainActivityFixture.tab;

/**
 * v5 screen 06 inventory: one flat list built only from the original section/tab models, grouped
 * 当前视频 / 推荐 / 关注 · 短剧 / 直播 / 发现 / tail (搜索 我的 设置 退出). Fixture models are the
 * verified native shapes (CarplayMenuFragment j.V/Q/R/S, home e.J/w/p/t, live f1/j1, discover
 * w.d.e/u.b); nothing here proves which server tab is 免费看剧 on a real account.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class ChannelDirectoryRegressionTest {
 private ActivityController<MainActivityFixture> controller;private MainActivityFixture app;private FakeHost host;private ChannelDirectory directory;
 @Before public void start(){
  controller=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);app=controller.get();
  host=new FakeHost(app);host.pager=app.pager;directory=new ChannelDirectory(host);
  app.installLive(new f.a.a.a.f.z1.f(11,"推荐"),new f.a.a.a.f.z1.f(12,"体育"));
  app.installDiscover(new DiscoveryChannel("food","美食",0),new DiscoveryChannel("movie","影视",0));
 }
 @After public void stop(){directory.cancelPending();controller.pause().stop().destroy();}
 private static List<String> titles(List<ChannelDirectory.Entry> entries){ArrayList<String> out=new ArrayList<>();for(ChannelDirectory.Entry e:entries)out.add(e.title);return out;}
 private static List<String> groups(List<ChannelDirectory.Entry> entries){ArrayList<String> out=new ArrayList<>();for(ChannelDirectory.Entry e:entries)out.add(e.group);return out;}

 @Test public void flatListIsGroupedInSpecOrderFromNativeModels(){
  List<ChannelDirectory.Entry> list=directory.refresh();
  // 直播 and 发现 are one entry each: their categories are the tabs of the card page, not rows here.
  assertEquals(Arrays.asList("当前视频","推荐","同城","放映厅","关注","短剧","直播","发现","搜索","我的","设置","退出"),titles(list));
  assertEquals(Arrays.asList("","首页","首页","首页","关注 · 短剧","关注 · 短剧","直播 · 发现","直播 · 发现","tail","tail","tail","tail"),groups(list));
  assertEquals("home:free",list.get(5).key);assertEquals("The 免费看剧 tab is listed once, as 短剧",1,Collections.frequency(titles(list),"短剧"));
  assertFalse(titles(list).contains("免费看剧"));
  assertEquals(ChannelDirectory.KEY_LIVE,list.get(6).key);assertEquals(ChannelDirectory.KIND_LIVE,list.get(6).kind);assertTrue(list.get(6).opensFirstItem());
  assertEquals(ChannelDirectory.KEY_DISCOVER,list.get(7).key);assertEquals(ChannelDirectory.KIND_EXIT,list.get(11).kind);
  assertFalse("A plain home feed plays at once",list.get(1).opensFirstItem());
 }
 @Test public void currentVideoRowExistsOnlyWhileAFeedIsVisible(){
  host.pager=null;List<ChannelDirectory.Entry> list=directory.refresh();
  assertNull(directory.find(ChannelDirectory.KEY_VIDEO));assertEquals("推荐",list.get(0).title);
 }
 @Test public void dramaFallsBackToTheTheaterTabDefinitionAndThenToADiscoverChannel(){
  app.setTabs(tab("recommend","推荐"),tab("follow","关注"),tab("theater","放映厅"));
  List<ChannelDirectory.Entry> list=directory.refresh();
  assertEquals("home:theater",directory.find("home:theater").key);assertEquals("短剧",directory.find("home:theater").title);assertEquals(ChannelDirectory.GROUP_FOLLOW,directory.find("home:theater").group);
  app.setTabs(tab("recommend","推荐"),tab("follow","关注"));
  app.installDiscover(new DiscoveryChannel("food","美食",0),new DiscoveryChannel("drama","免费看剧",0));
  list=directory.refresh();
  ChannelDirectory.Entry drama=directory.find("discover:drama");assertEquals("短剧",drama.title);assertEquals(ChannelDirectory.KIND_DISCOVER,drama.kind);assertEquals(ChannelDirectory.GROUP_FOLLOW,drama.group);
  assertFalse("Mapped channel is not repeated under 发现",titles(list).contains("发现 · 免费看剧"));
 }
 @Test public void sectionsWithoutAnOriginalListenerAreNotListedAndUnloadedSectionsGetOneEntry(){
  app.disableSection(7);app.disableSection(5);app.j.R.remove(8);
  List<ChannelDirectory.Entry> list=directory.refresh();
  assertNull(directory.find(ChannelDirectory.KEY_DISCOVER));assertNull("搜索 needs the native section",directory.find(ChannelDirectory.KEY_SEARCH));
  assertEquals("直播",directory.find(ChannelDirectory.KEY_LIVE).title);
  assertEquals(Arrays.asList("我的","设置","退出"),titles(list).subList(list.size()-3,list.size()));
 }
 @Test public void currentChannelComesFromTheNativeModelNotFromFocus(){
  List<ChannelDirectory.Entry> list=directory.refresh();
  assertEquals("home:recommend",directory.currentKey());assertEquals(1,directory.indexOfCurrent(list));
  app.tabBar.z("nearby");assertEquals("home:nearby",directory.currentKey());assertEquals(2,directory.indexOfCurrent(list));
  app.j.V=8;app.j.Q=app.j.R.get(8);((f.a.a.a.f.f1)((f.a.a.a.s.f)app.j.Q).K).n.current=1;
  assertEquals("live:12",directory.currentKey());assertEquals("the native category marks the one 直播 entry",6,directory.indexOfCurrent(list));
 }
 @Test public void feedContextAndFollowCurrentReadTheNativeCurrentPage(){
  assertTrue(directory.feedContext());assertFalse(directory.followCurrent());
  app.tabBar.z("follow");assertTrue(directory.followCurrent());assertTrue(directory.feedContext());
  app.j.V=7;app.j.Q=app.j.R.get(7);assertFalse("Discover grid is not a feed",directory.feedContext());assertFalse(directory.followCurrent());
  app.j.V=8;app.j.Q=app.j.R.get(8);assertFalse(directory.feedContext());
 }
 @Test public void pageVideoAndExitEntriesRouteThroughTheHost(){
  final int[] exits={0};directory.setExitAction(()->exits[0]++);directory.refresh();
  assertTrue(directory.select(directory.find(ChannelDirectory.KEY_SEARCH)));assertEquals(Collections.singletonList("search"),host.pages);
  assertTrue(directory.select(directory.find(ChannelDirectory.KEY_VIDEO)));assertEquals(1,host.videoPanels);
  assertTrue(directory.select(directory.find(ChannelDirectory.KEY_EXIT)));assertEquals(1,exits[0]);
  assertEquals("No native section was clicked",0,app.totalClicks());
 }
 @Test public void homeTabSelectionUsesTheOriginalStripCommandOnce(){
  directory.refresh();int before=app.tabBar.nativeZCalls;
  assertTrue(directory.select(directory.find("home:nearby")));ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(500));
  assertEquals(before+1,app.tabBar.nativeZCalls);assertEquals("home:nearby",directory.currentKey());assertFalse(directory.pending());assertTrue(host.hints.isEmpty());
 }
 @Test public void liveCategoryFromAnotherSectionClicksTheOriginalSectionButtonFirst(){
  directory.refresh();assertTrue(directory.select(directory.find(ChannelDirectory.KEY_LIVE)));
  assertEquals(1,app.count("直播"));assertEquals(8,app.j.V);assertTrue(directory.pending());
  directory.cancelPending();assertFalse(directory.pending());
 }
}
