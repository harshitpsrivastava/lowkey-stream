<p align="center">
  <img src="app-icon.svg" width="84" height="84" alt="Lowkey logo" />
</p>

<h1 align="center">Lowkey (<code>lowkey-stream</code>)</h1>

<p align="center">
  <strong>Privacy-first open-audio client and personal media hub for Web PWA and Native Android.</strong>
</p>

<p align="center">
  <a href="https://github.com/harshitpsrivastava/lowkey-stream/releases">
    <img src="https://img.shields.io/badge/Android-v1.4.2%20(Build%2012)-c9ef77?style=for-the-badge&logo=android&logoColor=10110f" alt="Android v1.4.2" />
  </a>
  <a href="#web-pwa--python-server">
    <img src="https://img.shields.io/badge/Web%20PWA-v120-141d19?style=for-the-badge&logo=googlechrome&logoColor=c9ef77" alt="Web PWA v120" />
  </a>
  <a href="https://github.com/harshitpsrivastava/lowkey-stream/actions">
    <img src="https://img.shields.io/github/actions/workflow/status/harshitpsrivastava/lowkey-stream/ci.yml?branch=main&style=for-the-badge&label=CI" alt="CI Status" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-1b2620?style=for-the-badge" alt="MIT License" />
  </a>
</p>

<p align="center">
  <a href="https://github.com/harshitpsrivastava/lowkey-stream/releases/tag/v1.4.2">Download Android APK (v1.4.2)</a>
  &nbsp;&middot;&nbsp;
  <a href="https://github.com/harshitpsrivastava/lowkey-stream/releases">GitHub Releases</a>
  &nbsp;&middot;&nbsp;
  <a href="ENGINEERING_LOG.md">Engineering Log</a>
  &nbsp;&middot;&nbsp;
  <a href="pc-server/README.md">PC Server &amp; .exe</a>
</p>

<p align="center">
  <img src="docs/screenshots/hero-showcase.png" width="100%" alt="Lowkey Android showcase across Home, Search, Expanded Player, and Settings" />
</p>

Lowkey brings Creative Commons and public-domain audio catalogs (`Audius`, `Internet Archive`, `Open Radio`, `Open Podcasts`, `MusicBrainz`, `Catalog`, `Jamendo`, `Spotube`), local device music folders, and privacy-enhanced web embeds (`youtube-nocookie.com`) into one interface — with no central account wall and no media hosted on project servers.

---

## App Preview

<table align="center">
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/android-home.png" width="210" alt="Home screen with morning greeting and curated collages" /><br />
      <strong>Home &amp; Mixes</strong><br />
      <sub>Clock-aware greeting &amp; 2&times;2 collage mixes</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/android-search.png" width="210" alt="Multi-platform search screen across YouTube, Archive, Podcasts, and Catalog" /><br />
      <strong>Unified Search</strong><br />
      <sub>Open catalogs &amp; embeds in one feed</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/android-player.png" width="210" alt="Expanded Media3 player with shield and audio focus toggle" /><br />
      <strong>Unified Player</strong><br />
      <sub>Swipe up/down &amp; Video/Art toggle</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/android-settings.png" width="210" alt="Settings screen with Lowkey Shield, Appearance, and App Guide" /><br />
      <strong>Shield &amp; Settings</strong><br />
      <sub>5-layer privacy hygiene &amp; updater</sub>
    </td>
  </tr>
</table>

<h3 align="center">Live Dark &amp; Light Palettes</h3>

<p align="center">
  <img src="docs/screenshots/themes-strip.png" width="100%" alt="Four live Android palettes: Midnight Indigo, Warm Ember, Sage Ivory, and Forest Lime" />
</p>

<p align="center">
  <sub>Switch across 6 built-in themes (<em>Forest Lime</em>, <em>Midnight Indigo</em>, <em>Warm Ember</em>, <em>Sage Ivory</em>, <em>Warm Sand</em>, <em>Nordic Mist</em>) from the top bar or Settings without interrupting playback.</sub>
</p>

---

## Tech Stack

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Media3%20ExoPlayer-3DDC84?style=for-the-badge&logo=android&logoColor=10110f" alt="Media3 1.5.1" />
  <img src="https://img.shields.io/badge/JavaScript%20ES6%2B-F7DF1E?style=for-the-badge&logo=javascript&logoColor=black" alt="JavaScript" />
  <img src="https://img.shields.io/badge/HTML5%20%2F%20CSS3-E34F26?style=for-the-badge&logo=html5&logoColor=white" alt="HTML5 & CSS3" />
  <img src="https://img.shields.io/badge/Python%203.10%2B-3776AB?style=for-the-badge&logo=python&logoColor=white" alt="Python" />
  <img src="https://img.shields.io/badge/SQLite-003B57?style=for-the-badge&logo=sqlite&logoColor=white" alt="SQLite" />
  <img src="https://img.shields.io/badge/GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white" alt="GitHub Actions" />
