package vn.ngayden.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.math.round

data class LeaveEntry(val date: LocalDate, val half: Boolean = false)

data class LeaveConfig(
    val enabled: Boolean = false,
    val annualDays: Int = 12,
    val resetMonth: Int = 12,
    val resetDay: Int = 31,
    val entries: List<LeaveEntry> = emptyList()
)

data class LeaveSummary(
    val used: Double,
    val remaining: Double,
    val annualDays: Int,
    val cutoff: LocalDate,
    val daysUntilCutoff: Long,
    val activeEntries: List<LeaveEntry>
)

object LeaveTracker {
    fun nextCutoff(resetMonth: Int, resetDay: Int, today: LocalDate): LocalDate {
        val month = resetMonth.coerceIn(1, 12)
        val thisYear = safeDate(today.year, month, resetDay)
        return if (thisYear >= today) thisYear else safeDate(today.year + 1, month, resetDay)
    }

    fun cycleStart(resetMonth: Int, resetDay: Int, today: LocalDate): LocalDate {
        val end = nextCutoff(resetMonth, resetDay, today)
        val prevEnd = safeDate(end.year - 1, resetMonth.coerceIn(1, 12), resetDay)
        return prevEnd.plus(1, DateTimeUnit.DAY)
    }

    fun summarize(config: LeaveConfig, today: LocalDate): LeaveSummary {
        val annual = config.annualDays.coerceIn(1, 365)
        val start = cycleStart(config.resetMonth, config.resetDay, today)
        val end = nextCutoff(config.resetMonth, config.resetDay, today)
        val active = config.entries
            .distinctBy { it.date }
            .filter { it.date >= start && it.date <= end }
            .sortedByDescending { it.date }
        val used = active.sumOf { if (it.half) 0.5 else 1.0 }
        val remaining = (annual - used).coerceAtLeast(0.0)
        val daysLeft = (end.toEpochDays() - today.toEpochDays()).coerceAtLeast(0L)
        return LeaveSummary(used, remaining, annual, end, daysLeft, active)
    }

    fun formatDays(value: Double): String {
        val halves = round(value * 2.0).toLong()
        if (halves % 2L == 0L) return (halves / 2L).toString()
        val absHalves = if (halves < 0L) -halves else halves
        val sign = if (halves < 0L) "-" else ""
        return "$sign${absHalves / 2L}.5"
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate {
        val m = month.coerceIn(1, 12)
        val max = daysInMonth(year, m)
        return LocalDate(year, m, day.coerceIn(1, max))
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}
