package com.todomd

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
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
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Главный экран с вкладками «Запланировано», «Важные» и «Завершённые». */
class MainActivity : Activity() {
    private enum class Tab(val title: String) {
        PLANNED("Запланировано"),
        STARRED("Важные"),
        DONE("Завершённые")
    }

    private data class TabViews(val root: LinearLayout, val label: TextView, val indicator: View)

    companion object {
        private const val PAGE_SIZE = 50
        const val ACTION_NEW_TASK = "com.todomd.ACTION_NEW_TASK"
        const val ACTION_NEW_TODAY_TASK = "com.todomd.ACTION_NEW_TODAY_TASK"
    }

    private lateinit var store: Store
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
    private var selectedTag: String? = null
    private lateinit var contentFrame: FrameLayout
    private lateinit var emptyView: TextView
    private lateinit var searchHeader: SearchableHeader
    private val tabViews = mutableMapOf<Tab, TabViews>()
    private var tabCounts = com.todomd.data.TabCounts(0, 0, 0)
    private var currentTab = Tab.PLANNED
    private var sort = 0
    private val sorts = arrayOf("дате выполнения", "дате завершения", "названию")
    private var loadedCount = 0
    private var hasMore = true
    private var isLoading = false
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
            onCheck = { item ->
                if (currentTab == Tab.DONE) {
                    restoreDone(item)
                } else {
                    complete(item)
                }
            },
            onStar = { item ->
                searchScope.launch {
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
            title = "Задачи",
            color = Pal.TEXT,
            hint = "Поиск по задачам",
            onSearchOpen = {
                barContainer.visibility = View.GONE
                sortRow.visibility = View.GONE
                tagSection.visibility = View.GONE
                undoBar.visibility = View.GONE
                emptyView.text = "Ничего не найдено"
            },
            onSearchClose = {
                updateTabChrome()
                reload()
            },
            onQueryChange = { q -> performSearch(q) },
            menu = { v -> showMenu(v) }
        )
        root.addView(searchHeader.view)

        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Pal.BG)
            setPadding(dp(16), 0, dp(16), 0)
        }
        Tab.values().forEach { tab ->
            val tabLabel = label(tab.title, 13.5f, Pal.DIM).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(4), dp(12), dp(4), dp(10))
            }
            val indicator = View(this).apply {
                background = roundBg(Color.TRANSPARENT, 2)
                layoutParams = LinearLayout.LayoutParams(MATCH, dp(2)).apply {
                    setMargins(dp(10), 0, dp(10), 0)
                }
            }
            val tabCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = ripple()
                isClickable = true
                setOnClickListener { selectTab(tab) }
            }
            tabCol.addView(tabLabel, LinearLayout.LayoutParams(MATCH, WRAP))
            tabCol.addView(indicator)
            tabViews[tab] = TabViews(tabCol, tabLabel, indicator)
            tabBar.addView(tabCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        root.addView(tabBar)
        root.addView(divider())

        tagBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(26), dp(10), dp(16), dp(10))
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
            background = roundStrokeBg(Pal.CARD, Pal.DIVIDER, 1f, 8)
            visibility = View.GONE
        }
        sortResetBtn = icon(R.drawable.ic_close, Pal.DIM) {
            sort = 0
            reload()
        }.apply {
            visibility = View.GONE
        }
        sortRow.addView(sortLabel, LinearLayout.LayoutParams(0, WRAP, 1f))
        sortRow.addView(sortResetBtn)
        root.addView(sortRow, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            setMargins(dp(16), dp(8), dp(16), dp(4))
        })

        val lm = LinearLayoutManager(this)
        val list = RecyclerView(this).apply {
            layoutManager = lm
            adapter = this@MainActivity.adapter
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    val isSearching = ::searchHeader.isInitialized && searchHeader.isSearchOpen && searchHeader.query.isNotBlank()
                    val totalItemCount = lm.itemCount
                    val lastVisible = lm.findLastVisibleItemPosition()
                    if (currentTab == Tab.DONE && !isSearching && !isLoading && hasMore && totalItemCount > 0 &&
                        lastVisible >= totalItemCount - 5
                    ) {
                        loadNextPage()
                    }
                }
            })
        }
        attachItemTouchHelper(list)
        emptyView = label(emptyTextFor(currentTab), 15f, Pal.SYNTAX).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
            visibility = View.GONE
        }
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val minSwipeDistance = dp(56)
        val minSwipeVelocity = dp(350)
        val maxDragOffset = dp(48).toFloat()
        contentFrame = object : FrameLayout(this) {
            private var downX = 0f
            private var downY = 0f
            private var swiping = false
            private var velocityTracker: VelocityTracker? = null

            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                val isSearching = ::searchHeader.isInitialized && searchHeader.isSearchOpen
                if (currentTab != Tab.DONE && !isSearching && adapter.itemCount > 0) {
                    return false
                }
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.x
                        downY = ev.y
                        swiping = false
                        velocityTracker?.recycle()
                        velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        velocityTracker?.addMovement(ev)
                        val dx = ev.x - downX
                        val dy = ev.y - downY
                        if (!swiping && abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.4f) {
                            val canSwipe = (dx < 0 && currentTab.ordinal < Tab.values().lastIndex) ||
                                (dx > 0 && currentTab.ordinal > 0)
                            if (canSwipe) {
                                swiping = true
                                return true
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        velocityTracker?.recycle()
                        velocityTracker = null
                        swiping = false
                    }
                }
                return swiping
            }

            override fun onTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        velocityTracker?.addMovement(ev)
                        val dx = ev.x - downX
                        translationX = (dx * 0.25f).coerceIn(-maxDragOffset, maxDragOffset)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        velocityTracker?.addMovement(ev)
                        velocityTracker?.computeCurrentVelocity(1000)
                        val vx = velocityTracker?.xVelocity ?: 0f
                        val dx = ev.x - downX
                        velocityTracker?.recycle()
                        velocityTracker = null
                        swiping = false

                        val tabs = Tab.values()
                        when {
                            (dx < -minSwipeDistance || vx < -minSwipeVelocity) && currentTab.ordinal < tabs.lastIndex ->
                                selectTab(tabs[currentTab.ordinal + 1])
                            (dx > minSwipeDistance || vx > minSwipeVelocity) && currentTab.ordinal > 0 ->
                                selectTab(tabs[currentTab.ordinal - 1])
                            else -> animate().translationX(0f).setDuration(120).start()
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        velocityTracker?.recycle()
                        velocityTracker = null
                        swiping = false
                        animate().translationX(0f).setDuration(120).start()
                        return true
                    }
                }
                return super.onTouchEvent(ev)
            }
        }
        contentFrame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        contentFrame.addView(emptyView, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(contentFrame, LinearLayout.LayoutParams(MATCH, 0, 1f))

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
            currentTab = Tab.values().getOrElse(b.getInt("tab", 0)) { Tab.PLANNED }
            sort = b.getInt("sort", 0)
            selectedTag = b.getString("selected_tag")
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
        updateTabChrome()
        if (savedInstanceState == null) {
            handleShortcutIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    private fun handleShortcutIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_NEW_TASK -> {
                intent.action = null
                startActivity(Intent(this, TaskActivity::class.java))
            }
            ACTION_NEW_TODAY_TASK -> {
                intent.action = null
                startActivity(Intent(this, TaskActivity::class.java).putExtra("today", true))
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", currentTab.ordinal)
        outState.putInt("sort", sort)
        outState.putString("selected_tag", selectedTag)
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

    private fun emptyTextFor(tab: Tab): String = when (tab) {
        Tab.PLANNED -> "Все дела завершены.\nВремя чистого листа."
        Tab.STARRED -> "Нет важных задач.\nОтметьте задачу звёздочкой."
        Tab.DONE -> "Пока нет завершённых задач"
    }

    private fun selectTab(tab: Tab) {
        if (currentTab == tab) return
        val dir = if (tab.ordinal > currentTab.ordinal) 1 else -1
        currentTab = tab
        updateTabChrome()
        contentFrame.animate().cancel()
        contentFrame.translationX = dir * dp(28).toFloat()
        contentFrame.alpha = 0.7f
        contentFrame.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(160)
            .start()
        reload()
    }

    private fun updateTabChrome() {
        val isSearching = ::searchHeader.isInitialized && searchHeader.isSearchOpen
        adapter.mode = if (currentTab == Tab.DONE) Mode.DONE else Mode.PLANNED

        tabViews.forEach { (tab, views) ->
            val selected = tab == currentTab
            views.label.setTextColor(if (selected) Pal.TEXT else Pal.DIM)
            views.label.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            views.label.text = formatTabText(tab)
            views.indicator.background = roundBg(if (selected) Pal.ACCENT_COLOR else Color.TRANSPARENT, 2)
        }

        if (isSearching) {
            barContainer.visibility = View.GONE
            sortRow.visibility = View.GONE
            emptyView.text = if (searchHeader.query.isBlank()) emptyTextFor(currentTab) else "Ничего не найдено"
        } else {
            barContainer.visibility = if (currentTab == Tab.DONE) View.GONE else View.VISIBLE
            sortRow.visibility = if (currentTab == Tab.DONE) View.VISIBLE else View.GONE
            emptyView.text = emptyTextFor(currentTab)
        }
        input.hint = if (currentTab == Tab.STARRED) "Новая важная задача" else "Новая задача"
        sortLabel.text = "Сортировка по ${sorts[sort]} ▾"
        sortResetBtn.visibility = if (sort != 0) View.VISIBLE else View.GONE
    }

    private fun formatTabText(tab: Tab): CharSequence {
        val count = when (tab) {
            Tab.PLANNED -> tabCounts.planned
            Tab.STARRED -> tabCounts.starred
            Tab.DONE -> tabCounts.done
        }
        if (count <= 0) return tab.title
        val sb = SpannableStringBuilder(tab.title)
        val start = sb.length
        sb.append(" ").append(count.toString())
        sb.setSpan(TypefaceSpan("monospace"), start + 1, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(ForegroundColorSpan(Pal.SYNTAX), start + 1, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(RelativeSizeSpan(0.85f), start + 1, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    private fun refreshTabCounts() {
        searchScope.launch {
            tabCounts = store.tabCounts()
            tabViews.forEach { (tab, views) ->
                views.label.text = formatTabText(tab)
            }
        }
    }

    private fun reload() {
        sortLabel.text = "Сортировка по ${sorts[sort]} ▾"
        sortResetBtn.visibility = if (sort != 0) View.VISIBLE else View.GONE
        refreshTabCounts()
        if (::searchHeader.isInitialized && searchHeader.isSearchOpen && searchHeader.query.isNotBlank()) {
            performSearch(searchHeader.query, debounce = false)
            return
        }
        searchJob?.cancel()
        loadJob?.cancel()
        loadedCount = 0
        hasMore = true
        isLoading = true
        val tabSnapshot = currentTab
        loadJob = searchScope.launch {
            try {
                val activeTag = selectedTag
                when (tabSnapshot) {
                    Tab.PLANNED -> {
                        val all = store.plannedListItems()
                        updateTagBar(all)
                        val items = if (activeTag != null) all.filter { activeTag in it.tags } else all
                        adapter.set(items, "")
                        hasMore = false
                    }
                    Tab.STARRED -> {
                        val all = store.plannedListItems().filter { it.starred }
                        updateTagBar(all)
                        val items = if (activeTag != null) all.filter { activeTag in it.tags } else all
                        adapter.set(items, "")
                        hasMore = false
                    }
                    Tab.DONE -> {
                        val all = store.doneListItems(sort, PAGE_SIZE, 0)
                        updateTagBar(all)
                        val items = if (activeTag != null) all.filter { activeTag in it.tags } else all
                        adapter.set(items, "")
                        loadedCount = all.size
                        hasMore = all.size == PAGE_SIZE
                    }
                }
            } finally {
                if (loadJob === coroutineContext[Job]) {
                    isLoading = false
                }
            }
        }
    }

    private fun updateTagBar(items: List<TaskListItem>) {
        val tags = items.flatMap { it.tags }.distinct().sorted()
        if (selectedTag != null && selectedTag !in tags) {
            selectedTag = null
        }
        val isSearching = ::searchHeader.isInitialized && searchHeader.isSearchOpen
        if (tags.isEmpty() || isSearching) {
            tagSection.visibility = View.GONE
            return
        }
        tagSection.visibility = View.VISIBLE
        tagBar.removeAllViews()
        addTagChip("Все", null)
        for (tag in tags) {
            addTagChip("#$tag", tag)
        }
    }

    private fun addTagChip(text: String, tagValue: String?) {
        val active = selectedTag == tagValue
        val chip = label(
            text = text,
            sp = 12f,
            color = if (active) Pal.ACCENT_COLOR else Pal.TAG_TEXT,
            mono = true
        ).apply {
            background = if (active) {
                roundStrokeBg(Pal.CARD, Pal.ACCENT_COLOR, 1f, 6)
            } else {
                roundBg(Pal.TAG_BG, 6)
            }
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener {
                selectedTag = if (tagValue != null && selectedTag == tagValue) null else tagValue
                reload()
            }
        }
        tagBar.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply {
            marginEnd = dp(6)
        })
    }

    private fun loadNextPage() {
        if (currentTab != Tab.DONE || isLoading || !hasMore) return
        isLoading = true
        loadJob = searchScope.launch {
            try {
                val more = store.doneListItems(sort, PAGE_SIZE, loadedCount)
                val activeTag = selectedTag
                val filtered = if (activeTag != null) more.filter { activeTag in it.tags } else more
                adapter.append(filtered)
                loadedCount += more.size
                hasMore = more.size == PAGE_SIZE
            } finally {
                if (loadJob === coroutineContext[Job]) {
                    isLoading = false
                }
            }
        }
    }

    private fun performSearch(query: String, debounce: Boolean = true) {
        loadJob?.cancel()
        searchJob?.cancel()
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            emptyView.text = emptyTextFor(currentTab)
            reload()
            return
        }
        emptyView.text = "Ничего не найдено"
        val tabSnapshot = currentTab
        searchJob = searchScope.launch {
            if (debounce) delay(180)
            val folder = if (tabSnapshot == Tab.DONE) Folder.DONE else Folder.PLANNED
            val raw = store.searchListItems(cleanQuery, folder)
            val results = if (tabSnapshot == Tab.STARRED) raw.filter { it.starred } else raw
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
        val raw = input.text.toString().trim()
        if (raw.isEmpty()) return
        input.text.clear()
        val tag = selectedTag
        val text = if (tag != null && tag !in Tags.extract(raw)) "$raw #$tag" else raw
        val starred = currentTab == Tab.STARRED
        searchScope.launch {
            withContext(Dispatchers.IO) { store.create(text, starred = starred) }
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

    private fun restoreDone(t: TaskListItem) {
        searchScope.launch {
            withContext(Dispatchers.IO) { store.restore(t.id) }
            paperToast("Возвращено в «Запланировано»")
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

    private fun confirmClearDone() {
        PaperModal.confirm(
            ctx = this,
            title = "Очистить завершённые?",
            message = "Все завершённые задачи будут перемещены в корзину."
        ) {
            searchScope.launch {
                withContext(Dispatchers.IO) { store.trashAllDone() }
                reload()
            }
        }
    }

    private fun showMenu(anchor: View) {
        val items = mutableListOf<PaperMenuItem>()
        if (currentTab == Tab.DONE) {
            items += PaperMenuItem("Очистить завершённые", R.drawable.ic_delete, isDividerAfter = true) {
                confirmClearDone()
            }
        }
        items += PaperMenuItem("Корзина", R.drawable.ic_delete, isDividerAfter = true) {
            startActivity(Intent(this, TrashActivity::class.java))
        }
        items += PaperMenuItem("Синхронизация и бэкап", R.drawable.ic_cloud) {
            startActivity(Intent(this, SyncActivity::class.java))
        }
        showPaperMenu(anchor, items)
    }

    private fun attachItemTouchHelper(rv: RecyclerView) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Pal.BG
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
                if (currentTab == Tab.DONE || isSearching) return 0
                val dragFlags = if (currentTab == Tab.PLANNED && selectedTag == null) {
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
                    searchScope.launch { store.updateSortOrder(ids) }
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
                        ctx = this@MainActivity,
                        title = item.title,
                        items = listOf("Перенести на завтра", "Удалить в корзину"),
                        onCancel = { adapter.notifyItemChanged(pos) }
                    ) { which ->
                        searchScope.launch {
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
                    bgPaint.color = if (dX > 0) Pal.SYNC else Pal.ACCENT_COLOR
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
