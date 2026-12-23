package vn.ngayden.countdown

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.os.Looper
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w424dp-h924dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Interaction8bTest {
    private fun settle()=Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun timed(name:String,action:()->Unit) {
        val start=System.nanoTime()
        action()
        println("8B $name "+(System.nanoTime()-start)/1000000.0)
        settle()
    }
    private fun click(root:View,tag:String) {
        val target=checkNotNull(root.findViewWithTag<View>(tag)) { tag }
        timed(tag) { check(target.performClick()) }
    }
    @Test fun widgetLayoutUsesContrastingTextInBothThemes() {
        val app=RuntimeEnvironment.getApplication()
        val manager=android.appwidget.AppWidgetManager.getInstance(app)
        val id=81
        Shadows.shadowOf(manager).putWidgetInfo(id,android.appwidget.AppWidgetProviderInfo().apply {
            provider=android.content.ComponentName(app,Widget4x4::class.java)
        })
        val intent=android.content.Intent(app,WidgetConfigureActivity::class.java)
            .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID,id)
        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT)) {
            EventStore(app).setAppTheme(theme)
            Robolectric.buildActivity(WidgetConfigureActivity::class.java,intent).setup().use { controller ->
                settle()
                val layout=views(controller.get().window.decorView).filterIsInstance<LineRow>()
                    .first { it.title==tr("Bố cục") }
                val fold=openFold(layout)
                fun ink(name:String)=((choice(fold,name) as android.view.ViewGroup).getChildAt(0) as android.widget.TextView).currentTextColor
                val chosen=WidgetStyle.entries.single { choice(fold,it.label).isSelected };val other=WidgetStyle.entries.first { it!=chosen }
                check(ink(chosen.label)==ReferenceUi.ON_ACCENT);check(ink(other.label)==ReferenceUi.TEXT)
                check(choice(fold,other.label).performClick())
                check(ink(other.label)==ReferenceUi.ON_ACCENT && ink(chosen.label)==ReferenceUi.TEXT)
            }
        }
    }
    @Test fun interactions() {
        val app=RuntimeEnvironment.getApplication()
        app.getSharedPreferences("ngayden_v1",0).edit().clear().apply()
        EventStore(app).setLanguage("vi")
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            settle()
            val gear=views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }
            timed("settings") { gear.performClick() }
            settle()
            val settings=openTab(controller.get())
            fun page(tag:String):View = openFold(settings,tag)
            click(page("settings_general"),"settings_language")
            ReferenceUi.lastMenu?.dismiss();settle()
            views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()=="Widget" }.performClick();settle()
            click(openTab(controller.get()),"settings_widget_bg")
            val choice=views(checkNotNull(ReferenceUi.lastMenu).contentView).first { (it.tag as? String)?.startsWith("widget_bg_")==true && it.tag!="widget_bg_AUTO" }
            timed("select") { check(choice.performClick()) }
            settle()
            timed("liquid_glass") { LiquidGlass.update(75) }
            val look=page("settings_look")
            click(look,"settings_home_style")
            ReferenceUi.lastMenu?.dismiss()
            click(look,"settings_app_icon")
            ReferenceUi.lastMenu?.dismiss()
            settle()
            val row=look.findViewWithTag<View>("accent_dot_1")
            timed("select-accent") { row.performClick() }
            check(EventStore(app).accentIndex()==1)
        }
        Robolectric.buildActivity(EventEditorActivity::class.java).use { controller ->
            timed("editor") { controller.setup() }
            val root=controller.get().window.decorView
            timed("picker-rgb") { ColorPicker.show(controller.get(),tr("Màu đầu"),android.graphics.Color.BLUE) {} }
            ShadowDialog.getLatestDialog().dismiss()
            settle()
            for(tag in listOf("date","time","color","location","repeat","widget_bg","pattern","icon","after")) {
                click(root,"editor_row_$tag")
                ReferenceUi.lastMenu?.dismiss() ?: ShadowDialog.getLatestDialog()?.dismiss()
                settle()
            }
        }
    }
    private fun capture(root:View,name:String) {
        settle()
        ArtworkQueue.worker.submit {}.get(10,java.util.concurrent.TimeUnit.SECONDS)
        settle()
        val image=android.graphics.Bitmap.createBitmap(root.width,root.height,android.graphics.Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(image))
        for(dir in listOf("glass-8b","audit-8b")) {
            val file=java.io.File("build/test-evidence/$dir/$name.png")
            file.parentFile.mkdirs()
            file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
        }
        image.recycle()
    }
    @Test fun glassInsetsAndSwitch() {
        val app=RuntimeEnvironment.getApplication()
        app.getSharedPreferences("ngayden_v1",0).edit().clear().apply()
        val store=EventStore(app)
        store.setLanguage("vi")
        store.setHomeStyle(HomeStyle.V7)
        for((theme,name) in listOf(AppTheme.DAWN to "dem",AppTheme.LIGHT to "ngay")) {
            store.setAppTheme(theme)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                val activity=controller.get()
                val home=activity.window.decorView
                settle()
                val container=activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                val insets=android.view.WindowInsets.Builder().setInsets(android.view.WindowInsets.Type.statusBars(),
                    android.graphics.Insets.of(0,210,0,0)).build()
                container.dispatchApplyWindowInsets(insets)
                settle()
                val gear=views(home).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }
                fun y(view:View)=IntArray(2).also { view.getLocationInWindow(it) }[1]
                check(y(views(home).first { it.tag=="home_search_open" })>=210)
                check(y(home.findViewWithTag("v7_poster"))<210)
                val search=home.findViewWithTag<View>("home_search_glass")
                check(search.clipToOutline && search.background!=null)
                capture(home,"trang-chu-$name")
                gear.performClick()
                settle()
                val window=activity.window
                check(window.statusBarColor==android.graphics.Color.TRANSPARENT)
                val settings=openTab(activity)
                capture(settings,"cai-dat-$name")
                check(y(settings.findViewWithTag("form_sky"))<210)
                check(y(settings.findViewWithTag("settings_header_bar"))>=210)
                val toggle=ReferenceUi.rowSwitch(activity,false)
                settings.findViewWithTag<ViewGroup>(ReferenceUi.SHEET_BODY).addView(toggle)
                settle()
                val track=toggle.trackDrawable
                val w=ReferenceUi.dp(activity,51f)
                val h=ReferenceUi.dp(activity,31f)
                check(track.intrinsicWidth==w && track.intrinsicHeight==h)
                fun sample(on:Boolean):Int {
                    toggle.isChecked=on
                    settle()
                    val bitmap=android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888)
                    val canvas=android.graphics.Canvas(bitmap)
                    track.setBounds(0,0,w,h) // the row may sit below the fold and never get drawn
                    canvas.translate(-track.bounds.left.toFloat(),-track.bounds.top.toFloat())
                    track.draw(canvas)
                    val knob=bitmap.getPixel(if(on) w-h/2 else h/2,h/2)
                    check(knob==if(on) ReferenceUi.ON_ACCENT else android.graphics.Color.WHITE) { "$name on=$on knob=${Integer.toHexString(knob)} bounds=${track.bounds} laid=${toggle.isLaidOut} ${toggle.width}x${toggle.height}" }
                    return bitmap.getPixel(if(on) h/3 else w-h/3,h/2)
                }
                check(android.graphics.Color.alpha(sample(false)) in 1..254)
                check(sample(true)==ReferenceUi.ACCENT)
                toggle.isChecked=false
                for(item in listOf("look","reminders","calendar_sync","general")) {
                    openFold(settings,"settings_$item")
                    capture(window.decorView,"$item-$name")
                }
            }
            Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
                val editor=controller.get().window.decorView
                capture(editor,"sua-su-kien-$name")
                ColorPicker.show(controller.get(),tr("Màu đầu"),android.graphics.Color.BLUE) {}
                capture(ShadowDialog.getLatestDialog().window!!.decorView,"mau-$name")
                ShadowDialog.getLatestDialog().dismiss()
                settle()
                for(item in listOf("date","time","color","location","repeat")) {
                    click(editor,"editor_row_$item")
                    val popup=ReferenceUi.lastMenu
                    val dialog=ShadowDialog.getLatestDialog()
                    capture(popup?.contentView ?: dialog.window!!.decorView,"$item-$name")
                    popup?.dismiss() ?: dialog.dismiss()
                    settle()
                }
            }
        }
    }
}
