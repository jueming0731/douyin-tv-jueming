#!/usr/bin/env python3
"""Native resolver fixture integration, no APK/device/account/media network calls."""
import os, subprocess, tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[3]
hook=repo/'work/carplay-tv-hook'; src=hook/'src/org/tv/douyin/patch'; tests=hook/'tests'
java=Path(os.environ['JAVA_HOME'])/'bin'; android=Path(os.environ['ANDROID_JAR']); gson=Path(os.environ['GSON_JAR'])
common=['NativeExoEngine','NativePlaybackSource','PublicPlaybackSource','QualityPolicy','MediaSourceResolver','CandidateReadiness','NativePreload','NativeRequestGuard','PublicMediaHeaders','FeedModes','WatchHistory']
sources=[src/(name+'.java') for name in common]+[tests/'MediaSourceResolverTest.java',tests/'NativeExoEngineTest.java',tests/'media-resolver-fixtures/android/os/Handler.java',tests/'media-resolver-fixtures/android/util/Log.java',tests/'quality-reload-fixtures/android/os/Looper.java']
sources += [p for p in (tests/'media-resolver-fixtures').rglob('*.java') if p.relative_to(tests/'media-resolver-fixtures').parts[0]!='android']
sources += list((tests/'native-exo-fixtures').rglob('*.java'))
with tempfile.TemporaryDirectory(prefix='native-public-') as folder:
 cp=os.pathsep.join(map(str,[folder,android,gson]))
 subprocess.run([str(java/'javac'),'--release','8','-cp',cp,'-d',folder,*map(str,sources)],check=True)
 for args in (['native-embedded'],['independent-public'],[]):
  subprocess.run([str(java/'java'),'-cp',cp,'org.tv.douyin.patch.MediaSourceResolverTest',*args],check=True,timeout=90)
 subprocess.run([str(java/'java'),'-ea','-cp',cp,'org.tv.douyin.patch.NativeExoEngineTest'],check=True,timeout=30)
