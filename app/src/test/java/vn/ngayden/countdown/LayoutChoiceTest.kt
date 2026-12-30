package vn.ngayden.countdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Every layout a user can pick changes the picture on the landscapes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35])
class LayoutChoiceTest {
    private val clock=Clock.fixed(Instant.parse("2026-12-23T03:00:00Z"),ZoneId.of("Asia/Ho_Chi_Minh"))
    private val events=listOf(Event(1,"Về quê",LocalDate.of(2026,12,28)),Event(2,"Tết",LocalDate.of(2027,2,6)),Event(3,"Hẹn",LocalDate.of(2027,3,1)))
    private fun config(style:WidgetStyle)=WidgetConfig(style=style,theme=WidgetTheme.NIGHT,expandToList=false)
    private fun picture(style:WidgetStyle)=WidgetRenderer.render(events,202f,221f,config(style),RuntimeEnvironment.getApplication(),clock=clock)

    @Test fun ringMinimalAndSingleLookDifferent() {
        val single=picture(WidgetStyle.SINGLE);val ring=picture(WidgetStyle.RING);val minimal=picture(WidgetStyle.MINIMAL)
        assertFalse(ring.sameAs(minimal));assertFalse(ring.sameAs(single));assertFalse(minimal.sameAs(single))
    }
    @Test fun todayShowsTheHourInsteadOfTheDate() {
        val meeting=listOf(Event(1,"Họp",LocalDate.of(2026,12,23),time=java.time.LocalTime.of(20,0)))
        val texts=WidgetRenderer.posterText(WidgetRenderer.plan(meeting,202f,221f,config(WidgetStyle.AUTO)),202f,221f,false,clock).map { it.text }
        assertTrue(texts.toString(),texts.any { it.endsWith("20:00") } && "10" in texts && "giờ" in texts)
    }
    @Test fun minimalShowsOnlyNameAndCount() {
        fun texts(style:WidgetStyle)=WidgetRenderer.posterText(WidgetRenderer.plan(events,202f,221f,config(style)),202f,221f,false,clock).map { it.text }
        assertTrue(texts(WidgetStyle.SINGLE).any { "28/12" in it })
        assertEquals(listOf("Về quê","5","ngày").sorted(),texts(WidgetStyle.MINIMAL).sorted())
    }
}
