package org.tv.douyin.patch;

import android.app.Activity;
import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.tv.douyin.harness.HarnessActivity;

/** Explicit local fixture for the original app's comment adapter, using a real Android Dialog/ListView. */
public final class CommentActions {
  public enum Result { DISPATCHED, UNAVAILABLE }
  public static final class State {
    public final boolean available=true,canOpen=true;
    public final String key;
    State(String key){this.key=key;}
  }
  public static final class Entry {
    public final String kind="fixture",id,parentId="";
    public final int index;
    Entry(int index){this.index=index;id="local-"+index;}
  }
  public static final class Session {
    public Dialog dialog;
    public View root;
    public Rows list;
    public String videoKey;
    public boolean loading,error,hasMore;
    public final List<Entry> entries=new ArrayList<>();
  }
  public static final class RowHolder { public View itemView;RowHolder(View view){itemView=view;} }
  public static final class Rows extends ListView {
    Rows(Activity activity){super(activity);setDividerHeight(TvTheme.px(activity,8));setSelector(android.R.color.transparent);}
    public void scrollToPosition(int index){setSelection(index);}
    public RowHolder findViewHolderForAdapterPosition(int index){View view=getChildAt(index-getFirstVisiblePosition());return view==null?null:new RowHolder(view);}
  }
  private static Session current;
  public static State read(View root){return new State(HarnessActivity.active==null?"":HarnessActivity.active.videoKey());}
  public static Session session(Activity activity){return current!=null&&current.dialog.isShowing()?current:null;}
  public static Result open(View root,State expected){
    HarnessActivity activity=HarnessActivity.active;
    if(activity==null||!expected.key.equals(activity.videoKey()))return Result.UNAVAILABLE;
    if(current!=null)close(current);
    Session session=new Session();session.videoKey=expected.key;
    session.dialog=new Dialog(activity);session.dialog.setTitle("本地评论测试数据");
    LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(22,20,22,20);panel.setBackgroundColor(0xf012161f);
    TextView header=TvTheme.text(activity,"评论 · 本地测试数据",28,TvTheme.TEXT);header.setId(0x7f0a1623);
    panel.addView(header,new LinearLayout.LayoutParams(-1,TvTheme.px(activity,64)));
    session.list=new Rows(activity);panel.addView(session.list,new LinearLayout.LayoutParams(-1,0,1));
    for(int i=0;i<24;i++)session.entries.add(new Entry(i));
    session.list.setAdapter(new BaseAdapter(){
      public int getCount(){return session.entries.size();}public Object getItem(int p){return session.entries.get(p);}public long getItemId(int p){return p;}
      public View getView(int position,View recycled,ViewGroup parent){
        LinearLayout row=new LinearLayout(activity);row.setOrientation(LinearLayout.VERTICAL);row.setPadding(18,20,18,20);
        TextView author=TvTheme.text(activity,"测试用户 "+(position+1),24,TvTheme.MUTED);author.setId(0x7f0a1623);row.addView(author);
        TextView text=TvTheme.text(activity,"这是第 "+(position+1)+" 条本地评论。\n用于验证遥控器焦点、滚动和返回恢复。",28,TvTheme.TEXT);text.setId(0x7f0a0428);text.setPadding(0,10,0,10);row.addView(text);
        TextView reply=TvTheme.text(activity,"确定：展开测试回复",24,TvTheme.MUTED);reply.setId(0x7f0a18db);row.addView(reply);
        row.setMinimumHeight(TvTheme.px(activity,180));return row;
      }
    });
    TextView footer=TvTheme.text(activity,"上下逐条  ·  左右翻页  ·  返回关闭",20,TvTheme.MUTED);footer.setGravity(Gravity.CENTER);panel.addView(footer,new LinearLayout.LayoutParams(-1,50));
    session.root=panel;session.dialog.setContentView(panel);current=session;session.dialog.show();
    HarnessActivity.trace("comment_fixture_open key="+session.videoKey);return Result.DISPATCHED;
  }
  public static void close(Session session){if(session!=null){session.dialog.dismiss();if(current==session)current=null;HarnessActivity.trace("comment_fixture_close");}}
  public static void retry(Session session){HarnessActivity.trace("comment_fixture_retry");}
  public static void requestMore(Session session){HarnessActivity.trace("comment_fixture_more");}
  public static void expandReplies(Session session,Entry entry){
    RowHolder holder=session.list.findViewHolderForAdapterPosition(entry.index);
    if(holder!=null){TextView reply=holder.itemView.findViewById(0x7f0a18db);if(reply!=null)reply.setText("测试回复已展开 · 不连接线上服务");}
    HarnessActivity.trace("comment_fixture_reply index="+entry.index);
  }
}
