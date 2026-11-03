package org.tv.douyin.patch;

import android.app.Activity;
import android.app.Dialog;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.tv.douyin.patch.PlaybackHandoff.*;

/** Opt-in same-process playback of the actual native current/next window, using shipped Exo/cache. */
public final class NativeExoSession implements Factory,AsyncHost,NativeExoSlot.Listener {
    private static NativeExoSession active;
    private final Activity activity;
    private final View pager;
    private final int initialIndex;
    private final List<NativePlaybackSource> sources;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ArrayList<NativeExoSlot> slots=new ArrayList<>();
    private final Object manager,originalAweme;
    private final String attach;
    private final float speed;
    private final int originalPosition;
    private final boolean originalPaused;
    private final AudioManager audio;
    private final ArrayList<Boolean> pairs=new ArrayList<>();
    private Dialog dialog;
    private FrameLayout root;
    private TextView status;
    private PlaybackHandoff coordinator;
    private NativeExoSlot boot,foreground;
    private Ticket foregroundTicket,recordedTicket;
    private Item predicted;
    private int index,epoch,appendAttempt=-1;
    private boolean closed,closing,stopped,playing,serial,focusHeld,focusAllowed=true;
    private long bootDeadline;
    private final AudioManager.OnAudioFocusChangeListener focus=change->ui.post(()->{
        if(closed)return;focusAllowed=change==AudioManager.AUDIOFOCUS_GAIN;focusHeld=focusAllowed;
        if(coordinator!=null)coordinator.setAudioAllowed(focusAllowed);
    });
    public static boolean open(Activity activity,View pager){
        if(activity==null||pager==null||Looper.myLooper()!=Looper.getMainLooper()||active!=null||activity.isFinishing())return false;
        try{
            NativeExoEngine.verifyRuntime();
            List<NativePlaybackSource> sources=MediaSourceResolver.nativePlaybackWindow(pager);if(sources.isEmpty())return false;
            Object decoder=QualityPolicy.activeDecoder();if(decoder==null||!"f.b.a.a.a.q0.h.f".equals(decoder.getClass().getName()))return false;
            QualityPolicy.PlaybackSnapshot snapshot=QualityPolicy.playbackSnapshot();if(!snapshot.available)return false;
            Class<?> type=Class.forName("f.b.a.a.a.q0.e.o");Object wrapper=type.getMethod("f").invoke(null);
            if(wrapper==null||!"f.b.a.a.a.q0.h.d".equals(wrapper.getClass().getName()))return false;
            Object thread=wrapper.getClass().getField("c").get(wrapper);if(!(thread instanceof Handler))return false;
            Object engine=decoder.getClass().getField("f").get(decoder);
            // Validate transport construction before touching foreground playback; no open/read here.
            sources.get(0).mediaSource();
            sources=MediaSourceResolver.beginNativePlayerWindow(pager);if(sources.isEmpty())return false;
            NativeExoSession session=new NativeExoSession(activity,pager,sources,type,snapshot.positionMs);active=session;AutoAdvance.setInteractionBlocked(true);
            type.getMethod("z",boolean.class,String.class,String.class).invoke(session.manager,false,session.attach,sources.get(0).id);
            session.stopped=true;
            session.ui.postDelayed(()->{if(!session.closed&&session.dialog==null)session.finish(true);},1500);
            // Read on the ORIGINAL AsyncPlayer handler, ordered after its Stop command, never UI-block it.
            if(!((Handler)thread).post(()->{
                boolean idle=false;try{idle=((Number)Class.forName("com.google.android.exoplayer2.Player").getMethod("getPlaybackState").invoke(engine)).intValue()==1;}catch(Exception unavailable){}
                final boolean stopped=idle;session.ui.post(()->{if(session.closed)return;if(stopped)session.show();else session.finish(true);});
            }))session.finish(true);
            return true;
        }catch(Exception unavailable){if(active!=null)active.finish(true);return false;}
    }
    static boolean owns(Activity activity){return active!=null&&active.activity==activity&&!active.closed;}
    public static void closeForHost(Activity activity){if(active!=null&&active.activity==activity)active.finish(false);}
    private NativeExoSession(Activity activity,View pager,List<NativePlaybackSource> sources,Class<?> type,int position)throws Exception{
        this.activity=activity;this.pager=pager;this.sources=sources;
        initialIndex=((Number)NativePlaybackSource.call(pager,"getCurrentItem")).intValue();
        manager=type.getField("p").get(null);originalAweme=type.getField("b").get(null);
        if(manager==null||originalAweme!=sources.get(0).aweme)throw new IllegalStateException("native selection changed");
        attach=String.valueOf(type.getField("d").get(null));speed=type.getField("e").getFloat(null);
        originalPosition=position;originalPaused=QualityPolicy.isPaused();playing=!originalPaused;
        sources.get(0).startPositionMs=position;
        audio=(AudioManager)activity.getSystemService(Activity.AUDIO_SERVICE);
        if(audio==null)throw new IllegalStateException("audio unavailable");
        for(int n=0;n+1<sources.size();n++)pairs.add(dual(sources.get(n),sources.get(n+1)));
    }
    private static boolean dual(NativePlaybackSource a,NativePlaybackSource b){
        if(Build.VERSION.SDK_INT<23||!a.avc||!b.avc||a.width<=0||a.height<=0||b.width<=0||b.height<=0||a.fps<=0||b.fps<=0)return false;
        try{for(MediaCodecInfo codec:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
            String name=codec.getName().toLowerCase(Locale.ROOT);
            if(codec.isEncoder()||name.startsWith("omx.google.")||name.startsWith("c2.android.")||Build.VERSION.SDK_INT>=29&&(!codec.isHardwareAccelerated()||codec.isSoftwareOnly()))continue;
            for(String mime:codec.getSupportedTypes())if("video/avc".equals(mime)){
                MediaCodecInfo.CodecCapabilities c=codec.getCapabilitiesForType(mime);
                if(c.getMaxSupportedInstances()>=2&&c.getVideoCapabilities().areSizeAndRateSupported(a.width,a.height,a.fps)&&c.getVideoCapabilities().areSizeAndRateSupported(b.width,b.height,b.fps))return true;
            }
        }}catch(RuntimeException unavailable){}return false;
    }
    private void show(){
        if(closed||activity.isFinishing()){finish(false);return;}
        try{
            dialog=new Dialog(activity,android.R.style.Theme_Material_NoActionBar_Fullscreen);
            root=new FrameLayout(activity);root.setBackgroundColor(0xff101218);
            status=new TextView(activity);status.setTextColor(-1);status.setTextSize(16);status.setPadding(24,12,24,12);status.setBackgroundColor(0xaa101218);
            root.addView(status,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));dialog.setContentView(root);
            dialog.setOnKeyListener((d,key,event)->key(key,event));dialog.setOnDismissListener(d->finish(true));
            dialog.show();Window window=dialog.getWindow();if(window==null){finish(true);return;}
            window.setLayout(-1,-1);window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);window.getDecorView().setSystemUiVisibility(5894);
            start(0);ui.post(tick);
        }catch(RuntimeException failed){finish(true);}
    }
    private boolean key(int key,KeyEvent event){
        boolean handled=key==4||key==19||key==20||key==21||key==22||key==23||key==66||key==82;
        if(!handled)return false;if(event.getAction()!=KeyEvent.ACTION_DOWN||event.getRepeatCount()!=0)return true;
        if(key==4||key==82)finish(true);
        else if(key==19||key==20)navigate(key==20?1:-1);
        else if(key==23||key==66){playing=!playing;if(coordinator!=null)coordinator.setPlaying(playing);}
        else if(coordinator!=null&&foreground!=null){coordinator.invalidateWarm();foreground.seek(key==22?10000:-10000);}
        return true;
    }
    private Item item(int n){return new Item(sources.get(n).id,"native-selected",epoch);}
    private int find(Item item){for(int n=0;n<sources.size();n++)if(sources.get(n).id.equals(item.id))return n;return -1;}
    private void start(int n){
        if(closed)return;if(!releaseSlots()){finish(false);return;}if(closed)return;index=n;epoch++;predicted=null;
        try{sources.get(n).requireCurrent();boot=new NativeExoSlot(activity,root,sources.get(n),null,this);slots.add(boot);
            boot.scene.bringToFront();status.bringToFront();bootDeadline=SystemClock.uptimeMillis()+8000;boot.prepare();note("同进程播放器准备中");
        }catch(Exception unavailable){finish(true);}
    }
    private final Runnable tick=new Runnable(){public void run(){
        if(closed)return;
        try{if(!windowCurrent())throw new IllegalStateException("native window changed");sources.get(index).requireCurrent();}catch(Exception stale){finish(true);return;}
        if(boot!=null&&SystemClock.uptimeMillis()>bootDeadline){finish(true);return;}
        if(coordinator!=null){coordinator.tick();
            if(index+1==sources.size()&&appendAttempt!=index){appendAttempt=index;appendNext();}
            if(!closed&&coordinator.state()==State.ACTIVE&&playing&&focusAllowed&&focusHeld&&!serial&&index+1<sources.size()){
                Item next=item(index+1);if(!next.equals(predicted)){predicted=next;if(pairs.get(index))coordinator.prewarm(next);}
            }
        }
        if(!closed)ui.postDelayed(this,250);
    }};
    @Override public boolean supports(Item current,Item next){
        int a=find(current),b=find(next);if(closed||serial||current.revision!=epoch||next.revision!=epoch||a<0||b<0||Math.abs(a-b)!=1||!pairs.get(Math.min(a,b)))return false;
        try{sources.get(a).requireCurrent();sources.get(b).requireCurrent();return true;}catch(Exception stale){return false;}
    }
    @Override public Player open(Item item,Ticket ticket){
        int n=find(item);if(closed||n<0)throw new IllegalArgumentException("source unavailable");prune();
        if(slots.size()>=2)throw new IllegalStateException("two-player limit");
        NativeExoSlot slot=new NativeExoSlot(activity,root,sources.get(n),ticket,this);slots.add(slot);return slot;
    }
    @Override public void ready(NativeExoSlot slot,long frame){
        if(closed||!slots.contains(slot)||slot.released())return;
        try{slot.source.requireCurrent();}catch(Exception stale){failed(slot);return;}
        if(slot==boot){boot=null;foreground=slot;slot.source.startPositionMs=0;coordinator=new PlaybackHandoff(this,this,SystemClock::uptimeMillis,500,250);
            foregroundTicket=coordinator.adopt(item(index),slot,playing);present(foregroundTicket,slot,slot.background());
            coordinator.setAudioAllowed(focusAllowed);recordForeground();
        }else if(coordinator!=null&&slot.ticket!=null){coordinator.background(slot.ticket,slot.background());coordinator.rendered(slot.ticket,slot.output(),frame,slot.heldPosition());coordinator.presented(slot.ticket,slot.output(),frame);}
    }
    @Override public void failed(NativeExoSlot slot){
        if(closed||!slots.contains(slot))return;if(slot==boot||slot==foreground){finish(true);return;}
        serial=true;if(coordinator!=null)coordinator.unavailable(slot.ticket,Failure.RESOURCE_LIMIT);
    }
    @Override public void completed(NativeExoSlot slot){
        if(closed||slot!=foreground||coordinator==null||!coordinator.ownsForeground(foregroundTicket))return;
        try{if(AutoAdvance.isEnabled(activity))navigate(1);else{slot.seek(-Integer.MAX_VALUE);coordinator.setPlaying(playing);}}catch(RuntimeException unavailable){finish(true);}
    }
    /** Resolve one already-loaded native row, never fetch a page or decode a whole list. */
    private void appendNext(){
        if(closed||sources.size()>=32||!windowCurrent())return;
        try{
            Object adapter=NativePlaybackSource.call(pager,"getAdapter"),raw=adapter.getClass().getField("a").get(adapter);
            if(!(raw instanceof List))return;List<?> rows=(List<?>)raw;int target=initialIndex+sources.size();if(target>=rows.size())return;
            NativePlaybackSource next=MediaSourceResolver.nativePlayerSource(rows.get(target),sources.get(0).scope);if(next==null)return;
            for(NativePlaybackSource existing:sources)if(existing.id.equals(next.id))return;
            pairs.add(dual(sources.get(sources.size()-1),next));sources.add(next);
        }catch(Exception unavailable){/* Current playback continues; return to native for loading/recovery. */}
    }
    private void navigate(int direction){
        int target=index+direction;if(direction>0&&target==sources.size())appendNext();if(target<0||target>=sources.size()){note("已到已加载窗口边界；返回原页面继续");return;}
        if(coordinator==null)start(target);else coordinator.request(item(target));
    }
    @Override public void revokeAudio(){for(NativeExoSlot slot:slots)slot.audible(false);}
    @Override public void grantAudio(Ticket ticket,Player player){
        if(closed||!focusAllowed)return;
        if(!focusHeld)focusHeld=audio.requestAudioFocus(focus,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if(focusHeld)((NativeExoSlot)player).audible(true);else ui.post(()->{if(!closed&&coordinator!=null)coordinator.setAudioAllowed(false);});
    }
    @Override public void present(Ticket ticket,Player player,Object background){foreground=(NativeExoSlot)player;foregroundTicket=ticket;index=find(ticket.item);foreground.scene.bringToFront();note("同进程双播放器实验 · "+(index+1)+" / "+sources.size()+"\n上下切换 · 确定暂停 · 返回恢复原页面");}
    @Override public void presentAsync(Receipt receipt,Ticket ticket,Player player,Object background){
        NativeExoSlot next=(NativeExoSlot)player;int generation=epoch;present(ticket,player,background);
        ViewTreeObserver.OnDrawListener draw=new ViewTreeObserver.OnDrawListener(){boolean posted;public void onDraw(){if(posted)return;posted=true;next.scene.post(()->{
            if(next.scene.getViewTreeObserver().isAlive())next.scene.getViewTreeObserver().removeOnDrawListener(this);
            if(!closed&&epoch==generation&&receipt.isLive()&&coordinator!=null){coordinator.scenePresented(receipt,true);recordForeground();}
        });}};
        next.scene.getViewTreeObserver().addOnDrawListener(draw);next.scene.invalidate();
    }
    private void recordForeground(){if(coordinator!=null&&foregroundTicket!=recordedTicket&&coordinator.ownsForeground(foregroundTicket)){recordedTicket=foregroundTicket;WatchHistory.record(sources.get(index).aweme);}}
    @Override public boolean cancelPresentation(Receipt receipt,Ticket previous,Player player){if(!closed)present(previous,player,null);return true;}
    @Override public void fallback(Item target,boolean play,Failure reason){int n=find(target),generation=epoch;serial=true;playing=play;ui.post(()->{if(!closed&&epoch==generation&&n>=0)start(n);});}
    @Override public void fatal(Failure reason){if(!closing)finish(false);}
    private void note(String text){if(status!=null){status.setText(text);status.bringToFront();}}
    private void prune(){for(Iterator<NativeExoSlot> i=slots.iterator();i.hasNext();)if(i.next().released())i.remove();}
    private boolean releaseSlots(){
        if(coordinator!=null){PlaybackHandoff old=coordinator;coordinator=null;old.close();}
        boolean released=true;for(NativeExoSlot slot:new ArrayList<>(slots))try{slot.release();}catch(RuntimeException failure){released=false;}
        prune();boot=null;foreground=null;foregroundTicket=null;return released;
    }
    private void finish(boolean restore){
        if(closing)return;closing=true;closed=true;ui.removeCallbacksAndMessages(null);
        int position=originalPosition;try{if(foreground!=null)position=(int)Math.min(Integer.MAX_VALUE,foreground.position());}catch(RuntimeException ignored){}
        boolean released=releaseSlots();audio.abandonAudioFocus(focus);focusHeld=false;
        if(dialog!=null&&dialog.isShowing())dialog.dismiss();
        if(released){if(active==this)active=null;AutoAdvance.setInteractionBlocked(false);if(restore&&stopped&&!activity.isFinishing())restoreNative(position);}
        closing=false;
    }
    private boolean windowCurrent(){
        try{
            if(((Number)NativePlaybackSource.call(pager,"getCurrentItem")).intValue()!=initialIndex)return false;
            Object adapter=NativePlaybackSource.call(pager,"getAdapter");if(adapter==null)return false;
            Object raw=adapter.getClass().getField("a").get(adapter);if(!(raw instanceof List))return false;
            List<?> rows=(List<?>)raw;int target=initialIndex+index;
            return target>=0&&target<rows.size()&&rows.get(target)==sources.get(index).aweme;
        }catch(Exception unavailable){return false;}
    }
    private void restoreNative(int position){
        try{
            if(MediaSourceResolver.restrictedForPlayer(sources.get(index).aweme))return;
            Object adapter=NativePlaybackSource.call(pager,"getAdapter"),raw=adapter==null?null:adapter.getClass().getField("a").get(adapter);
            if(!(raw instanceof List))return;List<?> rows=(List<?>)raw;int target=initialIndex+index;
            if(target<0||target>=rows.size()||rows.get(target)!=sources.get(index).aweme)return;
            int current=((Number)NativePlaybackSource.call(pager,"getCurrentItem")).intValue();
            if(current!=initialIndex)return; // A different native page/selection now owns playback.
            if(target!=current){if(!playing)QualityPolicy.pauseAfterStart(sources.get(index).aweme);TransitionPolicy.movePager(pager,target);return;}
            Class<?> type=Class.forName("f.b.a.a.a.q0.e.o");if(!playing)QualityPolicy.pauseAfterStart(originalAweme);
            type.getMethod("w",originalAweme.getClass(),int.class,String.class,float.class).invoke(manager,originalAweme,Math.max(0,position),attach,speed);
        }catch(Exception unavailable){/* Leave the original page usable; never invent a playback callback. */}
    }
}
