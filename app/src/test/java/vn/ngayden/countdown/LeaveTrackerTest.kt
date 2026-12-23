package vn.ngayden.countdown

import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LeaveTrackerTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun clear() {
        context.getSharedPreferences("ngayden_v1", Context.MODE_PRIVATE).edit().clear().commit()
        Lang.load(context)
    }

    @Test fun remainingSupportsHalfDaysAndSummaryFormat() {
        val today = LocalDate.of(2026, 12, 15)
        val cfg = LeaveConfig(
            enabled = true,
            annualDays = 12,
            resetMonth = 12,
            resetDay = 31,
            entries = listOf(
                LeaveEntry(LocalDate.of(2026, 2, 10), half = false),
                LeaveEntry(LocalDate.of(2026, 5, 2), half = true),
                LeaveEntry(LocalDate.of(2026, 8, 20), half = false),
                LeaveEntry(LocalDate.of(2026, 10, 1), half = true),
                LeaveEntry(LocalDate.of(2026, 11, 15), half = true)
            )
        )
        val summary = LeaveTracker.summarize(cfg, today)
        assertEquals(3.5, summary.used, 0.001)
        assertEquals(8.5, summary.remaining, 0.001)
        assertEquals(16L, summary.daysUntilCutoff)
        assertEquals("còn 8.5/12", LeaveTracker.settingsValue(cfg, today))
        assertEquals("Đã nghỉ 3.5 · Còn 8.5 · Còn 16 ngày tới hạn chốt", LeaveTracker.summaryLine(cfg, today))
    }

    @Test fun newYearResetsRemainingToAnnualAllowance() {
        val cfg = LeaveConfig(
            enabled = true,
            annualDays = 12,
            resetMonth = 12,
            resetDay = 31,
            entries = listOf(
                LeaveEntry(LocalDate.of(2026, 3, 10), half = false),
                LeaveEntry(LocalDate.of(2026, 7, 15), half = false),
                LeaveEntry(LocalDate.of(2026, 12, 20), half = true)
            )
        )
        val endOf2026 = LeaveTracker.summarize(cfg, LocalDate.of(2026, 12, 25))
        assertEquals(2.5, endOf2026.used, 0.001)
        assertEquals(9.5, endOf2026.remaining, 0.001)

        val newYear2027 = LeaveTracker.summarize(cfg, LocalDate.of(2027, 1, 1))
        assertEquals(0.0, newYear2027.used, 0.001)
        assertEquals(12.0, newYear2027.remaining, 0.001)
        assertEquals(LocalDate.of(2027, 12, 31), newYear2027.cutoff)
        assertTrue(newYear2027.activeEntries.isEmpty())
    }

    @Test fun backupPreservesLeaveAndCutoffReminderCreatesThirtyDayEvent() {
        val store = EventStore(context)
        val initialEvents = store.events().size
        val cfg = LeaveConfig(
            enabled = true,
            annualDays = 15,
            resetMonth = 3,
            resetDay = 31,
            entries = listOf(LeaveEntry(LocalDate.of(2026, 11, 5), half = true))
        )
        store.setLeaveConfig(cfg)
        // Configuring leave must not create any events automatically.
        assertEquals(initialEvents, store.events().size)

        val backup = BackupArchive.export(context)
        context.getSharedPreferences("ngayden_v1", Context.MODE_PRIVATE).edit().clear().commit()
        assertFalse(EventStore(context).leaveConfig().enabled)

        EventStore(context).importJson(backup)
        val restored = EventStore(context).leaveConfig()
        assertEquals(cfg, restored)

        val reminder = LeaveTracker.cutoffReminderEvent(restored, LocalDate.of(2026, 12, 16))
        assertEquals("Hạn chốt phép", reminder.title)
        assertEquals(LocalDate.of(2027, 3, 31), reminder.date)
        assertEquals(listOf(30L * 86400L), reminder.reminders)
        assertTrue(reminder.notify)
    }
}
