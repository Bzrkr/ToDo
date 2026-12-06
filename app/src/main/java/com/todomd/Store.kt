package com.todomd

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.todomd.data.AppDatabase
import com.todomd.data.HomeCounts
import com.todomd.data.TabCounts
import com.todomd.data.TaskDao
import com.todomd.data.TaskEntity
import com.todomd.data.TaskListRow
import com.todomd.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalDateTime

enum class Folder { PLANNED, DONE, TRASH }

class Store(context: Context) {
    private val app: Context = context.applicationContext
    private val db: AppDatabase = AppDatabase.get(app)
    val dao: TaskDao = db.taskDao()

    private val root: File = app.getExternalFilesDir(null) ?: app.filesDir
    private val attachmentsDir: File = File(root, "attachments")
    private val dirs = mapOf(
        Folder.PLANNED to File(root, "ЗапланированоToDo"),
        Folder.DONE to File(root, "ЗавершеноToDo"),
        Folder.TRASH to File(root, "КорзинаTodo")
    )

    companion object {
        @Volatile
        private var migrated = false

        @Volatile
        private var dirsReady = false

        @Volatile
        private var tagsBackfilled = false

        @Volatile
        private var trashCleaned = false

        private const val TRASH_RETENTION_MS = 30L * 24 * 60 * 60 * 1000
        private const val CLEANUP_INTERVAL_MS = 24L * 60 * 60 * 1000

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    init {
        if (!dirsReady) {
            dirs.values.forEach { it.mkdirs() }
            attachmentsDir.mkdirs()
            dirsReady = true
        }
        migrateFromFilesIfNeeded()
        seedStarterDataIfNeeded()
        backfillTagsIfNeeded()
        autoCleanTrashIfNeeded()
    }

    fun dir(f: Folder): File = dirs.getValue(f)
    private fun file(f: Folder, id: String) = File(dir(f), "$id.md")
    fun exists(id: String, f: Folder): Boolean =
        runBlocking(Dispatchers.IO) {
            dao.getById(id)?.folder == f
        }

    private fun migrateFromFilesIfNeeded() {
        if (migrated) return
        runBlocking(Dispatchers.IO) {
            if (dao.count() == 0) {
                val entities = mutableListOf<TaskEntity>()
                for ((folder, dir) in dirs) {
                    val files = dir.listFiles { x -> x.isFile && x.name.endsWith(".md") } ?: continue
                    for (file in files) {
                        val id = file.name.removeSuffix(".md")
                        val task = runCatching { Md.parse(id, file.readText()) }.getOrNull() ?: continue
                        entities.add(TaskEntity.fromTask(task, folder))
                    }
                }
                if (entities.isNotEmpty()) {
                    dao.insertAll(entities)
                }
            }
            migrated = true
        }
    }

    private fun seedStarterDataIfNeeded() {
        val prefs = app.getSharedPreferences("todomd_meta", Context.MODE_PRIVATE)
        if (prefs.getBoolean("starter_seeded_v1", false)) return
        runBlocking(Dispatchers.IO) {
            if (dao.count() == 0) {
                val today = LocalDate.now()
                val now = LocalDateTime.now()
                val plannedTasks = listOf(
                    // Идеи
                    Task(newId(), "Концепт поиска", listId = "ideas", created = now.minusDays(4)),
                    Task(newId(), "Реферальная программа", listId = "ideas", created = now.minusDays(3)),
                    Task(newId(), "Быстрые виджеты на экран", starred = true, listId = "ideas", created = now.minusDays(2)),
                    // Запуск приложения
                    Task(newId(), "Макет главной", due = today.plusDays(1), starred = true, listId = "launch", created = now.minusDays(3)),
                    Task(newId(), "Прототип", due = today.plusDays(2), listId = "launch", created = now.minusDays(2)),
                    Task(newId(), "Проверить сборку релиза", listId = "launch", created = now.minusDays(1)),
                    // Медицина
                    Task(newId(), "Лор", due = today, remindAt = LocalDateTime.of(today, java.time.LocalTime.of(12, 35)), starred = true, listId = "medicine", created = now.minusDays(2)),
                    Task(newId(), "Сдать анализы", listId = "medicine", created = now.minusDays(1)),
                    // Рецепты
                    Task(newId(), "Круассаны на завтрак", listId = "recipes", created = now.minusDays(3)),
                    Task(newId(), "Паста с песто и базиликом", listId = "recipes", created = now.minusDays(1)),
                    // Тренировки
                    Task(newId(), "Пробежка 5 км", due = today.plusDays(1), listId = "workouts", created = now.minusDays(2)),
                    Task(newId(), "Растяжка вечером", listId = "workouts", created = now.minusDays(1)),
                    // Входящие (без списка)
                    Task(newId(), "Купить проездной", starred = true, created = now.minusHours(8)),
                    Task(newId(), "Разобрать заметки за неделю", created = now.minusHours(5)),
                    Task(newId(), "Позвонить родителям", due = today, starred = true, created = now.minusHours(3)),
                    Task(newId(), "Обновить список покупок", created = now.minusHours(1))
                )
                val doneTasks = listOf(
                    Task(newId(), "Настроить шифрование бэкапа", completed = now.minusDays(1), created = now.minusDays(5)),
                    Task(newId(), "Проверить напоминания", completed = now.minusHours(14), created = now.minusDays(4)),
                    Task(newId(), "Оплатить интернет", completed = now.minusHours(6), created = now.minusDays(3))
                )
                val entities = plannedTasks.map { TaskEntity.fromTask(it, Folder.PLANNED) } +
                    doneTasks.map { TaskEntity.fromTask(it, Folder.DONE) }
                dao.insertAll(entities)
                plannedTasks.forEach { writeMdFile(it, Folder.PLANNED) }
                doneTasks.forEach { writeMdFile(it, Folder.DONE) }
            }
            prefs.edit().putBoolean("starter_seeded_v1", true).apply()
        }
    }

    private fun backfillTagsIfNeeded() {
        if (tagsBackfilled) return
        tagsBackfilled = true
        val prefs = app.getSharedPreferences("todomd_meta", Context.MODE_PRIVATE)
        if (prefs.getBoolean("tags_backfilled_v1", false)) return
        widgetScope.launch {
            runCatching {
                val all = dao.getAll()
                val updated = all.mapNotNull { e ->
                    val computed = Tags.extract(e.title, e.note).joinToString(",")
                    if (computed != e.tagsRaw) e.copy(tagsRaw = computed) else null
                }
                if (updated.isNotEmpty()) {
                    dao.insertAll(updated)
                }
                prefs.edit().putBoolean("tags_backfilled_v1", true).apply()
            }
        }
    }

    private fun autoCleanTrashIfNeeded() {
        if (trashCleaned) return
        trashCleaned = true
        val prefs = app.getSharedPreferences("todomd_meta", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastCleanup = prefs.getLong("last_trash_cleanup", 0L)
        if (now - lastCleanup < CLEANUP_INTERVAL_MS) return
        widgetScope.launch {
            runCatching {
                val cutoff = now - TRASH_RETENTION_MS
                val expiredIds = dao.getExpiredTrashIds(cutoff)
                for (id in expiredIds) {
                    deleteMdFile(Folder.TRASH, id)
                    ReminderScheduler.cancel(app, id)
                }
                if (expiredIds.isNotEmpty()) {
                    dao.deleteExpiredTrash(cutoff)
                }
                prefs.edit().putLong("last_trash_cleanup", now).apply()
            }
        }
    }

    fun all(f: Folder): List<Task> =
        runBlocking(Dispatchers.IO) {
            dao.getByFolder(f).map { it.toTask() }
        }

    fun plannedSorted(): List<Task> =
        all(Folder.PLANNED).sortedWith(
            compareBy<Task>({ it.due ?: LocalDate.MAX }, { !it.starred }, { it.created })
        )

    suspend fun plannedListItems(): List<TaskListItem> = withContext(Dispatchers.IO) {
        dao.getPlannedList().map { it.toListItem() }
    }

    suspend fun scheduledListItems(): List<TaskListItem> = withContext(Dispatchers.IO) {
        dao.getScheduledList().map { it.toListItem() }
    }

    suspend fun inboxListItems(): List<TaskListItem> = withContext(Dispatchers.IO) {
        dao.getInboxList().map { it.toListItem() }
    }

    suspend fun starredListItems(): List<TaskListItem> = withContext(Dispatchers.IO) {
        dao.getStarredList().map { it.toListItem() }
    }

    suspend fun listItems(listId: String): List<TaskListItem> = withContext(Dispatchers.IO) {
        dao.getByListId(listId).map { it.toListItem() }
    }

    suspend fun clearListAssignment(listId: String) = withContext(Dispatchers.IO) {
        val affected = dao.getByFolder(Folder.PLANNED).filter { it.listId == listId } +
            dao.getByFolder(Folder.DONE).filter { it.listId == listId }
        dao.clearListId(listId)
        for (e in affected) {
            val t = e.toTask().apply { this.listId = null }
            writeMdFile(t, e.folder)
        }
        changed()
    }

    suspend fun tabCounts(): TabCounts = withContext(Dispatchers.IO) {
        dao.getTabCounts()
    }

    suspend fun homeCounts(): HomeCounts = withContext(Dispatchers.IO) {
        dao.getHomeCounts()
    }

    suspend fun allTags(): List<String> = withContext(Dispatchers.IO) {
        dao.getAllTagsRaw()
            .flatMap { Tags.parseRaw(it) }
            .distinct()
            .sorted()
    }

    suspend fun widgetItems(done: Boolean, limit: Int = 50): List<TaskListItem> = withContext(Dispatchers.IO) {
        val rows = if (done) {
            dao.getDoneListByCompleted(limit, 0)
        } else {
            dao.getPlannedListLimited(limit)
        }
        rows.map { it.toListItem() }
    }

    suspend fun doneTodayListItems(): List<TaskListItem> = withContext(Dispatchers.IO) {
        val todayPrefix = LocalDate.now().toString()
        dao.getDoneTodayList(todayPrefix).map { it.toListItem() }
    }

    suspend fun doneListItems(sort: Int, limit: Int, offset: Int): List<TaskListItem> = withContext(Dispatchers.IO) {
        val rows = when (sort) {
            0 -> dao.getDoneListByDue(limit, offset)
            1 -> dao.getDoneListByCompleted(limit, offset)
            else -> dao.getDoneListByTitle(limit, offset)
        }
        rows.map { it.toListItem() }
    }

    suspend fun trashListItems(limit: Int, offset: Int): List<TaskListItem> = withContext(Dispatchers.IO) {
        dao.getTrashList(limit, offset).map { it.toListItem() }
    }

    suspend fun searchListItems(query: String, folder: Folder): List<TaskListItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val rows = dao.getSearchRows(folder)
        val matched = ArrayList<Pair<TaskListItem, Boolean>>()
        for (row in rows) {
            val titleMatch = row.title.contains(q, ignoreCase = true)
            var snippet: String? = null
            if (!titleMatch) {
                val matchingStep = findMatchingStep(row.stepsRaw, q)
                if (matchingStep != null) {
                    snippet = "Шаг: $matchingStep"
                } else if (row.note.contains(q, ignoreCase = true)) {
                    snippet = "Заметка: ${extractSnippet(row.note, q)}"
                } else {
                    continue
                }
            }
            val (done, total) = countSteps(row.stepsRaw)
            val item = TaskListItem(
                id = row.id,
                title = row.title,
                due = row.due,
                remindAt = row.remindAt,
                starred = row.starred,
                completed = row.completed,
                hasRepeat = row.hasRepeat,
                stepsDone = done,
                stepsTotal = total,
                tags = Tags.parseRaw(row.tagsRaw),
                matchSnippet = snippet,
                listId = row.listId,
                notePreview = firstNoteLine(row.note),
                attachmentsCount = TaskEntity.countAttachments(row.attachmentsRaw)
            )
            matched.add(item to row.title.startsWith(q, ignoreCase = true))
        }
        val sorted = if (folder == Folder.DONE) {
            matched.sortedWith(
                compareBy<Pair<TaskListItem, Boolean>>(
                    { !it.second },
                    { !it.first.title.contains(q, ignoreCase = true) }
                ).thenByDescending { it.first.completed ?: LocalDateTime.MIN }
                    .thenByDescending { it.first.due ?: LocalDate.MIN }
            )
        } else {
            matched.sortedWith(
                compareBy<Pair<TaskListItem, Boolean>>(
                    { !it.second },
                    { !it.first.title.contains(q, ignoreCase = true) },
                    { it.first.due ?: LocalDate.MAX },
                    { !it.first.starred }
                )
            )
        }
        sorted.map { it.first }
    }

    private fun firstNoteLine(note: String): String {
        if (note.isBlank()) return ""
        return note.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    private fun TaskListRow.toListItem(): TaskListItem {
        val (done, total) = countSteps(stepsRaw)
        return TaskListItem(
            id = id,
            title = title,
            due = due,
            remindAt = remindAt,
            starred = starred,
            completed = completed,
            hasRepeat = hasRepeat,
            stepsDone = done,
            stepsTotal = total,
            tags = Tags.parseRaw(tagsRaw),
            listId = listId,
            notePreview = firstNoteLine(note),
            attachmentsCount = TaskEntity.countAttachments(attachmentsRaw)
        )
    }

    private fun countSteps(raw: String): Pair<Int, Int> {
        if (raw.isBlank()) return 0 to 0
        var done = 0
        var total = 0
        var i = 0
        val len = raw.length
        while (i < len) {
            var nextNewline = raw.indexOf('\n', i)
            if (nextNewline == -1) nextNewline = len
            var start = i
            while (start < nextNewline && raw[start] <= ' ') start++
            var end = nextNewline
            while (end > start && raw[end - 1] <= ' ') end--
            if (end > start) {
                total++
                if (end - start >= 4 && raw[start] == '[' && raw[start + 1] == 'x' && raw[start + 2] == ']' && raw[start + 3] == ' ') {
                    done++
                }
            }
            i = nextNewline + 1
        }
        return done to total
    }

    private fun findMatchingStep(raw: String, query: String): String? {
        if (raw.isBlank()) return null
        var i = 0
        val len = raw.length
        while (i < len) {
            var nextNewline = raw.indexOf('\n', i)
            if (nextNewline == -1) nextNewline = len
            val line = raw.substring(i, nextNewline).trim()
            val text = when {
                line.startsWith("[x] ") || line.startsWith("[ ] ") -> line.substring(4)
                else -> line
            }
            if (text.isNotEmpty() && text.contains(query, ignoreCase = true)) {
                return text
            }
            i = nextNewline + 1
        }
        return null
    }

    private fun extractSnippet(text: String, query: String): String {
        val idx = text.indexOf(query, ignoreCase = true)
        if (idx == -1) return ""
        val start = (idx - 16).coerceAtLeast(0)
        val end = (idx + query.length + 24).coerceAtMost(text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return prefix + text.substring(start, end).replace('\n', ' ') + suffix
    }

    fun search(query: String, folder: Folder = Folder.PLANNED): List<Task> {
        val q = query.trim()
        if (q.isEmpty()) {
            return if (folder == Folder.PLANNED) plannedSorted() else all(folder)
        }
        val tasks = all(folder)
        val filtered = tasks.filter { t ->
            t.title.contains(q, ignoreCase = true) ||
                t.note.contains(q, ignoreCase = true) ||
                t.steps.any { it.text.contains(q, ignoreCase = true) }
        }
        return if (folder == Folder.DONE) {
            filtered.sortedWith(
                compareBy<Task>(
                    { !it.title.startsWith(q, ignoreCase = true) },
                    { !it.title.contains(q, ignoreCase = true) }
                ).thenByDescending { it.completed ?: LocalDateTime.MIN }
                 .thenByDescending { it.due ?: LocalDate.MIN }
            )
        } else {
            filtered.sortedWith(
                compareBy<Task>(
                    { !it.title.startsWith(q, ignoreCase = true) },
                    { !it.title.contains(q, ignoreCase = true) },
                    { it.due ?: LocalDate.MAX },
                    { !it.starred },
                    { it.created }
                )
            )
        }
    }

    fun find(id: String): Pair<Task, Folder>? =
        runBlocking(Dispatchers.IO) {
            val entity = dao.getById(id)
            if (entity != null) return@runBlocking entity.toTask() to entity.folder
            for (f in Folder.values()) {
                val x = file(f, id)
                if (x.exists()) {
                    val t = runCatching { Md.parse(id, x.readText()) }.getOrNull() ?: continue
                    dao.insertOrUpdate(TaskEntity.fromTask(t, f))
                    return@runBlocking t to f
                }
            }
            null
        }

    private fun writeMdFile(t: Task, f: Folder) {
        val target = file(f, t.id)
        val tmp = File(dir(f), t.id + ".tmp")
        tmp.writeText(Md.write(t))
        if (!tmp.renameTo(target)) {
            target.writeText(Md.write(t))
            tmp.delete()
        }
    }

    private fun moveMdFile(from: File, to: File) {
        if (!from.renameTo(to)) {
            from.copyTo(to, overwrite = true)
            from.delete()
        }
    }

    private fun deleteMdFile(f: Folder, id: String) {
        file(f, id).delete()
    }

    private fun changed() {
        TodoWidget.refresh(app)
        widgetScope.launch {
            runCatching {
                com.todomd.glance.TodoGlanceWidget.refreshAll(app)
            }
        }
    }

    fun save(t: Task, f: Folder) {
        runBlocking(Dispatchers.IO) {
            dao.insertOrUpdate(TaskEntity.fromTask(t, f))
        }
        writeMdFile(t, f)
        if (f == Folder.PLANNED && t.remindAt != null) {
            ReminderScheduler.schedule(app, t)
        } else {
            ReminderScheduler.cancel(app, t.id)
        }
        changed()
    }

    fun create(
        title: String,
        due: LocalDate? = null,
        starred: Boolean = false,
        listId: String? = null,
        remindAt: LocalDateTime? = null,
        repeat: Repeat? = null,
        note: String = "",
        attachments: List<TaskAttachment> = emptyList()
    ): Task {
        val t = Task(
            id = newId(),
            title = title.trim(),
            due = due,
            remindAt = remindAt,
            starred = starred,
            repeat = repeat,
            note = note.trim(),
            listId = listId,
            attachments = attachments.toMutableList()
        )
        save(t, Folder.PLANNED)
        return t
    }

    fun importAttachment(uri: Uri): TaskAttachment? {
        return runCatching {
            val cr = app.contentResolver
            var displayName = "Файл"
            var reportedSize = 0L
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        c.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) {
                        reportedSize = c.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
            val mime = cr.getType(uri).orEmpty()
            attachmentsDir.mkdirs()
            val safeExt = displayName.substringAfterLast('.', "").replace(Regex("[^a-zA-Z0-9]"), "").take(8)
            val fileName = "att_${System.currentTimeMillis()}_${(1000..9999).random()}" +
                if (safeExt.isNotEmpty()) ".$safeExt" else ""
            val dest = File(attachmentsDir, fileName)
            val maxBytes = 25L * 1024L * 1024L
            var copied = 0L
            cr.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        copied += r
                        if (copied > maxBytes) {
                            dest.delete()
                            return null
                        }
                        out.write(buf, 0, r)
                    }
                }
            } ?: return null
            TaskAttachment(
                uri = dest.absolutePath,
                name = displayName.take(120),
                mime = mime,
                sizeBytes = if (copied > 0L) copied else reportedSize
            )
        }.getOrNull()
    }

