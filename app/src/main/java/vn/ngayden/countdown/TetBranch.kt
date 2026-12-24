package vn.ngayden.countdown

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Q-231: Tết on the landscape widgets. A branch of peach blossom at night and in the rain, of yellow apricot by day. It grows into the
 * free part of the picture: never over a word, never over the heart of the sun.
 */
internal object TetBranch {
    /**
     * How far the branch is open, 0 to 1; null when it is not the season. All widgets have it from the 23rd of the last lunar month to
     * the 7th of the first; one that counts to Tết itself ([to] are its days) shows its buds a month ahead.
     */
    fun bloom(today:LocalDate,to:Collection<LocalDate> = emptyList()):Float? {
        val lunar=Lunar.fromSolar(today)
        if(lunar.month==1 && !lunar.leap && lunar.day<=7) return 1f
        if(lunar.month<11) return null
        val tet=Lunar.toSolar(1,1,lunar.year+1) ?: return null
        val left=ChronoUnit.DAYS.between(today,tet)
        if(!(lunar.month==12 && lunar.day>=23) && !(tet in to && left<=MONTH)) return null
        return (1-left/MONTH.toFloat()).coerceIn(0f,1f).pow(1.4f)
    }
    private const val MONTH=30L

    private class Flower(val x:Float,val y:Float,val r:Float,val turn:Float,val open:Boolean)
    private class Wood(val x0:Float,val y0:Float,val x1:Float,val y1:Float,val bend:Float,val width:Float)

    private val PETALS=Path().apply {
        val one=Path().apply { moveTo(0f,0f);cubicTo(-.48f,-.27f,-.58f,-.82f,-.22f,-1f);lineTo(0f,-.86f);lineTo(.22f,-1f);cubicTo(.58f,-.82f,.48f,-.27f,0f,0f);close() }
        repeat(5) { addPath(one,Matrix().apply { setRotate(it*72f) }) }
    }
    private val PETAL=Path().apply { moveTo(0f,0f);cubicTo(-.38f,-.17f,-.41f,-.68f,0f,-.92f);cubicTo(.34f,-.68f,.34f,-.2f,0f,0f);close() }

