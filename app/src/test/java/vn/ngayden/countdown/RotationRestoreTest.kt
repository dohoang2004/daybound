package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.NumberPicker
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth

/** Slice 4-3 Part D: BUG-108 TaskSheet rotation restore across MainActivity, DayActivity, EventEditorActivity, plus editor Add/Detail rotation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RotationRestoreTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle(ms:Long=500) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
        SceneArt.clearCache()
        ShadowDialog.reset()
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    @After fun cleanup() {
        ReferenceUi.closeSheets()
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
        SceneArt.clearCache()
    }

    private fun fillTaskDraft(sheetRoot:View,text:String,note:String,pickDay:LocalDate,hour:Int,minute:Int,repeatLabel:String) {
        val input=sheetRoot.findViewWithTag<EditText>("sheet_add")
        val remark=sheetRoot.findViewWithTag<EditText>("sheet_add_note")
        input.requestFocus()
        input.setText(text)
        settle()
        remark.setText(note)
        // Pick date (advance month if pickDay crosses into next month)
        sheetRoot.findViewWithTag<View>("sheet_add_day").performClick();settle()
        val calRoot=ShadowDialog.getLatestDialog().window!!.decorView
        var guard=0
        while(calRoot.findViewWithTag<View>("calendar_$pickDay")==null && guard++<3) {
            views(calRoot).first { it.contentDescription==tr("Tháng sau") }.performClick()
        }
        calRoot.findViewWithTag<View>("calendar_$pickDay").performClick();settle()
        // Pick time
        sheetRoot.findViewWithTag<View>("sheet_add_time").performClick();settle()
        val timeRoot=ShadowDialog.getLatestDialog().window!!.decorView
        val wheels=views(timeRoot).filterIsInstance<NumberPicker>()
        wheels[0].value=hour;wheels[1].value=minute
        timeRoot.findViewWithTag<View>("sheet_done").performClick();settle()
        // Pick repeat
        sheetRoot.findViewWithTag<View>("sheet_add_every").performClick();settle()
        views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<LineRow>().first { it.title.startsWith(repeatLabel) }.performClick();settle()
    }

    private fun assertRestoredDraft(sheetRoot:View,text:String,note:String,pickDay:LocalDate,timeStr:String,repeatLabel:String) {
        assertEquals(text,sheetRoot.findViewWithTag<EditText>("sheet_add").text.toString())
        assertEquals(note,sheetRoot.findViewWithTag<EditText>("sheet_add_note").text.toString())
        assertEquals(View.VISIBLE,sheetRoot.findViewWithTag<View>("sheet_add_when").visibility)
        assertEquals(Countdown.shortDate(pickDay),sheetRoot.findViewWithTag<TextView>("sheet_add_day").text.toString())
        assertEquals(timeStr,sheetRoot.findViewWithTag<TextView>("sheet_add_time").text.toString())
        assertEquals(repeatLabel,sheetRoot.findViewWithTag<TextView>("sheet_add_every").text.toString())
    }

    @Test fun bug108TaskSheetFromTasksTabRestoresAllFieldsOnRotation() {
        val pickDay=LocalDate.now().plusDays(3)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            settle()
            val decor=controller.get().window.decorView
            // Switch to Tasks tab and tap +
            val tabBar=decor.findViewWithTag<ViewGroup>("tab_bar")
            tabBar.getChildAt(TabBar.TASKS).performClick();settle()
            (tabBar.parent as ViewGroup).getChildAt(1).performClick();settle()

            val sheet=ShadowDialog.getLatestDialog().window!!.decorView
            fillTaskDraft(sheet,"Gọi điện cho Lan","Nhớ hỏi địa chỉ",pickDay,19,30,tr("Mỗi ngày"))

            ShadowDialog.reset()
            controller.recreate();settle()

            val reopened=ShadowDialog.getLatestDialog()
            assertNotNull("TaskSheet must reopen after rotation",reopened)
            assertTrue(reopened.isShowing)
            val root=reopened.window!!.decorView
            assertRestoredDraft(root,"Gọi điện cho Lan","Nhớ hỏi địa chỉ",pickDay,"19:30",tr("Mỗi ngày"))
        }
    }

    @Test fun bug108TaskSheetFromDayActivityRestoresDraftAndCanSubmitAfterRotation() {
        val store=EventStore(context)
        val event=store.save(Event(0,"Đà Lạt",LocalDate.now().plusDays(12)))
        val pickDay=LocalDate.now().plusDays(4)

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,event.id)).setup().use { controller ->
            settle()
            controller.get().window.decorView.findViewWithTag<View>("day_action_tasks").performClick();settle()
            val sheet=ShadowDialog.getLatestDialog().window!!.decorView
            fillTaskDraft(sheet,"Đặt vé xe","Ghế tầng dưới",pickDay,8,15,tr("Mỗi tuần"))

            ShadowDialog.reset()
            controller.recreate();settle()

            val reopened=ShadowDialog.getLatestDialog()
            assertNotNull("TaskSheet on DayActivity must reopen after rotation",reopened)
            assertTrue(reopened.isShowing)
            val root=reopened.window!!.decorView
            assertRestoredDraft(root,"Đặt vé xe","Ghế tầng dưới",pickDay,"08:15",tr("Mỗi tuần"))

            // Submitting saves the task into the event.
            root.findViewWithTag<View>("sheet_add_button").performClick();settle()
            val savedItems=store.find(event.id)!!.checklist
            assertEquals(1,savedItems.size)
            assertEquals("Đặt vé xe",StudyPlan.stripPrefix(savedItems[0].text))
            assertEquals("Ghế tầng dưới",savedItems[0].note)
            assertEquals(RepeatUnit.WEEKS,savedItems[0].every)
        }
    }

    @Test fun bug108TaskSheetFromEditorRestoresDraftAndDismissedSheetDoesNotReopen() {
        val store=EventStore(context)
        val event=store.save(Event(0,"Sinh nhật",LocalDate.now().plusDays(15)))
        val pickDay=LocalDate.now().plusDays(5)

        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",event.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            settle()
            controller.get().window.decorView.findViewWithTag<View>("editor_row_tasks").performClick();settle()
            val sheet=ShadowDialog.getLatestDialog().window!!.decorView
            fillTaskDraft(sheet,"Đặt bánh kem","Ít ngọt",pickDay,15,0,tr("Mỗi tháng"))

            ShadowDialog.reset()
            controller.recreate();settle()

            val reopened=ShadowDialog.getLatestDialog()
            assertNotNull("TaskSheet on EventEditorActivity must reopen after rotation",reopened)
            assertTrue(reopened.isShowing)
            val root=reopened.window!!.decorView
            assertRestoredDraft(root,"Đặt bánh kem","Ít ngọt",pickDay,"15:00",tr("Mỗi tháng"))

            // Dismissing and rotating again must NOT reopen the sheet.
            reopened.dismiss();settle()
            ShadowDialog.reset()
            controller.recreate();settle()
            assertNull("Dismissed TaskSheet must stay closed after rotation",ShadowDialog.getLatestDialog())
        }
    }

    @Test fun editorAddAndDetailModesKeepTextSceneViewedMonthAndActiveSectionOnRotation() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            settle()
            val addDecor=controller.get().window.decorView
            addDecor.findViewWithTag<EditText>("editor_title_input").setText("Chuyến đi Sa Pa")
            // Advance viewed month by 2 months without picking a date in that month.
            val startMonth=YearMonth.from(LocalDate.now().plusDays(14))
            val targetMonth=startMonth.plusMonths(2)
            addDecor.findViewWithTag<View>("calendar_next_month").performClick()
            addDecor.findViewWithTag<View>("calendar_next_month").performClick()
            settle()

            // Rotate while on Add screen.
            controller.recreate();settle()
            val addAfter=controller.get().window.decorView
            assertNotNull("Must stay in Add mode after rotation",addAfter.findViewWithTag<View>("editor_inline_calendar"))
            assertEquals("Chuyến đi Sa Pa",addAfter.findViewWithTag<EditText>("editor_title_input").text.toString())
            assertEquals(targetMonth,addAfter.findViewWithTag<MonthCalendarView>("editor_inline_calendar").currentMonth)

            // Switch to Detail mode, pick manual scene SEA, and rotate.
            addAfter.findViewWithTag<View>("editor_more_toggle").performClick();settle()
            val detailBefore=controller.get().window.decorView
            detailBefore.findViewWithTag<View>("editor_scene_SEA").performClick();settle()

            controller.recreate();settle()
            val detailAfter=controller.get().window.decorView
            assertNotNull("Must stay in Detail mode after rotation",detailAfter.findViewWithTag<View>("editor_scene_strip"))
            assertEquals("Chuyến đi Sa Pa",detailAfter.findViewWithTag<EditText>("editor_title_input").text.toString())
            assertTrue("Chosen scene SEA must stay selected after rotation",detailAfter.findViewWithTag<View>("editor_scene_SEA").isSelected)

            // Return to Add mode -> viewed month is still preserved!
            detailAfter.findViewWithTag<View>("editor_close").performClick();settle()
            assertEquals(targetMonth,controller.get().window.decorView.findViewWithTag<MonthCalendarView>("editor_inline_calendar").currentMonth)
        }
    }
}
