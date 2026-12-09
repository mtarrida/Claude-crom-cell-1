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

    var mode = Mode.TEXT

    // ---- Texto ----
    var text: String = ""
        set(value) { field = value; textPath = null; invalidate() }
    var textColor: Int = Color.BLACK
        set(value) { field = value; invalidate() }
    /** Estira el texto (sin mantener proporción) para rellenar todo el cuadrado. */
    var stretchToSquare = false
        set(value) { field = value; invalidate() }
    var typeface: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        set(value) { field = value; textPath = null; invalidate() }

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

    // Path del texto a tamaño de referencia + sus límites reales de glifo
    private var textPath: Path? = null
    private val textBounds = RectF()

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
     * Texto auto-ajustado: se convierte en contorno a un tamaño de referencia,
     * se miden los límites reales de los glifos y se escala:
     *  - normal: uniforme, centrado, con un pequeño margen
     *  - estirado: X e Y por separado para rellenar todo el cuadrado
     */
    private fun drawText(canvas: Canvas, size: Float) {
        if (text.isBlank()) return
        val path = textPath ?: buildTextPath().also { textPath = it }
        if (textBounds.width() <= 0f || textBounds.height() <= 0f) return

        val m = Matrix()
        m.postTranslate(-textBounds.centerX(), -textBounds.centerY())
        if (stretchToSquare) {
            val avail = size * 0.98f
            m.postScale(avail / textBounds.width(), avail / textBounds.height())
        } else {
            val avail = size * 0.90f
            val k = min(avail / textBounds.width(), avail / textBounds.height())
            m.postScale(k, k)
        }
        m.postTranslate(size / 2f, size / 2f)

        val p = Path(path)
        p.transform(m)
        fillPaint.color = textColor
        canvas.drawPath(p, fillPaint)
    }

    private fun buildTextPath(): Path {
        val ref = 200f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = ref
            typeface = this@IconCanvasView.typeface
        }
        val lines = text.trimEnd('\n', ' ').split('\n')
        val widths = lines.map { paint.measureText(it) }
        val maxW = widths.maxOrNull() ?: 0f
        // Interlineado pequeño: avance de línea = 0.92 x tamaño de letra
        val advance = ref * 0.92f
        val out = Path()
        val tmp = Path()
        for ((i, line) in lines.withIndex()) {
            if (line.isEmpty()) continue
            val x = (maxW - widths[i]) / 2f
            val y = i * advance
            tmp.reset()
            paint.getTextPath(line, 0, line.length, x, y, tmp)
            out.addPath(tmp)
        }
        out.computeBounds(textBounds, true)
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
