#!/usr/bin/env python3
from pathlib import Path
import os,subprocess,tempfile,json,hashlib
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[3];HOOK=ROOT/'work/carplay-tv-hook';SRC=HOOK/'src/org/tv/douyin/patch';TESTS=HOOK/'tests'
JAVA=ROOT/'work/toolchains/jdk-17.0.21+9/Contents/Home/bin';ANDROID=ROOT/'work/android-sdk/platforms/android-34/android.jar';GSON=ROOT/'work/android-sdk/cmdline-tools/latest/lib/external/com/google/code/gson/gson/2.10/gson-2.10.jar'
results=[]
def run(args):
 p=subprocess.run([str(x) for x in args],cwd=ROOT,capture_output=True,text=True)
 if p.returncode:raise RuntimeError(p.stdout+p.stderr)
 return (p.stdout+p.stderr).strip()
with tempfile.TemporaryDirectory(prefix='checks-',dir=HERE) as temp:
 build=Path(temp);common=[SRC/'NativePlaybackSource.java',SRC/'PublicPlaybackSource.java',SRC/'QualityPolicy.java',SRC/'MediaSourceResolver.java',SRC/'CandidateReadiness.java',SRC/'NativePreload.java',SRC/'NativeRequestGuard.java',SRC/'PublicMediaHeaders.java',SRC/'FeedModes.java',SRC/'WatchHistory.java',TESTS/'media-resolver-fixtures/android/os/Handler.java',TESTS/'media-resolver-fixtures/android/util/Log.java',TESTS/'quality-reload-fixtures/android/os/Looper.java']
 old=build/'old';old.mkdir();sources=common+[TESTS/x for x in ['QualityPolicyTest.java','QualityCapabilityDiagnosticsTest.java','QualityReloadTest.java','FeedModesTest.java']]+[HOOK/'quality-review/tests/QualityCodecRegressionTest.java',HOOK/'quality-research/primary-fallback/PrimaryFallbackTest.java',TESTS/'layout-fixtures/com/ss/android/ugc/aweme/feed/api/FeedApi.java']
 sources += [p for p in (TESTS/'quality-reload-fixtures').rglob('*.java') if p.relative_to(TESTS/'quality-reload-fixtures').parts[0]!='android']
 run([JAVA/'javac','--release','8','-cp',ANDROID,'-d',old,*sources])
 for test in ['PrimaryFallbackTest','QualityPolicyTest','QualityCodecRegressionTest','QualityCapabilityDiagnosticsTest','QualityReloadTest','FeedModesTest']:results.append(run([JAVA/'java','-cp',str(old)+os.pathsep+str(ANDROID),test]))
 fresh=build/'resolver';fresh.mkdir();sources=common+[TESTS/'MediaSourceResolverTest.java']+[p for p in (TESTS/'media-resolver-fixtures').rglob('*.java') if p.relative_to(TESTS/'media-resolver-fixtures').parts[0]!='android']
 run([JAVA/'javac','--release','8','-cp',str(ANDROID)+os.pathsep+str(GSON),'-d',fresh,*sources])
 results.append(run([JAVA/'java','-cp',os.pathsep.join(map(str,[fresh,ANDROID,GSON])),'org.tv.douyin.patch.MediaSourceResolverTest']))
 auto=build/'auto';auto.mkdir();run([JAVA/'javac','--release','8','-cp',ANDROID,'-d',auto,SRC/'AutoAdvance.java',TESTS/'AutoAdvanceInteractionTest.java',TESTS/'transition-fixtures/com/ss/android/ugc/aweme/carplay/autoplay/AutoPlayManager.java',TESTS/'transition-fixtures/f/b/a/a/a/q0/e/o.java'])
 results.append(run([JAVA/'java','-cp',str(auto)+os.pathsep+str(ANDROID),'AutoAdvanceInteractionTest']))
 results.append(run(['python3',TESTS/'check-candidate-readiness.py']))
 results.append(run(['python3',TESTS/'check-native-quality-contract.py']))
 results.append(run(['python3',TESTS/'check-native-playback-gate.py']))
 results.append(run(['python3',TESTS/'check-native-request-guard.py']))
 results.append(run(['python3',TESTS/'check-native-source-recovery.py']))
 results.append(run(['python3',TESTS/'check-account-scope-hooks.py']))
 results.append(run(['python3',TESTS/'check-public-media-headers.py']))
 results.append(run(['python3',TESTS/'check-transitions.py']))
 # Verify the original no-cookie bridge/isolated client mapping from the shipped artifact.
 base=ROOT/'work/carplay-tv-patch/smali_classes5';builder=(base/'bb/x$b.smali').read_text();bridge=(base/'bb/l0/f/a.smali').read_text();save=(base/'bb/l0/f/e.smali').read_text()
 assert 'sget-object v0, Lbb/m;->a:Lbb/m;' in builder and 'iput-object v0, p0, Lbb/x$b;->i:Lbb/m;' in builder
 assert 'invoke-static {}, Ljava/util/Collections;->emptyList()Ljava/util/List;' in bridge
 assert 'sget-object v0, Lbb/m;->a:Lbb/m;' in save and 'if-ne p0, v0, :cond_0' in save
 resolver=(SRC/'MediaSourceResolver.java').read_text();assert 'CookieHandler.' not in resolver and 'HttpURLConnection' not in resolver and 'SSLSocket' not in resolver
 results.append('Native isolated OkHttp / NO_COOKIES static contract: passed')
 allclasses=build/'all';allclasses.mkdir();results.append(run([JAVA/'javac','--release','8','-cp',ANDROID,'-d',allclasses,*SRC.glob('*.java')]) or 'All production Java8 / Android34 compilation passed')
 jar=build/'hook.jar';run([JAVA/'jar','cf',jar,'-C',allclasses,'.']);dex=build/'dex';dex.mkdir();environment=dict(os.environ,JAVA_HOME=str(JAVA.parent),PATH=str(JAVA)+os.pathsep+os.environ.get('PATH',''))
 p=subprocess.run([str(ROOT/'work/android-sdk/build-tools/34.0.0/d8'),'--lib',str(ANDROID),'--min-api','21','--output',str(dex),str(jar)],cwd=ROOT,capture_output=True,text=True,env=environment)
 if p.returncode:raise RuntimeError(p.stdout+p.stderr)
 results.append('All production D8 min-api21 passed: '+str((dex/'classes.dex').stat().st_size)+' bytes (no APK installed)')
 # Smali -> helper linkage: every patched invoke must still hit a public static helper with the exact descriptor.
 results.append(run(['python3',TESTS/'check-hook-signatures.py']))
 results.append(run(['python3',TESTS/'check-follow.py']))
