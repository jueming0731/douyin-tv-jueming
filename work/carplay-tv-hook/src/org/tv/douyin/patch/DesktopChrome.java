package org.tv.douyin.patch;

import android.app.Activity;
import android.graphics.Rect;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.*;

/** Narrow full-height dock: adjacent primary/secondary columns and a proportional native viewport. */
public final class DesktopChrome {
    private final Activity activity;
    private final NavigationController navigation;
    private final FrameLayout host;
    private final LinearLayout panel,primaryRows,secondaryRows,secondaryColumn;
    private final ScrollView primaryScroll,secondaryScroll;
    private final NavViewport viewport;
    private final LinearLayout account;
    private final View avatar;
    private final TextView accountLabel,exitButton;
    private final Map<String,LinearLayout> primaryButtons=new LinkedHashMap<>(),secondaryButtons=new LinkedHashMap<>();
    private final Map<View,Float> originalAlpha=new WeakHashMap<>();
    private final Map<View,Integer> originalHeights=new WeakHashMap<>();
    private final Map<View,Integer> painted=new WeakHashMap<>();
    private String structure="",lastFocus="";
    private boolean blocked,shown,presented,released;
    private int generation;
    private long lastAccountAt=-1000;
    private boolean accountBound;
    public DesktopChrome(Activity a,FrameLayout host,NavigationController n){this(a,host,n,null);}
    public DesktopChrome(Activity a,FrameLayout host,NavigationController n,Runnable menu){
        activity=a;this.host=host;navigation=n;viewport=new NavViewport(a,host);
        panel=new LinearLayout(a);panel.setOrientation(LinearLayout.HORIZONTAL);panel.setBackgroundColor(0xcc171a21);panel.setContentDescription("左侧展开导航");panel.setClipChildren(false);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dockWidth(),-1,Gravity.LEFT);host.addView(panel,lp);panel.setVisibility(View.GONE);
        LinearLayout primary=new LinearLayout(a);primary.setOrientation(LinearLayout.VERTICAL);panel.addView(primary,new LinearLayout.LayoutParams(px(180),-1));
        TextView brand=TvTheme.text(a,"抖音 TV",24,0xffb4b7be);brand.setGravity(Gravity.CENTER_VERTICAL);brand.setPadding(px(24),0,0,0);primary.addView(brand,new LinearLayout.LayoutParams(-1,px(76)));
        account=new LinearLayout(a);account.setOrientation(LinearLayout.VERTICAL);account.setGravity(Gravity.CENTER);account.setClickable(true);account.setOnClickListener(v->navigation.chooseAccount());
        FrameLayout avatarFrame=new FrameLayout(a);avatarFrame.addView(TvTheme.icon(a,"account_circle",64),new FrameLayout.LayoutParams(-1,-1));
        View nativeAvatar=NativeAccount.createAvatarView(a);avatar=nativeAvatar;
        if(avatar!=null)avatarFrame.addView(avatar,new FrameLayout.LayoutParams(-1,-1));account.addView(avatarFrame,new LinearLayout.LayoutParams(px(64),px(64)));
        accountLabel=TvTheme.text(a,"点击登录",21,TvTheme.MUTED);accountLabel.setSingleLine(true);accountLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);accountLabel.setGravity(Gravity.CENTER);accountLabel.setPadding(px(10),px(6),px(10),0);account.addView(accountLabel,new LinearLayout.LayoutParams(-1,px(38)));
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,px(132));ap.leftMargin=px(10);ap.rightMargin=px(10);primary.addView(account,ap);
        primaryScroll=scroll();primaryRows=rows();primaryScroll.addView(primaryRows);primary.addView(primaryScroll,new LinearLayout.LayoutParams(-1,0,1));
        exitButton=TvTheme.text(a,"退出应用",22,TvTheme.MUTED);exitButton.setGravity(Gravity.CENTER);exitButton.setContentDescription("退出应用");exitButton.setClickable(true);exitButton.setOnClickListener(v->navigation.chooseExit());
        LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(-1,px(54));ep.leftMargin=px(10);ep.rightMargin=px(10);primary.addView(exitButton,ep);
        TextView hint=TvTheme.text(a,"返回收起",18,TvTheme.MUTED);hint.setGravity(Gravity.CENTER);primary.addView(hint,new LinearLayout.LayoutParams(-1,px(66)));
        View divider=new View(a);divider.setBackgroundColor(0x22ffffff);panel.addView(divider,new LinearLayout.LayoutParams(px(1),-1));
        secondaryColumn=new LinearLayout(a);secondaryColumn.setOrientation(LinearLayout.VERTICAL);secondaryColumn.setPadding(px(6),px(208),px(8),px(32));secondaryColumn.setBackgroundColor(0x191f2530);panel.addView(secondaryColumn,new LinearLayout.LayoutParams(0,-1,1));
        secondaryScroll=scroll();secondaryRows=rows();secondaryScroll.addView(secondaryRows);secondaryColumn.addView(secondaryScroll,new LinearLayout.LayoutParams(-1,-1));
        refresh();
    }
    private ScrollView scroll(){ScrollView scroll=new ScrollView(activity);scroll.setFocusable(false);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);return scroll;}
    private LinearLayout rows(){LinearLayout rows=new LinearLayout(activity);rows.setOrientation(LinearLayout.VERTICAL);rows.setPadding(px(6),px(12),px(6),px(12));return rows;}
    private int px(int value){return TvTheme.px(activity,value);}
    /** Both columns together occupy 17.9 percent at the 1920 reference viewport. */
    public int dockWidth(){return px(344);}
    public int headerHeight(){return 0;}
    public void show(){if(released)return;boolean opening=!shown;shown=true;if(opening)refresh();refreshVisibility(true);}
    public void hide(){if(released)return;shown=false;refreshVisibility(true);}
    public void hideImmediately(){if(released)return;shown=false;refreshVisibility(false);viewport.hideImmediately();}
    public boolean isShown(){return shown&&!blocked&&!released;}
    public void state(boolean fullscreen,boolean blocked){if(released||this.blocked==blocked)return;this.blocked=blocked;refreshVisibility(false);}
    private void refreshVisibility(boolean animate){
        boolean next=isShown();if(next==presented)return;presented=next;
        int token=++generation;panel.animate().cancel();
        if(next){
            viewport.show(dockWidth(),animate);panel.setVisibility(View.VISIBLE);
            if(animate&&NavViewport.animationsEnabled()){panel.setAlpha(0f);panel.setTranslationX(-px(20));panel.animate().alpha(1f).translationX(0f).setDuration(NavViewport.DURATION_MS).setInterpolator(new DecelerateInterpolator()).withEndAction(null).start();}
            else{panel.setAlpha(1f);panel.setTranslationX(0f);}
        }else{
            viewport.hide(animate);
            if(animate&&NavViewport.animationsEnabled()&&panel.isAttachedToWindow())panel.animate().alpha(0f).translationX(-px(20)).setDuration(NavViewport.DURATION_MS).withEndAction(()->{if(token==generation&&!isShown())panel.setVisibility(View.GONE);}).start();
            else{panel.setVisibility(View.GONE);panel.setAlpha(0f);panel.setTranslationX(0f);}
        }
    }
    private LinearLayout button(String label,boolean child){
        LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(px(child?8:12),0,px(4),0);row.setContentDescription((child?"二级栏目 ":"一级栏目 ")+label);row.setClickable(true);row.setOnClickListener(view->{navigation.choose(label,!child);refresh();});
        if(!child){TextView icon=TvTheme.icon(activity,icon(label),34);row.addView(icon,new LinearLayout.LayoutParams(px(40),px(42)));}
        TextView text=TvTheme.text(activity,label,child?27:29,TvTheme.MUTED);text.setSingleLine(true);text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setPadding(px(child?8:8),0,0,0);row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,px(78));lp.topMargin=px(10);(child?secondaryRows:primaryRows).addView(row,lp);return row;
    }
    private static String icon(String label){if("首页".equals(label))return "home";if("直播".equals(label))return "sensors";if("发现".equals(label))return "explore";if("搜索".equals(label))return "search";return "person_outline";}
    public void refresh(){
        if(released)return;
        viewport.refresh();
        navigation.refreshPendingEntry();
        hideOriginal(activity.findViewById(NavigationController.SIDEBAR_ID));hideStrip(activity.findViewById(NavigationController.TABS_ID));hideStrip(NativeActions.currentSubTabStrip(activity));
        // Native suppression and late-content geometry remain live while playback owns focus.
        // Row inventories and paints are only needed once navigation is active or being shown.
        if(!isShown()&&!navigation.isActive())return;
        long now=android.os.SystemClock.uptimeMillis();
        if(!accountBound||(isShown()&&now-lastAccountAt>=1000)){
            NativeAccount.State user=NativeAccount.read(activity);NativeAccount.bindAvatar(avatar,user,px(64));
            String userLabel=user.loggedIn?(user.nickname.isEmpty()?"我的账号":user.nickname):"点击登录";
            if(!userLabel.contentEquals(accountLabel.getText()))accountLabel.setText(userLabel);
            account.setContentDescription(user.loggedIn?"用户头像，进入我的":"用户头像，点击登录");
            accountBound=true;lastAccountAt=now;
        }
        int accountState=navigation.isAccountFocused()?2:0;
        if(!Integer.valueOf(accountState).equals(painted.get(account))){painted.put(account,accountState);account.setBackground(TvTheme.surface(activity,accountState==2?0x1cffffff:0x00ffffff,12,accountState==2));account.setActivated(accountState==2);}
        int exitState=navigation.isExitFocused()?2:0;
        if(!Integer.valueOf(exitState).equals(painted.get(exitButton))){painted.put(exitButton,exitState);exitButton.setBackground(TvTheme.surface(activity,exitState==2?0x1cffffff:0x00ffffff,12,exitState==2));exitButton.setActivated(exitState==2);exitButton.setTextColor(exitState==2?TvTheme.TEXT:TvTheme.MUTED);}
        List<String> sections=navigation.sections(),tabs=navigation.tabs();String expanded=navigation.expandedSection();
        String next=sections.toString()+"|"+expanded+"|"+tabs;
        if(!next.equals(structure)){
            structure=next;lastFocus="";primaryRows.removeAllViews();secondaryRows.removeAllViews();primaryButtons.clear();secondaryButtons.clear();painted.clear();
            for(String label:sections)primaryButtons.put(label,button(label,false));
            for(String label:tabs)secondaryButtons.put(label,button(label,true));
            secondaryColumn.setPadding(px(6),px(208+Math.max(0,sections.indexOf(expanded))*88),px(8),px(32));
            // Reserve a stable narrow dock even when the current native page has no children.
            secondaryColumn.setVisibility(tabs.isEmpty()?View.INVISIBLE:View.VISIBLE);
        }
        paint(primaryButtons,navigation.isActive()&&navigation.isPrimary());paint(secondaryButtons,navigation.isActive()&&!navigation.isPrimary());
        String focus=navigation.level()+":"+navigation.focusedLabel();
        if(navigation.isActive()&&!focus.equals(lastFocus)){
            lastFocus=focus;View target=(navigation.isPrimary()?primaryButtons:secondaryButtons).get(navigation.focusedLabel());
            if(target!=null)target.post(()->{if(target.getParent()!=null){Rect rect=new Rect(-px(4),-px(6),target.getWidth()+px(4),target.getHeight()+px(6));target.requestRectangleOnScreen(rect,true);}});
        }
    }
    private void paint(Map<String,LinearLayout> values,boolean focusedZone){for(Map.Entry<String,LinearLayout> entry:values.entrySet()){
        boolean focus=focusedZone&&entry.getKey().equals(navigation.focusedLabel()),selected=navigation.selected(entry.getKey());int state=focus?2:selected?1:0;
        if(Integer.valueOf(state).equals(painted.get(entry.getValue())))continue;painted.put(entry.getValue(),state);
        LinearLayout row=entry.getValue();row.setBackground(TvTheme.surface(activity,focus?0x1cffffff:0x00ffffff,12,focus));row.setSelected(selected);row.setActivated(focus);
        for(int i=0;i<row.getChildCount();i++)if(row.getChildAt(i) instanceof TextView)((TextView)row.getChildAt(i)).setTextColor(selected?TvTheme.ACCENT:focus?TvTheme.TEXT:0xffc4c7ce);
    }}
    private void hideOriginal(View original){if(original==null)return;float alpha=original.getAlpha();if(!originalAlpha.containsKey(original)||alpha!=0f)originalAlpha.put(original,alpha);if(alpha!=0f)original.setAlpha(0f);}
    private void hideStrip(View strip){
        hideOriginal(strip);if(strip==null||strip.getLayoutParams()==null)return;
        ViewGroup.LayoutParams lp=strip.getLayoutParams();if(!originalHeights.containsKey(strip)||lp.height!=0)originalHeights.put(strip,lp.height);
        if(lp.height!=0){lp.height=0;strip.setLayoutParams(lp);}
    }
    public void release(){if(released)return;released=true;generation++;panel.animate().cancel();viewport.release();NativeAccount.releaseAvatar(avatar);for(Map.Entry<View,Float> entry:originalAlpha.entrySet())if(entry.getKey().getAlpha()==0f)entry.getKey().setAlpha(entry.getValue());originalAlpha.clear();
        for(Map.Entry<View,Integer> entry:originalHeights.entrySet()){ViewGroup.LayoutParams lp=entry.getKey().getLayoutParams();if(lp!=null&&lp.height==0){lp.height=entry.getValue();entry.getKey().setLayoutParams(lp);}}originalHeights.clear();host.removeView(panel);}
}
