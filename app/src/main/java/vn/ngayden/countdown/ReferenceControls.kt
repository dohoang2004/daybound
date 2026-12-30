package vn.ngayden.countdown

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** The parts of a row in their order from the left, whichever of them exist. */
private class RowParts(private val row:LinearLayout,labels:android.view.View) {
    private val made=arrayOfNulls<android.view.View>(5).also { it[0]=labels }
    fun has(rank:Int)=made[rank]!=null
    fun put(rank:Int,view:android.view.View,params:LinearLayout.LayoutParams) {
        row.addView(view,row.indexOfChild((rank-1 downTo 0).firstNotNullOf { made[it] })+1,params);made[rank]=view
    }
    fun show(rank:Int,on:Boolean,view:()->android.view.View) { if(on) view().visibility=android.view.View.VISIBLE else made[rank]?.visibility=android.view.View.GONE }
}
class LineRow(
    context:Context,
    title:String,
    value:String="",
    icon:Int=0,
    chevron:Boolean=true,
    titleColor:Int?=null,
    subtitle:String="",
    selector:Boolean=false
):LinearLayout(context) {
    // Subtitle, value and the two arrows exist only once something shows them.
    private val labels=LinearLayout(context).apply { orientation=VERTICAL }
    private val parts=RowParts(this,labels)
    private var hasPreview=false
    private val previewHost by lazy(LazyThreadSafetyMode.NONE) { FrameLayout(context).apply {
        visibility=GONE;hasPreview=true
        this@LineRow.addView(this,0,LayoutParams(ReferenceUi.dp(context,40f),ReferenceUi.dp(context,40f)).apply { marginEnd=ReferenceUi.dp(context,12f) })
    } }
    internal val iconView=android.widget.ImageView(context).apply {
        tag="row_icon"
        scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility=GONE
    }
    internal val titleView:TextView=ReferenceUi.text(context,title,ReferenceUi.TEXT_ROW,titleColor ?: ReferenceUi.TEXT).apply {
        tag=ReferenceUi.TAG_ROW_TITLE;maxLines=if(resources.configuration.fontScale>=1.2f) 4 else 2;ellipsize=TextUtils.TruncateAt.END
        setLineSpacing(ReferenceUi.dp(context,2f).toFloat(),1f)
    }
    private var hasSubtitle=false
    internal val subtitleView:TextView by lazy(LazyThreadSafetyMode.NONE) { ReferenceUi.text(context,this.subtitle,ReferenceUi.TEXT_SUBTITLE,ReferenceUi.LINE_MUTED).apply {
        tag=ReferenceUi.TAG_ROW_SUBTITLE;maxLines=if(resources.configuration.fontScale>=1.2f) 4 else 2;ellipsize=TextUtils.TruncateAt.END
        setLineSpacing(ReferenceUi.dp(context,1.5f).toFloat(),1f)
        visibility=if(text.isBlank()) GONE else VISIBLE
        hasSubtitle=true;labels.addView(this,LayoutParams(-1,-2).apply { topMargin=ReferenceUi.dp(context,4f) })
    } }
    internal val valueView:TextView by lazy(LazyThreadSafetyMode.NONE) { ReferenceUi.text(context,"",ReferenceUi.TEXT_BODY,ReferenceUi.LINE_MUTED).apply {
        tag=ReferenceUi.TAG_ROW_VALUE;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        visibility=GONE
        if(resources.configuration.fontScale>=1.2f) {
            // A whole date fits, and the longest word of the name is not broken for it.
            val screen=resources.displayMetrics.widthPixels;val word=titleView.text.split(' ').maxOf { titleView.paint.measureText(it) }.toInt()
            maxWidth=(screen-ReferenceUi.dp(context,150f)-word).coerceIn(screen*3/10,screen*46/100);maxLines=2;gravity=Gravity.END
        }
        parts.put(1,this,LayoutParams(-2,-2).apply { marginStart=ReferenceUi.dp(context,8f) })
    } }
    var checkColor:Int=ReferenceUi.ACCENT
        set(value) { field=value;if(parts.has(4)) checkView.color=value }
    var checked:Boolean=false
        set(value) { field=value;syncValue() }
    var leadingPreview:android.graphics.drawable.Drawable?=null
        set(value) {
            field=value
            if(value!=null) {
                val host=previewHost
                host.removeAllViews()
                val size=ReferenceUi.dp(context,40f)
                val radius=ReferenceUi.dp(context,ReferenceUi.R_THUMB).toFloat()
                host.layoutParams=(host.layoutParams as LayoutParams).apply { width=size;height=size }
                host.outlineProvider=object:android.view.ViewOutlineProvider() {
                    override fun getOutline(view:android.view.View,outline:Outline) { outline.setRoundRect(0,0,view.width,view.height,radius) }
                }
                host.clipToOutline=true
                host.addView(object:android.widget.ImageView(context) {
                    private val clip=Path()
                    override fun onDraw(canvas:Canvas) {
                        clip.reset();clip.addRoundRect(0f,0f,width.toFloat(),height.toFloat(),radius,radius,Path.Direction.CW)
                        canvas.save();canvas.clipPath(clip);super.onDraw(canvas);canvas.restore()
                    }
                }.apply {
                    scaleType=android.widget.ImageView.ScaleType.FIT_XY
                    setImageDrawable(value)
                },FrameLayout.LayoutParams(size,size))
                host.visibility=VISIBLE
                iconView.visibility=GONE
            } else if(hasPreview) {
                previewHost.removeAllViews()
                previewHost.clipToOutline=false
                previewHost.outlineProvider=android.view.ViewOutlineProvider.BACKGROUND
                previewHost.visibility=GONE
            }
        }
    var leadingPreviewView:android.view.View?=null
        set(value) {
            field=value
            if(value!=null) {
                val host=previewHost
                host.removeAllViews()
                val wide=value is LiquidGlass.SampleView
                val w=ReferenceUi.dp(context,if(wide) 46f else 32f);val h=ReferenceUi.dp(context,if(wide) 32f else 44f)
                val radius=ReferenceUi.dp(context,ReferenceUi.R_THUMB).toFloat()
                host.layoutParams=(host.layoutParams as LayoutParams).apply { width=w;height=h }
                host.outlineProvider=object:android.view.ViewOutlineProvider() {
                    override fun getOutline(view:android.view.View,outline:Outline) { outline.setRoundRect(0,0,view.width,view.height,radius) }
                }
                host.clipToOutline=true
                host.addView(value,FrameLayout.LayoutParams(w,h))
                host.visibility=VISIBLE
                iconView.visibility=GONE
            } else if(hasPreview) {
                previewHost.removeAllViews()
                previewHost.clipToOutline=false
                previewHost.outlineProvider=android.view.ViewOutlineProvider.BACKGROUND
                previewHost.visibility=GONE
            }
        }
    private val checkView by lazy(LazyThreadSafetyMode.NONE) { CheckView(context,checkColor).apply {
        parts.put(4,this,LayoutParams(ReferenceUi.dp(context,20f),ReferenceUi.dp(context,20f)).apply { marginStart=ReferenceUi.dp(context,8f) })
    } }
    internal val chevronView by lazy(LazyThreadSafetyMode.NONE) { ChevronView(context,ReferenceUi.LINE_CHEVRON).apply {
        visibility=GONE;parts.put(2,this,LayoutParams(ReferenceUi.dp(context,8f),ReferenceUi.dp(context,13f)).apply { marginStart=ReferenceUi.dp(context,8f) })
    } }
    internal val selectorView by lazy(LazyThreadSafetyMode.NONE) { UpDownChevronView(context,ReferenceUi.LINE_MUTED).apply {
        tag="row_selector_chevron";visibility=GONE
        parts.put(3,this,LayoutParams(ReferenceUi.dp(context,if(form) 10f else 13f),ReferenceUi.dp(context,if(form) 13f else 17f)).apply { marginStart=ReferenceUi.dp(context,4f) })
    } }
    /** The sizes of a form. Set before anything but the title is on show. */
    var form=false
        set(on) { field=on;if(on && parts.has(3)) selectorView.layoutParams=(selectorView.layoutParams as LayoutParams).apply { width=ReferenceUi.dp(context,10f);height=ReferenceUi.dp(context,13f) } }
    private var ready=false
    var showChevron:Boolean=chevron
        set(value) { field=value;updateAccessories() }
    var showSelector:Boolean=selector
        set(value) { field=value;updateAccessories() }
    var valuePill:Boolean=false
        set(value) { field=value;syncValue() }
    var value:String=value
        set(v) { field=v;syncValue() }
    var subtitle:String=subtitle
        set(v) {
            field=v
            if(v.isNotBlank() || hasSubtitle) { subtitleView.text=v;subtitleView.visibility=if(v.isBlank()) GONE else VISIBLE }
            minimumHeight=ReferenceUi.dp(context,if(v.isBlank()) 54f else 60f)
            (iconView.layoutParams as? LayoutParams)?.let { lp ->
                lp.gravity=if(v.isBlank()) Gravity.CENTER_VERTICAL else Gravity.TOP
                lp.topMargin=0
                iconView.layoutParams=lp
            }
            if(ready) syncValue()
        }
    val title:String get()=titleView.text.toString()

    fun setChevronRotation(degrees:Float,animate:Boolean=true) {
        if(animate && ReferenceUi.duration()>0L) {
            chevronView.animate().rotation(degrees).setDuration(220L).setInterpolator(ReferenceUi.EASE_OUT).start()
        } else {
            chevronView.animate().cancel()
            chevronView.rotation=degrees
        }
    }

    init {
        orientation=HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
        val padH=ReferenceUi.dp(context,16f)
        val padV=ReferenceUi.dp(context,12f)
        setPadding(padH,padV,padH,padV)
        minimumHeight=ReferenceUi.dp(context,if(subtitle.isBlank()) 54f else 60f)
        if(icon!=0) {
            iconView.setImageDrawable(ReferenceUi.tintedLineDrawable(context,icon,titleColor ?: ReferenceUi.LINE_ICON))
            iconView.visibility=VISIBLE
        }
        val iconSize=ReferenceUi.dp(context,24f)
        addView(iconView,LayoutParams(iconSize,iconSize).apply {
            marginEnd=ReferenceUi.dp(context,12f)
            gravity=if(subtitle.isBlank()) Gravity.CENTER_VERTICAL else Gravity.TOP
        })
        labels.addView(titleView,LayoutParams(-1,-2))
        if(subtitle.isNotBlank()) subtitleView // shows itself
        addView(labels,LayoutParams(0,-2,1f))
        setOnTouchListener { v,event ->
            if(v.isClickable && ReferenceUi.duration()>0L) {
                when(event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN ->
                        v.animate().scaleX(.985f).scaleY(.985f).setDuration(90L).setInterpolator(ReferenceUi.EASE_OUT).start()
                    android.view.MotionEvent.ACTION_UP,android.view.MotionEvent.ACTION_CANCEL ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(220L).setInterpolator(ReferenceUi.SPRING_OUT).start()
                }
            }
            false
        }
        ready=true
        syncValue()
    }

    override fun setClickable(clickable:Boolean) {
        super.setClickable(clickable)
        if(!ready) return
        background=if(clickable) ReferenceUi.rowBackground() else null
        updateAccessories()
    }

    private fun syncValue() {
        val tick=checked || value=="✓";val v=if(value=="✓") "" else value
        parts.show(4,tick) { checkView };isSelected=tick
        val shown=v.isNotBlank() || parts.has(1)
        if(shown) { valueView.text=v;valueView.visibility=if(v.isBlank()) GONE else VISIBLE }
        if(!shown) {} else if(valuePill) {
            valueView.setTextColor(if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.TEXT else Color.rgb(242,242,242))
            valueView.background=ReferenceUi.shape(context,if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.CONTROL else Color.rgb(28,28,30),ReferenceUi.R_THUMB)
            valueView.setPadding(ReferenceUi.dp(context,8f),ReferenceUi.dp(context,4f),ReferenceUi.dp(context,8f),ReferenceUi.dp(context,4f))
        } else {
            valueView.setTextColor(ReferenceUi.LINE_MUTED)
            valueView.background=null
            valueView.setPadding(0,0,0,0)
        }
        contentDescription=if(v.isNotBlank()) "$title, $v" else if(subtitle.isNotBlank()) "$title, $subtitle" else title
        updateAccessories()
    }

    private fun updateAccessories() {
        if(!ready) return
        parts.show(3,showSelector && isClickable && !valuePill) { selectorView }
        parts.show(2,!showSelector && showChevron && isClickable && !valuePill) { chevronView }
    }
}
/** Single-line (or bounded) text that shrinks from [maxSp] down to [minSp] so large countdown digits never clip. */
open class AutoFitTextView(context:Context,var maxSp:Float=150f,private val minSp:Float=20f):TextView(context) {
    /** When true, trims font ascent/descent whitespace around all-digit numbers so labels sit right below them. */
    var tightDigits:Boolean=false
    /** Measures the ink itself and never lets it leave the box (the page of a day). Off, the home page keeps the room it always had beside the number. */
    var fitInk:Boolean=false
    private var lastText:CharSequence=""
    private var lastWidth=0
    private var lastMaxSp=maxSp
    private var lastLetterSpacing=0f
    private var lastFontScale=0f
    private val tightBounds=Rect()
    init { setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,maxSp) }
    private fun isTightDigitMode(s:String)=tightDigits && maxLines==1 && s.isNotEmpty() && s.all { it.isDigit() }
    private fun lsPad():Int = kotlin.math.ceil(kotlin.math.abs(paint.letterSpacing)*paint.textSize*0.5f).toInt()+2
    private fun neededWidth(s:String):Float {
        if(s.isEmpty()) return 0f
        if(!fitInk) return paint.measureText(s)
        if(isTightDigitMode(s)) {
            paint.getTextBounds(s,0,s.length,tightBounds)
            return tightBounds.width()+lsPad()*2f
        }
        val adv=paint.measureText(s)
        val desired=android.text.Layout.getDesiredWidth(s,paint)
        paint.getTextBounds(s,0,s.length,tightBounds)
        val inkRight=maxOf(adv,tightBounds.right.toFloat())-minOf(0,tightBounds.left)
        return maxOf(adv,desired,inkRight)+4f
    }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val mode=MeasureSpec.getMode(widthMeasureSpec)
        val specAvail=if(mode==MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else MeasureSpec.getSize(widthMeasureSpec)
        val maxAvail=if(maxWidth in 1 until Int.MAX_VALUE) maxWidth else Int.MAX_VALUE
        val limit=minOf(specAvail,maxAvail)
        val avail=if(limit==Int.MAX_VALUE) 0 else (limit-paddingLeft-paddingRight).coerceAtLeast(1)
        val s=text?.toString().orEmpty()
        val ls=letterSpacing
        val fs=resources.configuration.fontScale
        if(s!=lastText || maxSp!=lastMaxSp || ls!=lastLetterSpacing || fs!=lastFontScale || (avail>0 && avail!=lastWidth)) {
            lastWidth=avail;lastText=s;lastMaxSp=maxSp;lastLetterSpacing=ls;lastFontScale=fs
            var size=maxSp
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,size)
            if(avail>0) {
                while(size>minSp && neededWidth(s)>avail) {
                    size=(size-if(!fitInk) 4f else if(size-minSp>8f) 2f else 1f).coerceAtLeast(minSp)
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,size)
                }
            }
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        if(isTightDigitMode(s)) {
            paint.getTextBounds(s,0,s.length,tightBounds)
            val padH=lsPad()
            val padV=(2f*resources.displayMetrics.density+0.5f).toInt()
            val tightH=(tightBounds.height()+paddingTop+paddingBottom+padV*2).coerceAtLeast(1)
            val tightW=if(MeasureSpec.getMode(widthMeasureSpec)==MeasureSpec.EXACTLY) measuredWidth
                else if(!fitInk) kotlin.math.ceil(paint.measureText(s).toDouble()).toInt()+paddingLeft+paddingRight
                else (tightBounds.width()+padH*2+paddingLeft+paddingRight).coerceAtMost(limit)
            setMeasuredDimension(tightW,tightH)
        } else if(fitInk && maxLines==1 && s.isNotEmpty() && mode!=MeasureSpec.EXACTLY) {
            val needW=(kotlin.math.ceil(neededWidth(s).toDouble()).toInt()+paddingLeft+paddingRight).coerceAtMost(limit)
            if(measuredWidth<needW) super.onMeasure(MeasureSpec.makeMeasureSpec(needW,MeasureSpec.EXACTLY),heightMeasureSpec)
        }
    }
    override fun onDraw(canvas:Canvas) {
        val s=text?.toString().orEmpty()
        if(isTightDigitMode(s)) {
            paint.getTextBounds(s,0,s.length,tightBounds)
            val padH=lsPad()
            val halfLs=padH-2
            val padT=paddingTop+2f*resources.displayMetrics.density
            paint.color=currentTextColor
            val endAligned=(gravity and Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) in setOf(Gravity.END,Gravity.RIGHT)
            val lsAdjust=if(paint.letterSpacing<0f) halfLs else 0
            val drawX=if(!fitInk) paddingLeft.toFloat()-minOf(0,tightBounds.left)
                else if(endAligned) width-paddingRight-padH-tightBounds.right.toFloat()+lsAdjust
                else paddingLeft+padH-tightBounds.left.toFloat()
            val drawY=padT-tightBounds.top.toFloat()
            canvas.drawText(s,drawX,drawY,paint)
            return
        }
        super.onDraw(canvas)
    }
}
/** Shared hero countdown view used by both the home screen and [DayActivity]: never clips digits, words, or clocks. */
internal class HeroNumberView(
    context:Context,
    private val digitMaxSp:Float,
    private val wordMaxSp:Float,
    ink:Int,
    alignEnd:Boolean=false,
    private val digitLetterSpacing:Float=-0.04f,
    minSp:Float=12f
):AutoFitTextView(context,digitMaxSp,minSp) {
    init {
        tightDigits=true
        fitInk=true
        typeface=DawnArt.thinNumberTypeface
        fontFeatureSettings="tnum"
        letterSpacing=digitLetterSpacing
        includeFontPadding=false
        maxLines=1
        setHorizontallyScrolling(false)
        ellipsize=null
        gravity=if(alignEnd) Gravity.END else Gravity.START
        setTextColor(ink)
    }

    fun setCount(value:String) {
        val isWordOrClock=value.any { !it.isDigit() }
        maxSp=if(isWordOrClock) wordMaxSp else digitMaxSp
        letterSpacing=if(isWordOrClock || value.length<=1) 0f else digitLetterSpacing
        text=value
        requestLayout()
    }
}

