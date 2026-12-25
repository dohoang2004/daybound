@file:OptIn(ExperimentalTime::class)

package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime

/** BL-38: Da Lat, 1 to 5 January. */
class SeveralDaysTest {
    private val vn = resolveTimeZone("Asia/Ho_Chi_Minh")!!
    private val trip = CoreEvent(1L, LocalDate(2027, 1, 1), lasts = 4, startDate = LocalDate(2026, 12, 22))
    private fun at(day: String, time: String = "10:00") = LocalDateTime.parse("${day}T$time").toInstant(vn)
    private fun counted(e: CoreEvent, day: String, time: String = "10:00") = CountdownCore.countedDays(e, at(day, time), vn)
    private fun part(e: CoreEvent, day: String) = CountdownCore.components(e, at(day), vn).singleOrNull()?.let { it.value to it.unit }

    @Test fun countsToTheFirstDayThenToTheLastThenOnward() {
        assertEquals(7L, counted(trip, "2026-12-25"))
        assertEquals(0L, counted(trip, "2027-01-01")); assertFalse(CountdownCore.leg(trip, at("2027-01-01"), vn).under, "The first day is the one people waited for")
        assertEquals(listOf(3L, 2L, 1L, 0L), listOf(2, 3, 4, 5).map { counted(trip, "2027-01-0$it") })
        assertTrue((2..5).all { !CountdownCore.occurrence(trip, at("2027-01-0$it"), vn).past }, "Not over before its last day is")
        assertEquals(-1L, counted(trip, "2027-01-06")); assertTrue(CountdownCore.occurrence(trip, at("2027-01-06"), vn).past)
        assertEquals(1L to CountUnit.DAYS, part(trip, "2027-01-04"), "Days, not the hours to midnight")
    }
    @Test fun withATimeItBeginsAtThatTime() {
        val timed = trip.copy(time = LocalTime(8, 0))
        assertEquals(0L, counted(timed, "2027-01-01", "07:59")); assertEquals(4L, counted(timed, "2027-01-01", "08:00"))
        assertEquals(4L to CountUnit.DAYS, part(timed, "2027-01-01")); assertEquals(0L, counted(timed, "2027-01-05"))
    }
    @Test fun comesBackEveryYearAlsoAcrossNewYear() {
        val yearly = CoreEvent(1L, LocalDate(2026, 12, 30), repeat = RepeatUnit.YEARS, lasts = 4)
        assertEquals(LocalDate(2027, 1, 3), CountdownCore.occurrence(yearly, at("2027-01-01"), vn).date)
        assertEquals(LocalDate(2027, 12, 30), CountdownCore.occurrence(yearly, at("2027-01-04"), vn).date)
        assertEquals(LocalDate(2028, 1, 3), CountdownCore.occurrence(yearly, at("2028-01-02"), vn).date)
        val tet = CoreEvent(1L, LocalDate(2026, 2, 17), repeat = RepeatUnit.YEARS, lunar = true, lasts = 6)
        assertEquals(LocalDate(2027, 2, 6), CountdownCore.occurrence(tet, at("2027-02-05"), vn).date); assertEquals(LocalDate(2027, 2, 12), CountdownCore.occurrence(tet, at("2027-02-08"), vn).date)
    }
    @Test fun progressRunsAgainWhileItIsOn() {
        assertEquals(.5f, CountdownCore.progress(trip, at("2027-01-03", "00:00"), vn), .01f); assertEquals(1f, CountdownCore.progress(trip, at("2027-01-05"), vn)); assertEquals(1f, CountdownCore.progress(trip, at("2027-02-05"), vn))
    }
    @Test fun aDayStaysADay() {
        val day = trip.copy(lasts = 0)
        assertEquals(-1L, counted(day, "2027-01-02")); assertTrue(CountdownCore.leg(day, at("2027-01-02"), vn) === day)
        assertEquals(0L, counted(trip.copy(repeat = RepeatUnit.HOURS, time = LocalTime(8, 0)), "2027-01-02"))
    }
    @Test fun hiddenOnlyAfterTheLastDay() {
        val gone = trip.copy(after = AfterPolicy.HIDE)
        assertTrue(CountdownCore.visible(gone, at("2027-01-05"), vn)); assertFalse(CountdownCore.visible(gone, at("2027-01-06"), vn))
    }

