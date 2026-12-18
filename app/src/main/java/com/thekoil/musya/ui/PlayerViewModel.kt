package com.thekoil.musya.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.thekoil.musya.data.ApiClient
import com.thekoil.musya.data.FeedbackRequest
import com.thekoil.musya.data.PlaybackEventRequest
import com.thekoil.musya.data.Playlist
import com.thekoil.musya.data.Track
import com.thekoil.musya.player.PlayerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val api = ApiClient.api
    private val prefs = app.getSharedPreferences("musya_state", Context.MODE_PRIVATE)
    private val gson = Gson()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build()

    private val artworkCache = HashMap<String, ByteArray>()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private val _playlistCovers = MutableStateFlow<Map<String, String>>(emptyMap())
    val playlistCovers: StateFlow<Map<String, String>> = _playlistCovers.asStateFlow()

    private val _preloadedTracks = MutableStateFlow<Map<String, List<Track>>>(emptyMap())

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()

    private val _playlistTracks = MutableStateFlow<List<Track>>(emptyList())
    val playlistTracks: StateFlow<List<Track>> = _playlistTracks.asStateFlow()

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _currentIndex = MutableStateFlow(-1)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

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

    private val _feedback = MutableStateFlow<Map<String, String>>(emptyMap())
    val feedback: StateFlow<Map<String, String>> = _feedback.asStateFlow()

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _similar = MutableStateFlow<List<Track>>(emptyList())
    val similar: StateFlow<List<Track>> = _similar.asStateFlow()

    private val _similarLoading = MutableStateFlow(false)
    val similarLoading: StateFlow<Boolean> = _similarLoading.asStateFlow()

    private val _similarError = MutableStateFlow<String?>(null)
    val similarError: StateFlow<String?> = _similarError.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults: StateFlow<List<Track>> = _searchResults.asStateFlow()

    private val _searchLoading = MutableStateFlow(false)
    val searchLoading: StateFlow<Boolean> = _searchLoading.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    private var searchJob: kotlinx.coroutines.Job? = null

    private var exhausted = false
    private var loadingNext = false
    private var progressJob: kotlinx.coroutines.Job? = null

    private var pendingQueue: Triple<List<Track>, Int, Boolean>? = null
    private var restorePosition: Long = -1L
    private var mutatingQueue = false

    init {
        restoreState()
        connectToService()
        loadPlaylists()
        startProgressTicker()
    }

    // ------------------------------------------------------------
    // СОХРАНЕНИЕ / ВОССТАНОВЛЕНИЕ
    // ------------------------------------------------------------

    private fun saveState() {
        val editor = prefs.edit()
        editor.putString("queue", gson.toJson(_queue.value))
        editor.putInt("currentIndex", _currentIndex.value)
        editor.putString("currentTrack", gson.toJson(_currentTrack.value))
        editor.putLong("positionMs", _positionMs.value)
        editor.putString("playlistId", _playlistId.value)
        editor.putString("playlistTitle", _playlistTitle.value)
        editor.putString("playlistTracks", gson.toJson(_playlistTracks.value))
        editor.putString("feedback", gson.toJson(_feedback.value))
        editor.apply()
    }

    private fun restoreState() {
        val queueJson = prefs.getString("queue", null) ?: return
        val type = object : TypeToken<List<Track>>() {}.type
        val restoredQueue: List<Track> = runCatching {
            gson.fromJson<List<Track>>(queueJson, type)
        }.getOrNull() ?: emptyList()

        if (restoredQueue.isEmpty()) return

        val idx = prefs.getInt("currentIndex", 0).coerceIn(0, restoredQueue.lastIndex)

        val trackJson = prefs.getString("currentTrack", null)
        val restoredTrack: Track = if (trackJson != null) {
            runCatching { gson.fromJson(trackJson, Track::class.java) }
                .getOrNull() ?: restoredQueue[idx]
        } else {
            restoredQueue[idx]
        }

        _queue.value = restoredQueue
        _currentIndex.value = idx
        _currentTrack.value = restoredTrack
        _durationMs.value = restoredTrack.durationMs
        _positionMs.value = prefs.getLong("positionMs", 0L)
        _playlistId.value = prefs.getString("playlistId", null)
        _playlistTitle.value = prefs.getString("playlistTitle", "") ?: ""

        val playlistJson = prefs.getString("playlistTracks", null)
        if (playlistJson != null) {
            _playlistTracks.value = runCatching {
                gson.fromJson<List<Track>>(playlistJson, type)
            }.getOrNull() ?: emptyList()
        }

        val fbJson = prefs.getString("feedback", null)
        if (fbJson != null) {
            val fbType = object : TypeToken<Map<String, String>>() {}.type
            _feedback.value = runCatching {
                gson.fromJson<Map<String, String>>(fbJson, fbType)
            }.getOrNull() ?: emptyMap()
        }

        restorePosition = prefs.getLong("positionMs", 0L)
    }

    // ------------------------------------------------------------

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

                    override fun onPlaybackStateChanged(state: Int) {
                        _isBuffering.value = state == Player.STATE_BUFFERING

                        if (state == Player.STATE_ENDED) {
                            _currentTrack.value?.let {
                                sendPlaybackEvent(it.id, "ended", it.durationMs)
                            }
                            if (!exhausted && _playlistId.value != null) {
                                loadNextBatch(playAfterAppend = true)
                            }
                        }
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (mutatingQueue) return
                        val id = mediaItem?.mediaId ?: return
                        val idx = _queue.value.indexOfFirst { it.id == id }
                        if (idx < 0) return
                        val t = _queue.value[idx]
                        _currentIndex.value = idx
                        _currentTrack.value = t
                        _durationMs.value = t.durationMs
                        _similar.value = emptyList()
                        _similarError.value = null
                        sendPlaybackEvent(t.id, "play", 0)
                        maybePrefetchNext(idx)
                        saveState()
                    }

                    override fun onShuffleModeEnabledChanged(enabled: Boolean) {
                        _shuffle.value = enabled
                    }

                    override fun onRepeatModeChanged(mode: Int) {
                        _repeatMode.value = mode
                    }
                })

                pendingQueue?.let { (tracks, index, autoPlay) ->
                    pendingQueue = null
                    applyQueueToController(tracks, index, autoPlay)
                }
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
                if (c != null && c.mediaItemCount > 0) {
                    _positionMs.value = c.currentPosition.coerceAtLeast(0)
                    val d = c.duration
                    if (d > 0 && d != C_TIME_UNSET) {
                        _durationMs.value = d
                    }
                    prefs.edit().putLong("positionMs", _positionMs.value).apply()
                }
                delay(1000)
            }
        }
    }

    private val C_TIME_UNSET = -9223372036854775807L

    fun loadPlaylists() {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            runCatching { api.playlists() }
                .onSuccess { list ->
                    _playlists.value = sortPlaylists(list)
                    _loading.value = false
                    preloadPlaylistCovers(_playlists.value)
                }
                .onFailure {
                    _error.value = it.message ?: "Ошибка загрузки"
                    _loading.value = false
                }
        }
    }

    private fun sortPlaylists(list: List<Playlist>): List<Playlist> {
        return list
            .map { pl ->
                if (pl.subtitle.contains("акустическая", ignoreCase = true))
                    pl.copy(subtitle = "Персональная подборка")
                else pl
            }
            .sortedWith(compareBy({ playlistSortKey(it.id) }, { it.id }))
    }

    private fun playlistSortKey(id: String): Int {
        return when {
            id == "liked" -> 0
            id == "replay-mix" -> 1
            id == "discover-mix" -> 2
            else -> {
                val digits = id.filter { it.isDigit() }
                if (digits.isNotEmpty()) digits.toIntOrNull()?.plus(3) ?: Int.MAX_VALUE
                else Int.MAX_VALUE
            }
        }
    }

    private fun preloadPlaylistCovers(list: List<Playlist>) {
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) {
                list.map { pl ->
                    async {
                        val tracks = runCatching { api.playlistTracks(pl.id) }
                            .getOrDefault(emptyList())
                        pl.id to tracks
                    }
                }.awaitAll()
            }

            val covers = _playlistCovers.value.toMutableMap()
            val preloaded = _preloadedTracks.value.toMutableMap()
            results.forEach { (id, tracks) ->
                if (tracks.isNotEmpty()) {
                    tracks.firstOrNull()?.artworkUrl?.let { covers[id] = it }
                    preloaded[id] = tracks
                }
            }
            _playlistCovers.value = covers
            _preloadedTracks.value = preloaded
        }
    }

    fun openPlaylist(id: String, title: String, autoPlay: Boolean = false) {
        viewModelScope.launch {
            _playlistId.value = id
            _playlistTitle.value = title
            _error.value = null
            exhausted = false
            loadingNext = false

            val cached = _preloadedTracks.value[id]
            val tracks = if (cached != null && cached.isNotEmpty()) {
                cached
            } else {
                _loading.value = true
                val loaded = runCatching { api.playlistTracks(id) }
                    .onFailure { _error.value = it.message ?: "Ошибка загрузки" }
                    .getOrDefault(emptyList())
                _loading.value = false
                loaded
            }

            _playlistTracks.value = tracks
            saveState()

            if (autoPlay && tracks.isNotEmpty()) {
                startPlaylist(tracks, shuffle = false)
            }
        }
    }

    fun openPlaylistAndPlay(playlistId: String, title: String, startIndex: Int) {
        viewModelScope.launch {
            _playlistId.value = playlistId
            _playlistTitle.value = title
            _error.value = null
            exhausted = false
            loadingNext = false

            val cached = _preloadedTracks.value[playlistId]
            val tracks = if (cached != null && cached.isNotEmpty()) {
                cached
            } else {
                _loading.value = true
                val loaded = runCatching { api.playlistTracks(playlistId) }
                    .onFailure { _error.value = it.message ?: "Ошибка загрузки" }
                    .getOrDefault(emptyList())
                _loading.value = false
                loaded
            }

            if (tracks.isEmpty()) return@launch

            _playlistTracks.value = tracks
            val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
            startPlaylist(tracks, shuffle = false, startIndex = safeIndex)
        }
    }

    fun playSimilarAsQueue(track: Track) {
        viewModelScope.launch {
            _error.value = null
            _loading.value = true
            val similarList = runCatching { api.similarTracks(track.id) }
                .getOrDefault(emptyList())
            _loading.value = false

            val seen = HashSet<String>()
            seen.add(track.id)
            val queueList = mutableListOf(track)
            similarList.forEach { t ->
                if (seen.add(t.id)) queueList.add(t)
            }

            _queue.value = queueList
            _currentIndex.value = 0
            _currentTrack.value = track
            _durationMs.value = track.durationMs
            _similar.value = similarList
            _similarError.value = null

            _playlistId.value = null
            _playlistTitle.value = ""
            exhausted = true
            saveState()

            if (controller != null) {
                applyQueueToController(queueList, 0, autoPlay = true)
            } else {
                pendingQueue = Triple(queueList, 0, true)
            }
        }
    }

    fun playCurrentPlaylist() {
        val tracks = _playlistTracks.value
        if (tracks.isEmpty()) return
        startPlaylist(tracks, shuffle = false)
    }

    fun playCurrentPlaylistShuffled() {
        val tracks = _playlistTracks.value
        if (tracks.isEmpty()) return
        startPlaylist(tracks, shuffle = true)
    }

    private fun startPlaylist(tracks: List<Track>, shuffle: Boolean, startIndex: Int = 0) {
        val playOrder = if (shuffle) tracks.shuffled() else tracks
        _queue.value = playOrder

        val safeIndex = if (shuffle) 0 else startIndex.coerceIn(0, playOrder.lastIndex)
        _currentIndex.value = safeIndex
        _currentTrack.value = playOrder[safeIndex]
        _durationMs.value = playOrder[safeIndex].durationMs
        _similar.value = emptyList()
        restorePosition = -1L
        saveState()

        if (controller != null) {
            applyQueueToController(playOrder, safeIndex, autoPlay = true)
        } else {
            pendingQueue = Triple(playOrder, safeIndex, true)
        }
    }

    fun playTrackNext(track: Track) {
        val c = controller

        if (c == null) {
            val updated = _queue.value.toMutableList()
            val insertIdx = (_currentIndex.value + 1).coerceIn(0, updated.size)
            updated.add(insertIdx, track)
            _queue.value = updated
            if (updated.size == 1) {
                _currentTrack.value = track
                _currentIndex.value = 0
            }
            pendingQueue = Triple(updated, _currentIndex.value.coerceAtLeast(0), false)
            saveState()
            return
        }

        val currentIdx = c.currentMediaItemIndex.coerceAtLeast(0)
        val existingIdx = (0 until c.mediaItemCount)
            .firstOrNull { i -> c.getMediaItemAt(i).mediaId == track.id } ?: -1

        mutatingQueue = true
        try {
            when {
                existingIdx == currentIdx || existingIdx == currentIdx + 1 -> {
                    val insertAt = (currentIdx + 1).coerceIn(0, c.mediaItemCount)
                    c.addMediaItem(insertAt, track.toMediaItem())
                }
                existingIdx >= 0 -> {
                    c.removeMediaItem(existingIdx)
                    val insertAt = (c.currentMediaItemIndex + 1).coerceIn(0, c.mediaItemCount)
                    c.addMediaItem(insertAt, track.toMediaItem())
                }
                else -> {
                    val insertAt = (c.currentMediaItemIndex + 1).coerceIn(0, c.mediaItemCount)
                    c.addMediaItem(insertAt, track.toMediaItem())
                }
            }
            syncQueueFromController()
        } finally {
            mutatingQueue = false
        }
        saveState()
    }

    private fun syncQueueFromController() {
        val c = controller ?: return
        val count = c.mediaItemCount
        if (count == 0) return

        val items = ArrayList<Track>(count)
        for (i in 0 until count) {
            val id = c.getMediaItemAt(i).mediaId
            val t = _queue.value.firstOrNull { it.id == id }
                ?: _playlistTracks.value.firstOrNull { it.id == id }
                ?: _searchResults.value.firstOrNull { it.id == id }
                ?: _similar.value.firstOrNull { it.id == id }
                ?: _preloadedTracks.value.values.firstOrNull { list ->
                    list.firstOrNull { it.id == id } != null
                }?.firstOrNull { it.id == id }
            if (t != null) items.add(t)
        }

        if (items.isEmpty()) return

        _queue.value = items

        val currentMediaId = c.currentMediaItem?.mediaId
        val idx = items.indexOfFirst { it.id == currentMediaId }
        if (idx >= 0) {
            _currentIndex.value = idx
            _currentTrack.value = items[idx]
            _durationMs.value = items[idx].durationMs
        }
    }

    private fun applyQueueToController(tracks: List<Track>, startIndex: Int, autoPlay: Boolean) {
        val c = controller ?: return
        c.setMediaItems(tracks.map { it.toMediaItem() }, startIndex, 0)
        c.prepare()
        if (restorePosition > 0 && autoPlay) {
            c.seekTo(restorePosition)
            restorePosition = -1L
        }
        if (autoPlay) c.play()
    }

    fun closePlaylist() {
        _playlistId.value = null
        _playlistTitle.value = ""
        _playlistTracks.value = emptyList()
        saveState()
    }

    fun playTrack(index: Int) {
        val tracks = _queue.value
        if (index !in tracks.indices) return
        _currentIndex.value = index
        _currentTrack.value = tracks[index]
        _durationMs.value = tracks[index].durationMs
        _similar.value = emptyList()
        saveState()

        val c = controller
        if (c != null) {
            c.seekTo(index, 0)
            c.play()
        } else {
            pendingQueue = Triple(tracks, index, true)
        }
    }

    fun playFromPlaylist(index: Int) {
        val playlist = _playlistTracks.value
        if (index !in playlist.indices) return
        val track = playlist[index]

        val queueIdx = _queue.value.indexOfFirst { it.id == track.id }
        if (queueIdx >= 0 && _queue.value.size == playlist.size) {
            _currentIndex.value = queueIdx
            _currentTrack.value = track
            _durationMs.value = track.durationMs
            _similar.value = emptyList()
            saveState()
            val c = controller
            if (c != null) {
                c.seekTo(queueIdx, 0)
                c.play()
            }
            return
        }

        startPlaylist(playlist, shuffle = false, startIndex = index)
    }

    fun playSingleTrack(track: Track) {
        _queue.value = listOf(track)
        _currentIndex.value = 0
        _currentTrack.value = track
        _durationMs.value = track.durationMs
        _similar.value = emptyList()
        saveState()

        val c = controller
        if (c != null) {
            c.setMediaItems(listOf(track.toMediaItem()), 0, 0)
            c.prepare()
            c.play()
        } else {
            pendingQueue = Triple(listOf(track), 0, true)
        }
    }

    private fun maybePrefetchNext(currentIdx: Int) {
        if (_playlistId.value == null) return
        if (_queue.value.size - currentIdx <= 3 && !exhausted && !loadingNext) {
            loadNextBatch(playAfterAppend = false)
        }
    }

    private fun loadNextBatch(playAfterAppend: Boolean) {
        val id = _playlistId.value ?: return
        if (exhausted || loadingNext) return
        loadingNext = true

        viewModelScope.launch {
            val next = runCatching { api.nextBatch(id) }.getOrDefault(emptyList())
            loadingNext = false
            if (next.isEmpty()) {
                exhausted = true
                return@launch
            }
            _queue.value = _queue.value + next
            _playlistTracks.value = _playlistTracks.value + next
            saveState()
            val c = controller
            if (c != null) {
                c.addMediaItems(next.map { it.toMediaItem() })
                if (playAfterAppend && c.playbackState == Player.STATE_ENDED) {
                    c.seekTo(c.currentMediaItemIndex.coerceAtMost(_queue.value.size - 1), 0)
                    c.play()
                }
            }
        }
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
            _currentTrack.value?.let { sendPlaybackEvent(it.id, "pause", c.currentPosition) }
        } else {
            if (c.mediaItemCount == 0 && _queue.value.isNotEmpty()) {
                applyQueueToController(_queue.value, _currentIndex.value.coerceAtLeast(0), autoPlay = true)
            } else {
                if (restorePosition > 0) {
                    c.seekTo(restorePosition)
                    restorePosition = -1L
                }
                c.play()
            }
        }
    }

    fun next() {
        val c = controller ?: return
        _currentTrack.value?.let { sendPlaybackEvent(it.id, "skip", c.currentPosition) }
        c.seekToNextMediaItem()
        c.play()
    }

    fun previous() {
        val c = controller ?: return
        c.seekToPreviousMediaItem()
        c.play()
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _positionMs.value = ms
        prefs.edit().putLong("positionMs", ms).apply()
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun setFeedback(trackId: String, value: String) {
        val current = _feedback.value[trackId]
        val newValue = if (current == value) "none" else value
        val updated = _feedback.value.toMutableMap()
        if (newValue == "none") updated.remove(trackId) else updated[trackId] = newValue
        _feedback.value = updated
        saveState()

        viewModelScope.launch {
            runCatching { api.feedback(trackId, FeedbackRequest(newValue)) }
        }
    }

    private fun sendPlaybackEvent(trackId: String, event: String, posMs: Long) {
        viewModelScope.launch {
            runCatching { api.playbackEvent(trackId, PlaybackEventRequest(event, posMs)) }
        }
    }

    fun loadSimilar(trackId: String) {
        viewModelScope.launch {
            _similarLoading.value = true
            _similarError.value = null
            runCatching { api.similarTracks(trackId) }
                .onSuccess { _similar.value = it }
                .onFailure { _similarError.value = it.message ?: "Ошибка загрузки похожих" }
            _similarLoading.value = false
        }
    }

    // ------------------------------------------------------------
    // ПОИСК
    // ------------------------------------------------------------

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
        searchJob?.cancel()

        if (query.isBlank()) {
            _searchResults.value = emptyList()
            _searchError.value = null
            _searchLoading.value = false
            return
        }

        searchJob = viewModelScope.launch {
            delay(300)
            _searchLoading.value = true
            _searchError.value = null
            runCatching { api.searchTracks(query.trim()) }
                .onSuccess { _searchResults.value = it }
                .onFailure { _searchError.value = it.message ?: "Ошибка поиска" }
            _searchLoading.value = false
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _searchQuery.value = ""
        _searchResults.value = emptyList()
        _searchError.value = null
        _searchLoading.value = false
    }

    fun openFullPlayer() { _showFullPlayer.value = true }
    fun closeFullPlayer() { _showFullPlayer.value = false }

    // ------------------------------------------------------------
    // ОБЛОЖКИ ЧЕРЕЗ content:// (FileProvider)
    // ------------------------------------------------------------

    private fun loadArtworkBytes(url: String?): ByteArray? {
        if (url.isNullOrBlank()) return null
        artworkCache[url]?.let { return it }
        return runCatching {
            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val bytes = response.body?.bytes() ?: return null
                artworkCache[url] = bytes
                bytes
            }
        }.getOrNull()
    }

    private fun artworkContentUri(trackId: String, bytes: ByteArray): Uri? {
        return runCatching {
            val dir = File(getApplication<Application>().cacheDir, "artwork")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "$trackId.img")
            if (!file.exists() || file.length() != bytes.size.toLong()) {
                file.writeBytes(bytes)
            }
            FileProvider.getUriForFile(
                getApplication(),
                "${getApplication<Application>().packageName}.fileprovider",
                file
            )
        }.getOrNull()
    }

    private fun Track.toMediaItem(): MediaItem {
        val artBytes = loadArtworkBytes(artworkUrl)
        val contentUri = if (artBytes != null) artworkContentUri(id, artBytes) else null
        val fallbackUri = artworkUrl?.let { Uri.parse(it) }

        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .apply {
                if (contentUri != null) {
                    setArtworkUri(contentUri)
                } else if (fallbackUri != null) {
                    setArtworkUri(fallbackUri)
                }
                if (artBytes != null) {
                    setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
            .build()

        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(streamUrl)
            .setMediaMetadata(metadata)
            .build()
    }

    override fun onCleared() {
        progressJob?.cancel()
        searchJob?.cancel()
        saveState()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onCleared()
    }
}