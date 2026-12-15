package vn.ngayden.countdown

import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

enum class RepeatUnit(val vi:String) { NONE("Không lặp"),HOURS("Giờ"),DAYS("Ngày"),WEEKS("Tuần"),MONTHS("Tháng"),YEARS("Năm");val label get()=tr(vi) }
enum class DisplayMode(val vi:String) { AUTO("Tự động"),WEEKS("Tuần + ngày"),MONTHS("Tháng + ngày"),YEARS("Năm + tháng + ngày"),LIVE("Ngày / giờ / phút / giây"),CUSTOM("Đơn vị tùy chọn");val label get()=tr(vi) }
enum class CountUnit(val vi:String) { YEARS("năm"),MONTHS("tháng"),WEEKS("tuần"),DAYS("ngày"),HOURS("giờ"),MINUTES("phút"),SECONDS("giây");val label get()=tr(vi) }
enum class DateStyle(val vi:String,val pattern:String) { SHORT("Ngắn","d/M/yy"),MEDIUM("Tên tháng","d MMM yyyy"),LONG("Đầy đủ","dd.MM.yyyy");val label get()=tr(vi) }
data class CountComponent(val value:Long,val label:String,val text:String=value.toString(),val unit:CountUnit?=null)

enum class AfterPolicy(val vi:String) { COUNT_UP("Đếm số ngày đã qua"),ZERO("Giữ ở 0"),HIDE("Ẩn khỏi widget"),ARCHIVE("Chuyển vào lưu trữ"),DELETE("Xóa sau hạn");val label get()=tr(vi) }
enum class WidgetStyle(val vi:String) {
    AUTO("Tự động"), SINGLE("Một thẻ"), LIST("Danh sách"), GRID("Lưới"), HERO("Nổi bật"), PAIR("Chia đôi"),
    RING("Vòng tiến độ"), MINIMAL("Tối giản");val label get()=tr(vi)
}
enum class HomeStyle(val vi:String) { CALENDAR("Tờ lịch"),DAWN("Bình minh"),MAGAZINE("Tạp chí"),DOTS("Hạt ngày");val label get()=tr(vi) }
enum class AppTheme(val vi:String) { OLED("Đen OLED"),GRAY("Xám"),GLASS("Kính mờ"),DAWN("Bình minh"),LIGHT("Sáng");val label get()=tr(vi) }
enum class WidgetTheme(val vi:String) { EVENT("Theo màu sự kiện"),DARK("Đen OLED"),LIGHT("Nền sáng"),AUTO("Theo hệ thống"),GRAY("Xám"),GLASS("Kính mờ"),CUSTOM("Màu tự chọn"),DAWN("Bình minh"),GLASS_LIGHT("Kính sáng");val label get()=tr(vi) }
enum class GlassStyle(val vi:String) { EVEN("Đều"),VIGNETTE("Vignette"),BOTTOM("Đáy"),GRAIN("Hạt");val label get()=tr(vi) }
enum class GlassSheen(val vi:String) { NONE("Không"),SOFT("Dịu"),RIM("Viền sáng");val label get()=tr(vi) }
enum class GradientStyle(val vi:String) { DIAGONAL("Chéo"),VERTICAL("Dọc"),HORIZONTAL("Ngang"),RADIAL("Toả tròn"),SOLID("Màu đơn"),TRI("Ba màu"),MESH("Lưới màu"),AURORA("Cực quang"),SWEEP("Xoay vòng"),STAMP("Tem");val label get()=tr(vi) }
enum class NumberFont(val vi:String) { DEFAULT("Mặc định"),LIGHT("Mảnh"),CONDENSED("Gọn"),SERIF("Có chân"),MONO("Đơn cách"),STAMP("Tem");val label get()=tr(vi) }
enum class WidgetBorder(val vi:String) { NONE("Không"),THIN("Viền mảnh"),STAMP("Mép tem");val label get()=tr(vi) }
enum class ProgressStyle(val vi:String) { NONE("Không"),BAR("Thanh"),CONSTELLATION("Chòm sao");val label get()=tr(vi) }
enum class PhotoFrame(val vi:String) { ROUNDED("Bo góc"),STAMP("Tem");val label get()=tr(vi) }
enum class ShareStyle(val vi:String) { CARD("Thẻ vuông"),STAMP("Tem"),DAWN("Bình minh");val label get()=tr(vi) }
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
    val numberFont:NumberFont=NumberFont.DEFAULT
)

