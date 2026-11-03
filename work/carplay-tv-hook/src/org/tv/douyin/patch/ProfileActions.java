package org.tv.douyin.patch;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewParent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** The original logged-in My page, with labels adapted for TV. Never creates a profile page. */
public final class ProfileActions {
    public static final int PAGER_ID=0x7f0a0300, STRIP_ID=0x7f0a155c;
    private static final String MAIN="com.ss.android.ugc.aweme.carplay.main.CarPlayMainActivity";
    private static final String MENU="com.ss.android.ugc.aweme.carplay.main.CarplayMenuFragment";
    private static final String PROFILE="f.b.a.a.a.a.c.a.d", TEEN="f.b.a.a.a.a.c.a.k";
    private static final Map<Object,Boolean> defaultAttempted=new WeakHashMap<>();
    private ProfileActions(){}

    public static List<NativeActions.Tab> available(Activity activity){
        Object page=page(activity);View pager=pager(page);if(pager==null)return Collections.emptyList();
        try{
            Object raw=field(page,"m"),children=field(page,"n");
            if(!(raw instanceof List)||!(children instanceof List))return Collections.emptyList();
            List<?> types=(List<?>)raw;int current=((Number)call(pager,"getCurrentItem")).intValue();
            ArrayList<NativeActions.Tab> tabs=new ArrayList<>();
            // These are actual native type IDs, not pager indices. Type 0 is published works, not history.
            for(int type:new int[]{1,4}){
                int index=types.indexOf(Integer.valueOf(type));
                if(index<0||index>=((List<?>)children).size())continue;
                tabs.add(new NativeActions.Tab(type==1?"profile:like":"profile:favorite",type==1?"点赞":"收藏",index,current==index));
            }
            return Collections.unmodifiableList(tabs);
        }catch(ReflectiveOperationException|RuntimeException unavailable){return Collections.emptyList();}
    }
    public static boolean select(Activity activity,String key){
        if(Looper.myLooper()!=Looper.getMainLooper()||activity==null||activity.isFinishing())return false;
        NativeActions.Tab selected=null;for(NativeActions.Tab tab:available(activity))if(tab.key.equals(key)||tab.title.equals(key)){selected=tab;break;}
        if(selected==null)return false;
        Object page=page(activity);if(page==null)return false;
        try{
            // Original Vc(type) handles fragment flags, native TabLayout selection and its callbacks.
            // The original main-sidebar click remains responsible for opening/login-gating My.
            page.getClass().getMethod("Vc",int.class).invoke(page,"profile:like".equals(selected.key)?1:4);
            return true;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }
    /** Explicit main-thread entry observation, separate from read APIs. Replace native Works default once.
     * If the original controller refuses the request, do not retry continuously or invent selection. */
    public static boolean ensureDefault(Activity activity){
        if(!main())return false;Object page=page(activity);View pager=pager(page);if(pager==null||defaultAttempted.containsKey(page))return false;
        try{
            Object raw=field(page,"m");if(!(raw instanceof List))return false;List<?> types=(List<?>)raw;
            int index=((Number)call(pager,"getCurrentItem")).intValue();if(index<0||index>=types.size())return false;
            if(!Integer.valueOf(0).equals(types.get(index)))return false;
            boolean likeAvailable=false;for(NativeActions.Tab tab:available(activity))if("profile:like".equals(tab.key)){likeAvailable=true;break;}
            if(!likeAvailable)return false;defaultAttempted.put(page,Boolean.TRUE);return select(activity,"profile:like");
        }catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }
    public static View strip(Activity activity){Object page=page(activity);View root=view(page);return root==null?null:root.findViewById(STRIP_ID);}
    /** The verified current My fragment only; shared author-profile layouts must not be adapted. */
    static View currentPageRoot(Activity activity){return view(page(activity));}
    public static View currentContentRoot(Activity activity){
        Object page=page(activity);View pager=pager(page);if(pager==null)return null;
        try{
            Object children=field(page,"n");if(!(children instanceof List))return null;
            int position=((Number)call(pager,"getCurrentItem")).intValue();List<?> values=(List<?>)children;
            if(position<0||position>=values.size())return null;
            View root=view(values.get(position));
            return root!=null&&descendant(root,pager)&&current(root)?root:null;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static Object page(Activity activity){
        if(activity==null||activity.isFinishing()||!isClass(activity.getClass(),MAIN))return null;
        try{
            Object menu=field(activity,"j");if(menu==null||!isClass(menu.getClass(),MENU)||((Number)field(menu,"V")).intValue()!=0)return null;
            Object page=field(menu,"Q");
            if(page==null||(!isClass(page.getClass(),PROFILE)&&!isClass(page.getClass(),TEEN)))return null;
            return current(view(page))?page:null;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static View pager(Object page){View root=view(page);View pager=root==null?null:root.findViewById(PAGER_ID);return pager!=null&&isClass(pager.getClass(),"com.ss.android.ugc.aweme.views.RtlViewPager")?pager:null;}
    private static View view(Object value){try{Object root=call(value,"getView");return root instanceof View?(View)root:null;}catch(ReflectiveOperationException|RuntimeException ignored){return null;}}
    private static Object field(Object value,String name)throws ReflectiveOperationException{return value.getClass().getField(name).get(value);}
    private static Object call(Object value,String name)throws ReflectiveOperationException{return value.getClass().getMethod(name).invoke(value);}
    private static boolean isClass(Class<?> type,String name){for(;type!=null;type=type.getSuperclass())if(name.equals(type.getName()))return true;return false;}
    private static boolean descendant(View view,View parent){for(ViewParent p=view.getParent();p instanceof View;p=p.getParent())if(p==parent)return true;return false;}
    private static boolean current(View root){return root!=null&&root.isAttachedToWindow()&&root.isShown()&&root.getAlpha()>0&&root.getGlobalVisibleRect(new Rect());}
    private static boolean main(){return Looper.myLooper()==Looper.getMainLooper();}
}
