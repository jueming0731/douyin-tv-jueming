from pathlib import Path
import re
root=Path(__file__).resolve().parents[1]/'carplay-tv-patch'
p=next(root.glob('smali*/com/ss/android/ugc/aweme/base/activity/AmeSSActivity.smali'))
s=p.read_text()
for method,hook in [('onResume','install'),('onDestroy','release')]:
 start=s.index('.method public '+method+'()V');end=s.index('.end method',start);m=s[start:end]
 if 'TvControls;->'+hook not in m:
  m=re.sub(r'(\.locals \d+\n)',r'\1\n    invoke-static/range {p0 .. p0}, Lorg/tv/douyin/patch/TvControls;->'+hook+'(Landroid/app/Activity;)V\n',m,count=1)
  s=s[:start]+m+s[end:]
if '.method public dispatchKeyEvent(Landroid/view/KeyEvent;)Z' not in s:
 s+='''\n.method public dispatchKeyEvent(Landroid/view/KeyEvent;)Z
    .locals 1
    invoke-static {p0, p1}, Lorg/tv/douyin/patch/TvControls;->key(Landroid/app/Activity;Landroid/view/KeyEvent;)Z
    move-result v0
    if-eqz v0, :tv_original
    const/4 v0, 0x1
    return v0
    :tv_original
    invoke-super {p0, p1}, Lf/b/a/a/a/m/b;->dispatchKeyEvent(Landroid/view/KeyEvent;)Z
    move-result v0
    return v0
.end method
'''
p.write_text(s)
print('Native remote control lifecycle extends to original account/search activities')
