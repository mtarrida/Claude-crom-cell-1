package com.iconopincel.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * Canvas cuadrado con fondo transparente (se muestra un damero para verlo).
 * Dos capas: texto (abajo) y trazos de pincel (arriba).
 */
class IconCanvasView(context: Context) : View(context) {

    enum class Mode { TEXT, DRAW }

    /**
     * NORMAL: bloque proporcional centrado.
     * SQUARE: el bloque entero se estira para rellenar el cuadrado.
     * LINES:  súper ajuste, cada línea se estira a todo el ancho y las líneas
     *         se reparten la altura (con un espaciado pequeño).
     */
    enum class TextFit { NORMAL, SQUARE, LINES }

    var mode = Mode.TEXT

    // ---- Texto ----
    var text: String = ""
        set(value) { field = value; lines = null; invalidate() }
    var textColor: Int = Color.BLACK
        set(value) { field = value; invalidate() }
    var textFit = TextFit.NORMAL
        set(value) { field = value; invalidate() }
    var typeface: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        set(value) { field = value; lines = null; invalidate() }

    // ---- Dibujo ----
    var brushColor: Int = Color.BLACK
    /** Grosor base del pincel, en fracción del lado del canvas. */
    var brushWidth: Float = 0.045f

    private val strokes = ArrayList<BrushStroke>()
    private var current: BrushStroke? = null