data class Event(
    val id:Long,val title:String,val date:LocalDate,val palette:Int=0,
    val notes:String="",val time:LocalTime?=null,val repeat:RepeatUnit=RepeatUnit.NONE,val interval:Int=1,
    val display:DisplayMode=DisplayMode.AUTO,val extraDates:List<LocalDate> = emptyList(),
    val colorStart:Int?=null,val colorEnd:Int?=null,val textColor:Int=-1,val icon:String="",
    val pattern:Int=0,val photo:String="",val todayMessage:String="Hôm nay",
    val after:AfterPolicy=AfterPolicy.COUNT_UP,val archived:Boolean=false,
    val excludedWeekdays:Set<Int> = emptySet(),val excludedDates:Set<LocalDate> = emptySet(),
    val reminders:List<Long> = emptyList(),val notify:Boolean=false,val startDate:LocalDate=LocalDate.now(),
    val zoneId:String="",val photoAsBackground:Boolean=true,
    val units:Set<CountUnit> = emptySet(),val showDate:Boolean=true,val dateStyle:DateStyle=DateStyle.SHORT,val photoEnabled:Boolean=true,
    val gradientStyle:GradientStyle=GradientStyle.DIAGONAL,val colorMid:Int?=null,
    val photoFrame:PhotoFrame=PhotoFrame.ROUNDED
) {
    val iconText:String get()=if(icon.startsWith(ICON_IMAGE)) "" else icon
    val iconImage:String get()=if(icon.startsWith(ICON_IMAGE)) icon.removePrefix(ICON_IMAGE) else ""
    companion object {
        const val MAX_TITLE_LENGTH=160
        /** An icon may be an emoji or "img:<file>" pointing at an uploaded image in PhotoStorage. */
        const val ICON_IMAGE="img:"
        fun normalizeTitle(title:String):String=title.trim().take(MAX_TITLE_LENGTH).trimEnd { it.isHighSurrogate() }
    }
}
data class Occurrence(val date:LocalDate,val instant:Instant,val past:Boolean)
data class CounterText(val number:String,val unit:String,val detail:String="")

object Countdown {
    fun daysUntil(target:LocalDate,clock:Clock=Clock.systemDefaultZone()):Long = ChronoUnit.DAYS.between(LocalDate.now(clock),target)
    fun number(days:Long):String = if(days==0L) tr("Hôm nay") else abs(days).toString()
    fun caption(days:Long):String = when { days>0 -> tr("ngày nữa",days);days<0 -> tr("ngày đã qua",-days);else -> tr("Ngày bạn mong đợi") }
    fun formatDate(date:LocalDate):String = date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy",Locale.ROOT))
    fun nextMidnight(clock:Clock=Clock.systemDefaultZone()):Long = LocalDate.now(clock).plusDays(1).atStartOfDay(clock.zone).toInstant().toEpochMilli()
    fun eventClock(event:Event,clock:Clock):Clock = if(event.zoneId.isBlank()) clock else clock.withZone(runCatching { ZoneId.of(event.zoneId) }.getOrDefault(clock.zone))

