package vn.ngayden.countdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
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
import java.io.ByteArrayInputStream
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.pow

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="vi-rVN-w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SceneHomeTest {
    private val app get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle(ms:Long=400) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }

    private fun linearChannel(c:Int):Double {
        val v=c/255.0
        return if(v<=0.03928) v/12.92 else ((v+0.055)/1.055).pow(2.4)
    }

    private fun luminance(color:Int):Double =
        0.2126*linearChannel(Color.red(color))+0.7152*linearChannel(Color.green(color))+0.0722*linearChannel(Color.blue(color))

    private fun contrastRatio(fg:Int,bg:Int):Double {
        val l1=luminance(fg);val l2=luminance(bg)
        return (maxOf(l1,l2)+0.05)/(minOf(l1,l2)+0.05)
    }

    @Before fun reset() {
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers("vi-rVN-w412dp-h915dp-mdpi")
        app.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("arrival_moment",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(app).setLanguage("vi")
        Lang.load(app)
        DeviceTier.override=null
        SceneArt.clearCache()
        ShadowDialog.reset()
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
    }

    @After fun cleanup() {
        RuntimeEnvironment.setFontScale(1f)
        RuntimeEnvironment.setQualifiers("vi-rVN-w412dp-h915dp-mdpi")
        EventStore(app).setLanguage("vi")
        Lang.load(app)
        DeviceTier.override=null
        ReferenceUi.lastMenu?.dismiss()
        ReferenceUi.lastMenu=null
        SceneArt.clearCache()
    }

    @Test fun heroTextMeets4Point5ContrastAcrossAll16ScenesInNightAndDay() {
        val store=EventStore(app)
        store.events().forEach { store.delete(it.id) }
        store.save(Event(0,"Đà Lạt",LocalDate.now().plusDays(12),lasts=4))
        store.save(Event(0,"Sinh nhật mẹ",LocalDate.now().plusDays(19)))
        val scenes=StampArt.Scene.entries.filter { it!=StampArt.Scene.DAY }
        assertEquals(16,scenes.size)
        val w=412;val h=915
        val canvasBitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(canvasBitmap)

        try {
            for(day in listOf(false,true)) {
                store.setAppTheme(if(day) AppTheme.LIGHT else AppTheme.DAWN)
                val boxes=mutableListOf<Triple<String,Rect,Int>>()
                Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                    val root=controller.get().window.decorView
                    root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                    root.layout(0,0,w,h)
                    val scene=root.findViewWithTag<View>("home_scene")
                    val sceneLoc=IntArray(2).also { scene.getLocationInWindow(it) }
                    for(tag in listOf("home_hero_number","home_hero_title","home_hero_subtitle")) {
                        val tv=root.findViewWithTag<TextView>(tag)
                        val loc=IntArray(2).also { tv.getLocationInWindow(it) }
                        val r=Rect(
                            (loc[0]-sceneLoc[0]).coerceIn(0,w-1),
                            (loc[1]-sceneLoc[1]).coerceIn(0,h-1),
                            (loc[0]-sceneLoc[0]+tv.width).coerceIn(1,w),
                            (loc[1]-sceneLoc[1]+tv.height).coerceIn(1,h)
                        )
                        assertTrue("Zero bounds for $tag (day=$day): $r",r.width()>0 && r.height()>0)
                        boxes+=Triple(tag,r,tv.currentTextColor)
                    }
                }

                for(scene in scenes) {
                    val offsetDp=if(scene==StampArt.Scene.BIRTHDAY) -120f else -46f
                    val view=SceneView(app,day,offsetDp=offsetDp,fadeStartDp=290f,fadeEndDp=590f)
                    view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                    view.layout(0,0,w,h)
                    val bmp=checkNotNull(SceneArt.loadResource(app,SceneArt.drawableOf(scene,day),low=false))
                    view.setBitmap(bmp,day)
                    canvasBitmap.eraseColor(SceneArt.ground(day))
                    view.draw(canvas)

                    for((tag,rect,fg) in boxes) {
                        var minContrast=Double.MAX_VALUE
                        val stepX=maxOf(1,rect.width()/12)
                        val stepY=maxOf(1,rect.height()/6)
                        var y=rect.top
                        while(y<rect.bottom) {
                            var x=rect.left
                            while(x<rect.right) {
                                val ratio=contrastRatio(fg,canvasBitmap.getPixel(x,y))
                                if(ratio<minContrast) minContrast=ratio
                                x+=stepX
                            }
                            y+=stepY
                        }
                        assertTrue(
                            "Contrast < 4.5:1 on scene=$scene day=$day field=$tag (min=%.2f, rect=$rect)".format(minContrast),
                            minContrast>=4.5
                        )
                    }
                }
            }
        } finally {
            canvasBitmap.recycle()
        }
    }

    @Test fun heroNumberFitsWithoutClippingOnNarrowScreenAndLargeFontInViAndEn() {
        data class Case(val title:String,val daysOffset:Long,val lasts:Int,val expectedText:String,val lang:String)
        val cases=listOf(
            Case("Đà Lạt",-1L,0,"1","vi"),
            Case("Đà Lạt",14L,0,"14","vi"),
            Case("Đà Lạt",165L,0,"165","vi"),
            Case("Đà Lạt",1204L,0,"1204","vi"),
            Case("Đà Lạt",-2L,2,"Ngày cuối","vi"),
            Case("Đà Lạt",0L,0,"Hôm nay","vi"),
            Case("Da Lat",-1L,0,"1","en"),
            Case("Da Lat",1204L,0,"1204","en"),
            Case("Da Lat",-2L,2,"Last day","en")
        )
        val store=EventStore(app)
        val bounds=Rect()
        val today=LocalDate.now()

        for(screenDp in listOf(360,412)) {
            for(fontScale in listOf(1.0f,1.3f)) {
                RuntimeEnvironment.setQualifiers("vi-rVN-w${screenDp}dp-h915dp-mdpi")
                RuntimeEnvironment.setFontScale(fontScale)
                for(case in cases) {
                    store.events().forEach { store.delete(it.id) }
                    store.setLanguage(case.lang)
                    Lang.load(app)
                    store.save(Event(0,case.title,today.plusDays(case.daysOffset),lasts=case.lasts))

                    Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                        val activity=controller.get()
                        val d=activity.resources.displayMetrics.density
                        val screenPx=(screenDp*d).toInt()
                        val screenH=(915*d).toInt()
                        val padSide=(40*d).toInt()
                        val decor=activity.window.decorView
                        decor.measure(View.MeasureSpec.makeMeasureSpec(screenPx,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(screenH,View.MeasureSpec.EXACTLY))
                        decor.layout(0,0,screenPx,screenH)

                        val hero=decor.findViewWithTag<View>("home_hero_card")
                        val num=decor.findViewWithTag<TextView>("home_hero_number")
                        val ctx="w=${screenDp}dp scale=$fontScale lang=${case.lang} val='${case.expectedText}'"
                        assertEquals("Unexpected hero count ($ctx)",case.expectedText,num.text.toString())
                        assertTrue("Hero count must stay single-line ($ctx)",num.layout==null || num.layout.lineCount==1)
                        assertTrue("Hero count width exceeds hero ($ctx): ${num.width} > ${hero.width}",num.width<=hero.width)

                        val numBmp=Bitmap.createBitmap(num.width+padSide*2,(num.height+16*d).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                        try {
                            val nc=Canvas(numBmp)
                            nc.translate(padSide.toFloat(),8f*d)
                            num.draw(nc)
                            var minX=Int.MAX_VALUE;var maxX=-1;var overflow=0
                            for(y in 0 until numBmp.height) {
                                for(x in 0 until numBmp.width) {
                                    if(Color.alpha(numBmp.getPixel(x,y))>16) {
                                        if(x<padSide || x>=padSide+num.width) overflow++
                                        if(x<minX) minX=x
                                        if(x>maxX) maxX=x
                                    }
                                }
                            }
                            assertEquals("Hero count overflowed its bounds ($ctx)",0,overflow)
                            assertTrue("No ink drawn for hero count ($ctx)",maxX>=minX)
                            val drawnSpan=maxX-minX+1
                            num.paint.getTextBounds(case.expectedText,0,case.expectedText.length,bounds)
                            val expectedSpan=bounds.width()
                            val tolerance=maxOf(4,(expectedSpan*0.10).toInt())
                            assertTrue(
                                "Rendered ink width $drawnSpan does not match Paint bounds $expectedSpan ($ctx, numW=${num.width})",
                                kotlin.math.abs(drawnSpan-expectedSpan)<=tolerance
                            )
                        } finally {
                            numBmp.recycle()
                        }
                    }
                }
            }
        }
    }

    @Test fun rowsHave48dpTouchTargetsSinglePastHeaderAndLookBackFooter() {
        val store=EventStore(app)
        store.events().forEach { store.delete(it.id) }
        val today=LocalDate.now()
        store.save(Event(0,"Đà Lạt",today.plusDays(12),lasts=4))
        store.save(Event(0,"Sinh nhật mẹ",today.plusDays(19)))
        store.save(Event(0,"Thi IELTS",today.plusDays(61)))
        store.save(Event(0,"Tốt nghiệp",today.minusDays(15),startDate=today.minusDays(200)))
        store.save(Event(0,"Kỷ niệm cũ",today.minusDays(45),startDate=today.minusDays(120)))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            val w=412;val h=915
            root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            root.layout(0,0,w,h)
            val all=views(root)

            // No "Sự kiện" heading at the top of the home page (only the TabBar button holds that accessibility name).
            assertTrue(all.filterIsInstance<TextView>().filter { it !is Button }.none { it.text.toString()==tr("Sự kiện") })
            // No old time-group headers.
            val textLabels=all.filterIsInstance<TextView>().map { it.text.toString() }
            assertFalse(tr("TUẦN NÀY") in textLabels)
            assertFalse("THÁNG NÀY" in textLabels)
            assertFalse(tr("XA HƠN") in textLabels)

            // Single "Đã qua" header before the past group, and LookBack entry at the bottom.
            val pastHeaders=all.filter { it.tag=="home_past_header" }
            assertEquals(1,pastHeaders.size)
            assertEquals(tr("Đã qua"),(pastHeaders.single() as TextView).text.toString())
            val lookBack=root.findViewWithTag<View>("home_lookback_entry")
            assertNotNull("Home with past events must show LookBack entry at the bottom",lookBack)

            // Every row, top button, and LookBack entry meets >= 48 dp touch target.
            val minPx=ReferenceUi.dp(app,48f)
            val rows=all.filterIsInstance<SwipeEventRow>()
            assertEquals(4,rows.size)
            for(row in rows) {
                assertTrue("Swipe row height < 48dp: ${row.height} < $minPx",row.height>=minPx)
            }
            for(tag in listOf("home_search_open","home_menu","home_lookback_entry")) {
                val v=checkNotNull(root.findViewWithTag<View>(tag)) { "Missing $tag" }
                assertTrue("$tag height < 48dp: ${v.height}",v.height>=minPx)
                assertTrue("$tag width < 48dp: ${v.width}",v.width>=minPx)
            }
        }
    }

    @Test fun upgradesCleanlyFromAllFourLegacyHomeStylesAndRemovesSettingsPicker() {
        val prefs=app.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE)
        val store=EventStore(app)
        store.events().forEach { store.delete(it.id) }
        store.save(Event(0,"Sinh nhật mẹ",LocalDate.now().plusDays(12)))
        store.save(Event(0,"Thi IELTS",LocalDate.now().plusDays(40)))

        for(oldStyle in listOf("CALENDAR","DAWN","MAGAZINE","DOTS","UNKNOWN_STYLE")) {
            prefs.edit().putString("home_style",oldStyle).putBoolean("home_v7_moved",true).commit()
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                val activity=controller.get()
                val root=activity.window.decorView
                assertNotNull("Old style $oldStyle must render scene home hero",root.findViewWithTag<View>("home_hero_card"))
                val scene=root.findViewWithTag<SceneView>("home_scene")
                assertNotNull("Old style $oldStyle must render SceneView",scene)
                // BIRTHDAY hero shifts -120 dp so the cake stays above the digits.
                assertEquals(-120f,scene.offsetDp,0.01f)
                assertNull(root.findViewWithTag<View>("calendar_hero_card"))
                assertNull(root.findViewWithTag<View>("dawn_hero_card"))
                assertNull(root.findViewWithTag<View>("magazine_hero_card"))
                assertNull(root.findViewWithTag<View>("dots_hero_card"))

                if(oldStyle=="CALENDAR") {
                    views(root).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
                    settle()
                    assertNull("Settings must not offer Kiểu trang chủ",openTab(activity).findViewWithTag<View>("settings_home_style"))
                }
            }
        }
    }

    @Test fun importsLegacyBackupContainingHomeStyleWithoutError() {
        val store=EventStore(app)
        store.events().forEach { store.delete(it.id) }
        val legacyBackup=JSONObject()
            .put("app","NgayDen")
            .put("schema",2)
            .put("homeStyle","MAGAZINE")
            .put("home_style","DOTS")
            .put("events",org.json.JSONArray().put(
                EventCodec.encode(Event(1,"Tết Nguyên Đán",LocalDate.now().plusDays(45)))
            ))
            .put("photos",JSONObject())
            .toString()

        assertEquals(1,store.importJson(legacyBackup))
        assertEquals(1,store.events().size)
        assertEquals("Tết Nguyên Đán",store.events().single().title)

        // Also verify BackupArchive.read(context, uri) ignores homeStyle cleanly.
        val uri=Uri.parse("content://test/legacy_backup.json")
        shadowOf(app.contentResolver).registerInputStream(uri,ByteArrayInputStream(legacyBackup.toByteArray(Charsets.UTF_8)))
        assertEquals(1,BackupArchive.read(app,uri))
        assertEquals(2,store.events().size)
    }

    @Test fun emptyStateShowsDayboundSkyAndThreeStarterSuggestions() {
        val store=EventStore(app)
        store.events().forEach { store.delete(it.id) }

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val root=activity.window.decorView
            root.measure(View.MeasureSpec.makeMeasureSpec(412,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(915,View.MeasureSpec.EXACTLY))
            root.layout(0,0,412,915)

            assertNotNull(root.findViewWithTag<View>("home_empty_block"))
            assertEquals(tr("Bạn đang chờ ngày nào?"),root.findViewWithTag<TextView>("home_empty_title").text.toString())
            assertEquals(tr("Thêm một ngày, cảnh của ngày đó sẽ hiện ở đây."),root.findViewWithTag<TextView>("home_empty_subtitle").text.toString())
            assertEquals(View.VISIBLE,root.findViewWithTag<View>("v7_poster").visibility)
            assertEquals(View.GONE,root.findViewWithTag<View>("home_search_open").visibility)
            assertNull("Empty state must not duplicate HomeSoon",root.findViewWithTag<View>("home_soon"))

            val tetRow=root.findViewWithTag<View>("home_empty_tet_am")
            val bdayRow=root.findViewWithTag<View>("home_empty_birthday")
            val tripRow=root.findViewWithTag<View>("home_empty_trip")
            assertNotNull(tetRow);assertNotNull(bdayRow);assertNotNull(tripRow)
            val minPx=ReferenceUi.dp(app,48f)
            for(r in listOf(tetRow,bdayRow,tripRow)) assertTrue(r.height>=minPx)

            // Tapping Birthday opens EventEditorActivity with prefill_event.
            bdayRow.performClick()
            val editIntent=shadowOf(activity).nextStartedActivity
            assertNotNull(editIntent)
            assertEquals(EventEditorActivity::class.java.name,editIntent.component?.className)
            assertNotNull(editIntent.getStringExtra("prefill_event"))

            // Tapping Tết saves it immediately and switches from empty state to scene home.
            tetRow.performClick()
            settle()
            assertEquals(1,store.events().size)
            assertNull(root.findViewWithTag<View>("home_empty_block"))
            assertNotNull(root.findViewWithTag<View>("home_hero_card"))
        }
    }

    @Test fun scrollingSixtyEventsDecodesEachThumbnailOnlyOnce() {
        val store=EventStore(app)
        store.events().forEach { store.delete(it.id) }
        val today=LocalDate.now()
        val titles=listOf(
            "Đà Lạt","Phú Quốc","Về quê","Sinh nhật mẹ","Đám cưới Lan","Yêu nhau",
            "Tết Nguyên Đán","Thi IELTS","Lễ tốt nghiệp","Nhận nhà mới","Giáng sinh",
            "Trung thu","Nộp dự án","Bé chào đời","Giỗ ông","Đêm pháo hoa","Gặp Minh"
        )
        repeat(60) { i ->
            store.save(Event(0,"${titles[i%titles.size]} #$i",today.plusDays(i+1L)))
        }
        SceneArt.clearCache()

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val root=controller.get().window.decorView
            root.measure(View.MeasureSpec.makeMeasureSpec(412,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(915,View.MeasureSpec.EXACTLY))
            root.layout(0,0,412,915)
            awaitArtwork()
            settle()

            val scroll=views(root).filterIsInstance<ScrollView>().first()
            val thumbs=views(root).filterIsInstance<SceneThumbView>()
            assertEquals("Expected 59 upcoming row thumbnails for 60 events",59,thumbs.size)

            // Scroll repeatedly through the entire 60-event list.
            for(step in 0..20) {
                scroll.scrollTo(0,step*220)
                settle(30)
            }
            for(step in 20 downTo 0) {
                scroll.scrollTo(0,step*220)
                settle(30)
            }
            awaitArtwork()
            settle()

            assertTrue("Thumbnails must decode at least once",SceneArt.thumbDecodes.isNotEmpty())
            assertTrue("Expected at most 17 unique thumbnail keys (16 scenes + DAY), got ${SceneArt.thumbDecodes.size}",SceneArt.thumbDecodes.size<=17)
            for((key,count) in SceneArt.thumbDecodes) {
                assertEquals("Thumbnail '$key' was decoded more than once while scrolling 60 events",1,count.get())
            }
            assertTrue("Every row thumbnail should hold a decoded bitmap",thumbs.all { it.bitmap!=null })
        }
    }

    @Test fun dayActivityShowsWaitedPercentOnlyWhenOldHeroShowedIt() {
        val store=EventStore(app)
        val today=LocalDate.now()
        // 1. Future event: "Hôm nay · đã chờ X%" matching Countdown.progress
        val future=store.save(Event(0,"Đà Lạt",today.plusDays(10),startDate=today.minusDays(10)))
        val expectedPct=(Countdown.progress(future)*100f).toInt().coerceIn(0,100)
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,future.id)).setup().use { c ->
            val text=c.get().window.decorView.findViewWithTag<TextView>("day_thread_today_text").text.toString()
            assertEquals("Hôm nay · đã chờ $expectedPct%",text)
        }
        // 2. Today all-day event: plain "Hôm nay" (old card hid the bar)
        val isToday=store.save(Event(0,"Sinh nhật",today,startDate=today.minusDays(10)))
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,isToday.id)).setup().use { c ->
            val text=c.get().window.decorView.findViewWithTag<TextView>("day_thread_today_text").text.toString()
            assertEquals("Hôm nay",text)
        }
        // 3. Ongoing multi-day event: "Hôm nay · đã qua X%"
        val ongoing=store.save(Event(0,"Chuyến đi",today.minusDays(1),lasts=4,startDate=today.minusDays(10)))
        Robolectric.buildActivity(DayActivity::class.java,DayActivity.intent(app,ongoing.id)).setup().use { c ->
            val text=c.get().window.decorView.findViewWithTag<TextView>("day_thread_today_text").text.toString()
            assertTrue("Expected 'Hôm nay · đã qua ...%' but got '$text'",text.startsWith("Hôm nay · đã qua ") && text.endsWith("%"))
        }
    }

    /** BUG-109: short 1080×1920 screen (360×640 dp) at both 100% and 130% font scale must keep the hero title and subtitle cleanly above the bottom TabBar. */
    @Test fun shortScreen1080x1920AndLargeFontKeepHeroSubtitleAboveTabBar() {
        val store=EventStore(app)
        store.save(Event(0,"Chuyến đi Đà Lạt cuối năm",LocalDate.now().plusDays(12),lasts=4))
        store.save(Event(0,"Sinh nhật mẹ",LocalDate.now().plusDays(19)))
        RuntimeEnvironment.setQualifiers("vi-rVN-w360dp-h640dp-xxhdpi")
        for(scale in listOf(1.0f,1.3f)) {
            RuntimeEnvironment.setFontScale(scale)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
                val root=c.get().window.decorView
                root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY))
                root.layout(0,0,1080,1920)
                settle()
                val sub=root.findViewWithTag<TextView>("home_hero_subtitle")
                val tabBar=root.findViewWithTag<View>("tab_bar")
                val subLoc=IntArray(2).also { sub.getLocationInWindow(it) }
                val barLoc=IntArray(2).also { tabBar.getLocationInWindow(it) }
                assertTrue("fontScale=$scale: subtitle bottom (${subLoc[1]+sub.height}) must clear TabBar top (${barLoc[1]})",
                    subLoc[1]+sub.height<=barLoc[1])
            }
        }
    }
}
