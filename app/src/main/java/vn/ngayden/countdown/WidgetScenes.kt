package vn.ngayden.countdown

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Q-153: one landscape by one hand. Every widget shape shows another place in it, under the same sun, with the same
 * mountains, pines and type, so a resize feels new without looking like another app.
 * Numbers follow docs/design/gate2/widgets-v8-scenes.js, where the drawing was approved.
 */
object WidgetScenes {
    enum class Scene(val vi:String) {
        GROVE("Rừng thông"),RIDGE("Thung lũng"),ECLIPSE("Nhật thực"),AURORA("Cực quang"),DUNES("Đồi cát"),
        RIVER("Dòng sông"),PEAKS("Núi xa"),BAY("Vịnh đá"),HORIZON("Chân trời"),
        /** Behind the layouts picked by hand. */
        LAND("Phong cảnh"),
        /** The Legacy background, Q-158. */
        CARDS("Một thẻ");
        val label get()=tr(vi)
    }

    /** The place that belongs to a shape. */
    fun pick(w:Float,h:Float,count:Int):Scene {
        val r=w/h
        return when {
            h<110f -> if(w<100f) (if(h<54f) Scene.GROVE else Scene.ECLIPSE) else if(r<2.4f && w<190f) Scene.GROVE else Scene.RIDGE
            r>=1.1f -> if(r>=1.6f || h>215f && w<300f) (if(min(count,columns(w))<2) Scene.RIDGE else Scene.HORIZON) else if(h<=250f) Scene.DUNES else Scene.BAY
            r<.76f -> if(w<170f || r<.42f) Scene.AURORA else Scene.PEAKS
            w<185f -> Scene.ECLIPSE
            w>=240f && w<330f -> Scene.BAY
            else -> Scene.RIVER
        }
    }
    private fun columns(w:Float)=((w-(w*.06f).coerceIn(16f,26f))/(if(w>=400f) 100 else 82)).toInt().coerceIn(1,4)

    /**
     * Q-158, Q-165: one frame for all backgrounds, after the Countdown widgets on iOS. The shapes iOS does not have (tall, low, three
     * cells wide) take the nearest of them, cut into cells of one height. On a landscape the nearest day always keeps a card of its own.
     */
    internal fun plan(events:List<Event>,w:Float,h:Float,style:WidgetStyle,expand:Boolean,scenic:Boolean,glass:Int):WidgetRenderer.Plan {
        val n=events.size
        val auto=when {
            w<185f && h<220f -> WidgetStyle.SINGLE
            // Too low for a card beside a list: whole lines keep names and numbers large.
            h<92f && w<230f -> WidgetStyle.LIST
            n==2 && (!scenic || w>=h*1.2f) -> WidgetStyle.PAIR
            scenic || w>=h*1.2f -> WidgetStyle.HERO
            else -> WidgetStyle.LIST
        }
        // A layout picked by hand stays as long as its cells can hold a name and a number.
        val mode=if(n==1) WidgetStyle.SINGLE else when(style) {
            WidgetStyle.LIST -> if(h>=88f) style else auto
            WidgetStyle.HERO -> if(w>=185f || scenic && h>=220f) style else auto
            WidgetStyle.PAIR -> if(w>=185f || h>=136f) style else auto
            WidgetStyle.GRID -> if(w>=170f && h>=112f) style else auto
            WidgetStyle.AUTO -> auto
            else -> if(expand && h>=216f) auto else WidgetStyle.SINGLE
        }
        fun cells(from:Int,count:Int,x:Float,y:Float,cw:Float,ch:Float,role:WidgetRenderer.Role)=List(count) { WidgetRenderer.Slot(events[from+it],x,y+it*ch,cw,ch,role) }
        val row=WidgetRenderer.Role.COMPACT;val cell=WidgetRenderer.Slot(events[0],0f,0f,w,h).role
        val slots=when(mode) {
            WidgetStyle.LIST -> {
                val narrow=w<185f;val count=min(n,(h/(if(narrow) 88f else if(h<79f) 27f else if(h<92f) 39.5f else 44f)).toInt()).coerceAtLeast(1)
                cells(0,count,0f,0f,w,h/count,if(narrow || h/count>84f) cell else row)
            }
            WidgetStyle.HERO -> if(w>=h*1.2f) { 
                // The list keeps the margin of the card beside it, so its first number is no closer to the edge than to the next one.
                val inset=if(h<112f) 0f else 4f
                val count=min(n-1,((h-2*inset)/(if(h<112f) 34f else 41.5f)).toInt().coerceAtLeast(1));val split=w*(if(w<230f) .365f else .4f)
                cells(0,1,0f,0f,split,h,cell)+cells(1,count,split,inset,w-split,(h-2*inset)/count,row)
            } else {
                // A narrow card stands tall enough for its sky.
                val top=if(w<185f) w*1.36f else max(if(scenic) 104f else 120f,h*.4f)
                val count=min(n-1,((h-top)/46).toInt()).coerceAtLeast(1);val step=min(58f,(h-top)/count)
                cells(0,1,0f,0f,w,h-count*step,cell)+cells(1,count,0f,h-count*step,w,step,row)
            }
            WidgetStyle.PAIR -> if(w>=h*1.2f) List(2) { WidgetRenderer.Slot(events[it],it*w/2,0f,w/2,h) } else cells(0,2,0f,0f,w,h/2,cell)
            WidgetStyle.GRID -> {
                val across=if(w>=330f && n>2) 3 else 2;val down=min((n+across-1)/across,(h/100).toInt().coerceAtLeast(1));val shown=min(n,across*down)
                List(shown) { i -> val line=i/across;val here=min(across,shown-line*across);WidgetRenderer.Slot(events[i],(i-line*across)*w/here,line*h/down,w/here,h/down) }
            }
            else -> cells(0,1,0f,0f,w,h,cell)
        }
        return WidgetRenderer.Plan(slots,mode,n-slots.size,null,if(scenic) pick(w,h,n) else Scene.CARDS,glass)
    }

    internal fun texts(plan:WidgetRenderer.Plan,w:Float,h:Float,theme:WidgetTheme,clock:Clock)=
        Board(w,h,theme,plan.glass,null,1f,clock).apply { draw(plan) }.items

    internal fun draw(image:Bitmap,plan:WidgetRenderer.Plan,w:Float,h:Float,theme:WidgetTheme,progress:ProgressStyle,clock:Clock,onClock:((WidgetRenderer.PosterText)->Unit)?,context:Context?=null) =
        Board(w,h,theme,plan.glass,image,image.width/w,clock,progress,onClock,context).draw(plan)
    /** Q-182: what a checklist shows where. The heading, with its plus, only where it takes no task away. */
    internal class TaskPlan(val rows:List<Pair<StudyPlan.Task,RectF>>,val total:Int,val head:RectF?,val add:RectF?,val x:Float,val narrow:Boolean) {
        private val side=rows.minOfOrNull { min(it.second.height(),2*x) } ?: 0f
        val ring=side*.2f
        /** The square that ticks a row, around its ring. */
        fun tick(row:RectF)=RectF(x-side/2,row.centerY()-side/2,x+side/2,row.centerY()+side/2)
    }
    internal fun plan(tasks:List<StudyPlan.Task>,w:Float,h:Float):TaskPlan {
        val narrow=w<170f
        val head=if(h>=150f) RectF(0f,0f,w,40f) else null
        val top=head?.bottom ?: 6f;val room=h-top-6f
        // Names of two lines take a higher row.
        val least=if(narrow && h>=90f && tasks.any { it.name.length*6.8f>w-50f }) 48f else 40f
        val count=min(tasks.size,(room/least).toInt().coerceAtLeast(1))
        val step=if(count==0) 0f else (room/count).let { if(it>66f) 54f else it }
        val from=if(head!=null) top else (h-count*step)/2
        return TaskPlan(List(count) { i -> tasks[i] to RectF(0f,from+i*step,w,from+(i+1)*step) },tasks.size,head,head?.let { RectF(w-48f,0f,w,44f) },if(w<110f) 17f else if(narrow) 20f else 26f,narrow)
    }
    internal fun draw(image:Bitmap,plan:TaskPlan,w:Float,h:Float,theme:WidgetTheme,glass:Int,clock:Clock,context:Context?,finished:Boolean) =
        Board(w,h,theme,glass,image,image.width/w,clock,context=context).tasks(plan,if(finished) "Xong hết rồi" else "Chưa có việc nào",listOf("Chạm để thêm việc","Thêm việc"),finished)
    /** A widget without a day: the land it will show, and what to do. */
    internal fun drawEmpty(image:Bitmap,w:Float,h:Float,theme:WidgetTheme,glass:Int,clock:Clock,context:Context?) =
        Board(w,h,theme,glass,image,image.width/w,clock,context=context).tasks(TaskPlan(emptyList(),0,null,null,0f,w<170f),"Chưa có sự kiện",listOf("Chạm để chọn sự kiện","Chọn sự kiện"),false)
    internal fun texts(plan:TaskPlan,w:Float,h:Float,theme:WidgetTheme,clock:Clock)=Board(w,h,theme,0,null,1f,clock).apply { tasks(plan,"",emptyList(),false) }.items

    /** Main colours of the wallpaper. Needs no permission; the picture itself stays out of reach, so a widget cannot blur or bend it. */
    private fun wallpaper(context:Context):IntArray? = if(Build.VERSION.SDK_INT<27) null else runCatching {
        WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.let { listOfNotNull(it.primaryColor,it.secondaryColor,it.tertiaryColor).map { c -> c.toArgb() }.toIntArray() }
    }.getOrNull()

    internal fun backdrop(image:Bitmap,w:Float,h:Float,theme:WidgetTheme)=Board(w,h,theme,0,image,image.width/w).land()

    private fun rgb(value:Int,alpha:Float=1f)=(value and 0xffffff) or ((alpha*255).roundToInt().coerceIn(0,255) shl 24)
    private fun mix(a:Int,b:Int,t:Float)=Color.rgb((Color.red(a)*(1-t)+Color.red(b)*t).roundToInt(),
        (Color.green(a)*(1-t)+Color.green(b)*t).roundToInt(),(Color.blue(a)*(1-t)+Color.blue(b)*t).roundToInt())
    /** Same sequence as the sketch, so mountains and stars stand where they were approved. */
    private class Dice(seed:Int) { private var s=seed*7919L%2147483647;operator fun invoke():Float { s=s*16807%2147483647;return s/2147483647f } }
    private class Stops(vararg stops:Pair<Float,Int>) { val at=FloatArray(stops.size) { stops[it].first };val colors=IntArray(stops.size) { stops[it].second } }
    private class Palette(val sky:Stops,val glow:Stops,val far:Pair<Int,Int>,val mid:Pair<Int,Int>,val near:Pair<Int,Int>,base:Int) { val base=rgb(base) }
    // Q-217: the night of the app itself, dark blue to bright blue to red-orange, instead of a purple one of its own.
    private val night=Palette(Stops(0f to rgb(0x080c26),.55f to rgb(0x2446c4),1f to rgb(0x9c4032)),
        Stops(0f to rgb(0xffe6c8,.98f),.25f to rgb(0xff8f5e,.84f),.6f to rgb(0xc7452f,.32f),1f to rgb(0x5a2030,0f)),
        0x9c4638 to 0x24388f,0x45222f to 0x14205a,0x140e1c to 0x070a20,0x070a20)
    private val noon=Palette(Stops(0f to rgb(0xa9c9f6),.5f to rgb(0xd9e6fb),1f to rgb(0xffe6cf)),
        Stops(0f to rgb(0xffd696),.35f to rgb(0xffba8c,.75f),1f to rgb(0xffcdaa,0f)),
        0xf4c2b0 to 0xb7c6ec,0xdbb6c9 to 0xa3b7e6,0xc9b2d2 to 0xc3d1f3,0xd3def6)
    private val rainy=Palette(Stops(0f to rgb(0x2a3657),1f to rgb(0x525f85)),
        Stops(0f to rgb(0xffbe96,.5f),.4f to rgb(0xf09682,.22f),1f to rgb(0xc896a0,0f)),
        0x888ba6 to 0x64739a,0x626c8f to 0x48567d,0x3a4566 to 0x29344f,0x29344f)
    /** Height of a digit in the phone's own font, as a part of its text size. */
    private val phoneDigit by lazy { Rect().let { TextPaint().apply { textSize=1000f;typeface=DawnArt.semiboldTypeface }.getTextBounds("0",0,1,it);(it.height()/1000f).takeIf { r -> r>.3f } ?: .711f } }