    fun occurrence(event:Event,clock:Clock=Clock.systemDefaultZone()):Occurrence {
        val c=eventClock(event,clock);val now=ZonedDateTime.now(c);val today=now.toLocalDate()
        val anchor=event.date.atTime(event.time ?: LocalTime.MIDNIGHT).atZone(c.zone)
        fun isPast(z:ZonedDateTime)=if(event.time==null && event.repeat!=RepeatUnit.HOURS) z.toLocalDate()<today else z.toInstant()<c.instant()
        val step=event.interval.coerceIn(1,999).toLong()
        fun nth(n:Long):ZonedDateTime = when(event.repeat) {
            RepeatUnit.HOURS -> anchor.plusHours(n*step)
            RepeatUnit.DAYS -> anchor.plusDays(n*step)
            RepeatUnit.WEEKS -> anchor.plusWeeks(n*step)
            RepeatUnit.MONTHS -> anchor.plusMonths(n*step)
            RepeatUnit.YEARS -> anchor.plusYears(n*step)
            RepeatUnit.NONE -> anchor
        }
        var recurring=anchor
        if(event.repeat!=RepeatUnit.NONE && isPast(anchor)) {
            val elapsed=when(event.repeat) {
                RepeatUnit.HOURS -> ChronoUnit.HOURS.between(anchor.toInstant(),now.toInstant())
                RepeatUnit.DAYS -> ChronoUnit.DAYS.between(event.date,today)
                RepeatUnit.WEEKS -> ChronoUnit.WEEKS.between(event.date,today)
                RepeatUnit.MONTHS -> ChronoUnit.MONTHS.between(YearMonth.from(event.date),YearMonth.from(today))
                RepeatUnit.YEARS -> (today.year-event.date.year).toLong()
                else -> 0
            }
            var n=(elapsed/step).coerceAtLeast(0)
            recurring=nth(n)
            while(isPast(recurring)) { n++;recurring=nth(n) }
        }
        val choices=(event.extraDates.distinct().map { it.atTime(event.time ?: LocalTime.MIDNIGHT).atZone(c.zone) }+recurring)
        val selected=choices.filterNot { isPast(it) }.minByOrNull { it.toInstant() } ?: choices.maxBy { it.toInstant() }
        return Occurrence(selected.toLocalDate(),selected.toInstant(),isPast(selected))
    }

    fun progress(event:Event,clock:Clock=Clock.systemDefaultZone()):Float {
        val c=eventClock(event,clock);val occ=occurrence(event,c)
        if(occ.past) return 1f
        val now=ZonedDateTime.now(c);val today=now.toLocalDate()
        fun isPast(z:ZonedDateTime)=if(event.time==null && event.repeat!=RepeatUnit.HOURS) z.toLocalDate()<today else z.toInstant()<c.instant()
        var startInstant=event.startDate.atStartOfDay(c.zone).toInstant()
        if(event.repeat!=RepeatUnit.NONE) {
            val anchor=event.date.atTime(event.time ?: LocalTime.MIDNIGHT).atZone(c.zone)
            val step=event.interval.coerceIn(1,999).toLong()
            fun nth(n:Long):ZonedDateTime = when(event.repeat) {
                RepeatUnit.HOURS -> anchor.plusHours(n*step)
                RepeatUnit.DAYS -> anchor.plusDays(n*step)
                RepeatUnit.WEEKS -> anchor.plusWeeks(n*step)
                RepeatUnit.MONTHS -> anchor.plusMonths(n*step)
                RepeatUnit.YEARS -> anchor.plusYears(n*step)
                RepeatUnit.NONE -> anchor
            }
            if(isPast(anchor)) {
                val elapsed=when(event.repeat) {
                    RepeatUnit.HOURS -> ChronoUnit.HOURS.between(anchor.toInstant(),now.toInstant())
                    RepeatUnit.DAYS -> ChronoUnit.DAYS.between(event.date,today)
                    RepeatUnit.WEEKS -> ChronoUnit.WEEKS.between(event.date,today)
                    RepeatUnit.MONTHS -> ChronoUnit.MONTHS.between(YearMonth.from(event.date),YearMonth.from(today))
                    RepeatUnit.YEARS -> (today.year-event.date.year).toLong()
                    else -> 0
                }
                var n=(elapsed/step).coerceAtLeast(0)
                var recurring=nth(n)
                while(isPast(recurring)) { n++;recurring=nth(n) }
                if(n>0 && occ.instant==recurring.toInstant()) startInstant=nth(n-1).toInstant()
            }
        }
        val nowMs=c.instant().toEpochMilli()
        val startMs=startInstant.toEpochMilli()
        val endMs=occ.instant.toEpochMilli()
        if(nowMs>=endMs) return 1f
        if(nowMs<=startMs) return 0f
        return ((nowMs-startMs).toDouble()/(endMs-startMs).toDouble()).toFloat().coerceIn(0f,1f)
    }

