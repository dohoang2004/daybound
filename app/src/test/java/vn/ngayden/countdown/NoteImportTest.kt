package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import org.junit.Assert.*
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class NoteImportTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val today=LocalDate.of(2026,12,23)
    private fun views(v:View):List<View> = listOf(v)+((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } } ?: emptyList())
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700)) }
    private val text="☐ Đặt vé tàu 26/12\n☑ Xin nghỉ phép\n☐ Mua quà, hạn 28/12\n☐ Dọn nhà"

    @Test fun oneEventForEachOpenTask() {
        val note=NoteImport.read(text,"Về quê",today)
        val end=NoteImport.deadline(note,today)
        assertEquals(LocalDate.of(2026,12,28),end)
        val events=NoteImport.separate(note,today,end)
        assertEquals(listOf("Đặt vé tàu","Mua quà","Dọn nhà"),events.map { it.title })
        assertEquals(listOf(26,28,28),events.map { it.date.dayOfMonth })
        assertTrue(events.all { it.notes=="Về quê" && it.startDate==today })
    }
    @Test fun oneEventWithAPlanInside() {
        val note=NoteImport.read(text,"Về quê",today)
        val event=NoteImport.together(note,today,LocalDate.of(2026,12,30))
        assertEquals("Về quê",event.title);assertEquals(LocalDate.of(2026,12,30),event.date)
        assertEquals(4,event.checklist.size);assertEquals(1,event.checklist.count { it.done })
        assertTrue(StudyPlan.isStudyPlan(event.checklist))
        assertNotNull(StudyPlan.status(event.checklist,today))
    }
    @Test fun sharedListIsReviewedBeforeItIsSaved() {
        EventStore(context).setLanguage("vi");Lang.load(context)
        val intent=Intent(Intent.ACTION_SEND).setClass(context,SharedEventImportActivity::class.java).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT,"Về quê").putExtra(Intent.EXTRA_TEXT,"☐ Đặt vé tàu\n☑ Xin nghỉ phép\n☐ Mua quà")
        val before=EventStore(context).events().map { it.id }
        Robolectric.buildActivity(SharedEventImportActivity::class.java,intent).setup().use {
            settle()
            val root=ShadowDialog.getLatestDialog().window!!.decorView
            val boxes=views(root).filterIsInstance<CheckBox>()
            assertEquals(listOf(true,false,true),boxes.map { it.isChecked })
            assertEquals(before.size,EventStore(context).events().size)
            val done=root.findViewWithTag<Button>("reference_done")
            assertEquals("Thêm (2)",done.text.toString())
            done.performClick();settle()
            val saved=EventStore(context).events().filter { it.id !in before }
            assertEquals(setOf("Đặt vé tàu","Mua quà"),saved.map { it.title }.toSet())
            assertEquals(LocalDate.now().plusDays(7),saved.maxOf { it.date })
        }
    }
    @Test fun selectedWordsWithoutATaskExplainThemselves() {
        val intent=Intent(Intent.ACTION_PROCESS_TEXT).setClass(context,SharedEventImportActivity::class.java).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT,"---")
        val before=EventStore(context).events().size
        Robolectric.buildActivity(SharedEventImportActivity::class.java,intent).setup().use {
            settle()
            assertTrue(views(ShadowDialog.getLatestDialog().window!!.decorView).filterIsInstance<TextView>().any { it.text.toString().isNotBlank() })
            assertEquals(before,EventStore(context).events().size)
        }
    }
}
