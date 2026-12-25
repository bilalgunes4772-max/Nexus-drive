# Nexus Drive Next

Astra H gibi sonradan takılan Android ekranlar için bağımsız kablosuz Android Auto alıcısı. Deneme sürümü 6.0.0-alpha2. Android 7.1 (API 25) ve üzeri. Uygulama kimliği `com.nexusdrive.next.testdrive`. Normal Nexus Drive kurulumu ve güncelleme kanalı ayrı kalır.

## Bu sürümde

Önceki deneme sürümü iki belirsiz modül sonucunda Android telefonlarını süzmeden bağlantıyı kesebiliyordu. Eşleşmeler artık bağımsız okunur. Android tarafında uygun bir telefon varsa belirsiz işaretlerin telefonu gizlemesi önlenir. Modülün geç başlaması, sistemin erişimi reddetmesi ve servisin doğrulanamaması ayrı değerlendirilir. Bir servis tek başına cihazı tanımlamaz. Yeniden kontrol, bitmiş bir ölçümü kullanmaz. Ölçüm sayısı Ayarlar → Bağlantı bilgisi bölümündedir.

Deneme paketinin imzası her derlemede değişir. Önceki deneme sürümü yüklüyse yalnızca Nexus Drive Next kaldırılır. Next’in uygulama verileri sıfırlanır. Ana Nexus Drive ve ZLink korunur.

## İlk kullanım

1. Araç park halindeyken APK’yı multimedya ekranına kur. Telefona ikinci bir Nexus uygulaması gerekmez. Aynı anda bir yansıtma uygulaması çalıştır.
2. Nexus Drive Next’i aç. Android’in gerekli izinlerini onayla. Telefonda Wi-Fi ve Bluetooth açık olmalı. Telefon daha önce eşleşmediyse ilk seferde aracın Bluetooth’u ile eşleştir. Telefon Android Auto onayı isteyebilir.
3. Birden çok uygun telefon varsa ilkinde birini seç. Sonraki açılışlarda otomatik bağlantı son başarılı telefonu önceliklendirir. Teybin kendi modülünde telefon seçimi teybe aittir.
4. Ekran açıldığında Google Haritalar, müzik ve aramaların yerleşimini Android Auto belirler. Ayrı oynatıcı eklenmez. Müziği sürdür ayarı son oturumda çalan medyayı devam ettirmeyi dener.

Ayarlar sağ üsttedir. Mikrofon ve bildirimler isteğe bağlıdır. Android arka plandan açılmayı kısıtlarsa ve uygulama ekranda değilse izin verilen cihazlarda bildirim çıkar. Android 10 ve üzerinde otomatik açılış için gerekirse uygulamaya diğer uygulamaların üzerinde gösterme izni verebilirsin. Bazı teypler açılış olayını uygulamalara iletmez. Durdur komutu otomatik başlamayı 10 dakika duraklatır. Bağlan komutu beklemeyi kaldırır.

## Tasarım

- `NexusApp` kendi uygulama sürecini ve çekirdeğin ayrı `:aa` sürecini kurar. İlk video karesi doğrulandığında Android Auto’ya ait başarılı kablosuz oturumun telefon kimliği yerel olarak saklanır. Ana ekranın kapanması bu gözlemi durdurmaz.
- `RadioSource` bağlı telefonları işletim sistemindeki eşleşmelerle karşılaştırır. Çekirdek Android Bluetooth ve desteklenen harici modül sinyallerini inceler. Bir ürün adıyla uyumluluk varsayılmaz. Yanıt vermeyen bir modül, normal Bluetooth erişiminin yerini tutmaz.
- `DrivePolicy` ve `LaunchGate` ilk bağlantıyı, tercih sırasını, yeniden girişleri ve duraklamayı yönetir. `SessionManager` her bağlantı için bir oturum, zaman aşımı, sınırlı kurtarma ve çalışmış kablosuz yolu hatırlama işlerini yürütür. Kullanıcıya bağlantı türü listesi veya ağ parolası formu gösterilmez. Altyapı Bluetooth ve Wi-Fi kullanır.
- `DriveHost` gelen telefon bilgisini kısa süreli olarak uygulama içinde tutar. Dışarıdan başlatılabilen ekran adres ya da komut kabul etmez. Uygulama ZLink’i açmaz, durdurmaz veya onun adına çalışmaz. Kök yetkisi, ek APK, USB devralma veya otomatik güncelleme kullanılmaz.
- `Status` ve `DriveView` tek işlem önerir. Bağlantı bilgisi ekranında adres, ağ adı ve parola yer almaz. Çekirdek kendi uygulama dizininde yerel tanılama kaydı tutabilir. Kaynak kodu ve lisanslara Ayarlar’dan ulaşılır.

