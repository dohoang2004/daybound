package vn.ngayden.countdown

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Looper
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayOutputStream
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class WidgetCellsTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun activityOf(ctx:Context?):android.app.Activity? {
        var current=ctx
        while(current is ContextWrapper) {
            if(current is android.app.Activity) return current
            current=current.baseContext
        }
        return current as? android.app.Activity
    }

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
        PhotoStorage.clearCache()
        ReferenceUi.dropShots()
    }

    @After fun cleanup() {
        EventStore(context).setLanguage("vi")
        Lang.load(context)
        ReferenceUi.dropShots()
        PhotoStorage.clearCache()
    }

    @Test fun estimatesColorOsCellsFromMeasuredDp() {
        val cases=listOf(
            Triple(129f,147f,2 to 2),
            Triple(244f,179f,3 to 2),
            Triple(290f,158f,4 to 2),
            Triple(291f,158f,4 to 2),
            Triple(416f,179f,5 to 2),
            Triple(189f,87f,3 to 1),
            Triple(190f,87f,3 to 1),
            Triple(413f,528f,5 to 6),
            // BUG-65: Find X5 Pro, as the launcher reports them.
            Triple(105.75f,110.8f,2 to 2),Triple(90f,55.7f,2 to 1),Triple(131.6f,308f,2 to 4),Triple(198f,134f,3 to 2),
            Triple(141f,55.7f,3 to 1),Triple(201.75f,221.25f,3 to 3),Triple(203.6f,308f,3 to 4),Triple(275.6f,308f,4 to 4),
            // Find X9 Pro, five columns.
            Triple(136f,80f,2 to 1),Triple(204f,80f,3 to 1),Triple(136f,160f,2 to 2),Triple(204f,240f,3 to 3),Triple(272f,300f,4 to 4),
        )
        cases.forEach { (w,h,expected) ->
            assertEquals("ColorOS ${w.toInt()}×${h.toInt()}",expected,WidgetEngine.cells(w,h,colorOs=true))
        }
        assertEquals(1 to 1,WidgetEngine.cells(10f,10f,colorOs=true))
        assertEquals(5 to 6,WidgetEngine.cells(900f,900f,colorOs=true))
    }

    @Test fun estimatesOtherLauncherCellsFromMeasuredDp() {
        val cases=listOf(
            Triple(285f,100f,3 to 1),
            Triple(285f,436f,3 to 4),
        )
        cases.forEach { (w,h,expected) ->
            assertEquals("Other ${w.toInt()}×${h.toInt()}",expected,WidgetEngine.cells(w,h,colorOs=false))
        }
        assertEquals(1 to 1,WidgetEngine.cells(10f,10f,colorOs=false))
        assertEquals(6 to 8,WidgetEngine.cells(900f,1200f,colorOs=false))
    }

    @Test fun sizeLabelFormatsCellsInVietnameseAndEnglish() {
        assertEquals("3×4 ô",WidgetEngine.sizeLabel(SizeF(285f,436f)))
        EventStore(context).setLanguage("en");Lang.load(context)
        assertEquals("3×4 cells",WidgetEngine.sizeLabel(SizeF(285f,436f)))
    }

    @Test fun recreateDropsOldActivitySheetsAndMenuWhileRestoringSettings() {
        val others=ReferenceUi.openSheets.toList() // left by other tests in this process
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val first=controller.get()
            // Open and leave a menu to ensure dropSheets clears lastMenu too.
            val addBtn=views(first.window.decorView).filterIsInstance<Button>().first { it.text.toString().contains("Thêm sự kiện") }
            addBtn.performClick()
            assertNotNull(ReferenceUi.lastMenu)
            ReferenceUi.lastMenu!!.dismiss()
            assertNull("Dismissing menu must clear lastMenu",ReferenceUi.lastMenu)

            // Open Settings -> Cài đặt chung -> Đã lưu trữ (a sheet over the page).
            EventStore(first).let { it.archive(it.save(Event(0,"Chuyến đi mẫu",java.time.LocalDate.now().plusDays(3))),true) }
            views(first.window.decorView).filterIsInstance<Button>().first { it.text.toString()=="Cài đặt" }.performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            views(openTab(first)).first { it.tag=="settings_explore" }.performClick();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));views(org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView).first { it.tag=="explore_archive" }.performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            assertTrue("Expected the sheet open",ReferenceUi.openSheets.any { activityOf(it.context)===first })

            // Recreate the activity while both sheets are still in openSheets.
            controller.recreate()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            val second=controller.get()
            assertNotSame(first,second)
            assertEquals(
                "Old Activity must not remain in openSheets after recreate",
                0,
                ReferenceUi.openSheets.count { activityOf(it.context)===first },
            )
            assertEquals(
                "Settings sheet must be restored on the recreated Activity",
                1,
                ReferenceUi.openSheets.count { activityOf(it.context)===second },
            )
        }
        assertEquals("All sheets must be dropped after Activity destroy",0,ReferenceUi.openSheets.count { sheet -> others.none { it===sheet } })
        assertNull("lastMenu must be null after Activity destroy",ReferenceUi.lastMenu)
    }

    @Test fun trimMemoryClearsPhotoCacheWhenUiHidden() {
        val raw=ByteArrayOutputStream().also { out ->
            Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG,100,out)
        }.toByteArray()
        val name=PhotoStorage.importBytes(context,raw,png=true)
        val cached=PhotoStorage.bitmap(context,name)
        assertNotNull(cached)
        assertSame(cached,PhotoStorage.bitmap(context,name))

        val app=context as App
        @Suppress("DEPRECATION")
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertSame("Levels below UI_HIDDEN must keep cache",cached,PhotoStorage.bitmap(context,name))

        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        val reloaded=PhotoStorage.bitmap(context,name)
        assertNotNull(reloaded)
        assertNotSame("UI_HIDDEN must evict PhotoStorage cache",cached,reloaded)
    }

    /** BUG-63: Find X5 Pro, home screen at 480 dpi while the phone runs at 640. */
    @Test fun launcherWithItsOwnDensityGivesRealSizes() {
        assertEquals(.75f,WidgetEngine.launcherScale(true,480,640),.001f)
        assertEquals(1f,WidgetEngine.launcherScale(true,480,480),.001f)
        assertEquals(1f,WidgetEngine.launcherScale(false,480,640),.001f)
        // A 200 dp slot is 267 of its dp, laid out at the density of the phone: the last pixel of the widget is 200 times this.
        // BUG-113: one row is reported in real dp, from two rows on in the dp of the factory density. The same answer for the reported and the real height.
        for(h in listOf(73.25f,54.9f)) assertEquals(1f,WidgetEngine.slotScale(h,.75f),0f)
        for(h in listOf(147.75f,178.75f,295f)) { assertEquals(.75f,WidgetEngine.slotScale(h,.75f),0f);assertEquals(.75f,WidgetEngine.slotScale(h*.75f,.75f),0f) }
        assertEquals(1f,WidgetEngine.slotScale(73.25f,1f),0f);assertEquals(1.2f,WidgetEngine.slotScale(73.25f,1.2f),0f)
        for((cols,w) in listOf(2 to 120f,3 to 188f,4 to 256f,5 to 324f)) assertEquals("$w × 73",cols to 1,WidgetEngine.cells(w,73.25f,colorOs=true))
        assertEquals(200f/.75f*4f,200f*WidgetEngine.hostDensity(4f,.75f),.01f);assertEquals(4f,WidgetEngine.hostDensity(4f,1f),0f)
        assertEquals(3 to 2,WidgetEngine.cells(264f*.75f,178.7f*.75f,colorOs=true))
    }
}
