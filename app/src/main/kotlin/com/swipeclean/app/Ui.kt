package com.swipeclean.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.text.TextUtils
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import java.time.Instant
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

const val MP = ViewGroup.LayoutParams.MATCH_PARENT
const val WC = ViewGroup.LayoutParams.WRAP_CONTENT

object C {
    var dark = true
    var BG = 0xFF0B0D12.toInt()
    var CARD = 0xFF151823.toInt()
    var SURFACE = 0xFF171A24.toInt()
    var SURFACE2 = 0xFF232736.toInt()
    var TEXT = 0xFFF3F4F8.toInt()
    var TEXT2 = 0xFF9AA1B5.toInt()
    val GREEN = 0xFF34D399.toInt()
    val ROSE = 0xFFF43F5E.toInt()
    val AMBER = 0xFFFBBF24.toInt()
    val VIOLET = 0xFF6D4CFF.toInt()
    val BLUE = 0xFF2F80FF.toInt()
    val PINK = 0xFFFF5C8A.toInt()

    /** Dolu "sil" düğmesi: üstüne beyaz yazı okunur (kontrast 4.7). */
    val ROSE_D = 0xFFE11D48.toInt()

    /** Yeşil / sarı dolu düğmelerin üstündeki koyu yazı. */
    val INK_ON_GREEN = 0xFF06251A.toInt()
    val INK_ON_AMBER = 0xFF1A1300.toInt()

    /** Vurgu rengini, yazı/ikon olarak kullanılacaksa temaya göre okunur bir tona çevirir. */
    fun ink(c: Int): Int {
        // koyu zeminde saf mor yazı 3,5:1 kalıyor; açık tonu 6:1'in üstünde
        if (dark) return if (c == VIOLET) 0xFFA18BFF.toInt() else c
        return when (c) {
            GREEN -> 0xFF047857.toInt()
            ROSE -> 0xFFBE123C.toInt()
            AMBER -> 0xFFB45309.toInt()
            VIOLET -> 0xFF5B3DF5.toInt()
            BLUE -> 0xFF1D4ED8.toInt()
            PINK -> 0xFFDB2777.toInt()
            else -> c
        }
    }

    /** Tema renklerini koyu / açık olarak ayarla (ekran kurulmadan önce çağrılır). */
    fun set(dark: Boolean) {
        this.dark = dark
        if (dark) {
            BG = 0xFF0B0D12.toInt()
            CARD = 0xFF151823.toInt()
            SURFACE = 0xFF171A24.toInt()
            SURFACE2 = 0xFF232736.toInt()
            TEXT = 0xFFF3F4F8.toInt()
            TEXT2 = 0xFF9AA1B5.toInt()
        } else {
            BG = 0xFFF3F4F9.toInt()
            CARD = 0xFFFFFFFF.toInt()
            SURFACE = 0xFFFFFFFF.toInt()
            SURFACE2 = 0xFFE6E8F0.toInt()
            TEXT = 0xFF14161F.toInt()
            TEXT2 = 0xFF565D72.toInt()
        }
    }
}

enum class Act(val label: String, val color: Int, val state: Int) {
    KEEP("SAKLA", C.GREEN, ST_KEEP),
    DELETE("SİL", C.ROSE, ST_DELETE),
    LATER("SONRA", C.AMBER, ST_LATER),
    FAV("FAVORİ", C.PINK, ST_KEEP)
}

// ---------- küçük yardımcılar ----------

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun rr(color: Int, radius: Float, stroke: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.cornerRadius = radius
    g.setColor(color)
    if (strokeW > 0) g.setStroke(strokeW, stroke)
    return g
}

fun circle(color: Int, stroke: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.OVAL
    g.setColor(color)
    if (strokeW > 0) g.setStroke(strokeW, stroke)
    return g
}

fun View.roundClip(radius: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
    }
    clipToOutline = true
}

fun View.press() {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }
        false
    }
}

fun Context.label(text: String, sp: Float, color: Int, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    t.setTextColor(color)
    if (bold) t.typeface = Typeface.DEFAULT_BOLD
    t.includeFontPadding = false
    return t
}

fun Context.button(text: String, bg: Int, fg: Int): TextView {
    val t = label(text, 15f, fg, true)
    t.gravity = Gravity.CENTER
    t.setPadding(dp(18), dp(15), dp(18), dp(15))
    t.background = rr(bg, dpf(26f))
    t.isClickable = true
    t.press()
    return t
}

