package com.swipeclean.app

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.OutputStream

/** Protokole uymayan / bozuk veri. Alan taraf bağlantıyı keser. */
class TgProtocolException(msg: String) : Exception(msg)

/** Mesaj türleri ve sabitler. NOT: protokolde "dosya sil" komutu YOKTUR; silme sadece dosyanın sahibinin telefonunda olur. */
object Tm {
    // istemci -> sunucu (istek)
    const val Q_JOIN = 1
    const val Q_RESUME = 2
    const val Q_LEAVE = 3
    const val Q_ITEMS_ADD = 4
    const val Q_ITEMS_DEL = 5
    const val Q_VOTE = 6
    const val Q_MIC = 7
    const val Q_PING = 8
    const val Q_MEDIA_REQ = 9
    const val Q_MEDIA_CANCEL = 10
    const val Q_VOICE = 11

    // sunucu -> istemci (olay)
    const val E_WELCOME = 40
    const val E_REJECT = 41
    const val E_ROOM = 42
    const val E_ROSTER = 43
    const val E_SESSION = 44
    const val E_ITEMS_ADD = 45
    const val E_ITEMS_DEL = 46
    const val E_NAV = 47
    const val E_VIEW = 48
    const val E_TALLY = 49
    const val E_PONG = 50
    const val E_KICK = 51
    const val E_END = 52
    const val E_VOICE = 53

    // medya aktarımı
    const val M_REQ = 80
    const val M_BEGIN = 81
    const val M_CHUNK = 82
    const val M_END = 83
    const val M_ERR = 84
    const val M_CANCEL = 85

    // oturum durumu
    const val S_LOBBY = 0
    const val S_ACTIVE = 1
    const val S_PAUSED = 2
    const val S_ENDED = 3

    // oy
    const val V_NONE = 0
    const val V_KEEP = 1
    const val V_DELETE = 2

    // reddetme / bitiş kodları
    const val R_FULL = 1
    const val R_VERSION = 2
    const val R_NAME = 3
    const val R_ENDED = 4
    const val R_KICKED = 5
    const val R_USED = 6
    const val R_UNKNOWN = 7
    const val R_CLOSED = 8

    // medya türü
    const val K_PREVIEW = 0
    const val K_FILE = 1

    // medya hata kodları
    const val ME_NOTFOUND = 1
    const val ME_TOO_BIG = 2
    const val ME_BUSY = 3
    const val ME_IO = 4
    const val ME_DENIED = 5
    const val ME_HASH = 6
    const val ME_CANCEL = 7
    const val ME_OFFLINE = 8

    const val VERSION = 1
    const val MAX_MEMBERS = 6
    const val MAX_ITEMS_PER_MEMBER = 200
    const val MAX_ITEMS_TOTAL = 400
    const val MAX_THUMB = 32 * 1024
    const val MAX_PREVIEW_BYTES = 4L * 1024 * 1024
    const val MAX_VIDEO_BYTES = 48L * 1024 * 1024
    const val NAME_MAX = 24
    const val ITEM_NAME_MAX = 48
    const val ROOM_NAME_MAX = 32
}

class Wr {
    private val bo = ByteArrayOutputStream()
    private val d = DataOutputStream(bo)

    fun u8(v: Int): Wr { d.writeByte(v); return this }
    fun u16(v: Int): Wr { d.writeShort(v); return this }
    fun i32(v: Int): Wr { d.writeInt(v); return this }
    fun i64(v: Long): Wr { d.writeLong(v); return this }
    fun f32(v: Float): Wr { d.writeFloat(v); return this }
    fun bool(v: Boolean): Wr { d.writeByte(if (v) 1 else 0); return this }

    fun str(s: String, max: Int): Wr {
        val cut = if (s.length > max) s.substring(0, max) else s
        val b = cut.toByteArray(Charsets.UTF_8)
        d.writeShort(b.size)
        d.write(b)
        return this
    }

    /** uzunluk (4 bayt) + veri */
    fun bytes(b: ByteArray): Wr { d.writeInt(b.size); d.write(b); return this }

    /** uzunluksuz ham veri (paketin sonunda) */
    fun raw(b: ByteArray, off: Int = 0, len: Int = b.size): Wr { d.write(b, off, len); return this }

    fun toByteArray(): ByteArray { d.flush(); return bo.toByteArray() }
}

class Rd(private val b: ByteArray, private var p: Int = 0) {
    private fun need(n: Int) {
        if (n < 0 || p + n > b.size) throw TgProtocolException("short")
    }

    fun remaining(): Int = b.size - p

