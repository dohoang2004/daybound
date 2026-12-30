package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import android.view.View
import android.view.ViewOutlineProvider
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Q-254: full-width vertical scene artwork for a day.
 * Selects one of the 16 bundled scenes via [StampArt.sceneOf], or the event's own photo when enabled and readable.
 * [StampArt.Scene.DAY] has no bundled picture and falls back to the eclipse/sunrise sky ([V7PosterView]).
 */
internal object SceneArt {
    const val NIGHT_GROUND=0xFF0F152B.toInt()
    const val DAY_GROUND=0xFFF4F0E8.toInt()

    fun ground(day:Boolean):Int = if(day) DAY_GROUND else NIGHT_GROUND

    private val DRAWABLES=mapOf(
        StampArt.Scene.HILLS to (R.drawable.scene_nui_night to R.drawable.scene_nui_day),
        StampArt.Scene.SEA to (R.drawable.scene_bien_night to R.drawable.scene_bien_day),
        StampArt.Scene.TRIP to (R.drawable.scene_tau_night to R.drawable.scene_tau_day),
        StampArt.Scene.BIRTHDAY to (R.drawable.scene_sinhnhat_night to R.drawable.scene_sinhnhat_day),
        StampArt.Scene.WEDDING to (R.drawable.scene_cuoi_night to R.drawable.scene_cuoi_day),
        StampArt.Scene.LOVE to (R.drawable.scene_yeu_night to R.drawable.scene_yeu_day),
        StampArt.Scene.TET to (R.drawable.scene_tet_night to R.drawable.scene_tet_day),
        StampArt.Scene.EXAM to (R.drawable.scene_thi_night to R.drawable.scene_thi_day),
        StampArt.Scene.GRADUATION to (R.drawable.scene_totnghiep_night to R.drawable.scene_totnghiep_day),
        StampArt.Scene.HOME to (R.drawable.scene_nha_night to R.drawable.scene_nha_day),
        StampArt.Scene.CHRISTMAS to (R.drawable.scene_noel_night to R.drawable.scene_noel_day),
        StampArt.Scene.LANTERN to (R.drawable.scene_trungthu_night to R.drawable.scene_trungthu_day),
        StampArt.Scene.SUMMIT to (R.drawable.scene_dinh_night to R.drawable.scene_dinh_day),
        StampArt.Scene.BABY to (R.drawable.scene_embe_night to R.drawable.scene_embe_day),
        StampArt.Scene.LOTUS to (R.drawable.scene_sen_night to R.drawable.scene_sen_day),
        StampArt.Scene.FESTIVAL to (R.drawable.scene_hoi_night to R.drawable.scene_hoi_day)
    )

    internal val ALL_SCENES=listOf(
        StampArt.Scene.HILLS,StampArt.Scene.TRIP,StampArt.Scene.SEA,StampArt.Scene.HOME,
        StampArt.Scene.BIRTHDAY,StampArt.Scene.WEDDING,StampArt.Scene.LOVE,StampArt.Scene.TET,
        StampArt.Scene.EXAM,StampArt.Scene.GRADUATION,StampArt.Scene.CHRISTMAS,StampArt.Scene.LANTERN,
        StampArt.Scene.SUMMIT,StampArt.Scene.BABY,StampArt.Scene.LOTUS,StampArt.Scene.FESTIVAL
    )

    fun sceneLabel(scene:StampArt.Scene):String = when(scene) {
        StampArt.Scene.HILLS -> tr("Núi đồi")
        StampArt.Scene.SEA -> tr("Biển")
        StampArt.Scene.TRIP -> tr("Chuyến đi")
        StampArt.Scene.BIRTHDAY -> tr("Sinh nhật")
        StampArt.Scene.WEDDING -> tr("Đám cưới")
        StampArt.Scene.LOVE -> tr("Tình yêu")
        StampArt.Scene.TET -> tr("Tết")
        StampArt.Scene.EXAM -> tr("Kỳ thi")
        StampArt.Scene.GRADUATION -> tr("Tốt nghiệp")
        StampArt.Scene.HOME -> tr("Ngôi nhà")
        StampArt.Scene.CHRISTMAS -> tr("Giáng sinh")
        StampArt.Scene.LANTERN -> tr("Trung thu")
        StampArt.Scene.SUMMIT -> tr("Đỉnh núi")
        StampArt.Scene.BABY -> tr("Em bé")
        StampArt.Scene.LOTUS -> tr("Hoa sen")
        StampArt.Scene.FESTIVAL -> tr("Lễ hội")
        StampArt.Scene.DAY -> tr("Bầu trời")
    }

    /** Drawable resource id for [scene] in Day or Night/Rain mode, or 0 for [StampArt.Scene.DAY]. */
    fun drawableOf(scene:StampArt.Scene,day:Boolean):Int =
        DRAWABLES[scene]?.let { if(day) it.second else it.first } ?: 0

    fun drawableOf(event:Event,day:Boolean):Int = drawableOf(StampArt.sceneOf(event),day)

    /** Keeps at most two decoded scene bitmaps in memory. */
    private val cache=object:LruCache<String,Bitmap>(2) {}
    /** Pre-composited (ground + picture + fade + top scrim) GPU strips shared across tabs and home so SceneView draws one bitmap with zero gradients per frame. */
    private val bakedCache=object:LruCache<String,Bitmap>(4) {}
    private val bakedLock=Any()

    /** Crop spec (TT table in du-man.html): center (x, y) and visible width fraction k, all measured relative to image width = 1. */
    internal data class Crop(val cx:Float,val cy:Float,val frac:Float)
    internal val CROPS=mapOf(
        StampArt.Scene.HILLS to Crop(0.36f,0.62f,0.50f),
        StampArt.Scene.SEA to Crop(0.45f,0.80f,0.50f),
        StampArt.Scene.TRIP to Crop(0.68f,1.02f,0.50f),
        StampArt.Scene.BIRTHDAY to Crop(0.50f,1.07f,0.42f),
        StampArt.Scene.WEDDING to Crop(0.55f,0.86f,0.50f),
        StampArt.Scene.LOVE to Crop(0.60f,0.88f,0.55f),
        StampArt.Scene.TET to Crop(0.60f,0.85f,0.60f),
        StampArt.Scene.EXAM to Crop(0.50f,0.85f,0.50f),
        StampArt.Scene.GRADUATION to Crop(0.50f,0.80f,0.50f),
        StampArt.Scene.HOME to Crop(0.50f,0.85f,0.45f),
        StampArt.Scene.CHRISTMAS to Crop(0.50f,0.80f,0.50f),
        StampArt.Scene.LANTERN to Crop(0.50f,0.60f,0.55f),
        StampArt.Scene.SUMMIT to Crop(0.50f,0.70f,0.50f),
        StampArt.Scene.BABY to Crop(0.50f,0.80f,0.60f),
        StampArt.Scene.LOTUS to Crop(0.50f,0.95f,0.50f),
        StampArt.Scene.FESTIVAL to Crop(0.50f,0.60f,0.60f)
    )

