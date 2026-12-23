package vn.ngayden.countdown

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal object ArrivalMoment {
    fun due(event:Event,clock:Clock=Clock.systemDefaultZone()):Boolean {
        val local=Countdown.eventClock(event,clock)
        // A timed recurrence may already have advanced to its next occurrence.
        val today=LocalDate.now(local)
        val start=Clock.fixed(today.atStartOfDay(local.zone).toInstant(),local.zone)
        return Countdown.occurrence(event,start).date==today
    }

    const val INTRO_MS=4050L
    private const val TEXT_AT=2300L
    private const val STAMP_AT=2950L
    /** 0..1 progress of the sky, the words and the postmark. */
    data class Phase(val sky:Float,val text:Float,val ink:Float)
    fun phase(ms:Long,motion:Boolean)=if(!motion) Phase(1f,1f,1f) else
        Phase((ms/2400f).coerceIn(0f,1f),((ms-TEXT_AT)/800f).coerceIn(0f,1f),((ms-STAMP_AT)/1100f).coerceIn(0f,1f))

    fun show(activity:Activity,event:Event):Dialog {
        val dialog=Dialog(activity,android.R.style.Theme_Material_NoActionBar)
        fun dp(v:Float)=ReferenceUi.dp(activity,v)
        val light=ReferenceUi.theme==AppTheme.LIGHT
        val date=LocalDate.now(Countdown.eventClock(event,Clock.systemDefaultZone()))
        val scene=ArrivalScene(activity)
        val headline=ReferenceUi.text(activity,tr("Hôm nay"),64f).apply {
            typeface=if(light) DawnArt.lightTypeface else DawnArt.thinNumberTypeface
            letterSpacing=-.025f;maxLines=1
            setAutoSizeTextTypeUniformWithConfiguration(28,64,1,android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        val words=LinearLayout(activity).apply {
            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(88f)
            setPadding(0,0,dp(104f),0)
            addView(ReferenceUi.text(activity,event.title,20f).apply { typeface=DawnArt.semiboldTypeface;maxLines=3;ellipsize=android.text.TextUtils.TruncateAt.END })
            addView(ReferenceUi.text(activity,date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Lang.locale)),14f,ReferenceUi.MUTED),
                LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8f) })
            Weather.line()?.let { (day,_) ->
                addView(ReferenceUi.text(activity,listOf(Weather.place,"${day.words} ${day.max}°").filter { it.isNotEmpty() }.joinToString(" · "),14f,ReferenceUi.MUTED).apply {
                    tag="arrival_weather";compoundDrawablePadding=dp(6f)
                    setCompoundDrawablesRelative(activity.getDrawable(day.sky.icon)!!.mutate().apply { setTint(ReferenceUi.MUTED);setBounds(0,0,dp(16f),dp(16f)) },null,null,null)
                },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(6f) })
            }
        }
        val label=Countdown.formatDate(date)
        val seal=object:View(activity) {
            init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
            override fun onDraw(canvas:Canvas) {
                DawnArt.drawPostmark(canvas,width*.5f,height*.5f,width*.46f,label,
                    if(light) 0xff2f5ae0.toInt() else if(ReferenceUi.rain) 0xffb9c8f5.toInt() else 0xff7ea6ff.toInt(),
                    alphaScale=1f,waves=false,rotationDeg=-8f)
            }
        }
        val body=LinearLayout(activity).apply {
            orientation=LinearLayout.VERTICAL;tag="arrival_moment";clipChildren=false;clipToPadding=false
            addView(headline,LinearLayout.LayoutParams(-1,dp(76f)))
            addView(FrameLayout(activity).apply {
                clipChildren=false
                addView(words,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL))
                addView(seal,FrameLayout.LayoutParams(dp(94f),dp(94f),Gravity.END or Gravity.CENTER_VERTICAL))
            },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(16f) })
        }
        val scroll=ScrollView(activity).apply { isVerticalScrollBarEnabled=false;clipToPadding=false;clipChildren=false;addView(body) }
        val share=Button(activity).apply {
            text=tr("Chia sẻ");isAllCaps=false;textSize=15f;setTextColor(ReferenceUi.ON_ACCENT);typeface=DawnArt.semiboldTypeface
            stateListAnimator=null;background=ReferenceUi.shape(activity,ReferenceUi.ACCENT,24f)
            setOnClickListener { ReferenceUi.press(this);EventShare.showStamp(activity,event) }
        }
        val close=CircleAction(activity,"×",Color.TRANSPARENT,Color.WHITE).apply {
            text=tr("Xong");setOnClickListener { dialog.dismiss() }
            LiquidGlass.apply(this,20f,0x22FFFFFF,0x59101014)
        }
        val root=FrameLayout(activity).apply {
            setBackgroundColor(ReferenceUi.BACKGROUND)
            addView(scene,FrameLayout.LayoutParams(-1,-1))
            if(ReferenceUi.rain) addView(RainView(activity),FrameLayout.LayoutParams(-1,-1))
            addView(scroll,FrameLayout.LayoutParams(-1,-1))
            addView(share,FrameLayout.LayoutParams(dp(160f),dp(48f),Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            // marginEnd set after the first layout is never resolved, so the button stuck to the screen edge.
            addView(close,FrameLayout.LayoutParams(dp(40f),dp(40f),Gravity.TOP or Gravity.END).apply { marginEnd=dp(20f) })
        }
        fun place(top:Int,bottom:Int) {
            body.setPadding(dp(20f),(root.height*ArrivalScene.ART).toInt()+dp(6f),dp(20f),dp(112f)+bottom)
            (share.layoutParams as FrameLayout.LayoutParams).bottomMargin=dp(32f)+bottom
            (close.layoutParams as FrameLayout.LayoutParams).topMargin=dp(12f)+top
            share.requestLayout();close.requestLayout()
        }
        var top=0;var bottom=0
        root.addOnLayoutChangeListener { _,_,t,_,b,_,oldTop,_,oldBottom -> if(b-t!=oldBottom-oldTop) root.post { place(top,bottom) } }
        root.setOnApplyWindowInsetsListener { _,insets ->
            if(Build.VERSION.SDK_INT>=30) insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let { top=it.top;bottom=it.bottom }
            else @Suppress("DEPRECATION") { top=insets.systemWindowInsetTop;bottom=insets.systemWindowInsetBottom }
            place(top,bottom);insets
        }
        dialog.setContentView(root)
        dialog.window?.let { ReferenceUi.applySystemBars(it);ReferenceUi.drawBehindBars(it) }
        val slide=PathInterpolator(.2f,.7f,.2f,1f)
        val hit=PathInterpolator(.3f,0f,.2f,1f)
        fun draw(ms:Long,motion:Boolean) {
            val p=phase(ms,motion)
            scene.ms=if(motion) ms else INTRO_MS
            for((view,delay) in listOf(headline to 0f,words to .15f)) {
                val t=slide.getInterpolation(((p.text-delay)/(1f-delay)).coerceIn(0f,1f))
                view.alpha=t;view.translationY=dp(10f)*(1f-t)
            }
            // Falls onto the page, squashes, then settles (Q-105, Q-117).
            fun between(a:Float,b:Float)=hit.getInterpolation(((p.ink-a)/(b-a)).coerceIn(0f,1f))
            val air=1f-between(0f,.36f)
            seal.alpha=1f-air
            seal.translationX=-dp(26f)*air;seal.translationY=-dp(70f)*air;seal.rotation=-26f*air
            seal.scaleX=when {
                p.ink<.36f -> .84f+2.36f*air
                p.ink<.46f -> .84f+.22f*between(.36f,.46f)
                p.ink<.60f -> 1.06f-.08f*between(.46f,.60f)
                else -> .98f+.02f*between(.60f,1f)
            }
            seal.scaleY=seal.scaleX
        }
        val motion=ReferenceUi.duration()>0L
        draw(0,motion)
        val animator=ValueAnimator.ofInt(0,INTRO_MS.toInt()).apply {
            duration=INTRO_MS
            interpolator=LinearInterpolator()
            addUpdateListener { draw((it.animatedValue as Int).toLong(),true) }
        }
        dialog.setOnDismissListener { animator.cancel() }
        dialog.show()
        dialog.window?.setLayout(-1,-1)
        if(motion) { dialog.window?.let { ReferenceUi.quick(it,INTRO_MS+200L) };animator.start() }
        return dialog
    }
}

