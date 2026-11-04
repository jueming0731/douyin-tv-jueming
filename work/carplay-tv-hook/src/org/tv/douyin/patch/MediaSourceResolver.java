package org.tv.douyin.patch;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.*;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.net.Proxy;
import java.net.URLEncoder;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Anonymous, same-ID media supplement. Never supplies recommendations or account state. */
public final class MediaSourceResolver {
    /** Public playback context for verified anonymous supplemental media; never an account header. */
    public static final String PUBLIC_MEDIA_REFERER="https://www.douyin.com/";
    private static final Object LOCK=new Object();
    private static final int BODY_LIMIT=1572864,CACHE_LIMIT=16;
    private static final long CACHE_MS=120000,FAILURE_MS=30000,DEADLINE_MS=5000;
    private static final long START_WAIT_MS=1500;
    private static final Map<Object,String> originals=new WeakHashMap<>();
    private static final Map<Object,WeakReference<Object>> originalAwemes=new WeakHashMap<>();
    private static final ArrayList<List<Original>> batches=new ArrayList<>();
    private static VisibleWindow visibleWindow;
    private static final LinkedHashMap<String,Entry> cache=new LinkedHashMap<>(16,.75f,true);
    private static final LinkedHashMap<String,Job> pending=new LinkedHashMap<>();
    private static final LinkedHashMap<String,Original> desired=new LinkedHashMap<>();
    private static WeakReference<Object> currentVideo=new WeakReference<>(null);
    private static String currentId;
    private static boolean currentReady;
    private static long readySession=-1;
    private static volatile long generation;
    private static Job active;
    private static boolean workerRunning;
    private static volatile Object isolatedClient;
    private static volatile Object readinessClient;
    private static final AtomicLong readinessEpoch=new AtomicLong();
    private static final Object ACCOUNT_SCOPE_LOCK=new Object();
    private static String readinessAccount;
    private static volatile String summary="高清源待加载";
    private static final ThreadLocal<Boolean> nativeReplay=new ThreadLocal<>();
    private static PendingPlay waitingPlay;
    private static long playSequence;
    private static volatile long qualityRevision;
    private static RefreshRequest refreshing;
    private static WeakReference<Object> lastRefreshVideo=new WeakReference<>(null);
    private static int lastRefreshQuality;
    private static long lastRefreshSession=-1;
    private MediaSourceResolver(){}

    private static final class Original {
        final String id;final WeakReference<Object> video;
        Original(String id,Object video){this.id=id;this.video=new WeakReference<>(video);}
    }
    /** Only the three actual selected/next adapter rows, never a retained cross-navigation feed. */
    private static final class VisibleWindow {
        final WeakReference<Object> pager,adapter,list;final int index,size,target;
        final ArrayList<WeakReference<Object>> models=new ArrayList<>();final ArrayList<Original> items=new ArrayList<>();
        VisibleWindow(Object pager,Object adapter,Object list,int index,int size,int target,List<Object> rows){
            this.pager=new WeakReference<>(pager);this.adapter=new WeakReference<>(adapter);this.list=new WeakReference<>(list);this.index=index;this.size=size;this.target=target;
            boolean contiguous=true;for(Object row:rows){models.add(new WeakReference<>(row));if(!contiguous)continue;Original source=original(row);if(source==null){contiguous=false;continue;}items.add(source);}
        }
        boolean matches(Object pager,Object adapter,Object list,int index,int size,int target,List<Object> rows){
            if(this.pager.get()!=pager||this.adapter.get()!=adapter||this.list.get()!=list||this.index!=index||this.size!=size||this.target!=target||models.size()!=rows.size())return false;
            for(int i=0;i<rows.size();i++)if(models.get(i).get()!=rows.get(i))return false;return true;
        }
    }
    private static final class Entry {
        final Object video;final long until;
        Entry(Object video,long until){this.video=video;this.until=until;}
    }
    private static final class Job {
        final String id;final WeakReference<Object> original;long started;
        final long readinessScope;final int target;
        RefreshRequest refresh;
        volatile Object call;volatile boolean cancelled,stale,readinessAborted;
        volatile String phase="client";volatile int httpStatus=-1,bytesRead;
        Job(Original source){id=source.id;original=source.video;started=now();observeReadinessAccount();readinessScope=readinessEpoch.get();target=QualityPolicy.getQuality(null);}
        void cancelCall(){Object value=call;if(value!=null)try{value.getClass().getMethod("cancel").invoke(value);}catch(Exception ignored){}}
        void cancel(boolean old){stale|=old;cancelled=true;cancelCall();}
    }
    private static final class PendingPlay {
        final Object manager,aweme,video,previous;final String id,attach;final int position;final float speed;final long sequence,deadline;
        boolean paused; Runnable timeout;
        PendingPlay(Object manager,Object aweme,Object video,Object previous,String id,int position,String attach,float speed,long sequence){this.manager=manager;this.aweme=aweme;this.video=video;this.previous=previous;this.id=id;this.position=position;this.attach=attach;this.speed=speed;this.sequence=sequence;deadline=now()+START_WAIT_MS;}
    }
    /** A single forced same-ID metadata request after the selected representation is exhausted. */
    public interface SourceRefreshCallback { void onComplete(Object freshAddress); }
    private static final class RefreshRequest {
        final Object aweme,video,address;final String id,attach;final int target;final long session,revision,window;
        final SourceRefreshCallback callback;Job job;Runnable timeout;boolean completed;
        RefreshRequest(Object aweme,Object video,Object address,String id,String attach,int target,long session,long revision,long window,SourceRefreshCallback callback){this.aweme=aweme;this.video=video;this.address=address;this.id=id;this.attach=attach;this.target=target;this.session=session;this.revision=revision;this.window=window;this.callback=callback;}
    }
    private static long now(){return System.nanoTime()/1000000L;}
    /** Metadata memory TTL does not extend a server-issued media URL's own lifetime. */
    static boolean sourceExpired(Object video){
        if(video==null)return false;
        try{long expires=video.getClass().getField("cdnUrlExpired").getLong(video);return expires>0&&expires<=System.currentTimeMillis()/1000L;}
        catch(Exception unknown){return false;}
    }
    private static boolean freshEntry(Entry entry){return entry!=null&&entry.until>now()&&!sourceExpired(entry.video);}
    private static Handler main(){return new Handler(Looper.getMainLooper());}
    public static String summary(){return summary;}
    /** Native account mutation hook: invalidates anonymous readiness without reading account data. */
    /** Native account mutation hook (setCurUser/updateCurUser/setLogin/clearUser). updateCurUser also
     * fires on every profile refresh of the SAME account: only a real identity change (logged out,
     * logged in, another uid) starts a new readiness scope, or every refresh would invalidate the
     * video that is playing. */
    public static void onAccountChanged(){observeReadinessAccount();}
    static boolean isReadinessScope(long scope){return observeReadinessAccount()&&scope==readinessEpoch.get();}
    /** Public account identity only, held in memory; never credentials, headers, URLs or logging. */
    private static boolean observeReadinessAccount(){
        String identity=null;
        try{Object manager=Class.forName("com.ss.android.ugc.aweme.profile.api.UserManager").getMethod("inst").invoke(null);
            if(!Boolean.TRUE.equals(invoke(manager,"isLogin")))identity="logged-out";
            else{Object user=invoke(manager,"getCurUser"),uid=user==null?null:invoke(user,"getUid");if(uid instanceof String&&!((String)uid).isEmpty())identity="logged-in:"+(String)uid;}
        }catch(Exception unavailable){/* Unknown account state cannot reuse a former account's readiness. */}
        synchronized(ACCOUNT_SCOPE_LOCK){
            // Unknown (user object briefly null during a refresh, or unreadable): keep the last known
            // account; only a positively different identity is an account change.
            if(identity==null)return readinessAccount!=null;
            if(!identity.equals(readinessAccount)){readinessAccount=identity;readinessEpoch.incrementAndGet();}
            return true;
        }
    }

