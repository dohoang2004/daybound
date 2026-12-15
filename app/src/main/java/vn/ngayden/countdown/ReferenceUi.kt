package vn.ngayden.countdown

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
    // iOS dark-mode system colours observed in the reference recording (VID-01); applyTheme() swaps the themed ones.
    var ACCENT=DawnArt.ACCENT_SOLID; private set
    var ACCENT_GRADIENT:IntArray?=DawnArt.ACCENT_GRADIENT; private set
    var BACKGROUND=Color.TRANSPARENT; private set
    var CONTROL=DawnArt.CONTROL; private set
    val RED=Color.rgb(255,69,58)
    val GREEN=Color.rgb(52,199,89)
    val ORANGE=Color.rgb(255,159,10)
    // Brighter on glass so dates stay readable over the translucent rows; crisp neutral gray on Dawn; dark ink on Light.
    val TEXT get()=if(theme==AppTheme.LIGHT) Color.rgb(0x11,0x11,0x13) else Color.WHITE
    val MUTED get()=when(theme) {
        AppTheme.GLASS -> Color.rgb(196,200,214)
        AppTheme.DAWN -> DawnArt.MUTED
        AppTheme.LIGHT -> Color.rgb(0x6E,0x6E,0x73)
        else -> Color.rgb(142,142,147)
    }
    var SURFACE=DawnArt.SURFACE; private set
    var GROUP=DawnArt.CARD_BG; private set
    /** Grouped cells drawn on a sheet are one step lighter than the sheet itself. */
    var ELEVATED=DawnArt.CARD_ELEVATED; private set
    var SEPARATOR=DawnArt.CARD_STROKE; private set
    var theme=AppTheme.DAWN; private set
    /** 0..100: more = more opaque glass and stronger blur behind sheets. */
    var glassLevel=55; private set
    const val DAWN_ACCENT_INDEX=6
    val ACCENTS get()=listOf(tr("Xanh dương") to Color.rgb(10,132,255),tr("Cam") to Color.rgb(255,159,10),tr("Xanh lá") to Color.rgb(48,209,88),
        tr("Tím") to Color.rgb(191,90,242),tr("Hồng") to Color.rgb(255,55,95),tr("Xanh ngọc") to Color.rgb(100,210,255),
        tr("Bình minh") to DawnArt.ACCENT_SOLID)
    internal fun glassSurfaceAlpha(level:Int)=(205+level.coerceIn(0,100)*.45f).toInt()
    internal fun glassBlurRadius(level:Int)=(30+level.coerceIn(0,100)*.7f).toInt()
    internal fun glassGroupAlpha(level:Int)=.10f+level.coerceIn(0,100)*.0012f
    internal fun glassElevatedAlpha(level:Int)=.12f+level.coerceIn(0,100)*.0012f
    /** Called before any view is built; screens read the colours above. */
    fun applyTheme(context:Context) {
        val store=EventStore(context);theme=store.appTheme();glassLevel=store.glassLevel()
        val accentIndex=store.accentIndex()
        ACCENT=ACCENTS.getOrElse(accentIndex) { ACCENTS[0] }.second
        ACCENT_GRADIENT=if(accentIndex==DAWN_ACCENT_INDEX) DawnArt.ACCENT_GRADIENT else null
        val g=glassLevel.coerceIn(0,100)/100f
        fun white(alpha:Float)=Color.argb((alpha*255).toInt(),255,255,255)
        when(theme) {
            AppTheme.OLED -> { BACKGROUND=Color.BLACK;SURFACE=Color.rgb(28,28,30);GROUP=SURFACE;ELEVATED=Color.rgb(44,44,46);CONTROL=ELEVATED;SEPARATOR=Color.rgb(56,56,58) }
            AppTheme.GRAY -> { BACKGROUND=Color.rgb(28,28,30);SURFACE=Color.rgb(38,38,40);GROUP=Color.rgb(44,44,46);ELEVATED=Color.rgb(58,58,60);CONTROL=ELEVATED;SEPARATOR=Color.rgb(72,72,74) }
            AppTheme.GLASS -> {
                BACKGROUND=Color.TRANSPARENT;SURFACE=Color.argb(glassSurfaceAlpha(glassLevel),22,22,30)
                GROUP=white(glassGroupAlpha(glassLevel));ELEVATED=white(glassElevatedAlpha(glassLevel));CONTROL=white(.14f+.12f*g);SEPARATOR=white(.16f)
            }
            AppTheme.DAWN -> {
                BACKGROUND=Color.TRANSPARENT;SURFACE=DawnArt.SURFACE;GROUP=DawnArt.CARD_BG
                ELEVATED=DawnArt.CARD_ELEVATED;CONTROL=DawnArt.CONTROL;SEPARATOR=DawnArt.CARD_STROKE
            }
            AppTheme.LIGHT -> {
                BACKGROUND=Color.rgb(0xF2,0xF2,0xF7);SURFACE=Color.WHITE;GROUP=Color.WHITE
                ELEVATED=Color.rgb(0xF2,0xF2,0xF7);CONTROL=Color.rgb(0xE5,0xE5,0xEA);SEPARATOR=Color.rgb(0xD1,0xD1,0xD6)
            }
        }
    }
    @Suppress("DEPRECATION")
    fun applySystemBars(window:Window?,light:Boolean=theme==AppTheme.LIGHT,barColor:Int=if(theme==AppTheme.DAWN) DawnArt.BG else BACKGROUND) {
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
    /** Window background: a solid colour, for glass a gradient, or for Dawn the procedural eclipse canvas. */
    fun windowBackground():android.graphics.drawable.Drawable = when(theme) {
        AppTheme.GLASS -> GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(16,20,52),blend(ACCENT,Color.rgb(12,12,24),.55f),Color.rgb(44,14,58)))
        AppTheme.DAWN -> DawnArt.windowDrawable()
        else -> ColorDrawable(BACKGROUND)
    }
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
    fun accentGradientDrawable(context:Context,radius:Float=12f):GradientDrawable {
        val colors=ACCENT_GRADIENT
        return if(colors!=null) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,colors).apply { cornerRadius=dp(context,radius).toFloat() }
        else shape(context,ACCENT,radius)
    }
    private fun blend(a:Int,b:Int,t:Float)=Color.rgb((Color.red(a)*(1-t)+Color.red(b)*t).toInt(),(Color.green(a)*(1-t)+Color.green(b)*t).toInt(),(Color.blue(a)*(1-t)+Color.blue(b)*t).toInt())
    /** Fill for sheets and sheet pages. Glass panels are see-through and rely on blur; without blur they take the opaque glass gradient so the screen behind never shows through. */
    fun panelBackground(context:Context,window:Window?):android.graphics.drawable.Drawable {
        val r=dp(context,14f).toFloat();val radii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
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
        val glassFallback=theme==AppTheme.GLASS && !canBlur(window)
        return (if(glassFallback) windowBackground() as GradientDrawable else GradientDrawable().apply {
            setColor(SURFACE)
        }).apply { cornerRadii=radii }
    }
    /** 40×40 dp preview tile for each [AppTheme]. */
    fun appThemePreview(context:Context,target:AppTheme):android.graphics.drawable.Drawable = object:android.graphics.drawable.Drawable() {
        private val bg=when(target) {
            AppTheme.OLED -> ColorDrawable(Color.BLACK)
            AppTheme.GRAY -> ColorDrawable(Color.rgb(28,28,30))
            AppTheme.GLASS -> GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(16,20,52),blend(ACCENT,Color.rgb(12,12,24),.55f),Color.rgb(44,14,58)))
            AppTheme.DAWN -> DawnArt.windowDrawable()
            AppTheme.LIGHT -> ColorDrawable(Color.rgb(0xF2,0xF2,0xF7))
        }
        private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas:Canvas) {
            val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat();if(w<=0f || h<=0f) return
            bg.bounds=b;bg.draw(canvas)
            val d=context.resources.displayMetrics.density
            val inset=w*.22f;val cardR=5f*d
            paint.style=android.graphics.Paint.Style.FILL
            paint.color=when(target) {
                AppTheme.OLED -> Color.rgb(28,28,30)
                AppTheme.GRAY -> Color.rgb(58,58,60)
                AppTheme.GLASS -> Color.argb(66,255,255,255)
                AppTheme.DAWN -> DawnArt.CARD_BG
                AppTheme.LIGHT -> Color.WHITE
            }
            canvas.drawRoundRect(b.left+inset,b.top+inset,b.right-inset,b.bottom-inset,cardR,cardR,paint)
            if(target==AppTheme.GLASS || target==AppTheme.DAWN || target==AppTheme.LIGHT) {
                paint.style=android.graphics.Paint.Style.STROKE;paint.strokeWidth=d
                paint.color=when(target) {
                    AppTheme.GLASS -> Color.argb(110,255,255,255)
                    AppTheme.LIGHT -> Color.rgb(0xD1,0xD1,0xD6)
                    else -> Color.argb(46,255,255,255)
                }
                canvas.drawRoundRect(b.left+inset,b.top+inset,b.right-inset,b.bottom-inset,cardR,cardR,paint)
            }
            paint.style=android.graphics.Paint.Style.STROKE;paint.strokeWidth=d
            paint.color=if(target==AppTheme.LIGHT) Color.argb(60,0,0,0) else Color.argb(48,255,255,255)
            val outerR=dp(context,10f).toFloat()
            canvas.drawRoundRect(b.left+d*.5f,b.top+d*.5f,b.right-d*.5f,b.bottom-d*.5f,outerR,outerR,paint)
        }
        override fun setAlpha(alpha:Int) { paint.alpha=alpha;bg.alpha=alpha }
        override fun setColorFilter(cf:android.graphics.ColorFilter?) { paint.colorFilter=cf;bg.colorFilter=cf }
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    /** 40×40 dp preview tile rendered via [WidgetRenderer.cell] for widget theme / glass style pickers. */
    fun widgetThemePreview(
        context:Context,
        target:WidgetTheme,
        event:Event?,
        glass:Int=55,
        glassStyle:GlassStyle=GlassStyle.EVEN,
        glassSheen:GlassSheen=GlassSheen.SOFT,
        bgColor:Int=0xFF1C1C1E.toInt()
    ):android.graphics.drawable.Drawable {
        val sample=event ?: Event(0,tr("Sự kiện mới"),LocalDate.now().plusDays(14))
        val bmp=if(target==WidgetTheme.AUTO) {
            val light=WidgetRenderer.cell(sample,108f,108f,WidgetTheme.LIGHT,context,maxPixels=36000)
            val dark=WidgetRenderer.cell(sample,108f,108f,WidgetTheme.DARK,context,maxPixels=36000)
            Bitmap.createBitmap(light.width,light.height,Bitmap.Config.ARGB_8888).also { out ->
                val c=Canvas(out)
                c.drawBitmap(light,0f,0f,null)
                c.save()
                c.clipPath(android.graphics.Path().apply { moveTo(out.width.toFloat(),0f);lineTo(out.width.toFloat(),out.height.toFloat());lineTo(0f,out.height.toFloat());close() })
                c.drawBitmap(dark,0f,0f,null)
                c.restore()
            }
        } else WidgetRenderer.cell(sample,108f,108f,target,context,maxPixels=36000,glass=glass,glassStyle=glassStyle,glassSheen=glassSheen,bgColor=bgColor)
        val layers=mutableListOf<android.graphics.drawable.Drawable>()
        if(target==WidgetTheme.GLASS || target==WidgetTheme.GLASS_LIGHT) layers+=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(64,98,170),Color.rgb(150,84,140),Color.rgb(226,148,96)))
        layers+=android.graphics.drawable.BitmapDrawable(context.resources,bmp)
        if(target==WidgetTheme.DARK || target==WidgetTheme.GRAY || target==WidgetTheme.DAWN || (target==WidgetTheme.CUSTOM && !WidgetRenderer.isLightSurface(WidgetTheme.CUSTOM,bgColor))) layers+=GradientDrawable().apply {
            cornerRadius=dp(context,10f).toFloat();setStroke(dp(context,1f),Color.argb(48,255,255,255))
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
            val d=context.resources.displayMetrics.density;val r=dp(context,10f).toFloat()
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
            val d=context.resources.displayMetrics.density;val r=dp(context,10f).toFloat()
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
            val d=context.resources.displayMetrics.density;val r=dp(context,10f).toFloat()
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
            val d=context.resources.displayMetrics.density;val r=dp(context,10f).toFloat()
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
            val d=context.resources.displayMetrics.density;val r=dp(context,10f).toFloat()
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
            val d=context.resources.displayMetrics.density;val r=dp(context,10f).toFloat()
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
            val d=context.resources.displayMetrics.density;val r=dp(context,10f).toFloat()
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
    /** Real blur of what is behind a translucent window (Android 12+ with cross-window blur enabled). */
    fun canBlur(window:Window?):Boolean = !DeviceTier.low && window!=null && Build.VERSION.SDK_INT>=31 && window.windowManager.isCrossWindowBlurEnabled
    fun blurBehind(window:Window?) {
        if(theme!=AppTheme.GLASS || window==null || Build.VERSION.SDK_INT<31 || !canBlur(window)) return
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes=window.attributes.apply { blurBehindRadius=glassBlurRadius(glassLevel) }
    }
    const val SHEET_BODY="sheet_body"
    const val TEXT_PAGE_TITLE=17f
    const val TEXT_SECTION=14f
    const val TEXT_ROW=16f
    const val TEXT_SUBTITLE=13f
    const val GROUP_GAP=28f
    const val SECTION_GAP=8f
    const val CARD_PAD_H=16f
    const val CARD_RADIUS=12f
    const val ROW_MIN_HEIGHT=56f
    const val TAG_PAGE_TITLE="page_title"
    const val TAG_SECTION_TITLE="section_title"
    const val TAG_ROW_TITLE="row_title"
    const val TAG_ROW_SUBTITLE="row_subtitle"
    const val TAG_ROW_VALUE="row_value"
    val NUM_TYPEFACE:Typeface=Typeface.create("sans-serif-condensed",Typeface.BOLD)
    val SERIF_BOLD:Typeface=Typeface.create(Typeface.SERIF,Typeface.BOLD)
    val SERIF_NORMAL:Typeface=Typeface.create(Typeface.SERIF,Typeface.NORMAL)
    val MAGAZINE_PAPER=Color.rgb(0xF4,0xF1,0xEA)
    val MAGAZINE_INK=Color.rgb(0x11,0x11,0x13)
    val MAGAZINE_MUTED=Color.rgb(0x6B,0x6F,0x76)
    val MAGAZINE_RULE=Color.rgb(0xD9,0xD4,0xC7)
    val LINE_GROUP_BG get()=when(theme) { AppTheme.LIGHT -> Color.rgb(0xF2,0xF2,0xF7);AppTheme.DAWN -> DawnArt.CARD_BG;else -> Color.rgb(17,17,19) }
    val LINE_DIVIDER get()=when(theme) { AppTheme.LIGHT -> SEPARATOR;AppTheme.DAWN -> DawnArt.CARD_STROKE;else -> Color.rgb(34,34,37) }
    val LINE_ICON get()=if(theme==AppTheme.LIGHT) Color.rgb(0x6E,0x6E,0x73) else Color.rgb(174,174,178)
    val LINE_CHEVRON get()=if(theme==AppTheme.LIGHT) Color.rgb(0xC7,0xC7,0xCC) else Color.rgb(72,72,74)
    val LINE_MUTED get()=if(theme==AppTheme.LIGHT) Color.rgb(0x6E,0x6E,0x73) else Color.rgb(142,142,147)
    val SHEET_PAPER=Color.rgb(241,236,226)
    val SHEET_INK=Color.rgb(26,26,26)
    val SHEET_RED=Color.rgb(200,37,44)
    val SHEET_SUB=Color.rgb(107,102,93)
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
    data class Action(val title:String,val color:Int=ACCENT,val action:()->Unit)
    fun dp(context:Context,n:Float)=(n*context.resources.displayMetrics.density+.5f).toInt()
    fun duration()=if(ValueAnimator.areAnimatorsEnabled()) 260L else 0L
    /** One curve for everything that settles into place, one for everything that leaves; res/interpolator holds the same two. */
    val EASE_OUT=android.view.animation.PathInterpolator(.2f,.9f,.1f,1f)
    val EASE_IN=android.view.animation.PathInterpolator(.4f,0f,.9f,.45f)
    /** Rows shown or hidden inside [root] glide instead of jumping. Only for trees built once: a container refilled with removeAllViews would animate every row. */
    fun animateLayout(root:View) {
        if(duration()==0L) return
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
    internal fun capture(view:View):Bitmap? = if(view.width<=0 || view.height<=0) null else
        runCatching {
            val w=(view.width/2).coerceAtLeast(1);val h=(view.height/2).coerceAtLeast(1)
            Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also {
                val c=Canvas(it);c.scale(.5f,.5f);view.draw(c)
            }
        }.getOrNull()
    fun recreate(activity:Activity) {
        dropShots()
        if(duration()>0L && !DeviceTier.low) {
            homeShot=capture(activity.window.decorView)
            sheetShot=openSheets.lastOrNull { (it as? Sheet)?.closing!=true }?.window?.decorView?.let(::capture)
        }
        activity.recreate()
    }
    /** Call once the recreated activity has its content. */
    fun arrive(activity:Activity) { val shot=homeShot;homeShot=null;if(shot!=null) fadeAway(activity.window.decorView as ViewGroup,shot) }
    fun dropShots() {
        homeShot?.let { if(!it.isRecycled) it.recycle() };homeShot=null
        sheetShot?.let { if(!it.isRecycled) it.recycle() };sheetShot=null
    }
    private fun fadeAway(parent:ViewGroup,shot:Bitmap) {
        val cover=ImageView(parent.context).apply { setImageBitmap(shot);scaleType=ImageView.ScaleType.FIT_XY;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        parent.addView(cover,FrameLayout.LayoutParams(-1,-1))
        cover.animate().alpha(0f).setStartDelay(40).setDuration(320).setInterpolator(EASE_OUT).withEndAction { parent.removeView(cover);shot.recycle() }.start()
    }
    fun shape(context:Context,color:Int,radius:Float=18f)=GradientDrawable().apply { setColor(color);cornerRadius=dp(context,radius).toFloat() }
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
    fun press(view:View) { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }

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
            view.animate().translationY(view.height.toFloat()).setDuration(250).setInterpolator(EASE_IN).withEndAction { superDismiss() }.start()
            fadeDim(window,.48f,0f,250)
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

    fun sheet(context:Context,title:String,build:(LinearLayout,()->Unit)->Unit):Dialog {
        if(context is Activity) hideKeyboard(context)
        val dialog=Sheet(context)
        val outer=FrameLayout(context).apply { setBackgroundColor(Color.TRANSPARENT) }
        val panel=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL;background=panelBackground(context,dialog.window);clipToOutline=true
        }
        dialog.content=panel
        outer.addView(panel,FrameLayout.LayoutParams(-1,-1).apply { topMargin=dp(context,18f) })
        val bar=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(context,16f),dp(context,9f),dp(context,16f),dp(context,9f)) }
        bar.addView(CircleAction(context,"‹",ELEVATED,TEXT).apply { text=tr("Quay lại");setOnClickListener { dialog.handleBack() } },LinearLayout.LayoutParams(dp(context,40f),dp(context,40f)))
        bar.addView(text(context,title,TEXT_PAGE_TITLE,bold=true).apply { tag=TAG_PAGE_TITLE;gravity=Gravity.CENTER;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END },LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(context,8f);marginEnd=dp(context,8f) })
        bar.addView(Button(context).apply {
            tag="reference_done";text=tr("Xong");isAllCaps=false;textSize=TEXT_ROW;setTextColor(ACCENT)
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            background=null;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
            setPadding(dp(context,8f),0,0,0);setOnClickListener { dialog.dismiss() }
            applyAccentGradient(this)
        },LinearLayout.LayoutParams(-2,dp(context,40f)))
        panel.addView(bar,LinearLayout.LayoutParams(-1,dp(context,60f)))
        val scroll=ScrollView(context).apply { isFillViewport=true;isVerticalScrollBarEnabled=false;clipToPadding=false }
        val body=LinearLayout(context).apply { tag=SHEET_BODY;orientation=LinearLayout.VERTICAL;setPadding(dp(context,16f),dp(context,18f),dp(context,16f),dp(context,30f));isFocusableInTouchMode=true }
        scroll.addView(body,FrameLayout.LayoutParams(-1,-2));panel.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        if(Build.VERSION.SDK_INT>=30) outer.setOnApplyWindowInsetsListener { v,insets ->
            val edges=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
            v.setPadding(edges.left,edges.top,edges.right,edges.bottom);insets
        } else outer.fitsSystemWindows=true
        dialog.setContentView(outer)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes=attributes.apply { dimAmount=if(duration()>0L && sheetShot==null) 0f else .48f;gravity=Gravity.BOTTOM }
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            applySystemBars(this,light=theme==AppTheme.LIGHT,barColor=if(theme==AppTheme.DAWN) DawnArt.BG else if(theme==AppTheme.LIGHT) SURFACE else BACKGROUND)
        }
        blurBehind(dialog.window)
        build(body) { dialog.dismiss() }
        dialog.show();dialog.window?.setLayout(-1,-1);outer.requestApplyInsets();body.requestFocus()
        val shot=sheetShot;sheetShot=null
        if(shot!=null) fadeAway(outer,shot)
        else if(duration()>0L) {
            panel.translationY=context.resources.displayMetrics.heightPixels.toFloat()
            panel.animate().translationY(0f).setDuration(360).setInterpolator(EASE_OUT).start()
            fadeDim(dialog.window,0f,.48f,360)
        }
        return dialog
    }
    fun setDone(dialog:Dialog,label:String=tr("Xong"),enabled:Boolean=true,applyOnBack:Boolean=true,action:()->Unit) {
        dialog.window?.decorView?.findViewWithTag<Button>("reference_done")?.apply {
            text=label;isEnabled=enabled;alpha=if(enabled) 1f else .35f;setOnClickListener { action() }
            applyAccentGradient(this)
        }
        (dialog as? Sheet)?.backAction=if(applyOnBack && enabled) action else null
    }
    fun group(parent:LinearLayout):LinearLayout = LinearLayout(parent.context).apply {
        orientation=LinearLayout.VERTICAL
        background=shape(context,groupColor(parent),CARD_RADIUS).apply { if(theme==AppTheme.DAWN) setStroke(1,DawnArt.CARD_STROKE) }
        clipToOutline=true
        parent.addView(this,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(context,GROUP_GAP) })
    }
    private fun divider(parent:LinearLayout) {
        if(parent.childCount==0) return
        parent.addView(View(parent.context).apply { setBackgroundColor(SEPARATOR) },LinearLayout.LayoutParams(-1,dp(parent.context,.5f).coerceAtLeast(1)).apply { marginStart=dp(parent.context,CARD_PAD_H) })
    }
    fun row(parent:LinearLayout,label:String,value:String="",icon:String="",color:Int=TEXT,onClick:(()->Unit)?=null):ReferenceRow {
        divider(parent)
        return ReferenceRow(parent.context).apply {
            labelColor=if(icon.isNotBlank() && color==ACCENT) TEXT else color
            leadingIcon=icon
            if(onClick!=null) setOnClickListener { press(this);onClick() } else { isClickable=false;isFocusable=false }
            text=if(value.isBlank()) label else "$label\n$value"
            layoutParams=LinearLayout.LayoutParams(-1,-2)
            parent.addView(this)
        }
    }
    /** Labelled 0–100 % slider; live reports every step, otherwise only on release. */
    fun slider(parent:LinearLayout,label:String,level:Int,live:Boolean=false,onChange:(Int)->Unit):LinearLayout {
        divider(parent)
        val context=parent.context
        val box=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        val title=text(context,"$label · $level%",TEXT_ROW).apply { tag=TAG_ROW_TITLE;setPadding(dp(context,CARD_PAD_H),dp(context,14f),dp(context,CARD_PAD_H),0) }
        box.addView(title)
        box.addView(SeekBar(context).apply {
            max=100;progress=level;contentDescription=label
            val grad=ACCENT_GRADIENT
            if(grad!=null) {
                val trackH=dp(context,4f);val r=dp(context,2f).toFloat()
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
            setPadding(dp(context,CARD_PAD_H),dp(context,10f),dp(context,CARD_PAD_H),dp(context,16f))
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean) { title.text="$label · $value%";if(live && fromUser) onChange(value) }
                override fun onStartTrackingTouch(bar:SeekBar) {}
                override fun onStopTrackingTouch(bar:SeekBar) { if(!live) onChange(bar.progress) }
            })
        })
        parent.addView(box);return box
    }
    fun lineGroup(parent:LinearLayout):LinearLayout = LinearLayout(parent.context).apply {
        orientation=LinearLayout.VERTICAL
        val fill=if(theme==AppTheme.LIGHT) groupColor(parent) else LINE_GROUP_BG
        background=shape(context,fill,16f).apply {
            if(theme==AppTheme.DAWN) setStroke(1,DawnArt.CARD_STROKE)
        }
        clipToOutline=true
        parent.addView(this,LinearLayout.LayoutParams(-1,-2))
    }
    fun lineDivider(parent:LinearLayout) {
        if(parent.childCount==0) return
        parent.addView(View(parent.context).apply { setBackgroundColor(LINE_DIVIDER) },LinearLayout.LayoutParams(-1,1).apply { marginStart=dp(parent.context,54f) })
    }
    fun lineSection(parent:LinearLayout,title:String,helpMessage:String?=null,topDp:Float=18f,trailing:View?=null):LinearLayout {
        val context=parent.context
        val row=LinearLayout(context).apply {
            tag=SECTION;orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(context,6f),dp(context,topDp),dp(context,2f),dp(context,6f))
        }
        row.addView(text(context,title.uppercase(Lang.locale),11f,LINE_MUTED).apply {
            tag=TAG_SECTION_TITLE;letterSpacing=0.12f;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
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
            row.addView(helpBtn,LinearLayout.LayoutParams(dp(context,40f),dp(context,40f)).apply { marginEnd=-dp(context,6f) })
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
        lineDivider(parent)
        return LineRow(parent.context,title,value,icon,chevron,titleColor).apply {
            if(onClick!=null) setOnClickListener { press(this);onClick() }
            else { isClickable=false;isFocusable=false }
            layoutParams=LinearLayout.LayoutParams(-1,-2)
            parent.addView(this)
        }
    }
    fun lineToggle(
        parent:LinearLayout,
        title:String,
        checked:Boolean,
        icon:Int=0,
        onChange:(Boolean)->Unit
    ):Switch {
        lineDivider(parent)
        val context=parent.context
        val offBg=if(theme==AppTheme.LIGHT) SEPARATOR else Color.rgb(58,58,60)
        return buildSwitch(context,checked,onColor=ACCENT,offColor=offBg).apply {
            text=title;textSize=TEXT_ROW;setTextColor(TEXT);includeFontPadding=false
            typeface=Typeface.create("sans-serif",Typeface.NORMAL)
            maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;tag=TAG_ROW_TITLE
            setPadding(dp(context,16f),dp(context,12f),dp(context,16f),dp(context,12f))
            minHeight=dp(context,54f);minimumHeight=minHeight
            setSwitchPadding(dp(context,12f))
            if(icon!=0) {
                val size=dp(context,24f)
                val drawable=tintedLineDrawable(context,icon,LINE_ICON)?.apply { setBounds(0,0,size,size) }
                setCompoundDrawablesRelative(drawable,null,null,null)
                compoundDrawablePadding=dp(context,14f)
            }
            layoutParams=LinearLayout.LayoutParams(-1,-2)
            setOnCheckedChangeListener { _,v -> onChange(v) }
            parent.addView(this)
        }
    }
    private fun buildSwitch(context:Context,checked:Boolean,onColor:Int=GREEN,offColor:Int=if(theme==AppTheme.LIGHT) SEPARATOR else Color.rgb(72,72,76)):Switch = Switch(context).apply {
        isChecked=checked
        setSwitchMinWidth(dp(context,51f))
        splitTrack=false
        trackTintList=null
        thumbTintList=null
        fun pill(color:Int,width:Float,height:Float)=shape(context,color,height/2).apply {
            setSize(dp(context,width),dp(context,height))
        }
        trackDrawable=StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked),pill(onColor,51f,31f))
            addState(intArrayOf(),pill(offColor,51f,31f))
        }
        thumbDrawable=android.graphics.drawable.InsetDrawable(pill(Color.WHITE,27f,27f),dp(context,2f))
    }
    fun toggle(parent:LinearLayout,label:String,checked:Boolean,icon:String="",subtitle:String="",onChange:(Boolean)->Unit):Switch {
        divider(parent)
        val context=parent.context
        if(subtitle.isBlank()) {
            return buildSwitch(context,checked).apply {
                text=label;textSize=TEXT_ROW;setTextColor(TEXT);includeFontPadding=false
                typeface=Typeface.create("sans-serif",Typeface.NORMAL)
                maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;tag=TAG_ROW_TITLE
                setPadding(dp(context,CARD_PAD_H),dp(context,12f),dp(context,CARD_PAD_H),dp(context,12f))
                minHeight=dp(context,ROW_MIN_HEIGHT);minimumHeight=minHeight
                setSwitchPadding(dp(context,12f))
                if(icon.isNotBlank()) { setCompoundDrawablesRelative(BadgeDrawable(context,icon).apply { setBounds(0,0,dp(context,29f),dp(context,29f)) },null,null,null);compoundDrawablePadding=dp(context,13f) }
                layoutParams=LinearLayout.LayoutParams(-1,-2);setOnCheckedChangeListener { _,v -> onChange(v) };parent.addView(this)
            }
        }
        val row=LinearLayout(context).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(context,CARD_PAD_H),dp(context,13f),dp(context,CARD_PAD_H),dp(context,13f))
            minimumHeight=dp(context,ROW_MIN_HEIGHT);background=rowBackground()
            isClickable=true;isFocusable=true
        }
        if(icon.isNotBlank()) row.addView(BadgeView(context,icon),LinearLayout.LayoutParams(dp(context,29f),dp(context,29f)).apply { marginEnd=dp(context,13f) })
        val labels=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        labels.addView(text(context,label,TEXT_ROW,TEXT).apply { tag=TAG_ROW_TITLE;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;setLineSpacing(dp(context,2f).toFloat(),1f) })
        labels.addView(text(context,subtitle,TEXT_SUBTITLE,MUTED).apply { tag=TAG_ROW_SUBTITLE;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;setLineSpacing(dp(context,2f).toFloat(),1f) },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(context,3f) })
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
        val row=LinearLayout(parent.context).apply { tag=SECTION;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(context,CARD_PAD_H),0,dp(context,8f),dp(context,SECTION_GAP)) }
        if(theme==AppTheme.DAWN) {
            row.addView(DawnArt.StarGlyphView(parent.context),LinearLayout.LayoutParams(dp(parent.context,10f),dp(parent.context,10f)).apply { marginEnd=dp(parent.context,6f) })
        }
        row.addView(text(parent.context,title,TEXT_SECTION,MUTED).apply { tag=TAG_SECTION_TITLE;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END },LinearLayout.LayoutParams(0,-2,1f))
        parent.addView(row,LinearLayout.LayoutParams(-1,-2))
    }
    private class HelpButton(context:Context,var message:String):TextView(context)
    /** Guidance stays out of the way: a small "?" that opens the text in a popover. */
    fun help(parent:LinearLayout,message:String) {
        val context=parent.context
        val header=(parent.childCount-1 downTo 0).map { parent.getChildAt(it) }.firstOrNull { it.tag==SECTION } as? LinearLayout
        (header?.getChildAt(header.childCount-1) as? HelpButton)?.let { it.message+="\n\n"+message;return }
        val button=HelpButton(context,message).apply {
            text="?";textSize=12f;typeface=Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER;setTextColor(MUTED)
            background=shape(context,CONTROL,11f);contentDescription=tr("Hướng dẫn")
            setOnClickListener { popover(this,this.message) }
        }
        val size=LinearLayout.LayoutParams(dp(context,22f),dp(context,22f))
        if(header!=null) header.addView(button,size)
        else parent.addView(LinearLayout(context).apply { gravity=Gravity.END;setPadding(0,dp(context,2f),dp(context,8f),dp(context,14f));addView(button,size) },LinearLayout.LayoutParams(-1,-2))
    }
    private fun popover(anchor:View,message:String) {
        val context=anchor.context;val screen=context.resources.displayMetrics
        val width=minOf(dp(context,290f),screen.widthPixels-dp(context,32f))
        val body=text(context,message,14f,TEXT).apply {
            setLineSpacing(dp(context,3f).toFloat(),1f);setPadding(dp(context,16f),dp(context,13f),dp(context,16f),dp(context,13f))
            background=GradientDrawable().apply { cornerRadius=dp(context,14f).toFloat();setColor(when(theme) { AppTheme.GLASS -> Color.rgb(52,57,84);AppTheme.DAWN -> DawnArt.CARD_ELEVATED;AppTheme.LIGHT -> SURFACE;else -> Color.rgb(72,72,76) });setStroke(dp(context,1f),when(theme) { AppTheme.DAWN -> DawnArt.CARD_STROKE;AppTheme.LIGHT -> SEPARATOR;else -> Color.argb(50,255,255,255) }) }
        }
        val popup=PopupWindow(body,width,-2,true).apply { setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));elevation=dp(context,12f).toFloat();isOutsideTouchable=true }
        body.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED)
        val at=IntArray(2).also { anchor.getLocationOnScreen(it) }
        val x=(at[0]+anchor.width-width).coerceAtLeast(dp(context,16f))
        val y=if(at[1]>screen.heightPixels*.6f) at[1]-body.measuredHeight-dp(context,6f) else at[1]+anchor.height+dp(context,6f)
        popup.showAtLocation(anchor,Gravity.TOP or Gravity.START,x,y)
        if(duration()>0L) { body.pivotX=body.measuredWidth.toFloat();body.pivotY=0f;body.scaleX=.94f;body.scaleY=.94f;body.alpha=0f;body.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).setInterpolator(EASE_OUT).start() }
    }
    fun note(parent:LinearLayout,value:String) { parent.addView(text(parent.context,value,TEXT_SUBTITLE,MUTED).apply { setLineSpacing(dp(context,3f).toFloat(),1f);setPadding(dp(context,CARD_PAD_H),0,dp(context,CARD_PAD_H),dp(context,18f)) },LinearLayout.LayoutParams(-1,-2)) }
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
        val group=group(body)
        items.forEachIndexed { index,label ->
            val color=labelColor?.invoke(index) ?: TEXT
            row(group,label,if(index==selected) "✓" else "",color=color) { dismiss();onSelect(index) }.apply {
                showChevron=false
                if(labelColor!=null) checkColor=color
                preview?.invoke(index)?.let { leadingPreview=it }
            }
        }
        if(note.isNotBlank()) note(body,note)
    }
    fun multiChoices(context:Context,title:String,items:List<String>,checked:BooleanArray,onApply:(BooleanArray)->Unit):Dialog {
        val values=checked.copyOf(items.size)
        val dialog=sheet(context,title) { body,_ ->
            val group=group(body)
            items.forEachIndexed { index,label ->
                val check=CheckBox(context).apply { text=label;textSize=TEXT_ROW;setTextColor(TEXT);buttonTintList=ColorStateList.valueOf(ACCENT);isChecked=values[index];setPadding(dp(context,CARD_PAD_H),dp(context,12f),dp(context,CARD_PAD_H),dp(context,12f));minHeight=dp(context,ROW_MIN_HEIGHT);setOnCheckedChangeListener { _,on -> values[index]=on } }
                divider(group);group.addView(check,LinearLayout.LayoutParams(-1,-2))
            }
        }
        setDone(dialog,tr("Áp dụng")) { onApply(values);dialog.dismiss() };return dialog
    }
    fun confirm(context:Context,title:String,message:String,positive:String=tr("Xóa"),destructive:Boolean=true,onConfirm:()->Unit):Dialog = sheet(context,title) { body,dismiss ->
        note(body,message);val group=group(body)
        row(group,positive,color=if(destructive) RED else ACCENT) { onConfirm();dismiss() }
        row(group,tr("Hủy"),color=ACCENT) { dismiss() }
    }
    fun showMessage(context:Context,title:String,message:String):Dialog = sheet(context,title) { body,_ -> note(body,message) }
    fun input(context:Context,title:String,value:String,hint:String,onApply:(String)->Unit):Dialog {
        lateinit var input:EditText
        val dialog=sheet(context,title) { body,_ ->
            input=EditText(context).apply { setText(value);this.hint=hint;setTextColor(TEXT);setHintTextColor(MUTED);textSize=TEXT_ROW;setPadding(dp(context,CARD_PAD_H),dp(context,14f),dp(context,CARD_PAD_H),dp(context,14f));background=shape(context,ELEVATED,CARD_RADIUS) }
            body.addView(input,LinearLayout.LayoutParams(-1,-2))
        }
        setDone(dialog,tr("Áp dụng")) { onApply(input.text.toString());dialog.dismiss() };return dialog
    }
    fun date(context:Context,title:String,value:LocalDate,onApply:(LocalDate)->Unit):Dialog =
        CalendarMonthPicker.show(context,title,value,setOf(value),multiple=false) { onApply(it.single()) }
    fun time(context:Context,title:String,value:LocalTime,onApply:(LocalTime)->Unit):Dialog {
        lateinit var hour:NumberPicker;lateinit var minute:NumberPicker
        val dialog=sheet(context,title) { body,_ ->
            val wheels=LinearLayout(context).apply { gravity=Gravity.CENTER };val group=group(body);group.addView(wheels,LinearLayout.LayoutParams(-1,dp(context,210f)))
            hour=wheel(context,0,23,value.hour);minute=wheel(context,0,59,value.minute)
            hour.setFormatter { String.format(java.util.Locale.ROOT,"%02d",it) };minute.setFormatter { String.format(java.util.Locale.ROOT,"%02d",it) }
            wheels.addView(hour,LinearLayout.LayoutParams(0,-1,1f));wheels.addView(text(context,":",24f).apply { gravity=Gravity.CENTER },LinearLayout.LayoutParams(dp(context,24f),-1));wheels.addView(minute,LinearLayout.LayoutParams(0,-1,1f))
        }
        setDone(dialog,tr("Áp dụng")) { onApply(LocalTime.of(hour.value,minute.value));dialog.dismiss() };return dialog
    }
    internal fun wheel(context:Context,min:Int,max:Int,value:Int)=NumberPicker(context).apply {
        minValue=min;maxValue=max;this.value=value;wrapSelectorWheel=false;descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS
        if(Build.VERSION.SDK_INT>=29) { textColor=TEXT;textSize=dp(context,22f).toFloat();selectionDividerHeight=dp(context,1f) }
    }
    internal var lastMenu:PopupWindow?=null
    fun menu(context:Context,anchor:View,items:List<Action>):PopupWindow {
        if(context is Activity) hideKeyboard(context)
        val menuFill=when(theme) { AppTheme.GLASS -> Color.rgb(40,44,66);AppTheme.LIGHT -> SURFACE;else -> ELEVATED }
        val body=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(context,4f),dp(context,4f),dp(context,4f),dp(context,4f));background=shape(context,menuFill,14f).apply { if(theme==AppTheme.DAWN) setStroke(1,DawnArt.CARD_STROKE) else if(theme==AppTheme.LIGHT) setStroke(1,SEPARATOR) } }
        val popup=PopupWindow(body,dp(context,245f),-2,true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));elevation=dp(context,12f).toFloat();isOutsideTouchable=true;inputMethodMode=PopupWindow.INPUT_METHOD_NOT_NEEDED
            setOnDismissListener { if(lastMenu===this) lastMenu=null }
        }
        // iOS context menu: label-coloured text, no chevrons (items act, they don't navigate), a trailing ✓ marks the current choice.
        items.forEach { item -> row(body,item.title,color=if(item.color==ACCENT) TEXT else item.color) { popup.dismiss();item.action() }.showChevron=false }
        lastMenu=popup
        // Open upward and right-aligned for buttons in the lower/right part of the screen (the + button).
        val width=dp(context,245f);body.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED)
        val at=IntArray(2).also { anchor.getLocationOnScreen(it) };val screen=context.resources.displayMetrics
        val x=if(at[0]+anchor.width/2>screen.widthPixels/2) anchor.width-width else 0
        val y=if(at[1]>screen.heightPixels/2) at[1]-body.measuredHeight-dp(context,8f) else at[1]+anchor.height+dp(context,8f)
        popup.showAtLocation(anchor,android.view.Gravity.TOP or android.view.Gravity.START,at[0]+x,y)
        if(duration()>0L) { body.pivotX=0f;body.pivotY=0f;body.scaleX=.9f;body.scaleY=.9f;body.alpha=0f;body.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(240).setInterpolator(EASE_OUT).start() }
        return popup
    }
}
