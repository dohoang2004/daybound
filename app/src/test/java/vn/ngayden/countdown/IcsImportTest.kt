package vn.ngayden.countdown

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class IcsImportTest {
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

        val vnZone = ZoneId.of("Asia/Ho_Chi_Minh")
        val events = IcsImport.parse(ics, zone = vnZone)
        assertEquals(3, events.size)

        // 1. Folded line, all-day, escapes, RRULE YEARLY, VALARM ignored
        val e1 = events[0]
        assertEquals("Kỳ thi học kỳ, môn Toán cao cấp; đợt 1", e1.title)
        assertEquals(LocalDate.of(2026, 12, 20), e1.date)
        assertNull(e1.time)
        assertEquals("Mang bút chì\nMang thẻ sinh viên, giấy nháp; đến sớm", e1.notes)
        assertEquals("Phòng A1, Tòa B; Hà Nội", e1.location)
        assertEquals(RepeatUnit.YEARS, e1.repeat)
        assertEquals(1, e1.interval)

        // 2. UTC "Z" converted to local zone (+7 => 01:30Z = 08:30 VN)
        val e2 = events[1]
        assertEquals("Họp trực tuyến UTC", e2.title)
        assertEquals(LocalDate.of(2026, 12, 22), e2.date)
        assertEquals(LocalTime.of(8, 30), e2.time)

        // 3. TZID Asia/Ho_Chi_Minh + RRULE interval 2
        val e3 = events[2]
        assertEquals("Thi nói IELTS", e3.title)
        assertEquals(LocalDate.of(2026, 12, 25), e3.date)
        assertEquals(LocalTime.of(14, 15), e3.time)
        assertEquals("Asia/Ho_Chi_Minh", e3.zoneId)
        assertEquals("IDP, Quận 1", e3.location)
        assertEquals(RepeatUnit.MONTHS, e3.repeat)
        assertEquals(2, e3.interval)
    }

    @Test fun capsAtFiveHundredEventsAndDeduplicatesViaCalendarImport() {
        val sb = StringBuilder("BEGIN:VCALENDAR\r\n")
        for (i in 1..520) {
            val d = LocalDate.of(2026, 1, 1).plusDays(i.toLong())
            val ymd = "%04d%02d%02d".format(d.year, d.monthValue, d.dayOfMonth)
            sb.append("BEGIN:VEVENT\r\nSUMMARY:Event $i\r\nDTSTART;VALUE=DATE:$ymd\r\nEND:VEVENT\r\n")
        }
        sb.append("END:VCALENDAR\r\n")
        val parsed = IcsImport.parse(sb.toString())
        assertEquals(500, parsed.size)

        val existing = listOf(parsed[0].copy(id = 10L))
        val candidates = IcsImport.candidates(parsed.take(3), existing)
        assertEquals(2, candidates.size)
        assertFalse(candidates.any { it.event.title == "Event 1" })
    }
}
