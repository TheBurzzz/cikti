#!/usr/bin/env bash
# Android SDK'yı (platform 35, build-tools 35.0.0) kurar. Kullanım: araclar/sdk-kur.sh [hedef_klasor]
set -euo pipefail
HEDEF="${1:-$HOME/android-sdk}"
mkdir -p "$HEDEF" && cd "$HEDEF"
if [ ! -x cmdline-tools/latest/bin/sdkmanager ]; then
  SURUM=$(curl -s https://dl.google.com/android/repository/repository2-3.xml \
    | grep -o 'commandlinetools-linux-[0-9]*_latest.zip' | sort -t- -k3 -n | uniq | tail -1)
  curl -s -o clt.zip "https://dl.google.com/android/repository/$SURUM"
  mkdir -p cmdline-tools && unzip -q -o clt.zip -d cmdline-tools
  rm -rf cmdline-tools/latest && mv cmdline-tools/cmdline-tools cmdline-tools/latest && rm clt.zip
fi
yes | cmdline-tools/latest/bin/sdkmanager --sdk_root="$HEDEF" --licenses >/dev/null 2>&1 || true
cmdline-tools/latest/bin/sdkmanager --sdk_root="$HEDEF" "platform-tools" "platforms;android-35" "build-tools;35.0.0" >/dev/null
echo "SDK hazır: $HEDEF  (export ANDROID_HOME=$HEDEF)"
