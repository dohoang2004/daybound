package vn.ngayden.countdown

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GifEncoderTest {
    private class Frame(private val image:Any) {
        private val type=Class.forName("java.awt.image.BufferedImage")
        val width=type.getMethod("getWidth").invoke(image) as Int
        val height=type.getMethod("getHeight").invoke(image) as Int
        fun pixel(x:Int,y:Int)=type.getMethod("getRGB",Int::class.java,Int::class.java).invoke(image,x,y) as Int
    }
    /** The Android compile classpath has no javax.imageio, the test JVM does. */
    private fun frames(bytes:ByteArray):List<Frame> {
        val io=Class.forName("javax.imageio.ImageIO")
        val type=Class.forName("javax.imageio.ImageReader")
        val reader=(io.getMethod("getImageReadersByFormatName",String::class.java).invoke(null,"gif") as Iterator<*>).next()
        type.getMethod("setInput",Any::class.java).invoke(reader,io.getMethod("createImageInputStream",Any::class.java).invoke(null,ByteArrayInputStream(bytes)))
        val count=type.getMethod("getNumImages",Boolean::class.java).invoke(reader,true) as Int
        return List(count) { Frame(type.getMethod("read",Int::class.java).invoke(reader,it)!!) }
    }

    @Test fun noisyFramesSurviveEveryCodeWidth() {
        // Noise overflows the 4096-entry table several times, so all widths and the clear code are exercised.
        val random=java.util.Random(7)
        val w=211;val h=173
        for(count in listOf(1,2,253,254,255,256,257,511,512,513,3000,w*h)) {
            val pixels=IntArray(w*h) { i -> if(i<count) random.nextInt(0x1000000) or (0xFF shl 24) else 0xFF102030.toInt() }
            val out=ByteArrayOutputStream()
            GifEncoder(out,w,h,listOf(pixels)).apply { frame(pixels,60);finish() }
            val image=frames(out.toByteArray()).single()
            assertEquals(w,image.width);assertEquals(h,image.height)
            if(count<w*h) {
                val last=image.pixel(w-1,h-1)
                for(shift in listOf(16,8,0)) assertEquals("count=$count",(0x102030 shr shift and 255).toFloat(),(last shr shift and 255).toFloat(),12f)
            }
        }
    }

    @Test fun stampGifStartsFinishedAndStaysSmall() {
        val event=Event(1,"Đi Đà Lạt với cả nhà",LocalDate.now().plusDays(23))
        val dir=File("build/test-evidence/share-gif").apply { mkdirs() }
        for(size in EventShare.StampSize.entries) {
            val out=ByteArrayOutputStream()
            EventShare.writeStampGif(RuntimeEnvironment.getApplication(),event,size,out)
            val bytes=out.toByteArray()
            File(dir,"$size.gif").writeBytes(bytes)
            val images=frames(bytes)
            assertTrue("${images.size}",images.size in 25..40)
            assertTrue("$size ${bytes.size}",bytes.size<2_500_000)
        }
    }
}
