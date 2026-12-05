package com.example.iptv

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Son çökmenin kaydını dosyaya yazar; Hakkında ekranından kopyalanabilir (kayıt yoksa hiçbir şey görünmez). */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    /** Java istisnası olmadan ölen süreçler (yerel çökme, bellek vb.) için son çıkış nedenini kaydeder (Android 11+). */
    private fun recordLastExit(ctx: Context) {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val e = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull() ?: return
            val prefs = ctx.getSharedPreferences("lens", Context.MODE_PRIVATE)
            if (e.timestamp <= prefs.getLong("last_exit", 0L)) return
            prefs.edit().putLong("last_exit", e.timestamp).apply()
            val name = when (e.reason) {
                android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
                android.app.ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
                android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                android.app.ApplicationExitInfo.REASON_ANR -> "ANR"
                android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAILURE"
                else -> return
            }
            val fg = e.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
            if (!fg) return
            file(ctx).writeText(
                "TuffStream native exit\n" + java.util.Date(e.timestamp) + "\nreason: " + name + " status=" + e.status +
                    "\nimportance=" + e.importance + " pss=" + e.pss + "KB rss=" + e.rss + "KB" +
                    "\nSDK " + android.os.Build.VERSION.SDK_INT + " " + android.os.Build.MODEL +
                    "\n\n" + scrub((e.description ?: "").take(1500)) + "\n\n" + tombstoneText(e)
            )
            if (name == "CRASH_NATIVE" || name == "SIGNALED") {
                // Büyük olasılıkla çizim (GPU) kaynaklı: cam mercek efektini güvenlik için kapat
                prefs.edit().putBoolean("on", false).apply()
                LensPref.enabled = false
            }
        } catch (_: Throwable) {
        }
    }

    /** Yerel çökme izinden (tombstone) okunabilir metin parçalarını çıkarır; gürültülü (ART/libc/boş bekleyen iş parçacığı) satırlar elenir. */
    private fun tombstoneText(e: android.app.ApplicationExitInfo): String = try {
        val bytes = e.traceInputStream?.use { it.readBytes() } ?: ByteArray(0)
        val noise = Regex("art::|libart|libc\\.so|boot\\.oat|nterp|vdex|libopenjdk|art_jni|art_quick|__start_thread|__pthread|CreateCallback|__ppoll|^poll|syscall|core-oj|Unsafe_park|LockSupport|AbstractQueued|/apex/|/data/app/|/system/|SocketInputStream|NET_Timeout|^2[%./?b]")
        val seen = LinkedHashSet<String>()
        val run = StringBuilder()
        fun flush() {
            if (run.length >= 6) {
                val r = run.toString()
                if (!noise.containsMatchIn(r)) seen.add(r)
            }
            run.setLength(0)
        }
        for (b in bytes) {
            val ch = (b.toInt() and 0xff)
            if (ch in 32..126) run.append(ch.toChar()) else flush()
        }
        flush()
        val out = seen.joinToString("\n")
        if (out.isEmpty()) "(trace yok)" else "trace (" + bytes.size + " bayt):\n" + out.take(7000)
    } catch (_: Throwable) {
        "(trace okunamadı)"
    }

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        recordLastExit(app)
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                file(app).writeText(
                    "TuffStream crash\n" + java.util.Date() + "\nthread: " + t.name + "\nSDK " +
                        android.os.Build.VERSION.SDK_INT + " " + android.os.Build.MODEL + "\n\n" + scrub(sw.toString()).take(12000)
                )
            } catch (_: Throwable) {
            }
            prev?.uncaughtException(t, e)
        }
    }

    /** Adres, kullanıcı adı, şifre, token gibi bilgileri kayıttan temizler. */
    private fun scrub(t: String): String = t
        .replace(Regex("https?://[^\\s\"')>]+"), "<url>")
        .replace(Regex("(?i)(username|password|user|pass|token|api_key|apikey)=[^&\\s]+"), "$1=<hidden>")

    fun read(ctx: Context): String? = try { file(ctx).takeIf { it.exists() }?.readText()?.let { scrub(it) } } catch (_: Exception) { null }
    fun clear(ctx: Context) { try { file(ctx).delete() } catch (_: Exception) { } }
}
