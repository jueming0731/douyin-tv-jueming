#!/usr/bin/env python3
"""Bounded same-representation retries; ordinary transport failure is not a private-work verdict."""
from pathlib import Path

root=Path(__file__).resolve().parents[2]
base=root/'work/carplay-tv-patch/smali_classes4/f/b/a/a/a/q0/e'
provider=base/'c.smali';text=provider.read_text()
old='    invoke-static {p0}, Lorg/tv/douyin/patch/NativeRequestGuard;->invalidate(Ljava/lang/Object;)V'
new='    invoke-static {p0, p1}, Lorg/tv/douyin/patch/NativeRequestGuard;->installSource(Ljava/lang/Object;Ljava/lang/Object;)V'
if old in text:
 assert text.count(old)==1
 text=text.replace(old,new)
else:assert text.count(new)==1
if '# TV_SAME_REPRESENTATION_ALTERNATE' not in text:
 anchor='    check-cast p2, Lxa/w/c/a;'
 assert text.count(anchor)==1
 hook='''

    # TV_SAME_REPRESENTATION_ALTERNATE
    invoke-static {p0, p1}, Lorg/tv/douyin/patch/NativeRequestGuard;->tryAlternate(Ljava/lang/Object;Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :tv_original_redirect
    return-void
    :tv_original_redirect
'''
 text=text.replace(anchor,anchor+hook,1)
if '# TV_ISSUED_PRIMARY_URL' not in text:
 start=text.index('.method public f()Ljava/lang/String;');end=text.index('.end method',start)
 body=text[start:end]
 body=body.replace('    .locals 1','    .locals 2',1)
 anchor='    invoke-static {v0}, Lf/b/a/a/a/q0/e/c;->n(Ljava/lang/String;)Ljava/lang/String;'
 assert body.count(anchor)==1
 body=body.replace(anchor,'''    # TV_ISSUED_PRIMARY_URL
    invoke-static {p0, v0}, Lorg/tv/douyin/patch/NativeRequestGuard;->preserveSourceUrl(Ljava/lang/Object;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :goto_0

'''+anchor,1)
 text=text[:start]+body+text[end:]
provider.write_text(text)

for name in ('c$a$b.smali','c$c.smali'):
 path=base/name;text=path.read_text()
 if '# TV_ISSUED_REDIRECT_URL' not in text:
  start=text.index('.method public invoke(Ljava/lang/Object;)Ljava/lang/Object;');end=text.index('.end method',start)
  body=text[start:end].replace('    .locals 1','    .locals 2',1)
  anchor='''    invoke-static {v0}, Lf/b/a/a/a/q0/e/c;->n(Ljava/lang/String;)Ljava/lang/String;

    move-result-object v0'''
  assert body.count(anchor)==1
  body=body.replace(anchor,'''    # TV_ISSUED_REDIRECT_URL
    invoke-static {p1, v0}, Lorg/tv/douyin/patch/NativeRequestGuard;->preserveRedirectUrl(Ljava/lang/Object;Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :tv_redirect_url_ready

'''+anchor+'''
    :tv_redirect_url_ready''',1)
  text=text[:start]+body+text[end:];path.write_text(text)

failure=base/'f.smali';text=failure.read_text()
text=text.replace('invoke-static {}, Lorg/tv/douyin/patch/QualityPolicy;->visibilityRedirect()V','invoke-static {}, Lorg/tv/douyin/patch/NativeRequestGuard;->redirectExhausted()V')
if '# TV_TRANSPORT_FAILURE_IS_NOT_VISIBILITY' not in text:
 old='''    new-instance v1, Lf/b/a/a/a/q0/e/x1/h;

    const-string/jumbo v2, "redirect failed, error"

    invoke-direct {v1, v2}, Lf/b/a/a/a/q0/e/x1/h;-><init>(Ljava/lang/String;)V'''
 new='''    # TV_TRANSPORT_FAILURE_IS_NOT_VISIBILITY
    new-instance v1, Lf/b/a/a/a/q0/e/x1/e;

    const-string/jumbo v2, "media addresses exhausted"

    # Explicit ordinary playback error. x1/e's DEFAULT resource means deleted, so do not use it.
    const v3, 0x7f1103ef
    invoke-direct {v1, v2, v3}, Lf/b/a/a/a/q0/e/x1/e;-><init>(Ljava/lang/String;I)V'''
 assert text.count(old)==1
 text=text.replace(old,new)
failure.write_text(text)
print('Native same-representation recovery and ordinary transport failure applied; safety path unchanged')
