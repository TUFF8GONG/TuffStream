package com.example.iptv

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.text.Normalizer
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * Sunucu program rehberi vermediğinde ücretsiz XMLTV rehberinden (epgshare01) tamamlar.
 * Hız kuralları: her şey arka planda (IO), dosya akış halinde okunur, yalnızca yakın saatlerin programı tutulur,
 * sonuç diske küçük bir dizin olarak yazılır (sonraki açılışta ağ/ayrıştırma yok), yenileme en çok 12 saatte bir.
 */
object EpgGuide {
    private const val BASE = "https://epgshare01.online/epgshare01/"
    private const val MAX_AGE_MS = 12 * 3600_000L
    private const val FUTURE_MS = 26 * 3600_000L
    private const val PAST_MS = 2 * 3600_000L

    private val mutex = Mutex()
    private class Guide(
        val programs: Map<String, List<EpgEntry>>,
        val nameIndex: Map<String, String>, // normalize(ad/kimlik) -> kanal kimliği
        val icons: Map<String, String> // kanal kimliği -> logo adresi
    )
    private val guides = HashMap<String, Guide>()
    private val failedAt = HashMap<String, Long>()

    fun hasGuide(): Boolean = guides.isNotEmpty()

    /** Son durum (hata ayıklama için). */
    @Volatile var status: String = ""

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val countryFiles = mapOf(
        "US" to "US2", "UK" to "UK1", "GB" to "UK1", "CA" to "CA2", "AU" to "AU1", "IN" to "IN1", "DE" to "DE1",
        "FR" to "FR1", "ES" to "ES1", "IT" to "IT1", "ZA" to "ZA1", "NG" to "NG1", "AE" to "AE1", "IE" to "IE1",
        "NZ" to "NZ1", "NL" to "NL1", "PT" to "PT1", "PL" to "PL1", "RO" to "RO1", "TR" to "TR1", "BR" to "BR1",
        "MX" to "MX1", "KE" to "KE1"
    )
    private val langToCountry = mapOf(
        "tr" to "TR", "de" to "DE", "fr" to "FR", "es" to "ES", "it" to "IT", "pt" to "PT", "nl" to "NL",
        "pl" to "PL", "ro" to "RO", "ar" to "AE", "hi" to "IN", "en" to "US"
    )
    private val wordToCountry = listOf(
        "turk" to "TR", "türk" to "TR", "german" to "DE", "deutsch" to "DE", "france" to "FR", "french" to "FR",
        "spain" to "ES", "espa" to "ES", "ital" to "IT", "arab" to "AE", "emirat" to "AE", "usa" to "US",
        "america" to "US", "british" to "UK", "england" to "UK", "portug" to "PT", "brasil" to "BR", "brazil" to "BR",
        "dutch" to "NL", "nederl" to "NL", "polish" to "PL", "polska" to "PL", "roman" to "RO", "india" to "IN",
        "canad" to "CA", "austral" to "AU", "mexic" to "MX"
    )

    /** Cihaz bölgesi (izin gerektirmez); yoksa dilden tahmin. */
    fun country(): String? {
        val loc = Locale.getDefault()
        val c = loc.country.uppercase()
        if (c in countryFiles) return c
        return langToCountry[loc.language.lowercase()]?.takeIf { it in countryFiles }
    }

    /** Kanalın hangi ülkenin rehberinde aranacağı: önce kanalın kendisinden (kimlik uzantısı, "TR|" öneki, kategori adı), sonra cihaz bölgesi. */
    private fun candidates(name: String, epgId: String?, cat: String?): List<String> {
        val out = LinkedHashSet<String>()
        fun add(c: String?) { val u = c?.uppercase(); if (u != null && u in countryFiles) out.add(if (u == "GB") "UK" else u) }
        epgId?.let { id -> Regex("\\.([A-Za-z]{2})$").find(id.substringBefore('@'))?.let { add(it.groupValues[1]) } }
        val pre = Regex("^\\s*[\\[(]?([A-Za-z]{2})[\\])]?\\s*[|:\\-]")
        pre.find(name)?.let { add(it.groupValues[1]) }
        cat?.let { c ->
            pre.find(c)?.let { add(it.groupValues[1]) }
            val low = c.lowercase()
            wordToCountry.firstOrNull { low.contains(it.first) }?.let { add(it.second) }
        }
        if (name.any { it in "çğışöüÇĞİŞÖÜ" }) add("TR")
        add(country())
        return out.toList().take(3)
    }

    // ---------- Eşleştirme ----------

    private fun norm(s: String): String {
        var t = s.lowercase(Locale.ROOT).replace('ı', 'i')
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        t = t.replace(Regex("^\\s*(\\[[^\\]]*\\]|\\([^)]*\\)|[a-z]{2,3}\\s*[|:]\\s*)"), "")
        t = t.replace(Regex("\\b(fhd|uhd|hd|sd|4k|hevc|h265|raw|backup)\\b"), "")
        return t.replace(Regex("[^a-z0-9]+"), "")
    }

