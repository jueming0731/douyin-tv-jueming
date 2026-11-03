package org.tv.douyin.patch;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

/** Compositor-only left video viewport for a temporary native dialog on the right. */
public final class RightViewport {
    private final Activity activity;
    private View target;
    private float sx,sy,px,py,tx,ty;
    private int width,height,drawer,generation;
    private boolean shown;
    public RightViewport(Activity activity){this.activity=activity;}
    public void show(View fallback,int width,int height,int drawer,boolean animate){
        View content=activity.findViewById(NavViewport.CONTENT_ID);
        if(content==null||hasOverlay(content))content=NativeActions.currentContentRoot(activity);
        if(content==null||hasOverlay(content))content=fallback;
        if(content==null||hasOverlay(content)||width<=0||height<=0)return;
        boolean targetChanged=content!=target;
        if(targetChanged){restore(false);target=content;sx=content.getScaleX();sy=content.getScaleY();px=content.getPivotX();py=content.getPivotY();tx=content.getTranslationX();ty=content.getTranslationY();}
        boolean changed=targetChanged||!shown||this.width!=width||this.height!=height||this.drawer!=drawer;
        shown=true;this.width=width;this.height=height;this.drawer=drawer;if(!changed)return;
        float factor=factor(width,drawer),x=(target.getLeft()+tx+px*(1-sx))*factor-target.getLeft();
        float y=height*(1-factor)/2+(target.getTop()+ty+py*(1-sy))*factor-target.getTop();
        ++generation;target.animate().cancel();
        target.setTranslationX(target.getTranslationX()+target.getPivotX()*(1-target.getScaleX()));
        target.setTranslationY(target.getTranslationY()+target.getPivotY()*(1-target.getScaleY()));
        target.setPivotX(0);target.setPivotY(0);
        if(animate&&NavViewport.animationsEnabled()&&target.isAttachedToWindow())target.animate().scaleX(sx*factor).scaleY(sy*factor).translationX(x).translationY(y).setDuration(180).setInterpolator(new DecelerateInterpolator()).withEndAction(null).start();
        else{target.setScaleX(sx*factor);target.setScaleY(sy*factor);target.setTranslationX(x);target.setTranslationY(y);}
    }
    public void hide(boolean animate){if(!shown&&target==null)return;shown=false;restore(animate);}
    /** Complete an outgoing restoration before another controller samples this View's baseline. */
    public void finishHide(){if(!shown)restore(false);}
    public void release(){shown=false;restore(false);target=null;}
    private void restore(boolean animate){
        if(target==null)return;final View old=target;final int token=++generation;old.animate().cancel();
        if(animate&&NavViewport.animationsEnabled()&&old.isAttachedToWindow())old.animate().scaleX(sx).scaleY(sy).translationX(tx+px*(1-sx)).translationY(ty+py*(1-sy)).setDuration(180).setInterpolator(new DecelerateInterpolator()).withEndAction(()->{if(token==generation&&!shown){exact(old);if(target==old)target=null;}}).start();
        else{exact(old);target=null;}
    }
    private void exact(View view){view.setScaleX(sx);view.setScaleY(sy);view.setPivotX(px);view.setPivotY(py);view.setTranslationX(tx);view.setTranslationY(ty);}
    static float factor(int width,int drawer){return Math.max(.5f,Math.min(1f,(width-drawer)/(float)Math.max(1,width)));}
    private static boolean hasOverlay(View view){
        if("carplay-tv-overlay".equals(view.getTag()))return true;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(hasOverlay(group.getChildAt(i)))return true;}
        return false;
    }
}
