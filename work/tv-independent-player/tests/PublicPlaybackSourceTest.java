package org.tv.douyin.playerlab;
import org.tv.douyin.patch.PublicPlaybackSource;
import java.util.*;
public final class PublicPlaybackSourceTest {
 static int checks;
 static void check(boolean ok){checks++;if(!ok)throw new AssertionError("check "+checks);}
 static PublicPlaybackSource source(List<String> urls,long expires){return new PublicPlaybackSource("123",urls,expires,"video/avc",1080,1920,30);}
 static void rejects(List<String> urls,long expires){try{source(urls,expires);throw new AssertionError("accepted invalid source");}catch(IllegalArgumentException expected){checks++;}}
 public static void main(String[] args){
  String exact="https://cdn.example/video.mp4?signature=a%2Bb&x=1&x=2";ArrayList<String> mutable=new ArrayList<>(Arrays.asList(exact,exact));
  PublicPlaybackSource s=source(mutable,100);mutable.clear();check(s.urls.equals(Collections.singletonList(exact)));check(!s.expired(99));check(s.expired(100));check(s.expired(101));check(s.knownAvc());
  try{s.urls.add(exact);throw new AssertionError();}catch(UnsupportedOperationException expected){checks++;}
  rejects(Collections.singletonList(exact),0);rejects(Collections.emptyList(),100);rejects(Arrays.asList(exact,exact,exact),100);
  for(String u:Arrays.asList("http://cdn.example/a","file:///tmp/a","https://user:pass@cdn.example/a","https://cdn.example/a#fragment","https://www.douyin.com/aweme/v1/play/?id=1","https://www.douyin.com/aweme%2fv2%2fplay%2f?id=1"))rejects(Collections.singletonList(u),100);
  check(!new PublicPlaybackSource("123",Collections.singletonList(exact),100,"video/hevc",1080,1920,30).knownAvc());
  check(!new PublicPlaybackSource("123",Collections.singletonList(exact),100,"video/avc",1080,1920,0).knownAvc());
  System.out.println("PublicPlaybackSource: "+checks+" checks passed (no network)");
 }
}
