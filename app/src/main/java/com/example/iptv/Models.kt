package com.example.iptv

enum class ContentType {
    LIVE, MOVIE, SERIES, MUSIC;

    val title: String
        get() = when (this) {
            LIVE -> L.t("Canlı TV", "Live TV")
            MOVIE -> L.t("Filmler", "Movies")
            SERIES -> L.t("Diziler", "Series")
            MUSIC -> L.t("Müzik", "Music")
        }
}

data class Category(val id: String, val name: String)

data class Item(
    val id: String,
    val name: String,
    val icon: String?,
    val ext: String,
    val categoryId: String,
    val rating: String?,
    val catIds: List<String> = emptyList(),
    val overview: String? = null,
    val epgId: String? = null,
    val imdbId: String? = null
)

data class Episode(val id: String, val title: String, val season: Int, val num: Int, val ext: String)

data class SeriesInfo(val plot: String?, val episodes: List<Episode>)

enum class BackendType(val label: String) { XTREAM("IPTV"), JELLYFIN("Jellyfin"), M3U("M3U") }

data class Account(
    val id: String,
    val name: String,
    val server: String,
    val user: String,
    val pass: String,
    val type: BackendType = BackendType.XTREAM
)

enum class ThemeMode {
    GLASS, RED, YELLOW, AMOLED, LIGHT, SYSTEM;

    val label: String
        get() = when (this) {
            GLASS -> "Purple"
            RED -> "Red"
            YELLOW -> "Gold"
            AMOLED -> L.t("Koyu (AMOLED)", "Dark (AMOLED)")
            LIGHT -> L.t("Açık", "Light")
            SYSTEM -> L.t("Sistem", "System")
        }
}

/** Müzik parçası (Jellyfin). */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val number: Int,
    val disc: Int,
    val cover: String?
)

data class Content(val categories: List<Category>, val items: List<Item>)

/** Hem Xtream Codes hem Jellyfin için ortak arayüz. */
interface Backend {
    val base: String
    val types: List<ContentType>
    suspend fun authenticate()
    suspend fun refresh() {}
    suspend fun loadContent(type: ContentType): Content
    suspend fun seriesInfo(item: Item): SeriesInfo
    /** Canlı kanal program rehberi (desteklemeyen kaynaklarda boş) */
    suspend fun epg(item: Item): List<EpgEntry> = emptyList()
    fun liveUrl(item: Item): String
    fun movieUrl(item: Item): String
    fun episodeUrl(ep: Episode): String
    /** Albüm parçaları (yalnızca Jellyfin müzik kütüphanesi) */
    suspend fun albumTracks(item: Item): List<Track> = emptyList()
    fun audioUrl(trackId: String): String = ""
}

/**
 * Adres şemasız yazıldıysa: alan adı (port yok) -> https (reverse proxy / 443); IP, yerel ağ adresi
 * ya da açık port varsa -> http. Yanlış çıkarsa girişte öteki şema otomatik denenir.
 */
fun normalizeServer(server: String): String {
    val t = server.trim().trimEnd('/')
    if (t.startsWith("http://", true) || t.startsWith("https://", true)) return t
    val host = t.substringBefore('/').substringBefore(':')
    val hasPort = t.substringBefore('/').contains(':')
    val local = Regex("^(10\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.|127\\.|\\d+\\.\\d+\\.\\d+\\.\\d+$)").containsMatchIn(host) ||
        host.equals("localhost", true) || host.endsWith(".local", true) || !host.contains('.')
    return if (hasPort || local) "http://$t" else "https://$t"
}

fun hasScheme(server: String): Boolean =
    server.trim().let { it.startsWith("http://", true) || it.startsWith("https://", true) }
