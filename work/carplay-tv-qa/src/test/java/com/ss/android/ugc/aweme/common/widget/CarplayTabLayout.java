package com.ss.android.ugc.aweme.common.widget;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.*;
/** Protocol fixture grounded in the shipped u0/getTabDef/z API and listenerless TabView override. */
public class CarplayTabLayout extends LinearLayout {
 public final ArrayList<TabInfo> u0=new ArrayList<>();
 public int nativeZCalls,authRequests;public boolean interceptFollow;private int selected;
 public CarplayTabLayout(Context c){super(c);setOrientation(HORIZONTAL);}
 public void setData(TabInfo... info){u0.clear();u0.addAll(Arrays.asList(info));removeAllViews();selected=0;for(int i=0;i<u0.size();i++){NativeTabView v=new NativeTabView(getContext(),i);if(!u0.get(i).getTabDef().equals("follow")){TextView text=new TextView(getContext());text.setText(u0.get(i).getTabTitle());v.addView(text);}else{v.addView(new View(getContext()),new LinearLayout.LayoutParams(80,60));}addView(v,new LinearLayout.LayoutParams(220,90));}}
 public int getSelectedTabPosition(){return selected;}
 public void z(String key){nativeZCalls++;for(int i=0;i<u0.size();i++)if(u0.get(i).getTabDef().equals(key))selectOriginal(i);}
 private void selectOriginal(int index){if(interceptFollow&&u0.get(index).getTabDef().equals("follow")){authRequests++;return;}selected=index;}
 public final class NativeTabView extends LinearLayout{private final int index;NativeTabView(Context c,int index){super(c);this.index=index;setClickable(true);}@Override public boolean performClick(){super.performClick();selectOriginal(index);return true;}}
 public static final class TabInfo {private final String key,title;public TabInfo(String key,String title){this.key=key;this.title=title;}public String getTabDef(){return key;}public String getTabTitle(){return title;}}
}
