package com.swipeclean.app

import android.view.View

/** Kategori satırı (sayı, boyut, kalan). Hem Galeri hem Akıllı sekmesinde kullanılır. */
fun catRow(a: MainActivity, c: Cat, ico: Ico, tint: Int, needsAnalysis: Boolean = false): View {
    val l = Cats.items(c)
    var bytes = 0L
    for (m in l) bytes += m.size
    val rem = Repo.remaining(l)
    val sub = when {
        needsAnalysis -> tr("Önce Akıllı sekmesinde analizi başlat")
        l.isEmpty() -> tr("Bu kategoride dosya yok")
        else -> trf("%s dosya · %s", fmtNum(l.size), fmtSize(a, bytes))
    }
    val trailing = when {
        needsAnalysis || l.isEmpty() -> null
        rem == 0 -> tr("Tamam")
        else -> trf("%s kaldı", fmtNum(rem))
    }
    return a.listRow(ico, tint, c.title, sub, trailing, !needsAnalysis && l.isNotEmpty()) {
        when {
            needsAnalysis -> a.toast(tr("Önce Akıllı sekmesinde analizi başlat"))
            l.isEmpty() -> a.toast(tr("Bu kategoride dosya yok"))
            else -> a.openScope(Scope.cat(c))
        }
    }
}
