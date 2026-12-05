package com.example.iptv

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

val ALPHA_KEYS: List<Char> = listOf('#') + ('A'..'Z').toList()

/** Addan ilk harfi: A-Z (aksanlar sadeleştirilir), diğer her şey '#'. */
fun alphaKey(name: String): Char {
    val c = name.firstOrNull { it.isLetterOrDigit() } ?: return '#'
    val u = c.uppercaseChar()
    if (u in 'A'..'Z') return u
    val n = java.text.Normalizer.normalize(u.toString(), java.text.Normalizer.Form.NFD).firstOrNull() ?: return '#'
    return if (n in 'A'..'Z') n else '#'
}

/**
 * Sağ kenarda hızlı alfabetik kaydırma. Dokununca / sürükleyince basılan harf ve komşuları sola doğru
 * yaylanarak genişler (balon etkisi); bırakınca toparlanır. Alan darsa (yatay mod) harfler seyreltilir.
 */
@Composable
fun AlphaScroller(
    present: Set<Char>,
    onJump: (Char) -> Unit,
    modifier: Modifier = Modifier
) {
    var active by remember { mutableStateOf(-1) }
    var heightPx by remember { mutableStateOf(1) }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val onJumpLatest by rememberUpdatedState(onJump)
    val presentLatest by rememberUpdatedState(present)
    val primary = MaterialTheme.colorScheme.primary
    val glassBg = Modifier.lensGlass(RoundedCornerShape(14.dp))

    // Kullanılabilir yüksekliğe göre harf aralığı: her harf en az ~13dp yer bulsun
    val innerDp = with(density) { heightPx.toDp() }
    val step = if (innerDp <= 0.dp) 1 else (11f * ALPHA_KEYS.size / innerDp.value).let { kotlin.math.ceil(it).toInt() }.coerceIn(1, 4)
    val keys = remember(step) {
        val l = ALPHA_KEYS.filterIndexed { i, _ -> i % step == 0 }.toMutableList()
        if (l.last() != 'Z') l.add('Z')
        l.toList()
    }
    val slotDp = if (innerDp <= 0.dp) 18f else innerDp.value / keys.size
    val fontSp = (slotDp * 0.62f).coerceIn(7f, 10f)
    val bubbleDp = (slotDp * 1.25f).coerceIn(15f, 22f)

    fun pick(y: Float) {
        val n = keys.size
        val idx = ((y / heightPx) * n).toInt().coerceIn(0, n - 1)
        if (idx != active) {
            active = idx
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onJumpLatest(keys[idx])
        }
    }

    Box(modifier.width(34.dp).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
        Box(
            Modifier.padding(end = 2.dp).heightIn(max = (ALPHA_KEYS.size * 20).dp).fillMaxHeight().width(24.dp)
        ) {
            // Cam zemin ayrı katmanda: harfler sola taşarken kırpılmasın
            Box(Modifier.fillMaxSize().then(glassBg))
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(vertical = 6.dp)
                    .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
                    .pointerInput(keys) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            pick(down.position.y)
                            do {
                                val ev = awaitPointerEvent()
                                ev.changes.forEach {
                                    if (it.pressed) { pick(it.position.y); it.consume() }
                                }
                            } while (ev.changes.any { it.pressed })
                            active = -1
                        }
                    },
                horizontalAlignment = Alignment.End
            ) {
                keys.forEachIndexed { i, ch ->
                    val dist = if (active < 0) 99 else abs(i - active)
                    AlphaLetter(ch, dist, ch in presentLatest, primary, fontSp, bubbleDp, Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
@Composable
private fun AlphaLetter(
    ch: Char, dist: Int, present: Boolean, primary: Color,
    fontSp: Float, bubbleDp: Float, modifier: Modifier
) {
    val density = LocalDensity.current
    val spec = spring<Float>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium)
    val shiftDp = when (dist) { 0 -> 58f; 1 -> 26f; 2 -> 11f; 3 -> 3f; else -> 0f }
    val scaleT = when (dist) { 0 -> 2.9f; 1 -> 1.5f; 2 -> 1.15f; else -> 1f }
    val shift by animateFloatAsState(shiftDp, spec, label = "shift")
    val scale by animateFloatAsState(scaleT, spec, label = "scale")
    val bubble by animateFloatAsState(if (dist == 0) 1f else 0f, spec, label = "bubble")
    val base = MaterialTheme.colorScheme.onSurface
    Box(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = -shift * density.density
                scaleX = scale; scaleY = scale
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.requiredSize(bubbleDp.dp)
                .clip(CircleShape)
                .background(primary.copy(alpha = bubble.coerceIn(0f, 1f))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                ch.toString(),
                fontSize = fontSp.sp,
                fontWeight = if (dist <= 1) FontWeight.Bold else FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Center, trim = LineHeightStyle.Trim.Both)
                ),
                color = when {
                    dist == 0 -> MaterialTheme.colorScheme.onPrimary
                    present -> base.copy(alpha = 0.85f)
                    else -> base.copy(alpha = 0.28f)
                }
            )
        }
    }
}


/**
 * "Yeni" sıralamada A–Z şeridinin yerine geçen hızlı kaydırma çubuğu: konum göstergesi sürüklenerek listede gezilir.
 */
@Composable
fun FastScrollBar(
    state: LazyGridState,
    total: Int,
    onSeek: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var trackPx by remember { mutableStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val primary = MaterialTheme.colorScheme.primary
    val onSeekLatest by rememberUpdatedState(onSeek)
    val totalLatest by rememberUpdatedState(total)
    val thumbPx = with(density) { 48.dp.toPx() }
    val thumbW by animateFloatAsState(if (dragging) 20f else 8f, spring(stiffness = Spring.StiffnessMedium), label = "thumbW")

    Box(modifier.width(34.dp).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
        Box(Modifier.padding(end = 2.dp).fillMaxHeight().width(24.dp)) {
            Box(Modifier.fillMaxSize().then(Modifier.lensGlass(RoundedCornerShape(14.dp))))
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(vertical = 6.dp)
                    .onSizeChanged { trackPx = it.height.coerceAtLeast(1) }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            dragging = true
                            fun seek(y: Float) {
                                val room = (trackPx - thumbPx).coerceAtLeast(1f)
                                dragFrac = ((y - thumbPx / 2f) / room).coerceIn(0f, 1f)
                                onSeekLatest((dragFrac * (totalLatest - 1).coerceAtLeast(0)).toInt())
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            seek(down.position.y)
                            do {
                                val ev = awaitPointerEvent()
                                ev.changes.forEach { if (it.pressed) { seek(it.position.y); it.consume() } }
                            } while (ev.changes.any { it.pressed })
                            dragging = false
                        }
                    }
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset {
                            val room = (trackPx - thumbPx).coerceAtLeast(0f)
                            val f = if (dragging) dragFrac
                            else if (totalLatest <= 1) 0f
                            else (state.firstVisibleItemIndex / (totalLatest - 1).toFloat()).coerceIn(0f, 1f)
                            IntOffset(0, (f * room).toInt())
                        }
                        .width(thumbW.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(50))
                        .background(primary.copy(alpha = if (dragging) 0.95f else 0.7f))
                )
            }
        }
    }
}
