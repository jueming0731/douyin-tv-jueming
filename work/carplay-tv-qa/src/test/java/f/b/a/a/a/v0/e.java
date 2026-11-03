package f.b.a.a.a.v0;
import android.app.Activity;
/** Native internal router boundary; no implicit Android intent or old feed data is accepted. */
public final class e {
 private static final e instance=new e();public static int calls;public static String route;public static Activity caller;public static boolean accepted=true;
 public static e b(){return instance;}
 public boolean c(Activity activity,String value){calls++;caller=activity;route=value;return accepted;}
 public static void reset(){calls=0;route=null;caller=null;accepted=true;}
}
