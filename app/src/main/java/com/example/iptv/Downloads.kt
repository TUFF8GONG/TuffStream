package com.example.iptv

import android.app.DownloadManager
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Kaydedilen indirme kaydı (durum DownloadManager'dan okunur). */
data class DlEntry(
    val key: String,
    val type: ContentType,
    val itemId: String,
    val epId: String?,
    val title: String,
    val fileName: String,
    val dmId: Long,
    val icon: String? = null
)

data class DlState(val status: Int, val done: Long, val total: Long, val reason: Int, val path: String?) {
    val finished: Boolean get() = status == DownloadManager.STATUS_SUCCESSFUL
    val failed: Boolean get() = status == DownloadManager.STATUS_FAILED
    val active: Boolean get() = !finished && !failed
}

object Dl {
    private val blocked = setOf("m3u8", "m3u", "mpd", "php", "html")
    private val known = setOf("mp4", "mkv", "avi", "mov", "m4v", "webm", "wmv", "flv", "mpg", "mpeg", "ts")

    private fun lastSegment(url: String): String = url.substringBefore('?').substringAfterLast('/')

    /** HLS / liste / canlı akış biçimleri DownloadManager ile indirilemez. */
    fun supported(url: String): Boolean {
        if (!(url.startsWith("http://", true) || url.startsWith("https://", true))) return false
        val u = url.lowercase()
        if ("m3u8" in u || ".mpd" in u || "/live/" in u) return false
        val seg = lastSegment(url).lowercase()
        val ext = if ('.' in seg) seg.substringAfterLast('.') else ""
        return ext !in blocked
    }

    fun ext(url: String): String {
        val seg = lastSegment(url).lowercase()
        val e = if ('.' in seg) seg.substringAfterLast('.') else ""
        return if (e in known) e else "mp4"
    }

    fun safeName(s: String): String =
        s.replace(Regex("[^\\p{L}\\p{N}._ -]"), "").trim().replace(Regex("\\s+"), "_").take(80).ifEmpty { "video" }
}

/** İndir / ilerleme / tamamlandı düğmesi. Dokununca: yoksa indirir, varsa iptal/sil menüsü açar. */
@Composable
fun DownloadButton(
    state: DlState?,
    size: Dp,
    modifier: Modifier = Modifier,
    onStart: () -> Unit,
    onRemove: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.Center) {
        GlassIconButton(
            icon = when {
                state == null -> Icons.Filled.Download
                state.finished -> Icons.Filled.DownloadDone
                state.failed -> Icons.Filled.ErrorOutline
                else -> Icons.Filled.Downloading
            },
            description = L.t("İndir", "Download"),
            size = size,
            onClick = { if (state == null) onStart() else menu = true }
        )
        if (state != null && state.active) {
            if (state.total > 0) {
                CircularProgressIndicator(
                    progress = { (state.done.toFloat() / state.total.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.size(size - 4.dp), strokeWidth = 2.dp
                )
            } else {
                CircularProgressIndicator(Modifier.size(size - 4.dp), strokeWidth = 2.dp)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (state?.finished == true) L.t("İndirmeyi sil", "Delete download")
                        else L.t("İndirmeyi iptal et", "Cancel download")
                    )
                },
                onClick = { menu = false; onRemove() }
            )
        }
    }
}
