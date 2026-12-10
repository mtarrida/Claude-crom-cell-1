package com.iconopincel.app

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/**
 * Elemento del icono (trazo o texto). Todo en coordenadas de canvas [0,1].
 * Transformación: x' = x * sx + dx, y' = y * sy + dy (mover, escalar y estirar).
 */
abstract class Element {
    var dx = 0f
    var dy = 0f
    var sx = 1f
    var sy = 1f
    abstract var color: Int

    /** Límites del contenido antes de mover/escalar. */
    abstract fun baseBounds(): RectF
    protected abstract fun drawBase(c: Canvas, p: Paint)
    protected abstract fun hitBase(x: Float, y: Float, tol: Float): Boolean
    abstract fun toJson(): JSONObject

    fun matrix(): Matrix = Matrix().apply {
        setScale(sx, sy)
        postTranslate(dx, dy)
    }

    /** Aplica encima otra transformación: p'' = p' * g + t. */
    fun applyAffine(gx: Float, gy: Float, tx: Float, ty: Float) {
        sx *= gx; sy *= gy
        dx = dx * gx + tx
        dy = dy * gy + ty
    }

    /** Escala uniforme alrededor de un punto. */
    fun scaleAround(k: Float, cx: Float, cy: Float) {
        val avg = (kotlin.math.abs(sx) + kotlin.math.abs(sy)) / 2f
        val kk = (avg * k).coerceIn(0.05f, 12f) / avg
        applyAffine(kk, kk, cx * (1 - kk), cy * (1 - kk))
    }

    fun draw(c: Canvas, p: Paint) {
        c.save()
        c.concat(matrix())
        p.color = color
        drawBase(c, p)
        c.restore()
    }

    fun hit(x: Float, y: Float, tol: Float): Boolean {
        val inv = Matrix()
        if (!matrix().invert(inv)) return false
        val pt = floatArrayOf(x, y)
        inv.mapPoints(pt)
        return hitBase(pt[0], pt[1], tol / ((kotlin.math.abs(sx) + kotlin.math.abs(sy)) / 2f))
    }

    /** Límites finales (ya movido/escalado). */
    fun bounds(): RectF = RectF(baseBounds()).also { matrix().mapRect(it) }

    protected fun common(o: JSONObject): JSONObject =
        o.put("dx", dx.toDouble()).put("dy", dy.toDouble()).put("sx", sx.toDouble()).put("sy", sy.toDouble())

    protected fun readCommon(o: JSONObject) {
        dx = o.optDouble("dx", 0.0).toFloat()
        dy = o.optDouble("dy", 0.0).toFloat()
        val sc = o.optDouble("scale", 1.0)
        sx = o.optDouble("sx", sc).toFloat()
        sy = o.optDouble("sy", sc).toFloat()
    }

