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
class ReferenceRow(context:Context):LinearLayout(context) {
    // Subtitle, pill, tick and chevron are made when first shown: a list has dozens of rows and each needs one or two of them.
    private val labels=LinearLayout(context).apply { orientation=VERTICAL }
    private val parts=RowParts(this,labels)
    private val badgeHost=FrameLayout(context).apply { visibility=GONE }
    internal val titleView:TextView=ReferenceUi.text(context,"",ReferenceUi.TEXT_ROW,ReferenceUi.TEXT).apply {
        tag=ReferenceUi.TAG_ROW_TITLE;maxLines=if(resources.configuration.fontScale>=1.2f) 4 else 2;ellipsize=TextUtils.TruncateAt.END
        setLineSpacing(ReferenceUi.dp(context,2f).toFloat(),1f)
    }
    private var hasSubtitle=false
    internal val subtitleView:TextView by lazy(LazyThreadSafetyMode.NONE) { ReferenceUi.text(context,"",ReferenceUi.TEXT_SUBTITLE,ReferenceUi.MUTED).apply {
        tag=ReferenceUi.TAG_ROW_SUBTITLE;maxLines=if(resources.configuration.fontScale>=1.2f) 4 else 2;ellipsize=TextUtils.TruncateAt.END
        setLineSpacing(ReferenceUi.dp(context,2f).toFloat(),1f);visibility=GONE
        hasSubtitle=true;labels.addView(this,LayoutParams(-1,-2).apply { topMargin=ReferenceUi.dp(context,3f) })
    } }
    private val pillView:TextView by lazy(LazyThreadSafetyMode.NONE) { ReferenceUi.text(context,"",ReferenceUi.TEXT_ROW,ReferenceUi.TEXT).apply {
        maxLines=1;ellipsize=TextUtils.TruncateAt.END
        background=ReferenceUi.shape(context,if(ReferenceUi.theme==AppTheme.LIGHT) Color.argb(18,0,0,0) else Color.argb(36,255,255,255),17f) // translucent: stays visible on GROUP and ELEVATED cards in every theme
        setPadding(ReferenceUi.dp(context,12f),ReferenceUi.dp(context,6f),ReferenceUi.dp(context,12f),ReferenceUi.dp(context,6f))
        visibility=GONE
        if(resources.configuration.fontScale>=1.2f) maxWidth=resources.displayMetrics.widthPixels*46/100 // a whole date, still leaving the name its room
        parts.put(1,this,LayoutParams(-2,-2).apply { marginStart=ReferenceUi.dp(context,12f) })
    } }
    internal val checkView by lazy(LazyThreadSafetyMode.NONE) { CheckView(context,checkColor).apply {
        visibility=GONE;parts.put(2,this,LayoutParams(ReferenceUi.dp(context,20f),ReferenceUi.dp(context,20f)).apply { marginStart=ReferenceUi.dp(context,12f) })
    } }
    private val chevronView by lazy(LazyThreadSafetyMode.NONE) { ChevronView(context,ReferenceUi.LINE_CHEVRON).apply {
        visibility=GONE;parts.put(3,this,LayoutParams(ReferenceUi.dp(context,9f),ReferenceUi.dp(context,14f)).apply { marginStart=ReferenceUi.dp(context,12f) })
    } }
    private var ready=false

