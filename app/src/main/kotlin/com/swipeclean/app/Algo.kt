package com.swipeclean.app

/**
 * Görüntü analizi için saf (Android'siz) algoritmalar.
 * Girdi: 0..255 parlaklık değerleri (gri tonlu), satır satır dizilmiş w x h dizi.
 */
object Algo {

    /** 64 bitlik "fark özeti" (dHash): benzer fotoğrafların özeti birbirine yakın çıkar. */
    fun dHash(gray: IntArray, w: Int, h: Int): Long {
        if (w < 9 || h < 8 || gray.size < w * h) return 0L
        val sw = 9
        val sh = 8
        val small = DoubleArray(sw * sh)
        for (y in 0 until sh) {
            val y0 = y * h / sh
            val y1 = maxOf(y0 + 1, (y + 1) * h / sh)
            for (x in 0 until sw) {
                val x0 = x * w / sw
                val x1 = maxOf(x0 + 1, (x + 1) * w / sw)
                var s = 0.0
                var n = 0
                for (yy in y0 until y1) {
                    for (xx in x0 until x1) {
                        s += gray[yy * w + xx]
                        n++
                    }
                }
                small[y * sw + x] = s / n
            }
        }
        var hash = 0L
        var bit = 0
        for (y in 0 until sh) {
            for (x in 0 until 8) {
                if (small[y * sw + x] < small[y * sw + x + 1]) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    fun hamming(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** Netlik: Laplace filtresi çıktısının varyansı. Düşük değer = bulanık. */
    fun sharpness(gray: IntArray, w: Int, h: Int): Double {
        if (w < 3 || h < 3 || gray.size < w * h) return 0.0
        var sum = 0.0
        var sum2 = 0.0
        var n = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val l = 4 * gray[i] - gray[i - 1] - gray[i + 1] - gray[i - w] - gray[i + w]
                sum += l
                sum2 += l.toDouble() * l
                n++
            }
        }
        val mean = sum / n
        return sum2 / n - mean * mean
    }

    /** [ortalama parlaklık, standart sapma] */
    fun meanStd(gray: IntArray): DoubleArray {
        if (gray.isEmpty()) return doubleArrayOf(0.0, 0.0)
        var s = 0.0
        for (v in gray) s += v
        val mean = s / gray.size
        var q = 0.0
        for (v in gray) q += (v - mean) * (v - mean)
        return doubleArrayOf(mean, Math.sqrt(q / gray.size))
    }

    /** Tamamen siyah ya da tamamen beyaz/boş kare mi? */
    fun isBlank(mean: Double, sd: Double): Boolean = (mean < 14.0 && sd < 7.0) || (mean > 242.0 && sd < 7.0)

    /** Aynı anda en yüksek kalite puanı: çözünürlük ve netlik. */
    fun quality(w: Int, h: Int, sharp: Double, size: Long): Double {
        val px = w.toDouble() * h.toDouble()
        val s = minOf(maxOf(sharp, 0.0), 2000.0)
        return px * (1.0 + s / 500.0) + size / 1000.0
    }

    /**
     * Sıralı listede, birbirine en fazla [window] adım uzaktaki öğeleri [similar] doğruysa aynı gruba koyar.
     * Sadece 2 ve daha fazla öğeli grupları döndürür (öğe numaralarıyla).
     */
    fun groupWindow(n: Int, window: Int, similar: (Int, Int) -> Boolean): List<List<Int>> {
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) {
                parent[r] = parent[parent[r]]
                r = parent[r]
            }
            return r
        }
        for (i in 0 until n) {
            val end = minOf(n - 1, i + window)
            for (j in i + 1..end) {
                if (similar(i, j)) {
                    val a = find(i)
                    val b = find(j)
                    if (a != b) parent[a] = b
                }
            }
        }
        val groups = LinkedHashMap<Int, MutableList<Int>>()
        for (i in 0 until n) groups.getOrPut(find(i)) { ArrayList() }.add(i)
        return groups.values.filter { it.size >= 2 }
    }
}
