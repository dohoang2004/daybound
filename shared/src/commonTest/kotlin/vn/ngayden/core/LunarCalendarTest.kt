package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LunarCalendarTest {
    @Test fun tetAndMajorVietnameseLunarHolidaysMatchReferenceDates() {
        assertEquals(LocalDate(2024, 2, 10), LunarCalendar.toSolar(1, 1, 2024))
        assertEquals(LocalDate(2025, 1, 29), LunarCalendar.toSolar(1, 1, 2025))
        assertEquals(LocalDate(2026, 2, 17), LunarCalendar.toSolar(1, 1, 2026))
        assertEquals(LocalDate(2027, 2, 6), LunarCalendar.toSolar(1, 1, 2027))
        assertEquals(LocalDate(2028, 1, 26), LunarCalendar.toSolar(1, 1, 2028))

        assertEquals(LocalDate(2025, 4, 7), LunarCalendar.toSolar(10, 3, 2025))
        assertEquals(LocalDate(2026, 4, 26), LunarCalendar.toSolar(10, 3, 2026))
        assertEquals(LocalDate(2026, 9, 25), LunarCalendar.toSolar(15, 8, 2026))

        assertEquals("Bính Ngọ", LunarCalendar.canChi(2026))
        assertEquals("Giáp Thìn", LunarCalendar.canChi(2024))
        assertEquals("Ất Tỵ", LunarCalendar.canChi(2025))
    }

    @Test fun year2025HasLeapMonth6AndInvalidDatesReturnNull() {
        val leapFirst = LunarCalendar.toSolar(1, 6, 2025, leap = true)
        assertNotNull(leapFirst, "2025 must have a leap 6th lunar month")
        assertEquals(LunarDate(1, 6, 2025, true), LunarCalendar.fromSolar(leapFirst))
        assertNull(LunarCalendar.toSolar(1, 5, 2025, leap = true), "2025 has no leap 5th month")
        assertNull(LunarCalendar.toSolar(1, 6, 2026, leap = true), "2026 has no leap month")
        val missingDay30 = (1..12).any { m -> LunarCalendar.toSolar(30, m, 2026) == null }
        assertTrue(missingDay30, "2026 must contain at least one 29-day lunar month")
    }

    @Test fun toSolarRegularFallsBackFromDay30ToDay29InShortMonth() {
        val shortMonth = (1..12).first { LunarCalendar.toSolar(30, it, 2027) == null }
        assertEquals(
            LunarCalendar.toSolar(29, shortMonth, 2027),
            LunarCalendar.toSolarRegular(30, shortMonth, 2027),
        )
    }

    @Test fun roundTripFor500SeededRandomDates() {
        val rng = Random(20261216L)
        val startEpoch = LocalDate(1900, 2, 1).toEpochDays()
        val span = (LocalDate(2100, 12, 31).toEpochDays() - startEpoch).toInt()
        repeat(500) {
            val solar = LocalDate.fromEpochDays(startEpoch + rng.nextInt(span))
            val lunar = LunarCalendar.fromSolar(solar)
            val back = LunarCalendar.toSolar(lunar.day, lunar.month, lunar.year, lunar.leap)
            assertEquals(solar, back, "Solar $solar -> $lunar -> $back")
            assertEquals(lunar, LunarCalendar.fromSolar(back!!), "Lunar $lunar roundtrip")
        }
    }
}
