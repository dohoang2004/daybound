package vn.ngayden.countdown

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The size of a text that is not one of [ReferenceUi.TEXT_SIZES]. Signs and the big count of a day that fits its room are pictures. */
internal fun offScale(t:TextView):String? {
    if(t is AutoFitTextView || t is CircleAction || t.autoSizeTextType!=TextView.AUTO_SIZE_TEXT_TYPE_NONE || t.text.trim().length<2) return null
    val d=t.resources.displayMetrics.scaledDensity
    val sizes=(t.text as? Spanned)?.getSpans(0,t.text.length,AbsoluteSizeSpan::class.java).orEmpty().map { if(it.dip) it.size.toFloat() else it.size/d }.ifEmpty { listOf(t.textSize/d) }
    return sizes.filter { size -> ReferenceUi.TEXT_SIZES.none { kotlin.math.abs(it-size)<.06f } }.joinToString().ifEmpty { null }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w411dp-h891dp-xxhdpi")
class TextSizesTest {
    private fun all(v:View):List<View> = listOf(v)+if(v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun off(a:Activity)=all(a.window.decorView).filterIsInstance<TextView>().mapNotNull { t -> offScale(t)?.let { "${a.javaClass.simpleName}: ${t.text.take(30)} ($it)" } }

    @Test fun every_text_is_one_of_six_sizes() {
        val store=EventStore(RuntimeEnvironment.getApplication())
        val first=store.save(Event(0,"Tết",date=LocalDate.now().plusDays(45),notes="Chuẩn bị quà tết",location="Hà Nội",checklist=listOf(CheckItem("Dọn nhà"),StudyPlan.dated("Mua hoa",LocalDate.now().plusDays(2)))))
        store.save(Event(0,"Sinh nhật mẹ",date=LocalDate.now().plusDays(9)))
        val app=RuntimeEnvironment.getApplication();val shadow=shadowOf(AppWidgetManager.getInstance(app))
        val id=shadow.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        shadow.putWidgetInfo(id,AppWidgetProviderInfo().apply { provider=ComponentName(app,Widget2x2::class.java) })
        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT)) {
            store.setAppTheme(theme)
            for(type in listOf(MainActivity::class.java,DayActivity::class.java,EventEditorActivity::class.java,WidgetConfigureActivity::class.java)) Robolectric.buildActivity(type,Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id).putExtra("event_id",first.id)).setup().use { c ->
                val texts=all(c.get().window.decorView).filterIsInstance<TextView>()
                assertTrue("$type ${texts.size}",texts.size>5)
                assertEquals("$theme",emptyList<String>(),off(c.get()))
            }
        }
    }
}
