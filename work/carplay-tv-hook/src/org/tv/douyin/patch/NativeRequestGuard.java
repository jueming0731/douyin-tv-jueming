package org.tv.douyin.patch;

import android.os.Handler;
import android.os.Looper;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.lang.reflect.InvocationHandler;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.net.URI;

/** Bounds same-representation recovery and attributes callbacks; native safety still decides access. */
public final class NativeRequestGuard {
    private static final Object LOCK=new Object();
    private static final Map<Object,State> states=new WeakHashMap<>();
    private static WeakReference<Object> intendedAweme=new WeakReference<>(null);
    private static String intendedAid="",intendedAttach="";
    private static boolean intendedKnown;
    private static long serial,qualityRevision;
    private NativeRequestGuard(){}
    private static final class State {
        long source,request,qualityRevision;boolean active;
        List<String> alternates=Collections.emptyList();int nextAlternate;
        String primary;boolean supplement;
        WeakReference<Object> model=new WeakReference<>(null);
        final Set<String> failedUrls=new LinkedHashSet<>();
        String lastUrl;boolean refreshAttempted,refreshPending;
    }
    private static final class Ticket {
        final WeakReference<Object> provider;
        final long source,request,qualityRevision;
        final boolean supplement;
        final Object success;
        Ticket(Object provider,State state,Object success){this.provider=new WeakReference<>(provider);source=state.source;request=state.request;qualityRevision=state.qualityRevision;supplement=state.supplement;this.success=success;}
    }

