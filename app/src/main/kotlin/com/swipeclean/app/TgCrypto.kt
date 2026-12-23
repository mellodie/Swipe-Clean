package com.swipeclean.app

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Şifre çözme / doğrulama başarısız (yanlış anahtar, bozulmuş veya tekrar oynatılmış paket). */
class TgAuthException(msg: String) : Exception(msg)

/** Birlikte (Together) özelliğinin şifreleme parçaları. Saf Java/Kotlin: Android'e bağlı değil, JVM'de test edilir. */
object TgCrypto {
    private val rnd = SecureRandom()

    fun random(n: Int): ByteArray {
        val b = ByteArray(n)
        rnd.nextBytes(b)
        return b
    }

    fun randomInt(): Int = rnd.nextInt()

    // ---------- P-256 (secp256r1) ----------

    private val P = BigInteger("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFF", 16)
    private val B = BigInteger("5AC635D8AA3A93E7B3EBBD55769886BC651D06B0CC53B0F63BCE3C3E27D2604B", 16)
    private val THREE = BigInteger.valueOf(3)

    private val ecParams: ECParameterSpec by lazy {
        val g = KeyPairGenerator.getInstance("EC")
        g.initialize(ECGenParameterSpec("secp256r1"))
        (g.generateKeyPair().public as ECPublicKey).params
    }

    class RawKeyPair(val priv: PrivateKey, val pub: ByteArray)

    fun newKeyPair(): RawKeyPair {
        val g = KeyPairGenerator.getInstance("EC")
        g.initialize(ECGenParameterSpec("secp256r1"), rnd)
        val kp = g.generateKeyPair()
        val w = (kp.public as ECPublicKey).w
        return RawKeyPair(kp.private, encodePoint(w))
    }

    private fun fixed32(v: BigInteger): ByteArray {
        val b = v.toByteArray()
        val out = ByteArray(32)
        if (b.size > 32) System.arraycopy(b, b.size - 32, out, 0, 32)
        else System.arraycopy(b, 0, out, 32 - b.size, b.size)
        return out
    }

    private fun encodePoint(w: ECPoint): ByteArray {
        val out = ByteArray(65)
        out[0] = 4
        System.arraycopy(fixed32(w.affineX), 0, out, 1, 32)
        System.arraycopy(fixed32(w.affineY), 0, out, 33, 32)
        return out
    }

    /** 65 baytlık "0x04 || X || Y" noktası gerçekten P-256 eğrisi üzerinde mi? */
    fun validPoint(b: ByteArray): Boolean {
        if (b.size != 65 || b[0].toInt() != 4) return false
        val x = BigInteger(1, b.copyOfRange(1, 33))
        val y = BigInteger(1, b.copyOfRange(33, 65))
        if (x >= P || y >= P) return false
        val lhs = y.multiply(y).mod(P)
        val rhs = x.pow(3).subtract(x.multiply(THREE)).add(B).mod(P)
        return lhs == rhs
    }

    private fun publicFromRaw(b: ByteArray): PublicKey {
        if (!validPoint(b)) throw TgAuthException("bad point")
        val x = BigInteger(1, b.copyOfRange(1, 33))
        val y = BigInteger(1, b.copyOfRange(33, 65))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), ecParams))
    }

    fun ecdh(priv: PrivateKey, peerPub: ByteArray): ByteArray {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(priv)
        ka.doPhase(publicFromRaw(peerPub), true)
        return ka.generateSecret()
    }

    // ---------- HMAC / HKDF / hash ----------

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(key, "HmacSHA256"))
        for (p in parts) m.update(p)
        return m.doFinal()
    }

    fun sha256(vararg parts: ByteArray): ByteArray {
        val d = MessageDigest.getInstance("SHA-256")
        for (p in parts) d.update(p)
        return d.digest()
    }

    fun hkdf(salt: ByteArray, ikm: ByteArray, info: ByteArray, len: Int): ByteArray {
        val prk = hmac(salt, ikm)
        val out = ByteArrayOutputStream()
        var t = ByteArray(0)
        var i = 1
        while (out.size() < len) {
            t = hmac(prk, t, info, byteArrayOf(i.toByte()))
            out.write(t)
            i++
        }
        return out.toByteArray().copyOf(len)
    }

    fun equal(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    fun int4(v: Int): ByteArray = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    // ---------- Anahtar türetme ve kanal ----------

    class Keys(
        val c2h: ByteArray, val h2c: ByteArray,
        val pC2h: ByteArray, val pH2c: ByteArray,
        val conf: ByteArray
    )

    fun deriveKeys(shared: ByteArray, secret: ByteArray, roomId: ByteArray, slotId: Int, cNonce: ByteArray, hNonce: ByteArray): Keys {
        val info = "SCW1 keys".toByteArray(Charsets.US_ASCII) + roomId + int4(slotId) + cNonce + hNonce
        val okm = hkdf(secret, shared, info, 32 + 32 + 4 + 4 + 32)
        return Keys(
            okm.copyOfRange(0, 32), okm.copyOfRange(32, 64),
            okm.copyOfRange(64, 68), okm.copyOfRange(68, 72),
            okm.copyOfRange(72, 104)
        )
    }

    /** Sunucunun "anahtarı ve sırrı biliyorum" kanıtı (16 bayt). */
    fun hostTag(keys: Keys, cPub: ByteArray, hNonce: ByteArray): ByteArray =
        hmac(keys.conf, "host".toByteArray(Charsets.US_ASCII), cPub, hNonce).copyOf(16)

    /** (gönderme, alma) kanalları. Her yön kendi anahtarına ve katı sıralı sayaca sahiptir. */
    fun channels(keys: Keys, roomId: ByteArray, isHost: Boolean): Pair<TgChannel, TgChannel> {
        val aadC = "SCW1c".toByteArray(Charsets.US_ASCII) + roomId
        val aadH = "SCW1h".toByteArray(Charsets.US_ASCII) + roomId
        val c2h = TgChannel(keys.c2h, keys.pC2h, aadC)
        val h2c = TgChannel(keys.h2c, keys.pH2c, aadH)
        return if (isHost) Pair(h2c, c2h) else Pair(c2h, h2c)
    }
}

/**
 * AES-256-GCM, tek yönlü kanal. Nonce = 4 bayt sabit + 8 bayt sayaç.
 * Alıcı sayacı kendisi tutar: tekrar oynatılan, atlanan veya sırası bozulan paket doğrulamayı geçemez.
 */
class TgChannel(key: ByteArray, private val prefix: ByteArray, private val aad: ByteArray) {
    private val k = SecretKeySpec(key, "AES")
    private val c = Cipher.getInstance("AES/GCM/NoPadding")
    private var ctr = 0L

    private fun iv(n: Long): ByteArray {
        val iv = ByteArray(12)
        System.arraycopy(prefix, 0, iv, 0, 4)
        for (i in 0..7) iv[4 + i] = (n ushr (56 - 8 * i)).toByte()
        return iv
    }

    @Synchronized
    fun seal(plain: ByteArray): ByteArray {
        c.init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv(ctr)))
        c.updateAAD(aad)
        val out = c.doFinal(plain)
        ctr++
        return out
    }

    @Synchronized
    fun open(ct: ByteArray): ByteArray {
        val out: ByteArray
        try {
            c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv(ctr)))
            c.updateAAD(aad)
            out = c.doFinal(ct)
        } catch (e: java.security.GeneralSecurityException) {
            throw TgAuthException("auth")
        }
        ctr++
        return out
    }
}
