#!/usr/bin/env python3
from pathlib import Path
root=Path("work/carplay-tv-patch/smali_classes4");count=0
def check(ok,reason):
 global count
 if not ok:raise AssertionError(reason)
 count+=1
def body(p,sig):
 s=p.read_text();a=s.index(sig);return s[a:s.index('.end method',a)]
o=root/'f/b/a/a/a/q0/e/o.smali';play=body(o,'.method public final w(')
check(play.index('MediaSourceResolver;->beforePlay')<play.index('->getProperPlayAddr()'),'async gate precedes original address selection')
check(play.count('MediaSourceResolver;->beforePlay')==1,'one idempotent gate')
check('invoke-virtual {p0}, Lf/b/a/a/a/q0/e/o;->b()V' in play,'native initialize body retained')
check('sput-object p1, Lf/b/a/a/a/q0/e/o;->b:' in play,'original Aweme identity writes retained')
stop=body(o,'.method public final z(');check('MediaSourceResolver;->onNativeStop' in stop,'matching native stop cancels pending request')
auto=root/'com/ss/android/ugc/aweme/carplay/autoplay/AutoPlayManager.smali';allow=body(auto,'.method public static final h(')
check(allow.index('AutoAdvance;->isInteractionBlocked')<allow.index('->c:Ljava/util/concurrent/ConcurrentHashMap;'),'temporary block before native runtime permission')
check('AutoAdvance' not in body(auto,'.method public static final b('),'saved checkbox remains untouched')
check('AutoAdvance' not in body(auto,'.method public static final c('),'native persisted enable remains untouched')
safety=(root/'f/b/a/a/a/d/n/r0/l.smali').read_text();check('QualityPolicy;->visibilitySafety()V' in safety and 'r0/k;->o(' in safety,'safety outcome logs then follows unchanged nonpublic action')
redirect=(root/'f/b/a/a/a/q0/e/f.smali').read_text();check('NativeRequestGuard;->redirectExhausted()V' in redirect and 'new-instance v1, Lf/b/a/a/a/q0/e/x1/e;' in redirect and 'const v3, 0x7f1103ef' in redirect and 'new-instance v1, Lf/b/a/a/a/q0/e/x1/h;' not in redirect,'exhausted media transport reports ordinary playback failure while native safety retains access decisions')
cache=(root/'f/b/a/a/a/q0/e/y1/d$b.smali').read_text();check('q0/h/f;->h()Lcom/google/android/exoplayer2/upstream/cache/SimpleCache;' in cache,'preload factory uses playback SimpleCache')
player=(root/'f/b/a/a/a/q0/h/f.smali').read_text();check('->setCustomCacheKey(Ljava/lang/String;)' in player,'playback reads native representation key')
key=body(root/'f/b/a/a/a/g0/a/k/c$a.smali','.method public static final d0(');check('->getFileHash()' in key and 'q0/e/c;->n(' in key,'native cache key maintains file hash or native processed URL hash')
cache=(root/'f/b/a/a/a/q0/h/f$a.smali').read_text();check('LeastRecentlyUsedCacheEvictor;-><init>(J)' in cache,'native disk cache remains bounded by existing LRU configuration')
listener=(root/'f/b/a/a/a/q0/h/f$d.smali').read_text();check('->onDecodedFrom(Ljava/lang/Object;IIIF)' in listener and '->onDecodedObjectFrom(' in listener,'Exo size events supply their decoder listener owner')
check('->onDecodedFrom(Ljava/lang/Object;II)' in (root/'f/b/a/a/a/q0/h/i.smali').read_text(),'TT size events supply owner')
for file,signature in [('f$d.smali','.method public onRenderedFirstFrame()V'),('i.smali','.method public onRenderStart(Lcom/ss/ttvideoengine/TTVideoEngine;)V')]:
 rendered=body(root/'f/b/a/a/a/q0/h'/file,signature)
 check(rendered.count('QualityPolicy;->onFirstFrameFrom(Ljava/lang/Object;)V')==1,'one true rendered-frame bridge per native decoder')
 check('q0/e/i$a;->e(IZ)V' in rendered,'native first-frame dispatch remains intact')
for file in ('f.smali','h.smali'):
 for signature in ('.method public f(Lf/b/a/a/a/q0/e/v1;)V','.method public b(Lf/b/a/a/a/q0/e/u1;)V'):
  check('invoke-static {p0}, Lorg/tv/douyin/patch/QualityPolicy;->onPlaybackStartedFrom(Ljava/lang/Object;)V' in body(root/'f/b/a/a/a/q0/h'/file,signature),'prepare hook supplies its actual inner decoder')
