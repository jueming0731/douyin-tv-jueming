#!/usr/bin/env python3
"""Targeted tv6.7 component regression; every adb call targets emulator-5554 only."""
from pathlib import Path
import hashlib,json,re,shutil,subprocess,sys,time

home=Path(__file__).resolve().parent
workspace=home.parents[1]
adb=workspace/'work/android-sdk/platform-tools/adb'
out=home/'evidence'/'transition-runtime'
out.mkdir(exist_ok=False)
transcript=[]
checks={}
completed=False
def call(*args,required=True,timeout=15):
    result=subprocess.run([str(adb),'-s','emulator-5554',*args],capture_output=True,timeout=timeout)
    transcript.append({'args':list(args),'returncode':result.returncode,'stdout':result.stdout.decode(errors='replace') if args[0]!='exec-out' else '<binary>','stderr':result.stderr.decode(errors='replace')})
    if required and result.returncode:raise RuntimeError(str(transcript[-1]))
    return result.stdout
def logs():return call('logcat','-d','-s','TVHarness:I','CarplayTV:I','AndroidRuntime:E','*:S').decode(errors='replace')
def command(value):
    before=len(logs())
    call('shell','am','start','-n','org.tv.douyin.harness/.HarnessActivity','--es','command',value)
    return before
def wait(fragment,start=0,timeout=12):
    deadline=time.monotonic()+timeout
    while time.monotonic()<deadline:
        text=logs()[start:]
        if fragment in text:return text
        time.sleep(.15)
    raise RuntimeError('Timed out waiting for '+fragment+'\n'+logs()[start:])
def snapshot(name):
    start=command('snapshot');text=wait('audit_state snapshot',start)
    state=[line for line in text.splitlines() if 'audit_state snapshot' in line][-1]
    (out/(name+'.png')).write_bytes(call('exec-out','screencap','-p'))
    (out/(name+'.txt')).write_text(state+'\n')
    return state
