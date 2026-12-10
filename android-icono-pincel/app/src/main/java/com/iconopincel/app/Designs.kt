package com.iconopincel.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.json.JSONObject
import java.io.File

/**
 * Diseños compartidos ("común") entre varios iconos.
 *
 * Cada destino (app o acceso) tiene su propio diseño (doc_<id>.json). Si está
 * vinculado a un diseño común (shared_<sid>.json), su propio diseño actúa como
 * capa particular que se pinta ENCIMA del común.
 */
object Designs {

    data class Meta(val id: String, val label: String, val uri: String, val pkg: String?) {
        fun intent(): Intent? = try { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) } catch (e: Exception) { null }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("designs", Context.MODE_PRIVATE)
    private fun dir(ctx: Context) = File(ctx.filesDir, "icons").apply { mkdirs() }
    private fun sharedFile(ctx: Context, sid: String) = File(dir(ctx), "shared_$sid.json")

    // ---- metadatos de cada destino (para listar, clonar y propagar cambios)

    fun saveMeta(ctx: Context, m: Meta) {
        val o = JSONObject().put("label", m.label).put("uri", m.uri).put("pkg", m.pkg ?: "")
        prefs(ctx).edit().putString("meta_${m.id}", o.toString()).apply()
    }

    fun meta(ctx: Context, id: String): Meta? {
        val raw = prefs(ctx).getString("meta_$id", null) ?: return null
        return try {
            val o = JSONObject(raw)
            Meta(id, o.optString("label"), o.optString("uri"), o.optString("pkg").ifEmpty { null })
        } catch (e: Exception) { null }
    }

    fun allMeta(ctx: Context): List<Meta> =
        prefs(ctx).all.keys.filter { it.startsWith("meta_") }.mapNotNull { meta(ctx, it.removePrefix("meta_")) }

    // ---- vínculos

    fun sharedId(ctx: Context, id: String): String? = prefs(ctx).getString("link_$id", null)

    fun link(ctx: Context, id: String, sid: String) = prefs(ctx).edit().putString("link_$id", sid).apply()

    fun unlink(ctx: Context, id: String) {
        val sid = sharedId(ctx, id)
        prefs(ctx).edit().remove("link_$id").apply()
        if (sid != null && linkedTargets(ctx, sid).isEmpty()) sharedFile(ctx, sid).delete()
    }

    fun linkedTargets(ctx: Context, sid: String): List<String> =
        prefs(ctx).all.filter { it.key.startsWith("link_") && it.value == sid }.keys.map { it.removePrefix("link_") }

    fun loadShared(ctx: Context, sid: String): String? = sharedFile(ctx, sid).let { if (it.exists()) it.readText() else null }
    fun saveShared(ctx: Context, sid: String, json: String) = sharedFile(ctx, sid).writeText(json)

    /** Crea (si hace falta) un diseño común a partir del diseño del destino [id]. */
    fun ensureShared(ctx: Context, id: String): String {
        sharedId(ctx, id)?.let { return it }
        val sid = "d" + System.currentTimeMillis()
        saveShared(ctx, sid, IconShortcuts.loadDoc(ctx, id) ?: Element.listToJson(emptyList()))
        IconShortcuts.saveDoc(ctx, id, Element.listToJson(emptyList()))
        link(ctx, id, sid)
        return sid
    }

    fun forget(ctx: Context, id: String) {
        unlink(ctx, id)
        prefs(ctx).edit().remove("meta_$id").apply()
    }

    // ---- composición

    /** Común (si lo hay) + capa particular. */
    fun layers(ctx: Context, id: String): List<List<Element>> {
        val sid = sharedId(ctx, id)
        val common = if (sid != null) Element.listFromJson(loadShared(ctx, sid)) else emptyList()
        return listOf(common, Element.listFromJson(IconShortcuts.loadDoc(ctx, id)))
    }

    /** Diseño completo aplanado en una sola lista (para copiar). */
    fun mergedJson(ctx: Context, id: String): String = Element.listToJson(layers(ctx, id).flatten())

    fun hasDesign(ctx: Context, id: String) = layers(ctx, id).any { l -> l.any { it !is TextElement || !it.isBlank } }

    fun render(layers: List<List<Element>>, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        c.scale(size.toFloat(), size.toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (l in layers) for (e in l) if (e !is TextElement || !e.isBlank) e.draw(c, p)
        return bmp
    }

    /**
     * Tras editar un diseño común: vuelve a generar el icono de los demás
     * destinos que lo usan y que ya están en la pantalla de inicio.
     */
    fun propagate(ctx: Context, sid: String, exceptId: String): Int {
        var n = 0
        for (id in linkedTargets(ctx, sid)) {
            if (id == exceptId) continue
            val m = meta(ctx, id) ?: continue
            val intent = m.intent() ?: continue
            val bmp = render(layers(ctx, id), IconShortcuts.iconSize(ctx))
            if (IconShortcuts.updateIfPinned(ctx, id, m.label, intent, bmp)) n++
        }
        return n
    }
}
