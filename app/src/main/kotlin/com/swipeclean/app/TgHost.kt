package com.swipeclean.app

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Oda sahibinin telefonu = geçici sunucu. Sadece oda açıkken çalışır; [stop] ile her şey kapanır.
 * Dış sunucu yoktur. Oda sahibi dışında kimse gezinemez, durumu değiştiremez; kimse başkasının dosyasını silemez
 * (protokolde silme komutu yok).
 */
class TgHost(
    roomName: String,
    ownerName: String,
    private val events: TgEvents,
    private val media: TgMediaProvider?
) : TgApi {

    companion object {
        private const val INVITE = 0
        private const val RESUME = 1
        const val OFFLINE_GRACE_MS = 10L * 60 * 1000
        private const val MAX_PENDING = 12
        private const val MAX_PENDING_PER_IP = 3
    }

    private class Slot(val id: Int, val secret: ByteArray, val kind: Int, val pid: Int, val expiresAt: Long) {
        val used = AtomicBoolean(false)
    }

    private class Conn {
        @Volatile var pid: Int = -1
        lateinit var link: TgLink
        val bucket = TgBucket(400.0, 200.0)
        val voiceBucket = TgBucket(120.0, 60.0)
    }

    private class Route(val rid: Int, val requester: Int, val clientRid: Int, val owner: Int) {
        @Volatile var dead = false
    }

    val roomId: ByteArray = TgCrypto.random(8)
    private val key = TgCrypto.newKeyPair()
    val hostPub: ByteArray get() = key.pub.clone()

    private val closed = AtomicBoolean(false)
    private val pending = AtomicInteger(0)
    private val pendingByIp = ConcurrentHashMap<String, AtomicInteger>()
    private val slots = ConcurrentHashMap<Int, Slot>()
    private val resumeSlotOf = ConcurrentHashMap<Int, Int>()
    private val conns = ConcurrentHashMap<Int, Conn>()
    private val routes = ConcurrentHashMap<Int, Route>()
    private val localRx = ConcurrentHashMap<Int, TgMediaRx>()
    private val nextRid = AtomicInteger(1)
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "tg-host").also { it.isDaemon = true } }
    private val sched: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "tg-sched").also { it.isDaemon = true } }
    private var server: ServerSocket? = null

    @Volatile
    var port: Int = 0
        private set

    private val core = RoomCore(roomName, ownerName, { m -> broadcast(m) })
    override val model: RoomModel get() = core.model
    override val myPid: Int get() = 0
    override val isHost: Boolean get() = true

    fun isClosed(): Boolean = closed.get()

    // ---------- başlat / durdur ----------

    fun start(): Int {
        val s = ServerSocket()
        s.reuseAddress = true
        s.bind(InetSocketAddress(0))
        server = s
        port = s.localPort
        val t = Thread({ acceptLoop() }, "tg-accept")
        t.isDaemon = true
        t.start()
        sched.scheduleWithFixedDelay({ housekeeping() }, 15, 15, TimeUnit.SECONDS)
        return port
    }

    fun stop(code: Int) {
        if (!closed.compareAndSet(false, true)) return
        core.setSession(0, Tm.S_ENDED)
        for (c in conns.values) c.link.finish(Tm.E_END, byteArrayOf(code.toByte()))
        try { server?.close() } catch (e: IOException) { }
        for (rx in localRx.values) rx.error(Tm.ME_CANCEL)
        localRx.clear()
        routes.clear()
        for (s in slots.values) java.util.Arrays.fill(s.secret, 0.toByte())
        slots.clear()
        resumeSlotOf.clear()
        sched.shutdownNow()
        pool.shutdown()
        events.onClosed(code)
    }

    override fun close() = stop(Tm.R_CLOSED)

    private fun housekeeping() {
        try {
            val now = System.currentTimeMillis()
            for (pid in core.purgeOffline(now, OFFLINE_GRACE_MS)) resumeSlotOf.remove(pid)?.let { slots.remove(it) }
            for ((id, s) in slots) if (s.kind == INVITE && s.expiresAt < now) slots.remove(id)
            for ((ip, c) in pendingByIp) if (c.get() <= 0) pendingByIp.remove(ip, c)
        } catch (e: Throwable) { }
    }

    // ---------- davet ----------

    private fun newSlotId(): Int {
        while (true) {
            val id = TgCrypto.randomInt()
            if (id != 0 && !slots.containsKey(id)) return id
        }
    }

    /** Tek kullanımlık, süreli davet. Adresleri ağ katmanı verir. */
    fun createInvite(cands: List<TgCand>, ttlMs: Long): TgInvite {
        val id = newSlotId()
        val s = Slot(id, TgCrypto.random(16), INVITE, -1, System.currentTimeMillis() + ttlMs)
        slots[id] = s
        return TgInvite(roomId, id, s.secret.clone(), s.expiresAt / 1000, key.pub.clone(), cands, model.roomName)
    }

    fun revokeInvite(slotId: Int) {
        val s = slots[slotId]
        if (s != null && s.kind == INVITE) slots.remove(slotId)
    }

    // ---------- bağlantı kabul ----------

    private fun acceptLoop() {
        val srv = server ?: return
        while (!closed.get()) {
            val s: Socket = try { srv.accept() } catch (e: IOException) { break }
            val ip = (s.remoteSocketAddress as? InetSocketAddress)?.address?.hostAddress ?: "?"
            val cnt = pendingByIp.computeIfAbsent(ip) { AtomicInteger(0) }
            if (pending.get() >= MAX_PENDING || cnt.get() >= MAX_PENDING_PER_IP) {
                try { s.close() } catch (e: IOException) { }
                continue
            }
            pending.incrementAndGet()
            cnt.incrementAndGet()
            try {
                pool.execute {
                    try {
                        handshake(s)
                    } catch (e: Throwable) {
                        try { s.close() } catch (x: IOException) { }
                    } finally {
                        pending.decrementAndGet()
                        cnt.decrementAndGet()
                    }
                }
            } catch (e: Exception) {
                pending.decrementAndGet()
                cnt.decrementAndGet()
                try { s.close() } catch (x: IOException) { }
            }
        }
    }

    private fun failPlain(sock: Socket, out: OutputStream, st: Int) {
        try {
            out.write(TgHs.replyFail(st))
            out.flush()
        } catch (e: IOException) { }
        try { sock.close() } catch (e: IOException) { }
    }

    private fun handshake(sock: Socket) {
        sock.soTimeout = 4000          // ilk paket (HELLO) hızlı gelmeli: boş bağlantılarla oyalanmayalım
        sock.tcpNoDelay = true
        val inp = DataInputStream(BufferedInputStream(sock.getInputStream(), 8192))
        val rawOut = sock.getOutputStream()
        val hb = ByteArray(TgHs.HELLO_LEN)
        inp.readFully(hb)
        val hello = TgHs.parseHello(hb)
        if (hello == null) { failPlain(sock, rawOut, TgHs.ST_BAD); return }
        if (!TgCrypto.equal(hello.roomId, roomId)) { failPlain(sock, rawOut, TgHs.ST_UNKNOWN); return }
        val slot = slots[hello.slotId]
        if (slot == null) { failPlain(sock, rawOut, TgHs.ST_UNKNOWN); return }
        if (slot.expiresAt < System.currentTimeMillis()) { failPlain(sock, rawOut, TgHs.ST_EXPIRED); return }
        if (!TgCrypto.validPoint(hello.cPub)) { failPlain(sock, rawOut, TgHs.ST_BAD); return }

        val hNonce = TgCrypto.random(16)
        val keys = TgCrypto.deriveKeys(TgCrypto.ecdh(key.priv, hello.cPub), slot.secret, roomId, slot.id, hello.cNonce, hNonce)
        sock.soTimeout = 8000
        rawOut.write(TgHs.replyOk(hNonce, TgCrypto.hostTag(keys, hello.cPub, hNonce)))
        rawOut.flush()
        val chans = TgCrypto.channels(keys, roomId, true)
        val sendCh = chans.first
        val recvCh = chans.second

        // ilk şifreli mesaj: yanlış sır / bozuk veri burada TgAuthException ile sessizce düşer
        val first = recvCh.open(TgIo.readFrame(inp))
        if (first.isEmpty()) { sock.close(); return }
        val type = first[0].toInt() and 0xFF
        val r = Rd(first, 1)

        fun reject(code: Int) {
            try {
                TgIo.writeFrame(rawOut, sendCh.seal(byteArrayOf(Tm.E_REJECT.toByte(), code.toByte())))
                rawOut.flush()
            } catch (e: IOException) { }
            try { sock.close() } catch (e: IOException) { }
        }

        val conn = Conn()
        val link = TgLink(sock, inp, rawOut, sendCh, recvCh, { t, p -> onMsg(conn, t, p) }, { e -> onLinkClosed(conn, e) })
        conn.link = link

        if (slot.kind == INVITE) {
            if (type != Tm.Q_JOIN) { sock.close(); return }
            val ver = r.u8()
            val name = r.str(Tm.NAME_MAX)
            if (ver != Tm.VERSION) { reject(Tm.R_VERSION); return }
            if (closed.get() || model.state == Tm.S_ENDED) { reject(Tm.R_ENDED); return }
            if (!slot.used.compareAndSet(false, true)) { reject(Tm.R_USED); return }
            var joined = false
            synchronized(core) {
                val m = core.addMember(name)
                if (m != null) {
                    conn.pid = m.pid
                    val rs = Slot(newSlotId(), TgCrypto.random(16), RESUME, m.pid, Long.MAX_VALUE)
                    slots[rs.id] = rs
                    resumeSlotOf[m.pid] = rs.id
                    conns[m.pid] = conn
                    sock.soTimeout = 30000
                    link.start()
                    sendWelcome(link, m.pid, rs)
                    for (msg in core.snapshot()) link.send(msg.type, msg.payload)
                    joined = true
                }
            }
            if (!joined) {
                slot.used.set(false)
                reject(Tm.R_FULL)
            } else {
                slots.remove(slot.id)   // davet tek kullanımlıktı
            }
        } else {
            if (type != Tm.Q_RESUME) { sock.close(); return }
            val claim = r.i32()
            if (claim != slot.pid) { sock.close(); return }
            if (closed.get() || model.state == Tm.S_ENDED) { reject(Tm.R_ENDED); return }
            if (model.member(slot.pid) == null) { reject(Tm.R_KICKED); return }
            var old: Conn? = null
            synchronized(core) {
                conn.pid = slot.pid
                core.setOnline(slot.pid, true)
                old = conns.put(slot.pid, conn)
                sock.soTimeout = 30000
                link.start()
                sendWelcome(link, slot.pid, slot)
                for (msg in core.snapshot()) link.send(msg.type, msg.payload)
            }
            old?.link?.close()
        }
    }

    private fun sendWelcome(link: TgLink, pid: Int, rs: Slot) {
        link.send(Tm.E_WELCOME, Wr().i32(pid).i32(rs.id).raw(rs.secret).str(model.roomName, Tm.ROOM_NAME_MAX).toByteArray())
    }

    private fun onLinkClosed(conn: Conn, err: Throwable?) {
        val pid = conn.pid
        if (pid < 0) return
        if (!conns.remove(pid, conn)) return
        if (!closed.get()) {
            core.setOnline(pid, false)
            abortRoutesOf(pid)
        }
    }

    private fun broadcast(m: Msg) {
        for (c in conns.values) c.link.send(m.type, m.payload)
        events.onChanged()
    }

    // ---------- istemciden gelen mesajlar ----------

    private fun onMsg(conn: Conn, t: Int, p: ByteArray) {
        val pid = conn.pid
        try {
            if (!conn.bucket.take()) throw TgProtocolException("rate")
            val r = Rd(p)
            when (t) {
                Tm.Q_PING -> conn.link.send(Tm.E_PONG, ByteArray(0))
                Tm.Q_LEAVE -> {
                    removeParticipant(pid)
                    conn.link.close()
                }
                Tm.Q_ITEMS_ADD -> core.addItems(pid, TgCodec.decItems(r))
                Tm.Q_ITEMS_DEL -> {
                    val n = r.u8()
                    val ids = ArrayList<Long>(n)
                    for (i in 0 until n) ids.add(r.i64())
                    core.delItems(pid, ids)
                }
                Tm.Q_VOTE -> {
                    val o = r.i32()
                    val id = r.i64()
                    val v = r.u8()
                    core.vote(pid, ItemKey(o, id), v)
                }
                Tm.Q_MIC -> core.setMic(pid, r.bool(), r.bool())
                Tm.Q_VOICE -> relayVoice(conn, r)
                Tm.Q_MEDIA_REQ -> mediaReq(conn, r)
                Tm.Q_MEDIA_CANCEL -> mediaCancel(conn, r.i32())
                Tm.M_BEGIN, Tm.M_CHUNK, Tm.M_END, Tm.M_ERR -> mediaFromOwner(conn, t, r)
                else -> throw TgProtocolException("type")   // bilinmeyen/yasak komut: bağlantı kesilir
            }
        } catch (e: Exception) {
            conn.link.close(e)
        }
    }

    private fun relayVoice(conn: Conn, r: Rd) {
        if (!conn.voiceBucket.take()) return
        val pid = conn.pid
        val seq = r.u16()
        val data = r.rest(400)
        val m = model.member(pid)
        if (m == null || !m.voiceOn || m.muted) return
        val payload = Wr().i32(pid).u16(seq).raw(data).toByteArray()
        for ((p, c) in conns) if (p != pid) c.link.send(Tm.E_VOICE, payload, TgPrio.VOICE)
        events.onVoice(pid, seq, data)
    }

    // ---------- medya yönlendirme ----------

    private fun mediaReq(conn: Conn, r: Rd) {
        val clientRid = r.i32()
        val owner = r.i32()
        val id = r.i64()
        val kind = r.u8()
        if (kind != Tm.K_PREVIEW && kind != Tm.K_FILE) throw TgProtocolException("kind")
        val key = ItemKey(owner, id)
        val link = conn.link
        fun err(code: Int) {
            link.send(Tm.M_ERR, Wr().i32(clientRid).u8(code).toByteArray())
        }
        if (model.state == Tm.S_ENDED || model.item(key) == null) { err(Tm.ME_NOTFOUND); return }
        if (routes.values.count { it.requester == conn.pid } >= 3) { err(Tm.ME_BUSY); return }
        val route = Route(nextRid.getAndIncrement(), conn.pid, clientRid, owner)
        if (owner == 0) {
            val prov = media
            if (prov == null) { err(Tm.ME_NOTFOUND); return }
            routes[route.rid] = route
            pool.execute {
                try {
                    TgMediaTx.stream(
                        clientRid, prov.open(id, kind),
                        { t, p, pr -> link.send(t, p, pr) },
                        { link.awaitLow(24, 10000) },
                        { route.dead || link.isClosed() }
                    )
                } catch (e: Throwable) {
                    link.send(Tm.M_ERR, Wr().i32(clientRid).u8(Tm.ME_IO).toByteArray())
                } finally {
                    routes.remove(route.rid)
                }
            }
        } else {
            val oc = conns[owner]
            if (oc == null) { err(Tm.ME_OFFLINE); return }
            routes[route.rid] = route
            oc.link.send(Tm.M_REQ, Wr().i32(route.rid).i64(id).u8(kind).toByteArray())
        }
    }

    private fun mediaCancel(conn: Conn, clientRid: Int) {
        val rt = routes.values.firstOrNull { it.requester == conn.pid && it.clientRid == clientRid } ?: return
        rt.dead = true
        routes.remove(rt.rid)
        if (rt.owner != 0) conns[rt.owner]?.link?.send(Tm.M_CANCEL, Wr().i32(rt.rid).toByteArray())
    }

    private fun abortRoute(rt: Route, code: Int) {
        rt.dead = true
        routes.remove(rt.rid)
        if (rt.requester == 0) localRx.remove(rt.rid)?.error(code)
        else conns[rt.requester]?.link?.send(Tm.M_ERR, Wr().i32(rt.clientRid).u8(code).toByteArray())
        if (rt.owner != 0) conns[rt.owner]?.link?.send(Tm.M_CANCEL, Wr().i32(rt.rid).toByteArray())
    }

    private fun abortRoutesOf(pid: Int) {
        for (rt in routes.values.toList()) {
            if (rt.owner == 0) {
                if (rt.requester == pid) { rt.dead = true; routes.remove(rt.rid) }
                continue
            }
            if (rt.requester == pid) {
                rt.dead = true
                routes.remove(rt.rid)
                conns[rt.owner]?.link?.send(Tm.M_CANCEL, Wr().i32(rt.rid).toByteArray())
            } else if (rt.owner == pid) {
                routes.remove(rt.rid)
                rt.dead = true
                if (rt.requester == 0) localRx.remove(rt.rid)?.error(Tm.ME_OFFLINE)
                else conns[rt.requester]?.link?.send(Tm.M_ERR, Wr().i32(rt.clientRid).u8(Tm.ME_OFFLINE).toByteArray())
            }
        }
    }

    private fun mediaFromOwner(conn: Conn, t: Int, r: Rd) {
        val rid = r.i32()
        val rt = routes[rid] ?: return
        if (rt.owner != conn.pid) throw TgProtocolException("route")
        if (rt.dead) return
        val rc: Conn? = if (rt.requester == 0) null else conns[rt.requester]
        if (rt.requester != 0 && rc == null) {
            abortRoute(rt, Tm.ME_OFFLINE)
            return
        }
        when (t) {
            Tm.M_BEGIN -> {
                val size = r.i64()
                val mime = r.str(40)
                if (rc == null) {
                    val rx = localRx[rid]
                    if (rx == null || !rx.begin(size)) abortRoute(rt, Tm.ME_TOO_BIG)
                } else {
                    rc.link.send(Tm.M_BEGIN, Wr().i32(rt.clientRid).i64(size).str(mime, 40).toByteArray())
                }
            }
            Tm.M_CHUNK -> {
                val data = r.rest(32 * 1024)
                if (rc == null) {
                    localRx[rid]?.chunk(data)
                } else {
                    if (!rc.link.awaitLow(24, 10000)) { abortRoute(rt, Tm.ME_BUSY); return }
                    rc.link.send(Tm.M_CHUNK, Wr().i32(rt.clientRid).raw(data).toByteArray(), TgPrio.MEDIA)
                }
            }
            Tm.M_END -> {
                val hash = r.raw(32)
                routes.remove(rid)
                if (rc == null) localRx.remove(rid)?.end(hash)
                else rc.link.send(Tm.M_END, Wr().i32(rt.clientRid).raw(hash).toByteArray())
            }
            Tm.M_ERR -> {
                val code = r.u8()
                routes.remove(rid)
                if (rc == null) localRx.remove(rid)?.error(code)
                else rc.link.send(Tm.M_ERR, Wr().i32(rt.clientRid).u8(code).toByteArray())
            }
        }
    }

    // ---------- oda sahibinin kendi işlemleri (TgApi) ----------

    override fun shareItems(items: List<SharedItem>) { core.addItems(0, items) }
    override fun unshare(ids: List<Long>) { core.delItems(0, ids) }
    override fun vote(key: ItemKey, v: Int) { core.vote(0, key, v) }
    override fun setMic(voiceOn: Boolean, muted: Boolean) { core.setMic(0, voiceOn, muted) }

    override fun sendVoice(seq: Int, data: ByteArray) {
        val me = model.member(0)
        if (me == null || !me.voiceOn || me.muted) return
        val payload = Wr().i32(0).u16(seq).raw(data).toByteArray()
        for (c in conns.values) c.link.send(Tm.E_VOICE, payload, TgPrio.VOICE)
    }

    override fun requestMedia(key: ItemKey, kind: Int, dest: OutputStream, maxBytes: Long, cb: (Boolean, Int) -> Unit): Int {
        val rid = nextRid.getAndIncrement()
        val oc = conns[key.owner]
        if (key.owner == 0 || oc == null || model.item(key) == null) {
            try { dest.close() } catch (e: IOException) { }
            cb(false, if (key.owner == 0) Tm.ME_NOTFOUND else Tm.ME_OFFLINE)
            return rid
        }
        val rx = TgMediaRx(dest, maxBytes) { ok, code ->
            localRx.remove(rid)
            routes.remove(rid)
            cb(ok, code)
        }
        localRx[rid] = rx
        routes[rid] = Route(rid, 0, rid, key.owner)
        oc.link.send(Tm.M_REQ, Wr().i32(rid).i64(key.id).u8(kind).toByteArray())
        return rid
    }

    override fun cancelMedia(rid: Int) {
        val rt = routes.remove(rid) ?: return
        rt.dead = true
        conns[rt.owner]?.link?.send(Tm.M_CANCEL, Wr().i32(rid).toByteArray())
        localRx.remove(rid)?.error(Tm.ME_CANCEL)
    }

    fun setNav(key: ItemKey?): Boolean = core.setNav(0, key)
    fun setView(v: ViewState): Boolean = core.setView(0, v)
    fun setSession(s: Int): Boolean = core.setSession(0, s)

    private fun removeParticipant(pid: Int) {
        resumeSlotOf.remove(pid)?.let { slots.remove(it) }
        abortRoutesOf(pid)
        core.removeMember(pid)
    }

    /** Katılımcıyı atar; aynı bilgilerle geri dönemez. */
    fun kick(pid: Int) {
        if (pid == 0) return
        val c = conns[pid]
        removeParticipant(pid)
        c?.link?.finish(Tm.E_KICK, byteArrayOf(Tm.R_KICKED.toByte()))
    }

    fun onlineCount(): Int = conns.size + 1
}
