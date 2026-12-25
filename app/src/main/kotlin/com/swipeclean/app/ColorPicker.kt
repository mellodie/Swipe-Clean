package com.swipeclean.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Renk seçicideki tek bir çubuk: ton, canlılık ya da parlaklık (değer 0..1).
 * Parmakla sürüklenir; ekran okuyucu ve tuşlarla (sol/sağ) de ayarlanır.
 */
class ColorSlider(ctx: Context, private val kind: Int, desc: String) : View(ctx) {
    companion object {
        const val HUE = 0
        const val SAT = 1
        const val VAL = 2
    }

    var onChange: ((Float) -> Unit)? = null

    private var v = 0f
    private var h = 0f
    private var s = 1f
    private var b = 1f

    private val trackP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgeP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val padX = ctx.dpf(16f)
    private val trackH = ctx.dpf(16f)
    private val thumbR = ctx.dpf(12f)
    private val ringW = ctx.dpf(3f)

    init {
        contentDescription = desc
        isFocusable = true
        ringP.style = Paint.Style.STROKE
        ringP.strokeWidth = ringW
        ringP.color = Color.WHITE
        edgeP.style = Paint.Style.STROKE
        edgeP.strokeWidth = ctx.dpf(1f)
        edgeP.color = 0x99000000.toInt()
    }

    /** Konumu ve çubuğun boyanacağı rengi günceller (onChange çağrılmaz). */
    fun set(hue: Float, sat: Float, bri: Float) {
        // çubuğun kendi rengi, yalnızca ÖBÜR değerler değişince yeniden boyanır (sürüklerken gereksiz iş yapma)
        val repaint = when (kind) {
            HUE -> false
            SAT -> hue != h || bri != b
            else -> hue != h || sat != s
        }
        h = hue
        s = sat
        b = bri
        v = when (kind) {
            HUE -> (hue / 360f).coerceIn(0f, 1f)
            SAT -> sat.coerceIn(0f, 1f)
            else -> bri.coerceIn(0f, 1f)
        }
        if (repaint) trackP.shader = null
        invalidate()
    }

    private fun current(): Int = when (kind) {
        HUE -> Col.fromHsv(h, 1f, 1f)
        SAT -> Col.fromHsv(h, v, b)
        else -> Col.fromHsv(h, s, v)
    }

    private fun makeShader(w: Float): Shader {
        val x0 = padX
        val x1 = maxOf(padX + 1f, w - padX)
        return when (kind) {
            HUE -> {
                val cols = IntArray(7)
                for (i in 0 until 7) cols[i] = Col.fromHsv(i * 60f, 1f, 1f)
                LinearGradient(x0, 0f, x1, 0f, cols, null, Shader.TileMode.CLAMP)
            }
            SAT -> LinearGradient(x0, 0f, x1, 0f, Col.fromHsv(h, 0f, b), Col.fromHsv(h, 1f, b), Shader.TileMode.CLAMP)
            else -> LinearGradient(x0, 0f, x1, 0f, Col.fromHsv(h, s, 0f), Col.fromHsv(h, s, 1f), Shader.TileMode.CLAMP)
        }
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec)
        setMeasuredDimension(w, context.dp(44))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        trackP.shader = null
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val cy = height / 2f
        if (trackP.shader == null) trackP.shader = makeShader(w)
        rect.set(padX, cy - trackH / 2f, w - padX, cy + trackH / 2f)
        c.drawRoundRect(rect, trackH / 2f, trackH / 2f, trackP)
        val x = padX + v * (w - 2f * padX)
        fillP.color = current()
        c.drawCircle(x, cy, thumbR, fillP)
        c.drawCircle(x, cy, thumbR, ringP)
        c.drawCircle(x, cy, thumbR + ringW / 2f, edgeP)
    }

    private fun fromX(x: Float) {
        val span = width - 2f * padX
        if (span <= 0f) return
        val f = ((x - padX) / span).coerceIn(0f, 1f)
        v = f
        invalidate()
        onChange?.invoke(f)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                fromX(e.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                fromX(e.x)
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun step(d: Float) {
        v = (v + d).coerceIn(0f, 1f)
        invalidate()
        onChange?.invoke(v)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> { step(-0.02f); true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { step(0.02f); true }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, v * 100f)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        return when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> { step(0.05f); true }
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> { step(-0.05f); true }
            else -> super.performAccessibilityAction(action, args)
        }
    }
}

/**
 * Renk seçici: önizleme kutusu + renk kodu (#RRGGBB) + üç çubuk (ton, canlılık, parlaklık) + hazır renkler.
 * [setColor] dışarıdan renk verir (geri çağırma yapmaz); kullanıcı değiştirince [onChange] çağrılır.
 */
class ColorPicker(ctx: Context) : LinearLayout(ctx) {
    companion object {
        private val QUICK = intArrayOf(
            0xFFFFFFFF.toInt(), 0xFFC9CDD8.toInt(), 0xFF6B7285.toInt(), 0xFF1E293B.toInt(), 0xFF14161F.toInt(), 0xFF000000.toInt(), 0xFFF43F5E.toInt(),
            0xFFFB923C.toInt(), 0xFFFBBF24.toInt(), 0xFF34D399.toInt(), 0xFF14B8A6.toInt(), 0xFF2F80FF.toInt(), 0xFF6D4CFF.toInt(), 0xFFFF5C8A.toInt()
        )
    }

    var onChange: ((Int) -> Unit)? = null

    private val hsv = floatArrayOf(0f, 0f, 1f)
    private var cur = 0
    private var quiet = false

