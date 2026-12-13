# Nexus Drive 0.2 — Android test sürümü

Android 8.0+; aynı APK araç kokpiti veya telefon köprüsü olarak çalışır. 0.1 GitHub Actions derlemesi başarılı. 0.2 için Actions sonuçlarına bakın. Fiziksel araç ve telefon üzerinde henüz doğrulanmadı.

## Google Haritalar ve Android Auto
Ana ekran Google Haritalar uygulamasını doğrudan açar. Rota düğmesi Google Maps navigasyon intent'i kullanır; uygulama kurulu değilse web bağlantısı denenir. Android Auto düğmesi araçta zaten bulunan ZLink/TLink/uyumlu alıcıyı başlatır; ayarlardan başka bir alıcı seçilebilir. Bu, Android Auto alıcısı geliştirdiğimiz veya Google Maps görüntüsünü Nexus içinde gömdüğümüz anlamına gelmez. Mevcut Android Auto oturumu alıcı uygulamasında çalışır. Nexus bağımsız Wi-Fi medya/GPS köprüsü kullanır. OSM yalnızca isteğe bağlı GPS önizlemesidir; tam rota motoru değildir.

## İlk eşleşme (park halinde)
1. APK'yı her iki cihaza kurun. Telefon ve araç rollerini seçin; aynı Wi-Fi ağına bağlanın.
2. Telefonda konum, bildirim ve medya erişimi verin; Paylaşımı başlatın.
3. Araç ayarlarına 256 bit eşleşme anahtarını girin. mDNS otomatik keşfi başarısızsa telefonun yerel IP adresini girin.
4. Telefonun müzik uygulamasında parça değiştirin; Nexus başlık, sanatçı ve kapak (varsa) gösterebilir. GPS ve medya paketleri yaklaşık 250 ms aralıklarla gönderilir. Gerçek gecikme ölçülmedi.
5. Google Haritalar veya mevcut Android Auto alıcısını açın. Araç donanımı, izinler ve ağ şartları sonucu etkiler.

## Sınırlamalar
Gömülü Google navigasyon, Android Auto projeksiyon protokolü, uzaktan çağrı/HFP, CANBUS, ses aktarımı ve kontakla otomatik açılış henüz yok. Mevcut Bluetooth ses bağlantısını ve ZLink'i koruyun. AES-GCM taşıma testi CI'da çalışır; güvenlik denetimi değildir. GPS/medya izinleri açık olmalıdır. Debug APK farklı CI imzasıyla üretilebilir; eski test APK'sını kaldırmak gerekebilir. Google Maps SDK anahtarı ya da ücretli harita hesabı kullanılmaz.

## Derleme
Actions > Nexus Drive Android. Başarılı çalıştırmada Nexus-Drive-debug artefaktından APK alın. JDK 17, Gradle 8.9, Android SDK 35.
