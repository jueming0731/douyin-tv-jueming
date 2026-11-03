#!/usr/bin/env python3
"""Offline native Follow contract + original-listener routing regression checks (v5).

The follow skylight smali patch must stay idempotent and keep calling the public static
FollowContent.onNativeCollapsed(Object) facade, which is a no-op in v5 (the 关注 avatar strip is
drawn by FullscreenHud). FollowActions keeps reading and clicking the native live rooms.
Fixtures only: no device, no network, no full application run.
"""
from pathlib import Path
import subprocess
import tempfile
import re

project = Path(__file__).resolve().parents[1]
root = project.parents[1]
java = root / 'work/toolchains/jdk-17.0.21+9/Contents/Home/bin'
source = project / 'src/org/tv/douyin/patch/FollowActions.java'

with tempfile.TemporaryDirectory(prefix='follow-check-') as tmp:
    temp = Path(tmp)
    native = root / 'work/carplay-tv-patch'
    stage = temp / 'stage'
    second = temp / 'second'
    for input_root, output in [(native, stage), (stage, second)]:
        subprocess.run(['python3', str(project/'patch-follow.py'), '--root', str(input_root), '--out', str(output)], check=True, capture_output=True)
    rel = Path('smali_classes4/f/b/a/a/a/d/i/f.smali')
    original = (native/rel).read_text()
    patched = (stage/rel).read_text()
    assert patched == (second/rel).read_text(), 'Patch is not idempotent'
    methods = lambda text: dict(re.findall(r'(^\.method[^\n]+)\n(.*?)^\.end method', text, re.M|re.S))
    old, new = methods(original), methods(patched)
    allowed = {'.method public final p(Z)V', '.method public final o()V', '.method public final q(Z)V', '.method public b(Landroid/view/View;Landroid/os/Bundle;)V'}
    assert old.keys() == new.keys()
    for name in old:
        if name not in allowed:
            assert old[name] == new[name], 'Unexpected native method change: '+name
    pnew = new['.method public final p(Z)V']
    marker = '    :cond_2\n    iput-boolean p1, p0, Lf/b/a/a/a/d/i/f;->I:Z'
    strip_hook = lambda value: re.sub(r'    # TV_FOLLOW_CONTENT_RESTORE\n    invoke-static \{p0\}, Lorg/tv/douyin/patch/FollowContent;->onNativeCollapsed\(Ljava/lang/Object;\)V\n', '', value)
    assert strip_hook(pnew[pnew.index(marker):]) == strip_hook(old['.method public final p(Z)V'][old['.method public final p(Z)V'].index(marker):])
    assert '->setNeedIntercept(Z)V' in pnew and '->setSkyLightAnimating(Z)V' in pnew
    hook = 'invoke-static {p0}, Lorg/tv/douyin/patch/FollowContent;->onNativeCollapsed(Ljava/lang/Object;)V'
    assert hook in pnew and hook in new['.method public final o()V'], 'Skylight collapse must keep calling the v5 facade'
    assert '->setTranslationY(F)V' in pnew and '->cancel()V' in pnew and '0x8d' not in pnew

    fixtures = {
        'android/view/ViewParent.java': 'package android.view; public interface ViewParent { ViewParent getParent(); }',
        'android/view/View.java': '''package android.view; import java.util.*; public class View implements ViewParent {
            public static final int VISIBLE=0,INVISIBLE=4,IMPORTANT_FOR_ACCESSIBILITY_NO=2; public boolean attached=true,enabled=true,listener=true; public int visibility=0,clicks,width=1920,height=1080; public ViewParent parent;
            public float sx=1,sy=1,tx,ty,px,py;public android.graphics.drawable.Drawable background;public ViewGroup.LayoutParams params;
            public Map<Integer,View> ids=new HashMap<>(); public List<Runnable> queue=new ArrayList<>();
            public boolean isAttachedToWindow(){return attached;} public boolean isEnabled(){return enabled;} public int getVisibility(){return visibility;}
            public boolean hasOnClickListeners(){return listener;} public boolean performClick(){clicks++; return true;} public ViewParent getParent(){return parent;}
            public View findViewById(int id){return ids.get(id);} public void postOnAnimation(Runnable r){queue.add(r);} public void drain(){List<Runnable> copy=new ArrayList<>(queue);queue.clear();for(Runnable r:copy)r.run();}
            public int getWidth(){return width;}public int getHeight(){return height;}public void setVisibility(int v){visibility=v;}
            public float getScaleX(){return sx;}public float getScaleY(){return sy;}public float getTranslationX(){return tx;}public float getTranslationY(){return ty;}public float getPivotX(){return px;}public float getPivotY(){return py;}
            public void setScaleX(float v){sx=v;}public void setScaleY(float v){sy=v;}public void setTranslationX(float v){tx=v;}public void setTranslationY(float v){ty=v;}public void setPivotX(float v){px=v;}public void setPivotY(float v){py=v;}
            public android.graphics.drawable.Drawable getBackground(){return background;}public void setBackground(android.graphics.drawable.Drawable v){background=v;}public void setFocusable(boolean v){}public void setImportantForAccessibility(int v){}
            public ViewGroup.LayoutParams getLayoutParams(){return params;}public void setLayoutParams(ViewGroup.LayoutParams v){params=v;}
        }''',
        'android/view/ViewGroup.java': 'package android.view; public class ViewGroup extends View { public java.util.List<View> children=new java.util.ArrayList<>();public static class LayoutParams {public LayoutParams(int w,int h){}}public void addView(View v,LayoutParams p){children.add(v);v.params=p;v.parent=this;}public void removeView(View v){children.remove(v);v.parent=null;} }',
        'android/view/Gravity.java': 'package android.view;public class Gravity {public static final int CENTER=1,TOP=2;}',
        'android/view/KeyEvent.java': 'package android.view;public class KeyEvent {public static final int ACTION_DOWN=0,ACTION_UP=1,KEYCODE_BACK=4,KEYCODE_MENU=82,KEYCODE_DPAD_UP=19,KEYCODE_DPAD_DOWN=20,KEYCODE_DPAD_LEFT=21,KEYCODE_DPAD_RIGHT=22,KEYCODE_DPAD_CENTER=23,KEYCODE_ENTER=66;int a,c,r;public KeyEvent(int a,int c){this(a,c,0);}public KeyEvent(int a,int c,int r){this.a=a;this.c=c;this.r=r;}public int getAction(){return a;}public int getKeyCode(){return c;}public int getRepeatCount(){return r;}}',
        'android/widget/FrameLayout.java': 'package android.widget;public class FrameLayout extends android.view.ViewGroup {public static class LayoutParams extends android.view.ViewGroup.LayoutParams {public int topMargin;public LayoutParams(int w,int h,int gravity){super(w,h);}}}',
        'android/widget/TextView.java': 'package android.widget; public class TextView extends android.view.View { public CharSequence text; public CharSequence getText(){return text;}public void setGravity(int v){} }',
        'android/graphics/drawable/Drawable.java': 'package android.graphics.drawable;public class Drawable {}',
        'android/graphics/drawable/GradientDrawable.java': 'package android.graphics.drawable;public class GradientDrawable extends Drawable {public void setColor(int v){}public void setCornerRadius(float v){}public void setStroke(int w,int c){}}',
        'android/graphics/drawable/LayerDrawable.java': 'package android.graphics.drawable;public class LayerDrawable extends Drawable {public LayerDrawable(Drawable[] v){}}',
        'android/app/Activity.java': 'package android.app; public class Activity {public Object j; public boolean home=true,finishing=false; public boolean isFinishing(){return finishing;} }',
        'org/tv/douyin/patch/NativeActions.java': 'package org.tv.douyin.patch; public class NativeActions {public static boolean isHomeForeground(android.app.Activity a){return a.home;} }',
        'org/tv/douyin/patch/TvTheme.java': 'package org.tv.douyin.patch;public class TvTheme {public static int TEXT=0xffffffff,MUTED=0xff999999;public static int px(android.app.Activity a,int v){return v;}public static android.widget.TextView text(android.app.Activity a,String t,int size,int color){android.widget.TextView v=new android.widget.TextView();v.text=t;return v;}}',
        'f/b/a/a/a/a/r/e.java': 'package f.b.a.a.a.a.r; public class e {public Object p; public java.util.List<Object> w=new java.util.ArrayList<>();}',
        'f/b/a/a/a/d/q/m.java': 'package f.b.a.a.a.d.q; public class m {public Object w;public android.view.View view;public android.view.View getView(){return view;}}',
        'f/b/a/a/a/d/i/f.java': 'package f.b.a.a.a.d.i; public class f {public Object g,j;public android.view.View n,p;}',
        'f/b/a/a/a/d/p/d/b.java': 'package f.b.a.a.a.d.p.d; public class b {public Object a,d;}',
        'FollowActionsTest.java': '''import java.util.*; import android.view.*; import android.widget.*; import android.app.*; import org.tv.douyin.patch.FollowActions;import org.tv.douyin.patch.FollowContent;
public class FollowActionsTest {
 public static class Menu {public Object Q;} public static class Placeholder {public Object m;} public static class Panel {public Object m0;}
 public static class Manager {public List<Object> g=new ArrayList<>();} public static class Pager {public int current=0;public int getCurrentItem(){return current;}}
 public static class Owner {public String getNickName(){return "original owner";}} public static class Room {public long id;Room(long id){this.id=id;}public long getRoomId(){return id;} public Owner getOwner(){return new Owner();}}
 public static class Row {public Room c;Row(long id){c=new Room(id);}} public static class Rail {public Object O;public List<Row> Q=new ArrayList<>();}
 public static class Recycler extends View {public Map<Integer,Object> holders=new HashMap<>();public int scrolled=-1; public Object findViewHolderForAdapterPosition(int i){return holders.get(i);}public void scrollToPosition(int i){scrolled=i;}}
 static Activity a;static View root;static Recycler rv;static Rail rail;static Pager pager;static f.b.a.a.a.d.q.m follow;static f.b.a.a.a.d.i.f component;
 static void setup(){a=new Activity();Menu menu=new Menu();a.j=menu;Placeholder placeholder=new Placeholder();menu.Q=placeholder;f.b.a.a.a.a.r.e change=new f.b.a.a.a.a.r.e();placeholder.m=change;pager=new Pager();change.p=pager;follow=new f.b.a.a.a.d.q.m();change.w.add(follow);root=new View();follow.view=root;Panel panel=new Panel();follow.w=panel;Manager manager=new Manager();panel.m0=manager;component=new f.b.a.a.a.d.i.f();manager.g.add(component);component.g=root;component.n=new View();component.n.height=340;component.n.parent=root;component.n.visibility=View.INVISIBLE;component.p=new View();component.p.parent=root;rail=new Rail();component.j=rail;rv=new Recycler();rv.parent=component.n;rv.visibility=View.INVISIBLE;rail.O=rv;rail.Q.add(new Row(10));rail.Q.add(new Row(20));}
 static View bind(int at,long id){f.b.a.a.a.d.p.d.b holder=new f.b.a.a.a.d.p.d.b();View v=new View();v.parent=rv;holder.a=v;holder.d=new Room(id);TextView text=new TextView();text.text="native label";v.ids.put(0x7f0a0d12,text);rv.holders.put(at,holder);return v;}
 static void yes(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  setup();View bound=bind(0,10);List<FollowActions.Item> items=FollowActions.items(a);yes(items.size()==2,"all native rooms including offscreen");yes(items.get(0).title.equals("native label"),"original bound label");yes(items.get(1).title.equals("original owner"),"native nickname offscreen");yes(FollowActions.click(a,items.get(0).key)&&bound.clicks==1,"hidden ancestor original listener");
  String second=items.get(1).key;yes(FollowActions.click(a,second)&&rv.scrolled==1,"original scroll for unbound room");View later=bind(1,20);rv.drain();yes(later.clicks==1,"bind then original click");
  setup();String key=FollowActions.items(a).get(1).key;FollowActions.click(a,key);View stale=bind(1,20);a.home=false;rv.drain();yes(stale.clicks==0,"page switch cancels deferred click");
  setup();key=FollowActions.items(a).get(1).key;FollowActions.click(a,key);stale=bind(1,20);View newRoot=new View();follow.view=newRoot;component.g=newRoot;rv.parent=newRoot;rv.drain();yes(stale.clicks==0&&!FollowActions.click(a,key),"root replacement cancels old selection");
  setup();key=FollowActions.items(a).get(1).key;FollowActions.click(a,key);stale=bind(1,20);rail.Q.remove(1);rv.drain();yes(stale.clicks==0,"removed room cancels");
  setup();key=FollowActions.items(a).get(0).key;View wrong=bind(0,99);FollowActions.click(a,key);rv.drain();rv.drain();yes(wrong.clicks==0&&rv.queue.isEmpty(),"recycled holder room mismatch and bounded retry");
  setup();bound=bind(0,10);bound.attached=false;key=FollowActions.items(a).get(0).key;FollowActions.click(a,key);rv.drain();rv.drain();yes(bound.clicks==0,"detached target rejected");
  setup();pager.current=1;yes(FollowActions.items(a).isEmpty(),"current native tab required");
  setup();rail.Q.add(new Row(10));yes(FollowActions.items(a).size()==2,"duplicate stable room keys removed");
  // v5: the smali-facing facade is a static no-op; native collapse never re-opens or moves the rail.
  setup();bound=bind(0,10);component.n.visibility=View.INVISIBLE;component.p.ty=0;FollowContent.onNativeCollapsed(component);FollowContent.onNativeCollapsed(null);
  yes(component.n.visibility==View.INVISIBLE&&component.p.ty==0&&component.p.sx==1&&bound.background==null&&bound.clicks==0,"facade leaves native rail, video and rooms untouched");
  try{java.lang.reflect.Method m=FollowContent.class.getMethod("onNativeCollapsed",Object.class);yes(java.lang.reflect.Modifier.isStatic(m.getModifiers())&&m.getReturnType()==void.class,"public static (Ljava/lang/Object;)V hook target");}catch(NoSuchMethodException e){throw new AssertionError("hook target missing",e);}
  yes(FollowContent.class.getConstructors().length==0,"facade has no UI instance");
  System.out.println("PASS: Follow native rooms, hidden original clicks, offscreen binding, stale-page/root/data guards, bounded retries, duplicate keys");
  System.out.println("PASS: v5 FollowContent facade is a static no-op hook target");
 }
}'''
    }
    for path, content in fixtures.items():
        dest = temp/'java'/path
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(content)
    classes = temp/'classes'
    classes.mkdir()
    subprocess.run([str(java/'javac'), '--release', '8', '-d', str(classes), str(source), str(source.with_name('FollowContent.java')), *map(str, (temp/'java').rglob('*.java'))], check=True)
    subprocess.run([str(java/'java'), '-cp', str(classes), 'FollowActionsTest'], check=True)
    print('PASS: skylight patch idempotence, untouched native data callbacks, original false ViewModel tail, no 141dp animation')
