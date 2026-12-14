#!/usr/bin/env python3
from pathlib import Path
import os,re,shutil,sys,xml.etree.ElementTree as ET
root=Path(sys.argv[1]); here=Path(__file__).resolve().parent
code=root/"app/src/main/java/com/andrerinas/openheadunit"
def edit(path,old,new):
    s=path.read_text(encoding="utf-8")
    assert s.count(old)==1,old
    path.write_text(s.replace(old,new),encoding="utf-8")
n=int(os.environ["GITHUB_RUN_NUMBER"]); assert 0<n<1000000
p=root/"app/build.gradle.kts"
edit(p,"versionCode = 131",f"versionCode = {10000+n}")
edit(p,'versionName = "4.2.0"',f'versionName = "5.0.{n}"')
manifest=root/"app/src/main/AndroidManifest.xml"
edit(manifest,'<uses-permission android:name="android.permission.INTERNET" />','<uses-permission android:name="android.permission.INTERNET" />\n    <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />')
ET.parse(manifest)
shutil.copyfile(here/"NexusUpdater.kt",code/"utils/NexusUpdater.kt")
p=code/"main/MainActivity.kt"
edit(p,"        super.onResume()","        super.onResume()\n        window.decorView.postDelayed({ com.andrerinas.openheadunit.utils.NexusUpdater.check(this, false) }, 1500L)")
p=code/"main/SettingsFragment.kt"; s=p.read_text(encoding="utf-8")
start=s.index("    private fun handleCheckForUpdates() {")
end=s.index("\n    }\n}",start)+len("\n    }")
s=s[:start]+'''    private fun handleCheckForUpdates() {
        val host = activity ?: return
        com.andrerinas.openheadunit.utils.NexusUpdater.check(host, true)
    }'''+s[end:]
p.write_text(s,encoding="utf-8")
p=code/"utils/UpdateChecker.kt"
s=p.read_text(encoding="utf-8").replace("https://api.github.com/repos/andreknieriem/open-headunit/releases","https://api.github.com/repos/bilalgunes4772-max/Nexus-drive/releases").replace("https://github.com/andreknieriem/open-headunit/releases","https://github.com/bilalgunes4772-max/Nexus-drive/releases")
p.write_text(s,encoding="utf-8")
