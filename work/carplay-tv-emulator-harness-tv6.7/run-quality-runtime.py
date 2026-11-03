#!/usr/bin/env python3
"""D-pad checks of production PlayerBar at 1920x1080; local media/quality action fixture."""
from pathlib import Path
import subprocess,json,hashlib,time,re,xml.etree.ElementTree as ET
home=Path(__file__).resolve().parent;root=home.parents[1];out=home/'evidence/quality-runtime-final';out.mkdir(exist_ok=False)
adb=root/'work/android-sdk/platform-tools/adb';checks={}
def call(*args,ok=True):
 p=subprocess.run([str(adb),'-s','emulator-5554',*map(str,args)],capture_output=True,timeout=35)
 if ok and p.returncode:raise RuntimeError(p.stderr.decode(errors='replace'))
 return p.stdout

def key(code):call('shell','input','keyevent',code)
def command(c):call('shell','am','start','-n','org.tv.douyin.harness/.HarnessActivity','--es','command',c)
def snapshot(name):
 call('logcat','-c');command('snapshot');time.sleep(.2)
 logs=call('logcat','-d','-s','TVHarness:I','*:S').decode(errors='replace')
 line=[l for l in logs.splitlines() if 'audit_state snapshot ' in l][-1]
 (out/(name+'.txt')).write_text(line+'\n');(out/(name+'.png')).write_bytes(call('exec-out','screencap','-p'));return line

def open_quality():key(82);key(22);key(22);key(22);key(22);key(22);key(23)
try:
 env={k:call('shell',*v).decode().strip() for k,v in {'qemu':['getprop','ro.kernel.qemu'],'size':['wm','size'],'density':['wm','density']}.items()}
 assert env['qemu']=='1';checks['1080p_240dpi']='1920x1080' in env['size'] and '240' in env['density']
 call('uninstall','org.tv.douyin.harness',ok=False);call('install',home/'tv-emulator-harness.apk')
 path=call('shell','pm','path','org.tv.douyin.harness').decode().strip().split('package:',1)[1]
 build=json.loads((home/'build-report.json').read_text());checks['installed_hash']=hashlib.sha256(call('exec-out','cat',path)).hexdigest()==build['apk_sha256']
 call('logcat','-c');command('texture');deadline=time.monotonic()+20
 while time.monotonic()<deadline:
  if b'cover_reveal' in call('logcat','-d','-s','TVHarness:I','*:S'):break
  time.sleep(.2)
 else:raise RuntimeError('fixture first frame not ready')
 open_quality();s=snapshot('01-quality-row')
 checks['opens_at_current_1080']='focus=1080P expanded=true' in s
 geometry=json.loads(call('exec-out','run-as','org.tv.douyin.harness','cat','files/quality-layout.json'))
 (out/'quality-layout.json').write_text(json.dumps(geometry,ensure_ascii=False,indent=2)+'\n')
 row=[(v['label'],v['bounds']) for v in geometry];row.sort(key=lambda t:t[1][0])
 checks['descending_five_choices']=[n for n,b in row]==['最高可用','2K','1080P','720P','自动']
 checks['unclipped_nonoverlapping']=all(v['visible'] for v in geometry) and all(0<=b[0]<b[2]<=1920 and 0<=b[1]<b[3]<=1080 for n,b in row) and all(a[1][2]<=b[1][0] for a,b in zip(row,row[1:]))
 key(21);s=snapshot('02-qhd-focus');checks['arrow_does_not_apply']='quality=1080 focus=2K expanded=true' in s
 key(23);s=snapshot('03-qhd-applied');checks['confirm_applies_and_closes']='quality=1440 ' in s and 'bar=false' in s
 open_quality();s=snapshot('04-qhd-anchor');checks['reopen_at_2k']='quality=1440 focus=2K expanded=true' in s
 key(21);key(4);s=snapshot('05-cancel-keeps-qhd');checks['cancel_keeps_quality']='quality=1440 ' in s and 'bar=false' in s
 open_quality();key(21);key(23);s=snapshot('06-max-applied');checks['highest_remains_unbounded']='quality=2147483647 ' in s and 'bar=false' in s
 report={'completed':True,'all_passed':all(checks.values()),'checks':checks,'environment':env,'build':build,'scope':'Production PlayerBar on real emulator with local 1080p media and quality action fixture; not actual 2K/4K decoding or full ARM32 application'}
 (out/'report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n');print(json.dumps({'all_passed':report['all_passed'],'checks':checks},ensure_ascii=False));assert report['all_passed']
finally:call('shell','am','force-stop','org.tv.douyin.harness',ok=False)
