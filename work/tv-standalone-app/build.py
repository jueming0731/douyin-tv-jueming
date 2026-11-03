#!/usr/bin/env python3
"""Build standalone local-media APK, unsigned by default. Never installs or connects to a device."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import zipfile

home = Path(__file__).resolve().parent
repo = home.parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--backend', choices=['platform','media3'], default='media3')
p.add_argument('--media3-deps', type=Path)
p.add_argument('--java-home', type=Path, required=True)
p.add_argument('--android-jar', type=Path, required=True)
p.add_argument('--build-tools', type=Path, required=True)
p.add_argument('--test-sign', action='store_true', help='Sign with a separate generated standalone TEST identity; never uses the car app key')
p.add_argument('--include-demo', action='store_true', help='Include generated test clips; excluded from the lean APK by default')
args = p.parse_args()
env = os.environ.copy()
env['JAVA_HOME'] = str(args.java_home.resolve())
env['PATH'] = str(args.java_home.resolve() / 'bin') + os.pathsep + env['PATH']
def run(*cmd):
    subprocess.run(list(map(str, cmd)), check=True, env=env)
build = home / ('build' if args.backend=='platform' else 'build/media3')
build.mkdir(parents=True,exist_ok=True)
(build/"build-report.json").unlink(missing_ok=True)
for name in ('classes', 'dex', 'assets'):
    dest = build / name
    if dest.exists():
        shutil.rmtree(dest)
    dest.mkdir()
shutil.copyfile(home/'THIRD_PARTY_NOTICES.txt',build/'assets/THIRD_PARTY_NOTICES.txt')
shutil.copytree(home/'licenses',build/'assets/licenses')
samples = build / 'assets' / 'samples'
samples.mkdir()
for name, size, frequency in ([('landscape', '640x360', 440), ('portrait', '360x640', 660), ('landscape2', '640x360', 880)] if args.include_demo else []):
    run('ffmpeg', '-hide_banner', '-loglevel', 'error', '-y',
        '-f', 'lavfi', '-i', 'testsrc2=size=' + size + ':rate=30',
        '-f', 'lavfi', '-i', 'sine=frequency=' + str(frequency) + ':sample_rate=48000',
        '-t', '12', '-c:v', 'libx264', '-profile:v', 'baseline', '-pix_fmt', 'yuv420p',
        '-preset', 'fast', '-crf', '28', '-g', '30', '-c:a', 'aac', '-b:a', '64k',
        '-movflags', '+faststart', samples / (name + '.mp4'))
sources = sorted((home / 'src').rglob('*.java'))
sources += sorted((home / ('backends/'+args.backend)).rglob('*.java'))
sources += [repo / ('work/carplay-tv-hook/src/org/tv/douyin/patch/'+name+'.java') for name in ('PlaybackHandoff','PlaybackFrameGate')]
minimum = '23' if args.backend=='media3' else '21'
manifest = home/'AndroidManifest.xml'
jars = []
locked = []
resources = build/'resources.apk'
extra_resources = []
app_resources=build/"app-res.zip"
run(args.build_tools/"aapt2","compile","--dir",home/"res","-o",app_resources)
extra_resources += ["-R",app_resources]
if args.backend=='media3':
    if not args.media3_deps: raise SystemExit('--media3-deps required; run tools/fetch-media3.py first')
    # Use API36+ as required by the pinned Media3 AAR metadata.
    with zipfile.ZipFile(args.android_jar) as api:
        if 'android/os/Build$VERSION_CODES_FULL.class' not in api.namelist():
            raise SystemExit('Media3 variant requires Android API36 android.jar')
    locked = json.loads((home/'media3-dependencies.json').read_text())
    unpack = build/'dependencies'
    if unpack.exists(): shutil.rmtree(unpack)
    unpack.mkdir()
    for item in locked:
        artifact=args.media3_deps/item['url'].rsplit('/',1)[-1]
        if hashlib.sha256(artifact.read_bytes()).hexdigest()!=item['sha256']:
            raise SystemExit('Dependency checksum mismatch: '+item['coordinate'])
        if artifact.suffix=='.jar': jars.append(artifact); continue
        with zipfile.ZipFile(artifact) as aar:
            jar=unpack/(artifact.stem+'.jar');jar.write_bytes(aar.read('classes.jar'));jars.append(jar)
            # This fixed dependency set has no components and only exoplayer string resources.
            # Fail rather than silently drop unexpected resources/manifests after a version change.
            import xml.etree.ElementTree as ET
            am=ET.fromstring(aar.read('AndroidManifest.xml'))
            if any(child.tag not in ('uses-sdk','uses-permission') for child in am):
                raise SystemExit('Manifest merge required: '+artifact.name)
            res=unpack/artifact.stem
            for entry in aar.namelist():
                if entry.startswith('res/') and not entry.endswith('/'):
                    if '..' in Path(entry).parts: raise SystemExit('Unsafe AAR entry')
                    dest=res/entry;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(aar.read(entry))
            if (res/'res').exists():
                compiled=unpack/(artifact.stem+'-res.zip')
                run(args.build_tools/'aapt2','compile','--dir',res/'res','-o',compiled)
                extra_resources += ['-R',compiled]
    text=manifest.read_text().replace('android:minSdkVersion="21"','android:minSdkVersion="23"')
    text=text.replace('<!-- Media3 playback permissions. -->', '<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />\n    <uses-permission android:name="android.permission.WAKE_LOCK" />')
    manifest=build/'AndroidManifest.xml';manifest.write_text(text)
    (build/'generated').mkdir(exist_ok=True)
    run(args.build_tools/'aapt2','link','--auto-add-overlay','-I',args.android_jar,'--manifest',manifest,
        '-A',build/'assets','-0','mp4','--java',build/'generated','--extra-packages','androidx.media3.exoplayer',
        *extra_resources,'-o',resources)
    sources += sorted((build/'generated').rglob('*.java'))
else:
    run(args.build_tools/'aapt2','link','-I',args.android_jar,'--manifest',manifest,
        '-A',build/'assets','-0','mp4',*extra_resources,'-o',resources)
run(args.java_home/'bin/javac','--release','8','-cp',os.pathsep.join(map(str,[args.android_jar,*jars])),
    '-d',build/'classes',*sources)
run(args.build_tools/'d8','--lib',args.android_jar,'--min-api',minimum,'--output',build/'dex',
    *sorted((build/'classes').rglob('*.class')),*jars)
unsigned = build / 'tv-standalone-unaligned.apk'
shutil.copyfile(resources, unsigned)
with zipfile.ZipFile(unsigned, 'a') as apk:
    for dex in sorted((build / 'dex').glob('*.dex')):
        apk.write(dex, dex.name, compress_type=zipfile.ZIP_DEFLATED)
output = build / 'tv-standalone-unsigned.apk'
run(args.build_tools / 'zipalign', '-f', '4', unsigned, output)
run(args.build_tools / 'zipalign', '-c', '4', output)
def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()
report = {'scope': 'standalone TV app / official public web player + imported media; NOT official Douyin client',
          'backend': args.backend, 'min_sdk': int(minimum), 'dependencies': locked,
          'package': 'org.tv.douyin.standalone', 'signed': False, 'runtime_tested': False, 'demo_included': args.include_demo,
          'apk_sha256': digest(output), 'apk_bytes': output.stat().st_size,
          'sources': {str(s.relative_to(repo)): digest(s) for s in sources},
          'samples': {s.name: digest(s) for s in samples.glob('*.mp4')}}
if args.test_sign:
    key = repo/'.local/signing/standalone-test.jks'
    key.parent.mkdir(parents=True,exist_ok=True)
    env['TV_STANDALONE_TEST_PASSWORD']='android'
    if not key.exists():
        run(args.java_home/'bin/keytool','-genkeypair','-keystore',key,'-storepass:env','TV_STANDALONE_TEST_PASSWORD','-keypass:env','TV_STANDALONE_TEST_PASSWORD','-alias','standalone-test','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=Standalone TV TEST ONLY')
        key.chmod(0o600)
    signed=build/'tv-standalone-test.apk'
    run(args.build_tools/'apksigner','sign','--ks',key,'--ks-pass','env:TV_STANDALONE_TEST_PASSWORD','--key-pass','env:TV_STANDALONE_TEST_PASSWORD','--out',signed,output)
    run(args.build_tools/'apksigner','verify','--verbose',signed)
    report.update(signed=True,signing_identity='standalone TEST ONLY, separate from car APK',signed_apk_sha256=digest(signed),signed_apk_bytes=signed.stat().st_size)
(build / 'build-report.json').write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps(report, indent=2))
