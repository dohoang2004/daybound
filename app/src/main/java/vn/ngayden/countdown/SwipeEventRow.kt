package vn.ngayden.countdown

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.abs

/** A real swipe container: actions stay behind the row while its content follows the finger. */
class SwipeEventRow(
    context:Context,
    val foreground:View,
    actions:List<Action>,
    private val surfaceColor:Int=ReferenceUi.SURFACE,
    revealColor:Int=ReferenceUi.BACKGROUND,
    private val onOpen:(SwipeEventRow)->Unit={},
    /** A long press; without it the row shows the buttons of a swipe. */
    private val onHold:((SwipeEventRow)->Unit)?=null,
    private val onTap:()->Unit
):FrameLayout(context) {
    data class Action(val title:String,val icon:String,val color:Int,val action:()->Unit)
    private val density=resources.displayMetrics.density
    private fun dp(n:Int)=(n*density+.5f).toInt()
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private val actionBar=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL }
    private val actionCount=actions.size
    private val preferredWidth=dp(64)*actionCount
    private var downX=0f
    private var downY=0f
    private var initialOffset=0f
    private var dragging=false
    private var tracker:VelocityTracker?=null
    private var settling:ValueAnimator?=null
    var isRevealed=false
        private set

    init {
        setBackgroundColor(revealColor)
        clipChildren=true
        clipToPadding=true
        actions.forEach { action ->
            actionBar.addView(SwipeActionButton(context,action).apply {
                text=action.title
                contentDescription=action.title
                setOnClickListener { ReferenceUi.press(this);close(false);action.action() }
            },LinearLayout.LayoutParams(dp(64),-1))
        }
        actionBar.visibility=View.INVISIBLE
        actionBar.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(actionBar,LayoutParams(preferredWidth,-1,Gravity.END))
        foreground.setBackgroundColor(surfaceColor)
        foreground.isClickable=true
        foreground.setOnClickListener { if(isRevealed || foreground.translationX!=0f) close() else onTap() }
        foreground.setOnLongClickListener { if(onHold!=null) onHold(this) else reveal();true }
        addView(foreground,LayoutParams(-1,-1))
        minimumHeight=dp(64)
    }

    private val revealWidth:Float get()=actionBar.width.toFloat()
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val available=(MeasureSpec.getSize(widthMeasureSpec)*.72f).toInt()
        val cellWidth=if(actionCount>0) minOf(dp(64),available/actionCount) else 0
        actionBar.layoutParams.width=cellWidth*actionCount
        for(index in 0 until actionCount) actionBar.getChildAt(index).layoutParams.width=cellWidth
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
    private fun begin(event:MotionEvent) {
        settling?.cancel()
        downX=event.x;downY=event.y;initialOffset=foreground.translationX;dragging=false
        tracker?.recycle();tracker=VelocityTracker.obtain().apply { addMovement(event) }
    }
    override fun onInterceptTouchEvent(event:MotionEvent):Boolean {
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                begin(event)
                // Tapping the translated foreground closes it instead of opening the editor.
                if(isRevealed && event.x<width+foreground.translationX) return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx=event.x-downX;val dy=event.y-downY
                if(abs(dx)>slop && abs(dx)>abs(dy)*1.2f) {
                    dragging=true
                    onOpen(this)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    tracker?.addMovement(event)
                    // This MOVE cancels the child touch target. The parent next receives a later event.
                    offset((initialOffset+dx).coerceIn(-revealWidth,0f))
                    return true
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> { tracker?.recycle();tracker=null }
        }
        return false
    }
    override fun onTouchEvent(event:MotionEvent):Boolean {
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { begin(event);return true }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(event)
                val dx=event.x-downX
                if(!dragging && abs(dx)>slop && abs(dx)>abs(event.y-downY)*1.2f) {
                    dragging=true;onOpen(this);parent?.requestDisallowInterceptTouchEvent(true)
                }
                if(dragging) offset((initialOffset+dx).coerceIn(-revealWidth,0f))
                return true
            }
            MotionEvent.ACTION_UP -> {
                tracker?.addMovement(event);tracker?.computeCurrentVelocity(1000)
                val velocity=tracker?.xVelocity ?: 0f
                if(dragging) settle(when { velocity< -450*density -> true;velocity>450*density -> false;else -> -foreground.translationX>revealWidth*.4f })
                else { close();performClick() }
                finishGesture();return true
            }
            MotionEvent.ACTION_CANCEL -> { close();finishGesture();return true }
        }
        return super.onTouchEvent(event)
    }
    override fun performClick():Boolean { super.performClick();return true }
    private fun finishGesture() { dragging=false;tracker?.recycle();tracker=null;parent?.requestDisallowInterceptTouchEvent(false) }
    fun reveal(animated:Boolean=true) { onOpen(this);settle(true,animated) }
    fun close(animated:Boolean=true) { settle(false,animated) }
    private fun offset(value:Float) {
        foreground.translationX=value
        actionBar.visibility=if(value<0f) View.VISIBLE else View.INVISIBLE
        actionBar.importantForAccessibility=if(value<0f) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if(value==0f && surfaceColor==Color.TRANSPARENT) {
            foreground.background=null
        } else {
            val fill=if(surfaceColor==Color.TRANSPARENT) ReferenceUi.SURFACE else surfaceColor
            foreground.background=GradientDrawable().apply {
                setColor(fill)
                val r=if(value<0f) dp(22).toFloat() else 0f
                cornerRadii=floatArrayOf(0f,0f,r,r,r,r,0f,0f)
            }
        }
    }
    private fun settle(open:Boolean,animated:Boolean=true) {
        settling?.cancel();isRevealed=open
        val end=if(open) -revealWidth else 0f
        if(!animated || !ValueAnimator.areAnimatorsEnabled() || foreground.translationX==end) { offset(end);return }
        settling=ValueAnimator.ofFloat(foreground.translationX,end).apply {
            duration=260;interpolator=ReferenceUi.EASE_OUT
            addUpdateListener { offset(it.animatedValue as Float) };start()
        }
    }
    override fun onDetachedFromWindow() { settling?.cancel();tracker?.recycle();tracker=null;super.onDetachedFromWindow() }
}

