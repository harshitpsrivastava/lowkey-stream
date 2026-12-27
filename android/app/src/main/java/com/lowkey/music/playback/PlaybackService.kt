package com.lowkey.music.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.os.bundleOf
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.lowkey.music.MainActivity
import com.lowkey.music.R
import com.lowkey.music.data.LowkeyPreferences
import com.lowkey.music.model.PlaybackSnapshot
import com.lowkey.music.model.TrackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Foreground Media3 MediaSessionService backing Lowkey's single unified player:
 * - Wraps ExoPlayer and active YouTube playback behind one unified Player + MediaSession.
 * - Exposes one consistent Android MediaStyle notification, Quick Settings card, lock screen,
 *   and headset controls across both YouTube and Spotube/Local audio.
 * - Survives pressing Home, locking the screen, and backgrounding.
 * - Persists the active queue and timestamp for restore on reopen.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private lateinit var exoPlayer: ExoPlayer
    private lateinit var unifiedPlayer: UnifiedSessionPlayer
    private lateinit var prefs: LowkeyPreferences
    private var wakeLock: PowerManager.WakeLock? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        prefs = LowkeyPreferences(this)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(MediaCacheProvider.createDataSourceFactory(this)))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                volume = prefs.volume
                addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (!unifiedPlayer.isYouTubeMode) persistCurrentSnapshot()
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (!unifiedPlayer.isYouTubeMode) persistCurrentSnapshot()
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int
                    ) {
                        if (!unifiedPlayer.isYouTubeMode) persistCurrentSnapshot()
                    }
                })
            }

        unifiedPlayer = UnifiedSessionPlayer(exoPlayer)

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.notification_channel_name)
            .build()
        notificationProvider.setSmallIcon(R.drawable.ic_music_note)
        setMediaNotificationProvider(notificationProvider)

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            1001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        ensureNotificationChannel()

        mediaSession = MediaSession.Builder(this, unifiedPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(SessionCommand(CMD_SYNC_YOUTUBE, Bundle.EMPTY))
                        .add(SessionCommand(CMD_CLEAR_YOUTUBE, Bundle.EMPTY))
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(sessionCommands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> {
                    when (customCommand.customAction) {
                        CMD_SYNC_YOUTUBE -> {
                            handleSyncYouTubeBundle(args)
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        CMD_CLEAR_YOUTUBE -> {
                            handleClearYouTube()
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                    }
                    return super.onCustomCommand(session, controller, customCommand, args)
                }
            })
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SYNC_YOUTUBE -> {
                handleSyncYouTubeBundle(intent.extras ?: Bundle.EMPTY)
                return START_STICKY
            }
            ACTION_CLEAR_YOUTUBE -> {
                handleClearYouTube()
                return START_NOT_STICKY
            }
            ACTION_YOUTUBE_CONTROL_BTN -> {
                val cmd = intent.getStringExtra(EXTRA_CONTROL_CMD).orEmpty()
                if (cmd.isNotBlank()) dispatchRemoteCommand(cmd)
                return START_STICKY
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun handleSyncYouTubeBundle(bundle: Bundle) {
        val videoId = bundle.getString(EXTRA_YT_VIDEO_ID).orEmpty().ifBlank { "youtube" }
        val title = bundle.getString(EXTRA_YT_TITLE).orEmpty().ifBlank { "YouTube Audio" }
        val artist = bundle.getString(EXTRA_YT_ARTIST).orEmpty().ifBlank { "YouTube" }
        val artworkUrl = bundle.getString(EXTRA_YT_ARTWORK)
        val playing = bundle.getBoolean(EXTRA_YT_PLAYING, true)
        val positionMs = bundle.getLong(EXTRA_YT_POSITION_MS, 0L).coerceAtLeast(0L)
        val durationMs = bundle.getLong(EXTRA_YT_DURATION_MS, 0L).coerceAtLeast(0L)

        if (!unifiedPlayer.isYouTubeMode) {
            exoPlayer.pause()
        }
        updateWakeLock(playing)
        val stateChanged = unifiedPlayer.syncYouTubeState(
            videoId = videoId,
            title = title,
            artist = artist,
            artworkUrl = artworkUrl,
            playing = playing,
            positionMs = positionMs,
            durationMs = durationMs
        )
        if (stateChanged) {
            mediaSession?.let { session ->
                onUpdateNotification(session, playing)
            }
        }
    }

    private fun handleClearYouTube() {
        updateWakeLock(false)
        unifiedPlayer.clearYouTubeState()
        mediaSession?.let { session ->
            onUpdateNotification(session, exoPlayer.playWhenReady)
        }
    }

    private fun dispatchRemoteCommand(cmd: String, seekMs: Long = -1L) {
        sendBroadcast(
            Intent(ACTION_YOUTUBE_REMOTE_CONTROL).apply {
                setPackage(packageName)
                putExtra(EXTRA_CONTROL_CMD, cmd)
                if (seekMs >= 0L) putExtra(EXTRA_SEEK_MS, seekMs)
            }
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistCurrentSnapshot()
        if ((!exoPlayer.playWhenReady || exoPlayer.mediaItemCount == 0) && !unifiedPlayer.isYouTubePlaying) {
            updateWakeLock(false)
            unifiedPlayer.clearYouTubeState()
            pauseAllPlayersAndStopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        persistCurrentSnapshot()
        updateWakeLock(false)
        mediaSession?.run {
            exoPlayer.release()
            release()
            mediaSession = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.notification_channel_name),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setShowBadge(false)
                    }
                )
            }
        }
    }

    private fun updateWakeLock(acquire: Boolean) {
        if (acquire) {
            val wl = wakeLock ?: (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LowkeyMusic::YouTubeBackground")
                .also {
                    it.setReferenceCounted(false)
                    wakeLock = it
                }
            if (!wl.isHeld) {
                wl.acquire(6 * 60 * 60 * 1000L)
            }
        } else {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
        }
    }

    private fun persistCurrentSnapshot() {
        if (unifiedPlayer.isYouTubeMode) {
            val posMs = unifiedPlayer.currentPosition.coerceAtLeast(0L)
            serviceScope.launch {
                prefs.updateUnifiedSnapshotPosition(posMs)
            }
            return
        }
        val totalCount = exoPlayer.mediaItemCount
        if (totalCount <= 0) return
        val currentExtras = exoPlayer.currentMediaItem?.mediaMetadata?.extras
        val playlistIdHint = currentExtras?.getString(EXTRA_PLAYLIST_ID)
        val playlistNameHint = currentExtras?.getString(EXTRA_PLAYLIST_NAME)
        val currentIdx = exoPlayer.currentMediaItemIndex.coerceIn(0, totalCount - 1)
        val posMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        val windowStart = if (totalCount <= 50) 0 else (currentIdx - 25).coerceIn(0, totalCount - 50)
        val windowEnd = minOf(totalCount, windowStart + 50)
        val adjustedIndex = (currentIdx - windowStart).coerceIn(0, (windowEnd - windowStart - 1).coerceAtLeast(0))
        val rawItems = buildList {
            for (i in windowStart until windowEnd) {
                val item = exoPlayer.getMediaItemAt(i)
                add(
                    RawSnapshotItem(
                        mediaId = item.mediaId,
                        rawJson = item.mediaMetadata.extras?.getString(EXTRA_TRACK_JSON),
                        title = item.mediaMetadata.title?.toString() ?: "Track",
                        artist = item.mediaMetadata.artist?.toString() ?: "Spotube",
                        album = item.mediaMetadata.albumTitle?.toString() ?: "",
                        streamUrl = item.localConfiguration?.uri?.toString() ?: "",
                        artworkUrl = item.mediaMetadata.artworkUri?.toString()
                    )
                )
            }
        }
        if (rawItems.isEmpty()) return

        serviceScope.launch {
            val queue = rawItems.map { raw ->
                raw.rawJson?.let { runCatching { TrackItem.fromJson(JSONObject(it)) }.getOrNull() }
                    ?: TrackItem(
                        id = raw.mediaId,
                        title = raw.title,
                        artist = raw.artist,
                        album = raw.album,
                        streamUrl = raw.streamUrl,
                        artworkUrl = raw.artworkUrl
                    )
            }
            val prevSnapshot = prefs.loadPlaybackSnapshot()
            prefs.savePlaybackSnapshot(
                PlaybackSnapshot(
                    playlistId = playlistIdHint ?: prevSnapshot?.playlistId.orEmpty(),
                    playlistName = playlistNameHint ?: prevSnapshot?.playlistName.orEmpty(),
                    queue = queue,
                    currentIndex = adjustedIndex.coerceIn(0, queue.lastIndex),
                    positionMs = posMs
                )
            )
            val prevUnified = prefs.loadUnifiedPlaybackSnapshot()
            if (prevUnified != null && prevUnified.entries.none { it is com.lowkey.music.model.UnifiedSearchEntry.Video }) {
                prefs.updateUnifiedSnapshotPosition(posMs)
            }
        }
    }

    /**
     * Bridges Media3's single MediaSession between ExoPlayer (Spotube/Local/Radio/Podcasts)
     * and the in-app YouTube WebView/Shield player so Android always displays ONE MediaStyle
     * player notification, lock-screen card, and transport control surface.
     */
    private inner class UnifiedSessionPlayer(
        private val delegate: ExoPlayer
    ) : ForwardingPlayer(delegate) {
        private val listeners = CopyOnWriteArraySet<Player.Listener>()

        @Volatile var isYouTubeMode: Boolean = false
            private set
        @Volatile var isYouTubePlaying: Boolean = false
            private set
        private var ytVideoId: String = ""
        private var ytTitle: String = ""
        private var ytArtist: String = ""
        private var ytArtworkUrl: String? = null
        private var ytPositionMs: Long = 0L
        private var ytDurationMs: Long = 0L
        private var ytMediaItem: MediaItem? = null
        private var ytTimeline: Timeline = Timeline.EMPTY

        private val exoForwarder = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (!isYouTubeMode) listeners.forEach { it.onEvents(this@UnifiedSessionPlayer, events) }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (!isYouTubeMode) listeners.forEach { it.onTimelineChanged(timeline, reason) }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (!isYouTubeMode) listeners.forEach { it.onMediaItemTransition(mediaItem, reason) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!isYouTubeMode) listeners.forEach { it.onPlaybackStateChanged(playbackState) }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!isYouTubeMode) listeners.forEach { it.onPlayWhenReadyChanged(playWhenReady, reason) }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isYouTubeMode) listeners.forEach { it.onIsPlayingChanged(isPlaying) }
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                if (!isYouTubeMode) listeners.forEach { it.onMediaMetadataChanged(mediaMetadata) }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (!isYouTubeMode) listeners.forEach { it.onPositionDiscontinuity(oldPosition, newPosition, reason) }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (!isYouTubeMode) listeners.forEach { it.onShuffleModeEnabledChanged(shuffleModeEnabled) }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                if (!isYouTubeMode) listeners.forEach { it.onRepeatModeChanged(repeatMode) }
            }

            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                if (!isYouTubeMode) listeners.forEach { it.onAvailableCommandsChanged(availableCommands) }
            }
        }

        init {
            delegate.addListener(exoForwarder)
        }

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners.remove(listener)
        }

        fun syncYouTubeState(
            videoId: String,
            title: String,
            artist: String,
            artworkUrl: String?,
            playing: Boolean,
            positionMs: Long,
            durationMs: Long
        ): Boolean {
            val wasMode = isYouTubeMode
            val videoChanged = !wasMode || ytVideoId != videoId || ytTitle != title || ytArtworkUrl != artworkUrl
            val playChanged = !wasMode || isYouTubePlaying != playing
            val durationSignificantlyChanged = durationMs > 0L &&
                (ytDurationMs <= 0L || kotlin.math.abs(ytDurationMs - durationMs) >= 1_500L)

            isYouTubeMode = true
            isYouTubePlaying = playing
            ytVideoId = videoId
            ytTitle = title
            ytArtist = artist
            ytArtworkUrl = artworkUrl
            ytPositionMs = positionMs
            if (durationSignificantlyChanged || videoChanged) {
                ytDurationMs = durationMs
            }

            if (videoChanged || durationSignificantlyChanged || ytMediaItem == null) {
                val safeArtUri = artworkUrl?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
                    ?: Uri.parse("https://i.ytimg.com/vi/$videoId/hqdefault.jpg")
                val meta = MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle("YouTube")
                    .setArtworkUri(safeArtUri)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setExtras(bundleOf(EXTRA_IS_YOUTUBE to true))
                    .build()
                val item = MediaItem.Builder()
                    .setMediaId("yt:$videoId")
                    .setMediaMetadata(meta)
                    .build()
                ytMediaItem = item
                val effectiveDur = if (ytDurationMs > 0L) ytDurationMs else durationMs
                val durationUs = if (effectiveDur > 0L) Util.msToUs(effectiveDur) else C.TIME_UNSET
                ytTimeline = SinglePeriodTimeline(
                    durationUs,
                    effectiveDur > 0L,
                    false,
                    false,
                    null,
                    item
                )
            }

            if (!wasMode) {
                listeners.forEach { it.onAvailableCommandsChanged(availableCommands) }
            }
            if (videoChanged || durationSignificantlyChanged) {
                listeners.forEach { l ->
                    l.onTimelineChanged(ytTimeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
                    l.onMediaItemTransition(ytMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
                    ytMediaItem?.mediaMetadata?.let { l.onMediaMetadataChanged(it) }
                }
            }
            if (!wasMode) {
                listeners.forEach { it.onPlaybackStateChanged(Player.STATE_READY) }
            }
            if (playChanged) {
                listeners.forEach { l ->
                    l.onPlayWhenReadyChanged(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                    l.onIsPlayingChanged(playing)
                }
            }
            return !wasMode || videoChanged || playChanged || durationSignificantlyChanged
        }

        fun clearYouTubeState() {
            if (!isYouTubeMode) return
            isYouTubeMode = false
            isYouTubePlaying = false
            ytMediaItem = null
            ytTimeline = Timeline.EMPTY
            listeners.forEach { l ->
                l.onAvailableCommandsChanged(delegate.availableCommands)
                l.onTimelineChanged(delegate.currentTimeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
                l.onMediaItemTransition(delegate.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
                l.onMediaMetadataChanged(delegate.mediaMetadata)
                l.onPlaybackStateChanged(delegate.playbackState)
                l.onPlayWhenReadyChanged(delegate.playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                l.onIsPlayingChanged(delegate.isPlaying)
            }
        }

        override fun getAvailableCommands(): Player.Commands {
            if (!isYouTubeMode) return super.getAvailableCommands()
            return Player.Commands.Builder()
                .addAll(
                    Player.COMMAND_PLAY_PAUSE,
                    Player.COMMAND_PREPARE,
                    Player.COMMAND_STOP,
                    Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_GET_TIMELINE,
                    Player.COMMAND_GET_METADATA,
                    Player.COMMAND_GET_VOLUME,
                    Player.COMMAND_SET_VOLUME
                )
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            return if (isYouTubeMode) availableCommands.contains(command) else super.isCommandAvailable(command)
        }

        override fun getPlaybackState(): Int = if (isYouTubeMode) Player.STATE_READY else super.getPlaybackState()
        override fun getPlayWhenReady(): Boolean = if (isYouTubeMode) isYouTubePlaying else super.getPlayWhenReady()
        override fun isPlaying(): Boolean = if (isYouTubeMode) isYouTubePlaying else super.isPlaying()
        override fun getCurrentTimeline(): Timeline = if (isYouTubeMode) ytTimeline else super.getCurrentTimeline()
        override fun getMediaItemCount(): Int = if (isYouTubeMode) (if (ytMediaItem != null) 1 else 0) else super.getMediaItemCount()
        override fun getMediaItemAt(index: Int): MediaItem = if (isYouTubeMode) (ytMediaItem ?: MediaItem.EMPTY) else super.getMediaItemAt(index)
        override fun getCurrentMediaItem(): MediaItem? = if (isYouTubeMode) ytMediaItem else super.getCurrentMediaItem()
        override fun getCurrentMediaItemIndex(): Int = if (isYouTubeMode) 0 else super.getCurrentMediaItemIndex()
        override fun getMediaMetadata(): MediaMetadata = if (isYouTubeMode) (ytMediaItem?.mediaMetadata ?: MediaMetadata.EMPTY) else super.getMediaMetadata()
        override fun getCurrentPosition(): Long = if (isYouTubeMode) ytPositionMs else super.getCurrentPosition()
        override fun getBufferedPosition(): Long = if (isYouTubeMode) ytPositionMs else super.getBufferedPosition()
        override fun getDuration(): Long = if (isYouTubeMode) (if (ytDurationMs > 0L) ytDurationMs else C.TIME_UNSET) else super.getDuration()
        override fun isCurrentMediaItemSeekable(): Boolean = if (isYouTubeMode) ytDurationMs > 0L else super.isCurrentMediaItemSeekable()
        override fun isCurrentMediaItemLive(): Boolean = if (isYouTubeMode) false else super.isCurrentMediaItemLive()
        override fun getPlaybackParameters(): PlaybackParameters =
            if (isYouTubeMode) PlaybackParameters.DEFAULT else super.getPlaybackParameters()

        override fun hasPreviousMediaItem(): Boolean = if (isYouTubeMode) true else super.hasPreviousMediaItem()
        override fun hasNextMediaItem(): Boolean = if (isYouTubeMode) true else super.hasNextMediaItem()

        override fun prepare() {
            if (!isYouTubeMode) super.prepare()
        }

        override fun play() {
            if (isYouTubeMode) {
                isYouTubePlaying = true
                updateWakeLock(true)
                dispatchRemoteCommand("play")
                listeners.forEach { l ->
                    l.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                    l.onIsPlayingChanged(true)
                }
                mediaSession?.let { onUpdateNotification(it, true) }
            } else {
                super.play()
            }
        }

        override fun pause() {
            if (isYouTubeMode) {
                isYouTubePlaying = false
                updateWakeLock(false)
                dispatchRemoteCommand("pause")
                listeners.forEach { l ->
                    l.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                    l.onIsPlayingChanged(false)
                }
                mediaSession?.let { onUpdateNotification(it, false) }
            } else {
                super.pause()
            }
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (isYouTubeMode) {
                if (playWhenReady) play() else pause()
            } else {
                super.setPlayWhenReady(playWhenReady)
            }
        }

        override fun stop() {
            if (isYouTubeMode) {
                pause()
            } else {
                super.stop()
            }
        }

        override fun seekTo(positionMs: Long) {
            if (isYouTubeMode) {
                val clamped = positionMs.coerceAtLeast(0L)
                ytPositionMs = clamped
                dispatchRemoteCommand("seek", seekMs = clamped)
            } else {
                super.seekTo(positionMs)
            }
        }

        override fun seekToDefaultPosition() {
            if (isYouTubeMode) seekTo(0L) else super.seekToDefaultPosition()
        }

        override fun seekToNext() {
            if (isYouTubeMode) dispatchRemoteCommand("next") else super.seekToNext()
        }

        override fun seekToNextMediaItem() {
            if (isYouTubeMode) dispatchRemoteCommand("next") else super.seekToNextMediaItem()
        }

        override fun seekToPrevious() {
            if (isYouTubeMode) dispatchRemoteCommand("prev") else super.seekToPrevious()
        }

        override fun seekToPreviousMediaItem() {
            if (isYouTubeMode) dispatchRemoteCommand("prev") else super.seekToPreviousMediaItem()
        }
    }

    private data class RawSnapshotItem(
        val mediaId: String,
        val rawJson: String?,
        val title: String,
        val artist: String,
        val album: String,
        val streamUrl: String,
        val artworkUrl: String?
    )

    companion object {
        const val CHANNEL_ID = "lowkey_media_playback"
        const val CMD_SYNC_YOUTUBE = "com.lowkey.music.cmd.SYNC_YOUTUBE"
        const val CMD_CLEAR_YOUTUBE = "com.lowkey.music.cmd.CLEAR_YOUTUBE"
        const val ACTION_SYNC_YOUTUBE = "com.lowkey.music.action.SYNC_YOUTUBE"
        const val ACTION_CLEAR_YOUTUBE = "com.lowkey.music.action.CLEAR_YOUTUBE"
        const val ACTION_YOUTUBE_CONTROL_BTN = "com.lowkey.music.action.YOUTUBE_CONTROL_BTN"
        const val ACTION_YOUTUBE_REMOTE_CONTROL = "com.lowkey.music.action.YOUTUBE_REMOTE_CONTROL"
        const val EXTRA_YT_VIDEO_ID = "lowkey_yt_video_id"
        const val EXTRA_YT_TITLE = "lowkey_yt_title"
        const val EXTRA_YT_ARTIST = "lowkey_yt_artist"
        const val EXTRA_YT_ARTWORK = "lowkey_yt_artwork"
        const val EXTRA_YT_PLAYING = "lowkey_yt_playing"
        const val EXTRA_YT_POSITION_MS = "lowkey_yt_position_ms"
        const val EXTRA_YT_DURATION_MS = "lowkey_yt_duration_ms"
        const val EXTRA_IS_YOUTUBE = "lowkey_is_youtube"
        const val EXTRA_CONTROL_CMD = "lowkey_control_cmd"
        const val EXTRA_SEEK_MS = "lowkey_seek_ms"
        const val EXTRA_TRACK_JSON = "lowkey_track_json"
        const val EXTRA_PLAYLIST_ID = "lowkey_playlist_id"
        const val EXTRA_PLAYLIST_NAME = "lowkey_playlist_name"
    }
}
