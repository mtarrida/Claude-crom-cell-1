package com.iconopincel.app

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File

class EditorActivity : Activity() {

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_LABEL = "label"
        const val EXTRA_INTENT_URI = "intent_uri"
        /** Opcional: paquete de la app destino (para mostrar su icono). */
        const val EXTRA_PKG = "pkg"
        private const val REQ_STORAGE = 7

        private val PALETTE = intArrayOf(
            0xFF111111.toInt(), 0xFFFFFFFF.toInt(), 0xFF6B6B6B.toInt(), 0xFFBDBDBD.toInt(),
            0xFFC8102E.toInt(), 0xFFE8542F.toInt(), 0xFFF2A900.toInt(), 0xFFFFD92E.toInt(),
            0xFF7CB342.toInt(), 0xFF1E8E3E.toInt(), 0xFF00897B.toInt(), 0xFF26C6DA.toInt(),
            0xFF1E88E5.toInt(), 0xFF283593.toInt(), 0xFF7B1FA2.toInt(), 0xFFE91E63.toInt(),
            0xFF8D5524.toInt(), 0xFF3E2723.toInt()
        )
    }

    private lateinit var canvasView: IconCanvasView
    private lateinit var nameInput: EditText
    private lateinit var textInput: EditText
    private lateinit var textPanel: LinearLayout
    private lateinit var drawPanel: LinearLayout
    private lateinit var movePanel: LinearLayout
    private lateinit var editTextBtn: TextView
    private lateinit var deleteBtn: TextView
    private lateinit var undoBtn: TextView
    private lateinit var zoomBtn: TextView
    private val toolChips = HashMap<IconCanvasView.Tool, TextView>()
    private val fitChips = HashMap<TextElement.Fit, TextView>()
    private val fontChips = ArrayList<TextView>()
    private val swatches = ArrayList<Pair<View, Int>>()

    private var targetId = ""
    private var label = ""
    private var pkg: String? = null
    private lateinit var target: Intent

    // Estilo para textos nuevos
    private var textColor = Ui.INK
    private var textFit = TextElement.Fit.NORMAL
    private var textFont = 0

    // Deshacer
    private val history = ArrayList<String>()
    private var editingText: Element? = null
    private var suppressWatcher = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        targetId = intent.getStringExtra(EXTRA_ID) ?: run { finish(); return }
        label = intent.getStringExtra(EXTRA_LABEL) ?: ""
        pkg = intent.getStringExtra(EXTRA_PKG)
        target = try {
            Intent.parseUri(intent.getStringExtra(EXTRA_INTENT_URI), Intent.URI_INTENT_SCHEME)
        } catch (e: Exception) {
            finish(); return
        }

        val scroll = ScrollView(this).apply { setBackgroundColor(Ui.BG); isFillViewport = true }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(28))
        }
        scroll.addView(root)

        // ---- Barra superior: volver · icono original · nombre · aplicar
        val top = row()
        top.addView(Ui.textButton(this, "←") { finish() }.apply { textSize = 20f })
        val orig = ImageView(this)
        val savedOrig = IconShortcuts.originalIcon(this, targetId)
        if (savedOrig != null) orig.setImageBitmap(savedOrig)
        else pkg?.let { p -> try { orig.setImageDrawable(packageManager.getApplicationIcon(p)) } catch (e: Exception) {} }
        top.addView(orig, LinearLayout.LayoutParams(dp(28), dp(28)).apply { leftMargin = dp(2) })
        nameInput = EditText(this).apply {
            setText(label)
            hint = "Nombre"
            setSingleLine()
            textSize = 17f
            setTextColor(Ui.INK)
            setHintTextColor(Ui.MUTED)
            background = null
            setPadding(dp(10), dp(6), dp(6), dp(6))
        }
        top.addView(nameInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(Ui.pill(this, "Aplicar") { applyIcon() })
        root.addView(top)

        // ---- Canvas
        canvasView = IconCanvasView(this)
        root.addView(canvasView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(10); bottomMargin = dp(12)
        })
        canvasView.onBeforeChange = { checkpoint() }
        canvasView.onSelectionChanged = { onSelection(it) }
        canvasView.onZoomChanged = { zoomBtn.visibility = if (it) View.VISIBLE else View.GONE }
        canvasView.setOnClickListener {
            if (canvasView.tool == IconCanvasView.Tool.TEXT && canvasView.selected == null) focusText()
        }

        // ---- Herramientas
        val tools = row()
        for ((t, name) in listOf(
            IconCanvasView.Tool.TEXT to "Texto",
            IconCanvasView.Tool.DRAW to "Pincel",
            IconCanvasView.Tool.MOVE to "Mover"
        )) {
            val c = Ui.chip(this, name) { setTool(t) }
            toolChips[t] = c
            tools.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }
        tools.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        undoBtn = Ui.textButton(this, "↶") { undo() }.apply { textSize = 20f }
        tools.addView(undoBtn)
        root.addView(tools)

        val actions = row().apply { setPadding(0, dp(6), 0, 0) }
        actions.addView(Ui.textButton(this, "Encajar") { canvasView.fit(stretch = false) })
        actions.addView(Ui.textButton(this, "Llenar") { canvasView.fit(stretch = true) })
        zoomBtn = Ui.textButton(this, "100%") { canvasView.resetZoom() }.apply { visibility = View.GONE }
        actions.addView(zoomBtn)
        actions.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        deleteBtn = Ui.textButton(this, "Borrar") { canvasView.deleteSelected() }
        actions.addView(deleteBtn)
        root.addView(actions)

        // ---- Color
        root.addView(buildPalette(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        root.addView(buildHueBar(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)).apply { topMargin = dp(6) })

        // ---- Panel texto
        textPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(14), 0, 0) }
        textInput = Ui.field(this, "Texto").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            isSingleLine = false
            minLines = 2
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { onTextTyped(s?.toString() ?: "") }
            })
        }
        textPanel.addView(textInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val fits = row().apply { setPadding(0, dp(10), 0, 0) }
        for ((f, name) in listOf(
            TextElement.Fit.NORMAL to "Normal",
            TextElement.Fit.SQUARE to "Cuadrado",
            TextElement.Fit.LINES to "Líneas"
        )) {
            val c = Ui.chip(this, name) { setFit(f) }
            fitChips[f] = c
            fits.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }
        textPanel.addView(fits)
        val fonts = row().apply { setPadding(0, dp(8), 0, 0) }
        for (i in Fonts.names.indices) {
            val c = Ui.chip(this, "Aa") { setFont(i) }.apply { typeface = Fonts.typeface(i) }
            fontChips.add(c)
            fonts.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }
        fonts.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        fonts.addView(Ui.textButton(this, "+ Nuevo") { canvasView.select(null); focusText() })
        textPanel.addView(fonts)
        root.addView(textPanel)

        // ---- Panel pincel
        drawPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(14), 0, 0) }
        drawPanel.addView(Ui.label(this, "Grosor"))
        drawPanel.addView(SeekBar(this).apply {
            max = 40
            progress = 12
            progressTintList = ColorStateList.valueOf(Ui.INK)
            thumbTintList = ColorStateList.valueOf(Ui.INK)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    canvasView.brushWidth = (p + 2) / 300f
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        canvasView.brushWidth = 14 / 300f
        canvasView.brushColor = Ui.INK
        root.addView(drawPanel)

        // ---- Panel mover
        movePanel = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        editTextBtn = Ui.textButton(this, "Editar texto") { setTool(IconCanvasView.Tool.TEXT); focusText() }
        movePanel.addView(editTextBtn)
        root.addView(movePanel)

        // ---- Pie
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(Ui.textButton(this, "Guardar imagen") { saveToGallery() }.apply {
            setTextColor(Ui.MUTED); textSize = 14f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(20)
        })

        setContentView(scroll)

        // Cargar diseño guardado (los iconos se pueden volver a editar)
        canvasView.load(IconShortcuts.loadDoc(this, targetId))
        setTool(if (canvasView.hasContent) IconCanvasView.Tool.MOVE else IconCanvasView.Tool.TEXT)
        refreshAll()
    }

    override fun onPause() {
        super.onPause()
        if (::canvasView.isInitialized) IconShortcuts.saveDoc(this, targetId, canvasView.toJson())
    }

    // ------------------------------------------------------------------ estado

    private fun setTool(t: IconCanvasView.Tool) {
        canvasView.tool = t
        if (t != IconCanvasView.Tool.TEXT) hideKeyboard()
        refreshAll()
    }

    private fun onSelection(e: Element?) {
        if (e is TextElement) {
            textColor = e.color; textFit = e.fit; textFont = e.font
        }
        setTextSilently(if (e is TextElement) e.text else "")
        editingText = null
        refreshAll()
    }

    private fun refreshAll() {
        val tool = canvasView.tool
        for ((t, c) in toolChips) Ui.setChip(c, t == tool)
        textPanel.visibility = if (tool == IconCanvasView.Tool.TEXT) View.VISIBLE else View.GONE
        drawPanel.visibility = if (tool == IconCanvasView.Tool.DRAW) View.VISIBLE else View.GONE
        movePanel.visibility = if (tool == IconCanvasView.Tool.MOVE && canvasView.selected is TextElement) View.VISIBLE else View.GONE
        for ((f, c) in fitChips) Ui.setChip(c, f == textFit)
        for ((i, c) in fontChips.withIndex()) Ui.setChip(c, i == textFont)
        Ui.setEnabled(deleteBtn, canvasView.selected != null)
        Ui.setEnabled(undoBtn, history.isNotEmpty())
        refreshSwatches()
    }

    private fun checkpoint() {
        history.add(canvasView.toJson())
        if (history.size > 50) history.removeAt(0)
        if (::undoBtn.isInitialized) Ui.setEnabled(undoBtn, true)
    }

    private fun undo() {
        if (history.isEmpty()) return
        val json = history.removeAt(history.size - 1)
        canvasView.load(json)
        refreshAll()
    }

    // ------------------------------------------------------------------ texto

    private fun setTextSilently(t: String) {
        suppressWatcher = true
        textInput.setText(t)
        textInput.setSelection(t.length)
        suppressWatcher = false
    }

    private fun onTextTyped(t: String) {
        if (suppressWatcher) return
        val sel = canvasView.selected
        if (sel is TextElement) {
            if (editingText !== sel) { checkpoint(); editingText = sel }
            sel.text = t
            canvasView.contentChanged()
        } else if (t.isNotEmpty()) {
            checkpoint()
            val e = TextElement(t, textColor, textFit, textFont)
            canvasView.add(e)
            canvasView.select(e)
            editingText = e
            // select() vacía el campo: recuperar lo escrito
            setTextSilently(t)
        }
        Ui.setEnabled(deleteBtn, canvasView.selected != null)
    }

    private fun setFit(f: TextElement.Fit) {
        textFit = f
        (canvasView.selected as? TextElement)?.let { checkpoint(); it.fit = f; canvasView.contentChanged() }
        refreshAll()
    }

    private fun setFont(i: Int) {
        textFont = i
        (canvasView.selected as? TextElement)?.let { checkpoint(); it.font = i; canvasView.contentChanged() }
        refreshAll()
    }

    private fun focusText() {
        textInput.requestFocus()
        getSystemService(InputMethodManager::class.java)?.showSoftInput(textInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(textInput.windowToken, 0)
        textInput.clearFocus()
    }

    // ------------------------------------------------------------------ color

    private fun currentColor(): Int = canvasView.selected?.color
        ?: if (canvasView.tool == IconCanvasView.Tool.DRAW) canvasView.brushColor else textColor

    /** Cambia el color del elemento seleccionado y/o el de la herramienta. */
    private fun setColor(c: Int, record: Boolean = true) {
        canvasView.selected?.let {
            if (record) checkpoint()
            it.color = c
            canvasView.contentChanged()
        }
        when (canvasView.tool) {
            IconCanvasView.Tool.DRAW -> canvasView.brushColor = c
            IconCanvasView.Tool.TEXT -> textColor = c
            IconCanvasView.Tool.MOVE -> {
                if (canvasView.selected is TextElement) textColor = c
                if (canvasView.selected is StrokeElement) canvasView.brushColor = c
            }
        }
        refreshSwatches()
    }

    private fun refreshSwatches() {
        val cur = currentColor()
        for ((v, c) in swatches) v.background = swatchDrawable(c, c == cur)
    }

    private fun swatchDrawable(c: Int, selected: Boolean) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(c)
        if (selected) setStroke(dp(3), Ui.INK.let { if (c == Ui.INK) Color.rgb(0xBD, 0xBD, 0xBD) else it })
        else setStroke(dp(1), Ui.LINE)
    }

    private fun buildPalette(): View {
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (c in PALETTE) {
            val v = View(this)
            v.setOnClickListener { setColor(c) }
            r.addView(v, LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(8) })
            swatches.add(v to c)
        }
        hs.addView(r)
        return hs
    }

    private fun buildHueBar(): View = SeekBar(this).apply {
        max = 360
        val colors = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 0.85f, 0.95f)) }
        progressDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply {
            cornerRadius = dp(5).toFloat()
        }
        thumbTintList = ColorStateList.valueOf(Ui.INK)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) setColor(Color.HSVToColor(floatArrayOf(p.toFloat(), 0.85f, 0.92f)), record = false)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { if (canvasView.selected != null) checkpoint() }
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    // ------------------------------------------------------------------ aplicar / guardar

    private fun applyIcon() {
        if (!canvasView.hasContent) {
            toast("El canvas está vacío")
            return
        }
        val newLabel = nameInput.text.toString().trim().ifEmpty { label }
        if (newLabel != label && targetId.startsWith("sc_")) ShortcutStore.rename(this, targetId, newLabel)
        label = newLabel
        if (target.action == Intent.ACTION_CALL &&
            checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 1)
        }
        IconShortcuts.saveDoc(this, targetId, canvasView.toJson())
        val bmp = canvasView.export(IconShortcuts.iconSize(this))
        toast(IconShortcuts.apply(this, targetId, label, target, bmp).message)
    }

    private fun saveToGallery() {
        if (!canvasView.hasContent) {
            toast("El canvas está vacío")
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_STORAGE)
            return
        }
        val bmp = canvasView.export(512)
        val name = (nameInput.text.toString().trim().ifEmpty { label }.ifEmpty { "icono" })
            .replace(Regex("[^\\p{L}\\p{N} _-]"), "") + "_" + System.currentTimeMillis() / 1000
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/IconoPincel")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("sin acceso a la galería")
                contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "IconoPincel")
                dir.mkdirs()
                val file = File(dir, "$name.png")
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                MediaScannerConnection.scanFile(this, arrayOf(file.absolutePath), arrayOf("image/png"), null)
            }
            toast("Guardado en Imágenes/IconoPincel")
        } catch (e: Exception) {
            toast("No se pudo guardar: ${e.message}")
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_STORAGE && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) saveToGallery()
    }

    // ------------------------------------------------------------------ util

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = Ui.dp(this, v)
}
