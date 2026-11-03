package org.tv.douyin.patch;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

/** Expand the existing My video pager without replacing its pages, adapters, or listeners. */
public final class ProfileContentLayout {
    public static final int INFO_ID=0x7f0a133f, TABS_CONTAINER_ID=0x7f0a155d;
    private static final int[] CHROME={INFO_ID,TABS_CONTAINER_ID,0x7f0a0304,0x7f0a094a,0x7f0a15e0};
    private static final String CONSTRAINT="androidx.constraintlayout.widget.ConstraintLayout";
    private static final String PARAMS=CONSTRAINT+"$a";
    private final Activity activity;
    private Binding binding;
    private final ProfileGridDensity grids=new ProfileGridDensity();
    private boolean released;

    public ProfileContentLayout(Activity activity){this.activity=activity;}

    /** Called by the existing observer, not a new timer. Unchanged frames do not request layout. */
    public boolean refresh(){
        if(!main()||released)return false;
        View root=ProfileActions.currentPageRoot(activity);
        if(binding!=null&&(binding.root!=root||!binding.matches()))clear();
        if(root==null){clear();return false;}
        if(binding==null){binding=bind(root);if(binding==null)return false;}
        try{binding.apply();grids.apply(binding.pager);return true;}
        catch(ReflectiveOperationException|RuntimeException unsupported){clear();return false;}
    }

    /** Restore only properties still owned by this helper; never retain a destroyed page. */
    public void release(){if(!main())return;clear();released=true;}
    private void clear(){grids.release();if(binding!=null){binding.restore();binding=null;}}

    private static Binding bind(View root){
        if(!(root instanceof ViewGroup)||!isClass(root.getClass(),CONSTRAINT))return null;
        View pager=root.findViewById(ProfileActions.PAGER_ID),info=root.findViewById(INFO_ID),tabs=root.findViewById(TABS_CONTAINER_ID);
        if(pager==null||info==null||tabs==null||pager.getParent()!=root||info.getParent()!=root||tabs.getParent()!=root)return null;
        if(!isClass(pager.getClass(),"com.ss.android.ugc.aweme.views.RtlViewPager"))return null;
        View strip=tabs.findViewById(ProfileActions.STRIP_ID);
        if(strip==null||strip.getParent()!=tabs)return null;
        ViewGroup.LayoutParams params=pager.getLayoutParams();
        if(params==null||!PARAMS.equals(params.getClass().getName()))return null;
        ArrayList<Hidden> chrome=new ArrayList<>();
        for(int id:CHROME){View view=root.findViewById(id);if(view!=null){if(view.getParent()!=root)return null;chrome.add(new Hidden(view));}}
        try{return new Binding(root,pager,params,chrome);}
        catch(ReflectiveOperationException|RuntimeException unsupported){return null;}
    }

    private static final class Binding {
        final View root,pager;final List<Hidden> chrome;
        ViewGroup.LayoutParams original,expanded;
        Binding(View root,View pager,ViewGroup.LayoutParams params,List<Hidden> chrome)throws ReflectiveOperationException{
            this.root=root;this.pager=pager;this.chrome=chrome;prepare(params);
        }
        boolean matches(){
            if(pager.getParent()!=root||root.findViewById(ProfileActions.PAGER_ID)!=pager)return false;
            for(Hidden hidden:chrome)if(hidden.view.getParent()!=root||root.findViewById(hidden.view.getId())!=hidden.view)return false;
            return true;
        }
        void prepare(ViewGroup.LayoutParams params)throws ReflectiveOperationException{
            if(params==null||!PARAMS.equals(params.getClass().getName()))throw new IllegalArgumentException("profile layout changed");
            // The original native (int,int) constructor supplies a fresh solver object, no
            // half-width start-to-end/tab constraints, and zero margins. MATCH_PARENT is
            // handled by the original ConstraintLayout; no obfuscated field writes needed.
            ViewGroup.LayoutParams fresh=(ViewGroup.LayoutParams)params.getClass().getConstructor(int.class,int.class).newInstance(-1,-1);
            original=params;expanded=fresh;
        }
        void apply()throws ReflectiveOperationException{
            ViewGroup.LayoutParams now=pager.getLayoutParams();
            if(now!=expanded){if(now!=original)prepare(now);pager.setLayoutParams(expanded);}
            for(Hidden hidden:chrome)hidden.hide();
        }
        void restore(){
            if(pager.getLayoutParams()==expanded)pager.setLayoutParams(original);
            for(Hidden hidden:chrome)hidden.restore();
        }
    }
    private static final class Hidden {
        final View view;int visibility;boolean applied;
        Hidden(View view){this.view=view;visibility=view.getVisibility();}
        void hide(){int now=view.getVisibility();if(!applied||now!=View.GONE)visibility=now;applied=true;if(now!=View.GONE)view.setVisibility(View.GONE);}
        void restore(){if(applied&&view.getVisibility()==View.GONE)view.setVisibility(visibility);}
    }
    private static boolean main(){return Looper.myLooper()==Looper.getMainLooper();}
    private static boolean isClass(Class<?> type,String name){for(;type!=null;type=type.getSuperclass())if(name.equals(type.getName()))return true;return false;}
}