## Derleme ve kontrol

Sabitlenen [CarLink 1.1.0 kaynak kodu](https://github.com/F-e-n-y-x/CarLink/tree/48e36ed07a1561d0fb1a5ad6c988e00d6e9cb4bd) JDK 25, Android SDK 36 ve 37.1, NDK 29.0.14206865 ile 28.2.13676358 ve CMake 3.22.1 kullanır. GitHub Actions’ın kullandığı tam adımlar `.github/workflows/next.yml` içindedir. Depo kökünden aşağıdaki komutlar ayrı bir Gradle projesi üretir. Kaynak paketinde `project/` hazır gelir.

```sh
git clone --no-checkout https://github.com/F-e-n-y-x/CarLink.git upstream
git -C upstream checkout --detach 48e36ed07a1561d0fb1a5ad6c988e00d6e9cb4bd
bash next/assemble-tree.sh upstream project
cd project
python3 scripts/resource_collisions.py --check
./gradlew --no-configuration-cache :app:assembleDebug :app:testDebugUnitTest :carlink-core:testDebugUnitTest
cd ..
bash next/verify.sh project verification
```

CI paketi geçici Android debug anahtarı ile imzalanır. Deneme paketinin bir sonraki derlemesi farklı anahtar kullanırsa yalnızca Next’i kaldırıp kurmak ve ilk ayarları yenilemek gerekebilir. Bu sürüm ana OTA imzasını ya da yayın anahtarını kullanmaz.

Yazılım ve emülatör kontrolleri fiziksel araç uyumluluğunu ölçmez. Araçta ilk eşleşme, iki kontak döngüsü, ses ve telefon görüşmeleri, dokunma gecikmesi, bağlantı kopması ve tekrar bağlanma park halinde ayrıca denenmelidir. İki telefonda deneme belirli bir multimedya ünitesinin Bluetooth donanımını doğrulamaz. Üreticinin kapalı modülleri desteklenmeyebilir.

## Kaynak ve lisans

Nexus Drive Next’in yeni uygulama kodu AGPL-3.0-only kapsamında sunulur. Bu sürüm 25 Aralık 2026 tarihinde özgün Türkçe ana ekran ve telefon seçimiyle hazırlandı. Derleme ağacına uygulanan tek kaynak değişikliği, sabitlenmiş CarLink sürümüne elle yenileme işlevi ekleyen `refresh-probe.patch` dosyasıdır. Tam kaynak arşivi uygulanmış haliyle derlenir. Önceki `receiver/` ve `app/` projeleri bu APK’ya alınmaz.

CarLink ve DiAuto AGPL-3.0, DiPlay GPL-3.0 lisanslıdır. Üst projenin iki motoru modül bağımlılığı olarak gelir. Bu arayüz kablosuz Android Auto’yu hedefler. CarPlay kimlik dosyaları dahil edilmez. Özgün telif ve lisans bilgileri derlenebilir kaynak paketindeki `project/LICENSE`, `project/CarLink-README.md`, `project/vendor/diauto/` ve `project/vendor/diplay/` içinde korunur. APK içinde iki lisans metni de bulunur.
