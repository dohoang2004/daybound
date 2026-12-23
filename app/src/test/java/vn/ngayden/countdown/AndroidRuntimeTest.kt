package vn.ngayden.countdown

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Insets
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidRuntimeTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun save(bitmap:Bitmap,name:String) {
        val dir=File("build/test-evidence").apply { mkdirs() }
        File(dir,name).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
    }
    private fun findButton(root:ViewGroup,label:String):Button? {
        for(i in 0 until root.childCount) {
            val child=root.getChildAt(i)
            if(child is Button && child.text.toString()==label) return child
            if(child is ViewGroup) findButton(child,label)?.let { return it }
        }
        return null
    }
    private fun findInput(root:ViewGroup):EditText? {
        for(i in 0 until root.childCount) {
            val child=root.getChildAt(i)
            if(child is EditText) return child
            if(child is ViewGroup) findInput(child)?.let { return it }
        }
        return null
    }
    private fun capture(activity:Activity,name:String):Bitmap {
        val view=activity.window.decorView
        val w=1179;val h=2556
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        view.layout(0,0,w,h)
        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap));save(bitmap,name);return bitmap
    }
    private fun texts(root:View):List<TextView> = if(root is ViewGroup) (0 until root.childCount).flatMap { texts(root.getChildAt(it)) } else if(root is TextView) listOf(root) else emptyList()
    private fun rectInRoot(root:View,target:View):Rect {
        val r=Rect(0,0,target.width,target.height)
        (root as ViewGroup).offsetDescendantRectToMyCoords(target,r)
        return r
    }

    @Test fun rendersMainScreenWithFourSampleEventsAndProperMargins() {
        val store=EventStore(context)
        store.setAppTheme(AppTheme.DAWN)
        store.events().forEach { store.delete(it.id) }
        store.save(Event(0,"Đóng Tiền Điện Nước Internet Hàng Tháng",LocalDate.now().plusDays(1),palette=2))
        store.save(Event(0,"Hạn nộp báo cáo hôm nay",LocalDate.now(),palette=0))
        store.save(Event(0,"Nhận lương tháng 12",LocalDate.now().plusDays(3),palette=1))
        store.save(Event(0,"Chuyến đi Đà Lạt cuối năm",LocalDate.now().plusDays(15),palette=4))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val decor=activity.window.decorView as ViewGroup
            val bitmap=capture(activity,"app-home-4events.png")
            val shownTexts=texts(decor).map { it.text.toString() }
            assertTrue(shownTexts.contains("Sự kiện"))
            assertTrue(shownTexts.contains("Đóng Tiền Điện Nước Internet Hàng Tháng"))
            assertTrue(shownTexts.contains("Hạn nộp báo cáo hôm nay"))
            assertTrue(shownTexts.contains("Nhận lương tháng 12"))
            assertTrue(shownTexts.contains("Chuyến đi Đà Lạt cuối năm"))

            // Compare to the unobstructed night artwork at the same coordinates.
            val sky=Bitmap.createBitmap(bitmap.width,bitmap.height,Bitmap.Config.ARGB_8888)
            ReferenceUi.windowBackground().apply {
                setBounds(0,0,sky.width,sky.height)
                draw(Canvas(sky))
            }
            // V7 poster art covers the top edge; only the bottom corners show the bare window background.
            for(x in listOf(0,1178)) for(y in listOf(2555)) {
                val a=sky.getPixel(x,y);val b=bitmap.getPixel(x,y)
                // The list's bottom fade sits over the window background: allow a small shade difference.
                assertTrue("corner $x,$y",listOf(16,8,0).all { sh -> kotlin.math.abs(((a shr sh) and 255)-((b shr sh) and 255))<=12 })
            }

            val menu=findButton(decor,"Menu")!!
            val settings=findButton(decor,"Tìm sự kiện")!!
            val add=findButton(decor,"＋  Thêm sự kiện")!!
            val menuRect=rectInRoot(decor,menu)
            val settingsRect=rectInRoot(decor,settings)
            val addRect=rectInRoot(decor,add)
            assertTrue(menuRect.right<=1179-48 && menuRect.top>=36)
            assertTrue(settingsRect.right<menuRect.left && settingsRect.top>=36)
            assertTrue(addRect.right<=1179-48 && addRect.bottom<=2556-24)

            // Without live blur the button wears the accent in full: nothing behind it may show (BUG-79). Sample inside the glass rim.
            val edgePixel=bitmap.getPixel(addRect.left+12,addRect.centerY())
            assertTrue(Integer.toHexString(edgePixel),listOf(16,8,0).all { shift -> kotlin.math.abs((edgePixel shr shift and 255)-(ReferenceUi.ACCENT shr shift and 255))<=3 })
            sky.recycle()
            var hasAccent=false
            for(y in settingsRect.top+16 until settingsRect.bottom-16) {
                for(x in settingsRect.left+16 until settingsRect.right-16) {
                    val p=bitmap.getPixel(x,y)
                    if(Color.red(p)>230 && Color.green(p)>230 && Color.blue(p)>230) { hasAccent=true;break }
                }
                if(hasAccent) break
            }
            assertTrue("Expected white search icon pixels",hasAccent)

            // Search filters the list while keeping the bottom bar docked near the bottom.
            val search=findInput(decor)!!
            val beforeSearchRect=rectInRoot(decor,search)
            search.setText("Lương")
            val filteredTexts=texts(decor).filter { it.isShown }.map { it.text.toString() }
            assertTrue(filteredTexts.contains("Nhận lương tháng 12"))
            assertFalse(filteredTexts.contains("Chuyến đi Đà Lạt cuối năm"))
            capture(activity,"app-home-search.png")
            val afterSearchRect=rectInRoot(decor,search)
            assertEquals(beforeSearchRect.top,afterSearchRect.top)
            assertTrue(afterSearchRect.top>2200)

            // Simulated system bars + IME insets must shift bottom bar up without touching horizontal padding.
            val sysInsets=WindowInsets.Builder().setInsets(WindowInsets.Type.systemBars(),Insets.of(0,120,0,72)).build()
            decor.dispatchApplyWindowInsets(sysInsets)
            decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1179,2556)
            val insetMenuRect=rectInRoot(decor,menu)
            val insetAddRect=rectInRoot(decor,add)
            assertTrue(insetMenuRect.top>=120+36)
            assertTrue(insetAddRect.bottom<=2556-72-24)

            val imeInsets=WindowInsets.Builder()
                .setInsets(WindowInsets.Type.systemBars(),Insets.of(0,120,0,72))
                .setInsets(WindowInsets.Type.ime(),Insets.of(0,0,0,820))
                .build()
            decor.dispatchApplyWindowInsets(imeInsets)
            decor.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1179,2556)
            val imeAddRect=rectInRoot(decor,add)
            assertTrue(imeAddRect.bottom<=2556-820-24)
        }
    }

    @Test fun createsAndPersistsEventThroughTheAppUi() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            capture(activity,"app-home.png")
            findButton(activity.window.decorView as ViewGroup,"＋  Thêm sự kiện")!!.performClick()
            fun tap(v:android.view.View):Boolean = if(v is android.widget.TextView && v.text.startsWith("Thêm sự kiện")) { generateSequence(v as android.view.View) { it.parent as? android.view.View }.first { it.isClickable }.performClick();true } else (v as? ViewGroup)?.let { g -> (0 until g.childCount).any { tap(g.getChildAt(it)) } } ?: false
            assertTrue("Add sheet offers manual entry",tap(ReferenceUi.lastMenu!!.contentView))
            shadowOf(android.os.Looper.getMainLooper()).idle()
            val intent=shadowOf(activity).nextStartedActivity
            assertEquals(EventEditorActivity::class.java.name,intent.component!!.className)
            Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { editor ->
                findInput(editor.get().window.decorView as ViewGroup)!!.setText("Chuyến đi Đà Lạt")
                capture(editor.get(),"app-editor.png")
                editor.recreate()
                assertEquals("Chuyến đi Đà Lạt",findInput(editor.get().window.decorView as ViewGroup)!!.text.toString())
                findButton(editor.get().window.decorView as ViewGroup,"Lưu")!!.performClick()
                assertTrue(EventStore(editor.get()).events().any { it.title=="Chuyến đi Đà Lạt" })
            }
        }
    }
    @Test fun storesWidgetSelectionsIndependentlyAndHandlesDeletedEvents() {
        val store=EventStore(context)
        val e=store.save(Event(0,"Sinh nhật",LocalDate.now().plusDays(3),2))
        store.setWidget(101,e.id);store.setWidget(102,0)
        assertEquals(listOf(e.id),store.selectedEvents(101).map { it.id })
        assertTrue(store.selectedEvents(102).any { it.id==e.id })
        store.delete(e.id)
        assertTrue(store.selectedEvents(101).isEmpty())
        assertFalse(store.selectedEvents(102).any { it.id==e.id })
    }
    @Test fun allProvidersApplyRemoteViewsResizeAndOpenTheSelectedEvent() {
        val manager=AppWidgetManager.getInstance(context)
        val shadow=shadowOf(manager)
        val store=EventStore(context)
        val event=store.save(Event(0,"Sinh nhật của tôi",LocalDate.now(),2))
        for(preset in WidgetPreset.days) {
            val id=shadow.createWidget(preset.provider,R.layout.widget_countdown)
            store.setWidget(id,event.id)
            val options=Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,preset.columns*72-16)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,preset.rows*72-16)
            }
            manager.updateAppWidgetOptions(id,options)
            WidgetEngine.update(context,id,preset,"Kiểm tra RemoteViews")
            val view=shadow.getViewFor(id).findViewById<View>(R.id.widget_image)
            assertNotNull(view)
            assertTrue(view.contentDescription.toString().contains("Hôm nay"))
            view.performClick()
            val tap=shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
            assertEquals(MainActivity::class.java.name,tap.component!!.className)
            assertEquals(event.id,tap.getLongExtra("event_id",0))
            assertTrue(store.diagnostic(id).contains("Kiểm tra RemoteViews"))
        }
        assertEquals(8,WidgetEngine.active(context).size)
    }
    @Test fun rendersAllEightSizesWithNativeAndroidGraphics() {
        WidgetPreset.days.forEachIndexed { index,preset ->
            val events=listOf(
                Event(1,"Chuyến đi Đà Lạt",LocalDate.now().plusDays(14),index%6),
                Event(2,"Nhận lương",LocalDate.now().plusDays(3),0),
                Event(3,"Sinh nhật",LocalDate.now().plusDays(8),0),
                Event(4,"Một sự kiện nữa",LocalDate.now().plusDays(20),0)
            )
            val bitmap=WidgetRenderer.render(events,preset.columns*72f-16,preset.rows*72f-16)
            assertEquals(0,Color.alpha(bitmap.getPixel(0,0)))
            assertEquals(255,Color.alpha(bitmap.getPixel(bitmap.width/2,bitmap.height/2)))
            save(bitmap,"widget-${preset.columns}x${preset.rows}.png")
        }
        for((label,days) in listOf("today" to 0L,"past" to -1234L,"long-title" to 12345L)) {
            save(WidgetRenderer.render(listOf(Event(1,"Một ngày đặc biệt có tên dài bằng tiếng Việt",LocalDate.now().plusDays(days))),128f,128f),"edge-$label.png")
        }
    }
}
