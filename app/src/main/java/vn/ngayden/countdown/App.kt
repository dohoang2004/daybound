package vn.ngayden.countdown

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Loads the chosen language before any screen, widget or reminder builds text. */
class App:Application() {
    companion object {
        const val NHA_NEN_MS=45_000L
        const val NHA_NEN_LOW_MS=15_000L
        internal fun releaseDelayMs():Long = if(DeviceTier.low) NHA_NEN_LOW_MS else NHA_NEN_MS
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
                    mainHandler.removeCallbacks(releaseWhenIdle)
                    mainHandler.postDelayed(releaseWhenIdle,releaseDelayMs())
                }
            }
            override fun onActivitySaveInstanceState(activity:Activity,outState:Bundle) {}
            override fun onActivityDestroyed(activity:Activity) {
                alive.remove(activity)
                if(alive.isEmpty()) mainHandler.removeCallbacks(releaseWhenIdle)
            }
        })
    }
    override fun onConfigurationChanged(newConfig:android.content.res.Configuration) { super.onConfigurationChanged(newConfig);Lang.load(this) }
    override fun onTrimMemory(level:Int) {
        super.onTrimMemory(level)
        if(level>=ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            PhotoStorage.clearCache()
            ReferenceUi.dropShots()
        }
    }
}