internal fun posterTimeLeft(event:Event,local:java.time.Clock,occ:Occurrence=Countdown.occurrence(event,local)):CountComponent? {
    if(occ.past || !Countdown.inAutoClockWindow(event,local,occ)) return null
    val parts=Countdown.components(event,local,seconds=false)
    parts.firstOrNull { it.unit==CountUnit.HOURS && it.value>0 }?.let { return it }
    val minutePart=parts.firstOrNull { it.unit==CountUnit.MINUTES } ?: return null
    val minutes=minutePart.value.coerceAtLeast(1)
    return CountComponent(minutes,Lang.unit(CountUnit.MINUTES,minutes),unit=CountUnit.MINUTES)
}

internal class V7PosterView(context:Context,private val day:Boolean,private val form:Boolean=false,private val orb:Boolean=true):android.view.View(context) {
    private data class SkyKey(val w:Int,val h:Int,val day:Boolean,val rain:Boolean,val form:Boolean,val orb:Boolean)
    companion object {
        /** Q-149: opening the app sends the sun or the eclipse along its arc. 0 = still, negative = starts with the next frame. */
        private var opening=0L
        private const val PACE=1.55f
        /** The eclipse behind Settings and the editor: whole, at the right, clear of the clock. */
        private const val ORB_X=314f
        private const val ORB_Y=108f
        private const val ORB_R=60f
        /** Skips the part of the arc that is still outside the screen. */
        private const val LEAD=400f
        fun open(window:android.view.Window?=null) { if(!DeviceTier.low && ReferenceUi.duration()>0L) { opening=-1L;window?.let { ReferenceUi.quick(it,2_200L) } } }
        /** On its way: started and not there yet. Whatever can wait, waits. */
        val moving get()=opening!=0L && opening!=-1L
        fun settle() { opening=0L }
        private val skies=object:android.util.LruCache<SkyKey,Bitmap>(28*1024*1024) {
            override fun sizeOf(key:SkyKey,value:Bitmap)=value.allocationByteCount
        }
        private val blurred=java.util.WeakHashMap<Bitmap,Pair<Float,Bitmap?>>()
        /** Q-187: a finished sky moves to the GPU, ready to draw, and the copy in RAM is dropped. Tests draw on the CPU and cannot. */
        internal var onGpu=true
        /** A finished picture lives on the GPU only; without this it is held twice. [keep]: the caller still reads the copy in RAM. */
        internal fun toGpu(drawn:Bitmap,keep:Boolean=false):Bitmap {
            val ready=if(onGpu && !DeviceTier.low) drawn.copy(Bitmap.Config.HARDWARE,false) else null
            if(ready!=null && !keep) drawn.recycle()
            return ready ?: drawn.apply { prepareToDraw() }
        }
        fun clearSkies() {
            skies.evictAll()
            synchronized(blurred) { blurred.clear() }
        }
        fun warmForms(context:Context,w:Int,h:Int) {
            if(DeviceTier.low || w<=0 || h<=0) return
            val view=V7PosterView(context.applicationContext,ReferenceUi.theme==AppTheme.LIGHT,true)
            view.load(w,h,view.rain,true)
            V7PosterView(context.applicationContext,view.day,true,orb=false).load(w,h,view.rain,true)
        }

        /** Soft clouds along the top edge and still drops, in 360-wide units. */
        internal fun drawWetGlass(c:Canvas,h:Float,drops:Int) {
            val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            for((x,w,a) in listOf(Triple(72f,250f,0x8C6A7594.toInt()),Triple(270f,220f,0x805D6888.toInt()))) {
                c.save();c.translate(x,0f);c.scale(1f,.36f)
                p.shader=RadialGradient(0f,0f,w*.7f,a,a and 0xFFFFFF,Shader.TileMode.CLAMP)
                c.drawCircle(0f,0f,w*.7f,p);c.restore()
            }
            p.shader=null
            val random=java.util.Random(111)
            repeat(drops) {
                val x=random.nextFloat()*360;val y=random.nextFloat()*h;val s=1f+random.nextFloat()*random.nextFloat()*3.4f
                p.style=Paint.Style.FILL;p.color=0x1AFFFFFF;c.drawOval(x-s,y-s*1.1f,x+s,y+s*1.1f,p)
                p.style=Paint.Style.STROKE;p.strokeWidth=.5f;p.color=0x4DFFFFFF;c.drawArc(x-s,y-s*1.1f,x+s,y+s*1.1f,20f,140f,false,p)
                p.style=Paint.Style.FILL;p.color=0x80FFFFFF.toInt();c.drawCircle(x-s*.35f,y-s*.45f,s*.18f,p)
            }
        }

        /** [pixels]: the same sky still in RAM, if there is one. */
        private fun soften(sky:Bitmap,density:Float,frost:Float,pixels:Bitmap=sky) {
            synchronized(blurred) {
                if(blurred[sky]?.first==frost) return
                blurred[sky]=frost to blurred[sky]?.second // claimed; the old one stays on screen meanwhile
            }
            val step=maxOf(frost/4f,1f)
            val source=if(pixels.config==Bitmap.Config.HARDWARE) pixels.copy(Bitmap.Config.ARGB_8888,false) ?: return else pixels
            val soft=blur(source,step*density,(frost/step).toInt().coerceAtLeast(1))
            if(source!==pixels) source.recycle()
            synchronized(blurred) { if(blurred[sky]?.first==frost) blurred[sky]=frost to soft }
        }

        /** Shrinks by [step], then three box passes of [reach] pixels each way: close to a Gaussian. */
        internal fun blur(bitmap:Bitmap,step:Float,reach:Int):Bitmap {
            val w=(bitmap.width/step).toInt().coerceAtLeast(1)
            val h=(bitmap.height/step).toInt().coerceAtLeast(1)
            val box=2*reach+1
            val small=Bitmap.createScaledBitmap(bitmap,w,h,true)
            var src=IntArray(w*h)
            var dst=IntArray(w*h)
            small.getPixels(src,0,w,0,0,w,h)
            repeat(3) {
                for(horizontal in listOf(true,false)) {
                    val length=if(horizontal) w else h
                    val stride=if(horizontal) 1 else w
                    repeat(if(horizontal) h else w) { line ->
                        val start=if(horizontal) line*w else line
                        fun pixel(i:Int)=src[start+i.coerceIn(0,length-1)*stride]
                        var r=0;var g=0;var b=0
                        for(i in -reach..reach) {
                            val p=pixel(i)
                            r+=Color.red(p);g+=Color.green(p);b+=Color.blue(p)
                        }
                        repeat(length) { i ->
                            dst[start+i*stride]=Color.rgb(r/box,g/box,b/box)
                            val add=pixel(i+reach+1);val drop=pixel(i-reach)
                            r+=Color.red(add)-Color.red(drop)
                            g+=Color.green(add)-Color.green(drop)
                            b+=Color.blue(add)-Color.blue(drop)
                        }
                    }
                    val swap=src;src=dst;dst=swap
                }
            }
            return Bitmap.createBitmap(src,w,h,Bitmap.Config.ARGB_8888).apply { prepareToDraw() }
        }
    }
    /** The sky as seen through glass of this [frost] (dp). Another frost is made in the background, once. */
    fun frosted(frost:Float):Bitmap? {
        val sky=artwork ?: return null
        if(frost==0f) return sky
        val ready=synchronized(blurred) { blurred[sky] }
        if(ready?.first!=frost) ArtworkQueue.worker.execute {
            soften(sky,resources.displayMetrics.density*sky.width/width.coerceAtLeast(1),frost)
            postInvalidate()
        }
        return ready?.second
    }
    val rain=ReferenceUi.rain
    private val dest=Rect()
    private val filter=Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    internal var artwork:Bitmap?=null
        private set
    internal var renderCount=0
        private set

    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val w=MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w,if(form) MeasureSpec.getSize(heightMeasureSpec) else (w*440f/360f+0.5f).toInt())
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        releaseArtwork()
        dest.set(0,0,w,h)
        prepareArtwork()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        prepareArtwork()
    }

    fun releaseArtwork() {
        ArtworkQueue.cancel(this)
        if(DeviceTier.low) artwork?.recycle()
        artwork=null
    }

    override fun onDetachedFromWindow() {
        releaseArtwork()
        super.onDetachedFromWindow()
    }

    fun prepareArtwork() {
        if(dest.isEmpty || artwork!=null) return
        load(width,height,rain,false)
    }

    private fun load(width:Int,height:Int,wet:Boolean,warm:Boolean) {
        // The sky behind a form is all soft gradients: at 2.4 px per dp it looks the same and takes a third of the memory.
        val limit=if(DeviceTier.low) WidgetRenderer.MAX_BITMAP_PIXELS/2 else if(!orb) 800_000 else if(form) 1_700_000 else 6_000_000
        val scale=kotlin.math.sqrt(limit.toDouble()/width/height).coerceAtMost(1.0)
        val w=(width*scale).toInt().coerceAtLeast(1)
        val h=(height*scale).toInt().coerceAtLeast(1)
        val key=SkyKey(w,h,day,wet,form,orb)
        val cache=!DeviceTier.low
        if(cache) skies.get(key)?.let {
            if(warm) return
            artwork=it
            invalidate()
            return
        }
        val sky=ReferenceUi.formSkyColor
        val bg=ReferenceUi.BACKGROUND
        val density=resources.displayMetrics.density*w/width
        // The serial worker checks again in case an idle job was already drawing this size.
        fun render():Bitmap {
            if(cache) skies.get(key)?.let { return it }
            val drawn=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            if(wet) drawRainSky(Canvas(drawn),bg,w,h) else if(form) drawFormSky(Canvas(drawn),sky,bg) else drawSky(Canvas(drawn),w,h)
            val ready=toGpu(drawn,keep=true)
            val frost=LiquidGlass.look(LiquidGlass.level).frost
            if(LiquidGlass.supported && LiquidGlass.level>0 && frost>0f) soften(ready,density,frost,drawn)
            if(cache) skies.put(key,ready)
            if(ready!==drawn) drawn.recycle()
            return ready
        }
        if(warm) ArtworkQueue.worker.execute { render() }
        else ArtworkQueue.render(this,::render) {
            artwork=it
            renderCount++
            invalidate()
        }
    }

    private val traveller by lazy { SkyBody(day,rain,home=true) }
    override fun onDraw(canvas:Canvas) {
        if(!form && opening!=0L) {
            // The clock of the frame, not of the drawing, so every step is as long as the one before. The first frame of a
            // cold start takes a while to reach the screen: the arc sets off with the second.
            val now=drawingTime
            val ms=if(opening==-1L) { opening=-2L;LEAD } else { if(opening<0L) opening=now;(now-opening)*PACE+LEAD }
            if(ms<SkyBody.END) {
                canvas.save()
                if(rain) drawRainSky(canvas,ReferenceUi.BACKGROUND,width,height,ms) else drawSky(canvas,width,height,ms)
                canvas.restore()
                // The still picture takes over at the end, so nothing jumps when the motion stops.
                val settled=((ms-SkyBody.END+700f)/700f).coerceIn(0f,1f)
                if(settled>0f) artwork?.let { filter.alpha=(255*settled).toInt();canvas.drawBitmap(it,null,dest,filter);filter.alpha=255 }
                postInvalidateOnAnimation()
                return
            }
            opening=0L
        }
        artwork?.let { canvas.drawBitmap(it,null,dest,filter) }
    }

    /** The home sky, small enough for a stamp. */
    internal fun paintSky(c:Canvas,w:Int,h:Int,wet:Boolean)=if(wet) drawRainSky(c,0xFF1B2233.toInt(),w,h) else drawSky(c,w,h)

    private fun drawFormSky(c:Canvas,sky:Int,bg:Int) {
        val scale=c.width/360f
        c.scale(scale,scale)
        val h=c.height/scale
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val clamp=Shader.TileMode.CLAMP
        p.shader=if(day) LinearGradient(0f,0f,0f,h.coerceAtLeast(621f),
            intArrayOf(sky,0xFFE9D3E3.toInt(),0xFFFFCAA6.toInt(),0xFFF8E2CF.toInt(),0xFFF6F3F1.toInt(),
                0xFFEEF3FA.toInt(),0xFFE1EBF7.toInt(),0xFFD3E2F4.toInt()),
            floatArrayOf(0f,96f,158f,200f,270f,380f,620f,h.coerceAtLeast(621f)).map { it/h.coerceAtLeast(621f) }.toFloatArray(),clamp)
        // Q-179: the launch poster's band of blue and ember, one step quieter than on the home screen.
        else LinearGradient(0f,0f,0f,238f,intArrayOf(sky,0xFF13215C.toInt(),0xFF2B4FCB.toInt(),0xFFA94335.toInt(),0xFF4A2229.toInt(),bg),
            floatArrayOf(0f,.27f,.50f,.70f,.85f,1f),clamp)
        c.drawRect(0f,0f,360f,h,p)
        p.shader=null
        val random=java.util.Random(139)
        if(day) {
            if(orb) {
            p.shader=RadialGradient(294f,110f,104f,intArrayOf(0xFFFFFAF0.toInt(),0xFFFFE3B9.toInt(),0x00FFAC74),
                floatArrayOf(.42f,.47f,1f),clamp)
            c.drawRect(0f,0f,360f,300f,p)
            }
            p.shader=null;p.color=0xABFFFFFF.toInt()
            for((x,y) in listOf(256f to 150f)) {
                c.drawRoundRect(x-36,y-8,x+36,y+8,9f,9f,p)
                c.drawCircle(x-8,y-6,13f,p);c.drawCircle(x+9,y-8,16f,p)
            }
        } else {
            // Dimmer behind the cards: glass would split a bright star into coloured specks.
            for(i in 0 until (h*.34f).toInt()) {
                val y=random.nextFloat()*h
                p.color=Color.argb((38+random.nextInt(85))/(if(y>170f) 3 else 1),220,230,255)
                c.drawCircle(random.nextFloat()*360,y,.35f+random.nextFloat()*.45f,p)
            }
            p.color=Color.BLACK // the stars left the paint half clear
            p.shader=RadialGradient(ORB_X,ORB_Y,ORB_R*1.45f,intArrayOf(0xFF09090C.toInt(),0xF2FFDCC8.toInt(),0x80FFAA8C.toInt(),0x595A82FF,0x005A82FF),
                floatArrayOf(.690f,.699f,.722f,.78f,1f),clamp)
            if(orb) c.drawRect(200f,0f,360f,238f,p)
            p.shader=LinearGradient(0f,50f,0f,230f,intArrayOf(0x00FFFFFF,0x14FFFFFF,0x14FFFFFF,0x00FFFFFF),floatArrayOf(0f,.4f,.65f,1f),clamp)
            for(x in 0 until 170 step 5) c.drawRect(x.toFloat(),50f,x+1f,230f,p)
        }
    }

    /** Q-110/Q-111: slate sky, a silver eclipse behind soft clouds, still drops on the glass. */
    private fun drawRainSky(c:Canvas,bg:Int,width:Int,height:Int,moving:Float=-1f) {
        val scale=width/360f
        c.scale(scale,scale)
        val h=height/scale
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val clamp=Shader.TileMode.CLAMP
        p.shader=if(form) LinearGradient(0f,0f,0f,h,intArrayOf(ReferenceUi.formSkyColor,0xFF1D2638.toInt(),bg),floatArrayOf(0f,.34f,.85f),clamp)
            else LinearGradient(0f,0f,0f,h,intArrayOf(0xFF1A2138.toInt(),0xFF26304C.toInt(),0xFF3A4566.toInt(),0xFF5D6888.toInt(),0xFF2A3148.toInt(),bg),
                floatArrayOf(0f,.28f,.52f,.70f,.86f,1f),clamp)
        c.drawRect(0f,0f,360f,h,p)
        val (cx,cy,r)=if(form) Triple(ORB_X,ORB_Y,ORB_R*1.45f) else Triple(34f,196f,165f)
        val edge=if(form) .69f else 116f/165
        p.shader=RadialGradient(cx,cy,r,intArrayOf(0xFF1A2138.toInt(),0xD9DCE4FF.toInt(),0x73A0B4F0,0x40788CDC,0x00788CDC),
            floatArrayOf(edge,edge+.01f,edge+.036f,edge+.10f,1f),clamp)
        if(moving>=0f) traveller.draw(c,moving) else if(orb) c.drawRect(cx-r,cy-r,cx+r,cy+r,p)
        drawWetGlass(c,h,(h/(if(form) 34 else 13)).toInt())
        if(!form) {
            p.shader=LinearGradient(0f,240f,0f,440f,bg and 0xFFFFFF,bg,clamp)
            c.drawRect(0f,240f,360f,440f,p)
        }
    }

    private fun drawSky(c:Canvas,width:Int,height:Int,moving:Float=-1f) {
        c.scale(width/360f,height/440f)
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val clamp=Shader.TileMode.CLAMP
        val sky=if(day) intArrayOf(0x2B47C4,0x5A78EE,0x9AAEFC,0xFFB08A,0xFCE0D1,0xF4F0E8)
            else intArrayOf(0x0B0C14,0x15235F,0x3460E8,0xD8503C,0x8E3A3A,0x060608)
        val stops=if(day) floatArrayOf(0f,.28f,.5f,.72f,.88f,1f) else floatArrayOf(0f,.28f,.5f,.7f,.84f,1f)
        p.shader=LinearGradient(0f,0f,0f,440f,sky.map { it or Color.BLACK }.toIntArray(),stops,clamp)
        c.drawRect(0f,0f,360f,440f,p)
        p.shader=if(day) RadialGradient(70f,300f,130f,
            intArrayOf(0xFFFFF8EC.toInt(),0xCCFFE4BA.toInt(),0x4DFFB080,0x00FFB080),
            floatArrayOf(40f/130,46f/130,80f/130,1f),clamp)
        else RadialGradient(34f,196f,165f,
            intArrayOf(0xFF09090C.toInt(),0xF2FFDCC8.toInt(),0x80FFAA8C.toInt(),0x595A82FF,0x005A82FF),
            floatArrayOf(116f/165,117.5f/165,121f/165,130f/165,1f),clamp)
        if(moving>=0f) traveller.draw(c,moving) else c.drawRect(0f,0f,360f,440f,p)
        if(!day) {
            p.shader=null
            p.color=0x70FFFFFF
            for((x,y) in listOf(302f to 31f,335f to 242f,193f to 112f,154f to 46f)) c.drawCircle(x,y,.6f,p)
        }
        p.shader=LinearGradient(0f,110f,0f,418f,intArrayOf(0x00FFFFFF,0x17FFFFFF,0x17FFFFFF,0x00FFFFFF),
            floatArrayOf(0f,.4f,.6f,1f),clamp)
        p.alpha=255
        for(x in 216 until 360 step 5) c.drawRect(x.toFloat(),110f,x+1f,418f,p)
        p.shader=LinearGradient(0f,240f,0f,440f,sky.last(),sky.last() or Color.BLACK,clamp)
        c.drawRect(0f,240f,360f,440f,p)
    }
}

