package f.b.a.a.a.q0.h;
import f.b.a.a.a.q0.e.o;
/** Exact shipped AsyncPlayer identity and delegate field; blocking accessors must not run in a frame hook. */
public class d extends o.Player {
 public Object a;public final android.os.Handler c=new android.os.Handler(android.os.Looper.getMainLooper());public static int blockingReads;public static boolean rejectBlockingReads;
 public d(Object value){a=value;}
 private o.Player inner(){blockingReads++;if(rejectBlockingReads)throw new AssertionError("decoder callback used AsyncPlayer blocking getter");return (o.Player)a;}
 public int getCurrentPosition(){return inner().getCurrentPosition();}public int getDuration(){return inner().getDuration();}
}
