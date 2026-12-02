package com.example.iptv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

data class Lang(val code: String, val native: String, val rtl: Boolean = false)

/** Listede önce "Sistem" ve English gelir; sonra diğer diller. */
val SUPPORTED_LANGS = listOf(
    Lang("en", "English"),
    Lang("tr", "Türkçe"),
    Lang("zh", "中文"),
    Lang("hi", "हिन्दी"),
    Lang("es", "Español"),
    Lang("fr", "Français"),
    Lang("ar", "العربية", rtl = true),
    Lang("bn", "বাংলা"),
    Lang("pt", "Português"),
    Lang("ru", "Русский"),
    Lang("ur", "اردو", rtl = true),
    Lang("id", "Bahasa Indonesia"),
    Lang("de", "Deutsch"),
    Lang("ja", "日本語"),
    Lang("ko", "한국어"),
    Lang("it", "Italiano"),
    Lang("vi", "Tiếng Việt")
)

/**
 * Çeviri yardımcısı. Türkçe ve İngilizce metinler çağrıda verilir; diğer diller Translations.kt tablosundan
 * İngilizce metin anahtarıyla bulunur. Değişkenler {0}, {1} ile yazılır.
 */
object L {
    /** "system" ya da bir dil kodu (ör. "es") */
    var pref by mutableStateOf("system")

    fun code(): String {
        if (pref != "system") return pref
        val sys = Locale.getDefault().language.lowercase()
        val c = if (sys == "in") "id" else sys
        return if (SUPPORTED_LANGS.any { it.code == c }) c else "en"
    }

    fun isRtl(): Boolean = SUPPORTED_LANGS.firstOrNull { it.code == code() }?.rtl == true

    fun t(tr: String, en: String, vararg args: Any?): String {
        val c = code()
        val s = when (c) {
            "tr" -> tr
            "en" -> en
            else -> Translations.get(c, en) ?: en
        }
        if (args.isEmpty()) return s
        var r = s
        args.forEachIndexed { i, a -> r = r.replace("{" + i + "}", a.toString()) }
        return r
    }
}
