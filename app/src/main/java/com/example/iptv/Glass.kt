package com.example.iptv

import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.CornerBasedShape
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import android.content.Context
import android.os.Build
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFocusManager
import android.view.WindowManager
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val LocalIsDark = staticCompositionLocalOf { true }
val LocalGlassTheme = staticCompositionLocalOf { false }
val LocalThemeMode = staticCompositionLocalOf { ThemeMode.GLASS }
val Gold = Color(0xFFFFC107)

fun ContentType.icon(): ImageVector = when (this) {
    ContentType.LIVE -> Icons.Filled.LiveTv
    ContentType.MOVIE -> Icons.Filled.Movie
    ContentType.SERIES -> Icons.Filled.VideoLibrary
    ContentType.MUSIC -> Icons.Filled.MusicNote
}

/** Cam mercek efekti sürümde var mı (Ayarlar'daki düğme için). */
const val BACKDROP_LENS = true

/** Cam mercek efekti açık/kapalı (yerel çökme algılanırsa kendiliğinden kapanır). */
object LensPref {
    var enabled by mutableStateOf(true)
    /** Gerçek arka plan efekti: RenderEffect gerektirir (Android 12+). */
    val active: Boolean get() = BACKDROP_LENS && enabled && Build.VERSION.SDK_INT >= 31
    fun load(ctx: Context) {
        try { enabled = ctx.getSharedPreferences("lens2", Context.MODE_PRIVATE).getBoolean("on", true) } catch (_: Throwable) {}
    }
    fun set(ctx: Context, v: Boolean) {
        enabled = v
        try { ctx.getSharedPreferences("lens2", Context.MODE_PRIVATE).edit().putBoolean("on", v).apply() } catch (_: Throwable) {}
    }
}

val LocalLensAlpha = staticCompositionLocalOf<() -> Float> { { 1f } }

/**
 * Cam yüzeylerin örneklediği arka plan (Kyant0/backdrop). ÖNEMLİ: layerBackdrop yalnızca cam yüzeylerin KARDEŞİ olan içeriğe
 * (listeye) uygulanır; cam yüzey kendi örneklediği katmanın içinde olursa RenderThread'de sonsuz özyineleme (SIGSEGV) olur.
 */
val LocalAppBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/** Temaya uygun cam rengi (alpha ile). */
@Composable
private fun glassTintColor(alpha: Float, purple: Boolean = false): Color {
    val dark = LocalIsDark.current
    val fancy = LocalGlassTheme.current
    val mode = LocalThemeMode.current
    return when {
        purple -> when (mode) {
            ThemeMode.RED -> Color(0xFF2E0A10)
            ThemeMode.YELLOW -> Color(0xFF2B2208)
            else -> Color(0xFF1A1040)
        }
        fancy -> when (mode) {
            ThemeMode.RED -> Color(0xFF2A0508)
            ThemeMode.YELLOW -> Color(0xFF241B05)
            else -> Color(0xFF080A3C)
        }
        dark -> Color(0xFF1C1C1E)
        else -> Color(0xFFFAFAFA)
    }.copy(alpha = alpha)
}

/** RenderEffect'siz yedek: sadece çizimle "mercek hissi" (Android 11 ve altı ya da efekt kapalıyken). */
@Composable
fun Modifier.glassLiteFx(shape: Shape): Modifier {
    val dark = LocalIsDark.current
    val a = if (dark) 1f else 0.7f
    return this.drawWithContent {
        drawContent()
        val w = size.width
        val h = size.height
        val m = minOf(w, h)
        drawRect(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.26f * a), Color.Transparent),
                center = Offset(w * 0.22f, h * 0.12f), radius = m * 1.1f
            )
        )
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.12f * a)),
                startY = h * 0.6f, endY = h
            )
        )
    }
}

/**
 * Gerçek cam: arkadaki içerik bulanır, doygunlaşır ve kenarlarda mercek gibi kırılır (Android 13+; 12'de yalnız bulanıklık).
 * Efekt kapalı ya da desteklenmiyorsa düz cam + çizim parlaması.
 */
@Composable
fun Modifier.lensGlass(shape: CornerBasedShape = CircleShape, purple: Boolean = false): Modifier {
    val bd = LocalAppBackdrop.current
    if (bd == null || !LensPref.active) return this.glass(shape, purple).glassLiteFx(shape)
    val tint = glassTintColor(if (LocalIsDark.current || LocalGlassTheme.current) 0.30f else 0.40f, purple)
    return this.drawBackdrop(
        backdrop = bd,
        shape = { shape },
        effects = {
            vibrancy()
            blur(3.dp.toPx())
            if (Build.VERSION.SDK_INT >= 33) lens(10.dp.toPx(), 16.dp.toPx(), true, true)
        },
        onDrawSurface = { drawRect(tint) }
    )
}