    internal fun dotCycleRawDays(event:Event,clock:Clock=Clock.systemDefaultZone()):Int {
        val c=eventClock(event,clock);val occ=occurrence(event,c)
        val today=LocalDate.now(c)
        var cycleStart=event.startDate
        if(event.repeat!=RepeatUnit.NONE) {
            val anchor=event.date.atTime(event.time ?: LocalTime.MIDNIGHT).atZone(c.zone)
            val now=ZonedDateTime.now(c)
            fun isPast(z:ZonedDateTime)=if(event.time==null && event.repeat!=RepeatUnit.HOURS) z.toLocalDate()<today else z.toInstant()<c.instant()
            val step=event.interval.coerceIn(1,999).toLong()
            fun nth(n:Long):ZonedDateTime = when(event.repeat) {
                RepeatUnit.HOURS -> anchor.plusHours(n*step)
                RepeatUnit.DAYS -> anchor.plusDays(n*step)
                RepeatUnit.WEEKS -> anchor.plusWeeks(n*step)
                RepeatUnit.MONTHS -> anchor.plusMonths(n*step)
                RepeatUnit.YEARS -> anchor.plusYears(n*step)
                RepeatUnit.NONE -> anchor
            }
            if(isPast(anchor)) {
                val elapsed=when(event.repeat) {
                    RepeatUnit.HOURS -> ChronoUnit.HOURS.between(anchor.toInstant(),now.toInstant())
                    RepeatUnit.DAYS -> ChronoUnit.DAYS.between(event.date,today)
                    RepeatUnit.WEEKS -> ChronoUnit.WEEKS.between(event.date,today)
                    RepeatUnit.MONTHS -> ChronoUnit.MONTHS.between(YearMonth.from(event.date),YearMonth.from(today))
                    RepeatUnit.YEARS -> (today.year-event.date.year).toLong()
                    else -> 0
                }
                var n=(elapsed/step).coerceAtLeast(0)
                var recurring=nth(n)
                while(isPast(recurring)) { n++;recurring=nth(n) }
                if(occ.instant==recurring.toInstant()) cycleStart=nth(n-1).toLocalDate()
            } else if(occ.instant==anchor.toInstant()) {
                cycleStart=nth(-1).toLocalDate()
            }
        }
        val span=ChronoUnit.DAYS.between(cycleStart,occ.date).toInt()
        return if(span>0) span else maxOf(1,abs(ChronoUnit.DAYS.between(today,occ.date)).toInt())
    }

    /** Returns (capped total dots 1..60, elapsed dots 0..total) for the Hạt ngày dot-cycle card. */
    fun dotCycle(event:Event,clock:Clock=Clock.systemDefaultZone()):Pair<Int,Int> {
        val c=eventClock(event,clock);val occ=occurrence(event,c)
        val today=LocalDate.now(c)
        val rawTotal=dotCycleRawDays(event,c)
        val total=rawTotal.coerceIn(1,60)
        val rawRemaining=ChronoUnit.DAYS.between(today,occ.date).toInt()
        if(occ.past || rawRemaining<=0) return total to total
        val rawPassed=(rawTotal-rawRemaining).coerceAtLeast(0)
        val passed=when {
            rawPassed<=0 -> 0
            rawTotal<=60 -> rawPassed.coerceIn(0,total)
            rawRemaining<total -> (total-rawRemaining).coerceIn(0,total)
            else -> kotlin.math.round((rawPassed.toDouble()/rawTotal.toDouble())*total).toInt().coerceIn(0,total-1)
        }
        return total to passed
    }

