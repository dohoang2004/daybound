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
        e.colorStart?.let { put("colorStart",it) };e.colorEnd?.let { put("colorEnd",it) };e.colorMid?.let { put("colorMid",it) };put("textColor",e.textColor)
        put("icon",e.icon);put("pattern",e.pattern);put("photo",e.photo);put("todayMessage",e.todayMessage)
        put("after",e.after.name);put("archived",e.archived);put("weekdays",JSONArray(e.excludedWeekdays.toList()))
        put("excludedDates",JSONArray(e.excludedDates.map { it.toString() }));put("reminders",JSONArray(e.reminders))
        put("notify",e.notify);put("startDate",e.startDate.toString());put("zoneId",e.zoneId);put("photoAsBackground",e.photoAsBackground);put("units",JSONArray(e.units.map { it.name }));put("showDate",e.showDate);put("dateStyle",e.dateStyle.name);put("photoEnabled",e.photoEnabled);put("gradientStyle",e.gradientStyle.name);put("photoFrame",e.photoFrame.name)
    }
    fun decode(j:JSONObject):Event=Event(
        id=j.optLong("id",0),title=Event.normalizeTitle(j.getString("title")),date=LocalDate.parse(j.getString("date")),palette=j.optInt("palette",0).coerceIn(0,WidgetRenderer.palettes.lastIndex),
        notes=j.optString("notes","").take(4000),time=j.optString("time","").takeIf { it.isNotBlank() }?.let { LocalTime.parse(it) },
        repeat=value(j.optString("repeat"),RepeatUnit.NONE),interval=j.optInt("interval",1).coerceIn(1,999),
        display=value(j.optString("display"),DisplayMode.AUTO), // the old "DAYS" default also lands here
        extraDates=j.optJSONArray("extraDates")?.strings()?.take(100)?.map { LocalDate.parse(it) }?.distinct() ?: emptyList(),
        colorStart=if(j.has("colorStart")) j.getInt("colorStart") else null,colorEnd=if(j.has("colorEnd")) j.getInt("colorEnd") else null,
        textColor=j.optInt("textColor",-1),icon=j.optString("icon","").take(120),pattern=j.optInt("pattern",0).coerceIn(0,WidgetRenderer.PATTERNS.lastIndex),photo=j.optString("photo","").take(100),
        todayMessage=j.optString("todayMessage","Hôm nay").take(40),after=value(j.optString("after"),AfterPolicy.COUNT_UP),archived=j.optBoolean("archived",false),
        excludedWeekdays=j.optJSONArray("weekdays")?.longs()?.map { it.toInt() }?.filter { it in 1..7 }?.toSet() ?: emptySet(),
        excludedDates=j.optJSONArray("excludedDates")?.strings()?.take(1000)?.map { LocalDate.parse(it) }?.toSet() ?: emptySet(),
        reminders=j.optJSONArray("reminders")?.longs()?.filter { it in 0..31_536_000 }?.distinct()?.sorted() ?: emptyList(),notify=j.optBoolean("notify",false),
        startDate=runCatching { LocalDate.parse(j.optString("startDate")) }.getOrDefault(LocalDate.now()),zoneId=j.optString("zoneId",""),photoAsBackground=j.optBoolean("photoAsBackground",true),
        units=j.optJSONArray("units")?.strings()?.mapNotNull { name -> CountUnit.entries.find { it.name==name } }?.toSet() ?: emptySet(),
        showDate=j.optBoolean("showDate",true),dateStyle=value(j.optString("dateStyle"),DateStyle.SHORT),photoEnabled=j.optBoolean("photoEnabled",true),
        gradientStyle=value(j.optString("gradientStyle"),GradientStyle.DIAGONAL),
        colorMid=if(j.has("colorMid") && !j.isNull("colorMid")) j.getInt("colorMid") else null,
        photoFrame=value(j.optString("photoFrame"),PhotoFrame.ROUNDED)
    )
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
        .put("numberFont",c.numberFont.name)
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
            value(j.optString("numberFont"),NumberFont.DEFAULT))
    }
}

