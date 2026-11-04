package org.tv.douyin.qa;
import java.nio.charset.StandardCharsets;import java.nio.file.*;import org.junit.Test;import static org.junit.Assert.*;
/**
 * The dual player's scenes sit ABOVE the native pager and cover each page they play; the native
 * cover shows only through the video hole until our first frame. Regression: the ambient blur cover "m0" (FeedGroundBlurCoverPresenter, videos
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
  int attach=player.indexOf("private boolean attach(View feed)");String attachBody=player.substring(attach,player.indexOf("installGuard(feed);",attach));
  assertTrue("our layer sits ABOVE the pager and is itself transparent",attachBody.contains("parent.indexOfChild(feed) + 1")&&!attachBody.contains("setBackgroundColor"));
  int frame=player.indexOf("private void layoutFrame()"),end=player.indexOf("private static android.graphics.Rect rectIn",frame);
  String body=player.substring(frame,end);
  assertTrue("every video page: native texture and ambient blur cover are veiled",body.contains("childHolder(pages, page)")&&body.contains("field(holder, \"t\")")&&body.contains("blurCover(page)"));
  assertTrue("the hole follows the native cover until the real geometry is known",body.contains("slot.coverHole(")&&body.contains("rectIn((View) cover, page)"));
  assertTrue("a scene without a laid-out page is parked (the foreground only once another row is current)",body.contains("slot.park(!laidOut && (slot != foreground || !current(feed, slot.source.aweme)))"));
  assertFalse("no per-view veil of the cover any more: the scene covers the page",body.contains("wanted.add((View) cover)"));
  int decorate=body.indexOf("slot.decorate("),hole=body.indexOf("slot.coverHole(laidOut");
  assertTrue("side ambience is prepared from the native cover before the hole is shown",decorate>0&&decorate<hole);
  String slot=read("../carplay-tv-hook/src/org/tv/douyin/patch/NativeExoSlot.java");
  assertTrue("no frame is ever drawn before the real geometry: zero-size transform until fit()",slot.contains("none.setScale(0f,0f)")&&slot.contains("fitted=true"));
  assertTrue("ambience is an opaque layer with the video hole; nothing drawn before any geometry",slot.contains("class AmbientLayer")&&slot.contains("if(!hasVideo&&!hasCover)return;")&&slot.contains("clipOutRect(hole)"));
  assertFalse("the scene itself has no opaque background behind the hole",slot.contains("scene.setBackgroundColor"));
  assertFalse("the side ambience is set at once, never faded in",slot.contains("ambient.animate()")||slot.contains("ambient.setAlpha(0"));
  assertFalse("no separate poster that could disagree with the video geometry",slot.contains("poster"));
 }
}
