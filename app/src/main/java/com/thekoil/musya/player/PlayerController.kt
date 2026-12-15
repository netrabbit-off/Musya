package com.thekoil.musya.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.thekoil.musya.data.Track

object PlayerController {

    private var player: Player? = null
    private var queue: List<Track> = emptyList()
    private var index: Int = -1

    var onNeedMore: (() -> Unit)? = null
    var onTrackStarted: ((Track) -> Unit)? = null
    var onTrackEnded: (() -> Unit)? = null
    var onPlayingChanged: ((Boolean) -> Unit)? = null
    var onProgress: ((Long, Long) -> Unit)? = null

    val currentPlayer: Player? get() = player
    val currentTrack: Track? get() = queue.getOrNull(index)
    val currentQueue: List<Track> get() = queue

    fun attach(p: Player) {
        player = p
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val id = mediaItem?.mediaId ?: return
                val t = queue.firstOrNull { it.id == id } ?: return
                index = queue.indexOf(t)
                onTrackStarted?.invoke(t)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onPlayingChanged?.invoke(isPlaying)
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    onTrackEnded?.invoke()
                }
            }
        })
    }

    fun setQueue(tracks: List<Track>, startIndex: Int = 0, autoPlay: Boolean = false) {
        queue = tracks
        index = startIndex
        val p = player ?: return
        p.setMediaItems(tracks.map { it.toMediaItem() }, startIndex, 0)
        p.prepare()
        if (autoPlay) p.play()
    }

    fun appendToQueue(tracks: List<Track>) {
        val p = player ?: return
        queue = queue + tracks
        p.addMediaItems(tracks.map { it.toMediaItem() })
    }

    fun play() { player?.play() }
    fun pause() { player?.pause() }
    fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun next() { player?.seekToNextMediaItem() }
    fun previous() { player?.seekToPreviousMediaItem() }
    fun seekTo(ms: Long) { player?.seekTo(ms) }

    fun playTrackAt(pos: Int) {
        val p = player ?: return
        p.seekTo(pos, 0)
        p.play()
    }

    private fun Track.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setUri(streamUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(artworkUrl?.let { Uri.parse(it) })
                    .build()
            )
            .build()
}