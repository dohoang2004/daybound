package vn.ngayden.countdown

import android.app.Dialog
import android.app.Notification
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class MomentTimingTest {
    @Test fun paperAndInkProgressMonotonicallyWithoutOverlap() {
        var previous=ArrivalMoment.phase(0,true)
        for(ms in 1L..ArrivalMoment.INTRO_MS) {
            val current=ArrivalMoment.phase(ms,true)
            assertTrue(current.sky>=previous.sky && current.text>=previous.text && current.ink>=previous.ink)
            assertTrue("The sky settles before the postmark lands",current.sky==1f || current.ink==0f)
            previous=current
        }
        assertEquals(ArrivalMoment.phase(0,false),previous)
    }

    @Test fun sameInstantCanBeTomorrowAtTheEvent() {
        val clock=Clock.fixed(Instant.parse("2026-12-20T19:00:00Z"),ZoneOffset.UTC)
        val event=Event(1,"Test",LocalDate.of(2026,12,21))
        assertFalse(ArrivalMoment.due(event,clock))
        assertTrue(ArrivalMoment.due(event.copy(zoneId="Asia/Ho_Chi_Minh"),clock))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class MomentsTest {
    private val app get()=RuntimeEnvironment.getApplication()
    private val event=Event(47,"Sinh nhật mẹ",LocalDate.now())

    @Before fun reset() {
        for(name in listOf("ngayden_v1","arrival_moment")) app.getSharedPreferences(name,0).edit().clear().commit()
        EventStore(app).setLanguage("vi")
        Lang.load(app)
    }

    private fun arrival():Dialog?=ShadowDialog.getLatestDialog()?.takeIf {
        it.isShowing && it.window!!.decorView.findViewWithTag<View>("arrival_moment")!=null
    }

    @Test fun firstLaunchOnlyAndExplicitWidgetReopensToday() {
        EventStore(app).save(event)
        fun launch(intent:Intent,expected:Boolean) {
            val controller=Robolectric.buildActivity(MainActivity::class.java,intent).setup()
            try {
                assertEquals(expected,arrival()!=null)
                arrival()?.dismiss()
            } finally { controller.pause().stop().destroy() }
        }
        launch(Intent(Intent.ACTION_MAIN),true)
        launch(Intent(Intent.ACTION_MAIN),false)
        launch(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("ngayden://widget/3/event/47")).putExtra("event_id",47L),true)
    }

    @Test fun usesEventMidnightIncludingPastTimedRecurrence() {
        val clock=Clock.fixed(Instant.parse("2026-12-20T19:00:00Z"),ZoneOffset.UTC)
        val local=event.copy(date=LocalDate.of(2026,12,21),zoneId="Asia/Ho_Chi_Minh")
        assertTrue(ArrivalMoment.due(local,clock))
        assertFalse(ArrivalMoment.due(local.copy(zoneId="UTC"),clock))
        assertTrue(ArrivalMoment.due(local.copy(date=local.date.minusYears(1),repeat=RepeatUnit.YEARS,time=java.time.LocalTime.of(1,0)),clock))
    }

    @Test fun inkWaitsForTheSkyAndReducedMotionSkipsTheIntro() {
        for(ms in 0L..2950L) assertEquals(0f,ArrivalMoment.phase(ms,true).ink,0f)
        assertTrue(ArrivalMoment.phase(2951,true).ink>0f)
        assertEquals(ArrivalMoment.Phase(1f,1f,1f),ArrivalMoment.phase(ArrivalMoment.INTRO_MS,true))
        assertEquals(ArrivalMoment.phase(ArrivalMoment.INTRO_MS,true),ArrivalMoment.phase(0,false))
    }

    @Test fun bilingualCopyAndLiveTap() {
        assertEquals("Hôm nay là ngày đó",tr("Hôm nay là ngày đó"))
        assertEquals("Sinh nhật mẹ là hôm nay",tr("%s là hôm nay",event.title))
        EventStore(app).setLanguage("en")
        Lang.load(app)
        assertEquals("Today’s the day",tr("Hôm nay là ngày đó"))
        assertEquals("It’s Mom’s birthday today",tr("%s là hôm nay","Mom’s birthday"))
        assertEquals("Still · PNG",tr("Ảnh tĩnh · PNG"))
        val now=Instant.parse("2026-12-20T20:00:00Z")
        val n=ReminderScheduler.buildLiveNotification(app,event.copy(zoneId="UTC"),now.plusSeconds(18000),null,now)
        assertEquals("Tomorrow, 1:00 AM",n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        val intent=shadowOf(n.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name,intent.component!!.className)
        assertEquals(event.id,intent.getLongExtra("event_id",0))
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun arrivalSceneDrawsEveryTheme() {
        val folder=File("build/test-evidence/arrival").apply { mkdirs() }
        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT,AppTheme.RAIN)) {
            EventStore(app).setAppTheme(theme)
            ReferenceUi.applyTheme(app)
            val scene=ArrivalScene(app).apply { layout(0,0,360,780) }
            val shots=listOf(0L,900L,1800L,ArrivalMoment.INTRO_MS).map { ms ->
                scene.ms=ms
                Bitmap.createBitmap(360,780,Bitmap.Config.ARGB_8888).also { image ->
                    scene.draw(android.graphics.Canvas(image))
                    File(folder,"${theme.name}-$ms.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                }
            }
            assertFalse("$theme must move",shots.first().sameAs(shots.last()))
            assertEquals("$theme ends on the page colour",ReferenceUi.BACKGROUND,shots.last().getPixel(180,700))
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun postersInBothThemes() {
        val folder=File("build/test-evidence/moments-4").apply { mkdirs() }
        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT)) {
            EventStore(app).setAppTheme(theme)
            ReferenceUi.applyTheme(app)
            for((size,dimensions) in EventShare.StampSize.entries.zip(listOf(1080 to 1920,1080 to 1080,1440 to 1080))) {
                val image=EventShare.renderStampPoster(app,event,size.width,size.height)
                assertEquals(dimensions,image.width to image.height)
                File(folder,"${theme.name}-${size.name}.png").outputStream().use {
                    assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it))
                }
                image.recycle()
            }
        }
    }
}