</p>

---

## Core Capabilities

| Area | Highlights |
| :--- | :--- |
| **Unified Playback & Zero-Gap Engine** | Single `Media3 MediaSessionService` across open-audio catalogs and web embeds; single-authority `AudioFocusCoordinator`, `DefaultPreloadManager`, `128 MB` rolling `SimpleCache` in `cacheDir`, `WAKE_MODE_NETWORK`, Dual-Deck Shadow Pre-Warming with ~200 ms smooth crossfade handoff (`v1.4.1`), reliable `Repeat All` / `Repeat One` end detection (`v1.4.1`), **Audio Quality & EQ** (`Balanced`, `Warm Bass`, `Vocal Clear`, `Flat` with anti-distortion headroom), and optional **"Prefer Open-Audio Gapless Engine"** routing (`v1.4.0`). |
| **Player Gestures, Queue & Voice Search** | Swipe **up/down** between mini player and expanded view; **drag `=` handle to reorder**, **tap `✕` to remove**, rename queues, or **`+ Add` tracks in-player**; **wobble-free volume slider** with tabular percentage readout (`v1.4.1`); **popup-free inline voice search** inside the search box on Android & Web (`v1.4.1`); compact `34 dp` top-bar search icon (`v1.4.1`); Video / Album Art focus toggle; background notification & lockscreen controls; persistent multi-song queue. |
| **Personalized Mixes (Zero-Server)** | On-device **3-stage recommendation engine** (`RD` mix radio + Deezer related-artist expansion + 14-day decayed local skip/completion scoring and `3`-track artist spacing) with zero cloud tracking servers; `For Your Searches · <Genre>` single-song mixes (`~45s–10m`) with 2&times;2 collages; **editable YouTube Music playlists** (`v1.4.0`); cluttered Discover, Catalog & Podcasts feeds removed (`v1.4.0`); region & era isolation. |
| **Lowkey Shield (Privacy Hygiene)** | Client-side tracker/analytics domain blocking, `youtube-nocookie.com` cookie isolation, compact mobile embed presentation, and optional k-anonymous **SponsorBlock** (`music_offtopic`, `sponsor`, `intro`) segment skipping. Respects creator embed settings by delegating restricted search links to an isolated browser view. |
| **Onboarding, Storage & Offline** | Interactive 6-step in-app tutorial with **Skip** / **Explore Now** plus **App Guide** replay in Settings; **Local Folder Audio Fetch** (`OpenDocumentTree`, `v1.4.0`); offline caching for eligible open-audio (`TrackItem`) streams; **auto-deleting update APKs** after install (`MY_PACKAGE_REPLACED` + startup sweep), `60 MB` Coil image cache cap, preserved `cache/WebView`, and **Settings → Storage & cache → Clear** (`v1.4.1`); direct in-app GitHub release updater (`FileProvider`). |

---

## Tutorial & What's New (`v1.4.0`–`v1.4.2`)

> You can also replay the updated interactive walkthrough inside the Android app anytime via **Settings → Profile → Replay Tutorial / App Guide**.

### `v1.4.2` — Hardening, Backup Hygiene, Playlist Export/Import & `v1.5.0` Signing Notice

- **Security Hardening (PR 1 / PR 2):** Hardened `PlaybackService` (caller verification on custom/internal commands), tightened WebView bridges (`allowFileAccess`/`allowContentAccess` disabled, trusted HTTPS YouTube host and `http`/`https` URL checks, debug-only `LowkeyYT` logs), enabled HTTPS-only `network_security_config.xml` (localhost/127.0.0.1/10.0.2.2 cleartext allowlist only), and added cross-origin `Origin` checks on mutating `server.py` endpoints.
- **Auto Backup Hygiene:** Added `backup_rules.xml` and `data_extraction_rules.xml` excluding `cache/`, `lowkey_media_cache/`, `lowkey_offline/`, and `lowkey_storage_prefs.xml` while preserving user profile, settings, playlists, and local folders.
- **Playlist JSON Export/Import:** Portable backup and restore for your saved playlists so you can move libraries safely across reinstalls and devices.
- **Upcoming `v1.5.0` Private Release Signing Key Upgrade:** Because `v1.4.2` still uses the shared `lowkey-debug.keystore` so existing users update in place, the next major release (**`v1.5.0`**) will switch to a **private release signing key** to protect future updates. When `v1.5.0` ships, Android will require a one-time reinstall: **Export playlists (JSON) → Uninstall old Lowkey → Reinstall `v1.5.0` from GitHub Releases → Import playlists**.

