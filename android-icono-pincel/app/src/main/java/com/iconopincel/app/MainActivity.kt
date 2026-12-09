package com.iconopincel.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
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

    private var allApps: List<AppEntry> = emptyList()
    private var shown: List<AppEntry> = emptyList()
    private lateinit var adapter: AppsAdapter
    private lateinit var progress: ProgressBar
    private lateinit var search: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.app_name)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), 0)
        }

        root.addView(TextView(this).apply {
            text = "1. Elige una app  ·  2. Dibuja o escribe su icono  ·  3. Aplícalo.\n" +
                "Se crea un acceso directo con tu icono. Para que sustituya al original, " +
                "quita el icono original de la pantalla de inicio (mantener pulsado → Quitar, no desinstalar)."
            textSize = 13f
            setTextColor(Color.rgb(0x52, 0x60, 0x6D))
            setPadding(0, 0, 0, dp(8))
        })

        search = EditText(this).apply {
            hint = "Buscar app…"
            setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = filter()
            })
        }
        root.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        progress = ProgressBar(this)
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(24)
        })

        adapter = AppsAdapter()
        val list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            divider = null
            setOnItemClickListener { _, _, pos, _ -> openEditor(shown[pos]) }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized) adapter.notifyDataSetChanged()
    }

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.packageName != packageName }
                .distinctBy { it.activityInfo.packageName }
                .map {
                    AppEntry(
                        it.activityInfo.packageName,
                        it.loadLabel(pm).toString(),
                        it.loadIcon(pm)
                    )
                }
                .sortedBy { it.label.lowercase() }
            runOnUiThread {
                allApps = apps
                progress.visibility = View.GONE
                filter()
            }
        }.start()
    }

    private fun filter() {
        val q = search.text.toString().trim().lowercase()
        // Primero las personalizadas, luego el resto
        val base = if (q.isEmpty()) allApps else allApps.filter { it.label.lowercase().contains(q) }
        shown = base.sortedByDescending { IconShortcuts.hasCustomIcon(this, it.pkg) }
        adapter.notifyDataSetChanged()
    }

    private fun openEditor(app: AppEntry) {
        startActivity(Intent(this, EditorActivity::class.java)
            .putExtra(EditorActivity.EXTRA_PKG, app.pkg)
            .putExtra(EditorActivity.EXTRA_LABEL, app.label))
    }

    private fun restore(app: AppEntry) {
        AlertDialog.Builder(this)
            .setTitle("Restaurar icono de ${app.label}")
            .setMessage("El acceso directo volverá a mostrar el icono original de la app, en el mismo sitio.\n\n" +
                "También puedes quitar el acceso directo por completo.")
            .setPositiveButton("Restaurar original") { _, _ ->
                show(IconShortcuts.restore(this, app.pkg, app.label, app.icon))
                filter()
            }
            .setNeutralButton("Quitar acceso") { _, _ ->
                show(IconShortcuts.remove(this, app.pkg))
                filter()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun show(r: IconShortcuts.Result) =
        Toast.makeText(this, r.message, Toast.LENGTH_LONG).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private inner class AppsAdapter : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val holder = (convertView?.tag as? Holder) ?: Holder()
            val app = shown[position]
            holder.icon.setImageDrawable(app.icon)
            holder.name.text = app.label

            val custom = IconShortcuts.hasCustomIcon(this@MainActivity, app.pkg)
            val pinned = IconShortcuts.isPinned(this@MainActivity, app.pkg)
            if (custom) {
                holder.custom.visibility = View.VISIBLE
                holder.custom.setImageBitmap(IconShortcuts.customIcon(this@MainActivity, app.pkg))
                holder.status.text = if (pinned) "Icono personalizado aplicado" else "Icono personalizado (acceso no encontrado)"
            } else {
                holder.custom.visibility = View.GONE
                holder.custom.setImageDrawable(null)
                holder.status.text = if (pinned) "Acceso directo con icono original" else ""
            }
            holder.status.visibility = if (holder.status.text.isEmpty()) View.GONE else View.VISIBLE
            holder.restore.visibility = if (custom || pinned) View.VISIBLE else View.GONE
            holder.restore.setOnClickListener { restore(app) }
            return holder.row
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
        val custom = ImageView(this@MainActivity).apply {
            setBackgroundColor(Color.rgb(0xEE, 0xEE, 0xEE))
        }
        val name = TextView(this@MainActivity).apply {
            textSize = 16f; setTextColor(Color.rgb(0x1F, 0x29, 0x33)); setTypeface(typeface, Typeface.BOLD)
        }
        val status = TextView(this@MainActivity).apply {
            textSize = 12f; setTextColor(Color.rgb(0xC8, 0x10, 0x2E))
        }
        val restore = Button(this@MainActivity).apply {
            text = "Restaurar"; isAllCaps = false; isFocusable = false
        }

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
}
