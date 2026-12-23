package com.swipeclean.app

/**
 * Yakınlaştırma matematiği (Android'e bağlı değil, JVM'de test edildi).
 * Durum üç sayıdır: [zoom] (1 = ekrana sığdır), [cx] ve [cy] (görünümün tam ortasındaki resim noktası, 0..1).
 * Bu üçlü başka cihaza gönderilince aynı görüntü oluşur (Together'daki "yakınlaştırma senkronu").
 */
class ZoomMath {
    var vw = 0f
    var vh = 0f
    var dw = 0f
    var dh = 0f
    var zoom = 1f
    var cx = 0.5f
    var cy = 0.5f
    var maxZoom = 6f

    private fun valid(): Boolean = vw > 0f && vh > 0f && dw > 0f && dh > 0f

    fun base(): Float = if (valid()) minOf(vw / dw, vh / dh) else 1f

    fun scale(): Float = base() * zoom

    fun clamp() {
        if (zoom.isNaN()) zoom = 1f
        zoom = zoom.coerceIn(1f, maxZoom)
        if (cx.isNaN()) cx = 0.5f
        if (cy.isNaN()) cy = 0.5f
        if (!valid()) return
        val s = scale()
        val spanX = vw / (dw * s)
        val spanY = vh / (dh * s)
        cx = if (spanX >= 1f) 0.5f else cx.coerceIn(spanX / 2f, 1f - spanX / 2f)
        cy = if (spanY >= 1f) 0.5f else cy.coerceIn(spanY / 2f, 1f - spanY / 2f)
    }

    fun tx(): Float = vw / 2f - cx * dw * scale()

    fun ty(): Float = vh / 2f - cy * dh * scale()

    /** Parmakla kaydırma: [dxPx], [dyPx] ekran pikseli. */
    fun pan(dxPx: Float, dyPx: Float) {
        if (!valid()) return
        val s = scale()
        cx -= dxPx / (dw * s)
        cy -= dyPx / (dh * s)
        clamp()
    }

    /** (fx, fy) ekran noktası yerinde kalacak şekilde [factor] kadar yakınlaştır / uzaklaştır. */
    fun zoomAround(factor: Float, fx: Float, fy: Float) {
        if (!valid()) {
            zoom = (zoom * factor).coerceIn(1f, maxZoom)
            return
        }
        val s0 = scale()
        val ipx = (fx - tx()) / s0
        val ipy = (fy - ty()) / s0
        zoom = (zoom * factor).coerceIn(1f, maxZoom)
        val s1 = scale()
        cx = (vw / 2f - fx + ipx * s1) / (dw * s1)
        cy = (vh / 2f - fy + ipy * s1) / (dh * s1)
        clamp()
    }

    fun copyFrom(o: ZoomMath) {
        vw = o.vw
        vh = o.vh
        dw = o.dw
        dh = o.dh
        zoom = o.zoom
        cx = o.cx
        cy = o.cy
        maxZoom = o.maxZoom
    }
}
