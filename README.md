# Denk (formerly PaySnap)

[![Android CI](https://github.com/OmerFarukAY/pay-snap/actions/workflows/android-ci.yml/badge.svg)](https://github.com/OmerFarukAY/pay-snap/actions/workflows/android-ci.yml)
[![Platform](https://img.shields.io/badge/Android-API%2024%2B%20(Target%2036)-0D9488.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF.svg)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4.svg)](https://developer.android.com/jetpack/compose)

**Denk** is a privacy-first Android application for shared group expense tracking, flexible bill splitting, debt settlement, and receipt scanning — built with **Kotlin**, **Jetpack Compose (Material 3)**, **MVVM + Clean Architecture**, **Dagger Hilt**, **Room**, **Jetpack Glance**, **Google ML Kit**, and **Firebase**.

🌐 **Website:** [denk.omerfarukay.com](https://denk.omerfarukay.com) · [Privacy Policy](https://denk.omerfarukay.com/privacy) · [Terms of Service](https://denk.omerfarukay.com/terms) · [Account Deletion](https://denk.omerfarukay.com/delete-account)

---

## Key Features

- **Shared Groups, Invites & Guest Participants:** Real-time Cloud Firestore groups with invite codes, deep links (`https://denk.omerfarukay.com/join`), scannable QR codes (`ZXing` + Google Code Scanner), join-request approvals, role-based access control (`OWNER` / `ADMIN` / `MEMBER`), and **guest participants** for friends who do not have the app.
- **Flexible Splitting & 64-Bit Integer Financial Precision:** Split expenses equally, by custom amounts, or by percentages with multi-payer support and deterministic debt simplification. All monetary arithmetic operates strictly on 64-bit integer minor units (`ExpenseSplitEngine`, `GroupBalanceCalculator`, `SettlementEngine`, `ItemAssignmentCalculator`, `BillAdjustmentCalculator`, `GroupAnalyticsCalculator`) to eliminate floating-point rounding drift.
- **On-Device Receipt Scanning & Optional AI Repair:** Capture receipts via **Google ML Kit Document Scanner**, camera, or photo picker without requesting intrusive background camera or contacts permissions. Runs on-device **ML Kit Text Recognition** with geometric line parsing, itemized participant assignment, and local **Room** receipt archiving — plus optional, explicitly user-confirmed cloud AI receipt repair powered by **Firebase AI Logic (Gemini)**.
- **Privacy-First Auth & Full Account Deletion:** Instant anonymous guest onboarding (no email or password required), optional **Google Sign-In** linking via Android **Credential Manager** for cross-device recovery, **Firebase App Check (Play Integrity)** in release builds, zero ads, and complete in-app + web-based account deletion flows (including guided ownership transfer for multi-member groups).
- **Interactive Analytics & Native PDF Reports:** Animated Compose `Canvas` donut and daily spending bar charts (`GroupInsightsSheet`), plus styled multi-page A4 PDF summary generation (`PdfDocument` + `FileProvider`) and formatted text export.
- **Home-Screen Widget & Offline Resilience:** Adaptive Light/Dark **Jetpack Glance** widget showing live net balance with one-tap shortcuts to **Add Expense** and **Scan Receipt**, backed by reactive `ConnectivityManager.NetworkCallback` monitoring and local persistence.
- **Multi-Currency & Multi-Language:** Supports 8 currencies (`TRY`, `USD`, `EUR`, `GBP`, `JPY`, `CAD`, `AUD`, `CHF`) and 5 runtime-switchable locales (`en`, `tr`, `es`, `fr`, `it`) verified by automated `LocalizationParityTest`, alongside Light, Dark, and System themes.

---

## Architecture (MVVM + Clean Architecture + UDF)

Denk follows modern Android architecture with **Unidirectional Data Flow (UDF)**, feature-based packages, and **Dagger Hilt** dependency injection:

```mermaid
flowchart TD
    subgraph UI["Presentation Layer (Jetpack Compose + Material 3)"]
        Screens["Screens & Sheets\n(Groups, Expenses, Settlements, Receipt Scanner, Insights, Settings)"]
        Widget["Jetpack Glance Widget\n(PaySnapSummaryWidget)"]
        Chrome["OfflineBanner & ToastOverlay"]
    end

    subgraph VM["ViewModel Layer (@HiltViewModel · StateFlow)"]
        VMs["AuthViewModel · GroupsViewModel · ExpenseViewModel\nSettlementViewModel · ReceiptScannerViewModel · NetworkStatusViewModel"]
    end

    subgraph Domain["Domain Layer (Pure Kotlin · 64-bit Minor Units)"]
        Engines["ExpenseSplitEngine · GroupBalanceCalculator · SettlementEngine\nGroupAnalyticsCalculator · GroupSummaryReportBuilder · AccountDeletionService"]
        ReceiptDomain["ReceiptGeometryParser · ReceiptTextTokenizer · ItemAssignmentCalculator"]
    end

    subgraph Data["Data & Platform Layer (Repositories & Services)"]
        Firebase["Firebase Auth (Credential Manager) · Cloud Firestore\nFirebase AI Logic (Gemini) · App Check (Play Integrity) · Crashlytics"]
        Local["Room DB (PaySnapReceiptDatabase)\nJetpack DataStore Preferences"]
        Platform["ML Kit OCR & Document Scanner · Google Code Scanner\nPdfDocument + FileProvider · ZXing · ConnectivityManager"]
    end

    Screens -->|Events| VMs
    VMs -->|StateFlow UiState| Screens
    VMs --> Engines
    VMs --> ReceiptDomain
    VMs --> Firebase
    VMs --> Local
    VMs --> Platform
    Local --> Widget
    Platform --> Chrome
```

---

## Tech Stack

| Category | Technologies & APIs |
| --- | --- |
| **Language & UI** | Kotlin 2.1, Jetpack Compose (Material 3), Compose `Canvas`, Navigation Compose, Lottie, Coil |
| **Architecture & DI** | MVVM, Feature-Based Clean Architecture, Dagger Hilt, Coroutines & `StateFlow` |
| **Local Persistence** | Room Database (`PaySnapReceiptDatabase`), Jetpack DataStore Preferences |
| **Backend & Security** | Firebase Authentication (Anonymous + Google via Credential Manager), Cloud Firestore (strict rules), Firebase App Check (Play Integrity / Debug), Firebase Crashlytics |
| **Vision & AI** | Google ML Kit Text Recognition (on-device), ML Kit Document Scanner, Firebase AI Logic (Gemini Developer API — opt-in with user consent), ZXing + Google Code Scanner |
| **Android Platform** | `ConnectivityManager.NetworkCallback`, `android.graphics.pdf.PdfDocument`, `FileProvider`, Custom Tabs, Jetpack Glance `GlanceAppWidget` |
| **Web Portal** | Static multilingual legal, invite redirect (`/join`), and verified account-deletion portal (`web/`) hosted on Firebase Hosting |
| **Testing & CI** | 62 JUnit4 JVM Unit Test Suites, 6 Instrumented Tests (Room DAO + Compose UI), 3 Firestore Security Rules Test Suites (`firestore-tests/`), Android Lint, GitHub Actions CI |

---

## Local Setup

1. **Firebase Configuration:**
   - Place your Firebase Android config file at `app/google-services.json` *(gitignored)*.
   - Register your debug/release `SHA-1` and `SHA-256` fingerprints (`./gradlew signingReport`) in Firebase Console for Google Sign-In and App Check.
   - Enable **Anonymous** and **Google** sign-in providers in Firebase Authentication.
   - Enable **Firebase AI Logic** (Gemini Developer API) and **Firebase App Check** (Play Integrity for release, Debug provider for local debug builds) — no client-side Gemini API key is stored in the app.
   - Deploy Firestore rules and indexes from the repository root:
     ```bash
     firebase deploy --only firestore:rules,firestore:indexes
     ```

2. **Offline Development (No Firebase Required):**
   On-device OCR, receipt parsing, verification, itemized splitting, and Room archiving work without Firebase configuration when built with `-PdenkOfflineLab=true`.

3. **Release Signing (Optional):**
   Configure `key.properties` *(gitignored)* with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword` to produce signed release bundles (`./gradlew bundleRelease`).

---

## Build, Test & Verification

```bash
# Build debug APK
./gradlew assembleDebug

# Verify release build with R8 minification & resource shrinking
./gradlew assembleRelease

# Run all 62 JVM unit test suites (split math, balances, analytics, QR, OCR, localization parity)
./gradlew testDebugUnitTest

# Run instrumented Room DAO & Compose UI tests on a connected Android device/emulator
./gradlew connectedDebugAndroidTest

# Run Android Lint static analysis
./gradlew lintDebug

# Run Firestore Security Rules regression tests (requires Firebase Emulator)
cd firestore-tests && npm test
```

Every push and pull request to `main` is automatically verified by [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml) (JDK 21, JVM unit tests, Android Lint, debug APK build, and release compilation/shrinking verification).

---

## Offline Pilot

For Android Studio offline pilot setup, pinned model verification, and device compatibility notes, see [`DENK-PILOT.md`](DENK-PILOT.md).
