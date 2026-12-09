package vn.ngayden.countdown

import android.Manifest
import android.animation.ValueAnimator
import android.app.Dialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.os.*
import android.text.Editable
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
    private lateinit var squarePage:FrameLayout
    private lateinit var widePage:FrameLayout
    private lateinit var squareImage:ImageView
    private lateinit var wideImage:ImageView
    private lateinit var dots:TextView
    private var heroTitle:TextView?=null
    private var heroNumber:TextView?=null
    private var heroUnit:TextView?=null
    private var dawnPostmarkDate:String=""
    private var previewSideDp=220f
    private var widePreview=false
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
        widePreview=state?.getBoolean("wide_preview") ?: false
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
        out.putString("draft",EventCodec.encode(collect()).toString());out.putBoolean("wide_preview",widePreview);out.putBoolean("frame_enabled",frameEnabled)
        super.onSaveInstanceState(out)
    }
    private fun collect()=draft.copy(title=if(::titleInput.isInitialized) titleInput.text.toString() else draft.title,notes=if(::notesInput.isInitialized) notesInput.text.toString() else draft.notes)
    private fun mutate(change:(Event)->Event) { draft=change(collect());labels.forEach { it() };refreshPreview() }
    private fun row(parent:LinearLayout,label:String,value:()->String={ "" },icon:String="",color:Int=Color.WHITE,action:(()->Unit)?=null):ReferenceRow {
        val button=ReferenceUi.row(parent,label,value(),icon,color,action)
        labels.add { button.text="$label\n${value()}" }
        return button
    }
    private fun group(parent:LinearLayout)=ReferenceUi.group(parent).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin=0 }
    private fun gap(parent:LinearLayout) { parent.space(28) }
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
        val widgetButton=if(wid!=AppWidgetManager.INVALID_APPWIDGET_ID) CircleAction(this,"⚙",ReferenceUi.ELEVATED,Color.WHITE,Color.argb(30,255,255,255)).apply {
            tag="widget_settings";text="Widget";contentDescription=tr("Cài đặt widget")
            setOnClickListener {
                ReferenceUi.hideKeyboard(this@EventEditorActivity)
                startActivity(Intent(this@EventEditorActivity,WidgetConfigureActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,wid))
            }
        } else null
        val body=sheetPage(if(draft.id==0L) tr("Sự kiện mới") else tr("Chi tiết sự kiện"),{ finish() },{ saveEvent() },extraAction=widgetButton)
        body.clipChildren=false;body.clipToPadding=false
        body.setPadding(dp(20),0,dp(20),dp(30));buildPreview(body)
        val info=group(body);val titleRow=FrameLayout(this)
        titleInput=field(draft.title,tr("Tên sự kiện"),true).apply {
            background=null;textSize=17f;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setHorizontallyScrolling(false)
            minLines=1;maxLines=4
            minimumHeight=dp(52)
            gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(17),dp(12),dp(56),dp(12));filters=arrayOf(android.text.InputFilter.LengthFilter(Event.MAX_TITLE_LENGTH))
        }
        titleRow.addView(titleInput,FrameLayout.LayoutParams(-1,-2))
        titleRow.addView(CircleAction(this,"×",Color.rgb(70,70,73),muted).apply {
            text=tr("Xóa tên");contentDescription=tr("Xóa tên sự kiện");setOnClickListener { titleInput.text.clear();titleInput.requestFocus() }
        },FrameLayout.LayoutParams(dp(36),dp(36),Gravity.END or Gravity.TOP).apply { marginEnd=dp(9);topMargin=dp(8) })
        info.addView(titleRow);divider(info)
        notesInput=field(draft.notes,tr("Ghi chú"),true).apply { background=null;minLines=1;maxLines=4;textSize=16f;setPadding(dp(17),dp(12),dp(17),dp(12)) }
        info.addView(notesInput)
        val watcher=object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { refreshPreview() }
            override fun afterTextChanged(s:Editable?) {}
        }
        titleInput.addTextChangedListener(watcher);notesInput.addTextChangedListener(watcher)
        gap(body);buildColors(body);gap(body)
        val dates=group(body)
        row(dates,tr("Ngày đích"),{ draft.date.format(DateTimeFormatter.ofPattern(draft.dateStyle.pattern,Lang.locale)) },"▦") { ReferenceUi.date(this,tr("Ngày sự kiện"),draft.date) { date -> mutate { it.copy(date=date) } } }.let { it.valuePill=true }
        val timeToggle=ReferenceUi.toggle(dates,tr("Giờ cụ thể"),draft.time!=null,"◷") { enabled ->
            mutate { it.copy(time=if(enabled) it.time ?: LocalTime.of(9,0) else null,repeat=if(!enabled && it.repeat==RepeatUnit.HOURS) RepeatUnit.NONE else it.repeat) }
        }
        labels.add { if(timeToggle.isChecked!=(draft.time!=null)) timeToggle.isChecked=draft.time!=null }
        val timeRow=row(dates,tr("Thời gian"),{ draft.time?.format(DateTimeFormatter.ofPattern("HH:mm")) ?: "09:00" },"◷") {
            ReferenceUi.time(this,tr("Giờ sự kiện"),draft.time ?: LocalTime.of(9,0)) { time -> mutate { it.copy(time=time) } }
        }.apply { valuePill=true }
        val zoneRow=row(dates,tr("Múi giờ"),{ draft.zoneId.ifBlank { tr("Theo thiết bị") }.replace('_',' ') },"◎") { timezonePicker() }
        val updateTime={
            val state=if(draft.time==null) View.GONE else View.VISIBLE
            // Each row is preceded by its hairline divider; hide both together.
            listOf(timeRow,zoneRow).forEach { row -> row.visibility=state;(row.parent as? LinearLayout)?.let { p -> p.getChildAt(p.indexOfChild(row)-1)?.visibility=state } }
        };labels.add(updateTime);updateTime()
        gap(body);val repeat=group(body)
        row(repeat,tr("Lặp lại"),{ Countdown.repeatLabel(draft) },"↻") { repeatPicker() }
        row(repeat,tr("Thông điệp đến hạn"),{ tr(draft.todayMessage) },"☏") {
            ReferenceUi.input(this,tr("Thông điệp đến hạn"),draft.todayMessage,tr("Hôm nay")) { value -> mutate { it.copy(todayMessage=value.take(40)) } }
        }
        gap(body);buildArtwork(body);gap(body)
        val notifications=group(body)
        notifySwitch=ReferenceUi.toggle(notifications,tr("Bật thông báo"),draft.notify,"♤") { enabled -> mutate { it.copy(notify=enabled) };if(enabled) notificationPermission() }
        row(notifications,tr("Nhắc trước"),{ if(draft.reminders.isEmpty()) tr("Không") else tr("%s mốc",draft.reminders.size) },"♧") { reminderPicker() }
        gap(body);val counting=group(body)
        row(counting,tr("Điều chỉnh bộ đếm"),{ if(draft.excludedDates.isEmpty() && draft.excludedWeekdays.isEmpty()) "" else tr("Đã tùy chỉnh") },"☷") { modifiersPicker() }
        row(counting,tr("Định dạng"),{ if(draft.display==DisplayMode.CUSTOM) tr("Tùy chỉnh") else draft.display.label },"#") { formattingPicker() }
        row(counting,tr("Sau khi đến hạn"),{ draft.after.label },"↗") {
            ReferenceUi.choices(this,tr("Sau khi đến hạn"),AfterPolicy.entries.map { it.label },draft.after.ordinal) { index ->
                val after=AfterPolicy.entries[index]
                if(after==AfterPolicy.DELETE) ReferenceUi.confirm(this,tr("Tự xóa sau hạn?"),tr("Sự kiện sẽ bị xóa sau khi tất cả các mốc đã qua. Hành động này không thể hoàn tác."),tr("Dùng tự xóa")) { mutate { it.copy(after=after) } }
                else mutate { it.copy(after=after) }
            }
        }
        gap(body);val importing=group(body)
        row(importing,tr("Nhập sự kiện"),icon="⇩") { importPicker() }
        row(importing,tr("Nhiều mốc ngày"),{ if(draft.extraDates.isEmpty()) tr("Không") else tr("%s ngày bổ sung",draft.extraDates.size) },"▦") {
            calendarPicker(tr("Các mốc ngày bổ sung"),draft.extraDates.toSet(),draft.date) { chosen -> mutate { it.copy(extraDates=chosen.sorted().filter { date -> date!=it.date }.take(100)) } }
        }
        gap(body)
        row(group(body),tr("Ngày bắt đầu"),{ Countdown.formatDate(draft.startDate) },"◴") { ReferenceUi.date(this,tr("Ngày bắt đầu"),draft.startDate) { date -> mutate { it.copy(startDate=date) } } }
        gap(body);row(group(body),tr("Chia sẻ sự kiện"),icon="⇧",color=accent) { share() }
        if(draft.id!=0L) {
            gap(body);val actions=group(body)
            row(actions,tr("Nhân bản sự kiện"),color=accent) {
                val current=collect()
                if(current.title.isBlank()) { titleInput.error=tr("Bạn hãy đặt tên sự kiện");return@row }
                runCatching {
                    val saved=store.save(current.copy(id=0,title=current.title+tr(" (bản sao)")))
                    WidgetEngine.refreshAll(this,"Nhân bản sự kiện");ReminderScheduler.reschedule(this)
                    startActivity(Intent(this,EventEditorActivity::class.java).putExtra("event_id",saved.id));finish()
                }.onFailure { errorDialog(it) }
            }
            row(actions,if(store.isArchived(draft)) tr("Khôi phục sự kiện") else tr("Lưu trữ sự kiện"),color=accent) {
                runCatching { store.archive(collect(),!store.isArchived(draft));WidgetEngine.refreshAll(this,"Lưu trữ");ReminderScheduler.reschedule(this);finish() }.onFailure { errorDialog(it) }
            }
            row(actions,tr("Xóa sự kiện"),color=Color.rgb(255,69,58)) {
                ReferenceUi.confirm(this,tr("Xóa sự kiện?"),tr("Sự kiện này sẽ bị xóa khỏi danh sách và các widget.")) {
                    store.delete(draft.id);WidgetEngine.refreshAll(this,"Xóa sự kiện");ReminderScheduler.reschedule(this);finish()
                }
            }
        }
        labels.forEach { it() };refreshPreview()
        ReferenceUi.animateLayout(body)
    }
    private fun divider(parent:LinearLayout) { parent.addView(View(this).apply { setBackgroundColor(ReferenceUi.SEPARATOR) },LinearLayout.LayoutParams(-1,ReferenceUi.dp(this,.5f).coerceAtLeast(1)).apply { marginStart=dp(ReferenceUi.CARD_PAD_H.toInt()) }) }

    private fun buildPreview(body:LinearLayout) {
        val isDawn=ReferenceUi.theme==AppTheme.DAWN
        val screenDp=resources.displayMetrics.widthPixels/resources.displayMetrics.density
        previewSideDp=(screenDp*.58f).coerceIn(160f,260f)
        val sidePx=dp(previewSideDp.toInt())
        val stampW=dp(170)
        val stampH=dp(304)
        val wideHeightPx=dp((previewSideDp*.72f).toInt().coerceIn(140,180))
        val pad=dp(if(isDawn) 18 else 24)
        var downX=0f;var downY=0f;var moved=false
        pager=object:FrameLayout(this) {
            override fun onDraw(canvas:Canvas) {
                super.onDraw(canvas)
                if(isDawn && !DeviceTier.low) DawnArt.drawConstellation(canvas,width.toFloat(),height.toFloat())
            }
            override fun performClick():Boolean {
                super.performClick()
                selectPreview(!widePreview,true)
                return true
            }
            override fun onTouchEvent(event:MotionEvent):Boolean {
                when(event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { previewAnimator?.cancel();downX=event.x;downY=event.y;moved=false;draggingPreview=true;return true }
                    MotionEvent.ACTION_MOVE -> {
                        val dx=event.x-downX
                        if(abs(dx)>dp(8) && abs(dx)>abs(event.y-downY)) { moved=true;parent?.requestDisallowInterceptTouchEvent(true) }
                        if(moved) positionPreview(((if(widePreview) 1f else 0f)-dx/width.coerceAtLeast(1)).coerceIn(0f,1f))
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        draggingPreview=false;parent?.requestDisallowInterceptTouchEvent(false);val dx=event.x-downX
                        if(!moved && abs(dx)<dp(8)) performClick()
                        else selectPreview(if(abs(dx)>dp(32)) dx<0 else widePreview,true)
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> { draggingPreview=false;parent?.requestDisallowInterceptTouchEvent(false);selectPreview(widePreview,true);return true }
                    else -> return true
                }
            }
        }.apply {
            tag="editor_preview_pager";clipChildren=false;clipToPadding=false;isClickable=true
            if(isDawn) setWillNotDraw(false)
            setPadding(0,pad,0,pad)
        }
        squarePage=if(isDawn) object:FrameLayout(this) {
            override fun dispatchDraw(canvas:Canvas) {
                super.dispatchDraw(canvas)
                val card=getChildAt(0) ?: return
                val d=resources.displayMetrics.density
                val dateLabel=dawnPostmarkDate.ifBlank { Countdown.displayDate(draft) }
                DawnArt.drawPostmark(
                    canvas,
                    cx=card.left-6f*d,
                    cy=card.top+24f*d,
                    outerR=34f*d,
                    dateText=dateLabel,
                    inkColor=DawnArt.STAR_CREAM,
                    alphaScale=0.86f,
                    waves=true,
                    rotationDeg=-13f
                )
            }
        }.apply { clipChildren=false;clipToPadding=false }
        else FrameLayout(this).apply { clipChildren=false;clipToPadding=false }
        widePage=FrameLayout(this).apply { clipChildren=false;clipToPadding=false }
        squareImage=ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_XY }
        wideImage=ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_XY }
        fun previewCard(image:ImageView,cardTag:String?=null):FrameLayout = if(isDawn) {
            object:FrameLayout(this) {
                private val clipPath=Path()
                override fun dispatchDraw(canvas:Canvas) {
                    val d=resources.displayMetrics.density
                    clipPath.reset()
                    clipPath.set(DawnArt.stampPerforatedPath(width.toFloat(),height.toFloat(),2.9f*d,11.4f*d))
                    canvas.save()
                    canvas.clipPath(clipPath)
                    canvas.drawColor(DawnArt.PAPER_CREAM)
                    super.dispatchDraw(canvas)
                    canvas.restore()
                }
            }.apply {
                if(cardTag!=null) tag=cardTag
                setPadding(dp(7),dp(7),dp(7),dp(7))
                setWillNotDraw(false)
                clipChildren=false;clipToPadding=false
                elevation=dp(14).toFloat()
                if(Build.VERSION.SDK_INT>=28) { outlineSpotShadowColor=Color.BLACK;outlineAmbientShadowColor=Color.BLACK }
                addView(image,FrameLayout.LayoutParams(-1,-1))
            }
        } else FrameLayout(this).apply {
            if(cardTag!=null) tag=cardTag
            background=shape(Color.rgb(28,28,30),22)
            outlineProvider=object:android.view.ViewOutlineProvider() {
                override fun getOutline(view:View,outline:Outline) { outline.setRoundRect(0,0,view.width,view.height,dp(22).toFloat()) }
            }
            clipToOutline=true;elevation=dp(12).toFloat()
            if(Build.VERSION.SDK_INT>=28) { outlineSpotShadowColor=Color.BLACK;outlineAmbientShadowColor=Color.BLACK }
            addView(image,FrameLayout.LayoutParams(-1,-1))
        }
        val stageHeight=if(isDawn) stampH+pad*2 else sidePx+pad*2
        squarePage.addView(previewCard(squareImage,"editor_preview_card"),FrameLayout.LayoutParams(if(isDawn) stampW else sidePx,if(isDawn) stampH else sidePx,Gravity.CENTER))
        widePage.addView(previewCard(wideImage),FrameLayout.LayoutParams(-1,wideHeightPx,Gravity.CENTER).apply { marginStart=dp(4);marginEnd=dp(4) })
        pager.addView(squarePage,FrameLayout.LayoutParams(-1,-1));pager.addView(widePage,FrameLayout.LayoutParams(-1,-1))
        body.addView(pager,LinearLayout.LayoutParams(-1,stageHeight))
        dots=text("",12f,muted).apply { tag="editor_preview_dots";gravity=Gravity.CENTER;contentDescription=tr("Chuyển kiểu xem trước");setOnClickListener { selectPreview(!widePreview,true) } }
        body.addView(dots,LinearLayout.LayoutParams(-1,dp(20)))
        if(isDawn) {
            heroTitle=text("",20f,Color.WHITE,bold=true).apply { gravity=Gravity.CENTER;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(dp(8),dp(4),dp(8),dp(2)) }
            body.addView(heroTitle,LinearLayout.LayoutParams(-1,-2))
        } else heroTitle=null
        val heroBox=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;setPadding(0,dp(if(isDawn) 2 else 8),0,dp(if(isDawn) 18 else 14)) }
        heroNumber=text("",if(isDawn) 28f else 30f,Color.WHITE,bold=!isDawn).apply {
            fontFeatureSettings="tnum";maxLines=1
            if(isDawn) typeface=DawnArt.thinNumberTypeface
        }
        heroUnit=text("",14f,muted).apply { maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(dp(6),dp(if(isDawn) 2 else 4),0,0) }
        heroBox.addView(heroNumber);heroBox.addView(heroUnit)
        body.addView(heroBox,LinearLayout.LayoutParams(-1,-2))
        if(isDawn) ReferenceUi.section(body,tr("Thiết lập sự kiện"))
        pager.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> if(!draggingPreview && previewAnimator?.isRunning!=true) positionPreview(if(widePreview) 1f else 0f) }
        selectPreview(widePreview,false)
    }
    private fun positionPreview(progress:Float) {
        val width=pager.width.toFloat();squarePage.translationX=-progress*width;widePage.translationX=(1-progress)*width
        squarePage.alpha=(1f-progress).coerceIn(0f,1f);widePage.alpha=progress.coerceIn(0f,1f)
    }
    private fun selectPreview(wide:Boolean,animate:Boolean) {
        widePreview=wide;previewAnimator?.cancel();dots.text=if(wide) "○  ●" else "●  ○"
        pager.contentDescription=if(wide) tr("Xem trước ngang, trang 2 trên 2") else tr("Xem trước vuông, trang 1 trên 2")
        val target=if(wide) 1f else 0f;val start=if(pager.width>0) (-squarePage.translationX/pager.width).coerceIn(0f,1f) else target
        if(animate && ValueAnimator.areAnimatorsEnabled() && pager.width>0) previewAnimator=ValueAnimator.ofFloat(start,target).apply { duration=320;interpolator=ReferenceUi.EASE_OUT;addUpdateListener { positionPreview(it.animatedValue as Float) };start() }
        else positionPreview(target)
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
        val count=Countdown.counter(event,seconds=true)
        heroTitle?.text=event.title
        heroNumber?.let { it.text=count.number;ReferenceUi.applyAccentGradient(it,Color.WHITE) }
        heroUnit?.text=if(ReferenceUi.theme==AppTheme.DAWN && event.showDate) "${count.unit} · ${Countdown.displayDate(event)}" else count.unit
        if(ReferenceUi.theme==AppTheme.DAWN) {
            dawnPostmarkDate=Countdown.displayDate(event)
            squareImage.setImageBitmap(renderDawnDetailStamp(event,count))
            squarePage.invalidate()
        } else {
            squareImage.setImageBitmap(WidgetRenderer.render(listOf(event),previewSideDp,previewSideDp,context=this,liveSeconds=true,maxPixels=previewPixels(squareImage,previewSideDp,previewSideDp)))
        }
        val width=if(::pager.isInitialized && pager.width>0) (pager.width/resources.displayMetrics.density-8f).coerceAtLeast(200f) else 345f
        val wideHeightDp=(previewSideDp*.72f).coerceIn(140f,180f)
        wideImage.setImageBitmap(WidgetRenderer.render(listOf(event),width,wideHeightDp,context=this,liveSeconds=true,maxPixels=previewPixels(wideImage,width,wideHeightDp)))
        squareImage.contentDescription=Countdown.describe(event);wideImage.contentDescription=squareImage.contentDescription
    }
    private fun renderDawnDetailStamp(event:Event,count:CounterText):Bitmap {
        val wDp=156f;val hDp=290f
        val scale=resources.displayMetrics.density.coerceIn(1.5f,2.5f)
        val bw=(wDp*scale).toInt().coerceAtLeast(1)
        val bh=(hDp*scale).toInt().coerceAtLeast(1)
        val out=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        c.scale(bw/wDp,bh/hDp)
        val photo=if(event.photoEnabled && event.photo.isNotBlank()) PhotoStorage.bitmap(this,event.photo) else null
        val isDefault=WidgetRenderer.isDawnPalette(event)
        val (s,e)=WidgetRenderer.colors(event)
        if(photo!=null && event.photoAsBackground) {
            val ratio=maxOf(wDp/photo.width,hDp/photo.height)
            val pw=photo.width*ratio;val ph=photo.height*ratio
            c.drawBitmap(photo,null,RectF((wDp-pw)/2f,(hDp-ph)/2f,(wDp+pw)/2f,(hDp+ph)/2f),null)
            c.drawRect(0f,0f,wDp,hDp,Paint().apply { color=Color.argb(120,5,5,7) })
        } else {
            DawnArt.drawStamp(c,wDp,hDp,lowTier=DeviceTier.low,readabilityScrim=true,
                startColor=if(isDefault) null else s,
                endColor=if(isDefault) null else e,
                midColor=if(isDefault) null else event.colorMid,
                dawnDefault=isDefault)
            if(photo!=null && !event.photoAsBackground) {
                val side=54f
                val dest=RectF(wDp-side-12f,hDp*0.64f-side,wDp-12f,hDp*0.64f)
                WidgetRenderer.drawFramedPhoto(c,photo,dest,event)
            }
        }
        // Soft dark halo behind top-right counter so digits & unit stay razor-clear on every palette or photo.
        val haloPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader=RadialGradient(wDp*0.85f,26f,wDp*0.62f,intArrayOf(Color.argb(175,4,5,10),Color.argb(95,4,5,10),0),floatArrayOf(0f,0.52f,1f),Shader.TileMode.CLAMP)
        }
        c.drawRect(wDp*0.25f,0f,wDp,hDp*0.32f,haloPaint)

        // Large thin denomination number + concise unit at top-right using the shared stampCounter logic.
        val copy=DawnArt.stampCounter(event)
        val numStr=copy.main.ifBlank { count.number }
        val unitLabel=copy.unit
        val shadowColor=Color.argb(215,4,5,10)
        val unitPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.argb(248,255,248,240);textSize=12.5f;typeface=Typeface.create("sans-serif",Typeface.NORMAL);textAlign=Paint.Align.RIGHT
            setShadowLayer(4.5f,0f,1f,shadowColor)
        }
        val numPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.WHITE;textSize=36f;typeface=DawnArt.thinNumberTypeface;textAlign=Paint.Align.RIGHT
            fontFeatureSettings="tnum";letterSpacing=-0.03f
            setShadowLayer(5.5f,0f,1.2f,shadowColor)
        }
        val right=wDp-11f
        val unitW=if(unitLabel.isNotBlank()) unitPaint.measureText(unitLabel)+3.5f else 0f
        val maxNumW=(wDp-22f-unitW).coerceAtLeast(36f)
        while(numPaint.textSize>16f && numPaint.measureText(numStr)>maxNumW) numPaint.textSize-=1.5f
        val baseY=40f
        if(unitLabel.isNotBlank()) c.drawText(unitLabel,right,baseY-1.5f,unitPaint)
        c.drawText(numStr,right-unitW,baseY,numPaint)
        if(copy.pastBadge.isNotBlank()) {
            val pastPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color=Color.argb(235,255,233,214);textSize=9.5f;typeface=Typeface.create("sans-serif",Typeface.NORMAL);textAlign=Paint.Align.RIGHT
                setShadowLayer(4f,0f,1f,shadowColor)
            }
            c.drawText(copy.pastBadge,right,baseY+12f,pastPaint)
        }

        // Vertical serial code inside the black planet zone (no repeated event title).
        val seq=if(event.id>0L) (event.id%1000L).toInt().coerceAtLeast(1) else 1
        val serial=String.format(Locale.ROOT,"Nº %d-%03d",event.date.year,seq)
        val serialPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.argb(215,255,244,234);textSize=10.5f;typeface=DawnArt.lightTypeface
            letterSpacing=0.12f;fontFeatureSettings="tnum"
        }
        val markPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style=Paint.Style.STROKE;strokeWidth=0.8f;color=Color.argb(160,255,244,234)
        }
        val lx=16f
        c.drawLine(lx,52f,lx,64f,markPaint)
        c.drawCircle(lx,70f,2.4f,markPaint)
        c.save()
        c.translate(lx,80f)
        c.rotate(90f)
        c.drawText(serial,0f,serialPaint.textSize*0.35f,serialPaint)
        c.restore()

        // Bottom-left tiny dark postal hairlines over the warm cream bottom.
        DawnArt.drawPostalHairlines(c,10f,hDp,wDp,darkInk=true)
        return out
    }

    private fun buildColors(body:LinearLayout) {
        val colors=group(body);val line=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(ReferenceUi.CARD_PAD_H.toInt()),dp(12),dp(12),dp(10)) }
        line.addView(LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;addView(BadgeView(this@EventEditorActivity,"〰"),LinearLayout.LayoutParams(dp(29),dp(29)).apply { marginEnd=dp(13) });addView(text(tr("Màu"),ReferenceUi.TEXT_ROW)) }.apply { setOnClickListener { colorOptions() };contentDescription=tr("Tùy chỉnh màu sắc") },LinearLayout.LayoutParams(-2,dp(36)))
        colors.addView(line)
        val strip=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(14),0,dp(14),dp(12)) }
        val scroll=HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled=false
            addView(strip,FrameLayout.LayoutParams(-2,-2))
        }
        var selectedSwatch:View?=null
        val selectedPalette=if(draft.colorStart==null && draft.colorEnd==null && draft.colorMid==null) draft.palette else -1
        val visiblePalettes=listOf(WidgetRenderer.DAWN_PALETTE_INDEX)+WidgetRenderer.palettes.indices.filter { it!=WidgetRenderer.DAWN_PALETTE_INDEX && (it !in WidgetRenderer.HIDDEN_PALETTES || it==selectedPalette) }
        visiblePalettes.forEachIndexed { pos,index ->
            val palette=WidgetRenderer.palettes[index]
            val swatch=ColorSwatch(this,palette.start,palette.end,isDawnStamp=index==WidgetRenderer.DAWN_PALETTE_INDEX).apply {
                text=tr(palette.name);contentDescription=tr(palette.name)
                setOnClickListener { mutate { it.copy(palette=index,colorStart=null,colorEnd=null,colorMid=null) } }
            }
            labels.add { swatch.gradientStyle=draft.gradientStyle;swatch.isSelected=draft.palette==index && draft.colorStart==null && draft.colorEnd==null && draft.colorMid==null;swatch.invalidate() }
            if(index==selectedPalette) selectedSwatch=swatch
            strip.addView(swatch,LinearLayout.LayoutParams(dp(36),dp(36)).apply { if(pos>0) marginStart=dp(14) })
        }
        colors.addView(scroll,LinearLayout.LayoutParams(-1,-2))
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
        val gradient=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        val update={
            if(WidgetRenderer.isDawnPalette(draft)) gradient.background=DawnArt.stampDrawable(dp(18).toFloat())
            else { val c=WidgetRenderer.colors(draft);gradient.background=WidgetRenderer.gradientDrawable(c.first,c.second,draft.gradientStyle,dp(18).toFloat(),mid=draft.colorMid) }
        };labels.add(update);update()
        gradient.addView(CircleAction(this,"+",Color.argb(100,255,255,255)).apply {
            text=tr("Màu đầu");contentDescription=tr("Màu đầu gradient");setOnClickListener { ColorPicker.show(this@EventEditorActivity,tr("Màu đầu"),WidgetRenderer.colors(draft).first) { color -> mutate { it.copy(colorStart=color) } } }
        },LinearLayout.LayoutParams(dp(34),dp(34)))
        gradient.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
        gradient.addView(CircleAction(this,"+",Color.argb(100,255,255,255)).apply {
            text=tr("Màu cuối");contentDescription=tr("Màu cuối gradient");setOnClickListener { ColorPicker.show(this@EventEditorActivity,tr("Màu cuối"),WidgetRenderer.colors(draft).second) { color -> mutate { it.copy(colorEnd=color) } } }
        },LinearLayout.LayoutParams(dp(34),dp(34)))
        colors.addView(gradient,LinearLayout.LayoutParams(-1,dp(34)).apply { marginStart=dp(14);marginEnd=dp(14) })
        colors.addView(View(this),LinearLayout.LayoutParams(-1,dp(14)))
        row(colors,tr("Kiểu gradient"),{ draft.gradientStyle.label }) {
            val (start,end)=WidgetRenderer.colors(draft)
            ReferenceUi.choices(this,tr("Kiểu gradient"),GradientStyle.entries.map { it.label },draft.gradientStyle.ordinal,
                preview={ index -> WidgetRenderer.gradientDrawable(start,end,GradientStyle.entries[index],dp(10).toFloat(),mid=draft.colorMid) }) { index ->
                mutate { it.copy(gradientStyle=GradientStyle.entries[index]) }
            }
        }
        val midRow=row(colors,tr("Màu giữa"),{ draft.colorMid?.let { String.format(Locale.ROOT,"#%06X",it and 0xffffff) } ?: tr("Tự động") }) {
            val (start,end)=WidgetRenderer.colors(draft)
            ColorPicker.show(this,tr("Màu giữa"),draft.colorMid ?: ColorHarmony.blend(start,end),tr("Tự động"),{ mutate { it.copy(colorMid=null) } }) { color ->
                mutate { it.copy(colorMid=color) }
            }
        }
        labels.add {
            val hasMid=draft.gradientStyle in setOf(GradientStyle.TRI,GradientStyle.MESH,GradientStyle.AURORA,GradientStyle.SWEEP,GradientStyle.STAMP)
            val state=if(hasMid) View.VISIBLE else View.GONE
            midRow.visibility=state
            (midRow.parent as? LinearLayout)?.let { p -> p.getChildAt(p.indexOfChild(midRow)-1)?.visibility=state }
            if(hasMid) {
                val (s,e)=WidgetRenderer.colors(draft)
                midRow.leadingPreview=ReferenceUi.shape(this,draft.colorMid ?: ColorHarmony.blend(s,e),10f)
            }
        }
        row(colors,tr("Phối màu")) {
            val baseStart=WidgetRenderer.colors(draft).first
            ReferenceUi.choices(this,tr("Phối màu"),ColorHarmony.Kind.entries.map { it.label }+tr("Ngẫu nhiên hài hoà"),
                preview={ index -> ReferenceUi.harmonyPreview(this,baseStart,ColorHarmony.Kind.entries.getOrNull(index)) }) { index ->
                mutate { event ->
                    if(index<ColorHarmony.Kind.entries.size) {
                        val kind=ColorHarmony.Kind.entries[index]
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
    private fun colorOptions() {
        ReferenceUi.choices(this,tr("Màu sắc"),listOf(tr("Màu đầu · RGB / HEX"),tr("Màu cuối · RGB / HEX"),tr("Màu chữ"),tr("Một màu đồng nhất"))) { index ->
            when(index) {
                0 -> ColorPicker.show(this,tr("Màu đầu"),WidgetRenderer.colors(draft).first) { color -> mutate { it.copy(colorStart=color) } }
                1 -> ColorPicker.show(this,tr("Màu cuối"),WidgetRenderer.colors(draft).second) { color -> mutate { it.copy(colorEnd=color) } }
                2 -> ColorPicker.show(this,tr("Màu chữ"),draft.textColor) { color -> mutate { it.copy(textColor=color) } }
                else -> mutate { val color=WidgetRenderer.colors(it).first;it.copy(colorStart=color,colorEnd=color) }
            }
        }
    }

    private fun buildArtwork(body:LinearLayout) {
        val artwork=group(body);val icons=listOf(
            "","🎮","🎂","✈️","❤️","🎓","🎉","🏠","🏖️","💰","⭐","📅","🎁","💍","⚽","🎵","🚗","🐾","🏆","☀️",
            "🎄","❄️","🧧","🏮","🎃","🕯️",
            "📚","💼","📝","🧪",
            "💪","🏃","🧘","💊",
            "🏔️","🗺️","🚆","⛺",
            "👶","💒","🐶","🐱",
            "🌸","🌙","☕","🎬"
        )
        val line=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(ReferenceUi.CARD_PAD_H.toInt()),dp(9),dp(10),dp(9)) }
        line.addView(LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;addView(BadgeView(this@EventEditorActivity,"★"),LinearLayout.LayoutParams(dp(29),dp(29)).apply { marginEnd=dp(13) });addView(text(tr("Biểu tượng"),ReferenceUi.TEXT_ROW)) }.apply { setOnClickListener { ReferenceUi.choices(this@EventEditorActivity,tr("Biểu tượng"),icons.map { it.ifBlank { tr("Không có") } }+tr("Tải ảnh lên…"),icons.indexOf(draft.icon)) { index -> if(index==icons.size) pickIcon() else mutate { val icon=icons[index];it.copy(icon=icon,pattern=if(it.pattern==0) WidgetRenderer.themeFor(icon) ?: 0 else it.pattern) } } } },LinearLayout.LayoutParams(-2,-2).apply { marginEnd=dp(10) })
        val chips=LinearLayout(this)
        icons.forEach { icon ->
            val chip=Button(this).apply {
                text=icon.ifBlank { "∅" };textSize=20f;isAllCaps=false;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;setPadding(0,0,0,0)
                contentDescription=if(icon.isBlank()) tr("Không có biểu tượng") else tr("Chọn biểu tượng %s",icon);setOnClickListener { mutate { it.copy(icon=icon,pattern=if(it.pattern==0) WidgetRenderer.themeFor(icon) ?: 0 else it.pattern) } }
            }
            labels.add { chip.background=shape(if(draft.icon==icon) Color.rgb(72,72,76) else Color.rgb(28,28,30),9);chip.alpha=if(draft.icon==icon) 1f else .6f }
            chips.addView(chip,LinearLayout.LayoutParams(dp(38),dp(34)).apply { marginEnd=dp(8) })
        }
        // The uploaded image (if any) shows as its own chip; "+" picks a new one.
        val custom=ImageView(this).apply { scaleType=ImageView.ScaleType.CENTER_CROP;clipToOutline=true;contentDescription=tr("Biểu tượng ảnh đã tải lên");setOnClickListener { pickIcon() } }
        var loadedIconImage=""
        labels.add {
            val name=draft.iconImage
            custom.visibility=if(name.isBlank()) View.GONE else View.VISIBLE
            if(name!=loadedIconImage) {
                loadedIconImage=name
                if(name.isBlank()) custom.setImageBitmap(null)
                else custom.post {
                    if(!isDestroyed && !isFinishing && draft.iconImage==name) custom.setImageBitmap(PhotoStorage.bitmap(this,name))
                }
            }
            custom.background=shape(Color.rgb(72,72,76),9)
        }
        chips.addView(custom,LinearLayout.LayoutParams(dp(34),dp(34)).apply { marginEnd=dp(8) })
        chips.addView(Button(this).apply {
            text="＋";textSize=18f;setTextColor(accent);isAllCaps=false;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;setPadding(0,0,0,0)
            background=shape(Color.rgb(28,28,30),9);contentDescription=tr("Tải ảnh lên làm biểu tượng");setOnClickListener { pickIcon() }
        },LinearLayout.LayoutParams(dp(38),dp(34)).apply { marginEnd=dp(8) })
        line.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled=false;addView(chips) },LinearLayout.LayoutParams(0,dp(34),1f));artwork.addView(line);divider(artwork)
        val photoDetails=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        ReferenceUi.toggle(artwork,tr("Khung ảnh"),frameEnabled,"▧") { enabled ->
            frameEnabled=enabled;mutate { it.copy(photoEnabled=enabled) };photoDetails.visibility=if(enabled) View.VISIBLE else View.GONE
        }
        row(photoDetails,tr("Ảnh"),{ if(draft.photo.isBlank()) tr("Chọn ảnh") else tr("Đổi ảnh") },"▧") { pickPhoto() }
        row(photoDetails,tr("Ảnh Bình minh"),{ "" },"◐") { applyDawnArtwork() }
        row(photoDetails,tr("Kiểu khung"),{ draft.photoFrame.label }) {
            ReferenceUi.choices(this,tr("Kiểu khung"),PhotoFrame.entries.map { it.label },draft.photoFrame.ordinal,
                preview={ index -> ReferenceUi.photoFramePreview(this,PhotoFrame.entries[index]) }) { index ->
                mutate { it.copy(photoFrame=PhotoFrame.entries[index]) }
            }
        }
        ReferenceUi.toggle(photoDetails,tr("Dùng ảnh làm nền"),draft.photoAsBackground) { enabled -> mutate { it.copy(photoAsBackground=enabled) } }
        val remove=row(photoDetails,tr("Bỏ ảnh đã chọn"),color=Color.rgb(255,69,58)) { mutate { it.copy(photo="") } }
        labels.add { remove.visibility=if(draft.photo.isBlank()) View.GONE else View.VISIBLE }
        artwork.addView(photoDetails);photoDetails.visibility=if(frameEnabled) View.VISIBLE else View.GONE
        gap(body);val patterns=group(body)
        val patternRow=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(ReferenceUi.CARD_PAD_H.toInt()),dp(10),dp(12),dp(10)) }
        patternRow.addView(LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;addView(BadgeView(this@EventEditorActivity,"✣"),LinearLayout.LayoutParams(dp(29),dp(29)).apply { marginEnd=dp(13) });addView(text(tr("Họa tiết"),ReferenceUi.TEXT_ROW)) },LinearLayout.LayoutParams(-2,-2).apply { marginEnd=dp(10) });val strip=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        WidgetRenderer.PATTERNS.forEachIndexed { index,name ->
            val tile=PatternTile(this,index).apply { text=name;contentDescription=name;setOnClickListener { mutate { it.copy(pattern=index) } } };labels.add { tile.isSelected=draft.pattern==index;tile.invalidate() }
            strip.addView(tile,LinearLayout.LayoutParams(dp(34),dp(34)).apply { marginEnd=dp(8) })
        }
        patternRow.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled=false;addView(strip) },LinearLayout.LayoutParams(0,dp(34),1f));patterns.addView(patternRow)
    }

    private fun repeatPicker() {
        val units=listOf(RepeatUnit.NONE,RepeatUnit.HOURS,RepeatUnit.DAYS,RepeatUnit.WEEKS,RepeatUnit.MONTHS,RepeatUnit.YEARS)
        val names=listOf(tr("Không lặp"),tr("Mỗi giờ"),tr("Hàng ngày"),tr("Hàng tuần"),tr("Hàng tháng"),tr("Hàng năm"))
        ReferenceUi.sheet(this,tr("Lặp lại")) { content,close ->
            val choices=group(content)
            units.forEachIndexed { index,unit ->
                ReferenceUi.row(choices,names[index],if(draft.repeat==unit && (unit==RepeatUnit.NONE || draft.interval==1)) "✓" else "") {
                    mutate { it.copy(repeat=unit,interval=1,time=if(unit==RepeatUnit.HOURS) it.time ?: LocalTime.of(9,0) else it.time) };close()
                }
            }
            content.space(28)
            ReferenceUi.row(group(content),tr("Tùy chỉnh"),if(draft.repeat!=RepeatUnit.NONE && draft.interval>1) Countdown.repeatLabel(draft) else "") { close();customRepeatPicker() }
        }
    }
    private fun customRepeatPicker() {
        lateinit var interval:NumberPicker;lateinit var unit:NumberPicker;val units=RepeatUnit.entries.filter { it!=RepeatUnit.NONE }
        val dialog=ReferenceUi.sheet(this,tr("Lặp tùy chỉnh")) { content,_ ->
            val card=group(content);val summary=ReferenceUi.row(card,tr("Mỗi"),"");val wheels=LinearLayout(this).apply { gravity=Gravity.CENTER }
            interval=NumberPicker(this).apply { minValue=1;maxValue=999;value=draft.interval;wrapSelectorWheel=false;contentDescription=tr("Khoảng lặp");descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS;if(Build.VERSION.SDK_INT>=29) textColor=Color.WHITE }
            unit=NumberPicker(this).apply { minValue=0;maxValue=units.lastIndex;displayedValues=units.map { it.label.lowercase(Locale.ROOT) }.toTypedArray();value=units.indexOf(draft.repeat).coerceAtLeast(0);wrapSelectorWheel=false;contentDescription=tr("Đơn vị lặp");descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS;if(Build.VERSION.SDK_INT>=29) textColor=Color.WHITE }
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
        var custom=working.display in setOf(DisplayMode.CUSTOM, DisplayMode.WEEKS, DisplayMode.MONTHS, DisplayMode.YEARS)
        var live=working.display==DisplayMode.LIVE
        lateinit var unitGroup:LinearLayout;lateinit var sample:TextView;lateinit var customToggle:Switch
        val dialog=ReferenceUi.sheet(this,tr("Định dạng")) { content,_ ->
            fun updateSample() {
                val event=working.copy(display=if(live) DisplayMode.LIVE else if(custom) DisplayMode.CUSTOM else store.inheritedDisplay(),units=if(custom) selected.toSet() else store.defaults().units)
                sample.text=tr("Xem trước cho “%s”:\n%s → %s",event.title.ifBlank { tr("Sự kiện mới") },Countdown.formatDate(event.date),Countdown.components(event).joinToString(" ") { "${it.text} ${it.label}" })
            }
            customToggle=ReferenceUi.toggle(group(content),tr("Đơn vị tùy chỉnh"),custom) { enabled -> custom=enabled;unitGroup.visibility=if(enabled) View.VISIBLE else View.GONE;updateSample() }
            ReferenceUi.help(content,tr("Chọn các đơn vị được dùng riêng cho sự kiện này. Ngày được dùng khi không chọn đơn vị lớn hơn."))
            content.space(20);unitGroup=group(content)
            listOf(CountUnit.WEEKS,CountUnit.MONTHS,CountUnit.YEARS).forEach { countUnit -> ReferenceUi.toggle(unitGroup,countUnit.label.replaceFirstChar { it.titlecase() },countUnit in selected) { enabled -> if(enabled) selected.add(countUnit) else selected.remove(countUnit);updateSample() } }
            unitGroup.visibility=if(custom) View.VISIBLE else View.GONE
            content.space(16);ReferenceUi.toggle(group(content),tr("Đồng hồ trực tiếp"),live) { enabled -> live=enabled;updateSample() }
            val extras=group(content)
            listOf(CountUnit.DAYS,CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS).forEach { countUnit -> ReferenceUi.toggle(extras,countUnit.label.replaceFirstChar { it.titlecase() },countUnit in selected) { enabled -> if(enabled) selected.add(countUnit) else selected.remove(countUnit);custom=true;customToggle.isChecked=true;updateSample() } }
            ReferenceUi.help(content,tr("Giờ, phút và giây dùng thời gian thực. Widget được cập nhật theo lịch Android; bản xem trước chạy trực tiếp khi màn hình này mở."))
            content.space(16);val dates=group(content)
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
        val dialog=ReferenceUi.sheet(this,tr("Điều chỉnh bộ đếm")) { content,_ ->
            ReferenceUi.section(content,tr("Loại các thứ trong tuần"))
            val presets=group(content);val buttons=mutableListOf<Pair<ReferenceRow,Set<Int>>>()
            fun update() { buttons.forEach { (button,set) -> button.text=button.text.toString().substringBefore('\n')+"\n"+if(days==set) "✓" else "" } }
            listOf(tr("Không loại trừ") to emptySet(),tr("Bỏ cuối tuần (Thứ sáu – CN)") to setOf(5,6,7),tr("Bỏ cuối tuần (Thứ bảy – CN)") to setOf(6,7),tr("Bỏ Chủ nhật") to setOf(7)).forEach { (name,set) -> buttons.add(ReferenceUi.row(presets,name) { days=set.toMutableSet();update() } to set) };update()
            ReferenceUi.row(presets,tr("Chọn từng thứ")) { ReferenceUi.multiChoices(this,tr("Loại các thứ"),listOf(tr("Thứ hai"),tr("Thứ ba"),tr("Thứ tư"),tr("Thứ năm"),tr("Thứ sáu"),tr("Thứ bảy"),tr("Chủ nhật")),BooleanArray(7) { it+1 in days }) { selected -> days=(1..7).filter { selected[it-1] }.toMutableSet();update() } }
            ReferenceUi.help(content,tr("Các ngày được chọn sẽ không tính vào số ngày và tuần của bộ đếm."))
            content.space(ReferenceUi.GROUP_GAP.toInt());ReferenceUi.section(content,tr("Loại các ngày cụ thể"))
            val datesRow=ReferenceUi.row(group(content),tr("Chọn ngày"),tr("%s ngày",dates.size))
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
            val results=group(content);val zones=ZoneId.getAvailableZoneIds().sorted()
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
        val fillR=if(isSelected) r-5*d else r-d
        // Opaque base colour: the paint's alpha from the last stroke would otherwise fade the gradient.
        paint.style=Paint.Style.FILL;paint.color=Color.BLACK
        clip.reset();clip.addCircle(width/2f,height/2f,fillR,Path.Direction.CW)
        canvas.save();canvas.clipPath(clip)
        if(isDawnStamp) DawnArt.drawStamp(canvas,width.toFloat(),height.toFloat(),lowTier=true,readabilityScrim=false)
        else WidgetRenderer.drawBackground(canvas,paint,width.toFloat(),height.toFloat(),startColor,endColor,gradientStyle)
        canvas.restore()
        if(isSelected) { paint.style=Paint.Style.STROKE;paint.strokeWidth=2.2f*d;paint.color=Color.WHITE;canvas.drawCircle(width/2f,height/2f,r-1.6f*d,paint) }
        if(isPressed) { paint.style=Paint.Style.FILL;paint.color=Color.argb(45,255,255,255);canvas.drawCircle(width/2f,height/2f,r-d,paint) }
        // Hairline so near-black swatches (Đêm, Than chì, Bình minh) still read on the dark card.
        if(!isSelected && (isDawnStamp || (Color.luminance(startColor)<.06f && Color.luminance(endColor)<.06f))) { paint.style=Paint.Style.STROKE;paint.strokeWidth=d;paint.color=Color.argb(60,255,255,255);canvas.drawCircle(width/2f,height/2f,r-1.5f*d,paint) }
    }
}
private class PatternTile(context:android.content.Context,private val pattern:Int):Button(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    init { background=null;stateListAnimator=null;setPadding(0,0,0,0);minimumWidth=0;minimumHeight=0;minWidth=0;minHeight=0 }
    override fun onDraw(canvas:Canvas) {
        val d=resources.displayMetrics.density;canvas.save();canvas.scale(d,d);val w=width/d;val h=height/d
        paint.style=Paint.Style.FILL;paint.color=Color.rgb(28,28,30);canvas.drawRoundRect(0f,0f,w,h,6f,6f,paint)
        paint.color=if(isSelected) ReferenceUi.ACCENT else Color.rgb(85,85,89);paint.strokeWidth=2.4f
        if(pattern==0) { paint.style=Paint.Style.STROKE;canvas.drawCircle(w/2,h/2,10f,paint);canvas.drawLine(8f,h-8f,w-8f,8f,paint) }
        else {
            // Same shapes as the widget, at half scale so a 34 dp tile shows several repeats.
            canvas.save();canvas.clipRect(0f,0f,w,h);canvas.scale(.5f,.5f);paint.style=Paint.Style.FILL
            WidgetRenderer.drawPattern(canvas,w*2,h*2,pattern,paint);canvas.restore()
        }
        if(isSelected) { paint.style=Paint.Style.STROKE;paint.strokeWidth=1.5f;paint.color=ReferenceUi.ACCENT;canvas.drawRoundRect(1f,1f,w-1,h-1,5f,5f,paint) };canvas.restore()
    }
}
