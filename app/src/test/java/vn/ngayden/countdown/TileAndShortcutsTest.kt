package vn.ngayden.countdown

import android.content.Intent
import android.content.res.Configuration
import android.widget.EditText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class TileAndShortcutsTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun localizedContext(language: String) =
        context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language))
        })

    @Test fun quickSettingsTileSubtitlePicksNearestUpcomingEventOrNull() {
        val viContext = localizedContext("vi")
        val enContext = localizedContext("en")
        val clock = Clock.fixed(Instant.parse("2026-12-18T02:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"))
        assertNull(AddEventTileService.buildSubtitle(viContext, emptyList(), clock))

        val past = Event(1L, "Đã qua", LocalDate.of(2026, 12, 10))
        assertNull(AddEventTileService.buildSubtitle(viContext, listOf(past), clock))

        val archived = Event(2L, "Lưu trữ", LocalDate.of(2026, 12, 20), archived = true)
        val nearer = Event(3L, "Giáng sinh", LocalDate.of(2026, 12, 25))
        val farther = Event(4L, "Tết", LocalDate.of(2027, 2, 17))
        assertEquals(
            "Còn 7 ngày · Giáng sinh",
            AddEventTileService.buildSubtitle(viContext, listOf(past, archived, farther, nearer), clock)
        )
        assertEquals(
            "7 days · Giáng sinh",
            AddEventTileService.buildSubtitle(enContext, listOf(past, archived, farther, nearer), clock)
        )

        val tomorrow = Event(6L, "Lương về", LocalDate.of(2026, 12, 19))
        assertEquals("1 day · Lương về", AddEventTileService.buildSubtitle(enContext, listOf(tomorrow), clock))
        val today = Event(5L, "Họp nhóm", LocalDate.of(2026, 12, 18))
        assertEquals(
            "Hôm nay · Họp nhóm",
            AddEventTileService.buildSubtitle(viContext, listOf(nearer, today), clock)
        )
        assertEquals(
            "Today · Họp nhóm",
            AddEventTileService.buildSubtitle(enContext, listOf(nearer, today), clock)
        )
    }

    @Test fun quickSettingsTileOpensTheSmallSheetAndSavesNameWithTypedOrPickedDate() {
        val intent = AddEventTileService.launchIntent(context)
        assertEquals(QuickAddActivity::class.java.name, intent.component?.className)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        for ((typed, title, date) in listOf(
            Triple("Đi bơi", "Đi bơi", LocalDate.now().plusDays(1)),
            Triple("Họp mai 9h", "Họp", LocalDate.now().plusDays(1))
        )) {
            val activity = org.robolectric.Robolectric.buildActivity(QuickAddActivity::class.java, intent).setup().get()
            val sheet = requireNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
            val root = requireNotNull(sheet.window).decorView
            val save = root.findViewWithTag<android.widget.Button>("sheet_done")
            assertTrue(!save.isEnabled)
            root.findViewWithTag<android.widget.EditText>("quick_add_title").setText(typed)
            assertTrue(save.isEnabled)
            save.performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            val saved = EventStore(context).events().single { it.title == title }
            assertEquals(date, saved.date)
            assertEquals(if (typed == title) null else java.time.LocalTime.of(9, 0), saved.time)
            assertTrue(activity.isFinishing)
        }
    }

    @Test fun shortcutsXmlDeclaresAddAndSearchShortcutsAndMainActivityHandlesThem() {
        val parser = context.resources.getXml(R.xml.shortcuts)
        val shortcutIds = mutableListOf<String>()
        val actions = mutableListOf<String>()
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                if (parser.name == "shortcut") {
                    val id = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "shortcutId")
                    if (id != null) shortcutIds.add(id)
                } else if (parser.name == "intent") {
                    val action = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "action")
                    if (action != null) actions.add(action)
                }
            }
            eventType = parser.next()
        }
        assertTrue("add_event shortcut missing: $shortcutIds", "add_event" in shortcutIds)
        assertTrue("search_events shortcut missing: $shortcutIds", "search_events" in shortcutIds)
        assertTrue(MainActivity.ACTION_ADD_EVENT in actions)
        assertTrue(MainActivity.ACTION_SEARCH_EVENTS in actions)

        // Add shortcut opens EventEditorActivity for a new event
        val addIntent = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_ADD_EVENT)
        Robolectric.buildActivity(MainActivity::class.java, addIntent).setup().use { controller ->
            val started = Shadows.shadowOf(controller.get()).nextStartedActivity
            assertNotNull("Expected EventEditorActivity to start", started)
            assertEquals(EventEditorActivity::class.java.name, started.component?.className)
            assertEquals(0L, started.getLongExtra("event_id", 0L))
        }

        // Search shortcut focuses the home search EditText
        val searchIntent = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_SEARCH_EVENTS)
        Robolectric.buildActivity(MainActivity::class.java, searchIntent).setup().use { controller ->
            val searchBox = controller.get().window.decorView.findViewWithTag<EditText>("home_search_input")
            assertNotNull(searchBox)
            assertTrue("Expected search box to have focus", searchBox.isFocused)
        }
    }
}
