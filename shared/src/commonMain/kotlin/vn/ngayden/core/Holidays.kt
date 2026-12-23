package vn.ngayden.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.concurrent.Volatile

/**
 * Official Vietnamese public holidays excluded in workday counting.
 * Lịch hoán đổi do Chính phủ công bố từng năm, đây là ước tính.
 */
object Holidays {
    @Volatile
    private var cache: Map<Int, Set<LocalDate>> = emptyMap()

    fun offDays(year: Int): Set<LocalDate> {
        cache[year]?.let { return it }
        val computed = buildSet {
            add(LocalDate(year, 1, 1))
            LunarCalendar.toSolar(1, 1, year)?.let { tet1 ->
                // Ngày cuối năm âm cũ (Giao thừa) và mùng 1 đến mùng 4 Tết.
                add(tet1.minus(1, DateTimeUnit.DAY))
                add(tet1)
                add(tet1.plus(1, DateTimeUnit.DAY))
                add(tet1.plus(2, DateTimeUnit.DAY))
                add(tet1.plus(3, DateTimeUnit.DAY))
            }
            LunarCalendar.toSolarRegular(10, 3, year)?.let { add(it) }
            add(LocalDate(year, 4, 30))
            add(LocalDate(year, 5, 1))
            add(LocalDate(year, 9, 1))
            add(LocalDate(year, 9, 2))
            if (year >= 2026) add(LocalDate(year, 11, 24))
        }
        cache = cache + (year to computed)
        return computed
    }
}
