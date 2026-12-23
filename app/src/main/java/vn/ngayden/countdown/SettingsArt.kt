package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/** Q-179: a background of the app as one of our postage stamps, drawn with the home screen's own sky. */
internal class SkyStampView(context:Context,private val look:AppTheme,private val chosen:Boolean=false):View(context) {
    private var picture:Bitmap?=null
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        picture=if(w>0 && h>0) Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { render(Canvas(it),w.toFloat(),h.toFloat()) } else null
    }
    override fun onDraw(canvas:Canvas) {
        picture?.let { canvas.drawBitmap(it,0f,0f,null) }
        if(!chosen) return
        val d=resources.displayMetrics.density;val r=10.5f*d;val x=width-r;val y=height-r
        paint.style=Paint.Style.FILL;paint.color=ReferenceUi.ACCENT;canvas.drawCircle(x,y,r,paint)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=2f*d;paint.strokeCap=Paint.Cap.ROUND;paint.color=ReferenceUi.ON_ACCENT
        canvas.drawLine(x-4.2f*d,y+.3f*d,x-1.2f*d,y+3.3f*d,paint);canvas.drawLine(x-1.2f*d,y+3.3f*d,x+4.4f*d,y-3f*d,paint)
        paint.style=Paint.Style.FILL
    }
    private fun render(c:Canvas,w:Float,h:Float) {
        val notch=w*.032f
        val paper=DawnArt.stampPerforatedPath(w,h,notch,notch*2.9f)
        paint.color=DawnArt.PAPER_CREAM
        c.drawPath(paper,paint)
        // On white cards only this line shows the perforation.
        paint.style=Paint.Style.STROKE;paint.strokeWidth=resources.displayMetrics.density*.6f;paint.color=if(ReferenceUi.theme==AppTheme.LIGHT) 0x40463C28 else 0
        c.drawPath(paper,paint);paint.style=Paint.Style.FILL
        val inset=notch*2.1f
        val aw=(w-2*inset).toInt();val ah=(h-2*inset).toInt()
        fun sky(theme:AppTheme) { c.save();c.clipRect(0,0,aw,ah);V7PosterView(context,theme==AppTheme.LIGHT).paintSky(c,aw,ah,theme==AppTheme.RAIN);c.restore() }
        c.translate(inset,inset)
        if(look!=AppTheme.SYSTEM) sky(look) else {
            sky(AppTheme.DAWN)
            // Night above, day below: the phone decides.
            c.save();c.clipPath(Path().apply { moveTo(aw.toFloat(),0f);lineTo(aw.toFloat(),ah.toFloat());lineTo(0f,ah.toFloat());close() })
            sky(AppTheme.LIGHT);c.restore()
        }
    }
}

/** Q-179: the glowing thread of the home list, here running from icon to icon down the whole page. */
internal class IconThread(private val page:LinearLayout):android.graphics.drawable.Drawable() {
    private val d=page.resources.displayMetrics.density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeWidth=1.2f*d }
    private val colors=if(ReferenceUi.theme==AppTheme.LIGHT) intArrayOf(0xFF2F48D8.toInt(),0xFF8A5BE0.toInt(),0xFFFF7A5C.toInt(),0xFFE7A35C.toInt())
        else intArrayOf(0xFF3D5BFF.toInt(),0xFFB45BE0.toInt(),0xFFFF7A5C.toInt(),0xFFFFC9A8.toInt())
    private val shader=LinearGradient(0f,0f,0f,1f,colors,floatArrayOf(0f,.4f,.75f,1f),Shader.TileMode.CLAMP)
    private val matrix=Matrix()
    override fun draw(canvas:Canvas) {
        var x=0f;var first=-1f;var last=-1f;var from=-1f
        val lines=ArrayList<Float>()
        for(g in 0 until page.childCount) {
            val group=page.getChildAt(g) as? ViewGroup ?: continue
            if(group.visibility!=View.VISIBLE) continue
            for(i in 0 until group.childCount) {
                val row=group.getChildAt(i) as? LineRow ?: continue
                if(row.visibility!=View.VISIBLE || row.iconView.visibility!=View.VISIBLE) continue
                val top=group.top+row.top+row.iconView.top.toFloat();val bottom=top+row.iconView.height
                x=group.left+row.left+row.iconView.left+row.iconView.width/2f
                if(first<0) first=bottom
                if(from>=0 && top-from>14*d) { lines+=from+6*d;lines+=top-6*d }
                from=bottom;last=top
            }
        }
        if(lines.isEmpty()) return
        matrix.setScale(1f,(last-first).coerceAtLeast(1f));matrix.postTranslate(0f,first);shader.setLocalMatrix(matrix)
        paint.shader=shader
        for(i in lines.indices step 2) canvas.drawLine(x,lines[i],x,lines[i+1],paint)
    }
    override fun setAlpha(alpha:Int) {}
    override fun setColorFilter(filter:ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
