package com.drivedeck.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.TextView

/** Small view helpers so the screens can be built in code without layout files. */
object Ui {
    const val BG = 0xFF0B0F14.toInt()
    const val BG_TOP = 0xFF111B27.toInt()
    const val BG_BOTTOM = 0xFF07090D.toInt()
    const val SURFACE = 0xFF18202B.toInt()
    const val STROKE = 0xFF2A3544.toInt()
    const val SURFACE_ON = 0xFF24506A.toInt()
    /** Buttons must stand out from both the top bar and the floating panel. */
    const val BUTTON = 0xFF2F3846.toInt()
    const val ACCENT = 0xFF4FC3F7.toInt()
    const val TEXT = 0xFFE8EAED.toInt()
    const val MUTED = 0xFF9AA0A6.toInt()

    fun dp(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    /** Short side of the head unit screen in centimetres (28.3 x 15.9 cm, 1920 x 1080 px). */
    const val SCREEN_SHORT_SIDE_CM = 15.9f

    /** Converts centimetres to physical pixels on the head unit, so a 2 cm offset stays 2 cm. */
    fun cmToPx(ctx: Context, cm: Float): Int {
        val m = ctx.resources.displayMetrics
        return (minOf(m.widthPixels, m.heightPixels) * cm / SCREEN_SHORT_SIDE_CM).toInt()
    }

    fun rounded(color: Int, radiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx
        }

    /** Soft vertical gradient used as the screen background. */
    fun backdrop(): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(BG_TOP, BG_BOTTOM))

    /** A card: rounded, slightly lighter than the background, thin outline. */
    fun card(ctx: Context, color: Int = SURFACE): GradientDrawable =
        rounded(color, dp(ctx, 18).toFloat()).apply { setStroke(dp(ctx, 1), STROKE) }

    fun button(ctx: Context, label: String, onClick: () -> Unit): Button =
        Button(ctx).apply {
            text = label
            setTextColor(TEXT)
            isAllCaps = false
            textSize = 17f
            background = rounded(BUTTON, dp(ctx, 14).toFloat())
            setPadding(dp(ctx, 18), dp(ctx, 8), dp(ctx, 18), dp(ctx, 8))
            minWidth = dp(ctx, 56)
            minimumWidth = dp(ctx, 56)
            minHeight = dp(ctx, 56)
            minimumHeight = dp(ctx, 56)
            setOnClickListener { onClick() }
        }

    /** Paints a button as switched on or off. */
    fun setOn(button: Button, on: Boolean) {
        button.background = rounded(if (on) SURFACE_ON else BUTTON, dp(button.context, 14).toFloat())
    }

    fun label(ctx: Context, s: String, sp: Float = 16f, color: Int = TEXT): TextView =
        TextView(ctx).apply {
            text = s
            textSize = sp
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
        }
}