/** Gradient thread colours still shared with [TaskSheet]. */
object V7UpcomingListLayout {
    fun colors(light:Boolean)=if(light) intArrayOf(0xFF2F48D8.toInt(),0xFF8A5BE0.toInt(),0xFFFF7A5C.toInt(),0xFFE7A35C.toInt())
        else intArrayOf(0xFF3D5BFF.toInt(),0xFFB45BE0.toInt(),0xFFFF7A5C.toInt(),0xFFFFC9A8.toInt())
}
class CircleAction(
    context:Context,
    private val glyph:String,
    private val color:Int,
    private val iconColor:Int=Color.WHITE,
    private val borderColor:Int=0,
    private val gradient:IntArray?=null
):Button(context) {
    private val fillPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    private val strokePaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
    private val iconPaint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER;typeface=Typeface.DEFAULT_BOLD }

    init {
        background=null
        stateListAnimator=null
        elevation=0f
        setPadding(0,0,0,0)
        minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
        isAllCaps=false
    }

    override fun drawableStateChanged() { super.drawableStateChanged();invalidate() }
    @android.annotation.SuppressLint("ClickableViewAccessibility") // super.onTouchEvent detects the click and calls performClick
    override fun onTouchEvent(event:android.view.MotionEvent):Boolean {
        if(!LiquidGlass.feels(this)) when(event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> animate().scaleX(1.045f).scaleY(1.045f).setDuration(if(android.animation.ValueAnimator.areAnimatorsEnabled()) 90 else 0).start()
            android.view.MotionEvent.ACTION_UP,android.view.MotionEvent.ACTION_CANCEL -> animate().scaleX(1f).scaleY(1f).setInterpolator(ReferenceUi.SPRING_OUT).setDuration(if(ReferenceUi.duration()>0) 180 else 0).start()
        }
        // super.onTouchEvent handles the click and calls performClick, so TalkBack and touch share one path.
        return super.onTouchEvent(event)
    }
    override fun performClick():Boolean = super.performClick()


    override fun onDraw(canvas:Canvas) {
        val cx=width/2f;val cy=height/2f;val r=minOf(width,height)/2f
        if(r<=0f) return
        val d=resources.displayMetrics.density
        val corner=r
        if(gradient!=null) {
            fillPaint.shader=LinearGradient(cx-r,cy-r,cx+r,cy+r,gradient,null,Shader.TileMode.CLAMP)
            fillPaint.color=Color.WHITE
        } else {
            fillPaint.shader=null
            fillPaint.color=this@CircleAction.color
        }
        canvas.drawRoundRect(cx-r,cy-r,cx+r,cy+r,corner,corner,fillPaint)
        fillPaint.shader=null
        if(isPressed) {
            fillPaint.color=Color.argb(32,255,255,255)
            canvas.drawRoundRect(cx-r,cy-r,cx+r,cy+r,corner,corner,fillPaint)
        }
        if(borderColor!=0) {
            val bw=0.8f*d
            strokePaint.strokeWidth=bw;strokePaint.color=borderColor
            canvas.drawRoundRect(cx-r+bw/2,cy-r+bw/2,cx+r-bw/2,cy+r-bw/2,corner,corner,strokePaint)
        }
        when(glyph) {
            "•••" -> {
                iconPaint.style=Paint.Style.FILL;iconPaint.color=iconColor
                val dotR=r*0.105f;val step=r*0.305f
                canvas.drawCircle(cx-step,cy,dotR,iconPaint)
                canvas.drawCircle(cx,cy,dotR,iconPaint)
                canvas.drawCircle(cx+step,cy,dotR,iconPaint)
            }
            "+" -> {
                iconPaint.style=Paint.Style.STROKE;iconPaint.strokeCap=Paint.Cap.ROUND
                iconPaint.strokeWidth=r*0.125f;iconPaint.color=iconColor
                val arm=r*0.34f
                canvas.drawLine(cx-arm,cy,cx+arm,cy,iconPaint)
                canvas.drawLine(cx,cy-arm,cx,cy+arm,iconPaint)
            }
            "⌕" -> {
                iconPaint.style=Paint.Style.STROKE;iconPaint.strokeCap=Paint.Cap.ROUND
                iconPaint.strokeWidth=r*.115f;iconPaint.color=iconColor
                canvas.drawCircle(cx-r*.08f,cy-r*.08f,r*.33f,iconPaint)
                canvas.drawLine(cx+r*.17f,cy+r*.17f,cx+r*.42f,cy+r*.42f,iconPaint)
            }
            "✓","×","‹" -> { iconPaint.color=iconColor;Glyphs.line(canvas,glyph,cx,cy,r*1.05f,iconPaint) }
            else -> {
                textPaint.color=iconColor;textPaint.textSize=r*1.15f
                canvas.drawText(glyph,cx,cy-(textPaint.ascent()+textPaint.descent())/2f,textPaint)
            }
        }
    }
}

