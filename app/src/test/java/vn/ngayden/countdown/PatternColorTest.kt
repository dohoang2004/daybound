package vn.ngayden.countdown

import android.content.Intent
import android.graphics.Color
import android.os.Looper
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.LocalDate

/** Q-228: the pattern of an event has a colour of its own, on Legacy and on the classic backgrounds. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],qualifiers="vi-rVN-w363dp-h792dp-xxhdpi")
class PatternColorTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private val event=Event(1,"Mốc",LocalDate.now().plusDays(16),pattern=2)
    @Before fun vietnamese() { EventStore(context).setLanguage("vi");Lang.load(context) }

    @Test fun theColourIsKeptAndOldEventsHaveNone() {
        val back=EventCodec.decode(EventCodec.encode(event.copy(patternColor=0xFF22CC88.toInt())))
        assertEquals(0xFF22CC88.toInt(),back.patternColor);assertNull(EventCodec.decode(EventCodec.encode(event)).patternColor)
    }
    @Test fun everyBackgroundThatHasAPatternShowsItsColour() {
        for(theme in listOf(WidgetTheme.LEGACY,WidgetTheme.DARK,WidgetTheme.LIGHT,WidgetTheme.EVENT)) for(pattern in listOf(2,WidgetPatterns.FIRST+1)) {
            fun greens(colour:Int?):Int { val b=WidgetRenderer.render(listOf(event.copy(pattern=pattern,patternColor=colour)),160f,160f,WidgetConfig(theme=theme),context);var n=0
                for(x in 0 until b.width step 2) for(y in 0 until b.height step 2) { val p=b.getPixel(x,y);if(Color.green(p)>Color.red(p)+40 && Color.green(p)>Color.blue(p)+40) n++ };return n }
            val before=greens(null);val after=greens(Color.GREEN);assertTrue("$theme $pattern: $before -> $after",after>before+20)
        }
    }
    @Test fun theRowComesWithThePattern() {
        val store=EventStore(context);val saved=store.save(event.copy(id=0,pattern=0))
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)).setup().use { form ->
            val root=form.get().window.decorView;fun settle()=shadowOf(Looper.getMainLooper()).idle()
            val row=root.findViewWithTag<LineRow>("editor_row_pattern_color");assertEquals(View.GONE,row.visibility)
            root.findViewWithTag<View>("editor_row_pattern").performClick();settle();ReferenceUi.lastMenu!!.contentView.findViewWithTag<View>("editor_pat_2").performClick();settle()
            assertEquals(View.VISIBLE,row.visibility);assertEquals("Tự động",row.value)
            row.performClick();settle();ShadowDialog.getLatestDialog().window!!.decorView.run { findViewWithTag<View>("color_dot_12").performClick();findViewWithTag<View>("sheet_done").performClick() };settle()
            assertEquals(ColorPicker.hex(ColorPicker.dots[12]),row.value)
            root.findViewWithTag<View>("editor_save").performClick()
            assertEquals(ColorPicker.dots[12],EventStore(context).events().single { it.id==saved.id }.patternColor)
        }
    }
}
