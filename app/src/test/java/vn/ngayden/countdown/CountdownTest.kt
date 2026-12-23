package vn.ngayden.countdown

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CountdownTest {
    private fun clock(instant: String, zone: String = "Asia/Ho_Chi_Minh") = Clock.fixed(Instant.parse(instant), ZoneId.of(zone))

    @Test fun posterPicksOneUnitAcrossMidnightAndNeverShowsZeroHours() {
        val now=clock("2026-12-21T16:45:00Z")
        fun timed(seconds:Long):Event {
            val target=now.instant().plusSeconds(seconds).atZone(now.zone)
            return Event(1,"A",target.toLocalDate(),time=target.toLocalTime())
        }
        for(seconds in listOf(30L,60L,420L,2100L,3599L)) {
            val part=requireNotNull(posterTimeLeft(timed(seconds),now))
            assertEquals(CountUnit.MINUTES,part.unit)
            assertEquals((seconds/60).coerceAtLeast(1).toString(),part.text)
        }
        assertEquals(CountUnit.HOURS,posterTimeLeft(timed(3600),now)?.unit)
        assertNull(posterTimeLeft(timed(-60),now))
        assertNull(posterTimeLeft(timed(120).copy(time=null),now))
        assertEquals(CountUnit.HOURS,posterTimeLeft(timed(-3600).copy(repeat=RepeatUnit.DAYS),now)?.unit)
    }

    @Test fun weeksOnlyShortWaitShowsDaysAndHeroSpeaksDays() {
        val c = clock("2026-12-07T06:00:00Z")
        val e = Event(1, "Thi", LocalDate.parse("2026-12-13"), display = DisplayMode.CUSTOM, units = setOf(CountUnit.WEEKS))
        val parts = Countdown.components(e, c)
        assertEquals(1, parts.size); assertEquals(CountUnit.DAYS, parts[0].unit); assertEquals(6L, parts[0].value)
        val twoWeeks = e.copy(date = LocalDate.parse("2026-12-21"))
        assertEquals(CountUnit.WEEKS, Countdown.components(twoWeeks, c)[0].unit)
        val auto = Event(2, "Xa", LocalDate.parse("2027-12-07"))
        assertTrue(Countdown.describeDays(auto, c).contains("365"))
    }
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
    @Test fun shortDateFormatsWeekdayTimeAndRepeat() {
        val c = clock("2026-12-15T06:00:00Z")
        assertEquals("T3 15/12", Countdown.shortDate(LocalDate.of(2026, 12, 15)))
        assertEquals("Thứ Ba 15/12", Countdown.todayHeaderDate(LocalDate.of(2026, 12, 15)))
        assertEquals("CN 20/12", Countdown.shortDate(LocalDate.of(2026, 12, 20)))
        assertEquals("T5 24/12", Countdown.shortDate(LocalDate.of(2026, 12, 24)))
        assertEquals("CN 20/12/2026", Countdown.shortDateWithYear(LocalDate.of(2026, 12, 20)))
        val withTime = Event(1, "Lương", LocalDate.of(2026, 12, 25), time = java.time.LocalTime.of(9, 0))
        assertEquals("T6 25/12 · 09:00", Countdown.shortDate(withTime, c))
        val monthly = Event(2, "Thẻ", LocalDate.of(2026, 12, 20), repeat = RepeatUnit.MONTHS)
        assertEquals("CN 20/12 · mỗi tháng", Countdown.shortDate(monthly, c))
        val biweekly = Event(3, "Họp", LocalDate.of(2026, 12, 24), repeat = RepeatUnit.WEEKS, interval = 2)
        assertEquals("T5 24/12 · mỗi 2 tuần", Countdown.shortDate(biweekly, c))
    }
    @Test fun dotCycleHandlesMonthlyNonRepeatingOverSixtyAndPast() {
        val c = clock("2026-12-15T06:00:00Z")
        // Monthly repeating: Nov 20 -> Dec 20 = 30 days, 25 passed, 5 remaining.
        val monthly = Event(1, "Hạn thẻ", LocalDate.of(2026, 12, 20), repeat = RepeatUnit.MONTHS)
        assertEquals(30 to 25, Countdown.dotCycle(monthly, c))
        // Past-anchor monthly event: still measures between previous and next occurrence.
        val recurringOld = Event(2, "Hạn thẻ cũ", LocalDate.of(2026, 10, 20), repeat = RepeatUnit.MONTHS)
        assertEquals(30 to 25, Countdown.dotCycle(recurringOld, c))
        // Non-repeating: startDate Dec 1 -> target Dec 21 = 20 days, 14 passed.
        val oneOff = Event(3, "Đi chơi", LocalDate.of(2026, 12, 21), startDate = LocalDate.of(2026, 12, 1))
        assertEquals(20 to 14, Countdown.dotCycle(oneOff, c))
        // Over 60 days: capped at 60 dots.
        val longEarly = Event(4, "Chuyến xa", LocalDate.of(2027, 2, 23), startDate = LocalDate.of(2026, 11, 15)) // 100 days, 30 passed
        assertEquals(60 to 18, Countdown.dotCycle(longEarly, c))
        val longNear = Event(5, "Sắp tới", LocalDate.of(2026, 12, 20), startDate = LocalDate.of(2026, 9, 1)) // 110 days, 5 left
        assertEquals(60 to 55, Countdown.dotCycle(longNear, c))
        // Past event: all dots passed.
        val past = Event(6, "Đã xong", LocalDate.of(2026, 12, 10), startDate = LocalDate.of(2026, 12, 1))
        assertEquals(9 to 9, Countdown.dotCycle(past, c))
        val pastLong = Event(7, "Đã xong lâu", LocalDate.of(2026, 12, 10), startDate = LocalDate.of(2026, 8, 1))
        assertEquals(60 to 60, Countdown.dotCycle(pastLong, c))
    }
}
