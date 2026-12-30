package vn.ngayden.countdown

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** BL-26, BL-27, BL-28 and BUG-100. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w363dp-h792dp-xxhdpi")
class RemindersTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val zone=ZoneId.systemDefault();private val day=LocalDate.now().plusDays(20)
    private val week=604800L
    private fun at(date:LocalDate,hour:Int,minute:Int=0)=date.atTime(hour,minute).atZone(zone).toInstant()
    private fun settle(ms:Long=700)=shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))
    @Before fun clean() {
        for(name in listOf("ngayden_v1","reminder_delivery")) context.getSharedPreferences(name,Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi");Lang.load(context);shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        EventStore(context).setMorningSummary(false) // around seven in the morning it would ring among the cards counted here
    }

    @Test fun anAllDayEventRingsAtItsOwnHour() {
        val event=Event(1,"Giỗ ông",day,notify=true,reminders=listOf(week))
        assertEquals(listOf(at(day.minusDays(7),9),at(day,9)),ReminderPlanner.nextAll(listOf(event),Instant.now()).map { it.at })
        val evening=event.copy(remindAt=LocalTime.of(20,30))
        assertEquals(listOf(at(day.minusDays(7),20,30),at(day,20,30)),ReminderPlanner.nextAll(listOf(evening),Instant.now()).map { it.at })
        assertEquals(LocalTime.of(20,30),EventCodec.decode(EventCodec.encode(evening)).remindAt);assertNull(EventCodec.decode(EventCodec.encode(event)).remindAt)
    }
    /** BUG-104: on a new phone the restored reminders had no leave to ring, and nobody said so. */
    @Test fun restoringAsksForLeaveToRing() {
        val app=RuntimeEnvironment.getApplication();shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        fun asked(notify:Boolean):List<String> {
            EventStore(context).events().forEach { EventStore(context).delete(it.id) }
            val file=java.io.File(context.cacheDir,"nhac-$notify.json").apply { writeText(BackupArchive.export(context,listOf(Event(1,"Giỗ ông",day,notify=notify)))) }
            return Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
                settle();MainActivity::class.java.getDeclaredMethod("onActivityResult",Int::class.java,Int::class.java,Intent::class.java).apply { isAccessible=true }
                    .invoke(c.get(),62,android.app.Activity.RESULT_OK,Intent().setData(android.net.Uri.fromFile(file)))
                for(i in 0 until 40) { settle(50);if(EventStore(context).events().isNotEmpty()) break;Thread.sleep(25) }
                settle();assertEquals(1,EventStore(context).events().size)
                shadowOf(c.get()).lastRequestedPermission?.requestedPermissions?.toList().orEmpty()
            }
        }
        assertEquals(emptyList<String>(),asked(false));assertEquals(listOf(android.Manifest.permission.POST_NOTIFICATIONS),asked(true))
    }
    @Test fun theLineAndTheRowSayWhenItRings() {
        val event=Event(1,"Giỗ ông",day,reminders=listOf(week));val before=day.minusDays(7)
        assertEquals("Báo 9:00 ngày ${before.dayOfMonth}/${before.monthValue} và ${day.dayOfMonth}/${day.monthValue}",Sheets.remindersLine(event,event.reminders,null))
        assertEquals("Báo 20:00 ngày ${day.dayOfMonth}/${day.monthValue}",Sheets.remindersLine(event,emptyList(),LocalTime.of(20,0)))
        assertEquals("Báo 18:30 ${day.dayOfMonth}/${day.monthValue} và 19:00 ${day.dayOfMonth}/${day.monthValue}",Sheets.remindersLine(event.copy(time=LocalTime.of(19,0)),listOf(1800L),null))
        assertEquals("Báo 9:00 đúng ngày và trước 1 tuần",Sheets.remindersLine(null,listOf(week),null))
        assertEquals("9:00 · 1 tuần",Sheets.remindersName(event));assertEquals("Đúng giờ",Sheets.remindersName(event.copy(time=LocalTime.NOON,reminders=emptyList())))
    }
    @Test fun nothingCanBeSetThatWouldNeverRing() {
        val store=EventStore(context);val quiet=store.save(Event(0,"Hẹn",day,notify=false));val forgotten=store.save(Event(0,"Hẹn cũ",day,notify=false,reminders=listOf(week)))
        fun open(id:Long,work:(View)->Unit)=Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",id)).setup().use { settle();work(it.get().window.decorView) }
        open(quiet.id) { root ->
            val row=root.findViewWithTag<LineRow>("editor_row_reminders");assertEquals("Tắt",row.value)
            row.performClick();settle()
            val sheet=ShadowDialog.getLatestDialog().window!!.decorView
            assertEquals(View.GONE,(sheet.findViewWithTag<View>("reminder_picks").parent as View).parent.let { (it as View).visibility })
            sheet.findViewWithTag<View>("editor_toggle_notify").performClick();settle()
            assertEquals(View.VISIBLE,(sheet.findViewWithTag<View>("reminder_picks").parent as View).parent.let { (it as View).visibility })
            sheet.findViewWithTag<View>("sheet_done").performClick();settle()
            assertEquals("09:00",row.value)
        }
        open(forgotten.id) { root ->
            val row=root.findViewWithTag<LineRow>("editor_row_reminders");assertEquals("Tắt",row.value)
            row.performClick();settle()
            val sheet=ShadowDialog.getLatestDialog().window!!.decorView
            sheet.findViewWithTag<View>("editor_toggle_notify").performClick();settle()
            sheet.findViewWithTag<View>("sheet_done").performClick();settle()
            root.findViewWithTag<View>("editor_save").performClick()
        }
        store.events().single { it.id==forgotten.id }.let { assertTrue(it.notify);assertEquals(listOf(week),it.reminders) }
    }
    @Test fun anotherHourAndAnotherDistanceAreKept() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { main ->
            var kept:Pair<List<Long>,LocalTime?>?=null
            fun top()=ShadowDialog.getLatestDialog().window!!.decorView
            fun word(root:View,text:String):TextView { val out=ArrayList<View>();root.findViewsWithText(out,text,View.FIND_VIEWS_WITH_TEXT);return out.filterIsInstance<TextView>().first { it.text.toString()==text } }
            Sheets.reminders(main.get(),Event(1,"Thi",day),emptyList(),null) { offsets,at -> kept=offsets to at };settle()
            val sheet=top();word(sheet,"Khác…").performClick();settle()
            val own=top();assertEquals("Trước 10 ngày",own.findViewWithTag<TextView>("sheet_result").text.toString());own.findViewWithTag<View>("sheet_done").performClick();settle()
            assertTrue(word(sheet,"10 ngày").isSelected);word(sheet,"20:00").performClick();settle()
            assertEquals("Báo 20:00 ngày ${day.minusDays(10).run { "$dayOfMonth/$monthValue" }} và ${day.dayOfMonth}/${day.monthValue}",sheet.findViewWithTag<TextView>("sheet_result").text.toString())
            sheet.findViewWithTag<View>("sheet_done").performClick();settle();assertEquals(listOf(864000L) to LocalTime.of(20,0),kept)
        }
    }

    private val manager get()=context.getSystemService(NotificationManager::class.java)
    private fun ring(task:Boolean):Notification {
        val store=EventStore(context);val past=Instant.now().minusSeconds(60).atZone(zone)
        if(task) store.save(store.inbox().copy(checklist=listOf(StudyPlan.dated("Gọi Lan",past.toLocalDate(),false,past.toLocalTime().withSecond(0).withNano(0),year=true)))) else store.save(Event(0,"Họp",past.toLocalDate(),time=past.toLocalTime().withSecond(0).withNano(0),notify=true))
        context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE).edit().putLong("checked",System.currentTimeMillis()-600_000L).commit()
        ReminderScheduler.dispatch(context);return manager.activeNotifications.single().notification
    }
    private fun later(card:Notification,name:String) { val action=card.actions.single { it.title.toString()==name };ReminderReceiver().onReceive(context,shadowOf(action.actionIntent).savedIntent);Lanes.reminders.submit {}.get() }
    @Test fun aCardPutOffRingsAgainOnceAndStaysTheSameCard() {
        for(task in listOf(false,true)) {
            clean();manager.cancelAll();val card=ring(task);val shown=manager.activeNotifications.single().id
            later(card,"10 phút nữa");assertEquals("Gone until then",0,manager.activeNotifications.size)
            val next=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE).getLong("next",0L)
            assertTrue("in ten minutes: ${next-System.currentTimeMillis()}",next-System.currentTimeMillis() in 590_000L..601_000L)
            // Ten minutes later.
            val prefs=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE)
            prefs.edit().putStringSet("snoozed",prefs.getStringSet("snoozed",emptySet())!!.map { "${System.currentTimeMillis()-1000L} "+it.substringAfter(' ') }.toSet()).commit()
            ReminderScheduler.dispatch(context);assertEquals(shown,manager.activeNotifications.single().id)
            manager.cancelAll();ReminderScheduler.dispatch(context);assertEquals("Only once",0,manager.activeNotifications.size)
        }
    }
    @Test fun aTaskDoneInTheMeantimeDoesNotRingAgain() {
        later(ring(true),"1 giờ nữa");val store=EventStore(context);store.save(store.inbox().let { box -> box.copy(checklist=box.checklist.map { it.copy(done=true) }) })
        val prefs=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE)
        prefs.edit().putStringSet("snoozed",prefs.getStringSet("snoozed",emptySet())!!.map { "${System.currentTimeMillis()-1000L} "+it.substringAfter(' ') }.toSet()).commit()
        ReminderScheduler.dispatch(context);assertEquals(0,manager.activeNotifications.size)
    }
}
