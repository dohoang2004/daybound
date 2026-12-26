package vn.ngayden.countdown

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Q-254: full-screen view of a single day — scene artwork fading into the page ground,
 * title/date/weather/count, task thread ending at the eclipse/sun (or a small stamp once past),
 * full notes, location link, and bottom action pills.
 */
class DayActivity:Screen() {
    companion object {
        const val EXTRA_EVENT_ID="event_id"
        private const val HERO_TOP_DP=356f
        private const val REQUEST_NOTIFICATIONS=91

        fun intent(context:Context,eventId:Long,widgetId:Int=AppWidgetManager.INVALID_APPWIDGET_ID):Intent =
            Intent(context,DayActivity::class.java).putExtra(EXTRA_EVENT_ID,eventId).apply {
                if(widgetId!=AppWidgetManager.INVALID_APPWIDGET_ID) putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId)
            }

        /** Formats the date line for [event]: range (if multi-day), time, repeat/years, lunar date, and past suffix. */
        internal fun dateLine(event:Event,clock:Clock=Clock.systemDefaultZone()):String {
            val local=Countdown.eventClock(event,clock)
            val occ=Countdown.occurrence(event,local)
            val under=Countdown.under(event,local)
            val first=Countdown.first(event,local)
            val last=Countdown.last(event,local)
            val today=LocalDate.now(local)
            val base=buildString {
                if(event.lasts>0 && (under==null || last<=today)) {
                    append(Countdown.shortDate(first))
                    append(' ')
                    append(tr("tới %s",Countdown.shortDate(last)))
                    event.time?.let {
                        append(" · ")
                        append(it.format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT)))
                    }
                    val rep=Countdown.yearsLine(event,first) ?: Countdown.shortRepeatLabel(event)
                    if(rep.isNotEmpty()) { append(" · ");append(rep) }
                } else {
                    append(Countdown.shortDate(event,local))
                }
                if(event.lunar) {
                    val moon=Lunar.fromSolar(if(event.lasts>0) first else occ.date)
                    append(tr(" · %s/%s âm",moon.day,moon.month))
                }
            }
            return if(occ.past) Countdown.passed(base) else base
        }

        /** Formats the hero count and unit, matching the home counter plus live-second counters. */
        internal fun countDisplay(event:Event,clock:Clock=Clock.systemDefaultZone()):Pair<String,String> {
            val local=Countdown.eventClock(event,clock)
            val occ=Countdown.occurrence(event,local)
            if(event.display==DisplayMode.LIVE || (event.display==DisplayMode.CUSTOM && CountUnit.SECONDS in event.units)) {
                val c=Countdown.counter(event,local,seconds=true)
                return c.number to c.unit
            }
            val today=LocalDate.now(local)
            val timeLeft=posterTimeLeft(event,local,occ)
            val days=if(occ.past && event.after==AfterPolicy.ZERO) 0L else kotlin.math.abs(Countdown.countedDays(event,local))
            return when {
                timeLeft!=null -> timeLeft.text to timeLeft.label
                occ.date==today -> (if(occ.past) tr("Đã qua") else Countdown.todayWord(event,local)) to ""
                else -> days.toString() to Countdown.dayUnit(event,days)
            }
        }

        /** Tasks ordered for the day thread: undated items first, then dated items soonest first. */
        internal fun orderedTasks(event:Event,clock:Clock=Clock.systemDefaultZone()):List<IndexedValue<CheckItem>> {
            val end=Countdown.last(event,clock)
            return event.checklist.withIndex().sortedWith(
                compareBy<IndexedValue<CheckItem>>({ StudyPlan.due(it.value,end) ?: LocalDate.MIN },
                    { StudyPlan.time(it.value) ?: LocalTime.MIN },
                    { it.index })
            )
        }

        /** Delay in ms until the next countdown tick: top of next second for LIVE/SECONDS, or top of next minute for minute-level counters. */
        internal fun nextTickDelayMs(event:Event,clock:Clock=Clock.systemDefaultZone()):Long? {
            val local=Countdown.eventClock(event,clock)
            val occ=Countdown.occurrence(event,local)
            val nowMs=local.millis()
            return when {
                event.display==DisplayMode.LIVE || (event.display==DisplayMode.CUSTOM && CountUnit.SECONDS in event.units) ->
                    1_000L-Math.floorMod(nowMs,1_000L)
                posterTimeLeft(event,local,occ)!=null ||
                    (!occ.past && (event.liveLastDay || CountUnit.MINUTES in event.units || CountUnit.HOURS in event.units) &&
                        Countdown.inAutoClockWindow(event,local,occ)) ->
                    60_000L-Math.floorMod(nowMs,60_000L)
                else -> null
            }
        }
    }

    private lateinit var store:EventStore
    private var eventId:Long=0L
    private var widgetId:Int=AppWidgetManager.INVALID_APPWIDGET_ID
    private var currentEvent:Event?=null
    private var fallbackSky:V7PosterView?=null
    private lateinit var sceneView:SceneView
    private lateinit var titleView:TextView
    private lateinit var dateView:TextView
    private lateinit var weatherView:TextView
    private lateinit var numberView:HeroNumberView
    private lateinit var unitView:TextView
    private lateinit var threadHost:LinearLayout
    private var builtChanges=-1
    private var builtDay:LocalDate?=null
    private var builtTheme:AppTheme?=null
    internal var clock:Clock=Clock.systemDefaultZone()
    private val handler=Handler(Looper.getMainLooper())
    private var resumed=false
    internal var tickScheduled=false; private set
    internal var midnightScheduled=false; private set
    private val ticker=Runnable {
        tickScheduled=false
        if(!resumed || isFinishing || isDestroyed) return@Runnable
        currentEvent?.let { ev ->
            val local=Countdown.eventClock(ev,clock)
            if(LocalDate.now(local)!=builtDay) {
                bindEvent(ev)
                scheduleMidnight(ev)
            } else {
                bindCount(ev)
            }
            scheduleTick(ev)
        }
    }
    private val midnightTicker=Runnable {
        midnightScheduled=false
        if(!resumed || isFinishing || isDestroyed) return@Runnable
        val latest=loadEvent()
        if(latest==null) { finish();return@Runnable }
        currentEvent=latest
        bindEvent(latest)
        builtChanges=App.changes
        scheduleTick(latest)
        scheduleMidnight(latest)
    }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        store=EventStore(this)
        eventId=intent.getLongExtra(EXTRA_EVENT_ID,0L)
        widgetId=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
        val event=loadEvent()
        if(event==null) { finish();return }
        currentEvent=event
        buildUi(event)
        builtChanges=App.changes
        builtTheme=store.shownTheme()
    }

    override fun onStart() {
        super.onStart()
        fallbackSky?.prepareArtwork()
    }

    override fun onResume() {
        super.onResume()
        resumed=true
        if(::store.isInitialized) {
            if(builtTheme!=null && store.shownTheme()!=builtTheme) {
                ReferenceUi.recreate(this)
                return
            }
            val latest=loadEvent()
            if(latest==null) { finish();return }
            val today=LocalDate.now(Countdown.eventClock(latest,clock))
            val changed=latest!=currentEvent || builtChanges!=App.changes || builtDay!=today
            currentEvent=latest
            if(changed) {
                bindEvent(latest)
                builtChanges=App.changes
            } else {
                bindCount(latest)
            }
            scheduleTick(latest)
            scheduleMidnight(latest)
        }
    }

    override fun onPause() {
        resumed=false
        stopTick()
        stopMidnight()
        super.onPause()
    }

    override fun onStop() {
        fallbackSky?.releaseArtwork()
        super.onStop()
    }

    override fun onDestroy() {
        stopTick()
        stopMidnight()
        fallbackSky?.releaseArtwork()
        fallbackSky=null
        super.onDestroy()
    }

    private fun loadEvent():Event? = store.events().find { it.id==eventId }

    private fun stopTick() {
        handler.removeCallbacks(ticker)
        tickScheduled=false
    }

    private fun stopMidnight() {
        handler.removeCallbacks(midnightTicker)
        midnightScheduled=false
    }

    private fun scheduleMidnight(event:Event) {
        stopMidnight()
        if(!resumed) return
        val local=Countdown.eventClock(event,clock)
        val delay=(Countdown.nextMidnight(local)-local.millis()).coerceAtLeast(1000L)
        midnightScheduled=true
        handler.postDelayed(midnightTicker,delay)
    }

    private fun scheduleTick(event:Event) {
        stopTick()
        if(!resumed) return
        val delay=nextTickDelayMs(event,clock) ?: return
        tickScheduled=true
        handler.postDelayed(ticker,delay)
    }

    private fun isDay():Boolean = ReferenceUi.theme==AppTheme.LIGHT
    private fun pageInk():Int = if(isDay()) 0xFF1B1A22.toInt() else 0xFFF2F0EC.toInt()
    private fun pageMuted():Int = if(isDay()) 0xFF575144.toInt() else 0xFFBCBAC6.toInt()

    private fun buildUi(event:Event) {
        val day=isDay()
        val ground=SceneArt.ground(day)
        val ink=pageInk()
        window.decorView.background=ColorDrawable(ground)
        if(Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false)
        if(Build.VERSION.SDK_INT>=29) window.isNavigationBarContrastEnforced=false
        ReferenceUi.applySystemBars(window,light=day,barColor=Color.TRANSPARENT)

        val root=FrameLayout(this).apply { setBackgroundColor(ground) }

        val scrollContent=FrameLayout(this).apply { setBackgroundColor(ground) }
        val sky=V7PosterView(this,day).apply { tag="day_fallback_sky" }
        fallbackSky=sky
        scrollContent.addView(sky,FrameLayout.LayoutParams(-1,-2))
        sceneView=SceneView(this,day,offsetDp=-120f,fadeStartDp=230f,fadeEndDp=470f).apply { tag="day_scene" }
        val sceneHeightPx=maxOf(resources.displayMetrics.heightPixels,dp(640))
        scrollContent.addView(sceneView,FrameLayout.LayoutParams(-1,sceneHeightPx))
        if(ReferenceUi.rain) scrollContent.addView(RainView(this),FrameLayout.LayoutParams(-1,-1))

        val body=LinearLayout(this).apply {
            tag="day_body"
            orientation=LinearLayout.VERTICAL
            clipChildren=false;clipToPadding=false
            setPadding(dp(20),0,dp(20),dp(32))
        }
        val heroSpacer=View(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        body.addView(heroSpacer,LinearLayout.LayoutParams(-1,(HERO_TOP_DP*resources.displayMetrics.density).toInt()))

        // Hero: title + date + weather on the left, big thin count on the right.
        val heroRow=LinearLayout(this).apply {
            tag="day_hero"
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.BOTTOM
            isBaselineAligned=false
            clipChildren=false;clipToPadding=false
        }
        val leftMeta=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        titleView=text("",28f,ink,bold=true).apply {
            tag="day_title"
            letterSpacing=-0.015f
            maxLines=2;ellipsize=TextUtils.TruncateAt.END
            setLineSpacing(dp(4).toFloat(),1f)
            if(Build.VERSION.SDK_INT>=28) isAccessibilityHeading=true
        }
        dateView=text("",14f,ink).apply {
            tag="day_date"
            setLineSpacing(dp(4).toFloat(),1f)
        }
        weatherView=text("",14f,ink).apply {
            tag="day_weather"
            visibility=View.GONE
        }
        leftMeta.addView(titleView,LinearLayout.LayoutParams(-1,-2))
        leftMeta.addView(dateView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
        leftMeta.addView(weatherView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
        heroRow.addView(leftMeta,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(12) })

        val countBox=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            gravity=Gravity.END or Gravity.BOTTOM
            clipChildren=false;clipToPadding=false
        }
        val maxCountWidth=(resources.displayMetrics.widthPixels*0.44f).toInt().coerceAtLeast(1)
        numberView=HeroNumberView(this,digitMaxSp=116f,wordMaxSp=40f,ink=ink,alignEnd=true).apply {
            tag="day_count_number"
            maxWidth=maxCountWidth
        }
        unitView=text("",14f,ink).apply {
            tag="day_count_unit"
            gravity=Gravity.END
            maxLines=1;ellipsize=TextUtils.TruncateAt.END
            maxWidth=maxCountWidth
        }
        countBox.addView(numberView,LinearLayout.LayoutParams(-2,-2))
        countBox.addView(unitView,LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(4) })
        heroRow.addView(countBox,LinearLayout.LayoutParams(-2,-2))
        body.addView(heroRow,LinearLayout.LayoutParams(-1,-2))

        threadHost=LinearLayout(this).apply {
            tag="day_thread_host"
            orientation=LinearLayout.VERTICAL
            clipChildren=false;clipToPadding=false
        }
        body.addView(threadHost,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(24) })

        scrollContent.addView(body,FrameLayout.LayoutParams(-1,-2))
        val scroll=ScrollView(this).apply {
            tag="day_scroll"
            isVerticalScrollBarEnabled=false
            isFillViewport=true
            clipToPadding=false
            setBackgroundColor(ground)
            addView(scrollContent,FrameLayout.LayoutParams(-1,-2))
        }
        root.addView(scroll,FrameLayout.LayoutParams(-1,-1))

        // Top floating bar: Back (‹), Edit (headerButton), More (⋯).
        val topBar=LinearLayout(this).apply {
            tag="day_top_bar"
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(16),dp(8),dp(16),dp(8))
        }
        val circleBg=if(day) 0xA6FFFAF0.toInt() else 0x730A0F24
        val circleBorder=if(day) 0x1C1B1A22 else 0x30FFFFFF
        val backBtn=CircleAction(this,"‹",circleBg,ink,circleBorder).apply {
            tag="day_back"
            text=tr("Quay lại")
            contentDescription=tr("Quay lại")
            setOnClickListener { ReferenceUi.press(this);finish() }
        }
        val editBtn=Button(this).apply {
            tag="day_edit"
            text=tr("Sửa")
            contentDescription=tr("Sửa sự kiện")
            isAllCaps=false
            textSize=ReferenceUi.TEXT_ROW
            typeface=DawnArt.semiboldTypeface
            setTextColor(ink)
            val inset=dp(4)
            background=InsetDrawable(
                ReferenceUi.shape(this@DayActivity,circleBg,ReferenceUi.ROUND).apply { setStroke(dp(1),circleBorder) },
                0,inset,0,inset
            )
            stateListAnimator=null
            gravity=Gravity.CENTER
            val min=dp(48)
            minWidth=min;minimumWidth=min;minHeight=min;minimumHeight=min
            setPadding(dp(20),0,dp(20),0)
            setOnClickListener { ReferenceUi.press(this);openEditor() }
        }
        val moreBtn=CircleAction(this,"•••",circleBg,ink,circleBorder).apply {
            tag="day_more"
            text=tr("Tuỳ chọn")
            contentDescription=tr("Tuỳ chọn")
            setOnClickListener { anchor ->
                currentEvent?.let { showMoreMenu(anchor,it) }
            }
        }
        topBar.addView(backBtn,LinearLayout.LayoutParams(dp(48),dp(48)))
        topBar.addView(View(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(0,1,1f))
        topBar.addView(editBtn,LinearLayout.LayoutParams(-2,dp(48)).apply { marginEnd=dp(8) })
        topBar.addView(moreBtn,LinearLayout.LayoutParams(dp(48),dp(48)))
        root.addView(topBar,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))

        // Bottom 3 action pills: Tasks, Notes, Share.
        val bottomDock=FrameLayout(this).apply {
            tag="day_bottom_dock"
            background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(ground and 0x00FFFFFF,ground,ground))
            setPadding(dp(20),dp(24),dp(20),dp(24))
        }
        val pillsRow=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
        }
        pillsRow.addView(actionPill(tr("Việc"),tr("Việc cần làm"),R.drawable.ic_line_plus,"day_action_tasks") {
            currentEvent?.let { openTaskSheet(it) }
        },LinearLayout.LayoutParams(-2,dp(48)))
        pillsRow.addView(actionPill(tr("Ghi chú"),tr("Ghi chú"),R.drawable.ic_line_notes,"day_action_notes") {
            openEditor("editor_notes_input")
        },LinearLayout.LayoutParams(-2,dp(48)).apply { marginStart=dp(8) })
        pillsRow.addView(actionPill(tr("Chia sẻ"),tr("Chia sẻ"),R.drawable.ic_line_share,"day_action_share") {
            currentEvent?.let { EventShare.show(this,it) }
        },LinearLayout.LayoutParams(-2,dp(48)).apply { marginStart=dp(8) })
        val pillsScroll=HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled=false
            overScrollMode=View.OVER_SCROLL_NEVER
            addView(pillsRow,FrameLayout.LayoutParams(-2,-2))
        }
        bottomDock.addView(pillsScroll,FrameLayout.LayoutParams(-1,-2))
        root.addView(bottomDock,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))

        val baseScrollBottom=dp(32)+dp(48)+dp(24)+dp(24)
        body.setPadding(dp(20),0,dp(20),baseScrollBottom)
        if(Build.VERSION.SDK_INT>=30) {
            root.setOnApplyWindowInsetsListener { v,insets ->
                val bars=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left,0,bars.right,0)
                topBar.setPadding(dp(16),bars.top+dp(8),dp(16),dp(8))
                bottomDock.setPadding(dp(20),dp(24),dp(20),bars.bottom+dp(24))
                body.setPadding(dp(20),0,dp(20),baseScrollBottom+bars.bottom)
                insets
            }
        } else {
            root.fitsSystemWindows=true
        }

        setContentView(root)
        root.requestApplyInsets()
        bindEvent(event)
    }

    private fun actionPill(label:String,description:String,iconRes:Int,pillTag:String,onClick:()->Unit):View {
        val day=isDay()
        val ink=pageInk()
        val fill=if(day) 0xB8FFFAF0.toInt() else 0x1FFFFFFF
        val border=if(day) 0x1C1B1A22 else 0x30FFFFFF
        return LinearLayout(this).apply {
            tag=pillTag
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            isClickable=true;isFocusable=true
            contentDescription=description
            minimumHeight=dp(48);minimumWidth=dp(48)
            setPadding(dp(16),0,dp(16),0)
            background=ReferenceUi.shape(this@DayActivity,fill,ReferenceUi.ROUND).apply { setStroke(dp(1),border) }
            addView(ImageView(this@DayActivity).apply {
                setImageDrawable(ReferenceUi.tintedLineDrawable(this@DayActivity,iconRes,ink))
                scaleType=ImageView.ScaleType.FIT_CENTER
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(dp(20),dp(20)).apply { marginEnd=dp(8) })
            addView(text(label,14f,ink).apply {
                typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                maxLines=1
            })
            setOnClickListener { ReferenceUi.press(this);onClick() }
        }
    }

    private fun bindEvent(event:Event) {
        val day=isDay()
        val hasPic=SceneArt.hasPicture(this,event)
        fallbackSky?.visibility=if(hasPic) View.GONE else View.VISIBLE
        if(!hasPic) fallbackSky?.prepareArtwork()
        sceneView.bind(event,day)

        val local=Countdown.eventClock(event,clock)
        val occ=Countdown.occurrence(event,local)
        val under=Countdown.under(event,local)
        val today=LocalDate.now(local)
        builtDay=today

        titleView.text=event.title
        dateView.text=dateLine(event,local)

        val weatherDate=if(under!=null) today else occ.date
        val forecastDay=Weather.forecast?.takeIf { Weather.config.on }?.on(weatherDate)
        if(forecastDay!=null) {
            weatherView.text="${forecastDay.max}° ${forecastDay.words}"
            weatherView.visibility=View.VISIBLE
        } else {
            weatherView.visibility=View.GONE
        }

        bindCount(event,local)
        bindThread(event,local,occ)
    }

    private fun bindCount(event:Event,local:Clock=Countdown.eventClock(event,clock)) {
        val (value,unit)=countDisplay(event,local)
        bindCountText(value,unit)
    }

    internal fun bindCountText(value:String,unit:String) {
        numberView.setCount(value)
        unitView.text=unit
        unitView.visibility=if(unit.isBlank()) View.GONE else View.VISIBLE
    }

    private fun bindThread(event:Event,local:Clock,occ:Occurrence) {
        threadHost.removeAllViews()
        val day=isDay()
        val ground=SceneArt.ground(day)
        val ink=pageInk()
        val muted=pageMuted()
        val today=LocalDate.now(local)
        val tasks=orderedTasks(event,local)

        if(occ.past) {
            // Past event: no "Hôm nay" waiting segment; the disc becomes a small StampArt stamp.
            val stampRow=LinearLayout(this).apply {
                tag="day_past_block"
                orientation=LinearLayout.HORIZONTAL
                gravity=Gravity.TOP
            }
            val waited=ChronoUnit.DAYS.between(event.startDate,occ.date).coerceAtLeast(0L)
            val stamp=MiniStampView(this,event,occ.date,waited,day).apply {
                tag="day_past_stamp"
                contentDescription="${event.title}, ${Countdown.formatDate(occ.date)}"
                isClickable=true;isFocusable=true
                setOnClickListener { ReferenceUi.press(this);EventShare.showStamp(this@DayActivity,event,waited=waited) }
            }
            stampRow.addView(stamp,LinearLayout.LayoutParams(dp(72),(dp(72)*StampArt.TALL).toInt()).apply { marginEnd=dp(16) })

            val details=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
            details.addView(text(tr("Ngày đã tới"),16f,ink,bold=true).apply { tag="day_milestone_title" })
            if(waited>0L) {
                details.addView(text(tr("Đã chờ %s ngày",waited),14f,muted).apply {
                    tag="day_past_waited"
                },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
            }
            addNotesAndLocation(details,event,ink)
            stampRow.addView(details,LinearLayout.LayoutParams(0,-2,1f))
            threadHost.addView(stampRow,LinearLayout.LayoutParams(-1,-2))

            if(tasks.isNotEmpty()) {
                val list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
                val end=Countdown.last(event,local)
                tasks.forEachIndexed { displayIdx,indexed ->
                    list.addView(taskRow(event,indexed.index,indexed.value,end,today,ground,ink,muted,displayIdx),LinearLayout.LayoutParams(-1,-2))
                }
                threadHost.addView(list,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(16) })
            }
            return
        }

        // Future / today / ongoing: ✦ "Hôm nay" → tasks (undated first, then dated) → eclipse/sun disc + notes/location.
        val thread=DayThreadLayout(this).apply { tag="day_thread" }

        val todayRow=LinearLayout(this).apply {
            tag="day_thread_today"
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(32)
        }
        val star=ThreadStarView(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        todayRow.addView(star,LinearLayout.LayoutParams(dp(48),dp(32)))
        val timeLeft=posterTimeLeft(event,local,occ)
        val todayLabel=if(!occ.past && (timeLeft!=null || occ.date!=today)) {
            val pct=(Countdown.progress(event,local)*100f).toInt().coerceIn(0,100)
            val waited=if(Countdown.under(event,local)!=null) tr("đã qua %s%%",pct) else tr("đã chờ %s%%",pct)
            "${tr("Hôm nay")} · $waited"
        } else tr("Hôm nay")
        todayRow.addView(text(todayLabel,14f,muted).apply {
            tag="day_thread_today_text"
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        },LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(4) })
        thread.addView(todayRow,LinearLayout.LayoutParams(-1,-2))

        val end=Countdown.last(event,local)
        if(tasks.isEmpty()) {
            // Keep a quiet vertical thread between Hôm nay and the day's disc — no empty-state text.
            thread.addView(View(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(1,dp(32)))
        } else {
            tasks.forEachIndexed { displayIdx,indexed ->
                thread.addView(taskRow(event,indexed.index,indexed.value,end,today,ground,ink,muted,displayIdx),LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
            }
        }

        val milestoneRow=LinearLayout(this).apply {
            tag="day_milestone"
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.TOP
        }
        val disc=DayDiscView(this,day).apply {
            tag="day_milestone_disc"
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        milestoneRow.addView(disc,LinearLayout.LayoutParams(dp(48),dp(48)))
        val milestoneBody=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(0,dp(12),0,0)
        }
        milestoneBody.addView(text(milestoneHeading(event,local,occ),16f,ink,bold=true).apply {
            tag="day_milestone_title"
        })
        addNotesAndLocation(milestoneBody,event,ink)
        milestoneRow.addView(milestoneBody,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(4) })
        thread.addView(milestoneRow,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })

        threadHost.addView(thread,LinearLayout.LayoutParams(-1,-2))
    }

    private fun milestoneHeading(event:Event,local:Clock,occ:Occurrence):String {
        val under=Countdown.under(event,local)
        val today=LocalDate.now(local)
        val customMessage=event.todayMessage.trim()
        return when {
            customMessage.isNotEmpty() && customMessage!="Hôm nay" -> tr(customMessage)
            under!=null -> Countdown.shortDate(Countdown.last(event,local))
            occ.date==today -> tr("Hôm nay là ngày đó")
            else -> Countdown.shortDate(occ.date)
        }
    }

    private fun addNotesAndLocation(parent:LinearLayout,event:Event,ink:Int) {
        if(event.notes.isNotBlank()) {
            parent.addView(text(event.notes,16f,ink).apply {
                tag="day_notes"
                setLineSpacing(dp(4).toFloat(),1f)
            },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
        }
        if(event.location.isNotBlank()) {
            val locText=event.location.trim()
            val locRow=LinearLayout(this).apply {
                tag="day_location"
                orientation=LinearLayout.HORIZONTAL
                gravity=Gravity.CENTER_VERTICAL
                minimumHeight=dp(48)
                isClickable=true;isFocusable=true
                contentDescription="${tr("Mở bản đồ")}: $locText"
                setOnClickListener { ReferenceUi.press(this);MapsLink.open(this@DayActivity,event.location) }
            }
            locRow.addView(text("📍 ${MapsLink.shortName(locText,80)}",14f,ink).apply {
                setLineSpacing(dp(4).toFloat(),1f)
            },LinearLayout.LayoutParams(-1,-2))
            parent.addView(locRow,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
        }
    }

    private fun taskRow(
        event:Event,
        originalIndex:Int,
        item:CheckItem,
        end:LocalDate,
        today:LocalDate,
        ground:Int,
        ink:Int,
        muted:Int,
        displayIndex:Int
    ):View {
        val name=StudyPlan.stripPrefix(item.text)
        val due=StudyPlan.due(item,end)
        val time=StudyPlan.time(item)
        val left=due?.let { ChronoUnit.DAYS.between(today,it) }
        val minutes=if(left==0L && time!=null) ChronoUnit.MINUTES.between(LocalTime.now(Countdown.eventClock(event,clock)).withSecond(0).withNano(0),time) else null
        val row=LinearLayout(this).apply {
            tag="day_task_row_$displayIndex"
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(56)
        }
        val check=TaskCircleView(this,item.done,ground,muted).apply {
            tag="day_task_check_$displayIndex"
            contentDescription=if(item.done) tr("Bỏ đánh dấu: %s",name) else tr("Đánh dấu xong: %s",name)
            isClickable=true;isFocusable=true
            setOnClickListener {
                ReferenceUi.press(this)
                tickTask(event,originalIndex,!item.done)
            }
        }
        row.addView(check,LinearLayout.LayoutParams(dp(48),dp(48)))

        val detail=if(item.done) tr("Đã xong") else listOfNotNull(
            due?.let { Countdown.shortDate(it) },
            time?.format(StudyPlan.CLOCK),
            item.every.takeIf { it!=RepeatUnit.NONE }?.let { StudyPlan.everyName(it).lowercase(Lang.locale) }
        ).joinToString(" · ")

        val labels=LinearLayout(this).apply {
            tag="day_task_label_$displayIndex"
            orientation=LinearLayout.VERTICAL
            gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(48)
            isClickable=true;isFocusable=true
            contentDescription=listOf(name,detail,item.note).filter { it.isNotBlank() }.joinToString(", ")
            setOnClickListener { ReferenceUi.press(this);openTaskSheet(event) }
        }
        labels.addView(text(name,16f,ink).apply {
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            maxLines=2;ellipsize=TextUtils.TruncateAt.END
        })
        if(detail.isNotBlank()) {
            labels.addView(text(detail,14f,muted).apply {
                maxLines=1;ellipsize=TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
        }
        if(item.note.isNotBlank()) {
            labels.addView(text(item.note,12f,muted).apply {
                maxLines=2;ellipsize=TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
        }
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(4);marginEnd=dp(8) })

        if(!item.done && left!=null) {
            val lateColor=if(isDay()) 0xFFB32A20.toInt() else 0xFFFF8A78.toInt()
            val countLayout=LinearLayout(this).apply {
                orientation=LinearLayout.HORIZONTAL
                gravity=Gravity.BOTTOM or Gravity.END
                isBaselineAligned=false
            }
            when {
                left<0L || (minutes!=null && minutes<0L) -> {
                    val label=when {
                        left<0L -> tr("Trễ %s ngày",-left)
                        minutes!!<=-60L -> tr("Trễ %s giờ",-minutes/60)
                        else -> tr("Trễ %s phút",-minutes)
                    }
                    countLayout.addView(text(label,14f,lateColor).apply {
                        typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                    })
                }
                left==0L && (minutes==null || minutes==0L) -> {
                    countLayout.addView(text(tr(if(minutes==null) "Hôm nay" else "Bây giờ"),14f,ink).apply {
                        typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                    })
                }
                else -> {
                    val unit=if(minutes==null) CountUnit.DAYS else if(minutes>=60L) CountUnit.HOURS else CountUnit.MINUTES
                    val count=if(minutes==null) left else if(minutes>=60L) minutes/60 else minutes
                    countLayout.addView(text(count.toString(),28f,ink).apply {
                        typeface=if(isDay()) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
                        fontFeatureSettings="tnum";letterSpacing=-0.03f
                    })
                    countLayout.addView(text(Lang.unit(unit,count),14f,muted),LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(4) })
                }
            }
            row.addView(countLayout,LinearLayout.LayoutParams(-2,-2))
        }
        return row
    }

    private fun tickTask(event:Event,index:Int,done:Boolean) {
        val fresh=loadEvent() ?: return
        if(index !in fresh.checklist.indices) return
        val ticked=StudyPlan.tick(fresh,index,done)
        val saved=store.save(fresh.copy(checklist=ticked))
        CalendarSync.syncSingleEvent(this,saved.id)
        eventsChanged("Việc cần làm")
        currentEvent=saved
        builtChanges=App.changes
        bindEvent(saved)
    }

    private fun openTaskSheet(event:Event) {
        var current=loadEvent() ?: event
        TaskSheet.show(this,current,onTimed=::askNotifications) { items ->
            val saved=store.save(current.copy(checklist=items))
            CalendarSync.syncSingleEvent(this,saved.id)
            eventsChanged("Việc cần làm")
            current=saved
            currentEvent=saved
            builtChanges=App.changes
            bindEvent(saved)
        }
    }

    private fun openEditor(showRow:String?=null) {
        val id=currentEvent?.id ?: eventId
        val launch=Intent(this,EventEditorActivity::class.java).putExtra("event_id",id)
        if(widgetId!=AppWidgetManager.INVALID_APPWIDGET_ID) launch.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId)
        if(showRow!=null) launch.putExtra("show_row",showRow)
        startActivity(launch)
    }

    private fun showMoreMenu(anchor:View,event:Event) {
        EventActions.showMenu(
            this,store,anchor,event,
            onTasks={ openTaskSheet(event) },
            onUpdated={ loadEvent()?.let { currentEvent=it;builtChanges=App.changes;bindEvent(it) } },
            onRemoved={ finish() }
        )
    }

    private fun eventsChanged(reason:String) = EventActions.notifyChanged(this,reason)

    private fun askNotifications() {
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
            launchingChild=true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),REQUEST_NOTIFICATIONS)
        }
    }
}

