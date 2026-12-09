package com.iconopincel.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    data class AppEntry(val pkg: String, val label: String, val icon: Drawable)
    data class Provider(val component: ComponentName, val label: String, val appLabel: String, val icon: Drawable)

    /** Filas de la lista (las dos pestañas comparten la misma ListView). */
    private sealed class Row {
        class Header(val text: String) : Row()
        class Info(val text: String) : Row()
        class App(val app: AppEntry) : Row()
        class Saved(val s: ShortcutStore.Saved) : Row()
        class Prov(val p: Provider) : Row()
        object Web : Row()
    }

    private var allApps: List<AppEntry> = emptyList()
    private var providers: List<Provider> = emptyList()
    private var rows: List<Row> = emptyList()
    private var tabShortcuts = false

    private lateinit var adapter: RowsAdapter
    private lateinit var progress: ProgressBar
    private lateinit var search: EditText
    private lateinit var tabApps: Button
    private lateinit var tabSc: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.app_name)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), 0)
        }

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabApps = tabButton("Apps") { tabShortcuts = false; refresh() }
        tabSc = tabButton("Accesos directos") { tabShortcuts = true; refresh() }
        tabs.addView(tabApps, LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(4) })
        tabs.addView(tabSc, LinearLayout.LayoutParams(0, dp(44), 1f).apply { leftMargin = dp(4) })
        root.addView(tabs)

        search = EditText(this).apply {
            hint = "Buscar…"
            setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = refresh()
            })
        }
        root.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        progress = ProgressBar(this)
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(24)
        })

        adapter = RowsAdapter()
        val list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            divider = null
            setOnItemClickListener { _, _, pos, _ -> onRowClick(rows[pos]) }
            setOnItemLongClickListener { _, _, pos, _ -> onRowLongClick(rows[pos]) }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        loadData()
        handleShare(intent)
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized) refresh()
    }

    private fun tabButton(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun styleTabs() {
        for ((b, sel) in listOf(tabApps to !tabShortcuts, tabSc to tabShortcuts)) {
            b.background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(if (sel) Color.rgb(0x1F, 0x29, 0x33) else Color.rgb(0xE6, 0xE9, 0xEC))
            }
            b.setTextColor(if (sel) Color.WHITE else Color.rgb(0x1F, 0x29, 0x33))
        }
    }

    private fun loadData() {
        Thread {
            val pm = packageManager
            val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filter { it.activityInfo.packageName != packageName }
                .distinctBy { it.activityInfo.packageName }
                .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
                .sortedBy { it.label.lowercase() }
            val provs = pm.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0)
                .filter { it.activityInfo.packageName != packageName }
                .map {
                    val appLabel = try {
                        pm.getApplicationLabel(it.activityInfo.applicationInfo).toString()
                    } catch (e: Exception) { "" }
                    Provider(
                        ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                        it.loadLabel(pm).toString(), appLabel, it.loadIcon(pm)
                    )
                }
                .sortedBy { it.label.lowercase() }
            runOnUiThread {
                allApps = apps
                providers = provs
                progress.visibility = View.GONE
                refresh()
            }
        }.start()
    }

    private fun refresh() {
        styleTabs()
        val q = search.text.toString().trim().lowercase()
        fun match(s: String) = q.isEmpty() || s.lowercase().contains(q)
        val out = ArrayList<Row>()
        if (!tabShortcuts) {
            out.add(Row.Info("Elige una app, dibuja o escribe su icono y aplícalo. Se crea un acceso directo con tu icono: " +
                "quita el icono original de la pantalla de inicio (mantener pulsado → Quitar, no desinstalar)."))
            out.addAll(allApps.filter { match(it.label) }
                .sortedByDescending { IconShortcuts.hasCustomIcon(this, IconShortcuts.appId(it.pkg)) }
                .map { Row.App(it) })
        } else {
            val saved = ShortcutStore.all(this).filter { match(it.label) }
            out.add(Row.Header("Mis accesos directos"))
            if (saved.isEmpty()) out.add(Row.Info("Aún no hay ninguno. Crea uno abajo. (Mantén pulsado uno para renombrarlo u olvidarlo.)"))
            out.addAll(saved.map { Row.Saved(it) })
            out.add(Row.Header("Crear acceso directo"))
            out.add(Row.Info("Android no deja leer los accesos directos que ya hay en la pantalla de inicio; " +
                "créalos aquí de nuevo desde la app correspondiente y luego personaliza su icono."))
            out.add(Row.Info("Accesos de Claude (artifacts) u otras webs: en Claude pulsa Compartir en el artifact y elige " +
                "Icono Pincel, o copia su enlace y usa \"Enlace web\". Después quita el acceso antiguo de la pantalla de inicio."))
            if (match("enlace web url claude artifact")) out.add(Row.Web)
            out.addAll(providers.filter { match(it.label) || match(it.appLabel) }.map { Row.Prov(it) })
        }
        rows = out
        adapter.notifyDataSetChanged()
    }

    // ------------------------------------------------------------------ acciones

    private fun onRowClick(r: Row) {
        when (r) {
            is Row.App -> openEditor(IconShortcuts.appId(r.app.pkg), r.app.label,
                IconShortcuts.appLaunchIntent(this, r.app.pkg) ?: return toast("Esta app no se puede abrir"), r.app.pkg)
            is Row.Saved -> openEditor(r.s.id, r.s.label, r.s.intent() ?: return toast("Acceso directo dañado"),
                r.s.intent()?.component?.packageName ?: r.s.intent()?.`package`)
            is Row.Prov -> {
                pendingProvider = r.p
                try {
                    startActivityForResult(Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(r.p.component), REQ_CREATE)
                } catch (e: Exception) {
                    toast("No se pudo abrir: ${e.message}")
                }
            }
            Row.Web -> askWebLink()
            else -> {}
        }
    }

    private fun onRowLongClick(r: Row): Boolean {
        if (r !is Row.Saved) return false
        AlertDialog.Builder(this)
            .setTitle(r.s.label)
            .setItems(arrayOf("Renombrar", "Olvidar (quitar de la lista)")) { _, which ->
                if (which == 0) askText("Nombre", r.s.label) { ShortcutStore.rename(this, r.s.id, it); refresh() }
                else { ShortcutStore.delete(this, r.s.id); refresh() }
            }
            .show()
        return true
    }

    private fun openEditor(id: String, label: String, intent: Intent, pkg: String?) {
        startActivity(Intent(this, EditorActivity::class.java)
            .putExtra(EditorActivity.EXTRA_ID, id)
            .putExtra(EditorActivity.EXTRA_LABEL, label)
            .putExtra(EditorActivity.EXTRA_INTENT_URI, intent.toUri(Intent.URI_INTENT_SCHEME))
            .putExtra(EditorActivity.EXTRA_PKG, pkg))
    }

    private var pendingProvider: Provider? = null
    private var webIcon: Bitmap? = null

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_CREATE || resultCode != RESULT_OK || data == null) return
        val prov = pendingProvider

        val target: Intent? = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT)
        if (target == null) {
            // Sistema moderno (ShortcutManager): solo el launcher puede usarlos
            val req = try { getSystemService(LauncherApps::class.java)?.getPinItemRequest(data) } catch (e: Exception) { null }
            val name = req?.shortcutInfo?.shortLabel ?: prov?.label ?: "Este acceso"
            AlertDialog.Builder(this)
                .setTitle("No se puede personalizar")
                .setMessage("\"$name\" usa el sistema nuevo de accesos directos de Android, que solo el launcher puede usar. " +
                    "Prueba con otra opción o con un enlace web.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        val label = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME) ?: prov?.label ?: "Acceso"
        val size = IconShortcuts.iconSize(this)
        var icon: Bitmap? = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON)
        if (icon == null) {
            val res: Intent.ShortcutIconResource? = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE)
            if (res != null) icon = try {
                val r = packageManager.getResourcesForApplication(res.packageName)
                val d = r.getDrawable(r.getIdentifier(res.resourceName, null, null), null)
                IconShortcuts.drawableToBitmap(d, size)
            } catch (e: Exception) { null }
        }
        if (icon == null && prov != null) icon = IconShortcuts.drawableToBitmap(prov.icon, size)

        // Avisar si el destino no se puede abrir desde otra app
        val ai = packageManager.resolveActivity(target, 0)?.activityInfo
        if (ai != null && !ai.exported) toast("Aviso: puede que este acceso no se abra desde otra app")
        if (target.action == Intent.ACTION_CALL) ensureCallPermission()

        val s = ShortcutStore.add(this, label, target, icon)
        tabShortcuts = true
        refresh()
        openEditor(s.id, s.label, target, target.component?.packageName ?: target.`package`)
    }

    private fun ensureCallPermission() {
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), REQ_CALL)
        }
    }

    /** Enlace compartido desde otra app (p. ej. "Compartir" de un artifact en Claude). */
    private fun handleShare(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val link = Regex("""https?://\S+""").find(text)?.value
        if (link == null) { toast("No se encontró ningún enlace en lo compartido"); return }
        val subject = i.getStringExtra(Intent.EXTRA_SUBJECT)
            ?: i.getStringExtra(Intent.EXTRA_TITLE)
            ?: text.replace(link, "").trim().lines().firstOrNull { it.isNotBlank() }?.take(40)
            ?: ""
        tabShortcuts = true
        setIntent(Intent(this, MainActivity::class.java))
        askWebLink(subject, link)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun askWebLink(prefName: String = "", prefUrl: String = "") {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val name = EditText(this).apply { hint = "Nombre"; setText(prefName) }
        val url = EditText(this).apply {
            hint = "https://…"; setText(prefUrl)
            inputType = InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_CLASS_TEXT
        }
        box.addView(name); box.addView(url)
        AlertDialog.Builder(this)
            .setTitle("Enlace web")
            .setView(box)
            .setPositiveButton("Siguiente") { _, _ ->
                var u = url.text.toString().trim()
                if (u.isEmpty()) return@setPositiveButton
                if (!u.contains("://")) u = "https://$u"
                val uri = Uri.parse(u)
                val label = name.text.toString().trim().ifEmpty { uri.host ?: u }
                chooseOpener(label, uri)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Elige con qué app se abrirá el enlace (p. ej. la app de Claude o el navegador). */
    private fun chooseOpener(label: String, uri: Uri) {
        val view = Intent(Intent.ACTION_VIEW, uri)
        val handlers = packageManager.queryIntentActivities(view, PackageManager.MATCH_ALL)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != packageName }
            .sortedByDescending { it.activityInfo.packageName.contains("anthropic") || it.activityInfo.packageName.contains("claude") }
        val names = listOf("Predeterminado del sistema") + handlers.map { it.loadLabel(packageManager).toString() }
        AlertDialog.Builder(this)
            .setTitle("Abrir \"$label\" con…")
            .setItems(names.toTypedArray()) { _, which ->
                val intent = Intent(Intent.ACTION_VIEW, uri)
                var orig: Bitmap = letterIcon(label)
                if (which > 0) {
                    val ai = handlers[which - 1].activityInfo
                    intent.setPackage(ai.packageName)
                    orig = IconShortcuts.drawableToBitmap(handlers[which - 1].loadIcon(packageManager), IconShortcuts.iconSize(this))
                }
                val s = ShortcutStore.add(this, label, intent, orig)
                refresh()
                openEditor(s.id, s.label, intent, intent.`package`)
            }
            .show()
    }

    /** Icono "original" para enlaces web: inicial sobre un círculo. */
    private fun letterIcon(label: String): Bitmap {
        val size = IconShortcuts.iconSize(this)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0x1E, 0x88, 0xE5) }
        c.drawCircle(size / 2f, size / 2f, size * 0.46f, p)
        p.color = Color.WHITE
        p.textSize = size * 0.5f
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        val t = label.trim()
        val ch = if (t.isEmpty()) "?" else t.substring(0, t.offsetByCodePoints(0, 1)).uppercase()
        c.drawText(ch, size / 2f, size / 2f - (p.descent() + p.ascent()) / 2f, p)
        return bmp
    }

    private fun askText(title: String, value: String, onOk: (String) -> Unit) {
        val e = EditText(this).apply { setText(value); setSingleLine() }
        AlertDialog.Builder(this).setTitle(title).setView(e)
            .setPositiveButton("OK") { _, _ -> e.text.toString().trim().takeIf { it.isNotEmpty() }?.let(onOk) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun restoreDialog(id: String, label: String, intent: Intent?, original: () -> Bitmap?) {
        AlertDialog.Builder(this)
            .setTitle("Restaurar icono de $label")
            .setMessage("El acceso directo volverá a mostrar el icono original, en el mismo sitio.\n\n" +
                "También puedes quitar el acceso directo por completo.")
            .setPositiveButton("Restaurar original") { _, _ ->
                val o = original()
                if (intent == null || o == null) toast("No se encontró el icono original")
                else show(IconShortcuts.restore(this, id, label, intent, o))
                refresh()
            }
            .setNeutralButton("Quitar acceso") { _, _ ->
                show(IconShortcuts.remove(this, id))
                refresh()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun show(r: IconShortcuts.Result) = toast(r.message)
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ lista

    private inner class RowsAdapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = when (rows[position]) {
            is Row.Header, is Row.Info -> 0
            else -> 1
        }
        override fun isEnabled(position: Int) = getItemViewType(position) == 1

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val r = rows[position]
            if (r is Row.Header || r is Row.Info) {
                val tv = (convertView as? TextView) ?: TextView(this@MainActivity)
                if (r is Row.Header) {
                    tv.text = r.text; tv.textSize = 15f
                    tv.setTypeface(null, Typeface.BOLD)
                    tv.setTextColor(Color.rgb(0x1F, 0x29, 0x33))
                    tv.setPadding(0, dp(14), 0, dp(4))
                } else if (r is Row.Info) {
                    tv.text = r.text; tv.textSize = 12.5f
                    tv.setTypeface(null, Typeface.NORMAL)
                    tv.setTextColor(Color.rgb(0x52, 0x60, 0x6D))
                    tv.setPadding(0, dp(4), 0, dp(6))
                }
                return tv
            }
            val h = (convertView?.tag as? Holder) ?: Holder()
            h.restore.visibility = View.GONE
            h.custom.visibility = View.GONE
            h.status.visibility = View.GONE
            h.icon.setImageDrawable(null)
            when (r) {
                is Row.App -> {
                    val id = IconShortcuts.appId(r.app.pkg)
                    h.icon.setImageDrawable(r.app.icon)
                    h.name.text = r.app.label
                    bindStatus(h, id) {
                        restoreDialog(id, r.app.label, IconShortcuts.appLaunchIntent(this@MainActivity, r.app.pkg)) {
                            IconShortcuts.drawableToBitmap(r.app.icon, IconShortcuts.iconSize(this@MainActivity))
                        }
                    }
                }
                is Row.Saved -> {
                    h.icon.setImageBitmap(IconShortcuts.originalIcon(this@MainActivity, r.s.id))
                    h.name.text = r.s.label
                    bindStatus(h, r.s.id) {
                        restoreDialog(r.s.id, r.s.label, r.s.intent()) {
                            IconShortcuts.originalIcon(this@MainActivity, r.s.id)
                        }
                    }
                }
                is Row.Prov -> {
                    h.icon.setImageDrawable(r.p.icon)
                    h.name.text = r.p.label
                    if (r.p.appLabel.isNotEmpty() && r.p.appLabel != r.p.label) {
                        h.status.text = r.p.appLabel
                        h.status.setTextColor(Color.rgb(0x52, 0x60, 0x6D))
                        h.status.visibility = View.VISIBLE
                    }
                }
                Row.Web -> {
                    h.icon.setImageBitmap(webIcon ?: letterIcon("🌐").also { webIcon = it })
                    h.name.text = "Enlace web (URL)"
                }
                else -> {}
            }
            return h.row
        }

        private fun bindStatus(h: Holder, id: String, onRestore: () -> Unit) {
            val custom = IconShortcuts.hasCustomIcon(this@MainActivity, id)
            val pinned = IconShortcuts.isPinned(this@MainActivity, id)
            if (custom) {
                h.custom.visibility = View.VISIBLE
                h.custom.setImageBitmap(IconShortcuts.customIcon(this@MainActivity, id))
            }
            val st = when {
                custom && pinned -> "Icono personalizado aplicado"
                custom -> "Icono personalizado (acceso no encontrado)"
                pinned -> "Acceso directo con icono original"
                else -> ""
            }
            if (st.isNotEmpty()) {
                h.status.text = st
                h.status.setTextColor(Color.rgb(0xC8, 0x10, 0x2E))
                h.status.visibility = View.VISIBLE
            }
            if (custom || pinned) {
                h.restore.visibility = View.VISIBLE
                h.restore.setOnClickListener { onRestore() }
            }
        }
    }

    private inner class Holder {
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        val icon = ImageView(this@MainActivity)
        val custom = ImageView(this@MainActivity).apply { setBackgroundColor(Color.rgb(0xEE, 0xEE, 0xEE)) }
        val name = TextView(this@MainActivity).apply {
            textSize = 16f; setTextColor(Color.rgb(0x1F, 0x29, 0x33)); setTypeface(typeface, Typeface.BOLD)
        }
        val status = TextView(this@MainActivity).apply { textSize = 12f }
        val restore = Button(this@MainActivity).apply { text = "Restaurar"; isAllCaps = false; isFocusable = false }

        init {
            row.addView(icon, LinearLayout.LayoutParams(dp(44), dp(44)))
            row.addView(custom, LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(6) })
            val texts = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(8), 0)
                addView(name); addView(status)
            }
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(restore)
            row.tag = this
        }
    }

    companion object {
        private const val REQ_CREATE = 1
        private const val REQ_CALL = 2
    }
}
