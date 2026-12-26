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
        build();shells.settle(false);formReady=true
        if(state==null) intent.getStringExtra("show_row")?.let { tag -> window.decorView.postDelayed({ showRow(tag) },420L) } // once the page has slid in
    }
    /** From the page of features: the row stands in view, and what opens a sheet opens it. */
    private fun showRow(tag:String) {
        val row=window.decorView.findViewWithTag<View>(tag)
        if(isDestroyed || row==null) return
        row.requestRectangleOnScreen(android.graphics.Rect(0,-dp(120),row.width,row.height+dp(160)))
        if(tag in setOf("editor_quick_holidays","editor_row_study")) row.performClick()
        else if(row is EditText) { row.requestFocus();row.setSelection(row.length()) }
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
    private fun syncLabels() { syncingLabels=true;try { labels.forEach { it() } } finally { syncingLabels=false };shells.settle(formReady) }
    /** Rows that come and go with what is chosen, and "Tuỳ chọn thêm": they fold, nothing pops in (BUG-98). */
    private val shells=Shells();private var formReady=false
    private fun mutate(change:(Event)->Event) { draft=Countdown.fit(change(collect()));syncLabels();refreshPreview() }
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
            close={ if(hasUnsavedChanges()) askToSave { saveEvent() } else finish() },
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
    }

    private fun buildPreview(body:LinearLayout,wid:Int) {
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val sidePx=dp(previewSideDp.toInt())
        val radiusDp=ReferenceUi.R_CARD.toInt()
        val wrap=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
            setPadding(0,dp(4),0,dp(8))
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
            val wGroup=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(8) }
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

    private var previewed:Pair<Event,WidgetTheme>?=null
    private fun renderPreview() {
        previewRenderCount++
        val event=collect().let { it.copy(title=it.title.ifBlank { tr("Sự kiện mới") }) }
        val config=WidgetConfig(theme=effectivePreviewTheme(),glass=ReferenceUi.glassLevel,progressBar=ProgressStyle.NONE)
        val pixels=previewPixels(squareImage,previewSideDp,previewSideDp)
        val side=previewSideDp
        // Seconds tick and letters appear at once; every other choice melts in.
        val shape=event.copy(title="") to config.theme
        ArtworkQueue.preview(squareImage,soft=shape!=previewed,together={ previewed=shape }) {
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
        val info=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(12) }
        val titleRow=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(16),0,dp(16),0)
        }
        titleRow.addView(ImageView(this).apply {
            setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,R.drawable.ic_line_text,ReferenceUi.TEXT))
            scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },LinearLayout.LayoutParams(dp(20),dp(20)).apply { marginEnd=dp(8) })
        titleRow.addView(text(tr("Tên sự kiện"),16f).apply { typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL) })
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
        notesRow.addView(text(tr("Ghi chú"),16f).apply { typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL) })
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
            tag=chipTag;text=label;isAllCaps=false;textSize=14f
            setTextColor(if(highlight) ReferenceUi.ACCENT else ReferenceUi.TEXT)
            typeface=Typeface.create("sans-serif",if(highlight) Typeface.BOLD else Typeface.NORMAL)
            minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
            setPadding(dp(12),dp(8),dp(12),dp(8))
            background=GradientDrawable().apply {
                setColor(chipBg);cornerRadius=dp(ReferenceUi.R_TILE.toInt()).toFloat()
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
            setPadding(dp(16),dp(4),dp(16),dp(12))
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
                val card=ReferenceUi.lineGroup(content).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin=dp(16) }
                QuickPicks.byGroup(group).forEach { pick ->
                    ReferenceUi.lineRow(card,"${pick.icon} ${pick.label}",chevron=false) {
                        applyQuickPick(pick);close()
                    }.apply { tag="quick_pick_${pick.key}";subtitle=QuickPicks.subtitle(pick,today) }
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
        ReferenceUi.lineSection(body,tr("Khi nào"),topDp=24f)
        val whenGroup=ReferenceUi.lineGroup(body)
        val dateLabel=if(Lang.english) "Date" else "Ngày"
        lineRow(whenGroup,dateLabel,{
            if(draft.lunar) "${draft.date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy",Locale.ROOT))} · ${Lunar.shortLabel(draft.date)}"
            else if(draft.date==LocalDate.now().plusDays(1)) tr("Ngày mai") else Countdown.shortDateWithYear(draft.date)
        },R.drawable.ic_line_cal,chevron=true) {
            dateSheet()
        }.apply { tag="editor_row_date" }
        val endRow=lineRow(whenGroup,tr("Kết thúc"),{
            if(draft.lasts==0) tr("Cùng ngày") else "${Countdown.shortDate(draft.date.plusDays(draft.lasts.toLong()))} · ${tr("%s ngày",draft.lasts+1)}"
        },R.drawable.ic_line_flag) { endSheet() }.apply { tag="editor_row_end" }
        shells.wrap(endRow)
        fun showEnd() { shells.set(endRow,Countdown.fit(draft.copy(lasts=1)).lasts>0) } // nothing that comes back every day or hour lasts longer
        labels.add(::showEnd);showEnd()
        // Birthdays and the like (BL-29): with the year it began, the age is counted.
        val sinceRow=ReferenceUi.lineRow(whenGroup,"","",R.drawable.ic_line_star) { sinceSheet() }.apply { tag="editor_row_since" }
        shells.wrap(sinceRow)
        fun showSince() {
            sinceRow.titleView.text=tr(if(Countdown.isBirthday(collect())) "Năm sinh" else "Từ năm")
            val years=Countdown.yearsLine(collect(),Countdown.occurrence(draft).date)
            sinceRow.value=listOfNotNull(Countdown.sinceYear(draft)?.toString(),years).joinToString(" · ").ifEmpty { tr("Thêm năm") };shells.set(sinceRow,Countdown.countsYears(collect()))
        }
        labels.add(::showSince);showSince()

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
        timeRow.addView(timeToggle,LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(8) })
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

    private fun endSheet() {
        CalendarMonthPicker.showBottomSheet(this,tr("Ngày cuối"),draft.date.plusDays(draft.lasts.toLong()),from=draft.date) { date ->
            mutate { it.copy(lasts=java.time.temporal.ChronoUnit.DAYS.between(it.date,date).toInt().coerceAtLeast(0)) }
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
                val side=ReferenceUi.dp(context,ReferenceUi.CARD_PAD_H);background=null;setPadding(side,dp(12),side,dp(12))
                filters=arrayOf(android.text.InputFilter.LengthFilter(Event.MAX_LOCATION_LENGTH))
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

    private fun currentColorName():String =
        if(draft.colorStart==null && draft.colorEnd==null && draft.colorMid==null)
            tr(WidgetRenderer.palettes.getOrElse(draft.palette) { WidgetRenderer.palettes[0] }.name)
        else tr("Tùy chỉnh")

    private fun buildLookSection(body:LinearLayout) {
        ReferenceUi.lineSection(body,tr("Trông thế nào"),topDp=24f)
        val lookGroup=ReferenceUi.lineGroup(body).apply { tag="editor_look_group" }

        // 1. Màu: header row + featured horizontal swatch strip + dashed "+" custom colour button.
        lineRow(lookGroup,tr("Màu"),{ currentColorName() },R.drawable.ic_line_palette,chevron=false) { colorOptions() }.apply { tag="editor_row_color" }
        val colorStripRow=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(16),dp(4),dp(16),dp(12))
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
            strip.addView(swatch,LinearLayout.LayoutParams(dp(34),dp(34)).apply { if(pos>0) marginStart=dp(8) })
        }
        colorStripRow.addView(scroll,LinearLayout.LayoutParams(0,-2,1f))
        colorStripRow.addView(DashedAddColorButton(this).apply {
            tag="editor_color_custom";contentDescription=tr("Tùy chỉnh màu sắc")
            setOnClickListener { ReferenceUi.press(this);colorOptions() }
        },LinearLayout.LayoutParams(dp(34),dp(34)).apply { marginStart=dp(8) })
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
        val patternColorRow=lineRow(lookGroup,tr("Màu họa tiết"),{ draft.patternColor?.let(ColorPicker::hex) ?: tr("Tự động") },R.drawable.ic_line_palette) {
            val (from,to)=WidgetRenderer.colors(draft)
            ColorPicker.show(this,tr("Màu họa tiết"),draft.patternColor ?: draft.textColor,resetLabel=tr("Tự động"),onReset={ mutate { it.copy(patternColor=null) } },
                sample=WidgetRenderer.PATTERNS.getOrElse(draft.pattern) { "" },look={ ColorPicker.Look(from,to,it) }) { color -> mutate { it.copy(patternColor=color) } }
        }.apply { tag="editor_row_pattern_color" }
        // Only a pattern has a colour.
        shells.wrap(patternColorRow);labels.add { shells.set(patternColorRow,draft.pattern!=0) };shells.set(patternColorRow,draft.pattern!=0)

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
        ReferenceUi.lineSection(body,tr("Nhắc nhở"),topDp=24f)
        val remindGroup=ReferenceUi.lineGroup(body)
        notifySwitch=ReferenceUi.lineToggle(remindGroup,tr("Thông báo"),draft.notify,R.drawable.ic_line_bell) { enabled ->
            if(!syncingLabels) { mutate { it.copy(notify=enabled) };if(enabled) notificationPermission() }
        }.apply { tag="editor_toggle_notify" }
        labels.add { notifySwitch?.let { sw -> if(sw.isChecked!=draft.notify) sw.isChecked=draft.notify } }
        // Off, there is nothing to set (BUG-100). Calls chosen earlier while it was off are named, and one tap switches it on.
        val before=lineRow(remindGroup,tr("Nhắc trước"),{ if(draft.notify) Sheets.remindersName(draft) else tr("Đang tắt") },R.drawable.ic_line_clock) {
            if(!draft.notify) { mutate { it.copy(notify=true) };notificationPermission() }
            reminderPicker()
        }.apply { tag="editor_row_reminders" }
        shells.wrap(before);labels.add { shells.set(before,draft.notify || draft.reminders.any { it>0L }) }
        val liveToggle=ReferenceUi.lineToggle(remindGroup,tr("Đếm giờ ở ngày cuối"),draft.liveLastDay,R.drawable.ic_line_clock) { enabled ->
            if(!syncingLabels) { mutate { it.copy(liveLastDay=enabled) };if(enabled) notificationPermission() }
        }.apply { tag="editor_toggle_live" }
        labels.add { if(liveToggle.isChecked!=draft.liveLastDay) liveToggle.isChecked=draft.liveLastDay }
        val milestoneToggle=ReferenceUi.lineToggle(remindGroup,tr("Báo mốc tròn"),draft.milestones,R.drawable.ic_line_star,tr("100, 365, 1000 ngày… và mỗi năm")) { enabled ->
            if(!syncingLabels) { mutate { it.copy(milestones=enabled) };if(enabled) notificationPermission() }
        }.apply { tag="editor_toggle_milestones" }
        val milestoneRow=if(milestoneToggle.parent===remindGroup) milestoneToggle else milestoneToggle.parent as View
        val updateMilestones:()->Unit={
            if(milestoneToggle.isChecked!=draft.milestones) milestoneToggle.isChecked=draft.milestones
            val show=Countdown.occurrence(draft).past || draft.after==AfterPolicy.COUNT_UP || draft.after==AfterPolicy.FIRST_DAY
            shells.set(milestoneRow,show)
        }
        shells.wrap(milestoneRow)
        labels.add(updateMilestones);updateMilestones()
    }

    private fun artworkSummary():String =
        if(draft.photoEnabled && draft.photo.isNotBlank()) tr("Đã tùy chỉnh") else tr("Không")

    private fun buildMoreSection(body:LinearLayout) {
        val moreCard=ReferenceUi.lineGroup(body).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin=dp(16)
        }
        lateinit var moreToggleRow:LineRow
        lateinit var moreGroup:LinearLayout
        moreToggleRow=ReferenceUi.lineRow(
            moreCard,tr("Tuỳ chọn thêm"),"",R.drawable.ic_line_sliders
        ) {
            moreExpanded=!moreExpanded
            moreToggleRow.isSelected=moreExpanded
            moreToggleRow.setChevronRotation(if(moreExpanded) 90f else 0f,animate=true)
            shells.set(moreGroup,moreExpanded);shells.settle(true)
            if(draft.id!=0L) store.setEditorMoreExpanded(moreExpanded)
        }.apply {
            tag="editor_more_toggle"
            subtitle=tr("Ảnh, cách đếm, lời nhắn")
            isSelected=moreExpanded
            setChevronRotation(if(moreExpanded) 90f else 0f,animate=false)
        }
        val moreDivider=View(this).apply { setBackgroundColor(ReferenceUi.LINE_DIVIDER) };val moreFold=Fold(this,0f,0f)
        moreFold.body.addView(moreDivider,LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(54) })
        moreGroup=LinearLayout(this).apply {
            tag="editor_more_group";orientation=LinearLayout.VERTICAL
        }
        moreFold.body.addView(moreGroup,LinearLayout.LayoutParams(-1,-2));moreCard.addView(moreFold,LinearLayout.LayoutParams(-1,-2))
        shells.own(moreGroup,moreFold);shells.set(moreGroup,moreExpanded)
        // Measured while nobody waits for it, so the first tap only has to move it.
        moreCard.postDelayed({ if(!isDestroyed && !moreExpanded && moreCard.width>0) { moreGroup.visibility=View.VISIBLE;moreFold.ready(moreCard.width-moreCard.paddingLeft-moreCard.paddingRight);moreGroup.visibility=View.GONE } },700L)
        ReferenceUi.lineRow(moreGroup,tr("Gửi sang…"),"",R.drawable.ic_line_share,chevron=false) {
            ReferenceUi.hideKeyboard(this)
            NoteExport.share(this,collect())
        }.apply { tag="editor_send_notes" }

        lineRow(moreGroup,tr("Ảnh và khung"),{ artworkSummary() },R.drawable.ic_line_image) { artworkSheet() }.apply { tag="editor_row_artwork" }
        lineRow(moreGroup,tr("Nhiều mốc ngày"),{ if(draft.extraDates.isEmpty()) tr("Không") else tr("%s ngày bổ sung",draft.extraDates.size) },R.drawable.ic_line_layers) { extraDatesSheet() }.apply { tag="editor_row_extra_dates" }
        lineRow(moreGroup,tr("Cách đếm"),{ Sheets.countingName(draft) },R.drawable.ic_line_wstyle) { formattingPicker() }.apply { tag="editor_row_format" }
        lineSelectorRow(moreGroup,tr("Sau ngày đó"),{ draft.after.label },R.drawable.ic_line_flag) { anchor ->
            ReferenceUi.choiceMenu(this,anchor,AfterPolicy.entries.map { policy ->
                ReferenceUi.ChoiceMenuItem(title=policy.label,selected=draft.after==policy,tag="after_opt_${policy.name}") {
                    if(policy==AfterPolicy.DELETE) ReferenceUi.confirm(this,tr("Tự xóa sau hạn?"),tr("Sự kiện sẽ bị xóa sau khi tất cả các mốc đã qua. Hành động này không thể hoàn tác."),tr("Dùng tự xóa")) { mutate { it.copy(after=policy) } }
                    else mutate { it.copy(after=policy) }
                }
            })
        }.apply { tag="editor_row_after" }
        lineRow(moreGroup,tr("Lời nhắn ngày đến"),{ tr(draft.todayMessage) },R.drawable.ic_line_msg) {
            Sheets.message(this,draft.todayMessage) { value -> mutate { it.copy(todayMessage=value) } }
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
        lineRow(moreGroup,tr("Bỏ qua ngày"),{ if(draft.excludedDates.isEmpty() && draft.excludedWeekdays.isEmpty() && !draft.skipHolidays) "" else tr("Đã tùy chỉnh") },R.drawable.ic_line_sliders) { modifiersPicker() }.apply { tag="editor_row_modifiers" }
        lineRow(moreGroup,tr("Múi giờ"),{ draft.zoneId.ifBlank { tr("Theo thiết bị") }.replace('_',' ') },R.drawable.ic_line_globe) { timezonePicker() }.apply { tag="editor_row_timezone" }
        lineRow(moreGroup,tr("Bắt đầu đếm từ"),{ Countdown.shortDate(draft.startDate) },R.drawable.ic_line_start) {
            CalendarMonthPicker.showBottomSheet(this,tr("Bắt đầu đếm từ"),draft.startDate) { date -> mutate { it.copy(startDate=date) } }
        }.apply { tag="editor_row_start_date" }
        val studyRow=lineRow(moreGroup,tr("Kế hoạch ôn"),{
            if(StudyPlan.isStudyPlan(draft.checklist)) tr("%s mục",draft.checklist.size) else ""
        },R.drawable.ic_line_doc) { studyPlanSheet() }.apply { tag="editor_row_study" }
        val updateStudy:()->Unit={
            val future=Countdown.occurrence(draft).date.isAfter(LocalDate.now())
            shells.set(studyRow,future)
        }
        shells.wrap(studyRow)
        labels.add(updateStudy);updateStudy()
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

    private fun buildActionBar(body:LinearLayout) {
        val wrap=LinearLayout(this).apply { tag="editor_action_bar";orientation=LinearLayout.VERTICAL }
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val tileBg=if(isLight) Color.WHITE else ReferenceUi.LINE_GROUP_BG
        val strokeColor=if(isLight) ReferenceUi.SEPARATOR else DawnArt.CARD_STROKE
        fun tile(tileTag:String,label:String,iconRes:Int,onClick:()->Unit):LinearLayout = LinearLayout(this).apply {
            tag=tileTag;orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
            isClickable=true;isFocusable=true;contentDescription=label
            background=shape(tileBg,ReferenceUi.R_TILE.toInt()).apply { setStroke(1,strokeColor) }
            addView(ImageView(this@EventEditorActivity).apply {
                setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,iconRes,ReferenceUi.LINE_ICON))
                scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(dp(20),dp(20)))
            addView(text(label,12f,ReferenceUi.TEXT).apply {
                maxLines=1;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.CENTER
            },LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(4) })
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
            tag="editor_action_delete";text=tr("Xóa sự kiện");isAllCaps=false;textSize=16f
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
        fun swatch(color:Int)=ReferenceUi.shape(this,color,ReferenceUi.R_THUMB).apply { setStroke(dp(1),ReferenceUi.SEPARATOR) }
        fun blend(style:GradientStyle)=WidgetRenderer.gradientDrawable(first,last,style,dp(ReferenceUi.R_THUMB.toInt()).toFloat(),mid=draft.colorMid)
        // Ready-made sets first, then one colour at a time; each row shows what the event has now.
        val items=listOf(
            Triple(7,tr("Tất cả bảng màu"),blend(GradientStyle.entries[0])),
            Triple(6,tr("Phối màu"),ReferenceUi.harmonyPreview(this,first,ColorHarmony.Kind.entries[0])),
            Triple(4,tr("Kiểu chuyển màu"),blend(draft.gradientStyle)),
            Triple(0,tr("Màu đầu"),swatch(first)),
            Triple(5,tr("Màu giữa"),swatch(middle)),
            Triple(1,tr("Màu cuối"),swatch(last)),
            Triple(3,tr("Một màu đồng nhất"),swatch(first)),
            Triple(2,tr("Màu chữ"),swatch(draft.textColor))
        )
        val sample=Countdown.components(draft).take(1).joinToString { "${it.text} ${it.label}" }
        fun look(change:(Event,Int)->Event):(Int)->ColorPicker.Look = { color -> change(draft,color).let { e -> WidgetRenderer.colors(e).let { (from,to) -> ColorPicker.Look(from,to,e.textColor or (0xFF shl 24)) } } }
        ReferenceUi.choices(this,tr("Màu sắc"),items.map { it.second },preview={ items[it].third }) { index ->
            when(items[index].first) {
                0 -> ColorPicker.show(this,tr("Màu đầu"),WidgetRenderer.colors(draft).first,sample=sample,look=look { e,c -> e.copy(colorStart=c) }) { color -> mutate { it.copy(colorStart=color) } }
                1 -> ColorPicker.show(this,tr("Màu cuối"),WidgetRenderer.colors(draft).second,sample=sample,look=look { e,c -> e.copy(colorEnd=c) }) { color -> mutate { it.copy(colorEnd=color) } }
                2 -> ColorPicker.show(this,tr("Màu chữ"),draft.textColor,sample=sample,look=look { e,c -> e.copy(textColor=c) }) { color -> mutate { it.copy(textColor=color) } }
                3 -> mutate { val color=WidgetRenderer.colors(it).first;it.copy(colorStart=color,colorEnd=color) }
                4 -> {
                    val (start,end)=WidgetRenderer.colors(draft)
                    ReferenceUi.choices(this,tr("Kiểu chuyển màu"),GradientStyle.entries.map { it.label },draft.gradientStyle.ordinal,
                        preview={ i -> WidgetRenderer.gradientDrawable(start,end,GradientStyle.entries[i],dp(ReferenceUi.R_THUMB.toInt()).toFloat(),mid=draft.colorMid) }) { i ->
                        mutate { it.copy(gradientStyle=GradientStyle.entries[i]) }
                    }
                }
                5 -> {
                    val (start,end)=WidgetRenderer.colors(draft)
                    ColorPicker.show(this,tr("Màu giữa"),draft.colorMid ?: ColorHarmony.blend(start,end),tr("Tự động"),{ mutate { it.copy(colorMid=null) } },sample) { color ->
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
                            WidgetRenderer.gradientDrawable(p.start,p.end,draft.gradientStyle,dp(ReferenceUi.R_THUMB.toInt()).toFloat())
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
                val photoGroup=ReferenceUi.lineGroup(content)
                val photoDetails=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
                ReferenceUi.lineToggle(photoGroup,tr("Khung ảnh"),frameEnabled,R.drawable.ic_line_image) { enabled ->
                    frameEnabled=enabled;mutate { it.copy(photoEnabled=enabled) };photoDetails.visibility=if(enabled) View.VISIBLE else View.GONE
                }
                ReferenceUi.lineRow(photoDetails,tr("Ảnh"),if(draft.photo.isBlank()) tr("Chọn ảnh") else tr("Đổi ảnh"),R.drawable.ic_line_image) { pickPhoto() }
                ReferenceUi.lineRow(photoDetails,tr("Ảnh Bình minh"),"",R.drawable.ic_line_sun) { applyDawnArtwork();render() }
                ReferenceUi.lineRow(photoDetails,tr("Kiểu khung"),draft.photoFrame.label) {
                    ReferenceUi.choices(this,tr("Kiểu khung"),PhotoFrame.entries.map { it.label },draft.photoFrame.ordinal,
                        preview={ index -> ReferenceUi.photoFramePreview(this,PhotoFrame.entries[index]) }) { index ->
                        mutate { it.copy(photoFrame=PhotoFrame.entries[index]) };render()
                    }
                }
                ReferenceUi.lineToggle(photoDetails,tr("Dùng ảnh làm nền"),draft.photoAsBackground) { enabled -> mutate { it.copy(photoAsBackground=enabled) } }
                if(draft.photo.isNotBlank()) {
                    ReferenceUi.lineRow(photoDetails,tr("Bỏ ảnh đã chọn"),chevron=false,titleColor=ReferenceUi.RED) { mutate { it.copy(photo="") };render() }
                }
                photoGroup.addView(photoDetails);photoDetails.visibility=if(frameEnabled) View.VISIBLE else View.GONE
                ReferenceUi.animateLayout(content)
            }
            render()
        }
    }

    private fun extraDatesSheet() {
        ReferenceUi.sheet(this,tr("Nhiều mốc ngày")) { content,close ->
            val card=ReferenceUi.lineGroup(content)
            val extraRow=ReferenceUi.lineRow(card,tr("Các mốc ngày bổ sung"),if(draft.extraDates.isEmpty()) tr("Không") else tr("%s ngày bổ sung",draft.extraDates.size),R.drawable.ic_line_cal) {
                calendarPicker(tr("Các mốc ngày bổ sung"),draft.extraDates.toSet(),draft.date) { chosen ->
                    mutate { it.copy(extraDates=chosen.sorted().filter { date -> date!=it.date }.take(100)) }
                    close()
                }
            }
            extraRow.tag="editor_extra_dates_pick"
            ReferenceUi.lineRow(card,tr("Nhập sự kiện"),icon=R.drawable.ic_line_down) { close();importPicker() }.apply { tag="editor_import_events" }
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

    private fun reminderPicker()=Sheets.reminders(this,collect(),draft.reminders,draft.remindAt) { chosen,at -> mutate { it.copy(reminders=chosen,remindAt=at) } }

    private fun modifiersPicker()=Sheets.skipping(this,collect(),draft.excludedWeekdays,draft.excludedDates) { days,dates -> mutate { it.copy(excludedWeekdays=days,excludedDates=dates) } }

    private fun calendarPicker(title:String,current:Set<LocalDate>,initial:LocalDate=LocalDate.now(),onApply:(Set<LocalDate>)->Unit) {
        CalendarMonthPicker.show(this,title,current.minOrNull() ?: initial,current,multiple=true,onApply)
    }

    private fun timezonePicker() {
        ReferenceUi.sheet(this,tr("Múi giờ")) { content,close ->
            val search=field("",tr("Tìm thành phố hoặc múi giờ"));ReferenceUi.addField(content,search);content.space(12)
            val results=ReferenceUi.lineGroup(content);val zones=ZoneId.getAvailableZoneIds().filter { '/' in it }.sorted() // the rest are old short names such as ACT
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

    private fun importPicker() {
        ReferenceUi.choices(this,tr("Nhập sự kiện"),listOf(tr("Từ tệp hoặc ảnh QR"),tr("Từ lịch Android"))) { index ->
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
