package vn.ngayden.countdown

import android.graphics.Paint
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetIconsTest {
    @Test fun everyIconIsUniqueAndHasAGlyphInTheFont() {
        val icons=WidgetIcons.SHELVES.flatMap { WidgetIcons.split(it.second) }
        assertEquals(icons.size,icons.toSet().size)
        val paint=Paint().apply { typeface=WidgetIcons.fonts(RuntimeEnvironment.getApplication())!![1] }
        icons.forEach { icon ->
            val glyph=WidgetIcons.glyph(WidgetIcons.stored(icon))
            assertNotNull(icon,glyph)
            assertTrue(icon,paint.hasGlyph(glyph!!))
        }
        assertNull(WidgetIcons.glyph("👾"));assertNull(WidgetIcons.glyph(""))
    }
    @Test fun iconsOfOlderVersionsKeepAGlyph() {
        listOf("☁️","🎮","🎂","✈️","❤️","🎓","🎉","🏠","🏖️","💰","⭐","📅","🎁","💍","⚽","🎵","🚗","🐾","🏆","☀️","🎄","❄️","🧧","🏮","🎃","🕯️",
            "📚","💼","📝","🧪","💪","🏃","🧘","💊","🏔️","🗺️","🚆","⛺","👶","💒","🐶","🐱","🌸","🌙","☕","🎬","🎭").forEach { assertNotNull(it,WidgetIcons.glyph(it)) }
    }

    /** Q-202: on a landscape the icon wears the colours of its number; white is for Legacy. */
    @Test fun anIconWearsTheColourOfItsEvent() {
        fun teal(theme:WidgetTheme,icon:String):Int {
            val event=Event(1,"Đi Đà Lạt",java.time.LocalDate.now().plusDays(33),palette=1,icon=icon)
            val image=WidgetRenderer.render(listOf(event),200f,200f,WidgetConfig(theme=theme),RuntimeEnvironment.getApplication())
            // Where the sun stands; the number is on the other side.
            var count=0;val hsv=FloatArray(3)
            for(x in image.width*55/100 until image.width step 2) for(y in 0 until image.height/2 step 2) { android.graphics.Color.colorToHSV(image.getPixel(x,y),hsv);if(hsv[0] in 135f..195f && hsv[1]>.45f) count++ }
            return count
        }
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN)) {
            val with=teal(theme,"✈️");val without=teal(theme,"")
            assertTrue("$theme: $with / $without",with>without+80)
        }
    }
}
