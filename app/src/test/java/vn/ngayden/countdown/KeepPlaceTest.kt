package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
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
import java.time.Duration

/** Coming back from a screen the app opened itself keeps the open sheet; coming back from Home starts fresh. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class KeepPlaceTest {
    @Before fun clear() {
        RuntimeEnvironment.getApplication().getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        Lang.load(RuntimeEnvironment.getApplication());Screen.leftByUser=false
    }
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun sheetAfter(leave:(MainActivity)->Unit):Boolean {
        val store=EventStore(RuntimeEnvironment.getApplication());store.archive(store.save(Event(0,"Chuyến đi mẫu",java.time.LocalDate.now().plusDays(3))),true)
        val main=Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        views(main.get().window.decorView).first { it is android.widget.Button && it.text==tr("Cài đặt") }.performClick();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        views(openTab(main.get())).first { it.tag=="settings_explore" }.performClick();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));views(org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView).first { it.tag=="explore_archive" }.performClick();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertTrue(ReferenceUi.hasOpenSheets(main.get()))
        leave(main.get());main.userLeaving().pause().stop().restart().start().resume()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
        assertEquals("The open page goes with the sheet",ReferenceUi.hasOpenSheets(main.get()),openTab(main.get()).tag=="tab_page_${TabBar.SETTINGS}")
        return ReferenceUi.hasOpenSheets(main.get()).also { main.pause().stop().destroy() }
    }
    @Test fun ownScreensKeepTheSheet() = assertTrue(sheetAfter { it.startActivity(Intent(it,EventEditorActivity::class.java)) })
    @Test fun homeButtonStartsFresh() = assertFalse(sheetAfter { })
    /** Q-187: a home that shows the same data is not built again; one saved event later, it is. */
    @Test fun comingBackRebuildsOnlyWhenSomethingChanged() {
        val store=EventStore(RuntimeEnvironment.getApplication());store.save(Event(0,"Chuyến đi mẫu",java.time.LocalDate.now().plusDays(3)))
        val main=Robolectric.buildActivity(MainActivity::class.java).setup();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
        fun page()=main.get().findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        fun away(change:()->Unit) {
            main.get().startActivity(Intent(main.get(),EventEditorActivity::class.java));main.pause().stop();change()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));main.restart().start().resume();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        }
        org.junit.Assert.assertNotNull("The page of widgets is made meanwhile (BUG-82)",page().findViewWithTag<View>("tab_page_${TabBar.WIDGETS}"))
        away { };shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8)) // a brand-new install writes its defaults once
        val first=page();away { };org.junit.Assert.assertSame("Nothing changed",first,page())
        away { store.save(Event(0,"Hẹn mới",java.time.LocalDate.now().plusDays(9))) }
        org.junit.Assert.assertNotSame("A new event",first,page())
        assertTrue(views(page()).filterIsInstance<android.widget.TextView>().any { it.text.contains("Hẹn mới") })
        main.pause().stop().destroy()
    }
}
