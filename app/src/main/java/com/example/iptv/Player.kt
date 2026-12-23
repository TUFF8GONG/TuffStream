package com.example.iptv

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import android.os.Looper
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.os.SystemClock
import androidx.compose.material.icons.filled.Settings
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/** Oynatma listesindeki bir öğe (kanal / film / bölüm) */
class PlayItem(
    val title: String,
    val url: String,
    val logo: String?,
    val catId: String,
    val type: ContentType,
    val itemId: String,
    val local: Boolean = false
)

/** Uygulama ile oynatıcı arasında paylaşılan oturum (liste büyük olabildiği için Intent yerine bellekte). */
object PlayerSession {
    var items: List<PlayItem> = emptyList()
    var startIndex: Int = 0
    var live: Boolean = true
    var categories: List<Pair<String, String>> = emptyList()
    var recentSink: ((ContentType, String) -> Unit)? = null
    var jelly: JellyfinApi? = null
}

fun startPlayer(context: Context, items: List<PlayItem>, index: Int, live: Boolean, cats: List<Pair<String, String>>) {
    PlayerSession.items = items
    PlayerSession.startIndex = index
    PlayerSession.live = live
    PlayerSession.categories = cats
    context.startActivity(Intent(context, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Ayara göre dahili oynatıcıyı ya da harici VLC'yi açar. */
fun launchPlayback(
    context: Context,
    vm: MainViewModel,
    items: List<PlayItem>,
    index: Int,
    live: Boolean,
    cats: List<Pair<String, String>> = emptyList()
) {
    if (index !in items.indices) return
    Music.pause() // video açılırken müzik durur
    val it = items[index]
    vm.addRecent(it.type, it.itemId)
    if (vm.playerPref == "external") {
        if (it.local) playLocalInVlc(context, it.url, it.title) else playInVlc(context, it.url, it.title)
    } else {
        PlayerSession.jelly = vm.api as? JellyfinApi
        startPlayer(context, items, index, live, cats)
    }
}

private val scaleTypes = listOf(
    MediaPlayer.ScaleType.SURFACE_BEST_FIT to "Fit",
    MediaPlayer.ScaleType.SURFACE_FILL to "Fill",
    MediaPlayer.ScaleType.SURFACE_16_9 to "16:9",
    MediaPlayer.ScaleType.SURFACE_4_3 to "4:3",
    MediaPlayer.ScaleType.SURFACE_ORIGINAL to "100%"
)
private val speeds = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)

class PlayerActivity : ComponentActivity() {
    private var libVLC: LibVLC? = null
    var mp: MediaPlayer? = null
        private set

    var index by mutableStateOf(0)
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(true)
    var timeMs by mutableStateOf(0L)
    var lengthMs by mutableStateOf(0L)
    var error by mutableStateOf<String?>(null)
    var banner by mutableStateOf<String?>(null)
    var hud by mutableStateOf<String?>(null)
    var scaleIdx by mutableStateOf(0)
    var speedIdx by mutableStateOf(1)
    var audioTracks by mutableStateOf<List<Pair<Int, String>>>(emptyList())
    var spuTracks by mutableStateOf<List<Pair<Int, String>>>(emptyList())
    var audioSel by mutableStateOf(-2)
    var spuSel by mutableStateOf(-1)
    var spuDelayMs by mutableStateOf(0L)   // + = altyazı geç gelir, − = erken gelir

    // ---- Kalite (yalnız Jellyfin film/bölüm) ----
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var abrJob: Job? = null
    private var jfId: String? = null
    var jfMedia by mutableStateOf<JfMedia?>(null)
    var qLadder by mutableStateOf<List<Rung>>(emptyList())
    var qCur by mutableStateOf(0)             // şu an oynayan basamak
    var qAuto by mutableStateOf(true)
    var qRemember by mutableStateOf(false)
    var qBlocked by mutableStateOf(false)      // bu içerikte çeviri başarısız oldu
    var qNote by mutableStateOf("")
    private var qOpenToken = 0
    private var qSel = "auto"                  // "auto" | "orig" | bit hızı
    private var qGen = 0                       // yeni öğe açılınca eski işleri geçersiz kılar
    private var jfAudioIdx: Int? = null
    var jfSubIdx by mutableStateOf(-1)
    private var needSubApply = false
    private var qResumeSeek = 0L
    // Auto denetleyicisi durumu
    private val stalls = ArrayDeque<Long>()
    private var stallStart = 0L
    private var qIgnoreUntil = 0L
    private var qSwitchAt = 0L
    private var qUpAt = 0L
    private var qNextProbe = 0L
    private var qUpBackoff = 60_000L
    /** Düğme etiketi: Auto ve 720p altı için null (çark+Q), aksi hâlde 4K/2K/FHD/HD. */
    val qBadge: String? get() {
        if (qAuto) return null
        val h = qLadder.getOrNull(qCur)?.height ?: return null
        return when {
            h >= 2160 -> "4K"
            h >= 1440 -> "2K"
            h >= 1080 -> "FHD"
            h >= 720 -> "HD"
            else -> null
        }
    }
    val qAvailable: Boolean get() = jfId != null && qLadder.size > 1
    val transcoding: Boolean get() = jfId != null && qLadder.getOrNull(qCur)?.original == false
    var panelOpen by mutableStateOf(false)
    var controlsVisible by mutableStateOf(true)
    var interaction by mutableStateOf(0L)

    val items: List<PlayItem> get() = PlayerSession.items
    val live: Boolean get() = PlayerSession.live
    private var volAcc = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (PlayerSession.items.isEmpty()) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            val a = window.attributes
            a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = a
        }
        Tv.detect(this)
        hideBars()

        val vlc = LibVLC(this, arrayListOf("--network-caching=1500", "--no-drop-late-frames", "--no-skip-frames"))
        libVLC = vlc
        val player = MediaPlayer(vlc)
        mp = player
        player.setEventListener { e ->
            when (e.type) {
                MediaPlayer.Event.Buffering -> {
                    buffering = e.buffering < 100f
                    // Takılma kaydı (Auto için): açılış/sarma sonrası kısa süre yok sayılır
                    val now = SystemClock.elapsedRealtime()
                    if (e.buffering < 100f) {
                        if (stallStart == 0L && now > qIgnoreUntil && timeMs > 0L) stallStart = now
                    } else if (stallStart != 0L) {
                        stalls.addLast(stallStart); stallStart = 0L
                    }
                }                MediaPlayer.Event.Playing -> {
                    buffering = false
                    playing = true
                    error = null
                    refreshTracks()
                    if (transcoding) {
                        audioSel = jfAudioIdx ?: jfMedia?.audios?.firstOrNull()?.index ?: -2
                        spuSel = jfSubIdx
                        if (needSubApply) { needSubApply = false; applyJfSub() }
                    }
                    if (spuDelayMs != 0L) player.setSpuDelay(spuDelayMs * 1000L)
                    if (resumeTime >= 0L || resumeSpu != -2 || resumeAudio != -2) {
                        if (resumeAudio != -2) { player.audioTrack = resumeAudio; audioSel = resumeAudio }
                        if (resumeSpu != -2) { player.spuTrack = resumeSpu; spuSel = resumeSpu }
                        if (resumeDelay != 0L) { spuDelayMs = resumeDelay; player.setSpuDelay(resumeDelay * 1000L) }
                        if (resumeTime > 0L && !live) player.time = resumeTime
                        if (!resumePlay) player.pause()
                        resumeTime = -1L; resumeSpu = -2; resumeAudio = -2; resumeDelay = 0L
                    }
                }
                MediaPlayer.Event.Paused -> playing = false
                MediaPlayer.Event.Stopped -> playing = false
                MediaPlayer.Event.EncounteredError -> if (transcoding) transcodeFailed(L.t("VLC çevrilen akışı oynatamadı", "VLC couldn't play the converted stream")) else {
                    buffering = false
                    playing = false
                    error = L.t("Oynatma hatası", "Playback error")
                }
                MediaPlayer.Event.EndReached -> {
                    if (!live && index < items.lastIndex) playIndex(index + 1) else playing = false
                }
                MediaPlayer.Event.TimeChanged -> {
                    timeMs = e.timeChanged
                    if (lengthMs <= 0L) lengthMs = player.length
                }
                MediaPlayer.Event.LengthChanged -> lengthMs = e.lengthChanged
            }
        }
        qSel = loadSel()
        qRemember = prefs().getBoolean("q_rem", false)
        index = PlayerSession.startIndex.coerceIn(0, items.lastIndex)

        setContent {
            val mode = try {
                ThemeMode.valueOf(getSharedPreferences("iptv", Context.MODE_PRIVATE).getString("theme", "") ?: "")
            } catch (_: Exception) {
                ThemeMode.GLASS
            }
            val scheme = when (mode) {
                ThemeMode.RED -> RedScheme
                ThemeMode.YELLOW -> YellowScheme
                ThemeMode.GLASS -> GlassScheme
                else -> AmoledScheme
            }
            val pMode = if (mode == ThemeMode.RED || mode == ThemeMode.YELLOW || mode == ThemeMode.GLASS) mode else ThemeMode.AMOLED
            MaterialTheme(colorScheme = scheme) {
                CompositionLocalProvider(LocalIsDark provides true, LocalGlassTheme provides true, LocalThemeMode provides pMode) {
                    TvIndication { PlayerScreen(this) }
                }
            }
        }
    }

    private var videoLayout: VLCVideoLayout? = null
    private var wasPlaying = false
    private var detached = false
    // Arka plandan dönüşte kaldığı yerden devam için saklanan durum
    private var resumeTime = -1L
    private var resumePlay = true
    private var resumeSpu = -2
    private var resumeAudio = -2
    private var resumeDelay = 0L

    fun attach(layout: VLCVideoLayout) {
        videoLayout = layout
        mp?.attachViews(layout, null, false, false)
        playIndex(index)
    }

    fun playIndex(i: Int) {
        val player = mp ?: return
        if (libVLC == null) return
        if (i !in items.indices) return
        index = i
        val it = items[i]
        error = null
        buffering = true
        timeMs = 0L
        lengthMs = 0L
        audioTracks = emptyList(); spuTracks = emptyList()
        spuDelayMs = 0L   // her yeni içerik 0'dan başlar (yeni giriş akışı da gecikmesiz açılır)
        qGen++
        abrJob?.cancel()
        jfId = null; jfMedia = null; qLadder = emptyList(); qCur = 0
        jfAudioIdx = null; jfSubIdx = -1; needSubApply = false
        qBlocked = false; qNote = ""; qOpenToken++
        stalls.clear(); stallStart = 0L
        PlayerSession.recentSink?.invoke(it.type, it.itemId)
        banner = it.title
        val j = PlayerSession.jelly
        val id = if (j != null && !it.local && !live) j.videoIdOf(it.url) else null
        if (j != null && id != null) {
            jfId = id
            qStart(j, id, it, qGen)
        } else {
            openMedia(if (it.local) Uri.fromFile(File(it.url)) else Uri.parse(it.url))
        }
    }

    /** Adresi açar ve oynatmayı başlatır (tüm kaynaklar için ortak). */
    private fun openMedia(uri: Uri) {
        val player = mp ?: return
        val vlc = libVLC ?: return
        val media = Media(vlc, uri)
        media.setHWDecoderEnabled(true, false)
        media.addOption(":network-caching=1500")
        media.addOption(":live-caching=1500")
        player.media = media
        media.release()
        player.play()
        if (speeds[speedIdx] != 1f) player.rate = speeds[speedIdx]
    }

    // ================= Kalite / Auto =================

    private fun prefs() = getSharedPreferences("iptv", Context.MODE_PRIVATE)

    private fun loadSel(): String =
        if (prefs().getBoolean("q_rem", false)) prefs().getString("q_sel", "auto") ?: "auto" else "auto"

    /** Öğe açılırken: bilgi + (Auto ise) hız ölçümü, sonra uygun basamakla başla. */
    private fun qStart(j: JellyfinApi, id: String, item: PlayItem, gen: Int) {
        scope.launch {
            val info = withContext(Dispatchers.IO) { j.mediaInfo(id) }
            if (gen != qGen) return@launch
            jfMedia = info
            // Sunucu bu kullanıcıya dönüştürmeyi kapatmışsa yalnız Orijinal kalır (HD düğmesi de gizlenir)
            val allow = withContext(Dispatchers.IO) { j.canTranscode() }
            if (gen != qGen) return@launch
            val ladder = if (allow) Quality.ladder(info) else Quality.ladder(info).take(1)
            qLadder = ladder
            qAuto = qSel == "auto"
            val idx = when {
                qSel == "orig" -> 0
                ladder.size < 2 -> 0
                qSel == "auto" -> {
                    val bps = withContext(Dispatchers.IO) { j.probeBps(item.url, 2500) }
                    if (bps <= 0L) 0 else Quality.pick(ladder, bps)
                }
                else -> Quality.nearest(ladder, qSel.toLongOrNull() ?: 0L)
            }
            if (gen != qGen) return@launch
            qUpBackoff = 60_000L
            qNextProbe = SystemClock.elapsedRealtime() + qUpBackoff
            val seek = qResumeSeek
            qResumeSeek = 0L
            startRung(idx, seek)
        }
    }

    /** Verilen basamakla (gerekirse sunucuda çevrilerek) akışı açar; seekMs>0 ise o ana sarar. */
    private fun startRung(idx: Int, seekMs: Long) {
        val j = PlayerSession.jelly ?: return
        val id = jfId ?: return
        val r = qLadder.getOrNull(idx) ?: return
        val it = items.getOrNull(index) ?: return
        val url = if (r.original) it.url else j.transcodeUrl(id, r.bitrate, r.height, jfAudioIdx)
        val now = SystemClock.elapsedRealtime()
        qCur = idx
        qSwitchAt = now
        qIgnoreUntil = now + 8000L
        stalls.clear(); stallStart = 0L
        buffering = true
        resumeTime = if (seekMs > 0L) seekMs else -1L
        resumePlay = true
        resumeSpu = -2; resumeAudio = -2; resumeDelay = 0L
        needSubApply = r.original.not() && jfSubIdx >= 0
        val token = ++qOpenToken
        if (r.original) {
            openMedia(Uri.parse(url))
            startAbr()
        } else {
            // Önce sunucu çevirebiliyor mu bak; olmuyorsa nedenini göster, Orijinal'e dön
            val gen = qGen
            scope.launch {
                val why = j.checkTranscode(url)
                if (gen != qGen || token != qOpenToken) return@launch
                if (why != null) { transcodeFailed(why); return@launch }
                openMedia(Uri.parse(url))
                startAbr()
            }
        }
    }

    private fun startAbr() {
        abrJob?.cancel()
        if (!qAuto || qBlocked || qLadder.size < 2) return
        val gen = qGen
        abrJob = scope.launch {
            while (isActive) {
                delay(5000)
                abrTick(gen)
            }
        }
    }

    /** Auto: takılma olursa bir basamak aşağı; sorunsuzsa dakikada bir bir üst basamağı dener. */
    private fun abrTick(gen: Int) {
        if (gen != qGen || !qAuto || qBlocked || qLadder.size < 2) return
        val p = mp ?: return
        val now = SystemClock.elapsedRealtime()
        while (stalls.isNotEmpty() && now - stalls.first() > 45_000L) stalls.removeFirst()
        val stalledNow = stallStart != 0L && now - stallStart > 4_000L
        if (!p.isPlaying && stallStart == 0L) return
        if (now > qIgnoreUntil && (stalls.size >= 2 || stalledNow) && qCur < qLadder.lastIndex) {
            // Yukarı denemeden hemen sonra takıldıysa deneme başarısız: bir sonraki denemeyi geciktir
            if (now - qUpAt < 90_000L) qUpBackoff = minOf(qUpBackoff * 2, 600_000L)
            qNextProbe = now + qUpBackoff
            startRung(qCur + 1, p.time)
            return
        }
        if (qUpBackoff > 60_000L && qUpAt != 0L && now - qUpAt > 120_000L) qUpBackoff = 60_000L
        val remaining = lengthMs - p.time
        if (qCur > 0 && now >= qNextProbe && stalls.isEmpty() && stallStart == 0L &&
            now - qSwitchAt > 45_000L && remaining > 120_000L
        ) {
            qNextProbe = now + qUpBackoff
            val j = PlayerSession.jelly ?: return
            val url = items.getOrNull(index)?.url ?: return
            scope.launch {
                val bps = withContext(Dispatchers.IO) { j.probeBps(url, 4000) }
                if (gen != qGen || !qAuto || bps <= 0L) return@launch
                val target = Quality.pick(qLadder, bps)
                if (target < qCur) {
                    qUpAt = SystemClock.elapsedRealtime()
                    startRung(qCur - 1, mp?.time ?: 0L)   // tek seferde yalnız bir basamak
                }
            }
        }
    }

    /** Çevrilen akış açılamadı (sunucu çeviremiyor): bu içerikte çevirmeyi bırak, Orijinal'e dön. */
    private fun transcodeFailed(reason: String) {
        val t = timeMs
        abrJob?.cancel()
        qBlocked = true            // Auto bu içerikte çevirmeyi bırakır; kalite menüsü açık kalır
        qNote = reason
        qCur = 0
        jfAudioIdx = null; jfSubIdx = -1
        banner = L.t("Çeviri başarısız, orijinale dönüldü: ", "Transcoding failed, back to original: ") + reason
        startRung(0, t)
    }

    fun chooseQuality(sel: String) {
        qSel = sel
        qAuto = sel == "auto"
        if (qRemember) prefs().edit().putString("q_sel", sel).apply()
        val t = mp?.time ?: 0L
        val target = when (sel) {
            "auto" -> qCur
            "orig" -> 0
            else -> Quality.nearest(qLadder, sel.toLongOrNull() ?: 0L)
        }
        if (target > 0) { qBlocked = false; qNote = "" }   // elle seçilen çeviri yeniden denenir
        qUpBackoff = 60_000L
        qNextProbe = SystemClock.elapsedRealtime() + qUpBackoff
        if (target != qCur) startRung(target, t) else startAbr()
    }

    fun setRemember(on: Boolean) {
        qRemember = on
        prefs().edit().putBoolean("q_rem", on).apply()
        if (on) prefs().edit().putString("q_sel", qSel).apply()
    }

    // Çevrilmiş (transcode) akışta ses/altyazı: sunucudaki listeden seçilir
    fun audioItems(): List<Pair<Int, String>> =
        if (transcoding) jfMedia?.audios?.map { it.index to it.label }.orEmpty() else audioTracks

    fun subItems(): List<Pair<Int, String>> =
        if (transcoding) listOf(-1 to "") + jfMedia?.subs?.filter { it.text }?.map { it.index to it.label }.orEmpty() else spuTracks

    private fun applyJfSub() {
        val p = mp ?: return
        val j = PlayerSession.jelly ?: return
        val id = jfId ?: return
        if (jfSubIdx < 0) { p.spuTrack = -1; return }
        p.addSlave(0 /* Slave.Type.Subtitle */, Uri.parse(j.subtitleUrl(id, jfSubIdx)), true)
    }

    fun next() = if (index < items.lastIndex) playIndex(index + 1) else if (live && items.size > 1) playIndex(0) else Unit
    fun prev() = if (index > 0) playIndex(index - 1) else if (live && items.size > 1) playIndex(items.lastIndex) else Unit

    fun togglePlay() {
        val p = mp ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun seekBy(ms: Long) {
        val p = mp ?: return
        if (live || lengthMs <= 0) return
        p.time = (p.time + ms).coerceIn(0L, lengthMs)
        qIgnoreUntil = SystemClock.elapsedRealtime() + 6000L
        hud = (if (ms > 0) "+" else "") + (ms / 1000) + "s"
    }

    fun seekTo(fraction: Float) {
        val p = mp ?: return
        if (lengthMs > 0) { p.time = (lengthMs * fraction).toLong(); qIgnoreUntil = SystemClock.elapsedRealtime() + 6000L }
    }

    private fun refreshTracks() {
        val p = mp ?: return
        audioTracks = p.audioTracks?.map { it.id to it.name }.orEmpty()
        spuTracks = p.spuTracks?.map { it.id to it.name }.orEmpty()
        audioSel = p.audioTrack
        spuSel = p.spuTrack
    }

    fun chooseAudio(id: Int) {
        if (transcoding) {
            jfAudioIdx = id; audioSel = id
            startRung(qCur, mp?.time ?: 0L)
        } else { mp?.audioTrack = id; audioSel = id }
    }
    fun chooseSpu(id: Int) {
        if (transcoding) {
            jfSubIdx = id; spuSel = id
            applyJfSub()
        } else { mp?.spuTrack = id; spuSel = id }
    }

    /** Altyazı senkronu: LibVLC mikrosaniye ister. + değer altyazıyı geciktirir, − öne alır. */
    fun adjustSpuDelay(deltaMs: Long) {
        val v = (spuDelayMs + deltaMs).coerceIn(-120_000L, 120_000L)
        spuDelayMs = v
        mp?.setSpuDelay(v * 1000L)
    }
    fun resetSpuDelay() { spuDelayMs = 0L; mp?.setSpuDelay(0L) }

    fun cycleScale() {
        scaleIdx = (scaleIdx + 1) % scaleTypes.size
        mp?.videoScale = scaleTypes[scaleIdx].first
        hud = scaleTypes[scaleIdx].second
    }

    fun cycleSpeed() {
        speedIdx = (speedIdx + 1) % speeds.size
        mp?.rate = speeds[speedIdx]
        hud = speeds[speedIdx].toString() + "×"
    }

    fun adjustBrightness(delta: Float) {
        val a = window.attributes
        var cur = a.screenBrightness
        if (cur < 0f) {
            cur = try { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f } catch (_: Exception) { 0.5f }
        }
        a.screenBrightness = (cur + delta).coerceIn(0.02f, 1f)
        window.attributes = a
        hud = L.t("Parlaklık", "Brightness") + " " + (a.screenBrightness * 100).toInt() + "%"
    }

    fun adjustVolume(delta: Float) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volAcc += delta * maxV
        val steps = volAcc.toInt()
        if (steps != 0) {
            volAcc -= steps
            val v = (am.getStreamVolume(AudioManager.STREAM_MUSIC) + steps).coerceIn(0, maxV)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
        }
        val now = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        hud = L.t("Ses", "Volume") + " " + (now * 100 / max(1, maxV)) + "%"
    }

    private fun hideBars() {
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    // Kanal numarası girişi (kumandada rakam tuşları): 1,5 sn içinde girilen sayı listedeki sıraya gider
    private val handler = android.os.Handler(Looper.getMainLooper())
    private var digits = ""
    private val applyDigits = Runnable {
        val n = digits.toIntOrNull()
        digits = ""
        if (n != null && n in 1..items.size) playIndex(n - 1) else hud = null
    }

    /**
     * Kumanda şeması:
     *  Canlı: Yukarı/Aşağı = kanal değiştir, Sol = kanal listesi, Sağ/Tamam = bilgi, Tamam (bilgi açıkken) = liste, rakamlar = kanal no.
     *  Film/dizi: Sol/Sağ = 10 sn geri/ileri (basılı tutunca hızlanır), Tamam = oynat/duraklat, Yukarı/Aşağı = kontroller.
     *  Kontroller açıkken yön tuşları düğmeler arasında gezer. Geri = paneli/kontrolleri kapat, sonra çık.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        interaction++
        val rep = event?.repeatCount ?: 0
        val idle = !controlsVisible && !panelOpen
        when (keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> { next(); return true }
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { prev(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> { togglePlay(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { if (!playing) togglePlay(); return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (playing) togglePlay(); return true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { if (!live) seekBy(30_000); return true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { if (!live) seekBy(-30_000); return true }
            KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_TV -> { panelOpen = !panelOpen; return true }
            KeyEvent.KEYCODE_INFO -> { controlsVisible = true; return true }
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> if (live && items.size > 1) {
                if (digits.length < 4) digits += (keyCode - KeyEvent.KEYCODE_0).toString()
                hud = L.t("Kanal", "Channel") + " " + digits
                handler.removeCallbacks(applyDigits)
                handler.postDelayed(applyDigits, 1500)
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> if (idle) { if (live) next() else controlsVisible = true; return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (idle) { if (live) prev() else controlsVisible = true; return true }
            KeyEvent.KEYCODE_DPAD_LEFT -> if (idle) {
                if (live) panelOpen = true else seekBy(-10_000L * (1 + rep / 4))
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (idle) {
                if (live) controlsVisible = true else seekBy(10_000L * (1 + rep / 4))
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!panelOpen) {
                when {
                    !live -> { togglePlay(); controlsVisible = true }
                    !controlsVisible -> controlsVisible = true
                    else -> panelOpen = true
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            panelOpen -> panelOpen = false
            else -> super.onBackPressed()
        }
    }

    override fun onStop() {
        super.onStop()
        val p = mp ?: return
        if (detached) return
        wasPlaying = p.isPlaying
        resumeTime = p.time
        resumePlay = wasPlaying
        resumeSpu = spuSel
        resumeAudio = audioSel
        resumeDelay = spuDelayMs
        // Arka plana atınca Surface yok edilir. Donanım çözücü eski yüzeye bağlı kaldığı için
        // görüntü siyah kalır; bu yüzden akışı durdurup dönüşte baştan açıp kaldığı yere sarıyoruz.
        try { p.stop(); p.detachViews(); detached = true } catch (_: Exception) { }
    }

    override fun onStart() {
        super.onStart()
        val p = mp ?: return
        val layout = videoLayout ?: return
        if (!detached) return
        detached = false
        try { p.attachViews(layout, null, false, false) } catch (_: Exception) { }
        val t = resumeTime; val sp = resumeSpu; val au = resumeAudio; val dl = resumeDelay; val pl = resumePlay
        val ja = jfAudioIdx; val js = jfSubIdx
        playIndex(index)   // playIndex sayacı sıfırlar; saklanan durumu yeniden yaz
        resumeTime = t; resumeSpu = sp; resumeAudio = au; resumeDelay = dl; resumePlay = pl
        jfAudioIdx = ja; jfSubIdx = js; spuDelayMs = dl
        if (t > 0L) qResumeSeek = t
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        try {
            mp?.setEventListener(null)
            mp?.stop()
            mp?.detachViews()
            mp?.release()
            libVLC?.release()
        } catch (_: Exception) {
        }
        mp = null
        libVLC = null
    }
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

@Composable
private fun RoundBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, size: Int = 44, onClick: () -> Unit) {
    // Uygulamanın "All" çipi gibi hap şekli: cam doku + tema rengi
    val primary = MaterialTheme.colorScheme.primary
    Box(
        Modifier.height(size.dp).width((size * 1.45f).dp)
            .clip(CircleShape)
            .glass(CircleShape)
            .background(primary.copy(alpha = 0.28f), CircleShape)
            .border(0.8.dp, primary.copy(alpha = 0.7f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, Modifier.size((size * 0.52f).dp), tint = Color.White) }
}

@Composable
fun PlayerScreen(a: PlayerActivity) {
    val items = a.items
    val cur = items.getOrNull(a.index)
    val live = a.live
    var sheet by remember { mutableStateOf<String?>(null) } // "audio" | "spu"

    // Kontroller 3,5 sn sonra gizlenir
    LaunchedEffect(a.controlsVisible, a.interaction, a.panelOpen, sheet, a.playing) {
        if (a.controlsVisible && !a.panelOpen && sheet == null && a.playing) {
            delay(3500)
            a.controlsVisible = false
        }
    }
    LaunchedEffect(a.banner) { if (a.banner != null) { delay(2500); a.banner = null } }
    LaunchedEffect(a.hud) { if (a.hud != null) { delay(900); a.hud = null } }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            // Kontroller odaktayken gezinme sırasında otomatik gizlenme sayacı sıfırlansın
            .onPreviewKeyEvent { a.interaction++; false }
    ) {
        AndroidView(
            factory = { ctx -> VLCVideoLayout(ctx).also { a.attach(it) } },
            modifier = Modifier.fillMaxSize()
        )

        // Hareket katmanı: dokun = kontroller, çift dokun = geri/ileri sar ya da oynat-durdur,
        // dikey sürükle: sol parlaklık, sağ ses, orta (canlı) kanal değiştir; yatay (film) sar
        var zone by remember { mutableStateOf(1) }
        var axis by remember { mutableStateOf(0) } // 1 = dikey, 2 = yatay
        var accX by remember { mutableStateOf(0f) }
        var accY by remember { mutableStateOf(0f) }
        var widthPx by remember { mutableStateOf(1f) }
        var heightPx by remember { mutableStateOf(1f) }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    widthPx = size.width.toFloat(); heightPx = size.height.toFloat()
                    detectTapGestures(
                        onTap = {
                            if (a.panelOpen) a.panelOpen = false
                            else { a.controlsVisible = !a.controlsVisible; a.interaction++ }
                        },
                        onDoubleTap = { o ->
                            if (live) a.togglePlay()
                            else if (o.x < widthPx / 2) a.seekBy(-10_000) else a.seekBy(10_000)
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { o ->
                            zone = when { o.x < widthPx / 3 -> 0; o.x > widthPx * 2 / 3 -> 2; else -> 1 }
                            axis = 0; accX = 0f; accY = 0f
                        },
                        onDrag = { change, d ->
                            change.consume()
                            accX += d.x; accY += d.y
                            if (axis == 0 && (abs(accX) > 28f || abs(accY) > 28f)) axis = if (abs(accX) > abs(accY)) 2 else 1
                            if (axis == 1) {
                                val frac = -d.y / heightPx
                                if (zone == 0) a.adjustBrightness(frac * 1.4f)
                                else if (zone == 2) a.adjustVolume(frac * 1.4f)
                            }
                        },
                        onDragEnd = {
                            if (axis == 1 && zone == 1 && live && abs(accY) > 90f) {
                                if (accY < 0) a.next() else a.prev()
                            } else if (axis == 2 && !live && abs(accX) > 60f) {
                                a.seekBy((accX / widthPx * 120_000).toLong())
                            }
                            axis = 0
                        },
                        onDragCancel = { axis = 0 }
                    )
                }
        )

        // Kanal / bölüm adı şeridi
        AnimatedVisibility(
            visible = a.banner != null && !a.controlsVisible,
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp),
            enter = fadeIn(), exit = fadeOut()
        ) {
            Text(
                a.banner.orEmpty(),
                Modifier.glass(CircleShape).padding(horizontal = 16.dp, vertical = 8.dp),
                color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }

        // HUD (parlaklık, ses, sarma, oran, hız)
        a.hud?.let {
            Text(
                it,
                Modifier.align(Alignment.Center).glass(RoundedCornerShape(18.dp)).padding(horizontal = 20.dp, vertical = 10.dp),
                color = Color.White, fontWeight = FontWeight.Bold
            )
        }

        if (a.buffering && a.error == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(44.dp), color = Color.White)
        }

        a.error?.let { msg ->
            Column(
                Modifier.align(Alignment.Center).glass(RoundedCornerShape(24.dp)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(msg, color = Color.White, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { a.playIndex(a.index) }) { Text(L.t("Tekrar dene", "Retry")) }
                    if (items.size > 1) Button(onClick = { a.next() }) { Icon(Icons.Filled.SkipNext, null) }
                }
            }
        }

        // Kontroller
        AnimatedVisibility(visible = a.controlsVisible, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxWidth().height(110.dp).align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)))
                )
                Box(
                    Modifier.fillMaxWidth().height(150.dp).align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                )
                // Üst çubuk
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RoundBtn(Icons.AutoMirrored.Filled.ArrowBack, L.t("Geri", "Back")) { a.finish() }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(cur?.title.orEmpty(), color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (live) Text("● " + L.t("CANLI", "LIVE"), color = Color(0xFFFF4D5E), style = MaterialTheme.typography.labelSmall)
                    }
                    if (a.qAvailable) {
                        QualityBtn(a.qBadge) { sheet = "quality"; a.interaction++ }
                        Spacer(Modifier.width(8.dp))
                    }
                    if (a.audioItems().size > 1) {
                        RoundBtn(Icons.Filled.Audiotrack, L.t("Ses dili", "Audio track")) { sheet = "audio"; a.interaction++ }
                        Spacer(Modifier.width(8.dp))
                    }
                    if (a.subItems().size > 1) {
                        RoundBtn(Icons.Filled.Subtitles, L.t("Altyazı", "Subtitles")) { sheet = "spu"; a.interaction++ }
                        Spacer(Modifier.width(8.dp))
                    }
                    RoundBtn(Icons.Filled.AspectRatio, L.t("Görüntü oranı", "Aspect ratio")) { a.cycleScale(); a.interaction++ }
                    if (!live) {
                        Spacer(Modifier.width(8.dp))
                        RoundBtn(Icons.Filled.Speed, L.t("Hız", "Speed")) { a.cycleSpeed(); a.interaction++ }
                    }
                    if (items.size > 1) {
                        Spacer(Modifier.width(8.dp))
                        RoundBtn(Icons.AutoMirrored.Filled.QueueMusic, if (live) L.t("Kanallar", "Channels") else L.t("Bölümler", "Episodes")) {
                            a.panelOpen = true
                        }
                    }
                }
                // Alt çubuk
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    if (!live) {
                        var drag by remember { mutableStateOf<Float?>(null) }
                        val frac = if (a.lengthMs > 0) (a.timeMs.toFloat() / a.lengthMs).coerceIn(0f, 1f) else 0f
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(fmt(a.timeMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = drag ?: frac,
                                onValueChange = { drag = it; a.interaction++ },
                                onValueChangeFinished = { drag?.let { a.seekTo(it) }; drag = null },
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            Text(fmt(a.lengthMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (items.size > 1) {
                            RoundBtn(Icons.Filled.SkipPrevious, L.t("Önceki", "Previous")) { a.prev(); a.interaction++ }
                            Spacer(Modifier.width(16.dp))
                        }
                        if (!live) {
                            RoundBtn(Icons.Filled.Replay10, "-10s") { a.seekBy(-10_000); a.interaction++ }
                            Spacer(Modifier.width(16.dp))
                        }
                        RoundBtn(if (a.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/Pause", size = 56) {
                            a.togglePlay(); a.interaction++
                        }
                        if (!live) {
                            Spacer(Modifier.width(16.dp))
                            RoundBtn(Icons.Filled.Forward10, "+10s") { a.seekBy(10_000); a.interaction++ }
                        }
                        if (items.size > 1) {
                            Spacer(Modifier.width(16.dp))
                            RoundBtn(Icons.Filled.SkipNext, L.t("Sonraki", "Next")) { a.next(); a.interaction++ }
                        }
                    }
                }
            }
        }

        // Kanal / bölüm paneli (sağdan açılır): arama + kategori + hızlı geçiş
        AnimatedVisibility(
            visible = a.panelOpen,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut()
        ) {
            ChannelPanel(a)
        }

        // Ses / altyazı seçimi
        sheet?.takeIf { it == "audio" || it == "spu" }?.let { kind ->
            val list = if (kind == "audio") a.audioItems() else a.subItems()
            val selected = if (kind == "audio") a.audioSel else a.spuSel
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable { sheet = null },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.widthIn(max = 360.dp).fillMaxWidth().padding(24.dp)
                        .glass(RoundedCornerShape(28.dp), purple = true).padding(16.dp)
                ) {
                    Text(
                        if (kind == "audio") L.t("Ses dili", "Audio track") else L.t("Altyazı", "Subtitles"),
                        color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    if (kind == "spu") {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(RoundedCornerShape(14.dp))
                                .clickable { sheet = "sync"; a.interaction++ }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(L.t("Altyazı senkronu", "Subtitle sync"), Modifier.weight(1f), color = Color.White)
                            Text(fmtDelay(a.spuDelayMs), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                    LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 260.dp)) {
                        itemsIndexed(list) { _, (id, name) ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .clickable { if (kind == "audio") a.chooseAudio(id) else a.chooseSpu(id); sheet = null }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (id == -1) L.t("Kapalı", "Off") else name,
                                    Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                if (id == selected) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }

        // Kalite seçimi (Jellyfin): Auto / Orijinal / sabit basamaklar + Hatırla
        if (sheet == "quality") {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable { sheet = null },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.widthIn(max = 360.dp).fillMaxWidth().padding(24.dp)
                        .glass(RoundedCornerShape(28.dp), purple = true).padding(16.dp)
                ) {
                    Text(
                        L.t("Kalite", "Quality"), color = Color.White, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp)
                    )
                    if (a.qNote.isNotEmpty()) {
                        Text(
                            L.t("Bu içerikte çeviri çalışmadı: ", "Transcoding failed here: ") + a.qNote,
                            color = Color(0xFFFF8A8A), style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                    LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 240.dp)) {
                        item {
                            QualityRow(
                                "Auto" + (if (a.qAuto) " · " + (a.qLadder.getOrNull(a.qCur)?.label ?: "") else ""),
                                a.qAuto
                            ) { a.chooseQuality("auto"); sheet = null }
                        }
                        itemsIndexed(a.qLadder) { i, r ->
                            QualityRow(r.label, !a.qAuto && a.qCur == i) {
                                a.chooseQuality(if (r.original) "orig" else r.bitrate.toString()); sheet = null
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp))
                            .clickable { a.setRemember(!a.qRemember) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(L.t("Hatırla", "Remember"), color = Color.White)
                            Text(
                                L.t("Sonraki filmlerde de bu seçim kullanılır", "Use this choice for other videos too"),
                                color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall
                            )
                        }
                        androidx.compose.material3.Switch(checked = a.qRemember, onCheckedChange = { a.setRemember(it) })
                    }
                }
            }
        }

        // Altyazı senkronu: videoyu karartmayan alt çubuk; ayar yapılırken sonuç görülür
        if (sheet == "sync") {
            Box(Modifier.fillMaxSize().clickable { sheet = null }) {
                Column(
                    Modifier.align(Alignment.BottomCenter).widthIn(max = 460.dp).fillMaxWidth()
                        .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 24.dp)
                        .glass(RoundedCornerShape(28.dp), purple = true)
                        .clickable(enabled = false) { }.padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(L.t("Altyazı senkronu", "Subtitle sync"), color = Color.White, fontWeight = FontWeight.Bold)
                    Text(
                        fmtDelay(a.spuDelayMs), color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    Text(
                        L.t("− altyazıyı öne alır (erken), + geciktirir (geç)", "− shows subtitles earlier, + shows them later"),
                        color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SyncBtn("−1s") { a.adjustSpuDelay(-1000); a.interaction++ }
                        SyncBtn("−0.1s") { a.adjustSpuDelay(-100); a.interaction++ }
                        SyncBtn("+0.1s") { a.adjustSpuDelay(100); a.interaction++ }
                        SyncBtn("+1s") { a.adjustSpuDelay(1000); a.interaction++ }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SyncBtn(L.t("Sıfırla", "Reset")) { a.resetSpuDelay(); a.interaction++ }
                        SyncBtn(L.t("Tamam", "Done")) { sheet = null }
                    }
                }
            }
        }
    }
}

/** Kalite düğmesi: Auto ve 720p altında "Q" yazan çark, aksi hâlde 4K/2K/FHD/HD yazısı. */
@Composable
private fun QualityBtn(badge: String?, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        Modifier.height(44.dp).width(64.dp)
            .clip(CircleShape)
            .glass(CircleShape)
            .background(primary.copy(alpha = 0.28f), CircleShape)
            .border(0.8.dp, primary.copy(alpha = 0.7f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (badge != null) {
            Text(badge, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        } else {
            Icon(Icons.Filled.Settings, L.t("Kalite", "Quality"), Modifier.size(28.dp), tint = Color.White)
            Text("Q", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
        }
    }
}

@Composable
private fun QualityRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (selected) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}

private fun fmtDelay(ms: Long): String {
    val sign = if (ms > 0) "+" else if (ms < 0) "−" else ""
    val a = Math.abs(ms)
    return sign + (a / 1000) + "." + ((a % 1000) / 100) + "s"
}

@Composable
private fun SyncBtn(label: String, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        Modifier.height(44.dp).widthIn(min = 72.dp).clip(CircleShape)
            .glass(CircleShape)
            .background(primary.copy(alpha = 0.28f), CircleShape)
            .border(0.8.dp, primary.copy(alpha = 0.7f), CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun ChannelPanel(a: PlayerActivity) {
    val items = a.items
    val cats = PlayerSession.categories
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<String?>(null) }
    val visible = remember(query, cat, items) {
        items.withIndex().filter { (_, it) ->
            (cat == null || it.catId == cat) && (query.isBlank() || it.title.contains(query, ignoreCase = true))
        }
    }
    val state = rememberLazyListState()
    val curFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        val pos = visible.indexOfFirst { it.index == a.index }
        if (pos > 0) state.scrollToItem(pos)
        // Kumandada odak çalan kanalın üstünde başlasın
        if (Tv.isTv) { delay(80); try { curFocus.requestFocus() } catch (_: Exception) { } }
    }
    Column(
        Modifier.fillMaxHeight().width(330.dp).statusBarsPadding().navigationBarsPadding()
            .padding(vertical = 12.dp, horizontal = 12.dp)
            .glass(RoundedCornerShape(28.dp), purple = true).padding(12.dp)
    ) {
        Text(
            if (a.live) L.t("Kanallar", "Channels") else L.t("Bölümler", "Episodes"),
            color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
        )
        GlassSearchField(query, { query = it }, Modifier.fillMaxWidth(), height = 44.dp)
        if (cats.isNotEmpty() && a.live) {
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { GlassChip(L.t("Tümü", "All"), selected = cat == null, onClick = { cat = null }) }
                items(cats.size) { i ->
                    val (id, name) = cats[i]
                    GlassChip(name, selected = cat == id, onClick = { cat = id })
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(state = state, modifier = Modifier.weight(1f)) {
            itemsIndexed(visible, key = { _, v -> v.index }) { _, v ->
                val sel = v.index == a.index
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent)
                        .then(if (sel) Modifier.focusRequester(curFocus) else Modifier)
                        .clickable { a.playIndex(v.index); a.panelOpen = false; a.controlsVisible = false }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (v.value.logo != null) {
                        AsyncImage(
                            model = v.value.logo, contentDescription = null,
                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(v.value.title, Modifier.weight(1f), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (sel) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
