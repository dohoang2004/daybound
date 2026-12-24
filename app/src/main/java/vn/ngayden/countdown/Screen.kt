package vn.ngayden.countdown

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

internal object ArtworkQueue {
    val worker get()=Lanes.art
    private val main=android.os.Handler(android.os.Looper.getMainLooper())
    private val pending=java.util.WeakHashMap<View,java.util.concurrent.Future<*>>()

    // Only the latest size/configuration for each preview may reach the window.
    // [soft]: the new picture melts out of the old one. [together]: what has to change at the same moment, not a frame before (BUG-98).
    fun preview(view:ImageView,soft:Boolean=false,together:()->Unit={},draw:()->android.graphics.Bitmap) {
        render(view,{ V7PosterView.toGpu(draw()) }) {
            val old=(view.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            if(!soft || old==null || !view.isShown || ReferenceUi.duration()==0L || kotlin.math.abs(old.width*it.height-old.height*it.width)>maxOf(old.width*it.height,1)/50) view.setImageBitmap(it) // another shape: nothing to mix
            else view.setImageDrawable(Melt(view,it,old))
            together()
        }
    }
    /** An exact mix of two pictures: widgets of glass are see-through, so one simply laid over the other would darken halfway. */
    private class Melt(view:ImageView,now:android.graphics.Bitmap,private var old:android.graphics.Bitmap?):android.graphics.drawable.BitmapDrawable(view.resources,now) {
        private val pen=android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);private val box=android.graphics.RectF();private var t=0f
        init {
            android.animation.ValueAnimator.ofFloat(0f,1f).apply {
                duration=200L;interpolator=ReferenceUi.EASE_OUT
                addUpdateListener { t=it.animatedValue as Float;if(t>=1f) old=null;invalidateSelf() };start()
            }
        }
        override fun draw(canvas:android.graphics.Canvas) {
            val was=old ?: return super.draw(canvas)
            box.set(bounds);val layer=canvas.saveLayer(box,null)
            pen.xfermode=null;pen.alpha=((1f-t)*255).toInt();canvas.drawBitmap(was,null,bounds,pen)
            pen.xfermode=android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD);pen.alpha=(t*255).toInt();canvas.drawBitmap(bitmap,null,bounds,pen)
            canvas.restoreToCount(layer)
        }
    }

    fun cancel(view:View) { pending.remove(view)?.cancel(false) }

    fun <T> render(view:View,draw:()->T,display:(T)->Unit) {
        cancel(view)
        val task=object:java.util.concurrent.FutureTask<T>(java.util.concurrent.Callable(draw)) {
            override fun done() {
                if(isCancelled) return
                main.post {
                    if(pending[view]!==this) return@post
                    pending.remove(view)
                    val owner=view.context as? Activity
                    if(owner?.isDestroyed==true || owner?.isFinishing==true) return@post
                    runCatching { get() }.onSuccess(display)
                        .onFailure { android.util.Log.w("Daybound","Preview failed",it) }
                }
            }
        }
        pending[view]=task
        worker.execute(task)
    }
}

