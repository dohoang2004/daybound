package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.number
import kotlin.math.abs

data class StudyItem(val text: String, val done: Boolean = false)

sealed interface StudyStatus {
    data class Behind(val count: Int) : StudyStatus
    data object OnTrack : StudyStatus
    data class Ahead(val count: Int) : StudyStatus
}

object StudyPlan {
    /** "26/12 · name". A task may carry its time, and one that belongs to no event its year: "26/12/2026 19:00 · name". */
    private val PREFIX = Regex("""^(\d{2})/(\d{2})(?:/(\d{4}))?(?: (\d{2}):(\d{2}))?\s*·\s*(.*)$""")

    fun split(
        topics: List<String>,
        from: LocalDate,
        to: LocalDate,
        maxItems: Int = 50,
        maxLength: Int = 200
    ): List<StudyItem> {
        val cleaned = topics.map { it.trim() }.filter { it.isNotEmpty() }.take(maxItems)
        if (cleaned.isEmpty()) return emptyList()
        val end = if (to < from) from else to
        val totalDays = (end.toEpochDays() - from.toEpochDays() + 1L).toInt().coerceAtLeast(1)
        val count = cleaned.size
        val fromEpoch = from.toEpochDays()
        return cleaned.mapIndexed { index, topic ->
            val dayOffset = when {
                totalDays == 1 || count == 1 -> 0
                count >= totalDays -> ((index.toLong() * totalDays) / count).toInt().coerceIn(0, totalDays - 1)
                else -> ((index.toLong() * (totalDays - 1)) / (count - 1)).toInt().coerceIn(0, totalDays - 1)
            }
            val date = LocalDate.fromEpochDays(fromEpoch + dayOffset)
            val dd = date.day.toString().padStart(2, '0')
            val mm = date.month.number.toString().padStart(2, '0')
            val text = "$dd/$mm · $topic".take(maxLength)
            StudyItem(text = text, done = false)
        }
    }

    fun isStudyPlan(texts: List<String>): Boolean =
        texts.isNotEmpty() && texts.all { parseDayMonth(it) != null }

    fun stripPrefix(text: String): String =
        PREFIX.matchEntire(text.trim())?.groupValues?.get(6)?.trim() ?: text.trim()

    /** The time written behind the day, or null for a task that only has a day. */
    fun time(text: String): LocalTime? {
        val (hour, minute) = PREFIX.matchEntire(text.trim())?.destructured?.let { (_, _, _, h, m) -> h.toIntOrNull() to m.toIntOrNull() } ?: return null
        return if (hour in 0..23 && minute in 0..59) LocalTime(hour!!, minute!!) else null
    }

    /** The day in front of [text]: with its year if it has one, otherwise the latest dd/MM that is not after [end]. */
    fun due(text: String, end: LocalDate): LocalDate? {
        val (day, month) = parseDayMonth(text) ?: return null
        PREFIX.matchEntire(text.trim())?.groupValues?.get(3)?.toIntOrNull()?.let { return dayOf(it, month, day) }
        return listOf(end.year, end.year - 1).map { dayOf(it, month, day) }.firstOrNull { it <= end }
    }

    /** With [end] the plan may be longer than half a year; without it the nearest year counts. */
    fun status(items: List<StudyItem>, today: LocalDate, end: LocalDate? = null): StudyStatus? {
        if (items.isEmpty() || items.any { parseDayMonth(it.text) == null }) return null
        val dates = items.mapNotNull { item -> end?.let { due(item.text, it) } ?: parseDayMonth(item.text)?.let { (d, m) -> resolveDate(d, m, today) } }
        // Today's items are still in progress: only earlier days count as late.
        val dueBefore = dates.count { it < today }
        val dueThroughToday = dates.count { it <= today }
        val done = items.count { it.done }
        return when {
            done < dueBefore -> StudyStatus.Behind(dueBefore - done)
            done > dueThroughToday -> StudyStatus.Ahead(done - dueThroughToday)
            else -> StudyStatus.OnTrack
        }
    }

    fun parseDayMonth(text: String): Pair<Int, Int>? {
        val m = PREFIX.matchEntire(text.trim()) ?: return null
        val day = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        val maxDay = when (month) {
            2 -> 29
            4, 6, 9, 11 -> 30
            else -> 31
        }
        if (day > maxDay) return null
        return day to month
    }

    private fun dayOf(year: Int, month: Int, day: Int): LocalDate =
        if (month == 2 && day == 29 && !isLeapYear(year)) LocalDate(year, 2, 28) else LocalDate(year, month, day)

    private fun resolveDate(day: Int, month: Int, reference: LocalDate): LocalDate {
        val refEpoch = reference.toEpochDays()
        val candidates = listOf(reference.year - 1, reference.year, reference.year + 1).map { dayOf(it, month, day) }
        return candidates.minBy { abs(it.toEpochDays() - refEpoch) }
    }

    private fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
}
