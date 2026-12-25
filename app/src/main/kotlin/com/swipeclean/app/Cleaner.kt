package com.swipeclean.app

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import java.io.File
import java.nio.file.Files

/** Telefon temizliğinde bulunabilecek gereksiz dosya türleri. [defaultOn]: tarama bitince başta işaretli gelsin mi. */
enum class JunkCat(private val rawTitle: String, private val rawDesc: String, val defaultOn: Boolean) {
    THUMBS(trKey("Küçük resim önbelleği"), trKey("Galeri uygulamalarının gizli .thumbnails klasörleri. Silinirse kendiliğinden yeniden oluşur."), true),
    TEMP(trKey("Geçici dosyalar"), trKey(".tmp / .temp dosyaları ve gizli .cache, .tmp, .temp klasörleri."), true),
    LOGS(trKey("Günlük dosyaları"), trKey(".log uzantılı kayıt dosyaları."), true),
    PARTIAL(trKey("Yarım kalan indirmeler"), trKey(".crdownload, .part gibi tamamlanmamış indirmeler. İndirme devam etmeyecekse sil."), false),
    APK(trKey("Kurulum dosyaları (APK)"), trKey("İndirilmiş .apk dosyaları. Kuruldu ya da gereksiz olanları tek tek işaretle."), false);

    val title: String get() = tr(rawTitle)
    val desc: String get() = tr(rawDesc)
}

/** Bulunan tek bir öğe: bir dosya ya da bir klasör (içindeki her şey dahil). */
class Junk(val cat: JunkCat, val file: File, val size: Long, val count: Int, val isDir: Boolean)

class ScanResult(val items: List<Junk>, val dirs: Int, val files: Int, val cancelled: Boolean)


class DeleteOutcome(val deleted: List<Junk>, val failed: Int, val bytes: Long)

/**
 * Telefon temizliği mantığı (arayüzden bağımsız).
 * Kurallar: Android/ klasörüne ve çöp/geri dönüşüm klasörlerine hiç dokunulmaz; her silmeden önce yol yeniden doğrulanır;
 * hiçbir şey kullanıcı onayı olmadan silinmez (onay arayüzde alınır).
 */
object Cleaner {
    @Volatile var cancelled = false

    private val THUMB_DIRS = setOf(".thumbnails", ".thumbs")
    private val TEMP_DIRS = setOf(".cache", ".tmp", ".temp")
    private val PARTIAL_EXT = setOf("crdownload", "part", "partial", "download", "opdownload")

    fun hasAllFiles(): Boolean = try { Environment.isExternalStorageManager() } catch (e: Exception) { false }

    fun hasUsageAccess(ctx: Context): Boolean = try {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) {
        false
    }

    /** Taranacak depolama alanları (dahili + takılı kart/USB). */
    fun roots(ctx: Context): List<File> {
        val out = ArrayList<File>()
        try {
            val sm = ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager
            for (v in sm.storageVolumes) {
                val d = v.directory ?: continue
                if (v.state == Environment.MEDIA_MOUNTED && d.canRead()) out.add(d)
            }
        } catch (e: Exception) {
        }
        if (out.isEmpty()) out.add(Environment.getExternalStorageDirectory())
        return out
    }

    private fun isSymlink(f: File): Boolean = try { Files.isSymbolicLink(f.toPath()) } catch (e: Exception) { true }

    /** Geri dönüşüm / çöp klasörleri: kullanıcının sildiği ama geri alabileceği dosyalar burada durur, dokunulmaz. */
    private fun isProtectedName(low: String): Boolean =
        low.contains("trash") || low.contains("recycle") || low.contains("lost+found")

    private fun dirStats(d: File): Pair<Long, Int> {
        var size = 0L
        var count = 0
        val stack = ArrayList<File>()
        stack.add(d)
        while (stack.isNotEmpty()) {
            if (cancelled) break
            val x = stack.removeAt(stack.size - 1)
            val kids = try { x.listFiles() } catch (e: Exception) { null } ?: continue
            for (k in kids) {
                if (isSymlink(k)) continue
                if (k.isDirectory) stack.add(k) else {
                    size += k.length()
                    count++
                }
            }
        }
        return Pair(size, count)
    }

