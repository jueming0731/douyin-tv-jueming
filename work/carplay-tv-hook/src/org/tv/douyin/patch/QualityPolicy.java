package org.tv.douyin.patch;

import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.lang.reflect.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/** UI quality preference over server-provided, normally playable sources. No URL rewriting.
 * Resolution comes first across supported AVC/HEVC; original codec preference only breaks equal-resolution ties. */
public final class QualityPolicy {
    public static final int AUTO=0, HD=720, FULL_HD=1080, QHD=1440, MAX=Integer.MAX_VALUE;
    private static volatile Context context;
    private static volatile int quality=FULL_HD;
    private static volatile int decodedWidth,decodedHeight,decodedRotation;
    private static volatile float decodedPixelRatio=1f;
    private static final Map<String,Boolean> codecSupport=new ConcurrentHashMap<>();
    private static volatile String pendingPauseAid;
    private static volatile boolean sourceUpgradeVisible;
    private static final Map<Object,SelectionDiagnostics> videoDiagnostics=new WeakHashMap<>();
    private static final Map<Object,WeakReference<Object>> selectedModels=new WeakHashMap<>();
    private static final ArrayList<WeakReference<Object>> supplementalAddresses=new ArrayList<>();
    private static final ArrayList<FailedUrls> failedSources=new ArrayList<>();
    private static final ArrayList<ReadyAddress> readyAddresses=new ArrayList<>();
    private static volatile WeakReference<Object> playingVideo=new WeakReference<>(null);
    private static volatile WeakReference<Object> playingDecoder=new WeakReference<>(null);
    private static volatile long playbackSession,firstFrameSession=-1,playbackStartedNanos;
    private static final Object snapshotLock=new Object();
    private static final long SNAPSHOT_INTERVAL_MS=250;
    private static PlaybackSnapshot sampledPlayback=new PlaybackSnapshot(0,0,false,0);
    private static SnapshotRequest snapshotRequest;
    private static SeekRequest pendingSeek;
    private static long sampledSession=-1,lastSnapshotRequestMs;
    private static final Map<Object,PreparedNative> preparedNative=new WeakHashMap<>();
    private static final DecodedInfo UNKNOWN_DECODE=new DecodedInfo(0,0,0,1f);
    private static final String MANAGER="f.b.a.a.a.q0.e.o";
    private QualityPolicy(){}

    public static void init(Context value){if(value==null)return;context=value.getApplicationContext();quality=normalise(context.getSharedPreferences("tv_quality",0).getInt("target",FULL_HD));}
    public static void initialize(Context value){init(value);}
    public static int getQuality(Context value){if(value!=null&&context==null)init(value);return quality;}
    public static void setQuality(Context value,int target){if(value!=null)init(value);int next=normalise(target);boolean changed=next!=quality;quality=next;if(changed)MediaSourceResolver.qualityChanged();if(context!=null)context.getSharedPreferences("tv_quality",0).edit().putInt("target",quality).apply();}
    private static int normalise(int value){return value==AUTO||value==HD||value==FULL_HD||value==QHD||value==MAX?value:FULL_HD;}
    public static String qualityLabel(){int q=quality;return q==AUTO?"自动":q==MAX?"最高可用":q==QHD?"2K（1440P）":q+"P";}
    public static int width(){return decodedWidth;}
    public static int height(){return decodedHeight;}
    public static int rotation(){return decodedRotation;}
    public static float pixelRatio(){return decodedPixelRatio;}
    public static String dimensions(){return decodedWidth>0&&decodedHeight>0?decodedWidth+"×"+decodedHeight:"等待解码信息";}
    public static String status(){return qualityLabel()+" · 实际 "+dimensions();}
    public static long currentPlaybackSession(){return playbackSession;}
    /** Native measurements for UI only. Reading this never waits for an AsyncPlayer latch. */
    public static final class PlaybackSnapshot {
        public final int positionMs,durationMs;public final boolean available;public final long session;
        public PlaybackSnapshot(int positionMs,int durationMs,boolean available,long session){this.positionMs=Math.max(0,positionMs);this.durationMs=Math.max(0,durationMs);this.available=available;this.session=session;}
    }
    private static final class SnapshotRequest implements Runnable {
        final Object wrapper,owner,video;final long session;final Handler handler;
        SnapshotRequest(Object wrapper,Object owner,Object video,long session,Handler handler){this.wrapper=wrapper;this.owner=owner;this.video=video;this.session=session;this.handler=handler;}
        boolean current(){try{return session==playbackSession&&video==playingVideo.get()&&owner==playingDecoder.get()&&wrapper==activePlayer()&&currentDecoderOwner(owner);}catch(Exception ignored){return false;}}
        @Override public void run(){
            try{
                synchronized(snapshotLock){if(snapshotRequest!=this||!current())return;}
                // This is the exact original AsyncPlayer.c thread. Its own a/b runnables read
                // these same inner methods; calling the wrapper here would self-wait 500ms.
                int position=Math.max(0,number(call(owner,"getCurrentPosition")));
                synchronized(snapshotLock){if(snapshotRequest!=this||!current())return;}
                int duration=Math.max(0,number(call(owner,"getDuration")));
                synchronized(snapshotLock){if(snapshotRequest==this&&current()){sampledPlayback=new PlaybackSnapshot(position,duration,true,session);sampledSession=session;}}
            }catch(Exception unavailable){/* Keep this session's previous sample, or explicit unknown. */}
            finally{synchronized(snapshotLock){if(snapshotRequest==this)snapshotRequest=null;}}
        }
    }
    /** In-process dual playback owns the visible feed item; native controls stay untouched otherwise. */
    interface PlaybackDelegate {
        boolean owns();
        PlaybackSnapshot snapshot();
        boolean paused();
        boolean toggle();
        /** Pause only; never retries a failed row or starts playback. */
        default boolean pause(){ return !paused() && toggle(); }
        boolean seekBy(int deltaMs);
        boolean seekTo(int millis);
        boolean reloadQuality();
        String technicalInfo();
        /** Numbers of what is on screen now; null when nothing plays. */
        default LiveStats liveStats(){ return null; }
    }

