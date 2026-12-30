package vn.ngayden.countdown

import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalTime
import kotlinx.datetime.toKotlinTimeZone
import vn.ngayden.core.AfterPolicy as CoreAfterPolicy
import vn.ngayden.core.CountUnit as CoreCountUnit
import vn.ngayden.core.CoreEvent
import vn.ngayden.core.CoreOccurrence
import vn.ngayden.core.CountdownCore
import vn.ngayden.core.DisplayMode as CoreDisplayMode
import vn.ngayden.core.RepeatUnit as CoreRepeatUnit
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.time.ExperimentalTime
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant

enum class RepeatUnit(val vi:String) { NONE("Không lặp"),HOURS("Giờ"),DAYS("Ngày"),WEEKS("Tuần"),MONTHS("Tháng"),YEARS("Năm");val label get()=tr(vi) }
enum class DisplayMode(val vi:String) { AUTO("Tự động"),WEEKS("Tuần + ngày"),MONTHS("Tháng + ngày"),YEARS("Năm + tháng + ngày"),LIVE("Ngày / giờ / phút / giây"),CUSTOM("Đơn vị tùy chọn");val label get()=tr(vi) }
enum class CountUnit(val vi:String) { YEARS("năm"),MONTHS("tháng"),WEEKS("tuần"),DAYS("ngày"),HOURS("giờ"),MINUTES("phút"),SECONDS("giây");val label get()=tr(vi) }
enum class DateStyle(val vi:String,val pattern:String) { SHORT("Ngắn","d/M/yy"),MEDIUM("Tên tháng","d MMM yyyy"),LONG("Đầy đủ","dd.MM.yyyy");val label get()=tr(vi) }
data class CountComponent(val value:Long,val label:String,val text:String=value.toString(),val unit:CountUnit?=null)

enum class AfterPolicy(val vi:String) { COUNT_UP("Đếm tiếp"),FIRST_DAY("Đếm cả ngày đầu"),ZERO("Giữ ở 0"),HIDE("Ẩn khỏi widget"),ARCHIVE("Chuyển vào lưu trữ"),DELETE("Xóa sau hạn");val label get()=tr(vi) }
enum class WidgetStyle(val vi:String) {
    AUTO("Tự động"), SINGLE("Một thẻ"), LIST("Danh sách"), GRID("Lưới"), HERO("Nổi bật"), PAIR("Chia đôi"),
    RING("Vòng tiến độ"), MINIMAL("Tối giản");val label get()=tr(vi)
}
enum class AppTheme(val vi:String) {
    // Keep legacy names and ordinals for preferences written before the two-theme picker.
    @Deprecated("Migrated to DAWN") OLED("Đen OLED"),
    @Deprecated("Migrated to DAWN") GRAY("Xám"),
    @Deprecated("Migrated to RAIN") GLASS("Kính mờ"),
    DAWN("Đêm"), LIGHT("Ngày"), SYSTEM("Theo hệ thống"),RAIN("Mưa");

    val label get()=if(this==LIGHT) tr(vi,1) else tr(vi)

    fun resolve(night:Boolean):AppTheme =
        if(this==LIGHT || (this==SYSTEM && !night)) LIGHT else DAWN

    companion object {
        fun fromSaved(saved:String?):AppTheme=when(saved) {
            LIGHT.name -> LIGHT
            SYSTEM.name -> SYSTEM
            RAIN.name,"GLASS" -> RAIN
            else -> DAWN
        }
    }
}
enum class WidgetTheme(val vi:String) { EVENT("Theo màu sự kiện"),DARK("Cổ điển · bản đầu"),LIGHT("Nền sáng"),AUTO("Theo nền app"),GRAY("Xám"),GLASS("Kính mờ"),CUSTOM("Màu tự chọn"),DAWN("Bình minh"),GLASS_LIGHT("Kính sáng"),NIGHT("Đêm"),DAY("Ngày"),RAIN("Mưa"),LEGACY("Legacy");val label get()=if(this==DAY) tr(vi,1) else tr(vi)
    val poster get()=this==NIGHT || this==DAY || this==RAIN || this==AUTO || this==LEGACY
    /** The landscapes: they show the progress in the sky. */
    val scenic get()=poster && this!=LEGACY }
