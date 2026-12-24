package vn.ngayden.countdown

import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.SeekBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w393dp-h852dp-xxhdpi")
class ColorPickerTest {
    private fun near(a:Int,b:Int)=abs(Color.red(a)-Color.red(b))<=1 && abs(Color.green(a)-Color.green(b))<=1 && abs(Color.blue(a)-Color.blue(b))<=1

    @Test fun hueSaturationAndLightnessLeadBackToTheSameColour() {
        for(r in 0..255 step 51) for(g in 0..255 step 51) for(b in 0..255 step 51) {
            val color=Color.rgb(r,g,b);val (h,s,l)=ColorPicker.toHsl(color)
            assertTrue("$r $g $b",near(color,ColorPicker.hsl(h,s,l)))
        }
    }
    @Test fun codesAreReadWithAndWithoutAlpha() {
        assertEquals(0xFF46C86E.toInt(),ColorPicker.parse("#46C86E"));assertEquals(0x8046C86E.toInt(),ColorPicker.parse(" 8046c86e "))
        for(bad in listOf("","#","#12345","#GG0000","#123456789")) assertNull(bad,ColorPicker.parse(bad))
        assertEquals("#46C86E",ColorPicker.hex(0xFF46C86E.toInt()));assertEquals("#8046C86E",ColorPicker.hex(0x8046C86E.toInt()))
    }
    @Test fun dotsAreAllDifferent() { assertEquals(32,ColorPicker.dots.toSet().size) }

    @Test fun dotsSlidersAndCodeAllChooseTheColourThatIsKept() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            var picked:Int?=null
            fun open(from:Int):View { ColorPicker.show(controller.get(),"Màu đầu",from,sample="44 ngày") { picked=it };shadowOf(Looper.getMainLooper()).idle();return ShadowDialog.getLatestDialog().window!!.decorView }
            fun code(root:View)=root.findViewWithTag<EditText>("color_hex").text.toString()
            fun drag(root:View,tag:String,value:Int) { val bar=root.findViewWithTag<SeekBar>(tag);bar.progress=value;shadowOf(bar).onSeekBarChangeListener.onProgressChanged(bar,value,true) }

            var root=open(Color.rgb(12,34,56))
            root.findViewWithTag<View>("color_dot_12").performClick()
            assertEquals(ColorPicker.hex(ColorPicker.dots[12]),code(root));assertTrue(root.findViewWithTag<View>("color_dot_12").isSelected)
            root.findViewWithTag<View>("sheet_done").performClick();assertEquals(ColorPicker.dots[12],picked)

            root=open(0x80336699.toInt())
            drag(root,"color_hue",0);assertEquals("The alpha stays",0x80,Color.alpha(ColorPicker.parse(code(root))!!))
            assertTrue(Color.red(ColorPicker.parse(code(root))!!)>Color.blue(ColorPicker.parse(code(root))!!))

            root=open(Color.rgb(20,120,220))
            drag(root,"color_tone",0);assertEquals("#000000",code(root))
            drag(root,"color_tone",50);assertTrue("Black forgets no hue",Color.blue(ColorPicker.parse(code(root))!!)>Color.red(ColorPicker.parse(code(root))!!))
            root.findViewWithTag<EditText>("color_hex").setText("#FF8800")
            root.findViewWithTag<View>("sheet_cancel").performClick();assertEquals("× keeps the old one",ColorPicker.dots[12],picked)
        }
    }
}
