package vn.ngayden.countdown

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class BackgroundReleaseTest {
    private val context get()=RuntimeEnvironment.getApplication()

    @Before fun setup() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        Lang.load(context)
        ReferenceUi.dropShots()
    }

    @After fun cleanup() {
        ReferenceUi.dropShots()
    }

    @Test fun finishesMainActivityAfterBackgroundTimeout() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            controller.pause().stop()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(App.NHA_NEN_MS-1_000L))
            assertFalse("Must not finish before timeout",activity.isFinishing)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_000L))
            assertTrue("MainActivity must finish after 45s in background",activity.isFinishing)
        }
    }

    @Test fun returningBeforeTimeoutCancelsRelease() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            controller.pause().stop()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(App.NHA_NEN_MS-5_000L))
            assertFalse(activity.isFinishing)
            controller.start().resume()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(App.NHA_NEN_MS))
            assertFalse("Returning before timeout must cancel release",activity.isFinishing)
        }
    }

    @Test fun openSheetPreventsBackgroundRelease() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val sheet=ReferenceUi.sheet(activity,"Test") { _,_ -> }
            try {
                shadowOf(Looper.getMainLooper()).idle()
                controller.pause().stop()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(App.NHA_NEN_MS))
                assertFalse("Open sheet must prevent background release",activity.isFinishing)
            } finally {
                ReferenceUi.dropSheets(activity)
            }
            assertFalse(sheet.isShowing)
        }
    }

    @Test fun editorActivityAliveAbovePreventsBackgroundRelease() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { main ->
            Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { editor ->
                main.pause().stop()
                editor.pause().stop()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(App.NHA_NEN_MS))
                assertFalse("MainActivity must stay alive when EventEditorActivity is alive",main.get().isFinishing)
                assertFalse("EventEditorActivity must stay alive in background",editor.get().isFinishing)
            }
        }
    }

    @Test fun photoCacheBudgetAndHalfSizeCapture() {
        assertEquals(8*1024*1024,PhotoStorage.cacheBudget(256L*1024*1024))
        assertEquals(4*1024*1024,PhotoStorage.cacheBudget(64L*1024*1024))

        val view=View(context).apply { layout(0,0,400,800) }
        val shot=ReferenceUi.capture(view)
        assertNotNull(shot)
        assertEquals(200,shot!!.width)
        assertEquals(400,shot.height)
        shot.recycle()

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val decor=activity.window.decorView as FrameLayout
            decor.layout(0,0,400,800)
            ReferenceUi.recreate(activity)
            ReferenceUi.arrive(activity)
            val cover=(0 until decor.childCount).map { decor.getChildAt(it) }.filterIsInstance<ImageView>().lastOrNull()
            assertNotNull("arrive() should overlay fade-out cover",cover)
            assertEquals(ImageView.ScaleType.FIT_XY,cover!!.scaleType)
        }
    }
}
