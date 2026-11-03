#!/bin/sh
# Headless local emulator only. Never connects to a network/physical Android device.
set -eu
here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
workspace=$(CDPATH= cd -- "$here/../.." && pwd)
export ANDROID_SDK_ROOT="$workspace/work/android-sdk"
export ANDROID_HOME="$ANDROID_SDK_ROOT"
export ANDROID_AVD_HOME="$workspace/work/android-avd"
exec "$ANDROID_SDK_ROOT/emulator/emulator" -avd TCL1080_API30 -port 5554 \
  -no-snapshot -no-boot-anim -no-window -gpu swiftshader -no-audio