### `v1.4.1` — Voice Search, Smooth Playback & Zero-Bloat Storage

1. **Inline Voice Search (Android & Web)**
   - **Android:** Open **Search** and tap the **mic icon** inside the search bar (no popup dialog). Grant microphone permission once — the bar highlights and shows **`Listening…`** with live audio bars. Speak a song, artist, or playlist to search immediately. If recognition misses or errors, the bar displays an editable message such as **`Didn't catch that · type or mic`** so you can type right away or tap the mic to retry. *(If mic permission is denied, Android automatically falls back to the system voice prompt when available.)*
   - **Web PWA:** Click the **mic icon** inside the top search bar (Chromium/supported browsers with Web Speech API) for the same inline highlighted listening and editable error states.
2. **Repeat All & Smooth Track-to-Track Crossfade**
   - Turn on **Repeat All** in the expanded player: single-song queues restart smoothly without flickering, and multi-song queues detect track end reliably (`ytPlayerState === 0` + near-end guard) with a ~200 ms fade-out/fade-in handoff between Deck A and pre-warmed Deck B.
   - **Web PWA:** Keeps the play button active during Repeat All / Repeat One transitions instead of flashing to Pause.
3. **Wobble-Free Volume Slider**
   - Drag the expanded player volume slider smoothly without thumb jitter or percentage width jumping — Android uses local drag state with tabular numerals (`tnum`) and persists only when you release; Web locks the percent label to a fixed `38 px` width.
4. **Compact Top-Bar Search Icon (Android)**
   - The wider `"Search"` pill on **Home**, **Library**, and **Settings** is now a clean **`34 dp` icon button** (automatically hidden on **Search** and **Local**).
5. **Zero-Performance-Loss Storage Cleanup (Android)**
   - Downloaded update APKs in `cache/updates/` are **auto-deleted immediately after installation** (`MY_PACKAGE_REPLACED` receiver + startup check), while `cache/WebView` stays warm across updates so YouTube embeds keep loading fast.
   - Stream cache lives in `cacheDir/lowkey_media_cache` (capped at `128 MB`) and Coil artwork cache is capped at `60 MB`.
   - To clear disposable caches manually without touching playlists, settings, or offline downloads, go to **Settings → Storage & cache → Clear**.

### `v1.4.0` — Audio Quality & EQ, Editable Playlists, Local Folders & Focus Cleanup

1. **Audio Quality & EQ Engine (Android)**
   - Open **Settings → Audio Quality & EQ** to choose **Balanced** (default warm low-end), **Warm Bass**, **Vocal Clear**, or **Flat** — each profile applies negative pre-amp headroom plus an optional anti-distortion ceiling (`-1.5 dB`) so loud masters stay clean.
   - Under **Settings → Region & Audio Preferences → AUDIO ENGINE**, toggle **Prefer Open-Audio Gapless Engine** to route eligible tracks through native `ExoPlayer` automatically while preserving video restore when you switch back to Video ON.
2. **Local Folder Audio Fetch (Android)**
   - Go to **Local** and tap **Add folder** to link an entire device music folder via Android's folder picker (`OpenDocumentTree`). Lowkey scans audio files inside the folder, persists permission across restarts, and lets you mix them into any queue.
3. **Editable YouTube Music Playlists & Live Queue Editing**
   - In **Library**, create or edit custom playlists with **YouTube Music** or open-audio source modes, rename mixes, pick moods, and update tracks.
   - Inside the **expanded player**, drag the **`=` handle** to reorder songs, tap **`×`** to remove a track, rename the active queue, or tap **`+ Add`** to search and queue songs without stopping playback.
4. **Focused Navigation & Hardened Local Server**
   - Removed the redundant **Discover** tab (Android & Web) and hid `catalog` / `podcasts` from default search filters so **YouTube** and **Spotube** sit right at the top.
   - Fixed **Night Vibes** light-theme contrast issues.
   - **`server.py` security hardening:** Strict `Origin`/`Host` validation and JSON-object enforcement on mutating API routes (`POST`/`PATCH` reject non-object JSON with HTTP `400`).

