package org.tv.douyin.patch;

import android.app.Activity;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.util.*;

/** Two adjacent focus columns backed by the current native section and child-tab models. */
public final class NavigationController {
    public static final int SIDEBAR_ID = NativeActions.SIDEBAR_ID, TABS_ID = NativeActions.TABS_ID;
    private final Activity activity;
    private final Map<Integer,Long> consumed = new HashMap<>();
    private int zone, primaryIndex, secondaryIndex;
    private Runnable changed,selectionRequested,contentRequested,accountRequested,exitRequested;
    private String pendingRightSection="";
    private long pendingRightUntil;
    private static final long CHILD_ENTRY_WAIT_MS=2500;
    public NavigationController(Activity activity) { this.activity = activity; }
    public void onChanged(Runnable listener) { changed = listener; if(listener==null)cancelPendingRight(); }
    public void onSelectionRequested(Runnable listener){selectionRequested=listener;}
    public void onContentRequested(Runnable listener){contentRequested=listener;}
    public void onAccountRequested(Runnable listener){accountRequested=listener;}
    public void onExitRequested(Runnable listener){exitRequested=listener;}
    public boolean isAccountFocused(){return zone==1&&primaryIndex==-1;}
    public void chooseAccount(){cancelPendingRight();if(accountRequested!=null)accountRequested.run();}
    public boolean isExitFocused(){return zone==1&&exitRequested!=null&&primaryIndex==sections().size();}
    public void chooseExit(){cancelPendingRight();if(exitRequested!=null)exitRequested.run();}
    private void notifyChanged() { if (changed != null) changed.run(); }
    public boolean hasSidebar() { return activity.findViewById(SIDEBAR_ID) != null; }
    public boolean isActive() { return zone != 0; }
    public boolean isSidebar() { return zone == 1; }
    public boolean isPrimary() { return zone == 1; }
    public int level() { return zone; }
    public void enterSidebar() { enterPrimary(); }
    public void enterPrimary() {
        cancelPendingRight();
        List<String> values = sections();
        zone = values.isEmpty() ? 0 : 1;
        primaryIndex = Math.max(0, values.indexOf(expandedSection()));
        notifyChanged();
    }
    public void enterTabs() {
        cancelPendingRight();
        List<NativeActions.Tab> values = orderedTabs();
        if (values.isEmpty()) { enterPrimary(); return; }
        zone = 2; secondaryIndex = 0;
        for (int i = 0; i < values.size(); i++) if (values.get(i).selected) secondaryIndex = i;
        notifyChanged();
    }
    /** Every opening anchors the primary focus to the native current section, never a previous hover. */
    public void enterNavigation() { enterPrimary(); }
    /** Restore focus only; never select a native tab merely because another layer closed. */
    public void restoreFocus(int level, String label) {
        cancelPendingRight();
        if(level==1&&"账号".equals(label)){zone=1;primaryIndex=-1;notifyChanged();return;}
        if(level==1&&"退出应用".equals(label)){zone=1;primaryIndex=sections().size();notifyChanged();return;}
        List<String> choices = level == 1 ? sections() : tabs();
        int index = choices.indexOf(label);
        if (index < 0) { enterNavigation(); return; }
        zone = level == 1 ? 1 : 2;
        if (zone == 1) primaryIndex = index; else secondaryIndex = index;
        notifyChanged();
    }
    public void exit() { cancelPendingRight(); zone = 0; notifyChanged(); }
    public List<String> sections() { return NativeActions.availableSections(activity); }
    public String expandedSection() { return NativeActions.selectedSection(activity); }
    private List<NativeActions.Tab> orderedTabs() {
        ArrayList<NativeActions.Tab> result = new ArrayList<>(NativeActions.availableTabs(activity));
        if ("首页".equals(expandedSection()) || expandedSection().isEmpty()) Collections.sort(result, (a,b) -> Integer.compare(rank(a), rank(b)));
        return result;
    }
    private int rank(NativeActions.Tab tab) {
        if ("推荐".equals(tab.title)) return 0;
        if ("关注".equals(tab.title)) return 1;
        if ("同城".equals(tab.title)) return 2;
        return 10 + tab.index;
    }
    public List<String> tabs() { ArrayList<String> result = new ArrayList<>(); for (NativeActions.Tab tab : orderedTabs()) result.add(tab.title); return result; }
    public String focusedLabel() {
        if(zone==0)return "";
        if(isAccountFocused())return "账号";
        if(isExitFocused())return "退出应用";
        List<String> choices = zone == 1 ? sections() : tabs(); int index = zone == 1 ? primaryIndex : secondaryIndex;
        return choices.isEmpty() ? "" : choices.get(Math.max(0,Math.min(index, choices.size() - 1)));
    }
    public boolean selected(String label) {
        String[] titles = {"首页","直播","发现","搜索","我的"};
        for (String title:titles) if (title.equals(label)) return NativeActions.isSectionSelected(activity,label);
        return NativeActions.isTabSelected(activity,label);
    }
    public boolean activate(String label) {
        cancelPendingRight();
        boolean primary=sections().contains(label)||"登录".equals(label)||"账号".equals(label),known=primary;
        if(!known)for(NativeActions.Tab tab:NativeActions.availableTabs(activity))if(tab.key.equals(label)||tab.title.equals(label)){known=true;break;}
        if(!known)return false;
        // Invalidate the old playback window before native listeners can synchronously start a new Play.
        boolean alreadySelected=primary?NativeActions.isSectionSelected(activity,label):NativeActions.isTabSelected(activity,label);
        if(selectionRequested!=null&&!alreadySelected)selectionRequested.run();
        boolean result=primary?NativeActions.selectSection(activity,label):NativeActions.selectTab(activity,label);
        notifyChanged(); return result;
    }
    /** Pointer activation follows the same native account/interception path as the remote. */
    public void choose(String label, boolean primary) {
        boolean sent = activate(label);
        if (!sent) return;
        if (primary) {
            if (!label.equals(expandedSection())) { exit(); return; }
            if (label.equals(expandedSection()) && !tabs().isEmpty()) enterTabs();
            else enterPrimary();
        } else if (!NativeActions.isTabSelected(activity,label)) {
            // Auth interception owns its own window/focus. Do not pretend a requested tab is selected.
            exit();
        }
        notifyChanged();
    }
    private void cancelPendingRight(){pendingRightSection="";pendingRightUntil=0;}
    private void awaitChildren(String section){
        if(zone==1&&section.equals(expandedSection())&&("首页".equals(section)||"直播".equals(section)||"发现".equals(section)||"我的".equals(section))&&tabs().isEmpty()){
            pendingRightSection=section;pendingRightUntil=SystemClock.uptimeMillis()+CHILD_ENTRY_WAIT_MS;
        }
    }
    /** Called by chrome's existing refresh; bounded intent only moves focus, never clicks native content. */
    public void refreshPendingEntry(){
        if(pendingRightSection.isEmpty())return;
        if(SystemClock.uptimeMillis()>=pendingRightUntil||zone!=1||activity.isFinishing()||!pendingRightSection.equals(expandedSection())||!pendingRightSection.equals(focusedLabel())){cancelPendingRight();return;}
        if(!tabs().isEmpty()){cancelPendingRight();enterTabs();}
    }
    public boolean key(KeyEvent event) {
        if(event==null)return false;
        int key=event.getKeyCode();
        if(event.getAction()==KeyEvent.ACTION_DOWN&&key!=KeyEvent.KEYCODE_DPAD_RIGHT)cancelPendingRight();
        Long downTime=consumed.get(key);
        if(event.getAction()==KeyEvent.ACTION_UP&&downTime!=null&&downTime.longValue()==event.getDownTime()){consumed.remove(key);return true;}
        if(!isActive()){
            if(event.getAction()!=KeyEvent.ACTION_DOWN||downTime==null)return false;
            if(downTime.longValue()==event.getDownTime()||event.getRepeatCount()>0)return true;
            consumed.remove(key);return false;
        }
        boolean arrow=key>=KeyEvent.KEYCODE_DPAD_UP&&key<=KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean confirm=key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER;
        if (!arrow&&!confirm&&key!=KeyEvent.KEYCODE_BACK) return false;
        if (event.getAction()!=KeyEvent.ACTION_DOWN) return false;
        consumed.put(key,event.getDownTime()); if (event.getRepeatCount()!=0) return true;
        if (key==KeyEvent.KEYCODE_BACK) { exit(); return true; }
        if(isExitFocused()){
            if(confirm||key==KeyEvent.KEYCODE_DPAD_RIGHT)chooseExit();
            else if(key==KeyEvent.KEYCODE_DPAD_UP){primaryIndex=Math.max(0,sections().size()-1);notifyChanged();}
            return true;
        }
        if(isAccountFocused()){
            if(confirm||key==KeyEvent.KEYCODE_DPAD_RIGHT)chooseAccount();
            else if(key==KeyEvent.KEYCODE_DPAD_DOWN){primaryIndex=0;notifyChanged();}
            return true;
        }
        if (confirm) { choose(focusedLabel(),zone==1); return true; }
        List<String> choices=zone==1?sections():tabs();
        if(choices.isEmpty()){enterNavigation();return true;}
        if(zone==1)primaryIndex=Math.min(primaryIndex,choices.size()-1);else secondaryIndex=Math.min(secondaryIndex,choices.size()-1);
        if (key==KeyEvent.KEYCODE_DPAD_LEFT) { if(zone==2)enterPrimary();return true; }
        if (key==KeyEvent.KEYCODE_DPAD_RIGHT) {
            if(zone==1) {
                String label=focusedLabel();
                // Native live tabs exist only after its section is entered. Right is explicit entry,
                // while merely moving focus up/down never sends native selection commands.
                if (!label.equals(expandedSection())) choose(label,true);
                else if (!tabs().isEmpty()) enterTabs();
                if(zone==1)awaitChildren(label);
            } else {
                String label=focusedLabel();
                // Right explicitly enters the chosen content. It never doubles as a seek/click there.
                if(!NativeActions.isTabSelected(activity,label)&&!activate(label))return true;
                if(NativeActions.isTabSelected(activity,label)){
                    exit(); if(contentRequested!=null)contentRequested.run();
                } else exit(); // Login/native interception keeps control of its own window.
            }
            return true;
        }
        int delta=key==KeyEvent.KEYCODE_DPAD_UP?-1:1;
        if(zone==1)primaryIndex=Math.max(accountRequested!=null?-1:0,Math.min(exitRequested!=null?choices.size():choices.size()-1,primaryIndex+delta));
        else secondaryIndex=Math.max(0,Math.min(choices.size()-1,secondaryIndex+delta));
        notifyChanged(); return true;
    }
}
