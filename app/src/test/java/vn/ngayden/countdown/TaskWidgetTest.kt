package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Q-170: a day with tasks shows what to do next on its widget and in the morning summary. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TaskWidgetTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private val today=LocalDate.now()
    private fun item(day:LocalDate,title:String,done:Boolean=false)=CheckItem("%02d/%02d · %s".format(day.dayOfMonth,day.monthValue,title),done)
    private val trip=Event(7,"Đi Đà Lạt",today.plusDays(20),palette=2,startDate=today.minusDays(10),checklist=listOf(
        item(today.plusDays(9),"Xếp hành lý"),item(today.minusDays(2),"Đặt phòng"),item(today.minusDays(4),"Xin nghỉ phép",true),item(today,"Mua vé xe"),CheckItem("Không có ngày",false)))
    @Before fun reset() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit();EventStore(context).setLanguage("vi");Lang.load(context) }

    @Test fun openTasksComeSoonestFirstAndLateOnesSaySo() {
        val tasks=StudyPlan.open(trip,today)
        assertEquals(listOf("Đặt phòng","Mua vé xe","Xếp hành lý"),tasks.map { it.title })
        assertEquals(listOf("Trễ","Hôm nay","9"),tasks.map { WidgetRenderer.posterCount(it,java.time.Clock.systemDefaultZone()).value })
        assertTrue("every row opens the day it belongs to",tasks.all { it.id==trip.id })
    }

    @Test fun onlyAWidgetWithOneDayListsTasks() {
        val config=WidgetConfig(theme=WidgetTheme.NIGHT)
        assertEquals(4,WidgetEngine.withTasks(listOf(trip),config).size)
        assertEquals(2,WidgetEngine.withTasks(listOf(trip,trip.copy(id=8)),config).size)
        assertEquals(1,WidgetEngine.withTasks(listOf(trip.copy(checklist=emptyList())),config).size)
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.LEGACY)) for((w,h) in listOf(131f to 308f,198f to 134f,347f to 172f,202f to 221f,276f to 308f)) {
            val shown=WidgetEngine.withTasks(listOf(trip),config.copy(theme=theme))
            val slots=WidgetRenderer.plan(shown,w,h,config.copy(theme=theme),context).slots
            // Q-256: 3×2 scenic widget (198×134 @ 640dpi) has no list; Legacy keeps its old list.
            if(theme.scenic && w<300f && h<180f) assertEquals("$theme $w×$h (3×2 scenic has no list)",1,slots.size)
            else assertTrue("$theme $w×$h",slots.size>1)
            val image=WidgetRenderer.render(shown,w,h,config.copy(theme=theme),context)
            File("build/test-evidence/viec").apply { mkdirs() }.resolve("$theme-${w.toInt()}x${h.toInt()}.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
    }

    @Test fun morningSummaryNamesTheTasksOfTheDay() {
        val store=EventStore(context);store.setMorningSummary(true)
        val now=today.atTime(7,0).atZone(ZoneId.systemDefault()).toInstant()
        assertEquals("Hôm nay cần làm 2 việc" to "Đặt phòng, Mua vé xe",ReminderScheduler.summary(context,listOf(trip),now))
        // The next morning with a task that is due, not every morning for a late one.
        assertEquals(today.plusDays(9).atTime(7,0).atZone(ZoneId.systemDefault()).toInstant(),ReminderPlanner.nextSummary(listOf(trip),now,LocalTime.of(7,0),false))
        assertNull(ReminderPlanner.nextSummary(listOf(trip.copy(archived=true)),now,LocalTime.of(7,0),false))
        store.setMorningSummary(false)
        assertNull(ReminderScheduler.summary(context,listOf(trip),now))
    }
}
