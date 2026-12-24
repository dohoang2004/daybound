package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.NumberPicker
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

/** BL-29 and BL-30. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w363dp-h792dp-xxhdpi")
class YearsAndPinTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val day=LocalDate.now().plusDays(20)
    private fun yearly(title:String,since:Int?=null)=Event(0,title,day,repeat=RepeatUnit.YEARS,since=since)
    private fun settle()=shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(700))
    @Before fun clean() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit();EventStore(context).setLanguage("vi");Lang.load(context) }

    @Test fun ageAndYearsAreCountedOnlyWherePeopleCountThem() {
        assertEquals("tròn 60 tuổi",Countdown.yearsLine(yearly("Sinh nhật mẹ",day.year-60),day));assertEquals("8 năm",Countdown.yearsLine(yearly("Ngày cưới",day.year-8),day))
        assertNull("No year, no age",Countdown.yearsLine(yearly("Sinh nhật mẹ"),day));assertNull(Countdown.yearsLine(yearly("Sinh nhật bé",day.year),day))
        assertFalse(Countdown.countsYears(yearly("Tết Nguyên Đán")));assertFalse(Countdown.countsYears(yearly("Sinh nhật mẹ").copy(repeat=RepeatUnit.NONE)))
        val past=Event(0,"Sinh nhật Lan",day.minusYears(28),repeat=RepeatUnit.YEARS);assertEquals("A date typed with its year",28,day.year-Countdown.sinceYear(past)!!)
        assertTrue(Countdown.shortDate(yearly("Sinh nhật mẹ",day.year-60)).endsWith("tròn 60 tuổi"));assertTrue(Countdown.shortDate(yearly("Sinh nhật mẹ")).endsWith("mỗi năm"))
        val kept=EventCodec.decode(EventCodec.encode(yearly("Sinh nhật mẹ",1966).copy(pinned=true)));assertEquals(1966,kept.since);assertTrue(kept.pinned)
    }
    @Test fun theYearIsAskedForWhereItMatters() {
        val store=EventStore(context);val saved=store.save(yearly("Sinh nhật mẹ"));val tet=store.save(yearly("Tết Nguyên Đán"))
        fun open(id:Long,work:(View)->Unit)=Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",id)).setup().use { settle();work(it.get().window.decorView) }
        open(tet.id) { assertFalse(it.findViewWithTag<View>("editor_row_since").isShown) }
        open(saved.id) { root ->
            val row=root.findViewWithTag<LineRow>("editor_row_since");assertTrue(row.isShown);assertEquals("Năm sinh",row.titleView.text.toString());assertEquals("Thêm năm",row.value);row.performClick();settle()
            ShadowDialog.getLatestDialog().window!!.decorView.run {
                fun all(v:View):List<View> = listOf(v)+if(v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
                val wheel=all(this).filterIsInstance<NumberPicker>().single();wheel.value=day.year-60;shadowOf(wheel).onValueChangeListener.onValueChange(wheel,0,day.year-60)
                assertTrue(findViewWithTag<TextView>("sheet_result").text.startsWith("Tròn 60 tuổi vào "));findViewWithTag<View>("sheet_done").performClick()
            };settle()
            assertEquals("${day.year-60} · tròn 60 tuổi",row.value);root.findViewWithTag<View>("editor_save").performClick()
        }
        assertEquals(day.year-60,store.events().single { it.id==saved.id }.since)
    }
    @Test fun onePinnedEventLeadsTheHomePageUntilItsDayIsOver() {
        val store=EventStore(context);store.events().forEach { store.delete(it.id) };store.setHomeStyle(HomeStyle.V7)
        store.save(Event(0,"Gần nhất",LocalDate.now().plusDays(3)));val far=store.save(Event(0,"Đám cưới",LocalDate.now().plusDays(90)));val old=store.save(Event(0,"Hôm qua",LocalDate.now().minusDays(1),pinned=true))
        fun hero():String=Robolectric.buildActivity(MainActivity::class.java).setup().use { settle();it.get().window.decorView.findViewWithTag<TextView>("v7_hero_title").text.toString() }
        assertEquals("A day that is over gives its place back","Gần nhất",hero());store.pin(far.id,true);assertEquals("Đám cưới",hero())
        assertEquals(listOf(far.id),store.events().filter { it.pinned }.map { it.id });assertFalse(store.events().single { it.id==old.id }.pinned)
        store.pin(far.id,false);assertEquals("Gần nhất",hero())
    }
}
