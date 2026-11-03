package com.google.android.exoplayer2;
public final class DefaultLoadControl implements LoadControl {
 public int min,max,start,resume,bytes;public boolean timeFirst;
 public static final class Builder {
  final DefaultLoadControl v=new DefaultLoadControl();
  public Builder setBufferDurationsMs(int min,int max,int start,int resume){v.min=min;v.max=max;v.start=start;v.resume=resume;return this;}
  public Builder setTargetBufferBytes(int bytes){v.bytes=bytes;return this;}public Builder setPrioritizeTimeOverSizeThresholds(boolean value){v.timeFirst=value;return this;}
  public DefaultLoadControl build(){return v;}
 }
}
