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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime

/** «Завершённые»: карточки с зачёркнутым названием, датой выполнения и временем завершения. */
class CompletedActivity : Activity() {
    private lateinit var store: Store
    private lateinit var adapter: TaskAdapter
    private lateinit var sortLabel: TextView
    private lateinit var sortRow: LinearLayout
    private lateinit var emptyView: TextView
    private lateinit var searchHeader: SearchableHeader
    private var searchJob: Job? = null
    private val searchScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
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

        searchHeader = searchableHeader(
            title = "Завершённые",
            color = Pal.TEXT,
            back = true,
            hint = "Поиск в завершённых",
            onSearchOpen = {
                sortRow.visibility = View.GONE
                emptyView.text = "Ничего не найдено"
            },
            onSearchClose = {
                sortRow.visibility = View.VISIBLE
                emptyView.text = "Пока нет завершённых задач"
                reload()
            },
            onQueryChange = { q -> performSearch(q) },
            menu = { v ->
                showPaperMenu(
                    v,
                    listOf(
                        PaperMenuItem("Очистить (в корзину)", R.drawable.ic_delete) {
                            confirmClear()
                        }
                    )
                )
            }
        )
        root.addView(searchHeader.view)

        sortLabel = label("", 13f, Pal.DIM, mono = true).apply {
            setPadding(dp(16), dp(10), dp(8), dp(10))
            setOnClickListener { showSortMenu(it) }
        }
        sortRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.DIVIDER, 1f, 8)
        }
        sortRow.addView(sortLabel, LinearLayout.LayoutParams(0, WRAP, 1f))
        sortRow.addView(icon(R.drawable.ic_close, Pal.DIM) {
            sort = 0
            reload()
        })
        root.addView(sortRow, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            setMargins(dp(16), dp(8), dp(16), dp(8))
        })

        val list = ListView(this).apply {
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            adapter = this@CompletedActivity.adapter
        }
        emptyView = label("Пока нет завершённых задач", 15f, Pal.SYNTAX).apply { gravity = Gravity.CENTER }
        list.emptyView = emptyView
        val frame = FrameLayout(this)
        frame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(emptyView, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))

        setContentView(root)

        savedInstanceState?.let { b ->
            sort = b.getInt("sort", 0)
            if (b.getBoolean("search_open", false)) {
                searchHeader.openSearch()
                val q = b.getString("search_query", "")
                if (q.isNotEmpty()) {
                    searchHeader.setQuery(q)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("sort", sort)
        if (::searchHeader.isInitialized) {
            outState.putBoolean("search_open", searchHeader.isSearchOpen)
            outState.putString("search_query", searchHeader.query)
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        sortLabel.text = "Сортировка по ${sorts[sort]} ▾"
        if (::searchHeader.isInitialized && searchHeader.isSearchOpen && searchHeader.query.isNotBlank()) {
            performSearch(searchHeader.query, debounce = false)
            return
        }
        val l = store.all(Folder.DONE)
        val sorted = when (sort) {
            0 -> l.sortedWith(
                compareByDescending<Task> { it.due ?: LocalDate.MIN }
                    .thenByDescending { it.completed ?: LocalDateTime.MIN }
            )
            1 -> l.sortedByDescending { it.completed ?: LocalDateTime.MIN }
            else -> l.sortedBy { it.title.lowercase() }
        }
        adapter.set(sorted, "")
    }

    private fun performSearch(query: String, debounce: Boolean = true) {
        searchJob?.cancel()
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            emptyView.text = "Пока нет завершённых задач"
            reload()
            return
        }
        emptyView.text = "Ничего не найдено"
        searchJob = searchScope.launch {
            if (debounce) delay(180)
            val results = withContext(Dispatchers.Default) {
                store.search(cleanQuery, Folder.DONE)
            }
            adapter.set(results, cleanQuery)
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::searchHeader.isInitialized && searchHeader.closeSearch()) return
        super.onBackPressed()
    }

    override fun onDestroy() {
        super.onDestroy()
        searchScope.cancel()
    }

    private fun showSortMenu(anchor: View) {
        showPaperMenu(
            anchor,
            sorts.mapIndexed { i, s ->
                PaperMenuItem("По $s") {
                    sort = i
                    reload()
                }
            },
            alignRight = false
        )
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
