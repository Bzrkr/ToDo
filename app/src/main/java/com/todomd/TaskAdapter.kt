package com.todomd

import android.content.Context
import android.graphics.Typeface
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
import android.widget.TextView
import java.time.LocalDate

enum class Mode { PLANNED, DONE, TRASH }

class TaskAdapter(
    private val ctx: Context,
    private val mode: Mode,
    private val onCheck: (Task) -> Unit,
    private val onStar: (Task) -> Unit,
    private val onOpen: (Task) -> Unit
) : BaseAdapter() {

    private var items: List<Task> = emptyList()
    private var highlightQuery: String = ""

    fun set(list: List<Task>, query: String = "") {
        items = list
        highlightQuery = query.trim()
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
        val title = TextView(ctx).apply {
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Pal.TEXT)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(ctx.dp(3).toFloat(), 1f)
        }
        val sub = ctx.label("", 12f, Pal.DIM, mono = true)
        val extra = ctx.label("", 11f, Pal.DIM, mono = true)
        val star = ImageView(ctx)
        var task: Task? = null

        init {
            wrap.tag = this
            wrap.setPadding(0, 0, 0, 0)

            card.orientation = LinearLayout.HORIZONTAL
            card.gravity = Gravity.TOP
            card.setPadding(ctx.dp(16), ctx.dp(6), ctx.dp(16), ctx.dp(6))
            card.foreground = ctx.ripple()
            card.isClickable = true
            card.setOnClickListener { task?.let(onOpen) }

            check.setPadding(ctx.dp(10), ctx.dp(6), ctx.dp(10), ctx.dp(10))
            check.layoutParams = LinearLayout.LayoutParams(ctx.dp(40), ctx.dp(40)).apply {
                topMargin = ctx.dp(2)
            }
            check.setOnClickListener { task?.let(onCheck) }

            star.setPadding(ctx.dp(10), ctx.dp(6), ctx.dp(10), ctx.dp(10))
            star.layoutParams = LinearLayout.LayoutParams(ctx.dp(40), ctx.dp(40)).apply {
                topMargin = ctx.dp(2)
            }
            star.setOnClickListener { task?.let(onStar) }

            sub.maxLines = 1
            sub.ellipsize = TextUtils.TruncateAt.END

            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ctx.dp(8), ctx.dp(8), ctx.dp(8), ctx.dp(4))
            }
            col.addView(title)
            col.addView(sub)
            col.addView(extra)

            card.addView(check)
            card.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
            card.addView(star)

            val rootCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
            }
            rootCol.addView(card, LinearLayout.LayoutParams(MATCH, WRAP))
            val lineDivider = View(ctx).apply {
                setBackgroundColor(Pal.DIVIDER)
            }
            rootCol.addView(lineDivider, LinearLayout.LayoutParams(MATCH, ctx.dp(1)).apply {
                setMargins(ctx.dp(64), 0, ctx.dp(16), 0)
            })

            wrap.addView(rootCol, FrameLayout.LayoutParams(MATCH, WRAP))
        }

        fun bind(t: Task) {
            task = t
            val isDone = mode == Mode.DONE || (mode == Mode.TRASH && t.completed != null)
            title.strike(isDone)
            title.setTextColor(if (isDone) Pal.DONE else Pal.TEXT)

            if (highlightQuery.isNotEmpty()) {
                title.text = highlightText(t.title, highlightQuery, Pal.ACCENT_COLOR)
            } else {
                title.text = t.title
            }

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
            val matchSnippet = if (highlightQuery.isNotEmpty() && !t.title.contains(highlightQuery, ignoreCase = true)) {
                val matchingStep = t.steps.firstOrNull { it.text.contains(highlightQuery, ignoreCase = true) }
                if (matchingStep != null) {
                    highlightText("Шаг: ${matchingStep.text}", highlightQuery, Pal.ACCENT_COLOR)
                } else if (t.note.contains(highlightQuery, ignoreCase = true)) {
                    val snippet = extractSnippet(t.note, highlightQuery)
                    highlightText("Заметка: $snippet", highlightQuery, Pal.ACCENT_COLOR)
                } else null
            } else null

            if (matchSnippet != null) {
                extra.visibility = View.VISIBLE
                if (mode == Mode.DONE && c != null) {
                    val sb = SpannableStringBuilder("Выполнено: ${Fmt.dateTime(c)} · ")
                    sb.append(matchSnippet)
                    extra.text = sb
                } else {
                    extra.text = matchSnippet
                }
            } else if (mode == Mode.DONE && c != null) {
                extra.visibility = View.VISIBLE
                extra.text = "Выполнено: " + Fmt.dateTime(c)
            } else {
                extra.visibility = View.GONE
            }

            if (mode == Mode.TRASH) {
                star.visibility = View.GONE
            } else {
                star.visibility = View.VISIBLE
                if (t.starred) {
                    star.setImageResource(R.drawable.ic_star_filled)
                    star.setColorFilter(Pal.STAR)
                } else {
                    star.setImageResource(R.drawable.ic_star)
                    star.setColorFilter(Pal.STAR_INACTIVE)
                }
            }
        }
    }

    private fun subline(t: Task): CharSequence {
        val sb = SpannableStringBuilder()
        val d = t.due
        if (d != null) {
            val overdue = d.isBefore(LocalDate.now())
            val color = if (overdue) Pal.ACCENT_COLOR else Pal.DIM
            appendIcon(sb, R.drawable.ic_event, color)
            val start = sb.length
            sb.append(" ").append(Fmt.date(d))
            sb.setSpan(ForegroundColorSpan(color), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (t.steps.isNotEmpty()) {
            if (sb.isNotEmpty()) sb.append("  ")
            sb.append("${t.steps.count { it.done }}/${t.steps.size}")
        }
        if (t.repeat != null) {
            if (sb.isNotEmpty()) sb.append("  ")
            appendIcon(sb, R.drawable.ic_repeat, Pal.DIM)
        }
        return sb
    }

    private fun appendIcon(sb: SpannableStringBuilder, res: Int, color: Int) {
        val d = ctx.getDrawable(res)!!.mutate()
        d.setTint(color)
        val s = ctx.dp(13)
        d.setBounds(0, 0, s, s)
        val start = sb.length
        sb.append(" ")
        sb.setSpan(ImageSpan(d, ImageSpan.ALIGN_BOTTOM), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun highlightText(source: String, query: String, highlightColor: Int): CharSequence {
        if (query.isEmpty() || source.isEmpty()) return source
        val spannable = SpannableStringBuilder(source)
        var startIndex = 0
        val lowerSource = source.lowercase()
        val lowerQuery = query.lowercase()
        val queryLen = query.length
        while (startIndex < source.length) {
            val index = lowerSource.indexOf(lowerQuery, startIndex)
            if (index == -1) break
            val spanEnd = (index + queryLen).coerceAtMost(spannable.length)
            if (index < spanEnd) {
                spannable.setSpan(
                    ForegroundColorSpan(highlightColor),
                    index,
                    spanEnd,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            startIndex = index + queryLen
        }
        return spannable
    }

    private fun extractSnippet(text: String, query: String): String {
        val lower = text.lowercase()
        val idx = lower.indexOf(query.lowercase())
        if (idx == -1) return text.lines().firstOrNull { it.isNotBlank() } ?: ""
        val start = (idx - 16).coerceAtLeast(0)
        val end = (idx + query.length + 24).coerceAtMost(text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return prefix + text.substring(start, end).replace('\n', ' ') + suffix
    }
}