/** Tüm ekranların ortak zemini: tema arka planı + yan güvenli alanlar (yatay modda çentik/gezinme çubuğu). */
@Composable
fun ScreenSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val fancy = LocalGlassTheme.current
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val bgRes: Int? = if (fancy) when (LocalThemeMode.current) {
        ThemeMode.RED -> if (landscape) R.drawable.bg_red_land else R.drawable.bg_red_port
        ThemeMode.YELLOW -> if (landscape) R.drawable.bg_yellow_land else R.drawable.bg_yellow_port
        else -> if (landscape) R.drawable.bg_glass_land else R.drawable.bg_glass_port
    } else null
    val bgPainter = bgRes?.let { painterResource(it) }
    val bgColor = MaterialTheme.colorScheme.background
    // Cam yüzeylerin örnekleyeceği katman: zemin + liste (liste modifier'ı kendi içeriğini buraya kaydeder)
    val appBackdrop = rememberLayerBackdrop {
        if (bgPainter != null) with(bgPainter) { draw(size) } else drawRect(bgColor)
        drawContent()
    }
    Surface(
        modifier.fillMaxSize(),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Box(Modifier.fillMaxSize()) {
            if (bgPainter != null) {
                Image(
                    bgPainter,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds
                )
            } else {
                Box(Modifier.fillMaxSize().background(bgColor))
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
                    )
            ) {
                CompositionLocalProvider(LocalAppBackdrop provides appBackdrop) { content() }
            }
        }
    }
}

/** iOS tarzı "liquid glass" yüzey. purple = hesap menüsü gibi koyu mor cam. */
@Composable
fun Modifier.glass(shape: Shape = CircleShape, purple: Boolean = false): Modifier {
    val dark = LocalIsDark.current
    val fancy = LocalGlassTheme.current
    val mode = LocalThemeMode.current
    val tint = when {
        purple -> when (mode) {
            ThemeMode.RED -> Color(0xFF2E0A10)
            ThemeMode.YELLOW -> Color(0xFF2B2208)
            else -> Color(0xFF1A1040)
        }.copy(alpha = 0.90f)
        fancy -> when (mode) {
            ThemeMode.RED -> Color(0xFF2A0508)
            ThemeMode.YELLOW -> Color(0xFF241B05)
            else -> Color(0xFF080A3C)
        }.copy(alpha = 0.64f)
        dark -> Color(0xFF1C1C1E).copy(alpha = 0.72f)
        else -> Color.White.copy(alpha = 0.72f)
    }
    val lightGlass = !dark && !purple
    val sheenTop = when {
        lightGlass -> Color.White.copy(alpha = 0.60f)
        purple || fancy -> when (mode) {
            ThemeMode.RED -> Color(0xFFFFB8B8)
            ThemeMode.YELLOW -> Color(0xFFFFE6A0)
            else -> Color(0xFFD0B8FF)
        }.copy(alpha = 0.20f)
        else -> Color.White.copy(alpha = 0.16f)
    }
    val edgeTop = if (lightGlass) Color.White else Color.White.copy(alpha = 0.45f)
    val edgeBottom = if (lightGlass) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.08f)
    return this
        .shadow(
            elevation = if (lightGlass) 12.dp else 0.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.2f),
            spotColor = Color.Black.copy(alpha = 0.2f)
        )
        .clip(shape)
        .background(tint)
        .background(Brush.verticalGradient(listOf(sheenTop, Color.Transparent)))
        .border(0.8.dp, Brush.verticalGradient(listOf(edgeTop, edgeBottom)), shape)
}

