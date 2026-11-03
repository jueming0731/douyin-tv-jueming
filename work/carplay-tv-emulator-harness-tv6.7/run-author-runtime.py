#!/usr/bin/env python3
"""Real Android remote/back-stack exercise using production AuthorContent/ModalNavigation and local native fixtures."""
from pathlib import Path
import subprocess,time,json,hashlib
home=Path(__file__).resolve().parent;root=home.parents[1];out=home/'evidence/author-runtime';out.mkdir(exist_ok=False);adb=root/'work/android-sdk/platform-tools/adb';checks={}
def call(*args):return subprocess.check_output([str(adb),'-s','emulator-5554',*map(str,args)],timeout=20)
def key(k):call('shell','input','keyevent',k)
def logs():return call('logcat','-d','-s','TVHarness:I','*:S').decode(errors='replace')
def wait(fragment,timeout=15):
 end=time.monotonic()+timeout
 while time.monotonic()<end:
  text=logs()
  if fragment in text:return text
  time.sleep(.15)
 raise RuntimeError('missing expected marker: '+fragment)
def command(c):call('shell','am','start','-n','org.tv.douyin.harness/.HarnessActivity','--es','command',c)
def screen(n): (out/(n+'.png')).write_bytes(call('exec-out','screencap','-p'))
try:
 assert call('shell','getprop','ro.kernel.qemu').strip()==b'1'
 call('logcat','-c');command('texture');wait('cover_reveal');key(82)
 for _ in range(3):key(22)
 key(23);wait('author_fixture_focus=作品 0');screen('01-author-list')
 checks['author_entry_opens_list']='author_fixture_open=' not in logs()
 key(22);key(23);wait('author_fixture_open=1');time.sleep(.2);screen('02-author-work')
 checks['confirmation_opens_selected_work']=logs().count('author_fixture_open=1')==1
 key(4);wait('author_fixture_focus=作品 1');screen('03-return-to-selected-work')
 checks['back_restores_selected_work']=True
 for _ in range(8):key(20)
 screen('04-grid-scrolled');call('shell','uiautomator','dump','/sdcard/author-grid.xml');xml=call('exec-out','cat','/sdcard/author-grid.xml');(out/'grid.xml').write_bytes(xml)
 checks['arrows_scroll_past_first_page']=b'text="\xe4\xbd\x9c\xe5\x93\x81 0"' not in xml
 key(4);time.sleep(.3)
 top=call('shell','dumpsys','activity','activities').decode(errors='replace')
 checks['back_from_author_returns_to_original_video']=any('mResumedActivity' in line and 'org.tv.douyin.harness/.HarnessActivity' in line for line in top.splitlines())
 build=json.loads((home/'build-report.json').read_text());path=call('shell','pm','path','org.tv.douyin.harness').decode().strip().split('package:',1)[1]
 checks['installed_hash_matches_build']=hashlib.sha256(call('exec-out','cat',path)).hexdigest()==build['apk_sha256']
 report={'completed':True,'all_passed':all(checks.values()),'checks':checks,'build':build,'scope':'Real Android navigation using production AuthorContent/ModalNavigation; native author/list/detail are local fixtures, not Douyin account/API or full ARM32 app'}
 (out/'report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n');(out/'runtime.log').write_text(logs());print(json.dumps(checks,ensure_ascii=False));assert report['all_passed']
finally:call('shell','am','force-stop','org.tv.douyin.harness')
