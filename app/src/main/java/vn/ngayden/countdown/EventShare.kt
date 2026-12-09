package vn.ngayden.countdown

import android.app.Activity
import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.ImageView
import android.widget.LinearLayout
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import java.io.*
import java.util.UUID
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import org.json.JSONObject

/** Shares actual selected event data, without relying on the iOS app's private service. */
object EventShare {
    private const val PREFIX="ngayden://event?data="
    fun payload(event:Event):String {
        val json=EventCodec.encode(event.copy(id=0,photo="",icon=event.iconText,notify=false,archived=false)).toString().toByteArray(Charsets.UTF_8)
        require(json.size<=16_384) { tr("Sự kiện quá dài cho mã QR. Hãy dùng tệp sao lưu.") }
        val output=ByteArrayOutputStream();DeflaterOutputStream(output).use { it.write(json) }
        val value=PREFIX+Base64.encodeToString(output.toByteArray(),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        require(value.length<=2200) { tr("Sự kiện quá dài cho mã QR. Hãy dùng tệp sao lưu.") }
        return value
    }
    /** Library errors (zlib, JSON, dates) carry English technical text; show one plain message instead. */
    private fun damaged(cause:Throwable):Nothing = throw IllegalArgumentException(tr("Mã hoặc tệp sự kiện bị hỏng"),cause)
    private inline fun <T> parsing(block:()->T):T = try { block() }
        catch(e:org.json.JSONException) { damaged(e) } catch(e:java.io.IOException) { damaged(e) } catch(e:java.time.DateTimeException) { damaged(e) }
    fun decodePayload(value:String):Event {
        require(value.startsWith(PREFIX)) { tr("Đây không phải mã QR sự kiện Ngày Đến") }
        require(value.length<=2400) { tr("Mã QR quá dài") }
        val zipped=runCatching { Base64.decode(value.removePrefix(PREFIX),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }.getOrElse { damaged(it) }
        val raw=parsing { InflaterInputStream(ByteArrayInputStream(zipped)).use { input ->
            val data=PhotoStorage.readBounded(input,16_384);data.toString(Charsets.UTF_8)
        } }
        return parsing { EventCodec.decode(JSONObject(raw)) }.copy(id=0,photo="",notify=false,archived=false).also { require(it.title.isNotBlank()) }
    }
    fun qr(event:Event,size:Int=600):Bitmap {
        val matrix=QRCodeWriter().encode(payload(event),BarcodeFormat.QR_CODE,size,size,mapOf(EncodeHintType.MARGIN to 4,EncodeHintType.CHARACTER_SET to "UTF-8"))
        val pixels=IntArray(size*size) { i -> if(matrix[i%size,i/size]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels,size,size,Bitmap.Config.ARGB_8888)
    }
    fun show(activity:Activity,event:Event) {
        ReferenceUi.choices(activity,tr("Chia sẻ sự kiện"),listOf(tr("Chia sẻ dạng ảnh"),tr("Mã QR sự kiện"),tr("Chia sẻ tệp sự kiện"))) { choice ->
            runCatching {
                when(choice) {
                    0 -> shareBitmap(activity,WidgetRenderer.render(listOf(event),360f,360f,context=activity),event.title)
                    1 -> {
                        val bitmap=qr(event)
                        ReferenceUi.sheet(activity,tr("Mã QR sự kiện")) { body,_ ->
                            body.addView(ImageView(activity).apply { setImageBitmap(bitmap);scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription=tr("Mã QR của %s",event.title) },LinearLayout.LayoutParams(-1,ReferenceUi.dp(activity,300f)))
                            ReferenceUi.help(body,tr("Mở bằng Ngày Đến để nhập sự kiện. Ảnh nền được chuyển qua tệp sao lưu."))
                            ReferenceUi.row(ReferenceUi.group(body),tr("Chia sẻ mã QR"),color=ReferenceUi.ACCENT) { shareBitmap(activity,bitmap,event.title) }
                        }
                    }
                    else -> {
                        val data=BackupArchive.export(activity,listOf(event.copy(id=0,notify=false,archived=false)))
                        val file=file(activity,"json").apply { writeText(data,Charsets.UTF_8) }
                        share(activity,file,"application/json",event.title)
                    }
                }
            }.onFailure { ReferenceUi.showMessage(activity,tr("Chưa chia sẻ được"),it.localizedMessage ?: tr("Vui lòng thử lại")) }
        }
    }
    private fun file(context:Context,extension:String):File=File(File(context.cacheDir,"shared-events").apply { mkdirs() },"event_${UUID.randomUUID()}.$extension")
    private fun shareBitmap(activity:Activity,bitmap:Bitmap,title:String) {
        val file=file(activity,"png");file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
        share(activity,file,"image/png",title)
    }
    private fun share(activity:Activity,file:File,mime:String,title:String) {
        val uri=Uri.Builder().scheme("content").authority("${activity.packageName}.share").appendPath("event").appendPath(file.name).build()
        val intent=Intent(Intent.ACTION_SEND).apply { type=mime;putExtra(Intent.EXTRA_STREAM,uri);putExtra(Intent.EXTRA_TITLE,title);clipData=ClipData.newRawUri(title,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        activity.startActivity(Intent.createChooser(intent,tr("Chia sẻ sự kiện")))
    }
    fun read(context:Context,uri:Uri):Event {
        if(uri.scheme=="ngayden") return decodePayload(uri.toString())
        require(uri.scheme in setOf("content","file")) { tr("Nguồn sự kiện không được hỗ trợ") }
        val mime=context.contentResolver.getType(uri).orEmpty()
        if(mime.startsWith("image/")) {
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,bounds) }
            require(bounds.outWidth>0 && bounds.outHeight>0) { tr("Ảnh không hợp lệ") }
            var sample=1;while(bounds.outWidth/sample>1800 || bounds.outHeight/sample>1800) sample*=2
            val bitmap=context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample }) } ?: error(tr("Không đọc được ảnh"))
            val pixels=IntArray(bitmap.width*bitmap.height);bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
            val source=RGBLuminanceSource(bitmap.width,bitmap.height,pixels)
            val value=MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)),mapOf(DecodeHintType.TRY_HARDER to true,DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))).text
            return decodePayload(value)
        }
        val data=context.contentResolver.openInputStream(uri)?.use { PhotoStorage.readBounded(it,5*1024*1024) } ?: error(tr("Không đọc được tệp"))
        val raw=data.toString(Charsets.UTF_8)
        if(raw.startsWith(PREFIX)) return decodePayload(raw.trim())
        val root=parsing { JSONObject(raw) }
        val obj=parsing { if(root.optString("app")=="NgayDen") {
            val events=root.getJSONArray("events");require(events.length()==1) { tr("Tệp nhiều sự kiện cần nhập ở Sao lưu và khôi phục") };events.getJSONObject(0)
        } else root }
        val event=parsing { EventCodec.decode(obj) }
        require(event.title.isNotBlank()) { tr("Sự kiện cần có tên") }
        val photoData=root.optJSONObject("photos")?.optString(event.photo).orEmpty()
        val photo=if(photoData.isNotBlank()) PhotoStorage.importBytes(context,Base64.decode(photoData,Base64.DEFAULT)) else ""
        val iconData=event.iconImage.takeIf { it.isNotBlank() }?.let { root.optJSONObject("photos")?.optString(it) }.orEmpty()
        val icon=if(iconData.isNotBlank()) Event.ICON_IMAGE+PhotoStorage.importBytes(context,Base64.decode(iconData,Base64.DEFAULT),png=true) else event.iconText
        return event.copy(id=0,photo=photo,icon=icon,notify=false,archived=false)
    }
}

