package vn.ngayden.countdown

import android.Manifest
import android.annotation.SuppressLint
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import android.location.LocationManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Optional forecast (Q-126..Q-128) from Open-Meteo. Off by default, and nothing here touches the network until it is on. */
object Weather {
    class City(val name:String,val lat:Double,val lon:Double)
    /** North to south. The name is the key that is saved; [tr] shows it. */
    val CITIES=listOf(
        City("Hà Nội",21.0,105.9),City("Hải Phòng",20.9,106.7),City("Hạ Long",21.0,107.1),City("Sa Pa",22.3,103.8),
        City("Vinh",18.7,105.7),City("Huế",16.5,107.6),City("Đà Nẵng",16.1,108.2),City("Quy Nhơn",13.8,109.2),
        City("Nha Trang",12.2,109.2),City("Buôn Ma Thuột",12.7,108.1),City("Đà Lạt",11.9,108.4),City("Vũng Tàu",10.4,107.1),
        City("TP. Hồ Chí Minh",10.8,106.7),City("Cần Thơ",10.0,105.8),City("Phú Quốc",10.2,104.0))

    enum class Sky(val icon:Int) { SUN(R.drawable.ic_line_sun),CLOUD(R.drawable.ic_line_cloud),RAIN(R.drawable.ic_line_showers) }
    data class Day(val date:LocalDate,val code:Int,val min:Int,val max:Int,val rain:Int,val sunrise:LocalTime,val sunset:LocalTime) {
        // The daily code is the worst hour, so a passing drizzle would paint a dry day as rain.
        private val shown get()=if(isRain(code) && rain<30) 3 else code
        val sky get()=when { isRain(shown) || shown in 66..86 -> Sky.RAIN;shown<=2 -> Sky.SUN;else -> Sky.CLOUD }
        val words get()=describe(shown)
    }
    /** [hours]: weather code of each hour from [start] on, in the city's own time. */
    data class Forecast(val days:List<Day>,val start:LocalDateTime,val hours:List<Int>,val zone:ZoneId,val fetched:Long) {
        fun on(date:LocalDate)=days.find { it.date==date }
    }
    data class Config(val on:Boolean=false,val device:Boolean=false,val city:String="Hà Nội",val lat:Double=21.0,val lon:Double=105.9,
        val widgets:Boolean=true,val theme:Boolean=false,val morning:Boolean=true)

    @Volatile var config=Config(); private set
    @Volatile var forecast:Forecast?=null; private set
    private const val JOB=7100
    private const val HOUR=3_600_000L

    internal fun isRain(code:Int)=code in 51..67 || code in 80..82 || code>=95
    internal fun describe(code:Int)=tr(when(code) {
        0 -> "trời quang";1,2 -> "ít mây";3 -> "nhiều mây";45,48 -> "sương mù";in 51..57 -> "mưa phùn"
        61,80 -> "mưa nhẹ";63,81 -> "mưa vừa";65,82 -> "mưa to";in 66..67 -> "mưa lạnh";in 68..86 -> "có tuyết"
        else -> if(code>=95) "mưa dông" else "nhiều mây"
    })

    private fun prefs(context:Context)=context.applicationContext.getSharedPreferences("weather",Context.MODE_PRIVATE)
    fun load(context:Context) {
        val p=prefs(context);val d=Config()
        config=Config(p.getBoolean("on",false),p.getBoolean("device",false),p.getString("city",d.city) ?: d.city,
            p.getString("lat",null)?.toDoubleOrNull() ?: d.lat,p.getString("lon",null)?.toDoubleOrNull() ?: d.lon,
            p.getBoolean("widgets",true),p.getBoolean("theme",false),p.getBoolean("morning",true))
        forecast=if(config.on) runCatching { parse(p.getString("forecast",null)!!,p.getLong("fetched",0)) }.getOrNull() else null
    }
    /** A new place drops the old numbers: they belong to somewhere else. */
    fun save(context:Context,next:Config) {
        val moved=next.lat!=config.lat || next.lon!=config.lon
        prefs(context).edit().apply {
            putBoolean("on",next.on);putBoolean("device",next.device);putString("city",next.city)
            putString("lat",next.lat.toString());putString("lon",next.lon.toString())
            putBoolean("widgets",next.widgets);putBoolean("theme",next.theme);putBoolean("morning",next.morning)
            if(moved || !next.on) { remove("forecast");remove("fetched") }
        }.apply()
        load(context)
        schedule(context)
    }
    val place get()=if(config.device) "" else tr(config.city)