/** Vector action glyphs avoid platform emoji rendering and retain standard Button accessibility. */
private class SwipeActionButton(context:Context,private val action:SwipeEventRow.Action):Button(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val path=Path()
    init { background=null;stateListAnimator=null;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;setPadding(0,0,0,0);isAllCaps=false }
    override fun onDraw(canvas:Canvas) {
        val d=resources.displayMetrics.density
        val cx=width/2f;val r=minOf(25*d,(height-20*d)/2f);val cy=(height-19*d)/2f
        paint.style=Paint.Style.FILL;paint.color=action.color
        canvas.drawRoundRect(cx-r,cy-r,cx+r,cy+r,11*d,11*d,paint)
        if(isPressed) { paint.color=Color.argb(45,255,255,255);canvas.drawRoundRect(cx-r,cy-r,cx+r,cy+r,11*d,11*d,paint) }
        canvas.save();canvas.translate(cx,cy);canvas.scale(r/25f,r/25f)
        paint.color=Color.WHITE;paint.style=Paint.Style.STROKE;paint.strokeWidth=2.4f;paint.strokeCap=Paint.Cap.ROUND;paint.strokeJoin=Paint.Join.ROUND
        when(action.icon) {
            "delete" -> {
                canvas.drawLine(-9f,-8f,9f,-8f,paint);canvas.drawRoundRect(-7f,-6f,7f,12f,2f,2f,paint)
                canvas.drawRoundRect(-4f,-12f,4f,-8f,1f,1f,paint)
                for(x in listOf(-3f,0f,3f)) canvas.drawLine(x,-2f,x,8f,paint)
            }
            "share" -> {
                path.reset();path.moveTo(-5f,-1f);path.lineTo(-10f,-1f);path.lineTo(-10f,12f);path.lineTo(10f,12f);path.lineTo(10f,-1f);path.lineTo(5f,-1f);canvas.drawPath(path,paint)
                canvas.drawLine(0f,5f,0f,-13f,paint);canvas.drawLine(-6f,-7f,0f,-13f,paint);canvas.drawLine(6f,-7f,0f,-13f,paint)
            }
            "clock" -> { canvas.drawCircle(0f,0f,11.5f,paint);canvas.drawLine(0f,0f,0f,-7f,paint);canvas.drawLine(0f,0f,5f,3f,paint) }
            "more" -> { paint.style=Paint.Style.FILL;for(x in listOf(-8f,0f,8f)) canvas.drawCircle(x,0f,2.3f,paint) }
            else -> {
                canvas.drawRoundRect(-11f,-9f,11f,-3f,1.5f,1.5f,paint);canvas.drawRoundRect(-9f,-1f,9f,12f,1.5f,1.5f,paint)
                if(action.icon=="restore") { canvas.drawLine(0f,8f,0f,1f,paint);canvas.drawLine(-3f,4f,0f,1f,paint);canvas.drawLine(3f,4f,0f,1f,paint) }
                else canvas.drawLine(-3f,3f,3f,3f,paint)
            }
        }
        canvas.restore()
        paint.style=Paint.Style.FILL;paint.color=Color.rgb(156,156,163);paint.textSize=12*d;paint.textAlign=Paint.Align.CENTER;paint.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        canvas.drawText(action.title,cx,height-3*d,paint)
    }
}
