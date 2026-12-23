package com.swipeclean.app

import android.view.View

/** Kategori satırı (sayı, boyut, kalan). Hem Galeri hem Akıllı sekmesinde kullanılır. */
fun catRow(a: MainActivity, c: Cat, ico: Ico, tint: Int, needsAnalysis: Boolean = false): View {
    val l = Cats.items(c)
    var bytes = 0L
    for (m in l) bytes += m.size
    val rem = Repo.remaining(l)
    val sub = when {
        needsAnalysis -> "Önce Akıllı sekmesinde analizi başlat"
        l.isEmpty() -> "Bu kategoride dosya yok"
        else -> fmtNum(l.size) + " dosya · " + fmtSize(a, bytes)
    }
    val trailing = when {
        needsAnalysis || l.isEmpty() -> null
        rem == 0 -> "Tamam"
        else -> fmtNum(rem) + " kaldı"
    }
    return a.listRow(ico, tint, c.title, sub, trailing, !needsAnalysis && l.isNotEmpty()) {
        when {
            needsAnalysis -> a.toast("Önce Akıllı sekmesinde analizi başlat")
            l.isEmpty() -> a.toast("Bu kategoride dosya yok")
            else -> a.openScope(Scope.cat(c))
        }
    }
}
