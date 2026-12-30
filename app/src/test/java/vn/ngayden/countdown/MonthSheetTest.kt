package vn.ngayden.countdown

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MonthSheetTest {
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private val zone=ZoneId.of("Asia/Ho_Chi_Minh")
    private val clock=Clock.fixed(LocalDateTime.of(2026,12,24,9,0).atZone(zone).toInstant(),zone)
    private fun event(id:Long,title:String,date:LocalDate)=Event(id,title,date,zoneId=zone.id)

    @Test fun aMonthHoldsWhatFallsInIt() {
        val events=listOf(event(1,"Một lần",LocalDate.of(2026,12,30)),event(2,"Thêm ngày",LocalDate.of(2026,11,1)).copy(extraDates=listOf(LocalDate.of(2026,12,5))),
            event(3,"Hằng tuần",LocalDate.of(2026,12,1)).copy(repeat=RepeatUnit.WEEKS),event(4,"Hằng ngày",LocalDate.of(2026,12,1)).copy(repeat=RepeatUnit.DAYS),
            event(5,"Sinh nhật",LocalDate.of(1990,12,12)).copy(repeat=RepeatUnit.YEARS),event(6,"Tháng khác",LocalDate.of(2027,1,2)))
        val days=MonthSheet.of(events,YearMonth.of(2026,12),clock)
        fun of(title:String)=days.filterValues { l -> l.any { it.event.title==title } }.keys.map { it.dayOfMonth }.sorted()
        assertEquals(listOf(30),of("Một lần"));assertEquals(listOf(5),of("Thêm ngày"));assertEquals(listOf(1,8,15,22,29),of("Hằng tuần"))
        assertEquals("Every day would mark them all",1,of("Hằng ngày").size);assertEquals(listOf(12),of("Sinh nhật"));assertEquals(emptyList<Int>(),of("Tháng khác"))
        assertEquals(listOf(12),MonthSheet.of(events,YearMonth.of(2030,12),clock).filterValues { l -> l.any { it.event.title=="Sinh nhật" } }.keys.map { it.dayOfMonth })
    }
    @Test fun touchingADayShowsWhatIsOnIt() {
        val app=RuntimeEnvironment.getApplication();app.getSharedPreferences("ngayden_v1",0).edit().clear().commit()
        val store=EventStore(app);store.setLanguage("vi");Lang.load(app);store.events().forEach { store.delete(it.id) }
        val today=LocalDate.now();val day=if(today.dayOfMonth<20) today.plusDays(3) else today.minusDays(3)
        store.save(Event(0,"Về quê",day,palette=2));store.save(Event(0,"Thi IELTS",YearMonth.now().atEndOfMonth().plusDays(40),checklist=listOf(StudyPlan.dated("Nộp lệ phí",today))))
        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT,AppTheme.RAIN)) {
            store.setAppTheme(theme)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
                MainActivity::class.java.getDeclaredMethod("showMonth").apply { isAccessible=true }.invoke(controller.get())
                shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
                val root=ShadowDialog.getLatestDialog().window!!.decorView
                fun entries()=views(root).filterIsInstance<LineRow>().filter { it.tag=="month_entry" }.map { it.titleView.text.toString() }
                assertEquals(listOf("Nộp lệ phí"),entries())
                java.io.File(java.io.File("build/test-evidence/thang").apply { mkdirs() },"$theme.png").outputStream().use { out -> Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }.compress(Bitmap.CompressFormat.PNG,100,out) }
                views(root).first { it.tag=="month_day_$day" }.performClick();assertEquals(listOf("Về quê"),entries())
                val name=views(root).filterIsInstance<TextView>().first { it.tag=="month_heading" }.text.toString()
                views(root).first { it.tag=="month_next" }.performClick();assertNotEquals(name,views(root).filterIsInstance<TextView>().first { it.tag=="month_heading" }.text.toString())
                views(root).first { it.tag=="month_today" }.performClick();assertEquals(listOf("Nộp lệ phí"),entries())
            }
        }
    }

    @Test fun theExamButtonFillsInTheGraduationExam() {
        val app=RuntimeEnvironment.getApplication();app.getSharedPreferences("ngayden_v1",0).edit().clear().commit();EventStore(app).setLanguage("vi");Lang.load(app)
        val day=QuickPicks.graduation() ?: return
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
            val page=controller.get().window.decorView
            page.findViewWithTag<View>("editor_quick_holidays").performClick();shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            ShadowDialog.getLatestDialog().window!!.decorView.findViewWithTag<View>("quick_pick_exam").performClick();shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
            val menu=views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<TextView>()
            fun words()=menu.map { it.text.toString() }
            assertTrue("${words()}",words().any { it.startsWith("Tốt nghiệp THPT") } && "Vào lớp 10" in words() && "Kỳ thi khác" in words() && "Kế hoạch ôn" in words())
            var row:View=menu.first { it.text.startsWith("Tốt nghiệp THPT") };while(!row.hasOnClickListeners()) row=row.parent as View
            row.performClick();shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
            val event=EventEditorActivity::class.java.getDeclaredMethod("collect").apply { isAccessible=true }.invoke(controller.get()) as Event
            assertEquals("Thi tốt nghiệp THPT",event.title);assertEquals(day,event.date);assertTrue(event.notes,event.notes.startsWith("Ngày dự kiến"))
        }
    }
}
