#!/usr/bin/env python3
"""Read-only local runtime inventory. Never starts adb, installs, or contacts devices."""
import json
import shutil
from pathlib import Path
repo = Path(__file__).resolve().parents[3]
roots = [repo/'work/android-sdk', Path('/opt/android-sdk'), Path('/opt/android'), Path('/usr/local/lib/android/sdk')]
tools = {}
for name in ('emulator', 'adb', 'sdkmanager', 'avdmanager', 'qemu-system-x86_64', 'waydroid', 'anbox'):
    candidates = [base/sub/name for base in roots for sub in ('emulator', 'platform-tools', 'cmdline-tools/latest/bin', 'tools/bin')]
    tools[name] = shutil.which(name) or next((str(p) for p in candidates if p.is_file()), None)
avd_roots = [repo/'work/android-avd', Path.home()/'.android/avd']
images = [str(p) for base in roots if base.is_dir() for p in base.glob('system-images/**/system.img')]
avds = [str(p) for base in avd_roots if base.is_dir() for p in base.glob('*.avd/config.ini')]
print(json.dumps({'tools': tools, 'checked_sdk_roots': list(map(str,roots)),
    'avd_configs': avds, 'system_images': images,
    'kvm_present': Path('/dev/kvm').exists(), 'binder_present': Path('/dev/binder').exists(),
    'runtime_executed': False,
    'scope': 'PATH and listed standard/project paths only; absence of KVM alone does not rule out software emulation'}, indent=2))
