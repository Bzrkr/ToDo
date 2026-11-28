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

/** Главный экран «Запланировано»: список + быстрый ввод внизу. */
class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var adapter: TaskAdapter
    private lateinit var input: EditText
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView
    private var undoId: String? = null
    private val hideUndo = Runnable { undoBar.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        adapter = TaskAdapter(
            this, Mode.PLANNED,
            onCheck = { complete(it) },
            onStar = { store.toggleStar(it.id); reload() },
            onOpen = { openTask(it) }
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
            fitsSystemWindows = true
        }
        root.addView(header("Запланировано", Pal.TEXT, false) { v -> showMenu(v) })

        val list = ListView(this).apply {
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            adapter = this@MainActivity.adapter
        }
        val empty = label("Нет задач.\nДобавьте первую внизу ↓", 16f, Pal.DIM).apply {
            gravity = Gravity.CENTER
        }
        list.emptyView = empty
        val frame = FrameLayout(this)
        frame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(frame, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // панель «Отменить» после случайного завершения
        undoText = label("Задача завершена", 15f, Pal.TEXT)
        undoBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(Pal.CHIP)
            setPadding(dp(16), 0, dp(4), 0)
            visibility = View.GONE
        }
        undoBar.addView(undoText, LinearLayout.LayoutParams(0, WRAP, 1f))
        val undoBtn = label("ВЕРНУТЬ", 14f, Pal.BLUE, true).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = ripple()
            setOnClickListener { undo() }
        }
        undoBar.addView(undoBtn)
        root.addView(undoBar, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            setMargins(dp(12), dp(4), dp(12), dp(4))
        })

        // быстрый ввод
        input = EditText(this).apply {
            hint = "Новая задача"
            setTextColor(Pal.TEXT)
            setHintTextColor(Pal.DIM)
            textSize = 17f
            background = null
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            setPadding(dp(8), dp(12), dp(8), dp(12))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) {
                    addTask()
                    true
                } else false
            }
        }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Pal.CARD)
            setPadding(dp(16), dp(2), dp(4), dp(2))
        }
        bar.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(icon(R.drawable.ic_add, Pal.BLUE) { addTask() })
        root.addView(bar)

        setContentView(root)

        savedInstanceState?.let { b ->
            undoId = b.getString("undo_id")
            if (b.getBoolean("undo_visible", false) && undoId != null) {
                undoText.text = b.getString("undo_text", "Задача завершена")
                undoBar.visibility = View.VISIBLE
                undoBar.postDelayed(hideUndo, 6000)
            }
            b.getString("input_text")?.let { input.setText(it) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("undo_id", undoId)
        outState.putString("undo_text", undoText.text.toString())
        outState.putBoolean("undo_visible", undoBar.visibility == View.VISIBLE)
        outState.putString("input_text", input.text.toString())
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        adapter.set(store.plannedSorted())
    }

    private fun addTask() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        store.create(text)
        input.text.clear()
        reload()
    }

    private fun openTask(t: Task) {
        startActivity(Intent(this, TaskActivity::class.java).putExtra("id", t.id))
    }

    private fun complete(t: Task) {
        val done = store.complete(t.id)
        if (done != null) {
            undoId = done.id
            undoText.text = if (done.repeat != null) "Завершено · создан следующий повтор" else "Задача завершена"
            undoBar.visibility = View.VISIBLE
            undoBar.removeCallbacks(hideUndo)
            undoBar.postDelayed(hideUndo, 6000)
        }
        reload()
    }

    private fun undo() {
        undoId?.let { store.restore(it) }
        undoId = null
        undoBar.removeCallbacks(hideUndo)
        undoBar.visibility = View.GONE
        reload()
    }

    private fun showMenu(anchor: View) {
        val pm = PopupMenu(this, anchor)
        pm.menu.add(0, 1, 0, "Завершённые")
        pm.menu.add(0, 2, 1, "Корзина")
        pm.menu.add(0, 3, 2, "Синхронизация и бэкап")
        pm.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> startActivity(Intent(this, CompletedActivity::class.java))
                2 -> startActivity(Intent(this, TrashActivity::class.java))
                3 -> startActivity(Intent(this, SyncActivity::class.java))
            }
            true
        }
        pm.show()
    }
}
