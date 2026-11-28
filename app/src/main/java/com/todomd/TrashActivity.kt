package com.todomd

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** «Корзина»: файлы из КорзинаTodo. Нажатие — восстановить или удалить навсегда. */
class TrashActivity : Activity() {
    private lateinit var store: Store
    private lateinit var adapter: TaskAdapter
    private val uiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var loadJob: Job? = null
    private var loadedCount = 0
    private var hasMore = true
    private var isLoading = false

    companion object {
        private const val PAGE_SIZE = 50
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)

        adapter = TaskAdapter(
            this, Mode.TRASH,
            onCheck = { item ->
                uiScope.launch {
                    withContext(Dispatchers.IO) { store.untrash(item.id) }
                    reload()
                }
            },
            onStar = {},
            onOpen = { t -> askAction(t) }
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
            fitsSystemWindows = true
        }
        root.addView(header("Корзина", Pal.TEXT, true) { v ->
            showPaperMenu(
                v,
                listOf(
                    PaperMenuItem("Очистить корзину", R.drawable.ic_delete) {
                        confirmEmpty()
                    }
                )
            )
        })

        val list = ListView(this).apply {
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            adapter = this@TrashActivity.adapter
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {}
                override fun onScroll(
                    view: AbsListView?,
                    firstVisibleItem: Int,
                    visibleItemCount: Int,
                    totalItemCount: Int
                ) {
                    if (!isLoading && hasMore && totalItemCount > 0 &&
                        firstVisibleItem + visibleItemCount >= totalItemCount - 5
                    ) {
                        loadNextPage()
                    }
                }
            })
        }
        val empty = label("Корзина пуста", 15f, Pal.SYNTAX).apply { gravity = Gravity.CENTER }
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

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun reload() {
        loadJob?.cancel()
        loadedCount = 0
        hasMore = true
        isLoading = true
        loadJob = uiScope.launch {
            try {
                val items = store.trashListItems(PAGE_SIZE, 0)
                adapter.set(items)
                loadedCount = items.size
                hasMore = items.size == PAGE_SIZE
            } finally {
                if (loadJob === coroutineContext[Job]) {
                    isLoading = false
                }
            }
        }
    }

    private fun loadNextPage() {
        if (isLoading || !hasMore) return
        isLoading = true
        loadJob = uiScope.launch {
            try {
                val more = store.trashListItems(PAGE_SIZE, loadedCount)
                adapter.append(more)
                loadedCount += more.size
                hasMore = more.size == PAGE_SIZE
            } finally {
                if (loadJob === coroutineContext[Job]) {
                    isLoading = false
                }
            }
        }
    }

    private fun askAction(t: TaskListItem) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(t.title)
            .setItems(arrayOf("Восстановить", "Удалить навсегда")) { _, which ->
                uiScope.launch {
                    withContext(Dispatchers.IO) {
                        if (which == 0) store.untrash(t.id) else store.deleteForever(t.id)
                    }
                    reload()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun confirmEmpty() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Очистить корзину?")
            .setMessage("Файлы будут удалены без возможности восстановления.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Очистить") { _, _ ->
                uiScope.launch {
                    withContext(Dispatchers.IO) { store.emptyTrash() }
                    reload()
                }
            }
            .show()
    }
}
