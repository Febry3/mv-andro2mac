#!/bin/bash
set -euo pipefail

CERT_NAME="${TRAY_SIGN_IDENTITY:-Tray Local Signing}"

if security find-identity -v -p codesigning | grep -Fq "\"$CERT_NAME\""; then
    echo "Local code-signing certificate '$CERT_NAME' already exists."
    exit 0
fi

echo "Creating self-signed local code-signing certificate '$CERT_NAME'..."
echo "macOS may ask for your login password once to trust it for local code signing."

TMPDIR_CERT="$(mktemp -d)"
trap 'rm -rf "$TMPDIR_CERT"' EXIT

cat > "$TMPDIR_CERT/cert.conf" <<EOF
[req]
distinguished_name = req_distinguished_name
x509_extensions = v3_codesign
prompt = no

[req_distinguished_name]
CN = $CERT_NAME

[v3_codesign]
keyUsage = digitalSignature
extendedKeyUsage = codeSigning
basicConstraints = CA:FALSE
EOF

openssl req -x509 -newkey rsa:4096 -sha256 -days 3650 -nodes \
    -config "$TMPDIR_CERT/cert.conf" \
    -keyout "$TMPDIR_CERT/key.pem" \
    -out "$TMPDIR_CERT/cert.pem" 2>/dev/null

PASS="tray-local-import"
openssl pkcs12 -export \
    -out "$TMPDIR_CERT/identity.p12" \
    -inkey "$TMPDIR_CERT/key.pem" \
    -in "$TMPDIR_CERT/cert.pem" \
    -passout "pass:$PASS"

KEYCHAIN="$HOME/Library/Keychains/login.keychain-db"
security import "$TMPDIR_CERT/identity.p12" \
    -k "$KEYCHAIN" \
    -P "$PASS" \
    -T /usr/bin/codesign

security add-trusted-cert -r trustRoot -p codeSign -k "$KEYCHAIN" "$TMPDIR_CERT/cert.pem"

echo ""
echo "Created and trusted '$CERT_NAME' in your Login Keychain."
echo "Every local build of Tray.app will now share the same signature, keeping"
echo "Keychain ACLs and Local Network permissions stable across rebuilds."
