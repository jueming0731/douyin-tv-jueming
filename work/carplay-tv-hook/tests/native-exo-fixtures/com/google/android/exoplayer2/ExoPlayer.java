package com.google.android.exoplayer2;
import android.content.Context;import android.view.Surface;import com.google.android.exoplayer2.source.MediaSource;
public interface ExoPlayer extends Player {
 void setVideoSurface(Surface surface);void setMediaSource(MediaSource source);
 final class Builder {
  public static int builds;public static Fake last;public static LoadControl load;public static RenderersFactory renderers;
  public Builder(Context context){}public Builder setLoadControl(LoadControl value){load=value;return this;}
  public Builder setRenderersFactory(RenderersFactory value){renderers=value;return this;}
  public ExoPlayer build(){builds++;return last=new Fake();}
 }
 final class Fake implements ExoPlayer {
  public Listener listener;public boolean playing,released;public float volume;public long position;public MediaSource source;
  public void addListener(Listener v){listener=v;}public void setVolume(float v){volume=v;}public void setPlayWhenReady(boolean v){playing=v;}
  public boolean getPlayWhenReady(){return playing;}public void prepare(){listener.onPlaybackStateChanged(3);}
  public void release(){released=true;}public void seekTo(long p){position=p;}public long getCurrentPosition(){return position;}
  public long getDuration(){return 10000;}public int getPlaybackState(){return 1;}
  public void setVideoSurface(Surface surface){}public void setMediaSource(MediaSource source){this.source=source;}
 }
}
