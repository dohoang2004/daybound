package vn.ngayden.countdown

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Q-208: the app is handed out on GitHub, where nobody hears of a new version. Opening the app asks there, once a week at most; nothing but the question is sent. */
object Updates {
    const val PAGE="https://github.com/dohoang2004/daybound/releases/latest"
    private const val ASK="https://api.github.com/repos/dohoang2004/daybound/releases/latest"
    private const val WEEK=7*24*3_600_000L
    private const val DAY=24*3_600_000L
    private fun prefs(context:Context)=context.applicationContext.getSharedPreferences("updates",Context.MODE_PRIVATE)
    fun on(context:Context)=prefs(context).getBoolean("on",true)
    fun set(context:Context,on:Boolean) { prefs(context).edit().putBoolean("on",on).apply() }
    private fun mine(context:Context)=context.packageManager.getPackageInfo(context.packageName,0).versionName.orEmpty()

    /** A store brings its own updates. */
    fun ours(context:Context):Boolean {
        val from=runCatching {
            @Suppress("DEPRECATION") if(Build.VERSION.SDK_INT>=30) context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName else context.packageManager.getInstallerPackageName(context.packageName)
        }.getOrNull()
        return from!="com.android.vending"
    }
    /** The newer version, "0.2.3", or null. */
    fun waiting(context:Context):String?=if(!on(context) || !ours(context)) null else prefs(context).getString("tag",null)?.takeIf { newer(it,mine(context)) }
    /** The dot on the tab goes once the row was seen. */
    fun unseen(context:Context)=waiting(context)?.let { it!=prefs(context).getString("seen",null) } ?: false
    fun seen(context:Context) { waiting(context)?.let { prefs(context).edit().putString("seen",it).apply() } }

    internal fun newer(tag:String,mine:String):Boolean {
        fun parts(v:String):List<Int>?=v.trim().removePrefix("v").split('.').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: return null }
        val a=parts(tag) ?: return false;val b=parts(mine) ?: return false
        for(i in 0 until maxOf(a.size,b.size)) { val d=a.getOrElse(i) { 0 }-b.getOrElse(i) { 0 };if(d!=0) return d>0 }
        return false
    }
    /** Without a draft or a trial version: only what everyone is meant to install. */
    internal fun tag(raw:String):String?=runCatching { JSONObject(raw) }.getOrNull()?.takeIf { !it.optBoolean("draft") && !it.optBoolean("prerelease") }
        ?.optString("tag_name")?.removePrefix("v")?.takeIf { it.matches(Regex("""\d{1,4}(\.\d{1,4}){1,3}""")) }

    internal fun due(context:Context,now:Long=System.currentTimeMillis()):Boolean = prefs(context).let { p ->
        on(context) && ours(context) && now-p.getLong("asked",0L).coerceAtMost(now)>=(if(p.getBoolean("missed",false)) DAY else WEEK)
    }
    /** [done] runs on the main thread when a newer version turned up. */
    fun refresh(context:Context,done:()->Unit) {
        val app=context.applicationContext
        if(!due(app)) return
        val before=waiting(app)
        prefs(app).edit().putLong("asked",System.currentTimeMillis()).putBoolean("missed",true).apply()
        Lanes.weather.execute {
            val found=runCatching {
                val http=URL(ASK).openConnection() as HttpURLConnection
                try {
                    http.connectTimeout=8000;http.readTimeout=8000
                    http.setRequestProperty("User-Agent","Daybound") // the default names the phone
                    http.setRequestProperty("Accept","application/vnd.github+json")
                    check(http.responseCode==200)
                    tag(http.inputStream.bufferedReader().use { it.readText() })
                } finally { http.disconnect() }
            }.onFailure { android.util.Log.w("Daybound","Updates: ${it.javaClass.simpleName}") }.getOrNull() ?: return@execute
            prefs(app).edit().putString("tag",found).putBoolean("missed",false).apply()
            if(waiting(app)!=before) Handler(Looper.getMainLooper()).post(done)
        }
    }
}
