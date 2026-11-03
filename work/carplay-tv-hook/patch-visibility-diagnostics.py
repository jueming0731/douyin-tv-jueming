#!/usr/bin/env python3
"""PII-free A/B diagnosis, no changes to safety outcomes or URL/provider requests."""
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2];base=ROOT/'work/carplay-tv-patch/smali_classes4/f/b/a/a/a'
def insert(path,anchor,marker,code):
 text=path.read_text()
 if marker in text:return
 if text.count(anchor)!=1:raise RuntimeError('unexpected exact match count: '+str(path))
 path.write_text(text.replace(anchor,'    # '+marker+'\n'+code+'\n\n'+anchor,1))
insert(base/'d/n/r0/l.smali','    invoke-virtual {v2, v3}, Lf/b/a/a/a/d/n/r0/k;->o(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)V','TV_SAFETY_VISIBILITY','    invoke-static {}, Lorg/tv/douyin/patch/QualityPolicy;->visibilitySafety()V')
insert(base/'q0/e/f.smali','    new-instance v1, Lf/b/a/a/a/q0/e/x1/h;','TV_REDIRECT_VISIBILITY','    invoke-static {}, Lorg/tv/douyin/patch/QualityPolicy;->visibilityRedirect()V')
print('Native safety and redirect diagnostic hooks applied or already present')
