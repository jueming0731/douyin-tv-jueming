package org.tv.douyin.patch;

import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.util.Log;
import java.util.*;

/** Native navigation and playback controls. Original account, feed and decoder remain authoritative. */
public final class TvControls {
    private static TvControls active;
    private static final Map<Activity,java.lang.ref.WeakReference<TvControls>> controllers=new WeakHashMap<>();
    private final Activity activity;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<View, Integer> hidden = new WeakHashMap<>();
    private final Set<Integer> consumed = new HashSet<>();
    private final NavigationController navigation;
    private boolean fullscreen, applying, pointer, closed, clean, suspended, restoreHistoryFocus;
    private float cx = .52f, cy = .45f;
    private FrameLayout overlay;
    private PlayerBar toolbar;
    private DesktopChrome chrome;
    private Cursor cursor;
    private PlaybackHud hud;
    private FollowContent followContent;
    private ProfileContentLayout profileContentLayout;
    private AuthorContent authorContent;
    private HistoryContent historyContent;
    private CommentDrawer commentDrawer;
    private ExitConfirmation exitConfirmation;
    private CommentActions.State commentTarget,commentStatus;
    private View remoteContent;
    private int commentReturnFocus;
    private String commentReturnKey="";
    private int exitReturnLevel;
    private String exitReturnLabel="";
    private boolean exitReturning;
    private long exitReturnUntil;
    private boolean enteringContentRight, commentReturning;
    private long enteringRightDownTime=-1,lastRightDownTime=-1;
    private int commentRestoreGeneration;
    private SocialActions.State menuTarget, menuStatus;
    private long lastSeekAt, switchSequence;
    private boolean interactionBlocked, menuHasVideo;
    private ViewTreeObserver.OnGlobalLayoutListener observer;

