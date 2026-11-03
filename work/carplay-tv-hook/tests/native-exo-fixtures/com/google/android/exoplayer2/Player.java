package com.google.android.exoplayer2;
public interface Player {
 interface Listener {void onPlaybackStateChanged(int state);void onRenderedFirstFrame();void onVideoSizeChanged(Size size);void onPlayerError(Object error);}
 final class Size {public int width=720,height=1080,unappliedRotationDegrees;public float pixelWidthHeightRatio=2;}
 void addListener(Listener listener);void setVolume(float v);void setPlayWhenReady(boolean value);boolean getPlayWhenReady();
 void prepare();void release();void seekTo(long position);long getCurrentPosition();long getDuration();int getPlaybackState();
}
