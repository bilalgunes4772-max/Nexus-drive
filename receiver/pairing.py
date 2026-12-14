#!/usr/bin/env python3
"""Expose the real Bluetooth pairing route without changing the vendor's radio or spoofing its name."""
from pathlib import Path
import sys, xml.etree.ElementTree as ET
root=Path(sys.argv[1])
res=root/"app/src/main/res"
code=root/"app/src/main/java/com/andrerinas/openheadunit"
def edit(p,old,new,count=1):
    s=p.read_text(encoding="utf-8")
    assert s.count(old)==count,(p,old)
    p.write_text(s.replace(old,new),encoding="utf-8")
for folder in ("layout","layout-port"):
    p=res/folder/"fragment_home.xml"
    s=p.read_text(encoding="utf-8")
    idx=s.index('<LinearLayout\n',s.index('android:text="@string/wifi"'))
    # Insert a neutral pairing tile next to the wireless tile.
    weight='\n                android:layout_width="0dp"\n                android:layout_weight="1"' if folder=="layout-port" else ''
    tile='''<LinearLayout
                android:id="@+id/nexus_pair_button"
                style="@style/HomeTile"'''+weight+'''>
                <ImageView style="@style/HomeTileIcon" app:srcCompat="@drawable/nexus_ic_bluetooth" />
                <com.andrerinas.openheadunit.view.WordFitTextView
                    style="@style/HomeTileLabel.Wrap" android:text="@string/nexus_pair_title" />
            </LinearLayout>

            '''
    s=s[:idx]+tile+s[idx:]
    p.write_text(s,encoding="utf-8")
    ET.parse(p)
p=code/"utils/HomeUiHelper.kt"
edit(p,'R.id.usb_button, R.id.wifi_button, R.id.self_mode_button, R.id.settings_button, R.id.exit_button,','R.id.usb_button, R.id.wifi_button, R.id.nexus_pair_button, R.id.self_mode_button, R.id.settings_button, R.id.exit_button,',2)
edit(p,'paintTile(settingsTile, tileBackground(context, palette), palette.text, palette.text)','paintTile(settingsTile, tileBackground(context, palette), palette.text, palette.text)\n        rootView.findViewById<ViewGroup>(R.id.nexus_pair_button)?.let { paintTile(it, tileBackground(context, palette), palette.text, palette.text) }')
edit(p,'val connection = tile.id != R.id.settings_button &&','val connection = tile.id != R.id.nexus_pair_button && tile.id != R.id.settings_button &&')
p=code/"main/HomeFragment.kt"
edit(p,'        super.onViewCreated(view, savedInstanceState)\n        renderHome()','        super.onViewCreated(view, savedInstanceState)\n        view.findViewById<View>(R.id.nexus_pair_button)?.setOnClickListener { showNexusPairing() }\n        renderHome()')
edit(p,'    private fun onWifiClicked() {','''    private fun showNexusPairing() {
        val ctx = requireContext()
        val route = NativeAaHandshakeManager.wifiButtonRoute(ctx)
        val module = route == ExternalBtTransportPolicy.WifiButton.MODULE
        val blocked = route == ExternalBtTransportPolicy.WifiButton.REFUSED
        val adapterName = if(module || blocked) null else runCatching {
            BluetoothHelper.getBluetoothAdapter(ctx)?.name?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
        val message = when {
            blocked -> getString(R.string.nexus_pair_blocked)
            module -> getString(R.string.nexus_pair_module)
            adapterName != null -> getString(R.string.nexus_pair_named, adapterName)
            else -> getString(R.string.nexus_pair_unknown)
        }
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nexus_pair_heading)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.nexus_pair_connect) { _, _ -> onWifiClicked() }
        if (!module && !blocked) {
            dialog.setNeutralButton(R.string.nexus_pair_discover) { _, _ ->
                try {
                    startActivity(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                        .putExtra(android.bluetooth.BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120))
                } catch (_: Exception) {
                    try { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
                    catch (_: Exception) { ToastUtils.showToast(ctx, getString(R.string.nexus_pair_unknown), Toast.LENGTH_LONG) }
                }
            }
        }
        dialog.show()
    }

    private fun onWifiClicked() {''')
strings={
"values":{
"nexus_pair_title":"Bluetooth","nexus_pair_heading":"Connect your phone","nexus_pair_named":"On your phone, open Bluetooth settings and pair with %1$s. Keep phone Wi-Fi on. Once paired, tap Connect Android Auto. The car will negotiate its own wireless session.","nexus_pair_unknown":"The Android Bluetooth name could not be read. Open the car Bluetooth settings, make the unit discoverable, and pair from your phone. Keep phone Wi-Fi on. Then connect Android Auto.","nexus_pair_module":"This unit uses its own external Bluetooth module. Pair with the name shown in the car’s original Bluetooth settings (not necessarily the Android radio). Keep phone Wi-Fi on, then connect Android Auto. Nexus uses the detected module route; no ZLink screen is required.","nexus_pair_blocked":"The detected Bluetooth module has no verified Android Auto route yet. Open wireless connection settings and run the Bluetooth module test. Do not change the adapter name or disable the factory Bluetooth service.","nexus_pair_connect":"Connect Android Auto","nexus_pair_discover":"Make discoverable"},
"values-tr":{
"nexus_pair_title":"Bluetooth","nexus_pair_heading":"Telefonunu bağla","nexus_pair_named":"Telefonunun Bluetooth ayarlarını aç ve %1$s cihazıyla eşleş. Telefonun Wi-Fi bağlantısı açık kalsın. Eşleşince Android Auto’yu bağla tuşuna bas. Araç kablosuz oturumu kendi kuracak.","nexus_pair_unknown":"Android Bluetooth adı okunamadı. Araç Bluetooth ayarlarından cihazı görünür yap ve telefonundan eşleş. Telefonun Wi-Fi bağlantısını açık tut. Ardından Android Auto’yu bağla.","nexus_pair_module":"Araç ayrı bir Bluetooth modülü kullanıyor. Aracın kendi Bluetooth ayarlarında görünen adla (örneğin MG18 Bluetooth) telefonundan eşleş. Wi-Fi açık kalsın. Ardından Android Auto’yu bağla. Nexus tespit edilen modül yolunu kullanır.","nexus_pair_blocked":"Bluetooth modülü için doğrulanmış Android Auto bağlantı yolu henüz bulunamadı. Kablosuz bağlantı ayarlarından Bluetooth modül testini çalıştır. Cihazın adını değiştirme veya fabrika Bluetooth hizmetini kapatma.","nexus_pair_connect":"Android Auto’yu bağla","nexus_pair_discover":"Görünür yap"}}
for folder, entries in strings.items():
    p=res/folder/"nexus_pair_strings.xml"
    e=ET.Element("resources")
    for k,v in entries.items(): ET.SubElement(e,"string",name=k).text=v
    ET.ElementTree(e).write(p,encoding="utf-8",xml_declaration=True)
p=res/"drawable/nexus_ic_bluetooth.xml"
p.write_text('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24"><path android:fillColor="#FFFFFF" android:pathData="M11,2H13L19,8L14,12L19,16L13,22H11V14L6,19L4.5,17.5L10,12L4.5,6.5L6,5L11,10Z M13,6V10L16,8Z M13,14V18L16,16Z"/></vector>',encoding="utf-8")
ET.parse(p)