    fun countedDays(event:Event,clock:Clock=Clock.systemDefaultZone()):Long {
        val c=eventClock(event,clock);val today=LocalDate.now(c);val target=occurrence(event,c).date
        val raw=ChronoUnit.DAYS.between(today,target)
        if(raw==0L || (event.excludedWeekdays.isEmpty() && event.excludedDates.isEmpty())) return raw
        val low=minOf(today,target);val high=maxOf(today,target)
        val total=ChronoUnit.DAYS.between(low,high)
        val full=total/7;val remainder=(total%7).toInt()
        var count=full*(7-event.excludedWeekdays.size)
        var cursor=low.plusDays(full*7)
        repeat(remainder) { if(cursor.dayOfWeek.value !in event.excludedWeekdays) count++;cursor=cursor.plusDays(1) }
        count-=event.excludedDates.count { it>=low && it<high && it.dayOfWeek.value !in event.excludedWeekdays }
        return if(raw<0) -count else count
    }

    /** Semantic components let small widgets measure values independently of their captions. */
    fun components(event:Event,clock:Clock=Clock.systemDefaultZone(),seconds:Boolean=true):List<CountComponent> {
        val c=eventClock(event,clock);val occ=occurrence(event,c)
        if(occ.past && event.after==AfterPolicy.ZERO) return listOf(CountComponent(0,Lang.unit(CountUnit.DAYS,0),unit=CountUnit.DAYS))
        val chosen=when(event.display) {
            DisplayMode.AUTO -> autoUnits(event,c,occ,seconds)
            DisplayMode.WEEKS -> setOf(CountUnit.WEEKS,CountUnit.DAYS)
            DisplayMode.MONTHS -> setOf(CountUnit.MONTHS,CountUnit.DAYS)
            DisplayMode.YEARS -> setOf(CountUnit.YEARS,CountUnit.MONTHS,CountUnit.DAYS)
            DisplayMode.LIVE -> if(seconds) setOf(CountUnit.DAYS,CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS) else setOf(CountUnit.DAYS,CountUnit.HOURS,CountUnit.MINUTES)
            DisplayMode.CUSTOM -> event.units.ifEmpty { setOf(CountUnit.DAYS) }.filter { seconds || it!=CountUnit.SECONDS }.toSet().ifEmpty { setOf(CountUnit.MINUTES) }
        }
        val hasClock=chosen.any { it in setOf(CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS) }
        if(daysUntil(occ.date,c)==0L && !hasClock) return emptyList()
        if(chosen==setOf(CountUnit.DAYS)) return abs(countedDays(event,c)).let { listOf(CountComponent(it,Lang.unit(CountUnit.DAYS,it),unit=CountUnit.DAYS)) }
        if(chosen==setOf(CountUnit.WEEKS,CountUnit.DAYS)) {
            val days=abs(countedDays(event,c));return listOf(CountComponent(days/7,Lang.unit(CountUnit.WEEKS,days/7),unit=CountUnit.WEEKS),CountComponent(days%7,Lang.unit(CountUnit.DAYS,days%7),unit=CountUnit.DAYS))
        }
        val now=ZonedDateTime.now(c);val target=occ.instant.atZone(c.zone)
        var cursor=if(target.isBefore(now)) target else now
        val until=if(target.isBefore(now)) now else target
        // Date-only counters use calendar dates, not a fractional day shortened by current time.
        if(!hasClock) cursor=cursor.toLocalDate().atStartOfDay(c.zone)
        val end=if(hasClock) until else until.toLocalDate().atStartOfDay(c.zone)
        val raw=mutableListOf<Pair<CountUnit,Long>>()
        for(unit in CountUnit.entries.filter { it in chosen }) {
            val value=when(unit) {
                CountUnit.YEARS -> ChronoUnit.YEARS.between(cursor,end).coerceAtLeast(0)
                CountUnit.MONTHS -> ChronoUnit.MONTHS.between(cursor,end).coerceAtLeast(0)
                CountUnit.WEEKS -> ChronoUnit.WEEKS.between(cursor,end).coerceAtLeast(0)
                CountUnit.DAYS -> if(hasClock) Duration.between(cursor,end).seconds.coerceAtLeast(0)/86400 else ChronoUnit.DAYS.between(cursor.toLocalDate(),end.toLocalDate()).coerceAtLeast(0)
                CountUnit.HOURS -> Duration.between(cursor,end).seconds.coerceAtLeast(0)/3600
                CountUnit.MINUTES -> Duration.between(cursor,end).seconds.coerceAtLeast(0)/60
                CountUnit.SECONDS -> Duration.between(cursor,end).seconds.coerceAtLeast(0)
            }
            raw.add(unit to value)
            cursor=when(unit) { CountUnit.YEARS->cursor.plusYears(value);CountUnit.MONTHS->cursor.plusMonths(value);CountUnit.WEEKS->cursor.plusWeeks(value);CountUnit.DAYS->if(hasClock) cursor.plusSeconds(value*86400) else cursor.plusDays(value);CountUnit.HOURS->cursor.plusHours(value);CountUnit.MINUTES->cursor.plusMinutes(value);CountUnit.SECONDS->cursor.plusSeconds(value) }
        }
        val liveClock=event.display==DisplayMode.LIVE || (event.display==DisplayMode.AUTO && hasClock)
        if(liveClock) {
            while(raw.size>2 && raw.first().second==0L) raw.removeAt(0)
        }
        return raw.mapIndexed { index,(unit,value) ->
            val formatted=if(liveClock && index>0 && (unit==CountUnit.MINUTES || unit==CountUnit.SECONDS))
                String.format(Locale.ROOT,"%02d",value) else value.toString()
            CountComponent(value,Lang.unit(unit,value),formatted,unit)
        }
    }
    /** True when an AUTO event runs as an hours:minutes clock (within 24h of occurrence, except a date-only event on its own day). */
    fun inAutoClockWindow(
        event:Event,
        clock:Clock=Clock.systemDefaultZone(),
        occ:Occurrence=occurrence(event,clock),
        marginSeconds:Long=0
    ):Boolean {
        val c=eventClock(event,clock)
        val timed=event.time!=null || event.repeat==RepeatUnit.HOURS
        // A date-only event's own day shows the today message, not a clock.
        return abs(Duration.between(c.instant(),occ.instant).seconds)<86400+marginSeconds && (timed || daysUntil(occ.date,c)!=0L)
    }
    /** Largest whole unit left (years, months, days); under 100 days stays in days, the final 24 hours run as a clock. */
    private fun autoUnits(event:Event,c:Clock,occ:Occurrence,seconds:Boolean):Set<CountUnit> {
        if(inAutoClockWindow(event,c,occ))
            return if(seconds) setOf(CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS) else setOf(CountUnit.HOURS,CountUnit.MINUTES)
        if(event.excludedWeekdays.isNotEmpty() || event.excludedDates.isNotEmpty()) return setOf(CountUnit.DAYS) // skipped days only make sense as days
        val today=LocalDate.now(c)
        if(abs(ChronoUnit.DAYS.between(today,occ.date))<100L) return setOf(CountUnit.DAYS)
        val p=Period.between(minOf(today,occ.date),maxOf(today,occ.date))
        return setOf(when { p.years>0 -> CountUnit.YEARS;p.months>0 -> CountUnit.MONTHS;p.days>=7 -> CountUnit.WEEKS;else -> CountUnit.DAYS })
    }
    fun displayDate(event:Event,clock:Clock=Clock.systemDefaultZone()):String = occurrence(event,clock).date.format(DateTimeFormatter.ofPattern(event.dateStyle.pattern,Lang.locale))

