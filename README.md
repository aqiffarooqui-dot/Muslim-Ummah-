# Muslim Ummah (Android)

Islamic companion application built with **Jetpack Compose**, **Kotlin**, **Room Database**, and **Material Design 3**.

---

## Features

- **Prayer Times & Countdown**: Astronomical calculation (Fajr, Sunrise, Dhuhr, Asr, Maghrib, Isha) with live second-by-second countdown. Supports Karachi, Muslim World League, ISNA, Umm Al-Qura, Egyptian, Dubai, and Kuwait calculation methods with Shafi/Hanafi Asr juristic options.
- **Qibla Compass**: Great-circle true-north bearing to Kaaba in Makkah with real-time sensor rotation, local geomagnetic declination correction, manual calibration offset, and haptic alignment feedback.
- **Quran**: The Quran tab remains in navigation but currently displays **Coming Soon**. Quran reading, verse excerpts, and recitation controls are intentionally disabled until a complete, source-verified 6,236-ayah corpus and translations are ready.
- **Digital Tasbih**: Tactile circular tap counter with vibration haptics, presets (*SubhanAllah*, *Alhamdulillah*, *Allahu Akbar*, etc.), lap tracking, a restored in-progress session, and Room history snapshots at completed targets or reset/switch events.
- **Hisn al-Muslim (Duas & Azkar)**: Categorized daily supplications with Arabic, transliteration, English meaning, and references.
- **99 Names of Allah**: Asma'ul Husna with meanings, transliterations, and spiritual reflection notes.
- **Islamic Calendar & Fasting**: Hijri date converter, Islamic holidays timeline, and Sunnah fasting guide.
- **Google Sign-In & Admin Console**:
  - The verified owner account `aqiffarooqui@gmail.com` is authorized as ADMIN; Firestore role profiles are also supported.
  - Admin management dashboard for user and subscription management.
  - Admin announcement publishing is available in-app. A free Google Apps Script FCM HTTP v1 relay is included under `apps-script/`; after deploying it, the admin can paste its Web App URL in the announcement screen to enable push delivery. No Firebase Blaze plan is required.
  - Updated Firestore rules restrict users from changing roles, premium entitlements, or subscription expiry fields. Rules still require deployment to the Firebase project.
- **Premium Subscription Features** (reference plans: 7 days ₹49, 1 month ₹129, 3 months ₹299, 9 months ₹649). Actual checkout prices are supplied by Google Play product details; the reference values in Firestore do not change Play Console billing prices. Checkout is gated until server-side purchase verification is configured:
  - No ads are currently shown to free or Premium users; ad-supported placements are not yet implemented.
  - Multiple Quran reciters and offline audio are planned; currently unavailable while the Quran experience is Coming Soon.
  - Additional Adhan voice recordings (Coming Soon; standard prayer notifications are available)
  - Ramadan & Qada Prayer Tracker (fasting logs and missed prayer tallies)
  - Custom Dhikr routines and Tasbih history
  - Expanded Ruqyah audio and Dua commentary (Coming Soon)

---

## Beta / Early Access status

This project is currently in **Beta / Early Access**. Features and device-specific behaviour may still change, and bugs or notification delays may occur. Quran reading and Quran reminders are intentionally disabled and shown as Coming Soon; Quran content remains in the project but is not exposed as an active feature. Prayer alerts depend on Android notification and exact-alarm permissions, battery/background restrictions, the selected city and calculation method. Hijri dates are estimates and should be checked against local moon-sighting announcements.

A successful CI debug build is not a signed release. A distributable signed APK is produced only when all four GitHub Actions secrets are configured: `KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`. Firebase rules and the optional Apps Script notification relay also require project-owner deployment/configuration before their server-side features can be treated as live.

---

## Content completeness note