    /**
     * The day of an event within a week. Every fetch stores ten days, so a few days without network
     * change nothing; further ahead the numbers are too rough to show.
     */
    fun chip(date:LocalDate,today:LocalDate=LocalDate.now()):Day?=
        if(config.on && config.widgets && date<today.plusDays(7)) forecast?.on(date) else null
    /**
     * Q-126: rain → Mưa, daytime → Ngày, evening → Đêm. Rain is only trusted for two days after a fetch; sunrise and
     * sunset stay right for all ten stored days, so the theme keeps working offline. Null when off or past those days.
     */
    fun theme(now:Instant=Instant.now()):AppTheme? {
        val f=forecast?.takeIf { config.on && config.theme } ?: return null
        val local=now.atZone(f.zone).toLocalDateTime()
        val hour=java.time.Duration.between(f.start,local).toHours().toInt()
        if(now.toEpochMilli()-f.fetched<48*HOUR && f.hours.getOrNull(hour)?.let(::isRain)==true) return AppTheme.RAIN
        val day=f.on(local.toLocalDate()) ?: return null
        return if(local.toLocalTime()>=day.sunrise && local.toLocalTime()<day.sunset) AppTheme.LIGHT else AppTheme.DAWN
    }
    /** Widgets repaint when the sky changes: the next hour, sunrise or sunset with another theme. */
    fun nextChange(now:Instant=Instant.now()):Long? {
        val current=theme(now) ?: return null
        val f=forecast ?: return null
        val local=now.atZone(f.zone).toLocalDateTime()
        val hours=(1L..36L).map { local.truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusHours(it) }
        return (hours+f.days.flatMap { listOf(it.date.atTime(it.sunrise),it.date.atTime(it.sunset)) }).filter { it>local }.sorted()
            .map { it.atZone(f.zone).toInstant() }.firstOrNull { theme(it)!=current }?.toEpochMilli()
    }
    /** True once when the widgets were last painted under another sky. */
    fun repaint(context:Context):Boolean=prefs(context).getString("painted","")!=(theme()?.name ?: "")
    fun painted(context:Context) { val name=theme()?.name ?: "";if(repaint(context)) prefs(context).edit().putString("painted",name).apply() }
    private fun today(day:Day,detail:String)=
        if(place.isEmpty()) tr("Hôm nay: %s",detail) else tr("Hôm nay ở %s: %s",place,detail)
    /** "Hôm nay ở Hà Nội: mưa nhẹ 18°" */
    fun line(date:LocalDate=LocalDate.now()):Pair<Day,String>? {
        val day=forecast?.takeIf { config.on }?.on(date) ?: return null
        return day to today(day,"${day.words} ${day.max}°")
    }
    /** "Hôm nay ở Hà Nội: mưa nhẹ 17–21°, 70% mưa", with the time of the numbers once they are old. */
    fun summary(now:Instant=Instant.now()):String? {
        val f=forecast?.takeIf { config.on && config.morning } ?: return null
        val day=f.on(now.atZone(f.zone).toLocalDate()) ?: return null
        val old=if(now.toEpochMilli()-f.fetched<24*HOUR) "" else
            " ("+tr("cập nhật %s",Instant.ofEpochMilli(f.fetched).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm dd/MM",Lang.locale)))+")"
        return today(day,"${day.words} ${day.min}–${day.max}°, "+tr("%s%% mưa",day.rain))+old
    }

