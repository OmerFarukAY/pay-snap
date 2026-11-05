# PaySnap

PaySnap, restoran ve market adisyonlarını kamera veya galeri aracılığıyla tarayan, cihaz üzerinde (on-device) geometrik satır kümeleme ve Türkçe regex algoritmalarıyla ayrıştıran, interaktif doğrulama ve hesap bölüştürme imkanı sunan bir Android uygulamasıdır (BIL 403 Bitirme Projesi).

---

## 🛠️ Kurulum ve Yapılandırma

### 1. Yerel Geliştirme (Local Development) & API Anahtarı
Uygulama, temel işlevlerini (OCR, geometrik çözümleme, düzenleme ve sağlama) tamamen **çevrimdışı (offline)** ve hiçbir harici API anahtarına ihtiyaç duymadan yerine getirir.

Buruşuk ve silik fişler için opsiyonel olarak sunulan **Gemini Flash Akıllı Onarım (Smart Fallback)** özelliğini yerel geliştirme ortamınızda test etmek için:

1. Proje kök dizinindeki `local.properties` dosyasını açın (veya `local.properties.example` dosyasını kopyalayın).
2. Aşağıdaki satırı ekleyin:
   ```properties
   GEMINI_API_KEY=your_gemini_api_key_here
   ```
3. Projeyi derleyin (`./gradlew assembleDebug`).

> [!NOTE]
> `GEMINI_API_KEY` tanımlı değilse veya boş bırakılırsa uygulama derlenmeye devam eder; yalnızca arayüzdeki AI butonu devre dışı kalır ve *"AI için API anahtarı tanımlı değil"* bilgilendirmesi gösterilir.

---

## 🔐 Güvenlik ve Canlı Sistem Mimarisi (Production Architecture Note)

> [!CAUTION]
> **İstemci Güvenliği Uyarısı:**
> Android uygulamalarında `BuildConfig` veya kaynak kod içine gömülen API anahtarları, derlenen APK dosyasından tersine mühendislik araçlarıyla (`jadx`, `apktool`, `strings`) kolaylıkla ayıklanabilir.
> 
> Projedeki `local.properties` $\to$ `BuildConfig` yaklaşımı **yalnızca yerel geliştirme, prototipleme ve akademik değerlendirme** içindir.
> 
> **Canlı (Production) Ortam İçin Mimari:**
> Canlıya alınacak bir sistemde istemci cihazlara doğrudan genel Gemini API anahtarları verilmemelidir. Bunun yerine istekler; kullanıcı kimlik doğrulaması (Auth), hız sınırlama (Rate Limiting), kota denetimi ve kötüye kullanım koruması (App Check / DeviceCheck) sağlayan **güvenli bir ara sunucu (Backend Proxy)** veya **Firebase AI Logic** üzerinden yönlendirilmelidir.

