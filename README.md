# Lowkey (`lowkey-stream`)

Open-source, privacy-first **open-audio client and personal media hub** built for **Web PWA** (`v119`) and **Native Android** (`v1.3.4` / Build `9`, Kotlin, Jetpack Compose, and Jetpack Media3). Lowkey brings Creative Commons and public-domain catalogs, local device music folders, and privacy-enhanced web embeds (`youtube-nocookie.com`) into one interface — with no central account wall and no media hosted on project servers.

> **Latest Downloads**
> - **Android APK (in repository):** [`downloads/lowkey-v1.3.4.apk`](downloads/lowkey-v1.3.4.apk) (`v1.3.4` · Build `9`)
> - **GitHub Releases:** [Releases page](https://github.com/harshitpsrivastava/lowkey-stream/releases)
> - **Web App (GitHub Pages mirrors & standalone web):** Serve root with `python server.py` or host statically (Piped public search fallback runs automatically without Python).

---

## Features

### 1. Unified Player, Zero-Gap Engine & Background Playback
- **Single Unified Player (Android & Web):** Plays open-audio catalogs (`Audius`, `Internet Archive`, `Open Radio`, `Open Podcasts`, `MusicBrainz`, `Catalog`, `Jamendo`, `Spotube`, `Local`) alongside standard web embeds inside one shared mini-player bar and expanded full player.
- **Zero-Gap Audio Engine (`v1.3.4`):** Combines a single-authority `AudioFocusCoordinator` (preventing WebView and ExoPlayer focus conflicts), `DefaultPreloadManager`, music-tuned `DefaultLoadControl`, `WAKE_MODE_NETWORK` on Media3, `RENDERER_PRIORITY_IMPORTANT` on WebViews, dual-deck shadow pre-warming for queued tracks, and ~30 ms stepped gain ramps for smooth transitions.
- **Swipe Motion Gestures:** Swipe **up** on the collapsed mini player to expand the full player; swipe **down** on the expanded player to return to the mini player.
- **Background Playback & Notification Controls (Android):** Powered by `PlaybackService` (`Media3 MediaSessionService`), keeping audio playback active across **Home**, **Back**, and lockscreen/notification controls.
- **Audio Focus / Thumbnail Mode:** Toggle between video view and album artwork inside the expanded player without interrupting playback (including an AV1 software-decode fallback guard in Audio-Only mode).
- **Persistent Queue & State:** Closing or force-stopping the app preserves the active track, saved playback position, shuffle/repeat toggles, and multi-song queue across restarts.

### 2. Embeddable Queues & Personalized Mixes
- **For Your Searches Mix (`For Your Searches · <Genre>`):** Builds a single-song playlist (`~45s–10m`, filtering out long 30–40 min compilations) from recent search queries and genre matches, displayed with a 2×2 artwork collage.
- **Playable Queue Filtering:** Automatically generated Home, Regional, Search-based, and custom playlists filter for tracks marked embeddable (`embeddableOnly = true` using `youtube-nocookie.com`) so queues play cleanly inside the embedded player without stalling. Any item that cannot embed at runtime is cached locally and skipped cleanly to the next playable track.
- **Region & Era Selection:** Scope Home, Discover, and Library mixes to your chosen region (`India`, `Global`, `US`, `UK`, `South Korea`, `Japan`, `Latin America`), regional industries, and era (`90s`, `2000s Nostalgia`, `Latest Modern`).

### 3. Lowkey Shield (Privacy Hygiene), Interactive Tutorial & Multi-Source Search
- **Lowkey Shield (Client-Side Privacy & Focus Protection):** Filters third-party analytics and tracking domains (`pagead`, QOE/log beacons), enforces privacy-enhanced `youtube-nocookie.com` cookie isolation, simplifies distracting embed chrome for small mobile screens, and integrates optional k-anonymous **SponsorBlock** (`music_offtopic`, `sponsor`, `intro`) timestamps.
- **Respects Creator Embed Settings:** If you disable the **Restriction-free** filter in Search and tap a video whose creator disabled third-party embedding (`Shield Browser` badge), Lowkey hands playback off to the standard original webpage inside an isolated in-app browser view instead of proxying or re-hosting streams.
- **First-Time Full-App Tutorial & Settings Guide (`v1.3.4`):** Interactive 7-step walkthrough (`Home`, `Search`, `Discover`, `Library`, `Local`, `Player & Gestures`, `Settings & Shield`) with **Skip** / **Explore Now** buttons plus an **App Guide** / **Replay Tutorial** option in **Settings**.
- **Minimalist Search & Provider Toggles:** Unified platform filter (`All`, `Spotube`, `Audius`, `Archive`, `Open Radio`, `Podcasts`, `MusicBrainz`, `Catalog`, `YouTube`, `Local`), **Restriction-free** & **30s preview** toggles (clearly badged `Catalog / 30-second preview`), and per-platform switches in **Settings**.

### 4. Profile, Compact Greeting, Settings & Local Library
- **Settings-Aligned Home Greeting & Profile:** Compact Home greeting card paired with persistent profile names and local phone-clock greetings:
  - `4:00 AM – 11:59 AM`: **Good Morning**
  - `12:00 PM – 3:59 PM`: **Good Afternoon**
  - `4:00 PM – 9:59 PM`: **Good Evening**
  - `10:00 PM – 3:59 AM`: **Night Vibes**
- **Streamlined Settings Order (`v1.3.4`):** **Username & Greeting** at the top, **Lowkey Shield** underneath, **Appearance** (6 dark/light themes), **Region & Audio Preferences**, **Open-Source Search Platforms**, **App Updates (GitHub)**, and **Notifications & PC Server (Optional)**.
- **Offline Caching (Open Audio Only) & Local Folders:** Save eligible open-audio (`TrackItem`) streams for offline listening with progress indicators, connect local device audio folders, or add direct HTTPS artist streams while preserving source attribution.

### 5. In-App GitHub Updater (`Settings → App Updates (GitHub)`)
- **Android:** Checks `harshitpsrivastava/lowkey-stream` Releases and `main` branch versions on startup (and via **Check GitHub Now**), downloads release `.apk` files with a progress bar, handles *Install unknown apps* via `MainActivity.onResume()`, and opens the Android package installer via `FileProvider`.
- **Web (`v119`):** Checks GitHub `main` (`src/config.js`) and GitHub Releases from **Settings → App updates & releases**, offering a cache refresh and direct APK link.

---

## Quick Start (Web / PWA + Python Server)

Requires Python 3.10+.

```bash
python server.py
```

Open [http://127.0.0.1:8000](http://127.0.0.1:8000) in your browser.

---

## Dedicated PC Server & `.exe` Packager (`pc-server/`)

See [`pc-server/README.md`](pc-server/README.md) for running an isolated desktop backend (`python pc-server/run_pc_server.py`), optional `--lan` sync for Android **Settings → PC Server (`server.py` · Optional)**, and packaging a standalone Windows `Lowkey.exe` via PyInstaller (`python pc-server/build_exe.py`).

---

## Native Android (`android/`)

- **APK Download:** [`downloads/lowkey-v1.3.4.apk`](downloads/lowkey-v1.3.4.apk) (`v1.3.4` / Build `9`) or the [GitHub Releases page](https://github.com/harshitpsrivastava/lowkey-stream/releases).
- **Signing & Update Verification Note (`v1.3.1+`):** For seamless local and GitHub Actions CI testing builds, debug APKs share [`android/app/lowkey-debug.keystore`](android/app/lowkey-debug.keystore). Because debug keystore parameters are public in open-source build config, **only install APKs downloaded directly from `https://github.com/harshitpsrivastava/lowkey-stream` or built locally from source** *(for public release channels outside GitHub CI testing, replace with a private release keystore via repository secrets)*.

Requires JDK 17+ and Android SDK Platform 35. Open `android/` in Android Studio or build from the CLI:

```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug
```

---

## Verification & CI Tests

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

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs all Web, Python, and Android checks on every push/PR to `main` and publishes APK releases when a `v*` tag is pushed.

## Engineering Log & Update Playbook

For past releases, core architectural techniques, solved bug root causes, and future upgrade plans (`v1.3.5` / `v1.4.0+`), see [`ENGINEERING_LOG.md`](ENGINEERING_LOG.md).

---

## Content, Attribution & Legal Notice

- **Client-Only Architecture:** Lowkey is a non-commercial, open-source client interface for personal and educational use. It **does not host, mirror, upload, or redistribute** audio, video, or artwork on any project server — all remote metadata, previews, and embeds load directly from third-party public APIs and official web embed endpoints on your own device.
- **Third-Party Rights & Terms:** Audio tracks, videos, station streams, artwork, and metadata belong to their respective creators and rights holders. Attribution is not permission to redistribute; users are solely responsible for verifying source licenses (such as Creative Commons or Public Domain terms on open catalogs) and complying with third-party platform Terms of Service and applicable copyright laws.
- **No Affiliation or Endorsement:** Lowkey is an independent project and is not affiliated with, sponsored by, or endorsed by Google LLC / YouTube, Audius, Internet Archive, MusicBrainz, Jamendo, SponsorBlock, or any third-party trademark mentioned in this repository. All product names and trademarks remain the property of their respective owners.
- **Software License:** Only Lowkey's own source code in this repository is licensed under the [MIT License](LICENSE); that license does not grant rights to any third-party media content accessed through the app.
