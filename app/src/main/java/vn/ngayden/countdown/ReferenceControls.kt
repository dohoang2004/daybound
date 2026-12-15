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

class ReferenceRow(context:Context):LinearLayout(context) {
    private val badgeHost=FrameLayout(context).apply { visibility=GONE }
    internal val titleView:TextView=ReferenceUi.text(context,"",ReferenceUi.TEXT_ROW,ReferenceUi.TEXT).apply {
        tag=ReferenceUi.TAG_ROW_TITLE;maxLines=2;ellipsize=TextUtils.TruncateAt.END
        setLineSpacing(ReferenceUi.dp(context,2f).toFloat(),1f)
    }
    internal val subtitleView:TextView=ReferenceUi.text(context,"",ReferenceUi.TEXT_SUBTITLE,ReferenceUi.MUTED).apply {
        tag=ReferenceUi.TAG_ROW_SUBTITLE;maxLines=2;ellipsize=TextUtils.TruncateAt.END
        setLineSpacing(ReferenceUi.dp(context,2f).toFloat(),1f);visibility=GONE
    }
    private val pillView:TextView=ReferenceUi.text(context,"",ReferenceUi.TEXT_ROW,ReferenceUi.TEXT).apply {
        maxLines=1;ellipsize=TextUtils.TruncateAt.END
        background=ReferenceUi.shape(context,if(ReferenceUi.theme==AppTheme.LIGHT) Color.argb(18,0,0,0) else Color.argb(36,255,255,255),17f) // translucent: stays visible on GROUP and ELEVATED cards in every theme
        setPadding(ReferenceUi.dp(context,12f),ReferenceUi.dp(context,6f),ReferenceUi.dp(context,12f),ReferenceUi.dp(context,6f))
        visibility=GONE
    }
    internal val checkView:TextView=ReferenceUi.text(context,"✓",ReferenceUi.TEXT_ROW,ReferenceUi.ACCENT,bold=true).apply {
        visibility=GONE
    }
    private val chevronView=ChevronView(context,when(ReferenceUi.theme) { AppTheme.GLASS -> ReferenceUi.MUTED;AppTheme.LIGHT -> ReferenceUi.LINE_CHEVRON;else -> Color.rgb(108,108,114) }).apply { visibility=GONE }
    private var ready=false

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
        set(value) { field=value;checkView.setTextColor(value) }
    var checked:Boolean=false
        set(value) { field=value;isSelected=value;syncContent() }
    var leadingIcon:String=""
        set(value) {
            field=value
            badgeHost.removeAllViews()
            badgeHost.clipToOutline=false
            badgeHost.outlineProvider=android.view.ViewOutlineProvider.BACKGROUND
            if(value.isNotBlank()) {
                val size=ReferenceUi.dp(context,29f)
                badgeHost.layoutParams=(badgeHost.layoutParams as LayoutParams).apply { width=size;height=size }
                badgeHost.addView(BadgeView(context,value),FrameLayout.LayoutParams(size,size))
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
        val labels=LinearLayout(context).apply { orientation=VERTICAL }
        labels.addView(titleView,LayoutParams(-1,-2))
        labels.addView(subtitleView,LayoutParams(-1,-2).apply { topMargin=ReferenceUi.dp(context,3f) })
        addView(labels,LayoutParams(0,-2,1f))
        addView(pillView,LayoutParams(-2,-2).apply { marginStart=ReferenceUi.dp(context,12f) })
        addView(checkView,LayoutParams(-2,-2).apply { marginStart=ReferenceUi.dp(context,12f) })
        addView(chevronView,LayoutParams(ReferenceUi.dp(context,9f),ReferenceUi.dp(context,14f)).apply { marginStart=ReferenceUi.dp(context,12f) })
        ready=true
    }

    override fun setClickable(clickable:Boolean) {
        super.setClickable(clickable)
        if(!ready) return
        background=if(clickable) ReferenceUi.rowBackground() else null
        updateAccessories()
    }

    private fun syncContent() {
        val parts=rawText.toString().split("\n",limit=2)
        val label=parts[0]
        val value=parts.getOrElse(1) { "" }
        titleView.text=label
        val isCheck=value=="✓"
        val showSubtitle=value.isNotBlank() && !isCheck && !valuePill
        subtitleView.text=if(showSubtitle) value else ""
        subtitleView.visibility=if(showSubtitle) VISIBLE else GONE
        pillView.text=if(valuePill && value.isNotBlank()) value else ""
        pillView.visibility=if(valuePill && value.isNotBlank()) VISIBLE else GONE
        checkView.visibility=if(checked || isCheck) VISIBLE else GONE
        contentDescription=if(value.isBlank() || isCheck) label else "$label, $value"
        updateAccessories()
    }

    private fun updateAccessories() {
        if(!ready) return
        val isCheck=checked || rawText.toString().split("\n",limit=2).getOrElse(1) { "" }=="✓"
        chevronView.visibility=if(showChevron && isClickable && !valuePill && !isCheck) VISIBLE else GONE
    }
}
/** Flat settings/editor row with a bare 24 dp line icon on the left and optional value + chevron on the right. */
class LineRow(context:Context,title:String,value:String="",icon:Int=0,chevron:Boolean=true,titleColor:Int?=null):LinearLayout(context) {
    private val iconView=android.widget.ImageView(context).apply {
        scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility=GONE
    }
    internal val titleView:TextView=ReferenceUi.text(context,title,ReferenceUi.TEXT_ROW,titleColor ?: ReferenceUi.TEXT).apply {
        tag=ReferenceUi.TAG_ROW_TITLE;maxLines=2;ellipsize=TextUtils.TruncateAt.END
        setLineSpacing(ReferenceUi.dp(context,2f).toFloat(),1f)
    }
    internal val valueView:TextView=ReferenceUi.text(context,"",14f,ReferenceUi.LINE_MUTED).apply {
        tag=ReferenceUi.TAG_ROW_VALUE;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        visibility=GONE
    }
    private val chevronView=ChevronView(context,ReferenceUi.LINE_CHEVRON).apply { visibility=GONE }
    private var ready=false

