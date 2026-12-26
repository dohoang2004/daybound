package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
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
import java.io.File
import java.time.Duration
import java.time.LocalDate

/** Q-231: the next days of the year under a short home. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeSoonTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val store get()=EventStore(context)
    private fun settle(ms:Long=1500) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun home()=Robolectric.buildActivity(MainActivity::class.java).setup().get().also { settle() }
    private fun MainActivity.soon()=window.decorView.findViewWithTag<View>("home_soon")
    private fun MainActivity.keys()=soon()?.let { views(it) }.orEmpty().mapNotNull { (it.tag as? String)?.removePrefix("home_soon_add_")?.takeIf { k -> k!=it.tag } }
    private fun MainActivity.picture(name:String) {
        val view=window.decorView;view.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY));view.layout(0,0,1179,2556);settle(800)
        val out=Bitmap.createBitmap(1179,2556,Bitmap.Config.ARGB_8888);view.draw(Canvas(out));File("build/preview").mkdirs();File("build/preview/soon-$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    @Before fun reset() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit();store.setLanguage("vi");Lang.load(context);store.events().forEach { store.delete(it.id) } }

    @Test fun offersTheNextThreeWithoutTheOnesThatAreThere() {
        val today=LocalDate.of(2026,12,25)
        assertEquals(listOf("tet_duong","tet_am","valentine"),HomeSoon.picks(emptyList(),today).map { it.first.key })
        assertEquals(listOf(LocalDate.of(2027,1,1),LocalDate.of(2027,2,6),LocalDate.of(2027,2,14)),HomeSoon.picks(emptyList(),today).map { it.second })
        assertEquals("today is no day to wait for",listOf("tet_am","valentine","quoc_te_phu_nu"),HomeSoon.picks(emptyList(),LocalDate.of(2027,1,1)).map { it.first.key })
        val own=Event(1,"Về quê",LocalDate.now().plusDays(400));assertEquals(3,HomeSoon.picks(listOf(own)).size)
        val next=HomeSoon.picks(emptyList()).first();assertNotEquals(next.first.key,HomeSoon.picks(listOf(Event(1,"Nghỉ lễ",next.second))).first().first.key)
        assertEquals(0,HomeSoon.picks(List(4) { own.copy(id=it.toLong()) }).size)
    }
    @Test fun oneTapAddsTheDayAndTheRowGoes() {
        store.save(Event(0,"Sinh nhật",LocalDate.now().plusDays(300),icon="🎂"))
        val a=home();val before=a.keys();assertEquals(3,before.size);a.picture("mot")
        val list=a.soon()!!.parent as ViewGroup;assertEquals("last on the page",list.childCount-1,list.indexOfChild(a.soon()))
        val plus=a.soon()!!.findViewWithTag<View>("home_soon_add_${before[0]}");assertTrue(plus.layoutParams.width>=48*3)
        plus.performClick();plus.performClick();settle()
        val pick=QuickPicks.all.first { it.key==before[0] }
        val saved=store.events().single { it.title==pick.label };assertEquals(QuickPicks.nextDate(pick),saved.date);assertEquals(RepeatUnit.YEARS,saved.repeat);assertEquals(pick.lunar,saved.lunar)
        assertEquals(2,store.events().size);assertFalse(before[0] in a.keys());assertEquals(3,a.keys().size);a.picture("hai")
    }
    @Test fun leavesWithFourDaysWhileSearchingAndForGood() {
        repeat(3) { store.save(Event(0,"Ngày $it",LocalDate.now().plusDays(200L+it))) }
        val a=home();assertNotNull(a.soon())
        val search=views(a.window.decorView).filterIsInstance<EditText>().first { it.tag=="home_search_input" }
        search.setText("Ngày 1");settle();assertNull(a.soon());search.setText("");settle();assertNotNull(a.soon())
        a.soon()!!.findViewWithTag<View>("home_soon_hide").performClick();settle();assertNull(a.soon());assertTrue(store.soonHidden());a.finish()
        assertNull(home().soon())
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().remove("home_soon_hidden").commit();store.save(Event(0,"Ngày 4",LocalDate.now().plusDays(210)));assertNull(home().soon())
    }
    @Test fun anEmptyHomeOffersStarterPicks() {
        val a=home()
        val root=a.window.decorView
        assertNotNull(root.findViewWithTag<View>("home_empty_tet_am"))
        assertNotNull(root.findViewWithTag<View>("home_empty_birthday"))
        assertNotNull(root.findViewWithTag<View>("home_empty_trip"))
        assertNull(a.soon())
        a.picture("trong")
    }
}
