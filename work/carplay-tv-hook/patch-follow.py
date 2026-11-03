#!/usr/bin/env python3
"""Stage native Follow skylight collapse; retain native data/listeners/ViewModel. No device operations."""
from pathlib import Path
import argparse
import hashlib
import json
import re

parser = argparse.ArgumentParser()
parser.add_argument('--root', type=Path, default=Path('work/carplay-tv-patch'))
parser.add_argument('--out', type=Path, default=Path('work/carplay-tv-hook/follow-smali'))
args = parser.parse_args()
relative = Path('smali_classes4/f/b/a/a/a/d/i/f.smali')
before = (args.root / relative).read_text()
assert '.source "FollowFeedSkylightComponent.kt"' in before
after = before
marker = '# TV_FOLLOW_SKYLIGHT_COLLAPSE'
if marker not in after:
    match = re.search(r'^\.method public final p\(Z\)V\n.*?^\.end method', after, re.M | re.S)
    if not match:
        raise RuntimeError('Native skylight expansion method not found')
    method = match.group()
    tail_start = method.index('    :cond_2\n    iput-boolean p1, p0, Lf/b/a/a/a/d/i/f;->I:Z')
    # Native false state and native ViewModel postValue stay byte-for-byte. The old 141dp
    # expand/collapse animation must never run behind an invisible rail: it crops the video.
    replacement = '''.method public final p(Z)V
    .locals 7

    # TV_FOLLOW_SKYLIGHT_COLLAPSE
    const/4 p1, 0x0
    iget-object v0, p0, Lf/b/a/a/a/d/i/f;->n:Landroid/view/ViewGroup;
    if-eqz v0, :tv_follow_content
    const/4 v1, 0x4
    invoke-virtual {v0, v1}, Landroid/view/ViewGroup;->setVisibility(I)V

    :tv_follow_content
    iget-object v0, p0, Lf/b/a/a/a/d/i/f;->p:Landroid/view/ViewGroup;
    if-eqz v0, :tv_follow_touch
    invoke-virtual {v0}, Landroid/view/ViewGroup;->animate()Landroid/view/ViewPropertyAnimator;
    move-result-object v1
    invoke-virtual {v1}, Landroid/view/ViewPropertyAnimator;->cancel()V
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Landroid/view/ViewGroup;->setTranslationY(F)V

    :tv_follow_touch
    iget-object v0, p0, Lf/b/a/a/a/d/i/f;->m:Lcom/ss/android/ugc/aweme/feed/ui/LiveSkyLightTouchEventFrameLayout;
    if-eqz v0, :cond_2
    invoke-virtual {v0, p1}, Lcom/ss/android/ugc/aweme/feed/ui/LiveSkyLightTouchEventFrameLayout;->setSkyLightAnimating(Z)V
    invoke-virtual {v0, p1}, Lcom/ss/android/ugc/aweme/feed/ui/LiveSkyLightTouchEventFrameLayout;->setNeedIntercept(Z)V

'''+method[tail_start:]
    assert '0x8d' not in replacement and '->translationY(F)' not in replacement
    after = after[:match.start()] + replacement + after[match.end():]
    entrance = '.method public final q(Z)V\n    .locals 3\n'
    if after.count(entrance) != 1:
        raise RuntimeError('Native collapsed-entrance method changed')
    after = after.replace(entrance, entrance+'\n    # TV_FOLLOW_SKYLIGHT_ENTRANCE\n    const/4 p1, 0x0\n', 1)
    # Hide before the first room response, while preserving layout/binding for the remote list.
    initial = '''    .line 18
    :cond_7
    iget-object p1, p0, Lf/b/a/a/a/d/i/f;->t:Lcom/ss/android/ugc/aweme/feed/follow/presenter/FollowLiveSkylightPresenter;'''
    if after.count(initial) != 1:
        raise RuntimeError('Native first-request lifecycle changed')
    after = after.replace(initial, '''    .line 18
    :cond_7
    # TV_FOLLOW_SKYLIGHT_INITIAL
    invoke-virtual {p0}, Lf/b/a/a/a/d/i/f;->o()V
    iget-object p1, p0, Lf/b/a/a/a/d/i/f;->t:Lcom/ss/android/ugc/aweme/feed/follow/presenter/FollowLiveSkylightPresenter;''', 1)
else:
    assert '# TV_FOLLOW_SKYLIGHT_ENTRANCE' in after and '# TV_FOLLOW_SKYLIGHT_INITIAL' in after

# Reapply explicitly-entered TV content mode synchronously if a native refresh collapses the rail.
# This does nothing in default fullscreen; the native I/interception/ViewModel remain false.
for signature in ['.method public final p(Z)V', '.method public final o()V']:
    match = re.search(r'^'+re.escape(signature)+r'\n.*?^\.end method', after, re.M | re.S)
    if not match:
        raise RuntimeError('Native collapse lifecycle changed: '+signature)
    method = match.group()
    if '# TV_FOLLOW_CONTENT_RESTORE' not in method:
        if method.count('    return-void') != 1:
            raise RuntimeError('Unexpected native collapse exits: '+signature)
        method = method.replace('    return-void', '''    # TV_FOLLOW_CONTENT_RESTORE
    invoke-static {p0}, Lorg/tv/douyin/patch/FollowContent;->onNativeCollapsed(Ljava/lang/Object;)V
    return-void''', 1)
        after = after[:match.start()]+method+after[match.end():]

dest = args.out / relative
dest.parent.mkdir(parents=True, exist_ok=True)
dest.write_text(after)
manifest = [{'path': str(relative), 'before_sha256': hashlib.sha256(before.encode()).hexdigest(),
             'after_sha256': hashlib.sha256(after.encode()).hexdigest(), 'changed': before != after,
             'scope': 'Native Follow skylight collapsed state/geometry only; original rooms, click listeners, and false ViewModel path retained'}]
(args.out / 'manifest.json').write_text(json.dumps(manifest, indent=2)+'\n')
print(json.dumps(manifest, indent=2))
