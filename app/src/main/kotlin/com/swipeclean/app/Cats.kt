package com.swipeclean.app

enum class Cat(val title: String, val smart: Boolean = false) {
    ALL_PHOTOS("Tüm fotoğraflar"),
    ALL_VIDEOS("Tüm videolar"),
    CAMERA("Kamera"),
    SHOTS("Ekran görüntüleri"),
    DOWNLOADS("İndirilenler"),
    WHATSAPP("WhatsApp"),
    OTHER("Diğer uygulamalar"),
    FAVS("Favoriler"),
    BIG("Büyük fotoğraflar"),
    BIGVID("Büyük videolar"),
    LONGVID("Uzun videolar (5 dk+)"),
    OLD("2 yıldan eski"),
    LOWRES("Düşük çözünürlük"),
    DUPS("Yinelenen fotoğraflar", true),
    DUPVID("Yinelenen videolar", true),
    SIMILAR("Benzer fotoğraflar", true),
    BLUR("Bulanık olabilir", true),
    BLANK("Siyah / boş", true)
}

fun isShot(m: Media): Boolean =
    m.path.contains("screenshot", true) || m.name.startsWith("Screenshot", true) || m.name.startsWith("Screen_Shot", true)

fun isWhatsApp(m: Media): Boolean = m.path.contains("whatsapp", true)

private fun top(m: Media): String = m.path.substringBefore('/').lowercase()

object Cats {
    const val BIG_PHOTO = 5L * 1024 * 1024
    const val BIG_VIDEO = 50L * 1024 * 1024
    const val LONG_VIDEO_MS = 5L * 60 * 1000
    private const val OLD_MS = 2L * 365 * 24 * 3600 * 1000

    private var memoKey = -1L
    private val memo = HashMap<Cat, List<Media>>()

    fun items(c: Cat): List<Media> {
        val key = Repo.revision.toLong() * 100000L + Insights.version
        if (key != memoKey) {
            memo.clear()
            memoKey = key
        }
        return memo.getOrPut(c) { compute(c) }
    }

    /** Bu kategorideki, henüz karar verilmemiş dosya sayısı */
    fun remaining(c: Cat): Int = Repo.remaining(items(c))

    private fun compute(c: Cat): List<Media> {
        val all = Repo.items
        return when (c) {
            Cat.ALL_PHOTOS -> all.filter { !it.isVideo }
            Cat.ALL_VIDEOS -> all.filter { it.isVideo }
            Cat.CAMERA -> all.filter { top(it) == "dcim" && !isShot(it) }
            Cat.SHOTS -> all.filter { isShot(it) }
            Cat.DOWNLOADS -> all.filter { top(it) == "download" || top(it) == "downloads" }
            Cat.WHATSAPP -> all.filter { isWhatsApp(it) }
            Cat.OTHER -> all.filter {
                !(top(it) == "dcim" && !isShot(it)) && !isShot(it) && !isWhatsApp(it) &&
                    top(it) != "download" && top(it) != "downloads"
            }
            Cat.FAVS -> Repo.favorites()
            Cat.BIG -> all.filter { !it.isVideo && it.size >= BIG_PHOTO }.sortedByDescending { it.size }
            Cat.BIGVID -> all.filter { it.isVideo && it.size >= BIG_VIDEO }.sortedByDescending { it.size }
            Cat.OLD -> {
                val limit = System.currentTimeMillis() - OLD_MS
                all.filter { it.date in 1 until limit }.sortedBy { it.date }
            }
            Cat.LOWRES -> all.filter { !it.isVideo && it.pixels > 0 && maxOf(it.w, it.h) < 800 && it.pixels < 500_000L }
            Cat.LONGVID -> all.filter { it.isVideo && it.duration >= LONG_VIDEO_MS }.sortedByDescending { it.size }
            Cat.DUPS -> alive(all, Insights.dupGroups).filter { !it[0].isVideo }.flatten()
            Cat.DUPVID -> alive(all, Insights.dupGroups).filter { it[0].isVideo }.flatten()
            Cat.SIMILAR -> alive(all, Insights.similarGroups).flatten()
            Cat.BLUR -> aliveList(all, Insights.blurry)
            Cat.BLANK -> aliveList(all, Insights.blank)
        }
    }

    /** Analiz listeleri eski kalmış olabilir (dosya silindi); sadece hâlâ var olanları göster. */
    private fun aliveList(all: List<Media>, l: List<Media>): List<Media> {
        if (l.isEmpty()) return l
        val ids = HashSet<Long>(all.size * 2)
        for (m in all) ids.add(m.id)
        return l.filter { ids.contains(it.id) }
    }

    private fun alive(all: List<Media>, groups: List<List<Media>>): List<List<Media>> {
        if (groups.isEmpty()) return groups
        val ids = HashSet<Long>(all.size * 2)
        for (m in all) ids.add(m.id)
        val out = ArrayList<List<Media>>()
        for (g in groups) {
            val kept = g.filter { ids.contains(it.id) }
            if (kept.size >= 2) out.add(kept)
        }
        return out
    }
}