    private val swatch = View(ctx)
    private val hex = EditText(ctx)
    private val hue = ColorSlider(ctx, ColorSlider.HUE, tr("Ton"))
    private val sat = ColorSlider(ctx, ColorSlider.SAT, tr("Canlılık"))
    private val bri = ColorSlider(ctx, ColorSlider.VAL, tr("Parlaklık"))

    init {
        orientation = VERTICAL
        isFocusableInTouchMode = true

        val top = LinearLayout(ctx)
        top.orientation = HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(swatch, ctx.lp(ctx.dp(56), ctx.dp(48)))

        hex.setTextColor(C.TEXT)
        hex.setHintTextColor(C.TEXT2)
        hex.hint = "#RRGGBB"
        hex.contentDescription = tr("Renk kodu")
        hex.typeface = Typeface.MONOSPACE
        hex.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        hex.setSingleLine(true)
        hex.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(7))
        hex.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        hex.imeOptions = EditorInfo.IME_ACTION_DONE
        hex.setSelectAllOnFocus(true)
        hex.setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(14), ctx.dp(12))
        hex.background = solidShape(C.SURFACE2, ctx.dpf(12f))
        top.addView(hex, ctx.lp(0, ctx.dp(48), l = 12, weight = 1f))
        addView(top, ctx.lp(MP, WC))

        addView(ctx.label(tr("Ton"), 12f, C.TEXT2, true), ctx.lp(MP, WC, t = 12))
        addView(hue, ctx.lp(MP, WC))
        addView(ctx.label(tr("Canlılık"), 12f, C.TEXT2, true), ctx.lp(MP, WC, t = 2))
        addView(sat, ctx.lp(MP, WC))
        addView(ctx.label(tr("Parlaklık"), 12f, C.TEXT2, true), ctx.lp(MP, WC, t = 2))
        addView(bri, ctx.lp(MP, WC))

        addView(ctx.label(tr("Hazır renkler"), 12f, C.TEXT2, true), ctx.lp(MP, WC, t = 10))
        addQuick(ctx, 0, 7)
        addQuick(ctx, 7, 14)

        hue.onChange = { f ->
            hsv[0] = f * 360f
            // gri ya da siyahken ton çubuğu bir şey göstermezdi: görünür bir renge çek
            if (hsv[1] < 0.05f) hsv[1] = 0.6f
            if (hsv[2] < 0.15f) hsv[2] = 0.8f
            fromSliders()
        }
        sat.onChange = { f ->
            hsv[1] = f
            fromSliders()
        }
        bri.onChange = { f ->
            hsv[2] = f
            fromSliders()
        }

        hex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: Editable?) {
                if (quiet) return
                val t = e?.toString()?.trim() ?: return
                // yazarken yalnızca 6 haneli kod uygulanır (3 haneli kısa kod, "Bitti"ye basınca)
                if (t.removePrefix("#").length != 6) return
                val c = Col.parseHex(t) ?: return
                useTyped(c, false)
            }
        })
        hex.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) {
                val c = Col.parseHex(hex.text.toString())
                if (c != null) useTyped(c, true) else ctx.toast(tr("Renk kodu 6 haneli olmalı. Örnek: #6D4CFF"))
                val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(hex.windowToken, 0)
                requestFocus()
                true
            } else {
                false
            }
        }
    }

    private fun addQuick(ctx: Context, from: Int, to: Int) {
        val row = LinearLayout(ctx)
        row.orientation = HORIZONTAL
        for (i in from until to) {
            val col = QUICK[i]
            val cell = FrameLayout(ctx)
            cell.isClickable = true
            cell.contentDescription = Col.hex(col)
            val dot = View(ctx)
            dot.background = solidCircle(col, Col.mix(C.CARD, C.TEXT, 0.3), ctx.dp(1))
            cell.addView(dot, FrameLayout.LayoutParams(ctx.dp(32), ctx.dp(32), Gravity.CENTER))
            cell.setOnClickListener {
                setColor(col)
                onChange?.invoke(col)
            }
            row.addView(cell, ctx.lp(0, ctx.dp(44), weight = 1f))
        }
        addView(row, ctx.lp(MP, WC, t = 2))
    }

    private fun fromSliders() {
        cur = Col.fromHsv(hsv[0], hsv[1], hsv[2])
        refresh(true, true)
        onChange?.invoke(cur)
    }

    private fun useTyped(c: Int, normalize: Boolean) {
        keepHue(c)
        cur = c
        refresh(normalize, true)
        onChange?.invoke(c)
    }

    /** Gri ve siyahta ton bilgisi kaybolur: önceki tonu koru. */
    private fun keepHue(c: Int) {
        val f = Col.toHsv(c)
        if (f[1] >= 0.001f && f[2] >= 0.001f) hsv[0] = f[0]
        hsv[1] = f[1]
        hsv[2] = f[2]
    }

    /** Dışarıdan renk ver (geri çağırma yapmaz). Aynı renkse çubuklara dokunmaz: kullanıcı sürüklüyor olabilir. */
    fun setColor(c: Int) {
        val col = c or 0xFF000000.toInt()
        if (col == cur) return
        keepHue(col)
        cur = col
        refresh(true, true)
    }

    private fun refresh(updateHex: Boolean, updateSliders: Boolean) {
        if (updateSliders) {
            hue.set(hsv[0], hsv[1], hsv[2])
            sat.set(hsv[0], hsv[1], hsv[2])
            bri.set(hsv[0], hsv[1], hsv[2])
        }
        swatch.background = solidShape(cur, context.dpf(12f), Col.mix(C.CARD, C.TEXT, 0.3), context.dp(1))
        if (updateHex) {
            quiet = true
            hex.setText(Col.hex(cur))
            quiet = false
        }
    }
}
