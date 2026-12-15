package vn.ngayden.countdown

import android.Manifest
import android.app.*
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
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
        ReferenceUi.Action(tr("Nhập sự kiện"),ReferenceUi.TEXT) { ReferenceUi.menu(this,anchor,listOf(
            ReferenceUi.Action(tr("Từ file / ảnh QR"),ReferenceUi.TEXT) { startActivity(Intent(this,EventEditorActivity::class.java).putExtra("pick_import",true)) },
            ReferenceUi.Action(tr("Từ lịch Android"),ReferenceUi.TEXT) { requestCalendarImport() })) },
        ReferenceUi.Action(tr("Thêm sự kiện"),ReferenceUi.TEXT) { editor() })) }
    private fun editor(id:Long=0,widgetId:Int=AppWidgetManager.INVALID_APPWIDGET_ID) {
        ReferenceUi.hideKeyboard(this);openRow?.close()
        val launch=Intent(this,EventEditorActivity::class.java).putExtra("event_id",id)
        if(widgetId!=AppWidgetManager.INVALID_APPWIDGET_ID) launch.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId)
        startActivity(launch)
    }
    private fun showHome() {
        val homeStyle=store.homeStyle()
        val isDawn=homeStyle==HomeStyle.DAWN
        val isMagazine=homeStyle==HomeStyle.MAGAZINE
        val isDots=homeStyle==HomeStyle.DOTS
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val magLightPaper=isMagazine && isLight
        val screenBg=if(magLightPaper) ReferenceUi.MAGAZINE_PAPER else bg
        window.decorView.background=if(magLightPaper) android.graphics.drawable.ColorDrawable(ReferenceUi.MAGAZINE_PAPER) else ReferenceUi.windowBackground()
        if(magLightPaper) ReferenceUi.applySystemBars(window,light=true,barColor=ReferenceUi.MAGAZINE_PAPER)
        val circleBg=if(magLightPaper) Color.WHITE else ReferenceUi.CONTROL
        val circleBorder=when {
            magLightPaper -> ReferenceUi.MAGAZINE_RULE
            ReferenceUi.theme==AppTheme.DAWN -> DawnArt.CARD_STROKE
            isLight -> ReferenceUi.SEPARATOR
            else -> Color.argb(28,255,255,255)
        }
        val gearTint=if(magLightPaper) ReferenceUi.MAGAZINE_INK else ReferenceUi.TEXT
        val container=FrameLayout(this).apply { setBackgroundColor(screenBg) }
        container.setOnClickListener { openRow?.close();ReferenceUi.hideKeyboard(this) }
        val root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(screenBg)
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
        top.addView(CircleAction(this,"•••",circleBg,gearTint,circleBorder).apply {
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
        val headerRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM;setPadding(dp(6),0,dp(6),0) }
        val titleColor=when { isDawn -> DawnArt.CREAM;magLightPaper -> ReferenceUi.MAGAZINE_INK;else -> ReferenceUi.TEXT }
        val dateColor=when { isDawn -> Color.argb(140,0xFF,0xE9,0xD6);magLightPaper -> ReferenceUi.MAGAZINE_MUTED;else -> muted }
        val headerTitle=text(tr("Sự kiện"),if(isMagazine) 36f else 32f,titleColor,bold=true).apply {
            if(isMagazine) typeface=ReferenceUi.SERIF_BOLD
            maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        val headerDate=text(Countdown.todayHeaderDate(),if(isMagazine) 11.5f else 13f,dateColor).apply {
            if(isMagazine) { isAllCaps=true;letterSpacing=0.10f }
            maxLines=1;setPadding(dp(8),0,0,dp(4))
        }
        headerRow.addView(headerTitle,LinearLayout.LayoutParams(0,-2,1f))
        headerRow.addView(headerDate,LinearLayout.LayoutParams(-2,-2))
        root.addView(headerRow);root.space(if(isMagazine) 10 else 14)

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
        val list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;clipToOutline=false;clipChildren=false;clipToPadding=false }
        scrollBody.addView(list,LinearLayout.LayoutParams(-1,-2))
        scroll.addView(scrollBody,FrameLayout.LayoutParams(-1,-2));root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))

        val bottom=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(6),dp(8),dp(6),dp(2)) }
        val searchPill=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            background=GradientDrawable().apply {
                setColor(if(isLight || magLightPaper) Color.WHITE else Color.TRANSPARENT)
                cornerRadius=dp(24).toFloat()
                setStroke(dp(1),when {
                    magLightPaper -> ReferenceUi.MAGAZINE_INK
                    isDawn -> Color.argb(46,0xFF,0xE9,0xD6)
                    isLight -> circleBorder
                    else -> Color.rgb(58,58,60)
                })
            }
            setPadding(dp(16),0,dp(14),0)
        }
        searchPill.addView(SearchGlyphView(this,when {
            isDawn -> Color.argb(128,0xFF,0xE9,0xD6)
            magLightPaper -> ReferenceUi.MAGAZINE_MUTED
            else -> ReferenceUi.MUTED
        }),LinearLayout.LayoutParams(dp(18),dp(18)).apply { marginEnd=dp(10) })
        val search=field(query,tr("Tìm sự kiện")).apply { background=null;setPadding(0,0,0,0);textSize=15f;imeOptions=EditorInfo.IME_ACTION_SEARCH }
        searchPill.addView(search,LinearLayout.LayoutParams(0,-1,1f))
        searchPill.setOnClickListener {
            search.requestFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        search.setOnFocusChangeListener { _,focused -> if(focused) openRow?.close() }
        search.setOnEditorActionListener { _,action,_ -> if(action==EditorInfo.IME_ACTION_SEARCH) { ReferenceUi.hideKeyboard(this);true } else false }
        bottom.addView(searchPill,LinearLayout.LayoutParams(0,dp(48),1f))
        val addBtn=when {
            isDawn -> CircleAction(this,"+",DawnArt.ACCENT_SOLID,Color.WHITE,0,DawnArt.ACCENT_GRADIENT)
            isMagazine -> CircleAction(this,"+",if(magLightPaper) ReferenceUi.MAGAZINE_INK else ReferenceUi.SHEET_PAPER,if(magLightPaper) Color.WHITE else ReferenceUi.MAGAZINE_INK,0)
            isDots -> CircleAction(this,"+",if(isLight) Color.rgb(0x11,0x11,0x13) else Color.rgb(0xF2,0xF2,0xF2),if(isLight) Color.WHITE else Color.BLACK,0)
            else -> CircleAction(this,"+",ReferenceUi.SHEET_PAPER,ReferenceUi.SHEET_RED,0)
        }
        bottom.addView(addBtn.apply { text=tr("＋  Thêm sự kiện");setOnClickListener { addChooser(it) } },LinearLayout.LayoutParams(dp(48),dp(48)).apply { marginStart=dp(12) });root.addView(bottom)
        setContentView(container);container.requestApplyInsets();root.requestFocus()

        var cachedEvents:List<Event>?=null
        fun populate(reload:Boolean=false) {
            openRow?.close(false);openRow=null;list.removeAllViews()
            val all=if(reload || cachedEvents==null) store.events().also { cachedEvents=it } else cachedEvents!!
            val filtered=all.filter { !store.isArchived(it) && (it.title.contains(query,true)||it.notes.contains(query,true)) }
            val events=if(store.sortByName()) filtered.sortedBy { it.title.lowercase(java.util.Locale.ROOT) } else Countdown.sorted(filtered)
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
                populateDawnHome(list,events) { populate(reload=true) }
            } else if(isMagazine) {
                list.foreground=null
                populateMagazineHome(list,events,magLightPaper) { populate(reload=true) }
            } else if(isDots) {
                list.foreground=null
                populateDotsHome(list,events,isLight) { populate(reload=true) }
            } else {
                list.foreground=null
                val hero=events.first()
                val heroCard=CalendarSheetCard(this,hero,compact=false).apply {
                    tag="calendar_hero_card";isClickable=true;isFocusable=true
                    setOnClickListener { ReferenceUi.press(this);editor(hero.id) }
                    setOnLongClickListener { showStampMenu(this,hero) { populate(reload=true) };true }
                }
                list.addView(heroCard,LinearLayout.LayoutParams(-1,-2).apply { marginStart=dp(6);marginEnd=dp(6) })
                val rest=events.drop(1)
                if(rest.isNotEmpty()) {
                    ReferenceUi.lineSection(list,tr("SẮP TỚI"),topDp=20f)
                    rest.forEach { e ->
                        list.addView(upcomingRow(e) { populate(reload=true) },LinearLayout.LayoutParams(-1,-2))
                        list.addView(View(this).apply { setBackgroundColor(if(isLight) ReferenceUi.SEPARATOR else Color.rgb(28,28,30)) },
                            LinearLayout.LayoutParams(-1,dp(1).coerceAtLeast(1)).apply { marginStart=dp(6);marginEnd=dp(6) })
                    }
                }
            }
        }
        populate(reload=true);search.addTextChangedListener(object:android.text.TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { query=s.toString();populate() }
            override fun afterTextChanged(s:android.text.Editable?) {}
        })
    }
    private fun populateDawnHome(parent:LinearLayout,events:List<Event>,changed:()->Unit) {
        val hero=events.first()
        val heroCard=DawnSkyHeroCard(this,hero,compact=false).apply {
            tag="dawn_hero_card";isClickable=true;isFocusable=true
            setOnClickListener { ReferenceUi.press(this);editor(hero.id) }
            setOnLongClickListener { showStampMenu(this,hero,changed);true }
        }
        parent.addView(heroCard,LinearLayout.LayoutParams(-1,-2).apply { marginStart=dp(6);marginEnd=dp(6) })
        val rest=events.drop(1)
        if(rest.isNotEmpty()) {
            ReferenceUi.lineSection(parent,tr("SẮP TỚI"),topDp=20f)
            rest.forEach { e ->
                parent.addView(dawnUpcomingRow(e,changed),LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
            }
        }
    }
    private fun dawnUpcomingRow(e:Event,changed:()->Unit):SwipeEventRow {
        val holder=FrameLayout(this).apply {
            contentDescription=e.title
            setPadding(dp(6),0,dp(6),0)
        }
        holder.addView(DawnProgressRowView(this,e).apply { tag="dawn_row_${e.id}" },FrameLayout.LayoutParams(-1,-2))
        lateinit var swipe:SwipeEventRow
        val gone={ ReferenceUi.collapse(swipe,changed) }
        val actions=listOf(
            SwipeEventRow.Action(tr("Xóa"),"delete",Color.rgb(235,49,58)) { confirmDelete(e,false,gone) },
            SwipeEventRow.Action(tr("Chia sẻ"),"share",Color.rgb(239,128,32)) { ReferenceUi.hideKeyboard(this);EventShare.show(this,e) },
            SwipeEventRow.Action(tr("Lưu trữ"),"archive",Color.rgb(65,96,146)) { store.archive(e,true);eventsChanged("Lưu trữ");gone() }
        )
        swipe=SwipeEventRow(this,holder,actions,Color.TRANSPARENT,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },
            onTap={ editor(e.id) })
        return swipe
    }
    private fun populateMagazineHome(parent:LinearLayout,events:List<Event>,onLightPaper:Boolean,changed:()->Unit) {
        val hero=events.first()
        val heroCard=MagazineHeroCard(this,hero,compact=false,onLightPaper=onLightPaper).apply {
            tag="magazine_hero_card";isClickable=true;isFocusable=true
            setOnClickListener { ReferenceUi.press(this);editor(hero.id) }
            setOnLongClickListener { showStampMenu(this,hero,changed);true }
        }
        parent.addView(heroCard,LinearLayout.LayoutParams(-1,-2).apply { marginStart=dp(6);marginEnd=dp(6) })
        val rest=events.drop(1)
        if(rest.isNotEmpty()) {
            ReferenceUi.lineSection(parent,tr("SẮP TỚI"),topDp=14f)
            val ruleColor=if(onLightPaper) ReferenceUi.MAGAZINE_RULE else ReferenceUi.SEPARATOR
            rest.forEach { e ->
                parent.addView(magazineUpcomingRow(e,onLightPaper,changed),LinearLayout.LayoutParams(-1,-2))
                parent.addView(View(this).apply { setBackgroundColor(ruleColor) },
                    LinearLayout.LayoutParams(-1,dp(1).coerceAtLeast(1)).apply { marginStart=dp(6);marginEnd=dp(6) })
            }
        }
    }
    private fun magazineUpcomingRow(e:Event,onLightPaper:Boolean,changed:()->Unit):SwipeEventRow {
        val occ=Countdown.occurrence(e)
        val days=Countdown.countedDays(e)
        val rawDays=Countdown.daysUntil(occ.date)
        val absDays=kotlin.math.abs(days)
        val rowSurface=if(onLightPaper) ReferenceUi.MAGAZINE_PAPER else if(ReferenceUi.theme==AppTheme.GLASS) Color.TRANSPARENT else ReferenceUi.BACKGROUND
        val ink=if(onLightPaper) ReferenceUi.MAGAZINE_INK else ReferenceUi.TEXT
        val subInk=if(onLightPaper) ReferenceUi.MAGAZINE_MUTED else muted
        val baseColor=if(WidgetRenderer.isDawnPalette(e)) DawnArt.ACCENT_SOLID else WidgetRenderer.colors(e).first
        val numColor=if(onLightPaper) WidgetRenderer.lightAccent(baseColor,ReferenceUi.MAGAZINE_PAPER) else WidgetRenderer.accessibleAccent(baseColor,ReferenceUi.BACKGROUND)

        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(6),dp(12),dp(6),dp(12));contentDescription=e.title
        }
        val numText=when {
            rawDays==0L -> tr(e.todayMessage.ifBlank { "Hôm nay" })
            occ.past && e.after==AfterPolicy.ZERO -> "0"
            else -> absDays.toString()
        }
        val numSp=if(rawDays==0L) 15f else 36f
        row.addView(text(numText,numSp,numColor).apply {
            typeface=ReferenceUi.SERIF_BOLD;fontFeatureSettings="tnum";maxLines=1
        },LinearLayout.LayoutParams(dp(62),-2).apply { marginEnd=dp(10) })
        row.addView(text(e.title,20f,ink).apply {
            typeface=ReferenceUi.SERIF_NORMAL;maxLines=2;ellipsize=TextUtils.TruncateAt.END
            setLineSpacing(dp(2).toFloat(),1f)
        },LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(10) })
        val sub=if(e.showDate) Countdown.shortDate(e) else Countdown.shortRepeatLabel(e)
        if(sub.isNotBlank()) {
            row.addView(text(sub,12f,subInk).apply {
                gravity=Gravity.END;maxLines=2;ellipsize=TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(-2,-2))
        }
        lateinit var swipe:SwipeEventRow
        val gone={ ReferenceUi.collapse(swipe,changed) }
        val actions=listOf(
            SwipeEventRow.Action(tr("Xóa"),"delete",Color.rgb(235,49,58)) { confirmDelete(e,false,gone) },
            SwipeEventRow.Action(tr("Chia sẻ"),"share",Color.rgb(239,128,32)) { ReferenceUi.hideKeyboard(this);EventShare.show(this,e) },
            SwipeEventRow.Action(tr("Lưu trữ"),"archive",Color.rgb(65,96,146)) { store.archive(e,true);eventsChanged("Lưu trữ");gone() }
        )
        swipe=SwipeEventRow(this,row,actions,rowSurface,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },
            onTap={ editor(e.id) })
        return swipe
    }
    private fun populateDotsHome(parent:LinearLayout,events:List<Event>,isLight:Boolean,changed:()->Unit) {
        val hero=events.first()
        val heroCard=DotsHeroCard(this,hero,compact=false).apply {
            tag="dots_hero_card";isClickable=true;isFocusable=true
            setOnClickListener { ReferenceUi.press(this);editor(hero.id) }
            setOnLongClickListener { showStampMenu(this,hero,changed);true }
        }
        parent.addView(heroCard,LinearLayout.LayoutParams(-1,-2).apply { marginStart=dp(6);marginEnd=dp(6) })
        val rest=events.drop(1)
        if(rest.isNotEmpty()) {
            ReferenceUi.lineSection(parent,tr("SẮP TỚI"),topDp=20f)
            val divColor=if(isLight) ReferenceUi.SEPARATOR else Color.rgb(28,28,30)
            rest.forEach { e ->
                parent.addView(dotsUpcomingRow(e,isLight,changed),LinearLayout.LayoutParams(-1,-2))
                parent.addView(View(this).apply { setBackgroundColor(divColor) },
                    LinearLayout.LayoutParams(-1,dp(1).coerceAtLeast(1)).apply { marginStart=dp(6);marginEnd=dp(6) })
            }
        }
    }
    private fun dotsUpcomingRow(e:Event,isLight:Boolean,changed:()->Unit):SwipeEventRow {
        val occ=Countdown.occurrence(e)
        val days=Countdown.countedDays(e)
        val rawDays=Countdown.daysUntil(occ.date)
        val absDays=kotlin.math.abs(days)
        val remainingDots=if(occ.past || rawDays<=0L) 0 else absDays.toInt()
        val surface=if(ReferenceUi.theme==AppTheme.GLASS) Color.TRANSPARENT else ReferenceUi.BACKGROUND
        val contrastBg=if(isLight) ReferenceUi.BACKGROUND else Color.rgb(15,15,17)
        val baseColor=if(WidgetRenderer.isDawnPalette(e)) DawnArt.ACCENT_SOLID else WidgetRenderer.colors(e).first
        val evColor=if(isLight) WidgetRenderer.lightAccent(baseColor,contrastBg) else WidgetRenderer.accessibleAccent(baseColor,contrastBg)

        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(6),dp(11),dp(6),dp(11));contentDescription=e.title
        }
        val left=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        left.addView(text(e.title,16f,ReferenceUi.TEXT).apply {
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2).toFloat(),1f)
        })
        val sub=if(e.showDate) Countdown.shortDate(e) else Countdown.shortRepeatLabel(e)
        if(sub.isNotBlank()) {
            left.addView(text(sub,12f,muted).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(2) })
        }
        if(remainingDots>0) {
            left.addView(SmallDotRowView(this,remainingDots,evColor).apply { tag="dots_row_dots_${e.id}" },
                LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(7) })
        }
        row.addView(left,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(14) })

        val right=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.END;minimumWidth=dp(50) }
        val numText:String;val unitText:String;val numSp:Float
        when {
            rawDays==0L -> { numText=tr(e.todayMessage.ifBlank { "Hôm nay" });unitText="";numSp=16f }
            occ.past && e.after==AfterPolicy.ZERO -> { numText="0";unitText=tr("Đã đến hạn");numSp=28f }
            occ.past -> { numText=absDays.toString();unitText="${Lang.unit(CountUnit.DAYS,absDays)} ${tr("đã qua")}";numSp=28f }
            else -> { numText=absDays.toString();unitText=Lang.unit(CountUnit.DAYS,absDays);numSp=28f }
        }
        right.addView(text(numText,numSp,evColor).apply {
            typeface=ReferenceUi.NUM_TYPEFACE;fontFeatureSettings="tnum";maxLines=1;gravity=Gravity.END
        })
        if(unitText.isNotBlank()) {
            right.addView(text(unitText,11f,muted).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.END },
                LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(2) })
        }
        row.addView(right,LinearLayout.LayoutParams(-2,-2))

        lateinit var swipe:SwipeEventRow
        val gone={ ReferenceUi.collapse(swipe,changed) }
        val actions=listOf(
            SwipeEventRow.Action(tr("Xóa"),"delete",Color.rgb(235,49,58)) { confirmDelete(e,false,gone) },
            SwipeEventRow.Action(tr("Chia sẻ"),"share",Color.rgb(239,128,32)) { ReferenceUi.hideKeyboard(this);EventShare.show(this,e) },
            SwipeEventRow.Action(tr("Lưu trữ"),"archive",Color.rgb(65,96,146)) { store.archive(e,true);eventsChanged("Lưu trữ");gone() }
        )
        swipe=SwipeEventRow(this,row,actions,surface,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },
            onTap={ editor(e.id) })
        return swipe
    }
    private fun showStampMenu(anchor:View,e:Event,changed:()->Unit) {
        ReferenceUi.press(anchor);ReferenceUi.hideKeyboard(this)
        ReferenceUi.menu(this,anchor,listOf(
            ReferenceUi.Action(tr("Chia sẻ"),ReferenceUi.TEXT) { EventShare.show(this,e) },
            ReferenceUi.Action(tr("Lưu trữ"),ReferenceUi.TEXT) { store.archive(e,true);eventsChanged("Lưu trữ");changed() },
            ReferenceUi.Action(tr("Xóa"),ReferenceUi.RED) { confirmDelete(e,false,changed) }
        ))
    }
    private fun divider(parent:LinearLayout) {
        parent.addView(View(this).apply { setBackgroundColor(ReferenceUi.SEPARATOR) },LinearLayout.LayoutParams(-1,(.5f*resources.displayMetrics.density).toInt().coerceAtLeast(1)).apply { marginStart=dp(16) })
    }
    private fun upcomingRow(e:Event,changed:()->Unit):SwipeEventRow {
        val occ=Countdown.occurrence(e)
        val days=Countdown.countedDays(e)
        val rawDays=Countdown.daysUntil(occ.date)
        val absDays=kotlin.math.abs(days)
        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(6),dp(10),dp(6),dp(10));contentDescription=e.title
        }
        val rowInk=if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.TEXT else Color.rgb(242,242,242)
        val left=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        left.addView(text(e.title,16f,rowInk).apply {
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2).toFloat(),1f)
            if(Build.VERSION.SDK_INT>=29) breakStrategy=android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY
        })
        val sub=if(e.showDate) Countdown.shortDate(e) else Countdown.shortRepeatLabel(e)
        if(sub.isNotBlank()) {
            left.addView(text(sub,12f,muted).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(2) })
        }
        val ratio=if(rawDays==0L || (occ.past && e.after==AfterPolicy.ZERO)) 0f else minOf(absDays/60f,1f)
        left.addView(TimeBarView(this,ratio),LinearLayout.LayoutParams(-1,dp(3)).apply { topMargin=dp(7) })
        row.addView(left,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(14) })

        val right=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.END;minimumWidth=dp(54) }
        val numText:String;val unitText:String;val numSp:Float
        when {
            rawDays==0L -> { numText=tr(e.todayMessage.ifBlank { "Hôm nay" });unitText="";numSp=16f }
            occ.past && e.after==AfterPolicy.ZERO -> { numText="0";unitText=tr("Đã đến hạn");numSp=30f }
            occ.past -> { numText=absDays.toString();unitText="${Lang.unit(CountUnit.DAYS,absDays)} ${tr("đã qua")}";numSp=30f }
            else -> { numText=absDays.toString();unitText=Lang.unit(CountUnit.DAYS,absDays);numSp=30f }
        }
        right.addView(text(numText,numSp,rowInk).apply {
            typeface=ReferenceUi.NUM_TYPEFACE;fontFeatureSettings="tnum";maxLines=1;gravity=Gravity.END
        })
        if(unitText.isNotBlank()) {
            right.addView(text(unitText,11f,muted).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.END },
                LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(2) })
        }
        row.addView(right,LinearLayout.LayoutParams(-2,-2))

        lateinit var swipe:SwipeEventRow
        val gone={ ReferenceUi.collapse(swipe,changed) }
        val actions=listOf(
            SwipeEventRow.Action(tr("Xóa"),"delete",Color.rgb(235,49,58)) { confirmDelete(e,false,gone) },
            SwipeEventRow.Action(tr("Chia sẻ"),"share",Color.rgb(239,128,32)) { ReferenceUi.hideKeyboard(this);EventShare.show(this,e) },
            SwipeEventRow.Action(tr("Lưu trữ"),"archive",Color.rgb(65,96,146)) { store.archive(e,true);eventsChanged("Lưu trữ");gone() }
        )
        val surface=if(ReferenceUi.theme==AppTheme.GLASS) Color.TRANSPARENT else ReferenceUi.BACKGROUND
        swipe=SwipeEventRow(this,row,actions,surface,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },
            onTap={ editor(e.id) })
        return swipe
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
        val numberView=text(count.number,if(ReferenceUi.theme==AppTheme.DAWN) 24f else 21f,ReferenceUi.TEXT,bold=ReferenceUi.theme!=AppTheme.DAWN).apply {
            fontFeatureSettings="tnum";maxLines=1;gravity=Gravity.END
            if(ReferenceUi.theme==AppTheme.DAWN) typeface=DawnArt.thinNumberTypeface
            ReferenceUi.applyAccentGradient(this,ReferenceUi.TEXT)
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
            ReferenceUi.row(ReferenceUi.group(body),tr("Hủy"),color=ReferenceUi.TEXT) { close() }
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
                            text=e.title+"\n"+Countdown.eventDate(e);textSize=15f;setTextColor(ReferenceUi.TEXT)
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
            val translucent=config.theme==WidgetTheme.GLASS || config.theme==WidgetTheme.GLASS_LIGHT || (config.theme in setOf(WidgetTheme.DARK,WidgetTheme.LIGHT,WidgetTheme.GRAY,WidgetTheme.CUSTOM) && config.bgOpacity<100)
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
            val currentTheme=store.appTheme()
            val currentHome=store.homeStyle()
            val isDawn=currentHome==HomeStyle.DAWN
            val isLight=currentTheme==AppTheme.LIGHT

            // 1. TRANG CHỦ: 4 preview tiles in one row (Tờ lịch / Bình minh / Tạp chí / Hạt ngày)
            ReferenceUi.lineSection(body,tr("Trang chủ"),
                helpMessage=tr("Chọn kiểu hiển thị cho trang chủ. Bạn có thể đổi lại bất cứ lúc nào."),topDp=6f)
            val picker=LinearLayout(this).apply {
                orientation=LinearLayout.HORIZONTAL
                setPadding(dp(2),dp(2),dp(2),dp(6))
            }
            fun homeTile(tagName:String,label:String,selected:Boolean,preview:View,onSelect:()->Unit):LinearLayout {
                return LinearLayout(this).apply {
                    tag=tagName;orientation=LinearLayout.VERTICAL;isSelected=selected
                    isClickable=true;isFocusable=true;contentDescription=label
                    val frame=FrameLayout(this@MainActivity).apply {
                        background=GradientDrawable().apply {
                            setColor(Color.rgb(13,13,15));cornerRadius=dp(12).toFloat()
                            val strokeColor=if(selected) (if(isLight) ReferenceUi.TEXT else ReferenceUi.SHEET_PAPER) else (if(isLight) ReferenceUi.SEPARATOR else Color.rgb(44,44,46))
                            setStroke(dp(if(selected) 2 else 1),strokeColor)
                        }
                        clipToOutline=true
                        addView(preview,FrameLayout.LayoutParams(-1,-1))
                    }
                    addView(frame,LinearLayout.LayoutParams(-1,dp(106)))
                    addView(text(label,11.5f,if(selected) ReferenceUi.TEXT else ReferenceUi.LINE_ICON,bold=selected).apply {
                        gravity=Gravity.CENTER;maxLines=1;ellipsize=TextUtils.TruncateAt.END
                    },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(6) })
                    setOnClickListener { ReferenceUi.press(this);onSelect() }
                }
            }
            fun switchSimpleHome(style:HomeStyle) {
                val changedStyle=store.homeStyle()!=style
                val wasDawn=store.appTheme()==AppTheme.DAWN
                store.setHomeStyle(style)
                if(wasDawn) store.setAppTheme(AppTheme.OLED)
                val accentBefore=store.accentIndex()
                store.restoreAccentAfterDawn()
                if(changedStyle || wasDawn || accentBefore!=store.accentIndex()) ReferenceUi.recreate(this)
            }
            val calendarTile=homeTile("home_style_calendar",HomeStyle.CALENDAR.label,currentHome==HomeStyle.CALENDAR,MiniCalendarPreviewView(this)) {
                switchSimpleHome(HomeStyle.CALENDAR)
            }
            val dawnTile=homeTile("home_style_dawn",HomeStyle.DAWN.label,currentHome==HomeStyle.DAWN,MiniDawnPreviewView(this)) {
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
            val magazineTile=homeTile("home_style_magazine",HomeStyle.MAGAZINE.label,currentHome==HomeStyle.MAGAZINE,MiniMagazinePreviewView(this)) {
                val changed=store.homeStyle()!=HomeStyle.MAGAZINE || store.appTheme()!=AppTheme.LIGHT
                store.setHomeStyle(HomeStyle.MAGAZINE)
                store.setAppTheme(AppTheme.LIGHT)
                store.restoreAccentAfterDawn()
                if(changed) ReferenceUi.recreate(this)
            }
            val dotsTile=homeTile("home_style_dots",HomeStyle.DOTS.label,currentHome==HomeStyle.DOTS,MiniDotsPreviewView(this)) {
                switchSimpleHome(HomeStyle.DOTS)
            }
            listOf(calendarTile,dawnTile,magazineTile,dotsTile).forEachIndexed { idx,tile ->
                picker.addView(tile,LinearLayout.LayoutParams(0,-2,1f).apply { if(idx>0) marginStart=dp(8) })
            }
            body.addView(picker,LinearLayout.LayoutParams(-1,-2))

            // 2. NỀN APP (hidden when Dawn is active)
            if(!isDawn) {
                ReferenceUi.lineSection(body,tr("Nền app"))
                val seg=LinearLayout(this).apply {
                    tag="app_bg_segmented";orientation=LinearLayout.HORIZONTAL
                    background=shape(if(isLight) ReferenceUi.CONTROL else Color.rgb(28,28,30),12);setPadding(dp(3),dp(3),dp(3),dp(3))
                }
                listOf(AppTheme.OLED,AppTheme.GRAY,AppTheme.GLASS,AppTheme.LIGHT).forEach { themeOption ->
                    val active=currentTheme==themeOption
                    seg.addView(Button(this).apply {
                        tag="app_bg_${themeOption.name}";text=themeOption.label;isAllCaps=false
                        isSelected=active;textSize=12.5f;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
                        setTextColor(if(active) ReferenceUi.TEXT else ReferenceUi.LINE_MUTED)
                        typeface=Typeface.create("sans-serif",if(active) Typeface.BOLD else Typeface.NORMAL)
                        background=if(active) shape(if(isLight) Color.WHITE else Color.rgb(58,58,60),10) else null
                        setPadding(dp(2),dp(10),dp(2),dp(10));maxLines=1;ellipsize=TextUtils.TruncateAt.END
                        // Long translations at large font scale ("Frosted glass") shrink to fit instead of being cut off.
                        val floorPx=textSize*0.7f
                        addOnLayoutChangeListener { v,_,_,_,_,_,_,_,_ ->
                            val tv=v as TextView;val avail=tv.width-tv.paddingLeft-tv.paddingRight
                            if(avail>0 && tv.textSize>floorPx && tv.paint.measureText(tv.text.toString())>avail)
                                tv.post { tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,maxOf(floorPx,tv.textSize*avail/tv.paint.measureText(tv.text.toString()))) }
                        }
                        setOnClickListener {
                            ReferenceUi.press(this)
                            if(store.appTheme()!=themeOption) { store.setAppTheme(themeOption);ReferenceUi.recreate(this@MainActivity) }
                        }
                    },LinearLayout.LayoutParams(0,-2,1f))
                }
                body.addView(seg,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(2);bottomMargin=dp(4) })
                if(currentTheme==AppTheme.GLASS) {
                    val glassCard=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(8) }
                    ReferenceUi.slider(glassCard,tr("Độ mờ kính"),store.glassLevel()) { store.setGlassLevel(it);ReferenceUi.recreate(this) }
                }
            }

            // 3. MÀU NHẤN
            ReferenceUi.lineSection(body,tr("Màu nhấn"))
            val accents=ReferenceUi.ACCENTS
            val selectedAccent=store.accentIndex()
            val accentRow=LinearLayout(this).apply {
                tag="accent_row";orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
                setPadding(dp(2),dp(6),dp(2),dp(4))
            }
            accents.forEachIndexed { index,(name,color) ->
                if(!isDawn && index==ReferenceUi.DAWN_ACCENT_INDEX) return@forEachIndexed
                val dot=AccentDotView(this,color,index==ReferenceUi.DAWN_ACCENT_INDEX).apply {
                    tag="accent_dot_$index";contentDescription=name;isSelected=index==selectedAccent
                    setOnClickListener {
                        ReferenceUi.press(this)
                        store.setAccentIndex(index)
                        WidgetEngine.refreshAll(this@MainActivity,"Đổi màu nhấn")
                        ReferenceUi.recreate(this@MainActivity)
                    }
                }
                accentRow.addView(dot,LinearLayout.LayoutParams(dp(40),dp(40)).apply { if(accentRow.childCount>0) marginStart=dp(6) })
            }
            body.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled=false;addView(accentRow) },LinearLayout.LayoutParams(-1,-2))

            // 4. WIDGET
            ReferenceUi.lineSection(body,"Widget",
                helpMessage=tr("Độ mờ kính áp dụng cho giao diện Kính mờ của app. Mỗi widget nền Kính mờ có mức riêng trong Cài đặt widget."))
            val widgetGroup=ReferenceUi.lineGroup(body)
            ReferenceUi.lineRow(widgetGroup,tr("Widget của bạn"),WidgetEngine.active(this).size.toString(),R.drawable.ic_line_widgets) { showWidgets() }
            lateinit var widgetBgRow:LineRow
            widgetBgRow=ReferenceUi.lineRow(widgetGroup,tr("Nền widget mới"),store.defaultWidgetTheme().label,R.drawable.ic_line_wbg) {
                val themes=WidgetTheme.entries
                val all=store.events()
                val sample=all.firstOrNull { Countdown.visible(it) } ?: all.firstOrNull()
                ReferenceUi.choices(this,tr("Nền widget mới"),themes.map { it.label },store.defaultWidgetTheme().ordinal,
                    preview={ index -> ReferenceUi.widgetThemePreview(this,themes[index],sample,store.glassLevel()) }) { index ->
                    store.setDefaultWidgetTheme(themes[index])
                    widgetBgRow.value=themes[index].label
                }
            }

            // 5. SỰ KIỆN
            ReferenceUi.lineSection(body,tr("Sự kiện"))
            val eventsGroup=ReferenceUi.lineGroup(body)
            ReferenceUi.lineRow(eventsGroup,tr("Mặc định cho sự kiện mới"),"",R.drawable.ic_line_pencil) { showDefaults() }
            ReferenceUi.lineRow(eventsGroup,tr("Đã lưu trữ"),store.events().count { store.isArchived(it) }.toString(),R.drawable.ic_line_archive) { showArchive() }
            val currentIconLabel=AppAppearance.labels.getOrElse(AppAppearance.selected(this)) { tr("Mặc định") }
            ReferenceUi.lineRow(eventsGroup,tr("Biểu tượng ứng dụng"),currentIconLabel,R.drawable.ic_line_appicon) { AppAppearance.showIcons(this) }

            // 6. CHUNG
            ReferenceUi.lineSection(body,tr("Chung"))
            val generalGroup=ReferenceUi.lineGroup(body)
            // Language names stay in their own language, so either can be found.
            val languages=listOf("auto","vi","en");val languageNames=listOf(tr("Theo hệ thống"),"Tiếng Việt","English")
            val language=languages.indexOf(store.language()).coerceAtLeast(0)
            ReferenceUi.lineRow(generalGroup,tr("Ngôn ngữ"),languageNames[language],R.drawable.ic_line_globe) {
                ReferenceUi.choices(this,tr("Ngôn ngữ"),languageNames,language) { index ->
                    store.setLanguage(languages[index]);Lang.load(this)
                    WidgetEngine.refreshAll(this,"Đổi ngôn ngữ");ReminderScheduler.reschedule(this);ReferenceUi.recreate(this)
                }
            }
            ReferenceUi.lineToggle(generalGroup,tr("Nhắc đúng giờ"),store.preciseReminders(),R.drawable.ic_line_clock) { enabled ->
                store.setPreciseReminders(enabled)
                if(enabled && Build.VERSION.SDK_INT>=31 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
                    ReferenceUi.confirm(this,tr("Báo thức và lời nhắc"),tr("Cho phép để app nhắc đúng thời điểm đã chọn. Nếu chưa cho phép, app dùng lịch gần đúng của hệ thống."),tr("Mở cài đặt"),false) {
                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:$packageName")))
                    }
                }
                ReminderScheduler.reschedule(this)
            }
            ReferenceUi.lineRow(generalGroup,tr("Thông báo của máy"),"",R.drawable.ic_line_bell) {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
            }

            // 7. NHẬP VÀ SAO LƯU
            ReferenceUi.lineSection(body,tr("Nhập và sao lưu"))
            val dataGroup=ReferenceUi.lineGroup(body)
            ReferenceUi.lineRow(dataGroup,tr("Lấy mốc từ lịch máy"),"",R.drawable.ic_line_cal) { requestCalendarImport() }
            ReferenceUi.lineRow(dataGroup,tr("Nhập bản sao lưu"),"",R.drawable.ic_line_down) {
                ReferenceUi.confirm(this,tr("Nhập bản sao lưu"),tr("Các sự kiện nhập được thêm thành bản mới; dữ liệu đang có được giữ lại."),tr("Chọn file"),false) {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="application/json";addCategory(Intent.CATEGORY_OPENABLE) },62)
                }
            }
            ReferenceUi.lineRow(dataGroup,tr("Xuất sự kiện và ảnh"),"",R.drawable.ic_line_up) {
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply { type="application/json";addCategory(Intent.CATEGORY_OPENABLE);putExtra(Intent.EXTRA_TITLE,"NgayDen-${LocalDate.now()}.json") },61)
            }

            // 8. THÔNG TIN
            ReferenceUi.lineSection(body,tr("Thông tin"))
            val aboutGroup=ReferenceUi.lineGroup(body)
            ReferenceUi.lineRow(aboutGroup,tr("Phiên bản"),packageManager.getPackageInfo(packageName,0).versionName.orEmpty(),R.drawable.ic_line_info,chevron=false)
            ReferenceUi.lineRow(aboutGroup,tr("Giấy phép"),"",R.drawable.ic_line_doc) { ReferenceUi.showMessage(this,tr("Bản quyền và giấy phép"),LICENSE_NOTE) }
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

