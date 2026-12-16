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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.thekoil.musya.data.ApiClient
import com.thekoil.musya.data.Playlist
import com.thekoil.musya.data.Track
import com.thekoil.musya.ui.*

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
                MusyaRoot(vm)
            }
        }
    }
}

@Composable
fun MusyaRoot(vm: PlayerViewModel) {
    val showFullPlayer by vm.showFullPlayer.collectAsState()
    val currentTrack by vm.currentTrack.collectAsState()
    val playlistId by vm.playlistId.collectAsState()

    BackHandler(enabled = showFullPlayer || playlistId != null) {
        if (showFullPlayer) vm.closeFullPlayer()
        else vm.closePlaylist()
    }

    if (showFullPlayer && currentTrack != null) {
        FullPlayerScreen(vm)
    } else {
        MainScreen(vm)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: PlayerViewModel) {
    var selectedTab by remember { mutableStateOf(0) }
    var showAllMixes by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }

    val playlists by vm.playlists.collectAsState()
    val covers by vm.playlistCovers.collectAsState()
    val loading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()
    val playlistId by vm.playlistId.collectAsState()
    val playlistTitle by vm.playlistTitle.collectAsState()
    val playlistTracks by vm.playlistTracks.collectAsState()
    val queue by vm.queue.collectAsState()
    val currentTrack by vm.currentTrack.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val positionMs by vm.positionMs.collectAsState()
    val durationMs by vm.durationMs.collectAsState()
    val feedback by vm.feedback.collectAsState()

    BackHandler(enabled = showAllMixes || showSearch) {
        if (showSearch) showSearch = false
        else showAllMixes = false
    }

    if (showSearch) {
        SearchScreen(
            vm = vm,
            onBack = { showSearch = false },
            onTrackClick = { track ->
                vm.playSimilarAsQueue(track)
                showSearch = false
            },
            onTrackLongClick = { track -> vm.playTrackNext(track) },
            onLike = { track -> vm.setFeedback(track.id, "like") },
            onDislike = { track -> vm.setFeedback(track.id, "dislike") },
            feedback = feedback
        )
        return
    }

    if (showAllMixes) {
        AllMixesScreen(
            playlists = playlists,
            covers = covers,
            onBack = { showAllMixes = false },
            onOpen = { pl ->
                showAllMixes = false
                vm.openPlaylist(pl.id, pl.title, autoPlay = false)
            },
            onPlay = { pl -> vm.openPlaylist(pl.id, pl.title, autoPlay = true) },
            onShuffle = { pl ->
                vm.openPlaylist(pl.id, pl.title, autoPlay = false)
                vm.playCurrentPlaylistShuffled()
            }
        )
        return
    }

    Scaffold(
        containerColor = BgBlack,
        bottomBar = {
            Column {
                currentTrack?.let { track ->
                    MiniPlayerBar(
                        track = track,
                        isPlaying = isPlaying,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        onPlayPause = { vm.togglePlay() },
                        onNext = { vm.next() },
                        onPrev = { vm.previous() },
                        onExpand = { vm.openFullPlayer() }
                    )
                }
                BottomNavBar(
                    selected = selectedTab,
                    onSelect = { tab ->
                        if (tab != selectedTab) {
                            vm.closePlaylist()
                            showAllMixes = false
                            showSearch = false
                        }
                        selectedTab = tab
                    }
                )
            }
        }
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            when {
                playlistId != null -> {
                    PlaylistTracksScreen(
                        title = playlistTitle,
                        queue = playlistTracks,
                        currentTrack = currentTrack,
                        onBack = { vm.closePlaylist() },
                        onTrackClick = { idx -> vm.playFromPlaylist(idx) },
                        onPlay = { vm.playCurrentPlaylist() },
                        onShuffle = { vm.playCurrentPlaylistShuffled() },
                        onTrackLongClick = { track -> vm.playTrackNext(track) },
                        onLike = { track -> vm.setFeedback(track.id, "like") },
                        onDislike = { track -> vm.setFeedback(track.id, "dislike") },
                        feedback = feedback
                    )
                }
                selectedTab == 0 -> {
                    HomeTab(
                        playlists = playlists,
                        covers = covers,
                        loading = loading,
                        error = error,
                        onPlaylistClick = { pl -> vm.openPlaylist(pl.id, pl.title, autoPlay = false) },
                        onOpenAllMixes = { showAllMixes = true },
                        onOpenSearch = { showSearch = true },
                        onPlayFromReplay = { track -> vm.playSimilarAsQueue(track) },
                        onTrackLongClick = { track -> vm.playTrackNext(track) },
                        onLike = { track -> vm.setFeedback(track.id, "like") },
                        onDislike = { track -> vm.setFeedback(track.id, "dislike") },
                        feedback = feedback,
                        onPlayPlaylist = { pl -> vm.openPlaylist(pl.id, pl.title, autoPlay = true) },
                        onShufflePlaylist = { pl ->
                            vm.openPlaylist(pl.id, pl.title, autoPlay = false)
                            vm.playCurrentPlaylistShuffled()
                        }
                    )
                }
                else -> {
                    LibraryTab(
                        playlists = playlists,
                        covers = covers,
                        queue = queue,
                        onOpen = { pl -> vm.openPlaylist(pl.id, pl.title, autoPlay = false) },
                        onTrackClick = { idx -> vm.playTrack(idx) },
                        onPlayPlaylist = { pl -> vm.openPlaylist(pl.id, pl.title, autoPlay = true) },
                        onShufflePlaylist = { pl ->
                            vm.openPlaylist(pl.id, pl.title, autoPlay = false)
                            vm.playCurrentPlaylistShuffled()
                        },
                        onTrackLongClick = { track -> vm.playTrackNext(track) },
                        onLike = { track -> vm.setFeedback(track.id, "like") },
                        onDislike = { track -> vm.setFeedback(track.id, "dislike") },
                        feedback = feedback
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------
// SEARCH
// ------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    vm: PlayerViewModel,
    onBack: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onTrackLongClick: (Track) -> Unit,
    onLike: (Track) -> Unit,
    onDislike: (Track) -> Unit,
    feedback: Map<String, String>
) {
    val query by vm.searchQuery.collectAsState()
    val results by vm.searchResults.collectAsState()
    val loading by vm.searchLoading.collectAsState()
    val error by vm.searchError.collectAsState()

    var bottomSheetTrack by remember { mutableStateOf<Track?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(BgBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                vm.clearSearch()
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад", tint = Color.White)
            }
            OutlinedTextField(
                value = query,
                onValueChange = { vm.setSearchQuery(it) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Поиск треков, артистов, альбомов", color = TextMuted) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = AccentRed,
                    unfocusedBorderColor = Color(0xFF333336),
                    cursorColor = AccentRed
                )
            )
        }

        when {
            loading && results.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentRed)
                }
            }
            error != null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error ?: "", color = Color.Red)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { vm.setSearchQuery(query) }) {
                            Text("Повторить")
                        }
                    }
                }
            }
            query.isBlank() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Введите запрос", color = TextMuted)
                }
            }
            results.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Ничего не найдено", color = TextMuted)
                }
            }
            else -> {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    itemsIndexed(results, key = { idx, t -> "search_${idx}_${t.id}" }) { _, t ->
                        TrackRow(
                            track = t,
                            isCurrent = false,
                            onLongClick = { bottomSheetTrack = t },
                            onClick = { onTrackClick(t) }
                        )
                        HorizontalDivider(color = Color(0xFF222224))
                    }
                }
            }
        }
    }

    bottomSheetTrack?.let { track ->
        TrackActionSheet(
            track = track,
            fb = feedback[track.id] ?: "none",
            onDismiss = { bottomSheetTrack = null },
            onLike = {
                onLike(track)
                bottomSheetTrack = null
            },
            onDislike = {
                onDislike(track)
                bottomSheetTrack = null
            },
            onPlayNext = {
                onTrackLongClick(track)
                bottomSheetTrack = null
            }
        )
    }
}

