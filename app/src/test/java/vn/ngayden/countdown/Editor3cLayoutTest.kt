package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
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
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w424dp-h924dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Editor3cLayoutTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }
    private fun bitmapPixels(view:ImageView):IntArray {
        awaitArtwork()
        val bmp=(view.drawable as BitmapDrawable).bitmap
        return IntArray(bmp.width*bmp.height).also { bmp.getPixels(it,0,bmp.width,0,0,bmp.width,bmp.height) }
    }
    private fun capture(root:View,name:String) {
        val w=1272;val h=2772
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        root.layout(0,0,w,h)
        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val dir=File("build/test-evidence/editor-3d").apply { mkdirs() }
        File(dir,name).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
        bitmap.recycle()
    }

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
    }
    @After fun restore() {
        EventStore(context).setLanguage("vi")
        Lang.load(context)
    }

    @Test fun editorNightAndDayAcrossViAndEnHaveNoClippedTextAndCaptureEvidence() {
        val store=EventStore(context)
        val saved=store.save(Event(
            0,"Hạn thẻ tín dụng",LocalDate.now().plusDays(5),
            palette=WidgetRenderer.DAWN_PALETTE_INDEX,
            time=LocalTime.of(9,0),
            repeat=RepeatUnit.MONTHS,
            reminders=listOf(86400L),
            notify=true,
            location="Quận 1, TP. Hồ Chí Minh"
        ))

        for((theme,modeName) in listOf(AppTheme.DAWN to "night",AppTheme.LIGHT to "day")) {
            for(lang in listOf("vi","en")) {
                store.setAppTheme(theme)
                store.setLanguage(lang)
                Lang.load(context)
                val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)
                Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
                    val decor=controller.get().window.decorView
                    settle()
                    capture(decor,"editor-$modeName-$lang.png")

                    val all=views(decor)
                    // c2-5: group headings are sentence case (14sp, not all-caps).
                    val headings=all.filter { it.tag==ReferenceUi.TAG_SECTION_TITLE }.filterIsInstance<TextView>()
                    assertTrue(headings.size>=5)
                    assertTrue(headings.none { it.isAllCaps })

                    // Scene strip and flat rows are present without cards.
                    assertNotNull(all.firstOrNull { it.tag=="editor_scene_strip" })
                    assertNotNull(all.firstOrNull { it.tag=="editor_row_icon" })

                    // Selector rows show ⌃⌄ chevron.
                    listOf("editor_row_repeat","editor_row_after").forEach { rowTag ->
                        val r=all.first { it.tag==rowTag } as LineRow
                        assertTrue("$modeName/$lang $rowTag must show selector ⌃⌄",r.showSelector && r.selectorView.visibility==View.VISIBLE)
                    }

                    // No visible TextView is ellipsized / clipped.
                    all.filterIsInstance<TextView>()
                        .filter { it.isShown && it !is Button && it !is EditText && it.text.isNotBlank() }
                        .forEach { tv ->
                            val l=tv.layout
                            if(l!=null && l.lineCount>0) {
                                assertEquals("$modeName/$lang clipped text: '${tv.text}'",0,l.getEllipsisCount(l.lineCount-1))
                            }
                        }

                    if(lang=="vi") {
                        views(decor).first { it.tag=="editor_row_date" }.performClick();settle()
                        val sheetRoot=ShadowDialog.getLatestDialog().window!!.decorView
                        assertNotNull(views(sheetRoot).firstOrNull { it.tag=="sheet_cancel" })
                        assertNotNull(views(sheetRoot).firstOrNull { it.tag=="sheet_done" })
                        capture(sheetRoot,"editor-date-sheet-$modeName-$lang.png")
                        views(sheetRoot).first { it.tag=="sheet_cancel" }.performClick();settle()
                    }
                }
            }
        }
    }

    @Test fun bottomSheetsCancelRestoresPreviousStateAcrossDateRemindersRepeatAndLocation() {
        val store=EventStore(context)
        val startDate=LocalDate.now().plusDays(12)
        val saved=store.save(Event(
            0,"Họp dự án",startDate,
            repeat=RepeatUnit.WEEKS,interval=1,
            reminders=listOf(3600L),notify=true,
            location="Hà Nội"
        ))
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)

        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val decor=controller.get().window.decorView

            // 1. Date sheet: change date -> Cancel keeps original.
            val origDateValue=decor.findViewWithTag<TextView>("editor_row_date").text.toString()
            decor.findViewWithTag<View>("editor_row_date").performClick();settle()
            val dateRoot=ShadowDialog.getLatestDialog().window!!.decorView
            views(dateRoot).first { it.tag=="date_quick_5" }.performClick()
            views(dateRoot).first { it.tag=="sheet_cancel" }.performClick();settle()
            assertEquals(origDateValue,decor.findViewWithTag<TextView>("editor_row_date").text.toString())

            // 2. Reminders sheet: toggle another offset -> Cancel keeps original.
            val origRemValue=(decor.findViewWithTag<LineRow>("editor_row_reminders")).value
            decor.findViewWithTag<View>("editor_row_reminders").performClick();settle()
            val remRoot=ShadowDialog.getLatestDialog().window!!.decorView
            views(remRoot).filterIsInstance<TextView>().first { it.text.toString()=="1 ngày" }.performClick()
            views(remRoot).first { it.tag=="sheet_cancel" }.performClick();settle()
            assertEquals(origRemValue,(decor.findViewWithTag<LineRow>("editor_row_reminders")).value)

            // 3. Custom repeat sheet: change interval/unit -> Cancel keeps original.
            val origRepeat=(decor.findViewWithTag<LineRow>("editor_row_repeat")).value
            decor.findViewWithTag<View>("editor_row_repeat").performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).first { it.tag=="repeat_opt_CUSTOM" }.performClick();settle()
            val repRoot=ShadowDialog.getLatestDialog().window!!.decorView
            views(repRoot).filterIsInstance<NumberPicker>()[0].value=5
            views(repRoot).first { it.tag=="sheet_cancel" }.performClick();settle()
            assertEquals(origRepeat,(decor.findViewWithTag<LineRow>("editor_row_repeat")).value)

            // 4. Location sheet: edit text -> Cancel keeps original; edit -> Done applies.
            decor.findViewWithTag<View>("editor_row_location").performClick();settle()
            val locRoot=ShadowDialog.getLatestDialog().window!!.decorView
            (views(locRoot).first { it.tag=="location_input" } as EditText).setText("Đà Nẵng")
            views(locRoot).first { it.tag=="sheet_cancel" }.performClick();settle()
            assertEquals("Hà Nội",(decor.findViewWithTag<LineRow>("editor_row_location")).value)

            decor.findViewWithTag<View>("editor_row_location").performClick();settle()
            val locRoot2=ShadowDialog.getLatestDialog().window!!.decorView
            (views(locRoot2).first { it.tag=="location_input" } as EditText).setText("Đà Nẵng")
            views(locRoot2).first { it.tag=="sheet_done" }.performClick();settle()
            assertEquals("Đà Nẵng",(decor.findViewWithTag<LineRow>("editor_row_location")).value)

            decor.findViewWithTag<View>("editor_save").performClick()
            val persisted=store.events().single { it.id==saved.id }
            assertEquals(startDate,persisted.date)
            assertEquals(listOf(3600L),persisted.reminders)
            assertEquals(RepeatUnit.WEEKS,persisted.repeat)
            assertEquals("Đà Nẵng",persisted.location)
        }
    }
}
