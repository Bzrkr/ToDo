package com.todomd

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.ReplacementSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Collections

enum class Mode { PLANNED, DONE, TRASH }

class TaskAdapter(
    private val ctx: Context,
    var mode: Mode,
    private val onCheck: (TaskListItem) -> Unit,
    private val onStar: (TaskListItem) -> Unit,
    private val onOpen: (TaskListItem) -> Unit,
    private val onEmptyChanged: ((Boolean) -> Unit)? = null
) : RecyclerView.Adapter<TaskAdapter.VH>() {

    private var items: MutableList<TaskListItem> = mutableListOf()
    private var highlightQuery: String = ""
    private var today: LocalDate = LocalDate.now()

    private val eventNormalIcon: Drawable by lazy { createSmallIcon(R.drawable.ic_event, Pal.DIM) }
    private val eventOverdueIcon: Drawable by lazy { createSmallIcon(R.drawable.ic_event, Pal.ACCENT_COLOR) }
    private val alarmNormalIcon: Drawable by lazy { createSmallIcon(R.drawable.ic_alarm, Pal.DIM) }
    private val alarmOverdueIcon: Drawable by lazy { createSmallIcon(R.drawable.ic_alarm, Pal.ACCENT_COLOR) }
    private val repeatIcon: Drawable by lazy { createSmallIcon(R.drawable.ic_repeat, Pal.DIM) }

    private fun createSmallIcon(res: Int, color: Int): Drawable {
        val d = ctx.getDrawable(res)!!.mutate()
        d.setTint(color)
        val s = ctx.dp(13)
        d.setBounds(0, 0, s, s)
        return d
    }

    fun set(list: List<TaskListItem>, query: String = "") {
        items = list.toMutableList()
        highlightQuery = query.trim()
        today = LocalDate.now()
        notifyDataSetChanged()
        onEmptyChanged?.invoke(items.isEmpty())
    }

    fun append(more: List<TaskListItem>) {
        if (more.isEmpty()) return
        val start = items.size
        items.addAll(more)
        notifyItemRangeInserted(start, more.size)
        onEmptyChanged?.invoke(items.isEmpty())
    }

    fun itemAt(position: Int): TaskListItem = items[position]

    fun removeAt(position: Int): TaskListItem {
        val removed = items.removeAt(position)
        notifyItemRemoved(position)
        onEmptyChanged?.invoke(items.isEmpty())
        return removed
    }

    fun moveItem(from: Int, to: Int) {
        if (from == to || from !in items.indices || to !in items.indices) return
        if (from < to) {
            for (i in from until to) Collections.swap(items, i, i + 1)
        } else {
            for (i in from downTo to + 1) Collections.swap(items, i, i - 1)
        }
        notifyItemMoved(from, to)
    }

    fun currentIds(): List<String> = items.map { it.id }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH = VH(FrameLayout(ctx))

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    inner class VH(val wrap: FrameLayout) : RecyclerView.ViewHolder(wrap) {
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
        var task: TaskListItem? = null

        init {
            wrap.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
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

            sub.maxLines = 2
            sub.ellipsize = TextUtils.TruncateAt.END
            sub.setLineSpacing(ctx.dp(4).toFloat(), 1f)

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

        fun bind(t: TaskListItem) {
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
            val snippet = t.matchSnippet
            val matchSnippet = if (highlightQuery.isNotEmpty() && snippet != null) {
                highlightText(snippet, highlightQuery, Pal.ACCENT_COLOR)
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
                star.alpha = if (mode == Mode.DONE) 0.6f else 1f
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

    private fun subline(t: TaskListItem): CharSequence {
        val sb = SpannableStringBuilder()
        val d = t.due
        if (d != null) {
            val overdue = d.isBefore(today)
            val color = if (overdue) Pal.ACCENT_COLOR else Pal.DIM
            appendCachedIcon(sb, if (overdue) eventOverdueIcon else eventNormalIcon)
            val start = sb.length
            sb.append(" ").append(Fmt.date(d))
            sb.setSpan(ForegroundColorSpan(color), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (t.stepsTotal > 0) {
            if (sb.isNotEmpty()) sb.append("  ")
            sb.append("${t.stepsDone}/${t.stepsTotal}")
        }
        val rem = t.remindAt
        if (rem != null && mode != Mode.DONE) {
            if (sb.isNotEmpty()) sb.append("  ")
            val overdue = mode == Mode.PLANNED && rem.isBefore(LocalDateTime.now())
            val color = if (overdue) Pal.ACCENT_COLOR else Pal.DIM
            appendCachedIcon(sb, if (overdue) alarmOverdueIcon else alarmNormalIcon)
            val start = sb.length
            sb.append(" ").append(Fmt.reminderShort(rem))
            sb.setSpan(ForegroundColorSpan(color), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (t.hasRepeat && mode != Mode.DONE) {
            if (sb.isNotEmpty()) sb.append("  ")
            appendCachedIcon(sb, repeatIcon)
        }
        for (tag in t.tags) {
            if (sb.isNotEmpty()) sb.append(" ")
            val label = "#$tag"
            val start = sb.length
            sb.append(label)
            sb.setSpan(TagPillSpan(), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    private inner class TagPillSpan : ReplacementSpan() {
        private val padX = ctx.dp(6).toFloat()
        private val padY = ctx.dp(2).toFloat()
        private val radius = ctx.dp(4).toFloat()
        private val rect = RectF()

        override fun getSize(
            paint: Paint,
            text: CharSequence,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?
        ): Int {
            if (fm != null) {
                val pfm = paint.fontMetricsInt
                val py = padY.toInt()
                fm.ascent = pfm.ascent - py
                fm.descent = pfm.descent + py
                fm.top = pfm.top - py
                fm.bottom = pfm.bottom + py
            }
            val w = paint.measureText(text, start, end)
            return kotlin.math.ceil(w + padX * 2).toInt()
        }

        override fun draw(
            canvas: Canvas,
            text: CharSequence,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint
        ) {
            val textW = paint.measureText(text, start, end)
            val fm = paint.fontMetrics
            rect.set(x, y + fm.ascent - padY, x + textW + padX * 2, y + fm.descent + padY)
            val oldColor = paint.color
            paint.color = Pal.TAG_BG
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.color = Pal.TAG_TEXT
            canvas.drawText(text, start, end, x + padX, y.toFloat(), paint)
            paint.color = oldColor
        }
    }

    private fun appendCachedIcon(sb: SpannableStringBuilder, d: Drawable) {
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