private class MiniCalendarPreviewView(context:Context):View(context) {
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val textPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color=ReferenceUi.SHEET_RED;typeface=ReferenceUi.NUM_TYPEFACE
    }
    private val clip=android.graphics.Path()
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:android.graphics.Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        val d=resources.displayMetrics.density
        val padH=7f*d;val padT=8f*d
        val cardW=w-padH*2;val cardH=52f*d;val r=4f*d
        canvas.save()
        clip.reset();clip.addRoundRect(padH,padT,padH+cardW,padT+cardH,r,r,android.graphics.Path.Direction.CW)
        canvas.clipPath(clip)
        paint.style=android.graphics.Paint.Style.FILL;paint.color=ReferenceUi.SHEET_PAPER
        canvas.drawRect(padH,padT,padH+cardW,padT+cardH,paint)
        paint.color=ReferenceUi.SHEET_RED
        canvas.drawRect(padH,padT,padH+cardW,padT+3f*d,paint)
        textPaint.textSize=30f*d
        canvas.drawText("5",padH+5f*d,padT+7f*d-textPaint.ascent(),textPaint)
        canvas.restore()
        paint.color=Color.rgb(58,58,60)
        var y=padT+cardH+9f*d
        for(frac in floatArrayOf(0.30f,0.45f,0.60f,0.80f)) {
            if(y+2f*d>h) break
            canvas.drawRect(padH,y,padH+cardW*frac,y+2f*d,paint)
            y+=11f*d
        }
    }
}