/** Cam buton: width verilirse çip gibi yatay hap, verilmezse yumuşak kare. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    width: Dp = size,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    lens: Boolean = false,
    onClick: () -> Unit
) {
    // width > size ise "All" çipi gibi yatay hap şekli, değilse yumuşak kare
    val shape = if (width > size) CircleShape else RoundedCornerShape(size * 0.34f)
    Box(
        modifier.size(width, size).then(if (lens) Modifier.lensGlass(shape) else Modifier.glass(shape)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, Modifier.size(size * 0.5f), tint = tint)
    }
}

@Composable
fun FavButton(fav: Boolean, modifier: Modifier = Modifier, size: Dp = 40.dp, onClick: () -> Unit) {
    GlassIconButton(
        icon = if (fav) Icons.Filled.Star else Icons.Filled.StarBorder,
        description = L.t("Favori", "Favorite"),
        modifier = modifier,
        size = size,
        tint = if (fav) Gold else MaterialTheme.colorScheme.onSurface,
        onClick = onClick
    )
}

@Composable
fun GlassSearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, height: Dp = 48.dp, lens: Boolean = false) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.height(height).then(if (lens) Modifier.lensGlass(RoundedCornerShape(height / 2)) else Modifier.glass(RoundedCornerShape(height / 2))).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, null, tint = muted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(L.t("Her şeyde ara…", "Search everything…"), color = muted, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Filled.Close, L.t("Temizle", "Clear"),
                Modifier.size(20.dp).clickable { onChange("") },
                tint = muted
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    fav: Boolean = false,
    pinned: Boolean = false,
    trailingIcon: ImageVector? = null,
    trailingRotated: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val primary = MaterialTheme.colorScheme.primary
    val neutral = if (LocalIsDark.current) Color.White else Color.Black
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (selected) primary.copy(alpha = 0.30f) else neutral.copy(alpha = 0.08f))
            .border(0.8.dp, if (selected) primary.copy(alpha = 0.7f) else neutral.copy(alpha = 0.15f), CircleShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (pinned) {
            Icon(Icons.Filled.PushPin, null, Modifier.size(14.dp), tint = primary)
            Spacer(Modifier.width(4.dp))
        }
        if (fav) {
            Icon(Icons.Filled.Star, null, Modifier.size(14.dp), tint = Gold)
            Spacer(Modifier.width(4.dp))
        }
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailingIcon != null) {
            val deg by animateFloatAsState(if (trailingRotated) 180f else 0f, label = "chev")
            Spacer(Modifier.width(2.dp))
            Icon(trailingIcon, null, Modifier.size(20.dp).rotate(deg))
        }
    }
}

/** iOS tarzı cam diyalog: arka plan bulanır (Android 12+), panel koyu mor cam. */
@Composable
fun GlassDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.82f).dp
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (window != null && Build.VERSION.SDK_INT >= 31) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val a = window.attributes
                a.blurBehindRadius = 28
                window.attributes = a
                window.setDimAmount(0.4f)
            }
        }
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(
                Modifier
                    .padding(24.dp)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxH)
                    .glass(RoundedCornerShape(32.dp), purple = true)
                    .padding(20.dp),
                content = content
            )
        }
    }
}

/** Tek ilerleme değeriyle (0 = açık, 1 = küçük) çalışan menü animasyonu: kırpma/titreme olmaz. */
@Composable
private fun navProgress(compact: Boolean): Float {
    val c by animateFloatAsState(if (compact) 1f else 0f, tween(380, easing = FastOutSlowInEasing), label = "nav")
    return c
}

@Composable
private fun NavTab(t: ContentType, sel: Boolean, c: Float, modifier: Modifier, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val color = if (sel) primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
    val lens by animateFloatAsState(if (sel) 1f else 0f, tween(280, easing = FastOutSlowInEasing), label = "lens")
    val bd = LocalAppBackdrop.current
    Box(
        modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        // Mercek: seçili tabın arkasındaki içerik bulanır ve kenarlarda kırılır
        if (lens > 0.01f && bd != null && LensPref.active) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = lens }
                    .drawBackdrop(
                        backdrop = bd,
                        shape = { CircleShape },
                        effects = {
                            vibrancy()
                            blur(2.dp.toPx())
                            if (Build.VERSION.SDK_INT >= 33) lens(10.dp.toPx(), 18.dp.toPx(), true, true)
                        },
                        onDrawSurface = { drawRect(primary.copy(alpha = 0.16f)) }
                    )
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    if (lens > 0.01f) {
                        drawRect(
                            Brush.verticalGradient(
                                listOf(primary.copy(alpha = 0.20f * lens), primary.copy(alpha = 0.06f * lens))
                            )
                        )
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.22f * lens), Color.Transparent),
                                endY = size.height * 0.55f
                            )
                        )
                    }
                }
                .drawWithContent {
                    drawContent()
                    if (lens > 0.01f) {
                        val sw = 1.2.dp.toPx()
                        drawRoundRect(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.85f * lens), Color.White.copy(alpha = 0.12f * lens))
                            ),
                            topLeft = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2),
                            size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(sw)
                        )
                    }
                }
                .padding(vertical = androidx.compose.ui.unit.lerp(8.dp, 10.dp, c)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                t.icon(), t.title,
                Modifier.graphicsLayer { val k = 1f + 0.16f * lens; scaleX = k; scaleY = k },
                tint = color
            )
            Box(
                Modifier
                    .height(androidx.compose.ui.unit.lerp(16.dp, 0.dp, c))
                    .alpha(1f - c)
                    .clipToBounds()
            ) {
                Text(
                    t.title, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
                    modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true)
                )
            }
        }
    }
}

