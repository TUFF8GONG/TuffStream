package com.example.iptv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** GitHub Releases'ten sürüm denetimi + APK'yı doğrudan indirip kurulum ekranını açma. */
object Updater {
    const val REPO = "TUFF8GONG/TuffStream"

    data class Rel(val tag: String, val version: String, val url: String, val size: Long, val sha256: String?, val notes: String)

    sealed interface UState {
        object Idle : UState
        object Checking : UState
        data class UpToDate(val version: String) : UState
        data class Available(val rel: Rel) : UState
        data class Downloading(val rel: Rel, val pct: Int) : UState
        data class Ready(val rel: Rel) : UState
        data class Failed(val msg: String) : UState
    }

    var state: UState by mutableStateOf(UState.Idle)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun localVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()

    private fun parts(v: String) = v.trim().trimStart('v', 'V').split('.', '-', '+')
        .map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    fun isNewer(remote: String, local: String): Boolean {
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun open(url: String, json: Boolean): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 30000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "TuffStream")
            setRequestProperty("Accept", if (json) "application/vnd.github+json" else "application/octet-stream")
        }

    fun check(ctx: Context) {
        if (state is UState.Checking || state is UState.Downloading) return
        val app = ctx.applicationContext
        state = UState.Checking
        scope.launch {
            state = try {
                val c = open("https://api.github.com/repos/$REPO/releases/latest", true)
                when {
                    c.responseCode == 404 -> UState.Failed(L.t("Henüz yayınlanmış bir sürüm yok.", "No release has been published yet."))
                    c.responseCode !in 200..299 -> throw IOException("HTTP ${c.responseCode}")
                    else -> {
                        val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                        val tag = j.getString("tag_name")
                        val assets = j.getJSONArray("assets")
                        var apk: JSONObject? = null
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            if (a.getString("name").endsWith(".apk", ignoreCase = true)) { apk = a; break }
                        }
                        val local = localVersion(app)
                        if (apk == null) UState.Failed(L.t("Bu sürümde APK dosyası yok.", "This release has no APK file."))
                        else {
                            val rel = Rel(
                                tag, tag.trimStart('v', 'V'), apk.getString("browser_download_url"), apk.optLong("size"),
                                apk.optString("digest").removePrefix("sha256:").ifBlank { null }, j.optString("body")
                            )
                            if (isNewer(rel.version, local)) UState.Available(rel) else UState.UpToDate(local)
                        }
                    }
                }
            } catch (e: Exception) {
                UState.Failed(L.t("Denetlenemedi: ", "Could not check: ") + (e.message ?: e.javaClass.simpleName))
            }
        }
    }

    fun canInstall(ctx: Context) = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun download(ctx: Context, r: Rel) {
        if (state is UState.Downloading) return
        val app = ctx.applicationContext
        state = UState.Downloading(r, 0)
        scope.launch {
            try {
                val dir = File(app.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val out = File(dir, "TuffStream-${r.version}.apk")
                val c = open(r.url, false)
                if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
                val total = if (c.contentLengthLong > 0) c.contentLengthLong else r.size
                val md = MessageDigest.getInstance("SHA-256")
                c.inputStream.use { ins ->
                    out.outputStream().use { os ->
                        val buf = ByteArray(64 * 1024)
                        var read = 0L; var last = -1
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            os.write(buf, 0, n); md.update(buf, 0, n); read += n
                            if (total > 0) {
                                val p = (read * 100 / total).toInt()
                                if (p != last) { last = p; state = UState.Downloading(r, p) }
                            }
                        }
                    }
                }
                r.sha256?.let { exp ->
                    val got = md.digest().joinToString("") { "%02x".format(it) }
                    if (!got.equals(exp, ignoreCase = true)) {
                        out.delete()
                        throw IOException(L.t("Dosya doğrulanamadı.", "File verification failed."))
                    }
                }
                state = UState.Ready(r)
                withContext(Dispatchers.Main) { install(app, out) }
            } catch (e: Exception) {
                state = UState.Failed(L.t("İndirilemedi: ", "Download failed: ") + (e.message ?: e.javaClass.simpleName))
            }
        }
    }

    fun install(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun readyFile(ctx: Context, r: Rel) = File(File(ctx.cacheDir, "updates"), "TuffStream-${r.version}.apk")
}

@Composable
fun UpdateSection() {
    val ctx = LocalContext.current
    val st = Updater.state
    var needPerm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when (st) {
            is Updater.UState.Idle, is Updater.UState.UpToDate, is Updater.UState.Failed -> {
                OutlinedButton(onClick = { Updater.check(ctx) }) {
                    Text(L.t("Güncellemeleri denetle", "Check for updates"))
                }
                when (st) {
                    is Updater.UState.UpToDate -> Text(
                        L.t("Uygulama güncel", "You're up to date") + " (v${st.version})",
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
                    )
                    is Updater.UState.Failed -> Text(
                        st.msg, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center
                    )
                    else -> {}
                }
            }
            is Updater.UState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(L.t("Denetleniyor…", "Checking…"), style = MaterialTheme.typography.bodyMedium)
            }
            is Updater.UState.Available -> {
                val mb = if (st.rel.size > 0) " · %.1f MB".format(st.rel.size / 1048576.0) else ""
                Text(
                    L.t("Yeni sürüm: ", "New version: ") + "v${st.rel.version}$mb",
                    style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center
                )
                val notes = st.rel.notes.trim().take(300)
                if (notes.isNotEmpty()) Text(notes, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Button(onClick = {
                    if (Updater.canInstall(ctx)) { needPerm = false; Updater.download(ctx, st.rel) }
                    else { needPerm = true; Updater.openInstallPermission(ctx) }
                }) { Text(L.t("İndir ve kur", "Download & install")) }
                if (needPerm) Text(
                    L.t(
                        "Açılan ekranda bu uygulamaya izin ver, sonra geri dönüp tekrar bas.",
                        "Allow this app on the screen that opened, then come back and tap again."
                    ),
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
                )
            }
            is Updater.UState.Downloading -> {
                Text(L.t("İndiriliyor… ", "Downloading… ") + "${st.pct}%", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { st.pct / 100f }, modifier = Modifier.fillMaxWidth())
            }
            is Updater.UState.Ready -> {
                Text(
                    L.t("Kurulum ekranı açıldı. Onaylayınca uygulama güncellenir.", "The installer opened. Confirm to update the app."),
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
                )
                OutlinedButton(onClick = {
                    val f = Updater.readyFile(ctx, st.rel)
                    if (f.exists()) Updater.install(ctx, f)
                }) { Text(L.t("Kurulumu tekrar aç", "Open installer again")) }
            }
        }
    }
}
