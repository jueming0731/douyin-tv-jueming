package org.tv.douyin.patch;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.FocusFinder;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebView;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Remote focus over the original native controls. Never submits, consents or fills anything on bind.
 * v5: used only for native protocol dialogs (AwemeProtocolDialog hooks), CarplayContainerActivity
 * pages and the native login steps other than the styled QR step; the focus ring is the v5 white one.
 */
public final class ModalNavigation {
    private static final Map<Dialog,State> dialogs=new WeakHashMap<>();
    private static final Map<Activity,State> activities=new WeakHashMap<>();
    private static final Map<Activity,State> contents=new WeakHashMap<>();
    private ModalNavigation(){}

    public static void bind(Dialog dialog){
        if(dialog==null||dialog.getWindow()==null)return;
        State state=dialogs.get(dialog);
        View root=dialog.getWindow().getDecorView();
        if(state==null||state.root.get()!=root){restore(state);state=new State(root);dialogs.put(dialog,state);}
        prepare(state);
    }
    public static void bind(Activity activity){
        if(activity==null||activity.getWindow()==null)return;
        View root=activity.getWindow().getDecorView();
        State state=activities.get(activity);
        if(state==null||state.root.get()!=root){restore(state);state=new State(root);activities.put(activity,state);}
        // Activity binding also runs on the video page: register only, never steal its focus.
    }
    public static void release(Activity activity){
        leaveContent(activity);restore(activities.remove(activity));
    }
    public static void release(Dialog dialog){
        restore(dialogs.remove(dialog));
    }
    /** Native Dialog windows own their keys; the Activity behind them must not handle playback/navigation. */
    public static boolean hasBlockingWindow(Activity activity){
        if(activity==null)return false;
        for(Dialog dialog:new ArrayList<>(dialogs.keySet())){
            if(dialog!=null&&dialog.isShowing()&&(dialog.getOwnerActivity()==activity||owner(dialog.getContext())==activity))return true;
        }
        return false;
    }
    public static boolean key(Dialog dialog,KeyEvent event){
        if(dialog==null||event==null)return false;
        bind(dialog);State state=dialogs.get(dialog);return state!=null&&route(state,event);
    }
    public static boolean key(Activity activity,KeyEvent event){
        if(activity==null||event==null||activity.getWindow()==null)return false;
        State state=activities.get(activity);
        if(state!=null&&consumeUp(state,event))return true;
        if(!activity.getWindow().getDecorView().hasWindowFocus()||hasBlockingWindow(activity))return false;
        bind(activity);state=activities.get(activity);return state!=null&&route(state,event);
    }
    /** Explicit entry from the second navigation column; scope to the actual native content pager. */
    public static boolean enterContent(Activity activity,View root){
        leaveContent(activity);if(activity==null||root==null)return false;
        State state=new State(root);if(prepare(state).isEmpty())return false;contents.put(activity,state);return true;
    }
    public static void leaveContent(Activity activity){State state=contents.remove(activity);if(state!=null){View root=state.root.get();View focus=root==null?null:root.findFocus();if(focus!=null)focus.clearFocus();restore(state);}}
    public static boolean hasContent(Activity activity){return contents.containsKey(activity);}
    public static boolean contentKey(Activity activity,KeyEvent event){
        State state=contents.get(activity);if(state==null||event==null)return false;
        if(consumeUp(state,event))return true;
        if(!activity.getWindow().getDecorView().hasWindowFocus()||hasBlockingWindow(activity))return false;
        return route(state,event,true);
    }
    private static boolean route(State state,KeyEvent event){return route(state,event,false);}
    private static boolean route(State state,KeyEvent event,boolean scrollContent){

        int key=event.getKeyCode();
        if(consumeUp(state,event))return true;
        boolean direction=key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN||key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean confirm=key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER;
        // BACK, volume, text, IME and system keys retain the original app's behavior.
        if(!direction&&!confirm||event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        View root=state.root.get();if(root==null)return false;
        View actualFocus=root.findFocus();
        // Prepare native buttons even while an editor owns focus, so Android can move to them.
        // prepare() never requests a different focus when the current target is an editable input.
        ArrayList<View> candidates=prepare(state);
        if(inputLike(actualFocus))return false;
        if(candidates.isEmpty())return false;
        View focus=root.findFocus();if(!candidates.contains(focus))focus=state.selected.get();
        if(!candidates.contains(focus))focus=initial(candidates);
        if(focus==null)return false;
        state.consumed.put(key,event.getDownTime());
        if(confirm){
            // Android reports repeated DOWN events while OK is held; exactly one explicit DOWN may submit.
            if(event.getRepeatCount()!=0)return true;
            state.selected=new WeakReference<>(focus);focus.requestFocus();focus.performClick();return true;
        }
        int move=key==KeyEvent.KEYCODE_DPAD_UP?View.FOCUS_UP:key==KeyEvent.KEYCODE_DPAD_DOWN?View.FOCUS_DOWN:key==KeyEvent.KEYCODE_DPAD_LEFT?View.FOCUS_LEFT:View.FOCUS_RIGHT;
        View next=null;
        if(root instanceof ViewGroup){
            View found=FocusFinder.getInstance().findNextFocus((ViewGroup)root,focus,move);
            if(candidates.contains(found))next=found;
        }
        if(next==null)next=spatial(candidates,focus,move);
        if(next!=null){state.selected=new WeakReference<>(next);next.requestFocus(move);if(scrollContent)next.requestRectangleOnScreen(new Rect(0,0,next.getWidth(),next.getHeight()),false);}
        else if(scrollContent)scrollBoundary(state,focus,move);
        return true;
    }
    private static void scrollBoundary(State state,View focused,int direction){
        boolean horizontal=direction==View.FOCUS_LEFT||direction==View.FOCUS_RIGHT;
        int sign=direction==View.FOCUS_LEFT||direction==View.FOCUS_UP?-1:1;
        View root=state.root.get();
        for(View candidate=focused;candidate!=null;){
            if(isScrollableList(candidate)&&(horizontal?candidate.canScrollHorizontally(sign):candidate.canScrollVertically(sign))){
                int delta=Math.max(48,Math.round((horizontal?candidate.getWidth():candidate.getHeight())*.68f))*sign;
                candidate.scrollBy(horizontal?delta:0,horizontal?0:delta);
                final View boundary=candidate;
                boundary.post(()->{if(state.root.get()!=null&&boundary.isAttachedToWindow())prepare(state);});
                return;
            }
            if(candidate==root)return;
            android.view.ViewParent parent=candidate.getParent();candidate=parent instanceof View?(View)parent:null;
        }
    }
    private static boolean isScrollableList(View view){
        for(Class<?> type=view.getClass();type!=null;type=type.getSuperclass()){
            String name=type.getName();
            if(name.equals("androidx.recyclerview.widget.RecyclerView")||name.equals("android.widget.ScrollView")||name.equals("android.widget.HorizontalScrollView")||name.equals("androidx.core.widget.NestedScrollView"))return true;
        }
        return false;
    }
    private static ArrayList<View> prepare(State state){
        ArrayList<View> candidates=new ArrayList<>();View root=state.root.get();collect(root,root,candidates);
        for(View view:candidates){
            if(!state.prepared.containsKey(view))state.prepared.put(view,new Prepared(view));
            view.setFocusable(true);view.setFocusableInTouchMode(true);outline(view,state.prepared.get(view));
        }
        if(root!=null&&!inputLike(root.findFocus())){
            View selected=root.findFocus();
            if(!candidates.contains(selected))selected=state.selected.get();
            if(!candidates.contains(selected))selected=initial(candidates);
            if(selected!=null){state.selected=new WeakReference<>(selected);selected.requestFocus();}
        }
        return candidates;
    }
    private static void collect(View view,View root,ArrayList<View> result){
        if(view==null||view.getVisibility()!=View.VISIBLE||view.getAlpha()<=.01f||!view.isEnabled())return;
        if("carplay-tv-overlay".equals(view.getTag()))return;
        String name=view.getClass().getName();
        if(name.equals("androidx.viewpager2.widget.ViewPager2")||view instanceof WebView)return;
        boolean input=inputLike(view);
        boolean action=view.isClickable()&&(view.hasOnClickListeners()||view instanceof CompoundButton||view instanceof Spinner);
        if((input||action)&&!blanket(view,root)&&onScreen(view,root))result.add(view);
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)collect(group.getChildAt(i),root,result);}
    }
    private static boolean onScreen(View view,View root){
        if(view.getWidth()==0||view.getHeight()==0||root==null||root.getWidth()==0||root.getHeight()==0)return true;
        Rect visible=new Rect();return view.getGlobalVisibleRect(visible)&&!visible.isEmpty();
    }
    private static boolean blanket(View view,View root){
        if(view==root)return true;
        if(root==null||root.getWidth()<=0||root.getHeight()<=0||view instanceof TextView||inputLike(view)||view instanceof CompoundButton)return false;
        return view.getWidth()>=root.getWidth()*.85f&&view.getHeight()>=root.getHeight()*.70f;
    }
    private static View initial(ArrayList<View> choices){
        for(View view:choices){String label=label(view);int id=view.getId();if(id==0x7f0a0dbc||id==0x7f0a03b9||label.equals("关闭")||label.equals("取消")||label.equals("暂不")||label.equals("不同意")||label.equals("返回"))return view;}
        return choices.isEmpty()?null:choices.get(0);
    }
    private static String label(View view){CharSequence description=view.getContentDescription();if(description!=null&&description.length()>0)return description.toString().trim();return view instanceof TextView?((TextView)view).getText().toString().trim():"";}
    private static boolean inputLike(View view){return view!=null&&(view instanceof EditText||view.onCheckIsTextEditor());}
    private static View spatial(ArrayList<View> candidates,View focused,int direction){
        Rect from=rect(focused);View best=null;double score=Double.POSITIVE_INFINITY;boolean bestBeam=false;
        boolean horizontal=direction==View.FOCUS_LEFT||direction==View.FOCUS_RIGHT;
        for(View candidate:candidates){
            if(candidate==focused)continue;Rect to=rect(candidate);
            double dx=to.exactCenterX()-from.exactCenterX(),dy=to.exactCenterY()-from.exactCenterY();
            double major=direction==View.FOCUS_RIGHT?dx:direction==View.FOCUS_LEFT?-dx:direction==View.FOCUS_DOWN?dy:-dy;
            if(major<=1)continue;
            boolean beam=horizontal?to.bottom>from.top&&to.top<from.bottom:to.right>from.left&&to.left<from.right;
            double minor=horizontal?dy:dx,value=13*major*major+minor*minor;
            if(best==null||beam&&!bestBeam||beam==bestBeam&&value<score){score=value;best=candidate;bestBeam=beam;}
        }
        return best;
    }
    private static Rect rect(View view){int[] xy=new int[2];view.getLocationInWindow(xy);return new Rect(xy[0],xy[1],xy[0]+Math.max(1,view.getWidth()),xy[1]+Math.max(1,view.getHeight()));}
    private static void outline(View view,Prepared prepared){
        if(Build.VERSION.SDK_INT<23||inputLike(view)||prepared.outlined)return;
        Drawable original=prepared.foreground;
        // v5 focus: white 4px ring, 22px radius (1920×1080 design pixels), no accent colour.
        GradientDrawable stroke=new GradientDrawable();stroke.setColor(Color.TRANSPARENT);stroke.setCornerRadius(TvStyle.px(view.getContext(),22));stroke.setStroke(TvStyle.px(view.getContext(),4),TvStyle.FOCUS_FILL);
        StateListDrawable focus=new StateListDrawable();focus.addState(new int[]{android.R.attr.state_focused},stroke);focus.addState(new int[]{},new ColorDrawable(Color.TRANSPARENT));
        prepared.applied=original==null?focus:new LayerDrawable(new Drawable[]{original,focus});prepared.outlined=true;view.setForeground(prepared.applied);
    }
    private static void restore(State state){
        if(state==null)return;
        for(Map.Entry<View,Prepared> entry:new ArrayList<>(state.prepared.entrySet())){
            View view=entry.getKey();Prepared prepared=entry.getValue();if(view==null)continue;
            if(Build.VERSION.SDK_INT>=23&&prepared.outlined&&view.getForeground()==prepared.applied)view.setForeground(prepared.foreground);
            // Preserve later native changes. Only undo the all-true focusability we installed.
            if(view.isFocusable()&&view.isFocusableInTouchMode()){
                view.setFocusableInTouchMode(prepared.touchFocusable);
                if(Build.VERSION.SDK_INT>=26)view.setFocusable(prepared.focusable);else view.setFocusable(prepared.focusable!=0);
            }
        }
        state.prepared.clear();state.consumed.clear();
    }
    private static boolean consumeUp(State state,KeyEvent event){Long downTime=state.consumed.get(event.getKeyCode());if(event.getAction()!=KeyEvent.ACTION_UP||downTime==null||downTime.longValue()!=event.getDownTime())return false;state.consumed.remove(event.getKeyCode());return true;}
    private static Activity owner(Context context){Set<Context> visited=new HashSet<>();while(context!=null&&visited.add(context)){if(context instanceof Activity)return (Activity)context;if(!(context instanceof ContextWrapper))break;context=((ContextWrapper)context).getBaseContext();}return null;}
    private static final class Prepared {final int focusable;final boolean touchFocusable;final Drawable foreground;Drawable applied;boolean outlined;Prepared(View view){focusable=Build.VERSION.SDK_INT>=26?view.getFocusable():view.isFocusable()?1:0;touchFocusable=view.isFocusableInTouchMode();foreground=Build.VERSION.SDK_INT>=23?view.getForeground():null;}}
    private static final class State {final WeakReference<View> root;WeakReference<View> selected=new WeakReference<>(null);final Map<Integer,Long> consumed=new HashMap<>();final Map<View,Prepared> prepared=new WeakHashMap<>();State(View view){root=new WeakReference<>(view);}}
}
