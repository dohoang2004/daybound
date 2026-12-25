package vn.ngayden.countdown

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.TextView
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Q-209: a month at a glance: which days are taken, and what is on the day that was touched. */
object MonthSheet {
    class Entry(val day:LocalDate,val event:Event,val task:StudyPlan.Task?=null) { val time:LocalTime? get()=if(task!=null) task.time else event.time }

    /** Everything that falls in [month]. What comes back every few days would mark them all: only its next time counts. */
    internal fun of(events:List<Event>,month:YearMonth,clock:Clock=Clock.systemDefaultZone()):Map<LocalDate,List<Entry>> {
        val zone:ZoneId=clock.zone;val found=mutableListOf<Entry>()
        for(event in events) {
            if(event.id!=Event.INBOX) {
                // A trip stands on every one of its days (BL-38).
                fun add(first:LocalDate) { for(i in 0..event.lasts.toLong()) first.plusDays(i).takeIf { YearMonth.from(it)==month }?.let { found+=Entry(it,event) } }
                val single=event.copy(lasts=0);val early=month.atDay(1).minusDays(event.lasts.toLong())
                val dense=event.repeat==RepeatUnit.HOURS || event.repeat==RepeatUnit.DAYS && event.interval<7
                if(event.repeat==RepeatUnit.NONE) (event.extraDates+event.date).distinct().forEach(::add)
                else if(dense) add(Countdown.occurrence(single,clock).date)
                else {
                    var from=early
                    while(YearMonth.from(from)<=month) {
                        val next=Countdown.occurrence(single,Clock.fixed(from.atStartOfDay(zone).toInstant(),zone)).date
                        if(next.isBefore(from) || YearMonth.from(next)>month) break
                        add(next);from=next.plusDays(1)
                    }
                }
            }
        }
        StudyPlan.all(events).filter { YearMonth.from(it.day)==month }.forEach { found+=Entry(it.day,it.event,it) }
        return found.sortedWith(compareBy({ it.task!=null },{ it.time ?: LocalTime.MIN })).groupBy { it.day }
    }

