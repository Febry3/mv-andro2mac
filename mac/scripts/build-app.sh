#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."

CONFIG="${1:-release}"
swift build -c "$CONFIG" --product Tray

APP="build/Tray.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp ".build/$CONFIG/Tray" "$APP/Contents/MacOS/Tray"
cp Support/Info.plist "$APP/Contents/Info.plist"

codesign \
    --force \
    --sign - \
    --identifier dev.febry.tray \
    --entitlements Support/Tray.entitlements \
    "$APP"

echo "Built $APP"
codesign --display --entitlements - "$APP" 2>/dev/null || true
