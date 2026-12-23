package vn.ngayden.countdown

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdvancedAndroidTest {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    @Test fun version01DataAndWidgetChoiceSurviveMigration() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit()
            .putString("events","[{\"id\":41,\"title\":\"Ngày cũ\",\"date\":\"2026-12-21\",\"palette\":3}]").putLong("widget_9_event",41).commit()
        val store=EventStore(context);val e=store.events().single()
        assertEquals(41,e.id);assertEquals(RepeatUnit.NONE,e.repeat);assertEquals(listOf(41L),store.config(9).ids)
        store.save(e.copy(repeat=RepeatUnit.MONTHS,colorStart=Color.RED))
        val reloaded=EventStore(context).events().single();assertEquals(41,reloaded.id);assertEquals(RepeatUnit.MONTHS,reloaded.repeat);assertEquals(Color.RED,reloaded.colorStart)
    }
    @Test fun settingsWidgetBackgroundAppliesToNewWidgetsAndGlassIsTranslucent() {
        val store=EventStore(context);store.setDefaultWidgetTheme(WidgetTheme.GLASS)
        assertEquals(WidgetTheme.GLASS,store.config(4242).theme)
        val event=Event(1,"Kính",LocalDate.now().plusDays(3))
        fun corner(theme:WidgetTheme)=WidgetRenderer.render(listOf(event),160f,160f,WidgetConfig(theme=theme),context).let { it.getPixel(it.width/2,it.height-12) }
        assertTrue("Glass must let the wallpaper through",Color.alpha(corner(WidgetTheme.GLASS)) in 1..254)
        assertEquals(255,Color.alpha(corner(WidgetTheme.GRAY)))
        assertNotEquals(corner(WidgetTheme.DARK),corner(WidgetTheme.GRAY))
    }
    @Test fun allEventOptionsRoundTripWithoutLoss() {
        val event=Event(5,"Du lịch",LocalDate.parse("2027-01-31"),4,notes="Ghi chú",time=LocalTime.of(9,30),repeat=RepeatUnit.MONTHS,interval=2,
            display=DisplayMode.WEEKS,extraDates=listOf(LocalDate.parse("2027-02-12")),colorStart=Color.RED,colorEnd=Color.BLUE,textColor=Color.YELLOW,
            icon="✈️",pattern=2,photo="photo.jpg",todayMessage="Đi thôi!",after=AfterPolicy.ZERO,excludedWeekdays=setOf(6,7),excludedDates=setOf(LocalDate.parse("2027-01-01")),
            notify=true,reminders=listOf(0,86400),startDate=LocalDate.parse("2026-12-01"),zoneId="Asia/Ho_Chi_Minh")
        assertEquals(event,EventCodec.decode(EventCodec.encode(event)))
        val c=WidgetConfig(listOf(5,8,2),WidgetStyle.GRID,WidgetTheme.LIGHT,false)
        assertEquals(c,EventCodec.widget(EventCodec.widget(c)))
    }
    @Test fun backupImportsAsNewEventsAndInvalidInputDoesNotEraseExistingData() {
        val store=EventStore(context);store.events();val count=store.events().size
        store.save(Event(0,"Mốc thêm",LocalDate.now().plusDays(4),extraDates=listOf(LocalDate.now().plusDays(8))))
        val originalIds=store.events().map { it.id };val raw=store.exportJson()
        assertEquals(count+1,store.importJson(raw));assertEquals((count+1)*2,store.events().size)
        assertEquals(originalIds.size*2,store.events().map { it.id }.distinct().size)
        val before=store.events()
        try { store.importJson("{\"app\":\"NgayDen\",\"events\":[{\"title\":\"x\",\"date\":\"bad-date\"}]}");fail() } catch(_:Exception) {}
        assertEquals(before,store.events())
    }
    @Test fun glassStrengthSettingChangesWidgetOpacity() {
        val store=EventStore(context);val event=Event(1,"Kính",LocalDate.now().plusDays(3))
        fun alpha(level:Int):Int=WidgetRenderer.render(listOf(event),160f,160f,WidgetConfig(theme=WidgetTheme.GLASS,glass=level),context).let { Color.alpha(it.getPixel(it.width/2,it.height-12)) }
        assertTrue("More frost must be more opaque",alpha(10)<alpha(90));assertTrue(alpha(90)<255)
        val widget=alpha(40);store.setGlassLevel(5)
        assertEquals("The app glass level does not move the widget",widget,alpha(40))
        // Each widget stores its own level; widgets saved before that keep the shared level they were shown with.
        store.setConfig(7,WidgetConfig(theme=WidgetTheme.GLASS,glass=80));assertEquals(80,store.config(7).glass)
        context.getSharedPreferences("ngayden_v1",0).edit().putString("widget_8_config","{\"theme\":\"GLASS\"}").commit()
        assertEquals(5,store.config(8).glass)
    }
    @Test fun everyPatternDrawsAndSurvivesStorage() {
        WidgetRenderer.PATTERNS.indices.drop(1).forEach { kind ->
            val b=Bitmap.createBitmap(120,80,Bitmap.Config.ARGB_8888)
            WidgetRenderer.drawPattern(Canvas(b),120f,80f,kind,android.graphics.Paint().apply { color=Color.WHITE;strokeWidth=2f })
            val pixels=IntArray(b.width*b.height);b.getPixels(pixels,0,b.width,0,0,b.width,b.height)
            assertTrue("Pattern $kind drew nothing",pixels.count { Color.alpha(it)>0 }>40)
            val e=Event(1,"Họa tiết",LocalDate.now().plusDays(2),pattern=kind)
            assertEquals(kind,EventCodec.decode(EventCodec.encode(e)).pattern)
        }
    }
    @Test fun themedPatternsAreDistinctAndFollowTheIcon() {
        val drawings=(10..15).map { kind ->
            val b=Bitmap.createBitmap(224,224,Bitmap.Config.ARGB_8888)
            WidgetRenderer.drawPattern(Canvas(b),224f,224f,kind,android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE;strokeWidth=1.5f })
            IntArray(b.width*b.height).also { b.getPixels(it,0,b.width,0,0,b.width,b.height) }.toList()
        }
        assertEquals("Each theme must look different",6,drawings.toSet().size)
        assertEquals("Tết",WidgetRenderer.PATTERNS[10]);assertEquals("Năm mới",WidgetRenderer.PATTERNS[15])
        assertEquals(12,WidgetRenderer.themeFor("🎂"));assertEquals(14,WidgetRenderer.themeFor("❤️"));assertEquals(null,WidgetRenderer.themeFor("🚗"))
    }
    @Test fun uploadedIconImageRendersAndSurvivesBackup() {
        val file=PhotoStorage.file(context,"icon-test.png")!!;file.parentFile!!.mkdirs()
        Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }.let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) } }
        val e=Event(1,"Có biểu tượng",LocalDate.now().plusDays(5),icon=Event.ICON_IMAGE+"icon-test.png")
        assertEquals("",e.iconText);assertEquals(e,EventCodec.decode(EventCodec.encode(e)))
        val widget=WidgetRenderer.render(listOf(e),170f,170f,WidgetConfig(theme=WidgetTheme.DARK),context)
        val pixels=IntArray(widget.width*widget.height);widget.getPixels(pixels,0,widget.width,0,0,widget.width,widget.height)
        assertTrue("Icon image must be drawn",pixels.any { Color.green(it)>200 && Color.red(it)<60 && Color.blue(it)<60 })
        val json=BackupArchive.export(context,listOf(e));assertTrue(JSONObject(json).getJSONObject("photos").has("icon-test.png"))
        val backup=File(context.cacheDir,"icon-backup.json");backup.writeText(json)
        val before=EventStore(context).events().map { it.id }.toSet()
        BackupArchive.read(context,Uri.fromFile(backup))
        val restored=EventStore(context).events().first { it.id !in before }
        assertTrue(restored.iconImage.isNotBlank() && restored.iconImage!="icon-test.png")
        assertTrue(PhotoStorage.file(context,restored.iconImage)!!.exists())
    }
    @Test fun backupIncludesPhotoAndRestoresIntoANewSafeFilename() {
        val photo=PhotoStorage.file(context,"original.jpg")!!;photo.parentFile!!.mkdirs()
        Bitmap.createBitmap(40,30,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.let { b -> photo.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG,90,it) } }
        val e=Event(1,"Có ảnh",LocalDate.now().plusDays(2),photo="original.jpg")
        val json=BackupArchive.export(context,listOf(e));assertTrue(JSONObject(json).getJSONObject("photos").has("original.jpg"))
        val backup=File(context.cacheDir,"photo-backup.json");backup.writeText(json)
        BackupArchive.read(context,Uri.fromFile(backup))
        val loaded=EventStore(context).events().first { it.title=="Có ảnh" }
        assertNotEquals("original.jpg",loaded.photo);assertTrue(PhotoStorage.file(context,loaded.photo)!!.exists())
        assertNull(PhotoStorage.file(context,"../events.json"))
    }
    @Test fun eventThemeFillsListNumbersWithEventColoursOnANeutralSurface() {
        val events=listOf(Event(1,"Đỏ",LocalDate.now().plusDays(3),colorStart=Color.RED,colorEnd=Color.RED),
            Event(2,"Xanh",LocalDate.now().plusDays(9),colorStart=Color.BLUE,colorEnd=Color.BLUE))
        val b=WidgetRenderer.render(events,280f,300f,WidgetConfig(style=WidgetStyle.LIST,theme=WidgetTheme.EVENT),context)
        val row=b.height*66/300
        fun anyPixel(top:Int,test:(Int)->Boolean)=(b.width*3/4 until b.width-4).any { x -> (top+4 until top+row-4).any { y -> test(b.getPixel(x,y)) } }
        assertTrue(Color.red(b.getPixel(b.width/2,6))<60) // rows sit on a neutral surface, not a colour block
        assertTrue(anyPixel(0) { Color.red(it)>Color.blue(it)+100 }) // first number is red
        assertTrue(anyPixel(row) { Color.blue(it)>Color.red(it)+100 }) // second number is blue
        val all=(1..5).map { Event(it.toLong(),"Sự kiện $it",LocalDate.now().plusDays(it*9L),palette=it%6,icon="🎉",pattern=it%9) }
        val dir=File("build/test-evidence").apply { mkdirs() }
        for(style in listOf(WidgetStyle.LIST,WidgetStyle.GRID,WidgetStyle.HERO,WidgetStyle.PAIR))
            WidgetRenderer.render(all,300f,300f,WidgetConfig(style=style,theme=WidgetTheme.EVENT),context)
                .compress(Bitmap.CompressFormat.PNG,100,File(dir,"event-${style.name.lowercase()}.png").outputStream())
    }
    @Test fun customColorAndEveryLayoutProduceDifferentNativeArtwork() {
        val events=(1..6).map { Event(it.toLong(),"Sự kiện $it",LocalDate.now().plusDays(it*8L),palette=it%6,display=if(it%2==0) DisplayMode.WEEKS else DisplayMode.AUTO,icon="🎉") }
        val red=WidgetRenderer.cell(events.first().copy(colorStart=Color.RED,colorEnd=Color.RED),140f,140f)
        val blue=WidgetRenderer.cell(events.first().copy(colorStart=Color.BLUE,colorEnd=Color.BLUE),140f,140f)
        assertNotEquals(red.getPixel(10,150),blue.getPixel(10,150))
        val dir=File("build/test-evidence").apply { mkdirs() }
        for(style in listOf(WidgetStyle.LIST,WidgetStyle.GRID,WidgetStyle.HERO)) {
            val b=WidgetRenderer.render(events,280f,300f,WidgetConfig(style=style,theme=WidgetTheme.DARK),context)
            File(dir,"advanced-${style.name.lowercase()}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
            assertTrue(WidgetRenderer.plan(events,280f,300f,style).count>=3)
        }
    }
    private fun images(root:View):List<ImageView> = if(root is ViewGroup) (0 until root.childCount).flatMap { images(root.getChildAt(it)) } else if(root is ImageView) listOf(root) else emptyList()
    @Test fun largeWidgetsRenderMultipleClickableItemsAndPreserveManualOrder() {
        WidgetEngine.keepDrawn=true
        val store=EventStore(context)
        val a=store.save(Event(0,"Mục A",LocalDate.now().plusDays(3)))
        val b=store.save(Event(0,"Mục B",LocalDate.now().plusDays(8)))
        val c=store.save(Event(0,"Mục C",LocalDate.now().plusDays(14)))
        val manager=AppWidgetManager.getInstance(context);val shadow=shadowOf(manager)
        val id=shadow.createWidget(Widget4x4::class.java,R.layout.widget_countdown)
        manager.updateAppWidgetOptions(id,Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,280);putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,300) })
        for(style in listOf(WidgetStyle.LIST,WidgetStyle.GRID,WidgetStyle.HERO)) {
            store.setConfig(id,WidgetConfig(listOf(c.id,a.id,b.id),style,WidgetTheme.LIGHT,false))
            WidgetEngine.update(context,id,WidgetPreset.DASHBOARD,"Kiểm tra nhiều mục")
            val root=shadow.getViewFor(id);val entries=images(root).filter { it.id==R.id.widget_cell_image }
            assertEquals(3,entries.size)
            assertTrue(entries.first().contentDescription.toString().startsWith("Mục C"))
            entries[1].performClick();val tap=shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
            assertEquals(MainActivity::class.java.name,tap.component!!.className);assertEquals(a.id,tap.getLongExtra("event_id",0))
            root.measure(View.MeasureSpec.makeMeasureSpec(840,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(900,View.MeasureSpec.EXACTLY));root.layout(0,0,840,900)
            assertTrue(entries.all { it.width>0 && it.height>0 })
            val bitmap=Bitmap.createBitmap(840,900,Bitmap.Config.ARGB_8888);root.draw(Canvas(bitmap))
            val dir=File("build/test-evidence").apply { mkdirs() };File(dir,"remote-${style.name.lowercase()}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        WidgetEngine.keepDrawn=false
    }
    @Test fun archivedAndHiddenEventsDoNotAppearInAutomaticWidgets() {
        val store=EventStore(context);store.events().forEach { store.delete(it.id) }
        store.save(Event(0,"Ẩn",LocalDate.now().minusDays(1),after=AfterPolicy.HIDE))
        store.save(Event(0,"Cất",LocalDate.now().plusDays(1),archived=true))
        val visible=store.save(Event(0,"Hiện",LocalDate.now().plusDays(1)))
        assertEquals(listOf(visible.id),store.selectedEvents(42).map { it.id })
    }
    @Test fun openingTheAppKeepsAnAlarmThatIsDueButHasNotRungYet() {
        val prefs=context.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE);val now=System.currentTimeMillis()
        EventStore(context).save(Event(0,"Nhắc tôi",LocalDate.now().plusDays(3),notify=true,reminders=listOf(1800)))
        fun next()=shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single { shadowOf(it.operation).savedIntent.component?.className==ReminderReceiver::class.java.name }.triggerAtMs
        // The system may ring minutes late; until then the alarm stays where it is.
        prefs.edit().putLong("checked",now-600_000).putLong("next",now-120_000).commit()
        ReminderScheduler.reschedule(context);assertEquals(now-120_000,next())
        // Once it has rung, the next one is ahead again.
        ReminderScheduler.dispatch(context);assertTrue(next()>now)
        ReminderScheduler.reschedule(context);assertTrue(next()>now)
    }
    @Test fun savingNotificationEventSchedulesAlarmWithoutPermissionCrash() {
        EventStore(context).save(Event(0,"Nhắc tôi",LocalDate.now().plusDays(1),notify=true,reminders=listOf(1800)))
        ReminderScheduler.reschedule(context)
        assertNotNull(shadowOf(context.getSystemService(AlarmManager::class.java)).nextScheduledAlarm)
    }
}