/** Q-139: widget backgrounds offered in pickers; older ones stay readable for saved widgets but are no longer offered. */
val PICKABLE_WIDGET_THEMES=listOf(WidgetTheme.AUTO,WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN,WidgetTheme.DARK,WidgetTheme.LEGACY)
fun pickableWidgetThemes(current:WidgetTheme)=if(current in PICKABLE_WIDGET_THEMES) PICKABLE_WIDGET_THEMES else PICKABLE_WIDGET_THEMES+current
enum class GlassStyle(val vi:String) { EVEN("Đều"),VIGNETTE("Vignette"),BOTTOM("Đáy"),GRAIN("Hạt");val label get()=tr(vi) }
enum class GlassSheen(val vi:String) { NONE("Không"),SOFT("Dịu"),RIM("Viền sáng");val label get()=tr(vi) }
enum class GradientStyle(val vi:String) { DIAGONAL("Chéo"),VERTICAL("Dọc"),HORIZONTAL("Ngang"),RADIAL("Toả tròn"),SOLID("Màu đơn"),TRI("Ba màu"),MESH("Lưới màu"),AURORA("Cực quang"),SWEEP("Xoay vòng"),STAMP("Tem");val label get()=tr(vi) }
enum class NumberFont(val vi:String) { DEFAULT("Mặc định"),LIGHT("Mảnh"),CONDENSED("Gọn"),SERIF("Có chân"),MONO("Đơn cách"),STAMP("Tem");val label get()=tr(vi) }
enum class WidgetBorder(val vi:String) { NONE("Không"),THIN("Viền mảnh"),STAMP("Mép tem");val label get()=tr(vi) }
enum class ProgressStyle(val vi:String) { NONE("Không"),BAR("Thanh"),CONSTELLATION("Chòm sao");val label get()=tr(vi) }
enum class PhotoFrame(val vi:String) { ROUNDED("Bo góc"),STAMP("Tem");val label get()=tr(vi) }
enum class ShareStyle(val vi:String) { CARD("Thẻ vuông"),STAMP("Tem"),DAWN("Bình minh");val label get()=tr(vi) }
enum class ShareFormat(val vi:String) { SQUARE("Vuông"),STORY("Dọc 9:16");val label get()=tr(vi) }
data class WidgetConfig(
    val ids:List<Long> = emptyList(),
    val style:WidgetStyle=WidgetStyle.AUTO,
    val theme:WidgetTheme=WidgetTheme.EVENT,
    val chronological:Boolean=true,
    val tapToConfigure:Boolean=false,
    val expandToList:Boolean=style==WidgetStyle.SINGLE,
    val glass:Int=55,
    val glassStyle:GlassStyle=GlassStyle.EVEN,
    val glassSheen:GlassSheen=GlassSheen.SOFT,
    val progressBar:ProgressStyle=ProgressStyle.BAR,
    val bgColor:Int=0xFF1C1C1E.toInt(),
    val bgOpacity:Int=100,
    val border:WidgetBorder=WidgetBorder.NONE,
    val numberFont:NumberFont=NumberFont.DEFAULT,
    /** Q-153: 0 without glass, else one of [LiquidGlass.STEPS]. */
    val liquid:Int=0
)

/** [note]: a few words under the task, or nothing (Q-201). */
data class CheckItem(val text:String,val done:Boolean=false,val note:String="",/** Comes back after it is done (Q-232). */ val every:RepeatUnit=RepeatUnit.NONE)

