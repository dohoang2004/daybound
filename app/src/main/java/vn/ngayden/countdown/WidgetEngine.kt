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
    LARGE_TALL(3,4,Widget3x4::class.java), DASHBOARD(4,4,Widget4x4::class.java);
    val label: String get() = "${columns}×${rows}"
}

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
    internal fun pixelBudget(sizeCount:Int):Int {
        val count=sizeCount.coerceAtLeast(1)
        val maxSingle=if(DeviceTier.low) WidgetRenderer.MAX_BITMAP_PIXELS/2 else WidgetRenderer.MAX_BITMAP_PIXELS
        val maxRemote=if(DeviceTier.low) MAX_REMOTE_BITMAP_PIXELS/2 else MAX_REMOTE_BITMAP_PIXELS
        return minOf(maxSingle,maxRemote/count)
    }

    fun refreshAll(context: Context, reason: String = "Cập nhật", clock: Clock = Clock.systemDefaultZone()) {
        val store=EventStore(context)
        store.processExpired(clock)
        val widgets=active(context)
        val visible=if(widgets.isEmpty()) emptyList() else store.events().filter { Countdown.visible(it) }
        widgets.forEach { (preset,id) -> update(context,id,preset,reason,visible=visible) }
        store.markFullRefreshDay(LocalDate.now(clock).toEpochDay())
        store.setMinutePending(false)
        schedule(context,clock,widgets,visible)
    }
    /** Refresh only widgets that actually change per minute, or all widgets on a new day. Returns true on a full refresh. */
    fun refreshDue(context: Context, clock: Clock = Clock.systemDefaultZone()): Boolean {
        val store=EventStore(context)
        val today=LocalDate.now(clock).toEpochDay()
        if(today!=store.lastFullRefreshDay()) {
            refreshAll(context,"Đổi ngày",clock)
            return true
        }
        val widgets=active(context)
        val power=context.getSystemService(PowerManager::class.java)
        if(power?.isInteractive==false) {
            if(widgets.isNotEmpty() && (store.minutePending() || widgets.any { (_,id) -> store.selectedEvents(id).any { needsMinuteTick(it,clock,marginSeconds=90) } })) {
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
                if(store.selectedEvents(id).any { needsMinuteTick(it,clock,marginSeconds=90) }) {
                    update(context,id,preset,"Nhịp phút",log=false)
                }
            }
        }
        schedule(context,clock)
        return false
    }
    fun update(context:Context,id:Int,preset:WidgetPreset,reason:String,newOptions:Bundle?=null,log:Boolean=true,visible:List<Event>?=null) {
        val manager=AppWidgetManager.getInstance(context)
        val store=EventStore(context)
        val events=store.selectedEvents(id,visible)
        val resolved=resolveSizes(context,id,preset,newOptions)
        val sizes=resolved.sizes
        val config=store.config(id)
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
            val intent=Intent(context,MainActivity::class.java)
                .setData(android.net.Uri.parse("ngayden://widget/$id/event/${event.id}"))
                .putExtra("event_id",event.id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(context,id,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        // Cap the complete responsive RemoteViews payload as well as every individual bitmap.
        val pixelBudget=pixelBudget(sizes.size)
        fun view(size:SizeF):RemoteViews {
            val plan=WidgetRenderer.plan(events,size.width,size.height,config,context)
            val slots=plan.slots
            if(slots.size<=1) return RemoteViews(context.packageName,R.layout.widget_countdown).apply {
                fitContent(size)
                setImageViewBitmap(R.id.widget_image,WidgetRenderer.render(events,size.width,size.height,config,context,maxPixels=pixelBudget))
                val displayed = slots.firstOrNull()?.event
                val displayedTap=if(displayed==null || config.tapToConfigure) configure else eventTap(displayed)
                val description=displayed?.let { Countdown.describe(it) } ?: tr("Chạm để cấu hình widget")
                setContentDescription(R.id.widget_image,description+if(plan.style !in setOf(WidgetStyle.SINGLE,WidgetStyle.RING,WidgetStyle.MINIMAL) && plan.hidden>0) tr(". Còn %s sự kiện",plan.hidden) else "")
                setOnClickPendingIntent(R.id.widget_image,displayedTap)
            }
            return RemoteViews(context.packageName,R.layout.widget_overlay).apply {
                fitContent(size)
                // One combined bitmap guarantees identical preview/native clipping and shared artwork.
                setImageViewBitmap(R.id.widget_background,WidgetRenderer.render(events,size.width,size.height,config,context,maxPixels=pixelBudget))
                setContentDescription(R.id.widget_root,tr("Cấu hình widget"))
                setOnClickPendingIntent(R.id.widget_root,configure)
                removeAllViews(R.id.widget_rows)
                val density=context.resources.displayMetrics.density
                fun target(bounds:RectF,label:String,action:PendingIntent) {
                    val child=RemoteViews(context.packageName,R.layout.widget_overlay_cell)
                    child.setViewPadding(R.id.widget_cell_host,(bounds.left*density).roundToInt(),(bounds.top*density).roundToInt(),
                        ((size.width-bounds.right)*density).roundToInt(),((size.height-bounds.bottom)*density).roundToInt())
                    child.setImageViewResource(R.id.widget_cell_image,android.R.color.transparent)
                    child.setContentDescription(R.id.widget_cell_image,label)
                    child.setOnClickPendingIntent(R.id.widget_cell_image,action)
                    addView(R.id.widget_rows,child)
                }
                slots.forEach { slot ->
                    target(RectF(slot.x,slot.y,slot.x+slot.w,slot.y+slot.h),Countdown.describe(slot.event),
                        if(config.tapToConfigure) configure else eventTap(slot.event))
                }
                plan.footer?.let { target(it,tr("Còn %s sự kiện. Mở danh sách.",plan.hidden),if(config.tapToConfigure) configure else openEvents) }
            }
        }
        val rendered=if(Build.VERSION.SDK_INT>=31 && sizes.size>1) {
            RemoteViews(sizes.associateWith { view(it) })
        } else if(sizes.size>1) RemoteViews(view(sizes[1]),view(sizes[0])) else view(sizes.first())
        manager.updateAppWidget(id,rendered)
        if(log) {
            val timestamp=ZonedDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM HH:mm:ss z"))
            store.log(id,"$timestamp · $reason\n${sizes.joinToString { "${it.width.toInt()}×${it.height.toInt()} dp" }}")
        }
    }

    private fun RemoteViews.fitContent(size:SizeF) {
        if(Build.VERSION.SDK_INT>=31) {
            setViewLayoutWidth(R.id.widget_content,size.width,TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutHeight(R.id.widget_content,size.height,TypedValue.COMPLEX_UNIT_DIP)
        }
    }

    private data class ResolvedSizes(val sizes:List<SizeF>,val exact:Boolean)
    private data class ObservedSizes(val observed:ResolvedSizes,val liveSnapshot:List<SizeF>?)

    private fun exactSizes(options:Bundle):List<SizeF> {
        if(Build.VERSION.SDK_INT<31) return emptyList()
        @Suppress("DEPRECATION")
        val supplied=options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        return supplied.orEmpty()
            .filter { it.width in 40f..1200f && it.height in 30f..1400f }
            .map { WidgetRenderer.normalizeSize(it.width,it.height) }.distinct().take(16)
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
        }.map { (w,h) -> WidgetRenderer.normalizeSize(w.toFloat(),h.toFloat()) }.distinct()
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

    fun cells(widthDp:Float,heightDp:Float,colorOs:Boolean=isColorOs()):Pair<Int,Int> = if(colorOs) {
        ((widthDp+16f)/80f).roundToInt().coerceIn(1,5) to ((heightDp+16f)/88f).roundToInt().coerceIn(1,6)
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
    ):Boolean = when(event.display) {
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
            setRefreshAlarm(context,nextRefresh(widgets.flatMap { store.selectedEvents(it.second,all) },clock))
        }
    }
}

open class BaseWidgetProvider:AppWidgetProvider() {
    private fun preset() = WidgetPreset.entries.first { it.provider==javaClass }
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray) {
        ids.forEach { WidgetEngine.update(context,it,preset(),"Định kỳ / thêm widget") }
        WidgetEngine.schedule(context)
    }
    override fun onAppWidgetOptionsChanged(context:Context,manager:AppWidgetManager,id:Int,options:Bundle) {
        WidgetEngine.update(context,id,preset(),"Đổi kích thước",options)
    }
    override fun onDeleted(context:Context,ids:IntArray) { ids.forEach { EventStore(context).deleteWidget(it) } }
    override fun onDisabled(context:Context) { WidgetEngine.schedule(context) }
    override fun onRestored(context:Context,oldIds:IntArray,newIds:IntArray) {
        val store=EventStore(context)
        oldIds.zip(newIds).forEach { (old,new) -> store.setConfig(new,store.config(old));store.deleteWidget(old) }
        newIds.forEach { WidgetEngine.update(context,it,preset(),"Khôi phục widget") }
        WidgetEngine.schedule(context)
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

class RefreshReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action==WidgetEngine.ACTION_REFRESH) {
            if(WidgetEngine.refreshDue(context)) ReminderScheduler.reschedule(context)
            return
        }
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
