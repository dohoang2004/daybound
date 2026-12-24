package vn.ngayden.countdown

import android.app.Activity
import android.app.Dialog
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Q-210: the first minute of someone new. One question, one real day, then the widget the app is about. Phones that had the app before never see it. */
object Welcome {
    /** Tests open the app hundreds of times on an empty phone. */
    var on=true
    private const val STEP="welcome"
    private fun prefs(context:Context)=context.applicationContext.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
    private fun step(context:Context,to:String) { prefs(context).edit().putString(STEP,to).apply() }
    private val keys=listOf("tet_am","birthday","exam","trip","anniversary")

    /** What the picked line becomes. Only Tết is complete by itself; the others go through the form. */
    internal fun event(blank:Event,key:String,today:LocalDate=LocalDate.now()):Event=QuickPicks.applyTo(blank,QuickPicks.all.first { it.key==key },today).let {
        if(key=="anniversary") it.copy(title=tr("Bên nhau"),date=today,after=AfterPolicy.FIRST_DAY) else it
    }
    /** Asks at the right moment; true when a sheet came up. */
    fun next(activity:Activity,store:EventStore,saved:()->Unit):Boolean {
        if(!on || activity.isFinishing || activity.isDestroyed) return false
        return when(prefs(activity).getString(STEP,"")) {
            "new" -> { ask(activity,store,saved);true }
            "picked" -> if(store.placeholder()) false else { step(activity,"done");offerWidget(activity) }
            else -> false
        }
    }
    /** Q-212: the first page is a launch poster: the sky of the app, one real stamp with a real number, four more to pick from. */
    private fun ask(activity:Activity,store:EventStore,saved:()->Unit) {
        step(activity,"picked")
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        val today=LocalDate.now();val light=ReferenceUi.theme==AppTheme.LIGHT
        val metrics=activity.resources.displayMetrics;val wide=metrics.widthPixels/metrics.density;val high=metrics.heightPixels/metrics.density
        val dialog=Dialog(activity,android.R.style.Theme_Translucent_NoTitleBar)
        val page=FrameLayout(activity).apply { tag="welcome_page";setBackgroundColor(ReferenceUi.BACKGROUND);isClickable=true }
        fun leave(then:()->Unit) {
            then()
            if(ReferenceUi.duration()==0L) dialog.dismiss()
            else page.animate().withLayer().alpha(0f).setDuration(ReferenceUi.duration()).withEndAction { if(!activity.isDestroyed && dialog.isShowing) dialog.dismiss() }.start()
        }
        fun form(event:Event?) = activity.startActivity(Intent(activity,EventEditorActivity::class.java).apply { if(event!=null) putExtra("prefill_event",EventCodec.encode(event).toString()) })
        fun pick(key:String) = leave { val event=event(store.newEvent(),key,today);if(key=="tet_am") { store.save(event);saved() } else form(event) }

        // The words begin under the eclipse; a short screen moves it up instead of letting them meet.
        val heroW=minOf(wide-40f,420f);val heroH=heroW*.4f;val side=minOf((wide-76f)/4f,96f)
        val under=wide*.9f;val words=300f+200f*(activity.resources.configuration.fontScale-1f).coerceAtLeast(0f)
        val top=minOf(under,maxOf(high*.2f,high-words-heroH-side))
        val column=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(20f),dp(top),dp(20f),dp(8f)) }
        column.addView(ReferenceUi.text(activity,tr("Bạn đang chờ ngày nào?"),minOf(32f,(wide-40f)*.081f),ReferenceUi.TEXT,bold=true).apply { if(Build.VERSION.SDK_INT>=28) isAccessibilityHeading=true })
        column.addView(ReferenceUi.text(activity,tr("Chọn một ngày, đổi lúc nào cũng được."),15f,ReferenceUi.MUTED),LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(6f) })
        val tet=event(store.newEvent(),"tet_am",today);val days=ChronoUnit.DAYS.between(today,QuickPicks.nextDate(QuickPicks.all.first { it.key=="tet_am" },today))
        val hero=ImageView(activity).apply {
            scaleType=ImageView.ScaleType.FIT_XY;isClickable=true;isFocusable=true
            tag="welcome_tet_am";contentDescription="${tet.title}, ${tr("còn %s ngày",days)}"
            post { if(!activity.isDestroyed) ArtworkQueue.preview(this) { WidgetRenderer.render(listOf(tet),heroW,heroH,store.defaultWidgetConfig(),activity,maxPixels=600_000) } }
            setOnClickListener { ReferenceUi.press(it);pick("tet_am") }
        }
        column.addView(hero,LinearLayout.LayoutParams(dp(heroW),dp(heroH)).apply { topMargin=dp(20f) })
        val row=LinearLayout(activity).apply { orientation=LinearLayout.HORIZONTAL }
        for((i,key) in keys.drop(1).withIndex()) {
            val name=if(key=="anniversary") tr("Hai người") else QuickPicks.all.first { it.key==key }.label
            val icon=when(key) { "birthday" -> R.drawable.ic_line_star;"exam" -> R.drawable.ic_line_doc;"trip" -> R.drawable.ic_line_pin;else -> R.drawable.ic_line_flag }
            row.addView(LinearLayout(activity).apply {
                orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL;tag="welcome_$key";contentDescription=name;isClickable=true;isFocusable=true
                addView(Stamp(activity,icon,inks[i]).apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(dp(side),dp(side)))
                addView(ReferenceUi.text(activity,name,14f,ReferenceUi.TEXT).apply { gravity=Gravity.CENTER;maxLines=2;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(7f) })
                setOnClickListener { ReferenceUi.press(it);pick(key) }
            },LinearLayout.LayoutParams(0,-2,1f))
        }
        column.addView(row,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(18f);marginStart=-dp(4f);marginEnd=-dp(4f) })
        val scroll=ScrollView(activity).apply { isVerticalScrollBarEnabled=false;overScrollMode=View.OVER_SCROLL_NEVER
            addView(FrameLayout(activity).apply { addView(V7PosterView(activity,light).apply { translationY=-dp(under-top).toFloat() },FrameLayout.LayoutParams(-1,-2));addView(column,FrameLayout.LayoutParams(-1,-2)) },FrameLayout.LayoutParams(-1,-2)) }
        fun button(label:String,name:String,main:Boolean,act:()->Unit)=Button(activity).apply {
            tag=name;text=label;isAllCaps=false;textSize=15f;typeface=Typeface.create("sans-serif",Typeface.BOLD);setTextColor(if(main) ReferenceUi.ON_ACCENT else ReferenceUi.TEXT)
            background=ReferenceUi.shape(activity,if(main) ReferenceUi.ACCENT else if(light) Color.argb(20,30,25,20) else Color.argb(30,255,255,255),14f)
            minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;gravity=Gravity.CENTER;setOnClickListener { ReferenceUi.press(this);act() }
        }
        val bar=LinearLayout(activity).apply { orientation=LinearLayout.HORIZONTAL;setPadding(dp(20f),dp(12f),dp(20f),dp(18f))
            addView(button(tr("Để sau"),"welcome_later",false) { leave {} },LinearLayout.LayoutParams(0,dp(48f),1f).apply { marginEnd=dp(10f) })
            addView(button(tr("Ngày khác"),"welcome_other",true) { leave { form(null) } },LinearLayout.LayoutParams(0,dp(48f),1f)) }
        page.addView(LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL;addView(scroll,LinearLayout.LayoutParams(-1,0,1f));addView(bar,LinearLayout.LayoutParams(-1,-2)) },FrameLayout.LayoutParams(-1,-1))
        if(Build.VERSION.SDK_INT>=30) page.setOnApplyWindowInsetsListener { _,insets -> val edge=insets.getInsets(WindowInsets.Type.systemBars());bar.setPadding(dp(20f)+edge.left,dp(12f),dp(20f)+edge.right,dp(12f)+edge.bottom);insets }
        dialog.setContentView(page)
        dialog.window?.apply {
            setLayout(-1,-1);addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            if(Build.VERSION.SDK_INT>=30) setDecorFitsSystemWindows(false)
            ReferenceUi.applySystemBars(this,light=false,barColor=Color.TRANSPARENT)
        }
        dialog.show()
        // Comes up in the order it is read.
        if(ReferenceUi.duration()>0L) (0 until column.childCount).forEach { i ->
            column.getChildAt(i).apply { alpha=0f;translationY=dp(18f).toFloat();animate().alpha(1f).translationY(0f).setStartDelay(260L+i*90L).setDuration(420L).setInterpolator(ReferenceUi.EASE_OUT).start() }
        }
    }
    /** Start, middle and end of the sky on each small stamp. */
    private val inks=listOf(
        intArrayOf(0xFF3B1D5E.toInt(),0xFFE0457B.toInt(),0xFFFFC38A.toInt()),
        intArrayOf(0xFF0B1E5B.toInt(),0xFF2F6BFF.toInt(),0xFFBFE3FF.toInt()),
        intArrayOf(0xFF063B3F.toInt(),0xFF12A594.toInt(),0xFFFFE2A8.toInt()),
        intArrayOf(0xFF2A1458.toInt(),0xFF8E5BFF.toInt(),0xFFFFB3C7.toInt()))

    /** A small stamp on the same paper as the backgrounds in Settings: a sky of its own, the eclipse, the sign of the occasion. */
    private class Stamp(context:Context,icon:Int,private val ink:IntArray):View(context) {
        private val sign=context.getDrawable(icon)!!.mutate().apply { setTint(Color.WHITE) }
        private var picture:Bitmap?=null
        override fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int) { picture=if(w>0 && h>0) Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { render(Canvas(it),w.toFloat(),h.toFloat()) } else null }
        override fun onDraw(canvas:Canvas) { picture?.let { canvas.drawBitmap(it,0f,0f,null) } }
        private fun render(c:Canvas,w:Float,h:Float) {
            val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG);val notch=w*.032f;val paper=DawnArt.stampPerforatedPath(w,h,notch,notch*2.9f)
            p.color=DawnArt.PAPER_CREAM;c.drawPath(paper,p)
            if(ReferenceUi.theme==AppTheme.LIGHT) { p.style=Paint.Style.STROKE;p.strokeWidth=resources.displayMetrics.density*.6f;p.color=0x40463C28;c.drawPath(paper,p);p.style=Paint.Style.FILL }
            val inset=notch*2.1f;c.clipRect(inset,inset,w-inset,h-inset)
            p.color=Color.BLACK;p.shader=LinearGradient(0f,inset,0f,h-inset,ink,floatArrayOf(0f,.55f,1f),Shader.TileMode.CLAMP);c.drawRect(0f,0f,w,h,p)
            val x=w*.64f;val y=h*.4f;val r=w*.17f
            p.shader=RadialGradient(x,y,r*2.4f,intArrayOf(0xCCFFF0D2.toInt(),0x40FFF0D2,0x00FFF0D2),floatArrayOf(.3f,.6f,1f),Shader.TileMode.CLAMP);c.drawCircle(x,y,r*2.4f,p)
            p.shader=null;p.color=0xFFFFEFD0.toInt();c.drawCircle(x+r*.34f,y-r*.34f,r,p)
            p.color=0xFF0C0B1C.toInt();c.drawCircle(x-r*.2f,y+r*.2f,r,p)
            // Land in the colour of the upper sky, dark enough for the sign.
            p.color=ink[0];c.drawPath(Path().apply { moveTo(0f,h*.6f);cubicTo(w*.22f,h*.52f,w*.42f,h*.66f,w*.6f,h*.76f);cubicTo(w*.76f,h*.84f,w*.88f,h*.76f,w,h*.72f);lineTo(w,h);lineTo(0f,h);close() },p)
            val s=(w*.27f).toInt();val m=(w*.13f).toInt();sign.setBounds(m,h.toInt()-m-s,m+s,h.toInt()-m);sign.draw(c)
        }
    }
    private fun offerWidget(activity:Activity):Boolean {
        val manager=AppWidgetManager.getInstance(activity)
        if(!manager.isRequestPinAppWidgetSupported || WidgetEngine.active(activity).isNotEmpty()) return false
        WidgetPicker.show(activity,tr("Đặt ra màn hình chính?"),tr("Để sau"))
        return true
    }
}
