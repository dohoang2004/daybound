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

open class Screen:Activity() {
    protected open val bg get()=ReferenceUi.BACKGROUND
    protected val card get()=ReferenceUi.GROUP
    protected val muted=ReferenceUi.MUTED
    protected val accent get()=ReferenceUi.ACCENT
    private var backHandler:(()->Unit)?=null
    private var backCallback:Any?=null
    protected fun onBack(action:()->Unit) {
        backHandler=action
        if(Build.VERSION.SDK_INT>=33 && backCallback==null) {
            val cb=OnBackInvokedCallback { backHandler?.invoke() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,cb)
            backCallback=cb
        }
    }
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
        @Suppress("DEPRECATION") window.apply { statusBarColor=ReferenceUi.BACKGROUND;navigationBarColor=ReferenceUi.BACKGROUND }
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
    protected fun text(value:String,size:Float=14f,color:Int=Color.WHITE,bold:Boolean=false)=TextView(this).apply {
        text=value;textSize=size;setTextColor(color);typeface=Typeface.create("sans-serif",if(bold) Typeface.BOLD else Typeface.NORMAL)
        includeFontPadding=false
    }
    protected fun LinearLayout.space(size:Int=14) { addView(View(this@Screen),LinearLayout.LayoutParams(1,dp(size))) }
    protected fun button(value:String,primary:Boolean=false,action:()->Unit)=Button(this).apply {
        text=value;textSize=14f;isAllCaps=false;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        setTextColor(Color.WHITE)
        background=if(primary) ReferenceUi.accentGradientDrawable(this@Screen,12f) else shape(card,12)
        minHeight=dp(52);minimumHeight=dp(52);setPadding(dp(16),dp(9),dp(16),dp(9))
        setOnClickListener { action() }
        layoutParams=LinearLayout.LayoutParams(-1,dp(54))
    }
    protected fun header(body:LinearLayout,title:String,subtitle:String) {
        body.addView(text(title,32f,bold=true));body.space(9)
        body.addView(text(subtitle,14f,muted));body.space(26)
    }
    protected fun note(body:LinearLayout,value:String) { body.addView(text(value,ReferenceUi.TEXT_SUBTITLE,muted).apply { setLineSpacing(dp(3).toFloat(),1f) }) }
    protected fun preview(event:Event,width:Int=300,height:Int=180):ImageView = ImageView(this).apply {
        scaleType=ImageView.ScaleType.FIT_XY
        setImageBitmap(WidgetRenderer.render(listOf(event),width.toFloat(),height.toFloat(),context=this@Screen))
        contentDescription=Countdown.describe(event)
        layoutParams=LinearLayout.LayoutParams(-1,dp(height))
    }
    protected fun section(body:LinearLayout,title:String) { body.space(22);body.addView(text(title.uppercase(java.util.Locale.ROOT),11f,accent,true));body.space(10) }
    protected fun sheetPage(title:String,close:()->Unit,save:()->Unit,saveLabel:String=tr("Lưu sự kiện"),extraAction:View?=null):LinearLayout {
        val container=FrameLayout(this).apply { setBackgroundColor(Color.TRANSPARENT) }
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;background=ReferenceUi.panelBackground(this@Screen,window);clipToOutline=true }
        container.addView(root,FrameLayout.LayoutParams(-1,-1).apply { topMargin=dp(8) })
        val bar=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),dp(8),dp(16),dp(8)) }
        val x=CircleAction(this,"×",ReferenceUi.ELEVATED,Color.WHITE,Color.argb(30,255,255,255)).apply { text=tr("Hủy");setOnClickListener { ReferenceUi.hideKeyboard(this@Screen);close() } }
        bar.addView(x,LinearLayout.LayoutParams(dp(44),dp(44)))
        bar.addView(text(title,ReferenceUi.TEXT_PAGE_TITLE,bold=true).apply { tag=ReferenceUi.TAG_PAGE_TITLE;gravity=Gravity.CENTER;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END },LinearLayout.LayoutParams(0,-2,1f))
        if(extraAction!=null) bar.addView(extraAction,LinearLayout.LayoutParams(dp(44),dp(44)).apply { marginEnd=dp(8) })
        bar.addView(CircleAction(this,"✓",accent,Color.WHITE,Color.argb(60,255,255,255),ReferenceUi.ACCENT_GRADIENT).apply {
            text=saveLabel;contentDescription=saveLabel
            setOnClickListener { ReferenceUi.hideKeyboard(this@Screen);save() }
        },LinearLayout.LayoutParams(dp(44),dp(44)))
        root.addView(bar,LinearLayout.LayoutParams(-1,dp(68)))
        val scroll=ScrollView(this).apply { isVerticalScrollBarEnabled=false;clipToPadding=false }
        val body=LinearLayout(this).apply { tag=ReferenceUi.SHEET_BODY;orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(20),dp(16),dp(30));isFocusableInTouchMode=true }
        scroll.addView(body);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        if(Build.VERSION.SDK_INT>=30) container.setOnApplyWindowInsetsListener { v,insets ->
            val bars=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);insets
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
        setText(value);hint=hintText;setTextColor(Color.WHITE);setHintTextColor(muted);textSize=15f
        setSingleLine(!multiline);minLines=if(multiline) 3 else 1;maxLines=if(multiline) 6 else 1
        setPadding(dp(15),dp(13),dp(15),dp(13));background=shape(card,14)
        layoutParams=LinearLayout.LayoutParams(-1,if(multiline) -2 else dp(54))
    }
}
