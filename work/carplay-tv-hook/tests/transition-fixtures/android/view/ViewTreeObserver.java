package android.view;
import java.util.ArrayList;
import java.util.List;
public class ViewTreeObserver {
 public interface OnPreDrawListener {boolean onPreDraw();}
 public interface OnDrawListener {void onDraw();}
 public final List<OnPreDrawListener> listeners=new ArrayList<>();
 public final List<OnDrawListener> drawListeners=new ArrayList<>();
 public int acceptedDraws,canceledDraws;
 public boolean alive=true,dispatchingDraw;
 public boolean isAlive(){return alive;}
 public void addOnPreDrawListener(OnPreDrawListener listener){listeners.add(listener);}
 public void removeOnPreDrawListener(OnPreDrawListener listener){listeners.remove(listener);}
 public void addOnDrawListener(OnDrawListener listener){drawListeners.add(listener);}
 public void removeOnDrawListener(OnDrawListener listener){if(dispatchingDraw)throw new IllegalStateException("Cannot remove during OnDraw");drawListeners.remove(listener);}
 public void draw(){boolean accepted=true;for(OnPreDrawListener listener:new ArrayList<>(listeners))accepted&=listener.onPreDraw();if(!accepted){canceledDraws++;return;}acceptedDraws++;dispatchingDraw=true;try{for(OnDrawListener listener:new ArrayList<>(drawListeners))listener.onDraw();}finally{dispatchingDraw=false;}}
}