    private const val DARK_CARD=0xff1c1c1e.toInt()
    /** "Hôm nay" beside digits of the same row. */
    private const val WORD=.62f
    /** A name that lacks a hair for its line may go down to this. */
    private const val LEAST=11.8f
    /** Q-146: nothing smaller than this for a name, and [NOTE] for a unit or a date; ColorOS shrinks widgets further. */
    private const val READ=12f
    private const val NOTE=11.5f
    /** The same as drawable/widget_ticked, which answers the tap before the widget is drawn anew. */
    private const val TICKED=0xffff7a5c.toInt()
    private const val TICK=0xff1b1033.toInt()
    private const val LATE=0xffff9a88.toInt()
    private const val LATE_DAY=0xffb3261e.toInt()
    private const val LEFT=0
    private const val RIGHT=1
    private const val MIDDLE=2
    /** [dates] from the longest wording to the shortest. */
    private data class Entry(val event:Event,val title:String,val count:String,val unit:String,val past:Boolean,val dates:List<String>,
        val ends:Long?,val near:Float,val chip:Weather.Day?,val rest:String="") { val word get()=unit.isEmpty() }

    private class Board(val w:Float,var h:Float,theme:WidgetTheme=WidgetTheme.NIGHT,val glass:Int=0,val image:Bitmap?=null,val k:Float=1f,
        val clock:Clock=Clock.systemDefaultZone(),val progress:ProgressStyle=ProgressStyle.BAR,val onClock:((WidgetRenderer.PosterText)->Unit)?=null,val context:Context?=null) {
        val items=mutableListOf<WidgetRenderer.PosterText>()
        private var c:Canvas?=image?.let { bitmap -> Canvas(bitmap).apply { scale(bitmap.width/w,bitmap.height/h) } }
        private val day=theme==WidgetTheme.DAY
        private val rain=theme==WidgetTheme.RAIN
        private val dark=!day && !rain
        private val scenic=theme!=WidgetTheme.LEGACY
        private val tone=if(day) noon else if(rain) rainy else night
        private var fg=if(day) 0xff1b2239.toInt() else 0xfffaf7f4.toInt()
        private var soft=rgb(fg,if(day) .84f else .88f)
        private val lens=glass>0
        private val mark=(glass/25-1).coerceIn(0,3)
        private val tint=if(day) 0xf1f5ff else if(rain) 0x1f2a48 else 0x0d1030
        /** Glass: how much of the pane stays in front of the wallpaper, the same all over (Q-192). */
        private var body=if(lens) thick(tint,fg) else 1f
        private var round=min(22f,h*.27f)
        private var digit=phoneDigit
        private var fonts:Array<Typeface>?=null
        private var shadow=rgb(0x06081c,.75f)
        private val whole=h
        private val wide=w>=240f
        private var dye:Shader?=null
        /** A first run that only finds out where the words stand. */
        private var dry=false
        private val p=Paint(Paint.ANTI_ALIAS_FLAG)

        /** How solid a pane of [color] under words in [ink] has to be. On a wallpaper that swallows the words it gets thicker, up to a point. */
        private fun thick(color:Int,ink:Int,least:Float=4.5f):Float {
            var a=floatArrayOf(.82f,.68f,.54f,.42f)[mark];val dark=Color.luminance(ink)<.5f
            val worst=context?.let(::wallpaper)?.let { if(dark) it.minBy(Color::luminance) else it.maxBy(Color::luminance) } ?: return a
            fun contrast(a:Float):Float { val x=Color.luminance(mix(worst,color,a))+.05f;val y=Color.luminance(ink)+.05f;return max(x,y)/min(x,y) }
            while(a<.88f && contrast(a)<least) a+=.02f
            return a
        }

        // ---- brushes
        private val THREAD=if(day) Stops(0f to rgb(0x2f48d8),.4f to rgb(0x8a5be0),.75f to rgb(0xff7a5c),1f to rgb(0xe7a35c))
            else Stops(0f to rgb(0x3d5bff),.4f to rgb(0xb45be0),.75f to rgb(0xff7a5c),1f to rgb(0xffc9a8))
        private fun ink(color:Int)=p.apply { reset();isAntiAlias=true;this.color=color }
        private fun ink(shader:Shader)=ink(Color.BLACK).apply { this.shader=shader }
        private fun pen(color:Int,width:Float)=ink(color).apply { style=Paint.Style.STROKE;strokeWidth=width;strokeCap=Paint.Cap.ROUND }
        private fun fade(x0:Float,y0:Float,x1:Float,y1:Float,s:Stops)=LinearGradient(x0,y0,x1,y1,s.colors,s.at,Shader.TileMode.CLAMP)
        private fun fade(x0:Float,y0:Float,x1:Float,y1:Float,from:Int,to:Int)=LinearGradient(x0,y0,x1,y1,from,to,Shader.TileMode.CLAMP)
        private fun halo(x:Float,y:Float,r:Float,s:Stops)=RadialGradient(x,y,r.coerceAtLeast(.1f),s.colors,s.at,Shader.TileMode.CLAMP)
        private fun Canvas.oval(x:Float,y:Float,rx:Float,ry:Float,s:Stops,strength:Float=1f) {
            save();translate(x,y);scale(rx,ry);drawCircle(0f,0f,1f,ink(halo(0f,0f,1f,s)).apply { alpha=(255*strength).roundToInt() });restore()
        }
        private fun Canvas.glow(x:Float,y:Float,r:Float,s:Stops)=drawCircle(x,y,r,ink(halo(x,y,r,s)))
        private fun pill(x:Float,y:Float,w:Float,h:Float,r:Float)=Path().apply { addRoundRect(RectF(x,y,x+w,y+h),r,r,Path.Direction.CW) }
        /** Draws the picture inside the card; nothing to do when only the texts are asked for. */
        private fun art(paint:(Canvas)->Unit) {
            val c=c ?: return
            // Q-193: glass is behind what the widget shows, never over it. The land is drawn once without its sun: where the two pictures differ stands the sun.
            val bare=if(lens) image?.let { image ->
                sunless=true;c.save();paint(c);c.restore();sunless=false
                IntArray(image.width*image.height).also { image.getPixels(it,0,image.width,0,0,image.width,image.height) }
            } else null
            c.save()
            if(bare==null) c.clipPath(pill(0f,0f,w,whole,round)) // the pane rounds itself
            paint(c)
            c.restore()
            // A hairline keeps the edge visible on a black wallpaper.
            if(bare!=null) c.slab(bare) else if(dark) c.drawPath(pill(.6f,.6f,w-1.2f,whole-1.2f,round),pen(rgb(0xffffff,.14f),1.2f))
        }
        private var sunless=false
        /** The discs of the suns. On glass they are solid all over: against a dark wood the black one hardly differs from the land without it (BUG-101). */
        private val discs=mutableListOf<Triple<Float,Float,Float>>()

        // ---- one landscape
        private fun Canvas.air(paint:Paint)=drawRect(0f,0f,w,h,paint)
        private fun Canvas.sky(x:Float,y:Float,rx:Float,ry:Float,high:Float=h,near:Float=1f) {
            air(ink(fade(0f,0f,0f,high,tone.sky)))
            if(dark) stars(0f,w,y*.72f,(w*y/520).roundToInt()+8,21)
            oval(x,y,rx,ry,tone.glow,.62f+.38f*near)
        }
        private fun Canvas.stars(x:Float,width:Float,height:Float,n:Int,seed:Int) {
            val q=Dice(seed)
            repeat(n) { val a=.25f+q()*.6f;val r=.35f+q()*.6f;drawCircle(x+q()*width,q()*height,r,ink(rgb(0xffffff,a))) }
        }
        /** Land catches the light of the sun: [first] near it, [second] away from it. */
        private fun Pair<Int,Int>.lit(x:Float):Shader {
            val u=x/w;val near=rgb(first);val far=rgb(second)
            return fade(0f,0f,w,0f,Stops(0f to far,(u-.3f).coerceIn(.01f,.9f) to far,u.coerceIn(.05f,.95f) to near,(u+.27f).coerceIn(.1f,.99f) to far,1f to far))
        }
        private fun between(a:Pair<Int,Int>,b:Pair<Int,Int>,t:Float)=mix(a.first,b.first,t) to mix(a.second,b.second,t)
        /** Q-157: how close the day is, by the days left and not by when the event was made. 0 a year ahead, 1 on the day. */
        private fun near(e:Event):Float {
            val left=(Countdown.occurrence(e,clock).instant.toEpochMilli()-clock.millis())/86400000f
            return if(left<=0f) 1f else (1-ln(1+left)/ln(366f)).coerceIn(0f,1f)
        }
        private fun phase(e:Entry)=if(progress==ProgressStyle.NONE) 1f else e.near
        private fun lift(e:Entry)=.45f+.45f*phase(e)
        /** The ring of totality closes in the last days. A dotted arc outside it when the progress is set to dots. */
        private fun Canvas.rim(x:Float,y:Float,r:Float,width:Float,color:Int,e:Entry) {
            val a=if(dark) ((phase(e)-.62f)/.38f).coerceIn(0f,1f) else if(rain) .3f+.7f*phase(e) else 1f
            if(a>0f) drawCircle(x,y,r,pen(rgb(color,a),width))
            if(progress==ProgressStyle.CONSTELLATION) drawArc(x-r-width*2.2f,y-r-width*2.2f,x+r+width*2.2f,y+r+width*2.2f,-90f,360*max(.02f,e.near),false,
                pen(color,width*.8f).apply { pathEffect=DashPathEffect(floatArrayOf(.1f,width*2.6f),0f) })
        }
        /** The burning disc itself. */
        private fun Canvas.fire(x:Float,y:Float,r:Float) = drawCircle(x,y,r,ink(halo(x+r*.3f,y-r*.3f,r*1.5f,Stops(0f to rgb(0xfff4dc),.55f to rgb(0xffd596),1f to rgb(0xff9f5e)))))
        /** How far the sun, its moon or its clouds reach beyond the radius. */
        private fun reach(e:Entry,sign:Boolean=false)=(1-phase(e)).let { left -> if(day) 1+.5f*min(1f,left*2.6f) else if(rain) 1.12f else if(!sign) 1+.565f*left else 1+.3f*left }
        /** Night: the moon slides over the sun until only the ring is left. Day: clouds give the sun free. Rain: a light that breaks through.
         * Only the small ones in front of a row carry the icon ([sign]); in the picture nothing stands before the sun (Q-205). */
        private fun Canvas.sun(x:Float,y:Float,r:Float,e:Entry,strong:Float=1f,sign:Boolean=false) {
            if(sunless) return
            val near=phase(e);val width=(r*.1f).coerceIn(1.3f,2.6f)
            if(rain) {
                if(strong<.5f && !sign) {
                    val drop=Path().apply { moveTo(x,y-r);cubicTo(x+r*.3f,y-r*.45f,x+r*.72f,y-r*.05f,x+r*.72f,y+r*.32f);arcTo(RectF(x-r*.72f,y-r*.4f,x+r*.72f,y+r*1.04f),0f,180f);cubicTo(x-r*.72f,y-r*.05f,x-r*.3f,y-r*.45f,x,y-r);close() }
                    // It fills as the day comes.
                    val level=y+r*1.04f-r*2.04f*(.12f+.88f*near)
                    drawPath(drop,ink(rgb(0xb9c9f2,.26f)))
                    save();clipPath(drop);drawRect(x-r,level,x+r,y+r*1.1f,ink(fade(0f,level,0f,y+r,rgb(0xffe2c0),rgb(0xffb98a))));restore()
                    drawPath(drop,pen(rgb(0xe6ecff,.7f),1.1f));return
                }
                val l=r*(1.25f+.6f*near)
                glow(x,y,l,Stops(0f to rgb(0xffecd6,(.5f+.5f*near)*strong),.5f to rgb(0xffdcc3,(.3f+.4f*near)*strong),1f to rgb(0xffdcc3,0f)))
                if(sign || strong<1f) { drawCircle(x,y,r*.9f,ink(rgb(0x263252,.8f)));drawCircle(x,y,r*.9f,pen(rgb(0xffe2cc,.3f+.7f*near),width)) }
                if(sign) icon(e,x,y,r*1.05f,0x263252)
                return
            }
            if(day) {
                glow(x,y,r*1.8f,Stops(0f to rgb(0xfff0cd,strong),.55f to rgb(0xffbe78,.7f*strong),1f to rgb(0xffaa6e,0f)))
                drawCircle(x,y,r,ink(rgb(0xfffaf0)));rim(x,y,r,width,rgb(0xff9a5c),e);discs+=Triple(x,y,r)
                clouds(x,y,r,near);if(sign) icon(e,x,y,r*1.12f,0xfffaf0);return
            }
            // The moon climbs from below, the sun stands above it until both are one. With an icon the moon is the larger part.
            val away=(1-near)*(if(sign) .6f else 1.45f)*r;val size=if(sign) r else r*(.84f+.16f*near)
            val sx=x+away*.3f;val sy=y-away*.4f;val mx=x-away*.3f;val my=y+away*.4f
            glow(sx,sy,size*(1.4f+.7f*strong),Stops(0f to rgb(0xffdcb4,.9f*strong),.47f to rgb(0xffbe8c,.8f*strong),1f to rgb(0xff785a,0f)))
            if(away>.4f) fire(sx,sy,size)
            drawCircle(mx,my,size,ink(rgb(0x0a0c22)));discs+=Triple(mx,my,size)
            rim(mx,my,size,width,rgb(0xffeccf),e)
            if(sign) { if(near<.62f) drawCircle(mx,my,size,pen(rgb(0xffeccf,.28f),1f));icon(e,mx,my,size*1.12f,0x0a0c22) }
        }
        /** Clouds before the sun: closed a year ahead, drifting apart, gone on the day. */
        private fun Canvas.clouds(x:Float,y:Float,r:Float,near:Float) {
            val a=min(1f,(1-near)*2.6f)
            if(a<.03f) return
            val go=near*near*.6f
            puff(x-r*(.46f+go*1.2f),y-r*(.28f+go*.2f),r*.66f,a*.95f)
            puff(x+r*(.52f+go*1.3f),y+r*(.1f-go*.25f),r*.72f,a*.97f)
            puff(x-r*(.18f+go*.8f),y+r*(.5f+go*.12f),r*.9f,a)
        }
        /** A cloud elsewhere in the sky, thinner as the day comes. */
        /** One jagged layer, lower towards the sun at [x]. [low]: its foot there. */
        private fun Canvas.range(x:Float,seed:Int,amp:Float,ex:Float,jag:Float,step:Float,low:Float,high:Float,fill:Shader) {
            val q=Dice(seed);val path=Path().apply { moveTo(-4f,h+4) };var up=false;var at=-4f
            while(at<=w+step) {
                val t=min(1f,abs(at-x)/(w*.5f));up=!up
                path.lineTo(at,low-high*amp*t.pow(ex)-jag*high*(if(up) .4f+q()*.6f else q()*.25f)*min(1f,t*4+.15f))
                at+=step*(.7f+q()*.6f)
            }
            path.lineTo(w+8,h+4);path.close()
            drawPath(path,ink(fill))
        }
        private fun Path.pine(x:Float,y:Float,high:Float) {
            val half=high*.18f
            moveTo(x,y-high)
            for(i in 1..4) { val t=i/4f;val s=half*(.35f+.65f*t);lineTo(x+s,y-high+high*t*.94f);if(i<4) lineTo(x+s*.46f,y-high+high*t*.9f) }
            lineTo(x,y)
            for(i in 4 downTo 1) { val t=i/4f;val s=half*(.35f+.65f*t);if(i<4) lineTo(x-s*.46f,y-high+high*t*.9f);lineTo(x-s,y-high+high*t*.94f) }
            close()
        }
        /** A row of pines, lower around the sun at [x]. */
        private fun Canvas.pines(n:Int,y:Float,lo:Float,hi:Float,seed:Int,fill:Paint,x:Float?=null) {
            val q=Dice(seed);val path=Path()
            for(i in 0..n) {
                val at=(i+q()*.7f-.3f)*w/n
                val t=if(x==null) 1f else (abs(at-x)/(w*.42f)).coerceIn(.3f,1f)
                path.pine(at,y,(lo+(hi-lo)*q())*t)
            }
            drawPath(path,fill)
        }
        /** The rain thins out as the day comes, and stops on it. */
        private fun Canvas.showers(e:Entry?=null) {
            if(!rain) return
            val q=Dice(94)
            repeat((w*h/360*(if(e==null) 1f else min(1f,(1-phase(e))*1.9f))).roundToInt()) {
                val x=q()*w;val y=-8+q()*h;val l=11+q()*11;val width=.5f+q()*.4f
                drawLine(x,y,x-l*.16f,y+l,pen(rgb(0xdfe7ff,.26f*(.6f+q()*.7f)),width))
            }
        }
        private fun Canvas.mist(y:Float,a:Float,ry:Float,x:Float=w/2) {
            val color=if(day) 0xffffff else if(rain) 0xd6e0f2 else 0xb8765e
            oval(x,y,w*.72f,ry,Stops(0f to rgb(color,if(dark) a*.8f else a),1f to rgb(color,0f)))
        }
        /** Mirrors the scene above [y], darker further down. */
        private fun Canvas.water(y:Float,strength:Float) {
            val image=image ?: return
            val high=min(y,h-y)
            if(high<2f) return
            val rows=(high*k).roundToInt();val top=((y-high)*k).roundToInt().coerceIn(0,image.height-1)
            val mirror=Bitmap.createBitmap(image,0,top,image.width,rows.coerceIn(1,image.height-top),Matrix().apply { setScale(1f,-1f) },false)
            drawBitmap(mirror,null,RectF(0f,y,w,y+high),Paint(Paint.FILTER_BITMAP_FLAG))
            mirror.recycle()
            drawRect(0f,y,w,h,ink(fade(0f,y,0f,y+high,rgb(tone.base,strength*.5f),rgb(tone.base,if(day) .72f else .86f))))
            if(y+high<h) drawRect(0f,y+high-1,w,h,ink(tone.base))
            val q=Dice(5)
            for(i in 0 until 9) {
                val at=y+3+(i/9f).pow(1.5f)*high*.8f;val l=w*(.12f+q()*.3f);val x=q()*w-l/2
                drawRoundRect(x,at,x+l,at+.9f,.45f,.45f,ink(rgb(0xffffff,if(day) .4f else .1f)))
            }
        }
        /** A white cloud with a pale blue belly. */
        private fun Canvas.puff(x:Float,y:Float,s:Float,a:Float=1f) {
            val cloud=Path().apply {
                addCircle(x-s*.62f,y+s*.06f,s*.36f,Path.Direction.CW);addCircle(x-s*.08f,y-s*.2f,s*.52f,Path.Direction.CW)
                addCircle(x+s*.55f,y+s*.02f,s*.42f,Path.Direction.CW);addRoundRect(RectF(x-s*.98f,y,x+s*.97f,y+s*.44f),s*.22f,s*.22f,Path.Direction.CW)
            }
            drawPath(cloud,ink(rgb(0xffffff,a)).apply { setShadowLayer(5f,0f,2f,rgb(0x7896c8,.28f*a)) })
            save();clipPath(cloud)
            drawRect(x-s*1.1f,y,x+s*1.1f,y+s*.5f,ink(fade(0f,y,0f,y+s*.46f,rgb(0xbed4f6,0f),rgb(0xb0caf2,.75f*a))))
            restore()
        }
        private fun Canvas.bead(x:Float,y:Float,r:Float,a:Float=1f) {
            drawCircle(x,y,r,ink(fade(x,y-r,x,y+r,Stops(0f to rgb(0x080e24,.42f*a),.55f to rgb(0x8ca0c8,.16f*a),1f to rgb(0xebf2ff,.6f*a)))))
            drawArc(x-r*.96f,y-r*.96f,x+r*.96f,y+r*.96f,198f,117f,false,pen(rgb(0xffffff,.55f*a),max(.4f,r*.09f)))
            if(r>1.6f) drawCircle(x-r*.34f,y-r*.4f,r*.16f,ink(rgb(0xffffff,.9f*a)))
        }

        // ---- liquid glass
        /**
         * Q-192: the whole widget is one pane of glass, as sheer as the step says, so the wallpaper comes through everywhere alike; its thick
         * edge bends the land. The light lies on the face of the pane, there is no bright rim. The sun stands in front of it, sharp and solid.
         */
        private fun Canvas.slab(bare:IntArray) {
            val image=image ?: return
            val look=LiquidGlass.look(glass);val pw=image.width;val ph=image.height
            val from=IntArray(pw*ph);image.getPixels(from,0,pw,0,0,pw,ph);plain=from;val out=IntArray(pw*ph)
            val r=round*k
            // Up to a third of the edge it squeezes the land; from half on it draws a sun near the edge out into a column.
            val band=min(18*k,min(pw,ph)*.2f);val bend=band*min(.32f,look.bend/100)
            fun spot(x:Float,y:Float)=y.roundToInt().coerceIn(0,ph-1)*pw+x.roundToInt().coerceIn(0,pw-1)
            fun solid(at:Int):Float {
                val a=from[at];val b=bare[at];if(a==b) return 0f
                val px=at%pw+.5f;val py=at/pw+.5f;if(discs.any { (x,y,r) -> hypot(px-x*k,py-y*k)<r*k-1f }) return 1f
                return min(1f,max(max(abs((a shr 16 and 255)-(b shr 16 and 255)),abs((a shr 8 and 255)-(b shr 8 and 255))),abs((a and 255)-(b and 255)))/42f)
            }
            // The film of frost and the light on the face of the pane. They lie behind the sun as well, so it keeps its colours.
            val pale=if(scenic) day else paper==Color.WHITE;val film=if(pale) .1f else .05f;val face=if(pale) .3f else .12f;val ux=.55f*pw;val uy=.9f*ph;val far=ux*ux+uy*uy
            fun veil(x:Int,y:Int):Float {
                val u=((x*ux+y*uy)/far).coerceIn(0f,1f)
                return film+face*(if(u<.34f) 1-u/.34f*.58f else if(u<.52f) .42f-(u-.34f)/.18f*.3f else .12f+(u-.52f)/.48f*.18f)
            }
            for(j in 0 until ph) for(i in 0 until pw) {
                val dx=i+.5f-pw/2f;val dy=j+.5f-ph/2f
                val qx=abs(dx)-(pw/2f-r);val qy=abs(dy)-(ph/2f-r)
                if(max(qx,qy)<r-band && min(qx,qy)<0f) {
                    val at=j*pw+i;val s=solid(at)
                    out[at]=mix(from[at],0xffffff,veil(i,j)*(1-s)) and 0xffffff or ((255*(body+(1-body)*s)).roundToInt() shl 24);continue
                }
                val ax=max(qx,0f);val ay=max(qy,0f);val l=hypot(ax,ay)
                val inside=r-l-min(max(qx,qy),0f)
                if(inside<-.5f) continue
                val nx=if(l>.001f) ax/l*sign(dx) else if(qx>qy) sign(dx) else 0f
                val ny=if(l>.001f) ay/l*sign(dy) else if(qx>qy) 0f else sign(dy)
                val t=(1-inside/band).coerceIn(0f,1f);val push=t*t*bend
                val at=spot(i-nx*push,j-ny*push);val s=solid(at);val here=mix(from[at],0xffffff,veil(i,j)*(1-s))
                // Glass is denser where one looks through its edge: a little lighter towards the light, a little darker away from it.
                val turn=(-nx*.5f-ny*.86f)*t*t;val tone=if(turn>0f) mix(here,0xffffff,turn*.12f) else mix(here,0,-turn*.2f)
                out[j*pw+i]=tone and 0xffffff or (((body+(1-body)*max(.35f*t*t,s))*min(1f,inside+.5f)*255).roundToInt() shl 24)
            }
            image.setPixels(out,0,pw,0,0,pw,ph)
            drawPath(pill(.5f,.5f,w-1f,whole-1f,round-.5f),pen(rgb(0xffffff,if(pale) .24f else .12f),1f))
        }

        // ---- one way of setting type
        // Q-218: 800 is a number. On a landscape it is thin and in the colour of the words, as on the home screen; the event keeps its colour in its sign.
        private fun pen(size:Float,weight:Int,color:Int=fg)=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize=size;this.color=color;isSubpixelText=true;isLinearText=true
            val own=fonts
            typeface=if(scenic && weight>=800) (if(size<22f) Typeface.DEFAULT else DawnArt.lightTypeface) else if(own!=null) own[if(weight>=600) 0 else 1] else if(weight>=600) DawnArt.semiboldTypeface else if(weight==500) DawnArt.mediumTypeface else Typeface.DEFAULT
        }
        private fun wide(text:String,size:Float,weight:Int=400)=pen(size,weight).measureText(text)
        /** Text on the baseline [base]: shrinks to [least] before anything is cut. Returns its width. */
        private fun text(kind:String,value:String,x:Float,base:Float,size:Float,weight:Int=400,room:Float=1e4f,least:Float=.86f,align:Int=LEFT,
            color:Int=fg,shade:Boolean=false,ends:Long?=null,marker:Int?=null):Float {
            val sample=if(ends!=null) "88:88:88" else value
            val ink=pen(size,weight,color)
            var shown=value
            val full=ink.measureText(sample)
            if(full>room) {
                ink.textSize*=max(if(ends!=null) .3f else least,room/full)
                if(ink.measureText(sample)>room+.5f) shown=TextUtils.ellipsize(value,ink,room,TextUtils.TruncateAt.END).toString()
            }
            if(shade && !day) ink.setShadowLayer(4f,0f,1f,shadow)
            val m=ink.measureText(if(ends!=null) sample else shown)
            val left=if(align==RIGHT) x-m else if(align==MIDDLE) x-m/2 else x
            put(WidgetRenderer.PosterText(kind,shown,RectF(left,base+ink.ascent(),left+m+(if(ends!=null) 1f else 0f),base+ink.descent()),ink,ends,marker,align==RIGHT),left,base)
            return m
        }
        private fun put(item:WidgetRenderer.PosterText,x:Float,base:Float) {
            items+=item
            if(dry) return
            if(item.deadline!=null && onClock!=null) { onClock.invoke(item);return }
            val c=c ?: return
            // Whatever the wallpaper does behind the glass, the text brings its own quiet ground.
            if(lens) c.drawText(item.text,x,base,TextPaint(item.ink).apply { shader=null;setShadowLayer(6f,0f,0f,if(!scenic) rgb(if(Color.luminance(fg)<.5f) 0xffffff else 0,.4f) else if(day) rgb(0xffffff,.9f) else rgb(0x070922,.75f)) })
            c.drawText(item.text,x,base,item.ink)
        }
        /** A number by the height of its digits, flush with its ink and not with its side bearings. Returns the inked width. */
        private fun number(value:String,x:Float,base:Float,digits:Float,room:Float=1e4f,align:Int=LEFT,shade:Boolean=false,ends:Long?=null):Float {
            if(ends!=null) return text("number",value,x,base,digits/digit,600,room,align=align,shade=shade,ends=ends)
            val high=if(scenic) phoneDigit else digit;val ink=pen(digits/high,800)
            if(fonts!=null && !scenic) ink.textScaleX=1.05f
            val m=ink.measureText(value)
            if(m>room) ink.textSize*=room/m
            val size=ink.textSize
            val b=Rect();ink.textSize=size*8;ink.getTextBounds(value,0,value.length,b);ink.textSize=size
            val left=if(align==RIGHT) x-b.right/8f else if(align==MIDDLE) x-(b.left+b.right)/16f else x-b.left/8f
            // A shadow under a gradient takes the colours of the gradient and makes the digits look swollen.
            dye?.let { ink.shader=it } ?: run { if((shade || scenic) && !day) ink.setShadowLayer(4f,0f,1f,shadow) }
            put(WidgetRenderer.PosterText("number",value,RectF(left,base-size*high,left+ink.measureText(value)+.1f,base),ink),left,base)
            return b.width()/8f
        }
        /** Even lines without a lone last word, and the least chance of a cut. */
        private fun wrap(value:String,size:Float,room:Float,limit:Int):List<String> {
            val t=value.trim().replace(Regex("\\s+")," ")
            val ink=pen(size,600)
            fun m(s:String)=ink.measureText(s)
            val gaps=t.indices.filter { it>0 && t[it]==' ' };val give=(LEAST/size).coerceIn(.86f,1f)
            if(limit<2 || m(t)*give<=room || gaps.isEmpty()) return listOf(t)
            if(limit>=3 && gaps.size>1) {
                val two=wrap(t,size,room,2)
                if(two.maxOf(::m)*give<=room) return two
                return gaps.flatMap { a -> gaps.filter { it>a }.map { b -> listOf(t.substring(0,a),t.substring(a+1,b),t.substring(b+1)) } }.minBy { it.maxOf(::m) }
            }
            if(gaps.size==2 && m(t.substring(0,gaps[1]))*give<=room) return listOf(t.substring(0,gaps[1]),t.substring(gaps[1]+1))
            val even=gaps.minBy { max(m(t.substring(0,it)),m(t.substring(it+1))) }
            val at=if(max(m(t.substring(0,even)),m(t.substring(even+1)))*give<=room) even else gaps.lastOrNull { m(t.substring(0,it))*give<=room } ?: gaps.first()
            return listOf(t.substring(0,at),t.substring(at+1))
        }
        /** All lines share one size. Returns the last baseline. */
        private fun lines(kind:String,lines:List<String>,x:Float,base:Float,size:Float,room:Float,step:Float=size*1.21f,align:Int=LEFT,shade:Boolean=false):Float {
            val fit=lines.minOf { room/wide(it,size,600).coerceAtLeast(1f) }.coerceIn((LEAST/size).coerceIn(.86f,1f),1f)
            lines.forEachIndexed { i,t -> text(kind,t,x,base+i*step,size*fit,600,room,1f,align,shade=shade) }
            return base+(lines.size-1)*step
        }
        private fun entry(e:Event):Entry {
            val count=WidgetRenderer.posterCount(e,clock)
            val zone=Countdown.eventClock(e,clock);val date=Countdown.occurrence(e,clock).date
            val brief=date.format(DateTimeFormatter.ofPattern(if(Lang.english) "MMM d" else "dd/MM",Lang.locale))
            val dates=when {
                count.ends!=null -> { val s=(count.ends-clock.millis())/1000;listOf("%d:%02d:%02d".format(Locale.ROOT,s/3600,s/60%60,s%60)) }
                count.past -> listOf(tr("%s · đã qua",brief),tr("đã qua")).drop(if(e.showDate) 0 else 1)
                !e.showDate -> emptyList()
                Countdown.under(e,clock)!=null -> listOf(tr("tới %s",Countdown.shortDate(date)),brief)
                e.time!=null && date<=LocalDate.now(zone).plusDays(1) -> {
                    val time=e.time.format(DateTimeFormatter.ofPattern(if(!Lang.english) "HH:mm" else if(e.time.minute==0) "h a" else "h:mm a",Lang.locale))
                    // Today the hour says more than the date does.
                    if(date>LocalDate.now(zone)) listOf(tr("Ngày mai")+", "+time,tr("Mai, %s",time),time)
                    else listOf(if(count.unit.isEmpty()) time else tr("Hôm nay")+", "+time,time,time)
                }
                else -> listOf(Countdown.shortDate(date),brief)
            }
            return Entry(e,e.title,count.value,count.unit,count.past,dates,count.ends,near(e),
                if(!scenic || !e.showDate || count.value==tr("Đã qua")) null else Weather.chip(date,LocalDate.now(clock)),count.rest)
        }

