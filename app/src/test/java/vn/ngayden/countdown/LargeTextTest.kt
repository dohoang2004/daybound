package vn.ngayden.countdown

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import java.time.LocalDate

/** What the check of every setting found on 23/12/2026 (every screen, on two phones), at a text size of 130 % on a narrow phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-w360dp-h800dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeTextTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600)) }
    private fun sheet()=ShadowDialog.getLatestDialog().window!!.decorView

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        RuntimeEnvironment.setFontScale(1.3f)
        EventStore(context).setLanguage("vi");Lang.load(context)
    }

    @Test fun quickDatesKeepEveryWord() {
        Robolectric.buildActivity(QuickAddActivity::class.java,AddEventTileService.launchIntent(context)).setup();settle()
        for(name in listOf("Hôm nay","Ngày mai","1 tuần","1 tháng")) {
            val chip=views(sheet()).filterIsInstance<TextView>().first { it.text.toString()==name }
            assertEquals(name,1,chip.layout.lineCount)
            assertTrue(name,chip.layout.getLineRight(0)<=chip.width-chip.totalPaddingLeft-chip.totalPaddingRight+1)
        }
    }

    @Test fun aQuestionIsASmallSheetWithTwoAnswers() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            var answered=0
            ReferenceUi.confirm(controller.get(),"Xóa sự kiện?","Sự kiện này sẽ bị xóa khỏi danh sách và các widget.") { answered++ };settle()
            val panel=views(sheet()).first { it.tag=="bottom_sheet_panel" }
            assertTrue("${panel.height}",panel.height<context.resources.displayMetrics.heightPixels/2)
            assertEquals(listOf("Hủy","Xóa"),views(panel).filterIsInstance<Button>().map { it.text.toString() })
            views(panel).first { it.tag=="sheet_done" }.performClick();settle()
            assertEquals(1,answered)
            assertFalse(ShadowDialog.getLatestDialog().isShowing)
        }
    }

    /** "Nhắc đúng giờ" stayed on after "Hủy" though the phone had not allowed it. */
    @Test fun exactRemindersAreOnOnlyWhenThePhoneAllowsThem() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()=="Cài đặt" }.performClick();settle()
            val page=openTab(controller.get())
            fun exact()=views(openFold(page,"settings_reminders")).filterIsInstance<android.widget.Switch>().first { it.text.toString()=="Nhắc đúng giờ" }
            exact().performClick();settle()
            views(sheet()).first { it.tag=="sheet_cancel" }.performClick();settle()
            assertFalse(EventStore(context).preciseReminders())
            assertFalse(exact().isChecked)
        }
    }

    @Test fun lookingAtAnnualLeaveDoesNotTurnItOn() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()=="Cài đặt" }.performClick();settle()
            views(openTab(controller.get())).first { it.tag=="settings_explore" }.performClick();settle();views(sheet()).first { it.tag=="explore_leave" }.performClick();settle()
            assertFalse(EventStore(context).leaveConfig().enabled)
            assertFalse((views(sheet()).first { it.tag=="leave_toggle_enabled" } as android.widget.Switch).isChecked)
        }
    }

    @Test fun pastDaysStandUnderTheirOwnHeaderAndTheHomeCountsByDate() {
        val store=EventStore(context);store.events().forEach { store.delete(it.id) }
        store.save(Event(0,"Ngày cưới",LocalDate.now().minusDays(30)));store.save(Event(0,"Áo mới",LocalDate.now().plusDays(12)))
        store.save(Event(0,"An",LocalDate.now().plusDays(40)))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            settle();awaitArtwork()
            // CAT-GIAM #27: no sort by name; the past days gather under their header, the rest count by date.
            val words=views(controller.get().window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue("$words",words.any { it==tr("Đã qua") })
            assertFalse("$words",words.any { it=="ngày đã qua" || it=="SẮP TỚI" })
        }
    }
}
