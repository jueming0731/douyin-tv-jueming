package f.b.a.a.a.q0.e;
import com.ss.android.ugc.aweme.feed.model.Aweme;import fixture.Video;import org.tv.douyin.patch.QualityPolicy;import java.util.*;
/** Focused model of the observed original Playing/Paused -> Stop -> Stopped -> Play contract. */
public class o {
 public enum State {Playing,Paused,Stopped,Preparing,Init}
 public static final o p=new o();public static Aweme b;public static String d="fixture-scene";public static float e=1f;public static State state=State.Playing;
 public static int stopCalls,playCalls,completedEvents,automaticSelections,illegalPlayCalls,pauseCalls;public static boolean lastReset;public static String stoppedTag,stoppedAid;public static Video.Address selected;public static final List<String> events=new ArrayList<>();
 public static final Player player=new Player();public static Player f(){return player;}
 public boolean j(){return state==State.Paused;}
 public void z(boolean reset,String tag,String aid){if(!d.equals(tag)||!b.getAid().equals(aid))throw new IllegalArgumentException("stop target mismatch");lastReset=reset;stoppedTag=tag;stoppedAid=aid;stopCalls++;events.add("Stop");state=State.Stopped;player.position=0;e=1f;}
 public void w(Aweme aweme,int position,String tag,float speed){
  if(state==State.Playing||state==State.Paused){illegalPlayCalls++;throw new IllegalStateException("Playing/Paused have no Play handler");}
  b=aweme;d=tag;e=speed;state=State.Preparing;playCalls++;events.add("Play");Video v=aweme.getVideo();
  if(QualityPolicy.getQuality(null)==QualityPolicy.AUTO){Object cached=v.atomic.get();if(cached==null){automaticSelections++;cached=v.automatic;v.atomic.set(cached);}selected=((Video.Rate)cached).address;}
  else selected=(Video.Address)QualityPolicy.selectAddress(v,QualityPolicy.getQuality(null),false,(mime,w,h,fps)->true);
  player.position=position;state=State.Playing;QualityPolicy.onPlaybackStarted();
 }
 public void p(boolean notify,boolean user){pauseCalls++;state=State.Paused;events.add("Pause");}
 public static void reset(Aweme clip,State initial,int position,float speed){b=clip;d="fixture-scene";e=speed;state=initial;player.position=position;stopCalls=playCalls=completedEvents=automaticSelections=illegalPlayCalls=pauseCalls=0;lastReset=true;stoppedTag=stoppedAid=null;selected=null;events.clear();}
 public static class Player {public int position;public int getCurrentPosition(){return position;}public int getDuration(){return 100_000;}public void seekTo(int p){position=p;}}
}