    /** Called by original provider.d(model), including a new source for the same video. */
    public static void invalidate(Object provider){
        if(provider==null)return;
        synchronized(LOCK){State state=state(provider);state.source=++serial;state.qualityRevision=qualityRevision;state.active=false;state.alternates=Collections.emptyList();state.nextAlternate=0;state.primary=null;state.supplement=false;state.model.clear();state.failedUrls.clear();state.lastUrl=null;state.refreshAttempted=false;state.refreshPending=false;}
    }
    /** Original provider.d installs one encoded representation. Never mix another model's codec/URLs. */
    public static void installSource(Object provider,Object model){
        if(provider==null)return;
        List<String> urls=alternateUrls(model);
        String primary=null;boolean supplement=false;
        try{Object raw=model.getClass().getMethod("getUrlList").invoke(model);if(raw instanceof List&&!((List<?>)raw).isEmpty()&&((List<?>)raw).get(0) instanceof String)primary=(String)((List<?>)raw).get(0);
            supplement=Boolean.TRUE.equals(Class.forName("org.tv.douyin.patch.QualityPolicy").getMethod("isSupplementAddress",Object.class).invoke(null,model));
        }catch(ReflectiveOperationException|RuntimeException unavailable){/* Unknown sources retain native URL formatting. */}
        synchronized(LOCK){State state=state(provider);state.source=++serial;state.qualityRevision=qualityRevision;state.active=false;state.alternates=urls;state.nextAlternate=0;state.primary=primary;state.supplement=supplement;state.model=new WeakReference<>(model);state.failedUrls.clear();state.lastUrl=primary;state.refreshAttempted=false;state.refreshPending=false;}
    }
    /** Invalidate recovery only, including A -> B -> A preferences; normal playback is untouched. */
    public static void onQualityChanged(){synchronized(LOCK){qualityRevision++;for(State state:states.values()){state.active=false;state.refreshPending=false;}}}
    /** Only a selected supplemental model's exact issued first URL bypasses legacy app parameters. */
    public static boolean preserveSourceUrl(Object provider,String url){
        synchronized(LOCK){State state=states.get(provider);return state!=null&&state.supplement&&url!=null&&url.equals(state.primary)&&isHttpUrl(url);}
    }
    private static final class MediaHeaderToken {
        final WeakReference<Object> provider,model;final long source,quality;final String url;
        MediaHeaderToken(Object provider,State state,String url){this.provider=new WeakReference<>(provider);model=new WeakReference<>(state.model.get());source=state.source;quality=state.qualityRevision;this.url=url;}
    }
    /** An opaque request capability from the installed model, never a hostname/URL registry. */
    public static Object mediaHeaderToken(Object provider,String url){
        synchronized(LOCK){State state=states.get(provider);
            if(state==null||!state.supplement||state.model.get()==null||!isHttpUrl(url)||!url.equals(state.lastUrl))return null;
            return new MediaHeaderToken(provider,state,url);
        }
    }
    public static boolean isMediaHeaderTokenCurrent(Object value){
        if(!(value instanceof MediaHeaderToken))return false;MediaHeaderToken token=(MediaHeaderToken)value;
        synchronized(LOCK){State state=states.get(token.provider.get());return state!=null&&state.supplement&&state.source==token.source&&state.qualityRevision==token.quality&&token.quality==qualityRevision&&token.model.get()!=null&&state.model.get()==token.model.get()&&!expiredModel(token.model.get())&&token.url.equals(state.lastUrl)&&!restrictedCurrent();}
    }
    /** Both native HTTP implementations carry our success callback, even without a provider field. */
    public static boolean preserveRedirectUrl(Object success,String url){
        if(success==null||!Proxy.isProxyClass(success.getClass())||!isHttpUrl(url))return false;
        try{InvocationHandler handler=Proxy.getInvocationHandler(success);return handler instanceof GuardedCallback&&((GuardedCallback)handler).ticket.supplement;}
        catch(RuntimeException unavailable){return false;}
    }
    private static boolean isHttpUrl(String url){
        try{URI uri=new URI(url);String scheme=uri.getScheme();return ("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))&&uri.getHost()!=null;}
        catch(Exception invalid){return false;}
    }
    public static void redirectExhausted(){telemetry("nativeMediaRecovery=exhausted outcome=playback_error");}
    private static List<String> alternateUrls(Object model){
        try{
            Object type=model.getClass().getMethod("getSourceType").invoke(model);
            if(!(type instanceof Enum)||((Enum<?>)type).ordinal()!=0)return Collections.emptyList();
            Object raw=model.getClass().getMethod("getUrlList").invoke(model);
            if(!(raw instanceof List)||((List<?>)raw).size()<2)return Collections.emptyList();
            List<?> values=(List<?>)raw;LinkedHashSet<String> seen=new LinkedHashSet<>();
            if(values.get(0) instanceof String)seen.add((String)values.get(0));
            ArrayList<String> result=new ArrayList<>();
            for(int i=1;i<values.size()&&result.size()<3;i++){
                Object value=values.get(i);if(!(value instanceof String))continue;String url=(String)value;
                if(!seen.add(url)||!isMediaUrl(url))continue;result.add(url);
            }
            return result;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return Collections.emptyList();}
    }
    private static boolean isMediaUrl(String url){
        try{URI uri=new URI(url);String scheme=uri.getScheme(),path=uri.getRawPath();
            return ("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))&&uri.getHost()!=null
                    &&path!=null&&!path.contains("/aweme/v1/play/")&&!path.contains("/aweme/v2/play/");
        }catch(Exception invalid){return false;}
    }
    /** Called after callbacks() and before the original one-shot /play redirect. */
    public static boolean tryAlternate(Object provider,Object success){
        final GuardedCallback callbackGuard;
        try{InvocationHandler handler=success!=null&&Proxy.isProxyClass(success.getClass())?Proxy.getInvocationHandler(success):null;
            if(!(handler instanceof GuardedCallback)||((GuardedCallback)handler).failureCallback)return false;
            callbackGuard=(GuardedCallback)handler;
        }catch(RuntimeException unavailable){return false;}
        final String url;final int attempt;
        synchronized(LOCK){State state=states.get(provider);
            Ticket ticket=callbackGuard.ticket;
            if(state==null||ticket.provider.get()!=provider||state.source!=ticket.source||state.request!=ticket.request||!state.active)return true;
            if(state.qualityRevision!=qualityRevision){state.active=false;return true;}
            if(expiredModel(state.model.get())){state.nextAlternate=state.alternates.size();return false;}
            while(state.nextAlternate<state.alternates.size()&&state.failedUrls.contains(state.alternates.get(state.nextAlternate)))state.nextAlternate++;
            if(state.nextAlternate>=state.alternates.size())return false;
            if(restrictedCurrent()){state.active=false;return true;}
            url=state.alternates.get(state.nextAlternate++);attempt=state.nextAlternate;
        }
        try{
            // No URI normalization, added profile parameters, invented address or second player.
            Class<?> callback=Class.forName("xa.w.c.l",false,provider.getClass().getClassLoader());
            Method invoke=callback.getMethod("invoke",Object.class);
            boolean posted=new Handler(Looper.getMainLooper()).post(()->{
                try{invoke.invoke(success,url);}
                catch(InvocationTargetException error){Throwable cause=error.getCause();if(cause instanceof RuntimeException)throw (RuntimeException)cause;if(cause instanceof Error)throw (Error)cause;throw new IllegalStateException(cause);}
                catch(ReflectiveOperationException error){throw new IllegalStateException("Native media callback unavailable",error);}
            });
            if(posted){telemetry("nativeMediaRecovery=alternate attempt="+attempt);return true;}
            telemetry("nativeMediaRecovery=queue_unavailable");return false;
        }catch(ReflectiveOperationException|RuntimeException unavailable){telemetry("nativeMediaRecovery=unavailable");return false;}
    }
    private static boolean expiredModel(Object model){
        if(model==null)return false;
        try{long expires=model.getClass().getField("cdnUrlExpired").getLong(model);return expires>0&&expires<=System.currentTimeMillis()/1000L;}
        catch(ReflectiveOperationException|RuntimeException unknown){return false;}
    }
    /** Call before an async start gate: UI may already show B while native manager still holds A. */
    public static void onPlayRequested(Object aweme){onPlayRequested(aweme,"");}
    public static void onPlayRequested(Object aweme,String attach){
        if(aweme==null)return;
        String owner=attach==null?"":attach;
        synchronized(LOCK){if(intendedKnown&&intendedAweme.get()==aweme&&intendedAttach.equals(owner))return;
            intendedAweme=new WeakReference<>(aweme);intendedAid=aid(aweme);intendedAttach=owner;intendedKnown=true;invalidate(nativeProvider());}
    }
    /** Only a matched explicit native stop/leave may cancel; pause/resume must not call this. */
    public static void cancelCurrent(){synchronized(LOCK){intendedAweme.clear();intendedAid="";intendedAttach="";intendedKnown=false;invalidate(nativeProvider());}}
    /** Old holder A stopping cannot cancel a newly requested B, even before B passes its start gate. */
    public static boolean cancelCurrent(String attach,String id){
        synchronized(LOCK){
            if(!intendedKnown||attach!=null&&!attach.isEmpty()&&!attach.equals(intendedAttach)||id!=null&&!id.isEmpty()&&!id.equals(intendedAid))return false;
            cancelCurrent();return true;
        }
    }

    /** Native Function1 success and Function0 failure, unchanged arguments/results on current calls. */
    public static Object[] callbacks(Object provider,Object success,Object failure){
        Object[] original={success,failure};
        if(provider==null||success==null||failure==null)return original;
        try{
            ClassLoader loader=provider.getClass().getClassLoader();
            Class<?> successType=Class.forName("xa.w.c.l",false,loader),failureType=Class.forName("xa.w.c.a",false,loader);
            if(!successType.isInstance(success)||!failureType.isInstance(failure))return original;
            final Ticket ticket;
            synchronized(LOCK){State state=state(provider);
                // A second native error during metadata refresh must not replace its owner ticket.
                if(!state.refreshPending){state.request=++serial;state.active=true;if(state.lastUrl!=null)state.failedUrls.add(state.lastUrl);}
                ticket=new Ticket(provider,state,success);
            }
            Object onSuccess=wrap(successType,success,ticket,false),onFailure=wrap(failureType,failure,ticket,true);
            return new Object[]{onSuccess,onFailure};
        }catch(ReflectiveOperationException|RuntimeException unavailable){
            // An unsupported runtime retains native semantics, never fabricates success or swallows failure.
            telemetry("nativeRedirectGuard=unavailable");return original;
        }
    }
    private static Object wrap(Class<?> type,Object delegate,Ticket ticket,boolean failureCallback){
        return Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},new GuardedCallback(type,delegate,ticket,failureCallback));
    }
    private static final class GuardedCallback implements InvocationHandler {
        final Class<?> type;final Object delegate;final Ticket ticket;final boolean failureCallback;
        GuardedCallback(Class<?> type,Object delegate,Ticket ticket,boolean failureCallback){this.type=type;this.delegate=delegate;this.ticket=ticket;this.failureCallback=failureCallback;}
        @Override public Object invoke(Object proxy,Method method,Object[] args)throws Throwable{
            if(method.getDeclaringClass()==Object.class){
                if(method.getName().equals("hashCode"))return System.identityHashCode(proxy);
                if(method.getName().equals("equals"))return args!=null&&args.length==1&&proxy==args[0];
                if(method.getName().equals("toString"))return "NativeRedirectCallback";
            }
            // This check is inside invoke, after the original network worker has posted to UI.
            // A source change, another redirect request, or explicit cancellation invalidates both callbacks.
            if(method.getName().equals("invoke")){
                if(!claim(ticket)){
                    telemetry("nativeRedirectGuard=stale_callback request="+ticket.request);return unit(type.getClassLoader());
                }
                if(failureCallback&&tryRefresh(ticket,delegate))return unit(type.getClassLoader());
                if(!failureCallback&&args!=null&&args.length==1&&args[0] instanceof String){
                    synchronized(LOCK){State state=states.get(ticket.provider.get());if(state!=null&&state.source==ticket.source&&state.request==ticket.request)state.lastUrl=(String)args[0];}
                }
                // Internal serial only: no content/account IDs, URLs, callback arguments or throwable text.
                telemetry("nativeRedirectGuard="+(failureCallback?"current_error":"current_success")+" request="+ticket.request);
            }
            try{return method.invoke(delegate,args);}catch(InvocationTargetException failure){throw failure.getCause();}
        }
    }
    /** One bounded same-video metadata refresh is supplied by the resolver; callbacks stay on main. */
    private static boolean tryRefresh(Ticket ticket,Object failure){
        final Object provider=ticket.provider.get(),aweme,model;final Set<String> failed;
        synchronized(LOCK){State state=provider==null?null:states.get(provider);
            if(state==null||state.source!=ticket.source||state.request!=ticket.request||ticket.qualityRevision!=qualityRevision||!ticket.supplement||state.refreshAttempted||restrictedCurrent())return false;
            aweme=intendedAweme.get();model=state.model.get();if(aweme==null||model==null)return false;
            state.refreshAttempted=true;state.refreshPending=true;failed=new LinkedHashSet<>(state.failedUrls);
        }
        try{
            Object video=call(aweme,"getVideo");Class<?> quality=Class.forName("org.tv.douyin.patch.QualityPolicy");
            Method qualityGetter=null;for(Method method:quality.getMethods())if(method.getName().equals("getQuality")&&method.getParameterTypes().length==1){qualityGetter=method;break;}
            if(qualityGetter==null)throw new NoSuchMethodException("getQuality");
            int target=((Number)qualityGetter.invoke(null,new Object[]{null})).intValue();
            long session=((Number)quality.getMethod("currentPlaybackSession").invoke(null)).longValue();
            Class<?> resolver=Class.forName("org.tv.douyin.patch.MediaSourceResolver"),callback=Class.forName("org.tv.douyin.patch.MediaSourceResolver$SourceRefreshCallback");
            Object receiver=Proxy.newProxyInstance(callback.getClassLoader(),new Class<?>[]{callback},(proxy,method,args)->{
                if(method.getName().equals("onComplete")){completeRefresh(ticket,aweme,model,failed,failure,args==null?null:args[0]);return null;}
                if(method.getName().equals("hashCode"))return System.identityHashCode(proxy);
                if(method.getName().equals("equals"))return args!=null&&args.length==1&&proxy==args[0];
                return "NativeMediaRefreshCallback";
            });
            boolean accepted=Boolean.TRUE.equals(resolver.getMethod("refreshCurrentSources",Object.class,Object.class,int.class,long.class,Object.class,Set.class,callback).invoke(null,aweme,video,target,session,model,failed,receiver));
            if(accepted){telemetry("nativeMediaRecovery=refresh_requested request="+ticket.request);return true;}
        }catch(ReflectiveOperationException|RuntimeException unavailable){telemetry("nativeMediaRecovery=refresh_unavailable");}
        synchronized(LOCK){State state=states.get(provider);if(state!=null&&state.source==ticket.source&&state.request==ticket.request)state.refreshPending=false;}
        return false;
    }
    private static void completeRefresh(Ticket ticket,Object aweme,Object oldModel,Set<String> failed,Object failure,Object fresh){
        Object provider=ticket.provider.get();
        synchronized(LOCK){State state=provider==null?null:states.get(provider);
            if(state==null||state.source!=ticket.source||state.request!=ticket.request||ticket.qualityRevision!=qualityRevision||!state.refreshPending||intendedAweme.get()!=aweme||restrictedCurrent())return;
            state.refreshPending=false;
        }
        String readyUrl=null;
        try{
            String url=null;
            if(fresh!=null&&sameRepresentation(oldModel,fresh)){
                Object raw=call(fresh,"getUrlList");if(raw instanceof List&&!((List<?>)raw).isEmpty()&&((List<?>)raw).get(0) instanceof String)url=(String)((List<?>)raw).get(0);
            }
            if(url!=null&&isHttpUrl(url)&&!failed.contains(url)){
                Method install=null;for(Method method:provider.getClass().getMethods())if(method.getName().equals("d")&&method.getParameterTypes().length==1&&method.getParameterTypes()[0].isInstance(fresh)){install=method;break;}
                if(install==null)throw new NoSuchMethodException("provider.d");
                install.invoke(provider,fresh);
                // provider.d resets source/request identity before the fresh representation is used.
                synchronized(LOCK){State state=states.get(provider);if(state==null||state.model.get()!=fresh||intendedAweme.get()!=aweme||ticket.qualityRevision!=qualityRevision||restrictedCurrent())return;state.lastUrl=url;state.refreshAttempted=true;state.failedUrls.addAll(failed);}
                readyUrl=url;
            }
        }catch(ReflectiveOperationException|RuntimeException unavailable){telemetry("nativeMediaRecovery=refresh_apply_failed");}
        // Delegate exceptions are native behavior; do not catch and misclassify them as network failure.
        if(readyUrl!=null){invokeCallback(ticket.success,true,readyUrl);telemetry("nativeMediaRecovery=refreshed_same_representation");return;}
        invokeCallback(failure,false,null);
    }
    private static boolean sameRepresentation(Object before,Object after){
        try{
            for(String name:new String[]{"getWidth","getHeight"}){Object size=call(before,name);if(!(size instanceof Number)||((Number)size).intValue()<=0||!java.util.Objects.equals(size,call(after,name)))return false;}
            if(!java.util.Objects.equals(call(before,"isH265"),call(after,"isH265")))return false;
            Object hash=call(before,"getFileHash");
            if(hash instanceof String&&!((String)hash).isEmpty())return hash.equals(call(after,"getFileHash"));
            Object gear=call(before,"getGearName");return gear instanceof String&&!((String)gear).isEmpty()&&gear.equals(call(after,"getGearName"));
        }catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }
    private static Object call(Object value,String name)throws ReflectiveOperationException{return value==null?null:value.getClass().getMethod(name).invoke(value);}
    private static void invokeCallback(Object callback,boolean success,String url){
        try{Class<?> type=Class.forName(success?"xa.w.c.l":"xa.w.c.a",false,callback.getClass().getClassLoader());if(success)type.getMethod("invoke",Object.class).invoke(callback,url);else type.getMethod("invoke").invoke(callback);}
        catch(InvocationTargetException error){Throwable cause=error.getCause();if(cause instanceof RuntimeException)throw (RuntimeException)cause;if(cause instanceof Error)throw (Error)cause;throw new IllegalStateException(cause);}
        catch(ReflectiveOperationException error){throw new IllegalStateException("Native media callback unavailable",error);}
    }
    private static boolean claim(Ticket ticket){
        synchronized(LOCK){Object provider=ticket.provider.get();State state=provider==null?null:states.get(provider);
            if(state==null||!state.active||state.source!=ticket.source||state.request!=ticket.request||ticket.qualityRevision!=qualityRevision||restrictedCurrent())return false;
            state.active=false;return true;
        }
    }
    private static boolean restrictedCurrent(){
        Object aweme=intendedAweme.get();if(!intendedKnown||aweme==null)return false;
        try{Object type=aweme.getClass().getMethod("getAwemeType").invoke(aweme);if(type instanceof Number&&((Number)type).intValue()<0)return true;}catch(ReflectiveOperationException|RuntimeException ignored){}
        try{Object status=aweme.getClass().getMethod("getStatus").invoke(aweme);if(status==null)return false;
            if(Boolean.TRUE.equals(status.getClass().getMethod("isDelete").invoke(status))||Boolean.TRUE.equals(status.getClass().getMethod("isPrivate").invoke(status)))return true;
            Object value=status.getClass().getMethod("getPrivateStatus").invoke(status);return value instanceof Number&&((Number)value).intValue()!=0;
        }catch(ReflectiveOperationException|RuntimeException ignored){return false;}
    }
    private static State state(Object provider){State state=states.get(provider);if(state==null){state=new State();state.source=++serial;state.qualityRevision=qualityRevision;states.put(provider,state);}return state;}
    private static Object unit(ClassLoader loader){try{return Class.forName("xa.p",false,loader).getField("a").get(null);}catch(ReflectiveOperationException|RuntimeException unavailable){return null;}}
    private static Object nativeProvider(){try{return Class.forName("f.b.a.a.a.q0.e.o").getField("m").get(null);}catch(ReflectiveOperationException|RuntimeException unavailable){return null;}}
    private static String aid(Object aweme){try{Object id=aweme.getClass().getMethod("getAid").invoke(aweme);return id instanceof String?(String)id:"";}catch(ReflectiveOperationException|RuntimeException unavailable){return "";}}
    private static void telemetry(String value){try{Class.forName("android.util.Log").getMethod("i",String.class,String.class).invoke(null,"CarplayTV",value);}catch(ReflectiveOperationException|RuntimeException ignored){}}
}
