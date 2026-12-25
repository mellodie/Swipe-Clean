package com.swipeclean.app

import android.content.ContentResolver
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Size
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Bir dosya için kısa öneri etiketi. Metin, ekranda gösterilirken seçili dile göre üretilir (dil değişince eskimez). */
class Hint(val kind: Int, val n: Int = 0) {
    /** "Önerilen: sakla" türü (yeşil etiket); diğerleri uyarıdır (sarı). */
    val recommended: Boolean get() = kind == KEEP_SAME || kind == KEEP_MAYBE || kind == KEEP_BEST

    fun text(): String = when (kind) {
        KEEP_SAME -> trf("Önerilen: sakla (%d aynı kopya var)", n)
        KEEP_MAYBE -> trf("Önerilen: sakla (%d büyük olasılıkla aynı kopya var)", n)
        KEEP_BEST -> trf("Önerilen: sakla (en kaliteli, %d benzer)", n)
        DUP_EXACT -> tr("Birebir aynı kopya")
        DUP_MAYBE -> tr("Büyük olasılıkla aynı kopya")
        SIMILAR_LOWER -> tr("Benzeri var, daha düşük kalite")
        BLANK -> tr("Siyah / boş görünüyor")
        else -> tr("Bulanık olabilir")
    }

    companion object {
        const val KEEP_SAME = 1
        const val KEEP_MAYBE = 2
        const val KEEP_BEST = 3
        const val DUP_EXACT = 4
        const val DUP_MAYBE = 5
        const val SIMILAR_LOWER = 6
        const val BLANK = 7
        const val BLURRY = 8
    }
}

/** Analiz sonuçlarından çıkan öneri listeleri. Hiçbir dosya otomatik silinmez; hepsi sadece öneridir. */
object Insights {
    var version = 0
    var dupGroups: List<List<Media>> = emptyList()
    var similarGroups: List<List<Media>> = emptyList()
    var blurry: List<Media> = emptyList()
    var blank: List<Media> = emptyList()
    var hints: Map<Long, Hint> = emptyMap()
    var analysed = 0

    private class Computed(
        val dups: List<List<Media>>,
        val similar: List<List<Media>>,
        val blurry: List<Media>,
        val blank: List<Media>,
        val hints: Map<Long, Hint>,
        val analysed: Int
    )

    const val BLUR_LIMIT = 45.0
    const val SIMILAR_MAX_DIST = 8
    private const val SIMILAR_WINDOW = 40
    private const val SIMILAR_MAX_GAP_MS = 6L * 3600 * 1000

    /** Veritabanındaki analizleri okuyup listeleri yeniden kurar (arka planda), sonra [done] ana kanalda çağrılır. */
    fun rebuild(done: () -> Unit) {
        val items = Repo.items
        Thread {
            var c: Computed? = null
            try {
                c = compute(items, Repo.store.readAna(), Repo.store.readFingerprints())
            } catch (e: Throwable) { }
            val r = c
            Handler(Looper.getMainLooper()).post {
                if (r != null) {
                    dupGroups = r.dups
                    similarGroups = r.similar
                    blurry = r.blurry
                    blank = r.blank
                    hints = r.hints
                    analysed = r.analysed
                    version++
                }
                done()
            }
        }.start()
    }