/** Vertical thread connecting the Hôm nay star, tasks, and the event eclipse/sun disc. */
private class DayThreadLayout(context:Context):LinearLayout(context) {
    private val d=resources.displayMetrics.density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE
        strokeCap=Paint.Cap.ROUND
        strokeWidth=2f*d
    }
    private val colors=intArrayOf(0xFF5B7CFF.toInt(),0xFFC65A4A.toInt(),0xFFF0B070.toInt())
    private val stops=floatArrayOf(0f,0.6f,1f)
    private var lineTop=0f
    private var lineBottom=0f
    private var lineX=24f*d

    init {
        orientation=VERTICAL
        clipChildren=false;clipToPadding=false
    }

    override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
        super.onLayout(changed,l,t,r,b)
        if(childCount<2) { paint.shader=null;return }
        val first=getChildAt(0)
        val last=getChildAt(childCount-1)
        lineX=24f*d
        lineTop=first.top+first.height/2f
        // Extend slightly past the eclipse/sun disc center just like du-man.html.
        lineBottom=minOf(height.toFloat(),last.top+24f*d+24f*d)
        paint.shader=if(lineBottom>lineTop) LinearGradient(lineX,lineTop,lineX,lineBottom,colors,stops,Shader.TileMode.CLAMP) else null
    }

    override fun dispatchDraw(canvas:Canvas) {
        if(paint.shader!=null && lineBottom>lineTop) {
            canvas.drawLine(lineX,lineTop,lineX,lineBottom,paint)
        }
        super.dispatchDraw(canvas)
    }
}

