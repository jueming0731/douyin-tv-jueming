package org.tv.douyin.patch;

import android.app.Activity;
import android.graphics.Rect;
import android.util.Log;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Native section/tab commands. Uses the shipped tab controller, including its login/interception path. */
public final class NativeActions {
    public static final int SIDEBAR_ID=0x7f0a0777,TABS_ID=0x7f0a02f2;
    private static final String STRIP_CLASS="com.ss.android.ugc.aweme.common.widget.CarplayTabLayout";
    private static final String MAIN_CLASS="com.ss.android.ugc.aweme.carplay.main.CarPlayMainActivity";
    private static final String MENU_CLASS="com.ss.android.ugc.aweme.carplay.main.CarplayMenuFragment";
    private static final String LIVE_DRAWER_CLASS="f.a.a.a.s.f",LIVE_PAGE_CLASS="f.a.a.a.f.f1";
    private static final String DISCOVER_CLASS="f.b.a.a.a.w.d.e",DISCOVER_ADAPTER_CLASS="f.b.a.a.a.w.d.u.b",DISCOVER_STRIP_CLASS="com.bytedance.dux.tabs.DuxTabLayout";
    private static final int DISCOVER_TABS_ID=0x7f0a0521,DISCOVER_PAGER_ID=0x7f0a0522;
    private static final String LIVE_ADAPTER_CLASS="f.a.a.a.f.j1",LIVE_STRIP_CLASS="com.bytedance.android.live.iotdux.tabs.DuxTabLayout";
    private static final String[] SECTIONS={"首页","直播","发现","搜索","我的"};
    private static final int[] SECTION_IDS={0x7f0a1987,0x7f0a198b,0x7f0a1985,0x7f0a1990,0x7f0a198d};
    private static final int[] SECTION_TYPES={1,8,7,5,0};
    private NativeActions(){}

