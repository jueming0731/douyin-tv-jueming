#!/bin/bash
# Builds the prepared personal carplay TV copy. This script never connects to a device.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
# Optional per-machine tool settings; never committed.
if [ -f "$ROOT/.local/toolchain.env" ]; then source "$ROOT/.local/toolchain.env"; fi
PROJECT="$ROOT/work/carplay-tv-hook"
UNSIGNED="${TV_UNSIGNED:-0}"
if [[ "$UNSIGNED" != 0 && "$UNSIGNED" != 1 ]]; then echo "TV_UNSIGNED must be 0 or 1" >&2; exit 1; fi
DEFAULT_OUTPUT="$ROOT/outputs/抖音tv版 for 决明-tv6.7.apk"
if [ "$UNSIGNED" = 1 ]; then DEFAULT_OUTPUT="$ROOT/outputs/抖音tv版 for 决明-tv6.7-unsigned.apk"; fi
OUTPUT_APK="${TV_APK_OUTPUT:-$DEFAULT_OUTPUT}"
export JAVA_HOME="${JAVA_HOME:-$ROOT/work/toolchains/jdk-17.0.21+9/Contents/Home}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_SDK_ROOT:-$ROOT/work/android-sdk}"
APKTOOL_JAR="${APKTOOL_JAR:-$ROOT/work/toolchains/apktool.jar}"
KEYSTORE="${TV_KEYSTORE:-$ROOT/.local/signing/tv-debug.keystore}"
if [ "$UNSIGNED" = 0 ] && [ ! -f "$KEYSTORE" ]; then echo "Missing existing signing key: $KEYSTORE. Use TV_UNSIGNED=1 for an unsigned build." >&2; exit 1; fi
export TV_STORE_PASSWORD="${TV_STORE_PASSWORD:-android}"
export TV_KEY_PASSWORD="${TV_KEY_PASSWORD:-android}"
TOOLS="$SDK/build-tools/34.0.0"
BUILD_DIR="$(mktemp -d "$PROJECT/build-tv6.7.XXXXXX")"
mkdir -p "$BUILD_DIR/classes" "$BUILD_DIR/dex" "$ROOT/outputs" "$(dirname "$OUTPUT_APK")"
python3 - "$PROJECT" "$BUILD_DIR/source-before.json" <<'PYSNAPSHOT'
import sys,json,hashlib
from pathlib import Path
project=Path(sys.argv[1])
Path(sys.argv[2]).write_text(json.dumps({str(p.relative_to(project)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted((project/'src').rglob('*.java'))}))
PYSNAPSHOT
javac -encoding UTF-8 --release 8 -classpath "$SDK/platforms/android-34/android.jar" -d "$BUILD_DIR/classes" "$PROJECT"/src/org/tv/douyin/patch/*.java
jar cf "$BUILD_DIR/hook.jar" -C "$BUILD_DIR/classes" .
"$TOOLS/d8" --lib "$SDK/platforms/android-34/android.jar" --min-api 21 --output "$BUILD_DIR/dex" "$BUILD_DIR/hook.jar"
java -jar "$APKTOOL_JAR" b -f "$ROOT/work/carplay-tv-patch" -o "$BUILD_DIR/rebuilt-final.apk"
python3 - "$BUILD_DIR/rebuilt-final.apk" "$BUILD_DIR/dex/classes.dex" "$PROJECT" "$BUILD_DIR/source-before.json" <<'PY'
import sys,zipfile,struct,hashlib,json
from pathlib import Path
if list(Path(sys.argv[2]).parent.glob('classes[2-9]*.dex')):raise SystemExit('Helper overflow: additional DEX files need packaging')
with zipfile.ZipFile(sys.argv[1],'a') as z:
 if 'classes7.dex' in z.namelist():raise SystemExit('Unexpected existing helper DEX')
 z.write(sys.argv[2],'classes7.dex')
 for name in z.namelist():
  if name.startswith('classes') and name.endswith('.dex'):
   assert struct.unpack_from('<I',z.read(name),88)[0]<=65536,name
 assert z.read('assets/tv/MaterialIconsOutlined-Regular.otf')[:4] == b'OTTO','Missing icon font'
project=Path(sys.argv[3])
source_before=json.loads(Path(sys.argv[4]).read_text())
source_after={str(p.relative_to(project)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted((project/'src').rglob('*.java'))}
assert source_before==source_after,'Source changed during build; discard this APK and rebuild'
manifest={'base_sha256':hashlib.sha256(Path(sys.argv[1]).read_bytes()).hexdigest(),'helper_dex_sha256':hashlib.sha256(Path(sys.argv[2]).read_bytes()).hexdigest(),'source_sha256':source_before,'scope':'Full build from prepared decoded APK, current assets and current Java extensions'}
(project/'source-manifest-tv6.7.json').write_text(json.dumps(manifest,indent=2)+'\n')
PY
"$TOOLS/zipalign" -f 4 "$BUILD_DIR/rebuilt-final.apk" "$BUILD_DIR/aligned-final.apk"
FINAL_APK="$BUILD_DIR/aligned-final.apk"
if [ "$UNSIGNED" = 0 ]; then
  "$TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass env:TV_STORE_PASSWORD --key-pass env:TV_KEY_PASSWORD --out "$BUILD_DIR/signed-tv6.7.apk" "$FINAL_APK"
  FINAL_APK="$BUILD_DIR/signed-tv6.7.apk"
  "$TOOLS/apksigner" verify "$FINAL_APK" > "$PROJECT/signature-final.log" 2>&1
fi
"$TOOLS/aapt" dump badging "$FINAL_APK" > "$PROJECT/badging-final.txt"

python3 - "$PROJECT/badging-final.txt" <<'PYVERIFY'
import sys,re
s=open(sys.argv[1]).read().splitlines()[0]
assert "name='org.tv.douyin.carplay'" in s,s
assert "versionCode='9902014'" in s,s
assert "versionName='9.9.2002-tv.6.7'" in s,s
print('Package and tv6.7 version verified')
PYVERIFY

mv "$FINAL_APK" "$OUTPUT_APK"
printf "Built and package-verified (TV_UNSIGNED=%s): %s\n" "$UNSIGNED" "$OUTPUT_APK"
