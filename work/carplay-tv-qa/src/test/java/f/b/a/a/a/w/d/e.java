package f.b.a.a.a.w.d;
import android.content.Context;import android.view.View;import android.widget.FrameLayout;
import com.bytedance.dux.tabs.DuxTabLayout;import com.ss.android.ugc.aweme.views.RtlViewPager;import com.ss.android.ugc.aweme.discovery.dataclass.DiscoveryChannel;
/** Exact DiscoveryPagerFragment identity and current original view/adapter fields. */
public final class e {
 public f.b.a.a.a.w.d.u.b n=new f.b.a.a.a.w.d.u.b();
 public final FrameLayout view;public final RtlViewPager pager;public final DuxTabLayout strip;
 public e(Context c){view=new FrameLayout(c);pager=new RtlViewPager(c);pager.setId(0x7f0a0522);strip=new DuxTabLayout(c,pager);strip.setId(0x7f0a0521);view.addView(strip,new FrameLayout.LayoutParams(1600,100));FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,900);lp.topMargin=120;view.addView(pager,lp);pager.setAdapter(n);}
 public void bind(DiscoveryChannel...channels){n.a.clear();for(DiscoveryChannel channel:channels)n.a.add(channel);strip.bind(n);}
 public View getView(){return view;}
}
