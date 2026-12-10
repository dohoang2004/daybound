package vn.ngayden.countdown

import android.Manifest
import android.app.*
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.*
import java.time.*

class MainActivity:Screen() {
    companion object {
        const val ACTION_WIDGET_SETTINGS="vn.ngayden.countdown.WIDGET_SETTINGS"
    }
    private lateinit var store:EventStore
    private var query=""
    private var openRow:SwipeEventRow?=null
    private var activeSurface=""
    private val mainSheets=mutableListOf<Pair<String,Dialog>>()
    private var widgetsRefresh:Pair<Dialog,()->Unit>?=null
    private var restoreSurface=""
    private var justCreated=false
    private var contextWidgetId=AppWidgetManager.INVALID_APPWIDGET_ID
    private var importStart=LocalDate.now()
    private var importEnd=LocalDate.now().plusYears(1)
    private var importCalendars:Set<Long>?=null
    private val importSelection=mutableSetOf<String>()
    private fun widgetIdFrom(intent:Intent?):Int {
        if(intent==null) return AppWidgetManager.INVALID_APPWIDGET_ID
        val extra=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
        if(extra!=AppWidgetManager.INVALID_APPWIDGET_ID) return extra
        val data=intent.data
        return if(data?.scheme=="ngayden" && data.host=="widget") data.pathSegments.firstOrNull()?.toIntOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID else AppWidgetManager.INVALID_APPWIDGET_ID
    }
    private fun isWidgetEventsIntent(intent:Intent?):Boolean {
        val data=intent?.data ?: return false
        return data.scheme=="ngayden" && data.host=="widget" && data.pathSegments.getOrNull(1)=="events"
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state);store=EventStore(this)
        query=state?.getString("query") ?: ""
        importStart=state?.getString("import_start")?.let { LocalDate.parse(it) } ?: LocalDate.now()
        importEnd=state?.getString("import_end")?.let { LocalDate.parse(it) } ?: LocalDate.now().plusYears(1)
        importCalendars=state?.getLongArray("import_calendars")?.toSet()
        importSelection.addAll(state?.getStringArrayList("import_selection") ?: emptyList())
        restoreSurface=state?.getString("surface") ?: ""
        contextWidgetId=state?.getInt("context_widget_id",AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if(state==null) {
            val eventId=intent.getLongExtra("event_id",0)
            when {
                intent.action==ACTION_WIDGET_SETTINGS -> { restoreSurface="widgets";intent.action=null }
                eventId!=0L -> editor(eventId,widgetIdFrom(intent))
                isWidgetEventsIntent(intent) -> contextWidgetId=widgetIdFrom(intent)
            }
        }
        showHome();ReferenceUi.arrive(this);justCreated=true
        window.decorView.post {
            if(!isDestroyed && !isFinishing) {
                WidgetEngine.refreshAll(this,"Mở ứng dụng")
                ReminderScheduler.reschedule(this)
            }
        }
    }
    override fun onResume() {
        super.onResume()
        if(::store.isInitialized) {
            if(justCreated) justCreated=false
            else {
                showHome()
                window.decorView.post { if(!isDestroyed && !isFinishing) ReminderScheduler.reschedule(this) }
            }
            widgetsRefresh?.let { (dialog,refresh) -> if(dialog.isShowing) refresh() else widgetsRefresh=null }
            if(intent.getBooleanExtra("open_import_calendar",false)) { intent.removeExtra("open_import_calendar");requestCalendarImport() }
            else when(restoreSurface.also { restoreSurface="" }) { "settings" -> showSettings();"defaults" -> showDefaults();"archive" -> showArchive();"widgets" -> showWidgets();"import" -> requestCalendarImport() }
        }
    }
    private var leftByUser=false
    // Leaving with Home/Recents means the next visit starts fresh on the event list, not on the sheet left open.
    override fun onUserLeaveHint() { super.onUserLeaveHint();leftByUser=true }
    override fun onRestart() {
        super.onRestart()
        if(leftByUser) { leftByUser=false;restoreSurface="";contextWidgetId=AppWidgetManager.INVALID_APPWIDGET_ID;openRow?.close();ReferenceUi.lastMenu?.dismiss();ReferenceUi.closeSheets() }
    }
    override fun onSaveInstanceState(out:Bundle) {
        out.putString("query",query);out.putString("surface",activeSurface)
        out.putInt("context_widget_id",contextWidgetId)
        out.putString("import_start",importStart.toString());out.putString("import_end",importEnd.toString())
        importCalendars?.let { out.putLongArray("import_calendars",it.toLongArray()) }
        out.putStringArrayList("import_selection",ArrayList(importSelection));super.onSaveInstanceState(out)
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent);setIntent(intent)
        val eventId=intent.getLongExtra("event_id",0)
        when {
            intent.action==ACTION_WIDGET_SETTINGS -> {
                intent.action=null;contextWidgetId=AppWidgetManager.INVALID_APPWIDGET_ID;showHome()
                if(widgetsRefresh?.first?.isShowing!=true) showWidgets()
            }
            eventId!=0L -> editor(eventId,widgetIdFrom(intent))
            isWidgetEventsIntent(intent) -> { contextWidgetId=widgetIdFrom(intent);showHome() }
        }
    }
    override fun dispatchTouchEvent(event:MotionEvent):Boolean {
        if(event.actionMasked==MotionEvent.ACTION_DOWN) openRow?.let { row ->
            val bounds=Rect()
            if(row.isRevealed && row.getGlobalVisibleRect(bounds) && !bounds.contains(event.rawX.toInt(),event.rawY.toInt())) row.close()
        }
        return super.dispatchTouchEvent(event)
    }
    override fun onDestroy() { widgetsRefresh=null;mainSheets.toList().forEach { it.second.setOnDismissListener(null);it.second.dismiss() };mainSheets.clear();super.onDestroy() }
    private fun addChooser(anchor:View) { ReferenceUi.menu(this,anchor,listOf(
        ReferenceUi.Action(tr("Nhập sự kiện"),Color.WHITE) { ReferenceUi.menu(this,anchor,listOf(
            ReferenceUi.Action(tr("Từ file / ảnh QR"),Color.WHITE) { startActivity(Intent(this,EventEditorActivity::class.java).putExtra("pick_import",true)) },
            ReferenceUi.Action(tr("Từ lịch Android"),Color.WHITE) { requestCalendarImport() })) },
        ReferenceUi.Action(tr("Thêm sự kiện"),Color.WHITE) { editor() })) }
    private fun editor(id:Long=0,widgetId:Int=AppWidgetManager.INVALID_APPWIDGET_ID) {
        ReferenceUi.hideKeyboard(this);openRow?.close()
        val launch=Intent(this,EventEditorActivity::class.java).putExtra("event_id",id)
        if(widgetId!=AppWidgetManager.INVALID_APPWIDGET_ID) launch.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId)
        startActivity(launch)
    }
    private fun showHome() {
        window.decorView.background=ReferenceUi.windowBackground()
        val circleBg=ReferenceUi.CONTROL
        val circleBorder=if(ReferenceUi.theme==AppTheme.DAWN) DawnArt.CARD_STROKE else Color.argb(28,255,255,255)
        val gearTint=Color.WHITE
        val container=FrameLayout(this).apply { setBackgroundColor(bg) }
        container.setOnClickListener { openRow?.close();ReferenceUi.hideKeyboard(this) }
        val root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16),dp(12),dp(16),dp(12))
            tag="home_focus_sink"
            isFocusableInTouchMode=true
        }
        container.addView(root,FrameLayout.LayoutParams(-1,-1))
        if(Build.VERSION.SDK_INT>=30) {
            container.setOnApplyWindowInsetsListener { v,insets ->
                val bars=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom)
                insets
            }
        } else container.fitsSystemWindows=true

        val top=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        top.addView(CircleAction(this,"•••",circleBg,Color.WHITE,circleBorder).apply {
            text="Menu";setOnClickListener {
                ReferenceUi.press(this)
                ReferenceUi.hideKeyboard(this@MainActivity);openRow?.close()
                ReferenceUi.menu(this@MainActivity,this,listOf(
                    ReferenceUi.Action(tr("Theo ngày")+if(!store.sortByName()) "\n✓" else "") { store.setSortByName(false);showHome() },
                    ReferenceUi.Action(tr("Theo tên")+if(store.sortByName()) "\n✓" else "") { store.setSortByName(true);showHome() },
                    ReferenceUi.Action(tr("Lưu trữ")) { showArchive() },ReferenceUi.Action("Widget") { showWidgets() }
                ))
            }
        },LinearLayout.LayoutParams(dp(44),dp(44)))
        top.addView(View(this).apply { contentDescription=tr("Daybound") },LinearLayout.LayoutParams(0,1,1f))
        top.addView(CircleAction(this,"⚙",circleBg,gearTint,circleBorder).apply { text=tr("Cài đặt");setOnClickListener { showSettings() } },LinearLayout.LayoutParams(dp(44),dp(44)))
        root.addView(top);root.space(18)
        val isDawn=ReferenceUi.theme==AppTheme.DAWN
        var countMeta:TextView?=null
        if(isDawn) {
            val headerRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM;setPadding(dp(4),0,dp(4),0) }
            headerRow.addView(text(tr("Sự kiện của bạn"),28f,bold=true).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END },LinearLayout.LayoutParams(0,-2,1f))
            countMeta=text("",10.5f,muted).apply { letterSpacing=0.14f;maxLines=1;setPadding(dp(8),0,0,dp(4)) }
            headerRow.addView(countMeta,LinearLayout.LayoutParams(-2,-2))
            root.addView(headerRow);root.space(14)
        } else {
            root.addView(text(tr("Sự kiện của bạn"),32f,bold=true).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END;setPadding(dp(4),0,0,0) });root.space(18)
        }

        val scroll=ScrollView(this).apply { isVerticalScrollBarEnabled=false;overScrollMode=View.OVER_SCROLL_IF_CONTENT_SCROLLS;clipToPadding=false;setPadding(0,0,0,dp(10)) }
        val scrollBody=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        if(contextWidgetId!=AppWidgetManager.INVALID_APPWIDGET_ID) {
            val wid=contextWidgetId
            val banner=ReferenceUi.group(scrollBody)
            ReferenceUi.row(banner,tr("Cài đặt widget này"),icon="⚙",color=accent) {
                startActivity(Intent(this,WidgetConfigureActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,wid))
            }.apply { tag="widget_settings_banner" }
        }
        // Rows paint the card colour themselves (they must cover their swipe actions); the list only rounds the corners.
        val list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;background=shape(Color.TRANSPARENT,12);clipToOutline=!isDawn;clipChildren=!isDawn;clipToPadding=!isDawn }
        scrollBody.addView(list,LinearLayout.LayoutParams(-1,-2))
        scroll.addView(scrollBody,FrameLayout.LayoutParams(-1,-2));root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))

        val bottom=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(10),dp(8),dp(10),dp(2)) }
        val searchPill=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            background=GradientDrawable().apply { setColor(ReferenceUi.SURFACE);cornerRadius=dp(24).toFloat();setStroke(1,circleBorder) }
            setPadding(dp(16),0,dp(14),0)
        }
        searchPill.addView(SearchGlyphView(this,ReferenceUi.MUTED),LinearLayout.LayoutParams(dp(18),dp(18)).apply { marginEnd=dp(10) })
        val search=field(query,tr("Tìm kiếm sự kiện")).apply { background=null;setPadding(0,0,0,0);textSize=15.5f;imeOptions=EditorInfo.IME_ACTION_SEARCH }
        searchPill.addView(search,LinearLayout.LayoutParams(0,-1,1f))
        searchPill.setOnClickListener {
            search.requestFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        search.setOnFocusChangeListener { _,focused -> if(focused) openRow?.close() }
        search.setOnEditorActionListener { _,action,_ -> if(action==EditorInfo.IME_ACTION_SEARCH) { ReferenceUi.hideKeyboard(this);true } else false }
        bottom.addView(searchPill,LinearLayout.LayoutParams(0,dp(48),1f))
        bottom.addView(CircleAction(this,"+",ReferenceUi.SURFACE,Color.WHITE,circleBorder).apply { text=tr("＋  Thêm sự kiện");setOnClickListener { addChooser(it) } },LinearLayout.LayoutParams(dp(48),dp(48)).apply { marginStart=dp(12) });root.addView(bottom)
        setContentView(container);container.requestApplyInsets();root.requestFocus()

        var cachedEvents:List<Event>?=null
        fun populate(reload:Boolean=false) {
            openRow?.close(false);openRow=null;list.removeAllViews()
            val all=if(reload || cachedEvents==null) store.events().also { cachedEvents=it } else cachedEvents!!
            val filtered=all.filter { !store.isArchived(it) && (it.title.contains(query,true)||it.notes.contains(query,true)) }
            val events=if(store.sortByName()) filtered.sortedBy { it.title.lowercase(java.util.Locale.ROOT) } else Countdown.sorted(filtered)
            countMeta?.text=if(events.isEmpty()) "" else tr("%s sự kiện",events.size).uppercase(Lang.locale)
            if(events.isEmpty()) {
                list.foreground=null
                if(isDawn) {
                    val empty=LinearLayout(this).apply {
                        orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
                        setPadding(dp(20),dp(48),dp(20),dp(36))
                    }
                    empty.addView(DawnArt.PostmarkView(this),LinearLayout.LayoutParams(dp(240),dp(156)))
                    empty.addView(text(tr("Chưa có sự kiện. Chạm + để thêm."),14f,muted).apply {
                        gravity=Gravity.CENTER;setPadding(0,dp(18),0,0)
                    })
                    list.addView(empty,LinearLayout.LayoutParams(-1,-2))
                } else {
                    list.addView(text(tr("Chưa có sự kiện. Chạm + để thêm."),14f,muted).apply { setPadding(dp(20),dp(22),dp(20),dp(22)) })
                }
            } else if(isDawn) {
                list.foreground=null
                populateDawnAlbum(list,events) { populate(reload=true) }
            } else {
                list.foreground=null
                events.forEachIndexed { index,e ->
                    list.addView(eventRow(e,false) { populate(reload=true) },LinearLayout.LayoutParams(-1,-2))
                    if(index<events.lastIndex) divider(list)
                }
            }
        }
        populate(reload=true);search.addTextChangedListener(object:android.text.TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { query=s.toString();populate() }
            override fun afterTextChanged(s:android.text.Editable?) {}
        })
    }
    private fun populateDawnAlbum(parent:LinearLayout,events:List<Event>,changed:()->Unit) {
        val album=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            tag="dawn_stamp_album"
            clipChildren=false;clipToPadding=false
        }
        val hero=events.first()
        album.addView(
            DawnStampCard(this,hero,isHero=true,
                onTap={ editor(hero.id) },
                onLongPress={ anchor -> showStampMenu(anchor,hero,changed) }
            ).apply { tag="dawn_hero_stamp" },
            LinearLayout.LayoutParams(-1,dp(168))
        )
        val rest=events.drop(1)
        if(rest.isNotEmpty()) {
            val sectionRow=LinearLayout(this).apply {
                orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
                tag="dawn_upcoming_header"
                setPadding(dp(2),dp(16),dp(2),dp(10))
            }
            sectionRow.addView(DawnArt.StarGlyphView(this),LinearLayout.LayoutParams(dp(9),dp(9)).apply { marginEnd=dp(7) })
            sectionRow.addView(text(tr("SẮP TỚI"),10.5f,Color.rgb(166,166,176),bold=true).apply { letterSpacing=0.2f;maxLines=1 })
            sectionRow.addView(View(this).apply { setBackgroundColor(Color.argb(30,0xFF,0xF4,0xEA)) },
                LinearLayout.LayoutParams(0,dp(1).coerceAtLeast(1),1f).apply { marginStart=dp(10);marginEnd=dp(10) })
            sectionRow.addView(text(tr("%s sự kiện",rest.size),10.5f,Color.rgb(122,122,134)).apply { maxLines=1 })
            album.addView(sectionRow,LinearLayout.LayoutParams(-1,-2))

            val grid=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                tag="dawn_stamp_grid"
                clipChildren=false;clipToPadding=false
            }
            val gap=dp(8)
            // Compact rows (ring left, text right): square tiles showed only ~3 events per screen.
            rest.forEachIndexed { rowIdx,e ->
                val card=DawnStampCard(this,e,isHero=false,
                    onTap={ editor(e.id) },
                    onLongPress={ anchor -> showStampMenu(anchor,e,changed) }
                ).apply { tag="dawn_grid_stamp_${e.id}" }
                grid.addView(card,LinearLayout.LayoutParams(-1,-2).apply { if(rowIdx>0) topMargin=gap })
            }
            album.addView(grid,LinearLayout.LayoutParams(-1,-2))
        }
        parent.addView(album,LinearLayout.LayoutParams(-1,-2))
    }
    private fun showStampMenu(anchor:View,e:Event,changed:()->Unit) {
        ReferenceUi.press(anchor);ReferenceUi.hideKeyboard(this)
        ReferenceUi.menu(this,anchor,listOf(
            ReferenceUi.Action(tr("Chia sẻ"),Color.WHITE) { EventShare.show(this,e) },
            ReferenceUi.Action(tr("Lưu trữ"),Color.WHITE) { store.archive(e,true);eventsChanged("Lưu trữ");changed() },
            ReferenceUi.Action(tr("Xóa"),ReferenceUi.RED) { confirmDelete(e,false,changed) }
        ))
    }
    private fun divider(parent:LinearLayout) {
        parent.addView(View(this).apply { setBackgroundColor(ReferenceUi.SEPARATOR) },LinearLayout.LayoutParams(-1,(.5f*resources.displayMetrics.density).toInt().coerceAtLeast(1)).apply { marginStart=dp(16) })
    }
    private fun eventRow(e:Event,archived:Boolean,changed:()->Unit):SwipeEventRow {
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),dp(14),dp(15),dp(14));contentDescription=e.title }
        val labels=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        labels.addView(text(e.title,17f,bold=true).apply {
            maxLines=3;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2).toFloat(),1f)
            if(Build.VERSION.SDK_INT>=29) breakStrategy=android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY
        })
        if(e.showDate) {
            labels.space(5)
            val date=Countdown.displayDate(e)
            labels.addView(text((e.time?.let { it.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))+" " } ?: "")+date,14f,muted))
        }
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
        val count=Countdown.counter(e,seconds=false)
        val counterBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.END }
        val numberView=text(count.number,if(ReferenceUi.theme==AppTheme.DAWN) 24f else 21f,Color.WHITE,bold=ReferenceUi.theme!=AppTheme.DAWN).apply {
            fontFeatureSettings="tnum";maxLines=1;gravity=Gravity.END
            if(ReferenceUi.theme==AppTheme.DAWN) typeface=DawnArt.thinNumberTypeface
            ReferenceUi.applyAccentGradient(this,Color.WHITE)
        }
        counterBox.addView(numberView)
        val unitLabel=count.unit.substringBefore(" ·")
        if(unitLabel.isNotBlank()) {
            counterBox.addView(text(unitLabel,11.5f,muted).apply {
                maxLines=1;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.END
            },LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(2) })
        }
        row.addView(counterBox,LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(10) })
        val dotDrawable=if(WidgetRenderer.isDawnPalette(e)) GradientDrawable().apply { shape=GradientDrawable.OVAL;setColor(DawnArt.ACCENT_SOLID) }
            else { val colors=WidgetRenderer.colors(e);WidgetRenderer.gradientDrawable(colors.first,colors.second,e.gradientStyle,oval=true,mid=e.colorMid) }
        row.addView(View(this).apply { background=dotDrawable },LinearLayout.LayoutParams(dp(14),dp(14)).apply { marginStart=dp(10);marginEnd=dp(10) })
        row.addView(ChevronView(this,Color.rgb(108,108,114)),LinearLayout.LayoutParams(dp(10),dp(14)))
        lateinit var swipe:SwipeEventRow
        val gone={ ReferenceUi.collapse(swipe,changed) }
        val actions=mutableListOf(SwipeEventRow.Action(tr("Xóa"),"delete",Color.rgb(235,49,58)) { confirmDelete(e,archived,gone) })
        if(!archived) actions.add(SwipeEventRow.Action(tr("Chia sẻ"),"share",Color.rgb(239,128,32)) { ReferenceUi.hideKeyboard(this);EventShare.show(this,e) })
        actions.add(SwipeEventRow.Action(if(archived) tr("Khôi phục") else tr("Lưu trữ"),if(archived) "restore" else "archive",Color.rgb(65,96,146)) {
            store.archive(e,!archived);eventsChanged(if(archived) "Khôi phục" else "Lưu trữ");gone()
        })
        swipe=SwipeEventRow(this,row,actions,if(archived) ReferenceUi.ELEVATED else ReferenceUi.GROUP,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },onTap={ editor(e.id) })
        return swipe
    }
    private fun confirmDelete(e:Event,archived:Boolean,changed:()->Unit) {
        ReferenceUi.sheet(this,tr("Xóa “%s”?",e.title)) { body,close ->
            ReferenceUi.note(body,tr("Không thể hoàn tác việc xóa. Bạn có thể lưu trữ sự kiện để giữ lại dữ liệu."))
            val group=ReferenceUi.group(body)
            ReferenceUi.row(group,tr("Xóa"),icon="×",color=Color.rgb(255,69,58)) { store.delete(e.id);eventsChanged("Xóa");close();changed() }
            if(!archived) ReferenceUi.row(group,tr("Lưu trữ thay thế"),icon="▤",color=accent) { store.archive(e,true);eventsChanged("Lưu trữ");close();changed() }
            ReferenceUi.row(ReferenceUi.group(body),tr("Hủy"),color=Color.WHITE) { close() }
        }
    }
    private fun eventsChanged(reason:String) { WidgetEngine.refreshAll(this,reason);ReminderScheduler.reschedule(this) }
    private fun themedSheet(surface:String,title:String,applyOnBack:Boolean=true,build:(LinearLayout,()->Unit,(String,Boolean,()->Unit)->Unit)->Unit):Dialog {
        ReferenceUi.hideKeyboard(this);openRow?.close()
        var dialog:Dialog?=null
        var doneLabel:String?=null;var doneEnabled=true;var doneAction:(()->Unit)?=null
        val result=ReferenceUi.sheet(this,title) { body,close ->
            build(body,close) { label,enabled,action ->
                doneLabel=label;doneEnabled=enabled;doneAction=action
                dialog?.let { ReferenceUi.setDone(it,label,enabled,applyOnBack,action) }
            }
        }
        dialog=result
        if(doneLabel!=null) ReferenceUi.setDone(result,doneLabel!!,doneEnabled,applyOnBack,doneAction!!)
        mainSheets.add(surface to result);activeSurface=surface
        result.setOnDismissListener {
            mainSheets.removeAll { it.second===result }
            activeSurface=mainSheets.lastOrNull()?.first ?: ""
            showHome()
        }
        return result
    }
    private fun showArchive() {
        themedSheet("archive",tr("Đã lưu trữ")) { body,_,_ ->
            body.setOnClickListener { openRow?.close() }
            fun render() {
                openRow?.close(false);openRow=null;body.removeAllViews()
                val events=store.events().filter { store.isArchived(it) }
                val sorted=if(store.sortByName()) events.sortedBy { it.title.lowercase(java.util.Locale.ROOT) } else Countdown.sorted(events)
                if(sorted.isEmpty()) ReferenceUi.note(body,tr("Chưa có sự kiện đã lưu trữ."))
                else {
                    val group=ReferenceUi.group(body)
                    sorted.forEachIndexed { i,e -> group.addView(eventRow(e,true) { render();showHome() },LinearLayout.LayoutParams(-1,-2));if(i<sorted.lastIndex) divider(group) }
                }
                ReferenceUi.help(body,tr("Sự kiện đã lưu trữ được giữ lại và ẩn khỏi widget. Vuốt để khôi phục hoặc xóa."))
            }
            render()
        }
    }
    private fun showDefaults() {
        themedSheet("defaults",tr("Mặc định sự kiện")) { body,_,_ ->
            fun render() {
                body.removeAllViews()
                val defaults=store.defaults()
                val group=ReferenceUi.group(body)
                ReferenceUi.row(group,tr("Nhắc trước"),if(defaults.reminders.isEmpty()) tr("Không") else tr("%s mốc",defaults.reminders.size)) {
                    val offsets=listOf(0L,300L,900L,3600L,86400L,172800L,604800L,2592000L)
                    ReferenceUi.multiChoices(this,tr("Nhắc trước"),listOf(tr("Đúng thời điểm"),tr("5 phút"),tr("15 phút"),tr("1 giờ"),tr("1 ngày"),tr("2 ngày"),tr("1 tuần"),tr("30 ngày")),BooleanArray(offsets.size) { offsets[it] in store.defaults().reminders }) { selected ->
                        store.setDefaults(store.defaults().copy(reminders=offsets.filterIndexed { i,_ -> selected[i] }));render()
                    }
                }
                ReferenceUi.row(group,tr("Sau hạn mặc định"),defaults.after.label) {
                    ReferenceUi.choices(this,tr("Sau khi đến hạn"),AfterPolicy.entries.map { it.label },store.defaults().after.ordinal) { i ->
                        fun applyPolicy() { store.setDefaults(store.defaults().copy(after=AfterPolicy.entries[i]));render() }
                        if(AfterPolicy.entries[i]==AfterPolicy.DELETE) ReferenceUi.confirm(this,tr("Xóa sau hạn"),tr("Các sự kiện mới dùng mặc định này sẽ tự xóa sau khi đến hạn. Không thể hoàn tác."),tr("Dùng mặc định này"),true) { applyPolicy() } else applyPolicy()
                    }
                }
                ReferenceUi.row(group,tr("Thông điệp ngày đến"),tr(defaults.todayMessage)) {
                    ReferenceUi.input(this,tr("Thông điệp ngày đến"),store.defaults().todayMessage,tr("Hôm nay")) { value -> store.setDefaults(store.defaults().copy(todayMessage=value.ifBlank { tr("Hôm nay") }.take(40)));render() }
                }
                ReferenceUi.row(group,tr("Điều chỉnh đếm"),if(defaults.excludedWeekdays.isEmpty() && defaults.excludedDates.isEmpty()) tr("Không") else tr("%s thứ · %s ngày",defaults.excludedWeekdays.size,defaults.excludedDates.size)) { showDefaultModifiers { render() } }
                val selected=defaultUnits(defaults)
                ReferenceUi.row(group,tr("Đơn vị mặc định"),if(defaults.display==DisplayMode.AUTO) DisplayMode.AUTO.label else selected.joinToString(" + ") { it.label }) {
                    ReferenceUi.multiChoices(this,tr("Đơn vị mặc định"),CountUnit.entries.map { it.label },BooleanArray(CountUnit.entries.size) { CountUnit.entries[it] in defaultUnits(store.defaults()) }) { checked ->
                        val units=CountUnit.entries.filterIndexed { i,_ -> checked[i] }.toSet().ifEmpty { setOf(CountUnit.DAYS) }
                        store.setDefaults(store.defaults().copy(display=DisplayMode.CUSTOM,units=units));render()
                    }
                }
                ReferenceUi.row(group,tr("Định dạng ngày"),defaults.dateStyle.label) {
                    ReferenceUi.choices(this,tr("Định dạng ngày"),DateStyle.entries.map { it.label },store.defaults().dateStyle.ordinal) { i -> store.setDefaults(store.defaults().copy(dateStyle=DateStyle.entries[i]));render() }
                }
                val toggles=ReferenceUi.group(body)
                ReferenceUi.toggle(toggles,tr("Hiển thị ngày"),defaults.showDate) { store.setDefaults(store.defaults().copy(showDate=it)) }
                ReferenceUi.toggle(toggles,tr("Thông báo mặc định"),defaults.notify) { store.setDefaults(store.defaults().copy(notify=it)) }
                ReferenceUi.help(body,tr("Các thay đổi này áp dụng cho sự kiện tạo mới."))
                ReferenceUi.row(ReferenceUi.group(body),tr("Đặt lại mặc định"),color=accent) {
                    ReferenceUi.confirm(this,tr("Đặt lại mặc định?"),tr("Sự kiện đang có được giữ nguyên."),tr("Đặt lại"),false) { store.setDefaults(Event(0,tr("Mặc định"),LocalDate.now().plusDays(14)));render() }
                }
            }
            render()
        }
    }
    private fun defaultUnits(e:Event):Set<CountUnit> = if(e.units.isNotEmpty()) e.units else when(e.display) {
        DisplayMode.WEEKS -> setOf(CountUnit.WEEKS,CountUnit.DAYS)
        DisplayMode.MONTHS -> setOf(CountUnit.MONTHS,CountUnit.DAYS)
        DisplayMode.YEARS -> setOf(CountUnit.YEARS,CountUnit.MONTHS,CountUnit.DAYS)
        DisplayMode.LIVE -> setOf(CountUnit.DAYS,CountUnit.HOURS,CountUnit.MINUTES,CountUnit.SECONDS)
        else -> setOf(CountUnit.DAYS)
    }
    private fun showDefaultModifiers(changed:()->Unit) {
        ReferenceUi.sheet(this,tr("Điều chỉnh đếm")) { body,_ ->
            fun render() {
                body.removeAllViews()
                val defaults=store.defaults()
                val group=ReferenceUi.group(body)
                ReferenceUi.row(group,tr("Loại trừ các thứ"),if(defaults.excludedWeekdays.isEmpty()) tr("Không") else tr("%s thứ",defaults.excludedWeekdays.size)) {
                    ReferenceUi.multiChoices(this,tr("Loại trừ các thứ"),listOf(tr("Thứ Hai"),tr("Thứ Ba"),tr("Thứ Tư"),tr("Thứ Năm"),tr("Thứ Sáu"),tr("Thứ Bảy"),tr("Chủ nhật")),BooleanArray(7) { it+1 in store.defaults().excludedWeekdays }) { selected ->
                        store.setDefaults(store.defaults().copy(excludedWeekdays=(1..7).filter { selected[it-1] }.toSet()));render();changed()
                    }
                }
                ReferenceUi.help(body,tr("Ngày bị loại trừ không được tính trong số ngày đếm."))
                val dates=ReferenceUi.group(body)
                defaults.excludedDates.sorted().forEach { date -> ReferenceUi.row(dates,Countdown.formatDate(date),tr("Xóa"),color=Color.rgb(255,69,58)) {
                    store.setDefaults(store.defaults().copy(excludedDates=store.defaults().excludedDates-date));render();changed()
                } }
                ReferenceUi.row(dates,tr("Thêm ngày"),icon="+",color=accent) {
                    ReferenceUi.date(this,tr("Loại trừ ngày"),LocalDate.now()) { date -> store.setDefaults(store.defaults().copy(excludedDates=store.defaults().excludedDates+date));render();changed() }
                }
            }
            render()
        }
    }
    private fun requestCalendarImport() {
        ReferenceUi.hideKeyboard(this)
        if(checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED) importCalendar()
        else requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR),81)
    }
    private fun openCalendarSelection(sources:List<CalendarImport.Source>) {
        if(importCalendars==null) importCalendars=sources.map { it.id }.toSet()
        importCalendars=importCalendars!!.intersect(sources.map { it.id }.toSet())
        var candidates=CalendarImport.read(contentResolver,importStart,importEnd,importCalendars!!,store.events())
        themedSheet("import",tr("Nhập từ lịch"),applyOnBack=false) { body,close,done ->
            fun updateDone() {
                val selected=candidates.filter { it.key in importSelection }
                done(if(selected.isEmpty()) tr("Nhập") else tr("Nhập (%s)",selected.size),selected.isNotEmpty()) {
                    runCatching {
                        val fresh=CalendarImport.unique(selected,store.events())
                        fresh.forEach { store.save(it.event) };importSelection.clear();eventsChanged("Nhập lịch");close();showHome()
                        Toast.makeText(this,tr("Đã nhập %s mốc",fresh.size),Toast.LENGTH_LONG).show()
                    }.onFailure { error(it) }
                }
            }
            fun render(reload:Boolean=false) {
                if(reload) candidates=CalendarImport.read(contentResolver,importStart,importEnd,importCalendars!!,store.events())
                importSelection.retainAll(candidates.map { it.key }.toSet())
                body.removeAllViews()
                val range=ReferenceUi.group(body)
                ReferenceUi.row(range,tr("Lịch đã chọn"),"${importCalendars!!.size}/${sources.size}","▦",accent) {
                    ReferenceUi.multiChoices(this,tr("Chọn lịch"),sources.map { it.label },BooleanArray(sources.size) { sources[it].id in importCalendars!! }) { checked ->
                        importCalendars=sources.filterIndexed { i,_ -> checked[i] }.map { it.id }.toSet();runCatching { render(true) }.onFailure { error(it) }
                    }
                }
                ReferenceUi.row(range,tr("Ngày bắt đầu"),Countdown.formatDate(importStart),"▦",accent) {
                    ReferenceUi.date(this,tr("Ngày bắt đầu"),importStart) { date -> importStart=date;if(importEnd<date) importEnd=date;runCatching { render(true) }.onFailure { error(it) } }
                }
                ReferenceUi.row(range,tr("Ngày kết thúc"),Countdown.formatDate(importEnd),"▦",accent) {
                    ReferenceUi.date(this,tr("Ngày kết thúc"),importEnd) { date -> importEnd=date;if(importStart>date) importStart=date;runCatching { render(true) }.onFailure { error(it) } }
                }
                ReferenceUi.help(body,tr("Các mốc trùng hoặc đã có trong Daybound được bỏ qua. Mỗi lần lặp được nhập thành một sự kiện riêng."))
                if(candidates.isEmpty()) ReferenceUi.note(body,if(sources.isEmpty()) tr("Không tìm thấy lịch có thể đọc trên thiết bị.") else tr("Không có mốc mới trong khoảng ngày này. Hãy chọn lịch hoặc thay đổi ngày."))
                else {
                    val chooseAll=ReferenceUi.group(body)
                    ReferenceUi.row(chooseAll,if(candidates.all { it.key in importSelection }) tr("Bỏ chọn tất cả") else tr("Chọn tất cả"),tr("%s mốc",candidates.size),color=accent) {
                        if(candidates.all { it.key in importSelection }) importSelection.clear() else importSelection.addAll(candidates.map { it.key });render()
                    }
                    val group=ReferenceUi.group(body)
                    candidates.forEach { candidate ->
                        val e=candidate.event
                        val check=CheckBox(this).apply {
                            text=e.title+"\n"+Countdown.eventDate(e);textSize=15f;setTextColor(Color.WHITE)
                            buttonTintList=android.content.res.ColorStateList.valueOf(accent)
                            isChecked=candidate.key in importSelection;minHeight=dp(58);setPadding(dp(12),dp(10),dp(14),dp(10))
                            setOnCheckedChangeListener { _,checked -> if(checked) importSelection.add(candidate.key) else importSelection.remove(candidate.key);updateDone() }
                        }
                        if(group.childCount>0) divider(group)
                        group.addView(check,LinearLayout.LayoutParams(-1,-2))
                    }
                    if(candidates.size==500) ReferenceUi.note(body,tr("Hiển thị tối đa 500 mốc mới. Thu hẹp khoảng ngày để chọn dễ hơn."))
                }
                updateDone()
            }
            render()
        }
    }
    private fun showWidgets() {
        lateinit var render:()->Unit
        val dialog=themedSheet("widgets",tr("Widget của bạn")) { body,_,_ ->
            render={
                body.removeAllViews()
                ReferenceUi.row(ReferenceUi.group(body),tr("Thêm widget"),icon="+",color=accent) {
                    ReferenceUi.choices(this,tr("Chọn kích thước"),WidgetPreset.entries.map { it.label }) { i ->
                        val manager=android.appwidget.AppWidgetManager.getInstance(this)
                        if(manager.isRequestPinAppWidgetSupported) manager.requestPinAppWidget(ComponentName(this,WidgetPreset.entries[i].provider),null,null)
                        else help()
                    }
                }
                val widgets=WidgetEngine.active(this)
                if(widgets.isEmpty()) ReferenceUi.note(body,tr("Chưa có widget. Thêm widget hoặc chọn Daybound trong bộ chọn Tiện ích trên màn hình chính."))
                else {
                    ReferenceUi.section(body,tr("Widget đang dùng"))
                    val group=ReferenceUi.group(body)
                    val visibleEvents=store.events().filter { Countdown.visible(it) }
                    widgets.forEachIndexed { index,(preset,id) ->
                        if(index>0) divider(group)
                        group.addView(widgetRow(preset,id,visibleEvents),LinearLayout.LayoutParams(-1,-2))
                    }
                }
                val tools=ReferenceUi.group(body)
                ReferenceUi.row(tools,tr("Hướng dẫn thêm widget"),icon="?",color=accent) { help() }
                ReferenceUi.row(tools,tr("Làm mới tất cả"),icon="↻",color=accent) { WidgetEngine.refreshAll(this,"Làm mới thủ công");render();Toast.makeText(this,tr("Đã làm mới widget"),Toast.LENGTH_SHORT).show() }
            }
            render()
        }
        widgetsRefresh=dialog to render
    }
    private fun widgetRow(preset:WidgetPreset,id:Int,visibleEvents:List<Event>):View {
        val config=store.config(id)
        val events=store.selectedEvents(id,visibleEvents)
        val size=WidgetEngine.currentSize(this,id,preset)
        val plan=WidgetRenderer.plan(events,size.width,size.height,config,this)
        val title=WidgetEngine.sizeLabel(size)
        val detail="${plan.style.label} · ${if(config.ids.isEmpty()) tr("Tất cả") else tr("%s sự kiện",config.ids.size)}"
        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(14),dp(12),dp(15),dp(12))
            tag="widget_item_$id";contentDescription="$title, $detail"
            isClickable=true;isFocusable=true
            setOnClickListener {
                ReferenceUi.press(it)
                startActivity(Intent(this@MainActivity,WidgetConfigureActivity::class.java)
                    .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID,id))
            }
        }
        val thumbHost=FrameLayout(this).apply {
            val translucent=config.theme==WidgetTheme.GLASS || (config.theme in setOf(WidgetTheme.DARK,WidgetTheme.LIGHT,WidgetTheme.GRAY,WidgetTheme.CUSTOM) && config.bgOpacity<100)
            if(translucent) {
                setPadding(dp(4),dp(4),dp(4),dp(4))
                background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(64,98,170),Color.rgb(150,84,140),Color.rgb(226,148,96))).apply { cornerRadius=dp(10).toFloat() }
            }
        }
        val thumb=ImageView(this).apply {
            scaleType=ImageView.ScaleType.FIT_CENTER;tag="widget_thumb_$id"
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            post {
                if(!isDestroyed && !isFinishing) {
                    setImageBitmap(WidgetRenderer.render(events,size.width,size.height,config,this@MainActivity,maxPixels=60000))
                }
            }
        }
        thumbHost.addView(thumb,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
        row.addView(thumbHost,LinearLayout.LayoutParams(dp(76),dp(58)).apply { marginEnd=dp(14) })
        val labels=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        labels.addView(text(title,16f,bold=true).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END })
        labels.space(3)
        labels.addView(text(detail,13.5f,muted).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END })
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
        row.addView(ChevronView(this,Color.rgb(108,108,114)),LinearLayout.LayoutParams(dp(10),dp(14)).apply { marginStart=dp(10) })
        return row
    }
    private fun help() {
        ReferenceUi.showMessage(this,tr("Widget trên OPPO"),
            tr("Để thêm widget, chụm hai ngón trên màn hình chính, mở Tiện ích rồi chọn Daybound.\n\n")+
                tr("Để chỉnh widget đã thêm, nhấn giữ widget rồi chọn Sửa tiện ích nếu launcher có mục này. ")+
                tr("Bạn cũng có thể mở Daybound → Menu → Widget hoặc bật Chạm để mở cài đặt widget."))
    }
    private fun showSettings() {
        themedSheet("settings",tr("Cài đặt")) { body,_,_ ->
            val appearance=ReferenceUi.group(body)
            ReferenceUi.row(appearance,tr("Mặc định cho sự kiện mới"),icon="⚙",color=accent) { showDefaults() }
            ReferenceUi.row(appearance,tr("Biểu tượng ứng dụng"),icon="▣") { AppAppearance.showIcons(this) }
            ReferenceUi.row(appearance,tr("Đã lưu trữ"),tr("%s sự kiện",store.events().count { store.isArchived(it) }),"▤",accent) { showArchive() }
            ReferenceUi.row(appearance,tr("Widget của bạn"),icon="▦",color=accent) { showWidgets() }
            val themeRow=ReferenceUi.row(appearance,tr("Nền widget mới"),store.defaultWidgetTheme().label,"◐")
            themeRow.setOnClickListener {
                val themes=WidgetTheme.entries
                val all=store.events()
                val sample=all.firstOrNull { Countdown.visible(it) } ?: all.firstOrNull()
                ReferenceUi.choices(this,tr("Nền widget mới"),themes.map { it.label },store.defaultWidgetTheme().ordinal,
                    preview={ index -> ReferenceUi.widgetThemePreview(this,themes[index],sample,store.glassLevel()) }) { index ->
                    store.setDefaultWidgetTheme(themes[index])
                    themeRow.text=tr("Nền widget mới\n%s",themes[index].label)
                }
            }
            ReferenceUi.section(body,tr("Giao diện"))
            val look=ReferenceUi.group(body)
            ReferenceUi.row(look,tr("Bộ Bình minh"),tr("Tất cả tuỳ chọn Bình minh"),if(ReferenceUi.theme==AppTheme.DAWN) "✦" else "◐") {
                store.applyDawnSet()
                WidgetEngine.refreshAll(this,"Áp bộ Bình minh")
                val eclipseIndex=AppAppearance.aliases.indexOf("LauncherEclipse")
                if(AppAppearance.selected(this)==eclipseIndex) {
                    Toast.makeText(this,tr("Đã áp Bộ Bình minh."),Toast.LENGTH_SHORT).show()
                    ReferenceUi.recreate(this)
                } else {
                    ReferenceUi.confirm(
                        this,
                        tr("Đổi biểu tượng sang Nhật thực?"),
                        tr("Đã áp Bộ Bình minh. Bạn có muốn đổi biểu tượng ứng dụng sang Nhật thực không?"),
                        tr("Đổi biểu tượng"),
                        destructive=false
                    ) {
                        AppAppearance.applyAlias(this,"LauncherEclipse")
                        Toast.makeText(this,tr("Đã đổi biểu tượng. Launcher có thể cần một lúc để cập nhật."),Toast.LENGTH_SHORT).show()
                    }.setOnDismissListener {
                        if(!isDestroyed && !isFinishing) ReferenceUi.recreate(this)
                    }
                }
            }
            ReferenceUi.row(look,tr("Giao diện app"),store.appTheme().label,"◐") {
                val themes=AppTheme.entries
                ReferenceUi.choices(this,tr("Giao diện app"),themes.map { it.label },store.appTheme().ordinal,
                    preview={ index -> ReferenceUi.appThemePreview(this,themes[index]) }) { index -> store.setAppTheme(themes[index]);ReferenceUi.recreate(this) }
            }
            if(store.appTheme()==AppTheme.GLASS) ReferenceUi.slider(look,tr("Độ mờ kính"),store.glassLevel()) { store.setGlassLevel(it);ReferenceUi.recreate(this) }
            ReferenceUi.row(look,tr("Màu nhấn"),ReferenceUi.ACCENTS.getOrElse(store.accentIndex()) { ReferenceUi.ACCENTS[0] }.first,"★") {
                val accents=ReferenceUi.ACCENTS
                ReferenceUi.choices(this,tr("Màu nhấn"),accents.map { it.first },store.accentIndex(),
                    preview={ index ->
                        val dot=if(index==ReferenceUi.DAWN_ACCENT_INDEX)
                            GradientDrawable(GradientDrawable.Orientation.TL_BR,DawnArt.ACCENT_GRADIENT).apply { shape=GradientDrawable.OVAL }
                        else GradientDrawable().apply { shape=GradientDrawable.OVAL;setColor(accents[index].second) }
                        android.graphics.drawable.InsetDrawable(dot,dp(8))
                    },
                    labelColor={ index -> accents[index].second }) { index -> store.setAccentIndex(index);WidgetEngine.refreshAll(this,"Đổi màu nhấn");ReferenceUi.recreate(this) }
            }
            // Language names stay in their own language, so either can be found.
            val languages=listOf("auto","vi","en");val languageNames=listOf(tr("Theo hệ thống"),"Tiếng Việt","English")
            val language=languages.indexOf(store.language()).coerceAtLeast(0)
            ReferenceUi.row(look,tr("Ngôn ngữ"),languageNames[language],"◎") {
                ReferenceUi.choices(this,tr("Ngôn ngữ"),languageNames,language) { index ->
                    store.setLanguage(languages[index]);Lang.load(this)
                    WidgetEngine.refreshAll(this,"Đổi ngôn ngữ");ReminderScheduler.reschedule(this);ReferenceUi.recreate(this)
                }
            }
            ReferenceUi.help(body,tr("Độ mờ kính áp dụng cho giao diện Kính mờ của app. Mỗi widget nền Kính mờ có mức riêng trong Cài đặt widget."))
            ReferenceUi.section(body,tr("Nhập và sao lưu"))
            val data=ReferenceUi.group(body)
            ReferenceUi.row(data,tr("Chọn các mốc trong lịch máy"),icon="▦",color=accent) { requestCalendarImport() }
            ReferenceUi.row(data,tr("Nhập bản sao lưu Daybound"),icon="↓",color=accent) {
                ReferenceUi.confirm(this,tr("Nhập bản sao lưu"),tr("Các sự kiện nhập được thêm thành bản mới; dữ liệu đang có được giữ lại."),tr("Chọn file"),false) {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="application/json";addCategory(Intent.CATEGORY_OPENABLE) },62)
                }
            }
            ReferenceUi.row(data,tr("Xuất tất cả sự kiện và ảnh"),icon="↑",color=accent) {
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply { type="application/json";addCategory(Intent.CATEGORY_OPENABLE);putExtra(Intent.EXTRA_TITLE,"NgayDen-${LocalDate.now()}.json") },61)
            }
            ReferenceUi.help(body,tr("Bản sao lưu giữ ghi chú và ảnh. Lịch được nhập thành sự kiện độc lập; lịch gốc không thay đổi."))
            ReferenceUi.section(body,tr("Thông báo"))
            val notifications=ReferenceUi.group(body)
            ReferenceUi.toggle(notifications,tr("Ưu tiên nhắc chính xác"),store.preciseReminders(),"♤") { enabled ->
            store.setPreciseReminders(enabled)
            if(enabled && Build.VERSION.SDK_INT>=31 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
                    ReferenceUi.confirm(this,tr("Báo thức và lời nhắc"),tr("Cho phép để app nhắc đúng thời điểm đã chọn. Nếu chưa cho phép, app dùng lịch gần đúng của hệ thống."),tr("Mở cài đặt"),false) {
                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:$packageName")))
                    }
            };ReminderScheduler.reschedule(this)
            }
            ReferenceUi.row(notifications,tr("Cài đặt thông báo của app"),icon="♧",color=accent) { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName)) }
            ReferenceUi.section(body,tr("Thông tin"))
            val about=ReferenceUi.group(body)
            ReferenceUi.row(about,tr("Phiên bản"),packageManager.getPackageInfo(packageName,0).versionName.orEmpty(),"ⓘ")
            ReferenceUi.row(about,tr("Bản quyền và giấy phép"),icon="©",color=accent) { ReferenceUi.showMessage(this,tr("Bản quyền và giấy phép"),LICENSE_NOTE) }
        }
    }
    private val LICENSE_NOTE get()=tr("© 2026 dohoang2004. Bảo lưu mọi quyền. Bạn được tải và dùng app miễn phí. Không được sao chép, sửa đổi hay phát hành lại app hoặc mã nguồn khi chưa được phép.")+
        "\n\n"+tr("App dùng thư viện ZXing để tạo và đọc mã QR, © ZXing authors, theo Giấy phép Apache 2.0:")+"\nhttps://www.apache.org/licenses/LICENSE-2.0"
    private fun importCalendar() {
        runCatching { openCalendarSelection(CalendarImport.sources(contentResolver)) }.onFailure { error(it) }
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==81) {
            if(results.firstOrNull()==PackageManager.PERMISSION_GRANTED) importCalendar()
            else ReferenceUi.showMessage(this,tr("Nhập từ lịch"),tr("Cho phép đọc lịch để chọn sự kiện. Bạn có thể cấp quyền trong cài đặt ứng dụng rồi thử lại."))
        }
    }
    @Deprecated("Activity result compatibility")
    override fun onActivityResult(request:Int,result:Int,data:Intent?) {
        super.onActivityResult(request,result,data)
        if(result!=RESULT_OK || data?.data==null) return
        runCatching {
            when(request) {
                61 -> { BackupArchive.write(this,data.data!!);Toast.makeText(this,tr("Đã lưu bản sao lưu"),Toast.LENGTH_LONG).show() }
                62 -> { val n=BackupArchive.read(this,data.data!!);WidgetEngine.refreshAll(this,"Khôi phục dữ liệu");ReminderScheduler.reschedule(this);Toast.makeText(this,tr("Đã nhập %s sự kiện",n),Toast.LENGTH_LONG).show();showHome() }
            }
        }.onFailure { error(it) }
    }
    private fun error(e:Throwable) { ReferenceUi.showMessage(this,tr("Chưa thực hiện được"),e.localizedMessage ?: tr("Vui lòng thử lại.")) }
}

