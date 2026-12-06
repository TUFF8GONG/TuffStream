package com.example.iptv

import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import android.content.res.Configuration
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal val AmoledScheme = darkColorScheme(
    primary = Color(0xFF64B5F6), onPrimary = Color.Black,
    background = Color.Black, onBackground = Color.White,
    surface = Color.Black, onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1E), onSurfaceVariant = Color(0xFFB0B0B8),
    surfaceContainer = Color(0xFF111113),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF26262A),
    outline = Color(0xFF3A3A3C)
)

internal val GlassScheme = darkColorScheme(
    primary = Color(0xFFB794FF), onPrimary = Color(0xFF1B0B3D),
    background = Color(0xFF02041E), onBackground = Color.White,
    surface = Color(0xFF02041E), onSurface = Color.White,
    surfaceVariant = Color(0xFF14164F), onSurfaceVariant = Color(0xFFC9C4EA),
    surfaceContainer = Color(0xFF0E1040),
    surfaceContainerHigh = Color(0xFF171A55),
    surfaceContainerHighest = Color(0xFF20226A),
    outline = Color(0xFF3F3F8A)
)

// iOS / San Francisco görünümüne en yakın, lisansı serbest (SIL OFL) font: Inter
private val InterFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

private val AppTypography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = InterFamily),
        displayMedium = t.displayMedium.copy(fontFamily = InterFamily),
        displaySmall = t.displaySmall.copy(fontFamily = InterFamily),
        headlineLarge = t.headlineLarge.copy(fontFamily = InterFamily),
        headlineMedium = t.headlineMedium.copy(fontFamily = InterFamily),
        headlineSmall = t.headlineSmall.copy(fontFamily = InterFamily),
        titleLarge = t.titleLarge.copy(fontFamily = InterFamily),
        titleMedium = t.titleMedium.copy(fontFamily = InterFamily),
        titleSmall = t.titleSmall.copy(fontFamily = InterFamily),
        bodyLarge = t.bodyLarge.copy(fontFamily = InterFamily),
        bodyMedium = t.bodyMedium.copy(fontFamily = InterFamily),
        bodySmall = t.bodySmall.copy(fontFamily = InterFamily),
        labelLarge = t.labelLarge.copy(fontFamily = InterFamily),
        labelMedium = t.labelMedium.copy(fontFamily = InterFamily),
        labelSmall = t.labelSmall.copy(fontFamily = InterFamily)
    )
}

internal val RedScheme = darkColorScheme(
    primary = Color(0xFFFF8A80), onPrimary = Color(0xFF3B0508),
    background = Color(0xFF140204), onBackground = Color.White,
    surface = Color(0xFF140204), onSurface = Color.White,
    surfaceVariant = Color(0xFF3A0D12), onSurfaceVariant = Color(0xFFEBC6C6),
    surfaceContainer = Color(0xFF260609),
    surfaceContainerHigh = Color(0xFF34090E),
    surfaceContainerHighest = Color(0xFF441018),
    outline = Color(0xFF7A2A30)
)

internal val YellowScheme = darkColorScheme(
    primary = Color(0xFFD4B14E), onPrimary = Color(0xFF2A2000),
    background = Color(0xFF13100A), onBackground = Color.White,
    surface = Color(0xFF13100A), onSurface = Color.White,
    surfaceVariant = Color(0xFF3A3212), onSurfaceVariant = Color(0xFFDCD3B4),
    surfaceContainer = Color(0xFF211C0B),
    surfaceContainerHigh = Color(0xFF2E2710),
    surfaceContainerHighest = Color(0xFF3A3215),
    outline = Color(0xFF7A6A2A)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1E88E5),
    background = Color(0xFFF2F2F7),
    surface = Color(0xFFF2F2F7)
)

private const val RECENT_CAT = "__recent__"
private const val DL_CAT = "__downloads__"

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        splash.setOnExitAnimationListener { provider ->
            try {
                val root = provider.view
                val icon: android.view.View? = try { provider.iconView } catch (e: Throwable) { null }
                if (icon == null) {
                    root.animate().alpha(0f).setDuration(250)
                        .withEndAction { provider.remove() }.start()
                } else {
                    // Önce hafifçe küçül, sonra TV simgesi yumuşakça büyüyerek uygulamaya açıl
                    icon.animate().scaleX(0.9f).scaleY(0.9f).setDuration(140)
                        .setInterpolator(android.view.animation.DecelerateInterpolator())
                        .withEndAction {
                            icon.animate().scaleX(16f).scaleY(16f).alpha(0f).setDuration(520)
                                .setInterpolator(android.view.animation.AccelerateInterpolator(1.6f)).start()
                            root.animate().alpha(0f).setStartDelay(160).setDuration(380)
                                .withEndAction { provider.remove() }.start()
                        }.start()
                }
            } catch (e: Throwable) {
                try { provider.remove() } catch (_: Throwable) {}
            }
        }
        LensPref.load(this)
        CrashLog.install(this)
        Tv.detect(this)
        super.onCreate(savedInstanceState)
        // Logo/poster yükleme: geçişsiz, bellek + disk önbellekli (ilk kaydırmadaki takılmayı azaltır)
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(this)
                .crossfade(false)
                .respectCacheHeaders(false)
                .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.25).build() }
                .diskCache { coil.disk.DiskCache.Builder().directory(cacheDir.resolve("img")).maxSizePercent(0.02).build() }
                .build()
        )
        setContent {
            val sysDark = isSystemInDarkTheme()
            val mode = vm.themeMode
            val dark = when (mode) {
                ThemeMode.GLASS, ThemeMode.RED, ThemeMode.YELLOW, ThemeMode.AMOLED -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> sysDark
            }
            val fancy = mode == ThemeMode.GLASS || mode == ThemeMode.RED || mode == ThemeMode.YELLOW
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                this@MainActivity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            CompositionLocalProvider(
                LocalIsDark provides dark,
                LocalGlassTheme provides fancy,
                LocalThemeMode provides mode,
                LocalLayoutDirection provides (if (L.isRtl()) LayoutDirection.Rtl else LayoutDirection.Ltr)
            ) {
                MaterialTheme(
                    colorScheme = when (mode) {
                        ThemeMode.GLASS -> GlassScheme
                        ThemeMode.RED -> RedScheme
                        ThemeMode.YELLOW -> YellowScheme
                        else -> if (dark) AmoledScheme else LightScheme
                    },
                    typography = AppTypography
                ) {
                    ScreenSurface { TvIndication { App(vm) } }
                }
            }
        }
    }
}

@Composable
fun App(vm: MainViewModel) {
    Box(Modifier.fillMaxSize()) {
        if (vm.api != null) MainScreen(vm)
        if (vm.api == null || vm.showAddAccount) {
            LoginScreen(vm, onCancel = vm.api?.let { { vm.showAddAccount = false } })
        }
    }
}

// ───────────────────────── Giriş / hesap ekle ─────────────────────────

@Composable
fun ServiceCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).clickable(onClick = onClick).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

@Composable
private fun LoginColumn(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().systemBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            content()
        }
    }
}

private fun displayName(context: android.content.Context, uri: Uri): String {
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getString(0)
                if (!n.isNullOrBlank()) return n
            }
        }
    } catch (_: Exception) {
    }
    return uri.lastPathSegment ?: "playlist.m3u"
}

private fun commitAutofill(context: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT >= 26) {
        try {
            context.getSystemService(android.view.autofill.AutofillManager::class.java)?.commit()
        } catch (_: Exception) {
        }
    }
}

