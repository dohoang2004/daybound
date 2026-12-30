package vn.ngayden.countdown

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

class EventEditorActivity:Screen() {
    companion object {
        private const val ADD_HEADER_TOP_DP=240f
        private const val ADD_HEADER_SHORT_TOP_DP=140f
        private const val DETAIL_HEADER_TOP_DP=176f
        private const val SCENE_DEBOUNCE_MS=250L
    }

    override val bg get()=SceneArt.ground(isDay())
    private lateinit var store:EventStore
    private lateinit var initial:Event
    private lateinit var draft:Event
    private lateinit var titleInput:EditText
    private var detailMode=false
    private var startedInDetail=false
    private var viewedMonth:YearMonth=YearMonth.now()
    private var fallbackSky:V7PosterView?=null
    private var sceneView:SceneView?=null
    private var inlineCalendar:MonthCalendarView?=null
    private var sceneStrip:HorizontalScrollView?=null
    private var autoSceneTile:SceneTileView?=null
    private var photoSceneTile:SceneTileView?=null
    private val sceneTiles=mutableListOf<Pair<StampArt.Scene,SceneTileView>>()
    private var activeReminderDialog:Dialog?=null
    private var syncingLabels=false
    private var suggestLocation=false
    private val labels=mutableListOf<()->Unit>()
    private val handler=Handler(Looper.getMainLooper())
    private val titleSceneSync=Runnable {
        if(!isDestroyed && !isFinishing) {
            if(detailMode) syncSceneStrip(reloadHeader=true) else bindHeaderScene()
            syncLabels()
        }
    }
    private var shells=Shells()
    private var formReady=false

