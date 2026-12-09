package vn.ngayden.countdown

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CountdownTest {
    private fun clock(instant: String, zone: String = "Asia/Ho_Chi_Minh") = Clock.fixed(Instant.parse(instant), ZoneId.of(zone))

    @Test fun countsCalendarDaysFromVietnam() {
        val c = clock("2026-12-07T06:00:00Z")
        assertEquals(3, Countdown.daysUntil(LocalDate.parse("2026-12-10"), c))
        assertEquals(0, Countdown.daysUntil(LocalDate.parse("2026-12-07"), c))
        assertEquals(-1, Countdown.daysUntil(LocalDate.parse("2026-12-06"), c))
    }
    @Test fun changesAtLocalMidnight() {
        val target = LocalDate.parse("2026-12-08")
        assertEquals(1, Countdown.daysUntil(target, clock("2026-12-07T16:59:59Z")))
        assertEquals(0, Countdown.daysUntil(target, clock("2026-12-07T17:00:00Z")))
    }
    @Test fun leapDayAndNewYear() {
        assertEquals(2, Countdown.daysUntil(LocalDate.parse("2028-03-01"), clock("2028-02-28T05:00:00Z")))
        assertEquals(1, Countdown.daysUntil(LocalDate.parse("2027-01-01"), clock("2026-12-31T05:00:00Z")))
    }
    @Test fun daylightSavingIsOneCalendarDayEvenWhenOnly23Hours() {
        val c = clock("2026-03-08T05:00:00Z", "America/New_York")
        assertEquals(1, Countdown.daysUntil(LocalDate.parse("2026-03-09"), c))
        assertEquals(Instant.parse("2026-03-09T04:00:00Z").toEpochMilli(), Countdown.nextMidnight(c))
    }
    @Test fun timezoneChangesTheLocalDate() {
        val instant = "2026-12-07T17:30:00Z"
        val target = LocalDate.parse("2026-12-08")
        assertEquals(0, Countdown.daysUntil(target, clock(instant)))
        assertEquals(1, Countdown.daysUntil(target, clock(instant, "UTC")))
    }
    @Test fun midnightSchedulesNextDayWithoutFixed24HourAssumption() {
        assertEquals(Instant.parse("2026-12-07T17:00:00Z").toEpochMilli(), Countdown.nextMidnight(clock("2026-12-07T06:00:00Z")))
        assertEquals(Instant.parse("2026-12-08T17:00:00Z").toEpochMilli(), Countdown.nextMidnight(clock("2026-12-07T17:00:00Z")))
    }
    @Test fun sortsUpcomingBeforePastAndPreservesStableTieOrder() {
        val c = clock("2026-12-07T06:00:00Z")
        val dates = listOf(Event(3,"Xa",LocalDate.parse("2026-12-20")),Event(1,"Qua",LocalDate.parse("2026-12-06")),Event(2,"Nay",LocalDate.parse("2026-12-07")))
        assertEquals(listOf(2L,3L,1L), Countdown.sorted(dates,c).map { it.id })
    }
    @Test fun displaysTodayAndPastUnambiguously() {
        assertEquals("Hôm nay",Countdown.number(0))
        assertEquals("ngày nữa",Countdown.caption(3))
        assertEquals("3",Countdown.number(-3))
        assertEquals("ngày đã qua",Countdown.caption(-3))
    }
}