    /** Exact native host identity; independent player/login Activities retain their own routing. */
    public static boolean isMainActivity(Activity activity){return activity!=null&&isClass(activity.getClass(),MAIN_CLASS);}
    /** Reads the original j.V model; never infer a selected section from our remote focus or a cached click. */
    public static String selectedSection(Activity activity){
        if(activity==null)return "";
        if(isMainActivity(activity)){
            int type=sectionType(nativeMenu(activity));
            for(int index=0;index<SECTION_TYPES.length;index++)if(SECTION_TYPES[index]==type)return SECTIONS[index];
            return "";
        }
        for(int index=0;index<SECTION_IDS.length;index++){View view=activity.findViewById(SECTION_IDS[index]);if(view!=null&&view.isSelected())return SECTIONS[index];}
        return "";
    }
    public static boolean isSectionSelected(Activity activity,String title){
        if("登录".equals(title)||"账号".equals(title))title="我的";
        return title!=null&&!title.isEmpty()&&title.equals(selectedSection(activity));
    }
    /** Requires both the native section model and the original k() current-content predicate. */
    public static boolean isHomeForeground(Activity activity){
        if(!isMainActivity(activity))return false;
        Object menu=nativeMenu(activity);if(sectionType(menu)!=1)return false;
        try{return menu.getClass().getField("Q").get(menu)!=null&&Boolean.TRUE.equals(activity.getClass().getMethod("k").invoke(activity));}
        catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }
    private static Object nativeMenu(Activity activity){
        if(!isMainActivity(activity))return null;
        try{Object menu=activity.getClass().getField("j").get(activity);return menu!=null&&isClass(menu.getClass(),MENU_CLASS)?menu:null;}
        catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static int sectionType(Object menu){
        if(menu==null)return Integer.MIN_VALUE;
        try{Object type=menu.getClass().getField("V").get(menu);return type instanceof Number?((Number)type).intValue():Integer.MIN_VALUE;}
        catch(ReflectiveOperationException|RuntimeException unavailable){return Integer.MIN_VALUE;}
    }
    private static View sectionTarget(Activity activity,int index){
        if(!isMainActivity(activity))return activity.findViewById(SECTION_IDS[index]);
        Object menu=nativeMenu(activity);if(menu==null)return null;
        try{Object raw=menu.getClass().getField("S").get(menu);Object view=raw instanceof SparseArray?((SparseArray<?>)raw).get(SECTION_TYPES[index]):null;return view instanceof View?(View)view:null;}
        catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }

    public static final class Tab {
        public final String key,title;
        public final int index;
        public final boolean selected;
        Tab(String key,String title,int index,boolean selected){this.key=key;this.title=title;this.index=index;this.selected=selected;}
    }
    /** Current primary page's actual secondary model, retaining original indices and selection policy. */
    public static List<Tab> availableTabs(Activity activity){
        if(isMainActivity(activity)&&"直播".equals(selectedSection(activity)))return liveTabs(activity);
        if(isMainActivity(activity)&&"发现".equals(selectedSection(activity)))return discoverTabs(activity);
        // v5: 我的 is our own grid page (ProfilePage/GridPage); the native profile tabs are not driven.
        if(isMainActivity(activity)&&!isHomeForeground(activity))return Collections.emptyList();
        View strip=tabStrip(activity);if(strip==null)return Collections.emptyList();
        try{
            Object raw=strip.getClass().getField("u0").get(strip);
            if(!(raw instanceof List))return Collections.emptyList();
            int selected=selectedIndex(strip);
            ArrayList<Tab> result=new ArrayList<>();List<?> items=(List<?>)raw;
            for(int index=0;index<items.size();index++){
                Object item=items.get(index);if(item==null)continue;
                Object key=item.getClass().getMethod("getTabDef").invoke(item);
                Object title=item.getClass().getMethod("getTabTitle").invoke(item);
                if(!(key instanceof String)||((String)key).isEmpty()||!(title instanceof String)||((String)title).isEmpty())continue;
                if(hiddenTabTitle((String)title))continue;
                result.add(new Tab((String)key,(String)title,index,selected==index));
            }
            return Collections.unmodifiableList(result);
        }catch(ReflectiveOperationException|RuntimeException error){log("tab inventory unavailable");return Collections.emptyList();}
    }
    /**
     * True means the command reached the original z(tabDef) selection API, not that authentication succeeded.
     * The original controller may open login or retain the current page. No pager index is forced here.
     */
    public static boolean selectTab(Activity activity,String keyOrTitle){
        if(keyOrTitle==null||activity==null||activity.isFinishing())return false;
        Tab chosen=find(availableTabs(activity),keyOrTitle);if(chosen==null)return false;
        if(chosen.key.startsWith("live:"))return selectLiveTab(activity,chosen);
        if(chosen.key.startsWith("discover:"))return selectDiscoverTab(activity,chosen);
        View strip=tabStrip(activity);if(strip==null)return false;
        try{strip.getClass().getMethod("z",String.class).invoke(strip,chosen.key);log("tab command="+chosen.key);return true;}
        catch(ReflectiveOperationException|RuntimeException error){log("tab command unavailable");return false;}
    }
    public static String selectedTabKey(Activity activity){for(Tab tab:availableTabs(activity))if(tab.selected)return tab.key;return "";}
    public static boolean isTabSelected(Activity activity,String keyOrTitle){Tab tab=find(availableTabs(activity),keyOrTitle);return tab!=null&&tab.selected;}
    /** Stable original sidebar IDs remain valid when its visuals are deliberately replaced or fullscreen-hidden. */
    public static boolean selectSection(Activity activity,String title){
        if(activity==null||title==null||activity.isFinishing())return false;
        if(title.equals("登录")||title.equals("账号"))title="我的";
        for(int index=0;index<SECTIONS.length;index++)if(SECTIONS[index].equals(title)){
            View target=sectionTarget(activity,index);
            while(target!=null){
                if(target.isEnabled()&&target.hasOnClickListeners())return target.performClick();
                if(target.getId()==SIDEBAR_ID)break;
                ViewParent parent=target.getParent();target=parent instanceof View?(View)parent:null;
            }
            return false;
        }
        return false;
    }
    public static boolean section(Activity activity,String title){return selectSection(activity,title);}
    public static List<String> availableSections(Activity activity){
        if(activity==null)return Collections.emptyList();ArrayList<String> result=new ArrayList<>();
        for(int index=0;index<SECTIONS.length;index++)if(!"搜索".equals(SECTIONS[index])&&sectionTarget(activity,index)!=null)result.add(SECTIONS[index]);
        return Collections.unmodifiableList(result);
    }
    /** Presentation filtering must not mutate u0 or renumber the original pager's indices. */
    private static boolean hiddenTabTitle(String title){return "免费看剧".equals(title);}
    /** Original current strip for visual replacement; keep its native model/listeners and lifecycle intact. */
    public static View currentSubTabStrip(Activity activity){
        if(isMainActivity(activity)&&"直播".equals(selectedSection(activity)))return liveStrip(livePage(activity));
        if(isMainActivity(activity)&&"发现".equals(selectedSection(activity)))return discoverStrip(discoverPage(activity));
        return !isMainActivity(activity)||isHomeForeground(activity)?tabStrip(activity):null;
    }
    /** Only the selected native child may supply remote content targets; retained neighbours are excluded. */
    public static View currentContentRoot(Activity activity){
        if(activity==null||activity.isFinishing()||!isMainActivity(activity))return null;
        try{
            Object menu=nativeMenu(activity),page=field(menu,"Q");int type=sectionType(menu);
            if(type==1&&isHomeForeground(activity)){
                Object child=field(page,"m");
                if(child!=null&&isClass(child.getClass(),"f.b.a.a.a.a.r.e"))return listedChildRoot(field(child,"w"),field(child,"p"));
                return fragmentRoot(child);
            }
            if(type==7){
                page=discoverPage(activity);Object adapter=field(page,"n");View pager=discoverView(page,DISCOVER_PAGER_ID);
                if(adapter==null||!isClass(adapter.getClass(),DISCOVER_ADAPTER_CLASS)||pager==null||pager.getClass().getMethod("getAdapter").invoke(pager)!=adapter)return null;
                return listedChildRoot(field(adapter,"b"),pager);
            }
            if(type==8){
                Object drawer=page;if(drawer==null||!isClass(drawer.getClass(),LIVE_DRAWER_CLASS))return null;
                page=field(drawer,"K");if(page==null)return null;
                if(!isClass(page.getClass(),LIVE_PAGE_CLASS))return fragmentRoot(page);
                Object pager=field(page,"n"),adapter=field(page,"t");
                if(pager==null||adapter==null||!isClass(adapter.getClass(),LIVE_ADAPTER_CLASS)||pager.getClass().getMethod("getAdapter").invoke(pager)!=adapter)return null;
                Object raw=field(adapter,"a"),cache=field(adapter,"b");if(!(raw instanceof List)||!(cache instanceof Map))return null;
                int index=((Number)pager.getClass().getMethod("getCurrentItem").invoke(pager)).intValue();List<?> items=(List<?>)raw;
                if(index<0||index>=items.size())return null;Object id=field(items.get(index),"a");
                if(!(id instanceof Number))return null;
                return childRoot(((Map<?,?>)cache).get(((Number)id).longValue()),pager);
            }
            return type==0?ProfileActions.currentContentRoot(activity):null;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static View listedChildRoot(Object raw,Object pager)throws ReflectiveOperationException{
        if(!(raw instanceof List)||pager==null)return null;
        int index=((Number)pager.getClass().getMethod("getCurrentItem").invoke(pager)).intValue();List<?> pages=(List<?>)raw;
        return index>=0&&index<pages.size()?childRoot(pages.get(index),pager):null;
    }
    private static View childRoot(Object fragment,Object pager)throws ReflectiveOperationException{
        View root=fragmentRoot(fragment);return root!=null&&pager instanceof View&&(root==pager||descendant(root,(View)pager))?root:null;
    }
    private static View fragmentRoot(Object fragment)throws ReflectiveOperationException{
        if(fragment==null)return null;Object root=fragment.getClass().getMethod("getView").invoke(fragment);
        return root instanceof View&&((View)root).isAttachedToWindow()&&isCurrent((View)root)?(View)root:null;
    }
    private static Object field(Object object,String name)throws ReflectiveOperationException{return object==null?null:object.getClass().getField(name).get(object);}
    /** Discover is a different Dux implementation from Live; use its current original fragment only. */
    private static Object discoverPage(Activity activity){
        Object menu=nativeMenu(activity);if(sectionType(menu)!=7)return null;
        try{Object page=menu.getClass().getField("Q").get(menu);return page!=null&&isClass(page.getClass(),DISCOVER_CLASS)?page:null;}
        catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static View discoverView(Object page,int id){
        if(page==null)return null;
        try{Object root=page.getClass().getMethod("getView").invoke(page);return root instanceof View?((View)root).findViewById(id):null;}
        catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static View discoverStrip(Object page){View strip=discoverView(page,DISCOVER_TABS_ID);return strip!=null&&isClass(strip.getClass(),DISCOVER_STRIP_CLASS)&&isCurrent(strip)?strip:null;}
    private static List<Tab> discoverTabs(Activity activity){
        Object page=discoverPage(activity);View strip=discoverStrip(page);if(strip==null)return Collections.emptyList();
        try{
            Object adapter=page.getClass().getField("n").get(page);if(adapter==null||!isClass(adapter.getClass(),DISCOVER_ADAPTER_CLASS))return Collections.emptyList();
            View pager=discoverView(page,DISCOVER_PAGER_ID);if(pager==null||pager.getClass().getMethod("getAdapter").invoke(pager)!=adapter)return Collections.emptyList();
            Object raw=adapter.getClass().getField("a").get(adapter);if(!(raw instanceof List))return Collections.emptyList();
            int selected=((Number)pager.getClass().getMethod("getCurrentItem").invoke(pager)).intValue();
            ArrayList<Tab> result=new ArrayList<>();List<?> channels=(List<?>)raw;
            for(int index=0;index<channels.size();index++){
                Object channel=channels.get(index);if(channel==null)continue;
                Object title=adapter.getClass().getMethod("getPageTitle",int.class).invoke(adapter,index);
                if(!(title instanceof CharSequence)||title.toString().isEmpty()||hiddenTabTitle(title.toString()))continue;
                Object id=channel.getClass().getMethod("getChannelId").invoke(channel);
                String key;
                if(id instanceof String&&!((String)id).isEmpty())key="discover:"+id;
                else{Object custom=channel.getClass().getMethod("getCustomChannel").invoke(channel);key="discover:custom:"+custom+":"+index;}
                result.add(new Tab(key,title.toString(),index,selected==index));
            }
            return Collections.unmodifiableList(result);
        }catch(ReflectiveOperationException|RuntimeException unavailable){return Collections.emptyList();}
    }
    private static boolean selectDiscoverTab(Activity activity,Tab chosen){
        View strip=discoverStrip(discoverPage(activity));if(strip==null)return false;
        try{
            Object tab=strip.getClass().getMethod("i",int.class).invoke(strip,chosen.index);
            Object raw=tab==null?null:tab.getClass().getField("g").get(tab);
            if(!(raw instanceof View))return false;View target=(View)raw;
            if(!target.isEnabled()||target.getVisibility()!=View.VISIBLE||!descendant(target,strip))return false;
            // Dux TabView.performClick runs j0 or the original l(tab,true) callback chain,
            // preserving Discover's current-channel, repeat-click refresh, and pager lifecycle.
            return target.performClick();
        }catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }
    private static Object livePage(Activity activity){
        Object menu=nativeMenu(activity);if(sectionType(menu)!=8)return null;
        try{Object drawer=menu.getClass().getField("Q").get(menu);if(drawer==null||!isClass(drawer.getClass(),LIVE_DRAWER_CLASS))return null;Object page=drawer.getClass().getField("K").get(drawer);return page!=null&&isClass(page.getClass(),LIVE_PAGE_CLASS)?page:null;}
        catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static View liveStrip(Object page){
        if(page==null)return null;
        try{Object strip=page.getClass().getField("p").get(page);return strip instanceof View&&isClass(strip.getClass(),LIVE_STRIP_CLASS)&&isCurrent((View)strip)?(View)strip:null;}
        catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    private static List<Tab> liveTabs(Activity activity){
        Object page=livePage(activity);View strip=liveStrip(page);if(strip==null)return Collections.emptyList();
        try{
            Object adapter=page.getClass().getField("t").get(page);if(adapter==null||!isClass(adapter.getClass(),LIVE_ADAPTER_CLASS))return Collections.emptyList();
            Object raw=adapter.getClass().getField("a").get(adapter);if(!(raw instanceof List))return Collections.emptyList();
            Object pager=page.getClass().getField("n").get(page);
            if(pager==null||pager.getClass().getMethod("getAdapter").invoke(pager)!=adapter)return Collections.emptyList();
            int selected=((Number)pager.getClass().getMethod("getCurrentItem").invoke(pager)).intValue();
            ArrayList<Tab> result=new ArrayList<>();List<?> items=(List<?>)raw;
            for(int index=0;index<items.size();index++){
                Object item=items.get(index);if(item==null)continue;
                Object id=item.getClass().getField("a").get(item);Object title=adapter.getClass().getMethod("getPageTitle",int.class).invoke(adapter,index);
                if(!(id instanceof Number)||!(title instanceof CharSequence)||title.toString().isEmpty()||hiddenTabTitle(title.toString()))continue;
                result.add(new Tab("live:"+((Number)id).longValue(),title.toString(),index,selected==index));
            }
            return Collections.unmodifiableList(result);
        }catch(ReflectiveOperationException|RuntimeException unavailable){return Collections.emptyList();}
    }
    private static boolean selectLiveTab(Activity activity,Tab chosen){
        View strip=liveStrip(livePage(activity));if(strip==null)return false;
        try{
            Object tab=strip.getClass().getMethod("i",int.class).invoke(strip,chosen.index);
            Object raw=tab==null?null:tab.getClass().getField("g").get(tab);
            if(!(raw instanceof View))return false;View target=(View)raw;
            if(!target.isEnabled()||target.getVisibility()!=View.VISIBLE||!descendant(target,strip))return false;
            // The native TabView override invokes i0/h1 before g.a(); a direct model/pager
            // selection would omit original repeat-click refresh and login/category policy.
            return target.performClick();
        }catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }
    private static boolean descendant(View view,View root){for(ViewParent parent=view.getParent();parent instanceof View;parent=parent.getParent())if(parent==root)return true;return false;}
    private static Tab find(List<Tab> choices,String keyOrTitle){
        for(Tab tab:choices)if(tab.key.equals(keyOrTitle))return tab;
        for(Tab tab:choices)if(tab.title.equals(keyOrTitle))return tab;
        return null;
    }
    private static int selectedIndex(View strip){try{return ((Number)strip.getClass().getMethod("getSelectedTabPosition").invoke(strip)).intValue();}catch(ReflectiveOperationException|RuntimeException ignored){return -1;}}
    private static View tabStrip(Activity activity){
        if(activity==null||activity.getWindow()==null)return null;
        return findStrip(activity.findViewById(android.R.id.content));
    }
    private static View findStrip(View view){
        if(view==null||view.getVisibility()!=View.VISIBLE||"carplay-tv-overlay".equals(view.getTag()))return null;
        if(view.getId()==TABS_ID&&isStripClass(view)&&isCurrent(view))return view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=findStrip(group.getChildAt(i));if(found!=null)return found;}}
        return null;
    }
    private static boolean isStripClass(View view){return isClass(view.getClass(),STRIP_CLASS);}
    private static boolean isClass(Class<?> actual,String name){for(Class<?> type=actual;type!=null;type=type.getSuperclass())if(name.equals(type.getName()))return true;return false;}
    private static boolean isCurrent(View view){
        // Alpha zero is how LegacyChromeSuppressor replaces original visuals; it must not disable original actions.
        for(View current=view;current!=null;){if(current.getVisibility()!=View.VISIBLE)return false;ViewParent parent=current.getParent();current=parent instanceof View?(View)parent:null;}
        if(view.getWidth()>0&&view.getHeight()>0){Rect shown=new Rect();return view.getGlobalVisibleRect(shown)&&!shown.isEmpty();}
        return true;
    }
    private static void log(String message){try{Log.i("CarplayTV",message);}catch(RuntimeException ignored){}}

    /**
     * The original app's own exit (CarPlayMainActivity BACK at home → f.b.a.a.a.b.d.a(Activity),
     * "exit_douyin"): finishes, stops the speed service, releases the player and AwemeManager, then
     * ends the process — so the next launch is a cold start with a fresh recommendation feed instead
     * of the previous session's in-memory list. Pending SharedPreferences.apply() writes are flushed
     * first because the process ends synchronously. False when the native routine is unavailable.
     */
    /**
     * The native exit ends the process right after finish(), before CarPlayMainActivity.onDestroy can
     * run ColdBootAwemeManager.c() (which saves the next start's first videos on a background
     * thread). The file then keeps an older list, and every cold start replays the same, already
     * watched videos (3-day cache). Run that same save task (c$c: the not-yet-watched part of the
     * current feed) synchronously here, only when the native cache is enabled. Best effort.
     */
    static void saveColdBootCache() {
        try {
            Class<?> type = Class.forName("f.b.a.a.a.d.o.c");
            Object manager = type.getField("h").get(null);
            if (manager == null || !Boolean.TRUE.equals(type.getMethod("a").invoke(manager))) return;
            Object task = Class.forName("f.b.a.a.a.d.o.c$c").getField("f").get(null);
            task.getClass().getMethod("invoke", Object.class).invoke(task, manager);
        } catch (Throwable unavailable) {
            android.util.Log.w("CarplayTV", "cold boot cache save unavailable " + unavailable.getClass().getSimpleName());
        }
    }

    public static boolean exitApp(android.app.Activity activity) {
        if (activity == null || activity.isFinishing()) return false;
        java.lang.reflect.Method exit;
        try { exit = Class.forName("f.b.a.a.a.b.d").getMethod("a", android.app.Activity.class); }
        catch (Throwable unavailable) { return false; }
        saveColdBootCache();
        try { WatchHistory.flush(); } catch (Throwable ignored) { /* best effort */ }
        try { Class.forName("android.app.QueuedWork").getMethod("waitToFinish").invoke(null); }
        catch (Throwable unavailable) { /* writes are usually done long before; nothing else to do */ }
        try { exit.invoke(null, activity); return true; }
        catch (Throwable failed) { return activity.isFinishing(); }
    }
}
