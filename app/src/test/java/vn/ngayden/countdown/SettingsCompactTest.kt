package vn.ngayden.countdown

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.Switch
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
import java.time.Duration
import java.time.LocalDate

/** Q-254 / CAT-GIAM: the settings page of c2-8 — three pills of light, one glass switch, seven doors straight on the page,
 * and the three tab pages standing on the scene of the first day, cropped to the foot of the hill. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w424dp-h924dp-xxhdpi")
class SettingsCompactTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600)) }
    private fun settings(activity:android.app.Activity):ViewGroup {
        views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
        settle()
        return openTab(activity)
    }
    private fun openTab(activity:android.app.Activity,tab:Int) {
        val bar=activity.window.decorView.findViewWithTag<ViewGroup>("tab_bar")!!
        (0 until bar.childCount).map(bar::getChildAt)[tab].performClick()
        settle()
    }

    @Before fun clear() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi");Lang.load(context)
    }
    @After fun weatherOff() { Weather.save(context,Weather.Config()) }

    @Test fun threeLightsNoRainNoAccentAndSevenDoors() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val page=settings(controller.get())
            val tags=views(page).mapNotNull { it.tag as? String }
            // The light is three pills; the rain background is no longer a choice (CAT-GIAM #4).
            assertEquals(listOf("app_bg_SYSTEM","app_bg_DAWN","app_bg_LIGHT"),tags.filter { it.startsWith("app_bg_") })
            // The options that are cut are gone from the page.
            assertTrue(tags.none { it.startsWith("accent_dot_") || it=="settings_accent" || it=="settings_accent_name" })
            assertTrue(tags.none { it=="settings_home_style" || it=="settings_defaults" || it=="settings_look" || it=="settings_general" })
            // Seven doors, in the order of c2-8, all of them lines.
            val doors=views(page).filterIsInstance<LineRow>().filter { it.isShown }.map { it.tag }
            assertEquals(listOf("settings_reminders","settings_calendar_sync","settings_weather","settings_import_backup","settings_language","settings_explore","settings_about"),doors)
            // One switch for the glass, straight under the light.
            assertEquals(1,views(page).count { it is Switch && it.tag=="settings_liquid" })
        }
    }

    @Test fun everyDoorStillHoldsWhatItUsedTo() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get();val page=settings(activity)
            val reminders=openFold(page,"settings_reminders")
            assertNotNull(reminders.findViewWithTag<View>("morning_summary"))
            assertNotNull("The old defaults sheet lives on as one row",reminders.findViewWithTag<View>("defaults_reminders"))
            val weather=openFold(page,"settings_weather")
            assertNotNull(weather.findViewWithTag<View>("weather_on"))
            assertNull("The separate weather switches are cut",weather.findViewWithTag<View>("weather_widgets"))
            assertNull(weather.findViewWithTag<View>("weather_theme"))
            assertNull(weather.findViewWithTag<View>("weather_morning"))
            weather.findViewWithTag<Switch>("weather_on").isChecked=true;settle()
            assertNotNull("Place and city are one row",weather.findViewWithTag<View>("weather_source"))
            assertTrue("On means the chip and the morning card",Weather.config.widgets && Weather.config.morning)
            val data=openFold(page,"settings_import_backup")
            assertNotNull(data.findViewWithTag<View>("cloud_backup"));assertNotNull(data.findViewWithTag<View>("backup_import"))
            assertNotNull(data.findViewWithTag<View>("backup_export"));assertNotNull(data.findViewWithTag<View>("settings_leave"))
            val about=openFold(page,"settings_about")
            assertNotNull(about.findViewWithTag<View>("settings_app_icon"))
            assertNotNull(about.findViewWithTag<View>("settings_footer_license"))
            if(Updates.ours(activity)) assertNotNull("The weekly question stays with the about",about.findViewWithTag<View>("settings_updates"))
            // The language menu opens from the row itself, without a fold.
            page.findViewWithTag<View>("settings_language").performClick();settle()
            val langs=views(ReferenceUi.lastMenu!!.contentView).mapNotNull { it.tag as? String }.filter { it.startsWith("lang_") }
            assertEquals(listOf("lang_auto","lang_vi","lang_en"),langs)
            ReferenceUi.lastMenu!!.dismiss()
        }
    }

    @Test fun oneGlassSwitchMovesAppAndWidgetsTogether() {
        val store=EventStore(context)
        store.setLiquidGlass(false);store.chooseWidgetGlass(false)
        val manager=shadowOf(AppWidgetManager.getInstance(context))
        val own=manager.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        store.setConfig(own,WidgetConfig(theme=WidgetTheme.NIGHT))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val page=settings(controller.get())
            val toggle=page.findViewWithTag<Switch>("settings_liquid")
            assertFalse(toggle.isChecked)
            toggle.isChecked=true;settle()
            assertTrue("The widget glass follows the app",store.widgetGlass()>0)
            assertEquals(store.widgetGlassStep(),store.config(own).liquid)
            if(LiquidGlass.supported) { assertTrue(store.liquidGlass()>0);assertEquals(store.liquidGlassStep(),LiquidGlass.level) }
            toggle.isChecked=false;settle()
            assertEquals(0,store.liquidGlass());assertEquals(0,store.widgetGlass())
            assertEquals(0,store.config(own).liquid);assertEquals(0,LiquidGlass.level)
        }
    }

    @Test fun theHomeMenuKeepsNoSortByName() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()=="Menu" }.performClick();settle()
            val titles=views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<LineRow>().map { it.title }
            assertFalse("CAT-GIAM #27: the home counts by date, a day that should stand first is pinned",titles.any { it==tr("Theo tên") || it==tr("Theo ngày") })
            assertTrue(titles.any { it==tr("Lưu trữ") })
            ReferenceUi.lastMenu!!.dismiss()
        }
    }

    @Test fun oldKeysReadWithoutError() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit()
            .putString("app_theme","RAIN").putInt("app_accent",2).putBoolean("sort_by_name",true).commit()
        val store=EventStore(context)
        assertEquals(AppTheme.RAIN,store.appTheme()) // a saved rain background still reads
        assertEquals(2,store.accentIndex())          // the old accent key still reads, unused
        assertFalse("The old sort key is skipped, the home counts by date",store.sortByName())
        ReferenceUi.applyTheme(context)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val page=settings(controller.get())
            // The rain background shows as the night pill, the only one of the three.
            assertTrue(page.findViewWithTag<View>("app_bg_DAWN").isSelected)
            assertFalse(page.findViewWithTag<View>("app_bg_LIGHT").isSelected)
            assertTrue(views(page).none { it.tag?.toString()?.startsWith("accent_dot_")==true })
        }
    }

    @Test fun threeTabsStandOnTheHillFootScene() {
        EventStore(context).save(Event(0,"Đi chơi",LocalDate.now().plusDays(12),icon="⛰️"))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            for(tab in listOf(TabBar.TASKS,TabBar.WIDGETS,TabBar.SETTINGS)) {
                openTab(activity,tab)
                val scene=openTab(activity).findViewWithTag<SceneView>("tab_scene")
                assertNotNull("tab $tab stands on the scene of the first day",scene)
                assertEquals("The view is lowered to the foot of the hill",-400f,scene.offsetDp,0.01f)
                val night=ReferenceUi.theme!=AppTheme.LIGHT
                assertEquals(if(night) 20f else -130f,scene.fadeStartDp,0.01f)
                assertEquals(if(night) 320f else 270f,scene.fadeEndDp,0.01f)
            }
        }
    }

    @Test fun withoutEventsTheTabsKeepThePosterSky() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            openTab(controller.get(),TabBar.SETTINGS)
            val page=openTab(controller.get())
            assertNull(page.findViewWithTag<View>("tab_scene"))
            assertNotNull(page.findViewWithTag<View>("form_sky"))
        }
    }
}