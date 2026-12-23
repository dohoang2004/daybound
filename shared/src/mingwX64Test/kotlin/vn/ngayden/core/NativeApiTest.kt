@file:OptIn(ExperimentalForeignApi::class)

package vn.ngayden.core

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKStringFromUtf8
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NativeApiTest {
    @Test fun versionSolarLunarAndDaysBetween() {
        assertEquals(1, dbVersion())
        assertEquals(20270101, dbSolarToLunar(2027, 2, 6))
        // 2025 has leap lunar month 6: 1/6/2025 nhuận -> solar 2025-07-25
        val leapSolar = LunarCalendar.toSolar(1, 6, 2025, leap = true)!!
        assertEquals(120250601, dbSolarToLunar(leapSolar.year, leapSolar.month.ordinal + 1, leapSolar.day))
        assertEquals(-1, dbSolarToLunar(2026, 2, 30))

        assertEquals(52, dbDaysBetween(2026, 12, 16, 2027, 2, 6))
        assertEquals(-52, dbDaysBetween(2027, 2, 6, 2026, 12, 16))
        assertEquals(Int.MIN_VALUE, dbDaysBetween(2026, 2, 30, 2027, 2, 6))
    }

    @Test fun quickAddAndBufferBoundaryChecks() = memScoped {
        val out = allocArray<ByteVar>(256)
        val n1 = dbQuickAdd("sinh nhat 3/1".cstr.ptr, 2026, 12, 16, out, 256)
        assertTrue(n1 > 0)
        assertEquals("sinh nhat|2027-01-03|", out.toKStringFromUtf8())

        val n2 = dbQuickAdd("Họp tổ 20/12 14:30".cstr.ptr, 2026, 12, 16, out, 256)
        assertTrue(n2 > 0)
        assertEquals("Họp tổ|2026-12-20|14:30", out.toKStringFromUtf8())

        // Trust boundary checks: null pointers, tiny buffers, unparseable input, invalid date
        assertEquals(-1, dbQuickAdd(null, 2026, 12, 16, out, 256))
        assertEquals(-1, dbQuickAdd("sinh nhat 3/1".cstr.ptr, 2026, 12, 16, null, 256))
        assertEquals(-1, dbQuickAdd("sinh nhat 3/1".cstr.ptr, 2026, 12, 16, out, 0))
        assertEquals(-1, dbQuickAdd("sinh nhat 3/1".cstr.ptr, 2026, 12, 16, out, -5))
        assertEquals(-1, dbQuickAdd("sinh nhat 3/1".cstr.ptr, 2026, 12, 16, out, 5))
        assertEquals(-1, dbQuickAdd("khong co ngay".cstr.ptr, 2026, 12, 16, out, 256))
        assertEquals(-1, dbQuickAdd("sinh nhat 3/1".cstr.ptr, 2026, 2, 30, out, 256))
    }

    @Test fun vnHolidaysAndBufferBoundaryChecks() = memScoped {
        val out = allocArray<ByteVar>(512)
        val len = dbVnHolidays(2026, out, 512)
        assertTrue(len > 0)
        val list = out.toKStringFromUtf8().split(";")
        assertTrue("2026-01-01" in list)
        assertTrue("2026-02-17" in list)
        assertTrue("2026-11-24" in list)

        assertEquals(-1, dbVnHolidays(2026, null, 512))
        assertEquals(-1, dbVnHolidays(2026, out, 0))
        assertEquals(-1, dbVnHolidays(2026, out, 10))
        assertEquals(-1, dbVnHolidays(1800, out, 512))
    }
}
