package org.tv.douyin.patch;

import java.io.IOException;
import java.lang.reflect.*;
import java.net.URI;
import java.util.List;

/** In-process native model and cache transport. Never exports cookies or builds a new HTTP client. */
final class NativePlaybackSource {
    /** Rebound when the original code replaces the row's Aweme object under the same aid. */
    volatile Object aweme;
    final Object video,address;
    final String id,url,key;
    final long scope,expires;
    final int width,height,fps;
    /** User quality setting this source was resolved for (QualityPolicy.getQuality). */
    final int quality=QualityPolicy.getQuality(null);
    final boolean avc,hevc;
    long startPositionMs;
    NativePlaybackSource(Object aweme,Object video,Object address,long scope)throws Exception {
        if(aweme==null||video==null||address==null)throw new IllegalArgumentException("missing native source");
        this.aweme=aweme;this.video=video;this.address=address;this.scope=scope;
        Object aid=call(aweme,"getAid");if(!(aid instanceof String)||((String)aid).isEmpty())throw new IllegalArgumentException("missing identity");id=(String)aid;
        if(!"URL_MP4".equals(String.valueOf(call(address,"getSourceType"))))throw new IllegalArgumentException("native progressive source required");
        Object raw=call(address,"getUrlList");if(!(raw instanceof List)||((List<?>)raw).isEmpty()||!(((List<?>)raw).get(0) instanceof String))throw new IllegalArgumentException("missing native URL");
        url=(String)((List<?>)raw).get(0);URI uri=new URI(url);
        if(!("https".equalsIgnoreCase(uri.getScheme())||"http".equalsIgnoreCase(uri.getScheme()))||uri.getHost()==null||uri.getUserInfo()!=null)throw new IllegalArgumentException("invalid native URL");
        key=(String)Class.forName("f.b.a.a.a.g0.a.k.c$a").getMethod("d0",Class.forName("f.b.a.a.a.d.m.m")).invoke(null,address);
        if(key==null||key.isEmpty())throw new IllegalArgumentException("missing native cache key");
        long expiry=0;try{expiry=address.getClass().getField("cdnUrlExpired").getLong(address);}catch(ReflectiveOperationException absent){}
        expires=expiry;QualityPolicy.SelectionDiagnostics d=QualityPolicy.diagnosticsFor(video);QualityPolicy.SourceInfo info=d==null?null:d.selected;
        int w=info==null?0:info.width,h=info==null?0:info.height,f=info==null?0:info.fps;boolean hevcSource=info!=null&&info.hevc,known=info!=null;
        if(!known){
            // AUTO keeps the native choice, which has no selector diagnostics: read the shipped
            // models instead (Video size, PlayAddr codec). Frame rate is unknown there; 30 is
            // the feed norm and only feeds the device capability query.
            try{w=((Number)call(video,"getWidth")).intValue();h=((Number)call(video,"getHeight")).intValue();
                hevcSource=Boolean.TRUE.equals(call(address,"isH265"));f=30;known=w>0&&h>0;}
            catch(Exception unavailable){w=0;h=0;f=0;known=false;}
        }
        width=w;height=h;fps=f;avc=known&&!hevcSource;hevc=known&&hevcSource;
        requireCurrent();
    }
    void requireStreamable()throws IOException{
        if(MediaSourceResolver.restrictedForPlayer(aweme))throw new IOException("native source restricted");
    }
    /** Same readiness scope and still playable. No local-clock expiry: TV clocks are often wrong
     * (and the native Video's expiry is not the selected address's); a really expired URL is
     * rejected by the CDN, which fails over / retries like any other load error. */
    void requireCurrent()throws IOException{
        if(!MediaSourceResolver.isReadinessScope(scope)||MediaSourceResolver.restrictedForPlayer(aweme))throw new IOException("native source no longer current");
    }
    /** Same factory and request-scoping route as NativePreload; native defaults remain native. */
    Object mediaSource()throws Exception {
        requireCurrent();Object lazy=Class.forName("f.b.a.a.a.q0.e.y1.d").getField("b").get(null);
        Object nativeFactory=Class.forName("xa.d").getMethod("getValue").invoke(lazy);
        if(nativeFactory==null)throw new IllegalStateException("native cache factory unavailable");
        Class<?> factory=Class.forName("com.google.android.exoplayer2.upstream.DataSource$Factory");
        Class<?> resolver=Class.forName("com.google.android.exoplayer2.upstream.ResolvingDataSource$Resolver");
        Object scoped=Proxy.newProxyInstance(resolver.getClassLoader(),new Class<?>[]{resolver},(proxy,method,args)->{
            if("resolveDataSpec".equals(method.getName())){
                // A stream that has started keeps loading: readiness-scope changes (account refresh,
                // preload window resets) and our clock-based expiry guess never cut it mid-play. The
                // CDN itself rejects a really expired URL, which then fails and retries normally.
                requireStreamable();Object spec=args[0],uri=spec.getClass().getField("uri").get(spec);
                if(uri==null||!url.equals(uri.toString()))throw new IOException("native representation changed");
                Object builder=call(spec,"buildUpon");
                PublicMediaHeaders.configurePreload(builder,address,url);
                return call(builder,"build");
            }
            if("resolveReportedUri".equals(method.getName()))return args[0];
            if("equals".equals(method.getName()))return proxy==args[0];
            if("hashCode".equals(method.getName()))return System.identityHashCode(proxy);
            return "NativePlaybackResolver";
        });
        Object wrapped=Class.forName("com.google.android.exoplayer2.upstream.ResolvingDataSource$Factory")
            .getConstructor(factory,resolver).newInstance(nativeFactory,scoped);
        Object progressive=Class.forName("com.google.android.exoplayer2.source.ProgressiveMediaSource$Factory").getConstructor(factory).newInstance(wrapped);
        progressive.getClass().getMethod("setCustomCacheKey",String.class).invoke(progressive,key);
        Class<?> itemType=Class.forName("com.google.android.exoplayer2.MediaItem");
        Object item=itemType.getMethod("fromUri",String.class).invoke(null,url);
        return progressive.getClass().getMethod("createMediaSource",itemType).invoke(progressive,item);
    }
    static Object call(Object object,String name)throws Exception {if(object==null)throw new IllegalArgumentException("null native object");return object.getClass().getMethod(name).invoke(object);}
}
