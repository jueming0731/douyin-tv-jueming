#!/usr/bin/env python3
"""Stage minimal native-dialog remote hooks. Does not modify the decoded APK or contact a device."""
from pathlib import Path
import argparse,re,json,hashlib
p=argparse.ArgumentParser();p.add_argument('--root',type=Path,default=Path('work/carplay-tv-patch'));p.add_argument('--out',type=Path,default=Path('work/carplay-tv-hook/modal-smali'));args=p.parse_args()
path=Path('smali_classes4/f/b/a/a/a/m/n/a.smali')
source=args.root/path;before=source.read_text();after=before
assert '.super Landroid/app/Dialog;' in before and '.source "AwemeProtocolDialog.java"' in before,'Unexpected original dialog identity'
for name in ['onStart()V','onStop()V','dispatchKeyEvent(Landroid/view/KeyEvent;)Z']:
    pattern=r'^\.method[^\n]* '+re.escape(name)+r'\n'
    if re.search(pattern,before,re.M) and '# TV_MODAL_NAVIGATION' not in before:raise RuntimeError('Existing method requires review: '+name)
if '# TV_MODAL_NAVIGATION' not in before:
 after+='''
# TV_MODAL_NAVIGATION
.method public onStart()V
    .locals 0
    invoke-super {p0}, Landroid/app/Dialog;->onStart()V
    invoke-static {p0}, Lorg/tv/douyin/patch/ModalNavigation;->bind(Landroid/app/Dialog;)V
    return-void
.end method

.method public onStop()V
    .locals 0
    invoke-static {p0}, Lorg/tv/douyin/patch/ModalNavigation;->release(Landroid/app/Dialog;)V
    invoke-super {p0}, Landroid/app/Dialog;->onStop()V
    return-void
.end method

.method public dispatchKeyEvent(Landroid/view/KeyEvent;)Z
    .locals 1
    invoke-static {p0, p1}, Lorg/tv/douyin/patch/ModalNavigation;->key(Landroid/app/Dialog;Landroid/view/KeyEvent;)Z
    move-result v0
    if-eqz v0, :tv_modal_original
    const/4 v0, 0x1
    return v0
    :tv_modal_original
    invoke-super {p0, p1}, Landroid/app/Dialog;->dispatchKeyEvent(Landroid/view/KeyEvent;)Z
    move-result v0
    return v0
.end method
'''
dest=args.out/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(after)
manifest=[{'path':str(path),'before_sha256':hashlib.sha256(before.encode()).hexdigest(),'after_sha256':hashlib.sha256(after.encode()).hexdigest(),'changed':before!=after,'scope':'Original AwemeProtocolDialog native focus/key navigation only'}]
args.out.mkdir(parents=True,exist_ok=True);(args.out/'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n');print(json.dumps(manifest,indent=2))
