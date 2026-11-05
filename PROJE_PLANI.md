# 🧾 PaySnap – Akıllı Adisyon Çözümleyici ve İnteraktif Hesap Bölüştürücü
**2 Kişilik Ekip & 8 Haftalık (2 Ay) Kotlin/Android Final Projesi Planı**

> **Projenin Akademik/Mühendislik Farkı (Hocaya Savunma Noktası):**
> Bu proje sadece hazır bir OCR kütüphanesini çağırıp ekrana metin basan standart bir tarayıcı değildir. ML Kit'ten gelen dağınık metin kutularının $(x, y)$ koordinat uzayını analiz eden **Geometrik Satır Kümeleme (Bounding-Box Clustering)** algoritması, **Otomatik Toplam Sağlaması (Cross-Check Validation)** ve **Çoklu Kişi/Oran Dağıtım Matematiği** içerir. Ayrıca, aşırı silik veya yıpranmış fişleri kurtarmak ve harcama analizi üretmek için **Hibrit Generative AI (Google Gemini Flash)** desteği barındırır. Tamamen yerel algoritma öncelikli (on-device first) çalışır.

---

## 1. Sistem Mimarisi ve Veri Akışı

Uygulama uçtan uca 5 ana aşamadan oluşur. İki geliştiricinin birbirini hiç bloklamadan paralel çalışabilmesi için sistem **Görüntü, Çözümleme & AI Katmanı (Geliştirici A)** ve **Bölüştürme, Veri & Çıktı Katmanı (Geliştirici B)** olarak ikiye ayrılmıştır:

1. **Geliştirici A (Görüntü İşleme, Çözümleme & Hibrit AI Motoru):**
   `CameraX / Galeri` -> `ML Kit OCR v2` -> `Geometrik Satır Eşleştirme (Y-Clustering)` -> `Regex Fiyat/Adet & Toplam Sağlaması` -> *(Gerekirse: Opsiyonel Gemini Flash AI Fallback)* -> **`ParsedReceipt`**
2. **Geliştirici B (Dağıtım Motoru, Veri & UI):**
   **`ParsedReceipt`** -> `İnteraktif Dağıtım Ekranı (Compose)` -> `Matematiksel Bölüştürme Motoru` -> `Room DB (Geçmiş & İstatistik)` + `TR Karekod (QR) & PDF/Görsel Fiş`

---

## 2. Teknoloji Yığını (Tech Stack)

| Katman | Teknoloji / Kütüphane | Seçilme Nedeni |
| :--- | :--- | :--- |
| **Programlama Dili** | **Kotlin 2.0+** (`Coroutines`, `StateFlow`) | Asenkron görüntü işleme ve reaktif durum yönetimi |
| **Arayüz (UI)** | **Jetpack Compose (Material 3)** | Sürükle-bırak / dokun-ata fiş bölüştürme kartları ve özel `Canvas` çizimleri için |
| **Mimari & DI** | **MVVM + Hilt** (veya Koin) | 2 kişinin kodlarının birbirine karışmaması ve temiz modüler yapı |
| **Kamera & Tarama** | **CameraX** + **ML Kit Document Scanner** | Fişi perspektif olarak düzleştirme, kırpma ve net fotoğraf çekme |
| **Cihaz İçi OCR** | **Google ML Kit Text Recognition v2** | İnternet gerektirmeden milisaniyeler içinde metin bloklarını ve koordinatlarını çıkarma |
| **Generative AI (Hibrit Destek)** | **Google Generative AI SDK (Gemini Flash)** | Silik/yıpranmış fişlerde akıllı fallback onarımı ve harcama içgörüsü (Geliştirici A) |
| **Veritabanı** | **Room Database** | Geçmiş adisyonları, arkadaş gruplarını ve kişi bazlı borç/harcama istatistiklerini tutma |
| **Çıktı & Paylaşım** | **ZXing (QR)** + **Android PdfDocument** | Kişiye özel ödeme özeti PDF'i ve IBAN gömülü QR kod üretme |