/** Google Parola Yöneticisi / sistem otomatik doldurma desteği (Compose 1.6 için elle bağlanır). */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.autofill(types: List<AutofillType>, onFill: (String) -> Unit): Modifier = composed {
    val autofill = LocalAutofill.current
    val tree = LocalAutofillTree.current
    val node = remember { AutofillNode(onFill = onFill, autofillTypes = types) }
    tree += node
    this
        .onGloballyPositioned { node.boundingBox = it.boundsInWindow() }
        .onFocusChanged { st ->
            if (st.isFocused) autofill?.requestAutofillForNode(node)
            else autofill?.cancelAutofillForNode(node)
        }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LoginScreen(vm: MainViewModel, onCancel: (() -> Unit)?) {
    val context = LocalContext.current
    var type by rememberSaveable { mutableStateOf<BackendType?>(null) }
    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var pass by rememberSaveable { mutableStateOf("") }
    var showPass by rememberSaveable { mutableStateOf(false) }
    var m3uName by rememberSaveable { mutableStateOf("") }
    var m3uLink by rememberSaveable { mutableStateOf("") }
    var fileUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            fileUri = uri
            fileName = displayName(context, uri)
        }
    }
    BackHandler(enabled = type != null || onCancel != null) {
        if (type != null) {
            type = null
            vm.clearLoginError()
        } else {
            onCancel?.invoke()
        }
    }

    ScreenSurface {
        val t = type
        if (t == null) {
            LoginColumn {
                Image(painterResource(R.drawable.logo), null, Modifier.size(96.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    if (onCancel != null) L.t("Hesap ekle", "Add account") else L.t("Hoş geldin", "Welcome"),
                    style = MaterialTheme.typography.headlineLarge
                )
                Text(
                    L.t("Bağlanmak istediğin servisi seç", "Choose a service to connect"),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(24.dp))
                ServiceCard(
                    Icons.Filled.LiveTv, "IPTV",
                    L.t("Xtream Codes · canlı TV, filmler, diziler", "Xtream Codes · live TV, movies, series")
                ) { vm.clearLoginError(); type = BackendType.XTREAM }
                Spacer(Modifier.height(12.dp))
                ServiceCard(
                    Icons.Filled.VideoLibrary, "Jellyfin",
                    L.t("Kendi medya sunucun · filmler, diziler", "Your own media server · movies, series")
                ) { vm.clearLoginError(); type = BackendType.JELLYFIN }
                Spacer(Modifier.height(12.dp))
                ServiceCard(
                    Icons.Filled.Link, "M3U",
                    L.t("Oynatma listesi · bağlantı ya da dosya", "Playlist · link or file")
                ) { vm.clearLoginError(); type = BackendType.M3U }
                if (onCancel != null) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.t("Hesaplarıma dön", "Back to my accounts"))
                    }
                }
            }
        } else {
            val jelly = t == BackendType.JELLYFIN
            val m3u = t == BackendType.M3U
            LoginColumn {
                Image(painterResource(R.drawable.logo), null, Modifier.size(72.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    when (t) {
                        BackendType.JELLYFIN -> L.t("Jellyfin girişi", "Jellyfin sign-in")
                        BackendType.M3U -> L.t("M3U oynatma listesi", "M3U playlist")
                        else -> L.t("IPTV girişi", "IPTV sign-in")
                    },
                    style = MaterialTheme.typography.headlineLarge
                )
                Spacer(Modifier.height(20.dp))
                if (m3u) {
                    OutlinedTextField(
                        m3uName, { m3uName = it }, Modifier.fillMaxWidth(),
                        label = { Text(L.t("Ad (isteğe bağlı)", "Name (optional)")) }, singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        m3uLink, { m3uLink = it }, Modifier.fillMaxWidth(),
                        label = { Text(L.t("Oynatma listesi bağlantısı (.m3u)", "Playlist link (.m3u)")) },
                        singleLine = true,
                        enabled = fileUri == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(L.t("ya da", "or"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { picker.launch("*/*") }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (fileUri != null) fileName else L.t("Dosya seç", "Choose file"),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (fileUri != null) {
                            IconButton(onClick = { fileUri = null; fileName = "" }) {
                                Icon(Icons.Filled.Close, L.t("Temizle", "Clear"))
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        server, { server = it }, Modifier.fillMaxWidth(),
                        label = { Text(L.t("Sunucu (alan adı veya IP:port)", "Server (domain or IP:port)")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        user, { user = it },
                        Modifier.fillMaxWidth().autofill(listOf(AutofillType.Username, AutofillType.EmailAddress)) { user = it },
                        label = { Text(L.t("Kullanıcı adı", "Username")) }, singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            pass, { pass = it },
                            Modifier.weight(1f).autofill(listOf(AutofillType.Password)) { pass = it },
                            label = { Text(if (jelly) L.t("Şifre (varsa)", "Password (if any)") else L.t("Şifre", "Password")) },
                            singleLine = true,
                            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                        )
                        Spacer(Modifier.width(8.dp))
                        GlassIconButton(
                            if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            if (showPass) L.t("Parolayı gizle", "Hide password") else L.t("Parolayı göster", "Show password"),
                            size = 44.dp, width = 64.dp
                        ) { showPass = !showPass }
                    }
                }
                vm.loginError?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (m3u) vm.addM3u(m3uName, m3uLink, fileUri)
                        else {
                            commitAutofill(context)   // parola yöneticisine kaydetme önerisi
                            vm.addAccount(t, server, user, pass)
                        }
                    },
                    enabled = !vm.loginLoading,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    if (vm.loginLoading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else Text(if (m3u) L.t("Ekle", "Add") else L.t("Giriş yap", "Sign in"))
                }
                TextButton(onClick = { type = null; vm.clearLoginError() }) { Text(L.t("Geri", "Back")) }
                if (onCancel != null) {
                    TextButton(onClick = { vm.clearLoginError(); onCancel() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.t("Hesaplarıma dön", "Back to my accounts"))
                    }
                }
            }
        }
    }
}

// ───────────────────────── Ana ekran ─────────────────────────

@Composable
fun MainScreen(vm: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(ContentType.LIVE) }
    val density = LocalDensity.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var navH by remember { mutableStateOf(64.dp) }
    var topTick by remember { mutableStateOf(0) }
    var miniV by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { PlayerSession.recentSink = { t, id -> vm.addRecent(t, id) } }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1500); LensPref.warm = true }

    // Aşağı kaydırırken üst/alt menüler solar; kaydırma durunca ya da yukarı kaydırınca hemen geri gelir
    var chromeVisible by remember { mutableStateOf(true) }

    // Dizi / favori / maç ekranı açılınca arama odağını ve klavyeyi kapat (imleç taşması olmasın)
    val dismissKb = rememberKeyboardDismiss()
    val anyOverlay = vm.openSeries != null || vm.showFavorites || vm.showFootball || vm.albumItem != null
    LaunchedEffect(anyOverlay) { if (anyOverlay) dismissKb() }
    LaunchedEffect(vm.liveJump) { if (vm.liveJump != null) tab = ContentType.LIVE }

    Box(Modifier.fillMaxSize()) {
        // Müzik sekmesi yalnızca sunucuda müzik kütüphanesi varsa görünür
        val musicOk = vm.items[ContentType.MUSIC]?.isNotEmpty() == true
        val tabs = (vm.api?.types ?: ContentType.values().toList()).filter { it != ContentType.MUSIC || musicOk }
        LaunchedEffect(vm.activeId, vm.api) { if (vm.api?.types?.contains(ContentType.MUSIC) == true) vm.load(ContentType.MUSIC) }
        val miniExtra = if (Music.hasMedia && !Music.expanded) 72.dp else 0.dp
        val cur = if (tab in tabs) tab else tabs.first()
        if (vm.offline && !vm.items.containsKey(cur)) {
            OfflineScreen(
                vm,
                bottomPad = (if (landscape) navInset + 16.dp else navH + navInset + 32.dp) + miniExtra,
                startPad = if (landscape) 92.dp else 0.dp
            )
        } else {
            ContentScreen(
                vm = vm,
                type = cur,
                bottomPad = (if (landscape) navInset + 16.dp else navH + navInset + 32.dp) + miniExtra,
                startPad = if (landscape) 92.dp else 0.dp,
                landscape = landscape,
                chromeVisible = chromeVisible,
                onChromeVisible = { chromeVisible = it || Tv.isTv },
                scrollTopTick = topTick,
                onCollapsed = { miniV = it }
            )
        }

        // Alt menü: aşağı kaydırınca küçülür, yukarı kaydırınca ya da menüye dokununca açılır
        if (landscape) {
            // Sol sütun: kaydırınca dikey mini arama çubuğu belirir, hap menü onun altında biraz aşağı kayar
            Column(
                Modifier.align(Alignment.CenterStart).padding(start = 12.dp).animateContentSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedVisibility(
                    visible = miniV,
                    enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
                    exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
                ) {
                    MiniBarVertical(vm, onExpand = { topTick++ })
                }
                GlassRail(
                    tabs = tabs,
                    selected = cur,
                    compact = !chromeVisible,
                    onSelect = { if (it != cur) tab = it; vm.searchQuery = ""; topTick++ },
                    onExpand = { chromeVisible = true }
                )
            }
        } else {
            GlassNav(
                tabs = tabs,
                selected = cur,
                compact = !chromeVisible,
                onSelect = { if (it != cur) tab = it; vm.searchQuery = ""; topTick++ },
                onExpand = { chromeVisible = true },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 12.dp)
                    .onSizeChanged {
                        val h = with(density) { it.height.toDp() }
                        if (h > navH) navH = h
                    }
            )
        }

        if (vm.showFavorites) FavoritesScreen(vm)
        if (vm.openSeries != null) SeriesDetail(vm)
        if (vm.showFootball) FootballScreen(vm)
        if (vm.albumItem != null) AlbumDetail(vm)

        // Mini oynatıcı: müzik çalarken her ekranda altta durur, dokununca tam ekran açılır
        if (Music.hasMedia && !Music.expanded) {
            val overlay = vm.openSeries != null || vm.showFavorites || vm.showFootball || vm.albumItem != null
            MiniPlayer(
                Modifier.align(Alignment.BottomCenter).padding(
                    start = if (landscape) 108.dp else 16.dp, end = 16.dp,
                    bottom = navInset + 12.dp + (if (!landscape && !overlay) navH + 8.dp else 0.dp)
                )
            )
        }
        if (Music.hasMedia && Music.expanded) NowPlayingScreen()
    }
}

