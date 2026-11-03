#!/usr/bin/env python3
"""Stage UI-only quality selection and decoded-size hooks; never connects to a device.

Writes modified smali copies under quality-smali/. The caller can review and copy
these into the decoded APK tree. --apply is deliberately not supported here.
"""
from pathlib import Path
import argparse,re,json,hashlib
parser=argparse.ArgumentParser();parser.add_argument('--root',type=Path,default=Path('work/carplay-tv-patch'));parser.add_argument('--out',type=Path,default=Path('work/carplay-tv-hook/quality-smali'));args=parser.parse_args()
changes=[]
def stage(path,edit):
    source=args.root/path
    before=source.read_text();after=edit(before)
    dest=args.out/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(after)
    changes.append({'path':str(path),'before_sha256':hashlib.sha256(before.encode()).hexdigest(),'after_sha256':hashlib.sha256(after.encode()).hexdigest(),'changed':before!=after})
def inject(text,signature,code):
    pattern=re.compile(r'(?P<header>^\.method '+re.escape(signature)+r'\n\s*\.locals \d+\n)',re.M)
    m=pattern.search(text)
    if not m:raise RuntimeError('Method not found: '+signature)
    end=text.index('.end method',m.end());body=text[m.end():end]
    if '# TV_QUALITY_POLICY' in body:return text
    return text[:m.end()]+'\n    # TV_QUALITY_POLICY\n'+code+'\n'+text[m.end():]
base=Path('smali_classes4')
util=base/'f/b/a/a/a/g0/a/k/c$a.smali'
code='''    invoke-static {p0}, Lorg/tv/douyin/patch/QualityPolicy;->selectAddress(Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v0
    if-eqz v0, :tv_quality_original
    check-cast v0, Lf/b/a/a/a/d/m/m;
    return-object v0
    :tv_quality_original'''
stage(util,lambda s:inject(s,'public static final v1(Lf/b/a/a/a/d/m/l;)Lf/b/a/a/a/d/m/m;',code))
for name in ['f','h']:
    path=base/f'f/b/a/a/a/q0/h/{name}.smali'
    def edit(s):
        s=inject(s,'public f(Lf/b/a/a/a/q0/e/v1;)V','    invoke-static {p0}, Lorg/tv/douyin/patch/QualityPolicy;->onPlaybackStartedFrom(Ljava/lang/Object;)V')
        if re.search(r'^\.method public b\(Lf/b/a/a/a/q0/e/u1;\)V',s,re.M):
            s=inject(s,'public b(Lf/b/a/a/a/q0/e/u1;)V','    invoke-static {p0}, Lorg/tv/douyin/patch/QualityPolicy;->onPlaybackStartedFrom(Ljava/lang/Object;)V')
        return s.replace('invoke-static {}, Lorg/tv/douyin/patch/QualityPolicy;->onPlaybackStarted()V','invoke-static {p0}, Lorg/tv/douyin/patch/QualityPolicy;->onPlaybackStartedFrom(Ljava/lang/Object;)V')
    stage(path,edit)
path=base/'f/b/a/a/a/q0/h/f$d.smali'
def exo(s):
    s=inject(s,'public synthetic onVideoSizeChanged(IIIF)V','    invoke-static/range {p0 .. p4}, Lorg/tv/douyin/patch/QualityPolicy;->onDecodedFrom(Ljava/lang/Object;IIIF)V')
    return inject(s,'public synthetic onVideoSizeChanged(Lcom/google/android/exoplayer2/video/VideoSize;)V','    invoke-static {p0, p1}, Lorg/tv/douyin/patch/QualityPolicy;->onDecodedObjectFrom(Ljava/lang/Object;Ljava/lang/Object;)V')
stage(path,exo)
path=base/'f/b/a/a/a/q0/h/i.smali'
stage(path,lambda s:inject(s,'public synthetic onVideoSizeChanged(Lcom/ss/ttvideoengine/TTVideoEngine;II)V','    invoke-static {p0, p2, p3}, Lorg/tv/douyin/patch/QualityPolicy;->onDecodedFrom(Ljava/lang/Object;II)V'))
args.out.mkdir(parents=True,exist_ok=True);(args.out/'manifest.json').write_text(json.dumps(changes,indent=2));print(json.dumps(changes,indent=2))