---

## 3. Çekirdek Algoritma ve Hibrit AI Desteği

Gerçek bir restoran veya market fişinde ürün adı en solda (`"2 AD LAHMACUN"`), fiyat ise en sağda (`"*280,00"`) yer alır. Standart OCR bunları **iki ayrı ve bağımsız metin kutusu** olarak döndürür. **Geliştirici A**'nın geliştireceği hibrit çözümleme akışı şu 5 adımdan oluşur:

1. **Y-Ekseni Kümeleme (Vertical Line Clustering - Yerel Algoritma):**
   * ML Kit'in döndürdüğü her `Text.Line` nesnesinin ekrandaki `boundingBox` (`Rect`) koordinatları alınır.
   * Her kutunun dikey merkezi `centerY = (top + bottom) / 2` ve satır yüksekliği `h = bottom - top` hesaplanır.
   * `|centerY_1 - centerY_2| < 0.6 * h` koşulunu sağlayan tüm metin kutuları **aynı satırda** kabul edilip tek bir `RawReceiptRow` altında birleştirilir ve kendi içinde `X` koordinatına (`left`) göre soldan sağa sıralanır.
2. **Üst/Alt Bilgi (Header/Footer) Filtreleme:**
   * `"VERGİ"`, `"MERSİS"`, `"TARİH"`, `"FİŞ NO"`, `"KDV"`, `"TOPKDV"`, `"NAKİT"`, `"KREDİ"` gibi anahtar kelimeleri içeren satırlar ürün listesinden elenir.
   * `"TOPLAM"` veya `"GENEL TOPLAM"` satırı yakalanarak fişin resmi toplam tutarı (`detectedTotal`) olarak ayrılır.
3. **Adet, Ürün Adı ve Fiyat Ayrıştırma (Regex Parser):**
   * Satırın en sağındaki elemandan fiyat deseni (`[*₺]?\s*(\d+[.,]\d{2})`) yakalanır.
   * Satırın sol başındaki adet deseni (`^(\d+)\s*(?:[xX*]|AD\.?|ADET)?\s+(.+)`) ayrıştırılır (ör. `adet = 2`, `ürün = "Lahmacun"`, `toplamFiyat = 280.0`, `birimFiyat = 140.0`).
4. **Matematiksel Sağlama (Cross-Check Validation):**
   * Ayrıştırılan tüm ürünlerin toplamı ile fişteki `"TOPLAM"` satırı karşılaştırılır.
   * Eşleşiyorsa ekranda **"✅ Fiş %100 Doğrulukla Çözümlendi"** rozeti çıkar. Fark varsa şüpheli satırlar sarı renkle işaretlenir.
5. **✨ Hibrit Generative AI Desteği (Gemini Flash Smart Fallback & Insights):**
   * Fiş çok buruşuk, silik veya katlanmışsa ve yerel algoritmanın sağlama testi tutmazsa kullanıcıya **"✨ Yapay Zeka ile Düzelt (Gemini)"** seçeneği sunulur.
   * Gemini Flash modeli multimodal görüntü ve ham OCR metniyle beslenerek şüpheli satırları ve toplam tutarı saniyeler içinde onarır.
   * Ayrıca çözümlenen adisyondan tek tıkla masanın harcama içgörüsünü özetleyen (*"Masanın bütçe şampiyonu", "Kişi başı ortalama tüketim"*) mini bir AI notu üretilir.

---

## 4. İki Kişilik Net Görev Dağılımı

