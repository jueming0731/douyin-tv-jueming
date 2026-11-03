#!/usr/bin/env python3
"""Offline deterministic cover-order/lifecycle checks; never connects to a TV."""
from pathlib import Path
import subprocess
import tempfile

workspace = Path(__file__).resolve().parents[3]
hook = workspace / 'work/carplay-tv-hook'
java = workspace / 'work/toolchains/jdk-17.0.21+9/Contents/Home/bin'
android = workspace / 'work/android-sdk/platforms/android-34/android.jar'
sources = [hook / 'src/org/tv/douyin/patch' / name for name in ('TransitionPolicy.java', 'AutoAdvance.java')]

with tempfile.TemporaryDirectory(prefix='tv-transition-check-') as temp:
    root = Path(temp)
    production, fixture = root / 'production', root / 'fixture'
    production.mkdir()
    fixture.mkdir()
    # Real Android API compile is separate from the deterministic scheduling fixtures.
    subprocess.run([str(java / 'javac'), '--release', '8', '-cp', str(android), '-d', str(production), *map(str, sources)], check=True)
    tests = sorted((hook / 'tests/transition-fixtures').rglob('*.java'))
    subprocess.run([str(java / 'javac'), '--release', '8', '-cp', str(android), '-d', str(fixture), *map(str, tests + sources + [hook / 'tests/TransitionAutoAdvanceTest.java'])], check=True)
    subprocess.run([str(java / 'java'), '-cp', f'{fixture}:{android}', 'TransitionAutoAdvanceTest'], check=True)

print('Production Android API compile passed; no TV operations or hardware presentation claims.')
