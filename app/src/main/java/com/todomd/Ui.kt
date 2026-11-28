package com.todomd

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

object Pal {
    val BG = Color.parseColor("#141413")
    val CARD = Color.parseColor("#1D1C1A")
    val TEXT = Color.parseColor("#ECEAE4")
    val DIM = Color.parseColor("#8E8B82")
    val DONE = Color.parseColor("#6E6B63")
    val SYNTAX = Color.parseColor("#5C5A54")
    val DIVIDER = Color.parseColor("#2A2926")
    val ACCENT_COLOR = Color.parseColor("#E06D53")
    val SYNC = Color.parseColor("#6B9E78")
    val TAG_BG = Color.parseColor("#22211E")
    val TAG_TEXT = Color.parseColor("#A8A49B")
    val STAR = Color.parseColor("#D48806")
    val STAR_INACTIVE = Color.parseColor("#3A3834")

    val CHIP = CARD
    val BLUE = Color.parseColor("#5C87E6")
    val GREEN = SYNC
    val RED = ACCENT_COLOR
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

fun Context.roundStrokeBg(fill: Int, strokeColor: Int, strokeDp: Float = 1f, radiusDp: Int = 12): GradientDrawable =
    GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        setStroke(dp(strokeDp.toInt()).coerceAtLeast(1), strokeColor)
    }

fun Context.label(text: CharSequence, sp: Float, color: Int, bold: Boolean = false, mono: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        if (mono) typeface = Typeface.MONOSPACE
    }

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
    setBackgroundColor(Pal.DIVIDER)
    layoutParams = LinearLayout.LayoutParams(MATCH, dp(1))
}

fun TextView.strike(on: Boolean) {
    paintFlags = if (on) paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
    else paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
}

fun Activity.setupSystemBars() {
    try {
        window.statusBarColor = Pal.BG
        window.navigationBarColor = Pal.BG
    } catch (_: Exception) {}
}

fun Activity.header(title: String, color: Int, back: Boolean, menu: ((View) -> Unit)? = null): View {
    setupSystemBars()
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val top = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(6), dp(8), dp(4))
    }
    if (back) {
        top.addView(icon(R.drawable.ic_back, Pal.TEXT) { finish() })
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
    } else {
        val t = label(title, 28f, color, true).apply { setPadding(dp(20), dp(16), dp(8), dp(10)) }
        top.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
    }
    if (menu != null) top.addView(icon(R.drawable.ic_more, Pal.DIM) { v -> menu(v) })
    col.addView(top)
    if (back) {
        col.addView(label(title, 28f, color, true).apply { setPadding(dp(20), dp(4), dp(20), dp(12)) })
    }
    col.addView(divider())
    return col
}

data class PaperMenuItem(
    val title: String,
    val iconRes: Int? = null,
    val isDividerAfter: Boolean = false,
    val onClick: () -> Unit
)

fun Activity.showPaperMenu(
    anchor: View,
    items: List<PaperMenuItem>,
    alignRight: Boolean = true
) {
    val context = this
    val popup = PopupWindow(context)

    val container = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = roundStrokeBg(Pal.CARD, Pal.DIVIDER, 1f, 10)
        setPadding(dp(6), dp(6), dp(6), dp(6))
    }

    val outValue = TypedValue()
    context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)

    for (item in items) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setBackgroundResource(outValue.resourceId)
            setPadding(dp(12), dp(10), dp(16), dp(10))
            setOnClickListener {
                popup.dismiss()
                item.onClick()
            }
        }

        if (item.iconRes != null) {
            val iv = ImageView(context).apply {
                setImageResource(item.iconRes)
                setColorFilter(Pal.DIM)
            }
            row.addView(iv, LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                marginEnd = dp(12)
            })
        }

        val tv = TextView(context).apply {
            text = item.title
            textSize = 14.5f
            setTextColor(Pal.TEXT)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        row.addView(tv, LinearLayout.LayoutParams(WRAP, WRAP))

        container.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))

        if (item.isDividerAfter) {
            val div = View(context).apply {
                setBackgroundColor(Pal.DIVIDER)
            }
            container.addView(div, LinearLayout.LayoutParams(MATCH, dp(1)).apply {
                topMargin = dp(4)
                bottomMargin = dp(4)
            })
        }
    }

    popup.contentView = container
    popup.isFocusable = true
    popup.isOutsideTouchable = true
    popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
        popup.elevation = 0f
    }

    container.measure(
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    )
    val width = container.measuredWidth.coerceAtLeast(dp(190))
    popup.width = width
    popup.height = WRAP

    val xOffset = if (alignRight) -width + anchor.width - dp(12) else 0
    popup.showAsDropDown(anchor, xOffset, dp(4))
}