    private fun compute(items: List<Media>, ana: Map<Long, Ana>, fps: Map<Long, String>): Computed {
        val byId = HashMap<Long, Media>()
        for (m in items) byId[m.id] = m
        val hints = HashMap<Long, Hint>()

        // 1) birebir aynı dosyalar
        val byFp = HashMap<String, MutableList<Media>>()
        for ((id, fp) in fps) {
            val m = byId[id] ?: continue
            byFp.getOrPut(fp) { ArrayList() }.add(m)
        }
        val dups = ArrayList<List<Media>>()
        for (g in byFp.values) {
            if (g.size < 2) continue
            val sorted = g.sortedWith(compareBy<Media> { it.date }.thenBy { it.name.length })
            dups.add(sorted)
            // küçük fotoğraflarda bütün dosya karşılaştırılır (kesin); büyük dosya ve videolarda baş/orta/son parçalar (çok güçlü ama kesin değil)
            val exact = !sorted[0].isVideo && sorted[0].size <= 32L * 1024 * 1024
            hints[sorted[0].id] = Hint(if (exact) Hint.KEEP_SAME else Hint.KEEP_MAYBE, sorted.size)
            for (i in 1 until sorted.size) hints[sorted[i].id] = Hint(if (exact) Hint.DUP_EXACT else Hint.DUP_MAYBE)
        }
        dups.sortByDescending { it[0].size * it.size }

        // 2) birbirine çok benzeyen fotoğraflar
        val cand = items.filter { !it.isVideo && !it.isGif && ana[it.id]?.ok == true && (ana[it.id]?.hash ?: 0L) != 0L }
            .sortedBy { it.date }
        val similar = ArrayList<List<Media>>()
        val idx = Algo.groupWindow(cand.size, SIMILAR_WINDOW) { i, j ->
            val a = cand[i]
            val b = cand[j]
            (a.w >= a.h) == (b.w >= b.h) &&
                Math.abs(a.date - b.date) <= SIMILAR_MAX_GAP_MS &&
                Algo.hamming(ana[a.id]!!.hash, ana[b.id]!!.hash) <= SIMILAR_MAX_DIST
        }
        for (gi in idx) {
            val g = gi.map { cand[it] }
            val sorted = g.sortedByDescending {
                Algo.quality(it.w, it.h, ana[it.id]?.sharp ?: 0.0, it.size)
            }
            similar.add(sorted)
            hints[sorted[0].id] = Hint(Hint.KEEP_BEST, sorted.size)
            for (i in 1 until sorted.size) {
                if (!hints.containsKey(sorted[i].id)) hints[sorted[i].id] = Hint(Hint.SIMILAR_LOWER)
            }
        }
        similar.sortByDescending { it.size }

        // 3) bulanık ve siyah/boş
        val blurry = ArrayList<Media>()
        val blank = ArrayList<Media>()
        var analysed = 0
        for (m in items) {
            val a = ana[m.id] ?: continue
            if (!a.ok) continue
            analysed++
            if (Algo.isBlank(a.mean, a.sd)) {
                blank.add(m)
                hints[m.id] = Hint(Hint.BLANK)
            } else if (a.sharp < BLUR_LIMIT && !isShot(m)) {
                blurry.add(m)
                if (!hints.containsKey(m.id)) hints[m.id] = Hint(Hint.BLURRY)
            }
        }
        blurry.sortBy { ana[it.id]?.sharp ?: 0.0 }
        return Computed(dups, similar, blurry, blank, hints, analysed)
    }
}

object Analyzer {
    @Volatile var running = false
    @Volatile var percent = 0
    @Volatile private var cancelled = false
    var onProgress: ((Int) -> Unit)? = null
    var onDone: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    /** Çalışan taramayı durdur. O ana kadar bulunanlar kaydedilir; sonraki başlatma kaldığı yerden devam eder. */
    fun cancel() {
        if (running) cancelled = true
    }

    /** Henüz analiz edilmemiş dosyaları arka planda tarar. Ekran donmaz; ilerleme yüzdesi bildirilir. */
    fun start() {
        if (running) return
        running = true
        cancelled = false
        percent = 0
        val items = Repo.items
        val store = Repo.store
        val cr = Repo.app.contentResolver
        Thread {
            try {
                val doneAna = store.readAna().keys
                val doneFp = store.readFingerprints().keys

                val bySize = HashMap<String, MutableList<Media>>()
                for (m in items) {
                    val key = m.size.toString() + ":" + m.isVideo + ":" + (if (m.isVideo) m.duration else 0L)
                    bySize.getOrPut(key) { ArrayList() }.add(m)
                }
                val fpTodo = ArrayList<Media>()
                for (g in bySize.values) if (g.size >= 2) for (m in g) if (m.id !in doneFp) fpTodo.add(m)
                val anaTodo = items.filter { !it.isVideo && it.id !in doneAna }

                val total = fpTodo.size + anaTodo.size
                val counter = AtomicInteger(0)
                val fpBuf = ArrayList<Pair<Long, String>>()
                val anaBuf = ArrayList<Ana>()
                val pool = Executors.newFixedThreadPool(3)

                fun tick() {
                    val c = counter.incrementAndGet()
                    if (total > 0 && (c % 25 == 0 || c == total)) {
                        val p = (c * 100L / total).toInt()
                        main.post {
                            percent = p
                            onProgress?.invoke(p)
                        }
                    }
                }

                for (m in fpTodo) {
                    pool.execute {
                        try {
                            val fp = if (cancelled) null else fingerprint(cr, m)
                            if (fp != null) {
                                var flush: List<Pair<Long, String>>? = null
                                synchronized(fpBuf) {
                                    fpBuf.add(Pair(m.id, fp))
                                    if (fpBuf.size >= 200) {
                                        flush = ArrayList(fpBuf)
                                        fpBuf.clear()
                                    }
                                }
                                flush?.let { store.putFingerprints(it) }
                            }
                        } catch (e: Throwable) { }
                        tick()
                    }
                }
                for (m in anaTodo) {
                    pool.execute {
                        try {
                            if (!cancelled) {
                                val a = analyse(cr, m)
                                var flush: List<Ana>? = null
                                synchronized(anaBuf) {
                                    anaBuf.add(a)
                                    if (anaBuf.size >= 200) {
                                        flush = ArrayList(anaBuf)
                                        anaBuf.clear()
                                    }
                                }
                                flush?.let { store.putAna(it) }
                            }
                        } catch (e: Throwable) { }
                        tick()
                    }
                }
                pool.shutdown()
                pool.awaitTermination(6, TimeUnit.HOURS)
                synchronized(fpBuf) { if (fpBuf.isNotEmpty()) store.putFingerprints(ArrayList(fpBuf)) }
                synchronized(anaBuf) { if (anaBuf.isNotEmpty()) store.putAna(ArrayList(anaBuf)) }
            } catch (e: Throwable) {
            }
            main.post {
                Insights.rebuild {
                    running = false
                    percent = 100
                    onProgress?.invoke(100)
                    onDone?.invoke()
                }
            }
        }.start()
    }

