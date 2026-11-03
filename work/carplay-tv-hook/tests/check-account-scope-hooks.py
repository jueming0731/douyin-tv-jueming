#!/usr/bin/env python3
"""Offline assembly and native mutation-branch contract. Never reads runtime account data."""
from pathlib import Path
import hashlib
import shutil
import subprocess
import tempfile

project = Path(__file__).resolve().parents[1]
root = project.parents[1]
java = root / 'work/toolchains/jdk-17.0.21+9/Contents/Home/bin'
path = root / 'work/carplay-tv-patch/smali_classes4/com/ss/android/ugc/aweme/profile/api/UserManager.smali'
text = path.read_text()
hook = '\n\n    # TV_ACCOUNT_READINESS_EPOCH\n    invoke-static {}, Lorg/tv/douyin/patch/MediaSourceResolver;->onAccountChanged()V'
assert text.count(hook) == 4, 'All four native account mutations need a data-free readiness epoch hook'
# Removing just the four additions must reproduce the original shipped UserManager exactly.
assert hashlib.sha256(text.replace(hook, '').encode()).hexdigest() == '2fec1d89fbbfa0e47c2869d7032a4cabac9707acda238ead7898560b0b03d6d5', 'Native account behavior changed beyond readiness invalidation'
def method(signature):
    start = text.index('.method ' + signature + '\n')
    return text[start:text.index('.end method', start)]
for signature, mutation in [
    ('public clearUser()V', 'iput-boolean v0, p0, Lcom/ss/android/ugc/aweme/profile/api/UserManager;->mIsLogin:Z'),
    ('public setLogin(Z)V', 'iput-boolean p1, p0, Lcom/ss/android/ugc/aweme/profile/api/UserManager;->mIsLogin:Z'),
    ('public setCurUser(Lcom/ss/android/ugc/aweme/profile/model/User;)V', 'iput-object p1, p0, Lcom/ss/android/ugc/aweme/profile/api/UserManager;->mCurUser:Lcom/ss/android/ugc/aweme/profile/model/User;'),
    ('public updateCurUser(Lcom/ss/android/ugc/aweme/profile/model/User;)V', 'invoke-virtual {v0, v2}, Lcom/ss/android/ugc/aweme/profile/model/User;->setUid(Ljava/lang/String;)V'),
]:
    assert mutation + hook in method(signature), 'Epoch must be published after its native account write: ' + signature
update = method('public updateCurUser(Lcom/ss/android/ugc/aweme/profile/model/User;)V')
assert update.index('if-nez v2, :cond_3') < update.index(hook) < update.index('    :cond_3'), 'Profile-only updates must skip the UID-change invalidation'
before = path.read_bytes()
subprocess.run(['python3', str(project / 'patch-account-scope.py')], check=True, capture_output=True)
assert path.read_bytes() == before, 'Account mutation patch must be idempotent'
with tempfile.TemporaryDirectory(prefix='account-scope-smali-') as directory:
    temp = Path(directory)
    stage = temp / 'smali'
    stage.mkdir()
    classes = temp / 'classes'
    classes.mkdir()
    shutil.copyfile(path, stage / path.name)
    jar = root / 'work/toolchains/apktool.jar'
    subprocess.run([str(java / 'javac'), '-cp', str(jar), '-d', str(classes), str(project / 'tests/AssembleQualityHooks.java')], check=True)
    subprocess.run([str(java / 'java'), '-cp', str(jar) + ':' + str(classes), 'AssembleQualityHooks', str(stage), str(temp / 'account-scope.dex')], check=True)
print('PASS: four data-free account epoch hooks, UID-only update branch, exact native preservation, idempotence and smali assembly')
