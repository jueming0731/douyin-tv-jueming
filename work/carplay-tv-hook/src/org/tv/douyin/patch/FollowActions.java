package org.tv.douyin.patch;

import android.app.Activity;
import android.view.View;
import android.view.ViewParent;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** TV entry points for the original Follow skylight's already-loaded live rooms. */
public final class FollowActions {
    private static final String CHANGE="f.b.a.a.a.a.r.e", FOLLOW="f.b.a.a.a.d.q.m";
    private static final String COMPONENT="f.b.a.a.a.d.i.f", HOLDER="f.b.a.a.a.d.p.d.b";
    private static final int NAME_ID=0x7f0a0d12;
    private FollowActions(){}

    public static final class Item {
        public final String key,title;
        public final int index;
        final long roomId;
        /** The native Room (cover, title, viewers) of this followed live; read-only. */
        public final Object room;
        private Item(String key,String title,int index,long roomId,Object room){this.key=key;this.title=title;this.index=index;this.roomId=roomId;this.room=room;}
    }
    static final class State {
        final Object component,list;
        final View root,recycler;
        final List<?> rooms;
        State(Object component,Object list,View root,View recycler,List<?> rooms){this.component=component;this.list=list;this.root=root;this.recycler=recycler;this.rooms=rooms;}
    }

    /** No fetch and no room launch. Titles use exactly the native holder's owner nickname. */
    public static List<Item> items(Activity activity){
        State state=current(activity);if(state==null)return Collections.emptyList();
        try{
            ArrayList<Item> result=new ArrayList<>();HashSet<Long> seen=new HashSet<>();
            for(int index=0;index<state.rooms.size();index++){
                Object room=roomAt(state,index);long id=roomId(room);if(id<=0||!seen.add(id))continue;
                String title=boundTitle(state,index,id);
                if(title.isEmpty()){
                    Object owner=room.getClass().getMethod("getOwner").invoke(room);
                    Object nickname=owner==null?null:owner.getClass().getMethod("getNickName").invoke(owner);
                    title=nickname instanceof CharSequence?nickname.toString().trim():"";
                }
                if(title.isEmpty())title="关注的直播";
                result.add(new Item(key(state,id),title,index,id,room));
            }
            return Collections.unmodifiableList(result);
        }catch(ReflectiveOperationException|RuntimeException unavailable){return Collections.emptyList();}
    }
    public static boolean canBrowse(Activity activity){return !items(activity).isEmpty();}

    /**
     * Only an explicit remote selection enters here. Offscreen items are bound by the original
     * RecyclerView before their original listener is invoked. A changed page/root/room cancels it.
     * True means accepted (including up to two layout frames), not a successful network/live entry.
     */
    public static boolean click(final Activity activity,final String selectedKey){
        final State state=current(activity);if(state==null||selectedKey==null)return false;
        final long id=idForKey(state,selectedKey);if(id<=0)return false;
        int index=indexOf(state,id);if(index<0)return false;
        View target=target(state,index,id);if(target!=null)return target.performClick();
        try{
            state.recycler.getClass().getMethod("scrollToPosition",int.class).invoke(state.recycler,index);
            state.recycler.postOnAnimation(new Runnable(){
                int remaining=2;
                @Override public void run(){
                    State now=current(activity);
                    if(now==null||now.component!=state.component||now.root!=state.root||now.recycler!=state.recycler)return;
                    int at=indexOf(now,id);if(at<0)return;
                    View bound=target(now,at,id);
                    if(bound!=null){bound.performClick();return;}
                    if(--remaining>0)now.recycler.postOnAnimation(this);
                }
            });
            return true;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }

    static State current(Activity activity){
        if(activity==null||activity.isFinishing()||!NativeActions.isHomeForeground(activity))return null;
        try{
            Object menu=field(activity,"j"),placeholder=field(menu,"Q"),change=field(placeholder,"m");
            if(!isClass(change,CHANGE))return null;
            Object pager=field(change,"p"),pages=field(change,"w");if(pager==null||!(pages instanceof List))return null;
            int index=((Number)pager.getClass().getMethod("getCurrentItem").invoke(pager)).intValue();
            List<?> fragments=(List<?>)pages;if(index<0||index>=fragments.size())return null;
            Object fragment=fragments.get(index);if(!isClass(fragment,FOLLOW))return null;
            Object root=fragment.getClass().getMethod("getView").invoke(fragment);
            if(!(root instanceof View)||!((View)root).isAttachedToWindow())return null;
            Object panel=field(fragment,"w"),manager=field(panel,"m0"),components=field(manager,"g");
            if(!(components instanceof List))return null;
            for(Object component:(List<?>)components){
                if(!isClass(component,COMPONENT)||field(component,"g")!=root)continue;
                Object list=field(component,"j"),recycler=field(list,"O"),rooms=field(list,"Q");
                if(!(recycler instanceof View)||!(rooms instanceof List))return null;
                View rail=(View)recycler;if(!rail.isAttachedToWindow()||!descendant(rail,(View)root))return null;
                return new State(component,list,(View)root,rail,(List<?>)rooms);
            }
        }catch(ReflectiveOperationException|RuntimeException unavailable){}
        return null;
    }
    private static String boundTitle(State state,int index,long id){
        View target=target(state,index,id);if(target==null)return "";
        View text=target.findViewById(NAME_ID);
        return text instanceof TextView&&((TextView)text).getText()!=null?((TextView)text).getText().toString().trim():"";
    }
    static View target(State state,int index,long id){
        try{
            Object holder=state.recycler.getClass().getMethod("findViewHolderForAdapterPosition",int.class).invoke(state.recycler,index);
            if(!isClass(holder,HOLDER)||roomId(field(holder,"d"))!=id)return null;
            Object raw=field(holder,"a");if(!(raw instanceof View))return null;
            View target=(View)raw;
            // The rail ancestor is deliberately INVISIBLE, but the bound item must remain attached.
            return target.isAttachedToWindow()&&target.isEnabled()&&target.getVisibility()==View.VISIBLE
                    &&target.hasOnClickListeners()&&descendant(target,state.recycler)?target:null;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static Object roomAt(State state,int index)throws ReflectiveOperationException{return field(state.rooms.get(index),"c");}
    private static long roomId(Object room)throws ReflectiveOperationException{
        if(room==null)return -1;Object value=room.getClass().getMethod("getRoomId").invoke(room);
        return value instanceof Number?((Number)value).longValue():-1;
    }
    private static int indexOf(State state,long id){
        try{for(int i=0;i<state.rooms.size();i++)if(roomId(roomAt(state,i))==id)return i;}
        catch(ReflectiveOperationException|RuntimeException unavailable){}return -1;
    }
    private static long idForKey(State state,String key){
        try{for(int i=0;i<state.rooms.size();i++){long id=roomId(roomAt(state,i));if(id>0&&key(state,id).equals(key))return id;}}
        catch(ReflectiveOperationException|RuntimeException unavailable){}return -1;
    }
    private static String key(State state,long id){return "follow-live:"+Integer.toHexString(System.identityHashCode(state.root))+":"+id;}
    private static Object field(Object object,String name)throws ReflectiveOperationException{return object==null?null:object.getClass().getField(name).get(object);}
    private static boolean isClass(Object object,String name){
        if(object==null)return false;for(Class<?> type=object.getClass();type!=null;type=type.getSuperclass())if(name.equals(type.getName()))return true;return false;
    }
    private static boolean descendant(View view,View root){for(ViewParent parent=view.getParent();parent instanceof View;parent=parent.getParent())if(parent==root)return true;return false;}
}
