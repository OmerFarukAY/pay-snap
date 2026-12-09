# PaySnap (Denk) — Final Projesi Geliştirme Planı

Bu doküman, PaySnap Android uygulamasının **BIL 403 Mobil Programlama** dersi final teslimi ve canlı sunumu için planlanan geliştirmeleri, mimari yaklaşımı ve doğrulama adımlarını içerir.

## Mevcut Mimari Özeti

Proje halihazırda Google'ın modern Android geliştirme rehberine uygun **MVVM + Feature-Based Clean Architecture + Unidirectional Data Flow (UDF)** mimarisiyle kurulmuştur:

- **View (`presentation/*Screen.kt`):** Jetpack Compose (Material 3) ekranları, `collectAsStateWithLifecycle()` ile yalnızca `UiState` gözlemler.
- **ViewModel (`presentation/*ViewModel.kt`):** `@HiltViewModel` sınıfları (`AuthViewModel`, `GroupsViewModel`, `ExpenseViewModel`, `SettlementViewModel`, `ReceiptArchiveViewModel`, `ReceiptScannerViewModel`), `StateFlow<UiState>` yönetir.
- **Domain (`domain/`):** Android bağımlılığı olmayan saf Kotlin iş mantığı ve 64-bit integer minor-unit finansal motorlar (`ExpenseSplitEngine`, `GroupBalanceCalculator`, `SettlementEngine`, `ReceiptGeometryParser`).
- **Data (`data/`):** Repository desenleri (`AuthRepository`, `GroupRepository`, `ExpenseRepository`, `SettlementRepository`, `ReceiptArchiveRepository`, `PreferencesRepository`) üzerinden Firestore, Room DB ve DataStore erişimi.
- **DI (`di/`):** Dagger Hilt (`AppModules`, `ReceiptModule`).

---

## Uygulama Fazları

### Faz 0 — GitHub Actions CI/CD Hattı
- **Amaç:** Her `push` ve `pull_request` işleminde otomatik unit test, Android Lint ve Debug APK derlemesi yaparak kod kalitesini sürekli doğrulamak.
- **Yapılacaklar:**
  - `.github/workflows/android-ci.yml`: `ubuntu-latest` üzerinde JDK 21 + Gradle cache ile `testDebugUnitTest`, `lintDebug`, `assembleDebug` ve APK/rapor artifact yükleme.
  - `README.md`: Canlı **Android CI** durum rozeti (badge) eklenmesi.

### Faz 1 — Çevrimdışı (Offline) Durum Göstergesi
- **Amaç:** `ConnectivityManager.NetworkCallback` kullanarak ağ durumunu reaktif olarak izlemek ve internet kesildiğinde kullanıcıya bilgi vermek.
- **Yapılacaklar:**
  - `core/network/NetworkMonitor.kt`: `ConnectivityManager` üzerinden `StateFlow<Boolean>` (`isOnline`) üreten singleton servis (Hilt ile inject edilir).
  - `core/ui/OfflineBanner.kt`: `AnimatedVisibility` ile yumuşak açılıp kapanan, açık/koyu temaya uyumlu çevrimdışı uyarı bandı.
  - `PaySnapApp.kt`: Uygulama kökünde banner entegrasyonu.
  - 5 dilde (`en`, `tr`, `es`, `fr`, `it`) metin kaynakları (`LocalizationParityTest` uyumlu).