    /** As a [LineRow] in a form, so both kinds of rows look like one (Q-217). */
    internal fun formSizes() {
        minimumHeight=ReferenceUi.dp(context,52f);titleView.textSize=ReferenceUi.TEXT_ROW;titleView.typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL)
    }
    var labelColor:Int=ReferenceUi.TEXT
        set(value) {
            field=value
            if(ReferenceUi.theme==AppTheme.DAWN && value==ReferenceUi.ACCENT && ReferenceUi.ACCENT_GRADIENT!=null) {
                ReferenceUi.applyAccentGradient(titleView,value)
            } else {
                titleView.paint.shader=null
                titleView.setTextColor(value)
            }
        }
    var checkColor:Int=ReferenceUi.ACCENT
        set(value) { field=value;if(parts.has(2)) checkView.color=value }
    var checked:Boolean=false
        set(value) { field=value;isSelected=value;syncContent() }
    var leadingIcon:String=""
        set(value) {
            field=value
            badgeHost.removeAllViews()
            badgeHost.clipToOutline=false
            badgeHost.outlineProvider=android.view.ViewOutlineProvider.BACKGROUND
            if(value.isNotBlank()) {
                val line=when(value) { "+" -> R.drawable.ic_line_plus;"×" -> R.drawable.ic_line_trash;"▤" -> R.drawable.ic_line_archive;"▧" -> R.drawable.ic_line_image
                    "◐" -> R.drawable.ic_line_sun;"⇩" -> R.drawable.ic_line_down;"⚙" -> R.drawable.ic_line_sliders;else -> 0 }
                val size=ReferenceUi.dp(context,if(line!=0) 20f else 29f)
                badgeHost.layoutParams=(badgeHost.layoutParams as LayoutParams).apply { width=size;height=size;marginEnd=ReferenceUi.dp(context,if(line!=0) 8f else 13f) }
                badgeHost.addView(if(line==0) BadgeView(context,value) else android.widget.ImageView(context).apply {
                    setImageResource(line);setColorFilter(labelColor);scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
                },FrameLayout.LayoutParams(size,size))
                badgeHost.visibility=VISIBLE
            } else badgeHost.visibility=GONE
        }
    var leadingPreview:android.graphics.drawable.Drawable?=null
        set(value) {
            field=value
            badgeHost.removeAllViews()
            if(value!=null) {
                val size=ReferenceUi.dp(context,40f)
                val radius=ReferenceUi.dp(context,10f).toFloat()
                badgeHost.layoutParams=(badgeHost.layoutParams as LayoutParams).apply { width=size;height=size }
                badgeHost.outlineProvider=object:android.view.ViewOutlineProvider() {
                    override fun getOutline(view:android.view.View,outline:Outline) { outline.setRoundRect(0,0,view.width,view.height,radius) }
                }
                badgeHost.clipToOutline=true
                badgeHost.addView(object:android.widget.ImageView(context) {
                    private val clip=Path()
                    override fun onDraw(canvas:Canvas) {
                        clip.reset();clip.addRoundRect(0f,0f,width.toFloat(),height.toFloat(),radius,radius,Path.Direction.CW)
                        canvas.save();canvas.clipPath(clip);super.onDraw(canvas);canvas.restore()
                    }
                }.apply {
                    scaleType=android.widget.ImageView.ScaleType.FIT_XY
                    setImageDrawable(value)
                },FrameLayout.LayoutParams(size,size))
                badgeHost.visibility=VISIBLE
            } else {
                badgeHost.clipToOutline=false
                badgeHost.outlineProvider=android.view.ViewOutlineProvider.BACKGROUND
                badgeHost.visibility=GONE
            }
        }
    var leadingPreviewView:android.view.View?=null
        set(value) {
            field=value
            badgeHost.removeAllViews()
            if(value!=null) {
                val wide=value is LiquidGlass.SampleView
                val w=ReferenceUi.dp(context,if(wide) 46f else 32f);val h=ReferenceUi.dp(context,if(wide) 32f else 44f)
                val radius=ReferenceUi.dp(context,8f).toFloat()
                badgeHost.layoutParams=(badgeHost.layoutParams as LayoutParams).apply { width=w;height=h }
                badgeHost.outlineProvider=object:android.view.ViewOutlineProvider() {
                    override fun getOutline(view:android.view.View,outline:Outline) { outline.setRoundRect(0,0,view.width,view.height,radius) }
                }
                badgeHost.clipToOutline=true
                badgeHost.addView(value,FrameLayout.LayoutParams(w,h))
                badgeHost.visibility=VISIBLE
            } else {
                badgeHost.clipToOutline=false
                badgeHost.outlineProvider=android.view.ViewOutlineProvider.BACKGROUND
                badgeHost.visibility=GONE
            }
        }
    var showChevron:Boolean=true
        set(value) { field=value;updateAccessories() }
    /** Draws the value inside a rounded capsule, as the reference does for date and time values. */
    var valuePill:Boolean=false
        set(value) { field=value;syncContent() }

    private var rawText:CharSequence=""
    var text:CharSequence
        get()=rawText
        set(value) { rawText=value;syncContent() }

    init {
        orientation=HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
        val padH=ReferenceUi.dp(context,ReferenceUi.CARD_PAD_H)
        val padV=ReferenceUi.dp(context,13f)
        setPadding(padH,padV,padH,padV)
        minimumHeight=ReferenceUi.dp(context,ReferenceUi.ROW_MIN_HEIGHT)
        val badgeSize=ReferenceUi.dp(context,29f)
        addView(badgeHost,LayoutParams(badgeSize,badgeSize).apply { marginEnd=ReferenceUi.dp(context,13f) })
        labels.addView(titleView,LayoutParams(-1,-2))
        addView(labels,LayoutParams(0,-2,1f))
        ready=true
    }

    override fun setClickable(clickable:Boolean) {
        super.setClickable(clickable)
        if(!ready) return
        background=if(clickable) ReferenceUi.rowBackground() else null
        updateAccessories()
    }

    private fun syncContent() {
        val lines=rawText.toString().split("\n",limit=2)
        val label=lines[0]
        val value=lines.getOrElse(1) { "" }
        titleView.text=label
        val isCheck=value=="✓"
        val showSubtitle=value.isNotBlank() && !isCheck && !valuePill
        if(showSubtitle || hasSubtitle) { subtitleView.text=if(showSubtitle) value else "";subtitleView.visibility=if(showSubtitle) VISIBLE else GONE }
        val showPill=valuePill && value.isNotBlank()
        if(showPill || parts.has(1)) { pillView.text=if(showPill) value else "";pillView.visibility=if(showPill) VISIBLE else GONE }
        parts.show(2,checked || isCheck) { checkView };isSelected=checked || isCheck
        contentDescription=if(value.isBlank() || isCheck) label else "$label, $value"
        updateAccessories()
    }

    private fun updateAccessories() {
        if(!ready) return
        val isCheck=checked || rawText.toString().split("\n",limit=2).getOrElse(1) { "" }=="✓"
        parts.show(3,showChevron && isClickable && !valuePill && !isCheck) { chevronView }
    }
}
/** Flat settings/editor row with a bare 24 dp line icon on the left and optional subtitle, value, and chevron or ⌃⌄ selector on the right. */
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
    // As in [ReferenceRow]: subtitle, value and the two arrows exist only once something shows them.
    private val labels=LinearLayout(context).apply { orientation=VERTICAL }
    private val parts=RowParts(this,labels)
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
        hasSubtitle=true;labels.addView(this,LayoutParams(-1,-2).apply { topMargin=ReferenceUi.dp(context,2f) })
    } }
    internal val valueView:TextView by lazy(LazyThreadSafetyMode.NONE) { ReferenceUi.text(context,"",ReferenceUi.TEXT_BODY,ReferenceUi.LINE_MUTED).apply {
        tag=ReferenceUi.TAG_ROW_VALUE;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        visibility=GONE
        if(resources.configuration.fontScale>=1.2f) {
            // A whole date fits, and the longest word of the name is not broken for it.
            val screen=resources.displayMetrics.widthPixels;val word=titleView.text.split(' ').maxOf { titleView.paint.measureText(it) }.toInt()
            maxWidth=(screen-ReferenceUi.dp(context,150f)-word).coerceIn(screen*3/10,screen*46/100);maxLines=2;gravity=Gravity.END
        }
        parts.put(1,this,LayoutParams(-2,-2).apply { marginStart=ReferenceUi.dp(context,10f) })
    } }
    private val checkView by lazy(LazyThreadSafetyMode.NONE) { CheckView(context,ReferenceUi.ACCENT).apply {
        parts.put(4,this,LayoutParams(ReferenceUi.dp(context,20f),ReferenceUi.dp(context,20f)).apply { marginStart=ReferenceUi.dp(context,10f) })
    } }
    internal val chevronView by lazy(LazyThreadSafetyMode.NONE) { ChevronView(context,ReferenceUi.LINE_CHEVRON).apply {
        visibility=GONE;parts.put(2,this,LayoutParams(ReferenceUi.dp(context,8f),ReferenceUi.dp(context,13f)).apply { marginStart=ReferenceUi.dp(context,8f) })
    } }
    internal val selectorView by lazy(LazyThreadSafetyMode.NONE) { UpDownChevronView(context,ReferenceUi.LINE_MUTED).apply {
        tag="row_selector_chevron";visibility=GONE
        parts.put(3,this,LayoutParams(ReferenceUi.dp(context,if(form) 10f else 13f),ReferenceUi.dp(context,if(form) 13f else 17f)).apply { marginStart=ReferenceUi.dp(context,6f) })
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
                lp.topMargin=if(v.isBlank()) 0 else ReferenceUi.dp(context,1f)
                iconView.layoutParams=lp
            }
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
        val padV=ReferenceUi.dp(context,if(subtitle.isBlank()) 12f else 11f)
        setPadding(padH,padV,padH,padV)
        minimumHeight=ReferenceUi.dp(context,if(subtitle.isBlank()) 54f else 60f)
        if(icon!=0) {
            iconView.setImageDrawable(ReferenceUi.tintedLineDrawable(context,icon,ReferenceUi.LINE_ICON))
            iconView.visibility=VISIBLE
        }
        val iconSize=ReferenceUi.dp(context,24f)
        addView(iconView,LayoutParams(iconSize,iconSize).apply {
            marginEnd=ReferenceUi.dp(context,14f)
            gravity=if(subtitle.isBlank()) Gravity.CENTER_VERTICAL else Gravity.TOP
            if(subtitle.isNotBlank()) topMargin=ReferenceUi.dp(context,1f)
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
        val tick=value=="✓";val v=if(tick) "" else value
        parts.show(4,tick) { checkView };isSelected=tick
        val shown=v.isNotBlank() || parts.has(1)
        if(shown) { valueView.text=v;valueView.visibility=if(v.isBlank()) GONE else VISIBLE }
        if(!shown) {} else if(valuePill) {
            valueView.setTextColor(if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.TEXT else Color.rgb(242,242,242))
            valueView.background=ReferenceUi.shape(context,if(ReferenceUi.theme==AppTheme.LIGHT) ReferenceUi.CONTROL else Color.rgb(28,28,30),10f)
            valueView.setPadding(ReferenceUi.dp(context,10f),ReferenceUi.dp(context,6f),ReferenceUi.dp(context,10f),ReferenceUi.dp(context,6f))
        } else {
            valueView.setTextColor(ReferenceUi.LINE_MUTED)
            valueView.background=null
            valueView.setPadding(0,0,0,0)
        }
        contentDescription=if(v.isBlank()) title else "$title, $v"
        updateAccessories()
    }

    private fun updateAccessories() {
        if(!ready) return
        parts.show(3,showSelector && isClickable && !valuePill) { selectorView }
        parts.show(2,!showSelector && showChevron && isClickable && !valuePill) { chevronView }
    }
}
/** Single-line (or bounded) text that shrinks from [maxSp] down to [minSp] so large countdown digits never clip. */
class AutoFitTextView(context:Context,var maxSp:Float=150f,private val minSp:Float=20f):TextView(context) {
    /** When true, trims font ascent/descent whitespace around all-digit numbers so labels sit right below them. */
    var tightDigits:Boolean=false
    private var lastText:CharSequence=""
    private var lastWidth=0
    private var lastMaxSp=maxSp
    private val tightBounds=Rect()
    init { setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,maxSp) }
    private fun isTightDigitMode(s:String)=tightDigits && maxLines==1 && s.isNotEmpty() && s.all { it.isDigit() }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val mode=MeasureSpec.getMode(widthMeasureSpec)
        val avail=if(mode==MeasureSpec.UNSPECIFIED) 0 else MeasureSpec.getSize(widthMeasureSpec)-paddingLeft-paddingRight
        val s=text?.toString().orEmpty()
        if(s!=lastText || maxSp!=lastMaxSp || (avail>0 && avail!=lastWidth)) {
            lastWidth=avail;lastText=s;lastMaxSp=maxSp
            var size=maxSp
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,size)
            if(avail>0) {
                while(size>minSp && paint.measureText(s)>avail) {
                    size=(size-4f).coerceAtLeast(minSp)
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,size)
                }
            }
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        if(isTightDigitMode(s)) {
            paint.getTextBounds(s,0,s.length,tightBounds)
            val padV=(2f*resources.displayMetrics.density+0.5f).toInt()
            val tightH=(tightBounds.height()+paddingTop+paddingBottom+padV*2).coerceAtLeast(1)
            val tightW=if(MeasureSpec.getMode(widthMeasureSpec)==MeasureSpec.EXACTLY) measuredWidth
                else (kotlin.math.ceil(paint.measureText(s).toDouble()).toInt()+paddingLeft+paddingRight)
            setMeasuredDimension(tightW,tightH)
        }
    }
    override fun onDraw(canvas:Canvas) {
        val s=text?.toString().orEmpty()
        if(isTightDigitMode(s)) {
            paint.getTextBounds(s,0,s.length,tightBounds)
            val padT=paddingTop+2f*resources.displayMetrics.density
            paint.color=currentTextColor
            val drawX=paddingLeft.toFloat()-minOf(0,tightBounds.left)
            val drawY=padT-tightBounds.top.toFloat()
            canvas.drawText(s,drawX,drawY,paint)
            return
        }
        super.onDraw(canvas)
    }
}
/** Top tear-off teeth strip for [CalendarSheetCard]: 2 dp bars every 8 dp, elapsed portion painted red. */
private class CalendarTeethView(context:Context):android.view.View(context) {
    var progress:Float=0f
        set(value) { field=value.coerceIn(0f,1f);invalidate() }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        val d=resources.displayMetrics.density
        val bar=2f*d;val step=8f*d
        fun drawTeeth(color:Int) {
            paint.color=color
            var x=0f
            while(x<w) {
                canvas.drawRect(x,0f,minOf(x+bar,w),h,paint)
                x+=step
            }
        }
        drawTeeth(Color.argb(41,26,26,26))
        val fillW=w*progress
        if(fillW>0f) {
            canvas.save();canvas.clipRect(0f,0f,fillW,h);drawTeeth(ReferenceUi.SHEET_RED);canvas.restore()
        }
    }
}
/** Tear-off paper calendar sheet card shared by the Tờ lịch home screen and the event editor preview. */
class CalendarSheetCard(context:Context,event:Event,private val compact:Boolean=false):FrameLayout(context) {
    private val teethView=CalendarTeethView(context)
    private val captionView:TextView
    private val numberView:AutoFitTextView
    private val unitView:TextView
    private val titleView:TextView
    private val dateView:TextView
    private val locationView:TextView
    private fun dp(v:Float)=ReferenceUi.dp(context,v)