    fun resolveAttachmentFile(path: String): File? {
        if (path.isBlank()) return null
        return runCatching {
            val base = attachmentsDir.canonicalFile
            val candidate = File(path).canonicalFile
            val basePrefix = base.path + File.separator
            if (candidate.path.startsWith(basePrefix) && candidate.exists() && candidate.isFile) {
                candidate
            } else null
        }.getOrNull()
    }

    fun deleteAttachmentFile(path: String) {
        resolveAttachmentFile(path)?.delete()
    }

    fun toggleStar(id: String) {
        val (t, f) = find(id) ?: return
        t.starred = !t.starred
        save(t, f)
    }

    suspend fun updateSortOrder(orderedIds: List<String>) = withContext(Dispatchers.IO) {
        dao.updateSortOrders(orderedIds)
        changed()
    }

    fun postponeToTomorrow(id: String): Task? {
        val (t, f) = find(id) ?: return null
        if (f != Folder.PLANNED) return null
        val tomorrow = LocalDate.now().plusDays(1)
        t.due = tomorrow
        t.remindAt = t.remindAt?.let { LocalDateTime.of(tomorrow, it.toLocalTime()) }
        save(t, Folder.PLANNED)
        return t
    }

    fun complete(id: String): Task? {
        val (t, f) = find(id) ?: return null
        if (f != Folder.PLANNED) return null
        t.completed = LocalDateTime.now()
        val next = t.next(LocalDate.now())
        runBlocking(Dispatchers.IO) {
            dao.insertOrUpdate(TaskEntity.fromTask(t, Folder.DONE))
            if (next != null) {
                dao.insertOrUpdate(TaskEntity.fromTask(next, Folder.PLANNED))
            }
        }
        writeMdFile(t, Folder.DONE)
        deleteMdFile(Folder.PLANNED, id)
        ReminderScheduler.cancel(app, id)
        if (next != null) {
            writeMdFile(next, Folder.PLANNED)
            if (next.remindAt != null) ReminderScheduler.schedule(app, next)
        }
        changed()
        return t
    }

