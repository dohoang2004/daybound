package vn.ngayden.countdown

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Q-223: words to tap are 14 or 12, whole, at every text size a phone offers. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],qualifiers="vi-rVN-w360dp-h804dp-xxxhdpi")
class PicksTest {
    private val groups=listOf(
        listOf("1 ngày","2 ngày","3 ngày","5 ngày","1 tuần","2 tuần","4 tuần","2 tháng","3 tháng","Khác…") to 5,
        listOf("10 min","30 min","1 hour","2 hours","1 day","2 days","1 week","2 weeks","4 weeks","Other…") to 5,
        listOf("7:00","9:00","12:00","20:00","…") to 5,listOf("7 AM","9 AM","12 PM","8 PM","…") to 5,
        listOf("Hôm nay","Đến rồi!","Chúc mừng","Đi thôi") to 4,listOf("Hôm nay","Ngày mai","1 tuần","1 tháng","…") to 5,listOf("Today","Tomorrow","1 week","1 month","…") to 5)
    @Test fun everyWordIsWholeAndNeverSmallerThanTwelve() {
        for(scale in listOf(1f,1.15f,1.3f)) {
            RuntimeEnvironment.setFontScale(scale)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { c -> for((names,columns) in groups) {
                val host=android.widget.LinearLayout(c.get()).apply { orientation=android.widget.LinearLayout.VERTICAL };val density=c.get().resources.displayMetrics
                val box=ReferenceUi.picks(host,names,columns) {}
                host.measure(View.MeasureSpec.makeMeasureSpec((304*density.density).toInt(),View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED);host.layout(0,0,host.measuredWidth,host.measuredHeight)
                val sizes=names.indices.map { i -> box.findViewWithTag<TextView>("pick_$i").run {
                    assertEquals("$scale $text",1,layout.lineCount);assertTrue("$scale $text",layout.getLineWidth(0)<=width);assertTrue("$scale $text ${width/density.density}",width/density.density>=36f);textSize/density.scaledDensity } }
                assertEquals("$scale $names",1,sizes.distinct().size);assertTrue("$scale $sizes",sizes[0]>11.9f)
                if(scale<1.2f && names.size<=5) assertEquals("$scale $names stay on one line",1,(box as ViewGroup).childCount)
            }
                for(names in listOf(listOf("Năm","Tháng","Tuần","Ngày","Giờ","Phút","Giây"),listOf("Years","Months","Weeks","Days","Hours","Minutes","Seconds"),listOf("T2","T3","T4","T5","T6","T7","CN"))) {
                    val host=android.widget.LinearLayout(c.get()).apply { orientation=android.widget.LinearLayout.VERTICAL };val density=c.get().resources.displayMetrics
                    val box=ReferenceUi.track(host,names,{ it==1 }) {}
                    host.measure(View.MeasureSpec.makeMeasureSpec((304*density.density).toInt(),View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED);host.layout(0,0,host.measuredWidth,host.measuredHeight)
                    names.indices.forEach { i -> box.findViewWithTag<TextView>("pick_$i").run {
                        assertEquals("$scale $text",1,layout.lineCount);assertTrue("$scale $text",layout.getLineWidth(0)<=width && right<=(parent as View).width);assertTrue("$scale $text ${width/density.density}",width/density.density>=35.9f) } }
                }
            }
        }
        RuntimeEnvironment.setFontScale(1f)
    }
}
