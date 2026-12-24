package vn.ngayden.countdown

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

class EventEditorActivity:Screen() {
    override val bg get()=ReferenceUi.SURFACE
    private lateinit var store:EventStore
    private lateinit var initial:Event
    private lateinit var draft:Event
    private var initialWidgetTheme:WidgetTheme=WidgetTheme.AUTO
    private var previewWidgetTheme:WidgetTheme=WidgetTheme.AUTO
    private lateinit var titleInput:EditText
    private lateinit var notesInput:EditText
    private lateinit var squareImage:ImageView
    private var previewSideDp=184f
    private var moreExpanded=false
    private var frameEnabled=false
    private var notifySwitch:Switch?=null
    private var previewQueued=false
    private var syncingLabels=false
    private var suggestLocation=false
    internal var previewRenderCount=0; private set
    private val labels=mutableListOf<()->Unit>()
    private val handler=Handler(Looper.getMainLooper())
    private var resumed=false
    private val ticker=Runnable { refreshPreview() }
    private fun schedulePreviewTick() {
        handler.removeCallbacks(ticker)
        if(!resumed) return
        val delay=when {
            draft.display==DisplayMode.LIVE || CountUnit.SECONDS in draft.units -> 1000L
            CountUnit.MINUTES in draft.units || CountUnit.HOURS in draft.units ||
                (draft.display==DisplayMode.AUTO && Countdown.inAutoClockWindow(draft)) -> 60000L
            else -> return
        }
        handler.postDelayed(ticker,delay)
    }

