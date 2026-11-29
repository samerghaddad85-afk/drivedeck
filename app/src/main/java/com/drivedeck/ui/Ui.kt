package com.drivedeck.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.TextView

/** Small view helpers so the screens can be built in code without layout files. */
object Ui {
    const val BG = 0xFF0E1116.toInt()
    const val SURFACE = 0xFF1A1F27.toInt()
    const val SURFACE_ON = 0xFF24506A.toInt()
    /** Buttons must stand out from both the top bar and the floating panel. */
    const val BUTTON = 0xFF2F3846.toInt()
    const val ACCENT = 0xFF4FC3F7.toInt()
    const val TEXT = 0xFFE8EAED.toInt()
    const val MUTED = 0xFF9AA0A6.toInt()

    fun dp(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(color: Int, radiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx
        }

    fun button(ctx: Context, label: String, onClick: () -> Unit): Button =
        Button(ctx).apply {
            text = label
            setTextColor(TEXT)
            isAllCaps = false
            textSize = 16f
            background = rounded(BUTTON, dp(ctx, 12).toFloat())
            minWidth = dp(ctx, 52)
            minimumWidth = dp(ctx, 52)
            minHeight = dp(ctx, 52)
            minimumHeight = dp(ctx, 52)
            setOnClickListener { onClick() }
        }

    /** Paints a button as switched on or off. */
    fun setOn(button: Button, on: Boolean) {
        button.background = rounded(if (on) SURFACE_ON else BUTTON, dp(button.context, 12).toFloat())
    }

    fun label(ctx: Context, s: String, sp: Float = 16f, color: Int = TEXT): TextView =
        TextView(ctx).apply {
            text = s
            textSize = sp
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
        }
}
