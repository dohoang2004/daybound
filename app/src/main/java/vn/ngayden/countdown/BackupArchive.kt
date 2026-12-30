package vn.ngayden.countdown

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.util.UUID

object BackupArchive {
    fun export(context:Context,events:List<Event> = EventStore(context).events(),includeLeave:Boolean=true):String {
        val root=JSONObject().put("app","NgayDen").put("schema",2).put("events",org.json.JSONArray(events.map { EventCodec.encode(it) }))
        if(includeLeave) {
            EventStore(context).inbox().checklist.let { if(it.isNotEmpty()) root.put("tasks",EventCodec.encodeChecklist(it)) }
            val leave=EventStore(context).leaveConfig()
            if(leave.enabled || leave.entries.isNotEmpty()) root.put("leave",LeaveTracker.encode(leave))
        }
        val photos=JSONObject();var total=0
        events.flatMap { listOf(it.photoFile,it.iconImage) }.filter { it.isNotBlank() }.distinct().forEach { name ->
            PhotoStorage.file(context,name)?.takeIf { it.exists() }?.let { file ->
                require(file.length()<=3*1024*1024) { tr("Ảnh quá lớn để sao lưu") };total+=file.length().toInt();require(total<=12*1024*1024) { tr("Quá nhiều ảnh để sao lưu một lần") }
                photos.put(name,Base64.encodeToString(file.readBytes(),Base64.NO_WRAP))
            }
        }
        return root.put("photos",photos).toString(2)
    }
    fun write(context:Context,uri:Uri,events:List<Event> = EventStore(context).events()) {
        val raw=export(context,events)
        context.contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter(Charsets.UTF_8).use { it.write(raw) }
    }
    fun read(context:Context,uri:Uri):Int {
        val raw=context.contentResolver.openInputStream(uri)!!.use { PhotoStorage.readBounded(it,20*1024*1024) }.toString(Charsets.UTF_8)
        val root=JSONObject(raw);require(root.optString("app")=="NgayDen" && root.optInt("schema",1)<=2) { tr("Tệp không tương thích") }
        val events=root.getJSONArray("events");require(events.length()<=2000)
        for(i in 0 until events.length()) require(EventCodec.decode(events.getJSONObject(i)).title.isNotBlank())
        val photos=root.optJSONObject("photos") ?: JSONObject();require(photos.length()<=200)
        val names=mutableMapOf<String,String>()
        val decoded=photos.keys().asSequence().associateWith { old ->
            val bytes=Base64.decode(photos.getString(old),Base64.DEFAULT);require(bytes.size<=3*1024*1024)
            val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            require(bounds.outWidth>0 && bounds.outHeight>0 && bounds.outWidth<=20000 && bounds.outHeight<=20000) { tr("Ảnh sao lưu không hợp lệ") }
            bytes
        }
        decoded.forEach { (old,bytes) ->
            val name="${UUID.randomUUID()}.jpg";val file=PhotoStorage.file(context,name)!!;file.parentFile!!.mkdirs();file.writeBytes(bytes);names[old]=name
        }
        for(i in 0 until events.length()) {
            val event=events.getJSONObject(i)
            val oldPhoto=event.optString("photo")
            event.put("photo",if(oldPhoto.startsWith(Event.SCENE_PREFIX)) oldPhoto else names[oldPhoto] ?: "")
            val icon=event.optString("icon")
            if(icon.startsWith(Event.ICON_IMAGE)) event.put("icon",names[icon.removePrefix(Event.ICON_IMAGE)]?.let { Event.ICON_IMAGE+it } ?: "")
        }
        return EventStore(context).importJson(root.toString())
    }
}