    /**
     * What is actually playing, for the panel footer: decoded size, bitrate, frame rate (rendered per
     * second while playing, else the stream's own rate), codec, where the source came from and frames
     * the decoder dropped. Unknown numbers are <= 0, unknown strings null.
     */
    public static final class LiveStats {
        public final int width,height,bitsPerSecond,dropped;public final float frameRate;
        public final String codec,origin;
        public LiveStats(int width,int height,int bitsPerSecond,float frameRate,String codec,String origin,int dropped){
            this.width=width;this.height=height;this.bitsPerSecond=bitsPerSecond;this.frameRate=frameRate;this.codec=codec;this.origin=origin;this.dropped=dropped;}
        /** "1920×1080 · 4.2 Mbps · 30 fps", unknown parts as "—". */
        public String primary(){
            String size=width>0&&height>0?width+"×"+height:"—";
            String bits=bitsPerSecond<=0?"— Mbps":bitsPerSecond>=1000000?String.format(Locale.ROOT,"%.1f Mbps",bitsPerSecond/1000000d):(bitsPerSecond/1000)+" kbps";
            String fps=frameRate<=0?"— fps":Math.abs(frameRate-Math.round(frameRate))<0.01f?Math.round(frameRate)+" fps":String.format(Locale.ROOT,"%.2f fps",frameRate);
            return size+" · "+bits+" · "+fps;
        }
        /** "H.265 · 补源 · 掉帧 3": codec, source origin, dropped frames when any. */
        public String secondary(){
            StringBuilder b=new StringBuilder();
            if(codec!=null)b.append(codec);
            if(origin!=null){if(b.length()>0)b.append(" · ");b.append(origin);}
            if(dropped>0){if(b.length()>0)b.append(" · ");b.append("掉帧 ").append(dropped);}
            return b.toString();
        }
    }
    static String codecName(String mime,boolean hevcHint){
        if(mime==null)return hevcHint?"H.265":null;
        switch(mime){case "video/hevc":return "H.265";case "video/avc":return "H.264";case "video/x-vnd.on2.vp9":return "VP9";case "video/av01":return "AV1";default:return mime.startsWith("video/")?mime.substring(6).toUpperCase(Locale.ROOT):mime;}
    }
    /** Live numbers of the current playback (dual player or the original player). Main thread. */
    public static LiveStats liveStats(){
        PlaybackDelegate inline=owner();if(inline!=null)return inline.liveStats();
        Object video=playingVideo.get();if(video==null)return null;
        SelectionDiagnostics d=diagnosticsFor(video);SourceInfo source=d==null?null:d.selected;
        boolean supplement;synchronized(videoDiagnostics){WeakReference<Object> owner=selectedModels.get(video);Object model=owner==null?null:owner.get();supplement=model!=null&&model!=video;}
        return new LiveStats(decodedWidth,decodedHeight,source==null?0:source.bitsPerSecond,source==null?0:source.fps,
                source==null?null:source.hevc?"H.265":"H.264",(source==null?"原生源":supplement?"补源":"原生源")+" · 原生播放器",0);
    }
    static volatile PlaybackDelegate delegate;
    private static PlaybackDelegate owner(){PlaybackDelegate d=delegate;try{return d!=null&&d.owns()?d:null;}catch(RuntimeException ignored){return null;}}
    static boolean consumePendingPause(Object aweme){try{String expected=pendingPauseAid;if(expected!=null&&expected.equals(String.valueOf(call(aweme,"getAid")))){pendingPauseAid=null;return true;}}catch(Exception ignored){}return false;}
    /** At most one pending sample on the EXISTING native player Handler, on demand at most 4 Hz.
     * No polling thread/timer, synthetic progress, blocking wrapper call or paused-state shortcut. */
    public static PlaybackSnapshot playbackSnapshot(){
        PlaybackDelegate inline=owner();if(inline!=null)return inline.snapshot();
        synchronized(snapshotLock){
            try{
                Object video=playingVideo.get(),owner=playingDecoder.get();long session=playbackSession;
                if(video==null||owner==null||!currentDecoderOwner(owner)){invalidatePlaybackSnapshot();return sampledPlayback;}
                if(sampledSession!=session){sampledPlayback=new PlaybackSnapshot(0,0,false,session);sampledSession=session;}
                if(snapshotRequest!=null){if(snapshotRequest.current())return sampledPlayback;invalidatePlaybackSnapshot();sampledSession=session;}
                long now=System.nanoTime()/1000000L;
                if(now-lastSnapshotRequestMs<SNAPSHOT_INTERVAL_MS)return sampledPlayback;
                Object wrapper=activePlayer();
                if(wrapper==null||!"f.b.a.a.a.q0.h.d".equals(wrapper.getClass().getName()))return sampledPlayback;
                Object nativeHandler=field(wrapper,"c");if(!(nativeHandler instanceof Handler))return sampledPlayback;
                SnapshotRequest request=new SnapshotRequest(wrapper,owner,video,session,(Handler)nativeHandler);
                if(!request.current()){invalidatePlaybackSnapshot();return sampledPlayback;}
                snapshotRequest=request;lastSnapshotRequestMs=now;
                if(!request.handler.post(request)&&snapshotRequest==request)snapshotRequest=null;
                return sampledPlayback;
            }catch(Exception unavailable){return sampledSession==playbackSession?sampledPlayback:new PlaybackSnapshot(0,0,false,playbackSession);}
        }
    }
    /** A same-video re-prepare is a new session; old samples/queued reads cannot survive it. */
    static void invalidatePlaybackSnapshot(){synchronized(snapshotLock){SnapshotRequest request=snapshotRequest;snapshotRequest=null;if(request!=null)request.handler.removeCallbacks(request);SeekRequest seek=pendingSeek;pendingSeek=null;if(seek!=null)seek.handler.removeCallbacks(seek);sampledPlayback=new PlaybackSnapshot(0,0,false,playbackSession);sampledSession=playbackSession;lastSnapshotRequestMs=0;}}
    /** Visibility never triggers a source restart; late supplements are only for future starts. */
    public static void setSourceUpgradeVisible(boolean visible){sourceUpgradeVisible=visible;}
    public static String technicalInfo(){
        PlaybackDelegate inline=owner();if(inline!=null)return inline.technicalInfo();
        SelectionDiagnostics value=currentDiagnostics();SourceInfo source=value==null?null:value.selected;
        String size=decodedWidth>0&&decodedHeight>0?decodedWidth+"×"+decodedHeight:"—";
        String fps=source!=null&&source.fps>0?source.fps+" fps":"— fps";
        String bits=source!=null&&source.bitsPerSecond>0?String.format(Locale.ROOT,"%.1f Mbps",source.bitsPerSecond/1000000d):"— Mbps";
        return size+" · 源 "+fps+" · "+bits;
    }
    public static String fallbackReason(){
        SelectionDiagnostics d=currentDiagnostics();if(quality==AUTO||quality==MAX||d==null||d.selected==null)return "";
        int actual=Math.min(d.selected.width,d.selected.height);if(actual<=0||actual==quality)return "";
        return quality+"P 暂无可用源 · 当前 "+actual+"P";
    }
    static void pauseAfterStart(Object aweme){try{pendingPauseAid=String.valueOf(call(aweme,"getAid"));}catch(Exception ignored){}}