// ------------------------------------------------------------
// HOME
// ------------------------------------------------------------

@Composable
fun HomeTab(
    playlists: List<Playlist>,
    covers: Map<String, String>,
    loading: Boolean,
    error: String?,
    onPlaylistClick: (Playlist) -> Unit,
    onOpenAllMixes: () -> Unit,
    onOpenSearch: () -> Unit,
    onPlayFromReplay: (Track) -> Unit,
    onTrackLongClick: (Track) -> Unit,
    onLike: (Track) -> Unit,
    onDislike: (Track) -> Unit,
    feedback: Map<String, String>,
    onPlayPlaylist: (Playlist) -> Unit,
    onShufflePlaylist: (Playlist) -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Musya",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onOpenSearch) {
                    Icon(Icons.Default.Search, null, tint = Color.White)
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF145A3E)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("R", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Spacer(Modifier.height(16.dp))
            when {
                loading && playlists.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentRed)
                    }
                }
                error != null -> {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(error, color = Color.Red)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { }) { Text("Повторить") }
                    }
                }
                else -> {
                    val featured = playlists.take(6)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        featured.chunked(3).forEach { rowItems ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEachIndexed { idx, pl ->
                                    val isFirst = pl == featured.firstOrNull()
                                    FeaturedCard(
                                        playlist = pl,
                                        coverUrl = covers[pl.id],
                                        selected = isFirst,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onPlaylistClick(pl) },
                                        onPlay = { onPlayPlaylist(pl) },
                                        onShuffle = { onShufflePlaylist(pl) }
                                    )
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(22.dp))
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpenAllMixes),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Миксы для вас", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, null, tint = Color.White)
            }
            Spacer(Modifier.height(12.dp))
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(playlists, key = { "mix_${it.id}" }) { pl ->
                    MixCard(
                        playlist = pl,
                        coverUrl = covers[pl.id],
                        onClick = { onPlaylistClick(pl) },
                        onPlay = { onPlayPlaylist(pl) },
                        onShuffle = { onShufflePlaylist(pl) }
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(22.dp))
            Text("Рекомендации", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            ReplayMixPager(
                playlists = playlists,
                onTrackClick = { track -> onPlayFromReplay(track) },
                onTrackLongClick = { track -> onTrackLongClick(track) },
                onLike = { track -> onLike(track) },
                onDislike = { track -> onDislike(track) },
                feedback = feedback
            )
        }
    }
}

