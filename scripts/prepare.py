#!/usr/bin/env python3
"""Restore the exact prepared tree from a matching original APK and the tracked patchset."""
import argparse,hashlib,json,os,re,shutil,subprocess,tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1];PATCH=ROOT/'patches/prepared'
def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def verify(root,manifest):
 for path,_,_,_,expected in manifest['files']:
  if sha(root/path)!=expected:raise RuntimeError('Prepared-tree hash mismatch: '+path)
 print('Verified prepared tree:',len(manifest['files']),'files')
def main():
 p=argparse.ArgumentParser(description=__doc__)
 p.add_argument('--apk',type=Path,default=ROOT/'.local/inputs/Carplay.apk')
 p.add_argument('--base',type=Path,help='Optional existing apktool 3.0.3 decode of the original APK')
 p.add_argument('--verify',action='store_true',help='Only verify the prepared files against the manifest')
 args=p.parse_args();manifest=json.loads((PATCH/'manifest.json').read_text());destination=ROOT/'work/carplay-tv-patch'
 if args.verify:verify(destination,manifest);return
 if destination.exists():p.error('Prepared tree already exists; use --verify or move it aside first.')
 if not args.apk.is_file():p.error('Original APK missing. Run python3 scripts/fetch-base-apk.py first.')
 if sha(args.apk)!=manifest['base_apk_sha256']:p.error('Original APK SHA256 does not match the recorded base.')
 local=ROOT/'.local';local.mkdir(exist_ok=True)
 config=json.loads((local/'toolchain.json').read_text()) if (local/'toolchain.json').exists() else {}
 java=Path(os.environ.get('JAVA_HOME',config.get('JAVA_HOME','')))/'bin/java'
 apktool=Path(os.environ.get('APKTOOL_JAR',config.get('APKTOOL_JAR','work/toolchains/apktool.jar')))
 destination.parent.mkdir(exist_ok=True)
 with tempfile.TemporaryDirectory(prefix='prepare-',dir=local) as temp:
  temp=Path(temp);base=args.base.resolve() if args.base else temp/'baseline'
  if not args.base:
   version=subprocess.check_output([str(java),'-jar',str(apktool),'--version'],text=True).strip()
   if version!=manifest['apktool_version']:p.error('Use apktool '+manifest['apktool_version']+'; got '+version)
   subprocess.run([str(java),'-jar',str(apktool),'d','-f',str(args.apk),'-o',str(base)],check=True)
  stage=temp/'prepared';stage.mkdir()
  for path,origin,transform,action,_ in manifest['files']:
   dest=stage/path;dest.parent.mkdir(parents=True,exist_ok=True)
   if action=='overlay':shutil.copy2(PATCH/'overlay'/path,dest)
   elif transform=='jumbo':dest.write_bytes(re.sub(rb'(?m)^(\s*)const-string ',rb'\1const-string/jumbo ',(base/origin).read_bytes()))
   else:shutil.copy2(base/origin,dest)
  with (PATCH/'changes.patch').open('rb') as diff:
   result=subprocess.run(['patch','-p1','--batch','--forward'],cwd=stage,stdin=diff,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
  (local/'prepare-patch.log').write_bytes(result.stdout)
  if result.returncode:raise RuntimeError('Patch application failed; see .local/prepare-patch.log')
  verify(stage,manifest)
  stage.rename(destination)
 print('Prepared:',destination)
if __name__=='__main__':main()
