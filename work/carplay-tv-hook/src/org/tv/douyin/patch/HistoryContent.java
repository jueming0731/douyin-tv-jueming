package org.tv.douyin.patch;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import java.util.*;

/** Lightweight, recycled thumbnail rows for local history. Navigation selection and content focus are separate. */
public final class HistoryContent extends FrameLayout {
    public interface Actions {
        void onReturnToNavigation();
        void onMessage(String message);
        default void onPlaybackRequested(){}
    }
    private static final Map<Activity,WeakReference<HistoryContent>> instances=new WeakHashMap<>();
    private static final Map<Activity,Boolean> selection=new WeakHashMap<>();
    private final Activity activity;private final Actions actions;
    private final LinearLayout shell;private final TextView summary,empty;private final ListView list;private final Rows adapter;
    private final Map<Integer,Long> consumed=new HashMap<>();
    private List<WatchHistory.Entry> entries=Collections.emptyList();
    private long displayedVersion=-1;
    private int focusedIndex;private boolean remoteFocus,released;private long lastOpenAt=-2000;

    public HistoryContent(Activity activity,FrameLayout overlay,Actions actions){
        super(activity);this.activity=activity;this.actions=actions;
        setTag("tv-local-history");setBackgroundColor(TvTheme.BACKGROUND);setFocusable(true);setFocusableInTouchMode(true);
        shell=new LinearLayout(activity);shell.setOrientation(LinearLayout.VERTICAL);shell.setPadding(px(72),px(70),px(72),px(36));addView(shell,new LayoutParams(-1,-1));
        TextView heading=TvTheme.text(activity,"观看历史",38,TvTheme.TEXT);shell.addView(heading,new LinearLayout.LayoutParams(-1,px(56)));
        summary=TvTheme.text(activity,"仅保存在这台电视 · 从本版开始记录",22,TvTheme.MUTED);shell.addView(summary,new LinearLayout.LayoutParams(-1,px(48)));
        FrameLayout body=new FrameLayout(activity);shell.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        list=new ListView(activity);list.setDivider(new ColorDrawable(Color.TRANSPARENT));list.setDividerHeight(px(12));list.setSelector(new ColorDrawable(Color.TRANSPARENT));list.setCacheColorHint(Color.TRANSPARENT);list.setVerticalScrollBarEnabled(false);list.setFocusable(false);list.setItemsCanFocus(false);body.addView(list,new LayoutParams(-1,-1));
        empty=TvTheme.text(activity,"本机暂无观看记录，从本版开始记录",28,TvTheme.MUTED);empty.setGravity(Gravity.CENTER);body.addView(empty,new LayoutParams(-1,-1));
        TextView hint=TvTheme.text(activity,"上下选择  ·  确定播放  ·  返回左侧导航",21,TvTheme.MUTED);hint.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);shell.addView(hint,new LinearLayout.LayoutParams(-1,px(48)));
        adapter=new Rows();list.setAdapter(adapter);list.setOnItemClickListener((parent,view,index,id)->{focusedIndex=index;focus();openFocused();});
        overlay.addView(this,0,new LayoutParams(-1,-1));instances.put(activity,new WeakReference<>(this));setVisibility(GONE);
        if(isSelected(activity))show();
    }
    private int px(int value){return TvTheme.px(activity,value);}
    public static HistoryContent forActivity(Activity activity){WeakReference<HistoryContent> ref=instances.get(activity);HistoryContent value=ref==null?null:ref.get();return value!=null&&!value.released?value:null;}
    public static boolean isSelected(Activity activity){return Boolean.TRUE.equals(selection.get(activity))&&NativeActions.isSectionSelected(activity,"我的");}
    public static boolean isShowing(Activity activity){HistoryContent view=forActivity(activity);return view!=null&&view.getVisibility()==VISIBLE&&isSelected(activity);}
    public static boolean showFor(Activity activity){HistoryContent view=forActivity(activity);if(view==null||!NativeActions.isSectionSelected(activity,"我的"))return false;view.show();return true;}
    public static void hideFor(Activity activity){HistoryContent view=forActivity(activity);if(view!=null)view.hide();else selection.remove(activity);}
    public static View currentRoot(Activity activity){return isShowing(activity)?forActivity(activity):null;}
    /** Showing a secondary category does not take the remote away from the left navigation. */
    public void show(){if(released)return;selection.put(activity,true);remoteFocus=false;clearFocus();refresh();setVisibility(VISIBLE);}
    public void hide(){selection.remove(activity);remoteFocus=false;clearFocus();setVisibility(GONE);consumed.clear();}
    public boolean focus(){if(released||getVisibility()!=VISIBLE)return false;remoteFocus=true;requestFocus();adapter.notifyDataSetChanged();if(!entries.isEmpty())list.setSelection(focusedIndex);return true;}
    public void blur(){remoteFocus=false;clearFocus();adapter.notifyDataSetChanged();}
    public boolean hasRemoteFocus(){return remoteFocus&&getVisibility()==VISIBLE&&!released&&isSelected(activity);}
    /** The host supplies its actual left-navigation width; no per-frame scale/layout animation is used. */
    public void setNavigationInset(int pixels){int left=Math.max(px(72),pixels+px(36));if(shell.getPaddingLeft()!=left)shell.setPadding(left,px(70),px(72),px(36));}
    /** Existing host ticks/layout observations update a visible snapshot only after a real store change. */
    public boolean refreshIfChanged(){
        if(released||getVisibility()!=VISIBLE)return false;
        if(!isSelected(activity)){hide();return true;}
        if(displayedVersion==WatchHistory.version())return false;
        refresh();return true;
    }
    public void refresh(){
        String keep=focusedIndex>=0&&focusedIndex<entries.size()?entries.get(focusedIndex).aid:"";
        synchronized(WatchHistory.class){entries=WatchHistory.entries();displayedVersion=WatchHistory.version();}
        focusedIndex=0;
        for(int i=0;i<entries.size();i++)if(entries.get(i).aid.equals(keep)){focusedIndex=i;break;}
        summary.setText("仅保存在这台电视 · "+entries.size()+" 条记录 · 最多 "+WatchHistory.LIMIT+" 条");
        empty.setVisibility(entries.isEmpty()?VISIBLE:GONE);list.setVisibility(entries.isEmpty()?GONE:VISIBLE);adapter.notifyDataSetChanged();
        if(remoteFocus&&!entries.isEmpty())list.setSelection(focusedIndex);
    }
    public boolean key(KeyEvent event){
        int key=event.getKeyCode();Long downTime=consumed.get(key);
        if(event.getAction()==KeyEvent.ACTION_UP&&downTime!=null&&downTime.longValue()==event.getDownTime()){consumed.remove(key);return true;}
        if(event.getAction()==KeyEvent.ACTION_DOWN&&!hasRemoteFocus()&&downTime!=null){
            if(downTime.longValue()==event.getDownTime()||event.getRepeatCount()>0)return true;
            consumed.remove(key);
        }
        if(!hasRemoteFocus()||event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        boolean arrow=key>=KeyEvent.KEYCODE_DPAD_UP&&key<=KeyEvent.KEYCODE_DPAD_RIGHT,confirm=key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER;
        if(!arrow&&!confirm&&key!=KeyEvent.KEYCODE_BACK)return false;consumed.put(key,event.getDownTime());
        if(key==KeyEvent.KEYCODE_BACK){if(event.getRepeatCount()==0){blur();actions.onReturnToNavigation();}return true;}
        if(confirm){if(event.getRepeatCount()==0)openFocused();return true;}
        if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){int next=Math.max(0,Math.min(entries.size()-1,focusedIndex+(key==KeyEvent.KEYCODE_DPAD_UP?-1:1)));if(next!=focusedIndex){focusedIndex=next;adapter.notifyDataSetChanged();list.setSelection(focusedIndex);}}
        return true;
    }
    private void openFocused(){
        if(entries.isEmpty()||focusedIndex<0||focusedIndex>=entries.size()||activity.isFinishing())return;
        long now=SystemClock.uptimeMillis();if(now-lastOpenAt<800)return;lastOpenAt=now;
        WatchHistory.Entry entry=entries.get(focusedIndex);boolean wasFocused=hasRemoteFocus();
        actions.onPlaybackRequested();
        if(WatchHistory.replay(activity,entry))blur();else {
            if(wasFocused&&!released&&isSelected(activity))focus();
            actions.onMessage("暂时无法打开这条记录，请稍后再试");
        }
    }
    public void release(){if(released)return;released=true;remoteFocus=false;consumed.clear();instances.remove(activity);list.setAdapter(null);entries=Collections.emptyList();if(getParent() instanceof ViewGroup)((ViewGroup)getParent()).removeView(this);}
    private final class Rows extends BaseAdapter {
        @Override public int getCount(){return entries.size();}
        @Override public Object getItem(int position){return entries.get(position);}
        @Override public long getItemId(int position){return position;}
        @Override public View getView(int position,View reusable,ViewGroup parent){
            Row row=reusable instanceof Row?(Row)reusable:new Row();WatchHistory.Entry entry=entries.get(position);
            HistoryImages.bind(row.cover,entry.cover,px(176),px(100));
            row.number.setText(String.format(java.util.Locale.ROOT,"%02d",position+1));row.title.setText(entry.title.isEmpty()?"未命名视频":entry.title);
            row.author.setText(entry.author.isEmpty()?"已观看的视频":"@"+entry.author);row.time.setText(DateFormat.format("MM-dd HH:mm",entry.watchedAt));
            row.setContentDescription(row.title.getText()+"，"+row.author.getText()+"，"+row.time.getText());
            TvTheme.focus(row,remoteFocus&&focusedIndex==position,false);return row;
        }
    }
    private final class Row extends LinearLayout {
        final TextView number,title,author,time;final View cover;
        Row(){super(activity);setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);setPadding(px(24),px(12),px(24),px(12));setLayoutParams(new AbsListView.LayoutParams(-1,px(124)));setFocusable(false);
            number=TvTheme.text(activity,"",24,TvTheme.MUTED);number.setGravity(Gravity.CENTER);addView(number,new LinearLayout.LayoutParams(px(64),-1));
            cover=HistoryImages.create(activity);cover.setContentDescription("作品封面");addView(cover,new LinearLayout.LayoutParams(px(176),px(100)));
            LinearLayout copy=new LinearLayout(activity);copy.setOrientation(VERTICAL);copy.setGravity(Gravity.CENTER_VERTICAL);copy.setPadding(px(18),0,px(24),0);addView(copy,new LinearLayout.LayoutParams(0,-1,1));
            title=TvTheme.text(activity,"",29,TvTheme.TEXT);title.setMaxLines(1);title.setEllipsize(TextUtils.TruncateAt.END);copy.addView(title,new LinearLayout.LayoutParams(-1,px(42)));
            author=TvTheme.text(activity,"",22,TvTheme.MUTED);author.setMaxLines(1);author.setEllipsize(TextUtils.TruncateAt.END);copy.addView(author,new LinearLayout.LayoutParams(-1,px(32)));
            time=TvTheme.text(activity,"",22,TvTheme.MUTED);time.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);addView(time,new LinearLayout.LayoutParams(px(180),-1));
        }
    }
}
