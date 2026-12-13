#!/usr/bin/env python3
"""Build Nexus Drive from the pinned, attributed Android Auto receiver engine."""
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
    s2 = re.sub(r'(<string name="(?:title|app_name)"[^>]*>)[^<]*(</string>)', r'\g<1>Nexus Drive\2', s)
    if s != s2:
        p.write_text(s2, encoding="utf-8")
# Muted single-accent palette for the receiver's own home, not Google's projected surface.
palette = {"home_panel":"#151C27","home_tile":"#202A38","home_tile_pressed":"#344761","home_usb":"#355685","home_wifi":"#355685","home_self":"#355685","home_apps_tile":"#243449","home_apps_tile_pressed":"#344761"}
for p in (root / "app/src/main/res").glob("values*/colors.xml"):
    s = p.read_text(encoding="utf-8")
    for key, color in palette.items():
        s = re.sub(r'(<color name="' + key + r'">)[^<]*(</color>)', lambda m: m[1]+color+m[2], s)
    p.write_text(s, encoding="utf-8")

# First-run defaults: native wireless transport, last-session reconnect, useful clock.
settings = root / "app/src/main/java/com/andrerinas/openheadunit/utils/Settings.kt"
s = settings.read_text(encoding="utf-8")
for old_value, new_value in [
    ('prefs.getInt("wifi-connection-mode", -1)', 'prefs.getInt("wifi-connection-mode", 3)'),
    ('prefs.getBoolean("auto-connect-last-session", false)', 'prefs.getBoolean("auto-connect-last-session", true)'),
    ('prefs.getBoolean("show-home-clock", false)', 'prefs.getBoolean("show-home-clock", true)'),
]:
    assert s.count(old_value) == 1, old_value
    s = s.replace(old_value, new_value)
settings.write_text(s, encoding="utf-8")
# Maintain native connection and accessibility logic; adjust physical sizing across layouts.
res = root / "app/src/main/res"
for p in res.glob("values*/dimens.xml"):
    s = p.read_text(encoding="utf-8")
    for name, minimum in {"home_tile_size":48,"home_tile_icon":20,"home_tile_label":11,"home_cta_height":48,"home_cta_text":14,"home_card_kicker":11,"home_card_title":20,"home_card_subtitle":13,"home_info_time":18,"home_info_date":11,"home_favorites_height":52}.items():
        pattern = r'(<dimen name="' + name + r'">)([0-9.]+)(dp|sp)(</dimen>)'
        s = re.sub(pattern, lambda m: m[1]+str(max(minimum,float(m[2]))).removesuffix(".0")+m[3]+m[4], s)
    p.write_text(s, encoding="utf-8")
# An original, vector-only application mark. Used on the launcher and recent tasks.
icon = res / "drawable/nexus_drive_mark.xml"
icon.write_text("""<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
<path android:fillColor="#101722" android:pathData="M0,0H108V108H0Z"/>
<path android:fillColor="#91B5FF" android:pathData="M25,77V31H35L73,61V31H83V77H73L35,47V77Z"/>
<path android:fillColor="#EAF1FF" android:pathData="M42,77L54,65L66,77Z"/>
</vector>""", encoding="utf-8")
manifest = root / "app/src/main/AndroidManifest.xml"
s = manifest.read_text(encoding="utf-8")
assert 'android:icon="@mipmap/ic_launcher"' in s
s = s.replace('android:icon="@mipmap/ic_launcher"', 'android:icon="@drawable/nexus_drive_mark"')
manifest.write_text(s, encoding="utf-8")
# Give the local connection and loading screens a distinct background. No overlay on the
# Android Auto video itself: preserve native touch mapping, aspect ratio and all alerts.
for name in ["layout/fragment_home.xml", "layout-port/fragment_home.xml"]:
    p = res / name
    s = p.read_text(encoding="utf-8")
    token = 'android:id="@+id/main_buttons_container"'
    assert s.count(token) == 1
    s = s.replace(token, token+'\n    android:background="#0B0F15"')
    p.write_text(s, encoding="utf-8")
for name, token in [("layout/activity_main.xml",'android:id="@+id/auto_connect_loading_overlay"'),("layout/activity_headunit.xml",'android:id="@+id/loading_overlay"')]:
    p = res / name
    s = p.read_text(encoding="utf-8")
    start = s.index(token)
    end = s.index(">",start)
    tag = s[start:end]
    tag = re.sub(r'android:background="[^"]+"','android:background="#F20B0F15"',tag)
    s = s[:start]+tag+s[end:]
    p.write_text(s, encoding="utf-8")
# Check generated Android XML before starting the expensive build.
import xml.etree.ElementTree as ET
for p in res.glob("**/*.xml"):
    ET.parse(p)
ET.parse(manifest)

(root / "NEXUS_MODIFICATIONS.md").write_text("""# Nexus Drive — receiver candidate
Based on Open Headunit by Andre Knieriem and contributors, including Michael Reid's original work.
Upstream: https://github.com/andreknieriem/open-headunit
Pinned revision: cc94fb39645516118ef29603c63e5a9b4a6f4fd4
License: GNU AGPL v3. Preserve upstream notices and LICENSE.
Changes: separate app identity, original launcher icon, local home palette and control sizing, native Wi-Fi/reconnect/clock defaults, local loading screens.
The phone renders the actual Android Auto UI. Nexus changes local controls, not the projected pixels.
No ZLink launch is required by the receiver's native Android Auto path.
No claim of Google certification, stability, or vehicle compatibility.
""", encoding="utf-8")
print("Receiver source prepared; original attribution retained.")
