package com.todomd

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import java.time.LocalDate

enum class Mode { PLANNED, DONE, TRASH }

/** Один адаптер для трёх списков: Запланировано / Завершённые (карточки) / Корзина. */
class TaskAdapter(
    private val ctx: Context,
    private val mode: Mode,
    private val onCheck: (Task) -> Unit,
    private val onStar: (Task) -> Unit,
    private val onOpen: (Task) -> Unit
) : BaseAdapter() {

    private var items: List<Task> = emptyList()

    fun set(list: List<Task>) {
        items = list
        notifyDataSetChanged()
    }

    override fun getCount() = items.size
    override fun getItem(position: Int): Any = items[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val h = (convertView?.tag as? Holder) ?: Holder()
        h.bind(items[position])
        return h.wrap
    }

    private inner class Holder {
        val wrap = FrameLayout(ctx)
        val card = LinearLayout(ctx)
        val check = ImageView(ctx)
        val title = ctx.label("", 17f, Pal.TEXT)
        val sub = ctx.label("", 13f, Pal.DIM)
        val extra = ctx.label("", 13f, Pal.DIM)
        val star = ImageView(ctx)
        var task: Task? = null

        init {
            wrap.tag = this
            wrap.setPadding(ctx.dp(10), ctx.dp(3), ctx.dp(10), ctx.dp(3))

            card.orientation = LinearLayout.HORIZONTAL
            card.gravity = Gravity.CENTER_VERTICAL
            card.setPadding(ctx.dp(4), ctx.dp(6), ctx.dp(4), ctx.dp(6))
            if (mode != Mode.PLANNED) card.background = ctx.roundBg(Pal.CARD)
            card.foreground = ctx.ripple()
            card.isClickable = true
            card.setOnClickListener { task?.let(onOpen) }

            val p = ctx.dp(12)
            check.setPadding(p, p, p, p)
            check.layoutParams = LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(48))
            check.setOnClickListener { task?.let(onCheck) }

            star.setPadding(p, p, p, p)
            star.layoutParams = LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(48))
            star.setOnClickListener { task?.let(onStar) }

            title.maxLines = 2
            title.ellipsize = TextUtils.TruncateAt.END
            sub.maxLines = 1
            sub.ellipsize = TextUtils.TruncateAt.END

            val col = LinearLayout(ctx)
            col.orientation = LinearLayout.VERTICAL
            col.addView(title)
            col.addView(sub)
            col.addView(extra)

            card.addView(check)
            card.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
            card.addView(star)
            wrap.addView(card, FrameLayout.LayoutParams(MATCH, WRAP))
        }

        fun bind(t: Task) {
            task = t
            title.text = t.title
            title.strike(mode == Mode.DONE || (mode == Mode.TRASH && t.completed != null))
            title.setTextColor(if (mode == Mode.PLANNED) Pal.TEXT else Pal.DIM)

            when (mode) {
                Mode.PLANNED -> {
                    check.setImageResource(R.drawable.ring)
                    check.clearColorFilter()
                }
                Mode.DONE -> {
                    check.setImageResource(R.drawable.circle_done)
                    check.clearColorFilter()
                }
                Mode.TRASH -> {
                    check.setImageResource(R.drawable.ic_undo)
                    check.setColorFilter(Pal.DIM)
                }
            }

            sub.text = subline(t)

            val c = t.completed
            if (mode == Mode.DONE && c != null) {
                extra.visibility = View.VISIBLE
                extra.text = "Выполнено: " + Fmt.dateTime(c)
            } else {
                extra.visibility = View.GONE
            }

            if (mode == Mode.TRASH) {
                star.visibility = View.GONE
            } else {
                star.visibility = View.VISIBLE
                star.setImageResource(if (t.starred) R.drawable.ic_star_filled else R.drawable.ic_star)
                star.setColorFilter(if (t.starred) Pal.BLUE else Pal.DIM)
            }
        }
    }

    /** «Задачи · ✓ 1 из 3 · [календарь] вт, 24 нояб. [повтор]» */
    private fun subline(t: Task): CharSequence {
        val sb = SpannableStringBuilder("Задачи")
        if (t.steps.isNotEmpty()) {
            sb.append(" · ✓ ").append("${t.steps.count { it.done }} из ${t.steps.size}")
        }
        val d = t.due
        if (d != null) {
            val color = if (d.isBefore(LocalDate.now())) Pal.RED else Pal.DIM
            sb.append(" · ")
            appendIcon(sb, R.drawable.ic_event, color)
            val start = sb.length
            sb.append(" ").append(Fmt.date(d))
            sb.setSpan(ForegroundColorSpan(color), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (t.repeat != null) {
            sb.append("  ")
            appendIcon(sb, R.drawable.ic_repeat, Pal.DIM)
        }
        return sb
    }

    private fun appendIcon(sb: SpannableStringBuilder, res: Int, color: Int) {
        val d = ctx.getDrawable(res)!!.mutate()
        d.setTint(color)
        val s = ctx.dp(14)
        d.setBounds(0, 0, s, s)
        val start = sb.length
        sb.append(" ")
        sb.setSpan(ImageSpan(d, ImageSpan.ALIGN_BOTTOM), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
