package vn.ngayden.countdown

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

object EventCodec {
    private inline fun <reified T:Enum<T>> value(name:String,default:T):T=enumValues<T>().find { it.name==name } ?: default
    private fun JSONArray.longs()=(0 until length()).map { getLong(it) }
    private fun JSONArray.strings()=(0 until length()).map { getString(it) }
    fun encode(e:Event):JSONObject=JSONObject().apply {
        put("id",e.id);put("title",e.title);put("date",e.date.toString());put("palette",e.palette)
        put("notes",e.notes);put("time",e.time?.toString() ?: "");put("repeat",e.repeat.name);put("interval",e.interval)
        put("display",e.display.name);put("extraDates",JSONArray(e.extraDates.map { it.toString() }))
        e.colorStart?.let { put("colorStart",it) };e.colorEnd?.let { put("colorEnd",it) };e.colorMid?.let { put("colorMid",it) };put("textColor",e.textColor);e.patternColor?.let { put("patternColor",it) }
        put("icon",e.icon);put("pattern",e.pattern);put("photo",e.photo);put("todayMessage",e.todayMessage)
        put("after",e.after.name);put("archived",e.archived);put("weekdays",JSONArray(e.excludedWeekdays.toList()))
        put("excludedDates",JSONArray(e.excludedDates.map { it.toString() }));put("reminders",JSONArray(e.reminders));e.remindAt?.let { put("remindAt",it.toString()) };e.since?.let { put("since",it) };if(e.pinned) put("pinned",true)
        put("notify",e.notify);put("startDate",e.startDate.toString());put("zoneId",e.zoneId);put("photoAsBackground",e.photoAsBackground);put("units",JSONArray(e.units.map { it.name }));put("showDate",e.showDate);put("dateStyle",e.dateStyle.name);put("photoEnabled",e.photoEnabled);put("gradientStyle",e.gradientStyle.name);put("photoFrame",e.photoFrame.name);put("lunar",e.lunar);put("milestones",e.milestones);put("skipHolidays",e.skipHolidays);put("location",e.location);put("liveLastDay",e.liveLastDay);if(e.lasts>0) put("lasts",e.lasts)
        if(e.checklist.isNotEmpty()) put("checklist",encodeChecklist(e.checklist))
    }
    fun decode(j:JSONObject):Event=Event(
        id=j.optLong("id",0),title=Event.normalizeTitle(j.getString("title")),date=LocalDate.parse(j.getString("date")),palette=j.optInt("palette",0).coerceIn(0,WidgetRenderer.palettes.lastIndex),
        notes=j.optString("notes","").take(4000),time=j.optString("time","").takeIf { it.isNotBlank() }?.let { LocalTime.parse(it) },
        repeat=value(j.optString("repeat"),RepeatUnit.NONE),interval=j.optInt("interval",1).coerceIn(1,999),
        display=value(j.optString("display"),DisplayMode.AUTO), // the old "DAYS" default also lands here
        extraDates=j.optJSONArray("extraDates")?.strings()?.take(100)?.map { LocalDate.parse(it) }?.distinct() ?: emptyList(),
        colorStart=if(j.has("colorStart")) j.getInt("colorStart") else null,colorEnd=if(j.has("colorEnd")) j.getInt("colorEnd") else null,
        textColor=j.optInt("textColor",-1),icon=j.optString("icon","").take(120),pattern=j.optInt("pattern",0).coerceIn(0,WidgetRenderer.PATTERNS.lastIndex),patternColor=if(j.has("patternColor")) j.optInt("patternColor") or (0xFF shl 24) else null,photo=j.optString("photo","").take(100),
        todayMessage=j.optString("todayMessage","Hôm nay").take(40),after=value(j.optString("after"),AfterPolicy.COUNT_UP),archived=j.optBoolean("archived",false),
        excludedWeekdays=j.optJSONArray("weekdays")?.longs()?.map { it.toInt() }?.filter { it in 1..7 }?.toSet() ?: emptySet(),
        excludedDates=j.optJSONArray("excludedDates")?.strings()?.take(1000)?.map { LocalDate.parse(it) }?.toSet() ?: emptySet(),
        reminders=j.optJSONArray("reminders")?.longs()?.filter { it in 0..31_536_000 }?.distinct()?.sorted() ?: emptyList(),remindAt=j.optString("remindAt","").takeIf { it.isNotEmpty() }?.let { runCatching { java.time.LocalTime.parse(it) }.getOrNull() },since=j.optInt("since",0).takeIf { it in 1000..3000 },pinned=j.optBoolean("pinned",false),notify=j.optBoolean("notify",false),
        startDate=runCatching { LocalDate.parse(j.optString("startDate")) }.getOrDefault(LocalDate.now()),zoneId=j.optString("zoneId",""),photoAsBackground=j.optBoolean("photoAsBackground",true),
        units=j.optJSONArray("units")?.strings()?.mapNotNull { name -> CountUnit.entries.find { it.name==name } }?.toSet() ?: emptySet(),
        showDate=j.optBoolean("showDate",true),dateStyle=value(j.optString("dateStyle"),DateStyle.SHORT),photoEnabled=j.optBoolean("photoEnabled",true),
        gradientStyle=value(j.optString("gradientStyle"),GradientStyle.DIAGONAL),
        colorMid=if(j.has("colorMid") && !j.isNull("colorMid")) j.getInt("colorMid") else null,
        photoFrame=value(j.optString("photoFrame"),PhotoFrame.ROUNDED),
        lunar=j.optBoolean("lunar",false),
        milestones=j.optBoolean("milestones",false),
        skipHolidays=j.optBoolean("skipHolidays",false),
        location=j.optString("location","").trim().take(Event.MAX_LOCATION_LENGTH),
        checklist=decodeChecklist(j.optJSONArray("checklist")),
        liveLastDay=j.optBoolean("liveLastDay",false),
        lasts=j.optInt("lasts",0).coerceIn(0,vn.ngayden.core.CoreEvent.MAX_LASTS)
    )
    fun encodeChecklist(items:List<CheckItem>)=JSONArray(items.take(Event.MAX_CHECKLIST_ITEMS).map { JSONObject().put("t",it.text.take(Event.MAX_CHECKLIST_ITEM_LENGTH)).put("d",it.done).apply { if(it.note.isNotEmpty()) put("n",it.note);if(it.every!=RepeatUnit.NONE) put("e",it.every.name) } })
    fun decodeChecklist(arr:JSONArray?):List<CheckItem> {
        if(arr==null) return emptyList()
        val out=mutableListOf<CheckItem>()
        for(i in 0 until minOf(arr.length(),Event.MAX_CHECKLIST_ITEMS)) {
            val obj=arr.optJSONObject(i) ?: continue
            val text=obj.optString("t","").trim().take(Event.MAX_CHECKLIST_ITEM_LENGTH)
            if(text.isNotEmpty()) out.add(CheckItem(text,obj.optBoolean("d",false),obj.optString("n","").take(Event.MAX_TASK_NOTE_LENGTH),RepeatUnit.entries.find { it.name==obj.optString("e") } ?: RepeatUnit.NONE))
        }
        return out
    }
    private fun decodeSheen(j:JSONObject):GlassSheen = when(val raw=j.opt("glassSheen")) {
        is Boolean -> if(raw) GlassSheen.SOFT else GlassSheen.NONE
        is String -> GlassSheen.entries.find { it.name==raw } ?: when(raw.lowercase()) {
            "true" -> GlassSheen.SOFT
            "false" -> GlassSheen.NONE
            else -> GlassSheen.SOFT
        }
        else -> GlassSheen.SOFT
    }
    private fun decodeBorder(j:JSONObject):WidgetBorder = when(val raw=j.opt("border")) {
        is Boolean -> if(raw) WidgetBorder.THIN else WidgetBorder.NONE
        is String -> WidgetBorder.entries.find { it.name==raw } ?: when(raw.lowercase()) {
            "true" -> WidgetBorder.THIN
            "false" -> WidgetBorder.NONE
            else -> WidgetBorder.NONE
        }
        else -> WidgetBorder.NONE
    }
    private fun decodeProgress(j:JSONObject):ProgressStyle = when(val raw=j.opt("progressBar")) {
        is Boolean -> if(raw) ProgressStyle.BAR else ProgressStyle.NONE
        is String -> ProgressStyle.entries.find { it.name==raw } ?: when(raw.lowercase()) {
            "true" -> ProgressStyle.BAR
            "false" -> ProgressStyle.NONE
            else -> ProgressStyle.NONE
        }
        else -> ProgressStyle.NONE
    }
    fun widget(c:WidgetConfig)=JSONObject().put("ids",JSONArray(c.ids)).put("style",c.style.name)
        .put("theme",c.theme.name).put("chronological",c.chronological).put("tapToConfigure",c.tapToConfigure)
        .put("expandToList",c.expandToList).put("glass",c.glass)
        .put("glassStyle",c.glassStyle.name).put("glassSheen",c.glassSheen.name)
        .put("progressBar",c.progressBar.name).put("bgColor",c.bgColor)
        .put("bgOpacity",c.bgOpacity).put("border",c.border.name)
        .put("numberFont",c.numberFont.name).put("liquid",c.liquid)
    fun widget(j:JSONObject):WidgetConfig {
        val style=value(j.optString("style"),WidgetStyle.AUTO)
        return WidgetConfig(j.optJSONArray("ids")?.longs()?.distinct()?.take(50) ?: emptyList(),
            style,value(j.optString("theme"),WidgetTheme.EVENT),j.optBoolean("chronological",true),
            j.optBoolean("tapToConfigure",false),j.optBoolean("expandToList",style==WidgetStyle.SINGLE),
            j.optInt("glass",55).coerceIn(0,100),
            value(j.optString("glassStyle"),GlassStyle.EVEN),
            decodeSheen(j),
            decodeProgress(j),
            j.optInt("bgColor",0xFF1C1C1E.toInt()),
            j.optInt("bgOpacity",100).coerceIn(0,100),
            decodeBorder(j),
            value(j.optString("numberFont"),NumberFont.DEFAULT),j.optInt("liquid",0).coerceIn(0,100))
    }
}

