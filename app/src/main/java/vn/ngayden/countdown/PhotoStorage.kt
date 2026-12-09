package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import java.io.File
import java.util.UUID
import java.io.InputStream
import java.io.ByteArrayOutputStream

object PhotoStorage {
    internal fun cacheBudget(maxMemory:Long=Runtime.getRuntime().maxMemory()):Int {
        val cap=if(DeviceTier.low) 4L*1024*1024 else 8L*1024*1024
        return minOf(cap,maxMemory/16).toInt().coerceAtLeast(1)
    }
    private val cache=lazy { object:LruCache<String,Bitmap>(cacheBudget()) { override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount } }
    fun clearCache() { if(cache.isInitialized()) cache.value.evictAll() }
    fun file(context:Context,name:String):File? {
        if(!name.matches(Regex("[a-zA-Z0-9_.-]{1,100}")) || name.startsWith(".")) return null
        return File(File(context.filesDir,"photos"),name)
    }
    fun import(context:Context,uri:Uri):String {
        val bytes=context.contentResolver.openInputStream(uri)?.use { readBounded(it,20*1024*1024) }
            ?: error(tr("Không mở được ảnh"))
        return importBytes(context,bytes)
    }
    fun importBytes(context:Context,bytes:ByteArray,png:Boolean=false):String {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth in 1..20_000 && bounds.outHeight in 1..20_000) { tr("Kích thước ảnh không hợp lệ") }
        var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>1400) sample*=2
        val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize=sample }) ?: error(tr("Ảnh không hợp lệ"))
        val name="${UUID.randomUUID()}.${if(png) "png" else "jpg"}";val output=file(context,name)!!;output.parentFile!!.mkdirs()
        output.outputStream().use { check(bitmap.compress(if(png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,if(png) 100 else 88,it)) }
        bitmap.recycle();return name
    }
    /** Stores a generated bitmap in photo storage just like a user-picked photo. */
    fun saveBitmap(context:Context,bitmap:Bitmap):String {
        val name="${UUID.randomUUID()}.jpg";val output=file(context,name)!!;output.parentFile!!.mkdirs()
        output.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)) }
        bitmap.recycle();return name
    }
    /** Uploaded event icon: centre-cropped square PNG (keeps transparency), small enough for widgets. */
    fun importIcon(context:Context,uri:Uri):String {
        val bytes=context.contentResolver.openInputStream(uri)?.use { readBounded(it,20*1024*1024) } ?: error(tr("Không mở được ảnh"))
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true };BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth in 1..20_000 && bounds.outHeight in 1..20_000) { tr("Kích thước ảnh không hợp lệ") }
        var sample=1;while(minOf(bounds.outWidth,bounds.outHeight)/(sample*2)>=ICON_SIZE) sample*=2
        val source=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize=sample }) ?: error(tr("Ảnh không hợp lệ"))
        val side=minOf(source.width,source.height)
        val square=Bitmap.createBitmap(source,(source.width-side)/2,(source.height-side)/2,side,side)
        val icon=Bitmap.createScaledBitmap(square,ICON_SIZE,ICON_SIZE,true)
        val name="${UUID.randomUUID()}.png";val output=file(context,name)!!;output.parentFile!!.mkdirs()
        output.outputStream().use { check(icon.compress(Bitmap.CompressFormat.PNG,100,it)) }
        return name
    }
    private const val ICON_SIZE=160
    fun bitmap(context:Context?,name:String):Bitmap? {
        if(context==null || name.isBlank()) return null
        val path=file(context,name)?.takeIf { it.exists() } ?: return null
        cache.value.get(path.absolutePath)?.let { return it }
        val options=BitmapFactory.Options().apply { inJustDecodeBounds=true };BitmapFactory.decodeFile(path.absolutePath,options)
        var sample=1;while(maxOf(options.outWidth,options.outHeight)/sample>900) sample*=2
        return BitmapFactory.decodeFile(path.absolutePath,BitmapFactory.Options().apply { inSampleSize=sample })?.also { cache.value.put(path.absolutePath,it) }
    }
    fun readBounded(input:InputStream,limit:Int):ByteArray {
        val out=ByteArrayOutputStream();val chunk=ByteArray(16384)
        while(true) { val size=input.read(chunk);if(size<0) break;require(out.size()+size<=limit) { tr("File quá lớn") };out.write(chunk,0,size) }
        return out.toByteArray()
    }
}
