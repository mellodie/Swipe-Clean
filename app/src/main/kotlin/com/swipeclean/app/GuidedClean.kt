package com.swipeclean.app

/** Bir uygulamanın önbellek boyutu (yalnızca önbellek; uygulama verisi, giriş bilgileri, ayarlar DEĞİL). */
class AppCache(val pkg: String, val label: String, val cache: Long, val system: Boolean)

/** Önbellek taramasının sonucu: kaç uygulamaya bakıldı, kaçında Android boyutu vermedi. */
class AppCacheScan(val apps: List<AppCache>, val checked: Int, val denied: Int)

/**
 * "Sırayla temizle" rehberinin durumu. Android başka uygulamanın önbelleğini bizim silmemize izin vermez;
 * bu yüzden kullanıcıyı en büyük önbellekten başlayarak her uygulamanın bilgi ekranına götürürüz.
 * Temizlenen miktar tahmin değil, ÖLÇÜLÜR: başlangıçtaki toplam eksi şimdiki toplam.
 */
class GuidedClean {
    var active = false
        private set
    var startTotal = 0L
        private set
    var opened = 0
        private set
    private val visited = LinkedHashSet<String>()

    fun start(totalNow: Long) {
        active = true
        startTotal = totalNow
        opened = 0
        visited.clear()
    }

    fun stop() {
        active = false
    }

    /** Henüz açılmamış, önbelleği olan en büyük uygulama. Kalmadıysa null. */
    fun next(apps: List<AppCache>): AppCache? {
        var best: AppCache? = null
        for (a in apps) {
            if (a.cache <= 0L || visited.contains(a.pkg)) continue
            if (best == null || a.cache > best.cache) best = a
        }
        return best
    }

    fun remaining(apps: List<AppCache>): Int = apps.count { it.cache > 0L && !visited.contains(it.pkg) }

    fun markOpened(pkg: String) {
        if (visited.add(pkg)) opened++
    }

    /** Başlangıçtan beri gerçekten azalan toplam önbellek (negatif olamaz). */
    fun freed(totalNow: Long): Long = maxOf(0L, startTotal - totalNow)
}

/** Telefon üreticilerinin kendi temizlik uygulamaları (telefonda varsa açılır). (paket adı, görünen ad) */
object OemCleaners {
    val candidates: List<Pair<String, String>> = listOf(
        Pair("com.hihonor.systemmanager", trKey("Telefon Yöneticisi")),
        Pair("com.huawei.systemmanager", trKey("Telefon Yöneticisi")),
        Pair("com.miui.cleaner", trKey("Temizleyici")),
        Pair("com.miui.securitycenter", trKey("Güvenlik")),
        Pair("com.samsung.android.lool", trKey("Cihaz bakımı")),
        Pair("com.coloros.phonemanager", trKey("Telefon Yöneticisi")),
        Pair("com.oplus.phonemanager", trKey("Telefon Yöneticisi")),
        Pair("com.iqoo.secure", trKey("iManager"))
    )
}
