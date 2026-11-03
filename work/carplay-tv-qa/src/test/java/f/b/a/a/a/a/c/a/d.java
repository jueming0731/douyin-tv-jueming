package f.b.a.a.a.a.c.a;
import android.content.Context;import android.view.View;import android.widget.FrameLayout;import com.ss.android.ugc.aweme.views.RtlViewPager;import java.util.*;
/** Exact original MyProfile fragment's public native type/child/pager protocol. */
public class d {
 public final ArrayList<Integer> m=new ArrayList<>(Arrays.asList(0,1,4));
 public final ArrayList<Page> n=new ArrayList<>();public int t,selectCalls,lastType=-1;public boolean refuse;
 public final FrameLayout view,strip;public final RtlViewPager pager;
 public d(Context c){view=new FrameLayout(c);strip=new FrameLayout(c);strip.setId(0x7f0a155c);view.addView(strip,new FrameLayout.LayoutParams(-1,70));pager=new RtlViewPager(c);pager.setId(0x7f0a0300);view.addView(pager,new FrameLayout.LayoutParams(-1,-1));for(int type:m){Page page=new Page(c);n.add(page);pager.addView(page.view,new FrameLayout.LayoutParams(-1,-1));}update();}
 public View getView(){return view;}
 public void Vc(int type){selectCalls++;lastType=type;if(!refuse&&m.contains(type)){pager.current=m.indexOf(type);t=pager.current;update();}}
 public void update(){for(int i=0;i<n.size();i++)n.get(i).view.setVisibility(i==pager.current?View.VISIBLE:View.GONE);}
 public static class Page {public final FrameLayout view;public Page(Context c){view=new FrameLayout(c);}public View getView(){return view;}}
}
