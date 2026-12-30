package vn.ngayden.countdown

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.time.Clock
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

enum class WidgetPreset(val columns: Int, val rows: Int, val provider: Class<out BaseWidgetProvider>) {
    SQUARE(2,2,Widget2x2::class.java), SMALL_BAR(2,1,Widget2x1::class.java),
    TALL(2,4,Widget2x4::class.java), MEDIUM(3,2,Widget3x2::class.java),
    BAR(3,1,Widget3x1::class.java), LARGE_SQUARE(3,3,Widget3x3::class.java),
    LARGE_TALL(3,4,Widget3x4::class.java), DASHBOARD(4,4,Widget4x4::class.java),
    /** Q-182: not another size but another widget, see [TaskWidget]. */
    TASKS(3,3,WidgetTasks::class.java);
    val label: String get() = if(this==TASKS) tr("Việc cần làm") else "${columns}×${rows}"
    companion object { val days get()=entries.filter { it!=TASKS } }
}

/** The wallpaper shows through, so a preview needs one behind it. */
internal fun WidgetConfig.seeThrough()=theme==WidgetTheme.GLASS || theme==WidgetTheme.GLASS_LIGHT || (theme in setOf(WidgetTheme.DARK,WidgetTheme.LIGHT,WidgetTheme.GRAY,WidgetTheme.CUSTOM) && bgOpacity<100)

object WidgetEngine {
    const val ACTION_REFRESH = "vn.ngayden.countdown.REFRESH"
    const val MAX_REMOTE_BITMAP_PIXELS=2400000
    private val SUBDAY_UNITS = setOf(CountUnit.HOURS, CountUnit.MINUTES, CountUnit.SECONDS)

    fun active(context: Context): List<Pair<WidgetPreset,Int>> {
        val manager = AppWidgetManager.getInstance(context)
        return WidgetPreset.entries.flatMap { preset ->
            manager.getAppWidgetIds(ComponentName(context,preset.provider)).map { preset to it }
        }
    }
    internal fun pixelBudget(sizeCount:Int,context:Context?=null):Int {
        val count=sizeCount.coerceAtLeast(1)
        val dm=context?.resources?.displayMetrics
        val screenCap=if(dm!=null && dm.widthPixels>0 && dm.heightPixels>0)
            (dm.widthPixels.toLong()*dm.heightPixels.toLong()*14L/10L).coerceIn(400_000L,MAX_REMOTE_BITMAP_PIXELS.toLong()).toInt()
        else MAX_REMOTE_BITMAP_PIXELS
        val maxSingle=if(DeviceTier.low) WidgetRenderer.MAX_BITMAP_PIXELS/2 else WidgetRenderer.MAX_BITMAP_PIXELS
        val maxRemote=if(DeviceTier.low) minOf(MAX_REMOTE_BITMAP_PIXELS,screenCap)/2 else minOf(MAX_REMOTE_BITMAP_PIXELS,screenCap)
        return minOf(maxSingle,maxRemote/count)
    }

    private val changes by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private var pendingRefresh:Runnable?=null
    /** Widgets are drawn here and nowhere else: a dozen of them take half a second, and on the UI thread that froze the open screen (BUG-73). */
    internal val painter get()=Lanes.widgets
    internal fun paint(receiver:BroadcastReceiver?=null,work:()->Unit) = paint(receiver?.let { runCatching { it.goAsync() }.getOrNull() },work)
    internal fun paint(pending:BroadcastReceiver.PendingResult?,work:()->Unit) = painter.execute {
        try { runCatching(work).onFailure { android.util.Log.w("Daybound","Widget refresh failed",it) } }
        finally { runCatching { pending?.finish() } }
    }
    /** For everything the user does in the app: what was saved is already visible in memory, so one drawing off the UI thread covers a whole burst. */
    internal fun refreshSoon(context:Context,reason:String,wait:Long=300L) {
        val app=context.applicationContext
        pendingRefresh?.let { changes.removeCallbacks(it) }
        val work=Runnable {
            pendingRefresh=null
            paint { refreshAll(app,reason) }
        }
        pendingRefresh=work
        changes.postDelayed(work,wait)
    }

