package bb;
import java.net.Proxy;import java.util.*;import java.util.concurrent.TimeUnit;
public class x {
 public static volatile java.util.function.Function<a0,String> responder;
 public static volatile java.util.function.Function<a0,e0> mediaResponder;
 public static final List<a0> probes=Collections.synchronizedList(new ArrayList<>());public static volatile b readinessSettings;
 public static final List<a0> requests=Collections.synchronizedList(new ArrayList<>());public static volatile b settings;
 public final Object w;public final List<Object> n,p;
 public x(b builder){if(builder.x==600)readinessSettings=builder;else settings=builder;w=builder.i;n=builder.e;p=builder.f;}
 public z a(a0 request){return new z(request);}
 public static class b {
  public Object i=new Object(),j=new Object(),k=new Object();public Proxy b;public final List<Object> e=new ArrayList<>(),f=new ArrayList<>();
  public boolean u=true,v=true,w=true;public int x,y,z;
  public b b(long value,TimeUnit unit){x=(int)unit.toMillis(value);return this;}public b d(long value,TimeUnit unit){y=(int)unit.toMillis(value);return this;}public b f(long value,TimeUnit unit){z=(int)unit.toMillis(value);return this;}
 }
}
