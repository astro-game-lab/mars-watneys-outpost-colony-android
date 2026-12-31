#!/usr/bin/env bash
set -euo pipefail
mkdir -p captures
emulator -avd colony-ci -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -accel "${EMULATOR_ACCEL:-on}" > captures/emulator.log 2>&1 &
emu=$!
cleanup() {
  adb logcat -d -t 500 > captures/logcat.txt 2>&1 || true
  adb emu kill >/dev/null 2>&1 || true
  kill "$emu" 2>/dev/null || true
}
trap cleanup EXIT
timeout 420 adb wait-for-device
for i in $(seq 1 300); do
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  if ! kill -0 "$emu" 2>/dev/null; then cat captures/emulator.log; exit 1; fi
  sleep 2
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
adb shell wm size "$SIZE"
adb shell wm density "$DENSITY"
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell input keyevent KEYCODE_WAKEUP
adb shell input keyevent KEYCODE_MENU
adb shell getprop ro.build.version.sdk > captures/api.txt
adb shell pm list features > captures/features.txt
if [[ "$DEVICE" == google-tv ]]; then grep -q android.software.leanback captures/features.txt; fi
./gradlew --no-daemon :app:connectedDebugAndroidTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n com.astrogamelab.colony.android/.MainActivity
sleep 2
adb exec-out screencap -p > captures/qualification.png
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' > captures/activity.txt || true
adb shell input keyevent KEYCODE_DPAD_CENTER
sleep 1
adb exec-out screencap -p > captures/qualification-activated.png
