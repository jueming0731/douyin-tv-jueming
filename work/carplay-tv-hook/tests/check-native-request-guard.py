#!/usr/bin/env python3
"""Offline native redirect timelines. No Android device, HTTP, Gradle or account operations."""
from pathlib import Path
import shutil
import subprocess
import tempfile

PROJECT=Path(__file__).resolve().parents[1]
ROOT=PROJECT.parents[1]
JAVA=ROOT/'work/toolchains/jdk-17.0.21+9/Contents/Home/bin'
fixtures={
 'android/os/Looper.java':'package android.os;public final class Looper{private static final Looper main=new Looper();public static Looper getMainLooper(){return main;}}',
 'android/os/Handler.java':'package android.os;public final class Handler{public Handler(Looper looper){}public boolean post(Runnable task){return true;}}',
 'xa/p.java':'package xa;public final class p {public static final p a=new p();}',
 'xa/w/c/a.java':'package xa.w.c;public interface a<R> {R invoke();}',
 'xa/w/c/l.java':'package xa.w.c;public interface l<T,R> {R invoke(T value);}',
 'f/b/a/a/a/q0/e/o.java':'package f.b.a.a.a.q0.e;public class o {public static Object m;}',
 'android/util/Log.java':'package android.util;public class Log {public static final java.util.List<String> entries=new java.util.ArrayList<>();public static int i(String tag,String value){if(value.contains("http")||value.contains("account"))throw new AssertionError("private diagnostics");entries.add(value);return 0;}}',
 'NativeRequestGuardTest.java':r'''import org.tv.douyin.patch.NativeRequestGuard;import java.util.*;import xa.p;
public class NativeRequestGuardTest {
 public static final class Provider {}
 public static final class Aweme {final String id;public int type;Aweme(String id){this.id=id;}public String getAid(){return id;}}
 static int checks,successes,failures;static Object provider;static Aweme shown;static String delivered;
 static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
 static void reset(){provider=new Provider();f.b.a.a.a.q0.e.o.m=provider;NativeRequestGuard.cancelCurrent();successes=failures=0;delivered=null;android.util.Log.entries.clear();shown=new Aweme("1");NativeRequestGuard.onPlayRequested(shown,"holder-A");NativeRequestGuard.invalidate(provider);}
 @SuppressWarnings("unchecked") static xa.w.c.l<Object,p> ok(Object[] callbacks){return (xa.w.c.l<Object,p>)callbacks[0];}
 @SuppressWarnings("unchecked") static xa.w.c.a<p> bad(Object[] callbacks){return (xa.w.c.a<p>)callbacks[1];}
 static Object[] callbacks(){return NativeRequestGuard.callbacks(provider,(xa.w.c.l<Object,p>)(value->{successes++;delivered=String.valueOf(value);return p.a;}),(xa.w.c.a<p>)(()->{failures++;return p.a;}));}
 public static void main(String[] args){
  reset();Object[] a=callbacks();check(ok(a).invoke("original-location")==p.a&&successes==1&&"original-location".equals(delivered),"current native success preserves original value/result");check(android.util.Log.entries.size()==1&&android.util.Log.entries.get(0).matches("nativeRedirectGuard=current_success request=[0-9]+"),"current success logs only internal serial");bad(a).invoke();check(failures==0,"one request cannot later fail after terminal success");
  reset();a=callbacks();check(bad(a).invoke()==p.a&&failures==1&&shown.type==0,"current transport failure still invokes its delegate without inventing a visibility verdict");check(android.util.Log.entries.size()==1&&android.util.Log.entries.get(0).matches("nativeRedirectGuard=current_error request=[0-9]+"),"current failure logged separately before native failure");
  // Network exception handler from A posts an error, then B becomes the native source.
  reset();a=callbacks();final Object[] queuedA=a;Runnable uiError=()->bad(queuedA).invoke();shown=new Aweme("2");NativeRequestGuard.onPlayRequested(shown,"holder-B");NativeRequestGuard.invalidate(provider);uiError.run();check(failures==0&&shown.type==0,"A queued failure cannot mark new B as nonpublic");check(android.util.Log.entries.size()==1&&android.util.Log.entries.get(0).matches("nativeRedirectGuard=stale_callback request=[0-9]+"),"stale callback has distinct anonymous request marker");
  // B has only entered the async start gate: no provider.d(B) call yet.
  reset();a=callbacks();shown=new Aweme("2");NativeRequestGuard.onPlayRequested(shown,"holder-B");bad(a).invoke();check(failures==0&&shown.type==0,"new playback intent invalidates A even before source installation");
  reset();a=callbacks();final Object[] queuedSuccess=a;Runnable uiSuccess=()->ok(queuedSuccess).invoke("old-location");NativeRequestGuard.invalidate(provider);uiSuccess.run();check(successes==0,"UI queued old success cannot replace current media");
  // The old k boolean may be true again for a new redirect; request epochs separate them.
  reset();a=callbacks();Object[] b=callbacks();bad(a).invoke();ok(a).invoke("A");check(failures==0&&successes==0,"same-source old request cannot cross into a newer request");bad(b).invoke();check(failures==1&&shown.type==0,"new same-source transport failure remains delivered without marking private");
  // Same Aweme can obtain a different representation; source installation always invalidates.
  reset();a=callbacks();NativeRequestGuard.invalidate(provider);b=callbacks();bad(a).invoke();check(failures==0,"same-video replacement source rejects old result");ok(b).invoke("new-representation");check(successes==1&&"new-representation".equals(delivered),"same-video new source accepts current result");
  reset();a=callbacks();NativeRequestGuard.cancelCurrent();bad(a).invoke();ok(a).invoke("old");check(failures==0&&successes==0,"explicit leave cancels both pending callbacks");
  reset();a=callbacks();check(!NativeRequestGuard.cancelCurrent("holder-other","1"),"unrelated holder stop cannot cancel current");check(!NativeRequestGuard.cancelCurrent("holder-A","9"),"unrelated ID stop cannot cancel current");bad(a).invoke();check(failures==1,"mismatched stop retains current legitimate error");
  reset();a=callbacks();shown=new Aweme("2");NativeRequestGuard.onPlayRequested(shown,"holder-B");b=callbacks();check(!NativeRequestGuard.cancelCurrent("holder-A","1"),"A late stop cannot cancel B gate");ok(b).invoke("B");check(successes==1,"B survives old holder stop");bad(a).invoke();check(failures==0,"old A remains cancelled after mismatched stop");
  reset();a=callbacks();check(NativeRequestGuard.cancelCurrent("holder-A","1"),"matching stop accepted");bad(a).invoke();check(failures==0,"matching explicit stop cancels result");
  // Pause/resume does not change the source or playback intent and must keep recovery alive.
  reset();a=callbacks();NativeRequestGuard.onPlayRequested(shown,"holder-A");ok(a).invoke("resume");check(successes==1,"same intent/pause-resume does not invalidate recovery");
  reset();a=callbacks();NativeRequestGuard.onPlayRequested(shown,"holder-B");bad(a).invoke();check(failures==0,"same video in a new holder owns a new intent");
  reset();a=callbacks();Object provider2=new Provider();Object[] other=NativeRequestGuard.callbacks(provider2,(xa.w.c.l<Object,p>)(v->{successes++;return p.a;}),(xa.w.c.a<p>)(()->{failures++;return p.a;}));NativeRequestGuard.invalidate(provider);bad(other).invoke();check(failures==1,"provider epochs are isolated");
  reset();a=callbacks();check(a[0].equals(a[0])&&!a[0].equals(a[1])&&a[0].hashCode()==System.identityHashCode(a[0])&&"NativeRedirectCallback".equals(a[0].toString()),"proxy metadata does not consume callback or expose payload");bad(a).invoke();check(failures==1,"Object methods leave current callback active");
  reset();Object[] thrower=NativeRequestGuard.callbacks(provider,(xa.w.c.l<Object,p>)(v->{throw new IllegalStateException("native callback");}),(xa.w.c.a<p>)(()->p.a));boolean thrown=false;try{ok(thrower).invoke("x");}catch(IllegalStateException expected){thrown=true;}check(thrown,"native callback exception is not swallowed");
  Object unsupported=new Object();Object[] original=NativeRequestGuard.callbacks(provider,unsupported,unsupported);check(original[0]==unsupported&&original[1]==unsupported,"unsupported runtime preserves original semantics");
  // Safety API is independent from redirect identity filtering and still rejects its exact ID.
  reset();a=callbacks();shown.type=-1;check(shown.type==-1,"explicit native safety result stays restricted");bad(a).invoke();check(failures==1&&shown.type==-1,"current redirect failure cannot clear native restriction");
  System.out.println("Native redirect request guard: "+checks+" timeline checks passed");
 }
}'''
}

