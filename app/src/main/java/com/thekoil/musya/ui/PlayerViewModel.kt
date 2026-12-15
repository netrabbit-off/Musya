package com.thekoil.musya.ui

import android.app.Application
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.thekoil.musya.data.ApiClient
import com.thekoil.musya.data.FeedbackRequest
import com.thekoil.musya.data.PlaybackEventRequest
import com.thekoil.musya.data.Playlist
import com.thekoil.musya.data.Track
import com.thekoil.musya.player.PlayerService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import android.net.Uri

class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val api = ApiClient.api

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _playlistId = MutableStateFlow<String?>(null)
    val playlistId: StateFlow<String?> = _playlistId.asStateFlow()

    private val _playlistTitle = MutableStateFlow("")
    val playlistTitle: StateFlow<String> = _playlistTitle.asStateFlow()

    private val _showFullPlayer = MutableStateFlow(false)
    val showFullPlayer: StateFlow<Boolean> = _showFullPlayer.asStateFlow()

    private var exhausted = false
    private var progressJob: kotlinx.coroutines.Job? = null

    init {
        connectToService()
        loadPlaylists()
        startProgressTicker()
    }

    private fun connectToService() {
        val sessionToken = SessionToken(
            getApplication(),
            ComponentName(getApplication(), PlayerService::class.java)
        )
        val future = MediaController.Builder(getApplication(), sessionToken).buildAsync()
        controllerFuture = future

        future.addListener({
            try {
                val c = future.get()
                controller = c
                c.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _isPlaying.value = isPlaying
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        val id = mediaItem?.mediaId ?: return
                        val t = _queue.value.firstOrNull { it.id == id } ?: return
                        _currentTrack.value = t
                        _durationMs.value = t.durationMs
                        sendPlaybackEvent(t.id, "play", 0)
                    }

                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) {
                            _currentTrack.value?.let {
                                sendPlaybackEvent(it.id, "ended", it.durationMs)
                            }
                            loadNextBatch()
                        }
                    }
                })
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, MoreExecutors.directExecutor())
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (true) {
                val c = controller
                if (c != null) {
                    _positionMs.value = c.currentPosition.coerceAtLeast(0)
                    val d = c.duration
                    if (d > 0) _durationMs.value = d
                }
                delay(500)
            }
        }
    }

    fun loadPlaylists() {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            runCatching { api.playlists() }
                .onSuccess { _playlists.value = it }
                .onFailure { _error.value = it.message ?: "Ошибка загрузки" }
            _loading.value = false
        }
    }

    fun openPlaylist(id: String, title: String) {
        viewModelScope.launch {
            _playlistId.value = id
            _playlistTitle.value = title
            _loading.value = true
            _error.value = null
            exhausted = false
            runCatching { api.playlistTracks(id) }
                .onSuccess { first ->
                    _queue.value = first
                    if (first.isNotEmpty()) {
                        _currentTrack.value = first[0]
                        _durationMs.value = first[0].durationMs
                        setQueueInPlayer(first, autoPlay = false)
                    }
                }
                .onFailure { _error.value = it.message ?: "Ошибка загрузки" }
            _loading.value = false
        }
    }

    private fun setQueueInPlayer(tracks: List<Track>, autoPlay: Boolean) {
        val c = controller ?: return
        c.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0)
        c.prepare()
        if (autoPlay) c.play()
    }

    fun closePlaylist() {
        _playlistId.value = null
        _playlistTitle.value = ""
    }

    fun playTrack(index: Int) {
        if (index in _queue.value.indices) {
            controller?.seekTo(index, 0)
            controller?.play()
            _currentTrack.value = _queue.value[index]
        }
    }

    private fun loadNextBatch() {
        val id = _playlistId.value ?: return
        if (exhausted) return
        viewModelScope.launch {
            val next = runCatching { api.nextBatch(id) }.getOrDefault(emptyList())
            if (next.isEmpty()) {
                exhausted = true
                return@launch
            }
            _queue.value = _queue.value + next
            controller?.addMediaItems(next.map { it.toMediaItem() })
        }
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.seekToPreviousMediaItem() }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _positionMs.value = ms
    }

    fun setFeedback(trackId: String, value: String) {
        viewModelScope.launch {
            runCatching { api.feedback(trackId, FeedbackRequest(value)) }
        }
    }

    private fun sendPlaybackEvent(trackId: String, event: String, posMs: Long) {
        viewModelScope.launch {
            runCatching { api.playbackEvent(trackId, PlaybackEventRequest(event, posMs)) }
        }
    }

    fun openFullPlayer() { _showFullPlayer.value = true }
    fun closeFullPlayer() { _showFullPlayer.value = false }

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

    override fun onCleared() {
        progressJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onCleared()
    }
}