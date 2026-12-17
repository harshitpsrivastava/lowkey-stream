package com.lowkey.music.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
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

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistCurrentSnapshot()
        // Keep playing uninterrupted in the notification shade if audio is actively playing!
        // Only stop the foreground service cleanly when playback is paused or queue is empty.
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            pauseAllPlayersAndStopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        persistCurrentSnapshot()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private fun persistCurrentSnapshot() {
        if (player.mediaItemCount <= 0) return
        val queue = buildList {
            for (i in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(i)
                val extras = item.mediaMetadata.extras
                val rawJson = extras?.getString(EXTRA_TRACK_JSON)
                val parsed = rawJson?.let { runCatching { TrackItem.fromJson(JSONObject(it)) }.getOrNull() }
                if (parsed != null) {
                    add(parsed)
                } else {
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
        if (queue.isEmpty()) return

        val currentExtras = player.currentMediaItem?.mediaMetadata?.extras
        val playlistId = currentExtras?.getString(EXTRA_PLAYLIST_ID)
            ?: prefs.loadPlaybackSnapshot()?.playlistId.orEmpty()
        val playlistName = currentExtras?.getString(EXTRA_PLAYLIST_NAME)
            ?: prefs.loadPlaybackSnapshot()?.playlistName.orEmpty()

        prefs.savePlaybackSnapshot(
            PlaybackSnapshot(
                playlistId = playlistId,
                playlistName = playlistName,
                queue = queue,
                currentIndex = player.currentMediaItemIndex.coerceIn(0, queue.lastIndex),
                positionMs = player.currentPosition.coerceAtLeast(0L)
            )
        )
    }

    companion object {
        const val CHANNEL_ID = "lowkey_media_playback"
        const val EXTRA_TRACK_JSON = "lowkey_track_json"
        const val EXTRA_PLAYLIST_ID = "lowkey_playlist_id"
        const val EXTRA_PLAYLIST_NAME = "lowkey_playlist_name"
    }
}