@Composable
fun ReplayMixPager(
    playlists: List<Playlist>,
    onTrackClick: (Track) -> Unit,
    onTrackLongClick: (Track) -> Unit,
    onLike: (Track) -> Unit,
    onDislike: (Track) -> Unit,
    feedback: Map<String, String>
) {
    val replay = playlists.firstOrNull { it.id == "replay-mix" }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var bottomSheetTrack by remember { mutableStateOf<Track?>(null) }

    LaunchedEffect(replay?.id) {
        if (replay != null) {
            tracks = runCatching {
                ApiClient.api.playlistTracks("replay-mix")
            }.getOrDefault(emptyList())
        }
    }

    val pageSize = 5
    val paged = tracks.take(15).chunked(pageSize)
    if (paged.isEmpty()) {
        Text("Нет треков", color = TextMuted)
        return
    }

    val pagerState = rememberPagerState(pageCount = { paged.size })
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxWidth()
    ) { page ->
        Column(Modifier.fillMaxWidth()) {
            paged[page].forEach { track ->
                TrackRow(
                    track = track,
                    isCurrent = false,
                    onLongClick = { bottomSheetTrack = track },
                    onClick = { onTrackClick(track) }
                )
                HorizontalDivider(color = Color(0xFF222224))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        repeat(paged.size) { idx ->
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(if (pagerState.currentPage == idx) 8.dp else 6.dp)
                    .clip(CircleShape)
                    .background(if (pagerState.currentPage == idx) Color.White else Color(0xFF444446))
            )
        }
    }

    bottomSheetTrack?.let { track ->
        TrackActionSheet(
            track = track,
            fb = feedback[track.id] ?: "none",
            onDismiss = { bottomSheetTrack = null },
            onLike = {
                onLike(track)
                bottomSheetTrack = null
            },
            onDislike = {
                onDislike(track)
                bottomSheetTrack = null
            },
            onPlayNext = {
                onTrackLongClick(track)
                bottomSheetTrack = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionSheet(
    track: Track,
    fb: String,
    onDismiss: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onPlayNext: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = track.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF2A2A2D))
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track.artist,
                        color = TextMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onLike,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.ThumbUp,
                        null,
                        tint = if (fb == "like") AccentRed else Color.White
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Лайк", color = Color.White)
                }
                OutlinedButton(
                    onClick = onDislike,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.ThumbDown,
                        null,
                        tint = if (fb == "dislike") AccentRed else Color.White
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Дизлайк", color = Color.White)
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onPlayNext,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AccentRed)
            ) {
                Icon(Icons.Default.PlaylistAdd, null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("ВКЛЮЧИТЬ СЛЕДУЮЩИМ", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun AllMixesScreen(
    playlists: List<Playlist>,
    covers: Map<String, String>,
    onBack: () -> Unit,
    onOpen: (Playlist) -> Unit,
    onPlay: (Playlist) -> Unit,
    onShuffle: (Playlist) -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(BgBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад", tint = Color.White)
            }
            Text(
                "Миксы для вас",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            items(playlists, key = { "allmix_${it.id}" }) { pl ->
                PlaylistRow(
                    pl = pl,
                    coverUrl = covers[pl.id],
                    onClick = { onOpen(pl) },
                    onPlay = { onPlay(pl) },
                    onShuffle = { onShuffle(pl) }
                )
                HorizontalDivider(color = Color(0xFF222224))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FeaturedCard(
    playlist: Playlist,
    coverUrl: String?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit
) {
    var sheetOpen by remember { mutableStateOf(false) }

    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceCard)
            .then(
                if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(14.dp))
                else Modifier
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = { sheetOpen = true }
            )
    ) {
        if (coverUrl != null) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(Color(0xFF4B2354), Color(0xFF1B2A4A)))
                )
            )
        }

        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))
            )
        )

        if (selected) {
            Box(
                Modifier.align(Alignment.TopStart).padding(8.dp)
                    .size(20.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .border(1.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White))
            }
        }

        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp)
        ) {
            Text(
                playlist.title,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                playlist.subtitle,
                color = TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (sheetOpen) {
        PlaylistActionSheet(
            playlist = playlist,
            coverUrl = coverUrl,
            onDismiss = { sheetOpen = false },
            onPlay = {
                sheetOpen = false
                onPlay()
            },
            onShuffle = {
                sheetOpen = false
                onShuffle()
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MixCard(
    playlist: Playlist,
    coverUrl: String?,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit
) {
    var sheetOpen by remember { mutableStateOf(false) }

    Column(
        Modifier.width(170.dp).combinedClickable(
            onClick = onClick,
            onLongClick = { sheetOpen = true }
        )
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp)).background(SurfaceCard)
        ) {
            if (coverUrl != null) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.linearGradient(listOf(Color(0xFF2C3E50), Color(0xFF4CA1AF)))
                    )
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            playlist.title,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            playlist.subtitle,
            color = TextMuted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }

    if (sheetOpen) {
        PlaylistActionSheet(
            playlist = playlist,
            coverUrl = coverUrl,
            onDismiss = { sheetOpen = false },
            onPlay = {
                sheetOpen = false
                onPlay()
            },
            onShuffle = {
                sheetOpen = false
                onShuffle()
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistActionSheet(
    playlist: Playlist,
    coverUrl: String?,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF2A2A2D))
                ) {
                    if (coverUrl != null) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        playlist.title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        playlist.subtitle,
                        color = TextMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onPlay,
                    modifier = Modifier.weight(1f).height(48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White)
                ) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "ВКЛЮЧИТЬ",
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onShuffle,
                    modifier = Modifier.weight(1f).height(48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.Shuffle, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "ПЕРЕМЕШАТЬ",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ------------------------------------------------------------
// LIBRARY
// ------------------------------------------------------------

@Composable
fun LibraryTab(
    playlists: List<Playlist>,
    covers: Map<String, String>,
    queue: List<Track>,
    onOpen: (Playlist) -> Unit,
    onTrackClick: (Int) -> Unit,
    onPlayPlaylist: (Playlist) -> Unit,
    onShufflePlaylist: (Playlist) -> Unit,
    onTrackLongClick: (Track) -> Unit,
    onLike: (Track) -> Unit,
    onDislike: (Track) -> Unit,
    feedback: Map<String, String>
) {
    var section by remember { mutableStateOf(0) }
    var bottomSheetTrack by remember { mutableStateOf<Track?>(null) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Библиотека", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = section == 0,
                onClick = { section = 0 },
                label = { Text("Плейлисты") }
            )
            FilterChip(
                selected = section == 1,
                onClick = { section = 1 },
                label = { Text("Очередь (${queue.size})") }
            )
        }

        Spacer(Modifier.height(12.dp))

        if (section == 0) {
            LazyColumn {
                items(playlists, key = { "lib_${it.id}" }) { pl ->
                    PlaylistRow(
                        pl = pl,
                        coverUrl = covers[pl.id],
                        onClick = { onOpen(pl) },
                        onPlay = { onPlayPlaylist(pl) },
                        onShuffle = { onShufflePlaylist(pl) }
                    )
                    HorizontalDivider(color = Color(0xFF222224))
                }
            }
        } else {
            if (queue.isEmpty()) {
                Text("Очередь пуста — откройте плейлист", color = TextMuted)
            } else {
                LazyColumn {
                    itemsIndexed(queue, key = { idx, t -> "q_${idx}_${t.id}" }) { idx, t ->
                        TrackRow(
                            track = t,
                            isCurrent = false,
                            onLongClick = { bottomSheetTrack = t },
                            onClick = { onTrackClick(idx) }
                        )
                        HorizontalDivider(color = Color(0xFF222224))
                    }
                }
            }
        }
    }

    bottomSheetTrack?.let { track ->
        TrackActionSheet(
            track = track,
            fb = feedback[track.id] ?: "none",
            onDismiss = { bottomSheetTrack = null },
            onLike = {
                onLike(track)
                bottomSheetTrack = null
            },
            onDislike = {
                onDislike(track)
                bottomSheetTrack = null
            },
            onPlayNext = {
                onTrackLongClick(track)
                bottomSheetTrack = null
            }
        )
    }
}

// ------------------------------------------------------------
// ЭКРАН ПЛЕЙЛИСТА
// ------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistTracksScreen(
    title: String,
    queue: List<Track>,
    currentTrack: Track?,
    onBack: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onTrackLongClick: (Track) -> Unit,
    onLike: (Track) -> Unit,
    onDislike: (Track) -> Unit,
    feedback: Map<String, String>
) {
    var bottomSheetTrack by remember { mutableStateOf<Track?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад", tint = Color.White)
            }
            Text(
                title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onPlay,
                modifier = Modifier.weight(1f).height(48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White)
            ) {
                Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "ВКЛЮЧИТЬ",
                    color = Color.Black,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
            OutlinedButton(
                onClick = onShuffle,
                modifier = Modifier.weight(1f).height(48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Icon(Icons.Default.Shuffle, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "ПЕРЕМЕШАТЬ",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(queue, key = { idx, t -> "pt_${idx}_${t.id}" }) { idx, t ->
                TrackRow(
                    track = t,
                    isCurrent = t.id == currentTrack?.id,
                    onLongClick = { bottomSheetTrack = t },
                    onClick = { onTrackClick(idx) }
                )
                HorizontalDivider(color = Color(0xFF222224))
            }
        }
    }

    bottomSheetTrack?.let { track ->
        TrackActionSheet(
            track = track,
            fb = feedback[track.id] ?: "none",
            onDismiss = { bottomSheetTrack = null },
            onLike = {
                onLike(track)
                bottomSheetTrack = null
            },
            onDislike = {
                onDislike(track)
                bottomSheetTrack = null
            },
            onPlayNext = {
                onTrackLongClick(track)
                bottomSheetTrack = null
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistRow(
    pl: Playlist,
    coverUrl: String?,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit
) {
    var sheetOpen by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClick = { sheetOpen = true }
        ).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF242426))
        ) {
            if (coverUrl != null) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(pl.title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(pl.subtitle, color = TextMuted, fontSize = 13.sp)
        }
    }

    if (sheetOpen) {
        PlaylistActionSheet(
            playlist = pl,
            coverUrl = coverUrl,
            onDismiss = { sheetOpen = false },
            onPlay = {
                sheetOpen = false
                onPlay()
            },
            onShuffle = {
                sheetOpen = false
                onShuffle()
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        ).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.artworkUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF242426))
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color = if (isCurrent) AccentRed else Color.White,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                track.artist,
                color = TextMuted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ------------------------------------------------------------
// MINI PLAYER + BOTTOM NAV
// ------------------------------------------------------------

@Composable
fun MiniPlayerBar(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onExpand: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().background(Color(0xFF161618)).clickable(onClick = onExpand)
    ) {
        LinearProgressIndicator(
            progress = {
                if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                else 0f
            },
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = Color.White,
            trackColor = Color(0xFF333336)
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF2A2A2D))
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    track.artist,
                    color = TextMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onPrev) {
                Icon(Icons.Default.SkipPrevious, null, tint = Color.White)
            }
            IconButton(onClick = onPlayPause) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Default.SkipNext, null, tint = Color.White)
            }
        }
    }
}