/** Dikey modda alt menü. compact = aşağı kaydırınca küçülür (sadece ikonlar), yukarı kaydırınca ya da dokununca açılır. */
@Composable
fun GlassNav(
    tabs: List<ContentType>,
    selected: ContentType,
    compact: Boolean,
    onSelect: (ContentType) -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = navProgress(compact)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val full = maxWidth
        val small = (tabs.size * 62 + 12).dp
        Row(
            Modifier
                .width(androidx.compose.ui.unit.lerp(full, if (small < full) small else full, c))
                .lensGlass(CircleShape)
                .padding(6.dp)
        ) {
            tabs.forEach { t ->
                NavTab(t, t == selected, c, Modifier.weight(1f)) {
                    onSelect(t)
                    if (compact) onExpand()
                }
            }
        }
    }
}

/** Yatay modda soldaki dikey menü: listeye maksimum yer kalır. */
@Composable
fun GlassRail(
    tabs: List<ContentType>,
    selected: ContentType,
    compact: Boolean,
    onSelect: (ContentType) -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = navProgress(compact)
    Column(
        modifier.lensGlass(RoundedCornerShape(28.dp)).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEach { t ->
            NavTab(t, t == selected, c, Modifier.width(androidx.compose.ui.unit.lerp(68.dp, 52.dp, c))) {
                onSelect(t)
                if (compact) onExpand()
            }
        }
    }
}

/** Odağı temizler ve klavyeyi kapatır. */
@Composable
fun rememberKeyboardDismiss(): () -> Unit {
    val focus = LocalFocusManager.current
    val view = LocalView.current
    return remember(focus, view) {
        {
            focus.clearFocus()
            val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(view.windowToken, 0)
            Unit
        }
    }
}


/** Cam hap: yazı + yukarı/aşağı oklar (sıralama düğmesi). */
@Composable
fun GlassSortPill(label: String, description: String, height: Dp, fixedWidth: Boolean = false, lens: Boolean = false, onClick: () -> Unit) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    // "New" etiketinin çevirisi uzunsa yazı küçülür; düğme boyutu değişmez
    val fs = when {
        label.length <= 3 -> 14
        label.length == 4 -> 12
        label.length == 5 -> 11
        else -> 10
    }
    Row(
        Modifier.height(height).then(if (fixedWidth) Modifier.width(height * 1.6f) else Modifier)
            .then(if (lens) Modifier.lensGlass(CircleShape) else Modifier.glass(CircleShape)).clickable(onClick = onClick).padding(start = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(label, fontSize = fs.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = onSurface, maxLines = 1)
        Icon(Icons.Filled.SwapVert, description, Modifier.size(height * 0.46f), tint = onSurface)
    }
}

/** Başlık: sığmazsa gerçek yerleşim sonucuna bakılarak adım adım küçülür (her dilde ve her yazı boyutunda tam görünür). */
@Composable
fun ShrinkText(text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier) {
    val bold = style.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    var scale by remember(text, style) { mutableStateOf(1f) }
    var ready by remember(text, style) { mutableStateOf(false) }
    Text(
        text,
        style = bold.copy(fontSize = style.fontSize * scale),
        maxLines = 1,
        softWrap = false,
        overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
        modifier = modifier.drawWithContent { if (ready) drawContent() },
        onTextLayout = { r ->
            if (r.didOverflowWidth && scale > 0.4f) scale = (scale * 0.92f).coerceAtLeast(0.4f)
            else ready = true
        }
    )
}

/** "New" sıralama etiketinin kısa çevirisi. */
fun sortNewLabel(): String = when (L.code()) {
    "tr" -> "Son"; "zh" -> "最新"; "hi" -> "नया"; "es" -> "Nuevo"; "fr" -> "Nouv."; "ar" -> "جديد"
    "bn" -> "নতুন"; "pt" -> "Novo"; "ru" -> "Новое"; "ur" -> "نیا"; "id" -> "Baru"; "de" -> "Neu"
    "ja" -> "新着"; "ko" -> "최신"; "it" -> "Nuovo"; "vi" -> "Mới"; else -> "New"
}
