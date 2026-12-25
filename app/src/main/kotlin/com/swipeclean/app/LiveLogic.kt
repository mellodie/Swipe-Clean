package com.swipeclean.app

/** Rastgele erişimli bayt kaynağı: Android'de dosya, testlerde bellek. */
interface ByteSrc {
    val length: Long

    /** [pos] konumundan en çok [len] bayt okur; okunan sayıyı döndürür (0 ya da eksi: bitti / okunamadı). */
    fun read(pos: Long, buf: ByteArray, off: Int, len: Int): Int
}

class MemSrc(private val b: ByteArray) : ByteSrc {
    override val length: Long get() = b.size.toLong()

    override fun read(pos: Long, buf: ByteArray, off: Int, len: Int): Int {
        if (pos < 0L || pos >= b.size) return 0
        val n = minOf(len.toLong(), b.size - pos).toInt()
        System.arraycopy(b, pos.toInt(), buf, off, n)
        return n
    }
}

/** Bir fotoğraf dosyasının İÇİNE gömülü videonun yeri: dosyanın [offset] baytından sonuna kadar. */
class LiveSpan(val offset: Long, val length: Long, val how: String)

/**
 * Canlı / Hareketli fotoğraf (tek dosyalı) tanıma. Desteklenen düzenler:
 *  - Google "Motion Photo" (XMP: Container:Item, Semantic="MotionPhoto", Item:Length)
 *  - Eski Google "MicroVideo" (XMP: GCamera:MicroVideoOffset, dosya sonundan uzaklık)
 *  - Samsung / Honor / Huawei / Xiaomi gibi, JPEG'in arkasına MP4 ekleyen üreticiler (XMP olmasa da
 *    dosyada "ftyp" kutusu aranarak bulunur)
 * Her aday, başında gerçekten bir MP4 "ftyp" kutusu olup olmadığına bakılarak doğrulanır.
 */
object LiveLogic {
    private const val HEAD = 262144
    private const val CHUNK = 524288
    private const val MAX_SCAN = 96L * 1024L * 1024L

    fun find(src: ByteSrc): LiveSpan? {
        val len = src.length
        if (len < 4096L) return null
        val head = ByteArray(minOf(len, HEAD.toLong()).toInt())
        if (readFully(src, 0L, head, head.size) < 3) return null
        // yalnızca JPEG: HEIC gibi dosyaların kendi "ftyp" kutusu başta durur, karışmasın
        if (head[0] != 0xFF.toByte() || head[1] != 0xD8.toByte() || head[2] != 0xFF.toByte()) return null

        val xmp = String(head, Charsets.ISO_8859_1)
        for (cand in xmpCandidates(xmp, len)) {
            if (cand in 2048L until len - 16L && isFtypAt(src, cand)) return LiveSpan(cand, len - cand, "xmp")
        }
        if (len > MAX_SCAN) return null
        val at = scanFtyp(src, 2048L)
        return if (at > 0L) LiveSpan(at, len - at, "scan") else null
    }

    /** XMP metninde "video şu baytta başlar" diyen adayları sırayla döndürür. */
    internal fun xmpCandidates(xmp: String, fileLen: Long): List<Long> {
        val out = ArrayList<Long>()
        // Eski biçim: dosya SONUNDAN bu kadar bayt geride video başlar
        val micro = Regex("MicroVideoOffset\\s*=\\s*\"(\\d{1,12})\"|<GCamera:MicroVideoOffset>\\s*(\\d{1,12})\\s*<").find(xmp)
        if (micro != null) {
            val v = (micro.groupValues[1].ifEmpty { micro.groupValues[2] }).toLongOrNull()
            if (v != null && v > 0L) out.add(fileLen - v)
        }
        // Yeni biçim: Container:Item öğeleri; "MotionPhoto" ya da video/mp4 olanın uzunluğu, dosya sonundan geriye sayılır
        for (item in Regex("<Container:Item\\b[^>]*>").findAll(xmp)) {
            val t = item.value
            val isVideo = t.contains("Item:Semantic=\"MotionPhoto\"") || t.contains("Item:Mime=\"video/mp4\"")
            if (!isVideo) continue
            val l = Regex("Item:Length\\s*=\\s*\"(\\d{1,12})\"").find(t)?.groupValues?.get(1)?.toLongOrNull() ?: continue
            if (l > 0L) out.add(fileLen - l)
        }
        return out
    }

    /** [pos] konumunda MP4'ün ilk kutusu ("ftyp") var mı? */
    internal fun isFtypAt(src: ByteSrc, pos: Long): Boolean {
        val b = ByteArray(24)
        val n = readFully(src, pos, b, b.size)
        if (n < 16) return false
        return ftypPlausible(b, 0, n)
    }

