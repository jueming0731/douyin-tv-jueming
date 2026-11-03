#!/usr/bin/env python3
"""Configure local tools. Never contacts a TV or generates a signing key."""
import argparse,json,shlex,os
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--java-home',type=Path,required=True)
p.add_argument('--android-sdk',type=Path,required=True)
p.add_argument('--apktool',type=Path,required=True)
p.add_argument('--keystore',type=Path,default=ROOT/'.local/signing/tv-debug.keystore')
p.add_argument('--unsigned',action='store_true',help='Configure tools for TV_UNSIGNED=1 builds without a signing key')
a=p.parse_args()
paths={'JAVA_HOME':a.java_home.resolve(),'ANDROID_SDK_ROOT':a.android_sdk.resolve(),'APKTOOL_JAR':a.apktool.resolve(),'TV_KEYSTORE':a.keystore.resolve()}
required_files=[paths['JAVA_HOME']/'bin/javac',paths['ANDROID_SDK_ROOT']/'platforms/android-34/android.jar',paths['ANDROID_SDK_ROOT']/'build-tools/34.0.0/d8',paths['APKTOOL_JAR']]
if not a.unsigned:required_files.append(paths['TV_KEYSTORE'])
for path in required_files:
 if not path.is_file():p.error('Required file missing: '+str(path))
# Historical offline test runners use these workspace-relative aliases.
links={'work/toolchains/jdk-17.0.21+9/Contents/Home':paths['JAVA_HOME'],'work/android-sdk':paths['ANDROID_SDK_ROOT'],'work/toolchains/apktool.jar':paths['APKTOOL_JAR']}
if not a.unsigned:links['work/douyin-lite/build/debug.keystore']=paths['TV_KEYSTORE']
for relative,target in links.items():
 link=ROOT/relative
 if link.exists() and not link.is_symlink():p.error('Refusing to replace a real file/directory: '+str(link))
for relative,target in links.items():
 link=ROOT/relative;link.parent.mkdir(parents=True,exist_ok=True)
 if link.is_symlink():link.unlink()
 link.symlink_to(target,target_is_directory=target.is_dir())
local=ROOT/'.local';local.mkdir(exist_ok=True)
config=local/'toolchain.env';config.write_text(''.join('export '+k+'='+shlex.quote(str(v))+'\n' for k,v in paths.items()))
os.chmod(config,0o600)
(local/'toolchain.json').write_text(json.dumps({k:str(v) for k,v in paths.items()},indent=2)+'\n')
print('Configured local toolchain; no files copied from SDK/JDK; no device operations.')
