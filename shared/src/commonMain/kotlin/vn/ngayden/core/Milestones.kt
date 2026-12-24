package vn.ngayden.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

data class Milestone(val date: LocalDate, val days: Long? = null, val years: Int? = null)

object Milestones {
    private val FIXED_DAYS = longArrayOf(100L, 200L, 365L, 500L, 1000L)

    /** Returns the earliest count-up milestone on or after [today] for an event starting on [start]. [firstDay]: the start is day 1, so day 100 comes a day sooner. */
    fun next(start: LocalDate, today: LocalDate, firstDay: Boolean = false): Milestone {
        val lead = if (firstDay) 1L else 0L
        val elapsed = (today.toEpochDays() - start.toEpochDays()).coerceAtLeast(0L) + lead
        val nextDayCount = FIXED_DAYS.firstOrNull { it >= elapsed }
            ?: (((elapsed - 1L) / 1000L + 1L) * 1000L).coerceAtLeast(1000L)
        val dayDate = LocalDate.fromEpochDays(start.toEpochDays() + nextDayCount - lead)

        var yearCount = maxOf(1, today.year - start.year)
        while (yearCount > 1 && start.plus(yearCount - 1, DateTimeUnit.YEAR) >= today) yearCount--
        while (start.plus(yearCount, DateTimeUnit.YEAR) < today) yearCount++
        val yearDate = start.plus(yearCount, DateTimeUnit.YEAR)

        return when {
            dayDate < yearDate -> Milestone(dayDate, days = nextDayCount)
            yearDate < dayDate -> Milestone(yearDate, years = yearCount)
            else -> Milestone(dayDate, days = nextDayCount, years = yearCount)
        }
    }
}
