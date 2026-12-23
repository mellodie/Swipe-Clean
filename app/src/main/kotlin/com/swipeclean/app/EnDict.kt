package com.swipeclean.app

/** Türkçe → İngilizce sözlüğü. Parçalar ayrı dosyalarda (En1.kt, En2.kt ...) tutulur. */
object EnDict {
    private val map: HashMap<String, String> by lazy {
        val m = HashMap<String, String>(2048)
        m.putAll(En1.pairs)
        m
    }

    fun get(s: String): String? = map[s]
    fun size(): Int = map.size
    fun keys(): Set<String> = map.keys
}

object En1 {
    val pairs: Array<Pair<String, String>> = arrayOf(
        "Tamam" to "OK"
    )
}

private fun HashMap<String, String>.putAll(a: Array<Pair<String, String>>) {
    for (p in a) this[p.first] = p.second
}
