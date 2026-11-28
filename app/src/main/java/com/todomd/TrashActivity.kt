package com.todomd

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu

/** «Корзина»: файлы из КорзинаTodo. Нажатие — восстановить или удалить навсегда. */
class TrashActivity : Activity() {
    private lateinit var store: Store
    private lateinit var adapter: TaskAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)

        adapter = TaskAdapter(
            this, Mode.TRASH,
            onCheck = { store.untrash(it.id); reload() },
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

    private fun reload() {
        adapter.set(store.all(Folder.TRASH).sortedBy { it.title.lowercase() })
    }

    private fun askAction(t: Task) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(t.title)
            .setItems(arrayOf("Восстановить", "Удалить навсегда")) { _, which ->
                if (which == 0) store.untrash(t.id) else store.deleteForever(t.id)
                reload()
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
                store.emptyTrash()
                reload()
            }
            .show()
    }
}