@Composable
fun BottomNavBar(selected: Int, onSelect: (Int) -> Unit) {
    NavigationBar(
        containerColor = Color(0xFF0A0A0B),
        tonalElevation = 0.dp
    ) {
        NavigationBarItem(
            selected = selected == 0,
            onClick = { onSelect(0) },
            icon = { Icon(Icons.Default.Home, null) },
            label = { Text("Главная") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color.White,
                selectedTextColor = Color.White,
                unselectedIconColor = TextMuted,
                unselectedTextColor = TextMuted,
                indicatorColor = Color.Transparent
            )
        )
        NavigationBarItem(
            selected = selected == 1,
            onClick = { onSelect(1) },
            icon = { Icon(Icons.Default.BookmarkBorder, null) },
            label = { Text("Библиотека") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color.White,
                selectedTextColor = Color.White,
                unselectedIconColor = TextMuted,
                unselectedTextColor = TextMuted,
                indicatorColor = Color.Transparent
            )
        )
    }
}

// ------------------------------------------------------------
// FULL PLAYER
// ------------------------------------------------------------

@Composable
fun FullPlayerScreen(vm: PlayerViewModel) {
    val track by vm.currentTrack.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val positionMs by vm.positionMs.collectAsState()
    val durationMs by vm.durationMs.collectAsState()
    val feedback by vm.feedback.collectAsState()
    val shuffle by vm.shuffle.collectAsState()
    val repeatMode by vm.repeatMode.collectAsState()
    val queue by vm.queue.collectAsState()
    val currentIndex by vm.currentIndex.collectAsState()

    val t = track ?: return
    val fb = feedback[t.id] ?: "none"

    var overlay by remember { mutableStateOf(0) }

    BackHandler(enabled = overlay != 0) {
        overlay = 0
    }

    when (overlay) {
        1 -> FullQueueOverlay(
            queue = queue,
            currentIndex = currentIndex,
            onBack = { overlay = 0 },
            onTrackClick = { idx ->
                vm.playTrack(idx)
                overlay = 0
            },
            onTrackLongClick = { track -> vm.playTrackNext(track) },
            onLike = { track -> vm.setFeedback(track.id, "like") },
            onDislike = { track -> vm.setFeedback(track.id, "dislike") },
            feedback = feedback
        )
        2 -> FullTextOverlay(
            track = t,
            onBack = { overlay = 0 }
        )
        3 -> FullSimilarOverlay(
            vm = vm,
            track = t,
            queue = queue,
            onBack = { overlay = 0 },
            onTrackClick = { idx ->
                vm.playTrack(idx)
                overlay = 0
            }
        )
        else -> PlayerMain(
            track = t,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            fb = fb,
            shuffle = shuffle,
            repeatMode = repeatMode,
            onClose = { vm.closeFullPlayer() },
            onPlayPause = { vm.togglePlay() },
            onNext = { vm.next() },
            onPrev = { vm.previous() },
            onSeek = { vm.seekTo(it) },
            onLike = { vm.setFeedback(t.id, "like") },
            onDislike = { vm.setFeedback(t.id, "dislike") },
            onShuffle = { vm.toggleShuffle() },
            onRepeat = { vm.cycleRepeat() },
            onNextTab = { overlay = 1 },
            onTextTab = { overlay = 2 },
            onSimilarTab = { overlay = 3 }
        )
    }
}

