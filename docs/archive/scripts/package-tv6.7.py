#!/usr/bin/env python3
"""Freeze verified tv6.7 sources/evidence. Never connects to a device."""
from pathlib import Path
import hashlib,json,zipfile,struct,re,shutil
from datetime import datetime,timezone
root=Path(__file__).resolve().parents[2];hook=root/'work/carplay-tv-hook';qa=root/'work/carplay-tv-qa';harness=root/'work/carplay-tv-emulator-harness-tv6.7';out=root/'outputs';apk=out/'抖音tv版 for 决明-tv6.7.apk'
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
ui=json.loads((qa/'build/qa-summary.json').read_text());quality=json.loads((hook/'quality-research/tv6/test-results.json').read_text());manifest=json.loads((hook/'source-manifest-tv6.7.json').read_text());build=json.loads((harness/'build-report.json').read_text())
for section in ('source_sha256','test_source_sha256'):
 for p,h in ui[section].items():assert digest(root/p)==h,p
assert not any(ui['totals'][k] for k in ('failures','errors','skipped'))
for p,h in quality['source_sha256'].items():assert digest(hook/'src/org/tv/douyin/patch'/p)==h,p
for p,h in quality['native_sha256'].items():assert digest(root/p)==h,p
for p,h in manifest['source_sha256'].items():assert digest(hook/p)==h,p
for entry in build['production_sources']:assert digest(root/entry['path'])==entry['sha256'],entry['path']
for entry in build['fixture_sources']:assert digest(harness/entry['path'])==entry['sha256'],entry['path']
assert digest(harness/'tv-emulator-harness.apk')==build['apk_sha256']
runtime={}
for name,path in {'quality':'quality-runtime-final/report.json','author':'author-runtime/report.json','transition':'transition-runtime/checks.json'}.items():
 report=json.loads((harness/'evidence'/path).read_text());assert report['completed'] and report['all_passed'] and all(report['checks'].values()),name
 if 'build' in report:assert report['build']==build,name
 runtime[name]=report
with zipfile.ZipFile(apk) as z:
 assert hashlib.sha256(z.read('classes7.dex')).hexdigest()==manifest['helper_dex_sha256']
 refs={n:struct.unpack_from('<I',z.read(n),88)[0] for n in z.namelist() if n.startswith('classes') and n.endswith('.dex')};assert all(c<=65536 for c in refs.values())
 abis=sorted({n.split('/')[1] for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')})
counts=sum(int(m.group(1)) for text in quality['results'] for m in re.finditer(r'(\d+) (?:timeline )?checks passed',text))
device=hook/'tv6.7-device-check.json'
report={'generated_at_utc':datetime.now(timezone.utc).isoformat(),'versionCode':9902014,'versionName':'9.9.2002-tv.6.7','package':'org.tv.douyin.carplay','apk_sha256':digest(apk),'apk_bytes':apk.stat().st_size,'apk_native_abis':abis,'dex_method_refs':refs,'ui':ui,'playback_numbered_checks':counts,'playback':quality,'emulator_components':runtime,'source_manifest':manifest,'native_frame_hook_sha256':{str(p.relative_to(root)):digest(p) for p in [root/'work/carplay-tv-patch/smali_classes4/f/b/a/a/a/d/s/g.smali',root/'work/carplay-tv-patch/smali_classes4/com/ss/android/ugc/aweme/feed/adapter/VideoViewHolder.smali']},'tv_validation':json.loads(device.read_text()) if device.exists() else {'state':'not_installed','installed_version_remains':'tv6.6'},'limits':['ARM64 component harness cannot run full ARM32 car APK or establish TCL hardware decode/compositor results.','Author list/detail and quality action are local fixtures; no online author/account writes tested.','PixelCopy fallback is bounded and explicitly logged; not every real content black frame is proven eliminated.','Old history records without a valid image address need refreshed metadata when rewatched.','Prior tv6.6 HTTP matrix 19/111 is historical; not counted as current runtime coverage.']}
(out/'tv6.7-发布检查.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n');shutil.copy2(qa/'build/qa-summary.json',out/'tv6.7-原生回归.json')
files=list((hook/'src').rglob('*.java'))+list((hook/'tests').rglob('*.java'))+list((hook/'tests').rglob('*.smali'))+list((qa/'src').rglob('*.java'))+list((root/'docs').rglob('*'))+list((harness/'src').rglob('*.java'))
files += [p for p in (hook/'tests').rglob('*.py') if '__pycache__' not in p.parts and 'pycache' not in p.parts]+list(hook.glob('patch-*.py'))
files += [hook/name for name in ['README.md','build-offline.sh','package-tv6.7.py','source-manifest-tv6.7.json','build-tv6.7.log','signature-final.log','badging-final.txt','quality-research/tv6/run-tests.py','quality-research/tv6/test-results.json','quality-research/tv6/test-results.txt','quality-research/tv6/tv6.7-run.log']]
files += list((hook/'quality-review/tests').glob('*.java'))+[hook/'quality-research/primary-fallback/PrimaryFallbackTest.java']
files += [qa/name for name in ['build/qa-summary.json','build/tv6.7-test.log','run-tests.sh','write-report.py','build.gradle','settings.gradle']]
files += list((qa/'build/test-results/test').glob('TEST-*.xml'))+list((qa/'build/previews').glob('*.png'))
files += [harness/name for name in ['README.md','AndroidManifest.xml','build.py','build-report.json','start-emulator.sh','generate-samples.swift','run-quality-runtime.py','run-author-runtime.py','run-transition-runtime.py']]
files += [p for p in (harness/'evidence').rglob('*') if p.is_file() and p.suffix in ('.json','.png','.txt','.log','.xml')]
files += list((root/'work/carplay-tv-patch/assets/tv').glob('*'))
files += [out/'tv6.7-发布检查.json',out/'tv6.7-原生回归.json',out/'抖音车机遥控整合版-说明.txt']
if device.exists():files.append(device)
archive=out/'抖音车机遥控改造源码与检查-tv6.7.zip'
with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED) as z:
 for p in sorted(set(files)):
  if p.is_file():z.write(p,p.relative_to(root))
print(json.dumps({'version':'tv6.7','apk_sha256':report['apk_sha256'],'ui':ui['totals'],'numbered_playback_checks':counts,'runtime_checks':{k:len(v['checks']) for k,v in runtime.items()},'archive_bytes':archive.stat().st_size},ensure_ascii=False))