    internal companion object {
        /** Representative palettes shown in the horizontal color strip (Q-67); the rest stay accessible via "+" -> All palettes. */
        val FEATURED_PALETTES=listOf(0,1,2,3,4,5,6,8,10,12,13,WidgetRenderer.DAWN_PALETTE_INDEX)
    }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state);store=EventStore(this)
        val eventId=intent.getLongExtra("event_id",0)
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
            // Round numbers are for days that have passed.
            intent.getStringExtra("show_row")=="editor_toggle_milestones" -> store.newEvent().copy(date=LocalDate.now().minusDays(30))
            else -> store.newEvent()
        }
        val wid=widgetId()
        val loadedWidgetTheme=if(wid!=AppWidgetManager.INVALID_APPWIDGET_ID) store.config(wid).theme else store.defaultWidgetTheme()
        initial=state?.getString("initial")?.let { runCatching { EventCodec.decode(JSONObject(it)) }.getOrNull() } ?: loaded
        draft=state?.getString("draft")?.let { runCatching { EventCodec.decode(JSONObject(it)) }.getOrNull() } ?: loaded
        initialWidgetTheme=state?.getString("initial_widget_theme")?.let { runCatching { WidgetTheme.valueOf(it) }.getOrNull() } ?: loadedWidgetTheme
        previewWidgetTheme=state?.getString("preview_widget_theme")?.let { runCatching { WidgetTheme.valueOf(it) }.getOrNull() } ?: loadedWidgetTheme
        moreExpanded=state?.getBoolean("more_expanded") ?: if(draft.id==0L) intent.hasExtra("show_row") else store.editorMoreExpanded()
        if(state==null && intent.getBooleanExtra("pick_import",false)) window.decorView.post { importFile() }
        frameEnabled=state?.getBoolean("frame_enabled") ?: (draft.photoEnabled && draft.photo.isNotBlank())
        onBack { if(hasUnsavedChanges()) saveEvent(fromBack=true) else { ReferenceUi.hideKeyboard(this);finish() } }
        build()
        if(state==null) intent.getStringExtra("show_row")?.let { tag -> window.decorView.postDelayed({ showRow(tag) },420L) } // once the page has slid in
    }
    /** From the page of features: the row stands in view, and what opens a sheet opens it. */
    private fun showRow(tag:String) {
        val row=window.decorView.findViewWithTag<View>(tag)
        if(isDestroyed || row==null) return
        row.requestRectangleOnScreen(android.graphics.Rect(0,-dp(120),row.width,row.height+dp(160)))
        if(tag in setOf("editor_quick_holidays","editor_row_study")) row.performClick()
        else { row.isPressed=true;row.postDelayed({ row.isPressed=false },500L) }
    }
    override fun onResume() { super.onResume();resumed=true;schedulePreviewTick() }
    override fun onPause() { resumed=false;handler.removeCallbacks(ticker);super.onPause() }
    override fun onSaveInstanceState(out:Bundle) {
        out.putString("initial",EventCodec.encode(initial).toString())
        out.putString("draft",EventCodec.encode(collect()).toString())
        out.putString("initial_widget_theme",initialWidgetTheme.name)
        out.putString("preview_widget_theme",previewWidgetTheme.name)
        out.putBoolean("more_expanded",moreExpanded)
        out.putBoolean("frame_enabled",frameEnabled)
        super.onSaveInstanceState(out)
    }

    private fun collect()=draft.copy(title=if(::titleInput.isInitialized) titleInput.text.toString() else draft.title,notes=if(::notesInput.isInitialized) notesInput.text.toString() else draft.notes)
    private fun hasUnsavedChanges()=collect()!=initial || previewWidgetTheme!=initialWidgetTheme
    private fun syncLabels() { syncingLabels=true;try { labels.forEach { it() } } finally { syncingLabels=false } }
    private fun mutate(change:(Event)->Event) { draft=change(collect());syncLabels();refreshPreview() }
    private fun lineRow(parent:LinearLayout,title:String,value:()->String={ "" },icon:Int=0,chevron:Boolean=true,titleColor:Int?=null,action:(()->Unit)?=null):LineRow {
        val row=ReferenceUi.lineRow(parent,title,value(),icon,chevron,titleColor,action)
        labels.add { row.value=value() }
        return row
    }
    private fun lineSelectorRow(parent:LinearLayout,title:String,value:()->String,icon:Int=0,action:(LineRow)->Unit):LineRow {
        lateinit var row:LineRow
        row=ReferenceUi.lineSelectorRow(parent,title,value(),icon) { action(row) }
        labels.add { row.value=value() }
        return row
    }
    private fun sheetGroup(parent:LinearLayout)=ReferenceUi.group(parent).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin=0 }
    private fun share() {
        draft=collect()
        if(draft.title.isBlank()) { titleInput.error=tr("Bạn hãy đặt tên sự kiện");titleInput.requestFocus() }
        else { ReferenceUi.hideKeyboard(this);EventShare.show(this,draft) }
    }
    private fun widgetId():Int {
        val extra=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
        if(extra!=AppWidgetManager.INVALID_APPWIDGET_ID) return extra
        val data=intent.data
        return if(data?.scheme=="ngayden" && data.host=="widget") data.pathSegments.firstOrNull()?.toIntOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID else AppWidgetManager.INVALID_APPWIDGET_ID
    }

    private fun build() {
        labels.clear()
        val wid=widgetId()
        val body=sheetPage(
            title=if(draft.id==0L) tr("Sự kiện mới") else tr("Sửa sự kiện"),
            close={ finish() },
            save={ saveEvent() },
            saveLabel=tr("Lưu"),
            savePill=true,
            fadeHeaderOnScroll=true
        )
        body.clipChildren=false;body.clipToPadding=false

        buildPreview(body,wid)
        buildNameBlock(body)
        buildWhenSection(body)
        buildLookSection(body)
        buildRemindersSection(body)
        buildMoreSection(body)
        if(draft.id!=0L) buildActionBar(body)
        syncLabels();refreshPreview()
        ReferenceUi.animateLayout(body)
    }

    private fun buildPreview(body:LinearLayout,wid:Int) {
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val sidePx=dp(previewSideDp.toInt())
        val radiusDp=24
        val wrap=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
            setPadding(0,dp(6),0,dp(10))
            clipToPadding=false;clipChildren=false;body.clipChildren=false // the shadow of the card ended in a straight line
        }
        squareImage=ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_XY }
        val card=FrameLayout(this).apply {
            tag="editor_preview_card"
            background=shape(if(isLight) Color.rgb(244,240,232) else Color.BLACK,radiusDp).apply {
                setStroke(1,if(isLight) ReferenceUi.SEPARATOR else DawnArt.CARD_STROKE)
            }
            outlineProvider=object:android.view.ViewOutlineProvider() {
                override fun getOutline(view:View,outline:Outline) { outline.setRoundRect(0,0,view.width,view.height,dp(radiusDp).toFloat()) }
            }
            clipToOutline=true;elevation=dp(10).toFloat()
            if(Build.VERSION.SDK_INT>=28) { outlineSpotShadowColor=Color.BLACK;outlineAmbientShadowColor=Color.BLACK }
            addView(squareImage,FrameLayout.LayoutParams(-1,-1))
        }
        wrap.addView(card,LinearLayout.LayoutParams(sidePx,sidePx))
        wrap.addView(text(tr("Xem trước trên widget"),12f,ReferenceUi.LINE_MUTED).apply {
            tag="editor_preview_caption";visibility=View.GONE;gravity=Gravity.CENTER;maxLines=1
        },LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(8) })
        body.addView(wrap,LinearLayout.LayoutParams(-1,-2))

        if(wid!=AppWidgetManager.INVALID_APPWIDGET_ID) {
            val wGroup=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(10) }
            ReferenceUi.lineRow(wGroup,tr("Cài đặt widget này"),"",R.drawable.ic_line_widgets) {
                ReferenceUi.hideKeyboard(this@EventEditorActivity)
                startActivity(Intent(this@EventEditorActivity,WidgetConfigureActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,wid))
            }.apply { tag="widget_settings" }
        }
    }

    private fun effectivePreviewTheme():WidgetTheme =
        WidgetRenderer.resolvedTheme(previewWidgetTheme,this)

    internal fun previewPixels(view:ImageView,widthDp:Float,heightDp:Float):Int {
        if(view.width>0 && view.height>0) return view.width*view.height
        val d=resources.displayMetrics.density
        return (widthDp*d).toInt().coerceAtLeast(1)*(heightDp*d).toInt().coerceAtLeast(1)
    }

    private fun refreshPreview() {
        if(!::squareImage.isInitialized || previewQueued) return
        previewQueued=true
        squareImage.post {
            previewQueued=false
            if(isDestroyed || isFinishing) return@post
            renderPreview()
            schedulePreviewTick()
        }
    }

    private fun renderPreview() {
        previewRenderCount++
        val event=collect().let { it.copy(title=it.title.ifBlank { tr("Sự kiện mới") }) }
        val config=WidgetConfig(theme=effectivePreviewTheme(),glass=ReferenceUi.glassLevel,progressBar=ProgressStyle.NONE)
        val pixels=previewPixels(squareImage,previewSideDp,previewSideDp)
        val side=previewSideDp
        ArtworkQueue.preview(squareImage) {
            // The compact poster shows one unit in the final day. Keep explicit formats and the saved event intact.
            val preview=if(config.theme.poster && event.liveLastDay && event.time!=null && event.display==DisplayMode.AUTO &&
                Duration.between(Instant.now(),Countdown.occurrence(event).instant).seconds in 3600L..86400L)
                event.copy(liveLastDay=false,display=DisplayMode.CUSTOM,units=setOf(CountUnit.HOURS))
            else event
            if(config.theme.scenic) WidgetRenderer.editorPoster(preview,side,pixels,config,this)
            else WidgetRenderer.render(listOf(preview),side,side,config=config,context=this,liveSeconds=true,maxPixels=pixels)
        }
        squareImage.contentDescription=Countdown.describe(event)
    }

    private fun buildNameBlock(body:LinearLayout) {
        val info=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(14) }
        val titleRow=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(16),0,dp(16),0)
        }
        titleRow.addView(ImageView(this).apply {
            setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,R.drawable.ic_line_text,ReferenceUi.TEXT))
            scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },LinearLayout.LayoutParams(dp(20),dp(20)).apply { marginEnd=dp(8) })
        titleRow.addView(text(tr("Tên sự kiện"),15f))
        titleInput=field(draft.title,tr("Tên sự kiện"),true).apply {
            tag="editor_title_input"
            background=null;textSize=14f;typeface=Typeface.DEFAULT
            setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED)
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setHorizontallyScrolling(false);minLines=1;maxLines=4;minimumHeight=dp(52);gravity=Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(0,dp(12),0,dp(12)) // ends where the values under it end
            filters=arrayOf(android.text.InputFilter.LengthFilter(Event.MAX_TITLE_LENGTH))
        }
        titleRow.addView(titleInput,LinearLayout.LayoutParams(0,-2,1f))
        val clearBtn=FrameLayout(this).apply {
            tag="editor_clear_title";contentDescription=tr("Xóa tên sự kiện");isClickable=true;isFocusable=true
            addView(ImageView(this@EventEditorActivity).apply {
                setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,R.drawable.ic_line_x,ReferenceUi.MUTED))
                scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },FrameLayout.LayoutParams(dp(18),dp(18),Gravity.CENTER))
            setOnClickListener { titleInput.text.clear();titleInput.requestFocus() }
        }
        clearBtn.visibility=View.GONE
        titleInput.setOnFocusChangeListener { _,focused -> clearBtn.visibility=if(focused) View.VISIBLE else View.GONE }
        titleRow.addView(clearBtn,LinearLayout.LayoutParams(dp(36),dp(36)))
        info.addView(titleRow,LinearLayout.LayoutParams(-1,-2))
        if(draft.id==0L) buildQuickPicksRow(info)
        info.addView(View(this).apply { setBackgroundColor(ReferenceUi.LINE_DIVIDER) },LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(52) })
        val notesRow=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(16),0,dp(16),0)
        }
        notesRow.addView(ImageView(this).apply {
            setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,R.drawable.ic_line_notes,ReferenceUi.TEXT))
            scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },LinearLayout.LayoutParams(dp(20),dp(20)).apply { marginEnd=dp(8) })
        notesRow.addView(text(tr("Ghi chú"),15f))
        notesInput=field(draft.notes,tr("Thêm ghi chú"),true).apply {
            tag="editor_notes_input"
            background=null;minLines=1;maxLines=4;textSize=14f;minimumHeight=dp(52);gravity=Gravity.CENTER_VERTICAL or Gravity.END
            setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED)
            setPadding(0,dp(12),0,dp(12))
        }
        notesRow.addView(notesInput,LinearLayout.LayoutParams(0,-2,1f))
        info.addView(notesRow,LinearLayout.LayoutParams(-1,-2))
        lineRow(info,tr("Việc cần làm"),{ if(draft.checklist.isEmpty()) tr("Thêm việc") else tr("%s/%s việc",draft.checklist.count { it.done },draft.checklist.size) },R.drawable.ic_line_check) {
            ReferenceUi.hideKeyboard(this)
            TaskSheet.show(this,collect(),onTimed=::notificationPermission) { items -> mutate { it.copy(checklist=items) } }
        }.apply { tag="editor_row_tasks" }
        val watcher=object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { refreshPreview() }
            override fun afterTextChanged(s:Editable?) {}
        }
        titleInput.addTextChangedListener(watcher);notesInput.addTextChangedListener(watcher)
    }

    private fun buildQuickPicksRow(parent:LinearLayout) {
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val chipBg=if(isLight) Color.argb(16,30,25,20) else Color.rgb(28,28,32)
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
        fun chip(label:String,chipTag:String,highlight:Boolean=false,onClick:()->Unit):Button = Button(this).apply {
            tag=chipTag;text=label;isAllCaps=false;textSize=13f
            setTextColor(if(highlight) ReferenceUi.ACCENT else ReferenceUi.TEXT)
            typeface=Typeface.create("sans-serif",if(highlight) Typeface.BOLD else Typeface.NORMAL)
            minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
            setPadding(dp(12),dp(7),dp(12),dp(7))
            background=GradientDrawable().apply {
                setColor(chipBg);cornerRadius=dp(16).toFloat()
                if(highlight) setStroke(dp(1),ReferenceUi.ACCENT)
            }
            setOnClickListener { ReferenceUi.press(this);onClick() }
        }
        row.addView(chip(tr("Ngày lễ ▾"),"editor_quick_holidays",highlight=true) { quickPicksSheet() },
            LinearLayout.LayoutParams(-2,-2).apply { marginEnd=dp(8) })
        QuickPicks.featuredTemplates.forEach { pick ->
            val shortName=if(pick.key=="anniversary") tr("Kỷ niệm") else pick.label
            lateinit var button:Button
            button=chip("${pick.icon} $shortName","editor_quick_${pick.key}") { if(pick.key=="exam") examMenu(button,pick) else applyQuickPick(pick) }
            row.addView(button,
                LinearLayout.LayoutParams(-2,-2).apply { marginEnd=dp(8) })
        }
        val scroller=HorizontalScrollView(this).apply {
            tag="editor_quick_picks";isHorizontalScrollBarEnabled=false;clipToPadding=false
            contentDescription=tr("Chọn nhanh")
            setPadding(dp(16),dp(2),dp(16),dp(12))
            addView(row)
        }
        parent.addView(scroller,LinearLayout.LayoutParams(-1,-2))
    }

    /** Q-209: the two exams everyone here waits for. Only the first has one day for the whole country, and until the ministry sends its timetable that day is a plan: the note says so. */
    private fun examMenu(anchor:View,pick:QuickPick) {
        val day=QuickPicks.graduation()
        fun choose(title:String,date:LocalDate?=null,note:String="") {
            applyQuickPick(pick);titleInput.setText(title);titleInput.setSelection(title.length)
            if(note.isNotEmpty() && notesInput.text.isBlank()) notesInput.setText(note)
            if(date!=null) mutate { it.copy(date=date) }
            syncLabels();refreshPreview()
        }
        ReferenceUi.menu(this,anchor,listOf(
            ReferenceUi.Action(if(day!=null) tr("Tốt nghiệp THPT · %s","${day.dayOfMonth}/${day.monthValue}/${day.year}") else tr("Tốt nghiệp THPT")) {
                choose(tr("Thi tốt nghiệp THPT"),day,if(day!=null) tr("Ngày dự kiến theo Quyết định 2308/QĐ-BGDĐT. Xem lại khi Bộ công bố lịch chi tiết.") else "");if(day==null) dateSheet()
            },
            ReferenceUi.Action(tr("Vào lớp 10")) { choose(tr("Thi vào lớp 10"));dateSheet() },
            ReferenceUi.Action(tr("Kỳ thi khác")) { applyQuickPick(pick) },
            ReferenceUi.Action(tr("Kế hoạch ôn")) {
                if(!moreExpanded) window.decorView.findViewWithTag<View>("editor_more_toggle")?.performClick()
                window.decorView.post { showRow("editor_row_study") }
            }))
    }

    private fun quickPicksSheet() {
        val today=LocalDate.now()
        ReferenceUi.sheet(this,tr("Chọn nhanh")) { content,close ->
            fun addGroup(title:String,group:QuickPick.Group) {
                ReferenceUi.section(content,title)
                val card=ReferenceUi.group(content)
                QuickPicks.byGroup(group).forEach { pick ->
                    ReferenceUi.row(card,"${pick.icon} ${pick.label}",QuickPicks.subtitle(pick,today)) {
                        applyQuickPick(pick);close()
                    }.apply { tag="quick_pick_${pick.key}";showChevron=false }
                }
            }
            // The first group fills the screen; the others follow a frame apart, so the sheet opens at once.
            addGroup(tr("Nghỉ lễ chính thức"),QuickPick.Group.OFFICIAL)
            content.post { if(content.isAttachedToWindow) {
                addGroup(tr("Ngày khác"),QuickPick.Group.OTHER)
                content.post { if(content.isAttachedToWindow) addGroup(tr("Mẫu"),QuickPick.Group.TEMPLATE) }
            } }
        }
    }

    private fun applyQuickPick(pick:QuickPick) {
        val updated=QuickPicks.applyTo(collect(),pick)
        draft=updated
        suggestLocation=pick.key=="trip"
        titleInput.setText(updated.title)
        titleInput.setSelection(updated.title.length)
        syncLabels();refreshPreview()
    }

    private fun buildWhenSection(body:LinearLayout) {
        ReferenceUi.lineSection(body,tr("Khi nào"),topDp=24f,motif=true)
        val whenGroup=ReferenceUi.lineGroup(body)
        val dateLabel=if(Lang.english) "Date" else "Ngày"
        lineRow(whenGroup,dateLabel,{
            if(draft.lunar) "${draft.date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy",Locale.ROOT))} · ${Lunar.shortLabel(draft.date)}"
            else if(draft.date==LocalDate.now().plusDays(1)) tr("Ngày mai") else Countdown.shortDateWithYear(draft.date)
        },R.drawable.ic_line_cal,chevron=true) {
            dateSheet()
        }.apply { tag="editor_row_date" }

        val lunarToggle=ReferenceUi.lineToggle(whenGroup,tr("Theo âm lịch"),draft.lunar,R.drawable.ic_line_moon) { enabled ->
            if(!syncingLabels) mutate { it.copy(lunar=enabled,repeat=if(enabled && it.repeat==RepeatUnit.NONE) RepeatUnit.YEARS else it.repeat) }
        }.apply { tag="editor_toggle_lunar" }
        labels.add { if(lunarToggle.isChecked!=draft.lunar) lunarToggle.isChecked=draft.lunar }

        val timeRow=lineRow(whenGroup,tr("Giờ cụ thể"),{ draft.time?.format(DateTimeFormatter.ofPattern("HH:mm")).orEmpty() },R.drawable.ic_line_clock,chevron=false) {
            ReferenceUi.time(this,tr("Giờ sự kiện"),draft.time ?: LocalTime.of(9,0)) { time -> mutate { it.copy(time=time) } }
        }.apply { tag="editor_row_time" }
        val timeToggle=ReferenceUi.rowSwitch(this,draft.time!=null).apply {
            tag="editor_toggle_time";contentDescription=tr("Giờ cụ thể")
            setOnCheckedChangeListener { _,enabled ->
                if(!syncingLabels) mutate { it.copy(time=if(enabled) it.time ?: LocalTime.of(9,0) else null,repeat=if(!enabled && it.repeat==RepeatUnit.HOURS) RepeatUnit.NONE else it.repeat) }
            }
        }
        timeRow.addView(timeToggle,LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(10) })
        labels.add { timeRow.valueView.setTextColor(ReferenceUi.TEXT);if(timeToggle.isChecked!=(draft.time!=null)) timeToggle.isChecked=draft.time!=null }

        lineSelectorRow(whenGroup,tr("Lặp lại"),{ if(draft.repeat==RepeatUnit.NONE) tr("Không") else Countdown.repeatLabel(draft) },R.drawable.ic_line_repeat) { anchor ->
            repeatMenu(anchor)
        }.apply { tag="editor_row_repeat" }

        lineRow(whenGroup,tr("Địa điểm"),{
            if(draft.location.isNotBlank()) MapsLink.shortName(draft.location,24)
            else tr("Thêm địa điểm")
        },R.drawable.ic_line_pin) { locationSheet() }.apply { tag="editor_row_location" }
    }

    private fun dateSheet() {
        CalendarMonthPicker.showBottomSheet(this,tr("Ngày sự kiện"),draft.date,draft.lunar) { date ->
            mutate { it.copy(date=date) }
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

    // Opening Maps leaves the sheet; keep what was typed so Back from Maps doesn't lose it.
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
                val side=ReferenceUi.dp(context,ReferenceUi.CARD_PAD_H);background=null;setPadding(side,dp(13),side,dp(13))
                filters=arrayOf(android.text.InputFilter.LengthFilter(Event.MAX_LOCATION_LENGTH))
            }
            sheetGroup(content).addView(input,LinearLayout.LayoutParams(-1,-2))
            content.space(12)
            val actions=sheetGroup(content)
            ReferenceUi.row(actions,tr("Dán"),color=accent) {
                val clip=getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
                val pasted=clip?.takeIf { it.itemCount>0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
                if(pasted.isNotBlank()) {
                    input.setText(pasted.take(Event.MAX_LOCATION_LENGTH))
                    input.setSelection(input.text.length)
                }
            }.apply { tag="location_paste";showChevron=false }
            ReferenceUi.row(actions,tr("Chọn trên Google Maps"),color=accent) {
                val loc=input.text.toString().trim()
                if(loc.isNotBlank()) { keepLocation(loc);MapsLink.open(this,loc) }
                else MapsLink.open(this,"")
            }.apply { tag="location_pick_map";showChevron=false }
            val clear=ReferenceUi.row(actions,tr("Xoá"),color=ReferenceUi.RED) {
                input.text.clear()
            }.apply { tag="location_clear";showChevron=false }

            content.space(12)
            val mapsGroup=sheetGroup(content)
            ReferenceUi.row(mapsGroup,tr("Mở bản đồ"),color=accent) {
                val loc=input.text.toString().trim()
                if(loc.isNotBlank()) { keepLocation(loc);MapsLink.open(this,loc) }
            }.apply { tag="location_open_map";showChevron=false }
            ReferenceUi.row(mapsGroup,tr("Chỉ đường"),color=accent) {
                val loc=input.text.toString().trim()
                if(loc.isNotBlank()) { keepLocation(loc);MapsLink.directions(this,loc) }
            }.apply { tag="location_directions";showChevron=false }

            fun syncMapsVisibility() {
                val shown=if(input.text.toString().isBlank()) View.GONE else View.VISIBLE
                mapsGroup.visibility=shown;clear.visibility=shown;actions.getChildAt(actions.indexOfChild(clear)-1).visibility=shown // the line above it too
            }
            syncMapsVisibility()
            input.addTextChangedListener(object:TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { syncMapsVisibility() }
                override fun afterTextChanged(s:Editable?) {}
            })
        }
    }

    private fun currentColorName():String =
        if(draft.colorStart==null && draft.colorEnd==null && draft.colorMid==null)
            tr(WidgetRenderer.palettes.getOrElse(draft.palette) { WidgetRenderer.palettes[0] }.name)
        else tr("Tùy chỉnh")

    private fun buildLookSection(body:LinearLayout) {
        ReferenceUi.lineSection(body,tr("Trông thế nào"),topDp=24f,motif=true)
        val lookGroup=ReferenceUi.lineGroup(body).apply { tag="editor_look_group" }

        // 1. Màu: header row + featured horizontal swatch strip + dashed "+" custom colour button.
        lineRow(lookGroup,tr("Màu"),{ currentColorName() },R.drawable.ic_line_palette,chevron=false) { colorOptions() }.apply { tag="editor_row_color" }
        val colorStripRow=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(16),dp(2),dp(16),dp(14))
        }
        val strip=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        val scroll=HorizontalScrollView(this).apply {
            tag="editor_color_strip";isHorizontalScrollBarEnabled=false;clipToPadding=false
            addView(strip,FrameLayout.LayoutParams(-2,-2))
        }
        var selectedSwatch:View?=null
        val selectedPalette=if(draft.colorStart==null && draft.colorEnd==null && draft.colorMid==null) draft.palette else -1
        val shownPalettes=if(selectedPalette>=0 && selectedPalette !in FEATURED_PALETTES) FEATURED_PALETTES+selectedPalette else FEATURED_PALETTES
        shownPalettes.forEachIndexed { pos,index ->
            val palette=WidgetRenderer.palettes[index]
            val swatch=ColorSwatch(this,palette.start,palette.end,isDawnStamp=index==WidgetRenderer.DAWN_PALETTE_INDEX).apply {
                tag="color_swatch_$index"
                text=tr(palette.name);contentDescription=tr(palette.name)
                setOnClickListener { ReferenceUi.press(this);mutate { it.copy(palette=index,colorStart=null,colorEnd=null,colorMid=null) } }
            }
            labels.add {
                swatch.gradientStyle=draft.gradientStyle
                swatch.isSelected=draft.palette==index && draft.colorStart==null && draft.colorEnd==null && draft.colorMid==null
                swatch.invalidate()
            }
            if(index==selectedPalette) selectedSwatch=swatch
            strip.addView(swatch,LinearLayout.LayoutParams(dp(34),dp(34)).apply { if(pos>0) marginStart=dp(10) })
        }
        colorStripRow.addView(scroll,LinearLayout.LayoutParams(0,-2,1f))
        colorStripRow.addView(DashedAddColorButton(this).apply {
            tag="editor_color_custom";contentDescription=tr("Tùy chỉnh màu sắc")
            setOnClickListener { ReferenceUi.press(this);colorOptions() }
        },LinearLayout.LayoutParams(dp(34),dp(34)).apply { marginStart=dp(10) })
        lookGroup.addView(colorStripRow,LinearLayout.LayoutParams(-1,-2).apply { topMargin=-dp(4) })
        selectedSwatch?.let { target ->
            scroll.addOnLayoutChangeListener(object:View.OnLayoutChangeListener {
                override fun onLayoutChange(v:View,l:Int,t:Int,r:Int,b:Int,ol:Int,ot:Int,or:Int,ob:Int) {
                    if(scroll.width<=0) return
                    scroll.removeOnLayoutChangeListener(this)
                    scroll.post {
                        val visibleLeft=scroll.scrollX;val visibleRight=visibleLeft+scroll.width
                        if(target.left<visibleLeft || target.right>visibleRight) scroll.scrollTo((target.left-(scroll.width-target.width)/2).coerceAtLeast(0),0)
                    }
                }
            })
        }

        // 2. Nền widget: floating choice menu (⌃⌄) changing the 2×2 preview background immediately.
        lineSelectorRow(lookGroup,tr("Nền widget"),{ previewWidgetTheme.label },R.drawable.ic_line_wbg) { anchor ->
            val themes=pickableWidgetThemes(previewWidgetTheme)
            val sample=collect().let { it.copy(title=it.title.ifBlank { tr("Sự kiện mới") }) }
            ReferenceUi.choiceMenu(this,anchor,themes.map { target ->
                ReferenceUi.ChoiceMenuItem(
                    title=target.label,
                    selected=previewWidgetTheme==target,
                    tag="editor_wbg_${target.name}",
                    preview=ReferenceUi.widgetThemePreview(this,target,sample,ReferenceUi.glassLevel)
                ) {
                    previewWidgetTheme=target
                    syncLabels();refreshPreview()
                }
            })
        }.apply { tag="editor_row_widget_bg" }

        // 3. Họa tiết: floating choice menu (⌃⌄) with pattern preview tiles.
        lineSelectorRow(lookGroup,tr("Họa tiết"),{ WidgetRenderer.PATTERNS.getOrElse(draft.pattern) { tr("Không") } },R.drawable.ic_line_layers) { anchor ->
            val tint=WidgetRenderer.colors(draft).first
            ReferenceUi.choiceMenu(this,anchor,WidgetRenderer.PATTERNS.mapIndexed { index,name ->
                ReferenceUi.ChoiceMenuItem(
                    title=name,
                    selected=draft.pattern==index,
                    tag="editor_pat_$index",
                    preview=ReferenceUi.patternPreview(this,index,tint)
                ) {
                    mutate { it.copy(pattern=index) }
                }
            })
        }.apply { tag="editor_row_pattern" }

        // 4. Biểu tượng: a sheet with every icon.
        val glyphs=WidgetIcons.fonts(this)?.get(1)
        lineRow(lookGroup,tr("Biểu tượng"),{
            when {
                draft.iconImage.isNotBlank() -> tr("Ảnh")
                draft.iconText.isNotBlank() -> WidgetIcons.glyph(draft.iconText)?.takeIf { glyphs!=null } ?: draft.iconText
                ReferenceUi.theme==AppTheme.LIGHT -> tr("Mây")
                else -> "✦"
            }
        },R.drawable.ic_line_star) { iconPicker() }.apply {
            tag="editor_row_icon"
            // The glyph takes the font that has it; words keep the font of the row.
            val words=valueView.typeface;val size=valueView.textSize
            fun dress() { val own=value.length==1 && value[0].code>=0xe000;valueView.typeface=if(own) glyphs else words;valueView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,if(own) size*1.45f else size) }
            dress();labels.add { dress() }
        }
    }

    /** Q-160: white icons on shelves. The first shelf opens with the sheet, one more follows per frame. */
    private fun iconPicker() {
        ReferenceUi.sheet(this,tr("Biểu tượng")) { body,close ->
            val glyphs=WidgetIcons.fonts(this)?.get(1)
            val ink=if(ReferenceUi.theme==AppTheme.LIGHT) Color.rgb(44,48,62) else Color.WHITE
            fun choose(icon:String) { close();mutate { it.copy(icon=icon,pattern=if(it.pattern==0) WidgetRenderer.themeFor(icon) ?: 0 else it.pattern) } }
            fun tile(label:String,name:String,id:String,active:Boolean,color:Int=ink,action:()->Unit)=TextView(this).apply {
                tag=id;text=label;textSize=25f;setTextColor(color);gravity=Gravity.CENTER;includeFontPadding=false;contentDescription=name
                if(label.length==1 && label[0].code>=0xe000) typeface=glyphs
                isSelected=active;isClickable=true;isFocusable=true
                background=GradientDrawable().apply { setColor(ReferenceUi.groupColor(body));cornerRadius=dp(14).toFloat();if(active) setStroke(dp(2),ReferenceUi.ACCENT) }
                setOnClickListener { ReferenceUi.press(this);action() }
            }
            fun shelf(tiles:List<View>) = tiles.chunked(6).forEachIndexed { i,line ->
                val row=LinearLayout(this)
                for(n in 0 until 6) row.addView(line.getOrNull(n) ?: View(this),LinearLayout.LayoutParams(0,dp(48),1f).apply { if(n>0) marginStart=dp(8) })
                body.addView(row,LinearLayout.LayoutParams(-1,-2).apply { if(i>0) topMargin=dp(8) })
            }
            val current=draft.icon.replace("\uFE0F","")
            shelf(listOf(
                tile(if(ReferenceUi.theme==AppTheme.LIGHT) "☁" else "✦",tr("Không có biểu tượng"),"editor_icon_default",current.isEmpty(),WidgetRenderer.colors(draft).first) { choose("") },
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

    private fun buildRemindersSection(body:LinearLayout) {
        ReferenceUi.lineSection(body,tr("Nhắc nhở"),topDp=24f,motif=true)
        val remindGroup=ReferenceUi.lineGroup(body)
        notifySwitch=ReferenceUi.lineToggle(remindGroup,tr("Thông báo"),draft.notify,R.drawable.ic_line_bell) { enabled ->
            if(!syncingLabels) { mutate { it.copy(notify=enabled) };if(enabled) notificationPermission() }
        }.apply { tag="editor_toggle_notify" }
        labels.add { notifySwitch?.let { sw -> if(sw.isChecked!=draft.notify) sw.isChecked=draft.notify } }
        lineRow(remindGroup,tr("Nhắc trước"),{ if(draft.reminders.isEmpty()) tr("Không") else tr("%s mốc",draft.reminders.size) },R.drawable.ic_line_clock) {
            reminderPicker()
        }.apply { tag="editor_row_reminders" }
        val liveToggle=ReferenceUi.lineToggle(remindGroup,tr("Đếm giờ trong 24 giờ cuối"),draft.liveLastDay,R.drawable.ic_line_clock) { enabled ->
            if(!syncingLabels) { mutate { it.copy(liveLastDay=enabled) };if(enabled) notificationPermission() }
        }.apply { tag="editor_toggle_live" }
        labels.add { if(liveToggle.isChecked!=draft.liveLastDay) liveToggle.isChecked=draft.liveLastDay }
        val milestoneToggle=ReferenceUi.lineToggle(remindGroup,tr("Báo mốc tròn"),draft.milestones,R.drawable.ic_line_star,tr("100, 365, 500, 1000 ngày… và mỗi năm")) { enabled ->
            if(!syncingLabels) { mutate { it.copy(milestones=enabled) };if(enabled) notificationPermission() }
        }.apply { tag="editor_toggle_milestones" }
        val milestoneRow=if(milestoneToggle.parent===remindGroup) milestoneToggle else milestoneToggle.parent as View
        val updateMilestones:()->Unit={
            if(milestoneToggle.isChecked!=draft.milestones) milestoneToggle.isChecked=draft.milestones
            val show=Countdown.occurrence(draft).past || draft.after==AfterPolicy.COUNT_UP || draft.after==AfterPolicy.FIRST_DAY
            val state=if(show) View.VISIBLE else View.GONE
            milestoneRow.visibility=state
            val idx=remindGroup.indexOfChild(milestoneRow)
            if(idx>0) remindGroup.getChildAt(idx-1)?.visibility=state
        }
        labels.add(updateMilestones);updateMilestones()
    }

    private fun artworkSummary():String =
        if(draft.photoEnabled && draft.photo.isNotBlank()) tr("Đã tùy chỉnh") else tr("Không")

    private fun buildMoreSection(body:LinearLayout) {
        val moreCard=ReferenceUi.lineGroup(body).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin=dp(16)
        }
        lateinit var moreToggleRow:LineRow
        lateinit var moreDivider:View
        lateinit var moreGroup:LinearLayout
        moreToggleRow=ReferenceUi.lineRow(
            moreCard,tr("Tuỳ chọn thêm"),"",R.drawable.ic_line_sliders
        ) {
            moreExpanded=!moreExpanded
            moreToggleRow.isSelected=moreExpanded
            moreToggleRow.setChevronRotation(if(moreExpanded) 90f else 0f,animate=true)
            moreDivider.visibility=if(moreExpanded) View.VISIBLE else View.GONE
            moreGroup.visibility=if(moreExpanded) View.VISIBLE else View.GONE
            if(draft.id!=0L) store.setEditorMoreExpanded(moreExpanded)
        }.apply {
            tag="editor_more_toggle"
            subtitle=tr("Ảnh, nhiều mốc ngày, định dạng, sau khi đến hạn")
            isSelected=moreExpanded
            setChevronRotation(if(moreExpanded) 90f else 0f,animate=false)
        }
        moreDivider=View(this).apply {
            setBackgroundColor(ReferenceUi.LINE_DIVIDER)
            visibility=if(moreExpanded) View.VISIBLE else View.GONE
        }
        moreCard.addView(moreDivider,LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(54) })
        moreGroup=LinearLayout(this).apply {
            tag="editor_more_group";orientation=LinearLayout.VERTICAL
            visibility=if(moreExpanded) View.VISIBLE else View.GONE
        }
        moreCard.addView(moreGroup,LinearLayout.LayoutParams(-1,-2))
        ReferenceUi.lineRow(moreGroup,tr("Gửi sang…"),"",R.drawable.ic_line_share,chevron=false) {
            ReferenceUi.hideKeyboard(this)
            NoteExport.share(this,collect())
        }.apply { tag="editor_send_notes" }

        lineRow(moreGroup,tr("Ảnh và khung"),{ artworkSummary() },R.drawable.ic_line_image) { artworkSheet() }.apply { tag="editor_row_artwork" }
        lineRow(moreGroup,tr("Nhiều mốc ngày"),{ if(draft.extraDates.isEmpty()) tr("Không") else tr("%s ngày bổ sung",draft.extraDates.size) },R.drawable.ic_line_layers) { extraDatesSheet() }.apply { tag="editor_row_extra_dates" }
        lineRow(moreGroup,tr("Định dạng"),{ if(draft.display==DisplayMode.CUSTOM) tr("Tùy chỉnh") else draft.display.label },R.drawable.ic_line_wstyle) { formattingPicker() }.apply { tag="editor_row_format" }
        lineSelectorRow(moreGroup,tr("Sau khi đến hạn"),{ draft.after.label },R.drawable.ic_line_flag) { anchor ->
            ReferenceUi.choiceMenu(this,anchor,AfterPolicy.entries.map { policy ->
                ReferenceUi.ChoiceMenuItem(title=policy.label,selected=draft.after==policy,tag="after_opt_${policy.name}") {
                    if(policy==AfterPolicy.DELETE) ReferenceUi.confirm(this,tr("Tự xóa sau hạn?"),tr("Sự kiện sẽ bị xóa sau khi tất cả các mốc đã qua. Hành động này không thể hoàn tác."),tr("Dùng tự xóa")) { mutate { it.copy(after=policy) } }
                    else mutate { it.copy(after=policy) }
                }
            })
        }.apply { tag="editor_row_after" }
        lineRow(moreGroup,tr("Lời nhắn ngày đến hạn"),{ tr(draft.todayMessage) },R.drawable.ic_line_msg) {
            ReferenceUi.input(this,tr("Lời nhắn ngày đến hạn"),draft.todayMessage,tr("Hôm nay")) { value -> mutate { it.copy(todayMessage=value.take(40)) } }
        }.apply { tag="editor_row_today_msg" }
        val workdaysToggle=ReferenceUi.lineToggle(moreGroup,tr("Chỉ tính ngày làm việc"),draft.skipHolidays && 6 in draft.excludedWeekdays && 7 in draft.excludedWeekdays,R.drawable.ic_line_cal) { enabled ->
            if(!syncingLabels) mutate {
                val wk=if(enabled) it.excludedWeekdays+setOf(6,7) else it.excludedWeekdays-setOf(6,7)
                it.copy(excludedWeekdays=wk,skipHolidays=enabled)
            }
        }.apply { tag="editor_toggle_workdays" }
        labels.add {
            val active=draft.skipHolidays && 6 in draft.excludedWeekdays && 7 in draft.excludedWeekdays
            if(workdaysToggle.isChecked!=active) workdaysToggle.isChecked=active
        }
        lineRow(moreGroup,tr("Bỏ qua ngày khi đếm"),{ if(draft.excludedDates.isEmpty() && draft.excludedWeekdays.isEmpty() && !draft.skipHolidays) "" else tr("Đã tùy chỉnh") },R.drawable.ic_line_sliders) { modifiersPicker() }.apply { tag="editor_row_modifiers" }
        lineRow(moreGroup,tr("Múi giờ"),{ draft.zoneId.ifBlank { tr("Theo thiết bị") }.replace('_',' ') },R.drawable.ic_line_globe) { timezonePicker() }.apply { tag="editor_row_timezone" }
        lineRow(moreGroup,tr("Bắt đầu đếm từ"),{ Countdown.shortDate(draft.startDate) },R.drawable.ic_line_start) {
            CalendarMonthPicker.showBottomSheet(this,tr("Bắt đầu đếm từ"),draft.startDate) { date -> mutate { it.copy(startDate=date) } }
        }.apply { tag="editor_row_start_date" }
        val studyRow=lineRow(moreGroup,tr("Kế hoạch ôn"),{
            if(StudyPlan.isStudyPlan(draft.checklist)) tr("%s mục",draft.checklist.size) else ""
        },R.drawable.ic_line_doc) { studyPlanSheet() }.apply { tag="editor_row_study" }
        val updateStudy:()->Unit={
            val future=Countdown.occurrence(draft).date.isAfter(LocalDate.now())
            val state=if(future) View.VISIBLE else View.GONE
            studyRow.visibility=state
            val idx=moreGroup.indexOfChild(studyRow)
            if(idx>0) moreGroup.getChildAt(idx-1)?.visibility=state
        }
        labels.add(updateStudy);updateStudy()
    }

    private fun studyPlanSheet() {
        var bufferDays=1
        val existingTopics=draft.checklist.joinToString("\n") { StudyPlan.stripPrefix(it.text) }
        ReferenceUi.sheet(this,tr("Kế hoạch ôn")) { content,close ->
            val input=field(existingTopics,tr("Mỗi dòng một chương hoặc chủ đề"),true).apply {
                tag="study_topics_input";minLines=5;maxLines=10;textSize=15f
                gravity=Gravity.TOP or Gravity.START
            }
            content.addView(input,LinearLayout.LayoutParams(-1,-2))
            content.space(16)
            ReferenceUi.section(content,tr("Ôn xong trước ngày thi"))
            val seg=LinearLayout(this).apply {
                orientation=LinearLayout.HORIZONTAL
                val isLight=ReferenceUi.theme==AppTheme.LIGHT
                background=shape(if(isLight) ReferenceUi.CONTROL else Color.rgb(28,28,30),12)
                setPadding(dp(3),dp(3),dp(3),dp(3))
            }
            val buttons=mutableListOf<Button>()
            fun refreshButtons() {
                val isLight=ReferenceUi.theme==AppTheme.LIGHT
                buttons.forEachIndexed { idx,btn ->
                    val active=idx==bufferDays
                    btn.isSelected=active
                    btn.setTextColor(if(active) ReferenceUi.TEXT else ReferenceUi.LINE_MUTED)
                    btn.typeface=Typeface.create("sans-serif",if(active) Typeface.BOLD else Typeface.NORMAL)
                    btn.background=if(active) shape(if(isLight) Color.WHITE else Color.rgb(58,58,60),10) else null
                }
            }
            listOf(0,1,2,3).forEach { days ->
                val btn=Button(this).apply {
                    tag="study_buffer_$days"
                    text=if(days==0) tr("Đúng ngày") else tr("%s ngày",days)
                    isAllCaps=false;setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,12.5f*resources.configuration.fontScale.coerceAtMost(1.05f));minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0 // four in one row
                    setPadding(dp(4),dp(10),dp(4),dp(10));maxLines=1;ellipsize=TextUtils.TruncateAt.END
                    setOnClickListener { ReferenceUi.press(this);bufferDays=days;refreshButtons() }
                }
                buttons.add(btn)
                seg.addView(btn,LinearLayout.LayoutParams(0,-2,1f))
            }
            refreshButtons()
            content.addView(seg,LinearLayout.LayoutParams(-1,-2))
            content.space(18)
            val actions=sheetGroup(content)
            ReferenceUi.row(actions,tr("Chia lịch"),color=accent) {
                val topics=input.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
                if(topics.isEmpty()) {
                    input.error=tr("Hãy nhập ít nhất một chủ đề")
                    input.requestFocus()
                    return@row
                }
                val today=LocalDate.now()
                val examDate=Countdown.occurrence(draft).date
                val items=StudyPlan.split(topics,from=today,to=examDate.minusDays(bufferDays.toLong()))
                    .map { new -> new.copy(note=draft.checklist.find { StudyPlan.stripPrefix(it.text)==StudyPlan.stripPrefix(new.text) }?.note.orEmpty()) }
                mutate { it.copy(checklist=items) }
                close()
            }.apply { tag="study_split_btn";showChevron=false }
        }
    }

    private fun buildActionBar(body:LinearLayout) {
        val wrap=LinearLayout(this).apply { tag="editor_action_bar";orientation=LinearLayout.VERTICAL }
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val tileBg=if(isLight) Color.WHITE else ReferenceUi.LINE_GROUP_BG
        val strokeColor=if(isLight) ReferenceUi.SEPARATOR else DawnArt.CARD_STROKE
        fun tile(tileTag:String,label:String,iconRes:Int,onClick:()->Unit):LinearLayout = LinearLayout(this).apply {
            tag=tileTag;orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
            isClickable=true;isFocusable=true;contentDescription=label
            background=shape(tileBg,16).apply { setStroke(1,strokeColor) }
            addView(ImageView(this@EventEditorActivity).apply {
                setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,iconRes,ReferenceUi.LINE_ICON))
                scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(dp(20),dp(20)))
            addView(text(label,12.5f,ReferenceUi.TEXT).apply {
                maxLines=1;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.CENTER
            },LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(5) })
            setOnClickListener { ReferenceUi.press(this);onClick() }
        }
        val archived=store.isArchived(draft)
        val tiles=listOf(
            tile("editor_action_share",tr("Chia sẻ"),R.drawable.ic_line_share) { share() },
            tile("editor_action_duplicate",tr("Nhân bản"),R.drawable.ic_line_copy) {
                val current=collect()
                if(current.title.isBlank()) { titleInput.error=tr("Bạn hãy đặt tên sự kiện");return@tile }
                runCatching {
                    val saved=store.save(current.copy(id=0,title=current.title+tr(" (bản sao)")))
                    CalendarSync.syncSingleEvent(this,saved.id)
                    WidgetEngine.refreshSoon(this,"Nhân bản sự kiện");ReminderScheduler.reschedule(this)
                    startActivity(Intent(this,EventEditorActivity::class.java).putExtra("event_id",saved.id));finish()
                }.onFailure { errorDialog(it) }
            },
            tile("editor_action_archive",if(archived) tr("Khôi phục") else tr("Lưu trữ"),R.drawable.ic_line_archive) {
                runCatching { store.archive(collect(),!archived);CalendarSync.syncSingleEvent(this,draft.id);WidgetEngine.refreshSoon(this,"Lưu trữ");ReminderScheduler.reschedule(this);finish() }.onFailure { errorDialog(it) }
            }
        )
        tiles.forEachIndexed { idx,t ->
            row.addView(t,LinearLayout.LayoutParams(0,dp(62),1f).apply { if(idx>0) marginStart=dp(8) })
        }
        wrap.addView(row,LinearLayout.LayoutParams(-1,-2))
        val deleteBtn=Button(this).apply {
            tag="editor_action_delete";text=tr("Xóa sự kiện");isAllCaps=false;textSize=15f
            setTextColor(ReferenceUi.RED);typeface=Typeface.create("sans-serif",Typeface.BOLD)
            background=ReferenceUi.rowBackground();gravity=Gravity.CENTER
            minWidth=0;minimumWidth=0;minHeight=dp(52);minimumHeight=dp(52)
            setOnClickListener {
                ReferenceUi.press(this)
                ReferenceUi.confirm(this@EventEditorActivity,tr("Xóa sự kiện?"),tr("Sự kiện này sẽ bị xóa khỏi danh sách và các widget.")) {
                    store.delete(draft.id);CalendarSync.syncSingleEvent(this@EventEditorActivity,draft.id,deleted=true);WidgetEngine.refreshSoon(this@EventEditorActivity,"Xóa sự kiện");ReminderScheduler.reschedule(this@EventEditorActivity);finish()
                }
            }
        }
        wrap.addView(deleteBtn,LinearLayout.LayoutParams(-1,dp(52)).apply { topMargin=dp(8) })
        body.addView(wrap,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(16) })
    }

    private fun colorOptions() {
        val (first,last)=WidgetRenderer.colors(draft);val middle=draft.colorMid ?: ColorHarmony.blend(first,last)
        fun swatch(color:Int)=ReferenceUi.shape(this,color,10f).apply { setStroke(dp(1),ReferenceUi.SEPARATOR) }
        fun blend(style:GradientStyle)=WidgetRenderer.gradientDrawable(first,last,style,dp(10).toFloat(),mid=draft.colorMid)
        // Ready-made sets first, then one colour at a time; each row shows what the event has now.
        val items=listOf(
            Triple(7,tr("Tất cả bảng màu"),blend(GradientStyle.entries[0])),
            Triple(6,tr("Phối màu"),ReferenceUi.harmonyPreview(this,first,ColorHarmony.Kind.entries[0])),
            Triple(4,tr("Kiểu gradient"),blend(draft.gradientStyle)),
            Triple(0,tr("Màu đầu"),swatch(first)),
            Triple(5,tr("Màu giữa"),swatch(middle)),
            Triple(1,tr("Màu cuối"),swatch(last)),
            Triple(3,tr("Một màu đồng nhất"),swatch(first)),
            Triple(2,tr("Màu chữ"),swatch(draft.textColor))
        )
        ReferenceUi.choices(this,tr("Màu sắc"),items.map { it.second },preview={ items[it].third }) { index ->
            when(items[index].first) {
                0 -> ColorPicker.show(this,tr("Màu đầu"),WidgetRenderer.colors(draft).first) { color -> mutate { it.copy(colorStart=color) } }
                1 -> ColorPicker.show(this,tr("Màu cuối"),WidgetRenderer.colors(draft).second) { color -> mutate { it.copy(colorEnd=color) } }
                2 -> ColorPicker.show(this,tr("Màu chữ"),draft.textColor) { color -> mutate { it.copy(textColor=color) } }
                3 -> mutate { val color=WidgetRenderer.colors(it).first;it.copy(colorStart=color,colorEnd=color) }
                4 -> {
                    val (start,end)=WidgetRenderer.colors(draft)
                    ReferenceUi.choices(this,tr("Kiểu gradient"),GradientStyle.entries.map { it.label },draft.gradientStyle.ordinal,
                        preview={ i -> WidgetRenderer.gradientDrawable(start,end,GradientStyle.entries[i],dp(10).toFloat(),mid=draft.colorMid) }) { i ->
                        mutate { it.copy(gradientStyle=GradientStyle.entries[i]) }
                    }
                }
                5 -> {
                    val (start,end)=WidgetRenderer.colors(draft)
                    ColorPicker.show(this,tr("Màu giữa"),draft.colorMid ?: ColorHarmony.blend(start,end),tr("Tự động"),{ mutate { it.copy(colorMid=null) } }) { color ->
                        mutate { it.copy(colorMid=color) }
                    }
                }
                6 -> {
                    val baseStart=WidgetRenderer.colors(draft).first
                    ReferenceUi.choices(this,tr("Phối màu"),ColorHarmony.Kind.entries.map { it.label }+tr("Ngẫu nhiên hài hoà"),
                        preview={ i -> ReferenceUi.harmonyPreview(this,baseStart,ColorHarmony.Kind.entries.getOrNull(i)) }) { i ->
                        mutate { event ->
                            if(i<ColorHarmony.Kind.entries.size) {
                                val kind=ColorHarmony.Kind.entries[i]
                                val (s,m,e)=ColorHarmony.triad(WidgetRenderer.colors(event).first,kind)
                                event.copy(colorStart=s,colorMid=m ?: event.colorMid,colorEnd=e)
                            } else {
                                val (start,end)=ColorHarmony.random()
                                event.copy(colorStart=start,colorEnd=end)
                            }
                        }
                    }
                }
                else -> {
                    val visible=WidgetRenderer.palettes.indices.filter { it !in WidgetRenderer.HIDDEN_PALETTES || it==draft.palette }
                    val currentPos=if(draft.colorStart==null && draft.colorEnd==null && draft.colorMid==null) visible.indexOf(draft.palette) else -1
                    ReferenceUi.choices(this,tr("Tất cả bảng màu"),visible.map { tr(WidgetRenderer.palettes[it].name) },currentPos,
                        preview={ pos ->
                            val p=WidgetRenderer.palettes[visible[pos]]
                            WidgetRenderer.gradientDrawable(p.start,p.end,draft.gradientStyle,dp(10).toFloat())
                        }) { pos ->
                        mutate { it.copy(palette=visible[pos],colorStart=null,colorEnd=null,colorMid=null) }
                    }
                }
            }
        }
    }

    private fun artworkSheet() {
        ReferenceUi.sheet(this,tr("Ảnh và khung")) { content,_ ->
            fun render() {
                content.removeAllViews()
                val photoGroup=sheetGroup(content)
                val photoDetails=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
                ReferenceUi.toggle(photoGroup,tr("Khung ảnh"),frameEnabled,"▧") { enabled ->
                    frameEnabled=enabled;mutate { it.copy(photoEnabled=enabled) };photoDetails.visibility=if(enabled) View.VISIBLE else View.GONE
                }
                ReferenceUi.row(photoDetails,tr("Ảnh"),if(draft.photo.isBlank()) tr("Chọn ảnh") else tr("Đổi ảnh"),"▧") { pickPhoto() }
                ReferenceUi.row(photoDetails,tr("Ảnh Bình minh"),"","◐") { applyDawnArtwork();render() }
                ReferenceUi.row(photoDetails,tr("Kiểu khung"),draft.photoFrame.label) {
                    ReferenceUi.choices(this,tr("Kiểu khung"),PhotoFrame.entries.map { it.label },draft.photoFrame.ordinal,
                        preview={ index -> ReferenceUi.photoFramePreview(this,PhotoFrame.entries[index]) }) { index ->
                        mutate { it.copy(photoFrame=PhotoFrame.entries[index]) };render()
                    }
                }
                ReferenceUi.toggle(photoDetails,tr("Dùng ảnh làm nền"),draft.photoAsBackground) { enabled -> mutate { it.copy(photoAsBackground=enabled) } }
                if(draft.photo.isNotBlank()) {
                    ReferenceUi.row(photoDetails,tr("Bỏ ảnh đã chọn"),color=ReferenceUi.RED) { mutate { it.copy(photo="") };render() }
                }
                photoGroup.addView(photoDetails);photoDetails.visibility=if(frameEnabled) View.VISIBLE else View.GONE
                ReferenceUi.animateLayout(content)
            }
            render()
        }
    }

    private fun extraDatesSheet() {
        ReferenceUi.sheet(this,tr("Nhiều mốc ngày")) { content,close ->
            val card=sheetGroup(content)
            val extraRow=ReferenceUi.row(card,tr("Các mốc ngày bổ sung"),if(draft.extraDates.isEmpty()) tr("Không") else tr("%s ngày bổ sung",draft.extraDates.size),"▦") {
                calendarPicker(tr("Các mốc ngày bổ sung"),draft.extraDates.toSet(),draft.date) { chosen ->
                    mutate { it.copy(extraDates=chosen.sorted().filter { date -> date!=it.date }.take(100)) }
                    close()
                }
            }
            extraRow.tag="editor_extra_dates_pick"
            ReferenceUi.row(card,tr("Nhập sự kiện"),icon="⇩") { close();importPicker() }.apply { tag="editor_import_events" }
        }
    }

    private fun customRepeatPicker() {
        lateinit var interval:NumberPicker;lateinit var unit:NumberPicker;val units=RepeatUnit.entries.filter { it!=RepeatUnit.NONE }
        ReferenceUi.bottomSheet(this,tr("Lặp tùy chỉnh"),onDone={
            interval.clearFocus();unit.clearFocus();val chosen=units[unit.value]
            mutate { it.copy(repeat=chosen,interval=interval.value,time=if(chosen==RepeatUnit.HOURS) it.time ?: LocalTime.of(9,0) else it.time) }
        }) { content,_ ->
            val card=sheetGroup(content);val summary=ReferenceUi.row(card,tr("Mỗi"),"");val wheels=LinearLayout(this).apply { gravity=Gravity.CENTER }
            interval=NumberPicker(this).apply { minValue=1;maxValue=999;value=draft.interval;wrapSelectorWheel=false;contentDescription=tr("Khoảng lặp");descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS;if(Build.VERSION.SDK_INT>=29) textColor=ReferenceUi.TEXT }
            unit=NumberPicker(this).apply { minValue=0;maxValue=units.lastIndex;displayedValues=units.map { it.label.lowercase(Locale.ROOT) }.toTypedArray();value=units.indexOf(draft.repeat).coerceAtLeast(0);wrapSelectorWheel=false;contentDescription=tr("Đơn vị lặp");descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS;if(Build.VERSION.SDK_INT>=29) textColor=ReferenceUi.TEXT }
            fun update() { summary.text=tr("Mỗi\n%s %s",interval.value,Lang.unit(CountUnit.valueOf(units[unit.value].name),interval.value)) }
            interval.setOnValueChangedListener { _,_,_ -> update() };unit.setOnValueChangedListener { _,_,_ -> update() }
            wheels.addView(interval,LinearLayout.LayoutParams(0,dp(180),1f));wheels.addView(unit,LinearLayout.LayoutParams(0,dp(180),1f));card.addView(wheels);update()
            content.space(10)
            ReferenceUi.note(content,tr("Ngày cuối tháng được giữ làm mốc: nếu tháng thiếu ngày 31, sự kiện dùng ngày cuối tháng rồi trở lại ngày 31 ở tháng sau."))
        }
    }

    private fun formattingPicker() {
        var working=collect();val selected=working.units.toMutableSet()
        if(working.display!=DisplayMode.CUSTOM) selected.addAll(when(working.display) {
            DisplayMode.WEEKS -> setOf(CountUnit.WEEKS);DisplayMode.MONTHS -> setOf(CountUnit.MONTHS);DisplayMode.YEARS -> setOf(CountUnit.YEARS,CountUnit.MONTHS);else -> emptySet()
        })
        var custom=working.display in setOf(DisplayMode.CUSTOM,DisplayMode.WEEKS,DisplayMode.MONTHS,DisplayMode.YEARS)
        var live=working.display==DisplayMode.LIVE
        lateinit var unitGroup:LinearLayout;lateinit var sample:TextView;lateinit var customToggle:Switch
        ReferenceUi.bottomSheet(this,tr("Định dạng"),onDone={
            mutate { it.copy(display=if(live) DisplayMode.LIVE else if(custom) DisplayMode.CUSTOM else store.inheritedDisplay(),units=if(custom) selected.toSet() else store.defaults().units,showDate=working.showDate,dateStyle=working.dateStyle) }
        }) { content,_ ->
            fun updateSample() {
                val event=working.copy(display=if(live) DisplayMode.LIVE else if(custom) DisplayMode.CUSTOM else store.inheritedDisplay(),units=if(custom) selected.toSet() else store.defaults().units)
                sample.text=tr("Xem trước cho “%s”:\n%s → %s",event.title.ifBlank { tr("Sự kiện mới") },Countdown.formatDate(event.date),Countdown.components(event).joinToString(" ") { "${it.text} ${it.label}" })
            }
            customToggle=ReferenceUi.toggle(sheetGroup(content),tr("Đơn vị tùy chỉnh"),custom) { enabled -> custom=enabled;unitGroup.visibility=if(enabled) View.VISIBLE else View.GONE;updateSample() }
            ReferenceUi.help(content,tr("Chọn các đơn vị được dùng riêng cho sự kiện này. Ngày được dùng khi không chọn đơn vị lớn hơn."))
            content.space(16);unitGroup=sheetGroup(content)
            listOf(CountUnit.WEEKS,CountUnit.MONTHS,CountUnit.YEARS).forEach { countUnit -> ReferenceUi.toggle(unitGroup,countUnit.label.replaceFirstChar { it.titlecase() },countUnit in selected) { enabled -> if(enabled) selected.add(countUnit) else selected.remove(countUnit);updateSample() } }
            unitGroup.visibility=if(custom) View.VISIBLE else View.GONE
            content.space(14);ReferenceUi.toggle(sheetGroup(content),tr("Đồng hồ trực tiếp"),live) { enabled -> live=enabled;updateSample() }
            val extras=sheetGroup(content)
            listOf(CountUnit.DAYS,CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS).forEach { countUnit -> ReferenceUi.toggle(extras,countUnit.label.replaceFirstChar { it.titlecase() },countUnit in selected) { enabled -> if(enabled) selected.add(countUnit) else selected.remove(countUnit);custom=true;customToggle.isChecked=true;updateSample() } }
            ReferenceUi.help(content,tr("Giờ, phút và giây dùng thời gian thực. Widget được cập nhật theo lịch Android; bản xem trước chạy trực tiếp khi màn hình này mở."))
            content.space(14);val dates=sheetGroup(content)
            ReferenceUi.toggle(dates,tr("Hiện ngày sự kiện"),working.showDate) { enabled -> working=working.copy(showDate=enabled) }
            val dateRow=ReferenceUi.row(dates,tr("Định dạng ngày"),working.dateStyle.label)
            dateRow.setOnClickListener { ReferenceUi.choices(this,tr("Định dạng ngày"),DateStyle.entries.map { it.label },working.dateStyle.ordinal) { index -> working=working.copy(dateStyle=DateStyle.entries[index]);dateRow.text=tr("Định dạng ngày\n%s",working.dateStyle.label) } }
            sample=text("",13f,muted).apply { setPadding(dp(12),dp(14),dp(12),dp(4));setLineSpacing(dp(3).toFloat(),1f) };content.addView(sample);updateSample()
            ReferenceUi.animateLayout(content)
        }
    }

    private fun reminderPicker() {
        val choices=listOf(0L,1800L,3600L,7200L,86400L,172800L,604800L,1209600L,2419200L,7776000L)
        val names=listOf(tr("Đúng lúc đến hạn"),tr("30 phút trước"),tr("1 giờ trước"),tr("2 giờ trước"),tr("1 ngày trước"),tr("2 ngày trước"),tr("1 tuần trước"),tr("2 tuần trước"),tr("4 tuần trước"),tr("3 tháng trước"))
        val values=BooleanArray(choices.size) { choices[it] in draft.reminders }
        ReferenceUi.bottomSheet(this,tr("Nhắc trước"),onDone={
            mutate { it.copy(reminders=choices.filterIndexed { index,_ -> values[index] }) }
        }) { content,_ ->
            val group=sheetGroup(content)
            names.forEachIndexed { index,label ->
                if(index>0) group.addView(View(this).apply { setBackgroundColor(ReferenceUi.SEPARATOR) },LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(16) })
                val check=ReferenceUi.tickBox(this).apply {
                    text=label;textSize=ReferenceUi.TEXT_ROW;setTextColor(ReferenceUi.TEXT)
                    isChecked=values[index]
                    setPadding(dp(16),dp(12),dp(16),dp(12));minHeight=dp(52)
                    setOnCheckedChangeListener { _,on -> values[index]=on }
                }
                group.addView(check,LinearLayout.LayoutParams(-1,-2))
            }
        }
    }

    private fun modifiersPicker() {
        var days=draft.excludedWeekdays.toMutableSet();var dates=draft.excludedDates
        ReferenceUi.bottomSheet(this,tr("Bỏ qua ngày khi đếm"),onDone={
            mutate { it.copy(excludedWeekdays=days.toSet(),excludedDates=dates) }
        }) { content,_ ->
            ReferenceUi.section(content,tr("Loại các thứ trong tuần"))
            val presets=sheetGroup(content);val buttons=mutableListOf<Pair<ReferenceRow,Set<Int>>>()
            fun update() { buttons.forEach { (button,set) -> button.text=button.text.toString().substringBefore('\n')+"\n"+if(days==set) "✓" else "" } }
            listOf(tr("Không loại trừ") to emptySet(),tr("Bỏ cuối tuần (Thứ sáu – CN)") to setOf(5,6,7),tr("Bỏ cuối tuần (Thứ bảy – CN)") to setOf(6,7),tr("Bỏ Chủ nhật") to setOf(7)).forEach { (name,set) -> buttons.add(ReferenceUi.row(presets,name) { days=set.toMutableSet();update() } to set) };update()
            ReferenceUi.row(presets,tr("Chọn từng thứ")) { ReferenceUi.multiChoices(this,tr("Loại các thứ"),listOf(tr("Thứ hai"),tr("Thứ ba"),tr("Thứ tư"),tr("Thứ năm"),tr("Thứ sáu"),tr("Thứ bảy"),tr("Chủ nhật")),BooleanArray(7) { it+1 in days }) { selected -> days=(1..7).filter { selected[it-1] }.toMutableSet();update() } }
            ReferenceUi.help(content,tr("Các ngày được chọn sẽ không tính vào số ngày và tuần của bộ đếm."))
            content.space(18);ReferenceUi.section(content,tr("Loại các ngày cụ thể"))
            val datesRow=ReferenceUi.row(sheetGroup(content),tr("Chọn ngày"),tr("%s ngày",dates.size))
            datesRow.setOnClickListener { calendarPicker(tr("Ngày không tính"),dates) { chosen -> dates=chosen;datesRow.text=tr("Chọn ngày\n%s ngày",dates.size) } }
            ReferenceUi.help(content,tr("Chỉ áp dụng cho sự kiện này. Tháng/năm dùng lịch thực; đồng hồ trực tiếp dùng thời gian thực."))
        }
    }

    private fun calendarPicker(title:String,current:Set<LocalDate>,initial:LocalDate=LocalDate.now(),onApply:(Set<LocalDate>)->Unit) {
        CalendarMonthPicker.show(this,title,current.minOrNull() ?: initial,current,multiple=true,onApply)
    }

    private fun timezonePicker() {
        ReferenceUi.sheet(this,tr("Múi giờ")) { content,close ->
            val search=field("",tr("Tìm thành phố hoặc múi giờ")).apply { textSize=15f };content.addView(search);content.space(14)
            val results=sheetGroup(content);val zones=ZoneId.getAvailableZoneIds().sorted()
            fun render(query:String) {
                results.removeAllViews();ReferenceUi.row(results,tr("Theo thiết bị"),if(draft.zoneId.isBlank()) "✓" else "") { mutate { it.copy(zoneId="") };close() }
                zones.filter { it.replace('_',' ').contains(query,true) }.take(120).forEach { zone -> ReferenceUi.row(results,zone.replace('_',' '),if(draft.zoneId==zone) "✓" else "") { mutate { it.copy(zoneId=zone) };close() } }
            }
            search.addTextChangedListener(object:TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { render(s.toString()) }
                override fun afterTextChanged(s:Editable?) {}
            });render("")
        }
    }

    private fun importPicker() {
        ReferenceUi.choices(this,tr("Nhập sự kiện"),listOf(tr("Từ file sự kiện / ảnh QR"),tr("Từ lịch Android"))) { index ->
            if(index==0) importFile()
            else startActivity(Intent(this,MainActivity::class.java).putExtra("open_import_calendar",true))
        }
    }
    private fun importFile() { draft=collect();startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="*/*";putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("application/json","image/*"));addCategory(Intent.CATEGORY_OPENABLE) },53) }
    private fun pickIcon() { draft=collect();startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="image/*";addCategory(Intent.CATEGORY_OPENABLE) },54) }
    private fun pickPhoto() { draft=collect();startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="image/*";addCategory(Intent.CATEGORY_OPENABLE) },51) }
    private fun applyDawnArtwork() {
        offScreen({ PhotoStorage.saveBitmap(this,DawnArt.render(1080,1920)) },::errorDialog) { name -> frameEnabled=true;mutate { it.copy(photo=name,photoEnabled=true) } }
    }
    private fun notificationPermission() { if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) { launchingChild=true;requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),72) } } // the system dialog is not "leaving": don't autosave and close
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==72 && results.firstOrNull()!=PackageManager.PERMISSION_GRANTED) { mutate { it.copy(notify=false) };notifySwitch?.isChecked=false;ReferenceUi.showMessage(this,tr("Thông báo chưa được cho phép"),tr("Bạn có thể bật quyền thông báo trong Cài đặt để nhận nhắc nhở.")) }
    }
    @Deprecated("Activity result compatibility")
    override fun onActivityResult(request:Int,result:Int,data:Intent?) {
        super.onActivityResult(request,result,data);if(result!=RESULT_OK) return
        val file=data?.data ?: return
        when(request) {
            54 -> offScreen({ PhotoStorage.importIcon(this,file) },::errorDialog) { name -> mutate { it.copy(icon=Event.ICON_IMAGE+name) } }
            51 -> offScreen({ PhotoStorage.import(this,file) },::errorDialog) { name -> frameEnabled=true;mutate { it.copy(photo=name,photoEnabled=true) } }
            53 -> offScreen({ EventShare.read(this,file) },::errorDialog) { imported -> draft=imported.copy(id=draft.id);frameEnabled=draft.photoEnabled && draft.photo.isNotBlank();build() }
        }
    }
    // Home/Recents: the launcher icon clears the task back to the list (clearTaskOnLaunch), so keep the changes now, as Back does.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if(!launchingChild && ::titleInput.isInitialized && titleInput.text.isNotBlank() && hasUnsavedChanges()) saveEvent(fromBack=true)
    }
    private fun saveEvent(fromBack:Boolean=false) {
        if(titleInput.text.toString().isBlank()) { titleInput.error=tr("Bạn hãy đặt tên sự kiện");titleInput.requestFocus();return }
        runCatching {
            val saved=store.save(collect())
            if(previewWidgetTheme!=initialWidgetTheme) {
                val wid=widgetId()
                if(wid!=AppWidgetManager.INVALID_APPWIDGET_ID) store.setConfig(wid,store.config(wid).copy(theme=previewWidgetTheme))
                else store.setDefaultWidgetTheme(previewWidgetTheme)
            }
            CalendarSync.syncSingleEvent(this,saved.id);WidgetEngine.refreshSoon(this,"Lưu sự kiện");ReminderScheduler.reschedule(this)
        }.onSuccess {
            if(fromBack) Toast.makeText(this,tr("Đã lưu thay đổi"),Toast.LENGTH_SHORT).show()
            ReferenceUi.hideKeyboard(this);finish()
        }.onFailure { errorDialog(it) }
    }
    private fun errorDialog(error:Throwable) { ReferenceUi.showMessage(this,tr("Chưa thực hiện được"),error.localizedMessage ?: tr("Vui lòng thử lại")) }
}

