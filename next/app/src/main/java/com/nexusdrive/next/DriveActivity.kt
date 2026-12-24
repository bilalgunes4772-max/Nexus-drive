// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.andrerinas.openheadunit.aap.AapProjectionActivity
import com.carlink.core.connection.*
import com.carlink.core.core.*
import com.carlink.core.detect.ExternalBluetoothProbe
import com.carlink.core.settings.CarLinkPreferences
import com.carlink.core.settings.UnifiedSettingsStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DriveActivity : ComponentActivity() {
    private val app get() = application as NexusApp
    private val prefs by lazy { CarLinkPreferences(this) }
    private val sessions by lazy { Connection.get(this) }
    private val radios by lazy { RadioSource(applicationContext) }
    private val memory by lazy { getSharedPreferences("drive", MODE_PRIVATE) }
    private lateinit var screen: DriveView
    private var foreground = false
    private var next: NextStep = NextStep.Probe
    private var seen: DriveHost.Arrival? = null
    private var afterPairPermission = false
    private var menu: AlertDialog? = null
    private val packageUri get() = Uri.parse("package:$packageName")
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (radios.missing().isEmpty()) {
            radios.start()
            sessions.onSettingsChanged()
        }
        if (afterPairPermission) {
            afterPairPermission = false
            if (Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_ADVERTISE)) discover()
            else open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        screen = DriveView(this, ::act, ::options)
        setContentView(screen)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { sessions.state.collect { refresh() } }
                launch { radios.changes.collect { refresh() } }
                launch {
                    // A sleeping stereo can expose the module several seconds after ACC.
                    repeat(6) {
                        delay(3_200)
                        if (ExternalBluetoothProbe.settled()) return@launch
                        ExternalBluetoothProbe.start(applicationContext)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        DriveHost.visible = true
        getSystemService(NotificationManager::class.java)?.cancel(DriveHost.NOTIFICATION)
        radios.start()
        sessions.onPrivacyMayHaveChanged()
        if (radios.missing().isEmpty() && sessions.state.value is SessionState.Blocked)
            sessions.onSettingsChanged()
        foreground = true
        refresh()
    }

    override fun onPause() {
        foreground = false
        DriveHost.visible = false
        super.onPause()
    }

    override fun onStop() {
        radios.stop()
        super.onStop()
    }

    override fun onDestroy() {
        menu?.dismiss()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun refresh() {
        if (!foreground) return
        val now = SystemClock.elapsedRealtime()
        val arrival = DriveHost.arrival.value
        val allowed = radios.missing().isEmpty()
        val link = sessions.state.value.toLinkState()
        val radio = if (allowed) radios.radio(app.lastPhone) else Radio.CHECKING
        val phones = if (radio == Radio.ANDROID) radios.candidates() else emptyList()
        if (arrival != null && seen != arrival && allowed && now - arrival.whenMs < 20_000 &&
            (arrival.boot || phones.any { it.id.equals(arrival.address, true) })) {
            seen = arrival
            if (arrival.boot) {
                app.gate.newDrive()
                sessions.onCarStarted()
            } else if (prefs.autoConnectBluetooth && !prefs.autoConnectPaused && menu?.isShowing != true) {
                val live = phones.singleOrNull { it.present && it.kind == PhoneKind.ANDROID }
                if (live != null && live.id.equals(arrival.address, true) &&
                    app.gate.acceptReturn(link, live.id, now)) {
                    sessions.onBluetoothPhone(live.id, PhoneKind.ANDROID, live.label)
                    return
                }
            }
        }
        next = DrivePolicy.decide(allowed, radio, phones, app.lastPhone, prefs.autoConnectBluetooth,
            prefs.autoConnectPaused, link.stage)
        val denied = memory.getBoolean("requested", false) &&
            radios.missing().any { !shouldShowRequestPermissionRationale(it) }
        screen.show(Status.panel(next, link, radios.carName, denied, radios.pairingNow))
        if (menu?.isShowing == true || sessions.state.value !is SessionState.Idle) return
        if (app.gate.take(next, now)) {
            val phone = (next as NextStep.Ready).mobile
            if (phone == null) sessions.connect(null, PhoneKind.ANDROID, null)
            else sessions.onHomeShown(phone.id, PhoneKind.ANDROID, phone.label)
        }
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun requestAccess() {
        val permissions = radios.missing().toMutableList()
        if (Manifest.permission.ACCESS_FINE_LOCATION in permissions) permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_ADVERTISE))
            permissions.add(Manifest.permission.BLUETOOTH_ADVERTISE)
        if (Build.VERSION.SDK_INT >= 33 && !Settings.canDrawOverlays(this) &&
            !granted(Manifest.permission.POST_NOTIFICATIONS)) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        memory.edit().putBoolean("requested", true).apply()
        ask.launch(permissions.distinct().toTypedArray())
    }

    private fun discover() = open(PairingSession.discoverableIntent(), Intent(Settings.ACTION_BLUETOOTH_SETTINGS))

    private fun act(action: Action) {
        when (action) {
            Action.GRANT -> requestAccess()
            Action.SETTINGS -> open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
            Action.PAIR -> {
                if (Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_ADVERTISE)) {
                    afterPairPermission = true
                    ask.launch(arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE))
                } else discover()
            }
            Action.BT -> open(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            Action.BT_SETTINGS -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            Action.WIFI -> open(Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS),
                Intent(Settings.ACTION_WIFI_SETTINGS))
            Action.LOCATION -> open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            Action.MICROPHONE -> open(Intent(Settings.ACTION_PRIVACY_SETTINGS))
            Action.CHOOSE -> choose()
            Action.CONNECT -> (next as? NextStep.Ready)?.let { connect(it.mobile) }
            Action.RETURN -> if (sessions.state.value.toLinkState().stage == LinkStage.CONNECTED)
                open(Intent(this, AapProjectionActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            Action.STOP -> { DriveHost.arrival.value = null; sessions.disconnect(); refresh() }
            Action.RETRY -> if (sessions.state.value.toLinkState().stage == LinkStage.FAILED) sessions.retry()
            Action.CHECK -> {
                ExternalBluetoothProbe.start(applicationContext)
                radios.start()
                if (sessions.state.value.toLinkState().stage == LinkStage.FAILED) sessions.retry()
                else if (radios.radio(app.lastPhone) in listOf(Radio.UNREACHABLE, Radio.MISSING)) {
                    toast("Bluetooth yeniden kontrol ediliyor")
                }
                refresh()
            }
        }
    }

    private fun connect(phone: Mobile?) {
        if (sessions.state.value.isActive) return
        if (radios.missing().isNotEmpty()) return requestAccess()
        if (phone == null && radios.radio(app.lastPhone) != Radio.STEREO) return refresh()
        if (phone != null && radios.candidates().none { it.id.equals(phone.id, true) }) return refresh()
        sessions.connect(phone?.id, PhoneKind.ANDROID, phone?.label)
    }

    private fun choose() {
        if (sessions.state.value.isActive) return
        if (radios.missing().isNotEmpty()) return requestAccess()
        val phones = radios.candidates()
        if (phones.isEmpty()) return act(Action.BT_SETTINGS)
        val actions = phones.map { phone -> phone.label to { connect(phone) } } +
            ("Yeni telefon eşleştir" to { act(Action.PAIR) })
        listDialog("Telefon seç", actions)
    }

    private fun listDialog(title: String, items: List<Pair<String, () -> Unit>>) {
        val d = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(title).setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second.invoke() }
            .setNegativeButton("Kapat", null).create()
        d.setOnDismissListener { if (menu === d) { menu = null; screen.post { refresh() } } }
        menu = d
        d.show()
    }

    private fun options() {
        val unified = UnifiedSettingsStore(this)
        fun value(on: Boolean) = if (on) "Açık" else "Kapalı"
        val items = mutableListOf<Pair<String, () -> Unit>>()
        fun option(label: String, block: () -> Unit) { items.add(label to block) }
        if (sessions.state.value.isActive) option("Bağlantıyı kes") { act(Action.STOP) }
        else if (radios.missing().isEmpty() && radios.radio(app.lastPhone) == Radio.ANDROID)
            option("Telefon değiştir") { choose() }
        option("Otomatik bağlantı  ·  " + value(prefs.autoConnectBluetooth)) {
            prefs.autoConnectBluetooth = !prefs.autoConnectBluetooth
            if (prefs.autoConnectBluetooth) { prefs.autoConnectPaused = false; app.gate.newDrive() }
        }
        option("Kontak açılınca başlat  ·  " + value(prefs.startOnBoot)) { prefs.startOnBoot = !prefs.startOnBoot }
        if (Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(this))
            option("Arka plandan açılmaya izin ver") {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            }
        val missing = DevicePreflight.laterPermissions().filterNot { granted(it) }
        if (missing.isNotEmpty()) option("Mikrofon ve bildirim izinleri") { ask.launch(missing.toTypedArray()) }
        val settings = unified.load()
        option("Müziği sürdür  ·  " + value(settings.resumeMusic)) {
            unified.save(settings.copy(resumeMusic = !settings.resumeMusic))
        }
        option("Bağlantı bilgisi") {
            val state = sessions.state.value.toLinkState()
            detail("Bağlantı bilgisi", listOf("Android " + Build.VERSION.RELEASE,
                "Bluetooth  ·  " + radios.detail, "Oturum  ·  " + state.stage.name,
                "Aşama  ·  " + state.step, "Durum  ·  " + (state.problem?.name ?: "—"),
                "Son başarılı telefon  ·  " + (if (app.lastPhone == null) "Yok" else "Kayıtlı")
            ).joinToString("\n"))
        }
        option("Nexus Drive Next  ·  6.0.0 α1") {
            val url = "https://github.com/bilalgunes4772-max/Nexus-drive/tree/next/modular/next"
            listDialog("Açık kaynak", listOf(
                "Nexus Drive Next ve kaynak kodu" to { open(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
                "CarLink ve DiAuto · AGPL 3.0" to { license("AGPL-3.0") },
                "DiPlay · GPL 3.0" to { license("GPL-3.0") }
            ))
        }
        listDialog("Ayarlar", items)
    }

    private fun license(name: String) = detail(name, assets.open("licenses/$name.txt").bufferedReader().use { it.readText() })

    private fun detail(title: String, body: String) {
        menu = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(title).setMessage(body).setPositiveButton("Tamam", null)
            .setOnDismissListener { menu = null; refresh() }.show()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    private fun open(intent: Intent, fallback: Intent? = null) {
        if (runCatching { startActivity(intent) }.isFailure) {
            if (fallback != null) open(fallback) else toast("Bu ekran cihazda kullanılamıyor")
        }
    }
}
