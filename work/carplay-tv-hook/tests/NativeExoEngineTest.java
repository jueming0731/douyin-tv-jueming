package org.tv.douyin.patch;
import fixture2.*;import f.b.a.a.a.q0.e.o;import com.google.android.exoplayer2.*;
public final class NativeExoEngineTest {
 static int checks;static void check(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
 public static void main(String[] args)throws Exception {
  MediaSourceResolverTest.reset();MediaSourceResolverTest.allowHardware();QualityPolicy.setQuality(null,1080);
  Video video=MediaSourceResolverTest.video(1080);Aweme aweme=new Aweme("3101",video);o.b=aweme;
  androidx.viewpager2.widget.ViewPager2 pager=new androidx.viewpager2.widget.ViewPager2();pager.adapter=new f.b.a.a.a.d.g.n(pager,aweme);
  NativePlaybackSource old=MediaSourceResolver.nativePlaybackWindow(pager).get(0);
  NativePlaybackSource source=MediaSourceResolver.beginNativePlayerWindow(pager).get(0);source.requireCurrent();checks++;
  try{old.requireCurrent();throw new AssertionError("old scope retained");}catch(java.io.IOException expected){checks++;}
  source.startPositionMs=3456;
  NativeExoEngine.verifyRuntime();check(SimpleExoPlayer.Builder.builds==0);
  final int[] events={0,0,0,0,0};NativeExoEngine e=new NativeExoEngine();
  e.prepare(null,source,null,new NativeExoEngine.Events(){public void prepared(){events[0]++;}public void frame(){events[1]++;}public void size(int w,int h){if(w==1440&&h==1080)events[2]++;}public void error(int code){events[3]++;}public void ended(){events[4]++;}});
  ExoPlayer.Fake player=SimpleExoPlayer.Builder.last;
  check(SimpleExoPlayer.Builder.builds==1);check(player.volume==0);check(player.position==3456);check(events[0]==1&&events[1]==0);
  check(player.source instanceof com.google.android.exoplayer2.source.ProgressiveMediaSource);
  DefaultLoadControl load=(DefaultLoadControl)SimpleExoPlayer.Builder.load;check(load.bytes==2*1024*1024&&load.max==3000&&!load.timeFirst);
  DefaultRenderersFactory renderers=(DefaultRenderersFactory)SimpleExoPlayer.Builder.renderers;
  check(renderers.selector.getDecoderInfos("video/avc",false,false).size()==1);check(renderers.selector.getDecoderInfos("audio/aac",false,false).size()==2);
  e.start();check(e.isPlaying());e.pause();check(!e.isPlaying());e.seekTo(100);check(e.getCurrentPosition()==100);
  player.listener.onRenderedFirstFrame();check(events[1]==1);player.listener.onVideoSizeChanged(new Player.Size());check(events[2]==1);
  Player.Size rotated=new Player.Size();rotated.unappliedRotationDegrees=90;player.listener.onVideoSizeChanged(rotated);check(events[3]==1);
  player.listener.onPlaybackStateChanged(4);check(events[4]==1);e.release();check(player.released);
  player.listener.onRenderedFirstFrame();player.listener.onPlaybackStateChanged(4);check(events[1]==1&&events[4]==1);
  try{new NativePlaybackSource(null,null,null,0);throw new AssertionError("null source accepted");}catch(IllegalArgumentException expected){checks++;}
  System.out.println("Embedded Exo adapter: "+checks+" checks passed (protocol fixtures, NOT decoder execution)");
 }
}
