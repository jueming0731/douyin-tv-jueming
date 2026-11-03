package org.tv.douyin.patch;

import android.app.*;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Legacy tv6 drawer kept only for binary/source compatibility. TvControls uses PlayerBar exclusively. */
@Deprecated
public final class TvPanel {
    public interface Actions {
        int mode(); void mode(int value); int quality(); void quality(int value);
        boolean crop(); void crop(boolean value); boolean fullscreen(); void fullscreen(boolean value);
        boolean pointer(); void pointer(boolean value);
        default boolean clean(){return false;} default void clean(boolean value){}
        default boolean autoNext(){return false;} default void autoNext(boolean value){}
        default String likeLabel(){return "点赞";} default String favoriteLabel(){return "收藏";}
        default boolean canLike(){return false;} default boolean canFavorite(){return false;}
        default boolean liked(){return false;} default boolean favorited(){return false;}
        default boolean hasVideo(){return true;}
        default void like(){} default void favorite(){} default void controls(){}
        String status(); void original(); void exit();
    }
    private final Activity activity; private final Actions actions; private final Dialog dialog;
    private final ArrayList<Runnable> painters=new ArrayList<>();
    private TextView status; private View initialFocus;
    private TvPanel(Activity a,Actions actions){activity=a;this.actions=actions;dialog=new Dialog(a);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);build();}
    public static Dialog show(Activity a,Actions actions){
        TvPanel p=new TvPanel(a,actions);p.dialog.show();
        Window w=p.dialog.getWindow();if(w!=null){w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp=w.getAttributes();lp.width=p.px(660);lp.height=Math.min(p.px(960),Math.round(a.getResources().getDisplayMetrics().heightPixels*.91f));lp.gravity=Gravity.RIGHT|Gravity.CENTER_VERTICAL;lp.x=p.px(32);lp.dimAmount=.34f;w.setAttributes(lp);}
        if(p.initialFocus!=null)p.initialFocus.requestFocus();return p.dialog;
    }
    private int px(int value){return TvTheme.px(activity,value);}
    private TextView text(String value,int size,int color){return TvTheme.text(activity,value,size,color);}
    private void build(){
        LinearLayout shell=new LinearLayout(activity);shell.setOrientation(LinearLayout.VERTICAL);shell.setPadding(px(30),px(26),px(30),px(22));shell.setBackground(TvTheme.surface(activity,0xfa1b1e25,22,false));
        LinearLayout header=new LinearLayout(activity);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text("视频操作",32,TvTheme.TEXT);title.setTypeface(null,1);header.addView(title,new LinearLayout.LayoutParams(0,px(52),1));
        TextView close=button("关闭",()->dialog.dismiss());header.addView(close,new LinearLayout.LayoutParams(px(96),px(52)));shell.addView(header);
        status=text(actions.status(),20,TvTheme.MUTED);status.setLineSpacing(px(5),1);status.setPadding(0,px(10),0,px(18));shell.addView(status);
        ScrollView scroll=new ScrollView(activity);scroll.setFocusable(false);scroll.setVerticalScrollBarEnabled(true);scroll.setScrollbarFadingEnabled(false);scroll.setScrollBarSize(px(3));
        LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);scroll.addView(body);
        LinearLayout social=row(body);
        View like=tile("favorite_border",actions.likeLabel(),actions.canLike(),actions.liked(),()->{dialog.dismiss();actions.like();});
        View favorite=tile("bookmark_border",actions.favoriteLabel(),actions.canFavorite(),actions.favorited(),()->{dialog.dismiss();actions.favorite();});
        half(social,like,false);half(social,favorite,true);
        LinearLayout display=row(body);
        View clean=tile("visibility_off","清屏",actions.hasVideo(),actions.clean(),()->{actions.clean(!actions.clean());refresh();});
        View fullscreen=tile("fullscreen","全屏",actions.hasVideo(),actions.fullscreen(),()->{actions.fullscreen(!actions.fullscreen());refresh();});
        half(display,clean,false);half(display,fullscreen,true);
        if(actions.canLike())initialFocus=like;else if(actions.canFavorite())initialFocus=favorite;
        if(initialFocus==null)initialFocus=actions.hasVideo()?clean:close;
        label(body,"播放方式");choices(body,new String[]{"循环当前","自动连播"},()->actions.autoNext()?1:0,n->actions.autoNext(n==1));
        label(body,"清晰度");int[] q={0,720,1080,Integer.MAX_VALUE};choices(body,new String[]{"自动","720P","1080P","最高"},()->{for(int i=0;i<q.length;i++)if(actions.quality()==q[i])return i;return 0;},n->actions.quality(q[n]));
        label(body,"画面信息");choices(body,new String[]{"显示信息","清屏"},()->actions.clean()?1:0,n->actions.clean(n==1));
        label(body,"画面比例");choices(body,new String[]{"完整画面","铺满裁切"},()->actions.crop()?1:0,n->actions.crop(n==1));
        label(body,"推荐方向");choices(body,new String[]{"混合","横屏","竖屏"},()->actions.mode(),n->actions.mode(n));
        label(body,"辅助操作");choices(body,new String[]{"遥控导航","光标"},()->actions.pointer()?1:0,n->actions.pointer(n==1));
        shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView keys=text("方向键选择   ·   确定执行   ·   返回关闭",18,TvTheme.MUTED);keys.setPadding(0,px(16),0,px(16));shell.addView(keys);
        LinearLayout footer=new LinearLayout(activity);String[] labels={"栏目导航","播放控制","退出应用"};Runnable[] callbacks={()->{dialog.dismiss();actions.original();},()->{dialog.dismiss();actions.controls();},()->{dialog.dismiss();actions.exit();}};
        for(int i=0;i<labels.length;i++){TextView b=button(labels[i],callbacks[i]);if(i==1&&!actions.hasVideo()){b.setEnabled(false);b.setFocusable(false);b.setAlpha(.45f);}LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,px(56),1);if(i>0)lp.leftMargin=px(10);footer.addView(b,lp);}shell.addView(footer);
        dialog.setContentView(shell);dialog.setOnKeyListener((d,key,event)->{
            boolean back=key==KeyEvent.KEYCODE_BACK||key==KeyEvent.KEYCODE_ESCAPE||key==KeyEvent.KEYCODE_MENU||key==KeyEvent.KEYCODE_TV_CONTENTS_MENU||key==KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU;
            if(back){if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)dialog.dismiss();return true;}
            boolean arrow=key>=19&&key<=22,confirm=key==23||key==66;
            if(!arrow&&!confirm)return false;if(event.getAction()!=KeyEvent.ACTION_DOWN)return true;
            View focus=dialog.getCurrentFocus();if(focus==null)focus=initialFocus;
            if(arrow){int direction=key==19?View.FOCUS_UP:key==20?View.FOCUS_DOWN:key==21?View.FOCUS_LEFT:View.FOCUS_RIGHT;View next=focus==null?initialFocus:focus.focusSearch(direction);if(next!=null&&next.isEnabled())next.requestFocus();}
            else if(event.getRepeatCount()==0&&focus!=null&&focus.isEnabled()&&focus.isClickable())focus.performClick();return true;
        });
    }
    private void refresh(){status.setText(actions.status());for(Runnable painter:painters)painter.run();}
    private LinearLayout row(LinearLayout body){LinearLayout row=new LinearLayout(activity);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=px(12);body.addView(row,lp);return row;}
    private void half(LinearLayout row,View item,boolean gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,px(82),1);if(gap)lp.leftMargin=px(12);row.addView(item,lp);}
    private View tile(String iconName,String label,boolean enabled,boolean selected,Runnable action){
        LinearLayout box=new LinearLayout(activity);box.setGravity(Gravity.CENTER_VERTICAL);box.setPadding(px(20),0,px(16),0);box.setFocusable(enabled);box.setFocusableInTouchMode(enabled);box.setClickable(enabled);box.setEnabled(enabled);box.setContentDescription(label);
        box.addView(TvTheme.icon(activity,iconName,30),new LinearLayout.LayoutParams(px(38),px(38)));
        TextView text=text(label,25,enabled?TvTheme.TEXT:TvTheme.MUTED);text.setPadding(px(12),0,0,0);box.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        Runnable paint=()->{boolean active=iconName.equals("visibility_off")?actions.clean():iconName.equals("fullscreen")?actions.fullscreen():selected;box.setBackground(TvTheme.surface(activity,box.hasFocus()?0xff363c48:active?0x33ff456b:0xff242832,14,box.hasFocus()));box.setAlpha(enabled?1f:.45f);};
        painters.add(paint);box.setOnFocusChangeListener((v,f)->paint.run());if(enabled)box.setOnClickListener(v->{try{action.run();}catch(RuntimeException e){status.setText(e.getMessage()==null?"暂时无法执行":e.getMessage());}});paint.run();return box;
    }
    private void label(LinearLayout parent,String label){TextView v=text(label,22,TvTheme.MUTED);v.setPadding(0,px(14),0,px(10));parent.addView(v);}
    private interface Index{int get();}private interface Choose{void set(int value);}
    private void choices(LinearLayout parent,String[] labels,Index selected,Choose choose){LinearLayout row=new LinearLayout(activity);for(int i=0;i<labels.length;i++){final int index=i;TextView b=button(labels[i],()->{try{choose.set(index);refresh();}catch(RuntimeException e){status.setText(e.getMessage()==null?"暂时无法应用":e.getMessage());}});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,px(56),1);if(i>0)lp.leftMargin=px(10);row.addView(b,lp);
            Runnable paint=()->{boolean active=selected.get()==index;b.setSelected(active);b.setTextColor(b.hasFocus()||active?TvTheme.TEXT:TvTheme.MUTED);b.setBackground(TvTheme.surface(activity,b.hasFocus()?0xff363c48:active?0xff303441:0xff242832,10,b.hasFocus()));};painters.add(paint);b.setOnFocusChangeListener((v,f)->paint.run());paint.run();}
        parent.addView(row);
    }
    private TextView button(String label,Runnable action){TextView b=text(label,23,TvTheme.TEXT);b.setGravity(Gravity.CENTER);b.setFocusable(true);b.setFocusableInTouchMode(true);b.setClickable(true);b.setPadding(px(8),0,px(8),0);b.setBackground(TvTheme.surface(activity,0xff242832,10,false));b.setOnFocusChangeListener((v,f)->b.setBackground(TvTheme.surface(activity,f?0xff363c48:0xff242832,10,f)));b.setOnClickListener(v->action.run());return b;}
}
