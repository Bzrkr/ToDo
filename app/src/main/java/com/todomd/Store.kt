package com.todomd

import android.content.Context
import com.todomd.data.AppDatabase
import com.todomd.data.TaskDao
import com.todomd.data.TaskEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

enum class Folder { PLANNED, DONE, TRASH }

class Store(context: Context) {
    private val app: Context = context.applicationContext
    private val db: AppDatabase = AppDatabase.get(app)
    val dao: TaskDao = db.taskDao()

    private val root: File = app.getExternalFilesDir(null) ?: app.filesDir
    private val dirs = mapOf(
        Folder.PLANNED to File(root, "ЗапланированоToDo"),
        Folder.DONE to File(root, "ЗавершеноToDo"),
        Folder.TRASH to File(root, "КорзинаTodo")
    )

    companion object {
        @Volatile
        private var migrated = false
    }

    init {
        dirs.values.forEach { it.mkdirs() }
        migrateFromFilesIfNeeded()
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

    fun all(f: Folder): List<Task> =
        runBlocking(Dispatchers.IO) {
            dao.getByFolder(f).map { it.toTask() }
        }

    fun plannedSorted(): List<Task> =
        all(Folder.PLANNED).sortedWith(
            compareBy<Task>({ it.due ?: LocalDate.MAX }, { !it.starred }, { it.created })
        )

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
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                androidx.glance.appwidget.GlanceAppWidgetManager(app)
                    .getGlanceIds(com.todomd.glance.TodoGlanceWidget::class.java)
                    .forEach { com.todomd.glance.TodoGlanceWidget().update(app, it) }
            }
        }
    }

    fun save(t: Task, f: Folder) {
        runBlocking(Dispatchers.IO) {
            dao.insertOrUpdate(TaskEntity.fromTask(t, f))
        }
        writeMdFile(t, f)
        changed()
    }

    fun create(title: String, due: LocalDate? = null): Task {
        val t = Task(newId(), title.trim(), due)
        save(t, Folder.PLANNED)
        return t
    }

    fun toggleStar(id: String) {
        val (t, f) = find(id) ?: return
        t.starred = !t.starred
        save(t, f)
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
        if (next != null) {
            writeMdFile(next, Folder.PLANNED)
        }
        changed()
        return t
    }

    fun restore(id: String): Task? {
        val (t, f) = find(id) ?: return null
        if (f != Folder.DONE) return null
        t.completed = null
        runBlocking(Dispatchers.IO) {
            dao.insertOrUpdate(TaskEntity.fromTask(t, Folder.PLANNED))
            dao.deleteGeneratedRepeat(id)
        }
        writeMdFile(t, Folder.PLANNED)
        deleteMdFile(Folder.DONE, id)
        for (n in all(Folder.PLANNED)) {
            if (n.from == id) deleteMdFile(Folder.PLANNED, n.id)
        }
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
        changed()
    }

    fun trashAllDone() {
        val doneTasks = all(Folder.DONE)
        runBlocking(Dispatchers.IO) {
            val entities = doneTasks.map { TaskEntity.fromTask(it, Folder.TRASH) }
            dao.insertAll(entities)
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
        changed()
    }

    fun deleteForever(id: String) {
        runBlocking(Dispatchers.IO) {
            dao.deleteById(id)
        }
        deleteMdFile(Folder.TRASH, id)
    }

    fun emptyTrash() {
        runBlocking(Dispatchers.IO) {
            dao.deleteByFolder(Folder.TRASH)
        }
        dir(Folder.TRASH).listFiles()?.forEach { it.delete() }
    }
}
