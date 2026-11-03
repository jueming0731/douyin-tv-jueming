import org.tv.douyin.patch.FeedModes;
import com.ss.android.ugc.aweme.feed.api.FeedApi;
import com.ss.android.ugc.aweme.feed.api.FeedApi.*;
import java.lang.reflect.Field;
public class FeedModesTest {
 static void mode(int n)throws Exception{Field f=FeedModes.class.getDeclaredField("mode");f.setAccessible(true);f.setInt(null,n);f=FeedModes.class.getDeclaredField("loaded");f.setAccessible(true);f.setBoolean(null,true);FeedApi.reset();}
 static Page fetch(){return (Page)FeedModes.fetch(0,0,0,6,null,null,0);}
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  Item horizontal=new Item(1920,1080),vertical=new Item(1080,1920),square=new Item(1080,1080);
  mode(0);Page original=new Page(horizontal,vertical,square);FeedApi.responses.add(original);Page got=fetch();check(got==original&&got.n.size()==3,"Mixed must retain both orientations and original page");check(FeedApi.calls.get(0)[4]==0,"Mixed request must clear stale landscape flag");
  mode(1);FeedApi.responses.add(new Page(horizontal,vertical,square));got=fetch();check(got.n.size()==1&&got.n.get(0)==horizontal,"Landscape filter");check(FeedApi.calls.get(0)[4]==1,"Landscape server parameter");
  mode(2);FeedApi.responses.add(new Page(horizontal));FeedApi.responses.add(new Page(vertical));got=fetch();check(got.n.size()==1&&got.n.get(0)==vertical,"Portrait must continue bounded pagination if filtered first page empty");long[] more=FeedApi.calls.get(1);check(more[1]==7&&more[2]==-1&&more[3]==2,"Original load-more cursor/pull shape");check(more[4]==0,"Portrait must use original all feed");
  mode(2);for(int i=0;i<3;i++)FeedApi.responses.add(new Page(horizontal));got=fetch();check(got.n.isEmpty()&&FeedApi.calls.size()==3,"Empty filtered pages must stop after three requests");
  mode(2);Page terminal=new Page(horizontal);terminal.m=0;FeedApi.responses.add(terminal);got=fetch();check(got.n.isEmpty()&&FeedApi.calls.size()==1,"Terminal page must never request again");
  mode(2);original=new Page(horizontal);FeedApi.responses.add(original);got=(Page)FeedModes.fetch(2,3,4,6,null,null,2);check(got.n.size()==1,"Following feed must remain untouched");
  mode(0);RuntimeException failure=new IllegalStateException("original transport failure");FeedApi.failure=failure;try{fetch();throw new AssertionError("Failure was swallowed");}catch(RuntimeException actual){check(actual==failure,"Original transport exception identity should propagate");}check(FeedApi.calls.size()==1,"Transport failure must not retry");
  System.out.println("FeedModes: mixed preservation, real dimension filters, server parameter, bounded load-more, terminal page, other feeds and error propagation passed");
 }
}