    fun refreshAll(context: Context, reason: String = "Cập nhật", clock: Clock = Clock.systemDefaultZone()) {
        val store=EventStore(context)
        store.processExpired(clock)
        val widgets=active(context)
        val visible=if(widgets.isEmpty()) emptyList() else store.events().filter { Countdown.visible(it) }
        widgets.forEach { (preset,id) -> update(context,id,preset,reason,visible=visible) }
        store.markFullRefreshDay(LocalDate.now(clock).toEpochDay())
        Weather.painted(context)
        store.setMinutePending(false)
        schedule(context,clock,widgets,visible)
    }
    // Poster widgets always switch to time in the last day, independently of the in-app display mode.
    private fun EventStore.timedEvents(id:Int,visible:List<Event>?=null):List<Event> {
        val events=selectedEvents(id,visible)
        // Keep explicit live/custom counters (they need their own minute ticks); only coarse modes fall back to AUTO.
        return if(config(id).theme.poster) events.map { if(it.display==DisplayMode.LIVE || it.display==DisplayMode.CUSTOM) it else it.copy(display=DisplayMode.AUTO) } else events
    }

    /** Refresh only widgets that actually change per minute, or all widgets on a new day. Returns true on a full refresh. */
    fun refreshDue(context: Context, clock: Clock = Clock.systemDefaultZone()): Boolean {
        val store=EventStore(context)
        val today=LocalDate.now(clock).toEpochDay()
        if(today!=store.lastFullRefreshDay()) {
            refreshAll(context,"Đổi ngày",clock)
            return true
        }
        if(Weather.repaint(context)) { refreshAll(context,"Đổi trời",clock);return false }
        val widgets=active(context).filter { it.first!=WidgetPreset.TASKS } // tasks count days
        val power=context.getSystemService(PowerManager::class.java)
        if(power?.isInteractive==false) {
            if(widgets.isNotEmpty() && (store.minutePending() || widgets.any { (_,id) -> store.timedEvents(id).any { needsMinuteTick(it,clock,marginSeconds=90) } })) {
                store.setMinutePending(true)
                setRefreshAlarm(context,nextMinute(clock))
            } else {
                schedule(context,clock)
            }
            return false
        }
        if(store.minutePending()) {
            widgets.forEach { (preset,id) -> update(context,id,preset,"Nhịp phút",log=false) }
            store.setMinutePending(false)
        } else {
            widgets.forEach { (preset,id) ->
                if(store.timedEvents(id).any { needsMinuteTick(it,clock,marginSeconds=90) }) {
                    update(context,id,preset,"Nhịp phút",log=false)
                }
            }
        }
        schedule(context,clock)
        return false
    }
    /** Tests draw the very views they were handed. */
    internal var keepDrawn=false
    /** Per-widget render signature cache: skips redundant bitmap redraws when displayed data is identical (BUG-102). */
    private val lastRendered=java.util.concurrent.ConcurrentHashMap<Pair<Int,Int>,RenderSignature>()
    internal fun clearRenderCache(id:Int?=null) {
        if(id==null) lastRendered.clear()
        else lastRendered.keys.removeIf { it.second==id }
    }
    /**
     * Only background/automatic triggers may skip an identical redraw. Foreground/system triggers
     * ("Mở ứng dụng", "Cập nhật", "Định kỳ / thêm widget", "Làm mới thủ công", etc.) always re-bind
     * RemoteViews so a widget recovers immediately if the launcher was cleared while our process stayed alive.
     */
    private fun canSkipRedraw(reason:String,newOptions:Bundle?):Boolean =
        newOptions==null && reason in setOf("Nhịp phút","Đồng bộ lịch","Thời tiết","Đổi trời","Nhắc sự kiện","Việc cần làm","Đổi nền app")

    private data class TaskRowKey(val eventId:Long,val eventTitle:String,val item:CheckItem,val day:LocalDate,val time:java.time.LocalTime?,val passed:Boolean)
    private data class EventTimeKey(
        val value:String,val unit:String,val past:Boolean,val ends:Long?,val rest:String,
        val signedDays:Long,val progressBucket:Int,val minuteBucket:Long
    )
    private data class RenderSignature(
        val preset:WidgetPreset,
        val sizes:List<Pair<Float,Float>>,
        val density:Float,
        val densityDpi:Int,
        val launcherScale:Float,
        val orientation:Int,
        val config:WidgetConfig,
        val shownTheme:AppTheme,
        val resolvedAppTheme:AppTheme,
        val resolvedWidgetTheme:WidgetTheme,
        val legacyLight:Boolean,
        val widgetGlass:Int,
        val wallpaperColors:List<Int>,
        val language:String,
        val localeTag:String,
        val is24Hour:Boolean,
        val fontScale:Float,
        val fontWeightAdjustment:Int,
        val longUnit:CountUnit?,
        val autoUnits:Boolean,
        val weatherConfig:Weather.Config,
        val weatherFetched:Long,
        val zoneId:String,
        val epochDay:Long,
        val events:List<Event>,
        val ownHasChecklist:Boolean,
        val taskRows:List<TaskRowKey>,
        val counts:List<EventTimeKey>
    )

