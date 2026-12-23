package vn.ngayden.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IcsParserTest {
    @Test fun parsesFoldedLinesAllDayUtcTzidRruleAndEscapes() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:-//School//Exam Schedule//VN
            BEGIN:VEVENT
            SUMMARY:Kỳ thi học kỳ\, môn
              Toán cao cấp\; đợt 1
            DTSTART;VALUE=DATE:20261220
            DESCRIPTION:Mang bút chì\nMang thẻ sinh viên\, giấy nháp\; đến sớm
            LOCATION:Phòng A1\, Tòa B\; Hà Nội
            RRULE:FREQ=YEARLY;INTERVAL=1
            BEGIN:VALARM
            ACTION:DISPLAY
            DESCRIPTION:Should not overwrite event description
            END:VALARM
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:Họp trực tuyến UTC
            DTSTART:20261222T013000Z
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:Thi nói IELTS
            DTSTART;TZID=Asia/Ho_Chi_Minh:20261225T141500
            LOCATION:IDP\, Quận 1
            RRULE:FREQ=MONTHLY;INTERVAL=2
            END:VEVENT
            END:VCALENDAR
        """.trimIndent().replace("\n", "\r\n")

        val vnZone = resolveTimeZone("Asia/Ho_Chi_Minh")!!
        val events = IcsParser.parse(ics, zone = vnZone)
        assertEquals(3, events.size)

        val e1 = events[0]
        assertEquals("Kỳ thi học kỳ, môn Toán cao cấp; đợt 1", e1.title)
        assertEquals(LocalDate(2026, 12, 20), e1.date)
        assertNull(e1.time)
        assertEquals("Mang bút chì\nMang thẻ sinh viên, giấy nháp; đến sớm", e1.notes)
        assertEquals("Phòng A1, Tòa B; Hà Nội", e1.location)
        assertEquals(RepeatUnit.YEARS, e1.repeat)
        assertEquals(1, e1.interval)

        val e2 = events[1]
        assertEquals("Họp trực tuyến UTC", e2.title)
        assertEquals(LocalDate(2026, 12, 22), e2.date)
        assertEquals(LocalTime(8, 30), e2.time)

        val e3 = events[2]
        assertEquals("Thi nói IELTS", e3.title)
        assertEquals(LocalDate(2026, 12, 25), e3.date)
        assertEquals(LocalTime(14, 15), e3.time)
        assertEquals("Asia/Ho_Chi_Minh", e3.zoneId)
        assertEquals("IDP, Quận 1", e3.location)
        assertEquals(RepeatUnit.MONTHS, e3.repeat)
        assertEquals(2, e3.interval)
    }

    @Test fun capsAtFiveHundredEvents() {
        val sb = StringBuilder("BEGIN:VCALENDAR\r\n")
        for (i in 1..520) {
            val d = LocalDate(2026, 1, 1).plus(i, DateTimeUnit.DAY)
            val ymd = d.year.toString().padStart(4, '0') +
                d.month.number.toString().padStart(2, '0') +
                d.day.toString().padStart(2, '0')
            sb.append("BEGIN:VEVENT\r\nSUMMARY:Event $i\r\nDTSTART;VALUE=DATE:$ymd\r\nEND:VEVENT\r\n")
        }
        sb.append("END:VCALENDAR\r\n")
        val parsed = IcsParser.parse(sb.toString(), zone = TimeZone.UTC)
        assertEquals(500, parsed.size)
    }
}
