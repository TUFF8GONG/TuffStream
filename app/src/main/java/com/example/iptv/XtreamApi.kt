package com.example.iptv

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")

class XtreamApi(server: String, val user: String, val pass: String) : Backend {

    override val base: String = normalizeServer(server)
    override val types: List<ContentType> = ContentType.values().filter { it != ContentType.MUSIC }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private fun get(action: String?, extra: String = ""): String {
        val url = buildString {
            append(base).append("/player_api.php?username=")
            append(URLEncoder.encode(user, "UTF-8"))
            append("&password=").append(URLEncoder.encode(pass, "UTF-8"))
            if (action != null) append("&action=").append(action)
            append(extra)
        }
        val req = Request.Builder().url(url).header("User-Agent", "IPTVApp/1.0").build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error(L.t("Sunucu hatası: HTTP {0}", "Server error: HTTP {0}", r.code))
            return r.body?.string() ?: error(L.t("Sunucudan boş yanıt geldi", "Empty response from server"))
        }
    }

    override suspend fun authenticate(): Unit = withContext(Dispatchers.IO) {
        val ui = JSONObject(get(null)).optJSONObject("user_info")
            ?: error(L.t("Geçersiz sunucu yanıtı", "Invalid server response"))
        if (ui.str("auth") != "1") error(L.t("Kullanıcı adı veya şifre hatalı", "Wrong username or password"))
        val status = ui.str("status")
        if (status.isNotEmpty() && !status.equals("Active", true)) error(L.t("Hesap durumu: {0}", "Account status: {0}", status))
    }

    override suspend fun epg(item: Item): List<EpgEntry> = withContext(Dispatchers.IO) {
        val o = JSONObject(get("get_short_epg", "&stream_id=" + URLEncoder.encode(item.id, "UTF-8") + "&limit=8"))
        val arr = o.optJSONArray("epg_listings") ?: return@withContext emptyList()
        fun dec(t: String): String = try {
            String(android.util.Base64.decode(t, android.util.Base64.DEFAULT), Charsets.UTF_8).ifBlank { t }
        } catch (_: Exception) {
            t
        }
        val out = ArrayList<EpgEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            val s = e.str("start_timestamp").toLongOrNull() ?: continue
            val en = e.str("stop_timestamp").toLongOrNull() ?: continue
            out.add(EpgEntry(dec(e.str("title")), s * 1000, en * 1000))
        }
        out
    }

    suspend fun categories(type: ContentType): List<Category> = withContext(Dispatchers.IO) {
        val action = when (type) {
            ContentType.LIVE -> "get_live_categories"
            ContentType.MOVIE -> "get_vod_categories"
            ContentType.SERIES -> "get_series_categories"
            ContentType.MUSIC -> error("unsupported")
        }
        val arr = JSONArray(get(action))
        List(arr.length()) {
            val o = arr.getJSONObject(it)
            Category(o.str("category_id"), o.str("category_name"))
        }
    }

    suspend fun items(type: ContentType): List<Item> = withContext(Dispatchers.IO) {
        val action = when (type) {
            ContentType.LIVE -> "get_live_streams"
            ContentType.MOVIE -> "get_vod_streams"
            ContentType.SERIES -> "get_series"
            ContentType.MUSIC -> error("unsupported")
        }
        val arr = JSONArray(get(action))
        List(arr.length()) {
            val o = arr.getJSONObject(it)
            when (type) {
                ContentType.SERIES -> Item(
                    o.str("series_id"), o.str("name"),
                    o.str("cover").ifEmpty { null }, "", o.str("category_id"),
                    o.str("rating").ifEmpty { null }
                )
                else -> Item(
                    o.str("stream_id"), o.str("name"),
                    o.str("stream_icon").ifEmpty { null },
                    o.str("container_extension").ifEmpty { "mp4" },
                    o.str("category_id"),
                    o.str("rating").ifEmpty { null },
                    epgId = o.str("epg_channel_id").ifEmpty { null }
                )
            }
        }
    }

    override suspend fun loadContent(type: ContentType): Content = coroutineScope {
        val c = async { categories(type) }
        val i = async { items(type) }
        Content(c.await(), i.await())
    }

    override suspend fun seriesInfo(item: Item): SeriesInfo = withContext(Dispatchers.IO) {
        val seriesId = item.id
        val root = JSONObject(get("get_series_info", "&series_id=$seriesId"))
        val plot = root.optJSONObject("info")?.str("plot")?.ifEmpty { null }
        val list = mutableListOf<Episode>()

        fun addEpisodes(arr: JSONArray, seasonFallback: Int) {
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                list += Episode(
                    id = e.str("id"),
                    title = e.str("title").ifEmpty { L.t("Bölüm {0}", "Episode {0}", e.optInt("episode_num", i + 1)) },
                    season = e.optInt("season", seasonFallback),
                    num = e.optInt("episode_num", i + 1),
                    ext = e.str("container_extension").ifEmpty { "mp4" }
                )
            }
        }

        when (val eps = root.opt("episodes")) {
            is JSONObject -> eps.keys().forEach { k ->
                eps.optJSONArray(k)?.let { addEpisodes(it, k.toIntOrNull() ?: 1) }
            }
            is JSONArray -> for (i in 0 until eps.length()) {
                eps.optJSONArray(i)?.let { addEpisodes(it, i + 1) }
            }
        }
        SeriesInfo(plot, list.sortedWith(compareBy({ it.season }, { it.num })))
    }

    override fun liveUrl(item: Item) = "$base/live/${Uri.encode(user)}/${Uri.encode(pass)}/${item.id}.ts"
    override fun movieUrl(item: Item) = "$base/movie/${Uri.encode(user)}/${Uri.encode(pass)}/${item.id}.${item.ext}"
    override fun episodeUrl(ep: Episode) = "$base/series/${Uri.encode(user)}/${Uri.encode(pass)}/${ep.id}.${ep.ext}"
}
