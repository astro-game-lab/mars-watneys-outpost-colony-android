#!/usr/bin/env bash
set -euo pipefail
mkdir -p captures
# The official emulator may require an explicit TCG opt-in when KVM is absent.
if [[ "${EMULATOR_ACCEL:-on}" == off ]]; then export ANDROID_I_WANT_MY_TCG=yes; fi
export XDG_RUNTIME_DIR="${RUNNER_TEMP:-/tmp}/colony-emulator-runtime"
mkdir -p "$XDG_RUNTIME_DIR"; chmod 700 "$XDG_RUNTIME_DIR"
avd_dir="${ANDROID_AVD_HOME:-${ANDROID_USER_HOME:-$HOME/.android}/avd}/colony-ci.avd"
if [[ -f "$avd_dir/config.ini" ]]; then sed -i -E 's/^disk\.dataPartition\.size[[:space:]]*=.*/disk.dataPartition.size = 2048M/' "$avd_dir/config.ini"; fi
adb start-server
emulator -avd colony-ci -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics -gpu swiftshader_indirect -accel "${EMULATOR_ACCEL:-on}" -memory 2048 -cores 2 -partition-size 2048 > captures/emulator.log 2>&1 &
emu=$!
cleanup() {
  timeout 10 adb pull /sdcard/Android/data/com.astrogamelab.colony.android/files/qa captures/ >/dev/null 2>&1 || true
  timeout 10 adb pull /sdcard/Android/media/com.astrogamelab.colony.android captures/ >/dev/null 2>&1 || true
  timeout 10 adb logcat -d -t 500 > captures/logcat.txt 2>&1 || true
  timeout 10 adb emu kill >/dev/null 2>&1 || true
  kill "$emu" 2>/dev/null || true
}
trap cleanup EXIT
booted=0
for i in $(seq 1 90); do
  if [[ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]]; then booted=1; break; fi
  if ! kill -0 "$emu" 2>/dev/null || grep -q 'Unknown AVD name\|PANIC:\|Could not initialize KVM' captures/emulator.log; then cat captures/emulator.log; exit 1; fi
  sleep 3
done
[[ "$booted" == 1 ]] || { tail -100 captures/emulator.log; exit 1; }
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