    init {
        background=ReferenceUi.shape(context,ReferenceUi.SHEET_PAPER,8f)
        clipToOutline=true
        addView(teethView,LayoutParams(-1,dp(9f),Gravity.TOP))
        val inner=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            val padH=dp(if(compact) 18f else 20f)
            setPadding(padH,dp(if(compact) 20f else 22f),padH,dp(if(compact) 12f else 16f))
        }
        captionView=ReferenceUi.text(context,"",12f,ReferenceUi.SHEET_SUB).apply {
            isAllCaps=true;letterSpacing=0.15f;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        inner.addView(captionView,LinearLayout.LayoutParams(-1,-2))
        numberView=AutoFitTextView(context,maxSp=if(compact) 96f else 150f,minSp=22f).apply {
            tag="calendar_sheet_number";tightDigits=true
            setTextColor(ReferenceUi.SHEET_RED);typeface=ReferenceUi.NUM_TYPEFACE
            includeFontPadding=false;letterSpacing=-0.02f;maxLines=1
        }
        unitView=ReferenceUi.text(context,"",16f,ReferenceUi.SHEET_INK).apply {
            tag="calendar_sheet_unit"
            typeface=ReferenceUi.NUM_TYPEFACE;letterSpacing=if(compact) 0.25f else 0.30f
            maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        if(compact) {
            val row=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM;isBaselineAligned=false }
            row.addView(numberView,LinearLayout.LayoutParams(-2,-2).apply { topMargin=dp(8f) })
            row.addView(unitView,LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(12f);bottomMargin=dp(2f) })
            inner.addView(row,LinearLayout.LayoutParams(-1,-2))
        } else {
            inner.addView(numberView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8f) })
            inner.addView(unitView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4f) })
        }
        inner.addView(android.view.View(context).apply { setBackgroundColor(ReferenceUi.SHEET_INK) },
            LinearLayout.LayoutParams(-1,dp(1f).coerceAtLeast(1)).apply { topMargin=dp(if(compact) 12f else 14f) })
        val footer=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
        titleView=ReferenceUi.text(context,"",16f,ReferenceUi.SHEET_INK,bold=true).apply {
            tag="calendar_sheet_title";maxLines=2;ellipsize=TextUtils.TruncateAt.END
            setLineSpacing(dp(2f).toFloat(),1f)
        }
        dateView=ReferenceUi.text(context,"",if(compact) 12f else 14f,ReferenceUi.SHEET_SUB).apply {
            tag="calendar_sheet_date";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        footer.addView(titleView,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(10f) })
        footer.addView(dateView,LinearLayout.LayoutParams(-2,-2))
        inner.addView(footer,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(if(compact) 8f else 10f) })
        locationView=ReferenceUi.text(context,"",12f,ReferenceUi.SHEET_SUB).apply {
            tag="hero_location";maxLines=1;ellipsize=TextUtils.TruncateAt.END;visibility=GONE
        }
        inner.addView(locationView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4f) })
        addView(inner,LayoutParams(-1,-2))
        bind(event)
    }

    fun bind(event:Event) {
        val occ=Countdown.occurrence(event)
        val days=Countdown.countedDays(event)
        val rawDays=Countdown.daysUntil(occ.date)
        teethView.progress=Countdown.progress(event)
        when {
            rawDays==0L -> {
                captionView.text=if(compact) tr("Còn lại") else tr("Còn lại · gần nhất")
                numberView.maxSp=if(compact) 42f else 56f
                numberView.maxLines=2
                numberView.text=Countdown.todayWord(event)
                unitView.visibility=GONE
            }
            occ.past && event.after==AfterPolicy.ZERO -> {
                captionView.text=if(compact) tr("Đã đến hạn") else tr("Đã đến hạn · gần nhất")
                numberView.maxSp=if(compact) 96f else 150f
                numberView.maxLines=1
                numberView.text="0"
                unitView.text=Countdown.dayUnit(event,0).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
            occ.past -> {
                val absDays=kotlin.math.abs(days)
                captionView.text=if(compact) tr("Đã qua") else tr("Đã qua · gần nhất")
                numberView.maxSp=if(compact) 96f else 150f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Countdown.dayUnit(event,absDays).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
            else -> {
                val absDays=kotlin.math.abs(days)
                captionView.text=if(compact) tr("Còn lại") else tr("Còn lại · gần nhất")
                numberView.maxSp=if(compact) 96f else 150f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Countdown.dayUnit(event,absDays).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
        }
        numberView.requestLayout()
        titleView.text=event.title
        val meta=Countdown.metaLine(event)
        dateView.text=meta
        dateView.visibility=if(meta.isBlank()) GONE else VISIBLE
        bindHeroLocation(locationView,event,compact,32)
        contentDescription=Countdown.describeDays(event)
    }
}
/** 3 dp time bar on a 60-day shared scale for Tờ lịch upcoming rows. */
class TimeBarView(context:Context,ratio:Float):android.view.View(context) {
    private val frac=ratio.coerceIn(0f,1f)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        val r=ReferenceUi.dp(context,2f).toFloat()
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        paint.color=if(isLight) ReferenceUi.CONTROL else Color.rgb(28,28,30)
        canvas.drawRoundRect(0f,0f,w,h,r,r,paint)
        val fill=w*frac
        if(fill>0f) {
            paint.color=if(isLight) ReferenceUi.TEXT else Color.rgb(242,242,242)
            canvas.drawRoundRect(0f,0f,maxOf(fill,h),h,r,r,paint)
        }
    }
}
/** Rising-sky hero card ("Bình minh Sáng dần") shared by the Dawn home screen and event editor preview. */
class DawnSkyHeroCard(context:Context,event:Event,private val compact:Boolean=false):FrameLayout(context) {
    private val d=resources.displayMetrics.density
    private fun dp(v:Float)=ReferenceUi.dp(context,v)
    private var progress=0f
    private val borderPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE;color=Color.argb(22,0xFF,0xE9,0xD6)
    }
    private val captionView:TextView
    private val percentView:TextView
    private val numberView:AutoFitTextView
    private val unitView:TextView
    private val titleView:TextView
    private val dateView:TextView
    private val locationView:TextView

    init {
        setWillNotDraw(false)
        val radius=dp(22f).toFloat()
        outlineProvider=object:android.view.ViewOutlineProvider() {
            override fun getOutline(view:android.view.View,outline:Outline) { outline.setRoundRect(0,0,view.width,view.height,radius) }
        }
        clipToOutline=true
        minimumHeight=dp(if(compact) 210f else 264f)

        val topBar=LinearLayout(context).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(20f),dp(18f),dp(20f),0)
        }
        captionView=ReferenceUi.text(context,"",12f,Color.argb(180,0xFF,0xE9,0xD6)).apply {
            isAllCaps=true;letterSpacing=0.14f;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        percentView=ReferenceUi.text(context,"",12f,Color.argb(192,0xFF,0xE9,0xD6)).apply {
            maxLines=1
        }
        topBar.addView(captionView,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(8f) })
        topBar.addView(percentView,LinearLayout.LayoutParams(-2,-2))
        addView(topBar,LayoutParams(-1,-2,Gravity.TOP))

        val bottomBar=LinearLayout(context).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM;isBaselineAligned=false
            setPadding(dp(20f),0,dp(20f),dp(18f))
        }
        val numGroup=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM;isBaselineAligned=false }
        numberView=AutoFitTextView(context,maxSp=if(compact) 82f else 112f,minSp=24f).apply {
            tag="dawn_sky_number";tightDigits=true
            setTextColor(DawnArt.STAR_CREAM);typeface=DawnArt.thinNumberTypeface
            includeFontPadding=false;letterSpacing=-0.02f;maxLines=1
            setShadowLayer(dp(10f).toFloat(),0f,dp(2f).toFloat(),Color.argb(90,5,5,7))
        }
        unitView=ReferenceUi.text(context,"",if(compact) 14f else 16f,DawnArt.STAR_CREAM).apply {
            tag="dawn_sky_unit";typeface=DawnArt.lightTypeface;letterSpacing=0.22f
            maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        numGroup.addView(numberView,LinearLayout.LayoutParams(-2,-2))
        numGroup.addView(unitView,LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(6f);bottomMargin=dp(4f) })
        bottomBar.addView(numGroup,LinearLayout.LayoutParams(-2,-2))

        val rightInfo=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.END }
        titleView=ReferenceUi.text(context,"",16f,DawnArt.STAR_CREAM).apply {
            tag="dawn_sky_title";typeface=DawnArt.semiboldTypeface;gravity=Gravity.END
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2f).toFloat(),1f)
        }
        dateView=ReferenceUi.text(context,"",12f,Color.argb(216,0xFF,0xF4,0xEA)).apply {
            tag="dawn_sky_date";gravity=Gravity.END;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        rightInfo.addView(titleView,LinearLayout.LayoutParams(-1,-2))
        rightInfo.addView(dateView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(3f) })
        locationView=ReferenceUi.text(context,"",12f,Color.argb(200,0xFF,0xF4,0xEA)).apply {
            tag="hero_location";gravity=Gravity.END;maxLines=1;ellipsize=TextUtils.TruncateAt.END;visibility=GONE
        }
        rightInfo.addView(locationView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(3f) })
        bottomBar.addView(rightInfo,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(12f);bottomMargin=dp(2f) })
        addView(bottomBar,LayoutParams(-1,-2,Gravity.BOTTOM))
        bind(event)
    }

    fun bind(event:Event) {
        val occ=Countdown.occurrence(event)
        val days=Countdown.countedDays(event)
        val rawDays=Countdown.daysUntil(occ.date)
        progress=Countdown.progress(event)
        val pct=(progress*100f).toInt().coerceIn(0,100)
        when {
            rawDays==0L -> {
                captionView.text=if(compact) tr("Còn lại") else tr("Còn lại · gần nhất")
                percentView.visibility=GONE
                numberView.maxSp=if(compact) 36f else 48f
                numberView.maxLines=2
                numberView.text=Countdown.todayWord(event)
                unitView.visibility=GONE
            }
            occ.past && event.after==AfterPolicy.ZERO -> {
                captionView.text=if(compact) tr("Đã đến hạn") else tr("Đã đến hạn · gần nhất")
                percentView.visibility=GONE
                numberView.maxSp=if(compact) 82f else 112f
                numberView.maxLines=1
                numberView.text="0"
                unitView.text=Countdown.dayUnit(event,0).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
            occ.past -> {
                val absDays=kotlin.math.abs(days)
                captionView.text=if(compact) tr("Đã qua") else tr("Đã qua · gần nhất")
                percentView.visibility=GONE
                numberView.maxSp=if(compact) 82f else 112f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Countdown.dayUnit(event,absDays).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
            else -> {
                val absDays=kotlin.math.abs(days)
                captionView.text=if(compact) tr("Còn lại") else tr("Còn lại · gần nhất")
                percentView.text=tr("đã qua %s%%",pct)
                percentView.visibility=VISIBLE
                numberView.maxSp=if(compact) 82f else 112f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Countdown.dayUnit(event,absDays).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
        }
        numberView.requestLayout()
        titleView.text=event.title
        val meta=Countdown.metaLine(event)
        dateView.text=meta
        dateView.visibility=if(meta.isBlank()) GONE else VISIBLE
        bindHeroLocation(locationView,event,compact,26)
        contentDescription=Countdown.describeDays(event)
        invalidate()
    }

    override fun onDraw(canvas:Canvas) {
        val wPx=width.toFloat();val hPx=height.toFloat()
        if(wPx<=0f || hPx<=0f) return
        val wDp=wPx/d;val hDp=hPx/d
        canvas.save()
        canvas.scale(d,d)
        DawnArt.drawRisingSky(canvas,wDp,hDp,progress,lowTier=DeviceTier.low)
        borderPaint.strokeWidth=1f
        canvas.drawRoundRect(0.5f,0.5f,wDp-0.5f,hDp-0.5f,21.5f,21.5f,borderPaint)
        canvas.restore()
    }
}
/** Dawn rising-sky upcoming row with a horizontal fading event-coloured glow bar that stops 96 dp before the right edge. */
class DawnProgressRowView(context:Context,event:Event):FrameLayout(context) {
    private val d=resources.displayMetrics.density
    private fun dp(v:Float)=ReferenceUi.dp(context,v)
    private val progress=Countdown.progress(event)
    private val baseColor=if(WidgetRenderer.isDawnPalette(event)) DawnArt.ACCENT_SOLID else WidgetRenderer.colors(event).first
    private val accentColor=WidgetRenderer.accessibleAccent(baseColor,0xFF0B0C14.toInt())
    private val bgPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL;color=0xFF0B0C14.toInt() }

    init {
        setWillNotDraw(false)
        val radius=dp(16f).toFloat()
        outlineProvider=object:android.view.ViewOutlineProvider() {
            override fun getOutline(view:android.view.View,outline:Outline) { outline.setRoundRect(0,0,view.width,view.height,radius) }
        }
        clipToOutline=true
        minimumHeight=dp(62f)

        val occ=Countdown.occurrence(event)
        val days=Countdown.countedDays(event)
        val rawDays=Countdown.daysUntil(occ.date)
        val absDays=kotlin.math.abs(days)

        val row=LinearLayout(context).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(18f),dp(10f),dp(18f),dp(10f))
        }
        val left=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
        left.addView(ReferenceUi.text(context,event.title,16f,DawnArt.CREAM).apply {
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2f).toFloat(),1f)
        })
        val sub=Countdown.metaLine(event)
        if(sub.isNotBlank()) {
            left.addView(ReferenceUi.text(context,sub,12f,Color.argb(140,0xFF,0xE9,0xD6)).apply {
                maxLines=1;ellipsize=TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(2f) })
        }
        row.addView(left,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(12f) })

        val right=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM or Gravity.END;isBaselineAligned=false;minimumWidth=dp(76f) }
        val numText:String;val unitText:String;val numSp:Float
        when {
            rawDays==0L -> { numText=Countdown.todayWord(event);unitText="";numSp=15f }
            occ.past && event.after==AfterPolicy.ZERO -> { numText="0";unitText=tr("Đã đến hạn");numSp=28f }
            occ.past -> { numText=absDays.toString();unitText="${Countdown.dayUnit(event,absDays)} ${tr("đã qua")}";numSp=28f }
            else -> { numText=absDays.toString();unitText=Countdown.dayUnit(event,absDays);numSp=28f }
        }
        right.addView(ReferenceUi.text(context,numText,numSp,accentColor).apply {
            typeface=ReferenceUi.NUM_TYPEFACE;fontFeatureSettings="tnum";maxLines=1;gravity=Gravity.END
        })
        if(unitText.isNotBlank()) {
            right.addView(ReferenceUi.text(context,unitText,12f,Color.argb(140,0xFF,0xE9,0xD6)).apply {
                maxLines=1;ellipsize=TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(3f);bottomMargin=dp(2f) })
        }
        row.addView(right,LinearLayout.LayoutParams(-2,-2))
        addView(row,LayoutParams(-1,-2,Gravity.CENTER_VERTICAL))
    }

    override fun onDraw(canvas:Canvas) {
        val w=width.toFloat();val h=height.toFloat()
        if(w<=0f || h<=0f) return
        canvas.drawRect(0f,0f,w,h,bgPaint)
        DawnArt.drawRisingRowGlow(canvas,w,h,progress,accentColor,reserve=96f*d)
    }
}
/** Editorial Magazine ("Tạp chí") hero block shared by the Magazine home screen and event editor preview. */
class MagazineHeroCard(
    context:Context,
    event:Event,
    private val compact:Boolean=false,
    private val onLightPaper:Boolean=compact || ReferenceUi.theme==AppTheme.LIGHT
):LinearLayout(context) {
    private fun dp(v:Float)=ReferenceUi.dp(context,v)
    private val ink=if(onLightPaper) ReferenceUi.MAGAZINE_INK else ReferenceUi.TEXT
    private val subColor=if(onLightPaper) ReferenceUi.MAGAZINE_MUTED else ReferenceUi.MUTED
    private val dateColor=if(onLightPaper) Color.rgb(0x4A,0x4D,0x55) else ReferenceUi.MUTED
    private val bodyRow:LinearLayout
    private val numberView:AutoFitTextView
    private val kickerView:TextView
    private val unitView:TextView
    private val titleView:TextView
    private val dateView:TextView
    private val locationView:TextView

    init {
        orientation=VERTICAL
        if(compact) {
            background=ReferenceUi.shape(context,ReferenceUi.MAGAZINE_PAPER,14f)
            setPadding(dp(16f),dp(14f),dp(16f),dp(14f))
        }
        addView(android.view.View(context).apply { setBackgroundColor(ink) },LayoutParams(-1,dp(2f).coerceAtLeast(2)))

        bodyRow=LinearLayout(context).apply {
            orientation=HORIZONTAL;gravity=Gravity.BOTTOM;isBaselineAligned=false
            setPadding(0,dp(if(compact) 8f else 10f),0,dp(if(compact) 10f else 14f))
        }
        numberView=AutoFitTextView(context,maxSp=if(compact) 84f else 140f,minSp=26f).apply {
            tag="magazine_hero_number";tightDigits=true
            setTextColor(ReferenceUi.SHEET_RED);typeface=ReferenceUi.SERIF_BOLD
            includeFontPadding=false;letterSpacing=-0.03f;maxLines=1
        }
        val right=LinearLayout(context).apply {
            orientation=VERTICAL;setPadding(0,0,0,dp(4f))
        }
        kickerView=ReferenceUi.text(context,"",12f,subColor).apply {
            isAllCaps=true;letterSpacing=0.14f;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        unitView=ReferenceUi.text(context,"",12f,subColor).apply {
            tag="magazine_hero_unit";typeface=Typeface.create(ReferenceUi.SERIF_NORMAL,Typeface.ITALIC);textSize=if(compact) 14f else 16f;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        titleView=ReferenceUi.text(context,"",if(compact) 20f else 28f,ink).apply {
            tag="magazine_hero_title";typeface=ReferenceUi.SERIF_NORMAL
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2f).toFloat(),1f)
        }
        dateView=ReferenceUi.text(context,"",12f,dateColor).apply {
            tag="magazine_hero_date";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        right.addView(kickerView,LayoutParams(-1,-2))
        right.addView(unitView,LayoutParams(-1,-2).apply { topMargin=dp(2f) })
        right.addView(titleView,LayoutParams(-1,-2).apply { topMargin=dp(5f) })
        right.addView(dateView,LayoutParams(-1,-2).apply { topMargin=dp(6f) })
        locationView=ReferenceUi.text(context,"",12f,dateColor).apply {
            tag="hero_location";maxLines=1;ellipsize=TextUtils.TruncateAt.END;visibility=GONE
        }
        right.addView(locationView,LayoutParams(-1,-2).apply { topMargin=dp(4f) })

        bodyRow.addView(numberView,LayoutParams(-2,-2))
        bodyRow.addView(right,LayoutParams(0,-2,1f).apply { marginStart=dp(14f) })
        addView(bodyRow,LayoutParams(-1,-2))
        addView(android.view.View(context).apply { setBackgroundColor(ink) },LayoutParams(-1,dp(1f).coerceAtLeast(1)))
        bind(event)
    }

    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val w=MeasureSpec.getSize(widthMeasureSpec)-paddingLeft-paddingRight
        if(w>0) {
            val isToday=bodyRow.orientation==VERTICAL
            numberView.maxWidth=if(isToday) w else (w*0.48f).toInt().coerceAtLeast(dp(64f))
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }

    fun bind(event:Event) {
        val occ=Countdown.occurrence(event)
        val days=Countdown.countedDays(event)
        val rawDays=Countdown.daysUntil(occ.date)
        when {
            rawDays==0L -> {
                bodyRow.orientation=VERTICAL
                (bodyRow.getChildAt(1).layoutParams as LayoutParams).apply { width=-1;weight=0f;marginStart=0;topMargin=dp(6f) }
                kickerView.visibility=VISIBLE;kickerView.text=tr("GẦN NHẤT")
                numberView.maxSp=if(compact) 34f else 46f
                numberView.maxLines=2
                numberView.text=Countdown.todayWord(event)
                unitView.visibility=GONE
            }
            occ.past && event.after==AfterPolicy.ZERO -> {
                bodyRow.orientation=HORIZONTAL
                (bodyRow.getChildAt(1).layoutParams as LayoutParams).apply { width=0;weight=1f;marginStart=dp(14f);topMargin=0 }
                kickerView.visibility=VISIBLE;kickerView.text=tr("Đã đến hạn")
                numberView.maxSp=if(compact) 84f else 140f
                numberView.maxLines=1
                numberView.text="0"
                unitView.text=Countdown.dayUnit(event,0)
                unitView.visibility=VISIBLE
            }
            occ.past -> {
                val absDays=kotlin.math.abs(days)
                bodyRow.orientation=HORIZONTAL
                (bodyRow.getChildAt(1).layoutParams as LayoutParams).apply { width=0;weight=1f;marginStart=dp(14f);topMargin=0 }
                kickerView.visibility=VISIBLE;kickerView.text=tr("Đã qua")
                numberView.maxSp=if(compact) 84f else 140f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Countdown.dayUnit(event,absDays)
                unitView.visibility=VISIBLE
            }
            else -> {
                val absDays=kotlin.math.abs(days)
                bodyRow.orientation=HORIZONTAL
                (bodyRow.getChildAt(1).layoutParams as LayoutParams).apply { width=0;weight=1f;marginStart=dp(14f);topMargin=0 }
                kickerView.visibility=GONE
                numberView.maxSp=if(compact) 84f else 140f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=if(event.skipHolidays) tr("ngày làm việc nữa",absDays) else tr("ngày nữa",absDays)
                unitView.visibility=VISIBLE
            }
        }
        numberView.requestLayout()
        titleView.text=event.title
        val meta=Countdown.metaLine(event)
        dateView.text=meta
        dateView.visibility=if(meta.isBlank()) GONE else VISIBLE
        bindHeroLocation(locationView,event,compact,28)
        contentDescription=Countdown.describeDays(event)
    }
}
/** 10-column dot grid for the Hạt ngày hero card: passed days in neutral gray, remaining days in the event's colour. */
class DotGridView(context:Context,private val compact:Boolean=false):android.view.View(context) {
    private val d=resources.displayMetrics.density
    var totalDots:Int=30
        set(value) { field=value.coerceIn(1,60);requestLayout();invalidate() }
    var passedDots:Int=0
        set(value) { field=value.coerceIn(0,60);invalidate() }
    var dotColor:Int=Color.rgb(0xFF,0x69,0x61)
        set(value) { field=value;invalidate() }
    var passedColor:Int=Color.rgb(0x3A,0x3A,0x3C)
        set(value) { field=value;invalidate() }
    var glowOnDark:Boolean=true
        set(value) { field=value;invalidate() }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    private val haloPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val w=MeasureSpec.getSize(widthMeasureSpec)
        val cols=10
        val gap=(if(compact) 6f else 8f)*d
        val cell=if(w>0) ((w-gap*(cols-1))/cols).coerceIn(8f*d,28f*d) else 18f*d
        val rows=((totalDots+cols-1)/cols).coerceAtLeast(1)
        val h=(rows*cell+(rows-1)*gap+2f*d).toInt().coerceAtLeast(1)
        setMeasuredDimension(w,h)
    }

    override fun onDraw(canvas:Canvas) {
        val w=width.toFloat();if(w<=0f) return
        val cols=10
        val gap=(if(compact) 6f else 8f)*d
        val cell=((w-gap*(cols-1))/cols).coerceIn(8f*d,28f*d)
        val r=cell*0.5f
        val topPad=d
        val total=totalDots.coerceIn(1,60)
        val passed=passedDots.coerceIn(0,total)
        val haloR=r*1.55f
        for(i in 0 until total) {
            val col=i%cols;val row=i/cols
            val cx=col*(cell+gap)+r
            val cy=topPad+row*(cell+gap)+r
            if(i<passed) {
                paint.color=passedColor
                canvas.drawCircle(cx,cy,r,paint)
            } else {
                if(glowOnDark && !DeviceTier.low) {
                    haloPaint.shader=RadialGradient(cx,cy,haloR,
                        intArrayOf(DawnArt.alpha(dotColor,110),DawnArt.alpha(dotColor,0)),
                        floatArrayOf(0.45f,1f),Shader.TileMode.CLAMP)
                    canvas.drawCircle(cx,cy,haloR,haloPaint)
                }
                paint.color=dotColor
                canvas.drawCircle(cx,cy,r,paint)
            }
        }
    }
}
/** Small remaining-days dot strip for Hạt ngày upcoming rows: up to 60 dots (30 per row), with "+" if > 60. */
class SmallDotRowView(context:Context,remainingDays:Int,private val dotColor:Int):android.view.View(context) {
    private val d=resources.displayMetrics.density
    private val count=remainingDays.coerceAtLeast(0)
    private val shown=minOf(count,60)
    private val overflow=count>60
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL;color=dotColor }
    private val plusPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=dotColor;typeface=Typeface.create("sans-serif",Typeface.BOLD);textSize=9f*d
    }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val w=MeasureSpec.getSize(widthMeasureSpec)
        if(shown==0) { setMeasuredDimension(w,0);return }
        val dot=4f*d;val gap=2.5f*d
        val rows=if(shown>30) 2 else 1
        val h=(rows*dot+(rows-1)*gap+2f*d).toInt().coerceAtLeast(1)
        setMeasuredDimension(w,h)
    }

    override fun onDraw(canvas:Canvas) {
        if(shown==0) return
        val w=width.toFloat();if(w<=0f) return
        val dot=4f*d;val gap=2.5f*d;val r=dot/2f
        val colsPerRow=30
        val step=minOf(dot+gap,((w-(if(overflow) 12f*d else 0f))/colsPerRow).coerceAtLeast(3f*d))
        val drawR=minOf(r,step*0.38f)
        for(i in 0 until shown) {
            val row=i/colsPerRow;val col=i%colsPerRow
            val cx=col*step+drawR
            val cy=d+row*(dot+gap)+r
            canvas.drawCircle(cx,cy,drawR,paint)
        }
        if(overflow) {
            val lastIdx=shown-1
            val row=lastIdx/colsPerRow;val col=lastIdx%colsPerRow
            val px=(col+1)*step+2f*d
            val py=d+row*(dot+gap)+r-(plusPaint.ascent()+plusPaint.descent())/2f
            canvas.drawText("+",px,py,plusPaint)
        }
    }
}
/** Dot-cycle hero card ("Hạt ngày") shared by the Dots home screen and event editor preview. */
class DotsHeroCard(context:Context,event:Event,private val compact:Boolean=false):LinearLayout(context) {
    private fun dp(v:Float)=ReferenceUi.dp(context,v)
    private val isLight=ReferenceUi.theme==AppTheme.LIGHT
    private val cardBg=if(isLight) Color.WHITE else Color.rgb(0x0F,0x0F,0x11)
    private val passedColor=if(isLight) Color.rgb(0xD1,0xD1,0xD6) else Color.rgb(0x3A,0x3A,0x3C)
    private val titleView:TextView
    private val dateView:TextView
    private val locationView:TextView
    private val gridView:DotGridView
    private val overflowView:TextView
    private val numberView:AutoFitTextView
    private val unitView:TextView
    private val legendView:TextView

