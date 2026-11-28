package com.todomd

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalDateTime

/** «Завершённые»: карточки с зачёркнутым названием, датой выполнения и временем завершения. */
class CompletedActivity : Activity() {
    private lateinit var store: Store
    private lateinit var adapter: TaskAdapter
    private lateinit var sortLabel: TextView
    private var sort = 0
    private val sorts = arrayOf("дате выполнения", "дате завершения", "названию")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)

        adapter = TaskAdapter(
            this, Mode.DONE,
            onCheck = { t ->
                // вернуть случайно завершённую задачу в «Запланировано»
                store.restore(t.id)
                Toast.makeText(this, "Возвращено в «Запланировано»", Toast.LENGTH_SHORT).show()
                reload()
            },
            onStar = { store.toggleStar(it.id); reload() },
            onOpen = { startActivity(Intent(this, TaskActivity::class.java).putExtra("id", it.id)) }
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
            fitsSystemWindows = true
        }
        root.addView(header("Завершённые", Pal.GREEN, true) { v ->
            val pm = PopupMenu(this, v)
            pm.menu.add(0, 1, 0, "Очистить (в корзину)")
            pm.setOnMenuItemClickListener {
                confirmClear()
                true
            }
            pm.show()
        })

        // Сортировка по … ▾   ✕
        sortLabel = label("", 16f, Pal.GREEN).apply {
            setPadding(dp(20), dp(12), dp(8), dp(12))
            setOnClickListener { showSortMenu(it) }
        }
        val sortRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        sortRow.addView(sortLabel, LinearLayout.LayoutParams(0, WRAP, 1f))
        sortRow.addView(icon(R.drawable.ic_close, Pal.GREEN) {
            sort = 0
            reload()
        })
        root.addView(sortRow)

        val list = ListView(this).apply {
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            adapter = this@CompletedActivity.adapter
        }
        val empty = label("Пока нет завершённых задач", 16f, Pal.DIM).apply { gravity = Gravity.CENTER }
        list.emptyView = empty
        val frame = FrameLayout(this)
        frame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        sortLabel.text = "Сортировка по ${sorts[sort]} ▾"
        val l = store.all(Folder.DONE)
        val sorted = when (sort) {
            0 -> l.sortedWith(
                compareByDescending<Task> { it.due ?: LocalDate.MIN }
                    .thenByDescending { it.completed ?: LocalDateTime.MIN }
            )
            1 -> l.sortedByDescending { it.completed ?: LocalDateTime.MIN }
            else -> l.sortedBy { it.title.lowercase() }
        }
        adapter.set(sorted)
    }

    private fun showSortMenu(anchor: View) {
        val pm = PopupMenu(this, anchor)
        sorts.forEachIndexed { i, s -> pm.menu.add(0, i, i, "По $s") }
        pm.setOnMenuItemClickListener {
            sort = it.itemId
            reload()
            true
        }
        pm.show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Очистить завершённые?")
            .setMessage("Все завершённые задачи будут перемещены в корзину.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Очистить") { _, _ ->
                store.trashAllDone()
                reload()
            }
            .show()
    }
}
