#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-only
# Disposable Android 14 AVD on a clean CI worker. Never connect to a physical device.
set -euo pipefail
apk=${1:?APK to install}
out=${2:?output directory}
mkdir -p "$out"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
export ANDROID_SERIAL=emulator-5556
# New avdmanager and the emulator can default to different XDG / ~/.android locations.
export ANDROID_USER_HOME="$RUNNER_TEMP/nexus-android"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
image='system-images;android-34;default;x86_64'
sdkmanager 'platform-tools' 'emulator' "$image" >/dev/null
printf 'no\n' | avdmanager create avd --name nexus_ci --package "$image" --device pixel_2 \
  --path "$ANDROID_AVD_HOME/nexus_ci.avd"
test -s "$ANDROID_AVD_HOME/nexus_ci.avd/config.ini"
if [[ ! -s "$ANDROID_AVD_HOME/nexus_ci.ini" ]]; then
  printf 'avd.ini.encoding=UTF-8\npath=%s/nexus_ci.avd\ntarget=android-34\n' "$ANDROID_AVD_HOME" > "$ANDROID_AVD_HOME/nexus_ci.ini"
fi
emulator -list-avds | grep -Fx nexus_ci
if [[ -c /dev/kvm && ! -w /dev/kvm ]]; then
  if command -v setfacl >/dev/null; then
    sudo setfacl -m "u:$(id -un):rw" /dev/kvm
  else
    sudo chgrp "$(id -gn)" /dev/kvm
    sudo chmod g+rw /dev/kvm
  fi
fi
adb start-server
emulator -avd nexus_ci -port 5556 -no-window -no-boot-anim -no-snapshot -noaudio \
  -camera-back none -camera-front none -gpu swiftshader -memory 2048 > "$out/avd.txt" 2>&1 &
pid=$!
cleanup() {
  if kill -0 "$pid" 2>/dev/null; then
    timeout 10 adb logcat -b crash -d > "$out/crash.txt" || true
    timeout 10 adb emu kill || true
  fi
  tail -30 "$out/avd.txt"
  if [ -e "$out/crash.txt" ]; then cat "$out/crash.txt"; fi
}
trap cleanup EXIT
for i in $(seq 1 100); do
  kill -0 "$pid"
  if [[ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]]; then break; fi
  sleep 2
done
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
adb shell input keyevent 82
adb shell settings put system accelerometer_rotation 0
adb shell wm density 160
adb shell wm size 800x480
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
pkg=com.nexusdrive.next.testdrive
adb install -t "$apk"
launch() {
  adb shell am start -W -n "$pkg/com.nexusdrive.next.DriveActivity"
  sleep 3
  adb shell pidof "$pkg"
}
snapshot() {
  adb shell uiautomator dump /sdcard/view.xml >/dev/null
  adb exec-out cat /sdcard/view.xml > "$out/$1.xml"
  # Android shows a one-time full-screen navigation tutorial on a clean AVD.
  # Only acknowledge that specific tutorial. Permission prompts must never match.
  if grep -q 'android:id/immersive_cling_title' "$out/$1.xml"; then
    coords=$(python3 - "$out/$1.xml" <<'PY'
import re,sys,xml.etree.ElementTree as ET
tree=ET.parse(sys.argv[1])
ok=next(n for n in tree.iter('node') if n.get('package')=='android' and
        n.get('resource-id')=='android:id/ok' and n.get('clickable')=='true')
x,y,r,b=map(int,re.findall(r'\d+',ok.get('bounds')))
print((x+r)//2,(y+b)//2)
PY
)
    adb shell input tap $coords
    sleep 1
    adb shell uiautomator dump /sdcard/view.xml >/dev/null
    adb exec-out cat /sdcard/view.xml > "$out/$1.xml"
  fi
  adb exec-out screencap -p > "$out/$1.png"
  grep -Fq "$pkg" "$out/$1.xml" || { head -c 1500 "$out/$1.xml"; exit 1; }
}
launch
snapshot first
grep -q 'İzinleri ver' "$out/first.xml"
coords=$(python3 - "$out/first.xml" <<'PY'
import re,sys,xml.etree.ElementTree as ET
button = next(v for v in ET.parse(sys.argv[1]).iter('node') if v.get('content-desc') == 'Ayarlar')
a,b,c,d=map(int,re.findall(r'\d+',button.get('bounds')))
print((a+c)//2,(b+d)//2)
PY
)
adb shell input tap $coords
sleep 1
snapshot settings
grep -q 'Otomatik bağlantı' "$out/settings.xml"
adb shell input keyevent BACK
adb shell am force-stop "$pkg"
# Simulate approvals on the test AVD only. The delivered app requests each permission normally.
for permission in ACCESS_COARSE_LOCATION ACCESS_FINE_LOCATION BLUETOOTH_CONNECT BLUETOOTH_SCAN BLUETOOTH_ADVERTISE NEARBY_WIFI_DEVICES; do
  adb shell pm grant "$pkg" "android.permission.$permission"
done
launch
snapshot ready
! grep -q 'İzinleri ver' "$out/ready.xml" || exit 1
grep -Eq 'eşleştir|Bluetooth|Eşleştir' "$out/ready.xml"
# Inspect the actual measurement count, not the number of UI clicks. A cached
# completed Future must not satisfy this check.
tap_label() {
  local xy
  xy=$(python3 - "$out/$1.xml" "$2" <<'PY'
import re,sys,xml.etree.ElementTree as ET
node=next(n for n in ET.parse(sys.argv[1]).iter('node') if sys.argv[2] in (n.get('content-desc'),n.get('text')))
x,y,u,v=map(int,re.findall(r'\d+',node.get('bounds')))
print((x+u)//2,(y+v)//2)
PY
)
  adb shell input tap $xy
  sleep 1
}
tap_label ready Ayarlar
snapshot controls
tap_label controls "Bağlantı bilgisi"
snapshot before
adb shell input keyevent BACK
sleep 1
tap_label ready Ayarlar
sleep 1
tap_label controls "Bluetooth’u yeniden kontrol et"
sleep 2
snapshot refreshed
tap_label refreshed Ayarlar
tap_label controls "Bağlantı bilgisi"
snapshot after
python3 - "$out" <<'PY'
import sys,re,pathlib,xml.etree.ElementTree as ET
def count(label):
    texts=" ".join(n.get("text","") for n in ET.parse(pathlib.Path(sys.argv[1])/(label+".xml")).iter("node"))
    return int(re.search(r'Kontrol · (\d+)', texts).group(1))
a,b=count("before"),count("after")
assert b>a>=1,(a,b)
print('PASS: fresh Bluetooth probe',a,'->',b)
PY
adb shell input keyevent BACK
sleep 1
adb shell wm size 480x800
sleep 2
snapshot tall
adb shell pidof "$pkg"
adb logcat -b crash -d > "$out/crash.txt"
if grep -q "$pkg" "$out/crash.txt"; then exit 1; fi
echo 'PASS: clean install, permission gate, settings, granted launch, layout change'