    /** Pre-cropped square thumbnails keyed by scene/photo + mode + px size so scrolling rows never re-decode full artwork. */
    private val thumbCache=object:LruCache<String,Bitmap>(48) {}
    private val thumbLock=Any()
    internal val thumbDecodes=ConcurrentHashMap<String,AtomicInteger>()

    fun clearCache() {
        cache.evictAll()
        bakedCache.evictAll()
        thumbCache.evictAll()
        thumbDecodes.clear()
    }

    /** Vertical hero offset in dp matching du-man.html S.nha(): BIRTHDAY shifts higher (-120) so the cake stays above the digits. */
    fun homeOffsetDp(context:Context,event:Event):Float =
        if(!hasCustomPhoto(context,event) && StampArt.sceneOf(event)==StampArt.Scene.BIRTHDAY) -120f else -46f

    /** True when [event] has a readable custom photo enabled as its scene. */
    fun hasCustomPhoto(context:Context,event:Event):Boolean =
        event.photoEnabled && event.photoFile.isNotBlank() && PhotoStorage.file(context,event.photoFile)?.exists()==true

    /** True when [event] uses a picture (custom photo or one of the 16 scenes) rather than the fallback sky. */
    fun hasPicture(context:Context,event:Event):Boolean =
        hasCustomPhoto(context,event) || drawableOf(event,false)!=0