    init {
        orientation=VERTICAL
        background=ReferenceUi.shape(context,cardBg,22f).apply {
            if(isLight) setStroke(dp(1f),ReferenceUi.SEPARATOR)
        }
        val pad=dp(if(compact) 16f else 20f)
        setPadding(pad,pad,pad,dp(if(compact) 14f else 16f))

        val header=LinearLayout(context).apply { orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
        titleView=ReferenceUi.text(context,"",16f,ReferenceUi.TEXT,bold=true).apply {
            tag="dots_hero_title";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        dateView=ReferenceUi.text(context,"",12f,ReferenceUi.MUTED).apply {
            tag="dots_hero_date";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        header.addView(titleView,LayoutParams(0,-2,1f).apply { marginEnd=dp(10f) })
        header.addView(dateView,LayoutParams(-2,-2))
        addView(header,LayoutParams(-1,-2))
        locationView=ReferenceUi.text(context,"",12f,ReferenceUi.MUTED).apply {
            tag="hero_location";maxLines=1;ellipsize=TextUtils.TruncateAt.END;visibility=GONE
        }
        addView(locationView,LayoutParams(-1,-2).apply { topMargin=dp(4f) })

        gridView=DotGridView(context,compact).apply {
            tag="dots_hero_grid";passedColor=this@DotsHeroCard.passedColor;glowOnDark=!isLight
        }
        addView(gridView,LayoutParams(-1,-2).apply { topMargin=dp(if(compact) 12f else 16f) })

        overflowView=ReferenceUi.text(context,"",12f,ReferenceUi.MUTED).apply {
            tag="dots_hero_overflow";gravity=Gravity.END;visibility=GONE
        }
        addView(overflowView,LayoutParams(-1,-2).apply { topMargin=dp(4f) })

        val footer=LinearLayout(context).apply {
            orientation=HORIZONTAL;gravity=Gravity.BOTTOM;isBaselineAligned=false
        }
        numberView=AutoFitTextView(context,maxSp=if(compact) 44f else 56f,minSp=22f).apply {
            tag="dots_hero_number";tightDigits=true;typeface=ReferenceUi.NUM_TYPEFACE
            includeFontPadding=false;maxLines=1
        }
        unitView=ReferenceUi.text(context,"",14f,ReferenceUi.MUTED).apply {
            tag="dots_hero_unit";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        legendView=ReferenceUi.text(context,"",12f,ReferenceUi.MUTED).apply {
            tag="dots_hero_legend";gravity=Gravity.END;setLineSpacing(dp(2f).toFloat(),1f)
        }
        footer.addView(numberView,LayoutParams(-2,-2))
        footer.addView(unitView,LayoutParams(-2,-2).apply { marginStart=dp(8f);bottomMargin=dp(3f) })
        footer.addView(legendView,LayoutParams(0,-2,1f).apply { marginStart=dp(10f) })
        addView(footer,LayoutParams(-1,-2).apply { topMargin=dp(if(compact) 10f else 14f) })
        bind(event)
    }

    fun bind(event:Event) {
        val occ=Countdown.occurrence(event)
        val days=Countdown.countedDays(event)
        val rawDays=Countdown.daysUntil(occ.date)
        val rawCycle=Countdown.dotCycleRawDays(event)
        val (total,passed)=Countdown.dotCycle(event)
        val baseColor=if(WidgetRenderer.isDawnPalette(event)) DawnArt.ACCENT_SOLID else WidgetRenderer.colors(event).first
        val evColor=if(isLight) WidgetRenderer.lightAccent(baseColor,cardBg) else WidgetRenderer.accessibleAccent(baseColor,cardBg)

        titleView.text=event.title
        val meta=Countdown.metaLine(event)
        dateView.text=meta
        dateView.visibility=if(meta.isBlank()) GONE else VISIBLE
        bindHeroLocation(locationView,event,compact,32)

        gridView.totalDots=total
        gridView.passedDots=passed
        gridView.dotColor=evColor

        if(rawCycle>60) {
            overflowView.text="+${rawCycle-60}"
            overflowView.visibility=VISIBLE
        } else {
            overflowView.visibility=GONE
        }

        numberView.setTextColor(evColor)
        when {
            rawDays==0L -> {
                numberView.maxSp=if(compact) 28f else 34f
                numberView.maxLines=2
                numberView.text=Countdown.todayWord(event)
                unitView.visibility=GONE
            }
            occ.past && event.after==AfterPolicy.ZERO -> {
                numberView.maxSp=if(compact) 44f else 56f
                numberView.maxLines=1
                numberView.text="0"
                unitView.text=tr("Đã đến hạn")
                unitView.visibility=VISIBLE
            }
            occ.past -> {
                val absDays=kotlin.math.abs(days)
                numberView.maxSp=if(compact) 44f else 56f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text="${Countdown.dayUnit(event,absDays)} ${tr("đã qua")}"
                unitView.visibility=VISIBLE
            }
            else -> {
                val absDays=kotlin.math.abs(days)
                numberView.maxSp=if(compact) 44f else 56f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Countdown.dayUnit(event,absDays)
                unitView.visibility=VISIBLE
            }
        }
        numberView.requestLayout()

        val remText="● ${tr("còn lại")}"
        val passText="● ${tr("đã qua")}"
        val ssb=android.text.SpannableStringBuilder("$remText\n$passText")
        ssb.setSpan(android.text.style.ForegroundColorSpan(evColor),0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val passStart=remText.length+1
        ssb.setSpan(android.text.style.ForegroundColorSpan(passedColor),passStart,passStart+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        legendView.text=ssb
        contentDescription=Countdown.describeDays(event)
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

internal fun v7PosterCount(context:Context,event:Event,day:Boolean,clock:java.time.Clock=java.time.Clock.systemDefaultZone()):LinearLayout {
    fun dp(n:Int)=ReferenceUi.dp(context,n.toFloat())
    val local=Countdown.eventClock(event,clock)
    val occ=Countdown.occurrence(event,local)
    val today=java.time.LocalDate.now(local)
    val timeLeft=posterTimeLeft(event,local,occ)
    val days=if(occ.past && event.after==AfterPolicy.ZERO) 0L else kotlin.math.abs(Countdown.countedDays(event,local))
    val (value,unit)=when {
        timeLeft!=null -> timeLeft.text to timeLeft.label
        occ.date==today -> (if(occ.past) tr("Đã qua") else Countdown.todayWord(event,local)) to ""
        else -> days.toString() to Countdown.dayUnit(event,days)
    }
    val hero=LinearLayout(context).apply {
        orientation=LinearLayout.VERTICAL
        clipChildren=false;clipToPadding=false
        setPadding(0,dp(150),0,0)
        contentDescription="${event.title}, $value $unit, ${Countdown.metaLine(event,local)}"
    }
    val count=LinearLayout(context).apply {
        gravity=Gravity.BOTTOM;isBaselineAligned=false;clipChildren=false
        minimumHeight=dp(117)
    }
    // By day the sky behind the number fades to cream, where white disappears.
    val ink=if(day) ReferenceUi.TEXT else Color.WHITE
    val number=AutoFitTextView(context,if(unit.isEmpty()) 96f else 150f,10f).apply {
        tag="v7_hero_number";text=value;maxLines=1;includeFontPadding=false
        typeface=DawnArt.thinNumberTypeface;tightDigits=true;letterSpacing=-.025f
        setTextColor(ink)
        if(!day) setShadowLayer(dp(24).toFloat(),0f,dp(2).toFloat(),0x40000000)
    }
    val box=FrameLayout(context).apply {
        clipChildren=false
        addView(number,FrameLayout.LayoutParams(-2,-2,Gravity.END or Gravity.BOTTOM))
    }
    count.addView(box,LinearLayout.LayoutParams(0,-2,1f))
    count.addView(ReferenceUi.text(context,unit,20f,ink).apply {
        tag="v7_hero_unit"
        visibility=if(unit.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        if(!day) setShadowLayer(dp(24).toFloat(),0f,dp(2).toFloat(),0x40000000)
    },LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(6);bottomMargin=dp(4) })
    hero.addView(count,LinearLayout.LayoutParams(-1,-2))
    val row=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL }
    row.addView(ReferenceUi.text(context,event.title,20f,ReferenceUi.TEXT).apply {
        tag="v7_hero_title";typeface=DawnArt.semiboldTypeface;maxLines=2;ellipsize=TextUtils.TruncateAt.END
    },LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(12) })
    val date=if(event.showDate && event.lasts==0 && (occ.date==today.plusDays(1) || occ.date==today && !occ.past && timeLeft!=null && event.time!=null)) {
        val time=event.time?.format(java.time.format.DateTimeFormatter.ofPattern(if(Lang.english) "h:mm a" else "HH:mm",Lang.locale))
        val tomorrow=tr(if(occ.date==today) "Hôm nay" else "Ngày mai")+(time?.let { ", $it" } ?: "")
        listOf(tomorrow,Countdown.yearsLine(event,occ.date) ?: Countdown.shortRepeatLabel(event)).filter { it.isNotBlank() }.joinToString(" · ")
    } else Countdown.metaLine(event.copy(checklist=emptyList()),local).let { if(event.lasts>0) it.replaceFirst(", ","\n") else it } // two short lines leave more room for the name
    // How the tasks stand goes on a line of its own, never wrapped into the date.
    row.addView(ReferenceUi.text(context,listOf(if(occ.past && days>0L) Countdown.passed(date) else date,Countdown.checklistBadge(event,local),if(event.pinned && !occ.past) tr("đã ghim") else "").filter { it.isNotBlank() }.joinToString("\n"),12f,ReferenceUi.MUTED).apply {
        tag="v7_hero_date";maxWidth=dp(152);gravity=Gravity.END;setLineSpacing(dp(2).toFloat(),1f)
    })
    hero.addView(row,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(22) })
    val location=ReferenceUi.text(context,"",12f,ReferenceUi.MUTED).apply { tag="hero_location" }
    bindHeroLocation(location,event,false,32)
    hero.addView(location)
    if(!occ.past && (timeLeft!=null || occ.date!=today)) {
        val progress=Countdown.progress(event,local)
        val bar=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL }
        bar.addView(V7ProgressBarView(context,day).apply { this.progress=progress },
            LinearLayout.LayoutParams(0,dp(2),1f).apply { marginEnd=dp(10) })
        bar.addView(ReferenceUi.text(context,tr(if(Countdown.under(event,local)!=null) "Đã qua %s%%" else "Đã chờ %s%%",(progress*100).toInt()),12f,ReferenceUi.MUTED).apply { tag="v7_hero_waited" })
        hero.addView(bar,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(10) })
    }
    return hero
}

/** Content that dissolves before it reaches the clock and battery while its ScrollView moves; the sky behind stays. */
internal class StatusFadeLayout(context:Context):LinearLayout(context) {
    var inset=0
    private val band=ReferenceUi.dp(context,22f).toFloat()
    private val eraser=Paint().apply { xfermode=android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT) }
    var offset=0
        set(value) { if(field!=value) { field=value;invalidate() } }
    override fun dispatchDraw(canvas:Canvas) {
        if(offset<=0 || inset<=0) return super.dispatchDraw(canvas)
        val solid=offset+inset.toFloat()
        val end=solid+band
        val wide=width.toFloat()
        canvas.save()
        canvas.clipRect(-wide,end,2*wide,height+wide)
        super.dispatchDraw(canvas)
        canvas.restore()
        canvas.saveLayer(0f,solid,wide,end,null)
        super.dispatchDraw(canvas)
        eraser.shader=LinearGradient(0f,solid,0f,end,Color.BLACK,Color.TRANSPARENT,Shader.TileMode.CLAMP)
        canvas.drawRect(0f,solid,wide,end,eraser)
        canvas.restore()
    }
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
    private val filter=Paint(Paint.FILTER_BITMAP_FLAG)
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

/** Single-draw cream paper background with a soft light-blue sky wash at the top for V7 Day mode. */
class V7DayWindowDrawable(context:Context):android.graphics.drawable.Drawable() {
    private val density=context.resources.displayMetrics.density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    private var cachedH=0f
    private var skyShader:LinearGradient?=null
    override fun draw(canvas:Canvas) {
        val b=bounds;val w=b.width().toFloat();val h=b.height().toFloat()
        if(w<=0f || h<=0f) return
        val topH=minOf(h*0.44f,280f*density)
        paint.shader=null;paint.color=0xFFF4F0E8.toInt()
        canvas.drawRect(b,paint)
        if(skyShader==null || cachedH!=topH) {
            cachedH=topH
            skyShader=LinearGradient(
                0f,b.top.toFloat(),0f,b.top+topH,
                intArrayOf(0xFFC6DCF8.toInt(),0xFFDCE9FA.toInt(),0xFFECEBE6.toInt(),0xFFF4F0E8.toInt()),
                floatArrayOf(0f,0.38f,0.74f,1f),
                Shader.TileMode.CLAMP
            )
        }
        paint.shader=skyShader
        canvas.drawRect(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.top+topH,paint)
        paint.shader=null
    }
    override fun setAlpha(alpha:Int) { paint.alpha=alpha }
    override fun setColorFilter(cf:ColorFilter?) { paint.colorFilter=cf }
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=PixelFormat.OPAQUE
    companion object {
        const val TOP_SKY_COLOR=0xFFC6DCF8.toInt()
    }
}

/** Thin 2 dp gradient waited-progress bar for the V7 stamp hero card. */
class V7ProgressBarView(context:Context,private val isLight:Boolean):android.view.View(context) {
    var progress:Float=0f
        set(value) { field=value.coerceIn(0f,1f);updateGradient();invalidate() }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    private var gradient:LinearGradient?=null
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) { updateGradient() }
    private fun updateGradient() {
        val fill=(width*progress).coerceAtLeast(height.toFloat())
        gradient=if(progress>0 && fill>0) LinearGradient(0f,0f,fill,0f,colors,null,Shader.TileMode.CLAMP) else null
    }
    private val colors=if(isLight) intArrayOf(0xFF2F48D8.toInt(),0xFF8A5BE0.toInt(),0xFFFF7A5C.toInt())
        else intArrayOf(0xFF3D5BFF.toInt(),0xFFB45BE0.toInt(),0xFFFF7A5C.toInt())
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:Canvas) {
        val w=width.toFloat();val h=height.toFloat();if(w<=0f || h<=0f) return
        val r=h/2f
        paint.shader=null
        paint.color=if(isLight) 0x1A1E1914 else 0x1FFFFFFF
        canvas.drawRoundRect(0f,0f,w,h,r,r,paint)
        val fill=(w*progress).coerceAtLeast(if(progress>0f) h else 0f)
        if(fill>0f) {
            paint.alpha=255
            paint.shader=gradient
            canvas.drawRoundRect(0f,0f,fill,h,r,r,paint)
            paint.shader=null
        }
    }
}

/** Perforated postage-stamp artwork canvas for [V7StampHeroCard] (Night eclipse / Day sunrise + postmark). */
private class V7StampFrameView(context:Context,private val isLight:Boolean):FrameLayout(context) {
    private data class CacheKey(
        val wPx:Int,
        val hPx:Int,
        val isLight:Boolean,
        val isDawnPal:Boolean,
        val startColor:Int,
        val endColor:Int,
        val midColor:Int?,
        val postmarkDate:String,
        val lowTier:Boolean
    )

