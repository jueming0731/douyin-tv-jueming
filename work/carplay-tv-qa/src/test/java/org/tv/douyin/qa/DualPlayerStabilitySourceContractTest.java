package org.tv.douyin.qa;
import java.nio.charset.StandardCharsets;import java.nio.file.*;import org.junit.Test;import static org.junit.Assert.*;
/**
 * "播放中一瞬间回到第一帧又续上": a playing stream must never be rebuilt because the readiness scope
 * moved (same-account profile refresh, preload window reset) or the original code re-issued play for
 * the row on screen. Rebuilds show the native cover (the first frame) through the video hole until
 * the new decoder renders. Source contract only.
 */
public class DualPlayerStabilitySourceContractTest {
 private static String read(String f)throws Exception{return new String(Files.readAllBytes(Paths.get("../carplay-tv-hook/src/org/tv/douyin/patch").resolve(f)),StandardCharsets.UTF_8);}
 @Test public void aPlayingStreamIsNotRebuiltByScopeOrRepeatedPlay()throws Exception{
  String resolver=read("MediaSourceResolver.java");
  assertTrue("account hook only reacts to a real identity change",resolver.contains("public static void onAccountChanged(){observeReadinessAccount();}"));
  assertTrue("an unknown identity keeps the last known account",resolver.contains("if(identity==null)return readinessAccount!=null;"));
  String source=read("NativePlaybackSource.java");
  int at=source.indexOf("\"resolveDataSpec\".equals(method.getName())");String data=source.substring(at,source.indexOf("Object spec=args[0]",at));
  assertTrue("data requests of a started stream check restriction only",data.contains("requireStreamable();")&&!data.contains("requireCurrent();"));
  String player=read("InlineDualPlayer.java");
  int tick=player.indexOf("private final Runnable tick");String tickBody=player.substring(tick,player.indexOf("}};",tick));
  assertFalse("the 4 Hz tick never rebuilds the playing stream for a stale scope",tickBody.contains("requireCurrent()"));
  int play=player.indexOf("private void play(View host");String route=player.substring(play,player.indexOf("\n    }\n",play));
  assertTrue("a repeated play of the same row only rebuilds for a changed quality setting",route.contains("owner.source.quality != source.quality"));
  assertTrue("automatic retries are rate-limited per row",player.contains("now - last < RETRY_WINDOW_MS")&&!player.contains("retries.remove(slot.source.id)"));
 }
}
