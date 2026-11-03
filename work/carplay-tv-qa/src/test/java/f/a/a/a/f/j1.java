package f.a.a.a.f;
import java.util.*;
/** Native LiveDrawerPageAdapter a and getPageTitle protocol, including native display-name policy. */
public final class j1 {
 public final List<f.a.a.a.f.z1.f> a=new ArrayList<>();
 public final Map<Long,Object> b=new HashMap<>();
 public final Map<Long,String> displayNames=new HashMap<>();
 public CharSequence getPageTitle(int index){f.a.a.a.f.z1.f item=a.get(index);return displayNames.containsKey(item.a)?displayNames.get(item.a):item.b;}
}