selector=body(root/'f/b/a/a/a/q0/e/l1.smali','.method public final b()')
check('new-instance v0, Lf/b/a/a/a/q0/h/d;' in selector,'native player selector wraps both engines in exact AsyncPlayer')
async_player=(root/'f/b/a/a/a/q0/h/d.smali').read_text()
check('.field public a:Lf/b/a/a/a/q0/e/i;' in async_player and 'iput-object p1, p0, Lf/b/a/a/a/q0/h/d;->a:' in async_player,'AsyncPlayer public a contains real inner decoder')
check('.field public final c:Landroid/os/Handler;' in async_player and 'Landroid/os/HandlerThread;->getLooper()Landroid/os/Looper;' in async_player,'AsyncPlayer public c belongs to its existing native player HandlerThread')
for method,runnable in [('getCurrentPosition','a.smali'),('getDuration','b.smali')]:
 sync=body(root/'f/b/a/a/a/q0/h/d.smali','.method public '+method+'()I')
 check('const-wide/16 v5, 0x1f4' in sync and 'CountDownLatch;->await(JLjava/util/concurrent/TimeUnit;)Z' in sync,'each AsyncPlayer timing getter may synchronously await 500ms')
 native_read=body(root/'f/b/a/a/a/q0/h'/runnable,'.method public final run()V')
 check('q0/h/d;->a:Lf/b/a/a/a/q0/e/i;' in native_read and 'q0/e/i;->'+method+'()I' in native_read,'original timing runnable reads exact inner player on its own handler')
 for decoder in ('f.smali','h.smali'):
  check('CountDownLatch;->await(' not in body(root/'f/b/a/a/a/q0/h'/decoder,'.method public '+method+'()I'),'inner Exo/TT timing accessor has no wrapper latch')
native_seek=body(root/'f/b/a/a/a/q0/h/d.smali','.method public seekTo(I)V')
check('q0/h/d;->c:Landroid/os/Handler;' in native_seek and 'q0/h/d$i;' in native_seek and 'Handler;->post(Ljava/lang/Runnable;)Z' in native_seek,'original AsyncPlayer seek only posts to the same handler')
native_seek_run=body(root/'f/b/a/a/a/q0/h/d$i.smali','.method public final run()V')
check(native_seek_run.count('invoke-')==1 and 'q0/e/i;->seekTo(I)V' in native_seek_run,'original seek runnable has no extra permission/controller side effect beyond inner seek')
adapter=(root/'f/b/a/a/a/d/g/n.smali').read_text()
check('.source "FeedPagerAdapter.java"' in adapter and '.field public final a:Ljava/util/List;' in adapter and 'Lcom/ss/android/ugc/aweme/feed/model/Aweme;' in adapter,'visible source bridge uses original typed Aweme adapter list')
check('.field public b:Landroidx/viewpager2/widget/ViewPager2;' in adapter,'visible source bridge can validate exact owning pager through original public b')
panel=(root/'com/ss/android/ugc/aweme/feed/panel/BaseListFragmentPanel.smali').read_text()
check('->k0()Lf/b/a/a/a/d/g/n;' in panel and '->m:Lf/b/a/a/a/d/g/n;' in panel and 'ViewPager2;->setAdapter(Landroidx/recyclerview/widget/RecyclerView$Adapter;)V' in panel,'original panel attaches this concrete feed adapter to its native pager')
count_items=body(root/'f/b/a/a/a/d/g/n.smali','.method public getItemCount()I')
check('->a:Ljava/util/List;' in count_items and '->s:Z' in count_items and 'add-int/lit8 v0, v0, 0x1' in count_items,'adapter item count may include loading sentinel so bridge bounds to actual list size')
state=body(root/'f/b/a/a/a/q0/e/q1.smali','.method public final a()Ljava/lang/Object;')
check('AtomicReference;->get()Ljava/lang/Object;' in state and 'CountDownLatch' not in state,'retained native state reads only its existing atomic state reference')
for token,label in [('b','Paused'),('c','Playing'),('d','Preparing')]:
 check('"'+label+'"' in (root/('f/b/a/a/a/q0/e/p1$'+token+'.smali')).read_text(),'retained native state mapping: '+token+'='+label)
print('Native gate/cache/visibility contract:',count,'checks passed (static artifact only)')
