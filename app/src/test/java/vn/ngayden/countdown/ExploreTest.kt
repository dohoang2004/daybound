package vn.ngayden.countdown

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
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
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import java.time.LocalDate

/** Q-197: the features are where one can find them, and every line of the page leads to the thing it names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class ExploreTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle(ms:Long=700) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }
    @Before fun event() {
        context.getSharedPreferences("ngayden_v1",0).edit().clear().commit()
        EventStore(context).apply { setLanguage("vi");save(Event(0,"Tết",LocalDate.now().plusDays(45)));save(Event(0,"Sinh nhật",LocalDate.now().plusDays(60))) };Lang.load(context)
    }
    @After fun close() { ReferenceUi.lastMenu?.dismiss() }

    @Test fun everyFeatureIsOneTapAway() {
        val opens=mapOf("sentence" to "QuickAddActivity","holidays" to "editor_quick_holidays","workdays" to "editor_toggle_workdays","milestones" to "editor_toggle_milestones","study" to "editor_row_study")
        val sheets=setOf("notes","month","leave","archive","lookback","moment","stamp","tasks_widget","tasks_repeat","widgets_guide");val tabs=mapOf("tasks" to TabBar.TASKS,"scenes" to TabBar.WIDGETS)
        val doors=mapOf("weather" to "settings_weather","morning" to "settings_reminders","sync" to "settings_calendar_sync");val actions=setOf("widgets_refresh");val seen=mutableSetOf<String>()
        for(key in opens.keys+sheets+tabs.keys+doors.keys+actions) Robolectric.buildActivity(MainActivity::class.java).setup().use { main ->
            val activity=main.get();settle()
            activity.window.decorView.findViewWithTag<View>("tab_bar").let { bar -> (0 until (bar as ViewGroup).childCount).map(bar::getChildAt)[TabBar.SETTINGS].performClick() };settle()
            openTab(activity).findViewWithTag<View>("settings_explore").performClick();settle()
            val page=ShadowDialog.getLatestDialog();val rows=views(page.window!!.decorView).filterIsInstance<LineRow>().mapNotNull { it.tag as? String }.filter { it.startsWith("explore_") }
            seen+=rows.map { it.removePrefix("explore_") }
            assertTrue("$key has a word of what it is for",page.window!!.decorView.findViewWithTag<LineRow>("explore_$key").subtitle.isNotBlank())
            page.window!!.decorView.findViewWithTag<View>("explore_$key").performClick();settle()
            opens[key]?.let { want -> val next=shadowOf(activity).nextStartedActivity;assertTrue("$key opens $next",next!=null && (next.component!!.className.endsWith(want) || next.getStringExtra("show_row")==want)) }
            tabs[key]?.let { assertFalse(page.isShowing);assertEquals("tab_page_$it",openTab(activity).tag) }
            doors[key]?.let { door -> assertFalse(page.isShowing)
                val row=openTab(activity).findViewWithTag<View>(door);val group=row.parent as ViewGroup
                assertEquals("$key is unfolded",1f,(group.getChildAt(group.indexOfChild(row)+1) as Fold).part,.001f) }
            if(key in sheets && key!="tasks_widget") assertNotSame("$key opens a page",page,ShadowDialog.getLatestDialog())
            if(key in actions) assertEquals(tr("Đã làm mới widget"),org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        }
        assertEquals(opens.keys+sheets+tabs.keys+doors.keys+actions+"tile",seen)
        assertTrue("The dot goes once the page was seen",EventStore(context).explored())
    }

    @Test fun theFormShowsWhatWasAskedFor() {
        val before=EventStore(context).events()
        for(tag in listOf("editor_quick_holidays","editor_toggle_workdays","editor_toggle_milestones","editor_row_study"))
            Robolectric.buildActivity(EventEditorActivity::class.java,android.content.Intent(context,EventEditorActivity::class.java).putExtra("show_row",tag)).setup().use { form ->
                ShadowDialog.reset();settle(1200)
                val sheet=ShadowDialog.getLatestDialog()
                assertTrue("$tag opens its sheet",sheet?.isShowing==true)
                val target=form.get().window.decorView.findViewWithTag<View>(tag)
                    ?: sheet!!.window!!.decorView.findViewWithTag<View>(tag)
                assertNotNull(tag,target);assertTrue("$tag is shown",target.isShown)
                sheet?.dismiss()
                @Suppress("DEPRECATION") form.get().onBackPressed()
            }
        assertEquals("Looking around saves nothing",before,EventStore(context).events())
    }

    @Test fun theMovingStampIsTheFirstWayToShare() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { main ->
            settle();EventShare.show(main.get(),EventStore(context).events().first());settle(200)
            val rows=views(ShadowDialog.getLatestDialog().window!!.decorView).filterIsInstance<LineRow>();assertEquals("share_stamp",rows.first().tag);assertEquals(4,rows.size)
            rows.first().performClick();settle(200)
            assertTrue(views(ShadowDialog.getLatestDialog().window!!.decorView).filterIsInstance<android.widget.TextView>().any { "GIF" in it.text })
        }
    }

    @Test fun holdingARowOffersEverythingTheFirstDayDoes() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { main ->
            settle();val row=views(main.get().window.decorView).filterIsInstance<SwipeEventRow>().first()
            assertTrue(row.foreground.performLongClick());settle(200)
            val shown=views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
            for(name in listOf("Việc cần làm","Chia sẻ","Lưu trữ","Xóa")) assertTrue("$name in $shown",shown.any { name in it })
        }
    }
}