    fun u8(): Int { need(1); return b[p++].toInt() and 0xFF }
    fun u16(): Int { need(2); val v = ((b[p].toInt() and 0xFF) shl 8) or (b[p + 1].toInt() and 0xFF); p += 2; return v }
    fun i32(): Int {
        need(4)
        val v = ((b[p].toInt() and 0xFF) shl 24) or ((b[p + 1].toInt() and 0xFF) shl 16) or
            ((b[p + 2].toInt() and 0xFF) shl 8) or (b[p + 3].toInt() and 0xFF)
        p += 4
        return v
    }
    fun i64(): Long { val hi = i32().toLong(); val lo = i32().toLong() and 0xFFFFFFFFL; return (hi shl 32) or lo }
    fun f32(): Float = java.lang.Float.intBitsToFloat(i32())
    fun bool(): Boolean = u8() != 0

    fun str(max: Int): String {
        val n = u16()
        if (n > max * 4) throw TgProtocolException("str")
        need(n)
        var s = String(b, p, n, Charsets.UTF_8)
        p += n
        if (s.length > max) s = s.substring(0, max)
        return s
    }

    fun bytes(max: Int): ByteArray {
        val n = i32()
        if (n < 0 || n > max) throw TgProtocolException("bytes")
        need(n)
        val out = b.copyOfRange(p, p + n)
        p += n
        return out
    }

    /** paketin geri kalanı */
    fun rest(max: Int): ByteArray {
        val n = b.size - p
        if (n > max) throw TgProtocolException("rest")
        val out = b.copyOfRange(p, b.size)
        p = b.size
        return out
    }

    fun raw(n: Int): ByteArray {
        need(n)
        val out = b.copyOfRange(p, p + n)
        p += n
        return out
    }
}

/** Açık metin paket (type + payload). */
class Msg(val type: Int, val payload: ByteArray)

data class ItemKey(val owner: Int, val id: Long)

class SharedItem(
    val key: ItemKey,
    val isVideo: Boolean,
    val name: String,
    val w: Int,
    val h: Int,
    val size: Long,
    val durMs: Long,
    val thumb: ByteArray
)

class Member(val pid: Int, val name: String, val online: Boolean, val voiceOn: Boolean, val muted: Boolean)

/** Sahibin ekranı: yakınlaştırma/kaydırma (fotoğraf) ve oynatma durumu (video). */
class ViewState(
    val key: ItemKey,
    val zoom: Float, val cx: Float, val cy: Float,
    val playing: Boolean, val posMs: Long, val stamp: Long
)

/** Mesaj gövdelerinin ortak yazma/okuma kodları (sunucu, istemci ve model aynısını kullanır). */
object TgCodec {
    private fun finite(v: Float, lo: Float, hi: Float, def: Float): Float =
        if (v.isNaN() || v.isInfinite()) def else if (v < lo) lo else if (v > hi) hi else v

    fun writeKey(w: Wr, k: ItemKey) { w.i32(k.owner); w.i64(k.id) }
    fun readKey(r: Rd): ItemKey = ItemKey(r.i32(), r.i64())

    fun writeItem(w: Wr, it: SharedItem) {
        writeKey(w, it.key)
        w.bool(it.isVideo).str(it.name, Tm.ITEM_NAME_MAX).i32(it.w).i32(it.h).i64(it.size).i64(it.durMs).bytes(it.thumb)
    }

    fun readItem(r: Rd): SharedItem {
        val key = readKey(r)
        val vid = r.bool()
        val name = r.str(Tm.ITEM_NAME_MAX)
        val w = r.i32().coerceIn(0, 200000)
        val h = r.i32().coerceIn(0, 200000)
        val size = r.i64().coerceAtLeast(0L)
        val dur = r.i64().coerceAtLeast(0L)
        val thumb = r.bytes(Tm.MAX_THUMB)
        return SharedItem(key, vid, name, w, h, size, dur, thumb)
    }

    fun encItems(items: List<SharedItem>): ByteArray {
        val w = Wr().u8(items.size)
        for (it in items) writeItem(w, it)
        return w.toByteArray()
    }

    fun decItems(r: Rd): List<SharedItem> {
        val n = r.u8()
        val out = ArrayList<SharedItem>(n)
        for (i in 0 until n) out.add(readItem(r))
        return out
    }

    fun encRoster(ms: Collection<Member>): ByteArray {
        val w = Wr().u8(ms.size)
        for (m in ms) w.i32(m.pid).str(m.name, Tm.NAME_MAX).bool(m.online).bool(m.voiceOn).bool(m.muted)
        return w.toByteArray()
    }

