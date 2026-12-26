package vn.ngayden.countdown

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Loads the chosen language before any screen, widget or reminder builds text. */
open class App:Application() {
    companion object {
        const val NHA_NEN_MS=45_000L
        const val NHA_NEN_LOW_MS=15_000L
        /** Goes up whenever something the user can see was saved. A screen that comes back to the same number has nothing to rebuild. */
        internal var changes=0
            private set
        internal fun releaseDelayMs():Long = if(DeviceTier.low) NHA_NEN_LOW_MS else NHA_NEN_MS
    }
    private var night=0
    private val notes=setOf("minute_pending","last_full_refresh_day","cal_map","cal_sync_last_time","cal_sync_last_count","painted")
    // Held here: the preferences keep only a weak hold on it. What widgets, the calendar and the weather note for themselves does not count.
    private val saved=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
        if(key==null || !key.endsWith("_diag") && !key.endsWith("_sizes") && key !in notes) changes++
    }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val alive=mutableSetOf<Activity>()
    private var started=0
    private val releaseWhenIdle=Runnable {
        if(started>0) return@Runnable
        val main=alive.singleOrNull() as? MainActivity ?: return@Runnable
        if(main.isFinishing || main.isDestroyed) return@Runnable
        if(ReferenceUi.hasOpenSheets(main)) return@Runnable
        main.finish()
    }
    override fun onCreate() {
        super.onCreate()
        DeviceTier.init(this)
        Lang.load(this)
        Weather.load(this)
        EventStore(this).loadUnits()
        for(name in listOf("ngayden_v1","weather")) getSharedPreferences(name,MODE_PRIVATE).registerOnSharedPreferenceChangeListener(saved)
        registerActivityLifecycleCallbacks(object:ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity:Activity,state:Bundle?) { alive.add(activity) }
            override fun onActivityStarted(activity:Activity) {
                started++
                mainHandler.removeCallbacks(releaseWhenIdle)
            }
            override fun onActivityResumed(activity:Activity) {}
            override fun onActivityPaused(activity:Activity) {}
            override fun onActivityStopped(activity:Activity) {
                started=(started-1).coerceAtLeast(0)
                if(started==0) {
                    AppAppearance.commit(activity.applicationContext)
                    mainHandler.removeCallbacks(releaseWhenIdle)
                    mainHandler.postDelayed(releaseWhenIdle,releaseDelayMs())
                }
            }
            override fun onActivitySaveInstanceState(activity:Activity,outState:Bundle) {}
            override fun onActivityDestroyed(activity:Activity) {
                alive.remove(activity)
                if(alive.isEmpty()) { mainHandler.removeCallbacks(releaseWhenIdle);tidy(1_000L) }
            }
        })
    }
    /** What the last screen left behind goes now, on a thread of its own, and not whenever the system next collects: pictures are held by objects too small to hurry it. */
    internal fun tidy(after:Long) {
        mainHandler.removeCallbacks(sweep);mainHandler.postDelayed(sweep,after)
    }
    private val sweep=Runnable { Thread({ Runtime.getRuntime().gc() },"Daybound-tidy").apply { priority=Thread.MIN_PRIORITY }.start() }
    override fun onConfigurationChanged(newConfig:android.content.res.Configuration) { 
        super.onConfigurationChanged(newConfig);Lang.load(this)
        val mode=newConfig.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        if(night!=mode && EventStore(this).let { it.appTheme()==AppTheme.SYSTEM || it.legacyCard()==0 }) WidgetEngine.refreshSoon(this,"Đổi sáng tối")
        night=mode
    }
    override fun onTrimMemory(level:Int) {
        super.onTrimMemory(level)
        if(level>=ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            PhotoStorage.clearCache()
            SceneArt.clearCache()
            ReferenceUi.dropShots()
            V7PosterView.clearSkies()
            ReferenceUi.clearPreviews()
            DawnArt.clearCache()
        }
    }
}
