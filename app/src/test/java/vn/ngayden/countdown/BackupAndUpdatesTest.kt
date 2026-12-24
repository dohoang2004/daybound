package vn.ngayden.countdown

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Q-208: the copy in the Google account, and the word about a new version. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-w393dp-h852dp-xxhdpi")
class BackupAndUpdatesTest {
    private val app:Context get()=RuntimeEnvironment.getApplication()
    private fun main()=app.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun photo(name:String,size:Int,at:Long)=File(File(app.filesDir,"photos").apply { mkdirs() },name).apply { writeBytes(ByteArray(size));setLastModified(at) }

    @Before fun reset() { for(name in listOf("ngayden_v1","updates")) app.getSharedPreferences(name,Context.MODE_PRIVATE).edit().clear().commit();EventStore(app).setLanguage("vi");Lang.load(app) }

    @Test fun theCopyHoldsEventsFirstAndPhotosWhileTheyFit() {
        File(app.dataDir,"shared_prefs").mkdirs();File(app.dataDir,"shared_prefs/ngayden_v1.xml").writeText("<map/>")
        photo("cu.jpg",9*1024*1024,1_000L);photo("giua.jpg",9*1024*1024,2_000L);photo("moi.jpg",9*1024*1024,3_000L)
        assertEquals(listOf("ngayden_v1.xml","photos","moi.jpg","giua.jpg"),CloudBackup.files(app,false).map { it.name })
        assertEquals("From phone to phone everything goes",5,CloudBackup.files(app,true).size)
    }
    @Test fun toTheCloudOnlyWhenTheScreenLockSealsIt() {
        assertFalse(CloudBackup.allowed(0))
        assertTrue(CloudBackup.allowed(android.app.backup.BackupAgent.FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED))
        assertTrue(CloudBackup.allowed(android.app.backup.BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER))
    }
    @Test fun switchedOffAnEmptyMarkReplacesTheEvents() {
        photo("anh.jpg",10,1_000L);CloudBackup.set(app,false)
        val files=CloudBackup.files(app,false)
        assertEquals(listOf("photos","off"),files.map { it.name });assertEquals(0L,files[1].length())
    }
    @Test fun afterARestoreNothingPointsAtTheOldPhone() {
        val store=EventStore(app);store.save(Event(0,"Tết",java.time.LocalDate.now().plusDays(40)))
        main().edit().putString("cal_map","{}").putBoolean("cal_sync_enabled",true).putLong("cal_sync_cal_id",7).putBoolean("cal_sync_pull_all",true)
            .putString("widget_12_config","{}").putString("widget_12_sizes","[]").putString("widget_12_diag","x").putString("settings_door","settings_look").commit()
        CloudBackup.settle(main())
        val keys=main().all.keys
        for(gone in listOf("cal_map","cal_sync_enabled","cal_sync_cal_id","widget_12_sizes","widget_12_diag","settings_door")) assertFalse(gone,gone in keys)
        for(kept in listOf("cal_sync_pull_all","widget_12_config")) assertTrue(kept,kept in keys)
        assertEquals(listOf("Tết"),EventStore(app).events().map { it.title }.filter { it=="Tết" })
    }

