package vn.ngayden.countdown

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Q-234: an album with a stamp for every day that was waited for and came. */
object LookBack {
    class Day(val event:Event,val date:LocalDate,val waited:Long,/** Which picture its stamp has. */ val picture:Int=0)
    // shortcut: the newest 120 stamps, everything is laid out at once; page them if someone fills more.
    private const val MOST=120

    /** Newest first. A day set in the past on purpose was never waited for, and one that comes back more often than every year would fill the album. */
    fun days(events:List<Event>,clock:Clock=Clock.systemDefaultZone()):List<Day> = events.filter { it.id!=Event.INBOX }.flatMap { event ->
        val local=Countdown.eventClock(event,clock);val today=LocalDate.now(local);val now=LocalTime.now(local)
        fun came(day:LocalDate)=day<today || day==today && (event.time==null || event.time<=now)
        val dates=when(event.repeat) {
            RepeatUnit.NONE -> (event.extraDates+event.date).distinct().sorted()
            RepeatUnit.YEARS -> generateSequence(next(event,event.startDate,local)) { next(event,it.plusDays(1),local) }.takeWhile(::came).toList()
            else -> emptyList()
        }.filter { it>event.startDate && came(it) }
        dates.mapIndexed { i,day -> Day(event,day,ChronoUnit.DAYS.between(if(i==0) event.startDate else dates[i-1],day)) }
    }.sortedWith(compareByDescending<Day> { it.date }.thenBy { it.event.id }).let { all -> all.mapIndexed { i,day ->
        // Counted from the oldest, so a stamp keeps its picture when new ones come. 0 1 1 0 mixes the two hands over both columns, wherever the row begins.
        val at=all.size-1-i;Day(day.event,day.date,day.waited,StampArt.pictureOf(day.event,(at+at/2)%2))
    } }.take(MOST)
    private fun next(event:Event,from:LocalDate,local:Clock)=Countdown.occurrence(event.copy(lasts=0),Clock.fixed(from.atStartOfDay(local.zone).toInstant(),local.zone)).date