    var showChevron:Boolean=chevron
        set(value) { field=value;updateAccessories() }
    var valuePill:Boolean=false
        set(value) { field=value;syncValue() }
    var value:String=value
        set(v) { field=v;syncValue() }
    val title:String get()=titleView.text.toString()

    init {
        orientation=HORIZONTAL
        gravity=Gravity.CENTER_VERTICAL
        val padH=ReferenceUi.dp(context,16f)
        val padV=ReferenceUi.dp(context,12f)
        setPadding(padH,padV,padH,padV)
        minimumHeight=ReferenceUi.dp(context,54f)
        if(icon!=0) {
            iconView.setImageDrawable(ReferenceUi.tintedLineDrawable(context,icon,ReferenceUi.LINE_ICON))
            iconView.visibility=VISIBLE
        }
        val iconSize=ReferenceUi.dp(context,24f)
        addView(iconView,LayoutParams(iconSize,iconSize).apply { marginEnd=ReferenceUi.dp(context,14f) })
        addView(titleView,LayoutParams(0,-2,1f))
        addView(valueView,LayoutParams(-2,-2).apply { marginStart=ReferenceUi.dp(context,10f) })
        addView(chevronView,LayoutParams(ReferenceUi.dp(context,8f),ReferenceUi.dp(context,13f)).apply { marginStart=ReferenceUi.dp(context,8f) })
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
        val v=value
        valueView.text=v
        valueView.visibility=if(v.isBlank()) GONE else VISIBLE
        if(valuePill) {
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
        chevronView.visibility=if(showChevron && isClickable && !valuePill) VISIBLE else GONE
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
            val tightH=(tightBounds.height()+padV*2).coerceAtLeast(1)
            val tightW=if(MeasureSpec.getMode(widthMeasureSpec)==MeasureSpec.EXACTLY) measuredWidth
                else (kotlin.math.ceil(paint.measureText(s).toDouble()).toInt()+paddingLeft+paddingRight)
            setMeasuredDimension(tightW,tightH)
        }
    }
    override fun onDraw(canvas:Canvas) {
        val s=text?.toString().orEmpty()
        if(isTightDigitMode(s)) {
            paint.getTextBounds(s,0,s.length,tightBounds)
            val padV=2f*resources.displayMetrics.density
            paint.color=currentTextColor
            val drawX=paddingLeft.toFloat()-minOf(0,tightBounds.left)
            val drawY=padV-tightBounds.top.toFloat()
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
        captionView=ReferenceUi.text(context,"",10.5f,ReferenceUi.SHEET_SUB).apply {
            isAllCaps=true;letterSpacing=0.15f;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        inner.addView(captionView,LinearLayout.LayoutParams(-1,-2))
        numberView=AutoFitTextView(context,maxSp=if(compact) 96f else 150f,minSp=22f).apply {
            tag="calendar_sheet_number";tightDigits=true
            setTextColor(ReferenceUi.SHEET_RED);typeface=ReferenceUi.NUM_TYPEFACE
            includeFontPadding=false;letterSpacing=-0.02f;maxLines=1
        }
        unitView=ReferenceUi.text(context,"",if(compact) 16f else 17f,ReferenceUi.SHEET_INK).apply {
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
        titleView=ReferenceUi.text(context,"",if(compact) 15f else 16f,ReferenceUi.SHEET_INK,bold=true).apply {
            tag="calendar_sheet_title";maxLines=2;ellipsize=TextUtils.TruncateAt.END
            setLineSpacing(dp(2f).toFloat(),1f)
        }
        dateView=ReferenceUi.text(context,"",if(compact) 13f else 14f,ReferenceUi.SHEET_SUB).apply {
            tag="calendar_sheet_date";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        footer.addView(titleView,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(10f) })
        footer.addView(dateView,LinearLayout.LayoutParams(-2,-2))
        inner.addView(footer,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(if(compact) 8f else 10f) })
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
                numberView.text=tr(event.todayMessage.ifBlank { "Hôm nay" })
                unitView.visibility=GONE
            }
            occ.past && event.after==AfterPolicy.ZERO -> {
                captionView.text=if(compact) tr("Đã đến hạn") else tr("Đã đến hạn · gần nhất")
                numberView.maxSp=if(compact) 96f else 150f
                numberView.maxLines=1
                numberView.text="0"
                unitView.text=Lang.unit(CountUnit.DAYS,0).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
            occ.past -> {
                val absDays=kotlin.math.abs(days)
                captionView.text=if(compact) tr("Đã qua") else tr("Đã qua · gần nhất")
                numberView.maxSp=if(compact) 96f else 150f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Lang.unit(CountUnit.DAYS,absDays).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
            else -> {
                val absDays=kotlin.math.abs(days)
                captionView.text=if(compact) tr("Còn lại") else tr("Còn lại · gần nhất")
                numberView.maxSp=if(compact) 96f else 150f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Lang.unit(CountUnit.DAYS,absDays).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
        }
        numberView.requestLayout()
        titleView.text=event.title
        val meta=if(event.showDate) Countdown.shortDate(event) else Countdown.shortRepeatLabel(event)
        dateView.text=meta
        dateView.visibility=if(meta.isBlank()) GONE else VISIBLE
        contentDescription=Countdown.describe(event)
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
        captionView=ReferenceUi.text(context,"",10.5f,Color.argb(180,0xFF,0xE9,0xD6)).apply {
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
        unitView=ReferenceUi.text(context,"",if(compact) 14f else 15f,DawnArt.STAR_CREAM).apply {
            tag="dawn_sky_unit";typeface=DawnArt.lightTypeface;letterSpacing=0.22f
            maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        numGroup.addView(numberView,LinearLayout.LayoutParams(-2,-2))
        numGroup.addView(unitView,LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(6f);bottomMargin=dp(4f) })
        bottomBar.addView(numGroup,LinearLayout.LayoutParams(-2,-2))

        val rightInfo=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;gravity=Gravity.END }
        titleView=ReferenceUi.text(context,"",if(compact) 15.5f else 17f,DawnArt.STAR_CREAM).apply {
            tag="dawn_sky_title";typeface=DawnArt.semiboldTypeface;gravity=Gravity.END
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2f).toFloat(),1f)
        }
        dateView=ReferenceUi.text(context,"",if(compact) 12f else 13f,Color.argb(216,0xFF,0xF4,0xEA)).apply {
            tag="dawn_sky_date";gravity=Gravity.END;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        rightInfo.addView(titleView,LinearLayout.LayoutParams(-1,-2))
        rightInfo.addView(dateView,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(3f) })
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
                numberView.text=tr(event.todayMessage.ifBlank { "Hôm nay" })
                unitView.visibility=GONE
            }
            occ.past && event.after==AfterPolicy.ZERO -> {
                captionView.text=if(compact) tr("Đã đến hạn") else tr("Đã đến hạn · gần nhất")
                percentView.visibility=GONE
                numberView.maxSp=if(compact) 82f else 112f
                numberView.maxLines=1
                numberView.text="0"
                unitView.text=Lang.unit(CountUnit.DAYS,0).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
            occ.past -> {
                val absDays=kotlin.math.abs(days)
                captionView.text=if(compact) tr("Đã qua") else tr("Đã qua · gần nhất")
                percentView.visibility=GONE
                numberView.maxSp=if(compact) 82f else 112f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Lang.unit(CountUnit.DAYS,absDays).uppercase(Lang.locale)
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
                unitView.text=Lang.unit(CountUnit.DAYS,absDays).uppercase(Lang.locale)
                unitView.visibility=VISIBLE
            }
        }
        numberView.requestLayout()
        titleView.text=event.title
        val meta=if(event.showDate) Countdown.shortDate(event) else Countdown.shortRepeatLabel(event)
        dateView.text=meta
        dateView.visibility=if(meta.isBlank()) GONE else VISIBLE
        contentDescription=Countdown.describe(event)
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
        val sub=if(event.showDate) Countdown.shortDate(event) else Countdown.shortRepeatLabel(event)
        if(sub.isNotBlank()) {
            left.addView(ReferenceUi.text(context,sub,12f,Color.argb(140,0xFF,0xE9,0xD6)).apply {
                maxLines=1;ellipsize=TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(2f) })
        }
        row.addView(left,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(12f) })

