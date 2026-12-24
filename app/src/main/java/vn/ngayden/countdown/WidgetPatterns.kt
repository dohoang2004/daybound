package vn.ngayden.countdown

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Q-159: the filled patterns, stored index [FIRST] and up. Shapes are solid in one layer, so overlaps never show. */
object WidgetPatterns {
    const val FIRST=19
    /** Vietnamese names in stored order. */
    val NAMES=listOf("Cây lá","Mắt lưới","Hoa dại","Tam giác","Bàn cờ uốn","Lá nhiệt đới","Hoa hồng","Vân đồng tâm","Mây cuộn","Cánh hoa","Khảm","Vằn")
    /** Line patterns are lighter than the card, filled ones darker, which also helps white text. */
    /** The colour chosen for this event's pattern, else the one that goes with [fg]. A chosen colour is drawn strong enough to be seen as that colour. */
    fun ink(e:Event,fg:Int,strength:Float=1f)=e.patternColor?.let { chosen -> Paint(Paint.ANTI_ALIAS_FLAG).apply { color=chosen;alpha=((if(e.pattern<FIRST || e.pattern==22) 190 else 130)*strength).toInt().coerceAtMost(255);strokeWidth=1.5f } } ?: ink(e.pattern,fg,strength)
    fun ink(kind:Int,fg:Int,strength:Float=1f)=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val light=kind<FIRST || kind==22
        color=if(light) fg else if(fg==Color.WHITE) Color.BLACK else fg
        alpha=((if(kind<FIRST) 51 else if(kind==22) 46 else 27)*strength).toInt().coerceAtMost(255)
        strokeWidth=1.5f
    }
    fun draw(c:Canvas,w:Float,h:Float,kind:Int,p:Paint) {
        val layer=c.saveLayer(0f,0f,w,h,Paint().apply { alpha=p.alpha;xfermode=p.xfermode })
        val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=p.color or (0xff shl 24);strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND }
        when(kind) {
            19 -> tree(c,w,h,ink);20 -> lattice(c,w,h,ink);21 -> tiled(c,w,h,92f) { flowers(c,ink) };22 -> net(c,w,h,ink)
            23 -> checks(c,w,h,ink);24 -> tiled(c,w,h,118f) { fronds(c,ink) };25 -> tiled(c,w,h,78f) { rose(c,ink) };26 -> contours(c,w,h,ink)
            27 -> tiled(c,w,h,84f) { swirls(c,ink) };28 -> petals(c,w,h,ink);29 -> mosaic(c,w,h,ink);30 -> zebra(c,w,h,ink)
        }
        c.restoreToCount(layer)
    }
    /** The same number for the same place every time, 0 to 1. */
    private fun chance(x:Int,y:Int,salt:Int=0):Float { val v=sin(x*127.1+y*311.7+salt*74.7)*43758.5453;return (v-floor(v)).toFloat() }
    private fun Paint.fill()=apply { style=Paint.Style.FILL }
    private fun Paint.line(width:Float)=apply { style=Paint.Style.STROKE;strokeWidth=width }
    /** Repeats a square of edge [t], every other row half a square along. */
    private fun tiled(c:Canvas,w:Float,h:Float,t:Float,each:()->Unit) {
        for(row in -1..(h/t).toInt()+1) for(col in -1..(w/t).toInt()+1) {
            c.save();c.translate(col*t+(if(row%2!=0) t/2 else 0f),row*t);each();c.restore()
        }
    }
    private inline fun Canvas.at(x:Float,y:Float,turn:Float=0f,scale:Float=1f,block:()->Unit) { save();translate(x,y);rotate(turn);scale(scale,scale);block();restore() }
    /** Almond from the origin upwards. */
    private fun almond(long:Float,wide:Float)=Path().apply { moveTo(0f,0f);cubicTo(-wide,-long*.3f,-wide*.8f,-long*.75f,0f,-long);cubicTo(wide*.8f,-long*.75f,wide,-long*.3f,0f,0f);close() }

    /** A leaf cut into lobes along its rib. */
    private fun leaf(c:Canvas,p:Paint,long:Float) {
        p.fill()
        for(i in 0..3) { val at=-long*(.1f+i*.2f);val lobe=long*(.42f-abs(i-1)*.06f);for(side in intArrayOf(-1,1)) c.at(side*long*.02f,at,side*42f) { c.drawPath(almond(lobe,long*.105f),p) } }
        c.at(0f,-long*.8f) { c.drawPath(almond(long*.3f,long*.09f),p) }
    }
    private fun tree(c:Canvas,w:Float,h:Float,p:Paint) {
        val unit=min(w,h).coerceIn(90f,260f)/162f
        fun branch(x:Float,y:Float,angle:Float,long:Float,wide:Float,bend:Float,depth:Int,seed:Int) {
            val a=(angle-90)*PI.toFloat()/180;val b=(angle+bend-90)*PI.toFloat()/180
            val mx=x+cos(a)*long*.55f;val my=y+sin(a)*long*.55f;val ex=mx+cos(b)*long*.55f;val ey=my+sin(b)*long*.55f
            c.drawPath(Path().apply { moveTo(x,y);quadTo(mx,my,ex,ey) },p.line(wide))
            if(depth==0) {
                for(t in intArrayOf(-58,0,58)) c.at(ex,ey,angle+bend+t+chance(seed,t)*14-7) { leaf(c,p,(25f+chance(seed,t,2)*5)*unit) }
                return
            }
            for((i,turn) in floatArrayOf(-44f,40f).withIndex()) branch(ex,ey,angle+bend+turn+chance(seed,i)*16-8,long*(.74f+chance(seed,i,3)*.12f),wide*.62f,(if(i==0) 26f else -26f),depth-1,seed*2+i+1)
            // Leaves close the gap on the outside of a bend.
            c.at((x+mx)/2,(y+my)/2,angle+(if(bend>0) -62f else 62f)) { c.translate(0f,-wide*.8f);leaf(c,p,24f*unit) }
        }
        val high=max(h,w*.8f)
        branch(w*.64f,h+4,-6f,high*.36f,11f*unit,-10f,3,1)
        branch(w*.63f,h-high*.1f,-62f,high*.3f,6f*unit,26f,2,20)
        branch(w*.66f,h-high*.12f,58f,high*.28f,6f*unit,-26f,2,30)
    }
    private fun lattice(c:Canvas,w:Float,h:Float,p:Paint) {
        val cw=46f;val ch=38f;p.line(4.2f);p.pathEffect=CornerPathEffect(8f)
        fun ring(x:Float,y:Float,rx:Float,ry:Float) = c.drawPath(Path().apply { moveTo(x-rx,y);lineTo(x-rx*.34f,y-ry);lineTo(x+rx*.34f,y-ry);lineTo(x+rx,y);lineTo(x+rx*.34f,y+ry);lineTo(x-rx*.34f,y+ry);close() },p)
        for(row in 0..(h/ch*2).toInt()+2) for(col in -1..(w/cw).toInt()+1) {
            val x=col*cw+(if(row%2!=0) cw/2 else 0f)+6;val y=row*ch/2
            ring(x,y,cw*.335f,ch*.4f);ring(x,y,cw*.13f,ch*.15f)
        }
        p.pathEffect=null
    }
    private fun flowers(c:Canvas,p:Paint) {
        fun flower(x:Float,y:Float,r:Float,turn:Float) = c.at(x,y,turn) {
            c.drawPath(Path().apply { moveTo(0f,r*.6f);cubicTo(r*.2f,r*1.8f,-r*.9f,r*2.4f,-r*.5f,r*3.7f) },p.line(r*.17f))
            p.fill()
            c.at(-r*.02f,r*1.7f,62f) { c.drawPath(almond(r*1.05f,r*.3f),p) }
            c.at(-r*.25f,r*2.3f,-66f) { c.drawPath(almond(r*1.1f,r*.3f),p) }
            c.at(-r*.52f,r*2.9f,48f) { c.drawPath(almond(r*.95f,r*.27f),p) }
            for(i in 0..4) c.at(0f,0f,i*72f) { c.drawOval(-r*.4f,-r*1.05f,r*.4f,-r*.12f,p) }
            c.drawCircle(0f,0f,r*.3f,p)
        }
        flower(24f,20f,15f,-14f);flower(72f,56f,12.5f,24f);flower(50f,4f,8f,160f)
    }
    private fun net(c:Canvas,w:Float,h:Float,p:Paint) {
        val s=36f;p.line(2.3f)
        fun x(i:Int,j:Int)=(i+(chance(i,j)-.5f)*.85f)*s
        fun y(i:Int,j:Int)=(j+(chance(i,j,5)-.5f)*.85f)*s
        for(j in -1..(h/s).toInt()+2) for(i in -1..(w/s).toInt()+2) {
            c.drawLine(x(i,j),y(i,j),x(i+1,j),y(i+1,j),p);c.drawLine(x(i,j),y(i,j),x(i,j+1),y(i,j+1),p)
            if(chance(i,j,9)<.5f) c.drawLine(x(i,j),y(i,j),x(i+1,j+1),y(i+1,j+1),p) else c.drawLine(x(i+1,j),y(i+1,j),x(i,j+1),y(i,j+1),p)
        }
    }
    private fun checks(c:Canvas,w:Float,h:Float,p:Paint) {
        val s=14f;val cx=w*.66f;val cy=h*.44f;val reach=hypot(w,h)*.62f;val path=Path()
        fun px(x:Float,y:Float):Pair<Float,Float> {
            val dx=x-cx;val dy=y-cy;val d=hypot(dx,dy);val a=.95f*(1-min(d/reach,1f)).pow(1.6f)
            val k=.62f+.38f*min(d/(reach*.55f),1f)
            return cx+(dx*cos(a)-dy*sin(a))*k to cy+(dx*sin(a)+dy*cos(a))*k
        }
        for(j in -4..(h/s).toInt()+4) for(i in -4..(w/s).toInt()+4) if((i+j)%2==0) {
            val x=i*s;val y=j*s;val ring=listOf(0f to 0f,.5f to 0f,1f to 0f,1f to .5f,1f to 1f,.5f to 1f,0f to 1f,0f to .5f)
            ring.forEachIndexed { n,(u,v) -> val (qx,qy)=px(x+u*s,y+v*s);if(n==0) path.moveTo(qx,qy) else path.lineTo(qx,qy) };path.close()
        }
        c.drawPath(path,p.fill())
    }
    private fun fronds(c:Canvas,p:Paint) {
        fun frond(x:Float,y:Float,turn:Float,long:Float,bend:Float) = c.at(x,y,turn) {
            val n=8
            for(i in 0..n) {
                val t=.08f+i*.1f;val sx=bend*long*t*t;val sy=-long*t;val size=long*(.46f*sin(PI.toFloat()*(t*.82f+.14f)).coerceAtLeast(.2f))
                for(side in intArrayOf(-1,1)) c.at(sx+side*long*.018f,sy,side*(66f-t*34f)+bend*t*70) { c.drawPath(almond(size,long*.052f),p.fill()) }
            }
            c.at(bend*long*.9f,-long*.92f,bend*62f) { c.drawPath(almond(long*.24f,long*.05f),p) }
        }
        frond(20f,64f,-22f,62f,.3f);frond(92f,66f,34f,56f,-.28f);frond(56f,122f,6f,60f,.24f);frond(112f,16f,150f,40f,.3f);frond(8f,96f,196f,36f,-.3f)
    }
    private fun rose(c:Canvas,p:Paint) {
        fun petal(r:Float,from:Float,sweep:Float,thick:Float) {
            val a=from*PI.toFloat()/180;val b=(from+sweep)*PI.toFloat()/180;val m=(a+b)/2;val out=r*(1f+sweep/260f)
            c.drawPath(Path().apply {
                moveTo(cos(a)*r,sin(a)*r);quadTo(cos(m)*out*1.18f,sin(m)*out*1.18f,cos(b)*r,sin(b)*r)
                quadTo(cos(m)*(out*1.18f-thick*2.1f),sin(m)*(out*1.18f-thick*2.1f),cos(a)*r,sin(a)*r);close()
            },p.fill())
        }
        c.at(39f,39f) {
            c.drawPath(Path().apply { moveTo(-3f,1f);cubicTo(-3f,-5f,5f,-5f,5f,1f);cubicTo(5f,6f,-4f,7f,-6f,2f) },p.line(2.4f))
            for((ring,r) in floatArrayOf(9.5f,16f,23f,30.5f,38f).withIndex()) { val n=3+(ring+1)/2;for(i in 0 until n) petal(r,i*360f/n+ring*41f,360f/n*1.02f,2.2f+ring*.42f) }
        }
    }
    /** Quarter rings from two opposite corners of every square: whatever way a square is turned, its lines meet those of its neighbours. */
    private fun contours(c:Canvas,w:Float,h:Float,p:Paint) {
        val s=54f;val n=6;val gap=s/n;p.line(gap*.44f)
        for(j in 0..(h/s).toInt()) for(i in 0..(w/s).toInt()) {
            c.save();c.clipRect(i*s,j*s,(i+1)*s,(j+1)*s);c.translate((i+.5f)*s,(j+.5f)*s);c.rotate((chance(i,j,3)*4).toInt()*90f)
            for(k in 0 until n) c.drawCircle(-s/2,-s/2,(k+.5f)*gap,p)
            c.clipOutPath(Path().apply { addCircle(-s/2,-s/2,s,Path.Direction.CW) })
            for(k in 0 until n) c.drawCircle(s/2,s/2,(k+.5f)*gap,p)
            c.restore()
        }
    }
    private fun swirls(c:Canvas,p:Paint) {
        fun curl(x:Float,y:Float,r:Float,turn:Float,flip:Boolean) = c.at(x,y,turn) {
            if(flip) c.scale(-1f,1f)
            c.drawPath(Path().apply {
                for(i in 0..46) { val t=i/46f;val a=t*4.3f*PI.toFloat();val d=r*(.1f+.9f*t.pow(1.15f));val px=cos(a)*d;val py=sin(a)*d;if(i==0) moveTo(px,py) else lineTo(px,py) }
                rQuadTo(r*.5f,-r*.1f+r*.55f,r*1.25f,r*.35f)
            },p.line(r*.2f))
        }
        curl(26f,28f,21f,0f,false);curl(68f,58f,17f,150f,true);curl(66f,14f,9f,60f,false);curl(28f,70f,10f,200f,true)
    }
    private fun petals(c:Canvas,w:Float,h:Float,p:Paint) {
        val s=17.5f;val gap=1.5f;p.fill()
        for(j in 0..(h/s).toInt()) for(i in 0..(w/s).toInt()) {
            val big=(s-2*gap)*.92f;val turned=(i+j)%2==0
            val r=if(turned) floatArrayOf(1f,1f,big,big,1f,1f,big,big) else floatArrayOf(big,big,1f,1f,big,big,1f,1f)
            c.drawPath(Path().apply { addRoundRect(i*s+gap,j*s+gap,(i+1)*s-gap,(j+1)*s-gap,r,Path.Direction.CW) },p)
        }
    }
    /** Two-part slivers along the edges of a net of triangles. */
    private fun mosaic(c:Canvas,w:Float,h:Float,p:Paint) {
        val e=44f;val high=e*.866f;val cut=Paint(p).apply { xfermode=PorterDuffXfermode(PorterDuff.Mode.CLEAR) }.line(1.6f)
        for(j in -1..(h/high).toInt()+1) for(i in -1..(w/e).toInt()+1) for(k in 0..2) c.at(i*e+(if(j%2!=0) e/2 else 0f),j*high,90f+k*60f) {
            val half=e*.262f
            c.drawPath(Path().apply { moveTo(0f,-3f);lineTo(-half,-e*.36f);lineTo(-half*.62f,-e*.62f);lineTo(0f,-e+3);lineTo(half,-e*.64f);lineTo(half*.62f,-e*.38f);close() },p.fill())
            c.drawLine(-half*.8f,-e*.5f,half*.8f,-e*.5f,cut)
        }
    }
    private fun zebra(c:Canvas,w:Float,h:Float,p:Paint) {
        val gap=13f;p.fill()
        for(i in -1..(w/gap).toInt()+1) {
            var y=-90f*chance(i,0);var n=1
            while(y<h) {
                val long=38f+chance(i,n)*104f;val wide=2.2f+chance(i,n,4)*3.4f;val from=y;val steps=14
                fun mid(t:Float):Float { val v=from+t*long;return i*gap+6*sin(v*.041f+i*.42f)+3.5f*sin(v*.093f+i*1.3f) }
                c.drawPath(Path().apply {
                    moveTo(mid(0f),from)
                    for(s in 1..steps) { val t=s/steps.toFloat();lineTo(mid(t)-wide*sin(PI.toFloat()*t).coerceAtLeast(0f).pow(.7f),from+t*long) }
                    for(s in steps-1 downTo 0) { val t=s/steps.toFloat();lineTo(mid(t)+wide*sin(PI.toFloat()*t).coerceAtLeast(0f).pow(.7f),from+t*long) }
                    close()
                },p)
                y+=long+4+chance(i,n,7)*9;n++
            }
        }
    }
}
