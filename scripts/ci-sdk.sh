#!/usr/bin/env bash
set -euo pipefail
sdk="${RUNNER_TEMP:?}/colony-android-sdk"
archive="${RUNNER_TEMP}/colony-cmdline-tools.zip"
mkdir -p "$sdk/cmdline-tools/19.0" "${RUNNER_TEMP}/colony-cmdline"
curl -fsSL --retry 3 --max-time 240 https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip -o "$archive"
echo "5fdcc763663eefb86a5b8879697aa6088b041e70  $archive" | sha1sum -c -
unzip -q "$archive" -d "${RUNNER_TEMP}/colony-cmdline"
cp -a "${RUNNER_TEMP}/colony-cmdline/cmdline-tools/." "$sdk/cmdline-tools/19.0/"
export ANDROID_HOME="$sdk" ANDROID_SDK_ROOT="$sdk" PATH="$sdk/cmdline-tools/19.0/bin:$sdk/platform-tools:$sdk/emulator:$PATH"
printf 'ANDROID_HOME=%s\nANDROID_SDK_ROOT=%s\n' "$sdk" "$sdk" >> "$GITHUB_ENV"
printf '%s\n' "$sdk/cmdline-tools/19.0/bin" "$sdk/platform-tools" "$sdk/emulator" >> "$GITHUB_PATH"
# sdkmanager exits normally when all development SDK licenses have been accepted.
set +o pipefail
yes | sdkmanager --sdk_root="$sdk" --licenses > /dev/null
set -o pipefail
sdkmanager --sdk_root="$sdk" 'platforms;android-36' 'build-tools;35.0.0' 'platform-tools' "$@"
