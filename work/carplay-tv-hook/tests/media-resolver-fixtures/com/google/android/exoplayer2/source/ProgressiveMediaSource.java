package com.google.android.exoplayer2.source;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.upstream.DataSource;
public final class ProgressiveMediaSource implements MediaSource {
 public Factory factory;public MediaItem item;
 public static final class Factory {
  public final DataSource.Factory dataSourceFactory;public String key;
  public Factory(DataSource.Factory source){dataSourceFactory=source;}
  public Factory setCustomCacheKey(String key){this.key=key;return this;}
  public ProgressiveMediaSource createMediaSource(MediaItem item){ProgressiveMediaSource source=new ProgressiveMediaSource();source.factory=this;source.item=item;return source;}
 }
}
