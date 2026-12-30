package vn.ngayden.countdown

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ScrollView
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
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.pow

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayPageTest {
    private val app get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }

    private fun linearChannel(c:Int):Double {
        val v=c/255.0
        return if(v<=0.03928) v/12.92 else ((v+0.055)/1.055).pow(2.4)
    }

    private fun luminance(color:Int):Double =
        0.2126*linearChannel(Color.red(color))+0.7152*linearChannel(Color.green(color))+0.0722*linearChannel(Color.blue(color))

    private fun contrastRatio(fg:Int,bg:Int):Double {
        val l1=luminance(fg);val l2=luminance(bg)
        return (maxOf(l1,l2)+0.05)/(minOf(l1,l2)+0.05)
    }

    @Before fun reset() {
        RuntimeEnvironment.setFontScale(1f)
        app.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("arrival_moment",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(app).setLanguage("vi")
        Lang.load(app)
        SceneArt.clearCache()
        ShadowDialog.reset()
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
    }

    @After fun cleanup() {
        RuntimeEnvironment.setFontScale(1f)
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
        SceneArt.clearCache()
    }

    @Test fun opensFromHomeWidgetAndReminderIntents() {
        val store=EventStore(app)
        store.events().forEach { store.delete(it.id) }
        val event=store.save(Event(0,"Đà Lạt",LocalDate.now().plusDays(12)))

        // 1. From home screen (scene hero tap)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            views(root).first { it.tag=="home_hero_card" }.performClick()
            val started=shadowOf(controller.get()).nextStartedActivity
            assertNotNull(started)
            assertEquals(DayActivity::class.java.name,started.component?.className)
            assertEquals(event.id,started.getLongExtra("event_id",0L))
        }

        // 2. From widget intent (forwards widgetId to DayActivity, then Edit forwards widgetId to EventEditorActivity)
        val widgetIntent=Intent(app,MainActivity::class.java)
            .setData(Uri.parse("ngayden://widget/77/event/${event.id}"))
            .putExtra("event_id",event.id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,77)
        Robolectric.buildActivity(MainActivity::class.java,widgetIntent).setup().use { controller ->
            val started=shadowOf(controller.get()).nextStartedActivity
            assertNotNull(started)
            assertEquals(DayActivity::class.java.name,started.component?.className)
            assertEquals(event.id,started.getLongExtra("event_id",0L))
            assertEquals(77,started.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1))

            Robolectric.buildActivity(DayActivity::class.java,started).setup().use { dayController ->
                dayController.get().window.decorView.findViewWithTag<View>("day_edit").performClick()
                val editIntent=shadowOf(dayController.get()).nextStartedActivity
                assertNotNull(editIntent)
                assertEquals(EventEditorActivity::class.java.name,editIntent.component?.className)
                assertEquals(event.id,editIntent.getLongExtra("event_id",0L))
                assertEquals(77,editIntent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1))
            }
        }

        // 3. From reminder notification intent
        val reminderIntent=Intent(app,MainActivity::class.java)
            .setData(Uri.parse("ngayden://reminder/${event.id}"))
            .putExtra("event_id",event.id)
        Robolectric.buildActivity(MainActivity::class.java,reminderIntent).setup().use { controller ->
            val started=shadowOf(controller.get()).nextStartedActivity
            assertNotNull(started)
            assertEquals(DayActivity::class.java.name,started.component?.className)
            assertEquals(event.id,started.getLongExtra("event_id",0L))
        }
    }

    @Test fun tickingTaskSavesAndUpdatesCount() {
        val store=EventStore(app)
        val target=LocalDate.now().plusDays(12)
        val event=store.save(Event(
            0,"Đà Lạt",target,
            checklist=listOf(
                StudyPlan.dated("Gói đồ",target.minusDays(1)),
                CheckItem("Đặt vé tàu")
            )
        ))

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,event.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            // Undated task ("Đặt vé tàu") appears first on the thread.
            val firstLabel=views(root.findViewWithTag("day_task_label_0")).filterIsInstance<TextView>().first()
            assertEquals("Đặt vé tàu",firstLabel.text.toString())

            root.findViewWithTag<View>("day_task_check_0").performClick()
            settle()

            val reloaded=store.events().first { it.id==event.id }
            assertEquals(1,reloaded.checklist.count { it.done })
            assertTrue(reloaded.checklist.first { StudyPlan.stripPrefix(it.text)=="Đặt vé tàu" }.done)
            val detailTexts=views(root.findViewWithTag("day_task_label_0")).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue("Ticked task should show Đã xong: $detailTexts",detailTexts.contains(tr("Đã xong")))
        }
    }

    @Test fun returningAfterEditShowsUpdatedTitle() {
        val store=EventStore(app)
        val event=store.save(Event(0,"Đà Lạt",LocalDate.now().plusDays(12)))

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,event.id)).setup().use { controller ->
            assertEquals("Đà Lạt",controller.get().window.decorView.findViewWithTag<TextView>("day_title").text.toString())

            controller.pause()
            store.save(event.copy(title="Sa Pa mùa xuân"))
            controller.resume()

            assertEquals("Sa Pa mùa xuân",controller.get().window.decorView.findViewWithTag<TextView>("day_title").text.toString())
        }
    }

    @Test fun emptyChecklistShowsThreadWithoutEmptyMessage() {
        val store=EventStore(app)
        val event=store.save(Event(0,"Đà Lạt",LocalDate.now().plusDays(12),checklist=emptyList()))

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,event.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            assertNotNull(root.findViewWithTag<View>("day_thread"))
            assertNotNull(root.findViewWithTag<View>("day_thread_today"))
            assertNotNull(root.findViewWithTag<View>("day_milestone_disc"))
            assertNull(root.findViewWithTag<View>("day_task_row_0"))
            val allText=views(root).filterIsInstance<TextView>().map { it.text.toString() }
            assertFalse("No empty-state sentence should be shown",allText.any { it.contains(tr("Chưa có việc nào")) })
        }
    }

    @Test fun pastEventShowsPassedNoWaitingThreadAndMiniStamp() {
        val store=EventStore(app)
        val pastDate=LocalDate.now().minusDays(10)
        val waitedEvent=store.save(Event(0,"Tốt nghiệp",pastDate,startDate=pastDate.minusDays(365)))

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,waitedEvent.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            val dateText=root.findViewWithTag<TextView>("day_date").text.toString()
            assertTrue("Past event date must mention đã qua: $dateText",dateText.contains(tr("đã qua")))
            assertNull("Past event must not have waiting thread",root.findViewWithTag<View>("day_thread_today"))
            assertNull("Past event must not have eclipse/sun disc",root.findViewWithTag<View>("day_milestone_disc"))
            assertNotNull("Past event must show mini StampArt stamp",root.findViewWithTag<View>("day_past_stamp"))
            val waitedView=root.findViewWithTag<TextView>("day_past_waited")
            assertNotNull("Past event waited > 0 days must show waited line",waitedView)
            assertEquals("Đã chờ 365 ngày",waitedView.text.toString())
        }

        // Created already in the past (waited == 0): must NOT show the waited line.
        val unwaitedEvent=store.save(Event(0,"Kỷ niệm cũ",pastDate,startDate=LocalDate.now()))
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,unwaitedEvent.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            assertNotNull(root.findViewWithTag<View>("day_past_stamp"))
            assertNull("Past event with 0 waited days must omit waited line",root.findViewWithTag<View>("day_past_waited"))
        }
    }

    @Test fun ongoingMultiDayEventShowsCurrentDayAndEndDate() {
        val store=EventStore(app)
        val start=LocalDate.now().minusDays(1)
        val event=store.save(Event(0,"Đà Lạt",start,lasts=4))

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,event.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            val dateText=root.findViewWithTag<TextView>("day_date").text.toString()
            val numText=root.findViewWithTag<TextView>("day_count_number").text.toString()
            val milestoneText=root.findViewWithTag<TextView>("day_milestone_title").text.toString()
            assertTrue("Should show multi-day progress: $dateText",dateText.contains("Ngày thứ 2"))
            assertEquals("3",numText)
            assertEquals(Countdown.shortDate(start.plusDays(4)),milestoneText)
            assertFalse("Milestone must not repeat Ngày cuối: $milestoneText",milestoneText.contains(tr("Ngày cuối")))
        }

        val lastDayEvent=store.save(Event(0,"Sa Pa",LocalDate.now().minusDays(2),lasts=2))
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,lastDayEvent.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            assertEquals(tr("Ngày cuối"),root.findViewWithTag<TextView>("day_count_number").text.toString())
            val milestoneText=root.findViewWithTag<TextView>("day_milestone_title").text.toString()
            assertEquals(Countdown.shortDate(LocalDate.now()),milestoneText)
            assertFalse("Last-day milestone must not repeat Ngày cuối: $milestoneText",milestoneText.contains(tr("Ngày cuối")))
        }
    }

    @Test fun liveAndLast24hEventTicksWhileResumedAndStopsOnPause() {
        val store=EventStore(app)
        val liveEvent=store.save(Event(0,"Đếm từng giây",LocalDate.now().plusDays(2),time=LocalTime.of(10,0),display=DisplayMode.LIVE))

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,liveEvent.id)).setup().use { controller ->
            val activity=controller.get()
            val numText=activity.window.decorView.findViewWithTag<TextView>("day_count_number").text.toString()
            assertTrue("LIVE event shows colon clock: $numText",numText.contains(':'))
            assertTrue("Ticker should run while resumed",activity.tickScheduled)
            controller.pause()
            assertFalse("Ticker must stop when paused",activity.tickScheduled)
            controller.resume()
            assertTrue("Ticker resumes when visible again",activity.tickScheduled)
        }

        // Verify 24h auto-clock window deterministically at both 23:59 (crossing midnight) and 00:00 using fixed clocks.
        val zone=java.time.ZoneId.of("Asia/Ho_Chi_Minh")
        for(fakeNow in listOf(
            java.time.ZonedDateTime.of(LocalDate.of(2026,12,26),LocalTime.of(23,59),zone),
            java.time.ZonedDateTime.of(LocalDate.of(2026,12,27),LocalTime.of(0,0),zone)
        )) {
            val fixed=java.time.Clock.fixed(fakeNow.toInstant(),zone)
            val target=fakeNow.plusHours(3)
            val last24h=store.save(Event(0,"Họp gấp",target.toLocalDate(),time=target.toLocalTime(),liveLastDay=true,zoneId=zone.id))
            assertTrue("Event 3h ahead at $fakeNow must be in 24h auto-clock window",Countdown.inAutoClockWindow(last24h,fixed))
            Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,last24h.id)).create().start().use { controller ->
                val activity=controller.get()
                activity.clock=fixed
                controller.resume()
                assertTrue("24h clock event at $fakeNow should schedule ticks",activity.tickScheduled)
                controller.pause()
                assertFalse("24h clock event at $fakeNow must stop ticks on pause",activity.tickScheduled)
            }
        }
    }

    @Test fun minuteTickAlignsToStartOfNextMinute() {
        val zone=java.time.ZoneId.of("Asia/Ho_Chi_Minh")
        val day=LocalDate.of(2026,12,26)
        val midMinute=java.time.Clock.fixed(java.time.ZonedDateTime.of(day,LocalTime.of(14,23,17,250_000_000),zone).toInstant(),zone)
        val exactMinute=java.time.Clock.fixed(java.time.ZonedDateTime.of(day,LocalTime.of(14,24,0,0),zone).toInstant(),zone)
        val last24h=Event(1L,"Họp gấp",day,time=LocalTime.of(18,0),liveLastDay=true)
        assertEquals(42_750L,DayActivity.nextTickDelayMs(last24h,midMinute))
        assertEquals(60_000L,DayActivity.nextTickDelayMs(last24h,exactMinute))
        val live=Event(2L,"Đếm giây",day.plusDays(2),display=DisplayMode.LIVE)
        assertEquals(750L,DayActivity.nextTickDelayMs(live,midMinute))
        assertEquals(1_000L,DayActivity.nextTickDelayMs(live,exactMinute))
    }

    @Test fun crossingMidnightRefreshesDateCountAndThreadOnResumeAndWhileOpen() {
        val zone=java.time.ZoneId.of("Asia/Ho_Chi_Minh")
        val day1=LocalDate.of(2026,12,26)
        val day2=LocalDate.of(2026,12,27)
        val beforeMidnight=java.time.Clock.fixed(java.time.ZonedDateTime.of(day1,LocalTime.of(23,59,58),zone).toInstant(),zone)
        val afterMidnight=java.time.Clock.fixed(java.time.ZonedDateTime.of(day2,LocalTime.of(0,0,1),zone).toInstant(),zone)

        val store=EventStore(app)
        val event=store.save(Event(0,"Đà Lạt",day1,startDate=day1.minusDays(10)))

        // 1. Pausing before midnight and resuming after midnight rebuilds date, count, and thread (now past).
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,event.id)).create().start().use { controller ->
            val activity=controller.get()
            activity.clock=beforeMidnight
            controller.resume()
            val root=activity.window.decorView
            assertNotNull("Before midnight today event still has waiting thread",root.findViewWithTag<View>("day_thread_today"))
            assertNull(root.findViewWithTag<View>("day_past_stamp"))

            controller.pause()
            activity.clock=afterMidnight
            controller.resume()

            assertTrue("Date line must show passed after midnight",root.findViewWithTag<TextView>("day_date").text.toString().contains(tr("đã qua")))
            assertNull("Waiting thread must disappear after midnight",root.findViewWithTag<View>("day_thread_today"))
            assertNotNull("Mini stamp must appear after midnight",root.findViewWithTag<View>("day_past_stamp"))
        }

        // 2. Staying open across midnight updates automatically when the midnight callback fires.
        val multiDay=store.save(Event(0,"Chuyến đi",day1,lasts=2))
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,multiDay.id)).create().start().use { controller ->
            val activity=controller.get()
            activity.clock=beforeMidnight
            controller.resume()
            val root=activity.window.decorView
            assertTrue(activity.midnightScheduled)
            assertEquals(tr("Hôm nay"),root.findViewWithTag<TextView>("day_count_number").text.toString())

            activity.clock=afterMidnight
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))

            assertTrue("After midnight while open, date line must update to Ngày thứ 2",root.findViewWithTag<TextView>("day_date").text.toString().contains("Ngày thứ 2"))
            assertEquals("1",root.findViewWithTag<TextView>("day_count_number").text.toString())
        }
    }

    @Test fun deletedEventClosesCleanlyWithoutCrash() {
        val store=EventStore(app)
        val event=store.save(Event(0,"Sự kiện sắp xóa",LocalDate.now().plusDays(5)))

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,event.id)).setup().use { controller ->
            assertFalse(controller.get().isFinishing)
            controller.pause()
            store.delete(event.id)
            controller.resume()
            assertTrue("Activity should close cleanly when event was deleted elsewhere",controller.get().isFinishing)
        }

        // Opening directly with a non-existent id finishes immediately without crashing.
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,999999L)).setup().use { controller ->
            assertTrue(controller.get().isFinishing)
        }
    }

    @Test fun veryLongTitleAndLongNotesScrollAndTouchTargetsAccessible() {
        val store=EventStore(app)
        val longTitle="Chuyến đi khám phá Tây Bắc mùa hoa ban nở rộ cùng cả gia đình và những người bạn thân thiết nhất năm nay"
        val longNotes=(1..35).joinToString("\n") { "Dòng ghi chú số $it: mang áo ấm, máy ảnh, sạc dự phòng và lịch trình chi tiết." }
        val event=store.save(Event(0,longTitle,LocalDate.now().plusDays(15),notes=longNotes,location="Đà Lạt, Lâm Đồng"))

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,event.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            val title=root.findViewWithTag<TextView>("day_title")
            assertEquals(2,title.maxLines)
            val notes=root.findViewWithTag<TextView>("day_notes")
            assertEquals(longNotes,notes.text.toString())
            val scroll=root.findViewWithTag<ScrollView>("day_scroll")
            assertTrue("Long notes must make content taller than viewport so the page scrolls",scroll.getChildAt(0).height>scroll.height)

            // Every interactive button has an accessibility label and >= 48 dp touch target.
            val minPx=ReferenceUi.dp(app,48f)
            val editBtn=root.findViewWithTag<Button>("day_edit")
            assertEquals("Edit button text must use page ink",0xFFF2F0EC.toInt(),editBtn.currentTextColor)
            val buttons=listOf("day_back","day_edit","day_more","day_action_tasks","day_action_notes","day_action_share","day_location")
                .map { tag -> checkNotNull(root.findViewWithTag<View>(tag)) { "Missing $tag" } }
            for(btn in buttons) {
                val label=(btn.contentDescription ?: (btn as? TextView)?.text)?.toString().orEmpty()
                assertTrue("Missing accessibility label on ${btn.tag}",label.isNotBlank())
                assertTrue("Touch height < 48dp on ${btn.tag}: ${btn.height} < $minPx",btn.height>=minPx)
                assertTrue("Touch width < 48dp on ${btn.tag}: ${btn.width} < $minPx",btn.width>=minPx)
            }
        }
    }

    @Test fun bottomPillsAndMoreMenuArchiveAndDeleteClosePage() {
        val store=EventStore(app)
        val first=store.save(Event(0,"Đà Lạt",LocalDate.now().plusDays(12),location="Đà Lạt"))
        val second=store.save(Event(0,"Phú Quốc",LocalDate.now().plusDays(20)))

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,first.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            // Notes pill opens EventEditorActivity focused on editor_notes_input.
            root.findViewWithTag<View>("day_action_notes").performClick()
            val editIntent=shadowOf(controller.get()).nextStartedActivity
            assertNotNull(editIntent)
            assertEquals(EventEditorActivity::class.java.name,editIntent.component?.className)
            assertEquals("editor_notes_input",editIntent.getStringExtra("show_row"))

            // More menu -> Lưu trữ archives the event and closes DayActivity.
            root.findViewWithTag<View>("day_more").performClick()
            settle()
            val menu=checkNotNull(ReferenceUi.lastMenu)
            views(menu.contentView).filterIsInstance<LineRow>().first { it.title==tr("Lưu trữ") }.performClick()
            settle()
            assertTrue(store.events().first { it.id==first.id }.archived)
            assertTrue(controller.get().isFinishing)
        }

        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,second.id)).setup().use { controller ->
            val root=controller.get().window.decorView
            root.findViewWithTag<View>("day_more").performClick()
            settle()
            val menu=checkNotNull(ReferenceUi.lastMenu)
            views(menu.contentView).filterIsInstance<LineRow>().first { it.title==tr("Xóa") }.performClick()
            settle()
            ShadowDialog.getLatestDialog().window!!.decorView.findViewWithTag<Button>("sheet_done").performClick()
            settle()
            assertTrue(store.events().none { it.id==second.id })
            assertTrue(controller.get().isFinishing)
        }
    }

    @Test fun everySceneExceptDayHasBothNightAndDayDrawables() {
        val scenes=StampArt.Scene.entries.filter { it!=StampArt.Scene.DAY }
        assertEquals(16,scenes.size)
        assertEquals(0,SceneArt.drawableOf(StampArt.Scene.DAY,false))
        assertEquals(0,SceneArt.drawableOf(StampArt.Scene.DAY,true))
        for(scene in scenes) {
            val nightId=SceneArt.drawableOf(scene,day=false)
            val dayId=SceneArt.drawableOf(scene,day=true)
            assertTrue("Missing night drawable for $scene",nightId!=0)
            assertTrue("Missing day drawable for $scene",dayId!=0)
            assertNotEquals("Night and day drawables must differ for $scene",nightId,dayId)
            val nightBmp=SceneArt.loadResource(app,nightId,low=false)
            val dayBmp=SceneArt.loadResource(app,dayId,low=false)
            assertNotNull("Failed to decode night bitmap for $scene",nightBmp)
            assertNotNull("Failed to decode day bitmap for $scene",dayBmp)
            assertTrue("Unexpected night bitmap size for $scene",nightBmp!!.width>0 && nightBmp.height>0)
            assertTrue("Unexpected day bitmap size for $scene",dayBmp!!.width>0 && dayBmp.height>0)
        }
    }

    @Test fun heroNumberFitsWithoutClippingAcrossSizesAndFontScales() {
        data class Case(val value:String,val unit:String,val lang:String)
        val cases=listOf(
            Case("1","ngày","vi"),
            Case("14","ngày","vi"),
            Case("165","ngày","vi"),
            Case("1204","ngày","vi"),
            Case("12045","ngày","vi"),
            Case("Ngày cuối","","vi"),
            Case("Hôm nay","","vi"),
            Case("23:59:59","giờ : phút : giây","vi"),
            Case("Last day","","en")
        )
        val store=EventStore(app)
        val event=store.save(Event(0,"Đà Lạt",LocalDate.now().plusDays(12)))
        val bounds=Rect()
        try {
            for(screenDp in listOf(360,411)) {
                for(fontScale in listOf(1.0f,1.3f)) {
                    RuntimeEnvironment.setQualifiers("vi-rVN-w${screenDp}dp-h915dp-mdpi")
                    RuntimeEnvironment.setFontScale(fontScale)
                    for(case in cases) {
                        store.setLanguage(case.lang)
                        Lang.load(app)
                        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,event.id)).setup().use { controller ->
                            val activity=controller.get()
                            val d=activity.resources.displayMetrics.density
                            val screenPx=(screenDp*d).toInt()
                            val screenH=(915*d).toInt()
                            val padSide=(40*d).toInt()
                            val margin20=(20*d).toInt()
                            activity.bindCountText(case.value,case.unit)
                            val decor=activity.window.decorView
                            decor.measure(View.MeasureSpec.makeMeasureSpec(screenPx,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(screenH,View.MeasureSpec.EXACTLY))
                            decor.layout(0,0,screenPx,screenH)

                            val hero=decor.findViewWithTag<View>("day_hero")
                            val num=decor.findViewWithTag<TextView>("day_count_number")
                            val unit=decor.findViewWithTag<TextView>("day_count_unit")
                            val ctx="w=${screenDp}dp scale=$fontScale val='${case.value}'"

                            assertEquals("Hero must sit within 20dp margins ($ctx)",screenPx-margin20*2,hero.width)
                            assertTrue("Number must stay on a single line ($ctx)",num.layout==null || num.layout.lineCount==1)
                            assertTrue("Number width exceeds 44% of screen ($ctx): ${num.width} > ${(screenPx*0.44f).toInt()+2}",num.width<=(screenPx*0.44f).toInt()+2)
                            if(case.unit.isNotEmpty()) {
                                assertEquals("Right edges of number and unit must align ($ctx)",num.right,unit.right)
                            }

                            // 1. Render day_hero into a bitmap 40 dp wider on each side to catch any ink overflowing screen - 20 dp margins.
                            val heroBmp=Bitmap.createBitmap(hero.width+padSide*2,(hero.height+16*d).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                            val hc=Canvas(heroBmp)
                            hc.translate(padSide.toFloat(),8f*d)
                            hero.draw(hc)
                            var outsideInk=0
                            for(y in 0 until heroBmp.height) {
                                for(x in 0 until padSide) if(Color.alpha(heroBmp.getPixel(x,y))>8) outsideInk++
                                for(x in padSide+hero.width until heroBmp.width) if(Color.alpha(heroBmp.getPixel(x,y))>8) outsideInk++
                            }
                            assertEquals("Found $outsideInk ink pixels outside 20dp screen margins ($ctx)",0,outsideInk)

                            // 2. Render numberView alone into a wide bitmap and compare drawn ink span against Paint.getTextBounds.
                            val numBmp=Bitmap.createBitmap(num.width+padSide*2,(num.height+16*d).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                            val nc=Canvas(numBmp)
                            nc.translate(padSide.toFloat(),8f*d)
                            num.draw(nc)
                            var minX=Int.MAX_VALUE;var maxX=-1;var numOverflow=0
                            for(y in 0 until numBmp.height) {
                                for(x in 0 until numBmp.width) {
                                    if(Color.alpha(numBmp.getPixel(x,y))>16) {
                                        if(x<padSide || x>=padSide+num.width) numOverflow++
                                        if(x<minX) minX=x
                                        if(x>maxX) maxX=x
                                    }
                                }
                            }
                            assertEquals("Number overflowed its own bounds ($ctx)",0,numOverflow)
                            assertTrue("No ink drawn for number ($ctx)",maxX>=minX)
                            val drawnSpan=maxX-minX+1
                            num.paint.getTextBounds(case.value,0,case.value.length,bounds)
                            val expectedSpan=bounds.width()
                            val tolerance=maxOf(4,(expectedSpan*0.10).toInt())
                            assertTrue(
                                "Rendered ink width $drawnSpan does not match Paint bounds $expectedSpan ($ctx, numW=${num.width})",
                                kotlin.math.abs(drawnSpan-expectedSpan)<=tolerance
                            )
                        }
                    }
                }
            }
        } finally {
            RuntimeEnvironment.setFontScale(1f)
            RuntimeEnvironment.setQualifiers("vi-rVN-w412dp-h915dp-mdpi")
            store.setLanguage("vi")
            Lang.load(app)
        }
    }

    @Test fun titleDateAndNumberMeet4Point5ContrastAcrossAll16ScenesInNightAndDay() {
        val store=EventStore(app)
        val event=store.save(Event(0,"Đà Lạt",LocalDate.now().plusDays(12)))
        val scenes=StampArt.Scene.entries.filter { it!=StampArt.Scene.DAY }
        val w=412;val h=915
        val canvasBitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(canvasBitmap)

        for(day in listOf(false,true)) {
            store.setAppTheme(if(day) AppTheme.LIGHT else AppTheme.DAWN)
            val boxes=mutableListOf<Triple<String,Rect,Int>>()
            Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,event.id)).setup().use { controller ->
                val root=controller.get().window.decorView
                val scene=root.findViewWithTag<View>("day_scene")
                val sceneLoc=IntArray(2).also { scene.getLocationInWindow(it) }
                for(tag in listOf("day_title","day_date","day_count_number")) {
                    val tv=root.findViewWithTag<TextView>(tag)
                    val loc=IntArray(2).also { tv.getLocationInWindow(it) }
                    val r=Rect(
                        (loc[0]-sceneLoc[0]).coerceIn(0,w-1),
                        (loc[1]-sceneLoc[1]).coerceIn(0,h-1),
                        (loc[0]-sceneLoc[0]+tv.width).coerceIn(1,w),
                        (loc[1]-sceneLoc[1]+tv.height).coerceIn(1,h)
                    )
                    assertTrue("Zero bounds for $tag (day=$day): $r",r.width()>0 && r.height()>0)
                    boxes+=Triple(tag,r,tv.currentTextColor)
                }
            }

            val view=SceneView(app,day,offsetDp=-120f,fadeStartDp=230f,fadeEndDp=470f)
            view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            view.layout(0,0,w,h)

            for(scene in scenes) {
                val bmp=checkNotNull(SceneArt.loadResource(app,SceneArt.drawableOf(scene,day),low=false))
                view.setBitmap(bmp,day)
                canvasBitmap.eraseColor(SceneArt.ground(day))
                view.draw(canvas)

                for((tag,rect,fg) in boxes) {
                    var minContrast=Double.MAX_VALUE
                    val stepX=maxOf(1,rect.width()/12)
                    val stepY=maxOf(1,rect.height()/6)
                    var y=rect.top
                    while(y<rect.bottom) {
                        var x=rect.left
                        while(x<rect.right) {
                            val ratio=contrastRatio(fg,canvasBitmap.getPixel(x,y))
                            if(ratio<minContrast) minContrast=ratio
                            x+=stepX
                        }
                        y+=stepY
                    }
                    assertTrue(
                        "Contrast < 4.5:1 on scene=$scene day=$day field=$tag (min=%.2f, rect=$rect)".format(minContrast),
                        minContrast>=4.5
                    )
                }
            }
        }
    }
}
