# Nexus Drive: bağımsız Android Auto alıcısı
 
Kullanıcı hedefi: ZLink'e yönlendirme yok, telefona zorunlu yardımcı APK yok, Google Haritalar ve aktif Android Auto medya/telefon uygulamaları doğrudan gerçek projeksiyon oturumu üzerinden çalışır. v0.2 korunur; bu dal niteliğindeki derleme farklı paket kimliği ile kurulur.

## Alıcı motoru
Open Headunit (AGPL-3.0), sabit kaynak revizyonu cc94fb39645516118ef29603c63e5a9b4a6f4fd4. https://github.com/andreknieriem/open-headunit
CI doğrudan kaynak kodu derler; ZLink'i çağıran bir launcher değildir. Kaynak ve lisans, APK ile birlikte üretilir. Yerel bağlantı arayüzü Nexus paleti, özgün simge, daha büyük dokunma alanları ve otomatik yeniden bağlantı varsayılanları kullanır. Android Auto'nun telefon tarafından çizilen harita/medya ekranı değişmez; onaylanan tamamen özel kokpit henüz tamamlanmadı.

## Tasarım sınırı
Android Auto ana ekranını telefon üretir ve video olarak gönderir. Bu yüzeyde Google'ın harita ve medya kartlarını keyfi olarak yeniden düzenlemek garanti değildir. Özgün Nexus kontrolleri, bağlantı ekranı, tema ve projeksiyon çevresindeki güvenli alanlar yerel olarak tasarlanabilir. Çoklu ekran ve medya/navigasyon verileri ayrıca araştırılmalıdır. Sahte harita, sahte medya veya sahte bağlantı durumu kullanılmayacak.

## Kabul testleri
- USB doğrudan projeksiyon.
- Yerel Android Auto kablosuz eşleşme ve Bluetooth üzerinden tekrar bağlantı; yardımcı uygulama olmadan.
- Google Haritalar canlı konum, rota, dokunma ve yönlendirme.
- Spotify / YouTube Music aktif kaynak geçişi ve ses.
- Mikrofon ve Bluetooth HFP çağrıları, cihaz uyumuna bağlı.
- Bağlantı kesintisi ve tekrar bağlanma; eski veri ve takılı kare olmaması.
- Gerçek 1024x600 / 1280x720 araç ekranlarında performans ve güvenli dokunma alanları.
- Park halinde test; ZLink kaldırılmamalı. Aynı anda iki alıcı çalıştırılmamalı.

CI derleme başarısı bu testlerin geçtiği anlamına gelmez. Android Auto sertifikası yok. Cihaz firmware'i ve telefon Android Auto sürümüne göre kablosuz uyumluluk değişebilir.