/** Smooth rounded "Đĩa lệch" card for the DAWN album home screen (full-width hero or 2-column grid tile). */
internal class DawnStampCard(
    context:Context,
    private val event:Event,
    private val isHero:Boolean,
    onTap:()->Unit,
    onLongPress:(View)->Unit
):FrameLayout(context) {
    private val d=resources.displayMetrics.density
    private fun dp(v:Float)=(v*d+.5f).toInt()
    private val pal=DawnArt.paletteFor(event)
    private val photo=if(event.photoEnabled && event.photo.isNotBlank() && event.photoAsBackground) PhotoStorage.bitmap(context,event.photo) else null
    private val dateText=Countdown.displayDate(event)
    private val copy=DawnArt.stampCounter(event)
    private val counterBox:LinearLayout
    private val numText:TextView
    private val unitText:TextView?
    private val pastText:TextView?
    private val infoBox:LinearLayout
    private val titleView:TextView
    internal var discCxPx=0f; private set
    internal var discCyPx=0f; private set
    internal var discRPx=0f; private set
    private var counterCenterXPx=0f
    private var counterCenterYPx=0f
    private var infoLeftPx=0
    private var infoTopPx=0

    init {
        setWillNotDraw(false)
        // Round corners via the GPU outline instead of canvas.clipPath, which re-rasterises a path mask every animated frame.
        outlineProvider=object:android.view.ViewOutlineProvider() {
            override fun getOutline(view:View,outline:android.graphics.Outline) {
                val r=(if(isHero) 24f else 22f)*d
                outline.setRoundRect(0,0,view.width,view.height,r)
            }
        }
        clipToOutline=true
        isClickable=true;isFocusable=true
        val descParts=listOfNotNull(
            event.title,
            listOf(copy.main,copy.unit,copy.pastBadge).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null },
            copy.todayNote.ifBlank { null }
        )
        contentDescription=descParts.joinToString(", ")
        setOnClickListener { ReferenceUi.press(this);onTap() }
        setOnLongClickListener { onLongPress(this);true }

        // Counter stacked inside the black eclipse disc: thin white number + small unit below.
        counterBox=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
            tag="dawn_stamp_counter"
        }
        numText=TextView(context).apply {
            tag="dawn_stamp_num"
            text=copy.main
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,(if(isHero) 54f else 28f)*d)
            setTextColor(Color.WHITE)
            typeface=DawnArt.thinNumberTypeface
            gravity=Gravity.CENTER
            includeFontPadding=false;maxLines=1
            fontFeatureSettings="tnum";letterSpacing=-0.035f
        }
        counterBox.addView(numText,LinearLayout.LayoutParams(-2,-2))
        unitText=if(copy.unit.isNotBlank()) {
            TextView(context).apply {
                text=copy.unit
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,(if(isHero) 13.5f else 10.5f)*d)
                setTextColor(Color.argb(214,255,255,255))
                typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL)
                gravity=Gravity.CENTER
                includeFontPadding=false;maxLines=1
            }.also { u ->
                counterBox.addView(u,LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(if(isHero) 2f else 1f) })
            }
        } else null
        pastText=if(copy.pastBadge.isNotBlank()) {
            TextView(context).apply {
                text=copy.pastBadge
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,(if(isHero) 10.5f else 9f)*d)
                setTextColor(Color.argb(220,0xFF,0xE9,0xD6))
                typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL)
                gravity=Gravity.CENTER
                includeFontPadding=false;maxLines=1
            }.also { p ->
                counterBox.addView(p,LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(1f) })
            }
        } else null
        addView(counterBox)

        // Event title, date, and optional today message on the left (hero) or centred below (grid).
        infoBox=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            tag="dawn_stamp_info"
        }
        if(isHero) {
            val tagRow=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
            tagRow.addView(StampRingDotView(context),LinearLayout.LayoutParams(dp(6f),dp(6f)).apply { marginEnd=dp(5f) })
            tagRow.addView(View(context).apply { setBackgroundColor(Color.argb(158,0xFF,0xE9,0xD6)) },
                LinearLayout.LayoutParams(dp(15f),dp(1f).coerceAtLeast(1)).apply { marginEnd=dp(7f) })
            tagRow.addView(TextView(context).apply {
                text=tr("GẦN NHẤT");textSize=9.8f;setTextColor(Color.argb(204,255,255,255))
                typeface=DawnArt.semiboldTypeface
                letterSpacing=0.14f;includeFontPadding=false;maxLines=1
            })
            infoBox.addView(tagRow,LinearLayout.LayoutParams(-2,-2).apply { bottomMargin=dp(9f) })
        }
        titleView=TextView(context).apply {
            text=event.title
            textSize=if(isHero) 19f else 15f
            setTextColor(Color.WHITE)
            typeface=DawnArt.semiboldTypeface
            includeFontPadding=false;maxLines=if(copy.isToday && !isHero) 1 else 2;ellipsize=TextUtils.TruncateAt.END
            setLineSpacing(dp(if(isHero) 2.5f else 1.5f).toFloat(),1f)
        }
        infoBox.addView(titleView)
        if(event.showDate) {
            val repeatSuffix=if(isHero && event.repeat!=RepeatUnit.NONE) " · ${Countdown.repeatLabel(event).replace(' ',' ')}" else "" // keep "Mỗi 1 tháng" on one line when it wraps
            val metaView=TextView(context).apply {
                text=(event.time?.let { it.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))+" " } ?: "")+dateText+repeatSuffix
                textSize=if(isHero) 12f else 10.8f
                setTextColor(Color.argb(204,255,255,255))
                typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL)
                // Hero column is narrow next to the ring: let "date · repeat" wrap instead of clipping.
                includeFontPadding=false;maxLines=if(isHero) 2 else 1;ellipsize=TextUtils.TruncateAt.END
                if(isHero) setLineSpacing(dp(2f).toFloat(),1f)
            }
            infoBox.addView(metaView,LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(if(isHero) 6f else 3f) })
        }
        if(copy.isToday && copy.todayNote.isNotBlank()) {
            val todayNoteView=TextView(context).apply {
                tag="dawn_stamp_today_note"
                text=copy.todayNote
                textSize=if(isHero) 11f else 9.8f
                setTextColor(Color.argb(215,0xFF,0xE9,0xD6))
                typeface=DawnArt.lightTypeface
                includeFontPadding=false;maxLines=1;ellipsize=TextUtils.TruncateAt.END
            }
            infoBox.addView(todayNoteView,LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(if(isHero) 4f else 2f) })
        }
        addView(infoBox)
    }

    private fun boxFitsDisc(boxW:Int,boxH:Int,cx:Float,cy:Float,r:Float,tx:Float,ty:Float,cardW:Float,cardH:Float):Boolean {
        val marginFrac=if(copy.main.any { it.isLetter() }) 0.2f else if(':' in copy.main || copy.main.length>=5) 0.14f else 0.11f // words like "Hôm nay" read as touching the ring otherwise
        val safeR=(r-maxOf(3.5f*d,r*marginFrac)).coerceAtLeast(6f)
        val halfW=boxW/2f;val halfH=boxH/2f
        val left=tx-halfW;val right=tx+halfW;val top=ty-halfH;val bottom=ty+halfH
        val edgePad=4f*d
        if(left<edgePad || right>cardW-edgePad || top<edgePad || bottom>cardH-edgePad) return false
        val r2=safeR*safeR
        for(x in floatArrayOf(left,right)) {
            for(y in floatArrayOf(top,bottom)) {
                val dx=x-cx;val dy=y-cy
                if(dx*dx+dy*dy>r2) return false
            }
        }
        return true
    }

    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val w=MeasureSpec.getSize(widthMeasureSpec)
        val h=if(!isHero) {
            dp(76f)
        } else {
            val specH=MeasureSpec.getSize(heightMeasureSpec)
            if(specH>0) specH else dp(168f)
        }
        val wf=w.toFloat();val hf=h.toFloat()

        if(isHero) {
            // Matches horizontal Dawn widget: whole ring on right with equal top/bottom/right margins, text vertically centred on left.
            discRPx=minOf(hf*0.36f,wf*0.21f).coerceAtLeast(dp(36f).toFloat())
            val marginR=hf*0.50f-discRPx
            discCxPx=wf-marginR-discRPx
            discCyPx=hf*0.50f
            counterCenterXPx=discCxPx
            counterCenterYPx=discCyPx

            val padH=marginR.coerceIn(dp(16f).toFloat(),maxOf(dp(16f).toFloat(),wf*0.08f)).toInt()
            infoLeftPx=padH
            val discLeft=(discCxPx-discRPx).toInt()
            val maxInfoW=(discLeft-infoLeftPx-dp(14f)).coerceAtLeast(dp(84f))
            val maxInfoH=(h-dp(28f)).coerceAtLeast(dp(40f))
            titleView.maxLines=if(copy.isToday) 1 else 2
            infoBox.measure(
                MeasureSpec.makeMeasureSpec(maxInfoW,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(maxInfoH,MeasureSpec.AT_MOST)
            )
            if(infoBox.measuredHeight>maxInfoH && titleView.maxLines>1) {
                titleView.maxLines=1
                infoBox.measure(
                    MeasureSpec.makeMeasureSpec(maxInfoW,MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(maxInfoH,MeasureSpec.AT_MOST)
                )
            }
            infoTopPx=((h-infoBox.measuredHeight)/2f).toInt().coerceAtLeast(dp(14f))
        } else {
            // Compact row: small ring on the left (equal top/bottom/left margins), title + date left-aligned beside it.
            discRPx=dp(23.5f).toFloat() // <24dp => compact halo that stays inside the 76dp row
            val margin=hf*0.5f-discRPx
            discCxPx=margin+discRPx
            discCyPx=hf*0.5f
            counterCenterXPx=discCxPx
            counterCenterYPx=discCyPx
            infoLeftPx=(discCxPx+discRPx+dp(16f)).toInt()
            val maxInfoW=(w-infoLeftPx-dp(14f)).coerceAtLeast(dp(48f))
            titleView.maxLines=1
            infoBox.measure(
                MeasureSpec.makeMeasureSpec(maxInfoW,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h-dp(12f),MeasureSpec.AT_MOST)
            )
            infoTopPx=((h-infoBox.measuredHeight)/2f).toInt().coerceAtLeast(dp(6f))
        }

        // Fit counterBox text strictly inside the black eclipse disc circle (>= 10% radius margin).
        val baseNumPx=(if(isHero) minOf(56f*d,discRPx*0.72f) else minOf(34f*d,discRPx*0.74f))
        val baseUnitPx=(if(isHero) 13.5f*d else 9.2f*d)
        val basePastPx=(if(isHero) 10.5f*d else 8.8f*d)
        var scale=1.0f
        val maxMeasure=(discRPx*2f).toInt().coerceAtLeast(dp(24f))
        while(true) {
            val ns=(baseNumPx*scale).coerceAtLeast(6.5f*d)
            numText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,ns)
            numText.typeface=if(ns<=21f*d || copy.main.length>=5) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
            numText.letterSpacing=if(copy.main.any { it.isLetter() }) -0.01f else -0.035f
            unitText?.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,(baseUnitPx*scale.coerceAtLeast(0.65f)).coerceAtLeast(7.5f*d))
            pastText?.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,(basePastPx*scale.coerceAtLeast(0.65f)).coerceAtLeast(7f*d))
            counterBox.measure(
                MeasureSpec.makeMeasureSpec(maxMeasure,MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(maxMeasure,MeasureSpec.AT_MOST)
            )
            if(scale<=0.18f || boxFitsDisc(counterBox.measuredWidth,counterBox.measuredHeight,discCxPx,discCyPx,discRPx,counterCenterXPx,counterCenterYPx,wf,hf)) break
            scale*=0.91f
        }
        setMeasuredDimension(w,h)
    }

    override fun onLayout(changed:Boolean,left:Int,top:Int,right:Int,bottom:Int) {
        val cw=counterBox.measuredWidth;val ch=counterBox.measuredHeight
        val cl=(counterCenterXPx-cw/2f).toInt()
        val ct=(counterCenterYPx-ch/2f).toInt()
        counterBox.layout(cl,ct,cl+cw,ct+ch)
        infoBox.layout(infoLeftPx,infoTopPx,infoLeftPx+infoBox.measuredWidth,minOf(bottom-top-dp(6f),infoTopPx+infoBox.measuredHeight))
    }

    override fun dispatchDraw(canvas:android.graphics.Canvas) {
        val wPx=width.toFloat();val hPx=height.toFloat()
        if(wPx<=0f || hPx<=0f) { super.dispatchDraw(canvas);return }
        val w=wPx/d;val h=hPx/d
        val rx=if(isHero) 24f else 22f
        val discCx=discCxPx/d;val discCy=discCyPx/d;val discR=discRPx/d
        canvas.save()

        // Render card artwork in DP coordinates via the shared Dawn single-event widget renderer.
        canvas.save()
        canvas.scale(d,d)
        val sx0=if(isHero) (discCx-discR*1.34f).coerceAtLeast(w*0.48f) else (discCx-discR*1.25f).coerceAtLeast(w*0.36f)
        val sx1=if(isHero) (discCx-discR*0.28f).coerceAtLeast(sx0+18f) else (discCx+discR*0.45f).coerceAtMost(w*0.96f)
        DawnArt.drawDiscCardArtwork(
            canvas,w,h,pal,
            discCx=discCx,discCy=discCy,discR=discR,
            peakDeg=if(isHero) 156f else 148f,
            glowScale=if(isHero) 1.18f else 1.12f,
            photo=photo,photoAsBackground=photo!=null,
            stars=isHero,bottomFade=false,
            postmarkCenter=null,postmarkR=0f,
            postmarkDate=dateText,postmarkWavesRight=false,
            stripeX0=sx0,stripeX1=sx1,
            seed=if(isHero) 17 else (event.id.toInt() and 0xFF)+12
        )
        canvas.restore()

        super.dispatchDraw(canvas)

        canvas.save()
        canvas.scale(d,d)
        DawnArt.drawCardBorder(canvas,w,h,rx,pal,strokeWidth=1f)
        canvas.restore()
        canvas.restore()
    }
}

private class StampRingDotView(context:Context):View(context) {
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style=android.graphics.Paint.Style.STROKE
        color=Color.argb(232,0xFF,0xE9,0xD6)
        strokeWidth=resources.displayMetrics.density*0.95f
    }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:android.graphics.Canvas) {
        val r=minOf(width,height)/2f-paint.strokeWidth
        if(r>0f) canvas.drawCircle(width/2f,height/2f,r,paint)
    }
}
