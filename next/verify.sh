#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-only
set -euo pipefail
dir=${1:?Gradle project}
out=${2:?verification directory}
mkdir -p "$out"
apk="$out/Nexus-Drive-Next.apk"
cp "$dir/app/build/outputs/apk/debug/app-debug.apk" "$apk"
bt="$ANDROID_HOME/build-tools/37.0.0"
"$bt/apksigner" verify --verbose --print-certs "$apk" | tee "$out/signature.txt"
"$bt/aapt" dump badging "$apk" > "$out/badging.txt"
grep "^package: name='com.nexusdrive.next.testdrive'" "$out/badging.txt"
grep "^launchable-activity: name='com.nexusdrive.next.DriveActivity'" "$out/badging.txt"
grep '^native-code:' "$out/badging.txt"
"$bt/aapt" dump xmltree "$apk" AndroidManifest.xml > "$out/manifest.txt"
grep -F 'com.andrerinas.openheadunit.aap.AapProjectionActivity' "$out/manifest.txt"
grep -F 'com.carlink.core.entry.SystemEventReceiver' "$out/manifest.txt"
if grep -E 'android.permission.(REQUEST_INSTALL_PACKAGES|ACCESS_SUPERUSER)|com.carlink.core.entry.UsbRouterActivity' "$out/manifest.txt"; then exit 1; fi
(cd "$out" && sha256sum Nexus-Drive-Next.apk > SHA256SUMS && cat SHA256SUMS)
python3 - "$dir" <<'PY'
import sys, xml.etree.ElementTree as ET
from pathlib import Path
for module in ['app','carlink-core']:
    suites = [ET.parse(x).getroot() for x in (Path(sys.argv[1])/module/'build/test-results/testDebugUnitTest').glob('TEST-*.xml')]
    totals = {key: sum(int(s.get(key, '0')) for s in suites) for key in ('tests','failures','errors','skipped')}
    print(module, totals)
    assert totals['tests'] > totals['skipped'] and not totals['failures'] and not totals['errors']
PY
