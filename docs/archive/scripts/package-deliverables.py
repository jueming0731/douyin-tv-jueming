#!/usr/bin/env python3
"""Package the checked personal extension sources; never connects to a TV."""
from pathlib import Path
from hashlib import sha256
from datetime import datetime, timezone
import json
import shutil
import struct
import zipfile
import argparse
import subprocess

ROOT = Path(__file__).resolve().parents[2]
HOOK = ROOT / 'work/carplay-tv-hook'
QA = ROOT / 'work/carplay-tv-qa'
HARNESS = ROOT / 'work/carplay-tv-emulator-harness-tv6.6'
NETWORK = ROOT / 'work/carplay-tv-emulator-harness-tv6.6-network'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--network-report', type=Path, required=True)
args = parser.parse_args()
network_report_path = args.network_report.resolve()
assert network_report_path.is_relative_to(NETWORK / 'evidence')
subprocess.run(['python3', str(HOOK / 'tv6.6-audit/validate-emulator-report.py'), str(network_report_path)], check=True)
network_report = json.loads(network_report_path.read_text())
OUT = ROOT / 'outputs'
APK = OUT / '抖音tv版 for 决明-tv6.6.apk'
digest = lambda p: sha256(p.read_bytes()).hexdigest()
ui = json.loads((QA / 'build/qa-summary.json').read_text())
quality = json.loads((HOOK / 'quality-research/tv6/test-results.json').read_text())
manifest = json.loads((HOOK / 'source-manifest-tv6.6.json').read_text())
harness_build = json.loads((HARNESS / 'build-report.json').read_text())
transition_report = json.loads((HARNESS / 'evidence/transition-runtime/checks.json').read_text())
assert transition_report['all_passed'] and transition_report['completed'] and all(transition_report['checks'].values())
for source in harness_build['production_sources']:
    assert digest(ROOT / source['path']) == source['sha256'], ('Emulator production source changed', source['path'])
assert digest(HARNESS / 'tv-emulator-harness.apk') == harness_build['apk_sha256']
assert ui['totals']['tests'] >= 119 and not any(ui['totals'][k] for k in ('failures', 'errors', 'skipped'))
for name, expected in ui['source_sha256'].items():
    assert digest(ROOT / name) == expected, ('QA source changed', name)
for name, expected in ui['test_source_sha256'].items():
    assert digest(ROOT / name) == expected, ('QA test changed', name)
for name, expected in quality['source_sha256'].items():
    assert digest(HOOK / 'src/org/tv/douyin/patch' / name) == expected, ('Quality source changed', name)
for name, expected in quality.get('native_sha256', {}).items():
    assert digest(ROOT / name) == expected, ('Native source changed', name)
for name, expected in manifest['source_sha256'].items():
    assert digest(HOOK / name) == expected, ('Packaged source changed', name)
with zipfile.ZipFile(APK) as apk:
    assert sha256(apk.read('classes7.dex')).hexdigest() == manifest['helper_dex_sha256']
    refs = {n: struct.unpack_from('<I', apk.read(n), 88)[0] for n in apk.namelist()
            if n.startswith('classes') and n.endswith('.dex')}
    assert all(n <= 65536 for n in refs.values())
    abis = sorted({n.split('/')[1] for n in apk.namelist() if n.startswith('lib/') and n.endswith('.so')})
    for asset in (ROOT / 'work/carplay-tv-patch/assets/tv').iterdir():
        assert apk.read('assets/tv/' + asset.name) == asset.read_bytes()
