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
        val light=fresh("app_theme" to "LIGHT")
        assertEquals(AppTheme.LIGHT,light.appTheme())
    }

    private fun androidContrast(a:Int,b:Int):Double {
        val x=android.graphics.Color.luminance(a)+.05;val y=android.graphics.Color.luminance(b)+.05
        return maxOf(x,y)/minOf(x,y)
    }
    @Test fun accentIsTheThemesOwnAndTheOldKeyIsOnlyRead() {
        val untouched=fresh("app_theme" to "DAWN")
        ReferenceUi.applyTheme(context)
        assertFalse(untouched.hasAccent())
        assertEquals(0xFFECE6DA.toInt(),ReferenceUi.ACCENT)
        // CAT-GIAM #2: the accent colour is cut; a saved app_accent still reads but no longer shows.
        fresh("app_theme" to "DAWN","app_accent" to 1)
        ReferenceUi.applyTheme(context)
        assertEquals(1,EventStore(context).accentIndex())
        assertEquals(0xFFECE6DA.toInt(),ReferenceUi.ACCENT)
        // Every theme keeps its own accent readable on its buttons and by itself on the page of the day.
        for(theme in listOf("DAWN","LIGHT","RAIN")) {
            fresh("app_theme" to theme)
            ReferenceUi.applyTheme(context)
            val on=androidContrast(ReferenceUi.ON_ACCENT,ReferenceUi.ACCENT);val page=androidContrast(ReferenceUi.ACCENT,ReferenceUi.BACKGROUND)
            assertTrue("$theme $on",on>=3.4);assertTrue("$theme $page",page>=3.0)
        }
        fresh("app_theme" to "DAWN","app_accent" to ReferenceUi.DAWN_ACCENT_INDEX)
        ReferenceUi.applyTheme(context)
        assertNull(ReferenceUi.ACCENT_GRADIENT)
        assertEquals(0xFFECE6DA.toInt(),ReferenceUi.ACCENT)
    }
}
