# Google ile giriş kurulumu

Drive yedeği bu adımlar tamamlanana kadar çalışmaz. Kodda değişiklik gerekmez ve hiçbir gizli bilgi depoya eklenmez.

1. https://console.cloud.google.com adresinde yeni bir proje aç.
2. **APIs & Services > Library** bölümünde **Google Drive API**'yi etkinleştir.
3. **Google Auth Platform** (OAuth izin ekranı) bölümünde uygulama adını ve e-postanı gir, kitleyi **External** seç.
4. **Data Access** bölümünde `https://www.googleapis.com/auth/drive.appdata` iznini ekle.
5. **Audience** bölümünde kendi Gmail adresini test kullanıcısı olarak ekle. Herkese açmak için daha sonra uygulamayı yayına al.
6. **Clients > Create client > Android** seç:
   - Paket adı: `com.turbox.optimizer`
   - SHA-1: `20:1B:92:C0:8C:6F:F1:50:0A:DC:6C:8C:9E:04:25:8B:C4:A3:43:B7`

Web istemcisi veya client secret gerekmez.

Play Store'dan dağıtırsan Google uygulamayı farklı bir anahtarla yeniden imzalayabilir. O zaman Play Console'daki **App signing** SHA-1 değeriyle ikinci bir Android istemcisi oluştur.

## "Hata 8" veya "Hata 10" görürsen
- Drive API'nin ve Android istemcisinin **aynı projede** olduğunu kontrol et.
- Paket adını ve SHA-1'i uygulamadaki hata ekranından kopyalayıp istemcideki değerlerle karşılaştır.
- Giriş yaptığın Gmail adresi test kullanıcıları arasında olmalı.
- Yeni ayarların etkinleşmesi için biraz bekle, sonra Google Play Hizmetleri'ni güncelleyip yeniden dene.

## Gemini
Her kullanıcı kendi anahtarını uygulamada girer. Anahtarı koda, depoya veya sohbete yazma.
