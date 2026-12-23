package com.swipeclean.app

import java.net.InetAddress
import java.util.Base64

/** Bağlanılabilecek bir adres adayı (sunucu telefonun adreslerinden biri). */
class TgCand(val kind: Int, val addr: ByteArray, val port: Int) {
    companion object {
        const val LAN4 = 0
        const val GLOBAL6 = 1
        const val UPNP4 = 2
        const val GLOBAL4 = 3
        const val MANUAL = 4
    }

    fun host(): String = InetAddress.getByAddress(addr).hostAddress ?: ""

    /** Ekranda gösterilen kısa ad. */
    fun label(): String {
        val h = host()
        val hp = if (addr.size == 16) "[$h]:$port" else "$h:$port"
        val k = when (kind) {
            LAN4 -> "Aynı ağ"
            GLOBAL6 -> "IPv6"
            UPNP4 -> "İnternet (UPnP)"
            GLOBAL4 -> "IPv4"
            else -> "Elle girilen"
        }
        return "$k  $hp"
    }
}

/** Davet: oda kimliği + tek kullanımlık sır + sunucunun açık anahtarı + adresler. Süresi dolar. */
class TgInvite(
    val roomId: ByteArray,
    val slotId: Int,
    val secret: ByteArray,
    val expiresAtSec: Long,
    val hostPub: ByteArray,
    val cands: List<TgCand>,
    val roomName: String
) {
    fun expired(nowMs: Long = System.currentTimeMillis()): Boolean = expiresAtSec * 1000L < nowMs

    fun withCand(c: TgCand): TgInvite = TgInvite(roomId, slotId, secret, expiresAtSec, hostPub, listOf(c) + cands, roomName)
}

object TgInviteCodec {
    const val SCHEME = "swipeclean://join/"
    private const val VER = 1

    fun encode(inv: TgInvite): String {
        val w = Wr().u8(VER).raw(inv.roomId).i32(inv.slotId).raw(inv.secret).i32(inv.expiresAtSec.toInt()).raw(inv.hostPub)
        val nm = inv.roomName.toByteArray(Charsets.UTF_8).let { if (it.size > 40) it.copyOf(40) else it }
        w.u8(nm.size).raw(nm)
        val cands = inv.cands.take(8)
        w.u8(cands.size)
        for (c in cands) w.u8(c.kind).u8(c.addr.size).raw(c.addr).u16(c.port)
        val body = w.toByteArray()
        val check = TgCrypto.sha256(body).copyOf(2)
        return SCHEME + Base64.getUrlEncoder().withoutPadding().encodeToString(body + check)
    }

    private fun isB64(c: Char): Boolean = (c in 'A'..'Z') || (c in 'a'..'z') || (c in '0'..'9') || c == '-' || c == '_'

    /** Mesajdan, yapıştırılan metinden veya bağlantıdan davet kodunu bulur. Hatalıysa null. */
    fun decode(text: String): TgInvite? {
        try {
            val t = text.trim()
            var start = t.lastIndexOf("join/")
            var token: String
            if (start >= 0) {
                start += 5
                var e = start
                while (e < t.length && isB64(t[e])) e++
                token = t.substring(start, e)
            } else {
                // satır sonlarıyla bölünmüş olabilir: tüm boşlukları at, en uzun base64 parçasını al
                val sb = StringBuilder()
                for (ch in t) if (!ch.isWhitespace()) sb.append(ch)
                var best = ""
                var cur = StringBuilder()
                for (ch in sb) {
                    if (isB64(ch)) cur.append(ch)
                    else {
                        if (cur.length > best.length) best = cur.toString()
                        cur = StringBuilder()
                    }
                }
                if (cur.length > best.length) best = cur.toString()
                token = best
            }
            if (token.length < 100 || token.length > 700) return null
            val all = Base64.getUrlDecoder().decode(token)
            if (all.size < 2 + 1 + 8 + 4 + 16 + 4 + 65 + 1 + 1) return null
            val body = all.copyOfRange(0, all.size - 2)
            val chk = all.copyOfRange(all.size - 2, all.size)
            if (!TgCrypto.equal(TgCrypto.sha256(body).copyOf(2), chk)) return null
            val r = Rd(body)
            if (r.u8() != VER) return null
            val room = r.raw(8)
            val slot = r.i32()
            val secret = r.raw(16)
            val exp = r.i32().toLong() and 0xFFFFFFFFL
            val pub = r.raw(65)
            if (!TgCrypto.validPoint(pub)) return null
            val nl = r.u8()
            if (nl > 40) return null
            val name = String(r.raw(nl), Charsets.UTF_8)
            val n = r.u8()
            if (n > 8) return null
            val cands = ArrayList<TgCand>()
            for (i in 0 until n) {
                val kind = r.u8()
                val len = r.u8()
                if (len != 4 && len != 16) return null
                val addr = r.raw(len)
                val port = r.u16()
                if (port < 1) return null
                cands.add(TgCand(kind, addr, port))
            }
            if (r.remaining() != 0) return null
            return TgInvite(room, slot, secret, exp, pub, cands, name)
        } catch (e: Exception) {
            return null
        }
    }

    private val v4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    /** "192.168.1.5:41234" veya "[2001:db8::1]:41234" biçimini adaya çevirir; sayısal IP dışını (DNS gerektirenleri) reddeder. */
    fun parseManual(s: String): TgCand? {
        try {
            val t = s.trim()
            val host: String
            val portS: String
            if (t.startsWith("[")) {
                val e = t.indexOf("]:")
                if (e < 0) return null
                host = t.substring(1, e)
                portS = t.substring(e + 2)
                if (!host.contains(':') || !host.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) return null
            } else {
                val c = t.lastIndexOf(':')
                if (c < 0) return null
                host = t.substring(0, c)
                portS = t.substring(c + 1)
                val m = v4.matchEntire(host) ?: return null
                for (g in 1..4) if (m.groupValues[g].toInt() > 255) return null
            }
            val port = portS.toIntOrNull() ?: return null
            if (port < 1 || port > 65535) return null
            val ia = InetAddress.getByName(host)
            val raw = ia.address
            return TgCand(TgCand.MANUAL, raw, port)
        } catch (e: Exception) {
            return null
        }
    }
}
