package com.todomd

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Главный экран SavedDo:
 * - Папки («Все», «Работа», «Дом», «Хобби»)
 * - Умные карточки 2×2 («Запланировано», «Входящие», «Важное», «Завершено»)
 * - Пользовательские списки («МОИ СПИСКИ») с превью задач и цветными счётчиками
 * - Плавающая нижняя панель навигации («Главная», «Календарь», «Файлы», «Профиль») и FAB «+»
 */
class MainActivity : Activity() {

    private enum class BottomTab(val label: String, val iconRes: Int) {
        HOME("Главная", R.drawable.ic_nav_home),
        CALENDAR("Календарь", R.drawable.ic_nav_calendar),
        FILES("Файлы", R.drawable.ic_nav_files),
        PROFILE("Профиль", R.drawable.ic_nav_profile)
    }

    private data class NavTabViews(
        val root: LinearLayout,
        val icon: ImageView,
        val label: TextView
    )

    private data class SmartCardViews(
        val card: LinearLayout,
        val badge: TextView
    )

    companion object {
        const val ACTION_NEW_TASK = "com.todomd.ACTION_NEW_TASK"
        const val ACTION_NEW_TODAY_TASK = "com.todomd.ACTION_NEW_TODAY_TASK"
        private val RU_LOCALE: Locale = Locale.forLanguageTag("ru")
        private val DAY_NUM_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d", RU_LOCALE)
        private val DAY_SHORT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EE", RU_LOCALE)
        private val FULL_DATE_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", RU_LOCALE)
        private val FULL_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", RU_LOCALE)
    }

    private lateinit var store: Store
    private lateinit var listStore: ListStore

    private lateinit var normalHeaderRow: LinearLayout
    private lateinit var headerTitleView: TextView
    private lateinit var searchHeaderRow: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var searchClearBtn: View
    private lateinit var searchOverlay: FrameLayout
    private lateinit var searchEmptyView: TextView
    private lateinit var searchAdapter: TaskAdapter

    private lateinit var homeScroll: ScrollView
    private lateinit var folderChipsRow: LinearLayout
    private lateinit var dotsRow: LinearLayout
    private lateinit var cardScheduled: SmartCardViews
    private lateinit var cardInbox: SmartCardViews
    private lateinit var cardStarred: SmartCardViews
    private lateinit var cardDone: SmartCardViews
    private lateinit var customListsContainer: LinearLayout

    private lateinit var calendarContainer: LinearLayout
    private lateinit var calendarDaysRow: LinearLayout
    private lateinit var calendarDateTitle: TextView
    private lateinit var calendarListContainer: LinearLayout
    private var selectedCalendarDate: LocalDate = LocalDate.now()

    private lateinit var filesContainer: LinearLayout
    private lateinit var filesFilterRow: LinearLayout
    private lateinit var filesListContainer: LinearLayout
    private var selectedFileFolder: Folder = Folder.PLANNED

    private lateinit var profileContainer: ScrollView
    private lateinit var profileContent: LinearLayout

    private lateinit var fabBtn: FrameLayout
    private lateinit var bottomNavBar: LinearLayout
    private val navTabViews = mutableMapOf<BottomTab, NavTabViews>()

    private var currentTab: BottomTab = BottomTab.HOME
    private var selectedFolder: String = ListStore.FOLDER_ALL
    private var isSearchOpen: Boolean = false
    private var navBottomInset: Int = 0

