package com.example.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class Match(
    val id: String,
    val timeMs: Long,
    val home: String,
    val away: String,
    val homeLogo: String?,
    val awayLogo: String?,
    val homeScore: String?,
    val awayScore: String?,
    /** pre | in | post */
    val state: String,
    val clock: String,
    val leagueName: String,
    val channels: List<String>,
    /** Kullanıcının seçtiği ana lig mi (tüm maçlar gösterilir) */
    val isMain: Boolean,
    /** Çok günlü etkinlikler (tenis turnuvası, F1 hafta sonu) için bitiş zamanı */
    val endMs: Long = 0L
)

class Sport(val key: String, val path: String, val name: String, val single: Boolean = false, val custom: Boolean = false)

class FbLeague(val slug: String, val name: String)

class Club(val label: String, val keys: List<String>, val exact: Boolean = false)

/**
 * Günün maçları. Veri: ESPN'in herkese açık (resmi olmayan) skor servisi.
 * Yayıncı: Türkiye için 2026-27 yayın haklarına göre lig bazında eşlenir; diğer ülkelerde ESPN'in verdiği yayıncı bilgisi (varsa) gösterilir.
 */
object Football {
    private class Src(val slug: String, val name: String)

    /** Ana lig olarak seçilebilen ligler */
    val leagues = listOf(
        FbLeague("tur.1", "Trendyol Süper Lig"),
        FbLeague("eng.1", "Premier League"),
        FbLeague("esp.1", "LaLiga"),
        FbLeague("ger.1", "Bundesliga"),
        FbLeague("ita.1", "Serie A"),
        FbLeague("fra.1", "Ligue 1"),
        FbLeague("ned.1", "Eredivisie"),
        FbLeague("por.1", "Primeira Liga"),
        FbLeague("sco.1", "Scottish Premiership"),
        FbLeague("bel.1", "Belgian Pro League"),
        FbLeague("bra.1", "Brasileirão"),
        FbLeague("arg.1", "Liga Profesional"),
        FbLeague("usa.1", "MLS"),
        FbLeague("mex.1", "Liga MX")
    )

    private val cups = listOf(
        Src("uefa.champions", "UEFA Champions League"),
        Src("uefa.europa", "UEFA Europa League"),
        Src("uefa.europa.conf", "UEFA Conference League"),
        Src("eng.fa", "FA Cup"),
        Src("eng.league_cup", "EFL Cup"),
        Src("esp.copa_del_rey", "Copa del Rey"),
        Src("ger.dfb_pokal", "DFB-Pokal"),
        Src("ita.coppa_italia", "Coppa Italia"),
        Src("fra.coupe_de_france", "Coupe de France")
    )

    /** Hazır kulüp listesi (kullanıcı ayrıca kendi kulübünü yazabilir) */
    val presetClubs = listOf(
        Club("Real Madrid", listOf("real madrid")),
        Club("Barcelona", listOf("barcelona")),
        Club("Manchester United", listOf("manchester united")),
        Club("Manchester City", listOf("manchester city")),
        Club("Bayern Munich", listOf("bayern")),
        Club("Liverpool", listOf("liverpool")),
        Club("AC Milan", listOf("ac milan", "milan"), exact = true),
        Club("Inter Milan", listOf("inter milan", "internazionale", "inter"), exact = true),
        Club("Arsenal", listOf("arsenal")),
        Club("Paris Saint-Germain", listOf("paris saint-germain", "paris saint germain", "psg")),
        Club("Galatasaray", listOf("galatasaray")),
        Club("Fenerbahçe", listOf("fenerbah")),
        Club("Beşiktaş", listOf("be\u015fikta\u015f", "besiktas")),
        Club("Trabzonspor", listOf("trabzonspor")),
        Club("Chelsea", listOf("chelsea")),
        Club("Tottenham", listOf("tottenham")),
        Club("Juventus", listOf("juventus")),
        Club("Napoli", listOf("napoli")),
        Club("Atlético Madrid", listOf("atl\u00e9tico madrid", "atletico madrid")),
        Club("Borussia Dortmund", listOf("borussia dortmund", "dortmund")),
        Club("Bayer Leverkusen", listOf("leverkusen")),
        Club("Ajax", listOf("ajax")),
        Club("Benfica", listOf("benfica")),
        Club("Porto", listOf("porto"), exact = true)
    )

    val defaultClubs = presetClubs.take(10).map { it.label }