    /** [area] is where the branch may show, [taken] the words, [suns] their centre and radius, [k] pixels for one unit. It [hang]s from the top where the list stands on the right. */
    fun draw(c:Canvas,area:RectF,taken:List<RectF>,suns:List<Triple<Float,Float,Float>>,open:Float,day:Boolean,k:Float,hang:Boolean=false) {
        val w=area.width();val h=area.height();val u=(min(w,h)/150f).coerceIn(.5f,1.2f);val size=7.4f*u
        // Always the same tree: a widget is drawn many times a day.
        var seed=52*7919L%2147483647
        fun dice():Float { seed=seed*16807%2147483647;return seed/2147483647f }
        fun roll(a:Float,b:Float)=a+(b-a)*dice()
        fun clear(x:Float,y:Float,r:Float)=(!hang || x+r<w-2f) && taken.none { hypot(max(max(it.left-x,x-it.right),0f),max(max(it.top-y,y-it.bottom),0f))<r+3f } &&
            suns.none { (sx,sy,sr) -> hypot(x-sx,y-sy)<sr*.62f+r*.6f }
        val wood=mutableListOf<Wood>();val flowers=mutableListOf<Flower>()
        fun flower(x:Float,y:Float,r:Float):Boolean {
            val turn=roll(0f,72f);val late=dice()
            if(!clear(x,y,r) || flowers.any { hypot(it.x-x,it.y-y)<(it.r+r)*.66f }) return false
            flowers+=Flower(x,y,r,turn,late<.12f+.88f*open);return true
        }
        fun grow(x0:Float,y0:Float,way:Float,length:Float,thick:Float) {
            var x=x0;var y=y0;var angle=way;var gone=0f;val step=23f*u
            while(gone<length) {
                val drift=roll(-.42f,.42f)
                val next=listOf(0f,-.45f,.45f,-.9f,.9f).map { way+(angle-way)*.5f+drift+it }.firstOrNull { a -> listOf(.5f,1f).all { clear(x+cos(a)*step*it,y+sin(a)*step*it,size*.35f) } } ?: break
                val nx=x+cos(next)*step;val ny=y+sin(next)*step;val left=1-gone/length;val now=thick*(.34f+.66f*left)
                wood+=Wood(x,y,nx,ny,roll(-2.5f,2.5f)*u,now)
                for(side in listOf(-1f,1f)) for(turn in 0..3) {
                    // A twig that would touch a word is tried again, shorter.
                    val at=roll(.1f,.95f);val bx=x+(nx-x)*at;val by=y+(ny-y)*at;val a=next+side*roll(.5f,1.2f);val l=roll(9f,19f)*u*(.65f+.45f*left)*(1-.2f*turn)
                    val ex=bx+cos(a)*l;val ey=by+sin(a)*l;val r=size*roll(.72f,1.12f)*(1-.08f*turn)
                    if(!flower(ex,ey,r)) continue
                    wood+=Wood(bx,by,ex,ey,roll(-2f,2f)*u,now*.3f)
                    if(dice()<.6f) flower((bx+ex)/2,(by+ey)/2,size*roll(.5f,.72f))
                    // Blossoms come in clusters.
                    val b=a+side*roll(.9f,1.7f);flower(ex+cos(b)*r*1.45f,ey+sin(b)*r*1.45f,size*roll(.6f,.95f))
                    flower(ex+cos(a)*r*1.7f,ey+sin(a)*r*1.7f,size*.3f)
                    break
                }
                flower(nx,ny,size*roll(.8f,1.15f))
                x=nx;y=ny;angle=next;gone+=step
            }
        }
        val pi=PI.toFloat();val out=5*u
        if(hang) { grow(w*.86f,-out,pi*.5f+.1f,h*.62f,4.6f*u);grow(w*.97f,-out,pi*.5f+.75f,h*.2f,2.8f*u) }
        else if(w>=h*1.45f) { grow(w+out,h*.03f,pi-.14f,w*.5f,5.4f*u);grow(w+out,h*.68f,pi+.24f,w*.17f,3.4f*u) }
        else { grow(w+out,h*.74f,pi+.98f,h*.36f,5f*u);grow(w+out,h*.06f,pi-.72f,h*.2f,3f*u) }

        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        c.save();c.clipRect(area);c.translate(area.left,area.top)
        p.style=Paint.Style.STROKE;p.strokeCap=Paint.Cap.ROUND
        for((color,share) in listOf((if(day) 0xff6b4a35 else 0xff3a1d29).toInt() to 1f,(if(day) 0xffa8805f else 0xff80505a).toInt() to .3f)) wood.forEach {
            // The second pass is the light on the upper side of the wood.
            val up=if(share<1f) it.width*.24f else 0f
            p.color=color;p.strokeWidth=max(it.width*share,.5f)
            c.drawPath(Path().apply { moveTo(it.x0,it.y0-up);quadTo((it.x0+it.x1)/2+it.bend,(it.y0+it.y1)/2+it.bend-up,it.x1,it.y1-up) },p)
        }
        val (heart,middle,tip)=if(day) Triple(0xfff39a12.toInt(),0xffffd23c.toInt(),0xfffff3b4.toInt()) else Triple(0xffe8446f.toInt(),0xffff9cb5.toInt(),0xffffe6ec.toInt())
        val petals=RadialGradient(0f,0f,1f,intArrayOf(heart,middle,tip),floatArrayOf(0f,.5f,1f),Shader.TileMode.CLAMP)
        flowers.sortedBy { it.open }.forEach { f ->
            c.save();c.translate(f.x,f.y);c.rotate(f.turn);c.scale(f.r,f.r)
            if(!f.open || f.r<size*.4f) {
                p.style=Paint.Style.FILL;p.shader=petals;c.drawOval(-.3f,-.42f,.3f,.3f,p);p.shader=null
            } else {
                p.style=Paint.Style.FILL;p.shader=petals;c.drawPath(PETALS,p);p.shader=null
                p.style=Paint.Style.STROKE;p.strokeWidth=.045f;p.color=heart;p.alpha=90;c.drawPath(PETALS,p);p.alpha=255
                if(f.r*k>9f) { p.color=0xfffff3d0.toInt();p.strokeWidth=.05f;repeat(8) { val a=it*pi/4;c.drawLine(0f,0f,cos(a)*.36f,sin(a)*.36f,p) } }
                p.style=Paint.Style.FILL;p.color=0xffffd76a.toInt();repeat(8) { val a=it*pi/4;c.drawCircle(cos(a)*.4f,sin(a)*.4f,.065f,p) }
                p.color=if(day) 0xffc96a12.toInt() else 0xffb51f45.toInt();c.drawCircle(0f,0f,.12f,p)
            }
            c.restore()
        }
        // Petals on the wind, more of them every day.
        if(flowers.isNotEmpty()) repeat((w*h/2600f*open*open).roundToInt().coerceAtMost(16)) {
            val x=roll(w*.25f,w*.97f);val y=roll(h*.36f,h*.95f);val r=size*roll(.36f,.6f);val turn=roll(0f,360f);val a=roll(.55f,.95f)
            if(clear(x,y,r)) { c.save();c.translate(x,y);c.rotate(turn);c.scale(r,r);p.style=Paint.Style.FILL;p.color=Color.argb((a*255).roundToInt(),Color.red(middle),Color.green(middle),Color.blue(middle));c.drawPath(PETAL,p);c.restore() }
        }
        c.restore()
    }
}