    fun decRoster(r: Rd): List<Member> {
        val n = r.u8()
        if (n > Tm.MAX_MEMBERS + 2) throw TgProtocolException("roster")
        val out = ArrayList<Member>(n)
        for (i in 0 until n) out.add(Member(r.i32(), r.str(Tm.NAME_MAX), r.bool(), r.bool(), r.bool()))
        return out
    }

    fun encKeys(keys: List<ItemKey>): ByteArray {
        val w = Wr().u8(keys.size)
        for (k in keys) writeKey(w, k)
        return w.toByteArray()
    }

    fun decKeys(r: Rd): List<ItemKey> {
        val n = r.u8()
        val out = ArrayList<ItemKey>(n)
        for (i in 0 until n) out.add(readKey(r))
        return out
    }

    fun encNav(key: ItemKey?, seq: Int): ByteArray {
        val w = Wr().bool(key != null)
        if (key != null) writeKey(w, key)
        return w.i32(seq).toByteArray()
    }

    fun encView(v: ViewState): ByteArray {
        val w = Wr()
        writeKey(w, v.key)
        return w.f32(v.zoom).f32(v.cx).f32(v.cy).bool(v.playing).i64(v.posMs).i64(v.stamp).toByteArray()
    }

    fun decView(r: Rd): ViewState {
        val key = readKey(r)
        val z = finite(r.f32(), 0.1f, 50f, 1f)
        val cx = finite(r.f32(), -1f, 2f, 0.5f)
        val cy = finite(r.f32(), -1f, 2f, 0.5f)
        val playing = r.bool()
        val pos = r.i64().coerceAtLeast(0L)
        val stamp = r.i64()
        return ViewState(key, z, cx, cy, playing, pos, stamp)
    }

    fun encTally(key: ItemKey, votes: Map<Int, Int>): ByteArray {
        val w = Wr()
        writeKey(w, key)
        w.u8(votes.size)
        for ((pid, v) in votes) w.i32(pid).u8(v)
        return w.toByteArray()
    }

    fun encRoom(name: String, ownerPid: Int): ByteArray = Wr().str(name, Tm.ROOM_NAME_MAX).i32(ownerPid).toByteArray()
}

/** Ham çerçeve okuma/yazma: [uzunluk:4][şifreli veri]. */
object TgIo {
    const val MAX_FRAME = 1 shl 20

    fun writeFrame(out: OutputStream, ct: ByteArray) {
        val l = ct.size
        out.write(l ushr 24)
        out.write(l ushr 16)
        out.write(l ushr 8)
        out.write(l)
        out.write(ct)
    }

    fun readFrame(inp: DataInputStream): ByteArray {
        val n = inp.readInt()
        if (n < 17 || n > MAX_FRAME) throw TgProtocolException("frame")
        val b = ByteArray(n)
        inp.readFully(b)
        return b
    }
}

/** El sıkışma (handshake) paketleri — açık metin kısmı. */
object TgHs {
    private val MAGIC = "SCW1".toByteArray(Charsets.US_ASCII)
    const val HELLO_LEN = 4 + 4 + 8 + 65 + 16
    const val REPLY_HEAD = 5

    const val ST_OK = 0
    const val ST_UNKNOWN = 1
    const val ST_EXPIRED = 2
    const val ST_BUSY = 3
    const val ST_BAD = 4

    class Hello(val slotId: Int, val roomId: ByteArray, val cPub: ByteArray, val cNonce: ByteArray)

    fun buildHello(slotId: Int, roomId: ByteArray, cPub: ByteArray, cNonce: ByteArray): ByteArray =
        Wr().raw(MAGIC).i32(slotId).raw(roomId).raw(cPub).raw(cNonce).toByteArray()

    fun parseHello(b: ByteArray): Hello? {
        if (b.size != HELLO_LEN) return null
        for (i in 0..3) if (b[i] != MAGIC[i]) return null
        val r = Rd(b, 4)
        val slot = r.i32()
        val room = r.raw(8)
        val pub = r.raw(65)
        val nonce = r.raw(16)
        return Hello(slot, room, pub, nonce)
    }

    fun replyFail(status: Int): ByteArray = Wr().raw(MAGIC).u8(status).toByteArray()

    fun replyOk(hNonce: ByteArray, tag: ByteArray): ByteArray = Wr().raw(MAGIC).u8(ST_OK).raw(hNonce).raw(tag).toByteArray()

    fun checkMagic(b: ByteArray): Boolean {
        if (b.size < 4) return false
        for (i in 0..3) if (b[i] != MAGIC[i]) return false
        return true
    }
}
