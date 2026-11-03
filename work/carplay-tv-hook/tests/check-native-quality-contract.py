#!/usr/bin/env python3
"""Read-only assertions on the actual shipped native state/cache paths, not a TV run."""
from pathlib import Path
root=Path('work/carplay-tv-patch/smali_classes4');base=root/'f/b/a/a/a/q0/e';count=0
def check(value,description):
 global count
 if not value:raise AssertionError(description)
 count+=1
for name in ['q0','w0']:
 s=(base/(name+'.smali')).read_text();check('Lf/b/a/a/a/q0/e/h$i;' not in s,name+' Playing/Paused has no Play handler');check('Lf/b/a/a/a/q0/e/h$n;' in s,name+' supports Stop')
for name in ['k0','s0']:
 s=(base/(name+'.smali')).read_text();check('Lf/b/a/a/a/q0/e/p1$f;' in s,name+' Stop enters Stopped');check('Lf/b/a/a/a/q0/e/n1$g;' in s,name+' Stop side effect differs from completed');check('Lf/b/a/a/a/q0/e/n1$m;' not in s,name+' cannot emit PlayCompleted')
check('Lf/b/a/a/a/q0/e/h$i;' in (base/'b1.smali').read_text(),'Stopped accepts Play')
o=(base/'o.smali').read_text();start=o.index('.method public final z(ZLjava/lang/String;Ljava/lang/String;)V');stop=o[start:o.index('.end method',start)]
check('new-instance p3, Lf/b/a/a/a/q0/e/h$n;' in stop,'native stop signature constructs Stop');check('h$c;' not in stop,'native stop never constructs Complete')
start=o.index('.method public final w(Lcom/ss/android/ugc/aweme/feed/model/Aweme;ILjava/lang/String;F)V');play=o[start:o.index('.end method',start)]
check('->getProperPlayAddr()' in play,'native play reconstructs selected source')
util=(root/'f/b/a/a/a/g0/a/k/c$a.smali').read_text();start=util.index('.method public static final v1(');selection=util[start:util.index('.end method',start)]
check(selection.index('QualityPolicy;->selectAddress(')<selection.index('->getBitrateSelectResultAtomicReference()'),'manual quality hook runs before cached-result check')
print('Native quality contract:',count,'checks passed (static artifact only)')
