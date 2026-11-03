package android.view;
import java.util.ArrayList;
import java.util.List;
public class View implements ViewParent {
 public static final int VISIBLE=0,GONE=8;
 private int visibility;private float alpha=1f;public boolean attached=true;public ViewParent parent;
 public int width=1920,height=1080,x,y,invalidations;public boolean layoutRequested;
 public ViewTreeObserver observer=new ViewTreeObserver();
 public final List<Runnable> frames=new ArrayList<>();
 public final List<OnAttachStateChangeListener> attaches=new ArrayList<>();
 public interface OnAttachStateChangeListener {void onViewAttachedToWindow(View view);void onViewDetachedFromWindow(View view);}
 public final ViewPropertyAnimator animator=new ViewPropertyAnimator(this);
 public ViewPropertyAnimator animate(){return animator;}
 public void setAlpha(float value){alpha=value;}public float getAlpha(){return alpha;}
 public void setVisibility(int value){visibility=value;}public int getVisibility(){return visibility;}
 public boolean isAttachedToWindow(){return attached;}public ViewParent getParent(){return parent;}
 public View getRootView(){View v=this;while(v.parent instanceof View)v=(View)v.parent;return v;}
 public int getWidth(){return width;}public int getHeight(){return height;}public boolean isLayoutRequested(){return layoutRequested;}
 public void getLocationInWindow(int[] output){output[0]=x;output[1]=y;}
 public ViewTreeObserver getViewTreeObserver(){return observer;}
 public void addOnAttachStateChangeListener(OnAttachStateChangeListener listener){attaches.add(listener);}
 public void removeOnAttachStateChangeListener(OnAttachStateChangeListener listener){attaches.remove(listener);}
 public void postOnAnimation(Runnable action){frames.add(action);}public boolean removeCallbacks(Runnable action){return frames.remove(action);}
 public boolean post(Runnable action){frames.add(action);return true;}
 public void postInvalidateOnAnimation(){invalidations++;}
 public void frame(){List<Runnable> copy=new ArrayList<>(frames);frames.clear();for(Runnable task:copy)task.run();if(observer!=null&&observer.isAlive())observer.draw();}
 public void detach(){attached=false;for(OnAttachStateChangeListener listener:new ArrayList<>(attaches))listener.onViewDetachedFromWindow(this);}
 public void attach(){attached=true;for(OnAttachStateChangeListener listener:new ArrayList<>(attaches))listener.onViewAttachedToWindow(this);}
}