    private fun isDay():Boolean = ReferenceUi.theme==AppTheme.LIGHT
    private fun pageInk():Int = if(isDay()) 0xFF1B1A22.toInt() else 0xFFF2F0EC.toInt()
    private fun pageMuted():Int = if(isDay()) 0xFF575144.toInt() else 0xFFBCBAC6.toInt()

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        store=EventStore(this)
        val eventId=intent.getLongExtra("event_id",0L)
        val showRowTag=intent.getStringExtra("show_row")
        val prefill=if(eventId==0L) intent.getStringExtra("prefill_event")?.let { runCatching { EventCodec.decode(JSONObject(it)) }.getOrNull() } else null
        val loaded=when {
            eventId!=0L -> store.events().find { it.id==eventId } ?: store.newEvent()
            prefill!=null -> store.newEvent().copy(
                title=prefill.title,
                date=prefill.date,
                time=prefill.time,
                lunar=prefill.lunar,
                repeat=prefill.repeat
            )
            showRowTag=="editor_toggle_milestones" -> store.newEvent().copy(date=LocalDate.now().minusDays(30))
            else -> store.newEvent()
        }
        initial=state?.getString("initial")?.let { runCatching { EventCodec.decode(JSONObject(it)) }.getOrNull() } ?: loaded
        draft=state?.getString("draft")?.let { runCatching { EventCodec.decode(JSONObject(it)) }.getOrNull() } ?: loaded
        val detailRequired=eventId!=0L || (showRowTag!=null && showRowTag!="editor_quick_holidays" && showRowTag!="editor_title_input")
        startedInDetail=state?.getBoolean("started_in_detail") ?: detailRequired
        detailMode=state?.getBoolean("detail_mode") ?: detailRequired
        viewedMonth=state?.getString("viewed_month")?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.from(draft.date)
        val pickImport=state==null && intent.getBooleanExtra("pick_import",false)
        if(pickImport) window.decorView.post { importFile() }
        onBack { handleBack() }
        val openKeyboard=state==null && !detailMode && showRowTag==null && !pickImport
        buildCurrentMode(openKeyboard=openKeyboard)
        if(state==null && showRowTag!=null) window.decorView.postDelayed({ showRow(showRowTag) },420L)
        TaskSheet.readState(state)?.let { restored ->
            window.decorView.post {
                if(!isDestroyed && !isFinishing) openTaskSheet(restore=restored)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        fallbackSky?.prepareArtwork()
    }

    override fun onStop() {
        fallbackSky?.releaseArtwork()
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacks(titleSceneSync)
        fallbackSky?.releaseArtwork()
        fallbackSky=null
        activeReminderDialog=null
        super.onDestroy()
    }

    override fun onSaveInstanceState(out:Bundle) {
        out.putString("initial",EventCodec.encode(initial).toString())
        out.putString("draft",EventCodec.encode(collect()).toString())
        out.putBoolean("detail_mode",detailMode)
        out.putBoolean("started_in_detail",startedInDetail)
        out.putString("viewed_month",(inlineCalendar?.currentMonth ?: viewedMonth).toString())
        TaskSheet.saveState(this,out)
        super.onSaveInstanceState(out)
    }

    private fun switchMode(toDetail:Boolean) {
        draft=collect()
        viewedMonth=inlineCalendar?.currentMonth ?: viewedMonth
        ReferenceUi.hideKeyboard(this)
        detailMode=toDetail
        buildCurrentMode(openKeyboard=false)
    }

    private fun buildCurrentMode(openKeyboard:Boolean=false) {
        formReady=false
        shells.stop()
        shells=Shells()
        handler.removeCallbacks(titleSceneSync)
        fallbackSky?.releaseArtwork()
        fallbackSky=null
        sceneView=null
        inlineCalendar=null
        sceneStrip=null
        autoSceneTile=null
        photoSceneTile=null
        sceneTiles.clear()
        if(detailMode) buildDetail() else buildAdd(openKeyboard)
        shells.settle(false)
        formReady=true
    }

    private fun handleBack() {
        if(!detailMode && inlineCalendar?.closeWheels()==true) return
        if(detailMode && draft.id==0L && !startedInDetail) {
            switchMode(toDetail=false)
            return
        }
        if(hasUnsavedChanges() && (detailMode || collect().title.isNotBlank())) saveEvent(fromBack=true)
        else { ReferenceUi.hideKeyboard(this);finish() }
    }

    private fun showRow(tag:String) {
        if(isDestroyed || isFinishing) return
        if(!detailMode && tag!="editor_quick_holidays" && tag!="editor_title_input") {
            switchMode(toDetail=true)
        }
        when(tag) {
            "editor_toggle_milestones","editor_toggle_notify" -> { reminderPicker();return }
            "editor_toggle_workdays" -> { modifiersPicker();return }
            "editor_notes_input" -> { notesSheet();return }
            "editor_row_study" -> { studyPlanSheet();return }
            "editor_quick_holidays" -> { quickPicksSheet();return }
        }
        val row=window.decorView.findViewWithTag<View>(tag) ?: return
        row.requestRectangleOnScreen(android.graphics.Rect(0,-dp(120),row.width,row.height+dp(160)))
        if(row is EditText) { row.requestFocus();row.setSelection(row.length()) }
        else { row.isPressed=true;row.postDelayed({ row.isPressed=false },500L) }
    }

    private fun collect():Event =
        draft.copy(title=if(::titleInput.isInitialized) titleInput.text.toString() else draft.title)

    private fun hasUnsavedChanges():Boolean = collect()!=initial

    private fun syncLabels() {
        syncingLabels=true
        try { labels.forEach { it() } } finally { syncingLabels=false }
        shells.settle(formReady)
    }

    private fun mutate(change:(Event)->Event) {
        val before=collect()
        val after=Countdown.fit(change(before))
        draft=after
        if(before.date!=after.date) {
            viewedMonth=YearMonth.from(after.date)
            inlineCalendar?.selectDate(after.date,jumpToMonth=true)
        }
        syncLabels()
        if(before.photo!=after.photo || before.photoEnabled!=after.photoEnabled || before.icon!=after.icon || before.title!=after.title) {
            if(detailMode) syncSceneStrip(reloadHeader=true) else bindHeaderScene(after)
        }
    }

    private fun bindHeaderScene(event:Event=collect()) {
        val day=isDay()
        val hasPic=SceneArt.hasPicture(this,event)
        fallbackSky?.visibility=if(hasPic) View.GONE else View.VISIBLE
        if(!hasPic) fallbackSky?.prepareArtwork()
        sceneView?.bind(event,day)
    }

    private fun syncSceneStrip(reloadHeader:Boolean) {
        val current=collect()
        val autoScene=StampArt.autoSceneOf(current)
        val hasPhoto=SceneArt.hasCustomPhoto(this,current)
        val chosen=current.chosenScene
        autoSceneTile?.let { tile ->
            tile.setScene(autoScene)
            tile.isSelected=chosen.isEmpty() && !hasPhoto
            tile.invalidate()
        }
        sceneTiles.forEach { (scene,tile) ->
            tile.isSelected=!hasPhoto && chosen==scene.name
            tile.invalidate()
        }
        photoSceneTile?.let { tile ->
            tile.setPhoto(if(hasPhoto) current.photoFile else "")
            tile.isSelected=hasPhoto
            tile.invalidate()
        }
        loadVisibleSceneTiles()
        if(reloadHeader) bindHeaderScene(current)
    }

    private fun loadVisibleSceneTiles() {
        val strip=sceneStrip ?: return
        val row=strip.getChildAt(0) as? LinearLayout ?: return
        val scrollX=strip.scrollX
        val viewW=if(strip.width>0) strip.width else resources.displayMetrics.widthPixels
        val preloadPx=dp(120)
        val minX=scrollX-preloadPx
        val maxX=scrollX+viewW+preloadPx
        val laidOut=row.width>0
        for(i in 0 until row.childCount) {
            val child=row.getChildAt(i) as? SceneTileView ?: continue
            val visible=if(laidOut) child.right>=minX && child.left<=maxX else i<6
            if(visible) child.ensureLoaded()
        }
    }

    private fun scrollSelectedSceneIntoView() {
        val strip=sceneStrip ?: return
        val row=strip.getChildAt(0) as? LinearLayout ?: return
        val target=(0 until row.childCount).map { row.getChildAt(it) }.firstOrNull { it.isSelected } ?: return
        if(strip.width<=0) return
        val left=strip.scrollX;val right=left+strip.width
        if(target.left<left || target.right>right) {
            strip.scrollTo((target.left-(strip.width-target.width)/2).coerceAtLeast(0),0)
        }
        loadVisibleSceneTiles()
    }

    private fun addDateLabel(date:LocalDate):String {
        val base=if(Lang.english) {
            date.format(DateTimeFormatter.ofPattern("EEEE, MMM d",Lang.locale))
        } else {
            val dow=when(date.dayOfWeek) {
                DayOfWeek.MONDAY -> "Thứ Hai"
                DayOfWeek.TUESDAY -> "Thứ Ba"
                DayOfWeek.WEDNESDAY -> "Thứ Tư"
                DayOfWeek.THURSDAY -> "Thứ Năm"
                DayOfWeek.FRIDAY -> "Thứ Sáu"
                DayOfWeek.SATURDAY -> "Thứ Bảy"
                DayOfWeek.SUNDAY -> "Chủ nhật"
            }
            "$dow, ${date.dayOfMonth} tháng ${date.monthValue}"
        }
        return if(draft.lunar) {
            val moon=Lunar.fromSolar(date)
            "$base${tr(" · %s/%s âm",moon.day,moon.month)}"
        } else base
    }

    private fun addDaysLeftLabel(date:LocalDate):String {
        val diff=Countdown.daysUntil(date)
        return if(diff==0L) tr("Hôm nay") else "${Countdown.number(diff)} ${Countdown.caption(diff)}"
    }

    private fun detailDateText():String {
        val start=Countdown.shortDate(draft.date)
        val base=if(draft.lasts>0) {
            "$start ${tr("tới %s",Countdown.shortDate(draft.date.plusDays(draft.lasts.toLong())))}"
        } else if(draft.date.year!=LocalDate.now().year) {
            Countdown.shortDateWithYear(draft.date)
        } else {
            start
        }
        return if(draft.lunar) {
            val moon=Lunar.fromSolar(draft.date)
            "$base${tr(" · %s/%s âm",moon.day,moon.month)}"
        } else base
    }

    private fun remindersSummary():String {
        if(!draft.notify) return tr("Tắt")
        val before=draft.reminders.filter { it>0L }
        return if(draft.time==null) {
            val clk=ReminderPlanner.alertTime(draft).format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT))
            if(before.isEmpty()) clk else "${Sheets.remindersName(before)}, $clk"
        } else {
            if(before.isEmpty()) tr("Đúng giờ") else Sheets.remindersName(before)
        }
    }

    private fun skippingSummary():String {
        val workdays=draft.skipHolidays && 6 in draft.excludedWeekdays && 7 in draft.excludedWeekdays
        if(workdays && draft.excludedWeekdays==setOf(6,7) && draft.excludedDates.isEmpty()) return tr("Chỉ tính ngày làm việc")
        if(draft.excludedWeekdays.isEmpty() && draft.excludedDates.isEmpty() && !draft.skipHolidays) return tr("Không")
        return Sheets.skippingName(draft.excludedWeekdays,draft.excludedDates)
    }

    private fun notesSummary():String {
        val clean=draft.notes.trim().replace('\n',' ')
        return if(clean.isEmpty()) tr("Thêm ghi chú") else if(clean.length>26) clean.take(26)+"…" else clean
    }

    // ---- Part C: Add screen (c2-4) ----

    private fun buildAdd(openKeyboard:Boolean) {
        labels.clear()
        val day=isDay()
        val ground=SceneArt.ground(day)
        val ink=pageInk()
        val muted=pageMuted()
        window.decorView.background=ColorDrawable(ground)
        if(Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false)
        if(Build.VERSION.SDK_INT>=29) window.isNavigationBarContrastEnforced=false
        ReferenceUi.applySystemBars(window,light=day,barColor=Color.TRANSPARENT)

        val root=FrameLayout(this).apply { setBackgroundColor(ground) }
        val scrollContent=FrameLayout(this).apply { setBackgroundColor(ground) }
        val sky=V7PosterView(this,day).apply { tag="editor_fallback_sky" }
        fallbackSky=sky
        scrollContent.addView(sky,FrameLayout.LayoutParams(-1,-2))
        val sc=SceneView(this,day,offsetDp=-150f,fadeStartDp=150f,fadeEndDp=380f).apply { tag="editor_scene" }
        sceneView=sc
        val sceneHeightPx=maxOf(resources.displayMetrics.heightPixels,dp(640))
        scrollContent.addView(sc,FrameLayout.LayoutParams(-1,sceneHeightPx))
        if(ReferenceUi.rain) scrollContent.addView(RainView(this),FrameLayout.LayoutParams(-1,-1))

        val body=LinearLayout(this).apply {
            tag=ReferenceUi.SHEET_BODY
            orientation=LinearLayout.VERTICAL
            clipChildren=false;clipToPadding=false
            setPadding(0,0,0,dp(24))
            isFocusableInTouchMode=true
        }
        val screenHeightDp=resources.displayMetrics.heightPixels/resources.displayMetrics.density
        val headerTopDp=if(screenHeightDp<720f) ADD_HEADER_SHORT_TOP_DP else ADD_HEADER_TOP_DP
        val topSpacerPx=(headerTopDp*resources.displayMetrics.density).toInt()
        body.addView(View(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(-1,topSpacerPx))

        // Title (32sp with thin hairline underline and accent cursor) + date/days-left line.
        val nameBlock=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(20),0,dp(20),0)
        }
        titleInput=EditText(this).apply {
            tag="editor_title_input"
            setText(draft.title)
            hint=tr("Tên sự kiện")
            background=null
            ReferenceUi.caret(this)
            textSize=32f
            typeface=DawnArt.semiboldTypeface
            letterSpacing=-0.015f
            setTextColor(ink)
            setHintTextColor(muted)
            includeFontPadding=false
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setHorizontallyScrolling(false);minLines=1;maxLines=3
            setPadding(0,0,0,0)
            filters=arrayOf(InputFilter.LengthFilter(Event.MAX_TITLE_LENGTH))
        }
        titleInput.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {}
            override fun afterTextChanged(s:Editable?) {
                handler.removeCallbacks(titleSceneSync)
                handler.postDelayed(titleSceneSync,SCENE_DEBOUNCE_MS)
            }
        })
        nameBlock.addView(titleInput,LinearLayout.LayoutParams(-1,-2))

        val underlineColor=Color.argb(90,Color.red(ink),Color.green(ink),Color.blue(ink))
        val underlineH=(1.5f*resources.displayMetrics.density).toInt().coerceAtLeast(1)
        nameBlock.addView(View(this).apply {
            setBackgroundColor(underlineColor)
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },LinearLayout.LayoutParams(-1,underlineH).apply { topMargin=dp(8) })

        val summaryRow=LinearLayout(this).apply {
            tag="editor_add_date_summary"
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
        }
        val dateLabel=text("",14f,ink).apply {
            tag="editor_add_date_label"
            maxLines=2;ellipsize=TextUtils.TruncateAt.END
        }
        val daysLeft=text("",14f,ink,bold=true).apply {
            tag="editor_add_days_left"
            gravity=Gravity.END
            maxLines=1
        }
        summaryRow.addView(dateLabel,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(8) })
        summaryRow.addView(daysLeft,LinearLayout.LayoutParams(-2,-2))
        labels.add {
            dateLabel.text=addDateLabel(draft.date)
            daysLeft.text=addDaysLeftLabel(draft.date)
        }
        nameBlock.addView(summaryRow,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) })
        body.addView(nameBlock,LinearLayout.LayoutParams(-1,-2))

        // Embedded month calendar (shared MonthCalendarView, not a dialog/sheet).
        val calWrap=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(20),0,dp(20),0)
        }
        val cal=MonthCalendarView(
            context=this,
            initialDate=draft.date,
            initialMonth=viewedMonth,
            embedded=true,
            onDateSelected={ picked ->
                viewedMonth=YearMonth.from(picked)
                mutate { it.copy(date=picked) }
            },
            onMonthChanged={ m -> viewedMonth=m }
        ).apply { tag="editor_inline_calendar" }
        inlineCalendar=cal
        calWrap.addView(cal,LinearLayout.LayoutParams(-1,-2))
        body.addView(calWrap,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(16) })

        // Horizontal chips: Nhắc, Lặp lại, Việc, Ghi chú, Ngày lễ.
        buildAddChips(body,day,ink)

        // "Thêm chi tiết ⌄" row switching to Detail mode in the same Activity.
        val moreRow=LinearLayout(this).apply {
            tag="editor_more_toggle"
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(48)
            isClickable=true;isFocusable=true
            background=ReferenceUi.rowBackground()
            setPadding(dp(20),dp(12),dp(20),dp(12))
            contentDescription=tr("Thêm chi tiết")
            addView(text(tr("Thêm chi tiết"),16f,ink,bold=true),LinearLayout.LayoutParams(0,-2,1f))
            addView(ChevronView(this@EventEditorActivity,ink).apply {
                rotation=90f
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(dp(10),dp(16)))
            setOnClickListener { ReferenceUi.press(this);switchMode(toDetail=true) }
        }
        body.addView(moreRow,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) })

        scrollContent.addView(body,FrameLayout.LayoutParams(-1,-2))
        val scroll=ScrollView(this).apply {
            tag="editor_scroll"
            isVerticalScrollBarEnabled=false
            isFillViewport=true
            clipToPadding=false
            setBackgroundColor(ground)
            addView(scrollContent,FrameLayout.LayoutParams(-1,-2))
        }
        root.addView(scroll,FrameLayout.LayoutParams(-1,-1))
        val topFade=addTopFade(root,scroll,ground,(headerTopDp-80f).coerceAtLeast(48f),headerTopDp)

        // Top floating bar: circular × (editor_close) + accent pill Thêm (editor_save).
        val topBar=LinearLayout(this).apply {
            tag="editor_header_bar"
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(16),dp(8),dp(16),dp(8))
        }
        val circleBg=if(day) 0xA6FFFAF0.toInt() else 0x730A0F24
        val circleBorder=if(day) 0x1C1B1A22 else 0x30FFFFFF
        val closeBtn=CircleAction(this,"×",circleBg,ink,circleBorder).apply {
            tag="editor_close"
            text=tr("Hủy")
            contentDescription=tr("Đóng")
            setOnClickListener {
                ReferenceUi.press(this)
                ReferenceUi.hideKeyboard(this@EventEditorActivity)
                if(hasUnsavedChanges() && collect().title.isNotBlank()) askToSave { saveEvent() } else finish()
            }
        }
        val addBtn=ReferenceUi.headerButton(this,tr("Thêm")) {
            ReferenceUi.hideKeyboard(this@EventEditorActivity)
            saveEvent()
        }.apply {
            tag="editor_save"
            contentDescription=tr("Thêm sự kiện")
        }
        topBar.addView(closeBtn,LinearLayout.LayoutParams(dp(48),dp(48)))
        topBar.addView(View(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(0,1,1f))
        topBar.addView(addBtn,LinearLayout.LayoutParams(-2,dp(48)))
        root.addView(topBar,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))

        if(Build.VERSION.SDK_INT>=30) {
            root.setOnApplyWindowInsetsListener { v,insets ->
                val bars=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                val keyboard=insets.isVisible(WindowInsets.Type.ime())
                v.setPadding(bars.left,0,bars.right,if(keyboard) bars.bottom else 0)
                topBar.setPadding(dp(16),bars.top+dp(8),dp(16),dp(8))
                topFade.layoutParams=(topFade.layoutParams as FrameLayout.LayoutParams).apply { height=bars.top+dp(96) }
                body.setPadding(0,0,0,dp(24)+if(keyboard) 0 else bars.bottom)
                if(keyboard && titleInput.hasFocus()) {
                    scroll.post { titleInput.requestRectangleOnScreen(android.graphics.Rect(0,-dp(64),titleInput.width,titleInput.height+dp(64))) }
                }
                insets
            }
        } else {
            root.fitsSystemWindows=true
        }

        setContentView(root)
        root.requestApplyInsets()
        syncLabels()
        bindHeaderScene()

        if(openKeyboard) {
            titleInput.requestFocus()
            titleInput.setSelection(titleInput.length())
            titleInput.post {
                if(!isDestroyed && !isFinishing) {
                    getSystemService(InputMethodManager::class.java)?.showSoftInput(titleInput,InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
    }

    private fun buildAddChips(body:LinearLayout,day:Boolean,ink:Int) {
        val fill=if(day) 0xB8FFFAF0.toInt() else 0x1FFFFFFF
        val border=if(day) 0x1C1B1A22 else 0x30FFFFFF
        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
        }
        fun chip(
            chipTag:String,
            iconRes:Int,
            label:()->String,
            active:()->Boolean,
            onClick:(View)->Unit
        ) {
            val icon=ImageView(this).apply {
                setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,iconRes,ink))
                scaleType=ImageView.ScaleType.FIT_CENTER
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val tv=text("",14f,ink).apply {
                typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                maxLines=1
            }
            val pill=LinearLayout(this).apply {
                tag=chipTag
                orientation=LinearLayout.HORIZONTAL
                gravity=Gravity.CENTER_VERTICAL
                isClickable=true;isFocusable=true
                minimumHeight=dp(44)
                setPadding(dp(16),0,dp(16),0)
                addView(icon,LinearLayout.LayoutParams(dp(18),dp(18)).apply { marginEnd=dp(8) })
                addView(tv,LinearLayout.LayoutParams(-2,-2))
                setOnClickListener { ReferenceUi.press(this);ReferenceUi.hideKeyboard(this@EventEditorActivity);onClick(this) }
            }
            labels.add {
                val txt=label()
                val on=active()
                tv.text=txt
                pill.contentDescription=txt
                pill.isSelected=on
                pill.background=ReferenceUi.shape(this,fill,ReferenceUi.ROUND).apply {
                    setStroke(dp(if(on) 2 else 1),if(on) ReferenceUi.ACCENT else border)
                }
            }
            row.addView(pill,LinearLayout.LayoutParams(-2,dp(44)).apply { if(row.childCount>0) marginStart=dp(8) })
        }

        chip("editor_chip_reminders",R.drawable.ic_line_bell,
            { if(draft.notify) remindersSummary() else tr("Nhắc") },
            { draft.notify }
        ) { reminderPicker() }

        chip("editor_chip_repeat",R.drawable.ic_line_repeat,
            { if(draft.repeat==RepeatUnit.NONE) tr("Lặp lại") else Countdown.repeatLabel(draft) },
            { draft.repeat!=RepeatUnit.NONE }
        ) { anchor -> repeatMenu(anchor) }

        chip("editor_chip_tasks",R.drawable.ic_line_check,
            { if(draft.checklist.isEmpty()) tr("Việc") else tr("%s/%s việc",draft.checklist.count { it.done },draft.checklist.size) },
            { draft.checklist.isNotEmpty() }
        ) { openTaskSheet() }

        chip("editor_chip_notes",R.drawable.ic_line_notes,
            {
                val clean=draft.notes.trim().replace('\n',' ')
                if(clean.isEmpty()) tr("Ghi chú") else if(clean.length>16) clean.take(16)+"…" else clean
            },
            { draft.notes.isNotBlank() }
        ) { notesSheet() }

        chip("editor_quick_holidays",R.drawable.ic_line_star,
            { tr("Ngày lễ") },
            { false }
        ) { quickPicksSheet() }

        val scroller=HorizontalScrollView(this).apply {
            tag="editor_add_chips"
            isHorizontalScrollBarEnabled=false
            clipToPadding=false
            setPadding(dp(20),dp(4),dp(20),dp(4))
            addView(row,FrameLayout.LayoutParams(-2,-2))
        }
        body.addView(scroller,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) })
    }

    // ---- Part B: Detail screen (c2-5) ----

    private fun buildDetail() {
        labels.clear()
        sceneTiles.clear()
        val day=isDay()
        val ground=SceneArt.ground(day)
        val ink=pageInk()
        val muted=pageMuted()
        window.decorView.background=ColorDrawable(ground)
        if(Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false)
        if(Build.VERSION.SDK_INT>=29) window.isNavigationBarContrastEnforced=false
        ReferenceUi.applySystemBars(window,light=day,barColor=Color.TRANSPARENT)

        val root=FrameLayout(this).apply { setBackgroundColor(ground) }
        val scrollContent=FrameLayout(this).apply { setBackgroundColor(ground) }
        val sky=V7PosterView(this,day).apply { tag="editor_fallback_sky" }
        fallbackSky=sky
        scrollContent.addView(sky,FrameLayout.LayoutParams(-1,-2))
        val sc=SceneView(this,day,offsetDp=-190f,fadeStartDp=90f,fadeEndDp=300f).apply { tag="editor_scene" }
        sceneView=sc
        val sceneHeightPx=maxOf(resources.displayMetrics.heightPixels,dp(640))
        scrollContent.addView(sc,FrameLayout.LayoutParams(-1,sceneHeightPx))
        if(ReferenceUi.rain) scrollContent.addView(RainView(this),FrameLayout.LayoutParams(-1,-1))

        val body=LinearLayout(this).apply {
            tag=ReferenceUi.SHEET_BODY
            orientation=LinearLayout.VERTICAL
            clipChildren=false;clipToPadding=false
            setPadding(0,0,0,dp(32))
            isFocusableInTouchMode=true
        }
        val topSpacerPx=(DETAIL_HEADER_TOP_DP*resources.displayMetrics.density).toInt()
        body.addView(View(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(-1,topSpacerPx))

        // Title (28sp inline EditText, no box, no label) + Date line underneath.
        val headBlock=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(20),0,dp(20),0)
        }
        titleInput=EditText(this).apply {
            tag="editor_title_input"
            setText(draft.title)
            hint=tr("Tên sự kiện")
            background=null
            ReferenceUi.caret(this)
            textSize=28f
            typeface=DawnArt.semiboldTypeface
            letterSpacing=-0.015f
            setTextColor(ink)
            setHintTextColor(muted)
            includeFontPadding=false
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setHorizontallyScrolling(false);minLines=1;maxLines=4
            setPadding(0,0,0,0)
            filters=arrayOf(InputFilter.LengthFilter(Event.MAX_TITLE_LENGTH))
        }
        titleInput.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {}
            override fun afterTextChanged(s:Editable?) {
                handler.removeCallbacks(titleSceneSync)
                handler.postDelayed(titleSceneSync,SCENE_DEBOUNCE_MS)
            }
        })
        headBlock.addView(titleInput,LinearLayout.LayoutParams(-1,-2))

        val dateRow=text("",14f,ink).apply {
            tag="editor_row_date"
            gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(44)
            isClickable=true;isFocusable=true
            setPadding(0,dp(4),0,dp(8))
            setOnClickListener { ReferenceUi.press(this);ReferenceUi.hideKeyboard(this@EventEditorActivity);dateSheet() }
        }
        labels.add {
            val txt=detailDateText()
            dateRow.text=txt
            dateRow.contentDescription="${if(Lang.english) "Date" else "Ngày"}, $txt"
        }
        headBlock.addView(dateRow,LinearLayout.LayoutParams(-1,-2))
        body.addView(headBlock,LinearLayout.LayoutParams(-1,-2))

        // Scene strip ("Cảnh")
        buildSceneSection(body,day,muted)

        // Four flat unboxed groups (no cards, no dividers).
        buildWhenRows(body,ink,muted)
        buildReminderAndCountRows(body,ink,muted)
        buildContentRows(body,ink,muted)
        buildRareRows(body,ink,muted)

        scrollContent.addView(body,FrameLayout.LayoutParams(-1,-2))
        val scroll=ScrollView(this).apply {
            tag="editor_scroll"
            isVerticalScrollBarEnabled=false
            isFillViewport=true
            clipToPadding=false
            setBackgroundColor(ground)
            addView(scrollContent,FrameLayout.LayoutParams(-1,-2))
        }
        root.addView(scroll,FrameLayout.LayoutParams(-1,-1))
        val topFade=addTopFade(root,scroll,ground,DETAIL_HEADER_TOP_DP-80f,DETAIL_HEADER_TOP_DP)

        // Top floating bar: circular ‹ (editor_close) + accent pill Xong (editor_save).
        val topBar=LinearLayout(this).apply {
            tag="editor_header_bar"
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(16),dp(8),dp(16),dp(8))
        }
        val circleBg=if(day) 0xA6FFFAF0.toInt() else 0x730A0F24
        val circleBorder=if(day) 0x1C1B1A22 else 0x30FFFFFF
        val backToAdd=draft.id==0L && !startedInDetail
        val closeBtn=CircleAction(this,"‹",circleBg,ink,circleBorder).apply {
            tag="editor_close"
            text=if(backToAdd) tr("Quay lại") else tr("Hủy")
            contentDescription=if(backToAdd) tr("Quay lại") else tr("Hủy")
            setOnClickListener {
                ReferenceUi.press(this)
                ReferenceUi.hideKeyboard(this@EventEditorActivity)
                if(backToAdd) switchMode(toDetail=false)
                else if(hasUnsavedChanges()) askToSave { saveEvent() }
                else finish()
            }
        }
        val saveBtn=ReferenceUi.headerButton(this,tr("Xong")) {
            ReferenceUi.hideKeyboard(this@EventEditorActivity)
            saveEvent()
        }.apply {
            tag="editor_save"
            contentDescription=tr("Lưu sự kiện")
        }
        topBar.addView(closeBtn,LinearLayout.LayoutParams(dp(48),dp(48)))
        topBar.addView(View(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(0,1,1f))
        topBar.addView(saveBtn,LinearLayout.LayoutParams(-2,dp(48)))
        root.addView(topBar,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))

        if(Build.VERSION.SDK_INT>=30) {
            root.setOnApplyWindowInsetsListener { v,insets ->
                val bars=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                val keyboard=insets.isVisible(WindowInsets.Type.ime())
                v.setPadding(bars.left,0,bars.right,if(keyboard) bars.bottom else 0)
                topBar.setPadding(dp(16),bars.top+dp(8),dp(16),dp(8))
                topFade.layoutParams=(topFade.layoutParams as FrameLayout.LayoutParams).apply { height=bars.top+dp(96) }
                body.setPadding(0,0,0,dp(32)+if(keyboard) 0 else bars.bottom)
                insets
            }
        } else {
            root.fitsSystemWindows=true
        }

        setContentView(root)
        root.requestApplyInsets()
        syncLabels()
        syncSceneStrip(reloadHeader=true)
    }

    private fun addTopFade(root:FrameLayout,scroll:ScrollView,ground:Int,fadeStartDp:Float,fadeEndDp:Float):View {
        val fadeMid=Color.argb(215,Color.red(ground),Color.green(ground),Color.blue(ground))
        val fade=View(this).apply {
            tag="editor_top_fade"
            background=GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(ground,ground,fadeMid,ground and 0x00FFFFFF)
            )
            alpha=0f
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(fade,FrameLayout.LayoutParams(-1,dp(96),Gravity.TOP))
        val startPx=(fadeStartDp*resources.displayMetrics.density).toInt()
        val spanPx=((fadeEndDp-fadeStartDp)*resources.displayMetrics.density).coerceAtLeast(1f)
        fun sync(y:Int) { fade.alpha=((y-startPx)/spanPx).coerceIn(0f,1f) }
        scroll.setOnScrollChangeListener { _,_,y,_,_ -> sync(y) }
        sync(scroll.scrollY)
        return fade
    }

    private fun buildSceneSection(body:LinearLayout,day:Boolean,muted:Int) {
        body.addView(groupHeading(tr("Cảnh"),muted,topDp=12),LinearLayout.LayoutParams(-1,-2))
        val stripRow=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER_VERTICAL
            clipChildren=false;clipToPadding=false
        }
        val tileW=dp(82);val tileH=dp(106)
        fun addTile(tile:SceneTileView,first:Boolean=false) {
            stripRow.addView(tile,LinearLayout.LayoutParams(tileW,tileH).apply { if(!first) marginStart=dp(4) })
        }

        val autoTile=SceneTileView(this,day).apply {
            tag="editor_scene_auto"
            contentDescription=tr("Tự chọn theo tên")
            setOnClickListener {
                ReferenceUi.press(this)
                mutate { it.copy(photo="") }
            }
        }
        autoSceneTile=autoTile
        addTile(autoTile,first=true)

        SceneArt.ALL_SCENES.forEach { scene ->
            val tile=SceneTileView(this,day).apply {
                tag="editor_scene_${scene.name}"
                contentDescription=SceneArt.sceneLabel(scene)
                setScene(scene)
                setOnClickListener {
                    ReferenceUi.press(this)
                    mutate { it.copy(photo="${Event.SCENE_PREFIX}${scene.name}") }
                }
            }
            sceneTiles+=scene to tile
            addTile(tile)
        }

        val photoTile=SceneTileView(this,day,photoSlot=true).apply {
            tag="editor_scene_photo"
            contentDescription=tr("Ảnh riêng")
            setOnClickListener { anchor ->
                ReferenceUi.press(anchor)
                ReferenceUi.hideKeyboard(this@EventEditorActivity)
                if(SceneArt.hasCustomPhoto(this@EventEditorActivity,collect()) && isSelected) {
                    ReferenceUi.menu(this@EventEditorActivity,anchor,listOf(
                        ReferenceUi.Action(tr("Đổi ảnh"),ReferenceUi.TEXT) { pickPhoto() },
                        ReferenceUi.Action(tr("Bỏ ảnh"),ReferenceUi.RED) { mutate { it.copy(photo="") } }
                    ))
                } else {
                    pickPhoto()
                }
            }
        }
        photoSceneTile=photoTile
        addTile(photoTile)

        val scroller=HorizontalScrollView(this).apply {
            tag="editor_scene_strip"
            isHorizontalScrollBarEnabled=false
            clipToPadding=false;clipChildren=false
            setPadding(dp(16),dp(8),dp(16),dp(8))
            addView(stripRow,FrameLayout.LayoutParams(-2,-2))
            setOnScrollChangeListener { _,_,_,_,_ -> loadVisibleSceneTiles() }
        }
        sceneStrip=scroller
        scroller.addOnLayoutChangeListener(object:View.OnLayoutChangeListener {
            override fun onLayoutChange(v:View,l:Int,t:Int,r:Int,b:Int,ol:Int,ot:Int,or:Int,ob:Int) {
                if(scroller.width<=0) return
                scroller.removeOnLayoutChangeListener(this)
                scroller.post { scrollSelectedSceneIntoView() }
            }
        })
        body.addView(scroller,LinearLayout.LayoutParams(-1,-2))
    }

    private fun groupHeading(title:String,muted:Int,topDp:Int=20):TextView = text(title,14f,muted).apply {
        tag=ReferenceUi.TAG_SECTION_TITLE
        typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        isAllCaps=false
        setPadding(dp(20),dp(topDp),dp(20),dp(4))
    }

    private fun flatRow(
        parent:LinearLayout,
        title:String,
        value:()->String={ "" },
        icon:Int=0,
        chevron:Boolean=false,
        selector:Boolean=false,
        ink:Int=pageInk(),
        action:((LineRow)->Unit)?=null
    ):LineRow {
        lateinit var row:LineRow
        row=LineRow(this,title,value(),icon,chevron=chevron,selector=selector,titleColor=ink).apply {
            setPadding(dp(20),dp(12),dp(20),dp(12))
            minimumHeight=dp(54)
            iconView.layoutParams=(iconView.layoutParams as LinearLayout.LayoutParams).apply {
                width=dp(20);height=dp(20);marginEnd=dp(16)
            }
            if(icon!=0) iconView.setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,icon,ink))
            titleView.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            titleView.setTextColor(ink)
            if(action!=null) setOnClickListener { ReferenceUi.press(this);ReferenceUi.hideKeyboard(this@EventEditorActivity);action(this) }
            else { isClickable=false;isFocusable=false }
            layoutParams=LinearLayout.LayoutParams(-1,-2)
        }
        parent.addView(row)
        labels.add { row.value=value() }
        return row
    }

    private fun flatToggle(
        parent:LinearLayout,
        title:String,
        checked:Boolean,
        icon:Int,
        ink:Int,
        onChange:(Boolean)->Unit
    ):Switch {
        return ReferenceUi.lineToggle(parent,title,checked,icon,divider=false,onChange=onChange).apply {
            setPadding(dp(20),dp(8),dp(20),dp(8))
            minHeight=dp(54);minimumHeight=dp(54)
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            setTextColor(ink)
            if(icon!=0) {
                val sz=dp(20)
                val drawable=ReferenceUi.tintedLineDrawable(this@EventEditorActivity,icon,ink)?.apply { setBounds(0,0,sz,sz) }
                setCompoundDrawablesRelative(drawable,null,null,null)
                compoundDrawablePadding=dp(16)
            }
        }
    }

    private fun buildWhenRows(body:LinearLayout,ink:Int,muted:Int) {
        body.addView(groupHeading(tr("Khi nào"),muted,topDp=16),LinearLayout.LayoutParams(-1,-2))

        val endRow=flatRow(body,tr("Kết thúc"),{
            if(draft.lasts==0) tr("Cùng ngày") else "${Countdown.shortDate(draft.date.plusDays(draft.lasts.toLong()))} · ${tr("%s ngày",draft.lasts+1)}"
        },R.drawable.ic_line_flag,ink=ink) { endSheet() }.apply { tag="editor_row_end" }
        shells.wrap(endRow,line=false)
        labels.add { shells.set(endRow,Countdown.fit(draft.copy(lasts=1)).lasts>0) }

        val timeTitle=if(Lang.english) "Time" else "Giờ"
        val timeRow=flatRow(body,timeTitle,{ draft.time?.format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT)).orEmpty() },R.drawable.ic_line_clock,ink=ink) {
            ReferenceUi.time(this,tr("Giờ sự kiện"),draft.time ?: LocalTime.of(9,0)) { time -> mutate { it.copy(time=time) } }
        }.apply { tag="editor_row_time" }
        val timeToggle=ReferenceUi.rowSwitch(this,draft.time!=null).apply {
            tag="editor_toggle_time"
            contentDescription=timeTitle
            setOnCheckedChangeListener { _,enabled ->
                if(!syncingLabels) mutate {
                    it.copy(
                        time=if(enabled) it.time ?: LocalTime.of(9,0) else null,
                        repeat=if(!enabled && it.repeat==RepeatUnit.HOURS) RepeatUnit.NONE else it.repeat
                    )
                }
            }
        }
        timeRow.addView(timeToggle,LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(8) })
        labels.add {
            timeRow.valueView.setTextColor(ink)
            if(timeToggle.isChecked!=(draft.time!=null)) timeToggle.isChecked=draft.time!=null
        }

        val lunarToggle=flatToggle(body,tr("Theo âm lịch"),draft.lunar,R.drawable.ic_line_moon,ink) { enabled ->
            if(!syncingLabels) mutate { it.copy(lunar=enabled,repeat=if(enabled && it.repeat==RepeatUnit.NONE) RepeatUnit.YEARS else it.repeat) }
        }.apply { tag="editor_toggle_lunar" }
        labels.add { if(lunarToggle.isChecked!=draft.lunar) lunarToggle.isChecked=draft.lunar }

        val sinceRow=flatRow(body,"",{ "" },R.drawable.ic_line_star,ink=ink) { sinceSheet() }.apply { tag="editor_row_since" }
        shells.wrap(sinceRow,line=false)
        labels.add {
            val cur=collect()
            sinceRow.titleView.text=tr(if(Countdown.isBirthday(cur)) "Năm sinh" else "Từ năm")
            val years=Countdown.yearsLine(cur,Countdown.occurrence(draft).date)
            sinceRow.value=listOfNotNull(Countdown.sinceYear(draft)?.toString(),years).joinToString(" · ").ifEmpty { tr("Thêm năm") }
            shells.set(sinceRow,Countdown.countsYears(cur))
        }

        flatRow(body,tr("Lặp lại"),{ if(draft.repeat==RepeatUnit.NONE) tr("Không") else Countdown.repeatLabel(draft) },R.drawable.ic_line_repeat,selector=true,ink=ink) { anchor ->
            repeatMenu(anchor)
        }.apply { tag="editor_row_repeat" }
    }

    private fun buildReminderAndCountRows(body:LinearLayout,ink:Int,muted:Int) {
        body.addView(groupHeading(tr("Nhắc và đếm"),muted),LinearLayout.LayoutParams(-1,-2))

        flatRow(body,tr("Nhắc trước"),::remindersSummary,R.drawable.ic_line_bell,ink=ink) {
            reminderPicker()
        }.apply { tag="editor_row_reminders" }

        flatRow(body,tr("Cách đếm"),{ Sheets.countingName(draft) },R.drawable.ic_line_wstyle,ink=ink) {
            formattingPicker()
        }.apply { tag="editor_row_format" }

        flatRow(body,tr("Khi ngày đó qua"),{ draft.after.label },R.drawable.ic_line_star,selector=true,ink=ink) { anchor ->
            ReferenceUi.choiceMenu(this,anchor,AfterPolicy.entries.map { policy ->
                ReferenceUi.ChoiceMenuItem(title=policy.label,selected=draft.after==policy,tag="after_opt_${policy.name}") {
                    if(policy==AfterPolicy.DELETE) ReferenceUi.confirm(this,tr("Tự xóa sau hạn?"),tr("Sự kiện sẽ bị xóa sau khi tất cả các mốc đã qua. Hành động này không thể hoàn tác."),tr("Dùng tự xóa")) { mutate { it.copy(after=policy) } }
                    else mutate { it.copy(after=policy) }
                }
            })
        }.apply { tag="editor_row_after" }

        flatRow(body,tr("Lời nhắn ngày đến"),{ tr(draft.todayMessage) },R.drawable.ic_line_msg,ink=ink) {
            Sheets.message(this,draft.todayMessage) { value -> mutate { it.copy(todayMessage=value) } }
        }.apply { tag="editor_row_today_msg" }

        flatRow(body,tr("Bỏ qua ngày"),::skippingSummary,R.drawable.ic_line_sliders,ink=ink) {
            modifiersPicker()
        }.apply { tag="editor_row_modifiers" }
    }

    private fun buildContentRows(body:LinearLayout,ink:Int,muted:Int) {
        body.addView(groupHeading(tr("Nội dung"),muted),LinearLayout.LayoutParams(-1,-2))

        flatRow(body,tr("Việc"),{
            if(draft.checklist.isEmpty()) tr("Thêm việc") else tr("%s/%s việc",draft.checklist.count { it.done },draft.checklist.size)
        },R.drawable.ic_line_check,ink=ink) {
            openTaskSheet()
        }.apply { tag="editor_row_tasks" }

        flatRow(body,tr("Ghi chú"),::notesSummary,R.drawable.ic_line_notes,ink=ink) {
            notesSheet()
        }.apply { tag="editor_notes_input" }

        flatRow(body,tr("Địa điểm"),{
            if(draft.location.isNotBlank()) MapsLink.shortName(draft.location,24) else tr("Thêm địa điểm")
        },R.drawable.ic_line_pin,ink=ink) {
            locationSheet()
        }.apply { tag="editor_row_location" }

        val glyphs=WidgetIcons.fonts(this)?.get(1)
        flatRow(body,tr("Biểu tượng"),{
            when {
                draft.iconImage.isNotBlank() -> tr("Ảnh")
                draft.iconText.isNotBlank() -> WidgetIcons.glyph(draft.iconText)?.takeIf { glyphs!=null } ?: draft.iconText
                ReferenceUi.theme==AppTheme.LIGHT -> tr("Mây")
                else -> "✦"
            }
        },R.drawable.ic_line_star,ink=ink) { iconPicker() }.apply {
            tag="editor_row_icon"
            val words=valueView.typeface;val size=valueView.textSize
            fun dress() {
                val own=value.length==1 && value[0].code>=0xe000
                valueView.typeface=if(own) glyphs else words
                valueView.setTextSize(TypedValue.COMPLEX_UNIT_PX,if(own) size*1.45f else size)
            }
            dress();labels.add { dress() }
        }
    }

    private fun buildRareRows(body:LinearLayout,ink:Int,muted:Int) {
        body.addView(groupHeading(tr("Ít dùng"),muted),LinearLayout.LayoutParams(-1,-2))

        flatRow(body,tr("Mốc ngày bổ sung"),{
            if(draft.extraDates.isEmpty()) tr("Không") else tr("%s ngày bổ sung",draft.extraDates.size)
        },R.drawable.ic_line_layers,ink=ink) {
            calendarPicker(tr("Mốc ngày bổ sung"),draft.extraDates.toSet(),draft.date) { chosen ->
                mutate { it.copy(extraDates=chosen.sorted().filter { date -> date!=it.date }.take(100)) }
            }
        }.apply { tag="editor_row_extra_dates" }

        flatRow(body,tr("Múi giờ"),{
            draft.zoneId.ifBlank { tr("Theo thiết bị") }.replace('_',' ')
        },R.drawable.ic_line_globe,ink=ink) { timezonePicker() }.apply { tag="editor_row_timezone" }

        flatRow(body,tr("Bắt đầu đếm từ"),{ Countdown.shortDate(draft.startDate) },R.drawable.ic_line_start,ink=ink) {
            CalendarMonthPicker.showBottomSheet(this,tr("Bắt đầu đếm từ"),draft.startDate) { date -> mutate { it.copy(startDate=date) } }
        }.apply { tag="editor_row_start_date" }

        val studyRow=flatRow(body,tr("Kế hoạch ôn"),{
            if(StudyPlan.isStudyPlan(draft.checklist)) tr("%s mục",draft.checklist.size) else ""
        },R.drawable.ic_line_doc,ink=ink) { studyPlanSheet() }.apply { tag="editor_row_study" }
        shells.wrap(studyRow,line=false)
        labels.add { shells.set(studyRow,Countdown.occurrence(draft).date.isAfter(LocalDate.now())) }
    }

    // ---- Pickers and sheets ----

    private fun openTaskSheet(restore:TaskSheet.Draft?=null) {
        TaskSheet.show(this,collect(),typing=restore?.typing==true,onTimed=::notificationPermission,restore=restore) { items ->
            mutate { it.copy(checklist=items) }
        }
    }

    private fun dateSheet() {
        CalendarMonthPicker.showBottomSheet(this,tr("Ngày sự kiện"),draft.date,draft.lunar) { date ->
            mutate { it.copy(date=date) }
        }
    }

    private fun endSheet() {
        CalendarMonthPicker.showBottomSheet(this,tr("Ngày cuối"),draft.date.plusDays(draft.lasts.toLong()),from=draft.date) { date ->
            mutate { it.copy(lasts=ChronoUnit.DAYS.between(it.date,date).toInt().coerceAtLeast(0)) }
        }
    }

    private fun repeatMenu(anchor:View) {
        val units=listOf(RepeatUnit.NONE,RepeatUnit.HOURS,RepeatUnit.DAYS,RepeatUnit.WEEKS,RepeatUnit.MONTHS,RepeatUnit.YEARS)
        val names=listOf(tr("Không lặp"),tr("Mỗi giờ"),tr("Hàng ngày"),tr("Hàng tuần"),tr("Hàng tháng"),tr("Hàng năm"))
        val items=units.mapIndexed { idx,unit ->
            ReferenceUi.ChoiceMenuItem(
                title=names[idx],
                selected=draft.repeat==unit && (unit==RepeatUnit.NONE || draft.interval==1),
                tag="repeat_opt_${unit.name}"
            ) {
                mutate { it.copy(repeat=unit,interval=1,time=if(unit==RepeatUnit.HOURS) it.time ?: LocalTime.of(9,0) else it.time) }
            }
        }+ReferenceUi.ChoiceMenuItem(
            title=tr("Tùy chỉnh"),
            selected=draft.repeat!=RepeatUnit.NONE && draft.interval>1,
            tag="repeat_opt_CUSTOM"
        ) { customRepeatPicker() }
        ReferenceUi.choiceMenu(this,anchor,items)
    }

    private fun notesSheet() {
        lateinit var input:EditText
        ReferenceUi.bottomSheet(
            this,tr("Ghi chú"),
            onDone={ mutate { it.copy(notes=input.text.toString().take(4000)) } }
        ) { content,_ ->
            input=field(draft.notes,tr("Thêm ghi chú"),true).apply {
                tag="notes_sheet_input"
                minLines=4;maxLines=8;textSize=ReferenceUi.TEXT_ROW
                gravity=Gravity.TOP or Gravity.START
                val side=ReferenceUi.dp(context,ReferenceUi.CARD_PAD_H)
                background=null;setPadding(side,dp(12),side,dp(12))
                filters=arrayOf(InputFilter.LengthFilter(4000))
            }
            ReferenceUi.lineGroup(content).addView(input,LinearLayout.LayoutParams(-1,-2))
            input.post { input.requestFocus();input.setSelection(input.length()) }
        }
    }

    private fun keepLocation(loc:String) {
        suggestLocation=false
        mutate { it.copy(location=loc.take(Event.MAX_LOCATION_LENGTH)) }
    }

    private fun locationSheet() {
        val savedLocation=draft.location
        val savedSuggest=suggestLocation
        lateinit var input:EditText
        ReferenceUi.bottomSheet(
            this,tr("Địa điểm"),
            onCancel={
                if(draft.location!=savedLocation) {
                    suggestLocation=savedSuggest
                    mutate { it.copy(location=savedLocation) }
                }
            },
            onDone={
                val cleaned=input.text.toString().trim().take(Event.MAX_LOCATION_LENGTH)
                if(cleaned.isNotBlank()) suggestLocation=false
                mutate { it.copy(location=cleaned) }
            }
        ) { content,_ ->
            input=field(draft.location,tr("Địa chỉ hoặc link Google Maps"),true).apply {
                tag="location_input";minLines=2;maxLines=5;textSize=ReferenceUi.TEXT_ROW
                val side=ReferenceUi.dp(context,ReferenceUi.CARD_PAD_H);background=null;setPadding(side,dp(12),side,dp(12))
                filters=arrayOf(InputFilter.LengthFilter(Event.MAX_LOCATION_LENGTH))
            }
            ReferenceUi.lineGroup(content).addView(input,LinearLayout.LayoutParams(-1,-2))
            content.space(12)
            fun open(way:(String)->Unit) { val loc=input.text.toString().trim();if(loc.isNotBlank()) keepLocation(loc);way(loc) }
            val find=ReferenceUi.picks(content,listOf(tr("Dán"),tr("Google Maps")),2) { i ->
                if(i==1) open { MapsLink.open(this,it) }
                else {
                    val clip=getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
                    val pasted=clip?.takeIf { it.itemCount>0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
                    if(pasted.isNotBlank()) { input.setText(pasted.take(Event.MAX_LOCATION_LENGTH));input.setSelection(input.text.length) }
                }
            }
            val use=ReferenceUi.picks(content,listOf(tr("Chỉ đường"),tr("Xoá")),2) { i -> if(i==0) open { MapsLink.directions(this,it) } else input.text.clear() }
            (use.layoutParams as LinearLayout.LayoutParams).topMargin=dp(8)
            listOf(find to listOf("location_paste","location_pick_map"),use to listOf("location_directions","location_clear")).forEach { (box,names) -> names.forEachIndexed { i,name -> box.findViewWithTag<View>("pick_$i").tag=name } }
            fun syncMapsVisibility() { use.visibility=if(input.text.toString().isBlank()) View.GONE else View.VISIBLE }
            syncMapsVisibility()
            input.addTextChangedListener(object:TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { syncMapsVisibility() }
                override fun afterTextChanged(s:Editable?) {}
            })
        }
    }

    private fun iconPicker() {
        ReferenceUi.sheet(this,tr("Biểu tượng")) { body,close ->
            val glyphs=WidgetIcons.fonts(this)?.get(1)
            val ink=if(ReferenceUi.theme==AppTheme.LIGHT) Color.rgb(44,48,62) else Color.WHITE
            fun choose(icon:String) { close();mutate { it.copy(icon=icon) } }
            fun tile(label:String,name:String,id:String,active:Boolean,color:Int=ink,action:()->Unit)=TextView(this).apply {
                tag=id;text=label;textSize=28f;setTextColor(color);gravity=Gravity.CENTER;includeFontPadding=false;contentDescription=name
                if(label.length==1 && label[0].code>=0xe000) typeface=glyphs
                isSelected=active;isClickable=true;isFocusable=true
                background=GradientDrawable().apply { setColor(ReferenceUi.groupColor(body));cornerRadius=dp(ReferenceUi.R_TILE.toInt()).toFloat();if(active) setStroke(dp(2),ReferenceUi.ACCENT) }
                setOnClickListener { ReferenceUi.press(this);action() }
            }
            fun shelf(tiles:List<View>) = tiles.chunked(6).forEachIndexed { i,line ->
                val row=LinearLayout(this)
                for(n in 0 until 6) row.addView(line.getOrNull(n) ?: View(this),LinearLayout.LayoutParams(0,dp(48),1f).apply { if(n>0) marginStart=dp(8) })
                body.addView(row,LinearLayout.LayoutParams(-1,-2).apply { if(i>0) topMargin=dp(8) })
            }
            val current=draft.icon.replace("\uFE0F","")
            shelf(listOf(
                tile(if(ReferenceUi.theme==AppTheme.LIGHT) "☁" else "✦",tr("Không có biểu tượng"),"editor_icon_default",current.isEmpty(),ReferenceUi.ACCENT) { choose("") },
                tile("＋",tr("Tải ảnh lên làm biểu tượng"),"editor_icon_upload",draft.iconImage.isNotBlank(),ReferenceUi.ACCENT) { close();pickIcon() }))
            var at=0
            fun next() {
                val (name,row)=WidgetIcons.SHELVES.getOrNull(at++) ?: return
                ReferenceUi.lineSection(body,tr(name),topDp=20f)
                shelf(WidgetIcons.split(row).map { icon ->
                    val stored=WidgetIcons.stored(icon)
                    tile(WidgetIcons.glyph(icon)?.takeIf { glyphs!=null } ?: stored,tr("Chọn biểu tượng %s",stored),"editor_icon_$icon",current==icon) { choose(stored) }
                })
                body.post { if(body.isAttachedToWindow) next() }
            }
            next()
        }
    }

    private fun quickPicksSheet() {
        val today=LocalDate.now()
        ReferenceUi.sheet(this,tr("Chọn nhanh")) { content,close ->
            fun addGroup(title:String,group:QuickPick.Group) {
                ReferenceUi.section(content,title)
                val card=ReferenceUi.lineGroup(content).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin=dp(16) }
                QuickPicks.byGroup(group).forEach { pick ->
                    lateinit var row:LineRow
                    row=ReferenceUi.lineRow(card,"${pick.icon} ${pick.label}",chevron=false) {
                        if(pick.key=="exam") examMenu(row,pick,close)
                        else { applyQuickPick(pick);close() }
                    }.apply { tag="quick_pick_${pick.key}";subtitle=QuickPicks.subtitle(pick,today) }
                }
            }
            addGroup(tr("Nghỉ lễ chính thức"),QuickPick.Group.OFFICIAL)
            content.post { if(content.isAttachedToWindow) {
                addGroup(tr("Ngày khác"),QuickPick.Group.OTHER)
                content.post { if(content.isAttachedToWindow) addGroup(tr("Mẫu"),QuickPick.Group.TEMPLATE) }
            } }
        }
    }

    private fun examMenu(anchor:View,pick:QuickPick,closeSheet:()->Unit) {
        val day=QuickPicks.graduation()
        fun choose(title:String,date:LocalDate?=null,note:String="") {
            applyQuickPick(pick)
            titleInput.setText(title);titleInput.setSelection(title.length)
            if(note.isNotEmpty() && draft.notes.isBlank()) draft=draft.copy(notes=note)
            if(date!=null) {
                draft=Countdown.fit(draft.copy(date=date))
                viewedMonth=YearMonth.from(date)
                inlineCalendar?.selectDate(date,jumpToMonth=true)
            }
            closeSheet()
            syncLabels()
            if(detailMode) syncSceneStrip(reloadHeader=true) else bindHeaderScene()
        }
        ReferenceUi.menu(this,anchor,listOf(
            ReferenceUi.Action(if(day!=null) tr("Tốt nghiệp THPT · %s","${day.dayOfMonth}/${day.monthValue}/${day.year}") else tr("Tốt nghiệp THPT")) {
                choose(tr("Thi tốt nghiệp THPT"),day,if(day!=null) tr("Ngày dự kiến theo Quyết định 2308/QĐ-BGDĐT. Xem lại khi Bộ công bố lịch chi tiết.") else "")
                if(day==null) dateSheet()
            },
            ReferenceUi.Action(tr("Vào lớp 10")) { choose(tr("Thi vào lớp 10"));dateSheet() },
            ReferenceUi.Action(tr("Kỳ thi khác")) { applyQuickPick(pick);closeSheet() },
            ReferenceUi.Action(tr("Kế hoạch ôn")) { closeSheet();studyPlanSheet() }
        ))
    }

    private fun applyQuickPick(pick:QuickPick) {
        val updated=QuickPicks.applyTo(collect(),pick)
        draft=updated
        suggestLocation=pick.key=="trip"
        titleInput.setText(updated.title)
        titleInput.setSelection(updated.title.length)
        viewedMonth=YearMonth.from(updated.date)
        inlineCalendar?.selectDate(updated.date,jumpToMonth=true)
        syncLabels()
        if(detailMode) syncSceneStrip(reloadHeader=true) else bindHeaderScene(updated)
    }

    private fun studyPlanSheet() {
        var bufferDays=1
        val existingTopics=draft.checklist.joinToString("\n") { StudyPlan.stripPrefix(it.text) }
        ReferenceUi.sheet(this,tr("Kế hoạch ôn")) { content,close ->
            val input=field(existingTopics,tr("Mỗi dòng một chương hoặc chủ đề"),true).apply {
                tag="study_topics_input";minLines=5;maxLines=10;textSize=16f
                gravity=Gravity.TOP or Gravity.START
            }
            ReferenceUi.addField(content,input)
            content.space(16)
            ReferenceUi.section(content,tr("Ôn xong trước ngày thi"))
            ReferenceUi.segments(content,(0..3).map { if(it==0) tr("Đúng ngày") else tr("%s ngày",it) },bufferDays,side=0f) { bufferDays=it }
            content.space(16)
            content.addView(ReferenceUi.button(this,tr("Chia lịch")) {
                val topics=input.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
                if(topics.isEmpty()) {
                    input.error=tr("Hãy nhập ít nhất một chủ đề")
                    input.requestFocus()
                    return@button
                }
                val today=LocalDate.now()
                val examDate=Countdown.occurrence(draft).date
                val items=StudyPlan.split(topics,from=today,to=examDate.minusDays(bufferDays.toLong()))
                    .map { new -> new.copy(note=draft.checklist.find { StudyPlan.stripPrefix(it.text)==StudyPlan.stripPrefix(new.text) }?.note.orEmpty()) }
                mutate { it.copy(checklist=items) }
                close()
            }.apply { tag="study_split_btn" },LinearLayout.LayoutParams(-1,dp(48)))
        }
    }

    private fun sinceSheet() {
        val event=collect();val next=Countdown.occurrence(event).date;val birthday=Countdown.isBirthday(event);lateinit var year:NumberPicker
        ReferenceUi.bottomSheet(this,tr(if(birthday) "Năm sinh" else "Từ năm"),onDone={ year.clearFocus();mutate { it.copy(since=year.value) } }) { content,close ->
            val line=ReferenceUi.result(content);val wheels=ReferenceUi.Wheels(this)
            year=ReferenceUi.wheel(this,1900,next.year,(Countdown.sinceYear(event) ?: if(birthday) next.year-30 else next.year-1).coerceIn(1900,next.year)).apply { contentDescription=tr("Năm") }
            fun show() { line.text=Countdown.yearsLine(event.copy(since=year.value),next)?.replaceFirstChar(Char::uppercase)?.let { tr("%s vào %s",it,next.format(DateTimeFormatter.ofPattern("d/M/yyyy",Locale.ROOT))) } ?: tr("Bắt đầu từ năm nay") }
            year.setOnValueChangedListener { _,_,_ -> show() }
            wheels.addView(year,LinearLayout.LayoutParams(0,dp(180),1f));content.addView(wheels);show()
            if(event.since!=null) { content.space(8);ReferenceUi.picks(content,listOf(tr("Bỏ năm")),1) { mutate { it.copy(since=null) };close.dismiss() } }
        }
    }

    private fun customRepeatPicker() {
        lateinit var interval:NumberPicker;lateinit var unit:NumberPicker;val units=RepeatUnit.entries.filter { it!=RepeatUnit.NONE }
        ReferenceUi.bottomSheet(this,tr("Lặp tùy chỉnh"),onDone={
            interval.clearFocus();unit.clearFocus();val chosen=units[unit.value]
            mutate { it.copy(repeat=chosen,interval=interval.value,time=if(chosen==RepeatUnit.HOURS) it.time ?: LocalTime.of(9,0) else it.time) }
        }) { content,_ ->
            val summary=ReferenceUi.result(content);val wheels=ReferenceUi.Wheels(this)
            interval=ReferenceUi.wheel(this,1,999,draft.interval).apply { contentDescription=tr("Khoảng lặp") }
            unit=ReferenceUi.wheel(this,0,units.lastIndex,units.indexOf(draft.repeat).coerceAtLeast(0)).apply { displayedValues=units.map { it.label.lowercase(Locale.ROOT) }.toTypedArray();contentDescription=tr("Đơn vị lặp") }
            fun update() { summary.text=tr("Mỗi\n%s %s",interval.value,Lang.unit(CountUnit.valueOf(units[unit.value].name),interval.value)).replace('\n',' ') }
            interval.setOnValueChangedListener { _,_,_ -> update() };unit.setOnValueChangedListener { _,_,_ -> update() }
            wheels.addView(interval,LinearLayout.LayoutParams(0,dp(180),1f));wheels.addView(unit,LinearLayout.LayoutParams(0,dp(180),1f));content.addView(wheels);update()
            content.space(8)
            ReferenceUi.note(content,tr("Ngày cuối tháng được giữ làm mốc: nếu tháng thiếu ngày 31, sự kiện dùng ngày cuối tháng rồi trở lại ngày 31 ở tháng sau."))
        }
    }

    private fun formattingPicker()=Sheets.counting(this,collect(),store.defaults()) { made -> mutate { it.copy(display=made.display,units=made.units,showDate=made.showDate,dateStyle=made.dateStyle) } }

    private fun reminderPicker() {
        activeReminderDialog=Sheets.eventReminders(this,collect(),::notificationPermission) { notify,reminders,at,milestones ->
            mutate { it.copy(notify=notify,reminders=reminders,remindAt=at,milestones=milestones) }
        }
    }

    private fun modifiersPicker() {
        Sheets.eventSkipping(this,collect()) { days,dates,skipHols ->
            mutate { it.copy(excludedWeekdays=days,excludedDates=dates,skipHolidays=skipHols) }
        }
    }

    private fun calendarPicker(title:String,current:Set<LocalDate>,initial:LocalDate=LocalDate.now(),onApply:(Set<LocalDate>)->Unit) {
        CalendarMonthPicker.show(this,title,current.minOrNull() ?: initial,current,multiple=true,onApply)
    }

    private fun timezonePicker() {
        ReferenceUi.sheet(this,tr("Múi giờ")) { content,close ->
            val search=field("",tr("Tìm thành phố hoặc múi giờ"));ReferenceUi.addField(content,search);content.space(12)
            val results=ReferenceUi.lineGroup(content);val zones=ZoneId.getAvailableZoneIds().filter { '/' in it }.sorted()
            fun render(query:String) {
                results.removeAllViews();ReferenceUi.lineRow(results,tr("Theo thiết bị"),if(draft.zoneId.isBlank()) "✓" else "",chevron=false) { mutate { it.copy(zoneId="") };close() }
                zones.filter { it.replace('_',' ').contains(query,true) }.take(120).forEach { zone -> ReferenceUi.lineRow(results,zone.replace('_',' '),if(draft.zoneId==zone) "✓" else "",chevron=false) { mutate { it.copy(zoneId=zone) };close() } }
            }
            search.addTextChangedListener(object:TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { render(s.toString()) }
                override fun afterTextChanged(s:Editable?) {}
            });render("")
        }
    }

    private fun importFile() { draft=collect();startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="*/*";putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("application/json","image/*"));addCategory(Intent.CATEGORY_OPENABLE) },53) }
    private fun pickIcon() { draft=collect();startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="image/*";addCategory(Intent.CATEGORY_OPENABLE) },54) }
    private fun pickPhoto() { draft=collect();startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="image/*";addCategory(Intent.CATEGORY_OPENABLE) },51) }

    private fun notificationPermission() {
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
            launchingChild=true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),72)
        }
    }

    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==72 && results.firstOrNull()!=PackageManager.PERMISSION_GRANTED) {
            mutate { it.copy(notify=false) }
            activeReminderDialog?.takeIf { it.isShowing }?.window?.decorView?.findViewWithTag<Switch>("editor_toggle_notify")?.isChecked=false
            ReferenceUi.showMessage(this,tr("Thông báo chưa được cho phép"),tr("Bạn có thể bật quyền thông báo trong Cài đặt để nhận nhắc nhở."))
        }
    }

    @Deprecated("Activity result compatibility")
    override fun onActivityResult(request:Int,result:Int,data:Intent?) {
        super.onActivityResult(request,result,data);if(result!=RESULT_OK) return
        val file=data?.data ?: return
        when(request) {
            54 -> offScreen({ PhotoStorage.importIcon(this,file) },::errorDialog) { name -> mutate { it.copy(icon=Event.ICON_IMAGE+name) } }
            51 -> offScreen({ PhotoStorage.import(this,file) },::errorDialog) { name -> mutate { it.copy(photo=name,photoEnabled=true,photoAsBackground=true) } }
            53 -> offScreen({ EventShare.read(this,file) },::errorDialog) { imported ->
                draft=imported.copy(id=draft.id)
                viewedMonth=YearMonth.from(draft.date)
                buildCurrentMode(openKeyboard=false)
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if(!launchingChild && ::titleInput.isInitialized && titleInput.text.isNotBlank() && hasUnsavedChanges()) saveEvent(fromBack=true)
    }

    private fun saveEvent(fromBack:Boolean=false) {
        if(titleInput.text.toString().isBlank()) { titleInput.error=tr("Bạn hãy đặt tên sự kiện");titleInput.requestFocus();return }
        runCatching {
            val saved=store.save(collect())
            CalendarSync.syncSingleEvent(this,saved.id)
            WidgetEngine.refreshSoon(this,"Lưu sự kiện")
            ReminderScheduler.reschedule(this)
        }.onSuccess {
            if(fromBack) Toast.makeText(this,tr("Đã lưu thay đổi"),Toast.LENGTH_SHORT).show()
            ReferenceUi.hideKeyboard(this);finish()
        }.onFailure { errorDialog(it) }
    }

    private fun errorDialog(error:Throwable) {
        ReferenceUi.showMessage(this,tr("Chưa thực hiện được"),error.localizedMessage ?: tr("Vui lòng thử lại"))
    }
}
