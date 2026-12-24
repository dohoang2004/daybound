package vn.ngayden.countdown

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Q-208: Android's own backup, in the Google account of the phone. The system asks for the files at night, on a charger and on Wi-Fi;
 * there is no server of ours. It starts this without [App], so only plain preferences are used here.
 */
class CloudBackup:BackupAgent() {
    override fun onFullBackup(data:FullBackupDataOutput) {
        val flags=if(Build.VERSION.SDK_INT>=28) data.transportFlags else 0
        if(!allowed(flags)) return
        for(file in files(this,flags and FLAG_DEVICE_TO_DEVICE_TRANSFER!=0)) fullBackupFile(file,data)
        note(this).edit().putLong(LAST,System.currentTimeMillis()).apply()
    }
    override fun onRestoreFinished() { settle(getSharedPreferences(MAIN,Context.MODE_PRIVATE)) }
    override fun onBackup(old:ParcelFileDescriptor?,data:BackupDataOutput?,new:ParcelFileDescriptor?) {}
    override fun onRestore(data:BackupDataInput?,version:Int,new:ParcelFileDescriptor?) {}

    companion object {
        private const val MAIN="ngayden_v1"
        private const val SWITCH="cloud_backup"
        private const val LAST="last"
        /** The cloud refuses the whole copy above 25 MB: events first, then photos while they fit. */
        internal const val ROOM=20L*1024*1024
        private fun note(context:Context)=context.getSharedPreferences("backup_note",Context.MODE_PRIVATE)
        fun on(context:Context)=context.getSharedPreferences(MAIN,Context.MODE_PRIVATE).getBoolean(SWITCH,true)
        fun set(context:Context,on:Boolean) { context.getSharedPreferences(MAIN,Context.MODE_PRIVATE).edit().putBoolean(SWITCH,on).commit() }
        /** When the last copy was taken on this phone, 0 = never. */
        fun last(context:Context)=note(context).getLong(LAST,0L)

        /** To the cloud only when the phone locks the copy with its screen lock, so nobody else can read it (Android 9 and later say so). */
        internal fun allowed(flags:Int)=flags and (FLAG_DEVICE_TO_DEVICE_TRANSFER or FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED)!=0
        /** What goes into the copy. The folder comes before what is in it: on a new phone Android turns away files of a folder that is not there. Switched off, an empty mark takes the place of the older copy, so the events leave the account too. */
        internal fun files(context:Context,transfer:Boolean):List<File> {
            val photos=File(context.filesDir,"photos")
            if(!on(context)) return listOf(photos.apply { mkdirs() },File(photos,"off").apply { writeText("") })
            val prefs=File(File(context.dataDir,"shared_prefs"),"$MAIN.xml")
            var left=ROOM-prefs.length()
            val kept=photos.listFiles().orEmpty().filter { it.isFile && it.name!="off" }.sortedByDescending { it.lastModified() }.filter { transfer || it.length()<=left && run { left-=it.length();true } }
            return listOf(prefs).filter { it.exists() }+(if(kept.isEmpty()) emptyList() else listOf(photos)+kept)
        }
        /** Calendars and widgets have other numbers on another phone: what was tied to the old ones would point at someone else's. */
        internal fun settle(prefs:SharedPreferences) {
            val edit=prefs.edit()
            for(key in prefs.all.keys) if(key=="cal_map" || key.startsWith("cal_sync_") && key!="cal_sync_pull_all" || key.startsWith("widget_") && (key.endsWith("_sizes") || key.endsWith("_diag")) ||
                key=="minute_pending" || key=="last_full_refresh_day" || key=="settings_door") edit.remove(key)
            edit.commit()
        }
    }
}
