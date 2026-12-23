package com.swipeclean.app

/*
 * Silme / çöpe taşıma / geri yükleme sonucunu KANITA bakarak yargılayan saf mantık.
 * Android'e bağlı hiçbir şey yok: bu yüzden bilgisayarda gerçek senaryolarla test edilebiliyor.
 *
 * Eski hata: "dosya sorguda görünmüyor" cevabı "silindi" sayılıyordu. Oysa görünmemesinin sebebi
 * kısıtlı izin ya da bir hata da olabilir. Artık sadece güvenilir kanıt "başarı" sayılır.
 */

enum class Op { TRASH, DELETE, RESTORE }

/** Bir dosyanın MediaStore'da gerçekten görülen durumu. UNKNOWN: sorgu hata verdi ya da cevap vermedi. */
enum class DelSeen { PRESENT, TRASHED, ABSENT, UNKNOWN }

/** Bir işlem sonrası bir dosya için çıkarılan sonuç. */
enum class DelOut { DONE, STILL_THERE, STILL_TRASHED, UNSURE }

object DelLogic {
    /**
     * İstekten ÖNCE: iş zaten yapılmış mı? (liste eskimiş olabilir; örn. dosya galeriden elle silinmiş)
     * "Yok" cevabına yalnızca tam erişim varsa güvenilir; kısıtlı erişimde dosya sadece bize görünmüyor olabilir.
     */
    fun alreadyDone(op: Op, seen: DelSeen, full: Boolean): Boolean = when (op) {
        Op.TRASH -> seen == DelSeen.TRASHED || (seen == DelSeen.ABSENT && full)
        Op.DELETE -> seen == DelSeen.ABSENT && full
        Op.RESTORE -> seen == DelSeen.PRESENT || (seen == DelSeen.ABSENT && full)
    }

    /** İstekten SONRA: gördüğümüz duruma göre sonuç. Kanıt yoksa UNSURE (asla "başarılı" değil). */
    fun after(op: Op, seen: DelSeen, full: Boolean): DelOut = when (op) {
        Op.TRASH -> when (seen) {
            DelSeen.PRESENT -> DelOut.STILL_THERE
            DelSeen.TRASHED -> DelOut.DONE
            DelSeen.ABSENT -> if (full) DelOut.DONE else DelOut.UNSURE
            DelSeen.UNKNOWN -> DelOut.UNSURE
        }
        Op.DELETE -> when (seen) {
            DelSeen.PRESENT -> DelOut.STILL_THERE
            DelSeen.TRASHED -> DelOut.STILL_TRASHED
            DelSeen.ABSENT -> if (full) DelOut.DONE else DelOut.UNSURE
            DelSeen.UNKNOWN -> DelOut.UNSURE
        }
        Op.RESTORE -> when (seen) {
            DelSeen.PRESENT -> DelOut.DONE
            DelSeen.TRASHED -> DelOut.STILL_TRASHED
            DelSeen.ABSENT -> DelOut.UNSURE
            DelSeen.UNKNOWN -> DelOut.UNSURE
        }
    }
}

/** Gerçek dünyaya (sorgu, doğrudan işlem, bekleme) açılan kapı. Testte sahtesi yazılır. */
interface DelEnv<T> {
    fun probe(item: T): DelSeen
    /** Tam medya erişimi (ya da Tüm dosyalar izni) var mı? */
    fun full(): Boolean
    /** Sistem onayı işe yaramadıysa doğrudan deneme yapılabilir mi? (Tüm dosyalar izni) */
    fun canDirect(): Boolean
    fun direct(op: Op, item: T): Boolean
    fun pause(ms: Long)
}

class DelPre<T>(val go: List<T>, val gone: List<T>)

class DelPost<T>(
    val done: List<T>,
    /** done'ın içinden: çöpe taşıma sonrası bu uygulamanın çöp listesinde görünmeyenler (telefonun kendi çöpü olabilir) */
    val hidden: List<T>,
    /** done'ın içinden: sistem onayı yetmedi, "Tüm dosyalar" izniyle doğrudan yapıldı */
    val direct: List<T>,
    val stillThere: List<T>,
    val stillTrashed: List<T>,
    val unsure: List<T>
)

object DelJudge {
    fun <T> before(op: Op, items: List<T>, env: DelEnv<T>): DelPre<T> {
        val full = env.full()
        val go = ArrayList<T>()
        val gone = ArrayList<T>()
        for (m in items) {
            if (DelLogic.alreadyDone(op, env.probe(m), full)) gone.add(m) else go.add(m)
        }
        return DelPre(go, gone)
    }

    /**
     * Sistem onayından (RESULT_OK) sonra çağrılır. Her dosyaya gerçekten bakar.
     * 1) ilk bakış, 2) başarısız görünenlere kısa beklemeden sonra bir kez daha bakış (veritabanı geç güncellenebilir),
     * 3) hâlâ olmadıysa ve izin varsa doğrudan deneme + yeniden bakış.
     */
    fun <T> after(op: Op, items: List<T>, env: DelEnv<T>): DelPost<T> {
        val full = env.full()
        val n = items.size
        val seen = ArrayList<DelSeen>(n)
        for (m in items) seen.add(env.probe(m))
        val out = ArrayList<DelOut>(n)
        for (i in 0 until n) out.add(DelLogic.after(op, seen[i], full))

        // 2) bir kez daha bak
        var needAgain = false
        for (i in 0 until n) if (out[i] != DelOut.DONE) needAgain = true
        if (needAgain) {
            env.pause(450)
            for (i in 0 until n) {
                if (out[i] == DelOut.DONE) continue
                seen[i] = env.probe(items[i])
                out[i] = DelLogic.after(op, seen[i], full)
            }
        }

        // 3) doğrudan deneme (yalnızca işlemin OLMADIĞINI bildiğimiz dosyalar için)
        val viaDirect = HashSet<Int>()
        if (env.canDirect()) {
            for (i in 0 until n) {
                if (out[i] != DelOut.STILL_THERE && out[i] != DelOut.STILL_TRASHED) continue
                env.direct(op, items[i])
                seen[i] = env.probe(items[i])
                out[i] = DelLogic.after(op, seen[i], full)
                if (out[i] == DelOut.DONE) viaDirect.add(i)
            }
        }

        val done = ArrayList<T>()
        val hidden = ArrayList<T>()
        val direct = ArrayList<T>()
        val stillThere = ArrayList<T>()
        val stillTrashed = ArrayList<T>()
        val unsure = ArrayList<T>()
        for (i in 0 until n) {
            val m = items[i]
            when (out[i]) {
                DelOut.DONE -> {
                    done.add(m)
                    if (op == Op.TRASH && seen[i] == DelSeen.ABSENT) hidden.add(m)
                    if (viaDirect.contains(i)) direct.add(m)
                }
                DelOut.STILL_THERE -> stillThere.add(m)
                DelOut.STILL_TRASHED -> stillTrashed.add(m)
                DelOut.UNSURE -> unsure.add(m)
            }
        }
        return DelPost(done, hidden, direct, stillThere, stillTrashed, unsure)
    }
}