/** 4-point blue star at the top of the waiting thread ("Hôm nay"). */
private class ThreadStarView(context:Context):View(context) {
    private val d=resources.displayMetrics.density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL;color=0xFF5B7CFF.toInt() }
    private val path=Path()
    override fun onDraw(canvas:Canvas) {
        if(width<=0 || height<=0) return
        DawnArt.drawFourPointStar(canvas,width/2f,height/2f,9f*d,paint,path)
    }
}

/** Task checkbox circle sitting on the thread with a ground-colored halo so the line stops cleanly. */
private class TaskCircleView(context:Context,private val done:Boolean,private val ground:Int,private val muted:Int):View(context) {
    private val d=resources.displayMetrics.density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick=Path()

    override fun onDraw(canvas:Canvas) {
        val cx=width/2f;val cy=height/2f
        if(cx<=0f || cy<=0f) return
        val r=12f*d
        paint.style=Paint.Style.FILL
        paint.color=ground
        canvas.drawCircle(cx,cy,r+5f*d,paint)
        if(done) {
            paint.color=ReferenceUi.ACCENT
            canvas.drawCircle(cx,cy,r,paint)
            paint.style=Paint.Style.STROKE
            paint.strokeWidth=2.2f*d
            paint.strokeCap=Paint.Cap.ROUND
            paint.strokeJoin=Paint.Join.ROUND
            paint.color=ReferenceUi.ON_ACCENT
            tick.reset()
            tick.moveTo(cx-4.5f*d,cy+0.5f*d)
            tick.lineTo(cx-1.2f*d,cy+3.8f*d)
            tick.lineTo(cx+4.8f*d,cy-3.5f*d)
            canvas.drawPath(tick,paint)
        } else {
            paint.style=Paint.Style.STROKE
            paint.strokeWidth=1.7f*d
            paint.color=muted
            canvas.drawCircle(cx,cy,r-0.85f*d,paint)
        }
    }
}

