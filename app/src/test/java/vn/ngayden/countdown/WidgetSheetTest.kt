package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Contact sheets of every poster background, so a change is judged with many events and not only with two or three. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetSheetTest {
    private val app:Context get()=RuntimeEnvironment.getApplication()
    private val zone=ZoneId.of("Asia/Ho_Chi_Minh")
    private val clock=Clock.fixed(Instant.parse("2026-12-22T13:00:00Z"),zone)
    private val day=LocalDate.of(2026,12,22)
    private fun event(id:Long,title:String,days:Long,palette:Int,time:LocalTime?=null)=
        Event(id,title,day.plusDays(days),palette=palette,time=time,startDate=day.minusDays(20),zoneId=zone.id)
    private val events=listOf(
        event(1,"Họp sếp",1,0,LocalTime.of(9,0)),event(2,"Sinh nhật mẹ",8,2),event(3,"Đóng tiền điện thoại",12,1),
        event(4,"Hạn nộp báo cáo quý 4",19,4),event(5,"Tết Nguyên Đán",46,0),event(6,"Đi Đà Lạt với hội bạn đại học",63,3),
        event(7,"Kỷ niệm ngày cưới",120,2),event(8,"Thi IELTS",203,5),event(9,"Hết bảo hành laptop",365,1),event(10,"Ngày đi làm đầu tiên",-1204,3))
    /** What breaks a neat row: the day itself, a day long past, four digits and a title that has to be cut. */
    private val odd=listOf(event(11,"Giỗ ông nội",0,4),event(12,"Hội nghị khách hàng toàn quốc lần thứ mười hai",27,3),
        event(13,"Nghỉ hưu",10234,1),event(14,"Internationalization",88,5),event(10,"Ngày đi làm đầu tiên",-1204,2))
    private val sizes=listOf(192f to 130f,192f to 210f,192f to 290f,275f to 130f,275f to 210f,275f to 290f,360f to 130f,360f to 210f,360f to 380f)
    /** What launchers with five and four columns give, and the odd ones between. */
    private val five=listOf(68f to 80f,136f to 80f,204f to 80f,136f to 160f,136f to 300f,204f to 160f,204f to 240f,204f to 300f,272f to 300f,340f to 160f)
    /** Find X5 Pro and other phones whose home screen has its own density. */
    private val real=listOf(131f to 56f,131f to 134f,131f to 289f,198f to 56f,198f to 134f,198f to 211f,198f to 289f,265f to 289f)
    private val four=listOf(176f to 96f,264f to 96f,176f to 200f,176f to 410f,264f to 200f,264f to 300f,264f to 410f,352f to 410f)
    private val other=listOf(128f to 56f,128f to 128f,200f to 200f,272f to 160f,272f to 240f,136f to 240f,340f to 80f,340f to 240f,340f to 400f)
    private val themes=listOf(WidgetTheme.NIGHT,WidgetTheme.DAY,WidgetTheme.RAIN)
    @Before fun vietnamese() { EventStore(app).setLanguage("vi");Lang.load(app) }
    @After fun off() { Weather.save(app,Weather.Config()) }

    private fun sheet(name:String,rows:List<List<Pair<Pair<Float,Float>,Bitmap>>>) {
        val z=2f;val gap=14f
        val w=rows.maxOf { r -> r.sumOf { (it.first.first+gap).toDouble() } }.toFloat()+gap
        val h=rows.sumOf { r -> (r.maxOf { it.first.second }+gap).toDouble() }.toFloat()+gap
        val image=Bitmap.createBitmap((w*z).toInt(),(h*z).toInt(),Bitmap.Config.ARGB_8888)
        val c=Canvas(image);c.scale(z,z)
        c.drawPaint(Paint().apply { shader=LinearGradient(0f,0f,w,h,intArrayOf(0xff20242c.toInt(),0xff5d6672.toInt(),0xff8f8a80.toInt()),null,Shader.TileMode.CLAMP) })
        var y=gap
        for(r in rows) {
            var x=gap
            for((size,b) in r) { c.drawBitmap(b,null,RectF(x,y,x+size.first,y+size.second),Paint(Paint.FILTER_BITMAP_FLAG));x+=size.first+gap }
            y+=r.maxOf { it.first.second }+gap
        }
        File(File("build/test-evidence/widget-sheet").apply { mkdirs() },"$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
    }

    private fun picture(shown:List<Event>,size:Pair<Float,Float>,config:WidgetConfig):Pair<Pair<Float,Float>,Bitmap> {
        for(item in WidgetRenderer.posterText(WidgetRenderer.plan(shown,size.first,size.second,config),size.first,size.second,config.theme==WidgetTheme.DAY,clock,rain=config.theme==WidgetTheme.RAIN))
            assertTrue("${config.theme} ${config.style} ${shown.size} $size ${item.text}",item.box.left>=0 && item.box.right<=size.first && item.box.top>=-1 && item.box.bottom<=size.second+1)
        return size to WidgetRenderer.render(shown,size.first,size.second,config,app,maxPixels=2_000_000,clock=clock)
    }
    @Test fun placesOnEveryBackground() {
        Weather.save(app,Weather.Config())
        val live=event(20,"Bay ra Hà Nội",1,1,LocalTime.of(9,0)).copy(liveLastDay=true)
        val quiet=events.drop(1).map { it.copy(showDate=false) }
        for(theme in themes) for(glass in listOf(0,50)) {
            val config=WidgetConfig(theme=theme,liquid=glass)
            sheet("canh-$theme-$glass",listOf(events.drop(1) to real,odd to real,events.drop(1) to five,events.drop(8).take(1) to five,listOf(live)+events to five,events.drop(1) to four,events.drop(1) to other)
                .map { (shown,shapes) -> shapes.map { picture(shown,it,config) } })
        }
        sheet("canh-khac",listOf(quiet to WidgetConfig(theme=WidgetTheme.NIGHT),listOf(events[9]) to WidgetConfig(theme=WidgetTheme.DAY),listOf(events[9].copy(showDate=false)) to WidgetConfig(theme=WidgetTheme.RAIN),
            events.drop(1) to WidgetConfig(theme=WidgetTheme.DAY,progressBar=ProgressStyle.NONE),events.drop(1) to WidgetConfig(theme=WidgetTheme.DAY,progressBar=ProgressStyle.CONSTELLATION),
            events.drop(1) to WidgetConfig(theme=WidgetTheme.NIGHT,liquid=25),events.drop(1) to WidgetConfig(theme=WidgetTheme.NIGHT,liquid=100)).map { (shown,config) -> five.map { picture(shown,it,config) } })
    }
    /** Q-157: a year ahead, a month, a week, tomorrow, the day itself. And single glass widgets, to lay over a wallpaper. */
    @Test fun theDayComesCloser() {
        val shapes=listOf("ridge" to (204f to 80f),"eclipse" to (136f to 160f),"dunes" to (204f to 160f),"peaks" to (204f to 300f),"grove" to (136f to 80f))
        for(theme in themes) {
            sheet("gan-$theme",(shapes.map { it.second }+(136f to 300f)).map { size -> listOf(365L,90,30,14,7,3,1,0).map { picture(listOf(event(1,"Đi Đà Lạt",it,0)),size,WidgetConfig(theme=theme)) } })
            for(step in listOf(25,50,100)) for((name,size) in shapes) File(File("build/test-evidence/widget-sheet").apply { mkdirs() },"kinh-$theme-$step-$name.png").outputStream().use {
                picture(if(name=="peaks") events.drop(1) else listOf(event(1,"Đi Đà Lạt",if(name=="eclipse") 5 else 12,0)),size,WidgetConfig(theme=theme,liquid=step)).second.compress(Bitmap.CompressFormat.PNG,100,it)
            }
        }
    }
    /** Q-159: the filled patterns on the card they were asked for. */
    @Test fun patterns() {
        val colors=listOf(2,2,4,2,4,1,4,3,2,0,4,2)
        sheet("hoatiet",WidgetPatterns.NAMES.indices.chunked(4).map { row -> row.map { i ->
            picture(listOf(event(1,WidgetPatterns.NAMES[i],16,colors[i]).copy(icon="🎮",pattern=WidgetPatterns.FIRST+i)),162f to 162f,WidgetConfig(theme=WidgetTheme.LEGACY)) } }+
            listOf(listOf(19,24,26,30).map { k -> picture(listOf(event(1,"Đi Đà Lạt",24,k%6).copy(icon="🏕️",pattern=k)),272f to 160f,WidgetConfig(theme=WidgetTheme.LEGACY)) }))
    }
    /** Q-158, with the events of the iPhone screenshots at the shapes of iOS first. */
    @Test fun legacy() {
        val phone=listOf(event(1,"Nhận lương tháng 1",2,1).copy(icon="❤️",pattern=18),event(2,"Đóng tiền điện thoại",7,0).copy(icon="🏠"),event(3,"Đóng tiền trả góp laptop",35,2).copy(icon="🎮"))
        val icons=listOf("🎂","✈️","💰","📅","🧧","🎓","🏆","🎄","⛺","❤️");val busy=events.mapIndexed { i,e -> e.copy(icon=icons[i]) }
        val config=WidgetConfig(theme=WidgetTheme.LEGACY)
        fun style(s:WidgetStyle)=config.copy(style=s)
        sheet("legacy-ios",listOf(listOf(picture(phone,342f to 162f,style(WidgetStyle.HERO)),picture(phone,342f to 358f,style(WidgetStyle.LIST))),
            listOf(picture(phone.take(2),342f to 162f,style(WidgetStyle.PAIR)),picture(phone.take(1),162f to 162f,config),picture(listOf(phone[0].copy(date=day)),162f to 162f,config)),
            listOf(picture(phone.take(1),342f to 162f,config))))
        val live=event(20,"Bay ra Hà Nội",1,1,LocalTime.of(9,0)).copy(liveLastDay=true,icon="✈️")
        sheet("legacy",listOf(busy.drop(1) to five,odd to five,busy.drop(9).take(1) to five,listOf(live)+busy to five,busy.drop(2).take(2) to five,busy.drop(3).take(1) to five,busy.drop(1) to four,busy.drop(1) to other)
            .map { (shown,shapes) -> shapes.map { picture(shown,it,config) } }+listOf(WidgetStyle.GRID,WidgetStyle.HERO,WidgetStyle.PAIR).map { s -> five.map { picture(busy,it,style(s)) } })
    }
    @Test fun listsPickedByHand() {
        for(theme in themes) sheet("list-$theme",listOf(2,3,10).map(events::take).map { shown -> sizes.map { picture(shown,it,WidgetConfig(style=WidgetStyle.LIST,theme=theme)) } })
    }

    @Test fun arrangementsPickedByHand() {
        for(theme in themes) for(glass in listOf(0,50)) sheet("other-$theme-$glass",listOf(
            listOf(192f to 210f,275f to 210f,360f to 210f,275f to 290f).map { picture(events,it,WidgetConfig(style=WidgetStyle.GRID,theme=theme,liquid=glass)) },
            listOf(275f to 130f,275f to 210f,360f to 210f).map { picture(events,it,WidgetConfig(style=WidgetStyle.HERO,theme=theme,liquid=glass)) }+
                listOf(136f to 192f,192f to 170f,275f to 192f).map { picture(events.take(2),it,WidgetConfig(style=WidgetStyle.PAIR,theme=theme,liquid=glass)) }))
    }
}
