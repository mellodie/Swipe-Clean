package com.swipeclean.app

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Environment
import android.os.StatFs
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

// ---------- tema ----------

object Theme {
    fun isDark(ctx: Context): Boolean = when (Prefs.theme) {
        1 -> false
        2 -> true
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /** Kayıtlı özel tema; yoksa ya da bozuksa null (o zaman standart tema kullanılır). */
    fun spec(): ThemeSpec? {
        val s = Prefs.themeSpec
        return if (s.isEmpty()) null else ThemeSpec.decode(s)
    }

    /** Renkleri ayarlar (pencereye dokunmaz). */
    fun palette(a: Activity) {
        val sp = spec()
        if (sp != null) C.useSpec(sp) else C.set(isDark(a))
    }

    /** Her ekranın onCreate'inde, görünümler kurulmadan ÖNCE çağrılır. */
    fun apply(a: Activity) {
        palette(a)
        val w = a.window
        w.decorView
        w.setBackgroundDrawable(C.bgDrawable())
        val f = C.bgFill
        w.statusBarColor = f?.c1 ?: C.BG
        w.navigationBarColor = if (f != null) f.stops().last() else C.BG
        val ic = w.insetsController
        if (ic != null) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            ic.setSystemBarsAppearance(if (C.dark) 0 else mask, mask)
        }
    }

    /** Tema ya da dil değişti mi anlamak için küçük bir imza: ekranlar dönüşte bununla karşılaştırıp yenilenir. */
    fun stamp(a: Activity): String = Prefs.theme.toString() + "|" + Prefs.themeSpec + "|" + isDark(a) + "|" + Prefs.lang
}

/**
 * Tema ya da dil değiştiyse ekranı yeniden kurar; true dönerse çağıran onResume'dan hemen çıkmalıdır.
 * Her dönüşte paleti de geri yükler (resim görüntüleyici koyu paleti geçici olarak kullanır).
 */
fun Activity.themeChanged(stamp: String): Boolean {
    if (Theme.stamp(this) != stamp) {
        recreate()
        return true
    }
    Theme.palette(this)
    return false
}

// ---------- küçük yardımcılar ----------

fun Context.toast(msg: String) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}

fun Context.toastLong(msg: String) {
    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}

fun Context.lp(w: Int, h: Int, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0, weight: Float = 0f): LinearLayout.LayoutParams {
    val p = LinearLayout.LayoutParams(w, h, weight)
    p.setMargins(dp(l), dp(t), dp(r), dp(b))
    return p
}

fun freeBytes(): Long = try {
    StatFs(Environment.getDataDirectory().path).availableBytes
} catch (e: Exception) {
    0L
}

fun totalBytes(): Long = try {
    StatFs(Environment.getDataDirectory().path).totalBytes
} catch (e: Exception) {
    0L
}

fun mimeOf(m: Media): String = if (m.mime.isNotEmpty()) m.mime else if (m.isVideo) "video/*" else "image/*"

fun shareMedia(ctx: Context, m: Media) {
    try {
        val i = Intent(Intent.ACTION_SEND)
        i.type = mimeOf(m)
        i.putExtra(Intent.EXTRA_STREAM, m.uri)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, tr("Paylaş")))
    } catch (e: Exception) {
        ctx.toast(tr("Paylaşılamadı"))
    }
}

fun openWith(ctx: Context, m: Media) {
    try {
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(m.uri, mimeOf(m))
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, tr("Şununla aç")))
    } catch (e: Exception) {
        ctx.toast(tr("Bunu açabilecek bir uygulama bulunamadı"))
    }
}

/** Boyut: "1,2 GB" gibi; sıfır ve altı için "0 B". */
fun fmtBytes(ctx: Context, b: Long): String = if (b <= 0L) "0 B" else fmtSize(ctx, b)

/** İçerik yeniden kurulduktan sonra kaydırma konumunu, yerleşim bitince geri yükler. */
fun ScrollView.restoreScroll(y: Int) {
    if (y <= 0) return
    val sv = this
    sv.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            sv.viewTreeObserver.removeOnPreDrawListener(this)
            sv.scrollTo(0, y)
            return true
        }
    })
}

/** Uygulama genelinde paylaşılan küçük durum bilgileri. */
object AppState {
    /** Birlikte odası açıkken önbellek klasörleri (oturum dosyaları) temizlenmesin. */
    @Volatile var togetherActive = false
}

// ---------- hazır görünümler ----------

fun Context.cardBox(pad: Int = 16): LinearLayout {
    val l = LinearLayout(this)
    l.orientation = LinearLayout.VERTICAL
    l.setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    l.background = rr(C.CARD, dpf(22f))
    return l
}