### Faz 2 — Grup Harcama Analitiği & Grafikler (Compose `Canvas`)
- **Amaç:** Grup harcamalarının kategori ve kişi bazlı görsel analizini sunmak.
- **Yapılacaklar:**
  - `features/expenses/domain/GroupAnalyticsCalculator.kt`: Kategori bazlı toplam/yüzde ve üye bazlı harcama sıralamasını hesaplayan saf Kotlin domain sınıfı (minor-unit integer aritmetik).
  - `app/src/test/.../GroupAnalyticsCalculatorTest.kt`: Hesaplama ve yüzde yuvarlama unit testleri.
  - `features/expenses/presentation/GroupAnalyticsSection.kt`:
    - Animasyonlu Compose `Canvas` **Donut Chart** (kategori renkleriyle, merkezde toplam harcama).
    - Kategori dağılım listesi (tutar + yüzde).
    - Üye bazlı harcama dağılımı (yatay progress bar grafiği).
  - `GroupDashboardScreen.kt`: Grup içi sekmelere **Analiz** sekmesi/görünümü eklenmesi.
  - 5 dilde metin kaynakları.

### Faz 3 — Borç / Hesap Özeti Paylaşımı (PDF + Android Share Sheet)
- **Amaç:** Grup hesap ve denkleşme özetini tek dokunuşla PDF veya metin olarak dışa aktarmak ve paylaşmak.
- **Yapılacaklar:**
  - `features/settlements/data/GroupSummaryPdfGenerator.kt`: `android.graphics.pdf.PdfDocument` ile temiz A4 hesap özeti PDF'i oluşturma (grup adı, tarih, toplam harcama, üye bakiyeleri, "Kim kime ne kadar ödeyecek" tablosu) ve `cacheDir` üzerine yazıp `FileProvider` ile güvenli `content://` URI üretme.
  - Metin özeti oluşturucu + Android sistem paylaşım ekranı (`Intent.ACTION_SEND` + `Intent.createChooser` + `FLAG_GRANT_READ_URI_PERMISSION`).
  - `GroupDashboardScreen.kt`: Üst barda veya özet alanında **"Özeti Paylaş"** aksiyonu (PDF veya Metin seçimi).
  - 5 dilde metin kaynakları.

### Faz 4 — QR Kod ile Gruba Katılma
- **Amaç:** Grup davet kodunu QR kod olarak göstermek ve başka bir cihazdan tarayarak tek hamlede gruba katılmak.
- **Bağımlılıklar:**
  - `com.google.zxing:core` (QR matrisi → `ImageBitmap` üretimi)
  - `com.google.android.gms:play-services-code-scanner` (Google Code Scanner — ek kamera izni gerektirmeden sistem QR tarayıcısını açar)
- **Yapılacaklar:**
  - `features/groups/presentation/QrCodeGenerator.kt`: Davet kodunu (`paysnap://join?code=XXXXXX` formatında) yüksek kontrastlı QR `ImageBitmap` olarak üretme.
  - Grup davet / ayarlar ekranında QR kod gösterimi.
  - `JoinGroupSheet.kt`: "QR Kod Tara" butonu — tarama sonucundan davet kodunu otomatik ayıklayıp mevcut katılma akışına besleme.
  - 5 dilde metin kaynakları.

### Faz 5 — WorkManager + Yerel Borç Hatırlatma Bildirimleri
- **Amaç:** Android arka plan görev zamanlama (`WorkManager`) ve bildirim sistemi (`NotificationCompat` + Android 13+ runtime izin) entegrasyonu.
- **Bağımlılıklar:**
  - `androidx.work:work-runtime-ktx`
- **Yapılacaklar:**
  - `AndroidManifest.xml`: `POST_NOTIFICATIONS` izni eklenmesi.
  - `core/notifications/ReminderNotificationHelper.kt`: Bildirim kanalı (`NotificationChannel`) oluşturma ve tıklanınca `MainActivity`'yi açan bildirim gönderme.
  - `features/settings/worker/DebtReminderWorker.kt`: `CoroutineWorker` ile periyodik hatırlatma görevi (kullanıcı tercihine göre zamanlanır/iptal edilir).
  - `PreferencesRepository.kt`: Hatırlatıcı aktif/pasif durumunu DataStore'da saklama.
  - `SettingsScreen.kt`: "Borç Hatırlatıcı" aç/kapa anahtarı, Android 13+ izin isteme akışı ve sunumda anında gösterebilmek için **"Test Bildirimi Gönder"** butonu.
  - 5 dilde metin kaynakları.

