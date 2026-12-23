package com.example.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")

/** Jellyfin sunucusu: filmler ve diziler. Oynatma, doğrudan akış linkiyle harici VLC'ye gider. */
class JellyfinApi(
    server: String,
    private val user: String,
    private val pass: String,
    private val ctx: android.content.Context? = null
) : Backend {

    override val base: String = normalizeServer(server)
    override val types: List<ContentType> = listOf(ContentType.MOVIE, ContentType.SERIES, ContentType.MUSIC)

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    @Volatile private var token: String? = null
    @Volatile private var userId: String? = null

    private class UnauthorizedException : Exception()

    /** Kurulum başına benzersiz cihaz kimliği (sabit/ortak kimlik bazı sunucularda oturum sınırına takılıyordu). */
    @Volatile private var deviceId: String = loadDeviceId()

    private fun loadDeviceId(): String {
        val p = runCatching { ctx?.applicationContext?.getSharedPreferences("jf", android.content.Context.MODE_PRIVATE) }.getOrNull()
        val old = p?.getString("did", null)
        if (old != null) return old
        return newDeviceId().also { p?.edit()?.putString("did", it)?.apply() }
    }

    private fun newDeviceId() = "tuffstream-" + java.util.UUID.randomUUID().toString()

    private fun rotateDeviceId() {
        deviceId = newDeviceId()
        runCatching { ctx?.applicationContext?.getSharedPreferences("jf", android.content.Context.MODE_PRIVATE)?.edit()?.putString("did", deviceId)?.apply() }
    }

    private fun deviceName(): String =
        (android.os.Build.MODEL ?: "Android").replace("\"", "").take(40).ifBlank { "Android" }

    private fun authHeader(tok: String?): String {
        val sb = StringBuilder("MediaBrowser Client=\"TuffStream\", Device=\"${deviceName()}\", DeviceId=\"$deviceId\", Version=\"1.0.17\"")
        if (tok != null) sb.append(", Token=\"").append(tok).append('"')
        return sb.toString()
    }

    /** Sunucu hatasını, sunucunun verdiği kısa gerekçeyle (varsa) birlikte bildirir: 403'ün nedeni görünsün. */
    private fun httpFail(r: okhttp3.Response): Nothing {
        val raw = runCatching { r.body?.string() }.getOrNull().orEmpty()
        val why = raw.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim().take(160)
        val base = L.t("Sunucu hatası: HTTP {0}", "Server error: HTTP {0}", r.code)
        error(if (why.isEmpty()) base else "$base — $why")
    }

    private fun doAuth() {
        try { authOnce() } catch (e: ForbiddenException) {
            // 403: sunucu bu cihaz kimliğini/oturumu reddetmiş olabilir; yeni kimlikle bir kez daha dene
            rotateDeviceId()
            try { authOnce() } catch (e2: ForbiddenException) { error(e2.message ?: "HTTP 403") }
        }
    }

    private class ForbiddenException(msg: String) : Exception(msg)

    private fun authOnce() {
        val body = JSONObject().put("Username", user).put("Pw", pass).put("Password", pass).toString()
            .toRequestBody("application/json".toMediaType())
        val h = authHeader(null)
        val req = Request.Builder()
            .url("$base/Users/AuthenticateByName")
            .header("Authorization", h)
            .header("X-Emby-Authorization", h)
            .header("User-Agent", "TuffStream/1.0.17")
            .post(body)
            .build()
        client.newCall(req).execute().use { r ->
            if (r.code == 403) {
                val raw = runCatching { r.body?.string() }.getOrNull().orEmpty().replace(Regex("\\s+"), " ").trim().take(160)
                throw ForbiddenException(L.t("Sunucu hatası: HTTP 403", "Server error: HTTP 403") + if (raw.isEmpty()) "" else " — $raw")
            }
            if (r.code == 401) error(L.t("Kullanıcı adı veya şifre hatalı", "Wrong username or password"))
            if (!r.isSuccessful) httpFail(r)
            val text = r.body?.string() ?: error(L.t("Sunucudan boş yanıt geldi", "Empty response from server"))
            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                error(L.t("Bu adres bir Jellyfin sunucusu gibi görünmüyor", "This address doesn't look like a Jellyfin server"))
            }
            token = json.getString("AccessToken")
            userId = json.getJSONObject("User").getString("Id")
        }
    }

    private fun ensureAuth() {
        if (token != null && userId != null) return
        synchronized(this) {
            if (token == null || userId == null) doAuth()
        }
    }

    private fun rawGet(path: String): String {
        val req = Request.Builder().url(base + path).header("Authorization", authHeader(token))
            .header("X-Emby-Authorization", authHeader(token)).header("User-Agent", "TuffStream/1.0.17").build()
        client.newCall(req).execute().use { r ->
            if (r.code == 401) throw UnauthorizedException()
            if (!r.isSuccessful) httpFail(r)
            return r.body?.string() ?: error(L.t("Sunucudan boş yanıt geldi", "Empty response from server"))
        }
    }

    private suspend fun fetch(build: (userId: String) -> String): String = withContext(Dispatchers.IO) {
        ensureAuth()
        try {
            rawGet(build(userId!!))
        } catch (e: UnauthorizedException) {
            token = null
            ensureAuth()
            rawGet(build(userId!!))
        }
    }

    override suspend fun authenticate(): Unit = withContext(Dispatchers.IO) {
        synchronized(this@JellyfinApi) { doAuth() }
    }

    override suspend fun loadContent(type: ContentType): Content {
        val itemType = when (type) {
            ContentType.MOVIE -> "Movie"
            ContentType.SERIES -> "Series"
            ContentType.MUSIC -> "MusicAlbum"
            ContentType.LIVE -> return Content(emptyList(), emptyList())
        }
        val fields = if (type == ContentType.SERIES) "Genres,Overview,ProviderIds" else "Genres,ProviderIds"
        val text = fetch { uid ->
            "/Items?userId=$uid&IncludeItemTypes=$itemType&Recursive=true&Fields=$fields" +
                "&EnableImageTypes=Primary&ImageTypeLimit=1&SortBy=SortName&SortOrder=Ascending"
        }
        val arr = JSONObject(text).optJSONArray("Items") ?: JSONArray()
        val genreSet = mutableSetOf<String>()
        val items = List(arr.length()) { idx ->
            val o = arr.getJSONObject(idx)
            val id = o.getString("Id")
            val g = o.optJSONArray("Genres")
            val genres = if (g == null) emptyList() else List(g.length()) { g.optString(it) }.filter { it.isNotBlank() }
            genreSet.addAll(genres)
            val hasImage = o.optJSONObject("ImageTags")?.has("Primary") == true
            Item(
                id = id,
                name = o.str("Name"),
                icon = if (hasImage) "$base/Items/$id/Images/Primary?maxWidth=${if (type == ContentType.MUSIC) 600 else 400}&quality=90" else null,
                ext = "",
                categoryId = genres.firstOrNull() ?: "",
                rating = o.str("CommunityRating").ifEmpty { null },
                catIds = genres,
                // Müzikte "overview" alanı albüm sanatçısını taşır
                overview = (if (type == ContentType.MUSIC) o.str("AlbumArtist") else o.str("Overview")).ifEmpty { null },
                imdbId = if (type == ContentType.MUSIC) null else o.optJSONObject("ProviderIds")?.optString("Imdb")?.takeIf { it.startsWith("tt") }
            )
        }
        val cats = genreSet.sorted().map { Category(it, it) }
        return Content(cats, items)
    }

    override suspend fun seriesInfo(item: Item): SeriesInfo {
        val text = fetch { uid -> "/Shows/${item.id}/Episodes?userId=$uid&Fields=Overview" }
        val arr = JSONObject(text).optJSONArray("Items") ?: JSONArray()
        val eps = List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val num = o.optInt("IndexNumber", i + 1)
            Episode(
                id = o.getString("Id"),
                title = o.str("Name").ifEmpty { L.t("Bölüm {0}", "Episode {0}", num) },
                season = o.optInt("ParentIndexNumber", 1),
                num = num,
                ext = ""
            )
        }
        return SeriesInfo(item.overview, eps.sortedWith(compareBy({ it.season }, { it.num })))
    }

    override suspend fun albumTracks(item: Item): List<Track> {
        val text = fetch { uid ->
            "/Items?userId=$uid&ParentId=${item.id}&IncludeItemTypes=Audio&Recursive=true" +
                "&SortBy=ParentIndexNumber,IndexNumber,SortName&SortOrder=Ascending"
        }
        val arr = JSONObject(text).optJSONArray("Items") ?: JSONArray()
        val cover = item.icon?.replace("maxWidth=600", "maxWidth=900")
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val artists = o.optJSONArray("Artists")
            val artist = (if (artists != null && artists.length() > 0) artists.optString(0) else "")
                .ifEmpty { o.str("AlbumArtist") }
            Track(
                id = o.getString("Id"),
                title = o.str("Name").ifEmpty { L.t("Parça {0}", "Track {0}", i + 1) },
                artist = artist,
                album = o.str("Album").ifEmpty { item.name },
                durationMs = o.optLong("RunTimeTicks", 0L) / 10_000L,
                number = o.optInt("IndexNumber", i + 1),
                disc = o.optInt("ParentIndexNumber", 1),
                cover = cover
            )
        }
    }

    override fun audioUrl(trackId: String) = "$base/Audio/$trackId/stream?static=true&api_key=${token.orEmpty()}"

    private fun streamUrl(id: String) =
        "$base/Videos/$id/stream?static=true&MediaSourceId=$id&api_key=${token.orEmpty()}"

    override fun liveUrl(item: Item) = ""
    override fun movieUrl(item: Item) = streamUrl(item.id)
    override fun episodeUrl(ep: Episode) = streamUrl(ep.id)

    // ---- Kalite seçimi / uyarlanabilir akış (oynatıcı kullanır) ----

    /** Bu sunucunun doğrudan akış adresinden (…/Videos/{id}/stream…) öğe kimliğini çıkarır; değilse null. */
    fun videoIdOf(url: String): String? {
        if (!url.startsWith(base)) return null
        return Regex("/Videos/([^/?]+)/stream").find(url)?.groupValues?.get(1)
    }

    /** Öğenin bit hızı, çözünürlüğü, ses ve altyazı akışları. Alınamazsa null. */
    suspend fun mediaInfo(id: String): JfMedia? = try {
        val o = JSONObject(fetch { uid -> "/Users/$uid/Items/$id" })
        val ms = o.optJSONArray("MediaSources")?.optJSONObject(0)
        val streams = ms?.optJSONArray("MediaStreams") ?: JSONArray()
        var height = 0
        var sumBr = 0L
        val audios = ArrayList<JfStream>()
        val subs = ArrayList<JfStream>()
        for (i in 0 until streams.length()) {
            val st = streams.getJSONObject(i)
            when (st.str("Type")) {
                "Video" -> { height = maxOf(height, st.optInt("Height", 0)); sumBr += st.optLong("BitRate", 0L) }
                "Audio" -> {
                    sumBr += st.optLong("BitRate", 0L)
                    audios += JfStream(st.optInt("Index"), st.str("DisplayTitle").ifEmpty { st.str("Language").ifEmpty { "Audio" } }, true)
                }
                "Subtitle" -> subs += JfStream(
                    st.optInt("Index"),
                    st.str("DisplayTitle").ifEmpty { st.str("Language").ifEmpty { "Subtitle" } },
                    st.optBoolean("IsTextSubtitleStream", false)
                )
            }
        }
        val br = (ms?.optLong("Bitrate", 0L) ?: 0L).takeIf { it > 0 } ?: sumBr
        JfMedia(br, height, audios, subs)
    } catch (e: Exception) {
        null
    }

    @Volatile private var transcodeAllowed: Boolean? = null

    /** Kullanıcının sunucu ilkesi (Policy) video dönüştürmeye izin veriyor mu? Okunamazsa izinli sayılır. */
    suspend fun canTranscode(): Boolean {
        transcodeAllowed?.let { return it }
        val ok = try {
            val o = JSONObject(fetch { uid -> "/Users/$uid" })
            o.optJSONObject("Policy")?.optBoolean("EnableVideoPlaybackTranscoding", true) ?: true
        } catch (e: Exception) {
            return true   // belirsizse önbelleğe yazma, bir sonraki seferde tekrar dene
        }
        transcodeAllowed = ok
        return ok
    }

    /** Sunucuda H.264/AAC HLS'e çevirerek verilen bit hızında akış adresi. */
    fun transcodeUrl(id: String, videoBitrate: Long, maxHeight: Int, audioIndex: Int?): String {
        val sb = StringBuilder("$base/Videos/$id/master.m3u8?MediaSourceId=$id&api_key=${token.orEmpty()}")
        sb.append("&DeviceId=").append(deviceId)
        sb.append("&PlaySessionId=").append(java.util.UUID.randomUUID().toString().replace("-", ""))
        sb.append("&VideoCodec=h264&AudioCodec=aac&AudioBitrate=192000")
        sb.append("&VideoBitrate=").append(videoBitrate)
        sb.append("&MaxStreamingBitrate=").append(videoBitrate + 192000)
        sb.append("&MaxHeight=").append(maxHeight)
        sb.append("&MaxAudioChannels=2&TranscodingMaxAudioChannels=2")
        sb.append("&SegmentContainer=ts&MinSegments=1&BreakOnNonKeyFrames=true")
        if (audioIndex != null) sb.append("&AudioStreamIndex=").append(audioIndex)
        return sb.toString()
    }

    /**
     * Çevrilen akışı VLC'ye vermeden önce sunucuya sorar: ana liste ve ilk çeviri listesi gelebiliyor mu?
     * Başarılıysa null, değilse sunucunun verdiği kısa gerekçe (HTTP kodu + mesaj).
     */
    suspend fun checkTranscode(url: String): String? = withContext(Dispatchers.IO) {
        val c = client.newBuilder().callTimeout(25, TimeUnit.SECONDS).build()
        fun get(u: String): Pair<Int, String> {
            val req = Request.Builder().url(u).header("User-Agent", "TuffStream/1.0.17").build()
            return c.newCall(req).execute().use { r -> r.code to (r.body?.string().orEmpty()) }
        }
        fun why(code: Int, body: String): String {
            val t = body.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim().take(120)
            return "HTTP $code" + if (t.isEmpty()) "" else " - $t"
        }
        try {
            val (code, body) = get(url)
            if (code !in 200..299) return@withContext why(code, body)
            if (!body.trimStart().startsWith("#EXTM3U")) return@withContext "Not an HLS playlist"
            // İlk çeviri listesini de iste: ffmpeg'i başlatır, başlayamıyorsa burada hata görünür
            val variant = body.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith("#") }
            if (variant != null) {
                val vu = if (variant.startsWith("http")) variant else url.substringBefore("master.m3u8") + variant
                val (vc, vb) = get(vu)
                if (vc !in 200..299) return@withContext why(vc, vb)
            }
            null
        } catch (e: Exception) {
            (e.message ?: e.javaClass.simpleName).take(120)
        }
    }

    /** Metin altyazıyı SRT olarak verir (çevrilmiş akışta oynatıcıya dışarıdan eklenir). */
    fun subtitleUrl(id: String, index: Int) =
        "$base/Videos/$id/$id/Subtitles/$index/0/Stream.srt?api_key=${token.orEmpty()}"

    /** Dosyanın ortasından ~1.5 MB okuyup bağlantı hızını (bit/sn) ölçer. Başarısızsa 0. */
    suspend fun probeBps(url: String, timeoutMs: Long = 4000): Long = withContext(Dispatchers.IO) {
        val c = client.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        suspend fun once(range: String): Long {
            val req = Request.Builder().url(url).header("Range", range).header("User-Agent", "TuffStream/1.0.17").build()
            return try {
                c.newCall(req).execute().use { r ->
                    if (r.code != 206 && r.code != 200) return@use 0L
                    val src = r.body?.source() ?: return@use 0L
                    val buf = ByteArray(64 * 1024)
                    val t0 = System.nanoTime()
                    var got = 0L
                    val input = src.inputStream()
                    while (got < 1_500_000L) {
                        val n = input.read(buf)
                        if (n < 0) break
                        got += n
                    }
                    val sec = (System.nanoTime() - t0) / 1e9
                    if (got < 200_000L || sec <= 0.0) 0L else (got * 8 / sec).toLong()
                }
            } catch (e: Exception) { 0L }
        }
        val mid = once("bytes=20000000-21500000")
        if (mid > 0) mid else once("bytes=0-1500000")
    }
}

class JfStream(val index: Int, val label: String, val text: Boolean)
class JfMedia(val bitrate: Long, val height: Int, val audios: List<JfStream>, val subs: List<JfStream>)