    /** In-process playback that may replace native w() after the original gate allows a start. */
    interface PlayInterceptor {
        /** A prepared next item may bypass the supplemental-source wait; its source is already selected. */
        boolean prepared(Object aweme);
        boolean intercept(Object manager,Object aweme,int position,String attach,float speed);
        void nativeStop(String attach,String id);
    }
    static volatile PlayInterceptor playInterceptor;
    static long currentReadinessScope(){observeReadinessAccount();return readinessEpoch.get();}
    public static boolean beforePlay(Object manager,Object aweme,int position,String attach,float speed){
        PlayInterceptor interceptor=playInterceptor;
        try{if(interceptor!=null&&interceptor.prepared(aweme)){cancelPendingPlay();if(interceptor.intercept(manager,aweme,position,attach,speed))return true;}}
        catch(RuntimeException unavailable){/* original gate below */}
        if(gatePlay(manager,aweme,position,attach,speed))return true;
        try{return interceptor!=null&&interceptor.intercept(manager,aweme,position,attach,speed);}
        catch(RuntimeException unavailable){return false;}
    }
    /** Short async gate before native w(): original Play executes once, never again after its first frame. */
    private static boolean gatePlay(Object manager,Object aweme,int position,String attach,float speed){
        if(Boolean.TRUE.equals(nativeReplay.get()))return false;
        NativeRequestGuard.onPlayRequested(aweme,attach);
        cancelPendingPlay();
        Original source=original(aweme);
        if(source==null||QualityPolicy.getQuality(null)==QualityPolicy.AUTO||restricted(aweme)||Looper.myLooper()!=Looper.getMainLooper())return false;
        synchronized(LOCK){
            Object video=source.video.get();originals.put(video,source.id);originalAwemes.put(video,new WeakReference<>(aweme));
            requestSources(source);
            Entry ready=cache.get(source.id);if(freshEntry(ready)){telemetry("startGate=skip_cached");return false;}
            // The native preloader already uses our source selector. Its exact supported ORIGINAL
            // choice is enough to start; a supplemental query must not undo that cache's latency gain.
            if(exactOriginalTarget(video,QualityPolicy.getQuality(null))){telemetry("startGate=skip_native_target");return false;}
            long wait=active!=null&&source.id.equals(active.id)?Math.max(0,START_WAIT_MS-(now()-active.started)):START_WAIT_MS;
            if(wait==0)return false; // the feed-fetch background preparation already consumed the startup budget
            Object previous=null;try{previous=manager.getClass().getField("b").get(null);}catch(Exception error){return false;}
            PendingPlay request=new PendingPlay(manager,aweme,video,previous,source.id,position,attach,speed,++playSequence);
            waitingPlay=request;request.timeout=()->finishPlay(request,true);main().postDelayed(request.timeout,wait);
            telemetry("startGate=waiting maxMs="+START_WAIT_MS+" window="+desired.size());return true;
        }
    }
    public static boolean togglePendingPlayback(){synchronized(LOCK){if(waitingPlay==null)return false;waitingPlay.paused=!waitingPlay.paused;return true;}}
    public static boolean hasPendingPlay(){synchronized(LOCK){return waitingPlay!=null;}}
    public static boolean pendingPaused(){synchronized(LOCK){return waitingPlay!=null&&waitingPlay.paused;}}
    public static void cancelPendingPlay(){synchronized(LOCK){PendingPlay p=waitingPlay;waitingPlay=null;playSequence++;if(p!=null&&p.timeout!=null)main().removeCallbacks(p.timeout);}}
    /** Native stop may reference an old holder. Only cancel the matching pending item/scene. */
    public static void onNativeStop(String attach,String id){PlayInterceptor interceptor=playInterceptor;if(interceptor!=null)try{interceptor.nativeStop(attach,id);}catch(RuntimeException ignored){}NativeRequestGuard.cancelCurrent(attach,id);synchronized(LOCK){PendingPlay p=waitingPlay;if(p!=null&&(attach==null||attach.isEmpty()||attach.equals(p.attach))&&(id==null||id.isEmpty()||id.equals(p.id)))cancelPendingPlay();RefreshRequest r=refreshing;if(r!=null&&(attach==null||attach.isEmpty()||attach.equals(r.attach))&&(id==null||id.isEmpty()||id.equals(r.id)))cancelRefreshLocked();}}
    public static void invalidateWindow(){NativeRequestGuard.cancelCurrent();cancelPendingPlay();synchronized(LOCK){readinessEpoch.incrementAndGet();cancelRefreshLocked();generation++;currentVideo.clear();currentId=null;currentReady=false;readySession=-1;visibleWindow=null;batches.clear();desired.clear();pending.clear();if(active!=null)active.cancel(true);}NativePreload.cancel();QualityPolicy.invalidatePlaybackSnapshot();}
    public static void qualityChanged(){NativeRequestGuard.onQualityChanged();NativePreload.cancel();PendingPlay p;boolean automatic=QualityPolicy.getQuality(null)==QualityPolicy.AUTO;synchronized(LOCK){qualityRevision++;readinessEpoch.incrementAndGet();if(active!=null&&"readiness".equals(active.phase)){active.readinessAborted=true;active.cancelCall();}cancelRefreshLocked();p=waitingPlay;if(automatic)clearSourceRequests();}if(p!=null&&automatic)main().post(()->finishPlay(p,false));else if(!automatic)prefetchNextMedia();}

