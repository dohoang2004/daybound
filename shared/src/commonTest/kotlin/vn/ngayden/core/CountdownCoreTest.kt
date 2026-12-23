@file:OptIn(ExperimentalTime::class)

package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class CountdownCoreTest {
    private val vn = resolveTimeZone("Asia/Ho_Chi_Minh")!!
    private val ny = TimeZone.of("America/New_York")

    private fun at(date: String, time: String = "10:00:00", zone: TimeZone = vn): Pair<Instant, TimeZone> =
        LocalDateTime.parse("${date}T$time").toInstant(zone) to zone

    private fun assertFloatEquals(expected: Float, actual: Float, delta: Float) {
        assertTrue(abs(expected - actual) <= delta, "Expected $expected +- $delta, got $actual")
    }

    @Test fun countsCalendarDaysFromVietnam() {
        val now = Instant.parse("2026-12-07T06:00:00Z")
        assertEquals(3L, CountdownCore.daysUntil(LocalDate(2026, 12, 10), now, vn))
        assertEquals(0L, CountdownCore.daysUntil(LocalDate(2026, 12, 7), now, vn))
        assertEquals(-1L, CountdownCore.daysUntil(LocalDate(2026, 12, 6), now, vn))
    }

    @Test fun changesAtLocalMidnight() {
        val target = LocalDate(2026, 12, 8)
        assertEquals(1L, CountdownCore.daysUntil(target, Instant.parse("2026-12-07T16:59:59Z"), vn))
        assertEquals(0L, CountdownCore.daysUntil(target, Instant.parse("2026-12-07T17:00:00Z"), vn))
    }

    @Test fun leapDayAndNewYear() {
        assertEquals(2L, CountdownCore.daysUntil(LocalDate(2028, 3, 1), Instant.parse("2028-02-28T05:00:00Z"), vn))
        assertEquals(1L, CountdownCore.daysUntil(LocalDate(2027, 1, 1), Instant.parse("2026-12-31T05:00:00Z"), vn))
    }

    @Test fun daylightSavingIsOneCalendarDayEvenWhenOnly23Hours() {
        val now = Instant.parse("2026-03-08T05:00:00Z")
        assertEquals(1L, CountdownCore.daysUntil(LocalDate(2026, 3, 9), now, ny))
        assertEquals(Instant.parse("2026-03-09T04:00:00Z").toEpochMilliseconds(), CountdownCore.nextMidnight(now, ny))
    }

    @Test fun timezoneChangesTheLocalDate() {
        val instant = Instant.parse("2026-12-07T17:30:00Z")
        val target = LocalDate(2026, 12, 8)
        assertEquals(0L, CountdownCore.daysUntil(target, instant, vn))
        assertEquals(1L, CountdownCore.daysUntil(target, instant, TimeZone.UTC))
    }

    @Test fun midnightSchedulesNextDayWithoutFixed24HourAssumption() {
        assertEquals(
            Instant.parse("2026-12-07T17:00:00Z").toEpochMilliseconds(),
            CountdownCore.nextMidnight(Instant.parse("2026-12-07T06:00:00Z"), vn)
        )
        assertEquals(
            Instant.parse("2026-12-08T17:00:00Z").toEpochMilliseconds(),
            CountdownCore.nextMidnight(Instant.parse("2026-12-07T17:00:00Z"), vn)
        )
    }

    @Test fun weeksOnlyShortWaitShowsDays() {
        val now = Instant.parse("2026-12-07T06:00:00Z")
        val e = CoreEvent(1, LocalDate(2026, 12, 13), display = DisplayMode.CUSTOM, units = setOf(CountUnit.WEEKS))
        val parts = CountdownCore.components(e, now, vn)
        assertEquals(1, parts.size)
        assertEquals(CountUnit.DAYS, parts[0].unit)
        assertEquals(6L, parts[0].value)

        val twoWeeks = e.copy(date = LocalDate(2026, 12, 21))
        assertEquals(CountUnit.WEEKS, CountdownCore.components(twoWeeks, now, vn)[0].unit)
    }

    @Test fun monthlyRepeatPreserves31stAfterShortMonth() {
        val e = CoreEvent(1, LocalDate(2027, 1, 31), repeat = RepeatUnit.MONTHS)
        val (feb, z1) = at("2027-02-01")
        assertEquals(LocalDate(2027, 2, 28), CountdownCore.occurrence(e, feb, z1).date)
        val (mar, z2) = at("2027-03-01")
        assertEquals(LocalDate(2027, 3, 31), CountdownCore.occurrence(e, mar, z2).date)
    }

    @Test fun leapDayReturnsTo29thOnLeapYear() {
        val e = CoreEvent(1, LocalDate(2028, 2, 29), repeat = RepeatUnit.YEARS)
        val (y29, z1) = at("2029-02-01")
        assertEquals(LocalDate(2029, 2, 28), CountdownCore.occurrence(e, y29, z1).date)
        val (y32, z2) = at("2032-02-01")
        assertEquals(LocalDate(2032, 2, 29), CountdownCore.occurrence(e, y32, z2).date)
    }

    @Test fun lunarYearlyRepeatAdvancesToNextLunarYear() {
        val tet = CoreEvent(1, LocalDate(2026, 2, 17), repeat = RepeatUnit.YEARS, lunar = true)
        val (now, z) = at("2026-02-18")
        assertEquals(LocalDate(2027, 2, 6), CountdownCore.occurrence(tet, now, z).date)
    }

    @Test fun customWeekIntervalStaysAnchored() {
        val e = CoreEvent(1, LocalDate(2026, 12, 1), repeat = RepeatUnit.WEEKS, interval = 2)
        val (now, z) = at("2026-12-08")
        assertEquals(LocalDate(2026, 12, 15), CountdownCore.occurrence(e, now, z).date)
    }

    @Test fun hourlyRecurrenceUsesEventTime() {
        val e = CoreEvent(1, LocalDate(2026, 12, 7), time = LocalTime(8, 30), repeat = RepeatUnit.HOURS, interval = 3)
        val (now, z) = at("2026-12-07")
        val occ = CountdownCore.occurrence(e, now, z)
        assertEquals(LocalTime(11, 30), occ.instant.toLocalDateTime(vn).time)
    }

    @Test fun repeatOnTodayRemainsTodayForAllDay() {
        val e = CoreEvent(1, LocalDate(2026, 12, 1), repeat = RepeatUnit.DAYS)
        val (now, z) = at("2026-12-07", "23:59:59")
        assertEquals(LocalDate(2026, 12, 7), CountdownCore.occurrence(e, now, z).date)
    }

    @Test fun extraDatesChooseNextThenMostRecentPast() {
        val e = CoreEvent(
            1,
            LocalDate(2026, 12, 1),
            extraDates = listOf(LocalDate(2026, 12, 10), LocalDate(2026, 12, 20))
        )
        val (d7, z1) = at("2026-12-07")
        assertEquals(LocalDate(2026, 12, 10), CountdownCore.occurrence(e, d7, z1).date)
        val (d21, z2) = at("2026-12-21")
        assertEquals(LocalDate(2026, 12, 20), CountdownCore.occurrence(e, d21, z2).date)
    }

    @Test fun additionalDateCanPrecedeNextRecurringDate() {
        val e = CoreEvent(
            1,
            LocalDate(2026, 12, 1),
            repeat = RepeatUnit.MONTHS,
            extraDates = listOf(LocalDate(2026, 12, 15))
        )
        val (now, z) = at("2026-12-07")
        assertEquals(LocalDate(2026, 12, 15), CountdownCore.occurrence(e, now, z).date)
    }

    @Test fun calendarDailyRepeatSurvivesDst() {
        val e = CoreEvent(1, LocalDate(2026, 3, 7), time = LocalTime(9, 0), repeat = RepeatUnit.DAYS)
        val (now, z) = at("2026-03-08", "08:00:00", ny)
        val occ = CountdownCore.occurrence(e, now, z)
        assertEquals(Instant.parse("2026-03-08T13:00:00Z"), occ.instant)
    }

    @Test fun exclusionsAndWorkdaysExcludeWeekendsAndHolidaysWithoutDoubleCounting() {
        val (dec7, z) = at("2026-12-07", "09:00:00")
        val e = CoreEvent(
            1,
            LocalDate(2026, 12, 14),
            excludedWeekdays = setOf(6, 7),
            excludedDates = setOf(LocalDate(2026, 12, 8), LocalDate(2026, 12, 12))
        )
        assertEquals(4L, CountdownCore.countedDays(e, dec7, z))

        val workdays = CoreEvent(1, LocalDate(2026, 12, 14), excludedWeekdays = setOf(6, 7), skipHolidays = true)
        assertEquals(5L, CountdownCore.countedDays(workdays, dec7, z))
        assertTrue(CountdownCore.components(workdays, dec7, z).single().workdayLabel)

        val (dec28, z2) = at("2026-12-28", "09:00:00")
        val newYear = CoreEvent(2, LocalDate(2027, 1, 5), excludedWeekdays = setOf(6, 7), skipHolidays = true)
        assertEquals(5L, CountdownCore.countedDays(newYear, dec28, z2))
        assertEquals(6L, CountdownCore.countedDays(newYear.copy(skipHolidays = false), dec28, z2))
    }

    @Test fun inAutoClockWindowHandlesTimedDateOnlyAndHourly() {
        val timed = CoreEvent(1, LocalDate(2026, 12, 8), time = LocalTime(14, 0))
        assertFalse(CountdownCore.inAutoClockWindow(timed, Instant.parse("2026-12-07T02:00:00Z"), TimeZone.UTC))
        assertFalse(CountdownCore.inAutoClockWindow(timed, Instant.parse("2026-12-07T14:00:00Z"), TimeZone.UTC))
        assertTrue(CountdownCore.inAutoClockWindow(timed, Instant.parse("2026-12-07T14:01:00Z"), TimeZone.UTC))
        assertTrue(CountdownCore.inAutoClockWindow(timed, Instant.parse("2026-12-08T09:00:00Z"), TimeZone.UTC))
        assertTrue(CountdownCore.inAutoClockWindow(timed, Instant.parse("2026-12-08T19:00:00Z"), TimeZone.UTC))
        assertFalse(CountdownCore.inAutoClockWindow(timed, Instant.parse("2026-12-09T14:00:00Z"), TimeZone.UTC))
        assertTrue(CountdownCore.inAutoClockWindow(timed, Instant.parse("2026-12-09T14:00:30Z"), TimeZone.UTC, marginSeconds = 90L))
        assertFalse(CountdownCore.inAutoClockWindow(timed, Instant.parse("2026-12-09T14:02:00Z"), TimeZone.UTC, marginSeconds = 90L))

        val dateOnly = CoreEvent(2, LocalDate(2026, 12, 8))
        assertFalse(CountdownCore.inAutoClockWindow(dateOnly, Instant.parse("2026-12-06T12:00:00Z"), TimeZone.UTC))
        assertTrue(CountdownCore.inAutoClockWindow(dateOnly, Instant.parse("2026-12-07T10:00:00Z"), TimeZone.UTC))
        assertFalse(CountdownCore.inAutoClockWindow(dateOnly, Instant.parse("2026-12-08T10:00:00Z"), TimeZone.UTC))
        assertFalse(CountdownCore.inAutoClockWindow(dateOnly, Instant.parse("2026-12-09T10:00:00Z"), TimeZone.UTC))

        val hourly = CoreEvent(3, LocalDate(2026, 12, 8), time = LocalTime(14, 0), repeat = RepeatUnit.HOURS, interval = 2)
        assertFalse(CountdownCore.inAutoClockWindow(hourly, Instant.parse("2026-12-07T02:00:00Z"), TimeZone.UTC))
        assertTrue(CountdownCore.inAutoClockWindow(hourly, Instant.parse("2026-12-08T10:00:00Z"), TimeZone.UTC))
    }

    @Test fun progressCoversBeforeMiddlePastAndRecurring() {
        val single = CoreEvent(1, LocalDate(2026, 6, 20), startDate = LocalDate(2026, 6, 10))
        assertFloatEquals(0f, CountdownCore.progress(single, LocalDate(2026, 6, 5).atStartOfDayIn(vn), vn), 0.001f)
        assertFloatEquals(0.5f, CountdownCore.progress(single, LocalDate(2026, 6, 15).atStartOfDayIn(vn), vn), 0.02f)
        assertFloatEquals(1f, CountdownCore.progress(single, LocalDate(2026, 6, 25).atStartOfDayIn(vn), vn), 0.001f)

        val recurring = CoreEvent(
            2,
            LocalDate(2026, 1, 1),
            repeat = RepeatUnit.DAYS,
            interval = 10,
            startDate = LocalDate(2026, 12, 1)
        )
        assertFloatEquals(0.5f, CountdownCore.progress(recurring, LocalDate(2026, 1, 16).atStartOfDayIn(vn), vn), 0.02f)
        assertFloatEquals(0.2f, CountdownCore.progress(recurring, LocalDate(2026, 1, 13).atStartOfDayIn(vn), vn), 0.02f)
    }

    @Test fun dotCycleHandlesMonthlyNonRepeatingOverSixtyAndPast() {
        val now = Instant.parse("2026-12-15T06:00:00Z")
        val monthly = CoreEvent(1, LocalDate(2026, 12, 20), repeat = RepeatUnit.MONTHS)
        assertEquals(30 to 25, CountdownCore.dotCycle(monthly, now, vn))
        val recurringOld = CoreEvent(2, LocalDate(2026, 10, 20), repeat = RepeatUnit.MONTHS)
        assertEquals(30 to 25, CountdownCore.dotCycle(recurringOld, now, vn))
        val oneOff = CoreEvent(3, LocalDate(2026, 12, 21), startDate = LocalDate(2026, 12, 1))
        assertEquals(20 to 14, CountdownCore.dotCycle(oneOff, now, vn))
        val longEarly = CoreEvent(4, LocalDate(2027, 2, 23), startDate = LocalDate(2026, 11, 15))
        assertEquals(60 to 18, CountdownCore.dotCycle(longEarly, now, vn))
        val longNear = CoreEvent(5, LocalDate(2026, 12, 20), startDate = LocalDate(2026, 9, 1))
        assertEquals(60 to 55, CountdownCore.dotCycle(longNear, now, vn))
        val past = CoreEvent(6, LocalDate(2026, 12, 10), startDate = LocalDate(2026, 12, 1))
        assertEquals(9 to 9, CountdownCore.dotCycle(past, now, vn))
        val pastLong = CoreEvent(7, LocalDate(2026, 12, 10), startDate = LocalDate(2026, 8, 1))
        assertEquals(60 to 60, CountdownCore.dotCycle(pastLong, now, vn))
    }

    @Test fun sortsUpcomingBeforePastAndHandlesVisibility() {
        val now = Instant.parse("2026-12-07T06:00:00Z")
        val events = listOf(
            CoreEvent(3, LocalDate(2026, 12, 20)),
            CoreEvent(1, LocalDate(2026, 12, 6)),
            CoreEvent(2, LocalDate(2026, 12, 7))
        )
        assertEquals(listOf(2L, 3L, 1L), CountdownCore.sorted(events, now, vn).map { it.id })

        val hidden = CoreEvent(4, LocalDate(2026, 12, 7), after = AfterPolicy.HIDE)
        val (d9, z) = at("2026-12-09")
        assertFalse(CountdownCore.visible(hidden, d9, z))
    }
}
