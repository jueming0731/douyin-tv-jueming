package org.tv.douyin.qa;
import java.nio.charset.StandardCharsets;import java.nio.file.*;import org.junit.Test;import static org.junit.Assert.*;
/** The history path must fetch current native detail instead of replaying an old profile list or URL. */
public class WatchHistorySourceContractTest {
 private String source(String path)throws Exception{return new String(Files.readAllBytes(Paths.get("../carplay-tv-patch").resolve(path)),StandardCharsets.UTF_8);}
 @Test public void routeBindsInternalDetailAndDefaultOriginCreatesFreshNativeRequest()throws Exception{
  String routes=source("smali_classes4/f/b/a/a/a/v0/d.smali");assertTrue(routes.contains("aweme://aweme/detail/:id"));assertTrue(routes.contains("Lcom/ss/android/ugc/aweme/detail/ui/DetailActivity;"));
  String fragment=source("smali_classes4/com/ss/android/ugc/aweme/detail/ui/DetailFragment.smali");int fallback=fragment.indexOf(":cond_22\n    new-instance p2, Lcom/ss/android/ugc/aweme/detail/presenter/DetailPresenter;");assertTrue(fallback>=0);assertTrue(fragment.substring(fallback,fallback+700).contains("new-instance p2, Lf/b/a/a/a/v/d/b;"));
  String detail=source("smali_classes4/f/b/a/a/a/v/d/b.smali");assertTrue(detail.contains("aweme_id"));assertTrue(detail.contains("https://aweme.snssdk.com/aweme/v1/aweme/detail/"));assertTrue(detail.contains("Lf/b/a/t/a/i;->o(Ljava/lang/String;Ljava/lang/Class;Ljava/lang/String;)Ljava/lang/Object;"));assertTrue(detail.contains("aweme_detail"));
 }
}
