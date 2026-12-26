package vn.ngayden.countdown

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class LanguageTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun english(on:Boolean) { EventStore(context).setLanguage(if(on) "en" else "vi");Lang.load(context) }
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun slots(text:String)=Regex("%[0-9]*[sd]").findAll(text).count()
    @Test fun searchWithoutAccentsFindsAccentedNames() {
        assertTrue(Lang.finds("Họp tổ","hop to"));assertTrue(Lang.finds("Đi Đà Lạt","da l"));assertTrue(Lang.finds("Thử","thu"))
        assertTrue(Lang.finds("Thử","thử"));assertFalse(Lang.finds("Thu tiền","thử"));assertFalse(Lang.finds("Họp","hat"))
    }
    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit();Lang.load(context) }
    @After fun back() = english(false)

    @Test fun everyTranslatedStringHasEnglishWithTheSameSlots() {
        val sources=File("src/main/java/vn/ngayden/countdown").listFiles { file -> file.extension=="kt" && file.name!="Lang.kt" }!!
        assertTrue(sources.size>10)
        val keys=sources.flatMap { file -> Regex("""\btr\("((?:[^"\\]|\\.)*)"""").findAll(file.readText()).map { it.groupValues[1] }.toList() }
            .map { it.replace("\\n","\n").replace("\\\"","\"").replace("\\\\","\\") }.toSet()
        assertTrue(keys.size>300)
        val enums=RepeatUnit.entries.map { it.vi }+DisplayMode.entries.map { it.vi }+CountUnit.entries.map { it.vi }+DateStyle.entries.map { it.vi }+
            AfterPolicy.entries.map { it.vi }+WidgetStyle.entries.map { it.vi }+AppTheme.entries.map { it.vi }+WidgetTheme.entries.map { it.vi }+
            GlassStyle.entries.map { it.vi }+GlassSheen.entries.map { it.vi }+GradientStyle.entries.map { it.vi }+ColorHarmony.Kind.entries.map { it.vi }+
            NumberFont.entries.map { it.vi }+WidgetBorder.entries.map { it.vi }+ProgressStyle.entries.map { it.vi }+PhotoFrame.entries.map { it.vi }+
            ShareStyle.entries.map { it.vi }+WidgetRenderer.palettes.map { it.name }
        val missing=(keys+enums).filter { it !in Lang.EN }
        assertEquals("Missing English: $missing",emptyList<String>(),missing)
        val mismatched=keys.filter { key -> Lang.EN.getValue(key).split('|').any { slots(it)!=slots(key) } }
        assertEquals("Placeholder mismatch: $mismatched",emptyList<String>(),mismatched)
    }

    @Test fun lightPickerSaysDayNotDays() {
        english(true)
        assertEquals("Night",AppTheme.DAWN.label);assertEquals("Day",AppTheme.LIGHT.label)
        val home=File("src/main/java/vn/ngayden/countdown/MainActivity.kt").readText()
        assertFalse("tr(\"Ngày\") with no number reads Days in English",home.contains("tr(\"Ngày\")"))
    }

    @Test fun englishSwitchesCounterHomeAndPluralsBackAndForth() {
        val soon=Event(0,"Trip",LocalDate.now().plusDays(1),display=DisplayMode.CUSTOM,units=setOf(CountUnit.DAYS))
        assertEquals("ngày",Countdown.counter(soon).unit)
        english(true)
        assertEquals("day",Countdown.counter(soon).unit)
        assertEquals("days",Countdown.counter(soon.copy(date=LocalDate.now().plusDays(3))).unit)
        assertEquals("Every 2 weeks",Countdown.repeatLabel(soon.copy(repeat=RepeatUnit.WEEKS,interval=2)))
        assertEquals("Tue 15/12",Countdown.shortDate(LocalDate.of(2026,12,15)))
        assertEquals("Sun 20/12",Countdown.shortDate(LocalDate.of(2026,12,20)))
        assertEquals("Thu 24/12",Countdown.shortDate(LocalDate.of(2026,12,24)))
        assertEquals("Tue 15/12",Countdown.todayHeaderDate(LocalDate.of(2026,12,15)))
        val clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-15T06:00:00Z"),java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
        assertEquals("Sun 20/12 · monthly",Countdown.shortDate(Event(1,"Card",LocalDate.of(2026,12,20),repeat=RepeatUnit.MONTHS),clock))
        assertEquals("Thu 24/12 · 09:00 · every 2 weeks",Countdown.shortDate(Event(2,"Meet",LocalDate.of(2026,12,24),time=java.time.LocalTime.of(9,0),repeat=RepeatUnit.WEEKS,interval=2),clock))
        assertEquals("Imported 1 event",tr("Đã nhập %s sự kiện",1))
        assertEquals("Imported 4 events",tr("Đã nhập %s sự kiện",4))
        assertEquals("Today",tr(Event(0,"x",LocalDate.now()).todayMessage))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val texts=views(controller.get().window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(texts.toString(),"Events" in texts)
            assertFalse(texts.toString(),"Sự kiện" in texts)
        }
        english(false)
        assertEquals("Hôm nay",tr("Hôm nay"))
        // Robolectric runs in en-US, so following the device means English.
        EventStore(context).setLanguage("auto");Lang.load(context)
        assertTrue(Lang.english)
    }
}
