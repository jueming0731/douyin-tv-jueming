package org.tv.douyin.patch;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.List;

/** One next-item prefix in the shipped Exo SimpleCache, not an independent download cache. */
public final class NativePreload {
    static final long PREFIX_BYTES=2L*1024*1024, DEADLINE_MS=4000;
    private static final Object LOCK=new Object();
    private static WeakReference<Object> wanted=new WeakReference<>(null);
    private static int target;
    private static long generation;
    private static boolean running;
    private static volatile Object writer;
    private NativePreload(){}
    public static void offer(Object video){
        if(video==null)return;
        synchronized(LOCK){int q=QualityPolicy.getQuality(null);if(video==wanted.get()&&q==target)return;wanted=new WeakReference<>(video);target=q;generation++;cancelWriter();if(running)return;running=true;}
        Thread worker=new Thread(NativePreload::work,"TVNextMedia");worker.setDaemon(true);worker.setPriority(Thread.MIN_PRIORITY);worker.start();
    }
    public static void cancel(){synchronized(LOCK){wanted.clear();generation++;cancelWriter();}}
    private static void cancelWriter(){Object value=writer;if(value!=null)try{value.getClass().getMethod("cancel").invoke(value);}catch(Exception ignored){}}
    private static void work(){
        long handled=-1;
        while(true){Object video;long token;int selected;
            synchronized(LOCK){video=wanted.get();token=generation;selected=target;if(video==null||token==handled){running=false;return;}handled=token;}
            cache(video,selected,token);
        }
    }
    private static boolean current(Object video,int selected,long token){boolean matches;synchronized(LOCK){matches=token==generation&&wanted.get()==video&&selected==QualityPolicy.getQuality(null);}return matches&&MediaSourceResolver.canPreload(video);}
    private static void cache(Object video,int selected,long token){
        Object source=null;Handler main=new Handler(Looper.getMainLooper());Runnable timeout=null;
        try{
            if(!current(video,selected,token))return;
            Object engine=QualityPolicy.activeDecoder();
            if(engine==null||!"f.b.a.a.a.q0.h.f".equals(engine.getClass().getName()))return; // TT keeps its existing native preloader.
            Object address=QualityPolicy.selectAddress(video);if(address==null&&selected==QualityPolicy.AUTO)address=call(video,"getProperPlayAddr");
            if(address==null||!"URL_MP4".equals(String.valueOf(call(address,"getSourceType"))))return;
            Object raw=call(address,"getUrlList");if(!(raw instanceof List)||((List<?>)raw).isEmpty())return;
            String url=String.valueOf(((List<?>)raw).get(0));java.net.URI uri=new java.net.URI(url);
            if(!("https".equalsIgnoreCase(uri.getScheme())||"http".equalsIgnoreCase(uri.getScheme()))||uri.getHost()==null||uri.getUserInfo()!=null)return;
            String key=(String)Class.forName("f.b.a.a.a.g0.a.k.c$a").getMethod("d0",Class.forName("f.b.a.a.a.d.m.m")).invoke(null,address);
            if(key==null||key.isEmpty()||!current(video,selected,token))return;
            Class<?> builderType=Class.forName("com.google.android.exoplayer2.upstream.DataSpec$Builder");Object builder=builderType.getConstructor().newInstance();
            builderType.getMethod("setUri",String.class).invoke(builder,url);builderType.getMethod("setKey",String.class).invoke(builder,key);
            builderType.getMethod("setPosition",long.class).invoke(builder,0L);builderType.getMethod("setLength",long.class).invoke(builder,PREFIX_BYTES);builderType.getMethod("setFlags",int.class).invoke(builder,4);
            PublicMediaHeaders.configurePreload(builder,address,url);
            Object spec=builderType.getMethod("build").invoke(builder);
            Object lazy=Class.forName("f.b.a.a.a.q0.e.y1.d").getField("b").get(null);Object factory=Class.forName("xa.d").getMethod("getValue").invoke(lazy);
            source=factory.getClass().getMethod("createDataSource").invoke(factory);
            Class<?> writerType=Class.forName("com.google.android.exoplayer2.upstream.cache.CacheWriter");
            Object task=writerType.getConstructor(Class.forName("com.google.android.exoplayer2.upstream.cache.CacheDataSource"),Class.forName("com.google.android.exoplayer2.upstream.DataSpec"),byte[].class,Class.forName("com.google.android.exoplayer2.upstream.cache.CacheWriter$ProgressListener")).newInstance(source,spec,new byte[64*1024],null);
            if(!current(video,selected,token))return;
            synchronized(LOCK){if(token!=generation||wanted.get()!=video)return;writer=task;}
            // Cooperative deadline: cancel is checked between reads; native transport owns socket timeouts.
            timeout=()->{try{writerType.getMethod("cancel").invoke(task);}catch(Exception ignored){}};
            main.postDelayed(timeout,DEADLINE_MS);
            writerType.getMethod("cache").invoke(task);
            if(current(video,selected,token))log("mediaPreload=prefix_cached maxBytes="+PREFIX_BYTES+" target="+selected);
        }catch(Exception failure){log("mediaPreload=unavailable cause="+cause(failure));}
        finally{if(timeout!=null)main.removeCallbacks(timeout);synchronized(LOCK){writer=null;}if(source!=null)try{source.getClass().getMethod("close").invoke(source);}catch(Exception ignored){}}
    }
    private static Object call(Object object,String name)throws Exception{return object.getClass().getMethod(name).invoke(object);}
    private static String cause(Throwable failure){for(int i=0;i<8&&failure.getCause()!=null&&failure.getCause()!=failure;i++)failure=failure.getCause();return failure.getClass().getSimpleName();}
    private static void log(String text){try{Log.i("CarplayTV",text);}catch(Throwable ignored){}}
}
