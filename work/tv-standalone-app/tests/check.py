#!/usr/bin/env python3
"""JVM model/parser and shared handoff checks, not Android runtime validation."""
import os,subprocess,tempfile,hashlib
from pathlib import Path
home=Path(__file__).resolve().parents[1];repo=home.parents[1]
java=Path(os.environ['JAVA_HOME'])/'bin';api=Path(os.environ['ANDROID_JAR']);jsonjar=Path(os.environ['JSON_TEST_JAR'])
if hashlib.sha256(jsonjar.read_bytes()).hexdigest()!='3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed':
 raise SystemExit('Test JSON dependency checksum mismatch')
with tempfile.TemporaryDirectory(prefix='standalone-tests-') as tmp:
 cp=os.pathsep.join(map(str,[jsonjar,api]))
 subprocess.run([str(java/'javac'),'--release','8','-cp',cp,'-d',tmp,*map(str,[home/'src/org/tv/douyin/standalone/MediaEntry.java',home/'src/org/tv/douyin/standalone/Library.java',home/'tests/LibraryTest.java'])],check=True)
 subprocess.run([str(java/'java'),'-ea','-cp',tmp+os.pathsep+cp,'org.tv.douyin.standalone.LibraryTest'],check=True)
 subprocess.run([str(java/'javac'),'--release','8','-cp',cp,'-d',tmp,str(home/'src/org/tv/douyin/standalone/PublicVideo.java'),str(home/'tests/PublicVideoTest.java')],check=True)
 subprocess.run([str(java/'java'),'-ea','-cp',tmp+os.pathsep+cp,'org.tv.douyin.standalone.PublicVideoTest'],check=True)
 subprocess.run([str(java/'javac'),'--release','8','-d',tmp,*[str(home/p) for p in ['src/org/tv/douyin/standalone/OfficialWebPolicy.java','src/org/tv/douyin/standalone/PlaybackSelection.java','tests/ContinuationTest.java']]],check=True)
 subprocess.run([str(java/'java'),'-ea','-cp',tmp,'org.tv.douyin.standalone.ContinuationTest'],check=True)
 subprocess.run([str(java/'javac'),'--release','8','-d',tmp,str(home/'src/org/tv/douyin/standalone/PlaybackProblem.java'),str(home/'tests/PlaybackProblemTest.java')],check=True)
 subprocess.run([str(java/'java'),'-ea','-cp',tmp,'org.tv.douyin.standalone.PlaybackProblemTest'],check=True)
 source=(repo/'work/tv-independent-player/tests/FrameGateTest.java').read_text().replace('org.tv.douyin.playerlab','org.tv.douyin.standalone')
 test=Path(tmp)/'FrameGateTest.java';test.write_text(source)
 subprocess.run([str(java/'javac'),'--release','8','-d',tmp,str(test),str(home/'src/org/tv/douyin/standalone/FrameGate.java'),str(repo/'work/carplay-tv-hook/src/org/tv/douyin/patch/PlaybackFrameGate.java')],check=True)
 subprocess.run([str(java/'java'),'-ea','-cp',tmp,'org.tv.douyin.standalone.FrameGateTest'],check=True)
subprocess.run(['python3',str(repo/'work/carplay-tv-hook/tests/check-playback-handoff.py')],check=True)
print('Test-only org.json jar SHA256:',hashlib.sha256(jsonjar.read_bytes()).hexdigest())

subprocess.run(["python3",str(home/"tests/test_oauth.py")],check=True)