class EventStore(context:Context) {
    private val prefs=context.applicationContext.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
    @Synchronized fun events():List<Event> {
        if(!prefs.contains("events")) {
            val e=Event(1,"Ngày đặc biệt",LocalDate.now().plusDays(14))
            writeEvents(listOf(e));return listOf(e)
        }
        return runCatching {
            val json=JSONArray(prefs.getString("events","[]"))
            val decoded=(0 until json.length()).mapNotNull { runCatching { EventCodec.decode(json.getJSONObject(it)) }.getOrNull() }
            decoded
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
    fun defaultWidgetTheme():WidgetTheme=WidgetTheme.entries.find { it.name==prefs.getString("widget_theme",WidgetTheme.AUTO.name) } ?: WidgetTheme.AUTO
    fun setDefaultWidgetTheme(theme:WidgetTheme) { prefs.edit().putString("widget_theme",theme.name).apply() }
    fun shareStyle():ShareStyle=ShareStyle.entries.find { it.name==prefs.getString("share_style",null) } ?: ShareStyle.CARD
    fun setShareStyle(style:ShareStyle) { prefs.edit().putString("share_style",style.name).apply() }
    /** Default share style: Dawn disc poster when Dawn theme or Dawn event palette is active unless user saved another style. */
    fun effectiveShareStyle(event:Event?=null):ShareStyle {
        val saved=prefs.getString("share_style",null)?.let { name -> ShareStyle.entries.find { it.name==name } }
        if(saved!=null) return saved
        return if(appTheme()==AppTheme.DAWN || (event!=null && WidgetRenderer.isDawnPalette(event))) ShareStyle.DAWN else ShareStyle.CARD
    }
    fun defaultWidgetConfig():WidgetConfig = runCatching {
        prefs.getString("widget_defaults",null)?.let { EventCodec.widget(JSONObject(it)) }
    }.getOrNull()?.copy(theme=defaultWidgetTheme(),glass=legacyGlassLevel()) ?: WidgetConfig(theme=defaultWidgetTheme(),glass=legacyGlassLevel())
    fun setDefaultWidgetConfig(config:WidgetConfig) { prefs.edit().putString("widget_defaults",EventCodec.widget(config).toString()).apply() }
    /** One-tap Dawn bundle: applies every Dawn display option for app, new event defaults, new widgets, and share style. */
    fun applyDawnSet() {
        setHomeStyle(HomeStyle.DAWN)
        setAppTheme(AppTheme.DAWN)
        if(accentIndex()!=ReferenceUi.DAWN_ACCENT_INDEX) prefs.edit().putInt("accent_before_dawn",accentIndex()).apply()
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
    fun appTheme():AppTheme=AppTheme.entries.find { it.name==prefs.getString("app_theme",null) } ?: AppTheme.OLED
    fun setAppTheme(theme:AppTheme) { prefs.edit().putString("app_theme",theme.name).apply() }
    fun homeStyle():HomeStyle=HomeStyle.entries.find { it.name==prefs.getString("home_style",null) }
        ?: if(appTheme()==AppTheme.DAWN) HomeStyle.DAWN else HomeStyle.CALENDAR
    fun setHomeStyle(style:HomeStyle) { prefs.edit().putString("home_style",style.name).apply() }
    /** "vi" or "en"; Vietnamese until the user picks English. */
    fun language():String=prefs.getString("language","vi") ?: "vi"
    fun setLanguage(code:String) { prefs.edit().putString("language",code).apply() }
    fun accentIndex()=prefs.getInt("app_accent",0)
    fun setAccentIndex(index:Int) { prefs.edit().putInt("app_accent",index).apply() }
    /** Leaving the Dawn home: the Dawn gradient accent only exists there, so bring back the accent used before it. */
    fun restoreAccentAfterDawn() {
        if(accentIndex()==ReferenceUi.DAWN_ACCENT_INDEX) setAccentIndex(prefs.getInt("accent_before_dawn",0))
    }
    fun glassLevel()=prefs.getInt("glass_level",55).coerceIn(0,100)
    fun setGlassLevel(level:Int) { prefs.edit().putInt("glass_level",level.coerceIn(0,100)).apply() }
    /** The shared level older widgets used (0.5.1 briefly stored a separate one). */
    private fun legacyGlassLevel()=prefs.getInt("widget_glass_level",glassLevel()).coerceIn(0,100)
    @Synchronized fun save(event:Event):Event {
        val current=events()
        val saved=event.copy(id=if(event.id==0L) maxOf(System.currentTimeMillis(),(current.maxOfOrNull { it.id } ?: 0)+1) else event.id,
            title=Event.normalizeTitle(event.title),notes=event.notes.take(4000),palette=event.palette.coerceIn(0,WidgetRenderer.palettes.lastIndex),interval=event.interval.coerceIn(1,999),
            extraDates=event.extraDates.distinct().filter { it!=event.date }.take(100))
        require(saved.title.isNotBlank())
        writeEvents(current.filterNot { it.id==saved.id }+saved)
        return saved
    }
    @Synchronized fun delete(id:Long) { writeEvents(events().filterNot { it.id==id }) }
    private fun writeEvents(events:List<Event>) {
        val array=JSONArray();events.forEach { array.put(EventCodec.encode(it)) }
        check(prefs.edit().putString("events",array.toString()).putInt("schema",2).commit()) { tr("Không thể lưu dữ liệu") }
    }
    fun archive(e:Event,archived:Boolean) { save(e.copy(archived=archived,after=if(!archived && e.after==AfterPolicy.ARCHIVE) AfterPolicy.COUNT_UP else e.after)) }
    fun isArchived(e:Event)=e.archived || (e.after==AfterPolicy.ARCHIVE && Countdown.occurrence(e).past)
    fun config(id:Int):WidgetConfig = runCatching {
        // Widgets saved before glass became per-widget keep the level they were shown with.
        prefs.getString("widget_${id}_config",null)?.let { JSONObject(it) }?.let { j -> EventCodec.widget(j).let { if(j.has("glass")) it else it.copy(glass=legacyGlassLevel()) } }
    }.getOrNull() ?: defaultWidgetConfig().copy(ids=prefs.getLong("widget_${id}_event",0).let { if(it==0L) emptyList() else listOf(it) })
    fun setConfig(id:Int,c:WidgetConfig) { prefs.edit().putString("widget_${id}_config",EventCodec.widget(c).toString()).apply() }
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
    fun selectedEvents(id:Int,visible:List<Event>?=null):List<Event> {
        val c=config(id);val all=visible ?: events().filter { Countdown.visible(it) }
        val selected=if(c.ids.isEmpty()) all else c.ids.mapNotNull { key -> all.find { it.id==key } }
        return Countdown.widgetOrder(selected,c)
    }
    fun exportJson():String=JSONObject().put("app","NgayDen").put("schema",2).put("events",JSONArray(events().map { EventCodec.encode(it) })).toString(2)
    @Synchronized fun importJson(raw:String):Int {
        val root=JSONObject(raw);require(root.optString("app")=="NgayDen") { tr("Không phải bản sao lưu Daybound") }
        val array=root.getJSONArray("events");require(array.length()<=2000) { tr("File chứa quá nhiều sự kiện") }
        val parsed=(0 until array.length()).map { EventCodec.decode(array.getJSONObject(it)).copy(id=0) }
        require(parsed.all { it.title.isNotBlank() }) { tr("Tên sự kiện không hợp lệ") }
        val current=events();var next=maxOf(System.currentTimeMillis(),(current.maxOfOrNull { it.id } ?: 0)+1)
        val added=parsed.map { it.copy(id=next++) };writeEvents(current+added);return added.size
    }
    fun sortByName()=prefs.getBoolean("sort_by_name",false)
    fun setSortByName(value:Boolean) { prefs.edit().putBoolean("sort_by_name",value).apply() }
    fun preciseReminders()=prefs.getBoolean("precise_reminders",false)
    fun setPreciseReminders(value:Boolean) { prefs.edit().putBoolean("precise_reminders",value).apply() }
    fun editorMoreExpanded()=prefs.getBoolean("editor_more_expanded",false)
    fun setEditorMoreExpanded(value:Boolean) { prefs.edit().putBoolean("editor_more_expanded",value).apply() }
    fun inheritedDisplay():DisplayMode=defaults().display
    fun defaults():Event=runCatching { prefs.getString("event_defaults",null)?.let { EventCodec.decode(JSONObject(it)) } }.getOrNull() ?: Event(0,"",LocalDate.now().plusDays(14))
    fun setDefaults(e:Event) { prefs.edit().putString("event_defaults",EventCodec.encode(e.copy(id=0,title="Mặc định")).toString()).apply() }
    fun newEvent():Event=defaults().copy(id=0,title="",date=LocalDate.now().plusDays(14),startDate=LocalDate.now(),extraDates=emptyList(),notes="",photo="",archived=false)
}
