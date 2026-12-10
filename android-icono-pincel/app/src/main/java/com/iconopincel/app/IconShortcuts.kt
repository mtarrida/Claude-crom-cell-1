package com.iconopincel.app

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import java.io.File

/**
 * Android no permite que una app cambie el icono de OTRA app.
 * Lo que sí permite es crear en la pantalla de inicio un acceso directo
 * ("pinned shortcut") con el icono y el nombre que queramos.
 *
 * Cada destino (una app o un acceso directo) se identifica con un id de shortcut:
 *  - apps:              "icon_<paquete>"
 *  - accesos directos:  "sc_<n>" (ver [ShortcutStore])
 *
 * - Aplicar:   crea (o actualiza si ya existe) el acceso directo con el icono dibujado.
 * - Restaurar: el mismo acceso directo vuelve a mostrar el icono original.
 * - Quitar:    desactiva el acceso directo (el launcher lo elimina o lo atenúa).
 */
object IconShortcuts {

    sealed class Result(val message: String) {
        class Ok(message: String) : Result(message)
        class Error(message: String) : Result(message)
    }

    private fun sm(ctx: Context) = ctx.getSystemService(ShortcutManager::class.java)

    fun appId(pkg: String) = "icon_$pkg"

    private fun dir(ctx: Context) = File(ctx.filesDir, "icons").apply { mkdirs() }
    private fun customFile(ctx: Context, id: String) = File(dir(ctx), "$id.png")
    private fun originalFile(ctx: Context, id: String) = File(dir(ctx), "orig_$id.png")

    /** Icono personalizado aplicado ahora, o null. */
    fun customIcon(ctx: Context, id: String): Bitmap? = load(customFile(ctx, id))
    fun hasCustomIcon(ctx: Context, id: String) = customFile(ctx, id).exists()

    /** Icono original guardado (solo para accesos directos). */
    fun originalIcon(ctx: Context, id: String): Bitmap? = load(originalFile(ctx, id))
    fun saveOriginalIcon(ctx: Context, id: String, bmp: Bitmap) = save(originalFile(ctx, id), bmp)

    /** Diseño editable (trazos y textos) guardado para este destino. */
    private fun docFile(ctx: Context, id: String) = File(dir(ctx), "doc_$id.json")
    fun loadDoc(ctx: Context, id: String): String? = docFile(ctx, id).let { if (it.exists()) it.readText() else null }
    fun saveDoc(ctx: Context, id: String, json: String) = docFile(ctx, id).writeText(json)

    fun deleteFiles(ctx: Context, id: String) {
        customFile(ctx, id).delete()
        originalFile(ctx, id).delete()
        docFile(ctx, id).delete()
    }

    private fun load(f: File): Bitmap? = if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    private fun save(f: File, bmp: Bitmap) = f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

    /** ¿Hay un acceso directo nuestro activo en la pantalla de inicio con este id? */
    fun isPinned(ctx: Context, id: String): Boolean = try {
        sm(ctx).pinnedShortcuts.any { it.id == id && it.isEnabled }
    } catch (e: Exception) {
        false
    }

    /** Tamaño recomendado de icono para accesos directos (limitado para no exceder el binder). */
    fun iconSize(ctx: Context): Int {
        val max = try { sm(ctx).iconMaxWidth } catch (e: Exception) { 256 }
        return max.coerceIn(192, 384)
    }

    fun appLaunchIntent(ctx: Context, pkg: String): Intent? =
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.apply {
            action = Intent.ACTION_MAIN
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }

    fun drawableToBitmap(d: Drawable, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(c)
        return bmp
    }

    fun apply(ctx: Context, id: String, label: String, intent: Intent, icon: Bitmap): Result {
        val r = pin(ctx, id, label, intent, icon, isRestore = false)
        if (r is Result.Ok) save(customFile(ctx, id), icon)
        return r
    }

    /** Actualiza el icono solo si el acceso ya está en la pantalla de inicio (sin pedir nada). */
    fun updateIfPinned(ctx: Context, id: String, label: String, intent: Intent, icon: Bitmap): Boolean {
        if (!isPinned(ctx, id)) return false
        val r = pin(ctx, id, label, intent, icon, isRestore = false)
        if (r is Result.Ok) save(customFile(ctx, id), icon)
        return r is Result.Ok
    }

    fun restore(ctx: Context, id: String, label: String, intent: Intent, original: Bitmap): Result {
        val r = pin(ctx, id, label, intent, original, isRestore = true)
        if (r is Result.Ok) customFile(ctx, id).delete()
        return r
    }

    fun remove(ctx: Context, id: String): Result {
        return try {
            sm(ctx).disableShortcuts(listOf(id), "Acceso directo eliminado")
            customFile(ctx, id).delete()
            Result.Ok("Acceso directo quitado. Si tu launcher lo deja gris, mantenlo pulsado y elimínalo.")
        } catch (e: Exception) {
            Result.Error("No se pudo quitar: ${e.message}")
        }
    }

    private fun pin(ctx: Context, id: String, label: String, intent: Intent, icon: Bitmap, isRestore: Boolean): Result {
        val manager = sm(ctx)
        val launch = Intent(intent)
        // ShortcutInfo exige una acción en el intent
        if (launch.action == null) launch.action = if (launch.data != null) Intent.ACTION_VIEW else Intent.ACTION_MAIN
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val name = label.ifBlank { "Acceso" }
        val info = ShortcutInfo.Builder(ctx, id)
            .setShortLabel(name)
            .setLongLabel(name)
            .setIcon(Icon.createWithBitmap(icon))
            .setIntent(launch)
            .build()

        return try {
            val existing = manager.pinnedShortcuts.firstOrNull { it.id == id }
            if (existing != null) {
                if (!existing.isEnabled) manager.enableShortcuts(listOf(id))
                manager.updateShortcuts(listOf(info))
                Result.Ok(if (isRestore) "Icono original restaurado" else "Icono actualizado en la pantalla de inicio")
            } else {
                if (!manager.isRequestPinShortcutSupported) {
                    return Result.Error("Tu launcher no permite añadir accesos directos")
                }
                val ok = manager.requestPinShortcut(info, null)
                if (ok) Result.Ok(if (isRestore) "Añadiendo icono original…" else "Confirma para añadir el icono a la pantalla de inicio")
                else Result.Error("El launcher rechazó la petición")
            }
        } catch (e: Exception) {
            Result.Error("Error: ${e.message}")
        }
    }
}
