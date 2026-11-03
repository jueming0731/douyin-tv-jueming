package android.os;
import java.util.ArrayList;
import java.util.List;
public final class Handler {
 private static final List<Runnable> tasks=new ArrayList<>();
 public Handler(Looper looper){}
 public boolean post(Runnable task){tasks.add(task);return true;}
 public static void drain(){List<Runnable> copy=new ArrayList<>(tasks);tasks.clear();for(Runnable task:copy)task.run();}
}
