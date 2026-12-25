package com.swipeclean.app

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.Executors

/** Canlı fotoğrafın videosu: [uri] içindeki [offset] .. [offset]+[length] aralığı; [length] < 0 ise dosyanın tamamı. */
class LiveSource(val uri: Uri, val offset: Long, val length: Long)

/** [LiveLogic] için Android dosya kanalı. */
private class ChannelSrc(private val ch: FileChannel) : ByteSrc {
    override val length: Long = ch.size()

    override fun read(pos: Long, buf: ByteArray, off: Int, len: Int): Int =
        try { ch.read(ByteBuffer.wrap(buf, off, len), pos) } catch (e: Exception) { -1 }
}

/** Canlı / Hareketli fotoğraf tanıma (arka planda) ve iPhone çiftlerini listede birleştirme. */
object LiveBridge {
    private val pool = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val none = Any()
    private val cache = HashMap<Long, Any>()

    /** [cb] ana iş parçacığında çağrılır: video varsa kaynağı, yoksa null. Sonuç oturum boyunca saklanır. */
    fun detect(ctx: Context, m: Media, cb: (LiveSource?) -> Unit) {
        if (m.isVideo) {
            cb(null)
            return
        }
        val comp = m.companion
        if (comp != null) {
            cb(LiveSource(comp.uri, 0L, -1L))
            return
        }
        val hit = cache[m.id]
        if (hit != null) {
            cb(hit as? LiveSource)
            return
        }
        if (m.mime != "image/jpeg") {
            cb(null)
            return
        }
        val app = ctx.applicationContext
        pool.execute {
            var res: LiveSource? = null
            try {
                val pfd = app.contentResolver.openFileDescriptor(m.uri, "r")
                if (pfd != null) {
                    ParcelFileDescriptor.AutoCloseInputStream(pfd).use { ins ->
                        val span = LiveLogic.find(ChannelSrc(ins.channel))
                        if (span != null) res = LiveSource(m.uri, span.offset, span.length)
                    }
                }
            } catch (e: Exception) {
                // okunamadı: canlı değil say
            }
            val r = res
            main.post {
                cache[m.id] = r ?: none
                cb(r)
            }
        }
    }

    /** Oynatılamayan bir canlı video bulunduysa bir daha denenmesin. */
    fun markBroken(m: Media) {
        cache[m.id] = none
    }

    /** Listeyi okurken: iPhone usulü (fotoğraf + kısa .MOV) çiftleri tek öğe yapar. Kapalıysa listeye dokunmaz. */
    fun pair(list: List<Media>): List<Media> {
        if (!Prefs.livePairs) return list
        val ins = list.map { PairIn(it.path, it.name, it.mime, it.isVideo, it.duration) }
        val matches = LivePairs.match(ins)
        if (matches.isEmpty()) return list
        val drop = HashSet<Int>()
        val merged = HashMap<Int, Media>()
        for ((i, v) in matches) {
            val img = list[i]
            val vid = list[v]
            merged[i] = img.copy(size = img.size + vid.size, companion = vid)
            drop.add(v)
        }
        val out = ArrayList<Media>(list.size - drop.size)
        for ((i, m) in list.withIndex()) {
            if (i in drop) continue
            out.add(merged[i] ?: m)
        }
        return out
    }
}
