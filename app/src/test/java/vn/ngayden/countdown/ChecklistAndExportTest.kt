package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import org.json.JSONObject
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
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class ChecklistAndExportTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun codecAndSharePreserveChecklistAndEnforceLimits() {
        val items=listOf(CheckItem("Đặt vé",true),CheckItem("Soạn hành lý",false))
        val event=Event(10,"Chuyến đi",LocalDate.of(2026,12,20),checklist=items)
        val encoded=EventCodec.encode(event)
        val arr=encoded.getJSONArray("checklist")
        assertEquals(2,arr.length())
        assertEquals("Đặt vé",arr.getJSONObject(0).getString("t"))
        assertTrue(arr.getJSONObject(0).getBoolean("d"))
        assertEquals(event,EventCodec.decode(encoded))
        assertEquals(items,EventShare.decodePayload(EventShare.payload(event)).checklist)

        val legacy=JSONObject(encoded.toString()).apply { remove("checklist") }
        assertTrue(EventCodec.decode(legacy).checklist.isEmpty())

        // Caps at 50 items and 200 chars each.
        val oversized=(1..60).map { CheckItem("a".repeat(250),it%2==0) }
        val normalized=Event.normalizeChecklist(oversized)
        assertEquals(50,normalized.size)
        assertTrue(normalized.all { it.text.length==200 })
    }

    @Test fun noteExportFormatsWithAndWithoutLocationAndPrioritizesKeep() {
        val today=LocalDate.of(2026,12,15)
        val withLoc=Event(
            1,"Du lịch Đà Lạt",LocalDate.of(2026,12,20),
            time=LocalTime.of(8,30),
            location="Đà Lạt, Lâm Đồng",
            notes="Đặt vé sớm",
            checklist=listOf(CheckItem("Mang áo khoác",false),CheckItem("Đặt phòng",true))
        )
        assertEquals(
            "Du lịch Đà Lạt\n20/12/2026, 08:30 · còn 5 ngày\n📍 Đà Lạt, Lâm Đồng\n\nĐặt vé sớm\n\n☐ Mang áo khoác\n☑ Đặt phòng",
            NoteExport.text(withLoc,today)
        )

        val withoutLoc=withLoc.copy(time=null,location="")
        assertEquals(
            "Du lịch Đà Lạt\n20/12/2026 · còn 5 ngày\n\nĐặt vé sớm\n\n☐ Mang áo khoác\n☑ Đặt phòng",
            NoteExport.text(withoutLoc,today)
        )

        // When Google Keep is installed, chooser includes Keep in EXTRA_INITIAL_INTENTS.
        val keepFilter=Intent(Intent.ACTION_SEND).apply { type="text/plain";setPackage(NoteExport.KEEP_PACKAGE) }
        val ri=ResolveInfo().apply { activityInfo=ActivityInfo().apply { packageName=NoteExport.KEEP_PACKAGE;name="KeepActivity" } }
        shadowOf(context.packageManager).addResolveInfoForIntent(keepFilter,ri)
        val chooser=NoteExport.sendIntent(context,withLoc,today)
        assertEquals(Intent.ACTION_CHOOSER,chooser.action)
        assertEquals(tr("Gửi ghi chú sang"),chooser.getStringExtra(Intent.EXTRA_TITLE))
        val initial=chooser.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS)
        assertNotNull(initial)
        assertEquals(1,initial!!.size)
        assertEquals(NoteExport.KEEP_PACKAGE,(initial[0] as Intent).`package`)
    }

    @Test fun tickingChecklistItemFromLongPressSheetSavesImmediatelyToStore() {
        val store=EventStore(context).apply { setAppTheme(AppTheme.DAWN);setHomeStyle(HomeStyle.CALENDAR) }
        store.events().forEach { store.delete(it.id) }
        val saved=store.save(Event(
            0,"Chuẩn bị thi",LocalDate.now().plusDays(7),
            checklist=listOf(CheckItem("Ôn đề cương",false),CheckItem("Chuẩn bị bút",true))
        ))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            val dateText=(views(root).first { it.tag=="calendar_sheet_date" } as TextView).text.toString()
            assertTrue("Expected 1/2 việc in '$dateText'",dateText.contains("1/2 việc"))

            val hero=views(root).first { it.tag=="calendar_hero_card" }
            assertTrue(hero.performLongClick())
            val menu=ReferenceUi.lastMenu!!
            views(menu.contentView).filterIsInstance<ReferenceRow>().first { it.text.toString().startsWith(tr("Việc cần làm")) }.performClick()
            shadowOf(Looper.getMainLooper()).idle()

            val sheetRoot=ShadowDialog.getLatestDialog().window!!.decorView
            views(sheetRoot).first { it.tag=="sheet_check_0" }.performClick()
            shadowOf(Looper.getMainLooper()).idle()

            val updated=store.events().single { it.id==saved.id }
            assertTrue(updated.checklist[0].done)
            assertTrue(updated.checklist[1].done)
            val updatedDateText=(views(controller.get().window.decorView).first { it.tag=="calendar_sheet_date" } as TextView).text.toString()
            assertTrue("Expected 2/2 việc in '$updatedDateText'",updatedDateText.contains("2/2 việc"))
        }
    }

    @Test fun tasksCanBeAddedAndDeletedInTheSheet() {
        val store=EventStore(context).apply { setAppTheme(AppTheme.DAWN);setHomeStyle(HomeStyle.CALENDAR) }
        store.events().forEach { store.delete(it.id) }
        val end=LocalDate.now().plusDays(7)
        val saved=store.save(Event(0,"Về quê",end))
        fun items()=store.events().single { it.id==saved.id }.checklist
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            fun idle()=shadowOf(Looper.getMainLooper()).idle()
            fun menu(label:String) { views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<ReferenceRow>().first { it.text.toString().startsWith(tr(label)) }.performClick();idle() }
            // A day without tasks offers the sheet too.
            assertTrue(views(controller.get().window.decorView).first { it.tag=="calendar_hero_card" }.performLongClick());menu("Việc cần làm")
            val sheet=ShadowDialog.getLatestDialog().window!!.decorView
            fun type(text:String) { (views(sheet).first { it.tag=="sheet_add" } as EditText).apply { setText(text);onEditorAction(EditorInfo.IME_ACTION_DONE) };idle() }
            type("Dọn nhà");type("Mua quà ngày mai")
            // Soonest first; a task without a day is due on the day itself.
            assertEquals(listOf("Mua quà" to LocalDate.now().plusDays(1),"Dọn nhà" to end),items().map { StudyPlan.stripPrefix(it.text) to StudyPlan.due(it,end) })
            assertEquals("",(views(sheet).first { it.tag=="sheet_add" } as EditText).text.toString());type("  ")
            views(sheet).first { it.tag=="sheet_check_1" }.performClick();idle()
            assertEquals(listOf(false,true),items().map { it.done })
            assertTrue(views(sheet).first { it.tag=="sheet_check_0" }.performLongClick());menu("Xóa")
            assertEquals(listOf(true),items().map { it.done });assertEquals("Dọn nhà",StudyPlan.stripPrefix(items()[0].text))
        }
    }

    @Test fun tasksOfTheEditorAreSavedWithTheEvent() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get();val decor=activity.window.decorView
            fun idle()=shadowOf(Looper.getMainLooper()).idle()
            views(decor).filterIsInstance<EditText>().first().setText("Việc hôm nay")
            views(decor).first { it.tag=="editor_row_tasks" }.performClick();idle()
            val sheet=ShadowDialog.getLatestDialog().window!!.decorView
            val input=views(sheet).first { it.tag=="sheet_add" } as EditText
            input.setText("Mua vé");views(sheet).first { it.tag=="sheet_add_button" }.performClick();idle()
            views(sheet).first { it.tag=="sheet_check_0" }.performClick();idle()
            // What is typed but not entered yet is not lost.
            input.setText("Đặt xe");views(sheet).first { it.tag=="reference_done" }.performClick();idle()
            assertEquals("1/2 việc",(views(decor).first { it.tag=="editor_row_tasks" } as LineRow).value)

            views(decor).first { it.tag=="editor_send_notes" }.performClick()
            assertEquals(Intent.ACTION_CHOOSER,shadowOf(activity).nextStartedActivity.action)
            views(decor).first { it.tag=="editor_save" }.performClick()
            val saved=EventStore(context).events().single { it.title=="Việc hôm nay" }
            assertEquals(listOf("Mua vé" to true,"Đặt xe" to false),saved.checklist.map { StudyPlan.stripPrefix(it.text) to it.done })
        }
    }
}
