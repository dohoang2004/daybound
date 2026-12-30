package vn.ngayden.countdown

import android.content.Context
import android.content.Intent
import android.graphics.Insets
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.NumberPicker
import android.widget.ScrollView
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
import java.time.YearMonth

/** Slice 4-3 Part C: Add screen (c2-4) — inline calendar, quick chips, mode toggle, intents, short screen + 130% font. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddDayScreenTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle(ms:Long=450) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }

    @Before fun reset() {
        RuntimeEnvironment.setFontScale(1f)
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
        RuntimeEnvironment.setFontScale(1f)
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
        SceneArt.clearCache()
    }

    @Test fun addScreenShowsInlineCalendarUpdatesDaysImmediatelyAndSaves() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            settle()

            val title=decor.findViewWithTag<EditText>("editor_title_input")
            assertTrue("Title input should request focus on Add screen",title.isFocused)
            assertEquals(tr("Thêm"),decor.findViewWithTag<Button>("editor_save").text.toString())
            assertNotNull(decor.findViewWithTag<View>("editor_inline_calendar"))
            assertNull("Scene strip belongs in detail mode",decor.findViewWithTag<View>("editor_scene_strip"))

            // Typing "Đi Đà Lạt" switches header scene from fallback sky to HILLS after 250ms debounce.
            title.setText("Đi Đà Lạt")
            settle(350)
            assertEquals(View.GONE,decor.findViewWithTag<View>("editor_fallback_sky").visibility)

            // Stepping to next month & picking the 10th updates date label and days-left immediately.
            val nextMonth=YearMonth.from(LocalDate.now().plusDays(14)).plusMonths(1)
            val target=nextMonth.atDay(10)
            decor.findViewWithTag<View>("calendar_next_month").performClick()
            decor.findViewWithTag<View>("calendar_$target").performClick()
            settle()

            val expectedDays=Countdown.daysUntil(target)
            val daysLeft=decor.findViewWithTag<TextView>("editor_add_days_left").text.toString()
            assertTrue("Expected $expectedDays days left in '$daysLeft'",daysLeft.startsWith("$expectedDays "))

            // Tapping month heading opens inline wheels; Back closes wheels without closing screen.
            decor.findViewWithTag<View>("calendar_month_heading").performClick()
            assertTrue(views(decor).any { it is NumberPicker && it.isShown })
            @Suppress("DEPRECATION") controller.get().onBackPressed()
            assertFalse("Back while wheels open must keep Add screen open",controller.get().isFinishing)
            assertTrue(views(decor).none { it is NumberPicker && it.isShown })

            decor.findViewWithTag<View>("editor_save").performClick()
            val saved=EventStore(context).events().single { it.title=="Đi Đà Lạt" }
            assertEquals(target,saved.date)
            assertTrue("New event defaults liveLastDay=true",saved.liveLastDay)
        }
    }

    @Test fun addChipsUpdateStateAndHolidaysIncludesExamMenu() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val decor=controller.get().window.decorView
            settle()
            decor.findViewWithTag<EditText>("editor_title_input").setText("Ôn thi")

            // 1. Reminder chip -> opens merged sheet -> turns active and displays summary.
            val remChip=decor.findViewWithTag<View>("editor_chip_reminders")
            assertFalse(remChip.isSelected)
            remChip.performClick();settle()
            val remSheet=ShadowDialog.getLatestDialog().window!!.decorView
            remSheet.findViewWithTag<Switch>("editor_toggle_notify").performClick();settle()
            views(remSheet).filterIsInstance<TextView>().first { it.text.toString()=="1 ngày" }.performClick()
            remSheet.findViewWithTag<View>("sheet_done").performClick();settle()
            assertTrue(remChip.isSelected)
            assertTrue(views(remChip).filterIsInstance<TextView>().first().text.toString().contains("1 ngày"))

            // 2. Repeat chip -> selects Hàng tuần -> turns active.
            val repChip=decor.findViewWithTag<View>("editor_chip_repeat")
            repChip.performClick();settle()
            ReferenceUi.lastMenu!!.contentView.findViewWithTag<View>("repeat_opt_WEEKS").performClick();settle()
            assertTrue(repChip.isSelected)

            // 3. Notes chip -> enters note -> turns active.
            val notesChip=decor.findViewWithTag<View>("editor_chip_notes")
            notesChip.performClick();settle()
            val notesSheet=ShadowDialog.getLatestDialog().window!!.decorView
            notesSheet.findViewWithTag<EditText>("notes_sheet_input").setText("Mang bút chì 2B")
            notesSheet.findViewWithTag<View>("sheet_done").performClick();settle()
            assertTrue(notesChip.isSelected)

            // 4. Holidays chip -> opens Chọn nhanh -> exam template shows 3-exam menu.
            decor.findViewWithTag<View>("editor_quick_holidays").performClick();settle()
            val picksSheet=ShadowDialog.getLatestDialog().window!!.decorView
            picksSheet.findViewWithTag<View>("quick_pick_exam").performClick();settle()
            val menuTitles=views(ReferenceUi.lastMenu!!.contentView).filterIsInstance<LineRow>().map { it.title }
            assertTrue("Expected Tốt nghiệp THPT in $menuTitles",menuTitles.any { it.contains("Tốt nghiệp THPT") })
            assertTrue("Expected Vào lớp 10 in $menuTitles",menuTitles.any { it.contains("Vào lớp 10") })
            assertTrue("Expected Kỳ thi khác in $menuTitles",menuTitles.any { it.contains("Kỳ thi khác") })
            ReferenceUi.lastMenu?.dismiss()
        }
    }

    @Test fun addMoreDetailsSwitchesWithinActivityAndBackReturnsToAddKeepingDraft() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            settle()
            activity.window.decorView.findViewWithTag<EditText>("editor_title_input").setText("Đi Phú Quốc")

            // Switch to Detail mode.
            activity.window.decorView.findViewWithTag<View>("editor_more_toggle").performClick();settle()
            val detailDecor=activity.window.decorView
            assertNotNull("Scene strip visible in detail mode",detailDecor.findViewWithTag<View>("editor_scene_strip"))
            assertEquals("Đi Phú Quốc",detailDecor.findViewWithTag<EditText>("editor_title_input").text.toString())
            assertEquals(tr("Xong"),detailDecor.findViewWithTag<Button>("editor_save").text.toString())

            // Pick a manual scene in Detail mode, then tap ‹ -> returns to Add screen keeping everything.
            detailDecor.findViewWithTag<View>("editor_scene_SEA").performClick();settle()
            detailDecor.findViewWithTag<View>("editor_close").performClick();settle()
            assertFalse("‹ from detail during Add must return to Add, not finish",activity.isFinishing)
            assertNotNull("Back on Add screen with inline calendar",activity.window.decorView.findViewWithTag<View>("editor_inline_calendar"))
            assertEquals("Đi Phú Quốc",activity.window.decorView.findViewWithTag<EditText>("editor_title_input").text.toString())

            // Open Detail again, press system Back -> returns to Add screen.
            activity.window.decorView.findViewWithTag<View>("editor_more_toggle").performClick();settle()
            @Suppress("DEPRECATION") activity.onBackPressed();settle()
            assertFalse(activity.isFinishing)
            assertNotNull(activity.window.decorView.findViewWithTag<View>("editor_inline_calendar"))

            // Open Detail again and tap Xong -> saves and finishes with chosen scene.
            activity.window.decorView.findViewWithTag<View>("editor_more_toggle").performClick();settle()
            activity.window.decorView.findViewWithTag<View>("editor_save").performClick();settle()
            assertTrue(activity.isFinishing)
            val saved=EventStore(context).events().single { it.title=="Đi Phú Quốc" }
            assertEquals("${Event.SCENE_PREFIX}SEA",saved.photo)
        }
    }

    @Test fun prefillAndShowRowIntentsRouteToRightModeAndSheet() {
        val prefill=Event(0,"Bay Hà Nội",LocalDate.now().plusDays(9),repeat=RepeatUnit.MONTHS)
        val prefillIntent=Intent(context,EventEditorActivity::class.java)
            .putExtra("prefill_event",EventCodec.encode(prefill).toString())
        Robolectric.buildActivity(EventEditorActivity::class.java,prefillIntent).setup().use { c ->
            settle()
            val decor=c.get().window.decorView
            assertNotNull(decor.findViewWithTag<View>("editor_inline_calendar"))
            assertEquals("Bay Hà Nội",decor.findViewWithTag<EditText>("editor_title_input").text.toString())
            assertTrue(decor.findViewWithTag<View>("editor_chip_repeat").isSelected)
        }

        // show_row for a detail-only item opens Detail mode and its sheet.
        for(tag in listOf("editor_toggle_workdays","editor_toggle_milestones","editor_row_study","editor_notes_input")) {
            ShadowDialog.reset()
            val intent=Intent(context,EventEditorActivity::class.java).putExtra("show_row",tag)
            Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { c ->
                settle(600)
                assertNotNull("$tag should switch to detail mode",c.get().window.decorView.findViewWithTag<View>("editor_scene_strip"))
                val dialog=ShadowDialog.getLatestDialog()
                assertNotNull("$tag should open its sheet",dialog)
                assertTrue("$tag sheet must be showing",dialog.isShowing)
            }
        }
    }

    @Config(sdk=[35],qualifiers="vi-rVN-w360dp-h640dp-xxhdpi")
    @Test fun shortScreenLargeFontWithOpenKeyboardScrollsAndKeepsTitleVisible() {
        RuntimeEnvironment.setFontScale(1.3f)
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val decor=activity.window.decorView
            val root=activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            val insets=WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,84,0,0))
                .setInsets(WindowInsets.Type.ime(),Insets.of(0,0,0,750))
                .setVisible(WindowInsets.Type.ime(),true)
                .build()
            root.dispatchApplyWindowInsets(insets)
            decor.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1080,1920)
            settle()

            val scroll=decor.findViewWithTag<ScrollView>("editor_scroll")
            val title=decor.findViewWithTag<EditText>("editor_title_input")
            assertTrue("Scroll view must be scrollable on 640dp screen",scroll.getChildAt(0).height>scroll.height)
            assertTrue("Title input must have positive height",title.height>0)
            assertTrue("Title input must sit inside viewport above keyboard",title.top<scroll.height || scroll.canScrollVertically(1))
        }
    }
}
