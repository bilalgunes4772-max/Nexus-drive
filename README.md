# Nexus Drive 0.1.0 — kaynak ön sürüm

Native Android (Java), Android 8.0+ (API 26), araç ve telefon için aynı APK içinde iki rol. Türkçe yatay kokpit. Android SDK ortamında henüz derlenmedi veya gerçek cihazlarda çalıştırılmadı. Java şifreli çerçeve testi ve XML ayrıştırma başarılı.

## Derleme
Android Studio'da kök dizini açın (JDK 17, Android SDK 35, Gradle 8.9) veya Actions > Nexus Drive Android > Run workflow. Başarılı olursa Nexus-Drive-debug artefaktında APK bulunur. Debug sürümü kişisel test içindir; dağıtım imzası değildir.

## İlk test (araç park halindeyken)
1. Aynı APK'yı telefona ve araca kurun. Telefonda Telefon bağlantısı, araçta Araç ekranı rolünü seçin.
2. İki cihazı aynı yerel Wi-Fi ağına bağlayın. Telefonda konum ve medya erişimini verip Paylaşımı başlat'a dokunun. Bildirimden arka plan paylaşımını izleyin.
3. Araç ekranındaki ayarlardan telefondaki eşleşme anahtarını girin. mDNS keşfi başarısız olursa telefonun yerel IP adresini de girin. Wi-Fi istemci izolasyonu varsa bağlantı kurulmayabilir.
4. Telefonda bir müzik uygulaması açın ve parça değiştirin. Kokpit başlık, sanatçı, kapak (medya oturumu sağlıyorsa), ilerleme ve temel medya komutlarını aktarır. Konum izni ve gerçek GPS verisi varsa harita takip eder.
5. Rota düğmesi cihazda bulunan uyumlu navigasyon uygulamasına yönlendirir. Telefon düğmesi cihazın sistem arama ekranını açmayı dener.
6. Telefon tarafında Paylaşımı durdur ile oturumu kapatın. Anahtar yalnızca kendi cihazınıza verilmelidir.

## Durum ve sınırlamalar
- Yerel TCP, AES-256-GCM, rastgele eşleşme anahtarı, oturum doğrulaması ve komut sıra kontrolü. Üretim düzeyinde güvenlik denetimi yapılmadı.
- Medya ve konum paketleri yaklaşık 350 ms aralıklarla gönderilir; gerçek uçtan uca gecikme ölçülmedi. Medya kaynağı Android MediaSession; uygulamanın sunduğu verilerle sınırlıdır. Ses aktarımı yok, mevcut Bluetooth/A2DP kullanılmalıdır.
- 2D OpenStreetMap canlı konum haritası; internet gerektirir. Kişisel prototip için standart OSM harita katmanı; geniş dağıtımda uygun tile servisi ve kullanım şartları değerlendirilmelidir. Tam gömülü rota, trafik, 3D binalar, hız sınırı ve sesli yönlendirme henüz yok.
- Rehber aktarımı, telefonun uzaktan aranması, HFP ses yönetimi, Android Auto/CarPlay protokolü, CANBUS ve otomatik kontak açılışı henüz yok. Mevcut ZLink'i kaldırmayın.
- Cihaz rolü kaydedilir; uygulama açıldığında yeniden bağlanmayı dener. Telefon servisinin Android tarafından durdurulması, izinler veya farklı ağlar bağlantıyı etkileyebilir.
- Araç üreticisinin Bluetooth uygulamasının sistem arama intent'ini desteklemesi gerekir; arama ekranı açılmıyorsa üreticinin uygulaması kullanılmalıdır.
