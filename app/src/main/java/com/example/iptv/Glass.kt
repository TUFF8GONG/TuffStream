package com.example.iptv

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

/** Arka plan yakalama: tabın altındaki içerik (arka plan + liste) Picture olarak kaydedilir, seçili tabda büyütülüp bulanık gösterilir. */
class Backdrop {
    /** Android 10+: RenderNode (donanım hızlandırmalı kayıt; alt katmanlar da doğru yakalanır). Daha eskide null. */
    val node: Any? = if (Build.VERSION.SDK_INT >= 29) { try { BackdropRn.create() } catch (_: Throwable) { null } } else null
    /** Üst yüzey katmanı (LensOverlay) için ayrı kayıt: her düğümün tek ebeveyni olsun. */
    val node2: Any? = if (HEADER_LENS && Build.VERSION.SDK_INT >= 33) { try { BackdropRn.create() } catch (_: Throwable) { null } } else null
    @Volatile var ready = false
    @Volatile var ox = 0f
    @Volatile var oy = 0f
    val tickState = mutableStateOf(0)
    var counter = 0
    @Volatile var coords: androidx.compose.ui.layout.LayoutCoordinates? = null
    @Volatile var w = 0
    @Volatile var h = 0
}

@androidx.annotation.RequiresApi(29)
object BackdropRn {
    fun create(): Any = android.graphics.RenderNode("backdrop")
    fun begin(n: Any, w: Int, h: Int): android.graphics.Canvas {
        val r = n as android.graphics.RenderNode
        r.setPosition(0, 0, w, h)
        return r.beginRecording(w, h)
    }
    fun end(n: Any) { (n as android.graphics.RenderNode).endRecording() }
    fun draw(c: android.graphics.Canvas, n: Any): Boolean {
        if (!c.isHardwareAccelerated) return false
        c.drawRenderNode(n as android.graphics.RenderNode)
        return true
    }
}

/**
 * Üst düğme/arama/kategori/A-Z yüzeyleri için TEK tam ekran mercek katmanı (LensOverlay). Önceki tasarımda her yüzeyin ayrı
 * mercek düğümü aynı RenderNode'u çizdiği için Xiaomi (MiBackgroundBlurBlend) cihazlarda RenderThread yığın taşmasıyla çöktü.
 */
const val HEADER_LENS = true

/** Cam mercek efekti açık/kapalı (çökme algılanırsa kendiliğinden kapanır). */
object LensPref {
    var enabled by mutableStateOf(true)
    /** Açılıştan kısa süre sonra true olur: ilk karelerde mercek çizilmez (soğuk açılışta yerel çökme görüldü). */
    var warm by mutableStateOf(false)
    val active: Boolean get() = enabled && warm
    fun load(ctx: Context) {
        try { enabled = ctx.getSharedPreferences("lens", Context.MODE_PRIVATE).getBoolean("on", true) } catch (_: Throwable) {}
    }
    fun set(ctx: Context, v: Boolean) {
        enabled = v
        try { ctx.getSharedPreferences("lens", Context.MODE_PRIVATE).edit().putBoolean("on", v).apply() } catch (_: Throwable) {}
    }
}

class LensItem(val shape: Shape) {
    @Volatile var coords: androidx.compose.ui.layout.LayoutCoordinates? = null
    @Volatile var alpha: () -> Float = { 1f }
}

class LensRegistry {
    val items = LinkedHashMap<Int, LensItem>()
    val version = mutableStateOf(0)
    var overlayOn by mutableStateOf(false)
    var nextId = 0
}

val LocalLensAlpha = staticCompositionLocalOf<() -> Float> { { 1f } }

class Backdrops {
    val bg = Backdrop()
    val content = Backdrop()
    val lens = LensRegistry()
}

val LocalBackdrops = androidx.compose.runtime.compositionLocalOf<Backdrops?> { null }

