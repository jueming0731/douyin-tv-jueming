#!/usr/bin/env python3
"""Manual isolated APK build. Never invokes Gradle, adb, or a television."""
from pathlib import Path
import hashlib,json,os,shutil,subprocess,zipfile

home=Path(__file__).resolve().parent
workspace=home.parents[1]
sdk=workspace/'work/android-sdk'
java=workspace/'work/toolchains/jdk-17.0.21+9/Contents/Home'
android=sdk/'platforms/android-34/android.jar'
bt=sdk/'build-tools/34.0.0'
build=home/'build'
build.mkdir(exist_ok=True)
env=os.environ.copy()
env['JAVA_HOME']=str(java)
env['PATH']=str(java/'bin')+os.pathsep+env['PATH']
def run(*args): subprocess.run([str(x) for x in args],check=True,env=env)

if not all((home/'assets/samples'/name).exists() for name in ('landscape-1080.mp4','portrait-1080.mp4')):
    run('xcrun','swiftc','-O',home/'generate-samples.swift','-o',build/'generate-samples')
    run(build/'generate-samples',home/'assets/samples')

classes=build/'classes'
if classes.exists():shutil.rmtree(classes)
classes.mkdir()
dex=build/'dex'
if dex.exists():shutil.rmtree(dex)
dex.mkdir()
assets=build/'assets'
if assets.exists():shutil.rmtree(assets)
shutil.copytree(home/'assets',assets)
shutil.copytree(workspace/'work/carplay-tv-patch/assets/tv',assets/'tv')
production_names=['TransitionPolicy.java','PlaybackLayout.java','AspectSizing.java','TvTheme.java',
                  'NavViewport.java','RightViewport.java','CommentDrawer.java','PlayerBar.java',
                  'CompactSocialColumn.java','ExitConfirmation.java','AuthorContent.java','ModalNavigation.java','ProfileGridDensity.java']
production=[workspace/'work/carplay-tv-hook/src/org/tv/douyin/patch'/name for name in production_names]
fixtures=sorted((home/'src').rglob('*.java'))
run(java/'bin/javac','--release','8','-cp',android,'-d',classes,*production,*fixtures)
run(bt/'d8','--lib',android,'--min-api','26','--output',dex,*sorted(classes.rglob('*.class')))
resources=build/'resources.apk'
run(bt/'aapt2','link','-I',android,'--manifest',home/'AndroidManifest.xml','-A',assets,'-0','mp4','-o',resources)
unsigned=build/'harness-unsigned.apk'
shutil.copyfile(resources,unsigned)
with zipfile.ZipFile(unsigned,'a') as archive:
    for path in dex.glob('*.dex'):archive.write(path,path.name,compress_type=zipfile.ZIP_DEFLATED)
aligned=build/'harness-aligned.apk'
run(bt/'zipalign','-f','4',unsigned,aligned)
key=build/'harness-test.jks'
if not key.exists():
    run(java/'bin/keytool','-genkeypair','-keystore',key,'-storepass','android','-keypass','android','-alias','harness-test','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=Local TV Harness Test, O=Local Test, C=CN')
apk=home/'tv-emulator-harness.apk'
run(bt/'apksigner','sign','--ks',key,'--ks-key-alias','harness-test','--ks-pass','pass:android','--key-pass','pass:android','--out',apk,aligned)
run(bt/'apksigner','verify',apk)
report={'package':'org.tv.douyin.harness','scope':'independent real Android component harness; not full car APK',
        'production_sources':[{'path':str(p.relative_to(workspace)),'sha256':hashlib.sha256(p.read_bytes()).hexdigest()} for p in production],
        'fixtures':[str(p.relative_to(home)) for p in fixtures],
        'fixture_sources':[{'path':str(p.relative_to(home)),'sha256':hashlib.sha256(p.read_bytes()).hexdigest()} for p in fixtures],
        'manifest_sha256':hashlib.sha256((home/'AndroidManifest.xml').read_bytes()).hexdigest(),
        'apk_sha256':hashlib.sha256(apk.read_bytes()).hexdigest(),'apk_bytes':apk.stat().st_size,
        'expected_emulator':{'width':1920,'height':1080,'density':240,'input':'dpad','touch':False},
        'runtime_validation':'not yet run; root controls emulator only'}
(home/'build-report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(report,ensure_ascii=False,indent=2))
