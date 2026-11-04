package org.tv.douyin.qa;
import java.nio.charset.StandardCharsets;import java.nio.file.*;import org.junit.Test;import static org.junit.Assert.*;
/**
 * "卡一下才出第一帧": landing on a row whose prewarm has no frame yet must neither keep the old video
 * running nor stop everything and boot again after a timeout. Source contract only (no decoder).
 */
public class DualPlayerHandoverSourceContractTest {
 private static String read(String f)throws Exception{return new String(Files.readAllBytes(Paths.get("../carplay-tv-hook/src/org/tv/douyin/patch").resolve(f)),StandardCharsets.UTF_8);}
 @Test public void landingUsesTheHeldFrameOrContinuesTheInFlightPrewarm()throws Exception{
  String p=read("InlineDualPlayer.java");
  int at=p.indexOf("private void handOver(NativePlaybackSource target, boolean play)");assertTrue(at>0);
  String body=p.substring(at,p.indexOf("\n    }\n",at));
  int held=body.indexOf("slot.holdingFrame()"),request=body.indexOf("coordinator.request("),take=body.indexOf("coordinator.takeWarm("),boot=body.indexOf("bootAfterNative(");
  assertTrue("only a held first frame goes through the waiting handoff",held>0&&request>held&&take>request);
  assertTrue("otherwise the in-flight prewarm continues as boot, else boot at once",body.contains("adoptAsBoot(")&&boot>take);
  int play=p.indexOf("private void play(View host");String route=p.substring(play,p.indexOf("\n    }\n",play));
  assertFalse("play() never requests the coordinator directly any more",route.contains("coordinator.request("));
  assertTrue("both the settled and the late-landing paths share handOver",route.contains("handOver(source, play)")&&p.contains("ui.post(() -> handOver(target, play))"));
  assertTrue("the next neighbour is prepared as soon as the old decoder is gone",p.contains("@Override public void released(NativeExoSlot slot)")&&p.substring(p.indexOf("@Override public void released(NativeExoSlot slot)")).contains("prewarmNext()"));
  String slot=read("NativeExoSlot.java");
  assertTrue("a handed-over prewarm starts without pausing at its first frame",slot.contains("if(ticket==null||bootMode)player.start();")&&slot.contains("if(ticket==null||bootMode) {"));
  assertTrue("final release reports to the host",slot.contains("listener.released(this);"));
 }
}
