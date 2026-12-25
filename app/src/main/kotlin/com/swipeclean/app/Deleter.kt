package com.swipeclean.app

import android.app.Activity
import android.content.ContentValues
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore

/** Bir silme / çöpe taşıma / geri yükleme işleminin gerçek (kanıtlanmış) sonucu. */
class DelResult(
    val op: Op,
    val total: Int,
    /** Sorguyla doğrulanmış başarı */
    val done: Int,
    /** İşlemden önce zaten yoktu (liste eskimişti); listeden çıkarıldı */
    val gone: Int,
    /** done'ın içinden: çöpe taşındı ama bu uygulamanın çöp listesinde görünmüyor */
    val hidden: Int,
    /** done'ın içinden: Android onayı yetmedi, "Tüm dosyalar" izniyle doğrudan yapıldı */
    val direct: Int,
    /** Android "tamam" dedi ama dosya hâlâ galeride */
    val stillThere: Int,
    /** Dosya çöp kutusunda kaldı (kalıcı silinmedi / çöpten çıkmadı) */
    val stillTrashed: Int,
    /** Doğrulanamadı (erişim kısıtlı ya da sorgu hata verdi). Listeden ÇIKARILMADI */
    val unsure: Int,
    /** Kullanıcı onay penceresini reddetti ya da istek hazırlanamadı: dokunulmadı */
    val untouched: Int,
    val bytes: Long,
    val freeBefore: Long,
    val freeAfter: Long,
    val cancelled: Boolean,
    val error: String?,
    /** Bütün galeriyi görebiliyor muyduk? */
    val full: Boolean,
    /** "Tüm dosyalara erişim" izni var mıydı? */
    val manager: Boolean,
    /** Android'in verdiği "tamam" sayısı */
    val answers: Int,
    /** Bunlardan kaçı onay penceresi görünmeden (0,35 sn'den kısa) geldi */
    val quick: Int
) {
    val failed: Int get() = stillThere + stillTrashed
    val problems: Int get() = stillThere + stillTrashed + unsure
}

/**
 * Silme hattı. Yalnızca Android'in resmi MediaStore onay penceresiyle çalışır:
 * dosyalar 200'erli gruplar halinde sistem onayına gönderilir; kullanıcı onaylamazsa hiçbir şey silinmez.
 *
 * Güvenlik kuralı: bir dosya, ancak sorguyla GERÇEKTEN gittiği görülünce "başarılı" sayılır ve listeden çıkarılır.
 * Emin olunamayan dosya listede kalır ve kullanıcıya açıkça söylenir (bkz. DelLogic.kt).
 */
