package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HolidaysTest {
    @Test fun offDays2026IncludesAllOfficialHolidays() {
        val hols2026 = Holidays.offDays(2026)
        assertTrue(LocalDate(2026, 1, 1) in hols2026)
        assertTrue(LocalDate(2026, 2, 16) in hols2026) // Giao thừa
        assertTrue(LocalDate(2026, 2, 17) in hols2026) // Mùng 1
        assertTrue(LocalDate(2026, 2, 20) in hols2026) // Mùng 4
        assertTrue(LocalDate(2026, 4, 26) in hols2026) // Giỗ Tổ 10/3 âm
        assertTrue(LocalDate(2026, 4, 30) in hols2026)
        assertTrue(LocalDate(2026, 5, 1) in hols2026)
        assertTrue(LocalDate(2026, 9, 1) in hols2026)
        assertTrue(LocalDate(2026, 9, 2) in hols2026)
        assertEquals(hols2026, Holidays.offDays(2026))
    }

    @Test fun cultureDayIsOffFrom2026() {
        assertTrue(LocalDate(2026, 11, 24) in Holidays.offDays(2026))
        assertFalse(LocalDate(2025, 11, 24) in Holidays.offDays(2025))
    }
}
