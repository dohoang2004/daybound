package vn.ngayden.countdown

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.Switch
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

/** Slice 4-3 Part B: detail editor (c2-5) — scene strip, unboxed rows, merged sheets, legacy preservation, EventActions menu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailEditorTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle(ms:Long=400) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
        SceneArt.clearCache()
        ShadowDialog.reset()
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    @After fun cleanup() {
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
        SceneArt.clearCache()
    }

    @Test fun openingFullLegacyEventAndSavingOnlyChangedTitlePreservesEveryOtherField() {
        val store=EventStore(context)
        val full=store.save(Event(
            id=0L,
            title="Sự kiện cũ đủ trường",
            date=LocalDate.of(2027,5,15),
            palette=12,
            notes="Ghi chú cũ",
            time=LocalTime.of(14,30),
            repeat=RepeatUnit.MONTHS,
            interval=2,
            display=DisplayMode.CUSTOM,
            extraDates=listOf(LocalDate.of(2027,6,1)),
            colorStart=Color.rgb(10,40,90),
            colorEnd=Color.rgb(180,60,120),
            colorMid=Color.rgb(90,50,105),
            textColor=Color.YELLOW,
            icon="✈️",
            pattern=5,
            patternColor=Color.CYAN,
            photo="",
            todayMessage="Đi thôi",
            after=AfterPolicy.FIRST_DAY,
            archived=false,
            excludedWeekdays=setOf(6,7),
            excludedDates=setOf(LocalDate.of(2027,5,1)),
            since=2020,
            pinned=true,
            reminders=listOf(86400L,604800L),
            remindAt=LocalTime.of(8,0),
            notify=true,
            startDate=LocalDate.of(2026,12,1),
            zoneId="Asia/Tokyo",
            photoAsBackground=false,
            units=setOf(CountUnit.WEEKS,CountUnit.DAYS),
            showDate=false,
            dateStyle=DateStyle.LONG,
            photoEnabled=false,
            gradientStyle=GradientStyle.RADIAL,
            photoFrame=PhotoFrame.STAMP,
            lunar=true,
            milestones=true,
            skipHolidays=true,
            location="Shibuya, Tokyo",
            checklist=listOf(CheckItem("Đặt vé",true,"Nhớ check-in")),
            liveLastDay=false,
            lasts=3
        ))

        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",full.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val decor=controller.get().window.decorView
            settle()
            (decor.findViewWithTag<EditText>("editor_title_input")).setText("Sự kiện cũ đã đổi tên")
            decor.findViewWithTag<View>("editor_save").performClick()
            settle()
        }

        val reloaded=store.events().single { it.id==full.id }
        assertEquals(full.copy(title="Sự kiện cũ đã đổi tên"),reloaded)
    }

    @Test fun newEventDefaultsLiveLastDayToTrue() {
        assertTrue(EventStore(context).newEvent().liveLastDay)
    }

    @Test fun sceneStripSupportsAutoManualSelectionDebounceAndLazyLoadingWithWidthHeightCacheKey() {
        val kSquare=SceneArt.sceneThumbKey(StampArt.Scene.SEA,day=false,widthPx=104,heightPx=104)
        val kTile=SceneArt.sceneThumbKey(StampArt.Scene.SEA,day=false,widthPx=148,heightPx=196)
        assertNotEquals("Cache key must distinguish square vs portrait tile dimensions",kSquare,kTile)
        assertTrue(kTile.contains("148") && kTile.contains("196"))

        val store=EventStore(context)
        val saved=store.save(Event(0,"Gặp Minh",LocalDate.now().plusDays(12)))
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val decor=controller.get().window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1236,2745)
            settle()

            val strip=decor.findViewWithTag<HorizontalScrollView>("editor_scene_strip")
            assertNotNull(strip)
            val autoTile=decor.findViewWithTag<SceneTileView>("editor_scene_auto")
            val seaTile=decor.findViewWithTag<SceneTileView>("editor_scene_SEA")
            val festivalTile=decor.findViewWithTag<SceneTileView>("editor_scene_FESTIVAL")
            val photoTile=decor.findViewWithTag<SceneTileView>("editor_scene_photo")

            assertTrue(autoTile.isSelected)
            assertFalse(seaTile.isSelected)
            assertNotNull(photoTile)
            assertEquals(tr("Tự chọn theo tên"),autoTile.contentDescription.toString())

            // Offscreen far tile must NOT have started decoding before scrolling near it.
            assertTrue("Visible auto tile should load",autoTile.loadRequested)
            assertFalse("Far offscreen tile must stay lazy until scrolled near",festivalTile.loadRequested)

            // Scrolling near the end triggers loading of far tiles.
            strip.scrollTo(festivalTile.left-100,0)
            settle()
            assertTrue("Scrolling near far tile must trigger decode",festivalTile.loadRequested)

            // Picking a scene updates selection immediately and saves "scene:SEA".
            seaTile.performClick();settle()
            assertTrue(seaTile.isSelected)
            assertFalse(autoTile.isSelected)

            // Switching back to auto and typing "Đi Đà Lạt" updates after 250ms debounce.
            autoTile.performClick();settle()
            assertTrue(autoTile.isSelected)
            decor.findViewWithTag<EditText>("editor_title_input").setText("Đi Đà Lạt")
            settle(350)
            val fallback=decor.findViewWithTag<View>("editor_fallback_sky")
            assertEquals("Auto scene HILLS has bundled art so fallback sky hides",View.GONE,fallback.visibility)

            // Select SEA and save.
            seaTile.performClick();settle()
            decor.findViewWithTag<View>("editor_save").performClick()
            assertEquals("${Event.SCENE_PREFIX}SEA",store.events().single { it.id==saved.id }.photo)
        }
    }

    @Test fun mergedRemindersAndWorkdaysSheetsAndRemovedRowsMatchSpec() {
        val store=EventStore(context)
        val saved=store.save(Event(0,"Chuyến đi Đà Lạt",LocalDate.now().plusDays(12),lasts=4,notify=false,excludedWeekdays=setOf(5)))
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)

        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val decor=controller.get().window.decorView
            settle()

            // Removed old UI pieces must be gone.
            for(removed in listOf("editor_preview_card","editor_look_group","editor_row_color","editor_row_widget_bg","editor_row_pattern","editor_toggle_live","editor_more_group","editor_action_bar")) {
                assertNull("Removed view $removed must not exist",decor.findViewWithTag<View>(removed))
            }

            // Date line displays range.
            val dateText=decor.findViewWithTag<TextView>("editor_row_date").text.toString()
            assertTrue("Expected range date in '$dateText'",dateText.contains("tới"))

            // Reminders row says "Tắt", opens merged sheet with Notify + Milestones.
            val remRow=decor.findViewWithTag<LineRow>("editor_row_reminders")
            assertEquals(tr("Tắt"),remRow.value)
            remRow.performClick();settle()
            val remSheet=ShadowDialog.getLatestDialog().window!!.decorView
            val notifySw=remSheet.findViewWithTag<Switch>("editor_toggle_notify")
            val mileSw=remSheet.findViewWithTag<Switch>("editor_toggle_milestones")
            assertFalse(notifySw.isChecked)
            assertFalse("BUG-100: offsets stay hidden when notify is off",remSheet.findViewWithTag<View>("reminder_picks").isShown)
            notifySw.performClick();settle()
            assertTrue("Offsets appear once notify is turned on",remSheet.findViewWithTag<View>("reminder_picks").isShown)
            views(remSheet).filterIsInstance<TextView>().first { it.text.toString()=="1 ngày" }.performClick()
            mileSw.performClick()
            remSheet.findViewWithTag<View>("sheet_done").performClick();settle()
            assertTrue("Expected '1 ngày, 09:00' in '${remRow.value}'",remRow.value.contains("1 ngày") && remRow.value.contains("09:00"))

            // Skip days sheet has Workdays switch at top and preserves weekday 5.
            val skipRow=decor.findViewWithTag<LineRow>("editor_row_modifiers")
            skipRow.performClick();settle()
            val skipSheet=ShadowDialog.getLatestDialog().window!!.decorView
            val workSw=skipSheet.findViewWithTag<Switch>("editor_toggle_workdays")
            assertFalse(workSw.isChecked)
            workSw.performClick();settle()
            assertTrue(workSw.isChecked)
            skipSheet.findViewWithTag<View>("sheet_done").performClick();settle()

            decor.findViewWithTag<View>("editor_save").performClick()
        }

        val updated=store.events().single { it.id==saved.id }
        assertTrue(updated.notify)
        assertEquals(listOf(86400L),updated.reminders)
        assertTrue(updated.milestones)
        assertTrue(updated.skipHolidays)
        assertEquals(setOf(5,6,7),updated.excludedWeekdays)
    }

    @Test fun dayMoreMenuContainsDuplicateSendToNotesAndConditionalWidgetSettings() {
        val store=EventStore(context)
        val saved=store.save(Event(0,"Đi Đà Lạt",LocalDate.now().plusDays(12)))

        // Without widgetId -> no "Cài đặt widget này", but has Nhân bản + Gửi sang…
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,saved.id)).setup().use { controller ->
            controller.get().window.decorView.findViewWithTag<View>("day_more").performClick();settle()
            val labels=views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<LineRow>().map { it.title }
            assertTrue(tr("Nhân bản") in labels)
            assertTrue(tr("Gửi sang…") in labels)
            assertFalse(tr("Cài đặt widget này") in labels)
            // Tap Duplicate
            views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<LineRow>().first { it.title==tr("Nhân bản") }.performClick();settle()
            assertTrue(store.events().any { it.title=="Đi Đà Lạt (bản sao)" })
        }

        // With widgetId -> includes "Cài đặt widget này" opening WidgetConfigureActivity.
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(context,saved.id,widgetId=42)).setup().use { controller ->
            controller.get().window.decorView.findViewWithTag<View>("day_more").performClick();settle()
            val row=views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<LineRow>().firstOrNull { it.title==tr("Cài đặt widget này") }
            assertNotNull("Expected Cài đặt widget này when opened from widget",row)
            row!!.performClick();settle()
            val next=shadowOf(controller.get()).nextStartedActivity
            assertEquals(WidgetConfigureActivity::class.java.name,next.component?.className)
            assertEquals(42,next.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1))
        }
    }

    @Test fun topFadeScrimAppearsOnlyAfterScrollingPastSceneInNightAndDay() {
        val store=EventStore(context)
        val saved=store.save(Event(0,"Chuyến đi Đà Lạt",LocalDate.now().plusDays(12)))
        val d=context.resources.displayMetrics.density

        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT)) {
            store.setAppTheme(theme)
            ReferenceUi.applyTheme(context)
            // Detail screen
            Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("event_id",saved.id)).setup().use { c ->
                val decor=c.get().window.decorView
                decor.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,1236,2745)
                settle()
                val fade=decor.findViewWithTag<View>("editor_top_fade")
                val scroll=decor.findViewWithTag<android.widget.ScrollView>("editor_scroll")
                assertNotNull("Detail ($theme) must have top fade overlay",fade)
                assertEquals("Fade must stay invisible at scroll top ($theme)",0f,fade.alpha,0.01f)
                assertTrue("Fade height should be around 96dp ($theme)",fade.height>=(96*d-2).toInt())
                scroll.scrollTo(0,(220*d).toInt())
                assertEquals("Fade must be opaque after scrolling past scene ($theme)",1f,fade.alpha,0.01f)
            }
            // Add screen (use compact height so content is scrollable, e.g. short phone or open keyboard)
            Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java)).setup().use { c ->
                val decor=c.get().window.decorView
                decor.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1400,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,1236,1400)
                settle()
                val fade=decor.findViewWithTag<View>("editor_top_fade")
                val scroll=decor.findViewWithTag<android.widget.ScrollView>("editor_scroll")
                assertNotNull("Add ($theme) must have top fade overlay",fade)
                assertEquals("Add fade invisible at top ($theme)",0f,fade.alpha,0.01f)
                scroll.scrollTo(0,(260*d).toInt())
                assertTrue("Add scroll should advance on compact viewport",scroll.scrollY>(200*d).toInt())
                assertEquals("Add fade visible once scrolled past scene ($theme)",1f,fade.alpha,0.01f)
            }
        }
    }

    @Test fun lunarToggleIsAlwaysVisibleInWhenGroupForNewAndSavedEvents() {
        // New event -> Thêm chi tiết -> Theo âm lịch must be visible (not swallowed by sinceRow's Fold).
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java)).setup().use { c ->
            val decor=c.get().window.decorView
            settle()
            decor.findViewWithTag<View>("editor_more_toggle").performClick();settle()
            val detail=c.get().window.decorView
            detail.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
            detail.layout(0,0,1236,2745)
            val lunar=detail.findViewWithTag<Switch>("editor_toggle_lunar")
            assertNotNull("New event detail must have editor_toggle_lunar",lunar)
            assertEquals(View.VISIBLE,lunar.visibility)
            assertTrue("Lunar toggle must be shown (not hidden in Fold)",lunar.isShown)
            assertTrue("Lunar toggle must have positive height",lunar.height>0)
            // Also verify "Khi nào" heading and "Bắt đầu đếm từ" weren't swallowed by Shells.
            assertTrue(views(detail).filterIsInstance<TextView>().any { it.text.toString()==tr("Khi nào") && it.isShown })
            val startRow=detail.findViewWithTag<View>("editor_row_start_date")
            assertTrue("Start date row must remain shown",startRow.isShown)
        }
    }

    @Test fun newFutureEventHidesMilestonesInReminderSheetWhileExploreStillShowsIt() {
        // New event (+14 days default, COUNT_UP default) -> Báo mốc tròn must NOT appear (BUG-28).
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java)).setup().use { c ->
            settle()
            c.get().window.decorView.findViewWithTag<View>("editor_chip_reminders").performClick();settle()
            val sheet=ShadowDialog.getLatestDialog().window!!.decorView
            assertNull("New future event with default COUNT_UP must hide milestones",sheet.findViewWithTag<View>("editor_toggle_milestones"))
            ShadowDialog.getLatestDialog().dismiss()
        }
        // Explore -> Mốc tròn (show_row=editor_toggle_milestones) must STILL show it.
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java).putExtra("show_row","editor_toggle_milestones")).setup().use { c ->
            ShadowDialog.reset();settle(1200)
            val sheet=ShadowDialog.getLatestDialog().window!!.decorView
            val toggle=sheet.findViewWithTag<View>("editor_toggle_milestones")
            assertNotNull("Explore -> Mốc tròn must still show milestones toggle",toggle)
            assertTrue(toggle.isShown)
            ShadowDialog.getLatestDialog().dismiss()
        }
    }

    @Test fun turningOnNotifyInReminderSheetImmediatelyExpandsAndRevealsOffsets() {
        Robolectric.buildActivity(EventEditorActivity::class.java,Intent(context,EventEditorActivity::class.java)).setup().use { c ->
            settle()
            c.get().window.decorView.findViewWithTag<View>("editor_chip_reminders").performClick();settle()
            val dialog=ShadowDialog.getLatestDialog()
            val sheet=dialog.window!!.decorView
            fun layoutSheet() {
                sheet.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY))
                sheet.layout(0,0,1236,2745)
            }
            layoutSheet()
            val panel=sheet.findViewWithTag<View>("bottom_sheet_panel")
            val picks=sheet.findViewWithTag<View>("reminder_picks")
            val times=sheet.findViewWithTag<View>("reminder_times")
            val notifySw=sheet.findViewWithTag<Switch>("editor_toggle_notify")
            val offPanelH=panel.height
            assertFalse(notifySw.isChecked)
            assertFalse("Offsets hidden when notify off",picks.isShown)
            assertEquals("Picks should have 0 height while hidden",0,picks.height)

            notifySw.performClick()
            assertTrue("Toggling notify on must request relayout on sheet panel",panel.isLayoutRequested)
            settle()
            assertTrue("Notify switch is now on",notifySw.isChecked)
            assertTrue("Offsets shown immediately without reopening",picks.isShown)
            assertTrue("Picks must have positive measured height immediately (was ${picks.height})",picks.height>0)
            assertTrue("Alert times must have positive measured height immediately (was ${times.height})",times.height>0)
            assertTrue("Sheet panel must expand to fit offsets (off=$offPanelH, on=${panel.height})",panel.height>offPanelH+100)

            // Toggling off then back on hides and reveals again immediately.
            notifySw.performClick();settle()
            assertFalse(picks.isShown)
            assertEquals(offPanelH,panel.height)
            notifySw.performClick();settle()
            assertTrue(picks.isShown)
            assertTrue(picks.height>0)

            // Picking an offset right away works and saves on Done.
            views(picks).filterIsInstance<TextView>().first { it.text.toString()=="1 ngày" }.performClick();settle()
            sheet.findViewWithTag<View>("sheet_done").performClick();settle()
            val chip=c.get().window.decorView.findViewWithTag<View>("editor_chip_reminders")
            assertTrue(chip.contentDescription.toString().contains("1 ngày"))
        }
    }
}