fun Context.sectionTitle(text: String): TextView {
    val t = label(upperCase(text), 12f, C.TEXT2, true)
    t.letterSpacing = 0.08f
    return t
}

fun Context.styleChip(t: TextView, selected: Boolean) {
    t.setTextColor(if (selected) C.onAccent else C.TEXT2)
    t.background = rr(if (selected) C.VIOLET else C.SURFACE2, dpf(22f))
}

fun Context.chip(text: String, selected: Boolean): TextView {
    val t = label(text, 14f, C.TEXT2, true)
    t.gravity = Gravity.CENTER
    t.minimumHeight = dp(44)
    t.setPadding(dp(16), dp(10), dp(16), dp(10))
    styleChip(t, selected)
    t.isClickable = true
    t.press()
    return t
}

/** Liste satırı: renkli simge, başlık, alt yazı, sağda kısa bilgi ve ok. Dokunma alanı en az 64 dp. */
fun Context.listRow(ico: Ico, tint: Int, title: String, sub: String?, trailing: String?, enabled: Boolean = true, onClick: () -> Unit): View {
    val row = LinearLayout(this)
    row.orientation = LinearLayout.HORIZONTAL
    row.gravity = Gravity.CENTER_VERTICAL
    row.minimumHeight = dp(64)
    row.setPadding(dp(14), dp(10), dp(12), dp(10))
    row.background = rr(C.CARD, dpf(18f))
    row.isClickable = true
    row.isFocusable = true
    row.press()
    val badge = IconView(this, ico, C.ink(tint))
    badge.setPadding(dp(10), dp(10), dp(10), dp(10))
    badge.background = circle((tint and 0x00FFFFFF) or 0x26000000)
    row.addView(badge, lp(dp(42), dp(42)))
    val col = LinearLayout(this)
    col.orientation = LinearLayout.VERTICAL
    col.addView(label(title, 15f, C.TEXT, true), lp(MP, WC))
    if (sub != null) col.addView(label(sub, 12f, C.TEXT2), lp(MP, WC, t = 3))
    row.addView(col, lp(0, WC, l = 12, weight = 1f))
    if (trailing != null) {
        val t = label(trailing, 12f, C.ink(C.VIOLET), true)
        t.setPadding(dp(10), dp(5), dp(10), dp(5))
        t.background = rr((C.VIOLET and 0x00FFFFFF) or 0x24000000, dpf(14f))
        row.addView(t, lp(WC, WC, l = 8))
    }
    row.addView(IconView(this, Ico.CHEVRON, C.TEXT2), lp(dp(20), dp(20), l = 6))
    row.alpha = if (enabled) 1f else 0.6f
    row.contentDescription = listOfNotNull(title, sub, trailing).joinToString(", ")
    row.setOnClickListener { onClick() }
    return row
}

/** 48 dp'lik, dokunma alanı yeterli ikon düğmesi. [desc] ekran okuyucu içindir. */
fun Context.iconBtn(ico: Ico, desc: String, tint: Int = C.TEXT, bgColor: Int = 0): IconView {
    val v = IconView(this, ico, tint)
    v.setPadding(dp(12), dp(12), dp(12), dp(12))
    v.contentDescription = desc
    v.isClickable = true
    v.isFocusable = true
    if (bgColor != 0) v.background = circle(bgColor)
    v.press()
    return v
}

/** Genişliği kadar yüksekliği olan kutu (ızgara hücreleri için). */
class Square(ctx: Context) : FrameLayout(ctx) {
    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, w)
    }
}

/** Basit yatay ilerleme çubuğu. */
class Meter(ctx: Context) : View(ctx) {
    var value = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    var fill = C.VIOLET
    var track = C.SURFACE2
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        if (h <= 0f || w <= 0f) return
        p.color = track
        r.set(0f, 0f, w, h)
        c.drawRoundRect(r, h / 2f, h / 2f, p)
        if (value > 0f) {
            p.color = fill
            r.set(0f, 0f, maxOf(h, w * value), h)
            c.drawRoundRect(r, h / 2f, h / 2f, p)
        }
    }
}

