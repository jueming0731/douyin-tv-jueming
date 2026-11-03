package com.ss.android.ugc.aweme.feed.api;
import org.tv.douyin.patch.FeedModes;
import java.util.*;
public final class FeedApi {
 public static final List<Page> responses=new ArrayList<>();
 public static final List<long[]> calls=new ArrayList<>();
 public static RuntimeException failure;
 public static Object tvOriginalC(int type,long max,long min,int count,Integer style,String id,int pull){
  calls.add(new long[]{type,max,min,pull,FeedModes.requestLandscape()});
  if(failure!=null)throw failure;
  if(responses.isEmpty())throw new AssertionError("Unexpected extra request");
  return responses.remove(0);
 }
 public static void reset(){responses.clear();calls.clear();failure=null;}
 public static final class Page {public List<Object> n=new ArrayList<>();public int m=1;public long j=7,g=0;public Page(Object...items){n.addAll(Arrays.asList(items));}}
 public static final class Item {private final Video video;public Item(int w,int h){video=new Video(w,h);}public Video getVideo(){return video;}}
 public static final class Video {private final int w,h;Video(int x,int y){w=x;h=y;}public int getWidth(){return w;}public int getHeight(){return h;}}
}
