package com.swipeclean.app

import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Executors

const val ST_NONE = 0
const val ST_KEEP = 1
const val ST_LATER = 2
const val ST_DELETE = 3

enum class Sort { MONTH, ALBUM, BIG, NEW, OLD, TYPE }

/** Albümü olmayan dosyaların grup ANAHTARI (kayıtlarda tutulur, asla çevrilmez). Ekranda [albumLabel] ile gösterilir. */
const val ALBUM_OTHER = "Diğer"

fun albumLabel(key: String): String = if (key == ALBUM_OTHER) tr("Diğer") else key

/** Temizleme geçmişi satırı. op: trash, delete, restore, junk, cache */
class HistRec(val t: Long, val op: String, val n: Int, val exp: Long, val real: Long)

data class Media(
    val id: Long,
    val uri: Uri,
    val name: String,
    val size: Long,
    val date: Long,
    val mime: String,
    val isVideo: Boolean,
    val duration: Long,
    val month: Int,
    val w: Int,
    val h: Int,
    val path: String,
    val modified: Long,
    /** iPhone usulü Canlı Fotoğraf: eşleşen kısa video. Bu durumda [size] fotoğraf + video toplamıdır. */
    val companion: Media? = null
) {
    /** Gerçekten işlem yapılacak dosyalar: eşli video varsa ayrı bir dosya olarak (kendi boyutuyla) eklenir. */
    fun parts(): List<Media> {
        val c = companion ?: return listOf(this)
        return listOf(copy(size = size - c.size, companion = null), c)
    }

    val isGif: Boolean get() = mime == "image/gif"
    val format: String get() = mime.substringAfter('/', mime).removePrefix("x-").uppercase()
    val album: String get() = path.trimEnd('/').substringAfterLast('/')
    val pixels: Long get() = w.toLong() * h.toLong()
}

class MonthGroup(val key: Int, val items: List<Media>)

/** Bir fotoğrafın görüntü analizi sonucu. ok=false: dosya okunamadı. */
class Ana(val id: Long, val hash: Long, val sharp: Double, val mean: Double, val sd: Double, val ok: Boolean)

