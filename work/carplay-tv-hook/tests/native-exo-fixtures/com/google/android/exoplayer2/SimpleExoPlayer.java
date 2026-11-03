package com.google.android.exoplayer2;
import android.content.Context;
/** Mirrors the shipped 2.13-era builder: no ExoPlayer.Builder(Context), renderers in the constructor. */
public final class SimpleExoPlayer {
 private SimpleExoPlayer(){}
 public static final class Builder {
  public static int builds;public static ExoPlayer.Fake last;public static LoadControl load;public static RenderersFactory renderers;
  public Builder(Context context,RenderersFactory value){renderers=value;}
  public Builder setLoadControl(LoadControl value){load=value;return this;}
  public ExoPlayer build(){builds++;return last=new ExoPlayer.Fake();}
 }
}
