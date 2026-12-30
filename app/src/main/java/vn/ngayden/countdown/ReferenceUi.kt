package vn.ngayden.countdown

import android.content.res.Configuration
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.time.LocalDate
import java.time.LocalTime

/** Native controls following the supplied reference, shared by every app flow. */
object ReferenceUi {
    private const val DAY_BG=0xFFF4F0E8.toInt()
    /** Saved accent index, or null when never picked. The old "Bình minh" gradient swatch now means the theme's own accent. */
    private var accentChoice:Int?=null
    private val customAccent get()=accentChoice?.takeIf { it!=DAWN_ACCENT_INDEX }?.let { ACCENTS.getOrNull(it)?.second }
    val DEFAULT_ACCENT get()=if(theme==AppTheme.LIGHT) 0xFF2F48D8.toInt() else if(rain) 0xFFCFDAFF.toInt() else 0xFFECE6DA.toInt()
    val ACCENT get()=customAccent ?: DEFAULT_ACCENT
    /** Whichever of black and white can be read on the accent. */
    val ON_ACCENT get()=if(Color.luminance(ACCENT)>.4f) 0xFF111111.toInt() else Color.WHITE
    val ACCENT_GRADIENT:IntArray?=null
    var BACKGROUND=DawnArt.BG; private set
    var CONTROL=DawnArt.CONTROL; private set
    val RED=Color.rgb(255,69,58)
    val DANGER=Color.rgb(196,43,36)
    val GREEN=Color.rgb(52,199,89)
    val ORANGE=Color.rgb(255,159,10)
    val TEXT get()=if(theme==AppTheme.LIGHT) 0xFF1B1A22.toInt() else 0xFFF2F0EC.toInt()
    val MUTED get()=if(theme==AppTheme.LIGHT) 0xFF5F594C.toInt() else 0xFFA6A4AE.toInt()
    var SURFACE=DawnArt.SURFACE; private set
    var GROUP=DawnArt.CARD_BG; private set
    /** Grouped cells drawn on a sheet are one step lighter than the sheet itself. */
    var ELEVATED=DawnArt.CARD_ELEVATED; private set
    var SEPARATOR=DawnArt.CARD_STROKE; private set
    var theme=AppTheme.DAWN; private set
    /** 0..100: more = more opaque glass and stronger blur behind sheets. */
    var glassLevel=55; private set
    internal var appTheme=AppTheme.SYSTEM; private set
    /** Q-140: "Mưa" is the night layout ([theme] stays DAWN) in slate, with rain falling. */
    internal val rain get()=appTheme==AppTheme.RAIN
    internal val selectedAccent get()=accentChoice ?: DAWN_ACCENT_INDEX
    const val DAWN_ACCENT_INDEX=6
    /** The three pale ones are deeper by day, where they are also the colour of words on cream and white. */
    val ACCENTS get()=(theme==AppTheme.LIGHT).let { day -> listOf(tr("Xanh dương") to Color.rgb(10,132,255),tr("Cam") to if(day) Color.rgb(218,94,0) else Color.rgb(255,159,10),
        tr("Xanh lá") to if(day) Color.rgb(26,137,58) else Color.rgb(48,209,88),tr("Tím") to Color.rgb(191,90,242),tr("Hồng") to Color.rgb(255,55,95),
        tr("Xanh ngọc") to if(day) Color.rgb(0,122,163) else Color.rgb(100,210,255),
        tr("Bình minh") to DawnArt.ACCENT_SOLID) }
    internal fun glassSurfaceAlpha(level:Int)=(205+level.coerceIn(0,100)*.45f).toInt()
    internal fun glassBlurRadius(level:Int)=(30+level.coerceIn(0,100)*.7f).toInt()
    internal fun glassGroupAlpha(level:Int)=.10f+level.coerceIn(0,100)*.0012f
    internal fun glassElevatedAlpha(level:Int)=.12f+level.coerceIn(0,100)*.0012f
    internal fun resolveTheme(context:Context,choice:AppTheme):AppTheme {
        val mode=context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return choice.resolve(mode==Configuration.UI_MODE_NIGHT_YES)
    }
    /** Called before any view is built. Keep the stored SYSTEM choice independent of the current mode. */
    fun applyTheme(context:Context) {
        val store=EventStore(context)
        appTheme=store.shownTheme()
        theme=resolveTheme(context,appTheme)
        LiquidGlass.update(store.liquidGlass())
        glassLevel=store.glassLevel()
        // CAT-GIAM #2: the accent is the theme's own (cream at night, ink blue by day); the old app_accent key stays in the store, unread.
        accentChoice=null
        if(theme==AppTheme.LIGHT) {
            BACKGROUND=DAY_BG;SURFACE=Color.WHITE;GROUP=Color.WHITE
            ELEVATED=Color.WHITE;CONTROL=Color.WHITE;SEPARATOR=0x1A1E1914
        } else if(rain) {
            BACKGROUND=0xFF10151F.toInt();SURFACE=0xFF181F2D.toInt();GROUP=0xFF1A2231.toInt()
            ELEVATED=0xFF1E2738.toInt();CONTROL=0xFF263043.toInt();SEPARATOR=0x24CFDAFF
        } else {
            BACKGROUND=DawnArt.BG;SURFACE=DawnArt.SURFACE;GROUP=DawnArt.CARD_BG
            ELEVATED=DawnArt.CARD_ELEVATED;CONTROL=DawnArt.CONTROL;SEPARATOR=DawnArt.CARD_STROKE
        }
    }
    @Suppress("DEPRECATION")
    fun applySystemBars(window:Window?,light:Boolean=theme==AppTheme.LIGHT,barColor:Int=BACKGROUND) {
        if(window==null) return
        window.statusBarColor=barColor
        window.navigationBarColor=barColor
        window.decorView // ensure decorView exists before querying insetsController
        if(Build.VERSION.SDK_INT>=30) {
            val mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if(light) mask else 0,mask)
        } else {
            val lightFlags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val cur=window.decorView.systemUiVisibility
            window.decorView.systemUiVisibility=if(light) cur or lightFlags else cur and lightFlags.inv()
        }
    }
    fun windowBackground():android.graphics.drawable.Drawable =
        if(theme==AppTheme.DAWN && !rain) DawnArt.windowDrawable() else ColorDrawable(BACKGROUND)
    private val gradientBound=java.util.WeakHashMap<TextView,Boolean>()
    /** Applies the active Dawn linear gradient shader to [view]'s TextPaint, or falls back to solid [ACCENT]. */
    fun applyAccentGradient(view:TextView,fallbackColor:Int=ACCENT) {
        val colors=ACCENT_GRADIENT
        if(colors==null) {
            view.paint.shader=null
            view.setTextColor(fallbackColor)
            return
        }
        view.setTextColor(fallbackColor)
        fun updateShader() {
            val textW=view.paint.measureText(view.text?.toString().orEmpty()).coerceAtLeast(1f)
            val width=if(view.width>0) minOf(view.width.toFloat(),textW).coerceAtLeast(1f) else textW
            view.paint.shader=android.graphics.LinearGradient(0f,0f,width,0f,colors,null,android.graphics.Shader.TileMode.CLAMP)
            view.invalidate()
        }
        updateShader()
        if(gradientBound[view]!=true) {
            gradientBound[view]=true
            view.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ ->
                val active=ACCENT_GRADIENT
                if(active!=null) {
                    val textW=view.paint.measureText(view.text?.toString().orEmpty()).coerceAtLeast(1f)
                    val w=if(view.width>0) minOf(view.width.toFloat(),textW).coerceAtLeast(1f) else textW
                    view.paint.shader=android.graphics.LinearGradient(0f,0f,w,0f,active,null,android.graphics.Shader.TileMode.CLAMP)
                }
            }
        }
    }
    fun accentGradientDrawable(context:Context,radius:Float=R_TILE):GradientDrawable {
        val colors=ACCENT_GRADIENT
        return if(colors!=null) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,colors).apply { cornerRadius=dp(context,radius).toFloat() }
        else shape(context,ACCENT,radius)
    }
    private fun blend(a:Int,b:Int,t:Float)=Color.rgb((Color.red(a)*(1-t)+Color.red(b)*t).toInt(),(Color.green(a)*(1-t)+Color.green(b)*t).toInt(),(Color.blue(a)*(1-t)+Color.blue(b)*t).toInt())
    /** Opaque sheet background with rounded top corners. */
    fun panelBackground(context:Context,window:Window?):android.graphics.drawable.Drawable {
        val r=dp(context,R_TILE).toFloat();val radii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
        if(theme==AppTheme.DAWN) return object:android.graphics.drawable.Drawable() {
            private val clip=android.graphics.Path()
            private val stroke=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style=android.graphics.Paint.Style.STROKE;strokeWidth=1f;color=DawnArt.CARD_STROKE
            }
            override fun draw(canvas:Canvas) {
                val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
                clip.reset();clip.addRoundRect(0f,0f,w,h,radii,android.graphics.Path.Direction.CW)
                canvas.save();canvas.translate(b.left.toFloat(),b.top.toFloat());canvas.clipPath(clip)
                DawnArt.drawBackground(canvas,w,h,lowTier=DeviceTier.low,widget=false,quiet=true)
                canvas.drawPath(clip,stroke);canvas.restore()
            }
            override fun setAlpha(alpha:Int) {}
            override fun setColorFilter(cf:android.graphics.ColorFilter?) {}
            @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
        }
        // Cream, so the white groups on it have an edge.
        return GradientDrawable().apply { setColor(BACKGROUND);cornerRadii=radii }
    }
    /** 40×40 dp preview tile for each [AppTheme]. */
    fun appThemePreview(context:Context,target:AppTheme):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val light=resolveTheme(context,target)==AppTheme.LIGHT
        private val bg=if(light) ColorDrawable(DAY_BG) else DawnArt.windowDrawable()
        private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            bg.bounds=b;bg.draw(canvas)
            val d=context.resources.displayMetrics.density
            val inset=w*.22f;val cardR=5f*d
            paint.style=android.graphics.Paint.Style.FILL
            paint.color=if(light) Color.WHITE else DawnArt.CARD_BG
            canvas.drawRoundRect(b.left+inset,b.top+inset,b.right-inset,b.bottom-inset,cardR,cardR,paint)
            paint.style=android.graphics.Paint.Style.STROKE;paint.strokeWidth=d
            paint.color=if(light) 0x1A1E1914 else DawnArt.CARD_STROKE
            canvas.drawRoundRect(b.left+inset,b.top+inset,b.right-inset,b.bottom-inset,cardR,cardR,paint)
            paint.color=if(light) Color.argb(60,0,0,0) else Color.argb(48,255,255,255)
            val outerR=dp(context,R_THUMB).toFloat()
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,outerR,outerR,paint)
        }
        override fun setAlpha(alpha:Int) { paint.alpha=alpha;bg.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { paint.colorFilter=cf;bg.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    private data class PreviewKey(val liquid:Int,val target:WidgetTheme,val sample:Event,val glass:Int,val style:GlassStyle,
        val sheen:GlassSheen,val bg:Int,val side:Float,val density:Int,val theme:AppTheme,val accent:Int,val locale:String,val date:LocalDate)
    private val previews=android.util.LruCache<PreviewKey,android.graphics.drawable.Drawable.ConstantState>(20)
    internal fun clearPreviews()=previews.evictAll()
    /** 40×40 dp preview tile rendered via [WidgetRenderer.cell] for widget theme / glass style pickers. */
    fun widgetThemePreview(
        context:Context,
        target:WidgetTheme,
        event:Event?,
        glass:Int=55,
        glassStyle:GlassStyle=GlassStyle.EVEN,
        glassSheen:GlassSheen=GlassSheen.SOFT,
        bgColor:Int=0xFF1C1C1E.toInt(),
        liquid:Int=0,
        side:Float=40f
    ):android.graphics.drawable.Drawable {
        val sample=event ?: Event(0,tr("Sự kiện mới"),LocalDate.now().plusDays(14))
        val key=PreviewKey(liquid,target,sample,glass,glassStyle,glassSheen,bgColor,side,context.resources.displayMetrics.densityDpi,
            theme,ACCENT,Lang.locale.toString(),LocalDate.now())
        previews.get(key)?.let { return it.newDrawable(context.resources).mutate() }
        val placeholder=android.graphics.drawable.LayerDrawable(arrayOf(ColorDrawable(CONTROL)))
        ArtworkQueue.worker.execute {
            val result=runCatching { widgetThemeDrawable(context,target,sample,glass,glassStyle,glassSheen,bgColor,liquid,side) }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                result.onSuccess {
                    if(!DeviceTier.low) it.constantState?.let { state -> previews.put(key,state) }
                    placeholder.setDrawable(0,it)
                    placeholder.invalidateSelf()
                }.onFailure { android.util.Log.w("Daybound","Theme preview failed",it) }
            }
        }
        return placeholder
    }

    private fun widgetThemeDrawable(context:Context,target:WidgetTheme,sample:Event,glass:Int,
        glassStyle:GlassStyle,glassSheen:GlassSheen,bgColor:Int,liquid:Int,edge:Float):android.graphics.drawable.Drawable {
        val side=dp(context,edge)
        val bmp=WidgetRenderer.cell(sample,108f,108f,target,context,maxPixels=side*side,glass=glass,glassStyle=glassStyle,glassSheen=glassSheen,bgColor=bgColor,liquid=liquid)
        val layers=mutableListOf<android.graphics.drawable.Drawable>()
        if(target==WidgetTheme.GLASS || target==WidgetTheme.GLASS_LIGHT) layers+=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(64,98,170),Color.rgb(150,84,140),Color.rgb(226,148,96)))
        bmp.prepareToDraw()
        layers+=android.graphics.drawable.BitmapDrawable(context.resources,bmp)
        if(target==WidgetTheme.DARK || target==WidgetTheme.GRAY || target==WidgetTheme.DAWN || (target==WidgetTheme.CUSTOM && !WidgetRenderer.isLightSurface(WidgetTheme.CUSTOM,bgColor))) layers+=GradientDrawable().apply {
            cornerRadius=dp(context,R_THUMB).toFloat();setStroke(dp(context,1f),Color.argb(48,255,255,255))
        }
        return if(layers.size==1) layers[0] else android.graphics.drawable.LayerDrawable(layers.toTypedArray())
    }
    /** 40×40 dp preview tile showing "14" rendered in the chosen [NumberFont]. */
    fun numberFontPreview(context:Context,font:NumberFont):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val bgPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val textPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.WHITE;textAlign=android.graphics.Paint.Align.CENTER;typeface=WidgetRenderer.numberTypeface(font)
        }
        private val unitPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color=Color.argb(230,255,244,234);textAlign=android.graphics.Paint.Align.LEFT;typeface=DawnArt.lightTypeface
        }
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            val d=context.resources.displayMetrics.density;val r=dp(context,R_THUMB).toFloat()
            bgPaint.style=android.graphics.Paint.Style.FILL;bgPaint.color=if(font==NumberFont.STAMP) DawnArt.BG else Color.rgb(44,44,46)
            canvas.drawRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,bgPaint)
            bgPaint.style=android.graphics.Paint.Style.STROKE;bgPaint.strokeWidth=d;bgPaint.color=Color.argb(48,255,255,255)
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,r,r,bgPaint)
            if(font==NumberFont.STAMP) {
                textPaint.textSize=h*.44f;textPaint.textAlign=android.graphics.Paint.Align.LEFT
                unitPaint.textSize=h*.19f
                val unit=if(Lang.english) "d" else "ng"
                val numW=textPaint.measureText("14");val unitW=unitPaint.measureText(unit);val gap=w*.04f
                val sx=b.exactCenterX()-(numW+gap+unitW)/2f
                val fm=textPaint.fontMetrics;val baseY=b.exactCenterY()-(fm.ascent+fm.descent)/2f
                canvas.drawText("14",sx,baseY,textPaint)
                canvas.drawText(unit,sx+numW+gap,baseY-h*.02f,unitPaint)
            } else {
                textPaint.textSize=h*.52f;textPaint.textAlign=android.graphics.Paint.Align.CENTER
                val fm=textPaint.fontMetrics
                canvas.drawText("14",b.exactCenterX(),b.exactCenterY()-(fm.ascent+fm.descent)/2f,textPaint)
            }
        }
        override fun setAlpha(alpha:Int) { bgPaint.alpha=alpha;textPaint.alpha=alpha;unitPaint.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { bgPaint.colorFilter=cf;textPaint.colorFilter=cf;unitPaint.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    /** 40×40 dp preview tile for [GlassSheen]. */
    fun glassSheenPreview(context:Context,sheen:GlassSheen):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            val d=context.resources.displayMetrics.density;val r=dp(context,R_THUMB).toFloat()
            p.shader=null;p.style=android.graphics.Paint.Style.FILL;p.color=Color.rgb(20,22,30)
            canvas.drawRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,p)
            when(sheen) {
                GlassSheen.NONE -> {}
                GlassSheen.SOFT -> {
                    p.shader=android.graphics.LinearGradient(b.left.toFloat(),b.top.toFloat(),b.left+w*.65f,b.bottom.toFloat(),Color.argb(95,255,255,255),Color.TRANSPARENT,android.graphics.Shader.TileMode.CLAMP)
                    canvas.drawRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,p)
                    p.shader=null
                }
                GlassSheen.RIM -> {
                    val grad=android.graphics.LinearGradient(b.left+w*.08f,0f,b.right-w*.08f,0f,
                        intArrayOf(0,DawnArt.BLUE,DawnArt.ORANGE,DawnArt.CREAM,0),floatArrayOf(0f,0.25f,0.58f,0.82f,1f),android.graphics.Shader.TileMode.CLAMP)
                    p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=2.4f*d;p.shader=grad
                    canvas.save();canvas.clipRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.top+h*.42f)
                    canvas.drawRoundRect(b.left+d,b.top+d,b.right-d,b.bottom-d,r-d,r-d,p)
                    canvas.restore();p.shader=null
                }
            }
            p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=d;p.color=Color.argb(46,255,255,255)
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,r,r,p)
        }
        override fun setAlpha(alpha:Int) { p.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { p.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    /** 40×40 dp preview tile for [WidgetBorder]. */
    fun widgetBorderPreview(context:Context,border:WidgetBorder):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            val d=context.resources.displayMetrics.density;val r=dp(context,R_THUMB).toFloat()
            p.style=android.graphics.Paint.Style.FILL;p.color=Color.rgb(22,22,28)
            canvas.drawRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,p)
            val pad=w*.14f
            when(border) {
                WidgetBorder.NONE -> {
                    p.color=Color.rgb(42,42,48)
                    canvas.drawRoundRect(b.left+pad,b.top+pad,b.right-pad,b.bottom-pad,4f*d,4f*d,p)
                }
                WidgetBorder.THIN -> {
                    p.color=Color.rgb(36,36,42)
                    canvas.drawRoundRect(b.left+pad,b.top+pad,b.right-pad,b.bottom-pad,4f*d,4f*d,p)
                    p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=1.5f*d;p.color=Color.argb(190,255,255,255)
                    canvas.drawRoundRect(b.left+pad,b.top+pad,b.right-pad,b.bottom-pad,4f*d,4f*d,p)
                }
                WidgetBorder.STAMP -> {
                    val sw=w-pad*2;val sh=h-pad*2
                    canvas.save();canvas.translate(b.left+pad,b.top+pad)
                    canvas.clipPath(DawnArt.stampPerforatedPath(sw,sh,1.6f*d,6.2f*d))
                    canvas.drawColor(DawnArt.PAPER_CREAM)
                    val ip=3f*d;p.color=DawnArt.BG
                    canvas.drawRect(ip,ip,sw-ip,sh-ip,p)
                    canvas.restore()
                }
            }
            p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=d;p.color=Color.argb(46,255,255,255)
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,r,r,p)
        }
        override fun setAlpha(alpha:Int) { p.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { p.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    /** 40×40 dp preview tile for [ProgressStyle]. */
    fun progressStylePreview(context:Context,style:ProgressStyle):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            val d=context.resources.displayMetrics.density;val r=dp(context,R_THUMB).toFloat()
            p.shader=null;p.style=android.graphics.Paint.Style.FILL;p.color=Color.rgb(22,22,28)
            canvas.drawRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,p)
            val lx=b.left+w*.16f;val rx=b.right-w*.16f;val cy=b.exactCenterY();val tipX=lx+(rx-lx)*.68f
            when(style) {
                ProgressStyle.NONE -> {
                    p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=1.5f*d;p.color=Color.argb(90,255,255,255)
                    canvas.drawLine(lx,cy,rx,cy,p)
                }
                ProgressStyle.BAR -> {
                    val bh=4f*d;p.color=Color.argb(60,255,255,255)
                    canvas.drawRoundRect(lx,cy-bh/2,rx,cy+bh/2,bh/2,bh/2,p)
                    p.color=ACCENT
                    canvas.drawRoundRect(lx,cy-bh/2,tipX,cy+bh/2,bh/2,bh/2,p)
                }
                ProgressStyle.CONSTELLATION -> {
                    p.style=android.graphics.Paint.Style.STROKE;p.strokeCap=android.graphics.Paint.Cap.ROUND
                    p.strokeWidth=1.2f*d;p.color=Color.argb(65,255,255,255);canvas.drawLine(lx,cy,rx,cy,p)
                    p.strokeWidth=2f*d;p.shader=android.graphics.LinearGradient(lx,cy,rx,cy,DawnArt.ACCENT_GRADIENT,null,android.graphics.Shader.TileMode.CLAMP)
                    canvas.drawLine(lx,cy,tipX,cy,p);p.shader=null
                    p.style=android.graphics.Paint.Style.FILL;p.color=DawnArt.STAR_CREAM
                    DawnArt.drawFourPointStar(canvas,tipX,cy,4.2f*d,p)
                }
            }
            p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=d;p.color=Color.argb(46,255,255,255)
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,r,r,p)
        }
        override fun setAlpha(alpha:Int) { p.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { p.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    /** 40×40 dp preview tile for [PhotoFrame]. */
    fun photoFramePreview(context:Context,frame:PhotoFrame):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            val d=context.resources.displayMetrics.density;val r=dp(context,R_THUMB).toFloat()
            p.shader=null;p.style=android.graphics.Paint.Style.FILL;p.color=Color.rgb(20,20,26)
            canvas.drawRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,p)
            val pad=w*.14f;val fx=b.left+pad;val fy=b.top+pad;val fw=w-pad*2;val fh=h-pad*2
            fun drawMiniScene(l:Float,t:Float,rgt:Float,bot:Float) {
                p.shader=android.graphics.LinearGradient(l,t,l,bot,intArrayOf(Color.rgb(34,46,84),Color.rgb(218,128,92)),null,android.graphics.Shader.TileMode.CLAMP)
                canvas.drawRect(l,t,rgt,bot,p);p.shader=null
                p.color=Color.rgb(36,34,44)
                val mt=android.graphics.Path().apply { moveTo(l,bot);lineTo(l+(rgt-l)*.35f,t+(bot-t)*.45f);lineTo(l+(rgt-l)*.65f,t+(bot-t)*.72f);lineTo(rgt,t+(bot-t)*.40f);lineTo(rgt,bot);close() }
                canvas.drawPath(mt,p)
                p.color=DawnArt.STAR_CREAM;canvas.drawCircle(rgt-(rgt-l)*.24f,t+(bot-t)*.28f,(rgt-l)*.10f,p)
            }
            if(frame==PhotoFrame.STAMP) {
                canvas.save();canvas.translate(fx,fy)
                canvas.clipPath(DawnArt.stampPerforatedPath(fw,fh,1.5f*d,6f*d))
                canvas.drawColor(DawnArt.PAPER_CREAM)
                val ip=2.8f*d;drawMiniScene(ip,ip,fw-ip,fh-ip)
                canvas.restore()
                p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=1f*d;p.color=Color.argb(215,255,244,234)
                canvas.drawCircle(fx+fw-3f*d,fy+4f*d,4.8f*d,p)
            } else {
                canvas.save()
                canvas.clipPath(android.graphics.Path().apply { addRoundRect(fx,fy,fx+fw,fy+fh,5f*d,5f*d,android.graphics.Path.Direction.CW) })
                drawMiniScene(fx,fy,fx+fw,fy+fh)
                canvas.restore()
            }
            p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=d;p.color=Color.argb(46,255,255,255)
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,r,r,p)
        }
        override fun setAlpha(alpha:Int) { p.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { p.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    /** 40×40 dp preview tile for [ColorHarmony.Kind] (or random harmony when [kind] is null). */
    fun harmonyPreview(context:Context,start:Int,kind:ColorHarmony.Kind?):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            val d=context.resources.displayMetrics.density;val r=dp(context,R_THUMB).toFloat()
            val stops=when(kind) {
                ColorHarmony.Kind.DAWN -> intArrayOf(ColorHarmony.DAWN_START,ColorHarmony.DAWN_MID,ColorHarmony.DAWN_END)
                null -> intArrayOf(Color.rgb(64,156,255),Color.rgb(255,95,120),Color.rgb(250,186,56))
                else -> intArrayOf(start,ColorHarmony.end(start,kind))
            }
            p.style=android.graphics.Paint.Style.FILL
            p.shader=android.graphics.LinearGradient(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),stops,null,android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,p)
            p.shader=null;p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=d;p.color=Color.argb(48,255,255,255)
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,r,r,p)
        }
        override fun setAlpha(alpha:Int) { p.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { p.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    /** 40×40 dp preview tile for [ShareStyle]. */
    fun shareStylePreview(context:Context,style:ShareStyle,event:Event):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            val d=context.resources.displayMetrics.density;val r=dp(context,R_THUMB).toFloat()
            p.shader=null;p.style=android.graphics.Paint.Style.FILL;p.color=DawnArt.BG
            canvas.drawRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,p)
            val (s,e)=WidgetRenderer.colors(event)
            when(style) {
                ShareStyle.DAWN -> {
                    val sw=w*.62f;val sh=h*.74f;val sx=b.exactCenterX()-sw/2f;val sy=b.exactCenterY()-sh/2f
                    val cr=5f*d
                    canvas.save();canvas.translate(sx,sy)
                    canvas.clipPath(android.graphics.Path().apply { addRoundRect(0f,0f,sw,sh,cr,cr,android.graphics.Path.Direction.CW) })
                    DawnArt.drawStamp(canvas,sw,sh,lowTier=true,readabilityScrim=false,
                        startColor=if(WidgetRenderer.isDawnPalette(event)) null else s,
                        endColor=if(WidgetRenderer.isDawnPalette(event)) null else e,
                        midColor=if(WidgetRenderer.isDawnPalette(event)) null else event.colorMid,
                        dawnDefault=WidgetRenderer.isDawnPalette(event),mini=true)
                    DawnArt.drawCardBorder(canvas,sw,sh,cr,DawnArt.paletteFor(event),strokeWidth=.8f*d)
                    canvas.restore()
                }
                ShareStyle.STAMP -> {
                    val sw=w*.60f;val sh=h*.72f;val sx=b.exactCenterX()-sw/2f;val sy=b.exactCenterY()-sh/2f
                    canvas.save();canvas.translate(sx,sy)
                    canvas.clipPath(DawnArt.stampPerforatedPath(sw,sh,1.4f*d,5.6f*d))
                    canvas.drawColor(DawnArt.PAPER_CREAM)
                    val ip=2.4f*d
                    canvas.translate(ip,ip)
                    DawnArt.drawStamp(canvas,(sw-ip*2).coerceAtLeast(1f),(sh-ip*2).coerceAtLeast(1f),lowTier=true,readabilityScrim=false,
                        startColor=if(WidgetRenderer.isDawnPalette(event)) null else s,
                        endColor=if(WidgetRenderer.isDawnPalette(event)) null else e,
                        midColor=if(WidgetRenderer.isDawnPalette(event)) null else event.colorMid,
                        dawnDefault=WidgetRenderer.isDawnPalette(event),mini=true)
                    canvas.restore()
                }
                ShareStyle.CARD -> {
                    val pad=w*.15f
                    canvas.save()
                    canvas.clipPath(android.graphics.Path().apply { addRoundRect(b.left+pad,b.top+pad,b.right-pad,b.bottom-pad,5f*d,5f*d,android.graphics.Path.Direction.CW) })
                    canvas.translate(b.left+pad,b.top+pad)
                    WidgetRenderer.drawBackground(canvas,p,w-pad*2,h-pad*2,s,e,event.gradientStyle,event.colorMid)
                    canvas.restore()
                }
            }
            p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=d;p.color=Color.argb(48,255,255,255)
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,r,r,p)
        }
        override fun setAlpha(alpha:Int) { p.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { p.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    fun blurBehind(@Suppress("UNUSED_PARAMETER") window:Window?) = Unit
    const val SHEET_BODY="sheet_body"
    /** The only sizes of text in the app (Q-220): 32 the count of a page, 28 names of the main pages and numbers in rows, then these four. */
    val TEXT_SIZES=setOf(32f,28f,20f,16f,14f,12f)
    const val TEXT_PAGE_TITLE=20f
    const val TEXT_ROW=16f
    const val TEXT_BODY=14f
    const val TEXT_SUBTITLE=12f
    val RADII=setOf(8f,16f,22f,36f)
    const val ROUND=999f
    const val R_THUMB=8f
    const val R_TILE=16f
    const val R_CARD=22f
    const val R_SHEET=36f
    val SPACES=setOf(4,8,12,16,20,24,32)
    const val GROUP_GAP=24f
    const val SECTION_GAP=8f
    const val CARD_PAD_H=16f
    const val ROW_MIN_HEIGHT=56f
    const val TAG_PAGE_TITLE="page_title"
    const val TAG_SECTION_TITLE="section_title"
    const val TAG_ROW_TITLE="row_title"
    const val TAG_ROW_SUBTITLE="row_subtitle"
    const val TAG_ROW_VALUE="row_value"
    val NUM_TYPEFACE:Typeface=Typeface.create("sans-serif-condensed",Typeface.BOLD)
    val LINE_GROUP_BG get()=GROUP
    val LINE_DIVIDER get()=SEPARATOR
    val LINE_ICON get()=MUTED
    val LINE_CHEVRON get()=if(theme==AppTheme.LIGHT) Color.rgb(0x8C,0x88,0x80) else if(theme==AppTheme.RAIN) Color.rgb(126,136,164) else Color.rgb(118,117,126)
    val LINE_MUTED get()=MUTED
    fun tintedLineDrawable(context:Context,resId:Int,tint:Int=LINE_ICON):android.graphics.drawable.Drawable? =
        context.getDrawable(resId)?.mutate()?.apply { setTint(tint) }
    fun groupColor(parent:View):Int = if(parent.tag==SHEET_BODY) ELEVATED else GROUP
    /** Colour by meaning, so a row is recognised at a glance; one tinted-tile style keeps them calm. */
    fun badgeInk(glyph:String):Int = when(glyph) {
        "▦","♤","×" -> RED                                  // dates, alerts, destructive
        "◷","☏","⇧","↑","▣" -> Color.rgb(10,132,255)        // time, message, share, app icon
        "◴","▤" -> Color.rgb(94,92,230)                     // start date, archive
        "◎","▧" -> Color.rgb(64,200,224)                    // time zone, photo
        "↻","⇩","↓","+" -> GREEN                            // repeat, import
        "♧","↗","⇅" -> ORANGE                               // reminders, after the date, sort
        "★" -> Color.rgb(255,214,10)
        "〰" -> Color.rgb(255,55,95)
        "✣","◐" -> Color.rgb(191,90,242)                    // look and pattern
        else -> TOOL_GRAY                                   // tools: defaults, counter, format
    }
    /** Opaque, so glyph cut-outs can be painted with it: the ink pulled most of the way to the theme base. */
    fun badgeTile(glyph:String):Int = badgeInk(glyph).let {
        val base=if(theme==AppTheme.LIGHT) Color.rgb(236,236,242) else Color.rgb(28,28,30)
        blend(it,base,if(it==TOOL_GRAY) .55f else if(theme==AppTheme.LIGHT) .82f else .74f)
    }
    // Grey loses its tile at the common tint strength, so it keeps a lighter one.
    private val TOOL_GRAY=Color.rgb(152,152,160)
    data class Action(val title:String,val color:Int=ACCENT,val icon:Int=0,val action:()->Unit)
    fun dp(context:Context,n:Float)=(n*context.resources.displayMetrics.density+.5f).toInt()
    private val resting=java.util.WeakHashMap<android.view.Window,Runnable>()
    /**
     * Q-189: keeps the screen at its highest rate while something moves that no finger started. ColorOS drops an app to 60 Hz a quarter
     * of a second after the last touch and reads one wish only: the display mode of the top window. The wish ends by itself after [ms]:
     * a screen held at 120 Hz drains the battery.
     */
    fun quick(window:android.view.Window,ms:Long) {
        val display=@Suppress("DEPRECATION") window.windowManager.defaultDisplay;val now=display.mode
        val best=display.supportedModes.filter { it.physicalWidth==now.physicalWidth && it.physicalHeight==now.physicalHeight }.maxByOrNull { it.refreshRate }
        if(best==null || best.refreshRate<61f) return
        fun mode(id:Int) { window.attributes=window.attributes.apply { preferredDisplayModeId=id } }
        resting.remove(window)?.let(window.decorView::removeCallbacks)
        mode(best.modeId)
        window.decorView.postDelayed(Runnable { resting.remove(window);if(window.decorView.isAttachedToWindow) mode(0) }.also { resting[window]=it },ms)
    }
    fun duration()=if(ValueAnimator.areAnimatorsEnabled()) 260L else 0L
    /** Effective motion duration: 0 when animations are disabled or on low-tier devices. */
    internal fun motion(ms:Long):Long = if(duration()==0L || DeviceTier.low) 0L else ms
    /** One curve for everything that settles into place, one for everything that leaves; res/interpolator holds the same two. */
    val EASE_OUT=android.view.animation.PathInterpolator(.2f,.9f,.1f,1f)
    val EASE_IN=android.view.animation.PathInterpolator(.4f,0f,.9f,.45f)
    /** Springy settle for pressed rows and floating menus (Q-79). */
    val SPRING_OUT=android.view.animation.OvershootInterpolator(1.5f)
    /** Rows shown or hidden inside [root] glide instead of jumping. Only for trees built once: a container refilled with removeAllViews would animate every row. */
    fun animateLayout(root:View) {
        if(duration()==0L) return
        if(root is LineRow) return
        if(root is LinearLayout) root.layoutTransition=LayoutTransition().apply {
            enableTransitionType(LayoutTransition.CHANGING);setDuration(220)
            listOf(LayoutTransition.CHANGING,LayoutTransition.CHANGE_APPEARING,LayoutTransition.CHANGE_DISAPPEARING).forEach { setInterpolator(it,EASE_OUT) }
            setStartDelay(LayoutTransition.APPEARING,90);setStartDelay(LayoutTransition.CHANGE_DISAPPEARING,0);setDuration(LayoutTransition.DISAPPEARING,120)
        }
        if(root is ViewGroup) for(index in 0 until root.childCount) animateLayout(root.getChildAt(index))
    }
    /** Shrinks a list row away before the list is rebuilt without it. */
    fun collapse(view:View,then:()->Unit) {
        if(duration()==0L || !view.isAttachedToWindow || view.height==0) { then();return }
        ValueAnimator.ofInt(view.height,0).apply {
            duration=220;interpolator=EASE_OUT
            addUpdateListener { view.alpha=1f-it.animatedFraction;view.layoutParams=view.layoutParams.apply { height=it.animatedValue as Int } }
            addListener(object:AnimatorListenerAdapter() { override fun onAnimationEnd(animation:Animator) { then() } })
        }.start()
    }
    /** The way back: a row just added to a list [width] wide opens its place instead of pushing the rest down at once. */
    fun expand(view:View,width:Int) {
        if(duration()==0L || width<=0) return
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));val full=view.measuredHeight
        fun high(value:Int) { view.layoutParams=view.layoutParams.apply { height=value } }
        view.alpha=0f;high(0)
        ValueAnimator.ofInt(0,full).apply {
            duration=240;interpolator=EASE_OUT
            addUpdateListener { view.alpha=it.animatedFraction;high(it.animatedValue as Int) }
            addListener(object:AnimatorListenerAdapter() { override fun onAnimationEnd(animation:Animator) { high(-2) } })
        }.start()
    }
    private fun fadeDim(window:Window?,from:Float,to:Float,ms:Long) {
        if(window==null) return
        ValueAnimator.ofFloat(from,to).apply {
            duration=ms;interpolator=if(to>from) EASE_OUT else EASE_IN
            addUpdateListener { if(window.decorView.isAttachedToWindow) window.setDimAmount(it.animatedValue as Float) }
        }.start()
    }
    // A theme change rebuilds the activity; pictures of the old screen are laid over the new one and faded out, so the change is a cross-fade, not a cut.
    internal var homeShot:Bitmap?=null
        private set
    private var sheetShot:Bitmap?=null
    internal fun capture(view:View,fullSize:Boolean=false):Bitmap? = if(view.width<=0 || view.height<=0) null else
        runCatching {
            val divisor=if(fullSize) 1 else 2
            val w=(view.width/divisor).coerceAtLeast(1);val h=(view.height/divisor).coerceAtLeast(1)
            Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also {
                view.draw(Canvas(it).apply { scale(1f/divisor,1f/divisor) })
            }
        }.getOrNull()
    fun recreate(activity:Activity) {
        dropShots()
        val sheet=openSheets.lastOrNull { (it as? Sheet)?.closing!=true }?.window
        val window=sheet ?: activity.window
        val decor=window.decorView
        if(duration()==0L || DeviceTier.low || decor.width<=0 || decor.height<=0) { activity.recreate();return }
        // The GPU copies the visible window in a few ms; drawing both screens in software froze the app.
        fun go(shot:Bitmap?) {
            if(activity.isDestroyed || activity.isFinishing) return
            homeShot=shot
            if(sheet!=null) sheetShot=shot
            activity.recreate()
        }
        val shot=runCatching { Bitmap.createBitmap((decor.width/2).coerceAtLeast(1),(decor.height/2).coerceAtLeast(1),Bitmap.Config.ARGB_8888) }.getOrNull() ?: return go(null)
        runCatching {
            android.view.PixelCopy.request(window,shot,{ result ->
                go(if(result==android.view.PixelCopy.SUCCESS) shot else capture(decor,false))
            },android.os.Handler(android.os.Looper.getMainLooper()))
        }.onFailure { go(capture(decor,false)) }
    }
    /** Runs [change] under a picture of the screen as it was, which then fades: one layout melts into the next instead of jumping there. */
    fun melt(activity:Activity,change:()->Unit) {
        val window=activity.window;val decor=window.decorView
        val shot=if(duration()==0L || DeviceTier.low || decor.width<=0 || decor.height<=0) null else runCatching {
            Bitmap.createBitmap((decor.width/3).coerceAtLeast(1),(decor.height/3).coerceAtLeast(1),Bitmap.Config.ARGB_8888)
        }.getOrNull()
        if(shot==null) { change();return }
        runCatching {
            android.view.PixelCopy.request(window,shot,{ result ->
                if(!activity.isDestroyed && !activity.isFinishing) {
                    change()
                    if(result==android.view.PixelCopy.SUCCESS) { quick(window,500L);fadeAway(decor as ViewGroup,shot) }
                }
            },android.os.Handler(android.os.Looper.getMainLooper()))
        }.onFailure { change() }
    }
    /** Call once the recreated activity has its content. */
    fun arrive(activity:Activity) { val shot=homeShot;homeShot=null;if(shot!=null) { quick(activity.window,420L);fadeAway(activity.window.decorView as ViewGroup,shot) } }
    fun dropShots() {
        // Home and sheet share one picture, so one side must not recycle what the other still draws.
        homeShot=null;sheetShot=null
    }
    private fun fadeAway(parent:ViewGroup,shot:Bitmap) {
        val cover=ImageView(parent.context).apply { setImageBitmap(shot);scaleType=ImageView.ScaleType.FIT_XY;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        parent.addView(cover,FrameLayout.LayoutParams(-1,-1))
        cover.animate().alpha(0f).setStartDelay(40).setDuration(320).setInterpolator(EASE_OUT).withEndAction { parent.removeView(cover) }.start()
    }
    fun shape(context:Context,color:Int,radius:Float=R_TILE)=GradientDrawable().apply { setColor(color);cornerRadius=dp(context,radius).toFloat() }
    fun text(context:Context,value:String,size:Float=TEXT_ROW,color:Int=TEXT,bold:Boolean=false)=TextView(context).apply {
        text=value;textSize=size;setTextColor(color);includeFontPadding=false
        typeface=Typeface.create("sans-serif",if(bold) Typeface.BOLD else Typeface.NORMAL)
    }
    internal fun rowBackground():StateListDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed),ColorDrawable(if(theme==AppTheme.LIGHT) Color.argb(18,0,0,0) else Color.argb(28,255,255,255)))
        addState(intArrayOf(),ColorDrawable(Color.TRANSPARENT))
    }
    fun hideKeyboard(activity:Activity) {
        val decor=activity.window.decorView
        val focused=decor.findFocus()
        activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(decor.windowToken,0)
        if (focused is EditText) {
            val focusSink=decor.findViewWithTag<View>("home_focus_sink") ?: focused.parent as? View
            focused.clearFocus()
            focusSink?.requestFocus()
        }
    }
    fun press(view:View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if(duration()==0L) return
        if(view.scaleX<0.999f || view.scaleY<0.999f) {
            view.animate().scaleX(1f).scaleY(1f).setDuration(220L).setInterpolator(SPRING_OUT).start()
        } else {
            view.animate().scaleX(.985f).scaleY(.985f).setDuration(80L).setInterpolator(EASE_OUT).withEndAction {
                view.animate().scaleX(1f).scaleY(1f).setDuration(200L).setInterpolator(SPRING_OUT).start()
            }.start()
        }
    }

    internal val openSheets=mutableListOf<Dialog>()
    /** Closes every sheet still on screen, e.g. when the user comes back to the app from the launcher. */
    fun closeSheets() { openSheets.toList().asReversed().forEach { it.dismiss() } }
    private fun activityOf(context:Context?):Activity? {
        var current=context
        while(current is ContextWrapper) {
            if(current is Activity) return current
            val next=current.baseContext
            if(next===current) return null
            current=next
        }
        return current as? Activity
    }
    internal fun hasOpenSheets(activity:Activity):Boolean = openSheets.any { activityOf(it.context)===activity }
    /** Dismisses and removes sheets and popups owned by [activity] before it finishes destroying. */
    fun dropSheets(activity:Activity) {
        openSheets.toList().filter { activityOf(it.context)===activity }.forEach { dialog ->
            dialog.setOnDismissListener(null)
            if(dialog is Sheet) dialog.dismissNow()
            else if(dialog.isShowing) runCatching { dialog.dismiss() }
            openSheets.remove(dialog)
        }
        lastMenu?.takeIf { activityOf(it.contentView?.context)===activity }?.let { menu ->
            runCatching { if(menu.isShowing) menu.dismiss() }
            if(lastMenu===menu) lastMenu=null
        }
    }
    private class Sheet(context:Context):Dialog(context) {
        var content:View?=null
        var backAction:(()->Unit)?=null
        var closing=false;private set
        private var backCallback:Any?=null
        fun handleBack() {
            if(closing || !isShowing) return
            val action=backAction
            if(action!=null) {
                action()
                if(isShowing && !closing) dismiss()
            } else dismiss()
        }
        override fun onStart() {
            super.onStart();openSheets.add(this)
            if(Build.VERSION.SDK_INT>=33 && backCallback==null) {
                val cb=OnBackInvokedCallback { handleBack() }
                onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,cb)
                backCallback=cb
            }
        }
        override fun onStop() {
            if(Build.VERSION.SDK_INT>=33 && backCallback!=null) {
                onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback as OnBackInvokedCallback)
                backCallback=null
            }
            openSheets.remove(this);super.onStop()
        }
        // API 33+ back gestures go through onBackInvokedDispatcher above; this handles API 26-32 and back key.
        @android.annotation.SuppressLint("GestureBackNavigation")
        @Deprecated("Back key compatibility")
        override fun onBackPressed() { handleBack() }
        override fun dismiss() {
            if(closing || !isShowing) { if(!closing) super.dismiss();return }
            closing=true
            val view=content
            if(view==null || duration()==0L) { super.dismiss();return }
            view.animate().withLayer().translationY(view.height*1.2f).alpha(0f).setDuration(250).setInterpolator(EASE_IN).withEndAction { superDismiss() }.start()
            fadeDim(window,window?.attributes?.dimAmount ?: 0f,0f,250)
        }
        // The activity may be recreated (theme change) while the close animation runs; its window is gone then.
        private fun superDismiss() { if(window?.decorView?.isAttachedToWindow==true) super.dismiss() }
        fun dismissNow() {
            closing=true
            content?.animate()?.cancel()
            if(Build.VERSION.SDK_INT>=33 && backCallback!=null) {
                runCatching { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback as OnBackInvokedCallback) }
                backCallback=null
            }
            if(isShowing) runCatching { super.dismiss() }
        }
    }

    internal val formSkyColor get()=if(theme==AppTheme.LIGHT) 0xFFB7CBEF.toInt() else if(rain) 0xFF2A3550.toInt() else 0xFF0B1231.toInt()

    internal fun styleFormHeader(bar:LinearLayout) {
        val inset=dp(bar.context,20f)
        bar.setPadding(inset,0,inset,0)
        (bar.getChildAt(0) as? CircleAction)?.let { LiquidGlass.apply(it,20f,if(theme==AppTheme.LIGHT) 0x99FFFFFF.toInt() else 0xA60C0D16.toInt(),if(theme==AppTheme.LIGHT) Color.WHITE else CONTROL);LiquidGlass.touch(it) }
        bar.findViewWithTag<TextView>(TAG_PAGE_TITLE).apply {
            gravity=Gravity.START or Gravity.CENTER_VERTICAL
            // Large on the four main pages; beside an arrow one smaller size for all, which gives way before a long name is cut.
            setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
            if(bar.getChildAt(0)===this) textSize=28f else { textSize=TEXT_PAGE_TITLE;fitLine(this) }
            (layoutParams as LinearLayout.LayoutParams).marginStart=if(bar.getChildAt(0)===this) 0 else dp(context,12f)
        }
    }

    private val slideCurve=android.view.animation.PathInterpolator(.32f,.72f,0f,1f)
    internal fun afterFirstFrame(view:View,action:()->Unit) {
        view.addOnLayoutChangeListener(object:View.OnLayoutChangeListener {
            override fun onLayoutChange(v:View,l:Int,t:Int,r:Int,b:Int,ol:Int,ot:Int,or:Int,ob:Int) {
                v.removeOnLayoutChangeListener(this)
                v.post { if(v.isAttachedToWindow) action() }
            }
        })
    }
    internal fun enterPage(view:View) {
        if(duration()==0L) return
        view.translationX=dp(view.context,36f).toFloat()
        view.alpha=0f
        view.animate().withLayer().translationX(0f).alpha(1f).setDuration(340L).setInterpolator(slideCurve).start()
    }
    internal fun formInsets(panel:ViewGroup,bar:View,body:View,top:Int,bottom:Int) {
        val header=bar.parent as View
        header.setPadding(0,top,0,0)
        val scroll=body.parent as View
        scroll.layoutParams=(scroll.layoutParams as ViewGroup.MarginLayoutParams).apply { topMargin=dp(panel.context,60f)+top }
        body.setPadding(body.paddingLeft,body.paddingTop,body.paddingRight,dp(panel.context,32f)+bottom)
    }
    /** Q-179: the title starts large under the open sky and rides up into the bar as the page scrolls. */
    private fun largeTitle(header:LinearLayout,bar:LinearLayout,scroll:ScrollView,body:View) {
        val drop=dp(bar.context,88f)
        val title=bar.findViewWithTag<TextView>(TAG_PAGE_TITLE)
        header.addView(View(bar.context),LinearLayout.LayoutParams(1,drop)) // room to draw in; it takes no touches
        for(box in listOf(header,bar)) { box.clipChildren=false;box.clipToPadding=false }
        body.setPadding(body.paddingLeft,body.paddingTop+drop,body.paddingRight,body.paddingBottom)
        title.pivotX=0f
        fun place(y:Int) {
            val open=1f-(y.toFloat()/drop).coerceIn(0f,1f)
            title.pivotY=title.height/2f
            title.translationY=drop*open;title.translationX=if(bar.getChildAt(0)===title) 0f else -dp(bar.context,52f)*open
            title.scaleX=1f+(32f/28f-1f)*open;title.scaleY=title.scaleX
        }
        title.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> place(scroll.scrollY) }
        scroll.setOnScrollChangeListener { _,_,y,_,_ -> place(y) }
        place(0)
    }
    /** Rows dissolve just below the header, so nothing runs behind the title, the clock or the battery. */
    internal fun fadeUnderHeader(scroll:ScrollView) {
        scroll.layoutParams=(scroll.layoutParams as ViewGroup.MarginLayoutParams).apply { topMargin=dp(scroll.context,60f) }
        scroll.isVerticalFadingEdgeEnabled=true
        scroll.setFadingEdgeLength(dp(scroll.context,18f))
    }
    /** [low]: a page of text; the bright bands end behind its header, so nothing has to be read on them. */
    internal fun addFormSky(panel:FrameLayout,body:LinearLayout,orb:Boolean=true,low:Boolean=false) {
        val inset=dp(panel.context,20f)
        body.setPadding(inset,body.paddingTop,inset,body.paddingBottom)
        panel.addView(V7PosterView(panel.context,theme==AppTheme.LIGHT,form=true,orb=orb).apply {
            tag="form_sky";importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },FrameLayout.LayoutParams(-1,-1).apply { if(low) topMargin=-dp(panel.context,108f) })
        if(rain) panel.addView(RainView(panel.context),FrameLayout.LayoutParams(-1,-1))
    }
    /** Q-254: a tab page stands on the scene of the first day, its view lowered to the foot of the hill —
     * du-man.html's sc(C, -400, D?20:-130, D?320:270): the picture starts 400 dp up and fades into the ground
     * between 20 and 320 dp at night, -130 and 270 dp by day. No blur: the bitmap stays light for weak phones. */
    internal fun addTabScene(panel:FrameLayout,body:LinearLayout,hero:Event,offsetDp:Float=-400f,fadeStartDp:Float?=null,fadeEndDp:Float?=null) {
        val inset=dp(panel.context,20f)
        body.setPadding(inset,body.paddingTop,inset,body.paddingBottom)
        val day=theme==AppTheme.LIGHT
        panel.setBackgroundColor(SceneArt.ground(day))
        val fStart=fadeStartDp ?: if(day) -130f else 20f
        val fEnd=fadeEndDp ?: if(day) 270f else 320f
        panel.addView(SceneView(panel.context,day,offsetDp=offsetDp,fadeStartDp=fStart,fadeEndDp=fEnd).apply {
            tag="tab_scene";importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            bind(hero,day)
        },FrameLayout.LayoutParams(-1,-1))
        if(rain) panel.addView(RainView(panel.context),FrameLayout.LayoutParams(-1,-1))
    }

    /** Above a sheet the page is dimmed, so the clock and battery are white in every theme. */
    private fun lightClock(window:Window) {
        if(Build.VERSION.SDK_INT>=30) window.insetsController?.setSystemBarsAppearance(0,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
    }

    /** Dialog windows stop below the status bar and the camera hole unless told otherwise. */
    @Suppress("DEPRECATION")
    internal fun drawBehindBars(window:Window) = with(window) {
        addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        statusBarColor=Color.TRANSPARENT;navigationBarColor=Color.TRANSPARENT
        if(Build.VERSION.SDK_INT>=29) isNavigationBarContrastEnforced=false
        if(Build.VERSION.SDK_INT>=30) {
            setDecorFitsSystemWindows(false)
            attributes=attributes.apply { fitInsetsTypes=0;layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        }
    }

    /** A page of the tab bar (Q-181): the sky of the forms, a large title, and rows that dissolve under it. [formInsets] keeps it clear of the edges.
     * [hero]: the first day of the app; its scene stands behind the page, cropped to the foot of the hill (Q-254), or null for the sky. */
    internal fun page(context:Context,title:String,hero:Event?=null,build:(LinearLayout)->Unit):FrameLayout {
        val bar=LinearLayout(context).apply { tag="settings_header_bar";gravity=Gravity.CENTER_VERTICAL }
        bar.addView(text(context,title,TEXT_PAGE_TITLE,bold=true).apply { tag=TAG_PAGE_TITLE;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END },LinearLayout.LayoutParams(0,-2,1f))
        styleFormHeader(bar)
        val body=LinearLayout(context).apply { tag=SHEET_BODY;orientation=LinearLayout.VERTICAL;setPadding(0,dp(context,4f),0,0) }
        val scroll=ScrollView(context).apply { tag="sheet_scroll";isFillViewport=true;isVerticalScrollBarEnabled=false;clipToPadding=false;addView(body,FrameLayout.LayoutParams(-1,-2)) }
        val header=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;addView(bar,LinearLayout.LayoutParams(-1,dp(context,60f))) }
        return FrameLayout(context).apply {
            setBackgroundColor(formSkyColor)
            if(hero!=null && SceneArt.hasPicture(context,hero)) addTabScene(this,body,hero) else {
                addFormSky(this,body)
                // Without a picture the sky ends in black; the home page stands on the scene ground, so the tabs do too.
                val day=theme==AppTheme.LIGHT;setBackgroundColor(SceneArt.ground(day))
                addView(SceneView(context,day,offsetDp=0f,fadeStartDp=200f,fadeEndDp=320f).apply { tag="tab_ground";drawGroundWhenEmpty=false;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },FrameLayout.LayoutParams(-1,-1))
            }
            addView(scroll,FrameLayout.LayoutParams(-1,-1))
            addView(header,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))
            fadeUnderHeader(scroll);largeTitle(header,bar,scroll,body);build(body)
        }
    }
    internal fun pageInsets(page:FrameLayout,top:Int,bottom:Int)=formInsets(page,page.findViewWithTag("settings_header_bar"),page.findViewWithTag(SHEET_BODY),top,bottom)

    /** A page inside a page (Q-217): the same sky, header and glass cards as the event form, without the eclipse, which belongs to the four main pages.
     * When [hero] is given (c2-7 Nhìn lại), wears the shared scene backdrop and large title matching the main tabs. */
    fun sheet(context:Context,title:String,hero:Event?=null,onShare:(()->Unit)?=null,build:(LinearLayout,()->Unit)->Unit):Dialog {
        if(context is Activity) hideKeyboard(context)
        val dialog=Sheet(context)
        val outer=FrameLayout(context)
        val scenic=hero!=null
        val circleBorder=if(theme==AppTheme.LIGHT) SEPARATOR else Color.argb(30,255,255,255)
        val bar=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(context,16f),dp(context,8f),dp(context,16f),dp(context,8f)) }
        bar.addView(CircleAction(context,"‹",Color.TRANSPARENT,TEXT,circleBorder).apply { text=tr("Quay lại");setOnClickListener { dialog.handleBack() } },LinearLayout.LayoutParams(dp(context,40f),dp(context,40f)))
        if(scenic) {
            bar.addView(View(context).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(0,1,1f))
            if(onShare!=null) {
                val shareBtn=FrameLayout(context).apply {
                    tag="lookback_share";contentDescription=tr("Chia sẻ");isClickable=true;isFocusable=true
                    background=GradientDrawable().apply { shape=GradientDrawable.OVAL;setColor(Color.TRANSPARENT);setStroke(dp(context,1f),circleBorder) }
                    addView(android.widget.ImageView(context).apply {
                        setImageResource(R.drawable.ic_line_share);setColorFilter(TEXT);importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },FrameLayout.LayoutParams(dp(context,20f),dp(context,20f),Gravity.CENTER))
                    setOnClickListener { press(this);onShare() }
                }
                bar.addView(shareBtn,LinearLayout.LayoutParams(dp(context,40f),dp(context,40f)))
            }
        } else {
            bar.addView(text(context,title,TEXT_PAGE_TITLE,bold=true).apply { tag=TAG_PAGE_TITLE;gravity=Gravity.CENTER;fitLine(this) },LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(context,8f);marginEnd=dp(context,8f) })
            bar.addView(headerButton(context,tr("Xong")) { dialog.dismiss() }.apply {
                // The arrow already leads back; a button stands here only when there is something to apply, see [setDone].
                tag="reference_done";visibility=View.GONE
            },LinearLayout.LayoutParams(-2,dp(context,48f)))
            styleFormHeader(bar)
        }
        val scroll=ScrollView(context).apply { tag="sheet_scroll";isFillViewport=true;isVerticalScrollBarEnabled=false;clipToPadding=false }
        val barHeightPx=dp(context,60f)
        val body=LinearLayout(context).apply { tag=SHEET_BODY;orientation=LinearLayout.VERTICAL;setPadding(dp(context,16f),dp(context,if(scenic) 4f else 16f),dp(context,16f),dp(context,32f));isFocusableInTouchMode=true }
        if(scenic) {
            body.addView(text(context,title,32f,TEXT,bold=true).apply {
                tag=TAG_PAGE_TITLE;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(-1,-2))
        }
        scroll.addView(body,FrameLayout.LayoutParams(-1,-2))
        scroll.isVerticalFadingEdgeEnabled=true;scroll.setFadingEdgeLength(dp(context,18f))
        val column=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            addView(bar,LinearLayout.LayoutParams(-1,barHeightPx))
            addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        }
        val panel=FrameLayout(context).apply {
            if(scenic) {
                val day=theme==AppTheme.LIGHT
                if(SceneArt.hasPicture(context,hero!!)) addTabScene(this,body,hero,offsetDp=-290f,fadeStartDp=if(day) 48f else 64f,fadeEndDp=if(day) 190f else 220f)
                else {
                    addFormSky(this,body,orb=false,low=true)
                    setBackgroundColor(SceneArt.ground(day))
                    body.setPadding(dp(context,20f),body.paddingTop,dp(context,20f),body.paddingBottom)
                }
            } else {
                setBackgroundColor(formSkyColor);addFormSky(this,body,orb=false,low=true)
            }
            addView(column,FrameLayout.LayoutParams(-1,-1))
        }
        dialog.content=panel
        outer.addView(panel,FrameLayout.LayoutParams(-1,-1))
        if(Build.VERSION.SDK_INT>=30) outer.setOnApplyWindowInsetsListener { v,insets ->
            val edges=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
            val keyboard=insets.isVisible(WindowInsets.Type.ime())
            // The sheet itself runs behind the gesture bar; only its last row stops above it.
            body.setPadding(body.paddingLeft,body.paddingTop,body.paddingRight,dp(context,32f)+if(keyboard) 0 else edges.bottom)
            column.setPadding(0,edges.top,0,0)
            v.setPadding(edges.left,0,edges.right,if(keyboard) edges.bottom else 0);insets
        } else outer.fitsSystemWindows=true
        dialog.setContentView(outer)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes=attributes.apply { dimAmount=if(duration()>0L && sheetShot==null) 0f else .48f;gravity=Gravity.BOTTOM }
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            applySystemBars(this)
            drawBehindBars(this)
        }
        dialog.show()
        dialog.window?.setLayout(-1,-1)
        outer.requestApplyInsets()
        build(body) { dialog.dismiss() }
        body.requestFocus()
        val shot=sheetShot;sheetShot=null
        if(shot!=null) fadeAway(outer,shot)
        else if(duration()>0L) {
            panel.translationY=context.resources.displayMetrics.heightPixels.toFloat()
            panel.animate().translationY(0f).setDuration(420).setInterpolator(slideCurve).start()
            fadeDim(dialog.window,0f,.48f,360)
        }
        return dialog
    }
    fun setDone(dialog:Dialog,label:String=tr("Xong"),enabled:Boolean=true,applyOnBack:Boolean=true,action:()->Unit) {
        dialog.window?.decorView?.findViewWithTag<Button>("reference_done")?.apply {
            visibility=View.VISIBLE
            text=label;isEnabled=enabled;alpha=if(enabled) 1f else .35f;setOnClickListener { action() }
        }
        (dialog as? Sheet)?.backAction=if(applyOnBack && enabled) action else null
    }
    /** The one card of the app: glass on a sky, a quiet plate elsewhere. */
    private fun View.formCard(parent:LinearLayout) {
        background=lineGroupFill(parent)
        if(parent.onSky()) LiquidGlass.card(this,R_CARD,if(theme==AppTheme.LIGHT) 0xB8FFFFFF.toInt() else if(rain) 0x7A1C2434 else 0x801A1B24.toInt(),if(theme==AppTheme.LIGHT) Color.WHITE else GROUP)
        clipToOutline=true
    }
    /** The mark where one types wears the accent, not the blue of the system. */
    fun caret(field:EditText) { if(Build.VERSION.SDK_INT>=29) field.textCursorDrawable=field.textCursorDrawable?.mutate()?.apply { setTint(ACCENT) } }
    /** A box to type in is a card like any other (Q-221). */
    fun addField(parent:LinearLayout,field:EditText,height:Int=-2) {
        parent.addView(field,LinearLayout.LayoutParams(-1,height));field.formCard(parent);caret(field)
        val side=dp(parent.context,CARD_PAD_H);val high=dp(parent.context,12f);field.setPadding(side,high,side,high)
    }
    /** The ground of quiet buttons, and of cards on a sheet that is dark itself. */
    val QUIET get()=if(theme==AppTheme.LIGHT) Color.argb(20,30,25,20) else Color.argb(24,255,255,255)
    /** The confirm capsule in a page header: 40 dp tall visually, 48 dp touch target, bold 16 sp on the accent. */
    fun headerButton(context:Context,label:String,onClick:()->Unit):Button = Button(context).apply {
        text=label;isAllCaps=false;textSize=TEXT_ROW;setTextColor(ON_ACCENT)
        typeface=Typeface.create("sans-serif",Typeface.BOLD)
        val inset=dp(context,4f)
        background=android.graphics.drawable.InsetDrawable(shape(context,ACCENT,ROUND),0,inset,0,inset)
        stateListAnimator=null;gravity=Gravity.CENTER
        val min=dp(context,48f)
        minWidth=min;minimumWidth=min;minHeight=min;minimumHeight=min
        setPadding(dp(context,16f),0,dp(context,16f),0)
        setOnClickListener { press(this);onClick() }
    }
    /** The one button with a ground of its own (Q-221): a capsule, in the accent when it does what the page is for. */
    fun button(context:Context,label:String,main:Boolean=true,act:(Button)->Unit)=Button(context).apply {
        text=label;isAllCaps=false;textSize=TEXT_ROW;setTextColor(if(main) ON_ACCENT else TEXT);typeface=Typeface.create("sans-serif",Typeface.BOLD)
        background=shape(context,if(main) ACCENT else QUIET,ROUND);stateListAnimator=null;gravity=Gravity.CENTER
        minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
        setOnClickListener { press(this);act(this) }
    }
    /** Inside a row that opened in place: rows without boxes, lines or icons of their own. */
    private fun folded(parent:View)=Fold.holds(parent)
    private fun divider(parent:LinearLayout) {
        if(parent.childCount==0 || folded(parent)) return
        parent.addView(View(parent.context).apply { setBackgroundColor(SEPARATOR) },LinearLayout.LayoutParams(-1,dp(parent.context,.5f).coerceAtLeast(1)).apply { marginStart=dp(parent.context,CARD_PAD_H) })
    }
    /** Labelled 0–100 % slider; live reports every step, otherwise only on release. */
    fun slider(parent:LinearLayout,label:String,level:Int,live:Boolean=false,onChange:(Int)->Unit):LinearLayout {
        divider(parent)
        val context=parent.context
        val box=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        val title=text(context,"$label · $level%",TEXT_ROW).apply { tag=TAG_ROW_TITLE;setPadding(dp(context,CARD_PAD_H),dp(context,12f),dp(context,CARD_PAD_H),0) }
        box.addView(title)
        box.addView(SeekBar(context).apply {
            max=100;progress=level;contentDescription=label
            val grad=ACCENT_GRADIENT
            if(grad!=null) {
                val trackH=dp(context,4f);val r=trackH/2f
                val bg=GradientDrawable().apply { setColor(Color.argb(55,255,255,255));cornerRadius=r;setSize(-1,trackH) }
                val fill=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,grad).apply { cornerRadius=r;setSize(-1,trackH) }
                val clip=android.graphics.drawable.ClipDrawable(fill,Gravity.START,android.graphics.drawable.ClipDrawable.HORIZONTAL)
                val layers=android.graphics.drawable.LayerDrawable(arrayOf(bg,clip)).apply {
                    setId(0,android.R.id.background);setId(1,android.R.id.progress)
                }
                progressDrawable=layers
                thumbTintList=ColorStateList.valueOf(ACCENT)
            } else {
                progressTintList=ColorStateList.valueOf(ACCENT);thumbTintList=progressTintList
            }
            setPadding(dp(context,CARD_PAD_H),dp(context,8f),dp(context,CARD_PAD_H),dp(context,16f))
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean) { title.text="$label · $value%";if(live && fromUser) onChange(value) }
                override fun onStartTrackingTouch(bar:SeekBar) {}
                override fun onStopTrackingTouch(bar:SeekBar) { if(!live) onChange(bar.progress) }
            })
        })
        parent.addView(box);return box
    }
    /** Grey line under a group that says what it does. */
    fun lineNote(parent:LinearLayout,value:String):TextView=text(parent.context,value,TEXT_BODY,LINE_MUTED).apply {
        tag="line_note";setLineSpacing(dp(context,2f).toFloat(),1f);if(Build.VERSION.SDK_INT>=29) breakStrategy=android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
        val side=dp(context,if(folded(parent) || parent.background!=null) 16f else 4f) // in line with the caption, or with the rows of its card
        setPadding(side,dp(context,8f),side,0)
        parent.addView(this,LinearLayout.LayoutParams(-1,-2))
    }
    /** Stands in for a wallpaper, so glass has something to show. */
    fun wallpaper(context:Context,radius:Float)=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(64,98,170),Color.rgb(150,84,140),Color.rgb(226,148,96))).apply { cornerRadius=dp(context,radius).toFloat() }
    /** Q-191: a choice laid out inside a fold: a picture of what each one looks like, or a chip with its name. The chosen one wears the accent. */
    fun tiles(parent:LinearLayout,names:List<String>,selected:Int,columns:Int,preview:((Int)->android.graphics.drawable.Drawable)?=null,onPick:(Int)->Unit) {
        val context=parent.context;val cells=mutableListOf<LinearLayout>()
        fun mark(chosen:Int) = cells.forEachIndexed { i,cell ->
            val on=i==chosen;cell.isSelected=on
            val label=cell.getChildAt(cell.childCount-1) as TextView
            if(preview!=null) {
                cell.getChildAt(0).foreground=GradientDrawable().apply { cornerRadius=dp(context,R_TILE).toFloat();setStroke(dp(context,if(on) 2f else 1f),if(on) ACCENT else LINE_DIVIDER) }
                label.setTextColor(if(on) TEXT else LINE_MUTED);label.typeface=Typeface.create("sans-serif",if(on) Typeface.BOLD else Typeface.NORMAL)
            } else { cell.background=if(on) accentGradientDrawable(context,R_TILE) else shape(context,CONTROL,R_TILE);label.setTextColor(if(on) ON_ACCENT else TEXT) }
        }
        val box=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(context,12f),dp(context,4f),dp(context,12f),dp(context,8f)) }
        names.indices.chunked(columns).forEach { line ->
            val row=LinearLayout(context)
            for(n in 0 until columns) {
                val i=line.getOrNull(n)
                val cell=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER }
                if(i!=null) {
                    cell.tag="choice_$i";cell.contentDescription=names[i];cell.isClickable=true;cell.isFocusable=true
                    preview?.let {
                        cell.addView(ImageView(context).apply { background=wallpaper(context,R_TILE);setImageDrawable(it(i));clipToOutline=true;outlineProvider=ViewOutlineProvider.BACKGROUND },dp(context,if(columns>4) 44f else 58f).let { LinearLayout.LayoutParams(it,it) })
                    }
                    cell.addView(text(context,names[i],if(preview!=null) 12f else 14f).apply { gravity=Gravity.CENTER;maxLines=if(preview!=null) 2 else 1;ellipsize=android.text.TextUtils.TruncateAt.END },
                        LinearLayout.LayoutParams(-1,-2).apply { if(preview!=null) topMargin=dp(context,4f) })
                    cell.setOnClickListener { press(cell);mark(i);onPick(i) }
                    cells+=cell
                }
                row.addView(cell,LinearLayout.LayoutParams(0,if(preview!=null) -2 else dp(context,42f),1f).apply { val side=if(preview!=null) 0 else dp(context,4f);setMargins(side,dp(context,4f),side,dp(context,if(preview!=null) 8f else 4f)) })
            }
            box.addView(row,LinearLayout.LayoutParams(-1,-2))
        }
        mark(selected);parent.addView(box,LinearLayout.LayoutParams(-1,-2))
    }
    /** Q-258 #3: container that slides a single accent selection pill across cells with zero allocations in onDraw. */
    internal open class SlidingPillLayout(context:Context,private val pillRadiusDp:Float):LinearLayout(context) {
        private val pillPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style=android.graphics.Paint.Style.FILL }
        private val pillRect=android.graphics.RectF()
        internal var pillLeft=0f; private set
        internal var pillRight=0f; private set
        internal var pillShown=false; private set
        private var selectedIndex=-1
        private var slideAnim:ValueAnimator?=null
        init { setWillNotDraw(false) }

        fun selectPill(index:Int,animate:Boolean=true) {
            selectedIndex=index
            slideAnim?.cancel();slideAnim=null
            if(index !in 0 until childCount) { pillShown=false;invalidate();return }
            val target=getChildAt(index)
            if(target.width<=0) { pillShown=false;invalidate();return }
            val toL=target.left.toFloat();val toR=target.right.toFloat()
            val ms=if(animate && pillShown && isLaidOut) motion(240L) else 0L
            if(ms==0L) {
                pillLeft=toL;pillRight=toR;pillShown=true;invalidate();return
            }
            val fromL=pillLeft;val fromR=pillRight
            pillShown=true
            slideAnim=ValueAnimator.ofFloat(0f,1f).apply {
                duration=ms;interpolator=EASE_OUT
                addUpdateListener {
                    val f=it.animatedValue as Float
                    pillLeft=fromL+(toL-fromL)*f
                    pillRight=fromR+(toR-fromR)*f
                    invalidate()
                }
                start()
            }
        }

        override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
            super.onLayout(changed,l,t,r,b)
            if(slideAnim?.isRunning!=true && selectedIndex in 0 until childCount) {
                val target=getChildAt(selectedIndex)
                if(target.width>0) { pillLeft=target.left.toFloat();pillRight=target.right.toFloat();pillShown=true }
            }
        }

        override fun onDetachedFromWindow() { slideAnim?.cancel();slideAnim=null;super.onDetachedFromWindow() }

        override fun onDraw(canvas:Canvas) {
            super.onDraw(canvas)
            if(!pillShown || pillRight<=pillLeft || selectedIndex !in 0 until childCount) return
            val target=getChildAt(selectedIndex)
            val r=minOf(dp(context,pillRadiusDp).toFloat(),target.height/2f)
            pillPaint.color=ACCENT
            pillRect.set(pillLeft,target.top.toFloat(),pillRight,target.bottom.toFloat())
            canvas.drawRoundRect(pillRect,r,r,pillPaint)
        }
    }
    /** One of a few (Q-217): the chosen cell is filled like the tiles of the widget settings. [side]: the margin to the edges, 16 inside a card.
     * [radius]/[boxRadius]/[tags]: the light switcher of the settings page (c2-8) wears full pills and the tags of the themes. */
    fun segments(parent:LinearLayout,options:List<String>,selected:Int,side:Float=16f,bottom:Float=12f,radius:Float=R_TILE,boxRadius:Float=R_CARD,tags:List<String>?=null,onPick:(Int)->Unit):LinearLayout {
        val context=parent.context
        val box=SlidingPillLayout(context,radius).apply { background=shape(context,QUIET,boxRadius);setPadding(dp(context,4f),dp(context,4f),dp(context,4f),dp(context,4f)) }
        val cells=mutableListOf<TextView>()
        fun mark(on:Int,animate:Boolean) {
            cells.forEachIndexed { i,cell ->
                cell.isSelected=i==on
                cell.background=null;cell.setTextColor(if(i==on) ON_ACCENT else TEXT)
                cell.typeface=Typeface.create(if(i==on) "sans-serif-medium" else "sans-serif",Typeface.NORMAL)
            }
            box.selectPill(on,animate)
        }
        options.forEachIndexed { i,label ->
            val cell=text(context,label,14f,TEXT).apply {
                tag=tags?.getOrNull(i) ?: "segment_$i";gravity=Gravity.CENTER;maxLines=1;setPadding(dp(context,4f),0,dp(context,4f),0);minHeight=dp(context,44f);minWidth=dp(context,44f);isFocusable=true
                setOnClickListener { if(!isSelected) { press(this);mark(i,animate=true);onPick(i) } }
            }
            cells+=cell;box.addView(cell,LinearLayout.LayoutParams(if(options.size>3) -2 else 0,dp(context,44f),1f)) // many cells: each as wide as its word needs
        }
        mark(selected,animate=false)
        parent.addView(box,LinearLayout.LayoutParams(-1,-2).apply { setMargins(dp(context,side),dp(context,4f),dp(context,side),dp(context,bottom)) })
        // All words of the row in one size: 14, or 12 when they do not fit.
        val shared=options.size>3
        box.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ ->
            if(cells.any { it.width==0 }) return@addOnLayoutChangeListener
            val need=widths(context,options,TEXT_BODY);val pads=cells.map { it.paddingLeft+it.paddingRight }
            val fits=if(shared) need.indices.sumOf { maxOf(need[it]+pads[it],dp(context,44f).toFloat()).toDouble() }<=box.width-box.paddingLeft-box.paddingRight else cells.indices.all { need[it]+pads[it]<=cells[it].width }
            val size=if(fits) TEXT_BODY else TEXT_SUBTITLE
            if(kotlin.math.abs(cells[0].textSize-size*context.resources.displayMetrics.scaledDensity)>.5f) box.post { cells.forEach { it.textSize=size } }
        }
        return box
    }
    /** One day to pick: how many days are left, its name and date, and a tick at the end. */
    fun pickRow(parent:LinearLayout,event:Event,checked:Boolean,onDays:(()->Unit)?=null,detail:String=Countdown.shortDate(event),onChange:(Boolean)->Unit):CheckBox {
        val context=parent.context
        if(parent.childCount>0) parent.addView(View(context).apply { setBackgroundColor(LINE_DIVIDER) },LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(context,74f) })
        val count=WidgetRenderer.posterCount(event,java.time.Clock.systemDefaultZone());val word=count.unit.isEmpty()
        val row=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(context,62f);background=rowBackground() }
        val days=text(context,"",12f,LINE_MUTED).apply {
            tag="pick_days";gravity=Gravity.CENTER;maxLines=2
            val top=if(word) "0" else count.value;val foot=if(word) Lang.unit(CountUnit.DAYS,0) else if(Countdown.occurrence(event).past) tr("đã qua") else count.unit
            text=android.text.SpannableString(top+"\n"+foot).apply {
                setSpan(android.text.style.AbsoluteSizeSpan(if(top.length>3) 16 else 20,true),0,top.length,0)
                setSpan(android.text.style.StyleSpan(Typeface.BOLD),0,top.length,0);setSpan(android.text.style.ForegroundColorSpan(TEXT),0,top.length,0)
            }
            if(onDays!=null) { isFocusable=true;contentDescription=tr("Đổi hạn")+": "+Countdown.eventDate(event);setOnClickListener { press(this);onDays() } }
        }
        row.addView(days,LinearLayout.LayoutParams(dp(context,74f),-1).apply { gravity=Gravity.CENTER_VERTICAL })
        val box=tickBox(context).apply {
            text=android.text.SpannableString(event.title+"\n"+detail).apply {
                setSpan(android.text.style.StyleSpan(Typeface.BOLD),0,event.title.length,0)
                setSpan(android.text.style.AbsoluteSizeSpan(12,true),event.title.length+1,length,0);setSpan(android.text.style.ForegroundColorSpan(LINE_MUTED),event.title.length+1,length,0)
            }
            textSize=TEXT_ROW;setTextColor(TEXT);setLineSpacing(dp(context,2f).toFloat(),1f)
            gravity=Gravity.CENTER_VERTICAL;minHeight=dp(context,62f);setPadding(0,dp(context,8f),dp(context,12f),dp(context,8f))
            isChecked=checked;setOnCheckedChangeListener { _,on -> onChange(on) }
            background=null
        }
        row.setAddStatesFromChildren(true) // the whole line lights up, not only the words
        row.addView(box,LinearLayout.LayoutParams(0,-2,1f))
        parent.addView(row,LinearLayout.LayoutParams(-1,-2))
        return box
    }
    internal const val TICK_CLOSE_MS=240L
    internal const val TICK_OPEN_MS=180L
    /** Q-258 #5: shared zero-alloc eclipse-closing tick with one crisp gleam pulse on completion. */
    internal fun drawEclipseTick(
        canvas:Canvas,
        cx:Float,
        cy:Float,
        radius:Float,
        at:Float,
        gleam:Float,
        ringColor:Int,
        d:Float,
        paint:android.graphics.Paint,
        path:android.graphics.Path
    ) {
        val baseStroke=1.6f*d
        paint.alpha=255
        paint.style=android.graphics.Paint.Style.STROKE
        paint.strokeWidth=baseStroke
        paint.color=ringColor
        canvas.drawCircle(cx,cy,(radius-baseStroke/2f).coerceAtLeast(0.5f),paint)
        if(at>0f) {
            val close=(at/0.72f).coerceIn(0f,1f)
            paint.color=ACCENT
            if(close>=0.99f) {
                paint.style=android.graphics.Paint.Style.FILL
                canvas.drawCircle(cx,cy,radius,paint)
            } else {
                val strokeW=baseStroke+(radius-baseStroke)*close
                val ringR=(radius-strokeW/2f).coerceAtLeast(0.5f)
                paint.style=android.graphics.Paint.Style.STROKE
                paint.strokeWidth=strokeW
                canvas.drawCircle(cx,cy,ringR,paint)
            }
            val mark=((at-0.52f)/0.48f).coerceIn(0f,1f)
            if(mark>0f) {
                val x0=cx-radius*0.36f;val y0=cy+radius*0.04f
                val x1=cx-radius*0.10f;val y1=cy+radius*0.32f
                val x2=cx+radius*0.40f;val y2=cy-radius*0.28f
                val s1=(mark/0.42f).coerceIn(0f,1f)
                path.reset()
                path.moveTo(x0,y0)
                path.lineTo(x0+(x1-x0)*s1,y0+(y1-y0)*s1)
                if(mark>0.42f) {
                    val s2=((mark-0.42f)/0.58f).coerceIn(0f,1f)
                    path.lineTo(x1+(x2-x1)*s2,y1+(y2-y1)*s2)
                }
                paint.style=android.graphics.Paint.Style.STROKE
                paint.strokeWidth=2.1f*d
                paint.strokeCap=android.graphics.Paint.Cap.ROUND
                paint.strokeJoin=android.graphics.Paint.Join.ROUND
                paint.color=ON_ACCENT
                canvas.drawPath(path,paint)
            }
            if(gleam>0f && gleam<1f) {
                val pulse=kotlin.math.sin(Math.PI*gleam).toFloat().coerceAtLeast(0f)
                val gleamR=radius+3.5f*d*gleam
                paint.style=android.graphics.Paint.Style.STROKE
                paint.strokeWidth=1.25f*d
                paint.color=if(theme==AppTheme.LIGHT) ACCENT else 0xFFFFE9CF.toInt()
                paint.alpha=(195*pulse).toInt()
                canvas.drawCircle(cx,cy,gleamR,paint)
                paint.alpha=255
            }
        }
    }
    /** A choice with a round tick at the end of its row, or [atStart] for things to do. */
    internal fun tickBox(context:Context,atStart:Boolean=false)=CheckBox(context).apply {
        buttonDrawable=null;background=rowBackground();gravity=Gravity.CENTER_VERTICAL
        val tick=Tick(context)
        setCompoundDrawablesRelativeWithIntrinsicBounds(tick.takeIf { atStart },null,tick.takeIf { !atStart },null);compoundDrawablePadding=dp(context,12f)
    }
    internal class Tick(context:Context):android.graphics.drawable.Drawable() {
        private val d=context.resources.displayMetrics.density
        private val u=dp(context,24f)/24f
        private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val mark=android.graphics.Path()
        private var goal=-1f
        internal var at=0f; private set
        internal var gleam=0f; private set
        private var run:ValueAnimator?=null
        override fun getIntrinsicWidth()=(24*u).toInt()
        override fun getIntrinsicHeight()=(24*u).toInt()
        override fun isStateful()=true
        override fun onStateChange(state:IntArray):Boolean {
            val to=if(android.R.attr.state_checked in state) 1f else 0f
            if(to==goal) return false
            val first=goal<0f;goal=to;run?.cancel();run=null
            val ms=if(first) 0L else motion(if(to>0.5f) TICK_CLOSE_MS else TICK_OPEN_MS)
            if(ms==0L) { at=to;gleam=0f;invalidateSelf();return true }
            val closing=to>0.5f
            run=ValueAnimator.ofFloat(at,to).apply {
                duration=ms;interpolator=if(closing) EASE_OUT else EASE_IN
                addUpdateListener {
                    at=it.animatedValue as Float
                    gleam=if(closing) ((it.animatedFraction-0.55f)/0.45f).coerceIn(0f,1f) else 0f
                    invalidateSelf()
                }
                addListener(object:AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation:Animator) { if(run===animation) { gleam=0f;invalidateSelf() } }
                })
                start()
            }
            invalidateSelf();return true
        }
        override fun draw(c:Canvas) {
            val cx=bounds.exactCenterX();val cy=bounds.exactCenterY()
            val radius=10f*u
            drawEclipseTick(c,cx,cy,radius,at,gleam,LINE_MUTED,d,p,mark)
        }
        override fun setAlpha(alpha:Int) {}
        override fun setColorFilter(cf:android.graphics.ColorFilter?) {}
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    private fun View.onSky()=rootView.findViewWithTag<View>("form_sky")!=null
    private fun View.inPanel()=rootView.findViewWithTag<View>("bottom_sheet_panel")!=null
    private fun View.inForm()=onSky() || inPanel()

    private fun LineRow.styleFoldRow() {
        styleFormRow();minimumHeight=dp(context,46f)
        titleView.typeface=Typeface.create("sans-serif",Typeface.NORMAL)
        setPadding(paddingLeft,dp(context,8f),paddingRight,dp(context,8f))
    }
    private fun LineRow.styleFormRow() {
        minimumHeight=dp(context,52f)
        titleView.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        form=true
        iconView.setColorFilter(titleView.currentTextColor)
        (iconView.layoutParams as LinearLayout.LayoutParams).apply {
            width=dp(context,20f);height=width;marginEnd=dp(context,8f)
        }
    }

    /** Row showing its level; tapping it opens a 0..100 slider under the row. 0 reads "Tắt". */
    fun lineGroupFill(parent:LinearLayout)=shape(parent.context,if(parent.inPanel()) QUIET else if(theme==AppTheme.LIGHT) groupColor(parent) else LINE_GROUP_BG,if(parent.inForm()) R_CARD else R_TILE).apply {
        if(theme==AppTheme.DAWN) setStroke(1,DawnArt.CARD_STROKE)
        else if(theme==AppTheme.LIGHT) setStroke(1,SEPARATOR)
    }
    fun lineGroup(parent:LinearLayout):LinearLayout = LinearLayout(parent.context).apply {
        orientation=LinearLayout.VERTICAL
        // Q-185: in a fold the card is the one around it; no box inside a box.
        if(folded(parent)) { parent.addView(this,LinearLayout.LayoutParams(-1,-2));return@apply }
        formCard(parent)
        parent.addView(this,LinearLayout.LayoutParams(-1,-2))
    }
    fun lineDivider(parent:LinearLayout,icon:Boolean=true) {
        if(parent.childCount==0 || folded(parent)) return
        parent.addView(View(parent.context).apply { setBackgroundColor(LINE_DIVIDER) },LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(parent.context,if(!icon) 16f else if(parent.inForm()) 44f else 54f) })
    }
    /** The one way a group is named, on every page (Q-217). */
    fun TextView.caption() { textSize=TEXT_SUBTITLE;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL);isAllCaps=true;letterSpacing=.16f }
    fun lineSection(parent:LinearLayout,title:String,helpMessage:String?=null,topDp:Float=16f,trailing:View?=null):LinearLayout {
        val context=parent.context
        val row=LinearLayout(context).apply {
            tag=SECTION;orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            if(folded(parent)) setPadding(dp(context,16f),dp(context,minOf(topDp,12f)),dp(context,16f),dp(context,4f))
            else setPadding(dp(context,4f),dp(context,topDp),dp(context,4f),dp(context,8f))
        }
        // The first name of a page inside a page stands on the red of the sky (BUG-84).
        row.addView(text(context,title,TEXT_SUBTITLE,if(parent.childCount==0 && !folded(parent) && parent.onSky()) TEXT else LINE_MUTED).apply {
            tag=TAG_SECTION_TITLE;caption();maxLines=if(resources.configuration.fontScale>=1.2f) 2 else 1;ellipsize=android.text.TextUtils.TruncateAt.END
        },LinearLayout.LayoutParams(0,-2,1f))
        if(helpMessage!=null) {
            val helpBtn=FrameLayout(context).apply {
                tag="section_help";contentDescription=tr("Hướng dẫn");isClickable=true;isFocusable=true
                addView(ImageView(context).apply {
                    setImageDrawable(tintedLineDrawable(context,R.drawable.ic_line_help,LINE_MUTED))
                    scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },FrameLayout.LayoutParams(dp(context,20f),dp(context,20f),Gravity.CENTER))
                setOnClickListener { press(this);popover(this,helpMessage) }
            }
            row.addView(helpBtn,LinearLayout.LayoutParams(dp(context,40f),dp(context,40f)).apply { marginEnd=-dp(context,4f) })
        }
        if(trailing!=null) row.addView(trailing)
        parent.addView(row,LinearLayout.LayoutParams(-1,-2))
        return row
    }
    fun lineRow(
        parent:LinearLayout,
        title:String,
        value:String="",
        icon:Int=0,
        chevron:Boolean=true,
        titleColor:Int?=null,
        onClick:(()->Unit)?=null
    ):LineRow {
        lineDivider(parent,icon!=0)
        val inside=folded(parent)
        return LineRow(parent.context,title,value,if(inside) 0 else icon,chevron,titleColor).apply {
            if(inside) styleFoldRow() else if(parent.inForm()) styleFormRow()
            if(onClick!=null) setOnClickListener { press(this);onClick() }
            else { isClickable=false;isFocusable=false }
            layoutParams=LinearLayout.LayoutParams(-1,-2)
            parent.addView(this)
        }
    }
    fun lineSelectorRow(
        parent:LinearLayout,
        title:String,
        value:String="",
        icon:Int=0,
        onClick:()->Unit
    ):LineRow {
        lineDivider(parent,icon!=0)
        val inside=folded(parent)
        return LineRow(parent.context,title,value,if(inside) 0 else icon,chevron=false,selector=true).apply {
            if(inside) styleFoldRow() else if(parent.inForm()) styleFormRow()
            setOnClickListener { press(this);onClick() }
            layoutParams=LinearLayout.LayoutParams(-1,-2)
            parent.addView(this)
        }
    }
    fun lineToggle(
        parent:LinearLayout,
        title:String,
        checked:Boolean,
        icon:Int=0,
        subtitle:String="",
        divider:Boolean=true,
        onChange:(Boolean)->Unit
    ):Switch {
        if(divider) lineDivider(parent,icon!=0)
        val context=parent.context
        val inside=folded(parent)
        @Suppress("NAME_SHADOWING") val icon=if(inside) 0 else icon
        val form=inside || parent.inForm()
        val iconSize=dp(context,if(form) 20f else 24f)
        val gap=dp(context,if(form) 8f else 12f)
        fun mark()=tintedLineDrawable(context,icon,if(form) TEXT else LINE_ICON)
        val titleFont=Typeface.create(if(form && !inside) "sans-serif-medium" else "sans-serif",Typeface.NORMAL)
        fun control()=buildSwitch(context,checked)
        if(subtitle.isBlank()) {
            return control().apply {
                text=title;textSize=TEXT_ROW;setTextColor(TEXT);includeFontPadding=false;background=rowBackground()
                typeface=titleFont
                maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;tag=TAG_ROW_TITLE
                setPadding(dp(context,16f),dp(context,8f),dp(context,16f),dp(context,8f)) // a switch is 31 dp high and is cut by the padding
                minHeight=dp(context,if(inside) 46f else if(form) 52f else 54f);minimumHeight=minHeight
                if(inside) setPadding(paddingLeft,dp(context,4f),paddingRight,dp(context,4f))
                setSwitchPadding(dp(context,12f))
                if(icon!=0) {
                    val drawable=mark()?.apply { setBounds(0,0,iconSize,iconSize) }
                    setCompoundDrawablesRelative(drawable,null,null,null)
                    compoundDrawablePadding=gap
                }
                layoutParams=LinearLayout.LayoutParams(-1,-2)
                setOnCheckedChangeListener { _,v -> onChange(v) }
                parent.addView(this)
            }
        }
        val row=LinearLayout(context).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(context,16f),dp(context,12f),dp(context,16f),dp(context,12f))
            minimumHeight=dp(context,54f);background=rowBackground()
            isClickable=true;isFocusable=true
        }
        if(icon!=0) {
            row.addView(ImageView(context).apply {
                setImageDrawable(mark())
                scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(iconSize,iconSize).apply { marginEnd=gap })
        }
        val labels=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        labels.addView(text(context,title,TEXT_ROW,TEXT).apply {
            tag=TAG_ROW_TITLE;typeface=titleFont;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END
        })
        labels.addView(text(context,subtitle,TEXT_SUBTITLE,LINE_MUTED).apply {
            tag=TAG_ROW_SUBTITLE;maxLines=if(resources.configuration.fontScale>=1.2f) 4 else 2;ellipsize=android.text.TextUtils.TruncateAt.END
        },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(context,4f) })
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(context,if(form) 8f else 12f) })
        if(inside) { row.minimumHeight=dp(context,56f);row.setPadding(row.paddingLeft,dp(context,8f),row.paddingRight,dp(context,8f)) }
        else if(form) row.minimumHeight=dp(context,72f)
        val control=control().apply {
            contentDescription=title;setOnCheckedChangeListener { _,v -> onChange(v) }
        }
        row.addView(control,LinearLayout.LayoutParams(-2,-2))
        row.setOnClickListener { press(row);control.toggle() }
        parent.addView(row,LinearLayout.LayoutParams(-1,-2))
        return control
    }
    internal fun formSwitch(context:Context,checked:Boolean)=buildSwitch(context,checked)
    internal fun rowSwitch(context:Context,checked:Boolean)=buildSwitch(context,checked)
    internal fun blendColor(t:Float,from:Int,to:Int):Int {
        val f=t.coerceIn(0f,1f)
        val a=(Color.alpha(from)+(Color.alpha(to)-Color.alpha(from))*f).toInt()
        val r=(Color.red(from)+(Color.red(to)-Color.red(from))*f).toInt()
        val g=(Color.green(from)+(Color.green(to)-Color.green(from))*f).toInt()
        val b=(Color.blue(from)+(Color.blue(to)-Color.blue(from))*f).toInt()
        return Color.argb(a,r,g,b)
    }
    /** Q-258 #1: switch track + knob that swells horizontally on press, shrinks on release, and slides with the finger even when glass is off. */
    internal class SwitchKnobDrawable(private val context:Context,checked:Boolean):GradientDrawable() {
        private val ink=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        internal var position=if(checked) 1f else 0f; private set
        internal var press=0f; private set
        internal var dragging=false
        private var target=position
        private var moveAnim:ValueAnimator?=null
        private var pressAnim:ValueAnimator?=null
        internal var attached=false
        init { setSize(dp(context,51f),dp(context,31f)) }
        override fun isStateful()=true
        fun press(down:Boolean,animate:Boolean=true) {
            val to=if(down) 1f else 0f
            pressAnim?.cancel();pressAnim=null
            val ms=if(animate) motion(if(down) 180L else 150L) else 0L
            if(ms==0L) { press=to;invalidateSelf();return }
            pressAnim=ValueAnimator.ofFloat(press,to).apply {
                duration=ms;interpolator=EASE_OUT
                addUpdateListener { press=it.animatedValue as Float;invalidateSelf() }
                start()
            }
        }
        fun dragTo(pos:Float) {
            dragging=true;moveAnim?.cancel();moveAnim=null
            position=pos.coerceIn(0f,1f);target=position;invalidateSelf()
        }
        fun settle(checked:Boolean,animate:Boolean=true) {
            dragging=false
            val next=if(checked) 1f else 0f
            target=next;moveAnim?.cancel();moveAnim=null
            val ms=if(animate && attached) motion(220L) else 0L
            if(ms==0L) { position=next;invalidateSelf();return }
            moveAnim=ValueAnimator.ofFloat(position,next).apply {
                duration=ms;interpolator=EASE_OUT
                addUpdateListener { position=it.animatedValue as Float;invalidateSelf() }
                start()
            }
        }
        fun stop() { moveAnim?.cancel();moveAnim=null;pressAnim?.cancel();pressAnim=null }
        override fun onStateChange(stateSet:IntArray):Boolean {
            if(dragging) return false
            val next=if(android.R.attr.state_checked in stateSet) 1f else 0f
            if(next==target && moveAnim?.isRunning!=true) return false
            settle(next==1f,animate=attached)
            return true
        }
        override fun draw(canvas:Canvas) {
            val r=bounds.height()/2f
            if(r<=0f) return
            val off=if(theme==AppTheme.LIGHT) 0x40787880 else 0x66888893
            ink.color=blendColor(position,off,ACCENT)
            canvas.drawRoundRect(bounds.left.toFloat(),bounds.top.toFloat(),bounds.right.toFloat(),bounds.bottom.toFloat(),r,r,ink)
            val travelStretch=if(moveAnim?.isRunning==true) kotlin.math.sin(Math.PI*position).toFloat().coerceAtLeast(0f)*0.45f else 0f
            val swell=maxOf(press,travelStretch)
            val knob=r-dp(context,2f)
            val w=knob*(1f+0.32f*swell)
            val h=knob*(1f+(if(LiquidGlass.level>0) 0.14f else 0.04f)*swell)
            val pad=r-knob
            val minX=bounds.left+pad+w
            val maxX=(bounds.right-pad-w).coerceAtLeast(minX)
            val x=minX+(maxX-minX)*position
            ink.color=blendColor(position,Color.WHITE,ON_ACCENT)
            if(LiquidGlass.level>0 && swell>0.05f) ink.alpha=(255*(1f-0.55f*swell)).toInt()
            canvas.drawRoundRect(x-w,bounds.exactCenterY()-h,x+w,bounds.exactCenterY()+h,h,h,ink)
            ink.alpha=255
            if(LiquidGlass.level>0 && swell>0.05f) {
                ink.color=Color.WHITE;ink.alpha=(210*swell).toInt()
                ink.style=android.graphics.Paint.Style.STROKE;ink.strokeWidth=dp(context,1f).toFloat()
                canvas.drawRoundRect(x-w,bounds.exactCenterY()-h,x+w,bounds.exactCenterY()+h,h,h,ink)
                ink.style=android.graphics.Paint.Style.FILL;ink.alpha=255
            }
        }
    }
    internal class MotionSwitch(context:Context,checked:Boolean):Switch(context,null,0,R.style.BareSwitch) {
        internal val knob=SwitchKnobDrawable(context,checked)
        private val slop=minOf(android.view.ViewConfiguration.get(context).scaledTouchSlop,dp(context,6f))
        private val travel=dp(context,24f).toFloat().coerceAtLeast(1f)
        private var downX=0f;private var downY=0f;private var startPos=0f;private var moved=false
        init {
            isChecked=checked
            showText=false
            switchMinWidth=dp(context,51f)
            splitTrack=false
            trackTintList=null
            thumbTintList=null
            thumbDrawable=shape(context,Color.TRANSPARENT,0f).apply { setSize(dp(context,24f),dp(context,31f)) }
            trackDrawable=knob
        }
        override fun onAttachedToWindow() { super.onAttachedToWindow();knob.attached=true }
        override fun onDetachedFromWindow() { knob.attached=false;knob.stop();super.onDetachedFromWindow() }
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev:android.view.MotionEvent):Boolean {
            if(!isEnabled) return super.onTouchEvent(ev)
            when(ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX=ev.x;downY=ev.y;startPos=knob.position;moved=false
                    knob.press(true)
                    isPressed=true
                    return true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx=ev.x-downX;val dy=ev.y-downY
                    if(!moved && kotlin.math.abs(dx)>slop && kotlin.math.abs(dx)>=kotlin.math.abs(dy)) {
                        moved=true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if(moved) knob.dragTo(startPos+dx/travel)
                    return true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    isPressed=false
                    knob.press(false)
                    if(moved) {
                        val want=knob.position>=0.5f
                        knob.dragging=false
                        if(isChecked!=want) isChecked=want else knob.settle(want)
                    } else {
                        performClick()
                    }
                    moved=false
                    return true
                }
                android.view.MotionEvent.ACTION_CANCEL -> {
                    isPressed=false;moved=false
                    knob.press(false)
                    knob.settle(isChecked)
                    return true
                }
            }
            return super.onTouchEvent(ev)
        }
    }
    private fun buildSwitch(context:Context,checked:Boolean):Switch = MotionSwitch(context,checked)
    fun toggle(parent:LinearLayout,label:String,checked:Boolean,icon:String="",subtitle:String="",onChange:(Boolean)->Unit):Switch {
        divider(parent)
        val context=parent.context
        if(subtitle.isBlank()) {
            return buildSwitch(context,checked).apply {
                text=label;textSize=TEXT_ROW;setTextColor(TEXT);includeFontPadding=false;background=rowBackground()
                typeface=Typeface.create("sans-serif",Typeface.NORMAL)
                maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;tag=TAG_ROW_TITLE
                setPadding(dp(context,CARD_PAD_H),dp(context,12f),dp(context,CARD_PAD_H),dp(context,12f))
                minHeight=dp(context,ROW_MIN_HEIGHT);minimumHeight=minHeight
                setSwitchPadding(dp(context,12f))
                if(icon.isNotBlank()) { setCompoundDrawablesRelative(BadgeDrawable(context,icon).apply { setBounds(0,0,dp(context,29f),dp(context,29f)) },null,null,null);compoundDrawablePadding=dp(context,12f) }
                layoutParams=LinearLayout.LayoutParams(-1,-2);setOnCheckedChangeListener { _,v -> onChange(v) };parent.addView(this)
            }
        }
        val row=LinearLayout(context).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(context,CARD_PAD_H),dp(context,12f),dp(context,CARD_PAD_H),dp(context,12f))
            minimumHeight=dp(context,ROW_MIN_HEIGHT);background=rowBackground()
            isClickable=true;isFocusable=true
        }
        if(icon.isNotBlank()) row.addView(BadgeView(context,icon),LinearLayout.LayoutParams(dp(context,29f),dp(context,29f)).apply { marginEnd=dp(context,12f) })
        val labels=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        labels.addView(text(context,label,TEXT_ROW,TEXT).apply { tag=TAG_ROW_TITLE;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;setLineSpacing(dp(context,2f).toFloat(),1f) })
        labels.addView(text(context,subtitle,TEXT_SUBTITLE,MUTED).apply { tag=TAG_ROW_SUBTITLE;maxLines=if(resources.configuration.fontScale>=1.2f) 4 else 2;ellipsize=android.text.TextUtils.TruncateAt.END;setLineSpacing(dp(context,2f).toFloat(),1f) },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(context,4f) })
        row.addView(labels,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(context,12f) })
        val control=buildSwitch(context,checked).apply {
            contentDescription=label;setOnCheckedChangeListener { _,v -> onChange(v) }
        }
        row.addView(control,LinearLayout.LayoutParams(-2,-2))
        row.setOnClickListener { press(row);control.toggle() }
        parent.addView(row,LinearLayout.LayoutParams(-1,-2))
        return control
    }
    private const val SECTION="reference_section"
    /** Section caption; a help() in the same section puts its "?" at the end of this row. */
    fun section(parent:LinearLayout,title:String) {
        val row=LinearLayout(parent.context).apply { tag=SECTION;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(context,4f),0,dp(context,8f),dp(context,SECTION_GAP)) }
        row.addView(text(parent.context,title,TEXT_SUBTITLE,if(parent.childCount==0 && parent.onSky()) TEXT else MUTED).apply { tag=TAG_SECTION_TITLE;caption();maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END },LinearLayout.LayoutParams(0,-2,1f))
        parent.addView(row,LinearLayout.LayoutParams(-1,-2))
    }
    private class HelpButton(context:Context,var message:String):TextView(context)
    /** Guidance stays out of the way: a small "?" that opens the text in a popover. */
    fun help(parent:LinearLayout,message:String) {
        val context=parent.context
        val header=(parent.childCount-1 downTo 0).map { parent.getChildAt(it) }.firstOrNull { it.tag==SECTION } as? LinearLayout
        if(header==null) { note(parent,message);return } // no heading to hang the mark on
        (header.getChildAt(header.childCount-1) as? HelpButton)?.let { it.message+="\n\n"+message;return }
        val button=HelpButton(context,message).apply {
            text="?";textSize=12f;typeface=Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER;setTextColor(MUTED)
            background=shape(context,CONTROL,ROUND);contentDescription=tr("Hướng dẫn")
            setOnClickListener { popover(this,this.message) }
        }
        header.addView(button,LinearLayout.LayoutParams(dp(context,22f),dp(context,22f)))
        // The mark stays small; a finger gets the whole end of the heading.
        header.addOnLayoutChangeListener { v,_,_,_,_,_,_,_,_ -> header.touchDelegate=android.view.TouchDelegate(android.graphics.Rect(button.left-dp(context,22f),0,v.width,v.height),button) }
    }
    private fun popover(anchor:View,message:String) {
        val context=anchor.context;val screen=context.resources.displayMetrics
        val width=minOf(dp(context,290f),screen.widthPixels-dp(context,32f))
        val body=text(context,message,14f,TEXT).apply {
            setLineSpacing(dp(context,3f).toFloat(),1f);setPadding(dp(context,16f),dp(context,12f),dp(context,16f),dp(context,12f))
            LiquidGlass.popup(this,anchor,R_TILE)
        }
        val popup=PopupWindow(body,width,-2,true).apply { setBackgroundDrawable(null);elevation=dp(context,12f).toFloat();isOutsideTouchable=true }
        body.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED)
        val at=IntArray(2).also { anchor.getLocationOnScreen(it) }
        val x=(at[0]+anchor.width-width).coerceAtLeast(dp(context,16f))
        val y=if(at[1]>screen.heightPixels*.6f) at[1]-body.measuredHeight-dp(context,6f) else at[1]+anchor.height+dp(context,6f)
        popup.showAtLocation(anchor,Gravity.TOP or Gravity.START,x,y)
        if(duration()>0L) { body.pivotX=body.measuredWidth.toFloat();body.pivotY=0f;body.scaleX=.94f;body.scaleY=.94f;body.alpha=0f;body.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).setInterpolator(EASE_OUT).start() }
    }
    fun note(parent:LinearLayout,value:String) { lineNote(parent,value).apply { if(!folded(parent)) setPadding(paddingLeft,paddingTop,paddingRight,dp(context,16f)) } }
    fun choices(
        context:Context,
        title:String,
        items:List<String>,
        selected:Int=-1,
        preview:((Int)->android.graphics.drawable.Drawable?)?=null,
        labelColor:((Int)->Int)?=null,
        note:String="",
        onSelect:(Int)->Unit
    ):Dialog = sheet(context,title) { body,dismiss ->
        val group=lineGroup(body)
        items.forEachIndexed { index,label ->
            val color=labelColor?.invoke(index) ?: TEXT
            lineRow(group,label,if(index==selected) "✓" else "",chevron=false,titleColor=color) { dismiss();onSelect(index) }.apply {
                if(labelColor!=null) checkColor=color
                preview?.invoke(index)?.let { leadingPreview=it }
            }
        }
        if(note.isNotBlank()) note(body,note)
    }
    fun multiChoices(context:Context,title:String,items:List<String>,checked:BooleanArray,onApply:(BooleanArray)->Unit):Dialog {
        val values=checked.copyOf(items.size)
        return bottomSheet(context,title,onDone={ onApply(values) },keepOnBack=true) { body,_ ->
            val group=lineGroup(body)
            items.forEachIndexed { index,label ->
                val check=tickBox(context).apply { text=label;textSize=TEXT_ROW;setTextColor(TEXT);typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL);isChecked=values[index];setPadding(dp(context,CARD_PAD_H),dp(context,12f),dp(context,CARD_PAD_H),dp(context,12f));minHeight=dp(context,52f);setOnCheckedChangeListener { _,on -> values[index]=on } }
                divider(group);group.addView(check,LinearLayout.LayoutParams(-1,-2))
            }
        }
    }
    /** A heading between two buttons gets smaller before it loses letters. */
    fun fitLine(view:TextView) {
        view.maxLines=1;view.ellipsize=android.text.TextUtils.TruncateAt.END
        view.setAutoSizeTextTypeUniformWithConfiguration(11,(view.textSize/view.resources.displayMetrics.scaledDensity).toInt().coerceAtLeast(12),1,android.util.TypedValue.COMPLEX_UNIT_SP)
    }
    /** Q-258 #2: rounded pill fill sweeping left-to-right during a 900 ms hold-to-delete press; zero allocs in draw. */
    internal class HoldFillDrawable:android.graphics.drawable.Drawable() {
        private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style=android.graphics.Paint.Style.FILL }
        private val clip=android.graphics.Path()
        private val rect=android.graphics.RectF()
        internal var progress=0f
            set(value) { val clamped=value.coerceIn(0f,1f);if(field!=clamped) { field=clamped;invalidateSelf() } }
        override fun onBoundsChange(bounds:android.graphics.Rect) {
            rect.set(bounds)
            val r=rect.height()/2f
            clip.reset();clip.addRoundRect(rect,r,r,android.graphics.Path.Direction.CW)
        }
        override fun draw(canvas:Canvas) {
            if(rect.isEmpty) return
            val r=rect.height()/2f
            paint.color=if(theme==AppTheme.LIGHT) 0xFF9C302E.toInt() else 0xFF7A2224.toInt()
            canvas.drawRoundRect(rect,r,r,paint)
            if(progress>0f) {
                canvas.save();canvas.clipPath(clip)
                paint.color=DANGER
                canvas.drawRect(rect.left,rect.top,rect.left+rect.width()*progress,rect.bottom,paint)
                canvas.restore()
            }
        }
        override fun setAlpha(alpha:Int) { paint.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { paint.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    internal const val HOLD_DELETE_MS=900L
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun confirm(
        context:Context,
        title:String,
        message:String,
        positive:String=tr("Xóa"),
        destructive:Boolean=true,
        onCancel:()->Unit={},
        extraLabel:String?=null,
        onExtra:(()->Unit)?=null,
        holdToConfirm:Boolean=false,
        onConfirm:()->Unit
    ):Dialog =
        // One question with two answers: a small sheet, not a page of its own.
        bottomSheet(context,title,positive,onCancel,onConfirm,ask=true,extra=if(extraLabel!=null && onExtra!=null) extraLabel to onExtra else null) { body,dialog ->
            if(message.isNotBlank()) body.addView(text(context,message,14f,MUTED).apply { gravity=Gravity.CENTER;setLineSpacing(dp(context,3f).toFloat(),1f) },LinearLayout.LayoutParams(-1,-2))
            if(destructive) dialog.window?.decorView?.findViewWithTag<Button>("sheet_done")?.apply {
                setTextColor(Color.WHITE)
                if(!holdToConfirm) {
                    background=shape(context,DANGER,ROUND)
                } else {
                    val fill=HoldFillDrawable()
                    background=fill
                    var holding=false;var startMs=0L;var retractAnim:ValueAnimator?=null;var doneFired=false
                    val slop=android.view.ViewConfiguration.get(context).scaledTouchSlop
                    fun stopAll() { holding=false;retractAnim?.cancel();retractAnim=null }
                    fun retract() {
                        holding=false
                        retractAnim?.cancel();retractAnim=null
                        val ms=motion(180L)
                        if(ms==0L) { fill.progress=0f;return }
                        retractAnim=ValueAnimator.ofFloat(fill.progress,0f).apply {
                            duration=ms;interpolator=EASE_OUT
                            addUpdateListener { fill.progress=it.animatedValue as Float }
                            start()
                        }
                    }
                    lateinit var tick:Runnable
                    tick=Runnable {
                        if(!holding || !isAttachedToWindow || !dialog.isShowing || doneFired) return@Runnable
                        val elapsed=android.os.SystemClock.uptimeMillis()-startMs
                        val p=(elapsed/HOLD_DELETE_MS.toFloat()).coerceIn(0f,1f)
                        fill.progress=p
                        if(p>=1f) {
                            holding=false;doneFired=true
                            performHapticFeedback(if(Build.VERSION.SDK_INT>=30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
                            performClick()
                        } else {
                            postDelayed(tick,16L)
                        }
                    }
                    addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v:View) {}
                        override fun onViewDetachedFromWindow(v:View) { removeCallbacks(tick);stopAll() }
                    })
                    setOnTouchListener { v,ev ->
                        when(ev.actionMasked) {
                            android.view.MotionEvent.ACTION_DOWN -> {
                                if(!doneFired) {
                                    retractAnim?.cancel();retractAnim=null
                                    removeCallbacks(tick)
                                    holding=true;startMs=android.os.SystemClock.uptimeMillis()
                                    v.isPressed=true
                                    fill.progress=0f
                                    postDelayed(tick,16L)
                                }
                                true
                            }
                            android.view.MotionEvent.ACTION_MOVE -> {
                                if(holding && (ev.x<-slop || ev.x>v.width+slop || ev.y<-slop || ev.y>v.height+slop)) {
                                    removeCallbacks(tick);v.isPressed=false;retract()
                                }
                                true
                            }
                            android.view.MotionEvent.ACTION_UP,android.view.MotionEvent.ACTION_CANCEL -> {
                                v.isPressed=false
                                if(holding) { removeCallbacks(tick);retract() }
                                true
                            }
                            else -> false
                        }
                    }
                }
            }
        }
    fun showMessage(context:Context,title:String,message:String):Dialog = sheet(context,title) { body,_ -> note(body,message);(body.getChildAt(0) as TextView).setTextColor(TEXT) } // it starts on the sky
    /** One line to type. With [offers] it is a short word: large, in the middle, and a few ready ones below it. */
    fun input(context:Context,title:String,value:String,hint:String,offers:List<String>?=null,onApply:(String)->Unit):Dialog {
        val input=EditText(context).apply { tag="sheet_input";setText(value);this.hint=hint;setTextColor(TEXT);setHintTextColor(MUTED);textSize=TEXT_ROW;maxLines=5 }
        return bottomSheet(context,title,onDone={ onApply(input.text.toString()) },keepOnBack=true) { body,_ ->
            if(offers==null) addField(body,input)
            else {
                input.apply { background=null;textSize=28f;typeface=DawnArt.lightTypeface;letterSpacing=-.015f;gravity=Gravity.CENTER;maxLines=2;setPadding(0,dp(context,12f),0,dp(context,16f));caret(this) }
                body.addView(input,LinearLayout.LayoutParams(-1,-2))
                picks(body,offers,offers.size.coerceAtMost(4)) { input.setText(offers[it]);input.setSelection(input.length()) }
            }
            input.post { input.requestFocus();input.setSelection(input.length());context.getSystemService(InputMethodManager::class.java).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT) }
        }.apply { window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE) }
    }
    fun date(context:Context,title:String,value:LocalDate,onApply:(LocalDate)->Unit):Dialog =
        CalendarMonthPicker.show(context,title,value,setOf(value),multiple=false) { onApply(it.single()) }
    fun time(context:Context,title:String,value:LocalTime,onApply:(LocalTime)->Unit):Dialog {
        lateinit var hour:NumberPicker;lateinit var minute:NumberPicker
        return bottomSheet(context,title,onDone={ onApply(LocalTime.of(hour.value,minute.value)) }) { body,_ ->
            val wheels=Wheels(context);body.addView(wheels,LinearLayout.LayoutParams(-1,dp(context,210f)))
            hour=wheel(context,0,23,value.hour);minute=wheel(context,0,59,value.minute)
            // 59 rolls on to 00, like the system clock.
            hour.wrapSelectorWheel=true;minute.wrapSelectorWheel=true
            hour.setFormatter { String.format(java.util.Locale.ROOT,"%02d",it) };minute.setFormatter { String.format(java.util.Locale.ROOT,"%02d",it) }
            wheels.addView(hour,LinearLayout.LayoutParams(0,-1,1f));wheels.addView(text(context,":",20f).apply { gravity=Gravity.CENTER },LinearLayout.LayoutParams(dp(context,24f),-1));wheels.addView(minute,LinearLayout.LayoutParams(0,-1,1f))
        }

    }
    internal fun wheel(context:Context,min:Int,max:Int,value:Int)=NumberPicker(context).apply {
        minValue=min;maxValue=max;this.value=value;wrapSelectorWheel=false;descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS
        if(Build.VERSION.SDK_INT>=29) { textColor=TEXT;textSize=dp(context,20f).toFloat();selectionDividerHeight=0 }
    }
    /** Wheels side by side; the line that counts lies in one soft band (Q-221). */
    internal class Wheels(context:Context):LinearLayout(context) {
        private val ink=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color=QUIET }
        init { gravity=Gravity.CENTER;setWillNotDraw(false) }
        override fun onDraw(canvas:Canvas) { val h=dp(context,21f).toFloat();canvas.drawRoundRect(0f,height/2f-h,width.toFloat(),height/2f+h,h,h,ink) }
    }
    internal var lastMenu:PopupWindow?=null
    internal fun menuOffset(position:Int,size:Int,extent:Int,edge:Int):Int =
        position.coerceIn(edge,(extent-size-edge).coerceAtLeast(edge))

    private fun menuRow(
        context:Context,
        title:String,
        selected:Boolean,
        icon:Int=0,
        titleColor:Int=TEXT,
        tag:String?=null,
        preview:android.graphics.drawable.Drawable?=null,
        previewView:View?=null,
        onClick:()->Unit
    ):LineRow {
        val selectedBg=if(theme==AppTheme.LIGHT) Color.argb(14,0,0,0) else Color.argb(26,255,255,255)
        return LineRow(context,title,if(selected) "✓" else "",icon=icon,chevron=false,titleColor=titleColor).apply {
            this.tag=tag
            checkColor=ACCENT
            minimumHeight=dp(context,48f)
            setPadding(dp(context,12f),dp(context,8f),dp(context,12f),dp(context,8f))
            if(icon!=0) (iconView.layoutParams as LinearLayout.LayoutParams).apply { width=dp(context,20f);height=width;marginEnd=dp(context,8f) }
            if(selected) titleView.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            background=if(selected) shape(context,selectedBg,R_TILE) else rowBackground()
            preview?.let { leadingPreview=it }
            previewView?.let { leadingPreviewView=it }
            setOnClickListener { press(this);onClick() }
        }
    }

    fun menu(context:Context,anchor:View,items:List<Action>):PopupWindow =
        choicePopup(context,anchor,245f) { popup ->
            LinearLayout(context).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(context,4f),dp(context,4f),dp(context,4f),dp(context,4f))
                // iOS context menu: label-coloured text, no chevrons (items act, they don't navigate), a trailing ✓ marks the current choice.
                items.forEach { item ->
                    val parts=item.title.split("\n",limit=2)
                    val label=parts[0];val selected=parts.getOrElse(1) { "" }=="✓"
                    val color=if(item.color==ACCENT) TEXT else item.color
                    addView(menuRow(context,label,selected,icon=item.icon,titleColor=color) { popup.dismiss();item.action() },LinearLayout.LayoutParams(-1,-2))
                }
            }
        }
    data class ChoiceMenuItem(
        val title:String,
        val selected:Boolean=false,
        val tag:String?=null,
        val preview:android.graphics.drawable.Drawable?=null,
        val previewView:View?=null,
        val onSelect:()->Unit
    )
    /** Compact ColorOS-style floating choice menu anchored to a selector (⌃⌄) row. */
    fun choiceMenu(context:Context,anchor:View,items:List<ChoiceMenuItem>,listTag:String?=null):PopupWindow {
        val columns=when(anchor.tag) {
            "editor_row_pattern" -> 3
            else -> 1
        }
        if(columns>1) return choicePopup(context,anchor,if(columns==5) 250f else 270f) { popup ->
            LinearLayout(context).apply {
                tag=listTag;orientation=LinearLayout.VERTICAL
                val pad=dp(context,8f)
                setPadding(pad,pad,pad,pad)
                fun add(group:List<ChoiceMenuItem>) {
                    val row=LinearLayout(context)
                    repeat(columns) { index ->
                        val item=group.getOrNull(index)
                        val tile=LinearLayout(context).apply {
                            gravity=Gravity.CENTER;orientation=LinearLayout.VERTICAL
                            if(item!=null) {
                                tag=item.tag;contentDescription=item.title;isSelected=item.selected
                                val preview=item.previewView ?: ImageView(context).apply { setImageDrawable(item.preview) }
                                val side=dp(context,if(columns==2) 64f else 44f)
                                preview.isClickable=false
                                addView(preview,LinearLayout.LayoutParams(if(columns==2) dp(context,48f) else side,side))
                                if(columns!=5) addView(text(context,item.title,12f).apply {
                                    gravity=Gravity.CENTER;maxLines=2
                                },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(context,4f) })
                                background=if(item.selected && columns!=5) shape(context,if(theme==AppTheme.LIGHT) 0x182F48D8 else 0x24FFFFFF,R_TILE)
                                    else rowBackground()
                                setOnClickListener { press(this);popup.dismiss();item.onSelect() }
                            }
                        }
                        row.addView(tile,LinearLayout.LayoutParams(0,-1,1f))
                    }
                    addView(row,LinearLayout.LayoutParams(-1,dp(context,when(columns) { 2 -> 106f;3 -> 86f;else -> 48f })))
                }
                // Rows below the edge of the menu are made after it has opened: thirty tiles at once held the screen for 40 ms (BUG-98).
                val groups=items.chunked(columns);val first=if(columns==3 && duration()>0L) 5 else groups.size
                groups.take(first).forEach(::add)
                fun later(i:Int) { if(i<groups.size) postDelayed({ if(popup.isShowing) { add(groups[i]);later(i+1) } },if(i==first) 380L else 16L) }
                later(first)
            }
        }
        return choicePopup(context,anchor,if(items.any { it.preview!=null || it.previewView!=null }) 264f else 232f) { popup ->
            LinearLayout(context).apply {
                tag=listTag;orientation=LinearLayout.VERTICAL
                setPadding(dp(context,4f),dp(context,4f),dp(context,4f),dp(context,4f))
                items.forEach { item ->
                    addView(menuRow(context,item.title,item.selected,tag=item.tag,preview=item.preview,previewView=item.previewView) { popup.dismiss();item.onSelect() },LinearLayout.LayoutParams(-1,-2))
                }
            }
        }
    }
    /** Compact floating popup container (e.g. icon grid) anchored to a selector row, tracked via [lastMenu]. */
    fun choicePopup(context:Context,anchor:View,widthDp:Float=280f,heightDp:Float=360f,contentBuild:(PopupWindow)->View):PopupWindow {
        if(context is Activity) hideKeyboard(context)
        lastMenu?.takeIf { it.isShowing }?.let { runCatching { it.dismiss() } }
        val screen=context.resources.displayMetrics
        val width=minOf(dp(context,widthDp),screen.widthPixels-dp(context,32f))
        val scroll=ScrollView(context).apply { isVerticalScrollBarEnabled=false }
        val card=FrameLayout(context).apply {
            tag="choice_menu_card"
            LiquidGlass.popup(this,anchor,R_CARD)
            addView(scroll,FrameLayout.LayoutParams(-1,-2))
        }
        val popup=PopupWindow(card,width,-2,true).apply {
            setBackgroundDrawable(null);elevation=dp(context,14f).toFloat()
            isOutsideTouchable=true;inputMethodMode=PopupWindow.INPUT_METHOD_NOT_NEEDED
            if(duration()>0L) animationStyle=R.style.ReferenceMenuAnimation
            setOnDismissListener { if(lastMenu===this) lastMenu=null }
        }
        scroll.addView(contentBuild(popup),FrameLayout.LayoutParams(-1,-2))
        lastMenu=popup
        val maxHeight=minOf(dp(context,heightDp),(screen.heightPixels*(if(heightDp>360f) .8f else .58f)).toInt())
        card.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(maxHeight,View.MeasureSpec.AT_MOST))
        val menuH=card.measuredHeight.coerceAtMost(maxHeight)
        popup.height=menuH
        val at=IntArray(2).also { anchor.getLocationOnScreen(it) }
        val padEdge=dp(context,16f)
        val onRight=at[0]+anchor.width/2>=screen.widthPixels/2
        val rawX=if(onRight) at[0]+anchor.width-width else at[0]
        val x=menuOffset(rawX,width,screen.widthPixels,padEdge)
        val below=screen.heightPixels-at[1]-anchor.height-padEdge
        val above=at[1]-padEdge
        val openUp=at[1]+anchor.height/2>screen.heightPixels/2 || (below<menuH+dp(context,8f) && above>below)
        val rawY=if(openUp) at[1]-menuH-dp(context,4f) else at[1]+anchor.height+dp(context,4f)
        val y=menuOffset(rawY,menuH,screen.heightPixels,padEdge)
        popup.showAtLocation(anchor,Gravity.TOP or Gravity.START,x,y)
        if(duration()>0L) {
            // Q-143: the menu grows out of the button or value it belongs to.
            card.alpha=0f
            card.pivotX=if(onRight) width-dp(context,28f).toFloat() else dp(context,28f).toFloat()
            card.pivotY=if(openUp) menuH.toFloat() else 0f
            card.scaleX=.62f;card.scaleY=.4f
            card.animate().withLayer().scaleX(1f).scaleY(1f).alpha(1f).setDuration(340L)
                .setInterpolator(android.view.animation.PathInterpolator(.2f,.9f,.3f,1.12f)).start()
        }
        return popup
    }
    /** 40×40 dp preview tile for a widget pattern index in [WidgetRenderer.PATTERNS]. */
    fun patternPreview(context:Context,patternIndex:Int,tintColor:Int):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            val d=context.resources.displayMetrics.density;val r=dp(context,R_THUMB).toFloat()
            val light=theme==AppTheme.LIGHT
            p.shader=null;p.style=android.graphics.Paint.Style.FILL
            p.color=if(light) 0xFFF4F0E8.toInt() else Color.rgb(18,19,26)
            canvas.drawRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,p)
            canvas.save()
            canvas.clipPath(android.graphics.Path().apply { addRoundRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat(),r,r,android.graphics.Path.Direction.CW) })
            canvas.translate(b.left.toFloat(),b.top.toFloat())
            if(patternIndex==0) {
                p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=1.6f*d;p.color=MUTED
                val cr=minOf(w,h)*0.24f
                canvas.drawCircle(w/2f,h/2f,cr,p)
                canvas.drawLine(w/2f-cr*0.72f,h/2f+cr*0.72f,w/2f+cr*0.72f,h/2f-cr*0.72f,p)
            } else {
                canvas.scale(d*0.48f,d*0.48f)
                p.style=android.graphics.Paint.Style.FILL;p.color=tintColor;p.strokeWidth=2.2f
                WidgetRenderer.drawPattern(canvas,w/(d*0.48f),h/(d*0.48f),patternIndex,p)
            }
            canvas.restore()
            p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=d
            p.color=if(light) SEPARATOR else Color.argb(46,255,255,255)
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,r,r,p)
        }
        override fun setAlpha(alpha:Int) { p.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { p.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    /**
     * A sheet of glass that floats above the bottom edge (Q-222): × on the left throws away, ✓ on the right keeps.
     * [ask]: a question with two named buttons instead, for things that cannot be undone.
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility") // the drag only repeats what × and ✓ do
    fun bottomSheet(
        context:Context,
        title:String,
        doneLabel:String=tr("Xong"),
        onCancel:()->Unit={},
        onDone:()->Unit,
        /** Swiping away or touching beside the sheet keeps what was changed; only × throws it away (Q-215). */
        keepOnBack:Boolean=false,
        ask:Boolean=false,
        extra:Pair<String,()->Unit>?=null,
        build:(LinearLayout,Dialog)->Unit
    ):Dialog {
        if(context is Activity) hideKeyboard(context)
        val under=openSheets.lastOrNull { (it as? Sheet)?.closing!=true && activityOf(it.context)===activityOf(context) }?.window ?: activityOf(context)?.takeIf { it !is QuickAddActivity }?.window
        val dialog=Sheet(context)
        var committed=false
        fun close(act:()->Unit) {
            if(!committed) { committed=true;act() }
            if(dialog.isShowing) dialog.dismiss()
        }
        fun leave()=close(if(keepOnBack) onDone else onCancel)
        dialog.backAction={ leave() }
        dialog.setOnCancelListener { leave() }

        val panel=LinearLayout(context).apply { tag="bottom_sheet_panel";orientation=LinearLayout.VERTICAL;isClickable=true;elevation=dp(context,16f).toFloat() }
        val cancel=if(ask) button(context,tr("Hủy"),false) { close(onCancel) } else CircleAction(context,"×",QUIET,TEXT).apply { text=tr("Hủy");setOnClickListener { press(this);close(onCancel) } }
        val done=if(ask) button(context,doneLabel) { close(onDone) } else CircleAction(context,"✓",ACCENT,ON_ACCENT).apply { text=doneLabel;setOnClickListener { press(this);close(onDone) } }
        cancel.tag="sheet_cancel";done.tag="sheet_done"
        val side=dp(context,12f)
        val head=LinearLayout(context).apply { tag="sheet_head";gravity=Gravity.CENTER_VERTICAL;setPadding(side,side,side,dp(context,4f)) }
        val name=text(context,title,16f,TEXT).apply { tag=TAG_PAGE_TITLE;typeface=DawnArt.semiboldTypeface;gravity=Gravity.CENTER;fitLine(this);if(Build.VERSION.SDK_INT>=28) isAccessibilityHeading=true }
        val round=dp(context,42f)
        if(!ask) head.addView(cancel,LinearLayout.LayoutParams(round,round))
        head.addView(name,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(context,8f);marginEnd=dp(context,8f);if(ask) { topMargin=dp(context,8f);gravity=Gravity.TOP } })
        if(!ask) head.addView(done,LinearLayout.LayoutParams(round,round))
        panel.addView(head,LinearLayout.LayoutParams(-1,-2))

        val body=LinearLayout(context).apply {
            tag=SHEET_BODY;orientation=LinearLayout.VERTICAL
            setPadding(dp(context,16f),dp(context,8f),dp(context,16f),dp(context,if(ask) 4f else 20f));isFocusableInTouchMode=true
        }
        val scroll=ScrollView(context).apply {
            tag="sheet_scroll";isVerticalScrollBarEnabled=false;clipToPadding=false;isVerticalFadingEdgeEnabled=true;setFadingEdgeLength(dp(context,28f)) // a long list melts into the edge
            addView(body,FrameLayout.LayoutParams(-1,-2))
        }
        panel.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        if(ask) {
            val actions=LinearLayout(context).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(dp(context,16f),dp(context,12f),dp(context,16f),dp(context,if(extra!=null) 8f else 16f))
                addView(LinearLayout(context).apply {
                    addView(cancel,LinearLayout.LayoutParams(0,dp(context,48f),1f).apply { marginEnd=dp(context,8f) })
                    addView(done,LinearLayout.LayoutParams(0,dp(context,48f),1f))
                },LinearLayout.LayoutParams(-1,-2))
                if(extra!=null) addView(Button(context).apply {
                    tag="sheet_extra";text=extra.first;isAllCaps=false;textSize=TEXT_ROW;setTextColor(ACCENT)
                    typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                    background=rowBackground();stateListAnimator=null;gravity=Gravity.CENTER
                    minWidth=0;minimumWidth=0;minHeight=dp(context,48f);minimumHeight=dp(context,48f)
                    setPadding(dp(context,16f),0,dp(context,16f),0)
                    setOnClickListener { press(this);close(extra.second) }
                },LinearLayout.LayoutParams(-1,dp(context,48f)).apply { topMargin=dp(context,4f) })
            }
            panel.addView(actions,LinearLayout.LayoutParams(-1,-2))
        }

        val outer=FrameLayout(context).apply { setBackgroundColor(Color.TRANSPARENT);setOnClickListener { leave() } }
        val screen=context.resources.displayMetrics
        val gap=dp(context,8f)
        outer.addView(panel,FrameLayout.LayoutParams(minOf(screen.widthPixels-2*gap,dp(context,480f)),-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            topMargin=(screen.heightPixels*.12f).toInt().coerceAtLeast(dp(context,48f));bottomMargin=gap
        })
        if(Build.VERSION.SDK_INT>=30) outer.setOnApplyWindowInsetsListener { v,insets ->
            val edges=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
            val keyboard=insets.isVisible(WindowInsets.Type.ime())
            panel.layoutParams=(panel.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin=if(keyboard) gap else maxOf(gap,edges.bottom) }
            v.setPadding(edges.left,edges.top,edges.right,if(keyboard) edges.bottom else 0);insets
        } else outer.fitsSystemWindows=true
        // The head can be pulled down, like any sheet.
        var from=0f
        head.setOnTouchListener { _,e ->
            when(e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { panel.animate().cancel();from=e.rawY-panel.translationY }
                android.view.MotionEvent.ACTION_MOVE -> panel.translationY=(e.rawY-from).coerceAtLeast(0f)
                else -> if(panel.translationY>minOf(panel.height*.3f,dp(context,110f).toFloat())) leave() else panel.animate().translationY(0f).setDuration(duration().coerceAtMost(260)).setInterpolator(EASE_OUT).start()
            }
            true
        }

        dialog.content=panel
        dialog.setContentView(outer)
        val glass=LiquidGlass.sheet(panel,under,R_SHEET)
        val dim=if(glass) .26f else .48f
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes=attributes.apply { dimAmount=if(duration()>0L) 0f else dim;gravity=Gravity.BOTTOM }
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            applySystemBars(this)
            drawBehindBars(this)
            lightClock(this)
        }
        dialog.show()
        dialog.window?.setLayout(-1,-1)
        outer.requestApplyInsets()
        build(body,dialog)
        body.requestFocus()
        if(duration()>0L) {
            panel.translationY=screen.heightPixels.toFloat()
            panel.animate().translationY(0f).setDuration(420).setInterpolator(slideCurve).start()
            fadeDim(dialog.window,0f,dim,360)
        }
        return dialog
    }
    /** Room for the words of a sheet, edge to edge. */
    private fun sheetRoom(context:Context)=minOf(context.resources.displayMetrics.widthPixels-2*dp(context,8f),dp(context,480f))-2*dp(context,16f)
    private fun widths(context:Context,names:List<String>,sp:Float):List<Float> {
        val pen=android.text.TextPaint().apply { textSize=sp*context.resources.displayMetrics.scaledDensity;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL) }
        return names.map { pen.measureText(it)+1f }
    }
    /**
     * Words to tap: what [on] says is filled (Q-223). All words of a group are 14 or 12, never less. Equal cells first, then one line
     * of cells as wide as their words, then fewer columns.
     */
    fun picks(parent:LinearLayout,names:List<String>,columns:Int=5,on:(Int)->Boolean={ false },onPick:(Int)->Unit):LinearLayout {
        val context=parent.context;val cells=mutableListOf<TextView>()
        val gap=dp(context,if(columns>4) 4f else 8f);val room=sheetRoom(context);val sizes=listOf(TEXT_BODY,TEXT_SUBTITLE).associateWith { widths(context,names,it) }
        fun even(across:Int,sp:Float)=sizes.getValue(sp).max()+2*dp(context,6f)<=(room-(across-1)*gap)/across.toFloat()
        fun snug(wide:Float)=maxOf(wide+2*dp(context,6f),dp(context,36f).toFloat())
        fun line(sp:Float)=names.size<=columns && sizes.getValue(sp).map(::snug).sum()+(names.size-1)*gap<=room
        var across=columns;var own=false
        val size=sizes.keys.firstOrNull { sp -> own=!even(columns,sp) && line(sp);own || even(columns,sp) }
            ?: run { while(--across>1 && !even(across,TEXT_SUBTITLE)) Unit;if(even(across,TEXT_BODY)) TEXT_BODY else TEXT_SUBTITLE }
        fun mark()=cells.forEachIndexed { i,cell -> dress(cell,on(i),R_TILE) }
        val box=Marked(context,::mark).apply { orientation=LinearLayout.VERTICAL }
        names.indices.chunked(across).forEachIndexed { r,line ->
            val row=LinearLayout(context)
            repeat(if(own) names.size else across) { c ->
                val i=line.getOrNull(c)
                val cell=if(i==null) View(context) else word(context,names[i],"pick_$i",size) { onPick(i);mark() }.also { cells+=it }
                row.addView(cell,LinearLayout.LayoutParams(0,dp(context,44f),if(own) snug(sizes.getValue(size)[c]) else 1f).apply { if(c>0) marginStart=gap })
            }
            box.addView(row,LinearLayout.LayoutParams(-1,-2).apply { if(r>0) topMargin=gap })
        }
        mark();parent.addView(box,LinearLayout.LayoutParams(-1,-2));return box
    }
    /** Units side by side in one track, any number of them on (Q-223). When [single] is true, the pill slides to the chosen cell. */
    fun track(parent:LinearLayout,names:List<String>,on:(Int)->Boolean,single:Boolean=false,onPick:(Int)->Unit):LinearLayout {
        val context=parent.context;val inset=dp(context,4f);val room=sheetRoom(context)-2*inset;val least=dp(context,36f).toFloat()
        val size=listOf(TEXT_BODY,TEXT_SUBTITLE).firstOrNull { sp -> widths(context,names,sp).map { maxOf(it+2*dp(context,5f),least) }.sum()<=room-dp(context,8f) } ?: return picks(parent,names,4,on,onPick)
        val cells=mutableListOf<TextView>()
        lateinit var box:Marked
        fun mark(animate:Boolean) {
            if(single) {
                val chosen=cells.indices.firstOrNull { on(it) } ?: -1
                cells.forEachIndexed { i,cell ->
                    val active=i==chosen
                    cell.isSelected=active;cell.background=null;cell.setTextColor(if(active) ON_ACCENT else TEXT)
                    cell.typeface=Typeface.create(if(active) "sans-serif-medium" else "sans-serif",Typeface.NORMAL)
                }
                box.selectPill(chosen,animate)
            } else {
                box.selectPill(-1,false)
                cells.forEachIndexed { i,cell -> dress(cell,on(i),R_TILE,Color.TRANSPARENT) }
            }
        }
        box=Marked(context,{ mark(animate=true) },R_TILE).apply { background=shape(context,QUIET,R_CARD);setPadding(inset,inset,inset,inset) }
        names.forEachIndexed { i,label -> word(context,label,"pick_$i",size) { onPick(i);mark(animate=true) }.let { cells+=it;it.minWidth=least.toInt();box.addView(it,LinearLayout.LayoutParams(-2,dp(context,40f),1f)) } }
        mark(animate=false);parent.addView(box,LinearLayout.LayoutParams(-1,-2));return box
    }
    private class Marked(context:Context,val mark:()->Unit,radiusDp:Float=R_TILE):SlidingPillLayout(context,radiusDp)
    /** Shows the choices of [box] as they are now, after something else changed them. */
    fun remark(box:LinearLayout) { (box as Marked).mark() }
    /** A small choice that stands alone, at the end of a heading: 30 high to look at, 44 to touch. */
    fun chip(view:TextView,on:Boolean) {
        dress(view,on,ROUND);val side=dp(view.context,12f);val rim=dp(view.context,8f)
        view.background=android.graphics.drawable.InsetDrawable(view.background,0,rim,0,rim);view.setPadding(side,0,side,0);view.minHeight=dp(view.context,44f);view.gravity=Gravity.CENTER
    }
    private fun word(context:Context,label:String,name:String,size:Float,act:()->Unit)=text(context,label,size,TEXT).apply {
        tag=name;gravity=Gravity.CENTER;maxLines=1;val side=dp(context,4f);setPadding(side,0,side,0);isFocusable=true;setOnClickListener { press(this);act() }
    }
    private fun dress(cell:TextView,on:Boolean,radius:Float,off:Int=QUIET) {
        cell.isSelected=on;cell.background=shape(cell.context,if(on) ACCENT else off,radius);cell.setTextColor(if(on) ON_ACCENT else TEXT)
        cell.typeface=Typeface.create(if(on) "sans-serif-medium" else "sans-serif",Typeface.NORMAL)
    }
    /** What the choices below come to, in large light letters: every sheet starts with it (Q-223). */
    fun result(parent:LinearLayout,size:Float=28f)=text(parent.context,"",size).apply {
        tag="sheet_result";typeface=DawnArt.lightTypeface;gravity=Gravity.CENTER;letterSpacing=-.015f;setLineSpacing(0f,1.12f)
        if(Build.VERSION.SDK_INT>=29) breakStrategy=android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
        val side=dp(context,4f);setPadding(side,dp(context,12f),side,dp(context,20f));parent.addView(this,LinearLayout.LayoutParams(-1,-2))
    }
}
