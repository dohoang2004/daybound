package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LeaveTrackerTest {
    @Test fun remainingSupportsHalfDaysAndFormatting() {
        val today = LocalDate(2026, 12, 15)
        val cfg = LeaveConfig(
            enabled = true,
            annualDays = 12,
            resetMonth = 12,
            resetDay = 31,
            entries = listOf(
                LeaveEntry(LocalDate(2026, 2, 10), half = false),
                LeaveEntry(LocalDate(2026, 5, 2), half = true),
                LeaveEntry(LocalDate(2026, 8, 20), half = false),
                LeaveEntry(LocalDate(2026, 10, 1), half = true),
                LeaveEntry(LocalDate(2026, 11, 15), half = true)
            )
        )
        val summary = LeaveTracker.summarize(cfg, today)
        assertEquals(3.5, summary.used, 0.001)
        assertEquals(8.5, summary.remaining, 0.001)
        assertEquals(16L, summary.daysUntilCutoff)
        assertEquals("3.5", LeaveTracker.formatDays(summary.used))
        assertEquals("8.5", LeaveTracker.formatDays(summary.remaining))
        assertEquals("12", LeaveTracker.formatDays(12.0))
        assertEquals("0", LeaveTracker.formatDays(0.0))
    }

    @Test fun newYearResetsRemainingToAnnualAllowance() {
        val cfg = LeaveConfig(
            enabled = true,
            annualDays = 12,
            resetMonth = 12,
            resetDay = 31,
            entries = listOf(
                LeaveEntry(LocalDate(2026, 3, 10), half = false),
                LeaveEntry(LocalDate(2026, 7, 15), half = false),
                LeaveEntry(LocalDate(2026, 12, 20), half = true)
            )
        )
        val endOf2026 = LeaveTracker.summarize(cfg, LocalDate(2026, 12, 25))
        assertEquals(2.5, endOf2026.used, 0.001)
        assertEquals(9.5, endOf2026.remaining, 0.001)

        val newYear2027 = LeaveTracker.summarize(cfg, LocalDate(2027, 1, 1))
        assertEquals(0.0, newYear2027.used, 0.001)
        assertEquals(12.0, newYear2027.remaining, 0.001)
        assertEquals(LocalDate(2027, 12, 31), newYear2027.cutoff)
        assertTrue(newYear2027.activeEntries.isEmpty())
    }

    @Test fun customCutoffAndShortMonthClamping() {
        assertEquals(LocalDate(2027, 3, 31), LeaveTracker.nextCutoff(3, 31, LocalDate(2026, 12, 16)))
        assertEquals(LocalDate(2025, 2, 28), LeaveTracker.nextCutoff(2, 31, LocalDate(2025, 1, 1)))
    }
}
