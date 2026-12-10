package com.iconopincel.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * Canvas cuadrado con fondo transparente (damero suave para verlo).
 * Contiene una lista de elementos (trazos y textos) editables:
 *  TEXT: tocar un texto lo selecciona para editarlo
 *  DRAW: dibujar trazos nuevos
 *  MOVE: tocar selecciona, arrastrar mueve, pellizcar escala
 * Con dos dedos (sin elemento agarrado) se hace zoom y se desplaza el canvas.
 */
class IconCanvasView(context: Context) : View(context) {

    enum class Tool { TEXT, DRAW, MOVE }

    var tool = Tool.TEXT
        set(v) {
            field = v
            if (v == Tool.DRAW || (v == Tool.TEXT && selected !is TextElement)) select(null)
            invalidate()
        }

    val elements = ArrayList<Element>()

    /** Capas fijas (no editables aquí): debajo y encima de los elementos editables. */
    var underlay: List<Element> = emptyList()
        set(v) { field = v; contentChanged() }
    var overlay: List<Element> = emptyList()
        set(v) { field = v; contentChanged() }
    var selected: Element? = null
        private set

    var brushColor: Int = Color.BLACK
    var brushWidth: Float = 0.045f

    /** Se llama justo antes de un cambio (para deshacer). */
    var onBeforeChange: (() -> Unit)? = null
    var onSelectionChanged: ((Element?) -> Unit)? = null

    // Zoom del canvas: escala vz y origen (vx, vy) en unidades de canvas
    private var vz = 1f
    private var vx = 0f
    private var vy = 0f
    val isZoomed get() = vz > 1.001f
    var onZoomChanged: ((Boolean) -> Unit)? = null
    private var viewGesture = false

