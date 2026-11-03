package org.tv.douyin.patch;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Explicit content focus over the original native Follow live cards; fullscreen stays collapsed. */
public final class FollowContent {
    private static WeakReference<FollowContent> activeHost=new WeakReference<>(null);
    private final Activity activity;
    private final ViewGroup overlay;
    private final Map<Integer,Long> consumed=new HashMap<>();
    private FollowActions.State state;
    private View rail,video,outlined;
    private Drawable oldBackground,focusBackground;
    private Transform originalRail,originalVideo;
    private TextView hint;
    private List<FollowActions.Item> choices=Collections.emptyList();
    private String selectedKey="";
    private int selected;
    private boolean active;

    public FollowContent(Activity activity,ViewGroup overlay){this.activity=activity;this.overlay=overlay;}
    public boolean isActive(){return active;}

    /** Invoke after closing the left navigation so its viewport transform is already restored. */
    public boolean enter(){
        if(active)return true;
        FollowActions.State current=FollowActions.current(activity);
        List<FollowActions.Item> items=FollowActions.items(activity);
        if(current==null||items.isEmpty())return false;
        try{
            Object nativeRail=current.component.getClass().getField("n").get(current.component);
            Object nativeVideo=current.component.getClass().getField("p").get(current.component);
            if(!(nativeRail instanceof View)||!(nativeVideo instanceof View))return false;
            if(current.root.getWidth()<=0||current.root.getHeight()<=0||((View)nativeRail).getHeight()<=0||((View)nativeVideo).getHeight()<=0)return false;
            FollowContent previous=activeHost.get();if(previous!=null&&previous!=this)previous.exit();
            state=current;rail=(View)nativeRail;video=(View)nativeVideo;
            originalRail=new Transform(rail);originalVideo=new Transform(video);
            choices=items;selected=0;selectedKey=items.get(0).key;
            active=true;activeHost=new WeakReference<>(this);
            showHint();applyGeometry();select(0);
            return true;
        }catch(ReflectiveOperationException|RuntimeException unavailable){exit();return false;}
    }

