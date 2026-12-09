package vn.ngayden.countdown

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceSmokeTest {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext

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
    private fun evidenceDirectory()=File(context.getExternalFilesDir(null),"test-evidence").apply { mkdirs() }
    private fun save(bitmap:Bitmap,name:String) { File(evidenceDirectory(),name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }

    @Test fun launchCreateAndPersistAnEvent() {
        val title="Kiểm tra trên Android"
        ActivityScenario.launch(EventEditorActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val root=activity.window.decorView as ViewGroup
                findInput(root)!!.setText(title)
                findButton(activity.window.decorView as ViewGroup,"Lưu sự kiện")!!.performClick()
                assertTrue(EventStore(activity).events().any { it.title==title })
            }
            instrumentation.waitForIdleSync()
            save(instrumentation.uiAutomation.takeScreenshot(),"app-home.png")
            scenario.recreate()
            scenario.onActivity { activity -> assertTrue(EventStore(activity).events().any { it.title==title }) }
        }
        EventStore(context).events().filter { it.title==title }.forEach { EventStore(context).delete(it.id) }
    }

    @Test fun rendersEveryPresetIncludingTodayAndPast() {
        val dates=listOf(LocalDate.now(),LocalDate.now().plusDays(14),LocalDate.now().minusDays(2))
        WidgetPreset.entries.forEachIndexed { index,preset ->
            val events=dates.mapIndexed { i,date -> Event((i+1).toLong(),if(i==0) "Một sự kiện có tên tiếng Việt khá dài" else "Ngày đặc biệt ${i+1}",date,index%6) }
            val bitmap=WidgetRenderer.render(events,preset.columns*72f-16,preset.rows*72f-16)
            assertTrue(bitmap.width>0 && bitmap.height>0)
            assertEquals(Color.TRANSPARENT,bitmap.getPixel(0,0))
            assertTrue(Color.alpha(bitmap.getPixel(bitmap.width/2,bitmap.height/2))>0)
            save(bitmap,"widget-${preset.columns}x${preset.rows}.png")
        }
    }

    @Test fun allEightProvidersAreInstalledAndWidgetSelectionsStayIndependent() {
        val manager=AppWidgetManager.getInstance(context)
        val installed=manager.installedProviders.filter { it.provider.packageName==context.packageName }
        assertEquals(8,installed.size)
        WidgetPreset.entries.forEach { preset -> assertTrue(installed.any { it.provider==ComponentName(context,preset.provider) }) }
        val store=EventStore(context)
        val e=store.save(Event(0,"Lưu dữ liệu thử",LocalDate.now().plusDays(3)))
        try {
            store.setWidget(900001,e.id);store.setWidget(900002,0)
            assertEquals(listOf(e.id),store.selectedEvents(900001).map { it.id })
            assertTrue(store.selectedEvents(900002).size>=store.selectedEvents(900001).size)
            store.delete(e.id)
            assertTrue(store.selectedEvents(900001).isEmpty())
        } finally { store.deleteWidget(900001);store.deleteWidget(900002);store.delete(e.id) }
    }
}
