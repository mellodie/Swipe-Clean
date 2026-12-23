package com.swipeclean.app

/**
 * IMA-ADPCM (4 bit/örnek). Sesli sohbet için: 16 kHz, 20 ms çerçeve = 320 örnek = 163 bayt.
 * Her çerçeve kendi başlangıç durumunu taşır; kayıp çerçeve sonrasını bozmaz.
 */
object Adpcm {
    private val STEP = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107,
        118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876,
        963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871,
        5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385,
        24623, 27086, 29794, 32767
    )
    private val INDEX = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8)

    const val FRAME_SAMPLES = 320
    const val FRAME_BYTES = 3 + FRAME_SAMPLES / 2

    /** Kodlayıcı durumu çerçeveler arasında taşınır (ses akıcı kalır); başlığa o anki durum yazılır. */
    class State(var pred: Int = 0, var index: Int = 0)

    fun encode(pcm: ShortArray, n: Int, st: State): ByteArray {
        val count = n - (n % 2)
        val out = ByteArray(3 + count / 2)
        out[0] = (st.pred shr 8).toByte()
        out[1] = st.pred.toByte()
        out[2] = st.index.toByte()
        var pred = st.pred
        var index = st.index
        var hi = false
        var cur = 0
        var o = 3
        for (i in 0 until count) {
            var diff = pcm[i].toInt() - pred
            var sign = 0
            if (diff < 0) {
                sign = 8
                diff = -diff
            }
            val step = STEP[index]
            var code = 0
            var vp = step shr 3
            if (diff >= step) { code = 4; diff -= step; vp += step }
            val s1 = step shr 1
            if (diff >= s1) { code = code or 2; diff -= s1; vp += s1 }
            val s2 = step shr 2
            if (diff >= s2) { code = code or 1; vp += s2 }
            pred += if (sign != 0) -vp else vp
            if (pred > 32767) pred = 32767
            if (pred < -32768) pred = -32768
            code = code or sign
            index += INDEX[code]
            if (index < 0) index = 0
            if (index > 88) index = 88
            if (!hi) {
                cur = code
                hi = true
            } else {
                out[o++] = (cur or (code shl 4)).toByte()
                hi = false
            }
        }
        st.pred = pred
        st.index = index
        return out
    }

    /** @return çözülen örnek sayısı; bozuk veri için -1 */
    fun decode(data: ByteArray, out: ShortArray): Int {
        if (data.size < 3) return -1
        var pred = (data[0].toInt() shl 8) or (data[1].toInt() and 0xFF)
        pred = pred.toShort().toInt()
        var index = data[2].toInt()
        if (index < 0 || index > 88) return -1
        val n = (data.size - 3) * 2
        if (n > out.size) return -1
        var o = 0
        for (i in 3 until data.size) {
            val b = data[i].toInt() and 0xFF
            for (k in 0..1) {
                val code = if (k == 0) b and 15 else b shr 4
                val step = STEP[index]
                var diff = step shr 3
                if (code and 4 != 0) diff += step
                if (code and 2 != 0) diff += step shr 1
                if (code and 1 != 0) diff += step shr 2
                pred += if (code and 8 != 0) -diff else diff
                if (pred > 32767) pred = 32767
                if (pred < -32768) pred = -32768
                index += INDEX[code]
                if (index < 0) index = 0
                if (index > 88) index = 88
                out[o++] = pred.toShort()
            }
        }
        return o
    }
}
