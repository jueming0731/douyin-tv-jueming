package com.bytedance.dux.tabs;
import android.content.Context;import android.widget.LinearLayout;import android.widget.TextView;
import java.util.*;import f.b.a.a.a.w.d.u.b;import com.ss.android.ugc.aweme.views.RtlViewPager;
/** Separate Discover Dux class: i(index).g.performClick preserves native interceptor/listener chain. */
public final class DuxTabLayout extends LinearLayout {
 private final List<Tab> tabs=new ArrayList<>();private final RtlViewPager pager;
 public int nativeClicks,interceptorCalls,changeCallbacks,repeatRefreshes;public int interceptIndex=-1;
 public DuxTabLayout(Context c,RtlViewPager pager){super(c);this.pager=pager;setOrientation(HORIZONTAL);}
 public void bind(b adapter){tabs.clear();removeAllViews();for(int i=0;i<adapter.a.size();i++){Tab t=new Tab(i,adapter.getPageTitle(i));tabs.add(t);addView(t.g,new LinearLayout.LayoutParams(180,100));}}
 public Tab i(int index){return index<0||index>=tabs.size()?null:tabs.get(index);}
 public int getSelectedTabPosition(){return pager.current;}
 public final class Tab {public final int d;public final CharSequence b;public final NativeTabView g;Tab(int index,CharSequence text){d=index;b=text;g=new NativeTabView(getContext(),this);}}
 public final class NativeTabView extends LinearLayout {private final Tab tab;NativeTabView(Context c,Tab tab){super(c);this.tab=tab;setClickable(true);TextView label=new TextView(c);label.setText(tab.b);addView(label);}
 @Override public boolean performClick(){super.performClick();nativeClicks++;interceptorCalls++;if(tab.d==interceptIndex)return true;if(pager.current==tab.d)repeatRefreshes++;else changeCallbacks++;pager.current=tab.d;return true;}}
}
