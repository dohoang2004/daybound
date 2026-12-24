package vn.ngayden.countdown

import android.Manifest
import android.app.*
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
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
        const val ACTION_ADD_EVENT="vn.ngayden.countdown.ADD_EVENT"
        const val ACTION_TASKS="vn.ngayden.countdown.TASKS"
        const val ACTION_ADD_TASK="vn.ngayden.countdown.ADD_TASK"
        const val ACTION_SEARCH_EVENTS="vn.ngayden.countdown.SEARCH_EVENTS"
    }
    private lateinit var store:EventStore
    private var query=""
    private var pendingFocusSearch=false
    private var openRow:SwipeEventRow?=null
    private var activeV7Poster:V7PosterView?=null
    private var activeSurface=""
    private val mainSheets=mutableListOf<Pair<String,Dialog>>()
    /** Q-181: the open page of the tab bar, and how to move to another. */
    private var tab=TabBar.DAYS
    private var showTab:(Int,Boolean)->Unit={ _,_ -> }
    private var searching=false
    private var restoreSurface=""
    private var justCreated=false
    private var contextWidgetId=AppWidgetManager.INVALID_APPWIDGET_ID
    private var importStart=LocalDate.now()
    private var importEnd=LocalDate.now().plusYears(1)
    private var importCalendars:Set<Long>?=null
    private val importSelection=mutableSetOf<String>()
    private val syncHandler=Handler(Looper.getMainLooper())
    private var calObserver:ContentObserver?=null
    private var syncSheetRefresh:((Boolean)->Unit)?=null
    private var pendingSyncAction:(()->Unit)?=null
    private val debouncedObserverSync=Runnable {
        if(!isDestroyed && !isFinishing && !CalendarSync.isRecentSelfWrite()) {
            CalendarSync.sync(this,"Thay đổi từ lịch") { res ->
                if(res.changed && !isDestroyed && !isFinishing) showHome()
            }
        }
    }
    private fun registerCalendarObserver() {
        unregisterCalendarObserver()
        if(!::store.isInitialized || !store.syncEnabled() || !CalendarSync.hasPermissions(this)) return
        val obs=object:ContentObserver(syncHandler) {
            override fun onChange(selfChange:Boolean) {
                syncHandler.removeCallbacks(debouncedObserverSync)
                syncHandler.postDelayed(debouncedObserverSync,2000L)
            }
        }
        runCatching {
            contentResolver.registerContentObserver(CalendarContract.Events.CONTENT_URI,true,obs)
            calObserver=obs
        }
    }
    private fun unregisterCalendarObserver() {
        syncHandler.removeCallbacks(debouncedObserverSync)
        calObserver?.let { obs -> runCatching { contentResolver.unregisterContentObserver(obs) } }
        calObserver=null
    }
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
    private var moment:android.app.Dialog?=null
    private var momentId=0L
    private fun openMoment(id:Long=0):Boolean {
        val today=LocalDate.now()
        val prefs=getSharedPreferences("arrival_moment",MODE_PRIVATE)
        if(id==0L && (moment?.isShowing==true || prefs.getString("shown",null)==today.toString())) return false
        val event=store.events().firstOrNull { !it.archived && (id==0L || it.id==id) && ArrivalMoment.due(it) } ?: return false
        moment?.dismiss()
        momentId=event.id
        moment=ArrivalMoment.show(this,event)
        prefs.edit().putString("shown",today.toString()).apply()
        return true
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state);store=EventStore(this)
        query=state?.getString("query") ?: ""
        importStart=state?.getString("import_start")?.let { LocalDate.parse(it) } ?: LocalDate.now()
        importEnd=state?.getString("import_end")?.let { LocalDate.parse(it) } ?: LocalDate.now().plusYears(1)
        importCalendars=state?.getLongArray("import_calendars")?.toSet()
        importSelection.addAll(state?.getStringArrayList("import_selection") ?: emptyList())
        restoreSurface=state?.getString("surface") ?: "";settingsDoor=state?.getString("settings_door") ?: "";state?.getIntArray("page_scroll")?.copyInto(pageScroll)
        tab=state?.getInt("tab") ?: TabBar.DAYS
        contextWidgetId=state?.getInt("context_widget_id",AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if(state==null) {
            val eventId=intent.getLongExtra("event_id",0)
            when {
                intent.action==ACTION_WIDGET_SETTINGS -> { tab=TabBar.WIDGETS;intent.action=null }
                intent.action==ACTION_TASKS -> { tab=TabBar.TASKS;intent.action=null }
                intent.action==ACTION_ADD_TASK -> { tab=TabBar.TASKS;intent.action=null;window.decorView.post { if(!isDestroyed && !isFinishing) addTask() } }
                intent.action==ACTION_ADD_EVENT -> { intent.action=null;editor() }
                intent.action==ACTION_SEARCH_EVENTS -> { intent.action=null;pendingFocusSearch=true }
                eventId!=0L -> if(!openTasks(eventId) && !openMoment(eventId)) editor(eventId,widgetIdFrom(intent))
                isWidgetEventsIntent(intent) -> contextWidgetId=widgetIdFrom(intent)
                !intent.getBooleanExtra("open_import_calendar",false) -> openMoment()
            }
        } else state.getLong("arrival_id").takeIf { it!=0L }?.let { openMoment(it) }
        if(state==null && moment?.isShowing!=true) V7PosterView.open(window) else V7PosterView.settle()
        showHome();ReferenceUi.arrive(this);justCreated=true
        window.decorView.post {
            if(!isDestroyed && !isFinishing) {
                // Rendering every widget takes ~100 ms: never on the UI thread, it froze each theme change.
                WidgetEngine.refreshSoon(this,"Mở ứng dụng",wait=2_000L) // after the opening arc
                ReminderScheduler.reschedule(this)
            }
        }
    }
    override fun onResume() {
        super.onResume();leftByUser=false
        if(::store.isInitialized) {
            Weather.refresh(this) { ok -> if(ok && !isDestroyed && !isFinishing) followWeather() }
            Updates.refresh(this) { if(!isDestroyed && !isFinishing) showHome() }
            if(justCreated) justCreated=false
            else {
                if(followWeather()) return
                if(stamp()==built && builtWidgets.let { it==null || it==widgetIds() }) settingsFolds?.again() else showHome()
                window.decorView.post { if(!isDestroyed && !isFinishing) ReminderScheduler.reschedule(this) }
            }
            if(intent.getBooleanExtra("open_import_calendar",false)) { intent.removeExtra("open_import_calendar");requestCalendarImport() }
            else when(restoreSurface.also { restoreSurface="" }) { "archive" -> showArchive();"month" -> showMonth();"import" -> requestCalendarImport() }
            registerCalendarObserver()
            CalendarSync.syncOnResume(this) { if(!isDestroyed && !isFinishing) showHome() }
        }
    }
    /** What the pages show depends on this and nothing else: the saved data, the day (the minute while a date is in its last hours), and the widgets on the home screen. */
    private fun stamp()="${App.changes} "+java.time.LocalDateTime.now().let { now ->
        if(store.events().any { !it.archived && posterTimeLeft(it,Countdown.eventClock(it,java.time.Clock.systemDefaultZone()))!=null }) now.withSecond(0).withNano(0) else now.toLocalDate()
    }
    private var built=""
    /** The widgets on the page of widgets, once that page is made: it is made after [built] was written down (BUG-82). */
    private var builtWidgets:List<Int>?=null
    private fun widgetIds()=WidgetEngine.active(this).map { it.second }
    /** The sky changed since this screen was drawn. */
    private fun followWeather():Boolean {
        if(store.shownTheme()==ReferenceUi.appTheme) return false
        ReferenceUi.recreate(this)
        return true
    }
    override fun onStart() {
        super.onStart()
        activeV7Poster?.prepareArtwork()
    }
    override fun onPause() {
        unregisterCalendarObserver()
        super.onPause()
    }
    override fun onStop() {
        activeV7Poster?.releaseArtwork()
        super.onStop()
    }
    // A system permission dialog is not the user leaving: keep the open sheet.
    private fun askPermissions(perms:Array<String>,code:Int) { launchingChild=true;requestPermissions(perms,code) }
    override fun onRestart() {
        super.onRestart()
        if(leftByUser && !(intent.action==Intent.ACTION_MAIN && openMoment())) V7PosterView.open(window)
        if(leftByUser) { leftByUser=false;restoreSurface="";settingsDoor="";pageScroll.fill(0);built="";tab=TabBar.DAYS;contextWidgetId=AppWidgetManager.INVALID_APPWIDGET_ID;openRow?.close();ReferenceUi.lastMenu?.dismiss();ReferenceUi.closeSheets() }
    }
    override fun onSaveInstanceState(out:Bundle) {
        if(moment?.isShowing==true) out.putLong("arrival_id",momentId)
        out.putString("query",query);out.putString("surface",activeSurface);out.putString("settings_door",settingsDoor)
        noteScroll();out.putIntArray("page_scroll",pageScroll);out.putInt("tab",tab)
        out.putInt("context_widget_id",contextWidgetId)
        out.putString("import_start",importStart.toString());out.putString("import_end",importEnd.toString())
        importCalendars?.let { out.putLongArray("import_calendars",it.toLongArray()) }
        out.putStringArrayList("import_selection",ArrayList(importSelection));super.onSaveInstanceState(out)
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent);setIntent(intent)
        moment?.dismiss()
        val eventId=intent.getLongExtra("event_id",0)
        when {
            intent.action==ACTION_WIDGET_SETTINGS -> {
                intent.action=null;contextWidgetId=AppWidgetManager.INVALID_APPWIDGET_ID;tab=TabBar.WIDGETS;showHome()
            }
            intent.action==ACTION_ADD_EVENT -> { intent.action=null;editor() }
            intent.action==ACTION_TASKS -> { intent.action=null;tab=TabBar.TASKS;showHome() }
            intent.action==ACTION_ADD_TASK -> { intent.action=null;tab=TabBar.TASKS;showHome();addTask() }
            intent.action==ACTION_SEARCH_EVENTS -> { intent.action=null;pendingFocusSearch=true;tab=TabBar.DAYS;showHome() }
            eventId!=0L -> if(!openTasks(eventId,live=true) && !openMoment(eventId)) editor(eventId,widgetIdFrom(intent))
            isWidgetEventsIntent(intent) -> { contextWidgetId=widgetIdFrom(intent);tab=TabBar.DAYS;showHome() }
            intent.action==Intent.ACTION_MAIN -> openMoment()
        }
    }
    override fun dispatchTouchEvent(event:MotionEvent):Boolean {
        if(event.actionMasked==MotionEvent.ACTION_DOWN) openRow?.let { row ->
            val bounds=Rect()
            if(row.isRevealed && row.getGlobalVisibleRect(bounds) && !bounds.contains(event.rawX.toInt(),event.rawY.toInt())) row.close()
        }
        return super.dispatchTouchEvent(event)
    }
    override fun onDestroy() { moment?.dismiss();activeV7Poster?.releaseArtwork();activeV7Poster=null;unregisterCalendarObserver();syncSheetRefresh=null;pendingSyncAction=null;mainSheets.toList().forEach { it.second.setOnDismissListener(null);it.second.dismiss() };mainSheets.clear();super.onDestroy() }
    /** Q-164: everything a day can come from, in one menu; the most used stands next to the thumb. */
    private fun addChooser(anchor:View) { ReferenceUi.menu(this,anchor,listOf(
        ReferenceUi.Action(tr("Từ tệp hoặc ảnh QR"),icon=R.drawable.ic_line_doc) { startActivity(Intent(this,EventEditorActivity::class.java).putExtra("pick_import",true)) },
        ReferenceUi.Action(tr("Từ ghi chú"),icon=R.drawable.ic_line_notes) { NoteImport.paste(this) { eventsChanged("Nhập từ ghi chú") } },
        ReferenceUi.Action(tr("Nhập từ lịch"),icon=R.drawable.ic_line_cal) { requestCalendarImport() },
        ReferenceUi.Action(tr("Gõ nhanh một câu"),icon=R.drawable.ic_line_text) { quickAdd() },
        ReferenceUi.Action(tr("Thêm sự kiện"),icon=R.drawable.ic_line_plus) { editor() })) }
    private fun quickAdd() { launchingChild=true;startActivity(Intent(this,QuickAddActivity::class.java)) }
    private fun pickIcsFile() { startActivityForResult(IcsImport.openDocumentIntent(),63) }
    private fun editor(id:Long=0,widgetId:Int=AppWidgetManager.INVALID_APPWIDGET_ID) {
        ReferenceUi.hideKeyboard(this);openRow?.close()
        val launch=Intent(this,EventEditorActivity::class.java).putExtra("event_id",id)
        if(widgetId!=AppWidgetManager.INVALID_APPWIDGET_ID) launch.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId)
        startActivity(launch,android.app.ActivityOptions.makeCustomAnimation(this,android.R.anim.fade_in,android.R.anim.fade_out).toBundle())
    }
    private var settingsSample:Event?=null
    private lateinit var settingsWidgetTheme:WidgetTheme
    private fun showHome() {
        activeV7Poster?.releaseArtwork();activeV7Poster=null
        noteScroll()
        val homeStyle=store.homeStyle()
        settingsWidgetTheme=store.defaultWidgetTheme()
        val isV7=homeStyle==HomeStyle.V7
        val isDawn=homeStyle==HomeStyle.DAWN
        val isMagazine=homeStyle==HomeStyle.MAGAZINE
        val isDots=homeStyle==HomeStyle.DOTS
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val magLightPaper=isMagazine && isLight
        val screenBg=when {
            isV7 -> if(isLight) 0xFFF4F0E8.toInt() else if(ReferenceUi.rain) ReferenceUi.BACKGROUND else 0xFF060608.toInt()
            magLightPaper -> ReferenceUi.MAGAZINE_PAPER
            isLight -> bg
            else -> Color.TRANSPARENT
        }
        window.decorView.background=when {
            magLightPaper -> android.graphics.drawable.ColorDrawable(ReferenceUi.MAGAZINE_PAPER)
            isV7 -> android.graphics.drawable.ColorDrawable(screenBg)
            else -> ReferenceUi.windowBackground()
        }
        // Every page reaches behind the clock and the gesture bar; what must stay clear of them is inset below.
        if(Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false)
        if(Build.VERSION.SDK_INT>=29) window.isNavigationBarContrastEnforced=false
        ReferenceUi.applySystemBars(window,light=isLight && !isV7,barColor=Color.TRANSPARENT)
        val circleBg=if(isV7) 0x2E000000 else if(magLightPaper) Color.WHITE else ReferenceUi.CONTROL
        val circleBorder=when {
            isV7 -> Color.TRANSPARENT
            magLightPaper -> ReferenceUi.MAGAZINE_RULE
            ReferenceUi.theme==AppTheme.DAWN -> DawnArt.CARD_STROKE
            isLight -> ReferenceUi.SEPARATOR
            else -> Color.argb(28,255,255,255)
        }
        val gearTint=if(isV7) Color.WHITE else if(magLightPaper) ReferenceUi.MAGAZINE_INK else ReferenceUi.TEXT
        val container=FrameLayout(this).apply { setBackgroundColor(screenBg) }
        container.setOnClickListener { openRow?.close();ReferenceUi.hideKeyboard(this) }
        val root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(screenBg)
            if(!isV7) setPadding(dp(16),dp(12),dp(16),0)
            tag="home_focus_sink"
            isFocusableInTouchMode=true
        }
        val pages=FrameLayout(this).apply { tag="tab_pages";addView(root,FrameLayout.LayoutParams(-1,-1)) }
        container.addView(pages,FrameLayout.LayoutParams(-1,-1))
        val tabPages=arrayOfNulls<View>(TabBar.SIZE).also { it[TabBar.DAYS]=root }
        val dock=FrameLayout(this)
        var edgeTop=0;var edgeBottom=0
        fun clearOfDock(page:View?) { if(page is FrameLayout) ReferenceUi.pageInsets(page,edgeTop,edgeBottom+dp(TabBar.HEIGHT.toInt()-4)) }
        val scrollBody=StatusFadeLayout(this).apply { orientation=LinearLayout.VERTICAL }
        lateinit var scroll:ScrollView
        if(Build.VERSION.SDK_INT>=30) container.setOnApplyWindowInsetsListener { v,insets ->
            val bars=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val keyboard=insets.getInsets(WindowInsets.Type.ime()).bottom
            v.setPadding(bars.left,0,bars.right,keyboard)
            edgeTop=bars.top;edgeBottom=if(keyboard>0) 0 else bars.bottom
            if(isV7) { scrollBody.inset=edgeTop;scrollBody.setPadding(dp(16),edgeTop+dp(12),dp(16),0) } else root.setPadding(dp(16),edgeTop+dp(12),dp(16),0)
            scroll.setPadding(0,0,0,edgeBottom+dp(TabBar.HEIGHT.toInt()+24))
            (dock.layoutParams as FrameLayout.LayoutParams).let { if(it.bottomMargin!=edgeBottom+dp(10)) { it.bottomMargin=edgeBottom+dp(10);dock.layoutParams=it } }
            tabPages.forEach(::clearOfDock)
            insets
        } else container.fitsSystemWindows=true

        val actionSize=dp(if(isV7) 40 else 44)
        val top=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        val menuButton=CircleAction(this,"•••",circleBg,gearTint,circleBorder).apply {
            text="Menu";setOnClickListener {
                ReferenceUi.press(this)
                ReferenceUi.hideKeyboard(this@MainActivity);openRow?.close()
                ReferenceUi.menu(this@MainActivity,this,listOf(
                    ReferenceUi.Action(tr("Theo ngày")+if(!store.sortByName()) "\n✓" else "") { store.setSortByName(false);showHome() },
                    ReferenceUi.Action(tr("Theo tên")+if(store.sortByName()) "\n✓" else "") { store.setSortByName(true);showHome() },
                    ReferenceUi.Action(tr("Xem theo tháng")) { showMonth() },
                    ReferenceUi.Action(tr("Lưu trữ")) { showArchive() },
                    ReferenceUi.Action(tr("Khám phá tính năng")) { explore() }
                ))
            }
        }
        val searchButton=CircleAction(this,"⌕",circleBg,gearTint,circleBorder).apply { tag="home_search_open";text=tr("Tìm sự kiện") }
        if(!isV7) top.addView(View(this).apply { contentDescription=tr("Daybound") },LinearLayout.LayoutParams(0,1,1f))
        top.addView(searchButton,LinearLayout.LayoutParams(actionSize,actionSize))
        top.addView(menuButton,LinearLayout.LayoutParams(actionSize,actionSize).apply { marginStart=dp(8) })
        if(!isV7) { root.addView(top);root.space(18) }
        val headerRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM;setPadding(dp(6),0,dp(6),0) }
        val titleColor=if(magLightPaper) ReferenceUi.MAGAZINE_INK else ReferenceUi.TEXT
        val dateColor=if(magLightPaper) ReferenceUi.MAGAZINE_MUTED else ReferenceUi.MUTED
        val headerTitle=text(tr("Sự kiện"),if(isMagazine) 36f else 32f,titleColor,bold=true).apply {
            if(isMagazine) typeface=ReferenceUi.SERIF_BOLD
            maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        val headerDate=text(Countdown.todayHeaderDate(),if(isMagazine) 11.5f else 13f,dateColor).apply {
            if(isMagazine) { isAllCaps=true;letterSpacing=0.10f }
            maxLines=1;setPadding(dp(8),0,0,dp(4))
        }
        if(isV7) {
            headerTitle.setTextColor(Color.WHITE)
            headerTitle.textSize=28f
            headerTitle.setShadowLayer(dp(12).toFloat(),0f,dp(1).toFloat(),0x40000000)
            top.addView(headerTitle,0,LinearLayout.LayoutParams(0,-2,1f))
        } else {
            headerRow.addView(headerTitle,LinearLayout.LayoutParams(0,-2,1f))
            headerRow.addView(headerDate,LinearLayout.LayoutParams(-2,-2))
            root.addView(headerRow);root.space(if(isMagazine) 10 else 14)
        }

        scroll=ScrollView(this).apply { isVerticalScrollBarEnabled=false;overScrollMode=View.OVER_SCROLL_IF_CONTENT_SCROLLS;clipToPadding=false;setPadding(0,0,0,dp(TabBar.HEIGHT.toInt()+24)) }
        if(isV7) {
            scrollBody.setPadding(dp(16),dp(12),dp(16),0)
            for(i in 0 until top.childCount) {
                val action=top.getChildAt(i)
                if(action is CircleAction) { LiquidGlass.apply(action,20f,0x22FFFFFF,0x59101014);LiquidGlass.touch(action) }
            }
            scrollBody.addView(top,LinearLayout.LayoutParams(-1,-2).apply {
                marginStart=dp(4);marginEnd=dp(4);bottomMargin=dp(18)
            })
        }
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
        val content=if(isV7) FrameLayout(this).apply {
            val poster=V7PosterView(this@MainActivity,isLight).apply { tag="v7_poster" }
            activeV7Poster=poster
            addView(poster,FrameLayout.LayoutParams(-1,-2))
            if(ReferenceUi.rain) addView(RainView(this@MainActivity),FrameLayout.LayoutParams(-1,-1))
            addView(scrollBody,FrameLayout.LayoutParams(-1,-2))
        } else scrollBody
        scroll.addView(content,FrameLayout.LayoutParams(-1,-2))
        if(isV7) {
            var darkIcons=false
            scroll.setOnScrollChangeListener { _,_,y,_,_ ->
                scrollBody.offset=y
                // By day the sky under the clock ends in cream: switch its icons to dark there.
                val dark=isLight && y>(activeV7Poster?.height ?: 0)*.55f
                if(dark!=darkIcons) { darkIcons=dark;ReferenceUi.applySystemBars(window,light=dark,barColor=Color.TRANSPARENT) }
            }
        }
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))

        val searchPill=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            background=GradientDrawable().apply {
                setColor(when {
                    isLight || magLightPaper -> Color.WHITE
                    isV7 -> ReferenceUi.CONTROL
                    else -> Color.TRANSPARENT
                })
                cornerRadius=dp(24).toFloat()
                setStroke(dp(1),when {
                    magLightPaper -> ReferenceUi.MAGAZINE_INK
                    isV7 || isDawn -> ReferenceUi.SEPARATOR
                    isLight -> circleBorder
                    else -> Color.rgb(58,58,60)
                })
            }
            setPadding(dp(if(isV7) 18 else 16),0,dp(14),0)
        }
        if(isV7) {
            searchPill.tag="home_search_glass"
            LiquidGlass.apply(searchPill,24f,if(isLight) 0xC8FFFFFF.toInt() else 0xC82A2B36.toInt(),if(isLight) Color.WHITE else ReferenceUi.CONTROL,pages)
        }
        searchPill.addView(SearchGlyphView(this,when {
            isDawn -> ReferenceUi.MUTED
            magLightPaper -> ReferenceUi.MAGAZINE_MUTED
            else -> ReferenceUi.MUTED
        }),LinearLayout.LayoutParams(dp(18),dp(18)).apply { marginEnd=dp(10) })
        val search=field(query,tr("Tìm sự kiện")).apply { tag="home_search_input";background=null;setPadding(0,0,0,0);textSize=if(isV7) 14f else 15f;imeOptions=EditorInfo.IME_ACTION_SEARCH }
        searchPill.addView(search,LinearLayout.LayoutParams(0,-1,1f))
        if(isV7) LiquidGlass.touch(searchPill,search)
        searchPill.setOnClickListener {
            search.requestFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        search.setOnFocusChangeListener { _,focused -> if(focused) openRow?.close() }
        search.setOnEditorActionListener { _,action,_ -> if(action==EditorInfo.IME_ACTION_SEARCH) { ReferenceUi.hideKeyboard(this);true } else false }
        val searchRow=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        searchRow.addView(searchPill,LinearLayout.LayoutParams(0,dp(48),1f))
        val closeButton=CircleAction(this,"×",Color.TRANSPARENT,if(isLight) ReferenceUi.TEXT else Color.WHITE,0).apply { tag="home_search_close";text=tr("Đóng tìm kiếm") }
        LiquidGlass.apply(closeButton,24f,if(isLight) 0xC8FFFFFF.toInt() else 0xC82A2B36.toInt(),if(isLight) Color.WHITE else ReferenceUi.CONTROL,pages)
        LiquidGlass.touch(closeButton)
        searchRow.addView(closeButton,LinearLayout.LayoutParams(dp(48),dp(48)).apply { marginStart=dp(10) })

        val barRow=LinearLayout(this)
        val tabs=TabBar(this,pages,isLight) { index -> barRow.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);showTab(index,true) }
        barRow.addView(tabs,LinearLayout.LayoutParams(0,-1,1f))
        val addBtn=CircleAction(this,"+",Color.TRANSPARENT,ReferenceUi.ON_ACCENT,0).apply {
            setOnClickListener { when(tab) { TabBar.TASKS -> addTask();TabBar.WIDGETS -> pinWidget();else -> addChooser(it) } }
        }
        LiquidGlass.apply(addBtn,TabBar.HEIGHT/2,(ReferenceUi.ACCENT and 0xFFFFFF) or 0xD9000000.toInt(),ReferenceUi.ACCENT,pages)
        LiquidGlass.touch(addBtn)
        barRow.addView(addBtn,LinearLayout.LayoutParams(dp(TabBar.HEIGHT.toInt()),-1).apply { marginStart=dp(10) })
        dock.addView(barRow,FrameLayout.LayoutParams(-1,dp(TabBar.HEIGHT.toInt())))
        dock.addView(searchRow,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL))
        container.addView(dock,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM).apply { setMargins(dp(16),0,dp(16),dp(10)) })

        /** The search field takes the place of the bar while it is in use. */
        fun search(open:Boolean,animate:Boolean=true) {
            searching=open
            val (shown,hidden)=if(open) searchRow to barRow else barRow to searchRow
            val ms=if(animate) ReferenceUi.duration() else 0L
            shown.visibility=View.VISIBLE
            for(v in listOf(shown,hidden)) v.animate().cancel()
            if(ms==0L) { shown.alpha=1f;shown.scaleX=1f;hidden.visibility=View.GONE }
            else {
                shown.alpha=0f;shown.scaleX=.94f;shown.animate().alpha(1f).scaleX(1f).setDuration(ms).setInterpolator(ReferenceUi.EASE_OUT).withEndAction(null)
                hidden.animate().alpha(0f).setDuration(ms/2).withEndAction { hidden.visibility=View.GONE }
            }
            if(!open) { ReferenceUi.hideKeyboard(this);if(search.text.isNotEmpty()) search.setText("");search.clearFocus() }
            onBack(if(open) { { search(false) } } else if(tab!=TabBar.DAYS) { { showTab(TabBar.DAYS,true) } } else null)
        }
        searchButton.setOnClickListener {
            ReferenceUi.press(it);openRow?.close();search(true);search.requestFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        closeButton.setOnClickListener { ReferenceUi.press(it);search(false) }
        if(pendingFocusSearch) tab=TabBar.DAYS
        setContentView(container);container.requestApplyInsets()
        /** Runs [work] once nothing moves and nobody waits: the opening arc has the processor to itself. */
        fun still(wait:Long,tries:Int=20,work:()->Unit) {
            container.postDelayed({
                if(tries>0 && V7PosterView.moving) still(100L,tries-1,work)
                else android.os.Looper.myQueue().addIdleHandler { if(container.isAttachedToWindow && !isFinishing && !isDestroyed) work();false }
            },wait)
        }
        ReferenceUi.afterFirstFrame(container) {
            still(1_200L) {
                if(!DeviceTier.low) {
                    V7PosterView.warmForms(this,container.width,container.height) // forms reach behind the system bars
                    val sample=settingsSample
                    pickableWidgetThemes(settingsWidgetTheme).forEach {
                        ReferenceUi.widgetThemePreview(applicationContext,it,sample,ReferenceUi.glassLevel)
                    }
                }
                if(tab==TabBar.DAYS && !searching && !ReferenceUi.hasOpenSheets(this)) Welcome.next(this,store) { if(!isDestroyed && !isFinishing) showHome() }
                (application as? App)?.tidy(2_500L) // opening the app leaves some 14 MB of scraps
            }
        }
        val focusSearch=pendingFocusSearch
        if(focusSearch) {
            pendingFocusSearch=false;searchRow.visibility=View.VISIBLE
            search.requestFocus()
            // On a cold start the window isn't focused yet and an immediate show is dropped.
            search.postDelayed({
                if(!isDestroyed && !isFinishing && search.isAttachedToWindow) {
                    search.requestFocus()
                    if(Build.VERSION.SDK_INT>=30) search.windowInsetsController?.show(android.view.WindowInsets.Type.ime())
                    else getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(search,0)
                }
            },250)
        } else root.requestFocus()

        var sorted=emptyList<Event>()
        var filterV7:((List<Event>)->Unit)?=null
        fun populate(reload:Boolean=false) {
            openRow?.close(false);openRow=null
            if(reload) {
                val saved=store.events()
                val all=saved.filterNot(store::isArchived)
                settingsSample=all.firstOrNull() ?: saved.firstOrNull()
                sorted=if(store.sortByName()) all.sortedBy { it.title.lowercase(java.util.Locale.ROOT) } else Countdown.sorted(all)
                filterV7=null
            }
            val events=if(query.isEmpty()) sorted else sorted.filter {
                listOf(it.title,it.notes,it.location).any { field -> Lang.finds(field,query) }
            }
            if(isV7 && events.isNotEmpty() && filterV7!=null) {
                if(list.getChildAt(0)?.tag !in setOf("v7_hero_card","v7_upcoming_list")) list.removeAllViews()
                filterV7!!(events)
                return
            }
            list.removeAllViews()
            activeV7Poster?.apply {
                setOnClickListener(null);setOnLongClickListener(null)
                isClickable=false;isLongClickable=false
            }
            if(events.isEmpty()) {
                // While searching the keyboard covers the lower half, so answers go right under the title.
                if(isV7) list.space(if(query.isBlank()) 310 else 6)
                list.foreground=null
                val quick=if(query.isNotBlank()) QuickAdd.parse(query,now=java.time.LocalTime.now()) else null
                if(quick!=null) {
                    val quickGroup=ReferenceUi.lineGroup(list).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(6) }
                    ReferenceUi.lineRow(quickGroup,QuickAdd.suggestionLabel(quick),"",R.drawable.ic_line_cal,chevron=true,titleColor=accent) {
                        ReferenceUi.hideKeyboard(this)
                        val prefill=EventCodec.encode(quick).toString()
                        // Clear the sentence so the new event shows on return and can't be added twice.
                        search.setText("");search.clearFocus()
                        startActivity(Intent(this,EventEditorActivity::class.java).putExtra("prefill_event",prefill))
                    }.apply { tag="home_quick_add_row" }
                } else if(query.isNotBlank()) {
                    ReferenceUi.lineGroup(list).addView(text(tr("Không có sự kiện nào khớp."),14f,muted).apply { tag="home_no_match";setPadding(dp(18),dp(16),dp(18),dp(16)) })
                } else if(isDawn) {
                    val empty=LinearLayout(this).apply {
                        orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
                        setPadding(dp(20),dp(48),dp(20),dp(36))
                    }
                    empty.addView(DawnArt.PostmarkView(this,if(isLight) ReferenceUi.MUTED else DawnArt.STAR_CREAM),LinearLayout.LayoutParams(dp(240),dp(156)))
                    empty.addView(text(tr("Chưa có sự kiện. Chạm + để thêm."),14f,muted).apply {
                        gravity=Gravity.CENTER;setPadding(0,dp(18),0,0)
                    })
                    list.addView(empty,LinearLayout.LayoutParams(-1,-2))
                } else {
                    list.addView(text(tr("Chưa có sự kiện. Chạm + để thêm."),14f,muted).apply { setPadding(dp(20),dp(22),dp(20),dp(22)) })
                }
            } else if(isV7) {
                list.foreground=null
                val applyFilter=filterV7 ?: populateV7(list,sorted,isLight) { populate(reload=true) }.also { filterV7=it }
                applyFilter(events)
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
        fun build(index:Int):View = when(index) {
            TabBar.TASKS -> tasksPage()
            TabBar.WIDGETS -> widgetsPage()
            else -> settingsPage()
        }.apply {
            tag="tab_page_$index"
            val y=pageScroll[index]
            if(y>0) findViewWithTag<View>(ReferenceUi.SHEET_BODY).addOnLayoutChangeListener(object:View.OnLayoutChangeListener {
                override fun onLayoutChange(v:View,l:Int,t:Int,r:Int,b:Int,ol:Int,ot:Int,or:Int,ob:Int) { v.removeOnLayoutChangeListener(this);v.post { (v.parent as? ScrollView)?.scrollTo(0,y) } }
            })
        }
        val made=IntArray(TabBar.SIZE) // App.changes when the page was made
        builtWidgets=null
        fun make(index:Int)=build(index).also {
            tabPages[index]?.let(pages::removeView);tabPages[index]=it;made[index]=App.changes
            if(index==TabBar.WIDGETS) builtWidgets=widgetIds()
            pages.addView(it,FrameLayout.LayoutParams(-1,-1));clearOfDock(it)
        }
        fun place(index:Int) {
            tab=index
            if(index==TabBar.SETTINGS) Updates.seen(this)
            tabs.mark(TabBar.SETTINGS,!store.explored() || Updates.unseen(this))
            tabs.mark(TabBar.TASKS,StudyPlan.all(store.events().filterNot { it.archived }+store.inbox()).any { !it.day.isAfter(LocalDate.now()) })
            addBtn.text=when(index) { TabBar.TASKS -> tr("Thêm việc");TabBar.WIDGETS -> tr("Thêm widget");else -> tr("＋  Thêm sự kiện") }
            onBack(if(index!=TabBar.DAYS) { { showTab(TabBar.DAYS,true) } } else null)
            if(isV7) ReferenceUi.applySystemBars(window,light=isLight && (index!=TabBar.DAYS || scroll.scrollY>(activeV7Poster?.height ?: 0)*.55f),barColor=Color.TRANSPARENT)
        }
        showTab={ index,animate ->
            val old=tabPages[tab]
            if(index==tab && old!=null && animate) (if(index==TabBar.DAYS) scroll else old.findViewWithTag<ScrollView>("sheet_scroll")).smoothScrollTo(0,0)
            else {
                openRow?.close();if(searching) search(false)
                val step=index-tab
                // What was ticked or added on another page shows on the one you come back to.
                if(index==TabBar.DAYS) { if(animate) populate(reload=true) }
                else if(tabPages[index]==null || index==TabBar.TASKS && made[index]!=App.changes) make(index)
                else if(index==TabBar.SETTINGS && made[index]!=App.changes) { made[index]=App.changes;settingsFolds?.again() }
                val new=tabPages[index]!!
                place(index);tabs.select(index,animate)
                for(page in tabPages) if(page!=null && page!==new && page!==old) page.visibility=View.GONE
                new.visibility=View.VISIBLE;new.animate().cancel()
                if(!animate || ReferenceUi.duration()==0L) { new.alpha=1f;new.translationX=0f;if(old!==new) old?.visibility=View.GONE }
                else {
                    val shift=dp(28)*Integer.signum(step).toFloat()
                    pages.bringChildToFront(new)
                    new.alpha=0f;new.translationX=shift
                    new.animate().withLayer().alpha(1f).translationX(0f).setDuration(280L).setInterpolator(ReferenceUi.EASE_OUT).withEndAction {
                        for(page in tabPages) if(page!=null && page!==tabPages[tab]) page.visibility=View.GONE
                    }
                }
            }
        }
        // Q-188: the other pages are made while nobody waits for them, one per idle moment, so the first tap on each is as quick as the next.
        fun ready(pagesLeft:List<Int>) {
            if(pagesLeft.isNotEmpty()) still(if(pagesLeft.size==3) 1_200L else 150L) {
                val index=pagesLeft.first();if(tabPages[index]==null) make(index).visibility=View.INVISIBLE
                ready(pagesLeft.drop(1))
            }
        }
        if(!DeviceTier.low) ready(listOf(TabBar.TASKS,TabBar.SETTINGS,TabBar.WIDGETS))
        search(query.isNotEmpty() || focusSearch,animate=false)
        if(tab==TabBar.DAYS) { tabs.select(tab,false);place(tab) } else showTab(tab,false)
        if(searching) onBack { search(false) }
        built=stamp()
        populate(reload=true);search.addTextChangedListener(object:android.text.TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { query=s.toString();populate();if(isV7) scroll.scrollTo(0,0) }
            override fun afterTextChanged(s:android.text.Editable?) {}
        })
    }
    private fun populateV7(parent:LinearLayout,events:List<Event>,isLight:Boolean,changed:()->Unit):(List<Event>)->Unit {
        val container=V7UpcomingListLayout(this,isLight).apply { tag="v7_upcoming_list" }
        // Under the heading "Đã qua" a row says "5 ngày". Sorted by name there is no such heading, and the line with the date says it:
        // in the column of units it pushed every number away from the edge.
        val byName=store.sortByName()
        val counts=events.associate { it.id to v7RowCount(it) }
        val sections=mutableListOf<Pair<View,List<Pair<Long,View>>>>()
        val measurePaint=android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,12f,resources.displayMetrics)
        }
        var maxUnitPx=0
        events.forEach { e ->
            val u=counts.getValue(e.id).second
            if(u.isNotBlank()) {
                val w=kotlin.math.ceil(measurePaint.measureText(u).toDouble()).toInt()+dp(6)
                if(w>maxUnitPx) maxUnitPx=w
            }
        }

        val groups:List<Pair<String,List<Event>>> = if(byName) {
            listOf(tr("Theo tên") to events)
        } else {
            val buckets=LinkedHashMap<String,MutableList<Event>>()
            events.forEach { e ->
                val occ=Countdown.occurrence(e)
                val rawDays=Countdown.daysUntil(occ.date,Countdown.eventClock(e,java.time.Clock.systemDefaultZone()))
                val key=when {
                    occ.past -> tr("ĐÃ QUA")
                    rawDays<=7L -> tr("TUẦN NÀY")
                    rawDays<=30L -> tr("THÁNG NÀY")
                    else -> tr("XA HƠN")
                }
                buckets.getOrPut(key) { mutableListOf() }.add(e)
            }
            buckets.entries.map { it.key to it.value }
        }

        val labelColor=ReferenceUi.MUTED
        val starXs=floatArrayOf(14f,19f,16f,12f,15f)
        var rowIndex=0
        groups.forEachIndexed { gIdx,(groupTitle,items) ->
            val header=text(groupTitle,11.5f,labelColor).apply {
                tag="v7_group_header"
                typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                isAllCaps=true;letterSpacing=0.18f;maxLines=1
                setPadding(dp(30),dp(if(gIdx==0) 16 else 12),dp(6),dp(4))
            }
            val rows=items.map { e ->
                val sx=starXs[rowIndex%starXs.size]
                rowIndex++
                val swipe=v7UpcomingRow(e,isLight,sx,maxUnitPx,counts.getValue(e.id),changed)
                container.registerRow(swipe,sx)
                e.id to swipe
            }
            sections.add(header to rows)
        }
        var heroId:Long?=null
        return { matches ->
            val searching=query.isNotBlank()
            val hero=matches.first()
            if(searching) {
                // Every match is a row: a big first match would push the others under the keyboard.
                heroId=null
                if(parent.getChildAt(0)?.tag=="v7_hero_card") parent.removeViewAt(0)
                activeV7Poster?.apply {
                    setOnClickListener(null);setOnLongClickListener(null)
                    isClickable=false;isLongClickable=false
                }
            } else if(hero.id!=heroId || parent.getChildAt(0)?.tag!="v7_hero_card") {
                heroId=hero.id
                if(parent.getChildAt(0)?.tag=="v7_hero_card") parent.removeViewAt(0)
                val card=v7PosterCount(this,hero,isLight).apply {
                    tag="v7_hero_card";isClickable=true;isFocusable=true
                    setOnClickListener { ReferenceUi.press(this);editor(hero.id) }
                    setOnLongClickListener { showStampMenu(this,hero,changed);true }
                    if(hero.checklist.isNotEmpty()) findViewWithTag<View>("v7_hero_date").apply {
                        contentDescription=tr("Việc cần làm");setOnClickListener { ReferenceUi.press(this);showChecklistSheet(hero,changed=changed) }
                        setPadding(dp(16),dp(10),0,dp(10)) // room for a finger
                    }
                }
                activeV7Poster?.apply {
                    setOnClickListener { card.performClick() }
                    setOnLongClickListener { card.performLongClick() }
                }
                parent.addView(card,0,LinearLayout.LayoutParams(-1,-2).apply { marginStart=dp(6);marginEnd=dp(6) })
            }
            // Filtering preserves the original order. Detach only rows that disappear.
            val ids=(if(searching) matches else matches.drop(1)).mapTo(hashSetOf()) { it.id }
            container.background=if(searching) ReferenceUi.lineGroupFill(parent) else null
            container.setPadding(0,0,if(searching) dp(8) else 0,if(searching) dp(8) else 0)
            val visible=linkedSetOf<View>()
            for((header,rows) in sections) {
                for((id,row) in rows) if(id in ids) { visible.add(header);visible.add(row) }
            }
            for(i in container.childCount-1 downTo 0)
                if(container.getChildAt(i) !in visible) container.removeViewAt(i)
            visible.forEachIndexed { index,view ->
                if(view.parent==null) container.addView(view,index,LinearLayout.LayoutParams(-1,-2))
            }
            if(visible.isEmpty()) parent.removeView(container)
            else if(container.parent==null) parent.addView(container,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(6) })
        }
    }
    private fun v7RowCount(e:Event):Triple<String,String,Boolean> {
        val occ=Countdown.occurrence(e)
        // The last day counts in hours, like the widgets and the big number.
        posterTimeLeft(e,Countdown.eventClock(e,java.time.Clock.systemDefaultZone()),occ)?.let { return Triple(it.text,it.label,false) }
        val days=Countdown.countedDays(e)
        val rawDays=Countdown.daysUntil(occ.date,Countdown.eventClock(e,java.time.Clock.systemDefaultZone()))
        val absDays=kotlin.math.abs(days)
        return when {
            rawDays==0L && occ.past -> Triple(tr("Đã qua"),"",true)
            rawDays==0L -> Triple(tr(e.todayMessage.ifBlank { "Hôm nay" }),"",true)
            occ.past && e.after==AfterPolicy.ZERO -> Triple("0",Countdown.dayUnit(e,0),false)
            else -> Triple(absDays.toString(),Countdown.dayUnit(e,absDays),false)
        }
    }
    private fun v7UpcomingRow(e:Event,isLight:Boolean,starXDp:Float,unitColPx:Int,count:Triple<String,String,Boolean>,changed:()->Unit):SwipeEventRow {
        val starColor=WidgetRenderer.posterAccent(e,isLight)
        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(56);setPadding(0,dp(8),dp(6),dp(8)) // ends on the same edge as the big number above
            contentDescription=e.title
        }
        row.addView(V7StarGlyphView(this,starColor,starXDp).apply { tag="v7_star_${e.id}" },LinearLayout.LayoutParams(dp(30),dp(36)))

        val middle=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        middle.addView(text(e.title,15.5f,ReferenceUi.TEXT).apply {
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2).toFloat(),1f)
            if(Build.VERSION.SDK_INT>=29) breakStrategy=android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY
        })
        val sub=Countdown.metaLine(e).let { if(store.sortByName() && Countdown.occurrence(e).past && !count.third) Countdown.passed(it) else it }
        if(sub.isNotBlank()) {
            val line=text(sub,12f,muted).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END }
            middle.addView(line,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(2) })
            // The line that tells how the tasks are going opens them, like on the first day; the lower half of the row belongs to it.
            if(e.checklist.isNotEmpty()) {
                line.tag="v7_tasks_${e.id}";line.contentDescription="$sub, ${tr("Việc cần làm")}"
                line.setOnClickListener { if(openRow?.isRevealed==true) openRow?.close() else { ReferenceUi.press(row);showChecklistSheet(e,changed=changed) } }
                row.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ ->
                    row.touchDelegate=android.view.TouchDelegate(android.graphics.Rect(middle.left,middle.top+line.top-dp(2),middle.right,row.height),line)
                }
            }
        }
        row.addView(middle,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(10) })

        val (numText,unitText,isToday)=count
        val counter=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM or Gravity.END;isBaselineAligned=false }
        counter.addView(text(numText,if(isToday) 14f else 26f,ReferenceUi.TEXT).apply {
            typeface=if(isToday) Typeface.create("sans-serif-medium",Typeface.NORMAL) else if(isLight) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
            fontFeatureSettings="tnum";letterSpacing=-0.025f;maxLines=1;gravity=Gravity.END
            if(!isToday) minWidth=dp(40)
            else { maxWidth=resources.displayMetrics.widthPixels/3;maxLines=2;ellipsize=TextUtils.TruncateAt.END }
        },LinearLayout.LayoutParams(-2,-2))
        if(unitText.isNotBlank()) {
            counter.addView(text(unitText,12f,muted).apply {
                maxLines=1;gravity=Gravity.START;setPadding(dp(6),0,0,dp(2))
            },LinearLayout.LayoutParams(unitColPx,-2))
        }
        row.addView(counter,LinearLayout.LayoutParams(-2,-2))

        lateinit var swipe:SwipeEventRow
        val gone={ ReferenceUi.collapse(swipe,changed) }
        val actions=listOf(
            SwipeEventRow.Action(tr("Xóa"),"delete",Color.rgb(235,49,58)) { confirmDelete(e,false,gone) },
            SwipeEventRow.Action(tr("Chia sẻ"),"share",Color.rgb(239,128,32)) { ReferenceUi.hideKeyboard(this);EventShare.show(this,e) },
            SwipeEventRow.Action(tr("Lưu trữ"),"archive",Color.rgb(65,96,146)) { store.archive(e,true);CalendarSync.syncSingleEvent(this,e.id);eventsChanged("Lưu trữ");gone() }
        )
        swipe=SwipeEventRow(this,row,actions,Color.TRANSPARENT,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },
            onHold={ if(!it.isRevealed) showStampMenu(it,e,changed) },
            onTap={ editor(e.id) })
        return swipe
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
            SwipeEventRow.Action(tr("Lưu trữ"),"archive",Color.rgb(65,96,146)) { store.archive(e,true);CalendarSync.syncSingleEvent(this,e.id);eventsChanged("Lưu trữ");gone() }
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
        val rawDays=Countdown.daysUntil(occ.date,Countdown.eventClock(e,java.time.Clock.systemDefaultZone()))
        val absDays=kotlin.math.abs(days)
        val rowSurface=if(onLightPaper) ReferenceUi.MAGAZINE_PAPER else ReferenceUi.BACKGROUND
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
        val sub=Countdown.metaLine(e)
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
            SwipeEventRow.Action(tr("Lưu trữ"),"archive",Color.rgb(65,96,146)) { store.archive(e,true);CalendarSync.syncSingleEvent(this,e.id);eventsChanged("Lưu trữ");gone() }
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
        val rawDays=Countdown.daysUntil(occ.date,Countdown.eventClock(e,java.time.Clock.systemDefaultZone()))
        val absDays=kotlin.math.abs(days)
        val remainingDots=if(occ.past || rawDays<=0L) 0 else absDays.toInt()
        val surface=ReferenceUi.BACKGROUND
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
        val sub=Countdown.metaLine(e)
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
            occ.past -> { numText=absDays.toString();unitText="${Countdown.dayUnit(e,absDays)} ${tr("đã qua")}";numSp=28f }
            else -> { numText=absDays.toString();unitText=Countdown.dayUnit(e,absDays);numSp=28f }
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
            SwipeEventRow.Action(tr("Lưu trữ"),"archive",Color.rgb(65,96,146)) { store.archive(e,true);CalendarSync.syncSingleEvent(this,e.id);eventsChanged("Lưu trữ");gone() }
        )
        swipe=SwipeEventRow(this,row,actions,surface,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },
            onTap={ editor(e.id) })
        return swipe
    }
    private fun showStampMenu(anchor:View,e:Event,changed:()->Unit) {
        ReferenceUi.press(anchor);ReferenceUi.hideKeyboard(this)
        val items=mutableListOf<ReferenceUi.Action>()
        items.add(ReferenceUi.Action(tr("Việc cần làm"),ReferenceUi.TEXT) { showChecklistSheet(e,changed=changed) })
        if(e.location.isNotBlank()) items.add(ReferenceUi.Action(tr("Mở bản đồ"),ReferenceUi.TEXT) { MapsLink.open(this,e.location) })
        items.add(ReferenceUi.Action(tr("Chia sẻ"),ReferenceUi.TEXT) { EventShare.show(this,e) })
        items.add(ReferenceUi.Action(tr("Lưu trữ"),ReferenceUi.TEXT) { store.archive(e,true);CalendarSync.syncSingleEvent(this,e.id);eventsChanged("Lưu trữ");changed() })
        items.add(ReferenceUi.Action(tr("Xóa"),ReferenceUi.RED) { confirmDelete(e,false,changed) })
        ReferenceUi.menu(this,anchor,items)
    }
    private fun showChecklistSheet(event:Event,typing:Boolean=false,changed:()->Unit) {
        var current=event
        TaskSheet.show(this,event,typing,::askNotifications) { items -> current=saveTasks(current,items);changed() }
    }
    private fun saveTasks(event:Event,items:List<CheckItem>):Event = store.save(event.copy(checklist=items)).also {
        if(it.id!=Event.INBOX) CalendarSync.syncSingleEvent(this,it.id)
        eventsChanged("Việc cần làm")
    }
    private fun openEvents()=Countdown.sorted(store.events().filterNot { it.archived || Countdown.occurrence(it).past })
    private fun tasksPage()=ReferenceUi.page(this,tr("Việc")) { body ->
        lateinit var fill:()->Unit
        fill={
            TaskSheet.page(this,body,listOf(store.inbox())+openEvents(),{ event,item,next ->
                store.find(event.id)?.let { fresh ->
                    val list=fresh.checklist.toMutableList();val at=list.indexOf(item)
                    if(at>=0) { if(next==null) list.removeAt(at) else list[at]=next;saveTasks(fresh,StudyPlan.sorted(list,Countdown.occurrence(fresh).date)) }
                }
                // A tick stays where it is, struck through, until you come back to this page.
                if(next==null || next.done==item.done) { fill();if(next!=null && StudyPlan.time(next)!=null) askNotifications() }
            },{ event,typing -> store.find(event.id)?.let { showChecklistSheet(it,typing) { fill() } } })
        }
        fill()
    }
    /** Q-200: straight to writing. A task needs no event; those of an event are written in its own list. */
    private fun addTask()=showChecklistSheet(store.inbox(),typing=true) { showTab(TabBar.TASKS,false) }
    /** From a task on a widget or a reminder. [live]: the app is already on screen. */
    private fun openTasks(id:Long,live:Boolean=false):Boolean {
        if(!intent.getBooleanExtra("tasks",false)) return false
        if(id==Event.INBOX) { tab=TabBar.TASKS;if(live) showHome();return true }
        val event=store.events().find { it.id==id && it.checklist.isNotEmpty() } ?: return false
        window.decorView.post { if(!isDestroyed && !isFinishing) showChecklistSheet(event) {} }
        return true
    }
    private fun divider(parent:LinearLayout) {
        parent.addView(View(this).apply { setBackgroundColor(ReferenceUi.SEPARATOR) },LinearLayout.LayoutParams(-1,(.5f*resources.displayMetrics.density).toInt().coerceAtLeast(1)).apply { marginStart=dp(16) })
    }
    private fun upcomingRow(e:Event,changed:()->Unit):SwipeEventRow {
        val occ=Countdown.occurrence(e)
        val days=Countdown.countedDays(e)
        val rawDays=Countdown.daysUntil(occ.date,Countdown.eventClock(e,java.time.Clock.systemDefaultZone()))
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
        val sub=Countdown.metaLine(e)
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
            occ.past -> { numText=absDays.toString();unitText="${Countdown.dayUnit(e,absDays)} ${tr("đã qua")}";numSp=30f }
            else -> { numText=absDays.toString();unitText=Countdown.dayUnit(e,absDays);numSp=30f }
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
            SwipeEventRow.Action(tr("Lưu trữ"),"archive",Color.rgb(65,96,146)) { store.archive(e,true);CalendarSync.syncSingleEvent(this,e.id);eventsChanged("Lưu trữ");gone() }
        )
        val surface=ReferenceUi.BACKGROUND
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
            store.archive(e,!archived);CalendarSync.syncSingleEvent(this,e.id);eventsChanged(if(archived) "Khôi phục" else "Lưu trữ");gone()
        })
        swipe=SwipeEventRow(this,row,actions,if(archived) ReferenceUi.ELEVATED else ReferenceUi.GROUP,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },onTap={ editor(e.id) })
        return swipe
    }
    private fun confirmDelete(e:Event,archived:Boolean,changed:()->Unit) {
        ReferenceUi.sheet(this,tr("Xóa “%s”?",e.title)) { body,close ->
            ReferenceUi.note(body,tr("Không thể hoàn tác việc xóa. Bạn có thể lưu trữ sự kiện để giữ lại dữ liệu."))
            val group=ReferenceUi.group(body)
            ReferenceUi.row(group,tr("Xóa"),icon="×",color=Color.rgb(255,69,58)) { store.delete(e.id);CalendarSync.syncSingleEvent(this,e.id,deleted=true);eventsChanged("Xóa");close();changed() }
            if(!archived) ReferenceUi.row(group,tr("Lưu trữ thay thế"),icon="▤",color=accent) { store.archive(e,true);CalendarSync.syncSingleEvent(this,e.id);eventsChanged("Lưu trữ");close();changed() }
            ReferenceUi.row(ReferenceUi.group(body),tr("Hủy"),color=ReferenceUi.TEXT) { close() }
        }
    }
    private fun eventsChanged(reason:String) { WidgetEngine.refreshSoon(this,reason);ReminderScheduler.reschedule(this) }
    private fun themedSheet(surface:String,title:String,applyOnBack:Boolean=true,onClosed:()->Unit={},build:(LinearLayout,()->Unit,(String,Boolean,()->Unit)->Unit)->Unit):Dialog {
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
            onClosed()
        }
        return result
    }
    private fun showMonth() {
        themedSheet("month",tr("Theo tháng")) { body,_,_ ->
            MonthSheet.fill(this,body,{ store.events().filterNot { store.isArchived(it) }+store.inbox() },
                { editor(it.id) },{ event -> (store.find(event.id) ?: event).let { showChecklistSheet(it) {} } },
                { day -> startActivity(Intent(this,EventEditorActivity::class.java).putExtra("prefill_event",EventCodec.encode(store.newEvent().copy(date=day)).toString())) })
        }
    }
    private fun showArchive() {
        themedSheet("archive",tr("Đã lưu trữ")) { body,_,_ ->
            body.setOnClickListener { openRow?.close() }
            fun render() {
                openRow?.close(false);openRow=null;body.removeAllViews()
                val events=store.events().filter { store.isArchived(it) }
                val sorted=if(store.sortByName()) events.sortedBy { it.title.lowercase(java.util.Locale.ROOT) } else Countdown.sorted(events)
                if(sorted.isNotEmpty()) {
                    val group=ReferenceUi.group(body)
                    sorted.forEachIndexed { i,e -> group.addView(eventRow(e,true) { render();showHome() },LinearLayout.LayoutParams(-1,-2));if(i<sorted.lastIndex) divider(group) }
                }
                ReferenceUi.lineNote(body,if(sorted.isEmpty()) tr("Chưa cất sự kiện nào. Ở trang chủ, vuốt một sự kiện sang trái rồi chọn Lưu trữ: sự kiện được giữ lại và ẩn khỏi widget.")
                    else tr("Sự kiện đã lưu trữ được giữ lại và ẩn khỏi widget. Vuốt để khôi phục hoặc xóa."))
            }
            render()
        }
    }
    private fun defaultOptions(body:LinearLayout) {
        fun render() {
            body.removeAllViews()
            val defaults=store.defaults()
            val group=ReferenceUi.lineGroup(body)
            ReferenceUi.lineRow(group,tr("Nhắc trước"),if(defaults.reminders.isEmpty()) tr("Không") else tr("%s mốc",defaults.reminders.size)) {
                val offsets=listOf(0L,300L,900L,3600L,86400L,172800L,604800L,2592000L)
                ReferenceUi.multiChoices(this,tr("Nhắc trước"),listOf(tr("Đúng thời điểm"),tr("5 phút"),tr("15 phút"),tr("1 giờ"),tr("1 ngày"),tr("2 ngày"),tr("1 tuần"),tr("30 ngày")),BooleanArray(offsets.size) { offsets[it] in store.defaults().reminders }) { selected ->
                    store.setDefaults(store.defaults().copy(reminders=offsets.filterIndexed { i,_ -> selected[i] }));render()
                }
            }
            // Long values: under the title, so neither gets squeezed.
            ReferenceUi.lineRow(group,tr("Sau khi đến hạn")) {
                ReferenceUi.choices(this,tr("Sau khi đến hạn"),AfterPolicy.entries.map { it.label },store.defaults().after.ordinal) { i ->
                    fun applyPolicy() { store.setDefaults(store.defaults().copy(after=AfterPolicy.entries[i]));render() }
                    if(AfterPolicy.entries[i]==AfterPolicy.DELETE) ReferenceUi.confirm(this,tr("Xóa sau hạn"),tr("Các sự kiện mới dùng mặc định này sẽ tự xóa sau khi đến hạn. Không thể hoàn tác."),tr("Dùng mặc định này"),true) { applyPolicy() } else applyPolicy()
                }
            }.subtitle=defaults.after.label
            ReferenceUi.lineRow(group,tr("Thông điệp ngày đến")) {
                ReferenceUi.input(this,tr("Thông điệp ngày đến"),store.defaults().todayMessage,tr("Hôm nay")) { value -> store.setDefaults(store.defaults().copy(todayMessage=value.ifBlank { tr("Hôm nay") }.take(40)));render() }
            }.subtitle=tr(defaults.todayMessage)
            ReferenceUi.lineRow(group,tr("Điều chỉnh đếm"),if(defaults.excludedWeekdays.isEmpty() && defaults.excludedDates.isEmpty()) tr("Không") else tr("%s thứ · %s ngày",defaults.excludedWeekdays.size,defaults.excludedDates.size)) { showDefaultModifiers { render() } }
            val selected=defaultUnits(defaults)
            ReferenceUi.lineRow(group,tr("Đơn vị"),if(defaults.display==DisplayMode.AUTO) DisplayMode.AUTO.label else selected.joinToString(" + ") { it.label }) {
                ReferenceUi.multiChoices(this,tr("Đơn vị mặc định"),CountUnit.entries.map { it.label.replaceFirstChar(Char::uppercase) },BooleanArray(CountUnit.entries.size) { CountUnit.entries[it] in defaultUnits(store.defaults()) }) { checked ->
                    val units=CountUnit.entries.filterIndexed { i,_ -> checked[i] }.toSet().ifEmpty { setOf(CountUnit.DAYS) }
                    store.setDefaults(store.defaults().copy(display=DisplayMode.CUSTOM,units=units));render()
                }
            }
            ReferenceUi.lineRow(group,tr("Định dạng ngày"),defaults.dateStyle.label) {
                ReferenceUi.choices(this,tr("Định dạng ngày"),DateStyle.entries.map { it.label },store.defaults().dateStyle.ordinal) { i -> store.setDefaults(store.defaults().copy(dateStyle=DateStyle.entries[i]));render() }
            }
            val toggles=ReferenceUi.lineGroup(body)
            ReferenceUi.lineToggle(toggles,tr("Hiển thị ngày"),defaults.showDate) { store.setDefaults(store.defaults().copy(showDate=it)) }
            ReferenceUi.lineToggle(toggles,tr("Thông báo"),defaults.notify) { store.setDefaults(store.defaults().copy(notify=it)) }
            ReferenceUi.lineNote(body,tr("Các thay đổi này áp dụng cho sự kiện tạo mới."))
            ReferenceUi.lineRow(ReferenceUi.lineGroup(body),tr("Đặt lại mặc định"),titleColor=accent) {
                ReferenceUi.confirm(this,tr("Đặt lại mặc định?"),tr("Sự kiện đang có được giữ nguyên."),tr("Đặt lại"),false) { store.setDefaults(Event(0,tr("Mặc định"),LocalDate.now().plusDays(14)));render() }
            }
        }
        render()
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
        else askPermissions(arrayOf(Manifest.permission.READ_CALENDAR),81)
    }
    private fun openCalendarSelection(sources:List<CalendarImport.Source>) {
        if(importCalendars==null) { importCalendars=sources.map { it.id }.toSet() }
        importCalendars=importCalendars!!.intersect(sources.map { it.id }.toSet())
        var candidates=emptyList<CalendarImport.Candidate>()
        var generation=0
        themedSheet("import",tr("Nhập từ lịch"),applyOnBack=false) { body,close,done ->
            fun updateDone() {
                val selected=candidates.filter { it.key in importSelection }
                done(if(selected.isEmpty()) tr("Nhập") else tr("Nhập (%s)",selected.size),selected.isNotEmpty()) {
                    runCatching {
                        val fresh=CalendarImport.unique(selected,store.events())
                        fresh.forEach { store.saveNew(it.event) };importSelection.clear();eventsChanged("Nhập lịch");close();showHome()
                        Toast.makeText(this,tr("Đã nhập %s mốc",fresh.size),Toast.LENGTH_LONG).show()
                    }.onFailure { error(it) }
                }
            }
            fun render(reload:Boolean=false) {
                if(reload) {
                    val request=++generation
                    val start=importStart;val end=importEnd;val calendars=importCalendars!!
                    done(tr("Nhập"),false) {}
                    readCalendar({ CalendarImport.read(contentResolver,start,end,calendars,store.events()) }) {
                        if(request==generation && body.isAttachedToWindow) { candidates=it;render() }
                    }
                    return
                }
                importSelection.retainAll(candidates.map { it.key }.toSet())
                body.removeAllViews()
                val range=ReferenceUi.lineGroup(body)
                ReferenceUi.lineRow(range,tr("Ngày bắt đầu"),Countdown.formatDate(importStart),R.drawable.ic_line_cal) {
                    ReferenceUi.date(this,tr("Ngày bắt đầu"),importStart) { date ->
                        importStart=date
                        if(importEnd<date) { importEnd=date }
                        render(true)
                    }
                }.apply { valuePill=true;showChevron=false }
                ReferenceUi.lineRow(range,tr("Ngày kết thúc"),Countdown.formatDate(importEnd),R.drawable.ic_line_cal) {
                    ReferenceUi.date(this,tr("Ngày kết thúc"),importEnd) { date ->
                        importEnd=date
                        if(importStart>date) { importStart=date }
                        render(true)
                    }
                }.apply { valuePill=true;showChevron=false }
                ReferenceUi.lineRow(range,tr("Lịch đã chọn"),"${importCalendars!!.size}/${sources.size}",R.drawable.ic_line_layers) {
                    ReferenceUi.multiChoices(this,tr("Chọn lịch"),sources.map { it.label },BooleanArray(sources.size) { sources[it].id in importCalendars!! }) { checked ->
                        importCalendars=sources.filterIndexed { i,_ -> checked[i] }.map { it.id }.toSet();runCatching { render(true) }.onFailure { error(it) }
                    }
                }
                ReferenceUi.lineRow(range,tr("Nhập từ tệp .ics"),"",R.drawable.ic_line_doc) { pickIcsFile() }.tag="import_ics_btn"
                if(candidates.isEmpty()) ReferenceUi.note(body,if(sources.isEmpty()) tr("Không tìm thấy lịch có thể đọc trên thiết bị.") else tr("Không có mốc mới trong khoảng ngày này. Hãy chọn lịch hoặc thay đổi ngày."))
                else {
                    val all=candidates.all { it.key in importSelection }
                    ReferenceUi.lineSection(body,tr("Sự kiện trong lịch"),topDp=22f,trailing=text(if(all) tr("Bỏ chọn tất cả") else tr("Chọn tất cả"),14f,accent).apply {
                        tag="import_all";gravity=Gravity.CENTER;minHeight=dp(44);setPadding(dp(10),0,dp(10),0);isFocusable=true
                        setOnClickListener {
                            ReferenceUi.press(this)
                            if(all) importSelection.clear() else importSelection.addAll(candidates.map { it.key });render()
                        }
                    })
                    val group=ReferenceUi.lineGroup(body)
                    candidates.forEach { candidate ->
                        ReferenceUi.pickRow(group,candidate.event,candidate.key in importSelection) { checked ->
                            if(checked) importSelection.add(candidate.key) else importSelection.remove(candidate.key);updateDone()
                        }
                    }
                    ReferenceUi.lineNote(body,tr("Các mốc trùng hoặc đã có trong Daybound được bỏ qua. Mỗi lần lặp được nhập thành một sự kiện riêng."))
                    if(candidates.size==500) ReferenceUi.note(body,tr("Hiển thị tối đa 500 mốc mới. Thu hẹp khoảng ngày để chọn dễ hơn."))
                }
                updateDone()
            }
            render(true)
        }
    }
    private fun widgetRow(preset:WidgetPreset,id:Int,visibleEvents:List<Event>):View {
        val config=store.config(id)
        val tasks=preset==WidgetPreset.TASKS
        val events=store.selectedEvents(id,visibleEvents,tasks).let { if(tasks) it else WidgetEngine.withTasks(it,config) }
        val size=WidgetEngine.currentSize(this,id,preset)
        val title=if(tasks) preset.label else WidgetEngine.sizeLabel(size)
        val detail="${if(tasks) WidgetEngine.sizeLabel(size) else WidgetRenderer.plan(events,size.width,size.height,config,this).style.label} · ${if(config.ids.isEmpty()) tr("Tất cả") else tr("%s sự kiện",config.ids.size)}"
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
                background=ReferenceUi.wallpaper(context,10f)
            }
        }
        val thumb=ImageView(this).apply {
            scaleType=ImageView.ScaleType.FIT_CENTER;tag="widget_thumb_$id"
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            post {
                if(!isDestroyed && !isFinishing) {
                    ArtworkQueue.preview(this) {
                        if(tasks) TaskWidget.render(events,size.width,size.height,config,this@MainActivity,60000)
                        else WidgetRenderer.render(events,size.width,size.height,config,this@MainActivity,maxPixels=60000)
                    }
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
    private fun pinWidget() {
        val kinds=listOf(WidgetPreset.TASKS)+WidgetPreset.days
        ReferenceUi.choices(this,tr("Chọn widget"),kinds.map { it.label }) { i ->
            val manager=android.appwidget.AppWidgetManager.getInstance(this)
            if(manager.isRequestPinAppWidgetSupported) manager.requestPinAppWidget(ComponentName(this,kinds[i].provider),null,null)
            else help()
        }
    }
    private fun pinTasks() {
        val manager=android.appwidget.AppWidgetManager.getInstance(this)
        if(manager.isRequestPinAppWidgetSupported) manager.requestPinAppWidget(ComponentName(this,WidgetPreset.TASKS.provider),null,null) else help()
    }
    /** Q-197: what the app can do that nobody would look for, each a tap away from being used. */
    private fun explore() {
        if(!store.explored()) { store.setExplored();findViewById<View>(android.R.id.content).findViewWithTag<TabBar>("tab_bar")?.mark(TabBar.SETTINGS,false) }
        themedSheet("explore",tr("Khám phá tính năng")) { body,close,_ ->
            val next=Countdown.sorted(store.events().filter { !store.isArchived(it) }).firstOrNull() ?: Event(0,tr("Sự kiện mới"),LocalDate.now().plusDays(30))
            lateinit var group:LinearLayout
            fun section(title:String) { ReferenceUi.lineSection(body,title,topDp=if(body.childCount==0) 4f else 22f);group=ReferenceUi.lineGroup(body) }
            fun row(key:String,title:String,detail:String,icon:Int,on:Boolean?=null,action:()->Unit) =
                ReferenceUi.lineRow(group,title,if(on==null) "" else tr(if(on) "Đang bật" else "Đang tắt"),icon,onClick=action).apply { subtitle=detail;tag="explore_$key" }
            fun form(row:String) { launchingChild=true;startActivity(Intent(this,EventEditorActivity::class.java).putExtra("show_row",row)) }
            fun page(index:Int) { close();showTab(index,true) }
            fun setting(key:String) { page(TabBar.SETTINGS);window.decorView.postDelayed({ if(!isDestroyed && settingsFolds?.open!=key) settingsFolds?.show(key,true) },320L) }
            section(tr("Thêm trong vài giây"))
            row("sentence",tr("Gõ nhanh một câu"),tr("“họp mai 9h” là xong một sự kiện"),R.drawable.ic_line_text) { quickAdd() }
            row("notes",tr("Từ ghi chú"),tr("Dán danh sách từ Keep, Docs"),R.drawable.ic_line_notes) { NoteImport.paste(this) { eventsChanged("Nhập từ ghi chú") } }
            row("holidays",tr("Lễ, Tết, ngày giỗ"),tr("Chọn sẵn, tự tính theo âm lịch"),R.drawable.ic_line_moon) { form("editor_quick_holidays") }
            section(tr("Đếm theo cách của bạn"))
            row("month",tr("Theo tháng"),tr("Cả tháng trong một bảng, có ngày âm"),R.drawable.ic_line_cal) { showMonth() }
            row("workdays",tr("Chỉ tính ngày làm việc"),tr("Bỏ thứ Bảy, Chủ nhật và ngày lễ"),R.drawable.ic_line_cal) { form("editor_toggle_workdays") }
            row("milestones",tr("Mốc tròn"),tr("Báo khi đủ 100 ngày, 1 năm"),R.drawable.ic_line_flag) { form("editor_toggle_milestones") }
            row("leave",tr("Ngày phép"),tr("Còn mấy ngày, nhắc trước hạn"),R.drawable.ic_line_sun) { showLeaveSheet {} }
            section(tr("Việc cần làm"))
            row("tasks",tr("Việc riêng, có giờ"),tr("“gọi khách 19:00”, tới giờ là nhắc"),R.drawable.ic_line_check) { page(TabBar.TASKS) }
            row("tasks_widget",tr("Widget Việc cần làm"),tr("Tích xong ngay trên màn hình chính"),R.drawable.ic_line_widgets) { pinTasks() }
            row("study",tr("Kế hoạch ôn"),tr("Chia bài theo ngày, báo khi chậm"),R.drawable.ic_line_doc) { form("editor_row_study") }
            section(tr("Khi ngày tới gần"))
            row("scenes",tr("Cảnh trên widget đổi dần"),tr("Nhật thực khép lại, mây tan"),R.drawable.ic_line_layers) { page(TabBar.WIDGETS) }
            row("weather",tr("Thời tiết"),tr("Trời của đúng ngày đó"),R.drawable.ic_line_cloud,Weather.config.on) { setting("settings_weather") }
            row("morning",tr("Tóm tắt buổi sáng"),tr("Gộp thành một thông báo"),R.drawable.ic_line_bell,store.morningSummary()) { setting("settings_reminders") }
            row("moment",tr("Khoảnh khắc ngày đến"),tr("Xem thử màn dán tem, đóng dấu"),R.drawable.ic_line_star) { moment?.dismiss();moment=ArrivalMoment.show(this,next) }
            section(tr("Mang đi nơi khác"))
            row("stamp",tr("Ảnh tem và ảnh động"),tr("PNG, GIF để đăng Story hoặc gửi bạn"),R.drawable.ic_line_image) { EventShare.showStamp(this,next) }
            row("sync",tr("Đồng bộ lịch"),tr("Hai chiều với app Lịch của máy"),R.drawable.ic_line_repeat,store.syncEnabled()) { setting("settings_calendar_sync") }
        }
    }
    private fun help() {
        themedSheet("widget_guide",tr("Cách thêm widget")) { body,_,_ -> WidgetGuide.fill(this,body) { pinWidget() } }
    }
    /** Q-162, Q-177: how widgets look, with a live sample on top. */
    private fun widgetsPage()=ReferenceUi.page(this,"Widget") { body ->
            val sample=android.widget.ImageView(this).apply { tag="widget_style_sample";scaleType=android.widget.ImageView.ScaleType.FIT_CENTER;contentDescription=tr("Xem trước") }
            val stage=FrameLayout(this).apply {
                // Stands in for a wallpaper, so glass has something to show.
                background=ReferenceUi.wallpaper(context,22f)
                setPadding(dp(18),dp(18),dp(18),dp(18));addView(sample,FrameLayout.LayoutParams(-1,-1))
            }
            body.addView(stage,LinearLayout.LayoutParams(-1,dp(186)))
            val shown=store.events().filter { Countdown.visible(it) }.let { Countdown.sorted(it).take(4) }.ifEmpty { listOf(Event(0,tr("Sự kiện mới"),LocalDate.now().plusDays(14))) }
            fun refresh() {
                val config=store.defaultWidgetConfig()
                sample.post {
                    val w=sample.width;val h=sample.height;val d=resources.displayMetrics.density
                    if(w>0 && h>0) ArtworkQueue.preview(sample) { WidgetRenderer.render(shown,w/d,h/d,config,this) }
                }
            }
            val group=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(16) }
            lateinit var bgRow:LineRow
            bgRow=ReferenceUi.lineSelectorRow(group,tr("Nền widget mới"),settingsWidgetTheme.label,R.drawable.ic_line_layers) {
                ReferenceUi.choiceMenu(this,bgRow,pickableWidgetThemes(settingsWidgetTheme).map { target ->
                    ReferenceUi.ChoiceMenuItem(title=target.label,selected=settingsWidgetTheme==target,tag="widget_bg_${target.name}",
                        preview=ReferenceUi.widgetThemePreview(this,target,settingsSample,ReferenceUi.glassLevel)) {
                        store.setDefaultWidgetTheme(target);settingsWidgetTheme=target
                        bgRow.value=target.label;refresh()
                    }
                })
            }.apply { tag="settings_widget_bg" }
            // Q-153: one switch for every widget on the home screen, with the same steps as the glass inside the app.
            fun saveGlass() { store.setWidgetGlass(WidgetEngine.active(this).map { it.second });WidgetEngine.refreshSoon(this,"Đổi kính widget");refresh() }
            glassRow(group,tr("Kính lỏng"),"settings_widget",store.widgetGlass()>0,
                { tr(LiquidGlass.STEPS.first { it.first==store.widgetGlassStep() }.second) },{ on -> store.chooseWidgetGlass(on);saveGlass() }) { done ->
                val theme=settingsWidgetTheme.takeIf { it.poster } ?: WidgetTheme.AUTO
                LiquidGlass.STEPS.map { (step,name) ->
                    ReferenceUi.ChoiceMenuItem(tr(name),step==store.widgetGlassStep(),"widget_liquid_$step",preview=ReferenceUi.widgetThemePreview(this,theme,settingsSample,liquid=step)) {
                        store.chooseWidgetGlass(true,step);saveGlass();done()
                    }
                }
            }
            ReferenceUi.lineNote(body,tr("Nền áp dụng cho widget thêm sau này. Kính áp dụng cho mọi widget."))

            val widgets=WidgetEngine.active(this)
            if(widgets.isNotEmpty()) {
                ReferenceUi.lineSection(body,tr("Widget đang dùng"),topDp=22f)
                val yours=ReferenceUi.lineGroup(body)
                val visibleEvents=store.events().filter { Countdown.visible(it) }
                fun add(from:Int,to:Int) = (from until minOf(to,widgets.size)).forEach { index ->
                    if(index>0) divider(yours)
                    yours.addView(widgetRow(widgets[index].first,widgets[index].second,visibleEvents),LinearLayout.LayoutParams(-1,-2))
                }
                // Three fill the first screen; the rest join once the page has slid in, unless it opens further down.
                val first=if(pageScroll[TabBar.WIDGETS]>0) widgets.size else 3
                add(0,first);if(widgets.size>first) yours.postDelayed({ if(!isDestroyed) add(first,widgets.size) },320L)
            }
            val tools=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(18) }
            ReferenceUi.lineRow(tools,tr("Cách thêm widget"),"",R.drawable.ic_line_help) { help() }.tag="widgets_guide"
            Folds().add("advanced",ReferenceUi.lineRow(tools,tr("Nâng cao"),"",R.drawable.ic_line_sliders).apply { tag="settings_advanced" }) { advancedOptions(it,::refresh) }
            if(widgets.isNotEmpty()) ReferenceUi.lineRow(tools,tr("Làm mới tất cả"),"",R.drawable.ic_line_repeat,chevron=false) {
                WidgetEngine.refreshSoon(this,"Làm mới thủ công",0);Toast.makeText(this,tr("Đã làm mới widget"),Toast.LENGTH_SHORT).show()
            }.tag="widgets_refresh"
            refresh()
    }
    /** Q-162: units for far days, and the card of the Legacy widgets. */
    private fun advancedOptions(body:LinearLayout,changed:()->Unit) {
        fun usesLegacy()=settingsWidgetTheme==WidgetTheme.LEGACY || WidgetEngine.active(this).any { (_,id) -> store.config(id).theme==WidgetTheme.LEGACY }
        ReferenceUi.lineSection(body,tr("Ngày còn xa hiện theo"),topDp=4f)
        val units=ReferenceUi.lineGroup(body)
        lateinit var example:TextView
        fun far():String {
            val day=LocalDate.now().plusDays(436);val far=Countdown.far(Event(0,"",day))
            return tr("Ví dụ: %s → %s",Countdown.formatDate(day),far?.let { (n,unit,rest) -> "$n ${Lang.unit(unit,n)} $rest".trim() } ?: "436 ${Lang.unit(CountUnit.DAYS,436)}")
        }
        for((unit,name) in listOf(CountUnit.WEEKS to tr("Tuần"),CountUnit.MONTHS to tr("Tháng"),CountUnit.YEARS to tr("Năm")))
            ReferenceUi.lineToggle(units,name,unit in Countdown.longUnits) { on ->
                store.setLongUnit(unit,on);example.text=far();WidgetEngine.refreshSoon(this,"Đổi đơn vị");changed()
            }.tag="advanced_${unit.name}"
        example=ReferenceUi.lineNote(body,far())

        // Only for those who have a Legacy widget.
        val legacy=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;tag="widget_style_legacy";visibility=if(usesLegacy()) View.VISIBLE else View.GONE }
        body.addView(legacy,LinearLayout.LayoutParams(-1,-2))
        ReferenceUi.lineSection(legacy,tr("Thẻ Legacy"),topDp=22f)
        val card=ReferenceUi.lineGroup(legacy)
        card.addView(View(this),0,dp(10))
        ReferenceUi.segments(card,listOf(tr("Tự động"),tr("Sáng"),tr("Tối")),store.legacyCard()) { mode ->
            store.setLegacyCard(mode);WidgetEngine.refreshSoon(this,"Đổi nền Legacy");changed()
        }.tag="advanced_card"
    }
    /** Q-178, Q-179: seven doors in four loose groups, like the settings of Countdown; the look is ours. Q-185: each opens in place. */
    private fun settingsPage()=ReferenceUi.page(this,tr("Cài đặt")) { body ->
            body.foreground=IconThread(body)
            val folds=Folds { settingsDoor=it };settingsFolds=folds
            fun door(group:LinearLayout,title:String,icon:Int,tag:String,fill:(LinearLayout)->Unit):LineRow {
                val row=LineRow(this,title,"",icon).apply { this.tag=tag;iconView.setColorFilter(ReferenceUi.TEXT) }
                group.addView(row,LinearLayout.LayoutParams(-1,-2));folds.add(tag,row,keep=tag=="settings_look",fill=fill);return row
            }
            fun group()=ReferenceUi.lineGroup(body).apply { if(body.childCount>1) (layoutParams as LinearLayout.LayoutParams).topMargin=dp(18) }
            Updates.waiting(this)?.let { version ->
                group().addView(LineRow(this,tr("Có bản %s",version),"",R.drawable.ic_line_down).apply {
                    tag="settings_new_version";subtitle=tr("Mở trang tải. Cài đè, dữ liệu giữ nguyên");iconView.setColorFilter(ReferenceUi.TEXT)
                    setOnClickListener { ReferenceUi.press(this);runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(Updates.PAGE))) } }
                },LinearLayout.LayoutParams(-1,-2))
            }
            val looks=group()
            door(looks,tr("Giao diện"),R.drawable.ic_line_palette,"settings_look",::lookOptions).apply {
                addView(SkyStampView(this@MainActivity,ReferenceUi.appTheme),indexOfChild(chevronView),LinearLayout.LayoutParams(dp(24),dp(30)).apply { marginStart=dp(8) })
            }
            val days=group()
            door(days,tr("Nhắc nhở"),R.drawable.ic_line_bell,"settings_reminders",::reminderOptions)
            door(days,tr("Đồng bộ lịch"),R.drawable.ic_line_repeat,"settings_calendar_sync",::syncOptions)
            door(days,tr("Thời tiết"),R.drawable.ic_line_cloud,"settings_weather",::weatherOptions)
            door(group(),tr("Nhập và sao lưu"),R.drawable.ic_line_down,"settings_import_backup",::backupOptions).apply {
                subtitle=tr("Lịch máy, tệp .ics, bản sao lưu")
                (iconView.layoutParams as LinearLayout.LayoutParams).apply { gravity=Gravity.CENTER_VERTICAL;topMargin=0 }
            }
            door(group(),tr("Cài đặt chung"),R.drawable.ic_line_sliders,"settings_general",::generalOptions)
            // The one row that is a page: it leads out of the settings, to everything else.
            group().addView(LineRow(this,tr("Khám phá tính năng"),"",R.drawable.ic_line_star).apply {
                tag="settings_explore";iconView.setColorFilter(ReferenceUi.TEXT);setOnClickListener { ReferenceUi.press(this);explore() }
            },LinearLayout.LayoutParams(-1,-2))
            if(store.syncMissingNotice()) {
                store.setSyncMissingNotice(false)
                window.decorView.post {
                    if(!isDestroyed && !isFinishing) {
                        ReferenceUi.showMessage(this,tr("Đồng bộ lịch"),tr("Lịch đã chọn không còn trên máy nên đồng bộ đã tự tắt. Hãy chọn lịch khác nếu muốn tiếp tục."))
                    }
                }
            }

            // 6. Chân trang phiên bản + Bản quyền và giấy phép (Q-48, Q-50)
            val versionName=packageManager.getPackageInfo(packageName,0).versionName.orEmpty()
            val prefix="Daybound $versionName · "
            val licenseLabel=tr("Bản quyền và giấy phép")
            val footText=android.text.SpannableString(prefix+licenseLabel).apply {
                setSpan(android.text.style.UnderlineSpan(),prefix.length,length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val footer=TextView(this).apply {
                tag="settings_footer_license"
                text=footText;textSize=12.5f;setTextColor(ReferenceUi.LINE_MUTED);includeFontPadding=false
                gravity=Gravity.CENTER;minHeight=dp(44);isClickable=true;isFocusable=true
                background=ReferenceUi.rowBackground()
                setPadding(dp(12),dp(10),dp(12),dp(10))
                setOnClickListener {
                    ReferenceUi.press(this)
                    ReferenceUi.showMessage(this@MainActivity,tr("Bản quyền và giấy phép"),LICENSE_NOTE)
                }
            }
            body.addView(footer,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(18) })
            if(settingsDoor.isNotEmpty()) folds.show(settingsDoor,false)
            if(!DeviceTier.low) folds.warm(body)
    }
    /** The open door of the settings page, and how far each page was scrolled: both stay when the pages are made again. */
    private var settingsDoor=""
    private val pageScroll=IntArray(4)
    private fun noteScroll() { for(i in listOf(TabBar.WIDGETS,TabBar.SETTINGS)) window.decorView.findViewWithTag<View>("tab_page_$i")?.let { pageScroll[i]=it.findViewWithTag<View>("sheet_scroll").scrollY } }
    private var settingsFolds:Folds?=null
    /** Q-179: how the app looks. The backgrounds are postage stamps; the chosen one carries a tick. */
    private fun lookOptions(body:LinearLayout) {
        val byWeather=Weather.theme()!=null
        val currentTheme=store.appTheme()
        ReferenceUi.lineSection(body,tr("Nền"),topDp=4f)
        val stamps=LinearLayout(this).apply { tag="settings_app_bg";setPadding(dp(16),dp(6),dp(16),dp(4)) }
        ReferenceUi.lineGroup(body).addView(stamps,LinearLayout.LayoutParams(-1,-2))
        for(option in listOf(AppTheme.DAWN,AppTheme.LIGHT,AppTheme.RAIN,AppTheme.SYSTEM)) {
            val on=!byWeather && currentTheme==option
            val cell=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL;tag="app_bg_${option.name}"
                isSelected=on;isClickable=true;isFocusable=true;contentDescription=option.label
                setOnClickListener {
                    if(on) return@setOnClickListener
                    ReferenceUi.press(this)
                    if(byWeather) Weather.save(this@MainActivity,Weather.config.copy(theme=false))
                    store.setAppTheme(option)
                    WidgetEngine.refreshSoon(this@MainActivity,"Đổi nền app")
                    ReferenceUi.recreate(this@MainActivity)
                }
            }
            if(option!=AppTheme.DAWN) stamps.addView(View(this),LinearLayout.LayoutParams(0,1,1f)) // the outer stamps end where the rows do
            cell.addView(SkyStampView(this,option,on),LinearLayout.LayoutParams(dp(56),dp(68)))
            cell.addView(text(if(option==AppTheme.SYSTEM) tr("Tự động") else option.label,13f,if(on) ReferenceUi.TEXT else ReferenceUi.LINE_MUTED,bold=on).apply {
                gravity=Gravity.CENTER;maxLines=1;setAutoSizeTextTypeUniformWithConfiguration(8,13,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            },LinearLayout.LayoutParams(-1,dp(20)).apply { topMargin=dp(6) }) // shrinks to its stamp: one line in every language, with large system text too
            stamps.clipChildren=false;stamps.addView(cell,LinearLayout.LayoutParams(dp(56),-2))
        }
        if(byWeather) ReferenceUi.lineNote(body,tr("Đang đổi theo thời tiết. Chọn một nền để giữ nguyên."))

        // Q-131: the first dot is the theme's own accent ("Mặc định"); the old Bình minh gradient slot maps to it.
        ReferenceUi.lineSection(body,tr("Màu nhấn"),topDp=22f)
        val accents=ReferenceUi.ACCENTS
        val dots=LinearLayout(this).apply { tag="settings_accent";setPadding(dp(12),dp(2),dp(12),dp(2)) }
        ReferenceUi.lineGroup(body).addView(dots,LinearLayout.LayoutParams(-1,-2))
        for(index in listOf(ReferenceUi.DAWN_ACCENT_INDEX)+accents.indices.filter { it!=ReferenceUi.DAWN_ACCENT_INDEX }) {
            val isDefault=index==ReferenceUi.DAWN_ACCENT_INDEX
            dots.addView(AccentDotView(this,if(isDefault) ReferenceUi.DEFAULT_ACCENT else accents[index].second,false).apply {
                tag="accent_dot_$index";contentDescription=if(isDefault) tr("Mặc định") else accents[index].first
                isSelected=index==ReferenceUi.selectedAccent
                setOnClickListener {
                    if(isSelected) return@setOnClickListener
                    ReferenceUi.press(this)
                    if(isDefault) store.clearAccent() else store.setAccentIndex(index)
                    ReferenceUi.applyTheme(this@MainActivity)
                    for(i in 0 until dots.childCount) dots.getChildAt(i).apply { isSelected=this===it;invalidate() }
                    WidgetEngine.refreshSoon(this@MainActivity,"Đổi màu nhấn")
                    showHome()
                }
            },LinearLayout.LayoutParams(0,dp(48),1f))
        }

        val group=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(6) }
        lateinit var homeStyleRow:LineRow
        if(LiquidGlass.supported) glassRow(group,tr("Kính lỏng"),"settings_liquid",store.liquidGlass()>0,
            { tr(LiquidGlass.STEPS.first { it.first==store.liquidGlassStep() }.second) },
            { on -> store.setLiquidGlass(on);LiquidGlass.update(store.liquidGlass()) }) { changed ->
            LiquidGlass.STEPS.map { (step,name) ->
                ReferenceUi.ChoiceMenuItem(tr(name),step==store.liquidGlassStep(),"liquid_step_$step",previewView=LiquidGlass.SampleView(this,step)) {
                    store.setLiquidGlassStep(step);LiquidGlass.update(step);changed()
                }
            }
        }

        fun switchSimpleHome(style:HomeStyle) {
            val changedStyle=store.homeStyle()!=style
            store.setHomeStyle(style)
            val accentBefore=store.accentIndex()
            store.restoreAccentAfterDawn()
            if(accentBefore!=store.accentIndex()) ReferenceUi.recreate(this)
            else if(changedStyle) {
                homeStyleRow.value=style.label
                showHome()
            }
        }
        fun selectHomeStyle(style:HomeStyle) {
            when(style) {
                HomeStyle.DAWN -> {
                    store.applyDawnSet()
                    WidgetEngine.refreshSoon(this,"Áp bộ Bình minh")
                    if(AppAppearance.selected(this)==0) {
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
                            AppAppearance.choose(0)
                            Toast.makeText(this,tr("Biểu tượng mới hiện khi bạn ra màn hình chính."),Toast.LENGTH_SHORT).show()
                        }.setOnDismissListener {
                            if(!isDestroyed && !isFinishing) ReferenceUi.recreate(this)
                        }
                    }
                }
                HomeStyle.MAGAZINE -> {
                    val changed=store.homeStyle()!=HomeStyle.MAGAZINE || store.appTheme()!=AppTheme.LIGHT
                    store.setHomeStyle(HomeStyle.MAGAZINE)
                    store.setAppTheme(AppTheme.LIGHT)
                    store.restoreAccentAfterDawn()
                    if(changed) { WidgetEngine.refreshSoon(this,"Đổi nền app");ReferenceUi.recreate(this) }
                }
                else -> switchSimpleHome(style)
            }
        }
        homeStyleRow=ReferenceUi.lineSelectorRow(group,tr("Kiểu trang chủ"),store.homeStyle().label,R.drawable.ic_line_layout) {
            val activeHome=store.homeStyle()
            val homeItems=listOf(
                Triple(HomeStyle.V7,"home_style_v7",MiniV7PreviewView(this)),
                Triple(HomeStyle.CALENDAR,"home_style_calendar",MiniCalendarPreviewView(this)),
                Triple(HomeStyle.DAWN,"home_style_dawn",MiniDawnPreviewView(this)),
                Triple(HomeStyle.MAGAZINE,"home_style_magazine",MiniMagazinePreviewView(this)),
                Triple(HomeStyle.DOTS,"home_style_dots",MiniDotsPreviewView(this))
            )
            ReferenceUi.choiceMenu(this,homeStyleRow,homeItems.map { (style,itemTag,preview) ->
                ReferenceUi.ChoiceMenuItem(
                    title=style.label,
                    selected=activeHome==style,
                    tag=itemTag,
                    previewView=preview
                ) { selectHomeStyle(style) }
            })
        }.apply { tag="settings_home_style" }

        val icon=AppAppearance.selected(this)
        val iconTile=AppAppearance.tile(this,icon)
        lateinit var iconRow:LineRow
        fun nameIcon(index:Int) { iconRow.contentDescription=tr("Biểu tượng ứng dụng")+", "+AppAppearance.labels[index] }
        iconRow=ReferenceUi.lineSelectorRow(group,tr("Biểu tượng ứng dụng"),icon=R.drawable.ic_line_appicon) {
            AppAppearance.showIcons(this,iconRow) { index -> iconTile.art=AppAppearance.art(index);nameIcon(index) }
        }.apply {
            tag="settings_app_icon"
            addView(iconTile,indexOfChild(selectorView),LinearLayout.LayoutParams(dp(24),dp(24)).apply { marginStart=dp(8) })
        }
        nameIcon(icon)
    }
    /** Q-178: things set once and forgotten. */
    private fun generalOptions(body:LinearLayout) {
        val group=ReferenceUi.lineGroup(body)
        // Language names stay in their own language, so either can be found.
        val languages=listOf("auto","vi","en");val languageNames=listOf(tr("Theo hệ thống"),"Tiếng Việt","English")
        val language=languages.indexOf(store.language()).coerceAtLeast(0)
        lateinit var langRow:LineRow
        langRow=ReferenceUi.lineSelectorRow(group,tr("Ngôn ngữ"),languageNames[language],R.drawable.ic_line_globe) {
            ReferenceUi.choiceMenu(this,langRow,languages.indices.map { index ->
                ReferenceUi.ChoiceMenuItem(title=languageNames[index],selected=index==language,tag="lang_${languages[index]}") {
                    store.setLanguage(languages[index]);Lang.load(this)
                    WidgetEngine.refreshSoon(this,"Đổi ngôn ngữ");ReminderScheduler.reschedule(this);ReferenceUi.recreate(this)
                }
            })
        }.apply { tag="settings_language" }

        Folds().add("defaults",ReferenceUi.lineRow(group,tr("Mặc định cho sự kiện mới"),"",R.drawable.ic_line_star).apply { tag="settings_defaults" },12f,fill=::defaultOptions)

        lateinit var leaveRow:LineRow
        leaveRow=ReferenceUi.lineRow(group,tr("Ngày phép"),LeaveTracker.settingsValue(store.leaveConfig()),R.drawable.ic_line_cal) {
            showLeaveSheet { leaveRow.value=LeaveTracker.settingsValue(store.leaveConfig()) }
        }.apply { tag="settings_leave" }

        if(android.os.Build.VERSION.SDK_INT>=33) ReferenceUi.lineRow(group,tr("Ô thêm nhanh"),"",R.drawable.ic_line_plus) {
            getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
                ComponentName(this,AddEventTileService::class.java),getString(R.string.tile_add_day),
                android.graphics.drawable.Icon.createWithResource(this,R.drawable.ic_line_plus),mainExecutor
            ) { result ->
                if(result==android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED || result==android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)
                    Toast.makeText(this,tr("Đã có ô Thêm ngày trong Cài đặt nhanh"),Toast.LENGTH_SHORT).show()
            }
        }.apply { tag="settings_quick_tile";subtitle=tr("Thêm ngày từ thanh trạng thái") }
        if(Updates.ours(this)) ReferenceUi.lineToggle(group,tr("Báo khi có bản mới"),Updates.on(this),R.drawable.ic_line_down,tr("Hỏi GitHub mỗi tuần một lần")) {
            Updates.set(this,it);if(it) Updates.refresh(this) { if(!isDestroyed && !isFinishing) showHome() }
        }.tag="settings_updates"

        // Nothing archived, no row.
        val archived=store.events().count { store.isArchived(it) }
        if(archived>0) ReferenceUi.lineRow(ReferenceUi.lineGroup(body),
            tr("Đã lưu trữ"),archived.toString(),R.drawable.ic_line_archive) { showArchive() }.tag="settings_archive"
    }
    /** Q-177: the switch and its level share a line. Off, a tap anywhere turns it on; on, a tap on the line picks the level. */
    private fun glassRow(parent:LinearLayout,title:String,key:String,checked:Boolean,step:()->String,onSwitch:(Boolean)->Unit,
        choices:(()->Unit)->List<ReferenceUi.ChoiceMenuItem>):LineRow {
        lateinit var row:LineRow
        val control=ReferenceUi.rowSwitch(this,checked).apply { tag=key+"_glass";contentDescription=title }
        fun show() { row.value=if(control.isChecked) step() else "";row.showSelector=control.isChecked }
        row=ReferenceUi.lineSelectorRow(parent,title,"",R.drawable.ic_line_glass) {
            if(control.isChecked) ReferenceUi.choiceMenu(this,row,choices(::show)) else control.toggle()
        }.apply { tag=key+"_level";addView(control,LinearLayout.LayoutParams(-2,-1).apply { marginStart=dp(10) }) }
        control.setOnCheckedChangeListener { _,on -> onSwitch(on);show() }
        show()
        return row
    }

    private var weatherLocated:(()->Unit)?=null
    private fun weatherOptions(body:LinearLayout) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        lateinit var fill:()->Unit
        fun apply(next:Weather.Config,reload:Boolean=false) {
            Weather.save(this,next)
            WidgetEngine.refreshSoon(this,"Thời tiết")
            ReminderScheduler.reschedule(this)
            if(!reload && followWeather()) return
            settingsFolds?.again("settings_look") // it says when the weather picks the background
            if(reload) {
                fill()
                Weather.refresh(this,force=true) { ok ->
                    if(!isDestroyed && body.isAttachedToWindow) {
                        if(followWeather()) return@refresh
                        fill()
                        if(!ok) Toast.makeText(this,tr("Chưa lấy được thời tiết. Kiểm tra mạng rồi thử lại."),Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        fun useDevice() {
            Weather.locate(this) { at ->
                if(isDestroyed) return@locate
                if(at==null) Toast.makeText(this,tr("Chưa lấy được vị trí. Bạn có thể chọn thành phố."),Toast.LENGTH_LONG).show()
                else apply(Weather.config.copy(device=true,lat=at.first,lon=at.second),true)
            }
        }
        weatherLocated={ useDevice() }
        val first=ReferenceUi.lineGroup(body)
        ReferenceUi.lineToggle(first,tr("Dùng thời tiết"),Weather.config.on,R.drawable.ic_line_cloud,tr("Tuỳ chọn, cần mạng")) { on ->
            apply(Weather.config.copy(on=on),on)
            if(!on) fill()
            else if(Weather.config.morning) askNotifications()
        }.tag="weather_on"
        body.addView(box,LinearLayout.LayoutParams(-1,-2))
        fill={
            box.removeAllViews()
            val c=Weather.config
            if(c.on) {
                val where=ReferenceUi.lineGroup(box)
                lateinit var source:LineRow
                source=ReferenceUi.lineSelectorRow(where,tr("Vị trí"),if(c.device) tr("Vị trí máy") else tr("Thành phố"),R.drawable.ic_line_pin) {
                    ReferenceUi.choiceMenu(this,source,listOf(
                        ReferenceUi.ChoiceMenuItem(tr("Thành phố"),!c.device) {
                            val city=Weather.CITIES.find { it.name==c.city } ?: Weather.CITIES.first()
                            if(c.device) apply(Weather.config.copy(device=false,city=city.name,lat=city.lat,lon=city.lon),true)
                        },
                        ReferenceUi.ChoiceMenuItem(tr("Vị trí máy"),c.device) {
                            if(Weather.allowed(this)) useDevice() else askPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION),83)
                        }))
                }.apply { tag="weather_source" }
                if(!c.device) {
                    lateinit var city:LineRow
                    city=ReferenceUi.lineSelectorRow(where,tr("Thành phố"),tr(c.city),R.drawable.ic_line_globe) {
                        ReferenceUi.choiceMenu(this,city,Weather.CITIES.map { target ->
                            ReferenceUi.ChoiceMenuItem(tr(target.name),target.name==c.city) {
                                if(target.name!=c.city) apply(Weather.config.copy(city=target.name,lat=target.lat,lon=target.lon),true)
                            }
                        })
                    }.apply { tag="weather_city" }
                }
                val use=ReferenceUi.lineGroup(box)
                ReferenceUi.lineToggle(use,tr("Hiện trên widget"),c.widgets,R.drawable.ic_line_widgets,tr("Thời tiết ngày diễn ra, nếu trong 7 ngày tới")) {
                    apply(Weather.config.copy(widgets=it))
                }.tag="weather_widgets"
                ReferenceUi.lineToggle(use,tr("Nền theo thời tiết"),c.theme,R.drawable.ic_line_sun,tr("Mưa → Mưa, ban ngày → Ngày, tối → Đêm")) {
                    apply(Weather.config.copy(theme=it))
                }.tag="weather_theme"
                lateinit var hour:LineRow
                val hourBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;visibility=if(c.morning) View.VISIBLE else View.GONE;addView(View(this@MainActivity),0,0) } // not first, so the row gets its divider
                ReferenceUi.lineToggle(use,tr("Báo thời tiết mỗi sáng"),c.morning,R.drawable.ic_line_bell,tr("Gộp vào tóm tắt buổi sáng, im lặng")) { on ->
                    apply(Weather.config.copy(morning=on))
                    hourBox.visibility=if(on) View.VISIBLE else View.GONE
                    if(on) askNotifications()
                }.tag="weather_morning"
                use.addView(hourBox,LinearLayout.LayoutParams(-1,-2))
                hour=morningTimeRow(hourBox)
                val now=Weather.line()?.second
                val at=Weather.forecast?.let { java.time.Instant.ofEpochMilli(it.fetched).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm dd/MM",Lang.locale)) }
                ReferenceUi.lineNote(box,listOfNotNull(now?.let { "$it ("+tr("cập nhật %s",at)+")." },
                    tr("Cập nhật 2 lần mỗi ngày, mỗi lần khoảng 3 KB và lưu sẵn 10 ngày để dùng khi mất mạng. App chỉ gửi vị trí làm tròn khoảng 11 km."),
                    tr("Nguồn: Open-Meteo.com (CC BY 4.0).")).joinToString("\n")).tag="weather_note"
            }
        }
        fill()
    }
    private fun morningTimeRow(parent:LinearLayout):LineRow {
        lateinit var row:LineRow
        row=ReferenceUi.lineRow(parent,tr("Giờ báo"),store.morningTime().toString(),R.drawable.ic_line_clock) {
            ReferenceUi.time(this,tr("Giờ báo"),store.morningTime()) { store.setMorningTime(it);row.value=it.toString();ReminderScheduler.reschedule(this) }
        }.apply { tag="morning_time" }
        return row
    }
    private fun askNotifications() {
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            askPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),84)
    }
    private fun reminderOptions(body:LinearLayout) {
        val group=ReferenceUi.lineGroup(body)
        // On only when the phone allows it too: it used to stay on after "Hủy" and do nothing.
        val allowed=Build.VERSION.SDK_INT<31 || getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        ReferenceUi.lineToggle(group,tr("Nhắc đúng giờ"),store.preciseReminders() && allowed,R.drawable.ic_line_clock) { enabled ->
            store.setPreciseReminders(enabled)
            if(enabled && !allowed) {
                ReferenceUi.confirm(this,tr("Báo thức và lời nhắc"),tr("Cho phép để app nhắc đúng thời điểm đã chọn. Nếu chưa cho phép, app dùng lịch gần đúng của hệ thống."),tr("Mở cài đặt"),false,onCancel={ store.setPreciseReminders(false);settingsFolds?.again("settings_reminders") }) {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:$packageName")))
                }
            }
            ReminderScheduler.reschedule(this)
        }
        ReferenceUi.lineToggle(group,tr("Tóm tắt buổi sáng"),store.morningSummary(),R.drawable.ic_line_sun,tr("Nhiều mốc cùng ngày gộp thành một thông báo, im lặng")) {
            store.setMorningSummary(it);ReminderScheduler.reschedule(this)
        }.tag="morning_summary"
        morningTimeRow(group)
        ReferenceUi.lineRow(group,tr("Thông báo của máy"),"",R.drawable.ic_line_bell) {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
        }
    }
    private fun backupOptions(body:LinearLayout) {
        val group=ReferenceUi.lineGroup(body)
        val last=CloudBackup.last(this)
        ReferenceUi.lineToggle(group,tr("Tự sao lưu"),CloudBackup.on(this),R.drawable.ic_line_cloud,
            if(last>0L) tr("Vào tài khoản Google của máy. Gần nhất: %s",java.text.SimpleDateFormat("HH:mm dd/MM",Lang.locale).format(java.util.Date(last))) else tr("Vào tài khoản Google của máy, cần có khoá màn hình")) {
            CloudBackup.set(this,it)
        }.tag="cloud_backup"
        ReferenceUi.lineRow(group,tr("Lấy mốc từ lịch máy"),"",R.drawable.ic_line_cal) { requestCalendarImport() }
        ReferenceUi.lineRow(group,tr("Nhập từ tệp .ics"),"",R.drawable.ic_line_doc) { pickIcsFile() }
        ReferenceUi.lineRow(group,tr("Nhập bản sao lưu"),"",R.drawable.ic_line_down) {
            ReferenceUi.confirm(this,tr("Nhập bản sao lưu"),tr("Các sự kiện nhập được thêm thành bản mới; dữ liệu đang có được giữ lại."),tr("Chọn file"),false) {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="application/json";addCategory(Intent.CATEGORY_OPENABLE) },62)
            }
        }
        ReferenceUi.lineRow(group,tr("Xuất sự kiện và ảnh"),"",R.drawable.ic_line_up) {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply { type="application/json";addCategory(Intent.CATEGORY_OPENABLE);putExtra(Intent.EXTRA_TITLE,"NgayDen-${LocalDate.now()}.json") },61)
        }
    }
    private val LICENSE_NOTE get()=tr("© 2026 dohoang2004. Bảo lưu mọi quyền. Bạn được tải và dùng app miễn phí. Không được sao chép, sửa đổi hay phát hành lại app hoặc mã nguồn khi chưa được phép.")+
        "\n\n"+tr("App dùng thư viện ZXing để tạo và đọc mã QR, © ZXing authors, và kotlinx-datetime, © JetBrains, theo Giấy phép Apache 2.0:")+"\nhttps://www.apache.org/licenses/LICENSE-2.0"+
        "\n\n"+tr("Chữ trên widget là phông Inter, © The Inter Project Authors, theo SIL Open Font License 1.1:")+"\nhttps://openfontlicense.org"+
        "\n\n"+tr("Một phần icon lấy từ Material Icons, © Google LLC, theo Giấy phép Apache 2.0.")

    private fun showLeaveSheet(onSummaryChanged:()->Unit) {
        var openLeaveRow:SwipeEventRow?=null
        ReferenceUi.sheet(this,tr("Ngày phép")) { body,_ ->
            fun render() {
                openLeaveRow?.close(false);openLeaveRow=null
                body.removeAllViews()
                val cfg=store.leaveConfig()
                val summary=LeaveTracker.summarize(cfg)
                body.addView(text(LeaveTracker.summaryLine(cfg),14f,ReferenceUi.TEXT,bold=true).apply {
                    tag="leave_summary_line"
                    setPadding(dp(4),dp(2),dp(4),dp(12))
                },LinearLayout.LayoutParams(-1,-2))

                val settingsGroup=ReferenceUi.lineGroup(body)
                ReferenceUi.lineToggle(settingsGroup,tr("Theo dõi ngày phép"),cfg.enabled,R.drawable.ic_line_flag) { enabled ->
                    store.setLeaveConfig(store.leaveConfig().copy(enabled=enabled))
                    onSummaryChanged()
                }.apply { tag="leave_toggle_enabled" }
                ReferenceUi.lineRow(settingsGroup,tr("Số ngày phép mỗi năm"),tr("%s ngày",cfg.annualDays),R.drawable.ic_line_cal) {
                    ReferenceUi.input(this,tr("Số ngày phép mỗi năm"),cfg.annualDays.toString(),"12") { raw ->
                        val parsed=raw.trim().toIntOrNull()?.coerceIn(1,365) ?: return@input
                        store.setLeaveConfig(store.leaveConfig().copy(annualDays=parsed))
                        onSummaryChanged();render()
                    }
                }.apply { tag="leave_annual_row" }
                val cutoffLabel=String.format(java.util.Locale.ROOT,"%02d/%02d",cfg.resetDay,cfg.resetMonth)
                ReferenceUi.lineRow(settingsGroup,tr("Ngày chốt phép"),cutoffLabel,R.drawable.ic_line_clock) {
                    ReferenceUi.date(this,tr("Ngày chốt phép"),summary.cutoff) { picked ->
                        store.setLeaveConfig(store.leaveConfig().copy(resetMonth=picked.monthValue,resetDay=picked.dayOfMonth))
                        onSummaryChanged();render()
                    }
                }.apply { tag="leave_cutoff_row" }

                ReferenceUi.lineSection(body,tr("Ngày đã nghỉ"))
                val listGroup=ReferenceUi.group(body)
                ReferenceUi.row(listGroup,tr("Thêm ngày nghỉ"),icon="+",color=accent) {
                    ReferenceUi.date(this,tr("Ngày nghỉ"),LocalDate.now()) { picked ->
                        val current=store.leaveConfig()
                        val updated=current.entries.filterNot { it.date==picked }+LeaveEntry(picked,false)
                        store.setLeaveConfig(current.copy(enabled=true,entries=updated))
                        onSummaryChanged();render()
                    }
                }.apply { tag="leave_add_btn" }
                summary.activeEntries.forEach { entry ->
                    divider(listGroup)
                    val rowContent=LinearLayout(this).apply {
                        orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
                        setPadding(dp(16),dp(11),dp(12),dp(11));minimumHeight=dp(52)
                    }
                    val dateLabel=Countdown.shortDateWithYear(entry.date)+(if(entry.half) " · ${tr("nửa ngày")}" else "")
                    rowContent.addView(text(dateLabel,ReferenceUi.TEXT_ROW,ReferenceUi.TEXT),LinearLayout.LayoutParams(0,-2,1f))
                    val halfBtn=Button(this).apply {
                        tag="leave_half_${entry.date}";text="½";isAllCaps=false;textSize=14f
                        minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
                        setPadding(dp(12),dp(5),dp(12),dp(5))
                        setTextColor(if(entry.half) Color.WHITE else ReferenceUi.MUTED)
                        typeface=Typeface.create("sans-serif",if(entry.half) Typeface.BOLD else Typeface.NORMAL)
                        background=GradientDrawable().apply {
                            cornerRadius=dp(12).toFloat()
                            if(entry.half) setColor(accent)
                            else { setColor(Color.TRANSPARENT);setStroke(dp(1),ReferenceUi.SEPARATOR) }
                        }
                        contentDescription=tr("Nửa ngày")
                        setOnClickListener {
                            ReferenceUi.press(this)
                            val current=store.leaveConfig()
                            val updated=current.entries.map { if(it.date==entry.date) it.copy(half=!it.half) else it }
                            store.setLeaveConfig(current.copy(entries=updated))
                            onSummaryChanged();render()
                        }
                    }
                    rowContent.addView(halfBtn,LinearLayout.LayoutParams(-2,-2))
                    lateinit var swipe:SwipeEventRow
                    val actions=listOf(SwipeEventRow.Action(tr("Xóa"),"delete",Color.rgb(235,49,58)) {
                        val current=store.leaveConfig()
                        store.setLeaveConfig(current.copy(entries=current.entries.filterNot { it.date==entry.date }))
                        onSummaryChanged()
                        ReferenceUi.collapse(swipe) { render() }
                    })
                    swipe=SwipeEventRow(this,rowContent,actions,ReferenceUi.GROUP,Color.TRANSPARENT,
                        onOpen={ current -> if(openLeaveRow!==current) openLeaveRow?.close();openLeaveRow=current },
                        onTap={})
                    listGroup.addView(swipe,LinearLayout.LayoutParams(-1,-2))
                }

                body.space(14)
                val remindGroup=ReferenceUi.lineGroup(body)
                ReferenceUi.lineRow(remindGroup,tr("Nhắc trước hạn chốt"),"",R.drawable.ic_line_bell,chevron=false,titleColor=accent) {
                    val reminder=LeaveTracker.cutoffReminderEvent(store.leaveConfig())
                    if(store.events().any { !it.archived && it.title==reminder.title && it.date==reminder.date }) {
                        Toast.makeText(this,tr("Đã có sự kiện Hạn chốt phép"),Toast.LENGTH_SHORT).show()
                    } else {
                        val saved=store.saveNew(reminder)
                        CalendarSync.syncSingleEvent(this,saved.id)
                        eventsChanged("Hạn chốt phép")
                        Toast.makeText(this,tr("Đã tạo sự kiện Hạn chốt phép"),Toast.LENGTH_SHORT).show()
                    }
                }.apply { tag="leave_remind_cutoff" }
                ReferenceUi.help(body,tr("Vuốt ngày đã nghỉ sang trái để xóa. Bấm Nhắc trước hạn chốt để thêm sự kiện nhắc trước 30 ngày."))
            }
            render()
        }
    }

    private fun syncOptions(body:LinearLayout) {
        var permissionDenied=false
        var rendering=false
        lateinit var render:()->Unit
        var available:List<CalendarSync.WritableCalendar>?=null
        var loading=false
        var selectDaybound=false
        fun enableSyncAfterPermission() {
            store.setSyncEnabled(true)
            // Never start writing into someone's personal calendar on its own: only a calendar
            // named "Daybound" is picked automatically, anything else waits for the user to tap it.
            val keepStored=store.syncCalendarId()>0L && store.syncCalendarName().contains("Daybound",ignoreCase=true)
            selectDaybound=!keepStored && available==null
            val picked=if(keepStored) null else available?.firstOrNull { it.name.contains("Daybound",ignoreCase=true) }
            if(keepStored) {
                // already on a Daybound calendar
            } else if(picked!=null) {
                if(picked.id!=store.syncCalendarId()) store.clearCalMap()
                store.setSyncCalendarId(picked.id)
                store.setSyncCalendarName(picked.name)
                store.setSyncPullAll(CalendarSyncCore.defaultPullAllForCalendar(picked.name))
            } else {
                store.setSyncCalendarId(0L)
                store.setSyncCalendarName("")
            }
            registerCalendarObserver()
            render()
            if(store.syncCalendarId()>0L) {
                CalendarSync.sync(this,"Bật đồng bộ") { res ->
                    if(!isDestroyed && !isFinishing) {
                        render()
                        if(res.changed) showHome()
                    }
                }
            }
        }
        fun createAndSelectLocalCalendar() {
            val created=CalendarSync.createLocalCalendar(this)
            if(created!=null) {
                selectDaybound=false
                available=null
                if(created.id!=store.syncCalendarId()) store.clearCalMap()
                store.setSyncCalendarId(created.id)
                store.setSyncCalendarName(created.name)
                store.setSyncPullAll(true)
                render()
                if(store.syncEnabled()) {
                    CalendarSync.sync(this,"Tạo lịch cục bộ") { res ->
                        if(!isDestroyed && !isFinishing) {
                            render()
                            if(res.changed) showHome()
                        }
                    }
                }
            } else {
                val err=store.syncLastError().ifBlank { tr("Không tạo được lịch trên máy này.") }
                Toast.makeText(this,err,Toast.LENGTH_LONG).show()
                render()
            }
        }
        render={
            rendering=true
            body.removeAllViews()
            val hasPerm=CalendarSync.hasPermissions(this)
            val enabled=store.syncEnabled()
            val topGroup=ReferenceUi.lineGroup(body)
            ReferenceUi.lineToggle(topGroup,tr("Đồng bộ với lịch của máy"),enabled,R.drawable.ic_line_cal) { checked ->
                if(rendering) return@lineToggle
                if(checked) {
                    if(CalendarSync.hasPermissions(this)) {
                        permissionDenied=false
                        enableSyncAfterPermission()
                    } else {
                        store.setSyncEnabled(false)
                        permissionDenied=true
                        pendingSyncAction={ permissionDenied=false;enableSyncAfterPermission() }
                        render()
                        askPermissions(arrayOf(Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR),82)
                    }
                } else {
                    var answered=false
                    val confirm=ReferenceUi.sheet(this,tr("Xoá các sự kiện Daybound đã thêm vào lịch?")) { cBody,closeConfirm ->
                        val g=ReferenceUi.group(cBody)
                        ReferenceUi.row(g,tr("Giữ lại"),color=accent) {
                            answered=true
                            store.setSyncEnabled(false)
                            unregisterCalendarObserver()
                            closeConfirm()
                            render()
                        }.apply { tag="sync_off_keep" }
                        ReferenceUi.row(g,tr("Xoá"),color=ReferenceUi.RED) {
                            answered=true
                            store.setSyncEnabled(false)
                            unregisterCalendarObserver()
                            closeConfirm()
                            render()
                            CalendarSync.deleteSyncedEvents(this) {
                                store.setSyncCalendarId(0L);store.setSyncCalendarName("")
                                if(!isDestroyed && !isFinishing) { render() }
                            }
                        }.apply { tag="sync_off_delete" }
                    }
                    confirm.setOnDismissListener { if(!answered && !isDestroyed && !isFinishing) render() }
                }
            }.apply { tag="sync_toggle_enabled" }

            if(permissionDenied || !hasPerm) {
                val msg=if(permissionDenied) tr("Cần quyền đọc và ghi lịch để đồng bộ.") else tr("Chưa cấp quyền đọc và ghi lịch. Bật công tắc để cấp quyền.")
                body.addView(text(msg,13f,if(permissionDenied) ReferenceUi.RED else muted).apply {
                    tag="sync_permission_note"
                    setPadding(dp(16),dp(8),dp(16),dp(4))
                },LinearLayout.LayoutParams(-1,-2))
            }

            if(enabled && hasPerm && store.syncCalendarId()<=0L) {
                body.addView(text(tr("Chọn một lịch bên dưới để bắt đầu. Daybound chỉ ghi vào lịch bạn chọn."),13f,accent).apply {
                    tag="sync_pick_note"
                    setPadding(dp(16),dp(8),dp(16),dp(4))
                },LinearLayout.LayoutParams(-1,-2))
            }
            ReferenceUi.lineSection(body,tr("Lịch dùng để đồng bộ"))
            val calGroup=ReferenceUi.lineGroup(body)
            if(hasPerm && available==null && !loading) {
                loading=true
                readCalendar({ CalendarSync.writableCalendars(contentResolver) }) { result ->
                    loading=false
                    if(!isDestroyed && CalendarSync.hasPermissions(this)) {
                        available=result
                        if(selectDaybound && store.syncEnabled() && store.syncCalendarId()==0L) enableSyncAfterPermission()
                        else render()
                    }
                }
            }
            val calendars=if(hasPerm) available.orEmpty() else emptyList()
            val selectedId=store.syncCalendarId()
            calendars.forEach { cal ->
                val label=if(cal.isLocal) "${cal.name} · ${tr("chỉ trên máy này")}" else if(cal.name==cal.accountName) cal.name else cal.label
                ReferenceUi.lineRow(calGroup,label,if(cal.id==selectedId) "✓" else "",chevron=false) {
                    if(cal.id!=store.syncCalendarId()) store.clearCalMap()
                    store.setSyncCalendarId(cal.id)
                    store.setSyncCalendarName(cal.name)
                    store.setSyncPullAll(CalendarSyncCore.defaultPullAllForCalendar(cal.name))
                    render()
                    if(store.syncEnabled() && CalendarSync.hasPermissions(this)) {
                        CalendarSync.sync(this,"Đổi lịch đồng bộ") { res ->
                            if(!isDestroyed && !isFinishing) {
                                render()
                                if(res.changed) showHome()
                            }
                        }
                    }
                }.apply { tag="sync_cal_${cal.id}" }
            }
            ReferenceUi.lineRow(calGroup,tr("Tạo lịch Daybound chỉ trên máy này"),"",R.drawable.ic_line_cal,chevron=false,titleColor=accent) {
                if(!CalendarSync.hasPermissions(this)) {
                    permissionDenied=true
                    pendingSyncAction={ permissionDenied=false;createAndSelectLocalCalendar() }
                    render()
                    askPermissions(arrayOf(Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR),82)
                } else {
                    createAndSelectLocalCalendar()
                }
            }.apply { tag="sync_create_local_cal" }
            body.space(8)
            ReferenceUi.note(body,tr("Muốn tách riêng trên Google: tạo lịch tên Daybound trong Google Lịch, rồi chọn ở đây.")+"\n"+tr("Lịch tạo trên máy chỉ lưu nội bộ, không tự đẩy lên Google."))

            ReferenceUi.lineSection(body,tr("Lấy về từ lịch"))
            val pullGroup=ReferenceUi.lineGroup(body)
            val pullAll=store.syncPullAll()
            ReferenceUi.lineRow(pullGroup,tr("Mọi sự kiện trong lịch này"),if(pullAll) "✓" else "",chevron=false) {
                store.setSyncPullAll(true);render()
            }.apply { tag="sync_pull_all" }
            ReferenceUi.lineRow(pullGroup,tr("Chỉ sự kiện có #daybound trong tên hoặc mô tả"),if(!pullAll) "✓" else "",chevron=false) {
                store.setSyncPullAll(false);render()
            }.apply { tag="sync_pull_tagged" }

            body.space(14)
            val actionGroup=ReferenceUi.lineGroup(body)
            ReferenceUi.lineRow(actionGroup,tr("Đồng bộ ngay"),"",R.drawable.ic_line_repeat,chevron=false,titleColor=accent) {
                if(!CalendarSync.hasPermissions(this)) {
                    permissionDenied=true;render()
                    askPermissions(arrayOf(Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR),82)
                } else if(store.syncCalendarId()<=0L) {
                    Toast.makeText(this,tr("Hãy chọn một lịch để đồng bộ."),Toast.LENGTH_SHORT).show()
                } else {
                    if(!store.syncEnabled()) { store.setSyncEnabled(true);registerCalendarObserver() }
                    CalendarSync.sync(this,"Thủ công") { res ->
                        if(!isDestroyed && !isFinishing) {
                            render()
                            if(res.changed) showHome()
                        }
                    }
                }
            }.apply { tag="sync_now_btn" }

            val statusText=when {
                store.syncLastError().isNotBlank() -> tr("Lỗi: %s",store.syncLastError())
                store.syncLastTime()>0L -> {
                    val hhmm=Instant.ofEpochMilli(store.syncLastTime()).atZone(ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm",java.util.Locale.ROOT))
                    tr("Lần cuối: %s · %s",hhmm,tr("%s sự kiện",store.syncLastCount()))
                }
                else -> tr("Chưa đồng bộ lần nào")
            }
            body.addView(text(statusText,12.5f,if(store.syncLastError().isNotBlank()) ReferenceUi.RED else muted).apply {
                tag="sync_status_line"
                setPadding(dp(16),dp(8),dp(16),dp(10))
            },LinearLayout.LayoutParams(-1,-2))

            ReferenceUi.note(body,tr("Màu, ảnh, kiểu đếm không lên lịch; ngày âm lịch chỉ ghi lần kế tiếp."))
            rendering=false
        }
        render()
        syncSheetRefresh={ denied ->
            permissionDenied=denied
            if(!isDestroyed && !isFinishing) {
                render()
            }
        }
    }

    private fun importCalendar() {
        readCalendar({ CalendarImport.sources(contentResolver) },::openCalendarSelection)
    }
    private fun <T> readCalendar(read:()->T,applyResult:(T)->Unit) = offScreen(read,::error,applyResult)
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==83) {
            if(results.firstOrNull()==PackageManager.PERMISSION_GRANTED) weatherLocated?.invoke()
            else Toast.makeText(this,tr("Chưa có quyền vị trí. Bạn có thể chọn thành phố."),Toast.LENGTH_LONG).show()
        } else if(code==81) {
            if(results.firstOrNull()==PackageManager.PERMISSION_GRANTED) importCalendar()
            else ReferenceUi.showMessage(this,tr("Nhập từ lịch"),tr("Cho phép đọc lịch để chọn sự kiện. Bạn có thể cấp quyền trong cài đặt ứng dụng rồi thử lại."))
        } else if(code==82) {
            val allGranted=results.isNotEmpty() && results.all { it==PackageManager.PERMISSION_GRANTED }
            if(allGranted) {
                val action=pendingSyncAction
                pendingSyncAction=null
                if(action!=null) action() else syncSheetRefresh?.invoke(false)
            } else {
                pendingSyncAction=null
                store.setSyncEnabled(false)
                syncSheetRefresh?.invoke(true)
            }
        }
    }
    @Deprecated("Activity result compatibility")
    override fun onActivityResult(request:Int,result:Int,data:Intent?) {
        super.onActivityResult(request,result,data)
        if(result!=RESULT_OK) return
        val file=data?.data ?: return
        when(request) {
            61 -> offScreen({ BackupArchive.write(this,file) },::error) { Toast.makeText(this,tr("Đã lưu bản sao lưu"),Toast.LENGTH_LONG).show() }
            62 -> offScreen({ BackupArchive.read(this,file) },::error) { n ->
                WidgetEngine.refreshSoon(this,"Khôi phục dữ liệu",0);ReminderScheduler.reschedule(this)
                Toast.makeText(this,tr("Đã nhập %s sự kiện",n),Toast.LENGTH_LONG).show();showHome()
            }
            63 -> offScreen({ IcsImport.readUri(this,file) },::error) { parsed -> IcsImport.showSelectionSheet(this,parsed,onImported={ showHome() }) }
        }
    }
    private fun error(e:Throwable) { ReferenceUi.showMessage(this,tr("Chưa thực hiện được"),e.localizedMessage ?: tr("Vui lòng thử lại.")) }
}

