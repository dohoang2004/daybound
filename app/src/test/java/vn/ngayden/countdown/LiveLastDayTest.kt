package vn.ngayden.countdown

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveLastDayTest {
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")

    @Test fun timedEventStarts24HoursBeforeAndEndsAtEventTime() {
        val event = Event(
            id = 10L,
            title = "Thi tốt nghiệp",
            date = LocalDate.of(2026, 12, 20),
            time = LocalTime.of(8, 30),
            liveLastDay = true
        )
        val after = ZonedDateTime.of(2026, 12, 18, 10, 0, 0, 0, zone).toInstant()
        val win = ReminderPlanner.liveWindow(event, after, zone)!!
        assertEquals(ZonedDateTime.of(2026, 12, 19, 8, 30, 0, 0, zone).toInstant(), win.start)
        assertEquals(ZonedDateTime.of(2026, 12, 20, 8, 30, 0, 0, zone).toInstant(), win.end)

        val notices = ReminderPlanner.nextLiveNotices(event, after, zone)
        assertEquals(2, notices.size)
        assertEquals(NoticeKind.LIVE_START, notices[0].kind)
        assertEquals(win.start, notices[0].at)
        assertEquals(NoticeKind.LIVE_END, notices[1].kind)
        assertEquals(win.end, notices[1].at)
    }

    @Test fun dateOnlyEventUsesMidnightForStartAndEnd() {
        val event = Event(
            id = 11L,
            title = "Tết Dương lịch",
            date = LocalDate.of(2027, 1, 1),
            time = null,
            liveLastDay = true
        )
        val after = ZonedDateTime.of(2026, 12, 30, 12, 0, 0, 0, zone).toInstant()
        val win = ReminderPlanner.liveWindow(event, after, zone)!!
        assertEquals(ZonedDateTime.of(2026, 12, 31, 0, 0, 0, 0, zone).toInstant(), win.start)
        assertEquals(ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, zone).toInstant(), win.end)

        // Once midnight passes on 2027-01-01, non-repeating live window ends
        val afterMidnight = ZonedDateTime.of(2027, 1, 1, 0, 0, 1, 0, zone).toInstant()
        assertNull(ReminderPlanner.liveWindow(event, afterMidnight, zone))

        // Disabled liveLastDay schedules nothing
        assertNull(ReminderPlanner.liveWindow(event.copy(liveLastDay = false), after, zone))
    }

    @Test fun codecAndSharePayloadPreserveLiveLastDayAndReadLegacyJson() {
        val event = Event(5L, "Demo", LocalDate.of(2026, 12, 25), liveLastDay = true)
        val decoded = EventCodec.decode(EventCodec.encode(event))
        assertTrue(decoded.liveLastDay)

        val fromShare = EventShare.decodePayload(EventShare.payload(event))
        assertTrue(fromShare.liveLastDay)

        val legacy = JSONObject().put("id", 6L).put("title", "Legacy").put("date", "2026-12-25")
        assertFalse(EventCodec.decode(legacy).liveLastDay)
    }
}
