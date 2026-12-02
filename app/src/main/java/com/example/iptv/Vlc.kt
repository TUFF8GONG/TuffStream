package com.example.iptv

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

private const val VLC_PACKAGE = "org.videolan.vlc"

fun playInVlc(context: Context, url: String, title: String) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndTypeAndNormalize(Uri.parse(url), "video/*")
        setPackage(VLC_PACKAGE)
        putExtra("title", title)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, L.t("VLC yüklü değil. Play Store açılıyor…", "VLC is not installed. Opening Play Store…"), Toast.LENGTH_LONG).show()
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$VLC_PACKAGE"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$VLC_PACKAGE"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(market) } catch (_: Exception) { context.startActivity(web) }
    }
}

fun openVlcStore(context: Context) {
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$VLC_PACKAGE"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$VLC_PACKAGE"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { context.startActivity(market) } catch (_: Exception) {
        try { context.startActivity(web) } catch (_: Exception) {}
    }
}

/** İndirilmiş yerel dosyayı VLC'de oynat (FileProvider ile). */
fun playLocalInVlc(context: Context, path: String, title: String) {
    try {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", File(path))
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            setPackage(VLC_PACKAGE)
            putExtra("title", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, L.t("VLC yüklü değil. Play Store açılıyor…", "VLC is not installed. Opening Play Store…"), Toast.LENGTH_LONG).show()
        openVlcStore(context)
    } catch (e: Exception) {
        Toast.makeText(context, L.t("Dosya açılamadı", "Couldn't open the file"), Toast.LENGTH_LONG).show()
    }
}
