package com.lowkey.music.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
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

/**
 * Foreground Media3 MediaSessionService mirroring YouTube Music's Android architecture:
 * - Decouples ExoPlayer audio streaming & caching from MainActivity UI.
 * - Exposes a system MediaStyle notification & lock-screen/headset controls.
 * - Survives pressing Home, locking the screen, and swiping the UI from Android Recents while playing.
 * - Persists the active playlist, queue, track index, and timestamp for instant restore on reopen.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var prefs: LowkeyPreferences
    private var sessionActivityIntent: PendingIntent? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var youtubeBackgroundActive: Boolean = false
    @Volatile private var youtubePlaying: Boolean = false

    override fun onCreate() {
        super.onCreate()
        prefs = LowkeyPreferences(this)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(MediaCacheProvider.createDataSourceFactory(this)))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                volume = prefs.volume
                addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        persistCurrentSnapshot()
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        persistCurrentSnapshot()
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int
                    ) {
                        persistCurrentSnapshot()
                    }
                })
            }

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
        sessionActivityIntent = sessionActivity
        ensureNotificationChannel()

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SYNC_YOUTUBE -> {
                val title = intent.getStringExtra(EXTRA_YT_TITLE).orEmpty().ifBlank { "YouTube Audio" }
                val artist = intent.getStringExtra(EXTRA_YT_ARTIST).orEmpty().ifBlank { "YouTube" }
                val playing = intent.getBooleanExtra(EXTRA_YT_PLAYING, true)
                youtubeBackgroundActive = true
                youtubePlaying = playing
                updateWakeLock(playing)
                promoteYouTubeForeground(title, artist, playing)
                return START_STICKY
            }
            ACTION_YOUTUBE_CONTROL_BTN -> {
                val cmd = intent.getStringExtra(EXTRA_CONTROL_CMD).orEmpty()
                if (cmd.isNotBlank()) {
                    sendBroadcast(
                        Intent(ACTION_YOUTUBE_REMOTE_CONTROL).apply {
                            setPackage(packageName)
                            putExtra(EXTRA_CONTROL_CMD, cmd)
                        }
                    )
                }
                return START_STICKY
            }
            ACTION_CLEAR_YOUTUBE -> {
                youtubeBackgroundActive = false
                youtubePlaying = false
                updateWakeLock(false)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(YOUTUBE_NOTIFICATION_ID)
                if (!player.playWhenReady) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                }
                return START_NOT_STICKY
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistCurrentSnapshot()
        // Keep playing uninterrupted in the notification shade if audio is actively playing!
        // Only stop the foreground service cleanly when playback is paused or queue is empty.
        if ((!player.playWhenReady || player.mediaItemCount == 0) && !youtubePlaying) {
            pauseAllPlayersAndStopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        persistCurrentSnapshot()
        updateWakeLock(false)
        mediaSession?.run {
            player.release()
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

    private fun promoteYouTubeForeground(title: String, artist: String, playing: Boolean) {
        ensureNotificationChannel()
        val prevPi = serviceActionPendingIntent(11, "prev")
        val togglePi = serviceActionPendingIntent(12, "toggle")
        val nextPi = serviceActionPendingIntent(13, "next")

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_music_note)
            .setContentTitle(title)
            .setContentText("$artist · YouTube background")
            .setContentIntent(sessionActivityIntent)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevPi)
            .addAction(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Play",
                togglePi
            )
            .addAction(android.R.drawable.ic_media_next, "Next", nextPi)

        val notification: Notification = builder.build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                YOUTUBE_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(YOUTUBE_NOTIFICATION_ID, notification)
        }
    }

    private fun serviceActionPendingIntent(requestCode: Int, cmd: String): PendingIntent {
        val intent = Intent(this, PlaybackService::class.java).apply {
            action = ACTION_YOUTUBE_CONTROL_BTN
            putExtra(EXTRA_CONTROL_CMD, cmd)
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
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
        if (player.mediaItemCount <= 0) return
        val currentExtras = player.currentMediaItem?.mediaMetadata?.extras
        val playlistIdHint = currentExtras?.getString(EXTRA_PLAYLIST_ID)
        val playlistNameHint = currentExtras?.getString(EXTRA_PLAYLIST_NAME)
        val currentIdx = player.currentMediaItemIndex.coerceAtLeast(0)
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val rawItems = buildList {
            for (i in 0 until minOf(player.mediaItemCount, 50)) {
                val item = player.getMediaItemAt(i)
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
                    currentIndex = currentIdx.coerceIn(0, queue.lastIndex),
                    positionMs = posMs
                )
            )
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
        const val YOUTUBE_NOTIFICATION_ID = 2002
        const val ACTION_SYNC_YOUTUBE = "com.lowkey.music.action.SYNC_YOUTUBE"
        const val ACTION_CLEAR_YOUTUBE = "com.lowkey.music.action.CLEAR_YOUTUBE"
        const val ACTION_YOUTUBE_CONTROL_BTN = "com.lowkey.music.action.YOUTUBE_CONTROL_BTN"
        const val ACTION_YOUTUBE_REMOTE_CONTROL = "com.lowkey.music.action.YOUTUBE_REMOTE_CONTROL"
        const val EXTRA_YT_TITLE = "lowkey_yt_title"
        const val EXTRA_YT_ARTIST = "lowkey_yt_artist"
        const val EXTRA_YT_PLAYING = "lowkey_yt_playing"
        const val EXTRA_CONTROL_CMD = "lowkey_control_cmd"
        const val EXTRA_TRACK_JSON = "lowkey_track_json"
        const val EXTRA_PLAYLIST_ID = "lowkey_playlist_id"
        const val EXTRA_PLAYLIST_NAME = "lowkey_playlist_name"
    }
}
