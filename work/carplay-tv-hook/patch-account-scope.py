#!/usr/bin/env python3
"""Invalidate anonymous readiness after native account mutations; no account data is passed."""
from pathlib import Path

root = Path(__file__).resolve().parents[2]
path = root / 'work/carplay-tv-patch/smali_classes4/com/ss/android/ugc/aweme/profile/api/UserManager.smali'
text = path.read_text()
hook = '\n\n    # TV_ACCOUNT_READINESS_EPOCH\n    invoke-static {}, Lorg/tv/douyin/patch/MediaSourceResolver;->onAccountChanged()V'
anchors = {
    'public clearUser()V': '    iput-boolean v0, p0, Lcom/ss/android/ugc/aweme/profile/api/UserManager;->mIsLogin:Z',
    'public setLogin(Z)V': '    iput-boolean p1, p0, Lcom/ss/android/ugc/aweme/profile/api/UserManager;->mIsLogin:Z',
    'public setCurUser(Lcom/ss/android/ugc/aweme/profile/model/User;)V': '    iput-object p1, p0, Lcom/ss/android/ugc/aweme/profile/api/UserManager;->mCurUser:Lcom/ss/android/ugc/aweme/profile/model/User;',
    'public updateCurUser(Lcom/ss/android/ugc/aweme/profile/model/User;)V': '    invoke-virtual {v0, v2}, Lcom/ss/android/ugc/aweme/profile/model/User;->setUid(Ljava/lang/String;)V',
}
for signature, anchor in anchors.items():
    start = text.index('.method ' + signature + '\n')
    end = text.index('.end method', start)
    body = text[start:end]
    assert body.count(anchor) == 1, signature
    if hook not in body:
        body = body.replace(anchor, anchor + hook, 1)
    assert body.count(hook) == 1 and anchor + hook in body, signature
    text = text[:start] + body + text[end:]
assert text.count(hook) == len(anchors)
path.write_text(text)
print('Native account readiness epoch applied at four mutations; no credentials or account IDs passed')
