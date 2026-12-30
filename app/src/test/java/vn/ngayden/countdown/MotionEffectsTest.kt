package vn.ngayden.countdown

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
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
import java.time.Duration

/** Q-258 (s4-4b): unit tests for the six tactile motion effects. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w412dp-h915dp-xxhdpi")
class MotionEffectsTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun settle(ms:Long=500) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }
    /** Runs [block] with Choreographer paused so [stepFrames] advances animations at true 16 ms frame steps. */
    private fun withPacedFrames(block:()->Unit) {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        try { block() } finally { org.robolectric.shadows.ShadowChoreographer.setPaused(false) }
    }
    private fun stepFrames(ms:Long) {
        var left=ms
        while(left>0L) {
            val dt=minOf(16L,left)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(dt))
            left-=dt
        }
    }
    private fun setAnimators(on:Boolean) {
        ValueAnimator::class.java.getMethod("setDurationScale",Float::class.javaPrimitiveType).invoke(null,if(on) 1f else 0f)
    }

    @Before fun setup() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
        DeviceTier.override=false
        setAnimators(true)
        LiquidGlass.update(0) // verify switch motion works even with Liquid Glass OFF
    }

    @After fun tearDown() {
        DeviceTier.override=null
        setAnimators(true)
        LiquidGlass.update(LiquidGlass.DEFAULT_LEVEL)
    }

    @Test fun effect1SwitchKnobSwellsOnPressTracksDragAndSettlesWithGlassOff() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val activity=c.get()
            val host=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }
            var changedTo:Boolean?=null
            val sw=ReferenceUi.lineToggle(host,tr("Theo âm lịch"),false,divider=false) { changedTo=it } as ReferenceUi.MotionSwitch
            activity.setContentView(host)
            host.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.AT_MOST))
            host.layout(0,0,1080,host.measuredHeight)
            settle()

            fun touch(action:Int,x:Float,y:Float=sw.height/2f,t:Long=0L) {
                val e=MotionEvent.obtain(0L,t,action,x,y,0)
                sw.dispatchTouchEvent(e)
                e.recycle()
            }

            // Press down -> knob swells horizontally even with LiquidGlass.level == 0.
            LiquidGlass.update(0)
            assertEquals(0,LiquidGlass.level)
            touch(MotionEvent.ACTION_DOWN,100f,t=10L)
            settle(220)
            assertTrue("Knob must swell on press even with glass off (press=${sw.knob.press})",sw.knob.press>0.9f)
            // Zero-alloc draw succeeds while swollen.
            sw.knob.setBounds(0,0,ReferenceUi.dp(activity,51f),ReferenceUi.dp(activity,31f))
            sw.knob.draw(Canvas(Bitmap.createBitmap(200,120,Bitmap.Config.ARGB_8888)))

            // Drag partway (not past half) and cancel -> snaps back to false, press shrinks to 0.
            touch(MotionEvent.ACTION_MOVE,100f+ReferenceUi.dp(activity,10f),t=30L)
            assertTrue("Knob follows finger during drag",sw.knob.position>0.1f && sw.knob.position<0.6f)
            touch(MotionEvent.ACTION_CANCEL,100f+ReferenceUi.dp(activity,10f),t=40L)
            settle(300)
            assertFalse(sw.isChecked)
            assertEquals(0f,sw.knob.position,0.02f)
            assertEquals(0f,sw.knob.press,0.02f)

            // Drag past midpoint and release -> commits checked=true.
            touch(MotionEvent.ACTION_DOWN,100f,t=50L)
            touch(MotionEvent.ACTION_MOVE,100f+ReferenceUi.dp(activity,24f),t=70L)
            assertTrue("Knob reaches end while dragged",sw.knob.position>0.8f)
            touch(MotionEvent.ACTION_UP,100f+ReferenceUi.dp(activity,24f),t=90L)
            settle(300)
            assertTrue(sw.isChecked)
            assertEquals(true,changedTo)
            assertEquals(1f,sw.knob.position,0.02f)
            assertEquals(0f,sw.knob.press,0.02f)

            // With animations off (or DeviceTier.low), tap snaps immediately to final state.
            setAnimators(false)
            sw.performClick()
            assertFalse(sw.isChecked)
            assertEquals(0f,sw.knob.position,0.001f)
            setAnimators(true);DeviceTier.override=true
            sw.performClick()
            assertTrue(sw.isChecked)
            assertEquals(1f,sw.knob.position,0.001f)
        }
    }

    @Test fun effect2HoldToDeleteRequires900msEvenWithMotionOffRetractsOnEarlyReleaseAndAllowsA11yClick() {
        val store=EventStore(context)
        val ev1=store.save(Event(0,"Giữ để xóa 1",java.time.LocalDate.now().plusDays(5)))
        val ev2=store.save(Event(0,"Giữ để xóa 2",java.time.LocalDate.now().plusDays(6)))
        val ev3=store.save(Event(0,"Giữ để xóa 3",java.time.LocalDate.now().plusDays(7)))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val activity=c.get();settle()
            fun openDelete(ev:Event,onGone:()->Unit={}):Pair<android.app.Dialog,android.widget.Button> {
                EventActions.confirmDelete(activity,store,ev,onGone=onGone);settle(100)
                val dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
                val btn=dialog.window!!.decorView.findViewWithTag<android.widget.Button>("sheet_done")
                val decor=dialog.window!!.decorView
                decor.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,1236,2745)
                return dialog to btn
            }
            fun touch(v:View,action:Int,x:Float=v.width/2f,y:Float=v.height/2f) {
                val e=MotionEvent.obtain(0L,0L,action,x,y,0);v.dispatchTouchEvent(e);e.recycle()
            }

            // 1) Release early (at 400ms < 900ms) -> retracts and does NOT delete.
            val (d1,btn1)=openDelete(ev1)
            val fill1=btn1.background as ReferenceUi.HoldFillDrawable
            touch(btn1,MotionEvent.ACTION_DOWN)
            settle(400)
            assertTrue("Progress fills partway while held (${fill1.progress})",fill1.progress in 0.3f..0.75f)
            assertTrue("Event still exists before 900ms",store.events().any { it.id==ev1.id })
            touch(btn1,MotionEvent.ACTION_UP)
            settle(250)
            assertEquals("Progress retracts to 0 on early release",0f,fill1.progress,0.02f)
            assertTrue("Event not deleted on early release",store.events().any { it.id==ev1.id })
            d1.dismiss();settle()

            // 2) Dismissing mid-hold never deletes.
            val (d1b,btn1b)=openDelete(ev1)
            touch(btn1b,MotionEvent.ACTION_DOWN)
            settle(400)
            d1b.dismiss()
            settle(700)
            assertTrue("Dismissing mid-hold must not delete",store.events().any { it.id==ev1.id })

            // 3) Hold full 900ms EVEN WITH animations off & DeviceTier.low -> deletes!
            setAnimators(false);DeviceTier.override=true
            var gone=false
            val (_,btn2)=openDelete(ev2) { gone=true }
            val fill2=btn2.background as ReferenceUi.HoldFillDrawable
            touch(btn2,MotionEvent.ACTION_DOWN)
            settle(450)
            assertTrue("Still requires full 900ms even with animations off",store.events().any { it.id==ev2.id })
            settle(550)
            assertTrue("Deletes once 900ms hold completes",gone)
            assertFalse(store.events().any { it.id==ev2.id })
            assertEquals(1f,fill2.progress,0.01f)
            setAnimators(true);DeviceTier.override=false

            // 4) Screen reader / keyboard single activation (performClick) still deletes directly.
            val (_,btn3)=openDelete(ev3)
            btn3.performClick();settle()
            assertFalse("Accessibility/keyboard performClick deletes in one step",store.events().any { it.id==ev3.id })

            // 5) Other confirm dialogs keep normal single-tap behavior (not HoldFillDrawable).
            var otherConfirmed=false
            val other=ReferenceUi.confirm(activity,tr("Tự xóa sau hạn?"),"msg",tr("Dùng tự xóa")) { otherConfirmed=true }
            settle(100)
            val otherBtn=other.window!!.decorView.findViewWithTag<android.widget.Button>("sheet_done")
            assertFalse("Other confirm dialogs must not use HoldFillDrawable",otherBtn.background is ReferenceUi.HoldFillDrawable)
            otherBtn.performClick();settle()
            assertTrue(otherConfirmed)
        }
    }

    @Test fun effect3SlidingPillMovesAcrossSegmentsAndSingleTrackWhileMultiTrackStaysDirect() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val activity=c.get()
            val host=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }
            var segChosen=0
            val seg=ReferenceUi.segments(host,listOf("A","B","C"),0,side=0f,bottom=0f) { segChosen=it } as ReferenceUi.SlidingPillLayout
            var singleChosen=0
            val singleTrack=ReferenceUi.track(host,listOf("Một","Hai","Ba"),{ it==singleChosen },single=true) { singleChosen=it } as ReferenceUi.SlidingPillLayout
            val multiOn=mutableSetOf(0)
            val multiTrack=ReferenceUi.track(host,listOf("T2","T3","T4"),{ it in multiOn }) { if(!multiOn.remove(it)) multiOn+=it } as ReferenceUi.SlidingPillLayout

            activity.setContentView(host)
            host.measure(View.MeasureSpec.makeMeasureSpec(900,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.AT_MOST))
            host.layout(0,0,900,host.measuredHeight)
            settle()

            val cell0=seg.findViewWithTag<View>("segment_0")
            val cell2=seg.findViewWithTag<View>("segment_2")
            val cell1=seg.findViewWithTag<View>("segment_1")
            assertEquals(cell0.left.toFloat(),seg.pillLeft,1f)
            assertEquals(cell0.right.toFloat(),seg.pillRight,1f)

            // Tap cell 2 -> pill slides across; interrupt mid-slide by tapping cell 1 -> settles cleanly at cell 1.
            cell2.performClick()
            settle(80)
            assertTrue("Pill is in motion toward cell 2",seg.pillLeft>cell0.left.toFloat())
            cell1.performClick()
            settle(320)
            assertEquals(1,segChosen)
            assertEquals(cell1.left.toFloat(),seg.pillLeft,1f)
            assertEquals(cell1.right.toFloat(),seg.pillRight,1f)
            // Zero-alloc draw succeeds.
            seg.draw(Canvas(Bitmap.createBitmap(900,200,Bitmap.Config.ARGB_8888)))

            // Single-select track slides its pill.
            val t2=singleTrack.findViewWithTag<View>("pick_2")
            t2.performClick();settle(320)
            assertEquals(2,singleChosen)
            assertTrue(singleTrack.pillShown)
            assertEquals(t2.left.toFloat(),singleTrack.pillLeft,1f)

            // Multi-select track does NOT use sliding pill (keeps direct per-cell backgrounds).
            val m1=multiTrack.findViewWithTag<View>("pick_1")
            m1.performClick();settle()
            assertFalse("Multi-select track draws directly on cells without sliding pill",multiTrack.pillShown)
            assertNotNull(m1.background)
            assertTrue(multiOn.containsAll(setOf(0,1)))

            // With animations off, segment pill jumps immediately.
            setAnimators(false)
            cell2.performClick()
            assertEquals(cell2.left.toFloat(),seg.pillLeft,1f)
        }
    }

    @Test fun effect4SearchExpandsFromMagnifierOpensKeyboardAfterExpansionAndCollapsesBack() {
        EventStore(context).save(Event(0,"Biển Vũng Tàu",java.time.LocalDate.now().plusDays(8)))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val activity=c.get()
            val decor=activity.window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1236,2745)
            settle()

            val openBtn=decor.findViewWithTag<View>("home_search_open")
            val closeBtn=decor.findViewWithTag<View>("home_search_close")
            val searchRow=decor.findViewWithTag<View>("home_search_row")
            val field=decor.findViewWithTag<android.widget.EditText>("home_search_input")
            val tabBar=decor.findViewWithTag<View>("tab_bar")

            // Open search -> starts expanding from magnifier; keyboard is NOT focused before animation finishes.
            openBtn.performClick()
            assertEquals(View.VISIBLE,searchRow.visibility)
            assertFalse("Keyboard focus waits until expansion completes",field.hasFocus())
            settle(320)
            assertTrue("Search field receives focus after expansion settles",field.hasFocus())
            assertEquals(1f,searchRow.scaleX,0.01f)
            assertEquals(0f,searchRow.translationY,1f)
            assertEquals(View.GONE,(tabBar.parent as View).visibility)

            // Close search -> shrinks back and restores tab bar + magnifier.
            closeBtn.performClick()
            settle(260)
            assertEquals(View.GONE,searchRow.visibility)
            assertEquals(View.VISIBLE,(tabBar.parent as View).visibility)
            assertEquals(1f,openBtn.alpha,0.01f)
            assertFalse(field.hasFocus())

            // Interrupt mid-open by closing immediately -> stays closed and never grabs focus.
            openBtn.performClick()
            settle(60)
            closeBtn.performClick()
            settle(350)
            assertEquals(View.GONE,searchRow.visibility)
            assertFalse("Interrupted open must not focus keyboard after close",field.hasFocus())

            // With animations off -> opens and closes immediately.
            setAnimators(false)
            openBtn.performClick()
            assertEquals(View.VISIBLE,searchRow.visibility)
            assertEquals(1f,searchRow.scaleX,0.001f)
            assertTrue(field.hasFocus())
            closeBtn.performClick()
            assertEquals(View.GONE,searchRow.visibility)
            assertEquals(1f,openBtn.alpha,0.001f)
        }
    }

    @Test fun effect5EclipseTickDefersReorderUntilRingClosesReversesOnUntickAndFlushesOnPause() {
        val store=EventStore(context)
        val day=java.time.LocalDate.now().plusDays(10)
        val ev=store.save(Event(0,"Chuyến đi",day,checklist=listOf(CheckItem("Đặt phòng"),CheckItem("Gói đồ"))))

        // 1) DayActivity: ring closes like an eclipse and defers list rebuild until ring completes.
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,ev.id)).setup().use { c ->
            settle()
            val root=c.get().window.decorView
            val check0=root.findViewWithTag<TaskCircleView>("day_task_check_0")
            assertEquals(0f,check0.at,0.01f)

            check0.performClick()
            // Before ring finishes closing: store has NOT committed/reordered yet.
            assertFalse("Store commit waits until ring closes",store.events().single { it.id==ev.id }.checklist[0].done)

            // Untick mid-close (before ring settles) -> cancels commit and returns cleanly to 0.
            check0.performClick()
            settle(320)
            assertEquals(0f,check0.at,0.02f)
            assertFalse("Interrupted tick was cancelled cleanly",store.events().single { it.id==ev.id }.checklist[0].done)

            // Tick again and let ring close -> commits once ring finishes.
            check0.performClick()
            settle(320)
            assertTrue("Task committed once ring closed",store.events().single { it.id==ev.id }.checklist[0].done)

            // Untick and pause mid-animation -> onPause flushes pending tick so nothing is lost.
            val checkAfter=root.findViewWithTag<TaskCircleView>("day_task_check_0")
            checkAfter.performClick()
            assertTrue("Untick waits until ring opens before committing",store.events().single { it.id==ev.id }.checklist[0].done)
            c.pause()
            assertFalse("Pending untick flushed on pause",store.events().single { it.id==ev.id }.checklist[0].done)
        }

        // 2) TaskSheet.row: defers onTick until ring closes; snaps immediately when animations off.
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val saved=store.events().single { it.id==ev.id }
            var latest=saved.checklist
            val dialog=TaskSheet.show(c.get(),saved) { latest=it }
            settle()
            val sheet=dialog.window!!.decorView
            val box0=sheet.findViewWithTag<android.widget.CheckBox>("sheet_check_0")
            val tick=box0.compoundDrawablesRelative[0] as ReferenceUi.Tick

            box0.performClick()
            assertFalse("TaskSheet list waits until ring closes",latest.first { it.text=="Đặt phòng" }.done)
            settle(320)
            assertTrue("TaskSheet list updates once ring closes",latest.first { it.text=="Đặt phòng" }.done)
            assertEquals(1f,tick.at,0.02f)
            // Zero-alloc draw succeeds.
            tick.setBounds(0,0,ReferenceUi.dp(c.get(),24f),ReferenceUi.dp(c.get(),24f))
            tick.draw(Canvas(Bitmap.createBitmap(100,100,Bitmap.Config.ARGB_8888)))

            // Animations off -> updates synchronously without waiting.
            setAnimators(false)
            box0.performClick()
            assertFalse("With animations off, untick commits immediately",latest.first { it.text=="Đặt phòng" }.done)
            assertEquals(0f,tick.at,0.001f)
            dialog.dismiss()
        }
    }

    @Test fun dayActivityRapidTickAThenBCommitsBothInOneBatch() {
        val store=EventStore(context)
        val day=java.time.LocalDate.now().plusDays(14)
        // Make task A a repeating dated task so StudyPlan.tick appends a future occurrence and exercises index stability.
        val ev=store.save(Event(0,"Ôn thi",day,checklist=listOf(
            StudyPlan.dated("Đọc chương 1",java.time.LocalDate.now().plusDays(1)).copy(every=RepeatUnit.DAYS),
            StudyPlan.dated("Làm đề mẫu",java.time.LocalDate.now().plusDays(2))
        )))
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,ev.id)).setup().use { c ->
            settle()
            withPacedFrames {
                val root=c.get().window.decorView
                val checkA=root.findViewWithTag<TaskCircleView>("day_task_check_0")
                val checkB=root.findViewWithTag<TaskCircleView>("day_task_check_1")
                val beforeChanges=App.changes

                checkA.performClick()
                stepFrames(80) // before A's 240ms ring finishes
                assertTrue("Ring A is mid-close (${checkA.at})",checkA.at in 0.05f..0.95f)
                checkB.performClick()
                // Neither has committed while rings are still closing.
                assertEquals(beforeChanges,App.changes)
                val mid=store.events().single { it.id==ev.id }.checklist
                assertFalse(mid[0].done)
                assertFalse(mid[1].done)

                // Wait until both rings close -> committed in ONE batch.
                stepFrames(320)
                assertEquals("Committed in a single batch save",beforeChanges+1,App.changes)
                val saved=store.events().single { it.id==ev.id }.checklist
                assertTrue("Task A saved",saved.any { StudyPlan.stripPrefix(it.text)=="Đọc chương 1" && it.done })
                assertTrue("Task B saved",saved.any { StudyPlan.stripPrefix(it.text)=="Làm đề mẫu" && it.done })
            }
        }
    }

    @Test fun dayActivityTickABThenUntickASavesOnlyB() {
        val store=EventStore(context)
        val day=java.time.LocalDate.now().plusDays(10)
        val ev=store.save(Event(0,"Chuẩn bị",day,checklist=listOf(CheckItem("Việc A"),CheckItem("Việc B"))))
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,ev.id)).setup().use { c ->
            settle()
            withPacedFrames {
                val root=c.get().window.decorView
                val checkA=root.findViewWithTag<TaskCircleView>("day_task_check_0")
                val checkB=root.findViewWithTag<TaskCircleView>("day_task_check_1")

                checkA.performClick()
                stepFrames(64)
                checkB.performClick()
                stepFrames(64)
                checkA.performClick() // untick A before rings settle
                stepFrames(360)

                val saved=store.events().single { it.id==ev.id }.checklist
                assertFalse("Task A stays unchecked",saved.single { it.text=="Việc A" }.done)
                assertTrue("Task B is saved",saved.single { it.text=="Việc B" }.done)
            }
        }
    }

    @Test fun dayActivityTickABThenExitImmediatelySavesBoth() {
        val store=EventStore(context)
        val day=java.time.LocalDate.now().plusDays(10)
        val ev=store.save(Event(0,"Thoát nhanh",day,checklist=listOf(CheckItem("Việc A"),CheckItem("Việc B"))))
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,ev.id)).setup().use { c ->
            settle()
            withPacedFrames {
                val root=c.get().window.decorView
                root.findViewWithTag<View>("day_task_check_0").performClick()
                stepFrames(48)
                root.findViewWithTag<View>("day_task_check_1").performClick()
                root.findViewWithTag<View>("day_back").performClick()

                assertTrue(c.get().isFinishing)
                val saved=store.events().single { it.id==ev.id }.checklist
                assertTrue("Task A flushed on exit",saved.single { it.text=="Việc A" }.done)
                assertTrue("Task B flushed on exit",saved.single { it.text=="Việc B" }.done)
            }
        }
    }

    @Test fun dayActivityTickThreeTasksThenRotateSavesAllThree() {
        val store=EventStore(context)
        val day=java.time.LocalDate.now().plusDays(10)
        val ev=store.save(Event(0,"Xoay máy",day,checklist=listOf(CheckItem("Việc 1"),CheckItem("Việc 2"),CheckItem("Việc 3"))))
        val intent=DayActivity.intent(context,ev.id)
        val first=Robolectric.buildActivity(DayActivity::class.java,intent).setup()
        settle()
        val savedState=android.os.Bundle()
        withPacedFrames {
            val root=first.get().window.decorView
            root.findViewWithTag<View>("day_task_check_0").performClick()
            stepFrames(48)
            root.findViewWithTag<View>("day_task_check_1").performClick()
            stepFrames(48)
            root.findViewWithTag<View>("day_task_check_2").performClick()
            first.saveInstanceState(savedState).pause().stop().destroy()
        }

        val afterRotate=store.events().single { it.id==ev.id }.checklist
        assertTrue("All 3 tasks saved before recreation",afterRotate.all { it.done })

        Robolectric.buildActivity(DayActivity::class.java,intent).create(savedState).start().resume().use { recreated ->
            settle()
            val rRoot=recreated.get().window.decorView
            assertEquals(1f,rRoot.findViewWithTag<TaskCircleView>("day_task_check_0").at,0.01f)
            assertEquals(1f,rRoot.findViewWithTag<TaskCircleView>("day_task_check_1").at,0.01f)
            assertEquals(1f,rRoot.findViewWithTag<TaskCircleView>("day_task_check_2").at,0.01f)
        }
    }

    @Test fun effect6ThumbExpandsToDaySceneShrinksOnBackSkipsForWidgetAndCleansUpOnRotation() {
        val store=EventStore(context)
        val first=store.save(Event(0,"Tết Nguyên Đán",java.time.LocalDate.now().plusDays(10)))
        val second=store.save(Event(0,"Đi biển Đà Nẵng",java.time.LocalDate.now().plusDays(25),checklist=listOf(CheckItem("Đặt vé"))))

        // 1) Home row click passes 52dp thumb rect + cached key to DayActivity.
        var launchFromHome:android.content.Intent?=null
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val decor=c.get().window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1236,2745)
            settle()
            val thumb=decor.findViewWithTag<SceneThumbView>("home_row_thumb_${second.id}")
            assertNotNull(thumb)
            assertTrue(thumb.width>0)
            (thumb.parent as View).performClick()
            launchFromHome=shadowOf(c.get()).nextStartedActivity
            assertNotNull(launchFromHome)
            assertEquals(DayActivity::class.java.name,launchFromHome!!.component?.className)
            assertEquals(4,launchFromHome!!.getIntArrayExtra(DayActivity.EXTRA_THUMB_RECT)?.size)
            assertFalse(launchFromHome!!.getStringExtra(DayActivity.EXTRA_THUMB_KEY).isNullOrEmpty())

            // Tasks tab thumbnail also opens DayActivity with thumb rect + key.
            val tabBar=decor.findViewWithTag<android.view.ViewGroup>("tab_bar")
            tabBar.getChildAt(TabBar.TASKS).performClick();settle()
            val tasksPage=decor.findViewWithTag<View>("tab_page_${TabBar.TASKS}")
            tasksPage.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
            tasksPage.layout(0,0,1236,2745)
            val taskThumb=tasksPage.findViewWithTag<SceneThumbView>("tasks_thumb_${second.id}")
            assertNotNull(taskThumb)
            taskThumb.performClick()
            val launchFromTasks=shadowOf(c.get()).nextStartedActivity
            assertEquals(DayActivity::class.java.name,launchFromTasks.component?.className)
            assertEquals(4,launchFromTasks.getIntArrayExtra(DayActivity.EXTRA_THUMB_RECT)?.size)
        }

        // 2) DayActivity expands morph overlay on enter, settles cleanly, skips lazy V7PosterView, and shrinks back on Back.
        Robolectric.buildActivity(DayActivity::class.java,launchFromHome!!).create().start().resume().use { c ->
            val root=c.get().window.decorView
            val overlay=root.findViewWithTag<SceneMorphView>("day_scene_morph")
            assertNotNull("Enter morph overlay present during expansion",overlay)
            assertNull("Scene event skips unused V7PosterView on open",root.findViewWithTag<View>("day_fallback_sky"))
            overlay.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
            overlay.layout(0,0,1236,2745)
            overlay.draw(Canvas(Bitmap.createBitmap(1236,600,Bitmap.Config.ARGB_8888)))
            settle(500)
            assertNull("Enter morph overlay removed after settling",root.findViewWithTag<View>("day_scene_morph"))
            assertEquals(1f,root.findViewWithTag<View>("day_body").alpha,0.01f)

            // Back triggers shrink-back and finishes DayActivity cleanly.
            root.findViewWithTag<View>("day_back").performClick()
            assertNotNull("Exit morph overlay added while shrinking back",root.findViewWithTag<View>("day_scene_morph"))
            assertFalse("Not finished until shrink completes",c.get().isFinishing)
            settle(300)
            assertTrue("Activity finishes once shrink completes",c.get().isFinishing)
            assertNull("No morph overlay left after finish",root.findViewWithTag<View>("day_scene_morph"))
        }

        // 3) Rotation mid-enter leaves ZERO morph overlay behind on recreated Activity.
        val rotating=Robolectric.buildActivity(DayActivity::class.java,launchFromHome!!).create().start().resume()
        assertNotNull(rotating.get().window.decorView.findViewWithTag<View>("day_scene_morph"))
        val savedState=android.os.Bundle()
        rotating.saveInstanceState(savedState).pause().stop().destroy()
        Robolectric.buildActivity(DayActivity::class.java,launchFromHome!!).create(savedState).start().resume().use { recreated ->
            settle()
            assertNull("Recreated DayActivity after rotation must have no morph overlay",recreated.get().window.decorView.findViewWithTag<View>("day_scene_morph"))
            assertEquals(1f,recreated.get().window.decorView.findViewWithTag<View>("day_body").alpha,0.01f)
        }

        // 4) Widget / notification launch (no thumb_rect) enters directly without morph overlay.
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,first.id,widgetId=42)).setup().use { c ->
            assertNull("Widget launch enters straight with no morph overlay",c.get().window.decorView.findViewWithTag<View>("day_scene_morph"))
            c.get().window.decorView.findViewWithTag<View>("day_back").performClick()
            assertTrue("Widget launch exits immediately without shrink",c.get().isFinishing)
        }

        // 5) With animations off / DeviceTier.low -> skips morph cleanly.
        setAnimators(false)
        Robolectric.buildActivity(DayActivity::class.java,launchFromHome!!).setup().use { c ->
            assertNull("Animations off skips morph overlay",c.get().window.decorView.findViewWithTag<View>("day_scene_morph"))
            c.get().window.decorView.findViewWithTag<View>("day_back").performClick()
            assertTrue(c.get().isFinishing)
        }
    }

    @Test fun dayActivityBackgroundOrRedrawMidRingKeepsTheTickAndTheRowStaysUsable() {
        val store=EventStore(context)
        val day=java.time.LocalDate.now().plusDays(10)
        val ev=store.save(Event(0,"Xuống nền",day,checklist=listOf(CheckItem("Việc A"),CheckItem("Việc B"))))
        fun task(name:String)=store.events().single { it.id==ev.id }.checklist.single { it.text==name }
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,ev.id)).setup().use { c ->
            settle()
            withPacedFrames {
                val root=c.get().window.decorView
                fun check(i:Int)=root.findViewWithTag<TaskCircleView>("day_task_check_$i")
                check(0).performClick()
                stepFrames(64)
                c.pause()
                assertTrue("Saved on the way to the background",task("Việc A").done)
                c.resume()
                stepFrames(32)
                assertEquals("The row is redrawn as it is stored",1f,check(0).at,0.01f)
                check(0).performClick()
                stepFrames(360)
                assertFalse("Untick after coming back is not swallowed",task("Việc A").done)

                // The page is redrawn under a circle still closing (midnight, a change from the menu).
                check(1).performClick()
                stepFrames(64)
                DayActivity::class.java.getDeclaredMethod("bindEvent",Event::class.java).apply { isAccessible=true }
                    .invoke(c.get(),store.events().single { it.id==ev.id })
                assertTrue("Saved before the circle was thrown away",task("Việc B").done)
                stepFrames(32)
                check(0).performClick()
                stepFrames(360)
                assertTrue("Later ticks still save by themselves",task("Việc A").done)
            }
        }
    }

    @Test fun tasksTabTickIsSavedWhenTheScreenIsLeftMidRing() {
        val store=EventStore(context)
        store.save(store.inbox().copy(checklist=listOf(CheckItem("Gọi khách"),CheckItem("Gửi báo cáo"))))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val decor=c.get().window.decorView
            settle()
            decor.findViewWithTag<android.view.ViewGroup>("tab_bar").getChildAt(TabBar.TASKS).performClick();settle()
            decor.findViewWithTag<android.widget.CheckBox>("task_0").performClick()
            assertTrue("Still waiting for the circle",store.inbox().checklist.none { it.done })
            c.pause()
            assertEquals("Saved on the way out",1,store.inbox().checklist.count { it.done })
        }
    }

    @Test fun editorKeepsATickWhenTheScreenTurnsMidRing() {
        val store=EventStore(context)
        val day=java.time.LocalDate.now().plusDays(10)
        val ev=store.save(Event(0,"Sửa và xoay",day,checklist=listOf(CheckItem("Đặt vé"))))
        val intent=android.content.Intent(context,EventEditorActivity::class.java).putExtra("event_id",ev.id)
        val state=android.os.Bundle()
        val first=Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup()
        settle()
        first.get().window.decorView.let { it.findViewWithTag<View>("editor_row_tasks") ?: it.findViewWithTag<View>("editor_chip_tasks") }.performClick()
        settle()
        val sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
        sheet.findViewWithTag<android.widget.CheckBox>("sheet_check_0").performClick()
        first.pause().stop().saveInstanceState(state).destroy()
        val draft=org.json.JSONObject(state.getString("draft")!!)
        assertTrue("The draft carried over the turn has the tick",EventCodec.decode(draft).checklist.single().done)
    }

    @Test fun sheetAddingATaskWhileACircleClosesKeepsBoth() {
        val store=EventStore(context)
        val day=java.time.LocalDate.now().plusDays(10)
        // A repeating task: ticking it adds a row of its own.
        val ev=store.save(Event(0,"Thêm giữa chừng",day,checklist=listOf(
            StudyPlan.dated("Đọc bài",java.time.LocalDate.now().plusDays(1)).copy(every=RepeatUnit.DAYS))))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            var latest=ev.checklist
            val dialog=TaskSheet.show(c.get(),ev) { latest=it }
            settle()
            val sheet=dialog.window!!.decorView
            sheet.findViewWithTag<android.widget.CheckBox>("sheet_check_0").performClick()
            sheet.findViewWithTag<android.widget.EditText>("sheet_add").setText("Mua vở")
            sheet.findViewWithTag<View>("sheet_add_button").performClick()
            settle()
            assertTrue("The tick is kept",latest.any { StudyPlan.stripPrefix(it.text)=="Đọc bài" && it.done })
            assertTrue("Its next turn is there",latest.any { StudyPlan.stripPrefix(it.text)=="Đọc bài" && !it.done })
            assertTrue("The new task is there",latest.any { StudyPlan.stripPrefix(it.text)=="Mua vở" })
            dialog.dismiss()
        }
    }

    /** BUG-111: a Day window made opaque, then see-through again on the way back, showed black behind the closing morph. */
    @Test fun dayWindowStaysTranslucentSoHomeIsAlreadyBehindTheClosingMorph() {
        val look=android.view.ContextThemeWrapper(context,R.style.DayTheme).obtainStyledAttributes(intArrayOf(android.R.attr.windowIsTranslucent))
        assertTrue("The theme keeps Home drawn behind",look.getBoolean(0,false));look.recycle()
        val code=java.io.File("src/main/java/vn/ngayden/countdown/DayActivity.kt").readText()
        assertFalse("Nothing turns the window opaque at runtime",code.contains("setTranslucent("))
    }

    /** s4-5 A.1: opening search switches off the hero and clips the scroll cleanly above the search bar, so IME never slices the top event title. */
    @Test fun searchOpeningHidesHeroAndClipsScrollAboveSearchBar() {
        val store=EventStore(context)
        store.save(Event(0,"Thi cuối kỳ",java.time.LocalDate.now().plusDays(1)))
        store.save(Event(0,"Đà Lạt",java.time.LocalDate.now().plusDays(12)))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val activity=c.get()
            val decor=activity.window.decorView
            fun layoutWithHeight(h:Int) {
                decor.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,1236,h)
            }
            layoutWithHeight(2745);settle()
            assertNotNull("Hero shows before search opens",decor.findViewWithTag<View>("home_hero_card"))

            val openBtn=decor.findViewWithTag<View>("home_search_open")
            val closeBtn=decor.findViewWithTag<View>("home_search_close")
            val searchRow=decor.findViewWithTag<View>("home_search_row")
            val scroll=decor.findViewWithTag<View>("home_scroll")

            openBtn.performClick()
            settle(320)
            // Simulate keyboard reducing visible viewport height (~580dp = 1740px at xxhdpi).
            layoutWithHeight(1740)
            assertNull("Hero card is hidden while searching so top title is not sliced behind search bar",decor.findViewWithTag<View>("home_hero_card"))
            val scrollLoc=IntArray(2);val searchLoc=IntArray(2)
            scroll.getLocationInWindow(scrollLoc);searchRow.getLocationInWindow(searchLoc)
            assertTrue("Scroll viewport bottom (${scrollLoc[1]+scroll.height}) sits above search bar top (${searchLoc[1]})",
                scrollLoc[1]+scroll.height<=searchLoc[1])
            // Top event still appears in full in the compact list.
            val rowTitle=decor.findViewWithTag<View>("home_upcoming_list")
            assertNotNull("Compact list displays events while searching",rowTitle)

            // Closing restores hero and full scroll bounds.
            closeBtn.performClick()
            settle(260)
            layoutWithHeight(2745)
            assertNotNull("Hero returns after closing search",decor.findViewWithTag<View>("home_hero_card"))
        }
    }

    /** s4-5 A.2: Light theme pills let the sliding pill finish (up to 240 ms), save immediately, handle rapid taps, survive leaving mid-slide, and switch immediately when motion is off. */
    @Test fun lightSwitchDelaysRecreateForSlidingPillHandlesRapidTapsLeavingAndMotionOff() {
        val store=EventStore(context)
        store.setAppTheme(AppTheme.DAWN)
        // 1) Normal motion: saves immediately, delays recreate until ~240ms so pill slides.
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val activity=c.get()
            val decor=activity.window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1236,2745);settle()
            decor.findViewWithTag<android.view.ViewGroup>("tab_bar").getChildAt(TabBar.SETTINGS).performClick();settle()
            val page=decor.findViewWithTag<View>("tab_page_${TabBar.SETTINGS}")
            page.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
            page.layout(0,0,1236,2745)

            val lightPill=page.findViewWithTag<View>("app_bg_LIGHT")
            val dawnPill=page.findViewWithTag<View>("app_bg_DAWN")
            val sysPill=page.findViewWithTag<View>("app_bg_SYSTEM")
            val pillBox=lightPill.parent as ReferenceUi.SlidingPillLayout
            val beforeLeft=pillBox.pillLeft

            lightPill.performClick()
            assertEquals("Selection saved immediately on tap",AppTheme.LIGHT,store.appTheme())
            assertFalse("Not recreated immediately so pill can slide",activity.isFinishing)
            settle(80)
            assertTrue("Pill is sliding toward LIGHT",pillBox.pillLeft>beforeLeft)
            // Rapid tap back to DAWN cancels pending recreate and saves DAWN immediately.
            dawnPill.performClick()
            assertEquals("Rapid tap takes last choice",AppTheme.DAWN,store.appTheme())
            settle(300)
            assertFalse("Returning to current theme cancels recreate",activity.isFinishing)

            // Rapid tap LIGHT -> SYSTEM: saves SYSTEM, waits for slide, then recreates.
            lightPill.performClick()
            settle(60)
            sysPill.performClick()
            assertEquals(AppTheme.SYSTEM,store.appTheme())
            settle(120)
            assertFalse("Still waiting for last tap's 240 ms slide",activity.isFinishing)
        }

        // 2) Leaving screen mid-slide keeps saved selection without crashing.
        store.setAppTheme(AppTheme.DAWN)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val decor=c.get().window.decorView;settle()
            decor.findViewWithTag<android.view.ViewGroup>("tab_bar").getChildAt(TabBar.SETTINGS).performClick();settle()
            decor.findViewWithTag<View>("tab_page_${TabBar.SETTINGS}").findViewWithTag<View>("app_bg_LIGHT").performClick()
            assertEquals(AppTheme.LIGHT,store.appTheme())
            c.pause().stop()
            settle(300)
            assertEquals("Leaving mid-slide preserves saved theme",AppTheme.LIGHT,store.appTheme())
        }

        // 3) Motion off: switches immediately without waiting 240 ms.
        store.setAppTheme(AppTheme.DAWN)
        setAnimators(false)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
            val activity=c.get()
            val decor=activity.window.decorView;settle()
            decor.findViewWithTag<android.view.ViewGroup>("tab_bar").getChildAt(TabBar.SETTINGS).performClick();settle()
            val lightPill=decor.findViewWithTag<View>("tab_page_${TabBar.SETTINGS}").findViewWithTag<View>("app_bg_LIGHT")
            // Check theme switch ran synchronously in-place without destroying the Activity and still builds Home on tab return.
            lightPill.performClick()
            assertEquals(AppTheme.LIGHT,store.appTheme())
            assertEquals(AppTheme.LIGHT,ReferenceUi.theme)
            assertFalse("In-place light switch keeps Activity alive",activity.isFinishing)
            val pending=MainActivity::class.java.getDeclaredField("pendingThemeRecreate").apply { isAccessible=true }.get(activity)
            assertNull("No delayed runnable when motion is off",pending)
            // Returning to Home builds hidden Home views cleanly.
            activity.window.decorView.findViewWithTag<android.view.ViewGroup>("tab_bar").getChildAt(TabBar.DAYS).performClick()
            settle()
            assertNotNull("Home scroll restored after lazy build",activity.window.decorView.findViewWithTag<View>("home_scroll"))
        }
    }
}
