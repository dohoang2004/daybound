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
        event.photoEnabled && event.photo.isNotBlank() && PhotoStorage.file(context,event.photo)?.exists()==true

    /** True when [event] uses a picture (custom photo or one of the 16 scenes) rather than the fallback sky. */
    fun hasPicture(context:Context,event:Event):Boolean =
        hasCustomPhoto(context,event) || drawableOf(event,false)!=0

    fun thumbKey(context:Context,event:Event,day:Boolean,sizePx:Int):String {
        if(event.photoEnabled && event.photo.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photo)?.takeIf { it.exists() }
            if(file!=null) return "photo:${file.absolutePath}:$sizePx"
        }
        return sceneThumbKey(StampArt.sceneOf(event),day,sizePx)
    }

    fun sceneThumbKey(scene:StampArt.Scene,day:Boolean,sizePx:Int):String =
        if(scene==StampArt.Scene.DAY) "day:$day:$sizePx" else "scene:${scene.name}:$day:$sizePx"

    internal fun cachedThumb(key:String):Bitmap? =
        thumbCache.get(key)?.takeIf { !it.isRecycled }

    private fun countThumbDecode(key:String) {
        thumbDecodes.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
    }

    /** Loads or creates a square [sizePx] thumbnail for [event], caching by scene/photo + mode + size. */
    fun loadThumb(context:Context,event:Event,day:Boolean,sizePx:Int):Bitmap? {
        val px=sizePx.coerceAtLeast(1)
        if(event.photoEnabled && event.photo.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photo)?.takeIf { it.exists() }
            if(file!=null) {
                val key="photo:${file.absolutePath}:$px"
                cachedThumb(key)?.let { return it }
                return synchronized(thumbLock) {
                    thumbCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
                    countThumbDecode(key)
                    decodePhotoThumb(file.absolutePath,px)?.let { bmp ->
                        val ready=V7PosterView.toGpu(bmp)
                        ready.prepareToDraw()
                        thumbCache.put(key,ready)
                        ready
                    }
                }
            }
        }
        return loadSceneThumb(context,StampArt.sceneOf(event),day,px)
    }

    /** Loads or creates a square [sizePx] thumbnail for [scene] in Night or Day mode. */
    fun loadSceneThumb(context:Context,scene:StampArt.Scene,day:Boolean,sizePx:Int):Bitmap? {
        val px=sizePx.coerceAtLeast(1)
        val key=sceneThumbKey(scene,day,px)
        cachedThumb(key)?.let { return it }
        return synchronized(thumbLock) {
            thumbCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
            countThumbDecode(key)
            val built=if(scene==StampArt.Scene.DAY) {
                renderDayThumb(day,px)
            } else {
                val resId=drawableOf(scene,day)
                val crop=CROPS[scene] ?: Crop(0.5f,0.75f,0.5f)
                if(resId==0) renderDayThumb(day,px) else decodeSceneThumb(context,resId,crop,px)
            }
            built?.let { bmp ->
                val ready=V7PosterView.toGpu(bmp)
                ready.prepareToDraw()
                thumbCache.put(key,ready)
                ready
            }
        }
    }

    private fun decodeSceneThumb(context:Context,resId:Int,crop:Crop,sizePx:Int):Bitmap? {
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
            var sample=1
            while(cropW/(sample*2f)>=sizePx) sample*=2
            src=BitmapFactory.decodeResource(context.resources,resId,BitmapFactory.Options().apply {
                inScaled=false
                inSampleSize=sample
            }) ?: return null
            recycleSrc=true
        }
        return try {
            cropIntoSquare(src,crop,sizePx)
        } finally {
            if(recycleSrc) src.recycle()
        }
    }

    private fun cropIntoSquare(src:Bitmap,crop:Crop,sizePx:Int):Bitmap {
        val sw=src.width.toFloat();val sh=src.height.toFloat()
        val box=(sw*crop.frac).coerceIn(1f,minOf(sw,sh))
        val left=(crop.cx*sw-box/2f).coerceIn(0f,(sw-box).coerceAtLeast(0f))
        val top=(crop.cy*sw-box/2f).coerceIn(0f,(sh-box).coerceAtLeast(0f))
        val srcRect=Rect(left.toInt(),top.toInt(),(left+box).toInt().coerceAtLeast(left.toInt()+1),(top+box).toInt().coerceAtLeast(top.toInt()+1))
        val out=Bitmap.createBitmap(sizePx,sizePx,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        c.drawBitmap(src,srcRect,Rect(0,0,sizePx,sizePx),p)
        return out
    }

    private fun decodePhotoThumb(path:String,sizePx:Int):Bitmap? {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(path,bounds)
        if(bounds.outWidth<=0 || bounds.outHeight<=0) return null
        val shortSide=minOf(bounds.outWidth,bounds.outHeight)
        var sample=1
        while(shortSide/(sample*2)>=sizePx) sample*=2
        val src=BitmapFactory.decodeFile(path,BitmapFactory.Options().apply { inSampleSize=sample }) ?: return null
        return try {
            val side=minOf(src.width,src.height)
            val l=(src.width-side)/2
            val t=(src.height-side)/2
            val out=Bitmap.createBitmap(sizePx,sizePx,Bitmap.Config.ARGB_8888)
            val c=Canvas(out)
            val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            c.drawBitmap(src,Rect(l,t,l+side,t+side),Rect(0,0,sizePx,sizePx),p)
            out
        } finally {
            src.recycle()
        }
    }

    /** Small eclipse (Night) or sun (Day) tile for [StampArt.Scene.DAY] events without a custom photo. */
    private fun renderDayThumb(day:Boolean,sizePx:Int):Bitmap {
        val out=Bitmap.createBitmap(sizePx,sizePx,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        val w=sizePx.toFloat()
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        p.shader=if(day) LinearGradient(
            0f,0f,0f,w,
            intArrayOf(0xFF5F86EA.toInt(),0xFFA9C1F5.toInt(),0xFFF7DCAE.toInt(),0xFFF4F0E8.toInt()),
            floatArrayOf(0f,0.42f,0.78f,1f),
            Shader.TileMode.CLAMP
        ) else LinearGradient(
            0f,0f,0f,w,
            intArrayOf(0xFF0A0F2C.toInt(),0xFF1D37A8.toInt(),0xFF3A63F0.toInt(),0xFFB04A34.toInt(),0xFF0F152B.toInt()),
            floatArrayOf(0f,0.32f,0.54f,0.80f,1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f,0f,w,w,p)
        val cx=w*0.50f;val cy=w*0.52f;val r=w*0.24f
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
        if(event.photoEnabled && event.photo.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photo)?.takeIf { it.exists() }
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
        val srcKey=if(event.photoEnabled && event.photo.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photo)?.takeIf { it.exists() }
            if(file!=null) "photo:${file.absolutePath}" else null
        } else null
        val idKey=srcKey ?: drawableOf(event,day).takeIf { it!=0 }?.let { "res:$it" } ?: return null
        val capW=if(DeviceTier.low) 480 else 720
        val targetW=minOf(widthPx.coerceAtLeast(1),capW)
        val scale=targetW/widthPx.coerceAtLeast(1).toFloat()
        val targetH=(fadeEndDp*density*scale).toInt().coerceAtLeast(1)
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
        if(event.photoEnabled && event.photo.isNotBlank()) {
            val file=PhotoStorage.file(context,event.photo)?.takeIf { it.exists() }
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
                    c.drawRect(0f,fadeStartPx,targetW.toFloat(),fadeEndPx,fadePaint)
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

    internal var picture:Bitmap?=null
        private set
    private var baked:Bitmap?=null
    private var boundEvent:Event?=null
    private var boundKey:String=""
    private var fadeStartPx=0f
    private var fadeEndPx=0f
    private var topScrimPx=0f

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
            baked=it
            bakedRect.set(0f,0f,width.toFloat().coerceAtLeast(w.toFloat()),fadeEndPx)
            invalidate()
            return
        }
        val app=context.applicationContext
        val d=day;val off=offsetDp;val f0=fadeStartDp;val f1=fadeEndDp
        ArtworkQueue.render(this,{ SceneArt.loadBaked(app,ev,d,w,density,off,f0,f1) }) { bmp ->
            if(boundKey==key) {
                baked=bmp
                if(bmp==null) drawGroundWhenEmpty=false
                bakedRect.set(0f,0f,width.toFloat().coerceAtLeast(w.toFloat()),fadeEndPx)
                invalidate()
            }
        }
    }

    override fun onDetachedFromWindow() {
        ArtworkQueue.cancel(this)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        rebuildShaders()
        updateDstRect()
        if(w>0) {
            bakedRect.set(0f,0f,w.toFloat(),fadeEndPx)
            if(w!=oldw) rebindBaked()
        }
    }

    private fun rebuildShaders() {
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
            canvas.drawBitmap(strip,null,bakedRect,bitmapPaint)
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

