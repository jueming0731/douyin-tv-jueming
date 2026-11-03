#!/usr/bin/env python3
"""Native-like Dialog regression checks for explicit TV exit confirmation."""
from pathlib import Path
import ast
import subprocess
import tempfile

project=Path(__file__).resolve().parents[1]
java=project.parents[1]/'work/toolchains/jdk-17.0.21+9/Contents/Home/bin'
# Reuse only fixture source literals; do not execute the drawer test or its commands.
tree=ast.parse((project/'tests/check-comment-drawer.py').read_text())
fixtures=next(ast.literal_eval(node.value) for node in tree.body if isinstance(node,ast.Assign) and any(isinstance(target,ast.Name) and target.id=='fixtures' for target in node.targets))
fixtures.pop('CommentDrawerTest.java')
fixtures['android/content/DialogInterface.java']='package android.content;public interface DialogInterface {interface OnKeyListener {boolean onKey(DialogInterface dialog,int code,android.view.KeyEvent event);}interface OnDismissListener {void onDismiss(DialogInterface dialog);}}'
fixtures['android/app/Dialog.java']='''package android.app;import android.content.DialogInterface;import android.view.*;public class Dialog implements DialogInterface {private OnKeyListener mOnKeyListener;public OnDismissListener onDismiss;public boolean showing;public Window window=new Window();public boolean cancelable,outside;public Dialog(){}public Dialog(Activity a){}public Window getWindow(){return window;}public boolean isShowing(){return showing;}public void show(){showing=true;}public void dismiss(){boolean was=showing;showing=false;if(was&&onDismiss!=null)onDismiss.onDismiss(this);}public void setOnKeyListener(OnKeyListener l){mOnKeyListener=l;}public void setOnDismissListener(OnDismissListener l){onDismiss=l;}public void setCancelable(boolean v){cancelable=v;}public void setCanceledOnTouchOutside(boolean v){outside=v;}public void requestWindowFeature(int f){}public void setContentView(View v){window.decor.add(v);}public boolean dispatch(KeyEvent e){return mOnKeyListener!=null&&mOnKeyListener.onKey(this,e.getKeyCode(),e);}}'''
fixtures['android/view/View.java']=fixtures['android/view/View.java'].replace('public class View implements ViewParent {','''public class View implements ViewParent {public interface OnClickListener {void onClick(View v);}public interface OnFocusChangeListener {void onFocusChange(View v,boolean focused);}public OnClickListener click;public OnFocusChangeListener focus;
public void setFocusable(boolean v){}public void setFocusableInTouchMode(boolean v){}public void setClickable(boolean v){}public void setOnClickListener(OnClickListener l){click=l;}public void setOnFocusChangeListener(OnFocusChangeListener l){focus=l;}public void requestFocus(){if(focus!=null)focus.onFocusChange(this,true);}public boolean performClick(){if(click==null)return false;click.onClick(this);return true;}
''')
fixtures['android/view/Gravity.java']=fixtures['android/view/Gravity.java'].replace('RIGHT=5,TOP=48','RIGHT=5,TOP=48,CENTER=17')
fixtures['android/view/Window.java']=fixtures['android/view/Window.java'].replace('public class Window {','public class Window {public static final int FEATURE_NO_TITLE=1;')
fixtures['android/view/WindowManager.java']=fixtures['android/view/WindowManager.java'].replace('FLAG_DIM_BEHIND=2','FLAG_DIM_BEHIND=2,WRAP_CONTENT=-2')
fixtures['android/widget/LinearLayout.java']='''package android.widget;public class LinearLayout extends android.view.ViewGroup {public static final int VERTICAL=1,HORIZONTAL=0;public LinearLayout(android.app.Activity a){}public void setOrientation(int v){}public static class LayoutParams {public int topMargin,rightMargin;public LayoutParams(int w,int h){}public LayoutParams(int w,int h,float weight){}}public void addView(android.view.View v,LayoutParams p){add(v);}}'''
fixtures['android/widget/TextView.java']=fixtures['android/widget/TextView.java'].replace('public float size=38;','public float size=38;public String text;public void setGravity(int v){}public void setTextColor(int v){}')
fixtures['org/tv/douyin/patch/TvTheme.java']='''package org.tv.douyin.patch;public class TvTheme {public static final int TEXT=0xffffffff,MUTED=0xff999999;public static int px(android.app.Activity a,int n){return n;}public static android.widget.TextView text(android.app.Activity a,String text,int size,int color){android.widget.TextView v=new android.widget.TextView();v.text=text;v.size=size;return v;}public static android.graphics.drawable.Drawable surface(android.app.Activity a,int color,int radius,boolean focus){return new android.graphics.drawable.Drawable();}}'''
fixtures['ExitConfirmationTest.java']='''import android.app.*;import android.view.*;import org.tv.douyin.patch.*;import java.lang.reflect.*;
public class ExitConfirmationTest {
 static int confirm,cancel;static Activity a;static ExitConfirmation exit;
 static void setup(){confirm=cancel=0;a=new Activity();exit=new ExitConfirmation(a,new ExitConfirmation.Actions(){public void onConfirm(){confirm++;}public void onCancel(){cancel++;}});}
 static Dialog dialog()throws Exception{Field f=ExitConfirmation.class.getDeclaredField("dialog");f.setAccessible(true);return (Dialog)f.get(exit);}static void yes(boolean b,String m){if(!b)throw new AssertionError(m);}static boolean down(int code)throws Exception{return dialog().dispatch(new KeyEvent(0,code));}static boolean up(int code)throws Exception{return exit.key(new KeyEvent(1,code));}
 public static void main(String[] args)throws Exception{
  setup();exit.show();yes(exit.isShowing()&&confirm==0&&cancel==0,"show has no action");yes(dialog().window.attrs.width==560&&dialog().window.attrs.gravity==Gravity.CENTER&&!dialog().cancelable&&!dialog().outside,"compact centered explicit dialog");
  yes(up(4)&&exit.isShowing()&&cancel==0,"opening Back UP cannot dismiss");yes(dialog().dispatch(new KeyEvent(0,4,1))&&exit.isShowing(),"held opening Back cannot dismiss");up(4);yes(!down(24),"volume remains system-owned");
  down(23);yes(confirm==0&&cancel==1&&!exit.isShowing(),"default choice cancels");yes(exit.key(new KeyEvent(0,23,1))&&up(23),"closing OK repeat and UP consumed");yes(cancel==1,"cancel called once");
  exit.show();down(22);up(22);yes(dialog().dispatch(new KeyEvent(0,23,1))&&exit.isShowing()&&confirm==0,"repeated OK cannot confirm");down(23);yes(confirm==1&&cancel==1&&!exit.isShowing(),"fresh OK on explicit Exit confirms only once");yes(up(23),"confirm keyup swallowed");
  exit.show();down(22);up(22);down(4);yes(cancel==2&&confirm==1&&!exit.isShowing(),"Back cancels at Exit focus");yes(exit.key(new KeyEvent(0,4,1))&&up(4)&&cancel==2,"Back repeats/up do not reopen or duplicate");
  exit.show();down(19);up(19);down(20);up(20);down(23);yes(cancel==3&&confirm==1,"vertical navigation stays on default Cancel");up(23);
  exit.show();down(22);up(22);down(21);up(21);down(23);yes(cancel==4&&confirm==1,"left selects Cancel");up(23);
  exit.show();down(82);yes(cancel==5&&!exit.isShowing(),"menu cancels");yes(up(82),"menu UP consumed");
  exit.show();down(KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU);yes(cancel==6&&!exit.isShowing()&&up(KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU),"TV menu alias cancels and consumes UP");
  exit.show();down(KeyEvent.KEYCODE_ESCAPE);yes(cancel==7&&!exit.isShowing()&&exit.key(new KeyEvent(0,KeyEvent.KEYCODE_ESCAPE,1))&&up(KeyEvent.KEYCODE_ESCAPE),"Escape cancels and consumes repeats/UP");
  exit.show();dialog().dismiss();yes(cancel==8,"external dismiss cancels exactly once");
  exit.show();exit.release();yes(!exit.isShowing()&&confirm==1&&cancel==8,"release has no user action");exit.show();yes(!exit.isShowing(),"released owner cannot reopen");
  setup();a.finishing=true;exit.show();yes(!exit.isShowing()&&confirm==0&&cancel==0,"finishing Activity cannot show");
  System.out.println("PASS: default cancel, first-open Back UP, held keys, explicit confirm, left/right focus, vertical containment, Back/Menu cancel, listener priority, volume passthrough, release");
 }
}'''
with tempfile.TemporaryDirectory(prefix='exit-confirmation-check-') as tmp:
    temp=Path(tmp)
    for relative,source in fixtures.items():
        path=temp/'src'/relative;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(source)
    classes=temp/'classes';classes.mkdir()
    subprocess.run([str(java/'javac'),'--release','8','-d',str(classes),str(project/'src/org/tv/douyin/patch/ExitConfirmation.java'),*map(str,(temp/'src').rglob('*.java'))],check=True)
    subprocess.run([str(java/'java'),'-cp',str(classes),'ExitConfirmationTest'],check=True)
