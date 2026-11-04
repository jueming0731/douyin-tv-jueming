package org.tv.douyin.qa;
import java.nio.charset.StandardCharsets;import java.nio.file.*;import org.junit.Test;import static org.junit.Assert.*;
/**
 * The dual player draws BEHIND the native pager, so every opaque native view of a presented page
 * must be veiled. Regression: the ambient blur cover "m0" (FeedGroundBlurCoverPresenter, videos
 * narrower than the page) stayed visible and covered the whole frame — audio only, stale blurred
 * cover across auto-advance. Source contract only; not observed on a TV.
 */
public class DualPlayerOcclusionSourceContractTest {
 private static String read(String path)throws Exception{return new String(Files.readAllBytes(Paths.get(path)),StandardCharsets.UTF_8);}
 @Test public void nativeAmbientBlurCoverSitsAboveOurContainerAndIsVeiled()throws Exception{
  String ids=read("../carplay-tv-patch/res/values/public.xml");
  assertTrue("m0 is 0x7f0a0217",ids.contains("<public type=\"id\" name=\"m0\" id=\"0x7f0a0217\" />"));
  for(String layout:new String[]{"res/layout/APKTOOL_RENAMED_0x7f0d0062.xml","res/layout-v23/APKTOOL_RENAMED_0x7f0d0062.xml"}){
   String item=read("../carplay-tv-patch/"+layout);int blur=item.indexOf("n0:id=\"@id/m0\""),texture=item.indexOf("n0:id=\"@id/dh4\"");
   assertTrue(layout+": blur cover and texture exist",blur>0&&texture>0);
   assertTrue(layout+": blur cover is drawn below the native texture, i.e. above anything behind the page",blur<texture);
  }
  String presenter=read("../carplay-tv-patch/smali_classes4/f/b/a/a/a/d/a/a/k.smali");
  assertTrue(presenter.contains("FeedGroundBlurCoverPresenter")&&presenter.contains("const v0, 0x7f0a0217"));
  String player=read("../carplay-tv-hook/src/org/tv/douyin/patch/InlineDualPlayer.java");
  assertTrue(player.contains("NATIVE_BLUR_COVER = 0x7f0a0217"));
  int frame=player.indexOf("private void layoutFrame()"),end=player.indexOf("private void clearBackground",frame);
  String body=player.substring(frame,end);
  assertTrue("presented pages veil texture, cover and the ambient blur cover",body.contains("field(holder, \"t\")")&&body.contains("\"mCoverView\"")&&body.contains("blurCover(page)"));
  int decorate=body.indexOf("slot.decorate("),shows=body.indexOf("boolean shows");
  assertTrue("ambience/poster are prepared from the native cover before the page is veiled",decorate>0&&decorate<shows);
  assertTrue("a page sliding in shows our poster instead of the native cover",body.contains("(onScreen && poster)"));
  String slot=read("../carplay-tv-hook/src/org/tv/douyin/patch/NativeExoSlot.java");
  assertFalse("the side ambience is set at once, never faded in",slot.contains("ambient.animate()")||slot.contains("ambient.setAlpha(0"));
  assertTrue("an ambience already shown is never swapped",slot.contains("needAmbient=background==null"));
 }
}
