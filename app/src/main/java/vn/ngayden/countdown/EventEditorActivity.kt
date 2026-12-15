package vn.ngayden.countdown

import android.Manifest
import android.animation.ValueAnimator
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
import android.view.MotionEvent
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

class EventEditorActivity:Screen() {
    override val bg get()=ReferenceUi.SURFACE
    private lateinit var store:EventStore
    private lateinit var initial:Event
    private lateinit var draft:Event
    private lateinit var titleInput:EditText
    private lateinit var notesInput:EditText
    private lateinit var pager:FrameLayout
    private lateinit var appPage:FrameLayout
    private lateinit var squarePage:FrameLayout
    private lateinit var widePage:FrameLayout
    private lateinit var squareImage:ImageView
    private lateinit var wideImage:ImageView
    private var appPreviewBind:((Event)->Unit)?=null
    private val previewPills=mutableListOf<Button>()
    private var previewSideDp=220f
    /** 0 = Trong app, 1 = Widget 2×2, 2 = Widget 4×2 */
    private var previewMode=0
    private var moreExpanded=false
    private var frameEnabled=false
    private var notifySwitch:Switch?=null
    private var previewAnimator:ValueAnimator?=null
    private var draggingPreview=false
    private var previewQueued=false
    internal var previewRenderCount=0; private set
    private val labels=mutableListOf<()->Unit>()
    private val handler=Handler(Looper.getMainLooper())
    private val ticker=object:Runnable {
        override fun run() {
            if(::draft.isInitialized && (draft.display==DisplayMode.LIVE || draft.units.any { it in setOf(CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS) })) refreshPreview()
            handler.postDelayed(this,1000)
        }
    }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state);store=EventStore(this)
        val eventId=intent.getLongExtra("event_id",0)
        val loaded=if(eventId!=0L) store.events().find { it.id==eventId } ?: store.newEvent() else store.newEvent()
        initial=state?.getString("initial")?.let { runCatching { EventCodec.decode(JSONObject(it)) }.getOrNull() } ?: loaded
        draft=state?.getString("draft")?.let { runCatching { EventCodec.decode(JSONObject(it)) }.getOrNull() } ?: loaded
        previewMode=state?.getInt("preview_mode",0)?.coerceIn(0,2) ?: 0
        moreExpanded=state?.getBoolean("more_expanded") ?: if(draft.id==0L) false else store.editorMoreExpanded()
        if(state==null && intent.getBooleanExtra("pick_import",false)) window.decorView.post { importFile() }
        frameEnabled=state?.getBoolean("frame_enabled") ?: (draft.photoEnabled && draft.photo.isNotBlank())
        onBack { if(collect()!=initial) saveEvent(fromBack=true) else { ReferenceUi.hideKeyboard(this);finish() } }
        build()
    }
    override fun onResume() { super.onResume();launchingChild=false;handler.removeCallbacks(ticker);handler.post(ticker) }
    override fun onPause() { handler.removeCallbacks(ticker);super.onPause() }
    override fun onDestroy() { previewAnimator?.cancel();super.onDestroy() }
    override fun onSaveInstanceState(out:Bundle) {
        out.putString("initial",EventCodec.encode(initial).toString())
        out.putString("draft",EventCodec.encode(collect()).toString())
        out.putInt("preview_mode",previewMode)
        out.putBoolean("more_expanded",moreExpanded)
        out.putBoolean("frame_enabled",frameEnabled)
        super.onSaveInstanceState(out)
    }

    private fun collect()=draft.copy(title=if(::titleInput.isInitialized) titleInput.text.toString() else draft.title,notes=if(::notesInput.isInitialized) notesInput.text.toString() else draft.notes)
    private fun mutate(change:(Event)->Event) { draft=change(collect());labels.forEach { it() };refreshPreview() }
    private fun lineRow(parent:LinearLayout,title:String,value:()->String={ "" },icon:Int=0,chevron:Boolean=true,titleColor:Int?=null,action:(()->Unit)?=null):LineRow {
        val row=ReferenceUi.lineRow(parent,title,value(),icon,chevron,titleColor,action)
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
            savePill=true
        )
        body.clipChildren=false;body.clipToPadding=false
        body.setPadding(dp(16),0,dp(16),dp(30))

        buildPreview(body,wid)
        buildNameBlock(body)
        buildWhenSection(body)
        buildLookSection(body)
        buildRemindersSection(body)
        buildMoreSection(body)
        if(draft.id!=0L) buildActionBar(body)

        labels.forEach { it() };refreshPreview()
        ReferenceUi.animateLayout(body)
    }

    private fun buildNameBlock(body:LinearLayout) {
        val info=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(14) }
        val titleRow=FrameLayout(this)
        titleInput=field(draft.title,tr("Tên sự kiện"),true).apply {
            background=null;textSize=20f;typeface=Typeface.create("sans-serif",Typeface.BOLD)
            setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED)
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setHorizontallyScrolling(false);minLines=1;maxLines=4;minimumHeight=dp(50);gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(16),dp(12),dp(48),dp(12))
            filters=arrayOf(android.text.InputFilter.LengthFilter(Event.MAX_TITLE_LENGTH))
        }
        titleRow.addView(titleInput,FrameLayout.LayoutParams(-1,-2))
        val clearBtn=FrameLayout(this).apply {
            tag="editor_clear_title";contentDescription=tr("Xóa tên sự kiện");isClickable=true;isFocusable=true
            addView(ImageView(this@EventEditorActivity).apply {
                setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,R.drawable.ic_line_x,ReferenceUi.MUTED))
                scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },FrameLayout.LayoutParams(dp(18),dp(18),Gravity.CENTER))
            setOnClickListener { titleInput.text.clear();titleInput.requestFocus() }
        }
        titleRow.addView(clearBtn,FrameLayout.LayoutParams(dp(36),dp(36),Gravity.END or Gravity.TOP).apply { marginEnd=dp(8);topMargin=dp(7) })
        info.addView(titleRow)
        info.addView(View(this).apply { setBackgroundColor(ReferenceUi.LINE_DIVIDER) },LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(16);marginEnd=dp(16) })
        notesInput=field(draft.notes,tr("Ghi chú"),true).apply {
            background=null;minLines=1;maxLines=4;textSize=15f
            setTextColor(ReferenceUi.TEXT);setHintTextColor(ReferenceUi.MUTED)
            setPadding(dp(16),dp(10),dp(16),dp(12))
        }
        info.addView(notesInput)
        val watcher=object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { refreshPreview() }
            override fun afterTextChanged(s:Editable?) {}
        }
        titleInput.addTextChangedListener(watcher);notesInput.addTextChangedListener(watcher)
    }

    private fun buildWhenSection(body:LinearLayout) {
        ReferenceUi.lineSection(body,tr("Khi nào"),topDp=14f)
        val whenGroup=ReferenceUi.lineGroup(body)
        val dateLabel=if(Lang.english) "Date" else "Ngày"
        lineRow(whenGroup,dateLabel,{ Countdown.shortDateWithYear(draft.date) },R.drawable.ic_line_cal,chevron=false) {
            ReferenceUi.date(this,tr("Ngày sự kiện"),draft.date) { date -> mutate { it.copy(date=date) } }
        }.apply { valuePill=true;tag="editor_row_date" }

        val timeToggle=ReferenceUi.lineToggle(whenGroup,tr("Giờ cụ thể"),draft.time!=null,R.drawable.ic_line_clock) { enabled ->
            mutate { it.copy(time=if(enabled) it.time ?: LocalTime.of(9,0) else null,repeat=if(!enabled && it.repeat==RepeatUnit.HOURS) RepeatUnit.NONE else it.repeat) }
        }.apply { tag="editor_toggle_time" }
        labels.add { if(timeToggle.isChecked!=(draft.time!=null)) timeToggle.isChecked=draft.time!=null }

        val timeRow=lineRow(whenGroup,tr("Thời gian"),{ draft.time?.format(DateTimeFormatter.ofPattern("HH:mm")) ?: "09:00" },R.drawable.ic_line_clock,chevron=false) {
            ReferenceUi.time(this,tr("Giờ sự kiện"),draft.time ?: LocalTime.of(9,0)) { time -> mutate { it.copy(time=time) } }
        }.apply { valuePill=true;tag="editor_row_time" }
        val updateTime: ()->Unit = {
            val state=if(draft.time==null) View.GONE else View.VISIBLE
            timeRow.visibility=state
            (timeRow.parent as? LinearLayout)?.let { p -> p.getChildAt(p.indexOfChild(timeRow)-1)?.visibility=state }
        }
        labels.add(updateTime);updateTime()

        lineRow(whenGroup,tr("Lặp lại"),{ Countdown.repeatLabel(draft) },R.drawable.ic_line_repeat) { repeatPicker() }.apply { tag="editor_row_repeat" }
    }

    private fun buildLookSection(body:LinearLayout) {
        ReferenceUi.lineSection(body,tr("Trông thế nào"),topDp=14f)
        val lookGroup=ReferenceUi.lineGroup(body)

        // Colour header + inline swatch dots + dashed "+" custom colour button.
        ReferenceUi.lineRow(lookGroup,tr("Màu"),"",R.drawable.ic_line_palette,chevron=false) { colorOptions() }.apply { tag="editor_row_color" }
        val colorStripRow=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(54),0,dp(16),dp(14))
        }
        val strip=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        val scroll=HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled=false
            addView(strip,FrameLayout.LayoutParams(-2,-2))
        }
        var selectedSwatch:View?=null
        val selectedPalette=if(draft.colorStart==null && draft.colorEnd==null && draft.colorMid==null) draft.palette else -1
        val visiblePalettes=WidgetRenderer.palettes.indices.filter { it !in WidgetRenderer.HIDDEN_PALETTES || it==selectedPalette }
        visiblePalettes.forEachIndexed { pos,index ->
            val palette=WidgetRenderer.palettes[index]
            val swatch=ColorSwatch(this,palette.start,palette.end,isDawnStamp=index==WidgetRenderer.DAWN_PALETTE_INDEX).apply {
                text=tr(palette.name);contentDescription=tr(palette.name)
                setOnClickListener { mutate { it.copy(palette=index,colorStart=null,colorEnd=null,colorMid=null) } }
            }
            labels.add { swatch.gradientStyle=draft.gradientStyle;swatch.isSelected=draft.palette==index && draft.colorStart==null && draft.colorEnd==null && draft.colorMid==null;swatch.invalidate() }
            if(index==selectedPalette) selectedSwatch=swatch
            strip.addView(swatch,LinearLayout.LayoutParams(dp(32),dp(32)).apply { if(pos>0) marginStart=dp(9) })
        }
        colorStripRow.addView(scroll,LinearLayout.LayoutParams(0,-2,1f))
        colorStripRow.addView(DashedAddColorButton(this).apply {
            tag="editor_color_custom";contentDescription=tr("Tùy chỉnh màu sắc")
            setOnClickListener { ReferenceUi.press(this);colorOptions() }
        },LinearLayout.LayoutParams(dp(30),dp(30)).apply { marginStart=dp(10) })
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

        // Icon header + existing horizontal icon strip.
        val icons=listOf(
            "","🎮","🎂","✈️","❤️","🎓","🎉","🏠","🏖️","💰","⭐","📅","🎁","💍","⚽","🎵","🚗","🐾","🏆","☀️",
            "🎄","❄️","🧧","🏮","🎃","🕯️",
            "📚","💼","📝","🧪",
            "💪","🏃","🧘","💊",
            "🏔️","🗺️","🚆","⛺",
            "👶","💒","🐶","🐱",
            "🌸","🌙","☕","🎬"
        )
        ReferenceUi.lineRow(lookGroup,tr("Biểu tượng"),"",R.drawable.ic_line_star,chevron=false) {
            ReferenceUi.choices(this,tr("Biểu tượng"),icons.map { it.ifBlank { tr("Không có") } }+tr("Tải ảnh lên…"),icons.indexOf(draft.icon)) { index ->
                if(index==icons.size) pickIcon() else mutate { val icon=icons[index];it.copy(icon=icon,pattern=if(it.pattern==0) WidgetRenderer.themeFor(icon) ?: 0 else it.pattern) }
            }
        }.apply { tag="editor_row_icon" }
        val chips=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        icons.forEach { icon ->
            val chip=Button(this).apply {
                text=icon.ifBlank { "—" };textSize=if(icon.isBlank()) 16f else 18f;isAllCaps=false
                minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;setPadding(0,0,0,0)
                contentDescription=if(icon.isBlank()) tr("Không có biểu tượng") else tr("Chọn biểu tượng %s",icon)
                setOnClickListener { mutate { it.copy(icon=icon,pattern=if(it.pattern==0) WidgetRenderer.themeFor(icon) ?: 0 else it.pattern) } }
            }
            val isLight=ReferenceUi.theme==AppTheme.LIGHT
            val chipBg=if(isLight) ReferenceUi.CONTROL else Color.rgb(28,28,30)
            val activeStroke=if(isLight) ReferenceUi.TEXT else ReferenceUi.SHEET_PAPER
            labels.add {
                val active=draft.icon==icon
                chip.setTextColor(if(active) ReferenceUi.TEXT else ReferenceUi.LINE_ICON)
                chip.background=GradientDrawable().apply {
                    setColor(chipBg);cornerRadius=dp(10).toFloat()
                    if(active) setStroke(dp(2),activeStroke)
                }
            }
            chips.addView(chip,LinearLayout.LayoutParams(dp(34),dp(34)).apply { marginEnd=dp(8) })
        }
        val custom=ImageView(this).apply { scaleType=ImageView.ScaleType.CENTER_CROP;clipToOutline=true;contentDescription=tr("Biểu tượng ảnh đã tải lên");setOnClickListener { pickIcon() } }
        var loadedIconImage=""
        labels.add {
            val isLight=ReferenceUi.theme==AppTheme.LIGHT
            val name=draft.iconImage
            custom.visibility=if(name.isBlank()) View.GONE else View.VISIBLE
            if(name!=loadedIconImage) {
                loadedIconImage=name
                if(name.isBlank()) custom.setImageBitmap(null)
                else custom.post {
                    if(!isDestroyed && !isFinishing && draft.iconImage==name) custom.setImageBitmap(PhotoStorage.bitmap(this,name))
                }
            }
            custom.background=GradientDrawable().apply { setColor(if(isLight) ReferenceUi.CONTROL else Color.rgb(28,28,30));cornerRadius=dp(10).toFloat();setStroke(dp(2),if(isLight) ReferenceUi.TEXT else ReferenceUi.SHEET_PAPER) }
        }
        chips.addView(custom,LinearLayout.LayoutParams(dp(34),dp(34)).apply { marginEnd=dp(8) })
        chips.addView(Button(this).apply {
            text="＋";textSize=18f;setTextColor(accent);isAllCaps=false;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;setPadding(0,0,0,0)
            background=shape(if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.CONTROL else Color.rgb(28,28,30),10);contentDescription=tr("Tải ảnh lên làm biểu tượng");setOnClickListener { pickIcon() }
        },LinearLayout.LayoutParams(dp(34),dp(34)))
        lookGroup.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled=false;setPadding(dp(54),0,dp(16),dp(14));clipToPadding=false
            addView(chips)
        },LinearLayout.LayoutParams(-1,-2).apply { topMargin=-dp(4) })
    }

    private fun buildRemindersSection(body:LinearLayout) {
        ReferenceUi.lineSection(body,tr("Nhắc nhở"),topDp=14f)
        val remindGroup=ReferenceUi.lineGroup(body)
        notifySwitch=ReferenceUi.lineToggle(remindGroup,tr("Thông báo"),draft.notify,R.drawable.ic_line_bell) { enabled ->
            mutate { it.copy(notify=enabled) };if(enabled) notificationPermission()
        }.apply { tag="editor_toggle_notify" }
        lineRow(remindGroup,tr("Nhắc trước"),{ if(draft.reminders.isEmpty()) tr("Không") else tr("%s mốc",draft.reminders.size) },R.drawable.ic_line_clock) {
            reminderPicker()
        }.apply { tag="editor_row_reminders" }
    }

    private fun artworkSummary():String =
        if((draft.photoEnabled && draft.photo.isNotBlank()) || draft.pattern!=0) tr("Đã tùy chỉnh") else tr("Không")

    private fun buildMoreSection(body:LinearLayout) {
        val toggleLabel=text(if(moreExpanded) tr("Thu gọn ⌃") else tr("Mở ⌄"),13f,ReferenceUi.LINE_ICON).apply {
            tag="editor_more_toggle_label";setPadding(dp(8),dp(4),dp(4),dp(4))
        }
        val header=ReferenceUi.lineSection(body,tr("Tuỳ chọn thêm"),topDp=14f,trailing=toggleLabel).apply {
            tag="editor_more_toggle";isClickable=true;isFocusable=true
        }
        val moreGroup=ReferenceUi.lineGroup(body).apply {
            tag="editor_more_group";visibility=if(moreExpanded) View.VISIBLE else View.GONE
        }
        header.setOnClickListener {
            ReferenceUi.press(header)
            moreExpanded=!moreExpanded
            moreGroup.visibility=if(moreExpanded) View.VISIBLE else View.GONE
            toggleLabel.text=if(moreExpanded) tr("Thu gọn ⌃") else tr("Mở ⌄")
            if(draft.id!=0L) store.setEditorMoreExpanded(moreExpanded)
        }

        lineRow(moreGroup,tr("Ảnh, khung, hoạ tiết"),{ artworkSummary() },R.drawable.ic_line_image) { artworkSheet() }.apply { tag="editor_row_artwork" }
        lineRow(moreGroup,tr("Nhiều mốc ngày"),{ if(draft.extraDates.isEmpty()) tr("Không") else tr("%s ngày bổ sung",draft.extraDates.size) },R.drawable.ic_line_layers) { extraDatesSheet() }.apply { tag="editor_row_extra_dates" }
        lineRow(moreGroup,tr("Định dạng"),{ if(draft.display==DisplayMode.CUSTOM) tr("Tùy chỉnh") else draft.display.label },R.drawable.ic_line_wstyle) { formattingPicker() }.apply { tag="editor_row_format" }
        lineRow(moreGroup,tr("Sau khi đến hạn"),{ draft.after.label },R.drawable.ic_line_flag) {
            ReferenceUi.choices(this,tr("Sau khi đến hạn"),AfterPolicy.entries.map { it.label },draft.after.ordinal) { index ->
                val after=AfterPolicy.entries[index]
                if(after==AfterPolicy.DELETE) ReferenceUi.confirm(this,tr("Tự xóa sau hạn?"),tr("Sự kiện sẽ bị xóa sau khi tất cả các mốc đã qua. Hành động này không thể hoàn tác."),tr("Dùng tự xóa")) { mutate { it.copy(after=after) } }
                else mutate { it.copy(after=after) }
            }
        }.apply { tag="editor_row_after" }
        lineRow(moreGroup,tr("Lời nhắn ngày đến hạn"),{ tr(draft.todayMessage) },R.drawable.ic_line_msg) {
            ReferenceUi.input(this,tr("Lời nhắn ngày đến hạn"),draft.todayMessage,tr("Hôm nay")) { value -> mutate { it.copy(todayMessage=value.take(40)) } }
        }.apply { tag="editor_row_today_msg" }
        lineRow(moreGroup,tr("Bỏ qua ngày khi đếm"),{ if(draft.excludedDates.isEmpty() && draft.excludedWeekdays.isEmpty()) "" else tr("Đã tùy chỉnh") },R.drawable.ic_line_sliders) { modifiersPicker() }.apply { tag="editor_row_modifiers" }
        lineRow(moreGroup,tr("Múi giờ"),{ draft.zoneId.ifBlank { tr("Theo thiết bị") }.replace('_',' ') },R.drawable.ic_line_globe) { timezonePicker() }.apply { tag="editor_row_timezone" }
        lineRow(moreGroup,tr("Bắt đầu đếm từ"),{ Countdown.shortDate(draft.startDate) },R.drawable.ic_line_start) {
            ReferenceUi.date(this,tr("Bắt đầu đếm từ"),draft.startDate) { date -> mutate { it.copy(startDate=date) } }
        }.apply { tag="editor_row_start_date" }
    }

    private fun buildActionBar(body:LinearLayout) {
        val bar=LinearLayout(this).apply { tag="editor_action_bar";orientation=LinearLayout.HORIZONTAL }
        fun tile(tileTag:String,label:String,iconRes:Int,destructive:Boolean=false,onClick:()->Unit):LinearLayout {
            val fg=if(destructive) ReferenceUi.RED else ReferenceUi.TEXT
            val iconTint=if(destructive) ReferenceUi.RED else ReferenceUi.LINE_ICON
            val tileBg=if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.ELEVATED else ReferenceUi.LINE_GROUP_BG
            return LinearLayout(this).apply {
                tag=tileTag;orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
                isClickable=true;isFocusable=true;contentDescription=label
                background=shape(tileBg,14).apply {
                    if(ReferenceUi.theme==AppTheme.DAWN) setStroke(1,DawnArt.CARD_STROKE)
                }
                addView(ImageView(this@EventEditorActivity).apply {
                    setImageDrawable(ReferenceUi.tintedLineDrawable(this@EventEditorActivity,iconRes,iconTint))
                    scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },LinearLayout.LayoutParams(dp(22),dp(22)))
                addView(text(label,12.5f,fg).apply {
                    maxLines=1;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.CENTER
                },LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(5) })
                setOnClickListener { ReferenceUi.press(this);onClick() }
            }
        }
        val archived=store.isArchived(draft)
        val tiles=listOf(
            tile("editor_action_share",tr("Chia sẻ"),R.drawable.ic_line_share) { share() },
            tile("editor_action_duplicate",tr("Nhân bản"),R.drawable.ic_line_copy) {
                val current=collect()
                if(current.title.isBlank()) { titleInput.error=tr("Bạn hãy đặt tên sự kiện");return@tile }
                runCatching {
                    val saved=store.save(current.copy(id=0,title=current.title+tr(" (bản sao)")))
                    WidgetEngine.refreshAll(this,"Nhân bản sự kiện");ReminderScheduler.reschedule(this)
                    startActivity(Intent(this,EventEditorActivity::class.java).putExtra("event_id",saved.id));finish()
                }.onFailure { errorDialog(it) }
            },
            tile("editor_action_archive",if(archived) tr("Khôi phục") else tr("Lưu trữ"),R.drawable.ic_line_archive) {
                runCatching { store.archive(collect(),!archived);WidgetEngine.refreshAll(this,"Lưu trữ");ReminderScheduler.reschedule(this);finish() }.onFailure { errorDialog(it) }
            },
            tile("editor_action_delete",tr("Xóa"),R.drawable.ic_line_trash,destructive=true) {
                ReferenceUi.confirm(this,tr("Xóa sự kiện?"),tr("Sự kiện này sẽ bị xóa khỏi danh sách và các widget.")) {
                    store.delete(draft.id);WidgetEngine.refreshAll(this,"Xóa sự kiện");ReminderScheduler.reschedule(this);finish()
                }
            }
        )
        tiles.forEachIndexed { idx,t ->
            bar.addView(t,LinearLayout.LayoutParams(0,dp(64),1f).apply { if(idx>0) marginStart=dp(8) })
        }
        body.addView(bar,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(16) })
    }

    private fun buildPreview(body:LinearLayout,wid:Int) {
        val homeStyle=store.homeStyle()
        val isDawn=homeStyle==HomeStyle.DAWN
        val screenDp=resources.displayMetrics.widthPixels/resources.displayMetrics.density
        previewSideDp=(screenDp*.58f).coerceIn(160f,260f)
        val sidePx=dp(previewSideDp.toInt())
        val wideHeightPx=dp((previewSideDp*.72f).toInt().coerceIn(140,180))
        var downX=0f;var downY=0f;var moved=false
        pager=object:FrameLayout(this) {
            override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
                super.onMeasure(widthMeasureSpec,heightMeasureSpec)
                val active=when(previewMode) { 1 -> squarePage;2 -> widePage;else -> appPage }
                val targetH=(active.measuredHeight+paddingTop+paddingBottom).coerceAtLeast(1)
                setMeasuredDimension(measuredWidth,targetH)
            }
            override fun performClick():Boolean {
                super.performClick()
                selectPreview((previewMode+1)%3,true)
                return true
            }
            override fun onTouchEvent(event:MotionEvent):Boolean {
                when(event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { previewAnimator?.cancel();downX=event.x;downY=event.y;moved=false;draggingPreview=true;return true }
                    MotionEvent.ACTION_MOVE -> {
                        val dx=event.x-downX
                        if(abs(dx)>dp(8) && abs(dx)>abs(event.y-downY)) { moved=true;parent?.requestDisallowInterceptTouchEvent(true) }
                        if(moved) positionPreview((previewMode.toFloat()-dx/width.coerceAtLeast(1)).coerceIn(0f,2f))
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        draggingPreview=false;parent?.requestDisallowInterceptTouchEvent(false);val dx=event.x-downX
                        if(!moved && abs(dx)<dp(8)) performClick()
                        else {
                            val next=when {
                                dx< -dp(32) -> (previewMode+1).coerceAtMost(2)
                                dx>dp(32) -> (previewMode-1).coerceAtLeast(0)
                                else -> previewMode
                            }
                            selectPreview(next,true)
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> { draggingPreview=false;parent?.requestDisallowInterceptTouchEvent(false);selectPreview(previewMode,true);return true }
                    else -> return true
                }
            }
        }.apply {
            tag="editor_preview_pager";clipChildren=false;clipToPadding=false;isClickable=true
            setPadding(0,dp(6),0,0)
        }

        fun previewCard(image:ImageView,cardTag:String?=null,radiusDp:Int=22,bgColor:Int=Color.rgb(28,28,30)):FrameLayout = FrameLayout(this).apply {
            if(cardTag!=null) tag=cardTag
            background=shape(bgColor,radiusDp)
            outlineProvider=object:android.view.ViewOutlineProvider() {
                override fun getOutline(view:View,outline:Outline) { outline.setRoundRect(0,0,view.width,view.height,dp(radiusDp).toFloat()) }
            }
            clipToOutline=true;elevation=dp(if(isDawn) 14 else 12).toFloat()
            if(Build.VERSION.SDK_INT>=28) { outlineSpotShadowColor=Color.BLACK;outlineAmbientShadowColor=Color.BLACK }
            addView(image,FrameLayout.LayoutParams(-1,-1))
        }

        // Page 0: In-app preview matching the active HomeStyle.
        appPage=FrameLayout(this).apply { clipChildren=false;clipToPadding=false }
        when(homeStyle) {
            HomeStyle.DAWN -> {
                val card=DawnSkyHeroCard(this,draft,compact=true).apply { tag="editor_dawn_card" }
                appPreviewBind={ card.bind(it) }
                appPage.addView(card,FrameLayout.LayoutParams(-1,-2).apply { marginStart=dp(6);marginEnd=dp(6) })
            }
            HomeStyle.MAGAZINE -> {
                val card=MagazineHeroCard(this,draft,compact=true).apply { tag="editor_magazine_card" }
                appPreviewBind={ card.bind(it) }
                appPage.addView(card,FrameLayout.LayoutParams(-1,-2).apply { marginStart=dp(6);marginEnd=dp(6) })
            }
            HomeStyle.DOTS -> {
                val card=DotsHeroCard(this,draft,compact=true).apply { tag="editor_dots_card" }
                appPreviewBind={ card.bind(it) }
                appPage.addView(card,FrameLayout.LayoutParams(-1,-2).apply { marginStart=dp(6);marginEnd=dp(6) })
            }
            else -> {
                val card=CalendarSheetCard(this,draft,compact=true).apply { tag="editor_calendar_card" }
                appPreviewBind={ card.bind(it) }
                appPage.addView(card,FrameLayout.LayoutParams(-1,-2).apply { marginStart=dp(6);marginEnd=dp(6) })
            }
        }

        // Page 1: Widget 2×2 square preview (keeps tag="editor_preview_card" for existing widget preview tests).
        squarePage=FrameLayout(this).apply { clipChildren=false;clipToPadding=false;setPadding(0,dp(10),0,dp(10)) }
        squareImage=ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_XY }
        squarePage.addView(previewCard(squareImage,"editor_preview_card"),FrameLayout.LayoutParams(sidePx,sidePx,Gravity.CENTER))

        // Page 2: Widget 4×2 wide preview.
        widePage=FrameLayout(this).apply { clipChildren=false;clipToPadding=false;setPadding(0,dp(10),0,dp(10)) }
        wideImage=ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_XY }
        widePage.addView(previewCard(wideImage,"editor_wide_card"),FrameLayout.LayoutParams(-1,wideHeightPx,Gravity.CENTER).apply { marginStart=dp(6);marginEnd=dp(6) })

        pager.addView(appPage,FrameLayout.LayoutParams(-1,-2))
        pager.addView(squarePage,FrameLayout.LayoutParams(-1,-2))
        pager.addView(widePage,FrameLayout.LayoutParams(-1,-2))
        body.addView(pager,LinearLayout.LayoutParams(-1,-2))

        // 3 mode pills: Trong app / Widget 2×2 / Widget 4×2.
        previewPills.clear()
        val pillRow=LinearLayout(this).apply {
            tag="editor_preview_pills";orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER
            setPadding(0,dp(10),0,0)
        }
        listOf(
            Triple("preview_pill_app",tr("Trong app"),0),
            Triple("preview_pill_2x2",tr("Widget 2×2"),1),
            Triple("preview_pill_4x2",tr("Widget 4×2"),2)
        ).forEachIndexed { idx,(pillTag,label,mode) ->
            val btn=Button(this).apply {
                tag=pillTag;text=label;isAllCaps=false;textSize=12.5f
                minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
                setPadding(dp(12),dp(6),dp(12),dp(6))
                setOnClickListener { ReferenceUi.press(this);selectPreview(mode,true) }
            }
            previewPills.add(btn)
            pillRow.addView(btn,LinearLayout.LayoutParams(-2,-2).apply { if(idx>0) marginStart=dp(6) })
        }
        body.addView(pillRow,LinearLayout.LayoutParams(-1,-2))

        // When launched from a widget, show "Cài đặt widget này" right below the preview pills.
        if(wid!=AppWidgetManager.INVALID_APPWIDGET_ID) {
            val wGroup=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(12) }
            ReferenceUi.lineRow(wGroup,tr("Cài đặt widget này"),"",R.drawable.ic_line_widgets) {
                ReferenceUi.hideKeyboard(this@EventEditorActivity)
                startActivity(Intent(this@EventEditorActivity,WidgetConfigureActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,wid))
            }.apply { tag="widget_settings" }
        }

        pager.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ ->
            if(!draggingPreview && previewAnimator?.isRunning!=true) positionPreview(previewMode.toFloat())
        }
        selectPreview(previewMode,false)
    }

    private fun positionPreview(progress:Float) {
        val width=pager.width.toFloat()
        val pages=listOf(appPage,squarePage,widePage)
        pages.forEachIndexed { i,page ->
            val delta=i-progress
            page.translationX=delta*width
            val alpha=(1f-abs(delta)).coerceIn(0f,1f)
            page.alpha=alpha
            page.visibility=if(alpha>0.01f) View.VISIBLE else View.INVISIBLE
        }
    }

    private fun selectPreview(mode:Int,animate:Boolean) {
        val targetMode=mode.coerceIn(0,2)
        previewMode=targetMode
        previewAnimator?.cancel()
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val pillActiveBg=if(isLight) ReferenceUi.CONTROL else Color.rgb(44,44,46)
        val pillStroke=if(isLight) ReferenceUi.SEPARATOR else Color.rgb(44,44,46)
        previewPills.forEachIndexed { idx,btn ->
            val active=idx==targetMode
            btn.isSelected=active
            btn.setTextColor(if(active) ReferenceUi.TEXT else ReferenceUi.LINE_MUTED)
            btn.typeface=Typeface.create("sans-serif",if(active) Typeface.BOLD else Typeface.NORMAL)
            btn.background=if(active) shape(pillActiveBg,14) else GradientDrawable().apply {
                setColor(Color.TRANSPARENT);cornerRadius=dp(14).toFloat();setStroke(dp(1),pillStroke)
            }
        }
        pager.contentDescription=when(targetMode) {
            1 -> tr("Xem trước vuông, trang 1 trên 2")
            2 -> tr("Xem trước ngang, trang 2 trên 2")
            else -> tr("Trong app")
        }
        pager.requestLayout()
        val target=targetMode.toFloat()
        val start=if(pager.width>0) (-appPage.translationX/pager.width).coerceIn(0f,2f) else target
        if(animate && ValueAnimator.areAnimatorsEnabled() && pager.width>0) {
            previewAnimator=ValueAnimator.ofFloat(start,target).apply {
                duration=280;interpolator=ReferenceUi.EASE_OUT
                addUpdateListener { positionPreview(it.animatedValue as Float) }
                start()
            }
        } else positionPreview(target)
    }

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
        }
    }

    private fun renderPreview() {
        previewRenderCount++
        val event=collect().let { it.copy(title=it.title.ifBlank { tr("Sự kiện mới") }) }
        val isDawn=store.homeStyle()==HomeStyle.DAWN || ReferenceUi.theme==AppTheme.DAWN
        appPreviewBind?.invoke(event)
        val sqConfig=if(isDawn) WidgetConfig(theme=WidgetTheme.DAWN) else WidgetConfig(theme=WidgetTheme.EVENT)
        squareImage.setImageBitmap(WidgetRenderer.render(listOf(event),previewSideDp,previewSideDp,config=sqConfig,context=this,liveSeconds=true,maxPixels=previewPixels(squareImage,previewSideDp,previewSideDp)))
        val width=if(::pager.isInitialized && pager.width>0) (pager.width/resources.displayMetrics.density-12f).coerceAtLeast(200f) else 345f
        val wideHeightDp=(previewSideDp*.72f).coerceIn(140f,180f)
        val wideConfig=if(isDawn) WidgetConfig(theme=WidgetTheme.DAWN) else WidgetConfig(theme=WidgetTheme.EVENT)
        wideImage.setImageBitmap(WidgetRenderer.render(listOf(event),width,wideHeightDp,config=wideConfig,context=this,liveSeconds=true,maxPixels=previewPixels(wideImage,width,wideHeightDp)))
        squareImage.contentDescription=Countdown.describe(event);wideImage.contentDescription=squareImage.contentDescription
    }

    private fun colorOptions() {
        val items=listOf(
            tr("Màu đầu · RGB / HEX"),
            tr("Màu cuối · RGB / HEX"),
            tr("Màu chữ"),
            tr("Một màu đồng nhất"),
            tr("Kiểu gradient"),
            tr("Màu giữa"),
            tr("Phối màu")
        )
        ReferenceUi.choices(this,tr("Màu sắc"),items) { index ->
            when(index) {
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
                else -> {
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
            }
        }
    }

    private fun artworkSheet() {
        ReferenceUi.sheet(this,tr("Ảnh, khung, hoạ tiết")) { content,_ ->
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

                content.space(20)
                val patterns=sheetGroup(content)
                val patternRow=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(ReferenceUi.CARD_PAD_H.toInt()),dp(10),dp(12),dp(10)) }
                patternRow.addView(LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;addView(BadgeView(this@EventEditorActivity,"✣"),LinearLayout.LayoutParams(dp(29),dp(29)).apply { marginEnd=dp(13) });addView(text(tr("Họa tiết"),ReferenceUi.TEXT_ROW)) },LinearLayout.LayoutParams(-2,-2).apply { marginEnd=dp(10) })
                val strip=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
                val tiles=mutableListOf<PatternTile>()
                WidgetRenderer.PATTERNS.forEachIndexed { index,name ->
                    val tile=PatternTile(this,index).apply {
                        text=name;contentDescription=name;isSelected=draft.pattern==index
                        setOnClickListener { mutate { it.copy(pattern=index) };tiles.forEachIndexed { i,t -> t.isSelected=i==index;t.invalidate() } }
                    }
                    tiles.add(tile)
                    strip.addView(tile,LinearLayout.LayoutParams(dp(34),dp(34)).apply { marginEnd=dp(8) })
                }
                patternRow.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled=false;addView(strip) },LinearLayout.LayoutParams(0,dp(34),1f))
                patterns.addView(patternRow)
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

    private fun repeatPicker() {
        val units=listOf(RepeatUnit.NONE,RepeatUnit.HOURS,RepeatUnit.DAYS,RepeatUnit.WEEKS,RepeatUnit.MONTHS,RepeatUnit.YEARS)
        val names=listOf(tr("Không lặp"),tr("Mỗi giờ"),tr("Hàng ngày"),tr("Hàng tuần"),tr("Hàng tháng"),tr("Hàng năm"))
        ReferenceUi.sheet(this,tr("Lặp lại")) { content,close ->
            val choices=sheetGroup(content)
            units.forEachIndexed { index,unit ->
                ReferenceUi.row(choices,names[index],if(draft.repeat==unit && (unit==RepeatUnit.NONE || draft.interval==1)) "✓" else "") {
                    mutate { it.copy(repeat=unit,interval=1,time=if(unit==RepeatUnit.HOURS) it.time ?: LocalTime.of(9,0) else it.time) };close()
                }
            }
            content.space(28)
            ReferenceUi.row(sheetGroup(content),tr("Tùy chỉnh"),if(draft.repeat!=RepeatUnit.NONE && draft.interval>1) Countdown.repeatLabel(draft) else "") { close();customRepeatPicker() }
        }
    }

    private fun customRepeatPicker() {
        lateinit var interval:NumberPicker;lateinit var unit:NumberPicker;val units=RepeatUnit.entries.filter { it!=RepeatUnit.NONE }
        val dialog=ReferenceUi.sheet(this,tr("Lặp tùy chỉnh")) { content,_ ->
            val card=sheetGroup(content);val summary=ReferenceUi.row(card,tr("Mỗi"),"");val wheels=LinearLayout(this).apply { gravity=Gravity.CENTER }
            interval=NumberPicker(this).apply { minValue=1;maxValue=999;value=draft.interval;wrapSelectorWheel=false;contentDescription=tr("Khoảng lặp");descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS;if(Build.VERSION.SDK_INT>=29) textColor=ReferenceUi.TEXT }
            unit=NumberPicker(this).apply { minValue=0;maxValue=units.lastIndex;displayedValues=units.map { it.label.lowercase(Locale.ROOT) }.toTypedArray();value=units.indexOf(draft.repeat).coerceAtLeast(0);wrapSelectorWheel=false;contentDescription=tr("Đơn vị lặp");descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS;if(Build.VERSION.SDK_INT>=29) textColor=ReferenceUi.TEXT }
            fun update() { summary.text=tr("Mỗi\n%s %s",interval.value,Lang.unit(CountUnit.valueOf(units[unit.value].name),interval.value)) }
            interval.setOnValueChangedListener { _,_,_ -> update() };unit.setOnValueChangedListener { _,_,_ -> update() }
            wheels.addView(interval,LinearLayout.LayoutParams(0,dp(180),1f));wheels.addView(unit,LinearLayout.LayoutParams(0,dp(180),1f));card.addView(wheels);update()
            ReferenceUi.help(content,tr("Ngày cuối tháng được giữ làm mốc: nếu tháng thiếu ngày 31, sự kiện dùng ngày cuối tháng rồi trở lại ngày 31 ở tháng sau."))
        }
        ReferenceUi.setDone(dialog) {
            interval.clearFocus();unit.clearFocus();val chosen=units[unit.value]
            mutate { it.copy(repeat=chosen,interval=interval.value,time=if(chosen==RepeatUnit.HOURS) it.time ?: LocalTime.of(9,0) else it.time) };dialog.dismiss()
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
        val dialog=ReferenceUi.sheet(this,tr("Định dạng")) { content,_ ->
            fun updateSample() {
                val event=working.copy(display=if(live) DisplayMode.LIVE else if(custom) DisplayMode.CUSTOM else store.inheritedDisplay(),units=if(custom) selected.toSet() else store.defaults().units)
                sample.text=tr("Xem trước cho “%s”:\n%s → %s",event.title.ifBlank { tr("Sự kiện mới") },Countdown.formatDate(event.date),Countdown.components(event).joinToString(" ") { "${it.text} ${it.label}" })
            }
            customToggle=ReferenceUi.toggle(sheetGroup(content),tr("Đơn vị tùy chỉnh"),custom) { enabled -> custom=enabled;unitGroup.visibility=if(enabled) View.VISIBLE else View.GONE;updateSample() }
            ReferenceUi.help(content,tr("Chọn các đơn vị được dùng riêng cho sự kiện này. Ngày được dùng khi không chọn đơn vị lớn hơn."))
            content.space(20);unitGroup=sheetGroup(content)
            listOf(CountUnit.WEEKS,CountUnit.MONTHS,CountUnit.YEARS).forEach { countUnit -> ReferenceUi.toggle(unitGroup,countUnit.label.replaceFirstChar { it.titlecase() },countUnit in selected) { enabled -> if(enabled) selected.add(countUnit) else selected.remove(countUnit);updateSample() } }
            unitGroup.visibility=if(custom) View.VISIBLE else View.GONE
            content.space(16);ReferenceUi.toggle(sheetGroup(content),tr("Đồng hồ trực tiếp"),live) { enabled -> live=enabled;updateSample() }
            val extras=sheetGroup(content)
            listOf(CountUnit.DAYS,CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS).forEach { countUnit -> ReferenceUi.toggle(extras,countUnit.label.replaceFirstChar { it.titlecase() },countUnit in selected) { enabled -> if(enabled) selected.add(countUnit) else selected.remove(countUnit);custom=true;customToggle.isChecked=true;updateSample() } }
            ReferenceUi.help(content,tr("Giờ, phút và giây dùng thời gian thực. Widget được cập nhật theo lịch Android; bản xem trước chạy trực tiếp khi màn hình này mở."))
            content.space(16);val dates=sheetGroup(content)
            ReferenceUi.toggle(dates,tr("Hiện ngày sự kiện"),working.showDate) { enabled -> working=working.copy(showDate=enabled) }
            val dateRow=ReferenceUi.row(dates,tr("Định dạng ngày"),working.dateStyle.label)
            dateRow.setOnClickListener { ReferenceUi.choices(this,tr("Định dạng ngày"),DateStyle.entries.map { it.label },working.dateStyle.ordinal) { index -> working=working.copy(dateStyle=DateStyle.entries[index]);dateRow.text=tr("Định dạng ngày\n%s",working.dateStyle.label) } }
            sample=text("",13f,muted).apply { setPadding(dp(16),dp(18),dp(16),0);setLineSpacing(dp(3).toFloat(),1f) };content.addView(sample);updateSample()
            ReferenceUi.animateLayout(content)
        }
        ReferenceUi.setDone(dialog) { mutate { it.copy(display=if(live) DisplayMode.LIVE else if(custom) DisplayMode.CUSTOM else store.inheritedDisplay(),units=if(custom) selected.toSet() else store.defaults().units,showDate=working.showDate,dateStyle=working.dateStyle) };dialog.dismiss() }
    }

    private fun reminderPicker() {
        val choices=listOf(0L,1800L,3600L,7200L,86400L,172800L,604800L,1209600L,2419200L,7776000L)
        val names=listOf(tr("Đúng lúc đến hạn"),tr("30 phút trước"),tr("1 giờ trước"),tr("2 giờ trước"),tr("1 ngày trước"),tr("2 ngày trước"),tr("1 tuần trước"),tr("2 tuần trước"),tr("4 tuần trước"),tr("3 tháng trước"))
        ReferenceUi.multiChoices(this,tr("Nhắc trước"),names,BooleanArray(choices.size) { choices[it] in draft.reminders }) { checked -> mutate { it.copy(reminders=choices.filterIndexed { index,_ -> checked[index] }) } }
    }

    private fun modifiersPicker() {
        var days=draft.excludedWeekdays.toMutableSet();var dates=draft.excludedDates
        val dialog=ReferenceUi.sheet(this,tr("Bỏ qua ngày khi đếm")) { content,_ ->
            ReferenceUi.section(content,tr("Loại các thứ trong tuần"))
            val presets=sheetGroup(content);val buttons=mutableListOf<Pair<ReferenceRow,Set<Int>>>()
            fun update() { buttons.forEach { (button,set) -> button.text=button.text.toString().substringBefore('\n')+"\n"+if(days==set) "✓" else "" } }
            listOf(tr("Không loại trừ") to emptySet(),tr("Bỏ cuối tuần (Thứ sáu – CN)") to setOf(5,6,7),tr("Bỏ cuối tuần (Thứ bảy – CN)") to setOf(6,7),tr("Bỏ Chủ nhật") to setOf(7)).forEach { (name,set) -> buttons.add(ReferenceUi.row(presets,name) { days=set.toMutableSet();update() } to set) };update()
            ReferenceUi.row(presets,tr("Chọn từng thứ")) { ReferenceUi.multiChoices(this,tr("Loại các thứ"),listOf(tr("Thứ hai"),tr("Thứ ba"),tr("Thứ tư"),tr("Thứ năm"),tr("Thứ sáu"),tr("Thứ bảy"),tr("Chủ nhật")),BooleanArray(7) { it+1 in days }) { selected -> days=(1..7).filter { selected[it-1] }.toMutableSet();update() } }
            ReferenceUi.help(content,tr("Các ngày được chọn sẽ không tính vào số ngày và tuần của bộ đếm."))
            content.space(ReferenceUi.GROUP_GAP.toInt());ReferenceUi.section(content,tr("Loại các ngày cụ thể"))
            val datesRow=ReferenceUi.row(sheetGroup(content),tr("Chọn ngày"),tr("%s ngày",dates.size))
            datesRow.setOnClickListener { calendarPicker(tr("Ngày không tính"),dates) { chosen -> dates=chosen;datesRow.text=tr("Chọn ngày\n%s ngày",dates.size) } }
            ReferenceUi.help(content,tr("Chỉ áp dụng cho sự kiện này. Tháng/năm dùng lịch thực; đồng hồ trực tiếp dùng thời gian thực."))
        }
        ReferenceUi.setDone(dialog) { mutate { it.copy(excludedWeekdays=days.toSet(),excludedDates=dates) };dialog.dismiss() }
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
        runCatching { PhotoStorage.saveBitmap(this,DawnArt.render(1080,1920)) }
            .onSuccess { name -> frameEnabled=true;mutate { it.copy(photo=name,photoEnabled=true) } }
            .onFailure { errorDialog(it) }
    }
    private fun notificationPermission() { if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),72) }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==72 && results.firstOrNull()!=PackageManager.PERMISSION_GRANTED) { mutate { it.copy(notify=false) };notifySwitch?.isChecked=false;ReferenceUi.showMessage(this,tr("Thông báo chưa được cho phép"),tr("Bạn có thể bật quyền thông báo trong Cài đặt để nhận nhắc nhở.")) }
    }
    @Deprecated("Activity result compatibility")
    override fun onActivityResult(request:Int,result:Int,data:Intent?) {
        super.onActivityResult(request,result,data);if(result!=RESULT_OK || data?.data==null) return
        when(request) {
            54 -> runCatching { PhotoStorage.importIcon(this,data.data!!) }.onSuccess { name -> mutate { it.copy(icon=Event.ICON_IMAGE+name) } }.onFailure { errorDialog(it) }
            51 -> runCatching { PhotoStorage.import(this,data.data!!) }.onSuccess { name -> frameEnabled=true;mutate { it.copy(photo=name,photoEnabled=true) } }.onFailure { errorDialog(it) }
            53 -> runCatching { EventShare.read(this,data.data!!) }.onSuccess { imported -> draft=imported.copy(id=draft.id);frameEnabled=draft.photoEnabled && draft.photo.isNotBlank();build() }.onFailure { errorDialog(it) }
        }
    }
    private var launchingChild=false
    override fun startActivityForResult(intent:Intent,requestCode:Int,options:Bundle?) { launchingChild=true;super.startActivityForResult(intent,requestCode,options) }
    // Home/Recents: the launcher icon clears the task back to the list (clearTaskOnLaunch), so keep the changes now, as Back does.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if(!launchingChild && ::titleInput.isInitialized && titleInput.text.isNotBlank() && collect()!=initial) saveEvent(fromBack=true)
    }
    private fun saveEvent(fromBack:Boolean=false) {
        if(titleInput.text.toString().isBlank()) { titleInput.error=tr("Bạn hãy đặt tên sự kiện");titleInput.requestFocus();return }
        runCatching { store.save(collect());WidgetEngine.refreshAll(this,"Lưu sự kiện");ReminderScheduler.reschedule(this) }.onSuccess {
            if(fromBack) Toast.makeText(this,tr("Đã lưu thay đổi"),Toast.LENGTH_SHORT).show()
            ReferenceUi.hideKeyboard(this);finish()
        }.onFailure { errorDialog(it) }
    }
    private fun errorDialog(error:Throwable) { ReferenceUi.showMessage(this,tr("Chưa thực hiện được"),error.localizedMessage ?: tr("Vui lòng thử lại")) }
}

