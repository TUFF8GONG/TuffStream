package com.example.iptv

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.app.DownloadManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("iptv", Context.MODE_PRIVATE)

    // ---- Hesaplar ----
    val accounts = mutableStateListOf<Account>()
    var activeId by mutableStateOf<String?>(null); private set
    var api by mutableStateOf<Backend?>(null); private set
    val activeAccount: Account? get() = accounts.firstOrNull { it.id == activeId }

    var loginLoading by mutableStateOf(false); private set
    var loginError by mutableStateOf<String?>(null); private set
    var showAddAccount by mutableStateOf(false)
    var showFavorites by mutableStateOf(false)

    // ---- Tema ----
    var themeMode by mutableStateOf(ThemeMode.GLASS); private set
    var langPref by mutableStateOf("system"); private set
    var playerPref by mutableStateOf("internal"); private set

    // ---- Favoriler (hesap başına) ----
    /** Eklenme sırasına göre (en eski önce) */
    var favList by mutableStateOf<List<String>>(emptyList()); private set
    var favSet by mutableStateOf<Set<String>>(emptySet()); private set
    var favCats by mutableStateOf<Set<String>>(emptySet()); private set
    var hiddenCats by mutableStateOf<Set<String>>(emptySet()); private set
    /** Son izlenenler, en yeni başta ("TYPE:id") */
    var recentList by mutableStateOf<List<String>>(emptyList()); private set
    /** Tüm sekmelerde ortak arama metni */
    var searchQuery by mutableStateOf("")

    /** Filmler/Diziler: true = sağlayıcının "yeni" sırası, false = A–Z (varsayılan). Sekme başına saklanır. */
    private val sortNewMap = mutableStateMapOf<ContentType, Boolean>()
    fun isSortNew(t: ContentType): Boolean = sortNewMap[t] ?: prefs.getBoolean("sort_new_${t.name}", false)
    fun toggleSortNew(t: ContentType) {
        val v = !isSortNew(t)
        sortNewMap[t] = v
        prefs.edit().putBoolean("sort_new_${t.name}", v).apply()
    }
    var defaultCats by mutableStateOf<Map<String, String>>(emptyMap()); private set

    // ---- İndirmeler (DownloadManager: arka planda, bildirimli, ağ kesilince kaldığı yerden devam) ----
    val downloads = mutableStateListOf<DlEntry>()
    val dlStates = mutableStateMapOf<String, DlState>()
    private var pollJob: Job? = null
    private val failNotified = HashSet<String>()
    private val dm: DownloadManager by lazy {
        getApplication<Application>().getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    }

    // ---- İçerik önbelleği ----
    val categories = mutableStateMapOf<ContentType, List<Category>>()
    val items = mutableStateMapOf<ContentType, List<Item>>()
    val loading = mutableStateMapOf<ContentType, Boolean>()
    val errors = mutableStateMapOf<ContentType, String>()

    var openSeries by mutableStateOf<Item?>(null); private set
    var seriesInfo by mutableStateOf<SeriesInfo?>(null); private set
    var seriesLoading by mutableStateOf(false); private set
    var seriesError by mutableStateOf<String?>(null); private set

    // ---- Çevrimdışı durumu: sunucuya bağlanılamayınca (ağ hatası) otomatik açılır, bağlanınca kapanır ----
    var offline by mutableStateOf(false); private set

    private fun isNetworkError(e: Throwable?): Boolean {
        var t = e
        var n = 0
        while (t != null && n++ < 6) {
            if (t is java.io.IOException) return true
            t = t.cause
        }
        return false
    }

    /** Çevrimdışıyken arka planda sessizce yeniden dener; bağlanırsa ekran kendiliğinden normale döner. */
    fun probeOnline() {
        val t = api?.types?.firstOrNull() ?: return
        load(t, true)
    }

    // ---------- Hesap yönetimi ----------

    private fun loadAccounts() {
        val raw = prefs.getString("accounts", null) ?: return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val type = try {
                    BackendType.valueOf(o.optString("type", "XTREAM"))
                } catch (_: Exception) {
                    BackendType.XTREAM
                }
                accounts.add(
                    Account(
                        o.getString("id"), o.getString("name"), o.getString("server"),
                        o.getString("user"), o.getString("pass"), type
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun saveAccounts() {
        val arr = JSONArray()
        accounts.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("name", it.name).put("server", it.server)
                    .put("user", it.user).put("pass", it.pass).put("type", it.type.name)
            )
        }
        prefs.edit().putString("accounts", arr.toString()).apply()
    }

    /** Eski sürümde tek hesap saklanıyordu; varsa yeni yapıya taşı. */
    private fun migrateLegacy() {
        if (accounts.isNotEmpty()) return
        val server = prefs.getString("server", "") ?: ""
        val user = prefs.getString("user", "") ?: ""
        val pass = prefs.getString("pass", "") ?: ""
        if (server.isNotBlank() && user.isNotBlank()) {
            val base = normalizeServer(server)
            accounts.add(Account(UUID.randomUUID().toString(), user, base, user, pass))
            saveAccounts()
            prefs.edit().remove("server").remove("user").remove("pass").apply()
        }
    }

    private fun clearCaches() {
        categories.clear(); items.clear(); loading.clear(); errors.clear(); epgCache.clear()
        closeSeries()
        closeAlbum()
        showFavorites = false
    }

    private fun activate(acc: Account) {
        activeId = acc.id
        api = createBackend(acc)
        clearCaches()
        setFavs(loadFavList(acc.id))
        hiddenCats = (prefs.getStringSet("hidc_${acc.id}", null) ?: emptySet()).toSet()
        recentList = try {
            val arr = JSONArray(prefs.getString("recent_${acc.id}", "[]") ?: "[]")
            (0 until arr.length()).map { arr.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
        searchQuery = ""
        loadDownloads(acc.id)
        favCats = (prefs.getStringSet("favc_${acc.id}", null) ?: emptySet()).toSet()
        val defs = mutableMapOf<String, String>()
        ContentType.values().forEach { t ->
            prefs.getString("defcat_${acc.id}_${t.name}", null)?.let { defs[t.name] = it }
        }
        defaultCats = defs
        prefs.edit().putString("active", acc.id).apply()
    }

    private fun setFavs(list: List<String>) {
        favList = list
        favSet = list.toSet()
    }

    private fun loadFavList(accId: String): List<String> {
        val raw = prefs.getString("favl_$accId", null)
        if (raw != null) {
            try {
                val arr = JSONArray(raw)
                return (0 until arr.length()).map { arr.getString(it) }
            } catch (_: Exception) {
            }
        }
        // Eski sürüm: sırasız küme
        return (prefs.getStringSet("favi_$accId", null) ?: emptySet()).toList()
    }

    private fun saveFavList() {
        val id = activeId ?: return
        val arr = JSONArray()
        favList.forEach { arr.put(it) }
        prefs.edit().putString("favl_$id", arr.toString()).apply()
    }

    private fun createBackend(acc: Account): Backend = when (acc.type) {
        BackendType.M3U -> M3uApi(getApplication<Application>(), acc.server)
        BackendType.XTREAM -> XtreamApi(acc.server, acc.user, acc.pass)
        BackendType.JELLYFIN -> JellyfinApi(acc.server, acc.user, acc.pass, getApplication<Application>())
    }

    private fun isTlsProblem(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            if (t is javax.net.ssl.SSLException) return true
            val m = t.message.orEmpty()
            if (m.contains("TLS packet", ignoreCase = true) || m.contains("Unable to parse TLS", ignoreCase = true)) return true
            t = t.cause
        }
        return false
    }

    fun clearLoginError() {
        loginError = null
    }

    fun addAccount(type: BackendType, server: String, user: String, pass: String) {
        // Jellyfin'de şifre boş olabilir
        if (server.isBlank() || user.isBlank() || (type == BackendType.XTREAM && pass.isBlank())) {
            loginError = L.t("Gerekli alanları doldurun", "Please fill in the required fields")
            return
        }
        loginLoading = true
        loginError = null
        viewModelScope.launch {
            val u = user.trim()
            val p = if (type == BackendType.JELLYFIN) pass else pass.trim()
            var draft = Account("", u, normalizeServer(server), u, p, type)
            try {
                // Şema/port yazılmadıysa olası adresleri aynı anda dener, ilk başarılı olan kazanır
                val cands = ArrayList<Account>()
                cands += draft
                if (!hasScheme(server)) {
                    val raw = server.trim().trimEnd('/')
                    val hostPort = raw.substringBefore('/')
                    val hasPort = hostPort.contains(':')
                    val first = draft.server
                    val other = if (first.startsWith("https://")) "http://" + first.removePrefix("https://") else "https://" + first.removePrefix("http://")
                    cands += draft.copy(server = other)
                    if (type == BackendType.JELLYFIN && !hasPort) {
                        cands += draft.copy(server = "http://$hostPort:8096")
                        cands += draft.copy(server = "https://$hostPort:8920")
                    }
                }
                var winner: Account? = null
                var firstErr: Exception? = null
                if (cands.size == 1) {
                    try {
                        createBackend(draft).authenticate()
                        winner = draft
                    } catch (e: Exception) {
                        firstErr = e
                        // Sunucu düz HTTP konuşuyorsa https:// ile "TLS" hatası alınır -> otomatik http:// dene
                        if (draft.server.startsWith("https://") && isTlsProblem(e)) {
                            val plain = draft.copy(server = "http://" + draft.server.removePrefix("https://"))
                            try {
                                createBackend(plain).authenticate()
                                winner = plain
                            } catch (_: Exception) {
                            }
                        }
                    }
                } else {
                    val ch = kotlinx.coroutines.channels.Channel<Pair<Int, Exception?>>(cands.size)
                    val jobs = cands.mapIndexed { i, c ->
                        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            val r: Exception? = try { createBackend(c).authenticate(); null } catch (e: Exception) { e }
                            ch.trySend(i to r)
                        }
                    }
                    for (n in cands.indices) {
                        val (i, err) = ch.receive()
                        if (err == null) { winner = cands[i]; break }
                        if (i == 0) firstErr = err
                        if (firstErr == null) firstErr = err
                    }
                    jobs.forEach { it.cancel() }
                }
                draft = winner ?: throw (firstErr ?: Exception(L.t("Bağlantı hatası", "Connection error")))
                val existing = accounts.firstOrNull {
                    it.type == type && it.server == draft.server && it.user == u
                }
                val acc = existing ?: draft.copy(id = UUID.randomUUID().toString()).also {
                    accounts.add(it)
                    saveAccounts()
                }
                showAddAccount = false
                activate(acc)
            } catch (e: Exception) {
                loginError = e.message ?: L.t("Bağlantı hatası", "Connection error")
            } finally {
                loginLoading = false
            }
        }
    }

    /** M3U: bağlantıdan ya da cihazdan seçilen dosyadan oynatma listesi ekle. */
    fun addM3u(name: String, link: String, fileUri: Uri?) {
        if (link.isBlank() && fileUri == null) {
            loginError = L.t("Bir bağlantı yazın ya da dosya seçin", "Enter a link or choose a file")
            return
        }
        loginLoading = true
        loginError = null
        viewModelScope.launch {
            var copied: File? = null
            try {
                val source: String
                var label = name.trim()
                if (fileUri != null) {
                    val f = File(getApplication<Application>().filesDir, "m3u_" + UUID.randomUUID().toString() + ".m3u")
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        getApplication<Application>().contentResolver.openInputStream(fileUri)?.use { input ->
                            f.outputStream().use { out -> input.copyTo(out) }
                        } ?: throw Exception(L.t("Dosya okunamadı", "Couldn't read the file"))
                    }
                    copied = f
                    source = "file:" + f.name
                    if (label.isEmpty()) label = L.t("Oynatma listesi", "Playlist")
                } else {
                    source = normalizeServer(link)
                    if (label.isEmpty()) label = Uri.parse(source).host ?: L.t("Oynatma listesi", "Playlist")
                }
                var finalSource = source
                try {
                    M3uApi(getApplication<Application>(), source).authenticate()
                } catch (first: Exception) {
                    if (fileUri == null && source.startsWith("https://") && isTlsProblem(first)) {
                        val plain = "http://" + source.removePrefix("https://")
                        try {
                            M3uApi(getApplication<Application>(), plain).authenticate()
                            finalSource = plain
                        } catch (_: Exception) {
                            throw first
                        }
                    } else throw first
                }
                val acc = Account(UUID.randomUUID().toString(), label, finalSource, label, "", BackendType.M3U)
                accounts.add(acc)
                saveAccounts()
                copied = null
                showAddAccount = false
                activate(acc)
            } catch (e: Exception) {
                copied?.delete()
                loginError = e.message ?: L.t("Bağlantı hatası", "Connection error")
            } finally {
                loginLoading = false
            }
        }
    }

    fun switchAccount(id: String) {
        if (id == activeId) return
        accounts.firstOrNull { it.id == id }?.let { activate(it) }
    }

    fun openAddAccount() {
        loginError = null
        showAddAccount = true
    }

    /** Aktif hesaptan çıkış yap (hesabı listeden kaldırır). Başka hesap varsa ona geçer. */
    fun logoutActive() {
        val acc = activeAccount ?: return
        accounts.remove(acc)
        saveAccounts()
        downloads.forEach { try { dm.remove(it.dmId) } catch (_: Exception) {} }
        downloads.clear(); dlStates.clear()
        val e = prefs.edit()
        e.remove("favi_${acc.id}").remove("favl_${acc.id}").remove("favc_${acc.id}").remove("hidc_${acc.id}").remove("recent_${acc.id}").remove("dl_${acc.id}")
        if (acc.type == BackendType.M3U && acc.server.startsWith("file:")) {
            File(getApplication<Application>().filesDir, acc.server.removePrefix("file:")).delete()
        }
        ContentType.values().forEach { e.remove("defcat_${acc.id}_${it.name}") }
        e.apply()
        val next = accounts.firstOrNull()
        if (next != null) {
            activate(next)
        } else {
            activeId = null
            api = null
            clearCaches()
            setFavs(emptyList()); hiddenCats = emptySet(); recentList = emptyList(); favCats = emptySet(); defaultCats = emptyMap()
            prefs.edit().remove("active").apply()
        }
    }

    // ---------- Tema ----------

    fun setTheme(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString("theme", mode.name).apply()
    }

    fun choosePlayer(mode: String) {
        playerPref = if (mode == "external") "external" else "internal"
        prefs.edit().putString("player", playerPref).apply()
    }

    fun setLanguage(code: String) {
        langPref = code
        L.pref = code
        prefs.edit().putString("lang", code).apply()
    }

    // ---------- Favoriler ----------

    private fun key(type: ContentType, id: String) = "${type.name}:$id"

    fun isFav(type: ContentType, id: String) = key(type, id) in favSet

    /** Favorinin sırası (eklenme sırası); favori değilse çok büyük bir sayı. */
    fun favRankMap(type: ContentType): Map<String, Int> {
        val prefix = type.name + ":"
        val m = HashMap<String, Int>()
        favList.forEachIndexed { i, k -> if (k.startsWith(prefix)) m[k.substring(prefix.length)] = i }
        return m
    }

    fun toggleFav(type: ContentType, id: String) {
        val k = key(type, id)
        setFavs(if (k in favSet) favList - k else favList + k)
        saveFavList()
    }

    fun isFavCat(type: ContentType, catId: String) = key(type, catId) in favCats

    fun toggleFavCat(type: ContentType, catId: String) {
        val k = key(type, catId)
        favCats = if (k in favCats) favCats - k else favCats + k
        activeId?.let { prefs.edit().putStringSet("favc_$it", favCats).apply() }
    }

    fun isHiddenCat(type: ContentType, catId: String) = key(type, catId) in hiddenCats

    fun toggleHiddenCat(type: ContentType, catId: String) {
        val k = key(type, catId)
        hiddenCats = if (k in hiddenCats) hiddenCats - k else hiddenCats + k
        activeId?.let { prefs.edit().putStringSet("hidc_$it", hiddenCats).apply() }
    }

    // ---------- İndirmeler ----------

    private fun toast(msg: String) {
        Toast.makeText(getApplication(), msg, Toast.LENGTH_LONG).show()
    }

    private fun loadDownloads(accId: String) {
        downloads.clear(); dlStates.clear(); failNotified.clear()
        try {
            val arr = JSONArray(prefs.getString("dl_$accId", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                downloads.add(
                    DlEntry(
                        o.getString("key"), ContentType.valueOf(o.getString("type")), o.getString("item"),
                        o.optString("ep").ifEmpty { null }, o.getString("title"), o.getString("file"), o.getLong("dm"),
                        o.optString("icon").ifEmpty { null }
                    )
                )
            }
        } catch (_: Exception) {
        }
        if (downloads.isNotEmpty()) ensurePolling()
    }

    private fun saveDownloads() {
        val id = activeId ?: return
        val arr = JSONArray()
        downloads.forEach {
            arr.put(
                JSONObject().put("key", it.key).put("type", it.type.name).put("item", it.itemId)
                    .put("ep", it.epId ?: "").put("title", it.title).put("file", it.fileName).put("dm", it.dmId).put("icon", it.icon ?: "")
            )
        }
        prefs.edit().putString("dl_$id", arr.toString()).apply()
    }

    fun dlKey(type: ContentType, itemId: String, epId: String? = null) =
        if (epId != null) "SERIES:$itemId:$epId" else "${type.name}:$itemId"

    fun dlState(key: String): DlState? = dlStates[key]

    fun hasDownloads(type: ContentType) = downloads.any { it.type == type }

    fun downloadedItemIds(type: ContentType): Set<String> =
        downloads.filter { it.type == type }.map { it.itemId }.toSet()

    /** Tamamlanmış indirmenin dosya yolu (yoksa null) */
    fun localPath(key: String): String? =
        dlStates[key]?.takeIf { it.finished }?.path?.takeIf { try { File(it).canRead() } catch (_: Exception) { false } }

    /** Tamamlanan indirmelerin toplam boyutu (bayt) */
    fun downloadsBytes(): Long =
        downloads.sumOf { e -> dlStates[e.key]?.takeIf { it.finished }?.let { maxOf(it.total, it.done) } ?: 0L }

    fun downloadsCount(): Int = downloads.size

    /** Tüm indirmeleri (dosyalarıyla birlikte) siler */
    fun removeAllDownloads() {
        downloads.toList().forEach { removeDownload(it.key) }
    }

    fun startDownload(type: ContentType, item: Item, ep: Episode? = null) {
        val a = api ?: return
        val key = dlKey(type, item.id, ep?.id)
        if (downloads.any { it.key == key }) return
        val url = if (ep != null) a.episodeUrl(ep) else a.movieUrl(item)
        if (!Dl.supported(url)) {
            toast(L.t(
                "Bu içerik indirmeye uygun değil (akış/HLS biçimi).",
                "This content can't be downloaded (stream/HLS format)."
            ))
            return
        }
        val title = if (ep != null) "${item.name} S${ep.season}E${ep.num}" else item.name
        val fileName = Dl.safeName(title) + "_" + Integer.toHexString(key.hashCode()) + "." + Dl.ext(url)
        try {
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(title)
                .setDescription("TuffStream")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .addRequestHeader("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
            if (Build.VERSION.SDK_INT >= 29) {
                // Herkese açık İndirilenler klasörü: Download/TuffStream Downloads
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "TuffStream Downloads/$fileName")
            } else {
                // Eski Android'de izin gerektirmemesi için uygulama klasörü
                req.setDestinationInExternalFilesDir(getApplication<Application>(), Environment.DIRECTORY_MOVIES, "TuffStream/$fileName")
            }
            val id = dm.enqueue(req)
            downloads.add(DlEntry(key, type, item.id, ep?.id, title, fileName, id, item.icon))
            saveDownloads()
            toast(L.t("İndirme başladı", "Download started"))
            ensurePolling()
        } catch (e: Exception) {
            toast(L.t("İndirme başlatılamadı", "Download couldn't be started"))
        }
    }

    fun removeDownload(key: String) {
        val e = downloads.firstOrNull { it.key == key } ?: return
        try { dm.remove(e.dmId) } catch (_: Exception) {}
        downloads.remove(e)
        dlStates.remove(key)
        saveDownloads()
    }

    private fun ensurePolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (true) {
                refreshDownloads()
                val anyActive = downloads.any { dlStates[it.key]?.active != false }
                if (!anyActive) break
                delay(1000)
            }
        }
    }

    private fun refreshDownloads() {
        if (downloads.isEmpty()) return
        val ids = downloads.map { it.dmId }.toLongArray()
        val found = HashSet<Long>()
        try {
            dm.query(DownloadManager.Query().setFilterById(*ids))?.use { c ->
                val iId = c.getColumnIndex(DownloadManager.COLUMN_ID)
                val iSt = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val iDone = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val iTot = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val iRe = c.getColumnIndex(DownloadManager.COLUMN_REASON)
                val iUri = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    found.add(id)
                    val e = downloads.firstOrNull { it.dmId == id } ?: continue
                    val st = DlState(
                        c.getInt(iSt), c.getLong(iDone), c.getLong(iTot), c.getInt(iRe),
                        c.getString(iUri)?.let { Uri.parse(it).path }
                    )
                    dlStates[e.key] = st
                    if (st.failed && failNotified.add(e.key)) {
                        val code = st.reason
                        val detail = when {
                            code in 400..599 -> "HTTP $code"
                            code == DownloadManager.ERROR_INSUFFICIENT_SPACE -> L.t("Yetersiz depolama", "Not enough storage")
                            else -> "#$code"
                        }
                        toast(L.t("İndirme başarısız: {0}", "Download failed: {0}", detail))
                    }
                }
            }
        } catch (_: Exception) {
            return
        }
        // Bildirimden iptal edilmiş / silinmiş indirmeleri listeden düş
        val gone = downloads.filter { it.dmId !in found }
        if (gone.isNotEmpty()) {
            gone.forEach { dlStates.remove(it.key); downloads.remove(it) }
            saveDownloads()
        }
    }

    fun hasRecent(type: ContentType) = recentList.any { it.startsWith(type.name + ":") }

    /** id -> sıra (0 = en son izlenen) */
    fun recentRankMap(type: ContentType): Map<String, Int> {
        val prefix = type.name + ":"
        val m = HashMap<String, Int>()
        var n = 0
        recentList.forEach { k -> if (k.startsWith(prefix)) m[k.substring(prefix.length)] = n++ }
        return m
    }

    fun addRecent(type: ContentType, id: String) {
        val k = key(type, id)
        val counts = HashMap<String, Int>()
        val out = ArrayList<String>()
        for (e in listOf(k) + recentList.filter { it != k }) {
            val t = e.substringBefore(':')
            val c = (counts[t] ?: 0) + 1
            if (c <= 10) { counts[t] = c; out.add(e) }
        }
        recentList = out
        val arr = JSONArray()
        out.forEach { arr.put(it) }
        activeId?.let { prefs.edit().putString("recent_$it", arr.toString()).apply() }
    }

    fun defaultCat(type: ContentType): String? = defaultCats[type.name]

    fun toggleDefaultCat(type: ContentType, catId: String) {
        val id = activeId ?: return
        val prefKey = "defcat_${id}_${type.name}"
        if (defaultCats[type.name] == catId) {
            defaultCats = defaultCats - type.name
            prefs.edit().remove(prefKey).apply()
        } else {
            defaultCats = defaultCats + (type.name to catId)
            prefs.edit().putString(prefKey, catId).apply()
        }
    }

    // ---------- Program rehberi (EPG) ----------

    val epgCache = mutableStateMapOf<String, List<EpgEntry>>()
    private val epgBusy = HashSet<String>()

    fun loadEpg(item: Item) {
        val a = api ?: return
        val now = System.currentTimeMillis()
        if (epgCache[item.id]?.any { it.endMs > now } == true) return
        if (!epgBusy.add(item.id)) return
        viewModelScope.launch {
            try {
                var l = try { a.epg(item) } catch (_: Exception) { emptyList() }
                if (l.none { it.endMs > now }) {
                    // Sunucu rehber vermedi: internetteki ücretsiz rehberden tamamla (arka planda, ana ekranı bloklamaz)
                    val g = try { EpgGuide.lookup(getApplication<Application>(), item.name, item.epgId, categories[ContentType.LIVE]?.firstOrNull { it.id == item.categoryId }?.name) } catch (_: Exception) { emptyList() }
                    if (g.isNotEmpty()) l = g
                }
                if (api === a) epgCache[item.id] = l
            } catch (_: Exception) {
                if (api === a) epgCache[item.id] = emptyList()
            } finally {
                epgBusy.remove(item.id)
            }
        }
    }

    // ---------- İçerik ----------

    fun load(type: ContentType, force: Boolean = false) {
        val a = api ?: return
        if (loading[type] == true) return
        if (!force && items.containsKey(type)) return
        loading[type] = true
        errors.remove(type)
        viewModelScope.launch {
            try {
                if (force) a.refresh()
                val content = a.loadContent(type)
                if (api === a) {
                    categories[type] = content.categories
                    items[type] = content.items
                    offline = false
                }
            } catch (e: Exception) {
                if (api === a) {
                    errors[type] = e.message ?: L.t("Yüklenemedi", "Couldn't load")
                    if (isNetworkError(e)) offline = true
                }
            } finally {
                if (api === a) loading[type] = false
            }
        }
    }

    fun openSeries(item: Item) {
        val a = api ?: return
        openSeries = item
        seriesInfo = null
        seriesError = null
        seriesLoading = true
        viewModelScope.launch {
            try {
                val info = a.seriesInfo(item)
                if (openSeries?.id == item.id) seriesInfo = info
            } catch (e: Exception) {
                seriesError = e.message ?: L.t("Dizi bilgisi alınamadı", "Couldn't load series info")
            } finally {
                seriesLoading = false
            }
        }
    }

    // ---------- Maç paneli ----------

    var showFootball by mutableStateOf(false)
    var footballOffset by mutableStateOf(0); private set
    var footballMatches by mutableStateOf<List<Match>>(emptyList()); private set
    var footballLoading by mutableStateOf(false); private set
    var footballError by mutableStateOf<String?>(null); private set
    private var footballJob: Job? = null

    /** Cihazın bulunduğu bölge (operatör ağı / bölge ayarı / dil tahmini) */
    val country: String = Football.detectCountry(app)
    var fbLeague by mutableStateOf(prefs.getString("fb_league", null) ?: Football.defaultLeague(country)); private set
    var fbClubs by mutableStateOf(
        try {
            val arr = JSONArray(prefs.getString("fb_clubs", null) ?: "")
            (0 until arr.length()).map { arr.getString(it) }
        } catch (_: Exception) {
            Football.defaultClubs
        }
    ); private set

    var fbSports by mutableStateOf(
        try {
            val arr = JSONArray(prefs.getString("fb_sports", null) ?: "")
            val saved = (0 until arr.length()).map { arr.getString(it) }.toSet()
            // EuroLeague sonradan eklendi: kayıtlı seçimi olan kullanıcılarda bir kez otomatik aç
            if (!prefs.getBoolean("fb_el_added", false)) {
                prefs.edit().putBoolean("fb_el_added", true).apply()
                saved + "euroleague"
            } else saved
        } catch (_: Exception) {
            Football.defaultSports.toSet()
        }
    ); private set
    var otherMatches by mutableStateOf<List<Match>>(emptyList()); private set
    var otherLoading by mutableStateOf(false); private set
    private var otherJob: Job? = null

    fun toggleFbSport(key: String) {
        fbSports = if (key in fbSports) fbSports - key else fbSports + key
        val arr = JSONArray()
        fbSports.forEach { arr.put(it) }
        prefs.edit().putString("fb_sports", arr.toString()).apply()
    }

    fun chooseFbLeague(slug: String) {
        fbLeague = slug
        prefs.edit().putString("fb_league", slug).apply()
    }

    fun toggleFbClub(label: String) {
        storeFbClubs(if (label in fbClubs) fbClubs - label else fbClubs + label)
    }

    fun addFbClub(label: String) {
        val t = label.trim()
        if (t.isEmpty() || fbClubs.any { it.equals(t, ignoreCase = true) }) return
        storeFbClubs(fbClubs + t)
    }

    private fun storeFbClubs(list: List<String>) {
        fbClubs = list
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString("fb_clubs", arr.toString()).apply()
    }

    fun resetFbSettings() {
        fbLeague = Football.defaultLeague(country)
        prefs.edit().remove("fb_league").remove("fb_clubs").remove("fb_sports").apply()
        fbClubs = Football.defaultClubs
        fbSports = Football.defaultSports.toSet()
    }

    /** Maç kartındaki kanala dokununca: Canlı TV'de o kanalın kategorisine git */
    class LiveJump(val keywords: List<String>)
    var liveJump by mutableStateOf<LiveJump?>(null)

    fun jumpToChannel(channel: String) {
        val kw = Football.channelKeywords(channel)
        if (kw.isEmpty()) return
        showFootball = false
        showFavorites = false
        closeSeries()
        liveJump = LiveJump(kw)
        load(ContentType.LIVE)
    }

    fun openFootball() {
        showFootball = true
        loadFootball(0)
    }

    fun loadFootball(offset: Int) {
        footballOffset = offset
        footballJob?.cancel()
        footballLoading = true
        footballError = null
        otherJob?.cancel()
        otherLoading = true
        otherJob = viewModelScope.launch {
            try {
                val list = Football.fetchOther(offset, fbSports, country)
                if (footballOffset == offset) otherMatches = list
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (footballOffset == offset) otherMatches = emptyList()
            } finally {
                if (footballOffset == offset) otherLoading = false
            }
        }
        footballJob = viewModelScope.launch {
            try {
                val list = Football.fetchDay(offset, fbLeague, fbClubs, country)
                if (footballOffset == offset) footballMatches = list
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (footballOffset == offset) {
                    footballMatches = emptyList()
                    footballError = L.t("Maçlar yüklenemedi. İnternetini kontrol et.", "Couldn't load matches. Check your connection.")
                }
            } finally {
                if (footballOffset == offset) footballLoading = false
            }
        }
    }

    // ---------- Müzik albümü ----------

    var albumItem by mutableStateOf<Item?>(null); private set
    var albumTracks by mutableStateOf<List<Track>?>(null); private set
    var albumLoading by mutableStateOf(false); private set
    var albumError by mutableStateOf<String?>(null); private set

    fun openAlbum(item: Item) {
        val a = api ?: return
        albumItem = item
        albumTracks = null
        albumError = null
        albumLoading = true
        viewModelScope.launch {
            try {
                val l = a.albumTracks(item)
                if (albumItem?.id == item.id) albumTracks = l
            } catch (e: Exception) {
                albumError = e.message ?: L.t("Albüm yüklenemedi", "Couldn't load album")
            } finally {
                albumLoading = false
            }
        }
    }

    fun closeAlbum() {
        albumItem = null
        albumTracks = null
        albumError = null
    }

    fun closeSeries() {
        openSeries = null
        seriesInfo = null
        seriesError = null
    }

    // Başlatma bloğu en sonda: yukarıdaki tüm özellikler (epgCache, downloads, ...) hazır olduktan sonra çalışır.
    init {
        themeMode = try {
            ThemeMode.valueOf(prefs.getString("theme", "") ?: "")
        } catch (_: Exception) {
            ThemeMode.GLASS
        }
        val rawLang = prefs.getString("lang", "system") ?: "system"
        langPref = when (rawLang) {
            "SYSTEM", "" -> "system"
            "EN" -> "en"
            "TR" -> "tr"
            else -> rawLang
        }
        L.pref = langPref
        playerPref = if (prefs.getString("player", "internal") == "external") "external" else "internal"
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { Artwork.init(getApplication<Application>()) }
        loadAccounts()
        migrateLegacy()
        val saved = prefs.getString("active", null)
        val start = accounts.firstOrNull { it.id == saved } ?: accounts.firstOrNull()
        if (start != null) activate(start)
    }
}
