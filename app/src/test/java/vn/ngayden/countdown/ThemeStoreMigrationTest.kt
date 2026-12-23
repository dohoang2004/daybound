package vn.ngayden.countdown

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Saved settings from 0.1.x keep working after the five themes collapse into Night/Day (Q-131, lát 1). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ThemeStoreMigrationTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun fresh(vararg pairs:Pair<String,Any>):EventStore {
        val prefs=context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
        prefs.edit().clear().apply {
            pairs.forEach { (k,v) -> when(v) { is String -> putString(k,v); is Int -> putInt(k,v); is Boolean -> putBoolean(k,v) } }
        }.commit()
        return EventStore(context)
    }

    @Test fun oldWidgetsMoveToNightDayOnce() {
        // Q-137: widgets saved with the 0.1.x Dawn look switch once to Theo hệ thống (Night/Day); a later pick sticks.
        val store=fresh("widget_theme" to "DAWN","widget_7_config" to EventCodec.widget(WidgetConfig(theme=WidgetTheme.DAWN)).toString())
        assertEquals(WidgetTheme.AUTO,store.config(7).theme)
        assertEquals(WidgetTheme.AUTO,store.defaultWidgetTheme())
        store.setConfig(7,store.config(7).copy(theme=WidgetTheme.DAWN))
        store.setDefaultWidgetTheme(WidgetTheme.DARK)
        assertEquals(WidgetTheme.DAWN,EventStore(context).config(7).theme)
        assertEquals(WidgetTheme.DARK,EventStore(context).defaultWidgetTheme())
    }

    @Test fun glassBecomesRain() {
        val store=fresh("app_theme" to "GLASS")
        assertEquals(AppTheme.RAIN,store.appTheme())
        assertEquals(HomeStyle.V7,store.homeStyle())
    }

    @Test fun oldThemesKeepTheirHomeStyle() {
        // Q-133: everyone moves to V7 once, whatever they had; a later pick sticks.
        assertEquals(HomeStyle.V7,fresh().also { it.appTheme() }.homeStyle())
        assertEquals(HomeStyle.V7,fresh("app_theme" to "OLED").also { it.appTheme() }.homeStyle())
        assertEquals(HomeStyle.V7,fresh("app_theme" to "DAWN").also { it.appTheme() }.homeStyle())
        val picked=fresh("app_theme" to "GRAY","home_style" to "MAGAZINE")
        assertEquals(HomeStyle.V7,picked.homeStyle())
        picked.setHomeStyle(HomeStyle.MAGAZINE)
        assertEquals(HomeStyle.MAGAZINE,picked.homeStyle())
        assertEquals(HomeStyle.MAGAZINE,EventStore(context).homeStyle())
        val light=fresh("app_theme" to "LIGHT")
        assertEquals(AppTheme.LIGHT,light.appTheme())
    }

    @Test fun accentOnlyCustomWhenUserPickedOne() {
        val untouched=fresh("app_theme" to "DAWN")
        ReferenceUi.applyTheme(context)
        assertFalse(untouched.hasAccent())
        assertEquals(0xFFECE6DA.toInt(),ReferenceUi.ACCENT)
        fresh("app_theme" to "DAWN","app_accent" to 1)
        ReferenceUi.applyTheme(context)
        assertEquals(ReferenceUi.ACCENTS[1].second,ReferenceUi.ACCENT)
        assertEquals(android.graphics.Color.WHITE,ReferenceUi.ON_ACCENT)
        fresh("app_theme" to "DAWN","app_accent" to ReferenceUi.DAWN_ACCENT_INDEX)
        ReferenceUi.applyTheme(context)
        assertNull(ReferenceUi.ACCENT_GRADIENT)
        assertEquals(0xFFECE6DA.toInt(),ReferenceUi.ACCENT)
    }
}
