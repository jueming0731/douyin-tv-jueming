package android.os;
import java.util.*;
public class Handler {
 public boolean accepts=true;
 public static boolean queue;private static final List<Runnable> posted=new ArrayList<>(),delayed=new ArrayList<>();private static final java.util.Map<Runnable,Long> delays=new java.util.IdentityHashMap<>();
 public Handler(Looper loop){}
 public boolean post(Runnable action){if(!accepts)return false;synchronized(posted){if(queue){posted.add(action);return true;}}action.run();return true;}
 public boolean postDelayed(Runnable action,long delay){synchronized(delayed){delayed.add(action);delays.put(action,delay);}return true;}
 public void removeCallbacks(Runnable action){synchronized(delayed){delayed.remove(action);delays.remove(action);}}
 public static void drain(){while(true){Runnable action;synchronized(posted){if(posted.isEmpty())return;action=posted.remove(0);}action.run();}}
 public static void fireThrough(long ms){List<Runnable> copy=new ArrayList<>();synchronized(delayed){for(Runnable r:delayed)if(delays.get(r)<=ms)copy.add(r);}for(Runnable r:copy){synchronized(delayed){delayed.remove(r);delays.remove(r);}r.run();}}
 public static void timeout(){List<Runnable> copy;synchronized(delayed){copy=new ArrayList<>(delayed);}for(Runnable action:copy)action.run();}
}