fun Modifier.recordBackdrop(b: Backdrop): Modifier =
    this
        .onGloballyPositioned { c ->
            val p = c.positionInRoot()
            b.ox = p.x; b.oy = p.y
            b.coords = c
        }
        .drawWithContent {
            val node = b.node
            val w = size.width.toInt()
            val h = size.height.toInt()
            b.w = w; b.h = h
            if (node == null || Build.VERSION.SDK_INT < 29 || w <= 0 || h <= 0 || !LensPref.active) {
                drawContent()
            } else {
                var ok = false
                for (idx in 0..1) {
                    val target = if (idx == 0) node else b.node2
                    if (target == null) continue
                    try {
                        val rc = BackdropRn.begin(target, w, h)
                        try {
                            // İçeriği kendi çizim bağlamının tuvaline yönlendir (yeni bir CanvasDrawScope içeriği yakalamaz)
                            val scope = this@drawWithContent
                            val dc = scope.drawContext
                            val prev = dc.canvas
                            dc.canvas = androidx.compose.ui.graphics.Canvas(rc)
                            try {
                                scope.drawContent()
                            } finally {
                                dc.canvas = prev
                            }
                            if (idx == 0) ok = true
                        } finally {
                            BackdropRn.end(target)
                        }
                    } catch (_: Throwable) {
                        if (idx == 0) ok = false
                    }
                }
                if (ok) {
                    b.ready = true
                    b.counter++
                    b.tickState.value = b.counter // yalnızca yazılır (okunmaz): mercek yeniden çizilsin
                }
                // Asıl ekran normal çizilir; kayıt düğümü yalnızca mercek tarafından kullanılır (iki ayrı ebeveyn olmaz)
                drawContent()
            }
        }