    private val d=resources.displayMetrics.density
    private val fillPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL }
    private val strokePaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
    private var event:Event?=null
    private var postmarkDate=""
    private var cachedBitmap:Bitmap?=null
    private var cachedKey:CacheKey?=null
    internal var renderCount:Int=0
        private set
    internal val hasCachedBitmap:Boolean get()=cachedBitmap?.let { !it.isRecycled }==true
    internal val cachedBitmapWidth:Int get()=cachedBitmap?.takeIf { !it.isRecycled }?.width ?: 0
    internal val cachedBitmapHeight:Int get()=cachedBitmap?.takeIf { !it.isRecycled }?.height ?: 0

    init { setWillNotDraw(false) }

    private fun buildKey(wPx:Int,hPx:Int):CacheKey {
        if(isLight) {
            return CacheKey(wPx,hPx,true,true,0,0,null,postmarkDate,DeviceTier.low)
        }
        val ev=event
        val isDawnPal=ev==null || WidgetRenderer.isDawnPalette(ev)
        val pair=if(ev!=null && !isDawnPal) WidgetRenderer.colors(ev) else null
        return CacheKey(
            wPx=wPx,
            hPx=hPx,
            isLight=false,
            isDawnPal=isDawnPal,
            startColor=pair?.first ?: 0,
            endColor=pair?.second ?: 0,
            midColor=if(isDawnPal) null else ev?.colorMid,
            postmarkDate=postmarkDate,
            lowTier=DeviceTier.low
        )
    }