        // ---- the whole widget
        private var paper=if(scenic) rgb(tone.base) else DARK_CARD
        /** Numbers take the colours of their event; on a Legacy card with one event the card has them. */
        private var tinted=true
        private var shaded=scenic && !day
        fun draw(plan:WidgetRenderer.Plan) {
            val cells=plan.slots.map { it to entry(it.event) }
            fonts=WidgetIcons.fonts(context);if(fonts!=null) digit=.7273f
            if(!scenic) card(cells) else {
                val held=c;c=null;dry=true;words(cells);c=held;dry=false
                val taken=items.map { RectF(it.box) };items.clear()
                val marks=cells.filter { it.first.role!=WidgetRenderer.Role.COMPACT && signed(it.second) }.mapNotNull { (s,e) -> corner(s,taken)?.let { e to it } }
                scenery(plan.scene ?: Scene.LAND,cells,taken+marks.map { it.second })
                marks.forEach { (e,box) -> icon(e,box.centerX(),box.centerY(),box.width(),paper,quiet=true) }
            }
            c?.let { c ->
                c.save();c.clipPath(pill(0f,0f,w,h,round))
                val rule=ink(rgb(fg,if(Color.luminance(fg)<.5f) .16f else .24f)).apply { strokeWidth=.7f }
                // One kind of rule everywhere: as wide as the texts it separates, never at the top or the bottom of a column.
                val side=if(w<185f) 13f else 16f
                val beaded=scenic && plan.slots.count { it.role==WidgetRenderer.Role.COMPACT && it.w>=185f }>1 // the thread runs left of these
                plan.slots.filter { s -> plan.slots.any { abs(it.y+it.h-s.y)<1f } }.forEach { c.drawLine(it.x+(if(beaded && it.role==WidgetRenderer.Role.COMPACT && plan.slots.any { o -> o.role==WidgetRenderer.Role.COMPACT && o.x==it.x && o.y<it.y }) nameAt(it) else if(it.x==0f) side else if(it.w<150f) 10f else 16f),it.y,it.x+it.w-(if(it.w<150f) 12.5f else side),it.y,rule) }
                plan.slots.filter { it.x>0f }.groupBy { it.x }.forEach { (x,_) -> c.drawLine(x,side,x,h-side,rule) }
                c.restore()
            }
            words(cells)
        }
        private fun words(all:List<Pair<WidgetRenderer.Slot,Entry>>) {
            val (rows,cells)=all.partition { it.first.role==WidgetRenderer.Role.COMPACT };val single=all.size==1
            if(cells.isNotEmpty()) lead(cells,single)
            if(rows.isNotEmpty()) lines(rows,if(scenic) rows[0].first.w>=185f else cells.isEmpty() && rows.any { it.second.event.icon.isNotBlank() })
        }
        private fun lead(cells:List<Pair<WidgetRenderer.Slot,Entry>>,single:Boolean) {
            val a=cells[0].first;val narrow=a.w<150f && cells.any { (s,e) -> wide(e.title.trim(),12.5f,600)*.88f>s.w-26 }
            when {
                a.h<112f && (a.w<(if(single) 100f else 118f) || !single && narrow && a.h>=76f) -> crumb(cells)
                scenic && a.h>=84f -> poster(cells)
                a.h<112f -> low(cells)
                else -> column(cells,single)
            }
        }

