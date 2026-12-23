package com.swipeclean.app

import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Gönderim öncelikleri: ses > kontrol > medya parçaları. */
object TgPrio {
    const val VOICE = 0
    const val CTRL = 1
    const val MEDIA = 2
}

/** Basit hız sınırı (jeton kovası). Bir katılımcı sunucuyu mesaj yağmuruna tutamasın diye. */
class TgBucket(private val capacity: Double, private val perSec: Double) {
    private var tokens = capacity
    private var last = System.nanoTime()

    @Synchronized
    fun take(): Boolean {
        val now = System.nanoTime()
        tokens = minOf(capacity, tokens + (now - last) / 1e9 * perSec)
        last = now
        if (tokens >= 1.0) {
            tokens -= 1.0
            return true
        }
        return false
    }
}

/** Arayüz katmanına haber veren geri çağırımlar (her iş parçacığından çağrılabilir). */
interface TgEvents {
    fun onChanged()
    fun onVoice(pid: Int, seq: Int, data: ByteArray)
    fun onClosed(code: Int)
}

/** Sunucu da istemci de arayüze aynı yüzeyi sunar. */
interface TgApi {
    val model: RoomModel
    val myPid: Int
    val isHost: Boolean
    fun shareItems(items: List<SharedItem>)
    fun unshare(ids: List<Long>)
    fun vote(key: ItemKey, v: Int)
    fun setMic(voiceOn: Boolean, muted: Boolean)
    fun sendVoice(seq: Int, data: ByteArray)

    /** @return istek numarası (iptal için) */
    fun requestMedia(key: ItemKey, kind: Int, dest: OutputStream, maxBytes: Long, cb: (Boolean, Int) -> Unit): Int
    fun cancelMedia(rid: Int)
    fun close()
}

class TgMediaSource(val size: Long, val mime: String, val stream: InputStream)
class TgMediaOpen(val src: TgMediaSource?, val err: Int)

/** Sahibin telefonunda, paylaşmayı seçtiği dosyayı açar. Paylaşılmamış dosya için asla veri vermemelidir. */
interface TgMediaProvider {
    fun open(id: Long, kind: Int): TgMediaOpen
}

/** Tek bir şifreli bağlantı: okuyucu + yazıcı iş parçacığı, öncelikli gönderim kuyruğu. */
class TgLink(
    private val sock: Socket,
    private val inp: DataInputStream,
    rawOut: OutputStream,
    private val sendCh: TgChannel,
    private val recvCh: TgChannel,
    private val onMsg: (Int, ByteArray) -> Unit,
    private val onClose: (Throwable?) -> Unit
) {
    private class Out(val prio: Int, val seq: Long, val plain: ByteArray, val last: Boolean) : Comparable<Out> {
        override fun compareTo(other: Out): Int =
            if (prio != other.prio) prio.compareTo(other.prio) else seq.compareTo(other.seq)
    }

    private val out = BufferedOutputStream(rawOut, 16384)
    private val q = PriorityBlockingQueue<Out>()
    private val seq = AtomicLong()
    private val low = AtomicInteger()
    private val closed = AtomicBoolean(false)

    @Volatile
    var lastRecv: Long = System.currentTimeMillis()

    fun isClosed(): Boolean = closed.get()

    fun start() {
        val rt = Thread({ readLoop() }, "tg-read")
        rt.isDaemon = true
        rt.start()
        val wt = Thread({ writeLoop() }, "tg-write")
        wt.isDaemon = true
        wt.start()
    }

    /** @return false: bağlantı kapalı ya da (ses için) kuyruk dolu olduğundan atıldı */
    fun send(type: Int, payload: ByteArray, prio: Int = TgPrio.CTRL): Boolean {
        if (closed.get()) return false
        if (prio == TgPrio.VOICE && q.size > 150) return false
        val plain = ByteArray(payload.size + 1)
        plain[0] = type.toByte()
        System.arraycopy(payload, 0, plain, 1, payload.size)
        if (plain.size + 16 > TgIo.MAX_FRAME) return false
        if (prio == TgPrio.MEDIA) low.incrementAndGet()
        q.put(Out(prio, seq.incrementAndGet(), plain, false))
        return true
    }

    /** Medya parçası kuyruğu [max]'tan azalana dek bekler (geri basınç). */
    fun awaitLow(max: Int, timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (low.get() > max) {
            if (closed.get() || System.currentTimeMillis() > end) return false
            try { Thread.sleep(4) } catch (e: InterruptedException) { return false }
        }
        return !closed.get()
    }

    /** Bekleyen her şeyi atar, son mesajı gönderir ve bağlantıyı kapatır. */
    fun finish(type: Int, payload: ByteArray) {
        if (closed.get()) return
        q.clear()
        low.set(0)
        val plain = ByteArray(payload.size + 1)
        plain[0] = type.toByte()
        System.arraycopy(payload, 0, plain, 1, payload.size)
        q.put(Out(TgPrio.VOICE, seq.incrementAndGet(), plain, true))
        val t = Thread({
            try { Thread.sleep(2500) } catch (e: InterruptedException) { }
            close(null)
        }, "tg-finish")
        t.isDaemon = true
        t.start()
    }

    fun close(err: Throwable? = null) {
        if (!closed.compareAndSet(false, true)) return
        try { sock.close() } catch (e: IOException) { }
        q.clear()
        low.set(0)
        q.put(Out(TgPrio.VOICE, 0L, ByteArray(0), true))
        try { onClose(err) } catch (e: Throwable) { }
    }

    private fun readLoop() {
        var err: Throwable? = null
        try {
            while (!closed.get()) {
                val ct = TgIo.readFrame(inp)
                val plain = recvCh.open(ct)
                lastRecv = System.currentTimeMillis()
                if (plain.isEmpty()) throw TgProtocolException("empty")
                onMsg(plain[0].toInt() and 0xFF, plain.copyOfRange(1, plain.size))
            }
        } catch (e: Throwable) {
            err = e
        }
        close(err)
    }

    private fun writeLoop() {
        try {
            while (!closed.get()) {
                val o = q.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                if (o.plain.isEmpty()) break
                val ct = sendCh.seal(o.plain)
                TgIo.writeFrame(out, ct)
                if (o.prio == TgPrio.MEDIA) low.decrementAndGet()
                if (q.isEmpty() || o.last) out.flush()
                if (o.last) {
                    close(null)
                    return
                }
            }
        } catch (e: Throwable) {
            close(e)
        }
    }
}