    /** Technical metadata only: no media URLs, content titles, account IDs or cookies. */
    public static final class SourceInfo {
        public final int width,height,bitsPerSecond,fps;public final boolean hevc;
        public final String gear;public final boolean originalSelection;
        SourceInfo(int width,int height,int bitrate,int fps,boolean hevc,String gear,boolean original){this.width=width;this.height=height;this.bitsPerSecond=bitrate;this.fps=fps;this.hevc=hevc;this.gear=safeGear(gear);this.originalSelection=original;}
        public String dimensions(){return width>0&&height>0?width+"×"+height:"待确认";}
        public boolean frameRateKnown(){return fps>0;}
    }
    public static final class DecodedInfo {
        public final int width,height,rotation;public final float pixelRatio;
        DecodedInfo(int width,int height,int rotation,float ratio){this.width=width;this.height=height;this.rotation=rotation;this.pixelRatio=ratio;}
        public String dimensions(){return width>0&&height>0?width+"×"+height:"等待解码信息";}
    }
    public static final class SelectionDiagnostics {
        public final int requestedTarget,returnedCount,supportedCount,rejectedCodec,rejectedAddress,rejectedCapability;
        public final int maxReturnedAvc,maxReturnedHevc,maxSupportedAvc,maxSupportedHevc;
        /** Listed-source maxima above stay comparable with tv5; typed primary maxima are separate. */
        public final int primaryCount,maxPrimaryAvc,maxPrimaryHevc;
        public final SourceInfo selected;public final DecodedInfo actual;public final String result;public final long session;
        SelectionDiagnostics(int target,int count,int supported,int badCodec,int badAddress,int badCapability,int maxAvc,int maxHevc,int supportedAvc,int supportedHevc,SourceInfo selected,DecodedInfo actual,String result,long session){this(target,count,supported,badCodec,badAddress,badCapability,maxAvc,maxHevc,supportedAvc,supportedHevc,selected,actual,result,session,0,0,0);}
        SelectionDiagnostics(int target,int count,int supported,int badCodec,int badAddress,int badCapability,int maxAvc,int maxHevc,int supportedAvc,int supportedHevc,SourceInfo selected,DecodedInfo actual,String result,long session,int primaryCount,int primaryAvc,int primaryHevc){this.requestedTarget=target;this.returnedCount=count;this.supportedCount=supported;this.rejectedCodec=badCodec;this.rejectedAddress=badAddress;this.rejectedCapability=badCapability;this.maxReturnedAvc=maxAvc;this.maxReturnedHevc=maxHevc;this.maxSupportedAvc=supportedAvc;this.maxSupportedHevc=supportedHevc;this.selected=selected;this.actual=actual;this.result=result;this.session=session;this.primaryCount=primaryCount;this.maxPrimaryAvc=primaryAvc;this.maxPrimaryHevc=primaryHevc;}
        SelectionDiagnostics decoded(DecodedInfo value,long session){return new SelectionDiagnostics(requestedTarget,returnedCount,supportedCount,rejectedCodec,rejectedAddress,rejectedCapability,maxReturnedAvc,maxReturnedHevc,maxSupportedAvc,maxSupportedHevc,selected,value,result,session,primaryCount,maxPrimaryAvc,maxPrimaryHevc);}
        SelectionDiagnostics source(SourceInfo value){return new SelectionDiagnostics(requestedTarget,returnedCount,supportedCount,rejectedCodec,rejectedAddress,rejectedCapability,maxReturnedAvc,maxReturnedHevc,maxSupportedAvc,maxSupportedHevc,value,actual,result,session,primaryCount,maxPrimaryAvc,maxPrimaryHevc);}
    }
    public static SelectionDiagnostics diagnosticsFor(Object video){synchronized(videoDiagnostics){return videoDiagnostics.get(video);}}
    public static SelectionDiagnostics currentDiagnostics(){Object video=playingVideo.get();return video==null?null:diagnosticsFor(video);}
    public static String diagnosticsSummary(){SelectionDiagnostics d=currentDiagnostics();if(d==null)return status();return qualityLabel()+" · 源 "+(d.selected==null?"待确认":d.selected.dimensions()+" "+(d.selected.hevc?"HEVC":"AVC"))+" · 实际 "+d.actual.dimensions();}
    private static void recordSelection(Object video,int target,int count,List<Variant> options,int badCodec,int badAddress,int badCapability,int maxAvc,int maxHevc,SourceInfo chosen,String result){
        recordSelection(video,target,count,options,badCodec,badAddress,badCapability,maxAvc,maxHevc,chosen,result,null);
    }
    private static void recordSelection(Object video,int target,int count,List<Variant> options,int badCodec,int badAddress,int badCapability,int maxAvc,int maxHevc,SourceInfo chosen,String result,PrimaryStats primary){
        int supportedAvc=0,supportedHevc=0;for(Variant v:options){if(v.hevc)supportedHevc=Math.max(supportedHevc,v.shortEdge());else supportedAvc=Math.max(supportedAvc,v.shortEdge());}
        synchronized(videoDiagnostics){SelectionDiagnostics before=videoDiagnostics.get(video);videoDiagnostics.put(video,new SelectionDiagnostics(target,count,options.size(),badCodec,badAddress,badCapability,maxAvc,maxHevc,supportedAvc,supportedHevc,chosen,before==null?UNKNOWN_DECODE:before.actual,result,before==null?0:before.session,primary==null?0:primary.count,primary==null?0:primary.maxAvc,primary==null?0:primary.maxHevc));pruneDiagnostics();}
    }
    private static void pruneDiagnostics(){if(videoDiagnostics.size()<=96)return;Object current=playingVideo.get();Iterator<Object> keys=videoDiagnostics.keySet().iterator();while(videoDiagnostics.size()>96&&keys.hasNext()){Object key=keys.next();if(key!=current){keys.remove();selectedModels.remove(key);}}}
    private static String safeGear(String value){if(value==null)return "";String safe=value.replaceAll("[^A-Za-z0-9_.-]","_");return safe.length()>48?safe.substring(0,48):safe;}
    private static SourceInfo bitrateInfo(Object bitrate,boolean original)throws Exception{if(bitrate==null)return null;Object address=call(bitrate,"getPlayAddr");if(address==null)return null;return new SourceInfo(number(call(address,"getWidth")),number(call(address,"getHeight")),number(call(bitrate,"getBitrate")),number(field(bitrate,"fps")),number(field(bitrate,"isH265"))!=0||number(field(bitrate,"isByteVc1"))==1,String.valueOf(call(bitrate,"getGearName")),original);}
    private static Object currentVideo(){try{Object aweme=Class.forName(MANAGER).getField("b").get(null);return aweme==null?null:call(aweme,"getVideo");}catch(Throwable ignored){return null;}}

    /** Value object is also used by the JVM policy tests, independent of Android. */
    public static final class Variant {
        public final Object bitrate,address;private final Object owner;
        public final int width,height,bitsPerSecond;
        public final boolean hevc;
        public Variant(Object bitrate,Object address,int width,int height,int bits){this(bitrate,address,width,height,bits,false);}
        public Variant(Object bitrate,Object address,int width,int height,int bits,boolean hevc){this(bitrate,address,width,height,bits,hevc,null);}
        private Variant(Object bitrate,Object address,int width,int height,int bits,boolean hevc,Object owner){this.bitrate=bitrate;this.address=address;this.width=width;this.height=height;this.bitsPerSecond=bits;this.hevc=hevc;this.owner=owner;}
        public int shortEdge(){return Math.min(width,height);}
    }
    /** Exact target, then highest below target, then lowest available above it; MAX chooses highest. */
    public static Variant chooseVariant(List<Variant> candidates,int target){return chooseVariant(candidates,target,false);}
    public static Variant chooseVariant(List<Variant> candidates,int target,boolean preferredHevc){
        Variant best=null;
        for(Variant v:candidates){if(v==null||v.width<=0||v.height<=0)continue;if(best==null||better(v,best,target,preferredHevc))best=v;}
        return best;
    }
    private static boolean better(Variant a,Variant b,int target,boolean preferredHevc){
        int x=a.shortEdge(),y=b.shortEdge();
        if(target==MAX){if(x!=y)return x>y;}
        else{boolean ax=x<=target,by=y<=target;if(ax!=by)return ax;if(x!=y)return ax?x>y:x<y;}
        if(a.hevc!=b.hevc)return a.hevc==preferredHevc;
        return a.bitsPerSecond>b.bitsPerSecond;
    }