    var onChanged: (() -> Unit)? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val checkerLight = Paint().apply { color = Color.rgb(0xF2, 0xF2, 0xF2) }
    private val checkerDark = Paint().apply { color = Color.rgb(0xDC, 0xDC, 0xDC) }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.rgb(0x9A, 0xA5, 0xB1); strokeWidth = 2f
    }

    // Caché de los trazos terminados a resolución de pantalla
    private var strokeCache: Bitmap? = null
    private var strokeCacheValid = false

    /** Una línea de texto convertida en contorno a tamaño de referencia. */
    private class TextLine(val path: Path, val bounds: RectF, val baselineY: Float, val advanceW: Float)

    private var lines: List<TextLine>? = null

    val hasContent get() = text.isNotBlank() || strokes.isNotEmpty()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        strokeCache?.recycle()
        strokeCache = null
        strokeCacheValid = false
    }

    fun undo() {
        if (strokes.isNotEmpty()) {
            strokes.removeAt(strokes.size - 1)
            strokeCacheValid = false
            invalidate()
            onChanged?.invoke()
        }
    }

    fun clearDrawing() {
        strokes.clear()
        strokeCacheValid = false
        invalidate()
        onChanged?.invoke()
    }

    // ------------------------------------------------------------------ dibujo en pantalla

    override fun onDraw(canvas: Canvas) {
        val s = width.toFloat()
        drawChecker(canvas, s)
        drawText(canvas, s)

        if (!strokeCacheValid) rebuildStrokeCache()
        strokeCache?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        current?.let { drawStroke(canvas, it, s) }

        canvas.drawRect(1f, 1f, s - 1f, s - 1f, borderPaint)
    }

    private fun drawChecker(canvas: Canvas, s: Float) {
        canvas.drawRect(0f, 0f, s, s, checkerLight)
        val cell = s / 16f
        for (i in 0 until 16) for (j in 0 until 16) {
            if ((i + j) % 2 == 1) {
                canvas.drawRect(i * cell, j * cell, (i + 1) * cell, (j + 1) * cell, checkerDark)
            }
        }
    }

    private fun rebuildStrokeCache() {
        val w = width
        if (w <= 0) return
        var bmp = strokeCache
        if (bmp == null || bmp.width != w) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888)
            strokeCache = bmp
        }
        bmp!!.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        for (st in strokes) drawStroke(c, st, w.toFloat())
        strokeCacheValid = true
    }

    private fun drawStroke(canvas: Canvas, st: BrushStroke, size: Float) {
        fillPaint.color = st.color
        canvas.save()
        canvas.scale(size, size)
        for (p in st.paths()) canvas.drawPath(p, fillPaint)
        canvas.restore()
    }

    /**
     * Texto auto-ajustado: cada línea se convierte en contorno a un tamaño de
     * referencia y se miden los límites reales de los glifos; luego se escala
     * según [textFit].
     */
    private fun drawText(canvas: Canvas, size: Float) {
        if (text.isBlank()) return
        val ls = lines ?: buildLines().also { lines = it }
        if (ls.isEmpty()) return
        fillPaint.color = textColor

        if (textFit == TextFit.LINES) {
            // Cada línea ocupa todo el ancho; la altura se reparte entre líneas
            val margin = size * 0.01f
            val gap = if (ls.size > 1) size * 0.035f else 0f
            val bandH = (size - 2 * margin - gap * (ls.size - 1)) / ls.size
            val w = size - 2 * margin
            for ((i, l) in ls.withIndex()) {
                val m = Matrix()
                m.postTranslate(-l.bounds.left, -l.bounds.top)
                m.postScale(w / l.bounds.width(), bandH / l.bounds.height())
                m.postTranslate(margin, margin + i * (bandH + gap))
                val p = Path(l.path)
                p.transform(m)
                canvas.drawPath(p, fillPaint)
            }
            return
        }

        // Bloque completo (líneas centradas entre sí)
        val maxW = ls.maxOf { it.advanceW }
        val block = Path()
        val bounds = RectF()
        var first = true
        for (l in ls) {
            val dx = (maxW - l.advanceW) / 2f
            val p = Path(l.path)
            p.offset(dx, l.baselineY)
            block.addPath(p)
            val b = RectF(l.bounds)
            b.offset(dx, l.baselineY)
            if (first) { bounds.set(b); first = false } else bounds.union(b)
        }
        if (bounds.width() <= 0f || bounds.height() <= 0f) return

        val m = Matrix()
        m.postTranslate(-bounds.centerX(), -bounds.centerY())
        if (textFit == TextFit.SQUARE) {
            val avail = size * 0.98f
            m.postScale(avail / bounds.width(), avail / bounds.height())
        } else {
            val avail = size * 0.90f
            val k = min(avail / bounds.width(), avail / bounds.height())
            m.postScale(k, k)
        }
        m.postTranslate(size / 2f, size / 2f)
        block.transform(m)
        canvas.drawPath(block, fillPaint)
    }

    private fun buildLines(): List<TextLine> {
        val ref = 200f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = ref
            typeface = this@IconCanvasView.typeface
        }
        // Interlineado pequeño: avance de línea = 0.92 x tamaño de letra
        val advance = ref * 0.92f
        val out = ArrayList<TextLine>()
        var row = 0
        for (raw in text.trim('\n').split('\n')) {
            val line = raw.trim()
            if (line.isNotEmpty()) {
                val p = Path()
                paint.getTextPath(line, 0, line.length, 0f, 0f, p)
                val b = RectF()
                p.computeBounds(b, true)
                if (b.width() > 0f && b.height() > 0f) {
                    out.add(TextLine(p, b, row * advance, paint.measureText(line)))
                }
            }
            row++
        }
        return out
    }

    // ------------------------------------------------------------------ táctil

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (mode != Mode.DRAW) {
            if (event.action == MotionEvent.ACTION_UP) performClick()
            return true
        }
        val s = width.toFloat()
        if (s <= 0f) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                current = BrushStroke(brushColor, brushWidth).also {
                    it.add(event.x / s, event.y / s, event.eventTime)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val st = current ?: return true
                for (h in 0 until event.historySize) {
                    st.add(event.getHistoricalX(h) / s, event.getHistoricalY(h) / s,
                        event.getHistoricalEventTime(h))
                }
                st.add(event.x / s, event.y / s, event.eventTime)
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                current?.let {
                    it.add(event.x / s, event.y / s, event.eventTime)
                    it.finish()
                    strokes.add(it)
                    // Pinta solo el trazo nuevo encima de la caché
                    val bmp = strokeCache
                    if (strokeCacheValid && bmp != null) drawStroke(Canvas(bmp), it, s)
                    else strokeCacheValid = false
                }
                current = null
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                onChanged?.invoke()
            }
            MotionEvent.ACTION_CANCEL -> {
                current = null
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    // ------------------------------------------------------------------ exportar

    /** Renderiza el contenido (sin damero ni borde) sobre fondo transparente. */
    fun export(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        val s = size.toFloat()
        drawText(c, s)
        for (st in strokes) drawStroke(c, st, s)
        return bmp
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        strokeCache?.recycle()
        strokeCache = null
        strokeCacheValid = false
    }
}
