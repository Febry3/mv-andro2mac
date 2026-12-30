#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."

./scripts/build-app.sh release

TARGET="/Applications/Tray.app"
echo "Installing to $TARGET..."
pkill -x Tray 2>/dev/null || true
rm -rf "$TARGET"
cp -R "build/Tray.app" "$TARGET"

echo "Installed $TARGET (built locally, no quarantine flag)."
open "$TARGET"
