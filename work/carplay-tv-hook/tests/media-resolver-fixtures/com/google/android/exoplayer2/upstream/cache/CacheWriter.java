package com.google.android.exoplayer2.upstream.cache;
import com.google.android.exoplayer2.upstream.DataSpec;import java.util.*;import java.util.concurrent.*;
public class CacheWriter {
 public interface ProgressListener {} public static final List<CacheWriter> tasks=Collections.synchronizedList(new ArrayList<>());
 public static volatile CountDownLatch entered,release;public final CacheDataSource source;public final DataSpec spec;public final byte[] buffer;public boolean cancelled,completed;
 public CacheWriter(CacheDataSource s,DataSpec d,byte[] b,ProgressListener p){source=s;spec=d;buffer=b;tasks.add(this);}
 public void cache()throws Exception{if(entered!=null)entered.countDown();if(release!=null)release.await(2,TimeUnit.SECONDS);if(cancelled)throw new java.io.InterruptedIOException();completed=true;}
 public void cancel(){cancelled=true;}
}