    /** Same original item/session only. The existing worker and one five-second deadline bound it. */
    public static boolean refreshCurrentSources(Object expectedAweme,Object expectedVideo,int expectedQuality,long expectedSession,Object failedAddress,Set<String> failedUrls,SourceRefreshCallback callback){
        if(Looper.myLooper()!=Looper.getMainLooper()||expectedAweme==null||expectedVideo==null||failedAddress==null||callback==null||expectedQuality==QualityPolicy.AUTO)return false;
        Original source=original(expectedAweme);if(source==null||source.video.get()!=expectedVideo)return false;
        String attach;try{Object raw=Class.forName("f.b.a.a.a.q0.e.o").getField("d").get(null);attach=raw instanceof String?(String)raw:"";}catch(Exception unknown){return false;}
        RefreshRequest request; synchronized(LOCK){request=new RefreshRequest(expectedAweme,expectedVideo,failedAddress,source.id,attach,expectedQuality,expectedSession,qualityRevision,generation,callback);}
        if(!refreshIdentityMatches(request))return false;
        // No cross-lock callbacks or selector mutations: failed URLs are recorded before admission.
        QualityPolicy.rememberFailedUrls(expectedVideo,expectedQuality,failedUrls);
        synchronized(LOCK){
            if(refreshing!=null||request.revision!=qualityRevision||request.window!=generation||lastRefreshVideo.get()==expectedVideo&&lastRefreshQuality==expectedQuality&&lastRefreshSession==expectedSession)return false;
            lastRefreshVideo=new WeakReference<>(expectedVideo);lastRefreshQuality=expectedQuality;lastRefreshSession=expectedSession;
            cache.remove(source.id);if(active!=null)active.cancel(true);
            request.job=new Job(source);request.job.refresh=request;refreshing=request;
            originals.put(expectedVideo,source.id);originalAwemes.put(expectedVideo,new WeakReference<>(expectedAweme));
            requestSources(source,false);
            request.timeout=()->finishRefresh(request,null,true);main().postDelayed(request.timeout,DEADLINE_MS);startWorker();
        }
        telemetry("mediaRefresh=started");return true;
    }
    private static boolean refreshIdentityMatches(RefreshRequest request){
        if(request.revision!=qualityRevision||request.window!=generation||QualityPolicy.getQuality(null)!=request.target||restricted(request.aweme)||!QualityPolicy.isPlaybackSession(request.video,request.session))return false;
        try{return Class.forName("f.b.a.a.a.q0.e.o").getField("b").get(null)==request.aweme&&invoke(request.aweme,"getVideo")==request.video;}catch(Exception unavailable){return false;}
    }
    /** Caller owns LOCK; cancellation never invokes a consumer or a source selector. */
    private static void cancelRefreshLocked(){
        RefreshRequest request=refreshing;if(request==null)return;refreshing=null;request.completed=true;
        if(request.timeout!=null)main().removeCallbacks(request.timeout);
        if(request.job!=null){request.job.cancel(true);if(pending.get(request.id)==request.job)pending.remove(request.id);}
    }
    private static void finishRefresh(RefreshRequest request,Object freshVideo,boolean timeout){
        if(Looper.myLooper()!=Looper.getMainLooper()){main().post(()->finishRefresh(request,freshVideo,timeout));return;}
        synchronized(LOCK){if(refreshing!=request||request.completed)return;}
        boolean valid=refreshIdentityMatches(request);Object selected=null;
        synchronized(LOCK){
            if(refreshing!=request||request.completed)return;
            refreshing=null;request.completed=true;if(request.timeout!=null)main().removeCallbacks(request.timeout);
            if(timeout)request.job.cancel(true);
            if(valid){Object usable=!timeout&&!sourceExpired(freshVideo)?freshVideo:null;cache.put(request.id,new Entry(usable,now()+(usable==null?FAILURE_MS:CACHE_MS)));while(cache.size()>CACHE_LIMIT)cache.remove(cache.keySet().iterator().next());LOCK.notifyAll();}
        }
        if(!valid){telemetry("mediaRefresh=stale");return;}
        if(!timeout&&freshVideo!=null&&!sourceExpired(freshVideo))selected=QualityPolicy.selectRecoveryAddress(request.video,request.target,request.address);
        // Metadata may contain only old signatures or a different representation. Neither is a retry.
        if(!refreshIdentityMatches(request))return;
        telemetry("mediaRefresh="+(selected!=null?"ready":timeout?"timeout":"unavailable"));
        try{request.callback.onComplete(selected);}catch(Exception error){telemetry("mediaRefresh=callback_error cause="+failureClass(error));}
    }
    private static void finishPlay(PendingPlay request,boolean timeout){
        if(Looper.myLooper()!=Looper.getMainLooper()){main().post(()->finishPlay(request,timeout));return;}
        synchronized(LOCK){if(waitingPlay!=request||request.sequence!=playSequence)return;waitingPlay=null;if(request.timeout!=null)main().removeCallbacks(request.timeout);}
        try{
            Object current=request.manager.getClass().getField("b").get(null);
            if(current!=request.previous&&current!=request.aweme){telemetry("startGate=stale");return;}
            if(request.paused)QualityPolicy.pauseAfterStart(request.aweme);
            nativeReplay.set(true);
            long nativeStarted=now(),queueWait=nativeStarted-(request.deadline-START_WAIT_MS);
            request.manager.getClass().getMethod("w",request.aweme.getClass(),int.class,String.class,float.class).invoke(request.manager,request.aweme,request.position,request.attach,request.speed);
            telemetry("startGate="+(timeout?"timeout_native_fallback":"ready")+" originalPlay=1 waitedMs="+Math.max(0,now()-(request.deadline-START_WAIT_MS))+" queueWaitMs="+Math.max(0,queueWait)+" nativeCallMs="+Math.max(0,now()-nativeStarted));
        }catch(Exception error){telemetry("startGate=delegate_error cause="+failureClass(error));}finally{nativeReplay.remove();}
    }
    private static void onResolved(Object video,String id){
        main().post(()->{PendingPlay request;synchronized(LOCK){request=waitingPlay;}
            if(request!=null&&request.video==video&&request.id.equals(id))finishPlay(request,false);
            prefetchNextMedia();
        });
    }
    public static void onFirstFrameReady(Object video,long session){synchronized(LOCK){if(video==null||video!=currentVideo.get()||!QualityPolicy.isRenderedSession(video,session))return;currentReady=true;readySession=session;}prefetchNextMedia();}
    static boolean canPreload(Object video){synchronized(LOCK){if(QualityPolicy.getQuality(null)==QualityPolicy.AUTO||restrictedVideo(video))return false;Object current=currentVideo.get();Original following=current==null?null:next(current);return currentReady&&QualityPolicy.isRenderedSession(current,readySession)&&following!=null&&following.video.get()==video&&(sourcesSettled(video)||exactOriginalTarget(video,QualityPolicy.getQuality(null)));}}
    private static void prefetchNextMedia(){
        Object video; synchronized(LOCK){video=currentVideo.get();Original following=video==null?null:next(video);video=following==null?null:following.video.get();if(video!=null&&restrictedVideo(video))video=null;}
        if(video!=null&&canPreload(video))NativePreload.offer(video);else NativePreload.cancel();
    }
    /** No codec enumeration, address mutation or network work on the key/play thread. */
    private static boolean exactOriginalTarget(Object video,int target){
        if(sourceExpired(video))return false;
        if(target!=QualityPolicy.HD&&target!=QualityPolicy.FULL_HD&&target!=QualityPolicy.QHD)return false;
        if(QualityPolicy.hasExactPreparedNative(video,target))return true;
        QualityPolicy.SelectionDiagnostics value=QualityPolicy.diagnosticsFor(video);
        if(value==null||value.requestedTarget!=target||value.selected==null||!("selected".equals(value.result)||"selected_primary".equals(value.result)))return false;
        return Math.min(value.selected.width,value.selected.height)==target;
    }

