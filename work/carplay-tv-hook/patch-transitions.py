#!/usr/bin/env python3
"""Stage first-frame cover fixes around the native player. No device operations."""
from pathlib import Path
import argparse,re,json,hashlib
parser=argparse.ArgumentParser()
parser.add_argument('--root',type=Path,default=Path('work/carplay-tv-patch'))
parser.add_argument('--out',type=Path,default=Path('work/carplay-tv-hook/transition-smali'))
args=parser.parse_args()
relative=Path('smali_classes4/com/ss/android/ugc/aweme/feed/adapter/VideoViewHolder.smali')
p=args.root/relative
before=p.read_text();after=before
start=after.index('.method public k0(Lf/b/a/a/a/q0/e/q1$d$b;)V')
end=after.index('.end method',start)
method=after[start:end]
if '# TV_FIRST_FRAME_COVER' not in method:
    header=re.search(r'^\.method[^\n]*\n\s*\.locals \d+\n',method,re.M)
    if not header:raise RuntimeError('Cover transition header absent')
    insert='''
    # TV_FIRST_FRAME_COVER
    invoke-static {p0, p1}, Lorg/tv/douyin/patch/TransitionPolicy;->keepCoverUntilFirstFrame(Ljava/lang/Object;Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :tv_cover_original
    return-void
    :tv_cover_original
'''
    method=method[:header.end()]+insert+method[header.end():]
    hide='''iget-object p1, p0, Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewHolder;->mCoverView:Lcom/ss/android/ugc/aweme/base/ui/RemoteImageView;

    invoke-virtual {p1, v2}, Landroid/widget/ImageView;->setVisibility(I)V'''
    replacement='''iget-object p1, p0, Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewHolder;->mCoverView:Lcom/ss/android/ugc/aweme/base/ui/RemoteImageView;

    invoke-static {p1}, Lorg/tv/douyin/patch/TransitionPolicy;->hideCover(Landroid/view/View;)V'''
    if method.count(hide)!=1:raise RuntimeError('Expected one cover hide branch')
    method=method.replace(hide,replacement,1)
    show='''iget-object p1, p0, Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewHolder;->mCoverView:Lcom/ss/android/ugc/aweme/base/ui/RemoteImageView;

    invoke-virtual {p1, v1}, Landroid/widget/ImageView;->setVisibility(I)V'''
    replacement='''iget-object p1, p0, Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewHolder;->mCoverView:Lcom/ss/android/ugc/aweme/base/ui/RemoteImageView;

    invoke-static {p1}, Lorg/tv/douyin/patch/TransitionPolicy;->showCover(Landroid/view/View;)V'''
    if method.count(show)!=1:raise RuntimeError('Expected one cover prepare branch')
    method=method.replace(show,replacement,1)
    after=after[:start]+method+after[end:]
# The bind-cover path resets reusable alpha and cancels an older generation's pending reveal.
show='''iget-object v0, p0, Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewHolder;->mCoverView:Lcom/ss/android/ugc/aweme/base/ui/RemoteImageView;

    invoke-virtual {v0, v2}, Landroid/widget/ImageView;->setVisibility(I)V'''
if show in after:
    after=after.replace(show,'''iget-object v0, p0, Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewHolder;->mCoverView:Lcom/ss/android/ugc/aweme/base/ui/RemoteImageView;

    invoke-static {v0}, Lorg/tv/douyin/patch/TransitionPolicy;->showCover(Landroid/view/View;)V''',1)
dest=args.out/relative;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(after)
record={'path':str(relative),'before_sha256':hashlib.sha256(before.encode()).hexdigest(),'after_sha256':hashlib.sha256(after.encode()).hexdigest(),'changed':before!=after}
(args.out/'manifest.json').write_text(json.dumps([record],indent=2))
print(json.dumps(record,indent=2))
