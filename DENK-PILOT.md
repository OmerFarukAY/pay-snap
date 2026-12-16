# PaySnap çevrimdışı ortak pilot

Ortak pilot DENK-39’un PaddleOCR, rol ve ilişki ONNX yolunu kullanır. Fiş ekranında Gelişmiş çevrimdışı okuma, PaddleOCR, ML Kit ve elle inceleme seçenekleri bulunur.

## Kişisel cihaz için debug APK

JDK 21, Android SDK Platform 36 ve deponun Gradle wrapper'ını kullan. Android Studio'da bu commit'i ayrı klasörde aç ve Gradle JDK olarak 21'i seç. Proje sahibinden aldığın `com.omerfarukay.paysnap` Firebase Android istemci dosyasını Git dışında tut.

```powershell
.\gradlew.bat :app:verifyPilotArtifacts
.\gradlew.bat "-PdenkPilotFirebase=C:\yerel\google-services.json" :app:kspDebugKotlin :app:assembleDebug
```

APK `app/build-pilot/outputs/apk/debug/app-debug.apk` yolunda oluşur. Beş model ve çalışma zamanı dosyası depodadır. Hazırlık komutu hash'leri doğrular. Lisanslar ve köken [model bildiriminde](app/src/debug/assets/denk_notices/shared-pilot-models.md).

Ortak pilot Gemini çağrılarını kapatır. Hesap silme, grup silme ve misafir arşivleme kısıtlı kalır. Fişler kullanıcı onayı gerektirir. Normal release, ortak pilot profili kullanılmadan mevcut yapılandırmasıyla derlenir.

Kurulu Denk varsa paket, sürüm ve imzayı karşılaştır. İmza farklıysa kurulumu durdur ve aynı commit'i mevcut kurulumunun imzasıyla derle. İmzalama dosyasını paylaşma. Firebase istemci dosyasını, OAuth sertifikasını ve App Check erişimini proje sahibinden yetkili şekilde edin.

## Çevrimdışı doğrulama

Firebase dosyası ve Gemini anahtarı olmayan bir checkout'ta çalıştır.

```powershell
.\gradlew.bat :app:verifyPilotArtifacts :app:kspDebugKotlin :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
```

Bu APK'nın INTERNET izni kaldırılır. İzole API 35 x86_64 emülatöründe temel Android test sınıfları:

- `com.omerfarukay.paysnap.data.ScannedReceiptDaoTest`
- `com.omerfarukay.paysnap.features.receipts.presentation.ReceiptAiRepairUiTest`
- `com.omerfarukay.paysnap.features.receipts.presentation.ReceiptPresentationFlowTest`
- `com.omerfarukay.paysnap.ui.PaySnapUiComponentsTest`

Ayrı karşılaştırma sınıfı `Denk39AndroidReplayTest`, uygulamanın `files/denk39-input/manifest.json` alanında hash ile doğrulanan girdi bekler. `cachedOcrWithRealBothOnnx` için `parity`, `photoPaddleAndAdvanced` için `photo` tipi kullanılır. Gerçek fiş ölçüm girdileri yalnız izole ortama aktarılır. Ortak pilot APK derlemesi bu girdilere bağlı değildir.
