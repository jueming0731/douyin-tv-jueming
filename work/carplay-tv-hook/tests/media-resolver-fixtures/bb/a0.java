package bb;
import java.util.*;
public class a0 {
 public String url;public final Map<String,String> headers=new LinkedHashMap<>();
 public static class a {private final a0 request=new a0();public a d(String url){request.url=url;return this;}public a b(String name,String value){request.headers.put(name,value);return this;}public a0 a(){return request;}}
}
