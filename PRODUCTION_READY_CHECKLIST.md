# 🚀 Production Readiness & Monetization Roadmap Checklist

Use this document to track all checklist items, registration details, and code adjustments necessary when transitioning your **Sponsor Ad-Supported Lyrics App** from the testing prototype phase to live production release on the **Google Play Store**.

---

## 1. 📂 Core Monetization & AdMob Setup
- [ ] **Create custom Google AdMob Application Account**:
  - Sign up at [google.com/admob](https://google.com/admob).
  - Link your existing **Google AdSense** account to receive automated programmatic monthly payouts.
- [ ] **Register the Android App in AdMob Console**:
  - Navigate to **Apps > Add App** and enter your unique package Application ID (`com.aistudio.weathertracker.kxmpzq` or your rebranded release ID).
- [ ] **Generate Live Production Placement Ad Units**:
  - [ ] **Banner Ad Unit**: Generate a `320x50` Standard Banner Ad Unit.
  - [ ] **Rewarded Video Ad Unit**: Generate a Rewarded Video Ad Unit (set reward value to `30 minutes of Premium Access`).
- [ ] **Insert Production Unit Keys**:
  - Hardcode your production keys inside the fallback properties of `LyricsViewModel.kt` or retrieve them secure-side during build packaging.
  - Recommended default values can be found inside the **Developer Monetization Console** hidden under the settings tab.

---

## 2. 🔌 Real Google Mobile Ads (GMA) SDK Implementation
The simulation prototype uses fully responsive Material Jetpack Canvas animations to resemble high-fidelity interactive playback. For the live Play Store app, replace this simulated overlay with the secure native **Google Mobile Ads SDK**:

1. **Add dependency to `app/build.gradle.kts`**:
   ```kotlin
   dependencies {
       implementation("com.google.android.gms:play-services-ads:23.0.0")
   }
   ```
2. **Initialize SDK in `MainActivity.kt`**:
   ```kotlin
   import com.google.android.gms.ads.MobileAds

   class MainActivity : ComponentActivity() {
       override fun onCreate(savedInstanceState: Bundle?) {
           super.onCreate(savedInstanceState)
           // Initialize Mobile Ads SDK asynchronously
           MobileAds.initialize(this) {}
       }
   }
   ```
3. **Update Rewarded Video Loader in Code**:
   - Replace the simulated playback timer with the official `RewardedAd` callback listeners:
   ```kotlin
   import com.google.android.gms.ads.rewarded.RewardedAd
   import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
   import com.google.android.gms.ads.AdRequest

   RewardedAd.load(context, adUnitId, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
       override fun onAdLoaded(ad: RewardedAd) {
           ad.show(activity) { rewardItem ->
               // Grant 30 mins Premium to the user!
               viewModel.grantAdReward()
           }
       }
   })
   ```

---

## 3. 🎯 Proposed Premium Gated Features (Highly Recommended Addition)
To motivate users to watch more sponsor videos and expand their unexpired premium subscription bank (up to 1.5 Hours max), implement these proposed luxury extensions before publishing:

- [ ] **Active Dynamic Playlist Color Harvesting**:
  - Automatically analyze album art pixels dynamically as songs change to harvest live energetic color presets, painting the background canvas with matching ambient neon glows.
- [ ] **Floating Pop-out Mini Lyric Widget Overlay**:
  - Allows the user to pop a tiny transparent bubble over Spotify, YouTube Music, or their Android Home Screen showing synchronized real-time floating visual lyrics.
- [ ] **Haptic Bass Vibration Engine**:
  - Taps the device's tactile physical haptic processor precisely in sync with vocal syllables, letting users feel the rhythm of words directly in their hand.
- [ ] **Luxury Space-Dust Particle Canvas Presets**:
  - Adds interactive custom graphics (e.g. "Comet tail trail on drag", "Milky way reactive equalizer blobs") to the active screensaver loops.

---

## 4. 🛠️ Play Store Security & Gradle Deployment Step-by-Step
- [ ] **Update Package Application ID**:
  - Define your final play store package locator inside `app/build.gradle.kts` under `defaultConfig.applicationId`.
- [ ] **Declare Manifest Advertising ID Permission**:
  - Insert `<uses-permission android:name="com.google.android.gms.permission.AD_ID" />` inside `AndroidManifest.xml` to correctly request identifier tokens on newer Android 13+ systems.
- [ ] **Sign Build with Production Release Keystore**:
  - Generate a secure private keystore, write standard properties mapping, and compile using standard Gradle compilation:
  - Command: `gradle assembleRelease`
- [ ] **Test Gated Simulator Out-of-the Box**:
  - Use the newly added **All Features Unlocked (Testing Bypass)** toggle in Settings anytime to disable gatekeeping and inspect themes natively!