private class MiniDawnPreviewView(context:Context):View(context) {
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val textPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.rgb(255,244,234);typeface=ReferenceUi.NUM_TYPEFACE
    }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:android.graphics.Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        val d=resources.displayMetrics.density
        paint.shader=null;paint.style=android.graphics.Paint.Style.FILL
        paint.color=Color.rgb(7,8,14)
        canvas.drawRect(0f,0f,w,h,paint)
        val topY=h*0.38f
        paint.shader=android.graphics.LinearGradient(
            0f,h,0f,topY,
            intArrayOf(Color.rgb(255,106,61),Color.rgb(47,107,255),Color.argb(0,47,107,255)),
            floatArrayOf(0f,0.70f,1f),
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f,topY,w,h,paint)
        paint.shader=null
        paint.color=Color.rgb(255,233,214)
        canvas.drawRect(0f,topY,w,topY+d,paint)
        textPaint.textSize=28f*d
        canvas.drawText("5",7f*d,48f*d-textPaint.ascent(),textPaint)
    }
}

private class MiniMagazinePreviewView(context:Context):View(context) {
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val serifBold=Typeface.create(Typeface.SERIF,Typeface.BOLD)
    private val serifNorm=Typeface.create(Typeface.SERIF,Typeface.NORMAL)
    private val textPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:android.graphics.Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        val d=resources.displayMetrics.density
        val pad=7f*d
        paint.style=android.graphics.Paint.Style.FILL;paint.color=Color.rgb(0xF4,0xF1,0xEA)
        canvas.drawRect(0f,0f,w,h,paint)
        textPaint.typeface=serifBold;textPaint.color=Color.rgb(0x11,0x11,0x13);textPaint.textSize=8f*d
        canvas.drawText(tr("Sự kiện"),pad,pad+7f*d,textPaint)
        paint.color=Color.rgb(0x11,0x11,0x13)
        val ruleY=pad+10.5f*d
        canvas.drawRect(pad,ruleY,w-pad,ruleY+1.5f*d,paint)
        textPaint.typeface=serifBold;textPaint.color=ReferenceUi.SHEET_RED;textPaint.textSize=30f*d
        val numBase=ruleY+26f*d
        canvas.drawText("5",pad,numBase,textPaint)
        paint.color=Color.rgb(0x11,0x11,0x13)
        val midY=numBase+6f*d
        canvas.drawRect(pad,midY,w-pad,midY+0.8f*d,paint)
        val rowNums=listOf("9" to Color.rgb(0xC2,0x18,0x5B),"10" to Color.rgb(0x1B,0x7F,0x3A),"12" to Color.rgb(0xB3,0x5A,0x00))
        var y=midY+10f*d
        for((num,col) in rowNums) {
            if(y+3f*d>h) break
            textPaint.typeface=serifNorm;textPaint.color=col;textPaint.textSize=8.5f*d
            canvas.drawText(num,pad,y,textPaint)
            paint.color=Color.rgb(0xD9,0xD4,0xC7)
            canvas.drawRect(pad+14f*d,y-3.5f*d,w-pad,y-2f*d,paint)
            canvas.drawRect(pad,y+3.5f*d,w-pad,y+4.2f*d,paint)
            y+=12f*d
        }
    }
}

