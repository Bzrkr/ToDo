package com.todomd

import android.content.Context
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

enum class Folder { PLANNED, DONE, TRASH }

/**
 * Хранилище = три папки с .md-файлами (по одному файлу на задачу):
 *   ЗапланированоToDo / ЗавершеноToDo / КорзинаTodo
 * Расположение: <внешняя папка приложения>/ (Android/data/com.todomd/files),
 * без запроса каких-либо разрешений.
 */
class Store(context: Context) {
    private val app: Context = context.applicationContext
    private val root: File = app.getExternalFilesDir(null) ?: app.filesDir
    private val dirs = mapOf(
        Folder.PLANNED to File(root, "ЗапланированоToDo"),
        Folder.DONE to File(root, "ЗавершеноToDo"),
        Folder.TRASH to File(root, "КорзинаTodo")
    )

    init {
        dirs.values.forEach { it.mkdirs() }
    }

    fun dir(f: Folder): File = dirs.getValue(f)
    private fun file(f: Folder, id: String) = File(dir(f), "$id.md")
    fun exists(id: String, f: Folder) = file(f, id).exists()

    // ---------- чтение ----------

    fun all(f: Folder): List<Task> =
        dir(f).listFiles { x -> x.isFile && x.name.endsWith(".md") }
            ?.mapNotNull { x ->
                runCatching { Md.parse(x.name.removeSuffix(".md"), x.readText()) }.getOrNull()
            } ?: emptyList()

    /** Запланированные: по сроку (без срока — в конце), затем избранные, затем по созданию. */
    fun plannedSorted(): List<Task> =
        all(Folder.PLANNED).sortedWith(
            compareBy<Task>({ it.due ?: LocalDate.MAX }, { !it.starred }, { it.created })
        )

    fun find(id: String): Pair<Task, Folder>? {
        for (f in Folder.values()) {
            val x = file(f, id)
            if (x.exists()) {
                val t = runCatching { Md.parse(id, x.readText()) }.getOrNull() ?: return null
                return t to f
            }
        }
        return null
    }

    // ---------- запись ----------

    private fun write(t: Task, f: Folder) {
        val target = file(f, t.id)
        val tmp = File(dir(f), t.id + ".tmp")
        tmp.writeText(Md.write(t))
        if (!tmp.renameTo(target)) {
            target.writeText(Md.write(t))
            tmp.delete()
        }
    }

    private fun moveFile(from: File, to: File) {
        if (!from.renameTo(to)) {
            from.copyTo(to, overwrite = true)
            from.delete()
        }
    }

    private fun changed() = TodoWidget.refresh(app)

    fun save(t: Task, f: Folder) {
        write(t, f)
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

    /**
     * Запланировано -> Завершено. Название зачёркивается, пишется время выполнения.
     * Если у задачи есть повтор — сразу создаётся следующая в «Запланировано».
     */
    fun complete(id: String): Task? {
        val src = file(Folder.PLANNED, id)
        if (!src.exists()) return null
        val t = Md.parse(id, src.readText())
        t.completed = LocalDateTime.now()
        val next = t.next(LocalDate.now())
        write(t, Folder.DONE)
        src.delete()
        if (next != null) write(next, Folder.PLANNED)
        changed()
        return t
    }

    /** Завершено -> Запланировано (случайное нажатие). Автосозданный повтор удаляется. */
    fun restore(id: String): Task? {
        val src = file(Folder.DONE, id)
        if (!src.exists()) return null
        val t = Md.parse(id, src.readText())
        t.completed = null
        write(t, Folder.PLANNED)
        src.delete()
        for (n in all(Folder.PLANNED)) {
            if (n.from == id) file(Folder.PLANNED, n.id).delete()
        }
        changed()
        return t
    }

    /** Удаление = перенос файла в КорзинаTodo. */
    fun trash(id: String) {
        for (f in listOf(Folder.PLANNED, Folder.DONE)) {
            val s = file(f, id)
            if (s.exists()) moveFile(s, file(Folder.TRASH, id))
        }
        changed()
    }

    fun trashAllDone() {
        dir(Folder.DONE).listFiles { x -> x.isFile && x.name.endsWith(".md") }?.forEach {
            moveFile(it, File(dir(Folder.TRASH), it.name))
        }
        changed()
    }

    /** Из корзины: завершённые — обратно в «Завершено», остальные — в «Запланировано». */
    fun untrash(id: String) {
        val s = file(Folder.TRASH, id)
        if (!s.exists()) return
        val t = Md.parse(id, s.readText())
        moveFile(s, file(if (t.completed != null) Folder.DONE else Folder.PLANNED, id))
        changed()
    }

    fun deleteForever(id: String) {
        file(Folder.TRASH, id).delete()
    }

    fun emptyTrash() {
        dir(Folder.TRASH).listFiles()?.forEach { it.delete() }
    }
}
