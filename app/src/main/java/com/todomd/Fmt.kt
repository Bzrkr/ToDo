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