// ───────────────────────── Hesap menüsü (cam, mor) ─────────────────────────

private enum class MenuDialog { THEME, LANG, PLAYER, ABOUT }

@Composable
private fun MenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    color: Color = Color.White,
    bold: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = color)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun MenuDivider() {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp).height(0.7.dp)
            .background(Color.White.copy(alpha = 0.14f))
    )
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected, onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary, unselectedColor = Color.White.copy(alpha = 0.6f))
        )
        Text(label)
    }
}

@Composable
fun AccountButton(vm: MainViewModel, size: Dp = 44.dp, width: Dp = size, plain: Boolean = false, menuToRight: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<MenuDialog?>(null) }
    val density = LocalDensity.current
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.85f).dp

    Box {
        if (plain) {
            Box(Modifier.size(size).clip(CircleShape).clickable { open = true }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.AccountCircle, L.t("Hesabım", "My account"), Modifier.size(22.dp))
            }
        } else {
            GlassIconButton(Icons.Filled.AccountCircle, L.t("Hesabım", "My account"), size = size, width = width, lens = true) { open = true }
        }

        if (open) {
            Popup(
                alignment = if (menuToRight) Alignment.TopStart else Alignment.TopEnd,
                offset = if (menuToRight) IntOffset(with(density) { (size + 10.dp).roundToPx() }, 0)
                else IntOffset(0, with(density) { (size + 8.dp).roundToPx() }),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true)
            ) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Column(
                        Modifier
                            .width(290.dp)
                            .heightIn(max = maxH)
                            .glass(RoundedCornerShape(26.dp), purple = true)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            L.t("Hesaplar", "Accounts"),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                        )
                        vm.accounts.forEach { acc ->
                            val active = acc.id == vm.activeId
                            MenuRow(
                                icon = when (acc.type) {
                                    BackendType.JELLYFIN -> Icons.Filled.VideoLibrary
                                    BackendType.M3U -> Icons.Filled.Link
                                    else -> Icons.Filled.LiveTv
                                },
                                title = acc.name,
                                subtitle = acc.type.label + " · " + (
                                    if (acc.server.startsWith("file:")) L.t("Yerel dosya", "Local file")
                                    else (Uri.parse(acc.server).host ?: acc.server)
                                ),
                                color = if (active) MaterialTheme.colorScheme.primary else Color.White,
                                bold = active,
                                trailing = {
                                    if (active) Icon(Icons.Filled.CheckCircle, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                },
                                onClick = { open = false; vm.switchAccount(acc.id) }
                            )
                        }
                        MenuDivider()
                        MenuRow(Icons.Filled.PersonAdd, L.t("Hesap ekle", "Add account")) {
                            open = false; vm.openAddAccount()
                        }
                        MenuRow(Icons.Filled.Palette, L.t("Tema", "Theme"), vm.themeMode.label) {
                            open = false; dialog = MenuDialog.THEME
                        }
                        MenuRow(
                            Icons.Filled.Language, L.t("Dil", "Language"),
                            if (vm.langPref == "system") L.t("Sistem", "System")
                            else SUPPORTED_LANGS.firstOrNull { it.code == vm.langPref }?.native.orEmpty()
                        ) { open = false; dialog = MenuDialog.LANG }
                        MenuRow(
                            Icons.Filled.PlayCircle, L.t("Oynatıcı", "Player"),
                            if (vm.playerPref == "external") L.t("Harici (VLC)", "External (VLC)") else L.t("Dahili", "Built-in")
                        ) { open = false; dialog = MenuDialog.PLAYER }
                        MenuRow(Icons.Filled.Info, L.t("Hakkında", "About")) {
                            open = false; dialog = MenuDialog.ABOUT
                        }
                        MenuDivider()
                        MenuRow(
                            Icons.AutoMirrored.Filled.Logout, L.t("Çıkış yap", "Sign out"),
                            color = Color(0xFFFF7A90)
                        ) { open = false; vm.logoutActive() }
                    }
                }
            }
        }

        when (dialog) {
            MenuDialog.THEME -> GlassDialog({ dialog = null }) {
                DialogTitle(L.t("Tema", "Theme"))
                ThemeMode.values().forEach { m ->
                    RadioRow(m.label, vm.themeMode == m) { vm.setTheme(m) }
                }
                DialogDone { dialog = null }
            }
            MenuDialog.LANG -> GlassDialog({ dialog = null }) {
                DialogTitle(L.t("Dil", "Language"))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    LangRow(L.t("Sistem dili", "System language"), vm.langPref == "system") { vm.setLanguage("system") }
                    SUPPORTED_LANGS.forEach { lg ->
                        LangRow(lg.native, vm.langPref == lg.code) { vm.setLanguage(lg.code) }
                    }
                }
                DialogDone { dialog = null }
            }
            MenuDialog.PLAYER -> GlassDialog({ dialog = null }) {
                val ctx = LocalContext.current
                DialogTitle(L.t("Oynatıcı", "Player"))
                RadioRow(L.t("Dahili oynatıcı", "Built-in player"), vm.playerPref == "internal") { vm.choosePlayer("internal") }
                RadioRow(L.t("Harici oynatıcı (VLC)", "External player (VLC)"), vm.playerPref == "external") { vm.choosePlayer("external") }
                Text(
                    L.t(
                        "Harici oynatıcı için VLC uygulaması yüklü olmalıdır.",
                        "The external player requires the VLC app to be installed."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
                if (vm.playerPref == "external") {
                    OutlinedButton(onClick = { openVlcStore(ctx) }, Modifier.padding(horizontal = 8.dp)) {
                        Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L.t("VLC'yi Play Store'da aç", "Open VLC on Play Store"))
                    }
                }
                DialogDone { dialog = null }
            }
            MenuDialog.ABOUT -> GlassDialog({ dialog = null }) {
                val uriHandler = LocalUriHandler.current
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(painterResource(R.drawable.logo), null, Modifier.size(84.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("TuffStream IPTV & Fin Player", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    val verCtx = LocalContext.current
                    Text(remember { runCatching { verCtx.packageManager.getPackageInfo(verCtx.packageName, 0).versionName }.getOrNull().orEmpty().let { if (it.firstOrNull()?.isDigit() == true) "v$it" else it } }, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f))
                    Spacer(Modifier.height(14.dp))
                    Text(
                        L.t("Sonsuza kadar ücretsiz", "Free forever"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AboutPill(L.t("Reklamsız", "Ad-free"))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        L.t(
                            "IPTV (Xtream Codes, M3U kaynakları) ve Jellyfin için dahili oynatıcılı istemci.",
                            "A client for IPTV (Xtream Codes, M3U sources) and Jellyfin with a built-in player."
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    MenuDivider()
                    Text(
                        L.t("Geliştirici", "Developer"),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                    Text("TUFF8GONG", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    val aboutCtx = LocalContext.current
                    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
                    var crash by remember { mutableStateOf(CrashLog.read(aboutCtx)) }
                    crash?.let { log ->
                        OutlinedButton(onClick = {
                            clip.setText(androidx.compose.ui.text.AnnotatedString(log))
                            CrashLog.clear(aboutCtx)
                            crash = null
                            android.widget.Toast.makeText(aboutCtx, L.t("Kopyalandı", "Copied"), android.widget.Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Filled.ContentCopy, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(L.t("Son çökme kaydını kopyala", "Copy last crash log"))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedButton(onClick = { uriHandler.openUri("https://github.com/TUFF8GONG") }) {
                        Icon(Icons.Filled.Code, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("github.com/TUFF8GONG")
                    }
                    Spacer(Modifier.height(8.dp))
                    var feedbackOpen by remember { mutableStateOf(false) }
                    OutlinedButton(onClick = { feedbackOpen = true }) {
                        Icon(Icons.Filled.Code, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L.t("Geri bildirim gönder", "Send Feedback"))
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { LensPref.set(aboutCtx, !LensPref.enabled) }) {
                        Text(L.t("Cam mercek efekti: ", "Glass lens effect: ") + (if (LensPref.enabled) L.t("Açık", "On") else L.t("Kapalı", "Off")))
                    }
                    Spacer(Modifier.height(8.dp))
                    var storageOpen by remember { mutableStateOf(false) }
                    OutlinedButton(onClick = { storageOpen = true }) {
                        Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L.t("Depolamayı yönet", "Manage storage"))
                    }
                    var confirmDel by remember { mutableStateOf(false) }
                    if (storageOpen) {
                        val bytes = vm.downloadsBytes()
                        val cnt = vm.downloadsCount()
                        val gb = if (bytes >= 1_000_000_000L) String.format(java.util.Locale.US, "%.2f GB", bytes / 1e9)
                                 else String.format(java.util.Locale.US, "%.1f MB", bytes / 1e6)
                        GlassDialog({ storageOpen = false; confirmDel = false }) {
                            DialogTitle(L.t("Depolamayı yönet", "Manage storage"))
                            if (!confirmDel) {
                                Text(L.t("İndirilen içerikler: ", "Downloaded content: ") + gb + " ($cnt)")
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    L.t("Klasör: Download/TuffStream Downloads", "Folder: Download/TuffStream Downloads"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.6f)
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { storageOpen = false }) {
                                        Text(L.t("Kapat", "Close"), color = MaterialTheme.colorScheme.primary)
                                    }
                                    TextButton(enabled = cnt > 0, onClick = { confirmDel = true }) {
                                        Text(L.t("Tümünü sil", "Delete all"), color = if (cnt > 0) Color(0xFFFF6B6B) else Color.White.copy(alpha = 0.3f))
                                    }
                                }
                            } else {
                                Text(L.t(
                                    "Tüm indirilen içerikler ($gb) listeden ve telefondan silinecek. Bu işlem geri alınamaz.",
                                    "All downloaded content ($gb) will be removed from the list and from your phone. This can't be undone."
                                ))
                                Spacer(Modifier.height(12.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { confirmDel = false }) {
                                        Text(L.t("Vazgeç", "Cancel"), color = MaterialTheme.colorScheme.primary)
                                    }
                                    TextButton(onClick = { vm.removeAllDownloads(); confirmDel = false; storageOpen = false }) {
                                        Text(L.t("Evet, sil", "Yes, delete"), color = Color(0xFFFF6B6B))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    UpdateSection()
                    if (feedbackOpen) {
                        var msg by remember { mutableStateOf("") }
                        val crashText = remember { CrashLog.read(aboutCtx) }
                        var attachCrash by remember { mutableStateOf(true) }
                        GlassDialog({ feedbackOpen = false }) {
                            DialogTitle(L.t("Geri bildirim", "Send Feedback"))
                            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                                    androidx.compose.material3.OutlinedTextField(
                                        value = msg,
                                        onValueChange = { msg = it.take(1500) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                                        placeholder = { Text(L.t("Hata, öneri veya düşünceni yaz…", "Describe a bug, idea or thought…")) },
                                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color.White,
                                            cursorColor = MaterialTheme.colorScheme.primary,
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                                            focusedPlaceholderColor = Color.White.copy(alpha = 0.5f),
                                            unfocusedPlaceholderColor = Color.White.copy(alpha = 0.5f)
                                        )
                                    )
                                    if (crashText != null) {
                                        Row(
                                            Modifier.fillMaxWidth().clickable { attachCrash = !attachCrash },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            androidx.compose.material3.Checkbox(
                                                checked = attachCrash, onCheckedChange = { attachCrash = it },
                                                colors = androidx.compose.material3.CheckboxDefaults.colors(
                                                    checkedColor = MaterialTheme.colorScheme.primary,
                                                    uncheckedColor = Color.White.copy(alpha = 0.7f),
                                                    checkmarkColor = Color.White
                                                )
                                            )
                                            Text(
                                                L.t("Son çökme kaydını ekle", "Add latest crash log"),
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        L.t(
                                            "GitHub'da yeni bir başlık (issue) olarak açılır. Göndermek için GitHub hesabı gerekir.",
                                            "Opens as a new issue on GitHub. A GitHub account is required to submit."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.6f)
                                    )
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                androidx.compose.material3.TextButton(onClick = { feedbackOpen = false }) {
                                    Text(L.t("İptal", "Cancel"), color = MaterialTheme.colorScheme.primary)
                                }
                                androidx.compose.material3.TextButton(
                                    enabled = msg.isNotBlank() || (crashText != null && attachCrash),
                                    onClick = {
                                        val ver = runCatching { aboutCtx.packageManager.getPackageInfo(aboutCtx.packageName, 0).versionName }.getOrNull() ?: "?"
                                        var body = msg.trim() + "\n\n---\nApp: v" + ver +
                                            "\nAndroid: " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")" +
                                            "\nDevice: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                                        if (crashText != null && attachCrash) {
                                            // Adres satırı sınırı yüzünden başı eklenir; tamamı panoya kopyalanır
                                            val cut = crashText.length > 1800
                                            body += "\n\n<details><summary>Crash log</summary>\n\n```\n" + crashText.take(1800) +
                                                (if (cut) "\n… (truncated)" else "") + "\n```\n</details>"
                                            runCatching {
                                                val cm = aboutCtx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", crashText))
                                            }
                                            if (cut) android.widget.Toast.makeText(
                                                aboutCtx,
                                                L.t("Kaydın tamamı panoya kopyalandı; gerekirse sayfaya yapıştır.", "Full log copied to clipboard; paste it into the issue if needed."),
                                                android.widget.Toast.LENGTH_LONG
                                            ).show()
                                        }
                                        val title = msg.trim().lineSequence().firstOrNull().orEmpty().take(70).ifBlank { "Crash report" }
                                        uriHandler.openUri(
                                            "https://github.com/TUFF8GONG/TuffStream/issues/new?labels=feedback&title=" +
                                                android.net.Uri.encode(title) + "&body=" + android.net.Uri.encode(body)
                                        )
                                        feedbackOpen = false
                                    }
                                ) { Text(L.t("Gönder", "Send"), color = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        L.t("Jellyfin projesiyle resmi bir bağı yoktur.", "Not affiliated with the Jellyfin project.") +
                            "\n" + L.t("Oynatıcı: libVLC (LGPL 2.1) ile çalışır.", "Player powered by libVLC (LGPL 2.1)."),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center
                    )
                }
                DialogDone { dialog = null }
            }
            null -> {}
        }
    }
}

@Composable
private fun AboutPill(text: String) {
    Text(
        text,
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
            .border(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelLarge,
        color = Color.White
    )
}

@Composable
internal fun ColumnScope.DialogTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp))
}

@Composable
internal fun GlassMenuRow(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, tint: Color = Color.White, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = tint)
            Spacer(Modifier.width(12.dp))
        }
        Text(text, color = tint)
    }
}

@Composable
internal fun ColumnScope.DialogDone(onDismiss: () -> Unit) {
    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
        Text(L.t("Tamam", "OK"), color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun LangRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f))
        if (selected) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun CategoryChip(
    cat: Category,
    selected: Boolean,
    fav: Boolean,
    pinned: Boolean,
    hidden: Boolean,
    onClick: () -> Unit,
    onToggleFav: () -> Unit,
    onToggleDefault: () -> Unit,
    onToggleHidden: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.alpha(if (hidden) 0.5f else 1f)) {
        GlassChip(cat.name, selected, fav = fav, pinned = pinned, onClick = onClick, onLongClick = { menu = true })
        if (menu) GlassDialog({ menu = false }) {
            DialogTitle(cat.name)
            GlassMenuRow(
                if (fav) L.t("Favorilerden çıkar", "Remove from favorites")
                else L.t("Favorilere ekle (en üste sabitle)", "Add to favorites (pin to top)"),
                if (fav) Icons.Filled.Star else Icons.Filled.StarBorder, Gold
            ) { menu = false; onToggleFav() }
            GlassMenuRow(
                if (pinned) L.t("Varsayılanı kaldır", "Remove default")
                else L.t("Açılışta varsayılan yap", "Set as default on launch"),
                Icons.Filled.PushPin
            ) { menu = false; onToggleDefault() }
            GlassMenuRow(
                if (hidden) L.t("Tekrar göster", "Show again") else L.t("Gizle (listenin sonuna at)", "Hide (move to end)"),
                if (hidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff
            ) { menu = false; onToggleHidden() }
        }
    }
}

/** Listede aşağı inince üstte kalan minimal çubuk. */
@Composable
private fun MiniBar(vm: MainViewModel, label: String, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
    Row(
        modifier.height(44.dp).lensGlass(CircleShape).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).clip(CircleShape).clickable(onClick = onExpand).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Search, null, Modifier.size(20.dp), tint = muted)
            Spacer(Modifier.width(8.dp))
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape).clickable { vm.showFavorites = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Star, L.t("Favoriler", "Favorites"), Modifier.size(22.dp), tint = Gold)
        }
        AccountButton(vm, size = 36.dp, plain = true)
    }
}

/** Yatay modda, liste kaydırılınca küçülen arama menüsünün dikey hali (sol kenarda, hap menünün üstünde). */
@Composable
private fun MiniBarVertical(vm: MainViewModel, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
    Column(
        modifier.width(44.dp).lensGlass(RoundedCornerShape(22.dp)).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onExpand), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Search, L.t("Ara", "Search"), Modifier.size(22.dp), tint = muted)
        }
        Box(Modifier.size(36.dp).clip(CircleShape).clickable { vm.showFavorites = true }, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Star, L.t("Favoriler", "Favorites"), Modifier.size(22.dp), tint = Gold)
        }
        AccountButton(vm, size = 36.dp, plain = true, menuToRight = true)
    }
}

@Composable
private fun TopButtons(vm: MainViewModel, type: ContentType, size: Dp) {
    val live = type == ContentType.LIVE
    val s = size
    val w = s * 1.45f
    Row(horizontalArrangement = Arrangement.spacedBy(if (live) 6.dp else 8.dp)) {
        GlassIconButton(Icons.Filled.Refresh, L.t("Yenile", "Refresh"), size = s, width = w, lens = true) { vm.load(type, force = true) }
        if (!live) {
            val ctx = LocalContext.current
            val isNew = vm.isSortNew(type)
            GlassSortPill(if (isNew) sortNewLabel() else "Az", L.t("Sıralama", "Sort"), s, fixedWidth = isNew, lens = true) {
                vm.toggleSortNew(type)
                android.widget.Toast.makeText(
                    ctx,
                    if (!isNew) L.t("Sıralama: Yeni", "Sort: Newest") else L.t("Sıralama: A–Z", "Sort: A–Z"),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
        if (live) {
            GlassIconButton(Icons.Filled.EmojiEvents, L.t("Maçlar", "Matches"), size = s, width = w, lens = true) { vm.openFootball() }
        }
        GlassIconButton(Icons.Filled.Star, L.t("Favoriler", "Favorites"), size = s, width = w, tint = Gold, lens = true) { vm.showFavorites = true }
        AccountButton(vm, s, w)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContentScreen(
    vm: MainViewModel,
    type: ContentType,
    bottomPad: Dp,
    startPad: Dp,
    landscape: Boolean,
    chromeVisible: Boolean,
    onChromeVisible: (Boolean) -> Unit,
    scrollTopTick: Int = 0,
    onCollapsed: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val api = vm.api ?: return
    val density = LocalDensity.current
    val dismissKb = rememberKeyboardDismiss()
    var toTopJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val screenH = LocalConfiguration.current.screenHeightDp
    LaunchedEffect(type, vm.activeId) { vm.load(type) }

    val query = vm.searchQuery
    var selectedCat by rememberSaveable(type.name, vm.activeId) { mutableStateOf(vm.defaultCat(type)) }
    var catPanel by remember(type.name, vm.activeId) { mutableStateOf(false) }
    // Çekmece: yukarı kaydırınca (tek bir kaydırma bile) üst menü yeniden açılır
    var expanded by remember(type.name, vm.activeId) { mutableStateOf(false) }
    val gridState = key(type, vm.activeId) { rememberLazyGridState() }
    var topH by remember(landscape) { mutableStateOf(if (landscape) 64.dp else 150.dp) }
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topPad = topH + statusInset + 8.dp
    // Yatay modda A–Z şeridi tüm yüksekliği kullanır; üst menü onun soluna kadar uzanır
    val alphaSpace = if (landscape && !Tv.isTv) 40.dp else 0.dp

    val all = vm.items[type].orEmpty()
    val cats = vm.categories[type].orEmpty()
    val defCat = vm.defaultCat(type)
    val favCats = vm.favCats
    val hiddenCats = vm.hiddenCats
    val orderedCats = remember(cats, favCats, defCat, hiddenCats) {
        cats.sortedWith(
            compareBy<Category> { vm.isHiddenCat(type, it.id) }
                .thenByDescending { it.id == defCat }
                .thenByDescending { vm.isFavCat(type, it.id) }
        )
    }
    val isRecent = selectedCat == RECENT_CAT
    val isDl = selectedCat == DL_CAT
    val hasRecent = vm.hasRecent(type)
    val hasDl = type != ContentType.LIVE && vm.hasDownloads(type)
    val dlList = vm.downloads.toList()
    val effCat = if (isRecent || isDl) null
    else if (cats.isNotEmpty() && cats.none { it.id == selectedCat }) null else selectedCat
    val searching = query.isNotBlank()
    val favList = vm.favList
    val recentList = vm.recentList
    val sortNew = type != ContentType.LIVE && vm.isSortNew(type)
    val sortAz = type != ContentType.LIVE && !sortNew
    // A–Z sıralı tam liste (tür/sıralama değişince bir kez hesaplanır; arama/kategori bunu süzer)
    // Arka planda sıralanır (binlerce öğe ana iş parçacığını dondurmasın)
    val allSorted by produceState(initialValue = all, all, sortAz) {
        value = if (!sortAz) all
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            all.map { it to (('A' + ALPHA_KEYS.indexOf(alphaKey(it.name))).toString() + it.name.lowercase().trimStart { c -> !c.isLetterOrDigit() }) }
                .sortedBy { it.second }.map { it.first }
        }
    }
    val filtered = remember(allSorted, effCat, query, favList, isRecent, recentList, isDl, dlList) {
        if (isDl) {
            val ids = vm.downloadedItemIds(type)
            return@remember allSorted.filter { it.id in ids }
        }
        if (isRecent) {
            val rank = vm.recentRankMap(type)
            return@remember allSorted.filter { it.id in rank }.sortedBy { rank[it.id] }.take(10)
        }
        val base = allSorted.filter {
            (effCat == null || it.categoryId == effCat || effCat in it.catIds) &&
                (query.isBlank() || it.name.contains(query, ignoreCase = true))
        }
        if (favList.isEmpty()) base
        else {
            // Favoriler eklenme sırasına göre en üstte (en eski eklenen en üstte)
            val rank = vm.favRankMap(type)
            base.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
        }
    }

    val scope = rememberCoroutineScope()
    val atTop by remember(gridState) {
        derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset < 8 }
    }
    val headerVisible = atTop || expanded || Tv.isTv
    // Kaydırma yönü (yalnızca gerçek parmak/fling hareketi, eşikli): aşağı -> küçült, yukarı -> aç.
    // Resimler yüklenirken oluşan küçük ters kaymalar artık menüyü titretmez.
    val onChromeLatest by rememberUpdatedState(onChromeVisible)
    val thresholdPx = with(density) { 18.dp.toPx() }
    val scrollConn = remember(type.name, vm.activeId) {
        object : NestedScrollConnection {
            var acc = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy == 0f) return Offset.Zero
                if (acc != 0f && (dy > 0f) != (acc > 0f)) acc = 0f
                acc += dy
                if (acc < -thresholdPx) {
                    expanded = false
                    onChromeLatest(false)
                } else if (acc > thresholdPx) {
                    expanded = true
                    onChromeLatest(true)
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(atTop) {
        if (atTop) {
            expanded = false
            onChromeLatest(true)
        }
    }
    // Kaydırırken klavyeyi kapat (alt menü yalnızca yukarı kaydırma ya da dokunma ile açılır)
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }.collect { scrolling -> if (scrolling) dismissKb() }
    }
    LaunchedEffect(effCat, isRecent, isDl, query, sortNew) { gridState.scrollToItem(0) }
    // Birleşik arama: tüm sekmelerin içeriğini yükle
    LaunchedEffect(searching, vm.activeId) { if (searching) api.types.forEach { vm.load(it) } }
    val searchRes = remember(
        query, vm.items[ContentType.LIVE], vm.items[ContentType.MOVIE], vm.items[ContentType.SERIES]
    ) {
        if (query.isBlank()) emptyMap<ContentType, List<Item>>()
        else ContentType.values().associateWith { t ->
            vm.items[t].orEmpty().filter { it.name.contains(query, ignoreCase = true) }
        }
    }
    /** Filmlerde posterin köşesine indirme düğmesi */
    fun dlSlotFor(t: ContentType, item: Item): (@Composable BoxScope.() -> Unit)? =
        if (t != ContentType.MOVIE) null else {
            {
                val key = vm.dlKey(t, item.id)
                DownloadButton(
                    vm.dlState(key), 32.dp, Modifier.align(Alignment.TopStart).padding(6.dp),
                    onStart = { vm.startDownload(t, item) },
                    onRemove = { vm.removeDownload(key) }
                )
            }
        }
    fun openItem(t: ContentType, item: Item) {
        dismissKb()
        when (t) {
            ContentType.LIVE -> {
                val src = if (filtered.any { it.id == item.id }) filtered else listOf(item)
                val list = src.map {
                    PlayItem(it.name, api.liveUrl(it), it.icon, it.categoryId, ContentType.LIVE, it.id)
                }
                launchPlayback(
                    context, vm, list, src.indexOfFirst { it.id == item.id }.coerceAtLeast(0), true,
                    orderedCats.map { it.id to it.name }
                )
            }
            ContentType.MOVIE -> {
                val local = vm.localPath(vm.dlKey(t, item.id))
                val pi = if (local != null) PlayItem(item.name, local, item.icon, item.categoryId, t, item.id, true)
                else PlayItem(item.name, api.movieUrl(item), item.icon, item.categoryId, t, item.id)
                launchPlayback(context, vm, listOf(pi), 0, false)
            }
            ContentType.SERIES -> vm.openSeries(item)
            ContentType.MUSIC -> vm.openAlbum(item)
        }
    }
    LaunchedEffect(headerVisible) { if (!headerVisible) catPanel = false }
    // Maç ekranındaki kanala dokunuldu: kanalın kategorisini seç (bulunamazsa kanal adıyla ara)
    val jump = vm.liveJump
    LaunchedEffect(jump, cats, vm.loading[type]) {
        if (type != ContentType.LIVE || jump == null) return@LaunchedEffect
        if (cats.isEmpty() && (vm.loading[type] == true || !vm.items.containsKey(type))) return@LaunchedEffect
        val hit = Football.findChannelCategory(cats, jump.keywords)
        if (hit != null) {
            selectedCat = hit.id
            vm.searchQuery = ""
        } else {
            vm.searchQuery = jump.keywords.first()
        }
        catPanel = false
        vm.liveJump = null
    }

    // Aktif sekmeye tekrar basılınca listenin başına yumuşakça kay; araya dokunulursa dur
    LaunchedEffect(scrollTopTick) {
        if (scrollTopTick > 0) {
            toTopJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
            gridState.animateScrollToItem(0)
        }
    }
    val lensBd = LocalBackdrops.current
    val listRec: Modifier = if (lensBd != null) Modifier.recordBackdrop(lensBd.content) else Modifier
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    toTopJob?.cancel()
                }
            }
            .nestedScroll(scrollConn)
    ) {
        when {
            searching -> {
                val anyRes = searchRes.values.any { it.isNotEmpty() }
                val anyLoading = api.types.any { vm.loading[it] == true }
                if (!anyRes) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        if (anyLoading) CircularProgressIndicator() else Text(L.t("Sonuç yok", "No results"))
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(if (landscape) 130.dp else 110.dp),
                        modifier = Modifier.fillMaxSize().then(listRec),
                        state = gridState,
                        contentPadding = PaddingValues(start = 12.dp + startPad, end = 12.dp, top = topPad, bottom = bottomPad),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ContentType.values().forEach { t ->
                            val list = searchRes[t].orEmpty()
                            if (t in api.types && list.isNotEmpty()) {
                                item(key = "h_" + t.name, span = { GridItemSpan(maxLineSpan) }) { SectionTitle(t.title) }
                                if (t == ContentType.LIVE) {
                                    gridItems(list, key = { "l_" + it.id }, span = { GridItemSpan(maxLineSpan) }) { item ->
                                        LiveRow(item, vm.isFav(t, item.id), { vm.toggleFav(t, item.id) }) { openItem(t, item) }
                                    }
                                } else {
                                    gridItems(list, key = { t.name + "_" + it.id }) { item ->
                                        PosterCard(item, vm.isFav(t, item.id), { vm.toggleFav(t, item.id) }, { openItem(t, item) }, dlSlotFor(t, item), artType = t)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            vm.loading[type] == true -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            vm.errors[type] != null -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                Arrangement.Center, Alignment.CenterHorizontally
            ) {
                Text(vm.errors[type]!!, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { vm.load(type, force = true) }) { Text(L.t("Tekrar dene", "Retry")) }
            }
            filtered.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text(L.t("Sonuç yok", "No results")) }
            else -> {
                val live = type == ContentType.LIVE
                val showStrip = filtered.size >= 20 && !Tv.isTv
                val showAlpha = showStrip && !sortNew
                val favRank = if (showAlpha && favList.isNotEmpty()) vm.favRankMap(type) else emptyMap()
                val epgOpen = remember(vm.activeId) { mutableStateMapOf<String, Boolean>() }
                val letterIdx = remember(filtered, showAlpha, favRank) {
                    val m = HashMap<Char, Int>()
                    // Favoriler listenin en üstünde sabit; harf indeksi favori olmayanlardan hesaplanır
                    if (showAlpha) filtered.forEachIndexed { i, it -> if (it.id !in favRank) m.putIfAbsent(alphaKey(it.name), i) }
                    m
                }
                Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    columns = when {
                        live -> GridCells.Fixed(if (landscape) 2 else 1)
                        else -> GridCells.Adaptive(if (landscape) 130.dp else 110.dp)
                    },
                    modifier = Modifier.fillMaxSize().then(listRec),
                    state = gridState,
                    contentPadding = PaddingValues(start = 12.dp + startPad, end = if (showStrip) 34.dp else 12.dp, top = topPad, bottom = bottomPad),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(if (live) 0.dp else 10.dp)
                ) {
                    gridItems(filtered, key = { it.id }) { item ->
                        if (live) {
                            val canEpg = true
                            val open = epgOpen[item.id] == true
                            LiveRow(
                                item, vm.isFav(type, item.id), { vm.toggleFav(type, item.id) },
                                epgOpen = open,
                                epg = vm.epgCache[item.id],
                                onEpg = if (canEpg) ({
                                    epgOpen[item.id] = !open
                                    if (!open) vm.loadEpg(item)
                                }) else null
                            ) { openItem(type, item) }
                        } else {
                            PosterCard(item, vm.isFav(type, item.id), { vm.toggleFav(type, item.id) }, { openItem(type, item) }, dlSlotFor(type, item), artType = type)
                        }
                    }
                }
                if (lensBd != null) LensOverlay(lensBd)
                if (showAlpha) {
                    AlphaScroller(
                        present = letterIdx.keys,
                        onJump = { ch ->
                            // Yoksa sonraki mevcut harfe git
                            val start = ALPHA_KEYS.indexOf(ch)
                            val target = (start until ALPHA_KEYS.size).firstNotNullOfOrNull { letterIdx[ALPHA_KEYS[it]] }
                                ?: letterIdx.values.maxOrNull()
                            if (target != null) scope.launch { gridState.scrollToItem(target) }
                        },
                        modifier = Modifier.align(Alignment.CenterEnd)
                            .padding(top = if (landscape) statusInset + 4.dp else topPad, bottom = if (landscape) 8.dp else bottomPad)
                    )
                } else if (showStrip && sortNew) {
                    FastScrollBar(
                        state = gridState,
                        total = filtered.size,
                        onSeek = { idx -> scope.launch { gridState.scrollToItem(idx) } },
                        modifier = Modifier.align(Alignment.CenterEnd)
                            .padding(top = if (landscape) statusInset + 4.dp else topPad, bottom = if (landscape) 8.dp else bottomPad)
                    )
                }
                }
            }
        }

        // Kategori paneli açıkken dışarı dokununca kapansın
        if (catPanel && cats.isNotEmpty()) {
            Box(
                Modifier.fillMaxSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { catPanel = false }
            )
        }

        // Üst alan (X gibi): aşağı kaydırınca yukarı kayıp solar, aynı anda küçük arama çubuğuna dönüşür.
        // Yukarı kaydırınca (tek kaydırma yeter) çekmece gibi geri açılır.
        val collapsed = !atTop && !expanded
        LaunchedEffect(collapsed, landscape) { onCollapsed(landscape && collapsed) }
        DisposableEffect(Unit) { onDispose { onCollapsed(false) } }
        // Animasyon değeri yalnızca çizim aşamasında okunur: ilk kaydırmada tüm ekran yeniden oluşturulmaz (stutter fix)
        val pState = animateFloatAsState(
            if (collapsed) 1f else 0f,
            animationSpec = tween(420, easing = FastOutSlowInEasing),
            label = "header"
        )
        val showHeader by remember { derivedStateOf { pState.value < 0.99f } }
        val showMini by remember { derivedStateOf { pState.value > 0.01f } }
        if (showHeader) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLensAlpha provides { 1f - pState.value }) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    val p = pState.value
                    translationY = -p * size.height * 0.6f
                    alpha = 1f - p
                }
        ) {
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp + startPad, end = 16.dp + alphaSpace)
                .onSizeChanged {
                    val h = with(density) { it.height.toDp() }
                    if (h > 0.dp) topH = h
                }
        ) {
            if (landscape) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassSearchField(query, { vm.searchQuery = it }, Modifier.weight(1f), height = 44.dp, lens = true)
                    Spacer(Modifier.width(8.dp))
                    TopButtons(vm, type, 42.dp)
                }
            } else {
                // Yazı/ekran boyutu büyütülmüşse başlık aynı satırda küçülür; yer açmak için düğmeler de
                // (en fazla 30dp'ye kadar) küçülür. Üst menü yüksekliği değişmez.
                BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    val titleStyle = if (type == ContentType.LIVE) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium
                    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                    val titleW = with(density) {
                        measurer.measure(
                            type.title, titleStyle.copy(fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false
                        ).size.width.toDp()
                    }
                    val btnGap = if (type == ContentType.LIVE) 6.dp else 8.dp
                    // Başlığa en az normal boyutunun %65'i kadar yer ayır, kalanı düğmelere ver
                    val forButtons = maxWidth - titleW * 0.65f - 6.dp - btnGap * 3
                    val btnSize = (forButtons / 4f / 1.45f).coerceIn(30.dp, 42.dp)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ShrinkText(
                            type.title,
                            style = titleStyle,
                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                        )
                        TopButtons(vm, type, btnSize)
                    }
                }
                Spacer(Modifier.height(10.dp))
                GlassSearchField(query, { vm.searchQuery = it }, Modifier.fillMaxWidth(), height = 48.dp, lens = true)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .lensGlass(CircleShape)
                    .padding(start = 8.dp, top = if (landscape) 6.dp else 8.dp, bottom = if (landscape) 6.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // "Tümü" hep görünür; dokununca tümünü seçer ve kategori panelini aşağı doğru açar/kapatır
                GlassChip(
                    L.t("Tümü", "All"),
                    selected = effCat == null && !isRecent && !isDl,
                    trailingIcon = if (cats.isNotEmpty()) Icons.Filled.KeyboardArrowDown else null,
                    trailingRotated = catPanel,
                    onClick = {
                        selectedCat = null
                        if (cats.isNotEmpty()) catPanel = !catPanel
                    }
                )
                LazyRow(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasDl) {
                        item(key = "downloads") {
                            GlassChip(L.t("İndirilenler", "Downloads"), selected = isDl, onClick = { selectedCat = DL_CAT })
                        }
                    }
                    if (hasRecent) {
                        item(key = "recent") {
                            GlassChip(L.t("Son izlenenler", "Recently watched"), selected = isRecent, onClick = { selectedCat = RECENT_CAT })
                        }
                    }
                    items(orderedCats, key = { it.id }) { c ->
                        CategoryChip(
                            cat = c,
                            selected = effCat == c.id,
                            fav = vm.isFavCat(type, c.id),
                            pinned = defCat == c.id,
                            hidden = vm.isHiddenCat(type, c.id),
                            onToggleHidden = { vm.toggleHiddenCat(type, c.id) },
                            onClick = { selectedCat = c.id },
                            onToggleFav = { vm.toggleFavCat(type, c.id) },
                            onToggleDefault = { vm.toggleDefaultCat(type, c.id) }
                        )
                    }
                }
            }
        }
        }
        }
        }

        // Tüm kategoriler: aşağı açılan cam panel
        AnimatedVisibility(
            visible = catPanel && cats.isNotEmpty() && headerVisible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = expandVertically(tween(480, easing = FastOutSlowInEasing), expandFrom = Alignment.Top) + fadeIn(tween(400)),
            exit = shrinkVertically(tween(400, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top) + fadeOut(tween(320))
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = topPad - 2.dp, start = 16.dp + startPad, end = 16.dp + alphaSpace)
                    .heightIn(max = (screenH * 0.5f).dp)
                    // Altındaki liste görünmesin: önce opak taban (açık temada yüzey rengi, koyuda lacivert), üstüne cam
                    .background(
                        if (LocalIsDark.current) Color(0xFF14102B).copy(alpha = 0.95f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                        RoundedCornerShape(24.dp)
                    )
                    .glass(RoundedCornerShape(24.dp), purple = LocalIsDark.current)
            ) {
                FlowRow(
                    Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasDl) {
                        GlassChip(
                            L.t("İndirilenler", "Downloads"), selected = isDl,
                            onClick = { selectedCat = DL_CAT; catPanel = false }
                        )
                    }
                    if (hasRecent) {
                        GlassChip(
                            L.t("Son izlenenler", "Recently watched"), selected = isRecent,
                            onClick = { selectedCat = RECENT_CAT; catPanel = false }
                        )
                    }
                    orderedCats.forEach { c ->
                        CategoryChip(
                            cat = c,
                            selected = effCat == c.id,
                            fav = vm.isFavCat(type, c.id),
                            pinned = defCat == c.id,
                            hidden = vm.isHiddenCat(type, c.id),
                            onToggleHidden = { vm.toggleHiddenCat(type, c.id) },
                            onClick = { selectedCat = c.id; catPanel = false },
                            onToggleFav = { vm.toggleFavCat(type, c.id) },
                            onToggleDefault = { vm.toggleDefaultCat(type, c.id) }
                        )
                    }
                }
            }
        }

        val miniLabel = when {
            query.isNotBlank() -> "“$query”"
            isDl -> L.t("İndirilenler", "Downloads")
            isRecent -> L.t("Son izlenenler", "Recently watched")
            effCat != null -> orderedCats.firstOrNull { it.id == effCat }?.name ?: type.title
            else -> type.title
        }
        if (showMini && !landscape) {
            androidx.compose.runtime.CompositionLocalProvider(LocalLensAlpha provides { pState.value }) {
            MiniBar(
                vm = vm,
                label = miniLabel,
                onExpand = { scope.launch { gridState.animateScrollToItem(0) } },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp + startPad, end = 16.dp, top = 6.dp)
                    .graphicsLayer {
                        val p = pState.value
                        alpha = p
                        translationY = -(1f - p) * size.height * 0.8f
                    }
            )
            }
        }
    }
}

