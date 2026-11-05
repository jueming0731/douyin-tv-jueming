package org.tv.douyin.qa;

import com.ss.android.ugc.aweme.theater.ui.ImmersiveVideoActivity;
import java.util.List;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.tv.douyin.patch.TheaterEpisodes;
import static org.junit.Assert.*;

/** 短剧: ↑↓ and 选集 switch episodes through the native view model's W5, never by paging. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
public class TheaterEpisodesTest {
 private ImmersiveVideoActivity app;private f.b.a.a.a.g.a.f vm;
 @Before public void start(){
  app=Robolectric.buildActivity(ImmersiveVideoActivity.class).setup().get();vm=app.fragment.panel.vm;
  for(int i=1;i<=3;i++)vm.episodes.add(new f.b.a.a.a.g.d.i.g(i,"第"+i+"集","ep"+i));
  vm.playing=(f.b.a.a.a.g.d.i.g)vm.episodes.get(1);
 }
 @Test public void listsEveryEpisodeWithThePlayingOneMarked(){
  List<TheaterEpisodes.Episode> all=TheaterEpisodes.episodes(app);
  assertEquals(3,all.size());assertTrue(all.get(1).current);assertFalse(all.get(0).current);
  assertEquals("第 2 集",all.get(1).label());
 }
 @Test public void upAndDownAreThePreviousAndNextEpisode(){
  assertEquals(TheaterEpisodes.SWITCHED,TheaterEpisodes.step(app,1));assertEquals(3,vm.playing.getSeq());
  assertEquals("the end is reported, nothing switches",TheaterEpisodes.LAST,TheaterEpisodes.step(app,1));assertEquals(1,vm.switches);
  assertEquals(TheaterEpisodes.SWITCHED,TheaterEpisodes.step(app,-1));assertEquals(TheaterEpisodes.SWITCHED,TheaterEpisodes.step(app,-1));
  assertEquals(TheaterEpisodes.FIRST,TheaterEpisodes.step(app,-1));assertEquals(1,vm.playing.getSeq());
 }
 @Test public void pickingAnEpisodeUsesTheNativeSwitch(){
  assertTrue(TheaterEpisodes.play(app,TheaterEpisodes.episodes(app).get(0)));assertEquals(1,vm.playing.getSeq());assertEquals(1,vm.switches);
 }
}
