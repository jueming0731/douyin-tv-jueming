#!/usr/bin/env python3
"""Keep native redirect callbacks bound to their source/request, including UI-queued delivery."""
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
path=ROOT/'work/carplay-tv-patch/smali_classes4/f/b/a/a/a/q0/e/c.smali'
text=path.read_text()

def method(signature):
    start=text.index(signature)
    end=text.index('.end method',start)+len('.end method')
    return start,end,text[start:end]

signature='.method public d(Lf/b/a/a/a/d/m/m;)V'
start,end,body=method(signature)
if '# TV_REDIRECT_SOURCE_GENERATION' not in body:
    anchor='    invoke-static {p1, v0}, Lxa/w/d/j;->f(Ljava/lang/Object;Ljava/lang/String;)V'
    if body.count(anchor)!=1:raise SystemExit('Unexpected provider model check')
    body=body.replace(anchor,anchor+'\n\n    # TV_REDIRECT_SOURCE_GENERATION\n    invoke-static {p0}, Lorg/tv/douyin/patch/NativeRequestGuard;->invalidate(Ljava/lang/Object;)V',1)
    text=text[:start]+body+text[end:]

signature='.method public c(Lxa/w/c/l;Lxa/w/c/a;)V'
start,end,body=method(signature)
if '# TV_REDIRECT_REQUEST_GENERATION' not in body:
    anchor='    invoke-static {p2, v0}, Lxa/w/d/j;->f(Ljava/lang/Object;Ljava/lang/String;)V'
    if body.count(anchor)!=1 or body.count('    .locals 4')!=1:raise SystemExit('Unexpected provider callback layout')
    body=body.replace('    .locals 4','    .locals 5',1)
    hook='''

    # TV_REDIRECT_REQUEST_GENERATION
    invoke-static {p0, p1, p2}, Lorg/tv/douyin/patch/NativeRequestGuard;->callbacks(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)[Ljava/lang/Object;
    move-result-object v4
    const/4 v0, 0x0
    aget-object p1, v4, v0
    check-cast p1, Lxa/w/c/l;
    const/4 v0, 0x1
    aget-object p2, v4, v0
    check-cast p2, Lxa/w/c/a;
'''
    body=body.replace(anchor,anchor+hook,1)
    text=text[:start]+body+text[end:]
path.write_text(text)
print('Native redirect source/request generation hooks applied or already present')
