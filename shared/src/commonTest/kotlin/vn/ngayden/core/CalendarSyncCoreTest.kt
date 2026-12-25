@file:OptIn(ExperimentalTime::class)

package vn.ngayden.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class CalendarSyncCoreTest {
    private val hcm = resolveTimeZone("Asia/Ho_Chi_Minh")!!
    private val today = LocalDate(2026, 2, 18)

    @Test fun sha256MatchesNistStandardVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            CalendarSyncCore.sha256Hex("".encodeToByteArray())
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            CalendarSyncCore.sha256Hex("abc".encodeToByteArray())
        )
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            CalendarSyncCore.sha256Hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray())
        )
    }

    @Test fun rruleRoundTripCoversSimpleAndRejectsComplex() {
        val cases = listOf(
            RepeatUnit.DAYS to 1 to "FREQ=DAILY;INTERVAL=1",
            RepeatUnit.WEEKS to 2 to "FREQ=WEEKLY;INTERVAL=2",
            RepeatUnit.MONTHS to 3 to "FREQ=MONTHLY;INTERVAL=3",
            RepeatUnit.YEARS to 1 to "FREQ=YEARLY;INTERVAL=1"
        )
        for ((pair, expectedRrule) in cases) {
            val (unit, interval) = pair
            val data = SyncEventData(
                event = CoreEvent(11, LocalDate(2026, 5, 1), repeat = unit, interval = interval),
                title = "Lặp $unit"
            )
            val row = CalendarSyncCore.toRow(data, today, hcm)
            assertEquals(expectedRrule, row.rrule)
            val back = CalendarSyncCore.fromRow(row, existing = null, zone = hcm)
            assertEquals(unit, back.repeat)
            assertEquals(interval, back.interval)
        }

        for (complex in listOf(
            "FREQ=WEEKLY;BYDAY=MO,WE,FR",
            "FREQ=DAILY;COUNT=10",
            "FREQ=MONTHLY;UNTIL=20271231T000000Z"
        )) {
            assertTrue(CalendarSyncCore.isComplexRrule(complex))
            val dtStart = LocalDate(2026, 6, 15).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
            val row = CoreCalRow("Phức tạp", dtStart, dtStart + 86_400_000L, allDay = true, tz = "UTC", rrule = complex)
            val pulled = CalendarSyncCore.fromRow(row, existing = null, zone = hcm)
            assertEquals(RepeatUnit.NONE, pulled.repeat)
            assertEquals(1, pulled.interval)
            assertEquals(LocalDate(2026, 6, 15), pulled.date)
        }
    }

    @Test fun lunarAndHourlyEventsWriteNextOccurrenceWithoutRrule() {
        val tetCore = CoreEvent(21, LocalDate(2026, 2, 17), repeat = RepeatUnit.YEARS, lunar = true)
        val tet = SyncEventData(tetCore, title = "Tết Nguyên Đán")
        val row = CalendarSyncCore.toRow(tet, today = LocalDate(2026, 2, 18), zone = hcm)
        assertNull(row.rrule)
        assertTrue(row.allDay)
        assertEquals("UTC", row.tz)
        val expectedStart = LocalDate(2027, 2, 6).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
        val expectedEnd = LocalDate(2027, 2, 7).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
        assertEquals(expectedStart, row.dtStart)
        assertEquals(expectedEnd, row.dtEnd)

        val editedOnCal = row.copy(title = "Tết Đinh Mùi")
        val pulled = CalendarSyncCore.fromRow(editedOnCal, existing = tetCore, zone = hcm)
        assertEquals("Tết Đinh Mùi", pulled.title)
        assertEquals(RepeatUnit.YEARS, pulled.repeat)

        val hourly = SyncEventData(
            CoreEvent(22, LocalDate(2026, 2, 17), time = LocalTime(8, 0), repeat = RepeatUnit.HOURS, interval = 6),
            title = "Uống nước"
        )
        val hRow = CalendarSyncCore.toRow(hourly, today = LocalDate(2026, 2, 18), zone = hcm)
        assertNull(hRow.rrule)
        assertFalse(hRow.allDay)
        assertEquals(hcm.id, hRow.tz)
        assertEquals(3_600_000L, hRow.dtEnd - hRow.dtStart)
        val startLdt = Instant.fromEpochMilliseconds(hRow.dtStart).toLocalDateTime(hcm)
        assertEquals(LocalDate(2026, 2, 18), startLdt.date)
        assertEquals(LocalTime(2, 0), startLdt.time)
    }

    @Test fun allDayAndTimedEventsConvertWithCorrectTimezoneAndDuration() {
        val allDay = SyncEventData(CoreEvent(31, LocalDate(2026, 4, 30)), title = "Ngày lễ")
        val allDayRow = CalendarSyncCore.toRow(allDay, today, hcm)
        assertTrue(allDayRow.allDay)
        assertEquals("UTC", allDayRow.tz)
        assertEquals(LocalDate(2026, 4, 30).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(), allDayRow.dtStart)
        assertEquals(LocalDate(2026, 5, 1).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(), allDayRow.dtEnd)
        val backAllDay = CalendarSyncCore.fromRow(allDayRow, null, hcm)
        assertEquals(LocalDate(2026, 4, 30), backAllDay.date)
        assertNull(backAllDay.time)
        assertEquals("", backAllDay.zoneId)

        val tokyo = TimeZone.of("Asia/Tokyo")
        val timed = SyncEventData(
            CoreEvent(32, LocalDate(2026, 5, 10), time = LocalTime(9, 30), zoneId = tokyo.id),
            title = "Họp"
        )
        val timedRow = CalendarSyncCore.toRow(timed, today, hcm)
        assertFalse(timedRow.allDay)
        assertEquals("Asia/Tokyo", timedRow.tz)
        assertEquals(LocalDateTime(2026, 5, 10, 9, 30).toInstant(tokyo).toEpochMilliseconds(), timedRow.dtStart)
        assertEquals(LocalDateTime(2026, 5, 10, 10, 30).toInstant(tokyo).toEpochMilliseconds(), timedRow.dtEnd)
        val backTimed = CalendarSyncCore.fromRow(timedRow, null, hcm)
        assertEquals(LocalDate(2026, 5, 10), backTimed.date)
        assertEquals(LocalTime(9, 30), backTimed.time)
        assertEquals("Asia/Tokyo", backTimed.zoneId)
    }

    @Test fun checklistAndMarkerRoundTripAndDecisionMatrix() {
        val data = SyncEventData(
            event = CoreEvent(42, LocalDate(2026, 12, 20)),
            title = "Du lịch Đà Lạt",
            notes = "Đặt vé sớm\nGọi khách sạn",
            location = "Đà Lạt, Lâm Đồng",
            checklist = listOf(CoreCheckItem("Đặt phòng", true), CoreCheckItem("Mang áo ấm", false)),
            reminders = listOf(300L, 900L, 1800L, 3600L, 86400L, 604800L)
        )
        val row = CalendarSyncCore.toRow(data, today, hcm)
        assertEquals(listOf(5, 15, 30, 60, 1440), row.reminders)
        assertTrue(row.description.endsWith("Daybound #42"))
        assertEquals(42L, CalendarSyncCore.extractDayboundId(row.description))

        val editedRow = row.copy(
            title = "Du lịch Đà Lạt (đổi giờ)",
            location = "Hồ Xuân Hương",
            description = "Đặt vé sớm\nGọi khách sạn\n\n☑ Đặt phòng\n☐ Mang áo ấm\n☐ Mua cà phê\n\nDaybound #42"
        )
        val merged = CalendarSyncCore.fromRow(editedRow, data.event, hcm)
        assertEquals("Du lịch Đà Lạt (đổi giờ)", merged.title)
        assertEquals("Hồ Xuân Hương", merged.location)
        assertEquals("Đặt vé sớm\nGọi khách sạn", merged.notes)
        assertEquals(
            listOf(CoreCheckItem("Đặt phòng", true), CoreCheckItem("Mang áo ấm", false), CoreCheckItem("Mua cà phê", false)),
            merged.checklist
        )

        assertEquals(SyncAction.NONE, CalendarSyncCore.decide("a", "b", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(SyncAction.PUSH, CalendarSyncCore.decide("a2", "b", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(SyncAction.PULL, CalendarSyncCore.decide("a", "b2", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(SyncAction.CONFLICT_KEEP_DB, CalendarSyncCore.decide("a2", "b2", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(SyncAction.NONE, CalendarSyncCore.decide("same", "same", "a", "b", calDeleted = false, dbDeleted = false))
        assertEquals(SyncAction.DELETE_CAL, CalendarSyncCore.decide(null, "b", "a", "b", calDeleted = false, dbDeleted = true))
        assertEquals(SyncAction.ARCHIVE_DB, CalendarSyncCore.decide("a", null, "a", "b", calDeleted = true, dbDeleted = false))
        assertEquals(SyncAction.NONE, CalendarSyncCore.decide(null, null, "a", "b", calDeleted = true, dbDeleted = true))

        val calStart = LocalDateTime(2026, 6, 2, 8, 30).toInstant(hcm).toEpochMilliseconds()
        val calRow = CoreCalRow("Thi Toán (đổi lịch)", calStart, calStart + 3_600_000L, allDay = false, tz = hcm.id)
        assertEquals("02/06/2026 08:30", CalendarSyncCore.conflictWhenText(calRow, hcm))
    }

    @Test fun writingKeepsTheEndTheCalendarHas() {
        fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime(2026, 12, day, hour, minute).toInstant(hcm).toEpochMilliseconds()
        fun keep(start: Long, end: Long, wasStart: Long, wasEnd: Long) = CalendarSyncCore.keepEnd(start, end, hcm.id, wasStart, wasEnd)
        assertEquals(at(26, 16), keep(at(26, 14), at(26, 15), at(26, 14), at(26, 16)), "two hours stay two hours")
        assertEquals(at(27, 1), keep(at(26, 23), at(27, 0), at(26, 14), at(26, 16)), "also when they move past midnight")
        assertEquals(at(27, 17), keep(at(24, 9), at(27, 10), at(24, 9), at(27, 17)), "a renamed trip comes home at the same hour")
        assertEquals(at(28, 17), keep(at(24, 9), at(28, 10), at(24, 9), at(27, 17)), "a day longer, the same hour")
        assertEquals(at(28, 0), keep(at(24, 9), at(27, 10), at(24, 9), at(28, 0)), "midnight belongs to the day before")
        assertEquals(at(27, 21), keep(at(26, 20), at(27, 21), at(26, 20), at(28, 10)), "too short to still read as two days")
        assertEquals(at(27, 10), keep(at(24, 9), at(27, 10), at(24, 9), at(24, 11)), "a meeting that became a trip")
        assertEquals(at(24, 10), keep(at(24, 9), at(24, 10), at(24, 9), at(27, 17)), "a trip that became a meeting")
    }

    @Test fun fingerprintAndPullFilterBehaveDeterministically() {
        val e = SyncEventData(CoreEvent(9, LocalDate(2026, 7, 1)), title = "Họp", location = "Phòng A", reminders = listOf(600L))
        val row1 = CalendarSyncCore.toRow(e, today, hcm)
        val row2 = CalendarSyncCore.toRow(e.copy(location = "Phòng B"), today, hcm)
        val fp1 = CalendarSyncCore.fingerprint(row1)
        assertEquals(64, fp1.length)
        assertEquals(fp1, CalendarSyncCore.fingerprint(row1.copy()))
        assertNotEquals(fp1, CalendarSyncCore.fingerprint(row2))

        assertTrue(CalendarSyncCore.defaultPullAllForCalendar("Daybound"))
        assertTrue(CalendarSyncCore.defaultPullAllForCalendar("Lịch daybound cá nhân"))
        assertFalse(CalendarSyncCore.defaultPullAllForCalendar("Cá nhân"))

        val tagged = CoreCalRow("Hạn nộp #daybound", 0, 0, true, "UTC", description = "")
        val plain = CoreCalRow("Họp nhóm", 0, 0, true, "UTC", description = "")
        val alreadyDb = CoreCalRow("Sự kiện cũ", 0, 0, true, "UTC", description = "Daybound #5")
        assertTrue(CalendarSyncCore.shouldPullUnmapped(tagged, "Cá nhân", pullAll = false))
        assertFalse(CalendarSyncCore.shouldPullUnmapped(plain, "Cá nhân", pullAll = false))
        assertTrue(CalendarSyncCore.shouldPullUnmapped(plain, "Daybound", pullAll = true))
        assertFalse(CalendarSyncCore.shouldPullUnmapped(alreadyDb, "Daybound", pullAll = true))
    }
}
