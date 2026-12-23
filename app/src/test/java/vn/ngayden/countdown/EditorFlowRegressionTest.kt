package vn.ngayden.countdown

import android.app.Dialog
import android.content.Context
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class EditorFlowRegressionTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun click(root:View,label:String) = views(root).first {
        (it is Button && it.text.toString().startsWith(label)) ||
            (it is ReferenceRow && it.text.toString().startsWith(label)) ||
            (it is LineRow && it.title.startsWith(label))
    }.performClick()
    private fun dialog():Dialog { shadowOf(Looper.getMainLooper()).idle();return ShadowDialog.getLatestDialog() }
    private fun root(dialog:Dialog)=dialog.window!!.decorView
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350)) }
    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit() }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun longEventNameWrapsInTheEditorAndSurvivesSaving() {
        val title="Chốt hồ sơ và gửi bản tổng kết cho nhóm trước ngày chuyển sang giai đoạn thiết kế và kiểm thử trên điện thoại"
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            val input=views(decor).filterIsInstance<EditText>().first()
            input.setText(title)
            decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1179,2556)
            assertTrue("The ${input.width}px title field has ${input.lineCount} lines",input.lineCount>=2)
            assertEquals(title,input.text.toString())
            views(decor).first { it.tag=="editor_save" }.performClick()
            assertTrue(EventStore(context).events().any { it.title==title })
        }
    }

    @Test fun dateAndExtraDatesUseMonthGridAndOnlyApplyAfterConfirmation() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            views(decor).filterIsInstance<EditText>().first().setText("Các ngày đã chọn")
            val initial=LocalDate.now().plusDays(14)
            views(decor).first { it.tag=="editor_row_date" }.performClick()
            var calendar=root(dialog())
            assertTrue(views(calendar).none { it is NumberPicker })
            val heading=views(calendar).first { it.contentDescription=="Chọn tháng và năm" }
            heading.performClick();assertTrue(views(calendar).any { it is NumberPicker && it.isShown }) // one tap opens the wheels
            heading.performClick();assertTrue(views(calendar).none { it is NumberPicker && it.isShown })
            views(calendar).first { it.contentDescription=="Tháng sau" }.performClick()
            val chosen=initial.plusMonths(1).withDayOfMonth(12)
            calendar.findViewWithTag<View>("calendar_$chosen").performClick()
            calendar.findViewWithTag<View>("sheet_done").performClick() // confirms selected date
            settle()
            views(decor).first { it.tag=="editor_more_toggle" }.performClick()
            views(decor).first { it.tag=="editor_row_extra_dates" }.performClick()
            click(root(dialog()),"Các mốc ngày bổ sung")
            calendar=root(dialog())
            val extra=chosen.withDayOfMonth(20)
            calendar.findViewWithTag<View>("calendar_$extra").performClick()
            click(calendar,"Áp dụng")
            settle()
            views(decor).first { it.tag=="editor_row_date" }.performClick()
            val cancelSheet=root(dialog())
            cancelSheet.findViewWithTag<View>("calendar_${chosen.withDayOfMonth(18)}").performClick()
            cancelSheet.findViewWithTag<View>("sheet_cancel").performClick() // cancel restores previous date
            settle()
            val slider=views(decor).filterIsInstance<Switch>().first { it.tag=="editor_toggle_time" }
            assertTrue(slider.switchMinWidth>=50*context.resources.displayMetrics.density)
            slider.performClick()
            assertTrue(slider.isChecked)
            views(decor).first { it.tag=="editor_save" }.performClick()
            val event=EventStore(context).events().single { it.title=="Các ngày đã chọn" }
            assertEquals(chosen,event.date)
            assertEquals(listOf(extra),event.extraDates)
            assertNotNull(event.time)
        }
    }

    @Test fun horizontalPreviewAndUnsavedTextSurviveRecreationAndCancelDoesNotSave() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get();val decor=activity.window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY));decor.layout(0,0,1179,2556)
            views(decor).filterIsInstance<EditText>().first().setText("Bản nháp chưa lưu")
            views(decor).first { it.tag=="editor_row_widget_bg" }.performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).first { it.tag=="editor_wbg_DAY" }.performClick();settle()
            assertEquals(WidgetTheme.DAY.label,(views(decor).first { it.tag=="editor_row_widget_bg" } as LineRow).value)
            controller.recreate()
            val recreated=controller.get().window.decorView
            assertEquals("Bản nháp chưa lưu",views(recreated).filterIsInstance<EditText>().first().text.toString())
            assertEquals(WidgetTheme.DAY.label,(views(recreated).first { it.tag=="editor_row_widget_bg" } as LineRow).value)
            views(recreated).first { it.tag=="editor_close" }.performClick()
            assertFalse(EventStore(context).events().any { it.title=="Bản nháp chưa lưu" })
        }
    }

    @Test fun repeatCustomAndIndependentUnitSwitchesAreSavedAfterRecreation() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            views(decor).filterIsInstance<EditText>().first().setText("Lịch có định dạng riêng")
            views(decor).first { it.tag=="editor_row_repeat" }.performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).first { it.tag=="repeat_opt_CUSTOM" }.performClick()
            val custom=dialog();val pickers=views(root(custom)).filterIsInstance<NumberPicker>()
            pickers[0].value=2;pickers[1].value=3
            click(root(custom),"Xong")
            views(decor).first { it.tag=="editor_more_toggle" }.performClick()
            views(decor).first { it.tag=="editor_row_format" }.performClick()
            val formatting=dialog();val switches=views(root(formatting)).filterIsInstance<Switch>()
            switches.first { it.text.toString()=="Đơn vị tùy chỉnh" }.isChecked=true
            switches.first { it.text.toString()=="Tuần" }.isChecked=true
            switches.first { it.text.toString()=="Năm" }.isChecked=true
            click(root(formatting),"Xong")
            controller.recreate();views(controller.get().window.decorView).first { it.tag=="editor_save" }.performClick()
            val event=EventStore(context).events().first { it.title=="Lịch có định dạng riêng" }
            assertEquals(RepeatUnit.MONTHS,event.repeat);assertEquals(2,event.interval)
            assertEquals(DisplayMode.CUSTOM,event.display)
            assertEquals(setOf(CountUnit.WEEKS,CountUnit.YEARS),event.units)
        }
    }

    @Test fun reminderSheetRequiresDoneAndCanKeepSeveralOffsets() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            views(decor).filterIsInstance<EditText>().first().setText("Nhắc nhiều lần")
            views(decor).first { it.tag=="editor_row_reminders" }.performClick();val reminder=dialog()
            val checks=views(root(reminder)).filterIsInstance<CheckBox>()
            checks.first { it.text.toString()=="30 phút trước" }.isChecked=true
            checks.first { it.text.toString()=="1 ngày trước" }.isChecked=true
            click(root(reminder),"Xong")
            views(decor).first { it.tag=="editor_save" }.performClick()
            assertEquals(listOf(1800L,86400L),EventStore(context).events().first { it.title=="Nhắc nhiều lần" }.reminders)
        }
    }

    @Test fun previewPagerAndCircleActionWorkViaPerformClickAndTouch() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY));decor.layout(0,0,1179,2556)
            settle()
            val card=views(decor).first { it.tag=="editor_preview_card" } as ViewGroup
            val image=card.getChildAt(0) as ImageView
            awaitArtwork()
            assertNotNull("2x2 preview bitmap must be rendered",image.drawable)
            assertTrue(image.contentDescription.toString().isNotBlank())

            var clicks=0
            val action=CircleAction(controller.get(),"+",android.graphics.Color.BLUE).apply { setOnClickListener { clicks++ } }
            (decor as ViewGroup).addView(action,FrameLayout.LayoutParams(100,100))
            action.layout(0,0,100,100)
            assertTrue(action.performClick())
            assertEquals(1,clicks)
            action.dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,50f,50f,0))
            action.dispatchTouchEvent(MotionEvent.obtain(0,30,MotionEvent.ACTION_UP,50f,50f,0))
            settle()
            assertEquals(2,clicks)
            // Dragging outside before releasing must not fire click.
            action.dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,50f,50f,0))
            action.dispatchTouchEvent(MotionEvent.obtain(0,15,MotionEvent.ACTION_MOVE,300f,300f,0))
            action.dispatchTouchEvent(MotionEvent.obtain(0,30,MotionEvent.ACTION_UP,300f,300f,0))
            settle()
            assertEquals(2,clicks)
        }
    }

    @Test fun moreOptionsCollapseForNewEventPersistForSavedAndActionBarShowsFourButtons() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            assertEquals(View.GONE,views(decor).first { it.tag=="editor_more_group" }.visibility)
            assertNull(views(decor).firstOrNull { it.tag=="editor_action_bar" })
        }
        val saved=EventStore(context).save(Event(0,"Credit card payment due",LocalDate.now().plusDays(5),repeat=RepeatUnit.MONTHS))
        val intent=android.content.Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val decor=controller.get().window.decorView
            val title=views(decor).filterIsInstance<TextView>().single { it.tag==ReferenceUi.TAG_PAGE_TITLE }
            assertEquals(tr("Sửa sự kiện"),title.text.toString())
            assertNotNull(views(decor).firstOrNull { it.tag=="editor_action_share" })
            assertNotNull(views(decor).firstOrNull { it.tag=="editor_action_duplicate" })
            assertNotNull(views(decor).firstOrNull { it.tag=="editor_action_archive" })
            assertNotNull(views(decor).firstOrNull { it.tag=="editor_action_delete" })
            assertEquals(View.GONE,views(decor).first { it.tag=="editor_more_group" }.visibility)
            views(decor).first { it.tag=="editor_more_toggle" }.performClick()
            assertEquals(View.VISIBLE,views(decor).first { it.tag=="editor_more_group" }.visibility)
            assertTrue(EventStore(context).editorMoreExpanded())
        }
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val decor=controller.get().window.decorView
            assertEquals(View.VISIBLE,views(decor).first { it.tag=="editor_more_group" }.visibility)
        }
    }
}