    fun fill(activity:Activity,body:LinearLayout,events:()->List<Event>,openEvent:(Event)->Unit,openTasks:(Event)->Unit,add:(LocalDate)->Unit) {
        fun dp(n:Int)=ReferenceUi.dp(activity,n.toFloat())
        val light=ReferenceUi.theme==AppTheme.LIGHT
        var month=YearMonth.now();var chosen=LocalDate.now();var shown=App.changes
        lateinit var render:()->Unit
        val head=LinearLayout(activity).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(8),0,0,dp(6)) }
        val heading=ReferenceUi.text(activity,"",20f,ReferenceUi.TEXT,bold=true).apply { tag="month_heading";if(android.os.Build.VERSION.SDK_INT>=28) isAccessibilityHeading=true }
        head.addView(heading,LinearLayout.LayoutParams(0,-2,1f))
        fun key(sign:String,says:String,tag:String,act:()->Unit)=ReferenceUi.text(activity,sign,if(sign.length>1) 16f else 24f,ReferenceUi.ACCENT).apply {
            this.tag=tag;gravity=Gravity.CENTER;contentDescription=says;isFocusable=true;minWidth=dp(44);setPadding(dp(8),0,dp(8),0)
            setOnClickListener { ReferenceUi.press(this);act();render() }
            head.addView(this,LinearLayout.LayoutParams(-2,dp(44)))
        }
        val now=key(tr("Hôm nay"),tr("Hôm nay"),"month_today") { month=YearMonth.now();chosen=LocalDate.now() }
        fun turn(by:Long) { month=month.plusMonths(by);chosen=if(month==YearMonth.now()) LocalDate.now() else month.atDay(1) }
        key("‹",tr("Tháng trước"),"month_previous") { turn(-1) };key("›",tr("Tháng sau"),"month_next") { turn(1) }
        body.addView(head,LinearLayout.LayoutParams(-1,-2))
        val card=ReferenceUi.lineGroup(body).apply { setPadding(dp(6),dp(10),dp(6),dp(8)) }
        val names=LinearLayout(activity)
        for(name in listOf(tr("T2"),tr("T3"),tr("T4"),tr("T5"),tr("T6"),tr("T7"),tr("CN"))) names.addView(ReferenceUi.text(activity,name,12f,ReferenceUi.MUTED).apply { gravity=Gravity.CENTER;maxLines=1 },LinearLayout.LayoutParams(0,-2,1f))
        card.addView(names,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(4) })
        val cells=List(42) { DayCell(activity) }
        val weeks=cells.chunked(7).map { days -> LinearLayout(activity).apply { days.forEach { addView(it,LinearLayout.LayoutParams(0,dp(46),1f)) };card.addView(this,LinearLayout.LayoutParams(-1,-2)) } }
        val list=LinearLayout(activity).apply { tag="month_list";orientation=LinearLayout.VERTICAL };body.addView(list,LinearLayout.LayoutParams(-1,-2))
        render={
            shown=App.changes
            val here=of(events(),month);val today=LocalDate.now()
            heading.text=if(Lang.english) month.format(DateTimeFormatter.ofPattern("MMMM yyyy",Lang.locale)) else tr("Tháng %s, %s",month.monthValue,month.year)
            now.visibility=if(month==YearMonth.now() && chosen==today) View.GONE else View.VISIBLE
            val before=month.atDay(1).dayOfWeek.value-1
            weeks.forEachIndexed { i,week -> week.visibility=if(i*7-before<month.lengthOfMonth()) View.VISIBLE else View.GONE }
            cells.forEachIndexed { i,cell ->
                val number=i-before+1
                if(number !in 1..month.lengthOfMonth()) { cell.visibility=View.INVISIBLE;return@forEachIndexed }
                val day=month.atDay(number);val held=here[day].orEmpty()
                cell.visibility=View.VISIBLE;cell.text=number.toString();cell.tag="month_day_$day"
                cell.set(day==chosen,day==today,held.map { WidgetRenderer.posterAccent(it.event,light) }.distinct().take(3))
                cell.contentDescription=Countdown.formatDate(day)+if(held.isEmpty()) "" else ", "+held.joinToString { it.task?.name ?: it.event.title }
                cell.setOnClickListener { ReferenceUi.press(cell);chosen=day;render() }
            }
            list.removeAllViews()
            val moon=Lunar.fromSolar(chosen)
            ReferenceUi.lineSection(list,chosen.format(DateTimeFormatter.ofPattern(if(Lang.english) "EEEE, MMMM d" else "EEEE, d 'tháng' M",Lang.locale)).replaceFirstChar(Char::uppercase)+tr(" · %s/%s âm",moon.day,moon.month),topDp=18f)
            val group=ReferenceUi.lineGroup(list)
            for(entry in here[chosen].orEmpty()) {
                val clock=entry.time?.format(DateTimeFormatter.ofPattern(if(Lang.english) "h:mm a" else "HH:mm",Lang.locale))
                ReferenceUi.lineRow(group,entry.task?.name ?: entry.event.title,clock.orEmpty(),if(entry.task!=null) R.drawable.ic_line_check else R.drawable.ic_line_star) { if(entry.task!=null) openTasks(entry.event) else openEvent(entry.event) }.apply {
                    tag="month_entry";iconView.setColorFilter(WidgetRenderer.posterAccent(entry.event,light))
                    if(entry.task!=null) subtitle=if(entry.event.id==Event.INBOX) tr("Việc riêng") else entry.event.title
                }
            }
            ReferenceUi.lineRow(group,tr("Thêm sự kiện ngày này"),"",R.drawable.ic_line_plus,chevron=false) { add(chosen) }.tag="month_add"
        }
        render()
        // What was changed in the editor shows on the way back.
        body.viewTreeObserver.addOnWindowFocusChangeListener(object:ViewTreeObserver.OnWindowFocusChangeListener { override fun onWindowFocusChanged(has:Boolean) { if(has && shown!=App.changes) render() } })
    }

    /** A number with up to three dots under it, in the colours of the events. */
    private class DayCell(context:Activity):TextView(context) {
        private val d=resources.displayMetrics.density
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        private var on=false;private var today=false;private var dots=emptyList<Int>()
        init { gravity=Gravity.CENTER;textSize=16f;maxLines=1;isFocusable=true;includeFontPadding=false;setPadding(0,0,0,(7*d).toInt()) }
        fun set(on:Boolean,today:Boolean,dots:List<Int>) {
            this.on=on;this.today=today;this.dots=dots;isSelected=on
            setTextColor(if(on) ReferenceUi.ON_ACCENT else if(today) ReferenceUi.ACCENT else ReferenceUi.TEXT);invalidate()
        }
        override fun onDraw(canvas:Canvas) {
            val x=width/2f;val r=minOf(width/2f-d,height/2f-d)
            if(on || today) {
                paint.color=ReferenceUi.ACCENT;paint.style=if(on) Paint.Style.FILL else Paint.Style.STROKE;paint.strokeWidth=1.2f*d
                canvas.drawCircle(x,height/2f,r,paint)
            }
            paint.style=Paint.Style.FILL
            dots.forEachIndexed { i,color -> paint.color=if(on) ReferenceUi.ON_ACCENT else color;canvas.drawCircle(x+(i-(dots.size-1)/2f)*6.5f*d,height/2f+13.5f*d,2.1f*d,paint) }
            super.onDraw(canvas)
        }
    }
}
