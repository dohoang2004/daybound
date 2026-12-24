package vn.ngayden.countdown

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.roundToInt

/** Q-185: what a row holds, folded away under it. While it opens only its height changes, so nothing inside is measured or drawn again. */
internal class Fold(context:Context,inset:Float,tail:Float=8f):ViewGroup(context) {
    val body=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;setPadding(ReferenceUi.dp(context,inset),0,0,ReferenceUi.dp(context,tail)) }
    /** 0 folded away, 1 open. */
    var part=0f
        set(value) {
            if(field==value) return
            field=value;visibility=if(value==0f) GONE else VISIBLE
            body.alpha=((value-.15f)/.85f).coerceIn(0f,1f);requestLayout()
        }
    init { tag="fold";visibility=GONE;addView(body) }
    fun height(width:Int):Int { body.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),0);return body.measuredHeight }
    /** Measures and places the body before it is ever shown; without the placing, Android would measure it all again. */
    fun ready(width:Int) { height(width);body.layout(0,0,body.measuredWidth,body.measuredHeight) }
    /** Open, it grows and shrinks to what is put into it later (weather switched on, a calendar chosen) instead of jumping there (BUG-98). */
    var glides=false
    private var natural=0
    private var now=0
    private var glide:ValueAnimator?=null
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
        val w=MeasureSpec.getSize(widthMeasureSpec);val full=height(w)
        if(part<1f || !glides) { glide?.cancel();glide=null;natural=full;setMeasuredDimension(w,(full*part).roundToInt());return }
        if(natural!=full) {
            val from=if(glide!=null) now else natural;natural=full;glide?.cancel();glide=null
            if(from>0 && isLaidOut && isShown && ReferenceUi.duration()>0L) {
                now=from
                glide=ValueAnimator.ofInt(from,full).apply {
                    duration=300L;interpolator=Folds.CURVE
                    addUpdateListener { if(glide===it) { now=it.animatedValue as Int;body.alpha=.4f+.6f*it.animatedFraction;requestLayout() } }
                    addListener(object:AnimatorListenerAdapter() { override fun onAnimationEnd(animation:Animator) { if(glide===animation) { glide=null;body.alpha=1f;requestLayout() } } })
                    start()
                }
            }
        }
        setMeasuredDimension(w,if(glide!=null) now else full)
    }
    override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) { body.layout(0,0,body.measuredWidth,body.measuredHeight) }
    companion object { fun holds(view:View)=generateSequence(view.parent) { it.parent }.any { it is Fold } }
}

/**
 * Rows that come and go with a choice made elsewhere on the page (BUG-98): all of them fold together, in one movement, instead of
 * popping in and out under the finger. [set] says what should be there; [settle] moves everything to it.
 */
internal class Shells {
    private class Shell(val view:View,val fold:Fold) { var shown=true }
    private val shells=LinkedHashMap<View,Shell>()
    private var run:ValueAnimator?=null
    /** Puts [view], with the line above it when [line], into a fold of its own at the same place. */
    fun wrap(view:View,line:Boolean=true) {
        val home=view.parent as LinearLayout;val at=home.indexOfChild(view)-(if(line) 1 else 0);val fold=Fold(view.context,0f,0f)
        val parts=(at..home.indexOfChild(view)).map(home::getChildAt)
        for(part in parts) { val lp=part.layoutParams;home.removeView(part);fold.body.addView(part,lp) }
        home.addView(fold,at,LinearLayout.LayoutParams(-1,-2));fold.part=1f;shells[view]=Shell(view,fold)
    }
    /** A fold that is already in its place. */
    fun own(view:View,fold:Fold) { fold.part=1f;shells[view]=Shell(view,fold) }
    fun set(view:View,show:Boolean) { shells.getValue(view).let { it.shown=show;if(show) view.visibility=View.VISIBLE } }
    fun stop() { run?.cancel();run=null }
    fun settle(animate:Boolean) {
        val moving=shells.values.filter { it.fold.part!=(if(it.shown) 1f else 0f) }
        fun done() { for(shell in shells.values) { shell.fold.part=if(shell.shown) 1f else 0f;if(!shell.shown) shell.view.visibility=View.GONE } }
        stop();if(!animate || moving.isEmpty() || ReferenceUi.duration()==0L) { done();return }
        val from=moving.map { it.fold.part };for(shell in moving) shell.fold.body.setLayerType(View.LAYER_TYPE_HARDWARE,null)
        run=ValueAnimator.ofFloat(0f,1f).apply {
            duration=320L;interpolator=Folds.CURVE
            addUpdateListener { val t=it.animatedValue as Float;moving.forEachIndexed { i,shell -> shell.fold.part=from[i]+((if(shell.shown) 1f else 0f)-from[i])*t } }
            addListener(object:AnimatorListenerAdapter() {
                private var cancelled=false
                override fun onAnimationCancel(animation:Animator) { cancelled=true }
                override fun onAnimationEnd(animation:Animator) { for(shell in moving) shell.fold.body.setLayerType(View.LAYER_TYPE_NONE,null);if(!cancelled) { run=null;done() } }
            })
            start()
        }
    }
}