report={'results':results,'source_sha256':{name:hashlib.sha256((SRC/name).read_bytes()).hexdigest() for name in ['QualityPolicy.java','MediaSourceResolver.java','CandidateReadiness.java','NativePreload.java','FeedModes.java','AutoAdvance.java','NativeRequestGuard.java','PublicMediaHeaders.java','TransitionPolicy.java','WatchHistory.java']},'native_sha256':{str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in [ROOT/'work/carplay-tv-patch/smali_classes4'/s for s in ['f/b/a/a/a/q0/e/o.smali','f/b/a/a/a/d/n/r0/l.smali','f/b/a/a/a/q0/e/f.smali','f/b/a/a/a/q0/e/c.smali','f/b/a/a/a/q0/e/c$a$b.smali','f/b/a/a/a/q0/e/c$c.smali','f/b/a/a/a/q0/h/f.smali','f/b/a/a/a/q0/h/h.smali','f/b/a/a/a/q0/h/f$d.smali','f/b/a/a/a/q0/h/i.smali','com/ss/android/ugc/aweme/feed/adapter/VideoViewHolder.smali','com/ss/android/ugc/aweme/carplay/autoplay/AutoPlayManager.smali','com/ss/android/ugc/aweme/profile/api/UserManager.smali']]},'network_requests':0,'tv_actions':0}
for path in (ROOT/'work/carplay-tv-patch/smali_classes4').rglob('*.smali'):
 if '# TV_PUBLIC_' in path.read_text():report['native_sha256'][str(path.relative_to(ROOT))]=hashlib.sha256(path.read_bytes()).hexdigest()
(HERE/'test-results.json').write_text(json.dumps(report,indent=2)+'\n');(HERE/'test-results.txt').write_text('\n'.join(results)+'\n');print('\n'.join(results))
