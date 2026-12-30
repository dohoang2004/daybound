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
    private fun rectIn(ancestor:ViewGroup,target:View):Rect =
        Rect(0,0,target.width,target.height).also { ancestor.offsetDescendantRectToMyCoords(target,it) }

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        Weather.save(context,Weather.Config())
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

                // Q-254: seven doors straight on the page, grouped by empty space; the light is three pills.
                val visibleRows=all.filterIsInstance<LineRow>().filter { it.isShown }
                assertEquals("$lang seven rows",7,visibleRows.size)
                val rowTitles=visibleRows.map { it.titleView }
                assertEquals("$lang all row titles must share one textSize",setOf(sp(ReferenceUi.TEXT_ROW)),rowTitles.map { it.textSize }.toSet())
                assertEquals("$lang light pills",listOf("app_bg_SYSTEM","app_bg_DAWN","app_bg_LIGHT"),
                    all.mapNotNull { it.tag as? String }.filter { it.startsWith("app_bg_") })
                assertEquals("app_bg_${theme.name}",all.single { (it.tag as? String)?.startsWith("app_bg_")==true && it.isSelected }.tag)
                assertTrue("$lang no rain background, no accent dots, no old defaults",
                    all.none { it.tag?.toString()?.startsWith("accent_dot_")==true || it.tag=="app_bg_RAIN" || it.tag=="settings_defaults" })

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
                // The licenses live inside the about fold now (Q-48, Q-50).
                val about=openFold(settingsRoot,"settings_about")
                val license=views(about).firstOrNull { it.tag=="settings_footer_license" } as? LineRow
                assertNotNull("$lang the about fold holds the licenses row",license)
                assertTrue("$lang license row must be clickable",license!!.isClickable)
            }
        }
    }

    @Test fun settings3bMainRowsWithIconsScrollFadeAndNoClippedTextAcrossNightDayViEn() {
        val expectedOrder=listOf(
            "settings_reminders","settings_calendar_sync","settings_weather",
            "settings_import_backup","settings_language","settings_explore","settings_about"
        )
        val foldingOrder=expectedOrder- "settings_explore" - "settings_language" // the page and the menu row open nothing under them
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

                    // Every door opens in place, one at a time; nothing cut off there either.
                    for(door in foldingOrder) {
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
                    views(settingsRoot).first { it.tag=="settings_about" }.performClick();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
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
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(controller.get())
            // Q-254: the reminders keep the summary, the exact alarm, the default reminders and the phone's notifications.
            val remRoot=openFold(settings,"settings_reminders")
            assertEquals(listOf("morning_summary","defaults_reminders"),
                views(remRoot).filterIsInstance<LineRow>().filter { it.isShown }.mapNotNull { it.tag })
            val exactSwitch=views(remRoot).filterIsInstance<android.widget.Switch>().first { it.text.toString()==tr("Nhắc đúng giờ") }
            assertFalse(EventStore(context).preciseReminders())
            exactSwitch.isChecked=true
            assertTrue("Exact reminders preference saved",EventStore(context).preciseReminders())
            assertTrue(views(remRoot).filterIsInstance<LineRow>().any { it.title==tr("Thông báo của máy") })

            // Weather: one switch, and the place row with the city merged into it.
            val weatherRoot=openFold(settings,"settings_weather")
            assertNotNull(views(weatherRoot).filterIsInstance<android.widget.Switch>().first { it.tag=="weather_on" })
            views(weatherRoot).first { it.tag=="weather_on" }.let { (it as android.widget.Switch).isChecked=true }
            settle()
            assertNotNull("Place and city are one row",openFold(openTab(controller.get()),"settings_weather").findViewWithTag<View>("weather_source"))

            // Data: backup, import, export and the leave days.
            val backupRoot=openFold(settings,"settings_import_backup")
            assertNotNull(views(backupRoot).firstOrNull { it.tag=="cloud_backup" })
            assertNotNull(views(backupRoot).firstOrNull { it.tag=="backup_import" })
            assertNotNull(views(backupRoot).firstOrNull { it.tag=="backup_export" })
            assertNotNull(views(backupRoot).firstOrNull { it.tag=="settings_leave" })
            views(settings).first { it.tag=="backup_import" }.performClick();settle()
            for(source in listOf("import_calendar","import_ics","import_backup")) assertNotNull(source,ReferenceUi.lastMenu!!.contentView.findViewWithTag<View>(source))
            ReferenceUi.lastMenu!!.dismiss()

            // About: the icon, the weekly question and the licenses.
            val about=openFold(settings,"settings_about")
            assertNotNull(views(about).firstOrNull { it.tag=="settings_app_icon" })
            views(about).first { it.tag=="settings_footer_license" }.performClick();settle()
            val licenseDialog=ShadowDialog.getLatestDialog()
            val licenseTexts=views(licenseDialog.window!!.decorView).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(tr("Bản quyền và giấy phép") in licenseTexts)
            licenseDialog.dismiss();settle()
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
    @Test fun rainIsNotAChoiceAndOneSwitchMovesTheGlass() {
        val store=EventStore(context)
        store.setLiquidGlass(false);store.chooseWidgetGlass(false)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val root=openTab(controller.get())
            val all=views(root)
            assertTrue(all.none { it.tag=="reference_done" })
            val sky=all.filterIsInstance<V7PosterView>().single { it.tag=="form_sky" }
            assertFalse(sky.rain)
            assertTrue(all.none { it.tag=="rain" || it.tag=="settings_rain_glass" || it.tag=="app_bg_RAIN" })
            assertTrue(all.filterIsInstance<LineRow>().single { it.tag=="settings_weather" }.value==tr("Tắt"))
            // One switch for the glass: app and widgets move together, no five-step menu.
            val toggle=all.single { it is android.widget.Switch && it.tag=="settings_liquid" } as android.widget.Switch
            toggle.isChecked=true;settle()
            assertTrue(store.liquidGlass()>0 || !LiquidGlass.supported)
            assertTrue("The widget glass follows",store.widgetGlass()>0)
            toggle.isChecked=false;settle()
            assertEquals(0,store.liquidGlass());assertEquals(0,store.widgetGlass());assertEquals(0,LiquidGlass.level)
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
            // A saved rain background reads and shows as the night pill; the pill itself is gone.
            assertTrue(all.first { it.tag=="app_bg_DAWN" }.isSelected)
            assertTrue(all.none { it.tag=="app_bg_RAIN" })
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
            val widgetTab=openWidgets(controller.get())
            val all=views(widgetTab)
            // c2-9: live preview from the real renderer, primary Add button, active widgets list, and New widget row.
            assertNotNull("Live widget preview present",widgetTab.findViewWithTag<View>("widget_style_sample"))
            assertNotNull("Primary add button present",widgetTab.findViewWithTag<View>("widgets_pin_button"))
            assertNotNull("Active widgets list present",widgetTab.findViewWithTag<View>("widgets_active_list"))
            assertEquals(listOf("settings_widget_bg","settings_far_units"),all.filterIsInstance<LineRow>().filter { it.isShown }.map { it.tag })

            // CAT-GIAM #32, 39: the single Liquid Glass switch in Settings applies to every widget without changing theme or style.
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val toggle=views(openTab(controller.get())).first { it.tag=="settings_liquid" } as android.widget.Switch
            if(toggle.isChecked) { toggle.performClick();settle() }
            for(id in listOf(own,bare)) assertEquals(0,store.config(id).liquid)
            toggle.performClick();settle()
            for(id in listOf(own,bare)) assertEquals(LiquidGlass.DEFAULT_LEVEL,store.config(id).liquid)
            assertEquals("Nothing else about the widget changes",WidgetConfig(theme=WidgetTheme.NIGHT,style=WidgetStyle.LIST,liquid=LiquidGlass.DEFAULT_LEVEL),store.config(own).copy(glass=WidgetConfig().glass))
            toggle.performClick();settle()
            for(id in listOf(own,bare)) assertEquals(0,store.config(id).liquid)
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

            // 2. A pill saves the app_theme key.
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick();settle()
            views(openTab(controller.get())).first { it.tag=="app_bg_LIGHT" }.performClick();settle()
            assertEquals(AppTheme.LIGHT,store.appTheme())
        }

        // 3. Language popup menu saves language key.
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            val settings=openTab(controller.get())
            views(settings).first { it.tag=="settings_language" }.performClick();settle()
            val langMenu=ReferenceUi.lastMenu
            assertNotNull("Language must open floating choice menu",langMenu)
            views(langMenu!!.contentView).first { it.tag=="lang_en" }.performClick();settle()
            assertEquals("en",store.language())
            assertTrue(Lang.english)
        }
    }

    @Test fun referenceRowHandlesSubtitleUpdatesCheckmarksAndValuePills() {
        val parent=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        val valueRow=ReferenceUi.lineRow(parent,"Nền widget mới","Theo màu sự kiện") {}.apply { subtitle="Mặc định" }
        assertEquals(View.VISIBLE,valueRow.subtitleView.visibility)
        assertEquals("Mặc định",valueRow.subtitleView.text.toString())
        valueRow.subtitle="Kính mờ"
        assertEquals("Kính mờ",valueRow.subtitleView.text.toString())
        assertEquals(View.VISIBLE,valueRow.valueView.visibility)
        valueRow.value="Kính mờ"
        assertEquals("Kính mờ",valueRow.valueView.text.toString())

        val checkRow=ReferenceUi.lineRow(parent,"Đen OLED","✓") {}
        assertEquals(View.GONE,checkRow.valueView.visibility)
        assertTrue(checkRow.isSelected && views(checkRow).any { it is CheckView && it.visibility==View.VISIBLE })

        val pillRow=ReferenceUi.lineRow(parent,"Ngày đích","22/12/26") {}.apply { valuePill=true }
        assertEquals(View.VISIBLE,pillRow.valueView.visibility)
        assertTrue(views(pillRow).filterIsInstance<TextView>().any { it.text.toString()=="22/12/26" && it.visibility==View.VISIBLE })
    }

    @Test fun lightThemeUsesDarkTextAndCreamSurface() {
        EventStore(context).setAppTheme(AppTheme.LIGHT)
        ReferenceUi.applyTheme(context)
        assertEquals(AppTheme.LIGHT,ReferenceUi.theme)
        assertEquals(android.graphics.Color.rgb(0x1B,0x1A,0x22),ReferenceUi.TEXT)
        assertEquals(android.graphics.Color.rgb(0xF4,0xF0,0xE8),ReferenceUi.BACKGROUND)
        assertEquals(android.graphics.Color.WHITE,ReferenceUi.SURFACE)
        assertEquals(android.graphics.Color.rgb(0x5F,0x59,0x4C),ReferenceUi.MUTED)
    }
}
