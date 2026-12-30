package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class QuickPicksTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun nextDateComputesNextTetAndNextNationalDay() {
        val tet=QuickPicks.all.first { it.key=="tet_am" }
        assertEquals(LocalDate.of(2027,2,6),QuickPicks.nextDate(tet,LocalDate.of(2026,2,18)))
        assertEquals(LocalDate.of(2026,2,17),QuickPicks.nextDate(tet,LocalDate.of(2026,2,17)))

        val quocKhanh=QuickPicks.all.first { it.key=="quoc_khanh" }
        assertEquals(LocalDate.of(2027,9,2),QuickPicks.nextDate(quocKhanh,LocalDate.of(2026,9,3)))
        assertEquals(LocalDate.of(2026,9,2),QuickPicks.nextDate(quocKhanh,LocalDate.of(2026,9,2)))

        // All QuickPick Vietnamese labels must have English translations.
        val missing=QuickPicks.all.map { it.vi }.filter { it !in Lang.EN }
        assertEquals("Missing EN for QuickPicks: $missing",emptyList<String>(),missing)
    }

    @Test fun pickingTemplateFillsDraftWithoutSavingToStoreAndHidesWhenEditing() {
        val store=EventStore(context)
        val beforeCount=store.events().size

        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            assertNotNull(views(decor).firstOrNull { it.tag=="editor_add_chips" })

            // Open holiday sheet and verify all 3 groups appear.
            views(decor).first { it.tag=="editor_quick_holidays" }.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val sheetRoot=ShadowDialog.getLatestDialog().window!!.decorView
            val sheetTexts=views(sheetRoot).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(tr("Nghỉ lễ chính thức") in sheetTexts)
            assertTrue(tr("Ngày khác") in sheetTexts)
            assertTrue(tr("Mẫu") in sheetTexts)

            // Pick Tet Nguyen Dan from sheet -> fills draft, does not save.
            views(sheetRoot).first { it.tag=="quick_pick_tet_am" }.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val titleInput=views(decor).filterIsInstance<EditText>().first()
            assertEquals("Tết Nguyên Đán",titleInput.text.toString())
            assertEquals(beforeCount,store.events().size)

            // Open sheet again and pick Birthday template -> fills draft, still does not save.
            views(decor).first { it.tag=="editor_quick_holidays" }.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val sheetRoot2=ShadowDialog.getLatestDialog().window!!.decorView
            views(sheetRoot2).first { it.tag=="quick_pick_birthday" }.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Sinh nhật",titleInput.text.toString())
            assertEquals(beforeCount,store.events().size)
        }

        // Existing event editor hides quick picks strip.
        val saved=store.save(Event(0,"Sự kiện đã lưu",LocalDate.now().plusDays(10)))
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val decor=controller.get().window.decorView
            assertNull(views(decor).firstOrNull { it.tag=="editor_quick_holidays" })
        }
    }

    /** Q-209: Decision 2308/QĐ-BGDĐT plans 11 and 12 June 2027. Once it has passed no old date is offered. */
    @Test fun theGraduationExamHasItsPlannedDayUntilItHasPassed() {
        val day=java.time.LocalDate.of(2027,6,11)
        assertEquals(java.time.DayOfWeek.FRIDAY,day.dayOfWeek)
        assertEquals(day,QuickPicks.graduation(java.time.LocalDate.of(2026,12,24)));assertEquals(day,QuickPicks.graduation(day));assertNull(QuickPicks.graduation(day.plusDays(1)))
    }
}