/** Android 13+ için sıvı cam mercek (AGSL): merkezde büyütme, kenarda kırılma, renk ayrışması ve kenar ışığı. */
@androidx.annotation.RequiresApi(33)
object LensFx {
    private const val SRC = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float bevel;
uniform float magnify;
uniform float strength;

half4 main(float2 p) {
    float2 c = size * 0.5;
    float2 q = p - c;
    float2 b = c - float2(radius, radius);
    float2 d = abs(q) - b;
    float outside = length(max(d, float2(0.0, 0.0)));
    float sdf = outside + min(max(d.x, d.y), 0.0) - radius;
    float edge = 1.0 - clamp(-sdf / bevel, 0.0, 1.0);
    float2 g;
    if (d.x > 0.0 && d.y > 0.0) {
        g = normalize(d) * sign(q);
    } else if (d.x > d.y) {
        g = float2(sign(q.x), 0.0);
    } else {
        g = float2(0.0, sign(q.y));
    }
    float e2 = edge * edge;
    float2 base = c + q / magnify;
    float2 off = -g * (strength * e2);
    float disp = 0.28;
    float2 lo = float2(1.0, 1.0);
    float2 hi = size - float2(1.0, 1.0);
    float2 s0 = clamp(base + off * (1.0 + disp), lo, hi);
    float2 s1 = clamp(base + off, lo, hi);
    float2 s2 = clamp(base + off * (1.0 - disp), lo, hi);
    half4 c1 = content.eval(s1);
    if (c1.a < 0.5) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }
    half3 col = half3(content.eval(s0).r, c1.g, content.eval(s2).b);
    float2 L = normalize(float2(-0.5, -0.85));
    float lit = max(dot(g, L), 0.0);
    float lit2 = max(dot(g, -L), 0.0);
    float rim = pow(edge, 5.0);
    col += half3(0.55 * rim * lit + 0.20 * rim * lit2);
    return half4(col, 1.0);
}
"""

    fun newShader(): Any = android.graphics.RuntimeShader(SRC)

    fun androidEffect(shader: Any, w: Float, h: Float, dp: Float): android.graphics.RenderEffect {
        val sh = shader as android.graphics.RuntimeShader
        val m = minOf(w, h)
        sh.setFloatUniform("size", w, h)
        sh.setFloatUniform("radius", m / 2f)
        sh.setFloatUniform("bevel", minOf(16f * dp, m * 0.30f))
        sh.setFloatUniform("magnify", 1.35f)
        sh.setFloatUniform("strength", minOf(12f * dp, m * 0.22f))
        val lens = android.graphics.RenderEffect.createRuntimeShaderEffect(sh, "content")
        val blur = android.graphics.RenderEffect.createBlurEffect(3f * dp, 3f * dp, android.graphics.Shader.TileMode.CLAMP)
        return android.graphics.RenderEffect.createChainEffect(lens, blur)
    }

    fun effect(shader: Any, w: Float, h: Float, dp: Float): androidx.compose.ui.graphics.RenderEffect =
        androidEffect(shader, w, h, dp).asComposeRenderEffect()
}


/** Mercek yüzeyi: tint yok (arkadan LensOverlay görünür), yalnızca ince perde, parlaklık ve kenar. */
@Composable
fun Modifier.glassClear(shape: Shape): Modifier {
    val dark = LocalIsDark.current
    val veil = if (dark) Color(0xFF14102E).copy(alpha = 0.26f) else Color.White.copy(alpha = 0.24f)
    val sheen = Color.White.copy(alpha = if (dark) 0.12f else 0.40f)
    val edgeTop = Color.White.copy(alpha = if (dark) 0.55f else 0.95f)
    val edgeBottom = Color.White.copy(alpha = if (dark) 0.10f else 0.25f)
    return this
        .clip(shape)
        .background(veil)
        .background(Brush.verticalGradient(listOf(sheen, Color.Transparent)))
        .border(1.dp, Brush.verticalGradient(listOf(edgeTop, edgeBottom)), shape)
}

@Composable
fun Modifier.lensGlass(shape: Shape = CircleShape, purple: Boolean = false): Modifier {
    val bd = LocalBackdrops.current
    if (!HEADER_LENS || bd == null || Build.VERSION.SDK_INT < 33 || !LensPref.active || !bd.lens.overlayOn) {
        return this.glass(shape, purple)
    }
    val item = remember { LensItem(shape) }
    item.alpha = LocalLensAlpha.current
    val id = remember { bd.lens.nextId++ }
    DisposableEffect(bd) {
        bd.lens.items[id] = item
        bd.lens.version.value++
        onDispose {
            bd.lens.items.remove(id)
            bd.lens.version.value++
        }
    }
    return this
        .glassClear(shape)
        .onGloballyPositioned { co ->
            item.coords = co
            bd.lens.version.value++
        }
}

/** Birden çok cam yüzey için tek shader: her dikdörtgenin içinde büyütme, kenarda kırılma, renk ayrışması ve kenar ışığı. */
@androidx.annotation.RequiresApi(33)
object LensMulti {
    private const val SRC = """
uniform shader content;
uniform float2 screen;
uniform float count;
uniform float dp;
uniform float4 rects[16];
uniform float4 info[16];

half4 sampleAt(float2 s) {
    return content.eval(clamp(s, float2(1.0, 1.0), screen - float2(1.0, 1.0)));
}

