package vn.ngayden.countdown

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class QuickAddTest {
    // Wednesday, 2026-12-16
    private val today = LocalDate.of(2026, 12, 16)

    @Test fun parsesAtLeastFifteenVietnameseAndEnglishSentences() {
        // 1. "thi toán 20/12 8h"
        val e1 = QuickAdd.parse("thi toán 20/12 8h", today)!!
        assertEquals("thi toán", e1.title)
        assertEquals(LocalDate.of(2026, 12, 20), e1.date)
        assertEquals(LocalTime.of(8, 0), e1.time)
        assertFalse(e1.lunar)
        assertEquals("＋ Thêm \"thi toán\" · 20/12 08:00", QuickAdd.suggestionLabel(e1))

        // 2. "sinh nhật mẹ 15/8 âm" (15/8 lunar 2026 already passed on 25/09/2026 -> 2027)
        val e2 = QuickAdd.parse("sinh nhật mẹ 15/8 âm", today)!!
        assertEquals("sinh nhật mẹ", e2.title)
        assertTrue(e2.lunar)
        assertEquals(RepeatUnit.YEARS, e2.repeat)
        assertEquals(Lunar.toSolarRegular(15, 8, 2027), e2.date)
        assertNull(e2.time)

        // 3. "họp thứ 6 tuần sau 14:30" (today is Wed 16/12 -> next week Fri = 25/12)
        val e3 = QuickAdd.parse("họp thứ 6 tuần sau 14:30", today)!!
        assertEquals("họp", e3.title)
        assertEquals(LocalDate.of(2026, 12, 25), e3.date)
        assertEquals(LocalTime.of(14, 30), e3.time)

        // 4. "trip to Da Lat next friday" (next Friday after Wed 16/12 = Fri 18/12)
        val e4 = QuickAdd.parse("trip to Da Lat next friday", today)!!
        assertEquals("trip to Da Lat", e4.title)
        assertEquals(LocalDate.of(2026, 12, 18), e4.date)
        assertNull(e4.time)

        // 5. Explicit year "tốt nghiệp 20/12/2027"
        val e5 = QuickAdd.parse("tốt nghiệp 20/12/2027", today)!!
        assertEquals("tốt nghiệp", e5.title)
        assertEquals(LocalDate.of(2027, 12, 20), e5.date)
        assertNull(e5.time)

        // 6. Dash date + past month rolls to next year "du lịch Đà Nẵng 20-01"
        val e6 = QuickAdd.parse("du lịch Đà Nẵng 20-01", today)!!
        assertEquals("du lịch Đà Nẵng", e6.title)
        assertEquals(LocalDate.of(2027, 1, 20), e6.date)

        // 7. Vietnamese "ngày 20 tháng 12" with "8h30"
        val e7 = QuickAdd.parse("thi tiếng Anh ngày 20 tháng 12 8h30", today)!!
        assertEquals("thi tiếng Anh", e7.title)
        assertEquals(LocalDate.of(2026, 12, 20), e7.date)
        assertEquals(LocalTime.of(8, 30), e7.time)

        // 8. "8 giờ tối" + "mai"
        val e8 = QuickAdd.parse("ăn tối với nhóm mai 8 giờ tối", today)!!
        assertEquals("ăn tối với nhóm", e8.title)
        assertEquals(LocalDate.of(2026, 12, 17), e8.date)
        assertEquals(LocalTime.of(20, 0), e8.time)

        // 9. "ngày mai" + "20:15"
        val e9 = QuickAdd.parse("xem phim ngày mai 20:15", today)!!
        assertEquals("xem phim", e9.title)
        assertEquals(LocalDate.of(2026, 12, 17), e9.date)
        assertEquals(LocalTime.of(20, 15), e9.time)

        // 10. "mốt"
        val e10 = QuickAdd.parse("nộp báo cáo mốt 9h", today)!!
        assertEquals("nộp báo cáo", e10.title)
        assertEquals(LocalDate.of(2026, 12, 18), e10.date)
        assertEquals(LocalTime.of(9, 0), e10.time)

        // 11. English "tomorrow" + "8pm"
        val e11 = QuickAdd.parse("team dinner tomorrow 8pm", today)!!
        assertEquals("team dinner", e11.title)
        assertEquals(LocalDate.of(2026, 12, 17), e11.date)
        assertEquals(LocalTime.of(20, 0), e11.time)

        // 12. English "next monday" + "9:30 am"
        val e12 = QuickAdd.parse("dentist appointment next monday 9:30 am", today)!!
        assertEquals("dentist appointment", e12.title)
        assertEquals(LocalDate.of(2026, 12, 21), e12.date)
        assertEquals(LocalTime.of(9, 30), e12.time)

        // 13. Lunar Tet "Tết 1/1 âm"
        val e13 = QuickAdd.parse("Tết 1/1 âm", today)!!
        assertEquals("Tết", e13.title)
        assertTrue(e13.lunar)
        assertEquals(LocalDate.of(2027, 2, 6), e13.date)

        // 14. Date before title "24/12 đi chơi Noel 19h30"
        val e14 = QuickAdd.parse("24/12 đi chơi Noel 19h30", today)!!
        assertEquals("đi chơi Noel", e14.title)
        assertEquals(LocalDate.of(2026, 12, 24), e14.date)
        assertEquals(LocalTime.of(19, 30), e14.time)

        // 15. English with explicit date + pm "Flight to Hanoi 28/12 6pm"
        val e15 = QuickAdd.parse("Flight to Hanoi 28/12 6pm", today)!!
        assertEquals("Flight to Hanoi", e15.title)
        assertEquals(LocalDate.of(2026, 12, 28), e15.date)
        assertEquals(LocalTime.of(18, 0), e15.time)

        // 16. Non-matching plain text returns null (no false positive on "mai" inside "email")
        assertNull(QuickAdd.parse("check email later", today))
        assertNull(QuickAdd.parse("20/12", today))
    }
}