    private class Gray(val px: IntArray, val w: Int, val h: Int)

    private fun toGray(src: Bitmap, maxSide: Int): Gray {
        var b = src
        if (b.config == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false)
        val sc = minOf(1f, maxSide.toFloat() / maxOf(b.width, b.height))
        val tw = maxOf(1, (b.width * sc).toInt())
        val th = maxOf(1, (b.height * sc).toInt())
        val scaled = if (tw == b.width && th == b.height) b else Bitmap.createScaledBitmap(b, tw, th, true)
        val px = IntArray(tw * th)
        scaled.getPixels(px, 0, tw, 0, 0, tw, th)
        val g = IntArray(tw * th)
        for (i in px.indices) {
            val p = px[i]
            g[i] = (((p shr 16) and 255) * 299 + ((p shr 8) and 255) * 587 + (p and 255) * 114) / 1000
        }
        return Gray(g, tw, th)
    }

    private fun analyse(cr: ContentResolver, m: Media): Ana {
        return try {
            val bmp = cr.loadThumbnail(m.uri, Size(160, 160), null)
            val g = toGray(bmp, 128)
            val ms = Algo.meanStd(g.px)
            Ana(m.id, Algo.dHash(g.px, g.w, g.h), Algo.sharpness(g.px, g.w, g.h), ms[0], ms[1], true)
        } catch (e: Throwable) {
            Ana(m.id, 0L, 0.0, 0.0, 0.0, false)
        }
    }

    /** Dosya içeriğinden parmak izi: aynı izi taşıyan dosyalar birebir aynıdır (büyük videolarda baş/orta/son parçalar). */
    private fun fingerprint(cr: ContentResolver, m: Media): String? {
        val md = MessageDigest.getInstance("SHA-1")
        md.update((m.size.toString() + ":" + m.isVideo + ":" + m.duration).toByteArray())
        val pfd = cr.openFileDescriptor(m.uri, "r") ?: return null
        pfd.use {
            val ch = FileInputStream(it.fileDescriptor).channel
            val total = ch.size()
            val buf = ByteBuffer.allocate(64 * 1024)
            fun feed(from: Long, len: Long) {
                var pos = from
                var left = len
                while (left > 0) {
                    buf.clear()
                    if (left < buf.capacity()) buf.limit(left.toInt())
                    val n = ch.read(buf, pos)
                    if (n <= 0) break
                    md.update(buf.array(), 0, n)
                    pos += n
                    left -= n
                }
            }
            val mb = 1024L * 1024L
            if (!m.isVideo && total <= 32L * mb) {
                feed(0, total)
            } else {
                feed(0, mb)
                feed(maxOf(0L, total / 2 - mb / 2), mb)
                feed(maxOf(0L, total - mb), mb)
            }
        }
        return md.digest().joinToString("") { b -> "%02x".format(b) }
    }
}
