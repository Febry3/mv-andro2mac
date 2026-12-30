#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."

PROPS_FILE="keystore.properties"
LEGACY_CREDS="$HOME/.android/tray-release-credentials.txt"
KEYSTORE_DIR="$HOME/.tray"
KEYSTORE_FILE="$KEYSTORE_DIR/android-release.jks"
KEY_ALIAS="tray-release"

if [[ -f "$PROPS_FILE" ]]; then
    echo "Release signing already configured in android/$PROPS_FILE."
    exit 0
fi

# Reuse the existing project release keystore if present so updates preserve
# installed app data and Keystore pairings without uninstalling.
if [[ -f "$LEGACY_CREDS" ]]; then
    LEGACY_STORE="$(awk -F= '$1=="keystore" {sub(/^[^=]*=/,""); print}' "$LEGACY_CREDS")"
    LEGACY_ALIAS="$(awk -F= '$1=="alias" {sub(/^[^=]*=/,""); print}' "$LEGACY_CREDS")"
    LEGACY_STOREPASS="$(awk -F= '$1=="storePassword" {sub(/^[^=]*=/,""); print}' "$LEGACY_CREDS")"
    LEGACY_KEYPASS="$(awk -F= '$1=="keyPassword" {sub(/^[^=]*=/,""); print}' "$LEGACY_CREDS")"
    if [[ -n "$LEGACY_STORE" && -f "$LEGACY_STORE" ]]; then
        cat > "$PROPS_FILE" <<EOF
storeFile=$LEGACY_STORE
storePassword=$LEGACY_STOREPASS
keyAlias=$LEGACY_ALIAS
keyPassword=$LEGACY_KEYPASS
EOF
        chmod 600 "$PROPS_FILE"
        echo "Configured android/$PROPS_FILE using existing release keystore at $LEGACY_STORE."
        exit 0
    fi
fi

if [[ -z "${JAVA_HOME:-}" ]]; then
    for candidate in \
        "/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home" \
        "/Applications/Android Studio.app/Contents/jbr/Contents/Home"; do
        if [[ -x "$candidate/bin/keytool" ]]; then
            export JAVA_HOME="$candidate"
            break
        fi
    done
fi

KEYTOOL="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"

mkdir -p "$KEYSTORE_DIR"
chmod 700 "$KEYSTORE_DIR"

PASS="$(openssl rand -base64 24 | tr -d '/+=' | head -c 24)"

if [[ ! -f "$KEYSTORE_FILE" ]]; then
    echo "Generating personal RSA-4096 Android release keystore at $KEYSTORE_FILE..."
    "$KEYTOOL" -genkeypair -v \
        -keystore "$KEYSTORE_FILE" \
        -storetype PKCS12 \
        -keyalg RSA \
        -keysize 4096 \
        -validity 10000 \
        -alias "$KEY_ALIAS" \
        -storepass "$PASS" \
        -keypass "$PASS" \
        -dname "CN=Tray Personal, OU=Local, O=Tray"
    chmod 600 "$KEYSTORE_FILE"
fi

cat > "$PROPS_FILE" <<EOF
storeFile=$KEYSTORE_FILE
storePassword=$PASS
keyAlias=$KEY_ALIAS
keyPassword=$PASS
EOF
chmod 600 "$PROPS_FILE"

echo ""
echo "Configured personal Android release signing in android/keystore.properties (gitignored)."
echo "Keep a backup of $KEYSTORE_FILE if you want future updates to preserve pairing."