    /** The ACCOUNT's own native playback (cookies, native transport) may play private and
     * friends-only works like the original player does; only removed items stop it. The privacy
     * restriction ({@link #restricted}) still keeps anonymous supplements away from private items. */
    static boolean restrictedForPlayer(Object aweme){return aweme==null||removed(aweme);}
    private static boolean removed(Object aweme){
        try{Object type=invoke(aweme,"getAwemeType");if(type instanceof Number&&((Number)type).intValue()<0)return true;}catch(Exception ignored){}
        try{Object status=invoke(aweme,"getStatus");return status!=null&&Boolean.TRUE.equals(invoke(status,"isDelete"));}catch(Exception ignored){return false;}
    }
    /** The dual player shows {@code aweme}: the same "playing now" record native playback keeps, so
     * feed page loads keep the current row's lookups instead of retargeting (no requests here). */
    static void noteForeground(Object aweme){
        Original source=original(aweme);if(source==null)return;Object video=source.video.get();if(video==null)return;
        synchronized(LOCK){if(currentVideo.get()!=video||!source.id.equals(currentId)){generation++;currentVideo=new WeakReference<>(video);currentId=source.id;}originals.put(video,source.id);originalAwemes.put(video,new WeakReference<>(aweme));}
    }
    static NativePlaybackSource nativePlayerSource(Object aweme,long scope)throws Exception{
        if(Looper.myLooper()!=Looper.getMainLooper()||restrictedForPlayer(aweme)||!isReadinessScope(scope))return null;
        Object video=invoke(aweme,"getVideo");if(video==null)return null;Object address=QualityPolicy.selectAddress(video);
        // No selection at the chosen quality (capability filter, play_addr-only item, selection
        // error): the shipped choice, exactly what the original player would play.
        if(address==null)address=invoke(video,"getProperPlayAddr");
        return address==null?null:new NativePlaybackSource(aweme,video,address,scope);
    }
    static List<NativePlaybackSource> beginNativePlayerWindow(Object pager){
        List<NativePlaybackSource> before=nativePlaybackWindow(pager);if(before.isEmpty())return before;
        Object expected=before.get(0).aweme;
        invalidateWindow(); // Stop former preloads, then bind NEW inputs to the new scope.
        List<NativePlaybackSource> after=nativePlaybackWindow(pager);
        return !after.isEmpty()&&after.get(0).aweme==expected?after:java.util.Collections.emptyList();
    }
    /** Same-process source window, including ORIGINAL/AUTO models. No header export or API replacement. */
    static List<NativePlaybackSource> nativePlaybackWindow(Object pager){
        ArrayList<NativePlaybackSource> result=new ArrayList<>();
        try{
            if(pager==null||Looper.myLooper()!=Looper.getMainLooper()||!observeReadinessAccount()||!"androidx.viewpager2.widget.ViewPager2".equals(pager.getClass().getName()))return result;
            Object adapter=invoke(pager,"getAdapter");Class<?> type=Class.forName("f.b.a.a.a.d.g.n");
            if(adapter==null||!type.isInstance(adapter)||type.getField("b").get(adapter)!=pager)return result;
            Object raw=type.getField("a").get(adapter);if(!(raw instanceof List))return result;
            List<?> rows=(List<?>)raw;int index=((Number)invoke(pager,"getCurrentItem")).intValue();
            if(index<0||index>=rows.size()||rows.get(index)!=Class.forName("f.b.a.a.a.q0.e.o").getField("b").get(null))return result;
            long scope=readinessEpoch.get();
            for(int n=index;n<rows.size()&&result.size()<3;n++){
                NativePlaybackSource source=nativePlayerSource(rows.get(n),scope);if(source==null)break;result.add(source);
            }
        }catch(Exception unavailable){/* Preserve the original player when the first row is unavailable. */}
        return result;
    }

    /** Snapshot current and contiguous next native rows; no new feed, network request or account export. */
    static List<PublicPlaybackSource> publicPlaybackWindow(Object pager)throws ReflectiveOperationException {
        ArrayList<PublicPlaybackSource> result=new ArrayList<>();
        try {
            if(Looper.myLooper()!=Looper.getMainLooper()||!"androidx.viewpager2.widget.ViewPager2".equals(pager.getClass().getName()))return result;
            Object adapter=invoke(pager,"getAdapter");Class<?> type=Class.forName("f.b.a.a.a.d.g.n");
            if(adapter==null||!type.isInstance(adapter)||type.getField("b").get(adapter)!=pager)return result;
            Object raw=type.getField("a").get(adapter);if(!(raw instanceof List))return result;
            List<?> rows=(List<?>)raw;int index=((Number)invoke(pager,"getCurrentItem")).intValue();
            Object current=Class.forName("f.b.a.a.a.q0.e.o").getField("b").get(null);
            if(index<0||index>=rows.size()||rows.get(index)!=current)return result;
            for(int n=index;n<rows.size()&&result.size()<3;n++){
                Object aweme=rows.get(n);if(restricted(aweme))break;
                Object video=invoke(aweme,"getVideo"),address=QualityPolicy.selectAddress(video);
                // Provenance comes from the existing resolver, never from URI shape or a caller flag.
                if(address==null||!QualityPolicy.isSupplementAddress(address)||!"URL_MP4".equals(String.valueOf(invoke(address,"getSourceType"))))break;
                long expires=address.getClass().getField("cdnUrlExpired").getLong(address);
                if(expires<=System.currentTimeMillis()/1000L)break;
                Object list=invoke(address,"getUrlList");if(!(list instanceof List))break;
                ArrayList<String> urls=new ArrayList<>();for(Object value:(List<?>)list){
                    if(value instanceof String&&!urls.contains(value))try{
                        new PublicPlaybackSource(String.valueOf(invoke(aweme,"getAid")),java.util.Collections.singletonList((String)value),expires,"",0,0,0);
                        urls.add((String)value);
                    }catch(IllegalArgumentException notDirect){}if(urls.size()==2)break;
                }
                if(urls.isEmpty())break;
                QualityPolicy.SelectionDiagnostics d=QualityPolicy.diagnosticsFor(video);QualityPolicy.SourceInfo info=d==null?null:d.selected;
                result.add(new PublicPlaybackSource(String.valueOf(invoke(aweme,"getAid")),urls,expires,
                    info==null?"":info.hevc?"video/hevc":"video/avc",info==null?0:info.width,info==null?0:info.height,info==null?0:info.fps));
            }
        }catch(Exception unavailable){/* An incomplete candidate ends the contiguous window. */}
        return result;
    }

