package com.todomd

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Экран списка задач для умных категорий («Запланировано», «Входящие», «Важное», «Завершено»)
 * и пользовательских списков («Идеи», «Запуск приложения», «Медицина» и др.).
 */
class TaskListActivity : Activity() {
    companion object {
        const val EXTRA_MODE = "list_mode"
        const val EXTRA_LIST_ID = "list_id"
        const val EXTRA_TITLE = "list_title"

        const val MODE_SCHEDULED = "SCHEDULED"
        const val MODE_INBOX = "INBOX"
        const val MODE_STARRED = "STARRED"
        const val MODE_DONE = "DONE"
        const val MODE_CUSTOM = "CUSTOM"

        private const val PAGE_SIZE = 50
    }

    private lateinit var store: Store
    private lateinit var listStore: ListStore
    private lateinit var adapter: TaskAdapter
    private lateinit var input: EditText
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView
    private lateinit var barContainer: LinearLayout
    private lateinit var sortRow: LinearLayout
    private lateinit var sortLabel: TextView
    private lateinit var sortResetBtn: View
    private lateinit var tagSection: LinearLayout
    private lateinit var tagBar: LinearLayout
    private lateinit var emptyView: TextView
    private lateinit var searchHeader: SearchableHeader

    private var listMode = MODE_INBOX
    private var customListId: String? = null
    private var screenTitle = "Входящие"
    private var selectedTag: String? = null
    private var sort = 0
    private val sorts = arrayOf("дате выполнения", "дате завершения", "названию")
    private var loadedCount = 0
    private var hasMore = true
    private var isLoading = false
    private var searchJob: Job? = null
    private var loadJob: Job? = null
    private val uiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var undoId: String? = null
    private val hideUndo = Runnable { undoBar.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        listStore = ListStore(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        listMode = savedInstanceState?.getString("list_mode")
            ?: intent.getStringExtra(EXTRA_MODE)
            ?: MODE_INBOX
        customListId = savedInstanceState?.getString("list_id")
            ?: intent.getStringExtra(EXTRA_LIST_ID)
        screenTitle = savedInstanceState?.getString("list_title")
            ?: intent.getStringExtra(EXTRA_TITLE)
            ?: defaultTitleFor(listMode)

        val isDoneMode = listMode == MODE_DONE
        adapter = TaskAdapter(
            this,
            if (isDoneMode) Mode.DONE else Mode.PLANNED,
            onCheck = { item ->
                if (isDoneMode) restoreDone(item) else complete(item)
            },
            onStar = { item ->
                uiScope.launch {
                    withContext(Dispatchers.IO) { store.toggleStar(item.id) }
                    reload()
                }
            },
            onOpen = { openTask(it) },
            onEmptyChanged = { isEmpty ->
                emptyView.visibility = if (isEmpty) View.VISIBLE else View.GONE
            }
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
            fitsSystemWindows = true
        }

        searchHeader = searchableHeader(
            title = screenTitle,
            color = Pal.TEXT,
            back = true,
            hint = "Поиск в списке",
            onSearchOpen = {
                barContainer.visibility = View.GONE
                sortRow.visibility = View.GONE
                tagSection.visibility = View.GONE
                undoBar.visibility = View.GONE
                emptyView.text = "Ничего не найдено"
            },
            onSearchClose = {
                updateChrome()
                reload()
            },
            onQueryChange = { q -> performSearch(q) },
            menu = { v -> showMenu(v) }
        )
        root.addView(searchHeader.view)

        tagBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(10), dp(16), dp(10))
        }
        val tagScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tagBar)
        }
        tagSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(tagScroll, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(divider())
        }
        root.addView(tagSection, LinearLayout.LayoutParams(MATCH, WRAP))

        sortLabel = label("", 13f, Pal.DIM, mono = true).apply {
            setPadding(dp(16), dp(10), dp(8), dp(10))
            setOnClickListener { showSortMenu(it) }
        }
        sortRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 12)
            visibility = if (isDoneMode) View.VISIBLE else View.GONE
        }
        sortResetBtn = icon(R.drawable.ic_close, Pal.DIM) {
            sort = 0
            reload()
        }.apply { visibility = View.GONE }
        sortRow.addView(sortLabel, LinearLayout.LayoutParams(0, WRAP, 1f))
        sortRow.addView(sortResetBtn)
        root.addView(sortRow, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            setMargins(dp(16), dp(10), dp(16), dp(4))
        })

        val lm = LinearLayoutManager(this)
        val list = RecyclerView(this).apply {
            layoutManager = lm
            adapter = this@TaskListActivity.adapter
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    val isSearching = ::searchHeader.isInitialized && searchHeader.isSearchOpen && searchHeader.query.isNotBlank()
                    val total = lm.itemCount
                    val lastVisible = lm.findLastVisibleItemPosition()
                    if (listMode == MODE_DONE && !isSearching && !isLoading && hasMore && total > 0 && lastVisible >= total - 5) {
                        loadNextPage()
                    }
                }
            })
        }
        attachItemTouchHelper(list)

        emptyView = label(emptyText(), 15f, Pal.DIM).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.3f)
            visibility = View.GONE
        }

        val frame = FrameLayout(this)
        frame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(emptyView, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))

        undoText = label("Задача завершена", 14f, Pal.TEXT)
        undoBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 12)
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
            hint = inputHint()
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
            setPadding(dp(16), dp(6), dp(16), dp(18))
            visibility = if (isDoneMode) View.GONE else View.VISIBLE
        }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 16)
            setPadding(dp(10), dp(3), dp(6), dp(3))
        }
        bar.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(icon(R.drawable.ic_add, Pal.ACCENT_COLOR) { addTask() })
        barContainer.addView(bar)
        root.addView(barContainer)

        ViewCompat.setOnApplyWindowInsetsListener(barContainer) { v, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(dp(16), dp(6), dp(16), navBars.bottom + dp(18))
            insets
        }

        setContentView(root)
        savedInstanceState?.let { b ->
            sort = b.getInt("sort", 0)
            selectedTag = b.getString("selected_tag")
            undoId = b.getString("undo_id")
            if (b.getBoolean("undo_visible", false) && undoId != null) {
                undoText.text = b.getString("undo_text", "Задача завершена")
                undoBar.visibility = View.VISIBLE
                undoBar.postDelayed(hideUndo, 6000)
            }
        }
        updateChrome()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("list_mode", listMode)
        outState.putString("list_id", customListId)
        outState.putString("list_title", screenTitle)
        outState.putInt("sort", sort)
        outState.putString("selected_tag", selectedTag)
        outState.putString("undo_id", undoId)
        outState.putString("undo_text", undoText.text.toString())
        outState.putBoolean("undo_visible", undoBar.visibility == View.VISIBLE)
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::searchHeader.isInitialized && searchHeader.closeSearch()) return
        super.onBackPressed()
    }

    private fun defaultTitleFor(mode: String): String = when (mode) {
        MODE_SCHEDULED -> "Запланировано"
        MODE_INBOX -> "Входящие"
        MODE_STARRED -> "Важное"
        MODE_DONE -> "Завершено"
        else -> listStore.findList(customListId)?.name ?: "Список"
    }

    private fun inputHint(): String = when (listMode) {
        MODE_SCHEDULED -> "Задача на сегодня"
        MODE_STARRED -> "Новая важная задача"
        MODE_CUSTOM -> "Новая задача в «$screenTitle»"
        else -> "Новая задача"
    }

    private fun emptyText(): String = when (listMode) {
        MODE_SCHEDULED -> "Нет запланированных задач.\nДобавьте срок любой задаче."
        MODE_INBOX -> "Входящие пусты.\nВремя чистого листа."
        MODE_STARRED -> "Нет важных задач.\nОтметьте задачу звёздочкой."
        MODE_DONE -> "Пока нет завершённых задач"
        else -> "В списке «$screenTitle» пока нет задач"
    }

    private fun updateChrome() {
        val isSearching = ::searchHeader.isInitialized && searchHeader.isSearchOpen
        val isDone = listMode == MODE_DONE
        if (isSearching) {
            barContainer.visibility = View.GONE
            sortRow.visibility = View.GONE
            emptyView.text = if (searchHeader.query.isBlank()) emptyText() else "Ничего не найдено"
        } else {
            barContainer.visibility = if (isDone) View.GONE else View.VISIBLE
            sortRow.visibility = if (isDone) View.VISIBLE else View.GONE
            emptyView.text = emptyText()
        }
        sortLabel.text = "Сортировка по ${sorts[sort]} ▾"
        sortResetBtn.visibility = if (sort != 0) View.VISIBLE else View.GONE
    }

    private fun reload() {
        sortLabel.text = "Сортировка по ${sorts[sort]} ▾"
        sortResetBtn.visibility = if (sort != 0) View.VISIBLE else View.GONE
        if (::searchHeader.isInitialized && searchHeader.isSearchOpen && searchHeader.query.isNotBlank()) {
            performSearch(searchHeader.query, debounce = false)
            return
        }
        searchJob?.cancel()
        loadJob?.cancel()
        loadedCount = 0
        hasMore = true
        isLoading = true
        loadJob = uiScope.launch {
            try {
                val activeTag = selectedTag
                val all = when (listMode) {
                    MODE_SCHEDULED -> store.scheduledListItems()
                    MODE_INBOX -> store.inboxListItems()
                    MODE_STARRED -> store.starredListItems()
                    MODE_DONE -> store.doneListItems(sort, PAGE_SIZE, 0)
                    MODE_CUSTOM -> {
                        val lid = customListId
                        if (lid != null) store.listItems(lid) else emptyList()
                    }
                    else -> store.plannedListItems()
                }
                updateTagBar(all)
                val items = if (activeTag != null) all.filter { activeTag in it.tags } else all
                adapter.set(items, "")
                loadedCount = all.size
                hasMore = listMode == MODE_DONE && all.size == PAGE_SIZE
            } finally {
                if (loadJob === coroutineContext[Job]) {
                    isLoading = false
                }
            }
        }
    }

    private fun loadNextPage() {
        if (listMode != MODE_DONE || isLoading || !hasMore) return
        isLoading = true
        loadJob = uiScope.launch {
            try {
                val more = store.doneListItems(sort, PAGE_SIZE, loadedCount)
                val activeTag = selectedTag
                val filtered = if (activeTag != null) more.filter { activeTag in it.tags } else more
                adapter.append(filtered)
                loadedCount += more.size
                hasMore = more.size == PAGE_SIZE
            } finally {
                if (loadJob === coroutineContext[Job]) isLoading = false
            }
        }
    }

    private fun updateTagBar(items: List<TaskListItem>) {
        val tags = items.flatMap { it.tags }.distinct().sorted()
        if (selectedTag != null && selectedTag !in tags) selectedTag = null
        val isSearching = ::searchHeader.isInitialized && searchHeader.isSearchOpen
        if (tags.isEmpty() || isSearching) {
            tagSection.visibility = View.GONE
            return
        }
        tagSection.visibility = View.VISIBLE
        tagBar.removeAllViews()
        addTagChip("Все", null)
        for (tag in tags) addTagChip("#$tag", tag)
    }

    private fun addTagChip(text: String, tagValue: String?) {
        val active = selectedTag == tagValue
        val chip = label(
            text = text,
            sp = 12f,
            color = if (active) Pal.TEXT else Pal.TAG_TEXT,
            mono = true
        ).apply {
            background = if (active) roundBg(Pal.ACCENT_COLOR, 14) else roundBg(Pal.TAG_BG, 14)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener {
                selectedTag = if (tagValue != null && selectedTag == tagValue) null else tagValue
                reload()
            }
        }
        tagBar.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) })
    }

    private fun performSearch(query: String, debounce: Boolean = true) {
        loadJob?.cancel()
        searchJob?.cancel()
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            emptyView.text = emptyText()
            reload()
            return
        }
        emptyView.text = "Ничего не найдено"
        searchJob = uiScope.launch {
            if (debounce) delay(160)
            val folder = if (listMode == MODE_DONE) Folder.DONE else Folder.PLANNED
            val raw = store.searchListItems(cleanQuery, folder)
            val filtered = when (listMode) {
                MODE_SCHEDULED -> raw.filter { it.due != null }
                MODE_INBOX -> raw.filter { it.listId.isNullOrBlank() }
                MODE_STARRED -> raw.filter { it.starred }
                MODE_CUSTOM -> raw.filter { it.listId == customListId }
                else -> raw
            }
            adapter.set(filtered, cleanQuery)
        }
    }

    private fun addTask() {
        val raw = input.text.toString().trim()
        if (raw.isEmpty()) return
        input.text.clear()
        val tag = selectedTag
        val text = if (tag != null && tag !in Tags.extract(raw)) "$raw #$tag" else raw
        val due = if (listMode == MODE_SCHEDULED) LocalDate.now() else null
        val starred = listMode == MODE_STARRED
        val listId = if (listMode == MODE_CUSTOM) customListId else null
        uiScope.launch {
            withContext(Dispatchers.IO) {
                store.create(text, due = due, starred = starred, listId = listId)
            }
            reload()
        }
    }

    private fun openTask(t: TaskListItem) {
        startActivity(Intent(this, TaskActivity::class.java).putExtra("id", t.id))
    }

    private fun complete(t: TaskListItem) {
        uiScope.launch {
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

    private fun restoreDone(t: TaskListItem) {
        uiScope.launch {
            withContext(Dispatchers.IO) { store.restore(t.id) }
            paperToast("Возвращено в активные")
            reload()
        }
    }

    private fun undo() {
        val id = undoId ?: return
        undoId = null
        undoBar.removeCallbacks(hideUndo)
        undoBar.visibility = View.GONE
        uiScope.launch {
            withContext(Dispatchers.IO) { store.restore(id) }
            reload()
        }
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

    private fun showMenu(anchor: View) {
        val items = mutableListOf<PaperMenuItem>()
        if (listMode == MODE_DONE) {
            items += PaperMenuItem("Очистить завершённые", R.drawable.ic_delete, isDividerAfter = true) {
                PaperModal.confirm(
                    ctx = this,
                    title = "Очистить завершённые?",
                    message = "Все завершённые задачи будут перемещены в корзину."
                ) {
                    uiScope.launch {
                        withContext(Dispatchers.IO) { store.trashAllDone() }
                        reload()
                    }
                }
            }
        }
        if (listMode == MODE_CUSTOM && customListId != null) {
            items += PaperMenuItem("Удалить список", R.drawable.ic_delete, isDividerAfter = true) {
                val lid = customListId ?: return@PaperMenuItem
                PaperModal.confirm(
                    ctx = this,
                    title = "Удалить список «$screenTitle»?",
                    message = "Задачи из списка останутся и переместятся во «Входящие».",
                    confirmText = "Удалить"
                ) {
                    uiScope.launch {
                        store.clearListAssignment(lid)
                        listStore.deleteList(lid)
                        finish()
                    }
                }
            }
        }
        items += PaperMenuItem("Новая задача (подробно)", R.drawable.ic_add, isDividerAfter = true) {
            val intent = Intent(this, TaskActivity::class.java).apply {
                if (listMode == MODE_SCHEDULED) putExtra("today", true)
                if (listMode == MODE_STARRED) putExtra("starred", true)
                if (listMode == MODE_CUSTOM && customListId != null) putExtra("list_id", customListId)
            }
            startActivity(intent)
        }
        items += PaperMenuItem("Корзина", R.drawable.ic_delete) {
            startActivity(Intent(this, TrashActivity::class.java))
        }
        showPaperMenu(anchor, items)
    }

    private fun attachItemTouchHelper(rv: RecyclerView) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Pal.TEXT
            textSize = dp(13).toFloat()
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        val callback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            private var dragged = false

            override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                val isSearching = ::searchHeader.isInitialized && searchHeader.isSearchOpen
                if (listMode == MODE_DONE || isSearching) return 0
                val dragFlags = if ((listMode == MODE_INBOX || listMode == MODE_CUSTOM) && selectedTag == null) {
                    ItemTouchHelper.UP or ItemTouchHelper.DOWN
                } else 0
                return makeMovementFlags(dragFlags, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
                adapter.moveItem(from, to)
                dragged = true
                return true
            }

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                    viewHolder?.itemView?.setBackgroundColor(Pal.CARD)
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.setBackgroundColor(Color.TRANSPARENT)
                if (dragged) {
                    dragged = false
                    val ids = adapter.currentIds()
                    uiScope.launch { store.updateSortOrder(ids) }
                }
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val pos = viewHolder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return
                val item = adapter.itemAt(pos)
                if (direction == ItemTouchHelper.RIGHT) {
                    adapter.removeAt(pos)
                    complete(item)
                } else {
                    PaperModal.actions(
                        ctx = this@TaskListActivity,
                        title = item.title,
                        items = listOf("Перенести на завтра", "Удалить в корзину"),
                        onCancel = { adapter.notifyItemChanged(pos) }
                    ) { which ->
                        uiScope.launch {
                            withContext(Dispatchers.IO) {
                                if (which == 0) store.postponeToTomorrow(item.id)
                                else store.trash(item.id)
                            }
                            paperToast(if (which == 0) "Перенесено на завтра" else "Перемещено в корзину")
                            reload()
                        }
                    }
                }
            }

            override fun onChildDraw(
                c: Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && dX != 0f) {
                    val v = viewHolder.itemView
                    bgPaint.color = if (dX > 0) Pal.GREEN else Pal.PINK
                    val left = if (dX > 0) v.left.toFloat() else (v.right + dX).coerceAtLeast(v.left.toFloat())
                    val right = if (dX > 0) (v.left + dX).coerceAtMost(v.right.toFloat()) else v.right.toFloat()
                    val save = c.save()
                    c.clipRect(left, v.top.toFloat(), right, v.bottom.toFloat())
                    c.drawRect(left, v.top.toFloat(), right, v.bottom.toFloat(), bgPaint)
                    val textY = v.top + (v.height - (textPaint.descent() + textPaint.ascent())) / 2f
                    if (dX > 0) {
                        c.drawText("Выполнить", v.left + dp(20).toFloat(), textY, textPaint)
                    } else {
                        val label = "Завтра / Корзина"
                        val w = textPaint.measureText(label)
                        c.drawText(label, v.right - w - dp(20), textY, textPaint)
                    }
                    c.restoreToCount(save)
                }
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(rv)
    }
}