    private var current: BrushStroke? = null
    private var dragging = false
    private var lastFx = 0f
    private var lastFy = 0f
    private var lastCount = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val checkerA = Paint().apply { color = Color.rgb(0xF6, 0xF6, 0xF6) }
    private val checkerB = Paint().apply { color = Color.rgb(0xEC, 0xEC, 0xEC) }
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
        color = Color.rgb(0x11, 0x11, 0x11)
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }
    private val selHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f * resources.displayMetrics.density
        color = Color.argb(0xB0, 0xFF, 0xFF, 0xFF)
    }

    // Caché de todos los elementos menos el que se arrastra
    private var cache: Bitmap? = null
    private var cacheValid = false
    private var cacheExclude: Element? = null

    val hasContent get() = (underlay + elements + overlay).any { it !is TextElement || !it.isBlank }

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val s = width.toFloat()
            if (s <= 0f) return false
            val e = selected
            if (!viewGesture && dragging && e != null) {
                val c = e.bounds()
                e.scaleAround(d.scaleFactor, c.centerX(), c.centerY())
            } else {
                // Zoom del canvas alrededor del punto entre los dedos
                val ux = toUx(d.focusX, s); val uy = toUy(d.focusY, s)
                vz = (vz * d.scaleFactor).coerceIn(1f, 8f)
                vx = ux - d.focusX / (s * vz)
                vy = uy - d.focusY / (s * vz)
                clampView()
                cacheValid = false
            }
            invalidate()
            return true
        }
    })

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cache?.recycle()
        cache = null
        cacheValid = false
    }

    // ------------------------------------------------------------------ API

    fun contentChanged() {
        cacheValid = false
        invalidate()
    }

    fun select(e: Element?) {
        val prev = selected
        if (prev === e) return
        // Los textos vacíos desaparecen al dejar de seleccionarlos
        if (prev is TextElement && prev.isBlank) elements.remove(prev)
        selected = e
        contentChanged()
        onSelectionChanged?.invoke(e)
    }

    fun resetZoom() {
        vz = 1f; vx = 0f; vy = 0f
        cacheValid = false
        invalidate()
        onZoomChanged?.invoke(false)
    }

    private fun clampView() {
        val span = 1f / vz
        vx = vx.coerceIn(0f, 1f - span)
        vy = vy.coerceIn(0f, 1f - span)
    }

    private fun toUx(px: Float, s: Float) = vx + px / (s * vz)
    private fun toUy(py: Float, s: Float) = vy + py / (s * vz)

    /** Llenar (estirar) o encajar el elemento seleccionado o, si no hay, todo. */
    fun fit(stretch: Boolean) {
        val target = selected?.let { listOf(it) } ?: elements.filter { it !is TextElement || !it.isBlank }
        if (target.isEmpty()) return
        onBeforeChange?.invoke()
        Element.fitToCanvas(target, stretch)
        contentChanged()
    }

    fun add(e: Element) {
        elements.add(e)
        contentChanged()
    }

    fun deleteSelected() {
        val e = selected ?: return
        onBeforeChange?.invoke()
        elements.remove(e)
        selected = null
        contentChanged()
        onSelectionChanged?.invoke(null)
    }

    fun toJson(): String = Element.listToJson(elements.filter { it !is TextElement || !it.isBlank })

    fun load(json: String?) {
        elements.clear()
        elements.addAll(Element.listFromJson(json))
        selected = null
        contentChanged()
        onSelectionChanged?.invoke(null)
    }

    private fun topmostAt(x: Float, y: Float, onlyText: Boolean): Element? {
        for (i in elements.indices.reversed()) {
            val e = elements[i]
            if (onlyText && e !is TextElement) continue
            if (e.hit(x, y, 0.035f / vz)) return e
        }
        return null
    }

    // ------------------------------------------------------------------ dibujo

    override fun onDraw(canvas: Canvas) {
        val s = width.toFloat()
        canvas.save()
        applyView(canvas, s)
        drawChecker(canvas)
        canvas.restore()

        val exclude = if (dragging) selected else null
        if (!cacheValid || cacheExclude !== exclude) rebuildCache(exclude)
        cache?.let { canvas.drawBitmap(it, 0f, 0f, null) }

        canvas.save()
        applyView(canvas, s)
        exclude?.draw(canvas, paint)
        current?.let { st ->
            paint.color = st.color
            for (p in st.paths()) canvas.drawPath(p, paint)
        }
        canvas.restore()

        selected?.let { e ->
            val b = e.bounds()
            val pad = 4f * resources.displayMetrics.density
            val k = s * vz
            val l = (b.left - vx) * k - pad; val t = (b.top - vy) * k - pad
            val r = (b.right - vx) * k + pad; val bt = (b.bottom - vy) * k + pad
            canvas.drawRect(l, t, r, bt, selHalo)
            canvas.drawRect(l, t, r, bt, selPaint)
        }
    }

    private fun applyView(canvas: Canvas, s: Float) {
        canvas.scale(s * vz, s * vz)
        canvas.translate(-vx, -vy)
    }

    private fun drawChecker(canvas: Canvas) {
        canvas.drawRect(0f, 0f, 1f, 1f, checkerA)
        val n = 12
        val cell = 1f / n
        for (i in 0 until n) for (j in 0 until n) {
            if ((i + j) % 2 == 1) canvas.drawRect(i * cell, j * cell, (i + 1) * cell, (j + 1) * cell, checkerB)
        }
    }

    private fun rebuildCache(exclude: Element?) {
        val w = width
        if (w <= 0) return
        var bmp = cache
        if (bmp == null || bmp.width != w) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888)
            cache = bmp
        }
        bmp!!.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        applyView(c, w.toFloat())
        for (e in underlay) e.draw(c, paint)
        for (e in elements) if (e !== exclude) e.draw(c, paint)
        for (e in overlay) e.draw(c, paint)
        cacheValid = true
        cacheExclude = exclude
    }

    // ------------------------------------------------------------------ táctil

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val s = width.toFloat()
        if (s <= 0f) return false
        scaleDetector.onTouchEvent(event)

        // Dos dedos sin elemento agarrado = zoom/desplazamiento del canvas
        if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN && !(tool == Tool.MOVE && dragging)) {
            if (current != null) { current = null; invalidate() } // descarta el trazo empezado
            viewGesture = true
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        if (viewGesture) {
            handleViewPan(event, s)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                viewGesture = false
                parent?.requestDisallowInterceptTouchEvent(false)
                onZoomChanged?.invoke(isZoomed)
            }
            return true
        }

        return when (tool) {
            Tool.DRAW -> touchDraw(event, s)
            Tool.TEXT -> {
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    select(topmostAt(toUx(event.x, s), toUy(event.y, s), onlyText = true))
                    performClick()
                }
                true
            }
            Tool.MOVE -> touchMove(event, s)
        }
    }

    override fun performClick(): Boolean = super.performClick()

    /** Punto medio de los dedos que siguen en pantalla. */
    private fun focus(event: MotionEvent): Triple<Float, Float, Int> {
        var fx = 0f; var fy = 0f; var count = 0
        val skip = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) event.actionIndex else -1
        for (i in 0 until event.pointerCount) {
            if (i == skip) continue
            fx += event.getX(i); fy += event.getY(i); count++
        }
        if (count > 0) { fx /= count; fy /= count }
        return Triple(fx, fy, count)
    }

    private fun handleViewPan(event: MotionEvent, s: Float) {
        val (fx, fy, count) = focus(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                lastFx = fx; lastFy = fy; lastCount = count
            }
            MotionEvent.ACTION_MOVE -> {
                if (count == lastCount && count >= 2) {
                    vx -= (fx - lastFx) / (s * vz)
                    vy -= (fy - lastFy) / (s * vz)
                    clampView()
                    cacheValid = false
                    invalidate()
                }
                lastFx = fx; lastFy = fy; lastCount = count
            }
        }
    }

    private fun touchDraw(event: MotionEvent, s: Float): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                current = BrushStroke(brushColor, brushWidth / vz).also {
                    it.add(toUx(event.x, s), toUy(event.y, s), event.eventTime)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val st = current ?: return true
                for (h in 0 until event.historySize) {
                    st.add(toUx(event.getHistoricalX(h), s), toUy(event.getHistoricalY(h), s), event.getHistoricalEventTime(h))
                }
                st.add(toUx(event.x, s), toUy(event.y, s), event.eventTime)
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                current?.let {
                    it.add(toUx(event.x, s), toUy(event.y, s), event.eventTime)
                    it.finish()
                    onBeforeChange?.invoke()
                    elements.add(StrokeElement(it))
                    // Pinta solo el trazo nuevo sobre la caché
                    val bmp = cache
                    if (cacheValid && cacheExclude == null && bmp != null) {
                        val c = Canvas(bmp); applyView(c, s)
                        elements.last().draw(c, paint)
                    } else cacheValid = false
                }
                current = null
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                current = null
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
            }
        }
        return true
    }

    private fun touchMove(event: MotionEvent, s: Float): Boolean {
        val (fx, fy, count) = focus(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = topmostAt(toUx(event.x, s), toUy(event.y, s), onlyText = false)
                select(hit)
                parent?.requestDisallowInterceptTouchEvent(true)
                if (hit != null) {
                    onBeforeChange?.invoke()
                    dragging = true
                }
                lastFx = fx; lastFy = fy; lastCount = count
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                lastFx = fx; lastFy = fy; lastCount = count
            }
            MotionEvent.ACTION_MOVE -> {
                val e = selected
                if (count == lastCount) {
                    if (dragging && e != null) {
                        e.dx += (fx - lastFx) / (s * vz)
                        e.dy += (fy - lastFy) / (s * vz)
                    } else if (isZoomed) {
                        // Con zoom, arrastrar en vacío desplaza el canvas
                        vx -= (fx - lastFx) / (s * vz)
                        vy -= (fy - lastFy) / (s * vz)
                        clampView()
                        cacheValid = false
                    }
                    invalidate()
                }
                lastFx = fx; lastFy = fy; lastCount = count
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                contentChanged()
            }
        }
        return true
    }

    // ------------------------------------------------------------------ exportar

    /** Renderiza los elementos (sin damero ni selección) sobre fondo transparente. */
    fun export(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        c.scale(size.toFloat(), size.toFloat())
        for (e in underlay + elements + overlay) if (e !is TextElement || !e.isBlank) e.draw(c, paint)
        return bmp
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cache?.recycle()
        cache = null
        cacheValid = false
    }
}