    fun bind(ev:Event,dateLabel:String) {
        event=ev;postmarkDate=dateLabel
        prepareStamp()
    }

    fun releaseArtwork() {
        ArtworkQueue.cancel(this)
        cachedBitmap=null
        cachedKey=null
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        prepareStamp()
    }

    override fun onWindowVisibilityChanged(visibility:Int) {
        super.onWindowVisibilityChanged(visibility)
        if(visibility!=VISIBLE) releaseArtwork() else prepareStamp()
    }

    override fun onDetachedFromWindow() {
        releaseArtwork()
        super.onDetachedFromWindow()
    }

    fun prepareStamp() {
        val w=width;val h=height
        if(w<=0 || h<=0 || windowVisibility!=VISIBLE) return
        val key=buildKey(w,h)
        if(cachedKey==key) return
        cachedKey=key
        ArtworkQueue.render(this,{
            Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also {
                renderStamp(Canvas(it),w.toFloat(),h.toFloat(),key)
            }
        }) {
            cachedBitmap=it
            renderCount++
            invalidate()
        }
    }

    override fun onDraw(canvas:Canvas) {
        cachedBitmap?.let { canvas.drawBitmap(it,0f,0f,null) }
    }

    private fun renderStamp(canvas:Canvas,wPx:Float,hPx:Float,key:CacheKey) {
        val postmarkDate=key.postmarkDate
        val w=wPx/d;val h=hPx/d
        val pitch=10.0f
        val notchR=3.0f
        val stampW=(kotlin.math.floor((w/pitch).toDouble()).toFloat()*pitch).coerceAtLeast(pitch).coerceAtMost(w)
        val stampH=(kotlin.math.floor((h/pitch).toDouble()).toFloat()*pitch).coerceAtLeast(pitch).coerceAtMost(h)
        val ox=(w-stampW)/2f
        val oy=(h-stampH)/2f
        val stampPath=DawnArt.stampPerforatedPath(stampW,stampH,notchR=notchR,pitch=pitch)
        val inset=(stampW*(9.0f/360.0f)).coerceIn(7.5f,10.5f)
        val artW=(stampW-inset*2f).coerceAtLeast(1f)
        val artH=(stampH-inset*2f).coerceAtLeast(1f)

        canvas.save()
        canvas.scale(d,d)
        canvas.translate(ox,oy)
        canvas.save()
        canvas.clipPath(stampPath)
        fillPaint.shader=null
        fillPaint.color=if(isLight) 0xFFFDFBF6.toInt() else DawnArt.PAPER_CREAM
        canvas.drawRect(0f,0f,stampW,stampH,fillPaint)

        canvas.save()
        canvas.translate(inset,inset)
        canvas.clipRect(0f,0f,artW,artH)
        if(isLight) {
            drawDaySunriseArt(canvas,artW,artH)
            if(postmarkDate.isNotBlank()) {
                val pmR=minOf(artH*0.23f,32f)
                DawnArt.drawPostmark(
                    canvas,artW*0.20f,artH*0.66f,pmR,postmarkDate,
                    inkColor=0xFF1F369E.toInt(),alphaScale=0.28f,waves=false,rotationDeg=-12f
                )
            }
        } else {
            DawnArt.drawStamp(
                canvas,artW,artH,
                lowTier=key.lowTier,readabilityScrim=true,
                startColor=key.startColor.takeUnless { key.isDawnPal },
                endColor=key.endColor.takeUnless { key.isDawnPal },midColor=key.midColor,
                dawnDefault=key.isDawnPal
            )
            if(postmarkDate.isNotBlank()) {
                val pmR=minOf(artH*0.23f,32f)
                DawnArt.drawPostmark(
                    canvas,artW*0.20f,artH*0.66f,pmR,postmarkDate,
                    inkColor=DawnArt.STAR_CREAM,alphaScale=0.28f,waves=false,rotationDeg=-12f
                )
            }
        }
        // Subtle inner artwork hairline frame.
        strokePaint.strokeWidth=0.75f
        strokePaint.color=if(isLight) 0x261E1914 else 0x22FFFFFF
        canvas.drawRect(0.375f,0.375f,artW-0.375f,artH-0.375f,strokePaint)
        canvas.restore()
        canvas.restore()

        // Delicate outer stamp outline so cream paper separates cleanly on Day mode.
        strokePaint.strokeWidth=0.75f
        strokePaint.color=if(isLight) 0x241E1914 else 0x22000000
        canvas.drawPath(stampPath,strokePaint)
        canvas.restore()
    }

