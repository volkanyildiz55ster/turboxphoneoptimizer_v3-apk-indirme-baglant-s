# Play Store'a yükleme

1. play.google.com/console adresinde geliştirici hesabı aç (ücretli, kimlik doğrulaması ister).
2. `gizlilik_politikasi.html` içine iletişim e-postanı yaz (iki yerde) ve dosyayı herkese açık bir adreste yayınla. Play bu bağlantıyı ister.
3. Yeni uygulama oluştur, `TurboX_v4.2.aab` dosyasını önce **test** kanalına yükle. Yeni kişisel hesaplardan yayın öncesi kapalı test istenebilir; Console güncel şartı gösterir.
4. `magaza_metni.md` ve `gorseller` klasöründeki dosyaları mağaza sayfasına ekle.
5. İzin beyanları:
   - **Ön plan servisi (special use):** Kullanıcının açtığı ısınma ve %80 şarj uyarıları, oyun gibi başka uygulamalar açıkken de çalışmalıdır. Google kısa bir ekran videosu isteyebilir.
   - **Kullanım erişimi:** Yalnızca uygulama boyutlarını cihazda göstermek için.
6. Veri güvenliği formu: Geliştirici veri toplamıyor. Hız testi Cloudflare'e, isteğe bağlı yardımcı ve yedek Google'a bağlandığı için formdaki soruları buna göre dikkatle yanıtla.
7. Google izinleri incelerken ek açıklama isteyebilir veya reddedebilir; onay garanti değildir.
8. Yapay zekâ içeriği: Play, uygunsuz yanıtlar için uygulama içinde bildirme yolu isteyebilir. `app/src/main/res/values/strings.xml` içindeki `support_email` alanına destek e-postanı yaz; Gemini ekranında "Son yanıtı bildir" düğmesi açılır.
9. Hedef kitleyi 18 yaş ve üzeri seç; Gemini API şartları 18 yaş altına yönelik uygulamalara izin vermiyor. Avrupa Ekonomik Alanı, İsviçre ve Birleşik Krallık için ek şartlar olabilir, güncel metni kontrol et: https://ai.google.dev/gemini-api/terms
