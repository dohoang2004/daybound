package vn.ngayden.countdown

import android.graphics.Typeface
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.NumberPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class CalendarMonthPickerTest {
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()

    private fun measureHeight(view:View,width:Int):Int {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED)
        )
        return view.measuredHeight
    }

    @Test fun timeWheelsRollOver() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val dialog=ReferenceUi.time(controller.get(),tr("Giờ báo"),java.time.LocalTime.of(7,59)) {}
            try {
                val wheels=views(dialog.window!!.decorView as ViewGroup).filterIsInstance<NumberPicker>()
                assertEquals(listOf(7,59),wheels.map { it.value })
                assertTrue(wheels.all { it.wrapSelectorWheel })
            } finally { dialog.dismiss() }
        }
    }

    @Test fun floatingPickerKeepsFixedHeightAcrossFiveAndSixRowMonthsAndWheels() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val width=minOf(ReferenceUi.dp(activity,360f),activity.resources.displayMetrics.widthPixels-ReferenceUi.dp(activity,32f))
            // 02/2026 has 5 week rows, 08/2026 has 6 week rows, 02/2027 has 4 week rows.
            val feb=LocalDate.of(2026,2,15)
            val dialog=CalendarMonthPicker.show(activity,tr("Ngày sự kiện"),feb,setOf(feb),multiple=false) {}
            try {
                val body=dialog.window!!.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                val febHeight=measureHeight(body,width)
                assertTrue("Expected positive picker height",febHeight>0)

                val heading=views(body).filterIsInstance<Button>().first { it.contentDescription==tr("Chọn tháng và năm") }
                assertEquals(1,heading.maxLines)

                // Switching between grid and wheels on a 5-row month keeps height identical.
                heading.performClick()
                assertEquals(2,views(body).filterIsInstance<NumberPicker>().size)
                assertEquals("Height changed when opening wheels on 02/2026",febHeight,measureHeight(body,width))
                heading.performClick()
                assertEquals("Height changed when closing wheels on 02/2026",febHeight,measureHeight(body,width))

                val next=views(body).first { it.contentDescription==tr("Tháng sau") }
                var augHeight=0
                // Step across 12 consecutive months (03/2026 .. 02/2027), covering 6-row 08/2026 and 4-row 02/2027.
                for(step in 1..12) {
                    next.performClick()
                    val h=measureHeight(body,width)
                    if(step==6) {
                        augHeight=h
                        heading.performClick()
                        assertEquals("Height changed when opening wheels on 08/2026",febHeight,measureHeight(body,width))
                        heading.performClick()
                        assertEquals("Height changed when closing wheels on 08/2026",febHeight,measureHeight(body,width))
                    }
                    assertEquals("Height changed at step $step (${heading.text})",febHeight,h)
                }
                assertEquals(febHeight,augHeight)
            } finally {
                dialog.dismiss()
            }
        }
    }

    @Test fun multiDateSheetCardKeepsFixedHeightAcrossMonthsAndWheels() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val width=activity.resources.displayMetrics.widthPixels-ReferenceUi.dp(activity,32f)
            val feb=LocalDate.of(2026,2,15)
            val dialog=CalendarMonthPicker.show(activity,tr("Các mốc ngày bổ sung"),feb,setOf(feb),multiple=true) {}
            try {
                val body=dialog.window!!.decorView.findViewWithTag<ViewGroup>(ReferenceUi.SHEET_BODY)
                val calendarCard=body.getChildAt(0)
                val febHeight=measureHeight(calendarCard,width)

                val next=views(calendarCard).first { it.contentDescription==tr("Tháng sau") }
                repeat(6) { next.performClick() } // 08/2026 (6 rows)
                assertEquals(febHeight,measureHeight(calendarCard,width))

                val heading=views(calendarCard).first { it.contentDescription==tr("Chọn tháng và năm") }
                heading.performClick()
                assertEquals(febHeight,measureHeight(calendarCard,width))
                heading.performClick()
                assertEquals(febHeight,measureHeight(calendarCard,width))
            } finally {
                dialog.dismiss()
            }
        }
    }

    private fun pressBack(dialog:android.app.Dialog):Boolean {
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK))
        return dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK))
    }
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350)) }

    @Test fun wheelDoneButtonAndBackCloseWheelsKeepingSelectedMonth() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val feb=LocalDate.of(2026,2,15)
            val dialog=CalendarMonthPicker.show(activity,tr("Ngày sự kiện"),feb,setOf(feb),multiple=false) {}
            try {
                shadowOf(Looper.getMainLooper()).idle()
                val body=dialog.window!!.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                val heading=views(body).filterIsInstance<Button>().first { it.contentDescription==tr("Chọn tháng và năm") }
                val done=views(body).filterIsInstance<Button>().first { it.text.toString()==tr("Xong") }
                val previous=views(body).first { it.contentDescription==tr("Tháng trước") }
                val next=views(body).first { it.contentDescription==tr("Tháng sau") }

                assertEquals(View.GONE,done.visibility)
                assertTrue(heading.text.toString().contains("›"))

                heading.performClick()
                assertEquals(View.VISIBLE,done.visibility)
                assertEquals(ReferenceUi.ACCENT,done.currentTextColor)
                assertEquals(Typeface.BOLD,done.typeface.style)
                assertEquals(ReferenceUi.dp(activity,48f),done.layoutParams.height)
                assertEquals(View.GONE,previous.visibility)
                assertEquals(View.GONE,next.visibility)
                assertFalse("Heading should hide chevron while wheels are open: ${heading.text}",heading.text.toString().contains("⌄"))

                val pickers=views(body).filterIsInstance<NumberPicker>()
                pickers[0].value=7;pickers[1].value=2036
                done.performClick()

                assertTrue("Dialog should remain open after pressing Done on wheels",dialog.isShowing)
                assertEquals(View.GONE,done.visibility)
                assertEquals(View.VISIBLE,previous.visibility)
                assertEquals(View.VISIBLE,next.visibility)
                assertTrue(views(body).none { it is NumberPicker && it.isShown })
                assertTrue("Expected heading for July 2036, got ${heading.text}",heading.text.toString().startsWith(tr("Tháng %s, %s",7,2036)))
                assertTrue(body.findViewWithTag<View>("calendar_2036-07-15").isShown)

                heading.performClick()
                val reopened=views(body).filterIsInstance<NumberPicker>()
                assertEquals(7,reopened[0].value)
                assertEquals(2036,reopened[1].value)
                reopened[0].value=11;reopened[1].value=2030
                assertTrue("Back key while wheels open should be intercepted",pressBack(dialog))

                assertTrue("Back while wheels open should return to day grid instead of dismissing",dialog.isShowing)
                assertEquals(View.GONE,done.visibility)
                assertTrue(views(body).none { it is NumberPicker && it.isShown })
                assertTrue("Expected heading for Nov 2030, got ${heading.text}",heading.text.toString().startsWith(tr("Tháng %s, %s",11,2030)))
                assertTrue(body.findViewWithTag<View>("calendar_2030-11-15").isShown)

                pressBack(dialog)
                assertFalse("Back while day grid is visible should dismiss dialog",dialog.isShowing)
            } finally {
                if(dialog.isShowing) dialog.dismiss()
            }
        }
    }

    @Test fun multiDateSheetWheelDoneAndBackKeepSelectedMonth() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val feb=LocalDate.of(2026,2,15)
            val dialog=CalendarMonthPicker.show(activity,tr("Các mốc ngày bổ sung"),feb,setOf(feb),multiple=true) {}
            try {
                shadowOf(Looper.getMainLooper()).idle()
                val body=dialog.window!!.decorView.findViewWithTag<ViewGroup>(ReferenceUi.SHEET_BODY)
                val calendarCard=body.getChildAt(0)
                val heading=views(calendarCard).filterIsInstance<Button>().first { it.contentDescription==tr("Chọn tháng và năm") }
                val done=views(calendarCard).filterIsInstance<Button>().first { it.text.toString()==tr("Xong") }

                heading.performClick()
                assertEquals(View.VISIBLE,done.visibility)
                assertFalse(heading.text.toString().contains("⌄"))

                val pickers=views(calendarCard).filterIsInstance<NumberPicker>()
                pickers[0].value=9;pickers[1].value=2029
                done.performClick()

                assertTrue(dialog.isShowing)
                assertEquals(View.GONE,done.visibility)
                assertTrue(heading.text.toString().startsWith(tr("Tháng %s, %s",9,2029)))

                heading.performClick()
                val reopened=views(calendarCard).filterIsInstance<NumberPicker>()
                reopened[0].value=4;reopened[1].value=2031
                assertTrue("Back in multi-date sheet while wheels open should be intercepted",pressBack(dialog))

                assertTrue("Back in multi-date sheet while wheels open should return to day grid",dialog.isShowing)
                assertTrue(views(calendarCard).none { it is NumberPicker && it.isShown })
                assertTrue(heading.text.toString().startsWith(tr("Tháng %s, %s",4,2031)))

                pressBack(dialog)
                settle()
                assertFalse("Back in multi-date sheet while day grid visible should dismiss sheet",dialog.isShowing)
            } finally {
                if(dialog.isShowing) dialog.dismiss()
            }
        }
    }

    @Config(sdk=[32])
    @Test fun backKeyDismissesDialogAndSheetOnlyWhenDayGridIsVisible() {
        Robolectric.buildActivity(EventEditorActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val feb=LocalDate.of(2026,2,15)

            val single=CalendarMonthPicker.show(activity,tr("Ngày sự kiện"),feb,setOf(feb),multiple=false) {}
            try {
                shadowOf(Looper.getMainLooper()).idle()
                val body=single.window!!.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                val heading=views(body).filterIsInstance<Button>().first { it.contentDescription==tr("Chọn tháng và năm") }
                heading.performClick()
                val pickers=views(body).filterIsInstance<NumberPicker>()
                pickers[0].value=8;pickers[1].value=2032
                pressBack(single)
                assertTrue("Back while wheels open must keep dialog open",single.isShowing)
                assertTrue(heading.text.toString().startsWith(tr("Tháng %s, %s",8,2032)))
                pressBack(single)
                assertFalse("Back while day grid visible must dismiss dialog",single.isShowing)
            } finally {
                if(single.isShowing) single.dismiss()
            }

            val sheet=CalendarMonthPicker.show(activity,tr("Các mốc ngày bổ sung"),feb,setOf(feb),multiple=true) {}
            try {
                shadowOf(Looper.getMainLooper()).idle()
                val card=sheet.window!!.decorView.findViewWithTag<ViewGroup>(ReferenceUi.SHEET_BODY).getChildAt(0)
                val heading=views(card).filterIsInstance<Button>().first { it.contentDescription==tr("Chọn tháng và năm") }
                heading.performClick()
                pressBack(sheet)
                assertTrue("Back while wheels open must keep sheet open",sheet.isShowing)
                pressBack(sheet)
                settle()
                assertFalse("Back while day grid visible must dismiss sheet",sheet.isShowing)
            } finally {
                if(sheet.isShowing) sheet.dismiss()
            }
        }
    }
}
