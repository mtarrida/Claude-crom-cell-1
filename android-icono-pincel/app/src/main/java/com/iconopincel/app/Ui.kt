package com.iconopincel.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.EditText
import android.widget.TextView

/** Estilo minimal: blanco, tinta negra, grises suaves, sin mayúsculas. */
object Ui {
    const val INK = 0xFF111111.toInt()
    const val MUTED = 0xFF8C8C8C.toInt()
    const val LINE = 0xFFE4E4E4.toInt()
    const val SOFT = 0xFFF3F3F3.toInt()
    const val BG = 0xFFFFFFFF.toInt()

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    fun dpf(ctx: Context, v: Float) = v * ctx.resources.displayMetrics.density

    private fun ripple(content: GradientDrawable?, mask: GradientDrawable) =
        RippleDrawable(ColorStateList.valueOf(Color.argb(0x22, 0, 0, 0)), content, mask)

    private fun rounded(ctx: Context, color: Int, radiusDp: Float, strokeColor: Int? = null) =
        GradientDrawable().apply {
            cornerRadius = dpf(ctx, radiusDp)
            setColor(color)
            if (strokeColor != null) setStroke(dp(ctx, 1), strokeColor)
        }

    fun title(ctx: Context, text: String) = TextView(ctx).apply {
        this.text = text
        textSize = 26f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(INK)
    }

    fun label(ctx: Context, text: String) = TextView(ctx).apply {
        this.text = text
        textSize = 12f
        letterSpacing = 0.04f
        setTextColor(MUTED)
    }

    /** Botón de texto plano. */
    fun textButton(ctx: Context, text: String, onClick: () -> Unit) = TextView(ctx).apply {
        this.text = text
        textSize = 15f
        setTextColor(INK)
        gravity = Gravity.CENTER
        setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8))
        background = ripple(null, rounded(ctx, Color.WHITE, 18f))
        isClickable = true
        setOnClickListener { onClick() }
    }

    /** Botón principal relleno. */
    fun pill(ctx: Context, text: String, onClick: () -> Unit) = TextView(ctx).apply {
        this.text = text
        textSize = 15f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(ctx, 18), dp(ctx, 9), dp(ctx, 18), dp(ctx, 9))
        background = ripple(rounded(ctx, INK, 20f), rounded(ctx, Color.WHITE, 20f))
        isClickable = true
        setOnClickListener { onClick() }
    }

    /** Chip seleccionable. */
    fun chip(ctx: Context, text: String, onClick: () -> Unit) = TextView(ctx).apply {
        this.text = text
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(ctx, 14), dp(ctx, 7), dp(ctx, 14), dp(ctx, 7))
        isClickable = true
        setOnClickListener { onClick() }
        setChip(this, false)
    }

    fun setChip(v: TextView, selected: Boolean) {
        val ctx = v.context
        v.setTextColor(if (selected) Color.WHITE else INK)
        v.background = ripple(
            if (selected) rounded(ctx, INK, 16f) else rounded(ctx, BG, 16f, LINE),
            rounded(ctx, Color.WHITE, 16f)
        )
    }

    fun setEnabled(v: TextView, enabled: Boolean) {
        v.isEnabled = enabled
        v.alpha = if (enabled) 1f else 0.3f
    }

    /** Campo de texto sobre fondo gris suave, sin subrayado. */
    fun field(ctx: Context, hint: String) = EditText(ctx).apply {
        this.hint = hint
        textSize = 16f
        setTextColor(INK)
        setHintTextColor(MUTED)
        background = rounded(ctx, SOFT, 12f)
        setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10))
    }
}
