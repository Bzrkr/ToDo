package com.todomd

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object Fmt {
    private val ru: Locale = Locale.forLanguageTag("ru")
    private val short = DateTimeFormatter.ofPattern("EEE, d MMM", ru)
    private val long = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", ru)
    private val plainLong = DateTimeFormatter.ofPattern("d MMM yyyy", ru)
    private val dt = DateTimeFormatter.ofPattern("d MMM, HH:mm", ru)
    private val dtLong = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", ru)
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", ru)
    private val createdFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", ru)
    private val dayNames = arrayOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")

    /** «вт, 24 нояб.» */
    fun date(d: LocalDate): String =
        (if (d.year == LocalDate.now().year) short else long).format(d)

    fun dateFull(d: LocalDate): String = plainLong.format(d)

    fun dueWord(d: LocalDate): String {
        val today = LocalDate.now()
        return when (d) {
            today -> "сегодня"
            today.plusDays(1) -> "завтра"
            today.minusDays(1) -> "вчера"
            else -> date(d)
        }
    }

    /** «28 нояб., 11:02» */
    fun dateTime(t: LocalDateTime): String =
        (if (t.year == LocalDateTime.now().year) dt else dtLong).format(t)

    fun reminder(t: LocalDateTime): String = "${dueWord(t.toLocalDate())}, ${timeFmt.format(t)}"

    fun reminderShort(t: LocalDateTime): String {
        val d = t.toLocalDate()
        val today = LocalDate.now()
        return if (d == today) timeFmt.format(t) else "${dueWord(d)}, ${timeFmt.format(t)}"
    }

    fun created(t: LocalDateTime): String = createdFmt.format(t)

    fun ago(t: LocalDateTime): String {
        val m = Duration.between(t, LocalDateTime.now()).toMinutes()
        return when {
            m < 1 -> "несколько секунд назад"
            m < 60 -> "$m мин. назад"
            m < 24 * 60 -> "${m / 60} ч. назад"
            else -> t.toLocalDate().let { if (it.year == LocalDate.now().year) short.format(it) else long.format(it) }
        }
    }

    private val dayMonthUpperFmt = DateTimeFormatter.ofPattern("d MMMM", ru)
    private val shortDayMonthFmt = DateTimeFormatter.ofPattern("d MMM", ru)
    private val weekdayShortDayFmt = DateTimeFormatter.ofPattern("EE, d MMM", ru)

    fun dayMonthUpper(d: LocalDate): String = dayMonthUpperFmt.format(d).uppercase(ru)

    fun groupDivider(d: LocalDate?): String {
        if (d == null) return "Без срока"
        val today = LocalDate.now()
        val shortDate = shortDayMonthFmt.format(d).trimEnd('.')
        return when (d) {
            today -> "Сегодня, $shortDate"
            today.plusDays(1) -> "Завтра, $shortDate"
            today.minusDays(1) -> "Вчера, $shortDate"
            else -> weekdayShortDayFmt.format(d).replaceFirstChar { it.uppercaseChar() }.trimEnd('.')
        }
    }

    fun timeOnly(t: LocalDateTime): String = timeFmt.format(t)

    fun dueChipLabel(due: LocalDate?, remindAt: LocalDateTime?): String {
        if (due == null && remindAt == null) return "Срок"
        val date = due ?: remindAt!!.toLocalDate()
        val base = dueWord(date).replaceFirstChar { it.uppercaseChar() }
        return if (remindAt != null) "$base, ${timeFmt.format(remindAt)}" else base
    }

    fun pluralTasks(count: Int): String = "$count ${pluralRu(count, "задача", "задачи", "задач")}"

    fun pluralSubtasks(done: Int, total: Int): String =
        "$done из $total ${pluralRu(total, "подзадачи", "подзадач", "подзадач")}"

    private fun pluralRu(count: Int, one: String, few: String, many: String): String {
        val abs = kotlin.math.abs(count) % 100
        val n1 = abs % 10
        return when {
            abs in 11..19 -> many
            n1 in 2..4 -> few
            n1 == 1 -> one
            else -> many
        }
    }

    fun fileSize(bytes: Long): String {
        if (bytes <= 0L) return "Файл"
        if (bytes < 1024L) return "$bytes B"
        if (bytes < 1024L * 1024L) return "${bytes / 1024L} KB"
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    fun repeat(r: Repeat): String {
        val n = r.interval
        val base = when (r.unit) {
            RUnit.DAY -> if (n == 1) "Каждый день" else "Каждые $n дн."
            RUnit.WEEK -> {
                val w = if (n == 1) "Каждую неделю" else "Каждые $n нед."
                if (r.days.isEmpty()) w
                else w + ": " + r.days.sorted().joinToString(", ") { dayNames[(it - 1).coerceIn(0, 6)] }
            }
            RUnit.MONTH -> if (n == 1) "Каждый месяц" else "Каждые $n мес."
            RUnit.YEAR -> if (n == 1) "Каждый год" else "Каждые $n г."
        }
        val u = r.until
        val c = r.count
        return when {
            u != null -> "$base, до ${dateFull(u)}"
            c != null -> "$base, ещё $c раз"
            else -> base
        }
    }
}
