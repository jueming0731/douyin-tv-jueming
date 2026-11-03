package f.a.a.a.f;
import android.content.Context;
import android.widget.FrameLayout;
import com.bytedance.android.live.iotdux.tabs.DuxTabLayout;
/** Native LiveDrawerFeedPageFragment model/widget field boundary, not actual SDK execution. */
public final class f1 {
 public final DuxTabLayout p;public final NativePager n;public final j1 t=new j1();
 public f1(Context context){n=new NativePager(context);n.adapter=t;p=new DuxTabLayout(context,n);}
 public void bind(f.a.a.a.f.z1.f... items){t.a.clear();java.util.Collections.addAll(t.a,items);p.bind(t);}
 public static final class NativePager extends FrameLayout {public int current;public Object adapter;public NativePager(Context c){super(c);}public int getCurrentItem(){return current;}public Object getAdapter(){return adapter;}}
}
