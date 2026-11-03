package org.tv.douyin.patch;

import java.net.URI;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Bounded readiness of issued URLs from ONE selected representation; never selects a quality.
 * The resolver owns the two-item future window, transport, cancellation and scope generation.
 * Call only on its worker, outside its locks. No network, Android API or media player is owned here. */
public final class CandidateReadiness {
    private static final int MAX_CANDIDATES=2,MAX_CACHE=64,MAX_SCAN=16;
    private static final long READY_MS=30000,FAILED_MS=5000;
    private static final Object LOCK=new Object();
    private static final LinkedHashMap<Key,Entry> cache=new LinkedHashMap<>(16,.75f,true);
    private CandidateReadiness(){}

    public interface Probe {
        boolean isCurrent();
        /** Bounded Range read of this exact URL. True only for a validated media response. */
        boolean probe(String originalUrl)throws Exception;
    }
    public static final class Result {
        public final String usableUrl;
        /** Actual transport attempts, excluding cache hits and malformed entries. */
        public final int attempted;
        public final boolean stale,expired;
        /** Original monotonic deadline, including on a cache hit; applying a preference cannot renew it. */
        public final long validUntilElapsedMillis;
        private Result(String url,int attempted,boolean stale,boolean expired,long until){this.usableUrl=url;this.attempted=attempted;this.stale=stale;this.expired=expired;validUntilElapsedMillis=url==null?0:until;}
    }
    interface Clock {long wallMillis();long monotonicMillis();}
    private static final Clock CLOCK=new Clock(){
        public long wallMillis(){return System.currentTimeMillis();}
        public long monotonicMillis(){return System.nanoTime()/1000000L;}
    };
    private static final class Key {
        final long scope;final String url;
        Key(long scope,String url){this.scope=scope;this.url=url;}
        @Override public int hashCode(){return 31*Long.valueOf(scope).hashCode()+url.hashCode();}
        @Override public boolean equals(Object value){if(!(value instanceof Key))return false;Key other=(Key)value;return scope==other.scope&&url.equals(other.url);}
    }
    private static final class Entry {
        final boolean ready;final long untilElapsed,sourceExpiry;
        Entry(boolean ready,long untilElapsed,long sourceExpiry){this.ready=ready;this.untilElapsed=untilElapsed;this.sourceExpiry=sourceExpiry;}
    }

    public static Result check(List<String> urls,long expiresEpochSeconds,long scopeEpoch,Probe probe){
        return check(urls,expiresEpochSeconds,scopeEpoch,probe,CLOCK);
    }
    static Result check(List<String> urls,long expiresEpochSeconds,long scopeEpoch,Probe probe,Clock clock){
        int attempted=0;
        if(!current(probe))return result(null,0,true,false);
        if(expired(expiresEpochSeconds,clock.wallMillis()))return result(null,0,false,true);
        if(urls==null)return result(null,0,false,false);
        LinkedHashSet<String> candidates=new LinkedHashSet<>();int scanned=0;
        // Bound even a malformed oversized response. Do not rewrite, canonicalize or invent URLs.
        for(Object value:urls){
            if(scanned++>=MAX_SCAN||candidates.size()>=MAX_CANDIDATES)break;
            if(value instanceof String&&directMediaUrl((String)value))candidates.add((String)value);
        }
        for(String url:candidates){
            if(!current(probe))return result(null,attempted,true,false);
            long wall=clock.wallMillis(),elapsed=clock.monotonicMillis();
            if(expired(expiresEpochSeconds,wall))return result(null,attempted,false,true);
            Key key=new Key(scopeEpoch,url);Entry found;
            synchronized(LOCK){
                found=cache.get(key);
                if(found!=null&&(found.untilElapsed<=elapsed||expired(found.sourceExpiry,wall))){cache.remove(key);found=null;}
            }
            if(found!=null){
                if(found.ready)return current(probe)?new Result(url,attempted,false,false,found.untilElapsed):result(null,attempted,true,false);
                continue;
            }
            boolean ready=false;attempted++;
            try{ready=probe.probe(url);}
            catch(InterruptedException interrupted){Thread.currentThread().interrupt();return result(null,attempted,true,false);}
            catch(Exception failure){/* A transport failure is a short URL-local miss, never a host ban. */}
            if(!current(probe))return result(null,attempted,true,false);
            wall=clock.wallMillis();elapsed=clock.monotonicMillis();
            if(expired(expiresEpochSeconds,wall))return result(null,attempted,false,true);
            // No external callback occurs under LOCK. A stale completion can at most occupy its
            // old scope's bounded cache entry; callers must never reuse scope epochs.
            long until=deadline(elapsed,wall,expiresEpochSeconds,ready?READY_MS:FAILED_MS);
            synchronized(LOCK){
                cache.put(key,new Entry(ready,until,expiresEpochSeconds));
                while(cache.size()>MAX_CACHE){Iterator<Map.Entry<Key,Entry>> it=cache.entrySet().iterator();it.next();it.remove();}
            }
            if(ready)return current(probe)?new Result(url,attempted,false,false,until):result(null,attempted,true,false);
        }
        return current(probe)?result(null,attempted,false,false):result(null,attempted,true,false);
    }
    private static Result result(String url,int attempted,boolean stale,boolean expired){return new Result(url,attempted,stale,expired,0);}
    private static long deadline(long elapsed,long wall,long expiry,long ttl){
        // Clamp the exported monotonic deadline too: later metadata for the same URL must not
        // accidentally extend an earlier positive observation's server-issued lifetime.
        long seconds=wall/1000L;
        if(expiry>0&&expiry<=seconds+ttl/1000L+1){long remaining=(expiry-seconds)*1000L-wall%1000L;ttl=Math.min(ttl,Math.max(0,remaining));}
        return elapsed+ttl;
    }
    private static boolean current(Probe probe){try{return probe!=null&&!Thread.currentThread().isInterrupted()&&probe.isCurrent();}catch(RuntimeException unavailable){return false;}}
    private static boolean expired(long seconds,long wallMillis){return seconds>0&&seconds<=wallMillis/1000L;}
    private static boolean directMediaUrl(String value){
        try{
            URI uri=new URI(value);String scheme=uri.getScheme(),path=uri.getPath();
            return ("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))&&uri.getHost()!=null&&uri.getUserInfo()==null
                    &&path!=null&&!path.contains("/aweme/v1/play/")&&!path.contains("/aweme/v2/play/");
        }catch(Exception invalid){return false;}
    }
    /** Optional eager eviction on an account/window reset; epoch checking is still required. */
    public static void clear(){synchronized(LOCK){cache.clear();}}
}
