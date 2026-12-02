package com.example.iptv

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * M3U / M3U8 oynatma listesi. Kaynak bir http(s) bağlantısı ya da uygulama klasörüne kopyalanmış
 * bir dosyadır ("file:ad.m3u"). Girişler canlı / film / dizi olarak sınıflandırılır.
 */
class M3uApi(private val context: Context, source: String) : Backend {

    override val base: String = source
    override val types: List<ContentType> = ContentType.values().filter { it != ContentType.MUSIC }

    private class Parsed(
        val content: Map<ContentType, Content>,
        val urls: Map<String, String>,
        val episodes: Map<String, List<Episode>>
    )

    private class SeriesAcc(val id: String, val name: String, var logo: String?, val group: String) {
        val eps = ArrayList<Episode>()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private fun isRemote(): Boolean =
        base.startsWith("http://", ignoreCase = true) || base.startsWith("https://", ignoreCase = true)

    private fun <T> withReader(block: (BufferedReader) -> T): T {
        if (isRemote()) {
            val req = Request.Builder().url(base).header("User-Agent", "IPTVApp/1.0").build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) error(L.t("Sunucu hatası: HTTP {0}", "Server error: HTTP {0}", r.code))
                val body = r.body ?: error(L.t("Sunucudan boş yanıt geldi", "Empty response from server"))
                return BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8), 1 shl 16).use(block)
            }
        } else {
            val f = File(context.filesDir, base.removePrefix("file:"))
            if (!f.exists()) error(L.t("Dosya okunamadı", "Couldn't read the file"))
            return f.bufferedReader(Charsets.UTF_8).use(block)
        }
    }

    // ---------- ayrıştırma ----------

    private val attrRegex = Regex("([\\w\\-]+)=\"([^\"]*)\"")
    private val seriesRegex = Regex(
        "^(.*?)[\\s._\\-]*[Ss](\\d{1,3})[\\s._\\-]*[Ee](\\d{1,4})\\b.*$",
        RegexOption.DOT_MATCHES_ALL
    )
    private val videoExt = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "mpg", "mpeg", "m4v", "webm")

    private fun hex(bytes: ByteArray, n: Int): String {
        val digits = "0123456789abcdef"
        val sb = StringBuilder(n * 2)
        for (i in 0 until n) {
            val v = bytes[i].toInt() and 0xff
            sb.append(digits[v shr 4]).append(digits[v and 0x0f])
        }
        return sb.toString()
    }

    private fun md5(s: String): ByteArray = MessageDigest.getInstance("MD5").digest(s.toByteArray())

    private fun classify(url: String, name: String): ContentType {
        val u = url.lowercase().substringBefore('?')
        if ("/series/" in u) return ContentType.SERIES
        if ("/movie/" in u) return ContentType.MOVIE
        if ("/live/" in u) return ContentType.LIVE
        val last = u.substringAfterLast('/')
        val ext = if ('.' in last) last.substringAfterLast('.') else ""
        if (ext in videoExt) {
            return if (seriesRegex.matches(name)) ContentType.SERIES else ContentType.MOVIE
        }
        return ContentType.LIVE
    }

    private fun parse(reader: BufferedReader): Parsed {
        val urls = HashMap<String, String>()
        val used = HashSet<String>()
        val live = ArrayList<Item>()
        val movies = ArrayList<Item>()
        val seriesAcc = LinkedHashMap<String, SeriesAcc>()
        val liveGroups = LinkedHashSet<String>()
        val movieGroups = LinkedHashSet<String>()
        val seriesGroups = LinkedHashSet<String>()

        fun uniqueId(seed: String): String {
            val base0 = hex(md5(seed), 8)
            if (used.add(base0)) return base0
            var n = 2
            while (!used.add("$base0-$n")) n++
            return "$base0-$n"
        }

        var name: String? = null
        var logo: String? = null
        var group = ""
        var tvgId: String? = null
        var extGroup = ""

        while (true) {
            val raw = reader.readLine() ?: break
            val s = raw.trim()
            if (s.isEmpty()) continue
            if (s.startsWith("#EXTINF", ignoreCase = true)) {
                val attrs = HashMap<String, String>()
                attrRegex.findAll(s).forEach { attrs[it.groupValues[1].lowercase()] = it.groupValues[2] }
                val lastQuote = s.lastIndexOf('"')
                val comma = s.indexOf(',', if (lastQuote >= 0) lastQuote else 0)
                var n = if (comma >= 0) s.substring(comma + 1).trim() else ""
                if (n.isEmpty()) n = attrs["tvg-name"].orEmpty()
                name = n
                logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                group = attrs["group-title"]?.trim().orEmpty()
                tvgId = attrs["tvg-id"]?.trim()?.takeIf { it.isNotEmpty() }
                continue
            }
            if (s.startsWith("#EXTGRP:", ignoreCase = true)) {
                extGroup = s.substringAfter(':').trim()
                continue
            }
            if (s.startsWith("#")) continue

            // Adres satırı
            val title = (name ?: "").trim().ifEmpty { s.substringAfterLast('/').substringBefore('?') }
            val g = if (group.isNotEmpty()) group else extGroup
            val type = classify(s, title)
            when (type) {
                ContentType.LIVE -> {
                    val id = uniqueId(s)
                    urls[id] = s
                    if (g.isNotEmpty()) liveGroups.add(g)
                    live.add(Item(id, title, logo, "", g, null, epgId = tvgId))
                }
                ContentType.MOVIE -> {
                    val id = uniqueId(s)
                    urls[id] = s
                    if (g.isNotEmpty()) movieGroups.add(g)
                    movies.add(Item(id, title, logo, "", g, null))
                }
                ContentType.MUSIC -> {}
                ContentType.SERIES -> {
                    val m = seriesRegex.matchEntire(title)
                    val seriesName = (m?.groupValues?.get(1) ?: title).trim(' ', '-', '.', '_').ifEmpty { title }
                    val key = seriesName.lowercase()
                    val acc = seriesAcc.getOrPut(key) {
                        if (g.isNotEmpty()) seriesGroups.add(g)
                        SeriesAcc("s" + hex(md5(key), 6), seriesName, logo, g)
                    }
                    if (acc.logo == null) acc.logo = logo
                    val season = m?.groupValues?.get(2)?.toIntOrNull() ?: 1
                    val num = m?.groupValues?.get(3)?.toIntOrNull() ?: (acc.eps.size + 1)
                    val epId = uniqueId(s)
                    urls[epId] = s
                    acc.eps.add(Episode(epId, title, season, num, ""))
                }
            }
        }

        val seriesItems = seriesAcc.values.map { Item(it.id, it.name, it.logo, "", it.group, null) }
        val content = mapOf(
            ContentType.LIVE to Content(liveGroups.map { Category(it, it) }, live),
            ContentType.MOVIE to Content(movieGroups.map { Category(it, it) }, movies),
            ContentType.SERIES to Content(seriesGroups.map { Category(it, it) }, seriesItems)
        )
        val episodes = seriesAcc.values.associate { acc ->
            acc.id to acc.eps.sortedWith(compareBy({ it.season }, { it.num }))
        }
        return Parsed(content, urls, episodes)
    }

    private fun ensureParsed(force: Boolean = false): Parsed = synchronized(lock) {
        val c = cache
        if (!force && c != null && c.first == base) return c.second
        val p = withReader { parse(it) }
        cache = base to p
        p
    }

    // ---------- Backend ----------

    override suspend fun authenticate(): Unit = withContext(Dispatchers.IO) {
        val p = ensureParsed(force = true)
        val total = p.content.values.sumOf { it.items.size }
        if (total == 0) error(L.t("Liste boş ya da geçersiz", "Playlist is empty or invalid"))
    }

    override suspend fun refresh() {
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                if (cache?.first == base) {
                    cache = null
                }
            }
        }
    }

    override suspend fun loadContent(type: ContentType): Content = withContext(Dispatchers.IO) {
        ensureParsed().content[type] ?: Content(emptyList(), emptyList())
    }

    override suspend fun seriesInfo(item: Item): SeriesInfo = withContext(Dispatchers.IO) {
        SeriesInfo(null, ensureParsed().episodes[item.id].orEmpty())
    }

    override fun liveUrl(item: Item): String = cache?.second?.urls?.get(item.id).orEmpty()
    override fun movieUrl(item: Item): String = cache?.second?.urls?.get(item.id).orEmpty()
    override fun episodeUrl(ep: Episode): String = cache?.second?.urls?.get(ep.id).orEmpty()

    private companion object {
        val lock = Any()
        var cache: Pair<String, Parsed>? = null
    }
}
