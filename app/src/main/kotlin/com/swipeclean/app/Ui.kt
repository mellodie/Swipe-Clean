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
import android.os.ParcelFileDescriptor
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
import kotlin.math.cos
import kotlin.math.sin

const val MP = ViewGroup.LayoutParams.MATCH_PARENT
const val WC = ViewGroup.LayoutParams.WRAP_CONTENT

object C {
    var dark = true

    /** true: kullanıcının özel teması (Ayarlar > Görünüm > Özel) etkin. */
    var custom = false
    var BG = 0xFF0B0D12.toInt()
    var CARD = 0xFF151823.toInt()
    var SURFACE = 0xFF171A24.toInt()
    var SURFACE2 = 0xFF232736.toInt()
    var TEXT = 0xFFF3F4F8.toInt()
    var TEXT2 = 0xFF9AA1B5.toInt()
    var GREEN = ThemeSpec.DEF_GREEN
    var ROSE = ThemeSpec.DEF_ROSE
    var AMBER = ThemeSpec.DEF_AMBER

    /** Vurgu rengi (düğmeler, seçili sekme, ilerleme). Özel temada geçişli olabilir: o zaman bu, geçişin ortalamasıdır. */
    var VIOLET = ThemeSpec.DEF_VIOLET
    var BLUE = ThemeSpec.DEF_BLUE
    var PINK = ThemeSpec.DEF_PINK

    /** Dolu "sil" düğmesi: üstüne beyaz yazı okunur (kontrast 4.7). */
    var ROSE_D = 0xFFE11D48.toInt()

    /** Yeşil / sarı dolu düğmelerin üstündeki koyu yazı. */
    var INK_ON_GREEN = 0xFF06251A.toInt()
    var INK_ON_AMBER = 0xFF1A1300.toInt()

    /** Vurgu dolgusunun (düğme) üstüne yazılacak renk. */
    var onAccent = Color.WHITE

    /** Özel temada geçişli dolgular; düz ise null. [rr] ve [circle] ilgili rengi görünce bunları kullanır. */
    var bgFill: Fill? = null
    var cardFill: Fill? = null
    var accentFill: Fill? = null

