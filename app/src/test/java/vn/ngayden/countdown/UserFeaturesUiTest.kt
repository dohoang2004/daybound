package vn.ngayden.countdown

import android.app.Dialog
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UserFeaturesUiTest {
    private val app get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun rowText(view:View)=when(view) { is Button -> view.text.toString();is ReferenceRow -> view.text.toString();is LineRow -> if(view.value.isBlank()) view.title else "${view.title}\n${view.value}";else -> "" }
    private fun button(root:View,prefix:String)=views(root).first { (it is Button || it is ReferenceRow || it is LineRow) && rowText(it).startsWith(prefix) }
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }
    private fun latest():Dialog { settle();return ShadowDialog.getLatestDialog() }
    private fun dialogRoot()=latest().window!!.decorView
    private fun screenshot(root:View,name:String,extraDir:File?=null) {
        settle();root.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY));root.layout(0,0,1179,2556)
        val bitmap=Bitmap.createBitmap(1179,2556,Bitmap.Config.ARGB_8888);root.draw(Canvas(bitmap))
        val dir=File("build/test-evidence").apply { mkdirs() };File(dir,name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        extraDir?.apply { mkdirs() }?.let { File(it,name).outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG,100,out) } }
    }
    private fun evidenceDir()=File(System.getenv("TEMP") ?: System.getProperty("java.io.tmpdir"),"ngayden-0.8.0-I2")
    @Before fun clear() { app.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun userCanChooseCustomHexRepeatAndWeeksThenSaveThem() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get();val root=activity.window.decorView
            views(root).filterIsInstance<EditText>().first().setText("Lịch lặp tùy chỉnh")
            views(root).first { it.tag=="editor_more_toggle" }.performClick()
            views(root).first { it.tag=="editor_row_format" }.performClick();val format=dialogRoot()
            views(format).filterIsInstance<Switch>().first { it.text.toString()=="Đơn vị tùy chỉnh" }.isChecked=true
            views(format).filterIsInstance<Switch>().first { it.text.toString()=="Tuần" }.isChecked=true
            button(format,"Xong").performClick();settle()
            views(root).first { it.tag=="editor_row_repeat" }.performClick();settle()
            views(ReferenceUi.lastMenu!!.contentView).first { it.tag=="repeat_opt_CUSTOM" }.performClick()
            val repeat=dialogRoot();val pickers=views(repeat).filterIsInstance<NumberPicker>();pickers[0].value=2;pickers[1].value=3
            button(repeat,"Xong").performClick();settle()
            views(root).first { it.tag=="editor_color_custom" }.performClick();button(dialogRoot(),"Màu đầu").performClick();val color=dialogRoot()
            views(color).filterIsInstance<EditText>().first().setText("#11AA66");button(color,"Áp dụng").performClick();settle()
            views(root).first { it.tag=="editor_color_custom" }.performClick();button(dialogRoot(),"Màu cuối").performClick();val end=dialogRoot()
            views(end).filterIsInstance<EditText>().first().setText("#2255DD");button(end,"Áp dụng").performClick();settle()
            controller.recreate();val recreated=controller.get().window.decorView
            assertTrue(rowText(views(recreated).first { it.tag=="editor_row_repeat" }).contains("2 tháng"))
            assertTrue(rowText(views(recreated).first { it.tag=="editor_row_format" }).contains("Tùy chỉnh"))
            views(recreated).first { it.tag=="editor_save" }.performClick()
            val saved=EventStore(app).events().first { it.title=="Lịch lặp tùy chỉnh" }
            assertEquals(RepeatUnit.MONTHS,saved.repeat);assertEquals(2,saved.interval);assertEquals(DisplayMode.CUSTOM,saved.display);assertEquals(setOf(CountUnit.WEEKS),saved.units)
            assertEquals(Color.parseColor("#11AA66"),saved.colorStart);assertEquals(Color.parseColor("#2255DD"),saved.colorEnd)
            val bitmap=WidgetRenderer.render(listOf(saved),280f,180f,context=app)
            val dir=File("build/test-evidence").apply { mkdirs() };File(dir,"custom-color-weeks.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
    }
    @Test fun userCanAddAnotherDateFromTheDateList() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            views(root).filterIsInstance<EditText>().first().setText("Nhiều ngày hẹn")
            views(root).first { it.tag=="editor_more_toggle" }.performClick()
            views(root).first { it.tag=="editor_row_extra_dates" }.performClick()
            button(dialogRoot(),"Các mốc ngày bổ sung").performClick();val dates=dialogRoot()
            val target=LocalDate.now().plusDays(14).withDayOfMonth(25)
            views(dates).first { it.tag=="calendar_$target" }.performClick()
            button(dates,"Áp dụng").performClick();settle();views(root).first { it.tag=="editor_save" }.performClick()
            assertEquals(listOf(target),EventStore(app).events().first { it.title=="Nhiều ngày hẹn" }.extraDates)
        }
    }
    @Test fun widgetConfiguratorLetsUserSelectManyEventsAndGridLayout() {
        val store=EventStore(app)
        val a=store.save(Event(0,"Nhận lương",LocalDate.now().plusDays(2)));val b=store.save(Event(0,"Chuyến đi",LocalDate.now().plusDays(8)))
        val manager=AppWidgetManager.getInstance(app);val shadow=shadowOf(manager)
        val id=shadow.createWidget(Widget4x4::class.java,R.layout.widget_countdown)
        shadow.putWidgetInfo(id,AppWidgetProviderInfo().apply { provider=ComponentName(app,Widget4x4::class.java) })
        manager.updateAppWidgetOptions(id,Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,396);putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,124) })
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(app,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            val root=controller.get().window.decorView
            val picker=views(root).first { it.tag=="widget_event_picker" }
            assertEquals(View.GONE,picker.visibility)
            val autoSwitch=views(root).filterIsInstance<Switch>().first { it.text.toString()=="Tự lấy tất cả sự kiện" }
            autoSwitch.isChecked=false;settle()
            assertEquals(View.VISIBLE,picker.visibility)
            val rows=views(picker).filterIsInstance<CheckBox>()
            val rowA=rows.first { it.text.contains("Nhận lương") }
            val rowB=rows.first { it.text.contains("Chuyến đi") }
            // Keep only a and b selected (preselection may include all visible slots).
            rows.forEach { row ->
                val want=row===rowA || row===rowB
                if(row.isChecked!=want) row.performClick()
            }
            assertTrue(rowA.isChecked);assertTrue(rowB.isChecked)
            rowB.performClick();assertFalse(rowB.isChecked)
            rowB.performClick();assertTrue(rowB.isChecked)
            screenshot(root,"widget-event-picker.png",evidenceDir())
            choice(openFold(views(root).filterIsInstance<LineRow>().first { it.title=="Bố cục" }),WidgetStyle.GRID.label).performClick();settle()
            screenshot(root,"widget-configurator.png")
            val image=views(root).filterIsInstance<ImageView>().first { it.tag=="widget_config_preview" }
            assertEquals(396f/124f,image.width.toFloat()/image.height,.03f)
            button(root,"Lưu widget").performClick()
            assertEquals(listOf(a.id,b.id),store.config(id).ids);assertEquals(WidgetStyle.GRID,store.config(id).style)
        }
    }

    @Test fun widgetEventPickerHidesWhenAutoEnabled() {
        val store=EventStore(app)
        store.save(Event(0,"Hạn chót",LocalDate.now().plusDays(3)))
        val manager=AppWidgetManager.getInstance(app);val shadow=shadowOf(manager)
        val id=shadow.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        shadow.putWidgetInfo(id,AppWidgetProviderInfo().apply { provider=ComponentName(app,Widget2x2::class.java) })
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent(app,WidgetConfigureActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            val root=controller.get().window.decorView
            val picker=views(root).first { it.tag=="widget_event_picker" }
            val autoSwitch=views(root).filterIsInstance<Switch>().first { it.text.toString()=="Tự lấy tất cả sự kiện" }
            assertEquals(View.GONE,picker.visibility)
            autoSwitch.isChecked=false;settle()
            assertEquals(View.VISIBLE,picker.visibility)
            assertTrue("Turning off auto should preselect visible widget events",views(picker).filterIsInstance<CheckBox>().any { it.isChecked })
            autoSwitch.isChecked=true;settle()
            assertEquals(View.GONE,picker.visibility)
        }
    }

    @Test fun appearanceSettingsShowPreviewsAndAppIconGridMatchesManifest() {
        val pm=app.packageManager
        val flags=PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS
        val info=pm.getPackageInfo(app.packageName,flags)
        val launcherAliases=info.activities.orEmpty().filter { it.name.startsWith("${app.packageName}.Launcher") }
        assertEquals("Old aliases stay, or an updated phone loses its launcher icon",14,AppAppearance.aliases.size)
        assertEquals(10,AppAppearance.labels.size)
        assertEquals(14,launcherAliases.size)
        assertEquals(AppAppearance.aliases.map { "${app.packageName}.$it" }.toSet(),launcherAliases.map { it.name }.toSet())
        val enabledByDefault=launcherAliases.filter { it.enabled }
        assertEquals(listOf("${app.packageName}.LauncherDefault"),enabledByDefault.map { it.name })
        launcherAliases.forEach { alias ->
            assertTrue("Missing mipmap icon for ${alias.name}",alias.icon!=0)
            assertNotNull("Drawable must load for ${alias.name}",app.getDrawable(alias.icon))
        }

        val store=EventStore(app)
        store.save(Event(0,"Du lịch Đà Lạt",LocalDate.now().plusDays(12),palette=2,icon="✈️"))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            button(root,"Cài đặt").performClick()
            settle();val settings=openTab(controller.get())

            // Popup accent dots: Mặc định first (selected by default), then 6 colours; floating selectors for background & home style.
            val look=views(openFold(settings,"settings_look"))
            val accentDots=look.filter { it.tag?.toString()?.startsWith("accent_dot_")==true }
            assertEquals(ReferenceUi.ACCENTS.size,accentDots.size)
            assertTrue(accentDots[0].isSelected)
            assertEquals(4,look.count { it.tag?.toString()?.startsWith("app_bg_")==true })

            // New widget background floating menu: preview tiles for pickable themes.
            button(root,"Widget").performClick();settle()
            button(openTab(controller.get()),"Nền widget mới").performClick();settle()
            val widgetMenu=ReferenceUi.lastMenu!!
            val widgetThemeRows=views(widgetMenu.contentView).filterIsInstance<ReferenceRow>()
            assertEquals(PICKABLE_WIDGET_THEMES.size,widgetThemeRows.size)
            assertTrue(widgetThemeRows.all { views(it).filterIsInstance<ImageView>().isNotEmpty() })
            widgetMenu.dismiss();settle()

            // More settings expands to reveal Home style floating menu & App icon grid sheet.
            views(openFold(settings,"settings_look")).first { it.tag=="settings_home_style" }.performClick();settle()
            val homeMenu=ReferenceUi.lastMenu!!
            assertNotNull(views(homeMenu.contentView).firstOrNull { it.tag=="home_style_v7" })
            assertNotNull(views(homeMenu.contentView).firstOrNull { it.tag=="home_style_calendar" })
            assertNotNull(views(homeMenu.contentView).firstOrNull { it.tag=="home_style_dawn" })
            assertNotNull(views(homeMenu.contentView).firstOrNull { it.tag=="home_style_magazine" })
            assertNotNull(views(homeMenu.contentView).firstOrNull { it.tag=="home_style_dots" })
            homeMenu.dismiss();settle()

            // Q-63: ten icons in 3 columns; trying one keeps the grid open and moves the ring, "Xong" closes it.
            views(openFold(settings,"settings_look")).first { it.tag=="settings_app_icon" }.performClick();settle()
            val iconSheet=ReferenceUi.lastMenu!!.contentView
            val tiles=AppAppearance.labels.indices.map { index -> views(iconSheet).first { it.tag=="app_icon_$index" } }
            assertTrue(tiles[0].isSelected)
            assertFalse(tiles[4].isSelected)
            tiles[4].performClick()
            assertTrue(tiles[4].isSelected)
            assertFalse(tiles[0].isSelected)
            assertEquals(4,AppAppearance.selected(controller.get()))
            assertTrue(ReferenceUi.lastMenu!!.isShowing)
            views(iconSheet).first { it.tag=="app_icon_done" }.performClick();settle()
            assertNull(ReferenceUi.lastMenu)
            AppAppearance.choose(0)
        }
    }

    /** A phone that picked an icon in an older version keeps it, and the picker shows its new design as chosen. */
    @Test fun oldIconAliasesCountAsTheirNewDesign() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get();val pm=app.packageManager
            fun state(alias:String)=pm.getComponentEnabledSetting(android.content.ComponentName(app,"${app.packageName}.$alias"))
            fun set(alias:String,value:Int)=pm.setComponentEnabledSetting(android.content.ComponentName(app,"${app.packageName}.$alias"),value,PackageManager.DONT_KILL_APP)
            set("LauncherDefault",PackageManager.COMPONENT_ENABLED_STATE_DISABLED);set("LauncherRose",PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            assertEquals(1,AppAppearance.selected(activity))
            AppAppearance.choose(1);AppAppearance.commit(app)
            assertEquals("Nothing to change",PackageManager.COMPONENT_ENABLED_STATE_ENABLED,state("LauncherRose"))
            AppAppearance.choose(3)
            assertEquals("The app closes if the alias changes while it is open",PackageManager.COMPONENT_ENABLED_STATE_ENABLED,state("LauncherRose"))
            assertEquals(3,AppAppearance.selected(activity))
            AppAppearance.commit(app)
            assertEquals(listOf("LauncherStamp"),AppAppearance.aliases.filter { state(it)==PackageManager.COMPONENT_ENABLED_STATE_ENABLED })
        }
    }
}
