#!/usr/bin/env python3
from pathlib import Path
import hashlib,json,re,difflib,shutil,argparse
root=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description='Export exact prepared-tree changes for review; no device operations.')
parser.add_argument('--base',type=Path,required=True,help='Original APK decoded with apktool 3.0.3')
parser.add_argument('--target',type=Path,default=root/'work/carplay-tv-patch')
parser.add_argument('--output',type=Path,default=root/'.local/patchset-candidate')
args=parser.parse_args();base=args.base.resolve();target=args.target.resolve();out=args.output.resolve()
if not (base/'apktool.yml').is_file() or not (target/'apktool.yml').is_file():parser.error('Both baseline and target must be decoded APK directories')
if out.exists():parser.error('Output already exists; choose a new candidate directory')
expected=json.loads((root/'patches/prepared/manifest.json').read_text())['base_apk_sha256']
if hashlib.sha256((root/'.local/inputs/Carplay.apk').read_bytes()).hexdigest()!=expected:parser.error('Original APK hash mismatch')
out.mkdir(parents=True)
def sha(b):return hashlib.sha256(b).hexdigest()
def jumbo(b):return re.sub(rb'(?m)^(\s*)const-string ',rb'\1const-string/jumbo ',b)
def valid(p):
 r=p.relative_to(target)
 return r.parts[0]!='build' and not (len(r.parts)==1 and r.name.startswith('AndroidManifest ')) and p.name!='.DS_Store'
def canonical(r):return '/'.join(r.parts[1:]) if r.parts[0].startswith('smali') else str(r)
index={canonical(p.relative_to(base)):p for p in base.rglob('*') if p.is_file()}
records=[];diffs=[];stats={};overlay=out/'overlay'
for p in sorted(target.rglob('*')):
 if not p.is_file() or not valid(p):continue
 r=p.relative_to(target);data=p.read_bytes();h=sha(data);before=index.get(canonical(r));transform=None
 if before is not None:
  original=before.read_bytes();old=original
  if old!=data and p.suffix=='.smali':
   normalized=jumbo(old)
   if normalized!=old:old=normalized;transform='jumbo'
  action='copy' if old==data else 'patch'
  if action=='patch':
   try:patch=''.join(line if line.endswith('\n') else line+'\n\\ No newline at end of file\n' for line in difflib.unified_diff(old.decode().splitlines(True),data.decode().splitlines(True),fromfile='a/'+r.as_posix(),tofile='b/'+r.as_posix()))
   except UnicodeDecodeError:action='overlay'
   else:diffs.append(patch)
  if action=='overlay':
   q=overlay/r;q.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(p,q)
  records.append([r.as_posix(),str(before.relative_to(base)),transform,action,h])
 else:
  q=overlay/r;q.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(p,q)
  action='overlay';records.append([r.as_posix(),None,None,action,h])
 stats[action]=stats.get(action,0)+1
manifest={'schema':1,'base_apk_sha256':sha((root/'.local/inputs/Carplay.apk').read_bytes()),'apktool_version':'3.0.3','columns':['path','base_path','transform','action','sha256'],'files':records,'counts':stats}
(out/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,separators=(',',':'))+'\n')
(out/'changes.patch').write_text(''.join(diffs))
print(json.dumps({'files':len(records),'counts':stats,'patch_bytes':(out/'changes.patch').stat().st_size,'manifest_bytes':(out/'manifest.json').stat().st_size},indent=2))
