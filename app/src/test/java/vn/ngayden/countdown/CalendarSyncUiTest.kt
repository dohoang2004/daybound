package vn.ngayden.countdown

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w424dp-h924dp-xxhdpi")
class CalendarSyncUiTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private fun views(root: View): List<View> =
        listOf(root) + if (root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }
    private fun sync(activity: android.app.Activity): View = openFold(openTab(activity), "settings_calendar_sync")
    private fun latestRoot(): View { settle(); return ShadowDialog.getLatestDialog().window!!.decorView }

    @Before fun reset() {
        app.getSharedPreferences("ngayden_v1", Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(app).setLanguage("vi")
        Lang.load(app)
        shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
    }

    @After fun restore() {
        EventStore(app).setLanguage("vi")
        Lang.load(app)
    }

    @Test fun withoutPermissionsShowsExplanationAndStaysOff() {
        val store = EventStore(app)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString() == tr("Cài đặt") }.performClick()
            settle()

            val syncRoot = sync(activity)
            assertTrue("Off, there is a switch and nothing to choose",views(syncRoot).none { it.tag == "sync_calendar" || it.tag == "sync_now_btn" })

            val toggle = views(syncRoot).filterIsInstance<Switch>().first { it.tag == "sync_toggle_enabled" }
            assertFalse(toggle.isChecked)
            toggle.isChecked = true
            settle()

            // Simulate user denying permission dialog.
            activity.onRequestPermissionsResult(
                82,
                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
                intArrayOf(PackageManager.PERMISSION_DENIED, PackageManager.PERMISSION_DENIED)
            )
            settle()

            assertFalse(store.syncEnabled())
            val noteAfter = views(sync(activity)).filterIsInstance<TextView>().first { it.tag == "sync_permission_note" }
            assertEquals(tr("Cần quyền đọc và ghi lịch để đồng bộ."), noteAfter.text.toString())
            val toggleAfter = views(sync(activity)).filterIsInstance<Switch>().first { it.tag == "sync_toggle_enabled" }
            assertFalse(toggleAfter.isChecked)
        }
    }

    @Test fun enablingDoesNotKeepAPersonalCalendarPickedEarlier() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        val store = EventStore(app)
        store.setSyncCalendarId(4L)
        store.setSyncCalendarName("someone@gmail.com")

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString() == tr("Cài đặt") }.performClick()
            settle()
            views(sync(activity)).filterIsInstance<Switch>().first { it.tag == "sync_toggle_enabled" }.isChecked = true
            settle()
            assertTrue(store.syncEnabled())
            assertEquals(0L, store.syncCalendarId())
            assertTrue(views(sync(activity)).any { it.tag == "sync_pick_note" })
        }
    }

    @Test fun withPermissionsToggleAndPullModePersistInStore() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        val store = EventStore(app)
        store.setSyncCalendarId(7L)
        store.setSyncCalendarName("Daybound")

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString() == tr("Cài đặt") }.performClick()
            settle()

            val syncRoot = sync(activity)
            // No permission warning when permissions are granted.
            assertNull(views(syncRoot).firstOrNull { it.tag == "sync_permission_note" })

            // Enable sync.
            val toggle = views(syncRoot).filterIsInstance<Switch>().first { it.tag == "sync_toggle_enabled" }
            toggle.isChecked = true
            settle()
            assertTrue(store.syncEnabled())

            // Switch pull modes.
            views(sync(activity)).first { it.tag == "sync_pull" }.performClick();settle();views(ReferenceUi.lastMenu!!.contentView).first { it.tag == "sync_pull_all" }.performClick()
            settle()
            assertTrue(store.syncPullAll())

            views(sync(activity)).first { it.tag == "sync_pull" }.performClick();settle();views(ReferenceUi.lastMenu!!.contentView).first { it.tag == "sync_pull_tagged" }.performClick()
            settle()
            assertFalse(store.syncPullAll())

            // Disable sync -> confirmation sheet asks whether to keep or delete synced events.
            val toggleOn = views(sync(activity)).filterIsInstance<Switch>().first { it.tag == "sync_toggle_enabled" }
            assertTrue(toggleOn.isChecked)
            toggleOn.isChecked = false
            settle()

            val confirmRoot = latestRoot()
            val confirmTexts = views(confirmRoot).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(confirmTexts.any { it.contains("Xoá các sự kiện Daybound đã thêm vào lịch?") })
            views(confirmRoot).first { it.tag == "sync_off_keep" }.performClick()
            settle()

            assertFalse(store.syncEnabled())
        }
    }

    @Test fun calMapRoundTripAndMissingCalendarNoticeWork() {
        val store = EventStore(app)
        val entry = EventStore.CalMapEntry(eventId = 101L, calEventId = 555L, storedDbFp = "db1", storedCalFp = "cal1")
        store.putCalMapEntry(entry)
        assertEquals(mapOf(101L to entry), store.calMap())
        store.removeCalMapEntry(101L)
        assertTrue(store.calMap().isEmpty())

        // Missing calendar notice shows dialog when opening Settings and clears the flag.
        store.setSyncMissingNotice(true)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString() == tr("Cài đặt") }.performClick()
            settle()
            assertFalse(store.syncMissingNotice())
            val dialogTexts = views(latestRoot()).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(dialogTexts.any { it.contains("Lịch đã chọn không còn trên máy") })
        }
    }
}
