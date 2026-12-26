package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.*

/** BL-38: what the app says about an event of several days. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w363dp-h792dp-xxhdpi")
class SeveralDaysUiTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val zone=ZoneId.systemDefault()
    private val trip=Event(7,"Đà Lạt",LocalDate.of(2027,1,1),lasts=4,startDate=LocalDate.of(2026,12,22),display=DisplayMode.LIVE)
    private fun at(day:String,time:String="10:00")=Clock.fixed(LocalDateTime.parse("${day}T$time").atZone(zone).toInstant(),zone)
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle()=shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
    @Before fun clean() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit();EventStore(context).setLanguage("vi");Lang.load(context) }
    @After fun close() { ReferenceUi.closeSheets() }

    @Test fun theWordsFollowTheTrip() {
        val plain=trip.copy(display=DisplayMode.AUTO)
        fun line(day:String)=Countdown.shortDate(plain,at(day))
        fun big(day:String)=Countdown.counter(trip,at(day)).let { it.number to it.unit }
        assertEquals("T6 01/01 – 05/01",line("2026-12-25"));assertEquals("Ngày mai – 05/01",line("2026-12-31"))
        assertEquals("Ngày thứ 2, tới T3 05/01",line("2027-01-02"));assertEquals("T6 01/01 – 05/01",line("2027-01-05"));assertEquals("T6 01/01 – 05/01",line("2027-01-09"))
        assertEquals("Ngày đầu, tới T3 05/01",Countdown.shortDate(plain.copy(time=LocalTime.of(8,0)),at("2027-01-01")));assertEquals("T6 01/01 – 05/01 · 08:00",Countdown.shortDate(plain.copy(time=LocalTime.of(8,0)),at("2026-12-25")))
        assertEquals("Whole days, also when it counted by the second before","3" to "ngày nữa",big("2027-01-02"));assertEquals("Ngày cuối" to "Hôm nay",big("2027-01-05"))
        assertEquals("Ngày cuối",Countdown.todayWord(trip,at("2027-01-05")));assertEquals("Hôm nay",Countdown.todayWord(trip,at("2027-01-01")))
        assertEquals(listOf(null,null,2 to 5,5 to 5,null),listOf("2026-12-31","2027-01-01","2027-01-02","2027-01-05","2027-01-06").map { Countdown.under(plain,at(it)) })
        assertEquals("T6 01/01",Countdown.shortDate(plain.copy(lasts=0),at("2026-12-25")))
        for(day in listOf("2026-12-25","2027-01-02","2027-01-05","2027-01-09")) assertTrue(NoteExport.text(plain,LocalDate.parse(day)).contains("01/01/2027 – 05/01/2027"))
    }
    @Test fun widgetsCountTheDaysLeft() {
        fun count(day:String)=WidgetRenderer.posterCount(trip,at(day)).let { Triple(it.value,it.unit,it.ends) }
        assertEquals(Triple("3","ngày",null),count("2027-01-02"));assertEquals("Not 14 hours",Triple("1","ngày",null),count("2027-01-04"));assertEquals(Triple("Ngày cuối","",null),count("2027-01-05"))
        assertFalse("Days need no waking every minute",WidgetEngine.needsMinuteTick(trip,at("2027-01-04")));assertTrue(WidgetEngine.needsMinuteTick(trip,at("2026-12-31")))
        val texts=WidgetRenderer.posterText(WidgetRenderer.plan(listOf(trip),180f,180f,WidgetConfig(theme=WidgetTheme.NIGHT)),180f,180f,false,at("2027-01-02")).map { it.text }
        assertTrue(texts.toString(),"3" in texts && texts.any { it.contains("5/1") || it.contains("05/01") })
    }
    @Test fun ringsForTheFirstDayAndOnceMoreForTheLast() {
        val e=trip.copy(notify=true,reminders=listOf(86_400L,604_800L))
        fun after(day:String,time:String="10:00")=ReminderPlanner.nextAll(listOf(e),at(day,time).instant(),zone).map { it.at.atZone(zone).toLocalDateTime().toString() to it.offset }
        assertEquals(listOf("2026-12-31T09:00" to 86_400L,"2027-01-01T09:00" to 0L,"2027-01-05T09:00" to ReminderPlanner.LAST_DAY),after("2026-12-25"))
        assertEquals("Nothing counts down to the end but its own morning",listOf("2027-01-05T09:00" to ReminderPlanner.LAST_DAY),after("2027-01-01"));assertTrue(after("2027-01-05").isEmpty())
        val card=ReminderPlanner.nextAll(listOf(e),at("2027-01-02").instant(),zone).single();assertNotNull("10 more minutes",ReminderPlanner.again(listOf(e),card.card,at("2027-01-05").instant(),zone))
        assertNull(ReminderPlanner.liveWindow(e.copy(liveLastDay=true),at("2027-01-02").instant(),zone))
        assertTrue(ArrivalMoment.due(e,at("2027-01-01")));assertFalse("Only the first day is the day",ArrivalMoment.due(e,at("2027-01-05")))
        val yearly=e.copy(repeat=RepeatUnit.YEARS,reminders=emptyList())
        assertEquals(listOf(LocalDate.of(2028,1,1),LocalDate.of(2028,1,5)),ReminderPlanner.nextAll(listOf(yearly),at("2027-01-06").instant(),zone).map { it.at.atZone(zone).toLocalDate() })
    }
    @Test fun aMonthShowsEveryDayOfIt() {
        fun days(month:Int,e:Event)=MonthSheet.of(listOf(e),YearMonth.of(2027,month),at("2026-12-25")).keys.map { it.dayOfMonth }
        assertEquals(listOf(1,2,3,4,5),days(1,trip));assertEquals(emptyList<Int>(),days(2,trip))
        val over=trip.copy(date=LocalDate.of(2027,1,30));assertEquals(listOf(30,31),days(1,over));assertEquals(listOf(1,2,3),days(2,over));assertEquals(listOf(1,2,3),days(2,over.copy(repeat=RepeatUnit.YEARS)))
        assertEquals(listOf(4,5,11,12,18,19,25,26),days(1,trip.copy(date=LocalDate.of(2026,12,21),lasts=1,repeat=RepeatUnit.WEEKS)))
    }
    @Test fun keptInTheStoreAndNeverLongerThanItsRound() {
        val store=EventStore(context);assertEquals(4,store.save(trip).lasts);assertEquals(4,store.find(7)!!.lasts);assertFalse(EventCodec.encode(trip.copy(lasts=0)).has("lasts"))
        assertEquals(6,store.save(trip.copy(repeat=RepeatUnit.WEEKS,lasts=20)).lasts);assertEquals(0,store.save(trip.copy(repeat=RepeatUnit.DAYS)).lasts);assertEquals(0,Countdown.fit(trip.copy(repeat=RepeatUnit.HOURS)).lasts)
        assertEquals("Nothing else changes",trip,Countdown.fit(trip));assertEquals(0,store.newEvent().lasts)
        val today=LocalDate.now();val quick=QuickAdd.parse("Đà Lạt ${today.plusDays(3).let { "${it.dayOfMonth}/${it.monthValue}" }} - ${today.plusDays(6).let { "${it.dayOfMonth}/${it.monthValue}" }}")!!
        assertEquals(Triple("Đà Lạt",today.plusDays(3),3),Triple(quick.title,quick.date,quick.lasts))
    }
    @Test fun aTaskCanFallInTheMiddleOfTheTrip() {
        val today=LocalDate.now();val on=Event(9,"Đà Lạt",today.minusDays(1),lasts=4,checklist=listOf(StudyPlan.dated("Săn mây",today.plusDays(1),false,null),CheckItem("Mua quà")))
        assertEquals(listOf("Săn mây" to today.plusDays(1),"Mua quà" to today.plusDays(3)),StudyPlan.all(listOf(on)).map { it.name to it.day })
    }
    @Test fun theLastDayIsChosenInTheEditor() {
        val store=EventStore(context);val day=LocalDate.now().plusDays(20);val saved=store.save(Event(0,"Đà Lạt",day))
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)).setup().use { a ->
            settle();val root=a.get().window.decorView;val row=root.findViewWithTag<LineRow>("editor_row_end")
            assertTrue(row.isShown);assertEquals("Cùng ngày",row.value);row.performClick();settle()
            ShadowDialog.getLatestDialog().window!!.decorView.run {
                assertEquals("1 ngày",findViewWithTag<TextView>("date_sheet_summary_sub").text.toString())
                val before=views(this).filterIsInstance<Button>().find { it.contentDescription==Countdown.formatDate(day.minusDays(1)) };if(before!=null) assertFalse("Nothing ends before it begins",before.isEnabled)
                views(this).filterIsInstance<Button>().single { it.text.toString()=="5 ngày" }.performClick()
                assertEquals("5 ngày",findViewWithTag<TextView>("date_sheet_summary_sub").text.toString());findViewWithTag<View>("sheet_done").performClick()
            };settle()
            assertEquals("${Countdown.shortDate(day.plusDays(4))} · 5 ngày",row.value);root.findViewWithTag<View>("editor_save").performClick()
        }
        assertEquals(4,store.find(saved.id)!!.lasts)
    }
    @Test fun theHomePageSaysHowManyDaysAreLeft() {
        val store=EventStore(context);store.events().forEach { store.delete(it.id) };val today=LocalDate.now()
        val ev=store.save(Event(0,"Đà Lạt",today.minusDays(1),lasts=4,startDate=today.minusDays(9)))
        Robolectric.buildActivity(MainActivity::class.java).setup().use {
            settle();val root=it.get().window.decorView
            assertEquals("3",root.findViewWithTag<TextView>("home_hero_number").text.toString())
            assertTrue(root.findViewWithTag<TextView>("home_hero_subtitle").text.toString().contains("Ngày thứ 2, tới ${Countdown.shortDate(today.plusDays(3))}"))
        }
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,ev.id)).setup().use {
            settle();val text=it.get().window.decorView.findViewWithTag<TextView>("day_thread_today_text").text.toString()
            assertTrue("Expected waited % on day page, got '$text'",text.startsWith("Hôm nay · đã qua "))
        }
    }
}