        val right=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM or Gravity.END;isBaselineAligned=false;minimumWidth=dp(76f) }
        val numText:String;val unitText:String;val numSp:Float
        when {
            rawDays==0L -> { numText=tr(event.todayMessage.ifBlank { "Hôm nay" });unitText="";numSp=15f }
            occ.past && event.after==AfterPolicy.ZERO -> { numText="0";unitText=tr("Đã đến hạn");numSp=28f }
            occ.past -> { numText=absDays.toString();unitText="${Lang.unit(CountUnit.DAYS,absDays)} ${tr("đã qua")}";numSp=28f }
            else -> { numText=absDays.toString();unitText=Lang.unit(CountUnit.DAYS,absDays);numSp=28f }
        }
        right.addView(ReferenceUi.text(context,numText,numSp,accentColor).apply {
            typeface=ReferenceUi.NUM_TYPEFACE;fontFeatureSettings="tnum";maxLines=1;gravity=Gravity.END
        })
        if(unitText.isNotBlank()) {
            right.addView(ReferenceUi.text(context,unitText,11f,Color.argb(140,0xFF,0xE9,0xD6)).apply {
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
        kickerView=ReferenceUi.text(context,"",10.5f,subColor).apply {
            isAllCaps=true;letterSpacing=0.14f;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        unitView=ReferenceUi.text(context,"",if(compact) 11.5f else 12.5f,subColor).apply {
            tag="magazine_hero_unit";typeface=Typeface.create(ReferenceUi.SERIF_NORMAL,Typeface.ITALIC);textSize=if(compact) 14f else 17f;maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        titleView=ReferenceUi.text(context,"",if(compact) 20f else 26f,ink).apply {
            tag="magazine_hero_title";typeface=ReferenceUi.SERIF_NORMAL
            maxLines=2;ellipsize=TextUtils.TruncateAt.END;setLineSpacing(dp(2f).toFloat(),1f)
        }
        dateView=ReferenceUi.text(context,"",if(compact) 12f else 13f,dateColor).apply {
            tag="magazine_hero_date";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        right.addView(kickerView,LayoutParams(-1,-2))
        right.addView(unitView,LayoutParams(-1,-2).apply { topMargin=dp(2f) })
        right.addView(titleView,LayoutParams(-1,-2).apply { topMargin=dp(5f) })
        right.addView(dateView,LayoutParams(-1,-2).apply { topMargin=dp(6f) })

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
                numberView.text=tr(event.todayMessage.ifBlank { "Hôm nay" })
                unitView.visibility=GONE
            }
            occ.past && event.after==AfterPolicy.ZERO -> {
                bodyRow.orientation=HORIZONTAL
                (bodyRow.getChildAt(1).layoutParams as LayoutParams).apply { width=0;weight=1f;marginStart=dp(14f);topMargin=0 }
                kickerView.visibility=VISIBLE;kickerView.text=tr("Đã đến hạn")
                numberView.maxSp=if(compact) 84f else 140f
                numberView.maxLines=1
                numberView.text="0"
                unitView.text=Lang.unit(CountUnit.DAYS,0)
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
                unitView.text=Lang.unit(CountUnit.DAYS,absDays)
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
                unitView.text=tr("ngày nữa",absDays)
                unitView.visibility=VISIBLE
            }
        }
        numberView.requestLayout()
        titleView.text=event.title
        val meta=if(event.showDate) Countdown.shortDate(event) else Countdown.shortRepeatLabel(event)
        dateView.text=meta
        dateView.visibility=if(meta.isBlank()) GONE else VISIBLE
        contentDescription=Countdown.describe(event)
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
        val pad=dp(if(compact) 16f else 18f)
        setPadding(pad,pad,pad,dp(if(compact) 14f else 16f))

        val header=LinearLayout(context).apply { orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL }
        titleView=ReferenceUi.text(context,"",if(compact) 15.5f else 17f,ReferenceUi.TEXT,bold=true).apply {
            tag="dots_hero_title";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        dateView=ReferenceUi.text(context,"",12.5f,ReferenceUi.MUTED).apply {
            tag="dots_hero_date";maxLines=1;ellipsize=TextUtils.TruncateAt.END
        }
        header.addView(titleView,LayoutParams(0,-2,1f).apply { marginEnd=dp(10f) })
        header.addView(dateView,LayoutParams(-2,-2))
        addView(header,LayoutParams(-1,-2))

        gridView=DotGridView(context,compact).apply {
            tag="dots_hero_grid";passedColor=this@DotsHeroCard.passedColor;glowOnDark=!isLight
        }
        addView(gridView,LayoutParams(-1,-2).apply { topMargin=dp(if(compact) 12f else 16f) })

        overflowView=ReferenceUi.text(context,"",11f,ReferenceUi.MUTED).apply {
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
        legendView=ReferenceUi.text(context,"",11.5f,ReferenceUi.MUTED).apply {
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
        val meta=if(event.showDate) Countdown.shortDate(event) else Countdown.shortRepeatLabel(event)
        dateView.text=meta
        dateView.visibility=if(meta.isBlank()) GONE else VISIBLE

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
                numberView.text=tr(event.todayMessage.ifBlank { "Hôm nay" })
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
                unitView.text="${Lang.unit(CountUnit.DAYS,absDays)} ${tr("đã qua")}"
                unitView.visibility=VISIBLE
            }
            else -> {
                val absDays=kotlin.math.abs(days)
                numberView.maxSp=if(compact) 44f else 56f
                numberView.maxLines=1
                numberView.text=absDays.toString()
                unitView.text=Lang.unit(CountUnit.DAYS,absDays)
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
        contentDescription=Countdown.describe(event)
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
    private val gearPath=Path()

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
        when(event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> animate().scaleX(.94f).scaleY(.94f).setDuration(if(android.animation.ValueAnimator.areAnimatorsEnabled()) 90 else 0).start()
            android.view.MotionEvent.ACTION_UP,android.view.MotionEvent.ACTION_CANCEL -> animate().scaleX(1f).scaleY(1f).setDuration(if(android.animation.ValueAnimator.areAnimatorsEnabled()) 140 else 0).start()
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
            "⚙" -> {
                iconPaint.style=Paint.Style.STROKE;iconPaint.strokeCap=Paint.Cap.ROUND;iconPaint.strokeJoin=Paint.Join.ROUND
                iconPaint.strokeWidth=r*0.11f;iconPaint.color=iconColor
                drawGear(canvas,cx,cy,r)
            }
            "✓","×","‹" -> { iconPaint.color=iconColor;Glyphs.line(canvas,glyph,cx,cy,r*1.05f,iconPaint) }
            else -> {
                textPaint.color=iconColor;textPaint.textSize=r*1.15f
                canvas.drawText(glyph,cx,cy-(textPaint.ascent()+textPaint.descent())/2f,textPaint)
            }
        }
    }

    private fun drawGear(canvas:Canvas,cx:Float,cy:Float,r:Float) {
        gearPath.reset()
        val teeth=8;val outerR=r*0.57f;val innerR=r*0.44f
        val step=(Math.PI*2.0)/teeth;val halfTooth=step*0.16;val halfRamp=step*0.28
        for(i in 0 until teeth) {
            val a=i*step-Math.PI/2.0
            val p0x=cx+(innerR*kotlin.math.cos(a-halfRamp)).toFloat();val p0y=cy+(innerR*kotlin.math.sin(a-halfRamp)).toFloat()
            val p1x=cx+(outerR*kotlin.math.cos(a-halfTooth)).toFloat();val p1y=cy+(outerR*kotlin.math.sin(a-halfTooth)).toFloat()
            val p2x=cx+(outerR*kotlin.math.cos(a+halfTooth)).toFloat();val p2y=cy+(outerR*kotlin.math.sin(a+halfTooth)).toFloat()
            val p3x=cx+(innerR*kotlin.math.cos(a+halfRamp)).toFloat();val p3y=cy+(innerR*kotlin.math.sin(a+halfRamp)).toFloat()
            if(i==0) gearPath.moveTo(p0x,p0y) else gearPath.lineTo(p0x,p0y)
            gearPath.lineTo(p1x,p1y);gearPath.lineTo(p2x,p2y);gearPath.lineTo(p3x,p3y)
        }
        gearPath.close()
        canvas.drawPath(gearPath,iconPaint)
        canvas.drawCircle(cx,cy,r*0.16f,iconPaint)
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