@Composable
private fun PlayerMain(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    fb: String,
    shuffle: Boolean,
    repeatMode: Int,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onNextTab: () -> Unit,
    onTextTab: () -> Unit,
    onSimilarTab: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(BgBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.KeyboardArrowDown, "Свернуть", tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { }) {
                Icon(Icons.Default.MoreVert, null, tint = Color.White)
            }
        }

        Spacer(Modifier.height(12.dp))

        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp))
                .background(SurfaceCard)
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(Modifier.height(20.dp))

        Text(
            track.title,
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            track.artist,
            color = TextMuted,
            fontSize = 17.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(16.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Row(
                Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceCard),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onLike, modifier = Modifier.size(56.dp)) {
                    Icon(
                        Icons.Default.ThumbUp,
                        "Нравится",
                        tint = if (fb == "like") AccentRed else Color.White
                    )
                }
                Box(Modifier.width(1.dp).height(20.dp).background(Color(0xFF333336)))
                IconButton(onClick = onDislike, modifier = Modifier.size(56.dp)) {
                    Icon(
                        Icons.Default.ThumbDown,
                        "Не нравится",
                        tint = if (fb == "dislike") AccentRed else Color.White
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Slider(
            value = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
            onValueChange = { frac ->
                if (durationMs > 0) onSeek((frac * durationMs).toLong())
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color(0xFF333336)
            )
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(formatTime(positionMs), color = TextMuted, fontSize = 12.sp)
            Text(formatTime(durationMs), color = TextMuted, fontSize = 12.sp)
        }

        Spacer(Modifier.height(10.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onShuffle) {
                Icon(
                    Icons.Default.Shuffle,
                    "Перемешать",
                    tint = if (shuffle) AccentRed else Color.White
                )
            }
            IconButton(onClick = onPrev, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.SkipPrevious, "Назад", tint = Color.White, modifier = Modifier.size(38.dp))
            }
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(Color.White)
                    .clickable { onPlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    "Играть",
                    tint = Color.Black,
                    modifier = Modifier.size(40.dp)
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.SkipNext, "Вперед", tint = Color.White, modifier = Modifier.size(38.dp))
            }
            IconButton(onClick = onRepeat) {
                val icon = when (repeatMode) {
                    Player.REPEAT_MODE_ONE -> Icons.Default.RepeatOne
                    else -> Icons.Default.Repeat
                }
                Icon(
                    icon,
                    "Повтор",
                    tint = if (repeatMode != Player.REPEAT_MODE_OFF) AccentRed else Color.White
                )
            }
        }

        Spacer(Modifier.weight(1f))

        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Text(
                "ДАЛЕЕ",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier
                    .clickable { onNextTab() }
                    .padding(vertical = 10.dp, horizontal = 12.dp)
            )
            Text(
                "ТЕКСТ",
                color = TextMuted,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                modifier = Modifier
                    .clickable { onTextTab() }
                    .padding(vertical = 10.dp, horizontal = 12.dp)
            )
            Text(
                "ПОХОЖИЕ",
                color = TextMuted,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                modifier = Modifier
                    .clickable { onSimilarTab() }
                    .padding(vertical = 10.dp, horizontal = 12.dp)
            )
        }
    }
}