/** Q-105..Q-113: the sun and moon meet along an arc (Đêm, Mưa) or the sun climbs over clouds (Ngày). 360-wide units. */
internal class ArrivalScene(context:Context):View(context) {
    companion object {
        /** Share of the screen height the sky takes. */
        const val ART=.55f
    }
    private val day=ReferenceUi.theme==AppTheme.LIGHT
    private val rain=ReferenceUi.rain
    private val page=ReferenceUi.BACKGROUND
    var ms=0L
        set(value) { if(field!=value) { field=value;invalidate() } }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val body=SkyBody(day,rain)
    private val meet=PathInterpolator(.4f,0f,.2f,1f)
    private val slide=PathInterpolator(.2f,.7f,.2f,1f)
    private fun c(value:Long)=value.toInt()
    private val stars=java.util.Random(13).let { random -> Array(4) { FloatArray(70) { i -> if(i%2==0) random.nextFloat()*360 else random.nextFloat()*560 } } }
    private val shaft=LinearGradient(0f,60f,360f,250f,intArrayOf(0,0x40FFF2D6,0,0,0x30FFE7C2,0,0,0x28FFF4DE,0),floatArrayOf(.18f,.24f,.31f,.36f,.41f,.47f,.55f,.60f,.66f),Shader.TileMode.CLAMP)
    private var sky:Shader?=null
    private var haze:Shader?=null
    private var h=0f
    private var art=0f
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onSizeChanged(w:Int,height:Int,oldw:Int,oldh:Int) {
        if(w<=0) return
        h=height*360f/w;art=h*ART
        val colors=if(day) intArrayOf(c(0xFF2B47C4),c(0xFF4F6FE8),c(0xFF8FA4F6),c(0xFFF7A98C),c(0xFFFBC4A3),c(0xFFF6DCC8),page)
            else if(rain) intArrayOf(c(0xFF1A2138),c(0xFF26304C),c(0xFF3A4566),c(0xFF5D6888),c(0xFF2A3148),page)
            else intArrayOf(c(0xFF0B0C14),c(0xFF15235F),c(0xFF3460E8),c(0xFFD8503C),c(0xFF8E3A3A),page)
        sky=LinearGradient(0f,0f,0f,art,colors,if(day) floatArrayOf(0f,.22f,.42f,.62f,.76f,.90f,1f) else if(rain) floatArrayOf(0f,.28f,.52f,.70f,.86f,1f) else floatArrayOf(0f,.28f,.5f,.7f,.84f,1f),Shader.TileMode.CLAMP)
        haze=LinearGradient(0f,0f,0f,art,intArrayOf(if(rain) c(0xFFE6EBFF) else Color.WHITE,if(rain) c(0xFFC9D2EE) else c(0xFFF3F5FF),0x00FFFFFF),floatArrayOf(0f,.6f,1f),Shader.TileMode.CLAMP)
    }