private class MiniDotsPreviewView(context:Context):View(context) {
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style=android.graphics.Paint.Style.FILL }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:android.graphics.Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        val d=resources.displayMetrics.density
        paint.color=Color.rgb(13,13,15)
        canvas.drawRect(0f,0f,w,h,paint)
        val pad=7f*d
        val cols=6;val rows=3
        val innerW=(w-pad*2).coerceAtLeast(1f)
        val step=innerW/cols
        val r=(step*0.32f).coerceAtLeast(1.5f*d)
        var top=10f*d
        for(row in 0 until rows) {
            for(col in 0 until cols) {
                val idx=row*cols+col
                paint.color=if(idx>=14) Color.rgb(0xFF,0x69,0x61) else Color.rgb(0x3A,0x3A,0x3C)
                canvas.drawCircle(pad+col*step+step/2f,top+row*(step+1.5f*d)+r,r,paint)
            }
        }
        top+=rows*(step+1.5f*d)+12f*d
        val stripRows=listOf(
            6 to Color.rgb(0xFF,0x6B,0x81),
            8 to Color.rgb(0x30,0xD1,0x58),
            10 to Color.rgb(0xFF,0x9F,0x0A),
            12 to Color.rgb(0x40,0xC8,0xE0)
        )
        val sr=1.3f*d;val sStep=3.8f*d
        for((cnt,col) in stripRows) {
            if(top+sr*2>h-4f*d) break
            paint.color=col
            for(i in 0 until cnt) {
                val cx=pad+i*sStep+sr
                if(cx+sr>w-pad) break
                canvas.drawCircle(cx,top,sr,paint)
            }
            top+=10f*d
        }
    }
}

private class AccentDotView(context:Context,private val dotColor:Int,private val isDawnGradient:Boolean):Button(context) {
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    init {
        background=null;stateListAnimator=null;setPadding(0,0,0,0)
        minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;isAllCaps=false
    }
    override fun onDraw(canvas:android.graphics.Canvas) {
        val cx=width/2f;val cy=height/2f;val d=resources.displayMetrics.density
        val r=minOf(16f*d,minOf(cx,cy)-4f*d)
        if(r<=0f) return
        paint.style=android.graphics.Paint.Style.FILL
        if(isDawnGradient) {
            paint.shader=android.graphics.LinearGradient(cx-r,cy-r,cx+r,cy+r,DawnArt.ACCENT_GRADIENT,null,android.graphics.Shader.TileMode.CLAMP)
            paint.color=Color.WHITE
        } else {
            paint.shader=null;paint.color=dotColor
        }
        canvas.drawCircle(cx,cy,r,paint)
        paint.shader=null
        if(isSelected) {
            paint.style=android.graphics.Paint.Style.STROKE
            paint.strokeWidth=2f*d;paint.color=if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.TEXT else Color.rgb(242,242,242)
            canvas.drawCircle(cx,cy,r+3f*d,paint)
        }
    }
}
