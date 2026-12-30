package vn.ngayden.countdown

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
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

/** Q-199, Q-200: tasks at an exact time, and tasks that belong to no event. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OwnTasksTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val store get()=EventStore(context)
    private val zone:ZoneId get()=ZoneId.systemDefault()
    private val today=LocalDate.of(2026,12,26)
    private fun fixedClock(day:LocalDate,time:LocalTime)=Clock.fixed(day.atTime(time).atZone(zone).toInstant(),zone)
    private fun own(title:String,day:LocalDate,time:LocalTime?=null,done:Boolean=false)=StudyPlan.dated(title,day,done,time,year=true)
    @Before fun clear() {
        val morning=fixedClock(today,LocalTime.of(10,0))
        TaskSheet.clock=morning
        ReminderScheduler.clock=morning
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE).edit().clear().commit()
        Lang.load(context);Screen.leftByUser=false
        store.save(Event(0,"Đi biển",today.plusDays(12)))
    }
    @After fun restoreClocks() {
        TaskSheet.clock=null
        ReminderScheduler.clock=null
    }
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle()=shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900))
    private fun sheet()=ShadowDialog.getLatestDialog().window!!.decorView

    @Test fun typingATimeIsEnoughAndNoEventIsAsked() {
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_ADD_TASK)).setup().use { controller ->
            settle()
            val field=sheet().findViewWithTag<EditText>("sheet_add")
            fun pill(name:String)=sheet().findViewWithTag<TextView>(name).text.toString()
            fun add(text:String) { field.setText(text);sheet().findViewWithTag<View>("sheet_add_button").performClick();settle() }
            field.requestFocus();assertTrue(sheet().findViewWithTag<View>("sheet_add_when").isShown)
            assertEquals("Hôm nay" to "Đặt giờ",pill("sheet_add_day") to pill("sheet_add_time"))
            field.setText("gửi báo cáo mai 8h30");assertEquals("Ngày mai" to "08:30",pill("sheet_add_day") to pill("sheet_add_time"))
            field.setText("gọi khách 23:59");assertEquals("Hôm nay" to "23:59",pill("sheet_add_day") to pill("sheet_add_time"))
            add("gọi khách 23:59");add("gửi báo cáo mai 8h30");add("dọn bàn")
            assertEquals("Ready for the next one","Hôm nay" to "Đặt giờ",pill("sheet_add_day") to pill("sheet_add_time"))
            assertEquals(listOf(own("gọi khách",today,LocalTime.of(23,59)),own("dọn bàn",today),own("gửi báo cáo",today.plusDays(1),LocalTime.of(8,30))),store.inbox().checklist)
            assertTrue("It is not an event",store.events().none { it.id==Event.INBOX || it.title=="Việc riêng" })
            assertTrue(views(sheet()).filterIsInstance<TextView>().any { it.text.contains("08:30") })
        }
    }

    /** Q-201: a note is there for whoever wants it and never in the way of the next task. */
    @Test fun aNoteIsOptionalAndStaysWithItsTask() {
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_ADD_TASK)).setup().use {
            settle();val field=sheet().findViewWithTag<EditText>("sheet_add");val note=sheet().findViewWithTag<EditText>("sheet_add_note")
            fun enter(on:EditText) { on.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);settle() }
            field.requestFocus();settle();assertTrue(note.isShown)
            field.setText("mua sữa");enter(field)
            field.setText("gọi khách 23:59");note.requestFocus();settle();assertTrue("Moving to the note keeps it there",note.isShown)
            note.setText(" hỏi giá bao 25 kg ");enter(note)
            assertEquals(listOf("gọi khách" to "hỏi giá bao 25 kg","mua sữa" to ""),store.inbox().checklist.map { StudyPlan.stripPrefix(it.text) to it.note })
            assertTrue("Back to the first line, empty",field.hasFocus() && field.text.isEmpty() && note.text.isEmpty())
            assertTrue(views(sheet()).filterIsInstance<TextView>().any { it.text.endsWith("23:59\nhỏi giá bao 25 kg") })
            assertTrue(store.importJson(BackupArchive.export(context))>0);assertEquals("It travels in a backup",2,store.inbox().checklist.size)
        }
        // A calendar knows only names and ticks.
        val event=Event(5,"Đi biển",today.plusDays(9),checklist=listOf(CheckItem("Đặt phòng",note="gần chợ")))
        val row=CalendarSyncCore.toRow(event,today,ZoneId.systemDefault())
        assertEquals("gần chợ",CalendarSyncCore.fromRow(row,event).checklist.single().note)
    }

    /** BUG-80: a real keyboard reports Enter when it goes down and when it comes up. */
    @Test fun enterOnARealKeyboardCountsOnce() {
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_ADD_TASK)).setup().use {
            settle();val field=sheet().findViewWithTag<EditText>("sheet_add")
            field.requestFocus();field.setText("gọi khách 23:59")
            for(action in listOf(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.ACTION_UP)) field.dispatchKeyEvent(android.view.KeyEvent(action,android.view.KeyEvent.KEYCODE_ENTER))
            settle();assertEquals(1,store.inbox().checklist.size);assertTrue("Ready for the next one",field.hasFocus())
        }
    }

    @Test fun theTasksPageShowsThemWithoutTheNameOfAnEvent() {
        store.save(store.inbox().copy(checklist=listOf(own("Gọi khách",today,LocalTime.of(23,59)),own("Trả sách",today.minusDays(2)))))
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_TASKS)).setup().use { controller ->
            settle();val page=openTab(controller.get())
            val rows=views(page).filter { (it.tag as? String)?.matches(Regex("task_\\d+"))==true }.map { (it as TextView).text.toString() }
            assertEquals(listOf("Trả sách","Gọi khách"),rows.map { it.substringBefore('\n') })
            assertTrue(rows[1],rows[1].endsWith("23:59") && "Việc riêng" !in rows[1])
            page.findViewWithTag<View>("task_1").performClick();settle()
            assertEquals(listOf(false,true),store.inbox().checklist.map { it.done })
            assertNotNull("An event without tasks stays within reach",page.findViewWithTag<View>("tasks_other"))
        }
    }

    /** c2-6: my tasks, then the scene of each day with what it needs right under it. */
    @Test fun theTasksPageGoesDayByDay() {
        val pill=own("Uống thuốc",today,done=true).copy(every=RepeatUnit.DAYS)
        store.save(store.inbox().copy(checklist=listOf(pill,own("Uống thuốc",today.plusDays(1)).copy(every=RepeatUnit.DAYS),own("Gọi khách",today),own("Mua vé",today.plusDays(6)),own("Cũ rồi",today.minusDays(3),done=true))))
        val trip=store.save(Event(0,"Đà Lạt",today.plusDays(12),checklist=listOf(StudyPlan.dated("Gói đồ",today.plusDays(11)),CheckItem("Đổi tiền",true))))
        val cake=store.save(Event(0,"Sinh nhật mẹ",today.plusDays(19),checklist=listOf(CheckItem("Đặt bánh"))))
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_TASKS)).setup().use { controller ->
            settle();val page=openTab(controller.get());val all=views(page)
            val order=all.mapNotNull { v -> (v.tag as? String)?.let { tag -> when {
                tag in setOf("tasks_today","tasks_own") || tag.startsWith("tasks_event_") -> tag
                tag.matches(Regex("task_\\d+")) -> (v as TextView).text.toString().substringBefore('\n')
                else -> null } } }
            assertEquals(listOf("tasks_today","Gọi khách","Uống thuốc","tasks_own","Mua vé","tasks_event_${trip.id}","Gói đồ","tasks_event_${cake.id}","Đặt bánh"),order)
            val words=all.filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue("Còn 12 ngày · 1/2 việc" in words);assertTrue("Còn 19 ngày" in words)
            assertTrue(words.none { it in setOf("DANH SÁCH","TRỄ HẠN","TUẦN NÀY","XA HƠN","HÔM NAY") })
            assertFalse("The head already names the day",page.findViewWithTag<TextView>("task_3").text.contains("Đà Lạt"))
            assertEquals("Each head carries its scene",2,all.count { it is SceneThumbView })
            page.findViewWithTag<View>("tasks_event_${trip.id}").performClick();settle()
            assertNotNull("The head opens the list of that day",sheet().findViewWithTag<View>("sheet_add"))
        }
    }

    /** The sample day has no picture: the tabs must still end in the ground the home page stands on, not in black. */
    @Test fun tabsWithoutAPictureShareTheGroundOfHome() {
        store.events().forEach { store.delete(it.id) };val plain=store.save(Event(0,"Ngày đặc biệt",today.plusDays(14)))
        assertFalse(SceneArt.hasPicture(context,plain))
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_TASKS)).setup().use { controller ->
            settle();val page=openTab(controller.get())
            val ground=page.findViewWithTag<View>("tab_ground")
            val drawn=android.graphics.Bitmap.createBitmap(ground.width,ground.height,android.graphics.Bitmap.Config.ARGB_8888).also { ground.draw(android.graphics.Canvas(it)) }
            assertEquals(SceneArt.ground(ReferenceUi.theme==AppTheme.LIGHT),drawn.getPixel(4,ground.height-4))
            assertEquals("The sky above stays visible",0,android.graphics.Color.alpha(drawn.getPixel(4,4)))
        }
    }

    @Test fun anEmptyTasksPageSaysHowToStart() {
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_TASKS)).setup().use { controller ->
            settle();val page=openTab(controller.get())
            assertNotNull(page.findViewWithTag<View>("line_note"));assertNull(page.findViewWithTag<View>("tasks_today"))
        }
    }

    @Test fun aTimedTaskRingsAtItsTimeAndCanBeDoneFromTheReminder() {
        val soon=today.plusDays(1)
        store.save(store.inbox().copy(checklist=listOf(own("Gọi khách",soon,LocalTime.of(7,0)),own("Đã làm",soon,LocalTime.of(6,0),done=true),own("Dọn bàn",soon))))
        val event=store.events()[0].copy(checklist=listOf(StudyPlan.dated("Đặt phòng",soon,time=LocalTime.of(9,30))))
        val from=today.atTime(12,0).atZone(zone).toInstant()
        assertEquals(listOf("Gọi khách" to LocalTime.of(7,0),"Đặt phòng" to LocalTime.of(9,30)),
            ReminderPlanner.nextAll(listOf(event,store.inbox()),from,zone).map { it.text to it.at.atZone(zone).toLocalTime() })
        ReminderScheduler.rescheduleNow(context)
        assertEquals(soon.atTime(7,0).atZone(zone).toInstant().toEpochMilli(),shadowOf(context.getSystemService(AlarmManager::class.java)).nextScheduledAlarm!!.triggerAtMs)
        // With the right to be exact: a clock for the last stretch, and a call in time to set it.
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        try {
            fun alarm()=shadowOf(context.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm()!!
            ReminderScheduler.rescheduleNow(context)
            val at=soon.atTime(7,0).atZone(zone).toInstant().toEpochMilli()
            val fixedNowMs=ReminderScheduler.currentClock().millis()
            if(at-fixedNowMs>ReminderScheduler.CLOCK_LEAD) { assertEquals(at-ReminderScheduler.CLOCK_LEAD,alarm().triggerAtMs);assertNull(alarm().alarmClockInfo) }
            store.setMorningSummary(false)
            val near=today.atTime(10,40)
            store.save(store.inbox().copy(checklist=listOf(own("Gọi khách",near.toLocalDate(),near.toLocalTime()))))
            ReminderScheduler.rescheduleNow(context)
            assertEquals(near.atZone(zone).toInstant().toEpochMilli(),alarm().alarmClockInfo!!.triggerTime)
        } finally { org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false) }
        // Its time has come.
        val now=today.atTime(9,59)
        store.save(store.inbox().copy(checklist=listOf(own("Gọi khách",now.toLocalDate(),now.toLocalTime()))))
        context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE).edit().putLong("checked",ReminderScheduler.currentClock().millis()-600_000).commit()
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        ReminderScheduler.dispatch(context);ReminderScheduler.dispatch(context)
        val shown=shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("Gọi khách",shown.extras.getString(Notification.EXTRA_TITLE))
        TaskWidget.tick(context,shadowOf(shown.actions.first().actionIntent).savedIntent)
        assertTrue(store.inbox().checklist.single().done)
        fun left()=shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.size
        assertEquals("Done, so the reminder goes",0,left())
        // BUG-83: also when it is ticked or deleted in the app.
        val again=now.minusMinutes(1);val task=own("Trả sách",again.toLocalDate(),again.toLocalTime())
        store.save(store.inbox().copy(checklist=listOf(task)))
        context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE).edit().putLong("checked",ReminderScheduler.currentClock().millis()-600_000).commit()
        ReminderScheduler.dispatch(context);assertEquals(1,left())
        ReminderScheduler.rescheduleNow(context);assertEquals("Still open",1,left())
        store.save(store.inbox().copy(checklist=emptyList()));ReminderScheduler.rescheduleNow(context);assertEquals(0,left())
    }

    /** Proves OwnTasks & ReminderScheduler stay deterministic at fake 23:59 and 00:00 across midnight. */
    @Test fun midnight2359And0000ClocksHandleTasksAndRemindersCleanly() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val nm=shadowOf(context.getSystemService(NotificationManager::class.java))
        // 1. Fake 23:59 on 2026-12-26: "23:59" has arrived so QuickAdd rolls to tomorrow, undated stays today, and 23:58 rings cleanly.
        val clock2359=fixedClock(today,LocalTime.of(23,59))
        TaskSheet.clock=clock2359;ReminderScheduler.clock=clock2359
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_ADD_TASK)).setup().use {
            settle()
            val field=sheet().findViewWithTag<EditText>("sheet_add")
            fun pill(name:String)=sheet().findViewWithTag<TextView>(name).text.toString()
            field.requestFocus()
            assertEquals("Hôm nay" to "Đặt giờ",pill("sheet_add_day") to pill("sheet_add_time"))
            field.setText("gọi khách 23:59")
            assertEquals("Ngày mai" to "23:59",pill("sheet_add_day") to pill("sheet_add_time"))
            field.setText("dọn bàn")
            assertEquals("Hôm nay" to "Đặt giờ",pill("sheet_add_day") to pill("sheet_add_time"))
        }
        store.save(store.inbox().copy(checklist=listOf(own("Việc lúc 23:58",today,LocalTime.of(23,58)))))
        context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE).edit().clear().putLong("checked",clock2359.millis()-600_000).commit()
        ReminderScheduler.dispatch(context)
        assertEquals(listOf("Việc lúc 23:58"),nm.allNotifications.map { it.extras.getString(Notification.EXTRA_TITLE) })
        context.getSystemService(NotificationManager::class.java).cancelAll()

        // 2. Fake 00:00 on 2026-12-27: "23:59" belongs to today, "mai 8h30" is tomorrow, and yesterday 23:59 rings cleanly across midnight.
        val nextDay=today.plusDays(1)
        val clock0000=fixedClock(nextDay,LocalTime.of(0,0))
        TaskSheet.clock=clock0000;ReminderScheduler.clock=clock0000
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_ADD_TASK)).setup().use {
            settle()
            val field=sheet().findViewWithTag<EditText>("sheet_add")
            fun pill(name:String)=sheet().findViewWithTag<TextView>(name).text.toString()
            field.requestFocus()
            field.setText("gọi khách 23:59")
            assertEquals("Hôm nay" to "23:59",pill("sheet_add_day") to pill("sheet_add_time"))
            field.setText("gửi báo cáo mai 8h30")
            assertEquals("Ngày mai" to "08:30",pill("sheet_add_day") to pill("sheet_add_time"))
        }
        store.save(store.inbox().copy(checklist=listOf(own("Việc qua nửa đêm",today,LocalTime.of(23,59)))))
        context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE).edit().clear().putLong("checked",clock0000.millis()-600_000).commit()
        ReminderScheduler.dispatch(context)
        assertEquals(listOf("Việc qua nửa đêm"),nm.allNotifications.map { it.extras.getString(Notification.EXTRA_TITLE) })
    }

    /** Changing the device timezone while the app process stays alive must update "today" in TaskSheet and ReminderScheduler. */
    @Test fun timeZoneChangeUpdatesTodayInTaskSheetAndReminderScheduler() {
        val prevTz=java.util.TimeZone.getDefault()
        try {
            val tzEast=java.util.TimeZone.getTimeZone("Pacific/Kiritimati") // UTC+14
            val tzWest=java.util.TimeZone.getTimeZone("Pacific/Pago_Pago")  // UTC-11 (25h apart -> always different calendar date)
            java.util.TimeZone.setDefault(tzEast)
            restoreClocks()
            val eastDay=LocalDate.now(ZoneId.of("Pacific/Kiritimati"))
            val westDay=LocalDate.now(ZoneId.of("Pacific/Pago_Pago"))
            assertNotEquals("Test precondition: UTC+14 and UTC-11 must be on different dates",eastDay,westDay)

            // Now simulate user/device changing timezone while app process stays loaded.
            java.util.TimeZone.setDefault(tzWest)
            Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_ADD_TASK)).setup().use {
                settle()
                val field=sheet().findViewWithTag<EditText>("sheet_add")
                field.requestFocus()
                field.setText("dọn bàn")
                field.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
                settle()
            }
            val saved=store.inbox().checklist.single()
            assertEquals("TaskSheet must use the new default timezone's today",westDay,StudyPlan.due(saved,westDay))
            // Also verify ReminderScheduler's active clock reflects the new timezone rather than a cached ZoneId.
            assertEquals(ZoneId.of("Pacific/Pago_Pago"),ReminderScheduler.currentClock().zone)
        } finally {
            java.util.TimeZone.setDefault(prevTz)
            restoreClocks()
        }
    }

    @Test fun theyTravelInABackupButNotInASharedEvent() {
        val list=listOf(own("Gọi khách",today,LocalTime.of(19,0)),own("Trả sách",today.plusDays(3),done=true))
        store.save(store.inbox().copy(checklist=list))
        val raw=BackupArchive.export(context);assertTrue("tasks" !in org.json.JSONObject(BackupArchive.export(context,store.events(),includeLeave=false)).keys().asSequence().toList())
        store.save(store.inbox().copy(checklist=listOf(list[0])))
        store.importJson(raw)
        assertEquals("What is there already is not doubled",list,store.inbox().checklist)
        // A long list makes room by itself: what was done goes first.
        store.save(store.inbox().copy(checklist=listOf(own("Cũ",today.minusDays(9),done=true))+(1..Event.MAX_CHECKLIST_ITEMS).map { own("Việc $it",today) }))
        assertEquals(Event.MAX_CHECKLIST_ITEMS,store.inbox().checklist.size);assertTrue(store.inbox().checklist.none { it.done })
    }

    @Test fun theWidgetTakesThemAndShowsTheTimeOfToday() {
        val noon=Clock.fixed(today.atTime(12,0).atZone(ZoneId.systemDefault()).toInstant(),ZoneId.systemDefault())
        val inbox=store.inbox().copy(checklist=listOf(own("Gửi hoá đơn",today,LocalTime.of(9,0)),own("Gọi khách hàng ở Đà Nẵng",today,LocalTime.of(19,0)),own("Dọn bàn",today),own("Họp nhóm",today.plusDays(1),LocalTime.of(8,30))))
        val id=shadowOf(AppWidgetManager.getInstance(context)).createWidget(WidgetTasks::class.java,R.layout.widget_overlay)
        store.save(inbox);assertTrue(store.selectedEvents(id,tasks=true).any { it.id==Event.INBOX });assertTrue(store.selectedEvents(id).none { it.id==Event.INBOX })
        val trip=Event(1,"Về quê ăn Tết",today.plusDays(12),checklist=listOf(StudyPlan.dated("Đặt vé tàu",today.plusDays(2),time=LocalTime.of(10,0))))
        val folder=File("build/test-evidence/tasks-widget").apply { mkdirs() }
        val out=Bitmap.createBitmap(1500,1400,Bitmap.Config.ARGB_8888);val c=Canvas(out).apply { drawColor(Color.rgb(96,110,130)) };var y=20f
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.LEGACY)) {
            var x=20f
            for((w,h) in listOf(203.6f to 308f,275.6f to 308f,131.6f to 308f,105.75f to 110.8f)) {
                val plan=WidgetScenes.plan(StudyPlan.all(listOf(inbox,trip)),w,h);val where="$w×$h $theme"
                val texts=WidgetScenes.texts(plan,w,h,theme,noon)
                if(h>300f) assertTrue(where+texts.map { it.text },texts.any { it.text=="19:00" } && texts.any { it.text=="09:00" } && texts.any { it.text.startsWith("08:30") } && texts.any { it.text.startsWith("10:00") })
                for(t in texts) assertTrue("$where: ${t.text} ${t.box}",t.box.left>=0f && t.box.right<=w-6f)
                for(i in texts.indices) for(j in 0 until i) {
                    val a=RectF(texts[i].box).apply { inset(.5f,height()*.2f) };val b=RectF(texts[j].box).apply { inset(.5f,height()*.2f) }
                    assertFalse("$where: ${texts[i].text} / ${texts[j].text}",RectF.intersects(a,b))
                }
                val image=TaskWidget.render(listOf(inbox,trip),w,h,WidgetConfig(theme=theme),context)
                c.drawBitmap(image,null,RectF(x,y,x+w*1.45f,y+h*1.45f),null);x+=w*1.45f+20f;image.recycle()
            }
            y+=308f*1.45f+12f
        }
        File(folder,"viec-co-gio.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
}
