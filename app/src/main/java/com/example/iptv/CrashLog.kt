package com.example.iptv

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Son çökmenin kaydını dosyaya yazar; Hakkında ekranından kopyalanabilir (kayıt yoksa hiçbir şey görünmez). */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                file(app).writeText(
                    "TuffStream crash\n" + java.util.Date() + "\nthread: " + t.name + "\nSDK " +
                        android.os.Build.VERSION.SDK_INT + " " + android.os.Build.MODEL + "\n\n" + sw.toString().take(12000)
                )
            } catch (_: Throwable) {
            }
            prev?.uncaughtException(t, e)
        }
    }

    fun read(ctx: Context): String? = try { file(ctx).takeIf { it.exists() }?.readText() } catch (_: Exception) { null }
    fun clear(ctx: Context) { try { file(ctx).delete() } catch (_: Exception) { } }
}
