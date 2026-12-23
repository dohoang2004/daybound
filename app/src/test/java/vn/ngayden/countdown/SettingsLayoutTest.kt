package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
    private fun layoutAndCapture(root:View,name:String,subDir:String="") {
        val w=1272;val h=2772
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        root.layout(0,0,w,h)
        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val dir=if(subDir.isBlank()) File("build/test-evidence") else File("build/test-evidence/$subDir")
        dir.mkdirs()
        File(dir,name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        bitmap.recycle()
    }
    private fun selectHomeInSettings(settings:View,tileTag:String) {
        views(openFold(settings,"settings_look")).first { it.tag=="settings_home_style" }.performClick()
        settle()
        val menu=ReferenceUi.lastMenu!!
        views(menu.contentView).first { it.tag==tileTag }.performClick()
        settle()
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
        for((lang,theme,file) in listOf(Triple("vi",AppTheme.DAWN,"settings-vi.png"),Triple("en",AppTheme.LIGHT,"settings-en.png"))) {
            EventStore(context).setLanguage(lang)
            EventStore(context).setAppTheme(theme)
            EventStore(context).setHomeStyle(if(theme==AppTheme.DAWN) HomeStyle.DAWN else HomeStyle.CALENDAR)
            Lang.load(context)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                val decor=controller.get().window.decorView
                views(decor).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
                settle()
                val settingsRoot=openTab(controller.get())
                layoutAndCapture(settingsRoot,file)

                val all=views(settingsRoot)
                val pageTitle=all.filterIsInstance<TextView>().single { it.tag==ReferenceUi.TAG_PAGE_TITLE }
                assertEquals("$lang page title size",sp(28f),pageTitle.textSize,.01f)
                assertEquals("$lang page title bold",Typeface.BOLD,pageTitle.typeface.style and Typeface.BOLD)

                val visibleRows=all.filterIsInstance<LineRow>().filter { it.isShown }
                assertEquals("$lang seven rows, all folded",7,visibleRows.size)
                val rowTitles=visibleRows.map { it.titleView }
                assertEquals("$lang all row titles must share one textSize",setOf(sp(ReferenceUi.TEXT_ROW)),rowTitles.map { it.textSize }.toSet())

                assertTrue("$lang folded, the page has no values, switches or headings",
                    visibleRows.all { it.value.isEmpty() && it.showChevron } && all.none { it.isShown && (it is android.widget.Switch || it.tag==ReferenceUi.TAG_SECTION_TITLE) })
                assertEquals("$lang one stamp, on the row about looks",1,all.count { it.isShown && it is SkyStampView })

                // Q-179: backgrounds are stamps, accents are dots; both answer to one tap.
                val lookRoot=openFold(settingsRoot,"settings_look")
                val lookViews=views(lookRoot)
                assertEquals(listOf("app_bg_DAWN","app_bg_LIGHT","app_bg_RAIN","app_bg_SYSTEM"),lookViews.mapNotNull { it.tag as? String }.filter { it.startsWith("app_bg_") })
                assertEquals("app_bg_${theme.name}",lookViews.single { (it.tag as? String)?.startsWith("app_bg_")==true && it.isSelected }.tag)
                val accentDots=lookViews.filter { it.tag?.toString()?.startsWith("accent_dot_")==true }
                assertEquals(ReferenceUi.ACCENTS.size,accentDots.size)
                assertEquals("accent_dot_${ReferenceUi.DAWN_ACCENT_INDEX}",accentDots.first().tag)
                lookViews.first { it.tag=="settings_home_style" }.performClick()
                settle()
                val homeMenu=ReferenceUi.lastMenu!!
                val menuAll=views(homeMenu.contentView)
                val v7Tile=menuAll.firstOrNull { it.tag=="home_style_v7" }
                val calTile=menuAll.firstOrNull { it.tag=="home_style_calendar" }
                val dawnTile=menuAll.firstOrNull { it.tag=="home_style_dawn" }
                val magTile=menuAll.firstOrNull { it.tag=="home_style_magazine" }
                val dotsTile=menuAll.firstOrNull { it.tag=="home_style_dots" }
                assertNotNull("$lang missing Daybound V7 option",v7Tile)
                assertNotNull("$lang missing Tờ lịch option",calTile)
                assertNotNull("$lang missing Bình minh option",dawnTile)
                assertNotNull("$lang missing Tạp chí option",magTile)
                assertNotNull("$lang missing Hạt ngày option",dotsTile)
                assertEquals("$lang V7 option must appear first in home menu",v7Tile,(v7Tile!!.parent as ViewGroup).getChildAt(0))
                assertFalse(v7Tile.isSelected)
                assertEquals(theme!=AppTheme.DAWN,calTile!!.isSelected)
                assertEquals(theme==AppTheme.DAWN,dawnTile!!.isSelected)
                assertFalse(magTile!!.isSelected)
                assertFalse(dotsTile!!.isSelected)
                homeMenu.dismiss();settle()

                val minHeightPx=ReferenceUi.dp(context,52f)
                val padHPx=ReferenceUi.dp(context,16f)
                visibleRows.forEach { row ->
                    assertTrue("$lang row '${row.title}' must be clickable",row.isClickable)
                    assertEquals("$lang row '${row.title}' must show leading icon",View.VISIBLE,row.iconView.visibility)
                    assertNotNull("$lang row '${row.title}' must have icon drawable",row.iconView.drawable)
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
                val footer=all.firstOrNull { it.tag=="settings_footer_license" } as? TextView
                assertNotNull("$lang footer with version and license must exist",footer)
                assertTrue("$lang footer must be clickable",footer!!.isClickable)
                assertTrue("$lang footer must include license text",footer.text.toString().contains(tr("Bản quyền và giấy phép")))
            }
        }
    }

    @Test fun settings3bMainRowsWithIconsScrollFadeAndNoClippedTextAcrossNightDayViEn() {
        val expectedOrder=listOf(
            "settings_look",
            "settings_reminders","settings_calendar_sync","settings_weather",
            "settings_import_backup","settings_general","settings_explore"
        )
        for((theme,modeName) in listOf(AppTheme.DAWN to "night",AppTheme.LIGHT to "day")) {
            for(lang in listOf("vi","en")) {
                EventStore(context).setAppTheme(theme)
                EventStore(context).setLanguage(lang)
                Lang.load(context)
                Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                    views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
                    settle()
                    val settingsRoot=openTab(controller.get())
                    layoutAndCapture(settingsRoot,"settings-$modeName-$lang.png","settings-3d")

                    val all=views(settingsRoot)
                    val visibleRows=all.filterIsInstance<LineRow>().filter { it.isShown }
                    assertEquals("$modeName/$lang main row order",expectedOrder,visibleRows.map { it.tag })
                    visibleRows.forEach { r ->
                        assertEquals("$modeName/$lang icon visible for ${r.tag}",View.VISIBLE,r.iconView.visibility)
                        assertNotNull("$modeName/$lang icon drawable for ${r.tag}",r.iconView.drawable)
                        assertTrue("$modeName/$lang row clickable: ${r.tag}",r.isClickable)
                    }
                    val scroll=all.first { it.tag=="sheet_scroll" } as android.widget.ScrollView
                    val headerBar=all.first { it.tag=="settings_header_bar" }
                    assertTrue("$modeName/$lang rows dissolve under the header",scroll.isVerticalFadingEdgeEnabled)

                    // No visible TextView is ellipsized / clipped in collapsed state.
                    all.filterIsInstance<TextView>()
                        .filter { it.isShown && it !is Button && it.text.isNotBlank() }
                        .forEach { tv ->
                            val l=tv.layout
                            if(l!=null && l.lineCount>0) {
                                assertEquals("$modeName/$lang clipped text: '${tv.text}'",0,l.getEllipsisCount(l.lineCount-1))
                            }
                        }

                    // Every row opens in place, one at a time; nothing cut off there either.
                    for(door in expectedOrder-"settings_explore") { // that one is a page
                        val page=openFold(settingsRoot,door)
                        layoutAndCapture(settingsRoot,"$door-$modeName-$lang.png","settings-3d")
                        assertFalse("$door opens no page of its own",ReferenceUi.hasOpenSheets(controller.get()))
                        assertEquals("One at a time",listOf(page),views(settingsRoot).filter { it.tag=="fold" && it.isShown && !Fold.holds(it) })
                        assertTrue("No card in the card",views(page).drop(1).none { it is LinearLayout && it.background is android.graphics.drawable.GradientDrawable && it.width>page.width/2 })
                        views(page).filterIsInstance<TextView>().filter { it.isShown && it !is Button && it.text.isNotBlank() }.forEach { tv ->
                            val l=tv.layout
                            if(l!=null && l.lineCount>0) assertEquals("$modeName/$lang/$door clipped: '${tv.text}'",0,l.getEllipsisCount(l.lineCount-1))
                        }
                    }
                    views(settingsRoot).first { it.tag=="settings_general" }.performClick();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
                    assertTrue("A second tap folds it away",views(settingsRoot).none { it.tag=="fold" && it.isShown })

                    // The large title rides up into the bar as the page scrolls.
                    val title=all.first { it.tag==ReferenceUi.TAG_PAGE_TITLE }
                    assertTrue(title.translationY>0f && title.scaleX>1f)
                    settingsRoot.measure(View.MeasureSpec.makeMeasureSpec(1272,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1500,View.MeasureSpec.EXACTLY))
                    settingsRoot.layout(0,0,1272,1500)
                    scroll.scrollTo(0,ReferenceUi.dp(context,88f))
                    assertEquals(0f,title.translationY,.5f);assertEquals(1f,title.scaleX,.01f)
                    assertTrue("$modeName/$lang rows stay below the header",scroll.top>=headerBar.bottom)
                    if(modeName=="day" && lang=="vi") {
                        layoutAndCapture(settingsRoot,"settings-scrolled-day-vi.png","settings-3d")
                    }
                }
            }
        }
    }

    @Test fun subPagesHoldEveryOption() {
        val store=EventStore(context)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(controller.get())
            fun rows(tag:String)=views(openFold(settings,tag)).filterIsInstance<LineRow>().filter { it.isShown }.map { it.tag }
            assertEquals(listOf("settings_liquid_level","settings_home_style","settings_app_icon"),rows("settings_look"))
            assertEquals("Nothing archived, no row",listOf("settings_language","settings_defaults","settings_leave","settings_quick_tile"),rows("settings_general"))
            // Defaults open one step further in, still without a page.
            assertTrue(views(openFold(settings,"settings_defaults")).filterIsInstance<LineRow>().any { it.isShown && it.title==tr("Nhắc trước") })
            assertFalse(ReferenceUi.hasOpenSheets(controller.get()))

            // Import & backup sub-sheet preserves all 4 legacy actions.
            val backupTitles=views(openFold(settings,"settings_import_backup")).filterIsInstance<LineRow>().map { it.title }
            assertEquals(
                listOf(tr("Lấy mốc từ lịch máy"),tr("Nhập từ tệp .ics"),tr("Nhập bản sao lưu"),tr("Xuất sự kiện và ảnh")),
                backupTitles
            )

            // Reminders & notifications sub-sheet preserves exact reminders toggle and device notification row.
            val remRoot=openFold(settings,"settings_reminders")
            val exactSwitch=views(remRoot).filterIsInstance<android.widget.Switch>().first { it.text.toString()==tr("Nhắc đúng giờ") }
            assertFalse(store.preciseReminders())
            exactSwitch.isChecked=true
            assertTrue("Exact reminders preference saved",store.preciseReminders())
            assertTrue(views(remRoot).filterIsInstance<LineRow>().any { it.title==tr("Thông báo của máy") })

            // Footer opens Copyright & licenses dialog.
            views(settings).first { it.tag=="settings_footer_license" }.performClick();settle()
            val licenseDialog=ShadowDialog.getLatestDialog()
            val licenseTexts=views(licenseDialog.window!!.decorView).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(tr("Bản quyền và giấy phép") in licenseTexts)
            licenseDialog.dismiss();settle()
        }
        store.archive(store.save(Event(0,"Chuyến đi mẫu",java.time.LocalDate.now().plusDays(3))),true)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick();settle()
            assertEquals("settings_archive",views(openFold(openTab(controller.get()),"settings_general")).filterIsInstance<LineRow>().last { it.isShown }.tag)
        }
    }

    @Test fun menuKeepsBothEdgesAndLargeLabelsWrapInBothLanguages() {
        assertEquals(8,ReferenceUi.menuOffset(-60,245,320,8))
        assertEquals(67,ReferenceUi.menuOffset(250,245,320,8))
        val config=android.content.res.Configuration(context.resources.configuration).apply { fontScale=1.3f }
        val large=context.createConfigurationContext(config)
        for(lang in listOf("vi","en")) {
            EventStore(context).setLanguage(lang);Lang.load(context)
            val row=LineRow(large,tr("Nhắc nhở và thông báo"),tr("Bật"),R.drawable.ic_line_bell)
            val width=ReferenceUi.dp(large,320f)
            row.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED)
            row.layout(0,0,width,row.measuredHeight)
            val label=row.titleView.layout
            assertTrue((0 until label.lineCount).all { label.getEllipsisCount(it)==0 })
            assertEquals(row.title.length,label.getLineEnd(label.lineCount-1))
        }
    }

    /** The back button of the editor on a phone without glass: white arrow on #A9A9A9. */
    @Test fun aThinFilmDoesNotTurnADarkButtonGrey() {
        val button=LiquidGlass.tint(LiquidGlass.DEFAULT_LEVEL,0xFF1C1C22.toInt(),0x22FFFFFF,false)
        assertEquals(255,Color.alpha(button));assertTrue(Integer.toHexString(button),Color.red(button)<0x50)
    }
    @Test fun rainIsAThemeAndLiquidGlassHasASwitchAndSteps() {
        val store=EventStore(context)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val root=openTab(controller.get())
            val all=views(root)
            assertTrue(all.none { it.tag=="reference_done" })
            val sky=all.filterIsInstance<V7PosterView>().single { it.tag=="form_sky" }
            assertFalse(sky.rain)
            assertTrue(all.none { it.tag=="rain" || it.tag=="settings_rain_glass" })
            assertTrue(all.filterIsInstance<LineRow>().single { it.tag=="settings_weather" }.value.isEmpty())
            val look=views(openFold(root,"settings_look"))
            val toggle=look.single { it.tag=="settings_liquid_glass" } as android.widget.Switch
            val step=look.single { it.tag=="settings_liquid_level" } as LineRow
            assertTrue(toggle.isChecked)
            assertEquals("50%",step.value)
            step.performClick();settle()
            val choices=views(ReferenceUi.lastMenu!!.contentView).filter { (it.tag as? String)?.startsWith("liquid_step_")==true }
            assertEquals(LiquidGlass.STEPS.size,choices.size)
            choices.last().performClick();settle()
            assertEquals("100%",step.value)
            assertEquals(100,store.liquidGlass())
            assertEquals(100,LiquidGlass.level)
            toggle.performClick();settle()
            assertEquals("",step.value);assertFalse(step.showSelector)
            assertEquals(0,store.liquidGlass())
            assertEquals(0,LiquidGlass.level)
            step.performClick();settle() // off, the whole line is the switch
            assertTrue(toggle.isChecked);assertEquals("100%",step.value)
            assertEquals("The step survives switching off",100,LiquidGlass.level)
            assertFalse("Weather stays off until the user turns it on",Weather.config.on)
        }
        assertEquals(Color.RED,LiquidGlass.tint(0,Color.RED,0x40FFFFFF,true))
        assertEquals("A phone without frost gets a solid bar",255,Color.alpha(LiquidGlass.tint(LiquidGlass.DEFAULT_LEVEL,0xFF2A2B36.toInt(),0xB82A2B36.toInt(),false)))
        assertEquals(0x40FFFFFF,LiquidGlass.tint(LiquidGlass.DEFAULT_LEVEL,Color.RED,0x40FFFFFF,true))
        assertTrue(Color.alpha(LiquidGlass.tint(100,Color.RED,0x40FFFFFF,true))<0x40)
        store.setAppTheme(AppTheme.RAIN)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            assertTrue(views(controller.get().window.decorView).any { it.tag=="rain" })
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val all=views(openTab(controller.get()))
            assertTrue(all.filterIsInstance<V7PosterView>().single { it.tag=="form_sky" }.rain)
            assertTrue(all.any { it.tag=="rain" })
            assertTrue(views(openFold(openTab(controller.get()),"settings_look")).single { it.tag=="app_bg_RAIN" }.isSelected)
        }
    }

    /** Q-154: one switch for every widget, already placed or still to come. */
    @Test fun widgetGlassSwitchReachesPlacedAndNewWidgets() {
        val store=EventStore(context)
        val widgets=shadowOf(android.appwidget.AppWidgetManager.getInstance(context))
        val own=widgets.createWidget(Widget2x2::class.java,R.layout.widget_countdown);val bare=widgets.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        store.setConfig(own,WidgetConfig(theme=WidgetTheme.NIGHT,style=WidgetStyle.LIST))
        assertEquals(0,store.defaultWidgetConfig().liquid)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val all=views(openWidgets(controller.get()))
            assertEquals(listOf("settings_widget_bg","settings_widget_level","widgets_guide","settings_advanced","widgets_refresh"),all.filterIsInstance<LineRow>().filter { it.isShown }.map { it.tag })
            val toggle=all.single { it.tag=="settings_widget_glass" } as android.widget.Switch
            val step=all.single { it.tag=="settings_widget_level" } as LineRow
            assertFalse(toggle.isChecked);assertFalse(step.showSelector)
            toggle.performClick();settle()
            assertTrue(step.showSelector);assertEquals("50%",step.value)
            for(id in listOf(own,bare)) assertEquals(LiquidGlass.DEFAULT_LEVEL,store.config(id).liquid)
            step.performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).filter { (it.tag as? String)?.startsWith("widget_liquid_")==true }.also { assertEquals(LiquidGlass.STEPS.size,it.size) }.last().performClick();settle()
            assertEquals("100%",step.value)
            for(id in listOf(own,bare)) assertEquals(100,store.config(id).liquid)
            assertEquals("Nothing else about the widget changes",WidgetConfig(theme=WidgetTheme.NIGHT,style=WidgetStyle.LIST,liquid=100),store.config(own).copy(glass=WidgetConfig().glass))
            toggle.performClick();settle()
            for(id in listOf(own,bare)) assertEquals(0,store.config(id).liquid)
            assertEquals("The step survives switching off",100,store.widgetGlassStep())
        }
    }

    private fun openWidgets(activity:android.app.Activity):ViewGroup {
        views(activity.window.decorView).filterIsInstance<Button>().first { it.text.toString()=="Widget" }.performClick();settle()
        return openTab(activity)
    }

    @Test fun floatingChoiceMenusSelectAndPersistAllKeys() {
        val store=EventStore(context)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            // 1. New widget background popup menu saves default widget theme and updates row value.
            val widgetBgRow=views(openWidgets(controller.get())).first { it.tag=="settings_widget_bg" } as LineRow
            widgetBgRow.performClick();settle()
            val widgetMenu=ReferenceUi.lastMenu
            assertNotNull("Widget bg must open floating choice menu",widgetMenu)
            views(widgetMenu!!.contentView).first { it.tag=="widget_bg_DAY" }.performClick();settle()
            assertEquals(WidgetTheme.DAY,store.defaultWidgetTheme())
            assertEquals(WidgetTheme.DAY.label,widgetBgRow.value)

            // 2. A stamp saves the app_theme key.
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick();settle()
            views(openFold(openTab(controller.get()),"settings_look")).first { it.tag=="app_bg_LIGHT" }.performClick();settle()
            assertEquals(AppTheme.LIGHT,store.appTheme())
        }

        // 3. Language popup menu saves language key.
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(controller.get())
            views(openFold(settings,"settings_general")).first { it.tag=="settings_language" }.performClick();settle()
            val langMenu=ReferenceUi.lastMenu
            assertNotNull("Language must open floating choice menu",langMenu)
            views(langMenu!!.contentView).first { it.tag=="lang_en" }.performClick();settle()
            assertEquals("en",store.language())
            assertTrue(Lang.english)
        }

        // 4. Home style popup menu inside More settings saves home_style key.
        EventStore(context).setLanguage("vi");Lang.load(context)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(controller.get())
            selectHomeInSettings(settings,"home_style_dots")
            assertEquals(HomeStyle.DOTS,store.homeStyle())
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
        // Q-133: home is V7 for everyone; the app background no longer picks the home style.
        assertEquals(HomeStyle.V7,store.homeStyle())
        store.setAppTheme(AppTheme.DAWN)
        assertEquals(HomeStyle.V7,store.homeStyle())
        store.setAppTheme(AppTheme.SYSTEM)
        assertEquals(HomeStyle.V7,store.homeStyle())

        // Selecting Magazine in Settings auto-switches AppTheme to LIGHT.
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(controller.get())
            selectHomeInSettings(settings,"home_style_magazine")
            assertEquals(HomeStyle.MAGAZINE,store.homeStyle())
            assertEquals(AppTheme.LIGHT,store.appTheme())
        }

        // Light theme exposes dark primary text and light surfaces.
        ReferenceUi.applyTheme(context)
        assertEquals(AppTheme.LIGHT,ReferenceUi.theme)
        assertEquals(android.graphics.Color.rgb(0x1B,0x1A,0x22),ReferenceUi.TEXT)
        assertEquals(android.graphics.Color.rgb(0xF4,0xF0,0xE8),ReferenceUi.BACKGROUND)
        assertEquals(android.graphics.Color.WHITE,ReferenceUi.SURFACE)
        assertEquals(android.graphics.Color.rgb(0x5F,0x59,0x4C),ReferenceUi.MUTED)

        // Switching simple home layouts preserves Night and System choices.
        store.applyDawnSet()
        assertEquals(HomeStyle.DAWN,store.homeStyle())
        assertEquals(AppTheme.DAWN,store.appTheme())
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(controller.get())
            selectHomeInSettings(settings,"home_style_dots")
            assertEquals(HomeStyle.DOTS,store.homeStyle())
            assertEquals(AppTheme.DAWN,store.appTheme())
        }
        store.setAppTheme(AppTheme.SYSTEM)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(controller.get())
            selectHomeInSettings(settings,"home_style_calendar")
            assertEquals(HomeStyle.CALENDAR,store.homeStyle())
            assertEquals(AppTheme.SYSTEM,store.appTheme())
        }
    }
}
