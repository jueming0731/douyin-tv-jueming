package org.tv.douyin.patch;

import android.app.Activity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewParent;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/** Scoped remote grid navigation for the original author Activity; no account or feed requests. */
public final class AuthorContent {
    private static final String HOST="com.ss.android.ugc.aweme.carplay.profile.CarPlayUserProfileActivity";
    private static final Map<Activity,WeakReference<View>> remembered=new WeakHashMap<>();
    private final Activity activity;
    private View content;
    private final ProfileGridDensity grids=new ProfileGridDensity();
    public AuthorContent(Activity activity){this.activity=activity;}
    private boolean authorHost(){for(Class<?> c=activity.getClass();c!=null;c=c.getSuperclass())if(HOST.equals(c.getName()))return true;return false;}
    public void refresh(){
        if(!authorHost()||activity.isFinishing()||!activity.getWindow().getDecorView().hasWindowFocus()||ModalNavigation.hasBlockingWindow(activity))return;
        View pager=activity.findViewById(ProfileActions.PAGER_ID);
        if(pager==null||!pager.isShown()||!pager.isAttachedToWindow())return;
        grids.apply(pager);
        if(pager==content&&ModalNavigation.hasContent(activity))return;
        if(ModalNavigation.enterContent(activity,pager)){
            content=pager;WeakReference<View> previous=remembered.remove(activity);View focus=previous==null?null:previous.get();
            if(focus!=null&&focus.isShown()&&focus.isAttachedToWindow()&&within(focus,pager))focus.requestFocus();
        }
    }
    public boolean key(KeyEvent event){
        if(!authorHost())return false;
        // Return stays with the native Activity stack: detail -> author list -> original feed.
        if(event.getKeyCode()==KeyEvent.KEYCODE_BACK)return false;
        refresh();return content!=null&&ModalNavigation.contentKey(activity,event);
    }
    public void release(){grids.release();pause();}
    public void pause(){
        if(content==null)return;View focus=content.findFocus();
        if(!activity.isFinishing()&&focus!=null)remembered.put(activity,new WeakReference<>(focus));
        else remembered.remove(activity);
        ModalNavigation.leaveContent(activity);content=null;
    }
    private static boolean within(View view,View root){for(ViewParent p=view.getParent();p instanceof View;p=p.getParent())if(p==root)return true;return false;}
}