class SearchGlyphView(context:Context,private val tint:Int=Color.WHITE):android.view.View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;color=tint }
    override fun onDraw(canvas:Canvas) {
        val s=minOf(width,height).toFloat();if(s<=0f) return
        paint.color=tint;paint.strokeWidth=s*0.12f
        val r=s*0.29f;val cx=s*0.42f;val cy=s*0.42f
        canvas.drawCircle(cx,cy,r,paint)
        val offset=r*0.72f
        canvas.drawLine(cx+offset,cy+offset,s*0.85f,s*0.85f,paint)
    }
}

/** The one tick at the end of the chosen row (Q-221). */
class CheckView(context:Context,color:Int):android.view.View(context) {
    var color=color
        set(value) { field=value;invalidate() }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:Canvas) { paint.color=color;Glyphs.line(canvas,"✓",width/2f,height/2f,height*1.05f,paint) }
}

class ChevronView(context:Context,private val tint:Int=Color.rgb(108,108,114)):android.view.View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND;color=tint }
    private val path=Path()
    override fun onDraw(canvas:Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        paint.color=tint;paint.strokeWidth=resources.displayMetrics.density*1.75f
        val left=w*0.24f;val right=w*0.76f;val top=h*0.18f;val bottom=h*0.82f;val mid=h*0.5f
        path.reset();path.moveTo(left,top);path.lineTo(right,mid);path.lineTo(left,bottom)
        canvas.drawPath(path,paint)
    }
}

