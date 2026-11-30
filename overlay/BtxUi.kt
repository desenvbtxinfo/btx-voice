package org.pockettts.android.engine

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Pecas visuais do BTX Voice. */
internal object Palette {
    val background = Color.parseColor("#0B1020")
    val card = Color.parseColor("#151D35")
    val field = Color.parseColor("#0F1630")
    val line = Color.parseColor("#2A355C")
    val accent = Color.parseColor("#22D3EE")
    val onAccent = Color.parseColor("#06222A")
    val text = Color.parseColor("#F1F5F9")
    val muted = Color.parseColor("#94A3B8")
    val danger = Color.parseColor("#FB7185")
}

internal enum class Style { PRIMARY, SECONDARY, DANGER }

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

internal fun Context.shape(fill: Int, radius: Int = 14, border: Int? = null) = GradientDrawable().apply {
    setColor(fill)
    setCornerRadius(dp(radius).toFloat())
    if (border != null) setStroke(dp(1), border)
}

internal fun Context.label(value: String, size: Float = 15f, color: Int = Palette.text, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(3), 0, dp(3))
    }

internal fun Context.button(value: String, style: Style = Style.SECONDARY, enabled: Boolean = true, action: () -> Unit) =
    Button(this).apply {
        text = value
        setAllCaps(false)
        textSize = 15f
        gravity = Gravity.CENTER
        minHeight = dp(48)
        minimumHeight = dp(48)
        minWidth = 0
        minimumWidth = 0
        stateListAnimator = null
        setPadding(dp(10), dp(8), dp(10), dp(8))
        val fill = if (style == Style.PRIMARY) Palette.accent else Palette.field
        val border = when (style) {
            Style.PRIMARY -> null
            Style.SECONDARY -> Palette.line
            Style.DANGER -> Palette.danger
        }
        setTextColor(when (style) {
            Style.PRIMARY -> Palette.onAccent
            Style.SECONDARY -> Palette.text
            Style.DANGER -> Palette.danger
        })
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape(fill, 12, border), null)
        isEnabled = enabled
        alpha = if (enabled) 1f else 0.4f
        setOnClickListener { action() }
    }

internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun LinearLayout.add(view: View, top: Int = 8) {
    addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(top) })
}

/** Cartao arredondado adicionado ao final da coluna. */
internal fun LinearLayout.card(build: LinearLayout.() -> Unit) {
    val box = context.column().apply {
        background = context.shape(Palette.card, 18)
        setPadding(context.dp(16), context.dp(14), context.dp(16), context.dp(16))
        build()
    }
    add(box, 12)
}

/** Botoes lado a lado, com a mesma largura. */
internal fun LinearLayout.row(vararg views: View, top: Int = 8) {
    val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    views.forEachIndexed { index, view ->
        line.addView(view, LinearLayout.LayoutParams(0, -1, 1f).apply {
            if (index > 0) leftMargin = context.dp(8)
        })
    }
    add(line, top)
}
