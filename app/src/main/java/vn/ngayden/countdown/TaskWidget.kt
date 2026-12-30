package vn.ngayden.countdown

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.SizeF
import android.widget.RemoteViews
import java.time.Clock
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Q-182: the checklist of all days as a widget of its own. A tick on the home screen finishes the task without opening the app. */
internal object TaskWidget {
    const val ACTION_TICK="vn.ngayden.countdown.TASK_TICK"
    private const val STAYS=4000L
    /** Ticked a moment ago, until when: they stay, struck through, so a wrong tap can be taken back. */
    private val fresh=HashMap<Pair<Long,String>,Long>()

    /** Only the backgrounds that have rows of their own. */
    fun theme(config:WidgetConfig)=if(config.theme.poster) config.theme else WidgetTheme.AUTO
    fun tasks(events:List<Event>):List<StudyPlan.Task> = synchronized(fresh) {
        val now=SystemClock.elapsedRealtime();fresh.values.removeAll { it<=now }
        StudyPlan.all(events) { event,item -> (event.id to item.text) in fresh }
    }
    fun render(events:List<Event>,w:Float,h:Float,config:WidgetConfig,context:Context,maxPixels:Int=WidgetRenderer.MAX_BITMAP_PIXELS,tasks:List<StudyPlan.Task> = tasks(events)):Bitmap {
        val scale=min(context.resources.displayMetrics.density.coerceIn(2f,4f),sqrt(maxPixels/(w*h)))
        val out=Bitmap.createBitmap(max(1,floor(w*scale).toInt()),max(1,floor(h*scale).toInt()),Bitmap.Config.ARGB_8888)
        val theme=WidgetRenderer.resolvedTheme(theme(config),context)
        WidgetScenes.draw(out,WidgetScenes.plan(tasks,w,h),w,h,theme,config.liquid,Clock.systemDefaultZone(),context,events.any { it.checklist.isNotEmpty() })
        return out
    }

    fun view(context:Context,id:Int,events:List<Event>,size:SizeF,config:WidgetConfig,maxPixels:Int,drawn:MutableList<Bitmap>):RemoteViews {
        val tasks=tasks(events);val plan=WidgetScenes.plan(tasks,size.width,size.height)
        val density=WidgetEngine.hostDensity(context.resources.displayMetrics.density,WidgetEngine.slotScale(size.height))
        fun app(kind:String,fill:Intent.()->Unit)=PendingIntent.getActivity(context,id,Intent(context,MainActivity::class.java)
            .setData(Uri.parse("ngayden://widget/$id/$kind")).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).apply(fill),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun place(layout:Int,box:RectF)=RemoteViews(context.packageName,layout).apply {
            setViewPadding(R.id.widget_cell_host,(box.left*density).roundToInt(),(box.top*density).roundToInt(),((size.width-box.right)*density).roundToInt(),((size.height-box.bottom)*density).roundToInt())
        }
        return RemoteViews(context.packageName,R.layout.widget_overlay).apply {
            WidgetEngine.fitContent(this,size)
            val bitmap=render(events,size.width,size.height,config,context,maxPixels,tasks)
            setImageViewBitmap(R.id.widget_background,bitmap);drawn+=bitmap
            removeAllViews(R.id.widget_rows)
            setContentDescription(R.id.widget_root,tr("Việc cần làm")+if(tasks.size>plan.rows.size) tr(". Còn %s việc",tasks.size-plan.rows.size) else "")
            val add=app("add") { action=MainActivity.ACTION_ADD_TASK }
            setOnClickPendingIntent(R.id.widget_root,if(tasks.isEmpty()) add else app("tasks") { action=MainActivity.ACTION_TASKS })
            fun target(box:RectF,label:String,tap:PendingIntent)=addView(R.id.widget_rows,place(R.layout.widget_overlay_cell,box).apply {
                setImageViewResource(R.id.widget_cell_image,android.R.color.transparent)
                setContentDescription(R.id.widget_cell_image,label);setOnClickPendingIntent(R.id.widget_cell_image,tap)
            })
            for((task,row) in plan.rows) {
                val done=task.item.done;val label=Countdown.describe(task.counted())
                target(RectF(plan.tick(row).right,row.top,row.right,row.bottom),label,app("event/${task.event.id}/tasks") { putExtra("event_id",task.event.id);putExtra("tasks",true) })
                val tap=PendingIntent.getBroadcast(context,id,tick(context,task,!done),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val name=tr(if(done) "Bỏ đánh dấu: %s" else "Đánh dấu xong: %s",task.name)
                // From Android 12 on the ring fills under the finger; the picture follows.
                if(Build.VERSION.SDK_INT>=31) addView(R.id.widget_rows,place(R.layout.widget_tick,plan.tick(row)).apply {
                    setCompoundButtonChecked(R.id.widget_tick,done);setContentDescription(R.id.widget_tick,name)
                    setOnCheckedChangeResponse(R.id.widget_tick,RemoteViews.RemoteResponse.fromPendingIntent(tap))
                }) else target(plan.tick(row),name,tap)
            }
            plan.add?.let { target(it,tr("Thêm việc"),add) }
        }
    }

    /** The order to tick [task], from a widget or a reminder. */
    fun tick(context:Context,task:StudyPlan.Task,done:Boolean):Intent = Intent(context,RefreshReceiver::class.java).setAction(ACTION_TICK)
        .setData(Uri.parse("ngayden://task/${task.event.id}/${Uri.encode(task.item.text)}/$done"))
        .putExtra("event_id",task.event.id).putExtra("task",task.item.text).putExtra("done",done)
    fun tick(context:Context,intent:Intent) {
        if(intent.hasExtra("notice")) context.getSystemService(android.app.NotificationManager::class.java).cancel(ReminderScheduler.TASK_TAG,intent.getIntExtra("notice",0))
        val id=intent.getLongExtra("event_id",0);val text=intent.getStringExtra("task") ?: return;val done=intent.getBooleanExtra("done",true)
        val store=EventStore(context);val event=store.find(id) ?: return
        val at=event.checklist.indexOfFirst { it.text==text && it.done!=done }
        if(at>=0) {
            synchronized(fresh) { if(done) fresh[id to text]=SystemClock.elapsedRealtime()+STAYS else fresh.remove(id to text) }
            store.save(event.copy(checklist=StudyPlan.sorted(StudyPlan.tick(event,at,done),Countdown.last(event))))
            if(id!=Event.INBOX) CalendarSync.syncSingleEvent(context,id)
        }
        WidgetEngine.paint {
            for((preset,widget) in WidgetEngine.active(context)) if(preset==WidgetPreset.TASKS) runCatching { WidgetEngine.update(context,widget,preset,"Tích việc") }
        }
        // The other widgets, and what is done goes.
        WidgetEngine.refreshSoon(context,"Việc cần làm",STAYS+100)
        ReminderScheduler.reschedule(context)
    }
}