    @Test fun onlyANewerVersionCounts() {
        for((tag,mine) in listOf("0.2.3" to "0.2.2","0.3.0" to "0.2.9","0.2.10" to "0.2.9","1.0" to "0.9.9","0.2.2.1" to "0.2.2")) assertTrue("$tag $mine",Updates.newer(tag,mine))
        for((tag,mine) in listOf("0.2.2" to "0.2.2","0.2.1" to "0.2.2","0.2" to "0.2.0","" to "0.2.2","moi" to "0.2.2")) assertFalse("$tag $mine",Updates.newer(tag,mine))
        for(place in listOf("https://github.com/dohoang2004/daybound/releases/tag/v0.2.3","/dohoang2004/daybound/releases/tag/0.2.3")) assertEquals("0.2.3",Updates.tag(place))
        for(place in listOf(null,"","https://github.com/dohoang2004/daybound/releases","https://github.com/login?return_to=x","https://github.com/a/b/releases/tag/v0.2.3<b>","https://github.com/a/b/releases/tag/moi")) assertNull(place,Updates.tag(place))
    }
    @Test fun itAsksOnceAWeekAndNotWhenSwitchedOff() {
        val now=System.currentTimeMillis();val prefs=app.getSharedPreferences("updates",Context.MODE_PRIVATE);val day=24*3_600_000L
        assertTrue(Updates.due(app,now))
        prefs.edit().putLong("asked",now-6*day).commit();assertFalse(Updates.due(app,now))
        prefs.edit().putBoolean("missed",true).commit();assertTrue("No network last time",Updates.due(app,now))
        prefs.edit().putBoolean("missed",false).putLong("asked",now-8*day).commit();assertTrue(Updates.due(app,now))
        Updates.set(app,false);assertFalse(Updates.due(app,now))
    }
    @Test fun aNewVersionHasARowInSettingsUntilItIsInstalledOrSwitchedOff() {
        fun row():View? {
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()=="Cài đặt" }.performClick()
                shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
                return views(openTab(controller.get())).firstOrNull { it.tag=="settings_new_version" }
            }
        }
        app.getSharedPreferences("updates",Context.MODE_PRIVATE).edit().putLong("asked",System.currentTimeMillis()).putString("tag","99.0.1").commit()
        assertTrue(Updates.unseen(app))
        assertEquals("Có bản 99.0.1",(row() as LineRow).titleView.text.toString())
        assertFalse("Seen, the dot goes",Updates.unseen(app))
        Updates.set(app,false);assertNull(row())
    }

    /** BL-24: the place the page points to is the answer; anything else counts as not reached. */
    @Test fun theNewestVersionIsReadFromWhereThePagePoints() {
        fun answer(reply:String):Pair<Result<String?>,String> = java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            var asked=""
            val thread=kotlin.concurrent.thread { server.accept().use { s ->
                asked=generateSequence(s.getInputStream().bufferedReader()::readLine).takeWhile { it.isNotEmpty() }.joinToString("\n")
                s.getOutputStream().apply { write((reply+"\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").toByteArray());flush() }
            } }
            val result=runCatching { Updates.ask("http://127.0.0.1:${server.localPort}/releases/latest") };thread.join(3000);result to asked
        }
        val (found,asked)=answer("HTTP/1.1 302 Found\r\nLocation: https://github.com/dohoang2004/daybound/releases/tag/v0.9.1")
        assertEquals("0.9.1",found.getOrThrow());assertTrue(asked,asked.startsWith("HEAD ") && "User-Agent: Daybound" in asked)
        assertNull(answer("HTTP/1.1 302 Found\r\nLocation: https://github.com/login").first.getOrThrow())
        for(code in listOf("200 OK","403 Forbidden","429 Too Many Requests","500 Error")) assertTrue(code,answer("HTTP/1.1 $code").first.isFailure)
    }

    /** Q-210: someone new is asked once, the sample leaves with the first real day, and then the widget is offered. */
    @Test fun someoneNewIsAskedForTheirDay() {
        Welcome.on=true
        try {
            main().edit().clear().commit()
            val looper=shadowOf(android.os.Looper.getMainLooper());fun words(d:android.app.Dialog)=views(d.window!!.decorView).filterIsInstance<android.widget.TextView>().map { it.text.toString() }
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                looper.idleFor(Duration.ofSeconds(6))
                val ask=org.robolectric.shadows.ShadowDialog.getLatestDialog();assertTrue("Bạn đang chờ ngày nào?" in words(ask) && "Để sau" in words(ask))
                views(ask.window!!.decorView).first { it.tag=="welcome_tet_am" }.performClick();looper.idleFor(Duration.ofSeconds(6))
                assertEquals(listOf("Tết Nguyên Đán"),EventStore(app).events().map { it.title })
                assertTrue(words(org.robolectric.shadows.ShadowDialog.getLatestDialog()).toString(),"Đặt ra màn hình chính?" in words(org.robolectric.shadows.ShadowDialog.getLatestDialog()) || !android.appwidget.AppWidgetManager.getInstance(app).isRequestPinAppWidgetSupported)
            }
            assertEquals("done",main().getString("welcome",""))
        } finally { Welcome.on=false }
    }
    /** Q-211: every size is there, the tapped one goes to the launcher. */
    @Test fun aWidgetIsPickedByItsPicture() {
        main().edit().clear().commit();EventStore(app).save(Event(0,"Đi biển",java.time.LocalDate.now().plusDays(12)))
        val manager=android.appwidget.AppWidgetManager.getInstance(app);shadowOf(manager).setRequestPinAppWidgetSupported(true)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            WidgetPicker.show(controller.get(),"Chọn widget");shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
            val sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog();val all=views(sheet.window!!.decorView)
            assertEquals(WidgetPreset.entries.map { "pick_${it.name}" }.toSet(),all.mapNotNull { it.tag as? String }.filter { it.startsWith("pick_") }.toSet())
            all.first { it.tag=="pick_LARGE_TALL" }.performClick();shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertFalse(sheet.isShowing)
            assertEquals(1,manager.getAppWidgetIds(android.content.ComponentName(app,Widget3x4::class.java)).size)
        }
    }
    /** Q-213. */
    @Test fun aNewVietnamesePhoneSpeaksVietnamese() {
        Welcome.on=true
        try {
            main().edit().clear().commit();Lang.load(app);assertFalse(Lang.english)
            assertEquals(listOf("Ngày đặc biệt"),EventStore(app).events().map { it.title });assertEquals("auto",EventStore(app).language())
        } finally { Welcome.on=false;EventStore(app).setLanguage("vi");Lang.load(app) }
    }
    @Config(qualifiers="en-rUS-w393dp-h852dp-xxhdpi")
    @Test fun aNewPhoneSpeaksItsOwnLanguage() {
        Welcome.on=true
        try {
            main().edit().clear().commit();Lang.load(app);assertTrue(Lang.english)
            val store=EventStore(app);assertEquals(listOf("A special day"),store.events().map { it.title })
            assertEquals("auto",store.language());assertTrue(store.placeholder())
            // Chosen by hand it stays, and the English sample still leaves with the first real day.
            store.setLanguage("vi");Lang.load(app);assertFalse(Lang.english);assertTrue(store.placeholder())
            store.save(Event(0,"Đi biển",java.time.LocalDate.now().plusDays(12)));assertEquals(listOf("Đi biển"),store.events().map { it.title })
            // Someone who had the app and never touched the setting keeps Vietnamese.
            main().edit().clear().putString("events","[]").commit();Lang.load(app)
            assertEquals("vi",store.language());assertFalse(Lang.english)
        } finally { Welcome.on=false;EventStore(app).setLanguage("vi");Lang.load(app) }
    }
    @Test fun aPhoneThatHadTheAppIsLeftAlone() {
        Welcome.on=true
        try {
            main().edit().clear().putString("events","[]").commit()
            EventStore(app).save(Event(0,"Cũ",java.time.LocalDate.now().plusDays(3)))
            assertFalse(main().contains("welcome"));assertFalse(EventStore(app).placeholder())
        } finally { Welcome.on=false }
    }
    @Test fun theDayOfTwoCountsFromDayOne() {
        val event=Welcome.event(Event(0,"",java.time.LocalDate.now()),"anniversary");assertEquals(AfterPolicy.FIRST_DAY,event.after);assertTrue(event.milestones)
    }
}
