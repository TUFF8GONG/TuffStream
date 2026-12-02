package com.example.iptv

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Sağlayıcı logo/kapak vermediyse internetten bulur.
 *  - Canlı kanal: EPG rehber dosyasındaki kanal logosu (EpgGuide)
 *  - Film: iTunes Search (anahtarsız)   - Dizi: TVMaze (anahtarsız)
 * Hız kuralları: yalnızca ekranda görünen öğe için, 300 ms bekleyip (hızlı kaydırmada hiç istek atılmaz),
 * en çok 3 eşzamanlı istek, sonuç bellekte + diskte kalıcı önbellek (bulunamadı da kaydedilir), hepsi arka planda.
 */
object Artwork {
    private val mem = ConcurrentHashMap<String, String>() // anahtar -> adres ("" = bulunamadı)
    private val sem = Semaphore(3)
    @Volatile private var prefs: android.content.SharedPreferences? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /** Önbelleği diskten belleğe alır (arka planda çağrılmalı). */
    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("artwork", Context.MODE_PRIVATE)
        prefs = p
        p.all.forEach { (k, v) -> if (v is String) mem[k] = if (v == "-") "" else v }
    }

    private val reMarks = Regex("\\p{M}+")
    private val reNonAlnum = Regex("[^a-z0-9]+")
    private val rePrefix = Regex("^\\s*(\\[[^\\]]*\\]|\\([^)]*\\)|[A-Za-z]{2,3}\\s*[|:]\\s*)+")
    private val reYear = Regex("[(\\[]((?:19|20)\\d{2})[)\\]]")
    private val reJunk = Regex(
        "(?i)\\b(s\\d{1,2}\\s*e\\d{1,3}|\\d{3,4}p|4k|uhd|fhd|hdrip|webrip|web-dl|bluray|brrip|dvdrip|x26[45]|hevc|multi|dual|dublaj\\w*|altyaz\\w*|t[üu]rk[çc]e|vod)\\b.*$"
    )
    private val reSep = Regex("[._]+")

    internal fun norm(s: String): String {
        val t = Normalizer.normalize(s.lowercase(Locale.ROOT).replace('ı', 'i'), Normalizer.Form.NFD)
            .replace(reMarks, "")
        return t.replace(reNonAlnum, "")
    }

    internal class Q(val title: String, val year: Int?)

    internal fun clean(raw: String): Q {
        var t = raw
        t = t.replace(rePrefix, "")
        var year: Int? = null
        reYear.find(t)?.let {
            year = it.groupValues[1].toInt()
            t = t.replace(it.value, " ")
        }
        t = t.replace(reJunk, "")
        t = t.replace(reSep, " ").trim(' ', '-', '|', ':')
        return Q(t, year)
    }

    internal fun similar(a: String, b: String): Boolean {
        val x = norm(a); val y = norm(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        val shortLen = minOf(x.length, y.length); val longLen = maxOf(x.length, y.length)
        return (x.contains(y) || y.contains(x)) && shortLen.toFloat() / longLen >= 0.7f
    }

    private fun key(type: ContentType, item: Item): String? {
        val q = clean(item.name)
        val n = norm(q.title)
        if (n.length < 2) return null
        return when (type) {
            ContentType.LIVE -> "c:" + norm(item.name) + ":" + (item.epgId ?: "")
            ContentType.MOVIE -> "m:$n:${q.year ?: ""}"
            ContentType.SERIES -> "s:$n"
            ContentType.MUSIC -> "a:$n"
        }
    }

    /** Bellekte varsa: adres, ""=bulunamadı; yoksa null. Ana iş parçacığında güvenli (yalnızca bellek). */
    fun peek(type: ContentType, item: Item): String? = key(type, item)?.let { mem[it] }

    private fun get(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", "TuffStream/1.0").header("Accept", "application/json").build()
        client.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body?.string()
        }
    }

    private fun movie(q: Q): String? {
        val cc = Locale.getDefault().country.ifEmpty { "US" }
        for (store in listOf(cc, "US").distinct()) {
            val body = get("https://itunes.apple.com/search?media=movie&entity=movie&limit=6&country=$store&term=" +
                URLEncoder.encode(q.title, "UTF-8")) ?: continue
            val arr = JSONObject(body).optJSONArray("results") ?: JSONArray()
            var first: String? = null
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (!similar(o.optString("trackName"), q.title)) continue
                val art = o.optString("artworkUrl100").replace("100x100bb", "400x600bb").takeIf { it.isNotBlank() } ?: continue
                val yr = o.optString("releaseDate").take(4).toIntOrNull()
                if (q.year == null || yr == null || kotlin.math.abs(yr - q.year) <= 1) return art
                if (first == null) first = art
            }
            if (first != null && q.year == null) return first
        }
        return null
    }

    private fun series(q: Q): String? {
        val body = get("https://api.tvmaze.com/singlesearch/shows?q=" + URLEncoder.encode(q.title, "UTF-8")) ?: return null
        val o = JSONObject(body)
        if (!similar(o.optString("name"), q.title)) return null
        val img = o.optJSONObject("image") ?: return null
        return img.optString("original").ifBlank { img.optString("medium") }
            .replace("http://", "https://").takeIf { it.isNotBlank() }
    }

    /** Bulunan adres; bulunamazsa/ağ yoksa null. */
    suspend fun fetch(ctx: Context, type: ContentType, item: Item): String? = withContext(Dispatchers.IO) {
        if (type == ContentType.MUSIC) return@withContext null
        init(ctx)
        val k = key(type, item) ?: return@withContext null
        mem[k]?.let { return@withContext it.ifEmpty { null } }
        val q = clean(item.name)
        val result: String?
        if (type == ContentType.LIVE) {
            result = try { EpgGuide.logo(ctx, item.name, item.epgId) } catch (_: Exception) { null }
            if (result == null && !EpgGuide.hasGuide()) return@withContext null // rehber yok: kalıcı "yok" yazma
        } else {
            result = try {
                sem.withPermit { if (type == ContentType.MOVIE) movie(q) else series(q) }
            } catch (_: IOException) {
                return@withContext null // ağ hatası: önbelleğe yazma, sonra yine dene
            } catch (_: Exception) {
                null
            }
        }
        mem[k] = result ?: ""
        prefs?.edit()?.putString(k, result ?: "-")?.apply()
        result
    }
}

/** Sağlayıcının logosu/kapağı varsa onu, yoksa internetten bulunanı verir (bulunana kadar null). */
@Composable
fun rememberArt(item: Item, type: ContentType): String? {
    val base = item.icon
    if (!base.isNullOrBlank()) return base
    val ctx = LocalContext.current.applicationContext
    val known = remember(item.id, type) { Artwork.peek(type, item) }
    val st = produceState<String?>(known?.ifEmpty { null }, item.id, type) {
        if (known == null) {
            delay(300) // hızlı kaydırmada bu coroutine iptal olur, istek hiç gitmez
            value = Artwork.fetch(ctx, type, item)
        }
    }
    return st.value
}
