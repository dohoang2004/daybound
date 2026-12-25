package vn.ngayden.countdown

import android.content.Context
import android.Manifest
import android.app.Dialog
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.CalendarContract
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.CheckBox
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
class MainFlowRegressionTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun layout(root:View) {
        root.measure(View.MeasureSpec.makeMeasureSpec(1179,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
        root.layout(0,0,1179,2556)
    }
    private fun touch(view:View,action:Int,x:Float,y:Float) {
        val now=android.os.SystemClock.uptimeMillis()
        MotionEvent.obtain(now,now,action,x,y,0).let { event -> view.dispatchTouchEvent(event);event.recycle() }
    }
    @Before fun clear() { context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit() }
    private fun latest():Dialog { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));return ShadowDialog.getLatestDialog() }
    private fun button(root:View,label:String):View=views(root).first {
        (it is Button && it.text.toString().substringBefore('\n')==label) ||
            (it is ReferenceRow && it.text.toString().substringBefore('\n')==label) ||
            (it is LineRow && it.title==label)
    }
    private fun registerCalendar():TestCalendarProvider {
        val provider=TestCalendarProvider()
        provider.attachInfo(context,ProviderInfo().apply { authority=CalendarContract.AUTHORITY })
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY,provider)
        return provider
    }

    @Test fun openingSortPopoverClearsSearchFocus() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            layout(root)
            val search=views(root).filterIsInstance<EditText>().first()
            search.requestFocus()
            assertTrue(search.hasFocus())
            views(root).filterIsInstance<Button>().first { it.text.toString()=="Menu" }.performClick()
            assertFalse("Search must release focus before showing sort actions",search.hasFocus())
        }
    }

    @Test fun swipeTracksFingerAndCancellationRestoresForeground() {
        EventStore(context).apply { setAppTheme(AppTheme.DAWN);setHomeStyle(HomeStyle.CALENDAR);save(Event(0,"Vuốt sự kiện",LocalDate.now().plusDays(20))) }
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            layout(root)
            val title=views(root).filterIsInstance<TextView>().first { it.text.toString()=="Vuốt sự kiện" }
            val foreground=title.parent.parent as View
            val row=if(foreground.parent.javaClass.simpleName=="SwipeEventRow") foreground.parent as View else foreground
            val x=row.width-40f
            touch(row,MotionEvent.ACTION_DOWN,x,40f)
            touch(row,MotionEvent.ACTION_MOVE,x-250f,40f)
            assertTrue("The buttons follow a left drag",(row as SwipeEventRow).shift>0f)
            assertEquals("The row itself stays, so its name can be read",0f,foreground.translationX,.01f)
            touch(row,MotionEvent.ACTION_CANCEL,x-250f,40f)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            assertEquals(0f,row.shift,.01f)
            // Q-216: open, the name keeps its place, every button is whole and deleting stands outermost.
            row.reveal(false);layout(root)
            val buttons=views(row).filterIsInstance<android.widget.Button>().filter { it.text.isNotEmpty() }
            assertEquals(listOf("Chia sẻ","Lưu trữ","Xóa"),buttons.map { it.text.toString() })
            assertTrue(buttons.all { it.alpha==1f && it.scaleX==1f && it.width>0 });assertTrue("At least half of the row is left for the name",row.shift<row.width/2f)
        }
    }

    @Test fun actionTapOffersCancelOrArchiveInsteadWithoutDeleting() {
        val store=EventStore(context).apply { setAppTheme(AppTheme.DAWN) }
        val event=store.save(Event(0,"Giữ sự kiện",LocalDate.now().plusDays(20)))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView;layout(root)
            fun row()=views(root).filterIsInstance<SwipeEventRow>().first { it.foreground.contentDescription==event.title }
            row().reveal(false);button(row(),"Xóa").performClick()
            val confirm=latest();button(confirm.window!!.decorView,"Hủy").performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            assertTrue(EventStore(context).events().any { it.id==event.id })
            row().reveal(false);button(row(),"Xóa").performClick()
            button(latest().window!!.decorView,"Lưu trữ thay thế").performClick()
            assertTrue(EventStore(context).events().first { it.id==event.id }.archived)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) // the row shrinks away first
            assertFalse(views(root).filterIsInstance<TextView>().any { it.isShown && it.text.toString()==event.title }) // the pages behind catch up when they are opened
        }
    }

    @Test fun openingAnotherRowClosesTheFirstAndForegroundTapOnlyCloses() {
        EventStore(context).apply {
            setAppTheme(AppTheme.DAWN)
            save(Event(0,"Một",LocalDate.now().plusDays(2)))
            save(Event(0,"Hai",LocalDate.now().plusDays(3)))
        }
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get();val root=activity.window.decorView;layout(root)
            val rows=views(root).filterIsInstance<SwipeEventRow>()
            rows[0].reveal(false);rows[1].reveal(false)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            assertFalse(rows[0].isRevealed);assertEquals(0f,rows[0].shift,.01f)
            rows[1].foreground.performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            assertFalse(rows[1].isRevealed)
            assertNull("Closing a revealed row must not open the editor",shadowOf(activity).nextStartedActivity)
        }
    }

    @Test fun calendarSheetHomeShowsHeroCardTapLongPressAndHidesWhenEmpty() {
        val store=EventStore(context).apply { setAppTheme(AppTheme.DAWN);setHomeStyle(HomeStyle.CALENDAR) }
        store.events().forEach { store.delete(it.id) }
        val nearest=store.save(Event(0,"Credit card payment due",LocalDate.now().plusDays(5),repeat=RepeatUnit.MONTHS))
        store.save(Event(0,"Giáng sinh",LocalDate.now().plusDays(9)))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get();val root=activity.window.decorView;layout(root)
            val hero=views(root).firstOrNull { it.tag=="calendar_hero_card" }
            assertNotNull("Nearest event must render as calendar sheet hero",hero)
            assertEquals(1,views(root).filterIsInstance<SwipeEventRow>().size)
            hero!!.performClick()
            val started=shadowOf(activity).nextStartedActivity
            assertNotNull(started)
            assertEquals(nearest.id,started.getLongExtra("event_id",0))
            assertTrue(hero.performLongClick())
            val menu=ReferenceUi.lastMenu
            assertNotNull(menu)
            val menuTexts=views(menu!!.contentView).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(tr("Chia sẻ") in menuTexts);assertTrue(tr("Lưu trữ") in menuTexts);assertTrue(tr("Xóa") in menuTexts)
            menu.dismiss()
        }
        store.events().forEach { store.delete(it.id) }
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView;layout(root)
            assertNull("Empty home must not render hero card",views(root).firstOrNull { it.tag=="calendar_hero_card" })
        }
    }

    @Test fun magazineHomeAndEditorPreviewRenderSerifHeroAndSwipeRows() {
        val store=EventStore(context).apply { setHomeStyle(HomeStyle.MAGAZINE);setAppTheme(AppTheme.LIGHT) }
        store.events().forEach { store.delete(it.id) }
        val nearest=store.save(Event(0,"Hạn thẻ tín dụng",LocalDate.now().plusDays(5),repeat=RepeatUnit.MONTHS))
        store.save(Event(0,"Giáng sinh",LocalDate.now().plusDays(9),palette=2))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get();val root=activity.window.decorView;layout(root)
            val hero=views(root).firstOrNull { it.tag=="magazine_hero_card" } as? MagazineHeroCard
            assertNotNull("Magazine home must render magazine_hero_card",hero)
            val num=views(hero!!).first { it.tag=="magazine_hero_number" } as TextView
            assertEquals("5",num.text.toString())
            assertEquals(ReferenceUi.SHEET_RED,num.currentTextColor)
            assertEquals(1,views(root).filterIsInstance<SwipeEventRow>().size)
            hero.performClick()
            assertEquals(nearest.id,shadowOf(activity).nextStartedActivity.getLongExtra("event_id",0))
            assertTrue(hero.performLongClick())
            assertNotNull(ReferenceUi.lastMenu)
            ReferenceUi.lastMenu?.dismiss()
        }
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",nearest.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val root=controller.get().window.decorView;layout(root)
            assertNotNull("Editor preview in Magazine mode must render editor_preview_card",views(root).firstOrNull { it.tag=="editor_preview_card" })
        }
    }

    @Test fun dotsHomeAndEditorPreviewRenderDotGridAndSmallDotRows() {
        val store=EventStore(context).apply { setHomeStyle(HomeStyle.DOTS);setAppTheme(AppTheme.DAWN) }
        store.events().forEach { store.delete(it.id) }
        val nearest=store.save(Event(0,"Hạn thẻ tín dụng",LocalDate.now().plusDays(5),repeat=RepeatUnit.MONTHS))
        val upcoming=store.save(Event(0,"Tết Đinh Mùi",LocalDate.now().plusDays(75),palette=4))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get();val root=activity.window.decorView;layout(root)
            val hero=views(root).firstOrNull { it.tag=="dots_hero_card" } as? DotsHeroCard
            assertNotNull("Dots home must render dots_hero_card",hero)
            val num=views(hero!!).first { it.tag=="dots_hero_number" } as TextView
            assertEquals("5",num.text.toString())
            assertNotNull("Upcoming row must render SmallDotRowView",views(root).firstOrNull { it.tag=="dots_row_dots_${upcoming.id}" })
            assertEquals(1,views(root).filterIsInstance<SwipeEventRow>().size)
            hero.performClick()
            assertEquals(nearest.id,shadowOf(activity).nextStartedActivity.getLongExtra("event_id",0))
            assertTrue(hero.performLongClick())
            assertNotNull(ReferenceUi.lastMenu)
            ReferenceUi.lastMenu?.dismiss()
        }
        val intent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",nearest.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,intent).setup().use { controller ->
            val root=controller.get().window.decorView;layout(root)
            assertNotNull("Editor preview in Dots mode must render editor_preview_card",views(root).firstOrNull { it.tag=="editor_preview_card" })
        }
    }

    @Test fun calendarDedupKeepsDistinctOccurrencesAndSkipsSavedDates() {
        val date=LocalDate.of(2027,2,3)
        val e=Event(0,"Cuộc hẹn",date,time=LocalTime.of(9,30))
        val first=CalendarImport.Candidate(7,1,100,e)
        val next=CalendarImport.Candidate(7,1,200,e.copy(date=date.plusDays(1)))
        val duplicateCalendar=CalendarImport.Candidate(9,2,100,e.copy(title="  CUỘC   HẸN "))
        assertEquals(listOf(first,next),CalendarImport.unique(listOf(first,first,duplicateCalendar,next),emptyList()))
        assertEquals(listOf(next),CalendarImport.unique(listOf(first,duplicateCalendar,next),listOf(e.copy(id=55))))
        assertTrue(CalendarImport.unique(listOf(next),listOf(e.copy(extraDates=listOf(date.plusDays(1))))).isEmpty())
    }

    @Test fun calendarReadsAllDayInUtcAndHonorsCalendarAndRangeSelection() {
        val provider=registerCalendar()
        val date=LocalDate.of(2027,1,7)
        val begin=date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        provider.rows=listOf(arrayOf(1L,10L,begin,"Ngày trọn vẹn",1,""),arrayOf(2L,20L,begin,"Lịch khác",1,""),arrayOf(3L,10L,begin+2*86400000L,"Ngoài khoảng",1,""))
        val read=CalendarImport.read(context.contentResolver,date,date,setOf(10),emptyList(),ZoneId.of("America/Los_Angeles"))
        assertEquals(1,read.size);assertEquals(date,read.single().event.date);assertNull(read.single().event.time)
        assertEquals(listOf("10"),provider.lastArgs?.toList());assertEquals(0,read.single().event.lasts)
        provider.rows=listOf(arrayOf(1L,10L,begin,"Ba ngày",1,"",begin+3*86400000L));assertEquals(2,CalendarImport.read(context.contentResolver,date,date,setOf(10),emptyList(),ZoneId.of("America/Los_Angeles")).single().event.lasts)
    }

    @Test fun calendarIntentSupportsSelectionAndPreventsASecondImport() {
        val provider=registerCalendar()
        val start=LocalDate.now().plusDays(4).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        provider.rows=listOf(arrayOf(1L,10L,start,"Ngày từ lịch",1,""),arrayOf(1L,10L,start,"Ngày từ lịch",1,""))
        shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR)
        val intent=Intent(context,MainActivity::class.java).putExtra("open_import_calendar",true)
        Robolectric.buildActivity(MainActivity::class.java,intent).setup().use { controller ->
            val dialog=latest();val root=dialog.window!!.decorView
            val done=root.findViewWithTag<Button>("reference_done")
            assertFalse(done.isEnabled)
            val choices=views(root).filterIsInstance<CheckBox>().filter { it.text.toString().startsWith("Ngày từ lịch") }
            assertEquals(1,choices.size)
            choices.single().isChecked=true;assertTrue(done.isEnabled)
            controller.recreate()
            val restored=latest().window!!.decorView
            assertTrue(views(restored).filterIsInstance<CheckBox>().single { it.text.toString().startsWith("Ngày từ lịch") }.isChecked)
            restored.findViewWithTag<Button>("reference_done").performClick();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            assertEquals(1,EventStore(context).events().count { it.title=="Ngày từ lịch" })
            controller.pause().newIntent(Intent(context,MainActivity::class.java).putExtra("open_import_calendar",true)).resume()
            val reopened=latest().window!!.decorView
            assertFalse(reopened.findViewWithTag<Button>("reference_done").isEnabled)
            assertFalse(views(reopened).filterIsInstance<CheckBox>().any { it.text.toString().startsWith("Ngày từ lịch") })
        }
    }

    @Test fun archiveSheetRestoresAnEventAndKeepsItsIdentity() {
        val e=EventStore(context).save(Event(0,"Mốc đã cất",LocalDate.now().plusDays(9),archived=true))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView;layout(root)
            button(root,"Cài đặt").performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));views(root).first { it.tag=="settings_explore" }.performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600));views(latest().window!!.decorView).first { it.tag=="explore_archive" }.performClick()
            val archive=latest().window!!.decorView;layout(archive)
            val row=views(archive).filterIsInstance<SwipeEventRow>().single { it.foreground.contentDescription==e.title }
            row.reveal(false);button(row,"Khôi phục").performClick()
            val saved=EventStore(context).events().single { it.id==e.id }
            assertFalse(saved.archived)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            assertTrue(views(controller.get().window.decorView).filterIsInstance<TextView>().any { it.text.toString()==e.title })
        }
    }

    class TestCalendarProvider:ContentProvider() {
        var rows:List<Array<out Any>> = emptyList()
        var lastArgs:Array<out String>?=null
        override fun onCreate()=true
        override fun query(uri:Uri,projection:Array<out String>?,selection:String?,selectionArgs:Array<out String>?,sortOrder:String?):Cursor {
            if(uri.path?.startsWith("/calendars")==true) return MatrixCursor(projection).apply { addRow(arrayOf(10L,"Calendrier","compte")) }
            lastArgs=selectionArgs
            // Rows that name no end last one day.
            return MatrixCursor(projection).apply { rows.forEach { addRow(if(it.size<projection!!.size) it.toList()+((it[2] as Long)+86_400_000L) else it.toList()) } }
        }
        override fun getType(uri:Uri):String?=null
        override fun insert(uri:Uri,values:ContentValues?):Uri?=null
        override fun delete(uri:Uri,selection:String?,selectionArgs:Array<out String>?)=0
        override fun update(uri:Uri,values:ContentValues?,selection:String?,selectionArgs:Array<out String>?)=0
    }
}
