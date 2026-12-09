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
    internal val titleView:TextView=ReferenceUi.text(context,"",ReferenceUi.TEXT_ROW,Color.WHITE).apply {
        tag=ReferenceUi.TAG_ROW_TITLE;maxLines=2;ellipsize=TextUtils.TruncateAt.END
        setLineSpacing(ReferenceUi.dp(context,2f).toFloat(),1f)
    }
    internal val subtitleView:TextView=ReferenceUi.text(context,"",ReferenceUi.TEXT_SUBTITLE,ReferenceUi.MUTED).apply {
        tag=ReferenceUi.TAG_ROW_SUBTITLE;maxLines=2;ellipsize=TextUtils.TruncateAt.END
        setLineSpacing(ReferenceUi.dp(context,2f).toFloat(),1f);visibility=GONE
    }
    private val pillView:TextView=ReferenceUi.text(context,"",ReferenceUi.TEXT_ROW,Color.WHITE).apply {
        maxLines=1;ellipsize=TextUtils.TruncateAt.END
        background=ReferenceUi.shape(context,Color.argb(36,255,255,255),17f) // translucent: stays visible on GROUP and ELEVATED cards in every theme
        setPadding(ReferenceUi.dp(context,12f),ReferenceUi.dp(context,6f),ReferenceUi.dp(context,12f),ReferenceUi.dp(context,6f))
        visibility=GONE
    }
    internal val checkView:TextView=ReferenceUi.text(context,"✓",ReferenceUi.TEXT_ROW,ReferenceUi.ACCENT,bold=true).apply {
        visibility=GONE
    }
    private val chevronView=ChevronView(context,if(ReferenceUi.theme==AppTheme.GLASS) ReferenceUi.MUTED else Color.rgb(108,108,114)).apply { visibility=GONE }
    private var ready=false

    var labelColor:Int=Color.WHITE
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
