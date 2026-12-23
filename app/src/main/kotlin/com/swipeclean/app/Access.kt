package com.swipeclean.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Uygulamanın gerçekte hangi erişimlere sahip olduğu (tahmin değil, sistemin cevabı). */
object Access {
    private const val P_IMG = "android.permission.READ_MEDIA_IMAGES"
    private const val P_VID = "android.permission.READ_MEDIA_VIDEO"
    private const val P_SEL = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
    private const val P_EXT = "android.permission.READ_EXTERNAL_STORAGE"

    private fun granted(c: Context, p: String): Boolean = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** "Tüm dosyalara erişim" özel izni. */
    fun manager(): Boolean = Cleaner.hasAllFiles()

    /** Bütün fotoğraf ve videoları görebiliyor muyuz? Kısıtlı ("seçili fotoğraflar") erişimde false. */
    fun fullMedia(c: Context): Boolean {
        if (manager()) return true
        return if (Build.VERSION.SDK_INT >= 33) granted(c, P_IMG) && granted(c, P_VID) else granted(c, P_EXT)
    }

    /** Erişim var ama kısıtlı mı? */
    fun partialOnly(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33 || fullMedia(c)) return false
        return granted(c, P_IMG) || granted(c, P_VID) || (Build.VERSION.SDK_INT >= 34 && granted(c, P_SEL))
    }

    /** Uygulamanın izin ayarları sayfasını açar. */
    fun openSettings(c: Context) {
        try {
            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            c.startActivity(i)
        } catch (e: Exception) {
            // ayarlar açılamadıysa yapacak bir şey yok; çağıran taraf kullanıcıyı zaten bilgilendirir
        }
    }
}