data class Event(
    val id:Long,val title:String,val date:LocalDate,val palette:Int=0,
    val notes:String="",val time:LocalTime?=null,val repeat:RepeatUnit=RepeatUnit.NONE,val interval:Int=1,
    val display:DisplayMode=DisplayMode.AUTO,val extraDates:List<LocalDate> = emptyList(),
    val colorStart:Int?=null,val colorEnd:Int?=null,val textColor:Int=-1,val icon:String="",
    val pattern:Int=0,/** Null: the pattern follows the text colour (Q-228). */ val patternColor:Int?=null,val photo:String="",val todayMessage:String="Hôm nay",
    val after:AfterPolicy=AfterPolicy.COUNT_UP,val archived:Boolean=false,
    val excludedWeekdays:Set<Int> = emptySet(),val excludedDates:Set<LocalDate> = emptySet(),
    /** The year it all began: born, married, first met (BL-29). */ val since:Int?=null,/** Stands first on the home page (BL-30). */ val pinned:Boolean=false,
    val reminders:List<Long> = emptyList(),/** When an all-day event speaks up; null: 9:00 (BL-26). */ val remindAt:LocalTime?=null,val notify:Boolean=false,val startDate:LocalDate=LocalDate.now(),
    val zoneId:String="",val photoAsBackground:Boolean=true,
    val units:Set<CountUnit> = emptySet(),val showDate:Boolean=true,val dateStyle:DateStyle=DateStyle.SHORT,val photoEnabled:Boolean=true,
    val gradientStyle:GradientStyle=GradientStyle.DIAGONAL,val colorMid:Int?=null,
    val photoFrame:PhotoFrame=PhotoFrame.ROUNDED,
    val lunar:Boolean=false,val milestones:Boolean=false,val skipHolidays:Boolean=false,
    val location:String="",val checklist:List<CheckItem> = emptyList(),
    val liveLastDay:Boolean=false,
    /** Days it goes on after [date]; 0 for a single day (BL-38). */ val lasts:Int=0
) {
    val iconText:String get()=if(icon.startsWith(ICON_IMAGE)) "" else icon
    val iconImage:String get()=if(icon.startsWith(ICON_IMAGE)) icon.removePrefix(ICON_IMAGE) else ""
    val chosenScene:String get()=if(photo.startsWith(SCENE_PREFIX)) photo.removePrefix(SCENE_PREFIX) else ""
    val photoFile:String get()=if(photo.startsWith(SCENE_PREFIX)) "" else photo
    companion object {
        const val MAX_TITLE_LENGTH=160
        const val MAX_LOCATION_LENGTH=500
        const val MAX_CHECKLIST_ITEMS=50
        const val MAX_CHECKLIST_ITEM_LENGTH=200
        const val MAX_TASK_NOTE_LENGTH=120
        /** Q-200: the id of [EventStore.inbox]. */
        const val INBOX=-1L
        /** An icon may be an emoji or "img:<file>" pointing at an uploaded image in PhotoStorage. */
        const val ICON_IMAGE="img:"
        /** A manually chosen scene is stored in [photo] as "scene:<NAME>", keeping JSON format unchanged. */
        const val SCENE_PREFIX="scene:"
        fun normalizeTitle(title:String):String=title.trim().take(MAX_TITLE_LENGTH).trimEnd { it.isHighSurrogate() }
        fun normalizeChecklist(items:List<CheckItem>):List<CheckItem> = items
            .mapNotNull { item ->
                val cleaned=item.text.trim().take(MAX_CHECKLIST_ITEM_LENGTH)
                if(cleaned.isEmpty()) null else CheckItem(cleaned,item.done,item.note.trim().take(MAX_TASK_NOTE_LENGTH),item.every)
            }
            .take(MAX_CHECKLIST_ITEMS)
    }
}
data class Occurrence(val date:LocalDate,val instant:Instant,val past:Boolean)
data class CounterText(val number:String,val unit:String,val detail:String="")

internal fun RepeatUnit.toCore():CoreRepeatUnit = when(this) {
    RepeatUnit.NONE -> CoreRepeatUnit.NONE
    RepeatUnit.HOURS -> CoreRepeatUnit.HOURS
    RepeatUnit.DAYS -> CoreRepeatUnit.DAYS
    RepeatUnit.WEEKS -> CoreRepeatUnit.WEEKS
    RepeatUnit.MONTHS -> CoreRepeatUnit.MONTHS
    RepeatUnit.YEARS -> CoreRepeatUnit.YEARS
}

internal fun CoreRepeatUnit.toApp():RepeatUnit = when(this) {
    CoreRepeatUnit.NONE -> RepeatUnit.NONE
    CoreRepeatUnit.HOURS -> RepeatUnit.HOURS
    CoreRepeatUnit.DAYS -> RepeatUnit.DAYS
    CoreRepeatUnit.WEEKS -> RepeatUnit.WEEKS
    CoreRepeatUnit.MONTHS -> RepeatUnit.MONTHS
    CoreRepeatUnit.YEARS -> RepeatUnit.YEARS
}

internal fun DisplayMode.toCore():CoreDisplayMode = when(this) {
    DisplayMode.AUTO -> CoreDisplayMode.AUTO
    DisplayMode.WEEKS -> CoreDisplayMode.WEEKS
    DisplayMode.MONTHS -> CoreDisplayMode.MONTHS
    DisplayMode.YEARS -> CoreDisplayMode.YEARS
    DisplayMode.LIVE -> CoreDisplayMode.LIVE
    DisplayMode.CUSTOM -> CoreDisplayMode.CUSTOM
}

internal fun CountUnit.toCore():CoreCountUnit = when(this) {
    CountUnit.YEARS -> CoreCountUnit.YEARS
    CountUnit.MONTHS -> CoreCountUnit.MONTHS
    CountUnit.WEEKS -> CoreCountUnit.WEEKS
    CountUnit.DAYS -> CoreCountUnit.DAYS
    CountUnit.HOURS -> CoreCountUnit.HOURS
    CountUnit.MINUTES -> CoreCountUnit.MINUTES
    CountUnit.SECONDS -> CoreCountUnit.SECONDS
}

