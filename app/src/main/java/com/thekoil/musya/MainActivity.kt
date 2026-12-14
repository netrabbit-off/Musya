package com.thekoil.musya

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import com.google.common.util.concurrent.MoreExecutors
import com.thekoil.musya.data.*
import com.thekoil.musya.playback.MusyaPlaybackService
import kotlinx.coroutines.launch

private val Bg = Color(0xFF101114)
private val SurfaceColor = Color(0xFF1B1D22)
private val Accent = Color(0xFF9B8CFF)
private val Muted = Color(0xFF9A9BA3)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MusyaApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusyaApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var playlists by remember { mutableStateOf<List<PlaylistDto>>(emptyList()) }
    var currentPlaylist by remember { mutableStateOf<PlaylistDto?>(null) }
    var tracks by remember { mutableStateOf<List<TrackDto>>(emptyList()) }
    var currentTrack by remember { mutableStateOf<TrackDto?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var liked by remember { mutableStateOf(false) }
    var disliked by remember { mutableStateOf(false) }
    var fullPlayer by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* MediaSessionService still manages playback; permission enables drawer notifications. */ }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    DisposableEffect(Unit) {
        val token = SessionToken(context, ComponentName(context, MusyaPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({ controller = future.get() }, MoreExecutors.directExecutor())
        onDispose {
            controller?.release()
            MediaController.releaseFuture(future)
        }
    }

    DisposableEffect(controller) {
        val c = controller
        if (c == null) return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                currentTrack = c.currentMediaItem?.toTrackDtoForUi()
            }
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                duration = c.duration.coerceAtLeast(0L)
                currentTrack = c.currentMediaItem?.toTrackDtoForUi()
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) { position = newPosition.positionMs }
        }
        c.addListener(listener)
        currentTrack = c.currentMediaItem?.toTrackDtoForUi()
        isPlaying = c.isPlaying
        onDispose { c.removeListener(listener) }
    }

    LaunchedEffect(controller, isPlaying) {
        while (controller != null) {
            controller?.let {
                position = it.currentPosition.coerceAtLeast(0L)
                duration = it.duration.coerceAtLeast(0L)
                currentTrack = it.currentMediaItem?.toTrackDtoForUi() ?: currentTrack
            }
            kotlinx.coroutines.delay(500)
        }
    }

    LaunchedEffect(Unit) {
        loading = true
        try {
            playlists = ApiClient.api.getPlaylists()
            error = null
        } catch (e: Exception) {
            error = "Не удалось загрузить каталог. Проверь API_BASE_URL и доступность сервера."
        } finally { loading = false }
    }

    fun playQueue(list: List<TrackDto>, index: Int) {
        tracks = list
        val c = controller ?: return
        c.setMediaItems(
            list.map { it.toMediaItemForUi() },
            index.coerceIn(list.indices),
            0L
        )
        c.prepare()
        c.play()
        currentTrack = list.getOrNull(index)
        fullPlayer = true
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Bg, surface = SurfaceColor, primary = Accent,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                if (currentTrack != null) MiniPlayer(
                    track = currentTrack!!,
                    playing = isPlaying,
                    onOpen = { fullPlayer = true },
                    onPlay = { if (isPlaying) controller?.pause() else controller?.play() }
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (currentPlaylist == null) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            Text("ТВОЯ МУЗЫКА", color = Muted, fontSize = 12.sp, letterSpacing = 2.sp)
                            Text("Musya", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        }
                        item { Text("Твои миксы", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold) }
                        if (loading) item { CircularProgressIndicator(color = Accent) }
                        if (error != null) item { Text(error!!, color = Color(0xFFFF8A8A), fontSize = 13.sp) }
                        items(playlists, key = { it.id }) { p ->
                            PlaylistCard(p) {
                                currentPlaylist = p
                                scope.launch {
                                    loading = true
                                    try {
                                        val result = ApiClient.api.getPlaylistTracks(p.id)
                                        tracks = result
                                    } catch (_: Exception) {
                                        error = "Не удалось загрузить треки плейлиста."
                                    } finally { loading = false }
                                }
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { currentPlaylist = null }) {
                                Icon(Icons.Default.ArrowBack, "Назад", tint = Color.White)
                            }
                            Text(currentPlaylist!!.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { if (tracks.isNotEmpty()) playQueue(tracks, 0) }) {
                                Icon(Icons.Default.PlayArrow, "Слушать всё", tint = Accent)
                            }
                        }
                        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
                        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp)) {
                            items(tracks, key = { it.id }) { track ->
                                TrackRow(track) { playQueue(tracks, tracks.indexOf(track)) }
                            }
                        }
                    }
                }
            }
        }

        if (fullPlayer && currentTrack != null) {
            FullPlayer(
                track = currentTrack!!, playing = isPlaying,
                liked = liked, disliked = disliked,
                position = position, duration = duration, buffering = isBuffering,
                onClose = { fullPlayer = false },
                onPlay = { if (isPlaying) controller?.pause() else controller?.play() },
                onLike = {
                    liked = !liked; disliked = false
                    scope.launch { runCatching { ApiClient.api.sendFeedback(currentTrack!!.id, FeedbackRequest(if (liked) "like" else "none")) } }
                },
                onDislike = {
                    disliked = !disliked; liked = false
                    scope.launch { runCatching { ApiClient.api.sendFeedback(currentTrack!!.id, FeedbackRequest(if (disliked) "dislike" else "none")) } }
                },
                onSeek = { controller?.seekTo(it) },
                onNext = { controller?.seekToNextMediaItem() },
                onPrevious = { controller?.seekToPreviousMediaItem() }
            )
        }
    }
}