    fun fill(activity:Activity,body:LinearLayout,days:List<Day>) {
        fun dp(n:Int)=ReferenceUi.dp(activity,n.toFloat())
        if(days.isEmpty()) {
            body.addView(Outline(activity),LinearLayout.LayoutParams(dp(112),-2).apply { gravity=Gravity.CENTER_HORIZONTAL;topMargin=dp(32) })
            body.addView(ReferenceUi.text(activity,tr("Ngày đầu tiên bạn chờ tới sẽ thành con tem đầu tiên ở đây."),14f,ReferenceUi.LINE_MUTED).apply {
                tag="lookback_empty";gravity=Gravity.CENTER;setLineSpacing(dp(2).toFloat(),1f);setPadding(dp(32),dp(20),dp(32),0)
                if(android.os.Build.VERSION.SDK_INT>=29) breakStrategy=android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
            },LinearLayout.LayoutParams(-1,-2))
            return
        }
        // Pictures are read once and go with the page.
        val shelf=java.util.concurrent.ConcurrentHashMap<Int,StampArt.Print>()
        days.groupBy { it.date.year }.toList().forEachIndexed { i,(year,found) ->
            // c2-7: "<N> ngày đã tới trong năm <YYYY>" right under the large "Nhìn lại" title.
            val head=LinearLayout(activity).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
            head.addView(ReferenceUi.text(activity,found.size.toString(),ReferenceUi.TEXT_BODY,ReferenceUi.LINE_MUTED).apply {
                tag="lookback_count_$year";maxLines=1
            })
            head.addView(ReferenceUi.text(activity,"${tr("ngày đã tới",found.size)} ${tr("trong năm %s",year.toString())}",ReferenceUi.TEXT_BODY,ReferenceUi.LINE_MUTED).apply { maxLines=1 },
                LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(4) })
            body.addView(head,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(if(i==0) 4 else 24) })
            found.chunked(2).forEachIndexed { at,two ->
                val row=LinearLayout(activity)
                repeat(2) { k -> row.addView(two.getOrNull(k)?.let { cell(activity,it,shelf) } ?: android.widget.Space(activity),LinearLayout.LayoutParams(0,-2,1f).apply { if(k>0) marginStart=dp(12) }) }
                body.addView(row,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(if(at==0) 16 else 12) })
            }
        }
        ReferenceUi.lineNote(body,tr("Số trên tem là số ngày bạn đã chờ.")).apply { gravity=Gravity.CENTER;setPadding(0,dp(16),0,0) }
    }
    private fun cell(activity:Activity,day:Day,shelf:MutableMap<Int,StampArt.Print>)=Stamp(activity,day,shelf).apply {
        tag="lookback_day";isFocusable=true
        contentDescription="${day.event.title}, ${Countdown.formatDate(day.date)}, ${tr("đã chờ %s ngày",day.waited)}"
        setOnClickListener { ReferenceUi.press(this);EventShare.showStamp(activity,day.event.copy(date=day.date,time=null,repeat=RepeatUnit.NONE,extraDates=emptyList(),lunar=false,lasts=0),waited=day.waited,picture=day.picture) }
    }

    /** The paper is there at once and the picture comes up on it, in a layer of its own so that nothing else is drawn again. */
    private class Stamp(context:Context,private val day:Day,shelf:MutableMap<Int,StampArt.Print>):ViewGroup(context) {
        private val light=ReferenceUi.theme==AppTheme.LIGHT
        private var plan:StampArt.Plan?=null
        private inner class Layer(private val paint:(Canvas,StampArt.Plan)->Unit):View(context) {
            init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
            override fun onDraw(canvas:Canvas) { plan?.let { paint(canvas,it) } }
        }
        init {
            addView(Layer { c,at -> StampArt.paper(c,at,light) })
            var ready:StampArt.Print?=null
            val picture=Layer { c,at -> ready?.let { StampArt.picture(c,at,it.picture);StampArt.mark(c,at,it) } }.also(::addView)
            ArtworkQueue.render(this,{
                val custom=if(SceneArt.hasCustomPhoto(context,day.event)) SceneArt.loadPhotoThumb(context,day.event.photoFile,360,420) else null
                if(custom!=null) {
                    val copy=if(android.os.Build.VERSION.SDK_INT>=26 && custom.config==android.graphics.Bitmap.Config.HARDWARE) custom.copy(android.graphics.Bitmap.Config.ARGB_8888,false) else custom
                    val dot=android.graphics.Bitmap.createScaledBitmap(android.graphics.Bitmap.createBitmap(copy,0,copy.height/14,copy.width*2/5,copy.height/4),1,1,true)
                    val bright=android.graphics.Color.luminance(dot.getPixel(0,0))>.36f
                    if(copy!==custom) copy.recycle();dot.recycle()
                    StampArt.Print(custom,bright)
                } else shelf.getOrPut(day.picture) { StampArt.load(resources,day.picture).let { StampArt.Print(V7PosterView.toGpu(it.picture),it.light) } }
            }) {
                ready=it;picture.invalidate()
                if(ReferenceUi.duration()>0L) { picture.alpha=0f;picture.animate().alpha(1f).setDuration(280L).setInterpolator(ReferenceUi.EASE_OUT) }
            }
        }
        override fun onMeasure(widthSpec:Int,heightSpec:Int) { val w=MeasureSpec.getSize(widthSpec);setMeasuredDimension(w,(w*StampArt.TALL).toInt()) }
        override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
            if(plan?.w!=(r-l).toFloat()) plan=StampArt.Plan((r-l).toFloat(),day.event,day.date,day.waited)
            for(i in 0 until childCount) getChildAt(i).layout(0,0,r-l,b-t)
        }
    }
    /** Where the first stamp will be. */
    private class Outline(context:Context):View(context) {
        init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onMeasure(widthSpec:Int,heightSpec:Int) { val w=MeasureSpec.getSize(widthSpec);setMeasuredDimension(w,(w*StampArt.TALL).toInt()) }
        override fun onDraw(canvas:Canvas) {
            val w=width.toFloat();val h=height.toFloat()
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE;strokeWidth=1.2f*resources.displayMetrics.density;color=ReferenceUi.MUTED;alpha=110 }
            canvas.scale(.98f,.98f,w/2,h/2);canvas.drawPath(StampArt.edge(w,h,14,19,w/50),paint)
        }
    }
}
