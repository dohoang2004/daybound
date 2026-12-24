package vn.ngayden.countdown

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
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
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/** Q-232: tasks that come back, and tasks in the search. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class RepeatingTasksTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val store get()=EventStore(context)
    private val today=LocalDate.of(2026,12,25)
    private fun settle(ms:Long=1200) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun own(vararg items:CheckItem)=Event(Event.INBOX,"",LocalDate.of(2046,1,1),checklist=items.toList())
    private fun task(name:String,day:LocalDate,every:RepeatUnit,time:LocalTime?=null,done:Boolean=false)=StudyPlan.dated(name,day,done,time,year=true).copy(every=every)
    private fun days(event:Event)=event.checklist.filter { !it.done }.map { StudyPlan.due(it,event.date) }
    @After fun close() { ReferenceUi.closeSheets() }
    @Before fun reset() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit();store.setLanguage("vi");Lang.load(context);store.events().forEach { store.delete(it.id) } }

    @Test fun doneLeavesTheNextTimeBehindAndUndoneTakesItBack() {
        for((every,next) in listOf(RepeatUnit.DAYS to today.plusDays(1),RepeatUnit.WEEKS to today.plusDays(7),RepeatUnit.MONTHS to LocalDate.of(2027,1,25),RepeatUnit.YEARS to LocalDate.of(2027,12,25))) {
            val list=own(task("Uống thuốc",today,every,LocalTime.of(8,0)).copy(note="sau ăn"))
            val done=list.copy(checklist=StudyPlan.tick(list,0,true,today))
            assertEquals(2,done.checklist.size);assertEquals(listOf(next),days(done))
            done.checklist.first { !it.done }.let { assertEquals("sau ăn",it.note);assertEquals(every,it.every);assertEquals(LocalTime.of(8,0),StudyPlan.time(it)) }
            assertEquals(list.checklist,StudyPlan.tick(done,done.checklist.indexOfFirst { it.done },false,today))
        }
        val once=own(CheckItem("Mua hoa"));assertEquals(listOf(CheckItem("Mua hoa",true)),StudyPlan.tick(once,0,true,today))
    }
    @Test fun lateOnesGoOnAfterTodayAndTheListStaysShort() {
        val weekly=own(task("Báo cáo",today.minusDays(17),RepeatUnit.WEEKS));assertEquals(listOf(today.plusDays(4)),days(weekly.copy(checklist=StudyPlan.tick(weekly,0,true,today))))
        val early=own(task("Báo cáo",today.plusDays(2),RepeatUnit.WEEKS));assertEquals(listOf(today.plusDays(9)),days(early.copy(checklist=StudyPlan.tick(early,0,true,today))))
        var list=own(task("Tưới cây",today,RepeatUnit.DAYS))
        repeat(30) { n -> list=list.copy(checklist=StudyPlan.tick(list,list.checklist.indexOfFirst { !it.done },true,today.plusDays(n.toLong()))) }
        assertEquals("one behind, one ahead",2,list.checklist.size);assertEquals(listOf(today.plusDays(30)),days(list))
    }
    @Test fun anEventEndsItsTasks() {
        val day=LocalDate.now().plusDays(3);fun ticked(on:LocalDate)=Event(1,"Thi",day,checklist=listOf(StudyPlan.dated("Ôn từ vựng",on).copy(every=RepeatUnit.DAYS))).let { StudyPlan.tick(it,0,true) }
        assertEquals(2,ticked(LocalDate.now()).size);assertEquals(1,ticked(day).size)
    }
    @Test fun readsHowOftenFromTheSentence() {
        for((text,rest,every) in listOf(Triple("uống thuốc mỗi ngày 8h","uống thuốc 8h",RepeatUnit.DAYS),Triple("Hằng tuần dọn nhà","dọn nhà",RepeatUnit.WEEKS),Triple("nộp báo cáo mỗi thứ 6","nộp báo cáo thứ 6",RepeatUnit.WEEKS),
            Triple("đóng tiền nhà hàng tháng","đóng tiền nhà",RepeatUnit.MONTHS),Triple("uống thuốc hàng ngày 8h","uống thuốc 8h",RepeatUnit.DAYS),Triple("tập mỗi sáng 6h","tập sáng 6h",RepeatUnit.DAYS),Triple("call mom every sunday","call mom on sunday",RepeatUnit.WEEKS),Triple("họp mỗi t6","họp t6",RepeatUnit.WEEKS),Triple("pay rent every month","pay rent",RepeatUnit.MONTHS),Triple("giỗ ông hàng năm 14/7","giỗ ông 14/7",RepeatUnit.YEARS),Triple("standup daily 9:00","standup 9:00",RepeatUnit.DAYS)))
            assertEquals(text,rest to every,StudyPlan.every(text))
        for(text in listOf("giao hàng ngày mai","đặt hàng ngày 26/12","nhận hàng tuần sau","gọi khách 19:00","mỗi ngày","lấy hàng tháng này","giao hàng ngày kia","kiểm hàng ngày 5","nhập hàng tháng 12","đơn hàng năm 2027")) assertEquals(text,text to RepeatUnit.NONE,StudyPlan.every(text))
    }
    @Test fun quickAddUnderstandsItForEvents() {
        val friday=QuickAdd.parse("họp nhóm mỗi thứ 6 9h",today)!!
        assertEquals("Họp nhóm",friday.title.replaceFirstChar(Char::uppercase));assertEquals(java.time.DayOfWeek.FRIDAY,friday.date.dayOfWeek);assertEquals(LocalTime.of(9,0),friday.time);assertEquals(RepeatUnit.WEEKS,friday.repeat)
        fun on(text:String,hour:Int)=QuickAdd.parse(text,today,LocalTime.of(hour,0))!!.date // today is a Friday
        for(text in listOf("họp mỗi thứ 6 9h","meeting every friday 9:00")) { assertEquals(text,today,on(text,8));assertEquals(text,today.plusDays(7),on(text,10)) }
        assertEquals(today,on("dọn nhà mỗi thứ 6",23));assertEquals("only what comes back",today.plusDays(7),on("họp thứ 6 9h",8));assertEquals("a date says it itself",today.plusDays(7),on("họp hằng tuần 1/1",8))
        assertEquals(RepeatUnit.YEARS,QuickAdd.parse("sinh nhật mẹ 14/7 hằng năm",today)!!.repeat);assertEquals(RepeatUnit.NONE,QuickAdd.parse("họp mai 9h",today)!!.repeat)
        QuickAdd.parse("send the report every friday 9:00",today.plusDays(1))!!.let { assertEquals("send the report",it.title.lowercase());assertEquals(java.time.DayOfWeek.FRIDAY,it.date.dayOfWeek);assertEquals(RepeatUnit.WEEKS,it.repeat) }
        assertEquals(java.time.DayOfWeek.SUNDAY,QuickAdd.parse("call mom every sun",today)!!.date.dayOfWeek)
        assertTrue(QuickAdd.suggestionLabel(friday).endsWith("mỗi tuần"))
        assertEquals("a lunar day comes back by the moon",RepeatUnit.YEARS,QuickAdd.parse("giỗ ông 10/3 âm",today)!!.repeat)
        for(every in StudyPlan.EVERY.drop(1)) for(code in listOf("vi","en")) { store.setLanguage(code);Lang.load(context);assertEquals(every,StudyPlan.every("họp "+StudyPlan.everyName(every).lowercase()).second) }
    }
    @Test fun keptInStoreBackupAndCalendar() {
        val item=CheckItem("25/12 · Tưới cây",false,"hai ca nước",RepeatUnit.WEEKS)
        assertEquals(listOf(item),EventCodec.decodeChecklist(EventCodec.encodeChecklist(listOf(item))));assertEquals(listOf(item),Event.normalizeChecklist(listOf(item)))
        assertEquals("what older versions wrote",listOf(CheckItem("a",true,"b")),EventCodec.decodeChecklist(org.json.JSONArray("""[{"t":"a","d":true,"n":"b"}]""")))
        store.save(store.inbox().copy(checklist=listOf(item)));assertEquals(RepeatUnit.WEEKS,store.inbox().checklist.single().every)
    }
    @Test fun theSheetWritesOneTicksItAndShowsTheNext() {
        val a=Robolectric.buildActivity(MainActivity::class.java).setup().get();settle()
        var saved=emptyList<CheckItem>();TaskSheet.show(a,store.inbox(),typing=true) { saved=it };settle()
        val root=ShadowDialog.getLatestDialog().window!!.decorView;fun <T:View> v(tag:String)=root.findViewWithTag<T>(tag)
        v<EditText>("sheet_add").setText("uống thuốc mỗi ngày");settle();assertEquals("Mỗi ngày",v<TextView>("sheet_add_every").text.toString())
        v<View>("sheet_add_button").performClick();settle();assertEquals(RepeatUnit.DAYS,saved.single().every);assertEquals(LocalDate.now(),StudyPlan.due(saved.single(),store.inbox().date))
        assertEquals("Lặp lại",v<TextView>("sheet_add_every").text.toString())
        fun boxes()=views(root).filterIsInstance<CheckBox>().filter { it.isShown }
        assertTrue(boxes().single().text.toString().contains("mỗi ngày"))
        boxes().single().isChecked=true;settle();assertEquals(listOf(true,false),saved.map { it.done });assertEquals(listOf(true,false),boxes().map { it.isChecked })
        boxes()[1].isChecked=true;settle();assertEquals("the second tick leaves one behind",listOf(true,false),saved.map { it.done });assertEquals(2,boxes().size)
        boxes().first { it.isChecked }.isChecked=false;settle();assertEquals(listOf(false),saved.map { it.done });assertEquals(1,boxes().size)
    }
    @Test fun searchFindsTasksToo() {
        store.save(Event(0,"Đám cưới",LocalDate.now().plusDays(40),checklist=listOf(CheckItem("Thuê áo dài"),CheckItem("Đặt bánh",true))))
        store.save(store.inbox().copy(checklist=listOf(StudyPlan.dated("Gọi thợ điện",LocalDate.now().plusDays(1),year=true).copy(note="ổ cắm bếp"))))
        val a=Robolectric.buildActivity(MainActivity::class.java).setup().get();settle();val search=a.window.decorView.findViewWithTag<EditText>("home_search_input")
        fun hits(text:String):String { search.setText(text);settle();return a.window.decorView.findViewWithTag<View>("home_task_hits")?.let { views(it).filterIsInstance<TextView>().joinToString("|") { t -> t.text } }.orEmpty() }
        assertTrue(hits("thue ao").contains("Thuê áo dài"));assertNull(a.window.decorView.findViewWithTag<View>("home_no_match"))
        assertTrue(hits("ổ cắm").contains("Gọi thợ điện"));assertEquals("done is done","",hits("đặt bánh"));assertNotNull(a.window.decorView.findViewWithTag<View>("home_no_match"));assertEquals("",hits(""))
    }
}