    fun restore(id: String): Task? {
        val (t, f) = find(id) ?: return null
        if (f != Folder.DONE) return null
        t.completed = null
        val generatedIds = all(Folder.PLANNED).filter { it.from == id }.map { it.id }
        runBlocking(Dispatchers.IO) {
            dao.insertOrUpdate(TaskEntity.fromTask(t, Folder.PLANNED))
            dao.deleteGeneratedRepeat(id)
        }
        writeMdFile(t, Folder.PLANNED)
        deleteMdFile(Folder.DONE, id)
        for (genId in generatedIds) {
            deleteMdFile(Folder.PLANNED, genId)
            ReminderScheduler.cancel(app, genId)
        }
        if (t.remindAt != null) ReminderScheduler.schedule(app, t)
        changed()
        return t
    }

    fun trash(id: String) {
        val (t, _) = find(id) ?: return
        runBlocking(Dispatchers.IO) {
            dao.insertOrUpdate(TaskEntity.fromTask(t, Folder.TRASH))
        }
        for (folder in listOf(Folder.PLANNED, Folder.DONE)) {
            val s = file(folder, id)
            if (s.exists()) moveMdFile(s, file(Folder.TRASH, id))
        }
        ReminderScheduler.cancel(app, id)
        changed()
    }

    fun trashAllDone() {
        runBlocking(Dispatchers.IO) {
            dao.trashAllDone()
        }
        dir(Folder.DONE).listFiles { x -> x.isFile && x.name.endsWith(".md") }?.forEach {
            moveMdFile(it, File(dir(Folder.TRASH), it.name))
        }
        changed()
    }

    fun untrash(id: String) {
        val (t, f) = find(id) ?: return
        if (f != Folder.TRASH) return
        val targetFolder = if (t.completed != null) Folder.DONE else Folder.PLANNED
        runBlocking(Dispatchers.IO) {
            dao.insertOrUpdate(TaskEntity.fromTask(t, targetFolder))
        }
        val s = file(Folder.TRASH, id)
        if (s.exists()) moveMdFile(s, file(targetFolder, id))
        if (targetFolder == Folder.PLANNED && t.remindAt != null) {
            ReminderScheduler.schedule(app, t)
        }
        changed()
    }

    fun deleteForever(id: String) {
        runBlocking(Dispatchers.IO) {
            dao.deleteById(id)
        }
        deleteMdFile(Folder.TRASH, id)
        ReminderScheduler.cancel(app, id)
    }

    fun emptyTrash() {
        runBlocking(Dispatchers.IO) {
            dao.deleteByFolder(Folder.TRASH)
        }
        dir(Folder.TRASH).listFiles()?.forEach { it.delete() }
    }
}
