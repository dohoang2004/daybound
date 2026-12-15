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

                val values=all.filterIsInstance<TextView>().filter { it.tag==ReferenceUi.TAG_ROW_VALUE && it.visibility==View.VISIBLE }
                assertTrue("$lang expected >=5 values, got ${values.size}",values.size>=5)
                assertEquals("$lang all row values must share 14sp",setOf(sp(14f)),values.map { it.textSize }.toSet())
                values.forEach { v ->
                    assertEquals("$lang value color",ReferenceUi.LINE_MUTED,v.currentTextColor)
                    assertEquals("$lang value maxLines",1,v.maxLines)
                    assertEquals("$lang value ellipsize",TextUtils.TruncateAt.END,v.ellipsize)
                }

                val sections=all.filterIsInstance<TextView>().filter { it.tag==ReferenceUi.TAG_SECTION_TITLE }
                val expectedSections=if(theme==AppTheme.DAWN) 7 else 8
                assertEquals("$lang expected $expectedSections settings sections",expectedSections,sections.size)
                assertFalse("$lang sorting section must be removed",sections.any { it.text.toString() in setOf("SẮP XẾP","SORTING") })
                assertFalse("$lang old Dawn set row must be removed",rowTitles.any { it.text.toString()==tr("Bộ Bình minh") })
                assertFalse("$lang old App theme row must be removed",rowTitles.any { it.text.toString()==tr("Giao diện app") })
                assertEquals("$lang section sizes",setOf(sp(11f)),sections.map { it.textSize }.toSet())
                sections.forEach { caption ->
                    val label=caption.text.toString()
                    assertEquals("$lang section '$label' must be uppercase",label.uppercase(Lang.locale),label)
                }
                val helps=all.filter { it.tag=="section_help" }
                assertEquals("$lang expected 2 section help buttons",2,helps.size)
                val helpSize=ReferenceUi.dp(context,40f)
                helps.forEach { h -> assertEquals("$lang help button 40dp",helpSize,h.width);assertEquals(helpSize,h.height) }

                val calTile=all.firstOrNull { it.tag=="home_style_calendar" }
                val dawnTile=all.firstOrNull { it.tag=="home_style_dawn" }
                val magTile=all.firstOrNull { it.tag=="home_style_magazine" }
                val dotsTile=all.firstOrNull { it.tag=="home_style_dots" }
                assertNotNull("$lang missing Tờ lịch tile",calTile)
                assertNotNull("$lang missing Bình minh tile",dawnTile)
                assertNotNull("$lang missing Tạp chí tile",magTile)
                assertNotNull("$lang missing Hạt ngày tile",dotsTile)
                assertEquals(theme!=AppTheme.DAWN,calTile!!.isSelected)
                assertEquals(theme==AppTheme.DAWN,dawnTile!!.isSelected)
                assertFalse(magTile!!.isSelected)
                assertFalse(dotsTile!!.isSelected)

                val seg=all.firstOrNull { it.tag=="app_bg_segmented" }
                val sliders=views(settingsRoot).filterIsInstance<SeekBar>()
                val accentDots=all.filter { it.tag?.toString()?.startsWith("accent_dot_")==true }
                if(theme==AppTheme.DAWN) {
                    assertNull("$lang App background segmented control must hide in DAWN",seg)
                    assertTrue("$lang expected no slider in DAWN",sliders.isEmpty())
                    assertEquals("$lang DAWN shows all accents",ReferenceUi.ACCENTS.size,accentDots.size)
                } else {
                    assertNotNull("$lang App background segmented control must show in $theme",seg)
                    assertEquals("$lang non-DAWN omits Dawn accent dot",ReferenceUi.ACCENTS.size-1,accentDots.size)
                    if(theme==AppTheme.GLASS) assertEquals("$lang expected 1 glass blur slider in GLASS",1,sliders.size)
                    else assertTrue("$lang expected no slider in $theme",sliders.isEmpty())
                }

                val rows=all.filterIsInstance<LineRow>()
                assertTrue("$lang expected >=11 LineRows, got ${rows.size}",rows.size>=11)
                val minHeightPx=ReferenceUi.dp(context,54f)
                val padHPx=ReferenceUi.dp(context,16f)
                rows.forEach { row ->
                    assertTrue("$lang row '${row.title}' height ${row.height} < $minHeightPx",row.height>=minHeightPx)
                    assertEquals("$lang row horizontal padding",padHPx,row.paddingStart)
                    assertEquals("$lang row horizontal padding end",padHPx,row.paddingEnd)
                    assertEquals("$lang title maxLines",2,row.titleView.maxLines)
                    assertEquals("$lang title ellipsize",TextUtils.TruncateAt.END,row.titleView.ellipsize)
                    val titleLayout=row.titleView.layout
                    if(titleLayout!=null) {
                        assertEquals("$lang title '${row.title}' clipped",0,titleLayout.getEllipsisCount(titleLayout.lineCount-1))
                    }
                }
                val versionRow=rows.single { it.title==tr("Phiên bản") }
                assertFalse("$lang version row must not be clickable",versionRow.isClickable)
                assertFalse("$lang version row must not show chevron",versionRow.showChevron)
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

    @Test fun homeStyleDefaultsAutoSwitchesAppBackgroundAndLightThemeUsesDarkText() {
        val store=EventStore(context)
        // Unset home_style falls back to CALENDAR unless app_theme is DAWN.
        assertEquals(HomeStyle.CALENDAR,store.homeStyle())
        store.setAppTheme(AppTheme.DAWN)
        assertEquals(HomeStyle.DAWN,store.homeStyle())
        store.setAppTheme(AppTheme.GRAY)
        assertEquals(HomeStyle.CALENDAR,store.homeStyle())

        // Selecting Magazine in Settings auto-switches AppTheme to LIGHT.
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=ShadowDialog.getLatestDialog().window!!.decorView
            views(settings).first { it.tag=="home_style_magazine" }.performClick()
            settle()
            assertEquals(HomeStyle.MAGAZINE,store.homeStyle())
            assertEquals(AppTheme.LIGHT,store.appTheme())
        }

        // Light theme exposes dark primary text and light surfaces.
        ReferenceUi.applyTheme(context)
        assertEquals(AppTheme.LIGHT,ReferenceUi.theme)
        assertEquals(android.graphics.Color.rgb(0x11,0x11,0x13),ReferenceUi.TEXT)
        assertEquals(android.graphics.Color.rgb(0xF2,0xF2,0xF7),ReferenceUi.BACKGROUND)
        assertEquals(android.graphics.Color.WHITE,ReferenceUi.SURFACE)
        assertEquals(android.graphics.Color.rgb(0x6E,0x6E,0x73),ReferenceUi.MUTED)

        // Switching from Dawn to Dots resets AppTheme to OLED; switching from GRAY to Dots keeps GRAY.
        store.applyDawnSet()
        assertEquals(HomeStyle.DAWN,store.homeStyle())
        assertEquals(AppTheme.DAWN,store.appTheme())
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=ShadowDialog.getLatestDialog().window!!.decorView
            views(settings).first { it.tag=="home_style_dots" }.performClick()
            settle()
            assertEquals(HomeStyle.DOTS,store.homeStyle())
            assertEquals(AppTheme.OLED,store.appTheme())
        }
        store.setAppTheme(AppTheme.GRAY)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=ShadowDialog.getLatestDialog().window!!.decorView
            views(settings).first { it.tag=="home_style_calendar" }.performClick()
            settle()
            assertEquals(HomeStyle.CALENDAR,store.homeStyle())
            assertEquals(AppTheme.GRAY,store.appTheme())
        }
    }
}