/** Stacked up/down chevrons (⌃⌄) used on ColorOS-style selector rows that open a floating choice menu. */
class UpDownChevronView(context:Context,private val tint:Int=ReferenceUi.LINE_MUTED):android.view.View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND;color=tint }
    private val path=Path()
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        paint.color=tint;paint.strokeWidth=resources.displayMetrics.density*1.55f
        val cx=w*0.5f;val dx=w*0.27f
        val topY=h*0.17f;val topMid=h*0.38f
        val botMid=h*0.62f;val botY=h*0.83f
        path.reset()
        path.moveTo(cx-dx,topMid);path.lineTo(cx,topY);path.lineTo(cx+dx,topMid)
        path.moveTo(cx-dx,botMid);path.lineTo(cx,botY);path.lineTo(cx+dx,botMid)
        canvas.drawPath(path,paint)
    }
}

/** Small vector glyphs approximating the reference's SF Symbols on coloured rounded-square badges. */
object Glyphs {
    private val path=Path()
    /** Stroke glyphs for circular toolbar buttons; [size] is the glyph box edge. */
    fun line(canvas:Canvas,glyph:String,cx:Float,cy:Float,size:Float,paint:Paint) {
        paint.style=Paint.Style.STROKE;paint.strokeCap=Paint.Cap.ROUND;paint.strokeJoin=Paint.Join.ROUND;paint.strokeWidth=size*.11f
        val a=size*.27f;path.reset()
        when(glyph) {
            "✓" -> { path.moveTo(cx-a,cy+a*.05f);path.lineTo(cx-a*.25f,cy+a*.8f);path.lineTo(cx+a*1.05f,cy-a*.85f) }
            "×" -> { path.moveTo(cx-a,cy-a);path.lineTo(cx+a,cy+a);path.moveTo(cx+a,cy-a);path.lineTo(cx-a,cy+a) }
            "‹" -> { path.moveTo(cx+a*.45f,cy-a);path.lineTo(cx-a*.45f,cy);path.lineTo(cx+a*.45f,cy+a) }
        }
        canvas.drawPath(path,paint);paint.style=Paint.Style.FILL
    }
    fun badge(canvas:Canvas,glyph:String,x:Float,y:Float,s:Float,paint:Paint,text:TextPaint) {
        if(ReferenceUi.theme==AppTheme.DAWN) {
            dawnBadge(canvas,glyph,x,y,s,paint,text)
            return
        }
        val tile=ReferenceUi.badgeTile(glyph);val ink=ReferenceUi.badgeInk(glyph)
        paint.style=Paint.Style.FILL;paint.color=tile;canvas.drawRoundRect(x,y,x+s,y+s,s*.24f,s*.24f,paint)
        val cx=x+s/2;val cy=y+s/2;val u=s/29f
        paint.color=ink;paint.strokeCap=Paint.Cap.ROUND;paint.strokeJoin=Paint.Join.ROUND
        fun stroke(width:Float=2f) { paint.style=Paint.Style.STROKE;paint.strokeWidth=width*u }
        path.reset()
        when(glyph) {
            "▦" -> { paint.style=Paint.Style.FILL;canvas.drawRoundRect(cx-9*u,cy-8*u,cx+9*u,cy+8*u,3*u,3*u,paint)
                paint.color=tile;canvas.drawRect(cx-7.5f*u,cy-3*u,cx+7.5f*u,cy+6.5f*u,paint);paint.color=ink
                for(r in 0..1) for(c in 0..3) canvas.drawCircle(cx-5.4f*u+c*3.6f*u,cy+.2f*u+r*3.4f*u,1.05f*u,paint) }
            "◷","◴" -> { paint.style=Paint.Style.FILL;canvas.drawCircle(cx,cy,9.5f*u,paint);paint.color=tile;stroke(2.2f)
                path.moveTo(cx,cy-5.5f*u);path.lineTo(cx,cy);path.lineTo(cx-4f*u,cy);canvas.drawPath(path,paint) }
            "↻" -> { stroke(2.2f);path.moveTo(cx-7*u,cy-1*u);path.lineTo(cx-7*u,cy-4*u);path.lineTo(cx+7*u,cy-4*u);path.moveTo(cx+4*u,cy-7*u);path.lineTo(cx+7*u,cy-4*u);path.lineTo(cx+4*u,cy-1*u)
                path.moveTo(cx+7*u,cy+1*u);path.lineTo(cx+7*u,cy+4*u);path.lineTo(cx-7*u,cy+4*u);path.moveTo(cx-4*u,cy+7*u);path.lineTo(cx-7*u,cy+4*u);path.lineTo(cx-4*u,cy+1*u);canvas.drawPath(path,paint) }
            "☏" -> { stroke(2f);canvas.drawRoundRect(cx-8.5f*u,cy-7*u,cx+8.5f*u,cy+5*u,4*u,4*u,paint);path.moveTo(cx-4*u,cy+5*u);path.lineTo(cx-5*u,cy+9*u);path.lineTo(cx,cy+5*u);canvas.drawPath(path,paint)
                paint.style=Paint.Style.FILL;canvas.drawCircle(cx-3*u,cy-1*u,1.6f*u,paint);canvas.drawCircle(cx+3*u,cy-1*u,1.6f*u,paint) }
            "♧","♤" -> { paint.style=Paint.Style.FILL;path.moveTo(cx-7*u,cy+4.5f*u);path.cubicTo(cx-5*u,cy+2*u,cx-6*u,cy-8*u,cx,cy-8*u);path.cubicTo(cx+6*u,cy-8*u,cx+5*u,cy+2*u,cx+7*u,cy+4.5f*u);path.close();canvas.drawPath(path,paint)
                canvas.drawCircle(cx,cy+7*u,2.2f*u,paint) }
            "★" -> { paint.style=Paint.Style.FILL;for(i in 0 until 10) { val rr=if(i%2==0) 9.5f*u else 4f*u;val ang=Math.PI/5*i-Math.PI/2
                val px=cx+(rr*kotlin.math.cos(ang)).toFloat();val py=cy+1*u+(rr*kotlin.math.sin(ang)).toFloat();if(i==0) path.moveTo(px,py) else path.lineTo(px,py) };path.close();canvas.drawPath(path,paint) }
            "〰" -> { stroke(2.4f);path.moveTo(cx-8*u,cy+4*u);path.cubicTo(cx-6*u,cy-9*u,cx-2*u,cy-6*u,cx-3*u,cy+2*u);path.cubicTo(cx-3*u,cy+8*u,cx+3*u,cy-8*u,cx+3*u,cy-1*u);path.cubicTo(cx+3*u,cy+7*u,cx+7*u,cy+5*u,cx+8*u,cy+3*u);canvas.drawPath(path,paint) }
            "✣" -> { paint.style=Paint.Style.FILL;for(i in 0..3) { val ang=Math.PI/2*i;canvas.drawCircle(cx+(5*u*kotlin.math.cos(ang)).toFloat(),cy+(5*u*kotlin.math.sin(ang)).toFloat(),3.2f*u,paint) };canvas.drawCircle(cx,cy,2.2f*u,paint) }
            "▧" -> { stroke(2f);canvas.drawRoundRect(cx-9*u,cy-7*u,cx+9*u,cy+7*u,2.5f*u,2.5f*u,paint);paint.style=Paint.Style.FILL;path.moveTo(cx-7*u,cy+5*u);path.lineTo(cx-2*u,cy-1*u);path.lineTo(cx+2*u,cy+3*u);path.lineTo(cx+4*u,cy+1*u);path.lineTo(cx+7*u,cy+5*u);path.close();canvas.drawPath(path,paint);canvas.drawCircle(cx+4*u,cy-3*u,1.7f*u,paint) }
            "⇧","↑" -> { stroke(2.1f);path.moveTo(cx-4*u,cy-3*u);path.lineTo(cx-7*u,cy-3*u);path.lineTo(cx-7*u,cy+8*u);path.lineTo(cx+7*u,cy+8*u);path.lineTo(cx+7*u,cy-3*u);path.lineTo(cx+4*u,cy-3*u)
                path.moveTo(cx,cy+3*u);path.lineTo(cx,cy-9*u);path.moveTo(cx-3.5f*u,cy-5.5f*u);path.lineTo(cx,cy-9*u);path.lineTo(cx+3.5f*u,cy-5.5f*u);canvas.drawPath(path,paint) }
            "⇩","↓" -> { stroke(2.1f);path.moveTo(cx-8*u,cy+3*u);path.lineTo(cx-8*u,cy+8*u);path.lineTo(cx+8*u,cy+8*u);path.lineTo(cx+8*u,cy+3*u)
                path.moveTo(cx,cy-9*u);path.lineTo(cx,cy+4*u);path.moveTo(cx-4*u,cy);path.lineTo(cx,cy+4*u);path.lineTo(cx+4*u,cy);canvas.drawPath(path,paint) }
            "⇅" -> { stroke(2.1f) // sort: up arrow left, down arrow right
                path.moveTo(cx-4.5f*u,cy+8*u);path.lineTo(cx-4.5f*u,cy-8*u);path.moveTo(cx-8.5f*u,cy-4*u);path.lineTo(cx-4.5f*u,cy-8*u);path.lineTo(cx-.5f*u,cy-4*u)
                path.moveTo(cx+4.5f*u,cy-8*u);path.lineTo(cx+4.5f*u,cy+8*u);path.moveTo(cx+.5f*u,cy+4*u);path.lineTo(cx+4.5f*u,cy+8*u);path.lineTo(cx+8.5f*u,cy+4*u);canvas.drawPath(path,paint) }
            "☷" -> { stroke(2f);for(i in -1..1) { canvas.drawLine(cx-8*u,cy+i*5.5f*u,cx+8*u,cy+i*5.5f*u,paint) };paint.style=Paint.Style.FILL
                canvas.drawCircle(cx-3*u,cy-5.5f*u,2.4f*u,paint);canvas.drawCircle(cx+4*u,cy,2.4f*u,paint);canvas.drawCircle(cx-1*u,cy+5.5f*u,2.4f*u,paint) }
            "×" -> { stroke(2.6f);line(canvas,"×",cx,cy,22*u,paint) }
            "+" -> { stroke(2.6f);canvas.drawLine(cx-7*u,cy,cx+7*u,cy,paint);canvas.drawLine(cx,cy-7*u,cx,cy+7*u,paint) }
            "◐" -> { stroke(2f);canvas.drawCircle(cx,cy,8.5f*u,paint);paint.style=Paint.Style.FILL
                path.addArc(RectF(cx-8.5f*u,cy-8.5f*u,cx+8.5f*u,cy+8.5f*u),-90f,180f);path.close();canvas.drawPath(path,paint) }
            "◎" -> { stroke(2f);canvas.drawCircle(cx,cy,8.5f*u,paint);canvas.drawOval(cx-3.8f*u,cy-8.5f*u,cx+3.8f*u,cy+8.5f*u,paint);canvas.drawLine(cx-8.5f*u,cy,cx+8.5f*u,cy,paint) }
            "▤" -> { stroke(2f);canvas.drawRoundRect(cx-9*u,cy-8*u,cx+9*u,cy-3.5f*u,1.5f*u,1.5f*u,paint);canvas.drawRoundRect(cx-7.5f*u,cy-3.5f*u,cx+7.5f*u,cy+8*u,1.5f*u,1.5f*u,paint);canvas.drawLine(cx-2.5f*u,cy+1*u,cx+2.5f*u,cy+1*u,paint) }
            "▣" -> { stroke(2.2f);canvas.drawArc(cx-7*u,cy-7*u,cx+7*u,cy+7*u,-5f,280f,false,paint);paint.style=Paint.Style.FILL;canvas.drawCircle(cx+4.95f*u,cy-4.95f*u,1.9f*u,paint) }
            "↗" -> { stroke(2.2f);path.moveTo(cx-6*u,cy+6*u);path.lineTo(cx+6*u,cy-6*u);path.moveTo(cx-1*u,cy-6*u);path.lineTo(cx+6*u,cy-6*u);path.lineTo(cx+6*u,cy+1*u);canvas.drawPath(path,paint) }
            "⚙" -> { stroke(2.2f);canvas.drawCircle(cx,cy,6*u,paint);canvas.drawCircle(cx,cy,2.2f*u,paint);paint.strokeWidth=2.8f*u;paint.strokeCap=Paint.Cap.BUTT
                for(i in 0 until 8) { val a=Math.PI/4*i;val c=kotlin.math.cos(a).toFloat();val sn=kotlin.math.sin(a).toFloat();canvas.drawLine(cx+6*u*c,cy+6*u*sn,cx+9*u*c,cy+9*u*sn,paint) };paint.strokeCap=Paint.Cap.ROUND }
            else -> { text.color=ink;text.typeface=Typeface.DEFAULT_BOLD;text.textSize=16f*u;text.textAlign=Paint.Align.CENTER;canvas.drawText(glyph,cx,cy-(text.ascent()+text.descent())/2,text) }
        }
        paint.style=Paint.Style.FILL
    }
    /** Thin cream (#FFF4EA) line-art row icons with no coloured tile background for AppTheme.DAWN. */
    private fun dawnBadge(canvas:Canvas,glyph:String,x:Float,y:Float,s:Float,paint:Paint,text:TextPaint) {
        val cx=x+s/2;val cy=y+s/2;val u=s/29f
        val cream=Color.argb(232,Color.red(DawnArt.STAR_CREAM),Color.green(DawnArt.STAR_CREAM),Color.blue(DawnArt.STAR_CREAM))
        paint.color=cream;paint.strokeCap=Paint.Cap.ROUND;paint.strokeJoin=Paint.Join.ROUND
        fun stroke(width:Float=1.55f) { paint.style=Paint.Style.STROKE;paint.strokeWidth=width*u }
        stroke()
        path.reset()
        when(glyph) {
            "▦" -> {
                canvas.drawRoundRect(cx-8.5f*u,cy-7.5f*u,cx+8.5f*u,cy+7.5f*u,2.5f*u,2.5f*u,paint)
                canvas.drawLine(cx-8.5f*u,cy-2.5f*u,cx+8.5f*u,cy-2.5f*u,paint)
                canvas.drawLine(cx-4f*u,cy-9.5f*u,cx-4f*u,cy-6f*u,paint)
                canvas.drawLine(cx+4f*u,cy-9.5f*u,cx+4f*u,cy-6f*u,paint)
                paint.style=Paint.Style.FILL
                for(r in 0..1) for(c in 0..2) canvas.drawCircle(cx-4.2f*u+c*4.2f*u,cy+1.2f*u+r*3.6f*u,0.95f*u,paint)
            }
            "◷","◴" -> {
                canvas.drawCircle(cx,cy,8.5f*u,paint)
                path.moveTo(cx,cy-4.8f*u);path.lineTo(cx,cy);path.lineTo(cx+3.8f*u,cy+2f*u);canvas.drawPath(path,paint)
            }
            "↻" -> {
                path.moveTo(cx-7*u,cy-1*u);path.lineTo(cx-7*u,cy-4*u);path.lineTo(cx+7*u,cy-4*u);path.moveTo(cx+4*u,cy-7*u);path.lineTo(cx+7*u,cy-4*u);path.lineTo(cx+4*u,cy-1*u)
                path.moveTo(cx+7*u,cy+1*u);path.lineTo(cx+7*u,cy+4*u);path.lineTo(cx-7*u,cy+4*u);path.moveTo(cx-4*u,cy+7*u);path.lineTo(cx-7*u,cy+4*u);path.lineTo(cx-4*u,cy+1*u);canvas.drawPath(path,paint)
            }
            "☏" -> {
                canvas.drawRoundRect(cx-8.5f*u,cy-7*u,cx+8.5f*u,cy+4.5f*u,3.5f*u,3.5f*u,paint)
                path.moveTo(cx-4*u,cy+4.5f*u);path.lineTo(cx-5*u,cy+8.5f*u);path.lineTo(cx,cy+4.5f*u);canvas.drawPath(path,paint)
                paint.style=Paint.Style.FILL;canvas.drawCircle(cx-3*u,cy-1.2f*u,1.1f*u,paint);canvas.drawCircle(cx+3*u,cy-1.2f*u,1.1f*u,paint)
            }
            "♧","♤" -> {
                path.moveTo(cx-7.5f*u,cy+4.5f*u);path.cubicTo(cx-5.5f*u,cy+2*u,cx-6*u,cy-7.5f*u,cx,cy-7.5f*u)
                path.cubicTo(cx+6*u,cy-7.5f*u,cx+5.5f*u,cy+2*u,cx+7.5f*u,cy+4.5f*u);path.close();canvas.drawPath(path,paint)
                canvas.drawArc(RectF(cx-2.4f*u,cy+4.5f*u,cx+2.4f*u,cy+8.5f*u),0f,180f,false,paint)
            }
            "★" -> {
                canvas.drawCircle(cx,cy,8.2f*u,paint)
                canvas.drawCircle(cx,cy,3.4f*u,paint)
            }
            "✦" -> {
                paint.style=Paint.Style.STROKE;paint.strokeWidth=1.5f*u
                DawnArt.drawFourPointStar(canvas,cx,cy,8.5f*u,paint)
            }
            "〰" -> {
                path.moveTo(cx-8*u,cy+3.5f*u);path.cubicTo(cx-5.5f*u,cy-8*u,cx-2*u,cy-5.5f*u,cx-2.5f*u,cy+2*u)
                path.cubicTo(cx-2.5f*u,cy+7.5f*u,cx+2.5f*u,cy-7.5f*u,cx+2.5f*u,cy-1*u);path.cubicTo(cx+2.5f*u,cy+6.5f*u,cx+6.5f*u,cy+4.5f*u,cx+8*u,cy+2.5f*u);canvas.drawPath(path,paint)
            }
            "✣" -> {
                for(i in 0..3) { val ang=Math.PI/2*i;canvas.drawCircle(cx+(4.8f*u*kotlin.math.cos(ang)).toFloat(),cy+(4.8f*u*kotlin.math.sin(ang)).toFloat(),2.9f*u,paint) }
                canvas.drawCircle(cx,cy,1.6f*u,paint)
            }
            "▧" -> {
                canvas.drawRoundRect(cx-8.5f*u,cy-7*u,cx+8.5f*u,cy+7*u,2.5f*u,2.5f*u,paint)
                path.moveTo(cx-6.5f*u,cy+4.8f*u);path.lineTo(cx-2*u,cy-0.5f*u);path.lineTo(cx+1.8f*u,cy+3.2f*u);path.lineTo(cx+4.2f*u,cy+1f*u);path.lineTo(cx+6.8f*u,cy+4.8f*u);canvas.drawPath(path,paint)
                canvas.drawCircle(cx+3.8f*u,cy-3f*u,1.4f*u,paint)
            }
            "⇧","↑" -> {
                path.moveTo(cx-4*u,cy-2.5f*u);path.lineTo(cx-7*u,cy-2.5f*u);path.lineTo(cx-7*u,cy+7.5f*u);path.lineTo(cx+7*u,cy+7.5f*u);path.lineTo(cx+7*u,cy-2.5f*u);path.lineTo(cx+4*u,cy-2.5f*u)
                path.moveTo(cx,cy+3*u);path.lineTo(cx,cy-8.5f*u);path.moveTo(cx-3.5f*u,cy-5f*u);path.lineTo(cx,cy-8.5f*u);path.lineTo(cx+3.5f*u,cy-5f*u);canvas.drawPath(path,paint)
            }
            "⇩","↓" -> {
                path.moveTo(cx-7.5f*u,cy+2.5f*u);path.lineTo(cx-7.5f*u,cy+7.5f*u);path.lineTo(cx+7.5f*u,cy+7.5f*u);path.lineTo(cx+7.5f*u,cy+2.5f*u)
                path.moveTo(cx,cy-8.5f*u);path.lineTo(cx,cy+3.5f*u);path.moveTo(cx-3.8f*u,cy-0.2f*u);path.lineTo(cx,cy+3.5f*u);path.lineTo(cx+3.8f*u,cy-0.2f*u);canvas.drawPath(path,paint)
            }
            "⇅" -> {
                path.moveTo(cx-4.2f*u,cy+7.5f*u);path.lineTo(cx-4.2f*u,cy-7.5f*u);path.moveTo(cx-7.8f*u,cy-4*u);path.lineTo(cx-4.2f*u,cy-7.5f*u);path.lineTo(cx-0.6f*u,cy-4*u)
                path.moveTo(cx+4.2f*u,cy-7.5f*u);path.lineTo(cx+4.2f*u,cy+7.5f*u);path.moveTo(cx+0.6f*u,cy+4*u);path.lineTo(cx+4.2f*u,cy+7.5f*u);path.lineTo(cx+7.8f*u,cy+4*u);canvas.drawPath(path,paint)
            }
            "☷" -> {
                for(i in -1..1) canvas.drawLine(cx-7.5f*u,cy+i*5.2f*u,cx+7.5f*u,cy+i*5.2f*u,paint)
                paint.style=Paint.Style.FILL
                canvas.drawCircle(cx-3*u,cy-5.2f*u,2f*u,paint);canvas.drawCircle(cx+3.8f*u,cy,2f*u,paint);canvas.drawCircle(cx-1*u,cy+5.2f*u,2f*u,paint)
            }
            "×" -> { line(canvas,"×",cx,cy,20*u,paint) }
            "+" -> { canvas.drawLine(cx-6.8f*u,cy,cx+6.8f*u,cy,paint);canvas.drawLine(cx,cy-6.8f*u,cx,cy+6.8f*u,paint) }
            "◐" -> {
                canvas.drawCircle(cx,cy,8f*u,paint)
                canvas.drawLine(cx,cy-8f*u,cx,cy+8f*u,paint)
            }
            "◎" -> {
                canvas.drawCircle(cx,cy,8f*u,paint);canvas.drawOval(cx-3.6f*u,cy-8f*u,cx+3.6f*u,cy+8f*u,paint);canvas.drawLine(cx-8f*u,cy,cx+8f*u,cy,paint)
            }
            "▤" -> {
                canvas.drawRoundRect(cx-8.5f*u,cy-7.5f*u,cx+8.5f*u,cy-3.2f*u,1.5f*u,1.5f*u,paint)
                canvas.drawRoundRect(cx-7.2f*u,cy-3.2f*u,cx+7.2f*u,cy+7.5f*u,1.5f*u,1.5f*u,paint)
                canvas.drawLine(cx-2.4f*u,cy+1.2f*u,cx+2.4f*u,cy+1.2f*u,paint)
            }
            "▣" -> {
                canvas.drawArc(cx-7*u,cy-7*u,cx+7*u,cy+7*u,-5f,280f,false,paint)
                paint.style=Paint.Style.FILL;canvas.drawCircle(cx+4.95f*u,cy-4.95f*u,1.7f*u,paint)
            }
            "↗" -> {
                path.moveTo(cx-5.8f*u,cy+5.8f*u);path.lineTo(cx+5.8f*u,cy-5.8f*u);path.moveTo(cx-1*u,cy-5.8f*u);path.lineTo(cx+5.8f*u,cy-5.8f*u);path.lineTo(cx+5.8f*u,cy+1*u);canvas.drawPath(path,paint)
            }
            "⚙" -> {
                canvas.drawCircle(cx,cy,4.2f*u,paint)
                for(i in 0 until 8) { val a=Math.PI/4*i;val c=kotlin.math.cos(a).toFloat();val sn=kotlin.math.sin(a).toFloat();canvas.drawLine(cx+6.2f*u*c,cy+6.2f*u*sn,cx+8.6f*u*c,cy+8.6f*u*sn,paint) }
            }
            else -> { text.color=cream;text.typeface=DawnArt.lightTypeface;text.textSize=16f*u;text.textAlign=Paint.Align.CENTER;canvas.drawText(glyph,cx,cy-(text.ascent()+text.descent())/2,text) }
        }
        paint.style=Paint.Style.FILL
    }
}

/** Leading badge used by custom rows (colour, icon, pattern). */
class BadgeView(context:Context,private val glyph:String):android.view.View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG);private val text=TextPaint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas:Canvas) {
        val d=resources.displayMetrics.density;canvas.save();canvas.scale(d,d)
        val s=minOf(width,height)/d;Glyphs.badge(canvas,glyph,(width/d-s)/2,(height/d-s)/2,s,paint,text);canvas.restore()
    }
}

/** Badge as a compound drawable, so platform [android.widget.Switch] rows can carry the same leading icon. */
class BadgeDrawable(context:Context,private val glyph:String):android.graphics.drawable.Drawable() {
    private val density=context.resources.displayMetrics.density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG);private val text=TextPaint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas:Canvas) {
        val b=bounds;canvas.save();canvas.translate(b.left.toFloat(),b.top.toFloat());canvas.scale(density,density)
        Glyphs.badge(canvas,glyph,0f,0f,minOf(b.width(),b.height())/density,paint,text);canvas.restore()
    }
    override fun setAlpha(alpha:Int) { paint.alpha=alpha }
    override fun setColorFilter(filter:ColorFilter?) { paint.colorFilter=filter }
    @Deprecated("Deprecated in Java") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
