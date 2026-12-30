package vn.ngayden.countdown

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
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
import java.io.File
import java.time.Duration
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w360dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeV7Test {
    private val context:Context get()=RuntimeEnvironment.getApplication()
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun settle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400)) }
    private fun rectInRoot(root:View,target:View):Rect =
        Rect(0,0,target.width,target.height).also { (root as ViewGroup).offsetDescendantRectToMyCoords(target,it) }

    private fun capture(activity:Activity,name:String):Bitmap {
        val view=activity.window.decorView
        val w=1080;val h=2556
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        view.layout(0,0,w,h)
        awaitArtwork()
        V7PosterView.settle()
        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir=File("build/test-evidence/home-v7").apply { mkdirs() }
        File(dir,name).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
        return bitmap
    }

    @Before fun reset() {
        context.getSharedPreferences("ngayden_v1",Context.MODE_PRIVATE).edit().clear().commit()
        EventStore(context).setLanguage("vi")
        Lang.load(context)
        DeviceTier.override=null
    }

    @After fun cleanup() {
        EventStore(context).setLanguage("vi")
        Lang.load(context)
        DeviceTier.override=null
    }

    @Test fun sceneHomePreservesTapLongPressSwipeSearchEmptyStateAndEditorPreview() {
        val store=EventStore(context)
        store.setAppTheme(AppTheme.DAWN)
        store.events().forEach { store.delete(it.id) }
        val today=LocalDate.now()
        val nearest=store.save(Event(0,"Hạn thẻ tín dụng",today.plusDays(4),palette=WidgetRenderer.DAWN_PALETTE_INDEX))
        val second=store.save(Event(0,"Du lịch Đà Lạt",today.plusDays(14),palette=2))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val decor=activity.window.decorView as ViewGroup
            decor.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            decor.layout(0,0,1080,2556)
            val all=views(decor)

            // 1. Tap hero opens DayActivity for nearest event, and tapping Edit opens EventEditorActivity.
            val hero=all.first { it.tag=="home_hero_card" }
            hero.performClick()
            val started=shadowOf(activity).nextStartedActivity
            assertNotNull(started)
            assertEquals(DayActivity::class.java.name,started.component?.className)
            assertEquals(nearest.id,started.getLongExtra("event_id",0))
            Robolectric.buildActivity(DayActivity::class.java,started).setup().use { dayController ->
                dayController.get().window.decorView.findViewWithTag<View>("day_edit").performClick()
                val editIntent=shadowOf(dayController.get()).nextStartedActivity
                assertNotNull(editIntent)
                assertEquals(EventEditorActivity::class.java.name,editIntent.component?.className)
                assertEquals(nearest.id,editIntent.getLongExtra("event_id",0))
            }

            // 2. Long-press hero opens action menu (Chia sẻ / Lưu trữ / Xóa).
            assertTrue(hero.performLongClick())
            val menu=ReferenceUi.lastMenu
            assertNotNull(menu)
            val menuTexts=views(menu!!.contentView).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue(tr("Chia sẻ") in menuTexts)
            assertTrue(tr("Lưu trữ") in menuTexts)
            assertTrue(tr("Xóa") in menuTexts)
            menu.dismiss()

            // 3. Search filters list cleanly.
            val search=all.first { it.tag=="home_search_input" } as EditText
            search.setText("Đà Lạt")
            val filtered=views(decor).filterIsInstance<TextView>().map { it.text.toString() }
            assertTrue("Du lịch Đà Lạt" in filtered)
            assertFalse("Hạn thẻ tín dụng" in filtered)
            search.setText("")

            // 4. Swipe upcoming row reveals archive action and removes the event from home.
            val row=views(decor).filterIsInstance<SwipeEventRow>().first { it.foreground.contentDescription==second.title }
            row.reveal(false)
            views(row).filterIsInstance<Button>().first { it.text.toString()==tr("Lưu trữ") }.performClick()
            settle()
            assertTrue(store.events().first { it.id==second.id }.archived)
        }

        // 5. Detail editor renders header scene and scene strip cleanly.
        val editorIntent=Intent(context,EventEditorActivity::class.java).putExtra("event_id",nearest.id)
        Robolectric.buildActivity(EventEditorActivity::class.java,editorIntent).setup().use { controller ->
            val root=controller.get().window.decorView
            root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
            root.layout(0,0,1080,2556)
            assertNotNull("Editor must render editor_scene",root.findViewWithTag<View>("editor_scene"))
            assertNotNull("Editor must render editor_scene_strip",root.findViewWithTag<View>("editor_scene_strip"))
        }

        // 6. Empty state shows Daybound sky and starter block in both Night and Day.
        store.events().forEach { store.delete(it.id) }
        for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT)) {
            store.setAppTheme(theme)
            Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
                val root=controller.get().window.decorView
                root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2556,View.MeasureSpec.EXACTLY))
                root.layout(0,0,1080,2556)
                assertNull("Empty ($theme) must omit postmark",views(root).firstOrNull { it.tag=="dawn_postmark" })
                assertNull("Empty ($theme) must not show hero card",views(root).firstOrNull { it.tag=="home_hero_card" })
                assertNotNull("Empty ($theme) must show starter block",views(root).firstOrNull { it.tag=="home_empty_block" })
            }
        }
    }

    @Test fun stampPerforatedPathCarvesExactOuterEdgeNotchesWithSolidInterior() {
        val scale=2
        for((wDp,hDp) in listOf(340f to 180f,200f to 120f)) {
            val notchR=3f
            val pitch=10f
            val bw=(wDp*scale).toInt()
            val bh=(hDp*scale).toInt()
            val bmp=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888)
            try {
                val c=Canvas(bmp)
                c.scale(scale.toFloat(),scale.toFloat())
                c.clipPath(DawnArt.stampPerforatedPath(wDp,hDp,notchR,pitch))
                c.drawColor(Color.WHITE)

                fun countTransparentRuns(len:Int,sample:(Int)->Int):Int {
                    var runs=0
                    var inGap=false
                    for(i in 0 until len) {
                        val transparent=Color.alpha(sample(i))<128
                        if(transparent && !inGap) runs++
                        inGap=transparent
                    }
                    return runs
                }

                val expectedCols=(wDp/pitch).toInt()
                val expectedRows=(hDp/pitch).toInt()
                assertEquals("Top notches ($wDp×$hDp)",expectedCols,countTransparentRuns(bw) { x -> bmp.getPixel(x,1) })
                assertEquals("Bottom notches ($wDp×$hDp)",expectedCols,countTransparentRuns(bw) { x -> bmp.getPixel(x,bh-2) })
                assertEquals("Left notches ($wDp×$hDp)",expectedRows,countTransparentRuns(bh) { y -> bmp.getPixel(1,y) })
                assertEquals("Right notches ($wDp×$hDp)",expectedRows,countTransparentRuns(bh) { y -> bmp.getPixel(bw-2,y) })

                // Every pixel strictly inside the notch depth must stay solid (zero internal holes).
                val margin=((notchR+1f)*scale).toInt()
                for(y in margin until (bh-margin)) {
                    for(x in margin until (bw-margin)) {
                        assertEquals("Unexpected interior hole at ($x,$y) for $wDp×$hDp",255,Color.alpha(bmp.getPixel(x,y)))
                    }
                }
            } finally {
                bmp.recycle()
            }
        }
    }

    @Test fun posterCountsHoursAcrossMidnightAndRecognizesElapsedTimeToday() {
        val now=java.time.LocalDateTime.of(2026,12,18,16,0)
        val clock=java.time.Clock.fixed(now.toInstant(java.time.ZoneOffset.UTC),java.time.ZoneOffset.UTC)
        for(offset in listOf(17L,3L,-1L)) {
            val target=now.plusHours(offset)
            val event=Event(1,"A",target.toLocalDate(),time=target.toLocalTime())
            val (num,sub)=MainActivity.homeHeroDisplay(event,clock)
            assertEquals(if(offset<0) tr("Đã qua") else offset.toString(),num)
            if(offset>0) assertTrue("Expected hour unit in '$sub'",sub.startsWith("${tr("giờ")} "))
        }
    }

    @Test fun posterUsesMinutesInsteadOfZeroHours() {
        val now=java.time.LocalDateTime.of(2026,12,21,23,45)
        val clock=java.time.Clock.fixed(now.toInstant(java.time.ZoneOffset.UTC),java.time.ZoneOffset.UTC)
        for(minutes in listOf(1L,7L,35L,59L)) {
            val target=now.plusMinutes(minutes)
            val event=Event(1,"A",target.toLocalDate(),time=target.toLocalTime())
            val (num,sub)=MainActivity.homeHeroDisplay(event,clock)
            assertEquals(minutes.toString(),num)
            assertTrue("Expected minute unit in '$sub'",sub.startsWith("${Lang.unit(CountUnit.MINUTES,minutes)} "))
        }
    }

    @Test fun thirtyEventsReusePosterAndRowsWhileScrollingFilteringAndOpeningSettings() {
        val store=EventStore(context)
        repeat(30) { store.save(Event(0,"Match $it",LocalDate.now().plusDays(it+1L))) }
        val start=System.nanoTime()
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            settle()
            val root=controller.get().window.decorView
            val poster=views(root).filterIsInstance<V7PosterView>().single()
            val scroll=views(root).filterIsInstance<android.widget.ScrollView>().first()
            val search=views(root).single { it.tag=="home_search_input" } as EditText
            val row=views(root).filterIsInstance<SwipeEventRow>().last()
            awaitArtwork()
            val cached=requireNotNull(poster.artwork)
            repeat(10) { scroll.scrollTo(0,it*300);settle() }
            search.setText("zzz");settle();search.setText("");settle()
            assertEquals("The hero returns after a pasted search with no match",1,views(root).count { it.tag=="home_hero_card" })
            search.setText("Match 2");settle()
            assertTrue(views(root).contains(row))
            // 2, 20..29: all of them are rows near the top, none is blown up into the hero.
            assertEquals(11,views(root).filterIsInstance<SwipeEventRow>().size)
            assertFalse(views(root).any { it.tag=="home_hero_card" })
            search.setText("Match 0");settle()
            assertEquals("The nearest event is a result too",1,views(root).filterIsInstance<SwipeEventRow>().size)
            search.setText("No matching title");settle()
            assertFalse(views(root).any { it.tag=="home_hero_card" })
            assertNotNull(views(root).single { it.tag=="home_no_match" })
            search.setText("");settle()
            assertEquals(1,views(root).count { it.tag=="home_hero_card" })
            assertSame(row,views(root).filterIsInstance<SwipeEventRow>().last())
            views(root).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
            settle()
            assertEquals("tab_page_${TabBar.SETTINGS}",openTab(controller.get()).tag)
            views(root).filterIsInstance<Button>().first { it.text.toString()==tr("Sự kiện") }.performClick();settle()
            assertSame(poster,views(root).filterIsInstance<V7PosterView>().single { it.tag=="v7_poster" })
            assertSame(cached,poster.artwork)
            assertTrue("poster rendered more than once",poster.renderCount<=1) // 8d: may reuse the shared cached artwork (0 renders)
            assertTrue("30-event flow exceeded 30s",System.nanoTime()-start<30_000_000_000L)
        }
    }

    @Test fun settingsReuseSkyAndDrawWithoutPreferences() {
        V7PosterView.clearSkies()
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            settle()
            fun openSky():V7PosterView {
                views(controller.get().window.decorView).filterIsInstance<Button>().first { it.text.toString()==tr("Cài đặt") }.performClick()
                settle()
                awaitArtwork()
                return checkNotNull(openTab(controller.get()).findViewWithTag("form_sky"))
            }
            val first=openSky()
            val bitmap=requireNotNull(first.artwork)
            controller.recreate()
            settle()
            val second=openSky()
            assertSame(bitmap,second.artwork)
            assertEquals(0,second.renderCount)
            assertNotNull(second.frosted(LiquidGlass.look(LiquidGlass.level).frost))
        }

        var reads=0
        val counted=object:android.content.ContextWrapper(context) {
            override fun getApplicationContext():Context=this
            override fun getSharedPreferences(name:String,mode:Int):android.content.SharedPreferences {
                reads++
                return super.getSharedPreferences(name,mode)
            }
        }
        val sky=V7PosterView(counted,false,true)
        sky.layout(0,0,360,800)
        awaitArtwork()
        val canvas=Canvas(Bitmap.createBitmap(360,800,Bitmap.Config.ARGB_8888))
        reads=0
        repeat(5) { sky.draw(canvas) }
        assertEquals(0,reads)
    }

    /** Q-149: opening the app moves the sun or the eclipse to its place, and the last frame is the still picture. */
    @Test fun openingMovesTheSkyAndSettlesOnTheStillPicture() {
        val dir=File("build/test-evidence/home-opening").apply { mkdirs() }
        try {
            for(theme in listOf(AppTheme.DAWN,AppTheme.LIGHT,AppTheme.RAIN)) {
                EventStore(context).setAppTheme(theme);ReferenceUi.applyTheme(context)
                val view=V7PosterView(context,theme==AppTheme.LIGHT)
                view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),0);view.layout(0,0,720,880)
                fun waitForArt() { repeat(100) { if(view.artwork==null) { Thread.sleep(20);shadowOf(android.os.Looper.getMainLooper()).idle() } } }
                view.prepareArtwork();waitForArt()
                fun frame()=Bitmap.createBitmap(720,880,Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
                V7PosterView.settle();val still=frame()
                V7PosterView.open();val first=frame()
                val strip=Bitmap.createBitmap(1920,470,Bitmap.Config.ARGB_8888);val sheet=Canvas(strip)
                var last=first
                repeat(16) { i ->
                    sheet.drawBitmap(last,null,android.graphics.Rect(i%8*240,i/8*235,i%8*240+192,i/8*235+235),null)
                    org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(135))
                    last=frame()
                }
                File(dir,"$theme.png").outputStream().use { strip.compress(Bitmap.CompressFormat.PNG,100,it) }
                fun differs(a:Bitmap,b:Bitmap)=(0 until 720 step 16).sumOf { x -> (0 until 880 step 16).count { y ->
                    val p=a.getPixel(x,y);val q=b.getPixel(x,y)
                    maxOf(kotlin.math.abs(Color.red(p)-Color.red(q)),kotlin.math.abs(Color.green(p)-Color.green(q)),kotlin.math.abs(Color.blue(p)-Color.blue(q)))>12 } }
                assertTrue("$theme does not move",differs(first,still)>200)
                assertEquals("$theme ends elsewhere",0,differs(last,still))
            }
        } finally { V7PosterView.settle();EventStore(context).setAppTheme(AppTheme.SYSTEM);ReferenceUi.applyTheme(context) }
    }

    @Test fun v7PosterCachesBitmapAtDisplaySizeAndReleasesOnLeave() {
        val store=EventStore(context)
        store.events().forEach { store.delete(it.id) }
        val today=LocalDate.now()
        // A generic DAY event falls back to V7PosterView on home.
        val ev=store.save(Event(0,"Hạn thẻ tín dụng",today.plusDays(5),palette=WidgetRenderer.DAWN_PALETTE_INDEX))
        store.setAppTheme(AppTheme.DAWN)

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity=controller.get()
            val decor=activity.window.decorView as ViewGroup
            val first=capture(activity,"v7-cache-1.png")
            val poster=views(decor).filterIsInstance<V7PosterView>().single()
            awaitArtwork()
            val cached=requireNotNull(poster.artwork)
            assertTrue("poster rendered more than once",poster.renderCount<=1) // 8d: may reuse the shared cached artwork (0 renders)
            assertTrue(cached.width in 1..poster.width && cached.height in 1..poster.height)
            assertEquals(poster.width,cached.width)
            assertEquals(poster.height,cached.height)
            val second=capture(activity,"v7-cache-2.png")
            assertSame(cached,poster.artwork)
            val search=views(decor).first { it.tag=="home_search_input" } as EditText
            search.setText(ev.title)
            val third=capture(activity,"v7-cache-3.png")
            assertSame(cached,poster.artwork)
            assertTrue("poster rendered more than once",poster.renderCount<=1) // 8d: may reuse the shared cached artwork (0 renders)
            controller.pause().stop()
            assertNull(poster.artwork)
            assertFalse(cached.isRecycled)
            poster.prepareArtwork()
            assertSame(cached,poster.artwork)
            assertTrue("poster rendered more than once",poster.renderCount<=1) // 8d: may reuse the shared cached artwork (0 renders)

            first.recycle();second.recycle();third.recycle()
        }

        // DawnArt.clearCache frees grain safely and subsequent draw still works.
        DawnArt.clearCache()
        val bgBmp=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
        try {
            DawnArt.drawBackground(Canvas(bgBmp),64f,64f)
            assertEquals(255,Color.alpha(bgBmp.getPixel(32,32)))
        } finally {
            bgBmp.recycle()
            DawnArt.clearCache()
        }
    }

    @Test fun nightEclipseSkyKeepsPosterLightStripes() {
        EventStore(context).setAppTheme(AppTheme.DAWN);ReferenceUi.applyTheme(context)
        V7PosterView.settle();V7PosterView.clearSkies()
        fun render(form:Boolean):Bitmap {
            val view=V7PosterView(context,day=false,form=form)
            val w=720;val h=if(form) 600 else 880
            view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            view.layout(0,0,w,h)
            view.prepareArtwork()
            repeat(80) { if(view.artwork==null) { Thread.sleep(15);shadowOf(android.os.Looper.getMainLooper()).idle() } }
            return Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        val formBmp=render(true)
        val homeBmp=render(false)
        // Q-11, DAYBOUND-DNA section 1: the poster's thin vertical light stripes (1dp every 5dp) are part of the brand, not a rendering bug.
        fun maxHorizontalJump(bmp:Bitmap,x0:Int,x1:Int,y:Int):Int {
            var worst=0
            for(x in x0 until x1) {
                val a=bmp.getPixel(x,y);val b=bmp.getPixel(x+1,y)
                val d=maxOf(kotlin.math.abs(Color.red(a)-Color.red(b)),kotlin.math.abs(Color.green(a)-Color.green(b)),kotlin.math.abs(Color.blue(a)-Color.blue(b)))
                if(d>worst) worst=d
            }
            return worst
        }
        val formJumps=(240..280 step 10).map { maxHorizontalJump(formBmp,20,300,it) }.sorted()
        val homeJumps=(480..560 step 20).map { maxHorizontalJump(homeBmp,440,700,it) }.sorted()
        assertTrue("Form night sky lost the poster stripes (median jump=${formJumps[2]})",formJumps[2]>6)
        assertTrue("Home night sky lost the poster stripes (median jump=${homeJumps[2]})",homeJumps[2]>6)
        formBmp.recycle();homeBmp.recycle()
    }
}
