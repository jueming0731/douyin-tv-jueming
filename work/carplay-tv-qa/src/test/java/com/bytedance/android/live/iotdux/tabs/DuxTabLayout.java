package com.bytedance.android.live.iotdux.tabs;
import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.*;
import f.a.a.a.f.f1.NativePager;
import f.a.a.a.f.j1;
/** Models shipped i(index).g and the TabView.performClick -> original i0/h1 callback. */
public final class DuxTabLayout extends LinearLayout {
 private final List<Tab> tabs=new ArrayList<>();private final NativePager pager;
 public int nativeClickCalls,originalInterceptorCalls,rawSelections,authRequests;public int interceptIndex=-1;
 public DuxTabLayout(Context c,NativePager pager){super(c);this.pager=pager;setOrientation(HORIZONTAL);}
 public void bind(j1 model){tabs.clear();removeAllViews();for(int i=0;i<model.a.size();i++){Tab tab=new Tab(i,model.getPageTitle(i));tabs.add(tab);addView(tab.g,new LinearLayout.LayoutParams(240,90));}}
 public Tab i(int index){return index<0||index>=tabs.size()?null:tabs.get(index);}
 public int getSelectedTabPosition(){return pager.current;}
 public final class Tab {public final int d;public final CharSequence b;public final NativeTabView g;Tab(int index,CharSequence title){d=index;b=title;g=new NativeTabView(getContext(),this);}public void a(){rawSelections++;pager.current=d;}}
 public final class NativeTabView extends LinearLayout {private final Tab tab;NativeTabView(Context c,Tab tab){super(c);this.tab=tab;setClickable(true);TextView label=new TextView(c);label.setText(tab.b);addView(label);}@Override public boolean performClick(){super.performClick();nativeClickCalls++;originalInterceptorCalls++;if(tab.d==interceptIndex){authRequests++;return true;}tab.a();return true;}}
}
