# Lowkey (`lowkey-stream`)

Open-source music streaming **Web PWA** (`v119`) and **Native Android** app (`v1.3.4` / Build `9`) built with Kotlin, Jetpack Compose, and Jetpack Media3 — unifying restriction-free YouTube playback, open-source audio providers, region-scoped and search-driven single-song mixes, swipe gestures, persistent queues, offline audio caching, and direct in-app GitHub updates.

> **Latest Downloads**
> - **Android APK (in repository):** [`downloads/lowkey-v1.3.4.apk`](downloads/lowkey-v1.3.4.apk) (`v1.3.4` · Build `9`)
> - **GitHub Releases:** [Releases page](https://github.com/harshitpsrivastava/lowkey-stream/releases)
> - **Web App (GitHub Pages mirrors & standalone web):** Serve root with `python server.py` or host statically (Piped YouTube search fallback works automatically without Python).

---

## Features

### 1. Unified Player, Zero-Gap Engine & Background Playback
- **Single Unified Player (Android & Web):** Streams both YouTube (`YouTube`) and open-audio tracks (`Spotube`, `Audius`, `Archive`, `Open Radio`, `Open Podcasts`, `MusicBrainz`, `Catalog`, `Jamendo`, `Local`) inside one shared mini-player bar and expanded full player.
- **Zero-Gap Audio Engine (`v1.3.4`):** Combines a single-authority `AudioFocusCoordinator` (preventing WebView vs. ExoPlayer focus tug-of-war), `DefaultPreloadManager` + music-tuned `DefaultLoadControl` + `WAKE_MODE_NETWORK` on Media3, `RENDERER_PRIORITY_IMPORTANT` on WebViews, Dual-Deck Shadow Pre-Warming for queued YouTube tracks, and smooth ~30 ms mute/unmute/duck gain ramps to eliminate clicks and audio gaps.
- **Swipe Motion Gestures:** Swipe **up** on the collapsed mini player to expand the full player; swipe **down** on the expanded player to collapse it back to the mini player.
- **Background Playback & Notification Controls (Android):** Powered by `PlaybackService` (`Media3 MediaSessionService`), keeping audio and YouTube playback alive across **Home**, **Back**, and lock/notification shade with lockscreen/notification media controls and play/pause/next/previous sync.
- **Video / Thumbnail Saver Toggle:** Switch between live 1:1 YouTube video background and crisp album-thumbnail mode inside the expanded player without interrupting playback (with AV1 software-decode fallback protection in Audio-Only mode).
- **Unrefreshed Queue & State Persistence:** Closing or force-stopping the app preserves the active track, saved playback timestamp, shuffle/repeat toggles, and the exact multi-song queue without refreshing or resetting on reopen.

### 2. Restriction-Free Playlists & Personalized Mixes
- **For Your Searches Mix (`For Your Searches · <Genre>`):** Builds a dedicated single-song playlist (`~45s–10m`, filtering out 30–40 min compilations/jukeboxes) from your recent search queries and genre matches, rendered with a 2×2 track artwork collage.
- **Strict Restriction-Free Auto-Playlists:** Automatically generated Home, Regional, Search-based, and custom playlists always filter for embeddable YouTube tracks (`embeddableOnly = true` using `youtube-nocookie.com` verification) so every playlist track plays cleanly inside the Lowkey player even if **Restriction-free** is toggled off in Search. Any runtime-blocked item inside a queue is automatically cached as restricted and skipped cleanly to the next playable song.
- **Region & Era Isolation:** Customize Home, Discover, and Library mixes strictly to your selected location (`India`, `Global`, `US`, `UK`, `South Korea`, `Japan`, `Latin America`), regional industries, and era (`90s`, `2000s Nostalgia`, `Latest Modern`).

### 3. Lowkey Shield, Interactive Tutorial & Multi-Source Search
- **Lowkey Shield (5-Layer Protection on Android):** Blocks ad/tracker domains and ad QOE beacons, runs event-driven `document_start` scriptlets (`ytInitialPlayerResponse` / XHR / `fetch` ad-pruning + auto-skip without DOM polling overhead), hides desktop and mobile embed overlays (`#player-controls`, `#global-loader`) at zero latency, integrates k-anonymous **SponsorBlock** (`music_offtopic`, `sponsor`, `intro`) skipping, and isolates cookies via `youtube-nocookie.com`.
- **First-Time Full-App Tutorial & Settings Guide (`v1.3.4`):** Interactive 7-step onboarding walkthrough (`Home`, `Search`, `Discover`, `Library`, `Local`, `Player & Gestures`, `Settings & Shield`) with a prominent **Skip** / **Explore Now** option so users can jump straight in, plus an **App Guide** / **Replay Tutorial** trigger in **Settings**.
- **Lowkey Shield Browser (Opt-In for Restricted Search Videos):** If you toggle **Restriction-free** off in Search and tap an owner-restricted track (`Shield Browser` badge), Lowkey opens it inside an in-app Shield-protected YouTube browser overlay with background notification controls.
- **Minimalist Search & Provider Toggles:** Clean platform dropdown (`All`, `YouTube`, `Spotube`, `Audius`, `Archive`, `Open Radio`, `Podcasts`, `MusicBrainz`, `Catalog`, `Local`), **Restriction-free** & **30s preview** toggles (explicitly labeled `Catalog / 30-second preview`), and per-platform enable/disable switches in **Settings**.

### 4. Profile, Compact Greeting, Settings & Offline Local Library
- **Settings-Aligned Home Greeting & Profile:** Compact Home greeting banner matching Lowkey's Settings cards alongside persistent profile names and strict phone-clock greetings:
  - `4:00 AM – 11:59 AM`: **Good Morning**
  - `12:00 PM – 3:59 PM`: **Good Afternoon**
  - `4:00 PM – 9:59 PM`: **Good Evening**
  - `10:00 PM – 3:59 AM`: **Night Vibes**
- **Streamlined Settings Order (`v1.3.4`):** Quick-access **Username & Greeting** at the top, **Lowkey Shield** directly underneath, followed by **Appearance** (6 dark/light themes), **Region & Audio Preferences**, **Open-Source Search Platforms**, **App Updates (GitHub)**, and **Notifications & PC Server (Optional)**.
- **Offline Caching & Local Folders:** Save eligible open-audio tracks offline with progress indicators, pick local device audio folders, or add direct HTTPS artist streams.

### 5. In-App GitHub Updater (`Settings → App Updates (GitHub)`)
- **Android:** Automatically checks `harshitpsrivastava/lowkey-stream` Releases and `main` branch versions on startup (and on demand via **Check GitHub Now**), downloads release `.apk` assets in-app with a live progress bar, handles Android's *Install unknown apps* permission seamlessly via `MainActivity.onResume()`, and launches the package installer via `FileProvider`.
- **Web (`v119`):** Checks GitHub `main` (`src/config.js`) and GitHub Releases directly from **Settings → App updates & releases**, providing a one-click shell cache refresh and direct APK download link.

---

## Quick Start (Web / PWA + Python Server)

Requires Python 3.10+.

```bash
python server.py
```

Then open [http://127.0.0.1:8000](http://127.0.0.1:8000) in your browser.

---

## Dedicated PC Server & `.exe` Packager (`pc-server/`)

See [`pc-server/README.md`](pc-server/README.md) for running an isolated desktop backend (`python pc-server/run_pc_server.py`), optional `--lan` sync for Android **Settings → PC Server (`server.py` · Optional)**, and building a standalone Windows `Lowkey.exe` via PyInstaller (`python pc-server/build_exe.py`).

---

## Native Android (`android/`)

- **APK Download:** [`downloads/lowkey-v1.3.4.apk`](downloads/lowkey-v1.3.4.apk) (`v1.3.4` / Build `9`) or the [GitHub Releases page](https://github.com/harshitpsrivastava/lowkey-stream/releases).
- **Consistent Signing Key (`v1.3.1+`):** Both local builds and GitHub Actions CI use [`android/app/lowkey-debug.keystore`](android/app/lowkey-debug.keystore) so future updates via GitHub Releases upgrade cleanly in place without `package conflicts with an existing package` errors. *(If upgrading from a pre-`v1.3.1` build signed with an older ephemeral/machine keystore, uninstall that older build once before installing `v1.3.1`.)*

Requires JDK 17+ and Android SDK Platform 35. Open `android/` in Android Studio or build/test from the CLI:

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

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs all Web, Python, and Android checks on every push/PR to `main` and publishes signed APK releases when a `v*` tag is pushed.
