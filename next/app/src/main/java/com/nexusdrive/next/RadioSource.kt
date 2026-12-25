// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.SystemClock
import com.carlink.core.connection.BluetoothRouteMemory
import com.carlink.core.connection.DevicePreflight
import com.carlink.core.connection.PairingSession
import com.carlink.core.core.Engine
import com.carlink.core.core.PhoneKind
import com.carlink.core.detect.*
import com.carlink.core.settings.CarLinkPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class RadioSource(private val app: Context) {
    // Always read Android bonds independent of the selection still held by the engine.
    private val list = PhonesRepository(app) { _, _ -> false }
    private val pairing = PairingSession(app)
    private val memory = BluetoothRouteMemory(app)
    private val prefs = CarLinkPreferences(app)
    private var listening = false
    private val adapter get() = app.getSystemService(BluetoothManager::class.java)?.adapter
    private var vendorFirmware = false
    private var probeFailed = false
    private var checked = false
    private var checkCount = 0
    private var lastSample = -1L
    val changes: Flow<Unit> = combine(list.phones, list.availability, pairing.state,
        ExternalBluetoothProbe.reports, DriveHost.arrival) { _, _, _, _, _ -> }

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
    }

    fun stop() {
        list.stop()
        pairing.close()
        listening = false
    }

    val pairingNow get() = pairing.state.value is PairingSession.State.Pairing
    val carName get() = (pairing.state.value as? PairingSession.State.Waiting)?.carName?.take(35)

    @Suppress("DEPRECATION")
    private fun systemVendor(report: StereoBluetoothReport): Boolean = report.packages.any { entry ->
        val pkg = entry.packageName
        if (pkg != "com.zjinnova.zlink" && pkg != "com.zjinnova.zlink5") false
        else runCatching {
            val info = app.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)
            info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        }.getOrDefault(false)
    }

    /** The public Start API may intentionally return an old Future. Use the explicit refresh,
     * off the UI thread, including after permission grant. Never tear down an active session. */
    suspend fun check(canContinue: () -> Boolean) {
        start()
        if (missing().isNotEmpty()) return
        probeFailed = false
        for (i in 0..2) {
            if (i != 0) delay(1_600)
            if (!canContinue()) return
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val report = ExternalBluetoothProbe.refresh(app).get(6, TimeUnit.SECONDS)
                    report to systemVendor(report)
                }.getOrNull()
            }
            checked = true
            if (result == null) { probeFailed = true; return }
            if (result.first.takenAtMillis > lastSample) {
                lastSample = result.first.takenAtMillis
                checkCount++
            }
            vendorFirmware = result.second
            if (!canContinue()) return
            list.refresh()
            val report = result.first
            // Only wait out an ambiguous, late-starting stereo. A real phone need not wait.
            if (report.moduleOnly != StereoBluetooth.EXTERNAL_UNKNOWN || report.socketDenied ||
                report.daemonPort == PortState.DENIED || candidates().isNotEmpty()) return
        }
    }

    private fun nativeRadio() = when (list.availability.value) {
        BluetoothAvailability.OFF -> Radio.OFF
        BluetoothAvailability.UNSUPPORTED -> Radio.MISSING
        BluetoothAvailability.NO_PERMISSION -> Radio.CHECKING
        BluetoothAvailability.READY -> Radio.ANDROID
    }

    fun choice(last: String?, phones: List<Mobile>, moduleFailed: Boolean = false): RouteChoice {
        if (probeFailed) return if (nativeRadio() == Radio.ANDROID && phones.isNotEmpty())
            RouteChoice(Radio.ANDROID, androidOverride = true) else RouteChoice(Radio.UNREACHABLE)
        val report = ExternalBluetoothProbe.cached()
        if (!checked || report == null) return RouteChoice(Radio.CHECKING)
        val proven = memory.of(last) ?: memory.last(Engine.ANDROID_AUTO)
        return RadioPolicy.select(report, nativeRadio(), phones, proven, vendorFirmware, moduleFailed)
    }

    /** Set both flags as a pair before the core computes its plan. Neither is a user preference. */
    fun apply(choice: RouteChoice) {
        if (choice.radio != Radio.ANDROID && choice.radio != Radio.STEREO) return
        val forceModule = choice.radio == Radio.STEREO
        if (prefs.useAndroidBluetooth != choice.androidOverride) prefs.useAndroidBluetooth = choice.androidOverride
        if (prefs.useStereoBluetooth != forceModule) prefs.useStereoBluetooth = forceModule
    }

    val detail: String get() {
        val report = ExternalBluetoothProbe.cached()
        val native = when (nativeRadio()) {
            Radio.ANDROID -> "açık"
            Radio.OFF -> "kapalı"
            Radio.MISSING -> "yok"
            else -> "izin bekliyor"
        }
        return listOf("Kontrol · " + checkCount, "Android Bluetooth · $native", "Eşli telefon · " + candidates().size,
            "Modül · " + (report?.classification?.name ?: "—"),
            "Servis · " + (report?.daemonPort?.name ?: "—"),
            "Modül erişimi · " + (report?.zjSocket?.name ?: "—")).joinToString("\n")
    }

    @SuppressLint("MissingPermission")
    fun candidates(): List<Mobile> {
        if (missing().isNotEmpty()) return emptyList()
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
