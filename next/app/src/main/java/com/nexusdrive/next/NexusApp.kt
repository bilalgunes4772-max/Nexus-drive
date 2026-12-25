// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import android.content.Context
import android.os.SystemClock
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.HostIntegration
import com.carlink.core.connection.CarLinkConfig
import com.carlink.core.connection.CarLinkCore
import com.carlink.core.connection.Connection
import com.carlink.core.connection.toLinkState
import com.carlink.core.detect.HeadUnitDetector
import com.carlink.core.entry.DirectBoot
import com.carlink.core.settings.CarLinkPreferences
import com.carlink.core.settings.UnifiedSettingsStore
import com.shilapi.xcertplay.CarPlayHostIntegration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NexusApp : App() {
    val gate = LaunchGate()
    val routes = RouteAttempts()
    private val engine by lazy { CarLinkCore.isAndroidAutoProcess(this) }
    private val memory by lazy { getSharedPreferences("drive", Context.MODE_PRIVATE) }
    val lastPhone get() = memory.getString("lastPicture", null)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun initializesAndroidAutoEngine() = engine

    override fun onCreate() {
        HostIntegration.homeActivity = DriveActivity::class.java
        HostIntegration.appName = "Nexus Drive"
        HostIntegration.serviceChannelName = "Android Auto"
        HostIntegration.mediaSessionTag = "Nexus Drive"
        CarPlayHostIntegration.homeActivity = DriveActivity::class.java
        CarPlayHostIntegration.appName = "Nexus Drive"
        super.onCreate()
        if (DirectBoot.isLocked(this)) return
        if (!engine) {
            val prefs = CarLinkPreferences(this)
            prefs.autoConnectUsb = false
            prefs.useAndroidBluetooth = false
            prefs.useStereoBluetooth = false
            prefs.actAsZLink = false
            prefs.pauseZLink = false
            prefs.rootMode = false
            if (!memory.getBoolean("initialised", false)) {
                prefs.startOnBoot = runCatching { HeadUnitDetector.looksLikeCarDisplay(this) }.getOrDefault(false)
                prefs.autoConnectBluetooth = true
                val settings = UnifiedSettingsStore(this)
                settings.save(settings.load().copy(resumeMusic = true))
                memory.edit().putBoolean("initialised", true).apply()
            }
        }
        CarLinkCore.install(this, CarLinkConfig(accessoryName = "Nexus Drive", host = DriveHost))
        if (!engine) {
            // Projection covers the Activity before the first frame. Keep this observer process-wide.
            mainScope.launch {
                Connection.get(this@NexusApp).state.collect { session ->
                    val state = session.toLinkState()
                    gate.observe(state.stage, SystemClock.elapsedRealtime())
                    if (state.stage == com.carlink.core.core.LinkStage.CONNECTED) routes.reset()
                    DrivePolicy.successfulPhone(state)?.let {
                        if (it != lastPhone) memory.edit().putString("lastPicture", it).apply()
                    }
                }
            }
        }
    }
}
