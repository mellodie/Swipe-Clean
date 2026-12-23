package com.swipeclean.app

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

object TgState {
    const val IDLE = 0
    const val CONNECTING = 1
    const val JOINED = 2
    const val RECONNECTING = 3
    const val FAILED = 4
    const val ENDED = 5
    const val KICKED = 6
}

/** Bir adrese bağlanma denemesinin gerçek sonucu (ekranda gösterilir). */
class TgAttempt(val label: String, val ok: Boolean, val reason: String, val hostStatus: Int = -1)

/** Odaya katılan telefon. Davetteki adreslerin hepsini paralel dener; koparsa kendiliğinden geri bağlanır. */
class TgClient(
    private val invite: TgInvite,
    private val myName: String,
    private val events: TgEvents,
    private val media: TgMediaProvider?,
    private val connectTimeoutMs: Int = 5000
) : TgApi {

    override val model = RoomModel()
    @Volatile private var pidV = -1
    override val myPid: Int get() = pidV
    override val isHost: Boolean get() = false

    @Volatile var state: Int = TgState.IDLE
        private set
    @Volatile var failMessage: String = ""
        private set
    @Volatile var lastCand: TgCand? = null
        private set
    val attempts = CopyOnWriteArrayList<TgAttempt>()

    private val stopped = AtomicBoolean(false)
    @Volatile private var fatal = false
    @Volatile private var link: TgLink? = null
    private val rxMap = ConcurrentHashMap<Int, TgMediaRx>()
    private val nextRid = AtomicInteger(1)
    private val serving = ConcurrentHashMap<Int, AtomicBoolean>()
    private val mySharedIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "tg-client").also { it.isDaemon = true } }
    private val sched = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "tg-ping").also { it.isDaemon = true } }

    private class Est(
        val sock: Socket, val inp: DataInputStream, val out: OutputStream,
        val send: TgChannel, val recv: TgChannel, val cand: TgCand
    ) {
        fun close() { try { sock.close() } catch (e: IOException) { } }
    }

    private class Res(val est: Est?, val attempt: TgAttempt)

    private fun setState(s: Int, msg: String = "") {
        state = s
        if (msg.isNotEmpty()) failMessage = msg
        events.onChanged()
    }

    fun start() {
        val t = Thread({ runMain() }, "tg-main")
        t.isDaemon = true
        t.start()
        sched.scheduleWithFixedDelay({ keepalive() }, 8, 8, TimeUnit.SECONDS)
    }

    private fun keepalive() {
        val l = link ?: return
        if (state != TgState.JOINED) return
        if (System.currentTimeMillis() - l.lastRecv > 25000) {
            l.close(IOException("quiet"))
            return
        }
        l.send(Tm.Q_PING, ByteArray(0))
    }

    // ---------- bağlanma ----------

    private fun runMain() {
        var resume: Pair<Int, ByteArray>? = null
        var giveUpAt = 0L
        var backoff = 1000L
        setState(TgState.CONNECTING)
        if (invite.expired()) {
            setState(TgState.FAILED, "Davetin süresi dolmuş. Oda sahibinden yeni davet iste.")
            events.onClosed(Tm.R_UNKNOWN)
            return
        }
        while (!stopped.get()) {
            val slotId = resume?.first ?: invite.slotId
            val secret = resume?.second ?: invite.secret
            val est = connectAny(slotId, secret)
            if (stopped.get()) {
                est?.close()
                return
            }
            var got: Pair<Int, ByteArray>? = null
            var latch: CountDownLatch? = null
            if (est != null) {
                val l = CountDownLatch(1)
                got = establish(est, resume, l)
                if (fatal) return
                if (got != null) latch = l
            }
            if (got == null) {
                val permanent = attempts.any { it.hostStatus == TgHs.ST_UNKNOWN || it.hostStatus == TgHs.ST_EXPIRED }
                if (resume == null || permanent || System.currentTimeMillis() > giveUpAt) {
                    val msg = if (resume != null) "Bağlantı koptu ve oda bulunamadı. Oda kapanmış olabilir." else summarize()
                    setState(TgState.FAILED, msg)
                    events.onClosed(Tm.R_UNKNOWN)
                    return
                }
                var waited = 0L
                while (waited < backoff && !stopped.get()) {
                    try { Thread.sleep(100) } catch (e: InterruptedException) { return }
                    waited += 100
                }
                backoff = minOf(backoff * 2, 15000L)
                continue
            }
            resume = got
            backoff = 1000L
            latch!!.await()
            link = null
            for (rx in rxMap.values) rx.error(Tm.ME_OFFLINE)
            rxMap.clear()
            for (f in serving.values) f.set(true)
            if (stopped.get() || state == TgState.ENDED || state == TgState.KICKED) return
            setState(TgState.RECONNECTING)
            giveUpAt = System.currentTimeMillis() + 5 * 60 * 1000L
        }
    }

    private fun orderedCands(): List<TgCand> {
        val last = lastCand
        if (last == null) return invite.cands
        val same = invite.cands.filter { it.port == last.port && it.addr.contentEquals(last.addr) }
        return same + invite.cands.filter { !(it.port == last.port && it.addr.contentEquals(last.addr)) }
    }

    private fun connectAny(slotId: Int, secret: ByteArray): Est? {
        attempts.clear()
        val cands = orderedCands()
        if (cands.isEmpty()) {
            attempts.add(TgAttempt("-", false, "Davette bağlanılacak adres yok. Adresi elle girmeyi dene."))
            return null
        }
        val winner = AtomicReference<Est?>(null)
        val done = CountDownLatch(cands.size)
        for ((i, c) in cands.withIndex()) {
            val t = Thread({
                try {
                    if (i > 0) Thread.sleep(250L * i)
                    if (winner.get() == null && !stopped.get()) {
                        val res = tryOne(c, slotId, secret)
                        val e = res.est
                        if (e != null) {
                            if (!winner.compareAndSet(null, e)) {
                                e.close()
                            } else {
                                attempts.add(res.attempt)
                            }
                        } else {
                            attempts.add(res.attempt)
                        }
                    }
                } catch (e: InterruptedException) {
                } finally {
                    done.countDown()
                }
            }, "tg-conn-$i")
            t.isDaemon = true
            t.start()
        }
        val deadline = System.currentTimeMillis() + connectTimeoutMs + 8000L + 250L * cands.size
        while (winner.get() == null && done.count > 0L && System.currentTimeMillis() < deadline && !stopped.get()) {
            try { Thread.sleep(25) } catch (e: InterruptedException) { break }
        }
        return winner.get()
    }

    private fun tryOne(c: TgCand, slotId: Int, secret: ByteArray): Res {
        val label = c.label()
        val s = Socket()
        try {
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(InetAddress.getByAddress(c.addr), c.port), connectTimeoutMs)
            s.soTimeout = 8000
            val inp = DataInputStream(BufferedInputStream(s.getInputStream(), 16384))
            val out = s.getOutputStream()
            val kp = TgCrypto.newKeyPair()
            val cNonce = TgCrypto.random(16)
            out.write(TgHs.buildHello(slotId, invite.roomId, kp.pub, cNonce))
            out.flush()
            val head = ByteArray(TgHs.REPLY_HEAD)
            inp.readFully(head)
            if (!TgHs.checkMagic(head)) throw TgProtocolException("magic")
            val st = head[4].toInt() and 0xFF
            if (st != TgHs.ST_OK) {
                s.close()
                return Res(null, TgAttempt(label, false, hostStatusText(st), st))
            }
            val hNonce = ByteArray(16)
            inp.readFully(hNonce)
            val tag = ByteArray(16)
            inp.readFully(tag)
            val shared = TgCrypto.ecdh(kp.priv, invite.hostPub)
            val keys = TgCrypto.deriveKeys(shared, secret, invite.roomId, slotId, cNonce, hNonce)
            if (!TgCrypto.equal(TgCrypto.hostTag(keys, kp.pub, hNonce), tag)) {
                s.close()
                return Res(null, TgAttempt(label, false, "Kimlik doğrulanamadı: bu adres bu odanın sahibi değil ya da davet kodu bozuk."))
            }
            val ch = TgCrypto.channels(keys, invite.roomId, false)
            return Res(Est(s, inp, out, ch.first, ch.second, c), TgAttempt(label, true, "bağlandı"))
        } catch (e: Exception) {
            try { s.close() } catch (x: IOException) { }
            return Res(null, TgAttempt(label, false, describe(e)))
        }
    }

    private fun hostStatusText(st: Int): String = when (st) {
        TgHs.ST_UNKNOWN -> "Oda bulunamadı ya da davet geçersiz (oda kapanmış olabilir)."
        TgHs.ST_EXPIRED -> "Davetin süresi dolmuş."
        TgHs.ST_BUSY -> "Sunucu şu an meşgul, biraz sonra tekrar dene."
        else -> "Sunucu isteği kabul etmedi."
    }

    private fun describe(e: Exception): String = when (e) {
        is SocketTimeoutException ->
            if (e.message?.contains("connect", true) == true) "Zaman aşımı: adres yanıt vermedi (ağ farklı olabilir ya da güvenlik duvarı engelliyor)."
            else "Zaman aşımı: sunucu yanıt vermedi."
        is ConnectException ->
            when {
                e.message?.contains("refused", true) == true -> "Bağlantı reddedildi: bu adreste oda yok ya da kapı kapalı."
                e.message?.contains("unreachable", true) == true -> "Ağa ulaşılamıyor (bu ağdan bu adrese yol yok)."
                else -> "Bağlanılamadı."
            }
        is NoRouteToHostException -> "Bu adrese yol yok."
        is UnknownHostException -> "Adres çözülemedi."
        is EOFException -> "Sunucu bağlantıyı kapattı (davet kullanılmış, süresi dolmuş ya da kod yanlış olabilir)."
        is SocketException -> "Bağlantı kesildi."
        is TgAuthException, is TgProtocolException -> "Güvenli bağlantı kurulamadı."
        else -> "Bağlantı hatası."
    }

    private fun summarize(): String {
        val sb = StringBuilder("Odaya bağlanılamadı.")
        for (a in attempts) sb.append("\n• ").append(a.label).append(" — ").append(a.reason)
        val allTimeout = attempts.isNotEmpty() && attempts.all { it.reason.startsWith("Zaman aşımı") || it.reason.startsWith("Ağa ulaşılamıyor") || it.reason.startsWith("Bu adrese yol yok") }
        if (allTimeout) {
            sb.append("\n\nTelefonlar aynı Wi-Fi'de değilse, oda sahibinin telefonuna internetten ulaşılması gerekir (IPv6 açık olmalı ya da modemde port yönlendirme/UPnP çalışmalı). Operatör (CGNAT) veya güvenlik duvarı bunu engelleyebilir; bu durumda bağlantı kurulamaz.")
        }
        return sb.toString()
    }

    private fun establish(est: Est, resume: Pair<Int, ByteArray>?, latch: CountDownLatch): Pair<Int, ByteArray>? {
        try {
            val first = if (resume == null) Wr().u8(Tm.Q_JOIN).u8(Tm.VERSION).str(myName, Tm.NAME_MAX).toByteArray()
            else Wr().u8(Tm.Q_RESUME).i32(pidV).toByteArray()
            TgIo.writeFrame(est.out, est.send.seal(first))
            est.out.flush()
            val reply = est.recv.open(TgIo.readFrame(est.inp))
            if (reply.isEmpty()) throw TgProtocolException("empty")
            val rr = Rd(reply, 1)
            val t = reply[0].toInt() and 0xFF
            if (t == Tm.E_REJECT) {
                val code = rr.u8()
                est.close()
                fatal = true
                stopped.set(true)
                when (code) {
                    Tm.R_KICKED -> setState(TgState.KICKED, "Oda sahibi seni odadan çıkardı.")
                    Tm.R_ENDED, Tm.R_CLOSED -> setState(TgState.ENDED, "Oda kapandı.")
                    Tm.R_FULL -> setState(TgState.FAILED, "Oda dolu (en fazla " + Tm.MAX_MEMBERS + " kişi).")
                    Tm.R_USED -> setState(TgState.FAILED, "Bu davet zaten kullanılmış. Oda sahibinden yeni davet iste.")
                    Tm.R_VERSION -> setState(TgState.FAILED, "Uygulama sürümleri uyumsuz. İki telefonda da en son sürümü kur.")
                    else -> setState(TgState.FAILED, "Oda isteği reddetti.")
                }
                events.onClosed(code)
                return null
            }
            if (t != Tm.E_WELCOME) throw TgProtocolException("welcome")
            val pid = rr.i32()
            val rsId = rr.i32()
            val rsSecret = rr.raw(16)
            rr.str(Tm.ROOM_NAME_MAX)
            if (pid < 1) throw TgProtocolException("pid")
            pidV = pid
            model.clear()
            val l = TgLink(est.sock, est.inp, est.out, est.send, est.recv, { ty, p -> onMsg(ty, p) }, { latch.countDown() })
            est.sock.soTimeout = 30000
            link = l
            lastCand = est.cand
            l.start()
            setState(TgState.JOINED)
            return Pair(rsId, rsSecret)
        } catch (e: Exception) {
            est.close()
            attempts.add(TgAttempt(est.cand.label(), false, describe(e)))
            return null
        }
    }

    // ---------- sunucudan gelen mesajlar ----------

    private fun onMsg(t: Int, p: ByteArray) {
        try {
            val r = Rd(p)
            when (t) {
                Tm.E_ROOM, Tm.E_ROSTER, Tm.E_SESSION, Tm.E_ITEMS_ADD, Tm.E_ITEMS_DEL, Tm.E_NAV, Tm.E_VIEW, Tm.E_TALLY -> {
                    model.apply(t, p)
                    events.onChanged()
                }
                Tm.E_PONG -> { }
                Tm.E_KICK -> {
                    fatal = true
                    stopped.set(true)
                    setState(TgState.KICKED, "Oda sahibi seni odadan çıkardı.")
                    events.onClosed(Tm.R_KICKED)
                    link?.close()
                }
                Tm.E_END -> {
                    val code = if (r.remaining() > 0) r.u8() else Tm.R_CLOSED
                    fatal = true
                    stopped.set(true)
                    setState(TgState.ENDED, "Oda sahibi odayı kapattı.")
                    events.onClosed(code)
                    link?.close()
                }
                Tm.E_VOICE -> {
                    val pid = r.i32()
                    val seq = r.u16()
                    events.onVoice(pid, seq, r.rest(400))
                }
                Tm.M_REQ -> serve(r.i32(), r.i64(), r.u8())
                Tm.M_CANCEL -> serving[r.i32()]?.set(true)
                Tm.M_BEGIN -> {
                    val rid = r.i32()
                    val size = r.i64()
                    r.str(40)
                    val rx = rxMap[rid]
                    if (rx != null && !rx.begin(size)) {
                        rxMap.remove(rid)
                        link?.send(Tm.Q_MEDIA_CANCEL, Wr().i32(rid).toByteArray())
                    }
                }
                Tm.M_CHUNK -> {
                    val rid = r.i32()
                    rxMap[rid]?.chunk(r.rest(32 * 1024))
                }
                Tm.M_END -> {
                    val rid = r.i32()
                    rxMap.remove(rid)?.end(r.raw(32))
                }
                Tm.M_ERR -> {
                    val rid = r.i32()
                    rxMap.remove(rid)?.error(r.u8())
                }
                else -> throw TgProtocolException("type")
            }
        } catch (e: Exception) {
            link?.close(e)
        }
    }

    /** Sunucu, paylaştığım bir dosyayı istiyor. SADECE açıkça paylaştığım dosyalar verilir. */
    private fun serve(rid: Int, id: Long, kind: Int) {
        val l = link ?: return
        fun err(code: Int) { l.send(Tm.M_ERR, Wr().i32(rid).u8(code).toByteArray()) }
        val prov = media
        if (prov == null || !mySharedIds.contains(id) || (kind != Tm.K_PREVIEW && kind != Tm.K_FILE)) {
            err(Tm.ME_DENIED)
            return
        }
        if (serving.size >= 2) { err(Tm.ME_BUSY); return }
        val flag = AtomicBoolean(false)
        serving[rid] = flag
        pool.execute {
            try {
                TgMediaTx.stream(
                    rid, prov.open(id, kind),
                    { t, p, pr -> l.send(t, p, pr) },
                    { l.awaitLow(24, 10000) },
                    { flag.get() || l.isClosed() }
                )
            } catch (e: Throwable) {
                l.send(Tm.M_ERR, Wr().i32(rid).u8(Tm.ME_IO).toByteArray())
            } finally {
                serving.remove(rid)
            }
        }
    }

    // ---------- arayüzün kullandığı işlemler (TgApi) ----------

    override fun shareItems(items: List<SharedItem>) {
        val l = link ?: return
        val me = pidV
        val list = items.map { SharedItem(ItemKey(me, it.key.id), it.isVideo, it.name, it.w, it.h, it.size, it.durMs, it.thumb) }
        for (it in list) mySharedIds.add(it.key.id)
        var i = 0
        while (i < list.size) {
            l.send(Tm.Q_ITEMS_ADD, TgCodec.encItems(list.subList(i, minOf(list.size, i + 8))))
            i += 8
        }
    }

    override fun unshare(ids: List<Long>) {
        for (id in ids) mySharedIds.remove(id)
        val l = link ?: return
        var i = 0
        while (i < ids.size) {
            val part = ids.subList(i, minOf(ids.size, i + 100))
            val w = Wr().u8(part.size)
            for (id in part) w.i64(id)
            l.send(Tm.Q_ITEMS_DEL, w.toByteArray())
            i += 100
        }
    }

    override fun vote(key: ItemKey, v: Int) {
        link?.send(Tm.Q_VOTE, Wr().i32(key.owner).i64(key.id).u8(v).toByteArray())
    }

    override fun setMic(voiceOn: Boolean, muted: Boolean) {
        link?.send(Tm.Q_MIC, Wr().bool(voiceOn).bool(muted).toByteArray())
    }

    override fun sendVoice(seq: Int, data: ByteArray) {
        link?.send(Tm.Q_VOICE, Wr().u16(seq).raw(data).toByteArray(), TgPrio.VOICE)
    }

    override fun requestMedia(key: ItemKey, kind: Int, dest: OutputStream, maxBytes: Long, cb: (Boolean, Int) -> Unit): Int {
        val l = link
        if (l == null || state != TgState.JOINED) {
            try { dest.close() } catch (e: IOException) { }
            cb(false, Tm.ME_OFFLINE)
            return -1
        }
        val rid = nextRid.getAndIncrement()
        rxMap[rid] = TgMediaRx(dest, maxBytes) { ok, code ->
            rxMap.remove(rid)
            cb(ok, code)
        }
        l.send(Tm.Q_MEDIA_REQ, Wr().i32(rid).i32(key.owner).i64(key.id).u8(kind).toByteArray())
        return rid
    }

    override fun cancelMedia(rid: Int) {
        rxMap.remove(rid)?.error(Tm.ME_CANCEL)
        link?.send(Tm.Q_MEDIA_CANCEL, Wr().i32(rid).toByteArray())
    }

    /** Odadan ayrıl. */
    override fun close() {
        if (!stopped.compareAndSet(false, true)) return
        val l = link
        if (l != null && state == TgState.JOINED) l.finish(Tm.Q_LEAVE, ByteArray(0)) else l?.close()
        if (state != TgState.KICKED && state != TgState.FAILED) state = TgState.ENDED
        sched.shutdownNow()
        pool.shutdown()
        events.onChanged()
        events.onClosed(Tm.R_CLOSED)
    }
}
