# Lowkey (`lowkey-stream`)

Open-source music streaming PWA and native Android Jetpack Media3 player unifying open audio providers, region-scoped playlists, offline storage, and restriction-free YouTube search.

## Features

- **Multi-Source Open Audio Search:** Search across Audius / Spotube streams, Internet Archive, Open Radio, Open Podcasts, MusicBrainz, Music Catalog (explicitly badged `Catalog / 30-second preview` when preview-only), Jamendo, Local library files, and restriction-free YouTube embeds.
- **Minimalist Search Controls:** Quick toggles for **Restriction-free** playback and **30s preview** visibility alongside per-provider enable/disable switches in **Settings**.
- **Region & Era Mixes:** Isolate Home playlists and recommendations by region (India, Global, US, UK, South Korea, Japan, Latin America), regional styles, and era (90s, 2000s, Latest Modern), paired with mood-based 2×2 artwork collages.
- **Offline & Queue Playback:** Persistent queue ordering, offline audio caching in browser IndexedDB (`lowkey-local-library`), multi-theme dark/light palettes, and hold-to-delete playlists with Undo.
- **Profile & Time-Aware Greeting:** Persistent profile username across restarts/SW kills with strict local-clock greeting schedules:
  - `4:00 AM – 11:59 AM`: **Good Morning**
  - `12:00 PM – 3:59 PM`: **Good Afternoon**
  - `4:00 PM – 9:59 PM`: **Good Evening**
  - `10:00 PM – 3:59 AM`: **Night Vibes**
- **Native Android App (`android/`):** Kotlin + Jetpack Compose UI backed by Jetpack Media3 (`PlaybackService` notification controls, Picture-in-Picture YouTube mode, `SharedPreferences` persistence, standalone on-phone YouTube & open-provider search, and system time-tick greeting updates), plus an optional **PC Server (`server.py`)** toggle in Settings that never overwrites local phone preferences.
- **Dedicated PC Server & `.exe` Packager (`pc-server/`):** Isolated launcher (`pc-server/run_pc_server.py`) with its own PC SQLite database and optional `--lan` mode, keeping PC server state completely separate from Android standalone storage.

## Quick Start (Web / PWA + Python Server)

Requires Python 3.10+.

```bash
python server.py
```

Then open [http://127.0.0.1:8000](http://127.0.0.1:8000) in your browser.

## Verification & Tests

```bash
# Check synchronized web cache-busting versions
python bump_version.py --check

# Run backend API & SQLite persistence unit tests
python -m unittest discover -s tests -v

# Run modular ES helper tests (Node 20+)
node --test tests/test_web_modules.mjs
```

## Native Android (`android/`)

- **Direct APK in Repo:** [downloads/lowkey-v1.3.1.apk](downloads/lowkey-v1.3.1.apk) (`v1.3.1` / Build `6`)
- **GitHub Releases APK:** [Releases page](https://github.com/harshitpsrivastava/lowkey-stream/releases) (also fetched directly inside **Settings → App Updates (GitHub)**)

All APKs from `v1.3.1` onward are signed consistently with `android/app/lowkey-debug.keystore` across both local builds and GitHub Actions CI so future updates upgrade cleanly without package signature conflicts. If an older pre-`v1.3.1` build is already installed with a different debug key, uninstall that old build once before installing `v1.3.1`.

Requires JDK 17 and Android SDK Platform 35. Open the `android/` directory in Android Studio to sync Gradle dependencies and build/run on an Android device or emulator.

To build the debug APK from the repository root:

```powershell
cd android
.\gradlew.bat assembleDebug
```

GitHub Actions runs the web checks above and builds the Android APK on pushes and pull requests targeting `main`. Pushing a version tag (for example, `v1.3.0`) also attaches `app-debug.apk` to the [Releases page](https://github.com/harshitpsrivastava/lowkey-stream/releases).
