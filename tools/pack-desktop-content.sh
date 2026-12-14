#!/bin/zsh
# Pack the desktop app's content (Qur'an data, Warsh font, pages, reciter photos — local only, never in
# git) into one zip for the Windows build on GitHub (.github/workflows/windows.yml), encrypted, since
# the repository is public: dist/app-content.zip.enc, which only the build can open.
#
# The key lives at ~/.keys/mushaf-content.key (made the first time) and, for the build, in the
# repository secret CONTENT_KEY. The first time:
#   gh secret set CONTENT_KEY < ~/.keys/mushaf-content.key
#   gh release create desktop-content --prerelease --title "Desktop app content (encrypted)" --notes "" dist/app-content.zip.enc
# To replace it later:
#   gh release upload desktop-content dist/app-content.zip.enc --clobber
set -euo pipefail
cd "$(dirname "$0")/.."
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew -q :desktopApp:gatherContent
mkdir -p dist
rm -f dist/app-content.zip dist/app-content.zip.enc
(cd desktopApp/build/app-content/common && zip -qr -X ../../../../dist/app-content.zip .)

KEY=~/.keys/mushaf-content.key
if [[ ! -f $KEY ]]; then
  mkdir -p ~/.keys
  (umask 077 && openssl rand -hex 32 | tr -d '\n' > $KEY)
  echo "Made a new key at $KEY — set it as the CONTENT_KEY secret (see the top of this script)."
fi
openssl enc -aes-256-cbc -pbkdf2 -salt -in dist/app-content.zip -out dist/app-content.zip.enc -pass file:$KEY
openssl enc -d -aes-256-cbc -pbkdf2 -in dist/app-content.zip.enc -pass file:$KEY | cmp - dist/app-content.zip
ls -lh dist/app-content.zip dist/app-content.zip.enc
