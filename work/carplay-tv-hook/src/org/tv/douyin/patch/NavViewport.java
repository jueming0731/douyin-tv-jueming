package org.tv.douyin.patch;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

/** A compositor-only viewport transition. Never resizes/recreates the decoder surface or its buffer. */
public final class NavViewport {
    public static final int CONTENT_ID=0x7f0a0776;
    public static final long DURATION_MS=180;
    private final Activity activity;
    private final View host;
    private View target;
    private float scaleX,scaleY,pivotX,pivotY,translationX,translationY;
    private int dockWidth,generation,appliedWidth,appliedHeight,appliedLeft,appliedTop;
    private boolean shown,released;
    private final View.OnLayoutChangeListener layoutListener=(v,l,t,r,b,ol,ot,or,ob)->{
        if(shown&&(r-l!=or-ol||b-t!=ob-ot))apply(false);
    };
    public NavViewport(Activity activity,View host){this.activity=activity;this.host=host;host.addOnLayoutChangeListener(layoutListener);}
    public static boolean animationsEnabled(){return Build.VERSION.SDK_INT<26||ValueAnimator.areAnimatorsEnabled();}
    public void show(int width,boolean animate){
        if(released)return;
        boolean changed=!shown||dockWidth!=width;shown=true;dockWidth=width;
        if(changed)apply(animate);else refresh();
    }
    /** A native page can attach/replace content without resizing the overlay host. */
    public void refresh(){
        if(released||!shown)return;
        View content=activity.findViewById(CONTENT_ID);
        if(content!=target||appliedWidth!=host.getWidth()||appliedHeight!=host.getHeight()||target!=null&&(appliedLeft!=target.getLeft()||appliedTop!=target.getTop()))apply(false);
    }
    public void hide(boolean animate){if(released||!shown)return;shown=false;restore(animate);}
    /** Finish an outgoing transform before another viewport takes ownership of this same content. */
    public void hideImmediately(){if(released)return;shown=false;restore(false);}
    private void apply(boolean animate){
        if(released||!shown)return;
        View content=activity.findViewById(CONTENT_ID);
        if(content==null||content==host||contains(content,host)){restore(false);target=null;return;}
        if(content!=target){restore(false);target=content;scaleX=target.getScaleX();scaleY=target.getScaleY();pivotX=target.getPivotX();pivotY=target.getPivotY();translationX=target.getTranslationX();translationY=target.getTranslationY();}
        int width=host.getWidth(),height=host.getHeight();if(width<=0||height<=0)return;
        appliedWidth=width;appliedHeight=height;appliedLeft=target.getLeft();appliedTop=target.getTop();
        float factor=Math.max(.5f,Math.min(1f,(width-dockWidth)/(float)width));
        float baseX=target.getLeft()+translationX+pivotX*(1f-scaleX);
        float baseY=target.getTop()+translationY+pivotY*(1f-scaleY);
        float tx=dockWidth+baseX*factor-target.getLeft();
        float ty=height*(1f-factor)/2f+baseY*factor-target.getTop();
        generation++;target.animate().cancel();
        // Zero-pivot preserves the original rendered origin, even when a native parent already transforms it.
        target.setTranslationX(target.getTranslationX()+target.getPivotX()*(1f-target.getScaleX()));
        target.setTranslationY(target.getTranslationY()+target.getPivotY()*(1f-target.getScaleY()));
        target.setPivotX(0f);target.setPivotY(0f);
        if(animate&&animationsEnabled()&&target.isAttachedToWindow())target.animate().scaleX(scaleX*factor).scaleY(scaleY*factor).translationX(tx).translationY(ty).setDuration(DURATION_MS).setInterpolator(new DecelerateInterpolator()).withEndAction(null).start();
        else{target.setScaleX(scaleX*factor);target.setScaleY(scaleY*factor);target.setTranslationX(tx);target.setTranslationY(ty);}
    }
    private void restore(boolean animate){
        if(target==null)return;final View old=target;final int token=++generation;old.animate().cancel();
        float tx=translationX+pivotX*(1f-scaleX),ty=translationY+pivotY*(1f-scaleY);
        if(animate&&animationsEnabled()&&old.isAttachedToWindow())old.animate().scaleX(scaleX).scaleY(scaleY).translationX(tx).translationY(ty).setDuration(DURATION_MS).setInterpolator(new DecelerateInterpolator()).withEndAction(()->{if(token==generation&&!shown){restoreExact(old);if(target==old)target=null;}}).start();
        else {restoreExact(old);if(!shown&&target==old)target=null;}
    }
    private void restoreExact(View view){view.setScaleX(scaleX);view.setScaleY(scaleY);view.setPivotX(pivotX);view.setPivotY(pivotY);view.setTranslationX(translationX);view.setTranslationY(translationY);}
    private static boolean contains(View parent,View child){for(android.view.ViewParent p=child.getParent();p instanceof View;p=p.getParent())if(p==parent)return true;return false;}
    public void release(){if(released)return;shown=false;restore(false);released=true;host.removeOnLayoutChangeListener(layoutListener);target=null;}
}
