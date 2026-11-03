package androidx.viewpager2.widget;
import android.content.Context;
import android.widget.FrameLayout;
/** An original-player boundary fixture; intentionally does not implement remote behavior. */
public class ViewPager2 extends FrameLayout {
 public int transitions;
 private int current;
 private int scrollState;
 private final Adapter adapter = new Adapter();
 public ViewPager2(Context c){super(c);}
 public int getCurrentItem(){return current;}
 public int getScrollState(){return scrollState;}
 public void setTestScrollState(int value){scrollState=value;}
 public Adapter getAdapter(){return adapter;}
 public void f(int item,boolean smooth){if(item<0||item>=adapter.getItemCount())throw new IndexOutOfBoundsException();current=item;transitions++;}
 public static class Adapter {public int getItemCount(){return 24;}}
}
