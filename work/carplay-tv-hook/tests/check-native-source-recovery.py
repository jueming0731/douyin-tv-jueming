#!/usr/bin/env python3
"""Offline same-representation recovery + native error-classification regression. No device/network."""
from pathlib import Path
import shutil,subprocess,tempfile

project=Path(__file__).resolve().parents[1]
root=project.parents[1]
java=root/'work/toolchains/jdk-17.0.21+9/Contents/Home/bin'
smali=root/'work/carplay-tv-patch/smali_classes4'
failure=(smali/'f/b/a/a/a/q0/e/f.smali').read_text()
# This source branch is the exact original construction consumed by the safety observer.
deleted='new-instance v1, Lf/b/a/a/a/q0/e/x1/h;' in failure
ordinary='new-instance v1, Lf/b/a/a/a/q0/e/x1/e;' in failure and 'const v3, 0x7f1103ef' in failure
assert deleted != ordinary, 'Unknown native redirect-failure classification'
fixtures={
 'xa/p.java':'package xa;public final class p {public static final p a=new p();}',
 'xa/w/c/a.java':'package xa.w.c;public interface a<R>{R invoke();}',
 'xa/w/c/l.java':'package xa.w.c;public interface l<T,R>{R invoke(T value);}',
 'android/util/Log.java':'package android.util;public class Log{public static final java.util.List<String> entries=new java.util.ArrayList<>();public static int i(String tag,String value){if(value.contains("https:")||value.contains("private-video"))throw new AssertionError("URL/ID in diagnostic");entries.add(value);return 0;}}',
 'android/os/Looper.java':'package android.os;public final class Looper{private static final Looper main=new Looper();public static Looper getMainLooper(){return main;}}',
 'android/os/Handler.java':'package android.os;public final class Handler{static final java.util.List<Runnable> tasks=new java.util.ArrayList<>();public Handler(Looper l){}public boolean post(Runnable r){tasks.add(r);return true;}public static void drain(){java.util.List<Runnable> copy=new java.util.ArrayList<>(tasks);tasks.clear();for(Runnable r:copy)r.run();}}',
 'f/b/a/a/a/q0/e/o.java':'package f.b.a.a.a.q0.e;public class o{public static Object m;}',
 'org/tv/douyin/patch/QualityPolicy.java':'package org.tv.douyin.patch;public final class QualityPolicy{public static int target=1080;public static long session=1;public static boolean isSupplementAddress(Object model){try{return model.getClass().getField("supplement").getBoolean(model);}catch(Exception e){return false;}}public static int getQuality(Object ignored){return target;}public static long currentPlaybackSession(){return session;}}',
 'org/tv/douyin/patch/MediaSourceResolver.java':'package org.tv.douyin.patch;import java.util.Set;public final class MediaSourceResolver{public interface SourceRefreshCallback{void onComplete(Object fresh);}public static boolean enabled,used;public static SourceRefreshCallback pending;public static Set<String> failed;public static int requests;public static boolean refreshCurrentSources(Object a,Object v,int q,long s,Object m,Set<String> f,SourceRefreshCallback c){if(!enabled||used)return false;used=true;requests++;failed=f;pending=c;return true;}public static void complete(Object fresh){SourceRefreshCallback c=pending;pending=null;c.onComplete(fresh);}public static void reset(){enabled=false;used=false;pending=null;failed=null;requests=0;}}',
 'NativeSourceRecoveryTest.java':r'''import java.util.*;import java.lang.reflect.*;import org.tv.douyin.patch.NativeRequestGuard;import xa.p;
public final class NativeSourceRecoveryTest {
 static int checks;static boolean deleted;static void check(boolean b,String text){checks++;if(!b)throw new AssertionError(text);}
 public enum Type{URL_MP4,VIDEO_MODEL_DASH}
 public static final class Model{final List<String> urls;Type type=Type.URL_MP4;public boolean supplement;public long cdnUrlExpired;int width=1080,height=1920;boolean hevc;String hash="same-hash",gear="1080";Model(String...urls){this.urls=Arrays.asList(urls);}public List<String> getUrlList(){return urls;}public Type getSourceType(){return type;}public int getWidth(){return width;}public int getHeight(){return height;}public boolean isH265(){return hevc;}public String getFileHash(){return hash;}public String getGearName(){return gear;}}
 public static final class Aweme{int type;final Object video=new Object();public String getAid(){return "private-video";}public int getAwemeType(){return type;}public Object getStatus(){return null;}public Object getVideo(){return video;}}
 public static final class Provider{
  public String a,c;public boolean e,k;int requests,errors,restarts;String delivered;Aweme aweme=new Aweme();
  public void d(Model model){bind(model);}
  void bind(Model model){try{NativeRequestGuard.class.getMethod("installSource",Object.class,Object.class).invoke(null,this,model);}catch(NoSuchMethodException old){NativeRequestGuard.invalidate(this);}catch(Exception error){throw new RuntimeException(error);}k=false;a=model.urls.isEmpty()?null:model.urls.get(0);c=model.urls.isEmpty()?null:model.urls.get(model.urls.size()-1);if(c!=null&&!c.contains("/aweme/v1/play/")&&!c.contains("/aweme/v2/play/"))c=null;e=c!=null;}
  @SuppressWarnings("unchecked") void failPlaying(){Object[] callbacks=NativeRequestGuard.callbacks(this,(xa.w.c.l<Object,p>)(url->{delivered=String.valueOf(url);restarts++;return p.a;}),(xa.w.c.a<p>)(()->{errors++;if(deleted)aweme.type=-1;return p.a;}));boolean alternate=false;try{alternate=(Boolean)NativeRequestGuard.class.getMethod("tryAlternate",Object.class,Object.class).invoke(null,this,callbacks[0]);}catch(NoSuchMethodException old){}catch(Exception error){throw new RuntimeException(error);}if(alternate)return;k=true;if(c!=null&&e){e=false;requests++;((xa.w.c.l<Object,p>)callbacks[0]).invoke("https://cdn.test/redirect-result?signature=preserved");}else((xa.w.c.a<p>)callbacks[1]).invoke();}
 }
 static Provider owner(){org.tv.douyin.patch.MediaSourceResolver.reset();Provider provider=new Provider();f.b.a.a.a.q0.e.o.m=provider;NativeRequestGuard.cancelCurrent();NativeRequestGuard.onPlayRequested(provider.aweme,"holder");return provider;}
 static Model supplement(String...urls){Model model=new Model(urls);model.supplement=true;return model;}
 static void drain(){android.os.Handler.drain();}
 public static void main(String[] args){deleted=Boolean.parseBoolean(args[0]);String mode=args.length>1?args[1]:"all";
  if(!"classification".equals(mode)){
   String first="https://cdn-a.test/path?sig=A%2Fb&x=1",second="https://cdn-b.test/path?sig=B%2Fc&x=2",redirect="https://www.douyin.com/aweme/v1/play/?biz_sign=keep";
   Provider p=owner();p.bind(new Model(first,second,redirect));p.failPlaying();drain();check(second.equals(p.delivered)&&p.requests==0,"First failure must try the supplied second CDN of the same representation before redirect");
   check(p.e&&p.restarts==1,"Using backup preserves native redirect opportunity and performs one restart");p.failPlaying();check(p.requests==1&&p.restarts==2,"After backup, original redirect runs once");p.failPlaying();check(p.requests==1&&p.errors==1&&p.aweme.type==0,"Repeated media failure is bounded and does not mark the work private");
   p=owner();p.bind(new Model(first,first,second,second,redirect));p.failPlaying();drain();p.failPlaying();check(p.requests==1&&p.restarts==2,"Duplicate candidate URLs are not retried twice");
   p=owner();p.bind(new Model(first,second,redirect));p.failPlaying();NativeRequestGuard.invalidate(p);drain();check(p.restarts==0,"Source replacement cancels UI-queued backup callback");
   p=owner();p.bind(new Model(first,second,redirect));p.failPlaying();NativeRequestGuard.onPlayRequested(new Aweme(),"new-holder");drain();check(p.restarts==0,"New intent before source installation cancels backup callback");
   p=owner();p.bind(new Model(first,second,redirect));p.failPlaying();NativeRequestGuard.cancelCurrent();drain();check(p.restarts==0,"Leaving the scene cancels backup callback");
   p=owner();p.bind(new Model(first,second,redirect));p.failPlaying();p.aweme.type=-1;drain();check(p.restarts==0&&p.aweme.type==-1,"Authoritative safety restriction arriving before queued backup prevents restart");
   p=owner();Model dash=new Model(first,second,redirect);dash.type=Type.VIDEO_MODEL_DASH;p.bind(dash);p.failPlaying();drain();check(p.requests==1&&p.restarts==1,"DASH model is not reinterpreted as MP4 backup URLs");
   p=owner();p.bind(new Model(first,"file:///not-media","javascript:noop",second,redirect));p.failPlaying();drain();check(second.equals(p.delivered),"Only supplied HTTP media addresses qualify, without rewriting signatures");
   p=owner();p.bind(new Model(first,"https://cdn-b.test/1","https://cdn-c.test/2","https://cdn-d.test/3","https://cdn-e.test/4",redirect));for(int i=0;i<5;i++){p.failPlaying();drain();}check(p.restarts==4&&p.requests==1&&p.errors==1,"Recovery tries at most three alternate CDN addresses plus the original redirect");
   // Mirrors source-chain-simulation.json: CDN1=403, CDN2=206, /play -> CDN1=403.
   p=owner();p.bind(new Model(first,second,redirect));Map<String,Integer> http=new HashMap<>();http.put(first,403);http.put(second,206);check(http.get(p.a)==403,"Observed first-CDN transport failure reproduced");p.failPlaying();drain();check(http.get(p.delivered)==206&&p.requests==0&&p.aweme.type==0,"Observed second-CDN 206 recovers playback before the redirect-to-failed-CDN path, without changing access state");
   p=owner();p.bind(new Model(first,second,redirect));p.failPlaying();NativeRequestGuard.onQualityChanged();NativeRequestGuard.onQualityChanged();drain();check(p.restarts==0,"A-to-B-to-A quality preference changes invalidate queued old-source recovery");p.failPlaying();check(p.requests==0&&p.errors==0,"A stale quality source cannot start another redirect until a new source is installed");
   p=owner();p.bind(supplement(first,second,redirect));check(NativeRequestGuard.preserveSourceUrl(p,first)&&!NativeRequestGuard.preserveSourceUrl(p,second),"Only installed supplemental primary bypasses original URL rewriting");
   Object[] wrapped=NativeRequestGuard.callbacks(p,(xa.w.c.l<Object,xa.p>)(v->xa.p.a),(xa.w.c.a<xa.p>)(()->xa.p.a));String signed="https://cdn.test/A%2Fb?x=1&signature=a%2Bb&x=2";
   check(NativeRequestGuard.preserveRedirectUrl(wrapped[0],signed),"Supplemental redirect callback keeps Location encoding, duplicate parameters and order intact");
   p.bind(new Model(first,second,redirect));check(!NativeRequestGuard.preserveSourceUrl(p,first),"Native model with identical URL retains legacy normalization");wrapped=NativeRequestGuard.callbacks(p,(xa.w.c.l<Object,xa.p>)(v->xa.p.a),(xa.w.c.a<xa.p>)(()->xa.p.a));check(!NativeRequestGuard.preserveRedirectUrl(wrapped[0],signed)&&!NativeRequestGuard.preserveRedirectUrl(new Object(),signed),"Native and untracked callbacks retain legacy URL formatting");
   check(!NativeRequestGuard.tryAlternate(p,(xa.w.c.l<Object,xa.p>)(v->xa.p.a)),"Unsupported unwrapped callback is never scheduled without source/request protection");NativeRequestGuard.invalidate(p);check(NativeRequestGuard.tryAlternate(p,wrapped[0]),"An obsolete wrapped callback consumes its old recovery call without draining a new source or starting HTTP");
   p=owner();p.bind(supplement(first));org.tv.douyin.patch.MediaSourceResolver.enabled=true;p.failPlaying();check(p.errors==0&&org.tv.douyin.patch.MediaSourceResolver.requests==1&&org.tv.douyin.patch.MediaSourceResolver.failed.contains(first),"Exhaustion starts one bounded refresh carrying actual failed address");
   p.failPlaying();check(p.errors==0&&org.tv.douyin.patch.MediaSourceResolver.requests==1,"Duplicate decoder errors cannot replace the refresh owner's ticket");
   Model fresh=supplement(second);org.tv.douyin.patch.MediaSourceResolver.complete(fresh);check(p.restarts==1&&second.equals(p.delivered)&&p.errors==0,"Same representation fresh source installs and restarts the actual native player path");
   p.failPlaying();check(p.errors==1&&org.tv.douyin.patch.MediaSourceResolver.requests==1,"Failed refreshed source terminates without an endless refresh loop");
   p=owner();p.bind(supplement(first));org.tv.douyin.patch.MediaSourceResolver.enabled=true;p.failPlaying();NativeRequestGuard.cancelCurrent();org.tv.douyin.patch.MediaSourceResolver.complete(supplement(second));check(p.restarts==0&&p.errors==0,"Leaving while refresh pending cannot restart or error a new scene");
   p=owner();p.bind(supplement(first));org.tv.douyin.patch.MediaSourceResolver.enabled=true;p.failPlaying();p.aweme.type=-1;org.tv.douyin.patch.MediaSourceResolver.complete(supplement(second));check(p.restarts==0&&p.errors==0&&p.aweme.type==-1,"A real safety denial during metadata refresh always wins");
   p=owner();p.bind(supplement(first));org.tv.douyin.patch.MediaSourceResolver.enabled=true;p.failPlaying();Model downgraded=supplement(second);downgraded.width=720;org.tv.douyin.patch.MediaSourceResolver.complete(downgraded);check(p.errors==1&&p.restarts==0,"Refresh cannot silently lower selected resolution");
   p=owner();p.bind(supplement(first));org.tv.douyin.patch.MediaSourceResolver.enabled=true;p.failPlaying();Model codecChange=supplement(second);codecChange.hevc=true;org.tv.douyin.patch.MediaSourceResolver.complete(codecChange);check(p.errors==1&&p.restarts==0,"Refresh cannot send a different codec into the installed representation");
   p=owner();p.bind(supplement(first));org.tv.douyin.patch.MediaSourceResolver.enabled=true;p.failPlaying();org.tv.douyin.patch.MediaSourceResolver.complete(supplement(first));check(p.errors==1&&p.restarts==0,"Metadata refresh cannot select an already failed URL");
   p=owner();p.bind(supplement(first));org.tv.douyin.patch.MediaSourceResolver.enabled=true;p.failPlaying();NativeRequestGuard.onQualityChanged();org.tv.douyin.patch.MediaSourceResolver.complete(supplement(second));check(p.errors==0&&p.restarts==0,"Quality revision cancels an in-flight refresh before fresh source installation");
   p=owner();p.bind(supplement(first));org.tv.douyin.patch.MediaSourceResolver.enabled=true;p.failPlaying();org.tv.douyin.patch.MediaSourceResolver.complete(supplement(second,first));p.failPlaying();drain();check(p.errors==1&&p.restarts==1,"Failed URL ledger survives refreshed provider.d and cannot rotate back to the rejected CDN");
   p=owner();Model ambiguous=supplement(first);ambiguous.hash="";ambiguous.gear="";p.bind(ambiguous);org.tv.douyin.patch.MediaSourceResolver.enabled=true;p.failPlaying();Model ambiguousFresh=supplement(second);ambiguousFresh.hash="";ambiguousFresh.gear="";org.tv.douyin.patch.MediaSourceResolver.complete(ambiguousFresh);check(p.errors==1&&p.restarts==0,"Missing file hash and empty gear cannot prove same representation");
   p=owner();p.bind(supplement(second,first,redirect));check(NativeRequestGuard.preserveSourceUrl(p,second)&&!NativeRequestGuard.preserveSourceUrl(p,first),"A preflight-reordered supplemental model preserves its actual issued primary and keeps provenance tied to model identity");
   p=owner();Model expired=new Model(first,second,redirect);expired.cdnUrlExpired=1;p.bind(expired);p.failPlaying();drain();check(p.requests==1&&p.delivered.contains("redirect-result"),"A model that expired while paused skips its stale direct CDN backups and retains native redirect renewal");
  }
  if(!"source".equals(mode)){
   Provider p=owner();p.bind(new Model("https://cdn.test/only"));p.failPlaying();check(p.requests==0&&p.errors==1&&p.aweme.type==0,"No redirect request available is a playback failure, never proof of a private work");
   p.aweme.type=-1;p.failPlaying();check(p.aweme.type==-1,"Transport error classification never clears a real native safety restriction");
  }
  System.out.println("Native source recovery: "+checks+" checks passed");
 }
}'''}
with tempfile.TemporaryDirectory(prefix='native-source-recovery-') as directory:
 temp=Path(directory);classes=temp/'classes';classes.mkdir()
 for path,source in fixtures.items():
  p=temp/'src'/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source)
 subprocess.run([str(java/'javac'),'--release','8','-d',str(classes),str(project/'src/org/tv/douyin/patch/NativeRequestGuard.java'),*map(str,(temp/'src').rglob('*.java'))],check=True)
 failures=[]
 for mode in ['source','classification']:
  result=subprocess.run([str(java/'java'),'-cp',str(classes),'NativeSourceRecoveryTest',str(deleted).lower(),mode])
  if result.returncode:failures.append(mode)
 if failures:raise SystemExit('FAILED '+','.join(failures))
