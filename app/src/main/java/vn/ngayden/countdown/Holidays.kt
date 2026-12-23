package vn.ngayden.countdown

import kotlinx.datetime.toJavaLocalDate
import vn.ngayden.core.Holidays as CoreHolidays
import java.time.LocalDate

/**
 * Official Vietnamese public holidays excluded in workday counting.
 * Lịch hoán đổi do Chính phủ công bố từng năm, đây là ước tính.
 */
object Holidays {
    fun offDays(year:Int):Set<LocalDate> =
        CoreHolidays.offDays(year).mapTo(LinkedHashSet()) { it.toJavaLocalDate() }
}
