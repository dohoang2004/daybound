package vn.ngayden.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals

class MilestonesTest {
    @Test fun nextMilestoneSequencesDaysAndInterleavesYearlyAnniversaries() {
        // Leap-year start: 365 days (2024-12-31) and 1-year anniversary (2025-01-01) are distinct dates.
        val start = LocalDate(2024, 1, 1)
        val collected = mutableListOf<Milestone>()
        var cursor = start
        repeat(11) {
            val m = Milestones.next(start, cursor)
            collected.add(m)
            cursor = m.date.plus(1, DateTimeUnit.DAY)
        }
        assertEquals(
            listOf(
                Milestone(start.plus(100, DateTimeUnit.DAY), days = 100),
                Milestone(start.plus(200, DateTimeUnit.DAY), days = 200),
                Milestone(start.plus(365, DateTimeUnit.DAY), days = 365),
                Milestone(start.plus(1, DateTimeUnit.YEAR), years = 1),
                Milestone(start.plus(500, DateTimeUnit.DAY), days = 500),
                Milestone(start.plus(2, DateTimeUnit.YEAR), years = 2),
                Milestone(start.plus(1000, DateTimeUnit.DAY), days = 1000),
                Milestone(start.plus(3, DateTimeUnit.YEAR), years = 3),
                Milestone(start.plus(4, DateTimeUnit.YEAR), years = 4),
                Milestone(start.plus(5, DateTimeUnit.YEAR), years = 5),
                Milestone(start.plus(2000, DateTimeUnit.DAY), days = 2000)
            ),
            collected
        )

        // Non-leap-year start: day 365 coincides with 1-year anniversary.
        val nonLeap = LocalDate(2025, 1, 1)
        val m365 = Milestones.next(nonLeap, nonLeap.plus(201, DateTimeUnit.DAY))
        assertEquals(LocalDate(2026, 1, 1), m365.date)
        assertEquals(365L, m365.days)
        assertEquals(1, m365.years)
    }
}
