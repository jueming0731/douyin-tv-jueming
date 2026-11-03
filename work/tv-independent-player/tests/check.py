#!/usr/bin/env python3
"""Host JVM logic tests only; does not emulate MediaPlayer or claim hardware validation."""
import os
from pathlib import Path
import subprocess
import tempfile
home = Path(__file__).resolve().parents[1]
java = Path(os.environ['JAVA_HOME']) / 'bin'
with tempfile.TemporaryDirectory(prefix='tv-frame-gate-') as out:
    subprocess.run([str(java/'javac'), '--release', '8', '-Xlint:all', '-Werror', '-d', out,
                    str(home/'src/org/tv/douyin/playerlab/FrameGate.java'),
                    str(home.parent/'carplay-tv-hook/src/org/tv/douyin/patch/PlaybackFrameGate.java'),
                    str(home/'tests/FrameGateTest.java')], check=True)
    subprocess.run([str(java/'java'), '-ea', '-cp', out, 'org.tv.douyin.playerlab.FrameGateTest'], check=True)
with tempfile.TemporaryDirectory(prefix='tv-public-source-') as out:
    subprocess.run([str(java/'javac'), '--release', '8', '-Xlint:all', '-Werror', '-d', out,
                    str(home.parent/'carplay-tv-hook/src/org/tv/douyin/patch/PublicPlaybackSource.java'),
                    str(home/'tests/PublicPlaybackSourceTest.java')], check=True)
    subprocess.run([str(java/'java'), '-ea', '-cp', out, 'org.tv.douyin.playerlab.PublicPlaybackSourceTest'], check=True)
subprocess.run(['python3', str(home.parent/'carplay-tv-hook/tests/check-playback-handoff.py')], check=True)

subprocess.run(['python3', str(home/'tests/check-native-launch.py')], check=True)