    /** Registration only: no network work, mutation, filtering, or reordering of the original feed. */
    public static void registerFeed(List<?> awemes){
        if(awemes==null)return;ArrayList<Original> batch=new ArrayList<>();
        synchronized(LOCK){
            for(Object aweme:awemes){Original original=original(aweme);if(original!=null){originals.put(original.video.get(),original.id);originalAwemes.put(original.video.get(),new WeakReference<>(aweme));batch.add(original);if(batch.size()==32)break;}}
            if(!batch.isEmpty()){batches.add(batch);while(batches.size()>4)batches.remove(0);}
        }
    }
    /** Called only for the visible, unblocked native pager by TvControls. No layout mutation,
     * codec enumeration, HTTP or waiting on this thread. A just-moved pager is ignored until
     * the original current Aweme agrees; observing it never grants first-frame permission. */
    public static void prepareVisibleWindow(Object pager){
        if(pager==null||Looper.myLooper()!=Looper.getMainLooper()||QualityPolicy.getQuality(null)==QualityPolicy.AUTO)return;
        try{
            if(!"androidx.viewpager2.widget.ViewPager2".equals(pager.getClass().getName()))return;
            Object adapter=invoke(pager,"getAdapter");Class<?> nativeAdapter=Class.forName("f.b.a.a.a.d.g.n");
            if(adapter==null||!nativeAdapter.isInstance(adapter)||nativeAdapter.getField("b").get(adapter)!=pager)return;
            Object raw=nativeAdapter.getField("a").get(adapter);if(!(raw instanceof List))return;List<?> rows=(List<?>)raw;
            int index=((Number)invoke(pager,"getCurrentItem")).intValue(),size=rows.size();if(index<0||index>=size)return;
            ArrayList<Object> selected=new ArrayList<>(3);for(int i=index;i<size&&selected.size()<3;i++)selected.add(rows.get(i));
            Object current=Class.forName("f.b.a.a.a.q0.e.o").getField("b").get(null);
            if(selected.get(0)!=current||restricted(current))return;
            int target=QualityPolicy.getQuality(null);
            synchronized(LOCK){
                if(visibleWindow!=null&&visibleWindow.matches(pager,adapter,raw,index,size,target,selected)&&visibleSourcesReadyOrPending(visibleWindow))return;
                VisibleWindow window=new VisibleWindow(pager,adapter,raw,index,size,target,selected);if(window.items.isEmpty())return;
                visibleWindow=window;
                for(int i=0;i<window.items.size();i++){Original source=window.items.get(i);originals.put(source.video.get(),source.id);originalAwemes.put(source.video.get(),window.models.get(i));}
                Original first=window.items.get(0);Object video=first.video.get();long retained=QualityPolicy.retainedRenderedSession(video);
                if(retained>=0&&QualityPolicy.isRenderedSession(video,retained)){
                    if(currentVideo.get()!=video||!first.id.equals(currentId)){generation++;currentVideo=new WeakReference<>(video);currentId=first.id;}
                    currentReady=true;readySession=retained;
                }
                requestSources(window.items.get(0));
            }
            prefetchNextMedia();
        }catch(Exception unavailable){/* Unknown/native non-video adapters retain their own behavior. */}
    }
    /** Same three object identities can stay visible longer than the metadata TTL. */
    private static boolean visibleSourcesReadyOrPending(VisibleWindow window){
        for(Original source:window.items){Object video=source.video.get();if(video==null||restrictedVideo(video))continue;
            Entry ready=cache.get(source.id);if(freshEntry(ready)||exactOriginalTarget(video,window.target))continue;
            if(active!=null&&!active.cancelled&&source.id.equals(active.id)||pending.containsKey(source.id))continue;
            return false;
        }return true;
    }
    /** Run before publishing an original feed page. Only its existing background fetch thread may wait. */
    public static void prepareFeed(List<?> awemes){prepareFeed(awemes,true);}
    /** Other original feed types keep their response latency: metadata prewarm never adds the initial gate wait. */
    public static void prepareRelatedFeed(List<?> awemes){prepareFeed(awemes,false);}
    private static void prepareFeed(List<?> awemes,boolean waitForFirst){
        registerFeed(awemes);if(awemes==null||QualityPolicy.getQuality(null)==QualityPolicy.AUTO)return;
        // Existing returned metadata only. No HTTP, source mutation, list filtering or codec enumeration on UI.
        if(Looper.myLooper()!=Looper.getMainLooper()){
            int target=QualityPolicy.getQuality(null);
            for(Object aweme:awemes){Original source=original(aweme);if(source!=null&&!restricted(aweme))QualityPolicy.prepareExisting(source.video.get(),target);}
        }
        Original first=null;synchronized(LOCK){
            Object playing=currentVideo.get();if(playing!=null&&currentId!=null){requestSources(new Original(currentId,playing));return;}
            for(Object aweme:awemes){Original candidate=original(aweme);if(candidate!=null&&!restricted(aweme)){first=candidate;break;}}
            if(first==null)return;requestSources(first);if(exactOriginalTarget(first.video.get(),QualityPolicy.getQuality(null)))return;
        }
        if(!waitForFirst||Looper.myLooper()==Looper.getMainLooper())return;
        long deadline=now()+START_WAIT_MS;synchronized(LOCK){while(now()<deadline){if(QualityPolicy.getQuality(null)==QualityPolicy.AUTO)break;Entry entry=cache.get(first.id);if(freshEntry(entry)||exactOriginalTarget(first.video.get(),QualityPolicy.getQuality(null)))break;try{LOCK.wait(Math.max(1,deadline-now()));}catch(InterruptedException error){Thread.currentThread().interrupt();break;}}}
    }
    private static Original original(Object aweme){
        try{if(aweme==null)return null;Object id=invoke(aweme,"getAid"),video=invoke(aweme,"getVideo");return id instanceof String&&validId((String)id)&&video!=null?new Original((String)id,video):null;}catch(Exception ignored){return null;}
    }
    private static boolean validId(String id){return id!=null&&id.matches("[0-9]{1,32}");}
    /** Unknown native status is left to the original checks; an explicit restriction always wins. */
    private static boolean restricted(Object aweme){
        if(aweme==null)return false;
        try{Object type=invoke(aweme,"getAwemeType");if(type instanceof Number&&((Number)type).intValue()<0)return true;}catch(Exception ignored){}
        try{Object status=invoke(aweme,"getStatus");if(status==null)return false;
            if(Boolean.TRUE.equals(invoke(status,"isDelete"))||Boolean.TRUE.equals(invoke(status,"isPrivate")))return true;
            Object privacy=invoke(status,"getPrivateStatus");return privacy instanceof Number&&((Number)privacy).intValue()!=0;
        }catch(Exception ignored){return false;}
    }
    private static boolean restrictedVideo(Object video){WeakReference<Object> owner=originalAwemes.get(video);return owner!=null&&restricted(owner.get());}
    private static Original next(Object video){
        String id=originals.get(video);
        if(visibleWindow!=null)for(int i=0;i<visibleWindow.items.size();i++){
            Original item=visibleWindow.items.get(i);if(item.video.get()==video||(id!=null&&id.equals(item.id)))return i+1<visibleWindow.items.size()?visibleWindow.items.get(i+1):null;
        }
        for(int b=batches.size()-1;b>=0;b--){List<Original> batch=batches.get(b);for(int i=0;i<batch.size();i++)if(batch.get(i).video.get()==video||(id!=null&&id.equals(batch.get(i).id))){
            if(i+1<batch.size())return batch.get(i+1);
            if(b+1<batches.size()&&!batches.get(b+1).isEmpty())return batches.get(b+1).get(0);
            return null;
        }}
        return null;
    }
    /** Called after the original player starts a clip. At most current + two original next clips are wanted. */
    public static void onPlaybackStarted(Object video){
        if(video==null)return;
        synchronized(LOCK){
            // Every native prepare is a new playback session, even when quality reload reuses
            // exactly the same Video object. Its old rendered-frame permission cannot survive.
            currentReady=false;readySession=-1;NativePreload.cancel();
            String id=originals.get(video);
            if(id==null)try{Object aweme=Class.forName("f.b.a.a.a.q0.e.o").getField("b").get(null);Original source=original(aweme);if(source!=null&&source.video.get()==video){id=source.id;originals.put(video,id);originalAwemes.put(video,new WeakReference<>(aweme));}}catch(Exception ignored){}
            if(id==null)return;
            if(currentVideo.get()!=video||!id.equals(currentId)){generation++;currentVideo=new WeakReference<>(video);currentId=id;}
            requestSources(new Original(id,video));
        }
        prefetchNextMedia();
    }
    private static void requestSources(Original first){requestSources(first,true);}
    private static void requestSources(Original first,boolean start){
        // AUTO delegates to the native selector/preloader; none of these anonymous media
        // results can be selected, so do not spend the network worker or install cooldowns.
        if(QualityPolicy.getQuality(null)==QualityPolicy.AUTO){clearSourceRequests();return;}
        desired.clear();Object video=first.video.get();if(refreshing!=null&&(refreshing.video!=video||!refreshing.id.equals(first.id)))cancelRefreshLocked();if(video!=null&&!restrictedVideo(video))desired.put(first.id,first);
        Original following=video==null?null:next(video);for(int i=0;i<2&&following!=null;i++){Object nextVideo=following.video.get();if(nextVideo==null)break;if(!first.id.equals(following.id)&&!restrictedVideo(nextVideo))desired.put(following.id,following);following=next(nextVideo);}
        pending.clear();
        Entry firstCached=cache.get(first.id);boolean firstReady=freshEntry(firstCached);
        // A background lookahead request may still be wanted, but must not hold an uncached
        // foreground item behind its network timeout. Requeue it after the new current item.
        if(active!=null&&!active.cancelled){
            if("readiness".equals(active.phase)&&first.id.equals(active.id)){active.readinessAborted=true;active.cancelCall();}
            boolean outside=!desired.containsKey(active.id),networkPending=!"parse".equals(active.phase);
            boolean unnecessary=active.refresh==null&&exactOriginalTarget(active.original.get(),QualityPolicy.getQuality(null));
            boolean foregroundBlocked=!firstReady&&!exactOriginalTarget(video,QualityPolicy.getQuality(null))&&!first.id.equals(active.id);
            // Once response bytes are complete, preserve its short parse/capability pass instead
            // of discarding useful metadata and issuing the same wanted request again.
            if(outside||networkPending&&(unnecessary||foregroundBlocked))active.cancel(true);
        }
        for(Original source:desired.values())enqueue(source);if(start)startWorker();
    }
    /** Caller owns LOCK. Keep already cached metadata; changing a preference must not clear media caches. */
    private static void clearSourceRequests(){desired.clear();pending.clear();if(active!=null)active.cancel(true);LOCK.notifyAll();}
    private static void enqueue(Original source){
        RefreshRequest request=refreshing;if(request!=null&&request.id.equals(source.id)&&request.video==source.video.get()){
            if(active!=request.job&&!request.completed&&!request.job.cancelled)pending.put(source.id,request.job);return;
        }
        Entry existing=cache.get(source.id);if(freshEntry(existing))return;
        // If native prefetch already proved the requested fixed resolution, spend the single
        // resolver worker on the remaining lookahead gap instead of duplicating media discovery.
        if(exactOriginalTarget(source.video.get(),QualityPolicy.getQuality(null)))return;
        if(active!=null&&source.id.equals(active.id)&&!active.cancelled)return;
        pending.put(source.id,new Job(source));
    }
    private static void startWorker(){
        if(workerRunning||pending.isEmpty())return;workerRunning=true;
        Thread worker=new Thread(MediaSourceResolver::work,"TVMediaSources");worker.setDaemon(true);worker.start();
    }
    private static boolean sourcesSettled(Object video){synchronized(LOCK){String id=originals.get(video);Entry entry=id==null?null:cache.get(id);return freshEntry(entry);}}
    /** Pure memory read. The synchronous native source selector never performs HTTP. */
    public static Object cachedVideo(Object originalVideo){
        synchronized(LOCK){String id=originals.get(originalVideo);if(restrictedVideo(originalVideo))return null;Entry value=id==null?null:cache.get(id);return freshEntry(value)?value.video:null;}
    }
    private static void work(){
        while(true){Job job;synchronized(LOCK){if(pending.isEmpty()){active=null;workerRunning=false;return;}Iterator<Job> jobs=pending.values().iterator();job=jobs.next();jobs.remove();job.started=now();active=job;}
            Object video=null;String result="failed",cause="none",site="none";Runnable timeout=()->job.cancel(false);Handler handler=main();handler.postDelayed(timeout,DEADLINE_MS);
            try{if(!job.cancelled&&job.original.get()!=null){video=fetch(job);if(sourceExpired(video)){video=null;result="expired";}else{if(video!=null&&!job.cancelled){QualityPolicy.prepareSupport(video);prepareReadiness(job,video);}result=video==null?"no_same_id":"resolved";}}}catch(Exception error){result=job.cancelled?"cancelled":"failed";cause=failureClass(error);site=failureLocation(error);}
            finally{handler.removeCallbacks(timeout);job.call=null;}
            final Object resolved=job.cancelled?null:video;final Object originalVideo;boolean publish;
            synchronized(LOCK){
                Original wanted=desired.get(job.id);publish=job.refresh==null&&!job.stale&&wanted!=null&&wanted.video.get()!=null;
                originalVideo=wanted==null?null:wanted.video.get();
                if(publish){cache.put(job.id,new Entry(resolved,now()+(resolved==null?FAILURE_MS:CACHE_MS)));while(cache.size()>CACHE_LIMIT)cache.remove(cache.keySet().iterator().next());summary=resolved==null?"高清源暂不可用":"高清源已就绪";}
                if(active==job)active=null;LOCK.notifyAll();
            }
            telemetry("mediaResolve="+(publish?result:"discarded")+" phase="+job.phase+" cause="+cause+" site="+site+" http="+job.httpStatus+" bytes="+job.bytesRead+" elapsedMs="+(now()-job.started));
            if(job.refresh!=null)main().post(()->finishRefresh(job.refresh,resolved,false));
            if(publish)onResolved(originalVideo,job.id);
        }
    }
    /** Future public supplements only. No account request is replayed or classified by this probe. */
    private static boolean readinessCurrent(Job job){
        if(job.refresh!=null||job.cancelled||job.readinessAborted||!isReadinessScope(job.readinessScope)||job.target!=QualityPolicy.getQuality(null)||now()-job.started>DEADLINE_MS-100)return false;
        synchronized(LOCK){Original wanted=desired.get(job.id);return wanted!=null&&wanted.video.get()==job.original.get()&&!restrictedVideo(wanted.video.get())&&!desired.isEmpty()&&!desired.keySet().iterator().next().equals(job.id)&&currentVideo.get()!=job.original.get();}
    }
    @SuppressWarnings("unchecked")
    private static void prepareReadiness(Job job,Object supplement){
        if(!readinessCurrent(job)||now()-job.started>DEADLINE_MS-2600)return;
        try{
            Object address=QualityPolicy.selectReadinessAddress(job.original.get(),supplement,job.target);if(address==null)return;
            Object raw=invoke(address,"getUrlList");if(!(raw instanceof List))return;ArrayList<String> urls=new ArrayList<>((List<String>)raw);
            long expires=supplement.getClass().getField("cdnUrlExpired").getLong(supplement);job.phase="readiness";
            CandidateReadiness.Result result=CandidateReadiness.check(urls,expires,job.readinessScope,new CandidateReadiness.Probe(){
                public boolean isCurrent(){return readinessCurrent(job);}
                public boolean probe(String url)throws Exception{return probeMedia(job,url);}
            });
            synchronized(LOCK){if(result.usableUrl!=null&&!result.stale&&!result.expired&&readinessCurrent(job))QualityPolicy.recordReadyAddress(address,result.usableUrl,job.readinessScope,result.validUntilElapsedMillis,expires);}
            telemetry("mediaReadiness="+(result.stale?"stale":result.expired?"expired":result.usableUrl!=null?"ready":"unconfirmed")+" attempts="+result.attempted);
        }catch(Exception unavailable){telemetry("mediaReadiness=unavailable cause="+failureClass(unavailable));}
        finally{job.call=null;job.phase="parse";}
    }
    /** One exact issued URL, no cookies/auth, redirects, query reconstruction or full video download. */
    private static boolean probeMedia(Job job,String url)throws Exception{
        if(!readinessCurrent(job))return false;Class<?> builderType=Class.forName("bb.a0$a"),requestType=Class.forName("bb.a0");Object builder=builderType.getConstructor().newInstance();builderType.getMethod("d",String.class).invoke(builder,url);
        Method header=builderType.getMethod("b",String.class,String.class);header.invoke(builder,"Range","bytes=0-1023");header.invoke(builder,"Accept","video/*");header.invoke(builder,"Accept-Encoding","identity");header.invoke(builder,"Referer",PUBLIC_MEDIA_REFERER);
        Object request=builderType.getMethod("a").invoke(builder),client=readinessClient();Object call=client.getClass().getMethod("a",requestType).invoke(client,request);job.call=call;
        if(!readinessCurrent(job)){job.cancelCall();return false;}Object response=null;Handler handler=main();Runnable timeout=()->{try{call.getClass().getMethod("cancel").invoke(call);}catch(Exception ignored){}};handler.postDelayed(timeout,1200);
        try{
            response=call.getClass().getMethod("c").invoke(call);if(response.getClass().getField("j").getInt(response)!=206||!readinessCurrent(job))return false;
            Object headers=response.getClass().getField("p").get(response);Method get=headers.getClass().getMethod("b",String.class);String type=(String)get.invoke(headers,"Content-Type"),range=(String)get.invoke(headers,"Content-Range");
            if(type==null||!type.toLowerCase(Locale.ROOT).startsWith("video/")||range==null||!range.matches("bytes 0-[0-9]{1,4}/([0-9]+|\\*)"))return false;
            int end=Integer.parseInt(range.substring(8,range.indexOf('/')));if(end<0||end>1023)return false;
            Object body=response.getClass().getField("t").get(response);if(body==null)return false;Class<?> bodyType=Class.forName("bb.g0");long length=((Number)bodyType.getMethod("b").invoke(body)).longValue();if(length>1024)return false;
            InputStream input=(InputStream)bodyType.getMethod("a").invoke(body);byte[] buffer=new byte[1024];int read=0,n;while(read<buffer.length&&(n=input.read(buffer,read,buffer.length-read))!=-1){read+=n;if(!readinessCurrent(job))return false;}
            return read==end+1&&read>0&&readinessCurrent(job);
        }finally{handler.removeCallbacks(timeout);job.call=null;if(response instanceof Closeable)((Closeable)response).close();}
    }
    /** Bounded cause inspection; messages and stack traces can contain request URLs or private IDs. */
    private static String failureClass(Throwable error){
        Throwable deepest=error;for(int i=0;i<8;i++){Throwable next=deepest.getCause();if(next==null||next==deepest)break;deepest=next;}
        return deepest.getClass().getName();
    }
    /** Code locations only: never exception messages, request URLs, headers, or private IDs. */
    private static String failureLocation(Throwable error){
        Throwable deepest=error;for(int i=0;i<8;i++){Throwable next=deepest.getCause();if(next==null||next==deepest)break;deepest=next;}
        StringBuilder value=new StringBuilder();StackTraceElement[] frames=deepest.getStackTrace();
        for(int i=0;i<Math.min(4,frames.length);i++){if(i>0)value.append('|');StackTraceElement frame=frames[i];value.append(frame.getClassName()).append('#').append(frame.getMethodName()).append(':').append(frame.getLineNumber());}
        return value.length()==0?"unavailable":value.toString();
    }
    private static Object fetch(Job job)throws Exception{
        job.phase="client";Object client=client();job.phase="request";Class<?> requestBuilder=Class.forName("bb.a0$a"),requestType=Class.forName("bb.a0");Object builder=requestBuilder.getConstructor().newInstance();
        String query="aid=6383&type=0&max_cursor=0&min_cursor=0&count=1&volume=0&pull_type=0&need_relieve_aweme=0&is_landscape=0&version_code=9902002&version_name=9.9.2002&device_platform=android&os_api=30&aweme_id="+URLEncoder.encode(job.id,"UTF-8");
        requestBuilder.getMethod("d",String.class).invoke(builder,"https://aweme.snssdk.com/aweme/v1/external_feed/?"+query);
        Method header=requestBuilder.getMethod("b",String.class,String.class);
        header.invoke(builder,"User-Agent","NativeTV/0.1 (Android; personal media client)");header.invoke(builder,"Accept","application/json");header.invoke(builder,"Cache-Control","no-cache");
        Object request=requestBuilder.getMethod("a").invoke(builder);Object call=client.getClass().getMethod("a",requestType).invoke(client,request);job.call=call;
        if(job.cancelled){job.cancel(job.stale);return null;}
        Object response=null;
        try{job.phase="execute";response=call.getClass().getMethod("c").invoke(call);int status=response.getClass().getField("j").getInt(response);job.httpStatus=status;if(status!=200)throw new IOException("http_status");job.phase="read";
            Object body=response.getClass().getField("t").get(response);if(body==null)throw new IOException("empty_body");Class<?> bodyType=Class.forName("bb.g0");long size=((Number)bodyType.getMethod("b").invoke(body)).longValue();if(size>BODY_LIMIT)throw new IOException("body_limit");
            InputStream input=(InputStream)bodyType.getMethod("a").invoke(body);ByteArrayOutputStream output=new ByteArrayOutputStream(32768);byte[] bytes=new byte[8192];int length;
            while((length=input.read(bytes))!=-1){job.bytesRead+=length;if(job.cancelled||now()-job.started>DEADLINE_MS)throw new IOException("deadline");if(output.size()+length>BODY_LIMIT)throw new IOException("body_limit");output.write(bytes,0,length);}
            job.phase="parse";return parseSameId(new String(output.toByteArray(),"UTF-8"),job.id,job.original.get().getClass());
        }finally{if(response instanceof Closeable)((Closeable)response).close();}
    }
    /** Fresh isolated OkHttp, not an app client/newBuilder or the TTNet URL handler. */
    private static Object client()throws Exception{
        Object existing=isolatedClient;if(existing!=null)return existing;
        return isolatedClient=newClient(2000,2500);
    }
    private static Object readinessClient()throws Exception{
        Object existing=readinessClient;if(existing!=null)return existing;
        return readinessClient=newClient(600,600);
    }
    private static Object newClient(int connectMs,int transferMs)throws Exception{
        Class<?> builderType=Class.forName("bb.x$b"),clientType=Class.forName("bb.x");Object builder=builderType.getConstructor().newInstance();
        Object noCookies=Class.forName("bb.m").getField("a").get(null);builderType.getField("i").set(builder,noCookies);
        ((List<?>)builderType.getField("e").get(builder)).clear();((List<?>)builderType.getField("f").get(builder)).clear();
        builderType.getField("b").set(builder,Proxy.NO_PROXY);builderType.getField("j").set(builder,null);builderType.getField("k").set(builder,null);
        for(String flag:new String[]{"u","v","w"})builderType.getField(flag).setBoolean(builder,false);
        builderType.getMethod("b",long.class,TimeUnit.class).invoke(builder,(long)connectMs,TimeUnit.MILLISECONDS);
        builderType.getMethod("d",long.class,TimeUnit.class).invoke(builder,(long)transferMs,TimeUnit.MILLISECONDS);
        builderType.getMethod("f",long.class,TimeUnit.class).invoke(builder,(long)transferMs,TimeUnit.MILLISECONDS);
        Object existing=clientType.getConstructor(builderType).newInstance(builder);
        if(clientType.getField("w").get(existing)!=noCookies||!((List<?>)clientType.getField("n").get(existing)).isEmpty()||!((List<?>)clientType.getField("p").get(existing)).isEmpty())throw new SecurityException("isolated_client_contract");
        return existing;
    }
    @SuppressWarnings("unchecked")
    static Object parseSameId(String json,String id,Class<?> videoType)throws Exception{
        Class<?> gsonType=Class.forName("com.google.gson.Gson");Object gson=mediaGson();Method from=gsonType.getMethod("fromJson",String.class,Class.class);
        Object root=from.invoke(gson,json,Map.class);if(!(root instanceof Map))return null;Map<?,?> envelope=(Map<?,?>)root;Object status=envelope.get("status_code");
        if(!(status instanceof Number)||((Number)status).doubleValue()!=0D)return null;Object items=envelope.get("aweme_list");if(!(items instanceof List)||((List<?>)items).size()>64)return null;
        for(Object raw:(List<?>)items)if(raw instanceof Map){Map<?,?> item=(Map<?,?>)raw;if(!id.equals(item.get("aweme_id")))continue;if(!publicMedia(item))return null;Object video=item.get("video");if(!(video instanceof Map))return null;
            String media=(String)gsonType.getMethod("toJson",Object.class).invoke(gson,video);Object parsed=from.invoke(gson,media,videoType);return parsed!=null&&!Boolean.TRUE.equals(invoke(parsed,"isLongVideo"))?parsed:null;}
        return null;
    }
    /** An anonymous supplement must explicitly declare a public item; never infer access from a URL. */
    private static boolean publicMedia(Map<?,?> item){
        Object raw=item.get("status");if(!(raw instanceof Map))return false;Map<?,?> status=(Map<?,?>)raw;
        Object privacy=status.get("private_status"),deleted=status.get("is_delete"),priv=status.get("is_private");
        return privacy instanceof Number&&((Number)privacy).intValue()==0&&Boolean.FALSE.equals(deleted)&&!Boolean.TRUE.equals(priv);
    }
    /** Populate only the original wire fields; keep native Atomic/player/runtime state constructor-owned. */
    private static Object mediaGson()throws Exception{
        Class<?> builder=Class.forName("com.google.gson.GsonBuilder"),strategy=Class.forName("com.google.gson.ExclusionStrategy"),annotation=Class.forName("com.google.gson.annotations.SerializedName");
        Object filter=java.lang.reflect.Proxy.newProxyInstance(strategy.getClassLoader(),new Class<?>[]{strategy},(proxy,method,args)->{
            if("shouldSkipClass".equals(method.getName()))return false;
            if("shouldSkipField".equals(method.getName()))return args[0].getClass().getMethod("getAnnotation",Class.class).invoke(args[0],annotation)==null;
            if("hashCode".equals(method.getName()))return System.identityHashCode(proxy);
            if("equals".equals(method.getName()))return args!=null&&args.length==1&&proxy==args[0];
            return "SerializedMediaOnly";
        });
        Object value=builder.getConstructor().newInstance();builder.getMethod("addDeserializationExclusionStrategy",strategy).invoke(value,filter);builder.getMethod("addSerializationExclusionStrategy",strategy).invoke(value,filter);return builder.getMethod("create").invoke(value);
    }
    private static Object invoke(Object target,String name)throws Exception{return target==null?null:target.getClass().getMethod(name).invoke(target);}
    private static void telemetry(String message){try{Log.i("CarplayTV",message);}catch(Throwable ignored){}}
}
