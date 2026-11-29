package androidx.viewpager2.widget;
import android.content.Context;
import android.widget.FrameLayout;
/**
 * An original-player boundary fixture; intentionally does not implement remote behavior. The adapter
 * is replaceable so a test can install the native short-video feed adapter identity
 * ({@code f.b.a.a.a.d.g.n}, public field {@code b == pager}) that the v5 host requires.
 */
public class ViewPager2 extends FrameLayout {
 public int transitions;
 private int current;
 private int scrollState;
 private Adapter adapter = new Adapter();
 public ViewPager2(Context c){super(c);}
 public int getCurrentItem(){return current;}
 public int getScrollState(){return scrollState;}
 public void setTestScrollState(int value){scrollState=value;}
 public Adapter getAdapter(){return adapter;}
 public void setAdapter(Adapter value){adapter=value;}
 public void f(int item,boolean smooth){if(adapter==null||item<0||item>=adapter.getItemCount())throw new IndexOutOfBoundsException();current=item;transitions++;}
 public static class Adapter {public int count=24;public int getItemCount(){return count;}}
}
