package vn.ngayden.countdown

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.MotionEvent
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.Window
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot

/** Q-143: floating controls, cards and popups made of glass: a switch, and preset steps for how liquid it is. */
internal object LiquidGlass {
    /** Saved values of "Độ lỏng", from frosted to nearly clear. 0 means the switch is off. */
    val STEPS=listOf(25,50,75,100).map { it to "$it%" }
    const val DEFAULT_LEVEL=50
    var level=DEFAULT_LEVEL; private set
    val supported get()=Build.VERSION.SDK_INT>=31 && !DeviceTier.low
    private val panes=java.util.Collections.newSetFromMap(java.util.WeakHashMap<View,Boolean>())

    fun update(value:Int) {
        if(value==level) return
        level=value
        panes.forEach { it.invalidate() }
    }

    /** Frost and bend in dp, how much of the designed tint stays, and colour split at the rim. */
    internal class Look(val frost:Float,val bend:Float,val tint:Float,val split:Float)
    private val looks=listOf(Look(12f,11f,1.25f,0f),Look(4f,19f,1f,.05f),Look(2f,27f,.76f,.10f),Look(0f,36f,.52f,.16f))
    internal fun look(level:Int)=looks[(level/25-1).coerceIn(0,looks.lastIndex)]

    /** [solid] when off. Accent buttons (nearly opaque [fill]) keep their colour at every step. */
    internal fun tint(level:Int,solid:Int,fill:Int,glass:Boolean):Int {
        if(level==0) return solid
        // Without frost nothing may show through where the control is solid otherwise: words would run into words (BUG-79).
        if(!glass) {
            if(Color.alpha(solid)<255) return ArgbEvaluator().evaluate(.4f,solid,fill) as Int
            // The fill laid over the solid colour: a thin white film stays thin and does not turn a dark button grey.
            val a=Color.alpha(fill)/255f
            fun over(top:Int,under:Int)=(top*a+under*(1-a)).toInt()
            return Color.rgb(over(Color.red(fill),Color.red(solid)),over(Color.green(fill),Color.green(solid)),over(Color.blue(fill),Color.blue(solid)))
        }
        val alpha=Color.alpha(fill)
        val kept=if(alpha>=200) alpha else (alpha*look(level).tint).toInt().coerceAtMost(235)
        return (fill and 0xFFFFFF) or (kept shl 24)
    }

    /** [behind]: a view scrolling underneath, seen live. Without it the pane shows the cached sky. */
    fun apply(view:View,radius:Float,fill:Int,solid:Int,behind:View?=null) {
        view.background=Pane(view,radius*view.resources.displayMetrics.density,fill,solid,behind)
        view.outlineProvider=ViewOutlineProvider.BACKGROUND
        view.clipToOutline=true
        panes+=view
    }

    /** A card on the page. By day it is white on nearly white, so a soft blue shadow lifts it (Q-66). */
    fun card(view:View,radius:Float,fill:Int,solid:Int) {
        apply(view,radius,fill,solid)
        if(ReferenceUi.theme!=AppTheme.LIGHT || !supported) return
        (view.background as Pane).shadow=.55f
        view.elevation=7f*view.resources.displayMetrics.density
        if(android.os.Build.VERSION.SDK_INT<28) return
        view.outlineSpotShadowColor=0xFF23406A.toInt()
        view.outlineAmbientShadowColor=0xFF23406A.toInt()
    }

    /** Swells under the finger, stretches a little along the pull and springs back. [from]: the view that gets the touch. */
    @SuppressLint("ClickableViewAccessibility") // only watches; the view itself still handles the click
    fun touch(view:View,from:View=view) { from.setOnTouchListener(Feel(view,view.background as Pane)) }
    fun feels(view:View)=level>0 && ReferenceUi.duration()>0L && (view.background as? Pane)?.feels==true

