#!/usr/bin/env python3
"""MG18 diagnostic branch. Do not silently claim radio ownership before an explicit request."""
from pathlib import Path
import sys
root=Path(sys.argv[1])
p=root/"app/src/main/java/com/andrerinas/openheadunit/connection/wifi/WifiLauncherManager.kt"
s=p.read_text(encoding="utf-8")
def edit(old,new):
    global s
    assert s.count(old)==1,old
    s=s.replace(old,new)
edit("    private var lastNativeRearmAtMs = 0L","    private var lastNativeRearmAtMs = 0L\n    private var nexusNativeAuthorized = false")
edit("        // Informational rather than debug: this refusal is why a documented re-arm could do",'''        // Diagnostic profile: never create a native network or claim a module merely because
        // the activity/service starts. Explicit connection requests still follow upstream checks.
        if (newLauncher.mode == WifiLauncherMode.NATIVE &&
            !NexusNativeStartPolicy.allows(userRequested, nexusNativeAuthorized)) {
            AppLog.i("Nexus: automatic native radio bring-up held pending explicit user request")
            return
        }

        // Informational rather than debug: this refusal is why a documented re-arm could do''')
edit("        if (newLauncher.mode == WifiLauncherMode.NATIVE) lastNativeRearmAtMs = now",'''        if (newLauncher.mode == WifiLauncherMode.NATIVE) {
            lastNativeRearmAtMs = now
            if (userRequested) nexusNativeAuthorized = true
        }''')
edit("        if (seq.handledAt(WifiLauncherStopSequence.LAST)) {\n            sharedServices.stopAll(keepNativeGroup)","        if (seq.handledAt(WifiLauncherStopSequence.LAST)) {\n            nexusNativeAuthorized = false\n            sharedServices.stopAll(keepNativeGroup)")
p.write_text(s,encoding="utf-8")
(p.parent/"NexusNativeStartPolicy.kt").write_text("""package com.andrerinas.openheadunit.connection.wifi
internal object NexusNativeStartPolicy {
    fun allows(userRequested: Boolean, authorized: Boolean): Boolean = userRequested || authorized
}
""",encoding="utf-8")
test=root/"app/src/test/java/com/andrerinas/openheadunit/connection/wifi/NexusNativeStartPolicyTest.kt"
test.parent.mkdir(parents=True,exist_ok=True)
test.write_text("""package com.andrerinas.openheadunit.connection.wifi
import org.junit.Assert.*
import org.junit.Test
class NexusNativeStartPolicyTest {
    @Test fun noUnrequestedColdStart() { assertFalse(NexusNativeStartPolicy.allows(false,false)) }
    @Test fun explicitStartAllowed() { assertTrue(NexusNativeStartPolicy.allows(true,false)) }
    @Test fun recoveryDuringAuthorizedServiceAllowed() { assertTrue(NexusNativeStartPolicy.allows(false,true)) }
}
""",encoding="utf-8")