/** Daire şeklinde ilerleme göstergesi (üstüne yazı koymak için FrameLayout içinde kullan). */
class Ring(ctx: Context) : View(ctx) {
    var value = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    var fill = C.VIOLET
    var track = C.SURFACE2
    var strokeDp = 8f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = minOf(w, h)
        if (s <= 0f) return
        val sw = context.dpf(strokeDp)
        p.style = Paint.Style.STROKE
        p.strokeWidth = sw
        p.strokeCap = Paint.Cap.ROUND
        val l = (w - s) / 2f + sw / 2f
        val t = (h - s) / 2f + sw / 2f
        box.set(l, t, l + s - sw, t + s - sw)
        p.color = track
        c.drawArc(box, 0f, 360f, false, p)
        if (value > 0f) {
            p.color = fill
            c.drawArc(box, -90f, 360f * value, false, p)
        }
    }
}

// ---------- alt sayfa / ortada pencere ----------

class Sheet(private val ctx: Context, bottom: Boolean = true) {
    val dialog = Dialog(ctx)
    val body = LinearLayout(ctx)
    var onDismiss: (() -> Unit)? = null

    init {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(ctx.dp(20), ctx.dp(20), ctx.dp(20), ctx.dp(22))
        val r = ctx.dpf(26f)
        val bg = GradientDrawable()
        bg.setColor(C.SURFACE)
        bg.cornerRadii = if (bottom) floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) else floatArrayOf(r, r, r, r, r, r, r, r)
        body.background = bg

        val sv = ScrollView(ctx)
        sv.addView(body, FrameLayout.LayoutParams(MP, WC))
        val root = FrameLayout(ctx)
        if (!bottom) root.setPadding(ctx.dp(22), 0, ctx.dp(22), 0)
        root.addView(sv, FrameLayout.LayoutParams(MP, WC))
        dialog.setContentView(root)

        val w = dialog.window
        if (w != null) {
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(MP, WC)
            w.setGravity(if (bottom) Gravity.BOTTOM else Gravity.CENTER)
            w.setDimAmount(0.6f)
        }
        dialog.setOnDismissListener { onDismiss?.invoke() }
    }

    fun title(text: String, sub: String? = null): Sheet {
        val t = ctx.label(text, 19f, C.TEXT, true)
        body.addView(t, ctx.lp(MP, WC))
        if (sub != null) {
            val s = ctx.label(sub, 13f, C.TEXT2)
            body.addView(s, ctx.lp(MP, WC, t = 6))
        }
        return this
    }

    fun text(text: String, color: Int = C.TEXT2, sp: Float = 14f): TextView {
        val t = ctx.label(text, sp, color)
        t.setLineSpacing(0f, 1.15f)
        body.addView(t, ctx.lp(MP, WC, t = 12))
        return t
    }

    fun row(k: String, v: String) {
        val l = LinearLayout(ctx)
        l.orientation = LinearLayout.HORIZONTAL
        val a = ctx.label(k, 13f, C.TEXT2)
        val b = ctx.label(v, 14f, C.TEXT, true)
        b.gravity = Gravity.END
        l.addView(a, ctx.lp(ctx.dp(96), WC))
        l.addView(b, ctx.lp(0, WC, l = 12, weight = 1f))
        body.addView(l, ctx.lp(MP, WC, t = 12))
    }

    fun add(v: View, topDp: Int = 12) {
        body.addView(v, ctx.lp(MP, WC, t = topDp))
    }

    fun button(text: String, bg: Int, fg: Int, onClick: () -> Unit): TextView {
        val b = ctx.button(text, bg, fg)
        b.setOnClickListener { onClick() }
        body.addView(b, ctx.lp(MP, WC, t = 10))
        return b
    }

    /** İki düğme yan yana. */
    fun pair(t1: String, f1: () -> Unit, t2: String, f2: () -> Unit) {
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        val a = ctx.button(t1, C.SURFACE2, C.TEXT)
        a.setOnClickListener { f1() }
        val b = ctx.button(t2, C.SURFACE2, C.TEXT)
        b.setOnClickListener { f2() }
        row.addView(a, ctx.lp(0, WC, weight = 1f))
        row.addView(b, ctx.lp(0, WC, l = 10, weight = 1f))
        body.addView(row, ctx.lp(MP, WC, t = 10))
    }

    fun show() {
        try { dialog.show() } catch (e: Exception) { }
    }

    fun dismiss() {
        try { dialog.dismiss() } catch (e: Exception) { }
    }
}

fun confirmDialog(ctx: Context, title: String, msg: String, okText: String, okBg: Int, okFg: Int, onOk: () -> Unit) {
    val s = Sheet(ctx, false)
    s.title(title)
    s.text(msg)
    s.button(okText, okBg, okFg) {
        s.dismiss()
        onOk()
    }
    s.button(tr("Vazgeç"), C.SURFACE2, C.TEXT) { s.dismiss() }
    s.show()
}