    private val uiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var reloadJob: Job? = null
    private var searchJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        listStore = ListStore(this)
        setupSystemBars()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)

        savedInstanceState?.let { b ->
            currentTab = BottomTab.values().getOrElse(b.getInt("bottom_tab", 0)) { BottomTab.HOME }
            selectedFolder = b.getString("selected_folder") ?: ListStore.FOLDER_ALL
            b.getString("cal_date")?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()?.let { d -> selectedCalendarDate = d }
            }
        }

        val rootFrame = FrameLayout(this).apply {
            setBackgroundColor(Pal.BG)
            fitsSystemWindows = true
        }

        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
        }

        mainCol.addView(buildTopHeader(), LinearLayout.LayoutParams(MATCH, WRAP))

        val bodyFrame = FrameLayout(this)
        homeScroll = buildHomeTab()
        calendarContainer = buildCalendarTab()
        filesContainer = buildFilesTab()
        profileContainer = buildProfileTab()
        searchOverlay = buildSearchOverlay()

        bodyFrame.addView(homeScroll, FrameLayout.LayoutParams(MATCH, MATCH))
        bodyFrame.addView(calendarContainer, FrameLayout.LayoutParams(MATCH, MATCH))
        bodyFrame.addView(filesContainer, FrameLayout.LayoutParams(MATCH, MATCH))
        bodyFrame.addView(profileContainer, FrameLayout.LayoutParams(MATCH, MATCH))
        bodyFrame.addView(searchOverlay, FrameLayout.LayoutParams(MATCH, MATCH))

        mainCol.addView(bodyFrame, LinearLayout.LayoutParams(MATCH, 0, 1f))
        rootFrame.addView(mainCol, FrameLayout.LayoutParams(MATCH, MATCH))

        // Floating Action Button (+)
        fabBtn = buildFab()
        rootFrame.addView(
            fabBtn,
            FrameLayout.LayoutParams(dp(56), dp(56)).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                rightMargin = dp(20)
                bottomMargin = dp(90)
            }
        )

        // Floating Translucent Bottom Navigation Pill
        bottomNavBar = buildBottomNav()
        rootFrame.addView(
            bottomNavBar,
            FrameLayout.LayoutParams(MATCH, dp(64)).apply {
                gravity = Gravity.BOTTOM
                leftMargin = dp(16)
                rightMargin = dp(16)
                bottomMargin = dp(14)
            }
        )

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            mainCol.setPadding(sysBars.left, sysBars.top, sysBars.right, 0)
            navBottomInset = sysBars.bottom
            updateFloatingMargins()
            insets
        }

        setContentView(rootFrame)
        selectBottomTab(currentTab, reloadNow = false)

        if (savedInstanceState == null) {
            handleShortcutIntent(intent)
        }
    }

    private fun updateFloatingMargins() {
        (bottomNavBar.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.bottomMargin = dp(14) + navBottomInset
            bottomNavBar.layoutParams = lp
        }
        (fabBtn.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.bottomMargin = dp(90) + navBottomInset
            fabBtn.layoutParams = lp
        }
        homeScroll.getChildAt(0)?.setPadding(0, dp(4), 0, dp(128) + navBottomInset)
        calendarListContainer.setPadding(dp(16), 0, dp(16), dp(128) + navBottomInset)
        filesListContainer.setPadding(dp(16), 0, dp(16), dp(128) + navBottomInset)
        profileContent.setPadding(dp(16), dp(8), dp(16), dp(128) + navBottomInset)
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
        outState.putInt("bottom_tab", currentTab.ordinal)
        outState.putString("selected_folder", selectedFolder)
        outState.putString("cal_date", selectedCalendarDate.toString())
    }

    override fun onResume() {
        super.onResume()
        reloadCurrentTab()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (isSearchOpen) {
            closeSearch()
            return
        }
        if (currentTab != BottomTab.HOME) {
            selectBottomTab(BottomTab.HOME)
            return
        }
        super.onBackPressed()
    }

    // ==================== TOP HEADER & INLINE SEARCH ====================

    private fun buildTopHeader(): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
        }

        normalHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(8), dp(6))
        }
        headerTitleView = label("SavedDo", 26f, Pal.TEXT, bold = true).apply {
            letterSpacing = -0.02f
        }
        normalHeaderRow.addView(headerTitleView, LinearLayout.LayoutParams(0, WRAP, 1f))
        normalHeaderRow.addView(icon(R.drawable.ic_search, Pal.TEXT, box = 44, pad = 10) {
            openSearch()
        })
        normalHeaderRow.addView(icon(R.drawable.ic_more, Pal.TEXT, box = 44, pad = 10) { v ->
            showMainMenu(v)
        })

        searchHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(10), dp(12), dp(8))
            visibility = View.GONE
        }
        searchInput = EditText(this).apply {
            hint = "Поиск по всем задачам"
            setTextColor(Pal.TEXT)
            setHintTextColor(Pal.SYNTAX)
            textSize = 15.5f
            background = null
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(8), 0, dp(8), 0)
        }
        searchClearBtn = icon(R.drawable.ic_close, Pal.DIM, box = 36, pad = 8) {
            searchInput.text.clear()
            searchInput.requestFocus()
            showKeyboard(searchInput)
        }.apply { visibility = View.GONE }

        val searchBox = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 14)
            setPadding(dp(10), 0, dp(4), 0)
        }
        val searchIconInside = ImageView(this).apply {
            setImageResource(R.drawable.ic_search)
            setColorFilter(Pal.DIM)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                marginEnd = dp(4)
            }
        }
        searchBox.addView(searchIconInside)
        searchBox.addView(searchInput, LinearLayout.LayoutParams(0, MATCH, 1f))
        searchBox.addView(searchClearBtn)

        searchHeaderRow.addView(icon(R.drawable.ic_back, Pal.TEXT, box = 44, pad = 10) {
            closeSearch()
        })
        searchHeaderRow.addView(searchBox, LinearLayout.LayoutParams(0, dp(44), 1f))

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val text = s?.toString().orEmpty()
                searchClearBtn.visibility = if (text.isNotEmpty()) View.VISIBLE else View.GONE
                performGlobalSearch(text)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(searchInput)
                true
            } else false
        }

        wrap.addView(normalHeaderRow)
        wrap.addView(searchHeaderRow)
        return wrap
    }

    private fun buildSearchOverlay(): FrameLayout {
        searchAdapter = TaskAdapter(
            this,
            Mode.PLANNED,
            onCheck = { item ->
                uiScope.launch {
                    withContext(Dispatchers.IO) {
                        if (item.completed != null) store.restore(item.id) else store.complete(item.id)
                    }
                    performGlobalSearch(searchInput.text.toString(), debounce = false)
                }
            },
            onStar = { item ->
                uiScope.launch {
                    withContext(Dispatchers.IO) { store.toggleStar(item.id) }
                    performGlobalSearch(searchInput.text.toString(), debounce = false)
                }
            },
            onOpen = { item ->
                startActivity(Intent(this, TaskActivity::class.java).putExtra("id", item.id))
            },
            onEmptyChanged = { isEmpty ->
                searchEmptyView.visibility = if (isEmpty) View.VISIBLE else View.GONE
            }
        )
        val rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = searchAdapter
            setPadding(0, dp(4), 0, dp(110))
            clipToPadding = false
        }
        searchEmptyView = label("Введите запрос для поиска", 15f, Pal.DIM).apply {
            gravity = Gravity.CENTER
            visibility = View.VISIBLE
        }
        return FrameLayout(this).apply {
            setBackgroundColor(Pal.BG)
            visibility = View.GONE
            addView(rv, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(searchEmptyView, FrameLayout.LayoutParams(MATCH, MATCH))
        }
    }

    private fun openSearch() {
        isSearchOpen = true
        normalHeaderRow.visibility = View.GONE
        searchHeaderRow.visibility = View.VISIBLE
        searchOverlay.visibility = View.VISIBLE
        fabBtn.visibility = View.GONE
        bottomNavBar.visibility = View.GONE
        searchInput.requestFocus()
        showKeyboard(searchInput)
        performGlobalSearch(searchInput.text.toString(), debounce = false)
    }

    private fun closeSearch() {
        isSearchOpen = false
        hideKeyboard(searchInput)
        searchInput.text.clear()
        searchHeaderRow.visibility = View.GONE
        normalHeaderRow.visibility = View.VISIBLE
        searchOverlay.visibility = View.GONE
        fabBtn.visibility = View.VISIBLE
        bottomNavBar.visibility = View.VISIBLE
        reloadCurrentTab()
    }

    private fun performGlobalSearch(query: String, debounce: Boolean = true) {
        searchJob?.cancel()
        val clean = query.trim()
        if (clean.isEmpty()) {
            searchEmptyView.text = "Введите запрос для поиска"
            searchAdapter.set(emptyList(), "")
            return
        }
        searchEmptyView.text = "Ничего не найдено"
        searchJob = uiScope.launch {
            if (debounce) delay(150)
            val planned = store.searchListItems(clean, Folder.PLANNED)
            val done = store.searchListItems(clean, Folder.DONE)
            searchAdapter.set(planned + done, clean)
        }
    }

    // ==================== TAB 0: HOME DASHBOARD (SavedDo) ====================

    private fun buildHomeTab(): ScrollView {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(128))
        }

        // Папки
        content.addView(
            label("Папки", 13.5f, Pal.DIM).apply {
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(20), dp(4), dp(20), dp(10))
            }
        )

        folderChipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        val folderScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(folderChipsRow)
        }
        content.addView(folderScroll, LinearLayout.LayoutParams(MATCH, WRAP))

        // Индикатор точек (• • •)
        dotsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(14))
        }
        content.addView(dotsRow, LinearLayout.LayoutParams(MATCH, WRAP))

        // Сетка 2×2 умных карточек
        val gridCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        cardScheduled = createSmartCard(
            title = "Запланировано",
            iconRes = R.drawable.ic_nav_calendar,
            accentColor = Pal.BLUE
        ) {
            openTaskList(TaskListActivity.MODE_SCHEDULED, null, "Запланировано")
        }
        cardInbox = createSmartCard(
            title = "Входящие",
            iconRes = R.drawable.ic_inbox,
            accentColor = Pal.ORANGE
        ) {
            openTaskList(TaskListActivity.MODE_INBOX, null, "Входящие")
        }
        cardStarred = createSmartCard(
            title = "Важное",
            iconRes = R.drawable.ic_spark_star,
            accentColor = Pal.PINK
        ) {
            openTaskList(TaskListActivity.MODE_STARRED, null, "Важное")
        }
        cardDone = createSmartCard(
            title = "Завершено",
            iconRes = R.drawable.ic_check_ring,
            accentColor = Pal.GREEN
        ) {
            openTaskList(TaskListActivity.MODE_DONE, null, "Завершено")
        }

        row1.addView(cardScheduled.card, LinearLayout.LayoutParams(0, dp(108), 1f).apply { marginEnd = dp(6) })
        row1.addView(cardInbox.card, LinearLayout.LayoutParams(0, dp(108), 1f).apply { marginStart = dp(6) })

        row2.addView(cardStarred.card, LinearLayout.LayoutParams(0, dp(108), 1f).apply { marginEnd = dp(6) })
        row2.addView(cardDone.card, LinearLayout.LayoutParams(0, dp(108), 1f).apply { marginStart = dp(6) })

        gridCol.addView(row1, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })
        gridCol.addView(row2, LinearLayout.LayoutParams(MATCH, WRAP))
        content.addView(gridCol, LinearLayout.LayoutParams(MATCH, WRAP))

        // Заголовок «МОИ СПИСКИ»
        content.addView(
            label("МОИ СПИСКИ", 12.5f, Pal.DIM).apply {
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.05f
                setPadding(dp(20), dp(22), dp(20), dp(12))
            }
        )

        customListsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        content.addView(customListsContainer, LinearLayout.LayoutParams(MATCH, WRAP))

        return ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun createSmartCard(
        title: String,
        iconRes: Int,
        accentColor: Int,
        onClick: () -> Unit
    ): SmartCardViews {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 20)
            foreground = ripple()
            isClickable = true
            isFocusable = true
            setPadding(dp(16), dp(14), dp(14), dp(14))
            setOnClickListener { onClick() }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iv = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(accentColor)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
        }
        val badge = TextView(this).apply {
            text = "0"
            textSize = 14f
            setTextColor(Pal.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(46)
            background = roundBg(accentColor, 14)
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        topRow.addView(iv)
        topRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        topRow.addView(badge, LinearLayout.LayoutParams(WRAP, dp(28)))

        val titleTv = label(title, 17f, Pal.TEXT, bold = true).apply {
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }

        card.addView(topRow, LinearLayout.LayoutParams(MATCH, WRAP))
        card.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        card.addView(titleTv, LinearLayout.LayoutParams(MATCH, WRAP))

        return SmartCardViews(card, badge)
    }

    private fun formatBadgeCount(count: Int): String = if (count > 99) "99+" else count.toString()

    private fun renderFoldersAndDots() {
        val folders = listOf(ListStore.FOLDER_ALL) + listStore.getFolders()
        if (selectedFolder !in folders) selectedFolder = ListStore.FOLDER_ALL

        folderChipsRow.removeAllViews()
        folders.forEachIndexed { index, name ->
            val selected = name == selectedFolder
            val chip = TextView(this).apply {
                text = name
                textSize = 15f
                setTextColor(if (selected) Pal.TEXT else Color.parseColor("#E4E5EC"))
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                minWidth = dp(74)
                background = roundBg(if (selected) Pal.BLUE else Pal.CHIP_BG, 21)
                setPadding(dp(20), dp(9), dp(20), dp(9))
                isClickable = true
                setOnClickListener {
                    if (selectedFolder != name) {
                        selectedFolder = name
                        renderFoldersAndDots()
                        reloadHomeData()
                    }
                }
                if (name != ListStore.FOLDER_ALL) {
                    setOnLongClickListener {
                        PaperModal.confirm(
                            ctx = this@MainActivity,
                            title = "Удалить папку «$name»?",
                            message = "Списки из этой папки сохранятся и перенесутся в другую папку.",
                            confirmText = "Удалить"
                        ) {
                            listStore.deleteFolder(name)
                            if (selectedFolder == name) selectedFolder = ListStore.FOLDER_ALL
                            renderFoldersAndDots()
                            reloadHomeData()
                        }
                        true
                    }
                }
            }
            folderChipsRow.addView(chip, LinearLayout.LayoutParams(WRAP, dp(40)).apply {
                if (index < folders.lastIndex) marginEnd = dp(10)
            })
        }

        // 3 индикаторные точки под папками (активная отражает выбранную группу папок)
        dotsRow.removeAllViews()
        val selectedIndex = folders.indexOf(selectedFolder).coerceAtLeast(0)
        val activeDot = when {
            selectedIndex == 0 -> 0
            selectedIndex == folders.lastIndex && folders.size > 2 -> 2
            else -> 1
        }
        for (i in 0 until 3) {
            val dot = View(this).apply {
                background = circleBg(if (i == activeDot) Pal.BLUE else Pal.DOT_INACTIVE)
            }
            dotsRow.addView(dot, LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                if (i < 2) marginEnd = dp(8)
            })
        }
    }

    private fun reloadHomeData() {
        reloadJob?.cancel()
        renderFoldersAndDots()
        reloadJob = uiScope.launch {
            val counts = store.homeCounts()
            val allPlanned = store.plannedListItems()

            cardScheduled.badge.text = formatBadgeCount(counts.scheduled)
            cardInbox.badge.text = formatBadgeCount(counts.inbox)
            cardStarred.badge.text = formatBadgeCount(counts.starred)
            cardDone.badge.text = formatBadgeCount(counts.done)

            val lists = listStore.getLists().let { all ->
                if (selectedFolder == ListStore.FOLDER_ALL) all
                else all.filter { it.folder == selectedFolder }
            }

            val tasksByList = allPlanned.groupBy { it.listId }
            customListsContainer.removeAllViews()

            if (lists.isEmpty()) {
                val emptyCard = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 20)
                    setPadding(dp(20), dp(26), dp(20), dp(26))
                }
                emptyCard.addView(label("В папке «$selectedFolder» пока нет списков", 14.5f, Pal.DIM))
                val addBtn = label("+ Создать список", 14.5f, Pal.BLUE, bold = true).apply {
                    setPadding(dp(14), dp(12), dp(14), dp(4))
                    setOnClickListener { showCreateListDialog(defaultFolder = selectedFolder) }
                }
                emptyCard.addView(addBtn)
                customListsContainer.addView(emptyCard, LinearLayout.LayoutParams(MATCH, WRAP))
            } else {
                for (customList in lists) {
                    val items = tasksByList[customList.id].orEmpty()
                    customListsContainer.addView(
                        buildCustomListCard(customList, items),
                        LinearLayout.LayoutParams(MATCH, WRAP).apply {
                            bottomMargin = dp(12)
                        }
                    )
                }
            }
        }
    }

    private fun buildCustomListCard(customList: CustomList, tasks: List<TaskListItem>): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 20)
            foreground = ripple()
            isClickable = true
            isFocusable = true
            setPadding(dp(16), dp(15), dp(14), dp(15))
            setOnClickListener {
                openTaskList(TaskListActivity.MODE_CUSTOM, customList.id, customList.name)
            }
            setOnLongClickListener {
                showCustomListOptions(customList)
                true
            }
        }

        // Круглая цветная иконка слева
        val iconCircle = FrameLayout(this).apply {
            background = circleBg(customList.iconBgColor())
        }
        val emojiTv = TextView(this).apply {
            text = customList.icon
            textSize = 21f
            gravity = Gravity.CENTER
        }
        iconCircle.addView(emojiTv, FrameLayout.LayoutParams(MATCH, MATCH))
        card.addView(iconCircle, LinearLayout.LayoutParams(dp(48), dp(48)))

        // Название и подзаголовок-превью задач
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(10), 0)
        }
        val titleTv = label(customList.name, 17f, Pal.TEXT, bold = true).apply {
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        val subtitleTv = label(buildListSubtitle(tasks), 13.5f, Pal.DIM).apply {
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        }
        textCol.addView(titleTv)
        textCol.addView(subtitleTv)
        card.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))

        // Цветной бейдж счётчика справа
        val badge = TextView(this).apply {
            text = formatBadgeCount(tasks.size)
            textSize = 13.5f
            setTextColor(Pal.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(46)
            background = roundBg(customList.badgeColor(), 14)
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        card.addView(badge, LinearLayout.LayoutParams(WRAP, dp(28)))

        return card
    }

    private fun buildListSubtitle(tasks: List<TaskListItem>): String {
        if (tasks.isEmpty()) return "Нет активных задач"
        val first = tasks.first()
        val today = LocalDate.now()
        val rem = first.remindAt
        if (rem != null) {
            val prefix = when (rem.toLocalDate()) {
                today -> "Сегодня "
                today.plusDays(1) -> "Завтра "
                else -> ""
            }
            return "${first.title} · $prefix${FULL_DATE_TIME_FMT.format(rem)}"
        }
        if (tasks.size == 1) {
            val due = first.due
            return if (due != null) {
                val prefix = when (due) {
                    today -> "Сегодня "
                    today.plusDays(1) -> "Завтра "
                    else -> ""
                }
                "${first.title} · $prefix${FULL_DATE_FMT.format(due)}"
            } else {
                first.title
            }
        }
        return tasks.take(2).joinToString(" · ") { it.title }
    }

    private fun showCustomListOptions(customList: CustomList) {
        PaperModal.actions(
            ctx = this,
            title = "${customList.icon} ${customList.name}",
            items = listOf("Открыть список", "Переименовать", "Удалить список")
        ) { which ->
            when (which) {
                0 -> openTaskList(TaskListActivity.MODE_CUSTOM, customList.id, customList.name)
                1 -> PaperModal.input(
                    ctx = this,
                    title = "Переименовать список",
                    hint = "Название списка",
                    initialValue = customList.name
                ) { newName ->
                    val clean = newName.trim()
                    if (clean.isNotEmpty()) {
                        listStore.updateList(customList.copy(name = clean))
                        reloadHomeData()
                    }
                }
                2 -> PaperModal.confirm(
                    ctx = this,
                    title = "Удалить список «${customList.name}»?",
                    message = "Задачи из списка останутся и перенесутся во «Входящие».",
                    confirmText = "Удалить"
                ) {
                    uiScope.launch {
                        store.clearListAssignment(customList.id)
                        listStore.deleteList(customList.id)
                        reloadHomeData()
                    }
                }
            }
        }
    }

    // ==================== TAB 1: CALENDAR ====================

    private fun buildCalendarTab(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        calendarDaysRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), dp(8), dp(16), dp(12))
        }
        val dayScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(calendarDaysRow)
        }
        root.addView(dayScroll, LinearLayout.LayoutParams(MATCH, WRAP))

        calendarDateTitle = label("", 15f, Pal.DIM, bold = true).apply {
            setPadding(dp(20), dp(4), dp(20), dp(10))
        }
        root.addView(calendarDateTitle)

        calendarListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(128))
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(calendarListContainer, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        return root
    }

    private fun reloadCalendarData() {
        reloadJob?.cancel()
        val today = LocalDate.now()
        calendarDaysRow.removeAllViews()
        for (offset in -2..11) {
            val date = today.plusDays(offset.toLong())
            val selected = date == selectedCalendarDate
            val isToday = date == today
            val dayCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = when {
                    selected -> roundBg(Pal.BLUE, 16)
                    isToday -> roundStrokeBg(Pal.CARD, Pal.BLUE, 1f, 16)
                    else -> roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 16)
                }
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                setOnClickListener {
                    selectedCalendarDate = date
                    reloadCalendarData()
                }
            }
            val dow = DAY_SHORT_FMT.format(date).replaceFirstChar { it.uppercaseChar() }
            dayCard.addView(label(dow, 12f, if (selected) Pal.TEXT else Pal.DIM))
            dayCard.addView(
                label(DAY_NUM_FMT.format(date), 17f, Pal.TEXT, bold = true).apply {
                    setPadding(0, dp(4), 0, 0)
                }
            )
            calendarDaysRow.addView(dayCard, LinearLayout.LayoutParams(dp(56), WRAP).apply {
                marginEnd = dp(8)
            })
        }

        calendarDateTitle.text = Fmt.dueWord(selectedCalendarDate).replaceFirstChar { it.uppercaseChar() } +
            " · " + Fmt.dateFull(selectedCalendarDate)

        reloadJob = uiScope.launch {
            val scheduled = store.scheduledListItems()
            val forDay = scheduled.filter { it.due == selectedCalendarDate }
            val overdue = scheduled.filter { it.due != null && it.due.isBefore(today) }
            val upcoming = scheduled.filter { it.due != null && it.due.isAfter(selectedCalendarDate) }.take(8)

            calendarListContainer.removeAllViews()

            if (forDay.isEmpty()) {
                val emptyCard = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 20)
                    setPadding(dp(20), dp(24), dp(20), dp(24))
                }
                emptyCard.addView(label("На эту дату задач нет", 15f, Pal.DIM))
                val addBtn = label("+ Запланировать задачу", 14.5f, Pal.BLUE, bold = true).apply {
                    setPadding(dp(12), dp(10), dp(12), dp(4))
                    setOnClickListener { showQuickAddDialog(presetDate = selectedCalendarDate) }
                }
                emptyCard.addView(addBtn)
                calendarListContainer.addView(emptyCard, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    bottomMargin = dp(18)
                })
            } else {
                forDay.forEach { task ->
                    calendarListContainer.addView(buildCompactTaskCard(task), LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        bottomMargin = dp(10)
                    })
                }
            }

            if (overdue.isNotEmpty() && selectedCalendarDate >= today) {
                calendarListContainer.addView(
                    label("ПРОСРОЧЕНО", 12.5f, Pal.PINK, bold = true).apply {
                        letterSpacing = 0.05f
                        setPadding(dp(4), dp(14), dp(4), dp(10))
                    }
                )
                overdue.forEach { task ->
                    calendarListContainer.addView(buildCompactTaskCard(task), LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        bottomMargin = dp(10)
                    })
                }
            }

            if (upcoming.isNotEmpty()) {
                calendarListContainer.addView(
                    label("БЛИЖАЙШИЕ", 12.5f, Pal.DIM, bold = true).apply {
                        letterSpacing = 0.05f
                        setPadding(dp(4), dp(14), dp(4), dp(10))
                    }
                )
                upcoming.forEach { task ->
                    calendarListContainer.addView(buildCompactTaskCard(task), LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        bottomMargin = dp(10)
                    })
                }
            }
        }
    }

    private fun buildCompactTaskCard(item: TaskListItem): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 18)
            foreground = ripple()
            isClickable = true
            setPadding(dp(14), dp(12), dp(12), dp(12))
            setOnClickListener {
                startActivity(Intent(this@MainActivity, TaskActivity::class.java).putExtra("id", item.id))
            }
        }

        val chk = ImageView(this).apply {
            setImageResource(R.drawable.ring)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            setOnClickListener {
                uiScope.launch {
                    withContext(Dispatchers.IO) { store.complete(item.id) }
                    paperToast("Задача завершена")
                    reloadCalendarData()
                }
            }
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(8), 0)
        }
        col.addView(label(item.title, 16f, Pal.TEXT, bold = true).apply {
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        })
        val metaParts = mutableListOf<String>()
        item.due?.let { metaParts += Fmt.dueWord(it) }
        item.remindAt?.let { metaParts += Fmt.reminderShort(it) }
        listStore.findList(item.listId)?.let { metaParts += "${it.icon} ${it.name}" }
        if (metaParts.isNotEmpty()) {
            col.addView(label(metaParts.joinToString(" · "), 12.5f, Pal.DIM).apply {
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            })
        }

        val star = ImageView(this).apply {
            setImageResource(if (item.starred) R.drawable.ic_star_filled else R.drawable.ic_star)
            setColorFilter(if (item.starred) Pal.PINK else Pal.STAR_INACTIVE)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            setOnClickListener {
                uiScope.launch {
                    withContext(Dispatchers.IO) { store.toggleStar(item.id) }
                    reloadCalendarData()
                }
            }
        }

        card.addView(chk)
        card.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        card.addView(star)
        return card
    }

    // ==================== TAB 2: MARKDOWN FILES ====================

    private fun buildFilesTab(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        filesFilterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), dp(8), dp(16), dp(12))
        }
        root.addView(filesFilterRow, LinearLayout.LayoutParams(MATCH, WRAP))

        filesListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(128))
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(filesListContainer, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        return root
    }

    private fun reloadFilesData() {
        reloadJob?.cancel()
        filesFilterRow.removeAllViews()
        val tabs = listOf(
            Folder.PLANNED to "Активные",
            Folder.DONE to "Завершённые",
            Folder.TRASH to "Корзина"
        )
        tabs.forEach { (folder, title) ->
            val selected = folder == selectedFileFolder
            val chip = TextView(this).apply {
                text = title
                textSize = 14f
                setTextColor(if (selected) Pal.TEXT else Color.parseColor("#E4E5EC"))
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                background = roundBg(if (selected) Pal.BLUE else Pal.CHIP_BG, 20)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                setOnClickListener {
                    selectedFileFolder = folder
                    reloadFilesData()
                }
            }
            filesFilterRow.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(8) })
        }

        reloadJob = uiScope.launch {
            val files = withContext(Dispatchers.IO) {
                store.dir(selectedFileFolder)
                    .listFiles { f -> f.isFile && f.name.endsWith(".md") }
                    ?.sortedByDescending { it.lastModified() }
                    ?: emptyList()
            }
            filesListContainer.removeAllViews()
            if (files.isEmpty()) {
                val empty = label("В этой папке пока нет .md файлов", 15f, Pal.DIM).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(20), dp(48), dp(20), dp(20))
                }
                filesListContainer.addView(empty, LinearLayout.LayoutParams(MATCH, WRAP))
            } else {
                for (file in files) {
                    filesListContainer.addView(buildMarkdownFileCard(file), LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        bottomMargin = dp(10)
                    })
                }
            }
        }
    }

    private fun buildMarkdownFileCard(file: File): View {
        val taskId = file.name.removeSuffix(".md")
        val previewTitle = runCatching {
            file.useLines { seq ->
                seq.firstOrNull { it.startsWith("# ") }
                    ?.removePrefix("# ")
                    ?.removePrefix("~~")
                    ?.removeSuffix("~~")
                    ?.trim()
            }
        }.getOrNull().orEmpty().ifBlank { file.name }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 18)
            foreground = ripple()
            isClickable = true
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { showMarkdownPreview(file, taskId, previewTitle) }
        }

        val iconWrap = FrameLayout(this).apply {
            background = circleBg(Color.parseColor("#243054"))
        }
        val iv = ImageView(this).apply {
            setImageResource(R.drawable.ic_nav_files)
            setColorFilter(Pal.BLUE)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        iconWrap.addView(iv, FrameLayout.LayoutParams(MATCH, MATCH))
        card.addView(iconWrap, LinearLayout.LayoutParams(dp(42), dp(42)))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(8), 0)
        }
        col.addView(label(previewTitle, 15.5f, Pal.TEXT, bold = true).apply {
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        })
        col.addView(label("${file.name} · ${file.length()} B", 12f, Pal.DIM, mono = true).apply {
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        })
        card.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        return card
    }

    private fun showMarkdownPreview(file: File, taskId: String, title: String) {
        val raw = runCatching { file.readText() }.getOrElse { "Не удалось прочитать файл" }
        val tv = label(raw, 12.5f, Pal.TEXT, mono = true).apply {
            setPadding(dp(18), dp(8), dp(18), dp(16))
            setLineSpacing(0f, 1.25f)
        }
        val scroll = ScrollView(this).apply { addView(tv) }
        PaperModal.custom(
            ctx = this,
            title = title,
            contentView = scroll,
            positiveText = if (selectedFileFolder != Folder.TRASH) "Открыть задачу" else "Закрыть",
            cancelText = "Закрыть"
        ) {
            if (selectedFileFolder != Folder.TRASH) {
                startActivity(Intent(this, TaskActivity::class.java).putExtra("id", taskId))
            }
        }
    }

    // ==================== TAB 3: PROFILE & SETTINGS ====================

    private fun buildProfileTab(): ScrollView {
        profileContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(128))
        }
        return ScrollView(this).apply {
            visibility = View.GONE
            isVerticalScrollBarEnabled = false
            addView(profileContent, FrameLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun reloadProfileData() {
        reloadJob?.cancel()
        reloadJob = uiScope.launch {
            val counts = store.homeCounts()
            val listsCount = listStore.getLists().size
            val foldersCount = listStore.getFolders().size

            profileContent.removeAllViews()

            // Карточка профиля
            val headerCard = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 20)
                setPadding(dp(18), dp(18), dp(18), dp(18))
            }
            val avatar = FrameLayout(this@MainActivity).apply {
                background = circleBg(Pal.BLUE)
            }
            avatar.addView(
                label("SD", 18f, Pal.TEXT, bold = true).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(MATCH, MATCH)
            )
            headerCard.addView(avatar, LinearLayout.LayoutParams(dp(52), dp(52)))

            val infoCol = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, 0, 0)
            }
            infoCol.addView(label("SavedDo", 19f, Pal.TEXT, bold = true))
            infoCol.addView(label("Локальный Markdown + AES-256 бэкап", 13f, Pal.DIM).apply {
                setPadding(0, dp(3), 0, 0)
            })
            headerCard.addView(infoCol, LinearLayout.LayoutParams(0, WRAP, 1f))
            profileContent.addView(headerCard, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = dp(14)
            })

            // Мини-статистика
            val statsRow = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            statsRow.addView(buildStatTile("В работе", (counts.inbox + counts.scheduled).toString(), Pal.BLUE), LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(8) })
            statsRow.addView(buildStatTile("Выполнено", counts.done.toString(), Pal.GREEN), LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(8) })
            statsRow.addView(buildStatTile("Списков", "$listsCount · $foldersCount п.", Pal.ORANGE), LinearLayout.LayoutParams(0, WRAP, 1f))
            profileContent.addView(statsRow, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = dp(18)
            })

            profileContent.addView(
                label("УПРАВЛЕНИЕ", 12.5f, Pal.DIM, bold = true).apply {
                    letterSpacing = 0.05f
                    setPadding(dp(4), dp(4), dp(4), dp(10))
                }
            )

            profileContent.addView(buildProfileActionCard(R.drawable.ic_cloud, Pal.BLUE, "Синхронизация и бэкап", "Google Drive и шифрование AES-256") {
                startActivity(Intent(this@MainActivity, SyncActivity::class.java))
            })
            profileContent.addView(buildProfileActionCard(R.drawable.ic_delete, Pal.PINK, "Корзина", "Восстановление удалённых задач") {
                startActivity(Intent(this@MainActivity, TrashActivity::class.java))
            })
            profileContent.addView(buildProfileActionCard(R.drawable.ic_add, Pal.GREEN, "Создать список", "Добавить новый список в «МОИ СПИСКИ»") {
                showCreateListDialog()
            })
            profileContent.addView(buildProfileActionCard(R.drawable.ic_tag, Pal.ORANGE, "Добавить папку", "Новая категория для группировки списков") {
                showCreateFolderDialog()
            })
        }
    }

    private fun buildStatTile(title: String, value: String, accent: Int): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 18)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            addView(label(value, 18f, accent, bold = true))
            addView(label(title, 12.5f, Pal.DIM).apply { setPadding(0, dp(4), 0, 0) })
        }
    }

    private fun buildProfileActionCard(
        iconRes: Int,
        tint: Int,
        title: String,
        subtitle: String,
        onClick: () -> Unit
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.CARD, Pal.CARD_STROKE, 1f, 18)
            foreground = ripple()
            isClickable = true
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { onClick() }
        }
        val iv = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(tint)
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        col.addView(label(title, 16f, Pal.TEXT, bold = true))
        col.addView(label(subtitle, 13f, Pal.DIM).apply { setPadding(0, dp(2), 0, 0) })
        card.addView(iv)
        card.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        return card.apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = dp(10)
            }
        }
    }

    // ==================== FLOATING FAB & BOTTOM NAV ====================

    private fun buildFab(): FrameLayout {
        val fab = FrameLayout(this).apply {
            background = circleBg(Pal.BLUE)
            elevation = dp(8).toFloat()
            isClickable = true
            isFocusable = true
            setOnClickListener { showQuickAddDialog() }
        }
        val plus = ImageView(this).apply {
            setImageResource(R.drawable.ic_add)
            setColorFilter(Pal.TEXT)
        }
        fab.addView(plus, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
        return fab
    }

    private fun buildBottomNav(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundStrokeBg(Pal.NAV_BG, Pal.NAV_STROKE, 1f, 32)
            elevation = dp(10).toFloat()
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }

        BottomTab.values().forEach { tab ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setPadding(dp(4), dp(6), dp(4), dp(6))
                setOnClickListener { selectBottomTab(tab) }
            }
            val iv = ImageView(this).apply {
                setImageResource(tab.iconRes)
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            }
            val tv = label(tab.label, 11f, Pal.DIM).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                isSingleLine = true
                setPadding(0, dp(3), 0, 0)
            }
            col.addView(iv)
            col.addView(tv)
            navTabViews[tab] = NavTabViews(col, iv, tv)
            bar.addView(col, LinearLayout.LayoutParams(0, MATCH, 1f))
        }
        return bar
    }

    private fun selectBottomTab(tab: BottomTab, reloadNow: Boolean = true) {
        currentTab = tab
        headerTitleView.text = when (tab) {
            BottomTab.HOME -> "SavedDo"
            BottomTab.CALENDAR -> "Календарь"
            BottomTab.FILES -> "Файлы"
            BottomTab.PROFILE -> "Профиль"
        }

        homeScroll.visibility = if (tab == BottomTab.HOME) View.VISIBLE else View.GONE
        calendarContainer.visibility = if (tab == BottomTab.CALENDAR) View.VISIBLE else View.GONE
        filesContainer.visibility = if (tab == BottomTab.FILES) View.VISIBLE else View.GONE
        profileContainer.visibility = if (tab == BottomTab.PROFILE) View.VISIBLE else View.GONE

        navTabViews.forEach { (t, views) ->
            val active = t == tab
            views.root.background = if (active) roundBg(Pal.NAV_ACTIVE, 28) else null
            val color = if (active) Pal.BLUE else Pal.DIM
            views.icon.setColorFilter(color)
            views.label.setTextColor(color)
            views.label.typeface = if (active) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.DEFAULT
        }

        if (reloadNow) reloadCurrentTab()
    }

    private fun reloadCurrentTab() {
        if (isSearchOpen) {
            performGlobalSearch(searchInput.text.toString(), debounce = false)
            return
        }
        when (currentTab) {
            BottomTab.HOME -> reloadHomeData()
            BottomTab.CALENDAR -> reloadCalendarData()
            BottomTab.FILES -> reloadFilesData()
            BottomTab.PROFILE -> reloadProfileData()
        }
    }

    // ==================== DIALOGS & NAVIGATION ====================

    private fun openTaskList(mode: String, listId: String?, title: String) {
        startActivity(
            Intent(this, TaskListActivity::class.java).apply {
                putExtra(TaskListActivity.EXTRA_MODE, mode)
                if (listId != null) putExtra(TaskListActivity.EXTRA_LIST_ID, listId)
                putExtra(TaskListActivity.EXTRA_TITLE, title)
            }
        )
    }

    private fun showMainMenu(anchor: View) {
        showPaperMenu(
            anchor,
            listOf(
                PaperMenuItem("Новый список", R.drawable.ic_add) { showCreateListDialog() },
                PaperMenuItem("Новая папка", R.drawable.ic_tag, isDividerAfter = true) { showCreateFolderDialog() },
                PaperMenuItem("Корзина", R.drawable.ic_delete, isDividerAfter = true) {
                    startActivity(Intent(this, TrashActivity::class.java))
                },
                PaperMenuItem("Синхронизация и бэкап", R.drawable.ic_cloud) {
                    startActivity(Intent(this, SyncActivity::class.java))
                }
            )
        )
    }

    private fun showQuickAddDialog(presetDate: LocalDate? = null) {
        val lists = listStore.getLists()
        var chosenListId: String? = null
        var chosenDue: LocalDate? = presetDate

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(14))
        }

        val titleEdit = EditText(this).apply {
            hint = "Что нужно сделать?"
            setTextColor(Pal.TEXT)
            setHintTextColor(Pal.SYNTAX)
            textSize = 16f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = roundStrokeBg(Pal.BG, Pal.DIVIDER, 1f, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        body.addView(titleEdit, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            bottomMargin = dp(12)
        })

        // Выбор списка (горизонтальные чипы)
        body.addView(label("Список", 12.5f, Pal.DIM).apply { setPadding(0, 0, 0, dp(6)) })
        val listRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun rebuildListChips() {
            listRow.removeAllViews()
            val options: List<Pair<String?, String>> = listOf(null to "Входящие") + lists.map { it.id to "${it.icon} ${it.name}" }
            options.forEach { (id, labelTxt) ->
                val active = chosenListId == id
                val chip = label(labelTxt, 13f, if (active) Pal.TEXT else Pal.DIM, bold = active).apply {
                    background = roundBg(if (active) Pal.BLUE else Pal.BG, 14)
                    setPadding(dp(12), dp(7), dp(12), dp(7))
                    setOnClickListener {
                        chosenListId = id
                        rebuildListChips()
                    }
                }
                listRow.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) })
            }
        }
        rebuildListChips()
        body.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(listRow)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) }
        )

        // Быстрый выбор срока
        val dateRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun rebuildDateChips() {
            dateRow.removeAllViews()
            val today = LocalDate.now()
            val opts = listOf(
                null to "Без срока",
                today to "Сегодня",
                today.plusDays(1) to "Завтра"
            )
            opts.forEach { (d, txt) ->
                val active = chosenDue == d
                val chip = label(txt, 13f, if (active) Pal.TEXT else Pal.DIM, bold = active).apply {
                    background = roundBg(if (active) Pal.BLUE else Pal.BG, 14)
                    setPadding(dp(12), dp(7), dp(12), dp(7))
                    setOnClickListener {
                        chosenDue = d
                        rebuildDateChips()
                    }
                }
                dateRow.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) })
            }
        }
        rebuildDateChips()
        body.addView(dateRow, LinearLayout.LayoutParams(MATCH, WRAP))

        PaperModal.custom(
            ctx = this,
            title = "Новая задача",
            contentView = body,
            positiveText = "Создать",
            cancelText = "Отмена",
            neutralText = "+ Список",
            onNeutral = { showCreateListDialog() }
        ) {
            val txt = titleEdit.text.toString().trim()
            if (txt.isEmpty()) return@custom
            uiScope.launch {
                withContext(Dispatchers.IO) {
                    store.create(txt, due = chosenDue, listId = chosenListId)
                }
                paperToast("Задача добавлена")
                reloadCurrentTab()
            }
        }
    }

    private fun showCreateListDialog(defaultFolder: String? = null) {
        val folders = listStore.getFolders()
        var chosenFolder = defaultFolder?.takeIf { it != ListStore.FOLDER_ALL && it in folders }
            ?: folders.firstOrNull()
            ?: "Работа"
        var chosenIcon = ListStore.ICON_PRESETS.first()
        var chosenColorIdx = 0

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(14))
        }

        val nameEdit = EditText(this).apply {
            hint = "Название списка"
            setTextColor(Pal.TEXT)
            setHintTextColor(Pal.SYNTAX)
            textSize = 15.5f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = roundStrokeBg(Pal.BG, Pal.DIVIDER, 1f, 12)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        body.addView(nameEdit, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })

        // Папка
        body.addView(label("Папка", 12.5f, Pal.DIM).apply { setPadding(0, 0, 0, dp(6)) })
        val folderRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun rebuildFolders() {
            folderRow.removeAllViews()
            folders.forEach { f ->
                val active = f == chosenFolder
                val chip = label(f, 13f, if (active) Pal.TEXT else Pal.DIM, bold = active).apply {
                    background = roundBg(if (active) Pal.BLUE else Pal.BG, 14)
                    setPadding(dp(12), dp(7), dp(12), dp(7))
                    setOnClickListener {
                        chosenFolder = f
                        rebuildFolders()
                    }
                }
                folderRow.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) })
            }
        }
        rebuildFolders()
        body.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(folderRow)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) }
        )

        // Иконка
        body.addView(label("Иконка", 12.5f, Pal.DIM).apply { setPadding(0, 0, 0, dp(6)) })
        val iconRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun rebuildIcons() {
            iconRow.removeAllViews()
            ListStore.ICON_PRESETS.forEach { em ->
                val active = em == chosenIcon
                val tv = TextView(this).apply {
                    text = em
                    textSize = 20f
                    gravity = Gravity.CENTER
                    background = if (active) roundStrokeBg(Pal.NAV_ACTIVE, Pal.BLUE, 1.5f, 12) else roundBg(Pal.BG, 12)
                    setOnClickListener {
                        chosenIcon = em
                        rebuildIcons()
                    }
                }
                iconRow.addView(tv, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(6) })
            }
        }
        rebuildIcons()
        body.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(iconRow)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) }
        )

        // Цвет счётчика
        body.addView(label("Цвет", 12.5f, Pal.DIM).apply { setPadding(0, 0, 0, dp(6)) })
        val colorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun rebuildColors() {
            colorRow.removeAllViews()
            ListStore.COLOR_PRESETS.forEachIndexed { idx, pair ->
                val active = idx == chosenColorIdx
                val c = Color.parseColor(pair.first)
                val dot = View(this).apply {
                    background = if (active) roundStrokeBg(c, Pal.TEXT, 2f, 16) else circleBg(c)
                    setOnClickListener {
                        chosenColorIdx = idx
                        rebuildColors()
                    }
                }
                colorRow.addView(dot, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(8) })
            }
        }
        rebuildColors()
        body.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(colorRow)
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )

        PaperModal.custom(
            ctx = this,
            title = "Новый список",
            contentView = body,
            positiveText = "Создать",
            cancelText = "Отмена"
        ) {
            val clean = nameEdit.text.toString().trim()
            if (clean.isEmpty()) return@custom
            listStore.addList(clean, chosenIcon, chosenColorIdx, chosenFolder)
            paperToast("Список «$clean» создан")
            reloadCurrentTab()
        }
    }

    private fun showCreateFolderDialog() {
        PaperModal.input(
            ctx = this,
            title = "Новая папка",
            hint = "Например: Учёба или Финансы",
            saveText = "Создать"
        ) { name ->
            if (listStore.addFolder(name)) {
                paperToast("Папка «${name.trim()}» добавлена")
                reloadCurrentTab()
            } else {
                paperToast("Введите уникальное название папки")
            }
        }
    }
}
