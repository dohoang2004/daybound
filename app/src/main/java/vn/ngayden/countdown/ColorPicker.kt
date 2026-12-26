package vn.ngayden.countdown

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import java.util.Locale
import kotlin.math.abs

/** Q-223: the colour on the card it is for, then dots to tap and two sliders for everything in between. */
object ColorPicker {
    /** How the card looks with a colour: from, to, and the ink on it. */
    class Look(val start:Int,val end:Int,val ink:Int)
    private val HUES=floatArrayOf(352f,18f,42f,95f,150f,190f,222f,275f)
    private val TONES=arrayOf(.82f to .76f,.78f to .60f,.68f to .42f)
    private val GRAYS=floatArrayOf(1f,.86f,.70f,.54f,.40f,.28f,.16f,0f)
    /** Four rows of eight: light, clear and deep, then white to black. */
    internal val dots:List<Int> =TONES.flatMap { (s,l) -> HUES.map { hsl(it,s,l) } }+GRAYS.map { hsl(0f,0f,it) }

    internal fun hsl(h:Float,s:Float,l:Float):Int {
        val c=(1f-abs(2f*l-1f))*s;val x=c*(1f-abs((h/60f)%2f-1f));val m=l-c/2f
        val (r,g,b)=when((h/60f).toInt()%6) { 0 -> Triple(c,x,0f);1 -> Triple(x,c,0f);2 -> Triple(0f,c,x);3 -> Triple(0f,x,c);4 -> Triple(x,0f,c);else -> Triple(c,0f,x) }
        fun part(v:Float)=((v+m)*255f+.5f).toInt().coerceIn(0,255)
        return Color.rgb(part(r),part(g),part(b))
    }
    /** Hue 0..360, saturation and lightness 0..1. */
    internal fun toHsl(color:Int):FloatArray {
        val r=Color.red(color)/255f;val g=Color.green(color)/255f;val b=Color.blue(color)/255f
        val max=maxOf(r,g,b);val min=minOf(r,g,b);val d=max-min;val l=(max+min)/2f
        if(d==0f) return floatArrayOf(0f,0f,l)
        val h=when(max) { r -> ((g-b)/d+6f)%6f;g -> (b-r)/d+2f;else -> (r-g)/d+4f }*60f
        return floatArrayOf(h,d/(1f-abs(2f*l-1f)),l)
    }
    /** "#46C86E", or with its alpha in front when it has one. */
    internal fun hex(color:Int)=if(Color.alpha(color)==255) String.format(Locale.ROOT,"#%06X",color and 0xffffff) else String.format(Locale.ROOT,"#%08X",color)
    internal fun parse(text:String):Int? = text.trim().removePrefix("#").takeIf { it.matches(Regex("([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) }?.let { Color.parseColor("#$it") }
    private fun name(i:Int):String {
        if(i>=24) return tr(if(i==24) "Trắng" else if(i==31) "Đen" else "Xám")
        val hue=tr(listOf("Đỏ","Cam","Vàng","Xanh lá","Ngọc lam","Xanh trời","Xanh dương","Tím")[i%8])
        return when(i/8) { 0 -> tr("%s nhạt",hue);1 -> hue;else -> tr("%s đậm",hue) }
    }

    fun show(context:Context,title:String,initial:Int,resetLabel:String?=null,onReset:(()->Unit)?=null,
        sample:CharSequence="",look:(Int)->Look={ Look(it,it,if(Color.luminance(it)>.5f) 0xFF16181F.toInt() else Color.WHITE) },onColor:(Int)->Unit) {
        if(context is Activity) ReferenceUi.hideKeyboard(context)
        fun dp(v:Float)=ReferenceUi.dp(context,v)
        var color=initial;var typing=false
        val at=toHsl(initial) // kept apart from the colour, so black and white do not forget the hue
        ReferenceUi.bottomSheet(context,title,onDone={ onColor(color) }) { body,dialog ->
            val words=ReferenceUi.text(context,sample.toString(),28f).apply { typeface=DawnArt.lightTypeface;letterSpacing=-.02f;fontFeatureSettings="tnum";maxLines=1 }
            val code=EditText(context).apply { tag="color_hex";setSingleLine();textSize=14f;background=null;setPadding(dp(8f),dp(8f),0,dp(8f));gravity=Gravity.END;contentDescription=tr("Mã màu") }
            val card=LinearLayout(context).apply {
                tag="color_card";gravity=Gravity.BOTTOM;setPadding(dp(16f),dp(12f),dp(16f),dp(8f))
                addView(words,LinearLayout.LayoutParams(0,-2,1f).apply { bottomMargin=dp(4f) });addView(code,LinearLayout.LayoutParams(-2,-2))
            }
            body.addView(card,LinearLayout.LayoutParams(-1,dp(104f)).apply { topMargin=dp(4f);bottomMargin=dp(12f) })
            val points=dots.mapIndexed { i,dot -> Dot(context,dot).apply { tag="color_dot_$i";contentDescription=name(i) } }
            points.chunked(8).forEach { line -> body.addView(LinearLayout(context).apply { line.forEach { addView(it,LinearLayout.LayoutParams(0,dp(43f),1f)) } },LinearLayout.LayoutParams(-1,-2)) }
            val hue=slider(context,359,tr("Sắc màu"),"color_hue");val tone=slider(context,100,tr("Đậm nhạt"),"color_tone")
            for(bar in listOf(hue,tone)) body.addView(bar,LinearLayout.LayoutParams(-1,dp(44f)))
            fun show() {
                val now=look(color)
                card.background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(now.start,now.end)).apply { cornerRadius=dp(ReferenceUi.R_CARD).toFloat();setStroke(1,if(ReferenceUi.theme==AppTheme.LIGHT) 0x22000000 else 0x22FFFFFF) }
                words.setTextColor(now.ink);code.setTextColor(now.ink)
                if(!typing) { typing=true;code.setText(hex(color));typing=false }
                points.forEach { it.isSelected=it.color==(color or (0xFF shl 24)) }
                hue.progress=at[0].toInt();tone.progress=(at[2]*100f+.5f).toInt()
                (hue.thumb as Knob).color=hsl(at[0],.85f,.55f);(tone.thumb as Knob).color=color or (0xFF shl 24)
                (tone.progressDrawable as Groove).colors=intArrayOf(hsl(at[0],at[1],.04f),hsl(at[0],at[1],.5f),hsl(at[0],at[1],.96f))
            }
            fun choose(next:Int,keep:Boolean=false) {
                color=next
                if(!keep) toHsl(next).let { if(it[1]>0f) { at[0]=it[0] };at[1]=it[1];at[2]=it[2] }
                show()
            }
            fun slide()=choose(hsl(at[0],at[1],at[2]) and 0xffffff or (Color.alpha(color) shl 24),true)
            (hue.progressDrawable as Groove).colors=IntArray(7) { hsl(it*60f%360f,.9f,.58f) }
            points.forEach { dot -> dot.setOnClickListener { ReferenceUi.press(it);choose(dot.color) } }
            hue.follow { at[0]=it.toFloat();if(at[1]<.05f) at[1]=.75f;if(at[2]<.12f || at[2]>.92f) at[2]=.6f;slide() }
            tone.follow { at[2]=it/100f;slide() }
            code.addTextChangedListener(object:TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { if(!typing) parse(s.toString())?.let { typing=true;choose(it);typing=false } }
                override fun afterTextChanged(e:Editable?) {}
            })
            if(resetLabel!=null && onReset!=null) ReferenceUi.picks(body,listOf(resetLabel),1) { onReset();dialog.dismiss() }
            show()
        }
    }
    private fun SeekBar.follow(act:(Int)->Unit)=setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seek:SeekBar?,value:Int,fromUser:Boolean) { if(fromUser) act(value) }
        override fun onStartTrackingTouch(seek:SeekBar?) { parent?.requestDisallowInterceptTouchEvent(true) }
        override fun onStopTrackingTouch(seek:SeekBar?) {}
    })
    private fun slider(context:Context,end:Int,label:String,name:String)=SeekBar(context).apply {
        val d=resources.displayMetrics.density
        tag=name;max=end;contentDescription=label;splitTrack=false;background=null
        progressDrawable=Groove(d);thumb=Knob(d);progressTintList=null as ColorStateList?;thumbTintList=null
        val side=(16f*d).toInt();setPadding(side,0,side,0);thumbOffset=(13f*d).toInt()
    }
    /** A thin line of the colours it runs through. */
    private class Groove(private val d:Float):Drawable() {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        var colors=intArrayOf(Color.BLACK,Color.WHITE)
            set(value) { field=value;aim() }
        private fun aim() { if(bounds.width()>0) { paint.shader=LinearGradient(bounds.left.toFloat(),0f,bounds.right.toFloat(),0f,colors,null,Shader.TileMode.CLAMP);invalidateSelf() } }
        override fun onBoundsChange(bounds:android.graphics.Rect)=aim()
        override fun draw(canvas:Canvas) { val y=bounds.exactCenterY();canvas.drawRoundRect(bounds.left-5f*d,y-5f*d,bounds.right+5f*d,y+5f*d,5f*d,5f*d,paint) }
        override fun setAlpha(alpha:Int) {}
        override fun setColorFilter(filter:ColorFilter?) {}
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
    }
    private class Knob(private val d:Float):Drawable() {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        var color=Color.WHITE
            set(value) { field=value;invalidateSelf() }
        override fun getIntrinsicWidth()=(26f*d).toInt()
        override fun getIntrinsicHeight()=(26f*d).toInt()
        override fun draw(canvas:Canvas) {
            val x=bounds.exactCenterX();val y=bounds.exactCenterY()
            paint.color=0x40000000;canvas.drawCircle(x,y+.8f*d,13f*d,paint)
            paint.color=Color.WHITE;canvas.drawCircle(x,y,12.5f*d,paint)
            paint.color=color;canvas.drawCircle(x,y,9.5f*d,paint)
        }
        override fun setAlpha(alpha:Int) {}
        override fun setColorFilter(filter:ColorFilter?) {}
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
    }
    private class Dot(context:Context,val color:Int):View(context) {
        private val d=resources.displayMetrics.density
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        init { isFocusable=true;isClickable=true }
        override fun setSelected(selected:Boolean) { super.setSelected(selected);invalidate() }
        override fun onDraw(canvas:Canvas) {
            val x=width/2f;val y=height/2f
            paint.style=Paint.Style.FILL;paint.color=color;canvas.drawCircle(x,y,15.5f*d,paint)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=d
            paint.color=if(ReferenceUi.theme==AppTheme.LIGHT) 0x1F000000 else 0x29FFFFFF;canvas.drawCircle(x,y,15f*d,paint)
            if(isSelected) { paint.strokeWidth=2f*d;paint.color=ReferenceUi.ACCENT;canvas.drawCircle(x,y,19.5f*d,paint) }
        }
    }
}