native=ROOT/'work/carplay-tv-patch/smali_classes4'
provider=native/'f/b/a/a/a/q0/e/c.smali'
text=provider.read_text()
assert text.count('# TV_REDIRECT_SOURCE_GENERATION')==1
assert text.count('# TV_REDIRECT_REQUEST_GENERATION')==1
for path,term in [
 ('f/b/a/a/a/d/n/r0/l.smali','invoke-virtual {v2, v3}, Lf/b/a/a/a/d/n/r0/k;->o('),
 ('f/b/a/a/a/d/n/r0/k.smali','->setAwemeType(I)V'),
 ('f/b/a/a/a/d/n/r0/e.smali','"soud_box"')]:
    original=(native/path).read_text()
    assert term in original and 'NativeRequestGuard' not in original, path
failure=(native/'f/b/a/a/a/q0/e/f.smali').read_text()
assert 'new-instance v1, Lf/b/a/a/a/q0/e/x1/e;' in failure and 'const v3, 0x7f1103ef' in failure
assert 'new-instance v1, Lf/b/a/a/a/q0/e/x1/h;' not in failure
before=provider.read_bytes()
subprocess.run(['python3',str(PROJECT/'patch-native-request-guard.py')],check=True,capture_output=True)
assert before==provider.read_bytes(),'patch must be idempotent'
with tempfile.TemporaryDirectory(prefix='native-request-guard-check-') as tmp:
    temp=Path(tmp)
    for relative,source in fixtures.items():
        path=temp/'src'/relative;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(source)
    classes=temp/'classes';classes.mkdir()
    subprocess.run([str(JAVA/'javac'),'--release','8','-d',str(classes),str(PROJECT/'src/org/tv/douyin/patch/NativeRequestGuard.java'),*map(str,(temp/'src').rglob('*.java'))],check=True)
    subprocess.run([str(JAVA/'java'),'-cp',str(classes),'NativeRequestGuardTest'],check=True)
    stage=temp/'smali';stage.mkdir();shutil.copyfile(provider,stage/'c.smali')
    jar=ROOT/'work/toolchains/apktool.jar'
    subprocess.run([str(JAVA/'javac'),'-cp',str(jar),'-d',str(classes),str(PROJECT/'tests/AssembleQualityHooks.java')],check=True)
    subprocess.run([str(JAVA/'java'),'-cp',str(jar)+':'+str(classes),'AssembleQualityHooks',str(stage),str(temp/'request-guard-hooks.dex')],check=True)
print('PASS: source/request generations, final UI dispatch checks, native failure/safety preservation, hook assembly and idempotence; no TV/network')
