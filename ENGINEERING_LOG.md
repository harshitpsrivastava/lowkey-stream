# Lowkey (`lowkey-stream`) — Engineering Log, Architecture & Update Playbook

> **Purpose:** Complete technical ledger of every release, architecture technique, debugging discovery, build/signing rule, and planned future update across Lowkey's **Native Android** app (`android/`), **Web PWA** (`index.html`, `app.js`, `src/`), **Python Backend** (`server.py`), and **PC Server / `.exe` Packager** (`pc-server/`). Use this document before planning bug fixes, refactoring playback/ad-shield layers, or cutting new releases.

---

## 1. Current Baseline Snapshot

- **Repository:** `https://github.com/harshitpsrivastava/lowkey-stream`
- **Native Android:** `versionName = "1.4.2"` (`versionCode = 12`), `minSdk = 24`, `targetSdk = 35`, `compileSdk = 35`
  - **APK Filename Convention:** `lowkey-v<versionName>.apk` (published automatically to GitHub Releases via `.github/workflows/ci.yml` and configured via `applicationVariants.all` in `android/app/build.gradle.kts`)
  - **Shared Signing Keystore:** `android/app/lowkey-debug.keystore` (`CN=Lowkey Music Debug, OU=Open Source, O=Lowkey, C=US`, SHA-256 `122edcb6433ef34e56167a4ea982e3c21e6d9aeec0c3de8edc3a00d27836620e`)
