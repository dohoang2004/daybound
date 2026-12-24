package vn.ngayden.countdown

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** The sheets the event editor and the settings share (Q-223): one thing, one name, one place. Each shows what comes out, then the choices. */
internal object Sheets {
    private val CLOCK=setOf(CountUnit.DAYS,CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS)
    /** The units a way of counting stands for; null when the app chooses. */
    fun units(event:Event):Set<CountUnit>? = when(event.display) {
        DisplayMode.CUSTOM -> event.units.ifEmpty { setOf(CountUnit.DAYS) }
        DisplayMode.WEEKS -> setOf(CountUnit.WEEKS,CountUnit.DAYS)
        DisplayMode.MONTHS -> setOf(CountUnit.MONTHS,CountUnit.DAYS)
        DisplayMode.YEARS -> setOf(CountUnit.YEARS,CountUnit.MONTHS,CountUnit.DAYS)
        DisplayMode.LIVE -> CLOCK
        else -> null
    }
    /** "Tự động", or the units by name: "tháng, ngày". */
    fun countingName(event:Event)=units(event)?.let { on -> CountUnit.entries.filter { it in on }.joinToString(", ") { it.label } } ?: tr("Tự động")

    /** [auto]: what the event follows while nothing is chosen for it. */
    fun counting(context:Context,event:Event,auto:Event,onDone:(Event)->Unit) {
        var chosen=units(event)?.takeIf { event.display!=auto.display || event.units!=auto.units }?.toMutableSet()
        var draft=event
        fun made()=draft.copy(display=chosen?.let { if(it==CLOCK) DisplayMode.LIVE else DisplayMode.CUSTOM } ?: auto.display,units=chosen?.toSet() ?: auto.units)
        ReferenceUi.bottomSheet(context,tr("Cách đếm"),onDone={ onDone(made()) },keepOnBack=true) { body,_ ->
            fun dp(v:Float)=ReferenceUi.dp(context,v)
            val total=ReferenceUi.text(context,"",28f).apply {
                tag="counting_result";gravity=Gravity.CENTER;maxLines=1;fontFeatureSettings="tnum";letterSpacing=-.03f
                typeface=if(ReferenceUi.theme==AppTheme.LIGHT) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
                setAutoSizeTextTypeUniformWithConfiguration(20,70,1,TypedValue.COMPLEX_UNIT_SP)
            }
            body.addView(total,LinearLayout.LayoutParams(-1,dp(88f)).apply { topMargin=dp(6f) })
            body.addView(ReferenceUi.text(context,event.title.ifBlank { tr("Sự kiện mới") },14f,ReferenceUi.MUTED).apply { gravity=Gravity.CENTER;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END })
            fun show() {
                val parts=Countdown.components(made())
                total.text=SpannableStringBuilder().apply { parts.forEachIndexed { i,part ->
                    if(i>0) { append(" ");setSpan(RelativeSizeSpan(.7f),length-1,length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                    append(part.text);val from=length;append(" "+part.label)
                    setSpan(RelativeSizeSpan(.3f),from,length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);setSpan(TypefaceSpan("sans-serif"),from,length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                } }
                total.contentDescription=parts.joinToString(" ") { "${it.text} ${it.label}" }
            }
            total.postDelayed(object:Runnable { override fun run() { if(total.isAttachedToWindow) { if(chosen?.contains(CountUnit.SECONDS)==true) show();total.postDelayed(this,1000L) } } },1000L)
            lateinit var free:TextView;lateinit var track:LinearLayout
            fun mark() { ReferenceUi.chip(free,chosen==null) }
            val head=ReferenceUi.lineSection(body,tr("Đếm bằng"),topDp=15f,trailing=ReferenceUi.text(context,tr("Tự động"),14f).also { free=it;it.tag="counting_auto" })
            free.setOnClickListener { ReferenceUi.press(it);chosen=null;ReferenceUi.remark(track);mark();show() };head.setPadding(head.paddingLeft,head.paddingTop,head.paddingRight,dp(1f))
            track=ReferenceUi.track(body,CountUnit.entries.map { it.label.replaceFirstChar(Char::uppercase) },{ i -> chosen?.contains(CountUnit.entries[i])==true }) { i ->
                val unit=CountUnit.entries[i];val now=chosen ?: mutableSetOf<CountUnit>().also { chosen=it }
                if(!now.remove(unit)) now+=unit
                if(now.isEmpty()) chosen=null
                mark();show()
            }.apply { tag="counting_units" }
            ReferenceUi.lineSection(body,tr("Ngày ghi trên widget"),topDp=22f)
            val day=Countdown.occurrence(event).date
            ReferenceUi.segments(body,DateStyle.entries.map { day.format(DateTimeFormatter.ofPattern(it.pattern,Lang.locale)) }+tr("Ẩn"),if(event.showDate) event.dateStyle.ordinal else DateStyle.entries.size,side=0f,bottom=0f) { i ->
                draft=if(i<DateStyle.entries.size) draft.copy(showDate=true,dateStyle=DateStyle.entries[i]) else draft.copy(showDate=false)
            }.tag="counting_date"
            mark();show()
        }
    }

    private val OFFSETS=listOf(0L,1800L,3600L,7200L,86400L,172800L,604800L,1209600L,2419200L,7776000L)
    private fun offsetName(seconds:Long)=when {
        seconds==0L -> tr("Tới giờ")
        seconds==604800L -> tr("1 tuần");seconds==1209600L -> tr("2 tuần");seconds==2419200L -> tr("4 tuần");seconds==7776000L -> tr("3 tháng")
        seconds%86400L==0L -> tr("%s ngày",seconds/86400L)
        seconds%3600L==0L -> tr("%s giờ",seconds/3600L)
        seconds==1800L -> tr("30 phút")
        else -> tr("%s phút",seconds/60L)
    }
    private fun and(words:List<String>)=if(words.size<2) words.joinToString() else words.dropLast(1).joinToString(", ")+" "+tr("và")+" "+words.last()
    /** "Không", "1 ngày", or "1 ngày, 1 tuần". */
    fun remindersName(offsets:List<Long>)=if(offsets.isEmpty()) tr("Không") else if(offsets.size>2) tr("%s lần",offsets.size) else offsets.sorted().joinToString(", ") { offsetName(it) }
    /** When the alerts of [event] come, or how long before when there is no event yet. */
    fun remindersLine(event:Event?,offsets:Collection<Long>):String {
        if(offsets.isEmpty()) return tr("Chưa nhắc lần nào")
        if(event==null) return and(offsets.sorted().map(::offsetName)).replaceFirstChar(Char::uppercase)
        val zone=java.time.ZoneId.systemDefault();val due=Countdown.occurrence(event).instant
        val times=offsets.sortedDescending().map { offset ->
            val at=due.minusSeconds(offset).atZone(zone)
            at.format(DateTimeFormatter.ofPattern(if(event.time==null && at.toLocalTime()==LocalTime.MIDNIGHT) "d/M" else "HH:mm d/M",Lang.locale))
        }
        return tr("Báo %s",and(if(times.size>3) times.take(2)+tr("%s lần nữa",times.size-2) else times))
    }
    fun reminders(context:Context,event:Event?,current:List<Long>,onDone:(List<Long>)->Unit) {
        // Whatever is set already stays on offer, also when it is not one of ours.
        val offsets=(OFFSETS+current).distinct().sorted();val on=current.toMutableSet()
        ReferenceUi.bottomSheet(context,tr("Nhắc trước"),onDone={ onDone(on.sorted()) },keepOnBack=true) { body,_ ->
            val line=ReferenceUi.result(body)
            fun show() { line.text=remindersLine(event,on) }
            ReferenceUi.picks(body,offsets.map(::offsetName),on={ offsets[it] in on }) { i -> if(!on.remove(offsets[i])) on+=offsets[i];show() }.tag="reminder_picks"
            show()
        }
    }

    private val WEEK=listOf("T2","T3","T4","T5","T6","T7","CN")
    /** "Không", "T7, CN" or "T7, CN · 3 ngày". */
    fun skippingName(days:Set<Int>,dates:Set<LocalDate>)=listOf(days.sorted().joinToString(", ") { tr(WEEK[it-1]) },if(dates.isEmpty()) "" else tr("%s ngày",dates.size)).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { tr("Không") }
    /** [event]: whose days are counted; null for the settings. */
    fun skipping(context:Context,event:Event?,weekdays:Set<Int>,dates:Set<LocalDate>,onDone:(Set<Int>,Set<LocalDate>)->Unit) {
        val days=weekdays.toMutableSet();var single=dates
        ReferenceUi.bottomSheet(context,tr("Bỏ qua ngày"),onDone={ onDone(days.toSet(),single) },keepOnBack=true) { body,_ ->
            val line=ReferenceUi.result(body)
            fun count(e:Event)=Countdown.components(e.copy(display=DisplayMode.CUSTOM,units=setOf(CountUnit.DAYS))).firstOrNull()?.value ?: 0L
            fun show() {
                val whole=event?.let { count(it.copy(excludedWeekdays=emptySet(),excludedDates=emptySet(),skipHolidays=false)) };val kept=event?.let { count(it.copy(excludedWeekdays=days.toSet(),excludedDates=single)) }
                line.text=if(whole==null || kept==null || whole==kept) skippingName(days,single).let { if(days.isEmpty() && single.isEmpty()) tr("Đếm mọi ngày") else tr("Bỏ %s",it) }
                    else tr("Đếm %s ngày, bỏ %s ngày",kept,whole-kept)
            }
            ReferenceUi.lineSection(body,tr("Không tính các thứ"),topDp=0f)
            ReferenceUi.track(body,WEEK.map { tr(it) },{ it+1 in days }) { i -> if(!days.remove(i+1)) days+=i+1;show() }.tag="skip_weekdays"
            ReferenceUi.lineSection(body,tr("Không tính các ngày"),tr("Chỉ áp dụng cho sự kiện này. Tháng/năm dùng lịch thực; đồng hồ trực tiếp dùng thời gian thực.").takeIf { event!=null },topDp=20f)
            fun name()=if(single.isEmpty()) tr("Chọn ngày") else tr("%s ngày",single.size)
            lateinit var pick:TextView
            ReferenceUi.picks(body,listOf(name()),1) {
                CalendarMonthPicker.show(context,tr("Ngày không tính"),single.minOrNull() ?: LocalDate.now(),single,multiple=true) { single=it;pick.text=name();show() }
            }.apply { tag="skip_dates";pick=findViewWithTag("pick_0") }
            show()
        }
    }

    fun message(context:Context,current:String,onDone:(String)->Unit)=
        ReferenceUi.input(context,tr("Lời nhắn ngày đến"),tr(current),tr("Hôm nay"),listOf(tr("Hôm nay"),tr("Đến rồi!"),tr("Chúc mừng"),tr("Đi thôi"))) { onDone(it.trim().take(40)) }
}