    private fun clubFor(label: String): Club =
        presetClubs.firstOrNull { it.label == label } ?: Club(label, listOf(label.lowercase().trim()))

    private fun isSelected(team: String, clubs: List<String>): Boolean {
        val n = team.lowercase().trim()
        return clubs.any { lb ->
            val c = clubFor(lb)
            c.keys.any { k -> if (c.exact) n == k else n.contains(k) }
        }
    }

    /** Cihaz bölgesi: operatör ağı (izin gerekmez) -> bölge ayarı -> dil tahmini */
    fun detectCountry(context: android.content.Context): String {
        try {
            val tm = context.getSystemService(android.content.Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
            val net = tm?.networkCountryIso.orEmpty()
            if (net.length == 2) return net.uppercase()
        } catch (_: Exception) {
        }
        val loc = Locale.getDefault()
        if (loc.country.length == 2) return loc.country.uppercase()
        return when (loc.language) {
            "tr" -> "TR"; "es" -> "ES"; "de" -> "DE"; "fr" -> "FR"; "it" -> "IT"; "pt" -> "PT"; "nl" -> "NL"
            "ja" -> "JP"; "ko" -> "KR"; "ar" -> "SA"; "ru" -> "RU"; "en" -> "GB"
            else -> ""
        }
    }

    fun defaultLeague(country: String): String = when (country) {
        "TR" -> "tur.1"; "GB" -> "eng.1"; "ES" -> "esp.1"; "DE" -> "ger.1"; "IT" -> "ita.1"; "FR" -> "fra.1"
        "NL" -> "ned.1"; "PT" -> "por.1"; "BE" -> "bel.1"; "BR" -> "bra.1"; "AR" -> "arg.1"; "US" -> "usa.1"; "MX" -> "mex.1"
        else -> "tur.1"
    }

    /** Türkiye 2026-27 yayın hakları (lig bazında) */
    private fun turkeyChannel(slug: String): String? = when (slug) {
        "tur.1", "eng.1", "fra.1" -> "beIN Sports"
        "esp.1", "ger.1", "ita.1" -> "S Sport"
        "uefa.champions", "uefa.europa", "uefa.europa.conf" -> "TRT / tabii"
        else -> null
    }

    /** Kanal adından canlı TV kategorisi aramak için anahtar kelimeler */
    fun channelKeywords(channel: String): List<String> {
        val out = ArrayList<String>()
        channel.split("/").map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            val low = part.lowercase()
            when {
                "bein" in low -> out.add("bein")
                low == "s sport" || low == "ssport" -> { out.add("s sport"); out.add("ssport") }
                else -> out.add(low)
            }
        }
        return out
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Kanalın bulunduğu kategoriyi bulur (yoksa null). */
    fun findChannelCategory(cats: List<Category>, keywords: List<String>): Category? {
        val keys = keywords.map { norm(it) }.filter { it.isNotEmpty() }
        val hits = cats.filter { c -> val n = norm(c.name); keys.any { n.contains(it) } }
        if (hits.isEmpty()) return null
        fun trish(c: Category): Int {
            val up = c.name.uppercase()
            return if (up.startsWith("TR") || up.contains("TURK") || up.contains("TÜRK")) 0 else 1
        }
        return hits.sortedWith(compareBy({ trish(it) }, { it.name.length })).first()
    }

    /** "Diğer sporlar" bölümü: ABD'nin en çok izlenen sporları + dünya çapında popüler sporlar + F1 */
    val sports = listOf(
        Sport("nfl", "football/nfl", "NFL"),
        Sport("nba", "basketball/nba", "NBA"),
        Sport("euroleague", "", "EuroLeague", custom = true),
        Sport("mlb", "baseball/mlb", "MLB"),
        Sport("nhl", "hockey/nhl", "NHL"),
        Sport("ncaaf", "football/college-football", "College Football"),
        Sport("f1", "racing/f1", "Formula 1", single = true),
        Sport("atp", "tennis/atp", "Tennis · ATP", single = true),
        Sport("wta", "tennis/wta", "Tennis · WTA", single = true),
        Sport("cricket", "cricket", "Cricket")
    )

    val defaultSports: List<String> = sports.map { it.key }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** offset: 0 = bugün, 1 = yarın, -1 = dün */
    suspend fun fetchDay(offset: Int, mainSlug: String, clubs: List<String>, country: String): List<Match> = coroutineScope {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, offset)
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(cal.time)
        val sources = leagues.map { Src(it.slug, it.name) } + cups
        val results = sources.map { src ->
            async(Dispatchers.IO) { runCatching { fetchLeague(src, src.slug == mainSlug, clubs, country, date) } }
        }.awaitAll()
        if (results.all { it.isFailure }) {
            throw results.first().exceptionOrNull() ?: Exception("No data")
        }
        results.flatMap { it.getOrNull().orEmpty() }
            .sortedWith(compareBy({ it.timeMs }, { it.home }))
    }

