package vn.ngayden.countdown

import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Q-187: every feature works on a thread of its own, so none waits for another and none stops the screen.
 * A lane starts with its first job and ends [REST] seconds after its last: a feature nobody uses takes no memory.
 * The UI thread only builds views, draws and answers touches.
 */
internal object Lanes {
    private const val REST=20L
    /** Widget pictures. A little below the screen, but not "background": that would send a new widget to the slowest cores. */
    var widgets=lane("widgets",5)
    /** Skies, previews and icons inside the app. */
    val art=lane("art",0)
    /** Alarms and notifications. */
    var reminders=lane("reminders",0)
    /** Photos, backups, .ics files, reading the phone's calendars. */
    var files=lane("files",5)
    /** Two-way calendar sync. */
    val calendar=lane("calendar",10)
    val weather=lane("weather",10)

    fun lane(name:String,priority:Int):ExecutorService=ThreadPoolExecutor(1,1,REST,TimeUnit.SECONDS,LinkedBlockingQueue()) { job ->
        Thread({ android.os.Process.setThreadPriority(priority);job.run() },"Daybound-$name").apply { isDaemon=true }
    }.apply { allowCoreThreadTimeOut(true) }
}
