package vn.ngayden.countdown

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * Q-216: a swipe to the left brings round buttons out of the right edge. The row itself stays where it is and its text
 * dissolves towards them, so it can always be read what is about to be changed.
 */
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
    data class Action(val title:String,val icon:String,val action:()->Unit)
    private companion object { const val CELL=52 }
    private val density=resources.displayMetrics.density
    private fun dp(n:Int)=(n*density+.5f).toInt()
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private val actionBar=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL }
    private val actionCount=actions.size
    private val buttons=ArrayList<SwipeActionButton>()
    private val fade=Paint().apply { xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN);shader=LinearGradient(0f,0f,1f,0f,Color.BLACK,Color.TRANSPARENT,Shader.TileMode.CLAMP) }
    private val place=Matrix()
    /** How far the buttons are out, in pixels from the right edge. */
    var shift=0f
        private set
    private var downX=0f
    private var downY=0f
    private var initialOffset=0f
    private var dragging=false
    private var tracker:VelocityTracker?=null
    private var settling:ValueAnimator?=null
    var isRevealed=false
        private set

    init {
        setBackgroundColor(if(surfaceColor==Color.TRANSPARENT) revealColor else surfaceColor)
        clipChildren=true
        clipToPadding=true
        foreground.isClickable=true
        foreground.setOnClickListener { if(isRevealed || shift!=0f) close() else onTap() }
        foreground.setOnLongClickListener { if(onHold!=null) onHold(this) else reveal();true }
        addView(foreground,LayoutParams(-1,-1))
        // What cannot be taken back stands outermost.
        actions.sortedBy { it.icon=="delete" }.forEach { action ->
            val button=SwipeActionButton(context,action).apply {
                text=action.title;contentDescription=action.title;tooltipText=action.title
                setOnClickListener { ReferenceUi.press(this);close(false);action.action() }
            }
            buttons.add(button);actionBar.addView(button,LinearLayout.LayoutParams(dp(CELL),-1))
        }
        actionBar.visibility=View.INVISIBLE
        actionBar.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(actionBar,LayoutParams(dp(CELL)*actionCount,-1,Gravity.END))
        minimumHeight=dp(64)
    }

    private val revealWidth:Float get()=actionBar.width+inset+dp(10).toFloat()
    /** The last circle ends where the text of the row ends; five of its dp are the air around it. */
    private val inset get()=(foreground.paddingRight-dp(5)).coerceAtLeast(0)
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val available=(MeasureSpec.getSize(widthMeasureSpec)*.72f).toInt()
        val cellWidth=if(actionCount>0) minOf(dp(CELL),available/actionCount) else 0
        actionBar.layoutParams.width=cellWidth*actionCount;(actionBar.layoutParams as LayoutParams).rightMargin=inset
        for(index in 0 until actionCount) actionBar.getChildAt(index).layoutParams.width=cellWidth
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
    private fun begin(event:MotionEvent) {
        settling?.cancel()
        downX=event.x;downY=event.y;initialOffset=shift;dragging=false
        tracker?.recycle();tracker=VelocityTracker.obtain().apply { addMovement(event) }
    }
    override fun onInterceptTouchEvent(event:MotionEvent):Boolean {
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                begin(event)
                // Tapping the row beside its open buttons closes them instead of opening the editor.
                if(isRevealed && event.x<width-shift) return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx=event.x-downX;val dy=event.y-downY
                if(abs(dx)>slop && abs(dx)>abs(dy)*1.2f) {
                    dragging=true
                    onOpen(this)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    tracker?.addMovement(event)
                    // This MOVE cancels the child touch target. The parent next receives a later event.
                    drag(initialOffset-dx)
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
                if(dragging) drag(initialOffset-dx)
                return true
            }
            MotionEvent.ACTION_UP -> {
                tracker?.addMovement(event);tracker?.computeCurrentVelocity(1000)
                val velocity=tracker?.xVelocity ?: 0f
                if(dragging) settle(when { velocity< -450*density -> true;velocity>450*density -> false;else -> shift>revealWidth*.4f })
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
    /** Past the last button it gives way a little, like everything that has an end. */
    private fun drag(to:Float) {
        val before=shift>revealWidth*.4f;val end=revealWidth
        offset(if(to<=end) to.coerceAtLeast(0f) else end+minOf((to-end)*.22f,dp(26).toFloat()))
        if((shift>end*.4f)!=before) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
    private fun offset(value:Float) {
        shift=value
        actionBar.visibility=if(value>0f) View.VISIBLE else View.INVISIBLE
        actionBar.importantForAccessibility=if(value>0f) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val cell=if(actionCount>0) actionBar.width.toFloat()/actionCount else 0f;val beyond=(value-revealWidth).coerceAtLeast(0f)
        if(cell>0f) buttons.forEachIndexed { i,button ->
            // One after the other from the edge inwards, each growing while the finger makes room for it.
            val nth=actionCount-1-i;val out=((value-nth*cell*.8f)/(cell*1.1f)).coerceIn(0f,1f);val grown=1f-(1f-out)*(1f-out)
            button.alpha=out;button.scaleX=.5f+.5f*grown;button.scaleY=button.scaleX
            button.translationX=(1f-grown)*cell*.35f-beyond*nth/actionCount
        }
        invalidate()
    }
    override fun drawChild(canvas:Canvas,child:View,drawingTime:Long):Boolean {
        if(child!==foreground || shift<=0f) return super.drawChild(canvas,child,drawingTime)
        val w=width.toFloat();val h=height.toFloat();val soft=minOf(dp(36).toFloat(),shift)
        val layer=canvas.saveLayer(0f,0f,w,h,null)
        val more=super.drawChild(canvas,child,drawingTime)
        place.setScale(soft,1f);place.postTranslate(w-shift-soft,0f);fade.shader.setLocalMatrix(place)
        canvas.drawRect(0f,0f,w,h,fade);canvas.restoreToCount(layer);return more
    }
    private fun settle(open:Boolean,animated:Boolean=true) {
        settling?.cancel();isRevealed=open
        val end=if(open) revealWidth else 0f
        if(!animated || !ValueAnimator.areAnimatorsEnabled() || shift==end) { offset(end);return }
        settling=ValueAnimator.ofFloat(shift,end).apply {
            duration=if(open) 340 else 240;interpolator=if(open) ReferenceUi.SPRING_OUT else ReferenceUi.EASE_OUT
            addUpdateListener { offset((it.animatedValue as Float).coerceAtLeast(0f)) };start()
        }
    }
    override fun onDetachedFromWindow() { settling?.cancel();tracker?.recycle();tracker=null;super.onDetachedFromWindow() }
}

/** Round, in the tone of the buttons at the top of the home screen; only deleting has a colour. The name is for screen readers and a long press. */
private class SwipeActionButton(context:Context,action:SwipeEventRow.Action):Button(context) {
    private val light=ReferenceUi.theme==AppTheme.LIGHT
    private val danger=action.icon=="delete"
    private val ink=if(!danger) ReferenceUi.TEXT else if(light) Color.rgb(208,40,30) else Color.rgb(255,105,92)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val sign=context.getDrawable(when(action.icon) {
        "delete" -> R.drawable.ic_line_trash;"share" -> R.drawable.ic_line_share;"clock" -> R.drawable.ic_line_clock
        "more" -> R.drawable.ic_line_more;"restore" -> R.drawable.ic_line_restore;else -> R.drawable.ic_line_archive
    })!!.mutate().apply { setTint(ink) }
    init { background=null;stateListAnimator=null;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;setPadding(0,0,0,0);isAllCaps=false }
    override fun drawableStateChanged() { super.drawableStateChanged();invalidate() }
    override fun onDraw(canvas:Canvas) {
        val d=resources.displayMetrics.density;val cx=width/2f;val cy=height/2f;val r=minOf(21*d,width/2f-3*d,height/2f-3*d)
        fun tone(alpha:Int)=(ink and 0xFFFFFF) or ((if(isPressed) alpha*2 else alpha) shl 24)
        paint.style=Paint.Style.FILL;paint.color=tone(if(danger) 38 else if(light) 18 else 30);canvas.drawCircle(cx,cy,r,paint)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=d*.8f;paint.color=tone(if(danger) 60 else 34);canvas.drawCircle(cx,cy,r-paint.strokeWidth/2f,paint)
        val s=(r*.5f).toInt();sign.setBounds((cx-s).toInt(),(cy-s).toInt(),(cx+s).toInt(),(cy+s).toInt());sign.draw(canvas)
    }
}
