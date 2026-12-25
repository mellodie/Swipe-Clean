package com.swipeclean.app

import android.content.Context
import android.content.Intent

/** "Neyi kaydıracağız?" — bir ay, bir kategori, hepsi, sonra bakılacaklar ya da favoriler. */
class Scope(val kind: String, val key: String = "") {
    val code: String get() = "$kind:$key"

    private fun cat(): Cat? = try { Cat.valueOf(key) } catch (e: Exception) { null }

    fun title(): String = when (kind) {
        KIND_MONTH -> monthTitle(key.toIntOrNull() ?: 0)
        KIND_ALBUM -> if (key.isEmpty()) tr("Albüm") else albumLabel(key)
        KIND_CAT -> cat()?.title ?: tr("Kategori")
        KIND_LATER -> tr("Sonra bakılacaklar")
        KIND_FAVS -> tr("Favoriler")
        else -> tr("Tüm dosyalar")
    }

    /** Bu kapsamdaki bütün dosyalar (karar durumuna bakmadan), kullanıcının seçtiği sırayla. */
    fun all(): List<Media> {
        val sort = Prefs.sort()
        return when (kind) {
            KIND_MONTH -> {
                val k = key.toIntOrNull() ?: 0
                Repo.sortList(Repo.items.filter { it.month == k }, sort)
            }
            KIND_ALBUM -> Repo.sortList(Repo.items.filter { it.album.ifEmpty { ALBUM_OTHER } == key }, sort)
            KIND_CAT -> {
                val c = cat()
                if (c == null) emptyList()
                else {
                    val l = Cats.items(c)
                    // akıllı gruplar (yinelenen/benzer) ve "Aylar" görünümünde kategorinin kendi sırası korunur
                    if (c.smart || sort == Sort.MONTH) l else Repo.sortList(l, sort)
                }
            }
            KIND_LATER -> Repo.sortList(Repo.withState(ST_LATER), sort)
            KIND_FAVS -> Repo.sortList(Repo.favorites(), sort)
            else -> Repo.sortList(Repo.items, sort)
        }
    }

    /** Kaydırılacak sıra: karar verilmemişler; "sonra bak" ve "favoriler" listelerinde hepsi. */
    fun queue(): List<Media> {
        val l = all()
        return if (kind == KIND_LATER || kind == KIND_FAVS) l else l.filter { Repo.stateOf(it) == ST_NONE }
    }

    fun intent(ctx: Context, startId: Long = -1L): Intent {
        val i = Intent(ctx, SwipeActivity::class.java)
        i.putExtra("scope", code)
        i.putExtra("start", startId)
        return i
    }

    companion object {
        const val KIND_MONTH = "month"
        const val KIND_ALBUM = "album"
        const val KIND_CAT = "cat"
        const val KIND_ALL = "all"
        const val KIND_LATER = "later"
        const val KIND_FAVS = "favs"

        fun month(k: Int) = Scope(KIND_MONTH, k.toString())
        fun album(name: String) = Scope(KIND_ALBUM, name)
        fun cat(c: Cat) = if (c == Cat.FAVS) Scope(KIND_FAVS) else Scope(KIND_CAT, c.name)
        fun all() = Scope(KIND_ALL)
        fun later() = Scope(KIND_LATER)

        fun parse(s: String?): Scope? {
            if (s.isNullOrEmpty()) return null
            val i = s.indexOf(':')
            val kind = if (i < 0) s else s.substring(0, i)
            val key = if (i < 0) "" else s.substring(i + 1)
            return when (kind) {
                KIND_MONTH, KIND_ALBUM, KIND_CAT, KIND_ALL, KIND_LATER, KIND_FAVS -> Scope(kind, key)
                else -> null
            }
        }
    }
}
