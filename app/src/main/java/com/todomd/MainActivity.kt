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
        val empty = label("Все дела завершены.\nВремя чистого листа.", 15f, Pal.SYNTAX).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
        }
        list.emptyView = empty
        val frame = FrameLayout(this)
        frame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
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
        val barContainer = LinearLayout(this).apply {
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