### Ortak Veri Sözleşmesi (`domain/model/ParsedReceipt.kt`)
```kotlin
data class ParsedReceipt(
    val merchantName: String?,          // Restoran/Market adı (ilk satırlardan)
    val receiptDate: String?,           // Fiş tarihi
    val items: List<ReceiptItem>,       // Ayrıştırılan ürünler
    val detectedTotal: Double?,         // Fişte yazan "TOPLAM" tutarı
    val calculatedTotal: Double,        // Kalemlerin toplamı
    val isTotalMatched: Boolean,        // detectedTotal == calculatedTotal sağlaması
    val aiInsightNote: String? = null   // Opsiyonel Gemini harcama içgörü notu
)

data class ReceiptItem(
    val id: String,
    val name: String,                   // Örn: "Karışık Pizza"
    val quantity: Int,                  // Örn: 2
    val totalPrice: Double,             // Örn: 480.0
    val unitPrice: Double,              // Örn: 240.0
    val confidenceWarning: Boolean = false // Şüpheli OCR satırı mı?
)
```

### 👨‍💻 Geliştirici A: Görüntü İşleme, OCR, Çözümleme Motoru ve AI Entegrasyonu (Adım 1-5 Tamamlandı ✅)
1. **Kamera & Belge Kırpma Modülü:** ✅ `CameraX` ile fiş çekimi, galeriden fiş seçimi, Apple HIG vizör ve tek tıkla test modu.
2. **ML Kit OCR Entegrasyonu:** ✅ Cihaz üzerinde metin bloklarının ve `Rect` koordinatlarının çıkarılması, bounding box overlay çizimi.
3. **Geometrik Satır Eşleştirme Motoru (`ReceiptGeometryParser`):** ✅ Y-ekseni kümeleme, eğiklik toleransı ve X-ekseni sıralama algoritması.
4. **Metin & Fiyat Çözümleyici (`ReceiptTextTokenizer`):** ✅ Kuruş tabanlı güvenli para ayrıştırıcı (`parsePriceKurus`), Türkçe Regex kuralları ve Genel Toplam sağlaması.
5. **Tarama Doğrulama & Düzenleme Ekranı (UI):** ✅ `ReceiptEditor` ile kalem düzenleme, adet stepper'ı, silme/geri alma ve uyuşmazlık onay dialogları.
6. **Hibrit Generative AI Modülü (Gemini 2.5 REST Entegrasyonu):** ✅ Bulut onay diyaloğu (Consent), akıllı fiş onarımı (Smart Fallback), bağımsız AI geri alma ve harcama içgörüleri (Insights).

### 👨‍💻 Geliştirici B: Hesap Dağıtım Motoru, Veritabanı ve Paylaşım/UI
1. **Matematiksel Hesap Bölüştürme Motoru (`BillSplitCalculator`):**
   * Çoklu adet bölme (Örn: `"3x Çay"` kaleminin 2 tanesini Ahmet'e, 1 tanesini Ömer'e atama).
   * Ortak ürün bölme (Örn: Ortaya söylenen `"Künefe"`yi masadaki 4 kişiye eşit bölme).
   * Kupon indirimini veya Garson Bahşişini (%10) kişilerin harcama oranına göre (`Proportional Tip/Discount`) adil dağıtma.