    private fun part(start:Float,length:Float)=((ms-start)/length).coerceIn(0f,1f)
    private fun cloud(canvas:Canvas,x:Float,y:Float,size:Float,alpha:Float,length:Float) {
        val t=slide.getInterpolation(part(0f,length))
        canvas.save();canvas.translate(x-26f*(1f-t),y);canvas.scale(size,size)
        paint.shader=null
        // Opaque shapes share one layer so their overlaps do not show.
        canvas.saveLayerAlpha(0f,-4f,190f,66f,(255*alpha*t).toInt())
        paint.color=c(0xFFF8D3C0);canvas.drawRoundRect(12f,40f,178f,62f,11f,11f,paint)
        paint.color=c(0xFFFFF4EE);canvas.drawOval(12f,18f,95f,60f,paint);canvas.drawOval(90f,18f,184f,60f,paint)
        paint.color=c(0xFFFFF8F3);canvas.drawOval(60f,0f,130f,58f,paint)
        canvas.restore();canvas.restore()
    }

    override fun onDraw(canvas:Canvas) {
        if(width<=0) return
        canvas.save()
        canvas.scale(width/360f,width/360f)
        paint.shader=null;paint.color=page
        canvas.drawRect(0f,0f,360f,h,paint)
        paint.shader=sky;paint.alpha=255
        canvas.drawRect(0f,0f,360f,art,paint)
        paint.shader=null
        if(!day && !rain) {
            paint.strokeCap=Paint.Cap.ROUND
            stars.forEachIndexed { i,points ->
                paint.color=Color.argb(50+i*35,255,255,255);paint.strokeWidth=.6f+i*.28f
                canvas.drawPoints(points,paint)
            }
        }
        canvas.save()
        canvas.clipRect(0f,0f,360f,art)
        body.draw(canvas,ms.toFloat())
        canvas.restore()
        if(day) {
            val shine=part(1700f,3000f)
            paint.shader=shaft;paint.alpha=(255*(if(shine<.45f) shine/.45f else 1f-.15f*(shine-.45f)/.55f)).toInt()
            canvas.drawRect(0f,0f,360f,art,paint)
            cloud(canvas,120f,250f,1f,.82f,2600f)
            cloud(canvas,236f,108f,.62f,.7f,3000f)
            cloud(canvas,-12f,342f,.7f,.62f,2600f)
            val dark=1f-meet.getInterpolation(part(0f,2600f))
            paint.shader=null;paint.color=Color.argb((128*dark).toInt(),0,0,0)
        } else {
            if(rain) V7PosterView.drawWetGlass(canvas,h,60)
            val t=meet.getInterpolation(part(0f,SkyBody.HOLD))
            paint.shader=haze;paint.alpha=(255*(if(t<.6f) .3f-.22f*t/.6f else .08f*(1f-(t-.6f)/.4f))).toInt()
        }
        canvas.drawRect(0f,0f,360f,art,paint)
        canvas.restore()
    }
}

