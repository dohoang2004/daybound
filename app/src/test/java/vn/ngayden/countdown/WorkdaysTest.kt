package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class WorkdaysTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun workdaysExcludeWeekendsAndOfficialHolidays() {
        val zone=ZoneId.of("Asia/Ho_Chi_Minh")

        // Mon 07/12/2026 -> Mon 14/12/2026 = 5 workdays (skips Sat 12, Sun 13)
        val dec7=Clock.fixed(LocalDate.of(2026,12,7).atTime(9,0).atZone(zone).toInstant(),zone)
        val e1=Event(1,"Hạn báo cáo",LocalDate.of(2026,12,14),excludedWeekdays=setOf(6,7),skipHolidays=true)
        assertEquals(5L,Countdown.countedDays(e1,dec7))
        assertEquals("ngày làm việc nữa",Countdown.counter(e1,dec7).unit)
        assertEquals("ngày làm việc",Countdown.components(e1,dec7).single().label)

        // Mon 28/12/2026 -> Tue 05/01/2027: excludes Fri 01/01/2027 + Sat 02 + Sun 03 => 5 workdays instead of 6
        val dec28=Clock.fixed(LocalDate.of(2026,12,28).atTime(9,0).atZone(zone).toInstant(),zone)
        val e2=Event(2,"Hạn đầu năm",LocalDate.of(2027,1,5),excludedWeekdays=setOf(6,7),skipHolidays=true)
        assertEquals(5L,Countdown.countedDays(e2,dec28))
        assertEquals(6L,Countdown.countedDays(e2.copy(skipHolidays=false),dec28))

        // Verify Holidays.offDays(2026) includes all required official off days.
        val hols2026=Holidays.offDays(2026)
        assertTrue(LocalDate.of(2026,1,1) in hols2026)
        assertTrue(LocalDate.of(2026,2,16) in hols2026) // Giao thừa
        assertTrue(LocalDate.of(2026,2,17) in hols2026) // Mùng 1
        assertTrue(LocalDate.of(2026,2,20) in hols2026) // Mùng 4
        assertTrue(LocalDate.of(2026,4,26) in hols2026) // Giỗ Tổ 10/3 âm
        assertTrue(LocalDate.of(2026,4,30) in hols2026)
        assertTrue(LocalDate.of(2026,5,1) in hols2026)
        assertTrue(LocalDate.of(2026,9,1) in hols2026)
        assertTrue(LocalDate.of(2026,9,2) in hols2026)
    }

    @Test fun workdaysTogglePreservesOtherWeekdaysAndCodecRoundTrips() {
        val original=Event(3,"Dự án",LocalDate.of(2027,1,5),excludedWeekdays=setOf(5,6,7),skipHolidays=true)
        val encoded=EventCodec.encode(original)
        assertTrue(encoded.getBoolean("skipHolidays"))
        assertEquals(original,EventCodec.decode(encoded))
        assertTrue(EventShare.decodePayload(EventShare.payload(original)).skipHolidays)
        val legacy=JSONObject(encoded.toString()).apply { remove("skipHolidays") }
        assertFalse(EventCodec.decode(legacy).skipHolidays)

        val store=EventStore(context)
        val saved=store.save(Event(0,"Lịch làm việc",LocalDate.now().plusDays(15),excludedWeekdays=setOf(5)))
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { c ->
            val decor=c.get().window.decorView
            decor.findViewWithTag<View>("editor_row_modifiers").performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            val sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
            val sw=sheet.findViewWithTag<Switch>("editor_toggle_workdays")
            assertFalse(sw.isChecked)
            sw.performClick() // turns ON -> adds 6,7 and skipHolidays=true while keeping 5
            assertTrue(sw.isChecked)
            sw.performClick() // turns OFF -> removes 6,7 and skipHolidays=false while keeping 5
            assertFalse(sw.isChecked)
            sheet.findViewWithTag<View>("sheet_done").performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            decor.findViewWithTag<View>("editor_save").performClick()
        }
        val after=store.events().single { it.id==saved.id }
        assertEquals(setOf(5),after.excludedWeekdays)
        assertFalse(after.skipHolidays)
    }
    @Test fun cultureDayIsOffFrom2026() {
        assertTrue(LocalDate.of(2026,11,24) in Holidays.offDays(2026))
        assertFalse(LocalDate.of(2025,11,24) in Holidays.offDays(2025))
    }
}
