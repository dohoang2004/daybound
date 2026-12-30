package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.*

/** Q-234: the album of the days that came. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LookBackTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val zone=ZoneId.systemDefault()
    private val clock=Clock.fixed(LocalDateTime.of(2026,12,25,10,0).atZone(zone).toInstant(),zone)
    private fun day(text:String)=LocalDate.parse(text)
    private fun event(id:Long,title:String,date:String,from:String)=Event(id,title,day(date),startDate=day(from))
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle()=shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
    @Before fun clean() { java.io.File("build/soi").mkdirs();context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit();EventStore(context).setLanguage("vi");Lang.load(context) }
    @After fun close() { ReferenceUi.closeSheets() }
    private fun found(vararg events:Event)=LookBack.days(events.toList(),clock).map { Triple(it.event.title,it.date.toString(),it.waited) }

    @Test fun holdsTheDaysThatWereWaitedFor() {
        assertEquals(listOf(Triple("Đám cưới Lan","2026-12-12",100L),Triple("Đà Lạt","2026-09-02",45L)),found(event(2,"Đà Lạt","2026-09-02","2026-07-19").copy(lasts=3),event(1,"Đám cưới Lan","2026-12-12","2026-09-03").copy(archived=true),event(3,"Còn lâu","2027-01-05","2026-12-01")))
        assertTrue("Set in the past on purpose, or for the same day",found(event(1,"Yêu nhau","2020-02-14","2026-01-01"),event(2,"Họp","2026-12-20","2026-12-20")).isEmpty())
        assertEquals("Every year since it is here",listOf(Triple("Sinh nhật mẹ","2026-07-14",365L),Triple("Sinh nhật mẹ","2025-07-14",74L)),found(event(1,"Sinh nhật mẹ","1966-07-14","2025-05-01").copy(repeat=RepeatUnit.YEARS)))
        assertTrue("Every week would fill the album",found(event(1,"Họp nhóm","2026-09-01","2026-08-01").copy(repeat=RepeatUnit.WEEKS)).isEmpty())
        assertEquals("From one date to the next",listOf(31L,19L),LookBack.days(listOf(event(1,"Khám thai","2026-10-20","2026-10-01").copy(extraDates=listOf(day("2026-11-20"),day("2027-01-20")))),clock).map { it.waited })
        val today=event(1,"Thi","2026-12-25","2026-12-01");assertEquals(1,found(today).size);assertEquals(1,found(today.copy(time=LocalTime.of(8,0))).size);assertEquals("Not before its hour",0,found(today.copy(time=LocalTime.of(20,0))).size)
        assertTrue(found(event(Event.INBOX,"Việc riêng","2026-12-01","2026-11-01")).isEmpty())
    }
    @Test fun thePictureSaysWhatDayItWas() {
        fun of(title:String,icon:String="")=StampArt.sceneOf(Event(0,title,day("2026-12-01"),icon=icon))
        for((title,scene) in listOf("Đám cưới Lan" to StampArt.Scene.WEDDING,"Sinh nhật mẹ" to StampArt.Scene.BIRTHDAY,"Thi IELTS" to StampArt.Scene.EXAM,"Thi đấu bóng" to StampArt.Scene.SUMMIT,"Nha Trang" to StampArt.Scene.SEA,"Chuyến đi Đà Lạt" to StampArt.Scene.HILLS,
            "Về quê" to StampArt.Scene.TRIP,"Tết Nguyên Đán" to StampArt.Scene.TET,"Tết Dương lịch" to StampArt.Scene.FESTIVAL,"Bế giảng" to StampArt.Scene.GRADUATION,"Kỷ niệm hai năm" to StampArt.Scene.LOVE,"Giáng sinh" to StampArt.Scene.CHRISTMAS,
            "Tết Trung thu" to StampArt.Scene.LANTERN,"Giỗ ông" to StampArt.Scene.LOTUS,"Nhận nhà" to StampArt.Scene.HOME,"Anna's birthday" to StampArt.Scene.BIRTHDAY)) assertEquals(title,scene,of(title))
        assertEquals("The icon helps where the name does not",StampArt.Scene.WEDDING,of("Ngày vui","💍"))
        assertEquals("Only whole words count: a design is no exam",StampArt.Scene.DAY,of("Thiết kế logo"))
        val trips=LookBack.days((0..7).map { event(it+1L,"Đà Lạt","2026-0${it+1}-10","2025-12-01") },clock);assertEquals("Both hands, evenly",setOf(4),trips.groupingBy { it.picture }.eachCount().values.toSet())
        assertEquals("A new stamp leaves the others as they were",trips.map { it.date to it.picture },LookBack.days((0..8).map { event(it+1L,"Đà Lạt","2026-0${it+1}-10","2025-12-01") },clock).drop(1).map { it.date to it.picture })
        // Every picture on its paper, for the eye.
        val all=StampArt.Scene.entries.flatMap { scene -> scene.pictures.map { scene to it } }.distinctBy { it.second };val sheet=Bitmap.createBitmap(7*310+20,((all.size+6)/7)*430+20,Bitmap.Config.ARGB_8888);val c=Canvas(sheet);c.drawColor(0xff050507.toInt())
        all.forEachIndexed { i,(scene,id) ->
            val print=StampArt.load(context.resources,id);assertTrue("$scene is portrait",print.picture.height>print.picture.width && print.picture.width in 300..800)
            c.save();c.translate(20f+i%7*310f,20f+i/7*430f);StampArt.draw(c,290f,Event(0,scene.name,day("2026-12-01")),day("2026-12-12"),(i*37L)%400+3,print);c.restore()
        }
        java.io.File("build/soi/tem-app.png").apply { parentFile!!.mkdirs() }.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    @Test fun aStampOpensToBeShared() {
        val store=EventStore(context);store.events().forEach { store.delete(it.id) };val today=LocalDate.now()
        val names=listOf("Đám cưới Lan" to 100L,"Đà Lạt" to 45L,"Thi IELTS lần thứ hai ở Hội đồng Anh" to 60L,"Bế giảng" to 30L,"Hai năm" to 730L,"Sinh nhật mẹ" to 365L)
        names.forEachIndexed { i,(name,waited) -> val on=today.minusDays(13L+i*3);store.save(Event(0,name,on,palette=i*2,startDate=on.minusDays(waited))) }
        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT)) {
            store.setAppTheme(theme)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { a ->
                settle();MainActivity::class.java.getDeclaredMethod("showLookBack").apply { isAccessible=true }.invoke(a.get());repeat(6) { Thread.sleep(80);settle() }
                val root=ShadowDialog.getLatestDialog().window!!.decorView;val cells=views(root).filter { it.tag=="lookback_day" }
                assertNotNull("c2-7: LookBack uses the shared scene backdrop",root.findViewWithTag<View>("tab_scene"))
                assertNotNull("c2-7: LookBack offers header share action",root.findViewWithTag<View>("lookback_share"))
                assertEquals(6,cells.size);assertEquals(6,views(root).filter { "${it.tag}".startsWith("lookback_count_") }.sumOf { (it as TextView).text.toString().toInt() })
                assertTrue(cells.first().contentDescription.toString().endsWith("đã chờ 100 ngày"))
                val picture=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888);root.draw(Canvas(picture))
                // Verify c2-7 header title & subtitle maintain >= 4.5:1 contrast over the scene backdrop.
                val titleView=root.findViewWithTag<TextView>(ReferenceUi.TAG_PAGE_TITLE)
                val countView=views(root).filterIsInstance<TextView>().first { "${it.tag}".startsWith("lookback_count_") }
                for(tv in listOf(titleView,countView)) {
                    val loc=IntArray(2).also { tv.getLocationInWindow(it) }
                    val bg=picture.getPixel((loc[0]-4).coerceIn(2,picture.width-2),(loc[1]+tv.height/2).coerceIn(2,picture.height-2))
                    val l1=android.graphics.Color.luminance(tv.currentTextColor);val l2=android.graphics.Color.luminance(bg)
                    val ratio=(maxOf(l1,l2)+0.05f)/(minOf(l1,l2)+0.05f)
                    assertTrue("$theme '${tv.text}' contrast $ratio < 4.5:1",ratio>=4.5f)
                }
                java.io.File("build/soi/lookback-${theme.name}.png").apply { parentFile!!.mkdirs() }.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG,100,it) }
                val s5=java.io.File("../artifacts/0.3.0-thu/s5").apply { mkdirs() }
                java.io.File(s5,if(theme==AppTheme.LIGHT) "nhin-lai-ngay.png" else "nhin-lai-dem.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG,100,it) }
                cells.first().performClick();settle();assertNotSame(root,ShadowDialog.getLatestDialog().window!!.decorView);ShadowDialog.getLatestDialog().dismiss()
            }
            ReferenceUi.closeSheets()
        }
        val poster=EventShare.renderStampPoster(context,store.events().first().copy(lasts=0),540,960,waited=100L,picture=StampArt.Scene.WEDDING.pictures[0]);assertEquals(960,poster.height)
        java.io.File("build/soi/lookback-poster.png").outputStream().use { poster.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    @Test fun oneStampLeavesRoomForTheNoteBelowIt() {
        val store=EventStore(context);store.events().forEach { store.delete(it.id) };val on=LocalDate.now().minusDays(3);store.save(Event(0,"Đà Lạt",on,startDate=on.minusDays(20)))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { a ->
            settle();MainActivity::class.java.getDeclaredMethod("showLookBack").apply { isAccessible=true }.invoke(a.get());settle()
            val note=views(ShadowDialog.getLatestDialog().window!!.decorView).filterIsInstance<TextView>().single { it.text.startsWith("Số trên tem") };assertTrue("An empty place beside the last stamp must not push it out",note.height>note.paddingTop)
        }
    }
    @Test fun anEmptyAlbumSaysWhatWillFillIt() {
        val store=EventStore(context);store.events().forEach { store.delete(it.id) };store.save(Event(0,"Còn lâu",LocalDate.now().plusDays(30)))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { a ->
            settle();MainActivity::class.java.getDeclaredMethod("showLookBack").apply { isAccessible=true }.invoke(a.get());settle()
            val root=ShadowDialog.getLatestDialog().window!!.decorView;assertNotNull(root.findViewWithTag<View>("lookback_empty"));assertNull(root.findViewWithTag<View>("lookback_day"))
            val picture=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888);root.draw(Canvas(picture));java.io.File("build/soi/lookback-rong.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
    }
}
