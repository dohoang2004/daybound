package vn.ngayden.countdown

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w360dp-h800dp-xhdpi")
class DeviceTierTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()

    @Before fun setup() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        Lang.load(context)
        DeviceTier.override=null
        ReferenceUi.dropShots()
    }

    @After fun cleanup() {
        DeviceTier.override=null
        ReferenceUi.dropShots()
    }

    @Test fun savedGlassPreferenceKeepsBasePanelOpaqueWithoutBlur() {
        DeviceTier.override=true
        EventStore(context).setAppTheme(AppTheme.LIGHT)
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val panel=ReferenceUi.panelBackground(activity,activity.window) as android.graphics.drawable.GradientDrawable
            assertEquals(255,android.graphics.Color.alpha(panel.color!!.defaultColor))
        }
    }

    @Test fun lowEndOverrideSkipsRecreateShotHalvesPixelBudgetAndTightensLimits() {
        DeviceTier.override=true
        assertEquals(WidgetRenderer.MAX_BITMAP_PIXELS/2,WidgetEngine.pixelBudget(1))
        assertEquals((WidgetEngine.MAX_REMOTE_BITMAP_PIXELS/2)/6,WidgetEngine.pixelBudget(6))
        assertEquals(4*1024*1024,PhotoStorage.cacheBudget(256L*1024*1024))
        assertEquals(App.NHA_NEN_LOW_MS,App.releaseDelayMs())

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            controller.pause().stop()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(App.NHA_NEN_LOW_MS-1_000L))
            assertFalse("Must not finish before 15s on low-end",activity.isFinishing)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_000L))
            assertTrue("Must finish after 15s on low-end",activity.isFinishing)
        }

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val decor=activity.window.decorView as FrameLayout
            decor.layout(0,0,720,1600)
            ReferenceUi.recreate(activity)
            assertNull("Low-end mode must not capture homeShot",ReferenceUi.homeShot)
            val beforeImages=views(decor).filterIsInstance<ImageView>().size
            ReferenceUi.arrive(activity)
            assertEquals("arrive() must not add cover ImageView on low-end",beforeImages,views(decor).filterIsInstance<ImageView>().size)

            ReferenceUi.blurBehind(activity.window)
            assertEquals(0,activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test fun normalOverrideKeepsRecreateShotFullPixelBudgetAndDefaultLimits() {
        DeviceTier.override=false
        assertEquals(WidgetRenderer.MAX_BITMAP_PIXELS,WidgetEngine.pixelBudget(1))
        assertEquals(WidgetEngine.MAX_REMOTE_BITMAP_PIXELS/6,WidgetEngine.pixelBudget(6))
        assertEquals(8*1024*1024,PhotoStorage.cacheBudget(256L*1024*1024))
        assertEquals(App.NHA_NEN_MS,App.releaseDelayMs())

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val decor=activity.window.decorView as FrameLayout
            decor.layout(0,0,720,1600)
            ReferenceUi.recreate(activity)
            assertNotNull("Normal mode must keep homeShot",ReferenceUi.homeShot)
            ReferenceUi.arrive(activity)
            val cover=(0 until decor.childCount).map { decor.getChildAt(it) }.filterIsInstance<ImageView>().lastOrNull()
            assertNotNull("Normal mode arrive() must overlay fade-out cover",cover)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test fun detectClassifiesLowRamFromActivityManagerMetrics() {
        val am=context.getSystemService(ActivityManager::class.java)
        val shadow=shadowOf(am)

        shadow.setIsLowRamDevice(false)
        shadow.setMemoryClass(256)
        shadow.setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem=2L*1024*1024*1024 })
        assertTrue("2 GB totalMem must be low-end",DeviceTier.detect(am))

        shadow.setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem=16L*1024*1024*1024 })
        shadow.setMemoryClass(192)
        assertTrue("192 MB memoryClass must be low-end",DeviceTier.detect(am))

        shadow.setMemoryClass(256)
        shadow.setIsLowRamDevice(true)
        assertTrue("isLowRamDevice must be low-end",DeviceTier.detect(am))

        shadow.setIsLowRamDevice(false)
        assertFalse("16 GB + 256 MB heap must not be low-end",DeviceTier.detect(am))
    }
}

internal fun awaitArtwork() {
    val main=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
    main.idle()
    ArtworkQueue.worker.submit {}.get(10,java.util.concurrent.TimeUnit.SECONDS)
    main.idle()
}