// ------------------------------------------------------------
// FULLSCREEN OVERLAYS
// ------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullQueueOverlay(
    queue: List<Track>,
    currentIndex: Int,
    onBack: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onTrackLongClick: (Track) -> Unit,
    onLike: (Track) -> Unit,
    onDislike: (Track) -> Unit,
    feedback: Map<String, String>
) {
    var bottomSheetTrack by remember { mutableStateOf<Track?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(BgBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад", tint = Color.White)
            }
            Text("Очередь", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "${queue.size} треков",
                color = TextMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(end = 12.dp)
            )
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            itemsIndexed(queue, key = { idx, t -> "fq_${idx}_${t.id}" }) { idx, t ->
                TrackRow(
                    track = t,
                    isCurrent = idx == currentIndex,
                    onLongClick = { bottomSheetTrack = t },
                    onClick = { onTrackClick(idx) }
                )
                HorizontalDivider(color = Color(0xFF222224))
            }
        }
    }

    bottomSheetTrack?.let { track ->
        TrackActionSheet(
            track = track,
            fb = feedback[track.id] ?: "none",
            onDismiss = { bottomSheetTrack = null },
            onLike = {
                onLike(track)
                bottomSheetTrack = null
            },
            onDislike = {
                onDislike(track)
                bottomSheetTrack = null
            },
            onPlayNext = {
                onTrackLongClick(track)
                bottomSheetTrack = null
            }
        )
    }
}

