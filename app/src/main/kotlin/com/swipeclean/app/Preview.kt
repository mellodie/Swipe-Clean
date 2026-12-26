package com.swipeclean.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import java.util.WeakHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Glide yüklemeyi başaramayınca [onFail] çalışır (yedek yola geçmek için).
 *
 * DİKKAT: Aşağıdaki imzalar Glide 4.16.0'daki [RequestListener] ile BİREBİR aynı olmalı.
 * Glide, bazı parametreleri "boş olamaz" (@NonNull) diye işaretler; Kotlin'de bunlar `Drawable`,
 * `Any`, `DataSource`, `Target<Drawable>` diye (soru işaretsiz) yazılır. Soru işareti koyarsak
 * "overrides nothing" hatasıyla derleme kırılır (ara3'te tam bu yüzden GitHub'da kırıldı).
 */
private class FailListener(private val onFail: () -> Unit) : RequestListener<Drawable> {
    override fun onLoadFailed(
        e: GlideException?, model: Any?, target: Target<Drawable>, isFirstResource: Boolean
    ): Boolean {
        onFail()
        return true // true: Glide kendi hata işini yapmasın, yedek yola biz geçiyoruz
    }

    override fun onResourceReady(
        resource: Drawable, model: Any, target: Target<Drawable>?, dataSource: DataSource, isFirstResource: Boolean
    ): Boolean = false // false: Glide resmi normal şekilde gösterir
}

/**
 * Önizleme yükleyici. Önce Glide dener; olmazsa sırayla yedek yollar denenir:
 *   1) Android'in kendi küçük resim üreticisi (ContentResolver.loadThumbnail)
 *   2) ImageDecoder (HEIF / AVIF / WebP gibi biçimler)
 *   3) Video için birkaç farklı zamandan kare, ya da dosyadaki kapak resmi
 * Hiçbiri olmazsa siyah ekran yerine "Önizleme yok" kutusu gösterilir.
 */
object Preview {
    private val pool: ExecutorService = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val tokens = WeakHashMap<ImageView, Any>()
    private val cache = object : LruCache<String, Bitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** Izgara hücresi ya da kart için resmi yükler. [fit]: sığdır (kart) / kırp (ızgara). */
    fun load(iv: ImageView, m: Media, fit: Boolean) {
        iv.scaleType = if (fit) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        val token = Any()
        tokens[iv] = token
        val px = if (fit) 1600 else 640
        val key = m.uri.toString() + "|" + m.modified + "|" + px
        val hit = cache.get(key)
        if (hit != null) {
            iv.setImageBitmap(hit)
            return
        }
        val ctx = iv.context.applicationContext
        var rb = Glide.with(ctx).load(m.uri).diskCacheStrategy(DiskCacheStrategy.NONE)
        if (m.isVideo) rb = rb.frame(500000L)
        rb = if (fit) rb.fitCenter() else rb.centerCrop()
        rb.listener(FailListener { fallback(iv, m, px, key, token) }).into(iv)
    }

    /**
     * Tam ekran görüntüleyici için büyük resim. Hiçbir yol işe yaramazsa [onFail] çağrılır
     * (ekran siyah kalmasın diye üst katman mesaj gösterir).
     */
    fun loadLarge(iv: ImageView, m: Media, onFail: () -> Unit) {
        val token = Any()
        tokens[iv] = token
        val ctx = iv.context.applicationContext
        Glide.with(ctx).load(m.uri)
            .diskCacheStrategy(DiskCacheStrategy.NONE)
            .downsample(com.bumptech.glide.load.resource.bitmap.DownsampleStrategy.AT_MOST)
            .override(2400, 2400)
            .listener(FailListener {
                pool.execute {
                    val bmp = try { decode(ctx, m, 2400) } catch (t: Throwable) { null }
                    main.post {
                        if (tokens[iv] === token) {
                            if (bmp != null) iv.setImageBitmap(bmp) else onFail()
                        }
                    }
                }
            })
            .into(iv)
    }

    fun cancel(iv: ImageView) {
        tokens.remove(iv)
    }

    private fun fallback(iv: ImageView, m: Media, px: Int, key: String, token: Any) {
        val ctx = iv.context.applicationContext
        pool.execute {
            val bmp = try { decode(ctx, m, px) } catch (t: Throwable) { null }
            main.post {
                if (tokens[iv] === token) {
                    if (bmp != null) {
                        cache.put(key, bmp)
                        iv.setImageBitmap(bmp)
                    } else {
                        iv.setImageDrawable(NoPreview(formatLabel(m), tr("Önizleme yok")))
                    }
                }
            }
        }
    }

    /** Arka planda çağrılır. Bulamazsa null. */
    fun decode(ctx: Context, m: Media, px: Int): Bitmap? {
        val cr = ctx.contentResolver
        try {
            return cr.loadThumbnail(m.uri, Size(px, px), null)
        } catch (t: Throwable) {
        }
        if (m.isVideo) return videoFrame(ctx, m, px)
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, m.uri)) { dec, info, _ ->
                val big = maxOf(info.size.width, info.size.height)
                if (big > px) dec.setTargetSampleSize(big / px)
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (t: Throwable) {
        }
        return null
    }

    private fun videoFrame(ctx: Context, m: Media, px: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, m.uri)
            val times = longArrayOf(500000L, 0L, maxOf(0L, m.duration) * 500L, 1500000L)
            for (t in times) {
                try {
                    val b = r.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (b != null) return scaleDown(b, px)
                } catch (e: Throwable) {
                }
            }
            val pic = r.embeddedPicture
            if (pic != null) {
                val b = BitmapFactory.decodeByteArray(pic, 0, pic.size)
                if (b != null) return scaleDown(b, px)
            }
        } catch (e: Throwable) {
        } finally {
            try { r.release() } catch (e: Throwable) { }
        }
        return null
    }

    private fun scaleDown(b: Bitmap, px: Int): Bitmap {
        val big = maxOf(b.width, b.height)
        if (big <= px * 3 / 2) return b
        val s = px.toFloat() / big
        val out = Bitmap.createScaledBitmap(b, maxOf(1, (b.width * s).toInt()), maxOf(1, (b.height * s).toInt()), true)
        if (out !== b) b.recycle()
        return out
    }

    /** "HEIC", "AVI" gibi kısa biçim adı: önce dosya uzantısı, yoksa MIME türü. */
    fun formatLabel(m: Media): String {
        val ext = m.name.substringAfterLast('.', "").uppercase()
        return if (ext.isNotEmpty() && ext.length <= 5) ext else m.format.take(6)
    }
}

/** Önizleme üretilemeyen dosyalar için: koyu zemin, ortada biçim adı ve altında kısa not. */
class NoPreview(private val label: String, private val caption: String) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        p.style = Paint.Style.FILL
        p.color = 0xFF1B1F2B.toInt()
        c.drawRect(b, p)
        val s = minOf(b.width(), b.height()).toFloat()
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = s * 0.16f
        p.color = 0xFFB8BED0.toInt()
        c.drawText(label, b.exactCenterX(), b.exactCenterY(), p)
        if (s >= 200f) {
            p.typeface = Typeface.DEFAULT
            p.textSize = s * 0.07f
            p.color = 0xFF8D94A8.toInt()
            c.drawText(caption, b.exactCenterX(), b.exactCenterY() + s * 0.14f, p)
        }
    }

    override fun setAlpha(alpha: Int) {
        p.alpha = alpha
    }

    override fun setColorFilter(cf: ColorFilter?) {
        p.colorFilter = cf
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
