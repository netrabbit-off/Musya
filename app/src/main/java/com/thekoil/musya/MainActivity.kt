package com.thekoil.musya

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.thekoil.musya.data.Playlist
import com.thekoil.musya.data.Track
import com.thekoil.musya.ui.MusyaTheme
import com.thekoil.musya.ui.PlayerViewModel

class MainActivity : ComponentActivity() {

    private val vm: PlayerViewModel by viewModels()

    private val notifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            MusyaTheme {
                MusyaScreen(vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusyaScreen(vm: PlayerViewModel) {
    val playlists by vm.playlists.collectAsState()
    val loading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()
    val playlistId by vm.playlistId.collectAsState()
    val playlistTitle by vm.playlistTitle.collectAsState()
    val queue by vm.queue.collectAsState()
    val currentTrack by vm.currentTrack.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val positionMs by vm.positionMs.collectAsState()
    val durationMs by vm.durationMs.collectAsState()
    val showFullPlayer by vm.showFullPlayer.collectAsState()

    BackHandler(enabled = playlistId != null || showFullPlayer) {
        if (showFullPlayer) vm.closeFullPlayer()
        else vm.closePlaylist()
    }

    if (showFullPlayer && currentTrack != null) {
        FullPlayer(
            track = currentTrack!!,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            onPlayPause = { vm.togglePlay() },
            onNext = { vm.next() },
            onPrev = { vm.previous() },
            onSeek = { vm.seekTo(it) },
            onClose = { vm.closeFullPlayer() },
            onLike = { vm.setFeedback(currentTrack!!.id, "like") }
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (playlistId == null) "Musya" else playlistTitle) },
                navigationIcon = {
                    if (playlistId != null) {
                        IconButton(onClick = { vm.closePlaylist() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        },
        bottomBar = {
            currentTrack?.let { track ->
                MiniPlayer(
                    track = track,
                    isPlaying = isPlaying,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    onPlayPause = { vm.togglePlay() },
                    onNext = { vm.next() },
                    onPrev = { vm.previous() },
                    onLike = { vm.setFeedback(track.id, "like") },
                    onExpand = { vm.openFullPlayer() }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                loading && playlists.isEmpty() && queue.isEmpty() -> {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
                error != null -> {
                    Column(
                        Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(error ?: "", color = Color.Red)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { vm.loadPlaylists() }) { Text("Повторить") }
                    }
                }
                playlistId == null -> {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(playlists, key = { it.id }) { pl ->
                            PlaylistRow(pl, onClick = { vm.openPlaylist(pl.id, pl.title) })
                            HorizontalDivider(color = Color(0xFF2A2A2A))
                        }
                    }
                }
                else -> {
                    LazyColumn(Modifier.fillMaxSize()) {
                        itemsIndexed(queue, key = { _, t -> t.id }) { index, t ->
                            TrackRow(
                                track = t,
                                isCurrent = t.id == currentTrack?.id,
                                onClick = { vm.playTrack(index) }
                            )
                            HorizontalDivider(color = Color(0xFF2A2A2A))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistRow(pl: Playlist, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.QueueMusic, null, tint = Color(0xFF1DB954))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(pl.title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(pl.subtitle, color = Color(0xFFB3B3B3), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TrackRow(track: Track, isCurrent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.artworkUrl,
            contentDescription = null,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF2A2A2A))
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color = if (isCurrent) Color(0xFF1DB954) else Color.White,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                track.artist,
                color = Color(0xFFB3B3B3),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (isCurrent) {
            Icon(Icons.Default.PlayArrow, null, tint = Color(0xFF1DB954))
        }
    }
}

@Composable
private fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onLike: () -> Unit,
    onExpand: () -> Unit
) {
    Surface(color = Color(0xFF1E1E1E), tonalElevation = 4.dp) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onExpand)) {
            LinearProgressIndicator(
                progress = {
                    if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat())
                        .coerceIn(0f, 1f)
                    else 0f
                },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = Color(0xFF1DB954),
                trackColor = Color(0xFF2A2A2A)
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = track.artworkUrl,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF2A2A2A))
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = Color(0xFFB3B3B3), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                IconButton(onClick = onPrev) { Icon(Icons.Default.SkipPrevious, null, tint = Color.White) }
                IconButton(onClick = onPlayPause) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        null, tint = Color.White
                    )
                }
                IconButton(onClick = onNext) { Icon(Icons.Default.SkipNext, null, tint = Color.White) }
                IconButton(onClick = onLike) { Icon(Icons.Default.Favorite, null, tint = Color(0xFF1DB954)) }
            }
        }
    }
}

@Composable
private fun FullPlayer(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    onLike: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(Color(0xFF121212)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.KeyboardArrowDown, null, tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            Text("Сейчас играет", color = Color.White, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(48.dp))
        }

        Spacer(Modifier.height(24.dp))

        AsyncImage(
            model = track.artworkUrl,
            contentDescription = null,
            modifier = Modifier.size(280.dp).clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF2A2A2A))
        )

        Spacer(Modifier.height(24.dp))

        Text(
            track.title,
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            track.artist,
            color = Color(0xFFB3B3B3),
            style = MaterialTheme.typography.bodyLarge
        )

        Spacer(Modifier.height(24.dp))

        Slider(
            value = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
            onValueChange = { frac ->
                if (durationMs > 0) onSeek((frac * durationMs).toLong())
            },
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFF1DB954),
                activeTrackColor = Color(0xFF1DB954),
                inactiveTrackColor = Color(0xFF2A2A2A)
            )
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(formatTime(positionMs), color = Color(0xFFB3B3B3), style = MaterialTheme.typography.bodySmall)
            Text(formatTime(durationMs), color = Color(0xFFB3B3B3), style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(16.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onLike) {
                Icon(Icons.Default.Favorite, null, tint = Color(0xFF1DB954))
            }
            IconButton(onClick = onPrev, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
            IconButton(
                onClick = onPlayPause,
                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(50))
                    .background(Color(0xFF1DB954))
            ) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    null, tint = Color.Black, modifier = Modifier.size(40.dp)
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.SkipNext, null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
            IconButton(onClick = { }) {
                Icon(Icons.Default.MoreVert, null, tint = Color.White)
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%d:%02d".format(min, sec)
}