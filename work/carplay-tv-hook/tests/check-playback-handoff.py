#!/usr/bin/env python3
"""Compile/run real coordinator against fake ports. No Android, network or device operations."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

hook = Path(__file__).resolve().parents[1]
java_home = os.environ.get('JAVA_HOME')
def tool(name):
    candidate = Path(java_home) / 'bin' / name if java_home else None
    found = str(candidate) if candidate and candidate.is_file() else shutil.which(name)
    if not found:
        raise SystemExit('Missing ' + name + '; set JAVA_HOME to JDK 17 or newer.')
    return found

with tempfile.TemporaryDirectory(prefix='tv-handoff-') as temp:
    subprocess.run([tool('javac'), '--release', '8', '-Xlint:all', '-Werror', '-d', temp,
                    str(hook / 'src/org/tv/douyin/patch/PlaybackHandoff.java'),
                    str(hook / 'tests/PlaybackHandoffTest.java')], check=True)
    subprocess.run([tool('java'), '-ea', '-cp', temp, 'PlaybackHandoffTest'], check=True)
print('Java 8 API compile and deterministic coordinator tests passed; no decoder/TV claims.')