fun fmtSize(ctx: Context, b: Long): String = Formatter.formatShortFileSize(ctx, b)

private val TR: Locale = Locale.forLanguageTag("tr-TR")

private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", TR)

fun fmtDate(ms: Long): String =
    try { dateFmt.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())) } catch (e: Exception) { "" }

fun fmtDur(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

fun monthTitle(key: Int): String {
    val loc = TR
    val name = Month.of(key % 100).getDisplayName(TextStyle.FULL_STANDALONE, loc)
    return name.replaceFirstChar { it.titlecase(loc) } + " " + (key / 100)
}

fun sortTitle(s: Sort): String = when (s) {
    Sort.MONTH -> "Aylar"
    Sort.ALBUM -> "Albümler"
    Sort.BIG -> "Büyükten küçüğe"
    Sort.NEW -> "Yeniden eskiye"
    Sort.OLD -> "Eskiden yeniye"
    Sort.TYPE -> "Türe göre"
}

fun loadInto(iv: ImageView, m: Media, fit: Boolean) {
    iv.scaleType = if (fit) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
    var rb = Glide.with(iv.context.applicationContext).load(m.uri).diskCacheStrategy(DiskCacheStrategy.NONE)
    if (m.isVideo) rb = rb.frame(500000L)
    rb = if (fit) rb.fitCenter() else rb.centerCrop()
    rb.into(iv)
}

fun clearImg(iv: ImageView) {
    try { Glide.with(iv.context.applicationContext).clear(iv) } catch (e: Exception) { }
}

// ---------- ikonlar (resimsiz, çizerek) ----------

enum class Ico {
    BACK, CLOSE, CHECK, UNDO, CLOCK, MORE, SOUND, MUTE, TRASH, HEART, INFO, PLAY, PAUSE, SHARE, OPEN, ZOOM, FLAME, MIC, MICOFF, PEOPLE,
    GRID, SPARK, CHART, CHEVRON, PHONE, SLIDERS, FOLDER, LOCK
}

class IconView(ctx: Context, var ico: Ico, var tint: Int = C.TEXT) : View(ctx) {
    var filled = false

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()

    init {
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
    }

    fun set(i: Ico, color: Int) {
        ico = i
        tint = color
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val aw = (width - paddingLeft - paddingRight).toFloat()
        val ah = (height - paddingTop - paddingBottom).toFloat()
        val s = minOf(aw, ah)
        if (s <= 0f) return
        val u = s / 24f
        c.save()
        c.translate(paddingLeft + (aw - s) / 2f, paddingTop + (ah - s) / 2f)
        p.color = tint
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.2f * u

        fun ln(x1: Float, y1: Float, x2: Float, y2: Float) = c.drawLine(x1 * u, y1 * u, x2 * u, y2 * u, p)

        fun speaker() {
            path.reset()
            path.moveTo(4f * u, 9.5f * u)
            path.lineTo(8f * u, 9.5f * u)
            path.lineTo(13f * u, 5.5f * u)
            path.lineTo(13f * u, 18.5f * u)
            path.lineTo(8f * u, 14.5f * u)
            path.lineTo(4f * u, 14.5f * u)
            path.close()
            c.drawPath(path, p)
        }

        when (ico) {
            Ico.BACK -> {
                ln(15f, 5f, 8f, 12f)
                ln(8f, 12f, 15f, 19f)
            }
            Ico.CLOSE -> {
                ln(6f, 6f, 18f, 18f)
                ln(18f, 6f, 6f, 18f)
            }
            Ico.CHECK -> {
                ln(4.5f, 12.5f, 9.5f, 17.5f)
                ln(9.5f, 17.5f, 19.5f, 7f)
            }
            Ico.UNDO -> {
                box.set(5f * u, 6f * u, 19f * u, 20f * u)
                c.drawArc(box, 225f, 270f, false, p)
                val a = Math.toRadians(225.0)
                val cx = 12f * u
                val cy = 13f * u
                val r = 7f * u
                val tx = cx + r * cos(a).toFloat()
                val ty = cy + r * sin(a).toFloat()
                // yay saat yönünde çiziliyor; ok ucu başlangıçta, saat yönünün tersine bakıyor
                val bx = -sin(a).toFloat()
                val by = cos(a).toFloat()
                val len = 6f * u
                for (sign in intArrayOf(-1, 1)) {
                    val t = Math.toRadians(35.0 * sign)
                    val rx = bx * cos(t).toFloat() - by * sin(t).toFloat()
                    val ry = bx * sin(t).toFloat() + by * cos(t).toFloat()
                    c.drawLine(tx, ty, tx + rx * len, ty + ry * len, p)
                }
            }
            Ico.CLOCK -> {
                c.drawCircle(12f * u, 12f * u, 8.5f * u, p)
                ln(12f, 7f, 12f, 12f)
                ln(12f, 12f, 15.5f, 14f)
            }
            Ico.MORE -> {
                p.style = Paint.Style.FILL
                c.drawCircle(12f * u, 5f * u, 1.9f * u, p)
                c.drawCircle(12f * u, 12f * u, 1.9f * u, p)
                c.drawCircle(12f * u, 19f * u, 1.9f * u, p)
            }
            Ico.SOUND -> {
                speaker()
                box.set(9f * u, 8f * u, 17f * u, 16f * u)
                c.drawArc(box, -50f, 100f, false, p)
                box.set(6f * u, 5f * u, 20f * u, 19f * u)
                c.drawArc(box, -50f, 100f, false, p)
            }
            Ico.MUTE -> {
                speaker()
                ln(16f, 9.5f, 21f, 14.5f)
                ln(21f, 9.5f, 16f, 14.5f)
            }
            Ico.HEART -> {
                path.reset()
                path.moveTo(12f * u, 20f * u)
                path.cubicTo(4f * u, 14.5f * u, 3f * u, 9f * u, 6.5f * u, 6.5f * u)
                path.cubicTo(9f * u, 4.8f * u, 11f * u, 6f * u, 12f * u, 8f * u)
                path.cubicTo(13f * u, 6f * u, 15f * u, 4.8f * u, 17.5f * u, 6.5f * u)
                path.cubicTo(21f * u, 9f * u, 20f * u, 14.5f * u, 12f * u, 20f * u)
                path.close()
                if (filled) p.style = Paint.Style.FILL_AND_STROKE
                c.drawPath(path, p)
            }
            Ico.INFO -> {
                c.drawCircle(12f * u, 12f * u, 9f * u, p)
                ln(12f, 11f, 12f, 16.5f)
                p.style = Paint.Style.FILL
                c.drawCircle(12f * u, 7.9f * u, 1.3f * u, p)
            }
            Ico.PLAY -> {
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(8f * u, 5f * u)
                path.lineTo(19f * u, 12f * u)
                path.lineTo(8f * u, 19f * u)
                path.close()
                c.drawPath(path, p)
            }
            Ico.PAUSE -> {
                p.style = Paint.Style.FILL
                box.set(6.5f * u, 5f * u, 10f * u, 19f * u)
                c.drawRoundRect(box, u, u, p)
                box.set(14f * u, 5f * u, 17.5f * u, 19f * u)
                c.drawRoundRect(box, u, u, p)
            }
            Ico.SHARE -> {
                c.drawCircle(18f * u, 5.5f * u, 2.6f * u, p)
                c.drawCircle(6f * u, 12f * u, 2.6f * u, p)
                c.drawCircle(18f * u, 18.5f * u, 2.6f * u, p)
                ln(8.2f, 10.8f, 15.8f, 6.7f)
                ln(8.2f, 13.2f, 15.8f, 17.3f)
            }
            Ico.OPEN -> {
                path.reset()
                path.moveTo(14f * u, 5f * u)
                path.lineTo(5f * u, 5f * u)
                path.lineTo(5f * u, 19f * u)
                path.lineTo(19f * u, 19f * u)
                path.lineTo(19f * u, 10f * u)
                c.drawPath(path, p)
                ln(11f, 13f, 19f, 5f)
                ln(14f, 5f, 19f, 5f)
                ln(19f, 5f, 19f, 10f)
            }
            Ico.ZOOM -> {
                c.drawCircle(10.5f * u, 10.5f * u, 6.5f * u, p)
                ln(15.3f, 15.3f, 20f, 20f)
                ln(8f, 10.5f, 13f, 10.5f)
                ln(10.5f, 8f, 10.5f, 13f)
            }
            Ico.FLAME -> {
                path.reset()
                path.moveTo(12f * u, 3f * u)
                path.cubicTo(13f * u, 7.5f * u, 18f * u, 9.5f * u, 18f * u, 15f * u)
                path.cubicTo(18f * u, 18.5f * u, 15.5f * u, 21f * u, 12f * u, 21f * u)
                path.cubicTo(8.5f * u, 21f * u, 6f * u, 18.5f * u, 6f * u, 15f * u)
                path.cubicTo(6f * u, 12.5f * u, 7.5f * u, 11f * u, 8.5f * u, 9.5f * u)
                path.cubicTo(9.5f * u, 11f * u, 10.5f * u, 11.5f * u, 11f * u, 11f * u)
                path.cubicTo(11.8f * u, 9f * u, 11f * u, 5.5f * u, 12f * u, 3f * u)
                path.close()
                if (filled) p.style = Paint.Style.FILL_AND_STROKE
                c.drawPath(path, p)
            }
            Ico.MIC, Ico.MICOFF -> {
                box.set(9f * u, 3.5f * u, 15f * u, 14f * u)
                c.drawRoundRect(box, 3f * u, 3f * u, p)
                box.set(5.5f * u, 8f * u, 18.5f * u, 18f * u)
                c.drawArc(box, 0f, 180f, false, p)
                ln(12f, 18f, 12f, 21f)
                ln(9f, 21f, 15f, 21f)
                if (ico == Ico.MICOFF) ln(4f, 4f, 20f, 20f)
            }
            Ico.PEOPLE -> {
                c.drawCircle(9f * u, 8f * u, 3.2f * u, p)
                box.set(3f * u, 13f * u, 15f * u, 25f * u)
                c.drawArc(box, 200f, 140f, false, p)
                c.drawCircle(17f * u, 9f * u, 2.6f * u, p)
                box.set(14f * u, 13.5f * u, 22f * u, 21.5f * u)
                c.drawArc(box, 215f, 110f, false, p)
            }
            Ico.GRID -> {
                for (gx in floatArrayOf(4f, 13.5f)) for (gy in floatArrayOf(4f, 13.5f)) {
                    box.set(gx * u, gy * u, (gx + 6.5f) * u, (gy + 6.5f) * u)
                    c.drawRoundRect(box, 1.8f * u, 1.8f * u, p)
                }
            }
            Ico.SPARK -> {
                path.reset()
                path.moveTo(12f * u, 3f * u)
                path.cubicTo(12.8f * u, 8.2f * u, 15.8f * u, 11.2f * u, 21f * u, 12f * u)
                path.cubicTo(15.8f * u, 12.8f * u, 12.8f * u, 15.8f * u, 12f * u, 21f * u)
                path.cubicTo(11.2f * u, 15.8f * u, 8.2f * u, 12.8f * u, 3f * u, 12f * u)
                path.cubicTo(8.2f * u, 11.2f * u, 11.2f * u, 8.2f * u, 12f * u, 3f * u)
                path.close()
                if (filled) p.style = Paint.Style.FILL_AND_STROKE
                c.drawPath(path, p)
            }
            Ico.CHART -> {
                ln(6f, 20f, 6f, 13f)
                ln(12f, 20f, 12f, 5f)
                ln(18f, 20f, 18f, 9f)
            }
            Ico.CHEVRON -> {
                ln(9f, 5f, 16f, 12f)
                ln(16f, 12f, 9f, 19f)
            }
            Ico.PHONE -> {
                box.set(7f * u, 3f * u, 17f * u, 21f * u)
                c.drawRoundRect(box, 2.5f * u, 2.5f * u, p)
                ln(10.5f, 18f, 13.5f, 18f)
            }
            Ico.SLIDERS -> {
                ln(4f, 7f, 7f, 7f)
                ln(12f, 7f, 20f, 7f)
                c.drawCircle(9.5f * u, 7f * u, 2.5f * u, p)
                ln(4f, 17f, 12f, 17f)
                ln(17f, 17f, 20f, 17f)
                c.drawCircle(14.5f * u, 17f * u, 2.5f * u, p)
            }
            Ico.FOLDER -> {
                path.reset()
                path.moveTo(3f * u, 7f * u)
                path.lineTo(3f * u, 18.5f * u)
                path.quadTo(3f * u, 19.5f * u, 4f * u, 19.5f * u)
                path.lineTo(20f * u, 19.5f * u)
                path.quadTo(21f * u, 19.5f * u, 21f * u, 18.5f * u)
                path.lineTo(21f * u, 9f * u)
                path.quadTo(21f * u, 8f * u, 20f * u, 8f * u)
                path.lineTo(11.5f * u, 8f * u)
                path.lineTo(9.5f * u, 5.5f * u)
                path.lineTo(4f * u, 5.5f * u)
                path.quadTo(3f * u, 5.5f * u, 3f * u, 6.5f * u)
                path.close()
                c.drawPath(path, p)
            }
            Ico.LOCK -> {
                box.set(5.5f * u, 10.5f * u, 18.5f * u, 20.5f * u)
                c.drawRoundRect(box, 2.5f * u, 2.5f * u, p)
                box.set(8f * u, 4f * u, 16f * u, 13f * u)
                c.drawArc(box, 180f, 180f, false, p)
                ln(8f, 8.5f, 8f, 10.5f)
                ln(16f, 8.5f, 16f, 10.5f)
            }
            Ico.TRASH -> {
                ln(5f, 7f, 19f, 7f)
                ln(9f, 7f, 9f, 5f)
                ln(9f, 5f, 15f, 5f)
                ln(15f, 5f, 15f, 7f)
                path.reset()
                path.moveTo(7f * u, 7f * u)
                path.lineTo(8f * u, 19f * u)
                path.lineTo(16f * u, 19f * u)
                path.lineTo(17f * u, 7f * u)
                c.drawPath(path, p)
                ln(10.5f, 10.5f, 10.5f, 16f)
                ln(13.5f, 10.5f, 13.5f, 16f)
            }
        }
        c.restore()
    }
}

// ---------- video (TextureView: kart döndürülünce de doğru görünür) ----------

class VideoTexture(ctx: Context) : TextureView(ctx), TextureView.SurfaceTextureListener {
    private var mp: MediaPlayer? = null
    private var surface: Surface? = null
    private var uri: Uri? = null
    private var muted = true
    private var userPaused = false
    private var vw = 0
    private var vh = 0
    var onFirstFrame: (() -> Unit)? = null

    init {
        surfaceTextureListener = this
    }

    fun play(u: Uri, mute: Boolean) {
        uri = u
        muted = mute
        if (isAvailable) start()
    }

    private fun start() {
        stopPlayer()
        val st = surfaceTexture ?: return
        val u = uri ?: return
        val sf = Surface(st)
        surface = sf
        val p = MediaPlayer()
        mp = p
        try {
            p.setDataSource(context, u)
            p.setSurface(sf)
            p.isLooping = true
            val v = if (muted) 0f else 1f
            p.setVolume(v, v)
            p.setOnPreparedListener { m -> if (!userPaused) m.start() }
            p.setOnVideoSizeChangedListener { _, w, h ->
                vw = w
                vh = h
                requestLayout()
            }
            p.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) onFirstFrame?.invoke()
                false
            }
            p.setOnErrorListener { _, _, _ -> true }
            p.prepareAsync()
        } catch (e: Exception) {
            stopPlayer()
        }
    }

    fun setMuted(m: Boolean) {
        muted = m
        try {
            val v = if (m) 0f else 1f
            mp?.setVolume(v, v)
        } catch (e: Exception) { }
    }

    fun pause() {
        try { if (mp?.isPlaying == true) mp?.pause() } catch (e: Exception) { }
    }

    fun resume() {
        try { if (!userPaused) mp?.start() } catch (e: Exception) { }
    }

    fun toggle() {
        userPaused = !userPaused
        if (userPaused) pause() else resume()
    }

    fun durationMs(): Int = try { mp?.duration ?: 0 } catch (e: Exception) { 0 }

    fun positionMs(): Int = try { mp?.currentPosition ?: 0 } catch (e: Exception) { 0 }

    fun seekTo(ms: Int) {
        try { mp?.seekTo(ms) } catch (e: Exception) { }
    }

    fun isPlayingNow(): Boolean = try { mp?.isPlaying == true } catch (e: Exception) { false }

    private fun stopPlayer() {
        try { mp?.setOnPreparedListener(null) } catch (e: Exception) { }
        try { mp?.release() } catch (e: Exception) { }
        mp = null
        try { surface?.release() } catch (e: Exception) { }
        surface = null
    }

    fun release() {
        stopPlayer()
        onFirstFrame = null
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        if (uri != null && mp == null) start()
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        stopPlayer()
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = MeasureSpec.getSize(wSpec)
        val maxH = MeasureSpec.getSize(hSpec)
        if (vw <= 0 || vh <= 0) {
            setMeasuredDimension(maxW, maxH)
            return
        }
        val sc = minOf(maxW.toFloat() / vw, maxH.toFloat() / vh)
        setMeasuredDimension((vw * sc).toInt(), (vh * sc).toInt())
    }
}