    companion object {
        fun fromJson(o: JSONObject): Element? = try {
            when (o.optString("type")) {
                "stroke" -> StrokeElement(BrushStroke.fromJson(o.getJSONObject("stroke"))).also { it.readCommon(o) }
                "text" -> TextElement(
                    o.optString("text"), o.optInt("color"),
                    TextElement.Fit.values().getOrElse(o.optInt("fit")) { TextElement.Fit.NORMAL },
                    o.optInt("font")
                ).also { it.readCommon(o) }
                else -> null
            }
        } catch (e: Exception) {
            null
        }

        /** Encaja (proporcional) o estira (llenar) un grupo de elementos al canvas. */
        fun fitToCanvas(list: List<Element>, stretch: Boolean) {
            if (list.isEmpty()) return
            val b = RectF(list[0].bounds())
            for (e in list.drop(1)) b.union(e.bounds())
            if (b.width() <= 0f || b.height() <= 0f) return
            val a = 0.98f
            if (stretch) {
                val gx = a / b.width(); val gy = a / b.height()
                for (e in list) e.applyAffine(gx, gy, 0.01f - b.left * gx, 0.01f - b.top * gy)
            } else {
                val k = min(a / b.width(), a / b.height())
                for (e in list) e.applyAffine(k, k, 0.5f - b.centerX() * k, 0.5f - b.centerY() * k)
            }
        }

        fun listToJson(list: List<Element>): String {
            val arr = JSONArray()
            for (e in list) arr.put(e.toJson())
            return JSONObject().put("v", 1).put("elements", arr).toString()
        }

        fun listFromJson(s: String?): List<Element> {
            if (s.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONObject(s).optJSONArray("elements") ?: return emptyList()
                (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { fromJson(it) } }
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
}

class StrokeElement(val stroke: BrushStroke) : Element() {
    override var color: Int
        get() = stroke.color
        set(v) { stroke.color = v }

    private var cachedBounds: RectF? = null

    override fun baseBounds(): RectF {
        cachedBounds?.let { return it }
        val r = RectF()
        stroke.paths()[0].computeBounds(r, true)
        if (stroke.finished) cachedBounds = r
        return r
    }

    override fun drawBase(c: Canvas, p: Paint) {
        for (path in stroke.paths()) c.drawPath(path, p)
    }

    override fun hitBase(x: Float, y: Float, tol: Float): Boolean {
        val r = max(stroke.baseWidth * 0.6f, tol)
        return stroke.distSq(x, y) <= r * r
    }

    override fun toJson(): JSONObject = common(JSONObject().put("type", "stroke").put("stroke", stroke.toJson()))
}

object Fonts {
    val names = listOf("Condensada", "Sans", "Serif", "Mono")
    fun typeface(i: Int): Typeface = when (i) {
        1 -> Typeface.create("sans-serif", Typeface.BOLD)
        2 -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        3 -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        else -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
}

/**
 * Texto auto-ajustado al canvas. Las filas en blanco ocupan su espacio.
 *  NORMAL: bloque proporcional centrado.
 *  SQUARE: el bloque se estira para rellenar todo el cuadrado.
 *  LINES:  cada fila ocupa todo el ancho; las filas se reparten la altura.
 */
class TextElement(text: String, override var color: Int, fit: Fit, font: Int) : Element() {

    enum class Fit { NORMAL, SQUARE, LINES }

    var text = text
        set(v) { field = v; path = null }
    var fit = fit
        set(v) { field = v; path = null }
    var font = font
        set(v) { field = v; path = null }

    private var path: Path? = null
    private val box = RectF()

    val isBlank get() = text.isBlank()

    private fun ensure(): Path = path ?: build().also { path = it }

    override fun baseBounds(): RectF {
        ensure()
        return if (box.isEmpty) RectF(0.4f, 0.4f, 0.6f, 0.6f) else RectF(box)
    }

    override fun drawBase(c: Canvas, p: Paint) {
        c.drawPath(ensure(), p)
    }

    override fun hitBase(x: Float, y: Float, tol: Float): Boolean {
        val b = baseBounds()
        return x >= b.left - tol && x <= b.right + tol && y >= b.top - tol && y <= b.bottom + tol
    }

    override fun toJson(): JSONObject = common(
        JSONObject().put("type", "text").put("text", text).put("color", color)
            .put("fit", fit.ordinal).put("font", font)
    )

    private class Row(val path: Path?, val b: RectF, val adv: Float)

    private fun build(): Path {
        val out = Path()
        box.setEmpty()
        val lines = text.split('\n')
        if (lines.all { it.isBlank() }) return out

        val ref = 200f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = ref
            typeface = Fonts.typeface(font)
        }
        val rows = lines.map { raw ->
            val line = raw.trim()
            if (line.isEmpty()) Row(null, RectF(), 0f)
            else {
                val p = Path()
                paint.getTextPath(line, 0, line.length, 0f, 0f, p)
                val b = RectF()
                p.computeBounds(b, true)
                if (b.width() <= 0f || b.height() <= 0f) Row(null, RectF(), 0f)
                else Row(p, b, paint.measureText(line))
            }
        }

        if (fit == Fit.LINES) {
            val n = rows.size
            val margin = 0.01f
            val gap = if (n > 1) 0.035f else 0f
            val bandH = (1f - 2 * margin - gap * (n - 1)) / n
            val w = 1f - 2 * margin
            for ((i, r) in rows.withIndex()) {
                val src = r.path ?: continue
                val m = Matrix()
                m.postTranslate(-r.b.left, -r.b.top)
                m.postScale(w / r.b.width(), bandH / r.b.height())
                m.postTranslate(margin, margin + i * (bandH + gap))
                val p = Path(src)
                p.transform(m)
                out.addPath(p)
            }
            box.set(margin, margin, 1f - margin, 1f - margin)
            return out
        }

        // Bloque: interlineado pequeño (0.92 x tamaño de letra); las filas
        // en blanco cuentan con una altura nominal de mayúscula.
        val advance = ref * 0.92f
        val maxW = rows.maxOf { it.adv }
        var left = Float.MAX_VALUE; var right = -Float.MAX_VALUE
        var top = Float.MAX_VALUE; var bottom = -Float.MAX_VALUE
        for ((i, r) in rows.withIndex()) {
            val base = i * advance
            if (r.path != null) {
                val dx = (maxW - r.adv) / 2f
                val p = Path(r.path)
                p.offset(dx, base)
                out.addPath(p)
                left = min(left, r.b.left + dx); right = max(right, r.b.right + dx)
                top = min(top, r.b.top + base); bottom = max(bottom, r.b.bottom + base)
            } else {
                top = min(top, base - ref * 0.72f); bottom = max(bottom, base)
            }
        }
        val bw = right - left
        val bh = bottom - top
        if (bw <= 0f || bh <= 0f) return Path()

        val m = Matrix()
        m.postTranslate(-(left + right) / 2f, -(top + bottom) / 2f)
        if (fit == Fit.SQUARE) {
            val a = 0.98f
            m.postScale(a / bw, a / bh)
            box.set(0.01f, 0.01f, 0.99f, 0.99f)
        } else {
            val k = min(0.9f / bw, 0.9f / bh)
            m.postScale(k, k)
            box.set(0.5f - bw * k / 2f, 0.5f - bh * k / 2f, 0.5f + bw * k / 2f, 0.5f + bh * k / 2f)
        }
        m.postTranslate(0.5f, 0.5f)
        out.transform(m)
        return out
    }
}