        /** Q-205: the icon of a large event stands in the lower right corner of its part, its foot on the line of the date; none where the words need the room. */
        private fun corner(s:WidgetRenderer.Slot,taken:List<RectF>):RectF? {
            val pad=if(s.w<112f || w<185f) 13f else 16f;val most=(min(s.w,s.h)*.12f).coerceIn(11.5f,20f) // as small as the widget is
            return listOf(most,11.5f).map { size -> RectF(s.x+s.w-pad-size,s.y+s.h-pad-size,s.x+s.w-pad,s.y+s.h-pad) }
                .firstOrNull { box -> taken.none { RectF.intersects(it,RectF(box.left-4,box.top-2,box.right,box.bottom)) } }
        }

        // ---- the places
        private class Spot(val x:Float,val y:Float,val r:Float,val e:Entry)
        /** The largest free disc in [area]; of equal ones the one on the right, above the middle. */
        private fun spot(area:RectF,taken:List<RectF>,most:Float,e:Entry):Spot? {
            var best:Spot?=null;var top=0f
            // With an icon in the corner below, the sun keeps to the upper part.
            for(j in 0..(if(!signed(e)) 26 else 14)) for(i in 0..34) {
                val x=area.left+area.width()*i/34;val y=area.top+area.height()*j/26
                val edge=min(min(x-area.left,area.right-x),min(y-area.top,area.bottom-y))-9
                val text=taken.minOfOrNull { hypot(max(max(it.left-x,x-it.right),0f),max(max(it.top-y,y-it.bottom),0f)) }?.minus(5) ?: most
                val r=min(most,min(edge,text))
                val score=r-abs(x-(area.right-most*1.7f))/area.width()*most*.22f-(y-(area.top+area.height()*.4f)).let { if(it>0) it*1.1f else -it*.2f }/area.height()*most
                if(r>=8.5f && score>top) { top=score;best=Spot(x,y,r/reach(e),e) }
            }
            return best
        }
        private fun scenery(scene:Scene,cells:List<Pair<WidgetRenderer.Slot,Entry>>,taken:List<RectF>) {
            val (rows,lead)=cells.partition { it.first.role==WidgetRenderer.Role.COMPACT }
            val beside=lead.isNotEmpty() && rows.isNotEmpty() && rows[0].first.x>0f;val end=if(lead.isNotEmpty() && rows.isNotEmpty() && !beside) rows[0].first.y else whole
            val digits=taken.filter { it.height()>=20f }
            val suns=lead.mapNotNull { (s,e) -> spot(RectF(s.x,s.y,s.x+s.w,s.y+s.h),taken,(min(s.w,s.h)*(if(lead.size==1) .3f else .2f)).coerceAtMost(56f),e) }
            art { c ->
                h=end
                val one=suns.firstOrNull();val r=one?.r ?: min(w,h)*.12f;val x=one?.x ?: w*.8f;val sy=one?.y ?: h*.4f
                val wish=(sy+r*(if(scene==Scene.AURORA) 1.9f else 1.3f)).coerceIn(h*.6f,h*.84f)
                val own=if(lead.size==1) lead[0].first.let { s -> taken.filter { it.left<s.x+s.w && it.top<s.y+s.h } } else emptyList()
                val y=(0..40).firstNotNullOfOrNull { d -> listOf(wish+d,wish-d).firstOrNull { at -> at in h*.45f..h*.92f && own.none { at>it.top-2 && at<it.bottom+1.5f } } } ?: wish
                c.save();c.clipRect(0f,0f,w,end)
                c.place(scene,x,sy,y,cells[0].second) { if(suns.size==1) c.sun(x,sy,r,suns[0].e) }
                c.restore()
                // Calm air behind the large numbers: they keep the colour of their event.
                if(lead.isNotEmpty()) digits.forEach { c.oval(it.centerX(),it.centerY(),it.width()*.5f+30,it.height()*.5f+24,Stops(0f to rgb(paper,.8f),.55f to rgb(paper,.68f),1f to rgb(paper,0f))) }
                h=whole
                fun veil(shader:Shader)=c.drawRect(0f,0f,w,h,ink(shader))
                if(lead.isEmpty()) veil(fade(0f,0f,0f,h,rgb(paper,.62f),rgb(paper,.78f)))
                else if(lead.size>1) veil(fade(0f,0f,0f,h,rgb(paper,.12f),rgb(paper,.4f)))
                else if(beside) { val at=rows[0].first.x;veil(fade(at-26,0f,at+12,0f,rgb(paper,0f),rgb(paper,.86f))) }
                else if(rows.isNotEmpty()) veil(fade(0f,max(y,end-60).coerceAtMost(end-16),0f,end+1,rgb(paper,0f),rgb(paper,.97f)))
                if(suns.size>1) suns.forEach { c.sun(it.x,it.y,it.r,it.e,.55f) }
                c.tet(if(beside) RectF(0f,0f,rows[0].first.x,whole) else RectF(0f,0f,w,if(lead.isEmpty()) whole else end),taken,suns.map { Triple(it.x,it.y,it.r) },cells.map { it.second.event },beside)
            }
            // On the pane, like the words: the frost would wipe out marks this small.
            c?.takeIf { rows.isNotEmpty() && rows[0].first.w>=185f }?.let { c ->
                val a=rows[0].first;val low=a.h<39.5f;val u=(a.h/58.8f).coerceIn(.94f,1.2f);val x=a.x+(if(low) 18f else 26.6f*u);val r=if(low) 9.4f else 12f*u
                // Q-179: the glowing thread of the home list runs from day to day.
                val first=a.y+a.h/2;val last=rows.last().first.let { it.y+it.h/2 }
                if(last>first) ink(fade(0f,first,0f,last,THREAD)).apply { strokeWidth=1.1f;strokeCap=Paint.Cap.ROUND }.let { line ->
                    rows.zipWithNext { (one,_),(two,_) -> c.drawLine(x,one.y+one.h/2+r+3.5f,x,two.y+two.h/2-r-3.5f,line) }
                }
                rows.forEach { (s,e) -> signed(e).let { sign -> c.sun(x,s.y+s.h/2,r/reach(e,sign),e,.45f,sign) } }
            }
        }
        /** Q-231. Like the sun it stands in front of the glass. */
        private fun Canvas.tet(area:RectF,taken:List<RectF>,suns:List<Triple<Float,Float,Float>>,events:List<Event>,hang:Boolean=false) {
            if(sunless) return
            TetBranch.bloom(LocalDate.now(clock),events.map { Countdown.occurrence(it,clock).date })?.let { TetBranch.draw(this,area,taken,suns,it,day,k,hang) }
        }
        /** One of the places, its ground at [y] and lowest at [x]. [suns] go between the far land and the near. */
        private fun Canvas.place(scene:Scene,x:Float,sy:Float,y:Float,e:Entry,suns:()->Unit) {
            val c=this;val near=phase(e);val high=h
            fun land(seed:Int,amp:Float,ex:Float,jag:Float,down:Float,colors:Pair<Int,Int>,step:Float=.055f)=range(x,seed,amp,ex,jag,(w*step).coerceIn(9f,24f),y+high*down,high,colors.lit(x))
            if(scene!=Scene.AURORA && scene!=Scene.HORIZON) sky(x,sy,w*.52f,high*.95f,high,near)
            when(scene) {
                Scene.GROVE -> {
                    land(3,.26f,.9f,.14f,0f,tone.far);suns();land(8,.2f,.8f,.08f,.1f,tone.mid,.08f)
                    pines((w/8).roundToInt(),high+3,high*.14f,high*.33f,14,ink(tone.near.lit(x)),x)
                }
                Scene.RIDGE -> { land(3,.4f,.9f,.18f,0f,tone.far);suns();land(8,.44f,.75f,.12f,.08f,tone.mid,.065f);land(12,.38f,.62f,.05f,.18f,tone.near,.08f) }
                Scene.DUNES -> {
                    suns()
                    val t=if(dark) intArrayOf(0xcf6a4c,0x44305c,0x9c4838,0x232a66,0x5c2c36,0x101840,0x17143a,0x070a20)
                        else if(day) intArrayOf(0xffe9cf,0xeccbbd,0xffe0c0,0xe2bfb6,0xfbe3cb,0xe9d3cb,0xf6dcc6,0xefdfd6)
                        else intArrayOf(0x8d90a8,0x5f6d92,0x747c9b,0x46547a,0x566288,0x2d3856,0x333f5f,0x29344f)
                    dune(-w*.1f,y+high*.06f,w*.4f,y-high*.09f,w*1.05f,y+high*.09f,w*.66f,ink0(t[0]),ink0(t[1]))
                    dune(w*.2f,y+high*.2f,w*.9f,y,w*1.3f,y+high*.1f,w*1.12f,ink0(t[2]),ink0(t[3]))
                    dune(-w*.3f,y+high*.02f,w*.2f,y+high*.09f,w*1.08f,y+high*.34f,w*.62f,fade(0f,y,0f,h,rgb(t[4]),rgb(t[6])),fade(0f,y,0f,h,rgb(t[5]),rgb(t[7])))
                }
                Scene.RIVER -> {
                    land(5,.2f,.9f,.1f,0f,tone.far,.07f);suns();land(9,.16f,.8f,.05f,.05f,tone.mid,.09f)
                    val top=y+high*.055f;val deep=high*1.02f-top
                    drawRect(0f,top,w,h,ink(fade(0f,top,0f,high,mix(tone.mid.second,tone.near.second,.35f),tone.base)))
                    fun middle(t:Float)=x-w*.02f-w*.26f*sin(t*PI.toFloat()*1.2f)*t.pow(.75f)
                    fun half(t:Float)=w*(.012f+.17f*t.pow(1.7f))
                    fun at(t:Float)=top+deep*t.pow(1.35f)
                    drawPath(Path().apply {
                        moveTo(middle(0f)-half(0f),at(0f))
                        for(i in 1..40) lineTo(middle(i/40f)-half(i/40f),at(i/40f))
                        for(i in 40 downTo 0) lineTo(middle(i/40f)+half(i/40f),at(i/40f))
                        close()
                    },ink(fade(0f,top,0f,top+deep,if(dark) Stops(0f to rgb(0xffd8b0),.22f to rgb(0xee8a60),.6f to rgb(0x44509e),1f to rgb(0x18265f))
                        else if(day) Stops(0f to rgb(0xfffdf4),.3f to rgb(0xffe9cc),.7f to rgb(0xe9effb),1f to rgb(0xf3f7ff))
                        else Stops(0f to rgb(0xd8cdcb),.4f to rgb(0x8e98b6),1f to rgb(0x56648a)))))
                    for((n,to,seed,side) in listOf(listOf(11f,.7f,3f,-1f),listOf(9f,.6f,8f,1f))) {
                        val q=Dice(seed.toInt());val path=Path()
                        for(i in 0 until n.toInt()) { val t=.02f+(to-.02f)*i/n+q()*.03f;path.pine(middle(t)+side*(half(t)+w*(.05f+q()*.3f)),at(t)+2,high*(.05f+.13f*t)*(.8f+q()*.4f)) }
                        drawPath(path,ink(rgb(if(day) 0x8fa9d6 else if(dark) 0x120f34 else 0x2b3757)))
                    }
                }
                Scene.PEAKS -> {
                    fun layer(i:Int,seed:Int,amp:Float,jag:Float,down:Float,colors:Pair<Int,Int>) { land(seed,amp,.85f,jag,down,colors,.05f+.012f*i);if(i<4) mist(y+high*(down+.05f),if(day) .34f else .16f,high*.05f) }
                    layer(0,3,.24f,.1f,0f,tone.far);suns();layer(1,7,.23f,.09f,.05f,between(tone.far,tone.mid,.5f));layer(2,8,.2f,.08f,.11f,tone.mid)
                    layer(3,5,.16f,.06f,.18f,between(tone.mid,tone.near,.6f));layer(4,12,.12f,.04f,.26f,tone.near)
                }
                Scene.BAY -> {
                    fun rocks(colors:Pair<Int,Int>,vararg rock:Float) { val fill=colors.lit(x);for(i in rock.indices step 4) karst(rock[i]*w,y,rock[i+1]*w,rock[i+2]*y,fill,rock[i+3].toInt()) }
                    rocks(tone.far,.12f,.17f,.15f,1f,.34f,.13f,.12f,2f,.47f,.085f,.2f,3f,.98f,.17f,.3f,4f);suns()
                    rocks(tone.mid,0f,.2f,.16f,6f,.2f,.12f,.22f,7f,.28f,.08f,.11f,8f,1f,.1f,.3f,9f)
                    water(y,.35f);boat(w*.46f,y+high*.035f,(w*.036f).coerceIn(8f,14f),rgb(if(day) 0x6d7fb0 else if(dark) 0x140f33 else 0x28334f))
                }
                Scene.HORIZON -> {
                    air(ink(fade(0f,0f,w,h*.18f,if(dark) Stops(0f to rgb(0x9c4032),.36f to rgb(0x3b3f98),.7f to rgb(0x16277a),1f to rgb(0x080c26))
                        else if(day) Stops(0f to rgb(0xffe0c2),.34f to rgb(0xe6e4f2),.7f to rgb(0xbcd5fa),1f to rgb(0xa2c5f5))
                        else Stops(0f to rgb(0x6a6c88),.4f to rgb(0x4e5b82),1f to rgb(0x2a3657)))))
                    if(dark) stars(w*.2f,w*.8f,y*.8f,(w/6).roundToInt(),21)
                    oval(x,y,w*.34f,y*.95f,tone.glow,.45f+.4f*near)
                    land(3,.16f,.9f,.1f,0f,tone.far,.045f);suns();land(8,.1f,.8f,.06f,.06f,tone.mid)
                    pines((w/12).roundToInt(),y+high*.2f,high*.05f,high*.13f,14,ink(tone.near.lit(x)))
                    drawRect(0f,y+high*.17f,w,h,ink((if(day) 0xdcc9dc to 0xd0dcf6 else tone.near).lit(x)))
                }
                Scene.AURORA -> {
                    if(dark) {
                        air(ink(fade(0f,0f,0f,y,Stops(0f to rgb(0x050818),.7f to rgb(0x0c1a3a),1f to rgb(0x12304a)))))
                        stars(0f,w,y*.9f,(w*y/300).roundToInt(),4)
                        val q=Dice(6)
                        // Brighter and taller every day it comes closer.
                        curtain(q,y,.4f,.1f,.6f,0x7a5cff,0xff6fae,.14f+.36f*near,.42f+.24f*near)
                        curtain(q,y,2.1f,.13f,.82f,0x38f0a6,0x5a7bff,.42f+.42f*near,.4f+.34f*near)
                        oval(w*.5f,y,w*.8f,y*.24f,Stops(0f to rgb(0x38f0a6,.26f),1f to rgb(0x38f0a6,0f)))
                    } else if(day) {
                        air(ink(fade(0f,0f,0f,y,Stops(0f to rgb(0x7fb0f2),.6f to rgb(0xc3dcfb),1f to rgb(0xffeccd)))))
                        val l=h*1.5f;val beam=halo(x,sy,l,Stops(0f to rgb(0xfff8dc,.4f+.5f*near),.8f to rgb(0xfff4d2,.05f+.35f*near),1f to rgb(0xfff4d2,0f)))
                        for((a,t) in listOf(1.5f to .12f,1.76f to .17f,2.06f to .12f,2.34f to .16f,2.66f to .1f)) drawPath(Path().apply {
                            moveTo(x,sy);lineTo(x+cos(a-t/2)*l,sy+sin(a-t/2)*l);lineTo(x+cos(a+t/2)*l,sy+sin(a+t/2)*l);close()
                        },ink(beam))
                    } else wetPane(y,paper,near)
                    suns()
                    if(!rain) {
                        pines((w/9).roundToInt(),y,y*.08f,y*.17f,5,ink(rgb(if(dark) 0x0c2036 else 0xa9bdea)))
                        pines((w/11).roundToInt(),y+(if(dark) 5 else 4),y*.1f,y*.24f,11,ink(if(dark) paper else rgb(0x7f97d4)))
                    }
                    drawRect(0f,y,w,h,if(day) ink(fade(0f,y,0f,h,Stops(0f to rgb(0x7f97d4),.03f to paper,1f to paper))) else ink(paper))
                }
                else -> { land(3,.2f,.8f,.09f,0f,tone.far);suns();land(8,.16f,.8f,.07f,.08f,tone.mid,.08f);land(12,.12f,.7f,.03f,.17f,tone.near,.09f) }
            }
            if(rain && scene!=Scene.AURORA) { mist(y,.24f,high*.1f,x);showers(e) }
        }
        private fun Canvas.curtain(q:Dice,y:Float,phase:Float,amp:Float,base:Float,hue:Int,top:Int,strength:Float,tall:Float) {
            var x=-2f
            while(x<w+3) {
                val t=x/w;val foot=y*(base+amp*sin(t*5.2f+phase)+amp*.45f*sin(t*11+phase*2))
                val l=y*tall*(.6f+.4f*sin(t*7+phase))*(.72f+q()*.4f)
                val a=strength*(.42f+.58f*abs(sin(t*4.4f+phase)).pow(.7f))*(.75f+q()*.25f)
                drawRect(x,foot-l,x+2.3f,foot+3,ink(fade(0f,foot-l,0f,foot+3,Stops(0f to rgb(top,0f),.35f to rgb(top,a*.34f),.72f to rgb(hue,a*.62f),
                    .95f to rgb(mix(hue,0xffffff,.35f),a),1f to rgb(hue,0f)))))
                x+=2
            }
        }
        private fun Canvas.wetPane(y:Float,ground:Int,near:Float) {
            air(ink(fade(0f,0f,0f,y,rgb(0x17203f),rgb(0x2f3a60))))
            val q=Dice(12);val lamps=intArrayOf(0xffb35c,0xff7352,0x6f9bff,0xffd9a0,0x4fd0c0,0xff5f7a)
            repeat((y/6.5f).roundToInt()) {
                val x=q()*w;val at=y*(.22f+q()*.66f);val r=w*(.035f+q()*.085f);val color=lamps[(q()*6).toInt().coerceAtMost(5)];val a=(.12f+q()*.3f)*(.7f+.7f*near)
                oval(x,at+r*2.6f,r*.5f,r*3.2f,Stops(0f to rgb(color,a*.4f),1f to rgb(color,0f)))
                glow(x,at,r,Stops(0f to rgb(color,a*1.15f),.7f to rgb(color,a),1f to rgb(color,0f)))
            }
            for(i in 0 until 4) {
                val x=w*(.12f+.25f*i+q()*.08f);val top=q()*y*.3f;val l=y*(.3f+q()*.4f)
                drawPath(Path().apply { moveTo(x,top);quadTo(x+2.5f,top+l*.5f,x-.6f,top+l) },pen(rgb(0xdee8ff,.2f),1.5f))
                bead(x-.6f,top+l,2.9f)
            }
            repeat((w*y/220*(1.15f-near)).roundToInt()) { bead(q()*w,q()*y,.6f+q()*q()*2.2f,.9f) }
            drawRect(0f,y-26,w,y+1,ink(fade(0f,y-26,0f,y,rgb(ground,0f),ground)))
        }

