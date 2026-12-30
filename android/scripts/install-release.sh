#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -z "${JAVA_HOME:-}" ]]; then
    for candidate in \
        "/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home" \
        "/Applications/Android Studio.app/Contents/jbr/Contents/Home"; do
        if [[ -x "$candidate/bin/java" ]]; then
            export JAVA_HOME="$candidate"
            break
        fi
    done
fi

if [[ ! -f "keystore.properties" ]]; then
    echo "No keystore.properties found. Running ./scripts/setup-keystore.sh first..."
    ./scripts/setup-keystore.sh
fi

./gradlew assembleRelease

APK="app/build/outputs/apk/release/app-release.apk"
if [[ ! -f "$APK" ]]; then
    echo "Release APK not found at $APK" >&2
    exit 1
fi

echo "Built hardened release APK: $APK"
if command -v adb >/dev/null 2>&1; then
    DEVICES="$(adb devices | awk 'NR>1 && $2=="device" {print $1}')"
    if [[ -n "$DEVICES" ]]; then
        echo "Installing onto connected Android device via adb..."
        adb install -r "$APK"
        echo "Installed Tray cleanly over adb (no Play Store, no 'Install unknown apps' needed)."
    else
        echo "No adb device connected. Connect via USB or Wireless Debugging, then run:"
        echo "  adb install -r android/$APK"
    fi
else
    echo "adb not found on PATH. Install Android platform-tools and run: adb install -r android/$APK"
fi
