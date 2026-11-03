#!/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
if [ -f "$ROOT/.local/toolchain.env" ]; then source "$ROOT/.local/toolchain.env"; fi
export JAVA_HOME="${JAVA_HOME:-$ROOT/work/toolchains/jdk-17.0.21+9/Contents/Home}"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$ROOT/.local/gradle-cache}"
export PATH="$JAVA_HOME/bin:$PATH"
bash "$ROOT/gradlew" -p "$ROOT/work/carplay-tv-qa" test --console=plain "$@"
