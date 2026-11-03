package f.b.a.a.a.q0.e;
import fixture2.*;import org.tv.douyin.patch.QualityPolicy;import org.tv.douyin.patch.MediaSourceResolver;
public class o {
 public static final o p=new o();public static Aweme b;public static String d="original-scene";public static float e=1.25f;
 public static boolean paused,stopped,preparing;public static final q1 l=new q1();public static int stops,plays;public static Video.Address selected;public static final Player player=new f.b.a.a.a.q0.h.f();public static Player active=new f.b.a.a.a.q0.h.d(player);
 public static Player f(){return active;}public boolean j(){return paused;}public boolean k(){return !paused&&!stopped;}
 public void z(boolean reset,String attach,String id){if(!d.equals(attach)||!b.getAid().equals(id))throw new AssertionError("scene changed");stops++;stopped=true;e=1;player.position=0;}
 public void w(Aweme item,int position,String attach,float speed){if(MediaSourceResolver.beforePlay(this,item,position,attach,speed))return;if(!stopped)throw new AssertionError("Play before Stop");b=item;player.position=position;e=speed;stopped=false;plays++;selected=(Video.Address)QualityPolicy.selectAddress(item.getVideo(),QualityPolicy.getQuality(null),false,(m,w,h,fps)->true);QualityPolicy.onPlaybackStarted(item.getVideo());}
 public void p(boolean user,boolean automatic){paused=true;}
 public static class Player {public int position=34567,positionReads,durationReads,seeks;public int getCurrentPosition(){positionReads++;return position;}public int getDuration(){durationReads++;return 120000;}public void seekTo(int value){seeks++;position=value;}}
}
