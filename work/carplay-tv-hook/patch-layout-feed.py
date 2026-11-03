#!/usr/bin/env python3
"""Apply audited UI geometry/feed hooks to the existing decoded personal APK copy. No device operations."""
from pathlib import Path
import re
import sys
root = Path(sys.argv[1] if len(sys.argv) > 1 else 'work/carplay-tv-patch')
def find(relative):
    matches = list(root.glob('smali*/' + relative))
    if len(matches) != 1:
        raise SystemExit(f'Expected one {relative}, got {len(matches)}')
    return matches[0]

p = find('com/ss/android/ugc/aweme/feed/adapter/VideoControlViewHolder.smali')
s = p.read_text()
replacement = '''.method public X(Landroid/view/View;II)V
    .locals 0
    invoke-static {p1, p2, p3}, Lorg/tv/douyin/patch/PlaybackLayout;->resize(Landroid/view/View;II)V
    return-void
.end method'''
s, n = re.subn(r'\.method public X\(Landroid/view/View;II\)V\n.*?\.end method', replacement, s, flags=re.S)
if n != 1: raise SystemExit(f'Expected one resize method, got {n}')
p.write_text(s)

p = find('com/ss/android/ugc/aweme/feed/api/FeedApi.smali')
s = p.read_text()
signature = '.method public static c(IJJILjava/lang/Integer;Ljava/lang/String;I)Lf/b/a/a/a/d/m/i;'
original = signature.replace(' c(', ' tvOriginalC(')
if original not in s:
    if s.count(signature) != 1: raise SystemExit('Unexpected FeedApi.c signature count')
    s = s.replace(signature, original, 1)
    start = s.index(original)
    end = s.index('.end method', start)
    method = s[start:end]
    old = '''    sget-object v1, Lf/b/a/a/a/d/k/b;->e:Lf/b/a/a/a/d/k/b;

    invoke-virtual {v1}, Lf/b/a/a/a/d/k/b;->c()Z

    move-result v1'''
    new = '''    invoke-static {}, Lorg/tv/douyin/patch/FeedModes;->requestLandscape()I

    move-result v1'''
    if method.count(old) != 1: raise SystemExit('Expected one recommendation orientation argument')
    method = method.replace(old, new, 1)
    s = s[:start] + method + s[end:]
    s += '''
.method public static c(IJJILjava/lang/Integer;Ljava/lang/String;I)Lf/b/a/a/a/d/m/i;
    .locals 1
    invoke-static/range {p0 .. p8}, Lorg/tv/douyin/patch/FeedModes;->fetch(IJJILjava/lang/Integer;Ljava/lang/String;I)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Lf/b/a/a/a/d/m/i;
    return-object v0
.end method
'''
p.write_text(s)
p = find('f/b/a/a/a/d/k/b.smali')
s = p.read_text()
if 'FeedModes;->onOriginalModeChanged(Z)V' not in s:
    signature = '.method public final e(Z)V\n    .locals 2'
    if s.count(signature) != 1: raise SystemExit('Unexpected original mode setter')
    s = s.replace(signature, signature + '\n\n    invoke-static {p1}, Lorg/tv/douyin/patch/FeedModes;->onOriginalModeChanged(Z)V', 1)
p.write_text(s)
print('Prepared current-parent geometry, synchronized original settings and bounded feed mode hooks')