@Composable
fun PlaylistCard(p: PlaylistDto, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF343047)).clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(p.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(p.subtitle, color = Color.White.copy(alpha = .75f), fontSize = 13.sp)
        }
        AsyncImage(model = p.artworkUrl, contentDescription = null, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
        if (p.artworkUrl.isNullOrBlank()) Icon(Icons.Default.GraphicEq, null, tint = Color.White, modifier = Modifier.size(42.dp))
    }
}

@Composable
fun TrackRow(track: TrackDto, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(track.artworkUrl, Modifier.size(52.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.MoreHoriz, null, tint = Muted)
    }
}

@Composable
fun Artwork(url: String?, modifier: Modifier = Modifier) {
    if (!url.isNullOrBlank()) {
        AsyncImage(model = url, contentDescription = "Обложка", modifier = modifier.clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
    } else {
        Box(modifier.clip(RoundedCornerShape(12.dp)).background(SurfaceColor), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.MusicNote, null, tint = Muted)
        }
    }
}

@Composable
fun MiniPlayer(track: TrackDto, playing: Boolean, onOpen: () -> Unit, onPlay: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp)).background(Color(0xFF282A31))
            .clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(track.artworkUrl, Modifier.size(44.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onPlay) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White)
        }
    }
}

@Composable
fun FullPlayer(
    track: TrackDto, playing: Boolean, liked: Boolean, disliked: Boolean,
    position: Long, duration: Long, buffering: Boolean,
    onClose: () -> Unit, onPlay: () -> Unit, onLike: () -> Unit,
    onDislike: () -> Unit, onSeek: (Long) -> Unit, onNext: () -> Unit, onPrevious: () -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, "Свернуть", tint = Color.White) }
                Spacer(Modifier.weight(1f))
                Text("СЕЙЧАС ИГРАЕТ", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Default.MoreVert, "Меню", tint = Color.White) }
            }
            Spacer(Modifier.weight(1f))
            Artwork(track.artworkUrl, Modifier.fillMaxWidth().aspectRatio(1f))
            Spacer(Modifier.height(24.dp))
            Text(track.title, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Muted, fontSize = 15.sp)
            Spacer(Modifier.height(18.dp))
            Slider(
                value = if (duration > 0) position.coerceIn(0, duration).toFloat() else 0f,
                onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..(duration.coerceAtLeast(1L).toFloat()),
                colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(position), color = Muted, fontSize = 11.sp)
                Text(if (buffering) "Загрузка…" else formatTime(duration), color = Muted, fontSize = 11.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = onDislike) { Icon(Icons.Default.ThumbDown, null, tint = if (disliked) Accent else Muted) }
                IconButton(onClick = onLike) { Icon(Icons.Default.Favorite, null, tint = if (liked) Accent else Muted) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrevious) { Icon(Icons.Default.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(42.dp)) }
                FilledIconButton(onClick = onPlay, modifier = Modifier.size(68.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Accent)) {
                    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = onNext) { Icon(Icons.Default.SkipNext, null, tint = Color.White, modifier = Modifier.size(42.dp)) }
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

private fun formatTime(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0L) / 1000)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

private fun TrackDto.toMediaItemForUi(): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(title).setArtist(artist).setAlbumTitle(album)
        .setArtworkUri(artworkUrl?.takeIf { it.isNotBlank() }?.let(android.net.Uri::parse))
        .build()
    return MediaItem.Builder().setMediaId(id).setUri(streamUrl).setMediaMetadata(metadata).build()
}

private fun MediaItem.toTrackDtoForUi(): TrackDto = TrackDto(
    id = mediaId,
    title = mediaMetadata.title?.toString() ?: "Unknown",
    artist = mediaMetadata.artist?.toString() ?: "Unknown artist",
    album = mediaMetadata.albumTitle?.toString() ?: "",
    durationMs = 0L,
    streamUrl = localConfiguration?.uri?.toString() ?: "",
    artworkUrl = mediaMetadata.artworkUri?.toString()
)