- Hadith collection metadata exists, but the full source-verified corpus, exact numbering, grades, and all translations still require import and verification. Records without verified grades/references are labelled unverified.
- The local Islamic AI engine is retrieval/preset based; a live generative AI connection is not configured by this README. Preset citations are suppressed until source verification is available.
- Google Play purchase tokens are verified through the optional Apps Script relay before Premium is granted. Checkout remains disabled until the relay is configured and explicitly enabled; renewal, refunds, and restore flows still need Play Console setup and end-to-end testing.
- FCM Android receiving and device-token registration are implemented, including stale-token cleanup on account changes. The free Apps Script server-side sender is included under `apps-script/` but must be deployed and configured by the project owner; no FCM service-account credential is embedded in the APK.
- Hijri calendar dates are calculated estimates and may differ from local moon-sighting announcements. Prayer-time accuracy should be checked against local mosque timetables, especially for high-latitude locations and city timezone changes.
- On Android 12+, exact prayer alarms may require the user to grant **Alarms & reminders** access in Settings. Without it, Android may delay prayer alerts.

---

## Android Build & CI/CD Setup

### 1. Gradle Wrapper
The repository includes the complete Gradle Wrapper files:
- `gradlew` (Linux / macOS execution script)
- `gradlew.bat` (Windows script)
- `gradle/wrapper/gradle-wrapper.jar`
- `gradle/wrapper/gradle-wrapper.properties`

To build the debug APK locally:
```bash
./gradlew assembleDebug
```
To run the local JVM unit tests:
```bash
./gradlew testDebugUnitTest
```

---

### 2. Debug Keystore Setup
The project configuration in `app/build.gradle.kts` expects `debug.keystore` in the root project directory:
```kotlin
create("debugConfig") {
  storeFile = file("${rootDir}/debug.keystore")
  storePassword = "android"
  keyAlias = "androiddebugkey"
  keyPassword = "android"
}
```

- A debug keystore is generated by CI on its first run and then cached by GitHub Actions for repeatable debug builds. No release/upload keystore is committed to the repository.
- For a local debug build, generate a local debug keystore at the repository root:
  ```bash
  keytool -genkey -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
  ```
- The debug keystore is for testing only and must not be used as the release signing key.

---

### 3. GitHub Actions Automated Builds
The CI workflow is configured in `.github/workflows/android.yml`:
- **Triggers**: On every push to `main` or `fix/muslim-ummah-audit-2026-10`, pull requests targeting `main`, version tags matching `v*`, or manual `workflow_dispatch`.
- **Steps**:
  1. Sets up JDK 17 (Temurin).
  2. Restores the cached CI debug keystore or generates it on the first run.
  3. Executes unit tests (`./gradlew testDebugUnitTest`).
  4. Compiles the debug APK (`./gradlew assembleDebug`).
  5. Verifies the APK archive, signature, and application ID, then uploads the debug APK as `Muslim-Ummah-Debug-APK`.
  6. Builds and uploads a signed release APK only when all release-signing secrets are present. Publishing to GitHub Releases is restricted to version tags or manual workflow dispatch.

---

### 4. Release Signing Configuration (Optional)
When you are ready to produce a signed release APK:
1. Generate an upload keystore:
   ```bash
   keytool -genkey -v -keystore my-upload-key.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Convert the keystore to base64:
   ```bash
   base64 -w 0 my-upload-key.jks > upload-key.base64
   ```
3. Add the following secrets in your GitHub repository (**Settings > Secrets and variables > Actions > New repository secret**):
   - `KEYSTORE_BASE64`: The contents of `upload-key.base64`
   - `STORE_PASSWORD`: Keystore password
   - `KEY_ALIAS`: `upload`
   - `KEY_PASSWORD`: Key password

Once these secrets are added, the workflow can build and upload the signed `Muslim-Ummah-Release-APK` artifact. Publishing to GitHub Releases additionally requires a version tag (`v*`) or a manual workflow dispatch. A release is not considered ready until the signed APK is verified and tested on a device.