    fun thumbKey(context:Context,event:Event,day:Boolean,sizePx:Int):String {
        if(event.photoEnabled && event.photoFile.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photoFile)?.takeIf { it.exists() }
            if(file!=null) return photoThumbKey(file.absolutePath,sizePx,sizePx)
        }
        return sceneThumbKey(StampArt.sceneOf(event),day,sizePx,sizePx)
    }

    fun photoThumbKey(path:String,widthPx:Int,heightPx:Int):String =
        "photo:$path:${widthPx}x${heightPx}"

    fun sceneThumbKey(scene:StampArt.Scene,day:Boolean,sizePx:Int):String =
        sceneThumbKey(scene,day,sizePx,sizePx)

    fun sceneThumbKey(scene:StampArt.Scene,day:Boolean,widthPx:Int,heightPx:Int):String =
        if(scene==StampArt.Scene.DAY) "day:$day:${widthPx}x${heightPx}" else "scene:${scene.name}:$day:${widthPx}x${heightPx}"

    internal fun cachedThumb(key:String):Bitmap? =
        thumbCache.get(key)?.takeIf { !it.isRecycled }

    private fun countThumbDecode(key:String) {
        thumbDecodes.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
    }

    /** Loads or creates a square [sizePx] thumbnail for [event], caching by scene/photo + mode + size. */
    fun loadThumb(context:Context,event:Event,day:Boolean,sizePx:Int):Bitmap? {
        val px=sizePx.coerceAtLeast(1)
        if(event.photoEnabled && event.photoFile.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photoFile)?.takeIf { it.exists() }
            if(file!=null) return loadPhotoThumbFile(file.absolutePath,px,px)
        }
        return loadSceneThumb(context,StampArt.sceneOf(event),day,px,px)
    }

    /** Loads or creates a [widthPx]×[heightPx] thumbnail for a user photo file, caching by path + width×height. */
    fun loadPhotoThumb(context:Context,photoFile:String,widthPx:Int,heightPx:Int):Bitmap? {
        if(photoFile.isBlank()) return null
        val file=PhotoStorage.file(context,photoFile)?.takeIf { it.exists() } ?: return null
        return loadPhotoThumbFile(file.absolutePath,widthPx.coerceAtLeast(1),heightPx.coerceAtLeast(1))
    }

    private fun loadPhotoThumbFile(path:String,widthPx:Int,heightPx:Int):Bitmap? {
        val key=photoThumbKey(path,widthPx,heightPx)
        cachedThumb(key)?.let { return it }
        return synchronized(thumbLock) {
            thumbCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
            countThumbDecode(key)
            decodePhotoThumb(path,widthPx,heightPx)?.let { bmp ->
                val ready=V7PosterView.toGpu(bmp)
                ready.prepareToDraw()
                thumbCache.put(key,ready)
                ready
            }
        }
    }

    /** Loads or creates a square [sizePx] thumbnail for [scene] in Night or Day mode. */
    fun loadSceneThumb(context:Context,scene:StampArt.Scene,day:Boolean,sizePx:Int):Bitmap? =
        loadSceneThumb(context,scene,day,sizePx,sizePx)

    /** Loads or creates a [widthPx]×[heightPx] thumbnail for [scene] in Night or Day mode, keyed by both dimensions. */
    fun loadSceneThumb(context:Context,scene:StampArt.Scene,day:Boolean,widthPx:Int,heightPx:Int):Bitmap? {
        val wPx=widthPx.coerceAtLeast(1);val hPx=heightPx.coerceAtLeast(1)
        val key=sceneThumbKey(scene,day,wPx,hPx)
        cachedThumb(key)?.let { return it }
        return synchronized(thumbLock) {
            thumbCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
            countThumbDecode(key)
            val built=if(scene==StampArt.Scene.DAY) {
                renderDayThumb(day,wPx,hPx)
            } else {
                val resId=drawableOf(scene,day)
                val crop=CROPS[scene] ?: Crop(0.5f,0.75f,0.5f)
                if(resId==0) renderDayThumb(day,wPx,hPx) else decodeSceneThumb(context,resId,crop,wPx,hPx)
            }
            built?.let { bmp ->
                val ready=V7PosterView.toGpu(bmp)
                ready.prepareToDraw()
                thumbCache.put(key,ready)
                ready
            }
        }
    }

    private fun decodeSceneThumb(context:Context,resId:Int,crop:Crop,widthPx:Int,heightPx:Int):Bitmap? {
        // Reuse the full-size hero cache if already decoded in memory; otherwise downsample with inSampleSize.
        val cachedFull=cache.get("res:$resId:false")?.takeIf { !it.isRecycled }
            ?: cache.get("res:$resId:true")?.takeIf { !it.isRecycled }
        val src:Bitmap
        val recycleSrc:Boolean
        if(cachedFull!=null) {
            src=cachedFull
            recycleSrc=false
        } else {
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true;inScaled=false }
            BitmapFactory.decodeResource(context.resources,resId,bounds)
            if(bounds.outWidth<=0 || bounds.outHeight<=0) return null
            val cropW=bounds.outWidth*crop.frac
            val cropH=cropW*heightPx/widthPx.toFloat()
            var sample=1
            while(cropW/(sample*2f)>=widthPx && cropH/(sample*2f)>=heightPx) sample*=2
            src=BitmapFactory.decodeResource(context.resources,resId,BitmapFactory.Options().apply {
                inScaled=false
                inSampleSize=sample
            }) ?: return null
            recycleSrc=true
        }
        return try {
            cropIntoRect(src,crop,widthPx,heightPx)
        } finally {
            if(recycleSrc) src.recycle()
        }
    }

    private fun cropIntoRect(src:Bitmap,crop:Crop,widthPx:Int,heightPx:Int):Bitmap {
        val sw=src.width.toFloat();val sh=src.height.toFloat()
        val aspect=heightPx.toFloat()/widthPx.toFloat()
        var boxW=(sw*crop.frac).coerceIn(1f,sw)
        var boxH=boxW*aspect
        if(boxH>sh) {
            boxH=sh
            boxW=(boxH/aspect).coerceIn(1f,sw)
        }
        val left=(crop.cx*sw-boxW/2f).coerceIn(0f,(sw-boxW).coerceAtLeast(0f))
        val top=(crop.cy*sw-boxH/2f).coerceIn(0f,(sh-boxH).coerceAtLeast(0f))
        val srcRect=Rect(left.toInt(),top.toInt(),(left+boxW).toInt().coerceAtLeast(left.toInt()+1),(top+boxH).toInt().coerceAtLeast(top.toInt()+1))
        val out=Bitmap.createBitmap(widthPx,heightPx,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        c.drawBitmap(src,srcRect,Rect(0,0,widthPx,heightPx),p)
        return out
    }

    private fun decodePhotoThumb(path:String,widthPx:Int,heightPx:Int):Bitmap? {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(path,bounds)
        if(bounds.outWidth<=0 || bounds.outHeight<=0) return null
        var sample=1
        while(bounds.outWidth/(sample*2)>=widthPx && bounds.outHeight/(sample*2)>=heightPx) sample*=2
        val src=BitmapFactory.decodeFile(path,BitmapFactory.Options().apply { inSampleSize=sample }) ?: return null
        return try {
            val aspect=heightPx.toFloat()/widthPx.toFloat()
            val sw=src.width.toFloat();val sh=src.height.toFloat()
            val cropW=if(sh/sw>=aspect) sw else sh/aspect
            val cropH=cropW*aspect
            val l=((sw-cropW)/2f).toInt().coerceAtLeast(0)
            val t=((sh-cropH)/2f).toInt().coerceAtLeast(0)
            val out=Bitmap.createBitmap(widthPx,heightPx,Bitmap.Config.ARGB_8888)
            val c=Canvas(out)
            val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            c.drawBitmap(src,Rect(l,t,(l+cropW).toInt().coerceAtLeast(l+1),(t+cropH).toInt().coerceAtLeast(t+1)),Rect(0,0,widthPx,heightPx),p)
            out
        } finally {
            src.recycle()
        }
    }

    /** Small eclipse (Night) or sun (Day) tile for [StampArt.Scene.DAY] events without a custom photo. */
    private fun renderDayThumb(day:Boolean,widthPx:Int,heightPx:Int):Bitmap {
        val out=Bitmap.createBitmap(widthPx,heightPx,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        val w=widthPx.toFloat();val h=heightPx.toFloat()
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        p.shader=if(day) LinearGradient(
            0f,0f,0f,h,
            intArrayOf(0xFF5F86EA.toInt(),0xFFA9C1F5.toInt(),0xFFF7DCAE.toInt(),0xFFF4F0E8.toInt()),
            floatArrayOf(0f,0.42f,0.78f,1f),
            Shader.TileMode.CLAMP
        ) else LinearGradient(
            0f,0f,0f,h,
            intArrayOf(0xFF0A0F2C.toInt(),0xFF1D37A8.toInt(),0xFF3A63F0.toInt(),0xFFB04A34.toInt(),0xFF0F152B.toInt()),
            floatArrayOf(0f,0.32f,0.54f,0.80f,1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f,0f,w,h,p)
        val cx=w*0.50f;val cy=h*0.48f;val r=minOf(w,h)*0.24f
        if(day) {
            p.shader=RadialGradient(cx,cy,r*1.9f,intArrayOf(0xFFFFFDF4.toInt(),0xFFFFF2CF.toInt(),0x99FFE6AE.toInt(),0x00FFE6AE),floatArrayOf(0f,0.48f,0.72f,1f),Shader.TileMode.CLAMP)
            c.drawCircle(cx,cy,r*1.9f,p)
        } else {
            p.shader=RadialGradient(cx,cy,r*1.85f,intArrayOf(0xFF05060A.toInt(),0xFFFFE9CF.toInt(),0x99FF9A5C.toInt(),0x00FF9A5C),floatArrayOf(0.52f,0.56f,0.70f,1f),Shader.TileMode.CLAMP)
            c.drawCircle(cx,cy,r*1.85f,p)
        }
        return out
    }

    /** Synchronous decode for background lanes and tests. Uses [BitmapFactory.Options.inSampleSize]=2 on [DeviceTier.low]. */
    fun load(context:Context,event:Event,day:Boolean):Bitmap? {
        val low=DeviceTier.low
        if(event.photoEnabled && event.photoFile.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photoFile)?.takeIf { it.exists() }
            if(file!=null) {
                val key="photo:${file.absolutePath}:$low"
                cache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
                val decoded=decodePhoto(file.absolutePath,low)
                if(decoded!=null) {
                    decoded.prepareToDraw()
                    cache.put(key,decoded)
                    return decoded
                }
            }
        }
        val resId=drawableOf(event,day)
        if(resId==0) return null
        return loadResource(context,resId,low)
    }

    internal fun loadResource(context:Context,resId:Int,low:Boolean=DeviceTier.low):Bitmap? {
        if(resId==0) return null
        val key="res:$resId:$low"
        cache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        val opts=BitmapFactory.Options().apply {
            inScaled=false
            if(low) inSampleSize=2
        }
        val decoded=BitmapFactory.decodeResource(context.resources,resId,opts) ?: return null
        decoded.prepareToDraw()
        cache.put(key,decoded)
        return decoded
    }

    private fun decodePhoto(path:String,low:Boolean):Bitmap? {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(path,bounds)
        if(bounds.outWidth<=0 || bounds.outHeight<=0) return null
        val cap=if(low) 640 else 1200
        var sample=1
        while(maxOf(bounds.outWidth,bounds.outHeight)/sample>cap) sample*=2
        if(low && sample<2) sample=2
        return BitmapFactory.decodeFile(path,BitmapFactory.Options().apply { inSampleSize=sample })
    }

    /** Decodes the scene off the UI thread via [ArtworkQueue] and delivers it to [onReady] on the main thread. */
    fun loadAsync(view:View,event:Event,day:Boolean,onReady:(Bitmap?)->Unit) {
        val app=view.context.applicationContext
        ArtworkQueue.render(view,{ load(app,event,day) },onReady)
    }

    internal fun bakedKey(context:Context,event:Event,day:Boolean,widthPx:Int,density:Float,offsetDp:Float,fadeStartDp:Float,fadeEndDp:Float):String? {
        val srcKey=if(event.photoEnabled && event.photoFile.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photoFile)?.takeIf { it.exists() }
            if(file!=null) "photo:${file.absolutePath}" else null
        } else null
        val idKey=srcKey ?: drawableOf(event,day).takeIf { it!=0 }?.let { "res:$it" } ?: return null
        val capW=if(DeviceTier.low) 480 else 720
        val targetW=minOf(widthPx.coerceAtLeast(1),capW)
        val scale=targetW/widthPx.coerceAtLeast(1).toFloat()
        val targetH=kotlin.math.ceil((fadeEndDp*density*scale).coerceAtLeast(1f)).toInt().coerceAtLeast(1)
        return "$idKey:$day:${offsetDp.toInt()}:${fadeStartDp.toInt()}:${fadeEndDp.toInt()}:$targetW:$targetH"
    }

    internal fun cachedBaked(key:String):Bitmap? =
        bakedCache.get(key)?.takeIf { !it.isRecycled }

    /**
     * Pre-composites ground + scaled scene + bottom fade + top scrim into a single GPU bitmap
     * capped at 720 px wide and [fadeEndDp] tall, eliminating per-frame gradient overdraw and
     * software-bitmap uploads across Home, DayActivity, and the three tabs.
     */
    private fun decodeFresh(context:Context,event:Event,day:Boolean,low:Boolean):Pair<Bitmap,Boolean>? {
        if(event.photoEnabled && event.photoFile.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photoFile)?.takeIf { it.exists() }
            if(file!=null) {
                val key="photo:${file.absolutePath}:$low"
                cache.get(key)?.takeIf { !it.isRecycled }?.let { return it to false }
                val decoded=decodePhoto(file.absolutePath,low) ?: return null
                return decoded to true
            }
        }
        val resId=drawableOf(event,day)
        if(resId==0) return null
        val key="res:$resId:$low"
        cache.get(key)?.takeIf { !it.isRecycled }?.let { return it to false }
        val opts=BitmapFactory.Options().apply {
            inScaled=false
            if(low) inSampleSize=2
        }
        val decoded=BitmapFactory.decodeResource(context.resources,resId,opts) ?: return null
        return decoded to true
    }

    fun loadBaked(context:Context,event:Event,day:Boolean,widthPx:Int,density:Float,offsetDp:Float,fadeStartDp:Float,fadeEndDp:Float):Bitmap? {
        val key=bakedKey(context,event,day,widthPx,density,offsetDp,fadeStartDp,fadeEndDp) ?: return null
        cachedBaked(key)?.let { return it }
        return synchronized(bakedLock) {
            cachedBaked(key)?.let { return it }
            val (src,recycleSrc)=decodeFresh(context,event,day,DeviceTier.low) ?: return null
            val out=try {
                val capW=if(DeviceTier.low) 480 else 720
                val w=widthPx.coerceAtLeast(1).toFloat()
                val targetW=minOf(widthPx.coerceAtLeast(1),capW)
                val scale=targetW/w
                val fadeStartPx=fadeStartDp*density*scale
                val fadeEndPx=(fadeEndDp*density*scale).coerceAtLeast(1f)
                val targetH=kotlin.math.ceil(fadeEndPx).toInt().coerceAtLeast(1)
                val bmp=Bitmap.createBitmap(targetW,targetH,Bitmap.Config.ARGB_8888)
                val c=Canvas(bmp)
                val ground=ground(day)
                val rgb=ground and 0x00FFFFFF
                c.drawColor(ground)
                val top=offsetDp*density*scale
                val naturalH=targetW*src.height.toFloat()/src.width.toFloat()
                val dst=RectF()
                if(top+naturalH>=fadeEndPx) {
                    dst.set(0f,top,targetW.toFloat(),top+naturalH)
                } else {
                    val drawTop=minOf(0f,top)
                    val needH=(fadeEndPx-drawTop).coerceAtLeast(1f)
                    val drawW=needH*src.width.toFloat()/src.height.toFloat()
                    val left=(targetW-drawW)/2f
                    dst.set(left,drawTop,left+drawW,drawTop+needH)
                }
                val bmpPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                c.drawBitmap(src,null,dst,bmpPaint)
                if(fadeEndPx>fadeStartPx) {
                    val fadePaint=Paint(Paint.DITHER_FLAG).apply {
                        style=Paint.Style.FILL
                        shader=LinearGradient(0f,fadeStartPx,0f,fadeEndPx,intArrayOf(rgb,rgb or 0xB8000000.toInt(),ground),floatArrayOf(0f,0.5f,1f),Shader.TileMode.CLAMP)
                    }
                    c.drawRect(0f,fadeStartPx,targetW.toFloat(),targetH.toFloat(),fadePaint)
                }
                val scrimPx=96f*density*scale
                val scrimPaint=Paint(Paint.DITHER_FLAG).apply {
                    style=Paint.Style.FILL
                    shader=LinearGradient(
                        0f,0f,0f,scrimPx,
                        if(day) intArrayOf(0xA6F4F0E8.toInt(),0x80F4F0E8.toInt(),0x00F4F0E8)
                        else intArrayOf(0xC40F152B.toInt(),0x8C0F152B.toInt(),0x000F152B),
                        floatArrayOf(0f,38f/96f,1f),
                        Shader.TileMode.CLAMP
                    )
                }
                c.drawRect(0f,0f,targetW.toFloat(),scrimPx,scrimPaint)
                bmp
            } finally {
                if(recycleSrc) src.recycle()
            }
            val ready=V7PosterView.toGpu(out)
            bakedCache.put(key,ready)
            ready
        }
    }

    /** Q-260: on a widget every day has a picture. A name that says nothing gets one of four quiet places, always the same one. */
    fun pictured(event:Event):Event = if(event.photoFile.isNotBlank() && event.photoEnabled || drawableOf(StampArt.sceneOf(event),true)!=0) event
        else event.copy(photo=Event.SCENE_PREFIX+PLAIN[Math.floorMod(event.title.trim().hashCode(),PLAIN.size)].name)
    private val PLAIN=listOf(StampArt.Scene.HILLS,StampArt.Scene.SEA,StampArt.Scene.SUMMIT,StampArt.Scene.TRIP)

    /**
     * Q-255/Q-257: draws [event]'s scene (custom photo or bundled scene via [CROPS]) into [dst]
     * on a widget canvas (always called off the UI thread). Decodes at a bounded [inSampleSize]
     * and recycles any temporary bitmap immediately so widget memory stays small.
     * Returns false when [event] has no picture ([StampArt.Scene.DAY]) or [context] is null.
     */
    fun drawWidgetScene(
        context:Context?,
        canvas:Canvas,
        event:Event,
        day:Boolean,
        dst:RectF,
        focusY:Float,
        zoom:Float=1f,
        radius:Float=0f,
        pixelScale:Float=2f
    ):Boolean {
        if(context==null || dst.width()<=0f || dst.height()<=0f) return false
        val needW=(dst.width()*pixelScale).toInt().coerceAtLeast(1)
        val needH=(dst.height()*pixelScale).toInt().coerceAtLeast(1)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        fun clipToDst() {
            if(radius>0f) canvas.clipPath(Path().apply { addRoundRect(dst,radius,radius,Path.Direction.CW) })
            else canvas.clipRect(dst)
        }
        // 1. Custom photo enabled on the event.
        if(event.photoEnabled && event.photoFile.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photoFile)?.takeIf { it.exists() }
            if(file!=null) {
                val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                BitmapFactory.decodeFile(file.absolutePath,bounds)
                if(bounds.outWidth>0 && bounds.outHeight>0) {
                    var sample=1
                    while(bounds.outWidth/(sample*2)>=needW && bounds.outHeight/(sample*2)>=needH) sample*=2
                    val src=BitmapFactory.decodeFile(file.absolutePath,BitmapFactory.Options().apply { inSampleSize=sample })
                    if(src!=null) {
                        try {
                            val sw=src.width.toFloat();val sh=src.height.toFloat()
                            val scale=maxOf(dst.width()/sw,dst.height()/sh)
                            val dw=sw*scale;val dh=sh*scale
                            val left=dst.left-(dw-dst.width())/2f
                            val top=dst.top-(dh-dst.height())*focusY.coerceIn(0f,1f)
                            canvas.save();clipToDst()
                            canvas.drawBitmap(src,null,RectF(left,top,left+dw,top+dh),paint)
                            canvas.restore()
                            return true
                        } finally { src.recycle() }
                    }
                }
            }
        }
        // 2. Bundled scene (16 scenes, same artwork as the app).
        val scene=StampArt.sceneOf(event)
        val resId=drawableOf(scene,day)
        if(resId==0) return false
        val crop=CROPS[scene] ?: Crop(0.5f,0.75f,0.5f)
        val cachedFull=cache.get("res:$resId:false")?.takeIf { !it.isRecycled }
            ?: cache.get("res:$resId:true")?.takeIf { !it.isRecycled }
        val src:Bitmap
        val recycleSrc:Boolean
        if(cachedFull!=null) {
            src=cachedFull;recycleSrc=false
        } else {
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true;inScaled=false }
            BitmapFactory.decodeResource(context.resources,resId,bounds)
            if(bounds.outWidth<=0 || bounds.outHeight<=0) return false
            val targetSrcW=(needW/crop.frac).toInt().coerceAtLeast(needW)
            var sample=1
            while(bounds.outWidth/(sample*2)>=targetSrcW && bounds.outHeight/(sample*2)>=needH) sample*=2
            if(DeviceTier.low && sample<2) sample=2
            src=BitmapFactory.decodeResource(context.resources,resId,BitmapFactory.Options().apply {
                inScaled=false;inSampleSize=sample
            }) ?: return false
            recycleSrc=true
        }
        return try {
            val ratio=src.height.toFloat()/src.width.toFloat().coerceAtLeast(1f)
            val w=dst.width();val h=dst.height()
            val drawW=maxOf(w,h/ratio,minOf(w/crop.frac,h/0.9f)*zoom)
            val drawH=drawW*ratio
            val offX=(crop.cx*drawW-w/2f).coerceIn(0f,(drawW-w).coerceAtLeast(0f))
            val offY=(crop.cy*drawW-h*focusY).coerceIn(0f,(drawH-h).coerceAtLeast(0f))
            canvas.save();clipToDst()
            canvas.drawBitmap(src,null,RectF(dst.left-offX,dst.top-offY,dst.left-offX+drawW,dst.top-offY+drawH),paint)
            canvas.restore()
            true
        } finally { if(recycleSrc) src.recycle() }
    }

    /** Draws a rounded square thumbnail for a widget list row using [drawWidgetScene] or the fallback day sky. */
    fun drawWidgetThumb(context:Context?,canvas:Canvas,event:Event,day:Boolean,dst:RectF,radius:Float,pixelScale:Float=2f) {
        if(drawWidgetScene(context,canvas,event,day,dst,focusY=0.5f,zoom=1f,radius=radius,pixelScale=pixelScale)) return
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(dst,radius,radius,Path.Direction.CW) })
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        p.shader=if(day) LinearGradient(
            dst.left,dst.top,dst.left,dst.bottom,
            intArrayOf(0xFF5F86EA.toInt(),0xFFA9C1F5.toInt(),0xFFF7DCAE.toInt(),0xFFF4F0E8.toInt()),
            floatArrayOf(0f,0.42f,0.78f,1f),Shader.TileMode.CLAMP
        ) else LinearGradient(
            dst.left,dst.top,dst.left,dst.bottom,
            intArrayOf(0xFF0A0F2C.toInt(),0xFF1D37A8.toInt(),0xFF3A63F0.toInt(),0xFFB04A34.toInt(),0xFF0F152B.toInt()),
            floatArrayOf(0f,0.32f,0.54f,0.80f,1f),Shader.TileMode.CLAMP
        )
        canvas.drawRect(dst,p)
        val cx=dst.centerX();val cy=dst.top+dst.height()*0.48f;val r=minOf(dst.width(),dst.height())*0.24f
        p.shader=if(day) RadialGradient(cx,cy,r*1.9f,intArrayOf(0xFFFFFDF4.toInt(),0xFFFFF2CF.toInt(),0x99FFE6AE.toInt(),0x00FFE6AE),floatArrayOf(0f,0.48f,0.72f,1f),Shader.TileMode.CLAMP)
        else RadialGradient(cx,cy,r*1.85f,intArrayOf(0xFF05060A.toInt(),0xFFFFE9CF.toInt(),0x99FF9A5C.toInt(),0x00FF9A5C),floatArrayOf(0.52f,0.56f,0.70f,1f),Shader.TileMode.CLAMP)
        canvas.drawCircle(cx,cy,r*1.9f,p)
        canvas.restore()
    }
}