### Faz 6 — Ana Ekran Widget'ı (Jetpack Glance)
- **Amaç:** Kullanıcının ana ekranından net durumunu görebilmesi ve tek dokunuşla uygulamayı açabilmesi.
- **Bağımlılıklar:**
  - `androidx.glance:glance-appwidget`
  - `androidx.glance:glance-material3`
- **Yapılacaklar:**
  - `widget/WidgetSummaryStore.kt`: Aktif grup sayısı ve son bakiye özetini DataStore'da widget için hafif bir özet olarak tutma.
  - `widget/PaySnapSummaryWidget.kt` & `PaySnapWidgetReceiver.kt`: Glance `GlanceAppWidget` bileşeni (Denk başlığı, özet metni, "Uygulamayı Aç" aksiyonu).
  - `res/xml/paysnap_widget_info.xml` ve `AndroidManifest.xml` receiver kaydı.

### Faz 7 — Compose UI Testleri & Room Instrumented Testleri (`androidTest`)
- **Amaç:** Mevcut 28 unit teste ek olarak gerçek Android cihazda/emülatörde çalışan enstrümante testler eklemek.
- **Yapılacaklar:**
  - `app/src/androidTest/java/com/omerfarukay/paysnap/data/ReceiptArchiveDaoTest.kt`: In-memory Room veritabanı ile fiş kaydetme, listeleme, silme ve sıralama testleri.
  - `app/src/androidTest/java/com/omerfarukay/paysnap/ui/PaySnapUiComponentsTest.kt`: `createComposeRule()` ile `DenkButton`, `DenkCard`, `OfflineBanner` ve `GroupAnalyticsSection` render/tıklama/durum testleri.
  - Fiziksel cihaz üzerinde `./gradlew connectedDebugAndroidTest` çalıştırılıp doğrulanması.

### Faz 8 — Gerçek Cihazda UI/UX Cilası, Lint & Test Temizliği, `README.md`
- **Yapılacaklar:**
  - Tüm ana ekranlarda (Gruplar, Grup Detay, Analiz, Harcama Ekle, Fiş Tarama, Ayarlar) açık/koyu tema, edge-to-edge inset ve Türkçe/İngilizce görsel kontrol.
  - Tüm doğrulama komutlarının sıfır hata ile geçmesi:
    - `./gradlew testDebugUnitTest`
    - `./gradlew connectedDebugAndroidTest`
    - `./gradlew lintDebug`
    - `./gradlew assembleDebug`
  - `README.md` güncellemesi:
    - Mimari diyagram (Mermaid: MVVM + Clean Architecture + Hilt + Room + Firestore + WorkManager + Glance).
    - Özellikler ve kullanılan Android bileşenleri tablosu.
    - Test kapsamı ve kurulum/çalıştırma komutları.

---

## İlerleme Takibi

- [x] **Faz 0:** GitHub Actions CI/CD Hattı (`.github/workflows/android-ci.yml` + README CI Badge)
- [x] **Faz 1:** Çevrimdışı (Offline) Durum Göstergesi
- [x] **Faz 2:** Grup Harcama Analitiği & Grafikler (Compose `Canvas`)
- [x] **Faz 3:** Borç / Hesap Özeti Paylaşımı (PDF + Share Sheet)
- [x] **Faz 4:** QR Kod ile Gruba Katılma
- [~] **Faz 5:** WorkManager + Yerel Borç Hatırlatma Bildirimleri *(atlandı)*
- [x] **Faz 6:** Ana Ekran Widget'ı (Jetpack Glance)
- [x] **Faz 7:** Compose UI Testleri & Room Instrumented Testleri
- [ ] **Faz 8:** Gerçek Cihaz UI/UX Cilası, Lint/Test Doğrulaması & Zenginleştirilmiş `README.md`