open class Screen:Activity() {
    protected open val bg get()=ReferenceUi.BACKGROUND
    protected val card get()=ReferenceUi.GROUP
    protected val muted get()=ReferenceUi.MUTED
    protected val accent get()=ReferenceUi.ACCENT
    private var backHandler:(()->Unit)?=null
    /** This screen is opening another one itself. Android reports that as "the user is leaving" too. */
    protected var launchingChild=false
    override fun startActivityForResult(intent:android.content.Intent,requestCode:Int,options:android.os.Bundle?) { launchingChild=true;super.startActivityForResult(intent,requestCode,options) }
    override fun onUserLeaveHint() { super.onUserLeaveHint();if(!launchingChild) leftByUser=true }
    override fun onResume() { super.onResume();launchingChild=false }
    /** Reads or writes a file on its own lane, then hands the result back to this screen if it is still there. */
    protected fun <T> offScreen(work:()->T,failed:(Throwable)->Unit,done:(T)->Unit) = Lanes.files.execute {
        val result=runCatching(work)
        android.os.Handler(mainLooper).post { if(!isDestroyed && !isFinishing) result.onSuccess(done).onFailure(failed) }
    }
    internal companion object {
        /** Home or Recents was pressed on one of our screens: the next visit starts on the event list. */
        var leftByUser=false
    }
    private var backCallback:Any?=null
    /** Null hands the gesture back to Android, which then shows the home screen behind the app. */
    protected fun onBack(action:(()->Unit)?) {
        backHandler=action
        if(Build.VERSION.SDK_INT<33) return
        if(action==null) { backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it as OnBackInvokedCallback) };backCallback=null }
        else if(backCallback==null) {
            val cb=OnBackInvokedCallback { backHandler?.invoke() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,cb)
            backCallback=cb
        }
    }
    override fun onUserInteraction() { super.onUserInteraction();RainView.wake() }
    override fun onDestroy() {
        ReferenceUi.dropSheets(this)
        if(Build.VERSION.SDK_INT>=33 && backCallback!=null) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback as OnBackInvokedCallback)
            backCallback=null
        }
        super.onDestroy()
    }
    // API 33+ back gestures go through onBackInvokedDispatcher above; this handles API 26-32 and back key.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Deprecated("Back key compatibility")
    override fun onBackPressed() {
        val action=backHandler
        if(action!=null) action() else @Suppress("DEPRECATION") super.onBackPressed()
    }
    override fun onCreate(state:android.os.Bundle?) {
        ReferenceUi.applyTheme(this);super.onCreate(state)
        ReferenceUi.applySystemBars(window)
    }
    protected fun dp(value:Int)=(value*resources.displayMetrics.density+.5f).toInt()
    protected fun shape(color:Int,radius:Int=20)=GradientDrawable().apply { setColor(color);cornerRadius=dp(radius).toFloat() }
    protected fun page():LinearLayout {
        window.decorView.background=ReferenceUi.windowBackground()
        val scroll=ScrollView(this).apply { setBackgroundColor(bg);isFillViewport=true;clipToPadding=false }
        val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(22),dp(18),dp(22),dp(28));isFocusableInTouchMode=true }
        scroll.addView(body,FrameLayout.LayoutParams(-1,-2))
        if(Build.VERSION.SDK_INT>=30) {
            scroll.setOnApplyWindowInsetsListener { v,insets ->
                val bars=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);insets
            }
        } else scroll.fitsSystemWindows=true
        setContentView(scroll)
        body.requestFocus()
        return body
    }
    protected fun text(value:String,size:Float=14f,color:Int=ReferenceUi.TEXT,bold:Boolean=false)=TextView(this).apply {
        text=value;textSize=size;setTextColor(color);typeface=Typeface.create("sans-serif",if(bold) Typeface.BOLD else Typeface.NORMAL)
        includeFontPadding=false
    }
    protected fun LinearLayout.space(size:Int=14) { addView(View(this@Screen),LinearLayout.LayoutParams(1,dp(size))) }
    protected fun button(value:String,primary:Boolean=false,action:()->Unit)=Button(this).apply {
        text=value;textSize=14f;isAllCaps=false;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        setTextColor(if(primary) Color.WHITE else ReferenceUi.TEXT)
        background=if(primary) ReferenceUi.accentGradientDrawable(this@Screen,12f) else shape(card,12)
        minHeight=dp(52);minimumHeight=dp(52);setPadding(dp(16),dp(9),dp(16),dp(9))
        setOnClickListener { action() }
        layoutParams=LinearLayout.LayoutParams(-1,dp(54))
    }
    protected fun header(body:LinearLayout,title:String,subtitle:String) {
        body.addView(text(title,32f,bold=true));body.space(9)
        body.addView(text(subtitle,14f,muted));body.space(26)
    }
    protected fun note(body:LinearLayout,value:String) { body.addView(text(value,ReferenceUi.TEXT_BODY,muted).apply { setLineSpacing(dp(3).toFloat(),1f) }) }
    protected fun preview(event:Event,width:Int=300,height:Int=180):ImageView = ImageView(this).apply {
        scaleType=ImageView.ScaleType.FIT_XY
        ArtworkQueue.preview(this) { WidgetRenderer.render(listOf(event),width.toFloat(),height.toFloat(),context=this@Screen) }
        contentDescription=Countdown.describe(event)
        layoutParams=LinearLayout.LayoutParams(-1,dp(height))
    }
    protected fun section(body:LinearLayout,title:String) { body.space(22);body.addView(text(title.uppercase(java.util.Locale.ROOT),12f,accent,true));body.space(10) }
    /** Q-215: sweeping out saves by itself; the arrow at the top is a choice, so it asks before anything is thrown away. */
    protected fun askToSave(save:()->Unit) {
        val dialog=ReferenceUi.confirm(this,tr("Lưu thay đổi?"),tr("Bạn đã đổi vài chỗ mà chưa lưu."),tr("Lưu"),destructive=false) { save() }
        dialog.window?.decorView?.findViewWithTag<android.widget.Button>("sheet_cancel")?.apply { text=tr("Bỏ thay đổi");setOnClickListener { ReferenceUi.press(this);dialog.dismiss();finish() } }
    }
    protected fun sheetPage(title:String,close:()->Unit,save:()->Unit,saveLabel:String=tr("Lưu sự kiện"),extraAction:View?=null,savePill:Boolean=false,fadeHeaderOnScroll:Boolean=false):LinearLayout {
        val container=FrameLayout(this).apply { setBackgroundColor(if(fadeHeaderOnScroll) ReferenceUi.formSkyColor else ReferenceUi.BACKGROUND) }
        val isLight=ReferenceUi.theme==AppTheme.LIGHT
        val sheetBg=if(fadeHeaderOnScroll) android.graphics.drawable.ColorDrawable(ReferenceUi.formSkyColor) else ReferenceUi.panelBackground(this@Screen,window)
        val bar=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),dp(8),dp(16),dp(8)) }
        val xBg=if(fadeHeaderOnScroll) Color.TRANSPARENT else if(savePill) (if(isLight) Color.WHITE else Color.rgb(28,28,30)) else ReferenceUi.ELEVATED
        val xBorder=if(isLight) ReferenceUi.SEPARATOR else Color.argb(30,255,255,255)
        val x=CircleAction(this,if(fadeHeaderOnScroll) "‹" else "×",xBg,ReferenceUi.TEXT,xBorder).apply {
            tag="editor_close";text=tr("Hủy");setOnClickListener { ReferenceUi.hideKeyboard(this@Screen);close() }
        }
        bar.addView(x,LinearLayout.LayoutParams(dp(40),dp(40)))
        bar.addView(text(title,ReferenceUi.TEXT_PAGE_TITLE,bold=true).apply {
            tag=ReferenceUi.TAG_PAGE_TITLE;gravity=Gravity.CENTER;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;if(!fadeHeaderOnScroll) ReferenceUi.fitLine(this)
        },LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(8);marginEnd=dp(8) })
        if(fadeHeaderOnScroll) ReferenceUi.styleFormHeader(bar)
        if(extraAction!=null) bar.addView(extraAction,LinearLayout.LayoutParams(dp(40),dp(40)).apply { marginEnd=dp(8) })
        if(savePill) {
            bar.addView(Button(this).apply {
                tag="editor_save";text=saveLabel;contentDescription=tr("Lưu sự kiện");isAllCaps=false
                textSize=16f;setTextColor(ReferenceUi.ON_ACCENT)
                typeface=Typeface.create("sans-serif",Typeface.BOLD)
                background=shape(ReferenceUi.ACCENT,20)
                minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0
                setPadding(dp(20),0,dp(20),0);gravity=Gravity.CENTER
                setOnClickListener { ReferenceUi.press(this);ReferenceUi.hideKeyboard(this@Screen);save() }
            },LinearLayout.LayoutParams(-2,dp(40)))
        } else {
            bar.addView(CircleAction(this,"✓",accent,ReferenceUi.ON_ACCENT,Color.argb(60,255,255,255),ReferenceUi.ACCENT_GRADIENT).apply {
                text=saveLabel;contentDescription=saveLabel
                setOnClickListener { ReferenceUi.hideKeyboard(this@Screen);save() }
            },LinearLayout.LayoutParams(dp(44),dp(44)))
        }
        val barHeightPx=dp(60)
        val scroll=ScrollView(this).apply {
            if(fadeHeaderOnScroll) tag="editor_scroll"
            isVerticalScrollBarEnabled=false;clipToPadding=false
        }
        val body=LinearLayout(this).apply {
            tag=ReferenceUi.SHEET_BODY;orientation=LinearLayout.VERTICAL
            val topPad=if(fadeHeaderOnScroll) dp(6) else dp(20)
            setPadding(dp(16),topPad,dp(16),dp(30));isFocusableInTouchMode=true
        }
        scroll.addView(body)
        val root:android.view.ViewGroup=if(fadeHeaderOnScroll) {
            FrameLayout(this).apply {
                background=sheetBg
                ReferenceUi.addFormSky(this,body,orb=false) // the widget on top is the picture of this page
                addView(scroll,FrameLayout.LayoutParams(-1,-1))
                bar.tag="editor_header_bar"
                val header=LinearLayout(this@Screen).apply { addView(bar,LinearLayout.LayoutParams(-1,barHeightPx)) }
                addView(header,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))
                ReferenceUi.fadeUnderHeader(scroll)
            }
        } else {
            LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL;background=sheetBg;clipToOutline=true
                addView(bar,LinearLayout.LayoutParams(-1,dp(68)))
                addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
            }
        }
        container.addView(root,FrameLayout.LayoutParams(-1,-1).apply { topMargin=if(fadeHeaderOnScroll) 0 else dp(8) })
        if(fadeHeaderOnScroll) {
            if(Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false)
            window.statusBarColor=Color.TRANSPARENT;window.navigationBarColor=Color.TRANSPARENT
            if(Build.VERSION.SDK_INT>=29) window.isNavigationBarContrastEnforced=false
            ReferenceUi.enterPage(root)
        }
        if(Build.VERSION.SDK_INT>=30) container.setOnApplyWindowInsetsListener { v,insets ->
            val bars=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
            val keyboard=insets.isVisible(WindowInsets.Type.ime())
            if(fadeHeaderOnScroll) ReferenceUi.formInsets(root,bar,body,bars.top,if(keyboard) 0 else bars.bottom)
            v.setPadding(bars.left,if(fadeHeaderOnScroll) 0 else bars.top,bars.right,if(fadeHeaderOnScroll && !keyboard) 0 else bars.bottom);insets
        } else container.fitsSystemWindows=true
        setContentView(container);container.requestApplyInsets();body.requestFocus()
        ReferenceUi.blurBehind(window)

        return body
    }
    override fun finish() {
        super.finish()
        if(this !is MainActivity && ReferenceUi.duration()>0) overridePendingTransition(R.anim.reference_stay,R.anim.reference_sheet_exit)
    }
    protected fun field(value:String,hintText:String,multiline:Boolean=false):EditText=EditText(this).apply {
        setText(value);hint=hintText;setTextColor(ReferenceUi.TEXT);setHintTextColor(muted);textSize=16f
        setSingleLine(!multiline);minLines=if(multiline) 3 else 1;maxLines=if(multiline) 6 else 1
        setPadding(dp(15),dp(13),dp(15),dp(13));background=shape(card,14);ReferenceUi.caret(this)
        layoutParams=LinearLayout.LayoutParams(-1,if(multiline) -2 else dp(54))
    }
}