internal fun CoreCountUnit.toApp():CountUnit = when(this) {
    CoreCountUnit.YEARS -> CountUnit.YEARS
    CoreCountUnit.MONTHS -> CountUnit.MONTHS
    CoreCountUnit.WEEKS -> CountUnit.WEEKS
    CoreCountUnit.DAYS -> CountUnit.DAYS
    CoreCountUnit.HOURS -> CountUnit.HOURS
    CoreCountUnit.MINUTES -> CountUnit.MINUTES
    CoreCountUnit.SECONDS -> CountUnit.SECONDS
}

internal fun AfterPolicy.toCore():CoreAfterPolicy = when(this) {
    AfterPolicy.COUNT_UP -> CoreAfterPolicy.COUNT_UP
    AfterPolicy.FIRST_DAY -> CoreAfterPolicy.FIRST_DAY
    AfterPolicy.ZERO -> CoreAfterPolicy.ZERO
    AfterPolicy.HIDE -> CoreAfterPolicy.HIDE
    AfterPolicy.ARCHIVE -> CoreAfterPolicy.ARCHIVE
    AfterPolicy.DELETE -> CoreAfterPolicy.DELETE
}

fun Event.toCore():CoreEvent = CoreEvent(
    id = id,
    date = date.toKotlinLocalDate(),
    time = time?.toKotlinLocalTime(),
    repeat = repeat.toCore(),
    interval = interval,
    display = display.toCore(),
    extraDates = extraDates.map { it.toKotlinLocalDate() },
    after = after.toCore(),
    archived = archived,
    excludedWeekdays = excludedWeekdays,
    excludedDates = excludedDates.mapTo(LinkedHashSet()) { it.toKotlinLocalDate() },
    startDate = startDate.toKotlinLocalDate(),
    zoneId = zoneId,
    units = units.mapTo(LinkedHashSet()) { it.toCore() },
    lunar = lunar,
    skipHolidays = skipHolidays,
    lasts = lasts
)

