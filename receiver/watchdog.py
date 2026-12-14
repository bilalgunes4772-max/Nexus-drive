#!/usr/bin/env python3
"""Bound idle native attempts without interrupting a live transport or taking the factory hotspot down."""
from pathlib import Path
import sys, xml.etree.ElementTree as ET
root=Path(sys.argv[1])
code=root/"app/src/main/java/com/andrerinas/openheadunit"
p=code/"connection/wifi/WifiLauncherManager.kt"
s=p.read_text(encoding="utf-8")
def edit(old,new):
    global s
    assert s.count(old)==1,old
    s=s.replace(old,new)
edit("import android.os.SystemClock",'''import android.os.SystemClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.andrerinas.openheadunit.utils.HotspotManager
import com.andrerinas.openheadunit.connection.wifi.modes.nativeaa.NativeStrategy
import com.andrerinas.openheadunit.utils.ToastUtils
import com.andrerinas.openheadunit.R''')
edit("    private var nexusNativeAuthorized = false",'''    private var nexusNativeAuthorized = false
    private var nexusDeadline = 0L
    private var nexusWatchdog: Job? = null

    private fun watchNexusAttempt(launcher: WifiLauncher) {
        nexusWatchdog?.cancel()
        val cm = App.provide(service).commManager
        val remaining = (nexusDeadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
        nexusWatchdog = service.serviceScope.launch {
            val connected = withTimeoutOrNull(remaining) {
                cm.connectionState.first { it is CommManager.ConnectionState.TransportStarted }
            } != null
            if (active !== launcher || !activeIsStarted) return@launch
            if (connected) {
                nexusDeadline = 0L
                return@launch
            }
            // Never remove the network underneath a live or negotiating transport.
            if (NexusAttemptPolicy.shouldRelease(false, cm.isBusy, active === launcher)) {
                AppLog.w("Nexus: native attempt timed out without a live transport")
                stopForUser()
                ToastUtils.showToast(service, service.getString(R.string.nexus_attempt_timeout))
            } else {
                val settled = withTimeoutOrNull(30000L) {
                    cm.connectionState.first { it is CommManager.ConnectionState.Disconnected ||
                        it is CommManager.ConnectionState.TransportStarted }
                }
                if (settled is CommManager.ConnectionState.Disconnected &&
                    NexusAttemptPolicy.shouldRelease(false, cm.isBusy, active === launcher)) {
                    stopForUser()
                    ToastUtils.showToast(service, service.getString(R.string.nexus_attempt_timeout))
                }
                nexusDeadline = 0L
            }
        }
    }''')
edit("        // Informational rather than debug: this refusal is why a documented re-arm could do",'''        // Existing access point may be owned by the factory projection stack.
        if (newLauncher.mode == WifiLauncherMode.NATIVE &&
            App.provide(service).settings.nativeApStrategy == NativeStrategy.WIFI_DIRECT &&
            NexusAttemptPolicy.blocksP2p(runCatching { HotspotManager.isApUp(service) }.getOrNull())) {
            AppLog.w("Nexus: P2P refused to protect existing or unreadable hotspot")
            if (userRequested) ToastUtils.showToast(service, service.getString(R.string.nexus_p2p_blocked))
            return
        }

        // Informational rather than debug: this refusal is why a documented re-arm could do''')
edit("            if (userRequested) nexusNativeAuthorized = true","            if (userRequested) nexusNativeAuthorized = true\n            if (userRequested || nexusDeadline == 0L) nexusDeadline = now + 90000L")
edit("        activeIsStarted = true",'''        activeIsStarted = true
        if (newLauncher.mode == WifiLauncherMode.NATIVE) watchNexusAttempt(newLauncher)
        else {
            nexusWatchdog?.cancel()
            nexusDeadline = 0L
            nexusNativeAuthorized = false
        }''')
edit("            nexusNativeAuthorized = false\n            sharedServices.stopAll(keepNativeGroup)","            nexusNativeAuthorized = false\n            nexusDeadline = 0L\n            nexusWatchdog?.cancel()\n            nexusWatchdog = null\n            sharedServices.stopAll(keepNativeGroup)")
p.write_text(s,encoding="utf-8")
(p.parent/"NexusAttemptPolicy.kt").write_text("""package com.andrerinas.openheadunit.connection.wifi
internal object NexusAttemptPolicy {
    fun blocksP2p(hotspotUp: Boolean?): Boolean = hotspotUp != false
    fun shouldRelease(connected: Boolean, busy: Boolean, ownsLauncher: Boolean): Boolean = !connected && !busy && ownsLauncher
}
""",encoding="utf-8")
test=root/"app/src/test/java/com/andrerinas/openheadunit/connection/wifi/NexusAttemptPolicyTest.kt"
test.write_text("""package com.andrerinas.openheadunit.connection.wifi
import org.junit.Assert.*
import org.junit.Test
class NexusAttemptPolicyTest {
    @Test fun preserveExistingOrUnknownHotspot() {
        assertTrue(NexusAttemptPolicy.blocksP2p(true))
        assertTrue(NexusAttemptPolicy.blocksP2p(null))
        assertFalse(NexusAttemptPolicy.blocksP2p(false))
    }
    @Test fun onlyReleaseIdleOwnedAttempt() {
        assertTrue(NexusAttemptPolicy.shouldRelease(false,false,true))
        assertFalse(NexusAttemptPolicy.shouldRelease(false,true,true))
        assertFalse(NexusAttemptPolicy.shouldRelease(true,false,true))
        assertFalse(NexusAttemptPolicy.shouldRelease(false,false,false))
    }
}
""",encoding="utf-8")
for folder, messages in {
    "values":{"nexus_p2p_blocked":"Wi-Fi Direct held to protect the existing hotspot. Use the hotspot profile or turn off the hotspot manually.","nexus_attempt_timeout":"No Android Auto session established. Connection attempt stopped. Check Bluetooth and the selected network."},
    "values-tr":{"nexus_p2p_blocked":"Mevcut erişim noktasını korumak için Wi-Fi Direct başlatılmadı. Hotspot profilini kullan veya erişim noktasını elle kapat.","nexus_attempt_timeout":"Android Auto oturumu kurulamadı. Bağlantı denemesi durduruldu. Bluetooth ve seçili ağı kontrol et."}
}.items():
    e=ET.Element("resources")
    for key,value in messages.items(): ET.SubElement(e,"string",name=key).text=value
    ET.ElementTree(e).write(root/"app/src/main/res"/folder/"nexus_attempt_strings.xml",encoding="utf-8",xml_declaration=True)