    private TvControls(Activity activity) {
        this.activity = activity;
        android.content.SharedPreferences prefs = activity.getSharedPreferences("tv_playback", 0);
        if (prefs.getInt("navigation_version", 0) < 5) prefs.edit().putBoolean("pointer", false).putInt("navigation_version", 5).apply();
        pointer = prefs.getBoolean("pointer", false);
        clean = prefs.getBoolean("clean", false);
        FeedModes.initialize(activity); PlaybackLayout.initialize(activity); QualityPolicy.init(activity); WatchHistory.init(activity);
        navigation = new NavigationController(activity);
    }
    public static void install(Activity activity) {
        InlineDualPlayer.install(activity);
        if (active != null && active.activity == activity) return;
        if (active != null) active.suspend();
        java.lang.ref.WeakReference<TvControls> reference=controllers.get(activity);TvControls existing=reference==null?null:reference.get();
        active=existing!=null&&!existing.closed?existing:new TvControls(activity);controllers.put(activity,new java.lang.ref.WeakReference<>(active));
        active.resume();
    }
    public static void release(Activity activity) {
        View root = activity.findViewById(android.R.id.content);
        PlaybackLayout.releaseRoot(root); PrivacyControls.releaseRoot(root); TransitionPolicy.releaseRoot(root);
        CompactSocialColumn.releaseRoot(root); TvTheme.releaseRoot(root);
        ModalNavigation.release(activity);
        java.lang.ref.WeakReference<TvControls> reference=controllers.remove(activity);TvControls controller=reference==null?null:reference.get();
        if(controller==null&&active!=null&&active.activity==activity)controller=active;
        if(controller!=null)controller.close();if(active!=null&&active.activity==activity)active=null;
    }
    /** The visible short-video feed pager of this Activity, or null on grids/live/other pages. */
    static View feedPager(Activity activity) {
        if (active == null || active.activity != activity || active.closed || active.suspended) return null;
        return active.findPager(active.root());
    }
    public static boolean key(Activity activity, KeyEvent event) { return active != null && active.activity == activity && active.handle(event); }
    private int px(int value) { return Math.max(1, Math.round(value * activity.getResources().getDisplayMetrics().widthPixels / 1920f)); }
    private FrameLayout root() { return activity.findViewById(android.R.id.content); }
    private void close() {
        InlineDualPlayer.release(activity);
        boolean current=active==this;closed = true; cancelCommentReturn();
        if(current){QualityPolicy.setSourceUpgradeVisible(false);MediaSourceResolver.invalidateWindow();MediaSourceResolver.cancelPendingPlay();}
        ui.removeCallbacksAndMessages(null);
        if(commentDrawer!=null)commentDrawer.release();
        if(exitConfirmation!=null)exitConfirmation.release();
        if(followContent!=null)followContent.release();
        if(authorContent!=null)authorContent.release();
        if(profileContentLayout!=null)profileContentLayout.release();
        if(historyContent!=null)historyContent.release();
        if (toolbar != null) toolbar.dismissImmediately();
        if (hud != null) hud.setVisibility(View.GONE);
        if(current)AutoAdvance.setInteractionBlocked(false);
        if (observer != null) activity.getWindow().getDecorView().getViewTreeObserver().removeOnGlobalLayoutListener(observer);
        if (chrome != null) chrome.release();
        CompactSocialColumn.releaseRoot(root()); TvTheme.releaseRoot(root());
        navigation.onChanged(null); navigation.onSelectionRequested(null); navigation.onContentRequested(null); navigation.onAccountRequested(null); navigation.onExitRequested(null); navigation.exit(); ModalNavigation.release(activity);
        restoreHidden();
        if (fullscreen || chrome != null) { guideline(.1f); activity.getWindow().getDecorView().setSystemUiVisibility(0); fullscreen = false; }
        if (overlay != null && overlay.getParent() instanceof ViewGroup) ((ViewGroup) overlay.getParent()).removeView(overlay);
        if(current)PlaybackLayout.setFullscreen(false);
    }
    /** Keep adapted background pages intact while a native child Activity is on top. */
    private void suspend(){
        suspended=true;cancelCommentReturn();ui.removeCallbacksAndMessages(null);
        QualityPolicy.setSourceUpgradeVisible(false);MediaSourceResolver.invalidateWindow();MediaSourceResolver.cancelPendingPlay();
        if(authorContent!=null)authorContent.pause();
        if(historyContent!=null){restoreHistoryFocus=restoreHistoryFocus||historyContent.hasRemoteFocus();historyContent.blur();}
        if(toolbar!=null)toolbar.dismissImmediately();if(hud!=null)hud.setVisibility(View.GONE);
        if(navigation.isActive())navigation.exit();if(chrome!=null)chrome.hideImmediately();
        ui.removeCallbacksAndMessages(null);AutoAdvance.setInteractionBlocked(false);
    }
    private void resume(){
        suspended=false;
        if(overlay==null){attach();return;}
        PlaybackLayout.setFullscreen(fullscreen);refreshContent();if(fullscreen)applyFullscreen();
        if(restoreHistoryFocus&&historyContent!=null&&HistoryContent.isShowing(activity))historyContent.focus();restoreHistoryFocus=false;
        if(observer!=null)observer.onGlobalLayout();ui.removeCallbacks(tick);ui.post(tick);
    }
    private void attach() {
        if (closed || activity.isFinishing() || root() == null) return;
        overlay = new FrameLayout(activity); overlay.setTag("carplay-tv-overlay"); overlay.setClipChildren(false);
        root().addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        followContent=new FollowContent(activity,overlay);
        profileContentLayout=new ProfileContentLayout(activity);
        authorContent=new AuthorContent(activity);
        historyContent=new HistoryContent(activity,overlay,new HistoryContent.Actions(){
            public void onReturnToNavigation(){navigation.enterNavigation();}
            public void onMessage(String value){message(value);}
            public void onPlaybackRequested(){restoreHistoryFocus=historyContent!=null&&historyContent.hasRemoteFocus();MediaSourceResolver.invalidateWindow();closeContent();}
        });
        commentDrawer=new CommentDrawer(activity,this::commentsClosed);
        exitConfirmation=new ExitConfirmation(activity,new ExitConfirmation.Actions(){
            public void onConfirm(){activity.finish();}
            public void onCancel(){exitReturning=true;exitReturnUntil=SystemClock.uptimeMillis()+1500;ui.post(restoreAfterExit);}
        });
        if (navigation.hasSidebar() && !navigation.sections().isEmpty()) { chrome = new DesktopChrome(activity, overlay, navigation, this::settings); guideline(0f); }
        toolbar = new PlayerBar(activity, new PlayerBar.Actions() {
            public void play() { tapVideo(findPager(root())); }
            public void seek(int delta) { TvControls.this.seek(delta); }
            public void seekTo(int value) { QualityPolicy.seekTo(value); }
            public boolean autoNext() { return AutoAdvance.isEnabled(activity); }
            public void autoNext(boolean enabled) { AutoAdvance.setEnabled(activity, enabled); }
            public boolean clean() { return clean; }
            public void clean(boolean enabled) { setClean(enabled); }
            public boolean fullscreen() { return fullscreen; }
            public void fullscreen(boolean enabled) { setFullscreen(enabled); }
            public void settings() { openBottom(); }
            public void interacted() { if(menuOpen())interactionChanged();else reveal(); }
            public int mode() { return FeedModes.getMode(activity); }
            public void mode(int value) { FeedModes.setMode(activity, value); }
            public int quality() { return QualityPolicy.getQuality(activity); }
            public void quality(int value) { QualityPolicy.setQuality(activity, value); if(findPager(root())!=null)QualityPolicy.applyCurrentQuality(); }
            public boolean crop() { return PlaybackLayout.isCrop(activity); }
            public void crop(boolean enabled) { PlaybackLayout.setCrop(activity, enabled); }
            public boolean dualPlayer() { return InlineDualPlayer.isEnabled(activity); }
            public void dualPlayer(boolean enabled) { InlineDualPlayer.setEnabled(activity, enabled); message(enabled?"已开启双播放器：下一条提前解码，切换无黑场":"已切回原版单播放器"); }
            public boolean pointer() { return pointer; }
            public void pointer(boolean enabled) { setPointer(enabled); }
            public boolean hasVideo() { return menuHasVideo; }
            public boolean canAuthor() { return menuStatus!=null&&menuStatus.canAuthor; }
            public void author() { openAuthor(); }
            public boolean canLike() { return menuStatus != null && menuStatus.canLike; }
            public boolean canComment() { return commentStatus!=null&&commentStatus.available&&commentStatus.canOpen; }
            public boolean canFavorite() { return menuStatus != null && menuStatus.canFavorite; }
            public boolean liked() { return menuStatus != null && menuStatus.liked; }
            public boolean favorited() { return menuStatus != null && menuStatus.favorited; }
            public void like() { dispatchSocial(true, menuTarget); }
            public void comments() { openComments(); }
            public void favorite() { dispatchSocial(false, menuTarget); }
            public void dismiss() { closeBottom(); }
            public void exit() { showExitConfirmation(); }
        });
        overlay.addView(toolbar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        hud = new PlaybackHud(activity);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        hp.topMargin=px(32); hp.rightMargin=px(44); overlay.addView(hud,hp);
        cursor = new Cursor(); overlay.addView(cursor, new FrameLayout.LayoutParams(px(28), px(28), Gravity.TOP | Gravity.LEFT));
        navigation.onSelectionRequested(()->{MediaSourceResolver.invalidateWindow();closeContent();});
        navigation.onContentRequested(this::enterContent);
        navigation.onAccountRequested(this::openAccount);
        navigation.onExitRequested(this::showExitConfirmation);
        navigation.onChanged(() -> {
            if(navigation.isActive()&&commentDrawer!=null&&!readingComments())commentDrawer.finishViewport();
            if (chrome != null) { chrome.refresh(); if (navigation.isActive()) chrome.show(); else chrome.hide(); }
            if(navigation.isActive() && toolbar != null && !toolbar.isRemoteFocused())toolbar.setVisibility(View.GONE);
            if(historyContent!=null)historyContent.setNavigationInset(navigation.isActive()&&chrome!=null?chrome.dockWidth():0);
            interactionChanged();
        });
        observer = () -> {
            if (closed || suspended || applying) return;
            boolean blocked = blocked();
            refreshContent();
            if (fullscreen) applyFullscreen();
            if (chrome != null) { chrome.state(fullscreen, blocked); chrome.refresh(); }
            View feedPager = findPager(root());
            boolean feed = feedPager != null;
            if(!feed&&menuOpen())closeBottom();
            syncSourceWindow(feedPager,blocked);
            if (blocked) suspendControls();
            else if (!feed && !menuOpen()) toolbar.setVisibility(View.GONE);
            if (blocked || !pointer) cursor.setVisibility(View.GONE); else positionCursor();
            hideId(root(), new int[]{0x7f0a1a24, 0x7f0a1a2a}); // the old car-sized seekbar is replaced by the thin native bar
            hideVideoMore(root());
            if (clean) hideVideoInfo();
            CompactSocialColumn.apply(root(),toolbar); TvTheme.compactCaptions(root());
            syncInteractionBlock();
        };
        activity.getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(observer);
        ModalNavigation.bind(activity);
        setFullscreen(true);
        toolbar.dismissImmediately();
        ui.post(tick);
        Log.i("CarplayTV", "desktop navigation and compact playback bar attached");
    }
    private boolean menuOpen() { return toolbar != null && toolbar.isRemoteFocused(); }
    private boolean readingComments(){return commentDrawer!=null&&commentDrawer.isOpen();}
    private boolean confirmingExit(){return exitConfirmation!=null&&exitConfirmation.isShowing();}
    private boolean blocked() { return confirmingExit() || PrivacyControls.hasOverlay(root()) || !activity.getWindow().getDecorView().hasWindowFocus() || ModalNavigation.hasBlockingWindow(activity); }
    private void suspendControls() {
        if(menuOpen())toolbar.dismissImmediately();
        else if(toolbar!=null)toolbar.setVisibility(View.GONE);
        if(hud!=null)hud.setVisibility(View.GONE);
        if(navigation.isActive()&&!confirmingExit()&&!exitReturning)navigation.exit();
        interactionChanged();
    }
    private final Runnable tick = new Runnable() {
        public void run() {
            if (closed || suspended) return;
            boolean blocked=blocked();
            if(exitReturning&&!blocked)ui.post(restoreAfterExit);
            refreshContent();pruneHidden();
            View feedPager=findPager(root());
            syncSourceWindow(feedPager,blocked);
            if(blocked)suspendControls();
            if (toolbar != null && toolbar.getVisibility() == View.VISIBLE) {
                if(menuOpen()&&feedPager==null)closeBottom();
                if(menuOpen()){menuHasVideo=feedPager!=null;menuStatus=SocialActions.read(menuHasVideo?root():null);commentStatus=CommentActions.read(menuHasVideo?root():null);}
                toolbar.update();
            }
            if (chrome != null) {
                chrome.state(fullscreen, blocked);
                if(navigation.isActive())chrome.refresh();
            }
            if(menuOpen()&&!blocked)updateHud();
            if (pointer) positionCursor();
            syncInteractionBlock();
            ui.postDelayed(this, 1000);
        }
    };
    private final Runnable hideBar = this::hideIdleBar;
    private void hideIdleBar() {
        if(confirmingExit()||readingComments())return;
        if(navigation.isActive())navigation.exit();
        if(chrome!=null)chrome.hide();
        if(toolbar!=null&&!menuOpen())toolbar.setVisibility(View.GONE);
        if(clean)hideVideoInfo();
    }
    private void interactionChanged() {
        ui.removeCallbacks(hideBar);
        syncInteractionBlock();
        if(!menuOpen()&&navigation.isActive()&&!confirmingExit())ui.postDelayed(hideBar,4500);
        if(!menuOpen()&&hud!=null)hud.setVisibility(View.GONE);
    }
    /** Focus/modal recovery must not depend on another key or restart navigation's idle deadline. */
    private void syncInteractionBlock(){
        boolean active=menuOpen()||navigation.isActive()||readingComments()||commentReturning||confirmingExit()
            ||(followContent!=null&&followContent.isActive())||ModalNavigation.hasContent(activity)
            ||HistoryContent.isShowing(activity)||blocked();
        if(active!=interactionBlocked){interactionBlocked=active;AutoAdvance.setInteractionBlocked(active);}
    }
    /** Reused native pages need their actual adjacent items restored after a navigation invalidation. */
    private void syncSourceWindow(View pager,boolean blocked){
        boolean visible=!blocked&&pager!=null&&!menuOpen()&&!navigation.isActive()&&!readingComments();
        QualityPolicy.setSourceUpgradeVisible(visible);
        if(visible)MediaSourceResolver.prepareVisibleWindow(pager);
    }
    /** A seek/progress hint never makes the action row own remote focus. */
    private void reveal() {
        if(toolbar==null||menuOpen()||navigation.isActive()||readingComments()||blocked()||findPager(root())==null)return;
        toolbar.showProgress();
        ui.removeCallbacks(hideBar);ui.postDelayed(hideBar,2500);
        if(!clean)restoreVideoInfo();
    }
    private void updateHud() {
        if(hud==null)return;
        String info=menuHasVideo?QualityPolicy.technicalInfo():"—  ·  — fps  ·  — Mbps";
        String fallback=menuHasVideo?QualityPolicy.fallbackReason():"";
        if(menuHasVideo&&!InlineDualPlayer.owns(activity)&&InlineDualPlayer.isEnabled(activity))fallback=(fallback.isEmpty()?"":fallback+"\n")+"未接管双播放器："+InlineDualPlayer.reason();
        hud.update(fallback.isEmpty()?info:info+"\n"+fallback);
        hud.setVisibility(menuOpen()?View.VISIBLE:View.GONE);
    }
    private View findPager(View view) {
        for(Class<?> type=activity.getClass();type!=null;type=type.getSuperclass())
            if("com.bytedance.android.live.base.LivePlayerActivity".equals(type.getName()))return null;
        if (NativeActions.isMainActivity(activity) && !NativeActions.isHomeForeground(activity)) return null;
        View[] best = new View[1]; long[] area = {0};
        findVisiblePager(view, best, area); return best[0];
    }
    private void findVisiblePager(View view, View[] best, long[] bestArea) {
        if (view == null || view == overlay || view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return;
        if (view.getClass().getName().equals("androidx.viewpager2.widget.ViewPager2")) {
            Rect visible = new Rect();
            if (view.getGlobalVisibleRect(visible)) {
                long area = (long) visible.width() * visible.height();
                if (area > bestArea[0]) { best[0] = view; bestArea[0] = area; }
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) findVisiblePager(group.getChildAt(i), best, bestArea);
        }
    }
    private boolean handle(KeyEvent event) {
        int key = event.getKeyCode();
        if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){
            boolean returning=commentReturning||exitReturning;
            if(commentReturning)cancelCommentReturn();
            if(exitReturning){exitReturning=false;ui.removeCallbacks(restoreAfterExit);}
            if(returning)syncInteractionBlock();
        }
        if(enteringContentRight&&key==KeyEvent.KEYCODE_DPAD_RIGHT){
            if(event.getAction()==KeyEvent.ACTION_UP&&event.getDownTime()==enteringRightDownTime){enteringContentRight=false;navigation.key(event);return true;}
            if(event.getAction()==KeyEvent.ACTION_DOWN){
                if(event.getDownTime()==enteringRightDownTime||event.getRepeatCount()>0)return true;
                enteringContentRight=false; // The opening UP may be lost at the native focus/window boundary.
            }
        }
        if(key==KeyEvent.KEYCODE_DPAD_RIGHT&&event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)lastRightDownTime=event.getDownTime();
        if(event.getAction()==KeyEvent.ACTION_UP&&consumed.remove(key))return true;
        if(exitConfirmation!=null&&exitConfirmation.key(event))return true;
        if(commentDrawer!=null&&commentDrawer.key(event))return true;
        if(PrivacyControls.hasOverlay(root())){suspendControls();return PrivacyControls.keyOverlay(root(),event);}
        if(!activity.getWindow().getDecorView().hasWindowFocus()||ModalNavigation.hasBlockingWindow(activity))return false;
        if(NativeAccount.isLoginActivity(activity)){
            if(key==KeyEvent.KEYCODE_BACK&&event.getAction()==KeyEvent.ACTION_DOWN){
                if(event.getRepeatCount()!=0)return true;
                if(NativeAccount.cancelLogin(activity)){consumed.add(key);return true;}
                return false;
            }
            return ModalNavigation.key(activity,event);
        }
        if(authorContent!=null&&authorContent.key(event))return true;
        if(followContent!=null&&followContent.key(event)){interactionChanged();return true;}
        if(historyContent!=null&&historyContent.key(event)){interactionChanged();return true;}
        // Let navigation consume paired UPs even if its DOWN closed it.
        if(event.getAction()==KeyEvent.ACTION_UP){if(navigation.key(event)||ModalNavigation.contentKey(activity,event))return true;return ModalNavigation.key(activity,event);}
        boolean arrow=key>=KeyEvent.KEYCODE_DPAD_UP&&key<=KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean center=key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER;
        boolean menu=key==KeyEvent.KEYCODE_MENU||key==KeyEvent.KEYCODE_TV_CONTENTS_MENU||key==KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU;
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        if(menu){
            if(!menuOpen()&&findPager(root())==null)return false; // The current native page owns non-video/live menus.
            consumed.add(key);
            if(event.getRepeatCount()==0){if(menuOpen())closeBottom();else openBottom();}
            return true;
        }
        if(menuOpen()&&(arrow||center||key==KeyEvent.KEYCODE_BACK||key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)){
            consumed.add(key);
            if(event.getRepeatCount()==0){if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)tapVideo(findPager(root()));else toolbar.key(key);}
            return true;
        }
        if(navigation.key(event)){if(event.getRepeatCount()==0)interactionChanged();return true;}
        View pager=findPager(root());
        View actualFocus=root()==null?null:root().findFocus();
        boolean editing=actualFocus instanceof EditText||actualFocus!=null&&actualFocus.onCheckIsTextEditor();
        if(key==KeyEvent.KEYCODE_BACK&&!editing&&(pager!=null||NativeActions.isMainActivity(activity))){
            consumed.add(key);
            if(event.getRepeatCount()==0){
                if(pointer)setPointer(false);
                closeContent();
                if(chrome!=null&&!navigation.sections().isEmpty()){navigation.enterNavigation();}
                else activity.finish();
            }
            return true;
        }
        if(ModalNavigation.hasContent(activity)&&ModalNavigation.contentKey(activity,event))return true;
        if(pointer&&(arrow||center)){
            consumed.add(key);
            if(arrow){
                int step=px(event.getRepeatCount()>8?44:19),width=Math.max(1,root().getWidth()),height=Math.max(1,root().getHeight());
                if(key==21)cx-=step/(float)width;if(key==22)cx+=step/(float)width;
                if(key==19)cy-=step/(float)height;if(key==20)cy+=step/(float)height;
                cx=Math.max(.01f,Math.min(.99f,cx));cy=Math.max(.01f,Math.min(.99f,cy));positionCursor();
            }else if(event.getRepeatCount()==0)tap(root(),cx*root().getWidth(),cy*root().getHeight());
            return true;
        }
        if(pager==null||editing)return ModalNavigation.key(activity,event);
        if(!arrow&&!center&&key!=KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)return false;
        consumed.add(key);
        if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT){
            long now=SystemClock.uptimeMillis();
            if(event.getRepeatCount()==0||now-lastSeekAt>=180){lastSeekAt=now;seek(key==KeyEvent.KEYCODE_DPAD_RIGHT?10000:-10000);reveal();}
            return true;
        }
        if(event.getRepeatCount()!=0)return true;
        if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN)move(pager,key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1,event.getEventTime());
        else tapVideo(pager);
        reveal();return true;
    }
    private void move(View pager, int delta,long eventTime) {
        if (pager == null) return;
        if(readingComments()){commentReturnFocus=0;commentDrawer.close();}
        try {
            int now = (Integer) pager.getClass().getMethod("getCurrentItem").invoke(pager);
            Object adapter = pager.getClass().getMethod("getAdapter").invoke(pager); if (adapter == null) return;
            int count = (Integer) adapter.getClass().getMethod("getItemCount").invoke(adapter), next = now + delta;
            if (next < 0 || next >= count) { message(next < 0 ? "已经是第一条" : "正在等待下一批推荐"); return; }
            long sequence=++switchSequence,started=SystemClock.uptimeMillis();
            Log.i("CarplayTV","remoteSwitch=begin seq="+sequence+" from="+now+" to="+next+" eventAgeMs="+Math.max(0,started-eventTime));
            // Dual playback already decoded the next row behind the pager: switch instantly, no slide.
            if (!TransitionPolicy.movePager(pager, next, !InlineDualPlayer.owns(activity))) throw new IllegalStateException("native pager unavailable");
            // The native bind and parent-layout listeners fit the new surface at its actual size.
            // A delayed whole-pool refit here would run only for manual switches during first-frame handoff.
            Log.i("CarplayTV", "page=" + next + " total=" + count + " animated=true");
            Log.i("CarplayTV","remoteSwitch=dispatched seq="+sequence+" pagerCallMs="+Math.max(0,SystemClock.uptimeMillis()-started));
            syncSourceWindow(pager,blocked());
        } catch (ReflectiveOperationException | IllegalStateException error) { message("这个页面暂时不能切换视频"); Log.w("CarplayTV", "pager unavailable"); }
    }
    private void tapVideo(View pager) {
        if (pager == null || QualityPolicy.togglePlayback()) return;
        View target = visibleId(root(), 0x7f0a0dc6); if (target == null) target = pager;
        tap(target, target.getWidth() * .48f, target.getHeight() * .43f);
    }
    private void tap(View target, float x, float y) {
        if (target == null) return;
        long time = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(time, time, 0, x, y, 0), up = MotionEvent.obtain(time, time + 40, 1, x, y, 0);
        target.dispatchTouchEvent(down); target.dispatchTouchEvent(up); down.recycle(); up.recycle();
    }
    private void seek(int delta) { if (!QualityPolicy.seekBy(delta)) message("这条视频暂不支持快进"); }
    /** Legacy click callback now opens the unified surface, never a Dialog drawer. */
    private void settings(){openBottom();}
    private void openBottom(){
        if(toolbar==null||blocked()||findPager(root())==null)return;
        cancelCommentReturn();closeContent();
        navigation.exit();
        if(chrome!=null)chrome.hideImmediately();
        menuHasVideo=findPager(root())!=null;menuTarget=menuStatus=SocialActions.read(menuHasVideo?root():null);
        commentTarget=commentStatus=CommentActions.read(menuHasVideo?root():null);
        QualityPolicy.setSourceUpgradeVisible(false);
        toolbar.focusControls();interactionChanged();updateHud();
    }
    private void closeBottom(){
        if(toolbar!=null)toolbar.exitFocus();
        if(hud!=null)hud.setVisibility(View.GONE);
        menuTarget=menuStatus=null;commentTarget=commentStatus=null;interactionChanged();
        // Do not reveal progress or navigation: dismissal is exactly one state transition.
    }
    private void refreshContent(){
        if(authorContent!=null)authorContent.refresh();
        if(historyContent!=null)historyContent.refreshIfChanged();
        if(profileContentLayout!=null)profileContentLayout.refresh();
        if(commentDrawer!=null)commentDrawer.refresh();
        if(followContent!=null)followContent.refresh();
        if(remoteContent!=null&&remoteContent!=NativeActions.currentContentRoot(activity)){ModalNavigation.leaveContent(activity);remoteContent=null;}
        if(!HistoryContent.isSelected(activity))ProfileActions.ensureDefault(activity);
    }
    private void closeContent(){
        if(followContent!=null)followContent.exit();
        if(commentDrawer!=null&&!readingComments())commentDrawer.finishViewport();
        if(historyContent!=null)historyContent.blur();
        ModalNavigation.leaveContent(activity);remoteContent=null;
    }
    /** One explicit secondary RIGHT only enters content; it cannot also click or change a video. */
    private void enterContent(){
        enteringContentRight=true;enteringRightDownTime=lastRightDownTime;
        closeContent();if(chrome!=null)chrome.hideImmediately();
        if(historyContent!=null&&HistoryContent.isShowing(activity))historyContent.focus();
        else if(followContent!=null&&followContent.enter()){}
        else if(findPager(root())==null){
            View target=NativeActions.currentContentRoot(activity);
            if(target!=null&&ModalNavigation.enterContent(activity,target))remoteContent=target;
        }
        interactionChanged();
    }
    private void openAuthor(){
        if(!menuOpen()||menuTarget==null||findPager(root())==null)return;
        SocialActions.Result result=SocialActions.openAuthor(root(),menuTarget);
        if(result==SocialActions.Result.DISPATCHED)closeBottom();
        else message(result==SocialActions.Result.ITEM_CHANGED?"视频已切换，请重新打开菜单":"暂时无法打开作者作品");
    }
    private void openAccount(){
        if(blocked())return;closeContent();navigation.exit();if(chrome!=null)chrome.hideImmediately();
        if(!NativeAccount.open(activity))message("暂时无法打开账号入口，请稍后再试");
        else if(NativeAccount.read(activity).loggedIn)navigation.enterNavigation();
        interactionChanged();
    }
    private void showExitConfirmation(){
        if(exitConfirmation==null||confirmingExit()||blocked())return;
        if(menuOpen())closeBottom();
        exitReturnLevel=navigation.level();exitReturnLabel=navigation.focusedLabel();exitReturning=false;ui.removeCallbacks(restoreAfterExit);
        exitConfirmation.show();interactionChanged();
    }
    private final Runnable restoreAfterExit=new Runnable(){public void run(){
        if(!exitReturning)return;
        if(closed||activity.isFinishing()){exitReturning=false;return;}
        if(blocked()){if(SystemClock.uptimeMillis()<exitReturnUntil)ui.postDelayed(this,50);return;}
        exitReturning=false;
        if(exitReturnLevel!=0)navigation.restoreFocus(exitReturnLevel,exitReturnLabel);
        if(chrome!=null){chrome.state(fullscreen,false);chrome.refresh();}
        interactionChanged();
    }};
    private void openComments(){
        if(commentDrawer==null||commentTarget==null||!menuOpen()||findPager(root())==null)return;
        CommentActions.State now=CommentActions.read(root());
        if(!commentTarget.key.equals(now.key)){message("视频已切换，请重新打开操作菜单");return;}
        closeContent();navigation.exit();if(chrome!=null)chrome.hideImmediately();
        commentReturnFocus=toolbar.rememberFocus();commentReturnKey=commentTarget.key;
        toolbar.dismissImmediately();if(hud!=null)hud.setVisibility(View.GONE);
        if(!commentDrawer.open(root(),commentTarget)){commentsClosed();message("暂时无法打开这条视频的评论");}
        interactionChanged();
    }
    private void cancelCommentReturn(){commentRestoreGeneration++;commentReturning=false;}
    private void commentsClosed(){
        final int focus=commentReturnFocus;final String key=commentReturnKey;commentReturnFocus=0;commentReturnKey="";
        final int generation=++commentRestoreGeneration;
        commentReturning=!closed&&focus!=0;
        if(!commentReturning){if(!closed)interactionChanged();return;}
        final long deadline=SystemClock.uptimeMillis()+1500;
        // Window focus can return later than the visual close. New explicit input owns the next state.
        ui.postDelayed(new Runnable(){public void run(){
            if(closed||generation!=commentRestoreGeneration)return;
            if(navigation.isActive()||menuOpen()||readingComments()||findPager(root())==null){done();return;}
            if(blocked()){if(SystemClock.uptimeMillis()<deadline)ui.postDelayed(this,50);else done();return;}
            CommentActions.State now=CommentActions.read(root());
            if(key.equals(now.key)){menuHasVideo=true;commentTarget=commentStatus=now;menuTarget=menuStatus=SocialActions.read(root());toolbar.restoreFocus(focus);updateHud();}
            done();
        }private void done(){if(generation==commentRestoreGeneration){commentReturning=false;interactionChanged();}}},200);
        interactionChanged();
    }
    private void dispatchSocial(boolean like, SocialActions.State expected) {
        ui.post(() -> {
            if (closed || activity.isFinishing() || findPager(root()) == null) return;
            if(expected==null)return;
            SocialActions.Result result = like ? SocialActions.toggleLike(root(), expected) : SocialActions.toggleFavorite(root(), expected);
            if (result == SocialActions.Result.ITEM_CHANGED) message("视频已切换，请重新打开操作菜单");
            else if (result != SocialActions.Result.DISPATCHED) message("这条视频暂时无法操作，请稍后重试");
            if(menuOpen()){menuStatus=SocialActions.read(root());toolbar.update();}
        });
    }
    private void setPointer(boolean enabled) {
        pointer = enabled; navigation.exit();
        activity.getSharedPreferences("tv_playback", 0).edit().putBoolean("pointer", enabled).apply();
        if (cursor != null) cursor.setVisibility(enabled ? View.VISIBLE : View.GONE);
        if (enabled) positionCursor();
    }
    private void setClean(boolean enabled) {
        clean = enabled; activity.getSharedPreferences("tv_playback", 0).edit().putBoolean("clean", enabled).apply();
        if (enabled) hideVideoInfo(); else restoreVideoInfo();
    }
    private void positionCursor() {
        if (cursor == null || !pointer || !activity.getWindow().getDecorView().hasWindowFocus()) { if (cursor != null) cursor.setVisibility(View.GONE); return; }
        cursor.setVisibility(View.VISIBLE); cursor.setX(cx * root().getWidth() - cursor.getLayoutParams().width / 2f); cursor.setY(cy * root().getHeight() - cursor.getLayoutParams().height / 2f);
    }
    private View visibleId(View view, int id) {
        if (view == null || view == overlay || view.getVisibility() != View.VISIBLE) return null;
        if (view.getId() == id) return view;
        if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) { View result = visibleId(group.getChildAt(i), id); if (result != null) return result; } }
        return null;
    }
    private void guideline(float percent) {
        View guide = activity.findViewById(0x7f0a089b);
        try { if (guide != null) guide.getClass().getMethod("setGuidelinePercent", float.class).invoke(guide, percent); }
        catch (ReflectiveOperationException error) { message("暂时无法调整窗口"); }
    }
    private void setFullscreen(boolean enabled) {
        fullscreen = enabled; navigation.exit(); if (toolbar != null) toolbar.exitFocus(); guideline(enabled || chrome != null ? 0f : .1f);
        PlaybackLayout.setFullscreen(enabled); if (enabled) applyFullscreen(); else restoreHidden();
        if (chrome != null) { chrome.state(enabled, false); chrome.refresh(); }
        barBounds(); activity.getWindow().getDecorView().setSystemUiVisibility(enabled ? 5894 : 0);
        ui.post(PlaybackLayout::refitAll); reveal(); Log.i("CarplayTV", "fullscreen=" + enabled);
    }
    private void barBounds() { if (toolbar == null) return; FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) toolbar.getLayoutParams(); int left = fullscreen || chrome != null || !navigation.hasSidebar() ? 0 : px(192); if (lp.leftMargin != left) { lp.leftMargin = left; toolbar.setLayoutParams(lp); } }
    private void applyFullscreen() { applying = true; try { if(chrome==null)hideId(root(), new int[]{0x7f0a0777, 0x7f0a02f2}); } finally { applying = false; } }
    private void hideVideoInfo() { if (clean) hideId(root(), new int[]{0x7f0a1b47, 0x7f0a083f}); }
    private void hideVideoMore(View view){
        if(view==null||view==overlay)return;
        if(view.getId()==0x7f0a1b47){hideId(view,new int[]{0x7f0a09c4});return;}
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)hideVideoMore(group.getChildAt(i));}
    }
    private void restoreVideoInfo() { Iterator<Map.Entry<View,Integer>> iterator = hidden.entrySet().iterator(); while (iterator.hasNext()) { Map.Entry<View,Integer> entry = iterator.next(); int id = entry.getKey().getId(); if (id == 0x7f0a1b47 || id == 0x7f0a083f) { if(entry.getKey().getVisibility()==View.GONE)entry.getKey().setVisibility(entry.getValue()); iterator.remove(); } } }
    private void restoreHidden() { for (Map.Entry<View,Integer> entry : hidden.entrySet()) if(entry.getKey().getVisibility()==View.GONE)entry.getKey().setVisibility(entry.getValue()); hidden.clear(); }
    private void pruneHidden(){
        View host=root();Iterator<Map.Entry<View,Integer>> iterator=hidden.entrySet().iterator();
        while(iterator.hasNext()){Map.Entry<View,Integer> entry=iterator.next();View view=entry.getKey(),parent=view;
            while(parent!=null&&parent!=host)parent=parent.getParent() instanceof View?(View)parent.getParent():null;
            if(parent==host&&host!=null)continue;
            if(view!=null&&view.getVisibility()==View.GONE)view.setVisibility(entry.getValue());iterator.remove();
        }
    }
    private void hideId(View view, int[] ids) {
        if (view == null || view == overlay) return;
        for (int id : ids) if (view.getId() == id) { if (view.getVisibility() != View.GONE) { hidden.put(view, view.getVisibility()); view.setVisibility(View.GONE); } return; }
        if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) hideId(group.getChildAt(i), ids); }
    }
    private void message(String value) { Toast.makeText(activity, value, Toast.LENGTH_SHORT).show(); }
    private final class Cursor extends View {
        final Paint paint = new Paint(3);
        Cursor() { super(activity); setVisibility(View.GONE); setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onDraw(Canvas canvas) { float radius = getWidth() / 2f; paint.setColor(0xbb000000); canvas.drawCircle(radius, radius, radius, paint); paint.setColor(Color.WHITE); canvas.drawCircle(radius, radius, radius * .72f, paint); paint.setColor(0xfffe2c55); canvas.drawCircle(radius, radius, radius * .27f, paint); }
    }
}
