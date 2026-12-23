package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class QuickPicksTest {
    @Test fun nextDateComputesNextTetAndNextNationalDay() {
        val tet = assertNotNull(QuickPicks.specByKey("tet_am"))
        assertEquals(LocalDate(2027, 2, 6), QuickPicks.nextDate(tet, LocalDate(2026, 2, 18)))
        assertEquals(LocalDate(2026, 2, 17), QuickPicks.nextDate(tet, LocalDate(2026, 2, 17)))

        val quocKhanh = assertNotNull(QuickPicks.specByKey("quoc_khanh"))
        assertEquals(LocalDate(2027, 9, 2), QuickPicks.nextDate(quocKhanh, LocalDate(2026, 9, 3)))
        assertEquals(LocalDate(2026, 9, 2), QuickPicks.nextDate(quocKhanh, LocalDate(2026, 9, 2)))
    }

    @Test fun templateNextDateUsesDefaultOffsets() {
        val today = LocalDate(2026, 12, 16)
        val anniversary = assertNotNull(QuickPicks.specByKey("anniversary"))
        assertEquals(LocalDate(2025, 12, 16), QuickPicks.nextDate(anniversary, today))

        val birthday = assertNotNull(QuickPicks.specByKey("birthday"))
        assertEquals(LocalDate(2026, 12, 30), QuickPicks.nextDate(birthday, today))
    }
}
