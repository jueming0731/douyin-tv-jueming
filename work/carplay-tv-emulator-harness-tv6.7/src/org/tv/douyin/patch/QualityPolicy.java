package org.tv.douyin.patch;
import org.tv.douyin.harness.HarnessActivity;
/** Harness-only playback clock, deliberately not the application's online quality policy. */
public final class QualityPolicy {
  public static final class PlaybackSnapshot {
    public final int positionMs,durationMs;public final boolean available;public final long session;
    public PlaybackSnapshot(int positionMs,int durationMs,boolean available,long session){this.positionMs=Math.max(0,positionMs);this.durationMs=Math.max(0,durationMs);this.available=available;this.session=session;}
  }
  /** Local MediaPlayer fixture only; this does not test the production AsyncPlayer sampler. */
  public static PlaybackSnapshot playbackSnapshot(){HarnessActivity active=HarnessActivity.active;if(active==null)return new PlaybackSnapshot(0,0,false,-1);int position=active.position(),duration=active.duration();return new PlaybackSnapshot(position,duration,duration>0,active.playbackSession());}
  public static int position() { return HarnessActivity.active == null ? 0 : HarnessActivity.active.position(); }
  public static int duration() { return HarnessActivity.active == null ? 0 : HarnessActivity.active.duration(); }
  public static boolean isPaused() { return HarnessActivity.active == null || HarnessActivity.active.paused; }
}
