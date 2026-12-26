package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import kotlin.math.abs

/** The pre-baked scene strip and the row thumbnails: alive when handed out, shared, and the same picture as before baking. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SceneBakeTest {
    private val app:Context get()=RuntimeEnvironment.getApplication()
    private val trip=Event(1,"Đà Lạt",LocalDate.now().plusDays(12),lasts=4)

    @Before fun reset() { SceneArt.clearCache() }
    @After fun cleanup() { V7PosterView.onGpu=false;SceneArt.clearCache() }

    private fun bake(day:Boolean,width:Int=412)=SceneArt.loadBaked(app,trip,day,width,1f,-46f,290f,590f)
    private fun paint(view:View):Bitmap {
        view.measure(View.MeasureSpec.makeMeasureSpec(412,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(915,View.MeasureSpec.EXACTLY))
        view.layout(0,0,412,915)
        shadowOf(Looper.getMainLooper()).idle()
        return Bitmap.createBitmap(412,915,Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    @Test fun bakedStripIsAliveSharedAndCapped() {
        for(day in listOf(false,true)) {
            val first=checkNotNull(bake(day))
            assertFalse(first.isRecycled)
            assertEquals(412,first.width);assertEquals(590,first.height)
            assertSame("Tabs share one strip",first,bake(day))
        }
        assertEquals(720,checkNotNull(bake(false,1440)).width)
    }

    @Test fun bakingLeavesTheSharedPictureAlive() {
        val source=checkNotNull(SceneArt.load(app,trip,false))
        checkNotNull(bake(false))
        assertFalse(source.isRecycled)
    }

    @Test fun thumbnailsHandedOutOnTheGpuPathAreAlive() {
        V7PosterView.onGpu=true
        for(scene in StampArt.Scene.entries) {
            val thumb=checkNotNull(SceneArt.loadSceneThumb(app,scene,false,52)) { "$scene" }
            assertFalse("$scene was handed out recycled",thumb.isRecycled)
            assertSame(thumb,SceneArt.loadSceneThumb(app,scene,false,52))
        }
    }

    @Test fun bakedPageLooksLikeTheLayeredOne() {
        for(day in listOf(false,true)) {
            val source=checkNotNull(SceneArt.load(app,trip,day))
            val layered=paint(SceneView(app,day,offsetDp=-46f,fadeStartDp=290f,fadeEndDp=590f).apply { setBitmap(source,day) })
            checkNotNull(bake(day)) // cached, so bind() shows it at once
            val baked=paint(SceneView(app,day,offsetDp=-46f,fadeStartDp=290f,fadeEndDp=590f).apply { bind(trip,day) })
            var worst=0
            for(y in 0 until 915 step 9) for(x in 0 until 412 step 9) {
                val a=layered.getPixel(x,y);val b=baked.getPixel(x,y)
                worst=maxOf(worst,abs(Color.red(a)-Color.red(b)),abs(Color.green(a)-Color.green(b)),abs(Color.blue(a)-Color.blue(b)))
            }
            assertTrue("Baked scene drifted by $worst/255 (day=$day)",worst<=6)
            assertNotEquals("Scene must not be blank",layered.getPixel(206,150),layered.getPixel(206,900))
        }
    }
}