/** Eclipse (Night/Rain) or Sun (Day) disc marking the event's arrival on the thread. */
private class DayDiscView(context:Context,private val day:Boolean):View(context) {
    private val d=resources.displayMetrics.density
    private val glowPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    private val discPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.FILL
        color=if(day) 0xFFFFD98A.toInt() else 0xFF07080D.toInt()
    }
    private val ringPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE
        strokeWidth=2f*d
        color=if(day) Color.WHITE else 0xFFFFE9CF.toInt()
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        if(w<=0 || h<=0) return
        val cx=w/2f;val cy=h/2f;val glowR=24f*d
        glowPaint.shader=RadialGradient(
            cx,cy,glowR,
            if(day) intArrayOf(0xCCFFB75E.toInt(),0x66FFB75E,0x00FFB75E)
            else intArrayOf(0xCCFF9A5C.toInt(),0x66FF9A5C,0x00FF9A5C),
            floatArrayOf(0.55f,0.78f,1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas:Canvas) {
        val cx=width/2f;val cy=height/2f
        if(cx<=0f || cy<=0f) return
        val r=14f*d
        canvas.drawCircle(cx,cy,24f*d,glowPaint)
        canvas.drawCircle(cx,cy,r,discPaint)
        canvas.drawCircle(cx,cy,r,ringPaint)
    }
}

/** Small [StampArt] stamp shown in place of the eclipse/sun disc for events that have already passed. */
private class MiniStampView(
    context:Context,
    private val event:Event,
    private val date:LocalDate,
    private val waited:Long,
    private val light:Boolean
):View(context) {
    private var print:StampArt.Print?=null
    private var plan:StampArt.Plan?=null

    init {
        val picId=StampArt.pictureOf(event)
        ArtworkQueue.render(this,{ StampArt.kept(resources,picId) }) {
            print=it
            invalidate()
        }
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        if(w>0) plan=StampArt.Plan(w.toFloat(),event,date,waited)
    }

    override fun onDetachedFromWindow() {
        ArtworkQueue.cancel(this)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas:Canvas) {
        val at=plan ?: return
        StampArt.paper(canvas,at,shadow=light)
        print?.let {
            StampArt.picture(canvas,at,it.picture)
            StampArt.mark(canvas,at,it)
        }
    }
}