    /** Root calls even after exit until key-up, preventing DOWN/OK releases leaking into playback. */
    public boolean key(KeyEvent event){
        if(event==null)return false;int code=event.getKeyCode();
        Long downTime=consumed.get(code);
        if(event.getAction()==KeyEvent.ACTION_UP&&downTime!=null&&downTime.longValue()==event.getDownTime()){consumed.remove(code);return true;}
        if(!active){
            if(event.getAction()!=KeyEvent.ACTION_DOWN||downTime==null)return false;
            if(downTime.longValue()==event.getDownTime()||event.getRepeatCount()>0)return true;
            consumed.remove(code);return false;
        }
        if(code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_MENU){if(event.getAction()==KeyEvent.ACTION_DOWN)exit();return false;}
        boolean direction=code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT||code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN;
        boolean confirm=code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER;
        if(!direction&&!confirm||event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        consumed.put(code,event.getDownTime());
        if(code==KeyEvent.KEYCODE_DPAD_DOWN){exit();return true;}
        if(code==KeyEvent.KEYCODE_DPAD_UP)return true;
        refresh();if(!active)return true;
        if(code==KeyEvent.KEYCODE_DPAD_LEFT){select(Math.max(0,selected-1));return true;}
        if(code==KeyEvent.KEYCODE_DPAD_RIGHT){select(Math.min(choices.size()-1,selected+1));return true;}
        if(event.getRepeatCount()==0&&!selectedKey.isEmpty())FollowActions.click(activity,selectedKey);
        return true;
    }

    /** Called only while this explicit content mode is active; no polling or background fetch here. */
    public void refresh(){
        if(!active)return;
        FollowActions.State now=FollowActions.current(activity);
        if(now==null||state==null||now.component!=state.component||now.root!=state.root||now.recycler!=state.recycler){exit();return;}
        List<FollowActions.Item> items=FollowActions.items(activity);if(items.isEmpty()){exit();return;}
        choices=items;state=now;int next=-1;
        for(int i=0;i<items.size();i++)if(items.get(i).key.equals(selectedKey)){next=i;break;}
        if(next<0){selected=Math.min(selected,items.size()-1);selectedKey=items.get(selected).key;scrollSelected();}
        else selected=next;
        applyGeometry();outlineSelected();
    }

    /** Native p/o finish collapsed; reapply this explicit mode synchronously, before the next draw. */
    public static void onNativeCollapsed(Object component){
        FollowContent host=activeHost.get();
        if(host!=null&&host.active&&host.state!=null&&host.state.component==component)host.refresh();
    }

    public void exit(){
        boolean wasActive=active;active=false;
        if(activeHost.get()==this)activeHost=new WeakReference<>(null);
        clearOutline();
        if(wasActive){
            if(originalRail!=null&&rail!=null){originalRail.restore(rail);rail.setVisibility(View.INVISIBLE);}
            if(originalVideo!=null&&video!=null)originalVideo.restore(video);
        }
        if(hint!=null){overlay.removeView(hint);hint=null;}
        state=null;rail=null;video=null;originalRail=null;originalVideo=null;choices=Collections.emptyList();selectedKey="";
    }
    public void release(){exit();consumed.clear();}

    private void select(int index){
        if(!active||choices.isEmpty())return;
        if(index==selected&&outlined!=null)return;
        selected=Math.max(0,Math.min(index,choices.size()-1));selectedKey=choices.get(selected).key;
        clearOutline();scrollSelected();outlineSelected();
        final FollowActions.State captured=state;
        state.recycler.postOnAnimation(new Runnable(){
            @Override public void run(){if(active&&state!=null&&state.root==captured.root){outlineSelected();state.recycler.postOnAnimation(new Runnable(){@Override public void run(){if(active&&state!=null&&state.root==captured.root)outlineSelected();}});}}
        });
    }
    private void scrollSelected(){
        if(state==null||choices.isEmpty())return;
        FollowActions.Item item=choices.get(selected);
        try{state.recycler.getClass().getMethod("scrollToPosition",int.class).invoke(state.recycler,item.index);}
        catch(ReflectiveOperationException|RuntimeException unavailable){}
    }
    private void outlineSelected(){
        if(!active||state==null||choices.isEmpty())return;
        FollowActions.Item item=choices.get(selected);View target=FollowActions.target(state,item.index,item.roomId);
        if(target==outlined)return;clearOutline();if(target==null)return;
        oldBackground=target.getBackground();
        GradientDrawable ring=new GradientDrawable();ring.setColor(0x00000000);ring.setCornerRadius(TvTheme.px(activity,20));ring.setStroke(TvTheme.px(activity,5),TvTheme.TEXT);
        focusBackground=oldBackground==null?ring:new LayerDrawable(new Drawable[]{oldBackground,ring});
        outlined=target;target.setBackground(focusBackground);
    }
    private void clearOutline(){
        if(outlined!=null&&outlined.getBackground()==focusBackground)outlined.setBackground(oldBackground);
        outlined=null;oldBackground=null;focusBackground=null;
    }
    private void showHint(){
        if(hint!=null)return;
        hint=TvTheme.text(activity,"左右选直播 · 确定进入 · 下键看视频",24,TvTheme.MUTED);
        hint.setGravity(Gravity.CENTER);hint.setFocusable(false);
        hint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        overlay.addView(hint,new FrameLayout.LayoutParams(-1,TvTheme.px(activity,38),Gravity.TOP));
    }
    private void applyGeometry(){
        if(!active||state==null||rail==null||video==null)return;
        int width=state.root.getWidth(),height=state.root.getHeight();if(width<=0||height<=0)return;
        Geometry g=geometry(width,height,rail.getWidth(),rail.getHeight(),video.getWidth(),video.getHeight());
        transform(rail,g.railScale,g.railX,0);rail.setVisibility(View.VISIBLE);
        transform(video,g.videoScale,g.videoX,g.videoY);
        if(hint!=null){
            FrameLayout.LayoutParams params=(FrameLayout.LayoutParams)hint.getLayoutParams();int top=Math.round(g.hintY);
            if(params.topMargin!=top){params.topMargin=top;hint.setLayoutParams(params);}
        }
    }
    private static void transform(View view,float scale,float x,float y){
        if(view.getPivotX()!=0)view.setPivotX(0);if(view.getPivotY()!=0)view.setPivotY(0);
        if(Math.abs(view.getScaleX()-scale)>.001f)view.setScaleX(scale);if(Math.abs(view.getScaleY()-scale)>.001f)view.setScaleY(scale);
        if(Math.abs(view.getTranslationX()-x)>.1f)view.setTranslationX(x);if(Math.abs(view.getTranslationY()-y)>.1f)view.setTranslationY(y);
    }
    static final class Geometry {
        final float railScale,railX,hintY,videoScale,videoX,videoY;
        Geometry(float railScale,float railX,float hintY,float videoScale,float videoX,float videoY){this.railScale=railScale;this.railX=railX;this.hintY=hintY;this.videoScale=videoScale;this.videoX=videoX;this.videoY=videoY;}
    }
    static Geometry geometry(int width,int height,int railWidth,int railHeight,int videoWidth,int videoHeight){
        float w=Math.max(1,width),h=Math.max(1,height),rw=Math.max(1,railWidth),rh=Math.max(1,railHeight);
        float scale=Math.min(1f,Math.min(w/rw,(h*.2f)/rh));
        float hintY=rh*scale,top=Math.min(h*.32f,hintY+h*.05f);
        float vw=Math.max(1,videoWidth),vh=Math.max(1,videoHeight),videoScale=Math.min(w/vw,(h-top)/vh);
        return new Geometry(scale,(w-rw*scale)/2f,hintY,videoScale,(w-vw*videoScale)/2f,top+(h-top-vh*videoScale)/2f);
    }
    private static final class Transform {
        final float x,y,sx,sy,px,py;
        Transform(View view){x=view.getTranslationX();y=view.getTranslationY();sx=view.getScaleX();sy=view.getScaleY();px=view.getPivotX();py=view.getPivotY();}
        void restore(View view){view.setPivotX(px);view.setPivotY(py);view.setScaleX(sx);view.setScaleY(sy);view.setTranslationX(x);view.setTranslationY(y);}
    }
}
