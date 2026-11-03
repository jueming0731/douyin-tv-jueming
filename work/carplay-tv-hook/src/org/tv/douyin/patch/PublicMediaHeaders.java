package org.tv.douyin.patch;

import java.lang.ref.WeakReference;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/** A public media request's context follows its source object, never a global URL/header table. */
public final class PublicMediaHeaders {
    private static final Object LOCK=new Object();
    private static final Map<Object,Scope> requests=new WeakHashMap<>(),redirects=new WeakHashMap<>();
    private static final Map<Object,EngineContext> engines=new WeakHashMap<>();
    private static final Map<Object,Long> appliedDirectives=new WeakHashMap<>();
    private static final ArrayList<PreloadBinding> preloadTasks=new ArrayList<>();
    private static long serial;
    private PublicMediaHeaders(){}
    private static final class Scope {
        final String url;final Object token;
        Scope(String url,Object token){this.url=url;this.token=token;}
    }
    private static final class Directive {
        final WeakReference<Object> engine;final Scope scope;final long sequence;
        Directive(Object engine,Scope scope,long sequence){this.engine=new WeakReference<>(engine);this.scope=scope;this.sequence=sequence;}
    }
    private static final class EngineContext {
        final Scope scope;final String directUrl;
        EngineContext(Scope scope,String directUrl){this.scope=scope;this.directUrl=directUrl;}
    }
    private static final class PreloadBinding {
        final WeakReference<Object> task;final Scope scope;
        PreloadBinding(Object task,Scope scope){this.task=new WeakReference<>(task);this.scope=scope;}
    }
    private static Scope scopeFromFlow(Object flow,String url){
        try{Object provider=flow.getClass().getField("g").get(flow);Object token=NativeRequestGuard.mediaHeaderToken(provider,url);return token==null?null:new Scope(url,token);}
        catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    /** Initial native VideoRequest; source and actual first URL are known together here. */
    public static void bindRequest(Object flow,Object request){
        Scope scope=scopeFromFlow(flow,url(request));synchronized(LOCK){if(scope==null)requests.remove(request);else requests.put(request,scope);}
    }
    /** Redirect callbacks have already passed the guard; the following native c() creates v1. */
    public static void bindRedirect(Object player,Object flow,String url){
        Scope scope=scopeFromFlow(flow,url);synchronized(LOCK){if(scope==null)redirects.remove(player);else redirects.put(player,scope);}
    }
    public static void consumeRedirect(Object player,Object request){
        String url=url(request);synchronized(LOCK){Scope scope=redirects.remove(player);if(scope!=null&&scope.url.equals(url))requests.put(request,scope);else requests.remove(request);}
    }
    private static Scope requestScope(Object request){
        synchronized(LOCK){return requests.get(request);}
    }
    /** Reject a known public request before it can change a player/source; never treat it as native. */
    public static boolean shouldReject(Object request){Scope scope=requestScope(request);return scope!=null&&(!scope.url.equals(url(request))||!NativeRequestGuard.isMediaHeaderTokenCurrent(scope.token));}
    private static String url(Object request){try{Object value=request.getClass().getField("e").get(request);return value instanceof String?(String)value:"";}catch(ReflectiveOperationException|RuntimeException error){return "";}}
    private static boolean credential(String key){return key!=null&&(key.equalsIgnoreCase("Cookie")||key.equalsIgnoreCase("Cookie2")||key.equalsIgnoreCase("Authorization")||key.equalsIgnoreCase("Proxy-Authorization"));}
    private static Map<String,String> publicHeaders(Map<?,?> original){
        Map<String,String> headers=new HashMap<>();
        if(original!=null)for(Map.Entry<?,?> entry:original.entrySet())if(entry.getKey() instanceof String&&entry.getValue() instanceof String){String key=(String)entry.getKey();if(!credential(key)&&!key.equalsIgnoreCase("Referer"))headers.put(key,(String)entry.getValue());}
        headers.put("Referer",MediaSourceResolver.PUBLIC_MEDIA_REFERER);return headers;
    }
    /** private Scope objects cannot be forged by server data or a matching native URL. */
    public static boolean isAnonymousSpec(Object spec){try{return spec!=null&&spec.getClass().getField("customData").get(spec) instanceof Scope;}catch(ReflectiveOperationException|RuntimeException unavailable){return false;}}
    /** BuildUpon preserves URI bytes, range, cache key, flags and method. Scope is request-local. */
    private static void requireCurrent(Scope scope)throws IOException{if(scope.token!=null&&!NativeRequestGuard.isMediaHeaderTokenCurrent(scope.token))throw new IOException("Public media source is no longer current");}
    private static Object scopedSpec(Object spec,Scope scope)throws ReflectiveOperationException,IOException{
        requireCurrent(scope);Object uri=spec.getClass().getField("uri").get(spec);if(uri==null||!scope.url.equals(uri.toString()))throw new IOException("Public media source URI changed");
        if(spec.getClass().getField("httpMethod").getInt(spec)!=1)throw new IOException("Public media requires GET");
        Object builder=spec.getClass().getMethod("buildUpon").invoke(spec);
        Object old=spec.getClass().getField("httpRequestHeaders").get(spec);
        builder.getClass().getMethod("setHttpRequestHeaders",Map.class).invoke(builder,publicHeaders(old instanceof Map?(Map<?,?>)old:null));
        builder.getClass().getMethod("setCustomData",Object.class).invoke(builder,scope);
        return builder.getClass().getMethod("build").invoke(builder);
    }
    /** Dedicated prefix request uses the selected address identity, not a cached URL membership. */
    public static void configurePreload(Object builder,Object address,String url)throws ReflectiveOperationException{
        if(!QualityPolicy.isSupplementAddress(address))return;
        builder.getClass().getMethod("setHttpRequestHeaders",Map.class).invoke(builder,publicHeaders(null));
        builder.getClass().getMethod("setCustomData",Object.class).invoke(builder,new Scope(url,null));
    }
    /** Native PreloadTask equality uses its cache key; weak identity matching is essential. */
    public static void bindNativePreload(Object task,Object address){
        String url="";try{Object value=task.getClass().getField("a").get(task);if(value instanceof String)url=(String)value;}catch(ReflectiveOperationException|RuntimeException ignored){}
        boolean supplement=!url.isEmpty()&&QualityPolicy.isSupplementAddress(address);
        synchronized(LOCK){for(Iterator<PreloadBinding> i=preloadTasks.iterator();i.hasNext();){Object old=i.next().task.get();if(old==null||old==task)i.remove();}if(supplement)preloadTasks.add(new PreloadBinding(task,new Scope(url,null)));}
    }
    public static void configureTtPreload(Object item,Object task){
        Scope scope=null;synchronized(LOCK){for(Iterator<PreloadBinding> i=preloadTasks.iterator();i.hasNext();){PreloadBinding b=i.next();Object owner=b.task.get();if(owner==null)i.remove();else if(owner==task)scope=b.scope;}}
        if(scope==null)return;
        try{Object url=task.getClass().getField("a").get(task);if(!scope.url.equals(url))throw new IllegalStateException("Public preload URI changed");item.getClass().getMethod("setCustomHeader",String.class,String.class).invoke(item,"Referer",MediaSourceResolver.PUBLIC_MEDIA_REFERER);}
        catch(ReflectiveOperationException error){throw new IllegalStateException("Public preload context unavailable",error);}
    }
    /** Copy the original media factory's settings; never mutate its shared transport defaults. */
    public static Object exoFactory(Object original,Object request){
        Scope scope=requestScope(request);if(scope==null)return original;
        try{
            Class<?> factoryType=original.getClass(),dataFactory=Class.forName("com.google.android.exoplayer2.upstream.DataSource$Factory"),resolverType=Class.forName("com.google.android.exoplayer2.upstream.ResolvingDataSource$Resolver");
            Object upstream=factoryType.getField("dataSourceFactory").get(original);
            Object resolver=Proxy.newProxyInstance(resolverType.getClassLoader(),new Class<?>[]{resolverType},(proxy,method,args)->{
                if(method.getName().equals("resolveDataSpec"))return scopedSpec(args[0],scope);
                if(method.getName().equals("resolveReportedUri"))return args[0];
                return objectMethod(proxy,method,args);
            });
            Object wrapper=Class.forName("com.google.android.exoplayer2.upstream.ResolvingDataSource$Factory").getConstructor(dataFactory,resolverType).newInstance(upstream,resolver);
            Class<?> extractor=Class.forName("com.google.android.exoplayer2.source.ProgressiveMediaExtractor$Factory");
            Object copy=factoryType.getConstructor(dataFactory,extractor).newInstance(wrapper,factoryType.getField("progressiveMediaExtractorFactory").get(original));
            for(String field:new String[]{"continueLoadingCheckIntervalBytes","customCacheKey","drmSessionManagerProvider","loadErrorHandlingPolicy","tag","usingCustomDrmSessionManagerProvider"})factoryType.getField(field).set(copy,factoryType.getField(field).get(original));
            return copy;
        }catch(ReflectiveOperationException|RuntimeException error){throw new IllegalStateException("Public media request wrapper unavailable",error);}
    }
    private static Object objectMethod(Object proxy,Method method,Object[] args){if(method.getName().equals("equals"))return args!=null&&args.length==1&&proxy==args[0];if(method.getName().equals("hashCode"))return System.identityHashCode(proxy);return "PublicMediaRequest";}
    /** Called after setDirectUrl; reuse its serial engine queue before play(). The private
     * directive is consumed before native header String casts, never serialized to HTTP. */
    public static boolean configureTt(Object engine,Object request){
        Scope scope=requestScope(request);
        // Both native player entry points reject this before setDirectUrl. Also prevent a late
        // direct caller from minting a newer directive over a different current engine context.
        if(scope!=null&&shouldReject(request))return true;
        Directive directive;synchronized(LOCK){directive=new Directive(engine,scope,++serial);}
        try{Object looper=engine.getClass().getField("mLooperThread").get(engine);
            boolean queue=Boolean.TRUE.equals(looper.getClass().getMethod("checkEngineLooperThread",boolean.class).invoke(looper,false));
            if(queue)looper.getClass().getMethod("postEngineMessage",int.class,int.class,int.class,Object.class,Object.class).invoke(looper,0x39,0,0,directive,null);
            else consumeTtDirective(engine,directive);
            return scope!=null;
        }catch(ReflectiveOperationException|RuntimeException error){throw new IllegalStateException("Public media engine scope unavailable",error);}
    }
    /** Executed on the actual TT engine looper. Only scope changes, never mHeaders. */
    public static boolean consumeTtDirective(Object engine,Object value){
        if(!(value instanceof Directive))return false;Directive directive=(Directive)value;
        if(directive.engine.get()!=engine)return true;
        String direct="";try{Object actual=engine.getClass().getField("mDirectURL").get(engine);if(actual instanceof String)direct=(String)actual;}catch(ReflectiveOperationException|RuntimeException ignored){}
        synchronized(LOCK){Long applied=appliedDirectives.get(engine);if(applied!=null&&applied>=directive.sequence)return true;appliedDirectives.put(engine,directive.sequence);engines.put(engine,new EngineContext(directive.scope,direct));}
        return true;
    }
    public static void resetTt(Object engine){synchronized(LOCK){engines.remove(engine);}}
    /** A copy reaches only this setDataSource call. Native headers need no later restoration. */
    @SuppressWarnings("unchecked")
    public static Map<?,?> ttHeaders(Object engine,Object actualUri,Map<?,?> original)throws IOException{
        EngineContext context;synchronized(LOCK){context=engines.get(engine);}if(context==null||context.scope==null)return original;
        requireCurrent(context.scope);if(context.directUrl.isEmpty()||actualUri==null||!context.directUrl.equals(actualUri.toString()))throw new IOException("Public engine source changed");
        return publicHeaders(original);
    }
    /** Final transport merge, including factory defaults, must not reintroduce credentials. */
    public static Map<?,?> transportHeaders(Object spec,Map<?,?> original)throws IOException{
        if(!isAnonymousSpec(spec))return original;
        try{requireCurrent((Scope)spec.getClass().getField("customData").get(spec));}catch(ReflectiveOperationException error){throw new IOException("Public media context unavailable",error);}
        return publicHeaders(original);
    }
}
