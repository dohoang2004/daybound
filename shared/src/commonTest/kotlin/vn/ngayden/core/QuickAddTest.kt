package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuickAddTest {
    // Wednesday, 2026-12-16
    private val today = LocalDate(2026, 12, 16)

    @Test fun parsesVietnameseAndEnglishSentences() {
        val e1 = QuickAdd.parse("thi toán 20/12 8h", today)!!
        assertEquals("thi toán", e1.title)
        assertEquals(LocalDate(2026, 12, 20), e1.date)
        assertEquals(LocalTime(8, 0), e1.time)
        assertFalse(e1.lunar)

        val e2 = QuickAdd.parse("sinh nhật mẹ 15/8 âm", today)!!
        assertEquals("sinh nhật mẹ", e2.title)
        assertTrue(e2.lunar)
        assertEquals(LunarCalendar.toSolarRegular(15, 8, 2027), e2.date)
        assertNull(e2.time)

        val e3 = QuickAdd.parse("họp thứ 6 tuần sau 14:30", today)!!
        assertEquals("họp", e3.title)
        assertEquals(LocalDate(2026, 12, 25), e3.date)
        assertEquals(LocalTime(14, 30), e3.time)

        val e4 = QuickAdd.parse("trip to Da Lat next friday", today)!!
        assertEquals("trip to Da Lat", e4.title)
        assertEquals(LocalDate(2026, 12, 18), e4.date)
        assertNull(e4.time)

        val e5 = QuickAdd.parse("tốt nghiệp 20/12/2027", today)!!
        assertEquals("tốt nghiệp", e5.title)
        assertEquals(LocalDate(2027, 12, 20), e5.date)
        assertNull(e5.time)

        val e6 = QuickAdd.parse("du lịch Đà Nẵng 20-01", today)!!
        assertEquals("du lịch Đà Nẵng", e6.title)
        assertEquals(LocalDate(2027, 1, 20), e6.date)

        val e7 = QuickAdd.parse("thi tiếng Anh ngày 20 tháng 12 8h30", today)!!
        assertEquals("thi tiếng Anh", e7.title)
        assertEquals(LocalDate(2026, 12, 20), e7.date)
        assertEquals(LocalTime(8, 30), e7.time)

        val e8 = QuickAdd.parse("ăn tối với nhóm mai 8 giờ tối", today)!!
        assertEquals("ăn tối với nhóm", e8.title)
        assertEquals(LocalDate(2026, 12, 17), e8.date)
        assertEquals(LocalTime(20, 0), e8.time)

        val e9 = QuickAdd.parse("xem phim ngày mai 20:15", today)!!
        assertEquals("xem phim", e9.title)
        assertEquals(LocalDate(2026, 12, 17), e9.date)
        assertEquals(LocalTime(20, 15), e9.time)

        val e10 = QuickAdd.parse("nộp báo cáo mốt 9h", today)!!
        assertEquals("nộp báo cáo", e10.title)
        assertEquals(LocalDate(2026, 12, 18), e10.date)
        assertEquals(LocalTime(9, 0), e10.time)

        val e11 = QuickAdd.parse("team dinner tomorrow 8pm", today)!!
        assertEquals("team dinner", e11.title)
        assertEquals(LocalDate(2026, 12, 17), e11.date)
        assertEquals(LocalTime(20, 0), e11.time)

        val e12 = QuickAdd.parse("dentist appointment next monday 9:30 am", today)!!
        assertEquals("dentist appointment", e12.title)
        assertEquals(LocalDate(2026, 12, 21), e12.date)
        assertEquals(LocalTime(9, 30), e12.time)

        val e13 = QuickAdd.parse("Tết 1/1 âm", today)!!
        assertEquals("Tết", e13.title)
        assertTrue(e13.lunar)
        assertEquals(LocalDate(2027, 2, 6), e13.date)

        val e14 = QuickAdd.parse("24/12 đi chơi Noel 19h30", today)!!
        assertEquals("đi chơi Noel", e14.title)
        assertEquals(LocalDate(2026, 12, 24), e14.date)
        assertEquals(LocalTime(19, 30), e14.time)

        val e15 = QuickAdd.parse("Flight to Hanoi 28/12 6pm", today)!!
        assertEquals("Flight to Hanoi", e15.title)
        assertEquals(LocalDate(2026, 12, 28), e15.date)
        assertEquals(LocalTime(18, 0), e15.time)

        assertNull(QuickAdd.parse("check email later", today))
        assertNull(QuickAdd.parse("20/12", today))
    }

    @Test fun aTimeIsEnoughWhenTheClockIsKnown() {
        val today = LocalDate(2026, 12, 23)
        for ((line, title, time) in listOf(
            Triple("gọi khách 7h", "gọi khách", LocalTime(7, 0)), Triple("họp 19:00", "họp", LocalTime(19, 0)), Triple("19h30 ăn tối với Lan", "ăn tối với Lan", LocalTime(19, 30)),
            Triple("họp lúc 7 giờ tối", "họp", LocalTime(19, 0)), Triple("call the client 6pm", "call the client", LocalTime(18, 0)),
            // Said for the afternoon, unless written like a clock or with "sáng".
            Triple("họp 3h", "họp", LocalTime(15, 0)), Triple("ra sân bay 3h sáng", "ra sân bay", LocalTime(3, 0)), Triple("ra sân bay 03:00", "ra sân bay", LocalTime(3, 0)),
        )) assertEquals(title to time, QuickAdd.timed(line), line)
        assertNull(QuickAdd.timed("mua 3 quyển vở"));assertNull(QuickAdd.timed("19:00"));assertNull(QuickAdd.timed("họp 25:00"))
        val noon = LocalTime(12, 0)
        assertEquals(today, QuickAdd.parse("họp 19:00", today, noon)!!.date)
        assertEquals(LocalDate(2026, 12, 24), QuickAdd.parse("gọi khách 7h", today, noon)!!.date)
        assertNull(QuickAdd.parse("họp 19:00", today), "Without a clock a day is still needed")
        assertNull(QuickAdd.parse("mua vở", today, noon))
    }
}
