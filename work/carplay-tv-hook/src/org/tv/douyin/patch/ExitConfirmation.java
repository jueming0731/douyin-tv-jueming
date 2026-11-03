package org.tv.douyin.patch;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Map;

/** Explicit two-choice exit confirmation. It never exits without an affirmative first OK/click. */
public final class ExitConfirmation {
    public interface Actions { void onConfirm(); void onCancel(); }
    private final Activity activity;
    private final Actions actions;
    private final Map<Integer,Long> consumed=new HashMap<>();
    private Dialog dialog;
    private final TextView[] buttons=new TextView[2];
    private int selected;
    private boolean resolving,released;

    public ExitConfirmation(Activity activity,Actions actions){this.activity=activity;this.actions=actions;}
    public boolean isShowing(){return dialog!=null&&dialog.isShowing();}
    public void show(){
        if(released||activity==null||activity.isFinishing()||isShowing())return;
        if(dialog==null)build();selected=0;resolving=false;consumed.clear();
        dialog.show();Window window=dialog.getWindow();
        if(window!=null){window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));WindowManager.LayoutParams attrs=window.getAttributes();attrs.width=px(560);attrs.height=WindowManager.LayoutParams.WRAP_CONTENT;attrs.gravity=Gravity.CENTER;attrs.dimAmount=.32f;attrs.flags|=WindowManager.LayoutParams.FLAG_DIM_BEHIND;window.setAttributes(attrs);}
        focus(0);
    }
    private void build(){
        dialog=new Dialog(activity);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);dialog.setCancelable(false);dialog.setCanceledOnTouchOutside(false);
        LinearLayout card=new LinearLayout(activity);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(px(30),px(28),px(30),px(24));card.setBackground(TvTheme.surface(activity,0xe6191c23,20,false));
        TextView title=TvTheme.text(activity,"退出抖音？",32,TvTheme.TEXT);title.setGravity(Gravity.CENTER);card.addView(title,new LinearLayout.LayoutParams(-1,px(46)));
        TextView detail=TvTheme.text(activity,"取消后回到当前页面",22,TvTheme.MUTED);detail.setGravity(Gravity.CENTER);card.addView(detail,new LinearLayout.LayoutParams(-1,px(36)));
        LinearLayout row=new LinearLayout(activity);row.setOrientation(LinearLayout.HORIZONTAL);LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(-1,px(58));rowParams.topMargin=px(20);card.addView(row,rowParams);
        for(int i=0;i<buttons.length;i++){
            final int choice=i;TextView button=TvTheme.text(activity,i==0?"取消":"退出",26,TvTheme.TEXT);button.setGravity(Gravity.CENTER);button.setFocusable(true);button.setFocusableInTouchMode(true);button.setClickable(true);
            button.setOnClickListener(view->resolve(choice==1));button.setOnFocusChangeListener((view,focused)->{if(focused){selected=choice;paint();}});
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-1,1);if(i==0)params.rightMargin=px(12);buttons[i]=button;row.addView(button,params);
        }
        dialog.setContentView(card);
        // Dialog's own listener runs before its Window/content key dispatch and generic modal helpers.
        dialog.setOnKeyListener((owner,code,event)->key(event));
        dialog.setOnDismissListener(owner->{if(!resolving&&!released&&actions!=null)actions.onCancel();});
    }
    /** Call even while hidden to swallow the key-up/repeats belonging to the closing action. */
    public boolean key(KeyEvent event){
        if(event==null)return false;int code=event.getKeyCode();if(!owned(code))return false;
        Long downTime=consumed.get(code);
        if(event.getAction()==KeyEvent.ACTION_UP){boolean closing=downTime!=null&&downTime.longValue()==event.getDownTime();if(closing)consumed.remove(code);return closing||isShowing();}
        if(!isShowing()){
            if(event.getAction()!=KeyEvent.ACTION_DOWN||downTime==null)return false;
            if(downTime.longValue()==event.getDownTime()||event.getRepeatCount()>0)return true;
            // A Dialog can lose its closing UP when the Window disappears. A fresh press belongs
            // to the current screen, even if the old gesture's key-up never reached this listener.
            consumed.remove(code);return false;
        }
        if(event.getAction()==KeyEvent.ACTION_DOWN)consumed.put(code,event.getDownTime());
        if(event.getAction()!=KeyEvent.ACTION_DOWN||event.getRepeatCount()!=0)return true;
        if(code==KeyEvent.KEYCODE_DPAD_LEFT)focus(0);
        else if(code==KeyEvent.KEYCODE_DPAD_RIGHT)focus(1);
        else if(code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER)buttons[selected].performClick();
        else if(code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_ESCAPE||menu(code))resolve(false);
        // Vertical directions stay inside this horizontal pair; none fall through to video/navigation.
        return true;
    }
    private static boolean menu(int code){return code==KeyEvent.KEYCODE_MENU||code==KeyEvent.KEYCODE_TV_CONTENTS_MENU||code==KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU;}
    private static boolean owned(int code){return code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_ESCAPE||menu(code)||code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN||code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT||code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER;}
    private void focus(int choice){selected=choice;paint();if(buttons[choice]!=null)buttons[choice].requestFocus();}
    private void paint(){for(int i=0;i<buttons.length;i++)if(buttons[i]!=null){buttons[i].setBackground(TvTheme.surface(activity,i==selected?0x22ffffff:0x0affffff,10,i==selected));buttons[i].setTextColor(i==selected?TvTheme.TEXT:0xffb7bdc8);}}
    private void resolve(boolean confirm){
        if(released||resolving||!isShowing())return;resolving=true;dialog.dismiss();
        if(actions!=null){if(confirm)actions.onConfirm();else actions.onCancel();}
    }
    public void release(){released=true;resolving=true;if(dialog!=null){dialog.setOnKeyListener(null);dialog.setOnDismissListener(null);dialog.dismiss();dialog=null;}consumed.clear();}
    private int px(int value){return TvTheme.px(activity,value);}
}
