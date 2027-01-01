package com.lowkey.music.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.webkit.WebView
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.lowkey.music.adblock.LowkeyShieldEngine
import com.lowkey.music.adblock.ShieldConfig
import coil.Coil
import com.lowkey.music.data.ApkInstallOutcome
import com.lowkey.music.data.AppStorageCleaner
import com.lowkey.music.data.CacheUsageSummary
import com.lowkey.music.data.CandidateBucket
import com.lowkey.music.data.GitHubUpdateChecker
import com.lowkey.music.data.GitHubUpdateInfo
import com.lowkey.music.data.ListenEventKind
import com.lowkey.music.data.PlaylistBackupCodec
import com.lowkey.music.data.LowkeyPreferences
import com.lowkey.music.data.OnDeviceTasteEngine
import com.lowkey.music.data.SongSeedInfo
import com.lowkey.music.data.SponsorBlockRepository
import com.lowkey.music.data.SpotubeRepository
import com.lowkey.music.data.TasteCandidate
import com.lowkey.music.data.TasteSnapshot
import com.lowkey.music.model.AppTutorialCatalog
import com.lowkey.music.model.LowkeyRepeatMode
import com.lowkey.music.model.EraStyle
import com.lowkey.music.model.GreetingSchedule
import com.lowkey.music.model.GreetingSlot
import com.lowkey.music.model.LocalMusicFolder
import com.lowkey.music.model.PlaybackSnapshot
import com.lowkey.music.model.PlaylistCustomization
import com.lowkey.music.model.PlaylistMix
import com.lowkey.music.model.PlaylistSourceMode
import com.lowkey.music.model.QueueOperations
import com.lowkey.music.model.RegionCatalog
import com.lowkey.music.model.RegionPreset
import com.lowkey.music.model.SavedPlaylist
import com.lowkey.music.model.SearchFilterCatalog
import com.lowkey.music.model.SearchPlatformFilterOption
import com.lowkey.music.model.SearchPlatformId
import com.lowkey.music.model.SearchTasteCatalog
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.TutorialDestination
import com.lowkey.music.model.UnifiedPlaybackSnapshot
import com.lowkey.music.model.UnifiedSearchEntry
import com.lowkey.music.model.YouTubeItem
import com.lowkey.music.playback.AudioSoundProfile
import com.lowkey.music.playback.LowkeyAudioEffects
import com.lowkey.music.playback.MediaCacheProvider
import com.lowkey.music.playback.PlaybackService
import com.lowkey.music.ui.theme.lowkeyThemeOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class MainTab(val label: String) {
    HOME("Home"),
    SEARCH("Search"),
    LIBRARY("Library"),
    LOCAL("Local"),
    SETTINGS("Settings")
}

data class LowkeyUiState(
    val activeTab: MainTab = MainTab.HOME,
    val selectedLocation: RegionPreset = RegionCatalog.byId("IN"),
    val profileName: String = "",
    val showProfileDialog: Boolean = false,
    val showSecurityUpgradeNotice: Boolean = false,
    val showAppTutorial: Boolean = false,
    val tutorialStepIndex: Int = 0,
    val greetingSlot: GreetingSlot = GreetingSchedule.resolve(),
    val selectedStyles: List<String> = RegionCatalog.byId("IN").defaultStyles,
    val selectedEra: EraStyle = EraStyle.TWO_THOUSANDS,
    val usePcServer: Boolean = false,
    val pcServerConnected: Boolean? = null,
    val serverBaseUrl: String = "http://10.0.2.2:8000",
    val pcServerMixes: List<PlaylistMix> = emptyList(),
    val recommendedMixes: List<PlaylistMix> = emptyList(),
    val regionalMoodMixes: List<PlaylistMix> = emptyList(),
    val activePlaylistName: String = "",
    val activePlaylistTracks: List<UnifiedSearchEntry> = emptyList(),
    val activeDetailMix: PlaylistMix? = null,
    val playlistCustomizations: Map<String, PlaylistCustomization> = emptyMap(),
    val playlistAddSearchQuery: String = "",
    val playlistAddSearchResults: List<UnifiedSearchEntry> = emptyList(),
    val playlistAddSearching: Boolean = false,
    val playlistCollages: Map<String, List<String>> = emptyMap(),
    val loadingPlaylist: Boolean = false,
    val searchQuery: String = "",
    val selectedSearchPlatform: String = "all",
    val spotubeSearchResults: List<TrackItem> = emptyList(),
    val youtubeSearchResults: List<YouTubeItem> = emptyList(),
    val unifiedSearchResults: List<UnifiedSearchEntry> = emptyList(),
    val searching: Boolean = false,
    val offlineTracks: List<TrackItem> = emptyList(),
    val downloadingIds: Set<String> = emptySet(),
    val localTracks: List<TrackItem> = emptyList(),
    val localFolders: List<LocalMusicFolder> = emptyList(),
    val scanningFolders: Boolean = false,
    val directStreams: List<TrackItem> = emptyList(),
    val savedPlaylists: List<SavedPlaylist> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val appearanceThemeId: String = "dark",
    val blockKnownTrackers: Boolean = true,
    val shieldConfig: ShieldConfig = ShieldConfig(),
    val blockedTrackerCount: Int = 0,
    val enabledPlatformIds: Set<String> = SearchPlatformId.defaultIds,
    val restrictionFreeOnly: Boolean = true,
    val hiddenPlaylistNames: Set<String> = emptySet(),
    val deleteReadyMixId: String? = null,
    val queue: List<UnifiedSearchEntry> = emptyList(),
    val currentQueueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.85f,
    val audioSoundProfile: AudioSoundProfile = AudioSoundProfile.BALANCED,
    val audioAntiDistortion: Boolean = true,
    val audioDataSaver: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: LowkeyRepeatMode = LowkeyRepeatMode.OFF,
    val activeYouTubeVideo: YouTubeItem? = null,
    val youtubeIsPlaying: Boolean = false,
    val youtubeVideoEnabled: Boolean = false,
    val preferOpenAudioGapless: Boolean = false,
    val shouldPreCueShadow: Boolean = false,
    val youtubePositionMs: Long = 0L,
    val youtubeDurationMs: Long = 0L,
    val activeBrowserVideo: YouTubeItem? = null,
    val isPlayerExpanded: Boolean = false,
    val controllerConnected: Boolean = false,
    val appVersionName: String = "1.2.0",
    val appVersionCode: Int = 4,
    val checkingForUpdate: Boolean = false,
    val updateDownloadProgress: Float? = null,
    val downloadedUpdateApkPath: String? = null,
    val needsInstallPermission: Boolean = false,
    val autoUpdateRemindersEnabled: Boolean = true,
    val showUpdateReminderDialog: Boolean = false,
    val githubUpdateInfo: GitHubUpdateInfo? = null,
    val githubUpdateError: String? = null,
    val cacheUsageSummary: CacheUsageSummary? = null,
    val isClearingCache: Boolean = false,
    val statusMessage: String? = null
) {
    val currentEntry: UnifiedSearchEntry?
        get() = queue.getOrNull(currentQueueIndex)
    val currentTrack: TrackItem?
        get() = (currentEntry as? UnifiedSearchEntry.Audio)?.track
    val isMixedMediaQueue: Boolean
        get() = queue.any { it is UnifiedSearchEntry.Video }
    val displayProfileName: String
        get() = profileName.ifBlank { GreetingSchedule.DEFAULT_PROFILE_NAME }
    val isYouTubeActive: Boolean
        get() = activeYouTubeVideo != null
    val hasActivePlayer: Boolean
        get() = activeYouTubeVideo != null || currentTrack != null
    val nextPreloadYouTubeVideo: YouTubeItem?
        get() {
            if (queue.size <= 1 || shuffleEnabled || activeYouTubeVideo == null) return null
            val idx = currentQueueIndex
            if (idx !in queue.indices) return null
            val nextEntry = queue.getOrNull((idx + 1) % queue.size) as? UnifiedSearchEntry.Video ?: return null
            val nextVideo = nextEntry.video
            if (nextVideo.videoId == activeYouTubeVideo.videoId || nextVideo.isEmbedRestricted) return null
            return nextVideo
        }
    val availableSearchPlatformOptions: List<SearchPlatformFilterOption>
        get() = SearchFilterCatalog.options.filter { opt ->
            opt.id == "all" || opt.id == "spotube" || opt.id in enabledPlatformIds
        }
    fun customizationKey(mix: PlaylistMix): String = mix.id.trim().lowercase()
    fun customizationFor(mix: PlaylistMix): PlaylistCustomization? = playlistCustomizations[customizationKey(mix)]
    fun effectiveMix(mix: PlaylistMix): PlaylistMix {
        val c = customizationFor(mix) ?: return mix
        return mix.copy(
            name = c.customName.ifBlank { mix.name },
            subtitle = c.customSubtitle.ifBlank { mix.subtitle },
            query = c.customQuery.ifBlank { mix.query },
            badge = c.customMood.ifBlank { mix.badge }.uppercase().take(20)
        )
    }
    val unifiedTitle: String
        get() = activeYouTubeVideo?.title ?: currentTrack?.title.orEmpty()
    val unifiedArtist: String
        get() = activeYouTubeVideo?.channelTitle ?: currentTrack?.artist.orEmpty()
    val unifiedArtworkUrl: String?
        get() = activeYouTubeVideo?.thumbnailUrl ?: currentTrack?.artworkUrl
    val unifiedProvider: String
        get() = if (activeYouTubeVideo != null) "YouTube" else (currentTrack?.provider ?: "Spotube")
    val unifiedIsPlaying: Boolean
        get() = if (activeYouTubeVideo != null) youtubeIsPlaying else isPlaying
    val unifiedPositionMs: Long
        get() = if (activeYouTubeVideo != null) youtubePositionMs else positionMs
    val unifiedDurationMs: Long
        get() = if (activeYouTubeVideo != null) youtubeDurationMs else durationMs

    fun collageKey(mix: PlaylistMix): String =
        "${mix.id.trim().lowercase()}|${mix.query.trim().lowercase().take(72)}"

    fun collageFor(mix: PlaylistMix): List<String> =
        playlistCollages[collageKey(mix)].orEmpty()

    fun isDownloadingId(id: String): Boolean = id in downloadingIds
}

class LowkeyViewModel(application: Application) : AndroidViewModel(application) {
    data class PlaybackProgress(
        val audioPositionMs: Long = 0L,
        val audioDurationMs: Long = 0L,
        val youtubePositionMs: Long = 0L,
        val youtubeDurationMs: Long = 0L
    )

    private val prefs = LowkeyPreferences(application)
    private val repo = SpotubeRepository(application)

    private val _uiState = MutableStateFlow(LowkeyUiState())
    val uiState: StateFlow<LowkeyUiState> = _uiState.asStateFlow()

    private val _progressState = MutableStateFlow(PlaybackProgress())
    val progressState: StateFlow<PlaybackProgress> = _progressState.asStateFlow()

    private val _youtubeJsCommands = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val youtubeJsCommands: SharedFlow<String> = _youtubeJsCommands.asSharedFlow()

