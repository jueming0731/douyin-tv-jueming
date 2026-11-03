package org.tv.douyin.patch;
import android.view.View;import android.view.ViewGroup;import java.lang.reflect.*;import java.util.*;
/** More native cards per TV row; retains native adapter, ratio, paging and click listeners. */
public final class ProfileGridDensity {
 private static final int GRID_ID=0x7f0a0699,COLUMNS=6;
 private final Map<Object,Integer> original=new WeakHashMap<>();
 public void apply(View view){
  if(view==null)return;
  if(view.getId()==GRID_ID)try{Object manager=view.getClass().getMethod("getLayoutManager").invoke(view);if(manager!=null&&grid(manager.getClass())){int before=((Number)manager.getClass().getMethod("getSpanCount").invoke(manager)).intValue();if(before!=COLUMNS){original.put(manager,before);manager.getClass().getMethod("setSpanCount",int.class).invoke(manager,COLUMNS);}}}catch(ReflectiveOperationException|RuntimeException ignored){}
  if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)apply(group.getChildAt(i));}
 }
 public void release(){for(Map.Entry<Object,Integer> entry:new ArrayList<>(original.entrySet()))try{Object manager=entry.getKey();if(manager!=null&&((Number)manager.getClass().getMethod("getSpanCount").invoke(manager)).intValue()==COLUMNS)manager.getClass().getMethod("setSpanCount",int.class).invoke(manager,entry.getValue());}catch(ReflectiveOperationException|RuntimeException ignored){}original.clear();}
 private static boolean grid(Class<?> c){for(;c!=null;c=c.getSuperclass())if("androidx.recyclerview.widget.GridLayoutManager".equals(c.getName()))return true;return false;}
}
