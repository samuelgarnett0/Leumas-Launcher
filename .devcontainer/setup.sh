#!/usr/bin/env bash
# Installs the Android SDK this project builds with.
set -euo pipefail
sdk="${ANDROID_HOME:-$HOME/android-sdk}"
if [ ! -x "$sdk/cmdline-tools/latest/bin/sdkmanager" ]; then
  tmp="$(mktemp -d)"
  curl -fsSL -o "$tmp/tools.zip" https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
  mkdir -p "$sdk/cmdline-tools"
  unzip -q "$tmp/tools.zip" -d "$tmp"
  mv "$tmp/cmdline-tools" "$sdk/cmdline-tools/latest"
  rm -rf "$tmp"
fi
# `yes` is cut off by sdkmanager finishing, which isn't a failure.
set +o pipefail
yes | "$sdk/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$sdk" --licenses > /dev/null
set -o pipefail
"$sdk/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$sdk" "platform-tools" "platforms;android-36" "build-tools;36.0.0"
echo "sdk.dir=$sdk" > local.properties
echo "Ready. Build with: ./gradlew assembleDebug"