/** Kalıcı veriler: kararlar, favoriler, analiz sonuçları, parmak izleri. */
class Store(ctx: Context) : SQLiteOpenHelper(ctx, "swipeclean.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS d (id INTEGER PRIMARY KEY, s INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS f (id INTEGER PRIMARY KEY)")
        db.execSQL("CREATE TABLE IF NOT EXISTS a (id INTEGER PRIMARY KEY, h INTEGER NOT NULL, sh REAL NOT NULL, mean REAL NOT NULL, sd REAL NOT NULL, ok INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS p (id INTEGER PRIMARY KEY, fp TEXT NOT NULL)")
        createV2(db)
    }

    private fun createV2(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS day (d INTEGER PRIMARY KEY, n INTEGER NOT NULL, g INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS hist (t INTEGER NOT NULL, op TEXT NOT NULL, n INTEGER NOT NULL, e INTEGER NOT NULL, r INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createV2(db)
    }

    fun readDays(): HashMap<Long, DayRec> {
        val m = HashMap<Long, DayRec>()
        readableDatabase.rawQuery("SELECT d, n, g FROM day", null).use { c ->
            while (c.moveToNext()) m[c.getLong(0)] = DayRec(c.getLong(0), c.getInt(1), c.getInt(2))
        }
        return m
    }

    fun putDay(r: DayRec) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO day (d, n, g) VALUES (?, ?, ?)", arrayOf<Any>(r.day, r.n, r.goal))
    }

    fun addHist(h: HistRec) {
        writableDatabase.execSQL(
            "INSERT INTO hist (t, op, n, e, r) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>(h.t, h.op, h.n, h.exp, h.real)
        )
    }

    fun readHist(limit: Int): List<HistRec> {
        val out = ArrayList<HistRec>()
        readableDatabase.rawQuery(
            "SELECT t, op, n, e, r FROM hist ORDER BY t DESC LIMIT ?", arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(HistRec(c.getLong(0), c.getString(1), c.getInt(2), c.getLong(3), c.getLong(4)))
        }
        return out
    }

    fun readDecisions(): HashMap<Long, Int> {
        val m = HashMap<Long, Int>()
        readableDatabase.rawQuery("SELECT id, s FROM d", null).use { c ->
            while (c.moveToNext()) m[c.getLong(0)] = c.getInt(1)
        }
        return m
    }

    fun readFavs(): HashSet<Long> {
        val s = HashSet<Long>()
        readableDatabase.rawQuery("SELECT id FROM f", null).use { c ->
            while (c.moveToNext()) s.add(c.getLong(0))
        }
        return s
    }

    fun readAna(): HashMap<Long, Ana> {
        val m = HashMap<Long, Ana>()
        readableDatabase.rawQuery("SELECT id, h, sh, mean, sd, ok FROM a", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                m[id] = Ana(id, c.getLong(1), c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getInt(5) == 1)
            }
        }
        return m
    }

    fun readFingerprints(): HashMap<Long, String> {
        val m = HashMap<Long, String>()
        readableDatabase.rawQuery("SELECT id, fp FROM p", null).use { c ->
            while (c.moveToNext()) m[c.getLong(0)] = c.getString(1)
        }
        return m
    }

    fun putDecision(id: Long, s: Int) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO d (id, s) VALUES (?, ?)", arrayOf<Any>(id, s))
    }

    fun delDecision(id: Long) {
        writableDatabase.execSQL("DELETE FROM d WHERE id = ?", arrayOf<Any>(id))
    }

    fun putFav(id: Long, on: Boolean) {
        if (on) writableDatabase.execSQL("INSERT OR REPLACE INTO f (id) VALUES (?)", arrayOf<Any>(id))
        else writableDatabase.execSQL("DELETE FROM f WHERE id = ?", arrayOf<Any>(id))
    }

    fun putAna(list: List<Ana>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (a in list) {
                db.execSQL(
                    "INSERT OR REPLACE INTO a (id, h, sh, mean, sd, ok) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(a.id, a.hash, a.sharp, a.mean, a.sd, if (a.ok) 1 else 0)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun putFingerprints(list: List<Pair<Long, String>>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (p in list) db.execSQL("INSERT OR REPLACE INTO p (id, fp) VALUES (?, ?)", arrayOf<Any>(p.first, p.second))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Silinen dosyaların bütün izlerini kaldır. */
    fun forget(ids: Collection<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (id in ids) {
                val a = arrayOf<Any>(id)
                db.execSQL("DELETE FROM d WHERE id = ?", a)
                db.execSQL("DELETE FROM f WHERE id = ?", a)
                db.execSQL("DELETE FROM a WHERE id = ?", a)
                db.execSQL("DELETE FROM p WHERE id = ?", a)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clearAll() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM d")
            db.execSQL("DELETE FROM f")
            db.execSQL("DELETE FROM a")
            db.execSQL("DELETE FROM p")
            db.execSQL("DELETE FROM day")
            db.execSQL("DELETE FROM hist")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}

object Prefs {
    private var sp: SharedPreferences? = null

    fun init(c: Context) {
        if (sp == null) sp = c.applicationContext.getSharedPreferences("swipeclean", Context.MODE_PRIVATE)
        I18n.init(lang, java.util.Locale.getDefault().language)
    }

    /** 0 = telefonun dili, 1 = Türkçe, 2 = English */
    var lang: Int
        get() = s().getInt("lang", 0)
        set(v) {
            s().edit().putInt("lang", v).apply()
            I18n.init(v, java.util.Locale.getDefault().language)
        }

    private fun s(): SharedPreferences = sp!!

    /** Canlı / Hareketli fotoğraflar kart açılınca bir kez (sessiz) kendiliğinden oynasın mı. */
    var liveAuto: Boolean
        get() = s().getBoolean("liveauto", true)
        set(v) { s().edit().putBoolean("liveauto", v).apply() }

    /** iPhone usulü eşli dosyaları (fotoğraf + kısa .MOV) tek Canlı Fotoğraf say. Değişince liste yeniden okunur. */
    var livePairs: Boolean
        get() = s().getBoolean("livepairs", true)
        set(v) { s().edit().putBoolean("livepairs", v).apply() }

    var muted: Boolean
        get() = s().getBoolean("muted", true)
        set(v) { s().edit().putBoolean("muted", v).apply() }

    /** false: sola = SİL, sağa = TUT.  true: tersi. */
    var swapped: Boolean
        get() = s().getBoolean("swapped", false)
        set(v) { s().edit().putBoolean("swapped", v).apply() }

    /** Videolar kart açılınca kendiliğinden oynasın mı. */
    var autoplay: Boolean
        get() = s().getBoolean("autoplay", true)
        set(v) { s().edit().putBoolean("autoplay", v).apply() }

    /** true: yukarı = FAVORİ (varsayılan), false: yukarı = SONRA BAK. */
    var upFav: Boolean
        get() = s().getBoolean("upfav2", true)
        set(v) { s().edit().putBoolean("upfav2", v).apply() }

    /** Günlük hedef (incelenecek dosya sayısı). 0 = kapalı. */
    var goal: Int
        get() = s().getInt("goal", 0)
        set(v) { s().edit().putInt("goal", v).apply() }

    /** Hedefin açıldığı gün (epoch day). Seri ve "kaçırılan gün" bu günden başlar. */
    var goalStart: Long
        get() = s().getLong("goalstart", 0L)
        set(v) { s().edit().putLong("goalstart", v).apply() }

    /** "Günlük hedef tamam" kutlamasının en son gösterildiği gün. */
    var cheerDay: Long
        get() = s().getLong("cheer", 0L)
        set(v) { s().edit().putLong("cheer", v).apply() }

    /** Hedefi aç / değiştir / kapat. İlk açılışta başlangıç gününü bugüne koyar. */
    fun applyGoal(g: Int) {
        if (g <= 0) {
            goal = 0
            return
        }
        if (goal <= 0 || goalStart <= 0L) goalStart = Goal.today()
        goal = g
    }

    /** 0 = sistem, 1 = açık, 2 = koyu */
    var theme: Int
        get() = s().getInt("theme", 0)
        set(v) { s().edit().putInt("theme", v).apply() }

    /** Özel tema (bkz. ThemeSpec.encode). Boşsa standart tema (Sistem / Açık / Koyu). */
    var themeSpec: String
        get() = s().getString("themespec", "") ?: ""
        set(v) { s().edit().putString("themespec", v).apply() }

    var sortName: String
        get() = s().getString("sort", "MONTH") ?: "MONTH"
        set(v) { s().edit().putString("sort", v).apply() }

    /** Kalıcı silmeyle şimdiye kadar silinen dosyaların toplam boyutu (bayt). */
    var freed: Long
        get() = s().getLong("freed", 0L)
        set(v) { s().edit().putLong("freed", v).apply() }

    /** Kalıcı silmelerden sonra cihazın boş alanında ölçülen toplam artış (bayt). */
    var freedMeasured: Long
        get() = s().getLong("freedm", 0L)
        set(v) { s().edit().putLong("freedm", v).apply() }

    /** En son açılan kaydırma oturumu ("devam et" düğmesi için). Boş = yok. */
    var last: String
        get() = s().getString("last", "") ?: ""
        set(v) { s().edit().putString("last", v).apply() }

    fun sort(): Sort = try { Sort.valueOf(sortName) } catch (e: Exception) { Sort.MONTH }

    fun clear() { s().edit().clear().apply() }
}

object Repo {
    lateinit var store: Store
    lateinit var app: Context
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val state = HashMap<Long, Int>()
    private val favs = HashSet<Long>()
    private var ready = false

    var items: List<Media> = emptyList()
    var trash: List<Media> = emptyList()

    /** Kararlar/liste her değiştiğinde artar; ekranlar ve önbellekler bununla yenilenir. */
    var revision = 0

    /** true: galeri başka bir ekranda değişti (ör. çöpten geri yükleme), ana ekran listeyi yeniden okumalı. */
    var dirty = false

    /** "Silinecekler" listesindeki dosya sayısı ve toplam boyutu (sayaçlar elle güncel tutulur). */
    var stagedCount = 0
    var stagedBytes = 0L

    fun recountStaged() {
        var n = 0
        var b = 0L
        for (m in items) if (state[m.id] == ST_DELETE) {
            n++
            b += m.size
        }
        stagedCount = n
        stagedBytes = b
    }

    /** Gün gün incelenen dosya sayıları (günlük hedef ve seri için). */
    val days = HashMap<Long, DayRec>()

    fun init(ctx: Context) {
        if (ready) return
        app = ctx.applicationContext
        store = Store(app)
        state.putAll(store.readDecisions())
        favs.addAll(store.readFavs())
        days.putAll(store.readDays())
        ready = true
    }

    fun doneToday(): Int = days[Goal.today()]?.n ?: 0

    /** [delta] kadar incelenen dosya ekle (geri almada -1). [day]: sayılacak gün. */
    fun addReview(delta: Int, day: Long = Goal.today()) {
        val old = days[day]
        val g = Prefs.goal
        val rec = DayRec(day, maxOf(0, (old?.n ?: 0) + delta), if (g > 0) g else (old?.goal ?: 0))
        days[day] = rec
        io.execute { store.putDay(rec) }
    }

    /** Hedef değişince bugünün kaydına yeni hedefi yaz (gün bitince doğru hedefe göre değerlendirilsin). */
    fun stampGoalToday() {
        val d = Goal.today()
        val old = days[d]
        val g = Prefs.goal
        val rec = DayRec(d, old?.n ?: 0, if (g > 0) g else (old?.goal ?: 0))
        days[d] = rec
        io.execute { store.putDay(rec) }
    }

    /** Henüz hiç karar verilmemiş dosya sayısı. */
    fun undecided(): Int {
        var c = 0
        for (m in items) if ((state[m.id] ?: ST_NONE) == ST_NONE) c++
        return c
    }

    fun log(op: String, n: Int, exp: Long, real: Long) {
        val h = HistRec(System.currentTimeMillis(), op, n, exp, real)
        io.execute { store.addHist(h) }
    }

    fun history(limit: Int): List<HistRec> = try { store.readHist(limit) } catch (e: Exception) { emptyList() }

    fun stateOf(m: Media): Int = state[m.id] ?: ST_NONE

    fun setState(m: Media, s: Int) {
        val old = state[m.id] ?: ST_NONE
        if (old == ST_DELETE && s != ST_DELETE) {
            stagedCount--
            stagedBytes -= m.size
        } else if (old != ST_DELETE && s == ST_DELETE) {
            stagedCount++
            stagedBytes += m.size
        }
        if (s == ST_NONE) {
            state.remove(m.id)
            io.execute { store.delDecision(m.id) }
        } else {
            state[m.id] = s
            io.execute { store.putDecision(m.id, s) }
        }
        revision++
    }

    fun isFav(m: Media): Boolean = favs.contains(m.id)

    fun setFav(m: Media, on: Boolean) {
        if (on) favs.add(m.id) else favs.remove(m.id)
        io.execute { store.putFav(m.id, on) }
        revision++
    }

    fun withState(s: Int): List<Media> = items.filter { stateOf(it) == s }

    fun favorites(): List<Media> = items.filter { favs.contains(it.id) }

    fun remaining(l: List<Media>): Int = l.count { stateOf(it) == ST_NONE }

    private fun typeRank(m: Media): Int = if (m.isVideo) 2 else if (m.isGif) 1 else 0

    fun sortList(l: List<Media>, s: Sort): List<Media> = when (s) {
        Sort.BIG -> l.sortedByDescending { it.size }
        Sort.OLD -> l.sortedBy { it.date }
        Sort.ALBUM -> l.sortedWith(compareBy<Media> { it.album.lowercase() }.thenByDescending { it.date })
        Sort.TYPE -> l.sortedWith(compareBy<Media>({ typeRank(it) }, { it.format }).thenByDescending { it.date })
        else -> l.sortedByDescending { it.date }
    }

    /** Albüm adına göre gruplar (en çok dosyası olan üstte). */
    fun albums(): List<Pair<String, List<Media>>> =
        items.groupBy { it.album.ifEmpty { ALBUM_OTHER } }.entries
            .sortedByDescending { it.value.size }
            .map { e -> Pair(e.key, e.value.sortedByDescending { m -> m.date }) }

    fun groups(): List<MonthGroup> =
        items.groupBy { it.month }.entries
            .sortedByDescending { it.key }
            .map { e -> MonthGroup(e.key, e.value.sortedByDescending { m -> m.date }) }

    /** Silinen / çöpe taşınan dosyaları listeden ve bütün kayıtlardan at. */
    fun forget(list: List<Media>) {
        val ids = HashSet<Long>()
        for (m in list) ids.add(m.id)
        items = items.filter { it.id !in ids }
        for (id in ids) {
            state.remove(id)
            favs.remove(id)
        }
        io.execute { store.forget(ids) }
        recountStaged()
        revision++
    }

    fun forgetTrash(list: List<Media>) {
        val ids = HashSet<Long>()
        for (m in list) ids.add(m.id)
        trash = trash.filter { it.id !in ids }
        revision++
    }

    /** Bütün kararları, favorileri ve analizleri sil (ayarlar sıfırlanır). */
    fun resetAll(done: () -> Unit) {
        state.clear()
        favs.clear()
        days.clear()
        Prefs.clear()
        recountStaged()
        revision++
        // veritabanı temizliği bitmeden bir şey okunmasın diye bitince haber ver
        io.execute {
            try { store.clearAll() } catch (e: Exception) { }
            main.post { done() }
        }
    }

    fun load(onDone: () -> Unit) {
        io.execute {
            val list = LiveBridge.pair(queryAll(false))
            main.post {
                items = list
                dirty = false
                recountStaged()
                revision++
                onDone()
            }
        }
    }

    fun loadTrash(onDone: () -> Unit) {
        io.execute {
            val list = queryAll(true)
            main.post {
                trash = list
                onDone()
            }
        }
    }

    private fun queryAll(trashed: Boolean): List<Media> {
        val out = ArrayList<Media>()
        try { queryTable(false, trashed, out) } catch (e: Exception) { }
        try { queryTable(true, trashed, out) } catch (e: Exception) { }
        return out
    }

    private fun queryTable(video: Boolean, trashed: Boolean, out: MutableList<Media>) {
        val cr = app.contentResolver
        val base = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

        val cols = ArrayList<String>()
        cols.add(MediaStore.MediaColumns._ID)
        cols.add(MediaStore.MediaColumns.DISPLAY_NAME)
        cols.add(MediaStore.MediaColumns.SIZE)
        cols.add(MediaStore.MediaColumns.MIME_TYPE)
        cols.add(MediaStore.MediaColumns.DATE_TAKEN)
        cols.add(MediaStore.MediaColumns.DATE_ADDED)
        cols.add(MediaStore.MediaColumns.DATE_MODIFIED)
        cols.add(MediaStore.MediaColumns.WIDTH)
        cols.add(MediaStore.MediaColumns.HEIGHT)
        cols.add(MediaStore.MediaColumns.RELATIVE_PATH)
        if (video) cols.add(MediaStore.MediaColumns.DURATION)
        val proj = cols.toTypedArray()

        val cur = if (trashed) {
            val b = Bundle()
            b.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            cr.query(base, proj, b, null)
        } else {
            cr.query(base, proj, null, null, null)
        }

        cur?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val iMod = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val iW = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val iH = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val iDur = if (video) c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION) else -1
            val zone = ZoneId.systemDefault()

            while (c.moveToNext()) {
                try {
                    val id = c.getLong(iId)
                    var d = c.getLong(iTaken)
                    if (d <= 0L) d = c.getLong(iAdded) * 1000L
                    if (d <= 0L) d = c.getLong(iMod) * 1000L
                    val z = Instant.ofEpochMilli(d).atZone(zone)
                    out.add(
                        Media(
                            id,
                            ContentUris.withAppendedId(base, id),
                            c.getString(iName) ?: "?",
                            c.getLong(iSize),
                            d,
                            c.getString(iMime) ?: "",
                            video,
                            if (iDur >= 0) c.getLong(iDur) else 0L,
                            z.year * 100 + z.monthValue,
                            c.getInt(iW),
                            c.getInt(iH),
                            c.getString(iPath) ?: "",
                            c.getLong(iMod) * 1000L
                        )
                    )
                } catch (e: Exception) {
                    // bozuk satır: atla, uygulama çökmesin
                }
            }
        }
    }
}
