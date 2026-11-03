package org.tv.douyin.qa;
import java.nio.charset.StandardCharsets;import java.nio.file.*;import org.junit.Test;import static org.junit.Assert.*;
/** Verify reflection/click adapters against the shipped APK declarations and call chains. */
public class ProfileCommentSourceContractTest {
 private String source(String path)throws Exception{return new String(Files.readAllBytes(Paths.get("../carplay-tv-patch").resolve(path)),StandardCharsets.UTF_8);}
 private String method(String src,String signature){int start=src.indexOf(signature);assertTrue(signature,start>=0);return src.substring(start,src.indexOf(".end method",start));}
 @Test public void profileSelectUsesActualTypeMapAndOriginalTabCallbacks()throws Exception{
  String base=source("smali_classes4/f/b/a/a/a/a/c/a/b.smali"),my=source("smali_classes4/f/b/a/a/a/a/c/a/d.smali");
  assertTrue(base.contains(".field public final m:Ljava/util/ArrayList;"));assertTrue(base.contains(".field public final n:Ljava/util/ArrayList;"));
  String select=method(base,".method public final Vc(I)V");assertTrue(select.contains("->indexOf(Ljava/lang/Object;)I"));assertTrue(select.contains("0x7f0a155c"));assertTrue(select.contains("TabLayout$g;->a()V"));
  String switcher=method(my,".method public final onEvent(Lf/b/a/a/a/a/y/i;)V");assertTrue(switcher.contains("open_my_favorite"));assertTrue(switcher.contains("open_my_collect"));assertTrue(switcher.contains("->Vc(I)V"));
  assertTrue(method(base,".method public Pc()V").contains("0x7f0a0300"));
 }
 @Test public void commentOpenPreservesNativePermissionGatesAndOriginalEvent()throws Exception{
  String presenter=source("smali_classes4/f/b/a/a/a/d/a/a/c.smali");String bind=method(presenter,".method public l(Lf/b/a/a/a/d0/a/a;)V");assertTrue(bind.contains("0x7f0a03f6"));assertTrue(bind.contains("setOnClickListener"));
  String open=method(presenter,".method public final n(Landroid/view/View;Ljava/lang/String;)V");assertTrue(open.contains("->isAllowComment()Z"));assertTrue(open.contains("const/4 p1, 0x7"));assertTrue(open.contains("->m9(Ljava/lang/Object;)V"));assertTrue(open.contains("->setRequestId(Ljava/lang/String;)V"));
 }
 @Test public void commentReadUnwrapsRealAdapterAndRetainsNativeReplyContextAndCloseCleanup()throws Exception{
  String fragment=source("smali_classes4/f/b/a/a/a/a/k/c.smali");String created=method(fragment,".method public onActivityCreated(Landroid/os/Bundle;)V");assertTrue(created.contains("->b0:Lf/b/a/a/a/a/k/e/a;"));assertTrue(created.contains("->c0:Lf/b/a/a/a/f/d/a;"));assertTrue(created.contains("->setAdapter(Landroidx/recyclerview/widget/RecyclerView$Adapter;)V"));
  String wrapper=source("smali_classes4/f/b/a/a/a/f/d/a.smali");assertTrue(wrapper.contains(".field public h:Landroidx/recyclerview/widget/RecyclerView$Adapter;"));assertTrue(method(wrapper,".method public final l()I").contains("->a:Ljava/util/ArrayList;"));
  String reply=source("smali_classes4/f/b/a/a/a/r/a/f$a.smali");assertTrue(reply.contains("CommentReplyListPresenter;-><init>(Ljava/lang/String;Ljava/lang/String;)V"));assertTrue(reply.contains("->getFollowerCount()I"));assertTrue(reply.contains("->isFamiliar()Z"));assertTrue(reply.contains("->getInsertCids()Ljava/lang/String;"));
  String close=method(fragment,".method public hide()V");assertTrue(close.contains("AutoPlayManager;->b:I"));assertTrue(close.contains("and-int/lit8 v1, v1, -0x3"));assertTrue(close.contains("->g(Ljava/lang/Object;)V"));
 }
 @Test public void profileFullWidthUsesNativeParentAndFreshMatchParentParams()throws Exception{
  String base=source("smali_classes4/f/b/a/a/a/a/c/a/b.smali"),xml=source("res/layout/APKTOOL_RENAMED_0x7f0d00c0.xml");
  assertTrue(method(base,".method public onCreateView(").contains("0x7f0d00c0"));
  assertTrue(xml.contains("<androidx.constraintlayout.widget.ConstraintLayout"));assertTrue(xml.contains("<ScrollView n0:id=\"@id/cc_\""));assertTrue(xml.contains("<FrameLayout n0:id=\"@id/cqu\""));assertTrue(xml.contains("<com.ss.android.ugc.aweme.views.RtlViewPager n0:id=\"@id/sx\""));
  String params=source("smali/androidx/constraintlayout/widget/ConstraintLayout$a.smali");
  assertTrue(method(params,".method public constructor <init>(II)V").contains("Landroid/view/ViewGroup$MarginLayoutParams;-><init>(II)V"));
  String nativeLayout=source("smali/androidx/constraintlayout/widget/ConstraintLayout.smali");
  assertTrue(nativeLayout.contains("Lqa/g/a/h/d$a;->MATCH_PARENT:Lqa/g/a/h/d$a;"));assertTrue(nativeLayout.contains("Landroid/view/ViewGroup$MarginLayoutParams;->leftMargin:I"));assertTrue(nativeLayout.contains("Landroid/view/ViewGroup$MarginLayoutParams;->topMargin:I"));
 }
}
