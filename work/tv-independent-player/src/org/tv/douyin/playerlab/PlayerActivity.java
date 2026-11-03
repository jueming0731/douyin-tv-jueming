package org.tv.douyin.playerlab;

import android.app.Activity;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.tv.douyin.patch.PlaybackHandoff;
import org.tv.douyin.patch.PublicPlaybackSource;
import org.tv.douyin.patch.PlaybackHandoff.*;

/** Standalone real-media experiment, no car APK classes or account credentials. */
public final class PlayerActivity extends Activity implements Factory, AsyncHost, PlatformSlot.Listener {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final List<LocalSource> sources=new ArrayList<>();
    private final List<PlatformSlot> slots=new ArrayList<>();
    private FrameLayout root;
    private TextView status;
    private AudioManager audio;
    private PlaybackHandoff coordinator;
    private PlatformSlot boot, foreground;
    private Ticket foregroundTicket;
    private Item lastPrediction;
    private boolean resumed, playing=true, focusHeld, focusAllowed=true, serialMode, external;
    private boolean dualDeclared, inputError;
    private int index, epoch;
    private long bootDeadline, requestAt;
    private AudioManager.OnAudioFocusChangeListener focusListener;
    private void bindFocusListener() {
        int generation=epoch;
        focusListener=change->ui.post(()->{
            if(!resumed||epoch!=generation)return;
            focusAllowed=change==AudioManager.AUDIOFOCUS_GAIN;focusHeld=focusAllowed;
            if(coordinator!=null)coordinator.setAudioAllowed(focusAllowed);
        });
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);getWindow().getDecorView().setSystemUiVisibility(5894);
        getWindow().addFlags(128);audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        dualDeclared=declaredDualAvc();serialMode=!dualDeclared;
        root=new FrameLayout(this);root.setBackgroundColor(0xff101218);setContentView(root);
        status=new TextView(this);status.setTextColor(0xffffffff);status.setTextSize(18);status.setPadding(30,16,30,16);
        status.setBackgroundColor(0xaa101218);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);root.addView(status,lp);
        sources.add(LocalSource.asset("samples/landscape.mp4"));sources.add(LocalSource.asset("samples/portrait.mp4"));sources.add(LocalSource.asset("samples/landscape2.mp4"));
        acceptNativeSelection();
    }
    private void acceptNativeSelection(){
        if(!"org.tv.douyin.playerlab.PUBLIC_SELECTION".equals(getIntent().getAction()))return;
        try{
            if(!EngineFactory.supportsNetwork())throw new IllegalArgumentException();
            ArrayList<Bundle> rows=getIntent().getParcelableArrayListExtra("sources");
            if(rows==null||rows.isEmpty()||rows.size()>3)throw new IllegalArgumentException();
            ArrayList<LocalSource> selected=new ArrayList<>();java.util.HashSet<String> ids=new java.util.HashSet<>();
            for(Bundle row:rows){
                PublicPlaybackSource source=new PublicPlaybackSource(row.getString("id"),row.getStringArrayList("urls"),row.getLong("expires"),
                    row.getString("mime"),row.getInt("width"),row.getInt("height"),row.getInt("fps"));
                if(source.expired(System.currentTimeMillis()/1000L)||!ids.add(source.id))throw new IllegalArgumentException();
                selected.add(LocalSource.network(source));
            }
            sources.clear();sources.addAll(selected);serialMode=false;playing=!getIntent().getBooleanExtra("paused",false);
            // Do not retain signed URLs in the Activity's launch Intent across recreation.
            getIntent().removeExtra("sources");
        }catch(RuntimeException invalid){inputError=true;note("公开源不可用或已过期；请返回原应用重新选源，并使用 Media3 实验版");}
    }
    private boolean canPair(int a,int b){
        if(a<0||b<0||a>=sources.size()||b>=sources.size())return false;
        PublicPlaybackSource x=sources.get(a).remote,y=sources.get(b).remote;
        if(x==null||y==null)return x==null&&y==null&&dualDeclared&&!external;
        if(Build.VERSION.SDK_INT<23||!x.knownAvc()||!y.knownAvc()||x.expired(System.currentTimeMillis()/1000L)||y.expired(System.currentTimeMillis()/1000L))return false;
        try{for(MediaCodecInfo codec:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
            String name=codec.getName().toLowerCase(java.util.Locale.ROOT);
            if(codec.isEncoder()||name.startsWith("omx.google.")||name.startsWith("c2.android.")||Build.VERSION.SDK_INT>=29&&(!codec.isHardwareAccelerated()||codec.isSoftwareOnly()))continue;
            for(String type:codec.getSupportedTypes())if("video/avc".equals(type)){
                MediaCodecInfo.CodecCapabilities c=codec.getCapabilitiesForType(type);
                if(c.getMaxSupportedInstances()>=2&&c.getVideoCapabilities().areSizeAndRateSupported(x.width,x.height,x.fps)
                    &&c.getVideoCapabilities().areSizeAndRateSupported(y.width,y.height,y.fps))return true;
            }
        }}catch(RuntimeException unavailable){}return false;
    }
    private boolean retryPublic(PlatformSlot slot){
        if(slot.source.remote==null||slot!=boot&&slot!=foreground)return false;
        LocalSource next=slot.source.nextCandidate();
        if(next==null||next.remote.expired(System.currentTimeMillis()/1000L))return false;
        sources.set(index,next);serialMode=true;start(index);return true;
    }
    @Override protected void onResume() { super.onResume();resumed=true;focusAllowed=true;if(!inputError)start(index);ui.post(tick); }
    @Override protected void onPause() { resumed=false;epoch++;ui.removeCallbacksAndMessages(null);shutdown();super.onPause(); }
    private boolean shutdown() {
        if(coordinator!=null){coordinator.close();coordinator=null;}
        boolean released=true;
        for(PlatformSlot slot:new ArrayList<>(slots))try{slot.release();}catch(RuntimeException failure){released=false;note("资源释放失败；停止分配新播放器");}
        pruneReleased();boot=null;foreground=null;foregroundTicket=null;
        if(focusListener!=null)audio.abandonAudioFocus(focusListener);focusHeld=false;
        return released;
    }
    private Item item(int n) { return new Item(sources.get(n).id,sources.get(n).remote!=null?"native-public-selected":external?"local-selected":"fixture-avc",epoch); }
    private int find(Item item) { for(int n=0;n<sources.size();n++)if(sources.get(n).id.equals(item.id))return n;return -1; }
    private void start(int target) {
        if(!resumed||!shutdown())return;index=Math.max(0,Math.min(sources.size()-1,target));epoch++;
        bindFocusListener();lastPrediction=null;
        try{sources.get(index).requireFresh();}catch(java.io.IOException expired){note("地址已过期；请返回原应用重新选源");return;}
        boot=new PlatformSlot(this,root,sources.get(index),null,this);slots.add(boot);
        boot.scene.bringToFront();status.bringToFront();bootDeadline=SystemClock.uptimeMillis()+8000;boot.prepare();note("正在准备视频");
    }
    private final Runnable tick=new Runnable(){public void run(){
        if(!resumed)return;
        if(boot!=null&&SystemClock.uptimeMillis()>bootDeadline){PlatformSlot timed=boot;if(!retryPublic(timed)){boot=null;dispose(timed);note("视频准备超时；可切下一条或返回原应用重新选源");}}
        if(coordinator!=null){
            coordinator.tick();
            if(coordinator.state()==State.ACTIVE&&playing&&focusAllowed&&focusHeld&&!serialMode&&!external&&index+1<sources.size()){
                Item next=item(index+1);
                // A timed-out prediction must not create another decoder every tick cycle.
                // Explicit navigation still uses the coordinator's normal bounded fallback.
                if(!next.equals(lastPrediction)){lastPrediction=next;if(canPair(index,index+1))coordinator.prewarm(next);}
            }
        }
        ui.postDelayed(this,50);
    }};
    @Override public boolean supports(Item current,Item next) {
        return resumed&&!serialMode&&!external&&current.revision==epoch&&next.revision==epoch&&find(next)>=0&&canPair(find(current),find(next));
    }
    /** Declaration is a conservative eligibility check, NOT proof of successful concurrent decode. */
    private static boolean declaredDualAvc() {
        if(Build.VERSION.SDK_INT<23)return false;
        try {for(MediaCodecInfo codec:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
            String name=codec.getName().toLowerCase(java.util.Locale.ROOT);
            if(codec.isEncoder()||name.startsWith("omx.google.")||name.startsWith("c2.android."))continue;
            if(Build.VERSION.SDK_INT>=29&&(!codec.isHardwareAccelerated()||codec.isSoftwareOnly()))continue;
            for(String type:codec.getSupportedTypes())if("video/avc".equals(type)){
                MediaCodecInfo.CodecCapabilities caps=codec.getCapabilitiesForType(type);
                if(caps.getMaxSupportedInstances()>=2&&caps.getVideoCapabilities().areSizeAndRateSupported(640,360,30)
                        &&caps.getVideoCapabilities().areSizeAndRateSupported(360,640,30)){
                    android.util.Log.i("TVPlayerLab","dualDeclaration codec="+codec.getName()
                            +" maxInstances="+caps.getMaxSupportedInstances()+" fixtureOnly=true selectedDecoderUnknown=true");
                    return true;
                }
            }
        }}catch(RuntimeException ignored){}return false;
    }
    @Override public Player open(Item item,Ticket ticket) {
        int n=find(item);if(n<0)throw new IllegalArgumentException("unknown local source");
        pruneReleased();
        PlatformSlot slot=new PlatformSlot(this,root,sources.get(n),ticket,this);slots.add(slot);return slot;
    }
    @Override public void ready(PlatformSlot slot,long frame) {
        if(!resumed||!slots.contains(slot)||slot.released())return;
        try{slot.source.requireFresh();}catch(java.io.IOException expired){failed(slot);return;}
        if(slot==boot){
            boot=null;foreground=slot;
            coordinator=new PlaybackHandoff(this,this,SystemClock::uptimeMillis,500,250);
            foregroundTicket=coordinator.adopt(item(index),slot,playing);
            try{present(foregroundTicket,slot,slot.background());coordinator.setAudioAllowed(focusAllowed);}
            catch(RuntimeException error){fatal(Failure.BACKEND);}
        }else if(coordinator!=null&&slot.ticket!=null){
            coordinator.background(slot.ticket,slot.background());
            coordinator.rendered(slot.ticket,slot.output(),frame,slot.heldPosition());
            coordinator.presented(slot.ticket,slot.output(),frame);
        }
    }
    @Override public void failed(PlatformSlot slot) {
        if(!resumed||!slots.contains(slot))return;
        if(retryPublic(slot))return;
        if(slot==boot){boot=null;dispose(slot);note("当前源无法播放；可切下一条或返回原应用重新选源");return;}
        serialMode=true; // one failed concurrent attempt disables prewarming for this Activity session
        if(coordinator!=null)coordinator.unavailable(slot.ticket!=null?slot.ticket:foregroundTicket,Failure.RESOURCE_LIMIT);
        note("预热失败，已停用并行预热；后续使用单播放器");
    }
    @Override public void completed(PlatformSlot slot) {
        if(coordinator!=null&&slot==foreground&&coordinator.ownsForeground(foregroundTicket))navigate(1);
    }
    @Override public void revokeAudio() { for(PlatformSlot slot:slots)slot.audible(false); }
    @Override public void grantAudio(Ticket ticket,Player player) {
        if(!resumed||!focusAllowed)return;
        if(!focusHeld)focusHeld=audio.requestAudioFocus(focusListener,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if(!focusHeld){
            PlaybackHandoff denied=coordinator;int generation=epoch;
            ui.post(()->{if(resumed&&epoch==generation&&coordinator==denied&&denied!=null)denied.setAudioAllowed(false);});return;
        }
        ((PlatformSlot)player).audible(true);
    }
    @Override public void present(Ticket ticket,Player player,Object background) {
        foreground=(PlatformSlot)player;foregroundTicket=ticket;index=find(ticket.item);
        foreground.scene.bringToFront();status.bringToFront();
        note("第 "+(index+1)+" / "+sources.size()+" 条 · "+(sources.get(index).remote!=null?"公开源实验":serialMode||external?"单播放器":"双播放器实验")
                +"\n上下切片 · 确定暂停 · 左右10秒 · 菜单选择本地文件");
    }
    @Override public void presentAsync(Receipt receipt,Ticket ticket,Player player,Object background) {
        PlatformSlot next=(PlatformSlot)player;int generation=epoch;
        present(ticket,player,background);
        // ACK after an actual accepted UI draw, not after prepare/STATE_READY. Does not claim
        // a SurfaceFlinger presentation fence or zero-latency hardware composition.
        ViewTreeObserver.OnDrawListener draw=new ViewTreeObserver.OnDrawListener(){boolean posted;
            public void onDraw(){if(posted)return;posted=true;next.scene.post(()->{
                if(next.scene.getViewTreeObserver().isAlive())next.scene.getViewTreeObserver().removeOnDrawListener(this);
                if(resumed&&epoch==generation&&receipt.isLive()&&coordinator!=null){
                    coordinator.scenePresented(receipt,true);
                    android.util.Log.i("TVPlayerLab","handoffMs="+(SystemClock.uptimeMillis()-requestAt)+" state="+coordinator.state());
                }
            });}
        };
        next.scene.getViewTreeObserver().addOnDrawListener(draw);next.scene.invalidate();
    }
    @Override public boolean cancelPresentation(Receipt receipt,Ticket previous,Player player) {
        if(!resumed)return true; // lifecycle shutdown releases all outputs, queued ACK tests epoch/live
        present(previous,player,null);return true;
    }
    @Override public void fallback(Item target,boolean play,Failure reason) {
        int n=find(target),generation=epoch;serialMode=true;playing=play;
        ui.post(()->{if(resumed&&epoch==generation&&n>=0)start(n);});
    }
    @Override public void fatal(Failure reason) {
        serialMode=true;revokeAudio();note("播放器交接失败，已停止播放；返回后重新打开");
    }
    private void navigate(int direction) {
        int target=index+direction;if(target<0||target>=sources.size()){note("已到列表边界");return;}
        requestAt=SystemClock.uptimeMillis();
        if(coordinator==null){start(target);return;}
        coordinator.request(item(target));
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key=event.getKeyCode();boolean ours=key==19||key==20||key==21||key==22||key==23||key==66||key==82;
        if(!ours)return super.dispatchKeyEvent(event);
        if(event.getAction()!=KeyEvent.ACTION_DOWN||event.getRepeatCount()!=0)return true;
        if(key==19||key==20)navigate(key==20?1:-1);
        else if(key==23||key==66){playing=!playing;if(coordinator!=null)coordinator.setPlaying(playing);}
        else if(key==21||key==22){if(coordinator!=null){coordinator.invalidateWarm();if(foreground!=null)foreground.seek(key==22?10000:-10000);}}
        else chooseFiles();return true;
    }
    private void chooseFiles() {
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        try{startActivityForResult(pick,1);}catch(android.content.ActivityNotFoundException unavailable){note("设备无文件选择器，继续使用内置测试视频");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);if(request!=1||result!=RESULT_OK||data==null)return;
        ArrayList<LocalSource> selected=new ArrayList<>();
        try{if(data.getClipData()!=null){for(int n=0;n<Math.min(32,data.getClipData().getItemCount());n++)selected.add(LocalSource.selected(data.getClipData().getItemAt(n).getUri(),n));}
            else if(data.getData()!=null)selected.add(LocalSource.selected(data.getData(),0));}
        catch(IllegalArgumentException bad){note("只支持主动选择的本地内容文件");return;}
        if(!selected.isEmpty()){inputError=false;sources.clear();sources.addAll(selected);index=0;external=true;}
    }
    private void note(String message){status.setText(message);status.bringToFront();}
    private void pruneReleased(){for(java.util.Iterator<PlatformSlot> i=slots.iterator();i.hasNext();)if(i.next().released())i.remove();}
    private void dispose(PlatformSlot slot){try{slot.release();}catch(RuntimeException failure){serialMode=true;note("资源释放失败，停止并行播放");}}
}