        private fun ink0(color:Int):Shader=fade(0f,0f,1f,0f,rgb(color),rgb(color))
        private fun Canvas.dune(xl:Float,yl:Float,px:Float,py:Float,xr:Float,yr:Float,sx:Float,lit:Shader,shadow:Shader) {
            val foot=h+4
            fun Path.slope()=cubicTo(px+(xr-px)*.2f,py+(yr-py)*.42f,px+(xr-px)*.55f,yr,xr,yr)
            drawPath(Path().apply { moveTo(xl,yl);cubicTo(xl+(px-xl)*.45f,yl,px-(px-xl)*.28f,py+(yl-py)*.1f,px,py);slope();lineTo(xr,foot);lineTo(xl,foot);close() },ink(shadow))
            drawPath(Path().apply { moveTo(px,py);slope();lineTo(xr,foot);lineTo(sx,foot);cubicTo(sx-(sx-px)*.1f,foot-(foot-py)*.42f,px+(sx-px)*1.15f,foot-(foot-py)*.5f,px,py);close() },ink(lit))
        }

        private fun Canvas.karst(x:Float,foot:Float,width:Float,high:Float,fill:Shader,seed:Int) {
            val q=Dice(seed);val lean=(q()-.5f)*.5f;val y=foot+high*.32f;val tall=high*1.32f
            val rock=Path().apply {
                moveTo(x-width/2,y)
                for(i in 0..16) {
                    val u=-1+i/8f
                    val dome=(1-abs(u).pow(3.4f)).coerceAtLeast(0f).pow(.62f);val rough=1-.2f*abs(u-lean)-(if(i%2>0) q()*.09f else 0f)
                    lineTo(x+u*width/2,y-tall*dome*rough)
                }
                lineTo(x+width/2,y);close()
            }
            drawPath(rock,ink(fill))
            drawPath(rock,ink(fill).apply { style=Paint.Style.STROKE;strokeWidth=1.6f;strokeJoin=Paint.Join.ROUND })
        }
        private fun Canvas.boat(x:Float,y:Float,z:Float,color:Int) {
            drawPath(Path().apply { moveTo(x-z,y);lineTo(x+z,y);quadTo(x+z*.6f,y+z*.42f,x,y+z*.42f);quadTo(x-z*.7f,y+z*.42f,x-z,y);close() },ink(color))
            for((dx,s) in listOf(-.45f to 1f,.28f to 1.35f)) drawPath(Path().apply {
                moveTo(x+dx*z,y-z*.12f);lineTo(x+dx*z,y-z*1.15f*s);quadTo(x+(dx+.62f)*z,y-z*.7f*s,x+(dx+.5f)*z,y-z*.12f);close()
            },ink(color))
        }

