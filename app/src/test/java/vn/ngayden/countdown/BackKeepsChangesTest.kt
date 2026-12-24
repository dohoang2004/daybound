package vn.ngayden.countdown

import android.app.Activity
import android.app.Dialog
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.NumberPicker
import android.widget.Switch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowToast
import java.time.Duration
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class BackKeepsChangesTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350)) }
    private fun pressBack(dialog:Dialog) {
        shadowOf(Looper.getMainLooper()).idle()
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK))
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK))
    }
    private fun click(root:View,label:String) = views(root).first {
        (it is Button && it.text.toString().startsWith(label)) ||
            (it is ReferenceRow && it.text.toString().startsWith(label)) ||
            (it is LineRow && it.title.startsWith(label)) ||
            (it is CircleAction && it.text==label)
    }.performClick()

    @Before fun clear() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        Lang.load(context)
        ShadowToast.reset()
    }

    @Test fun sheetSetDoneRunsActionOnceOnBackAndBackButton() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            var count=0
            val d1=ReferenceUi.sheet(activity,"Test") { _,_ -> }
            ReferenceUi.setDone(d1,tr("Áp dụng")) { count++ }
            pressBack(d1);settle()
            assertEquals(1,count)
            assertFalse(d1.isShowing)

            var buttonCount=0
            val d2=ReferenceUi.sheet(activity,"Test 2") { _,_ -> }
            ReferenceUi.setDone(d2,tr("Xong")) { buttonCount++;d2.dismiss() }
            click(d2.window!!.decorView,tr("Quay lại"));settle()
            assertEquals(1,buttonCount)
            assertFalse(d2.isShowing)
        }
    }

    @Test fun sheetWithApplyOnBackFalseDoesNotRunActionOnBack() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            var count=0
            val d1=ReferenceUi.sheet(activity,"Import") { _,_ -> }
            ReferenceUi.setDone(d1,tr("Nhập"),enabled=true,applyOnBack=false) { count++;d1.dismiss() }
            pressBack(d1);settle()
            assertEquals(0,count)
            assertFalse(d1.isShowing)

            val d2=ReferenceUi.sheet(activity,"Import 2") { _,_ -> }
            ReferenceUi.setDone(d2,tr("Nhập"),enabled=true,applyOnBack=false) { count++;d2.dismiss() }
            click(d2.window!!.decorView,tr("Quay lại"));settle()
            assertEquals(0,count)
            assertFalse(d2.isShowing)
        }
    }

    @Test fun sheetWithDisabledDoneDoesNotRunActionOnBack() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            var count=0
            val d1=ReferenceUi.sheet(activity,"Disabled") { _,_ -> }
            ReferenceUi.setDone(d1,tr("Áp dụng"),enabled=false) { count++;d1.dismiss() }
            pressBack(d1);settle()
            assertEquals(0,count)
            assertFalse(d1.isShowing)

            val d2=ReferenceUi.sheet(activity,"Toggled off") { _,_ -> }
            ReferenceUi.setDone(d2,tr("Áp dụng"),enabled=true) { count++;d2.dismiss() }
            ReferenceUi.setDone(d2,tr("Áp dụng"),enabled=false) { count++;d2.dismiss() }
            click(d2.window!!.decorView,tr("Quay lại"));settle()
            assertEquals(0,count)
            assertFalse(d2.isShowing)
        }
    }

    private fun answer(label:String) {
        val sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog();assertTrue(sheet.isShowing)
        views(sheet.window!!.decorView).filterIsInstance<android.widget.Button>().first { it.text.toString()==label }.performClick();shadowOf(Looper.getMainLooper()).idle()
    }
    @Test fun eventEditorBackSavesChangedPaletteAndShowsToastWhileCancelKeepsOld() {
        val store=EventStore(context)
        val saved=store.save(Event(0,"Du lịch",LocalDate.now().plusDays(10),palette=0))
        val targetPalette=WidgetRenderer.palettes.indexOfFirst { it.name=="Hổ phách" }.let { if(it>0) it else 1 }
        val targetName=tr(WidgetRenderer.palettes[targetPalette].name)

        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)).setup().use { controller ->
            val activity=controller.get()
            click(activity.window.decorView,targetName)
            @Suppress("DEPRECATION") activity.onBackPressed()
            assertTrue(activity.isFinishing)
            assertEquals(targetPalette,store.events().single { it.id==saved.id }.palette)
            assertEquals(tr("Đã lưu thay đổi"),ShadowToast.getTextOfLatestToast())
        }

        val otherPalette=if(targetPalette==0) 1 else 0
        val otherName=tr(WidgetRenderer.palettes[otherPalette].name)
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)).setup().use { controller ->
            val activity=controller.get()
            click(activity.window.decorView,otherName)
            click(activity.window.decorView,tr("Hủy"))
            assertFalse("Asks first",activity.isFinishing)
            answer(tr("Bỏ thay đổi"))
            assertTrue(activity.isFinishing)
            assertEquals(targetPalette,store.events().single { it.id==saved.id }.palette)
        }
    }

    @Test fun eventEditorLeavingWithHomeSavesChangesButOpeningChildDoesNot() {
        val store=EventStore(context)
        val saved=store.save(Event(0,"Du lịch",LocalDate.now().plusDays(10)))
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val activity=controller.get()
            activity.startActivity(Intent(Intent.ACTION_VIEW))
            views(activity.window.decorView).filterIsInstance<EditText>().first().setText("Đang chọn ảnh")
            controller.userLeaving()
            assertFalse(activity.isFinishing)
            assertEquals("Du lịch",store.events().single { it.id==saved.id }.title)
            controller.pause().resume()
            controller.userLeaving()
            assertTrue(activity.isFinishing)
            assertEquals("Đang chọn ảnh",store.events().single { it.id==saved.id }.title)
        }
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            controller.userLeaving()
            assertFalse(controller.get().isFinishing)
        }
    }

    @Test fun eventEditorBackWithoutChangesDoesNotWriteStore() {
        val store=EventStore(context)
        val saved=store.save(Event(0,"Sinh nhật",LocalDate.now().plusDays(5),palette=2))
        val prefs=context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
        prefs.edit().remove("schema").commit()
        assertFalse(prefs.contains("schema"))

        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)).setup().use { controller ->
            val activity=controller.get()
            @Suppress("DEPRECATION") activity.onBackPressed()
            assertTrue(activity.isFinishing)
            assertFalse("Unchanged event must not rewrite EventStore",prefs.contains("schema"))
        }

        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            @Suppress("DEPRECATION") activity.onBackPressed()
            assertTrue(activity.isFinishing)
            assertFalse("Untouched new event must not write EventStore",prefs.contains("schema"))
        }
    }

    @Test fun eventEditorBackWithBlankTitleKeepsScreenOpen() {
        val store=EventStore(context)
        val saved=store.save(Event(0,"Họp nhóm",LocalDate.now().plusDays(3)))
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)).setup().use { controller ->
            val activity=controller.get()
            val titleInput=views(activity.window.decorView).filterIsInstance<EditText>().first()
            titleInput.setText("")
            @Suppress("DEPRECATION") activity.onBackPressed()
            assertFalse(activity.isFinishing)
            assertEquals("Họp nhóm",store.events().single { it.id==saved.id }.title)
        }
    }

    @Test fun widgetConfigureBackSavesAndCancelDiscards() {
        val store=EventStore(context)
        store.save(Event(0,"Sự kiện",LocalDate.now().plusDays(4)))
        val manager=AppWidgetManager.getInstance(context);val shadow=shadowOf(manager)
        val id=shadow.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        shadow.putWidgetInfo(id,AppWidgetProviderInfo().apply { provider=ComponentName(context,Widget2x2::class.java) })
        manager.updateAppWidgetOptions(id,Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,180);putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,180) })

        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            val activity=controller.get()
            choice(openFold(views(activity.window.decorView).filterIsInstance<LineRow>().first { it.title==tr("Viền") }),WidgetBorder.THIN.label).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            @Suppress("DEPRECATION") activity.onBackPressed()
            assertTrue(activity.isFinishing)
            assertEquals(Activity.RESULT_OK,shadowOf(activity).resultCode)
            assertEquals(WidgetBorder.THIN,store.config(id).border)
        }

        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            val activity=controller.get()
            choice(openFold(views(activity.window.decorView).filterIsInstance<LineRow>().first { it.title==tr("Viền") }),WidgetBorder.NONE.label).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            click(activity.window.decorView,tr("Hủy"))
            assertFalse("Asks first",activity.isFinishing)
            answer(tr("Bỏ thay đổi"))
            assertTrue(activity.isFinishing)
            assertEquals(Activity.RESULT_CANCELED,shadowOf(activity).resultCode)
            assertEquals(WidgetBorder.THIN,store.config(id).border)
        }
        // Q-215: the same question, answered with Save.
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            val activity=controller.get()
            choice(openFold(views(activity.window.decorView).filterIsInstance<LineRow>().first { it.title==tr("Viền") }),WidgetBorder.NONE.label).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            click(activity.window.decorView,tr("Hủy"));answer(tr("Lưu"))
            assertTrue(activity.isFinishing);assertEquals(WidgetBorder.NONE,store.config(id).border)
        }
        // Untouched: no question, and going home leaves it alone. Changed: going home keeps it.
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            val activity=controller.get();shadowOf(Looper.getMainLooper()).idle()
            controller.userLeaving();assertFalse(activity.isFinishing)
            choice(openFold(views(activity.window.decorView).filterIsInstance<LineRow>().first { it.title==tr("Viền") }),WidgetBorder.THIN.label).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            controller.userLeaving();assertTrue(activity.isFinishing)
            assertEquals(WidgetBorder.THIN,store.config(id).border);assertEquals(tr("Đã lưu thay đổi"),ShadowToast.getTextOfLatestToast())
        }
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(context,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            val activity=controller.get();shadowOf(Looper.getMainLooper()).idle()
            click(activity.window.decorView,tr("Hủy"));assertTrue("Nothing changed, nothing to ask",activity.isFinishing)
        }
    }

    @Test fun calendarMonthPickerWheelsBackClosesWheelsBeforeSheetBackAction() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val feb=LocalDate.of(2026,2,15)
            val extra=LocalDate.of(2026,2,20)
            val applied=mutableListOf<Set<LocalDate>>()
            val dialog=CalendarMonthPicker.show(activity,tr("Các mốc ngày bổ sung"),feb,setOf(feb),multiple=true) { applied.add(it) }
            try {
                shadowOf(Looper.getMainLooper()).idle()
                val body=dialog.window!!.decorView.findViewWithTag<ViewGroup>(ReferenceUi.SHEET_BODY)
                val card=body.getChildAt(0)
                body.findViewWithTag<View>("calendar_$extra").performClick()

                val heading=views(card).filterIsInstance<Button>().first { it.contentDescription==tr("Chọn tháng và năm") }
                heading.performClick()
                assertTrue(views(card).any { it is NumberPicker && it.isShown })

                pressBack(dialog)
                assertTrue("Back while wheels open must keep sheet open",dialog.isShowing)
                assertTrue("Back while wheels open must close wheels",views(card).none { it is NumberPicker && it.isShown })
                assertTrue("Back while wheels open must not run backAction",applied.isEmpty())

                pressBack(dialog);settle()
                assertFalse("Second back on day grid must dismiss sheet",dialog.isShowing)
                assertEquals(listOf(setOf(feb,extra)),applied)
            } finally {
                if(dialog.isShowing) dialog.dismiss()
            }
        }
    }

    @Test fun defaultsRemindersKeepSelectionOnBack() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            click(activity.window.decorView,tr("Cài đặt"))
            shadowOf(Looper.getMainLooper()).idle()
            click(openTab(activity),tr("Cài đặt chung"))
            shadowOf(Looper.getMainLooper()).idle()
            views(openTab(activity)).first { it.tag=="settings_defaults" }.performClick();settle()
            val defaults=ShadowDialog.getLatestDialog().window!!.decorView
            views(defaults).filterIsInstance<android.widget.Switch>().first { it.text.toString()=="Thông báo" }.performClick();settle()
            defaults.findViewWithTag<View>("defaults_reminders").performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val reminders=ShadowDialog.getLatestDialog()
            views(reminders.window!!.decorView).filterIsInstance<android.widget.TextView>().first { it.text.toString()=="1 ngày" }.performClick()
            pressBack(reminders);settle()
            assertFalse(reminders.isShowing)
            assertEquals(listOf(86400L),EventStore(context).defaults().reminders)
            assertEquals("9:00 · 1 ngày",(defaults.findViewWithTag<View>("defaults_reminders") as LineRow).value)
        }
    }
}
