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
            body.addView(total,LinearLayout.LayoutParams(-1,dp(88f)).apply { topMargin=dp(4f) })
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
            val head=ReferenceUi.lineSection(body,tr("Đếm bằng"),topDp=16f,trailing=ReferenceUi.text(context,tr("Tự động"),14f).also { free=it;it.tag="counting_auto" })
            free.setOnClickListener { ReferenceUi.press(it);chosen=null;ReferenceUi.remark(track);mark();show() };head.setPadding(head.paddingLeft,head.paddingTop,head.paddingRight,0)
            track=ReferenceUi.track(body,CountUnit.entries.map { it.label.replaceFirstChar(Char::uppercase) },{ i -> chosen?.contains(CountUnit.entries[i])==true }) { i ->
                val unit=CountUnit.entries[i];val now=chosen ?: mutableSetOf<CountUnit>().also { chosen=it }
                if(!now.remove(unit)) now+=unit
                if(now.isEmpty()) chosen=null
                mark();show()
            }.apply { tag="counting_units" }
            ReferenceUi.lineSection(body,tr("Ngày ghi trên widget"),topDp=20f)
            val day=Countdown.occurrence(event).date
            ReferenceUi.segments(body,DateStyle.entries.map { day.format(DateTimeFormatter.ofPattern(it.pattern,Lang.locale)) }+tr("Ẩn"),if(event.showDate) event.dateStyle.ordinal else DateStyle.entries.size,side=0f,bottom=0f) { i ->
                draft=if(i<DateStyle.entries.size) draft.copy(showDate=true,dateStyle=DateStyle.entries[i]) else draft.copy(showDate=false)
            }.tag="counting_date"
            mark();show()
        }
    }

    private const val DAY=86400L
    // On the day itself it always rings: these are the calls before it. Hours before a day without a time would mean little.
    private val DAYS_BEFORE=listOf(1L,2L,3L,5L,7L,14L,28L,60L,90L).map { it*DAY }
    private val TIME_BEFORE=listOf(600L,1800L,3600L,7200L,DAY,2*DAY,7*DAY,14*DAY,28*DAY)
    private val SPARE=listOf(60L,3L,5L,28L,2L,14L).map { it*DAY }+7200L
    private val ALERT_TIMES=listOf(LocalTime.of(7,0),ReminderPlanner.DAY_ALERT,LocalTime.NOON,LocalTime.of(20,0))
    private fun clock(time:LocalTime)=time.format(DateTimeFormatter.ofPattern(if(!Lang.english) "H:mm" else if(time.minute==0) "h a" else "h:mm a",Lang.locale))
    internal fun offsetName(seconds:Long)=when {
        seconds==604800L -> tr("1 tuần");seconds==1209600L -> tr("2 tuần");seconds==2419200L -> tr("4 tuần");seconds==5184000L -> tr("2 tháng");seconds==7776000L -> tr("3 tháng")
        seconds%86400L==0L -> tr("%s ngày",seconds/86400L)
        seconds%3600L==0L -> tr("%s giờ",seconds/3600L)
        seconds==1800L -> tr("30 phút")
        else -> tr("%s phút",seconds/60L)
    }
    private fun and(words:List<String>)=if(words.size<2) words.joinToString() else words.dropLast(1).joinToString(", ")+" "+tr("và")+" "+words.last()
    /** "Không", "1 ngày", or "1 ngày, 1 tuần". */
    fun remindersName(offsets:List<Long>)=if(offsets.isEmpty()) tr("Không") else if(offsets.size>2) tr("%s lần",offsets.size) else offsets.sorted().joinToString(", ") { offsetName(it) }
    /** The row: "9:00", "9:00 · 1 tuần", or for an event with a time "Đúng giờ", "1 giờ". */
    fun remindersName(event:Event):String {
        val before=event.reminders.filter { it>0L };val names=if(before.isEmpty()) "" else remindersName(before)
        return if(event.time==null) listOf(clock(ReminderPlanner.alertTime(event)),names).filter { it.isNotEmpty() }.joinToString(" · ") else names.ifEmpty { tr("Đúng giờ") }
    }
    /** When it rings: "Báo 9:00 ngày 30/1, 5/2 và 6/2". Without an event yet, how long before. */
    fun remindersLine(event:Event?,offsets:Collection<Long>,at:LocalTime?):String {
        val before=offsets.filter { it>0L }.sortedDescending();val time=clock(at ?: ReminderPlanner.DAY_ALERT)
        if(event==null) return if(before.isEmpty()) tr("Báo %s đúng ngày",time) else tr("Báo %s đúng ngày và trước %s",time,and(before.sorted().map(::offsetName)))
        val occ=Countdown.occurrence(event);val zone=java.time.ZoneId.systemDefault()
        val due=if(event.time==null) occ.date.atTime(at ?: ReminderPlanner.DAY_ALERT).atZone(Countdown.eventClock(event,java.time.Clock.systemDefaultZone()).zone).toInstant() else occ.instant
        val rings=(before+0L).map { due.minusSeconds(it).atZone(zone) };val plain=event.time==null && before.all { it%DAY==0L }
        val times=rings.map { it.format(DateTimeFormatter.ofPattern(if(plain) "d/M" else "H:mm d/M",Lang.locale)) }
        val said=and(if(times.size>3) times.take(2)+tr("%s lần nữa",times.size-2) else times)
        return if(plain) tr("Báo %s ngày %s",time,said) else tr("Báo %s",said)
    }
    /** Merged event reminder sheet (s4-4-3): Notify toggle, offsets + alert hour (when on), and Milestone toggle (when eligible). */
    fun eventReminders(
        context:Context,
        event:Event,
        onRequestPermission:()->Unit,
        onDone:(notify:Boolean,reminders:List<Long>,remindAt:LocalTime?,milestones:Boolean)->Unit
    ):android.app.Dialog {
        var notifyOn=event.notify
        var milestonesOn=event.milestones
        val on=event.reminders.filter { it>0L }.toMutableSet()
        var hour=event.remindAt
        val added=on.toMutableSet()
        val dayOnly=event.time==null
        // BUG-28: a new future event defaults to COUNT_UP; don't offer milestones until past, saved, or FIRST_DAY.
        val showMilestones=Countdown.occurrence(event).past || event.milestones ||
            event.after==AfterPolicy.FIRST_DAY || (event.id!=0L && event.after==AfterPolicy.COUNT_UP)
        return ReferenceUi.bottomSheet(context,tr("Nhắc trước"),onDone={ onDone(notifyOn,on.sorted(),hour,milestonesOn) },keepOnBack=true) { body,_ ->
            fun dp(v:Float)=ReferenceUi.dp(context,v)
            val topGroup=ReferenceUi.lineGroup(body)
            val detailsBox=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
            lateinit var syncVis:()->Unit
            ReferenceUi.lineToggle(topGroup,tr("Thông báo"),notifyOn,R.drawable.ic_line_bell) { enabled ->
                notifyOn=enabled
                syncVis()
                if(enabled) onRequestPermission()
            }.apply { tag="editor_toggle_notify" }

            val line=ReferenceUi.result(detailsBox)
            fun show() { line.text=remindersLine(event,on,hour) }
            fun host()=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;detailsBox.addView(this,LinearLayout.LayoutParams(-1,-2)) }
            val before=host()
            fun offers() {
                before.removeAllViews()
                val offsets=((if(dayOnly) DAYS_BEFORE else TIME_BEFORE)+added).distinct().sorted().toMutableList()
                for(spare in SPARE) if(offsets.size>9 && spare !in on && spare !in added) offsets.remove(spare)
                ReferenceUi.picks(before,offsets.map(::offsetName)+tr("Khác…"),on={ offsets.getOrNull(it) in on }) { i ->
                    val offset=offsets.getOrNull(i)
                    if(offset==null) ownOffset(context,dayOnly) { own -> added+=own;on+=own;offers();show() }
                    else { if(!on.remove(offset)) on+=offset;show() }
                }.tag="reminder_picks"
            }
            offers()
            if(dayOnly) {
                ReferenceUi.lineSection(detailsBox,tr("Lúc"),topDp=16f)
                val times=host()
                fun hours() {
                    times.removeAllViews();val now=hour ?: ReminderPlanner.DAY_ALERT;val list=(ALERT_TIMES+now).distinct().sorted()
                    ReferenceUi.picks(times,list.map(::clock)+"…",list.size+1,{ list.getOrNull(it)==(hour ?: ReminderPlanner.DAY_ALERT) }) { i ->
                        val time=list.getOrNull(i)
                        if(time==null) ReferenceUi.time(context,tr("Giờ báo"),now) { hour=it;hours();show() } else { hour=time.takeIf { it!=ReminderPlanner.DAY_ALERT };show() }
                    }.apply { tag="reminder_times";findViewWithTag<android.view.View>("pick_${list.size}").contentDescription=tr("Giờ khác…") }
                }
                hours()
            }
            show()
            body.addView(detailsBox,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12f) })
            syncVis={ detailsBox.visibility=if(notifyOn) android.view.View.VISIBLE else android.view.View.GONE }
            syncVis()

            if(showMilestones) {
                val mileGroup=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(16f) }
                ReferenceUi.lineToggle(mileGroup,tr("Báo mốc tròn"),milestonesOn,R.drawable.ic_line_star,tr("100, 365, 1000 ngày… và mỗi năm")) { enabled ->
                    milestonesOn=enabled
                    if(enabled) onRequestPermission()
                }.apply { tag="editor_toggle_milestones" }
            }
            body.addView(android.widget.Space(context),LinearLayout.LayoutParams(1,dp(4f)))
        }
    }

    /** Merged event skipping sheet (s4-4-3): Workdays-only switch at top + weekday & date exclusions. */
    fun eventSkipping(
        context:Context,
        event:Event,
        onDone:(weekdays:Set<Int>,dates:Set<LocalDate>,skipHolidays:Boolean)->Unit
    ):android.app.Dialog {
        val days=event.excludedWeekdays.toMutableSet()
        var single=event.excludedDates
        var skipHols=event.skipHolidays
        return ReferenceUi.bottomSheet(context,tr("Bỏ qua ngày"),onDone={ onDone(days.toSet(),single,skipHols) },keepOnBack=true) { body,_ ->
            fun dp(v:Float)=ReferenceUi.dp(context,v)
            val line=ReferenceUi.result(body)
            fun count(e:Event)=Countdown.components(e.copy(display=DisplayMode.CUSTOM,units=setOf(CountUnit.DAYS))).firstOrNull()?.value ?: 0L
            fun show() {
                val whole=count(event.copy(excludedWeekdays=emptySet(),excludedDates=emptySet(),skipHolidays=false))
                val kept=count(event.copy(excludedWeekdays=days.toSet(),excludedDates=single,skipHolidays=skipHols))
                line.text=if(whole==kept) skippingName(days,single).let { if(days.isEmpty() && single.isEmpty() && !skipHols) tr("Đếm mọi ngày") else tr("Bỏ %s",it) }
                    else tr("Đếm %s ngày, bỏ %s ngày",kept,whole-kept)
            }
            var syncing=false
            lateinit var track:LinearLayout
            val workdaysGroup=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin=dp(12f) }
            val workdaysSwitch=ReferenceUi.lineToggle(workdaysGroup,tr("Chỉ tính ngày làm việc"),skipHols && 6 in days && 7 in days,R.drawable.ic_line_cal) { enabled ->
                if(syncing) return@lineToggle
                skipHols=enabled
                if(enabled) { days+=6;days+=7 } else { days-=6;days-=7 }
                ReferenceUi.remark(track)
                show()
            }.apply { tag="editor_toggle_workdays" }

            ReferenceUi.lineSection(body,tr("Không tính các thứ"),topDp=4f)
            track=ReferenceUi.track(body,WEEK.map { tr(it) },{ it+1 in days }) { i ->
                if(!days.remove(i+1)) days+=i+1
                val isWorkdays=skipHols && 6 in days && 7 in days
                if(6 !in days || 7 !in days) skipHols=false
                if(workdaysSwitch.isChecked!=isWorkdays) {
                    syncing=true;workdaysSwitch.isChecked=isWorkdays;syncing=false
                }
                show()
            }.apply { tag="skip_weekdays" }
            ReferenceUi.lineSection(body,tr("Không tính các ngày"),tr("Chỉ áp dụng cho sự kiện này. Tháng/năm dùng lịch thực; đồng hồ trực tiếp dùng thời gian thực."),topDp=20f)
            fun name()=if(single.isEmpty()) tr("Chọn ngày") else tr("%s ngày",single.size)
            lateinit var pick:TextView
            ReferenceUi.picks(body,listOf(name()),1) {
                CalendarMonthPicker.show(context,tr("Ngày không tính"),single.minOrNull() ?: LocalDate.now(),single,multiple=true) { single=it;pick.text=name();show() }
            }.apply { tag="skip_dates";pick=findViewWithTag("pick_0") }
            show()
        }
    }

    /** The calls before [event] and, for a day without a time, the hour of all of them. [event]: null in the settings. */
    fun reminders(context:Context,event:Event?,current:List<Long>,at:LocalTime?,onDone:(List<Long>,LocalTime?)->Unit) {
        val on=current.filter { it>0L }.toMutableSet();var hour=at;val added=on.toMutableSet();val dayOnly=event?.time==null
        ReferenceUi.bottomSheet(context,tr("Nhắc trước"),onDone={ onDone(on.sorted(),hour) },keepOnBack=true) { body,_ ->
            fun dp(v:Float)=ReferenceUi.dp(context,v)
            val line=ReferenceUi.result(body)
            fun show() { line.text=remindersLine(event,on,hour) }
            fun host()=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;body.addView(this,LinearLayout.LayoutParams(-1,-2)) }
            val before=host()
            fun offers() {
                before.removeAllViews()
                // Whatever is set already stays on offer, also when it is not one of ours.
                // Nine and "Khác…" fill two rows; a distance of one's own takes the place of the least asked for.
                val offsets=((if(dayOnly) DAYS_BEFORE else TIME_BEFORE)+added).distinct().sorted().toMutableList()
                for(spare in SPARE) if(offsets.size>9 && spare !in on && spare !in added) offsets.remove(spare)
                ReferenceUi.picks(before,offsets.map(::offsetName)+tr("Khác…"),on={ offsets.getOrNull(it) in on }) { i ->
                    val offset=offsets.getOrNull(i)
                    if(offset==null) ownOffset(context,dayOnly) { own -> added+=own;on+=own;offers();show() }
                    else { if(!on.remove(offset)) on+=offset;show() }
                }.tag="reminder_picks"
            }
            offers()
            if(dayOnly) {
                ReferenceUi.lineSection(body,tr("Lúc"),topDp=16f)
                val times=host()
                fun hours() {
                    times.removeAllViews();val now=hour ?: ReminderPlanner.DAY_ALERT;val list=(ALERT_TIMES+now).distinct().sorted()
                    ReferenceUi.picks(times,list.map(::clock)+"…",list.size+1,{ list.getOrNull(it)==(hour ?: ReminderPlanner.DAY_ALERT) }) { i ->
                        val time=list.getOrNull(i)
                        if(time==null) ReferenceUi.time(context,tr("Giờ báo"),now) { hour=it;hours();show() } else { hour=time.takeIf { it!=ReminderPlanner.DAY_ALERT };show() }
                    }.apply { tag="reminder_times";findViewWithTag<android.view.View>("pick_${list.size}").contentDescription=tr("Giờ khác…") }
                }
                hours()
            }
            body.addView(android.widget.Space(context),LinearLayout.LayoutParams(1,dp(4f)));show()
        }
    }
    private fun ownOffset(context:Context,dayOnly:Boolean,onDone:(Long)->Unit) {
        val units=if(dayOnly) listOf(CountUnit.DAYS to DAY,CountUnit.WEEKS to 7*DAY) else listOf(CountUnit.MINUTES to 60L,CountUnit.HOURS to 3600L,CountUnit.DAYS to DAY,CountUnit.WEEKS to 7*DAY)
        lateinit var number:android.widget.NumberPicker;lateinit var unit:android.widget.NumberPicker
        fun value()=(number.value*units[unit.value].second).coerceAtMost(365*DAY)
        ReferenceUi.bottomSheet(context,tr("Mốc khác"),onDone={ number.clearFocus();unit.clearFocus();onDone(value()) }) { body,_ ->
            val line=ReferenceUi.result(body);val wheels=ReferenceUi.Wheels(context)
            number=ReferenceUi.wheel(context,1,99,if(dayOnly) 10 else 45).apply { contentDescription=tr("Bao lâu") }
            unit=ReferenceUi.wheel(context,0,units.lastIndex,0).apply { displayedValues=units.map { it.first.label.lowercase(Lang.locale) }.toTypedArray();contentDescription=tr("Đơn vị") }
            fun show() { line.text=tr("Trước %s",offsetName(value())) }
            number.setOnValueChangedListener { _,_,_ -> show() };unit.setOnValueChangedListener { _,_,_ -> show() }
            for(wheel in listOf(number,unit)) wheels.addView(wheel,LinearLayout.LayoutParams(0,ReferenceUi.dp(context,180f),1f))
            body.addView(wheels);show()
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
