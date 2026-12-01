#!/bin/zsh
# Make the Google Play upload key — once, ever. Run it yourself in a terminal: it asks for a password
# you choose (it's typed here and stays on this Mac), makes the key in ~/.keys, and writes
# keystore.properties (git-ignored) so release builds are signed with it. Back the key file and its
# password up somewhere safe: every update of the app must be signed with this same key.
set -euo pipefail
cd "$(dirname "$0")/.."
KEYTOOL=/opt/homebrew/opt/openjdk@17/bin/keytool
KEY="$HOME/.keys/mushaf-warsh-upload.jks"

if [[ -e "$KEY" ]]; then
    echo "The upload key already exists: $KEY"
    echo "Keep using it — never make a second one."
    exit 1
fi
mkdir -p "$HOME/.keys"
chmod 700 "$HOME/.keys"

read -rs "PASS?Choose a password for the upload key (at least 8 characters): "; echo
read -rs "AGAIN?Type it again: "; echo
if [[ "$PASS" != "$AGAIN" || ${#PASS} -lt 8 ]]; then
    echo "The two didn't match, or it's shorter than 8 characters. Nothing was made."
    exit 1
fi

export UPLOAD_KEY_PASS="$PASS"
"$KEYTOOL" -genkeypair -keystore "$KEY" -storetype PKCS12 -alias upload \
    -keyalg RSA -keysize 4096 -validity 10000 \
    -dname "CN=Abdelillah, O=Mushaf Warsh" \
    -storepass:env UPLOAD_KEY_PASS -keypass:env UPLOAD_KEY_PASS
chmod 600 "$KEY"

umask 077
cat > keystore.properties <<PROPS
storeFile=$KEY
storePassword=$PASS
keyAlias=upload
keyPassword=$PASS
PROPS

echo
echo "Made the upload key: $KEY"
echo "Release builds now sign with it. Back up that file and its password now."
