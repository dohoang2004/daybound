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

    @Test fun previewUpdatesImmediatelyOnTitleDateColorBackgroundPatternAndIconWithoutRebuilding() {
        val store=EventStore(context)
        val saved=store.save(Event(0,"Sinh nhật",LocalDate.now().plusDays(10),palette=0,pattern=0,icon=""))
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)

        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val decor=controller.get().window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1272,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2772,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1272,2772)
            settle()

            val card=views(decor).first { it.tag=="editor_preview_card" } as ViewGroup
            val lookGroup=views(decor).first { it.tag=="editor_look_group" }
            val img=card.getChildAt(0) as ImageView
            var prev=bitmapPixels(img)

            // 1. Change title -> preview updates.
            views(decor).first { it.tag=="editor_title_input" }.let { it as EditText }.setText("Du lịch Đà Lạt")
            settle()
            var next=bitmapPixels(img)
            assertFalse("Preview must change when title changes",prev.contentEquals(next))
            prev=next

            // 2. Change date via bottom sheet -> preview updates.
            views(decor).first { it.tag=="editor_row_date" }.performClick();settle()
            val dateRoot=ShadowDialog.getLatestDialog().window!!.decorView
            views(dateRoot).first { it.tag=="date_quick_4" }.performClick() // 100 days
            views(dateRoot).first { it.tag=="sheet_done" }.performClick();settle()
            next=bitmapPixels(img)
            assertFalse("Preview must change when date changes",prev.contentEquals(next))
            prev=next

            // 3. Change colour swatch -> preview updates.
            views(decor).first { it.tag=="color_swatch_4" }.performClick();settle()
            next=bitmapPixels(img)
            assertFalse("Preview must change when colour changes",prev.contentEquals(next))
            prev=next

            // 4. Change widget background via floating menu -> preview updates.
            views(decor).first { it.tag=="editor_row_widget_bg" }.performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).first { it.tag=="editor_wbg_DARK" }.performClick();settle()
            next=bitmapPixels(img)
            assertFalse("Preview must change when widget background changes",prev.contentEquals(next))
            prev=next

            // 5. Change pattern via floating menu -> preview updates.
            views(decor).first { it.tag=="editor_row_pattern" }.performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).first { it.tag=="editor_pat_1" }.performClick();settle()
            next=bitmapPixels(img)
            assertFalse("Preview must change when pattern changes",prev.contentEquals(next))
            prev=next

            // 6. Change icon via floating grid popup -> preview updates.
            views(decor).first { it.tag=="editor_row_icon" }.performClick();settle()
            views(org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView).first { it.tag=="editor_icon_🎂" }.performClick();settle()
            next=bitmapPixels(img)
            assertFalse("Preview must change when icon changes",prev.contentEquals(next))

            // Screen was never rebuilt: exact same card & lookGroup instances remain mounted.
            assertSame(card,views(decor).first { it.tag=="editor_preview_card" })
            assertSame(lookGroup,views(decor).first { it.tag=="editor_look_group" })
        }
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
                    // 3 section motif glyphs: Khi nào, Trông thế nào, Nhắc nhở.
                    val glyphTag=if(theme==AppTheme.LIGHT) "section_glyph_cloud" else "section_glyph_star"
                    assertEquals("$modeName/$lang expected 3 motif glyphs",3,all.count { it.tag==glyphTag })

                    // Unified "Trông thế nào" card contains colour strip, "+", background, pattern, icon.
                    val look=all.first { it.tag=="editor_look_group" }
                    val lookViews=views(look)
                    assertNotNull(lookViews.firstOrNull { it.tag=="editor_color_strip" })
                    assertNotNull(lookViews.firstOrNull { it.tag=="editor_color_custom" })
                    assertNotNull(lookViews.firstOrNull { it.tag=="editor_row_widget_bg" })
                    assertNotNull(lookViews.firstOrNull { it.tag=="editor_row_pattern" })
                    assertNotNull(lookViews.firstOrNull { it.tag=="editor_row_icon" })

                    // Selector rows show ColorOS-style ⌃⌄ chevron.
                    listOf("editor_row_repeat","editor_row_widget_bg","editor_row_pattern").forEach { rowTag ->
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

                    // Scroll fade activates cleanly on scroll.
                    val scroll=all.first { it.tag=="editor_scroll" } as ScrollView
                    val headerBar=all.first { it.tag=="editor_header_bar" }
                    assertTrue("$modeName/$lang rows dissolve under the header",scroll.isVerticalFadingEdgeEnabled)
                    scroll.scrollTo(0,ReferenceUi.dp(context,48f))
                    assertTrue("$modeName/$lang rows stay below the header",scroll.top>=headerBar.bottom)
                    scroll.scrollTo(0,0)

                    // Capture scrolled lower half (Trông thế nào, Nhắc nhở, Tuỳ chọn thêm, Action bar) and Date sheet evidence.
                    if(lang=="vi") {
                        scroll.scrollTo(0,ReferenceUi.dp(context,520f))
                        capture(decor,"editor-look-$modeName-$lang.png")
                        views(decor).first { it.tag=="editor_more_toggle" }.performClick();settle()
                        scroll.scrollTo(0,ReferenceUi.dp(context,900f))
                        capture(decor,"editor-more-$modeName-$lang.png")
                        views(decor).filterIsInstance<TextView>()
                            .filter { it.isShown && it !is Button && it !is EditText && it.text.isNotBlank() }
                            .forEach { tv ->
                                val l=tv.layout
                                if(l!=null && l.lineCount>0) {
                                    assertEquals("$modeName/$lang clipped expanded text: '${tv.text}'",0,l.getEllipsisCount(l.lineCount-1))
                                }
                            }
                        views(decor).first { it.tag=="editor_row_date" }.performClick();settle()
                        val sheetRoot=ShadowDialog.getLatestDialog().window!!.decorView
                        assertNotNull(views(sheetRoot).firstOrNull { it.tag=="sheet_grabber" })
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
            reminders=listOf(3600L),
            location="Hà Nội"
        ))
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)

        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val decor=controller.get().window.decorView

            // 1. Date sheet: change date -> Cancel keeps original.
            val origDateValue=(views(decor).first { it.tag=="editor_row_date" } as LineRow).value
            views(decor).first { it.tag=="editor_row_date" }.performClick();settle()
            val dateRoot=ShadowDialog.getLatestDialog().window!!.decorView
            views(dateRoot).first { it.tag=="date_quick_5" }.performClick()
            views(dateRoot).first { it.tag=="sheet_cancel" }.performClick();settle()
            assertEquals(origDateValue,(views(decor).first { it.tag=="editor_row_date" } as LineRow).value)

            // 2. Reminders sheet: toggle another offset -> Cancel keeps original.
            views(decor).first { it.tag=="editor_row_reminders" }.performClick();settle()
            val remRoot=ShadowDialog.getLatestDialog().window!!.decorView
            views(remRoot).filterIsInstance<CheckBox>().first { it.text.toString()==tr("1 ngày trước") }.isChecked=true
            views(remRoot).first { it.tag=="sheet_cancel" }.performClick();settle()
            assertEquals(tr("%s mốc",1),(views(decor).first { it.tag=="editor_row_reminders" } as LineRow).value)

            // 3. Custom repeat sheet: change interval/unit -> Cancel keeps original.
            val origRepeat=(views(decor).first { it.tag=="editor_row_repeat" } as LineRow).value
            views(decor).first { it.tag=="editor_row_repeat" }.performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).first { it.tag=="repeat_opt_CUSTOM" }.performClick();settle()
            val repRoot=ShadowDialog.getLatestDialog().window!!.decorView
            views(repRoot).filterIsInstance<NumberPicker>()[0].value=5
            views(repRoot).first { it.tag=="sheet_cancel" }.performClick();settle()
            assertEquals(origRepeat,(views(decor).first { it.tag=="editor_row_repeat" } as LineRow).value)

            // 4. Location sheet: edit text -> Cancel keeps original; edit -> Done applies.
            views(decor).first { it.tag=="editor_row_location" }.performClick();settle()
            val locRoot=ShadowDialog.getLatestDialog().window!!.decorView
            (views(locRoot).first { it.tag=="location_input" } as EditText).setText("Đà Nẵng")
            views(locRoot).first { it.tag=="sheet_cancel" }.performClick();settle()
            assertEquals("Hà Nội",(views(decor).first { it.tag=="editor_row_location" } as LineRow).value)

            views(decor).first { it.tag=="editor_row_location" }.performClick();settle()
            val locRoot2=ShadowDialog.getLatestDialog().window!!.decorView
            (views(locRoot2).first { it.tag=="location_input" } as EditText).setText("Đà Nẵng")
            views(locRoot2).first { it.tag=="sheet_done" }.performClick();settle()
            assertEquals("Đà Nẵng",(views(decor).first { it.tag=="editor_row_location" } as LineRow).value)

            views(decor).first { it.tag=="editor_save" }.performClick()
            val persisted=store.events().single { it.id==saved.id }
            assertEquals(startDate,persisted.date)
            assertEquals(listOf(3600L),persisted.reminders)
            assertEquals(RepeatUnit.WEEKS,persisted.repeat)
            assertEquals("Đà Nẵng",persisted.location)
        }
    }
}
