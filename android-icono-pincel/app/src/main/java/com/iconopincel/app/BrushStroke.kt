package com.iconopincel.app

import android.graphics.Path
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Un trazo de pincel. Las coordenadas están normalizadas a [0,1] respecto al
 * lado del canvas, así el mismo trazo se puede pintar a cualquier tamaño
 * (pantalla o icono exportado).
 *
 * Estilo "pincel asiático suave":
 *  - grosor que varía con la velocidad (lento = más tinta, rápido = más fino)
 *  - entrada ligeramente redondeada y salida afilada
 *  - suavizado automático (filtrado + subdivisión de Chaikin)
 */
class BrushStroke(var color: Int, val baseWidth: Float) {

    private val xs = ArrayList<Float>()
    private val ys = ArrayList<Float>()
    private val ts = ArrayList<Long>()

    private var cachedPaths: Array<Path>? = null
    var finished = false
        private set

    val isEmpty get() = xs.isEmpty()

    fun add(x: Float, y: Float, t: Long) {
        if (xs.isNotEmpty()) {
            val dx = x - xs.last()
            val dy = y - ys.last()
            // Ignora micro-movimientos (ruido del dedo)
            if (dx * dx + dy * dy < MIN_DIST * MIN_DIST) return
        }
        xs.add(x); ys.add(y); ts.add(t)
        cachedPaths = null
    }

    fun finish() {
        finished = true
        cachedPaths = null
    }

    /** Distancia mínima (al cuadrado) de un punto al trazo, en unidades de canvas. */
    fun distSq(x: Float, y: Float): Float {
        var best = Float.MAX_VALUE
        for (i in xs.indices) {
            val dx = xs[i] - x
            val dy = ys[i] - y
            val d = dx * dx + dy * dy
            if (d < best) best = d
        }
        return best
    }

    fun toJson(): org.json.JSONObject {
        val t0 = ts.firstOrNull() ?: 0L
        val ax = org.json.JSONArray(); val ay = org.json.JSONArray(); val at = org.json.JSONArray()
        for (i in xs.indices) {
            ax.put(Math.round(xs[i] * 10000.0) / 10000.0)
            ay.put(Math.round(ys[i] * 10000.0) / 10000.0)
            at.put(ts[i] - t0)
        }
        return org.json.JSONObject().put("color", color).put("w", baseWidth.toDouble())
            .put("x", ax).put("y", ay).put("t", at)
    }

    companion object Json {
        fun fromJson(o: org.json.JSONObject): BrushStroke {
            val s = BrushStroke(o.optInt("color"), o.optDouble("w", 0.04).toFloat())
            val ax = o.optJSONArray("x"); val ay = o.optJSONArray("y"); val at = o.optJSONArray("t")
            if (ax != null && ay != null && at != null) {
                for (i in 0 until minOf(ax.length(), ay.length(), at.length())) {
                    s.xs.add(ax.optDouble(i).toFloat()); s.ys.add(ay.optDouble(i).toFloat()); s.ts.add(at.optLong(i))
                }
            }
            s.finished = true
            return s
        }
    }

    /**
     * Formas rellenas del trazo, en coordenadas normalizadas.
     * [0] = discos en cada punto, [1] = cuadriláteros que los unen.
     * Se dibujan por separado para que nunca se anulen entre sí.
     */
    fun paths(): Array<Path> {
        cachedPaths?.let { return it }
        val p = buildPaths()
        if (finished) cachedPaths = p
        return p
    }

