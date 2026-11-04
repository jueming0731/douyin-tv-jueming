package org.tv.douyin.patch;

import android.content.Context;
import android.view.Surface;
import java.lang.reflect.*;
import java.util.*;

/** Uses the app's existing ExoPlayer classes. No packaged player/JNI/network dependency. */
final class NativeExoEngine {
    interface Events {void prepared();void frame();void size(int w,int h);void error(int code);void ended();}
    private Object player;
    private boolean closed,prepared;
    private static final String EXO="com.google.android.exoplayer2.";
    static void verifyRuntime()throws Exception{
        // The shipped 2.13-era core only has SimpleExoPlayer.Builder(Context, RenderersFactory),
        // exactly what the original q0.h.f uses; ExoPlayer.Builder(Context) does not exist there.
        Class.forName(EXO+"SimpleExoPlayer$Builder").getConstructor(Context.class,Class.forName(EXO+"RenderersFactory"));
        Class.forName(EXO+"SimpleExoPlayer$Builder").getMethod("setLoadControl",Class.forName(EXO+"LoadControl"));
        Class.forName(EXO+"SimpleExoPlayer$Builder").getMethod("build");
        Class<?> load=Class.forName(EXO+"DefaultLoadControl$Builder");
        load.getConstructor();load.getMethod("setTargetBufferBytes",int.class);
        load.getMethod("setBufferDurationsMs",int.class,int.class,int.class,int.class);
        load.getMethod("setPrioritizeTimeOverSizeThresholds",boolean.class);load.getMethod("build");
        Class.forName(EXO+"DefaultRenderersFactory").getConstructor(Context.class);
        Class.forName(EXO+"DefaultRenderersFactory").getMethod("setMediaCodecSelector",Class.forName(EXO+"mediacodec.MediaCodecSelector"));
        Class.forName(EXO+"ExoPlayer").getMethod("setVideoSurface",Surface.class);
        Class.forName(EXO+"ExoPlayer").getMethod("setMediaSource",Class.forName(EXO+"source.MediaSource"));
        Class.forName(EXO+"Player").getMethod("addListener",Class.forName(EXO+"Player$Listener"));
        Class.forName(EXO+"mediacodec.MediaCodecInfo").getField("hardwareAccelerated");
        Class.forName(EXO+"source.ProgressiveMediaSource$Factory").getConstructor(Class.forName(EXO+"upstream.DataSource$Factory"));
    }
    void prepare(Context context,NativePlaybackSource source,Surface surface,Events events)throws Exception{
        verifyRuntime();source.requireCurrent();
        Object load=Class.forName(EXO+"DefaultLoadControl$Builder").getConstructor().newInstance();
        load.getClass().getMethod("setBufferDurationsMs",int.class,int.class,int.class,int.class).invoke(load,500,3000,250,500);
        load.getClass().getMethod("setTargetBufferBytes",int.class).invoke(load,2*1024*1024);
        load.getClass().getMethod("setPrioritizeTimeOverSizeThresholds",boolean.class).invoke(load,false);
        Object renders=Class.forName(EXO+"DefaultRenderersFactory").getConstructor(Context.class).newInstance(context);
        Class<?> selectorType=Class.forName(EXO+"mediacodec.MediaCodecSelector");Object defaultSelector=selectorType.getField("DEFAULT").get(null);
        Object selector=Proxy.newProxyInstance(selectorType.getClassLoader(),new Class<?>[]{selectorType},(proxy,method,args)->{
            if("getDecoderInfos".equals(method.getName())){
                List<?> all=(List<?>)method.invoke(defaultSelector,args);if(!((String)args[0]).startsWith("video/"))return all;
                ArrayList<Object> hardware=new ArrayList<>();for(Object codec:all)if(codec.getClass().getField("hardwareAccelerated").getBoolean(codec))hardware.add(codec);
                return hardware;
            }
            return proxyObject(proxy,method,args);
        });
        renders.getClass().getMethod("setMediaCodecSelector",selectorType).invoke(renders,selector);
        Class<?> builderType=Class.forName(EXO+"SimpleExoPlayer$Builder");
        Object builder=builderType.getConstructor(Context.class,Class.forName(EXO+"RenderersFactory")).newInstance(context,renders);
        builderType.getMethod("setLoadControl",Class.forName(EXO+"LoadControl")).invoke(builder,load.getClass().getMethod("build").invoke(load));
        player=builderType.getMethod("build").invoke(builder);
        setVolume(0,0);exo("setVideoSurface",new Class<?>[]{Surface.class},surface);
        Class<?> listener=Class.forName(EXO+"Player$Listener");
        Object callbacks=Proxy.newProxyInstance(listener.getClassLoader(),new Class<?>[]{listener},(proxy,method,args)->{
            if(closed)return primitiveDefault(method.getReturnType());
            String name=method.getName();
            if("onPlaybackStateChanged".equals(name)){
                int state=(Integer)args[0];if(state==3&&!prepared){prepared=true;events.prepared();}if(state==4)events.ended();
            }else if("onRenderedFirstFrame".equals(name))events.frame();
            else if("onPlayerError".equals(name))events.error(-1);
            else if("onVideoSizeChanged".equals(name)&&args!=null&&args.length==1){
                Object size=args[0];int width=size.getClass().getField("width").getInt(size),height=size.getClass().getField("height").getInt(size);
                float ratio=size.getClass().getField("pixelWidthHeightRatio").getFloat(size);
                if(size.getClass().getField("unappliedRotationDegrees").getInt(size)!=0){events.error(-2);return null;}
                events.size(Math.max(1,Math.round(width*(ratio>0?ratio:1))),height);
            }
            return method.getDeclaringClass()==Object.class?proxyObject(proxy,method,args):primitiveDefault(method.getReturnType());
        });
        call("addListener",new Class<?>[]{listener},callbacks);
        exo("setMediaSource",new Class<?>[]{Class.forName(EXO+"source.MediaSource")},source.mediaSource());
        if(source.startPositionMs>0)seekTo(source.startPositionMs);
        call("prepare",new Class<?>[0]);
    }
    private static Object primitiveDefault(Class<?> type){if(type==boolean.class)return false;if(type==int.class)return 0;if(type==long.class)return 0L;return null;}
    private static Object proxyObject(Object proxy,Method method,Object[] args){if("equals".equals(method.getName()))return args!=null&&proxy==args[0];if("hashCode".equals(method.getName()))return System.identityHashCode(proxy);return "NativeExoListener";}
    private Object call(String name,Class<?>[] types,Object... args){try{return Class.forName(EXO+"Player").getMethod(name,types).invoke(player,args);}catch(Exception e){throw new IllegalStateException("Native Exo operation unavailable");}}
    private Object exo(String name,Class<?>[] types,Object... args){try{return Class.forName(EXO+"ExoPlayer").getMethod(name,types).invoke(player,args);}catch(Exception e){throw new IllegalStateException("Native Exo operation unavailable");}}
    void setVolume(float l,float r){if(player!=null)call("setVolume",new Class<?>[]{float.class},Math.min(l,r));}
    void start(){call("setPlayWhenReady",new Class<?>[]{boolean.class},true);}void pause(){call("setPlayWhenReady",new Class<?>[]{boolean.class},false);}
    /** Non-blocking: the playback thread releases codecs; the app thread is not held for release(). */
    void stop(){closed=true;if(player!=null)call("stop",new Class<?>[0]);}
    void release(){closed=true;if(player!=null){call("release",new Class<?>[0]);player=null;}}
    boolean isPlaying(){return (Boolean)call("getPlayWhenReady",new Class<?>[0]);}
    long getCurrentPosition(){return ((Number)call("getCurrentPosition",new Class<?>[0])).longValue();}
    long getDuration(){return Math.max(0,((Number)call("getDuration",new Class<?>[0])).longValue());}
    void seekTo(long position){call("seekTo",new Class<?>[]{long.class},position);}

