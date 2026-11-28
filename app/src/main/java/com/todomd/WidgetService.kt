package com.todomd

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDate
import java.time.LocalDateTime

class WidgetService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        return Factory(applicationContext, id)
    }

    private class Factory(private val ctx: Context, private val widgetId: Int) : RemoteViewsFactory {
        private var items: List<Task> = emptyList()
        private var done = false

        override fun onCreate() {}

        override fun onDataSetChanged() {
            done = TodoWidget.isDone(ctx, widgetId)
            val store = Store(ctx)
            items = if (done) {
                store.all(Folder.DONE).sortedByDescending { it.completed ?: LocalDateTime.MIN }
            } else {
                store.plannedSorted()
            }
        }

        override fun onDestroy() {}

        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews? {
            val t = items.getOrNull(position) ?: return null
            val rv = RemoteViews(ctx.packageName, R.layout.widget_item)

            val title: CharSequence = if (done) {
                SpannableString(t.title).apply {
                    setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            } else t.title
            rv.setTextViewText(R.id.w_item_title, title)
            rv.setTextColor(R.id.w_item_title, if (done) Pal.DIM else Pal.TEXT)

            val d = t.due
            val sb = StringBuilder("Задачи")
            if (t.steps.isNotEmpty()) sb.append(" · ✓ ${t.steps.count { it.done }}/${t.steps.size}")
            if (d != null) sb.append(" · ").append(Fmt.date(d))
            val c = t.completed
            if (done && c != null) sb.append("\nВыполнено: ").append(Fmt.dateTime(c))
            rv.setTextViewText(R.id.w_item_sub, sb.toString())
            val overdue = d != null && d.isBefore(LocalDate.now())
            rv.setTextColor(R.id.w_item_sub, if (overdue) Pal.RED else Pal.DIM)

            rv.setImageViewResource(R.id.w_check, if (done) R.drawable.circle_done else R.drawable.ring)
            rv.setImageViewResource(R.id.w_star, if (t.starred) R.drawable.ic_star_filled else R.drawable.ic_star)
            rv.setInt(R.id.w_star, "setColorFilter", if (t.starred) Pal.BLUE else Pal.DIM)
            rv.setViewVisibility(R.id.w_repeat, if (t.repeat != null) android.view.View.VISIBLE else android.view.View.GONE)
            rv.setImageViewResource(R.id.w_repeat, R.drawable.ic_repeat)
            rv.setInt(R.id.w_repeat, "setColorFilter", Pal.DIM)

            // в режиме «Завершено» кружок возвращает задачу в «Запланировано»
            rv.setOnClickFillInIntent(R.id.w_check, fill(t.id, if (done) "restore" else "done"))
            rv.setOnClickFillInIntent(R.id.w_star, fill(t.id, "star"))
            rv.setOnClickFillInIntent(R.id.w_root, fill(t.id, "open"))
            return rv
        }

        private fun fill(id: String, act: String) = Intent().putExtra("id", id).putExtra("act", act)

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long =
            items.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()

        override fun hasStableIds(): Boolean = true
    }
}