    private fun buildPaths(): Array<Path> {
        val path = Path()
        val quads = Path()
        val result = arrayOf(path, quads)
        val n = xs.size
        if (n == 0) return result
        if (n == 1) {
            path.addCircle(xs[0], ys[0], baseWidth * 0.5f, Path.Direction.CW)
            return result
        }

        // 1) Suavizado de posiciones (dos pasadas de kernel [1,2,1]/4, extremos fijos)
        var px = xs.toFloatArray()
        var py = ys.toFloatArray()
        repeat(2) {
            px = smooth(px)
            py = smooth(py)
        }

        // 2) Grosor según velocidad
        val w = FloatArray(n)
        for (i in 0 until n) {
            val j = if (i == 0) 1 else i
            val dx = px[j] - px[j - 1]
            val dy = py[j] - py[j - 1]
            val dt = max(1L, ts[j] - ts[j - 1]).toFloat()
            val v = sqrt(dx * dx + dy * dy) / dt // unidades de canvas por ms
            val k = min(1f, v / SPEED_REF)
            w[i] = baseWidth * (1.18f - 0.55f * k)
        }
        // Filtro exponencial para que el grosor cambie con suavidad
        for (i in 1 until n) w[i] = w[i - 1] + (w[i] - w[i - 1]) * 0.25f

        // 3) Afilado de entrada y salida según longitud recorrida
        val len = FloatArray(n)
        for (i in 1 until n) {
            val dx = px[i] - px[i - 1]
            val dy = py[i] - py[i - 1]
            len[i] = len[i - 1] + sqrt(dx * dx + dy * dy)
        }
        val total = len[n - 1]
        val startLen = min(0.03f, total * 0.25f)
        val endLen = min(0.09f, total * 0.4f)
        val endMin = if (finished) 0.12f else 0.55f
        for (i in 0 until n) {
            var f = 1f
            if (startLen > 0f && len[i] < startLen) {
                f *= 0.55f + 0.45f * ease(len[i] / startLen)
            }
            val fromEnd = total - len[i]
            if (endLen > 0f && fromEnd < endLen) {
                f *= endMin + (1f - endMin) * ease(fromEnd / endLen)
            }
            w[i] *= f
        }

        // 4) Subdivisión de Chaikin (curvas redondas)
        var cx = px; var cy = py; var cw = w
        repeat(3) {
            val r = chaikin(cx, cy, cw)
            cx = r[0]; cy = r[1]; cw = r[2]
        }

        // 5) Construcción: círculo en cada punto + cuadrilátero entre puntos.
        val m = cx.size
        val lx = FloatArray(m); val ly = FloatArray(m)
        val rx = FloatArray(m); val ry = FloatArray(m)
        for (i in 0 until m) {
            val a = max(0, i - 1)
            val b = min(m - 1, i + 1)
            var tx = cx[b] - cx[a]
            var ty = cy[b] - cy[a]
            val tl = sqrt(tx * tx + ty * ty)
            if (tl > 1e-6f) { tx /= tl; ty /= tl } else { tx = 1f; ty = 0f }
            val hw = cw[i] * 0.5f
            lx[i] = cx[i] - ty * hw; ly[i] = cy[i] + tx * hw
            rx[i] = cx[i] + ty * hw; ry[i] = cy[i] - tx * hw
        }
        for (i in 0 until m) {
            path.addCircle(cx[i], cy[i], cw[i] * 0.5f, Path.Direction.CW)
        }
        for (i in 0 until m - 1) {
            addQuad(quads, lx[i], ly[i], lx[i + 1], ly[i + 1], rx[i + 1], ry[i + 1], rx[i], ry[i])
        }
        return result
    }
}

private const val MIN_DIST = 0.0025f
private const val SPEED_REF = 0.0035f

private fun ease(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3 - 2 * c)
}

private fun smooth(a: FloatArray): FloatArray {
    if (a.size < 3) return a
    val r = a.copyOf()
    for (i in 1 until a.size - 1) r[i] = (a[i - 1] + 2 * a[i] + a[i + 1]) / 4f
    return r
}

private fun chaikin(x: FloatArray, y: FloatArray, w: FloatArray): Array<FloatArray> {
    val n = x.size
    if (n < 3) return arrayOf(x, y, w)
    val size = 2 * (n - 1) + 2
    val ox = FloatArray(size); val oy = FloatArray(size); val ow = FloatArray(size)
    var k = 0
    ox[k] = x[0]; oy[k] = y[0]; ow[k] = w[0]; k++
    for (i in 0 until n - 1) {
        ox[k] = 0.75f * x[i] + 0.25f * x[i + 1]
        oy[k] = 0.75f * y[i] + 0.25f * y[i + 1]
        ow[k] = 0.75f * w[i] + 0.25f * w[i + 1]; k++
        ox[k] = 0.25f * x[i] + 0.75f * x[i + 1]
        oy[k] = 0.25f * y[i] + 0.75f * y[i + 1]
        ow[k] = 0.25f * w[i] + 0.75f * w[i + 1]; k++
    }
    ox[k] = x[n - 1]; oy[k] = y[n - 1]; ow[k] = w[n - 1]
    return arrayOf(ox, oy, ow)
}

/** Añade un cuadrilátero forzando orientación horaria (coherente con los círculos CW). */
private fun addQuad(
    p: Path,
    x0: Float, y0: Float, x1: Float, y1: Float,
    x2: Float, y2: Float, x3: Float, y3: Float
) {
    val area = (x0 * y1 - x1 * y0) + (x1 * y2 - x2 * y1) +
        (x2 * y3 - x3 * y2) + (x3 * y0 - x0 * y3)
    if (area == 0f) return
    if (area > 0f) {
        p.moveTo(x0, y0); p.lineTo(x1, y1); p.lineTo(x2, y2); p.lineTo(x3, y3)
    } else {
        p.moveTo(x3, y3); p.lineTo(x2, y2); p.lineTo(x1, y1); p.lineTo(x0, y0)
    }
    p.close()
}
