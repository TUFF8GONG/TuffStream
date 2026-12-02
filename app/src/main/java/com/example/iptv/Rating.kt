package com.example.iptv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Film/dizi IMDb puanı (anahtarsız, Cinemeta kataloğu). Jellyfin'de IMDb kimliği varsa doğrudan, yoksa ada göre aranır.
 * Hız kuralları Artwork ile aynı: yalnızca ekrandaki öğe, 400 ms bekleme, en çok 3 eşzamanlı istek, kalıcı önbellek
 * (bulunamadı da saklanır), hepsi arka planda; ağ hatasında önbelleğe yazılmaz.
 */
object Ratings {
    private val mem = ConcurrentHashMap<String, String>() // anahtar -> puan ("" = yok)
    private val sem = Semaphore(3)
    @Volatile private var prefs: android.content.SharedPreferences? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("ratings", Context.MODE_PRIVATE)
        prefs = p
        p.all.forEach { (k, v) -> if (v is String) mem[k] = if (v == "-") "" else v }
    }

    private fun key(type: ContentType, item: Item): String? {
        item.imdbId?.let { return "i:$it" }
        val q = Artwork.clean(item.name)
        val n = Artwork.norm(q.title)
        if (n.length < 2) return null
        return (if (type == ContentType.MOVIE) "m:" else "s:") + n + ":" + (q.year ?: "")
    }

    /** Bellekte varsa puan ("" = yok), yoksa null. */
    fun peek(type: ContentType, item: Item): String? = key(type, item)?.let { mem[it] }

    private fun get(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", "TuffStream/1.0").header("Accept", "application/json").build()
        client.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body?.string()
        }
    }

    private fun fmt(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() && it.toDoubleOrNull() != null }

    private fun byId(kind: String, id: String): String? {
        val body = get("https://v3-cinemeta.strem.io/meta/$kind/$id.json") ?: return null
        return fmt(JSONObject(body).optJSONObject("meta")?.optString("imdbRating"))
    }

    private fun search(kind: String, title: String, year: Int?): String? {
        val enc = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
        val body = get("https://v3-cinemeta.strem.io/catalog/$kind/top/search=$enc.json") ?: return null
        val arr = JSONObject(body).optJSONArray("metas") ?: return null
        for (i in 0 until minOf(arr.length(), 8)) {
            val o = arr.optJSONObject(i) ?: continue
            if (!Artwork.similar(o.optString("name"), title)) continue
            val yr = o.optString("releaseInfo").take(4).toIntOrNull() ?: o.optString("year").take(4).toIntOrNull()
            if (year != null && yr != null && kotlin.math.abs(yr - year) > 1) continue
            val r = fmt(o.optString("imdbRating")) ?: o.optString("imdb_id").takeIf { it.startsWith("tt") }?.let { byId(kind, it) }
            if (r != null) return r
        }
        return null
    }

    suspend fun fetch(ctx: Context, type: ContentType, item: Item): String? = withContext(Dispatchers.IO) {
        if (type == ContentType.LIVE || type == ContentType.MUSIC) return@withContext null
        init(ctx)
        val k = key(type, item) ?: return@withContext null
        mem[k]?.let { return@withContext it.ifEmpty { null } }
        val kind = if (type == ContentType.MOVIE) "movie" else "series"
        val result = try {
            sem.withPermit {
                if (item.imdbId != null) byId(kind, item.imdbId)
                else { val q = Artwork.clean(item.name); search(kind, q.title, q.year) }
            }
        } catch (_: IOException) {
            return@withContext null
        } catch (_: Exception) {
            null
        }
        mem[k] = result ?: ""
        prefs?.edit()?.putString(k, result ?: "-")?.apply()
        result
    }
}

/** Ekrandaki öğenin IMDb puanı (bulunana kadar null). */
@Composable
fun rememberImdb(item: Item, type: ContentType): String? {
    if (type == ContentType.LIVE || type == ContentType.MUSIC) return null
    val ctx = LocalContext.current.applicationContext
    val known = remember(item.id, type) { Ratings.peek(type, item) }
    val st = produceState<String?>(known?.ifEmpty { null }, item.id, type) {
        if (known == null) {
            delay(400) // hızlı kaydırmada iptal olur, istek gitmez
            value = Ratings.fetch(ctx, type, item)
        }
    }
    return st.value
}

/** Sarı "IMDb" etiketi + puan. */
@Composable
fun ImdbBadge(rating: String, modifier: Modifier = Modifier, big: Boolean = false) {
    val fs = if (big) 13.sp else 10.sp
    Row(
        modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.62f))
            .padding(horizontal = if (big) 6.dp else 4.dp, vertical = if (big) 3.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "IMDb", fontSize = fs, fontWeight = FontWeight.ExtraBold, color = Color.Black,
            modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(Color(0xFFF5C518)).padding(horizontal = 3.dp)
        )
        Text(rating, fontSize = fs, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(start = 4.dp))
    }
}
