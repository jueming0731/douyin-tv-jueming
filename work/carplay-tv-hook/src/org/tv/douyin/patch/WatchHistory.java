package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Local metadata for actually decoded videos. Playback always re-enters the original detail request. */
public final class WatchHistory {
    public static final int LIMIT=120;
    private static final String PREFS="tv_local_watch_history",KEY="entries_v1";
    private static final ArrayList<Entry> records=new ArrayList<>();
    private static SharedPreferences preferences;
    private static String lastRecordedAid="";
    private static long lastRecordedUptime;
    private static long version;
    private WatchHistory(){}

    public static final class Entry {
        public final String aid,title,author,cover;
        public final long watchedAt;
        private Entry(String aid,String title,String author,String cover,long watchedAt){this.aid=aid;this.title=title;this.author=author;this.cover=cover;this.watchedAt=watchedAt;}
    }
    public static synchronized void init(Context context){
        if(context==null)return;
        SharedPreferences next=context.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        if(preferences==next)return;
        if(preferences!=null)flush();
        synchronized(WRITE_LOCK){writtenVersion=-1;}dirty=false;scheduled=false;MAIN.removeCallbacks(WRITE);
        preferences=next;records.clear();lastRecordedAid="";lastRecordedUptime=0;version++;
        try{
            String encoded=preferences.getString(KEY,"[]");if(encoded==null||encoded.length()>512000)return;
            JSONArray data=new JSONArray(encoded);HashSet<String> seen=new HashSet<>();
            // The persisted schema is bounded; reject an unexpectedly huge payload rather than parse blobs.
            if(data.length()>LIMIT*2)return;
            for(int i=0;i<data.length();i++){
                JSONObject item=data.optJSONObject(i);if(item==null)continue;
                String aid=item.optString("aid","");long time=item.optLong("watched_at",0);
                if(!validId(aid)||time<=0||!seen.add(aid))continue;
                records.add(new Entry(aid,text(item.optString("title",""),600),text(item.optString("author",""),120),cover(item.optString("cover","")),time));
            }
            // Persisted most-recent-first; never re-sort by wall clock (a TV clock correction would
            // otherwise push the newest entries to the bottom and evict them first).
            while(records.size()>LIMIT)records.remove(records.size()-1);
        }catch(Exception invalid){records.clear();}
    }
    /** Call only after the host confirms the current native Aweme decoded a frame, never for preloads. */
    public static synchronized void record(Object aweme){
        if(preferences==null||aweme==null)return;
        try{
            Object raw=call(aweme,"getAid"),video=call(aweme,"getVideo");
            if(!(raw instanceof String)||!validId((String)raw)||video==null)return;
            String aid=(String)raw;long uptime=SystemClock.uptimeMillis();
            // A decoder/source change may report the same first frame more than once.
            if(aid.equals(lastRecordedAid)&&uptime-lastRecordedUptime<5000)return;
            String title=text(optional(aweme,"getDesc"),600),author="",image="";
            Object owner=optionalCall(aweme,"getAuthor");if(owner!=null)author=text(optional(owner,"getNickname"),120);
            Object model=optionalCall(video,"getCover"),urls=optionalCall(model,"getUrlList");
            if(urls instanceof List)for(Object value:(List<?>)urls){if(value instanceof String){image=cover((String)value);if(!image.isEmpty())break;}}
            for(int i=records.size()-1;i>=0;i--)if(aid.equals(records.get(i).aid))records.remove(i);
            records.add(0,new Entry(aid,title,author,image,System.currentTimeMillis()));
            while(records.size()>LIMIT)records.remove(records.size()-1);
            lastRecordedAid=aid;lastRecordedUptime=uptime;version++;persist();
        }catch(ReflectiveOperationException|RuntimeException invalid){}
    }
    public static synchronized List<Entry> entries(){return Collections.unmodifiableList(new ArrayList<>(records));}
    /** A cheap change token for visible history lists; ignored/duplicate frames never advance it. */
    public static synchronized long version(){return version;}
    /**
     * RouterInitializer binds this route to the internal DetailActivity. An unknown video_from follows
     * DetailFragment's new DetailPresenter/DetailModel branch, whose native client fetches aweme_id.
     * No cached Aweme, playback URL, account token or old profile list is passed into that fresh request.
     */
    public static boolean replay(Activity activity,Entry entry){
        if(activity==null||activity.isFinishing()||entry==null||!validId(entry.aid)||Looper.myLooper()!=Looper.getMainLooper())return false;
        try{
            Class<?> type=Class.forName("f.b.a.a.a.v0.e");Object router=type.getMethod("b").invoke(null);
            String route="aweme://aweme/detail/"+entry.aid+"?video_from=from_tv_local_history&refer=tv_local_history";
            return Boolean.TRUE.equals(type.getMethod("c",Activity.class,String.class).invoke(router,activity,route));
        }catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }
    // Writes are coalesced and off the main thread: record() runs at every first frame, and
    // serialising up to 120 entries (long signed cover URLs) on the UI thread each time made every
    // switch heavier the more had been watched.
    private static final long WRITE_DELAY_MS=2000;
    private static final android.os.Handler MAIN=new android.os.Handler(Looper.getMainLooper());
    private static final java.util.concurrent.Executor WRITER=java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"tv-watch-history");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;});
    private static final Object WRITE_LOCK=new Object();
    private static long writtenVersion=-1;
    private static boolean dirty,scheduled;
    private static final Runnable WRITE=WatchHistory::writeLater;
    private static void persist(){dirty=true;if(scheduled)return;scheduled=true;MAIN.postDelayed(WRITE,WRITE_DELAY_MS);}
    private static void writeLater(){
        final SharedPreferences target;final List<Entry> snapshot;final long at;
        synchronized(WatchHistory.class){scheduled=false;if(!dirty||preferences==null)return;dirty=false;target=preferences;snapshot=new ArrayList<>(records);at=version;}
        WRITER.execute(()->write(target,snapshot,at,false));
    }
    /** Writes pending history now and synchronously (before the process ends; tests). */
    public static synchronized void flush(){
        MAIN.removeCallbacks(WRITE);scheduled=false;
        if(!dirty||preferences==null)return;
        dirty=false;write(preferences,new ArrayList<>(records),version,true);
    }
    private static void write(SharedPreferences target,List<Entry> snapshot,long at,boolean now){
        try{
            JSONArray data=new JSONArray();
            for(Entry entry:snapshot){JSONObject item=new JSONObject();item.put("aid",entry.aid);item.put("title",entry.title);item.put("author",entry.author);item.put("cover",entry.cover);item.put("watched_at",entry.watchedAt);data.put(item);}
            synchronized(WRITE_LOCK){
                if(at<=writtenVersion)return; // an older snapshot never overwrites a newer write
                writtenVersion=at;
                SharedPreferences.Editor editor=target.edit().putString(KEY,data.toString());
                if(now)editor.commit();else editor.apply();
            }
        }catch(Exception unavailable){}
    }
    private static boolean validId(String id){return id!=null&&id.matches("[0-9]{1,32}");}
    private static String text(String value,int maximum){String result=value==null?"":value.replaceAll("[\\p{Cntrl}\\s]+"," ").trim();return result.length()>maximum?result.substring(0,maximum):result;}
    /** Private image metadata: retain CDN signatures, remove userinfo/account credentials and fragments. */
    private static String cover(String value){
        if(value==null||value.length()>4096)return "";
        try{Uri uri=Uri.parse(value);String scheme=uri.getScheme(),host=uri.getHost();if(!("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))||host==null||host.isEmpty())return "";
            String path=uri.getEncodedPath(),query=uri.getEncodedQuery();ArrayList<String> safe=new ArrayList<>();
            if(query!=null)for(String pair:query.split("&")){String key=Uri.decode(pair.split("=",2)[0]).toLowerCase(java.util.Locale.ROOT);if(key.matches(".*(token|cookie|authorization|password|device_id|user_id|uid|sessionid).*"))continue;safe.add(pair);}
            Uri.Builder builder=new Uri.Builder().scheme(scheme.toLowerCase(java.util.Locale.ROOT)).encodedAuthority(host+(uri.getPort()>0?":"+uri.getPort():"")).encodedPath(path);
            if(!safe.isEmpty())builder.encodedQuery(android.text.TextUtils.join("&",safe));String result=builder.build().toString();return result.length()<=2048?result:"";
        }catch(RuntimeException invalid){return "";}
    }
    private static String optional(Object target,String method){Object value=optionalCall(target,method);return value instanceof CharSequence?value.toString():"";}
    private static Object optionalCall(Object target,String method){try{return call(target,method);}catch(ReflectiveOperationException|RuntimeException ignored){return null;}}
    private static Object call(Object target,String method)throws ReflectiveOperationException{return target==null?null:target.getClass().getMethod(method).invoke(target);}
}
