package com.lowkey.music.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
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
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.lowkey.music.adblock.LowkeyShieldEngine
import com.lowkey.music.adblock.ShieldConfig
import com.lowkey.music.data.LowkeyPreferences
import com.lowkey.music.data.SpotubeRepository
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
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.UnifiedSearchEntry
import com.lowkey.music.model.YouTubeItem
import com.lowkey.music.playback.MediaCacheProvider
import com.lowkey.music.playback.PlaybackService
import com.lowkey.music.ui.theme.lowkeyThemeOptions
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext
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
    val activePlaylistTracks: List<TrackItem> = emptyList(),
    val loadingPlaylist: Boolean = false,
    val searchQuery: String = "",
    val selectedSearchPlatform: String = "all",
    val spotubeSearchResults: List<TrackItem> = emptyList(),
    val youtubeSearchResults: List<YouTubeItem> = emptyList(),
    val unifiedSearchResults: List<UnifiedSearchEntry> = emptyList(),
    val searching: Boolean = false,
    val offlineTracks: List<TrackItem> = emptyList(),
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
    val queue: List<TrackItem> = emptyList(),
    val currentQueueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.85f,
    val shuffleEnabled: Boolean = false,
    val repeatEnabled: Boolean = false,
    val activeYouTubeVideo: YouTubeItem? = null,
    val youtubeQueue: List<YouTubeItem> = emptyList(),
    val youtubeQueueIndex: Int = -1,
    val youtubeIsPlaying: Boolean = false,
    val youtubeVideoEnabled: Boolean = true,
    val youtubePositionMs: Long = 0L,
    val youtubeDurationMs: Long = 0L,
    val activeBrowserVideo: YouTubeItem? = null,
    val isPlayerExpanded: Boolean = false,
    val controllerConnected: Boolean = false,
    val statusMessage: String? = null
) {
    val currentTrack: TrackItem?
        get() = queue.getOrNull(currentQueueIndex)
    val displayProfileName: String
        get() = profileName.ifBlank { GreetingSchedule.DEFAULT_PROFILE_NAME }
    val isYouTubeActive: Boolean
        get() = activeYouTubeVideo != null
    val hasActivePlayer: Boolean
        get() = activeYouTubeVideo != null || currentTrack != null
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

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var restoredFromSnapshot = false
    private var lastSyncedYtNotificationKey: String? = null
    private val blockedCounter = AtomicInteger(0)
    @Volatile private var lastShieldFlushMs: Long = 0L
    @Volatile private var cachedInitialSnapshot: PlaybackSnapshot? = null
    private val phoneTimeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshGreetingFromPhoneClock()
        }
    }
    private val youtubeControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.getStringExtra(PlaybackService.EXTRA_CONTROL_CMD)) {
                "prev" -> skipPrevious()
                "toggle" -> togglePlayPause()
                "next" -> skipNext()
                "stop" -> closeYouTubeForeground()
            }
        }
    }

    init {
        val preset = RegionCatalog.byId(prefs.locationId)
        val savedProfile = prefs.profileName
        val shouldPromptProfile = savedProfile.isBlank() && !prefs.profilePrompted
        val styles = prefs.regionalStyles
        val era = prefs.eraStyle
        val regionMixes = RegionCatalog.buildRegionPlaylists(preset, styles, era)
        val savedShield = prefs.loadShieldConfig()
        val usePc = prefs.usePcServer

        _uiState.update {
            it.copy(
                selectedLocation = preset,
                profileName = savedProfile,
                showProfileDialog = shouldPromptProfile,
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
                activePlaylistName = regionMixes.firstOrNull()?.name.orEmpty()
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val savedOffline = prefs.loadOfflineTracks()
            val savedLocal = prefs.loadLocalTracks()
            val savedPlaylists = prefs.loadSavedPlaylists()
            val savedSnapshot = prefs.loadPlaybackSnapshot()
            val savedHidden = prefs.hiddenPlaylistNames
            val recentSearches = prefs.recentSearches
            cachedInitialSnapshot = savedSnapshot
            val filteredRegionMixes = regionMixes.filterNot { it.name.lowercase() in savedHidden }

            _uiState.update { state ->
                val activeQueue = if (state.queue.isEmpty() && savedSnapshot != null) savedSnapshot.queue else state.queue
                val activeIndex = if (state.queue.isEmpty() && savedSnapshot != null) savedSnapshot.currentIndex else state.currentQueueIndex
                val activeName = if (state.queue.isEmpty() && savedSnapshot != null) savedSnapshot.playlistName else filteredRegionMixes.firstOrNull()?.name.orEmpty()
                state.copy(
                    recommendedMixes = filteredRegionMixes.take(4),
                    regionalMoodMixes = filteredRegionMixes,
                    offlineTracks = savedOffline,
                    localTracks = savedLocal,
                    savedPlaylists = savedPlaylists,
                    recentSearches = recentSearches,
                    hiddenPlaylistNames = savedHidden,
                    activePlaylistName = activeName,
                    queue = activeQueue,
                    currentQueueIndex = activeIndex
                )
            }
            if (savedSnapshot != null) {
                _progressState.update { it.copy(audioPositionMs = savedSnapshot.positionMs) }
            }
        }

        startPlaybackConnection()
        if (usePc) {
            fetchPcServerMixes(announce = false)
        }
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
            }, MoreExecutors.directExecutor())
        }
    }

    private val controllerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            mediaController?.let { syncStateFromController(it) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaController?.let { syncStateFromController(it) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            mediaController?.let { syncStateFromController(it) }
        }
    }

    private fun syncStateFromController(controller: MediaController) {
        val existing = _uiState.value.queue
        val count = controller.mediaItemCount
        val queueUnchanged = count == existing.size && (
            count == 0 || (
                controller.getMediaItemAt(0).mediaId == existing.first().id &&
                    controller.getMediaItemAt(count - 1).mediaId == existing.last().id
                )
            )
        val queue = if (queueUnchanged) {
            existing
        } else {
            buildList(count) {
                for (i in 0 until count) {
                    val item = controller.getMediaItemAt(i)
                    add(
                        TrackItem(
                            id = item.mediaId,
                            title = item.mediaMetadata.title?.toString() ?: "Track",
                            artist = item.mediaMetadata.artist?.toString() ?: "Spotube",
                            album = item.mediaMetadata.albumTitle?.toString() ?: "",
                            streamUrl = item.localConfiguration?.uri?.toString() ?: "",
                            artworkUrl = item.mediaMetadata.artworkUri?.toString()
                        )
                    )
                }
            }
        }
        val idx = controller.currentMediaItemIndex.takeIf { it in queue.indices } ?: -1
        val playlistName = controller.currentMediaItem?.mediaMetadata?.extras
            ?.getString(PlaybackService.EXTRA_PLAYLIST_NAME)
            ?: _uiState.value.activePlaylistName

        val posMs = controller.currentPosition.coerceAtLeast(0L)
        val durMs = controller.duration.takeIf { it > 0 } ?: 0L
        val playing = controller.isPlaying
        _progressState.update { it.copy(audioPositionMs = posMs, audioDurationMs = durMs) }
        _uiState.update { state ->
            state.copy(
                queue = if (queue.isNotEmpty()) queue else state.queue,
                currentQueueIndex = if (idx >= 0) idx else state.currentQueueIndex,
                activePlaylistName = playlistName,
                isPlaying = playing
            )
        }
    }

    private fun restoreSavedPlaybackSnapshot(controller: MediaController) {
        viewModelScope.launch {
            val snapshot = cachedInitialSnapshot ?: withContext(Dispatchers.IO) { prefs.loadPlaybackSnapshot() }
            if (snapshot == null || snapshot.queue.isEmpty()) return@launch
            if (controller.mediaItemCount > 0) return@launch
            cachedInitialSnapshot = snapshot
            // Hydrate UI queue & saved position immediately without spinning up ExoPlayer audio decoders on cold start;
            // controller.setMediaItems + prepare runs lazily when the user actually taps Play.
            _progressState.update { it.copy(audioPositionMs = snapshot.positionMs) }
            _uiState.update {
                it.copy(
                    activePlaylistName = snapshot.playlistName,
                    queue = snapshot.queue,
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
                if (controller.isPlaying || controller.playbackState == Player.STATE_READY) {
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
        _uiState.update { it.copy(activeTab = tab) }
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
        mediaController?.clearMediaItems()
        _progressState.update { it.copy(audioPositionMs = 0L, audioDurationMs = 0L) }
        _uiState.update {
            it.copy(
                queue = emptyList(),
                currentQueueIndex = -1,
                isPlaying = false,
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
        _uiState.update { it.copy(recentSearches = emptyList(), statusMessage = "Search history cleared") }
    }

    fun updateRegion(presetId: String) {
        val preset = RegionCatalog.byId(presetId)
        val styles = preset.defaultStyles
        prefs.locationId = preset.id
        prefs.regionalStyles = styles
        val hidden = _uiState.value.hiddenPlaylistNames
        val mixes = RegionCatalog.buildRegionPlaylists(preset, styles, _uiState.value.selectedEra)
            .filterNot { it.name.lowercase() in hidden }
        _uiState.update {
            it.copy(
                selectedLocation = preset,
                selectedStyles = styles,
                recommendedMixes = mixes.take(4),
                regionalMoodMixes = mixes
            )
        }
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
        _uiState.update {
            it.copy(
                selectedStyles = next,
                recommendedMixes = mixes.take(4),
                regionalMoodMixes = mixes
            )
        }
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
        _uiState.update {
            it.copy(
                selectedEra = era,
                recommendedMixes = mixes.take(4),
                regionalMoodMixes = mixes
            )
        }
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
        }
    }

    fun refreshRecommendations() {
        if (_uiState.value.usePcServer) {
            fetchPcServerMixes(announce = false)
        } else {
            _uiState.update { it.copy(recommendedMixes = it.regionalMoodMixes.take(4)) }
        }
    }

    fun openAndPlayMix(mix: PlaylistMix, autoPlay: Boolean = true) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    loadingPlaylist = true,
                    activePlaylistName = mix.name,
                    statusMessage = "Loading ${mix.name}…"
                )
            }
            val storeCode = _uiState.value.selectedLocation.storeCode
            val loaded = repo.searchSpotubeTracks(mix.query, storeCode = storeCode, limit = 15)
            _uiState.update {
                it.copy(
                    loadingPlaylist = false,
                    activePlaylistTracks = loaded,
                    statusMessage = if (loaded.isEmpty()) "No open tracks found for ${mix.name}." else "${loaded.size} tracks ready"
                )
            }
            if (loaded.isNotEmpty() && autoPlay) {
                playQueue(loaded, startIndex = 0, playlistId = mix.id, playlistName = mix.name)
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
        if (clean.length < 2) return
        val recent = listOf(clean) + _uiState.value.recentSearches.filterNot { it.equals(clean, ignoreCase = true) }
        prefs.recentSearches = recent.take(8)
        _uiState.update { it.copy(recentSearches = prefs.recentSearches) }
        val snapshot = _uiState.value
        val enabled = snapshot.enabledPlatformIds
        if (enabled.isEmpty() && snapshot.selectedSearchPlatform != "local") {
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
        viewModelScope.launch {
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
    }

    fun enableAllPlatforms() {
        val allIds = SearchPlatformId.defaultIds
        prefs.enabledPlatformIds = allIds
        _uiState.update { it.copy(enabledPlatformIds = allIds, statusMessage = "All platforms enabled") }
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
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val controller = mediaController ?: return
        val mediaItems = tracks.map { toMediaItem(it, playlistId, playlistName) }

        controller.setMediaItems(mediaItems, safeIndex, 0L)
        controller.prepare()
        controller.play()

        viewModelScope.launch(Dispatchers.IO) {
            prefs.savePlaybackSnapshot(
                PlaybackSnapshot(
                    playlistId = playlistId,
                    playlistName = playlistName,
                    queue = tracks,
                    currentIndex = safeIndex,
                    positionMs = 0L
                )
            )
        }

        syncYouTubeForegroundService(video = null, playing = false)
        _progressState.update { it.copy(audioPositionMs = 0L, youtubePositionMs = 0L, youtubeDurationMs = 0L) }
        _uiState.update {
            it.copy(
                activePlaylistName = playlistName,
                queue = tracks,
                currentQueueIndex = safeIndex,
                isPlaying = true,
                activeYouTubeVideo = null,
                activeBrowserVideo = null,
                youtubeIsPlaying = false
            )
        }
    }

    private fun ensureControllerQueueLoaded(controller: MediaController, state: LowkeyUiState): Boolean {
        if (controller.playbackState != Player.STATE_IDLE || state.queue.isEmpty()) return false
        val snap = cachedInitialSnapshot
        val mediaItems = state.queue.map {
            toMediaItem(it, snap?.playlistId ?: "restored", state.activePlaylistName)
        }
        val idx = state.currentQueueIndex.coerceIn(0, mediaItems.lastIndex)
        controller.setMediaItems(mediaItems, idx, _progressState.value.audioPositionMs)
        controller.prepare()
        return true
    }

    fun addTrackToQueue(track: TrackItem) {
        val controller = mediaController
        val existing = _uiState.value.queue
        val updated = existing + track
        if (controller != null) {
            ensureControllerQueueLoaded(controller, _uiState.value)
            val item = toMediaItem(track, "queue", _uiState.value.activePlaylistName.ifBlank { "Queue" })
            controller.addMediaItem(item)
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
        }
        _uiState.update { it.copy(queue = updated, statusMessage = "Added “${track.title}” to queue") }
    }

    fun togglePlayPause() {
        val state = _uiState.value
        if (state.activeYouTubeVideo != null) {
            val nextPlay = !state.youtubeIsPlaying
            _uiState.update { it.copy(youtubeIsPlaying = nextPlay) }
            _youtubeJsCommands.tryEmit("window.__lowkeyControl && window.__lowkeyControl('${if (nextPlay) "play" else "pause"}');")
            return
        }
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            ensureControllerQueueLoaded(controller, state)
            controller.play()
        }
    }

    fun skipNext() {
        val state = _uiState.value
        if (state.activeYouTubeVideo != null) {
            val list = state.youtubeQueue
            if (list.isEmpty()) return
            val nextIndex = if (state.shuffleEnabled && list.size > 1) {
                val candidates = list.indices.filter { it != state.youtubeQueueIndex }
                candidates.random()
            } else {
                (state.youtubeQueueIndex + 1) % list.size
            }
            playYouTubeAt(nextIndex)
            return
        }
        val controller = mediaController ?: return
        ensureControllerQueueLoaded(controller, state)
        controller.seekToNextMediaItem()
    }

    fun skipPrevious() {
        val state = _uiState.value
        if (state.activeYouTubeVideo != null) {
            if (_progressState.value.youtubePositionMs > 3_000L) {
                seekTo(0L)
                return
            }
            val list = state.youtubeQueue
            if (list.isEmpty()) return
            val prevIndex = if (state.youtubeQueueIndex > 0) state.youtubeQueueIndex - 1 else list.lastIndex
            playYouTubeAt(prevIndex)
            return
        }
        val controller = mediaController ?: return
        ensureControllerQueueLoaded(controller, state)
        controller.seekToPreviousMediaItem()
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
        mediaController?.shuffleModeEnabled = next
        _uiState.update {
            it.copy(
                shuffleEnabled = next,
                statusMessage = if (next) "Shuffle ON" else "Shuffle OFF"
            )
        }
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
    }

    fun downloadOffline(track: TrackItem) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusMessage = "Downloading “${track.title}” for offline…") }
            val result = runCatching { repo.downloadTrackOffline(track) }
            result.onSuccess { cached ->
                val current = _uiState.value.offlineTracks.filterNot { it.id == cached.id }
                val updated = listOf(cached) + current
                prefs.saveOfflineTracks(updated)
                _uiState.update {
                    it.copy(
                        offlineTracks = updated,
                        statusMessage = "Saved “${cached.title}” offline"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = "Offline download failed: ${err.message}") }
            }
        }
    }

    fun openYouTubeForeground(video: YouTubeItem) {
        if (video.isEmbedRestricted) {
            openRestrictedVideoInBrowser(video)
            return
        }
        mediaController?.pause()
        val results = _uiState.value.youtubeSearchResults
        val queueList = if (results.any { it.videoId == video.videoId }) results else listOf(video) + results
        val index = queueList.indexOfFirst { it.videoId == video.videoId }.coerceAtLeast(0)
        _progressState.update { it.copy(youtubePositionMs = 0L, youtubeDurationMs = 0L) }
        _uiState.update {
            it.copy(
                activeYouTubeVideo = video,
                activeBrowserVideo = null,
                youtubeQueue = queueList,
                youtubeQueueIndex = index,
                youtubeIsPlaying = true,
                isPlayerExpanded = true
            )
        }
        syncYouTubeForegroundService(video = video, playing = true)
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
        val current = _uiState.value.activeYouTubeVideo ?: return
        val restricted = current.copy(isEmbedRestricted = true)
        _uiState.update { state ->
            val updatedYt = state.youtubeSearchResults.map {
                if (it.videoId == current.videoId) restricted else it
            }
            val updatedQueue = state.youtubeQueue.map {
                if (it.videoId == current.videoId) restricted else it
            }
            state.copy(
                youtubeSearchResults = updatedYt,
                youtubeQueue = updatedQueue,
                unifiedSearchResults = buildUnifiedSearchEntries(
                    query = state.searchQuery,
                    selectedPlatform = state.selectedSearchPlatform,
                    spotubeTracks = state.spotubeSearchResults,
                    youtubeVideos = updatedYt,
                    localTracks = state.localTracks,
                    enabledPlatforms = state.enabledPlatformIds
                ),
                statusMessage = "Embed restricted — opening in Lowkey Shield Browser"
            )
        }
        openRestrictedVideoInBrowser(restricted)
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
        val list = _uiState.value.youtubeQueue
        val target = list.getOrNull(index) ?: return
        mediaController?.pause()
        val shieldConfig = _uiState.value.shieldConfig
        _progressState.update { it.copy(youtubePositionMs = 0L, youtubeDurationMs = 0L) }
        _uiState.update {
            it.copy(
                activeYouTubeVideo = target,
                youtubeQueueIndex = index,
                youtubeIsPlaying = true
            )
        }
        syncYouTubeForegroundService(video = target, playing = true)
        val embedUrl = LowkeyShieldEngine.buildEmbedUrl(target.videoId, shieldConfig)
        _youtubeJsCommands.tryEmit("__LOAD_URL__:$embedUrl")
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
        syncYouTubeForegroundService(video = currentVideo, playing = isPlaying)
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

    private fun syncYouTubeForegroundService(video: YouTubeItem?, playing: Boolean) {
        val app = getApplication<Application>()
        if (video == null) {
            if (lastSyncedYtNotificationKey != null) {
                lastSyncedYtNotificationKey = null
                runCatching {
                    app.startService(
                        Intent(app, PlaybackService::class.java).apply {
                            action = PlaybackService.ACTION_CLEAR_YOUTUBE
                        }
                    )
                }
            }
            return
        }
        val key = "${video.videoId}|$playing"
        if (key == lastSyncedYtNotificationKey) return
        lastSyncedYtNotificationKey = key
        runCatching {
            ContextCompat.startForegroundService(
                app,
                Intent(app, PlaybackService::class.java).apply {
                    action = PlaybackService.ACTION_SYNC_YOUTUBE
                    putExtra(PlaybackService.EXTRA_YT_TITLE, video.title)
                    putExtra(PlaybackService.EXTRA_YT_ARTIST, video.channelTitle)
                    putExtra(PlaybackService.EXTRA_YT_PLAYING, playing)
                }
            )
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun reportStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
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
        syncYouTubeForegroundService(video = null, playing = false)
        runCatching { getApplication<Application>().unregisterReceiver(phoneTimeReceiver) }
        runCatching { getApplication<Application>().unregisterReceiver(youtubeControlReceiver) }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
