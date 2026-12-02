package com.example.iptv

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

// ───────────────────────── Servis (arka plan, bildirim, kilit ekranı) ─────────────────────────

/** Media3 oturum servisi: arka planda çalma, medya bildirimi, kilit ekranı ve kulaklık tuşları. */
class MusicService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        session = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.let { it.player.release(); it.release() }
        session = null
        super.onDestroy()
    }
}

// ───────────────────────── Uygulama tarafı denetleyici ─────────────────────────

class QItem(val id: String, val title: String, val artist: String, val cover: String?)

object Music {
    private var controller: MediaController? = null
    private var building = false
    private val pending = ArrayList<(MediaController) -> Unit>()

    var currentId by mutableStateOf("")
    var title by mutableStateOf("")
    var artist by mutableStateOf("")
    var cover by mutableStateOf<String?>(null)
    var isPlaying by mutableStateOf(false)
    var hasMedia by mutableStateOf(false)
    var positionMs by mutableStateOf(0L)
    var durationMs by mutableStateOf(0L)
    var shuffle by mutableStateOf(false)
    var repeat by mutableStateOf(Player.REPEAT_MODE_OFF)
    var index by mutableStateOf(0)
    var queue by mutableStateOf<List<QItem>>(emptyList())

    /** Tam ekran oynatıcı ve sıra paneli açık mı */
    var expanded by mutableStateOf(false)
    var queueOpen by mutableStateOf(false)

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync(player)
    }

    private fun sync(p: Player) {
        hasMedia = p.mediaItemCount > 0
        isPlaying = p.isPlaying || (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING)
        val md = p.mediaMetadata
        title = md.title?.toString().orEmpty()
        artist = md.artist?.toString().orEmpty()
        cover = md.artworkUri?.toString()
        currentId = p.currentMediaItem?.mediaId.orEmpty()
        durationMs = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
        positionMs = p.currentPosition.coerceAtLeast(0L)
        shuffle = p.shuffleModeEnabled
        repeat = p.repeatMode
        index = p.currentMediaItemIndex
        queue = List(p.mediaItemCount) { i ->
            val m = p.getMediaItemAt(i)
            QItem(m.mediaId, m.mediaMetadata.title?.toString().orEmpty(), m.mediaMetadata.artist?.toString().orEmpty(), m.mediaMetadata.artworkUri?.toString())
        }
        if (!hasMedia) { expanded = false; queueOpen = false }
    }

    fun connect(ctx: Context, onReady: (MediaController) -> Unit = {}) {
        controller?.let { onReady(it); return }
        pending.add(onReady)
        if (building) return
        building = true
        val app = ctx.applicationContext
        val token = SessionToken(app, ComponentName(app, MusicService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        f.addListener({
            try {
                val c = f.get()
                controller = c
                c.addListener(listener)
                sync(c)
                pending.toList().forEach { it(c) }
            } catch (_: Exception) {
            }
            pending.clear()
            building = false
        }, ContextCompat.getMainExecutor(app))
    }

    fun play(ctx: Context, tracks: List<Track>, start: Int, urlOf: (String) -> String, shuffleOn: Boolean = false) {
        if (tracks.isEmpty()) return
        val items = tracks.map { t ->
            MediaItem.Builder()
                .setMediaId(t.id)
                .setUri(urlOf(t.id))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(t.title).setArtist(t.artist).setAlbumTitle(t.album)
                        .setArtworkUri(t.cover?.let { Uri.parse(it) })
                        .build()
                )
                .build()
        }
        connect(ctx) { c ->
            c.shuffleModeEnabled = shuffleOn
            c.setMediaItems(items, start.coerceIn(0, items.size - 1), 0L)
            c.prepare()
            c.play()
        }
    }

    fun tick() { controller?.let { positionMs = it.currentPosition.coerceAtLeast(0L); durationMs = it.duration.takeIf { d -> d != C.TIME_UNSET && d > 0 } ?: durationMs } }
    fun pause() { controller?.pause() }
    fun toggle() { controller?.let { if (it.isPlaying || it.playWhenReady) it.pause() else it.play() } }
    fun next() { controller?.seekToNext() }
    fun prev() { controller?.seekToPrevious() }
    fun seekTo(ms: Long) { controller?.seekTo(ms); positionMs = ms }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
    fun skipTo(i: Int) { controller?.let { it.seekToDefaultPosition(i); it.play() } }
    fun remove(i: Int) { controller?.removeMediaItem(i) }
}

/** Android 13+ için bildirim iznini ister (çalma yine başlar). */
@Composable
fun rememberMusicStarter(): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

