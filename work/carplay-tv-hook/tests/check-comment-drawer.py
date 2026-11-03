#!/usr/bin/env python3
"""Exercise the drawer against native-like Dialog/Window/Recycler fixtures, without a device."""
from pathlib import Path
import subprocess
import tempfile

project = Path(__file__).resolve().parents[1]
java = project.parents[1]/'work/toolchains/jdk-17.0.21+9/Contents/Home/bin'
fixtures = {
 'android/view/ViewParent.java': 'package android.view;public interface ViewParent {ViewParent getParent();}',
 'android/view/View.java': '''package android.view;import java.util.*;import android.graphics.drawable.Drawable;
public class View implements ViewParent {public int width=1920,height=1080,left,top,id;public boolean attached=true;public ViewParent parent;public Object tag;public float sx=1,sy=1,px,py,tx,ty;public int[] padding={0,0,0,0};public Drawable background;public List<Runnable> queue=new ArrayList<>();
 public ViewParent getParent(){return parent;}public boolean isAttachedToWindow(){return attached;}public int getWidth(){return width;}public int getHeight(){return height;}public int getLeft(){return left;}public int getTop(){return top;}public int getId(){return id;}public Object getTag(){return tag;}public View findViewById(int i){return id==i?this:null;}
 public float getScaleX(){return sx;}public float getScaleY(){return sy;}public float getPivotX(){return px;}public float getPivotY(){return py;}public float getTranslationX(){return tx;}public float getTranslationY(){return ty;}public void setScaleX(float v){sx=v;}public void setScaleY(float v){sy=v;}public void setPivotX(float v){px=v;}public void setPivotY(float v){py=v;}public void setTranslationX(float v){tx=v;}public void setTranslationY(float v){ty=v;}
 public Drawable getBackground(){return background;}public void setBackground(Drawable d){background=d;}public int getPaddingLeft(){return padding[0];}public int getPaddingTop(){return padding[1];}public int getPaddingRight(){return padding[2];}public int getPaddingBottom(){return padding[3];}public void setPadding(int a,int b,int c,int d){padding=new int[]{a,b,c,d};}
 public void post(Runnable r){queue.add(r);}public void postDelayed(Runnable r,long d){queue.add(r);}public void postOnAnimation(Runnable r){queue.add(r);}public void removeCallbacks(Runnable r){queue.remove(r);}public void drain(){List<Runnable> copy=new ArrayList<>(queue);queue.clear();for(Runnable r:copy)r.run();}public ViewPropertyAnimator animate(){return new ViewPropertyAnimator(this);}
}''',
 'android/view/ViewGroup.java': '''package android.view;import java.util.*;public class ViewGroup extends View {public List<View> children=new ArrayList<>();public int getChildCount(){return children.size();}public View getChildAt(int i){return children.get(i);}public void add(View v){children.add(v);v.parent=this;}@Override public View findViewById(int id){if(this.id==id)return this;for(View v:children){View found=v.findViewById(id);if(found!=null)return found;}return null;}}''',
 'android/view/ViewPropertyAnimator.java': '''package android.view;public class ViewPropertyAnimator {public static boolean defer;public static java.util.List<Runnable> endings=new java.util.ArrayList<>();View v;Runnable end;public ViewPropertyAnimator(View v){this.v=v;}public void cancel(){end=null;}public ViewPropertyAnimator scaleX(float a){v.sx=a;return this;}public ViewPropertyAnimator scaleY(float a){v.sy=a;return this;}public ViewPropertyAnimator translationX(float a){v.tx=a;return this;}public ViewPropertyAnimator translationY(float a){v.ty=a;return this;}public ViewPropertyAnimator setDuration(long d){return this;}public ViewPropertyAnimator setInterpolator(Object o){return this;}public ViewPropertyAnimator withEndAction(Runnable r){end=r;return this;}public void start(){if(end!=null){if(defer)endings.add(end);else end.run();}}}''',
 'android/view/animation/DecelerateInterpolator.java': 'package android.view.animation;public class DecelerateInterpolator {}',
 'android/view/Gravity.java': 'package android.view;public class Gravity {public static final int RIGHT=5,TOP=48;}',
 'android/view/KeyEvent.java': 'package android.view;public class KeyEvent {public static final int ACTION_DOWN=0,ACTION_UP=1,KEYCODE_BACK=4,KEYCODE_ESCAPE=111,KEYCODE_MENU=82,KEYCODE_TV_CONTENTS_MENU=256,KEYCODE_TV_MEDIA_CONTEXT_MENU=257,KEYCODE_DPAD_UP=19,KEYCODE_DPAD_DOWN=20,KEYCODE_DPAD_LEFT=21,KEYCODE_DPAD_RIGHT=22,KEYCODE_DPAD_CENTER=23,KEYCODE_ENTER=66;int a,c,r;long time;public KeyEvent(int a,int c){this(a,c,0);}public KeyEvent(int a,int c,int r){this(0,a,c,r);}public KeyEvent(long t,int a,int c,int r){time=t;this.a=a;this.c=c;this.r=r;}public int getAction(){return a;}public int getKeyCode(){return c;}public int getRepeatCount(){return r;}public long getDownTime(){return time;}}',
 'android/view/WindowManager.java': '''package android.view;public interface WindowManager {class LayoutParams {public static final int FLAG_DIM_BEHIND=2;public int width=900,height=500,gravity=80,x=3,y=50,flags=2;public float dimAmount=.5f;public void copyFrom(LayoutParams p){width=p.width;height=p.height;gravity=p.gravity;x=p.x;y=p.y;flags=p.flags;dimAmount=p.dimAmount;}}}''',
 'android/view/Window.java': '''package android.view;public class Window {public ViewGroup decor=new ViewGroup();public WindowManager.LayoutParams attrs=new WindowManager.LayoutParams();public int mutations;public View getDecorView(){return decor;}public WindowManager.LayoutParams getAttributes(){return attrs;}public void setAttributes(WindowManager.LayoutParams p){WindowManager.LayoutParams copy=new WindowManager.LayoutParams();copy.copyFrom(p);attrs=copy;mutations++;}public void setBackgroundDrawable(android.graphics.drawable.Drawable d){decor.background=d;}}''',
 'android/content/DialogInterface.java': 'package android.content;public interface DialogInterface {interface OnKeyListener {boolean onKey(DialogInterface dialog,int code,android.view.KeyEvent event);}}',
 'android/app/Dialog.java': '''package android.app;import android.content.DialogInterface;import android.view.*;public class Dialog implements DialogInterface {private OnKeyListener mOnKeyListener;public boolean showing=true;public Window window=new Window();public Object dismissListener=new Object();public Window getWindow(){return window;}public boolean isShowing(){return showing;}public void setOnKeyListener(OnKeyListener l){mOnKeyListener=l;}public OnKeyListener listener(){return mOnKeyListener;}public boolean dispatch(KeyEvent e){return mOnKeyListener!=null&&mOnKeyListener.onKey(this,e.getKeyCode(),e);}}''',
 'android/app/Activity.java': '''package android.app;import android.view.*;public class Activity {public Window window=new Window();public View content;public View nativeRoot;public String section="首页";public boolean finishing;public boolean isFinishing(){return finishing;}public Window getWindow(){return window;}public View findViewById(int id){return id==0x7f0a0776?content:null;}}''',
 'android/os/SystemClock.java': 'package android.os;public class SystemClock {public static long time;public static long uptimeMillis(){return time;}}',
 'android/util/TypedValue.java': 'package android.util;public class TypedValue {public static final int COMPLEX_UNIT_PX=0;}',
 'android/widget/TextView.java': 'package android.widget;public class TextView extends android.view.View {public float size=38;public float getTextSize(){return size;}public void setTextSize(int unit,float size){this.size=size;}}',
 'android/graphics/Color.java': 'package android.graphics;public class Color {public static final int TRANSPARENT=0;}',
 'android/graphics/drawable/Drawable.java': 'package android.graphics.drawable;public class Drawable {}',
 'android/graphics/drawable/ColorDrawable.java': 'package android.graphics.drawable;public class ColorDrawable extends Drawable {public ColorDrawable(int c){}}',
 'android/graphics/drawable/GradientDrawable.java': 'package android.graphics.drawable;public class GradientDrawable extends Drawable {public void setColor(int c){}public void setCornerRadius(float r){}public void setStroke(int w,int c){}}',
 'android/graphics/drawable/LayerDrawable.java': 'package android.graphics.drawable;public class LayerDrawable extends Drawable {public LayerDrawable(Drawable[] d){}}',
 'org/tv/douyin/patch/TvTheme.java': 'package org.tv.douyin.patch;public class TvTheme {public static int px(android.app.Activity a,int n){return n;}}',
 'org/tv/douyin/patch/NativeActions.java': 'package org.tv.douyin.patch;public class NativeActions {public static android.view.View currentContentRoot(android.app.Activity a){return a.nativeRoot;}public static String selectedSection(android.app.Activity a){return a.section;}}',
 'org/tv/douyin/patch/NavViewport.java': 'package org.tv.douyin.patch;public class NavViewport {public static final int CONTENT_ID=0x7f0a0776;public static boolean animationsEnabled(){return true;}}',
 'org/tv/douyin/patch/CommentActions.java': '''package org.tv.douyin.patch;import android.app.*;import android.view.*;import java.util.*;
public class CommentActions {
 public enum Result {DISPATCHED,UNAVAILABLE}public static int opens,closes,expands,retries,more;public static String key="video1";public static boolean available=true,autoplayComment;public static Session current,next;
 public static class State {public boolean available,canOpen;public String key;public State(){available=CommentActions.available;canOpen=available;key=CommentActions.key;}}
 public static class Entry {public String id,parentId="",author="",text="";public int kind=1,index;public Entry(String id,int i){this.id=id;index=i;}}
 public static class Session {public Dialog dialog=new Dialog();public View root,list;public String videoKey="video1",title="评论 20";public List<Entry> entries=new ArrayList<>();public boolean loading,hasMore,error;}
 public static State read(View root){return new State();}public static Result open(View root,State expected){opens++;current=next;autoplayComment=true;return Result.DISPATCHED;}public static Session session(Activity a){return current!=null&&current.dialog.showing?current:null;}
 public static Result close(Session s){closes++;autoplayComment=false;s.dialog.showing=false;if(current==s)current=null;return Result.DISPATCHED;}public static Result expandReplies(Session s,Entry e){expands++;return Result.DISPATCHED;}public static Result retry(Session s){retries++;s.loading=true;return Result.DISPATCHED;}public static Result requestMore(Session s){more++;s.loading=true;return Result.DISPATCHED;}
 public static void reset(){opens=closes=expands=retries=more=0;key="video1";available=true;autoplayComment=false;current=next=null;}
}''',
 'CommentDrawerTest.java': '''import android.app.*;import android.view.*;import android.widget.*;import android.content.*;import android.os.*;import android.graphics.drawable.*;import org.tv.douyin.patch.*;import java.util.*;
public class CommentDrawerTest {
 public static class Holder {public View itemView;Holder(View v){itemView=v;}}public static class Recycler extends ViewGroup {public Map<Integer,Holder> holders=new HashMap<>();public int scrolled=-1;public Object findViewHolderForAdapterPosition(int i){return holders.get(i);}public void scrollToPosition(int i){scrolled=i;}}
 static Activity a;static ViewGroup root;static Recycler list;static CommentActions.Session session;static CommentDrawer drawer;static int closed,priorKeys;static DialogInterface.OnKeyListener prior;static Object dismiss;
 static void setup(boolean immediate){CommentActions.reset();SystemClock.time=0;closed=priorKeys=0;a=new Activity();root=new ViewGroup();a.content=root;a.nativeRoot=root;a.window.decor.add(root);root.px=960;root.py=540;list=new Recycler();ViewGroup dialogRoot=new ViewGroup();TextView title=new TextView();title.id=0x7f0a1623;dialogRoot.add(title);dialogRoot.add(list);session=new CommentActions.Session();session.root=dialogRoot;session.list=list;session.dialog.window.decor.add(dialogRoot);session.dialog.window.decor.setPadding(8,9,10,11);session.dialog.window.decor.background=new Drawable();prior=(d,c,e)->{priorKeys++;return true;};session.dialog.setOnKeyListener(prior);dismiss=session.dialog.dismissListener;
 for(int i=0;i<5;i++){session.entries.add(new CommentActions.Entry("c"+i,3+i));ViewGroup row=new ViewGroup();TextView body=new TextView();body.id=0x7f0a0428;row.add(body);list.add(row);list.holders.put(3+i,new Holder(row));}CommentActions.next=immediate?session:null;drawer=new CommentDrawer(a,()->closed++);}
 static void yes(boolean ok,String message){if(!ok)throw new AssertionError(message);}static void down(int code){session.dialog.dispatch(new KeyEvent(0,code));}static void up(int code){session.dialog.dispatch(new KeyEvent(1,code));}
 static void open(){yes(drawer.open(root,CommentActions.read(root)),"native open accepted");}
 public static void main(String[] args){
  setup(true);open();yes(CommentActions.opens==1&&drawer.isOpen(),"one original click and drawer state");WindowManager.LayoutParams p=session.dialog.window.attrs;yes(p.width==620&&p.height==1080&&p.gravity==(Gravity.RIGHT|Gravity.TOP)&&p.x==0&&p.y==0&&p.dimAmount==0&&(p.flags&2)==0,"right window geometry and dim");
  yes(Math.abs(root.sx-root.sy)<.00001&&Math.abs(root.width*root.sx-1300)<.1&&root.ty>=0&&root.ty+root.height*root.sy<=1080.1,"video fits left without crop");yes(session.dialog.dismissListener==dismiss&&session.dialog.listener()!=prior,"native dismiss untouched and key listener adapted");yes(CommentActions.expands==0&&CommentActions.retries==0&&CommentActions.more==0,"open does not interact with comments");
  yes(list.children.get(0).background!=null,"focus original first row");yes(((TextView)((ViewGroup)list.children.get(0)).children.get(0)).size==28,"native body text readable");
  down(19);yes(CommentActions.more==0,"up boundary safe");up(19);down(22);up(22);yes(list.scrolled==7&&list.children.get(4).background!=null,"right pages through original external adapter positions");
  session.hasMore=true;down(20);down(20);up(20);yes(CommentActions.more==1,"bottom original load more guarded while loading");
  down(23);session.dialog.dispatch(new KeyEvent(0,23,1));up(23);yes(CommentActions.expands==1,"only first OK expands original reply control");
  session.error=true;down(23);up(23);yes(CommentActions.retries==1,"explicit error retry");
  session.dialog.dispatch(new KeyEvent(0,24));yes(priorKeys==1,"unowned system key delegates previous listener");
  int mutations=session.dialog.window.mutations;drawer.refresh();drawer.refresh();yes(session.dialog.window.mutations==mutations,"stable refresh does not relayout window");
  down(4);yes(!drawer.isOpen()&&CommentActions.closes==1&&!CommentActions.autoplayComment&&closed==1,"back uses native close and clears autoplay comment bit");yes(drawer.key(new KeyEvent(0,4,1))&&drawer.key(new KeyEvent(1,4)),"closing repeat/up consumed");
  yes(root.sx==1&&root.sy==1&&root.px==960&&root.py==540&&root.tx==0&&root.ty==0,"exact video transform restoration");yes(session.dialog.listener()==prior&&session.dialog.window.attrs.width==900&&session.dialog.window.decor.padding[0]==8,"listener and window restoration");yes(list.children.get(4).background==null&&((TextView)((ViewGroup)list.children.get(0)).children.get(0)).size==38,"native row visual restoration");
  setup(true);open();yes(drawer.key(new KeyEvent(100L,0,4,0))&&!drawer.isOpen(),"closing DOWN owns original timestamp");
  yes(drawer.key(new KeyEvent(100L,0,4,0))&&drawer.key(new KeyEvent(100L,0,4,2)),"redispatched original DOWN and held repeat remain consumed");
  yes(!drawer.key(new KeyEvent(200L,0,4,0))&&!drawer.key(new KeyEvent(200L,1,4,0)),"lost closing UP cannot swallow a fresh Back press/release");
  setup(true);open();drawer.key(new KeyEvent(300L,0,82,0));yes(!drawer.key(new KeyEvent(301L,1,82,0)),"unrelated UP is not stolen");yes(drawer.key(new KeyEvent(300L,1,82,0)),"matching closing UP still belongs to drawer after unrelated UP");
  setup(true);open();drawer.key(new KeyEvent(400L,0,KeyEvent.KEYCODE_TV_CONTENTS_MENU,0));yes(!drawer.key(new KeyEvent(500L,0,KeyEvent.KEYCODE_TV_CONTENTS_MENU,0)),"TV menu alias also releases stale missing-UP ownership");
  setup(true);open();CommentActions.key="video2";drawer.refresh();yes(!drawer.isOpen()&&CommentActions.closes==1,"video switch closes old comments");
  setup(true);open();down(KeyEvent.KEYCODE_TV_CONTENTS_MENU);yes(!drawer.isOpen()&&drawer.key(new KeyEvent(1,KeyEvent.KEYCODE_TV_CONTENTS_MENU)),"TV menu alias closes dialog and consumes UP");
  setup(true);open();down(KeyEvent.KEYCODE_ESCAPE);yes(!drawer.isOpen()&&drawer.key(new KeyEvent(0,KeyEvent.KEYCODE_ESCAPE,1))&&drawer.key(new KeyEvent(1,KeyEvent.KEYCODE_ESCAPE)),"Escape closes and retains paired repeats/UP");
  setup(true);open();a.section="我的";drawer.refresh();yes(!drawer.isOpen()&&CommentActions.closes==1,"profile navigation closes comments");
  setup(true);open();session.dialog.showing=false;drawer.refresh();yes(!drawer.isOpen()&&closed==1&&root.sx==1,"native dismiss restores viewport");
  setup(false);open();yes(drawer.isOpen()&&root.sx==1,"pending open blocks playback without moving video");SystemClock.time=2501;a.window.decor.drain();yes(!drawer.isOpen()&&closed==1&&CommentActions.closes==0,"bounded wait preserves unrelated login outcome");
  setup(false);open();CommentActions.current=session;a.window.decor.drain();yes(drawer.isOpen()&&session.dialog.window.attrs.width==620,"late native dialog adapted");session.dialog.window.attrs.width=800;session.dialog.window.decor.drain();yes(session.dialog.window.attrs.width==620,"late native onResume window assignment corrected");drawer.close();
  setup(true);open();DialogInterface.OnKeyListener newer=(d,c,e)->false;session.dialog.setOnKeyListener(newer);drawer.close();yes(session.dialog.listener()==newer,"new listener owner preserved on close");
  setup(true);open();drawer.finishViewport();yes(root.sx<1,"viewport handoff cannot disturb an open drawer");ViewPropertyAnimator.defer=true;drawer.close();root.sx=.83f;root.sy=.83f;drawer.finishViewport();yes(root.sx==1&&root.sy==1&&root.px==960,"outgoing half-animation baseline completed before handoff");root.sx=.7f;for(Runnable end:ViewPropertyAnimator.endings)end.run();yes(root.sx==.7f,"stale outgoing completion cannot overwrite next viewport");ViewPropertyAnimator.endings.clear();ViewPropertyAnimator.defer=false;
  setup(true);open();down(22);up(22);yes(list.children.get(4).background!=null,"selection before reply rebind");session.entries.add(0,new CommentActions.Entry("new",2));drawer.refresh();yes(list.children.get(4).background!=null,"selection retained by comment identity");drawer.release();
  setup(false);open();drawer.release();a.window.decor.drain();yes(!drawer.isOpen()&&a.window.decor.queue.isEmpty(),"release cancels pending poll");
  setup(true);open();drawer.release();yes(!drawer.isOpen()&&closed==0&&CommentActions.closes==1&&root.sx==1,"lifecycle release closes and restores without user-close callback");session.dialog.window.decor.drain();list.drain();yes(closed==0&&!drawer.open(root,CommentActions.read(root)),"released drawer never reopens from stale callbacks");
  setup(false);open();drawer.release();yes(closed==0,"pending release also must not restore user UI");
  setup(true);CommentActions.available=false;yes(!drawer.open(root,CommentActions.read(root))&&CommentActions.opens==0,"unavailable content never clicked");
  System.out.println("PASS: native drawer window, listener ownership, row focus, external adapter indices, key repeats/up, reply/retry, bounded native open, video/section dismissal, transform restoration");
 }
}'''
}
with tempfile.TemporaryDirectory(prefix='comment-drawer-check-') as tmp:
    temp=Path(tmp)
    for relative, source in fixtures.items():
        target=temp/'src'/relative
        target.parent.mkdir(parents=True,exist_ok=True)
        target.write_text(source)
    classes=temp/'classes';classes.mkdir()
    prod=project/'src/org/tv/douyin/patch'
    subprocess.run([str(java/'javac'),'--release','8','-d',str(classes),str(prod/'CommentDrawer.java'),str(prod/'RightViewport.java'),*map(str,(temp/'src').rglob('*.java'))],check=True)
    subprocess.run([str(java/'java'),'-cp',str(classes),'CommentDrawerTest'],check=True)