2. **İnteraktif Dağıtım Ekranı (UI):** Üstte masadaki kişilerin avatarları, altta fiş kalemleri; dokunarak veya sürükleyerek ürünleri kişilere atama ve anlık kişi başı tutar animasyonları.
3. **Room Veritabanı & Gruplar:** Kayıtlı arkadaş grupları ("Ev Arkadaşları", "Proje Ekibi"), geçmiş adisyon arşivi ve aylık harcama istatistikleri.
4. **Ödeme QR Kodu & PDF/Görsel Fiş Üretici:** Kişi bazlı detaylı adisyon özeti (PDF veya WhatsApp'tan atılabilir şık görsel kart) + IBAN ve tutar bilgisini içeren **QR Kod** ekranı.

---

## 5. Hafta Hafta (8 Haftalık) Çalışma ve Teslimat Planı

| Hafta | 👨‍💻 Geliştirici A Görevleri | 👨‍💻 Geliştirici B Görevleri | 🎯 Hafta Sonu Çıktısı (Milestone) |
| :---: | :--- | :--- | :--- |
| **1. Hafta** | Proje kurulumu, Git repo açılışı, `CameraX` ve Galeri izinlerinin/ekranının hazırlanması. | Paket mimarisinin kurulması, `Room` veritabanı tablolarının (`ReceiptEntity`, `PersonEntity`) ve Navigasyon yapısının yazılması. | Ortak `ParsedReceipt` modeli hazır; sahte (Mock) veriyle ekranlar arası geçiş çalışıyor. |
| **2. Hafta** | `ML Kit Text Recognition` entegrasyonu ve ham metin kutularının fotoğraf üzerinde `Canvas` ile çizdirilmesi. | Arkadaş grubu / Kişi ekleme ekranı (İsim, Renk, IBAN/Telefon) ve temel Fiş Listeleme ana ekranı. | Fotoğraf çekildiğinde ekranda OCR kutuları görünüyor; kişiler veritabanına kaydediliyor. |
| **3. Hafta** | **Çekirdek Algoritma Haftası:** Y-Ekseni satır eşleştirme (`ReceiptGeometryParser`) ve Türkçe fiyat/adet Regex motorunun yazılması. | **Çekirdek Algoritma Haftası:** `BillSplitCalculator` (Adet bölme, ortak ürün bölme, oranlı bahşiş/indirim) ve birim testleri. | Gerçek fiş fotoğrafından ürün/fiyat listesi çıkıyor; bölüştürme matematiği hatasız çalışıyor. |
| **4. Hafta** | **🔄 Ara Birleştirme:** Fiş doğrulama ve manuel satır düzenleme/ekleme ekranının tamamlanması. | **🔄 Ara Birleştirme:** İnteraktif Ürün Atama (Kişi seçip ürüne dokunma) ekranının tamamlanması ve A'nın çıktısına bağlanması. | **🔥 MVP Hazır:** Fotoğraf çek -> Ürünleri tanı -> Kişilere dağıt -> Sonucu gör akışı uçtan uca çalışıyor! |
| **5. Hafta** | Matematiksel sağlama (`Kalemler Toplamı == Fiş Toplamı`) algoritması ve şüpheli satır vurgulama sistemi. | `ZXing` ile IBAN/Tutar QR kodu üretimi ve kişi bazlı şık **Görsel/PDF Adisyon Özeti** paylaşım modülü. | WhatsApp'tan tek tıkla "Senin payın 340 TL, yediklerin şunlar" görseli/PDF'i gönderilebiliyor. |
| **6. Hafta** | Görüntü ön işleme kalibrasyonu + **Gemini Flash SDK entegrasyonu** (Silik/uyumsuz fişler için Akıllı Fallback butonu & AI Harcama İçgörüsü). | Harcama geçmişi arşivi, fiş içinde arama ve grafikli özet ekranı (En çok harcanan mekanlar, kişi bazlı özetler). | Silik fişlerde Gemini AI fallback çalışıyor; farklı fiş türlerinde yüksek başarı + Zengin arşiv/istatistik ekranı. |
| **7. Hafta** | Birim testleri (`ReceiptParserTest`), uç durumlar (silik fiş, çok satırlı ürün adı) ve performans optimizasyonu. | Material 3 UI/UX cilalama, Karanlık Mod (Dark Mode), animasyonlar ve boş durum (Empty State) ekranları. | Uygulama mağazaya çıkacak kalitede hatasız ve akıcı. |
| **8. Hafta** | Sunum için 5 farklı zorlukta "Demo Fiş Seti" hazırlama ve algoritma/AI sunum slaytları. | Uygulama tanıtım videosu (ekran kaydı), mimari diyagramlar ve proje final raporu. | **🎓 Final Sunumu ve Teslim!** |

---

## 6. Önerilen Proje Paket Yapısı (Clean Architecture)

```text
com.example.paysnap/
├── data/
│   ├── ai/                 # Google Generative AI (Gemini Flash) Fallback & Promptlar (Kişi A)
│   ├── local/              # Room Database, DAO'lar, Entity sınıfları (Kişi B)
│   ├── ocr/                # ML Kit OCR Veri Kaynağı ve Görüntü Ön İşleme (Kişi A)
│   └── repository/         # Repository implementasyonları
├── domain/
│   ├── model/              # ParsedReceipt, ReceiptItem, Person, SplitSummary (Ortak)
│   ├── parser/             # ReceiptGeometryParser, ReceiptTextTokenizer (Kişi A)
│   └── calculator/         # BillSplitCalculator (Kişi B)
├── ui/
│   ├── navigation/         # Compose NavHost (Ortak)
│   ├── scanner/            # Kamera, Kırpma ve OCR Kutuları Ekranı (Kişi A)
│   ├── verification/       # Çözümlenen Fişi Doğrulama, Düzenleme & AI Düzeltme Ekranı (Kişi A)
│   ├── split/              # İnteraktif Kişilere Dağıtım Ekranı (Kişi B)
│   ├── summary/            # Kişi Bazlı Özeti, QR Kod ve PDF Paylaşım Ekranı (Kişi B)
│   └── history/            # Geçmiş Fişler, Gruplar ve İstatistikler (Kişi B)
└── util/
    ├── PdfGenerator.kt     # PDF ve Bitmap Fiş Üretici (Kişi B)
    └── QrCodeGenerator.kt  # IBAN / Ödeme QR Üretici (Kişi B)
```

---

## 7. 🚀 A+ Seviyesi Uçtan Uca Final Projesi Genişletme Yol Haritası (Geliştirici A)

> **Mühendislik & Ürün Hedefi:**
> Projenin tek ekranlı bir OCR prototipi gibi kalmaması, Geliştirici B'nin işlerini beklemeden uçtan uca eksiksiz, jüriyi ve hocayı büyüleyecek **A+ seviyesinde tam teşekküllü bir fintech bitirme projesine** dönüşmesi amacıyla aşağıdaki genişletme paketi **Geliştirici A** tarafından üstlenilmiştir ve hayata geçirilecektir.

### 📱 1. Alt Gezinme Çubuğu (Bottom Navigation Bar & Tab Bar)
* 🏠 **Ana Panel (Dashboard / Hub):**
  * Son bölüştürülen hesaplar ve etkileşimli adisyon kartları.
  * Bu ayki harcama istatistiği kartı (toplam tüketim, kişi başı ortalama harcama).
  * Tek tıkla hızlı adisyon tarama kısayolu.
* 📷 **Adisyon Tara (Mevcut Modül - Tamamlandı ✅):**
  * Apple Design ödül seviyesinde kamera vizörü (`⌜ ⌝ ⌞ ⌟`), ML Kit Geometrik Kümeleme motoru ve Gemini 2.5 REST onarımı.
  * Hoca/Jüri için tek tıkla test modu (`Örnek Adisyon ile Test Et`).
* 👥 **Hesap Bölüştürücü (Interactive Bill Split Engine & UI):**
  * Masadaki kişileri ekleme (Ahmet, Mehmet, Ayşe vb. isimler, renkli avatarlar).
  * Kalemleri kişilere dokunarak veya sürükleyerek atama.
  * Çoklu adet bölme (Örn: 2 adet Lahmacunun 1'ini Ahmet'e, 1'ini Ayşe'ye verme).
  * Ortaya söylenen ortak ürünleri (Örn: Künefe, Meze, Kuver) masadaki seçilen kişilere eşit paylaştırma.
  * Masanın kupon indirimini veya servis/bahşiş (%10) oranını kişilerin harcama tutarına göre adil (proportional) dağıtma.
* 📜 **Geçmiş & Arşiv (Room DB):**
  * Taranan ve paylaştırılan tüm fişlerin yerel Room veritabanında saklanması.
  * Tarihe veya restorana göre arama, geçmiş harcama arşivi.

### 💳 2. Kişi Bazlı Ödeme & QR Kod Paylaşımı
* **TR Karekod (IBAN + Tutar):**
  * Masadaki herkesin kendi net payı hesaplandığında; kişinin adına basıldığında o kişiye özel tutarı ve masayı ödeyen kişinin IBAN'ını içeren standart TR Karekod (QR) oluşturulması.
* **Sosyal Özet Paylaşım Kartı (WhatsApp / Görsel):**
  * *"Ahmet'in Payı: 340.00 TL (1x Lahmacun, 0.5x Künefe)"* şeklinde şık, görsel adisyon özet kartı üretip tek tıkla WhatsApp üzerinden paylaşabilme.

### 📑 3. Multimodal & Çoklu Belge Desteği: E-Arşiv PDF Faturaları & Ortak Ev Giderleri (Geliştirici A)

> **Vizyon Genişlemesi (Masadaki Adisyondan ➔ Hibrit Gider Bölüştürücüye):**
> PaySnap sadece fiziksel kağıt restoran fişleriyle sınırlı kalmayacak; üniversite öğrencilerinin ve ev arkadaşlarının en sık karşılaştığı dijital siparişler (Getir, Yemeksepeti) ve ortak yaşam faturalarını (Elektrik, Su, İnternet) da kapsayan **tam kapsamlı bir belge çözümleyicisine** dönüşecektir.

* **Teknik Altyapı (Zero-Dependency PDF Rendering):**
  * Android'in yerleşik `android.graphics.pdf.PdfRenderer` sınıfı kullanılarak, harici hiçbir ağır kütüphane eklenmeden PDF sayfaları doğrudan bellekte yüksek çözünürlüklü (High-DPI) `Bitmap` nesnelerine dönüştürülecektir.
  * Dönüştürülen sayfa görüntüsü, mevcut ML Kit OCR ve Geometrik Satır Kümeleme motorumuza beslenerek sıfır mimari değişiklikle işlenecektir.
  * Sistem düzeyinde **"Birlikte Aç / Paylaş" (Android Send Intent)** desteği: Kullanıcı e-posta veya WhatsApp'tan gelen PDF faturayı açıp *"PaySnap ile Aç"* dediğinde doğrudan çözümleme ekranına yönlendirilecektir.

* **Farklı Belge Tipleri ve Akıllı Dağıtım Modları:**
  1. **E-Arşiv & Dijital Yemek/Market Siparişleri (Yemeksepeti, Getir, Trendyol, Migros Sanal Market):**
     * Sipariş kalemleri (burger, pizza, içecek vb.) tek tek ayrıştırılır.
     * Faturada yer alan *Teslimat Ücreti (Kurye bedeli)* veya *Poşet Ücreti* gibi kalemler otomatik tespit edilerek masadaki tüm kişilere **"Ortak Gider"** olarak paylaştırılır.
  2. **Ortak Ev & Abonelik Faturaları (Elektrik, Su, Doğalgaz, İnternet, Aidat):**
     * Faturadaki kurum adı (İSKİ, BEDAŞ, Türk Telekom vb.), Fatura Tutarı ve **Son Ödeme Tarihi** otomatik yakalanır.
     * Kalem seçmeye gerek kalmadan kayıtlı ev arkadaşları grubuna tek tıkla **Eşit Bölüşüm (Equal Split)** yapılır.
  3. **Hibrit Market Sepeti (Ortak İhtiyaç vs. Kişisel Ürün Toggle'ı):**
     * Market fişindeki kalemlerin yanına tek dokunuşluk *"Ortak Gider"* çipi konur.
     * Ortak seçilenler (deterjan, ekmek, süt) herkese eşit bölünür; kişisel ürünler (özel atıştırmalık, şampuan) sadece ilgili kişiye atanır.

* **🎓 Akademik & Jüri Savunma Noktası:**
  * *"PaySnap, tek kanallı basit bir OCR aracı değildir; kağıt adisyon (Kamera/ML Kit), dijital e-fatura (Android PdfRenderer) ve silik/hasarlı belgeleri (Gemini 2.5 Hibrit AI) tek bir standart harcama modeline (`ParsedReceipt`) normalize edebilen **Multimodal Finansal Belge Platformu**dur."*