device = HOOK / 'tv6.6-device-check.json'
report = {
    'generated_at_utc': datetime.now(timezone.utc).isoformat(),
    'version': '9.9.2002-tv.6.6', 'versionCode': 9902013, 'package': 'org.tv.douyin.carplay',
    'apk_sha256': digest(APK), 'apk_bytes': APK.stat().st_size, 'apk_native_abis': abis, 'dex_method_refs': refs,
    'native_ui': ui['totals'], 'quality_checks': quality['results'],
    'source_manifest': manifest,
    'tv_validation': json.loads(device.read_text()) if device.exists() else {'state': 'not_installed', 'installed_version_remains': 'tv6.5', 'tv6_6_runtime_tested': False},
    'emulator_transition_validation': {'build': harness_build, 'report': transition_report},
    'emulator_network_validation': network_report,
    'web2k_experiment': json.loads((NETWORK / 'evidence/web2k-runtime/05-public-referer-repeat.json').read_text()),
    'limits': 'Real Android component tests and HTTP fault matrix passed; full ARM32 app cannot run on this ARM64 AVD. TT/Exo native pipeline and TCL hardware performance remain unverified. Web 2K sample decoded in native MediaPlayer software HEVC with heavy drops; not production web-feed integration. Source metadata alone does not establish decoded resolution.'
}
(OUT / 'tv6.6-发布检查.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
shutil.copy2(QA / 'build/qa-summary.json', OUT / 'tv6.6-原生回归.json')
for source, target in [('native-desktop-chrome.png','tv6.6-整体界面-电脑预览.png'),
                       ('native-settings.png','tv6.6-操作菜单-电脑预览.png'),
                       ('native-desktop-secondary-focus.png','tv6.6-二级导航-电脑预览.png'),
                       ('native-playerbar.png','tv6.6-底栏点赞焦点-电脑预览.png'),
                       ('native-playerbar-expanded.png','tv6.6-展开设置-电脑预览.png')]:
    shutil.copy2(QA / 'build/previews' / source, OUT / target)
shutil.copy2(ROOT / 'docs/电视端交互设计.md', OUT / '电视端交互设计.md')
shutil.copytree(ROOT / 'docs/ui-reference', OUT / 'ui-reference', dirs_exist_ok=True)
files = [ROOT / 'design-qa.md'] + list((ROOT / 'docs').rglob('*')) + list((HOOK / 'src').rglob('*.java')) + list((HOOK / 'tests').rglob('*.java'))
files += [p for p in (HOOK / 'tests').rglob('*.py') if 'pycache' not in p.parts and '__pycache__' not in p.parts]
files += list((HOOK / 'tests').rglob('*.smali'))
files += list((HOOK / 'quality-review/tests').glob('*.java'))
files += [HOOK / 'quality-research/primary-fallback/PrimaryFallbackTest.java']
files += list(HOOK.glob('patch-*.py'))
files += [HOOK / n for n in ['README.md','hongguo-focus-reference.txt','tv6-native-qa-findings.txt',
    'build-offline.sh','repack-helpers.sh','rebalance-dex.py','dex-relocation.json',
    'package-deliverables.py','source-manifest-tv6.6.json']]
files += [HOOK / 'quality-research/tv6' / n for n in ['README.md','run-tests.py','test-results.txt','test-results.json']]
files += [HOOK / n for n in ['quality-research/tv6/prefetch-notes.md',
    'quality-research/tv6/tv6.3-decoder-prewarm-notes.md','visibility-audit/findings.md',
    'transition-auto-next-findings.txt','profile-comment-findings.txt']]
files += list((QA / 'src').rglob('*.java'))
files += list((HARNESS / 'src').rglob('*.java'))
files += [HARNESS / name for name in ['README.md','AndroidManifest.xml','build.py','build-report.json',
    'generate-samples.swift','start-emulator.sh','run-transition-runtime.py']]
files += list((HARNESS / 'evidence').rglob('*'))
files += list((NETWORK / 'src').rglob('*.java'))
files += [NETWORK / name for name in ['README.md','WEB-MEDIA-EXPERIMENT.md','AndroidManifest.xml',
    'build.py','build-report.json','fault-server.py','run-network-runtime.py',
    'prepare-original-transport.py','transport-source-report.json']]
files += [p for p in network_report_path.parent.rglob('*') if p.suffix in ('.json','.log','.png','.txt')]
files += list((NETWORK / 'evidence/web2k-runtime').glob('*.json'))
files += list((NETWORK / 'evidence/web2k-runtime').glob('*.png'))
probe = ROOT / 'work/carplay-tv-web-source-probe'
files += list((probe / 'src').rglob('*.java'))
files += [probe / name for name in ['README.md','AndroidManifest.xml','build.py','build-report.json']]
files += [p for p in (HOOK / 'tv6.6-audit').rglob('*') if p.is_file() and p.suffix in ('.md', '.py', '.java', '.json', '.log') and p.name != 'tv6.5-current-app.log']
files += [ROOT / 'work/reference-douyin-desktop/public-web' / name for name in ['README.md', 'logged-in-chrome-observation.json', 'anonymous-detail-baseline.json']]
files += [ROOT / 'work/reference-xianshiguang/findings.md', ROOT / 'work/reference-douyin-desktop/README.md']
# Keep the measured tv6.4 input separate from tv6.6's local verification. Per-frame
# thumbnails can be regenerated from the recordings and included analysis scripts.
captured = HOOK / 'tv6.4-device'
files += [p for p in captured.glob('*') if p.suffix in ('.mp4', '.log', '.json', '.swift', '.py')]
for analysis in ('manual-analysis', 'auto-analysis'):
    files += [p for p in (captured / analysis).glob('*') if p.is_file()]
files += [captured / '04-menu-state.png', captured / '05-settings-state.png',
          HOOK / 'tv6.4-device-check.json']
files += [HOOK / 'build-tv6.6.log', HOOK / 'quality-research/tv6/tv6.6-run.log',
          HOOK / 'signature-final.log', HOOK / 'badging-final.txt', QA / 'build/tv6.6-test.log']
files += list((QA / 'build/test-results/test').glob('TEST-*.xml'))
files += [QA / n for n in ['README.txt','run-tests.sh','write-report.py','build.gradle','settings.gradle','build/qa-summary.json'] if (QA / n).exists()]
files += list((ROOT / 'work/carplay-tv-patch/assets/tv').iterdir())
files += [OUT / 'tv6.6-发布检查.json', OUT / '抖音车机遥控整合版-说明.txt']
files += [OUT / name for name in ['tv6.3-发布检查.json','tv6.3-原生回归.json',
    'tv6.4-发布检查.json','tv6.4-原生回归.json']]
if device.exists(): files.append(device)
archive = OUT / '抖音车机遥控改造源码与检查-tv6.6.zip'
with zipfile.ZipFile(archive, 'w', zipfile.ZIP_DEFLATED) as bundle:
    for file in sorted(set(files)):
        if file.is_file(): bundle.write(file, file.relative_to(ROOT))
print(json.dumps({'apk_sha256': report['apk_sha256'], 'native_ui': ui['totals'],
                  'dex_method_refs': refs, 'source_archive': str(archive)}, ensure_ascii=False))