    private val _browserJsCommands = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val browserJsCommands: SharedFlow<String> = _browserJsCommands.asSharedFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var restoredFromSnapshot = false
    private var searchJob: Job? = null
    private var mixLoadJob: Job? = null
    private var searchMixJob: Job? = null
    private var searchMixGeneration: Long = 0L
    private var collageWarmupJob: Job? = null
    private var sponsorLookupJob: Job? = null
    private var hybridPrematchJob: Job? = null
    private var playlistAddSearchJob: Job? = null
    private var lastUpdateCheckAttemptMs: Long = 0L
    private var lastSponsorLookupVideoId: String? = null
    private var lastAutoEndedVideoId: String? = null
    private var lastAutoEndedAtMs: Long = 0L
    private val hybridVideoOrigins = ConcurrentHashMap<String, YouTubeItem>()
    private var pendingControllerAction: ((MediaController) -> Unit)? = null
    private var recommendationRotationOffset: Int = 0
    private var lastSyncedYtNotificationKey: String? = null
    private var lastSyncedYtPositionMs: Long = -1L
    private var lastSyncedYtDurationMs: Long = -1L
    private var lastPersistedUnifiedPosMs: Long = -1L
    private val blockedCounter = AtomicInteger(0)
    private val activeFolderScans = AtomicInteger(0)
    @Volatile private var lastShieldFlushMs: Long = 0L
    @Volatile private var cachedInitialSnapshot: PlaybackSnapshot? = null
    @Volatile private var cachedUnifiedSnapshot: UnifiedPlaybackSnapshot? = null
    @Volatile private var tasteSnapshot: TasteSnapshot = TasteSnapshot()
    @Volatile private var trackedEntry: UnifiedSearchEntry? = null
    @Volatile private var trackedStartWallMs: Long = 0L
    @Volatile private var trackedLastPosMs: Long = 0L
    @Volatile private var trackedAccumulatedListenMs: Long = 0L
    @Volatile private var trackedDurationMs: Long = 0L
    private var consecutiveEarlySkips: Int = 0
    private val sessionSkippedArtists = mutableSetOf<String>()
    private var lastCompletedYouTubeId: String? = null
    private val phoneTimeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshGreetingFromPhoneClock()
        }
    }
    private val youtubeControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.getStringExtra(PlaybackService.EXTRA_CONTROL_CMD)) {
                "play" -> {
                    val state = _uiState.value
                    if (state.activeBrowserVideo != null) {
                        _browserJsCommands.tryEmit("window.__lowkeyBrowserControl && window.__lowkeyBrowserControl('play');")
                    } else if (state.activeYouTubeVideo != null) {
                        _uiState.update { it.copy(youtubeIsPlaying = true) }
                        _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('play');")
                    }
                }
                "pause" -> {
                    val state = _uiState.value
                    if (state.activeBrowserVideo != null) {
                        _browserJsCommands.tryEmit("window.__lowkeyBrowserControl && window.__lowkeyBrowserControl('pause');")
                    } else if (state.activeYouTubeVideo != null) {
                        _uiState.update { it.copy(youtubeIsPlaying = false) }
                        _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('pause');")
                    }
                }
                "seek" -> {
                    val seekMs = intent.getLongExtra(PlaybackService.EXTRA_SEEK_MS, 0L)
                    seekTo(seekMs)
                }
                "volume" -> {
                    val volScaled = intent.getLongExtra(PlaybackService.EXTRA_SEEK_MS, 850L)
                    val target = (volScaled.toFloat() / 1000f).coerceIn(0f, 1f)
                    _uiState.update { it.copy(volume = target) }
                    val mapped = LowkeyAudioEffects.mapVolumeToGain(target, _uiState.value.audioAntiDistortion)
                    _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('volume', $mapped);")
                }
                "duck" -> {
                    val duckScaled = intent.getLongExtra(PlaybackService.EXTRA_SEEK_MS, 1000L)
                    val factor = (duckScaled.toFloat() / 1000f).coerceIn(0.05f, 1f)
                    _youtubeJsCommands.tryEmit("window.__lowkeySetDuckFactor && window.__lowkeySetDuckFactor($factor);")
                }
                "prev" -> skipPrevious()
                "toggle" -> togglePlayPause()
                "next" -> skipNext()
                "stop" -> if (_uiState.value.activeBrowserVideo != null) closeShieldBrowser() else closeYouTubeForeground()
            }
        }
    }

    init {
        val preset = RegionCatalog.byId(prefs.locationId)
        val savedProfile = prefs.profileName
        val shouldPromptProfile = savedProfile.isBlank() && !prefs.profilePrompted
        val shouldShowTutorial = !prefs.tutorialCompleted
        val styles = prefs.regionalStyles
        val era = prefs.eraStyle
        val regionMixes = RegionCatalog.buildRegionPlaylists(preset, styles, era)
        val savedShield = prefs.loadShieldConfig()
        val usePc = prefs.usePcServer
        val (installedVersionName, installedVersionCode) = readInstalledPackageVersion()

        _uiState.update {
            it.copy(
                selectedLocation = preset,
                profileName = savedProfile,
                showProfileDialog = shouldPromptProfile,
                showSecurityUpgradeNotice = true,
                showAppTutorial = shouldShowTutorial,
                tutorialStepIndex = 0,
                greetingSlot = GreetingSchedule.resolve(),
                selectedStyles = styles,
                selectedEra = era,
                usePcServer = usePc,
                serverBaseUrl = prefs.serverBaseUrl,
                recommendedMixes = regionMixes.take(4),
                regionalMoodMixes = regionMixes,
                appearanceThemeId = prefs.appearanceThemeId,
                blockKnownTrackers = savedShield.shieldsEnabled,
                shieldConfig = savedShield,
                enabledPlatformIds = prefs.enabledPlatformIds,
                restrictionFreeOnly = prefs.restrictionFreeOnly,
                youtubeVideoEnabled = false,
                preferOpenAudioGapless = prefs.preferOpenAudioGapless,
                autoUpdateRemindersEnabled = prefs.autoUpdateRemindersEnabled,
                volume = prefs.volume,
                audioSoundProfile = AudioSoundProfile.fromId(prefs.audioSoundProfileId),
                audioAntiDistortion = prefs.audioAntiDistortion,
                audioDataSaver = prefs.audioDataSaver,
                appVersionName = installedVersionName,
                appVersionCode = installedVersionCode,
                activePlaylistName = regionMixes.firstOrNull()?.name.orEmpty()
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val rawOffline = prefs.loadOfflineTracks()
            val savedOffline = rawOffline.filter { track ->
                val uriStr = track.streamUrl.trim()
                if (uriStr.startsWith("file://")) {
                    val path = runCatching { Uri.parse(uriStr).path }.getOrNull()
                    !path.isNullOrBlank() && File(path).exists()
                } else {
                    true
                }
            }
            if (savedOffline.size != rawOffline.size) {
                prefs.saveOfflineTracks(savedOffline)
            }
            val savedLocal = prefs.loadLocalTracks()
            val savedFolders = prefs.loadLocalFolders()
            val savedPlaylists = prefs.loadSavedPlaylists()
            val savedCustomizations = prefs.loadPlaylistCustomizations()
            val savedCollages = prefs.loadPlaylistCollages()
            val savedUnified = prefs.loadUnifiedPlaybackSnapshot()
            val savedSnapshot = prefs.loadPlaybackSnapshot()
            val savedHidden = prefs.hiddenPlaylistNames
            val recentSearches = prefs.recentSearches
            tasteSnapshot = prefs.loadTasteSnapshot()
            cachedInitialSnapshot = savedSnapshot
            cachedUnifiedSnapshot = savedUnified
            val filteredRegionMixes = regionMixes.filterNot { it.name.lowercase() in savedHidden }
            val withSearchMix = buildRecommendedMixesList(
                regionalMixes = filteredRegionMixes,
                recentSearches = recentSearches,
                preset = preset,
                hiddenNames = savedHidden
            )

            val cleanedUnifiedEntries = if (savedUnified != null && savedUnified.entries.isNotEmpty()) {
                savedUnified.entries.filterNot { entry ->
                    entry is UnifiedSearchEntry.Audio && (
                        entry.track.providerId.equals("catalog", ignoreCase = true) ||
                            entry.track.providerId.equals("podcasts", ignoreCase = true) ||
                            entry.track.isPreviewOnly
                        )
                }
            } else {
                emptyList()
            }
            val restoredFromUnified = cleanedUnifiedEntries.isNotEmpty()
            val restoredUnified = savedUnified?.takeIf { restoredFromUnified }
            val remappedUnifiedIndex = if (restoredUnified != null) {
                val origActive = restoredUnified.entries.getOrNull(restoredUnified.currentIndex)
                val exactMatch = origActive?.let { orig -> cleanedUnifiedEntries.indexOfFirst { it.keyId == orig.keyId } } ?: -1
                if (exactMatch >= 0) exactMatch else restoredUnified.currentIndex.coerceIn(0, cleanedUnifiedEntries.lastIndex)
            } else -1
            val restoredActiveEntry = if (restoredUnified != null) {
                cleanedUnifiedEntries.getOrNull(remappedUnifiedIndex)
            } else null

            _uiState.update { state ->
                val shouldRestore = state.queue.isEmpty() && restoredUnified != null
                val restoredEntries = if (shouldRestore) cleanedUnifiedEntries else state.queue
                val activeIndex = if (shouldRestore) remappedUnifiedIndex else state.currentQueueIndex
                val activeName = if (shouldRestore && restoredUnified.playlistName.isNotBlank()) {
                    restoredUnified.playlistName
                } else {
                    filteredRegionMixes.firstOrNull()?.name.orEmpty()
                }
                val restoredYt = if (shouldRestore && restoredActiveEntry is UnifiedSearchEntry.Video) {
                    restoredActiveEntry.video
                } else {
                    state.activeYouTubeVideo
                }
                val restoredPlaylistRows = if (shouldRestore && state.activePlaylistTracks.isEmpty() && restoredUnified.playlistName.isNotBlank()) {
                    cleanedUnifiedEntries
                } else {
                    state.activePlaylistTracks
                }
                state.copy(
                    recommendedMixes = withSearchMix,
                    regionalMoodMixes = filteredRegionMixes,
                    offlineTracks = savedOffline,
                    localTracks = savedLocal,
                    localFolders = savedFolders,
                    savedPlaylists = savedPlaylists,
                    playlistCustomizations = savedCustomizations,
                    playlistCollages = savedCollages,
                    recentSearches = recentSearches,
                    hiddenPlaylistNames = savedHidden,
                    activePlaylistName = activeName,
                    activePlaylistTracks = restoredPlaylistRows,
                    queue = restoredEntries,
                    currentQueueIndex = activeIndex,
                    activeYouTubeVideo = restoredYt,
                    youtubeIsPlaying = if (shouldRestore && restoredYt != null) false else state.youtubeIsPlaying,
                    shuffleEnabled = if (shouldRestore) restoredUnified.shuffleEnabled else state.shuffleEnabled,
                    repeatMode = if (shouldRestore) restoredUnified.repeatMode else state.repeatMode
                )
            }
            if (restoredUnified != null) {
                val pos = restoredUnified.positionMs
                if (restoredActiveEntry is UnifiedSearchEntry.Video) {
                    _progressState.update { it.copy(youtubePositionMs = pos) }
                } else {
                    _progressState.update { it.copy(audioPositionMs = pos) }
                }
            } else if (savedSnapshot != null) {
                _progressState.update { it.copy(audioPositionMs = savedSnapshot.positionMs) }
            }
            warmUpMixCollages()
        }

        startPlaybackConnection()
        runStartupStorageMaintenance()
        if (usePc) {
            fetchPcServerMixes(announce = false)
        }
        checkGitHubUpdates(userInitiated = false)
        startAutoUpdateReminderTicker()
        startProgressTicker()
        registerPhoneTimeReceiver()
    }

    @OptIn(UnstableApi::class)
    private fun startPlaybackConnection() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { MediaCacheProvider.getCache(getApplication()) }
            }
            connectToPlaybackService()
        }
    }

    private fun registerPhoneTimeReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(
            getApplication(),
            phoneTimeReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            getApplication(),
            youtubeControlReceiver,
            IntentFilter(PlaybackService.ACTION_YOUTUBE_REMOTE_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    fun refreshGreetingFromPhoneClock() {
        val latest = GreetingSchedule.resolve()
        if (_uiState.value.greetingSlot != latest) {
            _uiState.update { it.copy(greetingSlot = latest) }
        }
    }

    fun saveProfileName(rawName: String): Boolean {
        val clean = rawName.replace(Regex("\\s+"), " ").trim().take(32)
        if (clean.isBlank()) return false
        prefs.profileName = clean
        prefs.profilePrompted = true
        _uiState.update {
            it.copy(
                profileName = clean,
                showProfileDialog = false,
                greetingSlot = GreetingSchedule.resolve(),
                statusMessage = "Profile updated — welcome, $clean!"
            )
        }
        return true
    }

    fun openProfilePrompt() {
        _uiState.update { it.copy(showProfileDialog = true) }
    }

    fun dismissProfilePrompt() {
        prefs.profilePrompted = true
        _uiState.update { it.copy(showProfileDialog = false) }
    }

    private var appWasStopped = false

    fun onAppStopped(isChangingConfigurations: Boolean) {
        if (!isChangingConfigurations) {
            appWasStopped = true
        }
    }

    fun onAppStarted() {
        if (appWasStopped) {
            appWasStopped = false
            _uiState.update { it.copy(showSecurityUpgradeNotice = true) }
        }
    }

    fun dismissSecurityUpgradeNotice() {
        _uiState.update { it.copy(showSecurityUpgradeNotice = false) }
    }

    private fun previewTabForTutorialStep(stepIndex: Int): MainTab {
        val step = AppTutorialCatalog.steps.getOrNull(stepIndex) ?: return MainTab.HOME
        return when (step.destination) {
            TutorialDestination.HOME -> MainTab.HOME
            TutorialDestination.SEARCH -> MainTab.SEARCH
            TutorialDestination.LIBRARY -> MainTab.LIBRARY
            TutorialDestination.LOCAL -> MainTab.LOCAL
            TutorialDestination.PLAYER -> MainTab.HOME
            TutorialDestination.SETTINGS -> MainTab.SETTINGS
        }
    }

    fun openAppTutorial(startStep: Int = 0) {
        val maxIdx = AppTutorialCatalog.steps.lastIndex.coerceAtLeast(0)
        val safeIdx = startStep.coerceIn(0, maxIdx)
        _uiState.update {
            it.copy(
                showAppTutorial = true,
                tutorialStepIndex = safeIdx,
                activeTab = previewTabForTutorialStep(safeIdx)
            )
        }
    }

    fun selectTutorialStep(stepIndex: Int) {
        val maxIdx = AppTutorialCatalog.steps.lastIndex.coerceAtLeast(0)
        val safeIdx = stepIndex.coerceIn(0, maxIdx)
        _uiState.update {
            it.copy(
                tutorialStepIndex = safeIdx,
                activeTab = previewTabForTutorialStep(safeIdx)
            )
        }
    }

    fun nextTutorialStep() {
        val cur = _uiState.value.tutorialStepIndex
        val lastIdx = AppTutorialCatalog.steps.lastIndex
        if (cur < lastIdx) {
            selectTutorialStep(cur + 1)
        } else {
            completeAppTutorial()
        }
    }

    fun prevTutorialStep() {
        val cur = _uiState.value.tutorialStepIndex
        if (cur > 0) {
            selectTutorialStep(cur - 1)
        }
    }

    fun skipAppTutorial() {
        prefs.tutorialCompleted = true
        _uiState.update {
            it.copy(
                showAppTutorial = false,
                tutorialStepIndex = 0,
                activeTab = MainTab.HOME
            )
        }
    }

    fun completeAppTutorial() {
        prefs.tutorialCompleted = true
        _uiState.update {
            it.copy(
                showAppTutorial = false,
                tutorialStepIndex = 0,
                activeTab = MainTab.HOME,
                statusMessage = "You're all set — enjoy exploring Lowkey!"
            )
        }
    }

    private fun connectToPlaybackService() {
        val ctx = getApplication<Application>()
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(ctx, token).buildAsync().apply {
            addListener({
                val controller = runCatching { get() }.getOrNull() ?: return@addListener
                mediaController = controller
                controller.volume = _uiState.value.volume
                syncAudioSettingsToService()
                controller.addListener(controllerListener)

                if (controller.mediaItemCount > 0) {
                    syncStateFromController(controller)
                } else if (!restoredFromSnapshot) {
                    restoredFromSnapshot = true
                    restoreSavedPlaybackSnapshot(controller)
                }
                _uiState.update { it.copy(controllerConnected = true) }
                pendingControllerAction?.let { pending ->
                    pendingControllerAction = null
                    pending(controller)
                }
            }, MoreExecutors.directExecutor())
        }
    }

    private fun runWithController(action: (MediaController) -> Unit) {
        val controller = mediaController
        if (controller != null) {
            action(controller)
        } else {
            pendingControllerAction = action
        }
    }

    private val controllerListener = object : Player.Listener {
        private fun isControllerMirroringYouTube(): Boolean {
            val item = mediaController?.currentMediaItem ?: return false
            return item.mediaId.startsWith("yt:") ||
                item.mediaMetadata.extras?.getBoolean(PlaybackService.EXTRA_IS_YOUTUBE, false) == true
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isControllerMirroringYouTube()) return
            if (isPlaying && (_uiState.value.activeYouTubeVideo != null || _uiState.value.activeBrowserVideo != null)) {
                _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('pause');")
                _browserJsCommands.tryEmit("window.__lowkeyBrowserControl && window.__lowkeyBrowserControl('pause');")
                syncYouTubeForegroundService(video = null, playing = false)
                _uiState.update {
                    it.copy(
                        activeYouTubeVideo = null,
                        activeBrowserVideo = null,
                        youtubeIsPlaying = false,
                        isPlayerExpanded = false
                    )
                }
            }
            mediaController?.let { syncStateFromController(it) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (isControllerMirroringYouTube()) return
            if (!_uiState.value.isMixedMediaQueue) {
                when (reason) {
                    Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> flushOutgoingTrackedEntry(isNaturalEnd = true)
                    Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> flushOutgoingTrackedEntry(isNaturalEnd = false)
                    else -> Unit
                }
                if (_uiState.value.youtubeVideoEnabled &&
                    (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
                ) {
                    prefs.youtubeVideoEnabled = false
                    _uiState.update { it.copy(youtubeVideoEnabled = false) }
                    _youtubeJsCommands.tryEmit("window.__lowkeySetAudioOnly && window.__lowkeySetAudioOnly(true);")
                }
            }
            mediaController?.let { syncStateFromController(it) }
            if (!_uiState.value.isMixedMediaQueue && mediaItem != null) {
                _uiState.value.currentEntry?.let { entry ->
                    if (OnDeviceTasteEngine.entryTrackId(entry) == mediaItem.mediaId && trackedEntry == null) {
                        beginTrackingEntry(entry)
                    }
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isControllerMirroringYouTube()) return
            val state = _uiState.value
            if (playbackState == Player.STATE_ENDED &&
                state.activeYouTubeVideo == null &&
                state.activeBrowserVideo == null
            ) {
                when (state.repeatMode) {
                    LowkeyRepeatMode.ALL -> {
                        val c = mediaController
                        if (state.isMixedMediaQueue || c == null || c.mediaItemCount <= 1 || c.repeatMode != Player.REPEAT_MODE_ALL) {
                            skipNext(isAutoAdvance = true)
                        }
                        return
                    }
                    LowkeyRepeatMode.ONE -> {
                        state.currentEntry?.let { recordTasteEvent(it, ListenEventKind.REPLAYED) }
                        mediaController?.let { c ->
                            c.seekTo(0L)
                            c.play()
                        }
                        return
                    }
                    LowkeyRepeatMode.OFF -> {
                        flushOutgoingTrackedEntry(isNaturalEnd = true)
                        mediaController?.let { c ->
                            c.pause()
                            c.seekTo(0L)
                        }
                        _progressState.update { it.copy(audioPositionMs = 0L) }
                        _uiState.update { it.copy(isPlaying = false, statusMessage = "Playback finished") }
                        persistUnifiedSnapshot(positionMsOverride = 0L)
                        return
                    }
                }
            }
            mediaController?.let { syncStateFromController(it) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (!isControllerMirroringYouTube() && !_uiState.value.isMixedMediaQueue) {
                _uiState.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (!isControllerMirroringYouTube()) {
                _uiState.update { it.copy(repeatMode = media3ToRepeatMode(repeatMode)) }
            }
        }
    }

    private fun LowkeyRepeatMode.toMedia3(): Int = when (this) {
        LowkeyRepeatMode.OFF -> Player.REPEAT_MODE_OFF
        LowkeyRepeatMode.ALL -> Player.REPEAT_MODE_ALL
        LowkeyRepeatMode.ONE -> Player.REPEAT_MODE_ONE
    }

    private fun media3ToRepeatMode(mode: Int): LowkeyRepeatMode = when (mode) {
        Player.REPEAT_MODE_ONE -> LowkeyRepeatMode.ONE
        Player.REPEAT_MODE_ALL -> LowkeyRepeatMode.ALL
        else -> LowkeyRepeatMode.OFF
    }

    private fun syncStateFromController(controller: MediaController) {
        val currentItem = controller.currentMediaItem
        val mirroringYouTube = currentItem?.mediaId?.startsWith("yt:") == true ||
            currentItem?.mediaMetadata?.extras?.getBoolean(PlaybackService.EXTRA_IS_YOUTUBE, false) == true
        if (mirroringYouTube) return
        val curState = _uiState.value
        val existing = curState.queue
        val count = controller.mediaItemCount
        val playlistName = controller.currentMediaItem?.mediaMetadata?.extras
            ?.getString(PlaybackService.EXTRA_PLAYLIST_NAME)
            ?: curState.activePlaylistName

        val posMs = controller.currentPosition.coerceAtLeast(0L)
        val durMs = controller.duration.takeIf { it > 0 } ?: 0L
        val playing = controller.isPlaying
        _progressState.update { it.copy(audioPositionMs = posMs, audioDurationMs = durMs) }

        val syncedRepeat = media3ToRepeatMode(controller.repeatMode)
        val singleItemStopMode = syncedRepeat == LowkeyRepeatMode.OFF &&
            existing.isNotEmpty() &&
            count == 1 &&
            curState.currentQueueIndex in existing.indices &&
            currentItem?.mediaId == OnDeviceTasteEngine.entryTrackId(existing[curState.currentQueueIndex])

        if (curState.isMixedMediaQueue || singleItemStopMode) {
            _uiState.update { state ->
                state.copy(
                    isPlaying = playing,
                    repeatMode = syncedRepeat
                )
            }
            return
        }

        val existingAudio = existing.filterIsInstance<UnifiedSearchEntry.Audio>().map { it.track }
        val queueUnchanged = count == existingAudio.size && (
            count == 0 || (
                controller.getMediaItemAt(0).mediaId == existingAudio.first().id &&
                    controller.getMediaItemAt(count - 1).mediaId == existingAudio.last().id
                )
            )
        val syncedQueue: List<UnifiedSearchEntry> = if (queueUnchanged) {
            existing
        } else {
            buildList(count) {
                for (i in 0 until count) {
                    val item = controller.getMediaItemAt(i)
                    add(
                        UnifiedSearchEntry.Audio(
                            TrackItem(
                                id = item.mediaId,
                                title = item.mediaMetadata.title?.toString() ?: "Track",
                                artist = item.mediaMetadata.artist?.toString() ?: "Spotube",
                                album = item.mediaMetadata.albumTitle?.toString() ?: "",
                                streamUrl = item.localConfiguration?.uri?.toString() ?: "",
                                artworkUrl = item.mediaMetadata.artworkUri?.toString()
                            )
                        )
                    )
                }
            }
        }
        val idx = controller.currentMediaItemIndex.takeIf { it in syncedQueue.indices } ?: -1
        _uiState.update { state ->
            state.copy(
                queue = if (syncedQueue.isNotEmpty()) syncedQueue else state.queue,
                currentQueueIndex = if (idx >= 0) idx else state.currentQueueIndex,
                activePlaylistName = playlistName,
                isPlaying = playing,
                shuffleEnabled = controller.shuffleModeEnabled,
                repeatMode = syncedRepeat
            )
        }
    }

    private fun buildUnifiedSnapshot(
        state: LowkeyUiState,
        playlistIdHint: String? = null,
        positionMsOverride: Long? = null
    ): UnifiedPlaybackSnapshot? {
        val entries = state.queue
        if (entries.isEmpty()) return null
        val cappedEntries = entries.take(50)
        val idx = state.currentQueueIndex.coerceIn(0, cappedEntries.lastIndex)
        val posMs = positionMsOverride ?: state.unifiedPositionMs.coerceAtLeast(0L)
        val playlistId = playlistIdHint ?: cachedUnifiedSnapshot?.playlistId ?: cachedInitialSnapshot?.playlistId ?: "unified"
        return UnifiedPlaybackSnapshot(
            playlistId = playlistId,
            playlistName = state.activePlaylistName.ifBlank { "Now Playing" },
            entries = cappedEntries,
            currentIndex = idx,
            positionMs = posMs,
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = state.repeatMode
        )
    }

    private fun persistUnifiedSnapshot(
        state: LowkeyUiState = _uiState.value,
        playlistIdHint: String? = null,
        positionMsOverride: Long? = null
    ) {
        val snap = buildUnifiedSnapshot(state, playlistIdHint, positionMsOverride) ?: return
        cachedUnifiedSnapshot = snap
        viewModelScope.launch(Dispatchers.IO) {
            prefs.saveUnifiedPlaybackSnapshot(snap)
        }
    }

    private fun restoreSavedPlaybackSnapshot(controller: MediaController) {
        if (_uiState.value.queue.isNotEmpty() || controller.mediaItemCount > 0) return
        viewModelScope.launch {
            val unified = cachedUnifiedSnapshot ?: withContext(Dispatchers.IO) { prefs.loadUnifiedPlaybackSnapshot() }
            if (unified != null && unified.entries.isNotEmpty()) {
                cachedUnifiedSnapshot = unified
                val activeEntry = unified.entries.getOrNull(unified.currentIndex)
                if (activeEntry is UnifiedSearchEntry.Video) {
                    _progressState.update { it.copy(youtubePositionMs = unified.positionMs) }
                } else {
                    _progressState.update { it.copy(audioPositionMs = unified.positionMs) }
                }
                _uiState.update { state ->
                    if (state.queue.isNotEmpty()) return@update state
                    state.copy(
                        activePlaylistName = unified.playlistName,
                        activePlaylistTracks = if (state.activePlaylistTracks.isEmpty()) unified.entries else state.activePlaylistTracks,
                        queue = unified.entries,
                        currentQueueIndex = unified.currentIndex,
                        activeYouTubeVideo = if (activeEntry is UnifiedSearchEntry.Video) activeEntry.video else state.activeYouTubeVideo,
                        youtubeIsPlaying = false,
                        shuffleEnabled = unified.shuffleEnabled,
                        repeatMode = unified.repeatMode
                    )
                }
                return@launch
            }
            val snapshot = cachedInitialSnapshot ?: withContext(Dispatchers.IO) { prefs.loadPlaybackSnapshot() }
            if (snapshot == null || snapshot.queue.isEmpty()) return@launch
            cachedInitialSnapshot = snapshot
            _progressState.update { it.copy(audioPositionMs = snapshot.positionMs) }
            _uiState.update {
                it.copy(
                    activePlaylistName = snapshot.playlistName,
                    queue = snapshot.queue.map { t -> UnifiedSearchEntry.Audio(t) },
                    currentQueueIndex = snapshot.currentIndex
                )
            }
        }
    }

    private fun startProgressTicker() {
        viewModelScope.launch {
            var tickCount = 0
            while (true) {
                delay(500L)
                if (++tickCount % 30 == 0) {
                    refreshGreetingFromPhoneClock()
                }
                val controller = mediaController ?: continue
                val currentItem = controller.currentMediaItem
                val mirroringYouTube = currentItem?.mediaId?.startsWith("yt:") == true ||
                    currentItem?.mediaMetadata?.extras?.getBoolean(PlaybackService.EXTRA_IS_YOUTUBE, false) == true
                if (!mirroringYouTube && (controller.isPlaying || controller.playbackState == Player.STATE_READY)) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0 } ?: 0L
                    val playing = controller.isPlaying
                    val curProg = _progressState.value
                    if (playing || kotlin.math.abs(curProg.audioPositionMs - pos) >= 350L || curProg.audioDurationMs != dur) {
                        _progressState.update { it.copy(audioPositionMs = pos, audioDurationMs = dur) }
                    }
                    if (playing) {
                        val delta = pos - trackedLastPosMs
                        if (delta in 1L..2_500L) {
                            trackedAccumulatedListenMs += delta
                        }
                        trackedLastPosMs = pos
                        if (dur > 0L) trackedDurationMs = dur
                    }
                    if (_uiState.value.isPlaying != playing) {
                        _uiState.update { it.copy(isPlaying = playing) }
                    }
                }
            }
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab, deleteReadyMixId = null) }
    }

    fun updateAppearanceTheme(themeId: String) {
        val allowed = setOf("dark", "midnight", "ember", "light", "sand", "mist")
        if (themeId !in allowed) return
        prefs.appearanceThemeId = themeId
        _uiState.update { it.copy(appearanceThemeId = themeId) }
    }

    fun toggleLightDarkTheme() {
        val order = listOf("dark", "midnight", "ember", "light", "sand", "mist")
        val currentIdx = order.indexOf(_uiState.value.appearanceThemeId)
        val next = order[(currentIdx + 1) % order.size]
        updateAppearanceTheme(next)
        val label = lowkeyThemeOptions.firstOrNull { it.id == next }?.label ?: next
        _uiState.update { it.copy(statusMessage = "Theme: $label") }
    }

    fun clearQueue() {
        searchMixJob?.cancel()
        searchMixGeneration++
        _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('pause');")
        _browserJsCommands.tryEmit("window.__lowkeyBrowserControl && window.__lowkeyBrowserControl('pause');")
        syncYouTubeForegroundService(video = null, playing = false)
        mediaController?.clearMediaItems()
        _progressState.update { PlaybackProgress() }
        cachedUnifiedSnapshot = null
        cachedInitialSnapshot = null
        viewModelScope.launch(Dispatchers.IO) {
            prefs.saveUnifiedPlaybackSnapshot(null)
        }
        _uiState.update {
            it.copy(
                queue = emptyList(),
                currentQueueIndex = -1,
                isPlaying = false,
                activeYouTubeVideo = null,
                activeBrowserVideo = null,
                youtubeIsPlaying = false,
                isPlayerExpanded = false,
                statusMessage = "Queue cleared"
            )
        }
    }

    fun toggleKnownTrackerBlocking() {
        val enabled = !_uiState.value.blockKnownTrackers
        prefs.blockKnownTrackers = enabled
        _uiState.update {
            it.copy(
                blockKnownTrackers = enabled,
                shieldConfig = it.shieldConfig.copy(shieldsEnabled = enabled),
                statusMessage = if (enabled) {
                    "Lowkey Shield ON — uBlock + Brave filters active on YouTube."
                } else {
                    "Lowkey Shield paused for this player."
                }
            )
        }
    }

    fun toggleShieldAds() {
        val next = !prefs.shieldBlockAds
        prefs.shieldBlockAds = next
        _uiState.update { it.copy(shieldConfig = it.shieldConfig.copy(blockTrackersAndAds = next)) }
    }

    fun toggleShieldYouTubeScriptlets() {
        val next = !prefs.shieldYouTubeScriptlets
        prefs.shieldYouTubeScriptlets = next
        _uiState.update { it.copy(shieldConfig = it.shieldConfig.copy(youtubeScriptletsEnabled = next)) }
    }

    fun toggleShieldCosmeticHiding() {
        val next = !prefs.shieldCosmeticHiding
        prefs.shieldCosmeticHiding = next
        _uiState.update { it.copy(shieldConfig = it.shieldConfig.copy(cosmeticFilteringEnabled = next)) }
    }

    fun toggleShieldThirdPartyCookies() {
        val next = !prefs.shieldBlockThirdPartyCookies
        prefs.shieldBlockThirdPartyCookies = next
        _uiState.update { it.copy(shieldConfig = it.shieldConfig.copy(blockThirdPartyCookies = next)) }
    }

    fun togglePreferOpenAudioGapless() {
        val next = !prefs.preferOpenAudioGapless
        prefs.preferOpenAudioGapless = next
        _uiState.update {
            it.copy(
                preferOpenAudioGapless = next,
                statusMessage = if (next) {
                    "Open-Audio Gapless Engine ON — audio-only queues prefer Media3 ExoPlayer."
                } else {
                    "Open-Audio Gapless Engine OFF — using Dual-Deck YouTube player."
                }
            )
        }
        val stateNow = _uiState.value
        if (next && !stateNow.youtubeVideoEnabled) {
            scheduleHybridPrematch(stateNow.currentQueueIndex)
        } else {
            hybridPrematchJob?.cancel()
        }
    }

    fun toggleShieldSponsorSkip() {
        val next = !prefs.shieldSkipSponsorSegments
        prefs.shieldSkipSponsorSegments = next
        _uiState.update { it.copy(shieldConfig = it.shieldConfig.copy(skipSponsorSegments = next)) }
        if (!next) {
            _youtubeJsCommands.tryEmit("window.__lowkeySetSkipSegments && window.__lowkeySetSkipSegments([]);")
        } else {
            _uiState.value.activeYouTubeVideo?.videoId?.let { vid ->
                lastSponsorLookupVideoId = null
                fetchSponsorSegmentsAsync(vid)
            }
        }
    }

    private fun fetchSponsorSegmentsAsync(videoId: String) {
        val cfg = _uiState.value.shieldConfig
        if (!cfg.shieldsEnabled || !cfg.skipSponsorSegments || videoId.isBlank()) {
            _youtubeJsCommands.tryEmit("window.__lowkeySetSkipSegments && window.__lowkeySetSkipSegments([]);")
            return
        }
        if (lastSponsorLookupVideoId == videoId) return
        lastSponsorLookupVideoId = videoId
        sponsorLookupJob?.cancel()
        sponsorLookupJob = viewModelScope.launch {
            val segments = SponsorBlockRepository.fetchSkipSegments(videoId)
            if (_uiState.value.activeYouTubeVideo?.videoId == videoId) {
                val cfgNow = _uiState.value.shieldConfig
                val jsPayload = if (cfgNow.shieldsEnabled && cfgNow.skipSponsorSegments) {
                    SponsorBlockRepository.toJsArrayString(segments)
                } else {
                    "[]"
                }
                _youtubeJsCommands.tryEmit("window.__lowkeySetSkipSegments && window.__lowkeySetSkipSegments($jsPayload);")
            }
        }
    }

    fun recordShieldBlocked() {
        val count = blockedCounter.incrementAndGet()
        val now = System.currentTimeMillis()
        if (count <= 3 || now - lastShieldFlushMs >= 250L) {
            lastShieldFlushMs = now
            _uiState.update { it.copy(blockedTrackerCount = count) }
        }
    }

    fun resetShieldBlockedCount() {
        blockedCounter.set(0)
        lastShieldFlushMs = 0L
        _uiState.update { it.copy(blockedTrackerCount = 0, statusMessage = "Shield counter reset.") }
    }

    fun createSavedPlaylist(name: String, query: String, mood: String): Boolean {
        val cleanName = name.trim().replace(Regex("\\s+"), " ").take(32)
        val cleanQuery = query.trim().take(120).ifBlank { cleanName }
        if (cleanName.isBlank()) return false
        val playlist = SavedPlaylist(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            query = cleanQuery,
            mood = mood.trim().take(32)
        )
        val updated = listOf(playlist) + _uiState.value.savedPlaylists
        viewModelScope.launch(Dispatchers.IO) {
            prefs.saveSavedPlaylists(updated)
        }
        _uiState.update {
            it.copy(savedPlaylists = updated, statusMessage = "Created “$cleanName”")
        }
        val mixForCollage = PlaylistMix(
            id = playlist.id,
            name = playlist.name,
            subtitle = playlist.mood.ifBlank { "Custom playlist" },
            query = playlist.query,
            badge = playlist.mood.ifBlank { "CUSTOM" }.uppercase()
        )
        warmUpSingleMixCollage(mixForCollage)
        return true
    }

    fun deleteSavedPlaylist(playlist: SavedPlaylist) {
        val updated = _uiState.value.savedPlaylists.filterNot { it.id == playlist.id }
        viewModelScope.launch(Dispatchers.IO) {
            prefs.saveSavedPlaylists(updated)
        }
        _uiState.update {
            it.copy(savedPlaylists = updated, statusMessage = "Removed “${playlist.name}”")
        }
    }

    fun addLocalAudio(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val added = runCatching { uris.map { repo.inspectLocalAudio(it) } }
            added.onSuccess { tracks ->
                val existing = _uiState.value.localTracks
                val updated = (tracks + existing).distinctBy { it.id }
                withContext(Dispatchers.IO) {
                    prefs.saveLocalTracks(updated)
                }
                _uiState.update {
                    it.copy(
                        localTracks = updated,
                        statusMessage = "Added ${tracks.size} local ${if (tracks.size == 1) "track" else "tracks"}"
                    )
                }
            }.onFailure { error ->
                _uiState.update { it.copy(statusMessage = "Could not read selected audio: ${error.message}") }
            }
        }
    }

    fun removeLocalAudio(track: TrackItem) {
        val updated = _uiState.value.localTracks.filterNot { it.id == track.id }
        viewModelScope.launch(Dispatchers.IO) {
            prefs.saveLocalTracks(updated)
        }
        _uiState.update { it.copy(localTracks = updated, statusMessage = "Removed “${track.title}” from Local") }
    }

    fun addLocalFolder(treeUri: Uri) {
        val uriString = treeUri.toString()
        val label = SpotubeRepository.formatFolderDisplayName(uriString)
        viewModelScope.launch {
            activeFolderScans.incrementAndGet()
            _uiState.update {
                it.copy(
                    scanningFolders = true,
                    statusMessage = "Scanning “$label” for audio files…"
                )
            }
            val scanned = try {
                repo.scanLocalFolderAudio(treeUri)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (sec: SecurityException) {
                Log.w("LowkeyVM", "Permission denied scanning local folder: $label", sec)
                _uiState.update {
                    it.copy(
                        scanningFolders = activeFolderScans.decrementAndGet() > 0,
                        statusMessage = "Permission denied for “$label”. Please pick the folder again."
                    )
                }
                return@launch
            } catch (err: Exception) {
                Log.w("LowkeyVM", "Failed to scan local folder: $label", err)
                _uiState.update {
                    it.copy(
                        scanningFolders = activeFolderScans.decrementAndGet() > 0,
                        statusMessage = "Could not scan “$label”. Try choosing a different folder."
                    )
                }
                return@launch
            }
            val folderPrefix = "folder:$uriString::"
            val newFolder = LocalMusicFolder(
                treeUri = uriString,
                displayName = label,
                trackCount = scanned.size
            )
            var foldersToSave: List<LocalMusicFolder> = emptyList()
            var tracksToSave: List<TrackItem> = emptyList()
            _uiState.update { cur ->
                val currentTracks = cur.localTracks.filterNot { it.id.startsWith(folderPrefix) }
                val updatedTracks = (scanned + currentTracks).distinctBy { it.id }
                val updatedFolders = listOf(newFolder) + cur.localFolders.filterNot { it.treeUri == uriString }
                foldersToSave = updatedFolders
                tracksToSave = updatedTracks
                cur.copy(
                    scanningFolders = activeFolderScans.decrementAndGet() > 0,
                    localFolders = updatedFolders,
                    localTracks = updatedTracks,
                    statusMessage = if (scanned.isEmpty()) {
                        "No audio files found in “$label”"
                    } else {
                        "Loaded ${scanned.size} ${if (scanned.size == 1) "song" else "songs"} from “$label”"
                    }
                )
            }
            withContext(Dispatchers.IO) {
                prefs.saveLocalFolders(foldersToSave)
                prefs.saveLocalTracks(tracksToSave)
            }
        }
    }

    fun rescanLocalFolders() {
        val foldersSnapshot = _uiState.value.localFolders
        if (foldersSnapshot.isEmpty() || _uiState.value.scanningFolders) return
        viewModelScope.launch {
            activeFolderScans.incrementAndGet()
            _uiState.update {
                it.copy(
                    scanningFolders = true,
                    statusMessage = "Rescanning ${foldersSnapshot.size} linked ${if (foldersSnapshot.size == 1) "folder" else "folders"}…"
                )
            }
            val resultsByUri = mutableMapOf<String, List<TrackItem>>()
            val revokedNames = mutableListOf<String>()
            for (folder in foldersSnapshot) {
                val uri = Uri.parse(folder.treeUri)
                try {
                    resultsByUri[folder.treeUri] = repo.scanLocalFolderAudio(uri)
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (sec: SecurityException) {
                    Log.w("LowkeyVM", "Folder permission revoked while rescanning: ${folder.displayName}", sec)
                    revokedNames.add(folder.displayName)
                } catch (err: Exception) {
                    Log.w("LowkeyVM", "Transient error rescanning folder: ${folder.displayName}", err)
                    // Keep previously loaded tracks for folders that failed transiently.
                }
            }
            var foldersToSave: List<LocalMusicFolder> = emptyList()
            var tracksToSave: List<TrackItem> = emptyList()
            var syncedCount = 0
            var syncedFolderCount = 0
            _uiState.update { cur ->
                val activeUris = cur.localFolders.map { it.treeUri }.toSet()
                val updatedPrefixes = resultsByUri.keys.filter { it in activeUris }.map { "folder:$it::" }
                val untouchedTracks = cur.localTracks.filterNot { track ->
                    updatedPrefixes.any { prefix -> track.id.startsWith(prefix) }
                }
                val newScanned = resultsByUri
                    .filterKeys { it in activeUris }
                    .values
                    .flatten()
                val updatedTracks = (newScanned + untouchedTracks).distinctBy { it.id }
                val updatedFolders = cur.localFolders.map { folder ->
                    val fresh = resultsByUri[folder.treeUri]
                    if (fresh != null) folder.copy(trackCount = fresh.size) else folder
                }
                syncedCount = newScanned.size
                syncedFolderCount = updatedFolders.size
                foldersToSave = updatedFolders
                tracksToSave = updatedTracks
                val msg = if (revokedNames.isNotEmpty()) {
                    "Re-add ${revokedNames.joinToString(", ")} to restore folder permission."
                } else {
                    "Synced $syncedCount ${if (syncedCount == 1) "song" else "songs"} across $syncedFolderCount ${if (syncedFolderCount == 1) "folder" else "folders"}"
                }
                cur.copy(
                    scanningFolders = activeFolderScans.decrementAndGet() > 0,
                    localFolders = updatedFolders,
                    localTracks = updatedTracks,
                    statusMessage = msg
                )
            }
            withContext(Dispatchers.IO) {
                prefs.saveLocalFolders(foldersToSave)
                prefs.saveLocalTracks(tracksToSave)
            }
        }
    }

    fun removeLocalFolder(folder: LocalMusicFolder) {
        val folderPrefix = "folder:${folder.treeUri}::"
        var foldersToSave: List<LocalMusicFolder> = emptyList()
        var tracksToSave: List<TrackItem> = emptyList()
        _uiState.update { cur ->
            val updatedFolders = cur.localFolders.filterNot { it.treeUri == folder.treeUri }
            val updatedTracks = cur.localTracks.filterNot { it.id.startsWith(folderPrefix) }
            foldersToSave = updatedFolders
            tracksToSave = updatedTracks
            cur.copy(
                localFolders = updatedFolders,
                localTracks = updatedTracks,
                statusMessage = "Removed folder “${folder.displayName}”"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.releasePersistableUriPermission(
                    Uri.parse(folder.treeUri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            prefs.saveLocalFolders(foldersToSave)
            prefs.saveLocalTracks(tracksToSave)
        }
    }

    fun addDirectStream(title: String, artist: String, audioUrl: String, sourceUrl: String): Boolean {
        val cleanTitle = title.trim().take(120)
        val cleanArtist = artist.trim().take(120)
        val cleanAudioUrl = audioUrl.trim()
        val audioUri = runCatching { Uri.parse(cleanAudioUrl) }.getOrNull()
        if (cleanTitle.isBlank() || cleanArtist.isBlank() || audioUri?.scheme != "https" || audioUri.host.isNullOrBlank()) {
            _uiState.update { it.copy(statusMessage = "Enter a title, artist, and valid HTTPS audio URL.") }
            return false
        }
        if (audioUri.userInfo != null) {
            _uiState.update { it.copy(statusMessage = "Audio URLs with embedded credentials are not allowed.") }
            return false
        }
        val source = sourceUrl.trim().takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        if (source != null && (source.scheme != "https" || source.host.isNullOrBlank() || source.userInfo != null)) {
            _uiState.update { it.copy(statusMessage = "The source page must be a valid HTTPS URL.") }
            return false
        }
        val track = TrackItem(
            id = "direct-${UUID.randomUUID()}",
            title = cleanTitle,
            artist = cleanArtist,
            streamUrl = cleanAudioUrl,
            sourceUrl = source?.toString(),
            provider = "Artist-submitted stream",
            providerId = "direct"
        )
        _uiState.update {
            it.copy(directStreams = listOf(track) + it.directStreams, statusMessage = "Added “$cleanTitle” for this session")
        }
        return true
    }

    fun clearRecentSearches() {
        prefs.recentSearches = emptyList()
        _uiState.update { state ->
            state.copy(
                recentSearches = emptyList(),
                recommendedMixes = buildRecommendedMixesList(
                    regionalMixes = state.regionalMoodMixes,
                    recentSearches = emptyList(),
                    preset = state.selectedLocation,
                    hiddenNames = state.hiddenPlaylistNames
                ),
                statusMessage = "Search history cleared"
            )
        }
    }

    fun updateRegion(presetId: String) {
        val preset = RegionCatalog.byId(presetId)
        val styles = preset.defaultStyles
        prefs.locationId = preset.id
        prefs.regionalStyles = styles
        val hidden = _uiState.value.hiddenPlaylistNames
        val mixes = RegionCatalog.buildRegionPlaylists(preset, styles, _uiState.value.selectedEra)
            .filterNot { it.name.lowercase() in hidden }
        recommendationRotationOffset = 0
        _uiState.update { state ->
            state.copy(
                selectedLocation = preset,
                selectedStyles = styles,
                recommendedMixes = buildRecommendedMixesList(mixes, state.recentSearches, preset, hidden),
                regionalMoodMixes = mixes
            )
        }
        warmUpMixCollages()
        if (_uiState.value.usePcServer) {
            viewModelScope.launch {
                repo.syncLocationToServer(_uiState.value.serverBaseUrl, preset.id, styles, _uiState.value.selectedEra)
                fetchPcServerMixes(announce = false)
            }
        }
    }

    fun toggleRegionalStyle(style: String) {
        val current = _uiState.value.selectedStyles
        val next = if (current.contains(style)) {
            val trimmed = current - style
            if (trimmed.isEmpty()) listOf(style) else trimmed
        } else {
            current + style
        }
        prefs.regionalStyles = next
        val hidden = _uiState.value.hiddenPlaylistNames
        val mixes = RegionCatalog.buildRegionPlaylists(_uiState.value.selectedLocation, next, _uiState.value.selectedEra)
            .filterNot { it.name.lowercase() in hidden }
        recommendationRotationOffset = 0
        _uiState.update { state ->
            state.copy(
                selectedStyles = next,
                recommendedMixes = buildRecommendedMixesList(mixes, state.recentSearches, state.selectedLocation, hidden),
                regionalMoodMixes = mixes
            )
        }
        warmUpMixCollages()
        if (_uiState.value.usePcServer) {
            viewModelScope.launch {
                repo.syncLocationToServer(_uiState.value.serverBaseUrl, _uiState.value.selectedLocation.id, next, _uiState.value.selectedEra)
                fetchPcServerMixes(announce = false)
            }
        }
    }

    fun updateEra(era: EraStyle) {
        prefs.eraStyle = era
        val hidden = _uiState.value.hiddenPlaylistNames
        val mixes = RegionCatalog.buildRegionPlaylists(_uiState.value.selectedLocation, _uiState.value.selectedStyles, era)
            .filterNot { it.name.lowercase() in hidden }
        recommendationRotationOffset = 0
        _uiState.update { state ->
            state.copy(
                selectedEra = era,
                recommendedMixes = buildRecommendedMixesList(mixes, state.recentSearches, state.selectedLocation, hidden),
                regionalMoodMixes = mixes
            )
        }
        warmUpMixCollages()
        if (_uiState.value.usePcServer) {
            viewModelScope.launch {
                repo.syncLocationToServer(_uiState.value.serverBaseUrl, _uiState.value.selectedLocation.id, _uiState.value.selectedStyles, era)
                fetchPcServerMixes(announce = false)
            }
        }
    }

    fun toggleUsePcServer(enabled: Boolean) {
        prefs.usePcServer = enabled
        _uiState.update {
            it.copy(
                usePcServer = enabled,
                pcServerConnected = if (enabled) it.pcServerConnected else null,
                pcServerMixes = if (enabled) it.pcServerMixes else emptyList(),
                statusMessage = if (enabled) "PC server.py sync enabled" else "Switched to Standalone On-Phone mode"
            )
        }
        if (enabled) {
            fetchPcServerMixes(announce = true)
        }
    }

    fun updateServerUrl(url: String) {
        val clean = url.trim().trimEnd('/')
        if (clean.isBlank()) return
        prefs.serverBaseUrl = clean
        _uiState.update { it.copy(serverBaseUrl = clean, statusMessage = "PC server URL saved: $clean") }
        if (_uiState.value.usePcServer) {
            fetchPcServerMixes(announce = true)
        }
    }

    fun fetchPcServerMixes(announce: Boolean = true) {
        val url = _uiState.value.serverBaseUrl.trim().trimEnd('/')
        if (!_uiState.value.usePcServer || url.isBlank()) return
        viewModelScope.launch {
            val healthy = repo.checkPcServerHealth(url)
            if (!healthy) {
                _uiState.update {
                    it.copy(
                        pcServerConnected = false,
                        statusMessage = if (announce) "PC server.py unreachable at $url (using phone standalone)" else it.statusMessage
                    )
                }
                return@launch
            }
            val hidden = _uiState.value.hiddenPlaylistNames
            val serverMixes = repo.fetchRecommendedMixes(url)
                .filterNot { it.name.lowercase() in hidden }
                .map { it.copy(id = "pc-${it.id}", badge = "PC SERVER · ${it.badge}".take(20)) }
            _uiState.update {
                it.copy(
                    pcServerConnected = true,
                    pcServerMixes = serverMixes,
                    statusMessage = if (announce) {
                        if (serverMixes.isEmpty()) "Connected to PC server.py" else "Fetched ${serverMixes.size} mixes from PC server.py"
                    } else it.statusMessage
                )
            }
            if (serverMixes.isNotEmpty()) {
                warmUpMixCollages()
            }
        }
    }

    private fun buildRecommendedMixesList(
        regionalMixes: List<PlaylistMix>,
        recentSearches: List<String>,
        preset: RegionPreset,
        hiddenNames: Set<String>
    ): List<PlaylistMix> {
        val searchMix = SearchTasteCatalog.buildSearchRecommendationMix(recentSearches, preset)
            ?.takeUnless { it.name.lowercase() in hiddenNames }
        val base = if (regionalMixes.isEmpty()) {
            emptyList()
        } else {
            val offset = recommendationRotationOffset % regionalMixes.size
            regionalMixes.indices.map { i -> regionalMixes[(i + offset) % regionalMixes.size] }.take(4)
        }
        return listOfNotNull(searchMix) + base
    }

    fun refreshRecommendations() {
        if (_uiState.value.usePcServer) {
            fetchPcServerMixes(announce = false)
        } else {
            _uiState.update { state ->
                val all = state.regionalMoodMixes
                if (all.size <= 1) return@update state
                recommendationRotationOffset = (recommendationRotationOffset + 1) % all.size
                state.copy(
                    recommendedMixes = buildRecommendedMixesList(
                        regionalMixes = all,
                        recentSearches = state.recentSearches,
                        preset = state.selectedLocation,
                        hiddenNames = state.hiddenPlaylistNames
                    )
                )
            }
            warmUpMixCollages()
        }
    }

    private fun buildYouTubePlaylistQuery(rawQuery: String, mix: PlaylistMix, state: LowkeyUiState): String {
        val base = rawQuery.trim().ifBlank { mix.name }
            .replace(Regex("\\b(jukebox|non[- ]?stop|30 min|40 min|1 hour|playlist)\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { mix.name }
        if (mix.id == SearchTasteCatalog.SEARCH_MIX_ID) {
            return base
        }
        val lower = base.lowercase()
        val hasMusicTerm = Regex("\\b(song|songs|music|hits|track|tracks|audio|official)\\b").containsMatchIn(lower)
        val regionHint = if (
            state.selectedLocation.id != "global" &&
            !lower.contains(state.selectedLocation.label.lowercase()) &&
            state.selectedLocation.styles.none { style -> lower.contains(style.lowercase()) }
        ) {
            state.selectedLocation.label
        } else {
            ""
        }
        return listOf(base, regionHint, if (hasMusicTerm) "" else "song")
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    private fun extractCollageFromEntries(entries: List<UnifiedSearchEntry>): List<String> =
        entries.mapNotNull { entry ->
            when (entry) {
                is UnifiedSearchEntry.Video -> entry.video.thumbnailUrl.takeIf { it.isNotBlank() }
                is UnifiedSearchEntry.Audio -> entry.track.artworkUrl?.takeIf { it.isNotBlank() }
            }
        }.distinct().take(4)

    private fun warmUpSingleMixCollage(mix: PlaylistMix) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            val key = state.collageKey(mix)
            val urls = resolveMixCollageThumbnails(mix, state)
            if (urls.isNotEmpty()) {
                var snapshotForSave: Map<String, List<String>>? = null
                _uiState.update { current ->
                    val merged = current.playlistCollages.toMutableMap()
                    merged[key] = urls
                    snapshotForSave = merged
                    current.copy(playlistCollages = merged)
                }
                snapshotForSave?.let { prefs.savePlaylistCollages(it) }
            }
        }
    }

    private suspend fun resolveMixCollageThumbnails(mix: PlaylistMix, state: LowkeyUiState): List<String> {
        val enabled = state.enabledPlatformIds.ifEmpty { setOf(SearchPlatformId.YOUTUBE.id) }
        val distinctSeeds = (mix.seedQueries.filter { it.isNotBlank() } + mix.query)
            .distinctBy { it.trim().lowercase() }
            .take(4)
        if (distinctSeeds.size <= 1) {
            val query = buildYouTubePlaylistQuery(mix.query, mix, state)
            return runCatching {
                repo.fetchPlaylistCollageThumbnails(
                    query = query,
                    enabledPlatforms = enabled,
                    storeCode = state.selectedLocation.storeCode,
                    maxCount = 4,
                    usePcServer = state.usePcServer,
                    serverBaseUrl = state.serverBaseUrl
                )
            }.getOrDefault(emptyList())
        }
        val perSeedLists = kotlinx.coroutines.coroutineScope {
            distinctSeeds.map { seed ->
                async {
                    val query = buildYouTubePlaylistQuery(seed, mix, state)
                    runCatching {
                        repo.fetchPlaylistCollageThumbnails(
                            query = query,
                            enabledPlatforms = enabled,
                            storeCode = state.selectedLocation.storeCode,
                            maxCount = 2,
                            usePcServer = state.usePcServer,
                            serverBaseUrl = state.serverBaseUrl
                        )
                    }.getOrDefault(emptyList())
                }
            }.map { it.await() }
        }
        val picked = linkedSetOf<String>()
        val maxLen = perSeedLists.maxOfOrNull { it.size } ?: 0
        for (round in 0 until maxLen) {
            for (list in perSeedLists) {
                if (round < list.size) picked.add(list[round])
                if (picked.size >= 4) break
            }
            if (picked.size >= 4) break
        }
        return picked.toList().take(4)
    }

    private fun warmUpMixCollages(force: Boolean = false) {
        collageWarmupJob?.cancel()
        collageWarmupJob = viewModelScope.launch(Dispatchers.IO) {
            val initialState = _uiState.value
            val customMixes = initialState.savedPlaylists.map { saved ->
                PlaylistMix(
                    id = saved.id,
                    name = saved.name,
                    subtitle = saved.mood.ifBlank { "Custom playlist" },
                    query = saved.query,
                    badge = saved.mood.ifBlank { "CUSTOM" }.uppercase()
                )
            }
            val allMixes = (initialState.recommendedMixes +
                initialState.regionalMoodMixes +
                initialState.pcServerMixes +
                customMixes).distinctBy { initialState.collageKey(it) }
            val pending = if (force) {
                allMixes
            } else {
                allMixes.filter { mix -> initialState.collageFor(mix).size < 4 }
            }
            if (pending.isEmpty()) return@launch

            val limiter = Semaphore(2)
            val resolvedTasks = pending.map { mix ->
                async {
                    limiter.withPermit {
                        val stateNow = _uiState.value
                        val key = stateNow.collageKey(mix)
                        val urls = resolveMixCollageThumbnails(mix, stateNow)
                        if (urls.isNotEmpty()) key to urls else null
                    }
                }
            }
            val resolved = resolvedTasks.mapNotNull { it.await() }
            if (resolved.isNotEmpty()) {
                var snapshotForSave: Map<String, List<String>>? = null
                _uiState.update { current ->
                    val merged = current.playlistCollages.toMutableMap()
                    resolved.forEach { (k, urls) ->
                        if (force || (merged[k]?.size ?: 0) < urls.size) {
                            merged[k] = urls
                        }
                    }
                    snapshotForSave = merged
                    current.copy(playlistCollages = merged)
                }
                snapshotForSave?.let { prefs.savePlaylistCollages(it) }
            }
        }
    }

    fun openAndPlayMix(mix: PlaylistMix, autoPlay: Boolean = true) {
        mixLoadJob?.cancel()
        mixLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    loadingPlaylist = true,
                    activePlaylistName = mix.name,
                    statusMessage = "Loading ${mix.name}…"
                )
            }
            val snapshot = _uiState.value
            val enabled = snapshot.enabledPlatformIds
            val youtubeEnabled = SearchPlatformId.YOUTUBE.id in enabled
            val storeCode = snapshot.selectedLocation.storeCode

            if (enabled.isEmpty()) {
                _uiState.update {
                    it.copy(
                        loadingPlaylist = false,
                        activePlaylistTracks = emptyList(),
                        statusMessage = "Turn on YouTube or an open platform in Settings to stream playlists."
                    )
                }
                return@launch
            }

            val customization = snapshot.customizationFor(mix)
            val resolvedMix = snapshot.effectiveMix(mix)
            val sourceMode = customization?.sourceMode ?: PlaylistSourceMode.YOUTUBE_MUSIC

            if (customization?.hasCustomTrackList == true) {
                val customEntries = customization.customTracks
                val loadedCollage = extractCollageFromEntries(customEntries)
                var updatedCollagesForSave: Map<String, List<String>>? = null
                _uiState.update { state ->
                    val mergedCollages = if (loadedCollage.isNotEmpty()) {
                        state.playlistCollages.toMutableMap().apply {
                            put(state.collageKey(mix), loadedCollage)
                            updatedCollagesForSave = this
                        }
                    } else state.playlistCollages
                    state.copy(
                        loadingPlaylist = false,
                        activePlaylistName = resolvedMix.name,
                        activePlaylistTracks = customEntries,
                        playlistCollages = mergedCollages,
                        statusMessage = if (customEntries.isEmpty()) "Playlist is empty — add YouTube Music songs" else "${customEntries.size} saved songs ready"
                    )
                }
                updatedCollagesForSave?.let { toSave ->
                    withContext(Dispatchers.IO) { prefs.savePlaylistCollages(toSave) }
                }
                if (customEntries.isNotEmpty() && autoPlay) {
                    playUnifiedQueue(entries = customEntries, startIndex = 0, playlistId = resolvedMix.id, playlistName = resolvedMix.name)
                }
                return@launch
            }

            val isSearchMix = resolvedMix.id == SearchTasteCatalog.SEARCH_MIX_ID
            val rawQueries = (resolvedMix.seedQueries.filter { it.isNotBlank() } + resolvedMix.query)
                .distinct()
                .take(if (isSearchMix) 4 else 2)

            var loadedEntries: List<UnifiedSearchEntry> = emptyList()
            val wantYouTubeMusic = sourceMode != PlaylistSourceMode.OPEN_AUDIO && youtubeEnabled
            val wantOpenAudio = sourceMode != PlaylistSourceMode.YOUTUBE_MUSIC || !youtubeEnabled

            if (wantYouTubeMusic) {
                val snapTaste = tasteSnapshot
                val isPersonalHistoryMix = isSearchMix || resolvedMix.id.startsWith("pc-")
                val personalSeedVideoId = if (isPersonalHistoryMix) {
                    lastCompletedYouTubeId
                        ?: OnDeviceTasteEngine.pickTopSeedVideoIds(snapTaste, maxCount = 1).firstOrNull()
                } else null
                val personalSeedArtist = if (isPersonalHistoryMix) {
                    OnDeviceTasteEngine.pickTopSeedArtists(snapTaste, maxCount = 1).firstOrNull()
                        ?: snapshot.recentSearches.firstOrNull()
                } else null

                val collectedCandidates = withContext(Dispatchers.IO) {
                    val searchDeferreds = rawQueries.map { rawQuery ->
                        async {
                            val ytQuery = buildYouTubePlaylistQuery(rawQuery, resolvedMix, snapshot)
                            runCatching {
                                repo.searchYouTubeMusic(
                                    query = ytQuery,
                                    limit = if (rawQueries.size > 1) 8 else 16,
                                    embeddableOnly = true,
                                    singleTracksOnly = true,
                                    regionCode = storeCode.ifBlank { "US" },
                                    usePcServer = snapshot.usePcServer,
                                    serverBaseUrl = snapshot.serverBaseUrl
                                )
                            }.getOrDefault(emptyList())
                        }
                    }

                    // Personalized mixes start Stage 1 RD/related-artist calls in parallel from history;
                    // themed/regional mixes wait for their own top search result so they never get hijacked by unrelated history.
                    val radioDeferred = async {
                        if (!personalSeedVideoId.isNullOrBlank()) {
                            runCatching {
                                repo.fetchYouTubeRadioCandidates(
                                    seedVideoId = personalSeedVideoId,
                                    limit = 16,
                                    embeddableOnly = true,
                                    singleTracksOnly = true,
                                    regionCode = storeCode.ifBlank { "US" }
                                )
                            }.getOrDefault(emptyList())
                        } else emptyList()
                    }

                    val searchBatches = searchDeferreds.map { it.await() }
                    var radioBatch = radioDeferred.await()

                    val topThemeVideo = searchBatches.flatten().firstOrNull {
                        !it.isEmbedRestricted && repo.isSingleMusicTrackVideo(it)
                    }
                    if (radioBatch.isEmpty() && topThemeVideo != null) {
                        radioBatch = runCatching {
                            repo.fetchYouTubeRadioCandidates(
                                seedVideoId = topThemeVideo.videoId,
                                limit = if (isPersonalHistoryMix) 12 else 10,
                                embeddableOnly = true,
                                singleTracksOnly = true,
                                regionCode = storeCode.ifBlank { "US" }
                            )
                        }.getOrDefault(emptyList())
                    }

                    val discoverySeedArtist = personalSeedArtist
                        ?: topThemeVideo?.let { repo.resolveArtistForVideoSeed(it, storeCode) }
                    val discoveryBatch = if (!discoverySeedArtist.isNullOrBlank()) {
                        val recentLower = snapshot.recentSearches.map { it.trim().lowercase() }.toSet()
                        val relatedArtists = runCatching {
                            repo.fetchRelatedArtistNames(discoverySeedArtist, limit = 4)
                        }.getOrDefault(emptyList())
                            .filter { it.lowercase() !in recentLower }
                            .take(2)
                        relatedArtists.map { related ->
                            async {
                                val styleSuffix = mix.style.takeIf { it.isNotBlank() && !isPersonalHistoryMix } ?: "top"
                                runCatching {
                                    repo.searchYouTubeEmbeddable(
                                        serverBaseUrl = snapshot.serverBaseUrl,
                                        query = "$related $styleSuffix songs",
                                        limit = 4,
                                        embeddableOnly = true,
                                        usePcServer = snapshot.usePcServer,
                                        singleTracksOnly = true
                                    )
                                }.getOrDefault(emptyList())
                            }
                        }.flatMap { it.await() }
                    } else emptyList()

                    val searchBucket = if (isPersonalHistoryMix) CandidateBucket.FAMILIAR else CandidateBucket.REGION_MOOD
                    val radioBucket = if (isPersonalHistoryMix) CandidateBucket.RADIO_MIX else CandidateBucket.REGION_MOOD
                    buildList {
                        searchBatches.forEach { batch ->
                            batch.forEach { video ->
                                if (!video.isEmbedRestricted && repo.isSingleMusicTrackVideo(video)) {
                                    add(TasteCandidate(UnifiedSearchEntry.Video(video), searchBucket))
                                }
                            }
                        }
                        radioBatch.forEach { video ->
                            if (!video.isEmbedRestricted && repo.isSingleMusicTrackVideo(video)) {
                                add(TasteCandidate(UnifiedSearchEntry.Video(video), radioBucket))
                            }
                        }
                        discoveryBatch.forEach { video ->
                            if (!video.isEmbedRestricted && repo.isSingleMusicTrackVideo(video)) {
                                add(TasteCandidate(UnifiedSearchEntry.Video(video), CandidateBucket.RELATED_DISCOVERY))
                            }
                        }
                    }
                }

                // Stage 2 (On-device decayed scoring) + Stage 3 (dedup, artist spacing, 70/20/10 interleaving)
                val scored = OnDeviceTasteEngine.scoreCandidates(
                    snapshot = snapTaste,
                    candidates = collectedCandidates,
                    mode = snapshot.greetingSlot.mode,
                    preferOpenAudioGapless = isHybridGaplessActive(snapshot)
                )
                loadedEntries = OnDeviceTasteEngine.sequenceCandidates(
                    scored = scored,
                    targetSize = 18,
                    minArtistGap = 3
                )
            }

            if (wantOpenAudio && (loadedEntries.isEmpty() || sourceMode == PlaylistSourceMode.HYBRID)) {
                val audioEnabled = enabled.filterNot {
                    it == SearchPlatformId.YOUTUBE.id || it == "podcasts" || it == "local" || it == "catalog"
                }.toSet()
                if (audioEnabled.isNotEmpty()) {
                    val primaryQuery = rawQueries.firstOrNull().orEmpty().ifBlank { resolvedMix.name }
                    val fullAudio = withContext(Dispatchers.IO) {
                        runCatching {
                            repo.searchSpotubeTracks(
                                query = primaryQuery,
                                storeCode = storeCode,
                                limit = if (sourceMode == PlaylistSourceMode.HYBRID) 6 else 15,
                                enabledPlatforms = audioEnabled,
                                includePreviews = false
                            )
                        }.getOrDefault(emptyList())
                    }
                    loadedEntries = if (sourceMode == PlaylistSourceMode.HYBRID && loadedEntries.isNotEmpty()) {
                        (loadedEntries + fullAudio.map { UnifiedSearchEntry.Audio(it) }).distinctBy { it.keyId }
                    } else {
                        fullAudio.map { UnifiedSearchEntry.Audio(it) }
                    }
                }
            }

            val loadedCollage = extractCollageFromEntries(loadedEntries)
            val statusMsg = when {
                loadedEntries.isEmpty() && wantYouTubeMusic ->
                    "No restriction-free YouTube Music songs found for ${resolvedMix.name}."
                loadedEntries.isEmpty() ->
                    "No songs found matching your Settings filters for ${resolvedMix.name}."
                loadedEntries.first() is UnifiedSearchEntry.Video ->
                    "${loadedEntries.size} YouTube Music songs ready"
                else ->
                    "${loadedEntries.size} open tracks ready"
            }

            var updatedCollagesForSave: Map<String, List<String>>? = null
            _uiState.update { state ->
                val mergedCollages = if (loadedCollage.isNotEmpty()) {
                    val merged = state.playlistCollages.toMutableMap()
                    merged[state.collageKey(mix)] = loadedCollage
                    updatedCollagesForSave = merged
                    merged
                } else {
                    state.playlistCollages
                }
                state.copy(
                    loadingPlaylist = false,
                    activePlaylistTracks = loadedEntries,
                    playlistCollages = mergedCollages,
                    statusMessage = statusMsg
                )
            }
            updatedCollagesForSave?.let { toSave ->
                withContext(Dispatchers.IO) { prefs.savePlaylistCollages(toSave) }
            }
            if (loadedEntries.isNotEmpty() && autoPlay) {
                playUnifiedQueue(entries = loadedEntries, startIndex = 0, playlistId = mix.id, playlistName = mix.name)
            }
        }
    }

    fun openPlaylistDetail(mix: PlaylistMix) {
        val state = _uiState.value
        val resolved = state.effectiveMix(mix)
        val cust = state.customizationFor(mix)
        val initialTracks = if (cust?.hasCustomTrackList == true) cust.customTracks else emptyList()
        _uiState.update {
            it.copy(
                activeDetailMix = mix,
                activePlaylistName = resolved.name,
                activePlaylistTracks = initialTracks,
                loadingPlaylist = cust?.hasCustomTrackList != true,
                deleteReadyMixId = null
            )
        }
        openAndPlayMix(mix, autoPlay = false)
    }

    fun closePlaylistDetail() {
        playlistAddSearchJob?.cancel()
        _uiState.update {
            it.copy(
                activeDetailMix = null,
                playlistAddSearchQuery = "",
                playlistAddSearchResults = emptyList(),
                playlistAddSearching = false
            )
        }
    }

    fun refreshActivePlaylistFromSource() {
        val mix = _uiState.value.activeDetailMix ?: return
        val key = _uiState.value.customizationKey(mix)
        val existing = _uiState.value.playlistCustomizations[key]
        if (existing?.hasCustomTrackList == true) {
            val updatedMap = _uiState.value.playlistCustomizations.toMutableMap().apply {
                put(key, existing.copy(hasCustomTrackList = false, customTracks = emptyList()))
            }
            _uiState.update { it.copy(playlistCustomizations = updatedMap) }
            viewModelScope.launch(Dispatchers.IO) { prefs.savePlaylistCustomizations(updatedMap) }
        }
        openAndPlayMix(mix, autoPlay = false)
    }

    fun playPlaylistFromDetail(startIndex: Int = 0, shuffle: Boolean = false) {
        val state = _uiState.value
        val entries = state.activePlaylistTracks
        if (entries.isEmpty()) return
        val mix = state.activeDetailMix?.let { state.effectiveMix(it) }
        val playlistName = mix?.name ?: state.activePlaylistName.ifBlank { "Playlist" }
        val playlistId = mix?.id ?: playlistName
        val queueToPlay = if (shuffle && entries.size > 1) entries.shuffled() else entries
        val idx = if (shuffle) 0 else startIndex.coerceIn(0, queueToPlay.lastIndex)
        playUnifiedQueue(
            entries = queueToPlay,
            startIndex = idx,
            playlistId = playlistId,
            playlistName = playlistName
        )
    }

    fun addPlaylistToQueue() {
        val state = _uiState.value
        val entries = state.activePlaylistTracks
        if (entries.isEmpty()) return
        if (state.queue.isEmpty()) {
            playPlaylistFromDetail(startIndex = 0, shuffle = false)
            return
        }
        val existingIds = state.queue.map { it.keyId }.toSet()
        val toAppend = entries.filterNot { it.keyId in existingIds }.ifEmpty { entries }
        val hadMixed = state.isMixedMediaQueue
        val updatedQueue = state.queue + toAppend
        _uiState.update {
            it.copy(
                queue = updatedQueue,
                statusMessage = "Added ${toAppend.size} ${if (toAppend.size == 1) "song" else "songs"} to queue"
            )
        }
        persistUnifiedSnapshot()
        runWithController { controller ->
            val activeRepeat = _uiState.value.repeatMode
            val appendedVideo = toAppend.any { it is UnifiedSearchEntry.Video }
            if (!hadMixed && activeRepeat != LowkeyRepeatMode.OFF && !appendedVideo) {
                ensureControllerQueueLoaded(controller, _uiState.value)
                toAppend.filterIsInstance<UnifiedSearchEntry.Audio>().forEach { entry ->
                    controller.addMediaItem(
                        toMediaItem(entry.track, "queue", _uiState.value.activePlaylistName.ifBlank { "Queue" })
                    )
                }
                if (controller.playbackState == Player.STATE_IDLE) {
                    controller.prepare()
                }
            } else if (!hadMixed && appendedVideo && state.currentEntry is UnifiedSearchEntry.Audio) {
                val curIdx = controller.currentMediaItemIndex
                if (curIdx >= 0 && curIdx + 1 < controller.mediaItemCount) {
                    controller.removeMediaItems(curIdx + 1, controller.mediaItemCount)
                }
            }
        }
    }

    private fun persistActivePlaylistTracks(updatedTracks: List<UnifiedSearchEntry>) {
        val cappedTracks = updatedTracks.take(50)
        val state = _uiState.value
        val mix = state.activeDetailMix ?: return
        val key = state.customizationKey(mix)
        val prev = state.playlistCustomizations[key] ?: PlaylistCustomization(playlistKey = key)
        val updatedCust = prev.copy(
            customTracks = cappedTracks,
            hasCustomTrackList = true
        )
        val updatedMap = state.playlistCustomizations.toMutableMap().apply { put(key, updatedCust) }.toMap()
        val collageUrls = extractCollageFromEntries(cappedTracks)
        var collagesToSave: Map<String, List<String>>? = null
        _uiState.update { cur ->
            val nextCollages = if (collageUrls.isNotEmpty()) {
                val merged = cur.playlistCollages.toMutableMap().apply {
                    put(cur.collageKey(mix), collageUrls)
                }.toMap()
                collagesToSave = merged
                merged
            } else cur.playlistCollages
            cur.copy(
                activePlaylistTracks = cappedTracks,
                playlistCustomizations = updatedMap,
                playlistCollages = nextCollages
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefs.savePlaylistCustomizations(updatedMap)
            collagesToSave?.let { prefs.savePlaylistCollages(it) }
        }
    }

    fun addEntryToActivePlaylist(entry: UnifiedSearchEntry) {
        val cur = _uiState.value.activePlaylistTracks
        if (cur.any { it.keyId == entry.keyId }) return
        if (cur.size >= 50) {
            _uiState.update { it.copy(statusMessage = "Playlist is full (50 songs max)") }
            return
        }
        persistActivePlaylistTracks(cur + entry)
        _uiState.update { it.copy(statusMessage = "Added song to playlist") }
    }

    fun removeEntryFromActivePlaylist(index: Int) {
        val cur = _uiState.value.activePlaylistTracks
        if (index !in cur.indices) return
        val updated = cur.toMutableList().apply { removeAt(index) }
        persistActivePlaylistTracks(updated)
        _uiState.update { it.copy(statusMessage = "Removed song from playlist") }
    }

    fun moveEntryInActivePlaylist(fromIndex: Int, toIndex: Int) {
        val cur = _uiState.value.activePlaylistTracks
        if (fromIndex !in cur.indices || toIndex !in cur.indices || fromIndex == toIndex) return
        val updated = cur.toMutableList().apply {
            val moved = removeAt(fromIndex)
            add(toIndex, moved)
        }
        persistActivePlaylistTracks(updated)
    }

    fun saveActivePlaylistSettings(
        name: String,
        subtitle: String,
        mood: String,
        query: String,
        sourceMode: PlaylistSourceMode
    ) {
        val state = _uiState.value
        val mix = state.activeDetailMix ?: return
        val key = state.customizationKey(mix)
        val cleanName = name.trim().take(42).ifBlank { mix.name }
        val cleanSub = subtitle.trim().take(64)
        val cleanMood = mood.trim().take(24)
        val cleanQuery = query.trim().take(120).ifBlank { mix.query }
        val prev = state.playlistCustomizations[key] ?: PlaylistCustomization(playlistKey = key)
        val sourceChanged = prev.sourceMode != sourceMode || (cleanQuery != state.effectiveMix(mix).query && !prev.hasCustomTrackList)
        val updatedCust = prev.copy(
            customName = cleanName,
            customSubtitle = cleanSub,
            customMood = cleanMood,
            customQuery = cleanQuery,
            sourceMode = sourceMode,
            hasCustomTrackList = if (prev.sourceMode != sourceMode) false else prev.hasCustomTrackList,
            customTracks = if (prev.sourceMode != sourceMode) emptyList() else prev.customTracks
        )
        val updatedMap = state.playlistCustomizations.toMutableMap().apply { put(key, updatedCust) }.toMap()
        _uiState.update { cur ->
            cur.copy(
                playlistCustomizations = updatedMap,
                activePlaylistName = cleanName,
                activePlaylistTracks = if (sourceChanged) emptyList() else cur.activePlaylistTracks,
                loadingPlaylist = if (sourceChanged) true else cur.loadingPlaylist,
                statusMessage = "Saved playlist settings for “$cleanName”"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefs.savePlaylistCustomizations(updatedMap)
        }
        if (sourceChanged) {
            openAndPlayMix(mix, autoPlay = false)
        }
    }

    fun resetActivePlaylistEdits() {
        val state = _uiState.value
        val mix = state.activeDetailMix ?: return
        val key = state.customizationKey(mix)
        val updatedMap = state.playlistCustomizations.toMutableMap().apply { remove(key) }.toMap()
        _uiState.update {
            it.copy(
                playlistCustomizations = updatedMap,
                activePlaylistName = mix.name,
                activePlaylistTracks = emptyList(),
                loadingPlaylist = true,
                statusMessage = "Playlist reset to default"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefs.savePlaylistCustomizations(updatedMap)
        }
        openAndPlayMix(mix, autoPlay = false)
    }

    fun updatePlaylistAddQuery(query: String) {
        _uiState.update { it.copy(playlistAddSearchQuery = query) }
    }

    fun clearPlaylistAddSearch() {
        playlistAddSearchJob?.cancel()
        _uiState.update {
            it.copy(
                playlistAddSearchQuery = "",
                playlistAddSearchResults = emptyList(),
                playlistAddSearching = false
            )
        }
    }

    fun searchSongsForPlaylist(query: String) {
        val clean = query.trim()
        _uiState.update { it.copy(playlistAddSearchQuery = clean) }
        if (clean.length < 2) return
        playlistAddSearchJob?.cancel()
        playlistAddSearchJob = viewModelScope.launch {
            _uiState.update { it.copy(playlistAddSearching = true) }
            val storeCode = _uiState.value.selectedLocation.storeCode.ifBlank { "US" }
            val ytItems = withContext(Dispatchers.IO) {
                runCatching {
                    repo.searchYouTubeMusic(
                        query = clean,
                        limit = 12,
                        embeddableOnly = true,
                        singleTracksOnly = true,
                        regionCode = storeCode,
                        usePcServer = _uiState.value.usePcServer,
                        serverBaseUrl = _uiState.value.serverBaseUrl
                    )
                }.getOrDefault(emptyList())
            }
            _uiState.update {
                it.copy(
                    playlistAddSearching = false,
                    playlistAddSearchResults = ytItems.map { v -> UnifiedSearchEntry.Video(v) }
                )
            }
        }
    }

    fun selectSearchPlatform(platformId: String) {
        _uiState.update { state ->
            state.copy(
                selectedSearchPlatform = platformId,
                unifiedSearchResults = buildUnifiedSearchEntries(
                    query = state.searchQuery,
                    selectedPlatform = platformId,
                    spotubeTracks = state.spotubeSearchResults,
                    youtubeVideos = state.youtubeSearchResults,
                    localTracks = state.localTracks,
                    enabledPlatforms = state.enabledPlatformIds
                )
            )
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchJob = null
        _uiState.update {
            it.copy(
                searchQuery = "",
                searching = false,
                spotubeSearchResults = emptyList(),
                youtubeSearchResults = emptyList(),
                unifiedSearchResults = emptyList()
            )
        }
    }

    fun searchAll(query: String) {
        val clean = query.trim()
        _uiState.update { it.copy(searchQuery = clean) }
        if (clean.length < 2) {
            searchJob?.cancel()
            _uiState.update { it.copy(searching = false) }
            return
        }
        val recent = (listOf(clean) + _uiState.value.recentSearches.filterNot { it.equals(clean, ignoreCase = true) }).take(8)
        prefs.recentSearches = recent
        val updatedSearchMix = SearchTasteCatalog.buildSearchRecommendationMix(recent, _uiState.value.selectedLocation)
        _uiState.update { state ->
            state.copy(
                recentSearches = recent,
                recommendedMixes = buildRecommendedMixesList(
                    regionalMixes = state.regionalMoodMixes,
                    recentSearches = recent,
                    preset = state.selectedLocation,
                    hiddenNames = state.hiddenPlaylistNames
                )
            )
        }
        updatedSearchMix?.let { warmUpSingleMixCollage(it) }
        val snapshot = _uiState.value
        val enabled = snapshot.enabledPlatformIds
        if (enabled.isEmpty() && snapshot.selectedSearchPlatform != "local") {
            searchJob?.cancel()
            _uiState.update { state ->
                state.copy(
                    searching = false,
                    spotubeSearchResults = emptyList(),
                    youtubeSearchResults = emptyList(),
                    unifiedSearchResults = buildUnifiedSearchEntries(
                        query = clean,
                        selectedPlatform = state.selectedSearchPlatform,
                        spotubeTracks = emptyList(),
                        youtubeVideos = emptyList(),
                        localTracks = state.localTracks,
                        enabledPlatforms = enabled
                    ),
                    statusMessage = "All online platforms turned off in Settings."
                )
            }
            return
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(searching = true) }
            val store = snapshot.selectedLocation.storeCode
            val spotubeJob = async(Dispatchers.IO) {
                runCatching {
                    repo.searchSpotubeTracks(
                        query = clean,
                        storeCode = store,
                        limit = 16,
                        enabledPlatforms = enabled,
                        includePreviews = false
                    )
                }.getOrDefault(emptyList())
            }
            val youtubeJob = async(Dispatchers.IO) {
                if (SearchPlatformId.YOUTUBE.id in enabled) {
                    runCatching {
                        repo.searchYouTubeEmbeddable(
                            serverBaseUrl = snapshot.serverBaseUrl,
                            query = clean,
                            embeddableOnly = snapshot.restrictionFreeOnly,
                            usePcServer = snapshot.usePcServer
                        )
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            val historyJob = async(Dispatchers.IO) {
                if (snapshot.usePcServer) {
                    repo.recordSearchEvent(snapshot.serverBaseUrl, clean, "search")
                }
            }
            val spotube = spotubeJob.await()
            val youtube = youtubeJob.await()
            historyJob.await()
            _uiState.update { state ->
                state.copy(
                    searching = false,
                    spotubeSearchResults = spotube,
                    youtubeSearchResults = youtube,
                    unifiedSearchResults = buildUnifiedSearchEntries(
                        query = clean,
                        selectedPlatform = state.selectedSearchPlatform,
                        spotubeTracks = spotube,
                        youtubeVideos = youtube,
                        localTracks = state.localTracks,
                        enabledPlatforms = state.enabledPlatformIds
                    )
                )
            }
        }
    }

    private fun buildUnifiedSearchEntries(
        query: String,
        selectedPlatform: String,
        spotubeTracks: List<TrackItem>,
        youtubeVideos: List<YouTubeItem>,
        localTracks: List<TrackItem>,
        enabledPlatforms: Set<String>
    ): List<UnifiedSearchEntry> {
        if (query.trim().length < 2) return emptyList()
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val localMatches = localTracks
            .filter { track ->
                val hay = "${track.title} ${track.artist} ${track.album}".lowercase()
                tokens.all { hay.contains(it) }
            }
            .map { track ->
                UnifiedSearchEntry.Audio(
                    track.copy(provider = "Local", providerId = "local")
                )
            }
        val audioBuckets = linkedMapOf<String, MutableList<UnifiedSearchEntry>>()
        spotubeTracks
            .filterNot {
                it.providerId.equals("catalog", ignoreCase = true) ||
                    it.providerId.equals("podcasts", ignoreCase = true) ||
                    it.providerId.equals("local", ignoreCase = true) ||
                    it.isPreviewOnly
            }
            .forEach { track ->
            val pid = track.providerId.lowercase().ifBlank { "spotube" }
            audioBuckets.getOrPut(pid) { mutableListOf() }.add(UnifiedSearchEntry.Audio(track))
        }
        val ytBucket = if (SearchPlatformId.YOUTUBE.id in enabledPlatforms) {
            youtubeVideos.map { UnifiedSearchEntry.Video(it) }
        } else {
            emptyList()
        }

        return when (selectedPlatform) {
            "all" -> {
                // YouTube first, then Spotube, then the rest (Open Podcasts & Local excluded from search).
                val order = listOf("youtube", "spotube", "audius", "archive", "radio", "musicbrainz")
                val buckets = mutableListOf<List<UnifiedSearchEntry>>()
                order.forEach { pid ->
                    when (pid) {
                        "youtube" -> if (ytBucket.isNotEmpty()) buckets.add(ytBucket)
                        else -> if (pid in enabledPlatforms || pid == "spotube") {
                            audioBuckets[pid]?.takeIf { it.isNotEmpty() }?.let { buckets.add(it) }
                        }
                    }
                }
                audioBuckets.forEach { (pid, list) ->
                    if (pid !in order && list.isNotEmpty()) buckets.add(list)
                }
                val interleaved = mutableListOf<UnifiedSearchEntry>()
                val maxLen = buckets.maxOfOrNull { it.size } ?: 0
                for (i in 0 until maxLen) {
                    buckets.forEach { bucket ->
                        if (i < bucket.size) interleaved.add(bucket[i])
                    }
                }
                interleaved.distinctBy { it.keyId }
            }
            "youtube" -> ytBucket.distinctBy { it.keyId }
            "spotube" -> spotubeTracks
                .filterNot {
                    it.providerId.equals("catalog", ignoreCase = true) ||
                        it.providerId.equals("podcasts", ignoreCase = true) ||
                        it.providerId.equals("local", ignoreCase = true) ||
                        it.isPreviewOnly
                }
                .map { UnifiedSearchEntry.Audio(it) }
                .distinctBy { it.keyId }
            "podcasts", "local", "catalog" -> emptyList()
            else -> spotubeTracks
                .filter { it.providerId.equals(selectedPlatform, ignoreCase = true) }
                .map { UnifiedSearchEntry.Audio(it) }
                .distinctBy { it.keyId }
        }
    }

    fun togglePlatformEnabled(platformId: String) {
        val current = _uiState.value.enabledPlatformIds
        val next = if (platformId in current) current - platformId else current + platformId
        prefs.enabledPlatformIds = next
        _uiState.update { state ->
            val nextSelected = if (
                state.selectedSearchPlatform != "all" &&
                state.selectedSearchPlatform != "spotube" &&
                state.selectedSearchPlatform != "local" &&
                state.selectedSearchPlatform !in next
            ) {
                "all"
            } else {
                state.selectedSearchPlatform
            }
            state.copy(enabledPlatformIds = next, selectedSearchPlatform = nextSelected)
        }
        if (_uiState.value.searchQuery.length >= 2) {
            searchAll(_uiState.value.searchQuery)
        }
        if (platformId == SearchPlatformId.YOUTUBE.id) {
            warmUpMixCollages(force = true)
        }
    }

    fun enableAllPlatforms() {
        val allIds = SearchPlatformId.defaultIds
        prefs.enabledPlatformIds = allIds
        _uiState.update { it.copy(enabledPlatformIds = allIds, statusMessage = "All platforms enabled") }
        warmUpMixCollages()
    }

    fun toggleRestrictionFreeOnly() {
        val next = !_uiState.value.restrictionFreeOnly
        prefs.restrictionFreeOnly = next
        _uiState.update { it.copy(restrictionFreeOnly = next) }
        if (_uiState.value.searchQuery.length >= 2) {
            searchAll(_uiState.value.searchQuery)
        }
    }

    fun exportPlaylistsToUri(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val cur = _uiState.value
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = PlaylistBackupCodec.encode(cur.savedPlaylists, cur.playlistCustomizations)
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Could not open export destination.")
                    cur.savedPlaylists.size
                }
            }
            result.onSuccess { count ->
                _uiState.update { it.copy(statusMessage = "Exported $count playlists to JSON") }
            }.onFailure { err ->
                Log.w("LowkeyVM", "Playlist export failed", err)
                _uiState.update { it.copy(statusMessage = "Export failed: ${err.message}") }
            }
        }
    }

    fun importPlaylistsFromUri(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val maxBytes = 2 * 1024 * 1024
                    val bytes = app.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            if (out.size() + n > maxBytes) {
                                throw IllegalArgumentException("Backup file exceeds 2 MB limit.")
                            }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    } ?: throw IllegalStateException("Could not read backup file.")
                    PlaylistBackupCodec.decode(String(bytes, Charsets.UTF_8))
                }
            }
            result.onSuccess { backup ->
                val cur = _uiState.value
                val mergedPlaylists = PlaylistBackupCodec.mergePlaylists(cur.savedPlaylists, backup.playlists)
                val mergedCustom = cur.playlistCustomizations + backup.customizations
                withContext(Dispatchers.IO) {
                    prefs.saveSavedPlaylists(mergedPlaylists)
                    prefs.savePlaylistCustomizations(mergedCustom)
                }
                _uiState.update {
                    it.copy(
                        savedPlaylists = mergedPlaylists,
                        playlistCustomizations = mergedCustom,
                        statusMessage = "Imported ${backup.playlists.size} playlists"
                    )
                }
                warmUpMixCollages()
            }.onFailure { err ->
                Log.w("LowkeyVM", "Playlist import failed", err)
                _uiState.update { it.copy(statusMessage = "Import failed: ${err.message}") }
            }
        }
    }

    fun markPlaylistDeleteReady(mixId: String?) {
        _uiState.update { it.copy(deleteReadyMixId = mixId) }
    }

    fun deletePlaylistMix(mix: PlaylistMix) {
        val nextHidden = _uiState.value.hiddenPlaylistNames + mix.name.lowercase()
        prefs.hiddenPlaylistNames = nextHidden
        _uiState.update { state ->
            state.copy(
                hiddenPlaylistNames = nextHidden,
                deleteReadyMixId = null,
                regionalMoodMixes = state.regionalMoodMixes.filterNot { it.id == mix.id || it.name.equals(mix.name, ignoreCase = true) },
                recommendedMixes = state.recommendedMixes.filterNot { it.id == mix.id },
                statusMessage = "Deleted “${mix.name}”"
            )
        }
    }

    @OptIn(UnstableApi::class)
    fun playQueue(
        tracks: List<TrackItem>,
        startIndex: Int = 0,
        playlistId: String = "custom",
        playlistName: String = _uiState.value.activePlaylistName.ifBlank { "Now Playing" }
    ) {
        if (tracks.isEmpty()) return
        playUnifiedQueue(
            entries = tracks.map { UnifiedSearchEntry.Audio(it) },
            startIndex = startIndex,
            playlistId = playlistId,
            playlistName = playlistName
        )
    }

    private fun isHybridGaplessActive(state: LowkeyUiState): Boolean =
        !state.youtubeVideoEnabled && state.preferOpenAudioGapless

    private fun upgradeEntrySyncIfHybrid(
        entry: UnifiedSearchEntry,
        state: LowkeyUiState
    ): UnifiedSearchEntry {
        if (!isHybridGaplessActive(state)) return entry
        val vid = (entry as? UnifiedSearchEntry.Video)?.video ?: return entry
        if (vid.isEmbedRestricted) return entry
        val match = repo.findCachedOrLocalOpenAudioMatch(
            video = vid,
            localTracks = state.localTracks,
            offlineTracks = state.offlineTracks
        ) ?: return entry
        val gaplessTrack = match.copy(
            provider = if (match.provider.contains("Gapless")) match.provider else "${match.provider} · Gapless"
        )
        if (hybridVideoOrigins.size > 200) hybridVideoOrigins.clear()
        hybridVideoOrigins[gaplessTrack.id] = vid
        return UnifiedSearchEntry.Audio(gaplessTrack)
    }

    private fun scheduleHybridPrematch(currentIndex: Int) {
        hybridPrematchJob?.cancel()
        val snapshot = _uiState.value
        if (!isHybridGaplessActive(snapshot) || snapshot.queue.size <= 1 || currentIndex !in snapshot.queue.indices) return
        hybridPrematchJob = viewModelScope.launch {
            val offsets = listOf(1, 2).distinct()
            for (offset in offsets) {
                val targetIdx = (currentIndex + offset) % snapshot.queue.size
                if (targetIdx == currentIndex) continue
                val curState = _uiState.value
                if (!isHybridGaplessActive(curState)) return@launch
                val entry = curState.queue.getOrNull(targetIdx) as? UnifiedSearchEntry.Video ?: continue
                if (entry.video.isEmbedRestricted) continue
                val match = repo.findOpenAudioSubstitute(
                    video = entry.video,
                    localTracks = curState.localTracks,
                    offlineTracks = curState.offlineTracks,
                    enabledPlatforms = curState.enabledPlatformIds
                ) ?: continue
                val gaplessTrack = match.copy(
                    provider = if (match.provider.contains("Gapless")) match.provider else "${match.provider} · Gapless"
                )
                if (hybridVideoOrigins.size > 200) hybridVideoOrigins.clear()
                hybridVideoOrigins[gaplessTrack.id] = entry.video
                _uiState.update { latest ->
                    val existing = latest.queue.getOrNull(targetIdx) as? UnifiedSearchEntry.Video
                    if (existing?.video?.videoId != entry.video.videoId) latest
                    else {
                        val updatedQueue = latest.queue.toMutableList().apply {
                            set(targetIdx, UnifiedSearchEntry.Audio(gaplessTrack))
                        }
                        latest.copy(
                            queue = updatedQueue,
                            activePlaylistTracks = if (latest.activePlaylistTracks.size == updatedQueue.size) {
                                latest.activePlaylistTracks.toMutableList().apply {
                                    if (getOrNull(targetIdx) == existing) set(targetIdx, UnifiedSearchEntry.Audio(gaplessTrack))
                                }
                            } else latest.activePlaylistTracks
                        )
                    }
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    fun playUnifiedQueue(
        entries: List<UnifiedSearchEntry>,
        startIndex: Int = 0,
        playlistId: String = "custom",
        playlistName: String = _uiState.value.activePlaylistName.ifBlank { "Now Playing" }
    ) {
        if (entries.isEmpty()) return
        searchMixJob?.cancel()
        searchMixGeneration++
        val safeIndex = startIndex.coerceIn(0, entries.lastIndex)
        val stateNow = _uiState.value
        val resolvedEntries = if (isHybridGaplessActive(stateNow)) {
            entries.mapIndexed { i, e -> if (i == safeIndex) upgradeEntrySyncIfHybrid(e, stateNow) else e }
        } else {
            entries
        }
        _uiState.update {
            it.copy(
                queue = resolvedEntries,
                activePlaylistName = playlistName
            )
        }
        playUnifiedAt(safeIndex, playlistIdHint = playlistId, playlistNameHint = playlistName)
    }

    private fun recordTasteEvent(entry: UnifiedSearchEntry, kind: ListenEventKind) {
        val updated = OnDeviceTasteEngine.recordSignal(
            snapshot = tasteSnapshot,
            entry = entry,
            kind = kind,
            mode = _uiState.value.greetingSlot.mode,
            nowMs = System.currentTimeMillis()
        )
        tasteSnapshot = updated
        viewModelScope.launch(Dispatchers.IO) {
            prefs.saveTasteSnapshot(updated)
        }
    }

    private fun beginTrackingEntry(entry: UnifiedSearchEntry, durationHintMs: Long = 0L) {
        trackedEntry = entry
        trackedStartWallMs = System.currentTimeMillis()
        trackedLastPosMs = 0L
        trackedAccumulatedListenMs = 0L
        trackedDurationMs = durationHintMs
    }

    private fun flushOutgoingTrackedEntry(isNaturalEnd: Boolean) {
        val prev = trackedEntry ?: return
        trackedEntry = null
        val elapsedWallMs = (System.currentTimeMillis() - trackedStartWallMs).coerceAtLeast(0L)
        val effectivePlayedMs = if (trackedAccumulatedListenMs > 0L) {
            trackedAccumulatedListenMs
        } else {
            minOf(elapsedWallMs, 15_000L)
        }
        val kind = OnDeviceTasteEngine.classifyDwellEvent(
            playedMs = effectivePlayedMs,
            durationMs = trackedDurationMs,
            isNaturalEnd = isNaturalEnd
        )
        recordTasteEvent(prev, kind)
        when (kind) {
            ListenEventKind.COMPLETED -> {
                consecutiveEarlySkips = 0
                sessionSkippedArtists.clear()
                if (prev is UnifiedSearchEntry.Video && !prev.video.isEmbedRestricted) {
                    lastCompletedYouTubeId = prev.video.videoId
                }
            }
            ListenEventKind.EARLY_SKIP -> {
                consecutiveEarlySkips++
                val (artistKey, _) = OnDeviceTasteEngine.extractArtistIdentity(prev)
                if (artistKey != "unknown") sessionSkippedArtists.add(artistKey)
                val state = _uiState.value
                if (consecutiveEarlySkips >= 2 && state.queue.size > 2) {
                    val adapted = OnDeviceTasteEngine.adaptQueueOnRepeatedSkip(
                        queue = state.queue,
                        currentIndex = state.currentQueueIndex,
                        skippedArtistKeys = sessionSkippedArtists
                    )
                    if (adapted != state.queue) {
                        _uiState.update { it.copy(queue = adapted) }
                        if (!state.isMixedMediaQueue) {
                            mediaController?.let { controller ->
                                val curIdx = controller.currentMediaItemIndex
                                if (curIdx >= 0 && curIdx + 1 < controller.mediaItemCount) {
                                    val tailItems = adapted.drop(curIdx + 1)
                                        .filterIsInstance<UnifiedSearchEntry.Audio>()
                                        .map { toMediaItem(it.track, "queue", state.activePlaylistName.ifBlank { "Now Playing" }) }
                                    if (tailItems.isNotEmpty()) {
                                        controller.replaceMediaItems(curIdx + 1, controller.mediaItemCount, tailItems)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            else -> consecutiveEarlySkips = 0
        }
    }

    @OptIn(UnstableApi::class)
    fun playUnifiedAt(
        index: Int,
        playlistIdHint: String? = null,
        playlistNameHint: String? = null,
        resetVideoToAudio: Boolean = true,
        preservePositionMs: Long = 0L
    ) {
        flushOutgoingTrackedEntry(isNaturalEnd = false)
        val state = _uiState.value
        val effectiveVideoEnabled = if (resetVideoToAudio) false else state.youtubeVideoEnabled
        if (resetVideoToAudio && state.youtubeVideoEnabled) {
            prefs.youtubeVideoEnabled = false
        }
        val effectiveState = state.copy(youtubeVideoEnabled = effectiveVideoEnabled)
        val rawTarget = effectiveState.queue.getOrNull(index) ?: return
        val target = upgradeEntrySyncIfHybrid(rawTarget, effectiveState)
        val currentQueue = if (target != rawTarget) {
            effectiveState.queue.toMutableList().apply { set(index, target) }
        } else {
            effectiveState.queue
        }
        if (target != rawTarget) {
            _uiState.update { it.copy(queue = currentQueue, youtubeVideoEnabled = effectiveVideoEnabled) }
        } else if (resetVideoToAudio && state.youtubeVideoEnabled) {
            _uiState.update { it.copy(youtubeVideoEnabled = false) }
        }
        val playlistId = playlistIdHint ?: cachedInitialSnapshot?.playlistId ?: "unified"
        val playlistName = playlistNameHint ?: state.activePlaylistName.ifBlank { "Now Playing" }
        val isMixed = currentQueue.any { it is UnifiedSearchEntry.Video }
        if (isHybridGaplessActive(_uiState.value)) {
            scheduleHybridPrematch(index)
        }

        when (target) {
            is UnifiedSearchEntry.Video -> {
                mediaController?.pause()
                val startPosMs = preservePositionMs.coerceAtLeast(0L)
                _progressState.update { it.copy(youtubePositionMs = startPosMs, youtubeDurationMs = 0L) }
                _uiState.update {
                    it.copy(
                        activePlaylistName = playlistName,
                        currentQueueIndex = index,
                        isPlaying = false,
                        youtubeVideoEnabled = effectiveVideoEnabled,
                        shouldPreCueShadow = false
                    )
                }
                if (target.video.isEmbedRestricted) {
                    persistUnifiedSnapshot(playlistIdHint = playlistId, positionMsOverride = startPosMs)
                    openRestrictedVideoInBrowser(target.video)
                    return
                }
                beginTrackingEntry(target)
                _uiState.update {
                    it.copy(
                        activeYouTubeVideo = target.video,
                        activeBrowserVideo = null,
                        youtubeIsPlaying = true,
                        youtubeVideoEnabled = effectiveVideoEnabled
                    )
                }
                lastPersistedUnifiedPosMs = startPosMs
                persistUnifiedSnapshot(playlistIdHint = playlistId, positionMsOverride = startPosMs)
                syncYouTubeForegroundService(video = target.video, playing = true, positionMs = startPosMs)
                if (resetVideoToAudio) {
                    _youtubeJsCommands.tryEmit("window.__lowkeySetAudioOnly && window.__lowkeySetAudioOnly(true);")
                }
                lastSponsorLookupVideoId = null
                fetchSponsorSegmentsAsync(target.video.videoId)
            }
            is UnifiedSearchEntry.Audio -> {
                val track = target.track
                _youtubeJsCommands.tryEmit(
                    "window.__lowkeyControl && window.__lowkeyControl('pause'); " +
                        "window.__lowkeySetAudioOnly && window.__lowkeySetAudioOnly(true);"
                )
                _browserJsCommands.tryEmit("window.__lowkeyBrowserControl && window.__lowkeyBrowserControl('pause');")
                syncYouTubeForegroundService(video = null, playing = false)
                _progressState.update { it.copy(audioPositionMs = 0L, youtubePositionMs = 0L, youtubeDurationMs = 0L) }
                _uiState.update {
                    it.copy(
                        activePlaylistName = playlistName,
                        currentQueueIndex = index,
                        isPlaying = true,
                        activeYouTubeVideo = null,
                        activeBrowserVideo = null,
                        youtubeIsPlaying = false,
                        youtubeVideoEnabled = effectiveVideoEnabled,
                        shouldPreCueShadow = false
                    )
                }
                persistUnifiedSnapshot(playlistIdHint = playlistId, positionMsOverride = 0L)
                beginTrackingEntry(target)

                val audioOnlyTracks = currentQueue.filterIsInstance<UnifiedSearchEntry.Audio>().map { it.track }
                if (audioOnlyTracks.isNotEmpty()) {
                    val snapIdx = if (isMixed) {
                        audioOnlyTracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                    } else {
                        index.coerceIn(0, audioOnlyTracks.lastIndex)
                    }
                    viewModelScope.launch(Dispatchers.IO) {
                        prefs.savePlaybackSnapshot(
                            PlaybackSnapshot(
                                playlistId = playlistId,
                                playlistName = playlistName,
                                queue = audioOnlyTracks,
                                currentIndex = snapIdx,
                                positionMs = 0L
                            )
                        )
                    }
                }

                runWithController { controller ->
                    val activeRepeat = _uiState.value.repeatMode
                    if (isMixed || activeRepeat == LowkeyRepeatMode.OFF) {
                        controller.shuffleModeEnabled = false
                        controller.repeatMode = activeRepeat.toMedia3()
                        controller.setMediaItems(listOf(toMediaItem(track, playlistId, playlistName)), 0, 0L)
                        controller.prepare()
                        controller.play()
                    } else {
                        val sameListLoaded = controller.mediaItemCount == audioOnlyTracks.size &&
                            audioOnlyTracks.isNotEmpty() &&
                            controller.getMediaItemAt(0).mediaId == audioOnlyTracks.first().id &&
                            controller.getMediaItemAt(controller.mediaItemCount - 1).mediaId == audioOnlyTracks.last().id
                        controller.shuffleModeEnabled = _uiState.value.shuffleEnabled
                        controller.repeatMode = activeRepeat.toMedia3()
                        if (sameListLoaded && controller.playbackState != Player.STATE_IDLE) {
                            controller.seekToDefaultPosition(index)
                            controller.play()
                        } else {
                            val mediaItems = audioOnlyTracks.map { toMediaItem(it, playlistId, playlistName) }
                            controller.setMediaItems(mediaItems, index, 0L)
                            controller.prepare()
                            controller.play()
                        }
                    }
                }
            }
        }
    }

    private fun ensureControllerQueueLoaded(controller: MediaController, state: LowkeyUiState): Boolean {
        if (controller.playbackState != Player.STATE_IDLE || state.queue.isEmpty()) return false
        val current = state.currentEntry ?: return false
        if (current !is UnifiedSearchEntry.Audio) return false
        val snap = cachedInitialSnapshot
        val playlistId = snap?.playlistId ?: "restored"
        if (state.isMixedMediaQueue || state.repeatMode == LowkeyRepeatMode.OFF) {
            controller.shuffleModeEnabled = false
            controller.repeatMode = state.repeatMode.toMedia3()
            controller.setMediaItems(listOf(toMediaItem(current.track, playlistId, state.activePlaylistName)), 0, _progressState.value.audioPositionMs)
            controller.prepare()
            return true
        }
        val audioTracks = state.queue.filterIsInstance<UnifiedSearchEntry.Audio>().map { it.track }
        if (audioTracks.isEmpty()) return false
        val mediaItems = audioTracks.map { toMediaItem(it, playlistId, state.activePlaylistName) }
        val idx = state.currentQueueIndex.coerceIn(0, mediaItems.lastIndex)
        controller.shuffleModeEnabled = state.shuffleEnabled
        controller.repeatMode = state.repeatMode.toMedia3()
        controller.setMediaItems(mediaItems, idx, _progressState.value.audioPositionMs)
        controller.prepare()
        return true
    }

    fun addTrackToQueue(track: TrackItem) {
        addUnifiedToQueue(UnifiedSearchEntry.Audio(track))
    }

    fun addUnifiedToQueue(entry: UnifiedSearchEntry) {
        val state = _uiState.value
        val title = when (entry) {
            is UnifiedSearchEntry.Audio -> entry.track.title
            is UnifiedSearchEntry.Video -> entry.video.title
        }
        if (state.queue.isEmpty()) {
            playUnifiedQueue(listOf(entry), startIndex = 0, playlistId = "queue", playlistName = "Play Queue")
            _uiState.update { it.copy(statusMessage = "Playing “$title”") }
            return
        }
        val hadMixed = state.isMixedMediaQueue
        val updated = state.queue + entry
        _uiState.update { it.copy(queue = updated, statusMessage = "Added “$title” to queue") }
        persistUnifiedSnapshot()
        runWithController { controller ->
            val activeRepeat = _uiState.value.repeatMode
            if (!hadMixed && activeRepeat != LowkeyRepeatMode.OFF && entry is UnifiedSearchEntry.Audio) {
                ensureControllerQueueLoaded(controller, _uiState.value)
                val item = toMediaItem(entry.track, "queue", _uiState.value.activePlaylistName.ifBlank { "Queue" })
                controller.addMediaItem(item)
                if (controller.playbackState == Player.STATE_IDLE) {
                    controller.prepare()
                }
            } else if (!hadMixed && entry is UnifiedSearchEntry.Video && state.currentEntry is UnifiedSearchEntry.Audio) {
                // Transitioning from pure-audio queue to a mixed queue: trim queued ExoPlayer items after current
                // so STATE_ENDED advances cleanly via playUnifiedAt when this track ends.
                val curIdx = controller.currentMediaItemIndex
                if (curIdx >= 0 && curIdx + 1 < controller.mediaItemCount) {
                    controller.removeMediaItems(curIdx + 1, controller.mediaItemCount)
                }
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val state = _uiState.value
        val result = QueueOperations.moveItem(state.queue, state.currentQueueIndex, fromIndex, toIndex)
        if (result.queue == state.queue && result.currentIndex == state.currentQueueIndex) return
        if (!state.isMixedMediaQueue && state.repeatMode != LowkeyRepeatMode.OFF) {
            mediaController?.let { controller ->
                ensureControllerQueueLoaded(controller, state)
                if (fromIndex in 0 until controller.mediaItemCount && toIndex in 0 until controller.mediaItemCount) {
                    controller.moveMediaItem(fromIndex, toIndex)
                }
            }
        }
        val nextState = state.copy(queue = result.queue, currentQueueIndex = result.currentIndex)
        _uiState.update { nextState }
        persistUnifiedSnapshot(nextState)
    }

    fun removeQueueItem(index: Int) {
        val state = _uiState.value
        if (index !in state.queue.indices) return
        if (state.queue.size <= 1) {
            clearQueue()
            return
        }
        val result = QueueOperations.removeItem(state.queue, state.currentQueueIndex, index)
        if (result.removedActiveTrack) {
            _uiState.update { it.copy(queue = result.queue, currentQueueIndex = result.currentIndex) }
            if (result.currentIndex in result.queue.indices) {
                playUnifiedAt(result.currentIndex)
            }
            return
        }
        // In REPEAT_MODE_OFF, ExoPlayer holds only the single active item so skipping/removing by queue index would stop playback.
        if (!state.isMixedMediaQueue && state.repeatMode != LowkeyRepeatMode.OFF) {
            mediaController?.let { controller ->
                if (index in 0 until controller.mediaItemCount) {
                    controller.removeMediaItem(index)
                }
            }
        }
        val nextState = state.copy(
            queue = result.queue,
            currentQueueIndex = result.currentIndex,
            statusMessage = "Removed track from queue"
        )
        _uiState.update { nextState }
        persistUnifiedSnapshot(nextState)
    }

    fun renameActiveQueue(rawName: String) {
        val clean = rawName.trim().replace(Regex("\\s+"), " ").take(40)
        if (clean.isBlank()) return
        val nextState = _uiState.value.copy(
            activePlaylistName = clean,
            statusMessage = "Queue renamed to “$clean”"
        )
        _uiState.update { nextState }
        persistUnifiedSnapshot(nextState)
    }

    fun togglePlayPause() {
        val state = _uiState.value
        if (state.activeBrowserVideo != null) {
            _browserJsCommands.tryEmit("window.__lowkeyBrowserControl && window.__lowkeyBrowserControl('toggle');")
            return
        }
        if (state.activeYouTubeVideo != null) {
            val nextPlay = !state.youtubeIsPlaying
            _uiState.update { it.copy(youtubeIsPlaying = nextPlay) }
            _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('${if (nextPlay) "play" else "pause"}');")
            persistUnifiedSnapshot(positionMsOverride = _progressState.value.youtubePositionMs)
            return
        }
        runWithController { controller ->
            if (controller.isPlaying) {
                controller.pause()
            } else {
                ensureControllerQueueLoaded(controller, _uiState.value)
                if (controller.playbackState == Player.STATE_ENDED) {
                    controller.seekTo(0L)
                }
                controller.play()
            }
        }
    }

    fun pauseIfPlaying(): Boolean {
        val state = _uiState.value
        if (state.activeBrowserVideo != null) {
            _browserJsCommands.tryEmit("window.__lowkeyBrowserControl && window.__lowkeyBrowserControl('pause');")
            return true
        }
        if (state.activeYouTubeVideo != null && state.youtubeIsPlaying) {
            _uiState.update { it.copy(youtubeIsPlaying = false) }
            _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('pause');")
            return true
        }
        val controller = mediaController
        if (controller != null && controller.isPlaying) {
            controller.pause()
            return true
        }
        return false
    }

    fun resumeIfPaused() {
        val state = _uiState.value
        if (state.activeBrowserVideo != null) {
            _browserJsCommands.tryEmit("window.__lowkeyBrowserControl && window.__lowkeyBrowserControl('play');")
            return
        }
        if (state.activeYouTubeVideo != null) {
            if (!state.youtubeIsPlaying) {
                _uiState.update { it.copy(youtubeIsPlaying = true) }
                _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('play');")
            }
            return
        }
        runWithController { controller ->
            if (!controller.isPlaying) {
                ensureControllerQueueLoaded(controller, _uiState.value)
                if (controller.playbackState == Player.STATE_ENDED) {
                    controller.seekTo(0L)
                }
                controller.play()
            }
        }
    }

    fun skipNext(isAutoAdvance: Boolean = false) {
        flushOutgoingTrackedEntry(isNaturalEnd = isAutoAdvance)
        val state = _uiState.value
        val list = state.queue
        if (list.isEmpty()) return
        if (!state.isMixedMediaQueue &&
            state.repeatMode != LowkeyRepeatMode.OFF &&
            state.activeYouTubeVideo == null &&
            state.activeBrowserVideo == null
        ) {
            runWithController { controller ->
                ensureControllerQueueLoaded(controller, _uiState.value)
                controller.seekToNextMediaItem()
            }
            return
        }
        val nextIndex = if (state.shuffleEnabled && list.size > 1) {
            val candidates = list.indices.filter { it != state.currentQueueIndex }
            candidates.random()
        } else {
            (state.currentQueueIndex + 1) % list.size
        }
        playUnifiedAt(nextIndex)
    }

    fun skipPrevious() {
        val state = _uiState.value
        val list = state.queue
        if (list.isEmpty()) return
        if (!state.isMixedMediaQueue &&
            state.repeatMode != LowkeyRepeatMode.OFF &&
            state.activeYouTubeVideo == null &&
            state.activeBrowserVideo == null
        ) {
            runWithController { controller ->
                ensureControllerQueueLoaded(controller, _uiState.value)
                controller.seekToPreviousMediaItem()
            }
            return
        }
        val activePosMs = if (state.activeYouTubeVideo != null) _progressState.value.youtubePositionMs else _progressState.value.audioPositionMs
        if (activePosMs > 3_000L) {
            seekTo(0L)
            return
        }
        flushOutgoingTrackedEntry(isNaturalEnd = false)
        val prevIndex = if (state.currentQueueIndex > 0) state.currentQueueIndex - 1 else list.lastIndex
        playUnifiedAt(prevIndex)
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        if (_uiState.value.activeYouTubeVideo != null) {
            _progressState.update { it.copy(youtubePositionMs = clamped) }
            val sec = clamped / 1000.0
            _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('seek', $sec);")
            return
        }
        val controller = mediaController
        if (controller != null) {
            ensureControllerQueueLoaded(controller, _uiState.value)
            controller.seekTo(clamped)
        }
        _progressState.update { it.copy(audioPositionMs = clamped) }
    }

    fun setVolume(volume: Float, persist: Boolean = true) {
        val clamped = volume.coerceIn(0f, 1f)
        if (persist) {
            prefs.volume = clamped
        }
        mediaController?.volume = clamped
        _uiState.update { it.copy(volume = clamped) }
        if (_uiState.value.activeYouTubeVideo != null) {
            val mapped = LowkeyAudioEffects.mapVolumeToGain(clamped, _uiState.value.audioAntiDistortion)
            _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('volume', $mapped);")
        }
    }

    private fun syncAudioSettingsToService() {
        val state = _uiState.value
        val args = bundleOf(
            PlaybackService.EXTRA_AUDIO_PROFILE_ID to state.audioSoundProfile.id,
            PlaybackService.EXTRA_AUDIO_ANTI_DISTORTION to state.audioAntiDistortion
        )
        mediaController?.sendCustomCommand(
            SessionCommand(PlaybackService.CMD_SYNC_AUDIO_SETTINGS, Bundle.EMPTY),
            args
        )
    }

    fun setAudioSoundProfile(profile: AudioSoundProfile) {
        prefs.audioSoundProfileId = profile.id
        _uiState.update {
            it.copy(
                audioSoundProfile = profile,
                statusMessage = "Sound profile: ${profile.label}"
            )
        }
        syncAudioSettingsToService()
    }

    fun toggleAudioAntiDistortion(enabled: Boolean) {
        prefs.audioAntiDistortion = enabled
        _uiState.update {
            it.copy(
                audioAntiDistortion = enabled,
                statusMessage = if (enabled) "Anti-distortion limiter ON" else "Anti-distortion limiter OFF"
            )
        }
        syncAudioSettingsToService()
        if (_uiState.value.activeYouTubeVideo != null) {
            val mapped = LowkeyAudioEffects.mapVolumeToGain(_uiState.value.volume, enabled)
            _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('volume', $mapped);")
        }
    }

    fun toggleAudioDataSaver(enabled: Boolean) {
        prefs.audioDataSaver = enabled
        _uiState.update {
            it.copy(
                audioDataSaver = enabled,
                statusMessage = if (enabled) "Data Saver ON (lower audio bitrate)" else "Full audio quality ON"
            )
        }
        _youtubeJsCommands.tryEmit("window.__lowkeySetDataSaver && window.__lowkeySetDataSaver($enabled);")
    }

    fun toggleMute() {
        val next = if (_uiState.value.volume > 0.01f) 0f else 0.85f
        setVolume(next)
    }

    fun toggleShuffle() {
        val next = !_uiState.value.shuffleEnabled
        if (!_uiState.value.isMixedMediaQueue) {
            mediaController?.shuffleModeEnabled = next
        }
        _uiState.update {
            it.copy(
                shuffleEnabled = next,
                statusMessage = if (next) "Shuffle ON" else "Shuffle OFF"
            )
        }
        persistUnifiedSnapshot()
    }

    private fun syncAudioControllerForRepeatChange(
        controller: MediaController,
        state: LowkeyUiState,
        nextMode: LowkeyRepeatMode
    ) {
        if (state.activeYouTubeVideo != null || state.activeBrowserVideo != null) {
            controller.repeatMode = nextMode.toMedia3()
            return
        }
        if (state.isMixedMediaQueue) {
            controller.shuffleModeEnabled = false
            controller.repeatMode = nextMode.toMedia3()
            return
        }
        val audioTracks = state.queue.filterIsInstance<UnifiedSearchEntry.Audio>().map { it.track }
        if (audioTracks.isEmpty() || controller.mediaItemCount == 0) {
            controller.repeatMode = nextMode.toMedia3()
            return
        }
        val playlistId = cachedInitialSnapshot?.playlistId ?: cachedUnifiedSnapshot?.playlistId ?: "unified"
        val playlistName = state.activePlaylistName.ifBlank { "Now Playing" }
        if (nextMode == LowkeyRepeatMode.OFF) {
            val cur = controller.currentMediaItemIndex.coerceIn(0, controller.mediaItemCount - 1)
            if (cur + 1 < controller.mediaItemCount) {
                controller.removeMediaItems(cur + 1, controller.mediaItemCount)
            }
            if (cur > 0) {
                controller.removeMediaItems(0, cur)
            }
            controller.shuffleModeEnabled = false
            controller.repeatMode = Player.REPEAT_MODE_OFF
            return
        }
        if (controller.mediaItemCount == 1 && audioTracks.size > 1) {
            val targetIdx = state.currentQueueIndex.coerceIn(0, audioTracks.lastIndex)
            val before = audioTracks.take(targetIdx).map { toMediaItem(it, playlistId, playlistName) }
            val after = audioTracks.drop(targetIdx + 1).map { toMediaItem(it, playlistId, playlistName) }
            if (after.isNotEmpty()) controller.addMediaItems(1, after)
            if (before.isNotEmpty()) controller.addMediaItems(0, before)
        }
        controller.shuffleModeEnabled = state.shuffleEnabled
        controller.repeatMode = nextMode.toMedia3()
    }

    fun toggleRepeat() {
        val prevState = _uiState.value
        val next = prevState.repeatMode.next()
        mediaController?.let { controller ->
            syncAudioControllerForRepeatChange(controller, prevState, next)
        }
        val msg = when (next) {
            LowkeyRepeatMode.ALL -> "Repeat Playlist — repeats whole playlist"
            LowkeyRepeatMode.ONE -> "Repeat One — repeats current song"
            LowkeyRepeatMode.OFF -> "Repeat Off — stops after current song"
        }
        _uiState.update {
            it.copy(
                repeatMode = next,
                statusMessage = msg
            )
        }
        persistUnifiedSnapshot()
    }

    fun downloadOffline(track: TrackItem) {
        if (track.id in _uiState.value.downloadingIds) return
        if (_uiState.value.offlineTracks.any { it.id == track.id }) {
            _uiState.update { it.copy(statusMessage = "“${track.title}” is already saved in Local") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    downloadingIds = it.downloadingIds + track.id,
                    statusMessage = "Downloading “${track.title}” for offline…"
                )
            }
            val result = runCatching { repo.downloadTrackOffline(track) }
            result.onSuccess { cached ->
                val current = _uiState.value.offlineTracks.filterNot { it.id == cached.id }
                val updated = listOf(cached) + current
                withContext(Dispatchers.IO) {
                    prefs.saveOfflineTracks(updated)
                }
                recordTasteEvent(UnifiedSearchEntry.Audio(cached), ListenEventKind.SAVED)
                _uiState.update {
                    it.copy(
                        offlineTracks = updated,
                        downloadingIds = it.downloadingIds - track.id,
                        statusMessage = "Saved “${cached.title}” offline (available in Local)"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        downloadingIds = it.downloadingIds - track.id,
                        statusMessage = "Offline download failed: ${err.message}"
                    )
                }
            }
        }
    }

    /**
     * Plays a single clicked search result immediately without adding homogeneous search
     * duplicates to the queue, then asynchronously builds a diverse radio/album/artist mix
     * using Lowkey's playlist creation pipeline.
     */
    @OptIn(UnstableApi::class)
    fun playSearchResultWithMix(
        entry: UnifiedSearchEntry,
        searchQuery: String = _uiState.value.searchQuery
    ) {
        if (entry is UnifiedSearchEntry.Video && entry.video.isEmbedRestricted) {
            openRestrictedVideoInBrowser(entry.video)
            return
        }
        val rawTitle = OnDeviceTasteEngine.entryTitle(entry)
        val seedLabel = OnDeviceTasteEngine.cleanDisplaySongName(rawTitle, searchQuery)
        val playlistName = "Mix · $seedLabel"
        val tempPlaylistId = "search-mix-${searchMixGeneration + 1}"
        playUnifiedQueue(
            entries = listOf(entry),
            startIndex = 0,
            playlistId = tempPlaylistId,
            playlistName = playlistName
        )
        val gen = searchMixGeneration
        val playlistId = "search-mix-$gen"
        _uiState.update { it.copy(statusMessage = "Playing “$seedLabel” — building mix…") }

        val snapshot = _uiState.value
        val enabled = snapshot.enabledPlatformIds
        if (enabled.isEmpty() && snapshot.selectedSearchPlatform != "local") return

        searchMixJob = viewModelScope.launch {
            val tail = runCatching {
                buildSearchMixTailForEntry(
                    entry = entry,
                    searchQuery = searchQuery,
                    snapshot = snapshot
                )
            }.getOrDefault(emptyList())
            if (gen != searchMixGeneration) return@launch
            appendTailToActiveQueue(
                tail = tail,
                expectedGen = gen,
                playlistId = playlistId,
                seedTitle = rawTitle,
                seedLabel = seedLabel,
                searchQuery = searchQuery
            )
        }
    }

    private suspend fun buildSearchMixTailForEntry(
        entry: UnifiedSearchEntry,
        searchQuery: String,
        snapshot: LowkeyUiState
    ): List<UnifiedSearchEntry> = withContext(Dispatchers.IO) {
        val enabled = snapshot.enabledPlatformIds
        val youtubeEnabled = SearchPlatformId.YOUTUBE.id in enabled
        val storeCode = snapshot.selectedLocation.storeCode
        val rawTitle = OnDeviceTasteEngine.entryTitle(entry)
        val clickedArtistOrChannel = when (entry) {
            is UnifiedSearchEntry.Video -> entry.video.channelTitle
            is UnifiedSearchEntry.Audio -> entry.track.artist
        }
        val albumHint = (entry as? UnifiedSearchEntry.Audio)?.track?.album.orEmpty()

        // Non-music audio modes (Podcasts / Live Radio) mix within their own format instead of songs.
        if (entry is UnifiedSearchEntry.Audio) {
            val pid = entry.track.providerId.lowercase()
            if (pid == "podcasts") {
                // Open Podcasts platform is hidden and disabled.
                return@withContext emptyList()
            }
            if (entry.track.isLive || pid == "radio") {
                val related = runCatching {
                    repo.searchSpotubeTracks(
                        query = searchQuery.ifBlank { entry.track.artist.ifBlank { rawTitle } },
                        storeCode = storeCode,
                        limit = 8,
                        enabledPlatforms = setOf("radio"),
                        includePreviews = false
                    )
                }.getOrDefault(emptyList())
                return@withContext related
                    .filter { it.id != entry.track.id }
                    .distinctBy { it.id }
                    .take(8)
                    .map { UnifiedSearchEntry.Audio(it) }
            }
        }

        val audioMixPlatforms = enabled
            .filterNot { it == SearchPlatformId.YOUTUBE.id || it == "radio" || it == "podcasts" }
            .toSet()

        val spokenArchiveRegex = Regex(
            "\\b(srimad|bhagavatam|swami|sermon|lecture|episodio|episode|chapter|audiobook|prayers?|oraciones|discourse)\\b",
            RegexOption.IGNORE_CASE
        )

        val seedInfoDeferred = async {
            repo.resolveSongSeedInfo(
                title = rawTitle,
                artistOrChannel = clickedArtistOrChannel,
                albumHint = albumHint,
                storeCode = storeCode
            )
        }
        val ytSeedResolveDeferred = async {
            when {
                entry is UnifiedSearchEntry.Video -> entry.video.videoId
                youtubeEnabled -> {
                    val songHead = OnDeviceTasteEngine.cleanDisplaySongName(rawTitle, searchQuery)
                    val albumPart = OnDeviceTasteEngine.cleanMovieOrAlbumName(albumHint, songHead)
                        .ifBlank { OnDeviceTasteEngine.extractAlbumOrMovieFromTitle(rawTitle, songHead) }
                    val artistPart = clickedArtistOrChannel
                        .replace(Regex("[^\\p{L}\\p{M}\\p{N}\\s]"), " ")
                        .split(Regex("\\s+"))
                        .filter { it.isNotBlank() }
                        .take(3)
                        .joinToString(" ")
                    val lookupQ = listOf(songHead, albumPart, artistPart)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    runCatching {
                        val candidates = repo.searchYouTubeEmbeddable(
                            serverBaseUrl = snapshot.serverBaseUrl,
                            query = lookupQ,
                            limit = 6,
                            embeddableOnly = snapshot.restrictionFreeOnly,
                            usePcServer = snapshot.usePcServer,
                            singleTracksOnly = true
                        ).filter { !it.isEmbedRestricted }
                        val exact = candidates.firstOrNull {
                            OnDeviceTasteEngine.isSameSongVariant(rawTitle, it.title, clickedArtistOrChannel, searchQuery)
                        }
                        (exact ?: candidates.firstOrNull())?.videoId
                    }.getOrNull()
                }
                else -> null
            }
        }

        val seedInfo: SongSeedInfo = seedInfoDeferred.await()
        val ytSeedVideoId = ytSeedResolveDeferred.await()
        val fullOnlyPlatforms = if (youtubeEnabled) {
            audioMixPlatforms.filterNot { it == "catalog" || it == "archive" }.toSet()
        } else {
            audioMixPlatforms.filterNot { it == "catalog" }.toSet()
        }

        val tasteMix = SearchTasteCatalog.buildSearchRecommendationMix(
            recentSearches = listOf(searchQuery, seedInfo.songCore, seedInfo.artist, seedInfo.albumOrMovie)
                .filter { it.isNotBlank() },
            region = snapshot.selectedLocation
        )
        val genreSeedQuery = tasteMix?.seedQueries?.drop(1)?.firstOrNull()
            ?: tasteMix?.query
            ?: listOfNotNull(
                seedInfo.artist.takeIf { it.isNotBlank() },
                snapshot.selectedLocation.styles.firstOrNull(),
                "hit songs"
            ).joinToString(" ")

        kotlinx.coroutines.coroutineScope {
            val sameAlbumYtJob = async {
                if (youtubeEnabled && seedInfo.albumOrMovie.isNotBlank()) {
                    runCatching {
                        repo.searchYouTubeEmbeddable(
                            serverBaseUrl = snapshot.serverBaseUrl,
                            query = "${seedInfo.albumOrMovie} songs",
                            limit = 6,
                            embeddableOnly = snapshot.restrictionFreeOnly,
                            usePcServer = snapshot.usePcServer,
                            singleTracksOnly = true
                        )
                    }.getOrDefault(emptyList())
                } else emptyList()
            }

            val radioYtJob = async {
                if (youtubeEnabled && !ytSeedVideoId.isNullOrBlank()) {
                    runCatching {
                        repo.fetchYouTubeRadioCandidates(
                            seedVideoId = ytSeedVideoId,
                            limit = 10,
                            embeddableOnly = snapshot.restrictionFreeOnly,
                            singleTracksOnly = true,
                            regionCode = storeCode.ifBlank { "US" }
                        )
                    }.getOrDefault(emptyList())
                } else emptyList()
            }

            val genreYtJob = async {
                if (youtubeEnabled && genreSeedQuery.isNotBlank()) {
                    runCatching {
                        repo.searchYouTubeEmbeddable(
                            serverBaseUrl = snapshot.serverBaseUrl,
                            query = genreSeedQuery,
                            limit = 6,
                            embeddableOnly = snapshot.restrictionFreeOnly,
                            usePcServer = snapshot.usePcServer,
                            singleTracksOnly = true
                        )
                    }.getOrDefault(emptyList())
                } else emptyList()
            }

            val openAudioMixJob = async {
                val mixQuery = listOf(seedInfo.albumOrMovie, seedInfo.artist)
                    .firstOrNull { it.isNotBlank() }
                    ?: genreSeedQuery
                val rawFull = if (fullOnlyPlatforms.isNotEmpty() && (entry is UnifiedSearchEntry.Audio || !youtubeEnabled)) {
                    runCatching {
                        repo.searchSpotubeTracks(
                            query = mixQuery,
                            storeCode = storeCode,
                            limit = 8,
                            enabledPlatforms = fullOnlyPlatforms,
                            includePreviews = false
                        )
                    }.getOrDefault(emptyList())
                } else emptyList()
                val localPool = if (entry is UnifiedSearchEntry.Audio && entry.track.providerId.equals("local", ignoreCase = true)) {
                    snapshot.localTracks.filter { it.id != entry.track.id }.take(8)
                } else emptyList()
                (localPool + rawFull)
                    .filter {
                        !it.isLive &&
                            !it.isPreviewOnly &&
                            !it.providerId.equals("catalog", ignoreCase = true) &&
                            !it.providerId.equals("podcasts", ignoreCase = true) &&
                            !(it.providerId.equals("archive", ignoreCase = true) && spokenArchiveRegex.containsMatchIn(it.title))
                    }
            }

            val sameAlbumYt = sameAlbumYtJob.await()
            val radioYt = radioYtJob.await()
            val genreYt = genreYtJob.await()
            val openTracks = openAudioMixJob.await()

            fun toCleanVideoEntries(list: List<YouTubeItem>): List<UnifiedSearchEntry> = list
                .filter {
                    (!snapshot.restrictionFreeOnly || !it.isEmbedRestricted) &&
                        repo.isSingleMusicTrackVideo(it)
                }
                .map { UnifiedSearchEntry.Video(it) }

            val sameAlbumYtEntries = toCleanVideoEntries(sameAlbumYt)
            val radioYtEntries = toCleanVideoEntries(radioYt)
            val genreYtEntries = toCleanVideoEntries(genreYt)
            val wave1Count = (sameAlbumYtEntries + radioYtEntries + genreYtEntries)
                .distinctBy { OnDeviceTasteEngine.entryTrackId(it) }
                .count { !OnDeviceTasteEngine.isSameSongVariant(rawTitle, OnDeviceTasteEngine.entryTitle(it), seedInfo.artist, searchQuery) } +
                openTracks.count { !OnDeviceTasteEngine.isSameSongVariant(rawTitle, it.title, seedInfo.artist, searchQuery) }

            // Wave 2 discovery: run related-artist lookups only if Wave 1 didn't supply enough diverse tracks.
            val artistPairs = if ((wave1Count < 9 || radioYtEntries.isEmpty()) && seedInfo.artist.isNotBlank()) {
                val relatedNames = runCatching {
                    repo.fetchRelatedArtistNames(seedInfo.artist, limit = 3)
                }.getOrDefault(emptyList())
                val artistQueries = (relatedNames.take(2) + listOf(seedInfo.artist))
                    .distinctBy { it.lowercase() }
                    .take(2)
                artistQueries.map { artist ->
                    async {
                        val yt = if (youtubeEnabled) {
                            runCatching {
                                repo.searchYouTubeEmbeddable(
                                    serverBaseUrl = snapshot.serverBaseUrl,
                                    query = "$artist hit songs",
                                    limit = 5,
                                    embeddableOnly = snapshot.restrictionFreeOnly,
                                    usePcServer = snapshot.usePcServer,
                                    singleTracksOnly = true
                                )
                            }.getOrDefault(emptyList())
                        } else emptyList()
                        val open = if (fullOnlyPlatforms.isNotEmpty() && (entry is UnifiedSearchEntry.Audio || !youtubeEnabled)) {
                            runCatching {
                                repo.searchSpotubeTracks(
                                    query = artist,
                                    storeCode = storeCode,
                                    limit = 4,
                                    enabledPlatforms = fullOnlyPlatforms,
                                    includePreviews = false
                                )
                            }.getOrDefault(emptyList())
                        } else emptyList()
                        yt to open
                    }
                }.map { it.await() }
            } else emptyList()

            val relatedYtEntries = toCleanVideoEntries(artistPairs.flatMap { it.first })
            val relatedOpenEntries = artistPairs.flatMap { it.second }
                .filter { !it.isPreviewOnly && !it.isLive }
                .map { UnifiedSearchEntry.Audio(it) }
            val sameAlbumOpenEntries = if (!youtubeEnabled && seedInfo.albumOrMovie.isNotBlank()) {
                openTracks
                    .filter { it.album.contains(seedInfo.albumOrMovie, ignoreCase = true) }
                    .map { UnifiedSearchEntry.Audio(it) }
            } else emptyList()

            OnDeviceTasteEngine.composeSearchMixQueueTail(
                clickedEntry = entry,
                snapshot = tasteSnapshot,
                seedTitle = rawTitle,
                seedArtist = seedInfo.artist,
                searchQuery = searchQuery,
                sameAlbumEntries = sameAlbumYtEntries + sameAlbumOpenEntries,
                radioEntries = radioYtEntries,
                relatedArtistEntries = relatedYtEntries + relatedOpenEntries,
                genreMoodEntries = genreYtEntries,
                openAudioEntries = openTracks.map { UnifiedSearchEntry.Audio(it) },
                preferOpenAudioGapless = isHybridGaplessActive(snapshot),
                mode = snapshot.greetingSlot.mode,
                targetTailSize = 15
            )
        }
    }

    @OptIn(UnstableApi::class)
    private fun appendTailToActiveQueue(
        tail: List<UnifiedSearchEntry>,
        expectedGen: Long,
        playlistId: String,
        seedTitle: String,
        seedLabel: String,
        searchQuery: String
    ) {
        if (expectedGen != searchMixGeneration) return
        val cur = _uiState.value
        if (cur.queue.isEmpty()) return

        val existingIds = cur.queue.map { OnDeviceTasteEngine.entryTrackId(it) }.toMutableSet()
        val existingTitles = cur.queue
            .map { OnDeviceTasteEngine.normalizeSongTitle(OnDeviceTasteEngine.entryTitle(it)) }
            .filter { it.length >= 4 }
            .toMutableSet()
        val filteredTail = tail.filter { cand ->
            val id = OnDeviceTasteEngine.entryTrackId(cand)
            if (!existingIds.add(id)) return@filter false
            val candTitle = OnDeviceTasteEngine.entryTitle(cand)
            if (OnDeviceTasteEngine.isSameSongVariant(seedTitle, candTitle, searchQuery = searchQuery)) {
                return@filter false
            }
            val norm = OnDeviceTasteEngine.normalizeSongTitle(candTitle)
            if (norm.length >= 4 && !existingTitles.add(norm)) return@filter false
            true
        }

        if (filteredTail.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "Playing “$seedLabel”") }
            return
        }

        val wasMixed = cur.isMixedMediaQueue
        val mergedQueue = cur.queue + filteredTail
        val nextState = cur.copy(
            queue = mergedQueue,
            statusMessage = "Mixed queue ready · ${mergedQueue.size} songs"
        )
        val nowMixed = nextState.isMixedMediaQueue
        _uiState.update { nextState }
        persistUnifiedSnapshot(nextState, playlistIdHint = playlistId)

        if (nextState.activeYouTubeVideo == null && nextState.activeBrowserVideo == null) {
            runWithController { controller ->
                if (!nowMixed && nextState.repeatMode != LowkeyRepeatMode.OFF) {
                    ensureControllerQueueLoaded(controller, nextState)
                    val newItems = filteredTail
                        .filterIsInstance<UnifiedSearchEntry.Audio>()
                        .map { toMediaItem(it.track, playlistId, nextState.activePlaylistName) }
                    if (newItems.isNotEmpty()) {
                        controller.addMediaItems(newItems)
                        if (controller.playbackState == Player.STATE_IDLE) {
                            controller.prepare()
                        }
                    }
                } else if (!wasMixed && nowMixed) {
                    val curIdx = controller.currentMediaItemIndex
                    if (curIdx >= 0 && curIdx + 1 < controller.mediaItemCount) {
                        controller.removeMediaItems(curIdx + 1, controller.mediaItemCount)
                    }
                }
            }
        }
        if (isHybridGaplessActive(nextState)) {
            scheduleHybridPrematch(nextState.currentQueueIndex)
        }
    }

    fun openYouTubeForeground(video: YouTubeItem) {
        val state = _uiState.value
        val existingIdx = state.queue.indexOfFirst {
            it is UnifiedSearchEntry.Video && it.video.videoId == video.videoId
        }
        if (existingIdx >= 0) {
            playUnifiedAt(existingIdx)
        } else {
            playSearchResultWithMix(UnifiedSearchEntry.Video(video), state.searchQuery)
        }
    }

    fun openRestrictedVideoInBrowser(video: YouTubeItem) {
        mediaController?.pause()
        _progressState.update { it.copy(youtubePositionMs = 0L, youtubeDurationMs = 0L) }
        _uiState.update {
            it.copy(
                activeYouTubeVideo = null,
                youtubeIsPlaying = false,
                isPlayerExpanded = false,
                activeBrowserVideo = video.copy(isEmbedRestricted = true)
            )
        }
        syncYouTubeForegroundService(video = video, playing = true)
    }

    fun onYouTubeEmbedRestricted() {
        val cur = _uiState.value
        val current = cur.activeYouTubeVideo ?: return
        repo.markVideoEmbedRestricted(current.videoId)
        val restricted = current.copy(isEmbedRestricted = true)
        val isMultiTrackPlaylist = cur.queue.size > 1
        var nextPlayableIndex = -1
        if (isMultiTrackPlaylist) {
            val total = cur.queue.size
            val curIdx = cur.currentQueueIndex.coerceIn(0, total - 1)
            for (step in 1 until total) {
                val candIdx = (curIdx + step) % total
                val cand = cur.queue[candIdx]
                val playable = when (cand) {
                    is UnifiedSearchEntry.Audio -> true
                    is UnifiedSearchEntry.Video -> cand.video.videoId != current.videoId && !cand.video.isEmbedRestricted
                }
                if (playable) {
                    nextPlayableIndex = candIdx
                    break
                }
            }
        }
        _uiState.update { state ->
            val updatedYt = state.youtubeSearchResults.map {
                if (it.videoId == current.videoId) restricted else it
            }
            val updatedQueue = state.queue.map { entry ->
                if (entry is UnifiedSearchEntry.Video && entry.video.videoId == current.videoId) {
                    UnifiedSearchEntry.Video(restricted)
                } else {
                    entry
                }
            }
            state.copy(
                youtubeSearchResults = updatedYt,
                queue = updatedQueue,
                unifiedSearchResults = buildUnifiedSearchEntries(
                    query = state.searchQuery,
                    selectedPlatform = state.selectedSearchPlatform,
                    spotubeTracks = state.spotubeSearchResults,
                    youtubeVideos = updatedYt,
                    localTracks = state.localTracks,
                    enabledPlatforms = state.enabledPlatformIds
                ),
                statusMessage = if (nextPlayableIndex >= 0) {
                    "Skipped restricted video — playing next restriction-free song"
                } else {
                    "Embed restricted — opening in Lowkey Shield Browser"
                }
            )
        }
        if (nextPlayableIndex >= 0) {
            playUnifiedAt(nextPlayableIndex)
        } else {
            openRestrictedVideoInBrowser(restricted)
        }
    }

    fun updateBrowserVideoState(title: String, isPlaying: Boolean) {
        val browserVideo = _uiState.value.activeBrowserVideo ?: return
        val cleanTitle = title.trim()
        val updated = if (cleanTitle.isNotBlank() && cleanTitle != browserVideo.title) {
            browserVideo.copy(title = cleanTitle)
        } else {
            browserVideo
        }
        if (updated != browserVideo) {
            _uiState.update { it.copy(activeBrowserVideo = updated) }
        }
        syncYouTubeForegroundService(video = updated, playing = isPlaying)
    }

    fun closeShieldBrowser() {
        syncYouTubeForegroundService(video = null, playing = false)
        _uiState.update { it.copy(activeBrowserVideo = null) }
    }

    fun playYouTubeAt(index: Int) {
        playUnifiedAt(index)
    }

    fun setPlayerExpanded(expanded: Boolean) {
        _uiState.update { it.copy(isPlayerExpanded = expanded) }
    }

    fun toggleYouTubeVideoMode() {
        val next = !_uiState.value.youtubeVideoEnabled
        prefs.youtubeVideoEnabled = next
        _uiState.update {
            it.copy(
                youtubeVideoEnabled = next,
                statusMessage = if (next) {
                    "Video ON — upgrading stream to HD"
                } else {
                    "Video OFF — thumbnail & audio-saver mode"
                }
            )
        }
        _youtubeJsCommands.tryEmit("window.__lowkeySetAudioOnly && window.__lowkeySetAudioOnly(${!next});")
        val stateNow = _uiState.value
        if (next) {
            val idx = stateNow.currentQueueIndex
            val curTrack = (stateNow.queue.getOrNull(idx) as? UnifiedSearchEntry.Audio)?.track
            val origVideo = curTrack?.let { hybridVideoOrigins[it.id] }
            if (origVideo != null && idx in stateNow.queue.indices) {
                val resumeMs = _progressState.value.audioPositionMs.coerceAtLeast(0L)
                val updatedQueue = stateNow.queue.toMutableList().apply { set(idx, UnifiedSearchEntry.Video(origVideo)) }
                _uiState.update { it.copy(queue = updatedQueue) }
                playUnifiedAt(
                    index = idx,
                    resetVideoToAudio = false,
                    preservePositionMs = resumeMs
                )
            }
        } else if (stateNow.preferOpenAudioGapless) {
            scheduleHybridPrematch(stateNow.currentQueueIndex)
        }
    }

    fun onYouTubeProgress(positionMs: Long, durationMs: Long, isPlaying: Boolean) {
        val cur = _uiState.value
        val currentVideo = cur.activeYouTubeVideo ?: return
        val clampedPos = positionMs.coerceAtLeast(0L)
        val clampedDur = durationMs.coerceAtLeast(0L)
        if (isPlaying) {
            val delta = clampedPos - trackedLastPosMs
            if (delta in 1L..2_500L) {
                trackedAccumulatedListenMs += delta
            }
            trackedLastPosMs = clampedPos
        }
        if (clampedDur > 0L) trackedDurationMs = clampedDur
        val curProg = _progressState.value
        if (
            curProg.youtubeDurationMs != clampedDur ||
            kotlin.math.abs(curProg.youtubePositionMs - clampedPos) >= 400L
        ) {
            _progressState.update { it.copy(youtubePositionMs = clampedPos, youtubeDurationMs = clampedDur) }
        }
        val nearEnd = cur.repeatMode == LowkeyRepeatMode.ALL && clampedDur > 12_000L && clampedPos >= (clampedDur - 15_000L)
        if (cur.youtubeIsPlaying != isPlaying || cur.shouldPreCueShadow != nearEnd) {
            _uiState.update {
                if (it.activeYouTubeVideo?.videoId != currentVideo.videoId) it
                else it.copy(youtubeIsPlaying = isPlaying, shouldPreCueShadow = nearEnd)
            }
        }
        if (lastPersistedUnifiedPosMs < 0L || kotlin.math.abs(clampedPos - lastPersistedUnifiedPosMs) >= 5_000L) {
            lastPersistedUnifiedPosMs = clampedPos
            persistUnifiedSnapshot(positionMsOverride = clampedPos)
        }
        if (lastSponsorLookupVideoId != currentVideo.videoId) {
            fetchSponsorSegmentsAsync(currentVideo.videoId)
        }
        syncYouTubeForegroundService(
            video = currentVideo,
            playing = isPlaying,
            positionMs = clampedPos,
            durationMs = clampedDur
        )
    }

    fun onYouTubeEnded() {
        val state = _uiState.value
        val activeVideo = state.activeYouTubeVideo ?: return
        val nowMs = System.currentTimeMillis()
        if (lastAutoEndedVideoId == activeVideo.videoId && (nowMs - lastAutoEndedAtMs) < 1_800L) {
            return
        }
        lastAutoEndedVideoId = activeVideo.videoId
        lastAutoEndedAtMs = nowMs
        when (state.repeatMode) {
            LowkeyRepeatMode.ONE -> {
                state.currentEntry?.let { recordTasteEvent(it, ListenEventKind.REPLAYED) }
                _progressState.update { it.copy(youtubePositionMs = 0L) }
                _uiState.update { it.copy(youtubeIsPlaying = true) }
                _youtubeJsCommands.tryEmit(
                    "window.__lowkeyResetEnded && window.__lowkeyResetEnded(); " +
                        "window.__lowkeyControl && window.__lowkeyControl('seek', 0); " +
                        "window.__lowkeyControl && window.__lowkeyControl('play_smooth');"
                )
            }
            LowkeyRepeatMode.ALL -> {
                if (state.queue.size <= 1) {
                    state.currentEntry?.let { recordTasteEvent(it, ListenEventKind.REPLAYED) }
                    _progressState.update { it.copy(youtubePositionMs = 0L) }
                    _uiState.update { it.copy(youtubeIsPlaying = true) }
                    _youtubeJsCommands.tryEmit(
                        "window.__lowkeyResetEnded && window.__lowkeyResetEnded(); " +
                            "window.__lowkeyControl && window.__lowkeyControl('seek', 0); " +
                            "window.__lowkeyControl && window.__lowkeyControl('play_smooth');"
                    )
                } else {
                    skipNext(isAutoAdvance = true)
                }
            }
            LowkeyRepeatMode.OFF -> {
                flushOutgoingTrackedEntry(isNaturalEnd = true)
                _progressState.update { it.copy(youtubePositionMs = 0L) }
                _uiState.update {
                    it.copy(
                        youtubeIsPlaying = false,
                        shouldPreCueShadow = false,
                        statusMessage = "Playback finished"
                    )
                }
                _youtubeJsCommands.tryEmit(
                    "window.__lowkeyControl && window.__lowkeyControl('pause'); " +
                        "window.__lowkeyControl && window.__lowkeyControl('seek', 0);"
                )
                syncYouTubeForegroundService(video = activeVideo, playing = false, positionMs = 0L)
                persistUnifiedSnapshot(positionMsOverride = 0L)
            }
        }
    }

    fun closeYouTubeForeground() {
        syncYouTubeForegroundService(video = null, playing = false)
        _progressState.update { it.copy(youtubePositionMs = 0L, youtubeDurationMs = 0L) }
        _uiState.update {
            it.copy(
                activeYouTubeVideo = null,
                youtubeIsPlaying = false,
                isPlayerExpanded = false
            )
        }
    }

    private fun syncYouTubeForegroundService(
        video: YouTubeItem?,
        playing: Boolean,
        positionMs: Long = _progressState.value.youtubePositionMs,
        durationMs: Long = _progressState.value.youtubeDurationMs
    ) {
        val app = getApplication<Application>()
        val controller = mediaController
        if (video == null) {
            if (lastSyncedYtNotificationKey != null) {
                lastSyncedYtNotificationKey = null
                lastSyncedYtPositionMs = -1L
                lastSyncedYtDurationMs = -1L
                if (controller != null) {
                    runCatching {
                        controller.sendCustomCommand(
                            SessionCommand(PlaybackService.CMD_CLEAR_YOUTUBE, Bundle.EMPTY),
                            Bundle.EMPTY
                        )
                    }
                } else {
                    runCatching {
                        app.startService(
                            Intent(app, PlaybackService::class.java).apply {
                                action = PlaybackService.ACTION_CLEAR_YOUTUBE
                                putExtra(PlaybackService.EXTRA_INTERNAL_TOKEN, PlaybackService.INTERNAL_TOKEN)
                            }
                        )
                    }
                }
            }
            return
        }
        val key = "${video.videoId}|${video.title}|$playing"
        val durationUpdated = durationMs > 0L && kotlin.math.abs(durationMs - lastSyncedYtDurationMs) >= 1_000L
        val posMoved = kotlin.math.abs(positionMs - lastSyncedYtPositionMs) >= 4_000L
        if (key == lastSyncedYtNotificationKey && !durationUpdated && !posMoved) return
        val firstSyncForVideo = lastSyncedYtNotificationKey == null
        lastSyncedYtNotificationKey = key
        lastSyncedYtPositionMs = positionMs
        lastSyncedYtDurationMs = durationMs

        val args = bundleOf(
            PlaybackService.EXTRA_YT_VIDEO_ID to video.videoId,
            PlaybackService.EXTRA_YT_TITLE to video.title,
            PlaybackService.EXTRA_YT_ARTIST to video.channelTitle,
            PlaybackService.EXTRA_YT_ARTWORK to video.thumbnailUrl,
            PlaybackService.EXTRA_YT_PLAYING to playing,
            PlaybackService.EXTRA_YT_POSITION_MS to positionMs,
            PlaybackService.EXTRA_YT_DURATION_MS to durationMs
        )
        if (controller != null) {
            runCatching {
                controller.sendCustomCommand(
                    SessionCommand(PlaybackService.CMD_SYNC_YOUTUBE, Bundle.EMPTY),
                    args
                )
            }
        }
        if (controller == null || (firstSyncForVideo && playing)) {
            runCatching {
                val intent = Intent(app, PlaybackService::class.java).apply {
                    action = PlaybackService.ACTION_SYNC_YOUTUBE
                    putExtra(PlaybackService.EXTRA_INTERNAL_TOKEN, PlaybackService.INTERNAL_TOKEN)
                    putExtras(args)
                }
                if (playing) {
                    ContextCompat.startForegroundService(app, intent)
                } else {
                    app.startService(intent)
                }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun reportStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    @Suppress("DEPRECATION")
    private fun readInstalledPackageVersion(): Pair<String, Int> {
        val app = getApplication<Application>()
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.packageManager.getPackageInfo(
                    app.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                app.packageManager.getPackageInfo(app.packageName, 0)
            }
            val name = info.versionName?.takeIf { it.isNotBlank() } ?: "1.2.0"
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                info.versionCode
            }
            name to code
        }.getOrDefault("1.2.0" to 4)
    }

    fun toggleAutoUpdateReminders(enabled: Boolean) {
        prefs.autoUpdateRemindersEnabled = enabled
        _uiState.update {
            it.copy(
                autoUpdateRemindersEnabled = enabled,
                showUpdateReminderDialog = if (!enabled) false else it.showUpdateReminderDialog,
                statusMessage = if (enabled) "Automatic update reminders enabled" else "Automatic update reminders paused"
            )
        }
    }

    fun dismissUpdateReminder() {
        val key = _uiState.value.githubUpdateInfo?.let { GitHubUpdateChecker.updateIdentityKey(it) }.orEmpty()
        if (key.isNotBlank()) {
            prefs.dismissedUpdateVersionKey = key
        }
        _uiState.update { it.copy(showUpdateReminderDialog = false) }
    }

    fun checkGitHubUpdatesIfStale(minIntervalMs: Long = 15 * 60_000L) {
        if (_uiState.value.checkingForUpdate) return
        val now = System.currentTimeMillis()
        if (lastUpdateCheckAttemptMs > 0L && (now - lastUpdateCheckAttemptMs) < minIntervalMs) return
        checkGitHubUpdates(userInitiated = false)
    }

    private fun startAutoUpdateReminderTicker() {
        viewModelScope.launch {
            while (true) {
                delay(30 * 60_000L)
                if (_uiState.value.autoUpdateRemindersEnabled) {
                    checkGitHubUpdatesIfStale(minIntervalMs = 25 * 60_000L)
                }
            }
        }
    }

    fun checkGitHubUpdates(userInitiated: Boolean = true) {
        if (_uiState.value.checkingForUpdate) return
        lastUpdateCheckAttemptMs = System.currentTimeMillis()
        val versionName = _uiState.value.appVersionName
        val versionCode = _uiState.value.appVersionCode
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    checkingForUpdate = true,
                    githubUpdateError = null,
                    statusMessage = if (userInitiated) "Checking GitHub for updates…" else it.statusMessage
                )
            }
            val result = runCatching {
                GitHubUpdateChecker.checkForUpdate(
                    currentVersionName = versionName,
                    currentVersionCode = versionCode
                )
            }
            result.onSuccess { info ->
                val shouldPrompt = GitHubUpdateChecker.shouldPromptAutomaticReminder(
                    info = info,
                    dismissedVersionKey = prefs.dismissedUpdateVersionKey,
                    autoRemindersEnabled = _uiState.value.autoUpdateRemindersEnabled
                )
                _uiState.update { cur ->
                    val status = when {
                        !userInitiated -> cur.statusMessage
                        info.updateAvailable && info.apkAsset != null ->
                            "Update available: ${info.latestReleaseTag ?: info.mainVersionName} ready to install"
                        info.updateAvailable ->
                            "New update on GitHub: v${info.mainVersionName ?: info.latestReleaseTag.orEmpty()}"
                        else ->
                            "Lowkey v${cur.appVersionName} is up to date"
                    }
                    cur.copy(
                        checkingForUpdate = false,
                        githubUpdateInfo = info,
                        githubUpdateError = null,
                        showUpdateReminderDialog = if (!info.updateAvailable) {
                            false
                        } else if (!userInitiated && shouldPrompt) {
                            true
                        } else {
                            cur.showUpdateReminderDialog
                        },
                        statusMessage = status
                    )
                }
            }.onFailure { err ->
                _uiState.update { cur ->
                    cur.copy(
                        checkingForUpdate = false,
                        githubUpdateError = err.message ?: "Unable to check GitHub",
                        statusMessage = if (userInitiated) "Update check failed: ${err.message}" else cur.statusMessage
                    )
                }
            }
        }
    }

    fun downloadAndInstallGitHubUpdate() {
        val cur = _uiState.value
        if (cur.updateDownloadProgress != null) return
        val asset = cur.githubUpdateInfo?.apkAsset
        if (asset == null) {
            openGitHubReleasesPage()
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateDownloadProgress = 0f,
                    needsInstallPermission = false,
                    githubUpdateError = null,
                    statusMessage = "Downloading ${asset.name} from GitHub…"
                )
            }
            val result = runCatching {
                GitHubUpdateChecker.downloadApkUpdate(
                    context = getApplication(),
                    asset = asset,
                    onProgress = { progress ->
                        _uiState.update { state -> state.copy(updateDownloadProgress = progress) }
                    }
                )
            }
            result.onSuccess { apkFile ->
                _uiState.update {
                    it.copy(
                        updateDownloadProgress = null,
                        downloadedUpdateApkPath = apkFile.absolutePath
                    )
                }
                launchApkInstaller(apkFile)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        updateDownloadProgress = null,
                        githubUpdateError = err.message ?: "APK download failed",
                        statusMessage = "APK download failed: ${err.message}"
                    )
                }
            }
        }
    }

    fun installPendingDownloadedApk() {
        val path = _uiState.value.downloadedUpdateApkPath ?: return
        val file = File(path)
        if (!file.exists()) {
            _uiState.update {
                it.copy(
                    downloadedUpdateApkPath = null,
                    statusMessage = "Cached APK expired — tap Fetch & Install APK again."
                )
            }
            return
        }
        launchApkInstaller(file)
    }

    private fun launchApkInstaller(apkFile: File) {
        val app = getApplication<Application>()
        when (val outcome = GitHubUpdateChecker.installApkFile(app, apkFile)) {
            ApkInstallOutcome.Launched -> {
                _uiState.update {
                    it.copy(
                        needsInstallPermission = false,
                        showUpdateReminderDialog = false,
                        statusMessage = "Installer opened for ${apkFile.name}"
                    )
                }
            }
            ApkInstallOutcome.NeedsUnknownSourcesPermission -> {
                _uiState.update {
                    it.copy(
                        needsInstallPermission = true,
                        statusMessage = "Allow “Install unknown apps” for Lowkey to apply the update"
                    )
                }
                runCatching {
                    app.startActivity(GitHubUpdateChecker.buildUnknownSourcesSettingsIntent(app))
                }
            }
            is ApkInstallOutcome.Error -> {
                _uiState.update {
                    it.copy(
                        githubUpdateError = outcome.message,
                        statusMessage = outcome.message
                    )
                }
            }
        }
    }

    fun openUnknownSourcesSettings() {
        val app = getApplication<Application>()
        runCatching {
            app.startActivity(GitHubUpdateChecker.buildUnknownSourcesSettingsIntent(app))
        }
    }

    fun retryPendingUpdateInstallIfPermitted() {
        val cur = _uiState.value
        val path = cur.downloadedUpdateApkPath ?: return
        if (!cur.needsInstallPermission) return
        val app = getApplication<Application>()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || app.packageManager.canRequestPackageInstalls()) {
            val file = File(path)
            if (file.exists()) {
                launchApkInstaller(file)
            }
        }
    }

    fun runStartupStorageMaintenance() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val (pendingCleared, summary) = withContext(Dispatchers.IO) {
                val curVer = AppStorageCleaner.currentAppVersionCode(app)
                AppStorageCleaner.onAppVersionChanged(app, currentVersionCode = curVer)
                val pendingPath = _uiState.value.downloadedUpdateApkPath
                AppStorageCleaner.cleanupUpdateArtifacts(
                    context = app,
                    preserveApkPath = pendingPath,
                    currentVersionCode = curVer
                )
                val missingPending = !pendingPath.isNullOrBlank() && !File(pendingPath).exists()
                missingPending to AppStorageCleaner.measureCacheUsage(app)
            }
            _uiState.update { cur ->
                cur.copy(
                    downloadedUpdateApkPath = if (pendingCleared) null else cur.downloadedUpdateApkPath,
                    needsInstallPermission = if (pendingCleared) false else cur.needsInstallPermission,
                    cacheUsageSummary = summary
                )
            }
        }
    }

    fun refreshCacheUsage() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val summary = withContext(Dispatchers.IO) {
                AppStorageCleaner.measureCacheUsage(app)
            }
            _uiState.update { it.copy(cacheUsageSummary = summary) }
        }
    }

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearAppCache() {
        if (_uiState.value.isClearingCache) return
        viewModelScope.launch {
            _uiState.update { it.copy(isClearingCache = true) }
            val app = getApplication<Application>()
            val beforeBytes = withContext(Dispatchers.IO) {
                AppStorageCleaner.measureCacheUsage(app).totalBytes
            }
            val webViewCleared = withContext(Dispatchers.Main) {
                runCatching {
                    val tempWebView = WebView(app)
                    try {
                        tempWebView.clearCache(true)
                    } finally {
                        tempWebView.destroy()
                    }
                    true
                }.onFailure { err ->
                    Log.w("LowkeyVM", "Failed to clear WebView cache via WebView API", err)
                }.getOrDefault(false)
            }
            val (freedBytes, afterSummary, pendingCleared) = withContext(Dispatchers.IO) {
                val coilCleared = runCatching {
                    val diskCache = Coil.imageLoader(app).diskCache
                    if (diskCache != null) {
                        diskCache.clear()
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)
                MediaCacheProvider.releaseAndClear(app)
                AppStorageCleaner.clearDisposableCacheDirs(
                    app,
                    includeImageCacheDir = !coilCleared,
                    includeWebViewCacheDir = !webViewCleared
                )
                val after = AppStorageCleaner.measureCacheUsage(app)
                val freed = (beforeBytes - after.totalBytes).coerceAtLeast(0L)
                val pendingPath = _uiState.value.downloadedUpdateApkPath
                val missingPending = !pendingPath.isNullOrBlank() && !File(pendingPath).exists()
                Triple(freed, after, missingPending)
            }
            _uiState.update { cur ->
                cur.copy(
                    isClearingCache = false,
                    cacheUsageSummary = afterSummary,
                    downloadedUpdateApkPath = if (pendingCleared) null else cur.downloadedUpdateApkPath,
                    needsInstallPermission = if (pendingCleared) false else cur.needsInstallPermission,
                    statusMessage = "Cleared ${AppStorageCleaner.formatStorageSize(freedBytes)} of cached data"
                )
            }
        }
    }

    fun openGitHubReleasesPage() {
        val app = getApplication<Application>()
        val target = _uiState.value.githubUpdateInfo?.latestReleaseUrl ?: GitHubUpdateChecker.RELEASES_URL
        runCatching {
            app.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure { err ->
            _uiState.update { it.copy(statusMessage = "Could not open GitHub: ${err.message}") }
        }
    }

    private fun toMediaItem(track: TrackItem, playlistId: String, playlistName: String): MediaItem {
        val extras: Bundle = bundleOf(
            PlaybackService.EXTRA_TRACK_JSON to track.toJson().toString(),
            PlaybackService.EXTRA_PLAYLIST_ID to playlistId,
            PlaybackService.EXTRA_PLAYLIST_NAME to playlistName
        )
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album.ifBlank { playlistName })
            .setArtworkUri(track.artworkUrl?.let(Uri::parse))
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(track.streamUrl)
            .setMediaMetadata(metadata)
            .build()
    }

    override fun onCleared() {
        val snap = buildUnifiedSnapshot(_uiState.value)
        if (snap != null) {
            val prev = cachedUnifiedSnapshot
            val needsSave = prev == null ||
                prev.playlistName != snap.playlistName ||
                prev.currentIndex != snap.currentIndex ||
                prev.shuffleEnabled != snap.shuffleEnabled ||
                prev.repeatMode != snap.repeatMode ||
                prev.entries.size != snap.entries.size ||
                kotlin.math.abs(prev.positionMs - snap.positionMs) >= 1_000L
            if (needsSave) {
                prefs.saveUnifiedPlaybackSnapshot(snap)
            }
        }
        syncYouTubeForegroundService(video = null, playing = false)
        runCatching { getApplication<Application>().unregisterReceiver(phoneTimeReceiver) }
        runCatching { getApplication<Application>().unregisterReceiver(youtubeControlReceiver) }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
