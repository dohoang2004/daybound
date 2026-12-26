package vn.ngayden.countdown

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import java.time.Duration
import java.time.LocalDate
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

/** Q-181: every feature has its own page, one glass bar moves between them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class TabBarTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    @Before fun clear() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        Lang.load(context);Screen.leftByUser=false
    }
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle()=shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
    private fun tap(main:MainActivity,name:String) { views(main.window.decorView).first { it is Button && it.text.toString()==name }.performClick();settle() }
    private fun page(main:MainActivity)=openTab(main).tag

    @Test fun everyTabOpensItsPageAndBackLeadsToTheDays() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val main=controller.get();settle()
            assertEquals("home_focus_sink",page(main))
            for((index,name) in listOf(TabBar.TASKS to "Việc",TabBar.WIDGETS to "Widget",TabBar.SETTINGS to "Cài đặt")) {
                tap(main,name);assertEquals("tab_page_$index",page(main))
                assertEquals(listOf(name),views(main.window.decorView.findViewWithTag("tab_bar")).filter { it is Button && it.isSelected }.map { (it as Button).text.toString() })
            }
            controller.recreate();settle()
            assertEquals("The page survives a new screen","tab_page_${TabBar.SETTINGS}",page(controller.get()))
            @Suppress("DEPRECATION") controller.get().onBackPressed();settle()
            assertEquals("home_focus_sink",page(controller.get()));assertFalse(controller.get().isFinishing)
        }
    }

    /** Q-183: a finger that rests on a tab still opens it; a tooltip there used to swallow the tap. */
    @Test fun aSlowPressOpensATabLikeAQuickOne() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val main=controller.get();settle()
            val tab=views(main.window.decorView).first { it is Button && it.text.toString()=="Việc" }
            fun touch(action:Int,at:Long) { val e=android.view.MotionEvent.obtain(0,at,action,tab.width/2f,tab.height/2f,0);tab.dispatchTouchEvent(e);e.recycle() }
            touch(android.view.MotionEvent.ACTION_DOWN,0);shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900))
            touch(android.view.MotionEvent.ACTION_UP,900);settle()
            assertEquals("tab_page_${TabBar.TASKS}",page(main))
        }
    }

    @Test fun searchTakesThePlaceOfTheBarAndGivesItBack() {
        EventStore(context).save(Event(0,"Khám răng",LocalDate.now().plusDays(9)))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val main=controller.get();settle()
            val root=main.window.decorView;val bar=root.findViewWithTag<View>("tab_bar");val field=root.findViewWithTag<EditText>("home_search_input")
            assertTrue(bar.isShown);assertFalse(field.isShown)
            tap(main,"Tìm sự kiện");assertTrue(field.isShown);assertFalse(bar.isShown)
            field.setText("xe");settle();assertNotNull(root.findViewWithTag<View>("home_no_match"))
            // Q-199: a time is enough to offer a new event.
            field.setText("gọi khách 23:59");settle();assertTrue(views(root).any { it.tag=="home_quick_add_row" && (it as LineRow).titleView.text.contains("23:59") })
            tap(main,"Đóng tìm kiếm");assertTrue(bar.isShown);assertFalse(field.isShown)
            assertEquals("",field.text.toString());assertNull(root.findViewWithTag<View>("home_no_match"))
        }
    }

    @Test fun tasksOfAllEventsAreTickedOnOnePage() {
        val store=EventStore(context);val today=LocalDate.now()
        val trip=store.save(Event(0,"Đi biển",today.plusDays(12),checklist=listOf(StudyPlan.dated("Đặt phòng",today.plusDays(3)),StudyPlan.dated("Gói đồ",today.plusDays(11)))))
        store.save(Event(0,"Nộp báo cáo",today.plusDays(5),checklist=listOf(CheckItem("Gom số liệu"),CheckItem("Mở máy",true))))
        store.save(Event(0,"Đã qua",today.minusDays(4),checklist=listOf(CheckItem("Bỏ"))))
        assertEquals(listOf("Đặt phòng","Gom số liệu","Gói đồ"),StudyPlan.all(store.events()).map { StudyPlan.stripPrefix(it.item.text) })
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val main=controller.get();settle();tap(main,"Việc")
            val page=openTab(main)
            assertEquals(3,views(page).count { (it.tag as? String)?.matches(Regex("task_\\d+"))==true })
            assertEquals("Each day heads its own tasks",listOf("Gom số liệu","Đặt phòng","Gói đồ"),(0..2).map { page.findViewWithTag<android.widget.TextView>("task_$it").text.toString().substringBefore('\n') })
            page.findViewWithTag<View>("task_1").performClick();settle()
            fun done()=store.events().first { it.id==trip.id }.checklist.map { it.done }
            assertEquals(listOf(true,false),done())
            page.findViewWithTag<View>("task_1").performClick();settle();assertEquals("A second tap takes it back",listOf(false,false),done())
            page.findViewWithTag<View>("task_1").performClick();settle()
            tap(main,"Widget");tap(main,"Việc")
            assertEquals("What is done leaves the page",2,views(openTab(main)).count { (it.tag as? String)?.matches(Regex("task_\\d+"))==true })
            // The plus button follows the page: here it takes a task at once, without asking for an event.
            tap(main,"Thêm việc")
            assertNotNull(ShadowDialog.getLatestDialog().window!!.decorView.findViewWithTag<View>("sheet_add"))
        }
    }
}