- **Web PWA:** `APP_VERSION = "v120"` (`src/config.js`), synchronized via `bump_version.py` across `index.html`, `service-worker.js`, `app.js`, and `src/config.js`
- **Core Stack Versions:**
  - Android Gradle Plugin `8.7.3`, Kotlin `2.0.21`, JVM `17`
  - Compose BOM `2024.12.01`, `androidx.core:core-ktx:1.15.0`, `androidx.activity:activity-compose:1.10.0`, `androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7`
  - **Jetpack Media3 `1.5.1`** (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-exoplayer-dash`, `media3-session`, `media3-datasource`, `media3-database`, `media3-ui`)
  - `androidx.webkit:webkit:1.12.1`, `io.coil-kt:coil-compose:2.7.0`, `kotlinx-coroutines-android:1.9.0`

---

## 2. Complete Past Updates & Release Ledger

| Release / Tag | Commit | Date | Scope & Key Technical Changes |
| :--- | :--- | :--- | :--- |
| **`v111` (Initial)** | `365f6e2` | 2026-12-17 | Initial Lowkey music streaming PWA + Python HTTP/SQLite backend (`server.py`) + Native Android Media3 Compose app. Implemented collage artwork playlists, long-press playlist deletion, multi-source search (`Spotube`, `Audius`, `Archive`, `Open Radio`, `Podcasts`, `MusicBrainz`, `Catalog`, `Jamendo`, `YouTube`, `Local`), strict `Restriction-free` / `30s preview` badges, strict phone-clock greetings (`4:00–11:59` Morning, `12:00–15:59` Afternoon, `16:00–21:59` Evening, `22:00–3:59` Night Vibes), 6 themes, and persistent local state. |
| **`v112` / `v1.1.0`** | `30f54f7`, `fe31acb`, `e392067` | 2026-12-17 | Added standalone on-phone YouTube search in Android (`SpotubeRepository.kt`), isolated `pc-server/` folder (`run_pc_server.py`, `build_exe.py` for Windows `Lowkey.exe`) with its own SQLite path so PC and Android data never collide, plus GitHub Actions CI (`ci.yml`) and APK artifact uploads. |
| **`v114` / `v1.1.1`** | `f36b45b`, `c87d120`, `8d45b34` | 2026-12-17 | Added CORS Piped YouTube search fallback in web (`src/providers.js`) for static GitHub Pages hosting without `server.py`; wired GitHub tag releases (`v*`) in `.github/workflows/ci.yml`. |
| **Shield Foundation** | `2bd941d` | 2026-12-18 | Added initial app-level ad and tracker request interception (`LowkeyShieldEngine.kt`) and service-worker host filtering (`service-worker.js`). |
| **`v1.2.0` / Web `v117`** | `ba3d171` | 2026-12-26 | Unified single player across YouTube & ExoPlayer (`UnifiedSessionPlayer` in `PlaybackService.kt`), MediaStyle notification controls, background playback on Home/Back (`PlaybackService` + `NonInteractivePlayerWebView`), `LowkeyShieldBrowserOverlay` for embed-restricted search tracks, Video/Thumbnail toggle inside expanded player, and mobile/desktop top-bar responsiveness. |
| **`v1.3.0` / Web `v119`** | `5df5b9d`, `77b17a8` | 2026-12-26 | Added swipe up/down mini-player <-> full-player motion gestures (`LowkeyVisualComponents.kt`), unrefreshed multi-song queue/timestamp persistence across force-close (`unified_playback_snapshot`), strict `embeddableOnly = true` restriction-free playlist generation + `For Your Searches` single-song (`45s–600s`) mixes, `GitHubUpdateChecker.kt` in-app GitHub updater, offline download to storage, and non-prerelease release publishing. |
| **`v1.3.1`** | `d56c579`, `066e1d6` | 2026-12-26 | Checked in shared debug keystore (`android/app/lowkey-debug.keystore`) so local builds and GitHub CI APKs share an identical signing fingerprint (`CN=Lowkey Music Debug`), eliminating package signature conflicts during in-app updates. |
| **`v1.3.2`** | `8252c61` | 2026-12-27 | Integrated `androidx.webkit:webkit:1.12.1` (`WebViewCompat.addDocumentStartJavaScript`) to prune YouTube `playerAds`/`adPlacements` at `document_start` before player initialization, added CSS ad/chrome masks (`buildEmbedChromeMaskScript`), and added `LowkeyShieldEngineTest.kt`. |
| **`v1.3.3`** | `e58dc3f` | 2026-12-27 | Fixed immediate millisecond ad-skip twitch causes: removed the artificial `180 ms` post-ad mute delay, added recursive pruning for `embedded_player_response`/`ytcfg`/XHR/`fetch` `/youtubei/v1/player` responses, prevented `setPlaybackQuality` re-buffering resets on startup, ignored `BUFFERING (3)` state during auto-resume, and eliminated 4-second `exoPlayer.pause()` / `MediaSession` notification churn in `PlaybackService.kt`. |
| **`v1.3.4` (Build `9`)** | `e25d34e` | 2026-12-27 | **Zero-Gap Audio Engine, Tutorial, UI Polish & Versioned APKs:**<br>- Added `AudioFocusCoordinator.kt` (single-authority focus for ExoPlayer, releasing cleanly to Chromium `AudioFocusDelegate` in YouTube mode).<br>- Added Media3 `1.5.1` `DefaultPreloadManager` + `TargetPreloadStatusControl`, music-tuned `DefaultLoadControl`, `C.WAKE_MODE_NETWORK`, and ~30 ms stepped volume ramps.<br>- Upgraded `LowkeyShieldEngine.kt` to event-driven `MutationObserver` + `<video>` listeners (removing `80 ms` polling), added `__lowkeyRampVolume` smooth unmute/duck envelopes, mobile embed chrome selectors (`#player-controls`, `#player-control-overlay`, `#global-loader`), `/api/stats/qoe` ad-param blocking, and Audio-Only `av01`/`av1` decode guard.<br>- Implemented **Dual-Deck Shadow Pre-Warm Stage** (`deck 0`/`deck 1` in `UnifiedYouTubeWebViewStage`) + `RENDERER_PRIORITY_IMPORTANT` on WebViews.<br>- Added `SponsorBlockRepository.kt` (k-anonymous 4-hex SHA-256 prefix lookup for `music_offtopic`, `sponsor`, `selfpromo`, `intro`) as the 5th Lowkey Shield layer.<br>- Added 7-step interactive whole-app onboarding tutorial (`AppTutorialCatalog`, `LowkeyTutorialOverlay`) with `Skip`, `Explore Now`, and Settings `App Guide` / `Replay Tutorial`.<br>- Redesigned Home Greeting into a compact Settings-aligned card and reordered Settings (`Profile` top row, clean `Lowkey Shield` title, `App Updates` second-last).<br>- Changed Gradle (`applicationVariants.all`) & GitHub CI APK output from `app-debug.apk` to `lowkey-v<version>.apk`. |
| **`v1.3.5` & `v1.4.0` (Build `10`)** | `248291e` | 2026-12-30 | **Dual-Deck Pre-Cue, Smart Hybrid Open-Audio, Zero-Server Stage 1–3 Taste Engine & Editable Queue:**<br>- **`v1.3.5` Shadow Pre-Cueing:** Added `window.__lowkeyPreCueShadow()` / `__lowkeyPreCueing` state in `LowkeyShieldEngine.kt` + `shouldPreCueShadow` trigger in `LowkeyViewModel.kt` (`durationMs - 8s`) so Deck B silently cues ~0.35s muted and resets to `t = 0` without stealing AudioFocus; added SponsorBlock pre-fetch & push onto shadow Deck B prior to track switch, removed `|| repeatEnabled` block in `nextPreloadYouTubeVideo` so manual `Next` still hits pre-warmed Deck B, and added `Pre-warm HIT` / `Pre-warm MISS` telemetry logs (`LowkeyYT`).<br>- **`v1.4.0` Hybrid Engine & EQ:** Added `preferOpenAudioGapless` in `LowkeyPreferences.kt`, `LowkeyUiState`, and **Settings → Region & Audio Preferences → AUDIO ENGINE**; added `LowkeyAudioEffects` (`Balanced`, `Warm Bass`, `Vocal Clear`, `Flat` + `-1.5 dB` ceiling); added `OpenDocumentTree` Local Folder Audio Fetch; removed Discover tab (Android & Web) and hid `catalog`/`podcasts`; hardened `server.py` strict `Origin`/`Host` & JSON-object validation; fixed Night Vibes light-theme contrast.<br>- **Zero-Server Stage 1–3 Taste Engine (`OnDeviceTasteEngine.kt`):** Hybrid serverless Stage 1 retrieval (`RD` mixes + Deezer related artists), Stage 2 decayed ranking (14-day half-life), and Stage 3 sequencing (`minArtistGap = 3`, `70/20/10` interleaving).<br>- **Editable Play Queue & Playlists:** Added `QueueOperations` (`=` drag-to-reorder, `✕` remove, rename queue, in-player `+ Add`) and editable YouTube Music playlists. |
| **`v1.4.1` (Build `11`) / Web `v120`** | *Previous* | 2026-12-31 | **Inline Voice Search, Smooth Crossfade & Repeat All, Wobble-Free Volume, Compact Top Bar & Zero-Bloat Storage:**<br>- **Repeat All & Crossfade:** Added `ytPlayerState === 0` + near-end guard (`cur >= dur - 0.65`), `emitEndedOnce` debounce, `window.__lowkeyFadeOutAndPause(180)`, `window.__lowkeyResetEnded()`, `play_smooth` 220 ms ramp, single-item Repeat All restart, and `app.js` play-button flicker fix.<br>- **Volume Wobble Fix:** Local drag state (`persist = false` during drag, `persist = true` on release), `tnum` tabular numerals, fixed `44.dp` Android / `38px` Web label width, and `delta < 0.08f` direct set in `PlaybackService.kt`.<br>- **Popup-Free Inline Voice Search:** Added `VoiceSearchController.kt` (`SpeechRecognizer` with RMS metering, partial transcripts, tap debounce, auto fallback to system voice prompt on permission denial) + `app.js` Web Speech API inline search with highlighted `"Listening…"` and editable error states.<br>- **Compact Top Bar:** Replaced `"Search"` pill with `34.dp` icon button on Home, Library, and Settings (hidden on Search/Local).<br>- **Zero-Performance-Loss Storage Cleanup:** Added `AppStorageCleaner.kt`, `PackageReplacedReceiver.kt` (`MY_PACKAGE_REPLACED`), `LowkeyApplication.kt` (Coil `60 MB` disk cache cap), moved `lowkey_media_cache` to `cacheDir` at `128 MB`, preserved `cache/WebView` across updates, and added **Settings → Storage & cache → Clear** (plus `@OptIn(ExperimentalCoilApi::class)` cleanup).<br>- **Updated Tutorials & Docs:** Refreshed `AppTutorialCatalog` (all 6 steps covering `v1.4.0` + `v1.4.1`) and added full `v1.4.0`–`v1.4.1` walkthrough in `README.md`. |
| **`v1.4.2` (Build `12`) / Web `v120`** | *This release* | 2027-01-01 | **PR 1 + PR 2 Security Hardening, Backup Exclusions, Playlist JSON Export/Import & `v1.5.0` Keystore Notice:**<br>- **PR 1 / PR 2 Hardening:** Hardened `PlaybackService` caller verification, locked down WebViews (`allowFileAccess`/`allowContentAccess = false`, trusted HTTPS YouTube & `http`/`https` bridge URL guards, debug-gated `LowkeyYT` logs), switched `network_security_config.xml` to HTTPS-only base config (localhost/`127.0.0.1`/`10.0.2.2` cleartext allowlist), added `server.py` cross-origin `Origin` rejection on mutating routes, hardened `AppStorageCleaner.dirSizeBytes()` + `includeWebViewCacheDir`, added `VoiceSearchController` 4s stop-processing safety timeout, removed unused `searchPodcasts`, and replaced silent catches with `Log.w`.<br>- **Auto Backup Hygiene:** Added `backup_rules.xml` and `data_extraction_rules.xml` excluding `cache/`, `lowkey_media_cache/`, `lowkey_offline/`, and `lowkey_storage_prefs.xml` while preserving profile, settings, saved playlists, and local folders.<br>- **Playlist JSON Export/Import & Every-Launch Security Notice:** Shipped Playlist JSON Export/Import and added an `"Important Security Upgrade Coming"` dialog shown on every app start/reopen (with `securityPatchNoticeMessage()` banner whenever a newer update is available, surviving background config changes while skipping in-app pickers) plus Settings → App Updates reminder.<br>- **Signing Continuity & Next Cutover:** Kept `lowkey-debug.keystore` unchanged in `v1.4.2` so existing installs update in place; upcoming **`v1.5.0`** will cut over to a private release signing key (one-time Export → Uninstall → Reinstall from GitHub Releases → Import). |

---

## 3. Architecture & Engineering Techniques Reference

### 3.1 Audio Playback & Zero-Gap Engine (`android/.../playback/`)
- **`PlaybackService.kt` (`MediaSessionService` + `UnifiedSessionPlayer`):**
  - Exposes a single `MediaSession` backed by `UnifiedSessionPlayer : ForwardingPlayer(exoPlayer)`, so Android OS notification shade, Quick Settings media card, lock screen, and Bluetooth/headset keys always control **one unified surface** whether playing ExoPlayer (Open Audio / Local) or WebView (YouTube).
  - Holds `PowerManager.PARTIAL_WAKE_LOCK` (`LowkeyMusic::YouTubeBackground`) only when YouTube is actively playing and calls `exoPlayer.setWakeMode(C.WAKE_MODE_NETWORK)` for Open Audio streaming.
  - Persists active queues on item transitions, play/pause, position discontinuities, and `onTaskRemoved` into `LowkeyPreferences`.
- **`AudioFocusCoordinator.kt`:**
  - `ExoPlayer` is built with `handleAudioFocus = false` so it never registers a hidden focus listener that fights WebView.
  - Requests OS `AUDIOFOCUS_GAIN` (`USAGE_MEDIA`, `CONTENT_TYPE_MUSIC`) when `FocusOwner.EXOPLAYER` starts, and handles `AUDIOFOCUS_LOSS`, `AUDIOFOCUS_LOSS_TRANSIENT`, and `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK` (`0.25f` factor).
  - When entering `FocusOwner.YOUTUBE`, explicitly abandons our native `AudioFocusRequest` so Chromium's internal `org.chromium.content.browser.AudioFocusDelegate` owns focus alone for `com.lowkey.music`.
- **`MediaCacheProvider.kt` & Preloading (`1.5.1`):**
  - `128 MB` rolling `SimpleCache` (`cache/lowkey_media_cache`) backed by `LeastRecentlyUsedCacheEvictor` + `StandaloneDatabaseProvider`.
  - `DefaultLoadControl`: `minBufferMs = 15_000`, `maxBufferMs = 50_000`, `bufferForPlaybackMs = 2_500`, `bufferForPlaybackAfterRebufferMs = 5_000`, `prioritizeTimeOverSizeThresholds = true`.
  - `DefaultPreloadManager` (`DefaultPreloadManager.Builder(context, preloadControl).buildExoPlayer(...)`): preloads `distance == 1` with `DefaultPreloadManager.Status(STAGE_LOADED_FOR_DURATION_MS, 8_000L)` and `distance == 2` with `STAGE_SOURCE_PREPARED`. Whenever `UnifiedSessionPlayer.setMediaItems` runs, it stops/clears `delegate`, resets `preloadManager`, registers indexed items, sets `currentPlayingIndex`, invalidates, and passes `PreloadMediaSource` instances via `delegate.setMediaSources(...)`.
  - **Soft Gain Ramps:** `PlaybackService.smoothRampExoVolume` interpolates volume over 6 steps (~30 ms) via `AudioFocusCoordinator.interpolateRampSteps(...)` to avoid waveform clicks on fade/duck.

### 3.2 Dual-Deck YouTube Stage, Shield & SponsorBlock (`adblock/`, `data/`, `ui/screens/`)
- **Dual-Deck Shadow Pre-Warm (`UnifiedYouTubeWebViewStage` in `LowkeyScreens.kt`):**
  - Uses 2 `NonInteractivePlayerWebView` instances (`deckRefs[0]`, `deckRefs[1]`) on devices where `ActivityManager.isLowRamDevice == false` (falls back to 1 deck on low-RAM phones).
  - `LowkeyUiState.nextPreloadYouTubeVideo` resolves the next non-restricted `UnifiedSearchEntry.Video` in `queue`.
  - After 3 seconds on the active track (`delay(3_000L)`), the inactive shadow deck loads `buildEmbedUrl(..., autoPlay = false)` muted (`window.__lowkeySetPrewarming(true)`).
  - Inactive deck JS callbacks (`onProgress`, `onEnded`, `onEmbedRestricted`) are gated behind `if (slot != latestActiveSlot) return` so shadow buffering never overrides active player state.
  - On `Next` / track end matching `deckVideoIds[otherSlot]`, `activeSlot` flips instantaneously, sets `setPrewarming(false)`, fades volume in over 28–32 ms, and starts playback with zero URL reload.
  - Both `NonInteractivePlayerWebView` and `RestrictedBrowserWebView` set `WebView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)` (API 26+) and `View.LAYER_TYPE_HARDWARE`, overriding `onWindowVisibilityChanged` cleanly to keep playback alive when backgrounded.
- **5-Layer `LowkeyShieldEngine` (`LowkeyShieldEngine.kt`):**
  1. **Host & Endpoint Blocker (`shouldBlockRequest`):** Parses URLs with `java.net.URI` (falling back to `Uri.parse`) and blocks 30+ tracker/ad domains (`AD_TRACKER_DOMAINS`), `/pagead/`, `/api/stats/ads`, `/ptracking`, `/get_midroll_info`, `/pcs/activeview`, `/error_204`, `/youtubei/v1/log_event`, `/youtubei/v1/player/ad_break` (JSON `{}` stub), ad-tagged `/generate_204`, `/api/stats/atr`, `/api/stats/qoe`, and `.googlevideo.com/videoplayback` ad flags (`oad=`, `adformat=`, `ad_type=`, `ad_flags=`, `ctier=l`).
  2. **`document_start` Scriptlets (`WebViewCompat.addDocumentStartJavaScript`):** Prunes `adPlacements`, `playerAds`, `adSlots`, `adBreakHeartbeatParams`, `adBreakParams`, `adInfo`, and nested `embedded_player_response` strings across `ytcfg`, `ytInitialPlayerResponse`, `JSON.parse`, `window.fetch`, `Response.prototype.json`/`.text`, and `XMLHttpRequest`. Event-driven `MutationObserver` (attached to `document` immediately so it catches `document.documentElement` creation before first paint) + `<video>` listeners mute `.ad-showing` frames and scrub ad duration at `16x` speed without an `80 ms` polling interval, recovering via `window.__lowkeyRampVolume` (32 ms, guarded by `__lowkeyRamping`).
  3. **Cosmetic & Embed Chrome Masking (`buildEmbedChromeMaskScript`):** Injects `#lowkey-chrome-hide` at `document_start` hiding both desktop embed controls (`.ytp-chrome-top`, `.ytp-chrome-bottom`, `.ytp-youtube-button`, `.ytp-spinner`, etc.) and YouTube's mobile-width overlay (`#player-controls`, `#player-control-overlay`, `#player-controls-a11y-toggle`, `#global-loader`, `#bottom-sheet-wrapper`, `.ytm-custom-control`).
  4. **Privacy Cookie Isolation:** Uses `www.youtube-nocookie.com` embeds when `blockThirdPartyCookies` is active and disables WebView third-party cookies via `CookieManager`.
  5. **SponsorBlock Integration (`SponsorBlockRepository.kt`):** Queries `https://sponsor.ajay.app/api/skipSegments/{sha256_4hex}?categories=["music_offtopic","sponsor","selfpromo","intro"]` with `2.5 s` timeout and 30-min TTL cache; merges adjacent segments and jumps playhead in JS `timeupdate`/`report()` with a smooth `30 ms` volume dip.
- **Codec Guard (`buildCodecPreferenceScript`):** Blocks `vp9/vp8/av01/av1` on emulators (forcing stable H.264) and blocks heavy `av01`/`av1` software decode (`libdav1d`) in Audio-Only mode on real phones.

### 3.3 Search, Playlists, State Persistence & Onboarding (`SpotubeRepository.kt`, `LowkeyPreferences.kt`, `MusicModels.kt`)
- **Single-Song & Restriction-Free Guarantee:**
  - `SpotubeRepository.isSingleMusicTrackVideo` enforces `45..600` seconds and filters compilation/jukebox/nonstop titles via regex.
  - `searchYouTubeEmbeddable(..., embeddableOnly = true)` checks YouTube embed `previewPlayabilityStatus.playableInEmbed` (`embedCache` up to 1500 entries) so auto-playlists skip owner-blocked videos cleanly. Runtime failures inside a multi-track queue trigger `onYouTubeEmbedRestricted()` -> cache mark -> automatic advance to next playable song.
- **First-Time Onboarding Tutorial:**
  - `AppTutorialCatalog.steps` defines 6 steps (`HOME`, `SEARCH`, `LIBRARY`, `LOCAL`, `PLAYER`, `SETTINGS`), persisted via `LowkeyPreferences.tutorialCompleted`.
  - Shows automatically on initial launch (`showAppTutorial = !prefs.tutorialCompleted`), queues `showProfileDialog` only after tutorial dismisses/completes, previews each `MainTab` behind `LowkeyTutorialOverlay`, and exposes `Skip`, `Explore Now`, clickable dots, `Back`, `Next`/`Start Exploring`, plus Settings `App Guide` / `Replay Tutorial`.
- **In-App GitHub Updater (`GitHubUpdateChecker.kt`, `MainActivity.kt`):**
  - Polls GitHub Releases API + `main` branch (`android/app/build.gradle.kts` & `src/config.js`), downloads release `.apk` (preferring non-debug-named `.apk` assets or falling back cleanly), requests `REQUEST_INSTALL_PACKAGES` if missing and auto-resumes install inside `MainActivity.onResume()`, and launches Android package installer via `FileProvider`.

### 3.4 Web PWA, Python Server & Isolated Desktop Build (`src/`, `server.py`, `pc-server/`)
- **Static Web & GitHub Pages Fallback:** Modular ES helpers (`src/config.js`, `src/providers.js`, `src/utils.js`) synced via `bump_version.py`. When hosted statically (detected via `hasLocalPythonBackend`), `app.js` / `providers.js` uses CORS-friendly Piped YouTube search mirrors automatically.
- **Python Backend (`server.py`):** Multi-threaded `ThreadingHTTPServer`, SQLite (`lowkey_taste.db`) for profile, region, styles, era, and search taste classification (`GENRE_RULES`, `MOOD_RULES`), plus cached YouTube embed validation (`YT_EMBED_CACHE`).
- **PC Isolation (`pc-server/`):** `run_pc_server.py` sets `LOWKEY_DB_PATH` to OS user app data (`%LOCALAPPDATA%\LowkeyPCServer\lowkey_taste.db` on Windows) so desktop sessions never collide with repo or Android data, supports `--lan` for optional phone sync, and `build_exe.py` packages `pc-server/dist/Lowkey.exe` via PyInstaller.

### 3.5 Zero-Server Stage 1–3 Taste Engine & Editable Queue (`OnDeviceTasteEngine.kt`, `MusicModels.kt`, `LowkeyVisualComponents.kt`)
- **Stage 1 Serverless Candidate Retrieval (`SpotubeRepository.kt`):**
  - **Innertube `RD` Radio (`fetchYouTubeRadioCandidates`):** Calls unauthenticated `POST https://www.youtube.com/youtubei/v1/next` (extracting and caching `INNERTUBE_API_KEY`, falling back to `watch?list=RD` `ytInitialData`), gated by single-track duration (`45..600s`) and concurrency-bounded (`Semaphore(6)`) `youtube-nocookie.com` embeddability checks.
  - **Deezer Related Artists (`fetchRelatedArtistNames`) + Label Seed Resolution (`resolveArtistForVideoSeed`):** Queries unauthenticated `api.deezer.com/search/artist` (`limit=3`) and `/artist/{id}/related`; resolves primary artists on label uploads (`Sony Music India`, `T-Series`, `Zee Music`, `VEVO`) via iTunes catalog lookup.
  - **Theme Scoping (`openAndPlayMix`):** Personalized mixes (`SEARCH_MIX_ID`, `pc-*`) draw Stage 1 seeds from global `lastCompletedYouTubeId` + `pickTopSeedArtists`; regional/custom mixes derive seeds strictly from their own theme query results so unrelated history never hijacks genre playlists.
- **Stage 2 & Stage 3 On-Device Personalization (`OnDeviceTasteEngine.kt`):**
  - Persists capped LRU signals (`200` `TrackSignal`, `80` `ArtistAffinity`, `40` `recentPlayMs`) in `LowkeyPreferences` (`taste_engine_snapshot`).
  - Tracks delta-accumulated listening dwell (`<= 2.5s` forward ticks in `LowkeyViewModel` so scrub-to-end skips cannot fake completion): `SAVED` (`+3.5`), `REPLAYED` (`+3.0`), `COMPLETED >=75%` (`+2.5`), `PARTIAL` (`+0.5`), and `EARLY_SKIP <20s` (`-2.5`) with 14-day half-life decay, `GreetingMode` affinity, `2h`/`24h` replay cooldowns, `48h` skip suppression, `minArtistGap = 3`, `70/20/10` Comfort/Discovery/Region slot interleaving, and `adaptQueueOnRepeatedSkip`.
- **Rearrangeable & Editable Play Queue (`QueueOperations`, `WebExpandedPlayerOverlay`):**
  - `QueueOperations` keeps `currentQueueIndex` synced across `moveItem` and `removeItem` and builds duplicate-safe `stableQueueKeys`.
  - Pure-audio queues call `MediaController.moveMediaItem` / `removeMediaItem` / `replaceMediaItems` to keep OS notification and ExoPlayer timelines identical.

---

## 4. Known Edge Cases & Debugging Lessons ("Never Re-Introduce")

1. **Chromium `AudioFocusDelegate` vs. App Listener Conflict:** Never keep two active `OnAudioFocusChangeListener` instances for `com.lowkey.music` when WebView plays audio. Chromium internally requests `AUDIOFOCUS_GAIN` on `<video>` start; if `AudioFocusCoordinator` holds an active `AudioFocusRequest` for YouTube, Android dispatches `AUDIOFOCUS_LOSS (-1)` back to our app and pauses the WebView immediately. Always set `ExoPlayer(..., handleAudioFocus = false)` and call `AudioFocusCoordinator.abandonInternal()` on entering YouTube mode.
2. **Never Use `AudioContext.createMediaElementSource()` on YouTube `<video>` Without Header Proxy:** YouTube MSE streams serve from `*.googlevideo.com` without permissive page CORS; tapping `<video>` with Web Audio taints the node and outputs total silence. Use smooth `video.volume` + `mp.setVolume()` stepped envelopes (`__lowkeyRampVolume`) for embeds, and ExoPlayer/native `smoothRampExoVolume` for open audio.
3. **`document.documentElement` Is `null` at `document_start`:** Always wrap `WebViewCompat.addDocumentStartJavaScript` style/observer installers with a fallback `MutationObserver(document, { childList: true, subtree: true })` + `DOMContentLoaded` listener; inspecting only `document.head || document.documentElement` returns early before `<html>` parses and causes brief chrome flashes.
4. **Hide Both Desktop & Mobile YouTube Embed Overlays:** Mobile-width WebViews (`~411dp`) render YouTube controls outside `.html5-video-player` inside `#player-controls`, `#player-control-overlay`, `#global-loader`, and `#bottom-sheet-wrapper`. Always keep these in `EMBED_CHROME_HIDE_CSS`.
5. **Media3 `1.5.1` Preload Status API:** In Media3 `1.5.1`, use `DefaultPreloadManager.Status(DefaultPreloadManager.Status.STAGE_LOADED_FOR_DURATION_MS, ms)` (the static helper `PreloadStatus.specifiedRangeLoaded` does not exist until newer Media3 versions). Also call `delegate.stop(); delegate.clearMediaItems()` *before* `preloadManager.reset()`.
6. **Compose `BackHandler` Precedence:** The *last* active `BackHandler` in composition wins. Always keep `BackHandler(enabled = state.showAppTutorial)` after `BackHandler(enabled = state.isPlayerExpanded)`.
7. **Windows Sandbox & Tooling Notes:** Standard sandbox blocks Gradle `.gradle/wrapper` `.lck` file locking and ADB TCP port `5037`; run Gradle/ADB/git-worktree commands with appropriate elevation, keep `JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"`, and note Android 17 emulator runs reliably with `-gpu host -feature -Vulkan`. Note also that AGP `8.7.3` `Lint` (`JavaVersion.parse`) throws on 4-part OpenJDK 25 strings (`25.0.4.1`) locally unless running under JDK 17/21 (CI uses Temurin 17).
8. **Compose `LazyColumn` Drag-to-Reorder Coordinate Drift & Scroll Jump:** Tracking child `change.position.y` while `graphicsLayer { translationY = dragOffsetY }` moves the dragged row causes a 1-frame oscillation feedback loop, and swapping item `0` shifts `LazyColumn`'s default scroll anchor off-screen. Read pointer Y in fixed screen coordinates via `handleCoords.localToRoot(pos).y`, intercept on `PointerEventPass.Initial` so `LazyColumn` scroll does not steal drags starting on the `=` handle, and pin `scrollToItem(firstIdx, firstOffset)` when the first visible row swaps.
9. **Non-Latin Credits & Label Titles:** YouTube Indian/label uploads follow `"Song - Movie | Actors | Composer | Singer | 4K"` rather than `"Artist - Title"`. Check for pipe separators before splitting on ` - `, use `\p{L}\p{M}\p{N}\s` in normalization regexes so Devanagari vowel marks and Hangul/non-ASCII scripts are never stripped, and prefer `resolveArtistForVideoSeed` over raw label channels when seeding related-artist lookups.

---

## 5. Future Updates Roadmap

### Shipped in `v1.3.5` / `v1.4.0` (Completed Above)
- Dual-Deck End-of-Track Muted Buffer Pre-Cueing (`window.__lowkeyPreCueShadow`) + SponsorBlock shadow deck pre-push + `Pre-warm HIT`/`MISS` telemetry.
- Hybrid `"Prefer Open-Audio Gapless Engine"` toggle in **Settings → Region & Audio Preferences** + `SpotubeRepository` open-audio cross-matching (`Audius` / `Archive` / `Local` / `Offline`, strictly rejecting `30s preview`).

### Backlog (`v1.5.0+` Ideas)
- **Built-in Equalizer & Dynamics (`DynamicsProcessing` / `Equalizer`):** Attach to `ExoPlayer.audioSessionId` (API 28+) for bass boost and 5-band presets on Open Audio & Local playback.
- **Sleep Timer:** Countdown timer in the expanded player fading volume out over 3 seconds via `smoothRampExoVolume` / `__lowkeyRampVolume` before pausing playback cleanly.
- **Backup & Restore:** Export/import `saved_playlists`, `recent_searches`, `profile_name`, and `hidden_playlist_names` as a portable `.lowkey.json` file.
- **Lyrics Sheet:** Lightweight open lyrics lookup panel inside `WebExpandedPlayerOverlay`.

---

## 6. Release Checklist for Future Updates

Before cutting any new version `vX.Y.Z`:
1. **Version Sync:**
   - Bump `versionCode` (+1) and `versionName = "X.Y.Z"` in `android/app/build.gradle.kts` (APK filename automatically updates to `lowkey-vX.Y.Z.apk`).
   - If Web assets changed, run `python bump_version.py vNNN` and verify `python bump_version.py --check`.
2. **Automated Tests & Signing Verification:**
   - `python -m unittest discover -s tests -v`
   - `node --test tests/test_web_modules.mjs`
   - `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon`
   - `apksigner verify --print-certs android\app\build\outputs\apk\debug\lowkey-vX.Y.Z.apk` (confirm SHA-256 `122edcb6433ef34e56167a4ea982e3c21e6d9aeec0c3de8edc3a00d27836620e`).
3. **Live Emulator Verification:**
   - Install `lowkey-vX.Y.Z.apk` on `LowkeyPhone` (`emulator-5554`), verify playback logs (`LowkeyYT` / `AudioFocus`), visual screenshots via UI inspection, and empty `adb logcat -d -b crash`.
4. **Repository Artifacts & Docs:**
   - Update `README.md` latest download link/features AND append release entry + technical details to `ENGINEERING_LOG.md`.
5. **Commit, Tag & Publish:**
   - Commit as `Harshit Prakash Srivastava <harshit.prakash.srivastava@gmail.com>`.
   - `git tag -a vX.Y.Z -m "Lowkey vX.Y.Z (Build N)"`
   - `git push origin main` and `git push origin vX.Y.Z` (CI runs all checks and publishes the GitHub Release attaching `lowkey-vX.Y.Z.apk`).