private class ColorSwatch(context:android.content.Context,private val startColor:Int,private val endColor:Int,private val isDawnStamp:Boolean=false):Button(context) {
    var gradientStyle:GradientStyle=GradientStyle.DIAGONAL
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip=Path()
    init { background=null;stateListAnimator=null;setPadding(0,0,0,0);minimumWidth=0;minimumHeight=0;minWidth=0;minHeight=0 }
    override fun onDraw(canvas:Canvas) {
        val r=minOf(width,height)/2f;val d=resources.displayMetrics.density
        val fillR=if(isSelected) r-4f*d else r-d
        paint.style=Paint.Style.FILL;paint.color=Color.BLACK
        clip.reset();clip.addCircle(width/2f,height/2f,fillR,Path.Direction.CW)
        canvas.save();canvas.clipPath(clip)
        if(isDawnStamp) DawnArt.drawStamp(canvas,width.toFloat(),height.toFloat(),lowTier=true,readabilityScrim=false)
        else WidgetRenderer.drawBackground(canvas,paint,width.toFloat(),height.toFloat(),startColor,endColor,gradientStyle)
        canvas.restore()
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        if(isSelected) { paint.style=Paint.Style.STROKE;paint.strokeWidth=2f*d;paint.color=if(isLight) ReferenceUi.TEXT else Color.rgb(242,242,242);canvas.drawCircle(width/2f,height/2f,r-1.5f*d,paint) }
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

private class PatternTile(context:android.content.Context,private val pattern:Int):Button(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    init { background=null;stateListAnimator=null;setPadding(0,0,0,0);minimumWidth=0;minimumHeight=0;minWidth=0;minHeight=0 }
    override fun onDraw(canvas:Canvas) {
        val d=resources.displayMetrics.density;canvas.save();canvas.scale(d,d);val w=width/d;val h=height/d
        paint.style=Paint.Style.FILL;paint.color=if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.CONTROL else Color.rgb(28,28,30);canvas.drawRoundRect(0f,0f,w,h,6f,6f,paint)
        paint.color=if(isSelected) ReferenceUi.ACCENT else Color.rgb(85,85,89);paint.strokeWidth=2.4f
        if(pattern==0) { paint.style=Paint.Style.STROKE;canvas.drawCircle(w/2,h/2,10f,paint);canvas.drawLine(8f,h-8f,w-8f,8f,paint) }
        else {
            canvas.save();canvas.clipRect(0f,0f,w,h);canvas.scale(.5f,.5f);paint.style=Paint.Style.FILL
            WidgetRenderer.drawPattern(canvas,w*2,h*2,pattern,paint);canvas.restore()
        }
        if(isSelected) { paint.style=Paint.Style.STROKE;paint.strokeWidth=1.5f;paint.color=ReferenceUi.ACCENT;canvas.drawRoundRect(1f,1f,w-1,h-1,5f,5f,paint) };canvas.restore()
    }
}
