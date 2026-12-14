#!/usr/bin/env python3
from pathlib import Path
import sys, shutil, xml.etree.ElementTree as ET
root=Path(sys.argv[1]); here=Path(__file__).resolve().parent
code=root/"app/src/main/java/com/andrerinas/openheadunit"
res=root/"app/src/main/res"
def edit(p,old,new):
    s=p.read_text(encoding="utf-8")
    assert s.count(old)==1,(p,old)
    p.write_text(s.replace(old,new),encoding="utf-8")
shutil.copyfile(here/"NexusDeviceProfile.kt",code/"utils/NexusDeviceProfile.kt")
p=code/"main/HomeFragment.kt"
edit(p,'        view.findViewById<View>(R.id.nexus_pair_button)?.setOnClickListener { showNexusPairing() }','''        view.findViewById<View>(R.id.nexus_pair_button)?.apply {
            setOnClickListener { showNexusPairing() }
            setOnLongClickListener { showNexusDeviceProfile(); true }
        }''')
edit(p,'            .setMessage(message)\n            .setNegativeButton(android.R.string.cancel, null)\n            .setPositiveButton(R.string.nexus_pair_connect)', '''            .setMessage(message + "\\n\\n" + getString(R.string.nexus_profile_hint))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.nexus_pair_connect)''')
edit(p,'    private fun showNexusPairing() {','''    private fun showNexusDeviceProfile() {
        val ctx = requireContext()
        val b = android.os.Build.MODEL.orEmpty()
        val board = android.os.Build.BOARD.orEmpty()
        val display = android.os.Build.DISPLAY.orEmpty()
        val device = android.os.Build.DEVICE.orEmpty()
        val hw = android.os.Build.HARDWARE.orEmpty()
        val qf = com.andrerinas.openheadunit.utils.NexusDeviceProfile.looksLikeQf(b, board, display, device)
        val dm = resources.displayMetrics
        val cfg = resources.configuration
        val route = NativeAaHandshakeManager.transportRoute(ctx).name
        val settings = App.provide(ctx).settings
        val info = listOf(
            getString(if(qf) R.string.nexus_profile_qf else R.string.nexus_profile_unknown),
            "Model: " + b.take(120),
            "Board: " + board.take(120),
            "Hardware: " + hw.take(120),
            "Build: " + display.take(160),
            "Android: " + android.os.Build.VERSION.RELEASE + " / API " + android.os.Build.VERSION.SDK_INT,
            "Display: " + dm.widthPixels + " × " + dm.heightPixels + " px / " + cfg.screenWidthDp + " × " + cfg.screenHeightDp + " dp",
            "Bluetooth route: " + route,
            "Transport: " + settings.nativeApStrategy.name
        ).joinToString("\\n")
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nexus_profile_title)
            .setMessage(info + "\\n\\n" + getString(R.string.nexus_profile_description))
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.nexus_profile_copy) { _, _ ->
                val clipboard = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Nexus hardware profile", info))
            }
            .setPositiveButton(R.string.nexus_profile_select) { _, _ -> chooseNexusTransport() }
        dialog.show()
    }

    private fun chooseNexusTransport() {
        val ctx = requireContext()
        if(commManager.isConnected || ConnectionStageTracker.stage.value != null) {
            ToastUtils.showToast(ctx,getString(R.string.nexus_profile_busy),Toast.LENGTH_LONG)
            return
        }
        val options = arrayOf(getString(R.string.nexus_profile_hotspot),getString(R.string.nexus_profile_direct))
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nexus_profile_select)
            .setItems(options) { _, choice ->
                if(commManager.isConnected || ConnectionStageTracker.stage.value != null) {
                    ToastUtils.showToast(ctx,getString(R.string.nexus_profile_busy),Toast.LENGTH_LONG)
                    return@setItems
                }
                com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                    .setTitle(options[choice])
                    .setMessage(getString(R.string.nexus_profile_confirm))
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        if(commManager.isConnected || ConnectionStageTracker.stage.value != null) {
                            ToastUtils.showToast(ctx,getString(R.string.nexus_profile_busy),Toast.LENGTH_LONG)
                        } else {
                            val st = App.provide(ctx).settings
                            st.autoConnectLastSession = false
                            st.autoStartOnBoot = false
                            st.autoStartOnScreenOn = false
                            st.autoStartOnWifi = false
                            st.autoStartBluetoothDeviceMacs = emptySet()
                            st.autoKillOemApps = false
                            st.nativeAaIgnoreExternalBt = false
                            st.exitStopsEverything = true
                            st.wifiConnectionMode = WifiLauncherMode.NATIVE
                            st.nativeApStrategy = if(choice == 0)
                                com.andrerinas.openheadunit.connection.wifi.modes.nativeaa.NativeStrategy.HOTSPOT
                            else com.andrerinas.openheadunit.connection.wifi.modes.nativeaa.NativeStrategy.WIFI_DIRECT
                            st.useSystemHotspot = choice == 0
                            st.autoEnableHotspot = false
                            st.videoCodec = "H.264"
                            st.resolutionId = 2
                            st.fpsLimit = 30
                            st.forceSoftwareDecoding = false
                            st.viewMode = com.andrerinas.openheadunit.utils.Settings.ViewMode.SURFACE
                            st.videoFitMode = com.andrerinas.openheadunit.utils.Settings.VideoFitMode.CONTAIN
                            ToastUtils.showToast(ctx,getString(R.string.nexus_profile_saved),Toast.LENGTH_LONG)
                        }
                    }.show()
            }.show()
    }

    private fun showNexusPairing() {''')
