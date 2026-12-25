// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import com.carlink.core.connection.BluetoothRoute
import com.carlink.core.core.LinkProblem
import com.carlink.core.detect.PortState
import com.carlink.core.detect.StereoBluetooth
import com.carlink.core.detect.StereoBluetoothReport
import com.carlink.core.detect.StereoBluetoothSignal

/** A listening service and an Android Bluetooth bond answer different questions.
 * The choice below is also applied to the engine before preflight, not just to the screen. */
data class RouteChoice(
    val radio: Radio,
    val module: StereoBluetooth? = null,
    val androidOverride: Boolean = false
)

object RadioPolicy {
    fun select(
        report: StereoBluetoothReport, android: Radio, candidates: List<Mobile>,
        proven: BluetoothRoute?, vendorFirmware: Boolean, moduleFailed: Boolean = false
    ): RouteChoice {
        val channel = report.moduleOnly
        val bonded = android == Radio.ANDROID && candidates.isNotEmpty()
        val normal = RouteChoice(android, androidOverride = report.classification.hasSignals)
        if (channel == StereoBluetooth.NONE) return RouteChoice(android)

        val marked = report.signals.any {
            it == StereoBluetoothSignal.MODULE_SETTING || it == StereoBluetoothSignal.MODULE_SERIAL_PORT
        }
        val identified = marked || vendorFirmware
        val denied = report.socketDenied || report.daemonPort == PortState.DENIED
        val uncertain = channel == StereoBluetooth.EXTERNAL_UNKNOWN ||
            (channel == StereoBluetooth.ZLINK_DAEMON && !marked)
        // Never discard a usable Android bond just because the OEM left module markers.
        if (bonded && (moduleFailed || proven == BluetoothRoute.OWN ||
            (uncertain && (proven != BluetoothRoute.MODULE || denied || !identified)) ||
            (report.classification == StereoBluetooth.LIKELY_FALSE_POSITIVE && proven != BluetoothRoute.MODULE))) {
            return normal
        }

        if (channel == StereoBluetooth.EXTERNAL_UNKNOWN && denied) {
            return if (android == Radio.ANDROID) normal else RouteChoice(Radio.RESTRICTED)
        }
        // A local listener alone is not sufficient evidence to send a projection request.
        if (channel == StereoBluetooth.ZLINK_DAEMON && !identified) {
            return if (android == Radio.ANDROID) normal else RouteChoice(Radio.UNVERIFIED)
        }
        if (moduleFailed && android == Radio.ANDROID) return normal

        // With actual module markers, CLOSED at boot isn't a final answer. The pinned AA
        // carrier has a bounded startup wait, reports failure and never implies a first frame.
        return RouteChoice(Radio.STEREO, channel)
    }

    fun moduleFailure(issue: LinkProblem?) = issue == LinkProblem.EXTERNAL_BLUETOOTH ||
        issue == LinkProblem.EXTERNAL_MODULE || issue == LinkProblem.BLUETOOTH_UNUSABLE

    /** A terminal module failure gets at most one handover, and only to a different route. */
    fun canHandOver(from: RouteChoice?, to: RouteChoice): Boolean =
        from?.radio == Radio.STEREO && (to.radio == Radio.ANDROID ||
            (to.radio == Radio.STEREO && to.module != from.module &&
             to.module != StereoBluetooth.EXTERNAL_UNKNOWN))
}

/** Keep the handover budget across configuration changes and foreground transitions. */
class RouteAttempts {
    var attempted: RouteChoice? = null
        private set
    private var used = false
    var preferAndroid = false
    fun started(route: RouteChoice) { attempted = route }
    fun shouldCheck(issue: LinkProblem?) =
        !used && attempted?.radio == Radio.STEREO && RadioPolicy.moduleFailure(issue)
    fun checked() { used = true }
    fun reset() { attempted = null; used = false; preferAndroid = false }
}
