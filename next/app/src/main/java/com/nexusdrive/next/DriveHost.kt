// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.carlink.core.connection.CarLinkHost
import com.carlink.core.connection.CarLinkHost.OpenReason
import com.carlink.core.core.PhoneKind
import com.carlink.core.settings.CarLinkPreferences
import kotlinx.coroutines.flow.MutableStateFlow

/** The exported launcher accepts no device IDs, connection commands or secrets. A Bluetooth
 * arrival is kept in-process briefly, then checked against Android's paired list again. */
object DriveHost : CarLinkHost {
    const val NOTIFICATION = 601
    data class Arrival(val address: String?, val boot: Boolean, val whenMs: Long)
    val arrival = MutableStateFlow<Arrival?>(null)
    var visible = false
    private val main = Handler(Looper.getMainLooper())

    override fun openHome(context: Context, reason: OpenReason, address: String?, kind: PhoneKind?, name: String?) {
        if (reason == OpenReason.PHONE && (address == null || kind != PhoneKind.ANDROID)) return
        val app = context.applicationContext
        main.post {
            if (reason == OpenReason.PHONE || reason == OpenReason.BOOT) {
                val prefs = CarLinkPreferences(app)
                if (prefs.autoConnectPaused || !prefs.autoConnectBluetooth) return@post
                arrival.value = Arrival(address, reason == OpenReason.BOOT, SystemClock.elapsedRealtime())
            }
            if (visible) return@post
            val home = Intent(app, DriveActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(app)) {
                if (runCatching { app.startActivity(home) }.isSuccess) return@post
            }
            if (reason == OpenReason.UNPLUGGED || reason == OpenReason.ENGINE_START) return@post
            val notifications = app.getSystemService(NotificationManager::class.java) ?: return@post
            if (!notifications.areNotificationsEnabled()) return@post
            val channel = "nexus.connection"
            if (Build.VERSION.SDK_INT >= 26) notifications.createNotificationChannel(
                NotificationChannel(channel, "Araç bağlantısı", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(app, NOTIFICATION, home,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(app, channel)
                .setSmallIcon(R.drawable.nd_mark).setContentTitle("Nexus Drive")
                .setContentText("Android Auto’yu başlatmak için dokun.")
                .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
                .setTimeoutAfter(90_000).build()
            runCatching { notifications.notify(NOTIFICATION, notification) }
        }
    }
}