    private class Feel(private val view:View,private val pane:Pane):View.OnTouchListener {
        private val d=view.resources.displayMetrics.density
        private var downX=0f
        private var downY=0f
        private var motion:ValueAnimator?=null
        init { pane.feels=true }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v:View,e:MotionEvent):Boolean {
            if(!feels(view)) return false
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX=e.rawX;downY=e.rawY
                    val at=IntArray(2).also { view.getLocationOnScreen(it) }
                    pane.touchX=e.rawX-at[0];pane.touchY=e.rawY-at[1]
                    val from=pane.press
                    run(160L) { pose(from+(1f-from)*ReferenceUi.EASE_OUT.getInterpolation(it),pane.pullX,pane.pullY) }
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx=e.rawX-downX;val dy=e.rawY-downY
                    val k=PULL*d/(hypot(dx,dy)+60f*d)
                    pose(pane.press,dx*k,dy*k)
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                    val press=pane.press;val x=pane.pullX;val y=pane.pullY
                    run(560L) { t ->
                        val k=if(t>=1f) 0f else exp(-6f*t)*cos(10.5f*t)
                        pose(press*k,x*k,y*k)
                    }
                }
            }
            return false
        }
        private fun run(ms:Long,step:(Float)->Unit) {
            motion?.cancel()
            motion=ValueAnimator.ofFloat(0f,1f).apply {
                duration=ms;interpolator=null
                addUpdateListener { step(it.animatedFraction) }
                start()
            }
        }
        private fun pose(press:Float,x:Float,y:Float) {
            pane.press=press;pane.pullX=x;pane.pullY=y
            val length=hypot(x,y)
            val stretch=length/(PULL*d)*.22f
            val alongX=if(length>0f) abs(x)/length else 0f
            // A wide pill grows by the same few dp as a round button, not by the same share of its width.
            val grow=5f*d*press
            view.translationX=x;view.translationY=y
            view.scaleX=1f+grow/view.width.coerceAtLeast(1)+stretch*(alongX*1.5f-.5f)*minOf(1f,view.height/view.width.coerceAtLeast(1).toFloat())
            view.scaleY=1f+grow/view.height.coerceAtLeast(1)+stretch*(1f-alongX*1.5f)
            // Live backdrop panes animate purely via hardware transform properties; invalidating 67x/tap would rebuild RenderEffect and re-record pages every frame.
            if(!pane.liveBackdrop) view.invalidate()
        }
        private companion object { const val PULL=16f }
    }

    /**
     * Background for a popup. The window under it is another surface, so it is photographed once, blurred, and shown
     * through the glass. Until the photo arrives, and wherever it cannot be taken, the popup stays solid.
     */
    fun popup(card:View,anchor:View,radius:Float) {
        val light=ReferenceUi.theme==AppTheme.LIGHT
        val solid=when { light -> Color.WHITE;ReferenceUi.rain -> 0xFF1E2738.toInt();else -> 0xFF1B1B22.toInt() }
        apply(card,radius,solid and 0xFFFFFF or (if(light) 0xD6000000.toInt() else 0xCC000000.toInt()),solid)
        val pane=(card.background as Pane).apply { shadow=1f }
        if(level==0 || !pane.glass || Build.VERSION.SDK_INT<34) return
        card.post {
            val root=card.rootView
            if(!anchor.isAttachedToWindow || root.width<=0) return@post
            val at=IntArray(2).also { root.getLocationOnScreen(it) }
            val window=IntArray(2).also { anchor.rootView.getLocationOnScreen(it) }
            val area=Rect(0,0,root.width,root.height).apply { offset(at[0]-window[0],at[1]-window[1]) }
            if(!area.intersect(0,0,anchor.rootView.width,anchor.rootView.height)) return@post
            // Words lie under the words of a menu, so it is always frosted at least this much.
            val step=maxOf(look(level).frost,7f)/4f*card.resources.displayMetrics.density
            val photo=Bitmap.createBitmap((area.width()/step).toInt().coerceAtLeast(1),(area.height()/step).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
            runCatching {
                PixelCopy.request(PixelCopy.Request.Builder.ofWindow(anchor).setSourceRect(area).setDestinationBitmap(photo).build(),card.context.mainExecutor) {
                    if(it.status==PixelCopy.SUCCESS && card.isAttachedToWindow) pane.show(V7PosterView.blur(photo,1f,4))
                }
            }
        }
    }

    /**
     * A sheet of clear glass (Q-222). [under], the window it lies on, is photographed once and blurred until no word can be
     * read; the picture stays where it is while the sheet slides over it. Without glass the sheet is solid in the same colour.
     */
    fun sheet(panel:View,under:Window?,radius:Float):Boolean {
        val light=ReferenceUi.theme==AppTheme.LIGHT
        val ink=when { light -> 0xFFFFFF;ReferenceUi.rain -> 0x182031;else -> 0x141622 }
        apply(panel,radius,ink or ((if(light) 0xB4 else 0x94) shl 24),if(light) 0xFFFAF8F2.toInt() else ink or (0xFF shl 24))
        val pane=(panel.background as Pane).apply { shadow=1f;steady=true }
        val page=under?.decorView
        if(level==0 || !pane.glass || page==null || page.width<=0) return false
        val step=5f*panel.resources.displayMetrics.density
        val photo=Bitmap.createBitmap((page.width/step).toInt().coerceAtLeast(1),(page.height/step).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
        val at=IntArray(2).also { page.getLocationOnScreen(it) }
        return runCatching {
            PixelCopy.request(under,photo,{ if(it==PixelCopy.SUCCESS && panel.isAttachedToWindow) pane.lay(V7PosterView.blur(photo,1f,2),at,page.width,page.height) },Handler(Looper.getMainLooper()))
        }.isSuccess
    }

    private class Pane(private val owner:View,private val corners:Float,private val fill:Int,private val solid:Int,behind:View?):Drawable() {
        private val d=owner.resources.displayMetrics.density
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        private val rim=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE;strokeWidth=d*.7f }
        private val box=RectF()
        private val backdrop=if(supported) Backdrop(owner,this,corners,behind) else null
        val glass get()=backdrop!=null
        val liveBackdrop=backdrop!=null && behind!=null
        /** Cards lie flat on the page; popups cast a shadow. */
        var shadow=0f
        var feels=false
        /** Keeps its tint at every step: much is read on it. */
        var steady=false
        var press=0f
        var pullX=0f
        var pullY=0f
        var touchX=0f
        var touchY=0f
        fun show(picture:Bitmap) { if(Build.VERSION.SDK_INT>=31) backdrop?.show(picture) }
        fun lay(picture:Bitmap,at:IntArray,w:Int,h:Int) { if(Build.VERSION.SDK_INT>=31) backdrop?.lay(picture,at,w,h) }
        private fun shade(level:Int,glass:Boolean)=if(steady && glass) fill else tint(level,solid,fill,glass)
        override fun draw(canvas:Canvas) {
            val level=LiquidGlass.level // Drawable has a "level" of its own
            val clear=level>0 && Build.VERSION.SDK_INT>=31 && canvas.isHardwareAccelerated
            if(clear && backdrop?.draw(canvas,level,shade(level,true))==true && Build.VERSION.SDK_INT>=33) return
            box.set(bounds)
            paint.color=shade(level,clear && backdrop?.ready==true)
            canvas.drawRoundRect(box,corners,corners,paint)
            box.inset(rim.strokeWidth/2,rim.strokeWidth/2)
            canvas.drawRoundRect(box,corners,corners,rim)
        }
        override fun onBoundsChange(bounds:Rect) {
            if(bounds.height()>0) rim.shader=LinearGradient(0f,0f,0f,bounds.height().toFloat(),0x66FFFFFF,0x10FFFFFF,Shader.TileMode.CLAMP)
        }
        override fun getOutline(outline:android.graphics.Outline) { outline.setRoundRect(bounds,corners);outline.alpha=shadow }
        override fun setAlpha(alpha:Int) {}
        override fun setColorFilter(filter:ColorFilter?) {}
        @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
    }

    /**
     * A thick pane: the picture is pulled towards the centre and squeezed along the edge, a little more for blue than for
     * red, its colours get richer, then the tint, and a thin rim lit from the top left with a weaker echo opposite.
     */
    private const val LENS="""
        uniform shader content;
        uniform float2 size;
        uniform float radius;
        uniform float depth;
        uniform float bend;
        uniform float split;
        uniform float line;
        uniform float day;
        uniform float press;
        uniform float2 touch;
        uniform float4 tint;
        half4 main(float2 p) {
            float2 h=size*.5;
            float2 c=p-h;
            float2 q=abs(c)-h+radius;
            float d=length(max(q,0.0))+min(max(q.x,q.y),0.0)-radius;
            float e=clamp(1.0+d/depth,0.0,1.0);
            float2 n=(q.x>0.0 && q.y>0.0) ? normalize(q) : (q.x>q.y ? float2(1.0,0.0) : float2(0.0,1.0));
            n*=float2(c.x<0.0 ? -1.0 : 1.0, c.y<0.0 ? -1.0 : 1.0);
            float2 s=p-c*press*.10*(1.0-e);
            float2 o=n*e*e*bend*(1.0+press*.35);
            float3 k=float3(content.eval(s-o*(1.0-split)).r,content.eval(s-o).g,content.eval(s-o*(1.0+split)).b);
            k=mix(float3(dot(k,float3(.213,.715,.072))),k,1.5);
            k=mix(k,tint.rgb,tint.a);
            float lit=dot(n,float2(-.447,-.894));
            float edge=smoothstep(-2.2*line,-.7*line,d);
            float shine=lit>0.0 ? lit*lit : lit*lit*.55;
            k+=mix(.055,.0,day)*(1.0-p.y/size.y);
            k+=e*e*e*max(lit,0.0)*.09;
            k+=edge*mix(.10+.46*shine,.22+.3*shine,day);
            float2 f=(p-touch)/(line*46.0);
            k+=press*.14*exp(-dot(f,f));
            return half4(half3(clamp(k,0.0,1.0)),1.0);
        }"""
    // Compiled once; every pane sets its own values before drawing.
    private val lens by lazy(LazyThreadSafetyMode.NONE) { if(Build.VERSION.SDK_INT>=33) RuntimeShader(LENS) else null }

    @TargetApi(33)
    private fun aim(lens:RuntimeShader,w:Float,h:Float,radius:Float,d:Float,look:Look,tint:Int,press:Float=0f,x:Float=0f,y:Float=0f) {
        lens.setFloatUniform("size",w,h)
        lens.setFloatUniform("radius",radius)
        lens.setFloatUniform("depth",minOf(20f*d,h*.46f))
        lens.setFloatUniform("bend",minOf(look.bend*d,h*.6f))
        lens.setFloatUniform("split",look.split)
        lens.setFloatUniform("line",d)
        lens.setFloatUniform("day",if(ReferenceUi.theme==AppTheme.LIGHT) 1f else 0f)
        lens.setFloatUniform("press",press)
        lens.setFloatUniform("touch",x,y)
        lens.setFloatUniform("tint",Color.red(tint)/255f,Color.green(tint)/255f,Color.blue(tint)/255f,Color.alpha(tint)/255f)
    }

    /** What one step looks like: the same glass over a few coloured pills. */
    class SampleView(context:Context,private val step:Int):View(context) {
        private val d=resources.displayMetrics.density
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        private var picture:Bitmap?=null
        override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
            if(w<=0 || h<=0) return
            val look=look(step)
            val pills=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            val c=Canvas(pills).apply { drawColor(if(ReferenceUi.theme==AppTheme.LIGHT) 0xFFE8EDF7.toInt() else 0xFF0E1020.toInt()) }
            listOf(0xFF3E6BF0.toInt(),0xFFFF7A4D.toInt(),0xFFFFD9A0.toInt()).forEachIndexed { i,color ->
                paint.color=color
                c.drawRoundRect(w*(-.3f+i*.42f),h*(.14f+i*.26f),w*(.42f+i*.42f),h*(.34f+i*.26f),h*.1f,h*.1f,paint)
            }
            picture=if(look.frost==0f) pills else V7PosterView.blur(pills,maxOf(1f,look.frost*d/8f),4)
        }
        override fun onDraw(canvas:Canvas) {
            val picture=picture ?: return
            val shader=BitmapShader(picture,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
            shader.setLocalMatrix(Matrix().apply { setScale(width/picture.width.toFloat(),height/picture.height.toFloat()) })
            paint.color=Color.WHITE
            paint.shader=shader
            if(Build.VERSION.SDK_INT>=33 && canvas.isHardwareAccelerated) {
                aim(lens!!,width.toFloat(),height.toFloat(),height*.3f,d*.8f,look(step),tint(step,0,if(ReferenceUi.theme==AppTheme.LIGHT) 0x66FFFFFF else 0x591A1B24,true))
                lens!!.setInputShader("content",shader)
                paint.shader=lens
            }
            canvas.drawRoundRect(0f,0f,width.toFloat(),height.toFloat(),height*.3f,height*.3f,paint)
        }
    }

    @TargetApi(31)
    private class Backdrop(private val owner:View,private val pane:Pane,private val radius:Float,private val behind:View?):View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener {
        private val d=owner.resources.displayMetrics.density
        private val dest=Rect()
        private val filter=Paint(Paint.FILTER_BITMAP_FLAG)
        private val here=IntArray(2)
        private val there=IntArray(2)
        private var sky:V7PosterView?=null
        private var source:Bitmap?=null
        private var sourceShader:BitmapShader?=null
        private val matrix=Matrix()
        private var x=0
        private var y=0
        private val node=if(behind!=null) RenderNode("glass") else null
        private var effectLevel=-1
        private var effectPress=0f
        private var still:Rect?=null
        val ready get()=behind!=null || source!=null
        init { owner.addOnAttachStateChangeListener(this) }
        override fun onViewAttachedToWindow(v:View) {
            // The pages of the tab bar share one window: the sky is the one on the same page.
            sky=generateSequence(v.parent) { it.parent }.filterIsInstance<View>().firstNotNullOfOrNull { it.findViewWithTag<V7PosterView>("form_sky") ?: it.findViewWithTag("v7_poster") }
            v.viewTreeObserver.addOnPreDrawListener(this)
        }
        override fun onViewDetachedFromWindow(v:View) {
            v.viewTreeObserver.removeOnPreDrawListener(this)
            sky=null;source=null;sourceShader=null;node?.discardDisplayList();effectLevel=-1
        }
        override fun onPreDraw():Boolean {
            if(level==0 || !owner.isShown) return true
            still?.let { page ->
                owner.getLocationOnScreen(here)
                if(here[0]!=x || here[1]!=y) { x=here[0];y=here[1];dest.set(page);dest.offset(-x,-y);owner.invalidate() }
                return true
            }
            owner.getLocationInWindow(here)
            if(behind!=null) {
                behind.getLocationInWindow(there)
                // When only part of the glass is repainted (a row fading in behind it), the lens reads outside that
                // part and gets black. Changing an unused property repaints all of it, without asking for another frame.
                node!!.setPivotX(if(node.pivotX==1f) 0f else 1f)
                move(here[0]-there[0]+behind.scrollX,here[1]-there[1]+behind.scrollY,null)
            } else {
                val background=sky ?: return true
                background.getLocationInWindow(there)
                move(here[0]-there[0],here[1]-there[1],background.frosted(look(level).frost))
            }
            return true
        }
        fun show(picture:Bitmap) {
            source=picture;sourceShader=BitmapShader(picture,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
            dest.set(0,0,owner.width,owner.height)
            owner.invalidate()
        }
        /** [picture] shows the window at [at], [w] by [h] on the screen, and does not move with the glass. */
        fun lay(picture:Bitmap,at:IntArray,w:Int,h:Int) {
            source=picture;sourceShader=BitmapShader(picture,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
            still=Rect(at[0],at[1],at[0]+w,at[1]+h);x=Int.MIN_VALUE;owner.invalidate()
        }
        private fun move(dx:Int,dy:Int,soft:Bitmap?) {
            if(dx==x && dy==y && source===soft) return
            x=dx;y=dy
            if(source!==soft) { source=soft;sourceShader=soft?.let { BitmapShader(it,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP) } }
            sky?.let { dest.set(-x,-y,it.width-x,it.height-y) }
            owner.invalidate()
        }
        fun draw(canvas:Canvas,level:Int,tint:Int):Boolean {
            if(behind!=null) return drawBehind(canvas,level,tint)
            val bitmap=source ?: return false
            if(!dest.intersects(0,0,owner.width,owner.height)) return false
            if(Build.VERSION.SDK_INT>=33) {
                val lens=lens!!
                aim(lens,owner.width.toFloat(),owner.height.toFloat(),radius,d,look(level),tint,pane.press,pane.touchX,pane.touchY)
                matrix.setScale(dest.width()/bitmap.width.toFloat(),dest.height()/bitmap.height.toFloat())
                matrix.postTranslate(dest.left.toFloat(),dest.top.toFloat())
                sourceShader!!.setLocalMatrix(matrix)
                sourceShader!!.filterMode=BitmapShader.FILTER_MODE_LINEAR
                lens.setInputShader("content",sourceShader!!)
                filter.shader=lens
                canvas.drawRect(0f,0f,owner.width.toFloat(),owner.height.toFloat(),filter)
            } else canvas.drawBitmap(bitmap,null,dest,filter)
            return true
        }
        private fun drawBehind(canvas:Canvas,level:Int,tint:Int):Boolean {
            val node=node!!;val view=behind!!
            if(view.width<=0 || owner.width<=0 || owner.height<=0) return false
            // Quarter-res blur + lens pass: frosted glass has no sub-4px detail, cutting GPU blur + AGSL cost ~16x.
            val scale=0.25f
            val nw=(owner.width*scale).toInt().coerceAtLeast(1)
            val nh=(owner.height*scale).toInt().coerceAtLeast(1)
            if(node.setPosition(0,0,nw,nh) || effectLevel!=level) {
                effectLevel=level
                // Words scroll under the search field: they melt into colour at every step, so its own text stays readable.
                val frost=maxOf(look(level).frost,9f)*d*scale
                val soft=RenderEffect.createBlurEffect(frost,frost,Shader.TileMode.CLAMP)
                node.setRenderEffect(if(Build.VERSION.SDK_INT>=33) {
                    aim(lens!!,nw.toFloat(),nh.toFloat(),radius*scale,d*scale,look(level),tint)
                    RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(lens!!,"content"),soft)
                } else soft)
            }
            val recording=node.beginRecording()
            recording.drawColor(ReferenceUi.BACKGROUND)
            recording.scale(scale,scale)
            recording.translate(-x.toFloat(),-y.toFloat())
            recording.clipRect(x.toFloat(),y.toFloat(),(x+owner.width).toFloat(),(y+owner.height).toFloat())
            view.draw(recording)
            node.endRecording()
            canvas.save()
            canvas.scale(owner.width/nw.toFloat(),owner.height/nh.toFloat())
            canvas.drawRenderNode(node)
            canvas.restore()
            return true
        }
    }
}

/** Q-95/Q-111: slanted rain falling behind the content of the "Mưa" theme. */
internal class RainView(context:Context):View(context) {
    private val d=resources.displayMetrics.density
    private val side=(170*d).toInt()
    private val matrix=Matrix()
    private val paint=Paint(Paint.FILTER_BITMAP_FLAG).apply { color=0xFFDFE7FF.toInt() }
    private val shader=BitmapShader(tile(side),Shader.TileMode.REPEAT,Shader.TileMode.REPEAT)
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO;tag="rain" }

    private fun falling()=ReferenceUi.duration()>0L && !DeviceTier.low &&
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode!=true

    override fun onDraw(canvas:Canvas) {
        val now=drawingTime // the beat of the screen, not of the drawing: every step is as long as the one before
        // Nobody has touched the phone for a while: the rain slows down and stands still, and costs nothing until the next touch.
        val speed=if(covered || !falling()) 0f else (1f-(now-touched-REST_MS)/EASE_MS.toFloat()).coerceIn(0f,1f)
        if(last>0L) run=(run+(now-last).coerceIn(0L,200L)*speed)%CYCLE_MS
        last=if(speed>0f) now else 0L
        val t=run/CYCLE_MS
        // One cycle moves whole tiles both ways, so the loop has no visible seam.
        matrix.setTranslate(-side*t,side*6f*t)
        shader.setLocalMatrix(matrix)
        paint.shader=shader
        canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),paint)
        // One appointment at a time: a draw for another reason must not start a second, never-ending series.
        removeCallbacks(next)
        if(speed>0f) postDelayed(next,FRAME_MS)
    }

    /** Rain under a menu or another page holds still (it costs frames and battery there) and goes on from the same spot. */
    private var covered=false
    private var run=0f
    private var last=0L
    internal val resting get()=last==0L
    private val next=Runnable { invalidate() }
    override fun onWindowFocusChanged(focused:Boolean) {
        super.onWindowFocusChanged(focused)
        covered=!focused
        if(focused) wake()
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow();live.add(this);wake() }
    override fun onDetachedFromWindow() { live.remove(this);removeCallbacks(next);super.onDetachedFromWindow() }

    companion object {
        /** 20 seconds untouched, then three to come to rest. */
        private const val REST_MS=20_000L
        private const val EASE_MS=3_000L
        private var touched=0L
        private val live=mutableSetOf<RainView>()
        fun wake() { touched=SystemClock.uptimeMillis();for(rain in live) if(rain.resting) rain.invalidate() }
        private const val CYCLE_MS=6600L
        /** Counted from the end of a draw: three beats of a 120 Hz screen, 40 pictures a second. */
        private const val FRAME_MS=20L
        var cached:Bitmap?=null
        fun tile(side:Int):Bitmap {
            cached?.let { if(it.width==side) return it }
            val k=side/200f
            var seed=5L
            fun next():Float { seed=seed*16807%2147483647;return seed/2147483647f }
            return Bitmap.createBitmap(side,side,Bitmap.Config.ALPHA_8).also { bitmap ->
                val c=Canvas(bitmap);val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND }
                repeat(46) {
                    val x=next()*200;val y=next()*200;val l=8+next()*18
                    p.alpha=((.14f+next()*.26f)*255*.75f).toInt();p.strokeWidth=(.5f+next()*.5f)*k
                    for(dy in listOf(0,200,-200)) c.drawLine(x*k,(y+dy)*k,(x-l*.16f)*k,(y+dy+l)*k,p)
                }
                cached=bitmap
            }
        }
    }
}