def key(code):call('shell','input','keyevent',str(code))
try:
    deadline=time.monotonic()+40
    while time.monotonic()<deadline:
        if call('shell','getprop','sys.boot_completed',required=False).strip()==b'1':break
        time.sleep(.5)
    else:raise RuntimeError('Local emulator boot timeout')
    environment={k:call('shell',*args).decode().strip() for k,args in {
        'qemu':['getprop','ro.kernel.qemu'],'abi':['getprop','ro.product.cpu.abi'],
        'size':['wm','size'],'density':['wm','density']}.items()}
    if environment['qemu']!='1':raise RuntimeError('Refusing non-emulator target')
    checks['emulator_1080p_240dpi']=('1920x1080' in environment['size'] and '240' in environment['density'])
    (out/'environment.json').write_text(json.dumps(environment,indent=2)+'\n')
    call('uninstall','org.tv.douyin.harness',required=False)
    call('install',str(home/'tv-emulator-harness.apk'))
    installed_path=call('shell','pm','path','org.tv.douyin.harness').decode().strip().removeprefix('package:')
    installed_hash=hashlib.sha256(call('exec-out','cat',installed_path)).hexdigest()
    local_hash=hashlib.sha256((home/'tv-emulator-harness.apk').read_bytes()).hexdigest()
    checks['installed_apk_matches_build']=installed_hash==local_hash
    (out/'installation.json').write_text(json.dumps({'local_sha256':local_hash,'installed_sha256':installed_hash,'device':'emulator-5554','path':installed_path},indent=2)+'\n')
    shutil.copyfile(home/'build-report.json',out/'compiled-build-report.json')
    call('logcat','-c')
    start=command('texture');wait('cover_reveal',start)
    snapshot('01-initial-texture')

    start=command('block-first-frame');wait('barrier_blocked',start)
    # This pause belongs only to the test stimulus: the production barrier has no fixed timer.
    time.sleep(.45)
    blocked=snapshot('02-native-predraw-canceled')
    checks['canceled_predraws_never_count_as_draws']=all(x in blocked for x in ['draw_blocked=true','accepted_since_first=0','cover=0']) and 'cover_reveal' not in logs()[start:]
    reveal=wait('cover_reveal',command('unblock-draw'))
    draws=int(re.search(r'cover_reveal .*accepted_draws=(\d+)',reveal).group(1))
    checks['unblock_requires_accepted_draws']=draws>=2
    checks['unblocked_cover_finishes']=('cover=8' in snapshot('03-unblocked-draws-revealed'))

    start=command('replace-output-first-frame');wait('output_replaced same_view=true',start)
    time.sleep(.25)
    replaced=snapshot('04-same-texture-view-replaced-surface')
    checks['replaced_surface_keeps_cover_until_its_first_frame']=('cover=0' in replaced and 'output_valid=true' in replaced and 'cover_reveal' not in logs()[start:])
    wait('cover_reveal',command('recover-output'))
    checks['replacement_output_recovers']=('cover=8' in snapshot('05-replacement-output-revealed'))

    wait('cover_reveal',command('surface'))
    start=command('destroy-surface-first-frame');wait('surface_destroyed SurfaceView',start)
    time.sleep(.25)
    destroyed=snapshot('06-same-surface-view-destroyed-output')
    checks['destroyed_surface_keeps_cover']=('cover=0' in destroyed and 'output_valid=false' in destroyed and 'cover_reveal' not in logs()[start:])
    wait('cover_reveal',command('recover-output'))
    checks['same_surface_view_recovers']=('cover=8' in snapshot('07-same-surface-view-recovered'))

    key(4);time.sleep(.3);snapshot('08-nav-open')
    key(4);time.sleep(.3);nav=snapshot('09-nav-restored')
    command('comments');time.sleep(.4);snapshot('10-comments-open')
    key(4);time.sleep(.4);comments=snapshot('11-comments-restored')
    checks['navigation_and_comments_restore_viewport']=all(all(marker in s for marker in ['scene_scale=1.0,1.0','scene_translation=0.0,0.0','social_scale=0.6,0.6','comments=false nav=false','cover=8']) for s in [nav,comments])
    checks['surface_buffer_confirmed_before_reveal']='transition action=buffer_ready' in logs()
    wait('cover_reveal',command('texture'))
    wait('cover_reveal',command('stale-zoom-next'))
    zoom=snapshot('12-recycled-zoom-cleared')
    checks['recycled_zoom_cleared']='video_scale=1.0,1.0' in zoom and 'video_rotation=0.0' in zoom
    wait('cover_reveal',command('next'))
    aspect=snapshot('13-next-aspect-fits')
    checks['next_video_uses_fresh_aspect']='video_scale=1.0,1.0' in aspect and ('video_size=1920x1080' in aspect or 'video_size=607x1080' in aspect)
    key(3);time.sleep(.4)
    call('shell','am','start','-n','org.tv.douyin.harness/.HarnessActivity');time.sleep(.6)
    snapshot('12-surface-after-background')
    call('shell','am','force-stop','org.tv.douyin.harness')
    completed=True
finally:
    log=logs()
    (out/'runtime.log').write_text(log)
    (out/'transcript.json').write_text(json.dumps(transcript,indent=2)+'\n')
    checks['no_captured_fatal_or_media_errors']=not re.search(r'FATAL EXCEPTION|ANR in |MEDIA_ERROR|PREPARE_ERROR',log)
    (out/'checks.json').write_text(json.dumps({'checks':checks,'all_passed':completed and len(checks)==14 and all(checks.values()),'completed':completed,'error':str(sys.exc_info()[1]) if sys.exc_info()[1] else None,'scope':'Real Android component harness, not original ARM32 car APK or TCL compositor/performance proof'},indent=2)+'\n')
    (out/'artifacts.json').write_text(json.dumps([{'file':p.name,'sha256':hashlib.sha256(p.read_bytes()).hexdigest()} for p in sorted(out.iterdir()) if p.is_file()],indent=2)+'\n')
print(json.dumps(checks,indent=2))
if not all(checks.values()):raise SystemExit(1)
