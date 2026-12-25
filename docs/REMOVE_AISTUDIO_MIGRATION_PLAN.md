# Removing `aistudio` Naming — Migration Plan

This document inventories every remaining `aistudio` / `ai-studio` reference in AuraLyrics and lists the exact safe cutover order when migrating to your own package name and Firebase resources.

> **Why these are not renamed automatically yet:** Changing `applicationId` breaks the `google-services` Gradle plugin unless `app/google-services.json` contains a matching Android app entry. Changing `firestore_database_id` breaks live Firestore reads/writes until a replacement database exists and `firestore.rules` is deployed to it.

---

## 1. Current Audit

### Already Clean (No `aistudio` references)
- All Kotlin source files under `app/src/main/java/` and `app/src/test/java/`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/res/values/strings.xml` (`app_name` = `AuraLyrics`)
- `settings.gradle.kts` (`rootProject.name` = `AuraLyrics`)
- `metadata.json` (`name` = `AuraLyrics`)
- `firestore.test.js` (now reads `DATABASE_ID` from `firebase.json` or `FIRESTORE_DATABASE_ID` env var)
- `app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt` (now checks `BuildConfig.APPLICATION_ID`)

### External-Coupled Identifiers (Change Together With Firebase)
| Item | Current Value | Files |
| :--- | :--- | :--- |
| Android `applicationId` | `com.aistudio.lyricssync.pqkxrv` | `app/build.gradle.kts` (line 15), `app/google-services.json` (lines 49, 57) |
| Firestore Database ID | `ai-studio-android-auralyri-8ef3baa8-388f-4467-a9e1-7825895bf4ec` | `app/src/main/res/values/firebase_applet_config.xml` (line 3), `firebase.json` (line 4) |
| Other apps in shared `google-services.json` | `com.aistudio.instameds.mrxqpw`, `com.aistudio.tickalert.qvxnkp` | `app/google-services.json` (lines 12, 20, 86, 94) |

### Documentation References (Update at Cutover)
- `PRIVACY_POLICY.md` (line 5) — update `**Package:**`
- `PRODUCTION_READY_CHECKLIST.md` (lines 8, 19) — update Application ID references
- `docs/AUDIT_AND_TEST_REPORT.md` (line 130) — update `applicationId` record

### Repository Folders (Safe to Clean Up After Export)
- `public/assets/aistudio/` — 13 uploaded screenshots/screen recording; not referenced by Android code or Gradle builds. Rename or remove when cleaning the repo.
- `assets/.aistudio/` — contains only `.gitignore` (`*`); safe to remove after exporting to GitHub.
- Root `.aistudio/` — platform-managed directory inside AI Studio; do **not** delete while working in AI Studio.

---

## 2. Step-by-Step Cutover Procedure

1. **Choose your final package ID** (example: `com.auralyrics.app`).
2. **Register the new Android app in Firebase Console:**
   - Recommended: create a clean standalone Firebase project so unrelated apps (`instameds`, `tickalert`) are not bundled in `google-services.json`.
   - Add your Android app with the new package ID.
   - Add debug, upload, and Google Play App Signing SHA-1 / SHA-256 fingerprints.
   - Download the new `google-services.json` and replace `app/google-services.json`.
3. **Update `applicationId` in `app/build.gradle.kts`:**
   - Replace `"com.aistudio.lyricssync.pqkxrv"` with your new package ID.
4. **Provision the replacement Firestore database (optional if moving off the current DB ID):**
   - Create a database (typically `(default)`) in Firebase Console.
   - Migrate any existing `/users/{uid}` entitlement records if needed.
   - Update `firestore_database_id` in `app/src/main/res/values/firebase_applet_config.xml` and `database` in `firebase.json` (`firestore.test.js` picks this up automatically).
   - Deploy rules: `firebase deploy --only firestore:rules`.
5. **Update Firebase App Check / OAuth:**
   - Update `recaptcha_site_key` in `app/src/main/res/values/firebase_applet_config.xml` if you moved to a new Firebase project or reCAPTCHA site key.
   - Re-enable Google (and optional Microsoft/Facebook) sign-in providers in Firebase Auth.
   - Update `PROJECT_ID` in `firestore.test.js` if you moved to a new Firebase project.
6. **Update docs & clean repo folders:**
   - Replace `com.aistudio.lyricssync.pqkxrv` in `PRIVACY_POLICY.md`, `PRODUCTION_READY_CHECKLIST.md`, and `docs/AUDIT_AND_TEST_REPORT.md`.
   - Remove or rename `public/assets/aistudio/` and `assets/.aistudio/` if no longer needed.
7. **Verify:**
   - Run `./gradlew :app:testDebugUnitTest`
   - Run `./gradlew :app:assembleDebug`
   - Verify Google Sign-In and Firestore profile read/write on a real device/emulator.
   - Re-verify release build with `./gradlew :app:bundleRelease`.

---

## 3. Optional Future Cleanup (Not `aistudio`, Separate Refactor)
- `namespace = "com.example"` in `app/build.gradle.kts`, package declarations under `app/src/*/java/com/example/`, `app/src/main/res/xml/dream_info.xml`, and `app/proguard-rules.pro` keep rules.
- `Theme.MyApplication` in `AndroidManifest.xml`, `res/values/themes.xml`, and `res/values-v31/themes.xml`.
- `User-Agent: LyricsSyncOpenClient/2.0` in `app/src/main/java/com/example/api/LrcLibClient.kt`.
