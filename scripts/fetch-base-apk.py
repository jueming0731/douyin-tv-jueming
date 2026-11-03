#!/usr/bin/env python3
"""Download the original APK from the private release and verify its SHA256."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[1]


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--repo', default='jueming0731/douyin-tv-jueming')
    args = parser.parse_args()
    manifest = json.loads((ROOT / 'patches/prepared/manifest.json').read_text())
    expected = manifest['base_apk_sha256']
    destination = ROOT / '.local/inputs/Carplay.apk'

    if destination.exists():
        if digest(destination) != expected:
            parser.error('Existing Carplay.apk has a different SHA256. Move it aside first.')
        print('Original APK already present. SHA256 verified.')
        return

    if shutil.which('gh') is None:
        parser.error('Install GitHub CLI and authenticate with access to the private repository.')

    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='base-apk-', dir=destination.parent) as temporary:
        download_dir = Path(temporary)
        subprocess.run([
            'gh', 'release', 'download', 'build-inputs-tv6.7',
            '--repo', args.repo,
            '--pattern', 'Carplay.apk',
            '--dir', str(download_dir),
        ], check=True)
        downloaded = download_dir / 'Carplay.apk'
        if digest(downloaded) != expected:
            parser.error('Downloaded APK SHA256 does not match the prepared patchset.')

        # Publish the verified file atomically and preserve a concurrent writer's file.
        try:
            os.link(downloaded, destination)
        except FileExistsError:
            if digest(destination) != expected:
                parser.error('A different APK appeared during download. Move it aside first.')

    print('Downloaded original APK. SHA256 verified.')


if __name__ == '__main__':
    main()
