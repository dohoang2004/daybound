package vn.ngayden.countdown

import android.Manifest
import android.annotation.TargetApi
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
        private const val HERO_BOTTOM_DP=544f
        private const val EMPTY_TOP_DP=440f

        /** Formats the home hero count and subtitle ("ngày nữa · T4 06/01 tới CN 10/01") for [event]. */
        internal fun homeHeroDisplay(event:Event,clock:Clock=Clock.systemDefaultZone()):Pair<String,String> {
            val local=Countdown.eventClock(event,clock)
            val occ=Countdown.occurrence(event,local)
            val under=Countdown.under(event,local)
            val today=LocalDate.now(local)
            val timeLeft=posterTimeLeft(event,local,occ)
            val days=if(occ.past && event.after==AfterPolicy.ZERO) 0L else kotlin.math.abs(Countdown.countedDays(event,local))

            val (number,prefix)=when {
                timeLeft!=null -> timeLeft.text to "${timeLeft.label} ${tr("còn lại")}"
                occ.date==today -> (if(occ.past) tr("Đã qua") else Countdown.todayWord(event,local)) to ""
                occ.past && event.after==AfterPolicy.ZERO -> "0" to tr("Đã đến hạn")
                occ.past -> days.toString() to Countdown.caption(event,-days)
                else -> days.toString() to Countdown.caption(event,days)
            }

            val datePart=when {
                !event.showDate -> Countdown.shortRepeatLabel(event)
                event.lasts>0 && under!=null -> {
                    val last=Countdown.last(event,local)
                    if(last>today) {
                        if(under.first==1) tr("Ngày đầu, tới %s",Countdown.shortDate(last))
                        else tr("Ngày thứ %s, tới %s",under.first,Countdown.shortDate(last))
                    } else {
                        "${Countdown.shortDate(Countdown.first(event,local))} ${tr("tới %s",Countdown.shortDate(last))}"
                    }
                }
                event.lasts>0 -> {
                    val first=Countdown.first(event,local)
                    val last=Countdown.last(event,local)
                    buildString {
                        append(Countdown.shortDate(first))
                        append(' ')
                        append(tr("tới %s",Countdown.shortDate(last)))
                        event.time?.let { append(" · ");append(it.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm",java.util.Locale.ROOT))) }
                        val rep=Countdown.yearsLine(event,first) ?: Countdown.shortRepeatLabel(event)
                        if(rep.isNotEmpty()) { append(" · ");append(rep) }
                    }
                }
                occ.date==today && !occ.past && timeLeft!=null && event.time!=null -> {
                    val time=event.time.format(java.time.format.DateTimeFormatter.ofPattern(if(Lang.english) "h:mm a" else "HH:mm",Lang.locale))
                    val rep=Countdown.yearsLine(event,occ.date) ?: Countdown.shortRepeatLabel(event)
                    listOf("${tr("Hôm nay")}, $time",rep).filter { it.isNotBlank() }.joinToString(" · ")
                }
                else -> Countdown.shortDate(event,local)
            }

            val badge=Countdown.checklistBadge(event,local)
            val pinned=if(event.pinned && !occ.past) tr("đã ghim") else ""
            val subtitle=listOf(prefix,datePart,badge,pinned).filter { it.isNotBlank() }.joinToString(" · ")
            return number to subtitle
        }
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
    private var pendingThemeRecreate:Runnable?=null
    private fun cancelPendingThemeRecreate() {
        pendingThemeRecreate?.let { window.decorView.removeCallbacks(it) }
        pendingThemeRecreate=null
    }
    /** Q-258 #3 (s4-5 A): let the sliding pill finish (up to 240 ms) before recreating; instant when motion is off. */
    private fun applyLightSwitchInPlace() {
        if(isDestroyed || isFinishing || store.shownTheme()==ReferenceUi.appTheme) return
        ReferenceUi.melt(this) {
            ReferenceUi.applyTheme(this)
            showHome(deferHiddenHome=tab!=TabBar.DAYS)
        }
    }
    private fun scheduleThemeRecreate() {
        cancelPendingThemeRecreate()
        val nextTheme=store.shownTheme()
        if(nextTheme==ReferenceUi.appTheme) return
        val delay=ReferenceUi.motion(240L)
        if(delay==0L) { applyLightSwitchInPlace();return }
        // Pre-warm the target theme's baked tab backdrop off the UI thread during the 240 ms pill slide.
        val hero=tabHero()
        val targetDay=ReferenceUi.resolveTheme(this,nextTheme)==AppTheme.LIGHT
        val widthPx=window.decorView.width
        val density=resources.displayMetrics.density
        if(hero!=null && widthPx>0) {
            val appCtx=applicationContext
            ArtworkQueue.worker.execute {
                if(SceneArt.hasPicture(appCtx,hero)) {
                    val fStart=if(targetDay) -130f else 20f
                    val fEnd=if(targetDay) 270f else 320f
                    SceneArt.loadBaked(appCtx,hero,targetDay,widthPx,density,-400f,fStart,fEnd)
                }
            }
        }
        val run=Runnable {
            pendingThemeRecreate=null
            applyLightSwitchInPlace()
        }
        pendingThemeRecreate=run
        window.decorView.postDelayed(run,delay)
    }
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
                eventId!=0L -> if(!openTasks(eventId) && !openMoment(eventId)) openDay(eventId,widgetIdFrom(intent))
                isWidgetEventsIntent(intent) -> contextWidgetId=widgetIdFrom(intent)
                !intent.getBooleanExtra("open_import_calendar",false) -> openMoment()
            }
        } else {
            state.getLong("arrival_id").takeIf { it!=0L }?.let { openMoment(it) }
            TaskSheet.readState(state)?.let { restored ->
                window.decorView.post {
                    if(!isDestroyed && !isFinishing) {
                        store.find(restored.eventId)?.let { ev ->
                            showChecklistSheet(ev,typing=restored.typing,restore=restored) { showHome() }
                        }
                    }
                }
            }
        }
        if(state==null && moment?.isShowing!=true) V7PosterView.open(window) else V7PosterView.settle()
        showHome(deferHiddenHome=state!=null && tab!=TabBar.DAYS);ReferenceUi.arrive(this);justCreated=true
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
            else when(restoreSurface.also { restoreSurface="" }) { "archive" -> showArchive();"month" -> showMonth();"lookback" -> showLookBack();"import" -> requestCalendarImport() }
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
        activeV7Poster?.takeIf { it.visibility==View.VISIBLE }?.prepareArtwork()
    }
    override fun onPause() {
        cancelPendingThemeRecreate()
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
        out.putStringArrayList("import_selection",ArrayList(importSelection))
        TaskSheet.saveState(this,out)
        super.onSaveInstanceState(out)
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
            eventId!=0L -> if(!openTasks(eventId,live=true) && !openMoment(eventId)) openDay(eventId,widgetIdFrom(intent))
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
    override fun onDestroy() { cancelPendingThemeRecreate();moment?.dismiss();activeV7Poster?.releaseArtwork();activeV7Poster=null;unregisterCalendarObserver();syncSheetRefresh=null;pendingSyncAction=null;mainSheets.toList().forEach { it.second.setOnDismissListener(null);it.second.dismiss() };mainSheets.clear();super.onDestroy() }
    /** Q-164: everything a day can come from, in one menu; the most used stands next to the thumb. */
    private fun addChooser(anchor:View) { ReferenceUi.menu(this,anchor,listOf(
        ReferenceUi.Action(tr("Từ tệp hoặc ảnh QR"),icon=R.drawable.ic_line_doc) { startActivity(Intent(this,EventEditorActivity::class.java).putExtra("pick_import",true)) },
        ReferenceUi.Action(tr("Từ ghi chú"),icon=R.drawable.ic_line_notes) { NoteImport.paste(this) { eventsChanged("Nhập từ ghi chú") } },
        ReferenceUi.Action(tr("Nhập từ lịch"),icon=R.drawable.ic_line_cal) { requestCalendarImport() },
        ReferenceUi.Action(tr("Gõ nhanh một câu"),icon=R.drawable.ic_line_text) { quickAdd() },
        ReferenceUi.Action(tr("Thêm sự kiện"),icon=R.drawable.ic_line_plus) { editor() })) }
    private fun quickAdd() { launchingChild=true;startActivity(Intent(this,QuickAddActivity::class.java)) }
    private fun pickIcsFile() { startActivityForResult(IcsImport.openDocumentIntent(),63) }
    private fun openDay(id:Long,widgetId:Int=AppWidgetManager.INVALID_APPWIDGET_ID,thumb:SceneThumbView?=null) {
        ReferenceUi.hideKeyboard(this);openRow?.close()
        val useMorph=thumb!=null && thumb.width>0 && thumb.height>0 && ReferenceUi.motion(280L)>0L
        val rect=if(useMorph) {
            val loc=IntArray(2).also { thumb!!.getLocationOnScreen(it) }
            intArrayOf(loc[0],loc[1],loc[0]+thumb.width,loc[1]+thumb.height)
        } else null
        val launch=DayActivity.intent(this,id,widgetId,rect,if(useMorph) thumb?.boundCacheKey else null)
        val opts=if(useMorph) android.app.ActivityOptions.makeCustomAnimation(this,0,0).toBundle()
            else android.app.ActivityOptions.makeCustomAnimation(this,android.R.anim.fade_in,android.R.anim.fade_out).toBundle()
        startActivity(launch,opts)
    }
    private fun editor(id:Long=0,widgetId:Int=AppWidgetManager.INVALID_APPWIDGET_ID) {
        ReferenceUi.hideKeyboard(this);openRow?.close()
        val launch=Intent(this,EventEditorActivity::class.java).putExtra("event_id",id)
        if(widgetId!=AppWidgetManager.INVALID_APPWIDGET_ID) launch.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId)
        startActivity(launch,android.app.ActivityOptions.makeCustomAnimation(this,android.R.anim.fade_in,android.R.anim.fade_out).toBundle())
    }
    private var settingsSample:Event?=null
    private lateinit var settingsWidgetTheme:WidgetTheme
    private fun showHome(deferHiddenHome:Boolean=false) {
        activeV7Poster?.releaseArtwork();activeV7Poster=null
        noteScroll()
        settingsWidgetTheme=store.defaultWidgetTheme()
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val ground=SceneArt.ground(isLight)
        val pageInk=if(isLight) 0xFF1B1A22.toInt() else 0xFFF2F0EC.toInt()
        val pageMuted=if(isLight) 0xFF575144.toInt() else 0xFFBCBAC6.toInt()
        window.decorView.background=android.graphics.drawable.ColorDrawable(ground)
        // Every page reaches behind the clock and the gesture bar; what must stay clear of them is inset below.
        if(Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false)
        if(Build.VERSION.SDK_INT>=29) window.isNavigationBarContrastEnforced=false
        ReferenceUi.applySystemBars(window,light=isLight,barColor=Color.TRANSPARENT)

        val circleBg=if(isLight) 0xA6FFFAF0.toInt() else 0x730A0F24
        val circleBorder=if(isLight) 0x1C1B1A22 else 0x30FFFFFF
        val container=FrameLayout(this).apply { setBackgroundColor(ground) }
        container.setOnClickListener { openRow?.close();ReferenceUi.hideKeyboard(this) }
        val root=FrameLayout(this).apply {
            setBackgroundColor(ground)
            tag="home_focus_sink"
            isFocusableInTouchMode=true
        }
        val pages=FrameLayout(this).apply { tag="tab_pages";addView(root,FrameLayout.LayoutParams(-1,-1)) }
        container.addView(pages,FrameLayout.LayoutParams(-1,-1))
        val tabPages=arrayOfNulls<View>(TabBar.SIZE).also { it[TabBar.DAYS]=root }
        val dock=FrameLayout(this).apply { clipChildren=false;clipToPadding=false }
        var edgeTop=0;var edgeBottom=0
        fun clearOfDock(page:View?) { if(page!==root && page is FrameLayout) ReferenceUi.pageInsets(page,edgeTop,edgeBottom+dp(TabBar.HEIGHT.toInt()-4)) }

        /** BUG-109: scale hero scene height on short screens (e.g. 1080×1920) and large text so TabBar never covers the hero subtitle. */
        fun heroBottomDp():Float {
            val dm=resources.displayMetrics
            val screenHDp=dm.heightPixels/dm.density
            val fontScale=resources.configuration.fontScale.coerceIn(1f,1.5f)
            return (screenHDp-(188f+96f*fontScale)).coerceIn(220f,HERO_BOTTOM_DP)
        }
        val heroHeightDp=heroBottomDp()
        val heroRatio=heroHeightDp/HERO_BOTTOM_DP
        var homeBuilt=false
        lateinit var poster:V7PosterView
        lateinit var sceneView:SceneView
        lateinit var searchTopSpacer:View
        lateinit var list:LinearLayout
        lateinit var scroll:ScrollView
        lateinit var topBar:LinearLayout
        lateinit var searchButton:CircleAction
        lateinit var searchRow:LinearLayout
        lateinit var search:EditText
        lateinit var closeButton:CircleAction
        fun updateScrollBounds() {
            if(!homeBuilt) return
            val lp=scroll.layoutParams as FrameLayout.LayoutParams
            val wantMargin=if(searching) edgeBottom+dp(64) else 0
            if(lp.bottomMargin!=wantMargin) { lp.bottomMargin=wantMargin;scroll.layoutParams=lp }
            val wantPad=if(searching) dp(8) else edgeBottom+dp(TabBar.HEIGHT.toInt()+24)
            if(scroll.paddingBottom!=wantPad) scroll.setPadding(0,0,0,wantPad)
        }
        fun applyHomeInsets() {
            if(!homeBuilt) return
            topBar.setPadding(dp(16),edgeTop+dp(12),dp(16),dp(8))
            searchTopSpacer.layoutParams=(searchTopSpacer.layoutParams as LinearLayout.LayoutParams).apply { height=edgeTop+dp(64) }
            updateScrollBounds()
        }

        if(Build.VERSION.SDK_INT>=30) container.setOnApplyWindowInsetsListener { v,insets ->
            val bars=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val keyboard=insets.getInsets(WindowInsets.Type.ime()).bottom
            v.setPadding(bars.left,0,bars.right,keyboard)
            edgeTop=bars.top;edgeBottom=if(keyboard>0) 0 else bars.bottom
            applyHomeInsets()
            (dock.layoutParams as FrameLayout.LayoutParams).let { if(it.bottomMargin!=edgeBottom+dp(8)) { it.bottomMargin=edgeBottom+dp(8);dock.layoutParams=it } }
            tabPages.forEach(::clearOfDock)
            insets
        } else container.fitsSystemWindows=true

        val barRow=LinearLayout(this)
        val tabs=TabBar(this,pages,isLight) { index -> barRow.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);showTab(index,true) }
        barRow.addView(tabs,LinearLayout.LayoutParams(0,-1,1f))
        val addBtn=CircleAction(this,"+",Color.TRANSPARENT,ReferenceUi.ON_ACCENT,0).apply {
            setOnClickListener { when(tab) { TabBar.TASKS -> addTask();TabBar.WIDGETS -> pinWidget();else -> addChooser(it) } }
        }
        // Accent circle is nearly opaque: skip live pages.draw() backdrop pass to save a full GPU blur every frame.
        LiquidGlass.apply(addBtn,TabBar.HEIGHT/2,(ReferenceUi.ACCENT and 0xFFFFFF) or 0xD9000000.toInt(),ReferenceUi.ACCENT)
        LiquidGlass.touch(addBtn)
        barRow.addView(addBtn,LinearLayout.LayoutParams(dp(TabBar.HEIGHT.toInt()),-1).apply { marginStart=dp(8) })
        dock.addView(barRow,FrameLayout.LayoutParams(-1,dp(TabBar.HEIGHT.toInt())))
        container.addView(dock,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM).apply { setMargins(dp(16),0,dp(16),dp(8)) })

        var onSearchToggle:(()->Unit)?=null
        var onSearchTextChange:((String)->Unit)?=null
        lateinit var toggleSearch:(Boolean,Boolean,Boolean)->Unit
        fun ensureHomeViews() {
            if(homeBuilt) return
            homeBuilt=true
            val scrollContent=FrameLayout(this).apply { setBackgroundColor(ground) }
            poster=V7PosterView(this@MainActivity,isLight).apply { tag="v7_poster";visibility=View.GONE }
            activeV7Poster=poster
            scrollContent.addView(poster,FrameLayout.LayoutParams(-1,-2))
            sceneView=SceneView(this@MainActivity,isLight,offsetDp=-46f,fadeStartDp=290f*heroRatio,fadeEndDp=(heroHeightDp+46f).coerceAtMost(590f)).apply { tag="home_scene" }
            val sceneHeightPx=maxOf(resources.displayMetrics.heightPixels,dp(768))
            scrollContent.addView(sceneView,FrameLayout.LayoutParams(-1,sceneHeightPx))
            if(ReferenceUi.rain) scrollContent.addView(RainView(this@MainActivity),FrameLayout.LayoutParams(-1,-1))

            val scrollBody=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                clipChildren=false;clipToPadding=false
                setPadding(dp(20),0,dp(20),0)
            }
            searchTopSpacer=View(this).apply {
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                visibility=View.GONE
            }
            scrollBody.addView(searchTopSpacer,LinearLayout.LayoutParams(-1,dp(64)))
            list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;clipToOutline=false;clipChildren=false;clipToPadding=false }
            scrollBody.addView(list,LinearLayout.LayoutParams(-1,-2))
            scrollContent.addView(scrollBody,FrameLayout.LayoutParams(-1,-2))

            scroll=ScrollView(this).apply {
                tag="home_scroll"
                isVerticalScrollBarEnabled=false
                isFillViewport=true
                overScrollMode=View.OVER_SCROLL_IF_CONTENT_SCROLLS
                clipToPadding=false
                setBackgroundColor(ground)
                setPadding(0,0,0,dp(TabBar.HEIGHT.toInt()+24))
                addView(scrollContent,FrameLayout.LayoutParams(-1,-2))
            }
            root.addView(scroll,FrameLayout.LayoutParams(-1,-1))

            topBar=LinearLayout(this).apply {
                tag="home_top_bar"
                orientation=LinearLayout.HORIZONTAL
                gravity=Gravity.CENTER_VERTICAL
                setPadding(dp(16),dp(12),dp(16),dp(8))
            }
            val actionSize=dp(48)
            searchButton=CircleAction(this,"⌕",circleBg,pageInk,circleBorder).apply {
                tag="home_search_open"
                text=tr("Tìm sự kiện")
                contentDescription=tr("Tìm sự kiện")
            }
            val menuButton=CircleAction(this,"•••",circleBg,pageInk,circleBorder).apply {
                tag="home_menu"
                text="Menu"
                contentDescription=tr("Tuỳ chọn")
                setOnClickListener {
                    ReferenceUi.press(this)
                    ReferenceUi.hideKeyboard(this@MainActivity);openRow?.close()
                    ReferenceUi.menu(this@MainActivity,this,listOf(
                        ReferenceUi.Action(tr("Xem theo tháng")) { showMonth() },
                        ReferenceUi.Action(tr("Nhìn lại")) { showLookBack() },
                        ReferenceUi.Action(tr("Lưu trữ")) { showArchive() },
                        ReferenceUi.Action(tr("Khám phá tính năng")) { explore() }
                    ))
                }
            }
            topBar.addView(View(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(0,1,1f))
            topBar.addView(searchButton,LinearLayout.LayoutParams(actionSize,actionSize))
            topBar.addView(menuButton,LinearLayout.LayoutParams(actionSize,actionSize).apply { marginStart=dp(8) })
            root.addView(topBar,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))

            val searchPill=LinearLayout(this).apply {
                tag="home_search_glass"
                orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
                background=GradientDrawable().apply {
                    setColor(if(isLight) Color.WHITE else ReferenceUi.CONTROL)
                    cornerRadius=ReferenceUi.dp(this@MainActivity,ReferenceUi.ROUND).toFloat()
                    setStroke(dp(1),ReferenceUi.SEPARATOR)
                }
                setPadding(dp(16),0,dp(12),0)
            }
            LiquidGlass.apply(searchPill,24f,if(isLight) 0xC8FFFFFF.toInt() else 0xC82A2B36.toInt(),if(isLight) Color.WHITE else ReferenceUi.CONTROL,pages)
            searchPill.addView(SearchGlyphView(this,ReferenceUi.MUTED),LinearLayout.LayoutParams(dp(18),dp(18)).apply { marginEnd=dp(8) })
            search=field(query,tr("Tìm sự kiện")).apply { tag="home_search_input";background=null;setPadding(0,0,0,0);textSize=14f;imeOptions=EditorInfo.IME_ACTION_SEARCH }
            searchPill.addView(search,LinearLayout.LayoutParams(0,-1,1f))
            LiquidGlass.touch(searchPill,search)
            searchPill.setOnClickListener {
                search.requestFocus()
                getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    .showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            }
            search.setOnFocusChangeListener { _,focused -> if(focused) openRow?.close() }
            search.setOnEditorActionListener { _,action,_ -> if(action==EditorInfo.IME_ACTION_SEARCH) { ReferenceUi.hideKeyboard(this);true } else false }
            search.addTextChangedListener(object:android.text.TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { onSearchTextChange?.invoke(s.toString()) }
                override fun afterTextChanged(s:android.text.Editable?) {}
            })
            searchRow=LinearLayout(this).apply { tag="home_search_row";gravity=Gravity.CENTER_VERTICAL;visibility=View.GONE }
            searchRow.addView(searchPill,LinearLayout.LayoutParams(0,dp(48),1f))
            closeButton=CircleAction(this,"×",Color.TRANSPARENT,if(isLight) ReferenceUi.TEXT else Color.WHITE,0).apply { tag="home_search_close";text=tr("Đóng tìm kiếm") }
            LiquidGlass.apply(closeButton,24f,if(isLight) 0xC8FFFFFF.toInt() else 0xC82A2B36.toInt(),if(isLight) Color.WHITE else ReferenceUi.CONTROL,pages)
            LiquidGlass.touch(closeButton)
            searchRow.addView(closeButton,LinearLayout.LayoutParams(dp(48),dp(48)).apply { marginStart=dp(8) })
            dock.addView(searchRow,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL))

            searchButton.setOnClickListener { openRow?.close();toggleSearch(true,true,true) }
            closeButton.setOnClickListener { toggleSearch(false,true,false) }
            applyHomeInsets()
        }

        /** Q-258 #4: the magnifier expands into the search bar; IME opens only after expansion settles, and close shrinks back to the magnifier. */
        val locBtn=IntArray(2);val locDock=IntArray(2)
        var searchToken=0
        fun searchOrigin():Triple<Float,Float,Pair<Float,Float>> {
            if(!homeBuilt || searchButton.width<=0 || dock.width<=0) return Triple(0f,0f,0.88f to 0.94f)
            searchButton.getLocationInWindow(locBtn)
            dock.getLocationInWindow(locDock)
            val dx=(locBtn[0]+searchButton.width/2f)-(locDock[0]+dock.width/2f)
            val dy=(locBtn[1]+searchButton.height/2f)-(locDock[1]+dock.height/2f)
            val sx=(searchButton.width.toFloat()/dock.width.coerceAtLeast(1)).coerceIn(0.14f,0.5f)
            val sy=(searchButton.height.toFloat()/dock.height.coerceAtLeast(1)).coerceIn(0.6f,1f)
            return Triple(dx,dy,sx to sy)
        }
        fun showSearchKeyboard() {
            if(!homeBuilt || isDestroyed || isFinishing || !searching || !search.isAttachedToWindow) return
            search.requestFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                ?.showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        fun resetSearchTransforms() {
            if(!homeBuilt) return
            searchRow.translationX=0f;searchRow.translationY=0f;searchRow.scaleX=1f;searchRow.scaleY=1f;searchRow.alpha=1f
        }
        toggleSearch={ open,animate,focusKeyboard ->
            if(open) ensureHomeViews()
            searching=open
            updateScrollBounds()
            val token=++searchToken
            if(!homeBuilt) {
                barRow.visibility=View.VISIBLE;barRow.alpha=1f;barRow.scaleX=1f
                onBack(if(tab!=TabBar.DAYS) { { showTab(TabBar.DAYS,true) } } else null)
            } else {
                for(v in listOf(searchRow,barRow,searchButton)) v.animate().cancel()
                if(open) {
                    onSearchToggle?.invoke()
                    val ms=if(animate) ReferenceUi.motion(260L) else 0L
                    searchRow.visibility=View.VISIBLE
                    if(ms==0L) {
                        resetSearchTransforms()
                        barRow.alpha=1f;barRow.visibility=View.GONE
                        searchButton.alpha=0f
                        if(focusKeyboard) showSearchKeyboard()
                    } else {
                        val (dx,dy,scales)=searchOrigin()
                        searchRow.pivotX=dock.width/2f;searchRow.pivotY=dock.height/2f
                        searchRow.translationX=dx;searchRow.translationY=dy
                        searchRow.scaleX=scales.first;searchRow.scaleY=scales.second;searchRow.alpha=0.25f
                        searchRow.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(ms).setInterpolator(ReferenceUi.EASE_OUT)
                            .withEndAction { if(searching && searchToken==token && focusKeyboard) showSearchKeyboard() }.start()
                        searchButton.animate().alpha(0f).setDuration(ms/2).setInterpolator(ReferenceUi.EASE_OUT).start()
                        barRow.animate().alpha(0f).setDuration(ms/2).withEndAction { if(searching) barRow.visibility=View.GONE }.start()
                    }
                } else {
                    val hadText=search.text.isNotEmpty()
                    ReferenceUi.hideKeyboard(this);if(hadText) search.setText("");search.clearFocus()
                    if(!hadText) onSearchToggle?.invoke()
                    val ms=if(animate) ReferenceUi.motion(190L) else 0L
                    barRow.visibility=View.VISIBLE
                    if(ms==0L) {
                        barRow.alpha=1f;barRow.scaleX=1f
                        searchRow.visibility=View.GONE;resetSearchTransforms()
                        searchButton.alpha=1f
                    } else {
                        val (dx,dy,scales)=searchOrigin()
                        barRow.alpha=0f;barRow.animate().alpha(1f).setDuration(ms).setInterpolator(ReferenceUi.EASE_OUT).withEndAction(null).start()
                        searchButton.animate().alpha(1f).setDuration(ms).setInterpolator(ReferenceUi.EASE_OUT).start()
                        searchRow.pivotX=dock.width/2f;searchRow.pivotY=dock.height/2f
                        searchRow.animate().translationX(dx).translationY(dy).scaleX(scales.first).scaleY(scales.second).alpha(0f)
                            .setDuration(ms).setInterpolator(ReferenceUi.EASE_IN)
                            .withEndAction { if(!searching) { searchRow.visibility=View.GONE;resetSearchTransforms() } }.start()
                    }
                }
                onBack(if(open) { { toggleSearch(false,true,false) } } else if(tab!=TabBar.DAYS) { { showTab(TabBar.DAYS,true) } } else null)
            }
        }
        if(pendingFocusSearch) tab=TabBar.DAYS
        val lazyHome=deferHiddenHome && tab!=TabBar.DAYS && !searching && !pendingFocusSearch
        if(!lazyHome) ensureHomeViews()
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
            ensureHomeViews()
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

        var savedAll=emptyList<Event>()
        var sorted=emptyList<Event>()
        var filterHome:((List<Event>)->Unit)?=null
        var tasks:List<StudyPlan.Task>?=null // read once for a search, not at every letter
        fun taskHits()=if(query.isBlank()) emptyList() else (tasks ?: StudyPlan.all(listOf(store.inbox())+openEvents()).also { tasks=it }).filter { Lang.finds(it.name,query) || Lang.finds(it.item.note,query) }
        /** Footer entries under the list: task search hits, LookBack entry (when past days exist), and HomeSoon picks (when 1..3 events). */
        fun footer(again:()->Unit) {
            for(name in listOf("home_soon","home_task_hits","home_lookback_entry","home_widget_banner_group")) {
                list.findViewWithTag<View>(name)?.let(list::removeView)
            }
            if(contextWidgetId!=AppWidgetManager.INVALID_APPWIDGET_ID) {
                val wid=contextWidgetId
                val banner=ReferenceUi.lineGroup(list).apply {
                    tag="home_widget_banner_group"
                    (layoutParams as LinearLayout.LayoutParams).topMargin=dp(16)
                }
                ReferenceUi.lineRow(banner,tr("Cài đặt widget này"),icon=R.drawable.ic_line_sliders,titleColor=accent) {
                    startActivity(Intent(this,WidgetConfigureActivity::class.java)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,wid))
                }.apply { tag="widget_settings_banner" }
                // Place right under the hero card when it exists so the banner is easy to reach.
                if(list.getChildAt(0)?.tag=="home_hero_card") {
                    list.removeView(banner)
                    list.addView(banner,1)
                }
            }
            val hits=taskHits()
            if(hits.isNotEmpty()) list.addView(LinearLayout(this).apply {
                tag="home_task_hits";orientation=LinearLayout.VERTICAL
                ReferenceUi.lineSection(this,tr("Việc"),topDp=16f)
                val rows=ReferenceUi.lineGroup(this)
                hits.take(8).forEach { task ->
                    ReferenceUi.lineRow(rows,task.name,listOfNotNull(Countdown.shortDate(task.day),task.time?.format(StudyPlan.CLOCK)).joinToString(" · "),R.drawable.ic_line_check,chevron=true) {
                        ReferenceUi.hideKeyboard(this@MainActivity);store.find(task.event.id)?.let { showChecklistSheet(it) { tasks=null;again() } }
                    }
                }
            },LinearLayout.LayoutParams(-1,-2))
            if(!searching && query.isBlank() && sorted.isNotEmpty()) {
                val lookBackDays=LookBack.days(savedAll)
                val hasPast=lookBackDays.isNotEmpty() || sorted.any { Countdown.occurrence(it).past }
                if(hasPast) {
                    val sub=if(lookBackDays.isNotEmpty()) "${lookBackDays.size} ${tr("ngày đã tới",lookBackDays.size)}" else tr("Ngày nào đã tới cũng thành một con tem")
                    list.addView(LinearLayout(this).apply {
                        tag="home_lookback_entry"
                        orientation=LinearLayout.HORIZONTAL
                        gravity=Gravity.CENTER_VERTICAL
                        minimumHeight=dp(56)
                        setPadding(0,dp(16),0,dp(16))
                        isClickable=true;isFocusable=true
                        contentDescription="${tr("Nhìn lại")}, $sub"
                        val labels=LinearLayout(this@MainActivity).apply { orientation=LinearLayout.VERTICAL }
                        labels.addView(text(tr("Nhìn lại"),16f,pageInk).apply {
                            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                        })
                        labels.addView(text(sub,14f,pageMuted),LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
                        addView(labels,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(8) })
                        addView(ChevronView(this@MainActivity,pageMuted),LinearLayout.LayoutParams(dp(8),dp(13)))
                        setOnClickListener { ReferenceUi.press(this);showLookBack() }
                    },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) })
                }
            }
            val picks=if(searching || query.isNotEmpty() || sorted.isEmpty() || store.soonHidden()) emptyList() else HomeSoon.picks(sorted)
            if(picks.isEmpty()) return
            fun event(pick:QuickPick)=QuickPicks.applyTo(store.newEvent(),pick)
            var adding=false
            list.addView(HomeSoon.view(this,picks,0f,
                hide={ store.hideSoon();list.findViewWithTag<View>("home_soon")?.let { ReferenceUi.collapse(it,again) } },
                open={ launchingChild=true;startActivity(Intent(this,EventEditorActivity::class.java).putExtra("prefill_event",EventCodec.encode(event(it)).toString())) }) { pick,face ->
                    if(adding) return@view
                    adding=true
                    HomeSoon.done(face)
                    val saved=store.save(event(pick))
                    CalendarSync.syncSingleEvent(this,saved.id);eventsChanged("Thêm ngày lễ")
                    // Long enough to see the tick, then the day takes its place in the list.
                    list.postDelayed({ if(!isDestroyed && !isFinishing) ReferenceUi.melt(this,again) },if(ReferenceUi.duration()==0L) 0L else 220L)
                },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(16) })
        }
        fun bindBackdropForHero(hero:Event?) {
            val isSearching=searching || query.isNotBlank()
            if(isSearching) {
                poster.visibility=View.GONE
                sceneView.visibility=View.GONE
                searchTopSpacer.visibility=View.VISIBLE
                return
            }
            searchTopSpacer.visibility=View.GONE
            if(hero==null) {
                poster.visibility=View.VISIBLE
                poster.prepareArtwork()
                sceneView.visibility=View.VISIBLE
                sceneView.fadeStartDp=330f
                sceneView.fadeEndDp=600f
                sceneView.setBitmap(null,isLight)
                sceneView.drawGroundWhenEmpty=false
                return
            }
            sceneView.visibility=View.VISIBLE
            sceneView.offsetDp=SceneArt.homeOffsetDp(this,hero)*heroRatio
            sceneView.fadeStartDp=290f*heroRatio
            sceneView.fadeEndDp=(heroHeightDp+46f).coerceAtMost(590f)
            val hasPic=SceneArt.hasPicture(this,hero)
            if(hasPic) {
                poster.visibility=View.GONE
                poster.releaseArtwork()
                sceneView.bind(hero,isLight)
            } else {
                poster.visibility=View.VISIBLE
                poster.prepareArtwork()
                sceneView.setBitmap(null,isLight)
                sceneView.drawGroundWhenEmpty=false
            }
        }
        val made=IntArray(TabBar.SIZE) { -1 } // App.changes when the page was made
        var tasksDueChanges=-1;var tasksDue=false
        fun populate(reload:Boolean=false) {
            ensureHomeViews()
            openRow?.close(false);openRow=null
            if(reload) {
                made[TabBar.DAYS]=App.changes
                val saved=store.events()
                savedAll=saved
                val all=saved.filterNot(store::isArchived)
                settingsSample=all.firstOrNull() ?: saved.firstOrNull()
                // CAT-GIAM #27: the home and the archive always count by date; a day that should stand first is pinned.
                sorted=Countdown.sorted(all).let { list ->
                    list.firstOrNull(::isPinned)?.let { first -> listOf(first)+(list-first) } ?: list
                }
                filterHome=null;tasks=null
            }
            searchButton.visibility=if(sorted.isEmpty() && !searching) View.GONE else View.VISIBLE
            val events=if(query.isEmpty()) sorted else sorted.filter {
                listOf(it.title,it.notes,it.location).any { field -> Lang.finds(field,query) }
            }
            if(events.isNotEmpty() && filterHome!=null) {
                if(list.getChildAt(0)?.tag !in setOf("home_hero_card","home_upcoming_list")) list.removeAllViews()
                bindBackdropForHero(if(searching || query.isBlank().not()) null else events.first())
                filterHome!!(events)
                footer { populate(reload=true) }
                return
            }
            list.removeAllViews()
            if(events.isEmpty()) {
                bindBackdropForHero(null)
                val quick=if(query.isNotBlank()) QuickAdd.parse(query,now=java.time.LocalTime.now()) else null
                if(quick!=null) {
                    val quickGroup=ReferenceUi.lineGroup(list).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(4) }
                    ReferenceUi.lineRow(quickGroup,QuickAdd.suggestionLabel(quick),"",R.drawable.ic_line_cal,chevron=true,titleColor=accent) {
                        ReferenceUi.hideKeyboard(this)
                        val prefill=EventCodec.encode(quick).toString()
                        // Clear the sentence so the new event shows on return and can't be added twice.
                        search.setText("");search.clearFocus()
                        startActivity(Intent(this,EventEditorActivity::class.java).putExtra("prefill_event",prefill))
                    }.apply { tag="home_quick_add_row" }
                } else if(query.isNotBlank()) {
                    if(taskHits().isEmpty()) ReferenceUi.lineGroup(list).addView(text(tr("Không có sự kiện nào khớp."),14f,pageMuted).apply { tag="home_no_match";setPadding(dp(16),dp(16),dp(16),dp(16)) })
                } else {
                    list.addView(emptyHomeBlock(isLight,pageInk,pageMuted) { populate(reload=true) },LinearLayout.LayoutParams(-1,-2))
                }
            } else {
                bindBackdropForHero(if(searching || query.isBlank().not()) null else events.first())
                val applyFilter=filterHome ?: populateSceneHome(list,sorted,isLight,pageInk,pageMuted) { populate(reload=true) }.also { filterHome=it }
                applyFilter(events)
            }
            footer { populate(reload=true) }
        }
        onSearchToggle={ if(homeBuilt) { populate();scroll.scrollTo(0,0) } }
        onSearchTextChange={ text -> query=text;populate();scroll.scrollTo(0,0) }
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
            if(tasksDueChanges!=App.changes) {
                tasksDueChanges=App.changes
                tasksDue=StudyPlan.all(store.events().filterNot { it.archived }+store.inbox()).any { !it.day.isAfter(LocalDate.now()) }
            }
            tabs.mark(TabBar.TASKS,tasksDue)
            addBtn.text=when(index) { TabBar.TASKS -> tr("Thêm việc");TabBar.WIDGETS -> tr("Thêm widget");else -> tr("＋  Thêm sự kiện") }
            onBack(if(index!=TabBar.DAYS) { { showTab(TabBar.DAYS,true) } } else null)
            ReferenceUi.applySystemBars(window,light=isLight,barColor=Color.TRANSPARENT)
        }
        showTab={ index,animate ->
            val old=tabPages[tab]
            if(index==tab && old!=null && animate) (if(index==TabBar.DAYS) { if(homeBuilt) scroll else null } else old.findViewWithTag<ScrollView>("sheet_scroll"))?.smoothScrollTo(0,0)
            else {
                openRow?.close();if(searching) toggleSearch(false,true,false)
                val step=index-tab
                // What was ticked or added on another page shows on the one you come back to; skip full rebuild when nothing changed.
                if(index==TabBar.DAYS) { ensureHomeViews();if(made[TabBar.DAYS]!=App.changes) populate(reload=true) }
                else if(tabPages[index]==null || index==TabBar.TASKS && made[index]!=App.changes) make(index)
                else if(index==TabBar.SETTINGS && made[index]!=App.changes) { made[index]=App.changes;settingsFolds?.again() }
                val new=tabPages[index]!!
                place(index);tabs.select(index,animate)
                for(page in tabPages) if(page!=null && page!==new && page!==old) page.visibility=View.GONE
                new.visibility=View.VISIBLE;new.animate().cancel()
                if(!animate || ReferenceUi.duration()==0L) { new.alpha=1f;new.translationX=0f;if(old!==new) old?.visibility=View.GONE }
                else {
                    ReferenceUi.quick(window,360L)
                    val shift=dp(20)*Integer.signum(step).toFloat()
                    pages.bringChildToFront(new)
                    new.alpha=0.85f;new.translationX=shift
                    new.animate().alpha(1f).translationX(0f).setDuration(200L).setInterpolator(ReferenceUi.EASE_OUT).withEndAction {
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
        toggleSearch(query.isNotEmpty() || focusSearch,false,false)
        if(tab==TabBar.DAYS) { tabs.select(tab,false);place(tab) } else showTab(tab,false)
        if(searching) onBack { toggleSearch(false,true,false) }
        setContentView(container);container.requestApplyInsets()
        built=stamp()
        // When rebuilding directly on Settings/Tasks/Widgets (e.g. Light switch), defer hidden Home until after idle so it never janks the crossfade.
        if(!lazyHome) populate(reload=true)
        else still(1_800L) { ensureHomeViews();if(made[TabBar.DAYS]!=App.changes) populate(reload=true) }
    }

    /** Scene-first home list: hero block + flat rows with 52 dp cropped scene tiles and one optional "Đã qua" section header. */
    private fun populateSceneHome(
        parent:LinearLayout,
        events:List<Event>,
        isLight:Boolean,
        ink:Int,
        subInk:Int,
        changed:()->Unit
    ):(List<Event>)->Unit {
        val container=LinearLayout(this).apply {
            tag="home_upcoming_list"
            orientation=LinearLayout.VERTICAL
            clipChildren=false;clipToPadding=false
        }
        val counts=events.associate { it.id to v7RowCount(it) }
        val pastFlags=events.associate { it.id to Countdown.occurrence(it).past }
        val measurePaint=android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,14f,resources.displayMetrics)
        }
        var maxUnitPx=0
        events.forEach { e ->
            val u=counts.getValue(e.id).second
            if(u.isNotBlank()) {
                val w=kotlin.math.ceil(measurePaint.measureText(u).toDouble()).toInt()+dp(8)
                if(w>maxUnitPx) maxUnitPx=w
            }
        }

        val pastHeader=text(tr("Đã qua"),14f,subInk).apply {
            tag="home_past_header"
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            maxLines=1
            setPadding(0,dp(20),0,dp(4))
        }
        val rowViews=events.map { e -> e.id to sceneEventRow(e,isLight,ink,subInk,maxUnitPx,counts.getValue(e.id),changed) }

        var heroId:Long?=null
        return { matches ->
            val inSearch=searching || query.isNotBlank()
            val hero=matches.first()
            if(inSearch) {
                heroId=null
                if(parent.getChildAt(0)?.tag=="home_hero_card") parent.removeViewAt(0)
            } else if(hero.id!=heroId || parent.getChildAt(0)?.tag!="home_hero_card") {
                heroId=hero.id
                if(parent.getChildAt(0)?.tag=="home_hero_card") parent.removeViewAt(0)
                val card=sceneHeroCard(hero,ink,subInk,changed)
                parent.addView(card,0,LinearLayout.LayoutParams(-1,-2))
            }
            val ids=(if(inSearch) matches else matches.drop(1)).mapTo(hashSetOf()) { it.id }
            val visible=linkedSetOf<View>()
            var addedPastHeader=false
            for((id,row) in rowViews) {
                if(id !in ids) continue
                if(!inSearch && pastFlags[id]==true && !addedPastHeader) {
                    addedPastHeader=true
                    visible.add(pastHeader)
                }
                visible.add(row)
            }
            for(i in container.childCount-1 downTo 0)
                if(container.getChildAt(i) !in visible) container.removeViewAt(i)
            visible.forEachIndexed { index,view ->
                if(view.parent==null) container.addView(view,index,LinearLayout.LayoutParams(-1,-2))
            }
            if(visible.isEmpty()) parent.removeView(container)
            else if(container.parent==null) parent.addView(container,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(if(inSearch) 0 else 20) })
            else (container.layoutParams as LinearLayout.LayoutParams).let { lp ->
                val wantTop=dp(if(inSearch) 0 else 20)
                if(lp.topMargin!=wantTop) { lp.topMargin=wantTop;container.layoutParams=lp }
            }
        }
    }

    private fun sceneHeroCard(hero:Event,ink:Int,subInk:Int,changed:()->Unit):LinearLayout {
        val (numText,subText)=homeHeroDisplay(hero)
        val density=resources.displayMetrics.density
        val card=LinearLayout(this).apply {
            tag="home_hero_card"
            orientation=LinearLayout.VERTICAL
            clipChildren=false;clipToPadding=false
            isClickable=true;isFocusable=true
            contentDescription=listOf(hero.title,numText,subText).filter { it.isNotBlank() }.joinToString(", ")
            setOnClickListener { ReferenceUi.press(this);openDay(hero.id) }
            setOnLongClickListener { showStampMenu(this,hero,changed);true }
        }
        val countFrame=FrameLayout(this).apply {
            clipChildren=false;clipToPadding=false
        }
        val heroBottomDp=(resources.displayMetrics.heightPixels/density-(188f+96f*resources.configuration.fontScale.coerceIn(1f,1.5f))).coerceIn(220f,HERO_BOTTOM_DP)
        val heroRatio=(heroBottomDp/HERO_BOTTOM_DP).coerceIn(0.65f,1f)
        val numberView=HeroNumberView(this,digitMaxSp=176f*heroRatio,wordMaxSp=64f*heroRatio,ink=ink,alignEnd=false).apply {
            tag="home_hero_number"
            setCount(numText)
        }
        countFrame.addView(numberView,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.START))
        card.addView(countFrame,LinearLayout.LayoutParams(-1,(heroBottomDp*density).toInt()))

        val titleView=text(hero.title,28f,ink,bold=true).apply {
            tag="home_hero_title"
            letterSpacing=-0.015f
            maxLines=2;ellipsize=TextUtils.TruncateAt.END
            setLineSpacing(dp(4).toFloat(),1f)
            if(Build.VERSION.SDK_INT>=28) isAccessibilityHeading=true
        }
        card.addView(titleView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) })

        val subtitleView=text(subText,14f,ink).apply {
            tag="home_hero_subtitle"
            maxLines=2;ellipsize=TextUtils.TruncateAt.END
            setLineSpacing(dp(4).toFloat(),1f)
        }
        if(hero.checklist.isNotEmpty()) {
            subtitleView.contentDescription="$subText, ${tr("Việc cần làm")}"
            subtitleView.isClickable=true;subtitleView.isFocusable=true
            subtitleView.minimumHeight=dp(48)
            subtitleView.gravity=Gravity.CENTER_VERTICAL
            subtitleView.setOnClickListener { ReferenceUi.press(subtitleView);showChecklistSheet(hero,changed=changed) }
            subtitleView.setOnLongClickListener { card.performLongClick() }
        }
        card.addView(subtitleView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
        return card
    }

    private fun sceneEventRow(
        e:Event,
        isLight:Boolean,
        ink:Int,
        subInk:Int,
        unitColPx:Int,
        count:Triple<String,String,Boolean>,
        changed:()->Unit
    ):SwipeEventRow {
        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(72);setPadding(0,dp(8),0,dp(8))
            contentDescription=e.title
        }
        val thumb=SceneThumbView(this).apply {
            tag="home_row_thumb_${e.id}"
            bind(e,isLight)
        }
        row.addView(thumb,LinearLayout.LayoutParams(dp(52),dp(52)).apply { marginEnd=dp(16) })

        val middle=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        middle.addView(text(e.title,16f,ink).apply {
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2).toFloat(),1f)
            if(Build.VERSION.SDK_INT>=29) breakStrategy=android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY
        })
        val sub=Countdown.metaLine(e)
        if(sub.isNotBlank()) {
            val line=text(sub,14f,subInk).apply { maxLines=if(e.lasts>0 || resources.configuration.fontScale>=1.2f) 2 else 1;ellipsize=TextUtils.TruncateAt.END }
            middle.addView(line,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
            if(e.checklist.isNotEmpty()) {
                line.tag="home_tasks_${e.id}";line.contentDescription="$sub, ${tr("Việc cần làm")}"
                line.setOnClickListener { if(openRow?.isRevealed==true) openRow?.close() else { ReferenceUi.press(row);showChecklistSheet(e,changed=changed) } }
                row.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ ->
                    row.touchDelegate=android.view.TouchDelegate(android.graphics.Rect(middle.left,middle.top+line.top-dp(2),middle.right,row.height),line)
                }
            }
        }
        row.addView(middle,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(8) })

        val (numText,unitText,isToday)=count
        val counter=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM or Gravity.END;isBaselineAligned=false }
        counter.addView(text(numText,if(isToday) 14f else 28f,ink).apply {
            typeface=if(isToday) Typeface.create("sans-serif-medium",Typeface.NORMAL) else if(isLight) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
            fontFeatureSettings="tnum";letterSpacing=-0.03f;maxLines=1;gravity=Gravity.END
            if(!isToday) minWidth=dp(40)
            else { maxWidth=resources.displayMetrics.widthPixels/3;maxLines=2;ellipsize=TextUtils.TruncateAt.END }
        },LinearLayout.LayoutParams(-2,-2))
        if(unitText.isNotBlank()) {
            counter.addView(text(unitText,14f,subInk).apply {
                maxLines=1;gravity=Gravity.START;setPadding(dp(4),0,0,dp(4))
            },LinearLayout.LayoutParams(unitColPx,-2))
        }
        row.addView(counter,LinearLayout.LayoutParams(-2,-2))

        lateinit var swipe:SwipeEventRow
        val gone={ ReferenceUi.collapse(swipe,changed) }
        val actions=listOf(
            SwipeEventRow.Action(tr("Xóa"),"delete") { confirmDelete(e,false,gone) },
            SwipeEventRow.Action(tr("Chia sẻ"),"share") { ReferenceUi.hideKeyboard(this);EventShare.show(this,e) },
            SwipeEventRow.Action(tr("Lưu trữ"),"archive") { store.archive(e,true);CalendarSync.syncSingleEvent(this,e.id);eventsChanged("Lưu trữ");gone() }
        )
        swipe=SwipeEventRow(this,row,actions,Color.TRANSPARENT,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },
            onHold={ if(!it.isRevealed) showStampMenu(it,e,changed) },
            onTap={ openDay(e.id,thumb=thumb) })
        return swipe
    }

    /** Empty state matching c2-11: Daybound sky, question heading, and three starter picks (Tết, birthday, trip). */
    private fun emptyHomeBlock(isLight:Boolean,ink:Int,subInk:Int,changed:()->Unit):LinearLayout {
        val density=resources.displayMetrics.density
        val screenH=resources.displayMetrics.heightPixels/density
        val topDp=minOf(EMPTY_TOP_DP,screenH*0.48f)
        val today=LocalDate.now()
        val block=LinearLayout(this).apply {
            tag="home_empty_block"
            orientation=LinearLayout.VERTICAL
            clipChildren=false;clipToPadding=false
        }
        block.addView(View(this).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(-1,(topDp*density).toInt()))
        block.addView(text(tr("Bạn đang chờ ngày nào?"),28f,ink,bold=true).apply {
            tag="home_empty_title"
            letterSpacing=-0.015f
            setLineSpacing(dp(4).toFloat(),1f)
            if(Build.VERSION.SDK_INT>=28) isAccessibilityHeading=true
        },LinearLayout.LayoutParams(-1,-2))
        block.addView(text(tr("Thêm một ngày, cảnh của ngày đó sẽ hiện ở đây."),14f,ink).apply {
            tag="home_empty_subtitle"
            setLineSpacing(dp(4).toFloat(),1f)
        },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })

        val picksBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        fun openPrefill(key:String) {
            val prefill=Welcome.event(store.newEvent(),key,today)
            launchingChild=true
            startActivity(Intent(this,EventEditorActivity::class.java).putExtra("prefill_event",EventCodec.encode(prefill).toString()))
        }
        fun starterRow(
            rowTag:String,
            scene:StampArt.Scene,
            title:String,
            subtitle:String,
            daysLeft:Long?,
            onClick:()->Unit
        ):LinearLayout = LinearLayout(this).apply {
            tag=rowTag
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(72);setPadding(0,dp(8),0,dp(8))
            isClickable=true;isFocusable=true
            contentDescription=if(daysLeft!=null) "$title, $daysLeft ${Lang.unit(CountUnit.DAYS,daysLeft)}" else "$title, $subtitle"
            val thumb=SceneThumbView(this@MainActivity).apply { bindScene(scene,isLight) }
            addView(thumb,LinearLayout.LayoutParams(dp(52),dp(52)).apply { marginEnd=dp(16) })
            val middle=LinearLayout(this@MainActivity).apply { orientation=LinearLayout.VERTICAL }
            middle.addView(text(title,16f,ink).apply {
                typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                maxLines=2;ellipsize=TextUtils.TruncateAt.END
            })
            middle.addView(text(subtitle,14f,subInk).apply {
                maxLines=1;ellipsize=TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
            addView(middle,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(8) })
            if(daysLeft!=null) {
                val counter=LinearLayout(this@MainActivity).apply {
                    orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM or Gravity.END;isBaselineAligned=false
                }
                counter.addView(text(daysLeft.toString(),28f,ink).apply {
                    typeface=if(isLight) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
                    fontFeatureSettings="tnum";letterSpacing=-0.03f;maxLines=1
                })
                counter.addView(text(Lang.unit(CountUnit.DAYS,daysLeft),14f,subInk).apply {
                    maxLines=1;setPadding(dp(4),0,0,dp(4))
                })
                addView(counter,LinearLayout.LayoutParams(-2,-2))
            } else {
                addView(ImageView(this@MainActivity).apply {
                    setImageDrawable(ReferenceUi.tintedLineDrawable(this@MainActivity,R.drawable.ic_line_plus,ink))
                    scaleType=ImageView.ScaleType.FIT_CENTER
                    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },LinearLayout.LayoutParams(dp(22),dp(22)))
            }
            setOnClickListener { ReferenceUi.press(this);onClick() }
        }

        val tetPick=QuickPicks.all.first { it.key=="tet_am" }
        val tetDate=QuickPicks.nextDate(tetPick,today)
        val tetDays=java.time.temporal.ChronoUnit.DAYS.between(today,tetDate)
        var addingTet=false
        picksBox.addView(starterRow("home_empty_tet_am",StampArt.Scene.TET,tetPick.label,Countdown.shortDate(tetDate),tetDays) {
            if(addingTet) return@starterRow
            addingTet=true
            val saved=store.save(Welcome.event(store.newEvent(),"tet_am",today))
            CalendarSync.syncSingleEvent(this,saved.id);eventsChanged("Thêm ngày lễ")
            changed()
        },LinearLayout.LayoutParams(-1,-2))
        picksBox.addView(starterRow("home_empty_birthday",StampArt.Scene.BIRTHDAY,tr("Sinh nhật một người"),tr("Bạn chọn ngày"),null) {
            openPrefill("birthday")
        },LinearLayout.LayoutParams(-1,-2))
        picksBox.addView(starterRow("home_empty_trip",StampArt.Scene.SEA,tr("Một chuyến đi"),tr("Bạn chọn ngày"),null) {
            openPrefill("trip")
        },LinearLayout.LayoutParams(-1,-2))
        block.addView(picksBox,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(20) })
        return block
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
            rawDays==0L -> Triple(Countdown.todayWord(e),"",true)
            occ.past && e.after==AfterPolicy.ZERO -> Triple("0",Countdown.dayUnit(e,0),false)
            else -> Triple(absDays.toString(),Countdown.dayUnit(e,absDays),false)
        }
    }
    /** Holding its place at the top until its day has passed. */
    private fun isPinned(e:Event)=e.pinned && !Countdown.occurrence(e).past
    private fun showStampMenu(anchor:View,e:Event,changed:()->Unit) {
        EventActions.showMenu(this,store,anchor,e,onTasks={ showChecklistSheet(e,changed=changed) },onUpdated=changed)
    }
    private fun showChecklistSheet(event:Event,typing:Boolean=false,restore:TaskSheet.Draft?=null,changed:()->Unit) {
        TaskSheet.flush() // a tick just made on the page belongs in the list that opens
        var current=(if(event.id==Event.INBOX) store.inbox() else store.find(event.id)) ?: event
        TaskSheet.show(this,current,typing,::askNotifications,restore=restore) { items -> current=saveTasks(current,items);changed() }
    }
    private fun saveTasks(event:Event,items:List<CheckItem>):Event = store.save(event.copy(checklist=items)).also {
        if(it.id!=Event.INBOX) CalendarSync.syncSingleEvent(this,it.id)
        eventsChanged("Việc cần làm")
    }
    private fun openEvents()=Countdown.sorted(store.events().filterNot { it.archived || Countdown.occurrence(it).past })
    private fun tasksPage()=ReferenceUi.page(this,tr("Việc"),tabHero()) { body ->
        lateinit var fill:()->Unit
        fill={
            TaskSheet.flush()
            TaskSheet.page(this,body,listOf(store.inbox())+openEvents(),{ event,item,next ->
                store.find(event.id)?.let { fresh ->
                    val list=fresh.checklist.toMutableList();val at=list.indexOf(item)
                    if(at>=0) {
                        val now=if(next!=null && next.done!=item.done) StudyPlan.tick(fresh,at,next.done) else list.apply { if(next==null) removeAt(at) else set(at,next) }
                        saveTasks(fresh,StudyPlan.sorted(now,Countdown.last(fresh)))
                    }
                }
                // A tick stays where it is, struck through, until you come back to this page.
                if(next==null || next.done==item.done) { fill();if(next!=null && StudyPlan.time(next)!=null) askNotifications() }
            },{ event,typing -> store.find(event.id)?.let { showChecklistSheet(it,typing) { fill() } } },{ event,thumb ->
                openDay(event.id,thumb=thumb)
            })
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
    /** A row of the archive. */
    private fun eventRow(e:Event,changed:()->Unit):SwipeEventRow {
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),dp(12),dp(16),dp(12));contentDescription=e.title }
        val labels=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        labels.addView(text(e.title,16f).apply {
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            maxLines=3;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2).toFloat(),1f)
            if(Build.VERSION.SDK_INT>=29) breakStrategy=android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY
        })
        if(e.showDate) {
            labels.space(4)
            val date=Countdown.displayDate(e)
            labels.addView(text((e.time?.let { it.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))+" " } ?: "")+date,12f,muted))
        }
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
        val count=Countdown.counter(e,seconds=false)
        val counterBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.END }
        val numberView=text(count.number,28f,ReferenceUi.TEXT).apply {
            fontFeatureSettings="tnum";maxLines=1;gravity=Gravity.END
            typeface=if(ReferenceUi.theme==AppTheme.LIGHT) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
            ReferenceUi.applyAccentGradient(this,ReferenceUi.TEXT)
        }
        counterBox.addView(numberView)
        val unitLabel=count.unit.substringBefore(" ·")
        if(unitLabel.isNotBlank()) {
            counterBox.addView(text(unitLabel,12f,muted).apply {
                maxLines=1;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.END
            },LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(4) })
        }
        row.addView(counterBox,LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(8) })
        val dotDrawable=if(WidgetRenderer.isDawnPalette(e)) GradientDrawable().apply { shape=GradientDrawable.OVAL;setColor(DawnArt.ACCENT_SOLID) }
            else { val colors=WidgetRenderer.colors(e);WidgetRenderer.gradientDrawable(colors.first,colors.second,e.gradientStyle,oval=true,mid=e.colorMid) }
        row.addView(View(this).apply { background=dotDrawable },LinearLayout.LayoutParams(dp(14),dp(14)).apply { marginStart=dp(8);marginEnd=dp(8) })
        row.addView(ChevronView(this,ReferenceUi.LINE_CHEVRON),LinearLayout.LayoutParams(dp(10),dp(14)))
        lateinit var swipe:SwipeEventRow
        val gone={ ReferenceUi.collapse(swipe,changed) }
        val actions=listOf(
            SwipeEventRow.Action(tr("Xóa"),"delete") { confirmDelete(e,true,gone) },
            SwipeEventRow.Action(tr("Khôi phục"),"restore") { store.archive(e,false);CalendarSync.syncSingleEvent(this,e.id);eventsChanged("Khôi phục");gone() }
        )
        swipe=SwipeEventRow(this,row,actions,Color.TRANSPARENT,Color.TRANSPARENT,
            onOpen={ current -> if(openRow!==current) openRow?.close();openRow=current;ReferenceUi.hideKeyboard(this) },onTap={ openDay(e.id) })
        return swipe
    }
    private fun confirmDelete(e:Event,archived:Boolean,changed:()->Unit) {
        EventActions.confirmDelete(this,store,e,archived,changed)
    }
    private fun eventsChanged(reason:String) = EventActions.notifyChanged(this,reason)
    private fun themedSheet(surface:String,title:String,applyOnBack:Boolean=true,hero:Event?=null,onShare:(()->Unit)?=null,onClosed:()->Unit={},build:(LinearLayout,()->Unit,(String,Boolean,()->Unit)->Unit)->Unit):Dialog {
        ReferenceUi.hideKeyboard(this);openRow?.close()
        var dialog:Dialog?=null
        var doneLabel:String?=null;var doneEnabled=true;var doneAction:(()->Unit)?=null
        val result=ReferenceUi.sheet(this,title,hero=hero,onShare=onShare) { body,close ->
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
                { openDay(it.id) },{ event -> (store.find(event.id) ?: event).let { showChecklistSheet(it) {} } },
                { day -> startActivity(Intent(this,EventEditorActivity::class.java).putExtra("prefill_event",EventCodec.encode(store.newEvent().copy(date=day)).toString())) })
        }
    }
    private fun showLookBack() {
        val days=LookBack.days(store.events())
        val hero=tabHero()?.takeIf { SceneArt.hasPicture(this,it) } ?: Event(0,"Đà Lạt",LocalDate.now())
        val share=days.firstOrNull()?.let { first ->
            { EventShare.showStamp(this,first.event.copy(date=first.date,time=null,repeat=RepeatUnit.NONE,extraDates=emptyList(),lunar=false,lasts=0),waited=first.waited,picture=first.picture) }
        }
        themedSheet("lookback",tr("Nhìn lại"),hero=hero,onShare=share) { body,_,_ -> LookBack.fill(this,body,days) }
    }
    private fun showArchive() {
        themedSheet("archive",tr("Đã lưu trữ")) { body,_,_ ->
            body.setOnClickListener { openRow?.close() }
            fun render() {
                openRow?.close(false);openRow=null;body.removeAllViews()
                val events=store.events().filter { store.isArchived(it) }
                val sorted=Countdown.sorted(events)
                if(sorted.isNotEmpty()) {
                    val group=ReferenceUi.lineGroup(body)
                    sorted.forEachIndexed { i,e -> group.addView(eventRow(e) { render();showHome() },LinearLayout.LayoutParams(-1,-2));if(i<sorted.lastIndex) divider(group) }
                }
                ReferenceUi.lineNote(body,if(sorted.isEmpty()) tr("Chưa cất sự kiện nào. Ở trang chủ, vuốt một sự kiện sang trái rồi chọn Lưu trữ: sự kiện được giữ lại và ẩn khỏi widget.")
                    else tr("Sự kiện đã lưu trữ được giữ lại và ẩn khỏi widget. Vuốt để khôi phục hoặc xóa."))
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
                    ReferenceUi.lineSection(body,tr("Sự kiện trong lịch"),topDp=20f,trailing=text(if(all) tr("Bỏ chọn tất cả") else tr("Chọn tất cả"),14f,accent).apply {
                        tag="import_all";gravity=Gravity.CENTER;minHeight=dp(44);setPadding(dp(8),0,dp(8),0);isFocusable=true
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
        val (cols,rows)=WidgetEngine.cells(size.width,size.height)
        val title=when {
            tasks -> preset.label
            config.theme==WidgetTheme.LEGACY -> "Legacy ${cols}×${rows}"
            config.theme.scenic -> "${WidgetScenes.layoutOf(size.width,size.height).label} ${cols}×${rows}"
            else -> "${config.theme.label} ${cols}×${rows}"
        }
        val detail=when {
            tasks -> WidgetEngine.sizeLabel(size)
            config.theme==WidgetTheme.LEGACY -> tr("Giữ nguyên như cũ")
            config.ids.isEmpty() -> tr("Tự lấy ngày gần nhất")
            config.ids.size==1 -> events.firstOrNull()?.title ?: tr("Chưa có sự kiện")
            else -> tr("%s sự kiện",config.ids.size)
        }
        val row=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            minimumHeight=dp(68)
            setPadding(0,dp(8),0,dp(8))
            tag="widget_item_$id";contentDescription="$title, $detail"
            isClickable=true;isFocusable=true
            setOnClickListener {
                ReferenceUi.press(it)
                startActivity(Intent(this@MainActivity,WidgetConfigureActivity::class.java)
                    .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID,id))
            }
        }
        val thumbRadius=ReferenceUi.dp(this,ReferenceUi.R_TILE).toFloat()
        val thumbSizePx=dp(52).coerceAtLeast(1)
        val thumbHost=FrameLayout(this).apply {
            clipToOutline=true
            outlineProvider=object:android.view.ViewOutlineProvider() {
                override fun getOutline(v:View,o:android.graphics.Outline) { o.setRoundRect(0,0,v.width,v.height,thumbRadius) }
            }
        }
        val appDay=ReferenceUi.theme==AppTheme.LIGHT
        val thumb=ImageView(this).apply {
            scaleType=ImageView.ScaleType.CENTER_CROP;tag="widget_thumb_$id"
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            post {
                if(!isDestroyed && !isFinishing) {
                    ArtworkQueue.preview(this) {
                        widgetRowThumb(tasks,events,config,appDay,thumbSizePx)
                    }
                }
            }
        }
        thumbHost.addView(thumb,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
        row.addView(thumbHost,LinearLayout.LayoutParams(thumbSizePx,thumbSizePx).apply { marginEnd=dp(12) })
        val labels=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        labels.addView(text(title,16f).apply { typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL);maxLines=1;ellipsize=TextUtils.TruncateAt.END })
        labels.space(4)
        labels.addView(text(detail,14f,ReferenceUi.LINE_MUTED).apply { maxLines=1;ellipsize=TextUtils.TruncateAt.END })
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
        row.addView(ChevronView(this,ReferenceUi.LINE_CHEVRON),LinearLayout.LayoutParams(dp(10),dp(14)).apply { marginStart=dp(8) })
        return row
    }
    /** c2-9: 52×52 dp square thumbnail for "Đang dùng" — pure scene artwork (no clipped text) for scenic widgets, colored number tile for Legacy/classic. */
    private fun widgetRowThumb(tasks:Boolean,events:List<Event>,config:WidgetConfig,appDay:Boolean,sizePx:Int):android.graphics.Bitmap {
        val s=sizePx.coerceAtLeast(1)
        if(!tasks && config.theme.scenic) {
            val widgetDay=WidgetRenderer.resolvedTheme(config.theme,this)==WidgetTheme.DAY
            val hero=events.firstOrNull()
            val bmp=if(hero!=null) SceneArt.loadThumb(this,hero,widgetDay,s)
                else SceneArt.loadSceneThumb(this,StampArt.Scene.DAY,widgetDay,s)
            if(bmp!=null) return bmp
        }
        val out=android.graphics.Bitmap.createBitmap(s,s,android.graphics.Bitmap.Config.ARGB_8888)
        val c=android.graphics.Canvas(out)
        val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.DITHER_FLAG)
        val hero=events.firstOrNull()
        val label:String
        val ink:Int
        if(tasks) {
            val bg=if(appDay) 0xFFE6E0D6.toInt() else 0xFF1F2744.toInt()
            p.color=bg;c.drawRect(0f,0f,s.toFloat(),s.toFloat(),p)
            val openCount=StudyPlan.all(events).size
            label=if(openCount>0) openCount.toString() else "✓"
            ink=if(appDay) 0xFF1B1A22.toInt() else 0xFFF2F0EC.toInt()
        } else {
            val (start,end)=if(hero!=null) WidgetRenderer.colors(hero) else (0xFF4F9D7E.toInt() to 0xFF4F9D7E.toInt())
            if(start==end) { p.color=start } else {
                p.shader=android.graphics.LinearGradient(0f,0f,s.toFloat(),s.toFloat(),start,end,android.graphics.Shader.TileMode.CLAMP)
            }
            c.drawRect(0f,0f,s.toFloat(),s.toFloat(),p)
            p.shader=null
            label=hero?.let { DawnArt.stampCounter(it).main } ?: "0"
            ink=if(Color.luminance(DawnArt.blend(start,end,0.5f))>0.36f) 0xFF1B1A22.toInt() else Color.WHITE
        }
        p.color=ink;p.typeface=DawnArt.semiboldTypeface;p.textAlign=android.graphics.Paint.Align.CENTER
        var textSz=s*0.42f
        p.textSize=textSz
        val maxW=s*0.78f
        while(textSz>s*0.20f && p.measureText(label)>maxW) { textSz-=1f;p.textSize=textSz }
        val fm=p.fontMetrics
        c.drawText(label,s/2f,s/2f-(fm.ascent+fm.descent)/2f,p)
        return out
    }
    private fun pinWidget() {
        if(android.appwidget.AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported) WidgetPicker.show(this,tr("Chọn widget")) else help()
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
            fun section(title:String) { ReferenceUi.lineSection(body,title,topDp=if(body.childCount==0) 4f else 20f);group=ReferenceUi.lineGroup(body) }
            fun row(key:String,title:String,detail:String,icon:Int,on:Boolean?=null,action:()->Unit) =
                ReferenceUi.lineRow(group,title,if(on==null) "" else tr(if(on) "Đang bật" else "Đang tắt"),icon,onClick=action).apply { subtitle=detail;tag="explore_$key" }
            fun form(row:String) { launchingChild=true;startActivity(Intent(this,EventEditorActivity::class.java).putExtra("show_row",row)) }
            fun page(index:Int) { close();showTab(index,true) }
            fun setting(key:String) { page(TabBar.SETTINGS);window.decorView.postDelayed({ if(!isDestroyed && settingsFolds?.open!=key) settingsFolds?.show(key,true) },320L) }
            section(tr("Thêm trong vài giây"))
            row("sentence",tr("Gõ nhanh một câu"),tr("“họp mai 9h” là xong một sự kiện"),R.drawable.ic_line_text) { quickAdd() }
            row("notes",tr("Từ ghi chú"),tr("Dán danh sách từ Keep, Docs"),R.drawable.ic_line_notes) { NoteImport.paste(this) { eventsChanged("Nhập từ ghi chú") } }
            if(Build.VERSION.SDK_INT>=33) row("tile",tr("Ô thêm nhanh"),tr("Thêm ngày từ thanh trạng thái"),R.drawable.ic_line_plus) { askTile() }
            row("holidays",tr("Lễ, Tết, ngày giỗ"),tr("Chọn sẵn, tự tính theo âm lịch"),R.drawable.ic_line_moon) { form("editor_quick_holidays") }
            section(tr("Đếm theo cách của bạn"))
            row("month",tr("Theo tháng"),tr("Cả tháng trong một bảng, có ngày âm"),R.drawable.ic_line_cal) { showMonth() }
            row("workdays",tr("Chỉ tính ngày làm việc"),tr("Bỏ thứ Bảy, Chủ nhật và ngày lễ"),R.drawable.ic_line_cal) { form("editor_toggle_workdays") }
            row("milestones",tr("Mốc tròn"),tr("Báo khi đủ 100 ngày, 1 năm"),R.drawable.ic_line_flag) { form("editor_toggle_milestones") }
            row("leave",tr("Ngày phép"),tr("Còn mấy ngày, nhắc trước hạn"),R.drawable.ic_line_sun) { showLeaveSheet {} }
            row("archive",tr("Đã lưu trữ"),tr("Sự kiện cất đi, ẩn khỏi widget"),R.drawable.ic_line_archive) { showArchive() }
            section(tr("Việc cần làm"))
            row("tasks",tr("Việc riêng, có giờ"),tr("“gọi khách 19:00”, tới giờ là nhắc"),R.drawable.ic_line_check) { page(TabBar.TASKS) }
            row("tasks_repeat",tr("Việc lặp lại"),tr("“uống thuốc mỗi ngày 8h”"),R.drawable.ic_line_repeat) { page(TabBar.TASKS);window.decorView.postDelayed({ if(!isDestroyed) addTask() },320L) }
            row("tasks_widget",tr("Widget Việc cần làm"),tr("Tích xong ngay trên màn hình chính"),R.drawable.ic_line_widgets) { pinTasks() }
            row("study",tr("Kế hoạch ôn"),tr("Chia bài theo ngày, báo khi chậm"),R.drawable.ic_line_doc) { form("editor_row_study") }
            section(tr("Khi ngày tới gần"))
            row("scenes",tr("Cảnh trên widget đổi dần"),tr("Nhật thực khép lại, mây tan"),R.drawable.ic_line_layers) { page(TabBar.WIDGETS) }
            row("widgets_guide",tr("Cách thêm widget"),tr("Hướng dẫn ghim và kéo cỡ widget"),R.drawable.ic_line_help) { help() }
            row("widgets_refresh",tr("Làm mới tất cả"),tr("Vẽ lại mọi widget ngoài màn hình chính"),R.drawable.ic_line_repeat) {
                WidgetEngine.refreshSoon(this,"Làm mới thủ công",0);Toast.makeText(this,tr("Đã làm mới widget"),Toast.LENGTH_SHORT).show()
            }
            row("weather",tr("Thời tiết"),tr("Trời của đúng ngày đó"),R.drawable.ic_line_cloud,Weather.config.on) { setting("settings_weather") }
            row("morning",tr("Tóm tắt buổi sáng"),tr("Gộp thành một thông báo"),R.drawable.ic_line_bell,store.morningSummary()) { setting("settings_reminders") }
            row("moment",tr("Khoảnh khắc ngày đến"),tr("Xem thử màn dán tem, đóng dấu"),R.drawable.ic_line_star) { moment?.dismiss();moment=ArrivalMoment.show(this,next) }
            row("lookback",tr("Nhìn lại"),tr("Ngày nào đã tới cũng thành một con tem"),R.drawable.ic_line_layout) { showLookBack() }
            section(tr("Mang đi nơi khác"))
            row("stamp",tr("Ảnh tem và ảnh động"),tr("PNG, GIF để đăng Story hoặc gửi bạn"),R.drawable.ic_line_image) { EventShare.showStamp(this,next) }
            row("sync",tr("Đồng bộ lịch"),tr("Hai chiều với app Lịch của máy"),R.drawable.ic_line_repeat,store.syncEnabled()) { setting("settings_calendar_sync") }
        }
    }
    @TargetApi(33)
    private fun askTile() {
        getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
            ComponentName(this,AddEventTileService::class.java),getString(R.string.tile_add_day),
            android.graphics.drawable.Icon.createWithResource(this,R.drawable.ic_line_plus),mainExecutor
        ) { result ->
            if(result==android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED || result==android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)
                Toast.makeText(this,tr("Đã có ô Thêm ngày trong Cài đặt nhanh"),Toast.LENGTH_SHORT).show()
        }
    }
    private fun help() {
        themedSheet("widget_guide",tr("Cách thêm widget")) { body,_,_ -> WidgetGuide.fill(this,body) { pinWidget() } }
    }
    /** Q-254 / c2-9: live preview from the real widget renderer, primary Add button, active widgets flat list, and New widget background. */
    private fun widgetsPage()=ReferenceUi.page(this,"Widget",tabHero()) { body ->
            val isLight=ReferenceUi.theme==AppTheme.LIGHT
            val previewRadius=ReferenceUi.dp(this,ReferenceUi.R_CARD).toFloat()
            val sample=android.widget.ImageView(this).apply {
                tag="widget_style_sample";scaleType=android.widget.ImageView.ScaleType.FIT_XY
                contentDescription=tr("Xem trước")
                clipToOutline=true
                outlineProvider=object:android.view.ViewOutlineProvider() {
                    override fun getOutline(v:View,o:android.graphics.Outline) { o.setRoundRect(0,0,v.width,v.height,previewRadius) }
                }
            }
            val stage=FrameLayout(this).apply {
                clipToOutline=false;clipChildren=false
                addView(sample,FrameLayout.LayoutParams(-1,-1))
                // Subtle hairline border matching c2-9.
                foreground=GradientDrawable().apply {
                    setColor(Color.TRANSPARENT);cornerRadius=previewRadius
                    setStroke(dp(1),if(isLight) 0x1A000000 else 0x26FFFFFF)
                }
            }
            body.addView(stage,LinearLayout.LayoutParams(-1,dp(178)).apply { topMargin=dp(4) })
            val shown=store.events().filter { Countdown.visible(it) }.let { Countdown.sorted(it).take(6) }.ifEmpty { listOf(Event(0,tr("Sự kiện mới"),LocalDate.now().plusDays(14))) }
            fun refresh() {
                val config=store.defaultWidgetConfig()
                val translucent=config.seeThrough() || (config.theme.poster && config.liquid>0)
                stage.background=if(translucent) ReferenceUi.wallpaper(this,ReferenceUi.R_CARD) else null
                sample.post {
                    val w=sample.width;val h=sample.height;val d=resources.displayMetrics.density
                    if(w>0 && h>0) ArtworkQueue.preview(sample,soft=true) {
                        WidgetRenderer.render(shown,w/d,h/d,config,this)
                    }
                }
            }
            val pinBtn=ReferenceUi.button(this,tr("Thêm vào màn hình chính"),main=true) { pinWidget() }.apply { tag="widgets_pin_button" }
            body.addView(pinBtn,LinearLayout.LayoutParams(-1,dp(50)).apply { topMargin=dp(16) })

            val widgets=WidgetEngine.active(this)
            if(widgets.isNotEmpty()) {
                body.addView(text(tr("Đang dùng"),ReferenceUi.TEXT_BODY,ReferenceUi.LINE_MUTED).apply {
                    tag="widgets_active_label";setPadding(0,dp(20),0,dp(8))
                },LinearLayout.LayoutParams(-1,-2))
                val yours=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;tag="widgets_active_list" }
                body.addView(yours,LinearLayout.LayoutParams(-1,-2))
                val visibleEvents=store.events().filter { Countdown.visible(it) }
                fun add(from:Int,to:Int) = (from until minOf(to,widgets.size)).forEach { index ->
                    yours.addView(widgetRow(widgets[index].first,widgets[index].second,visibleEvents),LinearLayout.LayoutParams(-1,-2))
                }
                val first=if(pageScroll[TabBar.WIDGETS]>0) widgets.size else 4
                add(0,first);if(widgets.size>first) yours.postDelayed({ if(!isDestroyed) add(first,widgets.size) },320L)
            }

            fun themeValue(t:WidgetTheme)=if(t==WidgetTheme.AUTO) tr("Theo cảnh của ngày") else t.label
            lateinit var bgRow:LineRow
            bgRow=LineRow(this,tr("Widget mới"),themeValue(settingsWidgetTheme),icon=0,chevron=true).apply {
                tag="settings_widget_bg"
                titleView.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                setPadding(0,dp(4),0,dp(4))
                setOnClickListener {
                    ReferenceUi.press(this)
                    ReferenceUi.choiceMenu(this@MainActivity,bgRow,pickableWidgetThemes(settingsWidgetTheme).map { target ->
                        ReferenceUi.ChoiceMenuItem(title=target.label,selected=settingsWidgetTheme==target,tag="widget_bg_${target.name}",
                            preview=ReferenceUi.widgetThemePreview(this@MainActivity,target,settingsSample,ReferenceUi.glassLevel)) {
                            store.setDefaultWidgetTheme(target);settingsWidgetTheme=target
                            bgRow.value=themeValue(target);refresh()
                        }
                    })
                }
            }
            body.addView(bgRow,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(16) })
            // Q-261: gone with the slimmer settings, missed at once. The app picks the unit until someone does.
            fun unitName(unit:CountUnit?)=unit?.label?.replaceFirstChar { it.titlecase(Lang.locale) } ?: tr("Tự động")
            lateinit var unitRow:LineRow
            unitRow=LineRow(this,tr("Ngày còn xa hiện theo"),unitName(store.longUnit()),icon=0,chevron=true).apply {
                tag="settings_far_units"
                titleView.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                setPadding(0,dp(4),0,dp(4))
                setOnClickListener {
                    ReferenceUi.press(this)
                    ReferenceUi.choiceMenu(this@MainActivity,unitRow,listOf(null,CountUnit.DAYS,CountUnit.WEEKS,CountUnit.MONTHS,CountUnit.YEARS).map { unit ->
                        ReferenceUi.ChoiceMenuItem(title=unitName(unit),selected=store.longUnit()==unit,tag="far_unit_${unit?.name ?: "AUTO"}") {
                            store.setLongUnit(unit);unitRow.value=unitName(unit);refresh();WidgetEngine.refreshSoon(this@MainActivity,"Đổi đơn vị")
                        }
                    })
                }
            }
            body.addView(unitRow,LinearLayout.LayoutParams(-1,-2))
            refresh()
    }
    /** Q-254 / c2-8: the settings stand straight on the page — light switcher, one glass switch, then the doors,
     * grouped by empty space (12 dp, 20 dp) instead of boxes. Q-185: each door still opens in place. */
    private fun settingsPage()=ReferenceUi.page(this,tr("Cài đặt"),tabHero()) { body ->
            body.setPadding(dp(4),body.paddingTop,dp(4),body.paddingBottom)
            val folds=Folds { settingsDoor=it };settingsFolds=folds
            fun row(title:String,icon:Int,value:String="")=LineRow(this,title,value,icon).apply {
                iconView.setColorFilter(ReferenceUi.TEXT);titleView.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            }
            fun door(title:String,icon:Int,tag:String,value:String="",top:Float=0f,fill:(LinearLayout)->Unit):LineRow {
                val r=row(title,icon,value).apply { this.tag=tag }
                body.addView(r,LinearLayout.LayoutParams(-1,-2).apply { if(top>0f) topMargin=dp(top.toInt()) })
                folds.add(tag,r,fill=fill);return r
            }
            Updates.waiting(this)?.let { version ->
                body.addView(row(tr("Có bản %s",version),R.drawable.ic_line_down).apply {
                    tag="settings_new_version";subtitle=tr("Mở trang tải. Cài đè, dữ liệu giữ nguyên")
                    setOnClickListener { ReferenceUi.press(this);runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(Updates.PAGE))) } }
                },LinearLayout.LayoutParams(-1,-2))
            }
            // 2. The light: three pills. The rain background is no longer a choice (CAT-GIAM #4); a saved one still reads.
            body.addView(text(tr("Ánh sáng"),ReferenceUi.TEXT_BODY,ReferenceUi.LINE_MUTED).apply {
                tag="settings_light_label";setPadding(dp(16),0,dp(16),dp(8))
            },LinearLayout.LayoutParams(-1,-2))
            val lights=listOf(AppTheme.SYSTEM,AppTheme.DAWN,AppTheme.LIGHT)
            val shown=when(val current=store.appTheme()) {
                AppTheme.RAIN,AppTheme.OLED,AppTheme.GRAY,AppTheme.GLASS -> AppTheme.DAWN
                else -> current
            }
            ReferenceUi.segments(body,listOf(tr("Tự động"),AppTheme.DAWN.label,AppTheme.LIGHT.label),lights.indexOf(shown).coerceAtLeast(0),
                side=16f,bottom=12f,radius=ReferenceUi.ROUND,boxRadius=ReferenceUi.ROUND,tags=lights.map { "app_bg_${it.name}" }) { i ->
                val option=lights[i]
                if(store.appTheme()!=option) {
                    if(Weather.config.theme) Weather.save(this,Weather.config.copy(theme=false)) // picking a background keeps it
                    store.setAppTheme(option)
                    WidgetEngine.refreshSoon(this,"Đổi nền app",wait=600L)
                    scheduleThemeRecreate()
                }
            }
            // 3. One switch for the glass of the app and of every widget (CAT-GIAM #38, 40-42; merges #32, 39).
            ReferenceUi.lineToggle(body,tr("Kính lỏng"),if(LiquidGlass.supported) store.liquidGlass()>0 else store.widgetGlass()>0,divider=false) { on ->
                setAppGlass(on)
            }.apply { tag="settings_liquid" }
            // 4. First group: what changes often.
            lateinit var remindersRow:LineRow
            remindersRow=door(tr("Nhắc nhở"),R.drawable.ic_line_bell,"settings_reminders",morningValue(),top=12f) { inside ->
                remindersRow.value=morningValue();reminderOptions(inside) { remindersRow.value=morningValue() }
            }
            lateinit var syncRow:LineRow
            syncRow=door(tr("Đồng bộ lịch"),R.drawable.ic_line_repeat,"settings_calendar_sync",if(store.syncEnabled()) tr("Đang bật") else tr("Tắt")) { inside ->
                syncRow.value=if(store.syncEnabled()) tr("Đang bật") else tr("Tắt");syncOptions(inside) { syncRow.value=if(store.syncEnabled()) tr("Đang bật") else tr("Tắt") }
            }
            lateinit var weatherRow:LineRow
            weatherRow=door(tr("Thời tiết"),R.drawable.ic_line_cloud,"settings_weather",weatherValue()) { inside ->
                weatherRow.value=weatherValue();weatherOptions(inside)
            }
            // 5. Second group: things set once and forgotten.
            lateinit var dataRow:LineRow
            dataRow=door(tr("Dữ liệu"),R.drawable.ic_line_down,"settings_import_backup",if(CloudBackup.on(this)) tr("Tự sao lưu") else "",top=20f) { inside ->
                dataRow.value=if(CloudBackup.on(this)) tr("Tự sao lưu") else "";backupOptions(inside) { dataRow.value=if(CloudBackup.on(this)) tr("Tự sao lưu") else "" }
            }
            // Language names stay in their own language, so either can be found; the menu opens from the row itself.
            val languages=listOf("auto","vi","en");val languageNames=listOf(tr("Theo hệ thống"),"Tiếng Việt","English")
            val language=languages.indexOf(store.language()).coerceAtLeast(0)
            lateinit var langRow:LineRow
            langRow=row(tr("Ngôn ngữ"),R.drawable.ic_line_globe,languageNames[language]).apply {
                tag="settings_language"
                setOnClickListener { ReferenceUi.press(this);choiceLanguage(langRow,languages,languageNames,language) }
            }
            body.addView(langRow,LinearLayout.LayoutParams(-1,-2))
            // 6. Third group: the way out, and the way in.
            body.addView(row(tr("Khám phá"),R.drawable.ic_line_star).apply {
                tag="settings_explore";setOnClickListener { ReferenceUi.press(this);explore() }
            },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(20) })
            val versionName=packageManager.getPackageInfo(packageName,0).versionName.orEmpty()
            door(tr("Giới thiệu"),R.drawable.ic_line_help,"settings_about",versionName) { inside -> aboutOptions(inside) }
            if(store.syncMissingNotice()) {
                store.setSyncMissingNotice(false)
                window.decorView.post {
                    if(!isDestroyed && !isFinishing) {
                        ReferenceUi.showMessage(this,tr("Đồng bộ lịch"),tr("Lịch đã chọn không còn trên máy nên đồng bộ đã tự tắt. Hãy chọn lịch khác nếu muốn tiếp tục."))
                    }
                }
            }
            if(settingsDoor.isNotEmpty()) folds.show(settingsDoor,false)
            if(!DeviceTier.low) folds.warm(body)
    }
    /** The day whose scene stands behind the three tabs: the home's first, pinned first, and not yet passed. */
    private fun tabHero():Event?=Countdown.sorted(store.events().filterNot { it.archived || Countdown.occurrence(it).past })
        .let { list -> list.firstOrNull(::isPinned) ?: list.firstOrNull() }
    /** One switch for the glass: the app and every widget on the home screen move together at the same step. */
    private fun setAppGlass(on:Boolean) {
        val step=if(store.liquidGlassStep()>0) store.liquidGlassStep() else 75
        if(on) {
            if(LiquidGlass.supported) { store.setLiquidGlassStep(step);store.setLiquidGlass(true);LiquidGlass.update(store.liquidGlass()) }
            store.chooseWidgetGlass(true,step)
        } else {
            store.setLiquidGlass(false);LiquidGlass.update(0)
            store.chooseWidgetGlass(false)
        }
        store.setWidgetGlass(WidgetEngine.active(this).map { it.second })
        WidgetEngine.refreshSoon(this,"Đổi kính")
    }
    private fun morningValue()=if(store.morningSummary()) tr("Sáng %s",store.morningTime()) else tr("Tắt")
    private fun weatherValue()=if(!Weather.config.on) tr("Tắt") else if(Weather.config.device) tr("Vị trí máy") else tr(Weather.config.city)
    private fun choiceLanguage(anchor:View,languages:List<String>,names:List<String>,current:Int) {
        ReferenceUi.choiceMenu(this,anchor,languages.indices.map { index ->
            ReferenceUi.ChoiceMenuItem(title=names[index],selected=index==current,tag="lang_${languages[index]}") {
                store.setLanguage(languages[index]);Lang.load(this)
                WidgetEngine.refreshSoon(this,"Đổi ngôn ngữ");ReminderScheduler.reschedule(this);ReferenceUi.recreate(this)
            }
        })
    }
    /** The about fold: the icon, the weekly question to GitHub, and the licenses (Q-48, Q-50). */
    private fun aboutOptions(body:LinearLayout) {
        val group=ReferenceUi.lineGroup(body)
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
        if(Updates.ours(this)) ReferenceUi.lineToggle(group,tr("Báo khi có bản mới"),Updates.on(this),R.drawable.ic_line_down,tr("Hỏi GitHub mỗi tuần một lần")) {
            Updates.set(this,it);if(it) Updates.refresh(this) { if(!isDestroyed && !isFinishing) showHome() }
        }.tag="settings_updates"
        ReferenceUi.lineRow(group,tr("Bản quyền và giấy phép"),"",R.drawable.ic_line_doc) {
            ReferenceUi.showMessage(this,tr("Bản quyền và giấy phép"),LICENSE_NOTE)
        }.tag="settings_footer_license"
    }
    /** The open door of the settings page, and how far each page was scrolled: both stay when the pages are made again. */
    private var settingsDoor=""
    private val pageScroll=IntArray(4)
    private fun noteScroll() { for(i in listOf(TabBar.WIDGETS,TabBar.SETTINGS)) window.decorView.findViewWithTag<View>("tab_page_$i")?.let { pageScroll[i]=it.findViewWithTag<View>("sheet_scroll").scrollY } }
    private var settingsFolds:Folds?=null

    private var weatherLocated:(()->Unit)?=null
    private fun weatherOptions(body:LinearLayout) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        lateinit var fill:()->Unit
        fun apply(next:Weather.Config,reload:Boolean=false) {
            Weather.save(this,next)
            WidgetEngine.refreshSoon(this,"Thời tiết")
            ReminderScheduler.reschedule(this)
            if(!reload && followWeather()) return
            settingsFolds?.again()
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
            // CAT-GIAM #14-17: on means the chip on widgets and the weather inside the morning summary; no switches of their own.
            apply(Weather.config.copy(on=on,widgets=true,morning=store.morningSummary()),on)
            if(!on) fill()
            else askNotifications()
        }.tag="weather_on"
        body.addView(box,LinearLayout.LayoutParams(-1,-2))
        fill={
            box.removeAllViews()
            val c=Weather.config
            if(c.on) {
                val where=ReferenceUi.lineGroup(box)
                lateinit var source:LineRow
                // CAT-GIAM #12-13: the place and the city are one row; the phone's place stands first.
                source=ReferenceUi.lineSelectorRow(where,tr("Vị trí"),if(c.device) tr("Vị trí máy") else tr(c.city),R.drawable.ic_line_pin) {
                    ReferenceUi.choiceMenu(this,source,listOf(
                        ReferenceUi.ChoiceMenuItem(tr("Vị trí máy"),c.device,"weather_device") {
                            if(Weather.allowed(this)) useDevice() else askPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION),83)
                        })+Weather.CITIES.map { target ->
                        ReferenceUi.ChoiceMenuItem(tr(target.name),!c.device && target.name==c.city,"weather_city_${target.name}") {
                            if(target.name!=c.city || c.device) apply(Weather.config.copy(device=false,city=target.name,lat=target.lat,lon=target.lon),true)
                        }
                    })
                }.apply { tag="weather_source" }
                val now=Weather.line()?.second
                val at=Weather.forecast?.let { java.time.Instant.ofEpochMilli(it.fetched).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm dd/MM",Lang.locale)) }
                ReferenceUi.lineSection(box,tr("Nguồn dữ liệu"),tr("Cập nhật 2 lần mỗi ngày, mỗi lần khoảng 3 KB và lưu sẵn 10 ngày để dùng khi mất mạng. App chỉ gửi vị trí làm tròn khoảng 11 km."))
                ReferenceUi.lineNote(box,listOfNotNull(now?.let { "$it ("+tr("cập nhật %s",at)+")." },
                    tr("Nguồn: Open-Meteo.com (CC BY 4.0).")).joinToString(" ")).tag="weather_note"
            }
        }
        fill()
    }
    private fun askNotifications() {
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            askPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),84)
    }
    private fun reminderOptions(body:LinearLayout,onChanged:()->Unit={}) {
        val group=ReferenceUi.lineGroup(body)
        lateinit var morning:LineRow
        morning=ReferenceUi.lineSelectorRow(group,tr("Tóm tắt buổi sáng"),morningValue(),R.drawable.ic_line_sun) {
            fun set(on:Boolean) {
                store.setMorningSummary(on)
                // With the weather on the morning card carries it too (CAT-GIAM #16-17: no switch of its own).
                if(Weather.config.on) Weather.save(this@MainActivity,Weather.config.copy(morning=on))
                morning.value=morningValue();onChanged();ReminderScheduler.reschedule(this)
            }
            fun pickTime()=ReferenceUi.time(this,tr("Tóm tắt buổi sáng"),store.morningTime()) { store.setMorningTime(it);set(true) }
            ReferenceUi.choiceMenu(this,morning,listOf(ReferenceUi.ChoiceMenuItem(tr("Tắt"),!store.morningSummary(),"morning_off") { set(false) },
                ReferenceUi.ChoiceMenuItem(tr("Lúc %s",store.morningTime()),store.morningSummary(),"morning_on") { set(true) },
                ReferenceUi.ChoiceMenuItem(tr("Giờ khác…"),false,"morning_other") { pickTime() }))
        }.apply { tag="morning_summary";subtitle=tr("Gộp mọi mốc trong ngày thành một thông báo") }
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
        // CAT-GIAM #21: what the old defaults sheet kept, now one row: empty means no reminder, picked means a reminder.
        lateinit var defaultsRow:LineRow
        defaultsRow=ReferenceUi.lineRow(group,tr("Nhắc trước mặc định"),Sheets.remindersName(store.defaults()),R.drawable.ic_line_clock) {
            val now=store.defaults()
            Sheets.reminders(this,null,now.reminders,now.remindAt) { chosen,at ->
                store.setDefaults(store.defaults().copy(notify=chosen.isNotEmpty(),reminders=chosen,remindAt=at))
                defaultsRow.value=Sheets.remindersName(store.defaults())
            }
        }.apply { tag="defaults_reminders" }
        ReferenceUi.lineRow(group,tr("Thông báo của máy"),"",R.drawable.ic_line_bell) {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
        }
    }
    private fun backupOptions(body:LinearLayout,onChanged:()->Unit={}) {
        val group=ReferenceUi.lineGroup(body)
        val last=CloudBackup.last(this)
        ReferenceUi.lineToggle(group,tr("Tự sao lưu"),CloudBackup.on(this),R.drawable.ic_line_cloud,
            if(last>0L) tr("Vào tài khoản Google của máy. Gần nhất: %s",java.text.SimpleDateFormat("HH:mm dd/MM",Lang.locale).format(java.util.Date(last))) else tr("Vào tài khoản Google của máy, cần có khoá màn hình")) {
            CloudBackup.set(this,it);onChanged()
        }.tag="cloud_backup"
        lateinit var bring:LineRow
        bring=ReferenceUi.lineRow(group,tr("Nhập…"),"",R.drawable.ic_line_down,chevron=false) {
            ReferenceUi.choiceMenu(this,bring,listOf(
                ReferenceUi.ChoiceMenuItem(tr("Lịch của máy"),tag="import_calendar") { requestCalendarImport() },
                ReferenceUi.ChoiceMenuItem(tr("Tệp .ics"),tag="import_ics") { pickIcsFile() },
                ReferenceUi.ChoiceMenuItem(tr("Bản sao lưu"),tag="import_backup") {
                    ReferenceUi.confirm(this,tr("Nhập bản sao lưu"),tr("Các sự kiện nhập được thêm thành bản mới; dữ liệu đang có được giữ lại."),tr("Chọn tệp"),false) {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="application/json";addCategory(Intent.CATEGORY_OPENABLE) },62)
                    }
                }))
        }.apply { tag="backup_import";subtitle=tr("Lịch máy, tệp .ics, bản sao lưu") }
        ReferenceUi.lineRow(group,tr("Xuất…"),"",R.drawable.ic_line_up,chevron=false) {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply { type="application/json";addCategory(Intent.CATEGORY_OPENABLE);putExtra(Intent.EXTRA_TITLE,"NgayDen-${LocalDate.now()}.json") },61)
        }.apply { tag="backup_export";subtitle=tr("Mọi sự kiện và ảnh") }
        // CAT-GIAM #29-30: the leave days and their cutoff live inside this sheet.
        ReferenceUi.lineRow(group,tr("Ngày phép"),"",R.drawable.ic_line_sun) { showLeaveSheet {} }.tag="settings_leave"
    }
    private val LICENSE_NOTE get()=tr("© 2026 dohoang2004. Bảo lưu mọi quyền. Bạn được tải và dùng app miễn phí. Không được sao chép, sửa đổi hay phát hành lại app hoặc mã nguồn khi chưa được phép.")+
        "\n\n"+tr("App dùng thư viện ZXing để tạo và đọc mã QR, © ZXing authors, và kotlinx-datetime, © JetBrains, theo Giấy phép Apache 2.0:")+"\nhttps://www.apache.org/licenses/LICENSE-2.0"+
        "\n\n"+tr("Chữ trên widget là phông Inter, © The Inter Project Authors, theo SIL Open Font License 1.1:")+"\nhttps://openfontlicense.org"+
        "\n\n"+tr("Một phần icon lấy từ Material Icons, © Google LLC, theo Giấy phép Apache 2.0.")+
        "\n\n"+tr("Tranh trên tem trong Nhìn lại vẽ bằng Google Gemini.")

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
                    setPadding(dp(4),dp(4),dp(4),dp(12))
                },LinearLayout.LayoutParams(-1,-2))

                val settingsGroup=ReferenceUi.lineGroup(body)
                ReferenceUi.lineToggle(settingsGroup,tr("Theo dõi ngày phép"),cfg.enabled,R.drawable.ic_line_flag) { enabled ->
                    store.setLeaveConfig(store.leaveConfig().copy(enabled=enabled))
                    onSummaryChanged()
                }.apply { tag="leave_toggle_enabled" }
                ReferenceUi.lineRow(settingsGroup,tr("Ngày phép mỗi năm"),tr("%s ngày",cfg.annualDays),R.drawable.ic_line_cal) {
                    ReferenceUi.input(this,tr("Ngày phép mỗi năm"),cfg.annualDays.toString(),"12") { raw ->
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
                val listGroup=ReferenceUi.lineGroup(body)
                ReferenceUi.lineRow(listGroup,tr("Thêm ngày nghỉ"),icon=R.drawable.ic_line_plus) {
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
                        setPadding(dp(16),dp(12),dp(12),dp(12));minimumHeight=dp(52)
                    }
                    val dateLabel=Countdown.shortDateWithYear(entry.date)+(if(entry.half) " · ${tr("nửa ngày")}" else "")
                    rowContent.addView(text(dateLabel,ReferenceUi.TEXT_ROW,ReferenceUi.TEXT),LinearLayout.LayoutParams(0,-2,1f))
                    val halfBtn=Button(this).apply {
                        tag="leave_half_${entry.date}";text="½";isAllCaps=false;textSize=14f
                        minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
                        setPadding(dp(12),dp(4),dp(12),dp(4))
                        setTextColor(if(entry.half) ReferenceUi.ON_ACCENT else ReferenceUi.MUTED)
                        typeface=Typeface.create("sans-serif",if(entry.half) Typeface.BOLD else Typeface.NORMAL)
                        background=GradientDrawable().apply {
                            cornerRadius=ReferenceUi.dp(this@MainActivity,ReferenceUi.ROUND).toFloat()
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
                    val actions=listOf(SwipeEventRow.Action(tr("Xóa"),"delete") {
                        val current=store.leaveConfig()
                        store.setLeaveConfig(current.copy(entries=current.entries.filterNot { it.date==entry.date }))
                        onSummaryChanged()
                        ReferenceUi.collapse(swipe) { render() }
                    })
                    swipe=SwipeEventRow(this,rowContent,actions,Color.TRANSPARENT,Color.TRANSPARENT,
                        onOpen={ current -> if(openLeaveRow!==current) openLeaveRow?.close();openLeaveRow=current },
                        onTap={})
                    listGroup.addView(swipe,LinearLayout.LayoutParams(-1,-2))
                }

                body.space(12)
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

    private fun syncOptions(body:LinearLayout,onChanged:()->Unit={}) {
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
        render=draw@{
            rendering=true
            onChanged()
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
                    val confirm=ReferenceUi.confirm(
                        this,
                        tr("Xoá các sự kiện Daybound đã thêm vào lịch?"),
                        "",
                        tr("Xoá"),
                        onCancel={ if(!answered && !isDestroyed && !isFinishing) render() }
                    ) {
                        answered=true
                        store.setSyncEnabled(false)
                        unregisterCalendarObserver()
                        render()
                        CalendarSync.deleteSyncedEvents(this) {
                            store.setSyncCalendarId(0L);store.setSyncCalendarName("")
                            if(!isDestroyed && !isFinishing) { render() }
                        }
                    }
                    confirm.window?.decorView?.apply {
                        findViewWithTag<Button>("sheet_cancel")?.apply {
                            tag="sync_off_keep";text=tr("Giữ lại")
                            setOnClickListener {
                                ReferenceUi.press(this)
                                answered=true
                                store.setSyncEnabled(false)
                                unregisterCalendarObserver()
                                confirm.dismiss()
                                render()
                            }
                        }
                        findViewWithTag<Button>("sheet_done")?.tag="sync_off_delete"
                    }
                }
            }.apply { tag="sync_toggle_enabled" }

            if(permissionDenied) ReferenceUi.lineNote(body,tr("Cần quyền đọc và ghi lịch để đồng bộ.")).apply { tag="sync_permission_note";setTextColor(ReferenceUi.RED) }
            // Off: one switch and what it does. The choices come with it.
            if(!enabled || !hasPerm) { if(!permissionDenied) ReferenceUi.lineNote(body,tr("Sự kiện hiện trong app Lịch của máy, sửa ở đâu cũng được."));rendering=false;return@draw }
            if(available==null && !loading) {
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
            val calendars=available.orEmpty();val selectedId=store.syncCalendarId()
            fun nameOf(cal:CalendarSync.WritableCalendar)=if(cal.isLocal) "${cal.name} · ${tr("chỉ trên máy này")}" else if(cal.name==cal.accountName) cal.name else cal.label
            fun syncNow(why:String)=CalendarSync.sync(this,why) { res -> if(!isDestroyed && !isFinishing) { render();if(res.changed) showHome() } }
            lateinit var calRow:LineRow
            calRow=ReferenceUi.lineSelectorRow(topGroup,tr("Lịch"),calendars.find { it.id==selectedId }?.name ?: store.syncCalendarName().ifBlank { tr("Chọn") },R.drawable.ic_line_cal) {
                ReferenceUi.choiceMenu(this,calRow,calendars.map { cal ->
                    ReferenceUi.ChoiceMenuItem(nameOf(cal),cal.id==selectedId,"sync_cal_${cal.id}") {
                        if(cal.id!=store.syncCalendarId()) store.clearCalMap()
                        store.setSyncCalendarId(cal.id);store.setSyncCalendarName(cal.name)
                        store.setSyncPullAll(CalendarSyncCore.defaultPullAllForCalendar(cal.name))
                        render();syncNow("Đổi lịch đồng bộ")
                    }
                }+ReferenceUi.ChoiceMenuItem(tr("Lịch mới, chỉ trên máy này"),tag="sync_create_local_cal") { createAndSelectLocalCalendar() })
            }.apply { tag="sync_calendar" }
            if(selectedId<=0L) ReferenceUi.lineNote(body,tr("Chọn một lịch để bắt đầu. Daybound chỉ ghi vào lịch bạn chọn.")).tag="sync_pick_note"
            else {
                val pullAll=store.syncPullAll()
                lateinit var pull:LineRow
                pull=ReferenceUi.lineSelectorRow(topGroup,tr("Lấy về"),tr(if(pullAll) "Mọi sự kiện" else "Có #daybound"),R.drawable.ic_line_down) {
                    ReferenceUi.choiceMenu(this,pull,listOf(ReferenceUi.ChoiceMenuItem(tr("Mọi sự kiện"),pullAll,"sync_pull_all") { store.setSyncPullAll(true);render() },
                        ReferenceUi.ChoiceMenuItem(tr("Có #daybound"),!pullAll,"sync_pull_tagged") { store.setSyncPullAll(false);render() }))
                }.apply { tag="sync_pull" }
                val failed=store.syncLastError().isNotBlank()
                val status=when {
                    failed -> tr("Lỗi: %s",store.syncLastError())
                    store.syncLastTime()>0L -> tr("Lần cuối: %s · %s",Instant.ofEpochMilli(store.syncLastTime()).atZone(ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm",java.util.Locale.ROOT)),tr("%s sự kiện",store.syncLastCount()))
                    else -> tr("Chưa đồng bộ lần nào")
                }
                ReferenceUi.lineRow(topGroup,tr("Đồng bộ ngay"),"",R.drawable.ic_line_repeat,chevron=false) { syncNow("Thủ công") }.apply { tag="sync_now_btn";subtitle=status;if(failed) subtitleView.setTextColor(ReferenceUi.RED) }
            }
            ReferenceUi.lineSection(body,tr("Cách hoạt động"),listOf("Màu, ảnh, kiểu đếm không lên lịch; ngày âm lịch chỉ ghi lần kế tiếp.","Có #daybound: chỉ lấy về sự kiện có chữ này trong tên hoặc mô tả.","Muốn tách riêng trên Google: tạo lịch tên Daybound trong Google Lịch, rồi chọn ở đây.","Lịch tạo trên máy chỉ lưu nội bộ, không tự đẩy lên Google.").joinToString("\n\n") { tr(it) })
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
                if(store.events().any { it.notify && !store.isArchived(it) }) askNotifications() // a new phone has never been asked (BUG-104)
            }
            63 -> offScreen({ IcsImport.readUri(this,file) },::error) { parsed -> IcsImport.showSelectionSheet(this,parsed,onImported={ showHome() }) }
        }
    }
    private fun error(e:Throwable) { ReferenceUi.showMessage(this,tr("Chưa thực hiện được"),e.localizedMessage ?: tr("Vui lòng thử lại.")) }
}
