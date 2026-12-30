package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class MilestonesTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun nextMilestoneSequencesDaysAndInterleavesYearlyAnniversaries() {
        // Leap-year start: 365 days (2024-12-31) and 1-year anniversary (2025-01-01) are distinct dates.
        val start=LocalDate.of(2024,1,1)
        val collected=mutableListOf<Milestone>()
        var cursor=start
        repeat(11) {
            val m=Milestones.next(start,cursor)
            collected.add(m)
            cursor=m.date.plusDays(1)
        }
        assertEquals(listOf(
            Milestone(start.plusDays(100),days=100),
            Milestone(start.plusDays(200),days=200),
            Milestone(start.plusDays(365),days=365),
            Milestone(start.plusYears(1),years=1),
            Milestone(start.plusDays(500),days=500),
            Milestone(start.plusYears(2),years=2),
            Milestone(start.plusDays(1000),days=1000),
            Milestone(start.plusYears(3),years=3),
            Milestone(start.plusYears(4),years=4),
            Milestone(start.plusYears(5),years=5),
            Milestone(start.plusDays(2000),days=2000)
        ),collected)

        // Non-leap-year start: day 365 coincides with 1-year anniversary.
        val nonLeap=LocalDate.of(2025,1,1)
        val m365=Milestones.next(nonLeap,nonLeap.plusDays(201))
        assertEquals(LocalDate.of(2026,1,1),m365.date)
        assertEquals(365L,m365.days)
        assertEquals(1,m365.years)
    }

    @Test fun reminderPlannerSchedulesOnlyNextMilestoneAt9AmAndAdvancesAfter() {
        val zone=ZoneId.of("Asia/Ho_Chi_Minh")
        val start=LocalDate.of(2024,1,1)
        val event=Event(7,"Bên nhau",start,after=AfterPolicy.COUNT_UP,milestones=true)
        val day1000=start.plusDays(1000)

        val before9=day1000.atTime(8,0).atZone(zone).toInstant()
        val planned=ReminderPlanner.nextAll(listOf(event),before9,zone)
        assertEquals(1,planned.size)
        assertEquals(day1000.atTime(9,0).atZone(zone).toInstant(),planned.single().at)
        assertEquals("Đã 1000 ngày · Bên nhau",planned.single().text)

        val after9=day1000.atTime(9,1).atZone(zone).toInstant()
        val next=ReminderPlanner.nextAll(listOf(event),after9,zone)
        assertEquals(1,next.size)
        assertEquals(start.plusYears(3).atTime(9,0).atZone(zone).toInstant(),next.single().at)
        assertEquals("Kỷ niệm 3 năm · Bên nhau",next.single().text)
    }

    @Test fun codecShareAndEditorVisibilityWorkForMilestones() {
        val event=Event(9,"Kỷ niệm",LocalDate.of(2025,5,1),milestones=true)
        val encoded=EventCodec.encode(event)
        assertTrue(encoded.getBoolean("milestones"))
        assertEquals(event,EventCodec.decode(encoded))
        assertTrue(EventShare.decodePayload(EventShare.payload(event)).milestones)
        val legacy=JSONObject(encoded.toString()).apply { remove("milestones") }
        assertFalse(EventCodec.decode(legacy).milestones)

        val store=EventStore(context)
        val futureZero=store.save(Event(0,"Hạn chót",LocalDate.now().plusDays(10),after=AfterPolicy.ZERO))
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",futureZero.id)).setup().use { c ->
            c.get().window.decorView.findViewWithTag<View>("editor_row_reminders").performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            val sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
            assertNull("Milestone toggle hidden for future ZERO event",sheet.findViewWithTag<View>("editor_toggle_milestones"))
        }
        val pastEvent=store.save(Event(0,"Ngày cũ",LocalDate.now().minusDays(20),after=AfterPolicy.ZERO))
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",pastEvent.id)).setup().use { c ->
            c.get().window.decorView.findViewWithTag<View>("editor_row_reminders").performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            val sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
            val toggle=sheet.findViewWithTag<View>("editor_toggle_milestones")
            assertNotNull(toggle)
            assertEquals(View.VISIBLE,toggle.visibility)
        }
    }
    /** Q-209: couples count the day they met as day 1. */
    @Test fun theFirstDayCountsWhenAskedTo() {
        val met=java.time.LocalDate.of(2026,9,15);val zone=java.time.ZoneId.of("Asia/Ho_Chi_Minh")
        fun clock(day:java.time.LocalDate)=java.time.Clock.fixed(day.atTime(10,0).atZone(zone).toInstant(),zone)
        val plain=Event(1,"Bên nhau",met,zoneId=zone.id);val first=plain.copy(after=AfterPolicy.FIRST_DAY)
        assertEquals(1L,kotlin.math.abs(Countdown.countedDays(plain,clock(met.plusDays(1)))))
        assertEquals(2L,kotlin.math.abs(Countdown.countedDays(first,clock(met.plusDays(1)))))
        assertEquals(0L,Countdown.countedDays(first,clock(met)))
        assertEquals("Before the day nothing changes",5L,Countdown.countedDays(first,clock(met.minusDays(5))))
        assertEquals(met.plusDays(100),Milestones.next(met,met.plusDays(3)).date)
        assertEquals(met.plusDays(99),Milestones.next(met,met.plusDays(3),true).date)
        assertEquals(met.plusDays(199),Milestones.next(met,met.plusDays(100),true).date)
        // Years later it still says the day, not "3 years".
        val later=Countdown.components(first,clock(met.plusDays(1204)))
        assertEquals(listOf(1205L),later.map { it.value });assertEquals(listOf(CountUnit.DAYS),later.map { it.unit })
        assertEquals(AfterPolicy.FIRST_DAY,EventCodec.decode(EventCodec.encode(first)).after)
    }
}
