package vn.ngayden.countdown

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class CalendarSyncCoreTest {
    private val hcm = ZoneId.of("Asia/Ho_Chi_Minh")
    private val today = LocalDate.of(2026, 2, 18)

    @Test fun rruleRoundTripCoversSimpleAndRejectsComplex() {
        val cases = listOf(
            RepeatUnit.DAYS to 1 to "FREQ=DAILY;INTERVAL=1",
            RepeatUnit.WEEKS to 2 to "FREQ=WEEKLY;INTERVAL=2",
            RepeatUnit.MONTHS to 3 to "FREQ=MONTHLY;INTERVAL=3",
            RepeatUnit.YEARS to 1 to "FREQ=YEARLY;INTERVAL=1"
        )
        for ((pair, expectedRrule) in cases) {
            val (unit, interval) = pair
            val event = Event(11, "Lặp $unit", LocalDate.of(2026, 5, 1), repeat = unit, interval = interval)
            val row = CalendarSyncCore.toRow(event, today, hcm)
            assertEquals(expectedRrule, row.rrule)
            val back = CalendarSyncCore.fromRow(row, existing = null, zone = hcm)
            assertEquals(unit, back.repeat)
            assertEquals(interval, back.interval)
        }

        // Complex RRULEs (multi-day BYDAY, COUNT, UNTIL) become non-recurring single events.
        for (complex in listOf(
            "FREQ=WEEKLY;BYDAY=MO,WE,FR",
            "FREQ=DAILY;COUNT=10",
            "FREQ=MONTHLY;UNTIL=20271231T000000Z"
        )) {
            assertTrue(CalendarSyncCore.isComplexRrule(complex))
            val dtStart = LocalDate.of(2026, 6, 15).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val row = CalRow("Phức tạp", dtStart, dtStart + 86_400_000L, allDay = true, tz = "UTC", rrule = complex)
            val pulled = CalendarSyncCore.fromRow(row, existing = null, zone = hcm)
            assertEquals(RepeatUnit.NONE, pulled.repeat)
            assertEquals(1, pulled.interval)
            assertEquals(LocalDate.of(2026, 6, 15), pulled.date)
        }
    }

    @Test fun lunarAndHourlyEventsWriteNextOccurrenceWithoutRrule() {
        // Tết 2026 (17/02/2026) passed on 18/02/2026 -> next occurrence is Tết 2027 (06/02/2027).
        val tet = Event(21, "Tết Nguyên Đán", LocalDate.of(2026, 2, 17), repeat = RepeatUnit.YEARS, lunar = true)
        val row = CalendarSyncCore.toRow(tet, today = LocalDate.of(2026, 2, 18), zone = hcm)
        assertNull(row.rrule)
        assertTrue(row.allDay)
        assertEquals("UTC", row.tz)
        val expectedStart = LocalDate.of(2027, 2, 6).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val expectedEnd = LocalDate.of(2027, 2, 7).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals(expectedStart, row.dtStart)
        assertEquals(expectedEnd, row.dtEnd)

        // Pulling an edit from calendar preserves lunar + yearly repeat from existing.
        val editedOnCal = row.copy(title = "Tết Đinh Mùi")
        val pulled = CalendarSyncCore.fromRow(editedOnCal, existing = tet, zone = hcm)
        assertEquals("Tết Đinh Mùi", pulled.title)
        assertTrue(pulled.lunar)
        assertEquals(RepeatUnit.YEARS, pulled.repeat)

        // Hourly repeat also emits no RRULE and uses next occurrence.
        val hourly = Event(22, "Uống nước", LocalDate.of(2026, 2, 17), time = LocalTime.of(8, 0), repeat = RepeatUnit.HOURS, interval = 6)
        val hRow = CalendarSyncCore.toRow(hourly, today = LocalDate.of(2026, 2, 18), zone = hcm)
        assertNull(hRow.rrule)
        assertFalse(hRow.allDay)
        assertEquals(hcm.id, hRow.tz)
        assertEquals(3_600_000L, hRow.dtEnd - hRow.dtStart)
        val startZdt = Instant.ofEpochMilli(hRow.dtStart).atZone(hcm)
        assertEquals(LocalDate.of(2026, 2, 18), startZdt.toLocalDate())
        assertEquals(LocalTime.of(2, 0), startZdt.toLocalTime())
    }

    @Test fun allDayAndTimedEventsConvertWithCorrectTimezoneAndDuration() {
        val allDayEvent = Event(31, "Ngày lễ", LocalDate.of(2026, 4, 30))
        val allDayRow = CalendarSyncCore.toRow(allDayEvent, today, hcm)
        assertTrue(allDayRow.allDay)
        assertEquals("UTC", allDayRow.tz)
        assertEquals(LocalDate.of(2026, 4, 30).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), allDayRow.dtStart)
        assertEquals(LocalDate.of(2026, 5, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), allDayRow.dtEnd)
        val backAllDay = CalendarSyncCore.fromRow(allDayRow, null, hcm)
        assertEquals(LocalDate.of(2026, 4, 30), backAllDay.date)
        assertNull(backAllDay.time)
        assertEquals("", backAllDay.zoneId)

        val tokyo = ZoneId.of("Asia/Tokyo")
        val timedEvent = Event(32, "Họp", LocalDate.of(2026, 5, 10), time = LocalTime.of(9, 30), zoneId = tokyo.id)
        val timedRow = CalendarSyncCore.toRow(timedEvent, today, hcm)
        assertFalse(timedRow.allDay)
        assertEquals("Asia/Tokyo", timedRow.tz)
        assertEquals(LocalDate.of(2026, 5, 10).atTime(9, 30).atZone(tokyo).toInstant().toEpochMilli(), timedRow.dtStart)
        assertEquals(LocalDate.of(2026, 5, 10).atTime(10, 30).atZone(tokyo).toInstant().toEpochMilli(), timedRow.dtEnd)
        val backTimed = CalendarSyncCore.fromRow(timedRow, null, hcm)
        assertEquals(LocalDate.of(2026, 5, 10), backTimed.date)
        assertEquals(LocalTime.of(9, 30), backTimed.time)
        assertEquals("Asia/Tokyo", backTimed.zoneId)
    }

    @Test fun fromRowPreservesDayboundSpecificFieldsAndSplitsChecklist() {
        val existing = Event(
            id = 42,
            title = "Du lịch Đà Lạt",
            date = LocalDate.of(2026, 12, 20),
            palette = 4,
            notes = "Đặt vé sớm\nGọi khách sạn",
            display = DisplayMode.WEEKS,
            extraDates = listOf(LocalDate.of(2026, 12, 25)),
            colorStart = 0xFF112233.toInt(),
            colorEnd = 0xFF445566.toInt(),
            icon = "🏔",
            photo = "trip.jpg",
            after = AfterPolicy.ZERO,
            excludedWeekdays = setOf(6, 7),
            excludedDates = setOf(LocalDate.of(2026, 12, 19)),
            reminders = listOf(300L, 900L, 1800L, 3600L, 86400L, 604800L),
            notify = true,
            milestones = true,
            skipHolidays = true,
            location = "Đà Lạt, Lâm Đồng",
            checklist = listOf(CheckItem("Đặt phòng", true), CheckItem("Mang áo ấm", false))
        )

        val row = CalendarSyncCore.toRow(existing, today, hcm)
        assertEquals(listOf(5, 15, 30, 60, 1440), row.reminders)
        assertEquals("Đà Lạt, Lâm Đồng", row.location)
        assertTrue(row.description.endsWith("Daybound #42"))
        assertEquals(42L, CalendarSyncCore.extractDayboundId(row.description))

        // Simulate calendar edit: change title, location, add checklist item.
        val editedRow = row.copy(
            title = "Du lịch Đà Lạt (đổi giờ)",
            location = "Hồ Xuân Hương",
            description = "Đặt vé sớm\nGọi khách sạn\n\n☑ Đặt phòng\n☐ Mang áo ấm\n☐ Mua cà phê\n\nDaybound #42"
        )
        val merged = CalendarSyncCore.fromRow(editedRow, existing, hcm)
        assertEquals(42L, merged.id)
        assertEquals("Du lịch Đà Lạt (đổi giờ)", merged.title)
        assertEquals("Hồ Xuân Hương", merged.location)
        assertEquals("Đặt vé sớm\nGọi khách sạn", merged.notes)
        assertEquals(
            listOf(CheckItem("Đặt phòng", true), CheckItem("Mang áo ấm", false), CheckItem("Mua cà phê", false)),
            merged.checklist
        )
        // Daybound-only fields remain untouched.
        assertEquals(4, merged.palette)
        assertEquals(DisplayMode.WEEKS, merged.display)
        assertEquals(listOf(LocalDate.of(2026, 12, 25)), merged.extraDates)
        assertEquals(0xFF112233.toInt(), merged.colorStart)
        assertEquals(0xFF445566.toInt(), merged.colorEnd)
        assertEquals("🏔", merged.icon)
        assertEquals("trip.jpg", merged.photo)
        assertEquals(AfterPolicy.ZERO, merged.after)
        assertEquals(setOf(6, 7), merged.excludedWeekdays)
        assertEquals(setOf(LocalDate.of(2026, 12, 19)), merged.excludedDates)
        assertTrue(merged.notify)
        assertTrue(merged.milestones)
        assertTrue(merged.skipHolidays)
    }

    @Test fun decideHandlesEverySyncBranchAndConflictNote() {
        assertEquals(Action.NONE, CalendarSyncCore.decide("a", "b", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(Action.PUSH, CalendarSyncCore.decide("a2", "b", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(Action.PULL, CalendarSyncCore.decide("a", "b2", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(Action.CONFLICT_KEEP_DB, CalendarSyncCore.decide("a2", "b2", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(Action.NONE, CalendarSyncCore.decide("same", "same", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(Action.DELETE_CAL, CalendarSyncCore.decide(null, "b", "a", "b", calDeleted = false, dbDeleted = true))
        assertEquals(Action.ARCHIVE_DB, CalendarSyncCore.decide("a", null, "a", "b", calDeleted = true, dbDeleted = false))
        assertEquals(Action.NONE, CalendarSyncCore.decide(null, null, "a", "b", calDeleted = true, dbDeleted = true))

        val dbEvent = Event(7, "Thi Toán", LocalDate.of(2026, 6, 1), notes = "Ôn chương 3")
        val calStart = LocalDate.of(2026, 6, 2).atTime(8, 30).atZone(hcm).toInstant().toEpochMilli()
        val calRow = CalRow("Thi Toán (đổi lịch)", calStart, calStart + 3_600_000L, allDay = false, tz = hcm.id)
        val noted = CalendarSyncCore.appendConflictNote(dbEvent, calRow, hcm)
        assertEquals("Ôn chương 3\nBản trên lịch: Thi Toán (đổi lịch) 02/06/2026 08:30", noted.notes)
        // Idempotent when called again with same calendar version.
        assertEquals(noted.notes, CalendarSyncCore.appendConflictNote(noted, calRow, hcm).notes)
    }

    @Test fun fingerprintAndPullFilterBehaveDeterministically() {
        val e = Event(9, "Họp", LocalDate.of(2026, 7, 1), location = "Phòng A", reminders = listOf(600L))
        val row1 = CalendarSyncCore.toRow(e, today, hcm)
        val row2 = CalendarSyncCore.toRow(e.copy(location = "Phòng B"), today, hcm)
        assertEquals(CalendarSyncCore.fingerprint(row1), CalendarSyncCore.fingerprint(row1.copy()))
        assertNotEquals(CalendarSyncCore.fingerprint(row1), CalendarSyncCore.fingerprint(row2))

        assertTrue(CalendarSyncCore.defaultPullAllForCalendar("Daybound"))
        assertTrue(CalendarSyncCore.defaultPullAllForCalendar("Lịch daybound cá nhân"))
        assertFalse(CalendarSyncCore.defaultPullAllForCalendar("Cá nhân"))

        val tagged = CalRow("Hạn nộp #daybound", 0, 0, true, "UTC", description = "")
        val plain = CalRow("Họp nhóm", 0, 0, true, "UTC", description = "")
        val alreadyDb = CalRow("Sự kiện cũ", 0, 0, true, "UTC", description = "Daybound #5")
        assertTrue(CalendarSyncCore.shouldPullUnmapped(tagged, "Cá nhân", pullAll = false))
        assertFalse(CalendarSyncCore.shouldPullUnmapped(plain, "Cá nhân", pullAll = false))
        assertTrue(CalendarSyncCore.shouldPullUnmapped(plain, "Daybound", pullAll = true))
        assertFalse(CalendarSyncCore.shouldPullUnmapped(alreadyDb, "Daybound", pullAll = true))
    }
}
