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
import com.lowkey.music.data.LowkeyPreferences
import com.lowkey.music.data.SpotubeRepository
import com.lowkey.music.model.EraStyle
import com.lowkey.music.model.GreetingSchedule
import com.lowkey.music.model.GreetingSlot
import com.lowkey.music.model.PlaybackSnapshot
import com.lowkey.music.model.PlaylistMix
import com.lowkey.music.model.RegionCatalog
import com.lowkey.music.model.RegionPreset
import com.lowkey.music.model.SearchPlatformId
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.YouTubeItem
import com.lowkey.music.playback.PlaybackService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab(val label: String) {
    HOME("Home"),
    SEARCH("Search"),
    OFFLINE("Offline"),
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
    val spotubeSearchResults: List<TrackItem> = emptyList(),
    val youtubeSearchResults: List<YouTubeItem> = emptyList(),
    val searching: Boolean = false,
    val offlineTracks: List<TrackItem> = emptyList(),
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
    val controllerConnected: Boolean = false,
    val statusMessage: String? = null
) {
    val currentTrack: TrackItem?
        get() = queue.getOrNull(currentQueueIndex)
    val displayProfileName: String
        get() = profileName.ifBlank { GreetingSchedule.DEFAULT_PROFILE_NAME }
}

class LowkeyViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = LowkeyPreferences(application)
    private val repo = SpotubeRepository(application)

    private val _uiState = MutableStateFlow(LowkeyUiState())
    val uiState: StateFlow<LowkeyUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var restoredFromSnapshot = false
    private val phoneTimeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshGreetingFromPhoneClock()
        }
    }

    init {
        val preset = RegionCatalog.byId(prefs.locationId)
        val savedProfile = prefs.profileName
        val shouldPromptProfile = savedProfile.isBlank() && !prefs.profilePrompted
        val styles = prefs.regionalStyles
        val era = prefs.eraStyle
        val regionMixes = RegionCatalog.buildRegionPlaylists(preset, styles, era)
        val savedOffline = prefs.loadOfflineTracks()
        val savedSnapshot = prefs.loadPlaybackSnapshot()
        val savedHidden = prefs.hiddenPlaylistNames
        val usePc = prefs.usePcServer
        val filteredRegionMixes = regionMixes.filterNot { it.name.lowercase() in savedHidden }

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
                recommendedMixes = filteredRegionMixes.take(4),
                regionalMoodMixes = filteredRegionMixes,
                offlineTracks = savedOffline,
                enabledPlatformIds = prefs.enabledPlatformIds,
                restrictionFreeOnly = prefs.restrictionFreeOnly,
                showPreviewResults = prefs.showPreviewResults,
                hiddenPlaylistNames = savedHidden,
                volume = prefs.volume,
                activePlaylistName = savedSnapshot?.playlistName ?: filteredRegionMixes.firstOrNull()?.name.orEmpty(),
                queue = savedSnapshot?.queue.orEmpty(),
                currentQueueIndex = savedSnapshot?.currentIndex ?: -1,
                positionMs = savedSnapshot?.positionMs ?: 0L
            )
        }

        connectToPlaybackService()
        if (usePc) {
            fetchPcServerMixes(announce = false)
        }
        startProgressTicker()
        registerPhoneTimeReceiver()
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
        val queue = buildList {
            for (i in 0 until controller.mediaItemCount) {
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
        val idx = controller.currentMediaItemIndex.takeIf { it in queue.indices } ?: -1
        val playlistName = controller.currentMediaItem?.mediaMetadata?.extras
            ?.getString(PlaybackService.EXTRA_PLAYLIST_NAME)
            ?: _uiState.value.activePlaylistName

        _uiState.update { state ->
            state.copy(
                queue = if (queue.isNotEmpty()) queue else state.queue,
                currentQueueIndex = if (idx >= 0) idx else state.currentQueueIndex,
                activePlaylistName = playlistName,
                isPlaying = controller.isPlaying,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = controller.duration.takeIf { it > 0 } ?: 0L
            )
        }
    }

    private fun restoreSavedPlaybackSnapshot(controller: MediaController) {
        val snapshot = prefs.loadPlaybackSnapshot() ?: return
        if (snapshot.queue.isEmpty()) return
        val mediaItems = snapshot.queue.map { toMediaItem(it, snapshot.playlistId, snapshot.playlistName) }
        controller.setMediaItems(mediaItems, snapshot.currentIndex, snapshot.positionMs)
        controller.prepare()
        // Keep paused until the user taps Play, preserving their exact playlist, track & timestamp across Recents close!
        _uiState.update {
            it.copy(
                activePlaylistName = snapshot.playlistName,
                queue = snapshot.queue,
                currentQueueIndex = snapshot.currentIndex,
                positionMs = snapshot.positionMs,
                statusMessage = "Restored “${snapshot.playlistName}” (${snapshot.queue.getOrNull(snapshot.currentIndex)?.title ?: "Ready"})"
            )
        }
    }

    private fun startProgressTicker() {
        viewModelScope.launch {
            while (true) {
                delay(500L)
                refreshGreetingFromPhoneClock()
                val controller = mediaController ?: continue
                if (controller.isPlaying || controller.playbackState == Player.STATE_READY) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0 } ?: 0L
                    _uiState.update { it.copy(positionMs = pos, durationMs = dur, isPlaying = controller.isPlaying) }
                }
            }
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab) }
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

    fun searchAll(query: String) {
        val clean = query.trim()
        _uiState.update { it.copy(searchQuery = clean) }
        if (clean.length < 2) return
        val snapshot = _uiState.value
        val enabled = snapshot.enabledPlatformIds
        if (enabled.isEmpty()) {
            _uiState.update {
                it.copy(
                    searching = false,
                    spotubeSearchResults = emptyList(),
                    youtubeSearchResults = emptyList(),
                    statusMessage = "All platforms turned off in Settings."
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(searching = true) }
            val store = snapshot.selectedLocation.storeCode
            val spotube = repo.searchSpotubeTracks(
                query = clean,
                storeCode = store,
                limit = 16,
                enabledPlatforms = enabled,
                includePreviews = snapshot.showPreviewResults
            )
            val youtube = if (SearchPlatformId.YOUTUBE.id in enabled) {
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
            if (snapshot.usePcServer) {
                repo.recordSearchEvent(snapshot.serverBaseUrl, clean, "search")
            }
            _uiState.update {
                it.copy(
                    searching = false,
                    spotubeSearchResults = spotube,
                    youtubeSearchResults = youtube
                )
            }
        }
    }

    fun togglePlatformEnabled(platformId: String) {
        val current = _uiState.value.enabledPlatformIds
        val next = if (platformId in current) current - platformId else current + platformId
        prefs.enabledPlatformIds = next
        _uiState.update { it.copy(enabledPlatformIds = next) }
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

        prefs.savePlaybackSnapshot(
            PlaybackSnapshot(
                playlistId = playlistId,
                playlistName = playlistName,
                queue = tracks,
                currentIndex = safeIndex,
                positionMs = 0L
            )
        )

        _uiState.update {
            it.copy(
                activePlaylistName = playlistName,
                queue = tracks,
                currentQueueIndex = safeIndex,
                isPlaying = true,
                activeYouTubeVideo = null
            )
        }
    }

    fun addTrackToQueue(track: TrackItem) {
        val controller = mediaController
        val existing = _uiState.value.queue
        val updated = existing + track
        if (controller != null) {
            val item = toMediaItem(track, "queue", _uiState.value.activePlaylistName.ifBlank { "Queue" })
            controller.addMediaItem(item)
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
        }
        _uiState.update { it.copy(queue = updated, statusMessage = "Added “${track.title}” to queue") }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_IDLE && _uiState.value.queue.isNotEmpty()) {
                val snap = prefs.loadPlaybackSnapshot()
                val mediaItems = _uiState.value.queue.map {
                    toMediaItem(it, snap?.playlistId ?: "restored", _uiState.value.activePlaylistName)
                }
                val idx = _uiState.value.currentQueueIndex.coerceIn(0, mediaItems.lastIndex)
                controller.setMediaItems(mediaItems, idx, _uiState.value.positionMs)
                controller.prepare()
            }
            controller.play()
        }
    }

    fun skipNext() {
        mediaController?.seekToNextMediaItem()
    }

    fun skipPrevious() {
        mediaController?.seekToPreviousMediaItem()
    }

    fun seekTo(positionMs: Long) {
        mediaController?.seekTo(positionMs.coerceAtLeast(0L))
        _uiState.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        prefs.volume = clamped
        mediaController?.volume = clamped
        _uiState.update { it.copy(volume = clamped) }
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
        // Pause background audio engine cleanly when launching official foreground YouTube player
        mediaController?.pause()
        _uiState.update { it.copy(activeYouTubeVideo = video) }
    }

    fun closeYouTubeForeground() {
        _uiState.update { it.copy(activeYouTubeVideo = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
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
        runCatching { getApplication<Application>().unregisterReceiver(phoneTimeReceiver) }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
