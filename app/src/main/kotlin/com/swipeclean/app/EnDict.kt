package com.swipeclean.app

/** Türkçe → İngilizce sözlüğü. Parçalar ayrı dosyalarda (En1.kt, En2.kt ...) tutulur. */
object EnDict {
    private val map: HashMap<String, String> by lazy {
        val m = HashMap<String, String>(2048)
        m.putAll(En1.pairs)
        m.putAll(En2.pairs)
        m.putAll(En3.pairs)
        m.putAll(En4.pairs)
        m
    }

    fun get(s: String): String? = map[s]
    fun size(): Int = map.size
    fun keys(): Set<String> = map.keys
}

private fun HashMap<String, String>.putAll(a: Array<Pair<String, String>>) {
    for (p in a) this[p.first] = p.second
}
