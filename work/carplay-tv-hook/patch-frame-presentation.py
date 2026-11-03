#!/usr/bin/env python3
"""Idempotent hooks for texture latch and current decoded geometry; no device access."""
from pathlib import Path
import argparse
root=Path(__file__).resolve().parents[1]/'carplay-tv-patch/smali_classes4'
def patched(path):
 s=path.read_text()
 if path.name=='g.smali':
  a=s.index('.method public onSurfaceTextureUpdated');b=s.index('.end method',a);m=s[a:b]
  needle='    iget-object v0, v0, Lcom/ss/android/ugc/aweme/feed/widget/KeepSurfaceTextureView;->m:'
  assert needle in m
  if 'TV_TEXTURE_BUFFER_READY' not in m:m=m.replace(needle,'    # TV_TEXTURE_BUFFER_READY\n    invoke-static {v0}, Lorg/tv/douyin/patch/TransitionPolicy;->onTextureUpdated(Landroid/view/View;)V\n\n'+needle)
  assert m.count('onTextureUpdated(Landroid/view/View;)V')==1 and m.count('->onSurfaceTextureUpdated(Landroid/graphics/SurfaceTexture;)V')==1
  s=s[:a]+m+s[b:]
 else:
  needle='    invoke-static {p1}, Lorg/tv/douyin/patch/TransitionPolicy;->hideCover(Landroid/view/View;)V'
  assert s.count(needle)==1
  if 'TV_ACTUAL_FRAME_GEOMETRY' not in s:s=s.replace(needle,'    # TV_ACTUAL_FRAME_GEOMETRY\n    invoke-static {p0}, Lorg/tv/douyin/patch/QualityPolicy;->fitRenderedSurface(Ljava/lang/Object;)V\n\n'+needle)
  assert s.count('->fitRenderedSurface(Ljava/lang/Object;)V')==1
 return s
parser=argparse.ArgumentParser();parser.add_argument('--check',action='store_true');args=parser.parse_args()
for name in ['f/b/a/a/a/d/s/g.smali','com/ss/android/ugc/aweme/feed/adapter/VideoViewHolder.smali']:
 p=root/name;new=patched(p)
 if args.check:assert new==p.read_text(),name
 else:p.write_text(new)
print('Frame hooks preserved native forwarding and are idempotent')