    internal fun parse(raw:String,fetched:Long):Forecast {
        val root=JSONObject(raw);val daily=root.getJSONObject("daily");val hourly=root.getJSONObject("hourly")
        fun JSONArray.number(i:Int)=if(isNull(i)) 0 else getDouble(i).roundToInt()
        val dates=daily.getJSONArray("time")
        val days=(0 until dates.length()).map { i -> Day(LocalDate.parse(dates.getString(i)),
            daily.getJSONArray("weather_code").number(i),daily.getJSONArray("temperature_2m_min").number(i),daily.getJSONArray("temperature_2m_max").number(i),
            daily.getJSONArray("precipitation_probability_max").number(i),
            LocalDateTime.parse(daily.getJSONArray("sunrise").getString(i)).toLocalTime(),LocalDateTime.parse(daily.getJSONArray("sunset").getString(i)).toLocalTime()) }
        val codes=hourly.getJSONArray("weather_code")
        return Forecast(days,LocalDateTime.parse(hourly.getJSONArray("time").getString(0)),(0 until codes.length()).map { codes.number(it) },
            ZoneId.of(root.getString("timezone")),fetched)
    }
    /** Blocking. Keeps the old numbers when anything goes wrong. */
    fun fetch(context:Context):Boolean {
        val c=config
        if(!c.on) return false
        val url="https://api.open-meteo.com/v1/forecast?latitude=${c.lat}&longitude=${c.lon}"+
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset"+
            "&hourly=weather_code&forecast_hours=60&forecast_days=10&timezone=auto"
        return runCatching {
            val http=URL(url).openConnection() as HttpURLConnection
            val raw=try {
                http.connectTimeout=8000;http.readTimeout=8000
                check(http.responseCode==200)
                http.inputStream.bufferedReader().use { it.readText() }
            } finally { http.disconnect() }
            val now=System.currentTimeMillis()
            parse(raw,now)
            // The place or the switch may have changed while waiting.
            if(config.on && config.lat==c.lat && config.lon==c.lon) {
                prefs(context).edit().putString("forecast",raw).putLong("fetched",now).apply()
                load(context)
                if(c.widgets || c.theme) WidgetEngine.refreshSoon(context,"Thời tiết")
            }
        }.onFailure { android.util.Log.w("Daybound","Weather: ${it.javaClass.simpleName}") }.isSuccess
    }
    val fresh get()=System.currentTimeMillis()-(forecast?.fetched ?: 0)<6*HOUR
    /** Opening the app refreshes numbers older than six hours. [done] runs on the main thread after a new forecast. */
    fun refresh(context:Context,force:Boolean=false,done:(Boolean)->Unit={}) {
        if(!config.on || !force && fresh) return
        val app=context.applicationContext
        Lanes.weather.execute { val ok=fetch(app);android.os.Handler(app.mainLooper).post { done(ok) } }
    }
    /** Twice a day, whenever the system finds it cheap: no alarm and no extra wake-up. */
    fun schedule(context:Context) {
        val jobs=context.getSystemService(JobScheduler::class.java) ?: return
        if(!config.on) { jobs.cancel(JOB);return }
        if(jobs.getPendingJob(JOB)!=null) return
        jobs.schedule(JobInfo.Builder(JOB,ComponentName(context,WeatherJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(12*HOUR).setPersisted(true).build())
    }

    fun allowed(context:Context)=context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED
    /** Rounded to a tenth of a degree (about 11 km): enough for weather, too coarse to tell where someone lives. */
    @SuppressLint("MissingPermission") // checked in [allowed]
    fun locate(context:Context,done:(Pair<Double,Double>?)->Unit) {
        val manager=context.getSystemService(LocationManager::class.java)
        if(manager==null || !allowed(context)) { done(null);return }
        fun Location.coarse()=(latitude*10).roundToInt()/10.0 to (longitude*10).roundToInt()/10.0
        val last=runCatching { manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time } }.getOrNull()
        if(last!=null && System.currentTimeMillis()-last.time<24*HOUR || Build.VERSION.SDK_INT<30) { done(last?.coarse());return }
        val provider=listOf("fused",LocationManager.NETWORK_PROVIDER).firstOrNull { it in manager.getProviders(true) }
        if(provider==null) { done(last?.coarse());return }
        runCatching { manager.getCurrentLocation(provider,null,context.mainExecutor) { done((it ?: last)?.coarse()) } }.onFailure { done(last?.coarse()) }
    }

    private val cloud by lazy {
        Path().apply {
            addCircle(6.5f,10f,4.5f,Path.Direction.CW)
            op(Path().apply { addCircle(12.4f,8.7f,5.7f,Path.Direction.CW) },Path.Op.UNION)
            op(Path().apply { addCircle(17.5f,10.5f,4f,Path.Direction.CW) },Path.Op.UNION)
            op(Path().apply { addRect(6.5f,9f,17.5f,14.5f,Path.Direction.CW) },Path.Op.UNION)
        }
    }
    /** The thin-line icon of the sketch, [size] wide, for the widget bitmap. */
    fun draw(c:Canvas,sky:Sky,x:Float,y:Float,size:Float,ink:Paint) {
        val p=Paint(ink).apply { style=Paint.Style.STROKE;strokeWidth=1.9f;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND }
        c.save();c.translate(x,y);c.scale(size/24,size/24)
        when(sky) {
            Sky.SUN -> {
                c.drawCircle(12f,12f,4.5f,p)
                repeat(8) { c.save();c.rotate(it*45f,12f,12f);c.drawLine(12f,2.5f,12f,4.5f,p);c.restore() }
            }
            Sky.CLOUD -> { c.translate(0f,3f);c.drawPath(cloud,p) }
            Sky.RAIN -> { c.drawPath(cloud,p);for(i in 0..2) c.drawLine(9f+4*i,18f,8f+4*i,21.5f,p) }
        }
        c.restore()
    }
}

class WeatherJob:JobService() {
    override fun onStartJob(params:JobParameters):Boolean {
        // A phone that force-stops apps drops the job; scheduling it again runs it at once.
        if(Weather.fresh) return false
        Lanes.weather.execute { val ok=Weather.fetch(applicationContext);jobFinished(params,!ok && Weather.config.on) }
        return true
    }
    override fun onStopJob(params:JobParameters)=true
}
