package org.tv.douyin.qa;
import java.nio.charset.StandardCharsets;import java.nio.file.*;import org.junit.Test;import static org.junit.Assert.*;
/** Verify the shipped preloader rather than infer native behaviour from our supplemental helper. */
public class NativePreloadSourceContractTest {
 private String source(String path)throws Exception{return new String(Files.readAllBytes(Paths.get("../carplay-tv-patch/smali_classes4").resolve(path)),StandardCharsets.UTF_8);}
 private String method(String text,String signature){int at=text.indexOf(signature);assertTrue(signature,at>=0);return text.substring(at,text.indexOf(".end method",at));}
 @Test public void nativeDefaultsAndStrategiesAreBoundedAndConfigDriven()throws Exception{
  String defaults=source("f/b/a/a/a/q0/l/f/c.smali");assertTrue(defaults.contains("const-string/jumbo v1, \"new\""));assertTrue(defaults.contains("const/4 v2, 0x3"));assertTrue(defaults.contains("const-wide/32 v3, 0x80000"));assertTrue(defaults.contains("const-wide/16 v5, 0x7d0"));assertTrue(defaults.contains("const-wide/32 v7, 0x3200000"));
  String strategies=source("f/b/a/a/a/q0/l/d/i.smali");assertTrue(strategies.contains("PLAY_IDLE_PRELOAD_NEXT"));assertTrue(strategies.contains("PAUSED_PRELOAD_MORE"));assertTrue(strategies.contains("REPEAT_PLAY_PRELOAD"));
  assertTrue(source("f/b/a/a/a/q0/l/k/i$b.smali").contains("getVideoPreloadParams()"));
 }
 @Test public void originalNextTaskUsesTheSameSourceSelectorAndRepresentationCacheKey()throws Exception{
  String presenter=source("f/b/a/a/a/q0/l/i/m$a.smali");assertTrue(presenter.contains("add-int/2addr p1, v1"));assertTrue(presenter.contains(";->j1(Lf/b/a/a/a/d/m/l;JI)"));
  String helper=source("f/b/a/a/a/g0/a/k/c$a.smali");String task=method(helper,".method public static j1(");assertTrue(task.contains(";->v1(Lf/b/a/a/a/d/m/l;)"));String selector=method(helper,".method public static final v1(");assertTrue(selector.contains("QualityPolicy;->selectAddress"));String key=method(helper,".method public static final i1(");assertTrue(key.contains(";->d0(Lf/b/a/a/a/d/m/m;)"));
  String idle=source("f/b/a/a/a/q0/l/i/l.smali");assertTrue(idle.contains("q0/l/k/i;->d:J"));assertTrue(idle.contains("Lxa/s/l;->V(JLxa/t/d;)"));
 }
 @Test public void nativeExoAndTtWorkersUseTheirRespectiveNativeCaches()throws Exception{
  String exo=source("f/b/a/a/a/q0/l/l/b.smali");assertTrue(exo.contains("DataSpec$Builder;->setKey"));assertTrue(exo.contains("DataSpec$Builder;->setLength"));String writer=source("f/b/a/a/a/q0/l/k/g.smali");assertTrue(writer.contains("q0/e/y1/d;->b:Lxa/d;"));assertTrue(writer.contains("CacheWriter;->cache()V"));
  String tt=source("f/b/a/a/a/q0/l/l/c.smali");assertTrue(tt.contains("TTVideoEngine;->addTask(Lcom/ss/ttvideoengine/PreloaderURLItem;)"));assertTrue(tt.contains("TTVideoEngine;->addTask(Lcom/ss/ttvideoengine/PreloaderVideoModelItem;)"));
 }
}