    /** Hooked at selectProperPlayAddr(Video); null delegates unchanged to the shipped implementation. */
    public interface DecoderSupport {
        boolean supports(String mime,int width,int height,int fps);
        default boolean supports(String mime,int width,int height,int fps,int bitrate){return supports(mime,width,height,fps);}
    }
    private static final DecoderSupport PLATFORM_DECODER=new DecoderSupport(){
        public boolean supports(String mime,int width,int height,int fps){return QualityPolicy.supports(mime,width,height,fps,0);}
        public boolean supports(String mime,int width,int height,int fps,int bitrate){return QualityPolicy.supports(mime,width,height,fps,bitrate);}
    };
    public static Object selectAddress(Object video){if(video==null||quality==AUTO)return null;return selectAddress(video,quality,originalHevcPreference(),PLATFORM_DECODER);}
    /** Warm only new supplemental model capability checks on the resolver worker, before UI source selection. */
    static void prepareSupport(Object supplement){if(supplement!=null&&quality!=AUTO)selectAddress(supplement,quality,originalHevcPreference(),PLATFORM_DECODER,false);}
    private static final class PreparedNative {
        final int target,shortEdge;
        PreparedNative(int target,Variant selected){this.target=target;shortEdge=selected==null?0:selected.shortEdge();}
    }
    /** Pure metadata/capability preparation on the feed fetch thread; never mutates a source or Atomic. */
    static void prepareExisting(Object video,int target){prepareExisting(video,target,PLATFORM_DECODER);}
    static void prepareExisting(Object video,int target,DecoderSupport decoder){
        if(video==null||target==AUTO)return;
        synchronized(preparedNative){PreparedNative old=preparedNative.get(video);if(old!=null&&old.target==target)return;}
        Variant selected=(Variant)selectAddress(video,target,originalHevcPreference(),decoder,false,false);
        synchronized(preparedNative){preparedNative.put(video,new PreparedNative(target,selected));
            if(preparedNative.size()>128){Iterator<Object> keys=preparedNative.keySet().iterator();while(preparedNative.size()>128&&keys.hasNext()){Object key=keys.next();if(key!=video)keys.remove();}}}
    }
    static boolean hasExactPreparedNative(Object video,int target){if(MediaSourceResolver.sourceExpired(video))return false;synchronized(preparedNative){PreparedNative value=preparedNative.get(video);return value!=null&&value.target==target&&value.shortEdge==target;}}
    private static final class PrimaryStats {int count,maxAvc,maxHevc,badCodec,badAddress,badCapability;}
    /** Optional typed getters may be absent in older models; never substitute an untyped codec guess. */
    private static Object optionalCall(Object object,String name){try{return call(object,name);}catch(Exception ignored){return null;}}
    private static boolean hasMediaUrl(Object address){
        Object raw=optionalCall(address,"getUrlList");if(!(raw instanceof List))return false;
        for(Object value:(List<?>)raw)if(usableMediaUrl(value))return true;
        return false;
    }
    private static boolean usableMediaUrl(Object value){
        if(value instanceof String)try{java.net.URI uri=new java.net.URI((String)value);String scheme=uri.getScheme();return ("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))&&uri.getHost()!=null&&!uri.getHost().isEmpty()&&uri.getUserInfo()==null;}catch(java.net.URISyntaxException ignored){}
        return false;
    }
    private static final class FailedUrls {
        final WeakReference<Object> video;final int target;final LinkedHashSet<String> urls=new LinkedHashSet<>();long until;
        FailedUrls(Object video,int target){this.video=new WeakReference<>(video);this.target=target;}
    }
    static void rememberFailedUrls(Object video,int target,Collection<String> urls){
        if(video==null||urls==null)return;synchronized(failedSources){long now=System.nanoTime()/1000000L;FailedUrls found=null;
            for(Iterator<FailedUrls> it=failedSources.iterator();it.hasNext();){FailedUrls value=it.next();if(value.video.get()==null||value.until<=now){it.remove();continue;}if(value.video.get()==video&&value.target==target)found=value;}
            if(found==null){found=new FailedUrls(video,target);failedSources.add(found);while(failedSources.size()>8)failedSources.remove(0);}
            for(String url:urls)if(usableMediaUrl(url)&&found.urls.size()<32)found.urls.add(url);found.until=now+120000;
        }
    }
    private static Set<String> failedUrls(Object video,int target){synchronized(failedSources){long now=System.nanoTime()/1000000L;for(FailedUrls value:failedSources)if(value.video.get()==video&&value.target==target&&value.until>now)return new HashSet<>(value.urls);return Collections.emptySet();}}
    private static boolean hasUnfailedUrl(Object address,Set<String> failed){Object raw=optionalCall(address,"getUrlList");if(!(raw instanceof List))return false;for(Object url:(List<?>)raw)if(usableMediaUrl(url)&&!failed.contains(url))return true;return false;}
    /** Native provider starts index0. Remove malformed leading and known failed entries; every remaining
     * signed URL stays byte-for-byte and in server order, with the same representation/quality. */
    private static void makeFirstUrlUsable(Object address,Set<String> failed)throws Exception{
        Object raw=call(address,"getUrlList");if(!(raw instanceof List))return;List<?> urls=(List<?>)raw;
        ArrayList<Object> usable=new ArrayList<>();boolean leading=true;
        for(Object url:urls){if(failed.contains(url)||leading&&!usableMediaUrl(url))continue;leading=false;usable.add(url);}
        if(!usable.isEmpty()&&usable.size()!=urls.size())address.getClass().getMethod("setUrlList",List.class).invoke(address,usable);
    }
    /** Identity matters: native UrlModel.equals can match a different provenance. */
    public static boolean isSupplementAddress(Object address){synchronized(videoDiagnostics){for(WeakReference<Object> entry:supplementalAddresses)if(entry.get()==address&&address!=null)return true;return false;}}
    private static void markSupplementAddress(Object address,boolean resolved){synchronized(videoDiagnostics){for(Iterator<WeakReference<Object>> it=supplementalAddresses.iterator();it.hasNext();){Object value=it.next().get();if(value==null||value==address)it.remove();}if(resolved)supplementalAddresses.add(new WeakReference<>(address));}}
    private static boolean sameRepresentation(Object first,Object second){
        if(first==second)return true;if(second==null)return false;
        Object hash=optionalCall(first,"getFileHash");
        return hash instanceof String&&!((String)hash).isEmpty()&&hash.equals(optionalCall(second,"getFileHash"));
    }
    private static void addPrimary(Object address,boolean hevc,List<?> rates,List<Variant> options,DecoderSupport decoder,PrimaryStats stats,Object owner){
        if(address==null)return;stats.count++;
        int width=number(optionalCall(address,"getWidth")),height=number(optionalCall(address,"getHeight"));
        if(width<=0||height<=0||!hasMediaUrl(address)){stats.badAddress++;return;}
        if(hevc)stats.maxHevc=Math.max(stats.maxHevc,Math.min(width,height));else stats.maxAvc=Math.max(stats.maxAvc,Math.min(width,height));
        // Keep real BitRate metadata, and never retry a known rejected representation with unknown FPS/codec.
        for(Object rate:rates)if(rate!=null&&sameRepresentation(address,optionalCall(rate,"getPlayAddr")))return;
        for(Variant option:options)if(option.hevc==hevc&&sameRepresentation(address,option.address))return;
        // The primary response supplies dimensions and a typed codec, but no verified FPS or bitrate.
        if(!decoder.supports(hevc?"video/hevc":"video/avc",width,height,0)){stats.badCapability++;return;}
        options.add(new Variant(null,address,width,height,-1,hevc,owner));
    }
    public static Object selectAddress(Object video,int target,boolean preferredHevc,DecoderSupport decoder){
        return selectAddress(video,target,preferredHevc,decoder,true);
    }
    @SuppressWarnings("unchecked")
    private static Object selectAddress(Object video,int target,boolean preferredHevc,DecoderSupport decoder,boolean commit){
        return selectAddress(video,target,preferredHevc,decoder,commit,true);
    }
    @SuppressWarnings("unchecked")
    private static Object selectAddress(Object video,int target,boolean preferredHevc,DecoderSupport decoder,boolean commit,boolean includeSupplement){
        return selectAddress(video,target,preferredHevc,decoder,commit,includeSupplement,null);
    }
    static Object selectRecoveryAddress(Object video,int target,Object requiredAddress){return selectAddress(video,target,originalHevcPreference(),PLATFORM_DECODER,true,true,requiredAddress);}
    /** Background only; choose the actual preferred public supplement without committing native state. */
    static Object selectReadinessAddress(Object video,Object supplement,int target){
        Variant picked=(Variant)selectAddress(video,target,originalHevcPreference(),PLATFORM_DECODER,false,true,null,supplement);
        return picked!=null&&picked.owner==supplement?picked.address:null;
    }
    private static final class ReadyAddress {
        final WeakReference<Object> address;final List<?> issued;final String ready;final long scope,until,expiry;
        ReadyAddress(Object address,List<?> issued,String ready,long scope,long until,long expiry){this.address=new WeakReference<>(address);this.issued=new ArrayList<Object>(issued);this.ready=ready;this.scope=scope;this.until=until;this.expiry=expiry;}
    }
    /** Record readiness without mutating unpublished metadata. A short probe cannot extend URL life. */
    static void recordReadyAddress(Object address,String ready,long scope,long until,long expiry){
        try{Object raw=call(address,"getUrlList");if(!(raw instanceof List)||((List<?>)raw).size()>16||!((List<?>)raw).contains(ready))return;
            synchronized(readyAddresses){List<?> issued=(List<?>)raw;for(Iterator<ReadyAddress> it=readyAddresses.iterator();it.hasNext();){ReadyAddress old=it.next();if(old.address.get()==address){issued=old.issued;it.remove();}else if(old.address.get()==null)it.remove();}
                readyAddresses.add(new ReadyAddress(address,issued,ready,scope,until,expiry));while(readyAddresses.size()>32){ReadyAddress evicted=readyAddresses.remove(0);Object old=evicted.address.get();if(old!=null)try{old.getClass().getMethod("setUrlList",List.class).invoke(old,new ArrayList<Object>(evicted.issued));}catch(Exception ignored){}}
            }
        }catch(Exception unavailable){/* Original server order remains usable. */}
    }
    private static void applyReadyAddress(Object address)throws Exception{
        synchronized(readyAddresses){for(Iterator<ReadyAddress> it=readyAddresses.iterator();it.hasNext();){ReadyAddress value=it.next();if(value.address.get()!=address)continue;
            boolean current=MediaSourceResolver.isReadinessScope(value.scope)&&value.until>System.nanoTime()/1000000L&&(value.expiry<=0||value.expiry>System.currentTimeMillis()/1000L);
            ArrayList<Object> urls=new ArrayList<>();if(current){urls.add(value.ready);for(Object url:value.issued)if(!value.ready.equals(url))urls.add(url);}else{urls.addAll(value.issued);it.remove();}
            address.getClass().getMethod("setUrlList",List.class).invoke(address,urls);return;
        }}
    }
    private static boolean matchesRepresentation(Variant candidate,Object required){
        if(required==null)return true;
        if(candidate.width!=number(optionalCall(required,"getWidth"))||candidate.height!=number(optionalCall(required,"getHeight"))||candidate.hevc!=Boolean.TRUE.equals(optionalCall(required,"isH265")))return false;
        Object hash=optionalCall(required,"getFileHash"),other=optionalCall(candidate.address,"getFileHash");
        if(hash instanceof String&&!((String)hash).isEmpty())return hash.equals(other);
        Object gear=optionalCall(required,"getGearName"),newGear=candidate.bitrate==null?optionalCall(candidate.address,"getGearName"):optionalCall(candidate.bitrate,"getGearName");
        return gear instanceof String&&!((String)gear).isEmpty()&&gear.equals(newGear)&&candidate.bitsPerSecond>0&&candidate.bitsPerSecond==number(optionalCall(required,"getBitrate"));
    }
    @SuppressWarnings("unchecked")
    private static Object selectAddress(Object video,int target,boolean preferredHevc,DecoderSupport decoder,boolean commit,boolean includeSupplement,Object requiredAddress){
        return selectAddress(video,target,preferredHevc,decoder,commit,includeSupplement,requiredAddress,null);
    }
    @SuppressWarnings("unchecked")
    private static Object selectAddress(Object video,int target,boolean preferredHevc,DecoderSupport decoder,boolean commit,boolean includeSupplement,Object requiredAddress,Object explicitSupplement){
        if(video==null||target==AUTO)return null;
        ArrayList<Variant> options=new ArrayList<>();int count=0,badCodec=0,badAddress=0,badCapability=0,maxAvc=0,maxHevc=0;
        PrimaryStats primary=new PrimaryStats();
        try{
            if(Boolean.TRUE.equals(call(video,"isLongVideo"))){if(commit)recordSelection(video,target,0,options,0,0,0,0,0,null,"original_long_video");return null;}
            Object supplement=explicitSupplement!=null?explicitSupplement:includeSupplement?MediaSourceResolver.cachedVideo(video):null;
            ArrayList<Object> allRates=new ArrayList<>();
            for(Object owner:new Object[]{video,supplement})if(owner!=null&&!MediaSourceResolver.sourceExpired(owner)){Object list=call(owner,"getBitrateList");if(list instanceof List)allRates.addAll((List<?>)list);}
            for(Object owner:new Object[]{video,supplement}){
            if(owner==null||MediaSourceResolver.sourceExpired(owner))continue;
            Object raw=call(owner,"getBitrateList");List<?> rates=raw instanceof List?(List<?>)raw:Collections.emptyList();
            count+=rates.size();
            for(Object b:rates){
                if(b==null){badAddress++;continue;}
                int isHevc=number(field(b,"isH265")),byteVc=number(field(b,"isByteVc1"));
                boolean encodedHevc=isHevc!=0||byteVc==1;
                if(byteVc>1){badCodec++;continue;}
                Object address=call(b,"getPlayAddr");if(address==null){badAddress++;continue;}
                if(!hasMediaUrl(address)){badAddress++;continue;}
                int w=number(call(address,"getWidth")),h=number(call(address,"getHeight"));
                if(w<=0||h<=0){badAddress++;continue;}
                if(encodedHevc)maxHevc=Math.max(maxHevc,Math.min(w,h));else maxAvc=Math.max(maxAvc,Math.min(w,h));
                int fps=number(field(b,"fps")),bitrate=number(call(b,"getBitrate"));
                if(!decoder.supports(encodedHevc?"video/hevc":"video/avc",w,h,fps,bitrate)){badCapability++;continue;}
                options.add(new Variant(b,address,w,h,bitrate,encodedHevc,owner));
            }
            Object avc=optionalCall(owner,"getPlayAddrH264"),hevc=optionalCall(owner,"getPlayAddrH265");
            // Contradictory typed aliases cannot establish an encoded codec; keep the normal list path.
            if(avc!=null&&hevc!=null&&sameRepresentation(avc,hevc)){primary.count+=2;primary.badCodec+=2;}
            else{addPrimary(avc,false,allRates,options,decoder,primary,owner);addPrimary(hevc,true,allRates,options,decoder,primary,owner);}
            }
            badCodec+=primary.badCodec;badAddress+=primary.badAddress;badCapability+=primary.badCapability;
            Set<String> failed=failedUrls(video,target);
            for(Iterator<Variant> it=options.iterator();it.hasNext();){Variant option=it.next();if(!matchesRepresentation(option,requiredAddress)||!hasUnfailedUrl(option.address,failed))it.remove();}
            Variant picked=chooseVariant(options,target,preferredHevc);
            if(!commit)return picked;
            if(picked==null){recordSelection(video,target,count,options,badCodec,badAddress,badCapability,maxAvc,maxHevc,null,"no_supported_source",primary);telemetry("qualityPick=none candidates="+count+" supported="+options.size()+" rawMaxAvc="+maxAvc+" rawMaxHevc="+maxHevc+" primaryMaxAvc="+primary.maxAvc+" primaryMaxHevc="+primary.maxHevc);return null;}
            Object address=picked.address,b=picked.bitrate;
            applyReadyAddress(address);
            makeFirstUrlUsable(address,failed);
            address.getClass().getMethod("setH265",boolean.class).invoke(address,picked.hevc);
            // -1 is the shipped VideoUrlModel's unknown bitrate sentinel, never an invented BitRate.
            address.getClass().getMethod("setBitrate",int.class).invoke(address,picked.bitsPerSecond);
            Object rawGear=b==null?optionalCall(address,"getGearName"):call(b,"getGearName");String gear=rawGear instanceof String?(String)rawGear:"";
            address.getClass().getMethod("setGearName",String.class).invoke(address,gear);
            try{address.getClass().getField("cdnUrlExpired").setLong(address,((Number)field(picked.owner==null?video:picked.owner,"cdnUrlExpired")).longValue());}catch(ReflectiveOperationException ignored){}
            Object selected=call(video,"getBitrateSelectResultAtomicReference");if(selected instanceof AtomicReference)((AtomicReference<Object>)selected).set(b);
            synchronized(videoDiagnostics){selectedModels.put(video,new WeakReference<>(picked.owner==null?video:picked.owner));}
            SourceInfo source=new SourceInfo(picked.width,picked.height,picked.bitsPerSecond,number(field(b,"fps")),picked.hevc,gear,false);
            boolean resolved=picked.owner!=null&&picked.owner!=video;
            markSupplementAddress(address,resolved);
            recordSelection(video,target,count,options,badCodec,badAddress,badCapability,maxAvc,maxHevc,source,resolved?"selected_resolved":b==null?"selected_primary":"selected",primary);
            telemetry("qualityPick="+picked.width+"x"+picked.height+" codec="+(picked.hevc?"HEVC":"AVC")+" source="+(resolved?"resolved":b==null?"primary":"list")+" target="+target+" supported="+options.size()+" rawMaxAvc="+maxAvc+" rawMaxHevc="+maxHevc+" primaryMaxAvc="+primary.maxAvc+" primaryMaxHevc="+primary.maxHevc);
            return address;
        }catch(Throwable error){if(commit){recordSelection(video,target,count,options,badCodec,badAddress,badCapability,maxAvc,maxHevc,null,"selection_error",primary);log("source policy delegated",error);}return null;}
    }
    private static boolean originalHevcPreference(){try{Class<?> c=Class.forName("f.b.a.a.a.q0.c");Object lazy=c.getField("a").get(null);return Boolean.TRUE.equals(Class.forName("xa.d").getMethod("getValue").invoke(lazy));}catch(Throwable ignored){return false;}}
    /** Mirrors the bundled Exo alignment/portrait capability checks without modifying encoded media. */
    public interface VideoCapability {
        int widthAlignment();int heightAlignment();
        boolean supportsSize(int width,int height);boolean supportsSizeAndRate(int width,int height,double fps);
    }
    public static boolean supportsLikeExo(VideoCapability cap,String decoderName,String device,int width,int height,int fps){
        if(cap==null||width<=0||height<=0)return false;
        try{if(alignedSupported(cap,width,height,fps))return true;
            boolean rotatedAllowed=!("OMX.MTK.VIDEO.DECODER.HEVC".equals(decoderName)&&"mcv5a".equals(device));
            return width<height&&rotatedAllowed&&alignedSupported(cap,height,width,fps);
        }catch(RuntimeException ignored){return false;}
    }
    private static boolean alignedSupported(VideoCapability cap,int width,int height,int fps){
        int w=alignedDimension(width,cap.widthAlignment()),h=alignedDimension(height,cap.heightAlignment());
        return w>0&&h>0&&(fps>0?cap.supportsSizeAndRate(w,h,Math.floor((double)fps)):cap.supportsSize(w,h));
    }
    public static int alignedDimension(int value,int alignment){if(value<=0||alignment<=0)return 0;long result=((long)value+alignment-1)/alignment*alignment;return result>Integer.MAX_VALUE?0:(int)result;}
    /** Names are a conservative legacy fallback; API29+ must also advertise hardware acceleration.
     * This is source eligibility, not proof that the opaque TT engine ultimately used this decoder. */
    public static boolean hardwareDecoderAllowed(String name,int sdk,boolean softwareOnly,boolean accelerated){
        if(name==null||name.isEmpty())return false;
        String n=name.toLowerCase(Locale.ROOT);
        if(n.startsWith("omx.google.")||n.startsWith("c2.android.")||n.startsWith("c2.google.")
            ||n.startsWith("omx.ffmpeg.")||n.startsWith("omx.pv.")||n.contains(".sw.")
            ||n.startsWith("omx.sec.")&&n.endsWith(".sw.dec"))return false;
        return sdk<29||!softwareOnly&&accelerated;
    }
    private static boolean supports(String mime,int width,int height,int fps,int bitrate){
        String key=mime+":"+width+"x"+height+":"+fps+":"+Math.max(0,bitrate);Boolean cached=codecSupport.get(key);if(cached!=null)return cached;
        boolean supported=false;
        try{for(MediaCodecInfo decoder:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
            if(decoder.isEncoder())continue;
            if(!hardwareDecoderAllowed(decoder.getName(),Build.VERSION.SDK_INT,
                Build.VERSION.SDK_INT>=29&&decoder.isSoftwareOnly(),Build.VERSION.SDK_INT>=29&&decoder.isHardwareAccelerated()))continue;
            for(String type:decoder.getSupportedTypes())if(type.equalsIgnoreCase(mime))try{
                final MediaCodecInfo.VideoCapabilities cap=decoder.getCapabilitiesForType(type).getVideoCapabilities();
                if(cap!=null&&(bitrate<=0||cap.getBitrateRange().contains(bitrate))&&supportsLikeExo(new VideoCapability(){
                    public int widthAlignment(){return cap.getWidthAlignment();}public int heightAlignment(){return cap.getHeightAlignment();}
                    public boolean supportsSize(int w,int h){return cap.isSizeSupported(w,h);}
                    public boolean supportsSizeAndRate(int w,int h,double fps){return cap.areSizeAndRateSupported(w,h,fps);}
                },decoder.getName(),Build.DEVICE,width,height,fps))supported=true;
            }catch(RuntimeException ignored){}
        }}catch(Throwable ignored){}
        // Rate variants have different bitrates; keep this worker-warmed cache bounded.
        if(codecSupport.size()>=256)codecSupport.clear();
        codecSupport.put(key,supported);return supported;
    }

    /** Source startup and decoder events are separate: a preference is never reported as decoded pixels. */
    public static void onPlaybackStarted(){onPlaybackStarted(currentVideo());}
    /** Native inner-player entry supplies its identity, so a released asynchronous player cannot rebind us. */
    public static void onPlaybackStartedFrom(Object decoder){
        try{if(decoder!=null&&decoder==activeDecoder())startPlayback(currentVideo(),decoder);}catch(Exception ignored){}
    }
    /** The explicit overload makes source/decoder attribution deterministic in desktop tests. */
    public static void onPlaybackStarted(Object video){
        Object decoder=null;try{decoder=activeDecoder();}catch(Exception ignored){}startPlayback(video,decoder);
    }
    private static void startPlayback(Object video,Object decoder){
        synchronized(videoDiagnostics){decodedWidth=decodedHeight=decodedRotation=0;decodedPixelRatio=1f;playingVideo=new WeakReference<>(video);playingDecoder=new WeakReference<>(decoder);
            long session=++playbackSession;firstFrameSession=-1;playbackStartedNanos=System.nanoTime();if(video!=null){SelectionDiagnostics old=videoDiagnostics.get(video);
            if(old==null)old=new SelectionDiagnostics(quality,0,0,0,0,0,0,0,0,0,null,UNKNOWN_DECODE,"original",session);
            if(old.selected==null)try{Object atomic=call(video,"getBitrateSelectResultAtomicReference");Object bitrate=atomic instanceof AtomicReference?((AtomicReference<?>)atomic).get():null;if(bitrate!=null)old=old.source(bitrateInfo(bitrate,true));}catch(Throwable ignored){}
            videoDiagnostics.put(video,old.decoded(UNKNOWN_DECODE,session));pruneDiagnostics();}}
        invalidatePlaybackSnapshot();MediaSourceResolver.onPlaybackStarted(video);
    }
    /** Compatibility entry point: a late network result must never replace an already playing source. */
    public static boolean onMediaSourcesReady(Object video){return false;}
    static boolean onMediaSourcesReady(Object video,DecoderSupport decoder){return false;}
    /** Reject callbacks from a released decoder wrapper or a different native current video. */
    private static Object decoderOwner(Object listener)throws Exception{Object owner=field(listener,"g");return owner==null?field(listener,"b"):owner;}
    private static boolean currentDecoder(Object listener){
        try{return currentDecoderOwner(decoderOwner(listener));}catch(Exception ignored){return false;}
    }
    private static boolean currentDecoderOwner(Object owner){
        try{return owner!=null&&owner==playingDecoder.get()&&owner==activeDecoder()&&playingVideo.get()!=null&&playingVideo.get()==currentVideo();}catch(Exception ignored){return false;}
    }
    public static void onDecodedFrom(Object listener,int width,int height,int rotation,float pixelRatio){synchronized(videoDiagnostics){if(currentDecoder(listener))onDecoded(width,height,rotation,pixelRatio);}}
    public static void onDecodedFrom(Object listener,int width,int height){synchronized(videoDiagnostics){if(currentDecoder(listener))onDecoded(width,height);}}
    public static void onDecodedObjectFrom(Object listener,Object size){synchronized(videoDiagnostics){if(currentDecoder(listener))onDecodedObject(size);}}
    public static void onDecoded(int width,int height){onDecoded(width,height,0,1f);}
    public static void onDecoded(int width,int height,int rotation,float pixelRatio){
        if(width<=0||height<=0)return;
        synchronized(videoDiagnostics){if(width!=decodedWidth||height!=decodedHeight)telemetry("decoded="+width+"x"+height);decodedWidth=width;decodedHeight=height;decodedRotation=rotation;decodedPixelRatio=pixelRatio>0?pixelRatio:1f;
            Object video=playingVideo.get();if(video!=null){SelectionDiagnostics d=videoDiagnostics.get(video);if(d!=null)videoDiagnostics.put(video,d.decoded(new DecodedInfo(width,height,rotation,decodedPixelRatio),d.session));}}
    }
    public static void onDecodedObject(Object size){try{onDecoded(number(field(size,"width")),number(field(size,"height")),number(field(size,"unappliedRotationDegrees")),((Number)field(size,"pixelWidthHeightRatio")).floatValue());}catch(Throwable ignored){}}

    /** UI holder and decoder must still refer to the same native video before correcting its geometry. */
    public static void fitRenderedSurface(Object holder){
        if(Looper.myLooper()!=Looper.getMainLooper()||holder==null||decodedWidth<=0||decodedHeight<=0)return;
        try{Object aweme=field(holder,"c0"),video=call(aweme,"getVideo");if(video!=playingVideo.get()||!currentDecoderOwner(playingDecoder.get()))return;
            Object view=field(holder,Boolean.FALSE.equals(field(holder,"n"))?"t":"p");if(!(view instanceof android.view.View))return;
            Class.forName("org.tv.douyin.patch.PlaybackLayout").getMethod("resizeDecoded",android.view.View.class,int.class,int.class,int.class,float.class).invoke(null,view,decodedWidth,decodedHeight,decodedRotation,decodedPixelRatio);
        }catch(Exception unavailable){/* Keep the existing metadata fit. */}
    }

    /** First rendered frame is distinct from a size announcement, which may precede rendering or be deduplicated. */
    public static void onFirstFrameFrom(Object listener){
        final Object owner,video;final long session,startupMs;
        try{owner=decoderOwner(listener);if(!currentDecoderOwner(owner))return;
            synchronized(videoDiagnostics){if(!currentDecoderOwner(owner)||firstFrameSession==playbackSession)return;session=playbackSession;video=playingVideo.get();firstFrameSession=session;startupMs=Math.max(0,(System.nanoTime()-playbackStartedNanos)/1000000L);}
            // Read the inner engine on its own callback thread. AsyncPlayer getters would post to this
            // same thread and wait up to 500ms; they must never be used here.
            try{Object engine=field(owner,"f");
                synchronized(videoDiagnostics){if(session!=playbackSession||!currentDecoderOwner(owner))return;
                    if("f.b.a.a.a.q0.h.f".equals(owner.getClass().getName()))onDecodedObject(call(engine,"getVideoSize"));
                    else if("f.b.a.a.a.q0.h.h".equals(owner.getClass().getName()))onDecoded(number(call(engine,"getVideoWidth")),number(call(engine,"getVideoHeight")));}
            }catch(Exception unknownSize){/* A rendered frame remains valid even when its size getter is unavailable. */}
        }catch(Exception ignored){return;}
        new Handler(Looper.getMainLooper()).post(()->{
            if(!isRenderedSession(video,session))return;
            MediaSourceResolver.onFirstFrameReady(video,session);
            try{Class<?> c=Class.forName(MANAGER);Object aweme=c.getField("b").get(null);if(!isRenderedSession(video,session)||aweme==null||call(aweme,"getVideo")!=video)return;
                WatchHistory.record(aweme);telemetry("firstFrame=true session="+session+" startupMs="+startupMs);
                String expected=pendingPauseAid;pendingPauseAid=null;if(expected!=null&&expected.equals(String.valueOf(call(aweme,"getAid"))))c.getMethod("p",boolean.class,boolean.class).invoke(c.getField("p").get(null),true,true);
            }catch(Throwable error){log("first frame completion unavailable",error);}
        });
    }
    /** Lock-free validation also runs inside the resolver lock; no reverse lock ordering or blocking getter. */
    static boolean isRenderedSession(Object video,long session){return session==playbackSession&&session==firstFrameSession&&video!=null&&video==playingVideo.get()&&currentDecoderOwner(playingDecoder.get());}
    static boolean isPlaybackSession(Object video,long session){return session==playbackSession&&video!=null&&video==playingVideo.get()&&currentDecoderOwner(playingDecoder.get());}
    /** A returned native page may retain its already-rendered player. Recover only that exact
     * session while the original state machine still says Playing/Paused; no new render/history event. */
    static long retainedRenderedSession(Object video){
        long session=playbackSession;if(!isRenderedSession(video,session))return -1;
        try{Object machine=Class.forName(MANAGER).getField("l").get(null),state=call(machine,"a");
            String name=state==null?"":state.getClass().getName();
            // Original k() also accepts Preparing, so use the exact read-only native state.
            boolean retained="f.b.a.a.a.q0.e.p1$b".equals(name)||"f.b.a.a.a.q0.e.p1$c".equals(name);
            return retained&&isRenderedSession(video,session)?session:-1;
        }catch(Exception unavailable){return -1;}
    }

    /** These read the original app's active player rather than creating a second player. */
    private static Object activePlayer()throws Exception{return Class.forName(MANAGER).getMethod("f").invoke(null);}
    /** The shipped PlayerSelector returns exactly one AsyncPlayer, whose public a field owns the decoder. */
    static Object activeDecoder()throws Exception{Object player=activePlayer();return player!=null&&"f.b.a.a.a.q0.h.d".equals(player.getClass().getName())?field(player,"a"):player;}
    public static int duration(){try{return Math.max(0,number(call(activePlayer(),"getDuration")));}catch(Throwable ignored){return 0;}}
    public static int position(){try{return Math.max(0,number(call(activePlayer(),"getCurrentPosition")));}catch(Throwable ignored){return 0;}}
    private static final class SeekRequest implements Runnable {
        final Object wrapper,owner,video;final long session;final Handler handler;
        boolean absolute;int value;final ArrayList<Integer> deltas=new ArrayList<>();
        SeekRequest(Object wrapper,Object owner,Object video,long session,Handler handler,boolean absolute,int value){this.wrapper=wrapper;this.owner=owner;this.video=video;this.session=session;this.handler=handler;merge(absolute,value);}
        boolean current(){try{return session==playbackSession&&video==playingVideo.get()&&owner==playingDecoder.get()&&wrapper==activePlayer()&&currentDecoderOwner(owner);}catch(Exception ignored){return false;}}
        boolean merge(boolean absolute,int amount){
            if(absolute){this.absolute=true;value=amount;deltas.clear();return true;}
            int size=deltas.size();if(size>0&&Integer.signum(deltas.get(size-1))==Integer.signum(amount)){deltas.set(size-1,(int)Math.max(Integer.MIN_VALUE,Math.min(Integer.MAX_VALUE,(long)deltas.get(size-1)+amount)));return true;}
            if(size>=32)return false;deltas.add(amount);return true;
        }
        @Override public void run(){
            final boolean fixed;final int amount;final ArrayList<Integer> steps;
            synchronized(snapshotLock){if(pendingSeek!=this)return;pendingSeek=null;if(!current())return;fixed=absolute;amount=value;steps=new ArrayList<>(deltas);}
            try{
                // Original AsyncPlayer.d$i performs only inner.seekTo on this exact Handler.
                // Read at execution time, then clamp, so a cached UI timestamp never drives seek.
                long wanted=fixed?amount:Math.max(0,number(call(owner,"getCurrentPosition")));
                if(!current())return;
                int duration=Math.max(0,number(call(owner,"getDuration")));
                if(!current())return;
                int limit=duration>0?duration:Integer.MAX_VALUE;
                if(fixed)wanted=Math.max(0,Math.min(limit,wanted));
                // Preserve order when direction reverses at either boundary. Combining +10/-10
                // into zero would otherwise lose the original clamp at the end of a video.
                for(int delta:steps)wanted=Math.max(0,Math.min(limit,wanted+delta));
                int target=(int)Math.max(0,Math.min(limit,wanted));
                owner.getClass().getMethod("seekTo",int.class).invoke(owner,target);
                synchronized(snapshotLock){if(current()){sampledPlayback=new PlaybackSnapshot(0,0,false,session);sampledSession=session;lastSnapshotRequestMs=0;}}
            }catch(Exception unavailable){log("seek unavailable",unavailable);}
        }
    }
    /** null means an unrelated non-AsyncPlayer implementation keeps its existing compatibility path. */
    private static Boolean seekOnNativeThread(boolean absolute,int value){
        try{
            Object wrapper=activePlayer();if(wrapper==null||!"f.b.a.a.a.q0.h.d".equals(wrapper.getClass().getName()))return null;
            Object owner=playingDecoder.get(),video=playingVideo.get(),rawHandler=field(wrapper,"c");long session=playbackSession;
            if(owner==null||video==null||!(rawHandler instanceof Handler)||!currentDecoderOwner(owner))return Boolean.FALSE;
            owner.getClass().getMethod("seekTo",int.class); // Fail before accepting unsupported calls.
            synchronized(snapshotLock){
                if(pendingSeek!=null){if(pendingSeek.current())return pendingSeek.merge(absolute,value);pendingSeek.handler.removeCallbacks(pendingSeek);pendingSeek=null;}
                SeekRequest request=new SeekRequest(wrapper,owner,video,session,(Handler)rawHandler,absolute,value);if(!request.current())return Boolean.FALSE;
                pendingSeek=request;if(!request.handler.post(request)){if(pendingSeek==request)pendingSeek=null;return Boolean.FALSE;}return Boolean.TRUE;
            }
        }catch(Exception unavailable){log("seek unavailable",unavailable);return Boolean.FALSE;}
    }
    public static boolean seekBy(int deltaMs){PlaybackDelegate inline=owner();if(inline!=null)return inline.seekBy(deltaMs);Boolean queued=seekOnNativeThread(false,deltaMs);return queued!=null?queued:seekTo((int)Math.max(0,Math.min((long)Integer.MAX_VALUE,(long)position()+deltaMs)));}
    public static boolean seekTo(int millis){PlaybackDelegate inline=owner();if(inline!=null)return inline.seekTo(millis);Boolean queued=seekOnNativeThread(true,millis);if(queued!=null)return queued;try{int duration=duration();int target=Math.max(0,duration>0?Math.min(duration,millis):millis);Object player=activePlayer();if(player==null)return false;player.getClass().getMethod("seekTo",int.class).invoke(player,target);return true;}catch(Throwable error){log("seek unavailable",error);return false;}}
    /** Pause without side effects: no retry of a failed in-process row, no start when already paused. */
    public static boolean pausePlayback(){PlaybackDelegate inline=owner();if(inline!=null)return inline.pause();return !isPaused()&&togglePlayback();}
    public static boolean isPaused(){PlaybackDelegate inline=owner();if(inline!=null)return inline.paused();if(MediaSourceResolver.hasPendingPlay())return MediaSourceResolver.pendingPaused();try{Class<?> c=Class.forName(MANAGER);return Boolean.TRUE.equals(c.getMethod("j").invoke(c.getField("p").get(null)));}catch(Throwable ignored){return false;}}
    public static boolean togglePlayback(){PlaybackDelegate inline=owner();if(inline!=null)return inline.toggle();if(MediaSourceResolver.togglePendingPlayback())return true;try{Class<?> c=Class.forName(MANAGER);Object aweme=c.getField("b").get(null);if(aweme==null)return false;Object manager=c.getField("p").get(null);pendingPauseAid=null;c.getMethod("c",aweme.getClass(),int.class).invoke(manager,aweme,position());return true;}catch(Throwable error){log("play toggle unavailable",error);return false;}}
    /** Call on the UI thread after setQuality. Native Playing/Paused must Stop before accepting Play. */
    static void clearAutomaticSelection(Object aweme)throws Exception{
        Object video=call(aweme,"getVideo");if(video==null)return;
        Object atomic=call(video,"getBitrateSelectResultAtomicReference");if(atomic instanceof AtomicReference)((AtomicReference<?>)atomic).set(null);
        synchronized(videoDiagnostics){SelectionDiagnostics old=videoDiagnostics.get(video);if(old!=null)videoDiagnostics.put(video,new SelectionDiagnostics(AUTO,old.returnedCount,old.supportedCount,old.rejectedCodec,old.rejectedAddress,old.rejectedCapability,old.maxReturnedAvc,old.maxReturnedHevc,old.maxSupportedAvc,old.maxSupportedHevc,null,old.actual,"original_auto",old.session));}
    }
    public static boolean applyCurrentQuality(){
        PlaybackDelegate inline=owner();if(inline!=null)return inline.reloadQuality();
        if(MediaSourceResolver.hasPendingPlay())return true; // queued initial Play will select the newly chosen target
        try{if(Looper.myLooper()!=Looper.getMainLooper())return false;Class<?> c=Class.forName(MANAGER);Object manager=c.getField("p").get(null),aweme=c.getField("b").get(null);if(aweme==null)return false;
            boolean paused=isPaused();String aid=String.valueOf(call(aweme,"getAid"));pendingPauseAid=paused?aid:null;
            int position=position();String attach=String.valueOf(c.getField("d").get(null));float speed=c.getField("e").getFloat(null);
            if(quality==AUTO)clearAutomaticSelection(aweme);
            // Stop(reset=false) preserves the surface and original media cache; it emits no Complete event.
            c.getMethod("z",boolean.class,String.class,String.class).invoke(manager,false,attach,aid);
            c.getMethod("w",aweme.getClass(),int.class,String.class,float.class).invoke(manager,aweme,position,attach,speed);return true;
        }catch(Throwable error){pendingPauseAid=null;log("quality reload unavailable",error);return false;}
    }
    private static Object call(Object object,String name)throws Exception{if(object==null)return null;return object.getClass().getMethod(name).invoke(object);}
    private static Object field(Object object,String name)throws Exception{if(object==null)return null;try{return object.getClass().getField(name).get(object);}catch(NoSuchFieldException error){return null;}}
    private static int number(Object value){return value instanceof Number?((Number)value).intValue():0;}
    public static void visibilitySafety(){telemetry("visibilityFailure=native_safety actual="+dimensions());}
    public static void visibilityRedirect(){SelectionDiagnostics d=currentDiagnostics();telemetry("visibilityFailure=native_redirect source="+(d==null?"unknown":d.result)+" actual="+dimensions());}
    private static void telemetry(String message){try{Log.i("CarplayTV",message);}catch(Throwable ignored){}}
    private static void log(String message,Throwable error){try{Log.w("CarplayTV",message+" "+error.getClass().getSimpleName());}catch(Throwable ignored){}}
}