/** The rows of one page that open in place, one at a time. */
internal class Folds(private val onOpen:(String)->Unit={}) {
    private class Door(val key:String,val row:LineRow,val fold:Fold,val keep:Boolean,val fill:(LinearLayout)->Unit) { var full=false }
    private val doors=ArrayList<Door>()
    private var run:ValueAnimator?=null
    var open="";private set
    internal companion object { val CURVE=PathInterpolator(.32f,.72f,0f,1f) } // the curve of the sheets

    /** Puts the row's content under it, inside the same card. It is made anew each time it opens, unless [keep]. */
    fun add(key:String,row:LineRow,inset:Float=38f,keep:Boolean=false,fill:(LinearLayout)->Unit) {
        val group=row.parent as LinearLayout;val door=Door(key,row,Fold(row.context,inset).apply { glides=true },keep,fill)
        group.addView(door.fold,group.indexOfChild(row)+1,LinearLayout.LayoutParams(-1,-2));doors+=door
        row.setOnClickListener { ReferenceUi.press(row);show(if(open==key) "" else key,true) }
        tell(door,false)
    }
    private fun fill(door:Door) { if(!door.full) { door.full=true;door.fold.body.removeAllViews();door.fill(door.fold.body) } }
    /** What the rows hold may have changed elsewhere: [key] alone, or all that are not kept. */
    fun again(key:String="") { for(door in doors) if(if(key.isEmpty()) !door.keep else door.key==key) { door.full=false;if(door.key==open) fill(door) } }
    private fun tell(door:Door,on:Boolean) { if(Build.VERSION.SDK_INT>=30) door.row.stateDescription=tr(if(on) "Đang mở" else "Đang gập") }

    /** Fills the folds while nobody waits for them, one per idle moment, so the first tap has nothing left to build. */
    fun warm(page:View) {
        page.postDelayed({ android.os.Looper.myQueue().addIdleHandler {
            val next=if(page.isAttachedToWindow) doors.find { !it.full } else null
            if(next!=null && open.isEmpty()) { fill(next);if(next.row.width>0) next.fold.ready(next.row.width);warm(page) }
            false
        } },if(doors.none { it.full }) 700L else 120L)
    }

    fun show(key:String,animate:Boolean) {
        val next=doors.find { it.key==key };val from=doors.map { it.fold.part }
        val held=next ?: doors.find { it.key==open }
        next?.let(::fill);for(door in doors) if(door!==next && !door.keep) door.full=false // stale by the next time
        open=if(next==null) "" else key;onOpen(open);run?.cancel();run=null
        doors.forEach { it.row.setChevronRotation(if(it===next) 90f else 0f,animate);tell(it,it===next) }
        fun pose(t:Float) = doors.forEachIndexed { i,door -> door.fold.part=from[i]+((if(door===next) 1f else 0f)-from[i])*t }
        val scroll=held?.let { h -> generateSequence(h.row.parent) { it.parent }.firstOrNull { it is ScrollView } as? ScrollView }
        if(!animate || ReferenceUi.duration()==0L || scroll==null || held.row.width==0) { pose(1f);return }
        // The tapped row stays under the finger, unless what it opens needs the room above it.
        val page=scroll.getChildAt(0) as ViewGroup;val box=Rect()
        fun top():Int { box.set(0,0,0,0);page.offsetDescendantRectToMyCoords(held.row,box);return box.top }
        val start=top()-scroll.scrollY
        val need=if(next==null) 0 else next.row.height+next.fold.height(next.row.width)
        val end=if(next==null) start else minOf(start,maxOf(ReferenceUi.dp(scroll.context,14f),scroll.height-page.paddingBottom-need))
        var at=start
        val follow=View.OnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> scroll.scrollTo(0,top()-at) }
        page.addOnLayoutChangeListener(follow)
        val moving=doors.filter { it===next || it.fold.part>0f }
        for(door in moving) door.fold.body.setLayerType(View.LAYER_TYPE_HARDWARE,null)
        run=ValueAnimator.ofFloat(0f,1f).apply {
            duration=400L;interpolator=CURVE
            addUpdateListener { val t=it.animatedValue as Float;at=(start+(end-start)*t).roundToInt();pose(t);page.invalidate() }
            addListener(object:AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation:Animator) {
                    for(door in moving) door.fold.body.setLayerType(View.LAYER_TYPE_NONE,null)
                    if(run===animation) run=null
                    page.post { page.removeOnLayoutChangeListener(follow) } // the last step is still to be laid out
                }
            })
            start()
        }
    }
}
