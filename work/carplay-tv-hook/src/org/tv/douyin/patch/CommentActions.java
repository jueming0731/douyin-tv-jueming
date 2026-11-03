package org.tv.douyin.patch;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Read-only comment browsing through the original current-item listener and original dialog adapter.
 * No direct HTTP, comment posting, comment likes, account changes or access-check overrides. */
public final class CommentActions {
    public static final int COMMENT_CONTAINER=0x7f0a03f6;
    private static final String PAGER="androidx.viewpager2.widget.ViewPager2";
    private static final String FRAGMENT="f.b.a.a.a.a.k.c", ADAPTER="f.b.a.a.a.a.k.e.a";
    private static final String COMMENT="f.b.a.a.a.r.e.a", REPLY_BUTTON="f.b.a.a.a.r.e.c", REPLY_HOLDER="f.b.a.a.a.r.a.f";
    private CommentActions(){}
    public enum Result { DISPATCHED, NO_CURRENT_ITEM, UNAVAILABLE, ITEM_CHANGED, WRONG_THREAD, ERROR }
    public static final class State {
        public final boolean available,canOpen;public final String key;public final long count;
        private final Object item;
        private State(Target target){item=target==null?null:target.item;available=item!=null;key=itemKey(item);count=commentCount(item);canOpen=target!=null&&actionable(target.view.findViewById(COMMENT_CONTAINER));}
    }
    public static State read(View root){return new State(current(root));}
    public static Result open(View root,State expected){
        if(!main())return Result.WRONG_THREAD;
        Target now=current(root);if(now==null)return Result.NO_CURRENT_ITEM;
        if(expected!=null&&(!expected.available||!(expected.key.isEmpty()?expected.item==now.item:expected.key.equals(itemKey(now.item)))))return Result.ITEM_CHANGED;
        View control=now.view.findViewById(COMMENT_CONTAINER);if(!actionable(control))return Result.UNAVAILABLE;
        try{return control.performClick()?Result.DISPATCHED:Result.UNAVAILABLE;}catch(RuntimeException failure){return Result.ERROR;}
    }
    public static Result open(View root){return open(root,null);}