class Deleter(
    private val act: Activity,
    private val onChunk: (Op, List<Media>) -> Unit,
    private val onFinish: (DelResult) -> Unit
) {
    companion object {
        const val REQ = 77
        private const val CHUNK = 200
        private const val QUICK_MS = 350L
        private val ID_ONLY = arrayOf(MediaStore.MediaColumns._ID)
    }

    private val main = Handler(Looper.getMainLooper())
    private var op = Op.TRASH
    private var chunks: List<List<Media>> = emptyList()
    private var idx = 0
    private var total = 0
    private var done = 0
    private var gone = 0
    private var hidden = 0
    private var direct = 0
    private var stillThere = 0
    private var stillTrashed = 0
    private var unsure = 0
    private var untouched = 0
    private var bytes = 0L
    private var freeBefore = 0L
    private var cancelled = false
    private var error: String? = null
    private var full = false
    private var answers = 0
    private var quick = 0
    private var launchedAt = 0L
    private var finishing = false

    var busy = false
        private set

    /** Gerçek dünyaya açılan kapı: sorgu, doğrudan işlem, bekleme. */
    private val env = object : DelEnv<Media> {
        override fun probe(item: Media): DelSeen = probeOne(item)
        override fun full(): Boolean = Access.fullMedia(act)
        override fun canDirect(): Boolean = Access.manager()
        override fun direct(op: Op, item: Media): Boolean = directOne(op, item)
        override fun pause(ms: Long) {
            try {
                Thread.sleep(ms)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    fun start(op: Op, items: List<Media>) {
        if (busy || items.isEmpty()) return
        // Canlı Fotoğraf çiftleri listede tek parça görünür ama iki dosyadır: ikisi birlikte işlenir
        val flat = items.flatMap { it.parts() }
        this.op = op
        total = flat.size
        chunks = emptyList()
        idx = 0
        done = 0
        gone = 0
        hidden = 0
        direct = 0
        stillThere = 0
        stillTrashed = 0
        unsure = 0
        untouched = 0
        bytes = 0L
        cancelled = false
        error = null
        answers = 0
        quick = 0
        finishing = false
        freeBefore = freeBytes()
        busy = true
        val snapshot = ArrayList(flat)
        // önce dosyalara bak: liste eskimiş olabilir (dosya galeriden elle silinmiş vb.)
        Thread {
            try {
                val pre = DelJudge.before(op, snapshot, env)
                val f = env.full()
                main.post {
                    full = f
                    gone = pre.gone.size
                    if (pre.gone.isNotEmpty()) onChunk(op, pre.gone)
                    if (pre.go.isEmpty()) {
                        finish()
                    } else {
                        chunks = pre.go.chunked(CHUNK)
                        idx = 0
                        next()
                    }
                }
            } catch (e: Exception) {
                main.post {
                    error = trf("Dosyalar kontrol edilemedi: %s", (e.message ?: e.javaClass.simpleName))
                    untouched += snapshot.size
                    finish()
                }
            }
        }.start()
    }

    private fun next() {
        if (idx >= chunks.size) {
            finish()
            return
        }
        try {
            val uris = chunks[idx].map { it.uri }
            val cr = act.contentResolver
            val pi = when (op) {
                Op.TRASH -> MediaStore.createTrashRequest(cr, uris, true)
                Op.RESTORE -> MediaStore.createTrashRequest(cr, uris, false)
                Op.DELETE -> MediaStore.createDeleteRequest(cr, uris)
            }
            launchedAt = SystemClock.elapsedRealtime()
            act.startIntentSenderForResult(pi.intentSender, REQ, null, 0, 0, 0)
        } catch (e: Exception) {
            error = friendly(e)
            untouched += chunks.drop(idx).sumOf { it.size }
            finish()
        }
    }

    /** Activity.onActivityResult içinden çağır. true: sonuç bu hatta aitti. */
    fun onResult(req: Int, resultCode: Int): Boolean {
        if (req != REQ || !busy) return false
        if (finishing) return true
        val list = chunks.getOrNull(idx)
        if (list == null) {
            finish()
            return true
        }
        if (resultCode != Activity.RESULT_OK) {
            // kullanıcı Android'in onay penceresinde "izin verme"yi seçti: hiçbir şey olmadı
            cancelled = true
            untouched += chunks.drop(idx).sumOf { it.size }
            finish()
            return true
        }
        answers++
        if (SystemClock.elapsedRealtime() - launchedAt < QUICK_MS) quick++
        Thread {
            try {
                val post = DelJudge.after(op, list, env)
                main.post {
                    absorb(post)
                    idx++
                    next()
                }
            } catch (e: Exception) {
                // kontrol çöktüyse başarı varsayma: "emin değilim" de, dosyalar listede kalsın
                main.post {
                    unsure += list.size
                    error = trf("Sonuç kontrol edilemedi: %s", (e.message ?: e.javaClass.simpleName))
                    idx++
                    next()
                }
            }
        }.start()
        return true
    }

    private fun absorb(p: DelPost<Media>) {
        done += p.done.size
        for (m in p.done) bytes += m.size
        hidden += p.hidden.size
        direct += p.direct.size
        stillThere += p.stillThere.size
        stillTrashed += p.stillTrashed.size
        unsure += p.unsure.size
        // yalnızca KANITLANMIŞ olanlar listeden ve kayıtlardan çıkar
        if (p.done.isNotEmpty()) onChunk(op, p.done)
    }

    // ---------- gerçek sorgular ----------

    /** Dosyanın MediaStore'daki durumu: normal sorgu → çöpteki sorgu → yok. Hata = UNKNOWN (asla "silindi" değil). */
    private fun probeOne(m: Media): DelSeen {
        val cr = act.contentResolver
        try {
            val c = cr.query(m.uri, ID_ONLY, null, null, null) ?: return DelSeen.UNKNOWN
            if (c.use { it.count > 0 }) return DelSeen.PRESENT
        } catch (e: Exception) {
            return DelSeen.UNKNOWN
        }
        try {
            val b = Bundle()
            b.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            val c = cr.query(m.uri, ID_ONLY, b, null) ?: return DelSeen.UNKNOWN
            return if (c.use { it.count > 0 }) DelSeen.TRASHED else DelSeen.ABSENT
        } catch (e: Exception) {
            return DelSeen.UNKNOWN
        }
    }

    /**
     * Android onayı işe yaramadıysa (ve "Tüm dosyalara erişim" izni varsa) aynı işi doğrudan dener.
     * Kullanıcı bu dosyalar için uygulamada ve/veya Android'de zaten onay vermiştir; sonuç yine sorguyla doğrulanır.
     */
    private fun directOne(op: Op, m: Media): Boolean = try {
        val cr = act.contentResolver
        val b = Bundle()
        b.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        when (op) {
            Op.TRASH -> {
                val v = ContentValues()
                v.put(MediaStore.MediaColumns.IS_TRASHED, 1)
                cr.update(m.uri, v, b) > 0
            }
            Op.RESTORE -> {
                val v = ContentValues()
                v.put(MediaStore.MediaColumns.IS_TRASHED, 0)
                cr.update(m.uri, v, b) > 0
            }
            Op.DELETE -> cr.delete(m.uri, b) > 0
        }
    } catch (e: Exception) {
        false
    }

    // ---------- bitiş ----------

    private fun finish() {
        if (finishing) return
        finishing = true
        if (op == Op.DELETE && done > 0) {
            // boş alan artışını dosya sisteminin güncellenmesi için biraz bekleyip ölç
            main.postDelayed({ deliver(freeBytes()) }, 900)
        } else {
            deliver(-1L)
        }
    }

    private fun deliver(after: Long) {
        busy = false
        onFinish(
            DelResult(
                op, total, done, gone, hidden, direct, stillThere, stillTrashed, unsure, untouched,
                bytes, freeBefore, after, cancelled, error, full, Access.manager(), answers, quick
            )
        )
    }

    private fun friendly(e: Exception): String = when (e) {
        is SecurityException ->
            tr("Android bu dosyalara dokunma iznini vermedi. Ayarlar > Uygulamalar > Swipe Clean > İzinler bölümünde Fotoğraf ve video iznini kontrol et.")
        is IllegalArgumentException ->
            tr("Bazı dosyalar artık galeride bulunmuyor olabilir. Ana ekrana dönüp listeyi yenile.")
        else -> trf("Silme isteği hazırlanamadı: %s", (e.message ?: e.javaClass.simpleName))
    }
}