/** The moving sun or eclipse of Q-105..Q-113 on its arc, in 360-wide units. Shared by the arrival scene and the home screen (Q-149). */
internal class SkyBody(private val day:Boolean,private val rain:Boolean,home:Boolean=false) {
    companion object {
        const val HOLD=2300f
        /** Everything has settled by now. */
        const val END=3200f
    }
    // On the home screen the moon closes sooner: the bright crescent is thin before it reaches the white title.
    private val hold=if(home) 1700f else HOLD
    private var ms=0f
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val r=if(day) 40f else 116f
    private val clip=Path().apply { addCircle(0f,0f,r,Path.Direction.CW) }
    private val road=PathMeasure(Path().apply {
        if(day) { moveTo(430f,400f);cubicTo(370f,220f,190f,190f,70f,300f) }
        // On the home screen it enters higher, so the bright disc never runs behind the white number.
        else if(home) { moveTo(480f,150f);cubicTo(390f,50f,170f,40f,34f,196f) }
        else { moveTo(450f,300f);cubicTo(390f,70f,170f,40f,34f,196f) }
    },false)
    private val at=FloatArray(2)
    private val travel=PathInterpolator(.33f,0f,.15f,1f)
    private val meet=PathInterpolator(.4f,0f,.2f,1f)
    private val slide=PathInterpolator(.2f,.7f,.2f,1f)
    private fun ring(radius:Float,colors:IntArray,stops:FloatArray)=RadialGradient(0f,0f,radius,colors,stops,Shader.TileMode.CLAMP)
    private fun c(value:Long)=value.toInt()
    private val sun=if(day) ring(r,intArrayOf(c(0xFFFFF1CC),c(0xFFFFF1CC),c(0xFFFFD089),c(0xFFFFAE6B)),floatArrayOf(0f,.55f,.78f,1f))
        else if(rain) ring(r,intArrayOf(c(0xFFF4F0FF),c(0xFFF4F0FF),c(0xFFCFD8FF),c(0xFF9FB0E8)),floatArrayOf(0f,.6f,.8f,1f))
        else ring(r,intArrayOf(c(0xFFFFFAF0),c(0xFFFFFAF0),c(0xFFFFE2C4),c(0xFFFFC29A)),floatArrayOf(0f,.62f,.8f,1f))
    private val halo=if(day) ring(92f,intArrayOf(c(0xCCFFB27A),c(0xCCFFB27A),0x00FFB27A),floatArrayOf(0f,.42f,1f))
        else if(rain) ring(200f,intArrayOf(c(0xCC9FB0E8),c(0xCC9FB0E8),0x009FB0E8),floatArrayOf(0f,.56f,1f))
        else ring(200f,intArrayOf(c(0xCCFFD8B8),c(0xCCFFD8B8),0x00FFD8B8),floatArrayOf(0f,.56f,1f))
    private val corona=if(day) ring(130f,intArrayOf(0x00FFBE82,0x00FFBE82,c(0x8CFFBE82),0x38FF966E,0x00FF966E),floatArrayOf(0f,.353f,.362f,.615f,1f))
        else if(rain) ring(165f,intArrayOf(0x00DCE4FF,0x00DCE4FF,c(0xD9DCE4FF),0x73A0B4F0,0x40788CDC,0x00788CDC),floatArrayOf(0f,.703f,.712f,.739f,.80f,1f))
        else ring(165f,intArrayOf(0x00FFDCC8,0x00FFDCC8,c(0xF2FFDCC8),c(0x80FFAA8C),0x595A82FF,0x005A82FF),floatArrayOf(0f,.703f,.712f,.733f,.788f,1f))
    private val flash=ring(30f,intArrayOf(Color.WHITE,Color.WHITE,c(0xCCFFFAF0),0x55FFE2C4,0x00FFE2C4),floatArrayOf(0f,.1f,.2f,.53f,1f))
    private val glow=ring(601f,if(rain) intArrayOf(c(0xCCEEF2FF),c(0xCCEEF2FF),c(0x88DFE6FF),0x44C9D2EE,0x00C9D2EE)
        else intArrayOf(c(0xCCFFFFFF),c(0xCCFFFFFF),c(0x80FFF6EC),0x33F2F4FF,0x00F2F4FF),floatArrayOf(0f,.15f,.24f,.4f,.6f))
    private val rays=ComposeShader(SweepGradient(0f,0f,IntArray(61) { if(it%5==2) c(0xB3FFF0C8) else if(it%5==4) 0x73FFE0B0 else 0x00FFF3D0 },null),
        RadialGradient(0f,0f,220f,intArrayOf(Color.BLACK,Color.BLACK,c(0x88000000),0),floatArrayOf(0f,.22f,.42f,.9f),Shader.TileMode.CLAMP),PorterDuff.Mode.DST_IN)