half4 main(float2 p) {
    for (int i = 0; i < 16; i++) {
        if (float(i) >= count) { break; }
        float4 r = rects[i];
        float4 inf = info[i];
        float2 hs = r.zw * 0.5;
        float2 c = r.xy + hs;
        float2 q = p - c;
        float rad = inf.x;
        float2 b = hs - float2(rad, rad);
        float2 d = abs(q) - b;
        float sdf = length(max(d, float2(0.0, 0.0))) + min(max(d.x, d.y), 0.0) - rad;
        if (sdf < 0.0) {
            float m = min(r.z, r.w);
            float bevel = max(min(16.0 * dp, m * 0.30), 1.0);
            float strength = min(12.0 * dp, m * 0.22);
            float edge = 1.0 - clamp(-sdf / bevel, 0.0, 1.0);
            float2 g;
            if (d.x > 0.0 && d.y > 0.0) {
                g = normalize(d) * sign(q);
            } else if (d.x > d.y) {
                g = float2(sign(q.x), 0.0);
            } else {
                g = float2(0.0, sign(q.y));
            }
            float e2 = edge * edge;
            float2 base = c + q / 1.35;
            float2 off = -g * (strength * e2);
            float disp = 0.28;
            float o = 2.0 * dp;
            float2 s1 = base + off;
            float2 s0 = base + off * (1.0 + disp);
            float2 s2 = base + off * (1.0 - disp);
            half4 a1 = (sampleAt(s1) + sampleAt(s1 + float2(o, 0.0)) + sampleAt(s1 - float2(o, 0.0))
                      + sampleAt(s1 + float2(0.0, o)) + sampleAt(s1 - float2(0.0, o))) * 0.2;
            half4 a0 = (sampleAt(s0) + a1) * 0.5;
            half4 a2 = (sampleAt(s2) + a1) * 0.5;
            half3 col = half3(a0.r, a1.g, a2.b);
            float2 L = normalize(float2(-0.5, -0.85));
            float lit = max(dot(g, L), 0.0);
            float lit2 = max(dot(g, -L), 0.0);
            float rim = pow(edge, 5.0);
            col += half3(0.55 * rim * lit + 0.20 * rim * lit2);
            float al = inf.y;
            return half4(col * al, al);
        }
    }
    return half4(0.0, 0.0, 0.0, 0.0);
}
"""

    fun newShader(): Any = android.graphics.RuntimeShader(SRC)

    fun effect(shader: Any, n: Int, rects: FloatArray, info: FloatArray, w: Float, h: Float, dp: Float): androidx.compose.ui.graphics.RenderEffect {
        val sh = shader as android.graphics.RuntimeShader
        sh.setFloatUniform("screen", w, h)
        sh.setFloatUniform("count", n.toFloat())
        sh.setFloatUniform("dp", dp)
        sh.setFloatUniform("rects", rects)
        sh.setFloatUniform("info", info)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(sh, "content").asComposeRenderEffect()
    }
}

/** Tek tam ekran mercek katmanı: arka plan + liste kaydını bir kez çizer, shader kayıtlı tüm cam yüzeylerin içini işler. */
@Composable
fun LensOverlay(bd: Backdrops) {
    if (!HEADER_LENS || Build.VERSION.SDK_INT < 33 || !LensPref.active) return
    val shader = remember { try { LensMulti.newShader() } catch (_: Throwable) { null } }
    if (shader == null) return
    DisposableEffect(Unit) {
        bd.lens.overlayOn = true
        onDispose { bd.lens.overlayOn = false }
    }
    val org = remember { FloatArray(2) }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { co -> val p = co.positionInRoot(); org[0] = p.x; org[1] = p.y }
            .graphicsLayer {
                bd.lens.version.value // yüzeyler değişince
                bd.content.tickState.value // liste değişince
                val rects = FloatArray(64)
                val info = FloatArray(64)
                var n = 0
                for (it in bd.lens.items.values) {
                    if (n >= 16) break
                    val co = it.coords ?: continue
                    if (!co.isAttached) continue
                    val a = it.alpha().coerceIn(0f, 1f)
                    val w = co.size.width.toFloat()
                    val h = co.size.height.toFloat()
                    if (a < 0.01f || w <= 0f || h <= 0f) continue
                    val p = co.positionInRoot()
                    val half = minOf(w, h) / 2f
                    val r = ((it.shape as? androidx.compose.foundation.shape.CornerBasedShape)
                        ?.topStart?.toPx(androidx.compose.ui.geometry.Size(w, h), this) ?: half).coerceIn(0f, half)
                    rects[n * 4] = p.x - org[0]
                    rects[n * 4 + 1] = p.y - org[1]
                    rects[n * 4 + 2] = w
                    rects[n * 4 + 3] = h
                    info[n * 4] = r
                    info[n * 4 + 1] = a
                    n++
                }
                renderEffect = LensMulti.effect(shader, n, rects, info, size.width, size.height, density)
            }
            .drawBehind {
                bd.content.tickState.value
                drawIntoCanvas { cv ->
                    val nc = cv.nativeCanvas
                    for (b in listOf(bd.bg, bd.content)) {
                        val n2 = b.node2
                        if (b.ready && n2 != null && Build.VERSION.SDK_INT >= 29) {
                            nc.save()
                            nc.translate(b.ox - org[0], b.oy - org[1])
                            BackdropRn.draw(nc, n2)
                            nc.restore()
                        }
                    }
                }
            }
    )
}

/** Tüm ekranların ortak zemini: tema arka planı + yan güvenli alanlar (yatay modda çentik/gezinme çubuğu). */
@Composable
fun ScreenSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val fancy = LocalGlassTheme.current
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val backdrops = remember { Backdrops() }
    Surface(
        modifier.fillMaxSize(),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().recordBackdrop(backdrops.bg)) {
            if (fancy) {
                val bg = when (LocalThemeMode.current) {
                    ThemeMode.RED -> if (landscape) R.drawable.bg_red_land else R.drawable.bg_red_port
                    ThemeMode.YELLOW -> if (landscape) R.drawable.bg_yellow_land else R.drawable.bg_yellow_port
                    else -> if (landscape) R.drawable.bg_glass_land else R.drawable.bg_glass_port
                }
                Image(
                    painterResource(bg),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds
                )
            } else {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
            }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
                    )
            ) {
                CompositionLocalProvider(LocalBackdrops provides backdrops) { content() }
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
    val bd = LocalBackdrops.current
    val pos = remember { floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f) } // [0,1] kök, [2,3] arka plan, [4,5] içerik (kendi koordinatlarında)
    val lensShader = remember { if (Build.VERSION.SDK_INT >= 33) try { LensFx.newShader() } catch (_: Throwable) { null } else null }
    Box(
        modifier
            .clip(CircleShape)
            .onGloballyPositioned { co ->
                val p = co.positionInRoot(); pos[0] = p.x; pos[1] = p.y
                try {
                    bd?.bg?.coords?.takeIf { it.isAttached }?.let { r -> val q = r.localPositionOf(co, androidx.compose.ui.geometry.Offset.Zero); pos[2] = q.x; pos[3] = q.y }
                    bd?.content?.coords?.takeIf { it.isAttached }?.let { r -> val q = r.localPositionOf(co, androidx.compose.ui.geometry.Offset.Zero); pos[4] = q.x; pos[5] = q.y }
                } catch (_: Throwable) {}
            }
            .clickable(onClick = onClick)
    ) {
        // Mercek: tabın arkasındaki içerik büyütülür ve bulanıklaştırılır
        if (lens > 0.01f && bd != null && LensPref.active) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = lens
                        if (Build.VERSION.SDK_INT >= 33 && lensShader != null) {
                            renderEffect = LensFx.effect(lensShader, size.width, size.height, density)
                        } else if (Build.VERSION.SDK_INT >= 31) {
                            renderEffect = androidx.compose.ui.graphics.BlurEffect(6f, 6f, androidx.compose.ui.graphics.TileMode.Clamp)
                        }
                    }
                    .drawBehind {
                        bd.content.tickState.value // içerik değişince yeniden çiz
                        val k = if (Build.VERSION.SDK_INT >= 33 && lensShader != null) 1f else 1.45f
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        drawIntoCanvas { cv ->
                            val nc = cv.nativeCanvas
                            for (b in listOf(bd.bg, bd.content)) {
                                val n = b.node
                                val rx = if (b === bd.bg) pos[2] else pos[4]
                                val ry = if (b === bd.bg) pos[3] else pos[5]
                                if (b.ready && n != null && Build.VERSION.SDK_INT >= 29) {
                                    nc.save()
                                    nc.translate(cx, cy)
                                    nc.scale(k, k)
                                    nc.translate(-(rx + cx), -(ry + cy))
                                    val r = BackdropRn.draw(nc, n)
                                    nc.restore()
                                }
                            }
                        }
                        // hafif ışık: cam hissi
                        drawRect(Color.White.copy(alpha = 0.07f))
                    }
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
                .glass(CircleShape)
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
        modifier.glass(RoundedCornerShape(28.dp)).padding(6.dp),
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
