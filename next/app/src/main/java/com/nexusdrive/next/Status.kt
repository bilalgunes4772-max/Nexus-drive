// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import com.carlink.core.core.LinkNoticeKind
import com.carlink.core.core.LinkProblem
import com.carlink.core.core.LinkStage
import com.carlink.core.core.LinkState

enum class Action(val label: String) {
    GRANT("İzinleri ver"), SETTINGS("İzinleri aç"), PAIR("Eşleştir"), CHOOSE("Telefon seç"),
    CONNECT("Bağlan"), STOP("Durdur"), RETURN("Ekrana dön"), RETRY("Tekrar dene"),
    BT("Bluetooth’u aç"), BT_SETTINGS("Bluetooth ayarları"), WIFI("Wi-Fi’yi aç"),
    LOCATION("Konumu aç"), CHECK("Yeniden kontrol et"), MICROPHONE("Mikrofon ayarları")
}

data class Panel(val title: String, val hint: String, val action: Action? = null, val progress: Int = 0)

object Status {
    fun panel(step: NextStep, link: LinkState, name: String?, denied: Boolean, pairing: Boolean): Panel = when (step) {
        NextStep.Access -> Panel("İlk bağlantı", "Telefonunu bulmak için yakın cihazlara ve hassas konuma izin ver.",
            if (denied) Action.SETTINGS else Action.GRANT)
        NextStep.Probe -> Panel("Hazırlanıyor", "Aracın Bluetooth bağlantısı kontrol ediliyor.")
        NextStep.EnableBluetooth -> Panel("Bluetooth kapalı", "Bu ekranda Bluetooth’u aç. Eşleşen telefonlar burada görünecek.", Action.BT)
        NextStep.NoRadio -> Panel("Bluetooth bulunamadı", "Teybin Bluetooth’u Android’e görünmüyor. Cihaz açıldıktan sonra yeniden kontrol et.", Action.CHECK)
        NextStep.NoModule -> Panel("Kontrol tamamlanamadı", "Teybin Bluetooth bilgileri okunamadı.", Action.CHECK)
        NextStep.Restricted -> Panel("Bluetooth erişimi kısıtlı", "Teyp uygulamanın modüle erişimini engelledi. Android de eşli bir telefon göstermiyor.", Action.CHECK)
        NextStep.Unverified -> Panel("Bluetooth servisi tanınmadı", "Teybin bağlantı servisi doğrulanamadı. Telefon bilgileri paylaşılmadı.", Action.CHECK)
        NextStep.Pair -> if (pairing) Panel("Eşleştiriliyor", "İki ekrandaki eşleştirme kodunu kontrol et.")
            else Panel("Telefonunu eşleştir", if (name.isNullOrBlank())
                "Telefonda Bluetooth’u aç. İlk bağlantı için bu ekranı görünür yap."
                else "Telefonunun Bluetooth ayarlarından «$name» cihazını seç.", Action.PAIR)
        NextStep.Choose -> Panel("Hangi telefon?", "Android Auto için kullanacağın telefonu seç.", Action.CHOOSE)
        is NextStep.Ready -> Panel(step.mobile?.label ?: "Araç Bluetooth’u",
            if (step.automatic) "Kablosuz Android Auto bağlantısı hazır." else "Android Auto’yu bu ekranda başlat.", Action.CONNECT)
        NextStep.FollowSession -> when (link.stage) {
            LinkStage.CONNECTED -> Panel("Bağlandı", link.phoneName ?: "Android Auto", Action.RETURN, 5)
            LinkStage.FAILED -> failure(link.problem)
            else -> {
                val retry = link.notice?.kind in listOf(LinkNoticeKind.RECOVERING, LinkNoticeKind.RETRYING)
                val (title, hint) = when {
                    retry -> "Yeniden bağlanıyor" to "Önceki bağlantı tekrar deneniyor."
                    link.step >= 4 -> "Görüntü bekleniyor" to "İlk görüntü geldiğinde Android Auto açılacak."
                    link.step == 3 -> "Bağlantı kuruluyor" to "Telefondaki Android Auto isteğini kontrol et."
                    link.step == 2 -> "Telefon yanıt verdi" to "İlk kullanımda telefondaki izni onayla."
                    else -> "Telefon bekleniyor" to "Telefonda Bluetooth ve Wi-Fi açık olmalı."
                }
                Panel(title, hint, Action.STOP, link.step.coerceIn(1, 4))
            }
        }
    }