    /** Immutable view of currently loaded native rows. kind=11 is its original expand/collapse row. */
    public static final class Entry {
        public final String id,author,text,parentId;public final long likes,replies;public final int index,kind,replyState;
        private final Object nativeEntry;private final int innerIndex;
        private Entry(Object entry,int innerIndex,int headerCount)throws ReflectiveOperationException{
            nativeEntry=entry;this.innerIndex=innerIndex;this.index=innerIndex+headerCount;id=string(field(entry,"a"));kind=number(field(entry,"v"),0).intValue();
            Object user=field(entry,"g");author=user==null?"":string(call(user,"getNickname"));text=string(field(entry,"b"));
            likes=number(field(entry,"e"),0).longValue();replies=number(field(entry,"o"),0).longValue();
            parentId=string(field(entry,kind==11?"y":"h"));replyState=kind==11?number(field(entry,"z"),4).intValue():-1;
        }
        public boolean isReplyControl(){return kind==11;}
        public boolean canExpand(){return kind==11?replyState!=3&&replyState!=4:replies>0;}
    }
    public static final class Session {
        public final Dialog dialog;public final View root,list;public final String videoKey;public final List<Entry> entries;
        public final boolean loading,hasMore,error;public final String title;public final int headerCount;
        private final Activity activity;private final Object fragment,adapter;
        private Session(Activity activity,Object fragment,Dialog dialog,View root,View list,Object adapter,List<Entry> rows,boolean loading,boolean hasMore,boolean error,String title,int headerCount)throws ReflectiveOperationException{
            this.activity=activity;this.fragment=fragment;this.dialog=dialog;this.root=root;this.list=list;this.adapter=adapter;entries=Collections.unmodifiableList(rows);
            this.loading=loading;this.hasMore=hasMore;this.error=error;this.title=title;this.headerCount=headerCount;videoKey=string(call(fragment,"Ac"));
        }
    }
    /** Call on UI thread; returns null until the original permission-gated dialog is actually shown. */
    public static Session session(Activity activity){
        if(!main()||activity==null||activity.isFinishing())return null;
        try{
            Object fragment=fragment(activity);if(fragment==null)return null;
            Object rawDialog=field(fragment,"K");if(!(rawDialog instanceof Dialog)||!((Dialog)rawDialog).isShowing())return null;
            Object rawRoot=call(fragment,"getView"),rawList=field(fragment,"S"),adapter=field(fragment,"b0");
            if(!(rawRoot instanceof View)||!(rawList instanceof View)||!isClass(adapter,ADAPTER))return null;
            Object mounted=call(rawList,"getAdapter");int headerCount=0;
            if(mounted!=adapter){
                // Shipped CommentListFragment attaches c0 HeaderAndFooterWrapper around b0.
                if(!isClass(mounted,"f.b.a.a.a.f.d.a")||field(fragment,"c0")!=mounted||field(mounted,"h")!=adapter)return null;
                headerCount=number(call(mounted,"l"),0).intValue();if(headerCount<0)return null;
            }
            ArrayList<Entry> rows=new ArrayList<>();Object items=field(adapter,"L");
            if(items instanceof List){List<?> values=(List<?>)items;for(int i=0;i<values.size();i++)if(isClass(values.get(i),COMMENT))rows.add(new Entry(values.get(i),i,headerCount));}
            Object loadingLayout=field(fragment,"R");int state=loadingLayout==null?-1:number(field(loadingLayout,"p"),-1).intValue();
            Object titleView=field(fragment,"Q");String title=titleView instanceof android.widget.TextView?((android.widget.TextView)titleView).getText().toString():"评论";
            return new Session(activity,fragment,(Dialog)rawDialog,(View)rawRoot,(View)rawList,adapter,rows,
                    Boolean.TRUE.equals(field(fragment,"a0"))||state==1,Boolean.TRUE.equals(field(fragment,"h0")),state==2,title,headerCount);
        }catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    public static Result requestMore(Session expected){
        if(!main())return Result.WRONG_THREAD;Session now=valid(expected);if(now==null)return Result.ITEM_CHANGED;
        if(now.loading||!now.hasMore)return Result.UNAVAILABLE;
        try{call(now.fragment,"Ic");return Result.DISPATCHED;}catch(ReflectiveOperationException|RuntimeException failure){return Result.ERROR;}
    }
    /** Explicit retry only; Dc retains original query context and loading/network/error policy. */
    public static Result retry(Session expected){
        if(!main())return Result.WRONG_THREAD;Session now=valid(expected);if(now==null)return Result.ITEM_CHANGED;
        if(now.loading||!now.error)return Result.UNAVAILABLE;
        try{call(now.fragment,"Dc");return Result.DISPATCHED;}catch(ReflectiveOperationException|RuntimeException failure){return Result.ERROR;}
    }
    public static Result expandReplies(Session expected,Entry selected){
        if(!main())return Result.WRONG_THREAD;Session now=valid(expected);if(now==null)return Result.ITEM_CHANGED;
        if(selected==null)return Result.UNAVAILABLE;
        boolean present=false;for(Entry row:now.entries)if(row.nativeEntry==selected.nativeEntry){present=true;break;}
        if(!present)return Result.ITEM_CHANGED;
        Entry control=null;
        for(Entry row:now.entries)if(row.kind==11&&(row.nativeEntry==selected.nativeEntry||(!selected.id.isEmpty()&&selected.kind!=11&&selected.id.equals(row.parentId)))){control=row;break;}
        if(control==null||!control.canExpand())return Result.UNAVAILABLE;
        try{
            Object holder=now.list.getClass().getMethod("findViewHolderForAdapterPosition",int.class).invoke(now.list,control.index);
            if(!isClass(holder,REPLY_HOLDER)||field(holder,"t")!=control.nativeEntry){
                // The reading overlay may put the original recycler offscreen. Bind the same native
                // reply-only holder; its original click preserves cursor, author, source and account context.
                if(!(now.list instanceof ViewGroup))return Result.UNAVAILABLE;
                holder=now.adapter.getClass().getMethod("onCreateBasicViewHolder",ViewGroup.class,int.class).invoke(now.adapter,now.list,11);
                if(!isClass(holder,REPLY_HOLDER))return Result.UNAVAILABLE;
                Method binder=null;for(Method method:now.adapter.getClass().getMethods())if(method.getName().equals("onBindBasicViewHolder")&&method.getParameterTypes().length==2&&method.getParameterTypes()[0].isInstance(holder)&&method.getParameterTypes()[1]==int.class){binder=method;break;}
                if(binder==null)return Result.UNAVAILABLE;binder.invoke(now.adapter,holder,control.innerIndex);
            }
            if(field(holder,"t")!=control.nativeEntry)return Result.ITEM_CHANGED;
            Object raw=field(holder,"itemView");if(!(raw instanceof View)||!actionable((View)raw))return Result.UNAVAILABLE;
            return ((View)raw).performClick()?Result.DISPATCHED:Result.UNAVAILABLE;
        }catch(ReflectiveOperationException|RuntimeException failure){return Result.ERROR;}
    }
    public static Result close(Session expected){
        if(!main())return Result.WRONG_THREAD;Session now=valid(expected);if(now==null)return Result.ITEM_CHANGED;
        // hide also clears the native autoplay comment bit and sends the original visibility event.
        try{call(now.fragment,"hide");return Result.DISPATCHED;}catch(ReflectiveOperationException|RuntimeException failure){return Result.ERROR;}
    }
    private static Session valid(Session before){if(before==null)return null;Session now=session(before.activity);return now!=null&&now.fragment==before.fragment&&now.dialog==before.dialog&&now.adapter==before.adapter&&now.videoKey.equals(before.videoKey)?now:null;}
    private static Object fragment(Activity activity)throws ReflectiveOperationException{Object manager=call(activity,"getSupportFragmentManager");Object fragment=manager.getClass().getMethod("K",String.class).invoke(manager,"comment_fragment_tag");return isClass(fragment,FRAGMENT)?fragment:null;}
    private static boolean main(){return Looper.myLooper()==Looper.getMainLooper();}
    private static Object field(Object value,String name)throws ReflectiveOperationException{return value.getClass().getField(name).get(value);}
    private static Object call(Object value,String name)throws ReflectiveOperationException{return value.getClass().getMethod(name).invoke(value);}
    private static String string(Object value){return value instanceof CharSequence?value.toString():"";}
    private static Number number(Object value,int fallback){return value instanceof Number?(Number)value:Integer.valueOf(fallback);}
    private static boolean isClass(Object value,String name){if(value==null)return false;for(Class<?> type=value.getClass();type!=null;type=type.getSuperclass())if(name.equals(type.getName()))return true;return false;}
    private static String itemKey(Object item){try{return string(call(item,"getAid"));}catch(ReflectiveOperationException|RuntimeException ignored){return "";}}
    private static long commentCount(Object item){try{return number(call(call(item,"getStatistics"),"getComemntCount"),-1).longValue();}catch(ReflectiveOperationException|RuntimeException ignored){return -1;}}
    private static boolean actionable(View control){return control!=null&&control.getVisibility()==View.VISIBLE&&control.isEnabled()&&control.hasOnClickListeners();}
    private static final class Target {final Object item;final View view;Target(Object item,View view){this.item=item;this.view=view;}}
    private static Target current(View root){
        View[] best={null};long[] area={0};findPager(root,best,area);if(!(best[0] instanceof ViewGroup))return null;
        try{
            View pager=best[0];if(number(call(pager,"getScrollState"),-1).intValue()!=0)return null;
            int index=number(call(pager,"getCurrentItem"),-1).intValue();View recycler=((ViewGroup)pager).getChildAt(0);if(recycler==null)return null;
            Object holder=recycler.getClass().getMethod("findViewHolderForAdapterPosition",int.class).invoke(recycler,index);if(holder==null)return null;
            Object item=call(holder,"v"),view=field(holder,"itemView");
            return item!=null&&view instanceof View&&descendant((View)view,recycler)?new Target(item,(View)view):null;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static boolean descendant(View view,View root){for(ViewParent p=view.getParent();p instanceof View;p=p.getParent())if(p==root)return true;return false;}
    private static void findPager(View view,View[] best,long[] area){
        if(view==null||view.getVisibility()!=View.VISIBLE||view.getAlpha()==0||"carplay-tv-overlay".equals(view.getTag()))return;
        if(PAGER.equals(view.getClass().getName())){Rect visible=new Rect();if(view.getGlobalVisibleRect(visible)){long size=(long)visible.width()*visible.height();if(size>area[0]){area[0]=size;best[0]=view;}}return;}
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)findPager(group.getChildAt(i),best,area);}
    }
}