@Composable
private fun FullTextOverlay(track: Track, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(BgBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад", tint = Color.White)
            }
            Column {
                Text(track.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(track.artist, color = TextMuted, fontSize = 13.sp)
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Текст песни недоступен", color = TextMuted, fontSize = 16.sp)
        }
    }
}

@Composable
private fun FullSimilarOverlay(
    vm: PlayerViewModel,
    track: Track,
    queue: List<Track>,
    onBack: () -> Unit,
    onTrackClick: (Int) -> Unit
) {
    val similar by vm.similar.collectAsState()
    val loading by vm.similarLoading.collectAsState()
    val error by vm.similarError.collectAsState()

    LaunchedEffect(track.id) {
        vm.loadSimilar(track.id)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(BgBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад", tint = Color.White)
            }
            Column {
                Text("Похожие", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("На основе «${track.title}»", color = TextMuted, fontSize = 13.sp)
            }
        }

        when {
            loading && similar.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentRed)
                }
            }
            error != null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error ?: "", color = Color.Red)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { vm.loadSimilar(track.id) }) {
                            Text("Повторить")
                        }
                    }
                }
            }
            similar.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Похожих треков пока нет", color = TextMuted)
                }
            }
            else -> {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    itemsIndexed(similar, key = { idx, t -> "sim_${idx}_${t.id}" }) { _, t ->
                        val realIdx = queue.indexOfFirst { it.id == t.id }
                        TrackRow(t, false) {
                            if (realIdx >= 0) onTrackClick(realIdx)
                            else vm.playSingleTrack(t)
                        }
                        HorizontalDivider(color = Color(0xFF222224))
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%d:%02d".format(min, sec)
}