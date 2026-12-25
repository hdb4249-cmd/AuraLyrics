# AuraLyrics Pre-Production & Play Store Release Checklist

This checklist tracks all verified safeguards in the codebase and the final Google Play / Firebase console steps required before publishing a release AAB.

---

## 1. Codebase & Security Verification (Completed)
- **Unique Application ID:** `com.aistudio.lyricssync.pqkxrv` (`app/build.gradle.kts`) with short launcher label `AuraLyrics` (`res/values/strings.xml`).
- **Release Hardening:** `isMinifyEnabled = true` and `isShrinkResources = true` enabled for `release` builds, with `res/raw/keep.xml` preserving `recaptcha_site_key`, `firestore_database_id`, `default_web_client_id`, and `google_app_id`, plus R8 rules keeping `@Keep`, `RuntimeVisibleAnnotations`, Firestore `UserAccount`, Firebase App Check, Credential Manager, Moshi, and Retrofit.
- **Debug App Check Isolation:** `firebase-appcheck-debug` is scoped to `debugImplementation` and `AppCheckInitializer` is split into `src/debug` (`DebugAppCheckProviderFactory`) and `src/release` (`RecaptchaAppCheckProviderFactory`) so debug attestation code is excluded from release builds.
- **Debug Bypass Locked:** QA Test Mode (`qa_test_premium_override`) and its UI switch are strictly gated behind `BuildConfig.DEBUG` and stripped from release builds.
- **Zero-Trust Cloud Firestore Rules:** `/users/{userId}` enforces owner-only reads (`get` only, `list` denied), blocks client writes to `premiumActive`, `premiumTier`, and `premiumSource`, and allows only signed-in users to create their own free default profile. Offline sign-in never overwrites remote entitlements with cached defaults.
- **Song Identification Disclosure & Zero Embedded Gemini API Keys:** Song Identification uses the free **AudD Audio Fingerprinting API** (`api.audd.io`), **on-device Android `SpeechRecognizer`**, and **LRCLIB** phrase matching — with no embedded Gemini API keys.
- **Backup & Data Retention:** Room cache (`lyrics_sync_database`), local entitlement prefs (`lyrics_premium_prefs`), and session state are excluded in `backup_rules.xml` and `data_extraction_rules.xml`. Cached lyrics prune automatically after 7 days.

---

## 2. Final External Console Steps Before Play Store Upload
- [ ] **Production Upload Keystore:** Configure `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables (with key alias `upload`) when building the signed release `.aab` (`./gradlew :app:bundleRelease`).
- [ ] **Google Sign-In Release SHA Fingerprints:** Add your Google Play App Signing SHA-1 & SHA-256 certificates in **Firebase Console > Project Settings > Your Apps (`com.aistudio.lyricssync.pqkxrv`)** so Credential Manager Google Sign-In works on Play Store builds.
- [ ] **Microsoft & Facebook OAuth Providers:** In **Firebase Console > Authentication > Sign-in method**, enable Microsoft and Facebook providers and supply their OAuth Client IDs / Secrets (and add the Firebase OAuth redirect URI to Azure / Meta developer dashboards).
- [ ] **Firebase App Check Verification:** Confirm reCAPTCHA Enterprise / Play Integrity enforcement settings in **Firebase Console > App Check** match your release signing SHA-256.
- [ ] **Play Billing Entitlement Server:** Connect your Google Play Real-Time Developer Notifications (RTDN) backend / Cloud Function to verify purchase tokens and write `premiumActive = true`, `premiumTier = "pro"`, `premiumSource = "play_billing"` to `users/{uid}` via Firebase Admin SDK.
- [ ] **Google Play Console Disclosures:** Declare `RECORD_AUDIO` (optional on-demand Song Identifier via AudD & `SpeechRecognizer`), `SYSTEM_ALERT_WINDOW` (floating lyrics HUD), and `BIND_NOTIFICATION_LISTENER_SERVICE` (on-device MediaSession track sync), and host `PRIVACY_POLICY.md` at your public Privacy Policy URL.
- [ ] **Remove `aistudio` Naming (When Ready):** Follow [`docs/REMOVE_AISTUDIO_MIGRATION_PLAN.md`](docs/REMOVE_AISTUDIO_MIGRATION_PLAN.md) to migrate `applicationId`, `google-services.json`, `firestore_database_id`, docs, and `public/assets/aistudio/` together without breaking Firebase.