private fun mmss(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

// ───────────────────────── Ortak parçalar ─────────────────────────

/** Albüm kapağından tam ekran buzlu arkaplan (küçük boyutta yüklenip büyütülür; Android 12+ bulanıklaştırır). */
@Composable
fun FrostedBackdrop(url: String?) {
    val ctx = LocalContext.current
    if (url.isNullOrBlank()) return
    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = coil.request.ImageRequest.Builder(ctx).data(url).size(160, 160).crossfade(true).build(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize().androidx_blur(),
            contentScale = ContentScale.Crop
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Black.copy(alpha = 0.72f), Color.Black.copy(alpha = 0.88f)))
            )
        )
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)))
    }
}

@Composable
private fun PrimaryPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimary)
        Spacer(Modifier.width(8.dp))
        Text(label, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun GlassPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(48.dp).glass(CircleShape).clickable(onClick = onClick).padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null)
        Spacer(Modifier.width(8.dp))
        Text(label, fontWeight = FontWeight.Bold)
    }
}

// ───────────────────────── Albüm sayfası ─────────────────────────

@Composable
fun AlbumDetail(vm: MainViewModel) {
    val album = vm.albumItem ?: return
    val api = vm.api ?: return
    val context = LocalContext.current
    BackHandler { vm.closeAlbum() }
    val perm = rememberMusicStarter()
    val tracks = vm.albumTracks

    ScreenSurface {
        FrostedBackdrop(album.icon)
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(Modifier.fillMaxSize()) {
                val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 72.dp
                val bottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp +
                    (if (Music.hasMedia) 76.dp else 0.dp)
                when {
                    vm.albumLoading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                    vm.albumError != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Text(vm.albumError!!, color = MaterialTheme.colorScheme.error)
                    }
                    tracks != null -> LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = topPad, bottom = bottomPad)
                    ) {
                        item {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                AsyncImage(
                                    model = album.icon, contentDescription = null,
                                    modifier = Modifier.size(240.dp).shadow(18.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                                        .background(Color.White.copy(alpha = 0.08f)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(album.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                album.overview?.let {
                                    Text(it, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                val totalMin = (tracks.sumOf { it.durationMs } / 60000L).toInt()
                                Text(
                                    if (tracks.size == 1) L.t("Single · {0} dk", "Single · {0} min", maxOf(totalMin, 1))
                                    else L.t("{0} parça · {1} dk", "{0} tracks · {1} min", tracks.size, totalMin),
                                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                Spacer(Modifier.height(16.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PrimaryPill(Icons.Filled.PlayArrow, L.t("Oynat", "Play")) {
                                        perm(); Music.play(context, tracks, 0, { api.audioUrl(it) })
                                    }
                                    GlassPill(Icons.Filled.Shuffle, L.t("Karıştır", "Shuffle")) {
                                        perm()
                                        Music.play(context, tracks, (0 until tracks.size).random(), { api.audioUrl(it) }, shuffleOn = true)
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
                            val current = Music.currentId == t.id
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White.copy(alpha = if (current) 0.16f else 0.08f))
                                    .border(0.8.dp, if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                    .clickable { perm(); Music.play(context, tracks, i, { api.audioUrl(it) }) }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
                                    if (current) Icon(Icons.Filled.GraphicEq, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                    else Text("${i + 1}", color = Color.White.copy(alpha = 0.6f))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        t.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                                        color = if (current) MaterialTheme.colorScheme.primary else Color.White
                                    )
                                    if (t.artist.isNotBlank() && t.artist != album.overview) {
                                        Text(t.artist, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Text(mmss(t.durationMs), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f))
                            }
                        }
                    }
                }

                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, L.t("Geri", "Back")) { vm.closeAlbum() }
                    Box(
                        Modifier.weight(1f).padding(horizontal = 10.dp).glass(CircleShape).padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    FavButton(vm.isFav(ContentType.MUSIC, album.id)) { vm.toggleFav(ContentType.MUSIC, album.id) }
                }
            }
        }
    }
}

// ───────────────────────── Mini oynatıcı (alt çubuk) ─────────────────────────

@Composable
fun MiniPlayer(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(62.dp).glass(CircleShape).clickable { Music.expanded = true }
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = Music.cover, contentDescription = null,
            modifier = Modifier.size(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(Music.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Music.artist, fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        GlassIconButton(
            if (Music.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            L.t("Oynat/Duraklat", "Play/Pause"), size = 42.dp, width = 60.dp
        ) { Music.toggle() }
        Spacer(Modifier.width(6.dp))
        GlassIconButton(Icons.Filled.SkipNext, L.t("Sonraki", "Next"), size = 42.dp, width = 54.dp) { Music.next() }
    }
}

// ───────────────────────── Tam ekran oynatıcı ─────────────────────────

@Composable
fun NowPlayingScreen() {
    BackHandler { if (Music.queueOpen) Music.queueOpen = false else Music.expanded = false }
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    LaunchedEffect(Unit) { while (true) { Music.tick(); delay(400) } }

    ScreenSurface {
        FrostedBackdrop(Music.cover)
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassIconButton(Icons.Filled.KeyboardArrowDown, L.t("Küçült", "Minimize")) { Music.expanded = false }
                        Text(
                            L.t("Çalıyor", "Now playing"), Modifier.weight(1f), textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f)
                        )
                        GlassIconButton(Icons.Filled.QueueMusic, L.t("Sıra", "Queue"), tint = if (Music.queueOpen) MaterialTheme.colorScheme.primary else Color.White) {
                            Music.queueOpen = !Music.queueOpen
                        }
                    }
                    if (landscape) {
                        Row(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(Modifier.fillMaxHeight().aspectRatio(1f).padding(vertical = 6.dp))
                            Spacer(Modifier.width(24.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) { PlayerControls() }
                        }
                    } else {
                        Spacer(Modifier.weight(0.6f))
                        Cover(Modifier.fillMaxWidth().aspectRatio(1f))
                        Spacer(Modifier.height(24.dp))
                        PlayerControls()
                        Spacer(Modifier.weight(0.8f))
                    }
                }

                AnimatedVisibility(
                    visible = Music.queueOpen,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) { QueuePanel() }
            }
        }
    }
}

@Composable
private fun Cover(modifier: Modifier) {
    AsyncImage(
        model = Music.cover, contentDescription = null,
        modifier = modifier.shadow(22.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f)),
        contentScale = ContentScale.Crop
    )
}

@Composable
private fun PlayerControls() {
    val primary = MaterialTheme.colorScheme.primary
    Text(Music.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(Music.artist, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(10.dp))

    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }
    val dur = Music.durationMs.coerceAtLeast(1L)
    val frac = if (dragging) dragValue else (Music.positionMs.toFloat() / dur).coerceIn(0f, 1f)
    Slider(
        value = frac,
        onValueChange = { dragging = true; dragValue = it },
        onValueChangeFinished = { Music.seekTo((dragValue * dur).toLong()); dragging = false },
        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = primary, inactiveTrackColor = Color.White.copy(alpha = 0.25f))
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Text(mmss(if (dragging) (dragValue * dur).toLong() else Music.positionMs), fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
        Spacer(Modifier.weight(1f))
        Text(mmss(Music.durationMs), fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
    }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(Icons.Filled.Shuffle, L.t("Karıştır", "Shuffle"), size = 46.dp, width = 60.dp, tint = if (Music.shuffle) primary else Color.White) { Music.toggleShuffle() }
        GlassIconButton(Icons.Filled.SkipPrevious, L.t("Önceki", "Previous"), size = 52.dp, width = 70.dp) { Music.prev() }
        // Büyük oynat/duraklat hapı (tema renginde dolu)
        Box(
            Modifier.size(width = 96.dp, height = 62.dp).clip(CircleShape).background(primary).clickable { Music.toggle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (Music.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                L.t("Oynat/Duraklat", "Play/Pause"), Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onPrimary
            )
        }
        GlassIconButton(Icons.Filled.SkipNext, L.t("Sonraki", "Next"), size = 52.dp, width = 70.dp) { Music.next() }
        GlassIconButton(
            if (Music.repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
            L.t("Tekrar", "Repeat"), size = 46.dp, width = 60.dp,
            tint = if (Music.repeat == Player.REPEAT_MODE_OFF) Color.White else primary
        ) { Music.cycleRepeat() }
    }
}

@Composable
private fun QueuePanel() {
    val state = rememberLazyListState()
    LaunchedEffect(Music.queue.size) { if (Music.queue.isNotEmpty()) state.scrollToItem(Music.index.coerceIn(0, Music.queue.size - 1)) }
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Box(Modifier.fillMaxWidth().fillMaxHeight(0.7f)) {
        Box(Modifier.fillMaxSize().clip(shape).background(Color.Black.copy(alpha = 0.55f)))
        Column(Modifier.fillMaxSize().clip(shape).border(0.8.dp, Color.White.copy(alpha = 0.18f), shape)) {
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(L.t("Sıradaki", "Up next"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                GlassIconButton(Icons.Filled.Close, L.t("Kapat", "Close"), size = 40.dp, width = 56.dp) { Music.queueOpen = false }
            }
            LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(Music.queue) { i, q ->
                    val current = i == Music.index
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = if (current) 0.16f else 0.06f))
                            .clickable { Music.skipTo(i) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = q.cover, contentDescription = null,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.1f)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                q.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                                color = if (current) MaterialTheme.colorScheme.primary else Color.White
                            )
                            Text(q.artist, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (current) Icon(Icons.Filled.GraphicEq, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        else Icon(Icons.Filled.Close, L.t("Sıradan çıkar", "Remove"), Modifier.size(20.dp).clickable { Music.remove(i) }, tint = Color.White.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}