    fun counter(event:Event,clock:Clock=Clock.systemDefaultZone(),seconds:Boolean=true):CounterText {
        val c=eventClock(event,clock);val occ=occurrence(event,c);val days=countedDays(event,c)
        val rawDays=daysUntil(occ.date,c)
        if(occ.past && event.after==AfterPolicy.ZERO) return CounterText("0",Lang.unit(CountUnit.DAYS,0),tr("Đã đến hạn"))
        if(event.display==DisplayMode.CUSTOM) {
            val parts=components(event,c,seconds)
            if(parts.isEmpty()) return CounterText(tr(event.todayMessage.ifBlank { "Hôm nay" }),tr("Ngày bạn mong đợi"))
            val first=parts.first();val tail=parts.drop(1).joinToString(" · ") { "${it.value} ${it.label}" }
            return CounterText(first.value.toString(),first.label+(if(tail.isEmpty()) "" else " · $tail"),if(occ.past) tr("đã qua") else tr("còn lại"))
        }
        if(event.display==DisplayMode.LIVE) {
            val duration=Duration.between(c.instant(),occ.instant).seconds
            val t=abs(duration);val d=t/86400;val hour=(t%86400)/3600;val minute=(t%3600)/60;val sec=t%60
            val value=if(seconds) String.format(Locale.ROOT,"%d:%02d:%02d:%02d",d,hour,minute,sec) else String.format(Locale.ROOT,tr("%d ngày %02d:%02d"),d,hour,minute)
            return CounterText(value,(if(duration<0) tr("đã qua · ngày : giờ : phút") else tr("ngày : giờ : phút"))+if(seconds) tr(" : giây") else "")
        }
        if(event.display==DisplayMode.AUTO) {
            val parts=components(event,c,seconds)
            if(parts.size>1) return CounterText(parts.joinToString(":") { String.format(Locale.ROOT,"%02d",it.value) },
                parts.joinToString(" : ") { it.label }+if(occ.past) tr(" · đã qua") else "")
            if(parts.size==1 && parts[0].label!=Lang.unit(CountUnit.DAYS,parts[0].value))
                return CounterText(parts[0].value.toString(),"${parts[0].label} ${if(rawDays<0) tr("đã qua") else tr("còn lại")}")
        }
        if(rawDays==0L) return CounterText(tr(event.todayMessage.ifBlank { "Hôm nay" }),tr("Ngày bạn mong đợi"))
        val direction=if(rawDays<0) tr("đã qua") else tr("còn lại")
        return when(event.display) {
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
            else -> CounterText(abs(days).toString(),caption(if(rawDays<0) -maxOf(1,abs(days)) else maxOf(1,days)))
        }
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
    fun shortDateWithYear(date:LocalDate):String = "${shortDate(date)}/${date.year}"
    fun todayHeaderDate(date:LocalDate=LocalDate.now()):String {
        if(Lang.english) return shortDate(date)
        val dow=when(date.dayOfWeek) {
            DayOfWeek.MONDAY -> "Thứ Hai";DayOfWeek.TUESDAY -> "Thứ Ba";DayOfWeek.WEDNESDAY -> "Thứ Tư"
            DayOfWeek.THURSDAY -> "Thứ Năm";DayOfWeek.FRIDAY -> "Thứ Sáu";DayOfWeek.SATURDAY -> "Thứ Bảy";DayOfWeek.SUNDAY -> "Chủ nhật"
        }
        return String.format(Locale.ROOT,"%s %02d/%02d",dow,date.dayOfMonth,date.monthValue)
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
        append(shortDate(occurrence(event,clock).date))
        event.time?.let { append(" · ");append(it.format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT))) }
        val rep=shortRepeatLabel(event)
        if(rep.isNotEmpty()) { append(" · ");append(rep) }
    }
    fun describe(event:Event,clock:Clock=Clock.systemDefaultZone()):String { val c=counter(event,clock);return "${event.title}, ${c.number} ${c.unit}, ${eventDate(event,clock)}" }
    fun repeatLabel(event:Event):String = if(event.repeat==RepeatUnit.NONE) tr("Không lặp") else tr("Mỗi %s %s",event.interval,Lang.unit(CountUnit.valueOf(event.repeat.name),event.interval))
    fun visible(event:Event,clock:Clock=Clock.systemDefaultZone()):Boolean = !event.archived && !(event.after in setOf(AfterPolicy.HIDE,AfterPolicy.ARCHIVE,AfterPolicy.DELETE) && occurrence(event,clock).past)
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
