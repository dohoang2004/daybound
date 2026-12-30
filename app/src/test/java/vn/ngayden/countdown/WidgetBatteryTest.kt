package vn.ngayden.countdown

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.view.View
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class WidgetBatteryTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun utc(iso:String)=Clock.fixed(Instant.parse(iso),ZoneOffset.UTC)

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
    }

    @Test fun autoClockWindowMatchesAutoUnitsForTimedAndDateOnlyEvents() {
        val timed=Event(1,"Họp",LocalDate.parse("2026-12-08"),time=LocalTime.of(14,0),display=DisplayMode.AUTO)
        assertFalse(Countdown.inAutoClockWindow(timed,utc("2026-12-07T02:00:00Z"))) // 36h before
        assertFalse(Countdown.inAutoClockWindow(timed,utc("2026-12-07T14:00:00Z"))) // exact 24h before
        assertTrue(Countdown.inAutoClockWindow(timed,utc("2026-12-07T14:01:00Z"))) // 23h59m before
        assertTrue(Countdown.inAutoClockWindow(timed,utc("2026-12-08T09:00:00Z"))) // 5h before
        assertTrue(Countdown.inAutoClockWindow(timed,utc("2026-12-08T19:00:00Z"))) // 5h after
        assertFalse(Countdown.inAutoClockWindow(timed,utc("2026-12-09T14:00:00Z"))) // exact 24h after
        assertTrue(Countdown.inAutoClockWindow(timed,utc("2026-12-09T14:00:30Z"),marginSeconds=90))
        assertFalse(Countdown.inAutoClockWindow(timed,utc("2026-12-09T14:02:00Z"),marginSeconds=90))

        // Shared condition agrees with Countdown.components(seconds=false).
        assertEquals(1,Countdown.components(timed,utc("2026-12-07T02:00:00Z"),seconds=false).size)
        assertEquals(2,Countdown.components(timed,utc("2026-12-08T09:00:00Z"),seconds=false).size)

        val dateOnly=Event(2,"Sinh nhật",LocalDate.parse("2026-12-08"),time=null,display=DisplayMode.AUTO)
        assertFalse(Countdown.inAutoClockWindow(dateOnly,utc("2026-12-06T12:00:00Z"))) // 2 days before
        assertTrue(Countdown.inAutoClockWindow(dateOnly,utc("2026-12-07T10:00:00Z"))) // day before -> counts down to midnight
        assertEquals(2,Countdown.components(dateOnly,utc("2026-12-07T10:00:00Z"),seconds=false).size)
        assertFalse(Countdown.inAutoClockWindow(dateOnly,utc("2026-12-08T10:00:00Z"))) // own day -> today message, no clock
        assertTrue(Countdown.components(dateOnly,utc("2026-12-08T10:00:00Z"),seconds=false).isEmpty())
        assertFalse(Countdown.inAutoClockWindow(dateOnly,utc("2026-12-09T10:00:00Z"))) // day after

        val hourly=Event(3,"Uống nước",LocalDate.parse("2026-12-08"),time=LocalTime.of(14,0),repeat=RepeatUnit.HOURS,interval=48)
        assertFalse(Countdown.inAutoClockWindow(hourly,utc("2026-12-07T02:00:00Z")))
        assertTrue(Countdown.inAutoClockWindow(hourly,utc("2026-12-08T10:00:00Z")))
    }

    @Test fun nextRefreshSchedulesEntryExitAndMinuteTicksPrecisely() {
        // 36h before timed event, where occ - 24h comes before midnight -> wakes at exact occ - 24h, not next minute.
        val earlyClock=utc("2026-12-07T02:00:25Z")
        val timedEarly=Event(1,"Chuyến bay",LocalDate.parse("2026-12-08"),time=LocalTime.of(14,0),display=DisplayMode.AUTO)
        assertEquals(Instant.parse("2026-12-07T14:00:00Z").toEpochMilli(),WidgetEngine.nextRefresh(listOf(timedEarly),earlyClock))

        // 36h before timed event, where midnight comes before occ - 24h -> wakes at midnight, not next minute.
        val lateClock=utc("2026-12-07T14:00:25Z")
        val timedLate=Event(2,"Chuyến bay sáng",LocalDate.parse("2026-12-09"),time=LocalTime.of(2,0),display=DisplayMode.AUTO)
        assertEquals(Countdown.nextMidnight(lateClock),WidgetEngine.nextRefresh(listOf(timedLate),lateClock))

        // 5h before timed event -> wakes at next minute.
        val fiveHoursClock=utc("2026-12-07T09:00:25Z")
        val fiveHoursEvent=Event(3,"Gặp mặt",LocalDate.parse("2026-12-07"),time=LocalTime.of(14,0),display=DisplayMode.AUTO)
        assertEquals(Instant.parse("2026-12-07T09:01:00Z").toEpochMilli(),WidgetEngine.nextRefresh(listOf(fiveHoursEvent),fiveHoursClock))

        // Exiting the 24h window within the next minute -> wakes at exact occ + 24h.
        val exitClock=utc("2026-12-08T14:00:10Z")
        val exitingEvent=Event(4,"Vừa qua",LocalDate.parse("2026-12-07"),time=LocalTime.of(14,0,30),display=DisplayMode.AUTO)
        assertEquals(Instant.parse("2026-12-08T14:00:30Z").toEpochMilli(),WidgetEngine.nextRefresh(listOf(exitingEvent),exitClock))

        // Date-only event on its own day does not tick per minute.
        val ownDayClock=utc("2026-12-08T10:00:25Z")
        val ownDayEvent=Event(5,"Lễ",LocalDate.parse("2026-12-08"),display=DisplayMode.AUTO)
        assertEquals(Countdown.nextMidnight(ownDayClock),WidgetEngine.nextRefresh(listOf(ownDayEvent),ownDayClock))

        // Exact entry boundary does not skip until midnight.
        val boundaryClock=utc("2026-12-07T14:00:00Z")
        assertEquals(Instant.parse("2026-12-07T14:01:00Z").toEpochMilli(),WidgetEngine.nextRefresh(listOf(timedEarly),boundaryClock))
    }

    @Suppress("DEPRECATION")
    @Test fun refreshDueSkipsUnchangedWidgetsScreenOffAndMinuteLogging() {
        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        val far=store.save(Event(0,"Xa ban đầu",LocalDate.now().plusDays(10),display=DisplayMode.AUTO,notify=true,reminders=listOf(0)))
        val live=store.save(Event(0,"Sống ban đầu",LocalDate.now().plusDays(5),display=DisplayMode.LIVE))
        val manager=AppWidgetManager.getInstance(context)
        val shadowManager=shadowOf(manager)
        val farId=shadowManager.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        val liveId=shadowManager.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        store.setWidget(farId,far.id)
        store.setWidget(liveId,live.id)

        val power=shadowOf(context.getSystemService(PowerManager::class.java))
        val alarmManager=context.getSystemService(AlarmManager::class.java)
        val alarms=shadowOf(alarmManager)
        fun clearAlarms() { alarms.scheduledAlarms.forEach { it.operation?.let(alarmManager::cancel) } }
        power.setIsInteractive(true)

        // First ACTION_REFRESH has no last_full_refresh_day -> runs full refresh, logs "Đổi ngày", and reschedules reminders.
        ring()
        assertEquals(LocalDate.now().toEpochDay(),store.lastFullRefreshDay())
        assertTrue(store.diagnostic(farId).contains("Đổi ngày"))
        assertTrue(store.diagnostic(liveId).contains("Đổi ngày"))
        assertEquals(2,alarms.scheduledAlarms.size) // 1 widget refresh alarm + 1 reminder alarm

        // Mutate titles directly so we can verify which widgets actually get redrawn.
        store.save(far.copy(title="Xa đã đổi"))
        store.save(live.copy(title="Sống đã đổi"))

        // Same day, screen ON (no pending flag) -> redraws only the LIVE widget, keeps diagnostic log untouched, does not reschedule reminders.
        power.setIsInteractive(true)
        clearAlarms()
        ring()
        assertTrue(shadowManager.getViewFor(farId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Xa ban đầu"))
        assertTrue(shadowManager.getViewFor(liveId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Sống đã đổi"))
        assertTrue(store.diagnostic(liveId).contains("Đổi ngày"))
        assertFalse(store.diagnostic(liveId).contains("Nhịp phút"))
        assertFalse(store.minutePending())
        assertEquals(1,alarms.scheduledAlarms.size) // widget alarm only; reminder was not rescheduled

        // Same day, screen OFF with LIVE widget -> redraws nothing, marks minute_pending, still schedules next refresh.
        store.save(live.copy(title="Sống tắt màn"))
        power.setIsInteractive(false)
        clearAlarms()
        assertFalse(WidgetEngine.refreshDue(context))
        assertTrue(shadowManager.getViewFor(farId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Xa ban đầu"))
        assertTrue(shadowManager.getViewFor(liveId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Sống đã đổi"))
        assertTrue(store.minutePending())
        assertEquals(1,alarms.scheduledAlarms.size)

        // Next day (simulated via yesterday's epoch day), even with screen OFF -> full refresh runs, clears minute_pending, and reschedules reminders.
        store.markFullRefreshDay(LocalDate.now().toEpochDay()-1)
        power.setIsInteractive(false)
        clearAlarms()
        ring()
        assertTrue(shadowManager.getViewFor(farId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Xa đã đổi"))
        assertEquals(LocalDate.now().toEpochDay(),store.lastFullRefreshDay())
        assertFalse(store.minutePending())
        assertEquals(2,alarms.scheduledAlarms.size)
    }

    @Test fun minutePendingOnlyWritesWhenValueChanges() {
        val prefs=context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
        val store=EventStore(context)
        assertFalse(store.minutePending())
        assertFalse(prefs.contains("minute_pending"))

        var writes=0
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
            if(key=="minute_pending") writes++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        try {
            store.setMinutePending(false)
            assertFalse(prefs.contains("minute_pending"))
            assertEquals(0,writes)

            store.setMinutePending(true)
            assertTrue(store.minutePending())
            assertEquals(1,writes)

            store.setMinutePending(true)
            assertEquals(1,writes)

            store.setMinutePending(false)
            assertFalse(store.minutePending())
            assertEquals(2,writes)

            store.setMinutePending(false)
            assertEquals(2,writes)
        } finally {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    @Suppress("DEPRECATION")
    @Test fun refreshDuePendingFlagRecoversWhenEventLeavesWindowWhileScreenOff() {
        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        val exiting=store.save(Event(0,"Thoát ban đầu",LocalDate.parse("2026-12-07"),time=LocalTime.of(14,0),display=DisplayMode.AUTO))
        val far=store.save(Event(0,"Xa ban đầu",LocalDate.parse("2026-12-20"),display=DisplayMode.AUTO))
        val shadowManager=shadowOf(AppWidgetManager.getInstance(context))
        val exitingId=shadowManager.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        val farId=shadowManager.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        store.setWidget(exitingId,exiting.id)
        store.setWidget(farId,far.id)

        val power=shadowOf(context.getSystemService(PowerManager::class.java))
        val alarmManager=context.getSystemService(AlarmManager::class.java)
        val alarms=shadowOf(alarmManager)
        fun clearAlarms() { alarms.scheduledAlarms.forEach { it.operation?.let(alarmManager::cancel) } }

        val t0=utc("2026-12-08T13:58:00Z")
        WidgetEngine.refreshAll(context,"Khởi tạo",t0)
        store.save(exiting.copy(title="Thoát đã đổi"))
        store.save(far.copy(title="Xa đã đổi"))

        // Screen OFF while AUTO event is inside 24h window -> sets minute_pending and schedules next minute (RTC).
        val t1=utc("2026-12-08T13:59:20Z")
        power.setIsInteractive(false)
        clearAlarms()
        assertFalse(WidgetEngine.refreshDue(context,t1))
        assertTrue(store.minutePending())
        assertTrue(shadowManager.getViewFor(exitingId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Thoát ban đầu"))
        assertTrue(shadowManager.getViewFor(farId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Xa ban đầu"))
        assertEquals(1,alarms.scheduledAlarms.size)
        assertEquals(AlarmManager.RTC,alarms.scheduledAlarms.single().type)
        assertEquals(Instant.parse("2026-12-08T14:00:00Z").toEpochMilli(),alarms.scheduledAlarms.single().triggerAtTime)

        // Screen STILL OFF after event exits 24h + 90s window -> keeps minute_pending and next-minute alarm (does not jump to midnight).
        val t2=utc("2026-12-08T14:05:10Z")
        clearAlarms()
        assertFalse(WidgetEngine.refreshDue(context,t2))
        assertTrue(store.minutePending())
        assertTrue(shadowManager.getViewFor(exitingId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Thoát ban đầu"))
        assertEquals(1,alarms.scheduledAlarms.size)
        assertEquals(AlarmManager.RTC,alarms.scheduledAlarms.single().type)
        assertEquals(Instant.parse("2026-12-08T14:06:00Z").toEpochMilli(),alarms.scheduledAlarms.single().triggerAtTime)

        // Screen turns ON -> updates ALL widgets with log=false, clears minute_pending, and schedules midnight.
        val t3=utc("2026-12-08T14:06:00Z")
        power.setIsInteractive(true)
        clearAlarms()
        assertFalse(WidgetEngine.refreshDue(context,t3))
        assertFalse(store.minutePending())
        assertTrue(shadowManager.getViewFor(exitingId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Thoát đã đổi"))
        assertTrue(shadowManager.getViewFor(farId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Xa đã đổi"))
        assertTrue(store.diagnostic(exitingId).contains("Khởi tạo"))
        assertFalse(store.diagnostic(exitingId).contains("Nhịp phút"))
        assertEquals(1,alarms.scheduledAlarms.size)
        assertEquals(AlarmManager.RTC,alarms.scheduledAlarms.single().type)
        assertEquals(Countdown.nextMidnight(t3),alarms.scheduledAlarms.single().triggerAtTime)

        // Next screen-ON tick with minute_pending cleared -> returns to filtering (neither widget needs minute tick).
        store.save(exiting.copy(title="Thoát lần 3"))
        store.save(far.copy(title="Xa lần 3"))
        val t4=utc("2026-12-08T14:07:00Z")
        assertFalse(WidgetEngine.refreshDue(context,t4))
        assertTrue(shadowManager.getViewFor(exitingId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Thoát đã đổi"))
        assertTrue(shadowManager.getViewFor(farId).findViewById<View>(R.id.widget_image).contentDescription.toString().contains("Xa đã đổi"))
    }

    @Suppress("DEPRECATION")
    @Test fun refreshDueScreenOffWithoutDueWidgetsDoesNotSetPendingOrMinuteAlarm() {
        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        val far=store.save(Event(0,"Xa",LocalDate.parse("2026-12-20"),display=DisplayMode.AUTO))
        val shadowManager=shadowOf(AppWidgetManager.getInstance(context))
        val farId=shadowManager.createWidget(Widget2x2::class.java,R.layout.widget_countdown)
        store.setWidget(farId,far.id)

        val power=shadowOf(context.getSystemService(PowerManager::class.java))
        val alarmManager=context.getSystemService(AlarmManager::class.java)
        val alarms=shadowOf(alarmManager)
        fun clearAlarms() { alarms.scheduledAlarms.forEach { it.operation?.let(alarmManager::cancel) } }

        val t0=utc("2026-12-08T10:00:20Z")
        store.markFullRefreshDay(LocalDate.now(t0).toEpochDay())
        power.setIsInteractive(false)
        clearAlarms()

        assertFalse(WidgetEngine.refreshDue(context,t0))
        assertFalse(store.minutePending())
        assertEquals(1,alarms.scheduledAlarms.size)
        assertEquals(AlarmManager.RTC,alarms.scheduledAlarms.single().type)
        assertEquals(Countdown.nextMidnight(t0),alarms.scheduledAlarms.single().triggerAtTime)
    }

    private fun ring() { RefreshReceiver().onReceive(context,Intent(WidgetEngine.ACTION_REFRESH)) }

    /** BUG-73: twelve widgets take half a second to draw. On the UI thread that stopped the opening arc and every tap that met it. */
    @Test fun receiversNeverDrawOnTheUiThread() {
        Lanes.widgets=Lanes.lane("widgets",5) // the real one; the next test starts with its own again
        val store=EventStore(context);val manager=AppWidgetManager.getInstance(context)
        val event=store.save(Event(0,"Đi biển",LocalDate.now().plusDays(20)))
        val id=shadowOf(manager).createWidget(Widget2x2::class.java,R.layout.widget_countdown);store.setWidget(id,event.id)
        WidgetEngine.painter.submit {}.get();store.log(id,"")
        val busy=java.util.concurrent.CountDownLatch(1);WidgetEngine.painter.execute { busy.await() }
        try {
            RefreshReceiver().onReceive(context,Intent(Intent.ACTION_DATE_CHANGED))
            Widget2x2().onUpdate(context,manager,intArrayOf(id))
            Widget2x2().onAppWidgetOptionsChanged(context,manager,id,android.os.Bundle())
            ReminderReceiver().onReceive(context,Intent())
            assertEquals("Nothing is drawn before the painter is free","",store.diagnostic(id))
        } finally { busy.countDown() }
        WidgetEngine.painter.submit {}.get()
        assertNotEquals("",store.diagnostic(id))
    }

    /** BUG-102: identical widget data skips redundant bitmap redraws on background refreshes; any visual input change or foreground/recovery trigger redraws cleanly. */
    @Test fun skipsRedrawWhenWidgetDataIsIdentical() {
        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        val fixed=utc("2026-12-26T10:00:00Z")
        var ev=store.save(Event(0,"Đà Lạt",LocalDate.of(2027,1,6),time=LocalTime.of(9,0)))
        val manager=AppWidgetManager.getInstance(context)
        val id=shadowOf(manager).createWidget(Widget3x3::class.java,R.layout.widget_countdown)
        store.setWidget(id,ev.id)
        var seq=0
        fun assertRedraws(label:String,ctx:Context=context,clock:Clock=fixed,reason:String="Đồng bộ lịch") {
            val tag="$reason#${++seq}"
            store.log(id,"before-$seq")
            WidgetEngine.update(ctx,id,WidgetPreset.LARGE_SQUARE,reason,clock=clock)
            assertTrue("$label must redraw (log=${store.diagnostic(id)})",store.diagnostic(id).contains(reason))
            assertFalse("$label should replace old log ($tag)",store.diagnostic(id)=="before-$seq")
        }
        fun assertSkips(label:String,ctx:Context=context,clock:Clock=fixed,reason:String="Đồng bộ lịch") {
            store.log(id,"sentinel")
            WidgetEngine.update(ctx,id,WidgetPreset.LARGE_SQUARE,reason,clock=clock)
            assertEquals("$label must skip redraw","sentinel",store.diagnostic(id))
        }

        // First draw caches signature; identical background refreshes skip completely.
        assertRedraws("initial draw",reason="Đồng bộ lịch")
        assertSkips("identical Đồng bộ lịch",reason="Đồng bộ lịch")
        assertSkips("identical Thời tiết",reason="Thời tiết")
        assertSkips("identical Nhắc sự kiện",reason="Nhắc sự kiện")
        assertSkips("identical Đổi nền app",reason="Đổi nền app")

        // Foreground & recovery reasons ("Mở ứng dụng", "Cập nhật", "Làm mới thủ công") ALWAYS redraw even with identical data
        // so a widget self-heals after launcher eviction while the app process remains alive.
        assertRedraws("Mở ứng dụng recovery",reason="Mở ứng dụng")
        assertRedraws("Cập nhật recovery",reason="Cập nhật")
        assertRedraws("Làm mới thủ công",reason="Làm mới thủ công")

        // Every visual input change must invalidate the signature and trigger a redraw:
        // 1. Event fields (full data class: title, todayMessage, textColor, lunar, startDate)
        ev=store.save(ev.copy(title="Đà Lạt mùa hoa"));assertRedraws("event title")
        ev=store.save(ev.copy(todayMessage="Khởi hành!"));assertRedraws("event todayMessage")
        ev=store.save(ev.copy(textColor=0xFFE0E0E0.toInt()));assertRedraws("event textColor")
        ev=store.save(ev.copy(startDate=LocalDate.of(2026,12,1)));assertRedraws("event startDate/progress")

        // 2. WidgetConfig & app theme / glass / legacyLight
        store.setConfig(id,store.config(id).copy(theme=WidgetTheme.DAY));assertRedraws("widget theme")
        store.setConfig(id,store.config(id).copy(liquid=50));assertRedraws("widget liquid")
        store.setAppTheme(AppTheme.LIGHT);assertRedraws("app theme")
        store.chooseWidgetGlass(true,75);assertRedraws("widgetGlass toggle")
        store.setLegacyCard(1);assertRedraws("legacyLight")

        // 3. Language, units, weather
        store.setLanguage("en");Lang.load(context);assertRedraws("language")
        store.setLongUnit(CountUnit.DAYS);assertRedraws("longUnit")
        Weather.save(context,Weather.config.copy(on=true));assertRedraws("weather config")

        // 4. Configuration: fontScale, fontWeightAdjustment, system dark/light uiMode (mutate real context config & restore in finally)
        val cfg=context.resources.configuration
        val origFontScale=cfg.fontScale;val origWeight=cfg.fontWeightAdjustment;val origUiMode=cfg.uiMode
        try {
            cfg.fontScale=1.3f;assertRedraws("fontScale")
            cfg.fontWeightAdjustment=300;assertRedraws("fontWeightAdjustment")
            store.setAppTheme(AppTheme.SYSTEM);store.setConfig(id,store.config(id).copy(theme=WidgetTheme.AUTO))
            assertRedraws("switch to SYSTEM/AUTO")
            cfg.uiMode=(cfg.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or android.content.res.Configuration.UI_MODE_NIGHT_YES
            assertRedraws("system uiMode night")
            assertSkips("system uiMode unchanged")
        } finally {
            cfg.fontScale=origFontScale;cfg.fontWeightAdjustment=origWeight;cfg.uiMode=origUiMode
        }

        // 5. Device timezone change on the same UTC instant
        val tokyoClock=Clock.fixed(fixed.instant(),java.time.ZoneId.of("Asia/Tokyo"))
        assertRedraws("timezone change",clock=tokyoClock)

        // 6. Next day rollover
        val nextDay=Clock.fixed(fixed.instant().plusSeconds(86400L),java.time.ZoneId.of("Asia/Tokyo"))
        assertRedraws("next day",clock=nextDay)

        // 7. Timed event within last 24 hours must redraw on every minute tick!
        val soon=store.save(Event(0,"Bay",LocalDate.of(2026,12,26),time=LocalTime.of(15,0),display=DisplayMode.AUTO,liveLastDay=true))
        store.setWidget(id,soon.id)
        assertRedraws("timed 24h initial",clock=fixed)
        assertSkips("timed 24h same minute",clock=fixed)
        val plusOneMin=Clock.fixed(fixed.instant().plusSeconds(60L),ZoneOffset.UTC)
        assertRedraws("timed 24h +1 min",clock=plusOneMin,reason="Nhịp phút")

        // Reset shared settings modified in test
        store.setLanguage("vi");Lang.load(context);Weather.save(context,Weather.Config())
    }
}