    private fun drawDaySunriseArt(canvas:Canvas,w:Float,h:Float) {
        fillPaint.shader=LinearGradient(
            0f,0f,0f,h,
            intArrayOf(0xFF2B47C4.toInt(),0xFF5A78EE.toInt(),0xFF9AAEFC.toInt(),0xFFFFB08A.toInt(),0xFFFCE0D1.toInt(),0xFFFFF7F0.toInt()),
            floatArrayOf(0f,0.28f,0.50f,0.72f,0.90f,1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f,0f,w,h,fillPaint)
        fillPaint.shader=null
        val disc=DawnArt.stampDiscGeometry(w,h)
        DawnArt.drawDaySunDisc(canvas,disc.cx,disc.cy,disc.r)
    }
}

/** Daybound v7 hero card: perforated stamp with eclipse/sunrise + big thin count, followed by meta row & waited bar. */
class V7StampHeroCard(context:Context,event:Event,private val compact:Boolean=false):LinearLayout(context) {
    private fun dp(v:Float)=ReferenceUi.dp(context,v)
    private val isLight=ReferenceUi.theme==AppTheme.LIGHT
    private val stampFrame=V7StampFrameView(context,isLight).apply { tag="v7_stamp_card" }
    internal val stampRenderCount:Int get()=stampFrame.renderCount
    internal val hasCachedStamp:Boolean get()=stampFrame.hasCachedBitmap
    internal val cachedStampWidth:Int get()=stampFrame.cachedBitmapWidth
    internal val cachedStampHeight:Int get()=stampFrame.cachedBitmapHeight
    fun releaseArtwork() { stampFrame.releaseArtwork() }
    fun invalidateStamp() { stampFrame.prepareStamp() }
    private val kickerView:TextView
    private val numberView:AutoFitTextView
    private val unitView:TextView
    private val titleView:TextView
    private val dateView:TextView
    private val locationView:TextView
    private val barRow:LinearLayout
    private val progressView:V7ProgressBarView
    private val waitedView:TextView

    init {
        orientation=VERTICAL
        val stampH=dp(if(compact) 140f else 180f)
        stampFrame.minimumHeight=stampH

        val stampInner=FrameLayout(context).apply {
            clipChildren=false;clipToPadding=false
            val padH=dp(if(compact) 18f else 22f)
            val padV=dp(if(compact) 14f else 16f)
            setPadding(padH,padV,padH,padV)
        }
        val textPad=dp(4f)
        kickerView=ReferenceUi.text(context,"",12f,Color.argb(235,255,255,255)).apply {
            tag="v7_hero_kicker"
            isAllCaps=true;letterSpacing=0.16f;maxLines=1;ellipsize=TextUtils.TruncateAt.END
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            background=null
            setPadding(textPad,dp(2f),textPad,dp(2f))
            setShadowLayer(dp(2.5f).toFloat(),0f,dp(0.8f).toFloat(),if(isLight) Color.argb(64,16,24,64) else Color.argb(95,0,0,0))
        }
        stampInner.addView(kickerView,FrameLayout.LayoutParams(-1,-2,Gravity.TOP or Gravity.START))

        val countGroup=LinearLayout(context).apply {
            orientation=HORIZONTAL;gravity=Gravity.BOTTOM or Gravity.END;isBaselineAligned=false
            clipChildren=false;clipToPadding=false;background=null
        }
        val countInk=if(isLight) 0xFF1F2A55.toInt() else Color.WHITE
        val unitInk=if(isLight) Color.argb(224,0x1F,0x2A,0x55) else Color.argb(236,255,255,255)
        val countShadowColor=if(isLight) Color.argb(135,255,250,240) else Color.argb(95,0,0,0)
        val countShadowDy=if(isLight) 0f else dp(1f).toFloat()
        numberView=AutoFitTextView(context,maxSp=if(compact) 54f else 72f,minSp=22f).apply {
            tag="v7_hero_number";tightDigits=true
            setTextColor(countInk)
            typeface=if(isLight) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
            fontFeatureSettings="tnum"
            includeFontPadding=false;letterSpacing=-0.025f;maxLines=1;gravity=Gravity.END
            background=null
            setPadding(textPad,textPad,textPad,textPad)
            setShadowLayer(dp(3.5f).toFloat(),0f,countShadowDy,countShadowColor)
        }
        unitView=ReferenceUi.text(context,"",if(compact) 14f else 16f,unitInk).apply {
            tag="v7_hero_unit";typeface=DawnArt.lightTypeface;maxLines=1
            background=null
            setPadding(dp(2f),dp(2f),dp(2f),dp(2f))
            setShadowLayer(dp(3f).toFloat(),0f,countShadowDy,countShadowColor)
        }
        countGroup.addView(numberView,LayoutParams(-2,-2))
        countGroup.addView(unitView,LayoutParams(-2,-2).apply { topMargin=-dp(6f) })
        // Number on top, unit under it: a big count fits the disc better than side by side.
        countGroup.orientation=VERTICAL;countGroup.gravity=Gravity.CENTER_HORIZONTAL
        stampInner.addView(countGroup,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER_VERTICAL or Gravity.END))
        // Keep the count inside the sun/eclipse disc: same geometry V7StampFrameView paints with.
        stampFrame.addOnLayoutChangeListener { v,l,t,r,b,ol,ot,or2,ob ->
            if(r-l==or2-ol && b-t==ob-ot) return@addOnLayoutChangeListener
            val d=resources.displayMetrics.density
            val w=v.width/d;val h=v.height/d
            val sw=(kotlin.math.floor(w/10.0).toFloat()*10f).coerceIn(10f,w);val sh=(kotlin.math.floor(h/10.0).toFloat()*10f).coerceIn(10f,h)
            val inset=(sw*(9f/360f)).coerceIn(7.5f,10.5f)
            val disc=DawnArt.stampDiscGeometry(sw-inset*2f,sh-inset*2f)
            val cx=((w-sw)/2f+inset+disc.cx)*d;val cy=((h-sh)/2f+inset+disc.cy)*d
            val boxW=(disc.r*d*1.7f).toInt()
            countGroup.layoutParams=FrameLayout.LayoutParams(boxW,-2,Gravity.CENTER_VERTICAL or Gravity.START).apply {
                leftMargin=(cx-boxW/2f-stampInner.paddingLeft).toInt()
            }
            countGroup.translationY=cy-v.height/2f
        }
        stampFrame.addView(stampInner,FrameLayout.LayoutParams(-1,stampH))
        addView(stampFrame,LayoutParams(-1,stampH))

