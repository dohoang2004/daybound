package vn.ngayden.countdown

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.*

/** Q-231: the branch of Tết on the landscape widgets. Tết of the year Đinh Mùi is 6/2/2027, the 23rd before it 30/1. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TetTest {
    private val tet=LocalDate.of(2027,2,6)
    private fun clock(day:LocalDate)=Clock.fixed(day.atTime(9,0).atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant(),ZoneId.of("Asia/Ho_Chi_Minh"))

    @Test fun theSeasonRunsFromTheKitchenGodsToTheSeventhDay() {
        assertEquals(tet,Lunar.toSolar(1,1,2027))
        val first=(0..12L).map { tet.minusDays(it) }.last { Lunar.fromSolar(it).let { l -> l.month==12 && l.day>=23 } }
        assertNull(TetBranch.bloom(first.minusDays(1)));assertNotNull(TetBranch.bloom(first))
        assertEquals(1f,TetBranch.bloom(tet)!!,0f);assertEquals(1f,TetBranch.bloom(tet.plusDays(6))!!,0f);assertNull(TetBranch.bloom(tet.plusDays(7)))
        for(year in 2026..2040) { val day=Lunar.toSolar(1,1,year)!!;assertNotNull(TetBranch.bloom(day.minusDays(1)));assertNull(TetBranch.bloom(day.plusDays(40))) }
    }
    @Test fun theWidgetThatCountsToTetShowsItsBudsAMonthAhead() {
        assertNull(TetBranch.bloom(tet.minusDays(31),listOf(tet)));assertEquals(0f,TetBranch.bloom(tet.minusDays(30),listOf(tet))!!,0f)
        assertNull(TetBranch.bloom(tet.minusDays(12),listOf(tet.plusDays(1))))
        val open=(0..30L).map { TetBranch.bloom(tet.minusDays(it),listOf(tet))!! };assertEquals(open.sortedDescending(),open)
    }
    @Test fun theBranchNeverCoversAWord() {
        val dice=java.util.Random(3)
        repeat(60) { round ->
            val w=70f+dice.nextInt(320);val h=60f+dice.nextInt(320)
            val words=List(1+dice.nextInt(5)) { val x=dice.nextFloat()*w*.8f;val y=dice.nextFloat()*h*.85f;RectF(x,y,x+20+dice.nextFloat()*w*.4f,y+12+dice.nextFloat()*40) }
            val image=Bitmap.createBitmap((w*2).toInt(),(h*2).toInt(),Bitmap.Config.ARGB_8888)
            TetBranch.draw(Canvas(image).apply { scale(2f,2f) },RectF(0f,0f,w,h),words,emptyList(),dice.nextFloat(),round%2==0,2f)
            words.forEach { r -> for(x in (r.left*2).toInt()+1 until minOf(image.width,(r.right*2).toInt()-1) step 3) for(y in (r.top*2).toInt()+1 until minOf(image.height,(r.bottom*2).toInt()-1) step 3) assertEquals("$round $x $y",0,Color.alpha(image.getPixel(x,y))) }
        }
    }
    /** To look at: build/preview/tet-viec.png */
    @Test fun tasksHaveItWhereTheirListLeavesRoom() {
        val context=RuntimeEnvironment.getApplication();val day=tet.minusDays(4);val names=listOf("Gói bánh chưng","Dọn nhà","Mua hoa","Đón ông bà")
        val out=Bitmap.createBitmap(1400,1250,Bitmap.Config.ARGB_8888);val c=Canvas(out);c.drawColor(0xff303136.toInt());var x=10f;var y=10f
        for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.DAY)) { for((w,h,n) in listOf(Triple(160f,160f,1),Triple(160f,160f,0),Triple(340f,160f,2),Triple(160f,340f,3))) {
            val image=Bitmap.createBitmap((w*3).toInt(),(h*3).toInt(),Bitmap.Config.ARGB_8888)
            val tasks=StudyPlan.all(listOf(Event(1,"Tết",tet,checklist=names.take(n).mapIndexed { i,name -> StudyPlan.dated(name,day.plusDays(i.toLong())) }))) { _,_ -> false }
            if(n==0) WidgetScenes.drawEmpty(image,w,h,theme,0,clock(day),context) else WidgetScenes.draw(image,WidgetScenes.plan(tasks,w,h),w,h,theme,0,clock(day),context,true)
            c.drawBitmap(image,null,RectF(x,y,x+w*1.6f,y+h*1.6f),null);x+=w*1.6f+10
        };x=10f;y+=600f }
        File("build/preview").mkdirs();File("build/preview/tet-viec.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    /** To look at: build/preview/tet-*.png */
    @Test fun sheet() {
        val context=RuntimeEnvironment.getApplication()
        val own=Event(1,"Tết Nguyên Đán",tet,icon="🧧",lunar=true,repeat=RepeatUnit.YEARS);val more=listOf(own,Event(2,"Sinh nhật mẹ",tet.plusDays(9),icon="🎂"),Event(3,"Đi Đà Lạt",tet.plusDays(40),icon="✈️"),Event(4,"Kỳ thi cuối kỳ",tet.plusDays(60),icon="📝"))
        val sizes=listOf(Triple(76f,76f,1),Triple(160f,76f,1),Triple(340f,76f,3),Triple(160f,160f,1),Triple(160f,160f,3),Triple(250f,160f,1),Triple(340f,160f,1),Triple(340f,160f,4),Triple(160f,340f,1),Triple(160f,340f,4),Triple(250f,250f,1),Triple(340f,340f,4))
        fun page(name:String,theme:WidgetTheme,day:LocalDate,glass:Int=0) {
            val out=Bitmap.createBitmap(1500,1330,Bitmap.Config.ARGB_8888);val c=Canvas(out);c.drawColor(if(glass>0) 0xff5d7f9c.toInt() else 0xff303136.toInt());var x=10f;var y=10f;var row=0f
            sizes.forEach { (w,h,n) ->
                if(x+w*1.3f>1490) { x=10f;y+=row+10;row=0f }
                c.drawBitmap(WidgetRenderer.render(more.take(n),w,h,WidgetConfig(theme=theme,liquid=glass),context,clock=clock(day)),null,RectF(x,y,x+w*1.3f,y+h*1.3f),android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));x+=w*1.3f+10;row=maxOf(row,h*1.3f)
            }
            File("build/preview").mkdirs();File("build/preview/tet-$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        page("dem",WidgetTheme.NIGHT,tet.minusDays(12));page("ngay",WidgetTheme.DAY,tet.minusDays(5));page("mua",WidgetTheme.RAIN,tet.plusDays(2));page("nu",WidgetTheme.NIGHT,tet.minusDays(28));page("kinh",WidgetTheme.NIGHT,tet.minusDays(3),50);page("kinhngay",WidgetTheme.DAY,tet.minusDays(3),75)
    }
}
