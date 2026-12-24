package vn.ngayden.countdown

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
import java.time.LocalDate

/** Q-223: the sheets shared by the editor and the settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w393dp-h852dp-xxhdpi")
class SheetsTest {
    private val auto=Event(0,"",LocalDate.now())
    private val day=Event(1,"Tết",LocalDate.now().plusDays(44))
    @Before fun vietnamese() { EventStore(RuntimeEnvironment.getApplication()).setLanguage("vi");Lang.load(RuntimeEnvironment.getApplication()) }
    private fun sheet(run:(MainActivity,()->View)->Unit)=Robolectric.buildActivity(MainActivity::class.java).setup().use { c -> run(c.get()) { shadowOf(Looper.getMainLooper()).idle();ShadowDialog.getLatestDialog().window!!.decorView } }
    private fun View.tap(tag:String) { val v=findViewWithTag<View>(tag);assertNotNull(tag,v);v.performClick() }

    @Test fun unitsAreToldApartFromTheAutomaticCount() {
        sheet { activity,root ->
            var made:Event?=null
            Sheets.counting(activity,day,auto) { made=it }
            root().run { assertTrue(findViewWithTag<View>("counting_auto").isSelected);assertTrue(findViewWithTag<TextView>("counting_result").text.contains("44"))
                val units=findViewWithTag<ViewGroup>("counting_units");units.tap("pick_${CountUnit.MONTHS.ordinal}");units.tap("pick_${CountUnit.DAYS.ordinal}")
                assertTrue(findViewWithTag<TextView>("counting_result").text.contains("tháng"));tap("sheet_done") }
            assertEquals(DisplayMode.CUSTOM,made!!.display);assertEquals(setOf(CountUnit.MONTHS,CountUnit.DAYS),made!!.units)
            // Days, hours, minutes and seconds together are the running clock.
            Sheets.counting(activity,day,auto) { made=it }
            root().run { val units=findViewWithTag<ViewGroup>("counting_units");for(u in listOf(CountUnit.DAYS,CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS)) units.tap("pick_${u.ordinal}");findViewWithTag<ViewGroup>("counting_date").tap("segment_3");tap("sheet_done") }
            assertEquals(DisplayMode.LIVE,made!!.display);assertEquals(false,made!!.showDate)
            // The last unit off again leaves it to the app.
            Sheets.counting(activity,day.copy(display=DisplayMode.CUSTOM,units=setOf(CountUnit.WEEKS)),auto) { made=it }
            root().run { findViewWithTag<ViewGroup>("counting_units").tap("pick_${CountUnit.WEEKS.ordinal}");tap("sheet_done") }
            assertEquals(DisplayMode.AUTO,made!!.display)
        }
    }
    @Test fun anAlertSetElsewhereStaysOnOfferAndIsNotLost() {
        sheet { activity,root ->
            var kept:List<Long>?=null
            Sheets.reminders(activity,day,listOf(300L)) { kept=it }
            root().run { val five=findViewWithTag<ViewGroup>("reminder_picks").let { box -> (0..10).map { box.findViewWithTag<TextView>("pick_$it") }.first { it.text.toString()=="5 phút" } };assertTrue(five.isSelected);tap("sheet_done") }
            assertEquals(listOf(300L),kept)
        }
    }
    @Test fun theLineSaysWhenItRings() {
        assertEquals("Chưa nhắc lần nào",Sheets.remindersLine(day,emptyList()))
        val week=day.date.minusDays(7);val before=day.date.minusDays(1)
        assertEquals("Báo ${week.dayOfMonth}/${week.monthValue} và ${before.dayOfMonth}/${before.monthValue}",Sheets.remindersLine(day,listOf(86400L,604800L)))
        assertEquals("1 ngày và 1 tuần",Sheets.remindersLine(null,listOf(604800L,86400L)))
    }
    @Test fun skippedWeekdaysShowWhatIsLeft() {
        sheet { activity,root ->
            var kept:Set<Int>?=null
            Sheets.skipping(activity,day,emptySet(),emptySet()) { days,_ -> kept=days }
            root().run { assertEquals("Đếm mọi ngày",findViewWithTag<TextView>("sheet_result").text.toString());findViewWithTag<ViewGroup>("skip_weekdays").run { tap("pick_5");tap("pick_6") }
                assertTrue(findViewWithTag<TextView>("sheet_result").text.startsWith("Đếm 3"));tap("sheet_done") }
            assertEquals(setOf(6,7),kept)
        }
        assertEquals("T7, CN",Sheets.skippingName(setOf(7,6),emptySet()));assertEquals("Không",Sheets.skippingName(emptySet(),emptySet()))
    }
}
