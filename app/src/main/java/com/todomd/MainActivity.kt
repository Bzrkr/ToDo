package com.todomd

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Главный экран «Запланировано»: список + быстрый ввод внизу. */
class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var adapter: TaskAdapter
    private lateinit var input: EditText
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView
    private lateinit var barContainer: LinearLayout
    private lateinit var emptyView: TextView
    private lateinit var searchHeader: SearchableHeader
    private var searchJob: Job? = null
    private var loadJob: Job? = null
    private val searchScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var undoId: String? = null
    private val hideUndo = Runnable { undoBar.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        adapter = TaskAdapter(
            this, Mode.PLANNED,
            onCheck = { complete(it) },
            onStar = { item ->
                searchScope.launch {
                    withContext(Dispatchers.IO) { store.toggleStar(item.id) }
                    reload()
                }
            },
            onOpen = { openTask(it) }
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
            fitsSystemWindows = true
        }

        searchHeader = searchableHeader(
            title = "Запланировано",
            color = Pal.TEXT,
            hint = "Поиск по задачам",
            onSearchOpen = {
                barContainer.visibility = View.GONE
                undoBar.visibility = View.GONE
                emptyView.text = "Ничего не найдено"
            },
            onSearchClose = {
                barContainer.visibility = View.VISIBLE
                emptyView.text = "Все дела завершены.\nВремя чистого листа."
                reload()
            },
            onQueryChange = { q -> performSearch(q) },
            menu = { v -> showMenu(v) }
        )
        root.addView(searchHeader.view)

        val list = ListView(this).apply {
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            adapter = this@MainActivity.adapter
        }
        emptyView = label("Все дела завершены.\nВремя чистого листа.", 15f, Pal.SYNTAX).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
        }
        list.emptyView = emptyView
        val frame = FrameLayout(this)
        frame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(emptyView, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))

        undoText = label("Задача завершена", 14f, Pal.TEXT)
        undoBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.DIVIDER, 1f, 8)
            setPadding(dp(16), 0, dp(4), 0)
            visibility = View.GONE
        }
        undoBar.addView(undoText, LinearLayout.LayoutParams(0, WRAP, 1f))
        val undoBtn = label("ВЕРНУТЬ", 14f, Pal.ACCENT_COLOR, true).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = ripple()
            setOnClickListener { undo() }
        }
        undoBar.addView(undoBtn)
        root.addView(undoBar, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            setMargins(dp(16), dp(4), dp(16), dp(4))
        })

        input = EditText(this).apply {
            hint = "Новая задача"
            setTextColor(Pal.TEXT)
            setHintTextColor(Pal.SYNTAX)
            textSize = 16f
            background = null
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) {
                    addTask()
                    true
                } else false
            }
        }
        barContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
            setPadding(dp(16), dp(4), dp(16), dp(20))
        }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.DIVIDER, 1f, 10)
            setPadding(dp(8), dp(2), dp(4), dp(2))
        }
        bar.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(icon(R.drawable.ic_add, Pal.ACCENT_COLOR) { addTask() })
        barContainer.addView(bar)
        root.addView(barContainer)

        ViewCompat.setOnApplyWindowInsetsListener(barContainer) { v, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(dp(16), dp(4), dp(16), navBars.bottom + dp(20))
            insets
        }

        setContentView(root)

        savedInstanceState?.let { b ->
            undoId = b.getString("undo_id")
            if (b.getBoolean("undo_visible", false) && undoId != null) {
                undoText.text = b.getString("undo_text", "Задача завершена")
                undoBar.visibility = View.VISIBLE
                undoBar.postDelayed(hideUndo, 6000)
            }
            b.getString("input_text")?.let { input.setText(it) }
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
        outState.putString("undo_id", undoId)
        outState.putString("undo_text", undoText.text.toString())
        outState.putBoolean("undo_visible", undoBar.visibility == View.VISIBLE)
        outState.putString("input_text", input.text.toString())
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
        if (::searchHeader.isInitialized && searchHeader.isSearchOpen && searchHeader.query.isNotBlank()) {
            performSearch(searchHeader.query, debounce = false)
            return
        }
        searchJob?.cancel()
        loadJob?.cancel()
        loadJob = searchScope.launch {
            val items = store.plannedListItems()
            adapter.set(items, "")
        }
    }

    private fun performSearch(query: String, debounce: Boolean = true) {
        loadJob?.cancel()
        searchJob?.cancel()
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            emptyView.text = "Все дела завершены.\nВремя чистого листа."
            reload()
            return
        }
        emptyView.text = "Ничего не найдено"
        searchJob = searchScope.launch {
            if (debounce) delay(180)
            val results = store.searchListItems(cleanQuery, Folder.PLANNED)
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

    private fun addTask() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.text.clear()
        searchScope.launch {
            withContext(Dispatchers.IO) { store.create(text) }
            reload()
        }
    }

    private fun openTask(t: TaskListItem) {
        startActivity(Intent(this, TaskActivity::class.java).putExtra("id", t.id))
    }

    private fun complete(t: TaskListItem) {
        searchScope.launch {
            val done = withContext(Dispatchers.IO) { store.complete(t.id) }
            if (done != null) {
                undoId = done.id
                undoText.text = if (done.repeat != null) "Завершено · создан следующий повтор" else "Задача завершена"
                undoBar.visibility = View.VISIBLE
                undoBar.removeCallbacks(hideUndo)
                undoBar.postDelayed(hideUndo, 6000)
            }
            reload()
        }
    }

    private fun undo() {
        val id = undoId ?: return
        undoId = null
        undoBar.removeCallbacks(hideUndo)
        undoBar.visibility = View.GONE
        searchScope.launch {
            withContext(Dispatchers.IO) { store.restore(id) }
            reload()
        }
    }

    private fun showMenu(anchor: View) {
        showPaperMenu(
            anchor,
            listOf(
                PaperMenuItem("Завершённые", R.drawable.ic_check_circle) {
                    startActivity(Intent(this, CompletedActivity::class.java))
                },
                PaperMenuItem("Корзина", R.drawable.ic_delete, isDividerAfter = true) {
                    startActivity(Intent(this, TrashActivity::class.java))
                },
                PaperMenuItem("Синхронизация и бэкап", R.drawable.ic_cloud) {
                    startActivity(Intent(this, SyncActivity::class.java))
                }
            )
        )
    }
}
