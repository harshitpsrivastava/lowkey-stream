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
import com.lowkey.music.data.ApkInstallOutcome
import com.lowkey.music.data.GitHubUpdateChecker
import com.lowkey.music.data.GitHubUpdateInfo
import com.lowkey.music.data.LowkeyPreferences
import com.lowkey.music.data.SponsorBlockRepository
import com.lowkey.music.data.SpotubeRepository
import com.lowkey.music.model.AppTutorialCatalog
import com.lowkey.music.model.EraStyle
import com.lowkey.music.model.GreetingSchedule
import com.lowkey.music.model.GreetingSlot
import com.lowkey.music.model.PlaybackSnapshot
import com.lowkey.music.model.PlaylistMix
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
import java.util.concurrent.atomic.AtomicInteger

enum class MainTab(val label: String) {
    HOME("Home"),
    SEARCH("Search"),
    DISCOVER("Discover"),
    LIBRARY("Library"),
    LOCAL("Local"),
    SETTINGS("Settings")
}

data class LowkeyUiState(
    val activeTab: MainTab = MainTab.HOME,
    val selectedLocation: RegionPreset = RegionCatalog.byId("IN"),
    val profileName: String = "",
    val showProfileDialog: Boolean = false,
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
    val directStreams: List<TrackItem> = emptyList(),
    val savedPlaylists: List<SavedPlaylist> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val appearanceThemeId: String = "dark",
    val blockKnownTrackers: Boolean = true,
    val shieldConfig: ShieldConfig = ShieldConfig(),
    val blockedTrackerCount: Int = 0,
    val enabledPlatformIds: Set<String> = SearchPlatformId.defaultIds,
    val restrictionFreeOnly: Boolean = true,
    val showPreviewResults: Boolean = true,
    val hiddenPlaylistNames: Set<String> = emptySet(),
    val deleteReadyMixId: String? = null,
    val queue: List<UnifiedSearchEntry> = emptyList(),
    val currentQueueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.85f,
    val shuffleEnabled: Boolean = false,
    val repeatEnabled: Boolean = false,
    val activeYouTubeVideo: YouTubeItem? = null,
    val youtubeIsPlaying: Boolean = false,
    val youtubeVideoEnabled: Boolean = true,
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
    val githubUpdateInfo: GitHubUpdateInfo? = null,
    val githubUpdateError: String? = null,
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
            if (queue.size <= 1 || repeatEnabled || shuffleEnabled || activeYouTubeVideo == null) return null
            val idx = currentQueueIndex
            if (idx !in queue.indices) return null
            val nextEntry = queue.getOrNull((idx + 1) % queue.size) as? UnifiedSearchEntry.Video ?: return null
            val nextVideo = nextEntry.video
            if (nextVideo.videoId == activeYouTubeVideo.videoId || nextVideo.isEmbedRestricted) return null
            return nextVideo
        }
    val availableSearchPlatformOptions: List<SearchPlatformFilterOption>
        get() = SearchFilterCatalog.options.filter { opt ->
            opt.id == "all" || opt.id == "spotube" || opt.id == "local" || opt.id in enabledPlatformIds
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
    private var collageWarmupJob: Job? = null
    private var sponsorLookupJob: Job? = null
    private var lastSponsorLookupVideoId: String? = null
    private var pendingControllerAction: ((MediaController) -> Unit)? = null
    private var recommendationRotationOffset: Int = 0
    private var lastSyncedYtNotificationKey: String? = null
    private var lastSyncedYtPositionMs: Long = -1L
    private var lastSyncedYtDurationMs: Long = -1L
    private var lastPersistedUnifiedPosMs: Long = -1L
    private val blockedCounter = AtomicInteger(0)
    @Volatile private var lastShieldFlushMs: Long = 0L
    @Volatile private var cachedInitialSnapshot: PlaybackSnapshot? = null
    @Volatile private var cachedUnifiedSnapshot: UnifiedPlaybackSnapshot? = null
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
                    _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('volume', $target);")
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
                showPreviewResults = prefs.showPreviewResults,
                youtubeVideoEnabled = prefs.youtubeVideoEnabled,
                volume = prefs.volume,
                appVersionName = installedVersionName,
                appVersionCode = installedVersionCode,
                activePlaylistName = regionMixes.firstOrNull()?.name.orEmpty()
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val savedOffline = prefs.loadOfflineTracks()
            val savedLocal = prefs.loadLocalTracks()
            val savedPlaylists = prefs.loadSavedPlaylists()
            val savedCollages = prefs.loadPlaylistCollages()
            val savedUnified = prefs.loadUnifiedPlaybackSnapshot()
            val savedSnapshot = prefs.loadPlaybackSnapshot()
            val savedHidden = prefs.hiddenPlaylistNames
            val recentSearches = prefs.recentSearches
            cachedInitialSnapshot = savedSnapshot
            cachedUnifiedSnapshot = savedUnified
            val filteredRegionMixes = regionMixes.filterNot { it.name.lowercase() in savedHidden }
            val withSearchMix = buildRecommendedMixesList(
                regionalMixes = filteredRegionMixes,
                recentSearches = recentSearches,
                preset = preset,
                hiddenNames = savedHidden
            )

            val restoredFromUnified = savedUnified != null && savedUnified.entries.isNotEmpty()
            val restoredActiveEntry = if (restoredFromUnified) {
                savedUnified!!.entries.getOrNull(savedUnified.currentIndex)
            } else null

            _uiState.update { state ->
                val shouldRestore = state.queue.isEmpty() && restoredFromUnified
                val restoredEntries = if (shouldRestore) savedUnified!!.entries else state.queue
                val activeIndex = if (shouldRestore) savedUnified!!.currentIndex else state.currentQueueIndex
                val activeName = if (shouldRestore && savedUnified!!.playlistName.isNotBlank()) {
                    savedUnified.playlistName
                } else {
                    filteredRegionMixes.firstOrNull()?.name.orEmpty()
                }
                val restoredYt = if (shouldRestore && restoredActiveEntry is UnifiedSearchEntry.Video) {
                    restoredActiveEntry.video
                } else {
                    state.activeYouTubeVideo
                }
                val restoredPlaylistRows = if (shouldRestore && state.activePlaylistTracks.isEmpty() && savedUnified!!.playlistName.isNotBlank()) {
                    savedUnified.entries
                } else {
                    state.activePlaylistTracks
                }
                state.copy(
                    recommendedMixes = withSearchMix,
                    regionalMoodMixes = filteredRegionMixes,
                    offlineTracks = savedOffline,
                    localTracks = savedLocal,
                    savedPlaylists = savedPlaylists,
                    playlistCollages = savedCollages,
                    recentSearches = recentSearches,
                    hiddenPlaylistNames = savedHidden,
                    activePlaylistName = activeName,
                    activePlaylistTracks = restoredPlaylistRows,
                    queue = restoredEntries,
                    currentQueueIndex = activeIndex,
                    activeYouTubeVideo = restoredYt,
                    youtubeIsPlaying = if (shouldRestore && restoredYt != null) false else state.youtubeIsPlaying,
                    shuffleEnabled = if (shouldRestore) savedUnified!!.shuffleEnabled else state.shuffleEnabled,
                    repeatEnabled = if (shouldRestore) savedUnified!!.repeatEnabled else state.repeatEnabled
                )
            }
            if (restoredFromUnified) {
                val pos = savedUnified!!.positionMs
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
        if (usePc) {
            fetchPcServerMixes(announce = false)
        }
        checkGitHubUpdates(userInitiated = false)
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

    private fun previewTabForTutorialStep(stepIndex: Int): MainTab {
        val step = AppTutorialCatalog.steps.getOrNull(stepIndex) ?: return MainTab.HOME
        return when (step.destination) {
            TutorialDestination.HOME -> MainTab.HOME
            TutorialDestination.SEARCH -> MainTab.SEARCH
            TutorialDestination.DISCOVER -> MainTab.DISCOVER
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
            mediaController?.let { syncStateFromController(it) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isControllerMirroringYouTube()) return
            val state = _uiState.value
            if (playbackState == Player.STATE_ENDED &&
                state.isMixedMediaQueue &&
                !state.repeatEnabled &&
                state.activeYouTubeVideo == null &&
                state.activeBrowserVideo == null
            ) {
                skipNext()
                return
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
                _uiState.update { it.copy(repeatEnabled = repeatMode == Player.REPEAT_MODE_ONE) }
            }
        }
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

        if (curState.isMixedMediaQueue) {
            _uiState.update { state ->
                state.copy(
                    isPlaying = playing,
                    repeatEnabled = controller.repeatMode == Player.REPEAT_MODE_ONE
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
                repeatEnabled = controller.repeatMode == Player.REPEAT_MODE_ONE
            )
        }
    }

    private fun persistUnifiedSnapshot(
        state: LowkeyUiState = _uiState.value,
        playlistIdHint: String? = null,
        positionMsOverride: Long? = null
    ) {
        val entries = state.queue
        if (entries.isEmpty()) return
        val idx = state.currentQueueIndex.coerceIn(0, entries.lastIndex)
        val posMs = positionMsOverride ?: state.unifiedPositionMs.coerceAtLeast(0L)
        val playlistId = playlistIdHint ?: cachedUnifiedSnapshot?.playlistId ?: cachedInitialSnapshot?.playlistId ?: "unified"
        val snap = UnifiedPlaybackSnapshot(
            playlistId = playlistId,
            playlistName = state.activePlaylistName.ifBlank { "Now Playing" },
            entries = entries.take(50),
            currentIndex = idx.coerceIn(0, minOf(entries.size, 50) - 1),
            positionMs = posMs,
            shuffleEnabled = state.shuffleEnabled,
            repeatEnabled = state.repeatEnabled
        )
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
                        repeatEnabled = unified.repeatEnabled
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
        prefs.saveSavedPlaylists(updated)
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
        prefs.saveSavedPlaylists(updated)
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
                prefs.saveLocalTracks(updated)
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
        prefs.saveLocalTracks(updated)
        _uiState.update { it.copy(localTracks = updated, statusMessage = "Removed “${track.title}” from Local") }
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

            val isSearchMix = mix.id == SearchTasteCatalog.SEARCH_MIX_ID
            val rawQueries = (mix.seedQueries.filter { it.isNotBlank() } + mix.query)
                .distinct()
                .take(if (isSearchMix) 4 else 2)

            var loadedEntries: List<UnifiedSearchEntry> = emptyList()
            var usedPreviewFallback = false

            if (youtubeEnabled) {
                val perSeedBatches = withContext(Dispatchers.IO) {
                    rawQueries.map { rawQuery ->
                        async {
                            val ytQuery = buildYouTubePlaylistQuery(rawQuery, mix, snapshot)
                            runCatching {
                                repo.searchYouTubeEmbeddable(
                                    serverBaseUrl = snapshot.serverBaseUrl,
                                    query = ytQuery,
                                    limit = if (rawQueries.size > 1) 8 else 16,
                                    embeddableOnly = true,
                                    usePcServer = snapshot.usePcServer,
                                    singleTracksOnly = true
                                )
                            }.getOrDefault(emptyList())
                        }
                    }.map { it.await() }
                }
                // Round-robin interleave across search seeds & genre recommendations, keeping restriction-free single songs only.
                val collectedVideos = linkedMapOf<String, YouTubeItem>()
                val seenNormalizedTitles = mutableSetOf<String>()
                val maxLen = perSeedBatches.maxOfOrNull { it.size } ?: 0
                for (round in 0 until maxLen) {
                    for (batch in perSeedBatches) {
                        if (round >= batch.size) continue
                        val video = batch[round]
                        if (video.videoId.isBlank() || video.isEmbedRestricted || collectedVideos.containsKey(video.videoId)) continue
                        if (!repo.isSingleMusicTrackVideo(video)) continue
                        val rawHead = video.title.lowercase()
                            .split(Regex("\\s*[|\\-(\\[]\\s*"))
                            .firstOrNull()
                            .orEmpty()
                        val normTitle = rawHead
                            .replace(Regex("\\b(official|audio|video|lyrics|lyric|full|song|hd|4k)\\b"), " ")
                            .replace(Regex("[^a-z0-9\\s]"), " ")
                            .replace(Regex("\\s+"), " ")
                            .trim()
                            .take(28)
                        if (normTitle.length >= 4 && !seenNormalizedTitles.add(normTitle)) continue
                        collectedVideos[video.videoId] = video
                        if (collectedVideos.size >= 16) break
                    }
                    if (collectedVideos.size >= 16) break
                }
                loadedEntries = collectedVideos.values.map { UnifiedSearchEntry.Video(it) }
            }

            if (loadedEntries.isEmpty()) {
                val audioEnabled = enabled.filterNot { it == SearchPlatformId.YOUTUBE.id }.toSet()
                if (audioEnabled.isNotEmpty()) {
                    val primaryQuery = rawQueries.firstOrNull().orEmpty().ifBlank { mix.name }
                    val fullAudio = withContext(Dispatchers.IO) {
                        runCatching {
                            repo.searchSpotubeTracks(
                                query = primaryQuery,
                                storeCode = storeCode,
                                limit = 15,
                                enabledPlatforms = audioEnabled,
                                includePreviews = false
                            )
                        }.getOrDefault(emptyList())
                    }
                    var pickedTracks = fullAudio
                    if (pickedTracks.isEmpty() && snapshot.showPreviewResults && SearchPlatformId.CATALOG.id in audioEnabled) {
                        val previewAudio = withContext(Dispatchers.IO) {
                            runCatching {
                                repo.searchSpotubeTracks(
                                    query = primaryQuery,
                                    storeCode = storeCode,
                                    limit = 15,
                                    enabledPlatforms = audioEnabled,
                                    includePreviews = true
                                )
                            }.getOrDefault(emptyList())
                        }
                        if (previewAudio.isNotEmpty()) {
                            pickedTracks = previewAudio
                            usedPreviewFallback = true
                        }
                    }
                    loadedEntries = pickedTracks.map { UnifiedSearchEntry.Audio(it) }
                }
            }

            val loadedCollage = extractCollageFromEntries(loadedEntries)
            val statusMsg = when {
                loadedEntries.isEmpty() && youtubeEnabled ->
                    "No restriction-free YouTube songs found for ${mix.name}."
                loadedEntries.isEmpty() ->
                    "No songs found matching your Settings filters for ${mix.name}."
                loadedEntries.first() is UnifiedSearchEntry.Video ->
                    "${loadedEntries.size} restriction-free YouTube songs ready"
                usedPreviewFallback ->
                    "${loadedEntries.size} 30s preview tracks ready (enable YouTube for full songs)"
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
                        includePreviews = snapshot.showPreviewResults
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
        spotubeTracks.forEach { track ->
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
                val order = listOf(
                    "local", "youtube", "audius", "radio", "archive",
                    "podcasts", "musicbrainz", "catalog", "spotube"
                )
                val buckets = mutableListOf<List<UnifiedSearchEntry>>()
                order.forEach { pid ->
                    when (pid) {
                        "local" -> if (localMatches.isNotEmpty()) buckets.add(localMatches)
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
                interleaved
            }
            "local" -> localMatches
            "youtube" -> ytBucket
            "spotube" -> spotubeTracks.map { UnifiedSearchEntry.Audio(it) }
            else -> spotubeTracks
                .filter { it.providerId.equals(selectedPlatform, ignoreCase = true) }
                .map { UnifiedSearchEntry.Audio(it) }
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

    fun toggleShowPreviewResults() {
        val next = !_uiState.value.showPreviewResults
        prefs.showPreviewResults = next
        _uiState.update { it.copy(showPreviewResults = next) }
        if (_uiState.value.searchQuery.length >= 2) {
            searchAll(_uiState.value.searchQuery)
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

    @OptIn(UnstableApi::class)
    fun playUnifiedQueue(
        entries: List<UnifiedSearchEntry>,
        startIndex: Int = 0,
        playlistId: String = "custom",
        playlistName: String = _uiState.value.activePlaylistName.ifBlank { "Now Playing" }
    ) {
        if (entries.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, entries.lastIndex)
        _uiState.update {
            it.copy(
                queue = entries,
                activePlaylistName = playlistName
            )
        }
        playUnifiedAt(safeIndex, playlistIdHint = playlistId, playlistNameHint = playlistName)
    }

    @OptIn(UnstableApi::class)
    fun playUnifiedAt(
        index: Int,
        playlistIdHint: String? = null,
        playlistNameHint: String? = null
    ) {
        val state = _uiState.value
        val target = state.queue.getOrNull(index) ?: return
        val playlistId = playlistIdHint ?: cachedInitialSnapshot?.playlistId ?: "unified"
        val playlistName = playlistNameHint ?: state.activePlaylistName.ifBlank { "Now Playing" }
        val isMixed = state.isMixedMediaQueue

        when (target) {
            is UnifiedSearchEntry.Video -> {
                mediaController?.pause()
                _progressState.update { it.copy(youtubePositionMs = 0L, youtubeDurationMs = 0L) }
                _uiState.update {
                    it.copy(
                        activePlaylistName = playlistName,
                        currentQueueIndex = index,
                        isPlaying = false
                    )
                }
                if (target.video.isEmbedRestricted) {
                    persistUnifiedSnapshot(playlistIdHint = playlistId, positionMsOverride = 0L)
                    openRestrictedVideoInBrowser(target.video)
                    return
                }
                _uiState.update {
                    it.copy(
                        activeYouTubeVideo = target.video,
                        activeBrowserVideo = null,
                        youtubeIsPlaying = true
                    )
                }
                lastPersistedUnifiedPosMs = 0L
                persistUnifiedSnapshot(playlistIdHint = playlistId, positionMsOverride = 0L)
                syncYouTubeForegroundService(video = target.video, playing = true)
                _youtubeJsCommands.tryEmit("window.__lowkeySetSkipSegments && window.__lowkeySetSkipSegments([]);")
                lastSponsorLookupVideoId = null
                fetchSponsorSegmentsAsync(target.video.videoId)
            }
            is UnifiedSearchEntry.Audio -> {
                val track = target.track
                _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('pause');")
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
                        youtubeIsPlaying = false
                    )
                }
                persistUnifiedSnapshot(playlistIdHint = playlistId, positionMsOverride = 0L)

                val audioOnlyTracks = state.queue.filterIsInstance<UnifiedSearchEntry.Audio>().map { it.track }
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
                    if (isMixed) {
                        controller.shuffleModeEnabled = false
                        controller.repeatMode = if (_uiState.value.repeatEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                        controller.setMediaItems(listOf(toMediaItem(track, playlistId, playlistName)), 0, 0L)
                        controller.prepare()
                        controller.play()
                    } else {
                        val sameListLoaded = controller.mediaItemCount == audioOnlyTracks.size &&
                            audioOnlyTracks.isNotEmpty() &&
                            controller.getMediaItemAt(0).mediaId == audioOnlyTracks.first().id &&
                            controller.getMediaItemAt(controller.mediaItemCount - 1).mediaId == audioOnlyTracks.last().id
                        controller.shuffleModeEnabled = _uiState.value.shuffleEnabled
                        controller.repeatMode = if (_uiState.value.repeatEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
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
        if (state.isMixedMediaQueue) {
            controller.shuffleModeEnabled = false
            controller.repeatMode = if (state.repeatEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            controller.setMediaItems(listOf(toMediaItem(current.track, playlistId, state.activePlaylistName)), 0, _progressState.value.audioPositionMs)
            controller.prepare()
            return true
        }
        val audioTracks = state.queue.filterIsInstance<UnifiedSearchEntry.Audio>().map { it.track }
        if (audioTracks.isEmpty()) return false
        val mediaItems = audioTracks.map { toMediaItem(it, playlistId, state.activePlaylistName) }
        val idx = state.currentQueueIndex.coerceIn(0, mediaItems.lastIndex)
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
            if (!hadMixed && entry is UnifiedSearchEntry.Audio) {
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
                controller.play()
            }
        }
    }

    fun skipNext() {
        val state = _uiState.value
        val list = state.queue
        if (list.isEmpty()) return
        if (!state.isMixedMediaQueue && state.activeYouTubeVideo == null && state.activeBrowserVideo == null) {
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
        if (!state.isMixedMediaQueue && state.activeYouTubeVideo == null && state.activeBrowserVideo == null) {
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

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        prefs.volume = clamped
        mediaController?.volume = clamped
        _uiState.update { it.copy(volume = clamped) }
        if (_uiState.value.activeYouTubeVideo != null) {
            _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('volume', $clamped);")
        }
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

    fun toggleRepeat() {
        val next = !_uiState.value.repeatEnabled
        mediaController?.repeatMode = if (next) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        _uiState.update {
            it.copy(
                repeatEnabled = next,
                statusMessage = if (next) "Repeat ON" else "Repeat OFF"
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
                prefs.saveOfflineTracks(updated)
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

    fun openYouTubeForeground(video: YouTubeItem) {
        val state = _uiState.value
        val sourceEntries = state.unifiedSearchResults.ifEmpty { listOf(UnifiedSearchEntry.Video(video)) }
        val entries = if (sourceEntries.any { it is UnifiedSearchEntry.Video && it.video.videoId == video.videoId }) {
            sourceEntries
        } else {
            listOf(UnifiedSearchEntry.Video(video)) + sourceEntries
        }
        val idx = entries.indexOfFirst { it is UnifiedSearchEntry.Video && it.video.videoId == video.videoId }.coerceAtLeast(0)
        val queueTitle = if (state.searchQuery.isNotBlank()) "Search: ${state.searchQuery}" else "Now Playing"
        playUnifiedQueue(
            entries = entries,
            startIndex = idx,
            playlistId = if (state.searchQuery.isNotBlank()) "search-${state.searchQuery}" else "youtube",
            playlistName = queueTitle
        )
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
            val updatedQueue = if (isMultiTrackPlaylist && nextPlayableIndex >= 0) {
                state.queue.map { entry ->
                    if (entry is UnifiedSearchEntry.Video && entry.video.videoId == current.videoId) {
                        UnifiedSearchEntry.Video(restricted)
                    } else {
                        entry
                    }
                }
            } else {
                state.queue.map { entry ->
                    if (entry is UnifiedSearchEntry.Video && entry.video.videoId == current.videoId) {
                        UnifiedSearchEntry.Video(restricted)
                    } else {
                        entry
                    }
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
                    "Video ON — playing live YouTube video"
                } else {
                    "Video OFF — thumbnail & audio-saver mode"
                }
            )
        }
        _youtubeJsCommands.tryEmit("window.__lowkeySetAudioOnly && window.__lowkeySetAudioOnly(${!next});")
    }

    fun onYouTubeProgress(positionMs: Long, durationMs: Long, isPlaying: Boolean) {
        val cur = _uiState.value
        val currentVideo = cur.activeYouTubeVideo ?: return
        val clampedPos = positionMs.coerceAtLeast(0L)
        val clampedDur = durationMs.coerceAtLeast(0L)
        val curProg = _progressState.value
        if (
            curProg.youtubeDurationMs != clampedDur ||
            kotlin.math.abs(curProg.youtubePositionMs - clampedPos) >= 400L
        ) {
            _progressState.update { it.copy(youtubePositionMs = clampedPos, youtubeDurationMs = clampedDur) }
        }
        if (cur.youtubeIsPlaying != isPlaying) {
            _uiState.update {
                if (it.activeYouTubeVideo == null) it
                else it.copy(youtubeIsPlaying = isPlaying)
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
        if (state.activeYouTubeVideo == null) return
        if (state.repeatEnabled) {
            _progressState.update { it.copy(youtubePositionMs = 0L) }
            _uiState.update { it.copy(youtubeIsPlaying = true) }
            _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('seek', 0); window.__lowkeyControl('play');")
            return
        }
        skipNext()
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

    fun checkGitHubUpdates(userInitiated: Boolean = true) {
        if (_uiState.value.checkingForUpdate) return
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
        val curState = _uiState.value
        if (curState.queue.isNotEmpty()) {
            val idx = curState.currentQueueIndex.coerceIn(0, curState.queue.lastIndex)
            val posMs = curState.unifiedPositionMs.coerceAtLeast(0L)
            prefs.saveUnifiedPlaybackSnapshot(
                UnifiedPlaybackSnapshot(
                    playlistId = cachedUnifiedSnapshot?.playlistId ?: cachedInitialSnapshot?.playlistId ?: "unified",
                    playlistName = curState.activePlaylistName.ifBlank { "Now Playing" },
                    entries = curState.queue.take(50),
                    currentIndex = idx.coerceIn(0, minOf(curState.queue.size, 50) - 1),
                    positionMs = posMs,
                    shuffleEnabled = curState.shuffleEnabled,
                    repeatEnabled = curState.repeatEnabled
                )
            )
        }
        syncYouTubeForegroundService(video = null, playing = false)
        runCatching { getApplication<Application>().unregisterReceiver(phoneTimeReceiver) }
        runCatching { getApplication<Application>().unregisterReceiver(youtubeControlReceiver) }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
