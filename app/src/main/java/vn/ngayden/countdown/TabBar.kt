package vn.ngayden.countdown

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.LinearLayout

/** Q-181: one glass bar under every page. A light patch runs to the page you pick, its front edge ahead of its tail. */
@android.annotation.SuppressLint("ViewConstructor")
internal class TabBar(context:Context,behind:View,private val light:Boolean,onPick:(Int)->Unit):LinearLayout(context) {
    companion object {
        const val DAYS=0;const val TASKS=1;const val WIDGETS=2;const val SETTINGS=3
        const val HEIGHT=60f
        private class Page(val name:String,val icon:Int,val filled:Int)
        private val PAGES=listOf(
            Page("Sự kiện",R.drawable.ic_tab_days,R.drawable.ic_tab_days_on),Page("Việc",R.drawable.ic_tab_tasks,R.drawable.ic_tab_tasks_on),
            Page("Widget",R.drawable.ic_tab_widgets,R.drawable.ic_tab_widgets_on),Page("Cài đặt",R.drawable.ic_tab_settings,R.drawable.ic_tab_settings_on))
        val SIZE get()=PAGES.size
    }
    private val d=resources.displayMetrics.density
    private val inset=(6*d).toInt()
    private val patch=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=if(light) 0x1F1B2740 else 0x30FFFFFF }
    private val box=RectF()
    private var from=0f
    private var head=0f
    private var tail=0f
    private var run:ValueAnimator?=null
    private val lead=PathInterpolator(.16f,.84f,.24f,1f)
    private val follow=PathInterpolator(.5f,.1f,.2f,1f)
    private val tabs=PAGES.mapIndexed { i,page -> Tab(context,page).also { tab ->
        tab.setOnClickListener { onPick(i) }
        addView(tab,LayoutParams(0,-1,1f))
    } }
    /** A warm dot on a tab: something there is due. */
    fun mark(index:Int,on:Boolean) { tabs[index].let { if(it.dot!=on) { it.dot=on;it.invalidate() } } }

    init {
        tag="tab_bar";setWillNotDraw(false);setPadding(inset,inset,inset,inset)
        LiquidGlass.apply(this,HEIGHT/2,if(light) 0xC8FFFFFF.toInt() else 0xB82A2B36.toInt(),if(light) Color.WHITE else ReferenceUi.CONTROL,behind)
        for(tab in tabs) LiquidGlass.touch(this,tab)
    }

    fun select(index:Int,animate:Boolean) {
        run?.cancel()
        tabs.forEachIndexed { i,tab -> tab.isSelected=i==index }
        val start=tail;val on=tabs.map { it.on }
        fun pose(t:Float) {
            head=start+(index-start)*lead.getInterpolation(t);tail=start+(index-start)*follow.getInterpolation(t)
            tabs.forEachIndexed { i,tab -> tab.on=on[i]+((if(i==index) 1f else 0f)-on[i])*minOf(1f,t*1.8f);tab.invalidate() }
            invalidate()
        }
        if(!animate || ReferenceUi.duration()==0L) { pose(1f);return }
        run=ValueAnimator.ofFloat(0f,1f).apply { duration=380L;interpolator=null;addUpdateListener { pose(it.animatedFraction) };start() }
    }

    override fun onDraw(canvas:Canvas) {
        val wide=(width-2*inset)/SIZE.toFloat()
        box.set(inset+minOf(head,tail)*wide,inset.toFloat(),inset+(maxOf(head,tail)+1)*wide,height-inset.toFloat())
        canvas.drawRoundRect(box,box.height()/2,box.height()/2,patch)
    }

    /** Its text is only for screen readers; the finger sees the icon, filled in on the open page. */
    private inner class Tab(context:Context,page:Page):Button(context) {
        private val side=(25*d).toInt()
        private val color=if(light) ReferenceUi.TEXT else Color.WHITE
        private val icon=ReferenceUi.tintedLineDrawable(context,page.icon,color)
        private val filled=ReferenceUi.tintedLineDrawable(context,page.filled,color)
        private val warm=Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color=0xFFFF6B4A.toInt() }
        var on=0f
        var dot=false
        init {
            // No tooltip: Android shows it on a slow press and then drops the tap.
            text=tr(page.name);background=null;stateListAnimator=null;isAllCaps=false
            minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;setPadding(0,0,0,0)
        }
        override fun onDraw(canvas:Canvas) {
            val l=(width-side)/2;val t=(height-side)/2
            for((drawable,alpha) in listOf(icon to (1f-on)*.66f,filled to on)) {
                if(alpha<=0f || drawable==null) continue
                drawable.setBounds(l,t,l+side,t+side);drawable.alpha=(255*alpha).toInt();drawable.draw(canvas)
            }
            if(dot) canvas.drawCircle(l+side+1.5f*d,t+1.5f*d,3.2f*d,warm)
        }
    }
}
