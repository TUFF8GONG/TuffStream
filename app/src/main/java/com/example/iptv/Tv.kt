package com.example.iptv

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationInstance
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
object FocusRingIndication : Indication {
    @Composable
    override fun rememberUpdatedInstance(interactionSource: InteractionSource): IndicationInstance {
        val focused by interactionSource.collectIsFocusedAsState()
        val pressed by interactionSource.collectIsPressedAsState()
        val color = MaterialTheme.colorScheme.primary
        return remember(focused, pressed, color) {
            object : IndicationInstance {
                override fun ContentDrawScope.drawIndication() {
                    drawContent()
                    val r = minOf(size.minDimension / 2f, 22.dp.toPx())
                    if (pressed) drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = CornerRadius(r, r))
                    if (focused) {
                        drawRoundRect(color.copy(alpha = 0.14f), cornerRadius = CornerRadius(r, r))
                        drawRoundRect(color, style = Stroke(3.dp.toPx()), cornerRadius = CornerRadius(r, r))
                    }
                }
            }
        }
    }
}

/** TV'de odak çerçevesini açar; telefonda olduğu gibi bırakır (MaterialTheme'in içinde kullanılmalı). */
@Composable
fun TvIndication(content: @Composable () -> Unit) {
    if (Tv.isTv) CompositionLocalProvider(LocalIndication provides FocusRingIndication, content = content) else content()
}