private class MiniV7PreviewView(context:Context):View(context) {
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val textPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.WHITE;typeface=DawnArt.thinNumberTypeface;textAlign=android.graphics.Paint.Align.RIGHT
    }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:android.graphics.Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        val d=resources.displayMetrics.density
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        paint.shader=null;paint.style=android.graphics.Paint.Style.FILL
        paint.color=if(isLight) 0xFFF4F0E8.toInt() else ReferenceUi.BACKGROUND
        canvas.drawRect(0f,0f,w,h,paint)
        if(isLight) {
            paint.shader=android.graphics.LinearGradient(0f,0f,0f,h*0.45f,0xFFC6DCF8.toInt(),0xFFF4F0E8.toInt(),android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f,0f,w,h*0.45f,paint)
            paint.shader=null
        }
        val padH=6f*d;val padT=7f*d
        val cardW=(w-padH*2).coerceAtLeast(1f);val cardH=44f*d
        canvas.save();canvas.translate(padH,padT)
        canvas.clipPath(DawnArt.stampPerforatedPath(cardW,cardH,1.4f*d,5.5f*d))
        paint.color=DawnArt.PAPER_CREAM
        canvas.drawRect(0f,0f,cardW,cardH,paint)
        val ip=3f*d
        val artW=(cardW-ip*2).coerceAtLeast(1f);val artH=(cardH-ip*2).coerceAtLeast(1f)
        canvas.save();canvas.translate(ip,ip)
        if(isLight) {
            paint.shader=android.graphics.LinearGradient(0f,0f,0f,artH,intArrayOf(0xFF2B47C4.toInt(),0xFF9AAEFC.toInt(),0xFFFFB08A.toInt()),null,android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f,0f,artW,artH,paint);paint.shader=null
        } else {
            DawnArt.drawStamp(canvas,artW,artH,lowTier=true,readabilityScrim=false,mini=true)
        }
        textPaint.textSize=22f*d
        canvas.drawText("5",artW-4f*d,artH-6f*d,textPaint)
        canvas.restore()
        canvas.restore()

        val lineX=padH+6f*d;val lineTop=padT+cardH+8f*d;val lineBot=(h-8f*d).coerceAtLeast(lineTop+4f*d)
        paint.style=android.graphics.Paint.Style.STROKE;paint.strokeWidth=1f*d
        paint.shader=android.graphics.LinearGradient(lineX,lineTop,lineX,lineBot,intArrayOf(0xFF3D5BFF.toInt(),0xFFFF7A5C.toInt(),0xFFFFC9A8.toInt()),null,android.graphics.Shader.TileMode.CLAMP)
        canvas.drawLine(lineX,lineTop,lineX,lineBot,paint)
        paint.shader=null;paint.style=android.graphics.Paint.Style.FILL
        val starColors=intArrayOf(0xFFFF375F.toInt(),0xFF30D158.toInt(),0xFFFF9F0A.toInt())
        var y=lineTop+4f*d
        for(c in starColors) {
            if(y+3f*d>h-4f*d) break
            paint.color=c
            DawnArt.drawFourPointStar(canvas,lineX,y,2.6f*d,paint)
            paint.color=if(isLight) 0x441B1A22 else 0x44FFFFFF
            canvas.drawRoundRect(lineX+7f*d,y-1.5f*d,w-padH,y+1.5f*d,1f*d,1f*d,paint)
            y+=11f*d
        }
    }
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
        val r=minOf(18f*d,minOf(cx,cy)-4f*d)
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