    @Test fun theCalendarKeepsTheLastDay() {
        fun back(e: CoreEvent) = CalendarSyncCore.toRow(SyncEventData(e, "Đà Lạt"), LocalDate(2026, 12, 25), vn).let { it to CalendarSyncCore.fromRow(it, null, vn) }
        for (time in listOf(null, LocalTime(8, 0), LocalTime(23, 30))) for (lasts in listOf(0, 1, 4)) {
            val (row, pulled) = back(trip.copy(time = time, lasts = lasts))
            assertEquals(lasts, pulled.lasts, "$time $lasts"); assertEquals(LocalDate(2027, 1, 1), pulled.date); assertTrue(row.dtEnd > row.dtStart)
        }
        assertEquals(24.hours.inWholeMilliseconds * 5, back(trip).first.let { it.dtEnd - it.dtStart })
        fun lasts(from: String, to: String) = CalendarSyncCore.lasts(LocalDateTime.parse(from).toInstant(vn), LocalDateTime.parse(to).toInstant(vn), vn)
        assertEquals(0, lasts("2027-01-01T20:00", "2027-01-02T01:00"), "A party after midnight is one evening")
        assertEquals(2, lasts("2027-01-01T18:00", "2027-01-03T09:00")); assertEquals(1, lasts("2027-01-01T08:00", "2027-01-03T00:00"))
    }
    @Test fun icsFilesSayHowLongInTwoWays() {
        fun lasts(vararg lines: String) = IcsParser.parse("BEGIN:VEVENT\nSUMMARY:A\n${lines.joinToString("\n")}\nEND:VEVENT", vn).single().lasts
        assertEquals(4, lasts("DTSTART;VALUE=DATE:20270101", "DTEND;VALUE=DATE:20270106")); assertEquals(0, lasts("DTSTART;VALUE=DATE:20270101", "DTEND;VALUE=DATE:20270102"))
        assertEquals(4, lasts("DTSTART;VALUE=DATE:20270101", "DURATION:P5D")); assertEquals(0, lasts("DTSTART;VALUE=DATE:20270101")); assertEquals(0, lasts("DTSTART:20270101T080000", "DTEND:20270101T100000"))
        assertEquals(2, lasts("DTSTART:20270101T080000", "DTEND:20270103T100000")); assertEquals(0, lasts("DTSTART;VALUE=DATE:20270105", "DTEND;VALUE=DATE:20270101"), "Nonsense is one day")
        assertEquals(listOf(432_000L, 5_400L, 129_600L, 1_209_600L), listOf("P5D", "PT90M", "P1DT12H", "P2W").map { IcsParser.parseDuration(it) }); assertNull(IcsParser.parseDuration("P")); assertNull(IcsParser.parseDuration("x"))
    }
    @Test fun writtenAsPeopleWriteIt() {
        val today = LocalDate(2026, 12, 25)
        fun read(text: String) = QuickAdd.parse(text, today)?.let { Triple(it.title, it.date, it.lasts) }
        val expected = Triple("Đà Lạt", LocalDate(2027, 1, 1), 4)
        for (text in listOf("Đà Lạt 1/1 - 5/1", "Đà Lạt 1/1-5/1", "Đà Lạt từ 1/1 đến 5/1", "Đà Lạt từ ngày 1/1/2027 tới ngày 5/1/2027", "Đà Lạt 1-5/1", "từ 1 đến 5/1 Đà Lạt", "Đà Lạt from 1/1 to 5/1")) assertEquals(expected, read(text), text)
        assertEquals(Triple("Về quê", LocalDate(2026, 12, 30), 4), read("Về quê 30/12 - 3/1"), "Across New Year")
        assertEquals(Triple("Trại hè", LocalDate(2026, 12, 23), 3), read("Trại hè 23-26/12"), "It has begun already")
        assertEquals(Triple("Thi lần 2", LocalDate(2027, 1, 15), 0), read("Thi lần 2 - 15/1"), "The second try is no date"); assertEquals(0, read("Họp 5/1")!!.third)
        assertEquals(LocalTime(8, 0), QuickAdd.parse("Đà Lạt 1/1 - 5/1 8h", today)!!.time)
    }
}
