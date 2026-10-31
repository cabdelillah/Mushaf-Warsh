#!/bin/zsh
# Build the Mac app (Release) and install it as /Applications/Mushaf.app — the one copy to use.
# Builds go to iosApp/build/dd.noindex: Spotlight and Launchpad skip ".noindex" folders.
set -euo pipefail
cd "$(dirname "$0")/../iosApp"
xcodegen generate --quiet
xcodebuild -project Mushaf.xcodeproj -scheme MushafmacOS -configuration Release \
    -destination 'platform=macOS' -derivedDataPath build/dd.noindex build | grep -E 'error:|BUILD (SUCCEEDED|FAILED)'
pkill -f '/Applications/Mushaf.app/' 2>/dev/null || true    # close the installed copy if it's open
rm -rf /Applications/Mushaf.app
ditto build/dd.noindex/Build/Products/Release/Mushaf.app /Applications/Mushaf.app
echo "Installed /Applications/Mushaf.app"
