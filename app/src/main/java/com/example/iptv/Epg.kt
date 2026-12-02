package com.example.iptv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Program rehberi girdisi (milisaniye cinsinden) */
data class EpgEntry(val title: String, val startMs: Long, val endMs: Long)

private fun fmtTime(ms: Long): String =
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))

/** Kanal satırının altında aşağı doğru açılan EPG çubuğu. */
@Composable
fun EpgExpand(open: Boolean, epg: List<EpgEntry>?) {
    AnimatedVisibility(
        visible = open,
        enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        EpgBar(epg)
    }
}

@Composable
private fun EpgBar(epg: List<EpgEntry>?) {
    val now = System.currentTimeMillis()
    val half = 30 * 60_000L
    val start = (now / half) * half - half
    val span = 3 * 60 * 60_000L
    val end = start + span
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val noInfo = L.t("Bilgi yok", "No information")

    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 10.dp)) {
        val total = maxWidth * 1.6f
        fun frac(ms: Long): Float = (ms - start).toFloat() / span.toFloat()

        Column(Modifier.horizontalScroll(rememberScrollState()).width(total)) {
            // Zaman ekseni
            Box(Modifier.fillMaxWidth().height(18.dp)) {
                for (k in 0..5) {
                    Text(
                        fmtTime(start + k * half),
                        Modifier.offset(x = total * (k.toFloat() / 6f)),
                        fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                        color = onSurface.copy(alpha = 0.7f)
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(42.dp)) {
                val blocks = ArrayList<Triple<Long, Long, String?>>()
                if (epg == null) {
                    blocks.add(Triple(start, end, ""))
                } else {
                    var cursor = start
                    epg.sortedBy { it.startMs }.forEach { e ->
                        if (e.endMs <= cursor || e.startMs >= end) return@forEach
                        if (e.startMs > cursor) blocks.add(Triple(cursor, e.startMs, null))
                        val s = maxOf(e.startMs, cursor)
                        val en = minOf(e.endMs, end)
                        blocks.add(Triple(s, en, e.title))
                        cursor = en
                    }
                    if (cursor < end) blocks.add(Triple(cursor, end, null))
                }
                blocks.forEach { (s, e, title) ->
                    val current = title != null && title.isNotEmpty() && now in s until e
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        Modifier
                            .offset(x = total * frac(s))
                            .width(((total * ((e - s).toFloat() / span.toFloat())) - 3.dp).coerceAtLeast(2.dp))
                            .fillMaxHeight()
                            .clip(shape)
                            .background(if (current) primary.copy(alpha = 0.30f) else onSurface.copy(alpha = 0.08f))
                            .border(0.8.dp, if (current) primary.copy(alpha = 0.7f) else onSurface.copy(alpha = 0.14f), shape)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            when {
                                epg == null -> L.t("Yükleniyor…", "Loading…")
                                title == null -> noInfo
                                else -> title
                            },
                            fontSize = 12.sp,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                            color = onSurface.copy(alpha = if (title == null || epg == null) 0.55f else 0.95f),
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // "Şimdi" çizgisi
                Box(
                    Modifier.offset(x = total * frac(now)).width(2.dp).fillMaxHeight().background(primary)
                )
            }
        }
    }
}
