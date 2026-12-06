package com.todomd

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.time.LocalDate

/**
 * Карточный адаптер списка задач с разделителями по датам, прогресс-баром подзадач,
 * бейджами метаданных и сворачиваемым блоком «Выполнено сегодня».
 */
class TaskCardAdapter(
    private val ctx: Context,
    private val onCheck: (TaskListItem, Boolean) -> Unit,
    private val onOpen: (TaskListItem) -> Unit,
    private val onToggleCompleted: () -> Unit,
    private val onEmptyChanged: (Boolean) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class Row {
        data class DateHeader(val label: String) : Row()
        data class TaskCard(
            val item: TaskListItem,
            val listMeta: CustomList?,
            val isCompletedRow: Boolean = false,
            val showDueChip: Boolean = false
        ) : Row()
        data class CompletedHeader(val count: Int, val expanded: Boolean) : Row()
    }

    companion object {
        private const val TYPE_DATE = 0
        private const val TYPE_TASK = 1
        private const val TYPE_COMPLETED_HEADER = 2
    }

    private val rows = mutableListOf<Row>()
    private var highlightQuery: String = ""

    fun submit(newRows: List<Row>, query: String = "") {
        highlightQuery = query.trim()
        rows.clear()
        rows.addAll(newRows)
        notifyDataSetChanged()
        val hasAny = rows.any { it is Row.TaskCard || it is Row.CompletedHeader }
        onEmptyChanged(!hasAny)
    }

    fun appendTaskCards(extra: List<Row.TaskCard>) {
        if (extra.isEmpty()) return
        val start = rows.size
        rows.addAll(extra)
        notifyItemRangeInserted(start, extra.size)
        onEmptyChanged(false)
    }

    fun rowAt(position: Int): Row? = rows.getOrNull(position)

    fun activeTaskAt(position: Int): TaskListItem? {
        val r = rows.getOrNull(position) as? Row.TaskCard ?: return null
        return if (r.isCompletedRow) null else r.item
    }

    fun canDrag(fromPos: Int, toPos: Int): Boolean {
        val a = rows.getOrNull(fromPos) as? Row.TaskCard ?: return false
        val b = rows.getOrNull(toPos) as? Row.TaskCard ?: return false
        return !a.isCompletedRow && !b.isCompletedRow
    }

    fun moveItem(fromPos: Int, toPos: Int) {
        if (!canDrag(fromPos, toPos)) return
        val moved = rows.removeAt(fromPos)
        rows.add(toPos, moved)
        notifyItemMoved(fromPos, toPos)
    }

    fun removeAt(position: Int) {
        if (position !in rows.indices) return
        rows.removeAt(position)
        notifyItemRemoved(position)
        val hasAny = rows.any { it is Row.TaskCard || it is Row.CompletedHeader }
        onEmptyChanged(!hasAny)
    }

    fun activeTaskIds(): List<String> =
        rows.mapNotNull { (it as? Row.TaskCard)?.takeIf { c -> !c.isCompletedRow }?.item?.id }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.DateHeader -> TYPE_DATE
        is Row.TaskCard -> TYPE_TASK
        is Row.CompletedHeader -> TYPE_COMPLETED_HEADER
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
        TYPE_DATE -> DateVH.create(ctx)
        TYPE_COMPLETED_HEADER -> CompletedHeaderVH.create(ctx, onToggleCompleted)
        else -> TaskVH.create(ctx)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.DateHeader -> (holder as DateVH).bind(row.label)
            is Row.CompletedHeader -> (holder as CompletedHeaderVH).bind(row.count, row.expanded)
            is Row.TaskCard -> (holder as TaskVH).bind(row, highlightQuery, onCheck, onOpen)
        }
    }

    // --- Date divider pill ---

    private class DateVH(itemView: View, val pill: TextView) : RecyclerView.ViewHolder(itemView) {
        fun bind(label: String) {
            pill.text = label
        }

        companion object {
            fun create(ctx: Context): DateVH {
                val wrap = FrameLayout(ctx).apply {
                    layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                    setPadding(ctx.dp(16), ctx.dp(6), ctx.dp(16), ctx.dp(10))
                }
                val pill = TextView(ctx).apply {
                    textSize = 13f
                    setTextColor(Color.parseColor("#C6CAD8"))
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    background = ctx.roundStrokeBg(Pal.DATE_PILL_BG, Pal.DATE_PILL_STROKE, 1f, 16)
                    setPadding(ctx.dp(16), ctx.dp(6), ctx.dp(16), ctx.dp(6))
                }
                wrap.addView(
                    pill,
                    FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_HORIZONTAL)
                )
                return DateVH(wrap, pill)
            }
        }
    }

    // --- Collapsible "Выполнено сегодня (N)" card ---

    private class CompletedHeaderVH(
        itemView: View,
        val title: TextView,
        val chevron: ImageView
    ) : RecyclerView.ViewHolder(itemView) {
        fun bind(count: Int, expanded: Boolean) {
            title.text = "Выполнено сегодня ($count)"
            chevron.rotation = if (expanded) 180f else 0f
        }

        companion object {
            fun create(ctx: Context, onToggle: () -> Unit): CompletedHeaderVH {
                val outer = FrameLayout(ctx).apply {
                    layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                    setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(10))
                }
                val card = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = ctx.roundStrokeBg(Pal.DATE_PILL_BG, Pal.LIST_CARD_STROKE, 1f, 18)
                    setPadding(ctx.dp(16), ctx.dp(14), ctx.dp(16), ctx.dp(14))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onToggle() }
                }

                val badge = FrameLayout(ctx).apply {
                    background = ctx.circleBg(Pal.GREEN_TINT_BG)
                }
                val checkIcon = ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(Pal.GREEN_FILL)
                }
                badge.addView(checkIcon, FrameLayout.LayoutParams(ctx.dp(14), ctx.dp(14), Gravity.CENTER))

                val title = TextView(ctx).apply {
                    textSize = 14.5f
                    setTextColor(Color.parseColor("#9BA0B4"))
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                }

                val chevron = ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chevron_down)
                    setColorFilter(Color.parseColor("#7D8296"))
                }

                card.addView(badge, LinearLayout.LayoutParams(ctx.dp(26), ctx.dp(26)))
                card.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = ctx.dp(12) })
                card.addView(chevron, LinearLayout.LayoutParams(ctx.dp(20), ctx.dp(20)))

                outer.addView(card, FrameLayout.LayoutParams(MATCH, WRAP))
                return CompletedHeaderVH(outer, title, chevron)
            }
        }
    }

    // --- Task Card ---

    private class TaskVH(
        val outer: FrameLayout,
        val card: LinearLayout,
        val checkHit: FrameLayout,
        val checkCircle: FrameLayout,
        val checkGlyph: ImageView,
        val title: TextView,
        val noteView: TextView,
        val progressRow: LinearLayout,
        val progressFill: View,
        val progressText: TextView,
        val chipsRow: FlowRow
    ) : RecyclerView.ViewHolder(outer) {

        fun bind(
            row: Row.TaskCard,
            query: String,
            onCheck: (TaskListItem, Boolean) -> Unit,
            onOpen: (TaskListItem) -> Unit
        ) {
            val ctx = outer.context
            val item = row.item
            val completed = row.isCompletedRow || item.completed != null

            card.alpha = if (completed) 0.78f else 1f
            card.setOnClickListener { onOpen(item) }
            checkHit.setOnClickListener { onCheck(item, completed) }

            // Checkbox ring / completed green check
            if (completed) {
                checkCircle.background = ctx.circleBg(Pal.GREEN_FILL)
                checkGlyph.visibility = View.VISIBLE
            } else {
                val ringColor = when {
                    item.starred -> Pal.PINK
                    item.stepsTotal > 0 -> Pal.BLUE
                    else -> Color.parseColor("#6B7082")
                }
                checkCircle.background = ctx.ringCircleBg(ringColor, 2f)
                checkGlyph.visibility = View.GONE
            }

            // Title
            title.text = highlightText(item.title, query)
            title.setTextColor(if (completed) Pal.DONE else Pal.TEXT)
            title.strike(completed)

            // Note preview or search match snippet
            val secondaryText = when {
                !item.matchSnippet.isNullOrBlank() -> item.matchSnippet
                !completed && item.notePreview.isNotBlank() -> item.notePreview
                else -> ""
            }
            if (secondaryText.isNotEmpty()) {
                noteView.visibility = View.VISIBLE
                noteView.text = if (!item.matchSnippet.isNullOrBlank()) {
                    highlightText(secondaryText, query)
                } else {
                    secondaryText
                }
            } else {
                noteView.visibility = View.GONE
            }

            // Subtask green progress bar
            if (!completed && item.stepsTotal > 0) {
                progressRow.visibility = View.VISIBLE
                val ratio = (item.stepsDone.toFloat() / item.stepsTotal.toFloat()).coerceIn(0f, 1f)
                val trackPx = ctx.dp(116)
                val fillPx = if (item.stepsDone == 0) 0 else (trackPx * ratio).toInt().coerceAtLeast(ctx.dp(8))
                val lp = progressFill.layoutParams
                lp.width = fillPx
                progressFill.layoutParams = lp
                progressFill.visibility = if (fillPx > 0) View.VISIBLE else View.GONE
                progressText.text = Fmt.pluralSubtasks(item.stepsDone, item.stepsTotal)
            } else {
                progressRow.visibility = View.GONE
            }

            // Bottom metadata chips
            chipsRow.removeAllViews()

            // 1. Time / Reminder chip
            val rem = item.remindAt
            if (rem != null && !completed) {
                val timeLabel = if (row.showDueChip) Fmt.reminderShort(rem) else Fmt.timeOnly(rem)
                val isPrimaryTime = item.starred
                chipsRow.addView(
                    makeTextChip(
                        ctx = ctx,
                        text = timeLabel,
                        bgColor = if (isPrimaryTime) Pal.TIME_CHIP_BG else Pal.LIST_CHIP_BG,
                        textColor = if (isPrimaryTime) Pal.TIME_CHIP_TEXT else Color.parseColor("#B8BDD0"),
                        bold = true
                    )
                )
            } else if (row.showDueChip && item.due != null) {
                val overdue = !completed && item.due.isBefore(LocalDate.now())
                chipsRow.addView(
                    makeTextChip(
                        ctx = ctx,
                        text = Fmt.dueWord(item.due).replaceFirstChar { it.uppercaseChar() },
                        bgColor = if (overdue) Pal.IMPORTANT_BG else Pal.LIST_CHIP_BG,
                        textColor = if (overdue) Pal.IMPORTANT_TEXT else Color.parseColor("#B8BDD0"),
                        bold = overdue
                    )
                )
            }

            // 2. Folder / List chip
            val meta = row.listMeta
            if (meta != null) {
                chipsRow.addView(
                    makeTextChip(
                        ctx = ctx,
                        text = "${meta.icon} ${meta.name}",
                        bgColor = Pal.LIST_CHIP_BG,
                        textColor = Color.parseColor("#C6CAD8"),
                        bold = false
                    )
                )
            } else {
                chipsRow.addView(makeInboxChip(ctx))
            }

            // 3. Important badge
            if (item.starred) {
                chipsRow.addView(
                    makeTextChip(
                        ctx = ctx,
                        text = "Важно",
                        bgColor = Pal.IMPORTANT_BG,
                        textColor = Pal.IMPORTANT_TEXT,
                        bold = true
                    )
                )
            }

            // 4. Repeat icon badge
            if (item.hasRepeat) {
                chipsRow.addView(makeIconChip(ctx, R.drawable.ic_repeat, null))
            }

            // 5. Attachments count badge
            if (item.attachmentsCount > 0) {
                chipsRow.addView(makeIconChip(ctx, R.drawable.ic_attach, item.attachmentsCount.toString()))
            }

            // 6. Tags (max 2)
            for (tag in item.tags.take(2)) {
                chipsRow.addView(
                    makeTextChip(
                        ctx = ctx,
                        text = "#$tag",
                        bgColor = Pal.TAG_BG,
                        textColor = Pal.TAG_TEXT,
                        bold = false
                    )
                )
            }

            chipsRow.visibility = if (chipsRow.childCount > 0) View.VISIBLE else View.GONE
        }

        private fun makeTextChip(
            ctx: Context,
            text: String,
            bgColor: Int,
            textColor: Int,
            bold: Boolean
        ): TextView = TextView(ctx).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(textColor)
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = ctx.roundBg(bgColor, 8)
            setPadding(ctx.dp(9), ctx.dp(4), ctx.dp(9), ctx.dp(4))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        private fun makeInboxChip(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBg(Pal.LIST_CHIP_BG, 8)
            setPadding(ctx.dp(8), ctx.dp(4), ctx.dp(9), ctx.dp(4))
            val iv = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_inbox)
                setColorFilter(Color.parseColor("#E8ECF5"))
            }
            addView(iv, LinearLayout.LayoutParams(ctx.dp(13), ctx.dp(13)).apply { marginEnd = ctx.dp(5) })
            addView(
                TextView(ctx).apply {
                    text = "Входящие"
                    textSize = 12.5f
                    setTextColor(Color.parseColor("#C6CAD8"))
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    maxLines = 1
                }
            )
        }

        private fun makeIconChip(ctx: Context, iconRes: Int, labelText: String?): LinearLayout =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ctx.roundBg(Pal.LIST_CHIP_BG, 8)
                setPadding(ctx.dp(8), ctx.dp(4), ctx.dp(8), ctx.dp(4))
                val iv = ImageView(ctx).apply {
                    setImageResource(iconRes)
                    setColorFilter(Color.parseColor("#9DA3B8"))
                }
                addView(iv, LinearLayout.LayoutParams(ctx.dp(13), ctx.dp(13)))
                if (!labelText.isNullOrEmpty()) {
                    addView(
                        TextView(ctx).apply {
                            text = labelText
                            textSize = 12.5f
                            setTextColor(Color.parseColor("#B8BDD0"))
                            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = ctx.dp(4) }
                    )
                }
            }

        private fun highlightText(text: String, query: String): CharSequence {
            if (query.isEmpty()) return text
            val idx = text.indexOf(query, ignoreCase = true)
            if (idx < 0) return text
            return SpannableString(text).apply {
                setSpan(
                    BackgroundColorSpan(Pal.BLUE_BTN),
                    idx,
                    (idx + query.length).coerceAtMost(text.length),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                setSpan(
                    ForegroundColorSpan(Pal.TEXT),
                    idx,
                    (idx + query.length).coerceAtMost(text.length),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        companion object {
            fun create(ctx: Context): TaskVH {
                val outer = FrameLayout(ctx).apply {
                    layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                    setPadding(ctx.dp(16), 0, ctx.dp(16), ctx.dp(12))
                }

                val card = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.TOP
                    background = ctx.roundStrokeBg(Pal.LIST_CARD, Pal.LIST_CARD_STROKE, 1f, 20)
                    setPadding(ctx.dp(8), ctx.dp(14), ctx.dp(16), ctx.dp(14))
                    isClickable = true
                    isFocusable = true
                }

                val checkHit = FrameLayout(ctx).apply {
                    isClickable = true
                    isFocusable = true
                }
                val checkCircle = FrameLayout(ctx)
                val checkGlyph = ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(Pal.TEXT)
                    visibility = View.GONE
                }
                checkCircle.addView(checkGlyph, FrameLayout.LayoutParams(ctx.dp(13), ctx.dp(13), Gravity.CENTER))
                checkHit.addView(checkCircle, FrameLayout.LayoutParams(ctx.dp(24), ctx.dp(24), Gravity.CENTER))

                val col = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                }

                val title = TextView(ctx).apply {
                    textSize = 16.5f
                    setTextColor(Pal.TEXT)
                    typeface = Typeface.DEFAULT_BOLD
                    setLineSpacing(0f, 1.15f)
                }

                val noteView = TextView(ctx).apply {
                    textSize = 13.5f
                    setTextColor(Color.parseColor("#8D92A4"))
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setLineSpacing(0f, 1.15f)
                    visibility = View.GONE
                }

                val progressRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    visibility = View.GONE
                }
                val progressTrack = FrameLayout(ctx).apply {
                    background = ctx.roundBg(Pal.GREEN_TRACK, 3)
                }
                val progressFill = View(ctx).apply {
                    background = ctx.roundBg(Pal.GREEN_FILL, 3)
                }
                progressTrack.addView(progressFill, FrameLayout.LayoutParams(0, MATCH))
                val progressText = TextView(ctx).apply {
                    textSize = 12.5f
                    setTextColor(Color.parseColor("#8D92A4"))
                }
                progressRow.addView(progressTrack, LinearLayout.LayoutParams(ctx.dp(116), ctx.dp(6)))
                progressRow.addView(progressText, LinearLayout.LayoutParams(WRAP, WRAP).apply {
                    marginStart = ctx.dp(10)
                })

                val chipsRow = FlowRow(ctx, hGapDp = 6, vGapDp = 6)

                col.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
                col.addView(noteView, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(4) })
                col.addView(progressRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(9) })
                col.addView(chipsRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(10) })

                card.addView(checkHit, LinearLayout.LayoutParams(ctx.dp(42), ctx.dp(42)).apply {
                    topMargin = -ctx.dp(6)
                })
                card.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    marginStart = ctx.dp(4)
                })

                outer.addView(card, FrameLayout.LayoutParams(MATCH, WRAP))
                return TaskVH(
                    outer = outer,
                    card = card,
                    checkHit = checkHit,
                    checkCircle = checkCircle,
                    checkGlyph = checkGlyph,
                    title = title,
                    noteView = noteView,
                    progressRow = progressRow,
                    progressFill = progressFill,
                    progressText = progressText,
                    chipsRow = chipsRow
                )
            }
        }
    }
}