    fun draw(canvas:Canvas,time:Float) {
        ms=time
        val go=travel.getInterpolation(part(0f,2400f))
        road.getPosTan(road.length*go,at,null)
        canvas.save()
        canvas.translate(at[0],at[1]);val size=.78f+.22f*go;canvas.scale(size,size)
        if(day) drawDay(canvas) else drawEclipse(canvas)
        canvas.restore()
    }
    private fun part(start:Float,length:Float)=((ms-start)/length).coerceIn(0f,1f)
    private fun disc(canvas:Canvas,shader:Shader,radius:Float,alpha:Float) {
        if(alpha<=0f) return
        paint.shader=shader;paint.alpha=(255*alpha.coerceAtMost(1f)).toInt()
        canvas.drawCircle(0f,0f,radius,paint)
    }

    private fun drawEclipse(canvas:Canvas) {
        val t=meet.getInterpolation(part(0f,hold))
        disc(canvas,glow,425f,if(t<.7f) 1f-.75f*t/.7f else .25f*(1f-(t-.7f)/.3f))
        val bloom=part(0f,hold)
        disc(canvas,halo,200f,1f-bloom*bloom)
        val ringIn=slide.getInterpolation(part(hold-550f,1300f))
        canvas.save();canvas.scale(.9f+.1f*ringIn,.9f+.1f*ringIn);disc(canvas,corona,165f,ringIn);canvas.restore()
        canvas.save()
        canvas.clipPath(clip)
        disc(canvas,sun,r,1f)
        paint.shader=null;paint.color=if(rain) c(0xFF12161F) else c(0xFF09090C)
        // The mask starts 1 unit wider so no bright seam is left at totality.
        canvas.drawCircle(260f*(1f-t),-88f*(1f-t),r+1.5f,paint)
        canvas.restore()
        val f=part(hold-250f,1100f)
        if(f>0f && f<1f) {
            canvas.save();canvas.translate(89f,-75f)
            val scale=if(f<.3f) .5f+.65f*f/.3f else 1.15f-.25f*(f-.3f)/.7f
            canvas.scale(scale,scale);disc(canvas,flash,30f,if(f<.3f) .95f*f/.3f else .95f*(1f-(f-.3f)/.7f));canvas.restore()
        }
    }

    private fun drawDay(canvas:Canvas) {
        val light=part(1400f,1600f)
        canvas.save();val s=.7f+.3f*light;canvas.scale(s,s);canvas.rotate(ms*.006f);disc(canvas,rays,220f,light*.8f);canvas.restore()
        disc(canvas,corona,130f,slide.getInterpolation(part(1300f,1400f)))
        disc(canvas,halo,92f,.45f+.55f*part(0f,2400f))
        disc(canvas,sun,r,1f)
    }
}