@Composable
fun LiveRow(
    item: Item,
    fav: Boolean,
    onFav: () -> Unit,
    epgOpen: Boolean = false,
    epg: List<EpgEntry>? = null,
    onEpg: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = rememberArt(item, ContentType.LIVE), contentDescription = null,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Fit
        )
        Spacer(Modifier.width(12.dp))
        Text(item.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (onEpg != null) {
            GlassIconButton(
                Icons.Filled.Schedule, L.t("Program rehberi", "TV guide"), size = 40.dp,
                tint = if (epgOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                onClick = onEpg
            )
            Spacer(Modifier.width(6.dp))
        }
        FavButton(fav, size = 40.dp, onClick = onFav)
    }
    EpgExpand(epgOpen, epg)
    }
}

@Composable
fun PosterCard(
    item: Item,
    fav: Boolean,
    onFav: () -> Unit,
    onClick: () -> Unit,
    dlSlot: (@Composable BoxScope.() -> Unit)? = null,
    artType: ContentType = ContentType.MOVIE
) {
    Column(Modifier.clickable(onClick = onClick)) {
        Box {
            AsyncImage(
                model = rememberArt(item, artType), contentDescription = item.name,
                modifier = Modifier.fillMaxWidth().aspectRatio(if (artType == ContentType.MUSIC) 1f else 2f / 3f).clip(RoundedCornerShape(14.dp)),
                contentScale = ContentScale.Crop
            )
            FavButton(fav, Modifier.align(Alignment.TopEnd).padding(6.dp), size = 32.dp, onClick = onFav)
            dlSlot?.invoke(this)
            rememberImdb(item, artType)?.let { ImdbBadge(it, Modifier.align(Alignment.BottomStart).padding(6.dp)) }
        }
        Spacer(Modifier.height(4.dp))
        Text(item.name, maxLines = if (artType == ContentType.MUSIC) 1 else 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        if (artType == ContentType.MUSIC && !item.overview.isNullOrBlank()) {
            Text(
                item.overview, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
    }
}

// ───────────────────────── Favoriler ─────────────────────────

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
    )
}

@Composable
fun FavoritesScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val api = vm.api ?: return
    BackHandler { vm.showFavorites = false }
    val types = api.types
    LaunchedEffect(vm.activeId) { types.forEach { vm.load(it) } }

    ScreenSurface {
        Box(Modifier.fillMaxSize()) {
            val rl = vm.favRankMap(ContentType.LIVE)
            val rm = vm.favRankMap(ContentType.MOVIE)
            val rs = vm.favRankMap(ContentType.SERIES)
            val live = vm.items[ContentType.LIVE].orEmpty().filter { it.id in rl }.sortedBy { rl[it.id] }
            val movies = vm.items[ContentType.MOVIE].orEmpty().filter { it.id in rm }.sortedBy { rm[it.id] }
            val series = vm.items[ContentType.SERIES].orEmpty().filter { it.id in rs }.sortedBy { rs[it.id] }
            val loadingAny = types.any { vm.loading[it] == true }
            val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 72.dp
            val bottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp

            if (live.isEmpty() && movies.isEmpty() && series.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
                    if (loadingAny) CircularProgressIndicator()
                    else Text(
                        L.t(
                            "Henüz favori yok.\nKanal, film veya dizilerdeki yıldıza dokunarak ekleyin.",
                            "No favorites yet.\nTap the star on a channel, movie or series to add it."
                        ),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyVerticalGrid(
                    GridCells.Adaptive(110.dp),
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = topPad, bottom = bottomPad),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (live.isNotEmpty()) {
                        item(key = "h_live", span = { GridItemSpan(maxLineSpan) }) { SectionTitle(ContentType.LIVE.title) }
                        gridItems(live, key = { "l_" + it.id }, span = { GridItemSpan(maxLineSpan) }) { item ->
                            LiveRow(item, true, { vm.toggleFav(ContentType.LIVE, item.id) }) {
                                val list = live.map {
                                    PlayItem(it.name, api.liveUrl(it), it.icon, it.categoryId, ContentType.LIVE, it.id)
                                }
                                launchPlayback(context, vm, list, live.indexOfFirst { it.id == item.id }.coerceAtLeast(0), true)
                            }
                        }
                    }
                    if (movies.isNotEmpty()) {
                        item(key = "h_movie", span = { GridItemSpan(maxLineSpan) }) { SectionTitle(ContentType.MOVIE.title) }
                        gridItems(movies, key = { "m_" + it.id }) { item ->
                            PosterCard(item, true, { vm.toggleFav(ContentType.MOVIE, item.id) }, onClick = {
                                val local = vm.localPath(vm.dlKey(ContentType.MOVIE, item.id))
                                val pi = if (local != null) PlayItem(item.name, local, item.icon, item.categoryId, ContentType.MOVIE, item.id, true)
                                else PlayItem(item.name, api.movieUrl(item), item.icon, item.categoryId, ContentType.MOVIE, item.id)
                                launchPlayback(context, vm, listOf(pi), 0, false)
                            })
                        }
                    }
                    if (series.isNotEmpty()) {
                        item(key = "h_series", span = { GridItemSpan(maxLineSpan) }) { SectionTitle(ContentType.SERIES.title) }
                        gridItems(series, key = { "s_" + it.id }) { item ->
                            PosterCard(item, true, { vm.toggleFav(ContentType.SERIES, item.id) }, onClick = {
                                vm.openSeries(item)
                            }, artType = ContentType.SERIES)
                        }
                    }
                }
            }

            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, L.t("Geri", "Back")) { vm.showFavorites = false }
                Spacer(Modifier.width(12.dp))
                Row(
                    Modifier.glass(CircleShape).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Star, null, Modifier.size(20.dp), tint = Gold)
                    Spacer(Modifier.width(8.dp))
                    Text(L.t("Favoriler", "Favorites"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ───────────────────────── Dizi detayı ─────────────────────────

@Composable
fun SeriesDetail(vm: MainViewModel) {
    val context = LocalContext.current
    val api = vm.api ?: return
    val series = vm.openSeries ?: return
    BackHandler { vm.closeSeries() }

    val art = rememberArt(series, ContentType.SERIES)
    val hasArt = !art.isNullOrBlank()
    ScreenSurface {
        // Kapak varsa tam ekran buzlu arkaplan: küçük boyutta yüklenip büyütülür (hafif), Android 12+'da ayrıca bulanıklaştırılır
        if (hasArt) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = coil.request.ImageRequest.Builder(context).data(art).size(160, 240).crossfade(true).build(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().androidx_blur(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    Modifier.fillMaxSize().background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.5f), Color.Black.copy(alpha = 0.72f), Color.Black.copy(alpha = 0.85f))
                        )
                    )
                )
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)))
            }
        }
        CompositionLocalProvider(if (hasArt) LocalContentColor provides Color.White else LocalContentColor provides LocalContentColor.current) {
        Box(Modifier.fillMaxSize()) {
            val info = vm.seriesInfo
            val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 72.dp
            val bottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
            when {
                vm.seriesLoading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                vm.seriesError != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text(vm.seriesError!!, color = MaterialTheme.colorScheme.error)
                }
                info != null -> {
                    val seasons = remember(info) { info.episodes.map { it.season }.distinct() }
                    var season by rememberSaveable(series.id) { mutableStateOf<Int?>(null) }
                    val current = season ?: seasons.firstOrNull()
                    // Sağlayıcı aynı bölümü iki kez verebiliyor: sezon + başlık aynıysa tekrarları gizle
                    val eps = remember(info, current) {
                        info.episodes.filter { it.season == current }.distinctBy { it.title.trim().lowercase() }
                    }

                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = topPad, bottom = bottomPad)
                    ) {
                        item {
                            Row(Modifier.padding(12.dp)) {
                                AsyncImage(
                                    model = art, contentDescription = null,
                                    modifier = Modifier.width(118.dp).aspectRatio(2f / 3f)
                                        .shadow(14.dp, RoundedCornerShape(14.dp))
                                        .clip(RoundedCornerShape(14.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(Modifier.width(14.dp))
                                Column {
                                    Text(
                                        series.name, style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis
                                    )
                                    rememberImdb(series, ContentType.SERIES)?.let {
                                        ImdbBadge(it, Modifier.padding(top = 6.dp, bottom = 8.dp), big = true)
                                    }
                                    Text(
                                        info.plot ?: L.t("Açıklama yok", "No description"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LocalContentColor.current.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(seasons) { s ->
                                    GlassChip(L.t("Sezon {0}", "Season {0}", s), selected = s == current, onClick = { season = s })
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        items(eps, key = { it.id }) { ep ->
                            val epNo = eps.indexOf(ep) + 1
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White.copy(alpha = if (hasArt) 0.09f else 0.04f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                    .clickable {
                                        val list = eps.map { e ->
                                            val lp = vm.localPath(vm.dlKey(ContentType.SERIES, series.id, e.id))
                                            PlayItem(
                                                "${series.name} S${e.season}E${e.num}",
                                                lp ?: api.episodeUrl(e), series.icon, "",
                                                ContentType.SERIES, series.id, lp != null
                                            )
                                        }
                                        launchPlayback(context, vm, list, eps.indexOfFirst { it.id == ep.id }.coerceAtLeast(0), false)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("$epNo.", Modifier.width(36.dp), fontWeight = FontWeight.Bold)
                                Text(ep.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val dkey = vm.dlKey(ContentType.SERIES, series.id, ep.id)
                                DownloadButton(
                                    vm.dlState(dkey), 36.dp,
                                    onStart = { vm.startDownload(ContentType.SERIES, series, ep) },
                                    onRemove = { vm.removeDownload(dkey) }
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Filled.PlayArrow, null)
                            }
                        }
                    }
                }
            }

            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, L.t("Geri", "Back")) { vm.closeSeries() }
                Box(
                    Modifier.weight(1f).padding(horizontal = 10.dp).glass(CircleShape)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        series.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                    )
                }
                FavButton(vm.isFav(ContentType.SERIES, series.id)) { vm.toggleFav(ContentType.SERIES, series.id) }
            }
        }
        }
    }
}

/** Android 12+ gerçek bulanıklık; altında yok sayılır (küçük resim büyütmek zaten yumuşak görünür). */
internal fun Modifier.androidx_blur(): Modifier =
    this.graphicsLayer { scaleX = 1.2f; scaleY = 1.2f } // bulanık kenarlar ekran dışına taşsın
        .let { if (android.os.Build.VERSION.SDK_INT >= 31) it.blur(24.dp) else it }

// ───────────────────────── Çevrimdışı ekranı: indirilenler ─────────────────────────

@Composable
fun OfflineScreen(vm: MainViewModel, bottomPad: Dp, startPad: Dp) {
    val context = LocalContext.current
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(8000)
            vm.probeOnline()
        }
    }
    val list = vm.downloads.toList().filter { vm.dlState(it.key)?.finished == true }
    val playItems = list.mapNotNull { e ->
        val p = vm.localPath(e.key) ?: return@mapNotNull null
        e to PlayItem(e.title, p, e.icon, "", e.type, e.itemId, true)
    }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(110.dp),
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp + startPad, end = 12.dp, top = statusInset + 72.dp, bottom = bottomPad
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.CloudOff, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        L.t("Çevrimdışısınız", "You're offline"),
                        fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        L.t(
                            "İnternet bağlantısı yok. İndirdiğin içerikleri izleyebilirsin.",
                            "No internet connection. You can watch your downloaded content."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
            if (playItems.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        L.t("İndirilmiş içerik yok", "No downloaded content"),
                        Modifier.fillMaxWidth().padding(top = 40.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle(L.t("İndirilenler", "Downloads")) }
                itemsIndexed(playItems, key = { _, p -> p.first.key }) { idx, (e, _) ->
                    Column(
                        Modifier.clip(RoundedCornerShape(14.dp)).clickable {
                            launchPlayback(context, vm, playItems.map { it.second }, idx, false)
                        }
                    ) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(14.dp)).glass(RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Movie, null, Modifier.size(32.dp), tint = Color.White.copy(alpha = 0.4f))
                            if (!e.icon.isNullOrBlank()) {
                                AsyncImage(
                                    model = e.icon, contentDescription = null,
                                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
                                )
                            }
                            val key = e.key
                            DownloadButton(
                                vm.dlState(key), 32.dp, Modifier.align(Alignment.TopStart).padding(6.dp),
                                onStart = {}, onRemove = { vm.removeDownload(key) }
                            )
                        }
                        Text(
                            e.title, Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = statusInset + 12.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassIconButton(Icons.Filled.Refresh, L.t("Yenile", "Refresh"), size = 44.dp, width = 64.dp) { vm.probeOnline() }
            AccountButton(vm, 44.dp, 64.dp)
        }
    }
}