        /** The land alone, behind the preview of the editor and the picker. */
        fun land() = art { c -> c.place(Scene.LAND,w*.8f,h*.6f,h*.86f,entry(Event(0,"",LocalDate.now(clock).plusDays(30)))) {} }

        // ---- Q-158: Legacy, set like the Countdown widgets on iOS. Lengths were measured on the iPhone, in points of its 162 pt card.
        // Within one widget all names share one size, and so do all numbers.
        private fun card(cells:List<Pair<WidgetRenderer.Slot,Entry>>,alone:Boolean=cells.size==1) {
            round=min(26f,h*.27f)
            val event=cells[0].second.event;val (start,end)=WidgetRenderer.colors(event)
            val photo=if(alone && event.photoEnabled && event.photoAsBackground) PhotoStorage.bitmap(context,event.photo) else null
            val light=!alone && context!=null && EventStore(context).legacyLight(context)
            paper=if(light) Color.WHITE else DARK_CARD
            fg=if(alone && photo==null) WidgetRenderer.eventInk(event,start,end) else if(light) DARK_CARD else Color.WHITE
            soft=(if(light) 0xff6c6c72 else 0xff9c9ca3).toInt();shadow=rgb(0,.3f);tinted=!alone;shaded=alone && fg==Color.WHITE
            val c=c ?: return
            val shape=pill(0f,0f,w,h,round)
            c.save();if(!lens) c.clipPath(shape)
            // Q-196: the colour of the card is the glass; the pattern and the photo on it stay solid.
            var bare:IntArray?=null
            fun pane(color:Int) { image?.takeIf { lens }?.let { body=if(alone) thick(color,fg) else max(thick(color,fg),thick(color,soft,3f)); // the grey of dates and units counts too
                bare=IntArray(it.width*it.height).also { px -> it.getPixels(px,0,it.width,0,0,it.width,it.height) } } }
            if(alone) {
                WidgetRenderer.drawBackground(c,p.apply { reset();isAntiAlias=true },w,h,start,end,event.gradientStyle,event.colorMid);pane(mix(start,end,.5f))
                WidgetRenderer.drawPattern(c,w,h,event.pattern,WidgetPatterns.ink(event,fg))
                photo?.let { WidgetRenderer.drawPhoto(c,it,RectF(0f,0f,w,h));c.drawColor(rgb(0,.42f)) }
            } else { c.drawColor(paper);pane(paper) }
            bare?.let { c.restore();c.slab(it);return }
            c.drawPath(shape,ink(fade(0f,0f,0f,h,Stops(0f to rgb(0xffffff,.34f),.4f to rgb(0xffffff,.1f),1f to rgb(0xffffff,.3f)))).apply { style=Paint.Style.STROKE;strokeWidth=1.6f })
            c.restore()
        }
        /** The date in short, day first in both languages like everywhere in the app; the running clock of the last day takes its place. */
        private fun brief(e:Entry,size:Float=12f,room:Float=1e4f)=if(e.ends!=null) e.dates[0] else if(!e.event.showDate) null
            else if(scenic && e.dates.size==3) e.dates.firstOrNull { wide(it,size,500)<=room } ?: e.dates.last()
            else Countdown.occurrence(e.event,clock).date.format(DateTimeFormatter.ofPattern("d/M/yy",Locale.ROOT))
        /** The date, with the forecast behind it where it fits. */
        private fun stamp(e:Entry,date:String,x:Float,base:Float,size:Float,room:Float,color:Int=fg) {
            val m=text("date",date,x,base,size,500,room,.8f,color=color,shade=shaded,ends=e.ends)
            val sky=e.chip?.takeIf { e.ends==null } ?: return
            val words=listOf("${sky.rain}% ${sky.max}°","${sky.max}°").drop(if(sky.rain<20) 1 else 0).firstOrNull { m+11+size+wide(it,size,500)<=room } ?: return
            c?.let { Weather.draw(it,sky.sky,x+m+7,base-size*.86f,size,pen(size,500,color)) }
            text("weather",words,x+m+10+size,base,size,500,color=color,shade=shaded,marker=sky.sky.ordinal)
        }
        /** The picture before it became glass: Q-194, numbers keep the very colours they have without it. */
        private var plain:IntArray?=null
        /** What lies behind [box], for a colour that has to stand out from it. */
        private fun behind(box:RectF):Int {
            val image=image?.takeIf { scenic } ?: return paper
            val seen=List(24) { i ->
                val x=((box.left+box.width()*(i%6+.5f)/6)*k).toInt().coerceIn(0,image.width-1);val y=((box.top+box.height()*(i/6+.5f)/4)*k).toInt().coerceIn(0,image.height-1)
                plain?.get(y*image.width+x) ?: image.getPixel(x,y)
            }.map { mix(tint,it,Color.alpha(it)/255f) }.sortedBy(Color::luminance)
            var ground=seen[if(day) 5 else 18]
            // Never so bright at night, or so dark by day, that the colour would have to turn round.
            while(if(day) Color.luminance(ground)<.42f else Color.luminance(ground)>.13f) ground=mix(ground,if(day) 0xffffff else 0,.12f)
            return ground
        }
        private fun Entry.said()=(if(rest.isEmpty()) unit else "$unit · $rest")+(if(past) " "+tr("đã qua") else "")
        /** Width of the number, or of "Hôm nay", where digits are [high]. */
        private fun span(e:Entry,high:Float)=if(e.word) wide(e.count,high/digit*WORD,600) else wide(e.count,high/(if(scenic) phoneDigit else digit),800)*(if(scenic) 1f else 1.05f)
        /** Heavy number with its middle on [middle]. Returns its width. */
        private fun big(e:Entry,x:Float,middle:Float,high:Float,align:Int=LEFT):Float {
            val digits=if(e.word) high*WORD else high;val base=middle+digits/2;val m=span(e,high);val left=if(align==RIGHT) x-m else x
            if(tinted && !scenic) {
                val (start,end)=WidgetRenderer.colors(e.event);val ground=if(dry) paper else behind(RectF(left,base-digits,left+m,base))
                val least=if(digits>=20f) 3f else 4.5f
                dye=fade(left,base-digits,left+m*.7f,base,WidgetRenderer.accessibleAccent(start,ground,least),WidgetRenderer.accessibleAccent(end,ground,least))
            }
            if(e.word) text("number",e.count,x,base,digits/digit,600,align=align,shade=shaded) else number(e.count,x,base,digits,align=align,shade=shaded)
            dye=null
            if(tinted && !scenic && digits>=30f && e.event.pattern>0) c?.let { c ->
                val it=items.last();val shape=Path()
                it.ink.getTextPath(it.text,0,it.text.length,it.box.left,base,shape)
                c.save();c.clipPath(shape);WidgetRenderer.drawPattern(c,w,h,e.event.pattern,WidgetPatterns.ink(e.event,Color.WHITE,1.5f));c.restore()
            }
            return m
        }
        /** Without an icon the star of the home screen stands in for it, so the colour of the event is seen here too (Q-218). */
        private fun signed(e:Entry)=e.event.icon.isNotBlank() || scenic
        /** Glyph of the event's icon. On a landscape it wears the colours of its number (Q-202), kept apart from the disc [on] which it stands; white is for Legacy. An uploaded picture and an emoji without a glyph stay as they are. */
        private fun icon(e:Entry,x:Float,y:Float,size:Float,on:Int?=null,quiet:Boolean=false) {
            val c=c ?: return
            val picture=if(e.event.iconImage.isNotBlank()) PhotoStorage.bitmap(context,e.event.iconImage) else null
            if(picture!=null) {
                val box=RectF(x-size*.62f,y-size*.62f,x+size*.62f,y+size*.62f)
                c.save();c.clipPath(Path().apply { addRoundRect(box,size*.28f,size*.28f,Path.Direction.CW) });WidgetRenderer.drawPhoto(c,picture,box);c.restore();return
            }
            if(scenic && e.event.iconText.isBlank()) {
                val ground=rgb(on ?: 0);val (start,end)=WidgetRenderer.colors(e.event);val star=Paint(Paint.ANTI_ALIAS_FLAG)
                star.shader=fade(x-size/2,y-size/2,x+size/2,y+size/2,WidgetRenderer.accessibleAccent(start,ground,4.5f),WidgetRenderer.accessibleAccent(end,ground,4.5f))
                if(quiet) c.drawCircle(x,y,size*.3f,Paint(Paint.ANTI_ALIAS_FLAG).apply { color=ground;setShadowLayer(size*.5f,0f,0f,rgb(on ?: 0,.8f)) })
                DawnArt.drawFourPointStar(c,x,y,size*.56f,star);return
            }
            val own=WidgetIcons.glyph(e.event.iconText)?.takeIf { fonts!=null };val sign=own ?: e.event.iconText.ifBlank { return }
            val ink=if(own!=null) pen(100f,500) else TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize=100f }
            val b=Rect();ink.getTextBounds(sign,0,sign.length,b)
            val scale=size/max(b.width()/1.12f,b.height().toFloat()).coerceAtLeast(1f)
            ink.textSize*=scale
            // In the corner a wide and a tall sign end on the same edge and stand on the same line.
            val left=x-b.exactCenterX()*scale+(if(quiet) (size-b.width()*scale)/2 else 0f);val base=y-b.exactCenterY()*scale+(if(quiet) (size-b.height()*scale)/2 else 0f)
            if(on!=null && own!=null) WidgetRenderer.colors(e.event).let { (start,end) ->
                val least=if(day || size>=20f) 4.5f else 6f // small ones need more light on a dark disc
                ink.shader=fade(x-size/2,y-size/2,x+size*.3f,y+size/2,WidgetRenderer.accessibleAccent(start,rgb(on),least),WidgetRenderer.accessibleAccent(end,rgb(on),least))
            }
            // Beside the words it brings its own quiet ground, as they do.
            if(quiet && own!=null) c.drawText(sign,left,base,TextPaint(ink).apply { shader=null;color=rgb(on ?: 0);setShadowLayer(5f,0f,0f,rgb(on ?: 0,.8f)) })
            c.drawText(sign,left,base,ink)
        }
        /** One size for all names: they shrink together, down to [least], and only then lose their end. */
        private fun even(names:List<Pair<String,Float>>,size:Float,least:Float)=max(READ,size*names.minOf { (name,room) -> room/wide(name,size,600).coerceAtLeast(1f) }.coerceIn(least,1f))

        /** The card of the iPhone: name on top, heavy number in the middle, unit over date at the foot, icon in the corner. */
        private fun column(cells:List<Pair<WidgetRenderer.Slot,Entry>>,single:Boolean) {
            val a=cells[0].first
            val u=(if(a.h>a.w*1.35f) min(a.h/190f,a.w/118f) else min(a.h/162f,a.w/(if(single) 150f else 130f))).coerceIn(.84f,1.9f)
            val narrow=a.w<112f;val pad=if(a.w<78f) 11f else if(w<185f || narrow) 13f else (16f*u).coerceIn(16f,24f)
            val size=if(narrow) 12.6f else even(cells.map { (s,e) -> e.title.trim() to s.w-2*pad },13.1f*u,.84f);val small=if(narrow) 12f else max(12f*u,NOTE);val tiny=max(11.2f*u,NOTE)
            val names=cells.map { (s,e) -> wrap(e.title,size,s.w-2*pad,2) }
            val top=(if(narrow) 24f else 27.6f*u);val foot=a.h-16.1f*u;val dated=cells.any { (_,e) -> brief(e)!=null && !(narrow && a.h<150f && cells.size==1 && e.ends==null) };val base=if(dated) foot-max(13.5f*u,tiny*1.24f) else foot
            // Name, number and foot keep the same distance from each other, whatever the height of the card.
            val from=top+(names.maxOf { it.size }-1)*size*1.21f+size*.35f;val to=base-small*.75f;val zone=to-from
            fun most(high:Float)=cells.minOf { (s,e) -> high*min(1f,(s.w-2*pad)/span(e,high)) }
            val high=most(min(zone*.7f,44f*min(u,1.5f)));val middle=(from+to)/2
            cells.forEachIndexed { i,(s,e) ->
                val x=s.x+pad;val iconed=!scenic && e.event.icon.isNotBlank() && !narrow;val free=s.w-2*pad-(if(iconed) 22f*u else 0f)
                lines("title",names[i],x,s.y+top,size,s.w-2*pad,size*1.21f,shade=shaded)
                big(e,x,s.y+middle,high)
                val date=if(dated) brief(e,tiny,free) else null
                if(!e.word) text("unit",e.said(),x,s.y+(if(date!=null) base else foot),small,500,if(date!=null) s.w-2*pad else free,.8f,shade=shaded)
                date?.let { stamp(e,it,x,s.y+foot,tiny,free) }
                if(iconed) icon(e,s.x+s.w-pad-8.5f*u,s.y+foot-10.8f*u,16.5f*u)
            }
        }
        /**
         * Q-175, cards on a landscape: name, "7 ngày", date, at equal distances. The number keeps a moderate height however large the
         * card is; what is left belongs to the sky. In a card taller than wide the sun rises between the name and the number.
         */
        private fun poster(cells:List<Pair<WidgetRenderer.Slot,Entry>>) {
            val a=cells[0].first;val slim=a.w<112f;val tall=cells.size==1 && (slim || a.h>a.w*1.35f)
            val u=min(a.h/134f,a.w/131f).coerceIn(.92f,1.45f);val pad=if(a.w<78f) 11f else if(w<185f || slim) 13f else (16f*u).coerceIn(16f,22f);val room=a.w-2*pad
            val size=if(slim) 12.6f else even(cells.map { (_,e) -> e.title.trim() to room },if(a.w>=185f) max(15f,13.8f*u) else 13.6f*u,.86f)
            val names=cells.map { (_,e) -> wrap(e.title,size,room,2) };val small=if(slim) 12f else 12.8f*u;val tiny=max(11.8f*u,NOTE)
            val edge=if(slim) 13f else 13.6f*u;val top=edge+size*.73f;val foot=a.h-edge
            val dated=cells.any { (_,e) -> brief(e)!=null && !(slim && a.h<150f && cells.size==1 && e.ends==null) }
            val gap=4f*u
            val most=40f*min(u,1.2f)
            // "4 ngày đã qua" where there is room, "4 đã qua" otherwise.
            fun unit(e:Entry,full:Boolean)=if(e.word) "" else if(full) e.said() else tr("đã qua")
            fun fit(e:Entry,high:Float,full:Boolean?)=(room-(if(full!=null && !e.word) wide(unit(e,full || !e.past),small,500)+gap else 0f))/span(e,high)
            val full=if(slim) null else listOf(true,false).firstOrNull { way -> cells.all { (_,e) -> fit(e,most*.7f,way)>=1f } };val beside=full!=null
            // Without room beside it the unit goes right under the number: the two are always one group.
            val tail=if(beside || cells.all { it.second.word }) 0f else small*1.32f
            val from=top+(names.maxOf { it.size }-1)*size*1.21f+size*.3f;val to=if(dated) foot-tiny*.75f else foot
            val zone=to-from-tail;var high=min(most,zone*(if(tall) .42f else .62f));high*=cells.minOf { (_,e) -> min(1f,fit(e,high,full)) }
            // With a date the group floats between name and date; the sun, where it stands in the same column, takes its own share.
            val sun=if(tall) min(zone*.42f,a.w*.5f) else 0f
            val middle=(if(dated) to-max(5f,(zone-high-sun)/(if(tall) 3 else 2)) else to)-tail-high/2
            cells.forEachIndexed { i,(s,e) ->
                val x=s.x+pad;lines("title",names[i],x,s.y+top,size,room,size*1.21f,shade=shaded)
                val end=big(e,x,s.y+middle,high)+gap
                if(!e.word) { if(full!=null) text("unit",unit(e,full || !e.past),x+end,s.y+middle+high/2,small,500,room-end+1,.8f,shade=shaded) else text("unit",e.said(),x,s.y+middle+high/2+tail,small,500,room,.8f,shade=shaded) }
                if(dated) brief(e,tiny,room)?.let { stamp(e,it,x,s.y+foot,tiny,room) }
            }
        }
        /** Q-182: tasks of all days on the glowing thread of the app, a ring to tick in front of each. Where the list is short the land shows below it. */
        fun tasks(plan:TaskPlan,none:String,hints:List<String>,finished:Boolean) {
            fonts=WidgetIcons.fonts(context);if(fonts!=null) digit=.7273f
            val today=LocalDate.now(clock)
            val rows=plan.rows.map { (task,box) -> Triple(task,box,entry(task.counted(today)).let { e ->
                // Tasks count days to the end, never hours: on the day itself the time says more, and it needs no redraw every minute.
                if(task.day==today && task.time!=null) e.copy(count=task.time.format(StudyPlan.CLOCK),unit="",ends=null,rest="")
                else if(ChronoUnit.DAYS.between(today,task.day)==1L) e.copy(count="1",unit=Lang.unit(CountUnit.DAYS,1),ends=null,rest="") else e
            }) }
            val sky=rows.firstOrNull { !it.first.item.done }?.third ?: entry(Event(0,"",if(finished) today else today.plusDays(30)))
            val end=rows.lastOrNull()?.second?.bottom ?: plan.head?.bottom ?: 0f
            if(!scenic) card(listOf(WidgetRenderer.Slot(sky.event,0f,0f,w,h) to sky),alone=false)
            else art { c ->
                val empty=rows.isEmpty();val free=(if(empty) h-46f else h)-end;val open=free>=54f
                val x=w*.76f;val sy=if(open) end+free*(if(empty) .52f else .42f) else h*.36f;val r=min(min(free*.26f,30f),w*.16f)
                c.place(pick(w,h,2),x,sy,if(!open) h*.72f else if(empty) h-min(free*.27f,52f) else h-min(free*.27f,26f),sky) { if(open) c.sun(x,sy,r,sky) }
                c.drawRect(0f,0f,w,h,ink(if(open) fade(0f,max(end-10,0f),0f,end+22,rgb(paper,if(empty) 0f else .72f),rgb(paper,0f)) else fade(0f,0f,0f,h,rgb(paper,.62f),rgb(paper,.78f))))
                if(empty) c.oval(w*.24f,h-20f,w*.6f,46f,Stops(0f to rgb(paper,.8f),.6f to rgb(paper,.6f),1f to rgb(paper,0f)))
                if(open) c.tet(RectF(0f,0f,w,h),listOf(RectF(0f,0f,w,end),RectF(0f,h-46f,if(empty) w*.8f else 0f,h)),listOf(Triple(x,sy,r)),emptyList())
            }
            val x=plan.x;val r=plan.ring
            c?.let { c ->
                if(rows.size>1) ink(fade(0f,rows.first().second.centerY(),0f,rows.last().second.centerY(),THREAD)).apply { strokeWidth=1.3f;strokeCap=Paint.Cap.ROUND }.let { line ->
                    rows.zipWithNext { (_,one),(_,two) -> c.drawLine(x,one.centerY()+r+3.5f,x,two.centerY()-r-3.5f,line) }
                }
                rows.forEach { (task,box) ->
                    if(!task.item.done) c.drawCircle(x,box.centerY(),r,pen(soft,1.5f)) else {
                        c.drawCircle(x,box.centerY(),r,ink(TICKED))
                        val u=r/10.75f;val y=box.centerY()
                        c.drawPath(Path().apply { moveTo(x-4.4f*u,y+.4f*u);lineTo(x-1.2f*u,y+3.5f*u);lineTo(x+4.5f*u,y-3f*u) },pen(TICK,2f*u).apply { strokeJoin=Paint.Join.ROUND })
                    }
                }
                plan.add?.let { val px=w-22f;val py=22f;pen(fg,1.7f).let { line -> c.drawLine(px-6,py,px+6,py,line);c.drawLine(px,py-6,px,py+6,line) } }
            }
            val one=plan.rows.map { it.first.event }.distinctBy { it.id }.singleOrNull()
            val edge=if(rows.isEmpty()) (if(plan.narrow) 13f else 17f) else x-r
            if(plan.head!=null) {
                val size=if(plan.narrow) 12.6f else 13.8f;val room=w-36f-edge
                val m=text("title",one?.title?.takeIf { one.id!=Event.INBOX } ?: tr("Việc cần làm"),edge,22f+size*.36f,size,600,room,READ/size,shade=shaded)
                if(plan.total>1 && m+8+wide(plan.total.toString(),size,500)<=room) text("count",plan.total.toString(),edge+m+7,22f+size*.36f,size,500,color=soft,shade=shaded)
            }
            if(rows.isEmpty()) {
                val room=w-2*edge;val names=wrap(tr(none),13.2f,room,2)
                val more=hints.map { tr(it) }.firstOrNull { wide(it,NOTE,500)<=room }?.takeIf { names.size==1 || h>=100f }
                val base=(if(h<80f) h/2+(if(more!=null) 13.5f else (names.size-1)*8f+4.8f) else h-15f)-(if(more!=null) 16.5f else 0f)-(names.size-1)*16f
                lines("title",names,edge,base,13.2f,room,16f,shade=shaded)
                more?.let { text("unit",it,edge,base+(names.size-1)*16f+16.5f,NOTE,500,room,color=soft,shade=shaded) }
                return
            }
            val u=(rows[0].second.height()/50f).coerceIn(.94f,1.12f);val left=x+r+(if(plan.narrow) 9f else 11f);val right=w-(if(plan.narrow) 11f else 16f)
            val size=if(plan.narrow) READ else 13f*u;val small=max(11.4f*u,NOTE)
            val high=(15f*u).let { it*min(1f,w*.36f/rows.maxOf { (_,_,e) -> span(e,it) }) }
            rows.forEach { (task,box,e) ->
                val middle=box.centerY();val done=task.item.done;val ink=if(done) soft else fg
                val late=ChronoUnit.DAYS.between(task.day,today).takeIf { it>0L && !done };val red=if(day) LATE_DAY else LATE
                val passed=!done && task.day==today && task.time?.isBefore(LocalTime.now(clock))==true
                val at=if(task.day==today) "" else task.time?.let { it.format(StudyPlan.CLOCK)+" · " }.orEmpty() // in front, so a long name never cuts it off
                fun name(names:List<String>,base:Float,room:Float,step:Float) {
                    var own=size*names.minOf { room/wide(it,size,600).coerceAtLeast(1f) }.coerceIn((LEAST/size).coerceIn(.86f,1f),1f)
                    while(own>max(size*.84f,LEAST-.2f) && names.any { wide(it,own,600)>room }) own-=.1f // the font is a little wider when it is small
                    names.forEachIndexed { i,line ->
                        val m=text("title",line,left,base+i*step,own,600,room,1f,color=ink)
                        if(done) c?.drawLine(left,base+i*step-own*.3f,left+m,base+i*step-own*.3f,pen(soft,1.1f))
                    }
                }
                if(plan.narrow) {
                    val names=wrap(task.name,size,right-left,2);val days=late?.let { tr("Trễ %s ngày",it).takeIf { t -> wide(t,small,500)<=right-left } ?: tr("Trễ") } ?: if(e.word) e.count else "${e.count} ${e.unit}".let { if(wide(at+it,small,500)<=right-left) at+it else it }
                    val dated=!done && (names.size==1 || box.height()>=48f);val step=size*1.18f
                    val base=middle-((names.size-1)*step+(if(dated) small*1.2f else 0f)-size*.72f)/2
                    name(names,base,right-left,step)
                    if(dated) text("unit",days,left,base+(names.size-1)*step+small*1.2f,small,500,right-left,color=if(late!=null || passed) red else soft)
                    return@forEach
                }
                val under=if(late!=null) "$late ${Lang.unit(CountUnit.DAYS,late)}" else if(e.word) "" else e.unit
                if(!done) {
                    if(late!=null) text("number",tr("Trễ"),right,middle-4f*u,size,600,align=RIGHT,color=red)
                    else if(passed) text("number",e.count,right,middle+high*WORD/2,high*WORD/digit,600,align=RIGHT,color=red) else big(e,right,if(e.word) middle else middle-9.4f*u,high,RIGHT)
                    if(under.isNotEmpty()) text("unit",under,right,middle+12.8f*u,small,500,align=RIGHT,color=soft)
                }
                val room=right-left-(if(done) 0f else max(if(late!=null) 0f else span(e,high),wide(under,small,500))+10)
                // As on the other widgets: a long name says more than the day it belongs to.
                val names=wrap(task.name,size,room,2);val top=middle-4f*u
                name(names,top,room,size*1.21f)
                if(names.size==1) text("unit",at+(if(one!=null && plan.head!=null || task.event.id==Event.INBOX) Countdown.shortDate(task.day) else task.event.title),left,middle+12.8f*u,small,500,room,1f,color=soft)
            }
        }
        /** Too low for the column of the iPhone: unit and date stand beside the number. What does not fit in one cell leaves all of them. */
        private fun low(cells:List<Pair<WidgetRenderer.Slot,Entry>>) {
            val a=cells[0].first;val pad=if(a.w<185f) 13f else 16f
            val size=even(cells.map { (s,e) -> e.title.trim() to s.w-2*pad },(a.h*.165f).coerceIn(12.5f,16f),.86f);val small=(a.h*.14f).coerceIn(11.5f,13.5f)
            val top=max(pad*.92f,a.h*.14f).coerceAtMost(a.h*.2f)+size*.72f;val foot=a.h-max(pad*.92f,a.h*.14f).coerceAtMost(a.h*.2f);val high=min(foot-top-size*.3f-4,(a.h*.36f).coerceIn(24f,40f))
            // Two lines beside the number need its height.
            val two=high>=small*1.75f
            fun tail(e:Entry,full:Boolean,dated:Boolean):Pair<String,String?> {
                val date=brief(e)
                return if(e.word) (date ?: "") to null else if(!two) (if(e.past) tr("đã qua") else e.unit) to null
                    else if(full) e.said() to date?.takeIf { dated } else e.unit to (if(e.past) tr("đã qua") else date?.takeIf { dated })
            }
            val iconed=!scenic && cells.any { it.second.event.icon.isNotBlank() }
            // full words, with date, with icon
            val ways=listOf(Triple(true,true,true),Triple(false,true,true),Triple(false,true,false),Triple(false,false,true),Triple(false,false,false))
            fun fits(way:Triple<Boolean,Boolean,Boolean>,digits:Float)=cells.all { (s,e) ->
                span(e,digits)+tail(e,way.first,way.second).let { (one,other) -> max(wide(one,small,500),other?.let { wide(it,small,500) } ?: 0f) }+6<=s.w-2*pad-(if(way.third && iconed) 24f else 0f) }
            val way=ways.firstOrNull { fits(it,high) } ?: ways.firstOrNull { fits(it,high*.8f) } ?: ways.last()
            var digits=high;while(digits>13f && !fits(way,digits)) digits-=1f
            cells.forEach { (s,e) ->
                val x=s.x+pad;val base=s.y+foot;val (one,other)=tail(e,way.first,way.second)
                text("title",e.title.trim(),x,s.y+top,size,600,s.w-2*pad,1f,shade=shaded)
                val own=digits*(if(e.word) WORD else 1f)
                val at=x+big(e,x,base-own/2,digits)+6;val room=s.x+s.w-pad-at-(if(way.third && iconed) 24f else 0f)
                if(one.isNotEmpty()) { if(e.word) stamp(e,one,at,base,small,room) else text("unit",one,at,if(other!=null) base-small*1.18f else base,small,500,room,.8f,shade=shaded) }
                other?.let { stamp(e,it,at,base,small,room) }
                if(way.third && iconed && e.event.icon.isNotBlank()) icon(e,s.x+s.w-pad-8.5f,base-8.5f,17f)
            }
        }
        /** Small cells: name in up to two lines, number, and its unit below or beside it. */
        private fun crumb(cells:List<Pair<WidgetRenderer.Slot,Entry>>) {
            val a=cells[0].first;val edge=w<100f;val pad=if(edge) 8f else 13f;val size=if(edge) READ else 12.5f;val flat=a.h<74f;val beside=a.w>=118f || flat // no height for two lines and a unit below
            val room=a.w-pad*(if(edge) 2f else 1.7f);val names=cells.map { (_,e) -> wrap(e.title,size,room,if(flat) 1 else 2) }
            val last=max(pad*.85f,8f)+size*.76f+(names.maxOf { it.size }-1)*size*1.21f;val foot=a.h-pad*.9f
            fun unit(e:Entry)=if(e.word) "" else if(e.past) tr("đã qua") else e.unit
            val high=cells.minOf { (_,e) ->
                val most=min(foot-(if(e.word || beside) 0f else 13f)-last-size*.6f,30f).let { if(e.word && cells.size==1) it/WORD else it }
                most*min(1f,(room-(if(beside && !e.word) wide(unit(e),NOTE,500)+6 else 0f))/span(e,most))
            }
            cells.forEachIndexed { i,(s,e) ->
                val x=s.x+pad;val line=s.y+max(pad*.85f,8f)+size*.76f
                // With room for one line only, a short name gets a little smaller before it loses its end.
                if(flat) text("title",names[i][0],x,line,size,600,room,.84f,shade=shaded) else lines("title",names[i],x,line,size,room,size*1.21f,shade=shaded)
                val to=s.y+foot-(if(e.word || beside) 0f else 13f);val m=big(e,x,to-(if(e.word) high*WORD else high)/2,high)
                if(!e.word) text("unit",unit(e),if(beside) x+m+6 else x,s.y+foot,NOTE,500,if(beside) room-m-6 else room,shade=shaded)
            }
        }
        /** Where a name starts behind the icon or the small sun of its row. */
        private fun nameAt(s:WidgetRenderer.Slot)=(s.h/58.8f).coerceIn(.94f,1.2f).let { u -> if(s.h<39.5f) 34f else if(s.w<230f) 42f*u else 48f*u }
        /** Icon or a small sun, name over date, number over unit, in columns that line up from row to row. */
        private fun lines(rows:List<Pair<WidgetRenderer.Slot,Entry>>,icons:Boolean) {
            val a=rows[0].first;val narrow=a.w<150f;val flat=a.h<39.5f
            val u=if(narrow) 1f else (a.h/58.8f).coerceIn(.94f,1.2f)
            val x=a.x+(if(icons) nameAt(a) else if(narrow) (if(a.x>0f) 9f else 13f) else 16f);val right=a.x+a.w-(if(w<185f || narrow && w<215f) 12.5f else 16f)
            val small=max(11.2f*u,NOTE);val high=(if(flat) 14f else 15f*u).let { it*min(1f,a.w*.4f/rows.maxOf { (_,e) -> span(e,it) }) }
            val size=if(narrow && !flat) READ else max(READ,12.4f*u)
            fun unit(e:Entry,brief:Boolean=narrow || flat)=if(e.past && brief) tr("đã qua") else e.unit
            // In one line the unit stands behind the number, where the names leave it room.
            val behind=if(!flat) 0f else rows.maxOf { (_,e) -> if(e.word) 0f else wide(unit(e),small,500)+4 }.let { own -> if(a.w-rows.maxOf { (_,e) -> span(e,high) }-own-40>=92f || rows.any { it.second.past }) own else 0f }
            fun room(e:Entry)=right-max(span(e,high),if(e.word || flat) 0f else wide(unit(e),small,500))-behind-(if(narrow) 4 else 9)-x
            rows.forEach { (s,e) ->
                val middle=s.y+s.h/2;val room=room(e)
                if(icons && !scenic) icon(e,s.x+26.6f*u,middle+.5f,17f*u)
                if(flat) {
                    text("title",e.title.trim(),x,middle+size*.36f,size,600,room,1f)
                    big(e,if(e.word || behind==0f) right else right-behind,middle,high,RIGHT)
                    if(!e.word && behind>0f) text("unit",unit(e),right-behind+4,middle+high/2,small,500,color=soft)
                    return@forEach
                }
                // Number over unit is one block around the middle of the row, as high as the name over its date.
                val top=middle-4f*u;val foot=middle+12.8f*u
                big(e,right,if(e.word) middle else middle-9.4f*u,high,RIGHT)
                // The full name says more than a date where there is room for one of them only.
                val names=wrap(e.title,size,room,2);val long=names.size>1
                if(!e.word) text("unit",unit(e,narrow || long),right,foot,small,500,align=RIGHT,color=soft)
                val date=if(narrow || long && e.ends==null) null else brief(e,small,room)?.let { if(e.past) tr("%s · đã qua",it).takeIf { s -> wide(s,small,500)<=room } ?: tr("đã qua") else it } ?: if(e.past) tr("đã qua") else null
                if(date!=null) text("title",e.title.trim(),x,top,size,600,room,(LEAST/size).coerceIn(.86f,1f)) // as far as wrap() counted on
                else lines("title",names,x,if(long) top+size*.03f else middle+size*.36f,size,room,size*1.21f)
                date?.let { stamp(e,it,x,foot,small,room,soft) }
            }
        }
    }
}
