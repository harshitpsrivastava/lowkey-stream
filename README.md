<p align="center">
  <img src="app-icon.svg" width="84" height="84" alt="Lowkey logo" />
</p>

<h1 align="center">Lowkey (<code>lowkey-stream</code>)</h1>

<p align="center">
  <strong>Privacy-first open-audio client and personal media hub for Web PWA and Native Android.</strong>
</p>

<p align="center">
  <a href="https://github.com/harshitpsrivastava/lowkey-stream/releases">
    <img src="https://img.shields.io/badge/Android-v1.4.0%20(Build%2010)-c9ef77?style=for-the-badge&logo=android&logoColor=10110f" alt="Android v1.4.0" />
  </a>
  <a href="#web-pwa--python-server">
    <img src="https://img.shields.io/badge/Web%20PWA-v119-141d19?style=for-the-badge&logo=googlechrome&logoColor=c9ef77" alt="Web PWA v119" />
  </a>
  <a href="https://github.com/harshitpsrivastava/lowkey-stream/actions">
    <img src="https://img.shields.io/github/actions/workflow/status/harshitpsrivastava/lowkey-stream/ci.yml?branch=main&style=for-the-badge&label=CI" alt="CI Status" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-1b2620?style=for-the-badge" alt="MIT License" />
  </a>
</p>

<p align="center">
  <a href="downloads/lowkey-v1.4.0.apk">Download Android APK (v1.4.0)</a>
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
| **Unified Playback & Zero-Gap Engine** | Single `Media3 MediaSessionService` across open-audio catalogs and web embeds; single-authority `AudioFocusCoordinator`, `DefaultPreloadManager`, `256 MB` rolling `SimpleCache`, `WAKE_MODE_NETWORK`, Dual-Deck Shadow Pre-Warming with end-of-track muted buffer pre-cueing (`v1.3.5`), ~30 ms stepped gain ramps, and optional **"Prefer Open-Audio Gapless Engine"** routing in Audio-Only mode (`v1.4.0`). |
| **Player Gestures, Queue & Background Mode** | Swipe **up/down** between mini player and expanded view; **drag `=` handle to reorder** and **tap `✕` to remove** songs directly in the Play Queue, rename queues, or **`+ Add` tracks in-player** without interrupting playback; toggle between **Video** and **Album Art** focus mode (with AV1 decode guard in Audio-Only mode); background notification & lockscreen controls across Home and Back; persistent multi-song queue and playback timestamps. |
| **Personalized Discovery (Zero-Server)** | On-device **3-stage recommendation engine** (`RD` mix radio + Deezer related-artist expansion + 14-day decayed local skip/completion scoring and `3`-track artist spacing) with zero cloud tracking servers; `For Your Searches · <Genre>` single-song mixes (`~45s–10m` filtering out long compilations) with 2&times;2 collages; `embeddableOnly` queue filtering so playlists play cleanly; region & era isolation (`India`, `Global`, `US`, `UK`, `South Korea`, `Japan`, `Latin America`; `90s`, `2000s Nostalgia`, `Latest Modern`). |
| **Lowkey Shield (Privacy Hygiene)** | Client-side tracker/analytics domain blocking, `youtube-nocookie.com` cookie isolation, compact mobile embed presentation, and optional k-anonymous **SponsorBlock** (`music_offtopic`, `sponsor`, `intro`) segment skipping. Respects creator embed settings by delegating restricted search links to an isolated browser view. |
| **Onboarding, Settings & Offline** | Interactive 7-step first-run tutorial with **Skip** / **Explore Now** plus **App Guide** replay in Settings; offline caching for eligible open-audio (`TrackItem`) streams; local device folder picker; direct in-app GitHub release updater (`FileProvider`). |

<details>
<summary><strong>Clock-Synced Home Greetings &amp; Settings Order</strong></summary>

- **Phone-clock greeting windows:**
  - `4:00 AM – 11:59 AM`: **Good Morning**
  - `12:00 PM – 3:59 PM`: **Good Afternoon**
  - `4:00 PM – 9:59 PM`: **Good Evening**
  - `10:00 PM – 3:59 AM`: **Night Vibes**
- **Settings hierarchy (`v1.3.4`):** **Username &amp; Greeting** &rarr; **Lowkey Shield** &rarr; **Appearance** (6 themes) &rarr; **Region &amp; Audio Preferences** &rarr; **Open-Source Search Platforms** &rarr; **App Updates (GitHub)** &rarr; **Notifications &amp; PC Server (Optional)**.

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

- **Prebuilt APK:** [`downloads/lowkey-v1.4.0.apk`](downloads/lowkey-v1.4.0.apk) (`v1.4.0` &middot; Build `10`) or [GitHub Releases](https://github.com/harshitpsrivastava/lowkey-stream/releases).
- **Signing &amp; Security Note (`v1.3.1+`):** Debug builds share [`android/app/lowkey-debug.keystore`](android/app/lowkey-debug.keystore) so local builds and GitHub CI releases update in place cleanly. Because debug keystore credentials are public in build config, **only install APKs downloaded directly from `https://github.com/harshitpsrivastava/lowkey-stream` or built locally from source** *(for public release channels outside GitHub CI testing, replace with a private release keystore via repository secrets)*.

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

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs Web, Python, and Android checks on every push/PR to `main` and publishes APK releases on `v*` tags. For past releases, architecture internals, solved edge cases, and the `v1.3.5` / `v1.4.0` roadmap, see [`ENGINEERING_LOG.md`](ENGINEERING_LOG.md).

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
