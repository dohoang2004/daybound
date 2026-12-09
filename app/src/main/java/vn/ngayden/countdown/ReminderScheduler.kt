package vn.ngayden.countdown

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object ReminderScheduler {
    private const val CHANNEL="ngayden_events"
    private fun pending(context:Context)=PendingIntent.getBroadcast(context,9200,Intent(context,ReminderReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun reschedule(context:Context) {
        val prefs=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE)
        val now=System.currentTimeMillis()
        if(!prefs.contains("checked")) prefs.edit().putLong("checked",now).apply()
        val alarm=context.getSystemService(AlarmManager::class.java)
        val next=ReminderPlanner.nextAll(EventStore(context).events(),Instant.ofEpochMilli(now)).firstOrNull()
        if(next==null) { alarm.cancel(pending(context));return }
        val at=next.at.toEpochMilli()
        try {
            if(EventStore(context).preciseReminders() && (Build.VERSION.SDK_INT<31 || alarm.canScheduleExactAlarms())) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending(context))
            else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending(context))
        } catch(_:SecurityException) { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending(context)) }
    }
    /** Returns Dawn coral-orange (#FF6A3D) for notifications when Dawn theme or Dawn accent is active. */
    internal fun notificationColor(context:Context):Int? {
        val store=EventStore(context)
        return if(store.appTheme()==AppTheme.DAWN || store.accentIndex()==ReferenceUi.DAWN_ACCENT_INDEX) DawnArt.ACCENT_SOLID else null
    }
    fun dispatch(context:Context) {
        val prefs=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE)
        val now=System.currentTimeMillis();val from=maxOf(prefs.getLong("checked",now),now-6*60*60*1000L)
        val delivered=prefs.getStringSet("delivered",emptySet())!!.toMutableSet()
        val notices=ReminderPlanner.nextAll(EventStore(context).events(),Instant.ofEpochMilli(from-1)).filter { it.at.toEpochMilli()<=now }
        val manager=context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,tr("Nhắc sự kiện"),NotificationManager.IMPORTANCE_DEFAULT))
        val allowed=Build.VERSION.SDK_INT<33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
        val tint=notificationColor(context)
        if(allowed && manager.areNotificationsEnabled()) notices.forEach { n ->
            if(n.key !in delivered) {
                val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",n.event.id).setData(android.net.Uri.parse("ngayden://reminder/${n.event.id}"))
                val tap=PendingIntent.getActivity(context,n.event.id.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val date=n.target.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm",Locale.ROOT))
                val text=if(n.offset==0L) tr("Đã đến ngày hẹn · %s",date) else tr("Sắp đến ngày hẹn · %s",date)
                val notification=Notification.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle((n.event.iconText+" "+n.event.title).trim())
                    .apply { tint?.let { setColor(it) };PhotoStorage.bitmap(context,n.event.iconImage)?.let { setLargeIcon(it) } }
                    .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text+if(n.event.notes.isNotBlank()) "\n"+n.event.notes else ""))
                    .setContentIntent(tap).setAutoCancel(true).build()
                try { manager.notify(n.key.hashCode(),notification);delivered.add(n.key) } catch(_:SecurityException) { /* Permission may be revoked during delivery. */ }
            }
        }
        prefs.edit().putLong("checked",now).putStringSet("delivered",delivered.toList().takeLast(300).toSet()).apply()
        reschedule(context)
    }
}
class ReminderReceiver:BroadcastReceiver() { override fun onReceive(context:Context,intent:Intent) { ReminderScheduler.dispatch(context);WidgetEngine.refreshAll(context,"Nhắc sự kiện") } }
