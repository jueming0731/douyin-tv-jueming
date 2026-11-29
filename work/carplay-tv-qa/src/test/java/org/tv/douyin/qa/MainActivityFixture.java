package org.tv.douyin.qa;

import android.content.Context;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.viewpager2.widget.ViewPager2;
import com.ss.android.ugc.aweme.common.widget.CarplayTabLayout;
import com.ss.android.ugc.aweme.discovery.dataclass.DiscoveryChannel;
import java.util.*;
import org.tv.douyin.patch.NativeActions;
import org.tv.douyin.patch.TvControls;

/**
 * CarPlayMainActivity-shaped fixture shared by the native-section, channel and v5 host tests.
 * It models only verified native protocols: {@code j.V/Q/R/S} on CarplayMenuFragment, the sidebar
 * buttons' original click listeners, the home change model {@code f.b.a.a.a.a.r.e} (J/w/p/t), the
 * home tab strip {@code CarplayTabLayout} (TABS_ID) and one short-video ViewPager2 bound to the
 * native feed adapter identity {@code f.b.a.a.a.d.g.n}. No network, no real fragments, no player.
 * dispatchKeyEvent goes through {@link TvControls#key} exactly like the smali hook.
 */
public class MainActivityFixture extends com.ss.android.ugc.aweme.carplay.main.CarPlayMainActivity {
 static final String[] SIDEBAR={"首页","直播","发现","搜索","我的"};
 static final int[] SIDE_IDS={0x7f0a1987,0x7f0a198b,0x7f0a1985,0x7f0a1990,0x7f0a198d};
 static final int[] SIDE_TYPES={1,8,7,5,0};
 public final Map<String,Integer> clicks=new LinkedHashMap<>();
 public FrameLayout scene,sidebar;public CarplayTabLayout tabBar;public ViewPager2 pager;public f.b.a.a.a.d.g.n feed;
 public f.b.a.a.a.a.r.w.b home;public f.b.a.a.a.a.r.e homeTabs;
 public int captionClicks,hiddenTabClicks;
 public boolean interceptMy;public int authRequests;
 public int count(String label){Integer n=clicks.get(label);return n==null?0:n;}
 public int totalClicks(){int total=0;for(int n:clicks.values())total+=n;return total;}
 public static CarplayTabLayout.TabInfo tab(String key,String title){return new CarplayTabLayout.TabInfo(key,title);}

 /** Native FlippableViewPager stand-in: its current item follows the original tab strip selection. */
 public static final class HomePager extends View {
  private final CarplayTabLayout tabs;
  HomePager(Context c,CarplayTabLayout tabs){super(c);this.tabs=tabs;}
  public int getCurrentItem(){return tabs.getSelectedTabPosition();}
 }

 @Override public void onCreate(Bundle state){
  super.onCreate(state);requestWindowFeature(Window.FEATURE_NO_TITLE);
  getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,WindowManager.LayoutParams.FLAG_FULLSCREEN);
  scene=new FrameLayout(this);setContentView(scene);
  // Recycled/hidden caption appears first in the tree; it must never be mistaken for the top tab.
  FrameLayout hidden=new FrameLayout(this);hidden.setVisibility(View.GONE);TextView duplicate=new TextView(this);duplicate.setText("推荐");duplicate.setClickable(true);duplicate.setOnClickListener(v->hiddenTabClicks++);hidden.addView(duplicate);scene.addView(hidden);
  pager=new ViewPager2(this);scene.addView(pager,new FrameLayout.LayoutParams(-1,-1));feed=f.b.a.a.a.d.g.n.bind(pager);
  TextView caption=new TextView(this);caption.setText("搜索");caption.setClickable(true);caption.setOnClickListener(v->captionClicks++);pager.addView(caption,new FrameLayout.LayoutParams(200,80,Gravity.CENTER));
  sidebar=new FrameLayout(this);sidebar.setId(0x7f0a0777);scene.addView(sidebar,new FrameLayout.LayoutParams(192,1080));
  LinearLayout sideList=new LinearLayout(this);sideList.setOrientation(LinearLayout.VERTICAL);sidebar.addView(sideList,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL));
  tabBar=new CarplayTabLayout(this);tabBar.setId(NativeActions.TABS_ID);
  home=new f.b.a.a.a.a.r.w.b();homeTabs=new f.b.a.a.a.a.r.e();home.m=homeTabs;homeTabs.t=tabBar;homeTabs.p=new HomePager(this,tabBar);
  setTabs(tab("recommend","推荐"),tab("follow","关注"),tab("nearby","同城"),tab("theater","放映厅"),tab("free","免费看剧"));
  scene.addView(tabBar,new FrameLayout.LayoutParams(1500,96,Gravity.TOP|Gravity.RIGHT));
  j.V=1;j.Q=home;j.R.put(1,home);
  for(int i=0;i<SIDEBAR.length;i++){
   final String label=SIDEBAR[i];final int type=SIDE_TYPES[i];
   TextView target=new TextView(this);target.setId(SIDE_IDS[i]);target.setText(label);target.setGravity(Gravity.CENTER);target.setClickable(true);j.S.put(type,target);target.setSelected(type==j.V);
   target.setOnClickListener(v->{clicks.put(label,count(label)+1);if(type==0&&interceptMy){authRequests++;return;}j.V=type;Object cached=j.R.get(type);j.Q=type==1?home:cached!=null?cached:new Object();for(int n=0;n<j.S.size();n++)j.S.valueAt(n).setSelected(j.S.keyAt(n)==j.V);});
   sideList.addView(target,new LinearLayout.LayoutParams(-1,100));
  }
 }

 /** Replaces the home tabs in both the original strip (u0) and the change model (J/w), same order. */
 public void setTabs(CarplayTabLayout.TabInfo... tabs){
  tabBar.setData(tabs);homeTabs.J.clear();homeTabs.w.clear();
  for(CarplayTabLayout.TabInfo t:tabs){homeTabs.J.add(t);homeTabs.w.add(new Object());}
 }

 /** Native live drawer f.a.a.a.s.f retained in R[8] with its LiveDrawerFeedPageFragment K. */
 public f.a.a.a.f.f1 installLive(f.a.a.a.f.z1.f... items){
  f.a.a.a.s.f drawer=new f.a.a.a.s.f();f.a.a.a.f.f1 page=new f.a.a.a.f.f1(this);page.bind(items);drawer.K=page;j.R.put(8,drawer);return page;
 }

 /** Native DiscoveryPagerFragment w.d.e retained in R[7]. */
 public f.b.a.a.a.w.d.e installDiscover(DiscoveryChannel... channels){
  f.b.a.a.a.w.d.e page=new f.b.a.a.a.w.d.e(this);page.bind(channels);j.R.put(7,page);return page;
 }

 /** Removes the original listener of one section button (the native app does this for gated sections). */
 public void disableSection(int type){View button=j.S.get(type);if(button!=null)button.setOnClickListener(null);}

 @Override public boolean dispatchKeyEvent(KeyEvent event){return TvControls.key(this,event)||super.dispatchKeyEvent(event);}
}