    private fun failure(problem: LinkProblem?) = when (problem) {
        LinkProblem.BLUETOOTH_OFF -> Panel("Bluetooth kapalı", "Bağlantıya devam etmek için Bluetooth’u aç.", Action.BT)
        LinkProblem.PHONE_NOT_PAIRED, LinkProblem.PAIRING_LOST ->
            Panel("Eşleştirme gerekiyor", "Telefonu araçla yeniden eşleştir.", Action.BT_SETTINGS)
        LinkProblem.WIFI_OFF -> Panel("Wi-Fi kapalı", "Wi-Fi’yi açıp geri dön. Ağ seçmen gerekmiyor.", Action.WIFI)
        LinkProblem.LOCATION_OFF -> Panel("Konum kapalı", "Bu cihaz kablosuz bağlantı için konum hizmetini istiyor.", Action.LOCATION)
        LinkProblem.PERMISSIONS -> Panel("İzin eksik", "Yakın cihazlara ve hassas konuma izin ver.", Action.SETTINGS)
        LinkProblem.CAR_HOTSPOT_OFF, LinkProblem.CAR_HOTSPOT_DETAILS_MISSING, LinkProblem.CAR_WIFI_SETUP_FAILED ->
            Panel("Kablosuz ağ kurulamadı", "Teybin Wi-Fi bağlantısını kontrol et. Bu cihaz otomatik ağ kurmayı desteklemeyebilir.", Action.WIFI)
        LinkProblem.PHONE_REFUSED_WIFI, LinkProblem.PHONE_DID_NOT_JOIN, LinkProblem.PHONE_NEVER_REACHED_CAR ->
            Panel("Telefon ağa katılmadı", "Telefonda Wi-Fi’yi aç ve Android Auto isteğini kontrol et.", Action.RETRY)
        LinkProblem.BLUETOOTH_UNUSABLE, LinkProblem.EXTERNAL_BLUETOOTH, LinkProblem.EXTERNAL_MODULE ->
            Panel("Araç bağlantısı kurulamadı", "Bluetooth servisi bağlantı kuramadı. Ayrıntılar Ayarlar’daki Bağlantı bilgisi bölümünde.", Action.CHECK)
        LinkProblem.PHONE_DID_NOT_ANSWER, LinkProblem.BLUETOOTH ->
            Panel("Telefon yanıt vermedi", "Telefonun araçla eşleştiğini ve Android Auto’nun açık olduğunu kontrol et.", Action.RETRY)
        LinkProblem.WRONG_PHONE_TYPE -> Panel("Telefon uyumsuz", "Android Auto destekli bir telefon seç.", Action.CHOOSE)
        LinkProblem.PICTURE_DECODER -> Panel("Görüntü açılamadı", "Ekran görüntüyü çözemedi. Bağlantıyı yenile.", Action.RETRY)
        LinkProblem.LINK_TOO_WEAK -> Panel("Sinyal zayıf", "Telefonu ekrana yaklaştırıp tekrar dene.", Action.RETRY)
        LinkProblem.MIC_PRIVACY -> Panel("Mikrofon kapalı", "Cihazın mikrofon erişimini kontrol et.", Action.MICROPHONE)
        else -> Panel("Bağlantı tamamlanamadı", "Telefondaki Android Auto bildirimini kontrol edip tekrar dene.", Action.RETRY)
    }
}
