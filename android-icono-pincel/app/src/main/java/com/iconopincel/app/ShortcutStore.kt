package com.iconopincel.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject

/** Accesos directos creados en la app (desde otra app o un enlace web). */
object ShortcutStore {

    data class Saved(val id: String, val label: String, val uri: String) {
        fun intent(): Intent? = try {
            Intent.parseUri(uri, Intent.URI_INTENT_SCHEME)
        } catch (e: Exception) {
            null
        }
    }

    private const val PREFS = "shortcuts"
    private const val KEY = "list"

    fun all(ctx: Context): List<Saved> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Saved(o.optString("id"), o.optString("label"), o.optString("uri"))
        }
    }

    private fun write(ctx: Context, list: List<Saved>) {
        val arr = JSONArray()
        for (s in list) arr.put(JSONObject().put("id", s.id).put("label", s.label).put("uri", s.uri))
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun get(ctx: Context, id: String) = all(ctx).firstOrNull { it.id == id }

    fun add(ctx: Context, label: String, intent: Intent, originalIcon: Bitmap?): Saved {
        val s = Saved("sc_" + System.currentTimeMillis(), label, intent.toUri(Intent.URI_INTENT_SCHEME))
        write(ctx, all(ctx) + s)
        if (originalIcon != null) IconShortcuts.saveOriginalIcon(ctx, s.id, originalIcon)
        return s
    }

    fun rename(ctx: Context, id: String, label: String) {
        write(ctx, all(ctx).map { if (it.id == id) it.copy(label = label) else it })
    }

    fun delete(ctx: Context, id: String) {
        write(ctx, all(ctx).filter { it.id != id })
        IconShortcuts.deleteFiles(ctx, id)
        Designs.forget(ctx, id)
    }
}