    private fun dirJunk(cat: JunkCat, f: File, out: MutableList<Junk>) {
        val st = dirStats(f)
        if (st.first > 0L) out.add(Junk(cat, f, st.first, st.second, true))
    }

    private fun fileCat(low: String): JunkCat? {
        val ext = low.substringAfterLast('.', "")
        return when {
            ext == "tmp" || ext == "temp" -> JunkCat.TEMP
            ext == "log" -> JunkCat.LOGS
            ext in PARTIAL_EXT -> JunkCat.PARTIAL
            ext == "apk" -> JunkCat.APK
            else -> null
        }
    }

    /**
     * Depolamayı gezip gereksiz dosyaları listeler. Hiçbir şey silmez. [progress]: (klasör, dosya) sayıları.
     * Çağıran, taramayı başlatmadan önce [cancelled] bayrağını kendisi sıfırlar (iptal isteği kaybolmasın diye).
     */
    fun scan(roots: List<File>, progress: (Int, Int) -> Unit): ScanResult {
        val found = ArrayList<Junk>()
        var dirs = 0
        var files = 0
        var last = System.currentTimeMillis()
        for (root in roots) {
            val rootPath = root.absolutePath
            val stack = ArrayList<File>()
            stack.add(root)
            while (stack.isNotEmpty()) {
                if (cancelled) return ScanResult(found, dirs, files, true)
                val dir = stack.removeAt(stack.size - 1)
                dirs++
                val kids = try { dir.listFiles() } catch (e: Exception) { null } ?: continue
                for (f in kids) {
                    val name = f.name
                    val low = name.lowercase()
                    if (f.isDirectory) {
                        if (isSymlink(f)) continue
                        if (dir.absolutePath == rootPath && name == "Android") continue
                        if (isProtectedName(low)) continue
                        if (low in THUMB_DIRS) {
                            dirJunk(JunkCat.THUMBS, f, found)
                            continue
                        }
                        if (low in TEMP_DIRS) {
                            dirJunk(JunkCat.TEMP, f, found)
                            continue
                        }
                        stack.add(f)
                    } else if (f.isFile) {
                        files++
                        if (low.startsWith(".trashed")) continue
                        val c = fileCat(low)
                        if (c != null) {
                            val len = f.length()
                            if (len > 0L) found.add(Junk(c, f, len, 1, false))
                        }
                    }
                }
                val now = System.currentTimeMillis()
                if (now - last > 250L) {
                    last = now
                    progress(dirs, files)
                }
            }
        }
        progress(dirs, files)
        return ScanResult(found, dirs, files, false)
    }

    // ---------- silme ----------

    /** Silmeden hemen önce yol yeniden doğrulanır: kök dışı, Android/ içi, çöp klasörü ya da beklenen türde olmayan öğe silinmez. */
    private fun allowed(roots: List<File>, j: Junk): Boolean {
        val f = j.file
        val canon = try { f.canonicalPath } catch (e: Exception) { return false }
        var rel: String? = null
        for (r in roots) {
            val rc = try { r.canonicalPath } catch (e: Exception) { continue }
            if (canon.startsWith("$rc/")) {
                rel = canon.substring(rc.length + 1)
                break
            }
        }
        if (rel == null || rel.isEmpty()) return false
        if (rel == "Android" || rel.startsWith("Android/")) return false
        val parts = rel.split('/')
        for (p in parts) if (isProtectedName(p.lowercase())) return false
        val low = f.name.lowercase()
        if (isSymlink(f)) return false
        return when (j.cat) {
            JunkCat.THUMBS -> j.isDir && f.isDirectory && low in THUMB_DIRS
            JunkCat.TEMP -> if (j.isDir) f.isDirectory && low in TEMP_DIRS else f.isFile && fileCat(low) == JunkCat.TEMP
            JunkCat.LOGS -> f.isFile && fileCat(low) == JunkCat.LOGS
            JunkCat.PARTIAL -> f.isFile && fileCat(low) == JunkCat.PARTIAL
            JunkCat.APK -> f.isFile && fileCat(low) == JunkCat.APK
        }
    }

