from pathlib import Path
root=Path(__file__).resolve().parents[1]/'carplay-tv-patch'
p=root/'smali_classes4/f/b/a/a/a/s0/a.smali'
s=p.read_text()
if 'PrivacyControls;->bind' not in s:
 s+='''\n.method protected onStart()V
    .locals 0
    invoke-super {p0}, Landroid/app/Dialog;->onStart()V
    invoke-static {p0}, Lorg/tv/douyin/patch/PrivacyControls;->bind(Landroid/app/Dialog;)V
    return-void
.end method
'''
 p.write_text(s)
print('Original privacy dialog retains its text and decisions; remote focus binding added')
