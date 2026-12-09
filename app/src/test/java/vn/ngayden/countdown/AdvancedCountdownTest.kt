package vn.ngayden.countdown

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class AdvancedCountdownTest {
    private fun clock(date:String,time:String="10:00:00",zone:String="Asia/Ho_Chi_Minh")=Clock.fixed(LocalDateTime.parse("${date}T$time").atZone(ZoneId.of(zone)).toInstant(),ZoneId.of(zone))
    @Test fun monthlyRepeatPreserves31stAfterShortMonth() {
        val e=Event(1,"Hóa đơn",LocalDate.parse("2027-01-31"),repeat=RepeatUnit.MONTHS)
        assertEquals(LocalDate.parse("2027-02-28"),Countdown.occurrence(e,clock("2027-02-01")).date)
        assertEquals(LocalDate.parse("2027-03-31"),Countdown.occurrence(e,clock("2027-03-01")).date)
    }
    @Test fun leapDayReturnsTo29thOnLeapYear() {
        val e=Event(1,"Ngày nhuận",LocalDate.parse("2028-02-29"),repeat=RepeatUnit.YEARS)
        assertEquals(LocalDate.parse("2029-02-28"),Countdown.occurrence(e,clock("2029-02-01")).date)
        assertEquals(LocalDate.parse("2032-02-29"),Countdown.occurrence(e,clock("2032-02-01")).date)
    }
    @Test fun customWeekIntervalStaysAnchored() {
        val e=Event(1,"Lặp",LocalDate.parse("2026-12-01"),repeat=RepeatUnit.WEEKS,interval=2)
        assertEquals(LocalDate.parse("2026-12-15"),Countdown.occurrence(e,clock("2026-12-08")).date)
    }
    @Test fun hourlyRecurrenceUsesEventTime() {
        val e=Event(1,"Giờ",LocalDate.parse("2026-12-07"),time=LocalTime.of(8,30),repeat=RepeatUnit.HOURS,interval=3)
        assertEquals(LocalTime.of(11,30),Countdown.occurrence(e,clock("2026-12-07")).instant.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toLocalTime())
    }
    @Test fun repeatOnTodayRemainsTodayForAllDay() {
        val e=Event(1,"Ngày",LocalDate.parse("2026-12-01"),repeat=RepeatUnit.DAYS)
        assertEquals(LocalDate.parse("2026-12-07"),Countdown.occurrence(e,clock("2026-12-07","23:59:59")).date)
    }
    @Test fun extraDatesChooseNextThenMostRecentPast() {
        val e=Event(1,"Nhiều ngày",LocalDate.parse("2026-12-01"),extraDates=listOf(LocalDate.parse("2026-12-10"),LocalDate.parse("2026-12-20")))
        assertEquals(LocalDate.parse("2026-12-10"),Countdown.occurrence(e,clock("2026-12-07")).date)
        assertEquals(LocalDate.parse("2026-12-20"),Countdown.occurrence(e,clock("2026-12-21")).date)
    }
    @Test fun additionalDateCanPrecedeNextRecurringDate() {
        val e=Event(1,"Kết hợp",LocalDate.parse("2026-12-01"),repeat=RepeatUnit.MONTHS,extraDates=listOf(LocalDate.parse("2026-12-15")))
        assertEquals(LocalDate.parse("2026-12-15"),Countdown.occurrence(e,clock("2026-12-07")).date)
    }
    @Test fun weeksAndDaysFormat() {
        val e=Event(1,"Tuần",LocalDate.parse("2026-12-24"),display=DisplayMode.WEEKS)
        val value=Countdown.counter(e,clock("2026-12-07"))
        assertEquals("2",value.number);assertTrue(value.unit.contains("3 ngày"))
    }
    @Test fun monthAndYearFormats() {
        val e=Event(1,"Tháng",LocalDate.parse("2028-02-10"),display=DisplayMode.YEARS)
        val value=Countdown.counter(e,clock("2026-12-07"))
        assertEquals("1",value.number);assertTrue(value.unit.contains("2 tháng"));assertTrue(value.unit.contains("3 ngày"))
        assertEquals("14",Countdown.counter(e.copy(display=DisplayMode.MONTHS),clock("2026-12-07")).number)
    }
    @Test fun exclusionsDoNotDoubleSubtractWeekends() {
        val e=Event(1,"Đi làm",LocalDate.parse("2026-12-14"),excludedWeekdays=setOf(6,7),excludedDates=setOf(LocalDate.parse("2026-12-08"),LocalDate.parse("2026-12-12")))
        assertEquals(4,Countdown.countedDays(e,clock("2026-12-07")))
    }
    @Test fun customTodayAndAfterZero() {
        val e=Event(1,"Hôm nay",LocalDate.parse("2026-12-07"),todayMessage="Đi thôi!")
        assertEquals("Đi thôi!",Countdown.counter(e,clock("2026-12-07")).number)
        assertEquals("0",Countdown.counter(e.copy(after=AfterPolicy.ZERO),clock("2026-12-09")).number)
        assertFalse(Countdown.visible(e.copy(after=AfterPolicy.HIDE),clock("2026-12-09")))
    }
    @Test fun liveCounterUsesActualDuration() {
        val e=Event(1,"Đếm giờ",LocalDate.parse("2026-12-08"),time=LocalTime.of(11,30),display=DisplayMode.LIVE)
        assertEquals("1:01:30:00",Countdown.counter(e,clock("2026-12-07")).number)
    }
    @Test fun calendarDailyRepeatSurvivesDst() {
        val e=Event(1,"Giờ địa phương",LocalDate.parse("2026-03-07"),time=LocalTime.of(9,0),repeat=RepeatUnit.DAYS)
        val occ=Countdown.occurrence(e,clock("2026-03-08","08:00:00","America/New_York"))
        assertEquals(Instant.parse("2026-03-08T13:00:00Z"),occ.instant)
    }
    @Test fun reminderBeforeUpcomingOccurrenceAndAllDayAt9() {
        val e=Event(1,"Nhắc",LocalDate.parse("2026-12-10"),notify=true,reminders=listOf(86400))
        val c=clock("2026-12-07")
        val n=ReminderPlanner.next(e,86400,c.instant(),c.zone)!!
        assertEquals(Instant.parse("2026-12-09T02:00:00Z"),n.at)
    }
    @Test fun reminderRepeatsAndExpiredOneOffDoesNotSchedule() {
        val c=clock("2026-12-11")
        val e=Event(1,"Nhắc",LocalDate.parse("2026-12-10"),notify=true)
        assertNull(ReminderPlanner.next(e,0,c.instant(),c.zone))
        assertEquals(LocalDate.parse("2027-01-10"),ReminderPlanner.next(e.copy(repeat=RepeatUnit.MONTHS),0,c.instant(),c.zone)!!.target.atZone(c.zone).toLocalDate())
    }
}
