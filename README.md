# PaySnap (Denk)

[![Android CI](https://github.com/OmerFarukAY/pay-snap/actions/workflows/android-ci.yml/badge.svg)](https://github.com/OmerfarukAY/pay-snap/actions/workflows/android-ci.yml)

Smart receipt scanner and shared expense splitter for Android, built with **Kotlin**, **Jetpack Compose (Material 3)**, **MVVM + Clean Architecture**, **Dagger Hilt**, **Room DB**, **Jetpack Glance**, **Google ML Kit OCR**, **Gemini Flash Smart Repair**, and **Firebase**.

---

## Key Features

- **Smart Receipt Scanning & Itemized Splitting:** On-device Google ML Kit OCR with two-pass deskew, geometric line clustering, and Turkish receipt tokenizer, plus optional **Gemini Flash** AI Smart Repair with explicit cloud consent.
- **Multi-Currency Group Sync & RBAC:** Real-time Cloud Firestore groups with invite codes, join-request approvals, role-based access control (`OWNER` / `ADMIN` / `MEMBER`), and deterministic greedy debt simplification.
- **64-Bit Integer Financial Precision:** All monetary arithmetic operates strictly on 64-bit integer minor units (`ExpenseSplitEngine`, `GroupBalanceCalculator`, `SettlementEngine`, `ItemAssignmentCalculator`, `BillAdjustmentCalculator`, `GroupAnalyticsCalculator`) to eliminate floating-point rounding drift.
- **Interactive Compose Canvas Analytics:** Animated **Donut Chart** (tap a slice or category row to highlight) and **Daily Spending Trend Bar Chart** (tap any day to inspect peak spend & expense count) inside `GroupInsightsSheet`.
- **Native A4 PDF & Share Sheet Export:** Generates styled multi-page A4 expense & settlement reports with Android's `PdfDocument` and shares them securely via `FileProvider` (`Intent.ACTION_SEND`) or as formatted WhatsApp-ready text.
- **QR Code Group Invites:** Generates high-contrast scannable QR codes (`ZXing`) and scans them with **Google Code Scanner** (`play-services-code-scanner`) without requiring extra camera permission boilerplate.
- **Jetpack Glance Home-Screen Widget:** Adaptive Light/Dark home-screen widget displaying live net balance, active group total, and one-tap deep-link shortcuts straight into **Add Expense** and **Scan Receipt (OCR)**.
- **Reactive Offline Mode:** Real-time `ConnectivityManager.NetworkCallback` monitor with an animated top offline banner and Room + Firestore local persistence.
- **5 Languages & Adaptive Theming:** Full runtime locale switching (`en`, `tr`, `es`, `fr`, `it`) verified by automated `LocalizationParityTest`, plus Light, Dark, and System themes.

---

## Architecture (MVVM + Clean Architecture + UDF)

PaySnap follows Google's recommended modern Android architecture using **Unidirectional Data Flow (UDF)**, feature-based modular packages, and dependency injection with **Dagger Hilt**:

```mermaid
flowchart TD
    subgraph UI["Presentation Layer (Jetpack Compose + Material 3)"]
        Screens["Screens & Sheets\n(Groups, Dashboard, Insights, Scanner, Settings)"]
        Widget["Jetpack Glance Widget\n(PaySnapSummaryWidget)"]
        Banner["OfflineBanner & ToastOverlay"]
    end

    subgraph VM["ViewModel Layer (@HiltViewModel · StateFlow)"]
        VMs["AuthViewModel · GroupsViewModel · ExpenseViewModel\nSettlementViewModel · ReceiptScannerViewModel · NetworkStatusViewModel"]
    end

    subgraph Domain["Domain Layer (Pure Kotlin · 64-bit Minor Units)"]
        Engines["ExpenseSplitEngine · GroupBalanceCalculator · SettlementEngine\nGroupAnalyticsCalculator · GroupSummaryReportBuilder · QrInvitePayload"]
        OCRDomain["ReceiptGeometryParser · ReceiptTextTokenizer · ItemAssignmentCalculator"]
    end

    subgraph Data["Data & Platform Layer (Repositories & System Services)"]
        Firebase["Firebase Auth (Credential Manager)\nCloud Firestore + Crashlytics"]
        Local["Room DB (PaySnapReceiptDatabase)\nJetpack DataStore Preferences"]
        Platform["ML Kit OCR · Gemini Flash API\nPdfDocument + FileProvider · ZXing + Code Scanner\nConnectivityManager"]
    end

    Screens -->|Events| VMs
    VMs -->|StateFlow UiState| Screens
    VMs --> Engines
    VMs --> OCRDomain
    VMs --> Firebase
    VMs --> Local
    VMs --> Platform
    Local --> Widget
    Platform --> Banner
```

---

## Android Tech Stack & Components

| Category | Technologies & APIs |
| --- | --- |
| **Language & UI** | Kotlin 2.1, Jetpack Compose (Material 3), Compose `Canvas`, Navigation Compose, Lottie, Coil |
| **Architecture & DI** | MVVM, Feature-Based Clean Architecture, Dagger Hilt, Coroutines & `StateFlow` |
| **Local Storage** | Room Database (`PaySnapReceiptDatabase`), Jetpack DataStore Preferences |
| **Backend & Auth** | Firebase Auth (Anonymous + Google Sign-In via Android Credential Manager), Cloud Firestore, Crashlytics |
| **On-Device AI & Vision** | Google ML Kit Text Recognition, Gemini Flash Smart Repair, ZXing QR Writer, Google Code Scanner |
| **Android System APIs** | `ConnectivityManager.NetworkCallback`, `android.graphics.pdf.PdfDocument`, `FileProvider`, `Intent.ACTION_SEND`, Jetpack Glance `GlanceAppWidget` |
| **Testing & CI** | 31 JUnit4 Unit Test Suites, 9 Instrumented Tests (In-Memory Room DAO + Compose UI Tests), Android Lint, GitHub Actions CI |

---

## Local Setup

1. **Gemini API Key (Optional — for Cloud AI Repair):**
   Copy entries from `local.properties.example` into `local.properties` (gitignored):
   ```properties
   GEMINI_API_KEY=your_gemini_api_key_here
   ```
   On-device OCR, geometric parsing, verification, item splitting, and Room archiving work completely offline even without an API key.

2. **Firebase Configuration:**
   - Place your Firebase Android config file at `app/google-services.json` (gitignored).
   - Register your debug `SHA-1` / `SHA-256` (`./gradlew signingReport`) in Firebase Console for Google Sign-In.
   - Enable **Anonymous** and **Google** providers under Firebase Authentication.
   - Deploy Firestore rules and composite indexes from the repository root:
     ```bash
     firebase deploy --only firestore:rules,firestore:indexes
     ```

---

## Build, Test & Verification

```bash
# Build debug APK
./gradlew assembleDebug

# Run all 31 JVM unit test suites (split math, balances, analytics, QR, OCR, localization parity)
./gradlew testDebugUnitTest

# Run instrumented Room DAO & Compose UI tests on a connected Android device/emulator
./gradlew connectedDebugAndroidTest

# Run Android Lint static analysis
./gradlew lintDebug
```

Every push and pull request to `main` is automatically verified by [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml) (JDK 21, unit tests, Android Lint, debug APK build, and downloadable build artifacts).

## Çevrimdışı ortak pilot

Android Studio, model doğrulama, APK ve cihaz uyumluluğu için [ortak pilot kılavuzuna](DENK-PILOT.md) bak.
