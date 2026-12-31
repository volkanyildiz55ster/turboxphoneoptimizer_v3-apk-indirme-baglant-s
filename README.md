# TurboX Phone Optimizer v4.2

Yapımcı / Developer: Volkan Yıldız

![TurboX ekranları](onizleme.png)

## Derleme
1. Klasörü Android Studio'da aç (Android SDK Platform 36 gerekir).
2. Deneme APK'sı: `./gradlew assembleDebug`
3. Yayın için `turbox-release.jks` ve `keystore.properties` dosyalarını bu klasöre koy, sonra:
   - APK: `./gradlew assembleRelease`
   - Play Store paketi: `./gradlew bundleRelease`
4. Testler: `./gradlew testDebugUnitTest`

İmza dosyaları bu depoda yoktur. Onları kimseyle paylaşma ve yedekle. Anahtar kaybolursa uygulama güncellenemez.

## Özellikler
Durum puanı, pil ve şarj bilgisi, pil/sıcaklık geçmişi, hız testi (Cloudflare), büyük ve yinelenen dosya silme,
uygulama boyutları, ısınma ve %80 şarj uyarıları, widget, hızlı ayar düğmesi, 4 hazır tema ve özel renk, Türkçe/İngilizce,
isteğe bağlı Google Drive yedeği ([kurulumu](GOOGLE_KURULUMU.md)) ve kullanıcının kendi anahtarıyla çalışan Gemini yardımcısı.

## Sınırlar
Android, uygulamaların başka uygulamaların RAM'ini veya önbelleğini temizlemesine izin vermez.
Şarj gücü yaklaşıktır. Tarama en fazla 2.500 dosya okur; yinelenen kontrolü 80 MB'a kadar olan dosyalarda yapılır.
