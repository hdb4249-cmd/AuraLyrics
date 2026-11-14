# Privacy Policy & API Data Disclosures — Lyrics Sync

**Last Updated:** October 20, 2026  
**Application:** Lyrics Sync (Floating Overlay, OLED AOD & Real-Time Lyrics)  
**Package:** `com.aistudio.lyricssync.pqkxrv`

---

## 1. Overview & Commitment to Privacy

Lyrics Sync is designed from the ground up with a **privacy-first, local-execution architecture**. We believe you should enjoy real-time, synchronized lyrics, floating overlay controls, and always-on display karaoke without sacrificing your personal privacy.

- **We do not require user accounts, registration, or logins.**
- **We do not collect, store, or sell any personal information, device identifiers, advertising IDs, or location data.**
- **We do not track browsing history, phone calls, contacts, or messages.**

---

## 2. Real-Time Lyrics & Metadata Providers

To provide synchronized lyrics, phonetic Romanizations, translations, and album artwork, Lyrics Sync communicates with public and open music metadata providers. 

### Data Transmitted to Lyrics Providers
When querying for lyrics or album artwork, Lyrics Sync transmits **strictly the minimal track metadata**:
- **Track Title** (e.g., "Song Name")
- **Artist Name** (e.g., "Artist Name")
- **Track Duration in Seconds** (e.g., `214`)

**No personal identifiers, IP logs, advertising IDs, device fingerprints, or user accounts are attached to these network requests.**

### Provider List & Failover Hierarchy

1. **LRCLIB.net (Primary Open Provider)**
   - **Role:** Primary provider for synchronized line-by-line and word-by-word lyrics.
   - **Method:** Exact match queries via `/api/get` with fallback to `/api/search`.
   - **Terms & Specification:** Free, open-source community lyrics database without rate limits or proprietary tracking.
   - **Data Shared:** Track title, artist name, duration.

2. **AMLL TTML Community DB (Word & Line-Sync Repository)**
   - **Role:** High-accuracy community repository of word-by-word and line-by-line TTML and LRC archives.
   - **Method:** Static community repository index retrieval.
   - **Data Shared:** Normalized track title and artist name.

3. **NetEase Cloud Music (Public Endpoints — Multilingual & Asian Lyrics)**
   - **Role:** Specialized provider for Asian catalogs, CJK (Japanese Kanji/Kana, Korean Hangul, Mandarin/Cantonese) and Hindi songs, supplying phonetic Romanizations, line-by-line translations, and synchronized lyrics.
   - **Method:** Public lyrics search and timing endpoints.
   - **Data Shared:** Track title, artist name.
   - **User Control:** Users can toggle this provider on or off at any time in App Settings.

4. **KuGou (Public Lyrics Endpoints — Failover)**
   - **Role:** High-availability secondary failover for synchronized LRC lyrics.
   - **Method:** Public keyword search candidate matching and Base64-encoded LRC stream retrieval.
   - **Data Shared:** Track title, artist name, duration.
   - **User Control:** Users can toggle this provider on or off at any time in App Settings.

5. **Lyrics.ovh (Open Plain Text Archive — Fallback)**
   - **Role:** Last-resort fallback for plain song lyrics when no synchronized LRC files exist.
   - **Method:** Open API lookup via `/v1/{artist}/{title}`.
   - **Data Shared:** Track title, artist name.
   - **Timecode Synthesis:** Plain lyrics are proportionally distributed across the song's duration in local device memory.

6. **Apple iTunes Search API (Metadata & Album Art)**
   - **Role:** Store metadata provider used to verify official track durations and fetch high-resolution (600x600) album cover artwork.
   - **Method:** Public Apple iTunes Search API (`https://itunes.apple.com/search`).
   - **Data Shared:** Song title, artist name.

---

## 3. Explicit Justifications for Android Permissions

Google Play policies require clear and prominent disclosures for sensitive permissions. Lyrics Sync requests only the permissions strictly necessary to deliver its core functionality:

### A. Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE`)
- **Purpose:** To detect music currently playing on your device (e.g., Spotify, YouTube Music, Apple Music, Tidal, Amazon Music, Soundcloud) and retrieve track title, artist name, and playback progress in real time.
- **Strict Limitations:**
  - Used **strictly on-device** to interact with Android's `MediaSession` and media playback notifications.
  - **Zero Access to Personal Communications:** Lyrics Sync **never reads, inspects, processes, or logs** personal text messages, SMS, WhatsApp/Telegram chats, emails, banking alerts, or any non-media notifications.
  - No notification data is ever transmitted over the network or saved to external servers.

### B. Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)
- **Purpose:** To draw the floating lyrics bubble, transparent HUD window, and sing-along panel over other applications while you multitask, game, browse, or read.
- **User Control:** The overlay can be moved, resized, collapsed, locked into ghost mode, or dismissed at any time.

### C. Microphone / Record Audio (`RECORD_AUDIO` — Optional)
- **Purpose:** Used solely for the optional ambient song recognition feature, allowing the app to identify music playing through external speakers or in your environment via spectral fingerprinting.
- **Strict Limitations:**
  - Audio recognition runs **strictly in transient volatile RAM memory**.
  - Audio is **never recorded to device storage, never saved as an audio file, and never streamed or uploaded to any server**.
  - Microphone access is completely optional; manual searching and live MediaSession listening function fully without microphone permission.

---

## 4. Local Storage & Short Retention Policy

- **Offline Caching:** Retrieved lyrics are cached in a local, on-device SQLite database (`cached_lyrics` via Room) so that previously played songs load instantly without consuming mobile data.
- **7-Day Automatic Retention Policy:** Cached lyrics are retained for a maximum of **7 days**, after which they are automatically pruned and deleted from local storage.
- **User-Initiated Wipe:** Users can clear the entire offline lyrics cache at any time with a single tap in **Settings > Local Storage & Cache > Clear Cached Lyrics Database**.
- **Favorite Songs:** Songs explicitly marked as "Favorite" are saved locally until explicitly removed by the user.

---

## 5. Third-Party Libraries & Security

- **Local Execution:** Core timecode interpolation, Romanization fusion, and word-by-word highlight calculations occur entirely on your local CPU.
- **AES-256-GCM Vault:** Internal API endpoints are sealed with authenticated AES-256-GCM encryption in-memory to prevent tampering and ensure verified transmission.
- **Network Security:** All external network communications use strict HTTPS/TLS protocols.

---

## 6. Children's Privacy

Lyrics Sync does not knowingly collect or solicit any personal information from children under the age of 13 (or under 16 in the European Union). The app does not require accounts or store personal data from any user.

---

## 7. Changes to This Privacy Policy

We may update this Privacy Policy from time to time to reflect new features or regulatory requirements. Any updates will be published with a revised "Last Updated" date and reflected directly within the in-app disclosure screen.

---

## 8. Contact Us

If you have questions, feedback, or concerns regarding this Privacy Policy or our data practices, please contact us:
- **Developer Support:** `hdb4249@gmail.com`
- **Application:** Lyrics Sync for Android