class EventStore(context:Context) {
    private companion object {
        // Reuse the last decoded document across activities. Imports and restores change the raw value.
        @Volatile var lastEvents:Pair<String,List<Event>>?=null
        // Vietnamese, English. Both are known, as the language may change while the sample is still there.
        private val PLACEHOLDERS=listOf("Ngày đặc biệt","A special day")
    }
    private val prefs=context.applicationContext.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
    @Synchronized fun events():List<Event> {
        if(!prefs.contains("events")) {
            val e=Event(1,PLACEHOLDERS[if(Lang.english) 1 else 0],LocalDate.now().plusDays(14))
            if(Welcome.on) prefs.edit().putString("welcome","new").putBoolean("placeholder",true).putString("language",language()).commit()
            writeEvents(listOf(e));return listOf(e)
        }
        return runCatching {
            val raw=prefs.getString("events","[]") ?: "[]"
            lastEvents?.let { if(it.first==raw) return it.second.toList() }
            val json=JSONArray(raw)
            val decoded=(0 until json.length()).mapNotNull { runCatching { EventCodec.decode(json.getJSONObject(it)) }.getOrNull() }
            lastEvents=raw to decoded
            decoded.toList()
        }.getOrElse {
            if(!prefs.contains("unreadable_backup")) prefs.edit().putString("unreadable_backup",prefs.getString("events","")).apply()
            emptyList()
        }
    }
    /** Apply explicit expiry policies from update/resume, never from a read-only getter. */
    @Synchronized fun processExpired(clock:java.time.Clock=java.time.Clock.systemDefaultZone()) {
        val current=events()
        val retained=current.filterNot { it.after==AfterPolicy.DELETE && Countdown.occurrence(it,clock).past }
        if(retained.size!=current.size) writeEvents(retained)
    }
    // Q-137: like the home (Q-133), every widget moves once to the new Night/Day look; a theme picked after that sticks.
    private fun moveWidgetsToV7() {
        if(prefs.getBoolean("widget_v7_moved",false)) return
        val edit=prefs.edit().putString("widget_theme",WidgetTheme.AUTO.name).putBoolean("widget_v7_moved",true)
        prefs.all.keys.filter { Regex("widget_\\d+_config").matches(it) }.forEach { key ->
            runCatching { JSONObject(prefs.getString(key,null) ?: return@forEach).put("theme",WidgetTheme.AUTO.name) }.getOrNull()?.let { edit.putString(key,it.toString()) }
        }
        edit.apply()
    }
    fun defaultWidgetTheme():WidgetTheme { moveWidgetsToV7(); return WidgetTheme.entries.find { it.name==prefs.getString("widget_theme",WidgetTheme.AUTO.name) } ?: WidgetTheme.AUTO }
    fun setDefaultWidgetTheme(theme:WidgetTheme) { prefs.edit().putString("widget_theme",theme.name).putBoolean("widget_v7_moved",true).apply() }
    fun shareStyle():ShareStyle=ShareStyle.entries.find { it.name==prefs.getString("share_style",null) } ?: ShareStyle.CARD
    fun setShareStyle(style:ShareStyle) { prefs.edit().putString("share_style",style.name).apply() }
    fun shareGif():Boolean=prefs.getBoolean("share_gif",false)
    fun setShareGif(value:Boolean) { prefs.edit().putBoolean("share_gif",value).apply() }
    fun shareFormat():ShareFormat=ShareFormat.entries.find { it.name==prefs.getString("share_format",null) } ?: ShareFormat.SQUARE
    fun setShareFormat(format:ShareFormat) { prefs.edit().putString("share_format",format.name).apply() }
    /** Default share style: Dawn disc poster when Dawn theme or Dawn event palette is active unless user saved another style. */
    fun effectiveShareStyle(event:Event?=null):ShareStyle {
        val saved=prefs.getString("share_style",null)?.let { name -> ShareStyle.entries.find { it.name==name } }
        if(saved!=null) return saved
        return if(appTheme() in listOf(AppTheme.DAWN,AppTheme.RAIN) || (event!=null && WidgetRenderer.isDawnPalette(event))) ShareStyle.DAWN else ShareStyle.CARD
    }
    fun defaultWidgetConfig():WidgetConfig = runCatching {
        prefs.getString("widget_defaults",null)?.let { EventCodec.widget(JSONObject(it)) }
    }.getOrNull()?.copy(theme=defaultWidgetTheme(),glass=legacyGlassLevel(),liquid=widgetGlass()) ?: WidgetConfig(theme=defaultWidgetTheme(),glass=legacyGlassLevel(),liquid=widgetGlass())
    fun setDefaultWidgetConfig(config:WidgetConfig) { prefs.edit().putString("widget_defaults",EventCodec.widget(config).toString()).apply() }
    /** One-tap Dawn bundle: applies every Dawn display option for app, new event defaults, new widgets, and share style. */
    fun applyDawnSet() {
        setHomeStyle(HomeStyle.DAWN)
        setAppTheme(AppTheme.DAWN)
        if(accentIndex()!=ReferenceUi.DAWN_ACCENT_INDEX) {
            val edit=prefs.edit()
            if(hasAccent()) edit.putInt("accent_before_dawn",accentIndex()) else edit.remove("accent_before_dawn")
            edit.apply()
        }
        setAccentIndex(ReferenceUi.DAWN_ACCENT_INDEX)
        setDefaultWidgetTheme(WidgetTheme.DAWN)
        setShareStyle(ShareStyle.DAWN)
        setDefaultWidgetConfig(WidgetConfig(
            theme=WidgetTheme.DAWN,
            glass=glassLevel(),
            glassStyle=GlassStyle.GRAIN,
            glassSheen=GlassSheen.RIM,
            progressBar=ProgressStyle.CONSTELLATION,
            border=WidgetBorder.NONE,
            numberFont=NumberFont.STAMP
        ))
        setDefaults(defaults().copy(
            palette=WidgetRenderer.DAWN_PALETTE_INDEX,
            colorStart=null,colorEnd=null,colorMid=null,
            gradientStyle=GradientStyle.STAMP,
            photoFrame=PhotoFrame.ROUNDED
        ))
    }
    fun appTheme():AppTheme {
        val saved=prefs.getString("app_theme",null)
        // Q-140: the old rain switch became the "Mưa" theme; whoever had it on moves there once.
        val theme=if(prefs.getBoolean("rain_glass",false)) AppTheme.RAIN else AppTheme.fromSaved(saved)
        if(saved!=theme.name || prefs.contains("rain_glass"))
            prefs.edit().putString("app_theme",theme.name).remove("rain_glass").apply()
        return theme
    }
    fun liquidGlass()=if(prefs.getBoolean("liquid_glass_on",true)) liquidGlassStep() else 0
    fun setLiquidGlass(on:Boolean) { prefs.edit().putBoolean("liquid_glass_on",on).apply() }
    fun liquidGlassStep():Int {
        val saved=prefs.getInt("liquid_glass",LiquidGlass.DEFAULT_LEVEL)
        return LiquidGlass.STEPS.minBy { kotlin.math.abs(it.first-saved) }.first
    }
    fun setLiquidGlassStep(level:Int) { prefs.edit().putInt("liquid_glass",level).apply() }
    /** What is on screen: the weather may pick the theme (Q-126), the saved choice waits underneath. */
    fun shownTheme():AppTheme=Weather.theme() ?: appTheme()
    /** Q-104: several dates on one day share a silent summary in the morning. */
    /** The page with everything the app can do has been opened once; until then a dot points to it. */
    fun explored()=prefs.getBoolean("explored",false)
    fun setExplored() { prefs.edit().putBoolean("explored",true).apply() }
    fun morningSummary()=prefs.getBoolean("morning_summary",true)
    fun setMorningSummary(on:Boolean) { prefs.edit().putBoolean("morning_summary",on).apply() }
    fun morningTime():LocalTime=runCatching { LocalTime.parse(prefs.getString("morning_time",null)) }.getOrDefault(LocalTime.of(7,0))
    fun setMorningTime(time:LocalTime) { prefs.edit().putString("morning_time",time.toString()).apply() }
    fun setAppTheme(theme:AppTheme) { prefs.edit().putString("app_theme",theme.name).apply() }
    // Q-133: every user moves to the V7 home once (0.2.0); a style picked after that sticks.
    fun homeStyle():HomeStyle {
        if(!prefs.getBoolean("home_v7_moved",false)) prefs.edit().putString("home_style",HomeStyle.V7.name).putBoolean("home_v7_moved",true).apply()
        return HomeStyle.entries.find { it.name==prefs.getString("home_style",null) } ?: HomeStyle.V7
    }
    fun setHomeStyle(style:HomeStyle) { prefs.edit().putString("home_style",style.name).putBoolean("home_v7_moved",true).apply() }
    /** "vi" or "en"; Vietnamese until the user picks English. */
    /** Q-213: a new phone follows the system. One that had the app before the choice was saved keeps the Vietnamese it was showing. */
    fun language():String=prefs.getString("language",null) ?: if(Welcome.on && !prefs.contains("events")) "auto" else "vi"
    fun setLanguage(code:String) { prefs.edit().putString("language",code).apply() }
    fun accentIndex()=prefs.getInt("app_accent",0)
    fun hasAccent()=prefs.contains("app_accent")
    fun clearAccent() { prefs.edit().remove("app_accent").apply() }
    fun setAccentIndex(index:Int) { prefs.edit().putInt("app_accent",index).apply() }
    /** Leaving the Dawn home: the Dawn gradient accent only exists there, so bring back the accent used before it. */
    fun restoreAccentAfterDawn() {
        if(accentIndex()==ReferenceUi.DAWN_ACCENT_INDEX) {
            if(prefs.contains("accent_before_dawn")) setAccentIndex(prefs.getInt("accent_before_dawn",0)) else clearAccent()
        }
    }
    fun glassLevel()=prefs.getInt("glass_level",55).coerceIn(0,100)
    fun setGlassLevel(level:Int) { prefs.edit().putInt("glass_level",level.coerceIn(0,100)).apply() }
    /** The shared level older widgets used (0.5.1 briefly stored a separate one). */
    private fun legacyGlassLevel()=prefs.getInt("widget_glass_level",glassLevel()).coerceIn(0,100)
    /**
     * Q-200: tasks that belong to no event. The list looks like an event, so whatever reads checklists reads it too, but it is
     * not among [events]: it has no day of its own and never shows up where days are counted.
     */
    fun inbox():Event=Event(Event.INBOX,tr("Việc riêng"),LocalDate.now().plusYears(20),
        checklist=runCatching { EventCodec.decodeChecklist(JSONArray(prefs.getString("tasks_inbox","[]"))) }.getOrDefault(emptyList()))
    /** The event with [id], or [inbox]. */
    fun find(id:Long):Event?=if(id==Event.INBOX) inbox() else events().find { it.id==id }
    private fun saveInbox(list:Event):Event {
        val items=list.checklist.toMutableList()
        // This list never ends, so what was done longest ago makes room for what is new.
        while(items.size>Event.MAX_CHECKLIST_ITEMS) items.removeAt(items.indexOfFirst { it.done }.takeIf { it>=0 } ?: break)
        val kept=list.copy(checklist=Event.normalizeChecklist(items))
        check(prefs.edit().putString("tasks_inbox",EventCodec.encodeChecklist(kept.checklist).toString()).commit()) { tr("Không thể lưu dữ liệu") }
        return kept
    }
    @Synchronized fun save(event:Event):Event {
        if(event.id==Event.INBOX) return saveInbox(event)
        val current=events()
        val saved=event.copy(id=if(event.id==0L) maxOf(System.currentTimeMillis(),(current.maxOfOrNull { it.id } ?: 0)+1) else event.id,
            title=Event.normalizeTitle(event.title),notes=event.notes.take(4000),location=event.location.trim().take(Event.MAX_LOCATION_LENGTH),checklist=Event.normalizeChecklist(event.checklist),palette=event.palette.coerceIn(0,WidgetRenderer.palettes.lastIndex),interval=event.interval.coerceIn(1,999),
            extraDates=event.extraDates.distinct().filter { it!=event.date }.take(100)).let(Countdown::fit)
        require(saved.title.isNotBlank())
        // The sample of a new phone leaves with the first day of one's own; edited, it is one's own.
        val sample=placeholder();if(sample) prefs.edit().remove("placeholder").commit()
        writeEvents(current.filterNot { it.id==saved.id || sample && event.id==0L && it.id==1L }+saved)
        return saved
    }
    /** Only the sample is there, untouched. */
    fun placeholder()=prefs.getBoolean("placeholder",false) && events().any { it.id==1L && it.title in PLACEHOLDERS }
    @Synchronized fun delete(id:Long) { writeEvents(events().filterNot { it.id==id }) }
    private fun writeEvents(events:List<Event>) {
        val array=JSONArray();events.forEach { array.put(EventCodec.encode(it)) }
        check(prefs.edit().putString("events",array.toString()).putInt("schema",2).commit()) { tr("Không thể lưu dữ liệu") }
    }
    /** One event at most stands first on the home page. */
    fun pin(id:Long,on:Boolean) { for(e in events()) { val want=on && e.id==id;if(e.pinned!=want) save(e.copy(pinned=want)) } }
    fun archive(e:Event,archived:Boolean) { save(e.copy(archived=archived,after=if(!archived && e.after==AfterPolicy.ARCHIVE) AfterPolicy.COUNT_UP else e.after)) }
    fun isArchived(e:Event)=e.archived || (e.after==AfterPolicy.ARCHIVE && Countdown.occurrence(e).past)
    fun config(id:Int):WidgetConfig = runCatching {
        moveWidgetsToV7()
        // Widgets saved before glass became per-widget keep the level they were shown with.
        prefs.getString("widget_${id}_config",null)?.let { JSONObject(it) }?.let { j -> EventCodec.widget(j).let { if(j.has("glass")) it else it.copy(glass=legacyGlassLevel()) } }
    }.getOrNull() ?: defaultWidgetConfig().copy(ids=prefs.getLong("widget_${id}_event",0).let { if(it==0L) emptyList() else listOf(it) })
    fun setConfig(id:Int,c:WidgetConfig) { prefs.edit().putString("widget_${id}_config",EventCodec.widget(c).toString()).apply() }
    /** Q-162: weeks, months and years on widgets; none by default, so every widget counts days. */
    fun loadUnits() { Countdown.longUnits=prefs.getStringSet("widget_units",emptySet()).orEmpty().mapNotNull { name -> CountUnit.entries.firstOrNull { it.name==name } }.toSet() }
    fun setLongUnit(unit:CountUnit,on:Boolean) {
        Countdown.longUnits=if(on) Countdown.longUnits+unit else Countdown.longUnits-unit
        prefs.edit().putStringSet("widget_units",Countdown.longUnits.map { it.name }.toSet()).apply()
    }
    /** Q-162: the Legacy card behind several events: 0 with the phone, 1 light, 2 dark. */
    fun legacyCard():Int=prefs.getInt("widget_legacy_card",2).coerceIn(0,2)
    fun setLegacyCard(mode:Int) { prefs.edit().putInt("widget_legacy_card",mode).apply() }
    fun legacyLight(context:Context)=when(legacyCard()) { 0 -> context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK!=android.content.res.Configuration.UI_MODE_NIGHT_YES;1 -> true;else -> false }
    /** Q-154: glass on widgets. Choosing it in Settings reaches every widget already on the home screen. */
    fun widgetGlass():Int=if(prefs.getBoolean("widget_liquid_on",false)) widgetGlassStep() else 0
    fun widgetGlassStep():Int=prefs.getInt("widget_liquid",LiquidGlass.DEFAULT_LEVEL)
    fun chooseWidgetGlass(on:Boolean,step:Int=widgetGlassStep()) { prefs.edit().putBoolean("widget_liquid_on",on).putInt("widget_liquid",step).apply() }
    fun setWidgetGlass(ids:Collection<Int>) {
        // A widget without a saved choice keeps following the defaults.
        ids.filter { prefs.contains("widget_${it}_config") }.forEach { setConfig(it,config(it).copy(liquid=widgetGlass())) }
    }
    fun setWidget(id:Int,eventId:Long) { setConfig(id,config(id).copy(ids=if(eventId==0L) emptyList() else listOf(eventId))) }
    fun deleteWidget(id:Int) { prefs.edit().remove("widget_${id}_config").remove("widget_${id}_event").remove("widget_${id}_diag").remove("widget_${id}_sizes").apply() }
    fun diagnostic(id:Int):String=prefs.getString("widget_${id}_diag",tr("Chưa có thông tin")) ?: ""
    fun log(id:Int,detail:String) { prefs.edit().putString("widget_${id}_diag",detail).apply() }
    fun lastFullRefreshDay():Long=prefs.getLong("last_full_refresh_day",Long.MIN_VALUE)
    fun markFullRefreshDay(day:Long) { if(lastFullRefreshDay()!=day) prefs.edit().putLong("last_full_refresh_day",day).apply() }
    fun minutePending():Boolean=prefs.getBoolean("minute_pending",false)
    fun setMinutePending(value:Boolean) { if(minutePending()!=value) prefs.edit().putBoolean("minute_pending",value).apply() }
    fun widgetSizesJson(id:Int):String?=prefs.getString("widget_${id}_sizes",null)
    fun setWidgetSizesJson(id:Int,raw:String) { prefs.edit().putString("widget_${id}_sizes",raw).apply() }
    /** [tasks]: for the checklist widget, which also takes the tasks that belong to no event. */
    fun selectedEvents(id:Int,visible:List<Event>?=null,tasks:Boolean=false):List<Event> {
        val c=config(id);val all=(visible ?: events().filter { Countdown.visible(it) })+if(tasks) listOf(inbox()) else emptyList()
        val selected=if(c.ids.isEmpty()) all else c.ids.mapNotNull { key -> all.find { it.id==key } }
        return Countdown.widgetOrder(selected,c)
    }
    fun exportJson():String {
        val root=JSONObject().put("app","NgayDen").put("schema",2).put("events",JSONArray(events().map { EventCodec.encode(it) }))
        val leave=leaveConfig()
        if(leave.enabled || leave.entries.isNotEmpty()) root.put("leave",LeaveTracker.encode(leave))
        inbox().checklist.let { if(it.isNotEmpty()) root.put("tasks",EventCodec.encodeChecklist(it)) }
        return root.toString(2)
    }
    @Synchronized fun importJson(raw:String):Int {
        val root=JSONObject(raw);require(root.optString("app")=="NgayDen") { tr("Không phải bản sao lưu Daybound") }
        val array=root.getJSONArray("events");require(array.length()<=2000) { tr("Tệp chứa quá nhiều sự kiện") }
        val parsed=(0 until array.length()).map { EventCodec.decode(array.getJSONObject(it)).copy(id=0) }
        require(parsed.all { it.title.isNotBlank() }) { tr("Tên sự kiện không hợp lệ") }
        val current=events();var next=maxOf(System.currentTimeMillis(),(current.maxOfOrNull { it.id } ?: 0)+1)
        val added=parsed.map { it.copy(id=next++) };writeEvents(current+added)
        root.optJSONObject("leave")?.let { setLeaveConfig(LeaveTracker.decode(it)) }
        inbox().let { own -> val more=EventCodec.decodeChecklist(root.optJSONArray("tasks"))-own.checklist.toSet();if(more.isNotEmpty()) save(own.copy(checklist=StudyPlan.sorted(own.checklist+more,own.date))) }
        return added.size
    }
    fun sortByName()=prefs.getBoolean("sort_by_name",false)
    /** The next days of the year under a short home (Q-231). */
    fun soonHidden()=prefs.getBoolean("home_soon_hidden",false)
    fun hideSoon() { prefs.edit().putBoolean("home_soon_hidden",true).apply() }
    fun setSortByName(value:Boolean) { prefs.edit().putBoolean("sort_by_name",value).apply() }
    fun preciseReminders()=prefs.getBoolean("precise_reminders",false)
    fun setPreciseReminders(value:Boolean) { prefs.edit().putBoolean("precise_reminders",value).apply() }
    fun editorMoreExpanded()=prefs.getBoolean("editor_more_expanded",false)
    fun setEditorMoreExpanded(value:Boolean) { prefs.edit().putBoolean("editor_more_expanded",value).apply() }
    fun inheritedDisplay():DisplayMode=defaults().display
    fun defaults():Event=runCatching { prefs.getString("event_defaults",null)?.let { EventCodec.decode(JSONObject(it)) } }.getOrNull() ?: Event(0,"",LocalDate.now().plusDays(14))
    fun setDefaults(e:Event) { prefs.edit().putString("event_defaults",EventCodec.encode(e.copy(id=0,title="Mặc định")).toString()).apply() }
    /** Q-152: a new event takes the least used of the first five colours, so a list stays easy to tell apart. */
    private fun newPalette():Int {
        val chosen=defaults().palette
        // A default picked by hand wins; the Dawn stamp only counts while its own home is on.
        if(chosen!=0 && (chosen!=WidgetRenderer.DAWN_PALETTE_INDEX || homeStyle()==HomeStyle.DAWN)) return chosen
        val used=events().filter { it.colorStart==null && !isArchived(it) }.groupingBy { it.palette }.eachCount()
        return (0..4).minBy { used[it] ?: 0 }
    }
    /** For events that arrive without a colour, such as those from a calendar. */
    fun saveNew(event:Event):Event=save(event.copy(palette=newPalette()))
    fun newEvent():Event=defaults().copy(id=0,palette=newPalette(),title="",date=LocalDate.now().plusDays(14),startDate=LocalDate.now(),extraDates=emptyList(),notes="",photo="",archived=false,lunar=false,milestones=false,location="",checklist=emptyList(),liveLastDay=false,lasts=0)

