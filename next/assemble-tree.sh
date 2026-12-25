#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-only
# Only edit a separate build tree. Neither git checkout is modified.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
engine=${1:?pass CarLink git checkout}
dest=${2:?pass a new output directory}
rev=48e36ed07a1561d0fb1a5ad6c988e00d6e9cb4bd
test "$(git -C "$engine" rev-parse HEAD)" = "$rev" || { echo "Unexpected CarLink revision" >&2; exit 1; }
mkdir "$dest"
git -C "$engine" archive "$rev" -- build.gradle.kts gradle gradlew gradlew.bat \
  LICENSE README.md carlink-core vendor scripts docs | tar -xf - -C "$dest"
git -C "$engine" show HEAD:gradle.properties | grep -v '^carlink\.\(applicationId\|debugApplicationIdSuffix\)=' > "$dest/gradle.properties"
printf '\ncarlink.applicationId=com.nexusdrive.next\ncarlink.debugApplicationIdSuffix=.testdrive\n' >> "$dest/gradle.properties"
cp -R "$here/app" "$here/settings.gradle.kts" "$dest/"
# One reviewed API addition to the pinned core. Fail closed on source drift.
patch --directory="$dest" --batch --forward --fuzz=0 -p1 < "$here/refresh-probe.patch"
mv "$dest/README.md" "$dest/CarLink-README.md"
if [ -f "$here/README.md" ]; then cp "$here/README.md" "$dest/"; fi
licenses="$dest/app/src/main/assets/licenses"
mkdir -p "$licenses"
cp "$dest/vendor/diauto/LICENSE" "$licenses/AGPL-3.0.txt"
cp "$dest/vendor/diplay/LICENSE" "$licenses/GPL-3.0.txt"
chmod +x "$dest/gradlew"