    private fun idKey(id: String): String =
        norm(id.substringBefore('@').replace(Regex("\\.[a-zA-Z]{2,3}$"), ""))

    private fun variants(k: String): List<String> =
        listOfNotNull(k, k.removeSuffix("tv").takeIf { it.length >= 3 }, k.removePrefix("tv").takeIf { it.length >= 3 })
            .filter { it.length >= 2 }.distinct()

    /** Kanalın rehberdeki kimliği (needPrograms: yalnızca programı olan kanallar). */
    private fun matchId(g: Guide, name: String, epgId: String?, needPrograms: Boolean): String? {
        if (g.nameIndex.isEmpty()) return null
        fun ok(id: String) = !needPrograms || !g.programs[id].isNullOrEmpty()
        val keys = ArrayList<String>()
        if (!epgId.isNullOrBlank()) {
            if ((g.programs.containsKey(epgId) || g.icons.containsKey(epgId)) && ok(epgId)) return epgId
            keys += variants(idKey(epgId))
        }
        keys += variants(norm(name))
        for (k in keys) {
            val id = g.nameIndex[k] ?: continue
            if (ok(id)) return id
        }
        // Gevşek eşleşme: biri ötekini içeriyorsa (en az 4 karakter), en uzun örtüşme kazanır
        val base = norm(name)
        if (base.length >= 4) {
            var best: String? = null
            var bestLen = 0
            for ((k, id) in g.nameIndex) {
                if (k.length < 4) continue
                val hit = base == k || base.startsWith(k) || k.startsWith(base)
                if (hit && minOf(k.length, base.length) > bestLen && ok(id)) {
                    best = id; bestLen = minOf(k.length, base.length)
                }
            }
            if (best != null) return best
        }
        return null
    }

    /** Kanal logosu (rehber dosyasındaki <icon>); rehber yüklenemediyse null. */
    suspend fun logo(ctx: Context, name: String, epgId: String?, cat: String? = null): String? = withContext(Dispatchers.IO) {
        for (cc in candidates(name, epgId, cat)) {
            val g = mutex.withLock { guideFor(ctx, cc) } ?: continue
            val id = matchId(g, name, epgId, false) ?: continue
            g.icons[id]?.let { return@withContext it }
        }
        null
    }

    // ---------- Yükleme ----------

    private fun cacheDir(ctx: Context) = File(ctx.cacheDir, "epg").also { it.mkdirs() }

    /** Rehberi hazırlar (diskten ya da indirerek); her zaman arka plan iş parçacığında çalışır. */
    suspend fun lookup(ctx: Context, name: String, epgId: String?, cat: String? = null): List<EpgEntry> = withContext(Dispatchers.IO) {
        for (cc in candidates(name, epgId, cat)) {
            val g = mutex.withLock { guideFor(ctx, cc) } ?: continue
            val id = matchId(g, name, epgId, true) ?: continue
            val l = g.programs[id].orEmpty()
            if (l.isNotEmpty()) return@withContext l
        }
        emptyList()
    }

    private fun idxFile(ctx: Context, cc: String) = File(cacheDir(ctx), "guide_$cc.idx")

    private var loadedAt = HashMap<String, Long>()

    /** Ülke rehberini bellekte tutar; 12 saatten eskiyse yeniler, başarısız indirmeyi 5 dk boyunca tekrar denemez. */
    private fun guideFor(ctx: Context, cc: String): Guide? {
        val idx = idxFile(ctx, cc)
        val now = System.currentTimeMillis()
        val mem = guides[cc]
        val fileFresh = idx.exists() && now - idx.lastModified() <= MAX_AGE_MS
        if (mem != null && fileFresh) return mem
        if (!fileFresh) {
            val failed = failedAt[cc]
            if (failed == null || now - failed > 5 * 60_000L) {
                try {
                    download(ctx, cc, idx)
                    failedAt.remove(cc)
                    status = ""
                } catch (e: Exception) {
                    failedAt[cc] = now
                    status = "rehber $cc: " + (e.message ?: e.javaClass.simpleName).take(40)
                }
            }
        }
        if (idx.exists()) {
            try {
                val g = readIndex(idx)
                guides[cc] = g
                return g
            } catch (_: Exception) {
            }
        }
        return mem
    }