provider=(smali/'f/b/a/a/a/q0/e/c.smali').read_text()
assert provider.count('->installSource(Ljava/lang/Object;Ljava/lang/Object;)V')==1
assert provider.count('->tryAlternate(Ljava/lang/Object;Ljava/lang/Object;)Z')==1
assert provider.count('->preserveSourceUrl(Ljava/lang/Object;Ljava/lang/String;)Z')==1
normalizer=provider[provider.index('.method public static final n('):provider.index('.end method',provider.index('.method public static final n('))]
assert 'NativeRequestGuard' not in normalizer and '"2955"' in normalizer,'Global legacy normalizer stays unchanged'
for name in ('c$a$b.smali','c$c.smali'):
 callback=(smali/'f/b/a/a/a/q0/e'/name).read_text()
 assert callback.count('->preserveRedirectUrl(Ljava/lang/Object;Ljava/lang/String;)Z')==1
 assert callback.index('->preserveRedirectUrl')<callback.index('->n(Ljava/lang/String;)')<callback.index('invoke-interface {p1, v0}')
assert ordinary and not deleted
# The actual safety-code path must still call the native rejection and mutation methods.
assert '->setAwemeType(I)V' in (smali/'f/b/a/a/a/d/n/r0/k.smali').read_text()
assert '->o(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)V' in (smali/'f/b/a/a/a/d/n/r0/l.smali').read_text()
assert 'const/4 v1, 0x1' in (smali/'f/b/a/a/a/d/n/r0/c.smali').read_text()
paths=[smali/'f/b/a/a/a/q0/e'/name for name in ('c.smali','c$a$b.smali','c$c.smali','f.smali')]
before={p:p.read_bytes() for p in paths}
subprocess.run(['python3',str(project/'patch-native-source-recovery.py')],check=True,capture_output=True)
assert all(p.read_bytes()==content for p,content in before.items()),'Recovery patch must be idempotent'
with tempfile.TemporaryDirectory(prefix='native-recovery-smali-') as directory:
 temp=Path(directory);stage=temp/'smali';stage.mkdir();classes=temp/'classes';classes.mkdir()
 for path in paths:shutil.copyfile(path,stage/path.name)
 jar=root/'work/toolchains/apktool.jar'
 subprocess.run([str(java/'javac'),'-cp',str(jar),'-d',str(classes),str(project/'tests/AssembleQualityHooks.java')],check=True)
 subprocess.run([str(java/'java'),'-cp',str(jar)+':'+str(classes),'AssembleQualityHooks',str(stage),str(temp/'native-source-recovery.dex')],check=True)
print('PASS: source-generation hooks and ordinary transport failure; native safety rejection retained')
