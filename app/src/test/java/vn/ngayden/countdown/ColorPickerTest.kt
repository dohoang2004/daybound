package vn.ngayden.countdown

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class ColorPickerTest {
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()

    @Test fun spectrumPositionOfColorAtRoundTripsWithinOnePixel() {
        val w=360f;val h=240f
        val points=listOf(
            0f to h*.25f, w to h*.25f, 0f to h*.75f, w to h*.75f, // non-gray corners
            0f to h*.5f, w to h*.5f, w*.5f to h*.2f, w*.5f to h*.8f, // edges
            w*.5f to h*.5f, w*.17f to h*.33f, w*.73f to h*.62f, w*.88f to h*.42f // interior
        )
        for((x,y) in points) {
            val color=ColorPicker.colorAt(x,y,w,h)
            val (px,py)=ColorPicker.positionOf(color,w,h)
            assertTrue("x mismatch at ($x,$y): got $px",abs(px-x)<=1f)
            assertTrue("y mismatch at ($x,$y): got $py",abs(py-y)<=1f)
        }
        // Top and bottom edges are white/black (hue undefined), y must still match.
        for(x in listOf(0f,w*.3f,w*.7f,w)) {
            assertEquals(Color.WHITE,ColorPicker.colorAt(x,0f,w,h))
            assertTrue(abs(ColorPicker.positionOf(ColorPicker.colorAt(x,0f,w,h),w,h).second-0f)<=1f)
            assertEquals(Color.BLACK,ColorPicker.colorAt(x,h,w,h))
            assertTrue(abs(ColorPicker.positionOf(ColorPicker.colorAt(x,h,w,h),w,h).second-h)<=1f)
        }
    }

    @Test fun gridMapsEveryCellBackToItself() {
        val w=360f;val h=240f
        val seen=mutableSetOf<Int>()
        for(row in 0 until ColorPicker.GRID_ROWS) for(col in 0 until ColorPicker.GRID_COLS) {
            val cx=(col+.5f)*w/ColorPicker.GRID_COLS
            val cy=(row+.5f)*h/ColorPicker.GRID_ROWS
            val color=ColorPicker.gridColorAt(cx,cy,w,h)
            assertEquals(ColorPicker.gridCell(col,row),color)
            assertEquals(col to row,ColorPicker.gridCellOf(color))
            assertTrue("duplicate grid colour at ($col,$row)",seen.add(color))
        }
        assertNull(ColorPicker.gridCellOf(Color.rgb(12,34,56)))
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun popupSpectrumDrawsExactColorAtAndAppliesTouchedColor() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            var picked:Int?=null
            ColorPicker.show(activity,tr("Màu đầu"),Color.rgb(12,34,56)) { picked=it }
            shadowOf(Looper.getMainLooper()).idle()
            val dialog=ShadowDialog.getLatestDialog()
            assertNotNull(dialog)
            val root=dialog.window!!.decorView
            // Switch to spectrum tab and render plane.
            views(root).filterIsInstance<Button>().first { it.text.toString()==tr("Quang phổ") }.performClick()
            val plane=root.findViewWithTag<View>("color_plane")
            plane.measure(View.MeasureSpec.makeMeasureSpec(300,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(200,View.MeasureSpec.EXACTLY))
            plane.layout(0,0,300,200)
            val bitmap=Bitmap.createBitmap(300,200,Bitmap.Config.ARGB_8888)
            plane.draw(Canvas(bitmap))
            // Sample points away from the rounded corners and away from the initial indicator.
            for((sx,sy) in listOf(60 to 50,150 to 100,240 to 150)) {
                assertEquals(ColorPicker.colorAt(sx.toFloat(),sy.toFloat(),300f,200f),bitmap.getPixel(sx,sy))
            }
            // Touch spectrum at (210, 120) and verify apply returns colorAt(210, 120).
            val expected=ColorPicker.colorAt(210f,120f,300f,200f)
            plane.dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,210f,120f,0))
            plane.dispatchTouchEvent(MotionEvent.obtain(0,10,MotionEvent.ACTION_UP,210f,120f,0))
            val hex=views(root).filterIsInstance<EditText>().first().text.toString()
            assertEquals(expected,Color.parseColor(hex))
            views(root).filterIsInstance<Button>().first { it.text.toString()==tr("Áp dụng") }.performClick()
            assertEquals(expected,picked)
        }
    }
}