    private fun download(ctx: Context, cc: String, idx: File) {
        val file = countryFiles[cc] ?: return
        val req = Request.Builder().url("${BASE}epg_ripper_$file.xml.gz").header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .header("Accept-Encoding", "identity").build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val body = r.body ?: error("empty")
            val bin = java.io.BufferedInputStream(body.byteStream(), 1 shl 15)
            bin.mark(2)
            val b0 = bin.read(); val b1 = bin.read()
            bin.reset()
            val src: InputStream = if (b0 == 0x1f && b1 == 0x8b) GZIPInputStream(bin, 1 shl 15) else bin
            parseToIndex(src, idx)
        }
    }

    private fun parseTime(s: String): Long? {
        // 20261201200000 +0000
        val t = s.trim()
        if (t.length < 14) return null
        return try {
            val cal = GregorianCalendar(TimeZone.getTimeZone("UTC"))
            cal.clear()
            cal.set(
                t.substring(0, 4).toInt(), t.substring(4, 6).toInt() - 1, t.substring(6, 8).toInt(),
                t.substring(8, 10).toInt(), t.substring(10, 12).toInt(), t.substring(12, 14).toInt()
            )
            var ms = cal.timeInMillis
            val z = t.substring(14).trim()
            if (z.length >= 5 && (z[0] == '+' || z[0] == '-')) {
                val off = (z.substring(1, 3).toInt() * 60 + z.substring(3, 5).toInt()) * 60_000L
                ms -= if (z[0] == '+') off else -off
            }
            ms
        } catch (_: Exception) {
            null
        }
    }

    /** XMLTV'yi akış halinde okur; yalnızca yakın saatlerdeki programları geçici dosyaya yazıp dizin olarak kaydeder. */
    private fun parseToIndex(input: InputStream, idx: File) {
        val now = System.currentTimeMillis()
        val tmp = File(idx.parentFile, idx.name + ".tmp")
        val parser = android.util.Xml.newPullParser()
        parser.setInput(input, "UTF-8")
        tmp.bufferedWriter(Charsets.UTF_8).use { w ->
            var ev = parser.eventType
            var chId: String? = null
            var chNames = ArrayList<String>()
            var chIcon: String? = null
            var pStart = 0L
            var pStop = 0L
            var pCh: String? = null
            var pTitle: String? = null
            var inName = false
            var inTitle = false
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "channel" -> { chId = parser.getAttributeValue(null, "id"); chNames = ArrayList(); chIcon = null }
                        "icon" -> if (chId != null && pCh == null) chIcon = parser.getAttributeValue(null, "src")
                        "display-name" -> inName = true
                        "programme" -> {
                            pCh = parser.getAttributeValue(null, "channel")
                            pStart = parseTime(parser.getAttributeValue(null, "start").orEmpty()) ?: 0L
                            pStop = parseTime(parser.getAttributeValue(null, "stop").orEmpty()) ?: 0L
                            pTitle = null
                        }
                        "title" -> if (pCh != null && pTitle == null) inTitle = true
                    }
                    XmlPullParser.TEXT -> {
                        if (inName) chNames.add(parser.text.trim())
                        if (inTitle) pTitle = parser.text.trim()
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "display-name" -> inName = false
                        "title" -> inTitle = false
                        "channel" -> {
                            val id = chId
                            if (id != null) {
                                w.write("C\t" + id.clean())
                                chNames.forEach { w.write("\t" + it.clean()) }
                                w.write("\n")
                                val ic = chIcon
                                if (!ic.isNullOrBlank()) w.write("I\t${id.clean()}\t${ic.clean()}\n")
                            }
                            chId = null
                        }
                        "programme" -> {
                            val ch = pCh; val t = pTitle
                            if (ch != null && !t.isNullOrEmpty() && pStop > pStart &&
                                pStop > now - PAST_MS && pStart < now + FUTURE_MS
                            ) {
                                w.write("P\t${ch.clean()}\t$pStart\t$pStop\t${t.clean()}\n")
                            }
                            pCh = null
                        }
                    }
                }
                ev = parser.next()
            }
        }
        if (!tmp.renameTo(idx)) {
            idx.delete()
            tmp.renameTo(idx)
        }
    }

    private fun String.clean() = replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    private fun readIndex(idx: File): Guide {
        val progs = HashMap<String, MutableList<EpgEntry>>()
        val names = HashMap<String, String>()
        val icn = HashMap<String, String>()
        idx.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { line ->
                val p = line.split('\t')
                when (p.firstOrNull()) {
                    "C" -> if (p.size >= 2) {
                        val id = p[1]
                        variants(idKey(id)).forEach { names.putIfAbsent(it, id) }
                        for (i in 2 until p.size) variants(norm(p[i])).forEach { names.putIfAbsent(it, id) }
                    }
                    "I" -> if (p.size >= 3) icn[p[1]] = p[2]
                    "P" -> if (p.size >= 5) {
                        val s = p[2].toLongOrNull(); val e = p[3].toLongOrNull()
                        if (s != null && e != null) progs.getOrPut(p[1]) { ArrayList() }.add(EpgEntry(p[4], s, e))
                    }
                }
            }
        }
        progs.values.forEach { it.sortBy { e -> e.startMs } }
        return Guide(progs, names, icn)
    }
}
