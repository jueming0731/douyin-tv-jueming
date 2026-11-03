import org.tv.douyin.patch.QualityPolicy;import com.ss.android.ugc.aweme.feed.model.Aweme;import fixture.Video;import f.b.a.a.a.q0.e.o;import android.os.Looper;import java.util.*;
public final class QualityReloadTest {
 public static final class Listener {public final Object g=o.player;}
 static int count;static void eq(Object a,Object b,String why){if(!Objects.equals(a,b))throw new AssertionError(why+": "+a+" != "+b);count++;}
 static Aweme clip(){return new Aweme(new Video(new Video.Rate(1280,720),new Video.Rate(1920,1080)));}
 public static void main(String[] args){
  Aweme a=clip();a.getVideo().atomic.set(a.getVideo().automatic);o.reset(a,o.State.Playing,37_500,1.5f);QualityPolicy.setQuality(null,1080);
  boolean directRejected=false;try{o.p.w(a,37_500,o.d,o.e);}catch(IllegalStateException expected){directRejected=true;}eq(directRejected,true,"fixture rejects the old Play-only reload");
  o.reset(a,o.State.Playing,37_500,1.5f);eq(QualityPolicy.applyCurrentQuality(),true,"Playing quality reload is accepted");
  eq(o.events,Arrays.asList("Stop","Play"),"native Stop happens before native Play");eq(o.lastReset,false,"Stop keeps native surface/cache");eq(o.stoppedTag,"fixture-scene","attach tag matches");eq(o.stoppedAid,"fixture-clip","stop matches clip");
  eq(o.player.position,37_500,"position captured before Stop resets engine");eq(o.e,1.5f,"speed captured before Stop resets speed");eq(o.selected.width,1920,"manual target source actually rebuilt");eq(o.b,a,"quality change stays on same clip");eq(o.completedEvents,0,"quality Stop never emits Complete");eq(o.illegalPlayCalls,0,"new path avoids Playing->Play");
  Aweme paused=clip();o.reset(paused,o.State.Paused,15_000,.75f);QualityPolicy.setQuality(null,1080);eq(QualityPolicy.applyCurrentQuality(),true,"Paused quality reload accepted");eq(o.events,Arrays.asList("Stop","Play"),"paused path also stops first");
  QualityPolicy.onDecoded(1920,1080);eq(o.state,o.State.Playing,"a size notification is not a rendered frame");QualityPolicy.onFirstFrameFrom(new Listener());eq(o.state,o.State.Paused,"pause restored only after rendered frame");eq(o.pauseCalls,1,"one pause restoration");eq(o.player.position,15_000,"paused position retained");eq(o.e,.75f,"paused playback speed retained");eq(o.completedEvents,0,"paused reload has no completion");
  Aweme auto=clip();QualityPolicy.selectAddress(auto.getVideo(),1080,false,(mime,w,h,fps)->true);eq(QualityPolicy.diagnosticsFor(auto.getVideo()).requestedTarget,1080,"AUTO test begins with cached manual diagnostics");o.reset(auto,o.State.Playing,12_345,1.25f);QualityPolicy.setQuality(null,0);
  eq(QualityPolicy.applyCurrentQuality(),true,"auto reload accepted");eq(o.automaticSelections,1,"AUTO clears old manual cached selection");eq(o.selected.width,1280,"original automatic selector chooses its own source");eq(auto.getVideo().atomic.get(),auto.getVideo().automatic,"atomic now contains native auto result");eq(o.player.position,12_345,"AUTO retains position");eq(o.e,1.25f,"AUTO retains speed");
  eq(QualityPolicy.currentDiagnostics().requestedTarget,0,"AUTO diagnostic target is not stale manual target");eq(QualityPolicy.currentDiagnostics().selected.originalSelection,true,"AUTO source marked native selection");eq(o.completedEvents,0,"AUTO does not advance clip");
  Looper.main=false;int before=o.stopCalls;eq(QualityPolicy.applyCurrentQuality(),false,"background call rejected safely");eq(o.stopCalls,before,"background call cannot stop player");Looper.main=true;
  o.b=null;eq(QualityPolicy.applyCurrentQuality(),false,"no current clip does not stop unrelated playback");eq(o.stopCalls,before,"missing clip leaves native player untouched");
  System.out.println("Quality native reload: "+count+" checks passed");
 }
}
