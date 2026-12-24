// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import com.carlink.core.connection.DeviceEnvironment
import com.carlink.core.connection.DevicePreflight
import com.carlink.core.connection.PairingSession
import com.carlink.core.core.Engine
import com.carlink.core.core.PhoneKind
import com.carlink.core.detect.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class RadioSource(private val app: Context) {
    private val list = PhonesRepository(app)
    private val pairing = PairingSession(app)
    private var listening = false
    private val adapter get() = app.getSystemService(BluetoothManager::class.java)?.adapter
    val changes: Flow<Unit> = combine(list.phones, list.availability, pairing.state,
        ExternalBluetoothProbe.reports, DriveHost.arrival) { _, _, _, _, _ -> Unit }

    fun missing() = DevicePreflight.requiredPermissions().filter {
        app.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
    }

    fun start() {
        if (missing().isNotEmpty()) { stop(); return }
        if (!listening) {
            list.start()
            pairing.start()
            listening = true
        } else list.refresh()
        ExternalBluetoothProbe.start(app)
    }

    fun stop() {
        list.stop()
        pairing.close()
        listening = false
    }

    val pairingNow get() = pairing.state.value is PairingSession.State.Pairing
    val carName get() = (pairing.state.value as? PairingSession.State.Waiting)?.carName?.take(35)
    val detail get() = ExternalBluetoothProbe.cached()?.classification?.name ?: "…"

    fun radio(last: String?): Radio {
        val report = ExternalBluetoothProbe.cached() ?: return Radio.CHECKING
        val route = DeviceEnvironment.effectiveStereo(app, Engine.ANDROID_AUTO, last)
        if (route == StereoBluetooth.EXTERNAL_UNKNOWN) return Radio.UNREACHABLE
        if (route == StereoBluetooth.ZLINK_DAEMON &&
            report.signals.none { it == StereoBluetoothSignal.MODULE_SERIAL_PORT ||
                it == StereoBluetoothSignal.MODULE_SETTING }) return Radio.UNREACHABLE
        if (DeviceEnvironment.moduleCarriesBluetooth(app, Engine.ANDROID_AUTO, last)) return Radio.STEREO
        return when (list.availability.value) {
            BluetoothAvailability.OFF -> Radio.OFF
            BluetoothAvailability.UNSUPPORTED -> Radio.MISSING
            BluetoothAvailability.NO_PERMISSION -> Radio.CHECKING
            BluetoothAvailability.READY -> Radio.ANDROID
        }
    }

    @SuppressLint("MissingPermission")
    fun candidates(): List<Mobile> {
        val paired = runCatching { adapter?.bondedDevices?.map { it.address.uppercase() }?.toSet() }.getOrNull().orEmpty()
        val arrived = DriveHost.arrival.value?.takeIf {
            SystemClock.elapsedRealtime() - it.whenMs < 20_000
        }?.address
        val justPaired = pairing.state.value as? PairingSession.State.Paired
        return list.phones.value.filter { it.kind != PhoneKind.IPHONE && it.address.uppercase() in paired }.map {
            val newlyPaired = it.address.equals(justPaired?.address, true)
            val phoneName = if (it.name.equals(it.address, true)) "Telefon · " + it.address.takeLast(2)
                else it.name.take(34)
            Mobile(it.address, phoneName, it.kind, it.connected || newlyPaired || it.address.equals(arrived, true))
        }
    }
}
