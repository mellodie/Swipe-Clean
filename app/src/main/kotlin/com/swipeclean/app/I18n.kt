package com.swipeclean.app

import java.util.Locale

/**
 * Dil desteği. Arayüz metinleri Türkçe yazılır; tr("...") bu metni İngilizce seçiliyse sözlükten çevirir.
 * Sözlükte yoksa Türkçe metin aynen gösterilir (hiçbir zaman boş ya da çökme olmaz).
 */
object I18n {
    const val SYSTEM = 0
    const val TR = 1
    const val EN = 2

    @Volatile var mode = SYSTEM
    @Volatile var systemIsTurkish = true

    val isEn: Boolean
        get() = when (mode) {
            EN -> true
            TR -> false
            else -> !systemIsTurkish
        }

    val locale: Locale
        get() = if (isEn) Locale.ENGLISH else Locale("tr", "TR")

    /** Uygulama açılırken bir kez: kayıtlı seçim + telefonun dili. */
    fun init(savedMode: Int, systemLanguage: String) {
        mode = if (savedMode == TR || savedMode == EN) savedMode else SYSTEM
        systemIsTurkish = systemLanguage.lowercase(Locale.ROOT).startsWith("tr")
    }
}

/** Türkçe metni, seçili dile çevirir. */
fun tr(s: String): String {
    if (!I18n.isEn) return s
    return EnDict.get(s) ?: s
}

/** Şablonlu metin: tr() ile çevirir, sonra %d / %s yerlerine değerleri koyar. */
fun trf(template: String, vararg args: Any?): String =
    try {
        String.format(I18n.locale, tr(template), *args)
    } catch (e: Exception) {
        // çeviri şablonu bozuksa (örn. eksik %d) çökme yerine Türkçe şablona dön
        try { String.format(Locale("tr", "TR"), template, *args) } catch (e2: Exception) { template }
    }
