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

    /** Q-202, Q-205, Q-207, Q-256: on a scene widget an explicitly chosen icon wears the event's colour in the bottom-right corner; an event without an icon stays clean (no default star, matching gon-1/gon-2). */
    @Test fun anIconWearsTheColourOfItsEvent() {
        fun teal(theme:WidgetTheme,icon:String,palette:Int=1):Int {
            val event=Event(1,"Đi Đà Lạt",java.time.LocalDate.now().plusDays(33),palette=palette,icon=icon)
            val image=WidgetRenderer.render(listOf(event),200f,200f,WidgetConfig(theme=theme),RuntimeEnvironment.getApplication())
            // The upper right corner of the picture (Q-260), where nothing is written.
            var count=0;val hsv=FloatArray(3)
            for(x in image.width*55/100 until image.width step 2) for(y in 0 until image.height*3/10 step 2) { android.graphics.Color.colorToHSV(image.getPixel(x,y),hsv);if(hsv[0] in 135f..195f && hsv[1]>.45f) count++ }
            return count
        }
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN)) {
            val own=teal(theme,"✈️");val other=teal(theme,"✈️",palette=2)
            assertTrue("$theme '✈️': $own / $other",own>other+60)
            // No default coloured star when the event has no chosen icon.
            val plainOwn=teal(theme,"");val plainOther=teal(theme,"",palette=2)
            assertEquals("$theme empty icon draws no default star",plainOther,plainOwn)
        }
    }

    /** Two cells on a Find X5 Pro are 88 dp wide: "Ngày đặc biệt" was cut to "Ngày đặc…". */
    @Test fun aShortNameIsWholeOnTheSmallestWidget() {
        val app=RuntimeEnvironment.getApplication();EventStore(app).setLanguage("vi");Lang.load(app)
        val event=Event(1,"Ngày đặc biệt",java.time.LocalDate.now().plusDays(7))
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN)) {
            val names=WidgetRenderer.posterText(WidgetRenderer.plan(listOf(event),88f,55f,WidgetConfig(theme=theme)),88f,55f,theme==WidgetTheme.DAY,java.time.Clock.systemDefaultZone(),rain=theme==WidgetTheme.RAIN).filter { it.kind=="title" }.map { it.text }
            assertEquals(listOf("Ngày đặc biệt"),names)
        }
    }

    /** Q-260: the icon a user picked stands in the upper right corner of the picture, clear of every word. The sheet is for the eye. */
    @Test fun theIconStandsInTheCornerAndNotInThePicture() {
        val app=RuntimeEnvironment.getApplication();EventStore(app).setLanguage("vi");Lang.load(app)
        val today=java.time.LocalDate.now()
        fun event(id:Long,title:String,days:Long,palette:Int,icon:String)=Event(id,title,today.plusDays(days),palette=palette,icon=icon,startDate=today.minusDays(20))
        val many=listOf(event(1,"Đi Đà Lạt",33,1,"✈️"),event(2,"Thi IELTS",61,4,"📚"),event(3,"Ngày cưới",120,3,"❤️"),event(4,"Ngày đi làm đầu tiên",-1204,2,"💼"),event(5,"Sinh nhật mẹ",200,2,"🎂"))
        val shapes=listOf(136f to 80f,204f to 80f,131f to 134f,136f to 160f,198f to 134f,204f to 160f,131f to 289f,265f to 289f,272f to 160f,340f to 160f)
        val z=1.6f;val gap=8f
        for((name,theme,glass) in listOf(Triple("dem",WidgetTheme.NIGHT,0),Triple("ngay",WidgetTheme.DAY,0),Triple("mua",WidgetTheme.RAIN,0),Triple("dem-kinh",WidgetTheme.NIGHT,50))) {
            val rows=listOf(many.take(1),listOf(many[4]),many)
            val sheet=android.graphics.Bitmap.createBitmap(((shapes.sumOf { it.first.toDouble() }+gap*(shapes.size+1))*z).toInt(),((289f+gap)*rows.size*z+gap).toInt(),android.graphics.Bitmap.Config.ARGB_8888)
            val c=android.graphics.Canvas(sheet);c.drawColor(0xff3a4048.toInt());c.scale(z,z)
            rows.forEachIndexed { r,shown ->
                var x=gap
                for((w,h) in shapes) {
                    val image=WidgetRenderer.render(shown,w,h,WidgetConfig(theme=theme,liquid=glass),app,maxPixels=900_000)
                    c.drawBitmap(image,null,android.graphics.RectF(x,gap+r*(289f+gap),x+w,gap+r*(289f+gap)+h),Paint(Paint.FILTER_BITMAP_FLAG));x+=w+gap
                }
            }
            java.io.File(java.io.File("build/test-evidence/widget-icon").apply { mkdirs() },"$name.png").outputStream().use { sheet.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
        }
    }
}