    /** What the decoder really receives: the playing video Format and its render counters. */
    static final class Stats {int width,height,bitrate,rendered=-1,dropped=-1;float frameRate=-1;String mime;}
    private static volatile Method formatGetter,countersGetter;
    /** Main (player) thread; null when no player. Missing members leave their value unknown. */
    Stats stats(){
        Object p=player;if(p==null||closed)return null;
        Stats s=new Stats();
        try{
            Method m=formatGetter;if(m==null)formatGetter=m=Class.forName(EXO+"SimpleExoPlayer").getMethod("getVideoFormat");
            Object f=m.invoke(p);
            if(f!=null){Class<?> t=f.getClass();
                s.width=t.getField("width").getInt(f);s.height=t.getField("height").getInt(f);s.frameRate=t.getField("frameRate").getFloat(f);
                int average=t.getField("averageBitrate").getInt(f),any=t.getField("bitrate").getInt(f);s.bitrate=average>0?average:any;
                Object mime=t.getField("sampleMimeType").get(f);s.mime=mime instanceof String?(String)mime:null;}
        }catch(Exception unavailable){/* keep unknown */}
        try{
            Method m=countersGetter;if(m==null)countersGetter=m=Class.forName(EXO+"SimpleExoPlayer").getMethod("getVideoDecoderCounters");
            Object c=m.invoke(p);
            if(c!=null){Class<?> t=c.getClass();s.rendered=t.getField("renderedOutputBufferCount").getInt(c);s.dropped=t.getField("droppedBufferCount").getInt(c);}
        }catch(Exception unavailable){/* keep unknown */}
        return s;
    }
}