<details>
<summary><strong>Clock-Synced Home Greetings &amp; Settings Order</strong></summary>

- **Phone-clock greeting windows:**
  - `4:00 AM – 11:59 AM`: **Good Morning**
  - `12:00 PM – 3:59 PM`: **Good Afternoon**
  - `4:00 PM – 9:59 PM`: **Good Evening**
  - `10:00 PM – 3:59 AM`: **Night Vibes**
- **Settings hierarchy (`v1.4.1`):** **Username &amp; Greeting** &rarr; **Audio Quality &amp; EQ** &rarr; **Lowkey Shield** &rarr; **Appearance** (6 themes) &rarr; **Region &amp; Audio Preferences** &rarr; **Open-Source Search Platforms** &rarr; **App Updates (GitHub)** &rarr; **Storage &amp; cache** &rarr; **Notifications &amp; PC Server (Optional)**.

</details>

---

## Getting Started

### Web PWA + Python Server

Requires Python 3.10+.

```bash
python server.py
```

Open [http://127.0.0.1:8000](http://127.0.0.1:8000) in your browser. Static hosting works standalone via CORS-friendly Piped public mirrors when Python is absent.

### Dedicated PC Server &amp; `.exe` Packager (`pc-server/`)

See [`pc-server/README.md`](pc-server/README.md) to run an isolated desktop database (`python pc-server/run_pc_server.py`), enable optional `--lan` sync with Android, or package `Lowkey.exe` via PyInstaller (`python pc-server/build_exe.py`).

### Native Android (`android/`)

- **Prebuilt APK:** [GitHub Releases (`v1.4.2`)](https://github.com/harshitpsrivastava/lowkey-stream/releases/tag/v1.4.2) (`v1.4.2` &middot; Build `12`, built and published automatically by CI on tag push).
- **Signing &amp; Security Note (`v1.3.1`–`v1.4.2` &rarr; `v1.5.0`):** Current builds through `v1.4.2` share [`android/app/lowkey-debug.keystore`](android/app/lowkey-debug.keystore) so local builds and GitHub CI releases update in place cleanly. Because debug keystore credentials are public in build config, **only install APKs downloaded directly from `https://github.com/harshitpsrivastava/lowkey-stream` or built locally from source**. Starting with **`v1.5.0`**, official releases will move to a **private release signing key** (requiring a one-time **Export playlists (JSON) &rarr; Uninstall &rarr; Reinstall from GitHub Releases &rarr; Import playlists**).

Requires JDK 17+ and Android SDK Platform 35:

```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug
```

---

## Verification &amp; Project Docs

```bash
# Check synchronized web cache-busting versions
python bump_version.py --check

# Run Python backend API & SQLite unit tests
python -m unittest discover -s tests -v

# Run modular Web/ES helper unit tests (Node 20+)
node --test tests/test_web_modules.mjs

# Run Android JVM unit tests & build APK
cd android && ./gradlew testDebugUnitTest assembleDebug
```

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs Web, Python, and Android checks on every push/PR to `main` and publishes APK releases on `v*` tags. For past releases, architecture internals, solved edge cases, and the `v1.4.0` / `v1.4.1` release history, see [`ENGINEERING_LOG.md`](ENGINEERING_LOG.md).

---

## Content, Attribution &amp; Legal Notice

- **Client-Only Architecture:** Lowkey is a non-commercial, open-source client interface for personal and educational use. It **does not host, mirror, upload, or redistribute** audio, video, or artwork on any project server — all remote metadata, previews, and embeds load directly from third-party public APIs and official web embed endpoints on your own device.
- **Third-Party Rights &amp; Terms:** Audio tracks, videos, station streams, artwork, and metadata belong to their respective creators and rights holders. Attribution is not permission to redistribute; users are solely responsible for verifying source licenses (such as Creative Commons or Public Domain terms on open catalogs) and complying with third-party platform Terms of Service and applicable copyright laws.
- **No Affiliation or Endorsement:** Lowkey is an independent project and is not affiliated with, sponsored by, or endorsed by Google LLC / YouTube, Audius, Internet Archive, MusicBrainz, Jamendo, SponsorBlock, or any third-party trademark mentioned in this repository. All product names and trademarks remain the property of their respective owners.
- **Software License:** Only Lowkey's own source code in this repository is licensed under the [MIT License](LICENSE); that license does not grant rights to any third-party media content accessed through the app.

---

<p align="center">
  Built by <a href="https://github.com/harshitpsrivastava">Harshit Prakash Srivastava</a> &middot; <a href="LICENSE">MIT License</a>
</p>
