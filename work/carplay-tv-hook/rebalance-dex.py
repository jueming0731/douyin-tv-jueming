#!/usr/bin/env python3
"""Move unchanged Gson classes to the spare DEX to keep original classes4 below 65,536 method refs."""
from pathlib import Path
import hashlib,json,shutil
root=Path(__file__).resolve().parents[1]/'carplay-tv-patch'
source=root/'smali_classes4/com/google/gson'
target=root/'smali_classes6/com/google/gson'
manifest=Path(__file__).with_name('dex-relocation.json')
if not source.exists():
    if not target.exists() or not manifest.exists():raise SystemExit('Unexpected relocation state')
    for record in json.loads(manifest.read_text()):
        assert hashlib.sha256((root/record['to']).read_bytes()).hexdigest()==record['sha256']
    print('Unchanged Gson DEX relocation already verified')
else:
    records=[]
    files=list(source.rglob('*.smali'))
    if not files:raise SystemExit('No Gson classes found')
    for old in files:
        dest=target/old.relative_to(source)
        if dest.exists():raise SystemExit('Refusing to overwrite existing class: '+str(dest))
        dest.parent.mkdir(parents=True,exist_ok=True)
        checksum=hashlib.sha256(old.read_bytes()).hexdigest()
        shutil.copy2(old,dest)
        assert hashlib.sha256(dest.read_bytes()).hexdigest()==checksum
        records.append({'from':str(old.relative_to(root)),'to':str(dest.relative_to(root)),'sha256':checksum})
    manifest.write_text(json.dumps(records,indent=2)+'\n')
    for old in files:old.unlink()
    print('Relocated',len(records),'unchanged classes; package names and descriptors preserved')
