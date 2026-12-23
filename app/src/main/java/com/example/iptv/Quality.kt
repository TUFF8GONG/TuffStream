package com.example.iptv

/** Kalite basamağı: Orijinal (doğrudan akış) ya da sunucuda çevrilen bir bit hızı. */
class Rung(val label: String, val bitrate: Long, val height: Int, val original: Boolean = false)

/**
 * Kalite merdiveni ve "Auto" modunun saf karar mantığı (oynatıcıdan bağımsız).
 *
 * Auto, tarayıcı/video oynatıcılardaki gibi iki bilgiyi birleştirir:
 *  - ölçülen bant genişliği (başlangıçta ve yukarı deneme anında),
 *  - takılma (rebuffer) geçmişi (aşağı inmek için).
 * Hız payı (headroom) bırakır: basamağın bit hızı, ölçülen hızın 1/1.4'ünden büyükse seçilmez.
 */
object Quality {
    /** (yükseklik, bit/sn). Yüksekten düşüğe. */
    private val presets = listOf(
        2160 to 20_000_000L,
        1440 to 12_000_000L,
        1080 to 8_000_000L,
        1080 to 4_000_000L,
        720 to 3_000_000L,
        720 to 1_500_000L,
        480 to 720_000L,
        360 to 420_000L
    )

    const val HEADROOM = 1.4

    fun fmtRate(bps: Long): String =
        if (bps >= 1_000_000L) {
            val m = bps / 1_000_000.0
            (if (m == Math.floor(m)) m.toLong().toString() else String.format(java.util.Locale.US, "%.2f", m).trimEnd('0').trimEnd('.')) + " Mbps"
        } else {
            (bps / 1000).toString() + " kbps"
        }

    /** Kaynağa göre basamaklar: önce Orijinal, sonra kaynaktan düşük hazır ayarlar (yüksekten düşüğe). */
    fun ladder(media: JfMedia?): List<Rung> {
        val srcBr = media?.bitrate?.takeIf { it > 0 } ?: 20_000_000L
        val srcH = media?.height?.takeIf { it > 0 } ?: 1080
        val out = ArrayList<Rung>()
        out += Rung(L.t("Orijinal", "Original") + " - " + fmtRate(srcBr), srcBr, srcH, true)
        val usable = presets.filter { (h, br) -> h <= srcH && br < srcBr * 0.85 }
        val chosen = if (usable.size >= 2) usable else presets.takeLast(2)
        for ((h, br) in chosen) out += Rung("${h}p - ${fmtRate(br)}", br, h)
        return out
    }

    /** Ölçülen hıza göre sığan en yüksek basamağın indeksi (hiçbiri sığmazsa en düşüğü). */
    fun pick(ladder: List<Rung>, bps: Long): Int {
        for ((i, r) in ladder.withIndex()) if (r.bitrate * HEADROOM <= bps) return i
        return ladder.lastIndex
    }

    /** Hatırlanan bit hızına en yakın (ona eşit ya da hemen altındaki) basamak. */
    fun nearest(ladder: List<Rung>, bitrate: Long): Int {
        val exact = ladder.indexOfFirst { !it.original && it.bitrate == bitrate }
        if (exact >= 0) return exact
        val below = ladder.indexOfFirst { !it.original && it.bitrate <= bitrate }
        return if (below >= 0) below else ladder.lastIndex
    }
}
