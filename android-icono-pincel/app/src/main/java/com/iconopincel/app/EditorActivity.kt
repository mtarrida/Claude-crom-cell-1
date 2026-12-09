package com.iconopincel.app

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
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
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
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
            0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF5F6B76.toInt(), 0xFFB8C0C8.toInt(),
            0xFFC8102E.toInt(), 0xFFE8542F.toInt(), 0xFFF2A900.toInt(), 0xFFFFD92E.toInt(),
            0xFF7CB342.toInt(), 0xFF1E8E3E.toInt(), 0xFF00897B.toInt(), 0xFF26C6DA.toInt(),
            0xFF1E88E5.toInt(), 0xFF283593.toInt(), 0xFF7B1FA2.toInt(), 0xFFE91E63.toInt(),
            0xFF8D5524.toInt(), 0xFF3E2723.toInt()
        )
    }

    private lateinit var canvasView: IconCanvasView
    private lateinit var textPanel: LinearLayout
    private lateinit var drawPanel: LinearLayout
    private lateinit var textInput: EditText
    private lateinit var colorPreview: View
    private val swatches = ArrayList<Pair<View, Int>>()

    private var targetId = ""
    private var label = ""
    private var pkg: String? = null
    private lateinit var target: Intent
    private lateinit var labelInput: EditText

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
        title = "Icono: $label"

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        scroll.addView(root)

        // Cabecera: icono original + nombre
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        val origView = ImageView(this)
        val savedOrig = IconShortcuts.originalIcon(this, targetId)
        if (savedOrig != null) origView.setImageBitmap(savedOrig)
        else pkg?.let { p -> try { origView.setImageDrawable(packageManager.getApplicationIcon(p)) } catch (e: Exception) {} }
        header.addView(origView, LinearLayout.LayoutParams(dp(40), dp(40)))
        labelInput = EditText(this).apply {
            setText(label)
            hint = "Nombre bajo el icono"
            setSingleLine()
        }
        header.addView(labelInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(10) })
        root.addView(header)

        // Selector de modo
        val modes = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val rbText = RadioButton(this).apply { id = View.generateViewId(); text = "Texto"; textSize = 16f }
        val rbDraw = RadioButton(this).apply { id = View.generateViewId(); text = "Dibujo"; textSize = 16f }
        modes.addView(rbText)
        modes.addView(rbDraw, RadioGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(24) })
        root.addView(modes)

        // Canvas cuadrado
        canvasView = IconCanvasView(this)
        root.addView(canvasView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8); bottomMargin = dp(10)
        })
        canvasView.setOnClickListener {
            if (canvasView.mode == IconCanvasView.Mode.TEXT) focusText()
        }

        // Colores
        root.addView(sectionTitle("Color"))
        root.addView(buildPalette())
        root.addView(buildHueBar())

        // Panel de texto
        textPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textInput = EditText(this).apply {
            hint = "Escribe el texto (Enter = nueva línea)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            isSingleLine = false
            minLines = 2
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { canvasView.text = s?.toString() ?: "" }
            })
        }
        textPanel.addView(sectionTitle("Texto"))
        textPanel.addView(textInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        textPanel.addView(sectionTitle("Ajuste del texto"))
        val fit = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val fitOptions = listOf(
            IconCanvasView.TextFit.NORMAL to "Proporcional (sin deformar)",
            IconCanvasView.TextFit.SQUARE to "Formato cuadrado: estirar el bloque a todo el canvas",
            IconCanvasView.TextFit.LINES to "Súper ajuste: cada línea a todo el ancho"
        )
        for ((mode, name) in fitOptions) {
            val rb = RadioButton(this).apply { id = View.generateViewId(); text = name; tag = mode }
            fit.addView(rb)
            if (mode == canvasView.textFit) rb.isChecked = true
        }
        fit.setOnCheckedChangeListener { g, checkedId ->
            (g.findViewById<View>(checkedId)?.tag as? IconCanvasView.TextFit)?.let { canvasView.textFit = it }
        }
        textPanel.addView(fit)
        textPanel.addView(buildFontRow())
        root.addView(textPanel)

        // Panel de dibujo
        drawPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        drawPanel.addView(sectionTitle("Grosor del pincel"))
        drawPanel.addView(SeekBar(this).apply {
            max = 40
            progress = 12
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    canvasView.brushWidth = (p + 2) / 300f
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        canvasView.brushWidth = 14 / 300f
        val drawButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        drawButtons.addView(Button(this).apply { text = "Deshacer"; isAllCaps = false; setOnClickListener { canvasView.undo() } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        drawButtons.addView(Button(this).apply { text = "Borrar dibujo"; isAllCaps = false; setOnClickListener { canvasView.clearDrawing() } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        drawPanel.addView(drawButtons)
        drawPanel.addView(TextView(this).apply {
            text = "Cada trazo usa el color seleccionado en ese momento. El trazo se suaviza solo."
            textSize = 12f
            setTextColor(Color.rgb(0x52, 0x60, 0x6D))
        })
        root.addView(drawPanel)

        // Aplicar
        root.addView(Button(this).apply {
            text = "Aplicar como icono"
            isAllCaps = false
            textSize = 17f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat(); setColor(Color.rgb(0x1F, 0x29, 0x33))
            }
            setOnClickListener { applyIcon() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(18) })

        // Guardar como imagen: para launchers que permiten cambiar el icono de
        // cualquier acceso (p. ej. los de artifacts de Claude) con una imagen de la galería.
        root.addView(Button(this).apply {
            text = "Guardar imagen en la galería"
            isAllCaps = false
            setOnClickListener { saveToGallery() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
        root.addView(TextView(this).apply {
            text = "Para accesos que esta app no puede tocar (p. ej. artifacts añadidos por Claude): guarda la imagen y, " +
                "en tu launcher, mantén pulsado el acceso → Editar → icono → elegir de la galería."
            textSize = 12f
            setTextColor(Color.rgb(0x52, 0x60, 0x6D))
            setPadding(0, dp(4), 0, 0)
        })

        setContentView(scroll)

        modes.setOnCheckedChangeListener { _, checkedId ->
            setMode(if (checkedId == rbDraw.id) IconCanvasView.Mode.DRAW else IconCanvasView.Mode.TEXT)
        }
        rbText.isChecked = true
        setMode(IconCanvasView.Mode.TEXT)
    }

    private fun setMode(mode: IconCanvasView.Mode) {
        canvasView.mode = mode
        textPanel.visibility = if (mode == IconCanvasView.Mode.TEXT) View.VISIBLE else View.GONE
        drawPanel.visibility = if (mode == IconCanvasView.Mode.DRAW) View.VISIBLE else View.GONE
        if (mode == IconCanvasView.Mode.DRAW) {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(textInput.windowToken, 0)
            textInput.clearFocus()
        }
        refreshSwatches()
    }

    private fun currentColor() =
        if (canvasView.mode == IconCanvasView.Mode.TEXT) canvasView.textColor else canvasView.brushColor

    private fun setColor(c: Int) {
        if (canvasView.mode == IconCanvasView.Mode.TEXT) canvasView.textColor = c
        else canvasView.brushColor = c
        refreshSwatches()
    }

    private fun refreshSwatches() {
        val cur = currentColor()
        for ((v, c) in swatches) v.background = swatchDrawable(c, c == cur)
        if (::colorPreview.isInitialized) colorPreview.background = swatchDrawable(cur, true)
    }

    private fun swatchDrawable(c: Int, selected: Boolean) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(c)
        if (selected) setStroke(dp(3), Color.rgb(0xC8, 0x10, 0x2E))
        else setStroke(dp(1), Color.rgb(0xB0, 0xB8, 0xC0))
    }

    private fun buildPalette(): View {
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4)) }
        for (c in PALETTE) {
            val v = View(this)
            v.setOnClickListener { setColor(c) }
            row.addView(v, LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(8) })
            swatches.add(v to c)
        }
        hs.addView(row)
        return hs
    }

    /** Barra de tono para elegir cualquier color, con vista previa. */
    private fun buildHueBar(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        colorPreview = View(this)
        row.addView(colorPreview, LinearLayout.LayoutParams(dp(36), dp(36)))
        val hue = SeekBar(this).apply {
            max = 360
            val colors = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 0.85f, 0.95f)) }
            progressDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply {
                cornerRadius = dp(6).toFloat()
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) setColor(Color.HSVToColor(floatArrayOf(p.toFloat(), 0.85f, 0.92f)))
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        row.addView(hue, LinearLayout.LayoutParams(0, dp(28), 1f).apply { leftMargin = dp(8) })
        return row
    }

    private fun buildFontRow(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val fonts = listOf(
            "Condensada" to Typeface.create("sans-serif-condensed", Typeface.BOLD),
            "Sans" to Typeface.create("sans-serif", Typeface.BOLD),
            "Serif" to Typeface.create(Typeface.SERIF, Typeface.BOLD),
            "Mono" to Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        )
        for ((name, tf) in fonts) {
            row.addView(Button(this).apply {
                text = name
                isAllCaps = false
                typeface = tf
                textSize = 12f
                setOnClickListener { canvasView.typeface = tf }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return row
    }

    private fun sectionTitle(t: String) = TextView(this).apply {
        text = t
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.rgb(0x1F, 0x29, 0x33))
        setPadding(0, dp(10), 0, dp(4))
    }

    private fun focusText() {
        textInput.requestFocus()
        getSystemService(InputMethodManager::class.java)?.showSoftInput(textInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun applyIcon() {
        if (!canvasView.hasContent) {
            Toast.makeText(this, "El canvas está vacío: escribe o dibuja algo", Toast.LENGTH_SHORT).show()
            return
        }
        val newLabel = labelInput.text.toString().trim().ifEmpty { label }
        if (newLabel != label && targetId.startsWith("sc_")) ShortcutStore.rename(this, targetId, newLabel)
        label = newLabel
        title = "Icono: $label"
        if (target.action == Intent.ACTION_CALL &&
            checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 1)
        }
        val bmp = canvasView.export(IconShortcuts.iconSize(this))
        val r = IconShortcuts.apply(this, targetId, label, target, bmp)
        Toast.makeText(this, r.message, Toast.LENGTH_LONG).show()
    }

    private fun saveToGallery() {
        if (!canvasView.hasContent) {
            Toast.makeText(this, "El canvas está vacío: escribe o dibuja algo", Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_STORAGE)
            return
        }
        val bmp = canvasView.export(512)
        val name = (labelInput.text.toString().trim().ifEmpty { label }.ifEmpty { "icono" })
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
            Toast.makeText(this, "Guardado en Imágenes/IconoPincel ($name.png)", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "No se pudo guardar: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_STORAGE && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) saveToGallery()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
