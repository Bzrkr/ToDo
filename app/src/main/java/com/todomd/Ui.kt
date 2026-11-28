package com.todomd

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

object Pal {
    val BG = Color.parseColor("#1B1B1D")
    val CARD = Color.parseColor("#2A2A2C")
    val TEXT = Color.parseColor("#E6E6E6")
    val DIM = Color.parseColor("#9AA0A6")
    val BLUE = Color.parseColor("#8AB4F8")
    val GREEN = Color.parseColor("#57B889")
    val RED = Color.parseColor("#F28B82")
    val CHIP = Color.parseColor("#3C4043")
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.ripple(): Drawable? {
    val a = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
    val d = a.getDrawable(0)
    a.recycle()
    return d
}

fun Context.circleBg(fill: Int): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(fill)
}

fun Context.roundBg(fill: Int, radiusDp: Int = 12): GradientDrawable = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = dp(radiusDp).toFloat()
}

fun Context.label(text: CharSequence, sp: Float, color: Int, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

/** Векторная иконка нужного цвета; [box] — размер области нажатия в dp. */
fun Context.icon(
    res: Int,
    tint: Int?,
    box: Int = 48,
    pad: Int = 12,
    click: ((View) -> Unit)? = null
): ImageView {
    val v = ImageView(this)
    v.setImageResource(res)
    if (tint != null) v.setColorFilter(tint)
    v.setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    v.layoutParams = LinearLayout.LayoutParams(dp(box), dp(box))
    if (click != null) {
        v.setOnClickListener { click(it) }
        v.background = ripple()
    }
    return v
}

fun Context.divider(): View = View(this).apply {
    setBackgroundColor(Pal.CHIP)
    layoutParams = LinearLayout.LayoutParams(MATCH, dp(1))
}

fun TextView.strike(on: Boolean) {
    paintFlags = if (on) paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
    else paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
}

/** Шапка экрана: [назад] ... [меню], под ней — крупный заголовок. Без «назад» заголовок в одной строке с меню. */
fun Activity.header(title: String, color: Int, back: Boolean, menu: ((View) -> Unit)?): View {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    if (back) {
        top.addView(icon(R.drawable.ic_back, Pal.TEXT) { finish() })
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
    } else {
        val t = label(title, 30f, color, true).apply { setPadding(dp(20), dp(10), dp(8), dp(6)) }
        top.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
    }
    if (menu != null) top.addView(icon(R.drawable.ic_more, Pal.TEXT) { v -> menu(v) })
    col.addView(top)
    if (back) {
        col.addView(label(title, 30f, color, true).apply { setPadding(dp(20), dp(2), dp(20), dp(10)) })
    }
    return col
}
