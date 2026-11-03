#!/bin/bash
# Rebuild Java-only extensions over a locally built tv6.1 base; never contacts a device.
# Use build-offline.sh whenever decoded smali/resources have changed.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
PROJECT="$ROOT/work/carplay-tv-hook"
BASE_APK="${1:?Pass a verified local tv6.1 rebuilt-final.apk}"
export JAVA_HOME="$ROOT/work/toolchains/jdk-17.0.21+9/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
TOOLS="$ROOT/work/android-sdk/build-tools/34.0.0"
ANDROID_JAR="$ROOT/work/android-sdk/platforms/android-34/android.jar"
BUILD_DIR="$(mktemp -d "$PROJECT/repack-tv6.1.XXXXXX")"
mkdir -p "$BUILD_DIR/classes" "$BUILD_DIR/dex"
"$TOOLS/aapt" dump badging "$BASE_APK" > "$BUILD_DIR/base-badging.txt"
python3 - "$BUILD_DIR/base-badging.txt" <<'PY'
import sys
s=open(sys.argv[1]).read().splitlines()[0]
assert "name='org.tv.douyin.carplay'" in s and "versionCode='9902008'" in s and "versionName='9.9.2002-tv.6.1'" in s,s
PY
javac --release 8 -classpath "$ANDROID_JAR" -d "$BUILD_DIR/classes" "$PROJECT"/src/org/tv/douyin/patch/*.java
jar cf "$BUILD_DIR/hook.jar" -C "$BUILD_DIR/classes" .
"$TOOLS/d8" --lib "$ANDROID_JAR" --min-api 21 --output "$BUILD_DIR/dex" "$BUILD_DIR/hook.jar"
python3 - "$BASE_APK" "$BUILD_DIR/dex/classes.dex" "$BUILD_DIR/repacked.apk" "$PROJECT" "$BUILD_DIR" <<'PY'
import sys,zipfile,hashlib,json,struct
from pathlib import Path
base,helper,target,project,build=map(Path,sys.argv[1:])
assert len(list(helper.parent.glob('classes*.dex')))==1,'Extra helper DEX must be packaged'
with zipfile.ZipFile(base) as src,zipfile.ZipFile(target,'w') as out:
    names=src.namelist();assert names.count('classes7.dex')==1
    for asset in (project.parent/'carplay-tv-patch/assets/tv').iterdir():
        if asset.is_file():assert src.read('assets/tv/'+asset.name)==asset.read_bytes(),asset
    for info in src.infolist():out.writestr(info,helper.read_bytes() if info.filename=='classes7.dex' else src.read(info.filename))
with zipfile.ZipFile(base) as old,zipfile.ZipFile(target) as new:
    for name in old.namelist():
        if name!='classes7.dex':assert old.read(name)==new.read(name),name
    for name in new.namelist():
        if name.startswith('classes') and name.endswith('.dex'):assert struct.unpack_from('<I',new.read(name),88)[0]<=65536,name
manifest={'base_sha256':hashlib.sha256(base.read_bytes()).hexdigest(),'helper_dex_sha256':hashlib.sha256(helper.read_bytes()).hexdigest(),'source_sha256':{str(p.relative_to(project)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted((project/'src').rglob('*.java'))},'scope':'All non-helper APK entries verified byte-identical to local tv6.1 base'}
(build/'source-manifest.json').write_text(json.dumps(manifest,indent=2)+'\n')
PY
"$TOOLS/zipalign" -f 4 "$BUILD_DIR/repacked.apk" "$BUILD_DIR/aligned.apk"
"$TOOLS/apksigner" sign --ks "$ROOT/work/douyin-lite/build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$BUILD_DIR/signed.apk" "$BUILD_DIR/aligned.apk"
"$TOOLS/apksigner" verify "$BUILD_DIR/signed.apk"
"$TOOLS/aapt" dump badging "$BUILD_DIR/signed.apk" > "$PROJECT/badging-final.txt"
mv "$BUILD_DIR/signed.apk" "$ROOT/outputs/抖音车机遥控整合版-tv6.1.apk"
cp "$BUILD_DIR/source-manifest.json" "$PROJECT/source-manifest-tv6.1.json"
printf 'Built current helpers and verified: %s\n' "$ROOT/outputs/抖音车机遥控整合版-tv6.1.apk"