    private fun wallpaperColorsKey(context:Context,config:WidgetConfig,store:EventStore):List<Int> {
        if(Build.VERSION.SDK_INT<27 || !config.theme.poster || config.liquid<=0 || store.widgetGlass()<=0) return emptyList()
        return runCatching {
            android.app.WallpaperManager.getInstance(context).getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)
                ?.let { listOfNotNull(it.primaryColor,it.secondaryColor,it.tertiaryColor).map { c -> c.toArgb() } }
                ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun renderSignature(
        context:Context,preset:WidgetPreset,own:List<Event>,events:List<Event>,
        sizes:List<SizeF>,config:WidgetConfig,store:EventStore,clock:Clock
    ):RenderSignature {
        val cfg=context.resources.configuration
        val dm=context.resources.displayMetrics
        val today=LocalDate.now(clock)
        val nowTime=java.time.LocalTime.now(clock)
        val taskRows=if(preset==WidgetPreset.TASKS) {
            TaskWidget.tasks(own).map { t ->
                val passed=!t.item.done && t.day==today && t.time?.isBefore(nowTime)==true
                TaskRowKey(t.event.id,t.event.title,t.item,t.day,t.time,passed)
            }
        } else emptyList()
        val counts=if(preset==WidgetPreset.TASKS) emptyList() else events.map { e ->
            val pc=WidgetRenderer.posterCount(e,clock)
            val occ=Countdown.occurrence(e,clock)
            val signedDays=if(Countdown.under(e,clock)!=null) 0L else java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(Countdown.eventClock(e,clock)),occ.date)
            val progressBucket=(Countdown.progress(e,clock)*200f).roundToInt()
            val timed=needsMinuteTick(e,clock,occ) || (e.time!=null && Countdown.inAutoClockWindow(e,clock,occ))
            EventTimeKey(pc.value,pc.unit,pc.past,pc.ends,pc.rest,signedDays,progressBucket,if(timed) clock.millis()/60_000L else 0L)
        }
        return RenderSignature(
            preset=preset,
            sizes=sizes.map { it.width to it.height },
            density=dm.density,
            densityDpi=dm.densityDpi,
            launcherScale=launcherScale(),
            orientation=cfg.orientation,
            config=config,
            shownTheme=store.shownTheme(),
            resolvedAppTheme=ReferenceUi.resolveTheme(context,store.shownTheme()),
            resolvedWidgetTheme=WidgetRenderer.resolvedTheme(config.theme,context),
            legacyLight=store.legacyLight(context),
            widgetGlass=store.widgetGlass(),
            wallpaperColors=wallpaperColorsKey(context,config,store),
            language=store.language(),
            localeTag=Lang.locale.toLanguageTag(),
            is24Hour=android.text.format.DateFormat.is24HourFormat(context),
            fontScale=cfg.fontScale,
            fontWeightAdjustment=if(Build.VERSION.SDK_INT>=31) cfg.fontWeightAdjustment else 0,
            longUnit=store.longUnit(),
            autoUnits=Countdown.autoUnits,
            weatherConfig=Weather.config,
            weatherFetched=Weather.forecast?.fetched ?: 0L,
            zoneId=clock.zone.id,
            epochDay=today.toEpochDay(),
            events=events,
            ownHasChecklist=own.any { it.checklist.isNotEmpty() },
            taskRows=taskRows,
            counts=counts
        )
    }
    /** Q-170: a widget with a single day lists the open tasks of that day below it, next deadline first. */
    fun withTasks(events:List<Event>,config:WidgetConfig):List<Event> =
        if(config.theme.poster && events.size==1) events+StudyPlan.open(events[0]) else events
    fun update(context:Context,id:Int,preset:WidgetPreset,reason:String,newOptions:Bundle?=null,log:Boolean=true,visible:List<Event>?=null,force:Boolean=false,clock:Clock=Clock.systemDefaultZone()) {
        val manager=AppWidgetManager.getInstance(context)
        val store=EventStore(context)
        val own=store.selectedEvents(id,visible,tasks=preset==WidgetPreset.TASKS)
        val config=store.config(id)
        val events=withTasks(own,config);val tasks=events.size>own.size
        val resolved=resolveSizes(context,id,preset,newOptions)
        val sizes=resolved.sizes
        val cacheKey=System.identityHashCode(manager) to id
        val sig=renderSignature(context,preset,own,events,sizes,config,store,clock)
        if(!force && canSkipRedraw(reason,newOptions) && lastRendered[cacheKey]==sig) return
        val edit=Intent(context,WidgetConfigureActivity::class.java).apply {
            data=android.net.Uri.parse("ngayden://widget/$id/configure")
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)
        }
        val configure=PendingIntent.getActivity(context,id,edit,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Widget taps land on the app's own list, never on top of whatever screen was left open.
        val showEvents=Intent(context,MainActivity::class.java)
            .setData(android.net.Uri.parse("ngayden://widget/$id/events"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val openEvents=PendingIntent.getActivity(context,id,showEvents,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun eventTap(event:Event):PendingIntent {
            val task=tasks && event.title!=own[0].title
            val intent=Intent(context,MainActivity::class.java)
                .setData(android.net.Uri.parse("ngayden://widget/$id/event/${event.id}"+(if(task) "/tasks" else "")))
                .putExtra("event_id",event.id).putExtra("tasks",task)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(context,id,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        // Cap the complete responsive RemoteViews payload as well as every individual bitmap (< 1.5 screen).
        val pixelBudget=pixelBudget(sizes.size,context)
        val drawn=mutableListOf<android.graphics.Bitmap>()
        fun view(size:SizeF):RemoteViews {
            if(preset==WidgetPreset.TASKS) return TaskWidget.view(context,id,own,size,config,pixelBudget,drawn)
            val plan=WidgetRenderer.plan(events,size.width,size.height,config,context)
            val slots=plan.slots
            fun RemoteViews.bindImage(image:Int) {
                removeAllViews(R.id.widget_rows)
                val density=hostDensity(context.resources.displayMetrics.density,slotScale(size.height))
                val bitmap=WidgetRenderer.render(events,size.width,size.height,config,context,maxPixels=pixelBudget) { item ->
                    val child=RemoteViews(context.packageName,if(item.alignRight) R.layout.widget_clock_end else R.layout.widget_clock)
                    val b=RectF(item.box)
                    if(item.alignRight) b.offset(-1f,0f) // the spare dp goes to the side the text does not touch
                    child.setViewPadding(R.id.clock_host,(b.left*density).roundToInt(),(b.top*density).roundToInt(),
                        ((size.width-b.right)*density).roundToInt(),((size.height-b.bottom)*density).roundToInt())
                    child.setTextColor(R.id.widget_clock,item.ink.color)
                    child.setTextViewTextSize(R.id.widget_clock,TypedValue.COMPLEX_UNIT_PX,item.ink.textSize*density)
                    child.setChronometerCountDown(R.id.widget_clock,true)
                    val base=android.os.SystemClock.elapsedRealtime()+requireNotNull(item.deadline)-System.currentTimeMillis()
                    child.setChronometer(R.id.widget_clock,base,null,true)
                    addView(R.id.widget_rows,child)
                }
                setImageViewBitmap(image,bitmap);drawn+=bitmap
            }
            if(slots.size<=1 && plan.footer==null) return RemoteViews(context.packageName,R.layout.widget_countdown).apply {
                fitContent(this,size)
                bindImage(R.id.widget_image)
                val displayed = slots.firstOrNull()?.event
                val displayedTap=if(displayed==null || config.tapToConfigure) configure else eventTap(displayed)
                val description=displayed?.let { Countdown.describe(it) } ?: tr("Chạm để cấu hình widget")
                setContentDescription(R.id.widget_image,description+if(plan.style !in setOf(WidgetStyle.SINGLE,WidgetStyle.RING,WidgetStyle.MINIMAL) && plan.hidden>0) tr(if(tasks) ". Còn %s việc" else ". Còn %s sự kiện",plan.hidden) else "")
                setOnClickPendingIntent(R.id.widget_image,displayedTap)
            }
            return RemoteViews(context.packageName,R.layout.widget_overlay).apply {
                fitContent(this,size)
                // One combined bitmap guarantees identical preview/native clipping and shared artwork.
                bindImage(R.id.widget_background)
                setContentDescription(R.id.widget_root,tr("Cấu hình widget"))
                setOnClickPendingIntent(R.id.widget_root,configure)
                val density=hostDensity(context.resources.displayMetrics.density,slotScale(size.height))
                fun target(bounds:RectF,label:String,action:PendingIntent) {
                    val child=RemoteViews(context.packageName,R.layout.widget_overlay_cell)
                    child.setViewPadding(R.id.widget_cell_host,(bounds.left*density).roundToInt(),(bounds.top*density).roundToInt(),
                        ((size.width-bounds.right)*density).roundToInt(),((size.height-bounds.bottom)*density).roundToInt())
                    child.setImageViewResource(R.id.widget_cell_image,android.R.color.transparent)
                    child.setContentDescription(R.id.widget_cell_image,label)
                    child.setOnClickPendingIntent(R.id.widget_cell_image,action)
                    addView(R.id.widget_rows,child)
                }
                slots.forEachIndexed { i,slot ->
                    // Rows of a list touch each other, so a tap between two never lands on the widget settings.
                    val bottom=if(plan.style==WidgetStyle.LIST && plan.scene==null) slots.getOrNull(i+1)?.y ?: plan.footer?.top ?: size.height else slot.y+slot.h
                    target(RectF(slot.x,slot.y,slot.x+slot.w,bottom),Countdown.describe(slot.event),
                        if(config.tapToConfigure) configure else eventTap(slot.event))
                }
                plan.footer?.let { target(it,tr("Còn %s sự kiện. Mở danh sách.",plan.hidden),if(config.tapToConfigure) configure else openEvents) }
            }
        }
        val rendered=if(Build.VERSION.SDK_INT>=31 && sizes.size>1) {
            RemoteViews(sizes.associate { val k=slotScale(it.height);SizeF(it.width/k,it.height/k) to view(it) })
        } else if(sizes.size>1) RemoteViews(view(sizes[1]),view(sizes[0])) else view(sizes.first())
        manager.updateAppWidget(id,rendered)
        lastRendered[cacheKey]=sig
        if(!keepDrawn) drawn.forEach { it.recycle() } // the launcher has its own copy; a dozen widgets held 60 MB until the next collection
        if(log) {
            val timestamp=ZonedDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM HH:mm:ss z"))
            store.log(id,"$timestamp · $reason\n${sizes.joinToString { "${it.width.toInt()}×${it.height.toInt()} dp" }}")
        }
    }

    internal fun fitContent(views:RemoteViews,size:SizeF) {
        if(Build.VERSION.SDK_INT>=31) {
            val k=slotScale(size.height)
            views.setViewLayoutWidth(R.id.widget_content,size.width/k,TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(R.id.widget_content,size.height/k,TypedValue.COMPLEX_UNIT_DIP)
        }
    }

    /**
     * BUG-63: ColorOS lays its home screen out at the factory density, whatever display size the phone is set to. A slot it calls 264 dp
     * wide can be 198 dp for the rest of the phone, so texts came out a quarter too small and taps landed on another row.
     * How many real dp one dp of the launcher is worth.
     */
    internal fun launcherScale(colorOs:Boolean=isColorOs(),factory:Int=android.util.DisplayMetrics.DENSITY_DEVICE_STABLE,
        current:Int=android.content.res.Resources.getSystem().displayMetrics.densityDpi):Float =
        if(!colorOs || factory<=0 || current<=0) 1f else (factory.toFloat()/current).coerceIn(.6f,1.6f)

    /**
     * BUG-113: a widget one row high is the exception. ColorOS 16 reports it in real dp (120, 188, 256 × 73 on Find X5 Pro at 640 dpi) and does not
     * shrink it. Two rows are never below 88 real dp, so the height tells them apart, in the numbers of the launcher as well as in ours.
     */
    internal fun slotScale(heightDp:Float,scale:Float=launcherScale())=if(scale<1f && heightDp<82f) 1f else scale

    /** Pixels the launcher lays out for one real dp: it draws the widget at its own size and then shrinks the whole of it, so what is placed in pixels has to grow first (BUG-72). */
    internal fun hostDensity(density:Float,scale:Float=launcherScale())=density/scale

    private data class ResolvedSizes(val sizes:List<SizeF>,val exact:Boolean)
    private data class ObservedSizes(val observed:ResolvedSizes,val liveSnapshot:List<SizeF>?)

    private fun exactSizes(options:Bundle):List<SizeF> {
        if(Build.VERSION.SDK_INT<31) return emptyList()
        @Suppress("DEPRECATION")
        val supplied=options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        return supplied.orEmpty()
            .filter { it.width in 40f..1200f && it.height in 30f..1400f }
            .map { val k=slotScale(it.height);WidgetRenderer.normalizeSize(it.width*k,it.height*k) }.distinct().take(16)
    }

    // shortcut: falls back to preset 72dp-cell estimate when launcher omits all size options; upgrade once host reports real dimensions.
    private fun defaultSize(preset:WidgetPreset)=WidgetRenderer.normalizeSize((preset.columns*72-16).toFloat(),(preset.rows*72-16).toFloat())

    private fun rawSizes(options:Bundle):ResolvedSizes? {
        val exact=exactSizes(options)
        if(exact.isNotEmpty()) return ResolvedSizes(exact,exact=true)
        val minWidth=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,0)
        val maxHeight=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,0)
        val maxWidth=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,0)
        val minHeight=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,0)
        val minW=minWidth.takeIf { it>0 } ?: maxWidth.takeIf { it>0 } ?: 0
        val maxW=maxWidth.takeIf { it>0 } ?: minW
        val minH=minHeight.takeIf { it>0 } ?: maxHeight.takeIf { it>0 } ?: 0
        val maxH=maxHeight.takeIf { it>0 } ?: minH
        if(minW<=0 || minH<=0) return null
        val candidates=if(Build.VERSION.SDK_INT>=31) {
            listOf(minW to minH,minW to maxH,maxW to minH,maxW to maxH)
        } else {
            listOf(minW to maxH,maxW to minH)
        }.map { (w,h) -> val k=slotScale(h.toFloat());WidgetRenderer.normalizeSize(w*k,h*k) }.distinct()
        return ResolvedSizes(candidates,exact=false)
    }

    private fun encodeSizeList(sizes:List<SizeF>)=JSONArray().apply {
        sizes.forEach { put(JSONArray().put(it.width.toDouble()).put(it.height.toDouble())) }
    }
    private fun decodeSizeList(array:JSONArray?):List<SizeF> = if(array==null) emptyList() else (0 until array.length()).mapNotNull { i ->
        val pair=array.optJSONArray(i) ?: return@mapNotNull null
        if(pair.length()<2) null else WidgetRenderer.normalizeSize(pair.optDouble(0).toFloat(),pair.optDouble(1).toFloat())
    }
    private fun readObserved(store:EventStore,id:Int):ObservedSizes? = runCatching {
        val raw=store.widgetSizesJson(id) ?: return null
        val json=JSONObject(raw)
        val sizes=decodeSizeList(json.optJSONArray("sizes"))
        if(sizes.isEmpty()) return null
        val live=if(json.has("live")) decodeSizeList(json.optJSONArray("live")) else null
        ObservedSizes(ResolvedSizes(sizes,json.optBoolean("exact",false)),live)
    }.getOrNull()

    private fun resolveSizes(context:Context,id:Int,preset:WidgetPreset,newOptions:Bundle?=null):ResolvedSizes {
        val manager=AppWidgetManager.getInstance(context)
        val store=EventStore(context)
        val live=rawSizes(manager.getAppWidgetOptions(id))
        val incoming=newOptions?.let { rawSizes(it) }
        if(incoming!=null) {
            val payload=JSONObject().put("exact",incoming.exact).put("sizes",encodeSizeList(incoming.sizes))
            live?.let { payload.put("live",encodeSizeList(it.sizes)) }
            store.setWidgetSizesJson(id,payload.toString())
            return incoming
        }
        val cached=readObserved(store,id)
        if(live!=null && cached!=null && live.sizes!=cached.liveSnapshot) return live
        if(cached!=null) return cached.observed
        return live ?: ResolvedSizes(listOf(defaultSize(preset)),exact=false)
    }

    fun sizes(options:Bundle,preset:WidgetPreset):List<SizeF> = rawSizes(options)?.sizes ?: listOf(defaultSize(preset))

    private fun pickSize(context:Context,resolved:ResolvedSizes):SizeF {
        val sizes=resolved.sizes
        val resources=context.resources
        val landscape=resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
        if(!resolved.exact) {
            if(Build.VERSION.SDK_INT<31) return if(landscape) sizes.last() else sizes.first()
            // shortcut: ColorOS omits OPTION_APPWIDGET_SIZES and usually gives a slot near minHeight, so preview picks minW×minH in portrait; upgrade when launchers report exact sizes.
            return sizes.minWithOrNull(
                if(landscape) compareBy<SizeF> { it.height }.thenByDescending { it.width }
                else compareBy<SizeF> { it.height }.thenBy { it.width }
            ) ?: sizes.first()
        }
        val screenWidth=resources.configuration.screenWidthDp
        val screenHeight=resources.configuration.screenHeightDp
        return sizes.filter { it.width<=screenWidth && it.height<=screenHeight }
            .let { fits -> if(landscape) fits.maxByOrNull { it.width } else fits.maxByOrNull { it.height } }
            ?: sizes.first()
    }

    fun currentSize(context:Context,id:Int,preset:WidgetPreset):SizeF =
        pickSize(context,resolveSizes(context,id,preset))

    private fun isColorOs():Boolean =
        Build.MANUFACTURER.orEmpty().lowercase(java.util.Locale.ROOT) in setOf("oppo","realme","oneplus")

    // Between the sizes measured on Find X9 Pro and Find X5 Pro for 1 to 5 columns and 1 to 6 rows.
    private val COLOR_OS_WIDTHS=floatArrayOf(75f,138.5f,255f,350f)
    private val COLOR_OS_HEIGHTS=floatArrayOf(98f,195f,264f,365f,450f)
    fun cells(widthDp:Float,heightDp:Float,colorOs:Boolean=isColorOs()):Pair<Int,Int> = if(colorOs) {
        // Small widgets are drawn smaller there, in line with the icons, so an even grid counts them short (BUG-65).
        (if(heightDp in 60f..98f) ((widthDp+16f)/68f).roundToInt().coerceIn(1,5) else 1+COLOR_OS_WIDTHS.count { widthDp>it }) to 1+COLOR_OS_HEIGHTS.count { heightDp>it }
    } else {
        ((widthDp+15f)/100f).roundToInt().coerceIn(1,6) to ((heightDp+12f)/112f).roundToInt().coerceIn(1,8)
    }

    // shortcut: launchers do not expose spans; cells are estimated from measured dp (ColorOS 17 table and Pixel Launcher). Re-measure if a launcher shows wrong cells.
    fun sizeLabel(size:SizeF):String {
        val (cols,rows)=cells(size.width,size.height)
        return tr("%s×%s ô",cols,rows)
    }
    internal fun needsMinuteTick(
        event:Event,
        clock:Clock=Clock.systemDefaultZone(),
        occ:Occurrence=Countdown.occurrence(event,clock),
        marginSeconds:Long=0
    ):Boolean = Countdown.under(event,clock)==null && when(event.display) {
        DisplayMode.LIVE -> true
        DisplayMode.CUSTOM -> event.units.any { it in SUBDAY_UNITS }
        DisplayMode.AUTO -> Countdown.inAutoClockWindow(event,clock,occ,marginSeconds)
        else -> false
    }
    internal fun nextMinute(clock:Clock):Long = (clock.millis()/60000+1)*60000
    fun nextRefresh(events:List<Event>,clock:Clock=Clock.systemDefaultZone()):Long {
        // Tick per minute only while a counter actually shows hours/minutes; wake AUTO counters right as they enter or leave the 24h clock window.
        val nowMs=clock.millis()
        val minute=nextMinute(clock)
        var next=events.fold(Countdown.nextMidnight(clock)) { acc, event ->
            minOf(acc, Countdown.nextMidnight(Countdown.eventClock(event, clock)))
        }
        for(event in events) {
            val occ=Countdown.occurrence(event,clock)
            if(needsMinuteTick(event,clock,occ)) next=minOf(next,minute)
            if(event.display==DisplayMode.AUTO) {
                if(Countdown.inAutoClockWindow(event,clock,occ)) {
                    val exit=occ.instant.plusSeconds(86400).toEpochMilli()
                    if(exit>nowMs) next=minOf(next,exit)
                } else {
                    val enter=occ.instant.minusSeconds(86400).toEpochMilli()
                    if(enter>nowMs) next=minOf(next,enter)
                    else if(enter==nowMs) next=minOf(next,minute)
                }
            }
        }
        return next
    }
    private fun setRefreshAlarm(context:Context,triggerAtMs:Long?) {
        val alarms=context.getSystemService(AlarmManager::class.java)
        val intent=Intent(context,RefreshReceiver::class.java).setAction(ACTION_REFRESH)
        val pending=PendingIntent.getBroadcast(context,401,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // RTC is non-wakeup and inexact. Android may defer refresh during idle; no seconds promise.
        if(triggerAtMs==null) alarms.cancel(pending) else alarms.set(AlarmManager.RTC,triggerAtMs,pending)
    }
    fun schedule(context:Context,clock:Clock=Clock.systemDefaultZone(),widgets:List<Pair<WidgetPreset,Int>> = active(context),visible:List<Event>?=null) {
        if(widgets.isEmpty()) setRefreshAlarm(context,null)
        else {
            val store=EventStore(context)
            val all=visible ?: store.events().filter { Countdown.visible(it) }
            val next=nextRefresh(widgets.flatMap { if(it.first==WidgetPreset.TASKS) emptyList() else store.timedEvents(it.second,all) },clock)
            setRefreshAlarm(context,minOf(next,Weather.nextChange(clock.instant()) ?: next))
        }
    }
}

open class BaseWidgetProvider:AppWidgetProvider() {
    private fun preset() = WidgetPreset.entries.first { it.provider==javaClass }
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray) {
        WidgetEngine.paint(this) {
            ids.forEach { WidgetEngine.update(context,it,preset(),"Định kỳ / thêm widget") }
            WidgetEngine.schedule(context)
        }
    }
    override fun onAppWidgetOptionsChanged(context:Context,manager:AppWidgetManager,id:Int,options:Bundle) {
        WidgetEngine.paint(this) { WidgetEngine.update(context,id,preset(),"Đổi kích thước",options) }
    }
    // In line behind a drawing that may still be on its way, so nothing of a removed widget is written back.
    override fun onDeleted(context:Context,ids:IntArray) { WidgetEngine.paint(this) { ids.forEach { WidgetEngine.clearRenderCache(it);EventStore(context).deleteWidget(it) } } }
    override fun onDisabled(context:Context) { WidgetEngine.paint(this) { WidgetEngine.schedule(context) } }
    override fun onRestored(context:Context,oldIds:IntArray,newIds:IntArray) {
        val store=EventStore(context)
        oldIds.zip(newIds).forEach { (old,new) -> store.setConfig(new,store.config(old));store.deleteWidget(old) }
        WidgetEngine.paint(this) {
            newIds.forEach { WidgetEngine.update(context,it,preset(),"Khôi phục widget") }
            WidgetEngine.schedule(context)
        }
    }
}
class Widget2x2:BaseWidgetProvider()
class Widget2x1:BaseWidgetProvider()
class Widget2x4:BaseWidgetProvider()
class Widget3x2:BaseWidgetProvider()
class Widget3x1:BaseWidgetProvider()
class Widget3x3:BaseWidgetProvider()
class Widget3x4:BaseWidgetProvider()
class Widget4x4:BaseWidgetProvider()
class WidgetTasks:BaseWidgetProvider()

class RefreshReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action==TaskWidget.ACTION_TICK) { TaskWidget.tick(context,intent);return }
        WidgetEngine.paint(this) {
            if(intent.action==WidgetEngine.ACTION_REFRESH) {
                if(WidgetEngine.refreshDue(context)) {
                    ReminderScheduler.reschedule(context)
                    CalendarSync.syncAndWait(context,"Đổi ngày")
                }
            } else {
                WidgetEngine.refreshAll(context,when(intent.action) {
                    Intent.ACTION_BOOT_COMPLETED -> "Khởi động máy"
                    Intent.ACTION_TIMEZONE_CHANGED -> "Đổi múi giờ"
                    Intent.ACTION_TIME_CHANGED -> "Đổi giờ"
                    Intent.ACTION_MY_PACKAGE_REPLACED -> "Cập nhật APK"
                    else -> "Đổi ngày"
                })
                ReminderScheduler.reschedule(context)
            }
        }
    }
}
