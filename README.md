# PaySnap

[![Android CI](https://github.com/OmerFarukAY/pay-snap/actions/workflows/android-ci.yml/badge.svg)](https://github.com/OmerFarukAY/pay-snap/actions/workflows/android-ci.yml)

Smart receipt scanner and shared expense splitter for Android, built with Kotlin, Jetpack Compose, Google ML Kit (on-device OCR), Gemini Flash Smart Repair, Room DB, and Firebase.

## Architecture & Stack

- **Language & UI:** Kotlin 2.1, Jetpack Compose (Material 3), Navigation Compose, Lottie Compose, Coil Compose
- **DI & Local Persistence:** Dagger Hilt, Jetpack DataStore Preferences, Room DB (`PaySnapReceiptDatabase` for offline scanned receipt & itemized breakdown archive)
- **On-Device OCR & AI:** Google ML Kit Text Recognition (two-pass deskew + geometric line clustering & Turkish tokenizer), optional Gemini Flash (`gemini-3.8-flash`) Smart Repair with explicit cloud consent
- **Backend & Sync:** Firebase Auth (Anonymous + Google Sign-In via Android Credential Manager), Cloud Firestore (multi-currency group sync, join requests, RBAC, settlements), Firebase Crashlytics
- **Localization:** 5 languages (`en`, `tr`, `es`, `fr`, `it`) with runtime per-app locale switching
- **Financial Precision:** 100% 64-bit integer minor-unit arithmetic (`ExpenseSplitEngine`, `GroupBalanceCalculator`, `SettlementEngine`, `ItemAssignmentCalculator`, `BillAdjustmentCalculator`)

## Local Setup

1. **Gemini API Key (Optional — for Cloud AI Repair):**
   Copy `local.properties.example` entries into `local.properties` (gitignored):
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

## Build & Verification

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```
