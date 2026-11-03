#!/usr/bin/env python3
"""Idempotent exact hooks; original playback body, URL logic, and restrictions remain intact."""
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
base=ROOT/'work/carplay-tv-patch/smali_classes4'
def entry(path,signature,locals_count,marker,code):
 text=path.read_text(); start=text.index(signature);end=text.index('.end method',start);body=text[start:end]
 if marker in body:return
 anchor=signature+'\n    .locals '+str(locals_count)+'\n'
 if not body.startswith(anchor):raise RuntimeError('unexpected native method layout: '+str(path))
 body=body.replace(anchor,anchor+'\n    # '+marker+'\n'+code+'\n',1);path.write_text(text[:start]+body+text[end:])
p=base/'f/b/a/a/a/q0/e/o.smali'
entry(p,'.method public final w(Lcom/ss/android/ugc/aweme/feed/model/Aweme;ILjava/lang/String;F)V',6,'TV_PREPLAY_GATE', '''    invoke-static/range {p0 .. p4}, Lorg/tv/douyin/patch/MediaSourceResolver;->beforePlay(Ljava/lang/Object;Ljava/lang/Object;ILjava/lang/String;F)Z
    move-result v0
    if-eqz v0, :tv_preplay_native
    return-void
    :tv_preplay_native''')
entry(p,'.method public final z(ZLjava/lang/String;Ljava/lang/String;)V',3,'TV_PENDING_STOP', '''    invoke-static {p2, p3}, Lorg/tv/douyin/patch/MediaSourceResolver;->onNativeStop(Ljava/lang/String;Ljava/lang/String;)V''')
entry(base/'com/ss/android/ugc/aweme/carplay/autoplay/AutoPlayManager.smali','.method public static final h(Ljava/lang/String;)Z',2,'TV_INTERACTION_AUTONEXT', '''    invoke-static {}, Lorg/tv/douyin/patch/AutoAdvance;->isInteractionBlocked()Z
    move-result v0
    if-eqz v0, :tv_native_autonext
    const/4 v0, 0x0
    return v0
    :tv_native_autonext''')
print('Native preplay, matching-stop and transient auto-next hooks applied or already present')

# Source owner is supplied by each original decoder listener; no synthetic resolution is reported.
path=base/'f/b/a/a/a/q0/h/f$d.smali';text=path.read_text()
text=text.replace('invoke-static/range {p1 .. p4}, Lorg/tv/douyin/patch/QualityPolicy;->onDecoded(IIIF)V','invoke-static/range {p0 .. p4}, Lorg/tv/douyin/patch/QualityPolicy;->onDecodedFrom(Ljava/lang/Object;IIIF)V')
text=text.replace('invoke-static {p1}, Lorg/tv/douyin/patch/QualityPolicy;->onDecodedObject(Ljava/lang/Object;)V','invoke-static {p0, p1}, Lorg/tv/douyin/patch/QualityPolicy;->onDecodedObjectFrom(Ljava/lang/Object;Ljava/lang/Object;)V');path.write_text(text)
path=base/'f/b/a/a/a/q0/h/i.smali';text=path.read_text();text=text.replace('invoke-static {p2, p3}, Lorg/tv/douyin/patch/QualityPolicy;->onDecoded(II)V','invoke-static {p0, p2, p3}, Lorg/tv/douyin/patch/QualityPolicy;->onDecodedFrom(Ljava/lang/Object;II)V');path.write_text(text)

# AsyncPlayer owns the Exo/TT inner player. Bind the actual prepare owner and a genuine render event,
# not a video-size notification (which may arrive early or be deduplicated for equal dimensions).
for name in ('f','h'):
 path=base/f'f/b/a/a/a/q0/h/{name}.smali';text=path.read_text()
 text=text.replace('invoke-static {}, Lorg/tv/douyin/patch/QualityPolicy;->onPlaybackStarted()V','invoke-static {p0}, Lorg/tv/douyin/patch/QualityPolicy;->onPlaybackStartedFrom(Ljava/lang/Object;)V');path.write_text(text)
entry(base/'f/b/a/a/a/q0/h/f$d.smali','.method public onRenderedFirstFrame()V',4,'TV_RENDERED_FRAME',
 '    invoke-static {p0}, Lorg/tv/douyin/patch/QualityPolicy;->onFirstFrameFrom(Ljava/lang/Object;)V')
entry(base/'f/b/a/a/a/q0/h/i.smali','.method public onRenderStart(Lcom/ss/ttvideoengine/TTVideoEngine;)V',3,'TV_RENDERED_FRAME',
 '    invoke-static {p0}, Lorg/tv/douyin/patch/QualityPolicy;->onFirstFrameFrom(Ljava/lang/Object;)V')