    fun delete(roots: List<File>, items: List<Junk>): DeleteOutcome {
        val ok = ArrayList<Junk>()
        var failed = 0
        var bytes = 0L
        for (j in items) {
            var good = false
            try {
                if (allowed(roots, j)) {
                    if (j.isDir) j.file.deleteRecursively() else j.file.delete()
                    good = !j.file.exists()
                }
            } catch (e: Exception) {
            }
            if (good) {
                ok.add(j)
                bytes += j.size
            } else {
                failed++
            }
        }
        return DeleteOutcome(ok, failed, bytes)
    }

    // ---------- uygulamanın kendi önbelleği ----------

    /** Bir klasörün (içindekilerle birlikte) toplam boyutu ve dosya sayısı. */
    fun dirSizeCount(f: File?): Pair<Long, Int> {
        if (f == null || !f.exists()) return Pair(0L, 0)
        var size = 0L
        var count = 0
        val stack = ArrayList<File>()
        stack.add(f)
        while (stack.isNotEmpty()) {
            val x = stack.removeAt(stack.size - 1)
            if (x.isDirectory) {
                val kids = try { x.listFiles() } catch (e: Exception) { null } ?: continue
                for (k in kids) stack.add(k)
            } else {
                size += x.length()
                count++
            }
        }
        return Pair(size, count)
    }

    private fun ownCacheStats(ctx: Context): Pair<Long, Int> {
        val a = dirSizeCount(ctx.cacheDir)
        val b = dirSizeCount(ctx.externalCacheDir)
        return Pair(a.first + b.first, a.second + b.second)
    }

    fun ownCacheSize(ctx: Context): Long = ownCacheStats(ctx).first

    /** Kendi önbellek klasörlerimizin içini boşaltır (klasörün kendisi kalır). (silinen bayt, silinen dosya) döndürür. */
    fun clearOwnCache(ctx: Context): Pair<Long, Int> {
        val before = ownCacheStats(ctx)
        for (d in listOfNotNull(ctx.cacheDir, ctx.externalCacheDir)) {
            try {
                val kids = d.listFiles() ?: continue
                for (k in kids) k.deleteRecursively()
            } catch (e: Exception) {
            }
        }
        val after = ownCacheStats(ctx)
        return Pair(maxOf(0L, before.first - after.first), maxOf(0, before.second - after.second))
    }

    // ---------- diğer uygulamaların önbelleği (sadece okunur) ----------

    /**
     * HER uygulamanın önbellek boyutu (büyükten küçüğe) — yalnızca önbellek, uygulama verisi değil.
     * Kullanım erişimi izni gerekir. Android, başka uygulamanın önbelleğini silmeye izin vermez; burada sadece okunur.
     */
    fun queryAppCaches(ctx: Context): AppCacheScan {
        val out = ArrayList<AppCache>()
        var checked = 0
        var denied = 0
        try {
            val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            val pm = ctx.packageManager
            val me = Process.myUserHandle()
            for (ai: ApplicationInfo in pm.getInstalledApplications(0)) {
                if (ai.packageName == ctx.packageName) continue
                checked++
                try {
                    val st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, me)
                    val c = st.cacheBytes
                    if (c > 0L) {
                        val sys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        out.add(AppCache(ai.packageName, pm.getApplicationLabel(ai).toString(), c, sys))
                    }
                } catch (e: SecurityException) {
                    denied++
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
        }
        out.sortByDescending { it.cache }
        return AppCacheScan(out, checked, denied)
    }
}
