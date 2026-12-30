package vn.ngayden.countdown

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.TextPaint
import java.time.LocalDate
import java.util.Locale

/**
 * Q-240: the stamps of the album. The pictures were drawn with Gemini in two hands and are kept in res/drawable-nodpi: _a is bold and
 * graphic, one idea each; _b is a quiet scene seen from far away. The paper, its teeth, the name, the number and the postmark are drawn
 * here. How they were made: docs/design/TEM.md.
 */
internal object StampArt {
    /** Pictures in turn: graphic, quiet, graphic… One hand alone will do where the day is rare. */
    enum class Scene(vararg val pictures:Int) {
        WEDDING(R.drawable.stamp_cuoi_a,R.drawable.stamp_cuoi_b),BIRTHDAY(R.drawable.stamp_sinhnhat_a,R.drawable.stamp_sinhnhat_b),TET(R.drawable.stamp_tet_a,R.drawable.stamp_tet_b),
        GRADUATION(R.drawable.stamp_totnghiep_a,R.drawable.stamp_totnghiep_b),EXAM(R.drawable.stamp_thi_a,R.drawable.stamp_thi_b),HILLS(R.drawable.stamp_nui_a,R.drawable.stamp_nui_b),
        TRIP(R.drawable.stamp_nui_a,R.drawable.stamp_tau_b),SEA(R.drawable.stamp_bien_a,R.drawable.stamp_bien_b),LOVE(R.drawable.stamp_yeu_a,R.drawable.stamp_yeu_b),HOME(R.drawable.stamp_nha_a,R.drawable.stamp_nha_b),
        CHRISTMAS(R.drawable.stamp_noel_b),LANTERN(R.drawable.stamp_trungthu_a),SUMMIT(R.drawable.stamp_dinh_a),BABY(R.drawable.stamp_embe_a),LOTUS(R.drawable.stamp_sen_b),FESTIVAL(R.drawable.stamp_hoi_a),
        /** Nothing in the name says more. */ DAY(R.drawable.stamp_troi_a,R.drawable.stamp_troi_b,R.drawable.stamp_gio_a)
    }
    /** The picture of [event] in the hand whose [turn] it is, 0 or 1. The same name always gets the same one. */
    fun pictureOf(event:Event,turn:Int=0):Int {
        val all=sceneOf(event).pictures.toList();val own=all.filterIndexed { i,_ -> i%2==turn }.ifEmpty { all }
        return own[Math.floorMod(event.title.hashCode(),own.size)]
    }
    // The first list that knows a word of the name wins.
    private val WORDS=listOf(
        Scene.FESTIVAL to "tết dương lịch,quốc khánh,lễ hội,concert,ca nhạc,pháo hoa,tất niên,tiệc,festival,party,new year's eve",
        Scene.WEDDING to "cưới,đính hôn,ăn hỏi,lễ hỏi,dạm ngõ,wedding,engagement",
        Scene.BABY to "đầy tháng,em bé,dự sinh,chào đời,baby,due date",
        Scene.BIRTHDAY to "sinh nhật,thôi nôi,mừng thọ,birthday",
        Scene.LANTERN to "trung thu,mid-autumn,mid autumn",
        Scene.CHRISTMAS to "giáng sinh,noel,christmas,xmas",
        Scene.LOTUS to "giỗ,tưởng niệm,ngày mất,vu lan,phật đản,memorial",
        Scene.TET to "tết,giao thừa,mùng,phụ nữ,nhà giáo,new year,women's day,mother's day",
        Scene.GRADUATION to "bế giảng,tốt nghiệp,khai giảng,nhập học,tựu trường,graduation",
        Scene.SUMMIT to "thi đấu,deadline,hạn nộp,nộp,ra mắt,marathon,báo cáo,hoàn thành,về đích,dự án,launch,project,race",
        Scene.EXAM to "thi,kiểm tra,bảo vệ,ielts,toeic,toefl,hsk,sat,phỏng vấn,exam,test,interview",
        Scene.SEA to "biển,đảo,nha trang,phú quốc,vũng tàu,đà nẵng,quy nhơn,hạ long,phan thiết,mũi né,beach,sea,island",
        Scene.HILLS to "đà lạt,da lat,sa pa,sapa,hà giang,núi,leo núi,cắm trại,mountain,hiking,camping",
        Scene.HOME to "nhận nhà,chuyển nhà,tân gia,nhà mới,house,moving",
        Scene.TRIP to "du lịch,chuyến đi,đi chơi,phượt,về quê,chuyến bay,trip,travel,holiday,vacation,flight",
        Scene.LOVE to "yêu,yêu nhau,kỷ niệm,kỉ niệm,valentine,hẹn hò,một năm,hai năm,ba năm,anniversary,date night")
    private val ICONS=mapOf("💍" to Scene.WEDDING,"🎂" to Scene.BIRTHDAY,"🎁" to Scene.BIRTHDAY,"👶" to Scene.BABY,"🎓" to Scene.GRADUATION,"🎄" to Scene.CHRISTMAS,"🌊" to Scene.SEA,"🌴" to Scene.SEA,"🏖️" to Scene.SEA,"⛰️" to Scene.HILLS,
        "✈️" to Scene.TRIP,"🧳" to Scene.TRIP,"🚗" to Scene.TRIP,"🌸" to Scene.TET,"🧧" to Scene.TET,"🏠" to Scene.HOME,"📚" to Scene.EXAM,"📝" to Scene.EXAM,"❤️" to Scene.LOVE,"🎉" to Scene.FESTIVAL,"💼" to Scene.SUMMIT)
    fun autoSceneOf(event:Event):Scene {
        val said=" "+event.title.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}'’-]+")).filter { it.isNotEmpty() }.joinToString(" ").replace('’','\'')+" "
        WORDS.forEach { (scene,words) -> if(words.split(',').any { " $it " in said }) return scene }
        return ICONS[event.icon] ?: Scene.DAY
    }
    fun sceneOf(event:Event):Scene {
        val chosen=event.chosenScene
        if(chosen.isNotEmpty()) Scene.entries.find { it.name==chosen }?.let { return it }
        return autoSceneOf(event)
    }
    /** [light]: the corner of the postmark is pale, so it is printed in dark ink. */
    class Print(val picture:Bitmap,val light:Boolean)
    fun load(resources:Resources,id:Int):Print {
        val picture=requireNotNull(BitmapFactory.decodeResource(resources,id,BitmapFactory.Options().apply { inScaled=false;if(DeviceTier.low) inSampleSize=2 }))
        val dot=Bitmap.createScaledBitmap(Bitmap.createBitmap(picture,0,picture.height/14,picture.width*2/5,picture.height/4),1,1,true)
        return Print(picture,android.graphics.Color.luminance(dot.getPixel(0,0))>.36f)
    }
    // A moving picture asks for the same one in every frame.
    @Volatile private var held=java.lang.ref.SoftReference<Pair<Int,Print>>(null)
    fun kept(resources:Resources,id:Int):Print = held.get()?.takeIf { it.first==id }?.second ?: load(resources,id).also { held=java.lang.ref.SoftReference(id to it) }
    fun inkOn(print:Print)=if(print.light) INK else PAPER

    private const val PAPER=0xfff5eedf.toInt()
    private const val INK=0xff1a1b2e.toInt()
    private const val RED=0xffb8432c.toInt()
    /** Height for a width of 1. */
    const val TALL=266f/195f
    private val BOLD=Typeface.create("sans-serif",Typeface.BOLD)

    /** Where things lie on a stamp [w] wide. Worked out once, however often it is drawn. */
    class Plan(val w:Float,val event:Event,val date:LocalDate,waited:Long) {
        val u=w/195f;val h=w*TALL;val side=10f*u
        val digits=waited.toString()
        val number=TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface=BOLD;textSize=24f*u;letterSpacing=-.04f;color=RED;textAlign=Paint.Align.RIGHT }
        val name=EventShare.fitTitleLayout(event.title,14.5f*u,11.5f*u,w-2*side-number.measureText(digits)-10f*u,2,TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface=BOLD;letterSpacing=-.012f;color=INK },Layout.Alignment.ALIGN_NORMAL)
        /** The picture gives up the room a second line takes. */
        val foot=if(name.lineCount>1) 38f*u else 31f*u
        val art=RectF(side,side,w-side,h-side-foot)
        val window=Path().apply { addRoundRect(art,3f*u,3f*u,Path.Direction.CW) }
    }
    /** Everything but the picture and the postmark. [shadow]: lying on light paper, where cream has no edge. */
    fun paper(c:Canvas,at:Plan,shadow:Boolean=false) = with(at) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=PAPER;if(shadow) setShadowLayer(6f*u,0f,2.5f*u,0x3d000000) }
        c.drawPath(edge(w,h,22,30,2.7f*u),p);p.clearShadowLayer()
        p.color=0xffe7dcc6.toInt();c.drawPath(window,p)
        c.save();c.translate(side+u,art.bottom+(foot+side-3f*u-name.height)/2);name.draw(c);c.restore()
        c.drawText(digits,w-side-u,h-side-5f*u,number)
    }
    /** Cut evenly at both sides, never stretched. */
    fun picture(c:Canvas,at:Plan,picture:Bitmap) = with(at) {
        val scale=maxOf(art.width()/picture.width,art.height()/picture.height);val dx=(picture.width*scale-art.width())/2;val dy=(picture.height*scale-art.height())/2
        c.save();c.clipPath(window);c.drawBitmap(picture,null,RectF(art.left-dx,art.top-dy,art.right+dx,art.bottom+dy),Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG));c.restore()
    }
    fun mark(c:Canvas,at:Plan,print:Print) = with(at) { postmark(c,side+28f*u,side+28f*u,22f*u,"%02d.%02d".format(Locale.ROOT,date.dayOfMonth,date.monthValue),inkOn(print)) }
    fun draw(c:Canvas,w:Float,event:Event,date:LocalDate,waited:Long,print:Print,mark:Boolean=true,shadow:Boolean=false) {
        val at=Plan(w,event,date,waited);paper(c,at,shadow);picture(c,at,print.picture);if(mark) mark(c,at,print)
    }
    /** Paper with half a hole wherever the needle went through. */
    fun edge(w:Float,h:Float,nx:Int,ny:Int,r:Float)=Path().apply {
        val sx=w/nx;val sy=h/ny;moveTo(0f,0f)
        fun bite(x:Float,y:Float,from:Float)=arcTo(x-r,y-r,x+r,y+r,from,-180f,false)
        for(i in 0 until nx) bite((i+.5f)*sx,0f,180f);lineTo(w,0f)
        for(i in 0 until ny) bite(w,(i+.5f)*sy,270f);lineTo(w,h)
        for(i in nx-1 downTo 0) bite((i+.5f)*sx,h,0f);lineTo(0f,h)
        for(i in ny-1 downTo 0) bite(0f,(i+.5f)*sy,90f);close()
    }
    private fun postmark(c:Canvas,x:Float,y:Float,r:Float,date:String,ink:Int) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=ink;alpha=210;style=Paint.Style.STROKE;strokeWidth=r*.052f }
        c.save();c.rotate(-13f,x,y);c.drawCircle(x,y,r,p);p.strokeWidth=r*.036f;c.drawCircle(x,y,r*.67f,p)
        val wave=Path();for(i in 0..3) { wave.moveTo(x+r*1.13f,y-r*.48f+i*r*.32f);for(j in 0..4) wave.rQuadTo(r*.14f,if(j%2==0) -r*.13f else r*.13f,r*.28f,0f) }
        p.strokeWidth=r*.05f;c.drawPath(wave,p)
        p.style=Paint.Style.FILL;p.typeface=BOLD;p.textAlign=Paint.Align.CENTER;p.textSize=r*.42f;c.drawText(date,x,y+r*.15f,p)
        p.textSize=r*.2f;p.letterSpacing=.14f;c.drawTextOnPath("DAYBOUND",Path().apply { addArc(x-r*.76f,y-r*.76f,x+r*.76f,y+r*.76f,190f,160f) },0f,0f,p);c.restore()
    }
}