        val meta=LinearLayout(context).apply {
            orientation=VERTICAL
            setPadding(dp(2f),dp(if(compact) 12f else 15f),dp(2f),0)
        }
        val row1=LinearLayout(context).apply { orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
        titleView=ReferenceUi.text(context,"",if(compact) 16f else 20f,ReferenceUi.TEXT).apply {
            tag="v7_hero_title";typeface=DawnArt.semiboldTypeface
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2f).toFloat(),1f)
        }
        dateView=ReferenceUi.text(context,"",14f,ReferenceUi.MUTED).apply {
            tag="v7_hero_date";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        row1.addView(titleView,LayoutParams(0,-2,1f).apply { marginEnd=dp(12f) })
        row1.addView(dateView,LayoutParams(-2,-2))
        meta.addView(row1,LayoutParams(-1,-2))

        locationView=ReferenceUi.text(context,"",12f,ReferenceUi.MUTED).apply {
            tag="hero_location";maxLines=1;ellipsize=TextUtils.TruncateAt.END;visibility=GONE
        }
        meta.addView(locationView,LayoutParams(-1,-2).apply { topMargin=dp(4f) })

        barRow=LinearLayout(context).apply {
            orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(0,dp(10f),0,0)
        }
        progressView=V7ProgressBarView(context,isLight)
        waitedView=ReferenceUi.text(context,"",12f,ReferenceUi.MUTED).apply {
            tag="v7_hero_waited";maxLines=1
        }
        barRow.addView(progressView,LayoutParams(0,dp(2.5f).coerceAtLeast(2),1f).apply { marginEnd=dp(10f) })
        barRow.addView(waitedView,LayoutParams(-2,-2))
        meta.addView(barRow,LayoutParams(-1,-2))
        addView(meta,LayoutParams(-1,-2))
        bind(event)
    }

    fun bind(event:Event) {
        val occ=Countdown.occurrence(event)
        val days=Countdown.countedDays(event)
        val rawDays=Countdown.daysUntil(occ.date)
        val pct=(Countdown.progress(event)*100f).toInt().coerceIn(0,100)
        stampFrame.bind(event,Countdown.formatDate(occ.date))
        when {
            rawDays==0L -> {
                kickerView.text=if(compact) tr("Còn lại") else tr("Còn lại · gần nhất")
                numberView.maxSp=if(compact) 28f else 36f
                numberView.maxLines=2
                numberView.text=Countdown.todayWord(event)
                unitView.visibility=GONE
                barRow.visibility=GONE
            }
            occ.past && event.after==AfterPolicy.ZERO -> {
                kickerView.text=if(compact) tr("Đã đến hạn") else tr("Đã đến hạn · gần nhất")
                numberView.maxSp=if(compact) 54f else 72f
                numberView.maxLines=1
                numberView.text="0"
                unitView.text=Countdown.dayUnit(event,0)
                unitView.visibility=VISIBLE
                barRow.visibility=GONE
            }
            occ.past -> {
                val absDays=kotlin.math.abs(days)
                kickerView.text=if(compact) tr("Đã qua") else tr("Đã qua · gần nhất")
                numberView.maxSp=if(compact) 54f else 72f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Countdown.dayUnit(event,absDays)
                unitView.visibility=VISIBLE
                barRow.visibility=GONE
            }
            else -> {
                kickerView.text=if(compact) tr("Còn lại") else tr("Còn lại · gần nhất")
                numberView.maxSp=if(compact) 54f else 72f
                numberView.maxLines=1
                val autoClock=event.display==DisplayMode.AUTO && Countdown.inAutoClockWindow(event,occ=occ)
                val firstPart=if(autoClock) Countdown.components(event,seconds=false).firstOrNull() else null
                if(firstPart!=null && firstPart.unit==CountUnit.HOURS) {
                    numberView.text=firstPart.text
                    unitView.text=firstPart.label
                } else {
                    val absDays=kotlin.math.abs(days)
                    numberView.text=absDays.toString()
                    unitView.text=Countdown.dayUnit(event,absDays)
                }
                unitView.visibility=VISIBLE
                progressView.progress=Countdown.progress(event)
                waitedView.text=tr("Đã chờ %s%%",pct)
                barRow.visibility=VISIBLE
            }
        }
        numberView.requestLayout()
        titleView.text=event.title
        val meta=Countdown.metaLine(event)
        dateView.text=meta
        dateView.visibility=if(meta.isBlank()) GONE else VISIBLE
        bindHeroLocation(locationView,event,compact,32)
        contentDescription=Countdown.describeDays(event)
    }
}

/** Four-point coloured star positioned in the 30 dp left constellation gutter of a V7 upcoming row. */
class V7StarGlyphView(context:Context,private val starColor:Int,private val starXDp:Float):android.view.View(context) {
    private val starPath=Path()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.FILL;color=starColor }
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas:Canvas) {
        val d=resources.displayMetrics.density
        if(width<=0 || height<=0) return
        DawnArt.drawFourPointStar(canvas,starXDp*d,height/2f,5.5f*d,paint,starPath)
    }
}

/** Container for V7 upcoming rows that draws the single gradient constellation thread connecting every star. */
class V7UpcomingListLayout(context:Context,private val isLight:Boolean):LinearLayout(context) {
    private val d=resources.displayMetrics.density
    private val rowStars=LinkedHashMap<android.view.View,Float>()
    private val path=Path()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND
    }
    companion object {
        fun colors(light:Boolean)=if(light) intArrayOf(0xFF2F48D8.toInt(),0xFF8A5BE0.toInt(),0xFFFF7A5C.toInt(),0xFFE7A35C.toInt())
            else intArrayOf(0xFF3D5BFF.toInt(),0xFFB45BE0.toInt(),0xFFFF7A5C.toInt(),0xFFFFC9A8.toInt())
    }

    init {
        orientation=VERTICAL
        setWillNotDraw(false)
        clipChildren=false
        clipToPadding=false
    }

    fun registerRow(row:android.view.View,starXDp:Float) {
        rowStars[row]=starXDp
    }

    private val gradient=LinearGradient(0f,0f,0f,1f,colors(isLight),floatArrayOf(0f,.4f,.75f,1f),Shader.TileMode.CLAMP)
    private val transform=Matrix()

    override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
        super.onLayout(changed,l,t,r,b)
        path.rewind()
        var startY=0f
        var prevX=0f
        var prevY=0f
        for(i in 0 until childCount) {
            val child=getChildAt(i)
            val sxDp=rowStars[child] ?: continue
            if(child.visibility!=VISIBLE || child.height<=0) continue
            val px=sxDp*d
            val py=child.top+child.height/2f
            if(path.isEmpty) {
                startY=(py-24f*d).coerceAtLeast(0f)
                path.moveTo(px,startY)
                prevX=px
                prevY=startY
            }
            val midY=(prevY+py)/2f
            path.cubicTo(prevX,midY,px,midY,px,py)
            prevX=px
            prevY=py
        }
        if(path.isEmpty) return
        val endY=(prevY+26f*d).coerceAtMost(height.toFloat())
        path.cubicTo(prevX,prevY+12f*d,prevX+2f*d,endY-8f*d,prevX+2f*d,endY)
        transform.setScale(1f,(endY-startY).coerceAtLeast(1f))
        transform.postTranslate(0f,startY)
        gradient.setLocalMatrix(transform)
        paint.strokeWidth=1.1f*d
        paint.shader=gradient
        paint.alpha=204
    }

    override fun onDraw(canvas:Canvas) {
        if(!path.isEmpty) canvas.drawPath(path,paint)
    }
}

private fun bindHeroLocation(view:TextView,event:Event,compact:Boolean,maxLen:Int) {
    if(event.location.isNotBlank()) {
        view.text="📍 ${MapsLink.shortName(event.location,maxLen)}"
        view.visibility=android.view.View.VISIBLE
        if(!compact) {
            view.isClickable=true;view.isFocusable=true
            view.setOnClickListener { ReferenceUi.press(view);MapsLink.open(view.context,event.location) }
        }
    } else {
        view.visibility=android.view.View.GONE
        view.setOnClickListener(null);view.isClickable=false
    }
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

/** Leading badge used by custom rows (colour, icon, pattern) that are not [ReferenceRow]s. */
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