class EventShareProvider:ContentProvider() {
    override fun onCreate()=true
    private fun file(uri:Uri):File {
        require(uri.pathSegments.size==2 && uri.pathSegments[0]=="event")
        val name=uri.pathSegments[1]
        require(name.matches(Regex("event_[a-fA-F0-9-]+\\.(png|json)")))
        val parent=File(requireNotNull(context).cacheDir,"shared-events").canonicalFile
        return File(parent,name).canonicalFile.also { require(it.parentFile==parent && it.isFile) }
    }
    override fun getType(uri:Uri)=if(uri.lastPathSegment.orEmpty().endsWith(".png")) "image/png" else "application/json"
    override fun query(uri:Uri,projection:Array<out String>?,selection:String?,args:Array<out String>?,order:String?):Cursor {
        val file=file(uri);val columns=projection ?: arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        return MatrixCursor(columns).apply { addRow(columns.map { when(it) { OpenableColumns.DISPLAY_NAME->file.name;OpenableColumns.SIZE->file.length();else->null } }) }
    }
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor { require(mode=="r");return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun insert(uri:Uri,values:ContentValues?):Uri?=throw UnsupportedOperationException()
    override fun delete(uri:Uri,selection:String?,args:Array<out String>?):Int=throw UnsupportedOperationException()
    override fun update(uri:Uri,values:ContentValues?,selection:String?,args:Array<out String>?):Int=throw UnsupportedOperationException()
}

class SharedEventImportActivity:Screen() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        runCatching {
            val source=intent.data ?: (if(android.os.Build.VERSION.SDK_INT>=33) intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)) ?: error(tr("Không có sự kiện để nhập"))
            require(source.scheme in setOf("content","ngayden")) { tr("Nguồn chia sẻ không hợp lệ") }
            val event=EventShare.read(this,source)
            ReferenceUi.confirm(this,tr("Nhập sự kiện"),event.title+"\n"+Countdown.eventDate(event),tr("Thêm sự kiện"),false) {
                EventStore(this).save(event.copy(id=0));WidgetEngine.refreshAll(this,"Nhập sự kiện chia sẻ");ReminderScheduler.reschedule(this)
                startActivity(Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));finish()
            }.setOnDismissListener { if(!isFinishing) finish() }
        }.onFailure { ReferenceUi.showMessage(this,tr("Không nhập được"),it.localizedMessage ?: tr("Tệp không hợp lệ")).setOnDismissListener { finish() } }
    }
}