    /** b[at..] bir MP4 "ftyp" kutusu başlığına benziyor mu (boyut 16..128, marka yazdırılabilir, sonraki kutu adı yazdırılabilir). */
    internal fun ftypPlausible(b: ByteArray, at: Int, avail: Int): Boolean {
        if (avail - at < 16) return false
        if (b[at + 4] != 'f'.code.toByte() || b[at + 5] != 't'.code.toByte() || b[at + 6] != 'y'.code.toByte() || b[at + 7] != 'p'.code.toByte()) return false
        val size = ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
            ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)
        if (size < 16 || size > 128) return false
        for (i in 8 until 12) if (!printable(b[at + i])) return false
        // sonraki kutunun adı (varsa) da yazdırılabilir olmalı
        val nx = at + size
        if (nx + 8 <= avail) for (i in 4 until 8) if (!printable(b[nx + i])) return false
        return true
    }

    private fun printable(x: Byte): Boolean {
        val c = x.toInt() and 0xFF
        return c in 0x20..0x7E
    }

    /** [from] konumundan sonra ilk geçerli "ftyp" kutusunun başlangıcını döndürür; yoksa -1. */
    internal fun scanFtyp(src: ByteSrc, from: Long): Long {
        val len = src.length
        val buf = ByteArray(CHUNK + 160)
        var pos = from
        while (pos < len - 16L) {
            val n = readFully(src, pos, buf, minOf((CHUNK + 160).toLong(), len - pos).toInt())
            if (n < 16) return -1L
            // son 160 bayt bir sonraki turda yeniden okunur (kutu parça sınırında kalmasın)
            val limit = if (pos + n >= len) n - 8 else n - 160
            var i = 4
            while (i < limit) {
                if (buf[i] == 'f'.code.toByte() && buf[i + 1] == 't'.code.toByte() && buf[i + 2] == 'y'.code.toByte() && buf[i + 3] == 'p'.code.toByte()) {
                    if (ftypPlausible(buf, i - 4, n)) return pos + i - 4
                }
                i++
            }
            if (pos + n >= len) return -1L
            pos += maxOf(1, limit - 4)
        }
        return -1L
    }

    private fun readFully(src: ByteSrc, pos: Long, buf: ByteArray, want: Int): Int {
        var got = 0
        while (got < want) {
            val r = src.read(pos + got, buf, got, want - got)
            if (r <= 0) break
            got += r
        }
        return got
    }
}

/** iPhone usulü "Canlı Fotoğraf": aynı klasörde aynı adlı kısa bir .MOV ile fotoğraf. */
class PairIn(val path: String, val name: String, val mime: String, val isVideo: Boolean, val duration: Long)

object LivePairs {
    private const val MAX_MS = 6000L

    private fun base(name: String): String = name.substringBeforeLast('.', name).lowercase()

    private fun isStill(p: PairIn): Boolean =
        !p.isVideo && (p.mime == "image/heic" || p.mime == "image/heif" || p.mime == "image/jpeg")

    private fun isShortMov(p: PairIn): Boolean =
        p.isVideo && (p.mime == "video/quicktime" || p.name.lowercase().endsWith(".mov")) && p.duration in 1L..MAX_MS

    /**
     * Eşleşen (fotoğraf sırası, video sırası) çiftlerini döndürür.
     * Yanlış silmeyi önlemek için sıkı: aynı klasör, aynı ad, kısa QuickTime video; adaylardan biri birden fazlaysa eşleştirme yapılmaz.
     */
    fun match(items: List<PairIn>): List<Pair<Int, Int>> {
        val stills = HashMap<String, MutableList<Int>>()
        val movs = HashMap<String, MutableList<Int>>()
        val anyVideo = HashMap<String, Int>()
        for ((i, p) in items.withIndex()) {
            val k = p.path.lowercase() + "\u0000" + base(p.name)
            if (isStill(p)) stills.getOrPut(k) { ArrayList() }.add(i)
            else if (p.isVideo) {
                anyVideo[k] = (anyVideo[k] ?: 0) + 1
                if (isShortMov(p)) movs.getOrPut(k) { ArrayList() }.add(i)
            }
        }
        val out = ArrayList<Pair<Int, Int>>()
        for ((k, s) in stills) {
            val v = movs[k] ?: continue
            if (s.size == 1 && v.size == 1 && anyVideo[k] == 1) out.add(Pair(s[0], v[0]))
        }
        return out
    }
}
