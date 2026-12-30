package vn.ngayden.countdown

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import java.time.Instant
import java.time.Clock
import java.time.format.DateTimeFormatter
import java.util.Locale

object ReminderScheduler {
    private const val CHANNEL="ngayden_events"
    internal const val LIVE_CHANNEL="ngayden_live"
    internal const val QUIET_CHANNEL="ngayden_quiet"
    internal const val SUMMARY_ID=9300
    internal const val CLOCK_LEAD=90*60_000L
    internal const val TASK_TAG="task"
    internal const val SNOOZE="vn.ngayden.countdown.SNOOZE"
    private const val SNOOZED="snoozed"
    internal const val EXTRA_REQUEST_PROMOTED_ONGOING="android.requestPromotedOngoing"
    internal const val LIVE_WINDOW_MINUTES=24*60
    private fun pending(context:Context)=PendingIntent.getBroadcast(context,9200,Intent(context,ReminderReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    internal fun liveNotificationId(eventId:Long):Int=("live:$eventId").hashCode()
    internal fun liveProgressMinutes(target:Instant,now:Instant=Instant.now()):Int {
        val remaining=((target.toEpochMilli()-now.toEpochMilli())/60_000L).coerceIn(0L,LIVE_WINDOW_MINUTES.toLong()).toInt()
        return LIVE_WINDOW_MINUTES-remaining
    }
    internal fun ensureChannels(manager:NotificationManager) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL,tr("Nhắc sự kiện"),NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(QUIET_CHANNEL,tr("Nhắc trước và tóm tắt"),NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(LIVE_CHANNEL,tr("Đếm giờ"),NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null,null)
            enableVibration(false)
        })
    }
    private fun icon(context:Context):Int {
        val night=context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return if(EventStore(context).shownTheme().resolve(night==android.content.res.Configuration.UI_MODE_NIGHT_YES)==AppTheme.LIGHT)
            R.drawable.ic_moment_cloud else R.drawable.ic_moment_star
    }
    private fun tap(context:Context,event:Event):PendingIntent {
        val intent=Intent(context,MainActivity::class.java).putExtra("event_id",event.id)
            .setData(android.net.Uri.parse("ngayden://reminder/${event.id}"))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context,event.id.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    internal fun buildLiveNotification(context:Context,event:Event,target:Instant,tint:Int?,now:Instant=Instant.now()):Notification {
        val tap=tap(context,event)
        val zone=Countdown.eventClock(event,Clock.systemDefaultZone()).zone
        val local=target.atZone(zone)
        val time=local.format(DateTimeFormatter.ofPattern(if(Lang.english) "h:mm a" else "HH:mm",Lang.locale))
        val builder=Notification.Builder(context,LIVE_CHANNEL)
            .setSmallIcon(icon(context))
            .setContentTitle(event.title)
            .setContentText(if(local.toLocalDate()==now.atZone(zone).toLocalDate()) tr("Hôm nay, %s",time) else tr("Ngày mai, %s",time))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setShowWhen(true)
            .setWhen(target.toEpochMilli())
            .setContentIntent(tap)
            .apply {
                tint?.let { setColor(it) }
            }
        if(Build.VERSION.SDK_INT>=36) {
            val segment=Notification.ProgressStyle.Segment(LIVE_WINDOW_MINUTES).apply {
                tint?.let { setColor(it) }
            }
            builder.setStyle(
                Notification.ProgressStyle()
                    .addProgressSegment(segment)
                    .setProgress(liveProgressMinutes(target,now))
                    .setStyledByProgress(true)
            )
            builder.addExtras(android.os.Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING,true) })
        }
        return builder.build()
    }
    private fun syncActiveLiveNotifications(context:Context,events:List<Event>,now:Instant) {
        val prefs=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE)
        val manager=context.getSystemService(NotificationManager::class.java)
        ensureChannels(manager)
        val allowed=Build.VERSION.SDK_INT<33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
        val tint=notificationColor(context)
        val prevActive=prefs.getStringSet("active_live_ids",emptySet())!!.toMutableSet()
        val nextActive=mutableSetOf<String>()
        if(allowed && manager.areNotificationsEnabled()) {
            events.forEach { event ->
                val win=ReminderPlanner.liveWindow(event,now)
                if(win!=null && !win.start.isAfter(now) && win.end.isAfter(now)) {
                    try {
                        manager.notify(liveNotificationId(event.id),buildLiveNotification(context,event,win.end,tint,now))
                        nextActive.add(event.id.toString())
                    } catch(_:SecurityException) { /* Permission may be revoked. */ }
                }
            }
        }
        prevActive.filter { it !in nextActive }.forEach { rawId ->
            rawId.toLongOrNull()?.let { manager.cancel(liveNotificationId(it)) }
        }
        if(prevActive!=nextActive) prefs.edit().putStringSet("active_live_ids",nextActive).apply()
    }
    /** BUG-83: a reminder goes with its task. Ticked, deleted or moved in the app, it has nothing left to say. */
    private fun dropDoneTasks(context:Context,events:List<Event>) {
        val manager=context.getSystemService(NotificationManager::class.java)
        val shown=manager.activeNotifications.filter { it.tag==TASK_TAG }.ifEmpty { return }
        val open=ReminderPlanner.tasks(events,Instant.EPOCH).map { it.card.hashCode() }
        shown.filter { it.id !in open }.forEach { manager.cancel(TASK_TAG,it.id) }
    }
    /** From a screen. Reading every event and asking the alarm service takes a few frames, so it has a lane of its own. */
    fun reschedule(context:Context) {
        val app=context.applicationContext
        Lanes.reminders.execute { runCatching { rescheduleNow(app) }.onFailure { android.util.Log.w("Daybound","Reminders failed",it) } }
    }
    /** "Nhắc lại sau" (BL-28): "millis card" for every card that was put off and has not rung again. */
    private fun putOff(prefs:SharedPreferences,events:List<Event>)=prefs.getStringSet(SNOOZED,emptySet())!!.mapNotNull { line ->
        line.substringBefore(' ').toLongOrNull()?.let { ReminderPlanner.again(events,line.substringAfter(' '),Instant.ofEpochMilli(it)) }
    }
    internal var clock:Clock?=null
    internal fun currentClock():Clock=clock ?: Clock.systemDefaultZone()
    private fun nowMs():Long=currentClock().millis()
    internal fun snooze(context:Context,card:String,minutes:Long) {
        val prefs=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE)
        val kept=prefs.getStringSet(SNOOZED,emptySet())!!.filterNot { it.substringAfter(' ')==card }
        prefs.edit().putStringSet(SNOOZED,(kept+"${nowMs()+minutes*60_000L} $card").toSet()).apply()
        context.getSystemService(NotificationManager::class.java).let { if(":task:" in card) it.cancel(TASK_TAG,card.hashCode()) else it.cancel(card.hashCode()) }
        rescheduleNow(context)
    }
    private fun later(context:Context,card:String,minutes:Long):Notification.Action {
        val intent=Intent(context,ReminderReceiver::class.java).setAction(SNOOZE).setData(android.net.Uri.parse("ngayden://snooze/$minutes/${card.hashCode()}")).putExtra("card",card).putExtra("minutes",minutes)
        return Notification.Action.Builder(null,if(minutes<60L) tr("%s phút nữa",minutes) else tr("%s giờ nữa",minutes/60L),PendingIntent.getBroadcast(context,card.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
    }
    fun rescheduleNow(context:Context) {
        val prefs=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE)
        val now=nowMs()
        if(!prefs.contains("checked")) prefs.edit().putLong("checked",now).apply()
        val store=EventStore(context);val events=store.events()+store.inbox()
        syncActiveLiveNotifications(context,events,Instant.ofEpochMilli(now))
        dropDoneTasks(context,events)
        val alarm=context.getSystemService(AlarmManager::class.java)
        val weather=Weather.config.on && Weather.config.morning
        val summary=if(weather || store.morningSummary()) ReminderPlanner.nextSummary(if(store.morningSummary()) events else emptyList(),Instant.ofEpochMilli(now),store.morningTime(),weather) else null
        // The system may ring minutes late. Opening the app in between must not move an alarm that is due on to the next one: it rings now.
        val due=prefs.getLong("next",0L).takeIf { it>prefs.getLong("checked",now) && it<=now }
        val notice=(ReminderPlanner.nextAll(events,Instant.ofEpochMilli(now)).take(1)+putOff(prefs,events)).minByOrNull { it.at }
        val at=due ?: listOfNotNull(notice?.at,summary).minOrNull()?.toEpochMilli()
        prefs.edit().putLong("next",at ?: 0L).apply()
        if(at==null) { alarm.cancel(pending(context));return }
        val exact=(store.preciseReminders() || notice?.kind==NoticeKind.TASK || notice?.snoozed==true) && (Build.VERSION.SDK_INT<31 || alarm.canScheduleExactAlarms())
        try {
            // ColorOS quietly makes every exact alarm but that of a clock inexact (BUG-81). A clock shows its sign in the status bar,
            // so it only takes over for the last stretch; the call before it may come up to an hour late.
            if(exact && at-now<=CLOCK_LEAD) alarm.setAlarmClock(AlarmManager.AlarmClockInfo(at,PendingIntent.getActivity(context,SUMMARY_ID,Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)),pending(context))
            else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,if(exact) at-CLOCK_LEAD else at,pending(context))
        } catch(_:SecurityException) { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending(context)) }
    }
    /** Returns Dawn coral-orange (#FF6A3D) for notifications when Dawn theme or Dawn accent is active. */
    internal fun notificationColor(context:Context):Int? {
        val store=EventStore(context)
        // Q-104: header stays the system's own unless the user explicitly picked the Bình minh accent.
        return if(store.hasAccent() && store.accentIndex()==ReferenceUi.DAWN_ACCENT_INDEX) DawnArt.ACCENT_SOLID else null
    }
    private fun arrivalText(local:java.time.ZonedDateTime)=tr("%s · chạm để mở",
        local.format(DateTimeFormatter.ofPattern(if(Lang.english) "EEEE, MMMM d" else "EEEE, d MMMM",Lang.locale)))

    /** One silent card: the weather, then the dates of the day. Null when there is nothing worth a card. */
    internal fun summary(context:Context,events:List<Event>,now:Instant):Pair<String,String>? {
        val on=EventStore(context).morningSummary();val date=now.atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val today=if(on) ReminderPlanner.onDay(events,date) else emptyList();val tasks=if(on) ReminderPlanner.due(events,date) else emptyList()
        val sky=Weather.summary(now)
        if(sky==null && today.count { it.notify && it.time==null }<2 && tasks.none { it.showDate }) return null
        val names=today.joinToString(", ") { it.title+(if(Countdown.under(it,Clock.fixed(now,java.time.ZoneId.systemDefault()))!=null) " ("+tr("Ngày cuối").lowercase(Lang.locale)+")" else "")+(it.time?.format(DateTimeFormatter.ofPattern(" HH:mm",Locale.ROOT)) ?: "") }.ifEmpty { null }
        if(tasks.isNotEmpty()) return tr("Hôm nay cần làm %s việc",tasks.size) to listOfNotNull(tasks.joinToString(", ") { it.title+(it.time?.format(DateTimeFormatter.ofPattern(" HH:mm",Locale.ROOT)) ?: "") },names,sky).joinToString(" · ")
        return if(today.size>1) tr("Hôm nay có %s mốc",today.size) to listOfNotNull(sky,names).joinToString(" · ")
        else tr("Thời tiết sáng nay") to sky+(if(names!=null) " · "+names else if(on) ". "+tr("Không có mốc nào hôm nay.") else "")
    }
    private fun postSummary(context:Context,events:List<Event>,from:Long,now:Long,delivered:MutableSet<String>,manager:NotificationManager) {
        val zone=java.time.ZoneId.systemDefault();val date=Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val at=date.atTime(EventStore(context).morningTime()).atZone(zone).toInstant().toEpochMilli()
        val key="summary:$date"
        if(at !in from..now || key in delivered) return
        val (title,text)=summary(context,events,Instant.ofEpochMilli(now)) ?: return
        val open=PendingIntent.getActivity(context,SUMMARY_ID,Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            manager.notify(SUMMARY_ID,Notification.Builder(context,QUIET_CHANNEL).setSmallIcon(icon(context)).setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build())
            delivered.add(key)
        } catch(_:SecurityException) { /* Permission may be revoked during delivery. */ }
    }

    fun dispatch(context:Context) {
        val prefs=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE)
        val now=nowMs();val from=maxOf(prefs.getLong("checked",now),now-6*60*60*1000L)
        val delivered=prefs.getStringSet("delivered",emptySet())!!.toMutableSet()
        val activeLive=prefs.getStringSet("active_live_ids",emptySet())!!.toMutableSet()
        val events=EventStore(context).let { it.events()+it.inbox() }
        val again=putOff(prefs,events)
        val notices=ReminderPlanner.nextAll(events,Instant.ofEpochMilli(from-1)).filter { it.at.toEpochMilli()<=now }+again.filter { it.at.toEpochMilli()<=now }
        val manager=context.getSystemService(NotificationManager::class.java)
        ensureChannels(manager)
        val allowed=Build.VERSION.SDK_INT<33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
        val tint=notificationColor(context)
        val zone=java.time.ZoneId.systemDefault()
        val shared=if(EventStore(context).morningSummary()) ReminderPlanner.arriving(events,Instant.ofEpochMilli(now).atZone(zone).toLocalDate()).takeIf { it.size>1 }.orEmpty().map { it.id } else emptyList()
        if(allowed && manager.areNotificationsEnabled()) {
          postSummary(context,events,from,now,delivered,manager)
          notices.forEach { n ->
            // The morning summary already named it.
            val covered=!n.snoozed && n.kind==NoticeKind.REMINDER && n.offset<=0L && n.event.id in shared && "summary:${Instant.ofEpochMilli(now).atZone(zone).toLocalDate()}" in delivered
            if(covered) delivered.add(n.key)
            if(n.key !in delivered) {
                when(n.kind) {
                    NoticeKind.LIVE_START -> {
                        if(n.target.toEpochMilli()>now) {
                            try {
                                manager.notify(liveNotificationId(n.event.id),buildLiveNotification(context,n.event,n.target,tint,Instant.ofEpochMilli(now)))
                                activeLive.add(n.event.id.toString())
                                delivered.add(n.key)
                            } catch(_:SecurityException) { /* Permission may be revoked during delivery. */ }
                        } else {
                            delivered.add(n.key)
                        }
                    }
                    NoticeKind.LIVE_END -> {
                        manager.cancel(liveNotificationId(n.event.id))
                        activeLive.remove(n.event.id.toString())
                        // Its own reminder rings; a second card for the same date would only be noise.
                        if(n.event.notify) { delivered.add(n.key);return@forEach }
                        val tap=tap(context,n.event)
                        val arrived=ArrivalMoment.due(n.event)
                        // An all-day event ends its countdown at midnight: no sound while people sleep.
                        val notification=Notification.Builder(context,if(n.event.time==null) QUIET_CHANNEL else CHANNEL).setSmallIcon(icon(context)).setContentTitle(if(arrived) tr("%s là hôm nay",n.event.title) else n.event.title)
                            .apply { tint?.let { setColor(it) } }
                            .setContentText(arrivalText(n.target.atZone(Countdown.eventClock(n.event,Clock.systemDefaultZone()).zone)))
                            .setContentIntent(tap).setAutoCancel(true).build()
                        try { manager.notify(n.key.hashCode(),notification);delivered.add(n.key) } catch(_:SecurityException) { /* Permission may be revoked during delivery. */ }
                    }
                    NoticeKind.TASK -> {
                        val task=requireNotNull(n.task);val key=n.card.hashCode();val at=requireNotNull(task.time).format(StudyPlan.CLOCK)
                        val open=PendingIntent.getActivity(context,key,Intent(context,MainActivity::class.java).putExtra("event_id",n.event.id).putExtra("tasks",true)
                            .setData(android.net.Uri.parse("ngayden://reminder/${n.event.id}/tasks")).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                        val done=PendingIntent.getBroadcast(context,key,TaskWidget.tick(context,task,true).putExtra("notice",key),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                        val notification=Notification.Builder(context,CHANNEL).setSmallIcon(icon(context)).setContentTitle(task.name)
                            .setContentText(listOfNotNull(at,n.event.title.takeIf { n.event.id!=Event.INBOX },task.item.note.ifEmpty { null }).joinToString(" · ")).apply { tint?.let { setColor(it) } }
                            .addAction(Notification.Action.Builder(null,tr("Đã xong"),done).build()).addAction(later(context,n.card,10L)).addAction(later(context,n.card,60L))
                            .setContentIntent(open).setAutoCancel(true).build()
                        try { manager.notify(TASK_TAG,key,notification);delivered.add(n.key) } catch(_:SecurityException) { /* Permission may be revoked during delivery. */ }
                    }
                    else -> {
                        val tap=tap(context,n.event)
                        val local=n.target.atZone(Countdown.eventClock(n.event,Clock.systemDefaultZone()).zone)
                        val date=local.format(DateTimeFormatter.ofPattern(if(n.event.time==null) "EEE d/M" else "HH:mm EEE d/M",Lang.locale))
                        val arrived=n.offset==0L && n.text==null && local.toLocalDate()==java.time.LocalDate.now(local.zone)
                        val last=n.offset==ReminderPlanner.LAST_DAY
                        val text=n.text ?: if(last) arrivalText(local) else if(arrived) listOfNotNull(Countdown.yearsLine(n.event,local.toLocalDate())?.replaceFirstChar(Char::uppercase),arrivalText(local)).joinToString(" · ") else tr("Còn %s · %s",Sheets.offsetName(n.offset),date)
                        val notification=Notification.Builder(context,if(n.offset!=0L) QUIET_CHANNEL else CHANNEL).setSmallIcon(icon(context)).setContentTitle(if(last) tr("%s: ngày cuối",n.event.title) else if(arrived) tr("%s là hôm nay",n.event.title) else n.event.title)
                            .apply { tint?.let { setColor(it) } }
                            .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text+if(n.event.notes.isNotBlank()) "\n"+n.event.notes else ""))
                            .addAction(later(context,n.card,10L)).addAction(later(context,n.card,60L))
                            .setContentIntent(tap).setAutoCancel(true).build()
                        try { manager.notify(n.card.hashCode(),notification);delivered.add(n.key) } catch(_:SecurityException) { /* Permission may be revoked during delivery. */ }
                    }
                }
            }
          }
        }
        // Rung, or with nothing left to ring for.
        prefs.edit().putStringSet(SNOOZED,again.filter { it.at.toEpochMilli()>now }.map { "${it.at.toEpochMilli()} ${it.card}" }.toSet()).apply()
        prefs.edit().putLong("checked",now).putStringSet("delivered",delivered.toList().takeLast(300).toSet()).putStringSet("active_live_ids",activeLive).apply()
        rescheduleNow(context)
    }
}
class ReminderReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val pending=runCatching { goAsync() }.getOrNull()
        Lanes.reminders.execute {
            val card=intent.getStringExtra("card")
            runCatching { if(intent.action==ReminderScheduler.SNOOZE && card!=null) ReminderScheduler.snooze(context,card,intent.getLongExtra("minutes",10L)) else ReminderScheduler.dispatch(context) }.onFailure { android.util.Log.w("Daybound","Reminders failed",it) }
            WidgetEngine.paint(pending) { WidgetEngine.refreshAll(context,"Nhắc sự kiện") }
        }
    }
}