    /** Vurgu rengini, yazı/ikon olarak kullanılacaksa temaya göre okunur bir tona çevirir. */
    fun ink(c: Int): Int {
        if (custom) return Col.readableOn(c, bgStops() + cardStops(), 4.5)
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

    private fun bgStops(): List<Int> = bgFill?.stops() ?: listOf(BG)

    private fun cardStops(): List<Int> = cardFill?.stops() ?: listOf(CARD)

    /** [color] bir geçişli dolgunun temsilci rengiyse o dolguyu döndürür (yoksa null). */
    fun fillFor(color: Int): Fill? {
        if (!custom) return null
        if (color == VIOLET) return accentFill
        if (color == CARD || color == SURFACE) return cardFill
        return null
    }

    private fun resetDefaults() {
        custom = false
        bgFill = null
        cardFill = null
        accentFill = null
        GREEN = ThemeSpec.DEF_GREEN
        ROSE = ThemeSpec.DEF_ROSE
        AMBER = ThemeSpec.DEF_AMBER
        VIOLET = ThemeSpec.DEF_VIOLET
        BLUE = ThemeSpec.DEF_BLUE
        PINK = ThemeSpec.DEF_PINK
        ROSE_D = 0xFFE11D48.toInt()
        INK_ON_GREEN = 0xFF06251A.toInt()
        INK_ON_AMBER = 0xFF1A1300.toInt()
        onAccent = Color.WHITE
    }

    /** Standart temayı koyu / açık olarak ayarla (ekran kurulmadan önce çağrılır). */
    fun set(dark: Boolean) {
        this.dark = dark
        resetDefaults()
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

    /** Kullanıcının özel temasını uygula. */
    fun useSpec(spec: ThemeSpec) {
        val r = ThemeResolve.resolve(spec)
        resetDefaults()
        custom = true
        dark = r.dark
        BG = r.bg
        CARD = r.card
        SURFACE = r.card
        SURFACE2 = r.surface2
        TEXT = r.text
        TEXT2 = r.text2
        GREEN = spec.green
        ROSE = spec.rose
        AMBER = spec.amber
        PINK = spec.pink
        BLUE = spec.blue
        VIOLET = spec.accent.mid()
        ROSE_D = r.roseD
        INK_ON_GREEN = r.inkOnGreen
        INK_ON_AMBER = r.inkOnAmber
        onAccent = r.onAccent
        bgFill = if (spec.bg.gradient) spec.bg else null
        cardFill = if (spec.card.gradient) spec.card else null
        accentFill = if (spec.accent.gradient) spec.accent else null
    }

    /** Ekran arka planı: geçişliyse geçiş, değilse düz renk. */
    fun bgDrawable(): android.graphics.drawable.Drawable {
        val f = bgFill
        return if (f != null) fillDrawable(f, 0f) else android.graphics.drawable.ColorDrawable(BG)
    }
}

/** Sakla / Sil / Sonra bak / Favori eylemleri. Renkler temadan canlı okunur (tema değişince eskimez). */
enum class Act(private val raw: String, val state: Int) {
    KEEP(trKey("SAKLA"), ST_KEEP),
    DELETE(trKey("SİL"), ST_DELETE),
    LATER(trKey("SONRA"), ST_LATER),
    FAV(trKey("FAVORİ"), ST_KEEP);

    val label: String get() = tr(raw)

    val color: Int
        get() = when (this) {
            KEEP -> C.GREEN
            DELETE -> C.ROSE
            LATER -> C.AMBER
            FAV -> C.PINK
        }
}

/** [Fill]'den çizilebilir bir şekil: [radius] köşe yuvarlaklığı (piksel). */
fun fillDrawable(f: Fill, radius: Float, stroke: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.cornerRadius = radius
    applyFill(g, f)
    if (strokeW > 0) g.setStroke(strokeW, stroke)
    return g
}

/** [rr] gibi ama tema geçişini ASLA uygulamaz: seçilen rengi olduğu gibi göstermesi gereken örnek kutuları için. */
fun solidShape(color: Int, radius: Float, stroke: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.cornerRadius = radius
    g.setColor(color)
    if (strokeW > 0) g.setStroke(strokeW, stroke)
    return g
}

fun solidCircle(color: Int, stroke: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.OVAL
    g.setColor(color)
    if (strokeW > 0) g.setStroke(strokeW, stroke)
    return g
}

private val ORIENT = arrayOf(
    GradientDrawable.Orientation.TOP_BOTTOM, GradientDrawable.Orientation.BOTTOM_TOP,
    GradientDrawable.Orientation.LEFT_RIGHT, GradientDrawable.Orientation.RIGHT_LEFT,
    GradientDrawable.Orientation.TL_BR, GradientDrawable.Orientation.TR_BL,
    GradientDrawable.Orientation.BL_TR, GradientDrawable.Orientation.BR_TL
)

fun applyFill(g: GradientDrawable, f: Fill) {
    if (!f.gradient) {
        g.setColor(f.c1)
        return
    }
    g.orientation = ORIENT[f.dir.coerceIn(0, ORIENT.size - 1)]
    g.colors = f.stops().toIntArray()
}

// ---------- küçük yardımcılar ----------

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun rr(color: Int, radius: Float, stroke: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.cornerRadius = radius
    val f = C.fillFor(color)
    if (f != null) applyFill(g, f) else g.setColor(color)
    if (strokeW > 0) g.setStroke(strokeW, stroke)
    return g
}

fun circle(color: Int, stroke: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.OVAL
    val f = C.fillFor(color)
    if (f != null) applyFill(g, f) else g.setColor(color)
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
    // vurgu renginin üstüne hep okunur yazı: özel temada açık renkli vurguda beyaz yazı kaybolmasın
    val t = label(text, 15f, if (bg == C.VIOLET && fg == Color.WHITE) C.onAccent else fg, true)
    t.gravity = Gravity.CENTER
    t.setPadding(dp(18), dp(15), dp(18), dp(15))
    t.background = rr(bg, dpf(26f))
    t.isClickable = true
    t.press()
    return t
}

fun fmtSize(ctx: Context, b: Long): String = Formatter.formatShortFileSize(ctx, b)


fun sortTitle(s: Sort): String = when (s) {
    Sort.MONTH -> tr("Aylar")
    Sort.ALBUM -> tr("Albümler")
    Sort.BIG -> tr("Büyükten küçüğe")
    Sort.NEW -> tr("Yeniden eskiye")
    Sort.OLD -> tr("Eskiden yeniye")
    Sort.TYPE -> tr("Türe göre")
}

/** Resmi yükler; Glide olmazsa yedek yollar devreye girer, hiçbiri olmazsa "Önizleme yok" kutusu gösterilir. */
fun loadInto(iv: ImageView, m: Media, fit: Boolean) = Preview.load(iv, m, fit)

fun clearImg(iv: ImageView) {
    Preview.cancel(iv)
    try { Glide.with(iv.context.applicationContext).clear(iv) } catch (e: Exception) { }
}

// ---------- ikonlar (resimsiz, çizerek) ----------

enum class Ico {
    BACK, CLOSE, CHECK, UNDO, CLOCK, MORE, SOUND, MUTE, TRASH, HEART, INFO, PLAY, PAUSE, SHARE, OPEN, ZOOM, FLAME, MIC, MICOFF, PEOPLE,
    GRID, SPARK, CHART, CHEVRON, PHONE, SLIDERS, FOLDER, LOCK, LIVE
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
            Ico.LIVE -> {
                p.strokeWidth = 1.8f * u
                p.style = Paint.Style.FILL
                c.drawCircle(12f * u, 12f * u, 2.4f * u, p)
                p.style = Paint.Style.STROKE
                c.drawCircle(12f * u, 12f * u, 5.8f * u, p)
                box.set(2.4f * u, 2.4f * u, 21.6f * u, 21.6f * u)
                for (i in 0 until 10) c.drawArc(box, i * 36f, 22f, false, p)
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
    companion object {
        /** Dosyada oynatılabilir görüntü yok (yalnızca ses ya da desteklenmeyen görüntü kodeği). */
        const val FAIL_NO_VIDEO = -2001

        /** Oynatma başladı ama 4 saniye içinde hiç görüntü karesi çizilmedi. */
        const val FAIL_NO_FRAME = -2002
        private const val NO_FRAME_MS = 4000L
    }

    private var mp: MediaPlayer? = null
    private var surface: Surface? = null
    private var pfd: ParcelFileDescriptor? = null
    private var uri: Uri? = null
    private var rangeOffset = 0L
    private var rangeLength = -1L
    private var loop = true
    private var muted = true
    private var userPaused = false
    private var gotFrame = false
    private var failed = false
    private var vw = 0
    private var vh = 0
    var onFirstFrame: (() -> Unit)? = null

    /** Tekrarlanmayan oynatma bitince çağrılır. */
    var onEnd: (() -> Unit)? = null

    /** Oynatma başarısız oldu: (neden kodu, ek kod). Üst katman siyah ekran yerine açıklama gösterir. */
    var onFail: ((Int, Int) -> Unit)? = null

    private val noFrame = Runnable {
        val p = mp
        val playing = try { p != null && p.isPlaying } catch (e: Exception) { false }
        if (!gotFrame && !failed && playing) fail(FAIL_NO_FRAME, 0)
    }

    init {
        surfaceTextureListener = this
    }

    fun play(u: Uri, mute: Boolean, repeat: Boolean = true) {
        uri = u
        rangeLength = -1L
        loop = repeat
        muted = mute
        failed = false
        if (isAvailable) start()
    }

    /** Bir dosyanın içine gömülü videoyu oynatır (Canlı / Hareketli fotoğraf): [offset] .. [offset]+[length]. */
    fun playRange(u: Uri, offset: Long, length: Long, mute: Boolean, repeat: Boolean) {
        uri = u
        rangeOffset = offset
        rangeLength = length
        loop = repeat
        muted = mute
        failed = false
        if (isAvailable) start()
    }

    private fun start() {
        stopPlayer()
        failed = false
        gotFrame = false
        val st = surfaceTexture ?: return
        val u = uri ?: return
        val sf = Surface(st)
        surface = sf
        val p = MediaPlayer()
        mp = p
        try {
            if (rangeLength >= 0L) {
                val d = context.contentResolver.openFileDescriptor(u, "r") ?: throw IllegalStateException("fd")
                pfd = d
                p.setDataSource(d.fileDescriptor, rangeOffset, rangeLength)
            } else {
                p.setDataSource(context, u)
            }
            p.setSurface(sf)
            p.isLooping = loop
            val v = if (muted) 0f else 1f
            p.setVolume(v, v)
            p.setOnPreparedListener { m ->
                if (m.videoWidth <= 0 || m.videoHeight <= 0) {
                    fail(FAIL_NO_VIDEO, 0)
                } else {
                    if (!userPaused) m.start()
                    removeCallbacks(noFrame)
                    postDelayed(noFrame, NO_FRAME_MS)
                }
            }
            p.setOnVideoSizeChangedListener { _, w, h ->
                vw = w
                vh = h
                requestLayout()
            }
            p.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    gotFrame = true
                    removeCallbacks(noFrame)
                    onFirstFrame?.invoke()
                }
                false
            }
            p.setOnCompletionListener { onEnd?.invoke() }
            p.setOnErrorListener { _, what, extra ->
                fail(what, extra)
                true
            }
            p.prepareAsync()
        } catch (e: Exception) {
            fail(-1, 0)
        }
    }

    private fun fail(what: Int, extra: Int) {
        if (failed) return
        failed = true
        stopPlayer()
        onFail?.invoke(what, extra)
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
        removeCallbacks(noFrame)
        try { mp?.setOnPreparedListener(null) } catch (e: Exception) { }
        try { mp?.release() } catch (e: Exception) { }
        mp = null
        try { surface?.release() } catch (e: Exception) { }
        surface = null
        try { pfd?.close() } catch (e: Exception) { }
        pfd = null
    }

    fun release() {
        stopPlayer()
        onFirstFrame = null
        onFail = null
        onEnd = null
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        if (uri != null && mp == null && !failed) start()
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

/** Video hata kodunu kısa, anlaşılır bir cümleye çevirir. */
fun videoFailReason(what: Int, extra: Int): String = when {
    what == VideoTexture.FAIL_NO_VIDEO -> tr("Dosyada oynatılabilir görüntü yok (yalnızca ses ya da görüntü kodeği desteklenmiyor).")
    what == VideoTexture.FAIL_NO_FRAME -> tr("Görüntü gelmedi; görüntü kodeği bu telefonda desteklenmiyor olabilir.")
    extra == -1010 -> tr("Biçim ya da kodek bu telefonda desteklenmiyor.")
    extra == -1007 -> tr("Dosya bozuk ya da yarım kalmış olabilir.")
    extra == -1004 -> tr("Dosya okunamadı.")
    extra == -110 -> tr("Dosya zamanında açılamadı.")
    else -> trf("Hata kodu: %d / %d", what, extra)
}