@OptIn(ExperimentalTime::class)
object Countdown {
    fun daysUntil(target:LocalDate,clock:Clock=Clock.systemDefaultZone()):Long =
        CountdownCore.daysUntil(target.toKotlinLocalDate(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone())
    fun number(days:Long):String = if(days==0L) tr("Hôm nay") else abs(days).toString()
    fun caption(days:Long):String = when { days>0 -> tr("ngày nữa",days);days<0 -> tr("ngày đã qua",-days);else -> tr("Ngày bạn mong đợi") }
    fun dayUnit(event:Event,n:Number):String = if(event.skipHolidays) tr("ngày làm việc",n) else Lang.unit(CountUnit.DAYS,n)
    fun caption(event:Event,days:Long):String = if(event.skipHolidays) when {
        days>0 -> tr("ngày làm việc nữa",days)
        days<0 -> tr("ngày làm việc đã qua",-days)
        else -> tr("Ngày bạn mong đợi")
    } else caption(days)
    fun formatDate(date:LocalDate):String = date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy",Locale.ROOT))
    fun nextMidnight(clock:Clock=Clock.systemDefaultZone()):Long =
        CountdownCore.nextMidnight(clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone())
    fun eventClock(event:Event,clock:Clock):Clock = if(event.zoneId.isBlank()) clock else clock.withZone(runCatching { ZoneId.of(event.zoneId) }.getOrDefault(clock.zone))

    fun occurrence(event:Event,clock:Clock=Clock.systemDefaultZone()):Occurrence {
        val occ=CountdownCore.occurrence(event.toCore(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone())
        return Occurrence(occ.date.toJavaLocalDate(),occ.instant.toJavaInstant(),occ.past)
    }

    /** The first day of what is on now or comes next (BL-38). For a single day: that day, today's included. */
    fun first(event:Event,clock:Clock=Clock.systemDefaultZone()):LocalDate =
        CountdownCore.start(event.toCore(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone()).date.toJavaLocalDate()
    /** The last day of the same stretch. */
    fun last(event:Event,clock:Clock=Clock.systemDefaultZone()):LocalDate = first(event,clock).plusDays(event.lasts.toLong())
    /** Which day of how many, from the first to the last; null before, after, and for a single day. */
    fun under(event:Event,clock:Clock=Clock.systemDefaultZone()):Pair<Int,Int>? {
        if(event.lasts<=0) return null
        val leg=CountdownCore.leg(event.toCore(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone())
        return if(!leg.under) null else (ChronoUnit.DAYS.between(leg.startDate.toJavaLocalDate(),LocalDate.now(eventClock(event,clock))).toInt()+1) to event.lasts+1
    }
    /** What stands in place of a number when there are no days left to count. */
    fun todayWord(event:Event,clock:Clock=Clock.systemDefaultZone()):String = if(under(event,clock)!=null) tr("Ngày cuối") else tr(event.todayMessage.ifBlank { "Hôm nay" })
    /** An event that comes back is over before it does. */
    fun fit(event:Event):Event {
        val every=event.interval.coerceIn(1,999)
        val room=when(event.repeat) {
            RepeatUnit.NONE -> CoreEvent.MAX_LASTS;RepeatUnit.HOURS -> 0;RepeatUnit.DAYS -> every-1;RepeatUnit.WEEKS -> 7*every-1
            RepeatUnit.MONTHS -> 28*every-1;RepeatUnit.YEARS -> 353*every
        }
        return if(event.lasts in 0..minOf(room,CoreEvent.MAX_LASTS)) event else event.copy(lasts=event.lasts.coerceIn(0,minOf(room,CoreEvent.MAX_LASTS)))
    }
    fun progress(event:Event,clock:Clock=Clock.systemDefaultZone()):Float =
        CountdownCore.progress(event.toCore(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone())

    internal fun dotCycleRawDays(event:Event,clock:Clock=Clock.systemDefaultZone()):Int =
        CountdownCore.dotCycleRawDays(event.toCore(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone())

    /** Returns (capped total dots 1..60, elapsed dots 0..total) for the Hạt ngày dot-cycle card. */
    fun dotCycle(event:Event,clock:Clock=Clock.systemDefaultZone()):Pair<Int,Int> =
        CountdownCore.dotCycle(event.toCore(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone())

    fun countedDays(event:Event,clock:Clock=Clock.systemDefaultZone()):Long =
        CountdownCore.countedDays(event.toCore(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone())

    /** Semantic components let small widgets measure values independently of their captions. */
    fun components(event:Event,clock:Clock=Clock.systemDefaultZone(),seconds:Boolean=true):List<CountComponent> =
        CountdownCore.components(event.toCore(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone(),seconds).map { part ->
            val unit=part.unit.toApp()
            val label=if(part.workdayLabel) tr("ngày làm việc",part.value) else Lang.unit(unit,part.value)
            CountComponent(part.value,label,part.text,unit)
        }

    /** True when an AUTO event runs as an hours:minutes clock (within 24h of occurrence, except a date-only event on its own day). */
    fun inAutoClockWindow(
        event:Event,
        clock:Clock=Clock.systemDefaultZone(),
        occ:Occurrence=occurrence(event,clock),
        marginSeconds:Long=0
    ):Boolean = CountdownCore.inAutoClockWindow(
        event.toCore(),
        clock.instant().toKotlinInstant(),
        clock.zone.toKotlinTimeZone(),
        CoreOccurrence(occ.date.toKotlinLocalDate(),occ.instant.toKotlinInstant(),occ.past),
        marginSeconds
    )
    fun displayDate(event:Event,clock:Clock=Clock.systemDefaultZone()):String = occurrence(event,clock).date.format(DateTimeFormatter.ofPattern(event.dateStyle.pattern,Lang.locale))

    fun counter(event:Event,clock:Clock=Clock.systemDefaultZone(),seconds:Boolean=true):CounterText {
        val c=eventClock(event,clock);val occ=occurrence(event,c);val days=countedDays(event,c)
        val rawDays=daysUntil(occ.date,c);val display=if(under(event,c)!=null) DisplayMode.AUTO else event.display
        if(occ.past && event.after==AfterPolicy.ZERO) return CounterText("0",dayUnit(event,0),tr("Đã đến hạn"))
        if(display==DisplayMode.CUSTOM) {
            val parts=components(event,c,seconds)
            if(parts.isEmpty()) return CounterText(tr(event.todayMessage.ifBlank { "Hôm nay" }),tr("Ngày bạn mong đợi"))
            val first=parts.first();val tail=parts.drop(1).joinToString(" · ") { "${it.value} ${it.label}" }
            return CounterText(first.value.toString(),first.label+(if(tail.isEmpty()) "" else " · $tail"),if(occ.past) tr("đã qua") else tr("còn lại"))
        }
        if(display==DisplayMode.LIVE) {
            val duration=Duration.between(c.instant(),occ.instant).seconds
            val t=abs(duration);val d=t/86400;val hour=(t%86400)/3600;val minute=(t%3600)/60;val sec=t%60
            val value=if(seconds) String.format(Locale.ROOT,"%d:%02d:%02d:%02d",d,hour,minute,sec) else String.format(Locale.ROOT,tr("%d ngày %02d:%02d"),d,hour,minute)
            return CounterText(value,(if(duration<0) tr("đã qua · ngày : giờ : phút") else tr("ngày : giờ : phút"))+if(seconds) tr(" : giây") else "")
        }
        if(display==DisplayMode.AUTO) {
            val parts=components(event,c,seconds)
            if(parts.size>1) return CounterText(parts.joinToString(":") { String.format(Locale.ROOT,"%02d",it.value) },
                parts.joinToString(" : ") { it.label }+if(occ.past) tr(" · đã qua") else "")
            if(parts.size==1 && parts[0].unit!=CountUnit.DAYS)
                return CounterText(parts[0].value.toString(),"${parts[0].label} ${if(rawDays<0) tr("đã qua") else tr("còn lại")}")
        }
        if(rawDays==0L) return CounterText(todayWord(event,c),if(event.lasts>0 && under(event,c)!=null) tr("Hôm nay") else tr("Ngày bạn mong đợi"))
        val direction=if(rawDays<0) tr("đã qua") else tr("còn lại")
        return when(display) {
            DisplayMode.WEEKS -> CounterText("${abs(days)/7}","${Lang.unit(CountUnit.WEEKS,abs(days)/7)} · ${abs(days)%7} ${Lang.unit(CountUnit.DAYS,abs(days)%7)} $direction")
            DisplayMode.MONTHS -> {
                val from=minOf(LocalDate.now(c),occ.date);val to=maxOf(LocalDate.now(c),occ.date)
                val months=ChronoUnit.MONTHS.between(from,to);val rest=ChronoUnit.DAYS.between(from.plusMonths(months),to)
                CounterText(months.toString(),"${Lang.unit(CountUnit.MONTHS,months)} · $rest ${Lang.unit(CountUnit.DAYS,rest)} $direction")
            }
            DisplayMode.YEARS -> {
                val from=minOf(LocalDate.now(c),occ.date);val to=maxOf(LocalDate.now(c),occ.date);val p=Period.between(from,to)
                CounterText(p.years.toString(),"${Lang.unit(CountUnit.YEARS,p.years)} · ${p.months} ${Lang.unit(CountUnit.MONTHS,p.months)} · ${p.days} ${Lang.unit(CountUnit.DAYS,p.days)} $direction")
            }
            else -> CounterText(abs(days).toString(),caption(event,if(rawDays<0) -maxOf(1,abs(days)) else maxOf(1,days)))
        }
    }
    /** Q-162: units that far-off days on widgets are told in, chosen in Settings. Loaded by [EventStore.loadUnits]. */
    @Volatile var longUnits:Set<CountUnit> = emptySet()
    /** Q-261: nobody chose a unit, so the widget does: days up to six weeks, weeks up to three months, then months, then years. */
    @Volatile var autoUnits=true
    /** A far-off day in its largest chosen unit, with what remains in words; null while days say it best. */
    fun far(event:Event,clock:Clock=Clock.systemDefaultZone()):Triple<Long,CountUnit,String>? {
        if(autoUnits && event.display==DisplayMode.AUTO) return farAuto(event,clock)
        val units=longUnits+(if(event.display==DisplayMode.WEEKS) setOf(CountUnit.WEEKS) else emptySet())
        if(units.isEmpty() || event.excludedWeekdays.isNotEmpty() || event.excludedDates.isNotEmpty() || event.skipHolidays) return null
        val today=LocalDate.now(eventClock(event,clock));val date=occurrence(event,clock).date
        val from=minOf(today,date);val to=maxOf(today,date);val days=ChronoUnit.DAYS.between(from,to)
        fun rest(n:Long,unit:CountUnit)=if(n>0) "$n ${Lang.unit(unit,n)}" else ""
        val years=ChronoUnit.YEARS.between(from,to);val months=ChronoUnit.MONTHS.between(from,to)
        return when {
            CountUnit.YEARS in units && years>0 -> Triple(years,CountUnit.YEARS,rest(months%12,CountUnit.MONTHS).ifEmpty { rest(ChronoUnit.DAYS.between(from.plusYears(years),to),CountUnit.DAYS) })
            CountUnit.MONTHS in units && months>0 -> Triple(months,CountUnit.MONTHS,rest(ChronoUnit.DAYS.between(from.plusMonths(months),to),CountUnit.DAYS))
            CountUnit.WEEKS in units && days>=(if(event.display==DisplayMode.WEEKS) 7 else 14) -> Triple(days/7,CountUnit.WEEKS,rest(days%7,CountUnit.DAYS))
            else -> null
        }
    }
    private fun farAuto(event:Event,clock:Clock):Triple<Long,CountUnit,String>? {
        // Days that are skipped can only be counted as days.
        if(event.excludedWeekdays.isNotEmpty() || event.excludedDates.isNotEmpty() || event.skipHolidays) return null
        val today=LocalDate.now(eventClock(event,clock));val date=occurrence(event,clock).date;val from=minOf(today,date);val to=maxOf(today,date);val days=ChronoUnit.DAYS.between(from,to)
        fun rest(n:Long,unit:CountUnit)=if(n>0) "$n ${Lang.unit(unit,n)}" else ""
        if(days<=42) return null
        if(ChronoUnit.MONTHS.between(from,to)<3) return Triple(days/7,CountUnit.WEEKS,rest(days%7,CountUnit.DAYS))
        // "3 months 30 days" is four months to anyone; the date stands beside it.
        var months=ChronoUnit.MONTHS.between(from,to);var left=ChronoUnit.DAYS.between(from.plusMonths(months),to)
        if(ChronoUnit.DAYS.between(to,from.plusMonths(months+1))<=3) { months++;left=0 }
        return if(months>=12) Triple(months/12,CountUnit.YEARS,rest(months%12,CountUnit.MONTHS)) else Triple(months,CountUnit.MONTHS,rest(left,CountUnit.DAYS))
    }
    fun eventDate(event:Event,clock:Clock=Clock.systemDefaultZone()):String = formatDate(occurrence(event,clock).date)+(event.time?.let { " · "+it.format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT)) } ?: "")
    fun shortDate(date:LocalDate):String {
        val dow=if(Lang.english) when(date.dayOfWeek) {
            DayOfWeek.MONDAY -> "Mon";DayOfWeek.TUESDAY -> "Tue";DayOfWeek.WEDNESDAY -> "Wed"
            DayOfWeek.THURSDAY -> "Thu";DayOfWeek.FRIDAY -> "Fri";DayOfWeek.SATURDAY -> "Sat";DayOfWeek.SUNDAY -> "Sun"
        } else when(date.dayOfWeek) {
            DayOfWeek.MONDAY -> "T2";DayOfWeek.TUESDAY -> "T3";DayOfWeek.WEDNESDAY -> "T4"
            DayOfWeek.THURSDAY -> "T5";DayOfWeek.FRIDAY -> "T6";DayOfWeek.SATURDAY -> "T7";DayOfWeek.SUNDAY -> "CN"
        }
        return String.format(Locale.ROOT,"%s %02d/%02d",dow,date.dayOfMonth,date.monthValue)
    }
    /** The line with the date of an event that is over. */
    fun passed(date:String)=if(date.isBlank()) tr("Đã qua") else tr("%s · đã qua",date)
    fun shortDateWithYear(date:LocalDate):String = "${shortDate(date)}/${date.year}"
    fun todayHeaderDate(date:LocalDate=LocalDate.now()):String {
        if(Lang.english) return shortDate(date)
        val dow=when(date.dayOfWeek) {
            DayOfWeek.MONDAY -> "Thứ Hai";DayOfWeek.TUESDAY -> "Thứ Ba";DayOfWeek.WEDNESDAY -> "Thứ Tư"
            DayOfWeek.THURSDAY -> "Thứ Năm";DayOfWeek.FRIDAY -> "Thứ Sáu";DayOfWeek.SATURDAY -> "Thứ Bảy";DayOfWeek.SUNDAY -> "Chủ nhật"
        }
        return String.format(Locale.ROOT,"%s %02d/%02d",dow,date.dayOfMonth,date.monthValue)
    }
    private val BIRTHDAYS=listOf("sinh nhật","birthday");private val ANNIVERSARIES=listOf("kỷ niệm","kỉ niệm","cưới","yêu nhau","giỗ","anniversary","wedding")
    private fun named(event:Event,words:List<String>)=event.title.lowercase(Locale.ROOT).let { title -> words.any { it in title } }
    fun isBirthday(event:Event)=event.icon=="🎂" || named(event,BIRTHDAYS)
    /** Yearly days whose years people count. Tết comes every year too, but nobody asks which one it is. */
    fun countsYears(event:Event)=event.repeat==RepeatUnit.YEARS && event.interval<=1 && (event.since!=null || isBirthday(event) || named(event,ANNIVERSARIES))
    /** The year given, or that of a date that was set in the past on purpose. */
    fun sinceYear(event:Event)=event.since ?: event.date.year.takeIf { event.date<event.startDate }
    /** "tròn 60 tuổi", "8 năm"; null when there is nothing to count. */
    fun yearsLine(event:Event,date:LocalDate):String? {
        if(!countsYears(event)) return null
        val years=date.year-(sinceYear(event) ?: return null)
        return if(years !in 1..150) null else if(isBirthday(event)) tr("tròn %s tuổi",years) else tr("%s năm",years)
    }
    fun shortRepeatLabel(event:Event):String = when {
        event.repeat==RepeatUnit.NONE -> ""
        event.interval<=1 -> when(event.repeat) {
            RepeatUnit.HOURS -> tr("mỗi giờ")
            RepeatUnit.DAYS -> tr("mỗi ngày")
            RepeatUnit.WEEKS -> tr("mỗi tuần")
            RepeatUnit.MONTHS -> tr("mỗi tháng")
            RepeatUnit.YEARS -> tr("mỗi năm")
            RepeatUnit.NONE -> ""
        }
        else -> tr("mỗi %s %s",event.interval,Lang.unit(CountUnit.valueOf(event.repeat.name),event.interval))
    }
    fun shortDate(event:Event,clock:Clock=Clock.systemDefaultZone()):String = buildString {
        val under=under(event,clock);val last=if(event.lasts>0) last(event,clock) else null
        val date=if(event.lasts>0) first(event,clock) else occurrence(event,clock).date;val today=LocalDate.now(eventClock(event,clock))
        val word=if(date==today && event.time!=null) tr("Hôm nay") else if(date==today.plusDays(1)) tr("Ngày mai") else null
        if(under!=null && last!=null && last>today) append(if(under.first==1) tr("Ngày đầu, tới %s",shortDate(last)) else tr("Ngày thứ %s, tới %s",under.first,shortDate(last)))
        else append(word ?: shortDate(date))
        if(last!=null && (under==null || last<=today)) append(String.format(Locale.ROOT," – %02d/%02d",last.dayOfMonth,last.monthValue))
        if(under==null) event.time?.let { append(if(word!=null) ", " else " · ");append(it.format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT))) }
        val rep=yearsLine(event,date) ?: shortRepeatLabel(event)
        if(rep.isNotEmpty()) { append(" · ");append(rep) }
    }
    fun checklistBadge(event:Event,clock:Clock=Clock.systemDefaultZone()):String {
        if(event.checklist.isEmpty()) return ""
        val study=StudyPlan.status(event.checklist,LocalDate.now(eventClock(event,clock)),occurrence(event,clock).date)
        if(study!=null) return study
        return tr("%s/%s việc",event.checklist.count { it.done },event.checklist.size)
    }
    fun metaLine(event:Event,clock:Clock=Clock.systemDefaultZone()):String {
        val base=if(event.showDate) shortDate(event,clock) else shortRepeatLabel(event)
        val badge=checklistBadge(event,clock)
        return when {
            base.isBlank() -> badge
            badge.isBlank() -> base
            else -> "$base · $badge"
        }
    }
    fun describe(event:Event,clock:Clock=Clock.systemDefaultZone()):String { val c=counter(event,clock);return "${event.title}, ${c.number} ${c.unit}, ${eventDate(event,clock)}" }
    /** Spoken text for the home hero cards, which always show whole days whatever the display mode. */
    fun describeDays(event:Event,clock:Clock=Clock.systemDefaultZone()):String {
        val c=eventClock(event,clock);val occ=occurrence(event,c)
        val days=if(occ.past && event.after==AfterPolicy.ZERO) 0L else abs(countedDays(event,c))
        val count=if(daysUntil(occ.date,c)==0L) todayWord(event,c) else "$days ${dayUnit(event,days)}"
        return "${event.title}, $count, ${eventDate(event,clock)}"
    }
    fun repeatLabel(event:Event):String = if(event.repeat==RepeatUnit.NONE) tr("Không lặp") else tr("Mỗi %s %s",event.interval,Lang.unit(CountUnit.valueOf(event.repeat.name),event.interval))
    fun visible(event:Event,clock:Clock=Clock.systemDefaultZone()):Boolean =
        CountdownCore.visible(event.toCore(),clock.instant().toKotlinInstant(),clock.zone.toKotlinTimeZone())
    fun sorted(events:List<Event>,clock:Clock=Clock.systemDefaultZone()):List<Event> = events.sortedWith(compareBy<Event> { occurrence(it,clock).past }.thenBy { occurrence(it,clock).instant }.thenBy { it.id })

    fun widgetOrder(events:List<Event>,config:WidgetConfig,clock:Clock=Clock.systemDefaultZone()):List<Event> {
        if(config.style!=WidgetStyle.AUTO) return if(config.chronological) sorted(events,clock) else events
        val now=Clock.fixed(clock.instant(),clock.zone)
        return events.map { it to occurrence(it,now) }
            .sortedWith(compareBy<Pair<Event,Occurrence>> { it.second.past }
                .thenComparator { a,b ->
                    if(a.second.past) b.second.instant.compareTo(a.second.instant)
                    else a.second.instant.compareTo(b.second.instant)
                }
                .thenBy { it.first.id })
            .map { it.first }
    }
}
