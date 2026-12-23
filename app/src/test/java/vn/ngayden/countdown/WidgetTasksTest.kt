package vn.ngayden.countdown

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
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

/** Q-182: the checklist as a widget of its own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetTasksTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private val today=LocalDate.now()
    /** What the launchers of the test phones give, and the smallest slot. */
    private val sizes=listOf(90f to 55.7f,141f to 55.7f,105.75f to 110.8f,198f to 134f,131.6f to 308f,201.75f to 221.25f,203.6f to 308f,275.6f to 308f,350f to 160f)
    @Before fun clear() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        Lang.load(context);Screen.leftByUser=false
    }
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idle() }
    private val trip get()=Event(1,"Về quê ăn Tết",today.plusDays(12),palette=2,checklist=listOf(StudyPlan.dated("Đặt vé tàu",today),StudyPlan.dated("Mua quà cho ông bà nội ngoại",today.plusDays(3)),
        StudyPlan.dated("Gói đồ",today.plusDays(11)),CheckItem("Khoá nước, tắt điện"),CheckItem("Xin nghỉ phép",true)))
    private val report get()=Event(2,"Nộp báo cáo quý",today.plusDays(5),palette=4,checklist=listOf(StudyPlan.dated("Gom số liệu",today.minusDays(2)),CheckItem("Gửi bản nháp")))

    @Test fun drawsEverySizeOnEveryGround() {
        val folder=File("build/test-evidence/tasks-widget").apply { mkdirs() }
        val sets=listOf("full" to listOf(trip,report),"one" to listOf(trip.copy(checklist=trip.checklist.take(2))),"done" to listOf(trip.copy(checklist=trip.checklist.takeLast(1))),"none" to emptyList<Event>())
        for((theme,glass) in listOf(WidgetTheme.NIGHT to 0,WidgetTheme.DAY to 0,WidgetTheme.RAIN to 0,WidgetTheme.LEGACY to 0,WidgetTheme.NIGHT to 50)) for((name,events) in sets) {
            val out=Bitmap.createBitmap(1760,1640,Bitmap.Config.ARGB_8888);val c=Canvas(out).apply { drawColor(Color.rgb(96,110,130)) }
            var x=20f;var y=20f;var row=0f
            for((w,h) in sizes) {
                val image=TaskWidget.render(events,w,h,WidgetConfig(theme=theme,liquid=glass),context)
                if(x+w*2>1740f) { x=20f;y+=row+20f;row=0f }
                c.drawBitmap(image,null,RectF(x,y,x+w*2,y+h*2),null);x+=w*2+20f;row=maxOf(row,h*2);image.recycle()
            }
            File(folder,"${theme.name.lowercase()}$glass-$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        for((theme,x) in listOf(WidgetTheme.NIGHT to 0f,WidgetTheme.DAY to 0f,WidgetTheme.RAIN to 0f)) {
            val out=Bitmap.createBitmap(1760,1640,Bitmap.Config.ARGB_8888);val c=Canvas(out).apply { drawColor(Color.rgb(96,110,130)) };var left=20f+x
            for((w,h) in sizes.take(5)) { c.drawBitmap(WidgetRenderer.render(emptyList(),w,h,WidgetConfig(theme=theme),context),null,RectF(left,20f,left+w*2,20f+h*2),null);left+=w*2+20f }
            File(folder,"${theme.name.lowercase()}-empty.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        val sample=listOf(Event(1,"Chuyến đi",today.plusDays(9),palette=0,checklist=listOf(StudyPlan.dated("Đặt vé",today.plusDays(1)),StudyPlan.dated("Gói đồ",today.plusDays(8)))),
            Event(2,"Sinh nhật",today.plusDays(4),palette=2,checklist=listOf(StudyPlan.dated("Mua quà",today.plusDays(3)))))
        TaskWidget.render(sample,200f,200f,WidgetConfig(theme=WidgetTheme.NIGHT),context).let { image ->
            val half=Bitmap.createScaledBitmap(image,400,400,true)
            File(folder,"widget_preview_tasks.png").outputStream().use { half.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
    }

    @Test fun rowsKeepRoomForAFingerAndTextsNeverTouch() {
        val names=listOf("Vé","Đặt phòng khách sạn","Mua quà cho ông bà nội ngoại hai bên","Gọi","Nghiêngnghiêngnghiêngnghiêng","Trả sách","Rửa xe")
        val tomorrow=Event(1,"Đi chơi",today.plusDays(9),checklist=listOf(StudyPlan.dated("Đặt vé",today.plusDays(1))))
        assertEquals("Tasks never count hours",listOf("1","ngày"),WidgetScenes.texts(WidgetScenes.plan(StudyPlan.all(listOf(tomorrow)),200f,200f),200f,200f,WidgetTheme.NIGHT,Clock.systemDefaultZone()).map { it.text }.filter { it=="1" || it=="ngày" || it=="giờ" }.sorted())
        for((w,h) in sizes+listOf(170f to 150f,320f to 420f)) for(theme in listOf(WidgetTheme.NIGHT,WidgetTheme.LEGACY)) for(count in 1..names.size) {
            val event=Event(1,"Một sự kiện có tên khá dài",today.plusDays(40),checklist=names.take(count).mapIndexed { i,name -> StudyPlan.dated(name,today.plusDays(i*9L-3)) })
            val plan=WidgetScenes.plan(StudyPlan.all(listOf(event)),w,h);val where="$w×$h $theme $count"
            assertTrue(where,plan.rows.isNotEmpty())
            for((_,row) in plan.rows) {
                assertTrue("$where: $row",row.top>=0f && row.bottom<=h+.5f && row.height()>=39.9f)
                assertTrue(where,plan.tick(row).let { it.width()>=(if(w<110f) 33f else 39.9f) && it.left>=-.5f })
            }
            val texts=WidgetScenes.texts(plan,w,h,theme,Clock.systemDefaultZone())
            for(t in texts) {
                assertTrue("$where: ${t.text} ${t.box}",t.box.left>=0f && t.box.right<=w-6f && t.box.top>=-2f && t.box.bottom<=h+2f)
                assertTrue("$where: ${t.text} ${t.ink.textSize}",t.ink.textSize>=11f)
            }
            for(i in texts.indices) for(j in 0 until i) {
                val a=RectF(texts[i].box).apply { inset(.5f,height()*.2f) };val b=RectF(texts[j].box).apply { inset(.5f,height()*.2f) }
                assertFalse("$where: ${texts[i].text} / ${texts[j].text}",RectF.intersects(a,b))
            }
        }
    }

    @Test fun aTickOnTheHomeScreenFinishesTheTaskAndASecondOneTakesItBack() {
        val store=EventStore(context);val event=store.save(trip);store.save(report)
        val manager=AppWidgetManager.getInstance(context);val shadow=shadowOf(manager)
        val id=shadow.createWidget(WidgetTasks::class.java,R.layout.widget_overlay)
        manager.updateAppWidgetOptions(id,Bundle().apply { putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,arrayListOf(SizeF(275f,308f))) })
        WidgetEngine.update(context,id,WidgetPreset.TASKS,"test")
        fun ticks()=views(shadow.getViewFor(id)).filterIsInstance<CheckBox>()
        fun tap(box:CheckBox) {
            box.performClick();shadowOf(Looper.getMainLooper()).idle()
            // Robolectric may or may not have run the receiver; a second run finds nothing left to do.
            TaskWidget.tick(context,shadowOf(RuntimeEnvironment.getApplication()).broadcastIntents.last { it.action==TaskWidget.ACTION_TICK });settle()
        }
        fun done()=store.events().first { it.id==event.id }.checklist.filter { it.done }.map { StudyPlan.stripPrefix(it.text) }
        assertEquals(6,ticks().size);assertTrue(ticks().none { it.isChecked })
        val box=ticks().first { "Đặt vé tàu" in it.contentDescription }
        tap(box);assertEquals(listOf("Đặt vé tàu","Xin nghỉ phép"),done())
        assertEquals("It stays, struck through, for a moment",listOf(true),ticks().filter { "Đặt vé tàu" in it.contentDescription }.map { it.isChecked })
        tap(ticks().first { it.isChecked });assertEquals(listOf("Xin nghỉ phép"),done())
        tap(ticks().first { "Đặt vé tàu" in it.contentDescription })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));settle()
        assertEquals("Then it goes",0,ticks().count { "Đặt vé tàu" in it.contentDescription })
        // The name opens the list of its day; the heading opens all tasks; the plus asks for a new one.
        fun open(label:String):Intent { views(shadow.getViewFor(id)).first { it.contentDescription?.contains(label)==true && it !is CheckBox }.performClick();return shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity }
        open("Gom số liệu").let { assertTrue(it.getBooleanExtra("tasks",false)) }
        assertEquals(MainActivity.ACTION_TASKS,open("Việc cần làm").action)
        assertEquals(MainActivity.ACTION_ADD_TASK,open("Thêm việc").action)
    }

    @Test fun theWidgetLeadsToTheTasksOfTheApp() {
        EventStore(context).save(trip)
        Robolectric.buildActivity(MainActivity::class.java,Intent(MainActivity.ACTION_TASKS).setData(Uri.parse("ngayden://widget/1/tasks"))).setup().use { controller ->
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            assertEquals("tab_page_${TabBar.TASKS}",openTab(controller.get()).tag)
            assertFalse(ReferenceUi.hasOpenSheets(controller.get()))
            controller.newIntent(Intent(MainActivity.ACTION_ADD_TASK));shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900))
            assertTrue("Straight to writing",ReferenceUi.hasOpenSheets(controller.get()))
        }
    }

    @Test fun settingsOfTheWidgetOfferOnlyWhatItHas() {
        val store=EventStore(context);store.save(trip);store.save(report.copy(id=0));store.save(Event(0,"Không có việc",today.plusDays(8)))
        val shadow=shadowOf(AppWidgetManager.getInstance(context));val id=shadow.createWidget(WidgetTasks::class.java,R.layout.widget_overlay)
        shadow.putWidgetInfo(id,android.appwidget.AppWidgetProviderInfo().apply { provider=android.content.ComponentName(context,WidgetTasks::class.java) })
        Robolectric.buildActivity(WidgetConfigureActivity::class.java,Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)).setup().use { controller ->
            settle()
            val shown=views(controller.get().window.decorView).filterIsInstance<LineRow>().filter { it.isShown }.map { it.titleView.text.toString() }
            assertTrue(shown.toString(),"Màu nền" in shown && "Kính lỏng" in shown)
            assertFalse(shown.toString(),"Bố cục" in shown || "Nhật thực, mây, mưa" in shown || "Thanh tiến độ" in shown || "Chạm để mở cài đặt widget" in shown)
        }
    }
}
