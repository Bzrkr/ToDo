package com.todomd

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Экран задачи: название, подзадачи, срок (календарь), повтор, заметка, время создания/выполнения. */
class TaskActivity : Activity() {
    private lateinit var store: Store
    private lateinit var task: Task
    private var folder = Folder.PLANNED
    private var saved = false
    private var skipSave = false

    private lateinit var checkView: ImageView
    private lateinit var starView: ImageView
    private lateinit var titleEdit: EditText
    private lateinit var noteEdit: EditText
    private lateinit var stepsBox: LinearLayout
    private lateinit var dueText: TextView
    private lateinit var dueClear: ImageView
    private lateinit var remindText: TextView
    private lateinit var remindClear: ImageView
    private lateinit var repText: TextView
    private lateinit var repClear: ImageView
    private lateinit var tagsText: TextView
    private lateinit var tagsClear: ImageView
    private val uiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val stepViews = mutableListOf<Pair<Step, EditText>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)

        val taskId = savedInstanceState?.getString("task_id") ?: intent.getStringExtra("id")
        val found = taskId?.let { store.find(it) }
        if (found != null) {
            task = found.first
            folder = found.second
            saved = true
        } else {
            task = Task(taskId ?: newId(), "")
            if (intent.getBooleanExtra("today", false)) task.due = LocalDate.now()
        }

        savedInstanceState?.let { bundle ->
            bundle.getString("draft_title")?.let { task.title = it }
            bundle.getString("draft_note")?.let { task.note = it }
            if (found == null) {
                bundle.getString("draft_due")?.let {
                    task.due = runCatching { LocalDate.parse(it) }.getOrNull()
                }
                bundle.getString("draft_remind")?.let {
                    task.remindAt = runCatching { LocalDateTime.parse(it) }.getOrNull()
                }
            }
            saved = bundle.getBoolean("saved", saved)
            val stepsText = bundle.getStringArrayList("steps_text")
            val stepsDone = bundle.getBooleanArray("steps_done")
            if (stepsText != null && stepsDone != null && found == null) {
                task.steps.clear()
                for (i in stepsText.indices) {
                    task.steps.add(Step(stepsText[i], stepsDone.getOrElse(i) { false }))
                }
            }
        }
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                (if (saved) 0 else WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.BG)
            fitsSystemWindows = true
        }

        // верхняя строка: ← Задачи
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(icon(R.drawable.ic_back, Pal.TEXT) { finish() })
        top.addView(label("Задачи", 20f, Pal.TEXT))
        root.addView(top)

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // ○ название ☆
        val titleRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
        }
        checkView = icon(
            if (task.completed != null) R.drawable.circle_done else R.drawable.ring, null
        ) { onTitleCheck() }
        titleEdit = EditText(this).apply {
            setText(task.title)
            setTextColor(if (task.completed != null) Pal.DONE else Pal.TEXT)
            setHintTextColor(Pal.SYNTAX)
            hint = "Название"
            textSize = 20f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            background = null
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            strike(task.completed != null)
        }
        starView = icon(R.drawable.ic_star, Pal.DIM) {
            task.starred = !task.starred
            paintStar()
        }
        titleRow.addView(checkView)
        titleRow.addView(titleEdit, LinearLayout.LayoutParams(0, WRAP, 1f))
        titleRow.addView(starView)
        content.addView(titleRow)
        paintStar()

        // подзадачи
        stepsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(stepsBox)
        for (s in task.steps) addStepRow(s, false)

        val addStep = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            background = ripple()
            isClickable = true
            setOnClickListener { addNewStep() }
        }
        addStep.addView(icon(R.drawable.ic_add, Pal.ACCENT_COLOR))
        addStep.addView(label("Добавить шаг", 16f, Pal.ACCENT_COLOR).apply { setPadding(dp(8), 0, 0, 0) })
        content.addView(addStep)
        content.addView(divider())

        // срок
        dueText = label("", 16f, Pal.DIM)
        dueClear = icon(R.drawable.ic_close, Pal.DIM) {
            task.due = null
            task.repeat = null
            refresh()
        }
        content.addView(line(R.drawable.ic_event, dueText, dueClear).apply {
            setOnClickListener { pickDue() }
        })
        content.addView(divider())

        // напоминание
        remindText = label("", 16f, Pal.DIM)
        remindClear = icon(R.drawable.ic_close, Pal.DIM) {
            task.remindAt = null
            refresh()
        }
        content.addView(line(R.drawable.ic_alarm, remindText, remindClear).apply {
            setOnClickListener { pickRemind() }
        })
        content.addView(divider())

        // повтор
        repText = label("", 16f, Pal.DIM)
        repClear = icon(R.drawable.ic_close, Pal.DIM) {
            task.repeat = null
            refresh()
        }
        content.addView(line(R.drawable.ic_repeat, repText, repClear).apply {
            setOnClickListener {
                RepeatDialog.show(this@TaskActivity, task.repeat, task.due ?: LocalDate.now()) { r ->
                    task.repeat = r
                    if (r != null && task.due == null) task.due = LocalDate.now()
                    refresh()
                }
            }
        })
        content.addView(divider())

        // теги
        tagsText = label("", 16f, Pal.DIM)
        tagsClear = icon(R.drawable.ic_close, Pal.DIM) {
            clearAllTags()
            refresh()
        }
        content.addView(line(R.drawable.ic_tag, tagsText, tagsClear).apply {
            setOnClickListener { pickTags() }
        })

        // когда выполнена
        val c = task.completed
        if (c != null) {
            content.addView(divider())
            content.addView(line(R.drawable.ic_check, label("Выполнено: " + Fmt.dateTime(c), 16f, Pal.DIM), null))
        }
        content.addView(divider())

        // заметка
        noteEdit = EditText(this).apply {
            setText(task.note)
            hint = "Добавить заметку"
            setTextColor(Pal.TEXT)
            setHintTextColor(Pal.SYNTAX)
            textSize = 15f
            background = null
            gravity = Gravity.TOP
            minLines = 4
            setLineSpacing(0f, 1.25f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(dp(20), dp(14), dp(20), dp(14))
        }
        content.addView(noteEdit, LinearLayout.LayoutParams(MATCH, WRAP))

        // нижняя панель: Создано … 🗑
        root.addView(divider())
        val bottom = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), 0, dp(8), 0)
        }
        bottom.addView(label("Создано " + Fmt.created(task.created), 12f, Pal.SYNTAX, mono = true), LinearLayout.LayoutParams(0, WRAP, 1f))
        bottom.addView(icon(R.drawable.ic_delete, Pal.DIM) { deleteTask() })
        root.addView(bottom)

        setContentView(root)
        refresh()
        if (!saved) titleEdit.requestFocus()
    }

    /** Строка «иконка · текст · ✕». */
    private fun line(iconRes: Int, text: TextView, clear: ImageView?): LinearLayout {
        val r = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(4), 0)
            background = ripple()
            isClickable = true
        }
        r.addView(icon(iconRes, Pal.DIM))
        text.setPadding(dp(8), dp(14), dp(8), dp(14))
        r.addView(text, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (clear != null) r.addView(clear)
        return r
    }

    private fun paintStar() {
        starView.setImageResource(if (task.starred) R.drawable.ic_star_filled else R.drawable.ic_star)
        starView.setColorFilter(if (task.starred) Pal.STAR else Pal.DIM)
    }

    private fun refresh() {
        val d = task.due
        dueText.text = if (d != null) "Срок: " + Fmt.dueWord(d) else "Добавить срок"
        dueText.setTextColor(if (d != null) Pal.ACCENT_COLOR else Pal.DIM)
        dueClear.visibility = if (d != null) View.VISIBLE else View.GONE

        val rem = task.remindAt
        remindText.text = if (rem != null) "Напомнить: " + Fmt.reminder(rem) else "Напомнить"
        remindText.setTextColor(if (rem != null) Pal.ACCENT_COLOR else Pal.DIM)
        remindClear.visibility = if (rem != null) View.VISIBLE else View.GONE

        val r = task.repeat
        repText.text = if (r != null) Fmt.repeat(r) else "Повтор"
        repText.setTextColor(if (r != null) Pal.ACCENT_COLOR else Pal.DIM)
        repClear.visibility = if (r != null) View.VISIBLE else View.GONE

        val tags = Tags.extract(titleEdit.text.toString(), noteEdit.text.toString())
        tagsText.text = if (tags.isNotEmpty()) tags.joinToString(" ") { "#$it" } else "Добавить тег"
        tagsText.setTextColor(if (tags.isNotEmpty()) Pal.TAG_TEXT else Pal.DIM)
        tagsClear.visibility = if (tags.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun pickDue() {
        val d = task.due ?: LocalDate.now()
        DatePickerDialog(
            this, android.R.style.Theme_DeviceDefault_Dialog_Alert,
            { _, y, m, day ->
                task.due = LocalDate.of(y, m + 1, day)
                refresh()
            },
            d.year, d.monthValue - 1, d.dayOfMonth
        ).show()
    }

    private fun pickRemind() {
        val baseDate = task.remindAt?.toLocalDate() ?: task.due ?: LocalDate.now()
        val baseTime = task.remindAt?.toLocalTime() ?: LocalTime.now().plusHours(1).withMinute(0)
        DatePickerDialog(
            this, android.R.style.Theme_DeviceDefault_Dialog_Alert,
            { _, y, m, day ->
                val pickedDate = LocalDate.of(y, m + 1, day)
                TimePickerDialog(
                    this, android.R.style.Theme_DeviceDefault_Dialog_Alert,
                    { _, hour, minute ->
                        task.remindAt = LocalDateTime.of(pickedDate, LocalTime.of(hour, minute))
                        refresh()
                        ensureNotificationPermission()
                    },
                    baseTime.hour, baseTime.minute, true
                ).show()
            },
            baseDate.year, baseDate.monthValue - 1, baseDate.dayOfMonth
        ).show()
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 &&
            grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(
                this,
                "Разрешите уведомления в настройках, чтобы получать напоминания",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun pickTags() {
        uiScope.launch {
            val knownTags = store.allTags()
            val currentTags = Tags.extract(titleEdit.text.toString(), noteEdit.text.toString()).toMutableSet()
            val allOptions = (knownTags + currentTags).distinct().sorted().toMutableList()

            val container = LinearLayout(this@TaskActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(12), dp(20), dp(4))
            }
            val tagInput = EditText(this@TaskActivity).apply {
                hint = "Новый тег (например: работа)"
                setSingleLine(true)
                setTextColor(Pal.TEXT)
                setHintTextColor(Pal.SYNTAX)
                inputType = InputType.TYPE_CLASS_TEXT
            }
            container.addView(tagInput)

            val checked = BooleanArray(allOptions.size) { i -> allOptions[i] in currentTags }
            val labels = allOptions.map { "#$it" }.toTypedArray()

            val builder = AlertDialog.Builder(this@TaskActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Теги")
                .setView(container)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Готово") { _, _ ->
                    val nextTags = linkedSetOf<String>()
                    for (i in allOptions.indices) {
                        if (checked[i]) nextTags.add(allOptions[i])
                    }
                    val typed = tagInput.text.toString()
                        .split(',', ' ')
                        .map { it.trim().removePrefix("#").lowercase() }
                        .filter { it.isNotEmpty() && it[0].isLetter() }
                    nextTags.addAll(typed)

                    for (old in currentTags) {
                        if (old !in nextTags) removeTagFromEditors(old)
                    }
                    for (added in nextTags) {
                        if (added !in currentTags) addTagToNote(added)
                    }
                    refresh()
                }
            if (labels.isNotEmpty()) {
                builder.setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                    checked[which] = isChecked
                }
            }
            builder.show()
        }
    }

    private fun addTagToNote(tag: String) {
        val current = noteEdit.text.toString().trimEnd()
        val updated = if (current.isEmpty()) "#$tag" else "$current #$tag"
        noteEdit.setText(updated)
        noteEdit.setSelection(updated.length)
    }

    private fun removeTagFromEditors(tag: String) {
        val regex = Regex("""(^|\s)#${Regex.escape(tag)}(?=\s|$)""", RegexOption.IGNORE_CASE)
        titleEdit.setText(titleEdit.text.toString().replace(regex, " ").trim().replace(Regex("""\s{2,}"""), " "))
        noteEdit.setText(noteEdit.text.toString().replace(regex, " ").trim().replace(Regex("""\s{2,}"""), " "))
    }

    private fun clearAllTags() {
        val tags = Tags.extract(titleEdit.text.toString(), noteEdit.text.toString())
        for (tag in tags) removeTagFromEditors(tag)
    }

    // ---------- подзадачи ----------

    private fun addNewStep() {
        addStepRow(Step(""), true)
    }

    private fun addStepRow(step: Step, focus: Boolean) {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), 0, dp(4), 0)
        }
        val chk = ImageView(this).apply {
            setImageResource(if (step.done) R.drawable.circle_done else R.drawable.ring)
            val p = dp(12)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        val edit = EditText(this).apply {
            setText(step.text)
            hint = "Шаг"
            setTextColor(if (step.done) Pal.DONE else Pal.TEXT)
            setHintTextColor(Pal.SYNTAX)
            textSize = 15f
            background = null
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_NEXT
            strike(step.done)
            setOnEditorActionListener { v, action, _ ->
                if (action == EditorInfo.IME_ACTION_NEXT) {
                    if (v.text.isNotBlank()) addNewStep()
                    true
                } else false
            }
        }
        chk.setOnClickListener {
            step.done = !step.done
            chk.setImageResource(if (step.done) R.drawable.circle_done else R.drawable.ring)
            edit.setTextColor(if (step.done) Pal.DONE else Pal.TEXT)
            edit.strike(step.done)
        }
        val del = icon(R.drawable.ic_close, Pal.DIM, 40, 10) {
            stepsBox.removeView(row)
            stepViews.removeAll { it.second === edit }
        }
        row.addView(chk)
        row.addView(edit, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(del)
        stepsBox.addView(row)
        stepViews.add(step to edit)

        if (focus) {
            edit.requestFocus()
            edit.post {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(edit, 0)
            }
        }
    }

    // ---------- сохранение ----------

    private fun collect() {
        val t = titleEdit.text.toString().replace('\n', ' ').trim()
        task.title = if (t.isEmpty() && saved) "Без названия" else t
        task.note = noteEdit.text.toString().trim()
        task.steps.clear()
        for ((s, e) in stepViews) {
            val txt = e.text.toString().trim()
            if (txt.isNotEmpty()) {
                s.text = txt
                task.steps.add(s)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        collect()
        outState.putString("task_id", task.id)
        outState.putString("draft_title", titleEdit.text.toString())
        outState.putString("draft_note", noteEdit.text.toString())
        task.due?.let { outState.putString("draft_due", it.toString()) }
        task.remindAt?.let { outState.putString("draft_remind", it.toString()) }
        outState.putBoolean("saved", saved)
        outState.putStringArrayList("steps_text", ArrayList(task.steps.map { it.text }))
        outState.putBooleanArray("steps_done", task.steps.map { it.done }.toBooleanArray())
    }

    private fun persist() {
        if (skipSave) return
        collect()
        if (task.title.isBlank()) return
        // задачу могли завершить/удалить из виджета, пока экран был открыт
        if (saved && !store.exists(task.id, folder)) return
        store.save(task, folder)
        saved = true
    }

    override fun onPause() {
        super.onPause()
        persist()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun onTitleCheck() {
        persist()
        if (!saved) return
        when (folder) {
            Folder.PLANNED -> store.complete(task.id)
            Folder.DONE -> store.restore(task.id)
            else -> {}
        }
        skipSave = true
        finish()
    }

    private fun deleteTask() {
        skipSave = true
        if (saved) store.trash(task.id)
        finish()
    }
}