    private fun fetchLeague(src: Src, isMain: Boolean, clubs: List<String>, country: String, date: String): List<Match> {
        val url = "https://site.api.espn.com/apis/site/v2/sports/soccer/${src.slug}/scoreboard?dates=$date"
        val req = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "TuffStream/1.0")
            .build()
        val text = client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            r.body?.string() ?: error("Empty response")
        }
        val events = JSONObject(text).optJSONArray("events") ?: return emptyList()
        val out = ArrayList<Match>()
        for (i in 0 until events.length()) {
            val e = events.optJSONObject(i) ?: continue
            val comp = e.optJSONArray("competitions")?.optJSONObject(0) ?: continue
            val competitors = comp.optJSONArray("competitors") ?: continue

            var home = ""; var away = ""
            var homeLogo: String? = null; var awayLogo: String? = null
            var homeScore: String? = null; var awayScore: String? = null
            for (j in 0 until competitors.length()) {
                val c = competitors.optJSONObject(j) ?: continue
                val team = c.optJSONObject("team")
                val nm = team?.optString("displayName").orEmpty()
                val logo = team?.optString("logo")?.takeIf { it.isNotBlank() }
                val score = c.optString("score").takeIf { it.isNotBlank() }
                if (c.optString("homeAway") == "away") {
                    away = nm; awayLogo = logo; awayScore = score
                } else {
                    home = nm; homeLogo = logo; homeScore = score
                }
            }
            if (home.isEmpty() || away.isEmpty()) continue
            if (!isMain && !isSelected(home, clubs) && !isSelected(away, clubs)) continue

            val status = e.optJSONObject("status") ?: comp.optJSONObject("status")
            val state = status?.optJSONObject("type")?.optString("state").orEmpty().ifEmpty { "pre" }
            val clock = status?.optString("displayClock").orEmpty()
            val time = parseDate(e.optString("date").ifEmpty { comp.optString("date") })

            val channels: List<String> = if (country == "TR") {
                listOfNotNull(turkeyChannel(src.slug))
            } else {
                espnBroadcasts(comp)
            }

            out.add(
                Match(
                    id = src.slug + ":" + e.optString("id"),
                    timeMs = time,
                    home = home, away = away,
                    homeLogo = homeLogo, awayLogo = awayLogo,
                    homeScore = if (state == "pre") null else homeScore,
                    awayScore = if (state == "pre") null else awayScore,
                    state = state,
                    clock = clock,
                    leagueName = src.name,
                    channels = channels,
                    isMain = isMain
                )
            )
        }
        return out
    }

    /** ESPN yayıncı bilgisi (varsa): broadcasts[].names ve geoBroadcasts[].media.shortName */
    private fun espnBroadcasts(comp: JSONObject): List<String> {
        val names = LinkedHashSet<String>()
        comp.optJSONArray("broadcasts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val ns = arr.optJSONObject(i)?.optJSONArray("names") ?: continue
                for (j in 0 until ns.length()) ns.optString(j).takeIf { it.isNotBlank() }?.let { names.add(it) }
            }
        }
        comp.optJSONArray("geoBroadcasts")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.optJSONObject("media")?.optString("shortName")?.takeIf { it.isNotBlank() }?.let { names.add(it) }
            }
        }
        return names.take(2)
    }

    /** Seçili günün (cihaz saatine göre) diğer spor etkinlikleri. ESPN tarihleri ABD saatine göre olduğundan iki gün sorgulanır. */
    suspend fun fetchOther(offset: Int, keys: Set<String>, country: String): List<Match> = coroutineScope {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, offset)
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis
        val end = start + 24L * 3600 * 1000
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("America/New_York")
        val dates = linkedSetOf(fmt.format(Date(start)), fmt.format(Date(end - 1)))
        val chosen = sports.filter { it.key in keys }
        val jobs = chosen.flatMap { sp -> if (sp.custom) listOf(sp to "") else dates.map { d -> sp to d } }.map { (sp, d) ->
            async(Dispatchers.IO) { runCatching { if (sp.custom) fetchEuroleague(sp, start, end) else fetchSport(sp, d, country) } }
        }.awaitAll()
        val order = chosen.map { it.name }
        jobs.flatMap { it.getOrNull().orEmpty() }
            .distinctBy { it.id }
            .filter { m ->
                if (m.endMs > 0) m.timeMs < end && m.endMs >= start
                else m.timeMs in start until end
            }
            .sortedWith(compareBy({ order.indexOf(it.leagueName) }, { it.timeMs }))
    }

    // ---- EuroLeague (erkekler): resmi Euroleague yayın servisi (ESPN'de yok). Alan adları esnek okunur. ----
    private var elCache: Pair<Long, List<Match>>? = null

    /** Son EuroLeague yükleme durumu (hata ayıklama / bilgi için ekranda gösterilir). */
    @Volatile var elStatus: String = ""

    private fun JSONObject.firstStr(vararg keys: String): String {
        for (k in keys) {
            if (has(k) && !isNull(k)) {
                val v = opt(k)
                if (v is JSONObject || v is org.json.JSONArray) continue
                val t = v.toString()
                if (t.isNotBlank() && t != "null") return t
            }
        }
        return ""
    }

    private val isoRe = Regex("(\\d{4})-(\\d{2})-(\\d{2})[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?(?:\\.\\d+)?\\s*(Z|[+-]\\d{2}:?\\d{2})?")

    private fun parseIso(s: String): Long {
        val m = isoRe.find(s) ?: return parseDate(s)
        return try {
            val g = m.groupValues
            val cal = java.util.GregorianCalendar(TimeZone.getTimeZone("UTC"))
            cal.clear()
            cal.set(g[1].toInt(), g[2].toInt() - 1, g[3].toInt(), g[4].toInt(), g[5].toInt(), g[6].ifEmpty { "0" }.toInt())
            var ms = cal.timeInMillis
            val z = g[7]
            if (z.isNotEmpty() && z != "Z") {
                val d = z.substring(1).replace(":", "")
                val off = (d.substring(0, 2).toInt() * 60 + d.substring(2, 4).toInt()) * 60_000L
                ms -= if (z[0] == '+') off else -off
            }
            ms
        } catch (_: Exception) {
            0L
        }
    }

    private fun teamName(o: JSONObject?): String {
        if (o == null) return ""
        val n = o.firstStr("name", "teamName", "clubName", "abbreviatedName", "shortName", "tvCode", "code", "alias")
        if (n.isNotEmpty()) return n
        return teamName(o.optJSONObject("club") ?: o.optJSONObject("team"))
    }

    private fun teamObj(g: JSONObject, vararg keys: String): JSONObject? {
        for (k in keys) g.optJSONObject(k)?.let { return it }
        return null
    }

    private fun elRequest(url: String): String {
        val req = Request.Builder().url(url)
            .header("Accept", "application/json").header("User-Agent", "TuffStream/1.0").build()
        return client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            r.body?.string() ?: error("Empty response")
        }
    }

    private fun gamesArray(text: String): Pair<org.json.JSONArray, Int>? {
        val t = text.trimStart()
        if (t.startsWith("[")) return org.json.JSONArray(text).let { it to it.length() }
        val root = JSONObject(text)
        val it = root.keys()
        while (it.hasNext()) {
            val k = it.next()
            val v = root.opt(k)
            if (v is org.json.JSONArray && v.length() > 0 && v.opt(0) is JSONObject) {
                return v to root.optInt("total", v.length())
            }
        }
        return null
    }

    /** Eski ama kararlı Euroleague v1 XML programı (yedek kaynak). Saatler Avrupa/Berlin. */
    private fun fetchElV1(sp: Sport, year: Int): List<Match> {
        val xml = elRequest("https://api-live.euroleague.net/v1/schedules?seasonCode=E$year")
        val fmt = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("Europe/Berlin")
        fun tag(b: String, n: String) =
            Regex("<$n>(.*?)</$n>", RegexOption.DOT_MATCHES_ALL).find(b)?.groupValues?.get(1)?.trim().orEmpty()
        val out = ArrayList<Match>()
        for (m in Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(xml)) {
            val b = m.groupValues[1]
            val date = tag(b, "date"); val time = tag(b, "startime").ifEmpty { "20:00" }
            val t = try { fmt.parse("$date $time")?.time ?: 0L } catch (_: Exception) { 0L }
            val hn = tag(b, "hometeam"); val an = tag(b, "awayteam")
            if (t == 0L || hn.isEmpty() || an.isEmpty()) continue
            val played = tag(b, "played").equals("true", true)
            val hs = tag(b, "homescore").takeIf { played && it.isNotEmpty() }
            val asc = tag(b, "awayscore").takeIf { played && it.isNotEmpty() }
            val id = tag(b, "gamecode").ifEmpty { "${out.size}" }
            out.add(Match("euroleague:v1:$id", t, hn, an, null, null, hs, asc, if (played) "post" else "pre", "", sp.name, emptyList(), false, 0L))
        }
        return out
    }

    private fun fetchEuroleague(sp: Sport, start: Long, end: Long): List<Match> {
        val now = System.currentTimeMillis()
        val cached = elCache
        val all: List<Match> = if (cached != null && now - cached.first < 5 * 60_000L) cached.second else {
            val cal = Calendar.getInstance()
            val year = if (cal.get(Calendar.MONTH) >= Calendar.AUGUST) cal.get(Calendar.YEAR) else cal.get(Calendar.YEAR) - 1
            val urls = listOf(
                "https://feeds.incrowdsports.com/provider/euroleague-feeds/v2/competitions/E/seasons/E$year/games?limit=1000",
                "https://api-live.euroleague.net/v2/competitions/E/seasons/E$year/games?limit=1000",
                "https://feeds.incrowdsports.com/provider/euroleague-feeds/v2/competitions/E/seasons/E$year/games",
                "https://api-live.euroleague.net/v2/competitions/E/seasons/E$year/games"
            )
            var found: Pair<org.json.JSONArray, Int>? = null
            var lastErr = ""
            var baseUrl = ""
            for (u in urls) {
                try {
                    val text = elRequest(u)
                    val arr = gamesArray(text)
                    if (arr != null) { found = arr; baseUrl = u; break }
                    lastErr = "no games array: " + text.take(120).replace('\n', ' ')
                } catch (e: Exception) {
                    lastErr = e.message ?: e.javaClass.simpleName
                }
            }
            if (found == null) {
                val v1 = try { fetchElV1(sp, year) } catch (e: Exception) { lastErr += " | v1: " + (e.message ?: e.javaClass.simpleName); emptyList() }
                if (v1.isEmpty()) { elStatus = lastErr; return emptyList() }
                elStatus = "${v1.size} games loaded (v1)"
                elCache = now to v1
                return v1.filter { it.timeMs in start until end }
            }
            var arr = found.first
            // Sayfalama varsa tüm sezonu iste
            if (found.second > arr.length()) {
                try {
                    gamesArray(elRequest("$baseUrl?limit=${found.second}"))?.let { arr = it.first }
                } catch (_: Exception) {
                }
            }
            val out = ArrayList<Match>()
            var noDate = 0; var noTeam = 0
            var sampleKeys = ""
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                if (i == 0) sampleKeys = g.keys().asSequence().take(14).joinToString(",")
                var ds = g.firstStr("date", "startDate", "utcDate", "gameDate", "localDate", "start", "dateTime")
                if (ds.length <= 10) {
                    val tm = g.firstStr("time", "startTime", "localTime", "startime")
                    if (ds.isNotEmpty() && tm.isNotEmpty()) ds = "${ds}T$tm"
                }
                val t = parseIso(ds)
                if (t == 0L) { noDate++; continue }
                val h = teamObj(g, "home", "homeTeam", "local", "homeClub", "localClub")
                val a = teamObj(g, "away", "awayTeam", "road", "awayClub", "roadClub")
                val hn = if (h != null) teamName(h) else g.firstStr("homeName", "homeTeamName", "hometeam")
                val an = if (a != null) teamName(a) else g.firstStr("awayName", "awayTeamName", "awayteam")
                if (hn.isEmpty() || an.isEmpty()) { noTeam++; continue }
                fun logo(o: JSONObject?): String? =
                    if (o == null) null
                    else (o.optJSONObject("images")?.firstStr("crest", "logo") ?: o.firstStr("logo", "crest", "image", "imageUrl"))
                        .takeIf { !it.isNullOrBlank() }
                val status = g.firstStr("status", "gameStatus").lowercase()
                val live = g.optBoolean("live", false) || status == "live" || status == "inprogress"
                val played = g.optBoolean("played", false) || status in setOf("result", "finished", "final", "played", "closed")
                val state = when { live -> "in"; played -> "post"; else -> "pre" }
                val hs = (h?.firstStr("score", "points", "finalScore") ?: g.firstStr("homeScore", "homePoints", "homescore")).takeIf { it.isNotEmpty() }
                val asc = (a?.firstStr("score", "points", "finalScore") ?: g.firstStr("awayScore", "awayPoints", "awayscore")).takeIf { it.isNotEmpty() }
                val gid = g.firstStr("id", "identifier", "gameCode", "code").ifEmpty { "$i" }
                out.add(
                    Match(
                        "euroleague:$gid", t, hn, an, logo(h), logo(a),
                        if (state == "pre") null else hs, if (state == "pre") null else asc,
                        state, "", sp.name, emptyList(), false, 0L
                    )
                )
            }
            if (out.isEmpty()) {
                val v1 = try { fetchElV1(sp, year) } catch (_: Exception) { emptyList() }
                if (v1.isNotEmpty()) {
                    elStatus = "${v1.size} games loaded (v1)"
                    elCache = now to v1
                    return v1.filter { it.timeMs in start until end }
                }
            }
            elStatus = if (out.isEmpty()) "0/${arr.length()} games parsed (noDate=$noDate, noTeam=$noTeam; keys: $sampleKeys)"
            else "${out.size} games loaded"
            elCache = now to out
            out
        }
        return all.filter { it.timeMs in start until end }
    }

    private fun fetchSport(sp: Sport, date: String, country: String): List<Match> {
        val url = "https://site.api.espn.com/apis/site/v2/sports/${sp.path}/scoreboard?dates=$date"
        val req = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "TuffStream/1.0")
            .build()
        val text = client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            r.body?.string() ?: error("Empty response")
        }
        val events = JSONObject(text).optJSONArray("events") ?: return emptyList()
        val out = ArrayList<Match>()
        for (i in 0 until events.length()) {
            val e = events.optJSONObject(i) ?: continue
            val comp = e.optJSONArray("competitions")?.optJSONObject(0)
            val status = e.optJSONObject("status") ?: comp?.optJSONObject("status")
            val state = status?.optJSONObject("type")?.optString("state").orEmpty().ifEmpty { "pre" }
            val clock = status?.optString("displayClock").orEmpty()
            val start = parseDate(e.optString("date"))
            val endMs = parseDate(e.optString("endDate"))
            val id = "${sp.key}:${e.optString("id")}"
            val channels: List<String> = if (country == "TR" || comp == null) emptyList() else espnBroadcasts(comp)
            if (sp.single) {
                val name = e.optString("shortName").ifEmpty { e.optString("name") }
                if (name.isEmpty()) continue
                out.add(Match(id, start, name, "", null, null, null, null, state, "", sp.name, channels, false, endMs))
                continue
            }
            val competitors = comp?.optJSONArray("competitors") ?: continue
            var home = ""; var away = ""
            var hl: String? = null; var al: String? = null
            var hs: String? = null; var aS: String? = null
            for (j in 0 until competitors.length()) {
                val c = competitors.optJSONObject(j) ?: continue
                val team = c.optJSONObject("team")
                val ath = c.optJSONObject("athlete")
                val nm = team?.optString("displayName").orEmpty().ifEmpty { ath?.optString("displayName").orEmpty() }
                val logo = team?.optString("logo")?.takeIf { it.isNotBlank() }
                val score = c.optString("score").takeIf { it.isNotBlank() }
                if (c.optString("homeAway") == "away") { away = nm; al = logo; aS = score }
                else { home = nm; hl = logo; hs = score }
            }
            if (home.isEmpty() || away.isEmpty()) continue
            out.add(
                Match(
                    id, start, home, away, hl, al,
                    if (state == "pre") null else hs, if (state == "pre") null else aS,
                    state, clock, sp.name, channels, false, 0L
                )
            )
        }
        return out
    }

    private fun parseDate(s: String): Long {
        val patterns = arrayOf("yyyy-MM-dd'T'HH:mm'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
        for (p in patterns) {
            try {
                val f = SimpleDateFormat(p, Locale.US)
                f.timeZone = TimeZone.getTimeZone("UTC")
                val d = f.parse(s)
                if (d != null) return d.time
            } catch (_: Exception) {
            }
        }
        return 0L
    }
}
