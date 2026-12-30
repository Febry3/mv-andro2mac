#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."

CONFIG="${1:-release}"
swift build -c "$CONFIG" --product Tray

APP="build/Tray.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp ".build/$CONFIG/Tray" "$APP/Contents/MacOS/Tray"
if [[ "$CONFIG" == "release" ]]; then
    strip -x "$APP/Contents/MacOS/Tray"
fi
cp Support/Info.plist "$APP/Contents/Info.plist"

CERT_NAME="${TRAY_SIGN_IDENTITY:-Tray Local Signing}"
SIGN_ID="-"
if security find-identity -v -p codesigning 2>/dev/null | grep -Fq "\"$CERT_NAME\""; then
    SIGN_ID="$CERT_NAME"
    echo "Signing with local certificate: $SIGN_ID"
else
    echo "Signing ad-hoc (-). Tip: run ./scripts/setup-local-cert.sh once so rebuilds keep stable Keychain and Local Network permissions."
fi

codesign \
    --force \
    --sign "$SIGN_ID" \
    --identifier dev.febry.tray \
    --entitlements Support/Tray.entitlements \
    "$APP"

echo "Built $APP"
codesign --display --entitlements - "$APP" 2>/dev/null || true
