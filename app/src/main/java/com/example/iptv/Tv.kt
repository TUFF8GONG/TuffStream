package com.example.iptv

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.launch
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Android TV / kumanda desteği: cihaz TV ise true. */
object Tv {
    @Volatile var isTv: Boolean = false

    fun detect(ctx: Context) {
        val ui = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        isTv = ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            ctx.packageManager.hasSystemFeature("android.software.leanback")
    }
}

/** Kumanda odağı: tüm tıklanabilir öğelerde tema renginde belirgin çerçeve (basılınca hafif parlama). */
class FocusRingIndication(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FocusRingNode(interactionSource, color)
    override fun equals(other: Any?) = other is FocusRingIndication && other.color == color
    override fun hashCode() = color.hashCode()
}

private class FocusRingNode(
    private val source: InteractionSource,
    private val color: Color
) : Modifier.Node(), DrawModifierNode {
    private var focused = false
    private var pressed = false

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect {
                when (it) {
                    is FocusInteraction.Focus -> focused = true
                    is FocusInteraction.Unfocus -> focused = false
                    is PressInteraction.Press -> pressed = true
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                }
                invalidateDraw()
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val r = minOf(size.minDimension / 2f, 22.dp.toPx())
        if (pressed) drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = CornerRadius(r, r))
        if (focused) {
            drawRoundRect(color.copy(alpha = 0.14f), cornerRadius = CornerRadius(r, r))
            drawRoundRect(color, style = Stroke(3.dp.toPx()), cornerRadius = CornerRadius(r, r))
        }
    }
}

/** TV'de odak çerçevesini açar; telefonda olduğu gibi bırakır (MaterialTheme'in içinde kullanılmalı). */
@Composable
fun TvIndication(content: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    val ring = remember(color) { FocusRingIndication(color) }
    if (Tv.isTv) CompositionLocalProvider(LocalIndication provides ring, content = content) else content()
}
