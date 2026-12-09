package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w424dp-h924dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsLayoutTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }
    private fun layoutAndCapture(root:View,name:String) {
        val w=1272;val h=2772
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        root.layout(0,0,w,h)
        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val dir=File("build/test-evidence").apply { mkdirs() }
        File(dir,name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    private fun rectIn(ancestor:ViewGroup,target:View):Rect =
        Rect(0,0,target.width,target.height).also { ancestor.offsetDescendantRectToMyCoords(target,it) }

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
    }
    @After fun restore() {
        EventStore(context).setLanguage("vi")
        Lang.load(context)
    }

    private fun sp(value:Float)=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,value,context.resources.displayMetrics)

    @Test fun settingsTypographySpacingAndSubtitlesAreConsistentInVietnameseAndEnglish() {
        for((lang,theme,file) in listOf(Triple("vi",AppTheme.DAWN,"settings-vi.png"),Triple("en",AppTheme.GLASS,"settings-en.png"))) {
            EventStore(context).setLanguage(lang)
            EventStore(context).setAppTheme(theme)
            Lang.load(context)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                val decor=controller.get().window.decorView
                views(decor).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
                settle()
                val settingsRoot=ShadowDialog.getLatestDialog().window!!.decorView as ViewGroup
                layoutAndCapture(settingsRoot,file)

                val all=views(settingsRoot)
                val pageTitle=all.filterIsInstance<TextView>().single { it.tag==ReferenceUi.TAG_PAGE_TITLE }
                assertEquals("$lang page title size",sp(ReferenceUi.TEXT_PAGE_TITLE),pageTitle.textSize,.01f)
                assertEquals("$lang page title bold",Typeface.BOLD,pageTitle.typeface.style and Typeface.BOLD)

                val rowTitles=all.filterIsInstance<TextView>().filter { it.tag==ReferenceUi.TAG_ROW_TITLE && it.visibility==View.VISIBLE }
                assertTrue("$lang expected >=12 row titles, got ${rowTitles.size}",rowTitles.size>=12)
                assertEquals("$lang all row titles must share one textSize",setOf(sp(ReferenceUi.TEXT_ROW)),rowTitles.map { it.textSize }.toSet())

                val subtitles=all.filterIsInstance<TextView>().filter { it.tag==ReferenceUi.TAG_ROW_SUBTITLE && it.visibility==View.VISIBLE }
                assertTrue("$lang expected >=5 subtitles, got ${subtitles.size}",subtitles.size>=5)
                assertEquals("$lang all subtitles must share one textSize",setOf(sp(ReferenceUi.TEXT_SUBTITLE)),subtitles.map { it.textSize }.toSet())
                subtitles.forEach { sub ->
                    assertEquals("$lang subtitle color",ReferenceUi.MUTED,sub.currentTextColor)
                    assertEquals("$lang subtitle maxLines",2,sub.maxLines)
                    assertEquals("$lang subtitle ellipsize",TextUtils.TruncateAt.END,sub.ellipsize)
                }

                val sections=all.filterIsInstance<TextView>().filter { it.tag==ReferenceUi.TAG_SECTION_TITLE }
                assertEquals("$lang expected 4 settings sections",4,sections.size)
                assertFalse("$lang sorting section must be removed",sections.any { it.text.toString() in setOf("Sắp xếp","Sorting") })
                assertFalse("$lang sort-by-name row must be removed",rowTitles.any { it.text.toString() in setOf("Sắp xếp theo tên","Sort by name") })
                assertEquals("$lang section sizes",setOf(sp(ReferenceUi.TEXT_SECTION)),sections.map { it.textSize }.toSet())
                sections.forEach { caption ->
                    val label=caption.text.toString()
                    assertNotEquals("$lang section '$label' must not be ALL CAPS",label.uppercase(),label)
                    assertEquals("$lang section bottom gap",ReferenceUi.dp(context,ReferenceUi.SECTION_GAP),(caption.parent as View).paddingBottom)
                }
                val helps=all.filterIsInstance<TextView>().filter { it.text.toString()=="?" }
                assertEquals("$lang expected 2 section help buttons",2,helps.size)

                val rows=all.filterIsInstance<ReferenceRow>()
                val minHeightPx=ReferenceUi.dp(context,ReferenceUi.ROW_MIN_HEIGHT)
                val padHPx=ReferenceUi.dp(context,ReferenceUi.CARD_PAD_H)
                rows.forEach { row ->
                    assertTrue("$lang row '${row.titleView.text}' height ${row.height} < $minHeightPx",row.height>=minHeightPx)
                    assertEquals("$lang row horizontal padding",padHPx,row.paddingStart)
                    assertEquals("$lang row horizontal padding end",padHPx,row.paddingEnd)
                    assertEquals("$lang title maxLines",2,row.titleView.maxLines)
                    assertEquals("$lang title ellipsize",TextUtils.TruncateAt.END,row.titleView.ellipsize)
                    val titleLayout=row.titleView.layout
                    if(titleLayout!=null) {
                        assertEquals("$lang title '${row.titleView.text}' clipped",0,titleLayout.getEllipsisCount(titleLayout.lineCount-1))
                        assertEquals("$lang title '${row.titleView.text}' wrapped unexpectedly",1,titleLayout.lineCount)
                    }
                    if(row.subtitleView.visibility==View.VISIBLE) {
                        val titleRect=rectIn(row,row.titleView)
                        val subRect=rectIn(row,row.subtitleView)
                        assertTrue("$lang subtitle '${row.subtitleView.text}' must sit below '${row.titleView.text}'",subRect.top>=titleRect.bottom)
                        val subLayout=row.subtitleView.layout
                        if(subLayout!=null) {
                            assertEquals("$lang subtitle '${row.subtitleView.text}' clipped",0,subLayout.getEllipsisCount(subLayout.lineCount-1))
                        }
                    }
                }

                val sheetBody=all.first { it.tag==ReferenceUi.SHEET_BODY } as LinearLayout
                val groupCards=(0 until sheetBody.childCount).map { sheetBody.getChildAt(it) }
                    .filter { it is LinearLayout && it.tag!="reference_section" }
                assertEquals("$lang expected 5 group cards",5,groupCards.size)
                val expectedGap=ReferenceUi.dp(context,ReferenceUi.GROUP_GAP)
                groupCards.forEach { card ->
                    assertEquals("$lang group bottom margin",expectedGap,(card.layoutParams as LinearLayout.LayoutParams).bottomMargin)
                }

                val lookGroup=groupCards[1] as LinearLayout
                val lookTitles=views(lookGroup).filterIsInstance<TextView>().filter { it.tag==ReferenceUi.TAG_ROW_TITLE }.map { it.text.toString() }
                val sliders=views(settingsRoot).filterIsInstance<SeekBar>()
                if(theme==AppTheme.GLASS) {
                    assertEquals("$lang expected 1 glass blur slider in GLASS theme",1,sliders.size)
                    assertEquals("$lang first item must be Dawn set",tr("Bộ Bình minh"),lookTitles[0])
                    assertEquals("$lang second item must be App theme",tr("Giao diện app"),lookTitles[1])
                    assertTrue("$lang third item must be Glass blur slider, got '${lookTitles[2]}'",lookTitles[2].startsWith(tr("Độ mờ kính")))
                    assertEquals("$lang fourth item must be Accent colour",tr("Màu nhấn"),lookTitles[3])
                    assertEquals("$lang fifth item must be Language",tr("Ngôn ngữ"),lookTitles[4])
                } else {
                    assertTrue("$lang expected no slider in $theme theme",sliders.isEmpty())
                    assertEquals("$lang order without slider",listOf(tr("Bộ Bình minh"),tr("Giao diện app"),tr("Màu nhấn"),tr("Ngôn ngữ")),lookTitles)
                }
            }
        }
    }

    @Test fun referenceRowHandlesSubtitleUpdatesCheckmarksAndValuePills() {
        val parent=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        val valueRow=ReferenceUi.row(parent,"Nền widget mới","Theo màu sự kiện") {}
        assertEquals(View.VISIBLE,valueRow.subtitleView.visibility)
        assertEquals("Theo màu sự kiện",valueRow.subtitleView.text.toString())
        valueRow.text="Nền widget mới\nKính mờ"
        assertEquals("Kính mờ",valueRow.subtitleView.text.toString())

        val checkRow=ReferenceUi.row(parent,"Đen OLED","✓") {}
        assertEquals(View.GONE,checkRow.subtitleView.visibility)
        assertTrue(views(checkRow).filterIsInstance<TextView>().any { it.text.toString()=="✓" && it.visibility==View.VISIBLE })

        val pillRow=ReferenceUi.row(parent,"Ngày đích","22/12/26") {}.apply { valuePill=true }
        assertEquals(View.GONE,pillRow.subtitleView.visibility)
        assertTrue(views(pillRow).filterIsInstance<TextView>().any { it.text.toString()=="22/12/26" && it.visibility==View.VISIBLE })
    }
}