    // Calendar two-way sync settings and eventId -> calEventId map.
    data class CalMapEntry(val eventId:Long,val calEventId:Long,val storedDbFp:String,val storedCalFp:String)
    fun syncEnabled():Boolean=prefs.getBoolean("cal_sync_enabled",false)
    fun setSyncEnabled(value:Boolean) { prefs.edit().putBoolean("cal_sync_enabled",value).apply() }
    fun syncCalendarId():Long=prefs.getLong("cal_sync_cal_id",-1L)
    fun setSyncCalendarId(id:Long) { prefs.edit().putLong("cal_sync_cal_id",id).apply() }
    fun syncCalendarName():String=prefs.getString("cal_sync_cal_name","") ?: ""
    fun setSyncCalendarName(name:String) { prefs.edit().putString("cal_sync_cal_name",name).apply() }
    fun syncPullAll():Boolean=prefs.getBoolean("cal_sync_pull_all",false)
    fun setSyncPullAll(value:Boolean) { prefs.edit().putBoolean("cal_sync_pull_all",value).apply() }
    fun syncLastTime():Long=prefs.getLong("cal_sync_last_time",0L)
    fun setSyncLastTime(ms:Long) { prefs.edit().putLong("cal_sync_last_time",ms).apply() }
    fun syncLastCount():Int=prefs.getInt("cal_sync_last_count",0)
    fun setSyncLastCount(count:Int) { prefs.edit().putInt("cal_sync_last_count",count).apply() }
    fun syncLastError():String=prefs.getString("sync_last_error","") ?: ""
    fun setSyncLastError(error:String) { prefs.edit().putString("sync_last_error",error).apply() }
    fun syncMissingNotice():Boolean=prefs.getBoolean("cal_sync_missing_notice",false)
    fun setSyncMissingNotice(value:Boolean) { prefs.edit().putBoolean("cal_sync_missing_notice",value).apply() }
    @Synchronized fun calMap():Map<Long,CalMapEntry> = runCatching {
        val raw=prefs.getString("cal_map",null) ?: return emptyMap()
        val obj=JSONObject(raw)
        val out=LinkedHashMap<Long,CalMapEntry>()
        val keys=obj.keys()
        while(keys.hasNext()) {
            val k=keys.next()
            val eventId=k.toLongOrNull() ?: continue
            val item=obj.optJSONObject(k) ?: continue
            val calId=item.optLong("calId",-1L)
            if(calId>0L) out[eventId]=CalMapEntry(eventId,calId,item.optString("dbFp",""),item.optString("calFp",""))
        }
        out
    }.getOrDefault(emptyMap())
    @Synchronized fun saveCalMap(map:Map<Long,CalMapEntry>) {
        val obj=JSONObject()
        map.values.forEach { entry ->
            obj.put(entry.eventId.toString(),JSONObject()
                .put("calId",entry.calEventId)
                .put("dbFp",entry.storedDbFp)
                .put("calFp",entry.storedCalFp))
        }
        prefs.edit().putString("cal_map",obj.toString()).apply()
    }
    @Synchronized fun putCalMapEntry(entry:CalMapEntry) {
        val next=calMap().toMutableMap()
        next[entry.eventId]=entry
        saveCalMap(next)
    }
    @Synchronized fun removeCalMapEntry(eventId:Long) {
        val current=calMap()
        if(eventId !in current) return
        val next=current.toMutableMap()
        next.remove(eventId)
        saveCalMap(next)
    }
    @Synchronized fun clearCalMap() { prefs.edit().remove("cal_map").apply() }

    // Annual leave tracking (leave_* keys).
    fun leaveConfig():LeaveConfig {
        val enabled=prefs.getBoolean("leave_enabled",false)
        val annual=prefs.getInt("leave_annual",12).coerceIn(1,365)
        val month=prefs.getInt("leave_reset_month",12).coerceIn(1,12)
        val day=prefs.getInt("leave_reset_day",31).coerceIn(1,31)
        val entries=runCatching {
            prefs.getString("leave_entries",null)?.let { LeaveTracker.decodeEntries(JSONArray(it)) } ?: emptyList()
        }.getOrDefault(emptyList())
        return LeaveConfig(enabled,annual,month,day,entries)
    }
    fun setLeaveConfig(config:LeaveConfig) {
        prefs.edit()
            .putBoolean("leave_enabled",config.enabled)
            .putInt("leave_annual",config.annualDays.coerceIn(1,365))
            .putInt("leave_reset_month",config.resetMonth.coerceIn(1,12))
            .putInt("leave_reset_day",config.resetDay.coerceIn(1,31))
            .putString("leave_entries",LeaveTracker.encodeEntries(config.entries).toString())
            .apply()
    }
}