/** Medya gönderen taraf (dosyanın sahibi). Engellidir; ayrı iş parçacığında çalıştırın. */
object TgMediaTx {
    const val CHUNK = 16 * 1024

    fun stream(
        rid: Int,
        open: TgMediaOpen,
        send: (Int, ByteArray, Int) -> Boolean,
        room: () -> Boolean,
        cancelled: () -> Boolean
    ) {
        val src = open.src
        if (src == null) {
            send(Tm.M_ERR, Wr().i32(rid).u8(if (open.err == 0) Tm.ME_NOTFOUND else open.err).toByteArray(), TgPrio.CTRL)
            return
        }
        try {
            src.stream.use { ins ->
                send(Tm.M_BEGIN, Wr().i32(rid).i64(src.size).str(src.mime, 40).toByteArray(), TgPrio.CTRL)
                val md = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(CHUNK)
                var total = 0L
                while (true) {
                    if (cancelled()) return
                    val n = ins.read(buf)
                    if (n < 0) break
                    if (n == 0) continue
                    total += n
                    if (total > src.size) throw IOException("size")
                    md.update(buf, 0, n)
                    if (!room()) {
                        send(Tm.M_ERR, Wr().i32(rid).u8(Tm.ME_BUSY).toByteArray(), TgPrio.CTRL)
                        return
                    }
                    if (!send(Tm.M_CHUNK, Wr().i32(rid).raw(buf, 0, n).toByteArray(), TgPrio.MEDIA)) return
                }
                if (total != src.size) throw IOException("size")
                send(Tm.M_END, Wr().i32(rid).raw(md.digest()).toByteArray(), TgPrio.CTRL)
            }
        } catch (e: Exception) {
            send(Tm.M_ERR, Wr().i32(rid).u8(Tm.ME_IO).toByteArray(), TgPrio.CTRL)
        }
    }
}

/** Medya alan taraf: parçaları [dest]'e yazar, boyutu ve SHA-256 özetini doğrular. */
class TgMediaRx(private val dest: OutputStream, private val maxBytes: Long, private val cb: (Boolean, Int) -> Unit) {
    private var size = -1L
    private var got = 0L
    private val md = MessageDigest.getInstance("SHA-256")
    private var done = false

    @Synchronized
    fun begin(size: Long): Boolean {
        if (done) return false
        if (size < 0 || size > maxBytes) {
            fail(Tm.ME_TOO_BIG)
            return false
        }
        this.size = size
        return true
    }

    @Synchronized
    fun chunk(b: ByteArray) {
        if (done) return
        if (size < 0) { fail(Tm.ME_IO); return }
        got += b.size
        if (got > size) { fail(Tm.ME_IO); return }
        try {
            dest.write(b)
            md.update(b)
        } catch (e: IOException) {
            fail(Tm.ME_IO)
        }
    }

    @Synchronized
    fun end(hash: ByteArray) {
        if (done) return
        if (got != size) { fail(Tm.ME_IO); return }
        if (!MessageDigest.isEqual(md.digest(), hash)) { fail(Tm.ME_HASH); return }
        try {
            dest.flush()
            dest.close()
        } catch (e: IOException) {
            fail(Tm.ME_IO)
            return
        }
        done = true
        cb(true, 0)
    }

    @Synchronized
    fun error(code: Int) = fail(code)

    private fun fail(code: Int) {
        if (done) return
        done = true
        try { dest.close() } catch (e: IOException) { }
        cb(false, code)
    }
}
