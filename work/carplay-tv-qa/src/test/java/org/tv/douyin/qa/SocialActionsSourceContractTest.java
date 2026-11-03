package org.tv.douyin.qa;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.Test;
import static org.junit.Assert.*;

/** These inspect the actual decoded APK, not a UI-color proxy. No service is called. */
public class SocialActionsSourceContractTest {
    private static String source(String path) throws Exception { return new String(Files.readAllBytes(Paths.get("../carplay-tv-patch").resolve(path)),StandardCharsets.UTF_8); }
    private static String method(String source,String signature) { int begin=source.indexOf(signature);assertTrue("Original native method exists: "+signature,begin>=0);int end=source.indexOf(".end method",begin);assertTrue(end>begin);return source.substring(begin,end); }
    @Test public void likeContainerStillReachesTheOriginalSubmissionPipeline() throws Exception {
        String prefix="smali_classes4/com/ss/android/ugc/aweme/";
        String presenter=source(prefix+"feed/quick/presenter/FeedRightDiggPresenter.smali");
        String bind=method(presenter,".method public l(Lf/b/a/a/a/d0/a/a;)V");assertTrue(bind.contains("0x7f0a0506"));assertTrue(bind.contains("->O:Landroid/view/View$OnClickListener;"));assertTrue(bind.contains("->a(Landroid/view/View$OnClickListener;)"));
        String click=method(source(prefix+"feed/quick/presenter/FeedRightDiggPresenter$e.smali"),".method public final onClick(Landroid/view/View;)V");assertTrue(click.contains("\"click\""));assertTrue(click.contains("->p(Ljava/lang/String;)V"));
        String gate=method(presenter,".method public final p(Ljava/lang/String;)V");assertTrue(gate.contains("->isLogin()Z"));assertTrue(gate.contains("->isNetworkAvailable("));assertTrue(gate.contains("->o(Lcom/ss/android/ugc/aweme/feed/model/Aweme;Ljava/lang/String;)V"));
        String toggle=method(presenter,".method public final o(Lcom/ss/android/ugc/aweme/feed/model/Aweme;Ljava/lang/String;)V");assertTrue(toggle.contains("->getUserDigg()I"));assertTrue(toggle.contains("->q(ZLjava/lang/String;)V"));
        String send=method(presenter,".method public final q(ZLjava/lang/String;)V");assertTrue(send.contains("const/4 p1, 0x5"));assertTrue(send.contains("const/4 p1, 0x6"));assertTrue(send.contains("->m9(Ljava/lang/Object;)V"));
        String panel=source(prefix+"feed/panel/BaseListFragmentPanel.smali");assertTrue(method(panel,".method public m9(Ljava/lang/Object;)V").contains("->Y(Lf/b/a/a/a/d/h/x;)V"));assertTrue(panel.contains("->P:Lcom/ss/android/ugc/aweme/feed/presenter/ItemDiggPresenter;"));assertTrue(panel.contains("->g([Ljava/lang/Object;)Z"));
        assertTrue(source("smali_classes4/f/b/a/a/a/d/o/r.smali").contains("FeedApi;->b(Ljava/lang/String;I)"));
        String api=method(source(prefix+"feed/api/FeedApi.smali"),".method public static b(Ljava/lang/String;I)Lqa/i/h/b;");assertTrue(api.contains("/aweme/v1/commit/item/digg/"));assertTrue(api.contains("\"aweme_id\""));assertTrue(api.contains("\"type\""));
    }
    @Test public void favoriteContainerRetainsLoginGateRepositoryAndResponseDrivenState() throws Exception {
        String presenter=source("smali_classes4/f/b/a/a/a/d/a/a/q.smali");assertTrue(method(presenter,".method public r(Lf/b/a/a/a/d/a/b/a;)V").contains("0x7f0a03cf"));
        String binding=source("smali_classes4/f/b/a/a/a/d/a/a/a/a.smali");assertTrue(binding.contains("Lf/b/a/a/a/d/a/a/o;-><init>"));assertTrue(binding.contains("->setOnClickListener(Landroid/view/View$OnClickListener;)V"));
        String click=method(source("smali_classes4/f/b/a/a/a/d/a/a/o.smali"),".method public final onClick(Landroid/view/View;)V");assertTrue(click.contains("->isLogin()Z"));assertTrue(click.contains("->t(Lf/b/a/a/a/d/a/d/d/b;)V"));
        assertTrue(method(presenter,".method public final t(Lf/b/a/a/a/d/a/d/d/b;)V").contains("Lf/b/a/a/a/d/a/d/d/c;-><init>"));
        assertTrue(source("smali_classes4/f/b/a/a/a/d/a/d/d/c.smali").contains("Lf/b/a/a/a/q/g/a;-><init>"));
        String request=source("smali_classes4/f/b/a/a/a/q/g/a.smali");assertTrue(request.contains("Lf/b/a/a/a/q/c;->a(Ljava/lang/String;IZ)"));assertTrue(request.contains("BaseResponse;->status_code:I"));
        String repository=source("smali_classes4/f/b/a/a/a/q/c.smali");assertTrue(repository.contains("NormalCollectRetrofitApi;->postCollectAction"));assertTrue(repository.contains("TeenCollectRetrofitApi;->postCollectAction"));
        String ktx=method(source("smali_classes4/f/b/a/a/a/b/e0/a.smali"),".method public static final b(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)Z");assertTrue(ktx.contains("->getMinorCollectStatus()I"));assertTrue(ktx.contains("->getNormalCollectStatus()I"));
    }
    @Test public void compactRootMatchesTheRecordedNativeColumnRatherThanTheFullVideoRoot() throws Exception {
        String ids=source("res/values/public.xml");assertTrue(ids.contains("name=\"b-c\" id=\"0x7f0a127c\""));assertTrue(ids.contains("name=\"dor\" id=\"0x7f0a1b47\""));
        Path dump=Paths.get("../carplay-install/design-ui.xml");String tree=new String(Files.readAllBytes(dump),StandardCharsets.UTF_8);assertTrue(tree.contains("id/b-c\" class=\"android.widget.LinearLayout\""));assertTrue(tree.contains("bounds=\"[1767,148][1873,1013]\""));assertTrue(tree.contains("id/yc\" class=\"android.widget.LinearLayout\""));
    }
}
