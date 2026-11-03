package org.tv.douyin.patch;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** A temporary reading drawer around the original permission-gated comment dialog and list. */
public final class CommentDrawer {
    public interface Actions { void onClosed(); }
    private static final int TITLE=0x7f0a1623,TEXT=0x7f0a0428,TIME=0x7f0a0403,LIKES=0x7f0a17e9,REPLIES=0x7f0a18db;
    private final Activity activity;
    private final Actions actions;
    private final RightViewport viewport;
    private final Map<Integer,Long> consumed=new HashMap<>();
    private final Map<TextView,Float> textSizes=new WeakHashMap<>();
    private View contentRoot,nativeRoot,postHost,outlined;
    private Drawable rowBackground,rowFocus,windowBackground;
    private CommentActions.Session session;
    private Window window;
    private WindowManager.LayoutParams oldAttributes;
    private DialogInterface.OnKeyListener previousListener,installedListener;
    private int[] decorPadding;
    private String videoKey="",section="",selectedKey="";
    private int selected=-1,generation;
    private long deadline;
    private boolean pending,opened,released;
    private Runnable poll;

    public CommentDrawer(Activity activity,Actions actions){this.activity=activity;this.actions=actions;viewport=new RightViewport(activity);}
    /** Includes native dialog creation, so automatic video switching can be suspended immediately. */
    public boolean isOpen(){return pending||opened;}
    public boolean open(View root,CommentActions.State expected){
        if(released||activity==null||activity.isFinishing()||root==null)return false;
        if(isOpen())return true;
        CommentActions.State state=expected==null?CommentActions.read(root):expected;
        if(!state.available||!state.canOpen||state.key.isEmpty())return false;
        contentRoot=root;nativeRoot=NativeActions.currentContentRoot(activity);section=NativeActions.selectedSection(activity);videoKey=state.key;
        postHost=activity.getWindow()==null?root:activity.getWindow().getDecorView();
        pending=true;deadline=SystemClock.uptimeMillis()+2500;int token=++generation;
        CommentActions.Result result=CommentActions.open(root,state);
        if(result!=CommentActions.Result.DISPATCHED){finish(false,false);return false;}
        refresh();
        if(pending){poll=new Runnable(){@Override public void run(){if(released||generation!=token||!pending)return;refresh();if(pending&&postHost!=null)postHost.postDelayed(this,50);}};postHost.postDelayed(poll,50);}
        return isOpen();
    }
    /** Also revalidates video identity and restores the video after native dismissal or section changes. */
    public void refresh(){
        if(!isOpen())return;
        if(activity.isFinishing()||contentRoot==null||!contentRoot.isAttachedToWindow()||!sameVideo()){close();return;}
        CommentActions.Session now=CommentActions.session(activity);
        if(pending){
            if(now!=null&&videoKey.equals(now.videoKey)){
                if(!bind(now)){CommentActions.close(now);finish(false,true);return;}
            }else if(SystemClock.uptimeMillis()>=deadline){finish(false,true);return;}
            else return;
        }else if(now==null||session==null||now.dialog!=session.dialog||!videoKey.equals(now.videoKey)){finish(true,true);return;}
        session=now;
        applyWindow(false);resizeText();retainSelection();outlineSelected();
    }
    private boolean sameVideo(){
        if(!section.equals(NativeActions.selectedSection(activity)))return false;
        if(nativeRoot!=null&&nativeRoot!=NativeActions.currentContentRoot(activity))return false;
        CommentActions.State now=CommentActions.read(contentRoot);return now.available&&videoKey.equals(now.key);
    }
    private boolean bind(CommentActions.Session nativeSession){
        Window candidate=nativeSession.dialog.getWindow();if(candidate==null)return false;
        try{previousListener=readListener(nativeSession.dialog);}
        catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
        session=nativeSession;window=candidate;oldAttributes=new WindowManager.LayoutParams();oldAttributes.copyFrom(window.getAttributes());
        View decor=window.getDecorView();windowBackground=decor.getBackground();decorPadding=new int[]{decor.getPaddingLeft(),decor.getPaddingTop(),decor.getPaddingRight(),decor.getPaddingBottom()};
        final WeakReference<CommentDrawer> weak=new WeakReference<>(this);final DialogInterface.OnKeyListener prior=previousListener;
        installedListener=(dialog,code,event)->{CommentDrawer host=weak.get();if(host!=null&&host.key(event))return true;return prior!=null&&prior.onKey(dialog,code,event);};
        nativeSession.dialog.setOnKeyListener(installedListener);
        pending=false;opened=true;cancelPoll();selected=-1;selectedKey="";
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));decor.setPadding(0,0,0,0);
        applyWindow(true);resizeText();retainSelection();outlineSelected();
        // Native onResume may finish its own car-sized window assignment after dialog.show().
        final int token=generation;decor.post(()->{if(opened&&generation==token)applyWindow(false);});
        return true;
    }
    /** Root may call this too, including after close to absorb closing-key repeats and key-up. */
    public boolean key(KeyEvent event){
        if(event==null)return false;int code=event.getKeyCode();
        Long started=consumed.get(code);
        if(event.getAction()==KeyEvent.ACTION_UP&&started!=null&&started.longValue()==event.getDownTime()){consumed.remove(code);return true;}
        if(!isOpen()){
            if(event.getAction()==KeyEvent.ACTION_DOWN&&started!=null){
                // Dismissing a native window can lose its closing UP. A new physical press must
                // reach the restored layer; only repeats/the original press retain ownership.
                if(event.getRepeatCount()>0||started.longValue()==event.getDownTime())return true;
                consumed.remove(code);
            }
            return false;
        }
        boolean close=code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_ESCAPE||code==KeyEvent.KEYCODE_MENU||code==KeyEvent.KEYCODE_TV_CONTENTS_MENU||code==KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU;
        boolean direction=code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN||code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean confirm=code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER;
        if(!close&&!direction&&!confirm||event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        consumed.put(code,event.getDownTime());if(close){close();return true;}if(pending)return true;
        refresh();if(!opened||session==null)return true;
        if(confirm){
            if(event.getRepeatCount()!=0)return true;
            if(session.error)CommentActions.retry(session);
            else if(selected>=0&&selected<session.entries.size())CommentActions.expandReplies(session,session.entries.get(selected));
            refresh();return true;
        }
        int directionValue=code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_LEFT?-1:1;
        int step=code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT?4:1;
        move(directionValue*step);return true;
    }
    private void move(int delta){
        if(session==null)return;
        if(session.entries.isEmpty()){if(delta>0&&!session.loading&&session.hasMore)CommentActions.requestMore(session);return;}
        int next=Math.max(0,Math.min(session.entries.size()-1,selected+delta));
        if(next==selected){if(delta>0&&selected==session.entries.size()-1&&!session.loading&&session.hasMore)CommentActions.requestMore(session);return;}
        selected=next;selectedKey=entryKey(session.entries.get(next));clearOutline();scrollSelected();outlineSelected();
    }
    private void retainSelection(){
        if(session==null)return;
        int found=-1;for(int i=0;i<session.entries.size();i++)if(entryKey(session.entries.get(i)).equals(selectedKey)){found=i;break;}
        if(found>=0){selected=found;return;}
        selected=session.entries.isEmpty()?-1:Math.max(0,Math.min(selected,session.entries.size()-1));
        selectedKey=selected<0?"":entryKey(session.entries.get(selected));clearOutline();
    }
    private static String entryKey(CommentActions.Entry entry){return entry.kind+":"+entry.id+":"+entry.parentId+(entry.id.isEmpty()?":"+entry.index:"");}
    private void scrollSelected(){
        if(session==null||selected<0||selected>=session.entries.size())return;
        try{session.list.getClass().getMethod("scrollToPosition",int.class).invoke(session.list,session.entries.get(selected).index);}
        catch(ReflectiveOperationException|RuntimeException unavailable){}
        final int token=generation;session.list.postOnAnimation(()->{if(opened&&generation==token){resizeText();outlineSelected();session.list.postOnAnimation(()->{if(opened&&generation==token){resizeText();outlineSelected();}});}});
    }
    private void outlineSelected(){
        View target=selectedView();if(target==outlined)return;clearOutline();if(target==null)return;
        rowBackground=target.getBackground();GradientDrawable ring=new GradientDrawable();ring.setColor(0x12ffffff);ring.setCornerRadius(px(10));ring.setStroke(px(2),0x88ffffff);
        rowFocus=rowBackground==null?ring:new LayerDrawable(new Drawable[]{rowBackground,ring});outlined=target;target.setBackground(rowFocus);
    }
    private View selectedView(){
        if(session==null||selected<0||selected>=session.entries.size())return null;
        try{
            Object holder=session.list.getClass().getMethod("findViewHolderForAdapterPosition",int.class).invoke(session.list,session.entries.get(selected).index);
            if(holder==null)return null;Object raw=holder.getClass().getField("itemView").get(holder);
            if(!(raw instanceof View))return null;View view=(View)raw;return view.isAttachedToWindow()&&descendant(view,session.list)?view:null;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private void clearOutline(){if(outlined!=null&&outlined.getBackground()==rowFocus)outlined.setBackground(rowBackground);outlined=null;rowBackground=null;rowFocus=null;}
    private void applyWindow(boolean animate){
        if(!opened||window==null||session==null)return;
        View decor=activity.getWindow()==null?contentRoot:activity.getWindow().getDecorView();int width=decor.getWidth(),height=decor.getHeight();
        if(width<=0||height<=0)return;int drawer=Math.round(width*620f/1920f);
        WindowManager.LayoutParams attrs=window.getAttributes();int flags=attrs.flags&~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        if(attrs.width!=drawer||attrs.height!=height||attrs.gravity!=(Gravity.RIGHT|Gravity.TOP)||attrs.x!=0||attrs.y!=0||attrs.dimAmount!=0f||attrs.flags!=flags){
            attrs.width=drawer;attrs.height=height;attrs.gravity=Gravity.RIGHT|Gravity.TOP;attrs.x=0;attrs.y=0;attrs.dimAmount=0;attrs.flags=flags;window.setAttributes(attrs);
        }
        viewport.show(contentRoot,width,height,drawer,animate);
    }
    private void resizeText(){
        if(session==null)return;
        View header=session.root.findViewById(TITLE);if(header instanceof TextView)textSize((TextView)header,28);
        if(session.list instanceof ViewGroup){ViewGroup list=(ViewGroup)session.list;for(int i=0;i<list.getChildCount();i++)styleRow(list.getChildAt(i));}
    }
    private void styleRow(View view){
        if(view instanceof TextView){int id=view.getId();if(id==TEXT)textSize((TextView)view,28);else if(id==TITLE||id==REPLIES)textSize((TextView)view,24);else if(id==TIME||id==LIKES)textSize((TextView)view,22);}
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)styleRow(group.getChildAt(i));}
    }
    private void textSize(TextView view,int size){if(!textSizes.containsKey(view))textSizes.put(view,view.getTextSize());float target=px(size);if(Math.abs(view.getTextSize()-target)>.1f)view.setTextSize(TypedValue.COMPLEX_UNIT_PX,target);}
    private int px(int size){return TvTheme.px(activity,size);}
    public void close(){
        if(!isOpen())return;CommentActions.Session current=session==null?CommentActions.session(activity):session;
        if(current!=null&&videoKey.equals(current.videoKey))CommentActions.close(current);
        finish(true,true);
    }
    /** Called before navigation/another viewport takes ownership after this drawer has closed. */
    public void finishViewport(){if(!isOpen())viewport.finishHide();}
    public void release(){
        if(released)return;released=true;
        CommentActions.Session current=isOpen()?(session==null?CommentActions.session(activity):session):null;
        String closingKey=videoKey;
        // Lifecycle disposal must not look like a user dismissal: restoring the bar here would
        // enqueue fresh Activity work after its owner has already removed pending callbacks.
        finish(false,false);viewport.release();consumed.clear();
        if(current!=null&&closingKey.equals(current.videoKey))CommentActions.close(current);
    }
    private void finish(boolean animate,boolean notify){
        boolean wasOpen=isOpen();pending=false;opened=false;++generation;cancelPoll();clearOutline();
        for(Map.Entry<TextView,Float> entry:textSizes.entrySet())if(entry.getKey()!=null)entry.getKey().setTextSize(TypedValue.COMPLEX_UNIT_PX,entry.getValue());textSizes.clear();
        if(session!=null&&installedListener!=null){
            try{if(readListener(session.dialog)==installedListener)session.dialog.setOnKeyListener(previousListener);}catch(ReflectiveOperationException|RuntimeException unavailable){}
        }
        if(window!=null){
            if(oldAttributes!=null)window.setAttributes(oldAttributes);window.setBackgroundDrawable(windowBackground);
            if(decorPadding!=null)window.getDecorView().setPadding(decorPadding[0],decorPadding[1],decorPadding[2],decorPadding[3]);
        }
        viewport.hide(animate);session=null;window=null;oldAttributes=null;decorPadding=null;windowBackground=null;installedListener=null;previousListener=null;
        contentRoot=null;nativeRoot=null;postHost=null;selected=-1;selectedKey="";videoKey="";
        if(wasOpen&&notify&&actions!=null)actions.onClosed();
    }
    private void cancelPoll(){if(postHost!=null&&poll!=null)postHost.removeCallbacks(poll);poll=null;}
    private static DialogInterface.OnKeyListener readListener(Dialog dialog)throws ReflectiveOperationException{Field field=Dialog.class.getDeclaredField("mOnKeyListener");field.setAccessible(true);Object raw=field.get(dialog);return raw instanceof DialogInterface.OnKeyListener?(DialogInterface.OnKeyListener)raw:null;}
    private static boolean descendant(View child,View root){for(android.view.ViewParent parent=child.getParent();parent instanceof View;parent=parent.getParent())if(parent==root)return true;return false;}
}
