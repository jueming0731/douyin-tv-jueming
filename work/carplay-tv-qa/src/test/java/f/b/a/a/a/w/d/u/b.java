package f.b.a.a.a.w.d.u;
import java.util.*;
import com.ss.android.ugc.aweme.discovery.dataclass.DiscoveryChannel;
/** Shipped DiscoveryPagerAdapter exposes its bound a channel list and getPageTitle. */
public final class b {
 public List<DiscoveryChannel> a=new ArrayList<>();public final List<Object> b=new ArrayList<>();public final Map<String,String> displayNames=new HashMap<>();
 public CharSequence getPageTitle(int position){DiscoveryChannel c=a.get(position);return displayNames.containsKey(c.getChannelId())?displayNames.get(c.getChannelId()):c.getChannelName();}
}
