package com.thekoil.musya.playback

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.thekoil.musya.data.TrackDto

class MusyaPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var queueStore: QueueStore
    private var restoring = false
    private val handler = Handler(Looper.getMainLooper())
    private val savePositionTask = object : Runnable {
        override fun run() {
            persistQueue()
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        queueStore = QueueStore(this)
        player = ExoPlayer.Builder(this).build()
        mediaSession = MediaSession.Builder(this, player).build()
        restoreQueue()
        handler.postDelayed(savePositionTask, 5_000L)
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                persistQueue()
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                persistQueue()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                persistQueue()
            }
        })
    }

    private fun restoreQueue() {
        val saved = queueStore.load()
        if (saved.queue.isEmpty()) return
        restoring = true
        player.setMediaItems(saved.queue.map { it.toMediaItem() }, saved.index, saved.positionMs)
        player.prepare()
        restoring = false
        // Do not autoplay after process death. User can resume from notification/player.
    }

    fun setQueue(tracks: List<TrackDto>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        player.setMediaItems(
            tracks.map { it.toMediaItem() },
            startIndex.coerceIn(tracks.indices),
            0L
        )
        player.prepare()
        player.play()
        persistQueue()
    }

    private fun persistQueue() {
        if (restoring || !::queueStore.isInitialized) return
        val queue = (0 until player.mediaItemCount).mapNotNull { index ->
            player.getMediaItemAt(index).toTrackDto()
        }
        queueStore.save(queue, player.currentMediaItemIndex.coerceAtLeast(0), player.currentPosition)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Media3 owns foreground notification while playing. Keep playback alive after UI is dismissed.
        if (!player.isPlaying) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(savePositionTask)
        persistQueue()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}

private fun TrackDto.toMediaItem(): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setArtworkUri(artworkUrl?.takeIf { it.isNotBlank() }?.let(android.net.Uri::parse))
        .build()
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(streamUrl)
        .setMediaMetadata(metadata)
        .build()
}

private fun MediaItem.toTrackDto(): TrackDto? {
    val url = localConfiguration?.uri?.toString() ?: return null
    return TrackDto(
        id = mediaId,
        title = mediaMetadata.title?.toString() ?: "Unknown",
        artist = mediaMetadata.artist?.toString() ?: "Unknown artist",
        album = mediaMetadata.albumTitle?.toString() ?: "",
        durationMs = 0L,
        streamUrl = url,
        artworkUrl = mediaMetadata.artworkUri?.toString()
    )
}
