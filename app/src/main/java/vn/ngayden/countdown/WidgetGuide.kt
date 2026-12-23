package vn.ngayden.countdown

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import kotlin.math.min

/** Q-161: how to put a widget on the home screen, one drawing for each step. */
internal object WidgetGuide {
    private val STEPS get()=listOf(
        tr("Chụm hai ngón trên màn hình chính") to tr("Hoặc nhấn giữ chỗ trống, rồi chọn Tiện ích."),
        tr("Tìm Daybound") to tr("Gõ Daybound ở ô tìm kiếm, hoặc kéo xuống tới mục Daybound."),
        tr("Chọn cỡ rồi chạm Thêm") to tr("Có tám cỡ, mỗi cỡ là một phong cảnh riêng. Việc cần làm là widget riêng, tích được ngay tại chỗ."),
        tr("Nhấn giữ widget để sửa") to tr("Chọn Sửa tiện ích. Nếu không thấy, mở Daybound, chạm thẻ Widget ở đáy."),
        tr("Chọn sự kiện và nền") to tr("Để trống thì widget tự hiện những ngày gần nhất."),
        tr("Kéo viền để đổi cỡ") to tr("Đổi cỡ là đổi cảnh, sự kiện gần nhất luôn ở chỗ lớn nhất."))

    fun fill(activity:Activity,body:LinearLayout,add:()->Unit) {
        fun dp(n:Float)=ReferenceUi.dp(activity,n)
        body.addView(Button(activity).apply {
            tag="guide_add";text=tr("Thêm ngay");isAllCaps=false;textSize=ReferenceUi.TEXT_ROW;setTextColor(ReferenceUi.ON_ACCENT)
            background=ReferenceUi.shape(activity,ReferenceUi.ACCENT,14f);stateListAnimator=null
            setOnClickListener { ReferenceUi.press(this);add() }
        },LinearLayout.LayoutParams(-1,dp(50f)))
        ReferenceUi.lineNote(body,tr("Máy sẽ hỏi bạn muốn đặt widget ở đâu. Muốn tự đặt thì làm theo sáu bước dưới đây."))
        STEPS.forEachIndexed { i,(title,detail) ->
            val card=ReferenceUi.lineGroup(body).apply { (layoutParams as LinearLayout.LayoutParams).topMargin=dp(16f);tag="guide_step_${i+1}" }
            card.addView(Art(activity,i),LinearLayout.LayoutParams(-1,dp(168f)))
            val row=LinearLayout(activity).apply { setPadding(dp(16f),dp(14f),dp(16f),dp(16f)) }
            row.addView(ReferenceUi.text(activity,"${i+1}",14f,ReferenceUi.ON_ACCENT,bold=true).apply {
                gravity=Gravity.CENTER;background=ReferenceUi.shape(activity,ReferenceUi.ACCENT,13f)
            },LinearLayout.LayoutParams(dp(26f),dp(26f)).apply { marginEnd=dp(12f) })
            val words=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }
            words.addView(ReferenceUi.text(activity,title,16f,bold=true).apply { setPadding(0,dp(2f),0,0) })
            words.addView(ReferenceUi.text(activity,detail,ReferenceUi.TEXT_SUBTITLE,ReferenceUi.MUTED).apply { setLineSpacing(dp(2f).toFloat(),1f);setPadding(0,dp(5f),0,0) })
            row.addView(words,LinearLayout.LayoutParams(0,-2,1f));card.addView(row)
        }
    }

    /** A piece of a phone, drawn in dp around the middle of the view. */
    private class Art(context:Context,val step:Int):View(context) {
        private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val d=resources.displayMetrics.density
        private val day=ReferenceUi.theme==AppTheme.LIGHT
        private val ink=if(day) 0xff1b2239.toInt() else Color.WHITE
        private val accent=ReferenceUi.ACCENT
        private val pictures=when(step) { 2 -> listOf(R.drawable.widget_preview_2x2,R.drawable.widget_preview_3x2);3 -> listOf(R.drawable.widget_preview_2x2);5 -> listOf(R.drawable.widget_preview_3x2);else -> emptyList() }
            .map { BitmapFactory.decodeResource(resources,it,BitmapFactory.Options().apply { inSampleSize=2 }) }
        init { importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
        private fun fill(color:Int,alpha:Float=1f)=p.apply { reset();isAntiAlias=true;isFilterBitmap=true;this.color=color;this.alpha=(alpha*Color.alpha(color)).toInt() }
        private fun line(color:Int,width:Float,alpha:Float=1f)=fill(color,alpha).apply { style=Paint.Style.STROKE;strokeWidth=width;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND }
        private fun Canvas.box(x:Float,y:Float,w:Float,h:Float,r:Float,paint:Paint)=drawRoundRect(x,y,x+w,y+h,r,r,paint)
        private fun Canvas.word(value:String,x:Float,y:Float,size:Float,color:Int=ink,middle:Boolean=false,bold:Boolean=true)=drawText(value,x,y,fill(color).apply {
            textSize=size;typeface=Typeface.create(if(bold) "sans-serif-medium" else "sans-serif",Typeface.NORMAL);if(middle) textAlign=Paint.Align.CENTER })
        private fun Canvas.picture(i:Int,x:Float,y:Float,h:Float):Float {
            val b=pictures[i];val w=h*b.width/b.height;drawBitmap(b,null,RectF(x,y,x+w,y+h),fill(Color.BLACK));return w
        }
        private fun Canvas.icons(alpha:Float) { for(j in 0..2) for(i in 0..3) box(-88f+i*48,20f+j*46,32f,32f,9f,fill(ink,alpha)) }
        /** A fingertip with the way it moves. */
        private fun Canvas.finger(x:Float,y:Float,dx:Float,dy:Float) {
            drawLine(x+dx*.35f,y+dy*.35f,x+dx,y+dy,line(accent,2.4f,.9f))
            val a=kotlin.math.atan2(dy,dx)
            for(t in listOf(-2.5f,2.5f)) drawLine(x+dx,y+dy,x+dx+7*kotlin.math.cos(a+t),y+dy+7*kotlin.math.sin(a+t),line(accent,2.4f,.9f))
            drawCircle(x,y,15f,fill(accent,.28f));drawCircle(x,y,10f,fill(accent))
        }
        override fun onDraw(canvas:Canvas) = with(canvas) {
            val w=width/d;val h=height/d
            save();scale(d,d);translate(w/2,0f)
            val sky=if(day) intArrayOf(0xffa9c9f6.toInt(),0xffd9e6fb.toInt(),0xffffe6cf.toInt()) else if(ReferenceUi.rain) intArrayOf(0xff2a3657.toInt(),0xff525f85.toInt()) else intArrayOf(0xff0d1240.toInt(),0xff2b2468.toInt(),0xff5a2f6e.toInt())
            drawRect(-w/2,0f,w/2,h,p.apply { reset();shader=LinearGradient(0f,0f,0f,h,sky,null,Shader.TileMode.CLAMP) })
            val sheet=if(day) Color.WHITE else 0xff1d1d2b.toInt()
            when(step) {
                0 -> { icons(.2f);finger(-34f,112f,24f,-20f);finger(46f,52f,-24f,20f) }
                1 -> {
                    icons(.1f);box(-110f,22f,220f,170f,22f,fill(sheet))
                    box(-96f,36f,192f,30f,15f,fill(ink,.1f));drawCircle(-81f,50f,5f,line(ink,1.6f,.6f));drawLine(-77.5f,53.5f,-74f,57f,line(ink,1.6f,.6f))
                    word("Daybound",-66f,55.5f,13f)
                    box(-96f,76f,192f,46f,13f,fill(accent,.2f))
                    context.getDrawable(R.mipmap.ic_launcher)?.apply { setBounds(-88,83,-56,115);draw(canvas) }
                    word("Daybound",-46f,103.5f,14f)
                    drawLine(76f,94f,81f,99f,line(ink,1.8f,.6f));drawLine(81f,99f,76f,104f,line(ink,1.8f,.6f))
                    box(-88f,134f,32f,32f,9f,fill(ink,.12f));box(-46f,145f,80f,9f,4.5f,fill(ink,.12f))
                }
                2 -> {
                    box(-128f,18f,256f,170f,22f,fill(sheet,.55f))
                    val left=pictures[0].let { 88f*it.width/it.height };val right=pictures[1].let { 88f*it.width/it.height };val x=-(left+right+14)/2
                    picture(0,x,34f,88f);picture(1,x+left+14,34f,88f)
                    box(-46f,131f,92f,28f,14f,fill(accent));word(tr("Thêm"),0f,149.5f,13.5f,ReferenceUi.ON_ACCENT,true)
                }
                3 -> {
                    icons(.08f);val m=picture(0,-112f,32f,104f)
                    box(-112f+m+12,48f,118f,72f,14f,fill(sheet))
                    box(-112f+m+16,52f,110f,31f,10f,fill(accent,.24f));word(tr("Sửa tiện ích"),-112f+m+26,72f,13f)
                    word(tr("Xoá"),-112f+m+26,106f,13f,ink and 0xffffff or (0x99 shl 24),bold=false)
                }
                4 -> {
                    box(-116f,20f,232f,180f,20f,fill(sheet))
                    listOf(tr("Sinh nhật mẹ") to true,tr("Tết Nguyên Đán") to true,tr("Đi Đà Lạt") to false).forEachIndexed { i,(name,on) ->
                        val y=42f+i*36
                        if(on) { drawCircle(-94f,y,9f,fill(accent));drawPath(Path().apply { moveTo(-98f,y);lineTo(-95f,y+3.2f);lineTo(-90f,y-3.4f) },line(ReferenceUi.ON_ACCENT,1.9f)) }
                        else drawCircle(-94f,y,8.4f,line(ink,1.5f,.45f))
                        word(name,-76f,y+4.8f,13.5f,bold=on);if(i<2) drawLine(-76f,y+18,100f,y+18,line(ink,.6f,.2f))
                    }
                    for((i,c) in listOf(0xff0d1240,0xffa9c9f6,0xff3b4870,0xff1c1c1e).withIndex()) {
                        drawCircle(-92f+i*30,150f,11f,fill(c.toInt()));drawCircle(-92f+i*30,150f,11f,line(if(i==0) accent else ink,if(i==0) 2.2f else .8f,if(i==0) 1f else .35f))
                    }
                }
                else -> {
                    icons(.08f);val b=pictures[0];val high=100f;val wide=high*b.width/b.height;val x=-wide/2-12;val y=26f
                    picture(0,x,y,high);box(x-3,y-3,wide+6,high+6,20f,line(accent,2f))
                    for((hx,hy) in listOf(x+wide/2 to y-3,x-3 to y+high/2,x+wide/2 to y+high+3,x+wide+3 to y+high/2)) { drawCircle(hx,hy,5f,fill(accent));drawCircle(hx,hy,2f,fill(ReferenceUi.ON_ACCENT)) }
                    finger(min(x+wide+3,96f),y+high+3,22f,16f)
                }
            }
            restore()
        }
    }
}