/**
 * Q-254: paints a full-width scene shifted vertically by [offsetDp], fading into the page ground
 * (#0F152B Night/Rain or #F4F0E8 Day) between [fadeStartDp] and [fadeEndDp], plus a 96 dp top scrim
 * for the status bar (matching sc() in du-man.html). No blur, zero allocations in [onDraw].
 */
internal class SceneView(
    context:Context,
    private var day:Boolean,
    offsetDp:Float=-120f,
    fadeStartDp:Float=230f,
    fadeEndDp:Float=470f
):View(context) {
    private val density=resources.displayMetrics.density
    private val bitmapPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val groundPaint=Paint().apply { style=Paint.Style.FILL }
    private val fadePaint=Paint(Paint.DITHER_FLAG).apply { style=Paint.Style.FILL }
    private val topScrimPaint=Paint(Paint.DITHER_FLAG).apply { style=Paint.Style.FILL }
    private val dstRect=RectF()
    private val bakedRect=RectF()
    private val clipBounds=Rect()

    var offsetDp:Float=offsetDp
        set(value) { if(field!=value) { field=value;updateDstRect();rebindBaked();invalidate() } }
    var fadeStartDp:Float=fadeStartDp
        set(value) { if(field!=value) { field=value;rebuildShaders();rebindBaked();invalidate() } }
    var fadeEndDp:Float=fadeEndDp
        set(value) { if(field!=value) { field=value;rebuildShaders();updateDstRect();rebindBaked();invalidate() } }

    /** When false, leaves the area above [fadeStartDp] transparent so a fallback [V7PosterView] behind shows through. */
    var drawGroundWhenEmpty:Boolean=true
        set(value) { if(field!=value) { field=value;invalidate() } }

    /** When true, fades in an asynchronously baked scene strip instead of popping in abruptly (Q-258 #6). */
    var crossFadeOnLoad:Boolean=false
    internal val hasBaked:Boolean get()=baked?.isRecycled==false
    internal var picture:Bitmap?=null
        private set
    private var baked:Bitmap?=null
    private var bakedAlpha=255
    private var fadeAnim:android.animation.ValueAnimator?=null
    private var boundEvent:Event?=null
    private var boundKey:String=""
    private var fadeStartPx=0f
    private var fadeEndPx=0f
    private var topScrimPx=0f
    private var shaderDay=day
    private var shaderStart=-1f
    private var shaderEnd=-1f

    init {
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
        rebuildShaders()
    }

    fun setBitmap(bmp:Bitmap?,day:Boolean=this.day) {
        ArtworkQueue.cancel(this)
        val dayChanged=this.day!=day
        this.day=day
        boundEvent=null;boundKey="";baked=null
        picture=bmp
        if(dayChanged) rebuildShaders()
        updateDstRect()
        invalidate()
    }

    fun bind(event:Event,day:Boolean) {
        val dayChanged=this.day!=day
        this.day=day
        if(dayChanged) rebuildShaders()
        val hasPic=SceneArt.hasPicture(context,event)
        drawGroundWhenEmpty=hasPic
        if(!hasPic) {
            ArtworkQueue.cancel(this)
            boundEvent=null;boundKey="";baked=null;picture=null
            invalidate()
            return
        }
        boundEvent=event
        picture=null
        rebindBaked()
    }

    private fun rebindBaked() {
        val ev=boundEvent ?: return
        val w=if(width>0) width else resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val key=SceneArt.bakedKey(context,ev,day,w,density,offsetDp,fadeStartDp,fadeEndDp) ?: return
        if(key==boundKey && baked?.isRecycled==false) return
        boundKey=key
        ArtworkQueue.cancel(this)
        SceneArt.cachedBaked(key)?.let {
            fadeAnim?.cancel();fadeAnim=null
            baked=it;bakedAlpha=255
            bakedRect.set(0f,0f,width.toFloat().coerceAtLeast(w.toFloat()),fadeEndPx)
            invalidate()
            return
        }
        val app=context.applicationContext
        val d=day;val off=offsetDp;val f0=fadeStartDp;val f1=fadeEndDp
        ArtworkQueue.render(this,{ SceneArt.loadBaked(app,ev,d,w,density,off,f0,f1) }) { bmp ->
            if(boundKey==key) {
                fadeAnim?.cancel();fadeAnim=null
                baked=bmp
                if(bmp==null) drawGroundWhenEmpty=false
                bakedRect.set(0f,0f,width.toFloat().coerceAtLeast(w.toFloat()),fadeEndPx)
                val fadeMs=if(crossFadeOnLoad && bmp!=null) ReferenceUi.motion(180L) else 0L
                if(fadeMs==0L) {
                    bakedAlpha=255
                    invalidate()
                } else {
                    bakedAlpha=0
                    fadeAnim=android.animation.ValueAnimator.ofInt(0,255).apply {
                        duration=fadeMs;interpolator=ReferenceUi.EASE_OUT
                        addUpdateListener { bakedAlpha=it.animatedValue as Int;invalidate() }
                        start()
                    }
                }
            }
        }
    }

    override fun onDetachedFromWindow() {
        ArtworkQueue.cancel(this)
        fadeAnim?.cancel();fadeAnim=null
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        if(shaderDay!=day || shaderStart!=fadeStartDp || shaderEnd!=fadeEndDp) rebuildShaders()
        updateDstRect()
        if(w>0) {
            bakedRect.set(0f,0f,w.toFloat(),fadeEndPx)
            if(w!=oldw) rebindBaked()
        }
    }

    private fun rebuildShaders() {
        shaderDay=day;shaderStart=fadeStartDp;shaderEnd=fadeEndDp
        val ground=SceneArt.ground(day)
        val rgb=ground and 0x00FFFFFF
        groundPaint.color=ground
        fadeStartPx=fadeStartDp*density
        fadeEndPx=fadeEndDp*density
        topScrimPx=96f*density
        // Matches sc(): transparent at f0, 72% (0xB8) at midpoint, 100% at f1.
        fadePaint.shader=if(fadeEndPx>fadeStartPx) LinearGradient(
            0f,fadeStartPx,0f,fadeEndPx,
            intArrayOf(rgb,rgb or 0xB8000000.toInt(),ground),
            floatArrayOf(0f,0.5f,1f),
            Shader.TileMode.CLAMP
        ) else null
        topScrimPaint.shader=LinearGradient(
            0f,0f,0f,topScrimPx,
            if(day) intArrayOf(0xA6F4F0E8.toInt(),0x80F4F0E8.toInt(),0x00F4F0E8)
            else intArrayOf(0xC40F152B.toInt(),0x8C0F152B.toInt(),0x000F152B),
            floatArrayOf(0f,38f/96f,1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun updateDstRect() {
        val bmp=picture ?: return
        val w=width.toFloat()
        if(w<=0f || bmp.width<=0 || bmp.height<=0) return
        val top=offsetDp*density
        val naturalH=w*bmp.height.toFloat()/bmp.width.toFloat()
        val minBottom=fadeEndPx
        if(top+naturalH>=minBottom) {
            dstRect.set(0f,top,w,top+naturalH)
        } else {
            // Wide custom photo: scale up so it fills down to fadeEnd without leaving a hard bottom edge.
            val drawTop=minOf(0f,top)
            val needH=(minBottom-drawTop).coerceAtLeast(1f)
            val drawW=needH*bmp.width.toFloat()/bmp.height.toFloat()
            val left=(w-drawW)/2f
            dstRect.set(left,drawTop,left+drawW,drawTop+needH)
        }
    }

    override fun onDraw(canvas:Canvas) {
        val w=width.toFloat()
        val h=height.toFloat()
        if(w<=0f || h<=0f) return
        // Fast path for bottom-bar glass backdrop passes or scrolled-past regions: below fadeEndPx is flat ground only.
        if(canvas.getClipBounds(clipBounds) && clipBounds.top>=fadeEndPx) {
            canvas.drawRect(clipBounds.left.toFloat(),clipBounds.top.toFloat(),clipBounds.right.toFloat(),clipBounds.bottom.toFloat(),groundPaint)
            return
        }
        val strip=baked?.takeIf { !it.isRecycled }
        if(strip!=null) {
            bakedRect.set(0f,0f,w,fadeEndPx)
            if(bakedAlpha<255) canvas.drawRect(0f,0f,w,fadeEndPx,groundPaint)
            bitmapPaint.alpha=bakedAlpha
            canvas.drawBitmap(strip,null,bakedRect,bitmapPaint)
            bitmapPaint.alpha=255
            if(h>fadeEndPx) canvas.drawRect(0f,fadeEndPx,w,h,groundPaint)
            return
        }
        val bmp=picture?.takeIf { !it.isRecycled }
        if(bmp!=null) {
            canvas.drawRect(0f,0f,w,h,groundPaint)
            if(!dstRect.isEmpty) canvas.drawBitmap(bmp,null,dstRect,bitmapPaint)
            if(fadePaint.shader!=null) canvas.drawRect(0f,fadeStartPx,w,fadeEndPx,fadePaint)
            if(h>fadeEndPx) canvas.drawRect(0f,fadeEndPx,w,h,groundPaint)
            canvas.drawRect(0f,0f,w,topScrimPx,topScrimPaint)
        } else {
            if(drawGroundWhenEmpty) {
                canvas.drawRect(0f,0f,w,h,groundPaint)
            } else {
                if(fadePaint.shader!=null) canvas.drawRect(0f,fadeStartPx,w,fadeEndPx,fadePaint)
                if(h>fadeEndPx) canvas.drawRect(0f,fadeEndPx,w,h,groundPaint)
            }
        }
    }
}

/**
 * 52 dp rounded square scene thumbnail (R_TILE) used in home event rows and empty-state picks.
 * Decodes off the UI thread via [ArtworkQueue] and reuses [SceneArt.thumbCache].
 */
internal class SceneThumbView(
    context:Context,
    sizeDp:Float=52f,
    radiusDp:Float=ReferenceUi.R_TILE
):View(context) {
    private val sizePx=ReferenceUi.dp(context,sizeDp).coerceAtLeast(1)
    private val radiusPx=ReferenceUi.dp(context,radiusDp).toFloat()
    private val bitmapPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val placeholderPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    private val dst=Rect()
    private val clipPath=Path()
    internal var bitmap:Bitmap?=null
        private set
    private var boundKey:String=""
    internal val boundCacheKey:String get()=boundKey

    init {
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
        outlineProvider=object:ViewOutlineProvider() {
            override fun getOutline(view:View,outline:Outline) {
                outline.setRoundRect(0,0,view.width,view.height,radiusPx)
            }
        }
        clipToOutline=true
    }

    fun bind(event:Event,day:Boolean) {
        placeholderPaint.color=if(day) 0x141B1A22 else 0x1AFFFFFF
        val key=SceneArt.thumbKey(context,event,day,sizePx)
        if(key==boundKey && bitmap?.isRecycled==false) return
        boundKey=key
        ArtworkQueue.cancel(this)
        SceneArt.cachedThumb(key)?.let {
            bitmap=it
            invalidate()
            return
        }
        bitmap=null
        invalidate()
        val app=context.applicationContext
        ArtworkQueue.render(this,{ SceneArt.loadThumb(app,event,day,sizePx) }) { bmp ->
            if(boundKey==key) {
                bitmap=bmp
                invalidate()
            }
        }
    }

    fun bindScene(scene:StampArt.Scene,day:Boolean) {
        placeholderPaint.color=if(day) 0x141B1A22 else 0x1AFFFFFF
        val key=SceneArt.sceneThumbKey(scene,day,sizePx)
        if(key==boundKey && bitmap?.isRecycled==false) return
        boundKey=key
        ArtworkQueue.cancel(this)
        SceneArt.cachedThumb(key)?.let {
            bitmap=it
            invalidate()
            return
        }
        bitmap=null
        invalidate()
        val app=context.applicationContext
        ArtworkQueue.render(this,{ SceneArt.loadSceneThumb(app,scene,day,sizePx) }) { bmp ->
            if(boundKey==key) {
                bitmap=bmp
                invalidate()
            }
        }
    }

    override fun onDetachedFromWindow() {
        ArtworkQueue.cancel(this)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        dst.set(0,0,w,h)
        clipPath.reset()
        clipPath.addRoundRect(0f,0f,w.toFloat(),h.toFloat(),radiusPx,radiusPx,Path.Direction.CW)
    }

    override fun onDraw(canvas:Canvas) {
        if(width<=0 || height<=0) return
        val bmp=bitmap?.takeIf { !it.isRecycled }
        // clipToOutline already clips rounded corners on GPU without stencil buffers; keep clipPath only for software canvas/tests.
        val soft=!canvas.isHardwareAccelerated
        if(soft) { canvas.save();canvas.clipPath(clipPath) }
        if(bmp!=null) {
            canvas.drawBitmap(bmp,null,dst,bitmapPaint)
        } else {
            canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),placeholderPaint)
        }
        if(soft) canvas.restore()
    }
}

/**
 * 74×98 dp scene picker tile (c2-5) with R_TILE rounded corners, double selection ring,
 * off-UI-thread decoding via [ArtworkQueue], and lazy loading when scrolled near the viewport.
 */
internal class SceneTileView(
    context:Context,
    private val day:Boolean,
    private val photoSlot:Boolean=false
):View(context) {
    private val d=resources.displayMetrics.density
    private val insetPx=4.5f*d
    private val tileW=(74f*d).toInt().coerceAtLeast(1)
    private val tileH=(98f*d).toInt().coerceAtLeast(1)
    private val radiusPx=ReferenceUi.dp(context,ReferenceUi.R_TILE).toFloat()
    private val bitmapPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    private val strokePaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
    private val imageRect=RectF()
    private val ringRect=RectF()
    private val clipPath=Path()
    private val photoIcon=if(photoSlot) ReferenceUi.tintedLineDrawable(context,R.drawable.ic_line_image,if(day) 0xFF1B1A22.toInt() else 0xFFF2F0EC.toInt()) else null

    internal var bitmap:Bitmap?=null
        private set
    internal var loadRequested:Boolean=false
        private set
    private var targetScene:StampArt.Scene?=null
    private var targetPhotoFile:String=""
    private var boundKey:String=""

    init {
        isClickable=true;isFocusable=true
    }

    fun setScene(scene:StampArt.Scene) {
        val key=SceneArt.sceneThumbKey(scene,day,tileW,tileH)
        if(targetScene==scene && key==boundKey && bitmap?.isRecycled==false) return
        targetScene=scene
        targetPhotoFile=""
        boundKey=key
        ArtworkQueue.cancel(this)
        SceneArt.cachedThumb(key)?.let {
            bitmap=it;loadRequested=true;invalidate();return
        }
        val wasRequested=loadRequested
        bitmap=null
        loadRequested=false
        invalidate()
        if(wasRequested) ensureLoaded()
    }

    fun setPhoto(photoFile:String) {
        val file=if(photoFile.isNotBlank()) PhotoStorage.file(context,photoFile)?.takeIf { it.exists() } else null
        val key=if(file!=null) SceneArt.photoThumbKey(file.absolutePath,tileW,tileH) else ""
        if(targetPhotoFile==photoFile && key==boundKey && (key.isEmpty() || bitmap?.isRecycled==false)) return
        targetScene=null
        targetPhotoFile=photoFile
        boundKey=key
        ArtworkQueue.cancel(this)
        if(key.isEmpty()) {
            bitmap=null;loadRequested=false;invalidate();return
        }
        SceneArt.cachedThumb(key)?.let {
            bitmap=it;loadRequested=true;invalidate();return
        }
        val wasRequested=loadRequested
        bitmap=null
        loadRequested=false
        invalidate()
        if(wasRequested) ensureLoaded()
    }

    /** Triggers off-UI-thread decoding only once the tile is visible or near the horizontal viewport. */
    fun ensureLoaded() {
        val key=boundKey
        if(key.isEmpty()) return
        if(bitmap?.isRecycled==false) { loadRequested=true;return }
        SceneArt.cachedThumb(key)?.let {
            bitmap=it;loadRequested=true;invalidate();return
        }
        if(loadRequested) return
        loadRequested=true
        val app=context.applicationContext
        val sc=targetScene
        val pf=targetPhotoFile
        val w=tileW;val h=tileH;val isDay=day
        ArtworkQueue.render(this,{
            if(sc!=null) SceneArt.loadSceneThumb(app,sc,isDay,w,h)
            else if(pf.isNotBlank()) SceneArt.loadPhotoThumb(app,pf,w,h)
            else null
        }) { bmp ->
            if(boundKey==key) {
                bitmap=bmp
                invalidate()
            }
        }
    }

    override fun onDetachedFromWindow() {
        ArtworkQueue.cancel(this)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        imageRect.set(insetPx,insetPx,w-insetPx,h-insetPx)
        val ringInset=1.25f*d
        ringRect.set(ringInset,ringInset,w-ringInset,h-ringInset)
        clipPath.reset()
        clipPath.addRoundRect(imageRect,radiusPx,radiusPx,Path.Direction.CW)
    }

    override fun onDraw(canvas:Canvas) {
        if(width<=0 || height<=0) return
        val bmp=bitmap?.takeIf { !it.isRecycled }
        canvas.save()
        canvas.clipPath(clipPath)
        if(bmp!=null) {
            canvas.drawBitmap(bmp,null,imageRect,bitmapPaint)
        } else {
            fillPaint.color=if(photoSlot) (if(day) 0xB8FFFAF0.toInt() else 0x1FFFFFFF) else (if(day) 0x141B1A22 else 0x1AFFFFFF)
            canvas.drawRect(imageRect,fillPaint)
            photoIcon?.let { icon ->
                val s=(22f*d).toInt()
                val l=(imageRect.centerX()-s/2f).toInt()
                val t=(imageRect.centerY()-s/2f).toInt()
                icon.setBounds(l,t,l+s,t+s)
                icon.draw(canvas)
            }
        }
        canvas.restore()

        if(photoSlot && bmp==null && !isSelected) {
            strokePaint.strokeWidth=1f*d
            strokePaint.color=if(day) 0x1C1B1A22 else 0x30FFFFFF
            canvas.drawRoundRect(imageRect,radiusPx,radiusPx,strokePaint)
        }
        if(isSelected) {
            // Double ring matching du-man.html: 2dp ground gap + 2.5dp accent stroke.
            strokePaint.strokeWidth=2.5f*d
            strokePaint.color=ReferenceUi.ACCENT
            canvas.drawRoundRect(ringRect,radiusPx+3.2f*d,radiusPx+3.2f*d,strokePaint)
        }
    }
}

