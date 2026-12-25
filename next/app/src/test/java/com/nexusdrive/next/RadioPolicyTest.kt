// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import com.carlink.core.connection.BluetoothRoute
import com.carlink.core.connection.DeviceEnvironment
import com.carlink.core.core.LinkProblem
import com.carlink.core.core.LinkStage
import com.carlink.core.core.PhoneKind
import com.carlink.core.detect.*
import org.junit.Assert.*
import org.junit.Test

/** Replay the two paths to alpha1's "Araç modülü yanıt vermiyor" using the real core
 * classifier. Only the adapter, firmware markers and service answers are simulated. */
class RadioPolicyTest {
    private val phone = Mobile("A", "Telefon", PhoneKind.ANDROID, true)
    private fun report(marker: Boolean = true, service: PortState = PortState.CLOSED,
        socket: PortState = PortState.CLOSED, fyt: Boolean = false) =
        ExternalBluetoothProbe.probe(ExternalBluetoothProbe.Sources(
            files = { fyt && it == ExternalBluetoothProbe.AUTO_SERIAL },
            properties = { if (marker && it == ExternalBluetoothProbe.ZLINK_TYPE_PROPERTY) "extra" else null },
            port = { _, _, _ -> service }, packages = { emptyList() },
            bluetooth = object : ExternalBluetoothProbe.BluetoothSource {
                override fun adapter() = AdapterFacts(true, true, false)
                override fun bondedAddresses() = listOf("A")
            },
            knownPhones = { emptyMap() }, zjSocket = { socket }
        ))

    private fun choose(r: StereoBluetoothReport, withPhone: Boolean = false, firmware: Boolean = false,
        failed: Boolean = false, native: Radio = if (withPhone) Radio.ANDROID else Radio.MISSING,
        proven: BluetoothRoute? = null) = RadioPolicy.select(r, native, if (withPhone) listOf(phone) else emptyList(),
            proven, firmware, failed)

    private fun coreRoute(r: StereoBluetoothReport, c: RouteChoice) =
        DeviceEnvironment.effective(c.androidOverride, c.radio == Radio.STEREO, r)

    @Test fun unknownModuleCannotHideAnAndroidPhone() {
        val r = report()
        assertEquals(StereoBluetooth.EXTERNAL_UNKNOWN, r.classification)
        val route = choose(r, true)
        assertEquals(Radio.ANDROID, route.radio)
        assertEquals(StereoBluetooth.NONE, coreRoute(r, route))
        assertNull(DeviceEnvironment.moduleRoute(coreRoute(r, route), true))
        assertEquals(NextStep.Ready(phone, true),
            DrivePolicy.decide(true, route.radio, listOf(phone), null, true, false, LinkStage.IDLE))
    }

    @Test fun unconfirmedServiceCanNeverReceiveAndroidPhones() {
        val r = report(false, PortState.OPEN)
        assertEquals(StereoBluetooth.ZLINK_DAEMON, r.classification)
        val choice = choose(r, true)
        assertEquals(Radio.ANDROID, choice.radio)
        assertEquals(StereoBluetooth.NONE, coreRoute(r, choice))
    }

    @Test fun onlyServiceAndNoRadioIsUnverified() =
        assertEquals(Radio.UNVERIFIED, choose(report(false, PortState.OPEN)).radio)

    @Test fun vendorFirmwarePlusAnswerAllowsModule() =
        assertEquals(Radio.STEREO, choose(report(false, PortState.OPEN), firmware = true).radio)

    @Test fun realMarkersAllowBoundedStartupBeforeDeclaringHardwareDead() {
        val r = report()
        val choice = choose(r)
        assertEquals(Radio.STEREO, choice.radio)
        assertEquals("ZBT", DeviceEnvironment.moduleRoute(coreRoute(r, choice), true)?.name)
    }

    @Test fun noAccessIsNotAMissingPhone() =
        assertEquals(Radio.RESTRICTED, choose(report(socket = PortState.DENIED)).radio)

    @Test fun accessDeniedRespectsWorkingStandardRadio() =
        assertEquals(Radio.ANDROID, choose(report(socket = PortState.DENIED), true).radio)

    @Test fun securityDenialNeverStartsTheBlockedTransport() =
        assertEquals(Radio.RESTRICTED, choose(report(service = PortState.DENIED)).radio)

    @Test fun delayedSocketReplacesInitialUnknown() {
        val first = choose(report())
        val r = report(socket = PortState.OPEN)
        val late = choose(r)
        assertTrue(RadioPolicy.canHandOver(first, late))
        assertEquals("ZJ_SOCKET", DeviceEnvironment.moduleRoute(coreRoute(r, late), true)?.name)
    }

    @Test fun genuineFytRemainsAvailable() {
        val r = report(marker = false, fyt = true)
        assertEquals("BLINK", DeviceEnvironment.moduleRoute(coreRoute(r, choose(r)), true)?.name)
    }

    @Test fun previouslyProvenAndroidStillWinsOverStockBluetoothMarker() {
        val r = report(service = PortState.OPEN)
        assertEquals(Radio.ANDROID, choose(r, true, proven = BluetoothRoute.OWN).radio)
    }

    @Test fun wrongModuleDoesNotCreateARetryLoop() {
        val first = choose(report())
        assertFalse(RadioPolicy.canHandOver(first, first))
        val attempts = RouteAttempts()
        attempts.started(first)
        assertFalse(attempts.shouldCheck(LinkProblem.PHONE_REFUSED_WIFI))
        assertTrue(attempts.shouldCheck(LinkProblem.EXTERNAL_MODULE))
        attempts.checked()
        assertFalse(attempts.shouldCheck(LinkProblem.EXTERNAL_MODULE))
    }

    @Test fun oneFallbackToAnActualPhone() {
        val r = report(service = PortState.OPEN)
        val first = choose(r)
        val alternative = choose(r, true, failed = true)
        assertTrue(RadioPolicy.canHandOver(first, alternative))
        assertEquals(StereoBluetooth.NONE, coreRoute(r, alternative))
    }

    @Test fun noBondAfterModuleFailureOffersPairing() {
        val after = choose(report(), failed = true, native = Radio.ANDROID)
        assertEquals(NextStep.Pair, DrivePolicy.decide(true, after.radio, emptyList(), null, true, false, LinkStage.IDLE))
    }

    @Test fun normalAdaptersKeepNormalDetection() {
        assertEquals(RouteChoice(Radio.ANDROID), choose(report(false), true))
        assertEquals(Radio.OFF, choose(report(false), native = Radio.OFF).radio)
    }
}
