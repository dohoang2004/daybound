package vn.ngayden.countdown

import android.app.ActivityManager
import android.content.Context

/** Caches once whether this device is low-RAM so heavy effects and caches scale down. */
object DeviceTier {
    private const val LOW_RAM_BYTES=3L*1024*1024*1024
    private const val LOW_MEMORY_CLASS_MB=192
    private var detected:Boolean?=null
    internal var override:Boolean?=null

    fun init(context:Context) {
        if(detected!=null) return
        detected=detect(context.getSystemService(ActivityManager::class.java))
    }

    internal fun detect(am:ActivityManager?):Boolean {
        if(am==null) return false
        val info=ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        // Unconfigured Robolectric reports totalMem=0 and memoryClass=16; real Android always reports totalMem>0.
        return am.isLowRamDevice || (info.totalMem>0L && (info.totalMem<LOW_RAM_BYTES || am.memoryClass<=LOW_MEMORY_CLASS_MB))
    }

    val low:Boolean get() = override ?: (detected ?: false)
}