private class ColorSwatch(context:android.content.Context,private val startColor:Int,private val endColor:Int,private val isDawnStamp:Boolean=false):Button(context) {
    var gradientStyle:GradientStyle=GradientStyle.DIAGONAL
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val checkPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND
    }
    private val clip=Path()
    init { background=null;stateListAnimator=null;setPadding(0,0,0,0);minimumWidth=0;minimumHeight=0;minWidth=0;minHeight=0 }
    override fun onDraw(canvas:Canvas) {
        val r=minOf(width,height)/2f;val d=resources.displayMetrics.density
        val fillR=if(isSelected) r-3.5f*d else r-d
        paint.style=Paint.Style.FILL;paint.color=Color.BLACK
        clip.reset();clip.addCircle(width/2f,height/2f,fillR,Path.Direction.CW)
        canvas.save();canvas.clipPath(clip)
        if(isDawnStamp) DawnArt.drawStamp(canvas,width.toFloat(),height.toFloat(),lowTier=true,readabilityScrim=false)
        else WidgetRenderer.drawBackground(canvas,paint,width.toFloat(),height.toFloat(),startColor,endColor,gradientStyle)
        canvas.restore()
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        if(isSelected) {
            paint.style=Paint.Style.STROKE;paint.strokeWidth=1.8f*d;paint.color=ReferenceUi.ACCENT
            canvas.drawCircle(width/2f,height/2f,r-1.2f*d,paint)
            val lum=(Color.luminance(startColor)+Color.luminance(endColor))/2f
            checkPaint.strokeWidth=2f*d
            checkPaint.color=if(!isDawnStamp && lum>0.55f) 0xFF111111.toInt() else Color.WHITE
            val cx=width/2f;val cy=height/2f;val s=fillR*0.42f
            canvas.drawLine(cx-s*0.8f,cy+s*0.05f,cx-s*0.15f,cy+s*0.7f,checkPaint)
            canvas.drawLine(cx-s*0.15f,cy+s*0.7f,cx+s*0.9f,cy-s*0.55f,checkPaint)
        }
        if(isPressed) { paint.style=Paint.Style.FILL;paint.color=Color.argb(45,255,255,255);canvas.drawCircle(width/2f,height/2f,r-d,paint) }
        if(!isSelected && (isDawnStamp || (!isLight && Color.luminance(startColor)<.06f && Color.luminance(endColor)<.06f) || (isLight && Color.luminance(startColor)>.82f && Color.luminance(endColor)>.82f))) {
            paint.style=Paint.Style.STROKE;paint.strokeWidth=d;paint.color=if(isLight) ReferenceUi.SEPARATOR else Color.argb(60,255,255,255);canvas.drawCircle(width/2f,height/2f,r-1.5f*d,paint)
        }
    }
}

private class DashedAddColorButton(context:android.content.Context):View(context) {
    private val strokePaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE;color=Color.rgb(99,99,102)
        val d=context.resources.displayMetrics.density
        strokeWidth=1.5f*d
        pathEffect=DashPathEffect(floatArrayOf(3f*d,3f*d),0f)
    }
    private val plusPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;color=Color.rgb(142,142,147)
        strokeWidth=1.7f*context.resources.displayMetrics.density
    }
    init { isClickable=true;isFocusable=true }
    override fun onDraw(canvas:Canvas) {
        val cx=width/2f;val cy=height/2f;val r=minOf(cx,cy)-strokePaint.strokeWidth
        if(r<=0f) return
        canvas.drawCircle(cx,cy,r,strokePaint)
        val arm=r*0.38f
        canvas.drawLine(cx-arm,cy,cx+arm,cy,plusPaint)
        canvas.drawLine(cx,cy-arm,cx,cy+arm,plusPaint)
    }
}