strings={
"values":{"nexus_profile_hint":"Hold the Bluetooth tile for hardware details and connection profiles.","nexus_profile_title":"Device and connection profile","nexus_profile_qf":"Possible QF / K706 firmware (not confirmed)","nexus_profile_unknown":"Unconfirmed hardware family","nexus_profile_description":"Read-only hardware details. No serial numbers, Wi-Fi passwords or Bluetooth addresses included. A detected route is not proof of a working session.","nexus_profile_copy":"Copy details","nexus_profile_select":"Select connection profile","nexus_profile_busy":"Cancel the current connection attempt before changing the profile.","nexus_profile_hotspot":"Existing car hotspot · 720p / 30 FPS","nexus_profile_direct":"Wi-Fi Direct · 720p / 30 FPS","nexus_profile_confirm":"Apply H.264, hardware decoding and 720p / 30 FPS. Automatic starts are disabled for this test. Stop the other projection app manually; keep factory Bluetooth services enabled. No network starts now. Use the wireless button when parked.","nexus_profile_saved":"Profile saved. Start wireless manually when parked."},
"values-tr":{"nexus_profile_hint":"Cihaz bilgileri ve bağlantı profilleri için Bluetooth düğmesine uzun bas.","nexus_profile_title":"Cihaz ve bağlantı profili","nexus_profile_qf":"Muhtemel QF / K706 yazılımı (doğrulanmadı)","nexus_profile_unknown":"Donanım ailesi doğrulanmadı","nexus_profile_description":"Salt okunur cihaz bilgileri. Seri numarası, Wi-Fi şifresi ve Bluetooth adresi içermez. Tespit edilen yol bağlantının çalıştığını kanıtlamaz.","nexus_profile_copy":"Bilgileri kopyala","nexus_profile_select":"Bağlantı profili seç","nexus_profile_busy":"Profili değiştirmeden önce bağlantı girişimini iptal et.","nexus_profile_hotspot":"Aracın mevcut erişim noktası · 720p / 30 FPS","nexus_profile_direct":"Wi-Fi Direct · 720p / 30 FPS","nexus_profile_confirm":"H.264, donanım çözme ve 720p / 30 FPS ayarlanır. Bu test için otomatik başlatmalar kapatılır. Diğer projeksiyon uygulamasını elle durdur, fabrika Bluetooth hizmetlerini açık bırak. Şimdi ağ başlatılmaz. Park halinde kablosuz bağlantı düğmesini kullan.","nexus_profile_saved":"Profil kaydedildi. Park halinde kablosuz bağlantıyı elle başlat."}}
for folder, entries in strings.items():
    p=res/folder/"nexus_profile_strings.xml"
    e=ET.Element("resources")
    for k,v in entries.items(): ET.SubElement(e,"string",name=k).text=v
    ET.ElementTree(e).write(p,encoding="utf-8",xml_declaration=True)
test=root/"app/src/test/java/com/andrerinas/openheadunit/utils/NexusDeviceProfileTest.kt"
test.parent.mkdir(parents=True,exist_ok=True)
test.write_text("""package com.andrerinas.openheadunit.utils
import org.junit.Assert.*
import org.junit.Test
class NexusDeviceProfileTest {
    @Test fun modelAndFirmwareHints() {
        assertTrue(NexusDeviceProfile.looksLikeQf("ROCO/K706/K706:10"))
        assertTrue(NexusDeviceProfile.looksLikeQf("QF001.20250408"))
        assertTrue(NexusDeviceProfile.looksLikeQf("qf005"))
    }
    @Test fun genericSocAndBluetoothNameAreNotEvidence() {
        assertFalse(NexusDeviceProfile.looksLikeQf("ums512","MG18 Bluetooth","AndroidAP_3035"))
        assertFalse(NexusDeviceProfile.looksLikeQf("unknownk706x",""))
    }
}
""",encoding="utf-8")
