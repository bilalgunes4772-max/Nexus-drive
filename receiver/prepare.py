#!/usr/bin/env python3
"""Build a separate, attributed Nexus receiver experiment from the pinned engine."""
from pathlib import Path
import subprocess, sys, re
root = Path(sys.argv[1]).resolve()
old = "com.andrerinas.headunitrevived"
new = "com.nexusdrive.receiver"
# Keep engine namespace and all protocol classes. Isolate installed app identity and permissions.
files = subprocess.run(["git", "grep", "-Il", "-F", old, "--", "app", "contract"], cwd=root, capture_output=True, text=True, check=True).stdout.splitlines()
for name in files:
    p = root / name
    s = p.read_text(encoding="utf-8")
    p.write_text(s.replace(old, new), encoding="utf-8")
build = root / "app/build.gradle.kts"
assert 'applicationId = "' + new + '"' in build.read_text()
# Distinct test launcher label, not a claim of a completed custom projection UI.
for p in (root / "app/src").glob("*/res/values*/strings.xml"):
    s = p.read_text(encoding="utf-8")
    s2 = re.sub(r'(<string name="(?:title|app_name)"[^>]*>)[^<]*(</string>)', r'\g<1>Nexus Drive Receiver\2', s)
    if s != s2:
        p.write_text(s2, encoding="utf-8")
# Muted single-accent palette for the receiver's own home, not Google's projected surface.
palette = {"home_panel":"#151C27","home_tile":"#202A38","home_tile_pressed":"#344761","home_usb":"#355685","home_wifi":"#355685","home_self":"#355685","home_apps_tile":"#243449","home_apps_tile_pressed":"#344761"}
for p in (root / "app/src/main/res").glob("values*/colors.xml"):
    s = p.read_text(encoding="utf-8")
    for key, color in palette.items():
        s = re.sub(r'(<color name="' + key + r'">)[^<]*(</color>)', lambda m: m[1]+color+m[2], s)
    p.write_text(s, encoding="utf-8")
(root / "NEXUS_MODIFICATIONS.md").write_text("""# Nexus Drive Receiver — integration experiment
Based on Open Headunit by Andre Knieriem and contributors, including Michael Reid's original work.
Upstream: https://github.com/andreknieriem/open-headunit
Pinned revision: cc94fb39645516118ef29603c63e5a9b4a6f4fd4
License: GNU AGPL v3. Preserve upstream notices and LICENSE.
Changes: separate app identity, launcher label, muted receiver home palette.
This is not yet the approved Nexus cockpit. The phone renders the actual Android Auto UI.
No ZLink launch is required by the receiver's native Android Auto path.
No claim of Google certification, stability, or vehicle compatibility.
""", encoding="utf-8")
print("Receiver source prepared; original attribution retained.")
